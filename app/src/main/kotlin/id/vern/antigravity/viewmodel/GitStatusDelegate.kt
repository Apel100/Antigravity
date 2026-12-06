package id.vern.antigravity.viewmodel

import android.content.Context
import id.vern.antigravity.data.ChangedFileItem
import id.vern.antigravity.executor.CustomApiExecutor
import id.vern.antigravity.executor.EngineExecutor
import id.vern.antigravity.util.NetworkDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

data class ParsedDiffLine(
    val lineIndex: Int,
    val text: String,
    val newLineNumber: Int?,
    val isAdded: Boolean,
    val isRemoved: Boolean,
    val isHunkHeader: Boolean
)

class GitStatusDelegate {
    private val mutableChangedFiles = MutableStateFlow<List<ChangedFileItem>>(emptyList())
    val changedFiles: StateFlow<List<ChangedFileItem>> = mutableChangedFiles.asStateFlow()

    private val mutableDiffCache = MutableStateFlow<Map<String, String>>(emptyMap())
    val diffCache: StateFlow<Map<String, String>> = mutableDiffCache.asStateFlow()

    private val mutableLoadingDiffs = MutableStateFlow<Set<String>>(emptySet())
    val loadingDiffs: StateFlow<Set<String>> = mutableLoadingDiffs.asStateFlow()

    private val mutableCurrentBranch = MutableStateFlow("")
    val currentBranch: StateFlow<String> = mutableCurrentBranch.asStateFlow()

    private val mutableBranches = MutableStateFlow<List<String>>(emptyList())
    val branches: StateFlow<List<String>> = mutableBranches.asStateFlow()

    private val mutableWorktrees = MutableStateFlow<List<String>>(emptyList())
    val worktrees: StateFlow<List<String>> = mutableWorktrees.asStateFlow()

    companion object {
        private val HUNK_REGEX = Regex("""^@@ -\d+(?:,\d+)? \+(\d+)(?:,\d+)? @@""")

        fun parsePorcelainStatusLine(rawLine: String): ChangedFileItem? {
            val cleanEnd = rawLine.trimEnd('\r', '\n')
            if (cleanEnd.length < 4 || cleanEnd[2] != ' ') return null
            val indexChar = cleanEnd[0]
            val workTreeChar = cleanEnd[1]
            if (indexChar == ' ' && workTreeChar == ' ') return null
            val validCodes = setOf(' ', 'M', 'A', 'D', 'R', 'C', 'U', '?', '!')
            if (indexChar !in validCodes || workTreeChar !in validCodes) return null

            var pathPart = cleanEnd.substring(3).trim()
            if (pathPart.contains(" -> ")) {
                pathPart = pathPart.substringAfter(" -> ").trim()
            }
            pathPart = NetworkDownloader.cleanPath(pathPart)
            if (pathPart.isBlank()) return null

            val slashIdx = pathPart.lastIndexOf('/')
            val name = if (slashIdx >= 0) pathPart.substring(slashIdx + 1) else pathPart
            val rel = if (slashIdx > 0) pathPart.substring(0, slashIdx) else ""
            return ChangedFileItem(
                name = name,
                relativePath = rel,
                isKotlin = name.endsWith(".kt") || name.endsWith(".kts"),
                indexStatus = indexChar,
                workTreeStatus = workTreeChar
            )
        }

        fun parseUnifiedDiffLineNumbers(diffText: String): List<ParsedDiffLine> {
            val lines = diffText.lines()
            val out = mutableListOf<ParsedDiffLine>()
            var curNewLine: Int? = null
            lines.forEachIndexed { idx, line ->
                val hunkMatch = HUNK_REGEX.find(line)
                if (hunkMatch != null) {
                    curNewLine = hunkMatch.groupValues[1].toIntOrNull()
                    out.add(ParsedDiffLine(idx, line, null, isAdded = false, isRemoved = false, isHunkHeader = true))
                    return@forEachIndexed
                }
                val isHeader = line.startsWith("+++") || line.startsWith("---") || line.startsWith("diff --git") || line.startsWith("index ")
                val isAdd = !isHeader && line.startsWith("+")
                val isRem = !isHeader && line.startsWith("-")
                val lineNoForRow = if (!isHeader && !isRem) curNewLine else null
                if (!isHeader && !isRem && curNewLine != null) {
                    curNewLine = curNewLine!! + 1
                }
                out.add(ParsedDiffLine(idx, line, lineNoForRow, isAdded = isAdd, isRemoved = isRem, isHunkHeader = false))
            }
            return out
        }

        fun buildFallbackCommitMessage(files: List<ChangedFileItem>): String {
            if (files.isEmpty()) return "chore: update workspace files"
            val names = files.take(3).joinToString(", ") { it.name }
            val extra = if (files.size > 3) " (+${files.size - 3} more)" else ""
            val allAdded = files.all { it.indexStatus == '?' || it.indexStatus == 'A' }
            val prefix = if (allAdded) "feat" else "chore"
            return "$prefix: update $names$extra"
        }

        fun sanitizeCommitMessage(raw: String?): String? {
            if (raw.isNullOrBlank()) return null
            val firstLine = raw.lineSequence()
                .map { it.trim().removePrefix("`").removeSuffix("`").removePrefix("\"").removeSuffix("\"") }
                .firstOrNull { it.isNotBlank() && !it.startsWith("```") }
                ?.take(88)
            return firstLine?.takeIf { it.isNotBlank() }
        }
    }

