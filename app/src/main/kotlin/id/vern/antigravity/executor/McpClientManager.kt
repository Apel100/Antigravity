package id.vern.antigravity.executor

import android.content.Context
import id.vern.antigravity.service.McpConfigService
import id.vern.antigravity.service.McpServerItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

data class McpDiscoveredTool(
    val qualifiedName: String,
    val serverName: String,
    val toolName: String,
    val description: String,
    val inputSchema: JSONObject
)

/**
 * Kotlin MCP (Model Context Protocol) JSON-RPC 2.0 client supporting both
 * remote HTTP/SSE MCP servers and local Stdio MCP servers running in the Linux userspace.
 */
object McpClientManager {

    private val nextRpcId = AtomicInteger(1)
    private val httpSessions = java.util.concurrent.ConcurrentHashMap<String, String>()
    private const val LIST_TIMEOUT_MS = 12_000L
    private const val CALL_TIMEOUT_MS = 45_000L

    fun sanitizeToolName(serverName: String, toolName: String): String {
        val s = serverName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(22)
        val t = toolName.replace(Regex("[^a-zA-Z0-9_-]"), "_").take(34)
        return "mcp__${s}__${t}".take(64)
    }

    fun parseJsonRpcResponseFromStream(raw: String, expectedId: Int): JSONObject? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        if (trimmed.startsWith("{")) {
            val obj = runCatching { JSONObject(trimmed) }.getOrNull()
            if (obj != null && (!obj.has("id") || obj.optInt("id", expectedId) == expectedId)) {
                return obj
            }
        }
        var lastMatch: JSONObject? = null
        trimmed.lineSequence().forEach { line ->
            val l = line.trim()
            val jsonCandidate = when {
                l.startsWith("data:") -> l.removePrefix("data:").trim()
                l.startsWith("{") -> l
                else -> ""
            }
            if (jsonCandidate.startsWith("{")) {
                val obj = runCatching { JSONObject(jsonCandidate) }.getOrNull() ?: return@forEach
                if (obj.optInt("id", -999) == expectedId) {
                    return obj
                }
                if (obj.has("result") || obj.has("error")) {
                    lastMatch = obj
                }
            }
        }
        return lastMatch
    }

    fun configureUserspaceProcessBuilder(
        context: Context,
        pb: ProcessBuilder,
        workingDir: File?,
        extraEnv: Map<String, String> = emptyMap()
    ) {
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

        val dir = if (workingDir != null && workingDir.exists() && workingDir.isDirectory) workingDir else homeDir
        pb.directory(dir)
        val env = pb.environment()
        env.remove("LD_PRELOAD")
        env["PREFIX"] = prefixDir.absolutePath
        env["HOME"] = homeDir.absolutePath
        env["TMPDIR"] = tmpDir.absolutePath
        env["PWD"] = dir.absolutePath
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
        extraEnv.forEach { (k, v) -> if (k.isNotBlank()) env[k] = v }
    }

    suspend fun discoverEnabledTools(
        context: Context,
        workingDir: File
    ): List<McpDiscoveredTool> = withContext(Dispatchers.IO) {
        val servers = runCatching { McpConfigService.loadMcpServers(context) }.getOrDefault(emptyList())
            .filter { it.isEnabled }
        if (servers.isEmpty()) return@withContext emptyList()

        val perServerResults = coroutineScope {
            servers.map { server ->
                async {
                    val toolsJson = runCatching {
                        listToolsFromServer(context, server, workingDir)
                    }.getOrNull()
                    server to toolsJson
                }
            }.awaitAll()
        }
        val discovered = mutableListOf<McpDiscoveredTool>()
        val usedNames = mutableSetOf<String>()
        for ((server, toolsJson) in perServerResults) {
            if (toolsJson == null) continue
            for (i in 0 until toolsJson.length()) {
                val tObj = toolsJson.optJSONObject(i) ?: continue
                val rawToolName = tObj.optString("name", "").trim()
                if (rawToolName.isEmpty()) continue
                var qualified = sanitizeToolName(server.name, rawToolName)
                var suffix = 2
                while (!usedNames.add(qualified)) {
                    qualified = "${sanitizeToolName(server.name, rawToolName).take(58)}_${suffix++}"
                }
                val desc = "[MCP ${server.name}] " + tObj.optString("description", "MCP tool $rawToolName").trim()
                val schema = tObj.optJSONObject("inputSchema") ?: JSONObject().apply {
                    put("type", "object")
                    put("properties", JSONObject())
                }
                discovered.add(
                    McpDiscoveredTool(
                        qualifiedName = qualified,
                        serverName = server.name,
                        toolName = rawToolName,
                        description = desc,
                        inputSchema = schema
                    )
                )
            }
        }
        discovered
    }

    suspend fun callTool(
        context: Context,
        workingDir: File,
        tool: McpDiscoveredTool,
        arguments: JSONObject
    ): String = withContext(Dispatchers.IO) {
        val servers = runCatching { McpConfigService.loadMcpServers(context) }.getOrDefault(emptyList())
        val server = servers.firstOrNull { it.name == tool.serverName && it.isEnabled }
            ?: return@withContext "MCP server '${tool.serverName}' is not enabled or unavailable."

        val params = JSONObject().apply {
            put("name", tool.toolName)
            put("arguments", arguments)
        }
        val resp = runCatching {
            if (server.isRemote) {
                executeHttpRpc(server, "tools/call", params, CALL_TIMEOUT_MS.toInt())
            } else {
                executeStdioRpc(context, server, workingDir, "tools/call", params, CALL_TIMEOUT_MS)
            }
        }.getOrElse { e ->
            return@withContext "MCP call failed (${server.name}/${tool.toolName}): ${e.message}"
        }

        val errObj = resp?.optJSONObject("error")
        if (errObj != null) {
            return@withContext "MCP error: ${errObj.optString("message", errObj.toString())}"
        }
        val result = resp?.optJSONObject("result")
            ?: return@withContext "MCP server returned empty response."
        val contentArr = result.optJSONArray("content")
        if (contentArr != null && contentArr.length() > 0) {
            val sb = StringBuilder()
            for (i in 0 until contentArr.length()) {
                val item = contentArr.optJSONObject(i) ?: continue
                when (item.optString("type")) {
                    "text" -> sb.appendLine(item.optString("text", ""))
                    else -> sb.appendLine(item.toString())
                }
            }
            val text = sb.toString().trim()
            if (text.isNotEmpty()) return@withContext text
        }
        result.toString()
    }

    private fun listToolsFromServer(
        context: Context,
        server: McpServerItem,
        workingDir: File
    ): JSONArray {
        val resp = if (server.isRemote) {
            executeHttpRpc(server, "tools/list", JSONObject(), LIST_TIMEOUT_MS.toInt())
        } else {
            executeStdioRpc(context, server, workingDir, "tools/list", JSONObject(), LIST_TIMEOUT_MS)
        }
        return resp?.optJSONObject("result")?.optJSONArray("tools") ?: JSONArray()
    }

    private fun executeHttpRpc(
        server: McpServerItem,
        method: String,
        params: JSONObject,
        timeoutMs: Int,
        allowSessionRetry: Boolean = true
    ): JSONObject? {
        val cacheKey = server.url.trim()
        var sessionId: String? = httpSessions[cacheKey]
        if (sessionId == null) {
            runCatching {
                val initId = nextRpcId.getAndIncrement()
                val (hdrSession, _) = postJsonRpcHttp(
                    urlStr = server.url,
                    headers = server.headers,
                    body = buildRpcEnvelope(
                        id = initId,
                        method = "initialize",
                        params = JSONObject().apply {
                            put("protocolVersion", "2024-11-05")
                            put("capabilities", JSONObject())
                            put("clientInfo", JSONObject().apply {
                                put("name", "Antigravity-Android")
                                put("version", "1.0")
                            })
                        }
                    ),
                    sessionId = null,
                    timeoutMs = timeoutMs
                )
                if (!hdrSession.isNullOrBlank()) {
                    sessionId = hdrSession
                    httpSessions[cacheKey] = hdrSession
                }
                // Notify stateful MCP servers that initialization finished.
                runCatching {
                    postJsonRpcHttp(
                        urlStr = server.url,
                        headers = server.headers,
                        body = JSONObject().apply {
                            put("jsonrpc", "2.0")
                            put("method", "notifications/initialized")
                        }.toString(),
                        sessionId = sessionId,
                        timeoutMs = minOf(timeoutMs, 5_000)
                    )
                }
            }
        }

        val reqId = nextRpcId.getAndIncrement()
        val (respSession, rawBody) = try {
            postJsonRpcHttp(
                urlStr = server.url,
                headers = server.headers,
                body = buildRpcEnvelope(reqId, method, params),
                sessionId = sessionId,
                timeoutMs = timeoutMs
            )
        } catch (e: Exception) {
            if (allowSessionRetry && sessionId != null && e.message?.contains("404") == true) {
                // Cached session expired on server; clear and retry once with fresh initialize.
                httpSessions.remove(cacheKey)
                return executeHttpRpc(server, method, params, timeoutMs, allowSessionRetry = false)
            }
            throw e
        }
        if (!respSession.isNullOrBlank()) {
            httpSessions[cacheKey] = respSession
        }
        return parseJsonRpcResponseFromStream(rawBody, reqId)
    }

    private fun postJsonRpcHttp(
        urlStr: String,
        headers: Map<String, String>,
        body: String,
        sessionId: String?,
        timeoutMs: Int
    ): Pair<String?, String> {
        val url = URL(urlStr)
        require(url.protocol.equals("http", true) || url.protocol.equals("https", true)) {
            "Unsupported MCP URL scheme: ${url.protocol}"
        }
        val conn = (url.openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 10_000
            readTimeout = timeoutMs
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Accept", "application/json, text/event-stream")
            if (!sessionId.isNullOrBlank()) {
                setRequestProperty("Mcp-Session-Id", sessionId)
            }
            headers.forEach { (k, v) ->
                if (k.isNotBlank()) setRequestProperty(k, v)
            }
        }
        try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(body) }
            val respSession = conn.getHeaderField("Mcp-Session-Id") ?: sessionId
            val statusCode = conn.responseCode
            val stream = if (statusCode in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val raw = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            if (statusCode !in 200..299) {
                throw java.io.IOException("MCP HTTP $statusCode: ${raw.take(200)}")
            }
            return Pair(respSession, raw)
        } finally {
            runCatching { conn.disconnect() }
        }
    }

    private fun executeStdioRpc(
        context: Context,
        server: McpServerItem,
        workingDir: File,
        method: String,
        params: JSONObject,
        timeoutMs: Long
    ): JSONObject? {
        if (server.command.isBlank()) return null
        val filesDir = context.filesDir
        val prefixBin = File(filesDir, "usr/bin")
        val runtimeBin = File(filesDir, "runtime/bin")
        val bashBin = when {
            File(prefixBin, "bash").canExecute() -> File(prefixBin, "bash").absolutePath
            File(runtimeBin, "bash").canExecute() -> File(runtimeBin, "bash").absolutePath
            else -> "/system/bin/sh"
        }
        val escapedCmd = buildString {
            append(shellQuote(server.command))
            server.args.forEach { arg ->
                append(' ').append(shellQuote(arg))
            }
        }
        val pb = ProcessBuilder(bashBin, "-c", escapedCmd)
        configureUserspaceProcessBuilder(context, pb, workingDir, server.env)

        val process = pb.start()
        var stdinWriter: OutputStreamWriter? = null
        try {
            val initId = nextRpcId.getAndIncrement()
            val reqId = nextRpcId.getAndIncrement()
            // Keep stdin open until the server replies; closing stdin early triggers EOF
            // shutdown in many stdio MCP servers before they finish processing tools/call.
            val writer = OutputStreamWriter(process.outputStream, Charsets.UTF_8)
            stdinWriter = writer
            writer.write(
                buildRpcEnvelope(
                    id = initId,
                    method = "initialize",
                    params = JSONObject().apply {
                        put("protocolVersion", "2024-11-05")
                        put("capabilities", JSONObject())
                        put("clientInfo", JSONObject().apply {
                            put("name", "Antigravity-Android")
                            put("version", "1.0")
                        })
                    }
                )
            )
            writer.write("\n")
            writer.write(
                JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("method", "notifications/initialized")
                }.toString()
            )
            writer.write("\n")
            writer.write(buildRpcEnvelope(reqId, method, params))
            writer.write("\n")
            writer.flush()

            // Drain stderr asynchronously so verbose server logging cannot fill the pipe buffer and deadlock.
            val stderrDrainThread = Thread {
                runCatching {
                    process.errorStream.bufferedReader(Charsets.UTF_8).use { r ->
                        while (r.readLine() != null) { /* discard */ }
                    }
                }
            }.apply {
                isDaemon = true
                start()
            }

            var matched: JSONObject? = null
            val readerThread = Thread {
                runCatching {
                    BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            val trimmed = line?.trim().orEmpty()
                            if (!trimmed.startsWith("{")) continue
                            val obj = runCatching { JSONObject(trimmed) }.getOrNull() ?: continue
                            if (obj.optInt("id", -999) == reqId) {
                                matched = obj
                                break
                            }
                        }
                    }
                }
            }
            readerThread.start()
            readerThread.join(timeoutMs)
            runCatching { writer.close() }
            stdinWriter = null
            stderrDrainThread.join(150)
            process.waitFor(200, TimeUnit.MILLISECONDS)
            return matched
        } finally {
            runCatching { stdinWriter?.close() }
            runCatching { process.destroyForcibly() }
        }
    }

    private fun buildRpcEnvelope(id: Int, method: String, params: JSONObject): String =
        JSONObject().apply {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            put("params", params)
        }.toString()

    private fun shellQuote(arg: String): String =
        "'" + arg.replace("'", "'\"'\"'") + "'"
}
