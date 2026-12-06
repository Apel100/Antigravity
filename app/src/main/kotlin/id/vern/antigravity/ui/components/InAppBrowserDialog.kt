package id.vern.antigravity.ui.components

import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.BugReport
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import id.vern.antigravity.browser.WebViewBrowserManager
import id.vern.antigravity.ui.theme.AntigravityAmber
import id.vern.antigravity.ui.theme.AntigravityBlue
import id.vern.antigravity.ui.theme.AntigravityGreen
import id.vern.antigravity.ui.theme.AntigravityRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Composable
fun InAppBrowserDialog(
    initialUrl: String? = null,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val browserState by WebViewBrowserManager.state.collectAsStateWithLifecycle()
    var urlInput by remember { mutableStateOf(initialUrl ?: browserState.url.takeIf { it != "about:blank" } ?: "https://www.google.com") }
    var hostFrame by remember { mutableStateOf<FrameLayout?>(null) }
    var showDevTools by remember { mutableStateOf(false) }
    var devToolsTab by remember { mutableIntStateOf(0) } // 0 = Console, 1 = Network

    LaunchedEffect(browserState.url) {
        if (browserState.url.isNotBlank() && browserState.url != "about:blank") {
            urlInput = browserState.url
        } else {
            urlInput = ""
        }
    }

    LaunchedEffect(initialUrl) {
        val target = initialUrl?.takeIf { it.isNotBlank() }
            ?: if (browserState.url == "about:blank") "https://www.google.com" else null
        if (target != null) {
            scope.launch(Dispatchers.IO) {
                WebViewBrowserManager.navigate(context, target)
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            hostFrame?.let { WebViewBrowserManager.detachFromHost(it) }
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        DialogBlurEffect()
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp,
            shadowElevation = 16.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)),
            modifier = Modifier
                .widthIn(min = 320.dp, max = 720.dp)
                .fillMaxWidth(0.95f)
                .fillMaxHeight(0.90f)
                .padding(8.dp)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Multi-tab bar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    browserState.tabs.forEach { tab ->
                        val isActive = tab.tabId == browserState.activeTabId
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = if (isActive) AntigravityBlue.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            border = if (isActive) BorderStroke(1.dp, AntigravityBlue.copy(alpha = 0.4f)) else null,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    scope.launch(Dispatchers.IO) {
                                        WebViewBrowserManager.switchTab(context, tab.tabId)
                                    }
                                }
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                            ) {
                                Text(
                                    text = tab.title.ifBlank { "New Tab" },
                                    fontSize = 11.sp,
                                    fontWeight = if (isActive) FontWeight.Bold else FontWeight.Normal,
                                    color = if (isActive) AntigravityBlue else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 120.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Close tab",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier
                                        .size(13.dp)
                                        .clickable {
                                            scope.launch(Dispatchers.IO) {
                                                WebViewBrowserManager.closeTab(context, tab.tabId)
                                            }
                                        }
                                )
                            }
                        }
                    }

                    IconButton(
                        onClick = {
                            scope.launch(Dispatchers.IO) {
                                WebViewBrowserManager.createTab(context, "https://www.google.com", makeActive = true)
                            }
                        },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "New tab", modifier = Modifier.size(16.dp))
                    }
                }

                // URL toolbar
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                ) {
                    IconButton(
                        onClick = { scope.launch(Dispatchers.IO) { WebViewBrowserManager.back(context) } },
                        enabled = browserState.canGoBack,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = { scope.launch(Dispatchers.IO) { WebViewBrowserManager.forward(context) } },
                        enabled = browserState.canGoForward,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "Forward",
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                        modifier = Modifier
                            .weight(1f)
                            .height(34.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.CenterStart,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp)
                        ) {
                            BasicTextField(
                                value = urlInput,
                                onValueChange = { urlInput = it },
                                singleLine = true,
                                textStyle = TextStyle(
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 12.5.sp
                                ),
                                cursorBrush = SolidColor(AntigravityBlue),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                                keyboardActions = KeyboardActions(
                                    onGo = {
                                        val target = urlInput.trim()
                                        if (target.isNotEmpty()) {
                                            scope.launch(Dispatchers.IO) {
                                                WebViewBrowserManager.navigate(context, target)
                                            }
                                        }
                                    }
                                ),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }

                    val errCount = browserState.consoleLogs.count { it.level == "error" } +
                        browserState.networkLogs.count { it.status >= 400 || it.error.isNotBlank() }
                    IconButton(
                        onClick = { showDevTools = !showDevTools },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.BugReport,
                            contentDescription = "Inspector",
                            tint = when {
                                errCount > 0 -> AntigravityRed
                                showDevTools -> AntigravityBlue
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.size(17.dp)
                        )
                    }

                    IconButton(
                        onClick = { scope.launch(Dispatchers.IO) { WebViewBrowserManager.reload(context) } },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "Reload",
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close browser",
                            modifier = Modifier.size(17.dp)
                        )
                    }
                }

                if (browserState.isLoading) {
                    LinearProgressIndicator(
                        progress = { (browserState.progress / 100f).coerceIn(0f, 1f) },
                        color = AntigravityBlue,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                    )
                } else {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                }

                AndroidView(
                    factory = { ctx ->
                        FrameLayout(ctx).also { frame ->
                            hostFrame = frame
                            WebViewBrowserManager.attachToHost(ctx, frame)
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                )

                if (showDevTools) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 220.dp)
                            .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                TextButton(onClick = { devToolsTab = 0 }) {
                                    Text(
                                        "Console (${browserState.consoleLogs.size})",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (devToolsTab == 0) FontWeight.Bold else FontWeight.Normal,
                                        color = if (devToolsTab == 0) AntigravityBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                TextButton(onClick = { devToolsTab = 1 }) {
                                    Text(
                                        "Network (${browserState.networkLogs.size})",
                                        fontSize = 11.5.sp,
                                        fontWeight = if (devToolsTab == 1) FontWeight.Bold else FontWeight.Normal,
                                        color = if (devToolsTab == 1) AntigravityBlue else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            TextButton(
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        if (devToolsTab == 0) WebViewBrowserManager.getConsoleLogs(context, clear = true)
                                        else WebViewBrowserManager.getNetworkLogs(context, clear = true)
                                    }
                                }
                            ) {
                                Text("Clear", fontSize = 11.sp)
                            }
                        }

                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                        ) {
                            if (devToolsTab == 0) {
                                items(browserState.consoleLogs) { entry ->
                                    val c = when (entry.level) {
                                        "error" -> AntigravityRed
                                        "warn", "warning" -> AntigravityAmber
                                        else -> MaterialTheme.colorScheme.onSurface
                                    }
                                    Text(
                                        text = "[${entry.level}] ${entry.message}",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = c,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }
                            } else {
                                items(browserState.networkLogs) { net ->
                                    val isErr = net.status >= 400 || net.status == 0 || net.error.isNotBlank()
                                    val c = if (isErr) AntigravityRed else AntigravityGreen
                                    Text(
                                        text = "${net.method} ${if (net.status > 0) net.status else "ERR"} (${net.durationMs}ms) ${net.url} ${net.error}".trim(),
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.5.sp,
                                        color = c,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.padding(vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