    suspend fun fetchBranchInfo(context: Context, workspacePath: String?) = withContext(Dispatchers.IO) {
        val rootDir = workspacePath?.let { File(it) }
        if (rootDir == null || !rootDir.exists() || !File(rootDir, ".git").exists()) {
            mutableCurrentBranch.value = ""
            mutableBranches.value = emptyList()
            mutableWorktrees.value = emptyList()
            return@withContext
        }
        var current = ""
        val branchList = mutableListOf<String>()
        val worktreeList = mutableListOf<String>()
        try {
            EngineExecutor.executeCommand(context, "cd '${rootDir.absolutePath}' && git branch --show-current 2>/dev/null") { line, _ ->
                if (line.isNotBlank() && current.isBlank()) current = line.trim()
            }
            EngineExecutor.executeCommand(context, "cd '${rootDir.absolutePath}' && git branch --format='%(refname:short)' 2>/dev/null") { line, _ ->
                val b = line.trim()
                if (b.isNotBlank()) branchList.add(b)
            }
            EngineExecutor.executeCommand(context, "cd '${rootDir.absolutePath}' && git worktree list --porcelain 2>/dev/null") { line, _ ->
                if (line.startsWith("worktree ")) {
                    worktreeList.add(line.removePrefix("worktree ").trim())
                }
            }
        } catch (_: Exception) {}
        mutableCurrentBranch.value = current
        mutableBranches.value = branchList
        mutableWorktrees.value = worktreeList
    }

    suspend fun runGitAction(context: Context, workspacePath: String?, gitCommand: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val rootDir = workspacePath?.let { File(it) }
        if (rootDir == null || !rootDir.exists() || !File(rootDir, ".git").exists()) {
            return@withContext Pair(false, "Not a Git repository")
        }
        val sb = StringBuilder()
        val exit = EngineExecutor.executeCommand(context, "cd '${rootDir.absolutePath}' && $gitCommand") { line, _ ->
            if (line.isNotBlank()) sb.appendLine(line)
        }
        fetchBranchInfo(context, workspacePath)
        fetchGitChangedFiles(context, workspacePath)
        clearDiffCache()
        Pair(exit == 0, sb.toString().trim().ifBlank { if (exit == 0) "Done" else "Git command exited with $exit" })
    }

    suspend fun stageFile(context: Context, workspacePath: String?, fullRelPath: String): Pair<Boolean, String> {
        val escaped = fullRelPath.replace("'", "'\\''")
        return runGitAction(context, workspacePath, "git add -- '$escaped'")
    }

    suspend fun unstageFile(context: Context, workspacePath: String?, fullRelPath: String): Pair<Boolean, String> {
        val escaped = fullRelPath.replace("'", "'\\''")
        return runGitAction(context, workspacePath, "git reset HEAD -- '$escaped' 2>/dev/null || git rm --cached -- '$escaped'")
    }

    suspend fun discardFile(context: Context, workspacePath: String?, item: ChangedFileItem): Pair<Boolean, String> {
        val relPath = item.fullRelativePath
        val escaped = relPath.replace("'", "'\\''")
        return if (item.indexStatus == '?') {
            val target = workspacePath?.let { File(it, relPath) }
            if (target != null && target.exists()) {
                val deleted = runCatching { target.deleteRecursively() }.getOrDefault(false)
                fetchGitChangedFiles(context, workspacePath)
                clearDiffCache()
                Pair(deleted, if (deleted) "Deleted untracked file $relPath" else "Failed to delete $relPath")
            } else {
                Pair(false, "File not found: $relPath")
            }
        } else {
            runGitAction(context, workspacePath, "git checkout HEAD -- '$escaped' 2>/dev/null || git checkout -- '$escaped'")
        }
    }

