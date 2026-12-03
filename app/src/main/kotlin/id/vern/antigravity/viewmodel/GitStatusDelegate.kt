package id.vern.antigravity.viewmodel

import android.content.Context
import id.vern.antigravity.data.ChangedFileItem
import id.vern.antigravity.executor.EngineExecutor
import id.vern.antigravity.util.NetworkDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.File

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

    suspend fun fetchGitChangedFiles(context: Context, workspacePath: String?): List<ChangedFileItem> = withContext(Dispatchers.IO) {
        val list = mutableListOf<ChangedFileItem>()
        val rootDir = workspacePath?.let { File(it) }
        if (rootDir != null && rootDir.exists() && rootDir.isDirectory && File(rootDir, ".git").exists()) {
            try {
                val porcelainRegex = Regex("""^[ MADRCU?!]{1,2}\s+(.+)$""")
                EngineExecutor.executeCommand(context, "cd '${rootDir.absolutePath}' && git status --porcelain 2>/dev/null") { line, _ ->
                    val trimmed = line.trim()
                    val match = porcelainRegex.find(trimmed)
                    if (match != null) {
                        val rawPath = NetworkDownloader.cleanPath(match.groupValues[1])
                        val f = File(rawPath)
                        val name = f.name
                        val rel = f.parent ?: ""
                        list.add(ChangedFileItem(name = name, relativePath = rel, isKotlin = name.endsWith(".kt") || name.endsWith(".kts")))
                    }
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
