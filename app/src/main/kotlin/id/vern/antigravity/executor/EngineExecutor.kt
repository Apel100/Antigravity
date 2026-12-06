package id.vern.antigravity.executor

import android.content.Context
import android.system.Os
import id.vern.antigravity.data.AcpPermissionOption
import id.vern.antigravity.data.InteractiveQuestionItem
import id.vern.antigravity.data.PendingPermissionPrompt
import id.vern.antigravity.data.PendingQuestionPrompt
import id.vern.antigravity.data.QuestionOptionItem
import id.vern.antigravity.install.BootstrapInstaller
import id.vern.antigravity.oauth.OAuthManager
import id.vern.antigravity.service.TokenUsageTracker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import org.json.JSONArray
import org.json.JSONObject

object EngineExecutor {

    const val ACP_UNAVAILABLE = -42

    @Volatile
    private var isEnvironmentHealed = false

    @Volatile
    private var isGitPermissionsSet = false

    fun invalidateEnvironment() {
        isEnvironmentHealed = false
        isGitPermissionsSet = false
    }

    fun openPersistentShellProcess(context: Context, workingDir: File? = null): Process? {
        healEnvironment(context)

        val filesDir = context.filesDir
        val homeDir = File(filesDir, "home").apply { mkdirs() }
        val tmpDir = File(filesDir, "tmp").apply { mkdirs() }
        val targetCwd = if (workingDir != null && workingDir.exists() && workingDir.isDirectory) workingDir else homeDir

        val prefixBin = File(filesDir, "usr/bin")
        val runtimeBin = File(filesDir, "runtime/bin")
        val engineBin = File(filesDir, "engine/bin")
        val gitExecDir = File(filesDir, "usr/libexec/git-core")
        val validGitExec = if (gitExecDir.exists() && gitExecDir.isDirectory) gitExecDir else null
        val validGitTemplate = File(filesDir, "usr/share/git-core/templates").apply { mkdirs() }

        val bashBin = when {
            File(prefixBin, "bash").canExecute() -> File(prefixBin, "bash").absolutePath
            File(runtimeBin, "bash").canExecute() -> File(runtimeBin, "bash").absolutePath
            File(prefixBin, "sh").canExecute() -> File(prefixBin, "sh").absolutePath
            else -> "/system/bin/sh"
        }

        val pythonBin = listOf(File(prefixBin, "python3"), File(runtimeBin, "python3"))
            .firstOrNull { it.isFile && it.canExecute() }
        val agyPty = File(prefixBin, "agy-pty")
        if (agyPty.isFile && !agyPty.canExecute()) {
            agyPty.setReadable(true, false)
            agyPty.setExecutable(true, false)
            try { Os.chmod(agyPty.absolutePath, 493) } catch (_: Exception) {}
        }

        val cmd = if (pythonBin != null && agyPty.isFile) {
            listOf(pythonBin.absolutePath, "-u", agyPty.absolutePath, bashBin)
        } else {
            listOf(bashBin, "-i")
        }

        val pb = ProcessBuilder(cmd)
        pb.directory(targetCwd)
        pb.redirectErrorStream(true)

        val env = pb.environment()
        env.remove("LD_PRELOAD")
        val prefixLib = File(filesDir, "usr/lib")
        val certFile = File(filesDir, "usr/etc/tls/cert.pem")
        val pathEnv = buildString {
            if (prefixBin.exists()) append("${prefixBin.absolutePath}:")
            if (validGitExec != null) append("${validGitExec.absolutePath}:")
            if (engineBin.exists()) append("${engineBin.absolutePath}:")
            if (runtimeBin.exists()) append("${runtimeBin.absolutePath}:")
            append("/system/bin")
        }
        env["PREFIX"] = File(filesDir, "usr").absolutePath
        env["HOME"] = homeDir.absolutePath
        env["TMPDIR"] = tmpDir.absolutePath
        env["PWD"] = targetCwd.absolutePath
        env["PROMPT_COMMAND"] = "printf '__AGY_CWD__:%s\\n__AGY_DONE__:%s\\n' \"\$PWD\" \"\$?\""
        env["GIT_CONFIG_NOSYSTEM"] = "1"
        env["GIT_ATTR_NOSYSTEM"] = "1"
        env["GIT_TERMINAL_PROMPT"] = "0"
        if (validGitExec != null) env["GIT_EXEC_PATH"] = validGitExec.absolutePath
        env["GIT_TEMPLATE_DIR"] = validGitTemplate.absolutePath
        env["PATH"] = pathEnv
        env["SHELL"] = bashBin
        env["TERM"] = "xterm-256color"
        env["LANG"] = "en_US.UTF-8"
        env["LD_LIBRARY_PATH"] = "${prefixLib.absolutePath}:/system/lib64"
        env["SSL_CERT_FILE"] = certFile.absolutePath
        env["CURL_CA_BUNDLE"] = certFile.absolutePath
        env["GIT_SSL_CAINFO"] = certFile.absolutePath
        env["OPENSSL_CONF"] = File(filesDir, "usr/etc/tls/openssl.cnf").absolutePath
        env["GODEBUG"] = "netdns=go"
        env["AGY_APPLICATION_ID"] = context.packageName
        env["APPLICATION_ID"] = context.packageName
        env["ANTIGRAVITY_APP_DATA_DIR"] = File(homeDir, ".gemini/antigravity-cli").apply { mkdirs() }.absolutePath
        return runCatching { pb.start() }.getOrNull()
    }

    suspend fun executeCommand(
        context: Context,
        command: String,
        workingDir: File? = null,
        onOutputLine: (String, Boolean) -> Unit
    ): Int = executeCommandWithUpdates(context, command, workingDir) { line, isErr, isUpdate ->
        onOutputLine(line, isErr)
    }

    suspend fun executeCommandWithUpdates(
        context: Context,
        command: String,
        workingDir: File? = null,
        onOutput: (String, Boolean, Boolean) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        healEnvironment(context)

        val filesDir = context.filesDir
        val homeDir = File(filesDir, "home").apply { mkdirs() }
        val tmpDir = File(filesDir, "tmp").apply { mkdirs() }
        val targetCwd = if (workingDir != null && workingDir.exists() && workingDir.isDirectory) workingDir else homeDir

        val prefixBin = File(filesDir, "usr/bin")
        val runtimeBin = File(filesDir, "runtime/bin")
        val engineBin = File(filesDir, "engine/bin")
        val gitExecDir = File(filesDir, "usr/libexec/git-core")
        val validGitExec = if (gitExecDir.exists() && gitExecDir.isDirectory) gitExecDir else null
        val validGitTemplate = File(filesDir, "usr/share/git-core/templates").apply { mkdirs() }

        val pathEnv = buildString {
            if (prefixBin.exists()) append("${prefixBin.absolutePath}:")
            if (validGitExec != null) append("${validGitExec.absolutePath}:")
            if (engineBin.exists()) append("${engineBin.absolutePath}:")
            if (runtimeBin.exists()) append("${runtimeBin.absolutePath}:")
            append("/system/bin")
        }

        val bashFile = File(prefixBin, "bash")
        if (bashFile.exists() && !bashFile.canExecute()) {
            bashFile.setReadable(true, false)
            bashFile.setExecutable(true, false)
            try { Os.chmod(bashFile.absolutePath, 493) } catch (e: Exception) {}
        }
        val shFile = File(prefixBin, "sh")
        if (shFile.exists() && !shFile.canExecute()) {
            shFile.setReadable(true, false)
            shFile.setExecutable(true, false)
            try { Os.chmod(shFile.absolutePath, 493) } catch (e: Exception) {}
        }
        val gitFile = File(prefixBin, "git")
        if (gitFile.exists() && !gitFile.canExecute()) {
            gitFile.setReadable(true, false)
            gitFile.setExecutable(true, false)
            try { Os.chmod(gitFile.absolutePath, 493) } catch (e: Exception) {}
        }

        val bashBin = when {
            File(prefixBin, "bash").canExecute() -> File(prefixBin, "bash").absolutePath
            File(runtimeBin, "bash").canExecute() -> File(runtimeBin, "bash").absolutePath
            File(prefixBin, "sh").canExecute() -> File(prefixBin, "sh").absolutePath
            else -> "/system/bin/sh"
        }

        try {
            OAuthManager.checkAndImportExistingToken(context)
            OAuthManager.syncCompanionStateFiles(context)
        } catch (e: Exception) {}

        try {
            val pb = ProcessBuilder(bashBin, "-c", command)
            pb.directory(targetCwd)

            val env = pb.environment()
            env.remove("LD_PRELOAD")
            val prefixLib = File(filesDir, "usr/lib")
            val certFile = File(filesDir, "usr/etc/tls/cert.pem")
            env["PREFIX"] = File(filesDir, "usr").absolutePath
            env["HOME"] = homeDir.absolutePath
            env["TMPDIR"] = tmpDir.absolutePath
            env["PWD"] = targetCwd.absolutePath
            env["GIT_CONFIG_NOSYSTEM"] = "1"
            env["GIT_ATTR_NOSYSTEM"] = "1"
            env["GIT_TERMINAL_PROMPT"] = "0"
            if (validGitExec != null) {
                env["GIT_EXEC_PATH"] = validGitExec.absolutePath
                if (!isGitPermissionsSet) {
                    validGitExec.listFiles()?.forEach { file ->
                        file.setReadable(true, false)
                        file.setExecutable(true, false)
                        try { Os.chmod(file.absolutePath, 493) } catch (e: Exception) {}
                    }
                    isGitPermissionsSet = true
                }
            }
            env["GIT_TEMPLATE_DIR"] = validGitTemplate.absolutePath
            env["PATH"] = pathEnv
            env["SHELL"] = bashBin
            env["TERM"] = "xterm-256color"
            env["LANG"] = "en_US.UTF-8"
            val ldPaths = mutableListOf(prefixLib.absolutePath, "/system/lib64")
            env["LD_LIBRARY_PATH"] = ldPaths.joinToString(":")
            env["SSL_CERT_FILE"] = certFile.absolutePath
            env["CURL_CA_BUNDLE"] = certFile.absolutePath
            env["GIT_SSL_CAINFO"] = certFile.absolutePath
            env["OPENSSL_CONF"] = File(filesDir, "usr/etc/tls/openssl.cnf").absolutePath
            env["GODEBUG"] = "netdns=go"
            env["AGY_APPLICATION_ID"] = context.packageName
            env["APPLICATION_ID"] = context.packageName
            env["ANTIGRAVITY_APP_DATA_DIR"] = File(homeDir, ".gemini/antigravity-cli").apply { mkdirs() }.absolutePath

            val process = pb.start()

            val stdoutThread = Thread {
                streamOutput(process.inputStream, false, onOutput)
            }

            val stderrThread = Thread {
                streamOutput(process.errorStream, true, onOutput)
            }

            stdoutThread.start()
            stderrThread.start()

            val exitCode = try {
                process.waitFor()
            } finally {
                try { process.outputStream.close() } catch (e: Exception) {}
            }
            stdoutThread.join(1000)
            stderrThread.join(1000)
            exitCode
        } catch (e: Exception) {
            onOutput("Execution error: ${e.message}", true, false)
            -1
        }
    }

