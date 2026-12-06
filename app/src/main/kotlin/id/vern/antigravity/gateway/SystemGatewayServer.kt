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
import android.widget.Toast
import id.vern.antigravity.browser.WebViewBrowserManager
import id.vern.antigravity.service.WakeLockHolder
import id.vern.antigravity.viewmodel.AntigravityViewModel
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.Executors

class SystemGatewayServer(
    private val context: Context,
    private val port: Int = 45161,
    private val wakeLockHolder: WakeLockHolder? = null
) {
    companion object {
        private const val TAG = "SystemGateway"
    }

    private val executor = Executors.newFixedThreadPool(3)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var serverSocket: ServerSocket? = null
    @Volatile
    private var running = false

    @Synchronized
    fun start() {
        if (running) return
        running = true

        executor.execute {
            try {
                val socket = ServerSocket(port, 10, InetAddress.getByName("127.0.0.1"))
                serverSocket = socket
                Log.i(TAG, "Gateway server listening on 127.0.0.1:$port")

                while (running && !socket.isClosed) {
                    try {
                        val client = socket.accept()
                        executor.execute { handleClient(client) }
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
    }

    private fun handleClient(socket: Socket) {
        socket.use { client ->
            try {
                val reader = BufferedReader(InputStreamReader(client.getInputStream(), Charsets.UTF_8))
                val firstLine = reader.readLine() ?: return
                val parts = firstLine.split(" ")
                val method = parts.getOrNull(0) ?: "GET"
                val rawPath = parts.getOrNull(1) ?: "/"

                var contentLength = 0
                var headerLine = reader.readLine()
                while (!headerLine.isNullOrEmpty()) {
                    if (headerLine.startsWith("Content-Length:", ignoreCase = true)) {
                        contentLength = headerLine.substringAfter(":").trim().toIntOrNull() ?: 0
                    }
                    headerLine = reader.readLine()
                }

                val body = if (contentLength > 0) {
                    val buffer = CharArray(contentLength)
                    var read = 0
                    while (read < contentLength) {
                        val n = reader.read(buffer, read, contentLength - read)
                        if (n == -1) break
                        read += n
                    }
                    String(buffer, 0, read)
                } else ""

                val responseJson = dispatch(rawPath, body)
                val responseBytes = responseJson.toString().toByteArray(Charsets.UTF_8)

                val out = client.getOutputStream()
                val header = "HTTP/1.1 200 OK\r\n" +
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
                val url = json.optString("url")
                if (url.isNotBlank()) {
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
            "clipboard" -> {
                if (json.has("text")) {
                    val text = json.getString("text")
                    mainHandler.post {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("agy", text))
                    }
                    result.put("set", true)
                } else {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val text = cm.primaryClip?.getItemAt(0)?.text?.toString() ?: ""
                    result.put("clipboard", text)
                }
            }
            "wakelock" -> {
                val action = json.optString("action", "status")
                when (action) {
                    "acquire" -> wakeLockHolder?.acquire(context)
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
                WebViewBrowserManager.createTab(context, url, makeActive)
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

