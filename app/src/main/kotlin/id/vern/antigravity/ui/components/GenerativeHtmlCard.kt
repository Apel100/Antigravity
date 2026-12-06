package id.vern.antigravity.ui.components

import android.annotation.SuppressLint
import android.view.MotionEvent
import android.view.ViewGroup
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.UnfoldLess
import androidx.compose.material.icons.filled.UnfoldMore
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import id.vern.antigravity.ui.theme.AntigravityBlue
import id.vern.antigravity.util.MermaidSvgRenderer
import org.json.JSONObject

/**
 * Renders HTML, SVG, Mermaid, and interactive widget fenced blocks inline inside
 * assistant chat bubbles using a sandboxed WebView with code/preview & expand toggles.
 */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun GenerativeHtmlCard(
    language: String,
    code: String,
    onCopy: () -> Unit,
    modifier: Modifier = Modifier
) {
    val normLang = language.trim().lowercase()
    var showRawCode by remember(code, normLang) { mutableStateOf(false) }
    var isExpanded by remember(code, normLang) { mutableStateOf(false) }
    val isDark = isSystemInDarkTheme()

    val titleLabel = when (normLang) {
        "svg" -> "SVG Graphic"
        "mermaid" -> "Mermaid Diagram"
        "widget", "ui", "generative-ui" -> "Interactive Widget"
        else -> "Interactive HTML"
    }

    val renderedDocument = remember(normLang, code, isDark) {
        buildInlineWidgetHtml(normLang, code, isDark)
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = titleLabel,
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    color = AntigravityBlue
                )
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                    IconButton(
                        onClick = { showRawCode = !showRawCode },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(
                            imageVector = if (showRawCode) Icons.Default.Visibility else Icons.Default.Code,
                            contentDescription = if (showRawCode) "Show preview" else "View source",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(15.dp)
                        )
                    }
                    if (!showRawCode) {
                        IconButton(
                            onClick = { isExpanded = !isExpanded },
                            modifier = Modifier.size(26.dp)
                        ) {
                            Icon(
                                imageVector = if (isExpanded) Icons.Default.UnfoldLess else Icons.Default.UnfoldMore,
                                contentDescription = if (isExpanded) "Collapse height" else "Expand height",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(4.dp))
                            .clickable(onClick = onCopy)
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.ContentCopy,
                            contentDescription = "Copy",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "Copy",
                            fontSize = 10.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showRawCode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(12.dp)
                ) {
                    Text(
                        text = code,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            } else {
                val cardHeight = if (isExpanded) 440.dp else 230.dp
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(cardHeight)
                        .background(if (isDark) Color(0xFF0D1117) else Color.White)
                ) {
                    AndroidView(
                        factory = { ctx ->
                            WebView(ctx).apply {
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = false
                                    allowFileAccess = false
                                    allowContentAccess = false
                                    mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                                    useWideViewPort = true
                                    loadWithOverviewMode = true
                                }
                                setOnTouchListener { v, event ->
                                    when (event.actionMasked) {
                                        MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE ->
                                            v.parent?.requestDisallowInterceptTouchEvent(true)
                                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL ->
                                            v.parent?.requestDisallowInterceptTouchEvent(false)
                                    }
                                    false
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean = true

                                    override fun shouldInterceptRequest(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): android.webkit.WebResourceResponse? {
                                        val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                        return if (scheme in setOf("about", "data", "blob")) {
                                            null
                                        } else {
                                            android.webkit.WebResourceResponse(
                                                "text/plain",
                                                "utf-8",
                                                403,
                                                "Blocked",
                                                emptyMap(),
                                                java.io.ByteArrayInputStream(ByteArray(0))
                                            )
                                        }
                                    }
                                }
                            }
                        },
                        update = { wv ->
                            val tagKey = "${normLang}_${code.hashCode()}_$isDark"
                            if (wv.tag != tagKey) {
                                wv.tag = tagKey
                                wv.loadDataWithBaseURL("about:blank", renderedDocument, "text/html", "UTF-8", null)
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(cardHeight)
                    )
                }
            }
        }
    }
}

fun isGenerativeUiLanguage(language: String): Boolean {
    return when (language.trim().lowercase()) {
        "html", "htm", "svg", "mermaid", "widget", "ui", "generative-ui" -> true
        else -> false
    }
}

private fun buildInlineWidgetHtml(lang: String, code: String, isDark: Boolean): String {
    val bg = if (isDark) "#0D1117" else "#FFFFFF"
    val fg = if (isDark) "#E6EDF3" else "#1F2328"

    if (lang == "mermaid") {
        val quoted = JSONObject.quote(code)
        return """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<style>
  html, body { margin: 0; padding: 8px; background: $bg; color: $fg; font-family: system-ui, sans-serif; }
  #mmd-host { width: 100%; overflow-x: auto; }
  pre { font-family: ui-monospace, monospace; font-size: 11.5px; white-space: pre-wrap; margin: 0; }
</style>
${MermaidSvgRenderer.inlineScriptTag(isDark)}
</head>
<body>
<div id="mmd-host"></div>
<script>
  var host = document.getElementById('mmd-host');
  var src = $quoted;
  if (!(window.__renderMermaidOffline && window.__renderMermaidOffline(src, host))) {
    var pre = document.createElement('pre');
    pre.textContent = src;
    host.appendChild(pre);
  }
</script>
</body>
</html>
        """.trimIndent()
    }

    if (lang == "svg") {
        return """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<style>
  html, body { margin: 0; padding: 8px; background: $bg; color: $fg; display: flex; justify-content: center; align-items: center; }
  svg { max-width: 100%; height: auto; }
</style>
</head>
<body>$code</body>
</html>
        """.trimIndent()
    }

    val trimmed = code.trim()
    return if (trimmed.contains("<html", ignoreCase = true) || trimmed.contains("<!doctype", ignoreCase = true)) {
        code
    } else {
        """
<!DOCTYPE html>
<html>
<head>
<meta name="viewport" content="width=device-width, initial-scale=1.0">
<style>
  :root { color-scheme: ${if (isDark) "dark" else "light"}; }
  body { margin: 0; padding: 10px; background: $bg; color: $fg; font-family: -apple-system, Roboto, sans-serif; font-size: 14px; }
</style>
</head>
<body>
$code
</body>
</html>
        """.trimIndent()
    }
}