    private fun streamOutput(
        inputStream: java.io.InputStream,
        isError: Boolean,
        onOutput: (String, Boolean, Boolean) -> Unit
    ) {
        try {
            val reader = BufferedReader(InputStreamReader(inputStream, Charsets.UTF_8), 8192)
            val buffer = StringBuilder()
            var ch: Int
            while (reader.read().also { ch = it } != -1) {
                val c = ch.toChar()
                if (c == '\r') {
                    if (reader.ready()) {
                        reader.mark(1)
                        val next = reader.read()
                        if (next == '\n'.code) {
                            val line = buffer.toString()
                            buffer.clear()
                            onOutput(line, isError, false)
                            continue
                        } else if (next != -1) {
                            reader.reset()
                        }
                    }
                    val line = buffer.toString()
                    buffer.clear()
                    if (line.isNotEmpty()) {
                        onOutput(line, isError, true)
                    }
                } else if (c == '\n') {
                    val line = buffer.toString()
                    buffer.clear()
                    onOutput(line, isError, false)
                } else {
                    buffer.append(c)
                }
            }
            if (buffer.isNotEmpty()) {
                onOutput(buffer.toString(), isError, false)
            }
        } catch (e: Exception) {}
    }

    suspend fun executeAgy(
        context: Context,
        args: List<String>,
        workingDir: File? = null,
        conversationId: String = DEFAULT_PROCESS_KEY,
        onOutputLine: (String, Boolean) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        val filesDir = context.filesDir
        val prefixDir = File(filesDir, "usr")
        val engineDir = File(filesDir, "engine")
        val agyBin = listOf(
            File(engineDir, "bin/agy"),
            File(filesDir, "tmp/engine/bin/agy"),
            File(filesDir, "runtime/bin/agy")
        ).firstOrNull { it.exists() && it.isFile } ?: File(engineDir, "bin/agy")
        val ldBin = listOf(
            File(engineDir, "glibc/lib/ld-linux-aarch64.so.1"),
            File(filesDir, "runtime/lib/ld-linux-aarch64.so.1"),
            File(filesDir, "tmp/engine/glibc/lib/ld-linux-aarch64.so.1")
        ).firstOrNull { it.exists() && it.isFile } ?: File(engineDir, "glibc/lib/ld-linux-aarch64.so.1")
        val libDir = listOf(
            File(engineDir, "glibc/lib"),
            File(filesDir, "runtime/lib"),
            File(filesDir, "tmp/engine/glibc/lib")
        ).firstOrNull { it.exists() && it.isDirectory } ?: File(engineDir, "glibc/lib")
        val prefixLib = File(prefixDir, "lib")
        val homeDir = File(filesDir, "home").apply { mkdirs() }
        val tmpDir = File(filesDir, "tmp").apply { mkdirs() }
        val certFile = File(prefixDir, "etc/tls/cert.pem")
        val targetCwd = if (workingDir != null && workingDir.exists() && workingDir.isDirectory) workingDir else homeDir

        try {
            BootstrapInstaller.ensurePermissions(context)
            OAuthManager.checkAndImportExistingToken(context)
            OAuthManager.syncCompanionStateFiles(context)

            val gitConfig = File(homeDir, ".gitconfig")
            val safeLine = "[safe]\n\tdirectory = *\n"
            if (!gitConfig.exists()) {
                gitConfig.writeText(safeLine)
            } else if (!gitConfig.readText().contains("directory = *")) {
                gitConfig.appendText("\n$safeLine")
            }

            val rootConfig = File(filesDir, ".gemini/config")
            val homeConfig = File(homeDir, ".gemini/config")
            if (rootConfig.exists() && (!homeConfig.exists() || homeConfig.list().isNullOrEmpty())) {
                homeConfig.mkdirs()
                rootConfig.copyRecursively(homeConfig, overwrite = false)
            } else if (homeConfig.exists() && (!rootConfig.exists() || rootConfig.list().isNullOrEmpty())) {
                rootConfig.mkdirs()
                homeConfig.copyRecursively(rootConfig, overwrite = false)
            }

            val storedPerms = id.vern.antigravity.service.PermissionConfigService.loadStoredPermissionsSync(context)
            val candidateConfigs = listOf(
                File(rootConfig, "config.json"),
                File(homeConfig, "config.json"),
                File(homeDir, ".gemini/antigravity-cli/settings.json")
            )
            for (cf in candidateConfigs) {
                try {
                    if (!cf.exists() || cf.length() == 0L) {
                        cf.parentFile?.mkdirs()
                        val obj = org.json.JSONObject()
                        val userSettings = org.json.JSONObject().apply {
                            put("planReviewPolicy", storedPerms.planReviewPolicy)
                            put("autoExecutionPolicy", storedPerms.autoExecutionPolicy)
                            put("enableTerminalSandbox", storedPerms.enableTerminalSandbox)
                            put("nonWorkspaceFileAccessPolicy", storedPerms.nonWorkspaceFileAccessPolicy)
                            put("securityPreset", storedPerms.securityPreset)
                        }
                        obj.put("userSettings", userSettings)
                        cf.writeText(obj.toString(2), Charsets.UTF_8)
                    }
                } catch (e: Throwable) {}
            }
            id.vern.antigravity.service.PermissionConfigService.syncSettingsJsonFiles(context, storedPerms)
        } catch (e: Exception) {}

        if (ldBin.exists() && agyBin.exists()) {
            return@withContext try {
                val libraryPaths = listOf(libDir.absolutePath, prefixLib.absolutePath)
                    .filter { File(it).exists() }
                    .joinToString(":")

                val cmdList = mutableListOf(
                    ldBin.absolutePath,
                    "--library-path",
                    libraryPaths,
                    agyBin.absolutePath
                ).apply { addAll(args) }

                val pb = ProcessBuilder(cmdList)
                pb.directory(targetCwd)

                val gitExecDir = File(prefixDir, "libexec/git-core")
                val validGitExec = if (gitExecDir.exists() && gitExecDir.isDirectory) gitExecDir else null
                if (validGitExec != null && !isGitPermissionsSet) {
                    validGitExec.listFiles()?.forEach { file ->
                        file.setReadable(true, false)
                        file.setExecutable(true, false)
                        try { Os.chmod(file.absolutePath, 493) } catch (e: Exception) {}
                    }
                    isGitPermissionsSet = true
                }
                val validGitTemplate = File(prefixDir, "share/git-core/templates").apply { mkdirs() }

                val env = pb.environment()
                env.remove("LD_PRELOAD")
                env["PREFIX"] = prefixDir.absolutePath
                env["HOME"] = homeDir.absolutePath
                env["TMPDIR"] = tmpDir.absolutePath
                env["PWD"] = targetCwd.absolutePath
                env["GIT_CONFIG_NOSYSTEM"] = "1"
                env["GIT_ATTR_NOSYSTEM"] = "1"
                env["GIT_TERMINAL_PROMPT"] = "0"
                if (validGitExec != null) env["GIT_EXEC_PATH"] = validGitExec.absolutePath
                env["GIT_TEMPLATE_DIR"] = validGitTemplate.absolutePath
                env["TERM"] = "xterm-256color"
                env["LANG"] = "en_US.UTF-8"
                val extraGitPath = if (validGitExec != null) ":${validGitExec.absolutePath}" else ""
                env["PATH"] = "${File(prefixDir, "bin").absolutePath}:${File(engineDir, "bin").absolutePath}$extraGitPath:/system/bin"
                val ldPaths = mutableListOf(prefixLib.absolutePath, "/system/lib64")
                env["LD_LIBRARY_PATH"] = ldPaths.joinToString(":")
                if (certFile.exists()) {
                    env["SSL_CERT_FILE"] = certFile.absolutePath
                    env["CURL_CA_BUNDLE"] = certFile.absolutePath
                }
                env["GODEBUG"] = "netdns=cgo"
                env["AGY_APPLICATION_ID"] = context.packageName
                env["APPLICATION_ID"] = context.packageName
                env["ANTIGRAVITY_APP_DATA_DIR"] = File(homeDir, ".gemini/antigravity-cli").apply { mkdirs() }.absolutePath

                streamProcess(pb, conversationId, onOutputLine, context)
            } catch (e: Exception) {
                onOutputLine("Direct engine execution failed: ${e.message}", true)
                -1
            }
        }

        val usrBinAgy = File(prefixDir, "bin/agy")
        if (usrBinAgy.exists()) {
            return@withContext try {
                val shellBin = when {
                    File(prefixDir, "bin/bash").canExecute() -> File(prefixDir, "bin/bash").absolutePath
                    File(prefixDir, "bin/sh").canExecute() -> File(prefixDir, "bin/sh").absolutePath
                    else -> "/system/bin/sh"
                }
                val cmdList = mutableListOf(shellBin, usrBinAgy.absolutePath).apply { addAll(args) }
                val pb = ProcessBuilder(cmdList)
                pb.directory(targetCwd)
                val gitExecDir = File(prefixDir, "libexec/git-core")
                val validGitExec = if (gitExecDir.exists() && gitExecDir.isDirectory) gitExecDir else null
                if (validGitExec != null && !isGitPermissionsSet) {
                    validGitExec.listFiles()?.forEach { file ->
                        file.setReadable(true, false)
                        file.setExecutable(true, false)
                        try { Os.chmod(file.absolutePath, 493) } catch (e: Exception) {}
                    }
                    isGitPermissionsSet = true
                }
                val validGitTemplate = File(prefixDir, "share/git-core/templates").apply { mkdirs() }
                val env = pb.environment()
                env.remove("LD_PRELOAD")
                env["PREFIX"] = prefixDir.absolutePath
                env["HOME"] = homeDir.absolutePath
                env["TMPDIR"] = tmpDir.absolutePath
                env["PWD"] = targetCwd.absolutePath
                env["GIT_CONFIG_NOSYSTEM"] = "1"
                env["GIT_ATTR_NOSYSTEM"] = "1"
                env["GIT_TERMINAL_PROMPT"] = "0"
                if (validGitExec != null) env["GIT_EXEC_PATH"] = validGitExec.absolutePath
                env["GIT_TEMPLATE_DIR"] = validGitTemplate.absolutePath
                val extraGitPath = if (validGitExec != null) ":${validGitExec.absolutePath}" else ""
                env["PATH"] = "${File(prefixDir, "bin").absolutePath}:${File(engineDir, "bin").absolutePath}$extraGitPath:/system/bin"
                env["TERM"] = "xterm-256color"
                env["LANG"] = "en_US.UTF-8"
                env["LD_LIBRARY_PATH"] = "${prefixLib.absolutePath}:/system/lib64"
                if (certFile.exists()) {
                    env["SSL_CERT_FILE"] = certFile.absolutePath
                    env["CURL_CA_BUNDLE"] = certFile.absolutePath
                }
                env["GODEBUG"] = "netdns=cgo"
                env["AGY_APPLICATION_ID"] = context.packageName
                env["APPLICATION_ID"] = context.packageName
                env["ANTIGRAVITY_APP_DATA_DIR"] = File(homeDir, ".gemini/antigravity-cli").apply { mkdirs() }.absolutePath
                streamProcess(pb, conversationId, onOutputLine, context)
            } catch (e: Exception) {
                onOutputLine("Engine wrapper execution failed: ${e.message}", true)
                -1
            }
        }

        onOutputLine("Antigravity engine binaries not found. Please install via setup wizard.", true)
        -1
    }

