package id.vern.antigravity.service

import android.content.Context
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import id.vern.antigravity.R
import id.vern.antigravity.executor.EngineExecutor
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.io.OutputStream
import java.util.concurrent.ConcurrentHashMap

data class TerminalLine(
    val id: Long = System.nanoTime(),
    val text: String,
    val isError: Boolean = false,
    val isCommand: Boolean = false,
    val rawAnsi: String = ""
)

object TerminalSessionManager {
    const val AGY_SESSION_NAME = "AGY Live"
    const val DEFAULT_MAX_BUFFER_LINES = 10_000
    @Volatile
    var maxBufferLines: Int = DEFAULT_MAX_BUFFER_LINES
        private set
    val lines = mutableStateListOf<TerminalLine>()
    val history = mutableStateListOf<String>()
    val historyIndex = mutableIntStateOf(-1)
    val commandInput = mutableStateOf("")
    val isRunning = mutableStateOf(false)
    val sessionNames = mutableStateListOf("Session 1 (Bionic Shell)")
    val currentSessionName = mutableStateOf("Session 1 (Bionic Shell)")
    @Volatile
    var currentWorkingDir: File? = null
    val sessionBuffers = mutableMapOf<String, MutableList<TerminalLine>>()

    private val ptyStartLock = Any()
    private var initialized = false
    private var activeJob: Job? = null
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private val mainHandler = Handler(Looper.getMainLooper())

    private val sessionProcesses = ConcurrentHashMap<String, Process>()
    private val sessionWriters = ConcurrentHashMap<String, OutputStream>()
    private val ptyExecutions = ConcurrentHashMap<String, ForegroundNotification.Execution>()
    private val cwdTrackingEnabled = mutableStateOf(true)

    private fun beginPtyExecution(context: Context, sessionName: String, command: String) {
        val appContext = context.applicationContext ?: context
        runCatching { CoreServerService.startService(appContext) }
        val execution = ForegroundNotification.beginExecution(
            appContext.getString(R.string.notification_agent_command, command)
        )
        ptyExecutions.put(sessionName, execution)?.let { previous ->
            ForegroundNotification.endExecution(previous)
        }
    }

    private fun endPtyExecution(sessionName: String) {
        ptyExecutions.remove(sessionName)?.let { execution ->
            ForegroundNotification.endExecution(execution)
        }
    }

    fun initIfNeeded() {
        if (!initialized) {
            initialized = true
            sessionBuffers.getOrPut(currentSessionName.value) { mutableListOf() }
        }
    }

    fun clear() {
        lines.clear()
        synchronized(sessionBuffers) {
            sessionBuffers[currentSessionName.value]?.clear()
        }
    }

    fun setBufferLimit(limit: Int) {
        val safeLimit = limit.coerceIn(1_000, 50_000)
        maxBufferLines = safeLimit
        synchronized(sessionBuffers) {
            sessionBuffers.values.forEach { buf ->
                if (buf.size > safeLimit) buf.subList(0, buf.size - safeLimit).clear()
            }
        }
        mainHandler.post {
            if (lines.size > safeLimit) {
                lines.removeRange(0, lines.size - safeLimit)
            }
        }
    }

    fun canCloseSession(name: String): Boolean {
        if (name == AGY_SESSION_NAME) return false
        return sessionNames.count { it != AGY_SESSION_NAME } > 1
    }

    fun closeSession(name: String): Boolean {
        if (!canCloseSession(name) || !sessionNames.contains(name)) return false
        val wasCurrent = currentSessionName.value == name
        closePtyProcess(name)
        val idx = sessionNames.indexOf(name)
        sessionNames.remove(name)
        synchronized(sessionBuffers) {
            sessionBuffers.remove(name)
        }
        if (wasCurrent) {
            val fallback = sessionNames.getOrNull((idx - 1).coerceAtLeast(0))
                ?: sessionNames.firstOrNull()
                ?: "Session 1 (Bionic Shell)"
            currentSessionName.value = fallback
            val snapshot = synchronized(sessionBuffers) {
                sessionBuffers.getOrPut(fallback) { mutableListOf() }.toList()
            }
            lines.clear()
            lines.addAll(snapshot)
            isRunning.value = false
        }
        return true
    }

