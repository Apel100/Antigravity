package id.vern.antigravity.browser

import android.annotation.SuppressLint
import android.content.ComponentCallbacks2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

data class BrowserTabSummary(
    val tabId: String,
    val url: String = "about:blank",
    val title: String = "New Tab",
    val isLoading: Boolean = false
)

data class BrowserConsoleEntry(
    val level: String,
    val message: String,
    val source: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class BrowserNetworkEntry(
    val method: String,
    val url: String,
    val status: Int = 0,
    val durationMs: Long = 0L,
    val error: String = "",
    val timestampMs: Long = System.currentTimeMillis()
)

data class BrowserSnapshot(
    val activeTabId: String = "tab-1",
    val url: String = "about:blank",
    val title: String = "",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val lastError: String? = null,
    val tabs: List<BrowserTabSummary> = listOf(BrowserTabSummary("tab-1")),
    val consoleLogs: List<BrowserConsoleEntry> = emptyList(),
    val networkLogs: List<BrowserNetworkEntry> = emptyList()
)

private class BrowserTabRuntime(
    val tabId: String,
    val webView: WebView
) {
    var url: String = "about:blank"
    var title: String = "New Tab"
    var isLoading: Boolean = false
    var progress: Int = 0
    var canGoBack: Boolean = false
    var canGoForward: Boolean = false
    var lastError: String? = null
    var pageLoadLatch: CountDownLatch? = null
    @Volatile var internetAccessPolicy: String = "Allow"
    @Volatile var allowlistRaw: String = ""
    val consoleLogs: MutableList<BrowserConsoleEntry> = Collections.synchronizedList(mutableListOf())
    val networkLogs: MutableList<BrowserNetworkEntry> = Collections.synchronizedList(mutableListOf())
}

object WebViewBrowserManager {
    private const val MAX_LOG_ENTRIES = 200
    private val mainHandler = Handler(Looper.getMainLooper())
    private val tabCounter = AtomicInteger(1)
    private val tabOrder = mutableListOf<String>()
    private val tabs = linkedMapOf<String, BrowserTabRuntime>()
    private var activeTabId: String = "tab-1"
    private var hostContainer: FrameLayout? = null

    private val mutableState = MutableStateFlow(BrowserSnapshot())
    val state: StateFlow<BrowserSnapshot> = mutableState.asStateFlow()
    private val snapshotPublishScheduled = java.util.concurrent.atomic.AtomicBoolean(false)

    private fun scheduleSnapshotPublish() {
        if (snapshotPublishScheduled.compareAndSet(false, true)) {
            mainHandler.postDelayed({
                snapshotPublishScheduled.set(false)
                publishSnapshotLocked()
            }, 60L)
        }
    }

    private fun resolveTabIdLocked(requestedTabId: String?): String {
        val candidate = requestedTabId?.trim().orEmpty()
        return if (candidate.isNotEmpty() && tabs.containsKey(candidate)) candidate else activeTabId
    }

    private fun publishSnapshotLocked() {
        val active = tabs[activeTabId]
        val tabSummaries = tabOrder.mapNotNull { id ->
            tabs[id]?.let {
                BrowserTabSummary(
                    tabId = it.tabId,
                    url = it.url,
                    title = it.title.ifBlank { it.url.ifBlank { "New Tab" } },
                    isLoading = it.isLoading
                )
            }
        }.ifEmpty { listOf(BrowserTabSummary("tab-1")) }

        mutableState.value = BrowserSnapshot(
            activeTabId = activeTabId,
            url = active?.url ?: "about:blank",
            title = active?.title.orEmpty(),
            isLoading = active?.isLoading == true,
            progress = active?.progress ?: 0,
            canGoBack = active?.canGoBack == true,
            canGoForward = active?.canGoForward == true,
            lastError = active?.lastError,
            tabs = tabSummaries,
            consoleLogs = active?.let { synchronized(it.consoleLogs) { it.consoleLogs.toList() } }.orEmpty(),
            networkLogs = active?.let { synchronized(it.networkLogs) { it.networkLogs.toList() } }.orEmpty()
        )
    }

    private fun appendConsoleLog(tab: BrowserTabRuntime, entry: BrowserConsoleEntry) {
        synchronized(tab.consoleLogs) {
            tab.consoleLogs.add(entry)
            if (tab.consoleLogs.size > MAX_LOG_ENTRIES) {
                tab.consoleLogs.removeAt(0)
            }
        }
        scheduleSnapshotPublish()
    }

    private fun appendNetworkLog(tab: BrowserTabRuntime, entry: BrowserNetworkEntry) {
        synchronized(tab.networkLogs) {
            tab.networkLogs.add(entry)
            if (tab.networkLogs.size > MAX_LOG_ENTRIES) {
                tab.networkLogs.removeAt(0)
            }
        }
        scheduleSnapshotPublish()
    }

    private val INSPECTOR_HOOK_JS = """
        (function() {
          if (window.__agyInspectorInstalled) return;
          window.__agyInspectorInstalled = true;
          function emitConsole(lvl, args) {
            try {
              var msg = Array.prototype.slice.call(args).map(function(a) {
                if (typeof a === 'object') { try { return JSON.stringify(a); } catch(_) { return String(a); } }
                return String(a);
              }).join(' ');
              window.AgyInspector && window.AgyInspector.onConsole(lvl, msg.slice(0, 1500));
            } catch(_) {}
          }
          ['log', 'info', 'warn', 'error'].forEach(function(lvl) {
            var orig = console[lvl];
            console[lvl] = function() {
              emitConsole(lvl, arguments);
              return orig && orig.apply(console, arguments);
            };
          });
          window.addEventListener('error', function(e) {
            emitConsole('error', [e.message + ' (' + (e.filename || '') + ':' + (e.lineno || 0) + ')']);
          });
          window.addEventListener('unhandledrejection', function(e) {
            emitConsole('error', ['UnhandledPromiseRejection: ' + (e.reason && (e.reason.message || e.reason) || 'unknown')]);
          });
          if (window.fetch) {
            var origFetch = window.fetch;
            window.fetch = function(input, init) {
              var start = Date.now();
              var url = typeof input === 'string' ? input : (input && input.url) || '';
              var method = (init && init.method) || 'GET';
              return origFetch.apply(this, arguments).then(function(resp) {
                try {
                  window.AgyInspector && window.AgyInspector.onNetwork(method.toUpperCase(), url, resp.status || 0, Date.now() - start, resp.ok ? '' : ('HTTP ' + resp.status));
                } catch(_) {}
                return resp;
              }).catch(function(err) {
                try {
                  window.AgyInspector && window.AgyInspector.onNetwork(method.toUpperCase(), url, 0, Date.now() - start, String(err && err.message || err));
                } catch(_) {}
                throw err;
              });
            };
          }
          if (window.XMLHttpRequest) {
            var origOpen = XMLHttpRequest.prototype.open;
            var origSend = XMLHttpRequest.prototype.send;
            XMLHttpRequest.prototype.open = function(m, u) {
              this.__agyMethod = (m || 'GET').toUpperCase();
              this.__agyUrl = String(u || '');
              return origOpen.apply(this, arguments);
            };
            XMLHttpRequest.prototype.send = function() {
              var xhr = this;
              var start = Date.now();
              xhr.addEventListener('loadend', function() {
                try {
                  var err = xhr.status >= 400 ? ('HTTP ' + xhr.status) : (xhr.status === 0 ? 'Network error' : '');
                  window.AgyInspector && window.AgyInspector.onNetwork(xhr.__agyMethod || 'GET', xhr.__agyUrl || '', xhr.status || 0, Date.now() - start, err);
                } catch(_) {}
              });
              return origSend.apply(this, arguments);
            };
          }
        })();
    """.trimIndent()

    @SuppressLint("SetJavaScriptEnabled")
    private fun createTabRuntime(context: Context, tabId: String): BrowserTabRuntime {
        val appCtx = context.applicationContext
        val wv = WebView(appCtx)
        val runtime = BrowserTabRuntime(tabId, wv)

        wv.apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = settings.userAgentString.replace("; wv", "")
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            addJavascriptInterface(object {
                @JavascriptInterface
                fun onConsole(level: String, message: String) {
                    appendConsoleLog(runtime, BrowserConsoleEntry(level = level, message = message, source = runtime.url))
                }

                @JavascriptInterface
                fun onNetwork(method: String, url: String, status: Int, durationMs: Long, error: String) {
                    appendNetworkLog(
                        runtime,
                        BrowserNetworkEntry(
                            method = method,
                            url = url,
                            status = status,
                            durationMs = durationMs,
                            error = error
                        )
                    )
                }
            }, "AgyInspector")

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    runtime.progress = newProgress
                    runtime.isLoading = newProgress in 1..99
                    publishSnapshotLocked()
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    runtime.title = title.orEmpty()
                    runtime.url = view?.url ?: runtime.url
                    publishSnapshotLocked()
                }

                override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                    if (consoleMessage != null) {
                        appendConsoleLog(
                            runtime,
                            BrowserConsoleEntry(
                                level = consoleMessage.messageLevel().name.lowercase(),
                                message = consoleMessage.message().orEmpty(),
                                source = "${consoleMessage.sourceId()}:${consoleMessage.lineNumber()}"
                            )
                        )
                    }
                    return super.onConsoleMessage(consoleMessage)
                }
            }

            webViewClient = object : WebViewClient() {
                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val targetUrl = request?.url?.toString().orEmpty()
                    val blockedReason = checkRequestPolicyError(runtime, targetUrl)
                    if (blockedReason != null) {
                        runtime.isLoading = false
                        runtime.lastError = blockedReason
                        appendNetworkLog(
                            runtime,
                            BrowserNetworkEntry(method = request?.method ?: "GET", url = targetUrl, status = 403, error = blockedReason)
                        )
                        mainHandler.post { publishSnapshotLocked() }
                        runtime.pageLoadLatch?.countDown()
                        return true
                    }
                    return false
                }

                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ): WebResourceResponse? {
                    val targetUrl = request?.url?.toString().orEmpty()
                    if (!targetUrl.startsWith("http://", true) && !targetUrl.startsWith("https://", true)) {
                        return null
                    }
                    val blockedReason = checkRequestPolicyError(runtime, targetUrl)
                    if (blockedReason != null) {
                        appendNetworkLog(
                            runtime,
                            BrowserNetworkEntry(method = request?.method ?: "GET", url = targetUrl, status = 403, error = blockedReason)
                        )
                        return WebResourceResponse(
                            "text/plain",
                            "utf-8",
                            403,
                            "Forbidden",
                            emptyMap(),
                            java.io.ByteArrayInputStream(ByteArray(0))
                        )
                    }
                    return null
                }

                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    runtime.url = url ?: runtime.url
                    runtime.isLoading = true
                    runtime.lastError = null
                    runtime.canGoBack = view?.canGoBack() == true
                    runtime.canGoForward = view?.canGoForward() == true
                    publishSnapshotLocked()
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    runtime.url = url ?: view?.url ?: runtime.url
                    runtime.title = view?.title ?: runtime.title
                    runtime.isLoading = false
                    runtime.progress = 100
                    runtime.canGoBack = view?.canGoBack() == true
                    runtime.canGoForward = view?.canGoForward() == true
                    runCatching { view?.evaluateJavascript(INSPECTOR_HOOK_JS, null) }
                    publishSnapshotLocked()
                    runtime.pageLoadLatch?.countDown()
                }

                override fun onReceivedHttpError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    errorResponse: WebResourceResponse?
                ) {
                    val code = errorResponse?.statusCode ?: 0
                    val reqUrl = request?.url?.toString().orEmpty()
                    val method = request?.method ?: "GET"
                    appendNetworkLog(
                        runtime,
                        BrowserNetworkEntry(method = method, url = reqUrl, status = code, error = "HTTP $code")
                    )
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    val reqUrl = request?.url?.toString().orEmpty()
                    val desc = error?.description?.toString() ?: "Page load error"
                    appendNetworkLog(
                        runtime,
                        BrowserNetworkEntry(method = request?.method ?: "GET", url = reqUrl, status = 0, error = desc)
                    )
                    if (request?.isForMainFrame == true) {
                        runtime.isLoading = false
                        runtime.lastError = desc
                        publishSnapshotLocked()
                        runtime.pageLoadLatch?.countDown()
                    }
                }
            }
        }
        return runtime
    }

    private fun ensureTab(context: Context, requestedTabId: String? = null): BrowserTabRuntime {
        if (tabs.isEmpty()) {
            val first = createTabRuntime(context, "tab-1")
            tabs["tab-1"] = first
            tabOrder.add("tab-1")
            activeTabId = "tab-1"
            publishSnapshotLocked()
            return first
        }
        val id = resolveTabIdLocked(requestedTabId)
        return tabs[id]!!
    }

    private fun attachActiveWebViewToHostLocked(context: Context) {
        val container = hostContainer ?: return
        val active = ensureTab(context)
        val wv = active.webView
        (wv.parent as? ViewGroup)?.removeView(wv)
        container.removeAllViews()
        container.addView(
            wv,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
    }

    private fun <T> runOnMainSync(timeoutMs: Long = 10_000L, block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return block()
        }
        val latch = CountDownLatch(1)
        val ref = AtomicReference<T>()
        val errRef = AtomicReference<Throwable?>()
        mainHandler.post {
            try {
                ref.set(block())
            } catch (t: Throwable) {
                errRef.set(t)
            } finally {
                latch.countDown()
            }
        }
        if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            throw IllegalStateException("Timed out waiting for WebView main thread")
        }
        errRef.get()?.let { throw it }
        return ref.get()
    }

    private fun evalJsRawWithTab(context: Context, script: String, tabId: String? = null, timeoutMs: Long = 10_000L): Pair<String, String> {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            throw IllegalStateException("evalJsRaw cannot block synchronously on the main thread")
        }
        val resultRef = AtomicReference<String>("null")
        val resolvedTabRef = AtomicReference<String>(activeTabId)
        val latch = CountDownLatch(1)
        mainHandler.post {
            val runtime = ensureTab(context, tabId)
            resolvedTabRef.set(runtime.tabId)
            runtime.webView.evaluateJavascript(script) { value ->
                resultRef.set(value ?: "null")
                latch.countDown()
            }
        }
        if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            throw IllegalStateException("Timed out evaluating JavaScript")
        }
        return Pair(resolvedTabRef.get(), resultRef.get())
    }

    private fun evalJsRaw(context: Context, script: String, tabId: String? = null, timeoutMs: Long = 10_000L): String =
        evalJsRawWithTab(context, script, tabId, timeoutMs).second

    private fun unquoteJsResult(raw: String): Any? {
        return try {
            JSONObject("{\"v\":$raw}").get("v")
        } catch (_: Exception) {
            raw
        }
    }

    fun attachToHost(context: Context, container: FrameLayout) {
        mainHandler.post {
            hostContainer = container
            attachActiveWebViewToHostLocked(context)
        }
    }

    fun detachFromHost(container: FrameLayout) {
        mainHandler.post {
            if (hostContainer == container) {
                tabs[activeTabId]?.webView?.let { wv ->
                    if (wv.parent == container) container.removeView(wv)
                }
                hostContainer = null
            }
        }
    }

    fun createTab(
        context: Context,
        url: String? = null,
        makeActive: Boolean = true,
        allowlistRaw: String = "",
        internetAccessPolicy: String = "Allow"
    ): JSONObject {
        val createdId = runOnMainSync {
            ensureTab(context)
            val newId = "tab-${tabCounter.incrementAndGet()}"
            val rt = createTabRuntime(context, newId)
            rt.internetAccessPolicy = internetAccessPolicy
            rt.allowlistRaw = allowlistRaw
            tabs[newId] = rt
            tabOrder.add(newId)
            if (makeActive) {
                activeTabId = newId
                attachActiveWebViewToHostLocked(context)
            }
            publishSnapshotLocked()
            newId
        }
        return if (!url.isNullOrBlank()) {
            navigate(
                context = context,
                rawUrl = url,
                allowlistRaw = allowlistRaw,
                internetAccessPolicy = internetAccessPolicy,
                tabId = createdId
            )
        } else {
            status(context, tabId = createdId).put("tabId", createdId)
        }
    }

    fun switchTab(context: Context, tabId: String): JSONObject {
        val switched = runOnMainSync {
            if (!tabs.containsKey(tabId)) return@runOnMainSync false
            activeTabId = tabId
            attachActiveWebViewToHostLocked(context)
            publishSnapshotLocked()
            true
        }
        if (!switched) return JSONObject().put("ok", false).put("error", "Tab not found: $tabId")
        return status(context, tabId = tabId)
    }

    fun closeTab(context: Context, tabId: String): JSONObject {
        val closed = runOnMainSync {
            val target = tabs[tabId] ?: return@runOnMainSync false
            if (tabs.size <= 1) {
                target.url = "about:blank"
                target.title = "New Tab"
                target.consoleLogs.clear()
                target.networkLogs.clear()
                target.webView.loadUrl("about:blank")
                publishSnapshotLocked()
                return@runOnMainSync true
            }
            tabs.remove(tabId)
            tabOrder.remove(tabId)
            runCatching {
                (target.webView.parent as? ViewGroup)?.removeView(target.webView)
                target.webView.destroy()
            }
            if (activeTabId == tabId) {
                activeTabId = tabOrder.lastOrNull() ?: tabs.keys.first()
                attachActiveWebViewToHostLocked(context)
            }
            publishSnapshotLocked()
            true
        }
        return if (closed) listTabs() else JSONObject().put("ok", false).put("error", "Tab not found: $tabId")
    }

    fun listTabs(): JSONObject {
        val snap = mutableState.value
        val arr = JSONArray()
        snap.tabs.forEach { t ->
            arr.put(JSONObject().apply {
                put("tabId", t.tabId)
                put("url", t.url)
                put("title", t.title)
                put("isLoading", t.isLoading)
                put("active", t.tabId == snap.activeTabId)
            })
        }
        return JSONObject().apply {
            put("ok", true)
            put("activeTabId", snap.activeTabId)
            put("tabs", arr)
        }
    }

    fun getConsoleLogs(context: Context, tabId: String? = null, clear: Boolean = false): JSONObject {
        return runOnMainSync {
            val rt = ensureTab(context, tabId)
            val arr = JSONArray()
            synchronized(rt.consoleLogs) {
                rt.consoleLogs.forEach { entry ->
                    arr.put(JSONObject().apply {
                        put("level", entry.level)
                        put("message", entry.message)
                        if (entry.source.isNotBlank()) put("source", entry.source)
                        put("timestampMs", entry.timestampMs)
                    })
                }
                if (clear) rt.consoleLogs.clear()
            }
            if (clear) publishSnapshotLocked()
            JSONObject().apply {
                put("ok", true)
                put("tabId", rt.tabId)
                put("entries", arr)
            }
        }
    }

    fun getNetworkLogs(context: Context, tabId: String? = null, clear: Boolean = false): JSONObject {
        return runOnMainSync {
            val rt = ensureTab(context, tabId)
            val arr = JSONArray()
            synchronized(rt.networkLogs) {
                rt.networkLogs.forEach { entry ->
                    arr.put(JSONObject().apply {
                        put("method", entry.method)
                        put("url", entry.url)
                        put("status", entry.status)
                        put("durationMs", entry.durationMs)
                        if (entry.error.isNotBlank()) put("error", entry.error)
                        put("timestampMs", entry.timestampMs)
                    })
                }
                if (clear) rt.networkLogs.clear()
            }
            if (clear) publishSnapshotLocked()
            JSONObject().apply {
                put("ok", true)
                put("tabId", rt.tabId)
                put("requests", arr)
            }
        }
    }

    fun isUrlAllowedByAllowlist(url: String, allowlistRaw: String): Boolean {
        val entries = allowlistRaw.split(',', '\n', ';')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        if (entries.isEmpty()) return true
        val host = try {
            val javaHost = java.net.URI(url).host?.lowercase().orEmpty()
            javaHost.ifBlank { android.net.Uri.parse(url)?.host?.lowercase().orEmpty() }
        } catch (_: Exception) {
            ""
        }
        if (host.isBlank()) return url.startsWith("about:", true)
        return entries.any { pattern ->
            val clean = pattern
                .removePrefix("https://")
                .removePrefix("http://")
                .substringBefore('/')
                .substringBefore(':')
                .removePrefix("*.")
            clean.isNotEmpty() && (host == clean || host.endsWith(".$clean"))
        }
    }

    private fun isLocalHostOrUri(host: String, lowerUrl: String): Boolean {
        val normHost = host.trim().lowercase().removeSurrounding("[", "]")
        return normHost == "127.0.0.1" ||
            normHost == "localhost" ||
            normHost == "::1" ||
            lowerUrl.startsWith("about:") ||
            lowerUrl.startsWith("file://")
    }

    private fun checkRequestPolicyError(runtime: BrowserTabRuntime, urlStr: String): String? {
        val trimmed = urlStr.trim()
        if (trimmed.isEmpty()) return null
        val lower = trimmed.lowercase()
        if (lower.startsWith("about:") || lower.startsWith("data:") || lower.startsWith("blob:") || lower.startsWith("javascript:")) {
            return null
        }
        val host = try {
            val javaHost = java.net.URI(trimmed).host?.lowercase().orEmpty()
            javaHost.ifBlank { android.net.Uri.parse(trimmed)?.host?.lowercase().orEmpty() }
        } catch (_: Exception) {
            ""
        }
        val isLocal = isLocalHostOrUri(host, lower)
        if (!isLocal && runtime.internetAccessPolicy.equals("Deny", ignoreCase = true)) {
            return "External internet access is disabled by Project Overrides: $trimmed"
        }
        if ((lower.startsWith("http://") || lower.startsWith("https://")) &&
            !isUrlAllowedByAllowlist(trimmed, runtime.allowlistRaw)
        ) {
            return "Blocked by Browser Domain Allowlist: $trimmed"
        }
        return null
    }

    fun navigate(
        context: Context,
        rawUrl: String,
        timeoutMs: Long = 20_000L,
        allowlistRaw: String = "",
        internetAccessPolicy: String = "Allow",
        tabId: String? = null
    ): JSONObject {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return JSONObject().put("ok", false).put("error", "URL is required")
        }
        val url = if (trimmed.startsWith("http://", true) ||
            trimmed.startsWith("https://", true) ||
            trimmed.startsWith("file://", true) ||
            trimmed.startsWith("about:", true)
        ) {
            trimmed
        } else {
            "https://$trimmed"
        }
        val host = runCatching { android.net.Uri.parse(url).host.orEmpty() }.getOrDefault("")
        val lowerUrl = url.lowercase()
        val isLocal = isLocalHostOrUri(host, lowerUrl)
        if (!isLocal && internetAccessPolicy.equals("Deny", ignoreCase = true)) {
            return JSONObject().put("ok", false).put("error", "External internet access is disabled by Project Overrides: $url")
        }
        if ((lowerUrl.startsWith("http://") || lowerUrl.startsWith("https://")) &&
            !isUrlAllowedByAllowlist(url, allowlistRaw)
        ) {
            return JSONObject().put("ok", false).put("error", "Blocked by Browser Domain Allowlist: $url")
        }

        val latch = CountDownLatch(1)
        val resolvedId = runOnMainSync {
            val rt = ensureTab(context, tabId)
            rt.internetAccessPolicy = internetAccessPolicy
            rt.allowlistRaw = allowlistRaw
            val wv = rt.webView
            if (wv.width == 0 || wv.height == 0) {
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, 1080, 1920)
            }
            rt.pageLoadLatch = latch
            wv.loadUrl(url)
            rt.tabId
        }
        val completed = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (completed) {
            try { Thread.sleep(350L) } catch (_: InterruptedException) {}
        }
        return status(context, resolvedId).apply {
            put("timedOut", !completed)
        }
    }

    fun getContent(context: Context, includeHtml: Boolean = false, maxChars: Int = 25_000, tabId: String? = null): JSONObject {
        val script = """
            (function() {
              const els = [];
              const nodes = document.querySelectorAll('a[href], button, input, textarea, select, [role="button"]');
              for (let i = 0; i < nodes.length && els.length < 80; i++) {
                const el = nodes[i];
                const rect = el.getBoundingClientRect();
                if (rect.width === 0 && rect.height === 0) continue;
                const tag = el.tagName.toLowerCase();
                let sel = tag;
                if (el.id) sel = '#' + el.id;
                else if (el.getAttribute('name')) sel = tag + '[name="' + el.getAttribute('name') + '"]';
                else if (el.className && typeof el.className === 'string') {
                  const cls = el.className.trim().split(/\s+/).slice(0, 2).join('.');
                  if (cls) sel = tag + '.' + cls;
                }
                const label = (el.innerText || el.value || el.getAttribute('aria-label') || el.getAttribute('placeholder') || '').trim().replace(/\s+/g, ' ').slice(0, 80);
                els.push({
                  selector: sel,
                  tag: tag,
                  text: label,
                  href: el.getAttribute('href') || ''
                });
              }
              const txt = (document.body ? document.body.innerText : '').trim().slice(0, $maxChars);
              return JSON.stringify({
                url: location.href,
                title: document.title || '',
                text: txt,
                html: ${if (includeHtml) "document.documentElement.outerHTML.slice(0, $maxChars)" else "null"},
                elements: els
              });
            })();
        """.trimIndent()

        val (resolvedTabId, raw) = evalJsRawWithTab(context, script, tabId = tabId)
        return try {
            val jsonStr = unquoteJsResult(raw)?.toString() ?: "{}"
            val data = JSONObject(jsonStr)
            JSONObject().apply {
                put("ok", true)
                put("tabId", resolvedTabId)
                put("url", data.optString("url"))
                put("title", data.optString("title"))
                put("text", data.optString("text"))
                if (includeHtml && !data.isNull("html")) put("html", data.optString("html"))
                put("elements", data.optJSONArray("elements") ?: JSONArray())
            }
        } catch (e: Exception) {
            JSONObject().put("ok", false).put("error", "Failed to read page content: ${e.message}")
        }
    }

    fun click(context: Context, selector: String, tabId: String? = null): JSONObject {
        val q = JSONObject.quote(selector)
        val script = """
            (function() {
              const target = $q;
              let el = null;
              try { el = document.querySelector(target); } catch (_) {}
              if (!el) {
                const candidates = document.querySelectorAll('a, button, [role="button"], input[type="submit"], input[type="button"]');
                const lower = target.toLowerCase();
                for (const c of candidates) {
                  const txt = (c.innerText || c.value || c.getAttribute('aria-label') || '').trim().toLowerCase();
                  if (txt && txt.includes(lower)) { el = c; break; }
                }
              }
              if (!el) return JSON.stringify({ ok: false, error: 'Element not found: ' + target });
              el.scrollIntoView({ block: 'center', inline: 'center' });
              el.focus && el.focus();
              el.click();
              return JSON.stringify({ ok: true, clicked: (el.innerText || el.tagName).trim().slice(0, 80) });
            })();
        """.trimIndent()

        val raw = evalJsRaw(context, script, tabId = tabId)
        try { Thread.sleep(450L) } catch (_: InterruptedException) {}
        val parsed = try {
            JSONObject(unquoteJsResult(raw)?.toString() ?: "{}")
        } catch (_: Exception) {
            JSONObject().put("ok", false).put("error", raw)
        }
        val snap = status(context, tabId = tabId)
        parsed.put("url", snap.optString("url"))
        parsed.put("title", snap.optString("title"))
        return parsed
    }

    fun type(context: Context, selector: String, text: String, submit: Boolean = false, tabId: String? = null): JSONObject {
        val qSel = JSONObject.quote(selector)
        val qTxt = JSONObject.quote(text)
        val script = """
            (function() {
              const sel = $qSel;
              const val = $qTxt;
              let el = null;
              try { el = document.querySelector(sel); } catch (_) {}
              if (!el) return JSON.stringify({ ok: false, error: 'Input not found: ' + sel });
              el.scrollIntoView({ block: 'center' });
              el.focus();
              const proto = el.tagName === 'TEXTAREA' ? HTMLTextAreaElement.prototype : HTMLInputElement.prototype;
              const setter = Object.getOwnPropertyDescriptor(proto, 'value')?.set;
              if (setter) setter.call(el, val); else el.value = val;
              el.dispatchEvent(new Event('input', { bubbles: true }));
              el.dispatchEvent(new Event('change', { bubbles: true }));
              if (${if (submit) "true" else "false"}) {
                if (el.form) {
                  if (typeof el.form.requestSubmit === 'function') el.form.requestSubmit();
                  else el.form.submit();
                }
                else el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
              }
              return JSON.stringify({ ok: true, typed: val.length });
            })();
        """.trimIndent()

        val raw = evalJsRaw(context, script, tabId = tabId)
        if (submit) {
            try { Thread.sleep(500L) } catch (_: InterruptedException) {}
        }
        val parsed = try {
            JSONObject(unquoteJsResult(raw)?.toString() ?: "{}")
        } catch (_: Exception) {
            JSONObject().put("ok", false).put("error", raw)
        }
        val snap = status(context, tabId = tabId)
        parsed.put("url", snap.optString("url"))
        parsed.put("title", snap.optString("title"))
        return parsed
    }

    fun scroll(context: Context, deltaY: Int = 600, toTop: Boolean = false, toBottom: Boolean = false, tabId: String? = null): JSONObject {
        val script = when {
            toTop -> "window.scrollTo(0, 0); JSON.stringify({ ok: true, scrollY: window.scrollY, scrollHeight: document.documentElement.scrollHeight });"
            toBottom -> "window.scrollTo(0, document.documentElement.scrollHeight); JSON.stringify({ ok: true, scrollY: window.scrollY, scrollHeight: document.documentElement.scrollHeight });"
            else -> "window.scrollBy(0, $deltaY); JSON.stringify({ ok: true, scrollY: window.scrollY, scrollHeight: document.documentElement.scrollHeight });"
        }
        val raw = evalJsRaw(context, script, tabId = tabId)
        return try {
            JSONObject(unquoteJsResult(raw)?.toString() ?: "{}")
        } catch (_: Exception) {
            JSONObject().put("ok", true).put("result", raw)
        }
    }

    fun evalJs(context: Context, script: String, jsPolicy: String = "Allow", tabId: String? = null): JSONObject {
        if (jsPolicy.equals("Deny", ignoreCase = true) || jsPolicy.equals("Off", ignoreCase = true)) {
            return JSONObject()
                .put("ok", false)
                .put("error", "Arbitrary JavaScript evaluation is disabled by Browser JS Policy.")
        }
        val (resolvedTabId, raw) = evalJsRawWithTab(context, script, tabId = tabId)
        return JSONObject()
            .put("ok", true)
            .put("tabId", resolvedTabId)
            .put("result", unquoteJsResult(raw))
    }

    fun screenshot(context: Context, outputPath: String? = null, tabId: String? = null): JSONObject {
        val targetFile = if (!outputPath.isNullOrBlank()) {
            File(outputPath).apply { parentFile?.mkdirs() }
        } else {
            File(File(context.filesDir, "tmp").apply { mkdirs() }, "browser_${System.currentTimeMillis()}.png")
        }

        return runOnMainSync {
            val rt = ensureTab(context, tabId)
            val wv = rt.webView
            val width = if (wv.width > 0) wv.width else 1080
            val height = if (wv.height > 0) wv.height else 1920
            if (wv.width == 0 || wv.height == 0) {
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, width, height)
            }
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
                val canvas = Canvas(bitmap)
                wv.draw(canvas)
                FileOutputStream(targetFile).use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
                }
            } finally {
                bitmap.recycle()
            }
            JSONObject().apply {
                put("ok", true)
                put("tabId", rt.tabId)
                put("path", targetFile.absolutePath)
                put("width", width)
                put("height", height)
                put("url", wv.url ?: "about:blank")
                put("title", wv.title.orEmpty())
            }
        }
    }

    /** Reclaims WebView caches and inactive background tabs when Android signals memory pressure. */
    @Suppress("DEPRECATION")
    fun trimMemory(level: Int) {
        mainHandler.post {
            if (tabs.isEmpty()) return@post
            val isCritical = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
                level >= ComponentCallbacks2.TRIM_MEMORY_COMPLETE
            val isLowOrHidden = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW ||
                level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN
            if (!isLowOrHidden) return@post

            tabs.values.forEach { rt ->
                runCatching { rt.webView.clearCache(false) }
                runCatching { rt.webView.freeMemory() }
                if (rt.tabId != activeTabId && !rt.isLoading) {
                    runCatching { rt.webView.onPause() }
                }
            }

            if (isCritical && hostContainer == null) {
                val inactiveIds = tabOrder.filter { it != activeTabId }
                for (id in inactiveIds) {
                    val removed = tabs.remove(id)
                    tabOrder.remove(id)
                    if (removed != null) {
                        removed.pageLoadLatch?.countDown()
                        removed.pageLoadLatch = null
                        runCatching {
                            removed.webView.stopLoading()
                            removed.webView.loadUrl("about:blank")
                            removed.webView.destroy()
                        }
                    }
                }
                if (inactiveIds.isNotEmpty()) {
                    publishSnapshotLocked()
                }
            }
        }
    }

    fun back(context: Context, tabId: String? = null): JSONObject {
        val moved = runOnMainSync {
            val rt = ensureTab(context, tabId)
            val wv = rt.webView
            if (wv.canGoBack()) {
                wv.goBack()
                true
            } else false
        }
        if (moved) {
            try { Thread.sleep(450L) } catch (_: InterruptedException) {}
        }
        return status(context, tabId).put("navigatedBack", moved)
    }

    fun forward(context: Context, tabId: String? = null): JSONObject {
        val moved = runOnMainSync {
            val rt = ensureTab(context, tabId)
            val wv = rt.webView
            if (wv.canGoForward()) {
                wv.goForward()
                true
            } else false
        }
        if (moved) {
            try { Thread.sleep(450L) } catch (_: InterruptedException) {}
        }
        return status(context, tabId).put("navigatedForward", moved)
    }

    fun reload(context: Context, tabId: String? = null): JSONObject {
        val latch = CountDownLatch(1)
        val resolvedId = runOnMainSync {
            val rt = ensureTab(context, tabId)
            rt.pageLoadLatch = latch
            rt.webView.reload()
            rt.tabId
        }
        latch.await(15_000L, TimeUnit.MILLISECONDS)
        return status(context, resolvedId)
    }

    fun status(context: Context, tabId: String? = null): JSONObject {
        return runOnMainSync {
            val rt = ensureTab(context, tabId)
            val wv = rt.webView
            JSONObject().apply {
                put("ok", true)
                put("tabId", rt.tabId)
                put("activeTabId", activeTabId)
                put("tabCount", tabs.size)
                put("url", wv.url ?: rt.url)
                put("title", wv.title ?: rt.title)
                put("isLoading", rt.isLoading)
                put("progress", rt.progress)
                put("canGoBack", wv.canGoBack())
                put("canGoForward", wv.canGoForward())
                if (!rt.lastError.isNullOrBlank()) put("lastError", rt.lastError)
            }
        }
    }
}
