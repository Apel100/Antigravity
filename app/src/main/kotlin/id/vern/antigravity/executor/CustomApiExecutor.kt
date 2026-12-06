package id.vern.antigravity.executor

import android.content.Context
import android.os.Environment
import android.util.Base64
import id.vern.antigravity.data.AcpPermissionOption
import id.vern.antigravity.data.AgentExecutionStep
import id.vern.antigravity.data.AgentStepKind
import id.vern.antigravity.data.AttachedFile
import id.vern.antigravity.data.ChatMessage
import id.vern.antigravity.data.MessageRole
import id.vern.antigravity.data.MessageStatus
import id.vern.antigravity.data.PendingPermissionPrompt
import id.vern.antigravity.service.CustomApiModelsService
import id.vern.antigravity.util.PermissionHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.TreeMap
import java.util.UUID
import java.util.concurrent.TimeUnit

data class CustomApiExecutionResult(
    val exitCode: Int,
    val finalText: String,
    val finalThinking: String? = null,
    val errorMessage: String? = null
)

object CustomApiExecutor {

    private const val MAX_TOOL_ROUNDS = 24
    private const val MAX_READ_CHARS = 32_000
    private const val MAX_READ_LINES = 350
    private const val MAX_CMD_OUTPUT_CHARS = 16_000
    private const val COMMAND_TIMEOUT_MS = 120_000L
    private const val MAX_IMAGE_BYTES = 4L * 1024L * 1024L

    private data class ToolCallRequest(
        val id: String,
        val name: String,
        val argumentsJson: String
    )

    private data class LlmTurnOutcome(
        val text: String,
        val thinking: String,
        val toolCalls: List<ToolCallRequest>,
        val errorMessage: String? = null
    )

    private class PendingOpenAiToolCall(
        var id: String = "",
        var name: String = "",
        val argsSb: StringBuilder = StringBuilder()
    )

    private class PendingAnthropicBlock(
        val type: String,
        val id: String = "",
        val name: String = "",
        val dataSb: StringBuilder = StringBuilder()
    )

    private class ThinkTagSplitter(
        private val onThinking: (String) -> Unit,
        private val onText: (String) -> Unit
    ) {
        private val pending = StringBuilder()
        private var inThink = false
        val thinkingSb = StringBuilder()
        val textSb = StringBuilder()

        fun push(chunk: String) {
            if (chunk.isEmpty()) return
            pending.append(chunk)
            drain(flushAll = false)
        }

        fun finish() {
            drain(flushAll = true)
        }

        private fun drain(flushAll: Boolean) {
            while (pending.isNotEmpty()) {
                if (!inThink) {
                    val idx = pending.indexOf("<think>")
                    if (idx >= 0) {
                        if (idx > 0) emitText(pending.substring(0, idx))
                        pending.delete(0, idx + 7)
                        inThink = true
                        continue
                    }
                    if (!flushAll && pending.length > 6) {
                        val safeEnd = pending.length - 6
                        emitText(pending.substring(0, safeEnd))
                        pending.delete(0, safeEnd)
                        break
                    }
                    if (flushAll) {
                        emitText(pending.toString())
                        pending.clear()
                    }
                    break
                } else {
                    val idx = pending.indexOf("</think>")
                    if (idx >= 0) {
                        if (idx > 0) emitThinking(pending.substring(0, idx))
                        pending.delete(0, idx + 8)
                        inThink = false
                        continue
                    }
                    if (!flushAll && pending.length > 7) {
                        val safeEnd = pending.length - 7
                        emitThinking(pending.substring(0, safeEnd))
                        pending.delete(0, safeEnd)
                        break
                    }
                    if (flushAll) {
                        emitThinking(pending.toString())
                        pending.clear()
                    }
                    break
                }
            }
        }

        private fun emitText(s: String) {
            if (s.isNotEmpty()) {
                textSb.append(s)
                onText(s)
            }
        }

        private fun emitThinking(s: String) {
            if (s.isNotEmpty()) {
                thinkingSb.append(s)
                onThinking(s)
            }
        }
    }

    suspend fun executeTurn(
        context: Context,
        baseUrl: String,
        apiKey: String,
        protocol: String,
        modelId: String,
        prompt: String,
        priorMessages: List<ChatMessage>,
        attachments: List<AttachedFile>,
        workingDir: File?,
        securityPreset: String,
        projectMemoryContext: String? = null,
        onPermissionRequest: suspend (PendingPermissionPrompt) -> String?,
        onStepUpdate: (AgentExecutionStep) -> Unit,
        onThinkingDelta: (String) -> Unit,
        onTextDelta: (String) -> Unit,
        onDiagnosticLog: (String) -> Unit
    ): CustomApiExecutionResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanModel = CustomApiModelsService.rawModelId(modelId).trim()
        if (cleanKey.isBlank()) {
            return@withContext CustomApiExecutionResult(
                exitCode = 1,
                finalText = "",
                errorMessage = "Custom API key is not configured. Open Settings -> Models to set your API key."
            )
        }
        if (cleanModel.isBlank()) {
            return@withContext CustomApiExecutionResult(
                exitCode = 1,
                finalText = "",
                errorMessage = "No Custom API model ID selected."
            )
        }

        val homeDir = File(context.filesDir, "home").apply { mkdirs() }
        val hasExtStorage = PermissionHelper.hasStoragePermission(context)
        val extRoot = runCatching { Environment.getExternalStorageDirectory() }.getOrNull()
        val rootDir = when {
            workingDir != null && workingDir.exists() && workingDir.isDirectory -> workingDir
            hasExtStorage && extRoot != null && extRoot.exists() -> extRoot
            else -> homeDir
        }

        val systemPrompt = buildSystemPrompt(
            rootDir = rootDir,
            extRoot = extRoot,
            hasStoragePermission = hasExtStorage,
            projectMemoryContext = projectMemoryContext
        )

        val useAnthropic = protocol.equals(CustomApiModelsService.PROTOCOL_ANTHROPIC, ignoreCase = true)
        var allowCommandsAlways = !securityPreset.equals("Request Review", ignoreCase = true)
        val accumulatedText = StringBuilder()
        val accumulatedThinking = StringBuilder()

