package id.vern.antigravity.service

import android.content.Context
import id.vern.antigravity.executor.McpClientManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

data class LspDiagnostic(
    val line: Int,
    val col: Int,
    val severity: Int,
    val message: String
)

data class LspCompletionItem(
    val label: String,
    val detail: String = "",
    val insertText: String = label
)

/**
 * Pure JSON-RPC Content-Length framing and coordinate utilities for Language Server Protocol.
 */
object LspMessageFramer {

    fun encode(jsonPayload: String): ByteArray {
        val bodyBytes = jsonPayload.toByteArray(Charsets.UTF_8)
        val header = "Content-Length: ${bodyBytes.size}\r\n\r\n".toByteArray(Charsets.US_ASCII)
        return header + bodyBytes
    }

    fun decodeAll(buffer: ByteArray): Pair<List<JSONObject>, ByteArray> {
        val messages = mutableListOf<JSONObject>()
        var offset = 0
        while (offset < buffer.size) {
            val headerEnd = findHeaderEnd(buffer, offset)
            if (headerEnd < 0) break
            val headerText = String(buffer, offset, headerEnd - offset, Charsets.US_ASCII)
            val contentLength = headerText.lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("Content-Length:", ignoreCase = true) }
                ?.substringAfter(':')
                ?.trim()
                ?.toIntOrNull()
            val bodyStart = headerEnd + 4
            if (contentLength == null || contentLength < 0) {
                offset = bodyStart
                continue
            }
            if (bodyStart + contentLength > buffer.size) {
                break
            }
            val bodyStr = String(buffer, bodyStart, contentLength, Charsets.UTF_8)
            runCatching { JSONObject(bodyStr) }.getOrNull()?.let { messages.add(it) }
            offset = bodyStart + contentLength
        }
        val remaining = if (offset < buffer.size) buffer.copyOfRange(offset, buffer.size) else ByteArray(0)
        return Pair(messages, remaining)
    }

    private fun findHeaderEnd(buf: ByteArray, start: Int): Int {
        for (i in start..(buf.size - 4)) {
            if (buf[i] == '\r'.code.toByte() &&
                buf[i + 1] == '\n'.code.toByte() &&
                buf[i + 2] == '\r'.code.toByte() &&
                buf[i + 3] == '\n'.code.toByte()
            ) {
                return i
            }
        }
        return -1
    }

    fun offsetToLineChar(text: String, offset: Int): Pair<Int, Int> {
        val safeOffset = offset.coerceIn(0, text.length)
        var line = 0
        var col = 0
        for (i in 0 until safeOffset) {
            if (text[i] == '\n') {
                line++
                col = 0
            } else {
                col++
            }
        }
        return Pair(line, col)
    }

    fun languageIdForExtension(ext: String): String? = when (ext.lowercase()) {
        "py" -> "python"
        "ts", "tsx" -> "typescript"
        "js", "jsx", "mjs", "cjs" -> "javascript"
        "rs" -> "rust"
        "go" -> "go"
        "kt", "kts" -> "kotlin"
        "c", "h", "cc", "cpp", "hpp" -> "cpp"
        else -> null
    }
}

/**
 * Lightweight LSP client running installed Bionic userspace language servers
 * (pyright-langserver, typescript-language-server, rust-analyzer, gopls, clangd, etc.)
 * to provide real diagnostics and code completion hints in CodeEditor.
 */
object LspClientService {

    private class ManagedLspServer(
        val languageId: String,
        val process: Process,
        val input: OutputStream,
        val pendingResponses: ConcurrentHashMap<Int, JSONObject> = ConcurrentHashMap()
    ) {
        val openedUris: MutableSet<String> = ConcurrentHashMap.newKeySet()
        val uriVersions: ConcurrentHashMap<String, Int> = ConcurrentHashMap()
        val ioLock = Any()
    }

    private val nextId = AtomicInteger(1)
    private val servers = ConcurrentHashMap<String, ManagedLspServer>()
    private val serverStartLocks = ConcurrentHashMap<String, Any>()

    private val mutableDiagnosticsByUri = MutableStateFlow<Map<String, List<LspDiagnostic>>>(emptyMap())
    val diagnosticsByUri: StateFlow<Map<String, List<LspDiagnostic>>> = mutableDiagnosticsByUri.asStateFlow()

    private val mutableServerStatus = MutableStateFlow("")
    val serverStatus: StateFlow<String> = mutableServerStatus.asStateFlow()

    fun resolveServerCommand(context: Context, languageId: String): Pair<String, List<String>>? {
        val candidates = when (languageId) {
            "python" -> listOf(
                "pyright-langserver" to listOf("--stdio"),
                "jedi-language-server" to emptyList(),
                "pylsp" to emptyList()
            )
            "typescript", "javascript" -> listOf(
                "typescript-language-server" to listOf("--stdio")
            )
            "rust" -> listOf("rust-analyzer" to emptyList())
            "go" -> listOf("gopls" to emptyList())
            "kotlin" -> listOf("kotlin-language-server" to emptyList())
            "cpp" -> listOf("clangd" to emptyList())
            else -> emptyList()
        }
        val searchDirs = listOf(
            File(context.filesDir, "usr/bin"),
            File(context.filesDir, "runtime/bin"),
            File(context.filesDir, "engine/bin"),
            File(context.filesDir, "home/.local/bin")
        )
        for ((binName, args) in candidates) {
            for (dir in searchDirs) {
                val f = File(dir, binName)
                if (f.exists() && f.canExecute()) {
                    return Pair(f.absolutePath, args)
                }
            }
        }
        return null
    }

