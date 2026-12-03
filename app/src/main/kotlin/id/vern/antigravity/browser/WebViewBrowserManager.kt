package id.vern.antigravity.browser

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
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
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

data class BrowserSnapshot(
    val url: String = "about:blank",
    val title: String = "",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val lastError: String? = null
)

object WebViewBrowserManager {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var webView: WebView? = null
    private var hostContainer: FrameLayout? = null
    private var pageLoadLatch: CountDownLatch? = null

    private val mutableState = MutableStateFlow(BrowserSnapshot())
    val state: StateFlow<BrowserSnapshot> = mutableState.asStateFlow()

    @SuppressLint("SetJavaScriptEnabled")
    private fun ensureWebView(context: Context): WebView {
        webView?.let { return it }
        val appCtx = context.applicationContext
        val wv = WebView(appCtx).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = true
                useWideViewPort = true
                loadWithOverviewMode = true
                builtInZoomControls = true
                displayZoomControls = false
                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                userAgentString = settings.userAgentString.replace("; wv", "")
            }
            CookieManager.getInstance().setAcceptCookie(true)
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

            webChromeClient = object : WebChromeClient() {
                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                    mutableState.value = mutableState.value.copy(
                        progress = newProgress,
                        isLoading = newProgress in 1..99
                    )
                }