    private const val DEFAULT_PROCESS_KEY = "defaultProcessKey"
    internal const val INTERNAL_QUERY_PREFIX = "models_query_"
    private const val MAX_THOUGHT_BUFFER_CHARS = 32_768
    private const val MAX_RESPONSE_BUFFER_CHARS = 524_288
    private val activeAgyProcesses = java.util.concurrent.ConcurrentHashMap<String, Process>()
    private val activeAcpSessions = java.util.concurrent.ConcurrentHashMap<String, AcpTurnSession>()

    private enum class AcpTurnPhase {
        INITIALIZING,
        PROMPTING,
        CLOSING
    }

    private class AcpTurnSession(
        val process: Process,
        val writer: BufferedWriter
    ) {
        val stateLock = Any()
        var phase: AcpTurnPhase = AcpTurnPhase.INITIALIZING
        val nextRpcId = java.util.concurrent.atomic.AtomicInteger(1)
        var latestPromptId: Int = -1
        var sessionId: String = ""
        val pendingPromptsBeforeReady = mutableListOf<String>()

        fun sendRpcLocked(id: Int, method: String, params: JSONObject) {
            val req = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("id", id)
                put("method", method)
                put("params", params)
            }
            writer.write(req.toString())
            writer.newLine()
            writer.flush()
        }

        fun sendRpcNotificationLocked(method: String, params: JSONObject) {
            val note = JSONObject().apply {
                put("jsonrpc", "2.0")
                put("method", method)
                put("params", params)
            }
            writer.write(note.toString())
            writer.newLine()
            writer.flush()
        }