    fun newSession() {
        saveCurrentSessionBuffer()
        val existingNums = sessionNames
            .mapNotNull { Regex("""^Session (\d+)\b""").find(it)?.groupValues?.getOrNull(1)?.toIntOrNull() }
            .toSet()
        var nextNum = 1
        while (nextNum in existingNums) nextNum++
        val name = "Session $nextNum (Bionic Shell)"
        sessionNames.add(name)
        currentSessionName.value = name
        val newBuf = mutableListOf<TerminalLine>()
        val startLine = TerminalLine(text = "[Session $nextNum (Bionic Shell) · PTY Ready]", isCommand = true)
        newBuf.add(startLine)
        synchronized(sessionBuffers) {
            sessionBuffers[name] = newBuf
        }
        lines.clear()
        lines.add(startLine)
    }

    fun ensureAgyLiveSession(autoSwitch: Boolean = false) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!sessionNames.contains(AGY_SESSION_NAME)) {
                sessionNames.add(0, AGY_SESSION_NAME)
                sessionBuffers.getOrPut(AGY_SESSION_NAME) { mutableListOf() }
            }
            if (autoSwitch && currentSessionName.value != AGY_SESSION_NAME) {
                switchSession(AGY_SESSION_NAME)
            }
        } else {
            mainHandler.post {
                if (!sessionNames.contains(AGY_SESSION_NAME)) {
                    sessionNames.add(0, AGY_SESSION_NAME)
                    sessionBuffers.getOrPut(AGY_SESSION_NAME) { mutableListOf() }
                }
                if (autoSwitch && currentSessionName.value != AGY_SESSION_NAME) {
                    switchSession(AGY_SESSION_NAME)
                }
            }
        }
    }

    fun ensureBionicSession(autoSwitch: Boolean = true) {
        val bionicName = sessionNames.firstOrNull { it != AGY_SESSION_NAME } ?: "Session 1 (Bionic Shell)"
        if (autoSwitch && currentSessionName.value != bionicName) {
            switchSession(bionicName)
        }
    }

    fun saveCurrentSessionBuffer() {
        synchronized(sessionBuffers) {
            val currentBuf = sessionBuffers.getOrPut(currentSessionName.value) { mutableListOf() }
            currentBuf.clear()
            currentBuf.addAll(lines)
        }
    }

    fun switchSession(name: String) {
        if (sessionNames.contains(name) && currentSessionName.value != name) {
            saveCurrentSessionBuffer()
            currentSessionName.value = name
            if (name == AGY_SESSION_NAME) {
                pendingAgyLines.clear()
            }
            val snapshot = synchronized(sessionBuffers) {
                sessionBuffers.getOrPut(name) { mutableListOf() }.toList()
            }
            lines.clear()
            lines.addAll(snapshot)
        }
    }

    fun cleanAnsi(text: String): String = AnsiTerminalParser.stripAllAnsi(text)

    fun hasPersistentPty(sessionName: String = currentSessionName.value): Boolean {
        val proc = sessionProcesses[sessionName] ?: return false
        return proc.isAlive
    }

    private fun startPersistentPtyIfNeeded(context: Context, sessionName: String, workingDir: File?): Boolean = synchronized(ptyStartLock) {
        if (sessionName == AGY_SESSION_NAME) return false
        val existing = sessionProcesses[sessionName]
        if (existing != null && existing.isAlive && sessionWriters[sessionName] != null) return true

        closePtyProcess(sessionName)
        val proc = EngineExecutor.openPersistentShellProcess(context, workingDir ?: currentWorkingDir)
            ?: return false
        sessionProcesses[sessionName] = proc
        sessionWriters[sessionName] = proc.outputStream

        Thread {
            try {
                val reader = proc.inputStream.bufferedReader(Charsets.UTF_8)
                val buf = StringBuilder()
                var activePartialLine = false
                var ch: Int
                while (reader.read().also { ch = it } != -1) {
                    val c = ch.toChar()
                    if (c == '\r') {
                        if (buf.isNotEmpty() && !buf.startsWith("__AGY_") && !"__AGY_".startsWith(buf)) {
                            val partial = buf.toString()
                            buf.clear()
                            appendLineToSession(sessionName, partial, isError = false, isUpdate = activePartialLine)
                            activePartialLine = true
                        } else {
                            buf.clear()
                        }
                        continue
                    } else if (c == '\n') {
                        val rawLine = buf.toString()
                        buf.clear()
                        handlePtyOutputLine(sessionName, rawLine, isUpdate = activePartialLine)
                        activePartialLine = false
                    } else {
                        buf.append(c)
                        if (!reader.ready() && buf.isNotEmpty() && !buf.startsWith("__AGY_") && !"__AGY_".startsWith(buf)) {
                            val partial = buf.toString()
                            appendLineToSession(sessionName, partial, isError = false, isUpdate = activePartialLine)
                            activePartialLine = true
                        }
                    }
                }
                if (buf.isNotEmpty()) {
                    handlePtyOutputLine(sessionName, buf.toString(), isUpdate = activePartialLine)
                }
            } catch (_: Exception) {
            } finally {
                endPtyExecution(sessionName)
                if (sessionProcesses.remove(sessionName, proc)) {
                    sessionWriters.remove(sessionName)
                }
            }
        }.apply {
            isDaemon = true
            name = "agy-pty-reader-$sessionName"
            start()
        }
        true
    }

    private fun handlePtyOutputLine(sessionName: String, rawLine: String, isUpdate: Boolean = false) {
        val stripped = cleanAnsi(rawLine)
        if (stripped.startsWith("__AGY_CWD__:")) {
            val newPath = stripped.removePrefix("__AGY_CWD__:").trim()
            if (cwdTrackingEnabled.value && newPath.isNotBlank()) {
                val dir = File(newPath)
                if (dir.exists() && dir.isDirectory) {
                    currentWorkingDir = dir
                }
            }
            mainHandler.post {
                if (currentSessionName.value == sessionName) {
                    isRunning.value = false
                }
            }
            endPtyExecution(sessionName)
            return
        }
        if (stripped.startsWith("__AGY_DONE__:")) {
            mainHandler.post {
                if (currentSessionName.value == sessionName) {
                    isRunning.value = false
                }
            }
            endPtyExecution(sessionName)
            return
        }
        appendLineToSession(sessionName, rawLine, isError = false, isUpdate = isUpdate)
    }

    private fun closePtyProcess(sessionName: String) {
        endPtyExecution(sessionName)
        runCatching { sessionWriters.remove(sessionName)?.close() }
        runCatching { sessionProcesses.remove(sessionName)?.destroyForcibly() }
    }

    fun sendRawInput(context: Context, rawText: String): Boolean {
        val sessionName = currentSessionName.value
        if (sessionName == AGY_SESSION_NAME) {
            if (EngineExecutor.isAgyRunning()) {
                return EngineExecutor.writeToAgyStdin(rawText)
            }
            return false
        }
        if (!hasPersistentPty(sessionName)) {
            if (!startPersistentPtyIfNeeded(context, sessionName, currentWorkingDir)) return false
        }
        val writer = sessionWriters[sessionName] ?: return false
        return try {
            synchronized(writer) {
                writer.write(rawText.toByteArray(Charsets.UTF_8))
                writer.flush()
            }
            true
        } catch (_: Exception) {
            closePtyProcess(sessionName)
            false
        }
    }

    fun appendLine(text: String, isError: Boolean, isUpdate: Boolean) {
        appendLineToSession(currentSessionName.value, text, isError, isUpdate)
    }

    fun appendLineToSession(targetSession: String, text: String, isError: Boolean, isUpdate: Boolean) {
        val clean = cleanAnsi(text)
        if (clean.isEmpty() && isUpdate) return

        mainHandler.post {
            try {
                val newItem = TerminalLine(text = clean, isError = isError, rawAnsi = text)
                synchronized(sessionBuffers) {
                    val buf = sessionBuffers.getOrPut(targetSession) { mutableListOf() }
                    if (isUpdate) {
                        if (buf.isNotEmpty() && !buf.last().isCommand) {
                            buf[buf.size - 1] = buf.last().copy(text = clean, isError = isError, rawAnsi = text)
                        } else {
                            buf.add(newItem)
                        }
                    } else {
                        buf.add(newItem)
                    }
                    if (buf.size > maxBufferLines) buf.subList(0, buf.size - maxBufferLines).clear()
                }
                if (isUpdate) {
                    if (currentSessionName.value == targetSession) {
                        if (lines.isNotEmpty() && !lines.last().isCommand) {
                            lines[lines.size - 1] = lines.last().copy(text = clean, isError = isError, rawAnsi = text)
                        } else {
                            lines.add(newItem)
                        }
                    }
                } else {
                    if (currentSessionName.value == targetSession) {
                        lines.add(newItem)
                    }
                }
                if (lines.size > maxBufferLines) {
                    lines.removeRange(0, lines.size - maxBufferLines)
                }
            } catch (_: Exception) {}
        }
    }

    @Volatile
    private var isAgyFlushPending = false
    private val pendingAgyLines = java.util.concurrent.ConcurrentLinkedQueue<TerminalLine>()

    private fun scheduleAgyFlush() {
        if (isAgyFlushPending || currentSessionName.value != AGY_SESSION_NAME) return
        isAgyFlushPending = true
        mainHandler.postDelayed({ flushQueuedAgyLines() }, 30L)
    }

    private fun flushQueuedAgyLines() {
        isAgyFlushPending = false
        try {
            if (currentSessionName.value == AGY_SESSION_NAME) {
                var count = 0
                while (!pendingAgyLines.isEmpty() && count < 200) {
                    val l = pendingAgyLines.poll() ?: break
                    lines.add(l)
                    count++
                }
                if (lines.size > maxBufferLines) {
                    lines.removeRange(0, lines.size - maxBufferLines)
                }
                if (!pendingAgyLines.isEmpty()) {
                    scheduleAgyFlush()
                }
            } else {
                pendingAgyLines.clear()
            }
        } catch (_: Exception) {
            isAgyFlushPending = false
        }
    }

    fun appendAgyLine(text: String, isError: Boolean = false, isCommand: Boolean = false) {
        val clean = cleanAnsi(text)
        if (clean.isEmpty()) return
        val splitLines = clean.lines()
        val rawLines = text.lines()

        splitLines.forEachIndexed { idx, lineStr ->
            val rawStr = rawLines.getOrElse(idx) { lineStr }
            val item = TerminalLine(text = lineStr, isError = isError, isCommand = isCommand, rawAnsi = rawStr)
            synchronized(sessionBuffers) {
                val buf = sessionBuffers.getOrPut(AGY_SESSION_NAME) { mutableListOf() }
                buf.add(item)
                if (buf.size > maxBufferLines) {
                    buf.subList(0, buf.size - maxBufferLines).clear()
                }
            }
            if (currentSessionName.value == AGY_SESSION_NAME) {
                pendingAgyLines.add(item)
            }
        }

        if (currentSessionName.value == AGY_SESSION_NAME) {
            scheduleAgyFlush()
        }
    }

    fun sendLineToActiveSession(context: Context, lineText: String): Boolean {
        val sessionName = currentSessionName.value
        if (sessionName == AGY_SESSION_NAME) {
            if (EngineExecutor.isAgyRunning()) {
                appendAgyLine("> $lineText", isCommand = true)
                return EngineExecutor.writeToAgyStdin(lineText)
            }
            return false
        }
        return sendRawInput(context, "$lineText\n")
    }

    fun runCommand(context: Context, cmd: String, workingDir: File? = null, onFinished: ((Int) -> Unit)? = null): Job {
        initIfNeeded()
        val trimmed = cmd.trim()
        if (trimmed.isEmpty()) {
            onFinished?.invoke(0)
            return Job()
        }

        if (currentSessionName.value == AGY_SESSION_NAME) {
            val isAgyRunning = EngineExecutor.isAgyRunning()
            if (isAgyRunning) {
                appendAgyLine("> $trimmed", isCommand = true)
                EngineExecutor.writeToAgyStdin(trimmed)
            } else {
                appendAgyLine("> $trimmed", isCommand = true)
                appendAgyLine(context.getString(R.string.terminal_agy_idle_hint), isError = true)
            }
            commandInput.value = ""
            onFinished?.invoke(0)
            return Job()
        }

        val effectiveSession = currentSessionName.value
        val effectiveCwd = workingDir ?: currentWorkingDir
        val cmdLine = TerminalLine(text = "$ $trimmed", isCommand = true)
        lines.add(cmdLine)
        synchronized(sessionBuffers) {
            sessionBuffers.getOrPut(effectiveSession) { mutableListOf() }.add(cmdLine)
        }
        history.add(trimmed)
        historyIndex.intValue = history.size
        commandInput.value = ""

        // If workingDir was explicitly specified (e.g., background/setup caller) or persistent PTY couldn't spawn,
        // use tracked ForegroundNotification execution when onFinished needs exact exit code; otherwise stream via persistent PTY!
        val usePersistentPty = onFinished == null && workingDir == null && startPersistentPtyIfNeeded(context, effectiveSession, effectiveCwd)
        if (usePersistentPty) {
            isRunning.value = true
            beginPtyExecution(context, effectiveSession, trimmed)
            val sent = scope.launch(Dispatchers.IO) {
                // Rely on bash PROMPT_COMMAND for CWD/completion markers so interactive REPLs
                // (python3, node, ssh, etc.) never receive raw shell printf syntax in stdin.
                val ok = sendRawInput(context, "$trimmed\n")
                if (!ok) {
                    endPtyExecution(effectiveSession)
                    mainHandler.post { isRunning.value = false }
                }
            }
            return sent
        }

        isRunning.value = true
        activeJob?.cancel()
        val job = scope.launch {
            val exitCode = ForegroundNotification.trackCommand(context, trimmed) {
                EngineExecutor.executeCommandWithUpdates(context, trimmed, effectiveCwd) { line, isErr, isUpdate ->
                    appendLineToSession(effectiveSession, line, isErr, isUpdate)
                }
            }
            isRunning.value = false
            onFinished?.invoke(exitCode)
        }
        activeJob = job
        return job
    }

    fun killCurrentProcess() {
        val sessionName = currentSessionName.value
        if (sessionName == AGY_SESSION_NAME && EngineExecutor.isAgyRunning()) {
            EngineExecutor.stopUserAgyProcesses()
            appendAgyLine("^C [AGY process stopped by user]", isError = true)
            return
        }
        if (hasPersistentPty(sessionName)) {
            val writer = sessionWriters[sessionName]
            if (writer != null) {
                runCatching {
                    synchronized(writer) {
                        writer.write(byteArrayOf(3)) // ETX / Ctrl+C -> SIGINT to foreground PTY process group
                        writer.flush()
                    }
                }
            }
            endPtyExecution(sessionName)
            val msg = TerminalLine(text = "^C", isError = true)
            lines.add(msg)
            synchronized(sessionBuffers) { sessionBuffers[sessionName]?.add(msg) }
            isRunning.value = false
        } else if (isRunning.value) {
            activeJob?.cancel()
            val msg = TerminalLine(text = "^C [Process terminated by user]", isError = true)
            lines.add(msg)
            synchronized(sessionBuffers) { sessionBuffers[sessionName]?.add(msg) }
            isRunning.value = false
        }
    }

    fun isAgyActive(): Boolean = EngineExecutor.isAgyRunning()

    fun restartShell() {
        val sessionName = currentSessionName.value
        killCurrentProcess()
        closePtyProcess(sessionName)
        clear()
    }
}
