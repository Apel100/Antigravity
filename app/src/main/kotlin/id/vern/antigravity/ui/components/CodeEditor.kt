package id.vern.antigravity.ui.components

import id.vern.antigravity.ui.theme.SemanticColors

import id.vern.antigravity.util.ExternalFileOpener
import id.vern.antigravity.util.MermaidSvgRenderer
import id.vern.antigravity.util.NotebookCellRunner

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Difference
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.vern.antigravity.service.LspClientService
import id.vern.antigravity.service.LspCompletionItem
import kotlinx.coroutines.delay
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.viewinterop.AndroidView
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import kotlinx.coroutines.launch
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import org.json.JSONObject
import id.vern.antigravity.R
import id.vern.antigravity.data.ArtifactComment
import id.vern.antigravity.data.OpenTab
import id.vern.antigravity.ui.theme.AntigravityAmber
import id.vern.antigravity.ui.theme.AntigravityBlue
import java.io.File

private class PreviewWebView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : WebView(context, attrs, defStyleAttr) {
    init {
        layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.MATCH_PARENT
        )
        isVerticalScrollBarEnabled = true
        isHorizontalScrollBarEnabled = false
        isScrollbarFadingEnabled = true
        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                parent?.requestDisallowInterceptTouchEvent(true)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                parent?.requestDisallowInterceptTouchEvent(false)
            }
        }
        return super.onTouchEvent(event)
    }
}