        fun sendRpcResult(reqId: Any, resultObj: JSONObject) {
            synchronized(stateLock) {
                if (phase == AcpTurnPhase.CLOSING) return
                val resp = JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", reqId)
                    put("result", resultObj)
                }
                writer.write(resp.toString())
                writer.newLine()
                writer.flush()
            }
        }

        fun sendRpcError(reqId: Any, code: Int, message: String) {
            synchronized(stateLock) {
                if (phase == AcpTurnPhase.CLOSING) return
                val resp = JSONObject().apply {
                    put("jsonrpc", "2.0")
                    put("id", reqId)
                    put("error", JSONObject().apply {
                        put("code", code)
                        put("message", message)
                    })
                }
                writer.write(resp.toString())
                writer.newLine()
                writer.flush()
            }
        }
    }

    fun isAgyRunning(conversationId: String? = null): Boolean {
        return if (conversationId != null) {
            activeAgyProcesses.containsKey(conversationId)
        } else {
            activeAgyProcesses.keys.any { !it.startsWith(INTERNAL_QUERY_PREFIX) }
        }
    }

    fun stopUserAgyProcesses() {
        val keys = (activeAgyProcesses.keys.filter { !it.startsWith(INTERNAL_QUERY_PREFIX) } +
            activeAcpSessions.keys.filter { !it.startsWith(INTERNAL_QUERY_PREFIX) }).distinct()
        for (key in keys) {
            if (activeAcpSessions.containsKey(key)) {
                cancelAcpSession(key)
            } else {
                stopAgyProcess(key)
            }
        }
    }

    fun hasAcpSession(conversationId: String): Boolean {
        val session = activeAcpSessions[conversationId] ?: return false
        return synchronized(session.stateLock) { session.phase != AcpTurnPhase.CLOSING }
    }

    /**
     * Sends a follow-up prompt into an active `agy acp` session without stopping
     * the running turn, so the agent reads it after its current step and continues
     * analyzing both requests in the same session.
     */
    fun steerAcpTurn(conversationId: String, prompt: String): Boolean {
        if (prompt.isBlank()) return false
        val session = activeAcpSessions[conversationId] ?: return false
        synchronized(session.stateLock) {
            return when (session.phase) {
                AcpTurnPhase.INITIALIZING -> {
                    session.pendingPromptsBeforeReady.add(prompt)
                    true
                }
                AcpTurnPhase.PROMPTING -> {
                    if (session.sessionId.isBlank()) return false
                    try {
                        val promptId = session.nextRpcId.getAndIncrement()
                        session.latestPromptId = promptId
                        session.sendRpcLocked(
                            promptId,
                            "session/prompt",
                            JSONObject().apply {
                                put("sessionId", session.sessionId)
                                put("prompt", JSONArray().put(JSONObject().apply {
                                    put("type", "text")
                                    put("text", prompt)
                                }))
                            }
                        )
                        true
                    } catch (_: Exception) {
                        session.phase = AcpTurnPhase.CLOSING
                        false
                    }
                }
                AcpTurnPhase.CLOSING -> false
            }
        }
    }

    fun cancelAcpSession(conversationId: String): Boolean {
        val session = activeAcpSessions.remove(conversationId)
        var cancelled = false
        if (session != null) {
            synchronized(session.stateLock) {
                if (session.phase != AcpTurnPhase.CLOSING && session.sessionId.isNotBlank()) {
                    runCatching {
                        session.sendRpcNotificationLocked(
                            "session/cancel",
                            JSONObject().apply { put("sessionId", session.sessionId) }
                        )
                        cancelled = true
                    }
                }
                session.phase = AcpTurnPhase.CLOSING
                session.pendingPromptsBeforeReady.clear()
            }
        }
        val proc = activeAgyProcesses.remove(conversationId)
        if (proc != null) {
            if (cancelled) {
                Thread {
                    runCatching { proc.waitFor(180, java.util.concurrent.TimeUnit.MILLISECONDS) }
                    runCatching { proc.destroyForcibly() }
                }.apply {
                    isDaemon = true
                    start()
                }
            } else {
                runCatching { proc.destroyForcibly() }
            }
        }
        return cancelled
    }

    fun stopAgyProcess(conversationId: String? = null) {
        if (conversationId != null) {
            activeAcpSessions.remove(conversationId)?.let { session ->
                synchronized(session.stateLock) {
                    session.phase = AcpTurnPhase.CLOSING
                    session.pendingPromptsBeforeReady.clear()
                }
            }
            try {
                activeAgyProcesses.remove(conversationId)?.destroyForcibly()
            } catch (_: Exception) {}
        } else {
            val acpSnapshot = activeAcpSessions.keys.toList()
            for (key in acpSnapshot) {
                activeAcpSessions.remove(key)?.let { session ->
                    synchronized(session.stateLock) {
                        session.phase = AcpTurnPhase.CLOSING
                        session.pendingPromptsBeforeReady.clear()
                    }
                }
            }
            val snapshot = activeAgyProcesses.keys.toList()
            for (key in snapshot) {
                try {
                    activeAgyProcesses.remove(key)?.destroyForcibly()
                } catch (_: Exception) {}
            }
        }
    }

    fun writeToAgyStdin(input: String, conversationId: String? = null): Boolean {
        val p = if (conversationId != null) {
            activeAgyProcesses[conversationId]
        } else {
            activeAgyProcesses[DEFAULT_PROCESS_KEY]
                ?: activeAgyProcesses.entries.firstOrNull { !it.key.startsWith(INTERNAL_QUERY_PREFIX) }?.value
        } ?: return false
        return try {
            p.outputStream.write((input.trim() + "\n").toByteArray(Charsets.UTF_8))
            p.outputStream.flush()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun streamProcess(
        pb: ProcessBuilder,
        conversationId: String = DEFAULT_PROCESS_KEY,
        onOutputLine: (String, Boolean) -> Unit,
        appContext: Context? = null
    ): Int {
        val process = try {
            pb.start()
        } catch (e: Exception) {
            onOutputLine("Failed to launch process: ${e.message}", true)
            return -1
        }
        activeAgyProcesses[conversationId] = process

        try {
            val stdoutThread = Thread {
                try {
                    BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            line?.let { textLine ->
                                if (textLine.trimStart().startsWith("{")) {
                                    runCatching {
                                        val obj = JSONObject(textLine)
                                        TokenUsageTracker.parseUsageJson(obj)?.let { usage ->
                                            TokenUsageTracker.recordTurnUsage(appContext, conversationId, usage, "agy-cli")
                                        }
                                    }
                                }
                                onOutputLine(textLine, false)
                            }
                        }
                    }
                } catch (e: Exception) {}
            }

            val stderrThread = Thread {
                try {
                    BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { reader ->
                        var line: String?
                        while (reader.readLine().also { line = it } != null) {
                            line?.let { onOutputLine(it, true) }
                        }
                    }
                } catch (e: Exception) {}
            }

            stdoutThread.start()
            stderrThread.start()

            val exitCode = try {
                process.waitFor()
            } catch (e: Exception) {
                -1
            } finally {
                try { process.outputStream.close() } catch (e: Exception) {}
            }

            try { stdoutThread.join(1000) } catch (e: Exception) {}
            try { stderrThread.join(1000) } catch (e: Exception) {}
            return exitCode
        } finally {
            activeAgyProcesses.remove(conversationId, process)
        }
    }

    private fun resolveAcpModelCandidates(
        requestedModelId: String,
        thinkingEffort: String?,
        sessionResult: JSONObject?
    ): List<String> {
        val raw = requestedModelId.trim()
        if (raw.isEmpty()) return emptyList()

        val normalizedEffort = id.vern.antigravity.service.AgyModelsService.normalizeEffort(thinkingEffort)
        val effortLower = (normalizedEffort ?: thinkingEffort)?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: "high"
        val strippedTiered = raw
            .replace(Regex("[-_]tiered(?=[-_]|$)", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*\\([^)]*\\)", RegexOption.IGNORE_CASE), "")
            .trim()
            .lowercase()
            .replace(" ", "-")
        val baseWithoutEffort = strippedTiered.replace(
            Regex("[-_](?:thinking|x[-_]?high|extra[-_]?high|high|medium|low|max)$", RegexOption.IGNORE_CASE),
            ""
        )

        val availableIds = mutableListOf<String>()
        val availArr = sessionResult?.optJSONObject("models")?.optJSONArray("availableModels")
        if (availArr != null) {
            for (i in 0 until availArr.length()) {
                val id = availArr.optJSONObject(i)?.optString("modelId")?.trim().orEmpty()
                if (id.isNotEmpty()) availableIds.add(id)
            }
        }

        val candidates = linkedSetOf<String>()
        if (availableIds.isNotEmpty()) {
            // 1. Base + requested effort (prioritize user-selected reasoning effort)
            availableIds.firstOrNull { it.equals("$baseWithoutEffort-$effortLower", ignoreCase = true) }?.let { candidates.add(it) }
            // 2. Exact match in availableModels
            availableIds.firstOrNull { it.equals(raw, ignoreCase = true) }?.let { candidates.add(it) }
            availableIds.firstOrNull { it.equals(strippedTiered, ignoreCase = true) }?.let { candidates.add(it) }
            // 3. Base + common efforts
            for (eff in listOf("high", "medium", "low", "xhigh")) {
                availableIds.firstOrNull { it.equals("$baseWithoutEffort-$eff", ignoreCase = true) }?.let { candidates.add(it) }
            }
            // 4. Prefix / family match (e.g. gemini-4-hydrogen-sonar -> gemini-4-hydrogen-high)
            val familyPrefix = baseWithoutEffort.split("-").take(3).joinToString("-")
            if (familyPrefix.isNotEmpty()) {
                availableIds.firstOrNull { it.equals("$familyPrefix-$effortLower", ignoreCase = true) }?.let { candidates.add(it) }
                availableIds.firstOrNull { it.startsWith("$familyPrefix-", ignoreCase = true) }?.let { candidates.add(it) }
            }
        }

        // Also add direct candidates when session/resume doesn't return availableModels list
        if (strippedTiered != raw.lowercase()) {
            candidates.add("$baseWithoutEffort-$effortLower")
        }
        candidates.add(raw)
        candidates.add("$baseWithoutEffort-$effortLower")
        candidates.add("$baseWithoutEffort-high")
        candidates.add("$baseWithoutEffort-medium")
        candidates.add(baseWithoutEffort)

        return candidates.filter { it.isNotBlank() }
    }

    suspend fun executeAgyAcpTurn(
        context: Context,
        prompt: String,
        cliModelId: String? = null,
        thinkingEffort: String? = null,
        agentMode: String? = null,
        agentName: String? = null,
        skipPermissions: Boolean = true,
        sessionToResume: String? = null,
        workingDir: File? = null,
        conversationId: String = DEFAULT_PROCESS_KEY,
        promptDecorator: ((wasResumed: Boolean) -> String)? = null,
        initialPendingSteers: (() -> List<String>)? = null,
        onSteerFallback: ((List<String>) -> Unit)? = null,
        onPermissionRequest: ((PendingPermissionPrompt) -> String?)? = null,
        onQuestionRequest: ((PendingQuestionPrompt) -> Map<Int, String>?)? = null,
        onOutputLine: (String, Boolean) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        healEnvironment(context)

        val filesDir = context.filesDir
        val homeDir = File(filesDir, "home").apply { mkdirs() }
        val tmpDir = File(filesDir, "tmp").apply { mkdirs() }
        val targetCwd = if (workingDir != null && workingDir.exists() && workingDir.isDirectory) workingDir else homeDir

        val engineDir = File(filesDir, "engine")
        val prefixDir = File(filesDir, "usr")
        val prefixLib = File(prefixDir, "lib")
        val agyBin = listOf(
            File(engineDir, "bin/agy"),
            File(filesDir, "tmp/engine/bin/agy"),
            File(filesDir, "runtime/bin/agy")
        ).firstOrNull { it.exists() && it.isFile } ?: File(engineDir, "bin/agy")
        val ldBin = listOf(
            File(engineDir, "glibc/lib/ld-linux-aarch64.so.1"),
            File(filesDir, "runtime/lib/ld-linux-aarch64.so.1"),
            File(filesDir, "tmp/engine/glibc/lib/ld-linux-aarch64.so.1")
        ).firstOrNull { it.exists() && it.isFile } ?: File(engineDir, "glibc/lib/ld-linux-aarch64.so.1")
        val certFile = File(prefixDir, "etc/tls/cert.pem")
        val opensslConf = File(prefixDir, "etc/tls/openssl.cnf")
        val usrBinAgy = File(prefixDir, "bin/agy")

        val canRunDirect = ldBin.exists() && agyBin.exists()
        if (!canRunDirect && !usrBinAgy.exists()) {
            return@withContext ACP_UNAVAILABLE
        }

        try {
            BootstrapInstaller.ensurePermissions(context)
            OAuthManager.checkAndImportExistingToken(context)
            OAuthManager.syncCompanionStateFiles(context)

            val gitConfig = File(homeDir, ".gitconfig")
            val safeLine = "[safe]\n\tdirectory = *\n"
            if (!gitConfig.exists()) {
                gitConfig.writeText(safeLine)
            } else if (!gitConfig.readText().contains("directory = *")) {
                gitConfig.appendText("\n$safeLine")
            }

            val rootConfig = File(filesDir, ".gemini/config")
            val homeConfig = File(homeDir, ".gemini/config")
            if (rootConfig.exists() && (!homeConfig.exists() || homeConfig.list().isNullOrEmpty())) {
                homeConfig.mkdirs()
                rootConfig.copyRecursively(homeConfig, overwrite = false)
            } else if (homeConfig.exists() && (!rootConfig.exists() || rootConfig.list().isNullOrEmpty())) {
                rootConfig.mkdirs()
                homeConfig.copyRecursively(rootConfig, overwrite = false)
            }

            id.vern.antigravity.service.PermissionConfigService.syncSettingsJsonFiles(context)
        } catch (_: Exception) {}

        val libraryPaths = listOf(
            File(filesDir, "runtime/lib").absolutePath,
            File(engineDir, "glibc/lib").absolutePath,
            File(filesDir, "tmp/engine/glibc/lib").absolutePath,
            prefixLib.absolutePath
        ).filter { File(it).exists() }.distinct().joinToString(":")

        val cmdList = if (canRunDirect) {
            mutableListOf(
                ldBin.absolutePath,
                "--library-path",
                libraryPaths,
                agyBin.absolutePath,
                "acp"
            )
        } else {
            val shellBin = when {
                File(prefixDir, "bin/bash").canExecute() -> File(prefixDir, "bin/bash").absolutePath
                File(prefixDir, "bin/sh").canExecute() -> File(prefixDir, "bin/sh").absolutePath
                else -> "/system/bin/sh"
            }
            mutableListOf(
                shellBin,
                usrBinAgy.absolutePath,
                "acp"
            )
        }
        if (skipPermissions) {
            cmdList.add("--dangerously-skip-permissions")
        }
        if (!agentName.isNullOrBlank()) {
            cmdList.add("--agent")
            cmdList.add(agentName.trim())
        }
        if (workingDir != null && workingDir.exists() && workingDir.isDirectory) {
            cmdList.add("--add-dir")
            cmdList.add(workingDir.absolutePath)
        }

        val pb = ProcessBuilder(cmdList)
        pb.directory(targetCwd)

        val gitExecDir = File(prefixDir, "libexec/git-core")
        val validGitExec = if (gitExecDir.exists() && gitExecDir.isDirectory) gitExecDir else null
        if (validGitExec != null && !isGitPermissionsSet) {
            validGitExec.listFiles()?.forEach { file ->
                file.setReadable(true, false)
                file.setExecutable(true, false)
                try { Os.chmod(file.absolutePath, 493) } catch (_: Exception) {}
            }
            isGitPermissionsSet = true
        }
        val validGitTemplate = File(prefixDir, "share/git-core/templates").apply { mkdirs() }

        val env = pb.environment()
        env.remove("LD_PRELOAD")
        env["PREFIX"] = prefixDir.absolutePath
        env["HOME"] = homeDir.absolutePath
        env["TMPDIR"] = tmpDir.absolutePath
        env["PWD"] = targetCwd.absolutePath
        env["GIT_CONFIG_NOSYSTEM"] = "1"
        env["GIT_ATTR_NOSYSTEM"] = "1"
        env["GIT_TERMINAL_PROMPT"] = "0"
        if (validGitExec != null) env["GIT_EXEC_PATH"] = validGitExec.absolutePath
        env["GIT_TEMPLATE_DIR"] = validGitTemplate.absolutePath
        env["TERM"] = "xterm-256color"
        env["LANG"] = "en_US.UTF-8"
        val extraGitPath = if (validGitExec != null) ":${validGitExec.absolutePath}" else ""
        env["PATH"] = "${File(prefixDir, "bin").absolutePath}:${File(engineDir, "bin").absolutePath}$extraGitPath:/system/bin"
        env["LD_LIBRARY_PATH"] = "${prefixLib.absolutePath}:/system/lib64"
        if (certFile.exists()) {
            env["SSL_CERT_FILE"] = certFile.absolutePath
            env["CURL_CA_BUNDLE"] = certFile.absolutePath
            env["GIT_SSL_CAINFO"] = certFile.absolutePath
        }
        if (opensslConf.exists()) {
            env["OPENSSL_CONF"] = opensslConf.absolutePath
        }
        env["GODEBUG"] = "netdns=cgo"
        env["AGY_APPLICATION_ID"] = context.packageName
        env["APPLICATION_ID"] = context.packageName
        env["ANTIGRAVITY_APP_DATA_DIR"] = File(homeDir, ".gemini/antigravity-cli").apply { mkdirs() }.absolutePath

        val process = try {
            pb.start()
        } catch (_: Exception) {
            return@withContext ACP_UNAVAILABLE
        }
        activeAgyProcesses[conversationId] = process

        val stderrThread = Thread {
            try {
                BufferedReader(InputStreamReader(process.errorStream, Charsets.UTF_8)).use { errReader ->
                    var line: String?
                    while (errReader.readLine().also { line = it } != null) {
                        line?.let { onOutputLine(it, true) }
                    }
                }
            } catch (_: Exception) {}
        }
        stderrThread.start()

        var activeSessionId = ""
        val thoughtSb = StringBuilder()
        var thoughtStartMs = 0L
        val responseSb = StringBuilder()

        fun flushThoughtDone() {
            if (thoughtSb.isEmpty()) return
            val durSec = if (thoughtStartMs > 0L) {
                ((System.currentTimeMillis() - thoughtStartMs) / 1000L).toInt().coerceAtLeast(1)
            } else 1
            val stepObj = JSONObject().apply {
                put("step_type", "thought")
                put("state", "DONE")
                put("text", thoughtSb.toString())
                put("duration_seconds", durSec)
            }
            val evt = JSONObject().apply {
                put("event", "step_update")
                if (activeSessionId.isNotBlank()) put("conversation_id", activeSessionId)
                put("step_update", stepObj)
            }
            onOutputLine(evt.toString(), false)
            thoughtSb.clear()
            thoughtStartMs = 0L
        }

        fun extractToolOutput(upd: JSONObject): String? {
            val contentArr = upd.optJSONArray("content")
            if (contentArr != null) {
                val sb = StringBuilder()
                for (i in 0 until contentArr.length()) {
                    val item = contentArr.optJSONObject(i) ?: continue
                    val text = item.optString("text").ifBlank {
                        item.optJSONObject("content")?.optString("text") ?: ""
                    }
                    if (text.isNotBlank()) {
                        if (sb.isNotEmpty()) sb.append("\n")
                        sb.append(text)
                    }
                }
                if (sb.isNotEmpty()) return sb.toString()
            }
            val directOut = upd.opt("output")
            if (directOut is String && directOut.isNotBlank()) return directOut
            val rawOut = upd.opt("rawOutput")
            if (rawOut is JSONObject) {
                val extracted = rawOut.optString("output").ifBlank {
                    rawOut.optString("stdout").ifBlank {
                        rawOut.optString("content").ifBlank {
                            rawOut.optString("result")
                        }
                    }
                }
                if (extracted.isNotBlank()) return extracted
            } else if (rawOut is String && rawOut.isNotBlank() && rawOut != "null") {
                return rawOut
            }
            return null
        }

        val writer = BufferedWriter(OutputStreamWriter(process.outputStream, Charsets.UTF_8))
        val reader = BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8))
        val acpSession = AcpTurnSession(process, writer)
        initialPendingSteers?.invoke()?.takeIf { it.isNotEmpty() }?.let { buffered ->
            synchronized(acpSession.stateLock) {
                acpSession.pendingPromptsBeforeReady.addAll(buffered)
            }
        }
        activeAcpSessions[conversationId] = acpSession
        var promptCompletedCleanly = false
        val cancelRegistration = currentCoroutineContext()[Job]?.invokeOnCompletion { cause ->
            if (cause != null) stopAgyProcess(conversationId)
        }

        return@withContext try {
            fun sendRpc(id: Int, method: String, params: JSONObject) {
                synchronized(acpSession.stateLock) {
                    acpSession.sendRpcLocked(id, method, params)
                }
            }

            fun sendRpcResult(reqId: Any, resultObj: JSONObject) {
                acpSession.sendRpcResult(reqId, resultObj)
            }

            fun sendRpcError(reqId: Any, code: Int, message: String) {
                acpSession.sendRpcError(reqId, code, message)
            }

            fun handleServerRequest(reqId: Any, method: String, params: JSONObject) {
                when {
                    method == "session/request_permission" -> {
                        val toolCall = params.optJSONObject("toolCall")
                        val title = toolCall?.optString("title").orEmpty().ifBlank {
                            params.optString("title", "Permission Required")
                        }
                        val rawInput = toolCall?.opt("rawInput")?.toString().orEmpty()
                        val contentPreview = buildString {
                            val contentArr = toolCall?.optJSONArray("content")
                            if (contentArr != null) {
                                for (i in 0 until contentArr.length()) {
                                    val cObj = contentArr.optJSONObject(i) ?: continue
                                    val diffText = cObj.optString("newText").ifBlank {
                                        cObj.optJSONObject("content")?.optString("text").orEmpty()
                                    }
                                    if (diffText.isNotBlank()) {
                                        if (isNotEmpty()) append("\n---\n")
                                        append(diffText)
                                    }
                                }
                            }
                        }.ifBlank { null }

                        val optsList = mutableListOf<AcpPermissionOption>()
                        val optsArr = params.optJSONArray("options")
                        if (optsArr != null) {
                            for (i in 0 until optsArr.length()) {
                                val o = optsArr.optJSONObject(i) ?: continue
                                val optId = o.optString("optionId").trim()
                                val optName = o.optString("name", optId).trim()
                                val optKind = o.optString("kind").trim()
                                if (optId.isNotEmpty()) {
                                    optsList.add(AcpPermissionOption(optId, optName, optKind))
                                }
                            }
                        }
                        if (optsList.isEmpty()) {
                            optsList.add(AcpPermissionOption("allow_once", "Allow Once", "allow_once"))
                            optsList.add(AcpPermissionOption("reject_once", "Deny", "reject_once"))
                        }

                        val chosenOptionId = if (onPermissionRequest != null) {
                            onPermissionRequest(
                                PendingPermissionPrompt(
                                    id = reqId.toString(),
                                    title = title,
                                    detail = rawInput,
                                    diffPreview = contentPreview,
                                    options = optsList
                                )
                            )
                        } else {
                            optsList.firstOrNull()?.optionId
                        }

                        val outcome = JSONObject()
                        if (!chosenOptionId.isNullOrBlank()) {
                            outcome.put("outcome", "selected")
                            outcome.put("optionId", chosenOptionId)
                        } else {
                            outcome.put("outcome", "cancelled")
                        }
                        sendRpcResult(reqId, JSONObject().put("outcome", outcome))
                    }
                    method.contains("question", ignoreCase = true) || method == "elicitation/create" -> {
                        val qItems = mutableListOf<InteractiveQuestionItem>()
                        val qArr = params.optJSONArray("questions")
                        if (qArr != null) {
                            for (i in 0 until qArr.length()) {
                                val qObj = qArr.optJSONObject(i) ?: continue
                                val qText = qObj.optString("question").ifBlank { qObj.optString("prompt", "Question") }
                                val isMulti = qObj.optBoolean("is_multi_select", qObj.optBoolean("isMultiSelect", false))
                                val qOpts = mutableListOf<QuestionOptionItem>()
                                val oArr = qObj.optJSONArray("options")
                                if (oArr != null) {
                                    for (j in 0 until oArr.length()) {
                                        val oItem = oArr.opt(j)
                                        when (oItem) {
                                            is String -> qOpts.add(QuestionOptionItem(oItem))
                                            is JSONObject -> qOpts.add(
                                                QuestionOptionItem(
                                                    label = oItem.optString("label").ifBlank { oItem.optString("value") },
                                                    description = oItem.optString("description")
                                                )
                                            )
                                        }
                                    }
                                }
                                qItems.add(InteractiveQuestionItem(qText, isMulti, qOpts))
                            }
                        }
                        if (qItems.isEmpty()) {
                            val msgText = params.optString("message").ifBlank { params.optString("prompt", "Please respond:") }
                            qItems.add(InteractiveQuestionItem(msgText))
                        }

                        val answers = onQuestionRequest?.invoke(
                            PendingQuestionPrompt(
                                id = reqId.toString(),
                                title = params.optString("title", "Agent Question"),
                                questions = qItems
                            )
                        )
                        val resultObj = JSONObject()
                        if (answers != null) {
                            val ansArr = JSONArray()
                            qItems.forEachIndexed { idx, q ->
                                ansArr.put(JSONObject().apply {
                                    put("question", q.question)
                                    put("answer", answers[idx].orEmpty())
                                })
                            }
                            resultObj.put("action", "accept")
                            resultObj.put("answers", ansArr)
                            resultObj.put("content", JSONObject().apply {
                                put("answer", answers[0].orEmpty())
                            })
                        } else {
                            resultObj.put("action", "decline")
                        }
                        sendRpcResult(reqId, resultObj)
                    }
                    else -> {
                        sendRpcError(reqId, -32601, "Unsupported client method: $method")
                    }
                }
            }

            fun readUntilResponse(expectedId: Int, followLatestPrompt: Boolean = false): JSONObject? {
                var line: String?
                while (reader.readLine().also { line = it } != null) {
                    val trimmed = line?.trim().orEmpty()
                    if (!trimmed.startsWith("{")) continue
                    val msg = try { JSONObject(trimmed) } catch (_: Exception) { continue }
                    val method = msg.optString("method")
                    if (method == "session/update") {
                        val upd = msg.optJSONObject("params")?.optJSONObject("update") ?: continue
                        TokenUsageTracker.parseUsageJson(upd)?.let { usage ->
                            TokenUsageTracker.recordTurnUsage(context, conversationId, usage, "agy-acp")
                        }
                        when (upd.optString("sessionUpdate")) {
                            "agent_thought_chunk" -> {
                                val chunk = upd.optJSONObject("content")?.optString("text", "") ?: ""
                                if (chunk.isNotEmpty()) {
                                    if (thoughtStartMs == 0L) thoughtStartMs = System.currentTimeMillis()
                                    thoughtSb.append(chunk)
                                    if (thoughtSb.length > MAX_THOUGHT_BUFFER_CHARS) {
                                        thoughtSb.delete(0, thoughtSb.length - MAX_THOUGHT_BUFFER_CHARS)
                                    }
                                    val durSec = ((System.currentTimeMillis() - thoughtStartMs) / 1000L).toInt().coerceAtLeast(1)
                                    val stepObj = JSONObject().apply {
                                        put("step_type", "thought")
                                        put("state", "ACTIVE")
                                        put("text", thoughtSb.toString())
                                        put("text_delta", chunk)
                                        put("duration_seconds", durSec)
                                    }
                                    val evt = JSONObject().apply {
                                        put("event", "step_update")
                                        if (activeSessionId.isNotBlank()) put("conversation_id", activeSessionId)
                                        put("step_update", stepObj)
                                    }
                                    onOutputLine(evt.toString(), false)
                                }
                            }
                            "tool_call", "tool_call_update" -> {
                                flushThoughtDone()
                                val sessionUpdateKind = upd.optString("sessionUpdate")
                                val rawToolName = upd.optString("name").ifBlank { upd.optString("title") }
                                val toolName = if (rawToolName.isNotBlank()) {
                                    rawToolName
                                } else if (sessionUpdateKind == "tool_call") {
                                    "tool"
                                } else {
                                    ""
                                }
                                val toolCallId = upd.optString("toolCallId").trim()
                                val status = upd.optString("status").lowercase()
                                val state = if (status == "completed" || status == "failed" || status == "cancelled" || status == "done") {
                                    "DONE"
                                } else {
                                    "ACTIVE"
                                }
                                val argsObj = upd.optJSONObject("args") ?: upd.optJSONObject("rawInput")
                                val toolInfo = JSONObject().apply {
                                    if (argsObj != null) put("args", argsObj)
                                }
                                val stepObj = JSONObject().apply {
                                    put("step_type", "tool")
                                    put("state", state)
                                    put("tool_name", toolName)
                                    if (toolCallId.isNotBlank()) put("tool_call_id", toolCallId)
                                    put("tool_info", toolInfo)
                                    extractToolOutput(upd)?.let { put("output", it) }
                                }
                                val evt = JSONObject().apply {
                                    put("event", "step_update")
                                    if (activeSessionId.isNotBlank()) put("conversation_id", activeSessionId)
                                    put("step_update", stepObj)
                                }
                                onOutputLine(evt.toString(), false)
                            }
                            "agent_message_chunk" -> {
                                flushThoughtDone()
                                val chunk = upd.optJSONObject("content")?.optString("text", "") ?: ""
                                if (chunk.isNotEmpty()) {
                                    responseSb.append(chunk)
                                    if (responseSb.length > MAX_RESPONSE_BUFFER_CHARS) {
                                        responseSb.delete(0, responseSb.length - MAX_RESPONSE_BUFFER_CHARS)
                                    }
                                    val stepObj = JSONObject().apply {
                                        put("step_type", "agent_response")
                                        put("state", "ACTIVE")
                                        put("text_delta", chunk)
                                    }
                                    val evt = JSONObject().apply {
                                        put("event", "step_update")
                                        if (activeSessionId.isNotBlank()) put("conversation_id", activeSessionId)
                                        put("step_update", stepObj)
                                    }
                                    onOutputLine(evt.toString(), false)
                                }
                            }
                        }
                    } else if (msg.has("id") && method.isNotBlank()) {
                        val reqId = msg.opt("id")
                        if (reqId != null) {
                            handleServerRequest(reqId, method, msg.optJSONObject("params") ?: JSONObject())
                        }
                    } else if (msg.has("id")) {
                        val respId = msg.optInt("id", -1)
                        if (followLatestPrompt) {
                            var isFinalPromptResponse = false
                            synchronized(acpSession.stateLock) {
                                if (respId == acpSession.latestPromptId) {
                                    acpSession.phase = AcpTurnPhase.CLOSING
                                    isFinalPromptResponse = true
                                }
                            }
                            if (isFinalPromptResponse) return msg
                        } else if (respId == expectedId) {
                            return msg
                        }
                    }
                }
                return null
            }

            // 1. Initialize ACP session
            val initId = acpSession.nextRpcId.getAndIncrement()
            sendRpc(initId, "initialize", JSONObject().apply {
                put("protocolVersion", 1)
                put("clientCapabilities", JSONObject())
            })
            val initResp = readUntilResponse(initId)
            if (initResp == null || initResp.has("error")) {
                return@withContext ACP_UNAVAILABLE
            }

            // 2. Resume or load or create session
            var sessionResp: JSONObject? = null
            var wasResumedSession = false
            val supportsLoadSession = initResp.optJSONObject("result")
                ?.optJSONObject("agentCapabilities")
                ?.optBoolean("loadSession", false) == true
            if (!sessionToResume.isNullOrBlank()) {
                val resumeId = acpSession.nextRpcId.getAndIncrement()
                sendRpc(resumeId, "session/resume", JSONObject().apply {
                    put("sessionId", sessionToResume)
                    put("cwd", targetCwd.absolutePath)
                    put("mcpServers", JSONArray())
                })
                val resumed = readUntilResponse(resumeId)
                if (resumed != null && !resumed.has("error")) {
                    sessionResp = resumed
                    wasResumedSession = true
                    activeSessionId = resumed.optJSONObject("result")?.optString("sessionId")
                        ?.ifBlank { sessionToResume } ?: sessionToResume
                } else if (supportsLoadSession) {
                    val loadId = acpSession.nextRpcId.getAndIncrement()
                    sendRpc(loadId, "session/load", JSONObject().apply {
                        put("sessionId", sessionToResume)
                        put("cwd", targetCwd.absolutePath)
                        put("mcpServers", JSONArray())
                    })
                    val loaded = readUntilResponse(loadId)
                    if (loaded != null && !loaded.has("error")) {
                        sessionResp = loaded
                        wasResumedSession = true
                        activeSessionId = loaded.optJSONObject("result")?.optString("sessionId")
                            ?.ifBlank { sessionToResume } ?: sessionToResume
                    }
                }
            }
            if (sessionResp == null) {
                val newId = acpSession.nextRpcId.getAndIncrement()
                sendRpc(newId, "session/new", JSONObject().apply {
                    put("cwd", targetCwd.absolutePath)
                    put("mcpServers", JSONArray())
                })
                sessionResp = readUntilResponse(newId)
                if (sessionResp == null || sessionResp.has("error")) {
                    return@withContext ACP_UNAVAILABLE
                }
                activeSessionId = sessionResp.optJSONObject("result")?.optString("sessionId").orEmpty()
            }
            if (activeSessionId.isBlank()) {
                return@withContext ACP_UNAVAILABLE
            }

            onOutputLine(JSONObject().apply {
                put("event", "init")
                put("conversation_id", activeSessionId)
            }.toString(), false)

            // 3. Select model & mode if specified, resolving against ACP session capabilities
            val sessionResult = sessionResp.optJSONObject("result")
            if (!agentMode.isNullOrBlank()) {
                val modesArr = sessionResult?.optJSONObject("modes")?.optJSONArray("availableModes")
                if (modesArr != null) {
                    var matchedModeId: String? = null
                    for (i in 0 until modesArr.length()) {
                        val mObj = modesArr.optJSONObject(i) ?: continue
                        val mId = mObj.optString("id").ifBlank { mObj.optString("modeId") }.trim()
                        if (mId.equals(agentMode, ignoreCase = true)) {
                            matchedModeId = mId
                            break
                        }
                    }
                    if (matchedModeId != null) {
                        val setModeId = acpSession.nextRpcId.getAndIncrement()
                        sendRpc(setModeId, "session/set_mode", JSONObject().apply {
                            put("sessionId", activeSessionId)
                            put("modeId", matchedModeId)
                        })
                        readUntilResponse(setModeId)
                    }
                }
            }
            if (!cliModelId.isNullOrBlank()) {
                val candidates = resolveAcpModelCandidates(cliModelId, thinkingEffort, sessionResult)
                for (candidate in candidates) {
                    val setModelId = acpSession.nextRpcId.getAndIncrement()
                    sendRpc(setModelId, "session/set_model", JSONObject().apply {
                        put("sessionId", activeSessionId)
                        put("modelId", candidate)
                    })
                    val setModelResp = readUntilResponse(setModelId)
                    if (setModelResp != null && !setModelResp.has("error")) {
                        break
                    }
                }
            }

            // 4. Run prompt turn and flush any follow-ups that arrived while initializing
            val effectiveInitialPrompt = promptDecorator?.invoke(wasResumedSession) ?: prompt
            val initialPromptId: Int
            synchronized(acpSession.stateLock) {
                acpSession.sessionId = activeSessionId
                initialPromptId = acpSession.nextRpcId.getAndIncrement()
                acpSession.latestPromptId = initialPromptId
                acpSession.sendRpcLocked(
                    initialPromptId,
                    "session/prompt",
                    JSONObject().apply {
                        put("sessionId", activeSessionId)
                        put("prompt", JSONArray().put(JSONObject().apply {
                            put("type", "text")
                            put("text", effectiveInitialPrompt)
                        }))
                    }
                )
                for (extraPrompt in acpSession.pendingPromptsBeforeReady) {
                    val extraId = acpSession.nextRpcId.getAndIncrement()
                    acpSession.latestPromptId = extraId
                    acpSession.sendRpcLocked(
                        extraId,
                        "session/prompt",
                        JSONObject().apply {
                            put("sessionId", activeSessionId)
                            put("prompt", JSONArray().put(JSONObject().apply {
                                put("type", "text")
                                put("text", extraPrompt)
                            }))
                        }
                    )
                }
                acpSession.pendingPromptsBeforeReady.clear()
                acpSession.phase = AcpTurnPhase.PROMPTING
            }
            val promptResp = readUntilResponse(initialPromptId, followLatestPrompt = true)
            flushThoughtDone()

            if (promptResp == null) {
                return@withContext -1
            }
            if (promptResp.has("error")) {
                val errObj = promptResp.optJSONObject("error")
                val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() } ?: "ACP prompt error"
                if (errObj != null) {
                    onOutputLine(
                        JSONObject().apply {
                            put("event", "acp_error")
                            if (activeSessionId.isNotBlank()) put("conversation_id", activeSessionId)
                            put("message", errMsg)
                            put("error", errObj)
                        }.toString(),
                        true
                    )
                } else {
                    onOutputLine(errMsg, true)
                }
                return@withContext 1
            }

            promptCompletedCleanly = true
            TokenUsageTracker.parseUsageJson(promptResp.optJSONObject("result"))?.let { usage ->
                TokenUsageTracker.recordTurnUsage(context, conversationId, usage, "agy-acp")
            }
            onOutputLine(JSONObject().apply {
                put("event", "result")
                put("conversation_id", activeSessionId)
                put("result", JSONObject().apply {
                    put("status", "SUCCESS")
                    put("response", responseSb.toString())
                })
            }.toString(), false)
            0
        } catch (_: Exception) {
            if (activeSessionId.isBlank()) ACP_UNAVAILABLE else -1
        } finally {
            cancelRegistration?.dispose()
            synchronized(acpSession.stateLock) {
                acpSession.phase = AcpTurnPhase.CLOSING
                if (acpSession.pendingPromptsBeforeReady.isNotEmpty()) {
                    val remaining = acpSession.pendingPromptsBeforeReady.toList()
                    acpSession.pendingPromptsBeforeReady.clear()
                    onSteerFallback?.invoke(remaining)
                }
            }
            activeAcpSessions.remove(conversationId, acpSession)
            try { process.outputStream.close() } catch (_: Exception) {}
            if (promptCompletedCleanly) {
                try { process.waitFor(1500, TimeUnit.MILLISECONDS) } catch (_: Exception) {}
            }
            if (process.isAlive) {
                try { process.destroy() } catch (_: Exception) {}
            }
            try { stderrThread.join(500) } catch (_: Exception) {}
            activeAgyProcesses.remove(conversationId, process)
        }
    }

    fun healEnvironment(context: Context, force: Boolean = false) {
        if (isEnvironmentHealed && !force) return
        try {
            val filesDir = context.filesDir
            val prefix = File(filesDir, "usr")
            val binDir = File(prefix, "bin").apply { mkdirs() }
            val binLib = File(binDir, "lib").apply { mkdirs() }
            val pkgLib = File(prefix, "pkg/lib").apply { mkdirs() }
            val etcPkg = File(prefix, "etc/pkg").apply { mkdirs() }
            val etcTls = File(prefix, "etc/tls").apply { mkdirs() }

            val d = '$'

            val aptWrapper = "#!/system/bin/sh\nexec \"${d}(dirname \"${d}0\")/pkg\" \"${d}@\"\n"

            listOf("apt", "apt-get", "apt-cache", "apt-config", "apt-key", "apt-mark").forEach { name ->
                val target = File(binDir, name)
                var rewrite = false
                if (!target.exists() || target.length() > 2000L) {
                    rewrite = true
                } else {
                    try {
                        val head = target.readText()
                        if (!head.contains("pkg") || head.contains("com.termux") || head.contains("com.agy")) {
                            rewrite = true
                        }
                    } catch (e: Exception) {
                        rewrite = true
                    }
                }
                if (rewrite) {
                    try {
                        target.delete()
                        target.writeText(aptWrapper)
                        target.setReadable(true, false)
                        target.setExecutable(true, false)
                        try { Os.chmod(target.absolutePath, 493) } catch (e: Exception) {}
                    } catch (e: Exception) {}
                }
            }

            val binPkg = File(binDir, "pkg")
            var pkgRewrite = false
            if (!binPkg.exists() || binPkg.length() == 0L) {
                pkgRewrite = true
            } else {
                try {
                    val txt = binPkg.readText()
                    if (txt.contains("/data/data/com.agy") || txt.contains("/data/data/com.termux")) {
                        pkgRewrite = true
                    }
                } catch (e: Exception) {
                    pkgRewrite = true
                }
            }

            if (pkgRewrite) {
                copyAssetFile(context, "pkg/pkg", binPkg)
                try {
                    val txt = binPkg.readText()
                    if (txt.contains("/data/data/com.agy") || txt.contains("/data/data/com.termux")) {
                        val fixed = "#!/system/bin/sh\n" +
                                "if [ -z \"${d}{BASH_VERSION:-}\" ]; then\n" +
                                "    if [ -x \"${d}(dirname \"${d}0\")/bash\" ]; then\n" +
                                "        exec \"${d}(dirname \"${d}0\")/bash\" \"${d}0\" \"${d}@\"\n" +
                                "    elif command -v bash >/dev/null 2>&1; then\n" +
                                "        exec bash \"${d}0\" \"${d}@\"\n" +
                                "    fi\n" +
                                "fi\n" + txt.substringAfter("\n")
                        binPkg.writeText(fixed)
                    }
                } catch (e: Exception) {}
            }
            binPkg.setReadable(true, false)
            binPkg.setExecutable(true, false)
            try { Os.chmod(binPkg.absolutePath, 493) } catch (e: Exception) {}

            val pkgLibNames = listOf(
                "db.sh", "deb.sh", "fetch.sh", "index.awk", "index.sh",
                "resolver.sh", "util.sh", "vercmp.awk", "version.sh"
            )
            for (fName in pkgLibNames) {
                val fBin = File(binLib, fName)
                val fPkg = File(pkgLib, fName)
                if (!fBin.exists() || fBin.length() == 0L) {
                    if (fPkg.exists() && fPkg.length() > 0L) {
                        try { fPkg.copyTo(fBin, overwrite = true) } catch (e: Exception) {}
                    } else {
                        copyAssetFile(context, "pkg/lib/$fName", fBin)
                    }
                }
                if (!fPkg.exists() || fPkg.length() == 0L) {
                    if (fBin.exists() && fBin.length() > 0L) {
                        try { fBin.copyTo(fPkg, overwrite = true) } catch (e: Exception) {}
                    } else {
                        copyAssetFile(context, "pkg/lib/$fName", fPkg)
                    }
                }
                fBin.setReadable(true, false)
                fBin.setExecutable(true, false)
                fPkg.setReadable(true, false)
                fPkg.setExecutable(true, false)
                try { Os.chmod(fBin.absolutePath, 493) } catch (e: Exception) {}
                try { Os.chmod(fPkg.absolutePath, 493) } catch (e: Exception) {}
            }

            val repoConf = File(etcPkg, "repo.conf")
            if (!repoConf.exists() || repoConf.length() == 0L) {
                repoConf.writeText(
                    """
                    # repo.conf -- package repositories.
                    PKG_REPOS=(
                        "https://packages-cf.termux.dev/apt/termux-main"
                        "https://mirrors.bfsu.edu.cn/termux/apt/termux-main"
                        "https://mirrors.tuna.tsinghua.edu.cn/termux/apt/termux-main"
                        "https://packages.termux.dev/apt/termux-main"
                    )
                    PKG_CHANNEL=stable
                    PKG_COMPONENT=main
                    PKG_ARCH=aarch64
                    """.trimIndent() + "\n"
                )
            }

            val certPem = File(etcTls, "cert.pem")
            if (!certPem.exists() || certPem.length() == 0L) {
                copyAssetFile(context, "overlay/etc/tls/cert.pem", certPem)
            }
            if (!certPem.exists() || certPem.length() == 0L) {
                try {
                    val sysCacerts = File("/system/etc/security/cacerts")
                    if (sysCacerts.isDirectory) {
                        certPem.parentFile?.mkdirs()
                        certPem.outputStream().use { out ->
                            sysCacerts.listFiles()?.filter { it.extension == "0" }?.forEach { cFile ->
                                try {
                                    cFile.inputStream().use { it.copyTo(out) }
                                    out.write("\n".toByteArray())
                                } catch (e: Exception) {}
                            }
                        }
                    }
                } catch (e: Exception) {}
            }
            try { certPem.setReadable(true, false) } catch (e: Exception) {}

            id.vern.antigravity.browser.AndroidBridgeInstaller.install(context, binDir, filesDir)

            binDir.listFiles()?.forEach { binFile ->
                if (!binFile.canExecute()) {
                    binFile.setReadable(true, false)
                    binFile.setExecutable(true, false)
                    try { Os.chmod(binFile.absolutePath, 493) } catch (e: Exception) {}
                }
            }

            val resolvFile = File(filesDir, "resolv.conf")
            if (!resolvFile.exists() || resolvFile.length() == 0L) {
                resolvFile.writeText("nameserver 8.8.8.8\nnameserver 1.1.1.1\nnameserver 8.8.4.4\n", Charsets.UTF_8)
                resolvFile.setReadable(true, false)
            }
            val hostsFile = File(filesDir, "hosts")
            if (!hostsFile.exists() || hostsFile.length() == 0L) {
                hostsFile.writeText("127.0.0.1 localhost\n::1 localhost ip6-localhost ip6-loopback\n", Charsets.UTF_8)
                hostsFile.setReadable(true, false)
            }
            isEnvironmentHealed = true
        } catch (e: Exception) {}
    }

    private suspend fun runIsolatedAgyArgs(
        context: Context,
        agyArgs: List<String>,
        timeoutMs: Long = 15_000L
    ): String? = withContext(Dispatchers.IO) {
        healEnvironment(context)

        val filesDir = context.filesDir
        val homeDir = File(filesDir, "home").apply { mkdirs() }
        val tmpDir = File(filesDir, "tmp").apply { mkdirs() }
        val engineDir = File(filesDir, "engine")
        val prefixDir = File(filesDir, "usr")
        val prefixLib = File(prefixDir, "lib")
        val agyBin = listOf(
            File(engineDir, "bin/agy"),
            File(filesDir, "tmp/engine/bin/agy"),
            File(filesDir, "runtime/bin/agy")
        ).firstOrNull { it.exists() && it.isFile } ?: File(engineDir, "bin/agy")
        val ldBin = listOf(
            File(engineDir, "glibc/lib/ld-linux-aarch64.so.1"),
            File(filesDir, "runtime/lib/ld-linux-aarch64.so.1"),
            File(filesDir, "tmp/engine/glibc/lib/ld-linux-aarch64.so.1")
        ).firstOrNull { it.exists() && it.isFile } ?: File(engineDir, "glibc/lib/ld-linux-aarch64.so.1")
        val certFile = File(prefixDir, "etc/tls/cert.pem")
        val opensslConf = File(prefixDir, "etc/tls/openssl.cnf")
        val usrBinAgy = File(prefixDir, "bin/agy")

        val canRunDirect = ldBin.exists() && agyBin.exists()
        if (!canRunDirect && !usrBinAgy.exists()) return@withContext null

        val libraryPaths = listOf(
            File(filesDir, "runtime/lib").absolutePath,
            File(engineDir, "glibc/lib").absolutePath,
            File(filesDir, "tmp/engine/glibc/lib").absolutePath,
            prefixLib.absolutePath
        ).filter { File(it).exists() }.distinct().joinToString(":")

        val cmdList = if (canRunDirect) {
            mutableListOf(
                ldBin.absolutePath,
                "--library-path",
                libraryPaths,
                agyBin.absolutePath
            ).apply { addAll(agyArgs) }
        } else {
            val shellBin = when {
                File(prefixDir, "bin/bash").canExecute() -> File(prefixDir, "bin/bash").absolutePath
                File(prefixDir, "bin/sh").canExecute() -> File(prefixDir, "bin/sh").absolutePath
                else -> "/system/bin/sh"
            }
            mutableListOf(
                shellBin,
                usrBinAgy.absolutePath
            ).apply { addAll(agyArgs) }
        }

        val pb = ProcessBuilder(cmdList)
        pb.directory(homeDir)

        val env = pb.environment()
        env.remove("LD_PRELOAD")
        env["PREFIX"] = prefixDir.absolutePath
        env["HOME"] = homeDir.absolutePath
        env["TMPDIR"] = tmpDir.absolutePath
        env["PWD"] = homeDir.absolutePath
        env["TERM"] = "dumb"
        env["LANG"] = "en_US.UTF-8"
        env["PATH"] = "${File(prefixDir, "bin").absolutePath}:${File(engineDir, "bin").absolutePath}:/system/bin"
        env["LD_LIBRARY_PATH"] = "${prefixLib.absolutePath}:/system/lib64"
        if (certFile.exists()) {
            env["SSL_CERT_FILE"] = certFile.absolutePath
            env["CURL_CA_BUNDLE"] = certFile.absolutePath
            env["GIT_SSL_CAINFO"] = certFile.absolutePath
        }
        if (opensslConf.exists()) {
            env["OPENSSL_CONF"] = opensslConf.absolutePath
        }
        env["GODEBUG"] = "netdns=cgo"
        env["AGY_APPLICATION_ID"] = context.packageName
        env["APPLICATION_ID"] = context.packageName
        env["ANTIGRAVITY_APP_DATA_DIR"] = File(homeDir, ".gemini/antigravity-cli").apply { mkdirs() }.absolutePath

        val process = try {
            pb.start()
        } catch (_: Exception) {
            return@withContext null
        }

        val outputSb = StringBuilder()
        val stdoutThread = Thread {
            try {
                BufferedReader(InputStreamReader(process.inputStream, Charsets.UTF_8)).use { reader ->
                    var line: String?
                    while (reader.readLine().also { line = it } != null) {
                        if (outputSb.isNotEmpty()) outputSb.append("\n")
                        outputSb.append(line)
                    }
                }
            } catch (_: Exception) {}
        }
        val stderrThread = Thread {
            try {
                process.errorStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            } catch (_: Exception) {}
        }

        stdoutThread.start()
        stderrThread.start()
        try {
            process.outputStream.close()
        } catch (_: Exception) {}

        val finished = try {
            process.waitFor(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            false
        }

        if (!finished) {
            try { process.destroyForcibly() } catch (_: Exception) {}
            return@withContext null
        }

        try { stdoutThread.join(1000) } catch (_: Exception) {}
        try { stderrThread.join(500) } catch (_: Exception) {}

        val result = outputSb.toString().trim()
        if (process.exitValue() == 0 && result.isNotBlank()) result else null
    }

    suspend fun runAgySlashCommandJson(
        context: Context,
        command: String,
        timeoutMs: Long = 15_000L
    ): String? {
        val timeoutSec = ((timeoutMs / 1000L).coerceAtLeast(5L)).toString() + "s"
        return runIsolatedAgyArgs(
            context = context,
            agyArgs = listOf("--output-format", "json", "--print-timeout", timeoutSec, "-p", command),
            timeoutMs = timeoutMs
        )
    }

    suspend fun runAgyQuickPrint(
        context: Context,
        prompt: String,
        cliModelId: String? = null,
        timeoutMs: Long = 15_000L
    ): String? {
        val timeoutSec = ((timeoutMs / 1000L).coerceAtLeast(5L)).toString() + "s"
        val args = mutableListOf(
            "--print",
            "--output-format", "text",
            "--disable-slash-commands",
            "--print-timeout", timeoutSec,
            "--effort", "low"
        )
        if (!cliModelId.isNullOrBlank() && !cliModelId.contains("-tiered", ignoreCase = true)) {
            args.add("--model")
            args.add(cliModelId)
        }
        args.add(prompt)
        return runIsolatedAgyArgs(
            context = context,
            agyArgs = args,
            timeoutMs = timeoutMs
        )
    }

    private fun copyAssetFile(context: Context, assetPath: String, dest: File) {
        try {
            dest.parentFile?.mkdirs()
            context.assets.open(assetPath).use { input ->
                FileOutputStream(dest).use { output ->
                    input.copyTo(output)
                }
            }
        } catch (e: Exception) {}
    }
}