        if (!useAnthropic) {
            val messages = buildOpenAiInitialMessages(
                systemPrompt = systemPrompt,
                priorMessages = priorMessages,
                currentPrompt = prompt,
                attachments = attachments
            )
            val tools = buildOpenAiToolsSchema()

            for (round in 1..MAX_TOOL_ROUNDS) {
                if (!currentCoroutineContext().isActive) throw CancellationException()

                val outcome = streamOpenAiChatCompletion(
                    endpoint = CustomApiModelsService.resolveChatCompletionsUrl(baseUrl),
                    apiKey = cleanKey,
                    modelId = cleanModel,
                    messages = messages,
                    tools = tools,
                    onThinkingDelta = { delta ->
                        accumulatedThinking.append(delta)
                        onThinkingDelta(delta)
                    },
                    onTextDelta = { delta ->
                        accumulatedText.append(delta)
                        onTextDelta(delta)
                    },
                    onDiagnosticLog = onDiagnosticLog
                )

                if (outcome.errorMessage != null) {
                    return@withContext CustomApiExecutionResult(
                        exitCode = 1,
                        finalText = accumulatedText.toString().trim(),
                        finalThinking = accumulatedThinking.toString().trim().ifBlank { null },
                        errorMessage = outcome.errorMessage
                    )
                }

                if (outcome.toolCalls.isEmpty()) {
                    return@withContext CustomApiExecutionResult(
                        exitCode = 0,
                        finalText = accumulatedText.toString().trim().ifBlank { outcome.text.trim() },
                        finalThinking = accumulatedThinking.toString().trim().ifBlank { null }
                    )
                }

                // Append assistant tool-call message
                val assistantMsg = JSONObject().apply {
                    put("role", "assistant")
                    put("content", if (outcome.text.isBlank()) JSONObject.NULL else outcome.text)
                    val tcArr = JSONArray()
                    outcome.toolCalls.forEach { tc ->
                        tcArr.put(JSONObject().apply {
                            put("id", tc.id)
                            put("type", "function")
                            put("function", JSONObject().apply {
                                put("name", tc.name)
                                put("arguments", tc.argumentsJson.ifBlank { "{}" })
                            })
                        })
                    }
                    put("tool_calls", tcArr)
                }
                messages.put(assistantMsg)

                // Execute tool calls
                for (tc in outcome.toolCalls) {
                    if (!currentCoroutineContext().isActive) throw CancellationException()
                    val (resultText, allowAlwaysUpdate) = executeToolCall(
                        context = context,
                        toolCall = tc,
                        rootDir = rootDir,
                        extRoot = extRoot,
                        homeDir = homeDir,
                        allowCommandsWithoutPrompt = allowCommandsAlways,
                        onPermissionRequest = onPermissionRequest,
                        onStepUpdate = onStepUpdate
                    )
                    if (allowAlwaysUpdate) allowCommandsAlways = true
                    messages.put(JSONObject().apply {
                        put("role", "tool")
                        put("tool_call_id", tc.id)
                        put("content", resultText)
                    })
                }
            }
        } else {
            val messages = buildAnthropicInitialMessages(
                priorMessages = priorMessages,
                currentPrompt = prompt,
                attachments = attachments
            )
            val tools = buildAnthropicToolsSchema()

            for (round in 1..MAX_TOOL_ROUNDS) {
                if (!currentCoroutineContext().isActive) throw CancellationException()

                val outcome = streamAnthropicMessages(
                    endpoint = CustomApiModelsService.resolveAnthropicMessagesUrl(baseUrl),
                    apiKey = cleanKey,
                    modelId = cleanModel,
                    systemPrompt = systemPrompt,
                    messages = messages,
                    tools = tools,
                    onThinkingDelta = { delta ->
                        accumulatedThinking.append(delta)
                        onThinkingDelta(delta)
                    },
                    onTextDelta = { delta ->
                        accumulatedText.append(delta)
                        onTextDelta(delta)
                    },
                    onDiagnosticLog = onDiagnosticLog
                )

                if (outcome.errorMessage != null) {
                    return@withContext CustomApiExecutionResult(
                        exitCode = 1,
                        finalText = accumulatedText.toString().trim(),
                        finalThinking = accumulatedThinking.toString().trim().ifBlank { null },
                        errorMessage = outcome.errorMessage
                    )
                }

                if (outcome.toolCalls.isEmpty()) {
                    return@withContext CustomApiExecutionResult(
                        exitCode = 0,
                        finalText = accumulatedText.toString().trim().ifBlank { outcome.text.trim() },
                        finalThinking = accumulatedThinking.toString().trim().ifBlank { null }
                    )
                }

                val assistantContent = JSONArray()
                if (outcome.text.isNotBlank()) {
                    assistantContent.put(JSONObject().apply {
                        put("type", "text")
                        put("text", outcome.text)
                    })
                }
                outcome.toolCalls.forEach { tc ->
                    val inputObj = try {
                        JSONObject(tc.argumentsJson.ifBlank { "{}" })
                    } catch (_: Exception) {
                        JSONObject()
                    }
                    assistantContent.put(JSONObject().apply {
                        put("type", "tool_use")
                        put("id", tc.id)
                        put("name", tc.name)
                        put("input", inputObj)
                    })
                }
                messages.put(JSONObject().apply {
                    put("role", "assistant")
                    put("content", assistantContent)
                })

                val toolResultsContent = JSONArray()
                for (tc in outcome.toolCalls) {
                    if (!currentCoroutineContext().isActive) throw CancellationException()
                    val (resultText, allowAlwaysUpdate) = executeToolCall(
                        context = context,
                        toolCall = tc,
                        rootDir = rootDir,
                        extRoot = extRoot,
                        homeDir = homeDir,
                        allowCommandsWithoutPrompt = allowCommandsAlways,
                        onPermissionRequest = onPermissionRequest,
                        onStepUpdate = onStepUpdate
                    )
                    if (allowAlwaysUpdate) allowCommandsAlways = true
                    toolResultsContent.put(JSONObject().apply {
                        put("type", "tool_result")
                        put("tool_use_id", tc.id)
                        put("content", resultText)
                    })
                }
                messages.put(JSONObject().apply {
                    put("role", "user")
                    put("content", toolResultsContent)
                })
            }
        }