@Composable
fun CodeEditor(
    tab: OpenTab,
    onSaveFile: (File, String) -> Unit,
    onCloseTab: () -> Unit,
    onToggleDiff: () -> Unit,
    comments: List<ArtifactComment> = emptyList(),
    onAddComment: ((lineNumber: Int?, text: String) -> Unit)? = null,
    onRemoveComment: ((commentId: String) -> Unit)? = null,
    onSubmitReview: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    var textFieldValue by remember(tab.id) { mutableStateOf(TextFieldValue(tab.content)) }
    val textContent = textFieldValue.text
    var history by remember(tab.id) { mutableStateOf(listOf(TextFieldValue(tab.content))) }
    var historyIndex by remember(tab.id) { mutableStateOf(0) }
    var showCommentDialog by remember { mutableStateOf(false) }
    var showFindBar by remember(tab.id) { mutableStateOf(false) }
    var findQuery by remember(tab.id) { mutableStateOf("") }
    var replaceQuery by remember(tab.id) { mutableStateOf("") }
    var goToLineInput by remember(tab.id) { mutableStateOf("") }
    var activeMatchIdx by remember(tab.id) { mutableStateOf(0) }
    var isRunningNotebook by remember(tab.id) { mutableStateOf(false) }
    var lspCompletions by remember(tab.id) { mutableStateOf<List<LspCompletionItem>>(emptyList()) }
    val diagnosticsMap by LspClientService.diagnosticsByUri.collectAsStateWithLifecycle()
    val fileDiagnostics = diagnosticsMap[LspClientService.toLspFileUri(tab.file)].orEmpty()
    val scope = rememberCoroutineScope()

    fun updateEditorValue(newValue: TextFieldValue) {
        val textChanged = newValue.text != textFieldValue.text
        textFieldValue = newValue
        if (textChanged && (history.isEmpty() || history.last().text != newValue.text)) {
            val nextHistory = history.take(historyIndex + 1) + newValue
            val maxUndoEntries = 100
            history = if (nextHistory.size > maxUndoEntries) {
                nextHistory.drop(nextHistory.size - maxUndoEntries)
            } else {
                nextHistory
            }
            historyIndex = history.size - 1
        }
    }

    val ext = tab.file.extension.lowercase()
    if (ext == "pdf") {
        PdfViewer(
            file = tab.file,
            onCloseTab = onCloseTab,
            comments = comments,
            onAddComment = onAddComment,
            onRemoveComment = onRemoveComment,
            onSubmitReview = onSubmitReview,
            modifier = modifier
        )
        return
    }
    val isMarkdown = ext in listOf("md", "markdown")
    val isNotebook = ext == "ipynb"
    val isHtml = ext in listOf("html", "htm")
    val isSvg = ext == "svg"
    val isImage = ext in listOf("png", "jpg", "jpeg", "webp", "gif", "ico", "bmp")
    val isPreviewable = isMarkdown || isNotebook || isHtml || isSvg || isImage

    var isPreviewMode by remember(tab.id) { mutableStateOf(isPreviewable) }
    val context = LocalContext.current

    LaunchedEffect(tab.id, textContent, isPreviewMode) {
        if (!isPreviewMode && !isImage && !isSvg) {
            delay(500L)
            LspClientService.syncDocument(context, tab.file, textContent, tab.file.parentFile)
        }
    }
    val isDark = isSystemInDarkTheme()
    val markedJs = remember {
        try {
            context.assets.open("marked.min.js").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            ""
        }
    }

    val isDirty = textContent != tab.originalContent
    val lines = textContent.split("\n")
    val lineCount = lines.size
    val lineNumbersText = remember(lineCount) {
        (1..lineCount).joinToString("\n")
    }

    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    val blockSheetScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset = Offset.Zero

            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource
            ): Offset {
                return available
            }

            override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                return available
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(blockSheetScrollConnection)
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(end = 6.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = tab.title,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isDirty) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "●",
                                color = AntigravityAmber,
                                fontSize = 12.sp
                            )
                        }
                    }
                    Text(
                        text = if (isPreviewMode && isPreviewable) stringResource(R.string.editor_mode_preview) else stringResource(R.string.editor_lines_count, lineCount),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                ) {
                    if (isPreviewable) {
                        Button(
                            onClick = { isPreviewMode = !isPreviewMode },
                            shape = RoundedCornerShape(8.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isPreviewMode) AntigravityBlue else MaterialTheme.colorScheme.surfaceVariant,
                                contentColor = if (isPreviewMode) Color.White else MaterialTheme.colorScheme.onSurface
                            ),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(
                                imageVector = if (isPreviewMode) Icons.Default.Code else Icons.Default.Visibility,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = if (isPreviewMode) stringResource(R.string.editor_mode_raw) else stringResource(R.string.editor_mode_preview),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    if (isNotebook && isPreviewMode) {
                        Button(
                            onClick = {
                                if (!isRunningNotebook) {
                                    isRunningNotebook = true
                                    scope.launch {
                                        val (updatedJson, err) = NotebookCellRunner.runAllCells(
                                            context = context,
                                            notebookJson = textContent,
                                            workingDir = tab.file.parentFile
                                        )
                                        isRunningNotebook = false
                                        if (err != null) {
                                            Toast.makeText(context, err.take(120), Toast.LENGTH_SHORT).show()
                                        } else {
                                            updateEditorValue(TextFieldValue(updatedJson))
                                        }
                                    }
                                }
                            },
                            enabled = !isRunningNotebook,
                            shape = RoundedCornerShape(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                            modifier = Modifier.height(28.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(13.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isRunningNotebook) "Running..." else "Run All", fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    if (!isPreviewMode) {
                        IconButton(
                            onClick = { showFindBar = !showFindBar },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Find and replace",
                                modifier = Modifier.size(18.dp),
                                tint = if (showFindBar) AntigravityBlue else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (!isPreviewMode && tab.originalContent.isNotBlank() && tab.originalContent != textContent) {
                        IconButton(
                            onClick = onToggleDiff,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Difference,
                                contentDescription = stringResource(R.string.editor_btn_diff),
                                modifier = Modifier.size(18.dp),
                                tint = AntigravityBlue
                            )
                        }
                    }

                    if (!isPreviewMode) {
                        IconButton(
                            onClick = {
                                if (historyIndex > 0) {
                                    historyIndex--
                                    textFieldValue = history[historyIndex]
                                }
                            },
                            enabled = historyIndex > 0,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Undo,
                                contentDescription = stringResource(R.string.editor_btn_undo),
                                modifier = Modifier.size(18.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (historyIndex < history.size - 1) {
                                    historyIndex++
                                    textFieldValue = history[historyIndex]
                                }
                            },
                            enabled = historyIndex < history.size - 1,
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Redo,
                                contentDescription = stringResource(R.string.editor_btn_redo),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Button(
                        onClick = {
                            onSaveFile(tab.file, textContent)
                            tab.content = textContent
                            tab.originalContent = textContent
                        },
                        enabled = isDirty,
                        shape = RoundedCornerShape(8.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        modifier = Modifier.height(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Save,
                            contentDescription = null,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(stringResource(R.string.editor_btn_save), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        AnimatedContent(
            targetState = isPreviewMode,
            transitionSpec = {
                fadeIn(animationSpec = tween(200)) togetherWith fadeOut(animationSpec = tween(200))
            },
            label = "EditorPreviewContent",
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) { inPreview ->
            if (inPreview && isPreviewable) {
                when {
                    isMarkdown -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(if (isDark) SemanticColors.CodeBg else Color.White)
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    PreviewWebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.allowFileAccess = true
                                        settings.allowContentAccess = true
                                        settings.useWideViewPort = true
                                        settings.loadWithOverviewMode = true
                                        settings.builtInZoomControls = false
                                        settings.displayZoomControls = false
                                        setOnTouchListener { v, event ->
                                            when (event.actionMasked) {
                                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                                }
                                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                                }
                                            }
                                            false
                                        }
                                        webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(view: WebView?, request: android.webkit.WebResourceRequest?): Boolean {
                                                val url = request?.url?.toString() ?: return false
                                                if (url.startsWith("http://") || url.startsWith("https://") || url.startsWith("file://")) {
                                                    return ExternalFileOpener.openUrlOrFile(ctx, url)
                                                }
                                                return false
                                            }
                                        }
                                    }
                                },
                                update = { webView ->
                                    val contentKey = "${tab.id}_${tab.file.lastModified()}_${textContent.hashCode()}_$isDark"
                                    if (webView.tag != contentKey) {
                                        webView.tag = contentKey
                                        val escapedMarkdown = JSONObject.quote(textContent)
                                        val htmlData = """
                                            <!DOCTYPE html>
                                            <html>
                                            <head>
                                            <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes">
                                            <style>
                                              :root { color-scheme: ${if (isDark) "dark" else "light"}; }
                                              html, body {
                                                margin: 0;
                                                padding: 0;
                                                min-height: 100%;
                                                overflow-x: hidden;
                                                overflow-y: auto;
                                                -webkit-overflow-scrolling: touch;
                                              }
                                              body {
                                                font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
                                                padding: 16px 16px 80px 16px;
                                                line-height: 1.6;
                                                background-color: ${if (isDark) "#0D1117" else "#FFFFFF"};
                                                color: ${if (isDark) "#E6EDF3" else "#1F2328"};
                                                word-wrap: break-word;
                                              }
                                              h1, h2, h3, h4, h5, h6 {
                                                margin-top: 24px;
                                                margin-bottom: 16px;
                                                font-weight: 600;
                                                line-height: 1.25;
                                                border-bottom: ${if (isDark) "1px solid #21262D" else "1px solid #D0D7DE"};
                                                padding-bottom: 0.3em;
                                              }
                                              a { color: #2F81F7; text-decoration: none; }
                                              a:hover { text-decoration: underline; }
                                              code {
                                                padding: 0.2em 0.4em;
                                                margin: 0;
                                                font-size: 85%;
                                                background-color: ${if (isDark) "#161B22" else "#AFB8C133"};
                                                border-radius: 6px;
                                                font-family: ui-monospace, SFMono-Regular, "SF Mono", Menlo, Consolas, monospace;
                                              }
                                              pre {
                                                padding: 16px;
                                                overflow: auto;
                                                font-size: 85%;
                                                line-height: 1.45;
                                                background-color: ${if (isDark) "#161B22" else "#F6F8FA"};
                                                border-radius: 6px;
                                              }
                                              pre code { padding: 0; margin: 0; background: transparent; }
                                              blockquote {
                                                padding: 0 1em;
                                                color: ${if (isDark) "#7D8590" else "#656D76"};
                                                border-left: 0.25em solid ${if (isDark) "#30363D" else "#D0D7DE"};
                                                margin: 0 0 16px 0;
                                              }
                                              table {
                                                border-spacing: 0;
                                                border-collapse: collapse;
                                                margin-top: 0;
                                                margin-bottom: 16px;
                                                width: 100%;
                                                overflow: auto;
                                                display: block;
                                              }
                                              table th, table td {
                                                padding: 6px 13px;
                                                border: 1px solid ${if (isDark) "#30363D" else "#D0D7DE"};
                                              }
                                              table tr:nth-child(2n) {
                                                background-color: ${if (isDark) "#161B22" else "#F6F8FA"};
                                              }
                                              img { max-width: 100%; height: auto; box-sizing: content-box; }
                                              hr {
                                                height: 0.25em;
                                                padding: 0;
                                                margin: 24px 0;
                                                background-color: ${if (isDark) "#30363D" else "#D0D7DE"};
                                                border: 0;
                                              }
                                              ul, ol { padding-left: 2em; }
                                            </style>
                                            <script>
                                            $markedJs
                                            </script>
                                            ${MermaidSvgRenderer.inlineScriptTag(isDark)}
                                            </head>
                                            <body>
                                            <div id="content"></div>
                                            <script>
                                              try {
                                                const raw = $escapedMarkdown;
                                                document.getElementById('content').innerHTML = (typeof marked !== 'undefined' && marked.parse) ? marked.parse(raw) : raw;
                                                document.querySelectorAll('pre code.language-mermaid').forEach(function(codeEl) {
                                                  const pre = codeEl.parentElement;
                                                  const box = document.createElement('div');
                                                  box.style.border = '1px solid ${if (isDark) "#30363D" else "#D0D7DE"}';
                                                  box.style.borderRadius = '8px';
                                                  box.style.margin = '12px 0';
                                                  box.style.overflow = 'hidden';
                                                  const hdr = document.createElement('div');
                                                  hdr.innerText = 'Mermaid Diagram (Offline SVG)';
                                                  hdr.style.fontSize = '11px';
                                                  hdr.style.fontWeight = '600';
                                                  hdr.style.padding = '5px 10px';
                                                  hdr.style.background = '${if (isDark) "#161B22" else "#F6F8FA"}';
                                                  hdr.style.borderBottom = '1px solid ${if (isDark) "#30363D" else "#D0D7DE"}';
                                                  const body = document.createElement('div');
                                                  body.className = 'mermaid';
                                                  body.style.padding = '10px';
                                                  var mermaidSrc = codeEl.textContent || '';
                                                  if (!(window.__renderMermaidOffline && window.__renderMermaidOffline(mermaidSrc, body))) {
                                                    body.style.whiteSpace = 'pre-wrap';
                                                    body.style.fontFamily = 'ui-monospace, monospace';
                                                    body.style.fontSize = '12px';
                                                    body.textContent = mermaidSrc;
                                                  }
                                                  box.appendChild(hdr);
                                                  box.appendChild(body);
                                                  pre.replaceWith(box);
                                                });
                                              } catch (e) {
                                                document.getElementById('content').innerText = e.message;
                                              }
                                            </script>
                                            </body>
                                            </html>
                                        """.trimIndent()
                                        val baseUrl = tab.file.parentFile?.let { "file://${it.absolutePath}/" }
                                        webView.loadDataWithBaseURL(baseUrl, htmlData, "text/html", "UTF-8", null)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    isNotebook -> {
                        val mainHandler = remember { Handler(Looper.getMainLooper()) }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(if (isDark) SemanticColors.CodeBg else Color.White)
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    PreviewWebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.useWideViewPort = true
                                        settings.loadWithOverviewMode = true
                                        settings.builtInZoomControls = false
                                        settings.displayZoomControls = false
                                        addJavascriptInterface(object {
                                            @JavascriptInterface
                                            fun runCell(cellIdx: Int) {
                                                mainHandler.post {
                                                    if (!isRunningNotebook) {
                                                        isRunningNotebook = true
                                                        scope.launch {
                                                            val (updatedJson, err) = NotebookCellRunner.runCell(
                                                                context = context,
                                                                notebookJson = textContent,
                                                                cellIndex = cellIdx,
                                                                workingDir = tab.file.parentFile
                                                            )
                                                            isRunningNotebook = false
                                                            if (err != null) {
                                                                Toast.makeText(context, err.take(120), Toast.LENGTH_SHORT).show()
                                                            } else {
                                                                updateEditorValue(TextFieldValue(updatedJson))
                                                            }
                                                        }
                                                    }
                                                }
                                            }
                                        }, "NbBridge")
                                        webViewClient = WebViewClient()
                                    }
                                },
                                update = { webView ->
                                    val contentKey = "ipynb_${tab.id}_${tab.file.lastModified()}_${textContent.hashCode()}_$isDark"
                                    if (webView.tag != contentKey) {
                                        webView.tag = contentKey
                                        val htmlData = buildNotebookPreviewHtml(textContent, isDark, markedJs)
                                        val baseUrl = tab.file.parentFile?.let { "file://${it.absolutePath}/" }
                                        webView.loadDataWithBaseURL(baseUrl, htmlData, "text/html", "UTF-8", null)
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    isHtml || isSvg -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.White)
                        ) {
                            AndroidView(
                                factory = { ctx ->
                                    PreviewWebView(ctx).apply {
                                        settings.javaScriptEnabled = true
                                        settings.domStorageEnabled = true
                                        settings.allowFileAccess = true
                                        settings.allowContentAccess = true
                                        settings.useWideViewPort = true
                                        settings.loadWithOverviewMode = true
                                        settings.builtInZoomControls = false
                                        settings.displayZoomControls = false
                                        setOnTouchListener { v, event ->
                                            when (event.actionMasked) {
                                                MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                                                    v.parent?.requestDisallowInterceptTouchEvent(true)
                                                }
                                                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                                                    v.parent?.requestDisallowInterceptTouchEvent(false)
                                                }
                                            }
                                            false
                                        }
                                        webViewClient = WebViewClient()
                                    }
                                },
                                update = { webView ->
                                    val contentKey = "${tab.id}_${tab.file.lastModified()}_${textContent.hashCode()}"
                                    if (webView.tag != contentKey) {
                                        webView.tag = contentKey
                                        val mimeType = if (isSvg) "image/svg+xml" else "text/html"
                                        val baseUrl = tab.file.parentFile?.let { "file://${it.absolutePath}/" }
                                        webView.loadDataWithBaseURL(
                                            baseUrl,
                                            textContent,
                                            mimeType,
                                            "UTF-8",
                                            null
                                        )
                                    }
                                },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                    isImage -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(SemanticColors.CodeBg),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = tab.file,
                                contentDescription = tab.title,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(16.dp),
                                contentScale = ContentScale.Fit
                            )
                        }
                    }
                    else -> {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                                .verticalScroll(rememberScrollState())
                                .padding(16.dp)
                        ) {
                            Text(text = textContent, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    AnimatedVisibility(visible = showFindBar) {
                        val matchOffsets = remember(textContent, findQuery) {
                            if (findQuery.isEmpty()) emptyList()
                            else Regex(Regex.escape(findQuery), RegexOption.IGNORE_CASE)
                                .findAll(textContent).map { it.range }.toList()
                        }
                        Surface(
                            color = SemanticColors.CodeSurface,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = findQuery,
                                        onValueChange = { findQuery = it; activeMatchIdx = 0 },
                                        placeholder = { Text("Find...", fontSize = 11.sp) },
                                        singleLine = true,
                                        textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                                        modifier = Modifier.weight(1.2f)
                                    )
                                    Text(
                                        text = if (findQuery.isEmpty()) "0" else if (matchOffsets.isEmpty()) "0/0" else "${(activeMatchIdx % matchOffsets.size) + 1}/${matchOffsets.size}",
                                        fontSize = 10.5.sp,
                                        color = SemanticColors.TextSubtle
                                    )
                                    IconButton(
                                        onClick = {
                                            if (matchOffsets.isNotEmpty()) {
                                                val prev = (activeMatchIdx - 1 + matchOffsets.size) % matchOffsets.size
                                                activeMatchIdx = prev
                                                val rng = matchOffsets[prev]
                                                textFieldValue = textFieldValue.copy(selection = TextRange(rng.first, rng.last + 1))
                                                val lineIdx = textContent.substring(0, rng.first).count { it == '\n' }
                                                scope.launch { vScroll.animateScrollTo((lineIdx * 48).coerceAtLeast(0)) }
                                            }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous", modifier = Modifier.size(16.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            if (matchOffsets.isNotEmpty()) {
                                                val next = (activeMatchIdx + 1) % matchOffsets.size
                                                activeMatchIdx = next
                                                val rng = matchOffsets[next]
                                                textFieldValue = textFieldValue.copy(selection = TextRange(rng.first, rng.last + 1))
                                                val lineIdx = textContent.substring(0, rng.first).count { it == '\n' }
                                                scope.launch { vScroll.animateScrollTo((lineIdx * 48).coerceAtLeast(0)) }
                                            }
                                        },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next", modifier = Modifier.size(16.dp))
                                    }
                                    OutlinedTextField(
                                        value = goToLineInput,
                                        onValueChange = { goToLineInput = it.filter { ch -> ch.isDigit() } },
                                        placeholder = { Text("Line#", fontSize = 11.sp) },
                                        singleLine = true,
                                        textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                                        modifier = Modifier.width(66.dp)
                                    )
                                    TextButton(
                                        onClick = {
                                            val targetLine = (goToLineInput.toIntOrNull() ?: 1).coerceIn(1, lineCount)
                                            var offset = 0
                                            for (i in 0 until (targetLine - 1)) {
                                                offset += lines[i].length + 1
                                            }
                                            textFieldValue = textFieldValue.copy(selection = TextRange(offset.coerceIn(0, textContent.length)))
                                            scope.launch { vScroll.animateScrollTo(((targetLine - 1) * 48).coerceAtLeast(0)) }
                                        },
                                        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp),
                                        modifier = Modifier.height(32.dp)
                                    ) {
                                        Text("Go", fontSize = 11.sp)
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    OutlinedTextField(
                                        value = replaceQuery,
                                        onValueChange = { replaceQuery = it },
                                        placeholder = { Text("Replace with...", fontSize = 11.sp) },
                                        singleLine = true,
                                        textStyle = TextStyle(fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            if (findQuery.isNotEmpty() && matchOffsets.isNotEmpty()) {
                                                val idx = activeMatchIdx % matchOffsets.size
                                                val rng = matchOffsets[idx]
                                                val nextText = textContent.replaceRange(rng.first, rng.last + 1, replaceQuery)
                                                updateEditorValue(TextFieldValue(nextText, TextRange(rng.first + replaceQuery.length)))
                                            }
                                        },
                                        enabled = findQuery.isNotEmpty() && matchOffsets.isNotEmpty()
                                    ) {
                                        Text("Replace", fontSize = 11.sp)
                                    }
                                    TextButton(
                                        onClick = {
                                            if (findQuery.isNotEmpty()) {
                                                val nextText = textContent.replace(findQuery, replaceQuery, ignoreCase = true)
                                                updateEditorValue(TextFieldValue(nextText))
                                            }
                                        },
                                        enabled = findQuery.isNotEmpty()
                                    ) {
                                        Text("All", fontSize = 11.sp)
                                    }
                                }
                            }
                        }
                    }

                    Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .background(SemanticColors.CodeBg)
                ) {
                    Column(
                        modifier = Modifier
                            .width(44.dp)
                            .fillMaxHeight()
                            .verticalScroll(vScroll)
                            .background(SemanticColors.CodeSurface)
                            .padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.End
                    ) {
                        Text(
                            text = lineNumbersText,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = SemanticColors.TextDim,
                            lineHeight = 18.sp,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth().padding(end = 4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.width(8.dp))

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .verticalScroll(vScroll)
                            .horizontalScroll(hScroll)
                            .padding(vertical = 8.dp)
                    ) {
                        BasicTextField(
                            value = textFieldValue,
                            onValueChange = { newVal -> updateEditorValue(newVal) },
                            textStyle = TextStyle(
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                color = Color(0xFFE6EDF3),
                                lineHeight = 18.sp
                            ),
                            visualTransformation = SyntaxHighlighterTransformation(tab.file.extension),
                            cursorBrush = SolidColor(AntigravityBlue),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                }
            }
        }

        if (!isPreviewMode && fileDiagnostics.isNotEmpty()) {
            Surface(
                color = Color(0xFF2B181C),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val errors = fileDiagnostics.count { it.severity == 1 }
                    val warnings = fileDiagnostics.count { it.severity > 1 }
                    Text(
                        text = "LSP: ${errors}E ${warnings}W",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (errors > 0) Color(0xFFFFA198) else AntigravityAmber
                    )
                    fileDiagnostics.take(5).forEach { diag ->
                        Text(
                            text = "L${diag.line}: ${diag.message.take(70)}",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            color = SemanticColors.TextGithubLight,
                            modifier = Modifier
                                .clickable {
                                    val lineStartOffsets = buildList {
                                        add(0)
                                        textContent.forEachIndexed { idx, ch ->
                                            if (ch == '\n') add(idx + 1)
                                        }
                                    }
                                    val targetOffset = lineStartOffsets.getOrElse((diag.line - 1).coerceAtLeast(0)) { 0 }
                                    textFieldValue = textFieldValue.copy(selection = TextRange(targetOffset))
                                }
                                .padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }

        if (!isPreviewMode && lspCompletions.isNotEmpty()) {
            Surface(
                color = Color(0xFF161B22),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    lspCompletions.forEach { item ->
                        Surface(
                            shape = RoundedCornerShape(5.dp),
                            color = AntigravityBlue.copy(alpha = 0.22f),
                            modifier = Modifier.clickable {
                                val cur = textFieldValue
                                val start = cur.selection.min.coerceIn(0, cur.text.length)
                                val end = cur.selection.max.coerceIn(start, cur.text.length)
                                val newText = cur.text.replaceRange(start, end, item.insertText)
                                val nextCursor = start + item.insertText.length
                                updateEditorValue(TextFieldValue(newText, TextRange(nextCursor)))
                                lspCompletions = emptyList()
                            }
                        ) {
                            Text(
                                text = item.label,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = Color(0xFFE6EDF3),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !isPreviewMode,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Surface(
                color = SemanticColors.CodeSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = AntigravityBlue.copy(alpha = 0.25f),
                        modifier = Modifier.clickable {
                            scope.launch {
                                val res = LspClientService.requestCompletions(
                                    context = context,
                                    file = tab.file,
                                    text = textContent,
                                    cursorOffset = textFieldValue.selection.start,
                                    workspaceRoot = tab.file.parentFile
                                )
                                lspCompletions = res
                                if (res.isEmpty()) {
                                    Toast.makeText(context, "No LSP completions (install e.g. pyright / tsserver)", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    ) {
                        Text(
                            text = "LSP",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = AntigravityBlue,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                        )
                    }
                    val symbols = listOf("Tab", "{", "}", "(", ")", "[", "]", "\"", "'", ":", ";", "=", "->", ".", "$")
                    symbols.forEach { sym ->
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = Color(0xFF21262D),
                            modifier = Modifier.clickable {
                                val insertion = if (sym == "Tab") "    " else sym
                                val cur = textFieldValue
                                val start = cur.selection.min.coerceIn(0, cur.text.length)
                                val end = cur.selection.max.coerceIn(start, cur.text.length)
                                val newText = cur.text.replaceRange(start, end, insertion)
                                val nextCursor = start + insertion.length
                                updateEditorValue(TextFieldValue(newText, TextRange(nextCursor)))
                            }
                        ) {
                            Text(
                                text = sym,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = SemanticColors.TextGithubLight,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        if (onAddComment != null || onSubmitReview != null || comments.isNotEmpty()) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (comments.isNotEmpty()) {
                        comments.forEach { comment ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        text = (comment.lineNumber?.let { "L$it: " } ?: "") + comment.text,
                                        style = MaterialTheme.typography.bodySmall,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (onRemoveComment != null) {
                                        IconButton(
                                            onClick = { onRemoveComment(comment.id) },
                                            modifier = Modifier.size(22.dp)
                                        ) {
                                            Icon(Icons.Default.Close, contentDescription = "Remove comment", modifier = Modifier.size(14.dp))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (onAddComment != null) {
                            OutlinedButton(
                                onClick = { showCommentDialog = true },
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(Icons.Default.AddComment, contentDescription = null, modifier = Modifier.size(14.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Comment", fontSize = 11.5.sp)
                            }
                        }
                        Spacer(modifier = Modifier.weight(1f))
                        if (onSubmitReview != null) {
                            Button(
                                onClick = onSubmitReview,
                                shape = RoundedCornerShape(8.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier.height(32.dp)
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(14.dp), tint = Color.White)
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (comments.isEmpty()) "Proceed" else "Review (${comments.size})",
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showCommentDialog && onAddComment != null) {
        var lineText by remember { mutableStateOf("") }
        var commentText by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCommentDialog = false },
            shape = RoundedCornerShape(16.dp),
            title = { Text("Add Review Comment", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = lineText,
                        onValueChange = { lineText = it.filter { ch -> ch.isDigit() } },
                        label = { Text("Line # (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = commentText,
                        onValueChange = { commentText = it },
                        label = { Text("Feedback") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (commentText.isNotBlank()) {
                            onAddComment(lineText.toIntOrNull(), commentText.trim())
                            showCommentDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = AntigravityBlue)
                ) {
                    Text("Add", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCommentDialog = false }) { Text("Cancel") }
            }
        )
    }
}

class SyntaxHighlighterTransformation(private val ext: String) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val highlighted = buildAnnotatedString {
            val str = text.text
            append(str)

            val keywords = when (ext.lowercase()) {
                "kt", "kts" -> listOf("fun", "val", "var", "class", "object", "interface", "package", "import", "return", "if", "else", "when", "for", "while", "override", "private", "public", "suspend", "data")
                "py" -> listOf("def", "class", "import", "from", "return", "if", "elif", "else", "for", "while", "try", "except", "with", "as", "lambda", "yield", "async", "await")
                "js", "ts" -> listOf("function", "const", "let", "var", "class", "import", "export", "return", "if", "else", "switch", "case", "for", "while", "async", "await", "default")
                else -> listOf("fun", "def", "function", "class", "import", "return", "if", "else")
            }

            keywords.forEach { kw ->
                val regex = "\\b$kw\\b".toRegex()
                regex.findAll(str).forEach { match ->
                    addStyle(
                        style = SpanStyle(color = Color(0xFFFF7B72), fontWeight = FontWeight.Bold),
                        start = match.range.first,
                        end = match.range.last + 1
                    )
                }
            }

            val stringRegex = "\"([^\"]*)\"|'([^']*)'".toRegex()
            stringRegex.findAll(str).forEach { match ->
                addStyle(
                    style = SpanStyle(color = Color(0xFFA5D6FF)),
                    start = match.range.first,
                    end = match.range.last + 1
                )
            }

            val commentRegex = "(//[^\n]*|#[^\n]*)".toRegex()
            commentRegex.findAll(str).forEach { match ->
                addStyle(
                    style = SpanStyle(color = SemanticColors.TextSubtle),
                    start = match.range.first,
                    end = match.range.last + 1
                )
            }
        }
        return TransformedText(highlighted, OffsetMapping.Identity)
    }
}

private fun escapeHtml(raw: String): String = raw
    .replace("&", "&amp;")
    .replace("<", "&lt;")
    .replace(">", "&gt;")
    .replace("\"", "&quot;")

private fun joinNotebookLines(value: Any?): String = when (value) {
    is org.json.JSONArray -> buildString {
        for (i in 0 until value.length()) {
            append(value.optString(i))
        }
    }
    is String -> value
    else -> value?.toString().orEmpty()
}

private fun buildNotebookPreviewHtml(notebookJson: String, isDark: Boolean, markedJs: String): String {
    val bg = if (isDark) "#0D1117" else "#FFFFFF"
    val fg = if (isDark) "#E6EDF3" else "#1F2328"
    val cardBg = if (isDark) "#161B22" else "#F6F8FA"
    val border = if (isDark) "#30363D" else "#D0D7DE"
    val muted = if (isDark) "#8B949E" else "#656D76"
    val errBg = if (isDark) "#2D1215" else "#FFEBE9"
    val errFg = if (isDark) "#FFA198" else "#CF222E"

    val bodyHtml = try {
        val root = JSONObject(notebookJson)
        val cells = root.optJSONArray("cells") ?: org.json.JSONArray()
        val language = root.optJSONObject("metadata")
            ?.optJSONObject("kernelspec")
            ?.optString("language")
            ?.ifBlank { null } ?: "python"

        buildString {
            if (cells.length() == 0) {
                append("<p style=\"color:$muted\">Empty notebook (0 cells).</p>")
            }
            for (i in 0 until cells.length()) {
                val cell = cells.optJSONObject(i) ?: continue
                val cellType = cell.optString("cell_type", "code")
                val source = joinNotebookLines(cell.opt("source"))
                when (cellType) {
                    "markdown" -> {
                        val quoted = JSONObject.quote(source)
                        append("<div class=\"cell md-cell\" data-md-index=\"$i\"></div>")
                        append("<script>window.__nbMd = window.__nbMd || {}; window.__nbMd[$i] = $quoted;</script>")
                    }
                    "code" -> {
                        val execCount = if (cell.isNull("execution_count")) " " else cell.opt("execution_count")?.toString() ?: " "
                        append("<div class=\"cell code-cell\">")
                        append("<div class=\"cell-meta\">In [$execCount] · ${escapeHtml(language)}</div>")
                        append("<pre><code>${escapeHtml(source)}</code></pre>")
                        val outputs = cell.optJSONArray("outputs")
                        if (outputs != null && outputs.length() > 0) {
                            append("<div class=\"outputs\">")
                            for (j in 0 until outputs.length()) {
                                val out = outputs.optJSONObject(j) ?: continue
                                when (out.optString("output_type")) {
                                    "stream" -> {
                                        val txt = joinNotebookLines(out.opt("text"))
                                        if (txt.isNotEmpty()) {
                                            append("<pre class=\"out-stream\">${escapeHtml(txt)}</pre>")
                                        }
                                    }
                                    "error" -> {
                                        val ename = out.optString("ename", "Error")
                                        val evalue = out.optString("evalue", "")
                                        append("<pre class=\"out-error\">${escapeHtml("$ename: $evalue")}</pre>")
                                    }
                                    else -> {
                                        val data = out.optJSONObject("data")
                                        if (data != null) {
                                            val png = joinNotebookLines(data.opt("image/png")).trim()
                                            val htmlOut = joinNotebookLines(data.opt("text/html"))
                                            val plain = joinNotebookLines(data.opt("text/plain"))
                                            if (png.isNotEmpty()) {
                                                append("<img class=\"out-img\" src=\"data:image/png;base64,$png\" />")
                                            } else if (htmlOut.isNotEmpty()) {
                                                append("<div class=\"out-html\">$htmlOut</div>")
                                            } else if (plain.isNotEmpty()) {
                                                append("<pre class=\"out-stream\">${escapeHtml(plain)}</pre>")
                                            }
                                        }
                                    }
                                }
                            }
                            append("</div>")
                        }
                        append("</div>")
                    }
                    else -> {
                        append("<div class=\"cell\"><pre><code>${escapeHtml(source)}</code></pre></div>")
                    }
                }
            }
        }
    } catch (e: Exception) {
        "<pre class=\"out-error\">Invalid Jupyter Notebook JSON: ${escapeHtml(e.message ?: "parse error")}</pre>"
    }

    return """
        <!DOCTYPE html>
        <html>
        <head>
        <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=3.0, user-scalable=yes">
        <style>
          :root { color-scheme: ${if (isDark) "dark" else "light"}; }
          body {
            margin: 0;
            padding: 12px 14px 72px 14px;
            font-family: -apple-system, BlinkMacSystemFont, "Segoe UI", Roboto, Helvetica, Arial, sans-serif;
            background: $bg;
            color: $fg;
            line-height: 1.55;
            word-wrap: break-word;
          }
          .cell { margin-bottom: 14px; }
          .code-cell {
            border: 1px solid $border;
            border-radius: 10px;
            overflow: hidden;
            background: $cardBg;
          }
          .cell-meta {
            padding: 5px 10px;
            font-size: 11px;
            font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
            color: $muted;
            border-bottom: 1px solid $border;
          }
          pre {
            margin: 0;
            padding: 10px 12px;
            overflow-x: auto;
            font-size: 12px;
            line-height: 1.45;
            font-family: ui-monospace, SFMono-Regular, Menlo, Consolas, monospace;
          }
          .outputs {
            border-top: 1px solid $border;
            background: $bg;
            padding: 8px 10px;
          }
          .out-stream { padding: 4px 2px; color: $fg; white-space: pre-wrap; }
          .out-error { padding: 8px 10px; border-radius: 6px; background: $errBg; color: $errFg; white-space: pre-wrap; }
          .out-img { max-width: 100%; height: auto; border-radius: 6px; margin-top: 4px; }
          .out-html { overflow-x: auto; font-size: 13px; }
          .md-cell table { border-collapse: collapse; width: 100%; margin: 8px 0; }
          .md-cell th, .md-cell td { border: 1px solid $border; padding: 5px 8px; }
        </style>
        <script>$markedJs</script>
        </head>
        <body>
        $bodyHtml
        <script>
          (function() {
            const map = window.__nbMd || {};
            document.querySelectorAll('[data-md-index]').forEach(function(el) {
              const raw = map[el.getAttribute('data-md-index')] || '';
              el.innerHTML = (typeof marked !== 'undefined' && marked.parse) ? marked.parse(raw) : raw;
            });
            if (window.NbBridge && window.NbBridge.runCell) {
              var allMetas = document.querySelectorAll('.code-cell .cell-meta');
              allMetas.forEach(function(metaEl, codeOrdinal) {
                metaEl.style.display = 'flex';
                metaEl.style.justifyContent = 'space-between';
                metaEl.style.alignItems = 'center';
                var parentCell = metaEl.closest('.code-cell');
                var allCells = Array.prototype.slice.call(document.querySelectorAll('.cell'));
                var realIdx = allCells.indexOf(parentCell);
                var btn = document.createElement('button');
                btn.innerText = 'Run';
                btn.style.background = '#2979FF';
                btn.style.color = '#fff';
                btn.style.border = 'none';
                btn.style.borderRadius = '4px';
                btn.style.padding = '2px 8px';
                btn.style.fontSize = '10px';
                btn.style.fontWeight = '700';
                btn.style.cursor = 'pointer';
                btn.onclick = function() {
                  btn.innerText = 'Running...';
                  btn.disabled = true;
                  window.NbBridge.runCell(realIdx >= 0 ? realIdx : codeOrdinal);
                };
                metaEl.appendChild(btn);
              });
            }
          })();
        </script>
        </body>
        </html>
    """.trimIndent()
}