                override fun onReceivedTitle(view: WebView?, title: String?) {
                    mutableState.value = mutableState.value.copy(
                        title = title.orEmpty(),
                        url = view?.url ?: mutableState.value.url
                    )
                }
            }

            webViewClient = object : WebViewClient() {
                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                    mutableState.value = mutableState.value.copy(
                        url = url ?: mutableState.value.url,
                        isLoading = true,
                        lastError = null,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                }

                override fun onPageFinished(view: WebView?, url: String?) {
                    mutableState.value = mutableState.value.copy(
                        url = url ?: view?.url ?: mutableState.value.url,
                        title = view?.title ?: mutableState.value.title,
                        isLoading = false,
                        progress = 100,
                        canGoBack = view?.canGoBack() == true,
                        canGoForward = view?.canGoForward() == true
                    )
                    pageLoadLatch?.countDown()
                }

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    if (request?.isForMainFrame == true) {
                        mutableState.value = mutableState.value.copy(
                            lastError = error?.description?.toString() ?: "Load error",
                            isLoading = false
                        )
                        pageLoadLatch?.countDown()
                    }
                }
            }
        }
        webView = wv
        return wv
    }

    private fun <T> runOnMainSync(timeoutMs: Long = 10_000L, block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return block()
        }
        val ref = AtomicReference<T>()
        val errRef = AtomicReference<Throwable>()
        val latch = CountDownLatch(1)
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

    private fun evalJsRaw(context: Context, script: String, timeoutMs: Long = 10_000L): String {
        val resultRef = AtomicReference<String>("null")
        val latch = CountDownLatch(1)
        mainHandler.post {
            val wv = ensureWebView(context)
            wv.evaluateJavascript(script) { value ->
                resultRef.set(value ?: "null")
                latch.countDown()
            }
        }
        if (!latch.await(timeoutMs, TimeUnit.MILLISECONDS)) {
            throw IllegalStateException("Timed out evaluating JavaScript")
        }
        return resultRef.get()
    }

    private fun unquoteJsResult(raw: String): Any? {
        return try {
            JSONObject("{\"v\":$raw}").get("v")
        } catch (_: Exception) {
            raw
        }
    }

    fun attachToHost(context: Context, container: FrameLayout) {
        mainHandler.post {
            val wv = ensureWebView(context)
            (wv.parent as? ViewGroup)?.removeView(wv)
            container.removeAllViews()
            container.addView(
                wv,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            hostContainer = container
        }
    }

    fun detachFromHost(container: FrameLayout) {
        mainHandler.post {
            if (hostContainer == container) {
                val wv = webView
                if (wv != null && wv.parent == container) {
                    container.removeView(wv)
                }
                hostContainer = null
            }
        }
    }

    fun isUrlAllowedByAllowlist(url: String, allowlistRaw: String): Boolean {
        val entries = allowlistRaw.split(',', '\n', ';')
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        if (entries.isEmpty()) return true
        val host = try {
            android.net.Uri.parse(url).host?.lowercase().orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (host.isBlank()) return url.startsWith("about:", true)
        return entries.any { pattern ->
            val clean = pattern.removePrefix("*.")
            host == clean || host.endsWith(".$clean")
        }
    }

    fun navigate(context: Context, rawUrl: String, timeoutMs: Long = 20_000L, allowlistRaw: String = ""): JSONObject {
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
        if (!isUrlAllowedByAllowlist(url, allowlistRaw)) {
            return JSONObject().put("ok", false).put("error", "Blocked by Browser Domain Allowlist: $url")
        }

        val latch = CountDownLatch(1)
        mainHandler.post {
            val wv = ensureWebView(context)
            if (wv.width == 0 || wv.height == 0) {
                wv.measure(
                    View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
                )
                wv.layout(0, 0, 1080, 1920)
            }
            pageLoadLatch = latch
            wv.loadUrl(url)
        }
        val completed = latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        if (completed) {
            // Brief settle for client-side SPA hydration
            try { Thread.sleep(350L) } catch (_: InterruptedException) {}
        }
        return status(context).apply {
            put("timedOut", !completed)
        }
    }

    fun getContent(context: Context, includeHtml: Boolean = false, maxChars: Int = 25_000): JSONObject {
        val script = """
            (function() {
              const els = [];
              const nodes = document.querySelectorAll('a[href], button, input, textarea, select, [role="button"]');
              for (let i = 0; i < nodes.length && els.length < 80; i++) {
                const el = nodes[i];
                const rect = el.getBoundingClientRect();
                if (rect.width === 0 && rect.height === 0) continue;
                let selector = el.tagName.toLowerCase();
                if (el.id) {
                  selector = '#' + CSS.escape(el.id);
                } else if (el.getAttribute('name')) {
                  selector += '[name="' + el.getAttribute('name').replace(/"/g, '\\"') + '"]';
                } else if (el.getAttribute('aria-label')) {
                  selector += '[aria-label="' + el.getAttribute('aria-label').replace(/"/g, '\\"') + '"]';
                } else if (el.getAttribute('placeholder')) {
                  selector += '[placeholder="' + el.getAttribute('placeholder').replace(/"/g, '\\"') + '"]';
                } else if (el.className && typeof el.className === 'string') {
                  const cls = el.className.trim().split(/\s+/).slice(0, 2).filter(Boolean).map(c => '.' + CSS.escape(c)).join('');
                  if (cls) selector += cls;
                }
                const label = (el.innerText || el.value || el.getAttribute('aria-label') || el.getAttribute('placeholder') || el.getAttribute('href') || '').trim().replace(/\s+/g, ' ').slice(0, 120);
                els.push({
                  tag: el.tagName.toLowerCase(),
                  selector: selector,
                  text: label,
                  href: el.getAttribute('href') || '',
                  type: el.getAttribute('type') || ''
                });
              }
              return JSON.stringify({
                url: location.href,
                title: document.title || '',
                text: (document.body ? document.body.innerText : '').slice(0, $maxChars),
                html: ${if (includeHtml) "document.documentElement.outerHTML.slice(0, $maxChars)" else "null"},
                elements: els
              });
            })();
        """.trimIndent()

        val raw = evalJsRaw(context, script)
        val parsed = unquoteJsResult(raw)?.toString() ?: "{}"
        return try {
            val data = JSONObject(parsed)
            JSONObject().apply {
                put("ok", true)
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

    fun click(context: Context, selector: String): JSONObject {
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

        val raw = evalJsRaw(context, script)
        try { Thread.sleep(450L) } catch (_: InterruptedException) {}
        val parsed = try {
            JSONObject(unquoteJsResult(raw)?.toString() ?: "{}")
        } catch (_: Exception) {
            JSONObject().put("ok", false).put("error", raw)
        }
        val snap = status(context)
        parsed.put("url", snap.optString("url"))
        parsed.put("title", snap.optString("title"))
        return parsed
    }

    fun type(context: Context, selector: String, text: String, submit: Boolean = false): JSONObject {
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
                if (el.form) el.form.submit();
                else el.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', code: 'Enter', keyCode: 13, bubbles: true }));
              }
              return JSON.stringify({ ok: true, typed: val.length });
            })();
        """.trimIndent()

        val raw = evalJsRaw(context, script)
        if (submit) {
            try { Thread.sleep(500L) } catch (_: InterruptedException) {}
        }
        val parsed = try {
            JSONObject(unquoteJsResult(raw)?.toString() ?: "{}")
        } catch (_: Exception) {
            JSONObject().put("ok", false).put("error", raw)
        }
        val snap = status(context)
        parsed.put("url", snap.optString("url"))
        parsed.put("title", snap.optString("title"))
        return parsed
    }

    fun scroll(context: Context, deltaY: Int = 600, toTop: Boolean = false, toBottom: Boolean = false): JSONObject {
        val script = when {
            toTop -> "window.scrollTo(0, 0); JSON.stringify({ ok: true, scrollY: window.scrollY, scrollHeight: document.documentElement.scrollHeight });"
            toBottom -> "window.scrollTo(0, document.documentElement.scrollHeight); JSON.stringify({ ok: true, scrollY: window.scrollY, scrollHeight: document.documentElement.scrollHeight });"
            else -> "window.scrollBy(0, $deltaY); JSON.stringify({ ok: true, scrollY: window.scrollY, scrollHeight: document.documentElement.scrollHeight });"
        }
        val raw = evalJsRaw(context, script)
        return try {
            JSONObject(unquoteJsResult(raw)?.toString() ?: "{}")
        } catch (_: Exception) {
            JSONObject().put("ok", true)
        }
    }

    fun evalJs(context: Context, script: String, policy: String): JSONObject {
        if (policy.equals("Disabled", ignoreCase = true) || policy.equals("Deny", ignoreCase = true)) {
            return JSONObject()
                .put("ok", false)
                .put("error", "Arbitrary JavaScript evaluation is disabled by Browser JS Policy.")
        }
        val raw = evalJsRaw(context, script)
        return JSONObject()
            .put("ok", true)
            .put("result", unquoteJsResult(raw))
    }

    fun screenshot(context: Context, outputPath: String? = null): JSONObject {
        val targetFile = if (!outputPath.isNullOrBlank()) {
            File(outputPath).apply { parentFile?.mkdirs() }
        } else {
            File(File(context.filesDir, "tmp").apply { mkdirs() }, "browser_${System.currentTimeMillis()}.png")
        }

        return runOnMainSync {
            val wv = ensureWebView(context)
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
            val canvas = Canvas(bitmap)
            wv.draw(canvas)
            FileOutputStream(targetFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 95, out)
            }
            bitmap.recycle()
            JSONObject().apply {
                put("ok", true)
                put("path", targetFile.absolutePath)
                put("width", width)
                put("height", height)
                put("url", wv.url ?: "about:blank")
                put("title", wv.title.orEmpty())
            }
        }
    }

    fun back(context: Context): JSONObject {
        val moved = runOnMainSync {
            val wv = ensureWebView(context)
            if (wv.canGoBack()) {
                wv.goBack()
                true
            } else false
        }
        if (moved) {
            try { Thread.sleep(450L) } catch (_: InterruptedException) {}
        }
        return status(context).put("navigatedBack", moved)
    }

    fun forward(context: Context): JSONObject {
        val moved = runOnMainSync {
            val wv = ensureWebView(context)
            if (wv.canGoForward()) {
                wv.goForward()
                true
            } else false
        }
        if (moved) {
            try { Thread.sleep(450L) } catch (_: InterruptedException) {}
        }
        return status(context).put("navigatedForward", moved)
    }

    fun reload(context: Context): JSONObject {
        val latch = CountDownLatch(1)
        mainHandler.post {
            val wv = ensureWebView(context)
            pageLoadLatch = latch
            wv.reload()
        }
        latch.await(15_000L, TimeUnit.MILLISECONDS)
        return status(context)
    }

    fun status(context: Context): JSONObject {
        return runOnMainSync {
            val wv = ensureWebView(context)
            val snap = mutableState.value
            JSONObject().apply {
                put("ok", true)
                put("url", wv.url ?: snap.url)
                put("title", wv.title ?: snap.title)
                put("isLoading", snap.isLoading)
                put("progress", snap.progress)
                put("canGoBack", wv.canGoBack())
                put("canGoForward", wv.canGoForward())
                if (!snap.lastError.isNullOrBlank()) put("lastError", snap.lastError)
            }
        }
    }
}