        CustomApiExecutionResult(
            exitCode = 0,
            finalText = accumulatedText.toString().trim().ifBlank {
                "Reached maximum tool-call rounds ($MAX_TOOL_ROUNDS). Send a follow-up message to continue."
            },
            finalThinking = accumulatedThinking.toString().trim().ifBlank { null }
        )
    }

    suspend fun generateQuickTitle(
        baseUrl: String,
        apiKey: String,
        protocol: String,
        modelId: String,
        userPrompt: String,
        assistantResponse: String
    ): String? = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        val cleanModel = CustomApiModelsService.rawModelId(modelId).trim()
        if (cleanKey.isBlank() || cleanModel.isBlank()) return@withContext null

        val titlePrompt = buildString {
            appendLine("Create a short, natural conversation title (3 to 6 words).")
            appendLine("Reply with ONLY the title. No quotes, no markdown, no trailing period.")
            appendLine()
            appendLine("User: ${userPrompt.trim().take(360)}")
            if (assistantResponse.isNotBlank()) {
                appendLine("Assistant: ${assistantResponse.trim().take(420)}")
            }
        }

        val useAnthropic = protocol.equals(CustomApiModelsService.PROTOCOL_ANTHROPIC, ignoreCase = true)
        var conn: HttpURLConnection? = null
        try {
            if (!useAnthropic) {
                val url = URL(CustomApiModelsService.resolveChatCompletionsUrl(baseUrl))
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Authorization", "Bearer $cleanKey")
                }
                val payload = JSONObject().apply {
                    put("model", cleanModel)
                    put("stream", false)
                    put("max_tokens", 48)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", titlePrompt)
                        })
                    })
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
                if (conn.responseCode !in 200..299) return@withContext null
                val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                val json = JSONObject(body)
                val raw = json.optJSONArray("choices")?.optJSONObject(0)
                    ?.optJSONObject("message")?.optString("content").orEmpty()
                id.vern.antigravity.service.ConversationTitleGenerator.sanitizeGeneratedTitle(raw)
            } else {
                val url = URL(CustomApiModelsService.resolveAnthropicMessagesUrl(baseUrl))
                conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 10_000
                    readTimeout = 15_000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("x-api-key", cleanKey)
                    setRequestProperty("anthropic-version", "2023-06-01")
                }
                val payload = JSONObject().apply {
                    put("model", cleanModel)
                    put("max_tokens", 48)
                    put("stream", false)
                    put("messages", JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", titlePrompt)
                        })
                    })
                }
                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }
                if (conn.responseCode !in 200..299) return@withContext null
                val body = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                val json = JSONObject(body)
                val arr = json.optJSONArray("content") ?: return@withContext null
                val raw = (0 until arr.length())
                    .mapNotNull { arr.optJSONObject(it) }
                    .firstOrNull { it.optString("type") == "text" }
                    ?.optString("text").orEmpty()
                id.vern.antigravity.service.ConversationTitleGenerator.sanitizeGeneratedTitle(raw)
            }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildSystemPrompt(
        rootDir: File,
        extRoot: File?,
        hasStoragePermission: Boolean,
        projectMemoryContext: String?
    ): String = buildString {
        appendLine("You are an autonomous AI assistant running inside Antigravity for Android.")
        appendLine("Active workspace directory: ${rootDir.absolutePath}")
        if (extRoot != null) {
            appendLine("Android File Manager root (/sdcard): ${extRoot.absolutePath} (All Files Access: ${if (hasStoragePermission) "GRANTED" else "NOT GRANTED"})")
        }
        appendLine("Available tools: list_files, read_file, write_file, edit_file, search_files, run_command.")
        appendLine("Rules:")
        appendLine("- Always inspect files before editing when modifying existing files.")
        appendLine("- You can read and write files in the active workspace or Android File Manager paths (such as /sdcard/Download, /sdcard/Documents, /sdcard/Movies) when storage access is granted.")
        appendLine("- Use run_command for shell tasks, git, python3, or ffmpeg operations inside the Linux userspace.")
        appendLine("- Be accurate and report only paths, outputs, and results you actually observed.")
        if (!projectMemoryContext.isNullOrBlank()) {
            appendLine()
            appendLine(projectMemoryContext.take(6000))
        }
    }

    private fun buildOpenAiInitialMessages(
        systemPrompt: String,
        priorMessages: List<ChatMessage>,
        currentPrompt: String,
        attachments: List<AttachedFile>
    ): JSONArray {
        val arr = JSONArray()
        arr.put(JSONObject().apply {
            put("role", "system")
            put("content", systemPrompt)
        })

        val usableHistory = priorMessages
            .filter {
                (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) &&
                    it.status != MessageStatus.SENDING &&
                    it.content.isNotBlank()
            }
            .takeLast(14)

        for (msg in usableHistory) {
            arr.put(JSONObject().apply {
                put("role", if (msg.role == MessageRole.USER) "user" else "assistant")
                put("content", msg.content.take(6000))
            })
        }

        val imageParts = encodeAttachedImagesForOpenAi(attachments)
        if (imageParts.isEmpty()) {
            arr.put(JSONObject().apply {
                put("role", "user")
                put("content", currentPrompt)
            })
        } else {
            val contentParts = JSONArray().apply {
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", currentPrompt)
                })
                imageParts.forEach { put(it) }
            }
            arr.put(JSONObject().apply {
                put("role", "user")
                put("content", contentParts)
            })
        }
        return arr
    }

    private fun buildAnthropicInitialMessages(
        priorMessages: List<ChatMessage>,
        currentPrompt: String,
        attachments: List<AttachedFile>
    ): JSONArray {
        val arr = JSONArray()
        val usableHistory = priorMessages
            .filter {
                (it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT) &&
                    it.status != MessageStatus.SENDING &&
                    it.content.isNotBlank()
            }
            .takeLast(14)

        var lastRole = ""
        for (msg in usableHistory) {
            val role = if (msg.role == MessageRole.USER) "user" else "assistant"
            // Anthropic requires strictly alternating user/assistant messages starting with user
            if (lastRole.isEmpty() && role != "user") continue
            if (role == lastRole && arr.length() > 0) {
                val prev = arr.getJSONObject(arr.length() - 1)
                prev.put("content", prev.optString("content") + "\n\n" + msg.content.take(4000))
            } else {
                arr.put(JSONObject().apply {
                    put("role", role)
                    put("content", msg.content.take(6000))
                })
                lastRole = role
            }
        }
        if (lastRole == "user" && arr.length() > 0) {
            arr.put(JSONObject().apply {
                put("role", "assistant")
                put("content", "Understood.")
            })
        }

        val imageParts = encodeAttachedImagesForAnthropic(attachments)
        if (imageParts.isEmpty()) {
            arr.put(JSONObject().apply {
                put("role", "user")
                put("content", currentPrompt)
            })
        } else {
            val contentParts = JSONArray().apply {
                imageParts.forEach { put(it) }
                put(JSONObject().apply {
                    put("type", "text")
                    put("text", currentPrompt)
                })
            }
            arr.put(JSONObject().apply {
                put("role", "user")
                put("content", contentParts)
            })
        }
        return arr
    }

    private fun encodeAttachedImagesForOpenAi(attachments: List<AttachedFile>): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        for (att in attachments) {
            if (!att.mimeType.startsWith("image/", ignoreCase = true)) continue
            val b64 = readAttachmentBase64(att) ?: continue
            out.add(JSONObject().apply {
                put("type", "image_url")
                put("image_url", JSONObject().apply {
                    put("url", "data:${att.mimeType};base64,$b64")
                })
            })
        }
        return out
    }

    private fun encodeAttachedImagesForAnthropic(attachments: List<AttachedFile>): List<JSONObject> {
        val out = mutableListOf<JSONObject>()
        for (att in attachments) {
            if (!att.mimeType.startsWith("image/", ignoreCase = true)) continue
            val b64 = readAttachmentBase64(att) ?: continue
            out.add(JSONObject().apply {
                put("type", "image")
                put("source", JSONObject().apply {
                    put("type", "base64")
                    put("media_type", att.mimeType)
                    put("data", b64)
                })
            })
        }
        return out
    }

    private fun readAttachmentBase64(att: AttachedFile): String? {
        val f = att.localPath?.let { File(it) } ?: return null
        if (!f.exists() || !f.isFile || f.length() <= 0L || f.length() > MAX_IMAGE_BYTES) return null
        return runCatching {
            Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
        }.getOrNull()
    }

    private fun buildToolSpecs(): List<Triple<String, String, JSONObject>> {
        fun prop(type: String, desc: String): JSONObject = JSONObject().apply {
            put("type", type)
            put("description", desc)
        }
        return listOf(
            Triple(
                "list_files",
                "List files and subdirectories inside a directory.",
                JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("path", prop("string", "Directory path (relative to workspace, or absolute like /sdcard/Download). Defaults to workspace root."))
                        put("recursive", prop("boolean", "Whether to list recursively (up to max_entries)."))
                        put("max_entries", prop("integer", "Maximum entries to return (default 100)."))
                    })
                }
            ),
            Triple(
                "read_file",
                "Read a UTF-8 text file with line numbers.",
                JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("path", prop("string", "File path to read."))
                        put("start_line", prop("integer", "1-based start line (optional)."))
                        put("end_line", prop("integer", "1-based end line inclusive (optional)."))
                    })
                    put("required", JSONArray().put("path"))
                }
            ),
            Triple(
                "write_file",
                "Create, overwrite, or append to a text file (creates parent directories automatically).",
                JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("path", prop("string", "Destination file path."))
                        put("content", prop("string", "Text content to write."))
                        put("append", prop("boolean", "If true, append to existing file instead of overwriting."))
                    })
                    put("required", JSONArray().put("path").put("content"))
                }
            ),
            Triple(
                "edit_file",
                "Replace an exact snippet inside an existing text file.",
                JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("path", prop("string", "Target file path."))
                        put("old_text", prop("string", "Exact existing text to replace."))
                        put("new_text", prop("string", "Replacement text."))
                    })
                    put("required", JSONArray().put("path").put("old_text").put("new_text"))
                }
            ),
            Triple(
                "search_files",
                "Search filenames or text content inside a directory.",
                JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("query", prop("string", "Text or filename substring to search for."))
                        put("path", prop("string", "Root directory to search (defaults to workspace)."))
                    })
                    put("required", JSONArray().put("query"))
                }
            ),
            Triple(
                "run_command",
                "Execute a shell command in the workspace using the built-in Linux userspace (bash, python3, git, ffmpeg, etc.).",
                JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject().apply {
                        put("command", prop("string", "Shell command string to run."))
                    })
                    put("required", JSONArray().put("command"))
                }
            )
        )
    }

    private fun buildOpenAiToolsSchema(): JSONArray {
        val arr = JSONArray()
        for ((name, desc, params) in buildToolSpecs()) {
            arr.put(JSONObject().apply {
                put("type", "function")
                put("function", JSONObject().apply {
                    put("name", name)
                    put("description", desc)
                    put("parameters", params)
                })
            })
        }
        return arr
    }

    private fun buildAnthropicToolsSchema(): JSONArray {
        val arr = JSONArray()
        for ((name, desc, params) in buildToolSpecs()) {
            arr.put(JSONObject().apply {
                put("name", name)
                put("description", desc)
                put("input_schema", params)
            })
        }
        return arr
    }

    private suspend fun streamOpenAiChatCompletion(
        endpoint: String,
        apiKey: String,
        modelId: String,
        messages: JSONArray,
        tools: JSONArray,
        onThinkingDelta: (String) -> Unit,
        onTextDelta: (String) -> Unit,
        onDiagnosticLog: (String) -> Unit
    ): LlmTurnOutcome {
        var conn: HttpURLConnection? = null
        val jobHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { conn?.disconnect() }
        }
        try {
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 180_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream, application/json")
                setRequestProperty("Authorization", "Bearer $apiKey")
            }

            val payload = JSONObject().apply {
                put("model", modelId)
                put("messages", messages)
                put("tools", tools)
                put("tool_choice", "auto")
                put("stream", true)
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = (conn.errorStream ?: conn.inputStream)?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                val detail = CustomApiModelsService.extractErrorMessage(errBody).ifBlank { "HTTP $code" }
                onDiagnosticLog("Custom API error ($code): $detail")
                return LlmTurnOutcome("", "", emptyList(), "API error ($code): $detail")
            }

            val splitter = ThinkTagSplitter(onThinking = onThinkingDelta, onText = onTextDelta)
            val directReasoningSb = StringBuilder()
            val pendingCalls = TreeMap<Int, PendingOpenAiToolCall>()
            val rawNonStreamSb = StringBuilder()
            var sawSseEvent = false

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    if (trimmed.startsWith("data:")) {
                        sawSseEvent = true
                        val data = trimmed.removePrefix("data:").trim()
                        if (data == "[DONE]") break
                        val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        val errObj = obj.optJSONObject("error")
                        if (errObj != null) {
                            val msg = errObj.optString("message").ifBlank { data }
                            return LlmTurnOutcome("", "", emptyList(), "API error: $msg")
                        }
                        val choice = obj.optJSONArray("choices")?.optJSONObject(0) ?: continue
                        val delta = choice.optJSONObject("delta") ?: choice.optJSONObject("message") ?: continue

                        val reasoning = delta.optString("reasoning_content", "")
                            .ifEmpty { delta.optString("reasoning", "") }
                        if (reasoning.isNotEmpty()) {
                            directReasoningSb.append(reasoning)
                            onThinkingDelta(reasoning)
                        }

                        if (!delta.isNull("content")) {
                            val contentChunk = delta.optString("content", "")
                            if (contentChunk.isNotEmpty()) {
                                splitter.push(contentChunk)
                            }
                        }

                        val tcArr = delta.optJSONArray("tool_calls")
                        if (tcArr != null) {
                            for (i in 0 until tcArr.length()) {
                                val tcObj = tcArr.optJSONObject(i) ?: continue
                                val idx = tcObj.optInt("index", i)
                                val entry = pendingCalls.getOrPut(idx) { PendingOpenAiToolCall() }
                                val id = tcObj.optString("id", "")
                                if (id.isNotBlank()) entry.id = id
                                val fn = tcObj.optJSONObject("function")
                                if (fn != null) {
                                    val name = fn.optString("name", "")
                                    if (name.isNotBlank()) entry.name += name
                                    val argsPart = fn.optString("arguments", "")
                                    if (argsPart.isNotEmpty()) entry.argsSb.append(argsPart)
                                }
                            }
                        }
                    } else if (!sawSseEvent) {
                        rawNonStreamSb.append(line).append('\n')
                    }
                }
            }

            if (!sawSseEvent && rawNonStreamSb.isNotBlank()) {
                val obj = runCatching { JSONObject(rawNonStreamSb.toString()) }.getOrNull()
                if (obj != null) {
                    val errObj = obj.optJSONObject("error")
                    if (errObj != null) {
                        return LlmTurnOutcome("", "", emptyList(), "API error: ${errObj.optString("message").ifBlank { rawNonStreamSb.toString().take(300) }}")
                    }
                    val msg = obj.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
                    if (msg != null) {
                        val reasoning = msg.optString("reasoning_content", "").ifEmpty { msg.optString("reasoning", "") }
                        if (reasoning.isNotEmpty()) {
                            directReasoningSb.append(reasoning)
                            onThinkingDelta(reasoning)
                        }
                        if (!msg.isNull("content")) {
                            splitter.push(msg.optString("content", ""))
                        }
                        val tcArr = msg.optJSONArray("tool_calls")
                        if (tcArr != null) {
                            for (i in 0 until tcArr.length()) {
                                val tcObj = tcArr.optJSONObject(i) ?: continue
                                val fn = tcObj.optJSONObject("function") ?: continue
                                val entry = pendingCalls.getOrPut(i) { PendingOpenAiToolCall() }
                                entry.id = tcObj.optString("id").ifBlank { "call_${UUID.randomUUID().toString().take(8)}" }
                                entry.name = fn.optString("name", "")
                                entry.argsSb.append(fn.optString("arguments", "{}"))
                            }
                        }
                    }
                }
            }

            splitter.finish()
            val combinedThinking = buildString {
                if (directReasoningSb.isNotEmpty()) append(directReasoningSb)
                if (splitter.thinkingSb.isNotEmpty()) {
                    if (isNotEmpty()) append("\n\n")
                    append(splitter.thinkingSb)
                }
            }
            val resolvedCalls = pendingCalls.values
                .filter { it.name.isNotBlank() }
                .mapIndexed { idx, p ->
                    ToolCallRequest(
                        id = p.id.ifBlank { "call_${idx}_${UUID.randomUUID().toString().take(6)}" },
                        name = p.name.trim(),
                        argumentsJson = p.argsSb.toString().trim()
                    )
                }
            return LlmTurnOutcome(
                text = splitter.textSb.toString(),
                thinking = combinedThinking,
                toolCalls = resolvedCalls
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onDiagnosticLog("Custom API request failed: ${e.message}")
            return LlmTurnOutcome("", "", emptyList(), "Connection error: ${e.message ?: "Unknown error"}")
        } finally {
            jobHandle?.dispose()
            runCatching { conn?.disconnect() }
        }
    }

    private suspend fun streamAnthropicMessages(
        endpoint: String,
        apiKey: String,
        modelId: String,
        systemPrompt: String,
        messages: JSONArray,
        tools: JSONArray,
        onThinkingDelta: (String) -> Unit,
        onTextDelta: (String) -> Unit,
        onDiagnosticLog: (String) -> Unit
    ): LlmTurnOutcome {
        var conn: HttpURLConnection? = null
        val jobHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { conn?.disconnect() }
        }
        try {
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 20_000
                readTimeout = 180_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream, application/json")
                setRequestProperty("x-api-key", apiKey)
                setRequestProperty("anthropic-version", "2023-06-01")
            }

            val payload = JSONObject().apply {
                put("model", modelId)
                put("max_tokens", 8192)
                put("system", systemPrompt)
                put("messages", messages)
                put("tools", tools)
                put("stream", true)
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(payload.toString()) }

            val code = conn.responseCode
            if (code !in 200..299) {
                val errBody = (conn.errorStream ?: conn.inputStream)?.let {
                    BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() }
                }.orEmpty()
                val detail = CustomApiModelsService.extractErrorMessage(errBody).ifBlank { "HTTP $code" }
                onDiagnosticLog("Anthropic API error ($code): $detail")
                return LlmTurnOutcome("", "", emptyList(), "API error ($code): $detail")
            }

            val splitter = ThinkTagSplitter(onThinking = onThinkingDelta, onText = onTextDelta)
            val directThinkingSb = StringBuilder()
            val blocks = TreeMap<Int, PendingAnthropicBlock>()
            val rawNonStreamSb = StringBuilder()
            var sawSseEvent = false

            BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { reader ->
                while (currentCoroutineContext().isActive) {
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (trimmed.isEmpty() || trimmed.startsWith("event:")) continue
                    if (trimmed.startsWith("data:")) {
                        sawSseEvent = true
                        val data = trimmed.removePrefix("data:").trim()
                        val obj = runCatching { JSONObject(data) }.getOrNull() ?: continue
                        when (obj.optString("type")) {
                            "error" -> {
                                val msg = obj.optJSONObject("error")?.optString("message").orEmpty().ifBlank { data }
                                return LlmTurnOutcome("", "", emptyList(), "API error: $msg")
                            }
                            "content_block_start" -> {
                                val idx = obj.optInt("index", blocks.size)
                                val cb = obj.optJSONObject("content_block") ?: continue
                                val bType = cb.optString("type")
                                blocks[idx] = PendingAnthropicBlock(
                                    type = bType,
                                    id = cb.optString("id", ""),
                                    name = cb.optString("name", "")
                                )
                            }
                            "content_block_delta" -> {
                                val idx = obj.optInt("index", 0)
                                val delta = obj.optJSONObject("delta") ?: continue
                                when (delta.optString("type")) {
                                    "text_delta" -> {
                                        val txt = delta.optString("text", "")
                                        if (txt.isNotEmpty()) splitter.push(txt)
                                    }
                                    "thinking_delta" -> {
                                        val th = delta.optString("thinking", "")
                                        if (th.isNotEmpty()) {
                                            directThinkingSb.append(th)
                                            onThinkingDelta(th)
                                        }
                                    }
                                    "input_json_delta" -> {
                                        val part = delta.optString("partial_json", "")
                                        if (part.isNotEmpty()) {
                                            blocks[idx]?.dataSb?.append(part)
                                        }
                                    }
                                }
                            }
                        }
                    } else if (!sawSseEvent) {
                        rawNonStreamSb.append(line).append('\n')
                    }
                }
            }

            if (!sawSseEvent && rawNonStreamSb.isNotBlank()) {
                val obj = runCatching { JSONObject(rawNonStreamSb.toString()) }.getOrNull()
                if (obj != null) {
                    val errObj = obj.optJSONObject("error")
                    if (errObj != null) {
                        return LlmTurnOutcome("", "", emptyList(), "API error: ${errObj.optString("message").ifBlank { rawNonStreamSb.toString().take(300) }}")
                    }
                    val contentArr = obj.optJSONArray("content")
                    if (contentArr != null) {
                        for (i in 0 until contentArr.length()) {
                            val cb = contentArr.optJSONObject(i) ?: continue
                            when (cb.optString("type")) {
                                "thinking" -> {
                                    val th = cb.optString("thinking", "")
                                    if (th.isNotEmpty()) {
                                        directThinkingSb.append(th)
                                        onThinkingDelta(th)
                                    }
                                }
                                "text" -> {
                                    val txt = cb.optString("text", "")
                                    if (txt.isNotEmpty()) splitter.push(txt)
                                }
                                "tool_use" -> {
                                    blocks[i] = PendingAnthropicBlock(
                                        type = "tool_use",
                                        id = cb.optString("id", "toolu_${UUID.randomUUID().toString().take(8)}"),
                                        name = cb.optString("name", ""),
                                        dataSb = StringBuilder(cb.optJSONObject("input")?.toString() ?: "{}")
                                    )
                                }
                            }
                        }
                    }
                }
            }

            splitter.finish()
            val combinedThinking = buildString {
                if (directThinkingSb.isNotEmpty()) append(directThinkingSb)
                if (splitter.thinkingSb.isNotEmpty()) {
                    if (isNotEmpty()) append("\n\n")
                    append(splitter.thinkingSb)
                }
            }
            val resolvedCalls = blocks.values
                .filter { it.type == "tool_use" && it.name.isNotBlank() }
                .mapIndexed { idx, b ->
                    ToolCallRequest(
                        id = b.id.ifBlank { "toolu_${idx}_${UUID.randomUUID().toString().take(6)}" },
                        name = b.name.trim(),
                        argumentsJson = b.dataSb.toString().trim().ifBlank { "{}" }
                    )
                }
            return LlmTurnOutcome(
                text = splitter.textSb.toString(),
                thinking = combinedThinking,
                toolCalls = resolvedCalls
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            onDiagnosticLog("Anthropic API request failed: ${e.message}")
            return LlmTurnOutcome("", "", emptyList(), "Connection error: ${e.message ?: "Unknown error"}")
        } finally {
            jobHandle?.dispose()
            runCatching { conn?.disconnect() }
        }
    }

    private suspend fun executeToolCall(
        context: Context,
        toolCall: ToolCallRequest,
        rootDir: File,
        extRoot: File?,
        homeDir: File,
        allowCommandsWithoutPrompt: Boolean,
        onPermissionRequest: suspend (PendingPermissionPrompt) -> String?,
        onStepUpdate: (AgentExecutionStep) -> Unit
    ): Pair<String, Boolean> {
        val args = runCatching { JSONObject(toolCall.argumentsJson.ifBlank { "{}" }) }.getOrDefault(JSONObject())
        val stepId = "custom_${toolCall.id}_${System.nanoTime()}"
        var grantAlways = false

        when (toolCall.name) {
            "list_files" -> {
                val rawPath = args.optString("path", "").trim()
                val recursive = args.optBoolean("recursive", false)
                val maxEntries = args.optInt("max_entries", 100).coerceIn(1, 500)
                val (target, accessErr) = resolveAccessibleFile(context, rawPath, rootDir, extRoot, homeDir)
                val displayName = target?.name?.ifBlank { target.absolutePath } ?: rawPath.ifBlank { rootDir.name }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.ANALYZED, title = displayName, filePath = target?.absolutePath, isCompleted = false))
                val res = if (accessErr != null || target == null) {
                    accessErr ?: "Invalid path"
                } else if (!target.exists() || !target.isDirectory) {
                    "Directory does not exist: ${target.absolutePath}"
                } else {
                    val entries = mutableListOf<String>()
                    fun walk(dir: File, depth: Int) {
                        val children = dir.listFiles()?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() })) ?: return
                        for (child in children) {
                            if (entries.size >= maxEntries) return
                            if (child.name == ".git" || child.name == "node_modules") continue
                            val rel = runCatching { child.relativeTo(target).path }.getOrDefault(child.name)
                            if (child.isDirectory) {
                                entries.add("[DIR]  $rel/")
                                if (recursive && depth < 4) walk(child, depth + 1)
                            } else {
                                entries.add("[FILE] $rel (${formatBytes(child.length())})")
                            }
                        }
                    }
                    walk(target, 0)
                    buildString {
                        appendLine("Directory: ${target.absolutePath}")
                        if (entries.isEmpty()) {
                            appendLine("(empty)")
                        } else {
                            entries.forEach { appendLine(it) }
                            if (entries.size >= maxEntries) appendLine("... (truncated at $maxEntries entries)")
                        }
                    }
                }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.ANALYZED, title = displayName, detail = res.take(2000), filePath = target?.absolutePath, isCompleted = true))
                return Pair(res, false)
            }

            "read_file" -> {
                val rawPath = args.optString("path", "").trim()
                val startLine = args.optInt("start_line", 1).coerceAtLeast(1)
                val endLineOpt = if (args.has("end_line")) args.optInt("end_line", startLine + MAX_READ_LINES - 1) else (startLine + MAX_READ_LINES - 1)
                val (target, accessErr) = resolveAccessibleFile(context, rawPath, rootDir, extRoot, homeDir)
                val displayName = target?.name ?: rawPath.substringAfterLast('/').ifBlank { "file" }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.ANALYZED, title = displayName, filePath = target?.absolutePath, isCompleted = false))

                val res: String
                var linesTag: String? = null
                if (accessErr != null || target == null) {
                    res = accessErr ?: "Invalid path"
                } else if (!target.exists() || !target.isFile) {
                    res = "File not found: ${target.absolutePath}"
                } else if (isLikelyBinary(target)) {
                    res = "Binary file: ${target.absolutePath} (${formatBytes(target.length())}). Use run_command (e.g., ffprobe/python3) to inspect media/binary metadata."
                } else {
                    val allLines = runCatching { target.readLines(Charsets.UTF_8) }.getOrElse {
                        onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.ANALYZED, title = displayName, detail = it.message, filePath = target.absolutePath, isCompleted = true))
                        return Pair("Failed to read file: ${it.message}", false)
                    }
                    val total = allLines.size
                    val sIdx = (startLine - 1).coerceAtMost(total)
                    val eIdx = endLineOpt.coerceAtMost(total).coerceAtLeast(sIdx)
                    linesTag = if (total > 0) "#L$startLine-$eIdx" else null
                    val sb = StringBuilder()
                    sb.appendLine("File: ${target.absolutePath} ($total lines)")
                    for (i in sIdx until eIdx) {
                        val lineText = "${i + 1}: ${allLines[i]}"
                        if (sb.length + lineText.length + 1 > MAX_READ_CHARS) {
                            sb.appendLine("... [truncated at $MAX_READ_CHARS chars]")
                            break
                        }
                        sb.appendLine(lineText)
                    }
                    res = sb.toString()
                }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.ANALYZED, title = displayName, lines = linesTag, detail = res.take(2000), filePath = target?.absolutePath, isCompleted = true))
                return Pair(res, false)
            }

            "write_file" -> {
                val rawPath = args.optString("path", "").trim()
                val content = args.optString("content", "")
                val append = args.optBoolean("append", false)
                val (target, accessErr) = resolveAccessibleFile(context, rawPath, rootDir, extRoot, homeDir)
                val displayName = target?.name ?: rawPath.substringAfterLast('/').ifBlank { "file" }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, filePath = target?.absolutePath, isCompleted = false))

                if (accessErr != null || target == null) {
                    val err = accessErr ?: "Invalid path"
                    onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, detail = err, filePath = target?.absolutePath, isCompleted = true))
                    return Pair(err, false)
                }

                val res: String
                var diffBadge: String? = null
                try {
                    target.parentFile?.mkdirs()
                    val prevLines = if (target.exists() && target.isFile) runCatching { target.readLines(Charsets.UTF_8).size }.getOrDefault(0) else 0
                    if (append && target.exists()) {
                        target.appendText(content, Charsets.UTF_8)
                    } else {
                        target.writeText(content, Charsets.UTF_8)
                    }
                    val newLines = content.lines().size
                    diffBadge = if (append) "+$newLines -0" else "+$newLines -$prevLines"
                    res = "Successfully ${if (append) "appended to" else "wrote"} ${target.absolutePath} (${formatBytes(target.length())}, $newLines lines)."
                } catch (e: Exception) {
                    res = "Failed to write ${target.absolutePath}: ${e.message}"
                }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, diff = diffBadge, detail = res, filePath = target.absolutePath, isCompleted = true))
                return Pair(res, false)
            }

            "edit_file" -> {
                val rawPath = args.optString("path", "").trim()
                val oldText = args.optString("old_text", "")
                val newText = args.optString("new_text", "")
                val (target, accessErr) = resolveAccessibleFile(context, rawPath, rootDir, extRoot, homeDir)
                val displayName = target?.name ?: rawPath.substringAfterLast('/').ifBlank { "file" }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, filePath = target?.absolutePath, isCompleted = false))

                if (accessErr != null || target == null) {
                    val err = accessErr ?: "Invalid path"
                    onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, detail = err, filePath = target?.absolutePath, isCompleted = true))
                    return Pair(err, false)
                }
                if (!target.exists() || !target.isFile) {
                    val err = "File not found: ${target.absolutePath}"
                    onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, detail = err, filePath = target.absolutePath, isCompleted = true))
                    return Pair(err, false)
                }
                if (oldText.isEmpty()) {
                    val err = "old_text cannot be empty"
                    onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, detail = err, filePath = target.absolutePath, isCompleted = true))
                    return Pair(err, false)
                }

                val res: String
                var diffBadge: String? = null
                try {
                    val fullText = target.readText(Charsets.UTF_8)
                    val idx = fullText.indexOf(oldText)
                    if (idx < 0) {
                        res = "old_text was not found in ${target.absolutePath}. Read the file first and match exact text."
                    } else if (fullText.indexOf(oldText, idx + oldText.length) >= 0) {
                        res = "old_text matched multiple locations in ${target.absolutePath}. Provide more surrounding context."
                    } else {
                        val updated = fullText.replaceRange(idx, idx + oldText.length, newText)
                        target.writeText(updated, Charsets.UTF_8)
                        val added = newText.lines().size
                        val removed = oldText.lines().size
                        diffBadge = "+$added -$removed"
                        res = "Edited ${target.absolutePath} ($diffBadge lines)."
                    }
                } catch (e: Exception) {
                    res = "Failed to edit ${target.absolutePath}: ${e.message}"
                }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.EDITED, title = displayName, diff = diffBadge, detail = res, filePath = target.absolutePath, isCompleted = true))
                return Pair(res, false)
            }

            "search_files" -> {
                val query = args.optString("query", "").trim()
                val rawPath = args.optString("path", "").trim()
                val (target, accessErr) = resolveAccessibleFile(context, rawPath, rootDir, extRoot, homeDir)
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.SEARCH, title = query.ifBlank { "*" }, isCompleted = false))

                val res = if (query.isBlank()) {
                    "Search query cannot be empty."
                } else if (accessErr != null || target == null || !target.exists()) {
                    accessErr ?: "Search directory not found: ${target?.absolutePath ?: rawPath}"
                } else {
                    val matches = mutableListOf<String>()
                    val maxMatches = 80
                    fun scan(dir: File, depth: Int) {
                        if (matches.size >= maxMatches || depth > 6) return
                        val children = dir.listFiles() ?: return
                        for (child in children) {
                            if (matches.size >= maxMatches) return
                            if (child.name == ".git" || child.name == "node_modules" || child.name == "build") continue
                            val rel = runCatching { child.relativeTo(target).path }.getOrDefault(child.name)
                            if (child.name.contains(query, ignoreCase = true)) {
                                matches.add("[NAME] $rel")
                            }
                            if (child.isDirectory) {
                                scan(child, depth + 1)
                            } else if (!isLikelyBinary(child) && child.length() <= 512 * 1024) {
                                runCatching {
                                    var lineNum = 0
                                    child.forEachLine(Charsets.UTF_8) { line ->
                                        lineNum++
                                        if (matches.size < maxMatches && line.contains(query, ignoreCase = true)) {
                                            matches.add("$rel:$lineNum: ${line.trim().take(140)}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (target.isDirectory) scan(target, 0)
                    if (matches.isEmpty()) "No matches found for '$query' in ${target.absolutePath}"
                    else matches.joinToString("\n")
                }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.SEARCH, title = query.ifBlank { "*" }, detail = res.take(2000), isCompleted = true))
                return Pair(res, false)
            }

            "run_command" -> {
                val command = args.optString("command", "").trim()
                if (command.isBlank()) {
                    return Pair("command cannot be empty", false)
                }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.COMMAND, title = command, isCompleted = false))

                if (!allowCommandsWithoutPrompt) {
                    val choice = onPermissionRequest(
                        PendingPermissionPrompt(
                            id = stepId,
                            title = "Run Shell Command",
                            detail = command,
                            options = listOf(
                                AcpPermissionOption("allow_once", "Allow Once", "allow"),
                                AcpPermissionOption("allow_always", "Allow Always (this turn)", "allow"),
                                AcpPermissionOption("deny", "Deny", "reject")
                            )
                        )
                    )
                    if (choice == "allow_always") {
                        grantAlways = true
                    } else if (choice != "allow_once") {
                        val denied = "Command denied by user: $command"
                        onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.COMMAND, title = command, detail = denied, isCompleted = true))
                        return Pair(denied, false)
                    }
                }

                val outSb = StringBuilder()
                val exit = runWorkspaceCommandCancellable(
                    context = context,
                    command = command,
                    workingDir = rootDir
                ) { line ->
                    if (outSb.length < MAX_CMD_OUTPUT_CHARS) {
                        outSb.append(line).append('\n')
                    }
                }
                val resultText = buildString {
                    appendLine("Exit code: $exit")
                    val out = outSb.toString().trim()
                    if (out.isNotEmpty()) appendLine(out)
                }
                onStepUpdate(AgentExecutionStep(id = stepId, kind = AgentStepKind.COMMAND, title = command, detail = resultText.take(3000), isCompleted = true))
                return Pair(resultText, grantAlways)
            }

            else -> {
                return Pair("Unknown tool: ${toolCall.name}", false)
            }
        }
    }

    private fun resolveAccessibleFile(
        context: Context,
        rawPath: String,
        rootDir: File,
        extRoot: File?,
        homeDir: File
    ): Pair<File?, String?> {
        val cleaned = rawPath.trim()
        val resolved = try {
            when {
                cleaned.isEmpty() -> rootDir.canonicalFile
                cleaned == "~" -> homeDir.canonicalFile
                cleaned.startsWith("~/") -> File(homeDir, cleaned.removePrefix("~/")).canonicalFile
                cleaned == "/sdcard" || cleaned.startsWith("/sdcard/") -> {
                    val base = extRoot ?: File("/storage/emulated/0")
                    val rel = cleaned.removePrefix("/sdcard").trimStart('/')
                    if (rel.isEmpty()) base.canonicalFile else File(base, rel).canonicalFile
                }
                cleaned.startsWith("/") -> File(cleaned).canonicalFile
                else -> File(rootDir, cleaned).canonicalFile
            }
        } catch (e: Exception) {
            return Pair(null, "Invalid file path '$rawPath': ${e.message}")
        }

        val filesRoot = context.filesDir.canonicalFile
        val inPrivate = isUnderDir(resolved, filesRoot)
        val inWorkspace = isUnderDir(resolved, rootDir.canonicalFile)
        val inExternal = extRoot != null && isUnderDir(resolved, extRoot.canonicalFile)

        if (!inPrivate && !inWorkspace && inExternal && !PermissionHelper.hasStoragePermission(context)) {
            return Pair(
                resolved,
                "All Files Access permission is required to read/write File Manager path ${resolved.absolutePath}. Enable it in Android Settings -> Apps -> Antigravity -> Permissions."
            )
        }
        return Pair(resolved, null)
    }

    private fun isUnderDir(target: File, dir: File): Boolean {
        val t = target.absolutePath
        val d = dir.absolutePath.trimEnd('/')
        return t == d || t.startsWith("$d/")
    }

    private fun isLikelyBinary(file: File): Boolean {
        val ext = file.extension.lowercase()
        val binaryExts = setOf(
            "mp4", "mkv", "mov", "avi", "webm", "mp3", "wav", "aac", "flac", "ogg",
            "png", "jpg", "jpeg", "gif", "webp", "bmp", "ico", "pdf",
            "zip", "tar", "gz", "7z", "rar", "apk", "jar", "so", "bin", "exe", "db", "sqlite"
        )
        if (ext in binaryExts) return true
        return runCatching {
            file.inputStream().use { stream ->
                val buf = ByteArray(512)
                val n = stream.read(buf)
                for (i in 0 until n) {
                    if (buf[i] == 0.toByte()) return@runCatching true
                }
                false
            }
        }.getOrDefault(false)
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(java.util.Locale.US, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    private suspend fun runWorkspaceCommandCancellable(
        context: Context,
        command: String,
        workingDir: File,
        onLine: (String) -> Unit
    ): Int {
        val filesDir = context.filesDir
        val homeDir = File(filesDir, "home").apply { mkdirs() }
        val tmpDir = File(filesDir, "tmp").apply { mkdirs() }
        val prefixDir = File(filesDir, "usr")
        val prefixBin = File(prefixDir, "bin")
        val runtimeBin = File(filesDir, "runtime/bin")
        val engineBin = File(filesDir, "engine/bin")
        val gitExecDir = File(prefixDir, "libexec/git-core")
        val validGitExec = if (gitExecDir.exists() && gitExecDir.isDirectory) gitExecDir else null
        val validGitTemplate = File(prefixDir, "share/git-core/templates").apply { mkdirs() }

        val bashBin = when {
            File(prefixBin, "bash").canExecute() -> File(prefixBin, "bash").absolutePath
            File(runtimeBin, "bash").canExecute() -> File(runtimeBin, "bash").absolutePath
            File(prefixBin, "sh").canExecute() -> File(prefixBin, "sh").absolutePath
            else -> "/system/bin/sh"
        }

        val pb = ProcessBuilder(bashBin, "-c", command)
        pb.directory(if (workingDir.exists() && workingDir.isDirectory) workingDir else homeDir)
        val env = pb.environment()
        env.remove("LD_PRELOAD")
        env["PREFIX"] = prefixDir.absolutePath
        env["HOME"] = homeDir.absolutePath
        env["TMPDIR"] = tmpDir.absolutePath
        env["PWD"] = pb.directory().absolutePath
        env["GIT_CONFIG_NOSYSTEM"] = "1"
        env["GIT_ATTR_NOSYSTEM"] = "1"
        env["GIT_TERMINAL_PROMPT"] = "0"
        if (validGitExec != null) env["GIT_EXEC_PATH"] = validGitExec.absolutePath
        env["GIT_TEMPLATE_DIR"] = validGitTemplate.absolutePath
        env["SHELL"] = bashBin
        env["TERM"] = "xterm-256color"
        env["LANG"] = "en_US.UTF-8"
        env["PATH"] = buildString {
            if (prefixBin.exists()) append("${prefixBin.absolutePath}:")
            if (validGitExec != null) append("${validGitExec.absolutePath}:")
            if (engineBin.exists()) append("${engineBin.absolutePath}:")
            if (runtimeBin.exists()) append("${runtimeBin.absolutePath}:")
            append("/system/bin")
        }
        env["LD_LIBRARY_PATH"] = "${File(prefixDir, "lib").absolutePath}:/system/lib64"
        val certFile = File(prefixDir, "etc/tls/cert.pem")
        if (certFile.exists()) {
            env["SSL_CERT_FILE"] = certFile.absolutePath
            env["CURL_CA_BUNDLE"] = certFile.absolutePath
            env["GIT_SSL_CAINFO"] = certFile.absolutePath
        }
        val opensslConf = File(prefixDir, "etc/tls/openssl.cnf")
        if (opensslConf.exists()) {
            env["OPENSSL_CONF"] = opensslConf.absolutePath
        }
        env["AGY_APPLICATION_ID"] = context.packageName
        env["APPLICATION_ID"] = context.packageName

        var process: Process? = null
        val jobHandle = currentCoroutineContext()[Job]?.invokeOnCompletion {
            runCatching { process?.destroyForcibly() }
        }
        return try {
            process = pb.start()
            runCatching { process.outputStream.close() }
            val outThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { r ->
                        var line: String?
                        while (r.readLine().also { line = it } != null) {
                            onLine(line ?: "")
                        }
                    }
                }
            }
            val errThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { r ->
                        var line: String?
                        while (r.readLine().also { line = it } != null) {
                            onLine(line ?: "")
                        }
                    }
                }
            }
            outThread.start()
            errThread.start()

            val deadline = System.currentTimeMillis() + COMMAND_TIMEOUT_MS
            var finished = false
            while (currentCoroutineContext().isActive) {
                finished = process.waitFor(150L, TimeUnit.MILLISECONDS)
                if (finished) break
                if (System.currentTimeMillis() > deadline) {
                    process.destroyForcibly()
                    onLine("[Timed out after ${COMMAND_TIMEOUT_MS / 1000L}s]")
                    break
                }
            }
            if (!currentCoroutineContext().isActive && !finished) {
                process.destroyForcibly()
                throw CancellationException()
            }
            outThread.join(1000L)
            errThread.join(1000L)
            if (finished) process.exitValue() else -1
        } catch (e: CancellationException) {
            runCatching { process?.destroyForcibly() }
            throw e
        } catch (e: Exception) {
            onLine("Execution error: ${e.message}")
            -1
        } finally {
            jobHandle?.dispose()
        }
    }
}