    suspend fun commitChanges(context: Context, workspacePath: String?, message: String): Pair<Boolean, String> {
        val escaped = message.trim().replace("'", "'\\''")
        if (escaped.isBlank()) return Pair(false, "Commit message cannot be empty")
        val hasStaged = mutableChangedFiles.value.any { it.isStaged }
        val cmd = if (hasStaged) {
            "git commit -m '$escaped'"
        } else {
            "git add -A && git commit -m '$escaped'"
        }
        return runGitAction(context, workspacePath, cmd)
    }

    suspend fun generateCommitMessage(
        context: Context,
        workspacePath: String?,
        customApiEnabled: Boolean,
        customBaseUrl: String,
        customApiKey: String,
        customProtocol: String,
        customModelId: String,
        cliModelId: String?
    ): String = withContext(Dispatchers.IO) {
        val rootDir = workspacePath?.let { File(it) }
        if (rootDir == null || !File(rootDir, ".git").exists()) {
            return@withContext buildFallbackCommitMessage(mutableChangedFiles.value)
        }
        val diffSb = StringBuilder()
        EngineExecutor.executeCommand(
            context,
            "cd '${rootDir.absolutePath}' && (git diff --cached; git diff) 2>/dev/null"
        ) { line, _ ->
            if (diffSb.length < 4500) diffSb.appendLine(line)
        }
        val diffText = diffSb.toString().trim()
        val files = mutableChangedFiles.value
        val prompt = buildString {
            appendLine("Write ONE concise Conventional Commit message line (<= 72 chars) describing these changes.")
            appendLine("Reply with ONLY the commit line, no quotes or markdown.")
            if (files.isNotEmpty()) {
                appendLine("Changed files: ${files.joinToString(", ") { "${it.statusBadge}:${it.fullRelativePath}" }}")
            }
            if (diffText.isNotEmpty()) {
                appendLine()
                appendLine(diffText.take(3500))
            }
        }
        val aiCandidate = if (customApiEnabled && customApiKey.isNotBlank()) {
            CustomApiExecutor.generateQuickPrompt(
                baseUrl = customBaseUrl,
                apiKey = customApiKey,
                protocol = customProtocol,
                modelId = customModelId,
                promptText = prompt,
                maxTokens = 60
            )
        } else {
            EngineExecutor.runAgyQuickPrint(
                context = context,
                prompt = prompt,
                cliModelId = cliModelId,
                timeoutMs = 15_000L
            )
        }
        sanitizeCommitMessage(aiCandidate) ?: buildFallbackCommitMessage(files)
    }

    suspend fun fetchGitChangedFiles(context: Context, workspacePath: String?): List<ChangedFileItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<ChangedFileItem>()
        val rootDir = workspacePath?.let { File(it) }
        if (rootDir != null && rootDir.exists() && rootDir.isDirectory && File(rootDir, ".git").exists()) {
            try {
                EngineExecutor.executeCommand(context, "cd '${rootDir.absolutePath}' && git status --porcelain 2>/dev/null") { line, _ ->
                    parsePorcelainStatusLine(line)?.let { list.add(it) }
                }
            } catch (_: Exception) {}
        }
        mutableChangedFiles.value = list
        list
    }

    suspend fun fetchGitDiff(context: Context, workspacePath: String?, relativePath: String): String = withContext(Dispatchers.IO) {
        val cached = mutableDiffCache.value[relativePath]
        if (cached != null) return@withContext cached

        mutableLoadingDiffs.value = mutableLoadingDiffs.value + relativePath
        val root = workspacePath?.let { File(it) }
        if (root == null || !root.exists()) {
            mutableLoadingDiffs.value = mutableLoadingDiffs.value - relativePath
            return@withContext ""
        }
        val diffBuilder = StringBuilder()
        try {
            EngineExecutor.executeCommand(context, "cd '${root.absolutePath}' && git diff HEAD -- '$relativePath' 2>/dev/null") { line, _ ->
                diffBuilder.append(line).append("\n")
            }
        } catch (_: Exception) {}
        val diff = diffBuilder.toString()
        val result = if (diff.isNotBlank()) {
            diff
        } else {
            val targetF = File(root, relativePath)
            if (targetF.exists() && targetF.isFile) {
                targetF.readLines().take(40).joinToString("\n")
            } else {
                "[File modified or newly created]"
            }
        }
        mutableDiffCache.value = mutableDiffCache.value + (relativePath to result)
        mutableLoadingDiffs.value = mutableLoadingDiffs.value - relativePath
        result
    }

    fun clearDiffCache() {
        mutableDiffCache.value = emptyMap()
        mutableLoadingDiffs.value = emptySet()
    }
}
