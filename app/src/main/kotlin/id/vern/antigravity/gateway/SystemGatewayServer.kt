package id.vern.antigravity.gateway

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.system.Os
import android.widget.Toast
import id.vern.antigravity.browser.WebViewBrowserManager
import id.vern.antigravity.service.WakeLockHolder
import id.vern.antigravity.viewmodel.AntigravityViewModel
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class SystemGatewayServer(
    private val context: Context,
    private val port: Int = 45161,
    private val wakeLockHolder: WakeLockHolder? = null
) {
    companion object {
        private const val TAG = "SystemGateway"
        private const val MAX_BODY_BYTES = 4 * 1024 * 1024
        private const val DEFAULT_WAKELOCK_TIMEOUT_MS = 15 * 60 * 1000L
        private val tokenLock = Any()

        internal fun clampWakeLockTimeoutMs(rawMs: Long): Long =
            rawMs.coerceIn(60_000L, 1_800_000L)

        internal data class ParsedHttpRequest(
            val rawPath: String,
            val providedToken: String,
            val body: String
        )

        internal fun readHeaderLine(input: InputStream, maxLen: Int = 8192): String? {
            val out = ByteArrayOutputStream(128)
            var first = true
            while (out.size() < maxLen) {
                val b = input.read()
                if (b == -1) {
                    return if (first) null else String(out.toByteArray(), Charsets.UTF_8)
                }
                first = false
                if (b == '\n'.code) break
                if (b != '\r'.code) out.write(b)
            }
            return String(out.toByteArray(), Charsets.UTF_8)
        }

        internal fun isSafeExternalUrl(rawUrl: String): Boolean {
            val scheme = runCatching { java.net.URI(rawUrl.trim()).scheme?.lowercase() }.getOrNull() ?: return false
            return scheme in setOf("http", "https", "mailto", "tel")
        }

        internal fun parseHttpRequest(
            input: InputStream,
            readBodyPredicate: ((rawPath: String, providedToken: String) -> Boolean)? = null
        ): ParsedHttpRequest? {
            val firstLine = readHeaderLine(input) ?: return null
            val parts = firstLine.split(" ")
            val rawPath = parts.getOrNull(1) ?: "/"

            var contentLength = 0
            var providedToken = ""
            var headerLine = readHeaderLine(input)
            while (!headerLine.isNullOrEmpty()) {
                if (headerLine.startsWith("Content-Length:", ignoreCase = true)) {
                    contentLength = headerLine.substringAfter(":").trim().toIntOrNull() ?: 0
                } else if (headerLine.startsWith("X-Agy-Token:", ignoreCase = true)) {
                    providedToken = headerLine.substringAfter(":").trim()
                }
                headerLine = readHeaderLine(input)
            }

            if (readBodyPredicate != null && !readBodyPredicate(rawPath, providedToken)) {
                return ParsedHttpRequest(rawPath = rawPath, providedToken = providedToken, body = "")
            }

            val safeLength = contentLength.coerceIn(0, MAX_BODY_BYTES)
            val body = if (safeLength > 0) {
                val buffer = ByteArray(safeLength)
                var totalRead = 0
                while (totalRead < safeLength) {
                    val n = input.read(buffer, totalRead, safeLength - totalRead)
                    if (n == -1) break
                    totalRead += n
                }
                String(buffer, 0, totalRead, Charsets.UTF_8)
            } else ""

            return ParsedHttpRequest(rawPath = rawPath, providedToken = providedToken, body = body)
        }

        fun ensureGatewayToken(context: Context): String = synchronized(tokenLock) {
            val filesDir = context.filesDir
            val primary = File(filesDir, ".gemini/gateway_token")
            val homeToken = File(filesDir, "home/.gemini/gateway_token")

            val existing = listOf(primary, homeToken)
                .firstOrNull { it.isFile && it.length() >= 32L }
                ?.let { runCatching { it.readText(Charsets.UTF_8).trim() }.getOrNull() }
                ?.takeIf { it.length >= 32 }

            val token = existing ?: ByteArray(32).let { bytes ->
                SecureRandom().nextBytes(bytes)
                bytes.joinToString("") { "%02x".format(it) }
            }

            listOf(primary, homeToken).forEach { target ->
                runCatching {
                    target.parentFile?.mkdirs()
                    if (!target.exists() || target.readText(Charsets.UTF_8).trim() != token) {
                        target.writeText(token, Charsets.UTF_8)
                    }
                    target.setReadable(false, false)
                    target.setReadable(true, true)
                    target.setWritable(false, false)
                    target.setWritable(true, true)
                    try { Os.chmod(target.absolutePath, 384) } catch (_: Exception) {}
                }
            }
            token
        }
    }

    private val gatewayToken: String by lazy { ensureGatewayToken(context) }

    private var executor: ExecutorService? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var running = false

    @Synchronized
    fun start() {
        if (running) return
        running = true
        val pool = Executors.newFixedThreadPool(4)
        executor = pool

        pool.execute {
            try {
                val socket = ServerSocket(port, 10, InetAddress.getByName("127.0.0.1"))
                serverSocket = socket
                Log.i(TAG, "Gateway server listening on 127.0.0.1:$port")

                while (running && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        pool.execute { handleClient(client) }
                    } catch (e: Exception) {
                        if (!running) break
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not bind gateway on $port: ${e.message}")
            }
        }
    }

    @Synchronized
    fun stop() {
        running = false
        try {
            serverSocket?.close()
        } catch (e: Exception) {}
        serverSocket = null
        try {
            executor?.shutdownNow()
        } catch (e: Exception) {}
        executor = null
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                client.soTimeout = 10_000
                val input = BufferedInputStream(client.getInputStream())
                val parsed = parseHttpRequest(input) { reqPath, reqToken ->
                    val ep = reqPath.removePrefix("/").substringBefore("?").trim()
                    val publicStatus = ep.isEmpty() || ep == "health"
                    publicStatus || (reqToken.isNotEmpty() && MessageDigest.isEqual(
                        reqToken.toByteArray(Charsets.UTF_8),
                        gatewayToken.toByteArray(Charsets.UTF_8)
                    ))
                } ?: return
                val rawPath = parsed.rawPath
                val providedToken = parsed.providedToken
                val body = parsed.body

                val endpoint = rawPath.removePrefix("/").substringBefore("?").trim()
                val isPublicStatus = endpoint.isEmpty() || endpoint == "health"
                val tokenValid = providedToken.isNotEmpty() && MessageDigest.isEqual(
                    providedToken.toByteArray(Charsets.UTF_8),
                    gatewayToken.toByteArray(Charsets.UTF_8)
                )

                val statusLine: String
                val responseJson: JSONObject
                if (!isPublicStatus && !tokenValid) {
                    statusLine = "HTTP/1.1 401 Unauthorized"
                    responseJson = JSONObject().put("ok", false).put("error", "Unauthorized gateway request")
                } else {
                    statusLine = "HTTP/1.1 200 OK"
                    responseJson = dispatch(rawPath, body)
                }

                val responseBytes = responseJson.toString().toByteArray(Charsets.UTF_8)
                val out = client.getOutputStream()
                val header = "$statusLine\r\n" +
                        "Content-Type: application/json; charset=utf-8\r\n" +
                        "Content-Length: ${responseBytes.size}\r\n" +
                        "Connection: close\r\n" +
                        "\r\n"

                out.write(header.toByteArray(Charsets.UTF_8))
                out.write(responseBytes)
                out.flush()
            } catch (e: Exception) {
                Log.w(TAG, "Gateway client handle error: ${e.message}")
            }
        }
    }

    private fun dispatch(path: String, body: String): JSONObject {
        val json = try {
            if (body.isNotBlank()) JSONObject(body) else JSONObject()
        } catch (e: Exception) {
            JSONObject()
        }

        val endpoint = path.removePrefix("/").substringBefore("?").trim()
        val result = JSONObject().put("ok", true)

        when (endpoint) {
            "toast" -> {
                val msg = json.optString("message", json.optString("text", "Antigravity"))
                mainHandler.post {
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }
                result.put("toast", "shown")
            }
            "open_url" -> {
                val url = json.optString("url").trim()
                if (url.isNotBlank()) {
                    if (!isSafeExternalUrl(url)) {
                        result.put("ok", false).put("error", "Unsupported URL scheme")
                    } else {
                        mainHandler.post {
                            try {
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                                context.startActivity(intent)
                            } catch (e: Exception) {}
                        }
                        result.put("opened", url)
                    }
                }
            }
            "clipboard" -> {
                if (json.has("text")) {
                    val text = json.getString("text")
                    mainHandler.post {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("agy", text))
                    }
                    result.put("set", true)
                } else {
                    val latch = java.util.concurrent.CountDownLatch(1)
                    val textRef = java.util.concurrent.atomic.AtomicReference("")
                    mainHandler.post {
                        runCatching {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            textRef.set(cm.primaryClip?.getItemAt(0)?.text?.toString() ?: "")
                        }
                        latch.countDown()
                    }
                    latch.await(2_000L, java.util.concurrent.TimeUnit.MILLISECONDS)
                    result.put("clipboard", textRef.get())
                }
            }
            "wakelock" -> {
                val action = json.optString("action", "status")
                val timeoutMs = clampWakeLockTimeoutMs(json.optLong("timeoutMs", DEFAULT_WAKELOCK_TIMEOUT_MS))
                when (action) {
                    "acquire" -> wakeLockHolder?.acquire(context, timeoutMs)
                    "renew" -> wakeLockHolder?.renewIfHeld(context, timeoutMs)
                    "release" -> wakeLockHolder?.release()
                }
                result.put("held", wakeLockHolder?.isHeld == true)
            }
            "system_info" -> {
                val bm = context.getSystemService(Context.BATTERY_SERVICE) as? BatteryManager
                val batteryPct = bm?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                result.put("battery", batteryPct)
                result.put("android", Build.VERSION.RELEASE)
                result.put("sdk", Build.VERSION.SDK_INT)
                result.put("model", Build.MODEL)
            }
            "browser/navigate" -> return safeBrowserCall {
                val url = json.optString("url")
                val timeoutMs = json.optLong("timeoutMs", 20_000L).coerceIn(2_000L, 60_000L)
                val tabId = json.optString("tabId").ifBlank { null }
                val prefs = context.getSharedPreferences(AntigravityViewModel.PREFS_NAME, Context.MODE_PRIVATE)
                val allowlist = prefs.getString(AntigravityViewModel.KEY_BROWSER_ALLOWLIST, "").orEmpty()
                val internetPolicy = resolveEffectiveInternetPolicy(prefs)
                WebViewBrowserManager.navigate(context, url, timeoutMs, allowlist, internetPolicy, tabId)
            }
            "browser/content" -> return safeBrowserCall {
                val includeHtml = json.optBoolean("includeHtml", false)
                val maxChars = json.optInt("maxChars", 25_000).coerceIn(500, 120_000)
                val tabId = json.optString("tabId").ifBlank { null }
                WebViewBrowserManager.getContent(context, includeHtml, maxChars, tabId)
            }
            "browser/click" -> return safeBrowserCall {
                val tabId = json.optString("tabId").ifBlank { null }
                WebViewBrowserManager.click(context, json.optString("selector"), tabId)
            }
            "browser/type" -> return safeBrowserCall {
                val tabId = json.optString("tabId").ifBlank { null }
                WebViewBrowserManager.type(
                    context = context,
                    selector = json.optString("selector"),
                    text = json.optString("text"),
                    submit = json.optBoolean("submit", false),
                    tabId = tabId
                )
            }
            "browser/scroll" -> return safeBrowserCall {
                val tabId = json.optString("tabId").ifBlank { null }
                WebViewBrowserManager.scroll(
                    context = context,
                    deltaY = json.optInt("deltaY", 600),
                    toTop = json.optBoolean("toTop", false),
                    toBottom = json.optBoolean("toBottom", false),
                    tabId = tabId
                )
            }
            "browser/eval" -> return safeBrowserCall {
                val tabId = json.optString("tabId").ifBlank { null }
                val policy = context.getSharedPreferences(AntigravityViewModel.PREFS_NAME, Context.MODE_PRIVATE)
                    .getString(AntigravityViewModel.KEY_BROWSER_JS_POLICY, "Request Review")
                    ?: "Request Review"
                WebViewBrowserManager.evalJs(context, json.optString("script"), policy, tabId)
            }
            "browser/screenshot" -> return safeBrowserCall {
                val path = json.optString("path").ifBlank { null }
                val tabId = json.optString("tabId").ifBlank { null }
                WebViewBrowserManager.screenshot(context, path, tabId)
            }
            "browser/back" -> return safeBrowserCall {
                WebViewBrowserManager.back(context, json.optString("tabId").ifBlank { null })
            }
            "browser/forward" -> return safeBrowserCall {
                WebViewBrowserManager.forward(context, json.optString("tabId").ifBlank { null })
            }
            "browser/reload" -> return safeBrowserCall {
                WebViewBrowserManager.reload(context, json.optString("tabId").ifBlank { null })
            }
            "browser/status" -> return safeBrowserCall {
                WebViewBrowserManager.status(context, json.optString("tabId").ifBlank { null })
            }
            "browser/tabs" -> return safeBrowserCall {
                WebViewBrowserManager.listTabs()
            }
            "browser/tab/new" -> return safeBrowserCall {
                val url = json.optString("url").ifBlank { null }
                val makeActive = json.optBoolean("active", true)
                val prefs = context.getSharedPreferences(AntigravityViewModel.PREFS_NAME, Context.MODE_PRIVATE)
                val allowlist = prefs.getString(AntigravityViewModel.KEY_BROWSER_ALLOWLIST, "").orEmpty()
                val internetPolicy = resolveEffectiveInternetPolicy(prefs)
                WebViewBrowserManager.createTab(context, url, makeActive, allowlist, internetPolicy)
            }
            "browser/tab/switch" -> return safeBrowserCall {
                WebViewBrowserManager.switchTab(context, json.optString("tabId"))
            }
            "browser/tab/close" -> return safeBrowserCall {
                WebViewBrowserManager.closeTab(context, json.optString("tabId"))
            }
            "browser/console" -> return safeBrowserCall {
                val tabId = json.optString("tabId").ifBlank { null }
                val clear = json.optBoolean("clear", false)
                WebViewBrowserManager.getConsoleLogs(context, tabId, clear)
            }
            "browser/network" -> return safeBrowserCall {
                val tabId = json.optString("tabId").ifBlank { null }
                val clear = json.optBoolean("clear", false)
                WebViewBrowserManager.getNetworkLogs(context, tabId, clear)
            }
            else -> {
                result.put("status", "running")
                result.put("gateway", "Antigravity Jetpack Gateway")
            }
        }
        return result
    }

    private fun resolveEffectiveInternetPolicy(prefs: android.content.SharedPreferences): String {
        return try {
            val wsPath = prefs.getString(AntigravityViewModel.KEY_WORKSPACE_PATH, "") ?: ""
            val rawOverrides = prefs.getString(AntigravityViewModel.KEY_PROJECT_OVERRIDES, "{}") ?: "{}"
            if (wsPath.isNotBlank()) {
                val root = JSONObject(rawOverrides)
                val ov = root.optJSONObject(wsPath)
                val net = ov?.optString("internetAccess", "").orEmpty().trim()
                if (net.isNotEmpty()) return net
            }
            "Allow"
        } catch (_: Exception) {
            "Allow"
        }
    }

    private inline fun safeBrowserCall(block: () -> JSONObject): JSONObject {
        return try {
            block()
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", e.message ?: "Browser action failed")
        }
    }
}

