package id.vern.antigravity.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import id.vern.antigravity.R
import id.vern.antigravity.service.AnsiTerminalParser
import id.vern.antigravity.service.TerminalSessionManager
import id.vern.antigravity.ui.theme.AntigravityBlue
import id.vern.antigravity.ui.theme.AntigravityGreen
import id.vern.antigravity.ui.theme.AntigravityRed
import id.vern.antigravity.ui.theme.SemanticColors

@Composable
fun TerminalView(
    modifier: Modifier = Modifier,
    showHeader: Boolean = true
) {
    val context = LocalContext.current
    rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val lines = TerminalSessionManager.lines
    val history = TerminalSessionManager.history
    var historyIndex by TerminalSessionManager.historyIndex
    var commandInput by TerminalSessionManager.commandInput
    val isRunning by TerminalSessionManager.isRunning

    var ctrlSticky by remember { mutableStateOf(false) }
    var altSticky by remember { mutableStateOf(false) }

    val listState = rememberLazyListState()
    val focusRequester = remember { FocusRequester() }

    fun safeRequestFocus(showKeyboard: Boolean = true) {
        try {
            focusRequester.requestFocus()
            if (showKeyboard) {
                keyboardController?.show()
            }
        } catch (_: Exception) {}
    }

    LaunchedEffect(lines.size) {
        if (lines.isNotEmpty()) {
            listState.scrollToItem(lines.size - 1)
        }
    }

    LaunchedEffect(Unit) {
        TerminalSessionManager.initIfNeeded()
        if (TerminalSessionManager.isAgyActive()) {
            TerminalSessionManager.ensureAgyLiveSession(autoSwitch = true)
        } else if (TerminalSessionManager.currentSessionName.value == TerminalSessionManager.AGY_SESSION_NAME) {
            TerminalSessionManager.ensureBionicSession(autoSwitch = true)
        }
        safeRequestFocus(showKeyboard = false)
    }

    fun sendControlOrInput(input: String) {
        val trimmed = input
        val isAgySession = TerminalSessionManager.currentSessionName.value == TerminalSessionManager.AGY_SESSION_NAME
        if (ctrlSticky && trimmed.length == 1) {
            ctrlSticky = false
            val ch = trimmed[0].uppercaseChar()
            if (ch in 'A'..'Z') {
                val ctrlByte = ((ch.code - 'A'.code) + 1).toChar().toString()
                TerminalSessionManager.sendRawInput(context, ctrlByte)
                commandInput = ""
                return
            }
        }
        if (altSticky && trimmed.isNotEmpty()) {
            altSticky = false
            TerminalSessionManager.sendRawInput(context, "\u001B$trimmed")
            commandInput = ""
            return
        }
        if (isAgySession || isRunning || TerminalSessionManager.hasPersistentPty()) {
            if (isRunning && !isAgySession) {
                TerminalSessionManager.sendLineToActiveSession(context, trimmed)
                commandInput = ""
                safeRequestFocus()
                return
            }
        }
        if (trimmed.isBlank()) return
        commandInput = ""
        safeRequestFocus()
        TerminalSessionManager.runCommand(context, trimmed.trim()) {
            safeRequestFocus()
        }
    }

    fun executeTerminalCommand(cmd: String) {
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) return
        commandInput = ""
        safeRequestFocus()
        if (isRunning && TerminalSessionManager.currentSessionName.value != TerminalSessionManager.AGY_SESSION_NAME) {
            TerminalSessionManager.sendLineToActiveSession(context, trimmed)
        } else {
            TerminalSessionManager.runCommand(context, trimmed)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(SemanticColors.TerminalBg)
    ) {
        if (showHeader) {
            Surface(
                color = SemanticColors.TerminalHeaderBg,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val isAgyActive = TerminalSessionManager.currentSessionName.value == TerminalSessionManager.AGY_SESSION_NAME && TerminalSessionManager.isAgyActive()
                    val isSessionBusy = isRunning || isAgyActive
                    val cwdLabel = TerminalSessionManager.currentWorkingDir?.name?.let { " · $it" }.orEmpty()
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(if (isSessionBusy) AntigravityGreen else SemanticColors.TextSlateDark)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(if (isSessionBusy) R.string.terminal_status_busy else R.string.terminal_status_ready) + cwdLabel,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = SemanticColors.TextSlateLight
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = { TerminalSessionManager.clear() },
                            modifier = Modifier.size(32.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Clear,
                                contentDescription = stringResource(R.string.terminal_action_clear),
                                tint = SemanticColors.TextMuted,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    safeRequestFocus()
                }
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            items(lines, key = { it.id }) { line ->
                val isErr = line.isError || line.text.contains("error:", ignoreCase = true) || line.text.contains("failed", ignoreCase = true) || line.text.contains("fatal:", ignoreCase = true)
                val baseColor = when {
                    line.isCommand -> SemanticColors.StatusInfo
                    isErr -> AntigravityRed
                    else -> SemanticColors.TextSlateLight
                }
                val styled = remember(line.id, line.rawAnsi, line.text, baseColor) {
                    val src = line.rawAnsi.ifEmpty { line.text }
                    if (src.contains("\u001B[")) {
                        AnsiTerminalParser.toAnnotatedString(src, baseColor)
                    } else {
                        null
                    }
                }
                if (styled != null) {
                    Text(
                        text = styled,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                    )
                } else {
                    Text(
                        text = line.text,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.5.sp,
                        color = baseColor,
                        lineHeight = 16.sp,
                        modifier = Modifier.fillMaxWidth().padding(vertical = 1.dp)
                    )
                }
            }

            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp, bottom = 8.dp)
                ) {
                    val isAgySession = TerminalSessionManager.currentSessionName.value == TerminalSessionManager.AGY_SESSION_NAME
                    Text(
                        text = if (isAgySession) "> " else if (isRunning) ">> " else "$ ",
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp,
                        color = if (isAgySession) SemanticColors.StatusInfo else AntigravityGreen
                    )
                    BasicTextField(
                        value = commandInput,
                        onValueChange = { updated ->
                            if (ctrlSticky && updated.length == 1) {
                                ctrlSticky = false
                                val ch = updated[0].uppercaseChar()
                                if (ch in 'A'..'Z') {
                                    TerminalSessionManager.sendRawInput(context, ((ch.code - 'A'.code) + 1).toChar().toString())
                                    commandInput = ""
                                    return@BasicTextField
                                }
                            }
                            if (altSticky && updated.length == 1) {
                                altSticky = false
                                TerminalSessionManager.sendRawInput(context, "\u001B$updated")
                                commandInput = ""
                                return@BasicTextField
                            }
                            commandInput = updated
                        },
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            color = Color(0xFFF8FAFC)
                        ),
                        cursorBrush = SolidColor(if (isAgySession) SemanticColors.StatusInfo else AntigravityGreen),
                        visualTransformation = VisualTransformation.None,
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send, autoCorrectEnabled = false),
                        keyboardActions = KeyboardActions(onSend = {
                            sendControlOrInput(commandInput)
                        }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(focusRequester)
                    )
                }
            }
        }

        // Termux-style Extra Keys Bar + Quick Actions
        Surface(
            color = SemanticColors.TerminalHeaderBg,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 8.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    ExtraKeyChip(label = "ESC") {
                        TerminalSessionManager.sendRawInput(context, "\u001B")
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "TAB") {
                        if (!TerminalSessionManager.sendRawInput(context, "\t")) {
                            commandInput += "  "
                        }
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "CTRL", active = ctrlSticky) {
                        ctrlSticky = !ctrlSticky
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "ALT", active = altSticky) {
                        altSticky = !altSticky
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "Ctrl+C") {
                        TerminalSessionManager.killCurrentProcess()
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "Ctrl+D") {
                        TerminalSessionManager.sendRawInput(context, "\u0004")
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "Ctrl+Z") {
                        TerminalSessionManager.sendRawInput(context, "\u001A")
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "\u25B2") {
                        if (isRunning && TerminalSessionManager.hasPersistentPty()) {
                            TerminalSessionManager.sendRawInput(context, "\u001B[A")
                        } else if (history.isNotEmpty() && historyIndex > 0) {
                            historyIndex--
                            commandInput = history[historyIndex]
                        }
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "\u25BC") {
                        if (isRunning && TerminalSessionManager.hasPersistentPty()) {
                            TerminalSessionManager.sendRawInput(context, "\u001B[B")
                        } else if (history.isNotEmpty() && historyIndex < history.size - 1) {
                            historyIndex++
                            commandInput = history[historyIndex]
                        } else if (historyIndex >= history.size - 1) {
                            historyIndex = history.size
                            commandInput = ""
                        }
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "\u25C0") {
                        TerminalSessionManager.sendRawInput(context, "\u001B[D")
                        safeRequestFocus()
                    }
                    ExtraKeyChip(label = "\u25B6") {
                        TerminalSessionManager.sendRawInput(context, "\u001B[C")
                        safeRequestFocus()
                    }
                    listOf("|", "/", "~", "-", "--").forEach { sym ->
                        ExtraKeyChip(label = sym) {
                            commandInput += sym
                            safeRequestFocus()
                        }
                    }

                    val quickShortcuts = listOf(
                        "agy --version",
                        "ls -la",
                        "git status",
                        "pwd",
                        "pkg status",
                        "agy --help"
                    )
                    quickShortcuts.forEach { shortcut ->
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = SemanticColors.CodeSurfaceMuted,
                            modifier = Modifier.clickable {
                                executeTerminalCommand(shortcut)
                                safeRequestFocus()
                            }
                        ) {
                            Text(
                                text = shortcut,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                color = SemanticColors.StatusInfo,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ExtraKeyChip(
    label: String,
    active: Boolean = false,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(4.dp),
        color = if (active) AntigravityBlue else SemanticColors.CodeSurfaceMuted,
        modifier = Modifier.clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            fontFamily = FontFamily.Monospace,
            fontWeight = FontWeight.Bold,
            fontSize = 11.5.sp,
            color = if (active) Color.White else SemanticColors.TextSlate,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
        )
    }
}