    fun normalizeFileUri(uri: String): String {
        val trimmed = uri.trim()
        return if (trimmed.startsWith("file:/") && !trimmed.startsWith("file:///")) {
            "file:///" + trimmed.removePrefix("file:/").trimStart('/')
        } else {
            trimmed
        }
    }

    fun toLspFileUri(file: File): String = normalizeFileUri(file.toURI().toString())

    private fun getOrStartServer(context: Context, languageId: String, workspaceRoot: File?): ManagedLspServer? {
        val lock = serverStartLocks.computeIfAbsent(languageId) { Any() }
        synchronized(lock) {
            val existing = servers[languageId]
            if (existing != null && runCatching { existing.process.isAlive }.getOrDefault(false)) {
                return existing
            }
            servers.remove(languageId)

        val cmdPair = resolveServerCommand(context, languageId) ?: return null
        val (binPath, args) = cmdPair
        return try {
            val pb = ProcessBuilder(listOf(binPath) + args)
            McpClientManager.configureUserspaceProcessBuilder(context, pb, workspaceRoot)
            val proc = pb.start()
            val managed = ManagedLspServer(
                languageId = languageId,
                process = proc,
                input = proc.outputStream
            )
            startReaderThread(managed)
            val initId = nextId.getAndIncrement()
            val rootUri = toLspFileUri(workspaceRoot ?: File(context.filesDir, "home"))
            sendMessage(
                managed,
                JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", initId)
                    put("method", "initialize")
                    put("params", JSONObject().apply {
                        put("processId", android.os.Process.myPid())
                        put("rootUri", rootUri)
                        put("capabilities", JSONObject().apply {
                            put("textDocument", JSONObject().apply {
                                put("completion", JSONObject().put("dynamicRegistration", false))
                                put("publishDiagnostics", JSONObject().put("relatedInformation", false))
                            })
                        })
                    })
                }
            )
            val initResp = awaitResponse(managed, initId, timeoutMs = 4000L)
            if (initResp == null || initResp.has("error") || !proc.isAlive) {
                runCatching { proc.destroyForcibly() }
                return null
            }
            sendMessage(
                managed,
                JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("method", "initialized")
                    put("params", JSONObject())
                }
            )
            servers[languageId] = managed
            mutableServerStatus.value = "LSP active: $languageId (${File(binPath).name})"
            managed
        } catch (_: Exception) {
            null
        }
        }
    }

    private fun startReaderThread(server: ManagedLspServer) {
        Thread {
            runCatching {
                server.process.errorStream.bufferedReader(Charsets.UTF_8).use { r ->
                    while (r.readLine() != null) { /* drain stderr to prevent pipe deadlock */ }
                }
            }
        }.apply {
            isDaemon = true
            start()
        }
        Thread {
            val stream: InputStream = server.process.inputStream
            val chunk = ByteArray(8192)
            val accum = ByteArrayOutputStream()
            runCatching {
                while (true) {
                    val read = stream.read(chunk)
                    if (read <= 0) break
                    accum.write(chunk, 0, read)
                    val (decoded, rest) = LspMessageFramer.decodeAll(accum.toByteArray())
                    accum.reset()
                    if (rest.isNotEmpty()) {
                        accum.write(rest)
                    }
                    decoded.forEach { msg ->
                        if (msg.has("id") && !msg.has("method")) {
                            server.pendingResponses[msg.optInt("id")] = msg
                        } else if (msg.optString("method") == "textDocument/publishDiagnostics") {
                            val params = msg.optJSONObject("params") ?: return@forEach
                            val uri = normalizeFileUri(params.optString("uri", ""))
                            val arr = params.optJSONArray("diagnostics") ?: JSONArray()
                            val diags = mutableListOf<LspDiagnostic>()
                            for (i in 0 until arr.length()) {
                                val d = arr.optJSONObject(i) ?: continue
                                val rangeStart = d.optJSONObject("range")?.optJSONObject("start")
                                diags.add(
                                    LspDiagnostic(
                                        line = (rangeStart?.optInt("line", 0) ?: 0) + 1,
                                        col = (rangeStart?.optInt("character", 0) ?: 0) + 1,
                                        severity = d.optInt("severity", 1),
                                        message = d.optString("message", "")
                                    )
                                )
                            }
                            if (uri.isNotBlank()) {
                                mutableDiagnosticsByUri.update { it + (uri to diags) }
                            }
                        }
                    }
                }
            }
            servers.remove(server.languageId, server)
        }.apply {
            isDaemon = true
            start()
        }
    }

    private fun sendMessage(server: ManagedLspServer, json: JSONObject) {
        synchronized(server.ioLock) {
            val bytes = LspMessageFramer.encode(json.toString())
            server.input.write(bytes)
            server.input.flush()
        }
    }

    private fun awaitResponse(server: ManagedLspServer, id: Int, timeoutMs: Long): JSONObject? {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            val resp = server.pendingResponses.remove(id)
            if (resp != null) return resp
            Thread.sleep(25)
        }
        server.pendingResponses.remove(id)
        return null
    }

    suspend fun syncDocument(
        context: Context,
        file: File,
        text: String,
        workspaceRoot: File? = file.parentFile
    ) = withContext(Dispatchers.IO) {
        val lang = LspMessageFramer.languageIdForExtension(file.extension) ?: return@withContext
        val server = getOrStartServer(context, lang, workspaceRoot) ?: return@withContext
        val uri = toLspFileUri(file)
        runCatching {
            if (!server.openedUris.contains(uri)) {
                server.openedUris.add(uri)
                server.uriVersions[uri] = 1
                sendMessage(
                    server,
                    JSONObject().apply {
                        put("jsonrpc", "2.0")
                        put("method", "textDocument/didOpen")
                        put("params", JSONObject().apply {
                            put("textDocument", JSONObject().apply {
                                put("uri", uri)
                                put("languageId", lang)
                                put("version", 1)
                                put("text", text)
                            })
                        })
                    }
                )
            } else {
                val ver = (server.uriVersions[uri] ?: 1) + 1
                server.uriVersions[uri] = ver
                sendMessage(
                    server,
                    JSONObject().apply {
                        put("jsonrpc", "2.0")
                        put("method", "textDocument/didChange")
                        put("params", JSONObject().apply {
                            put("textDocument", JSONObject().apply {
                                put("uri", uri)
                                put("version", ver)
                            })
                            put("contentChanges", JSONArray().put(JSONObject().put("text", text)))
                        })
                    }
                )
            }
        }
    }

    suspend fun requestCompletions(
        context: Context,
        file: File,
        text: String,
        cursorOffset: Int,
        workspaceRoot: File? = file.parentFile
    ): List<LspCompletionItem> = withContext(Dispatchers.IO) {
        val lang = LspMessageFramer.languageIdForExtension(file.extension) ?: return@withContext emptyList()
        val server = getOrStartServer(context, lang, workspaceRoot) ?: return@withContext emptyList()
        syncDocument(context, file, text, workspaceRoot)

        val uri = toLspFileUri(file)
        val (line, charIdx) = LspMessageFramer.offsetToLineChar(text, cursorOffset)
        val reqId = nextId.getAndIncrement()
        runCatching {
            sendMessage(
                server,
                JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", reqId)
                    put("method", "textDocument/completion")
                    put("params", JSONObject().apply {
                        put("textDocument", JSONObject().put("uri", uri))
                        put("position", JSONObject().apply {
                            put("line", line)
                            put("character", charIdx)
                        })
                    })
                }
            )
            val resp = awaitResponse(server, reqId, timeoutMs = 2500L) ?: return@withContext emptyList()
            val result = resp.opt("result") ?: return@withContext emptyList()
            val itemsArr = when (result) {
                is JSONArray -> result
                is JSONObject -> result.optJSONArray("items") ?: JSONArray()
                else -> JSONArray()
            }
            val list = mutableListOf<LspCompletionItem>()
            for (i in 0 until minOf(itemsArr.length(), 18)) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val label = obj.optString("label", "").trim()
                if (label.isNotEmpty()) {
                    list.add(
                        LspCompletionItem(
                            label = label,
                            detail = obj.optString("detail", ""),
                            insertText = obj.optString("insertText", label).ifBlank { label }
                        )
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun closeDocument(file: File) {
        val lang = LspMessageFramer.languageIdForExtension(file.extension) ?: return
        val server = servers[lang] ?: return
        val uri = toLspFileUri(file)
        if (!server.openedUris.remove(uri)) return
        server.uriVersions.remove(uri)
        mutableDiagnosticsByUri.update { it - uri }
        runCatching {
            sendMessage(
                server,
                JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("method", "textDocument/didClose")
                    put("params", JSONObject().apply {
                        put("textDocument", JSONObject().put("uri", uri))
                    })
                }
            )
        }
    }

    fun shutdownAll() {
        val snapshot = servers.values.toList()
        servers.clear()
        mutableDiagnosticsByUri.value = emptyMap()
        mutableServerStatus.value = ""
        snapshot.forEach { server ->
            runCatching {
                val id = nextId.getAndIncrement()
                sendMessage(server, JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", id)
                    put("method", "shutdown")
                    put("params", JSONObject.NULL)
                })
                sendMessage(server, JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("method", "exit")
                })
            }
            runCatching { server.process.destroyForcibly() }
            server.pendingResponses.clear()
            server.openedUris.clear()
            server.uriVersions.clear()
        }
    }
}
