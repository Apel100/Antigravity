package id.vern.antigravity.service

import android.content.Context
import id.vern.antigravity.data.SYSTEM_SLASH_COMMANDS
import id.vern.antigravity.viewmodel.ConversationPersistence
import id.vern.antigravity.viewmodel.ConversationSummary
import org.json.JSONArray
import java.io.File

enum class SearchResultCategory {
    CONVERSATION,
    FILE,
    CODE_LINE,
    COMMAND,
    ACTION
}

data class PaletteSearchResult(
    val id: String,
    val category: SearchResultCategory,
    val title: String,
    val subtitle: String,
    val conversationSummary: ConversationSummary? = null,
    val filePath: String? = null,
    val lineNumber: Int? = null,
    val slashCommand: String? = null,
    val actionId: String? = null,
    val score: Int = 0
)

/**
 * Full-text search and quick-command indexing engine across conversations,
 * workspace files, source code lines, slash commands, and workspace actions.
 */
object WorkspaceSearchService {

    private val SKIP_DIRS = setOf(
        ".git", "build", ".gradle", "node_modules", ".idea", "__pycache__", ".dart_tool", "dist", "out"
    )

    private val QUICK_ACTIONS = listOf(
        Triple("action:new_chat", "New Conversation", "Start a fresh AI conversation"),
        Triple("action:terminal", "Open Terminal", "Switch to interactive PTY terminal"),
        Triple("action:browser", "Open In-App Browser", "Launch multi-tab WebView + Console/Network inspector"),
        Triple("action:git_review", "Git Review & Changes", "Inspect modified files, stage/unstage, and commit"),
        Triple("action:ssh_remote", "Connect Remote SSH Workspace", "Mount or browse a remote server over SSH"),
        Triple("action:settings_models", "Settings: Models & Usage", "Manage Google OAuth, models, and quota"),
        Triple("action:settings_security", "Settings: Security & Permissions", "Configure presets, allowlist, and project overrides")
    )

    fun searchAll(
        context: Context,
        query: String,
        workspacePath: String,
        conversations: List<ConversationSummary>,
        categoryFilter: SearchResultCategory? = null
    ): List<PaletteSearchResult> {
        val q = query.trim()
        val results = mutableListOf<PaletteSearchResult>()

        if (categoryFilter == null || categoryFilter == SearchResultCategory.ACTION) {
            QUICK_ACTIONS.forEach { (id, title, subtitle) ->
                if (q.isEmpty() || title.contains(q, true) || subtitle.contains(q, true)) {
                    results.add(
                        PaletteSearchResult(
                            id = id,
                            category = SearchResultCategory.ACTION,
                            title = title,
                            subtitle = subtitle,
                            actionId = id,
                            score = if (title.startsWith(q, true)) 95 else 75
                        )
                    )
                }
            }
        }

        if (categoryFilter == null || categoryFilter == SearchResultCategory.COMMAND) {
            SYSTEM_SLASH_COMMANDS.forEach { action ->
                val cmdStr = "/${action.cmd}"
                val desc = action.descText.orEmpty()
                if (q.isEmpty() || cmdStr.contains(q, true) || desc.contains(q, true)) {
                    results.add(
                        PaletteSearchResult(
                            id = "cmd:$cmdStr",
                            category = SearchResultCategory.COMMAND,
                            title = cmdStr,
                            subtitle = desc,
                            slashCommand = cmdStr,
                            score = if (cmdStr.startsWith(q, true)) 90 else 70
                        )
                    )
                }
            }
        }

        if (categoryFilter == null || categoryFilter == SearchResultCategory.CONVERSATION) {
            val convDir = File(context.filesDir, "conversations")
            results += searchConversations(q, conversations, convDir)
        }

        if (workspacePath.isNotBlank() && (categoryFilter == null || categoryFilter == SearchResultCategory.FILE || categoryFilter == SearchResultCategory.CODE_LINE)) {
            val wsDir = File(workspacePath)
            if (wsDir.isDirectory) {
                results += searchWorkspaceFiles(
                    query = q,
                    rootDir = wsDir,
                    includeFiles = (categoryFilter == null || categoryFilter == SearchResultCategory.FILE),
                    includeCodeLines = (categoryFilter == null || categoryFilter == SearchResultCategory.CODE_LINE)
                )
            }
        }

        return results.sortedByDescending { it.score }.take(60)
    }

    fun searchConversations(
        query: String,
        conversations: List<ConversationSummary>,
        convDir: File
    ): List<PaletteSearchResult> {
        val out = mutableListOf<PaletteSearchResult>()
        val q = query.trim()
        for (summary in conversations.take(80)) {
            if (q.isEmpty()) {
                out.add(
                    PaletteSearchResult(
                        id = "conv:${summary.id}",
                        category = SearchResultCategory.CONVERSATION,
                        title = summary.title,
                        subtitle = "${summary.messageCount} messages",
                        conversationSummary = summary,
                        score = 60
                    )
                )
                continue
            }

            if (summary.title.contains(q, ignoreCase = true)) {
                out.add(
                    PaletteSearchResult(
                        id = "conv_title:${summary.id}",
                        category = SearchResultCategory.CONVERSATION,
                        title = summary.title,
                        subtitle = "Chat title · ${summary.messageCount} messages",
                        conversationSummary = summary,
                        score = 88
                    )
                )
                continue
            }

            val safeId = File(summary.id).name
            val msgFile = File(convDir, "$safeId.json")
            if (safeId.isNotBlank() && msgFile.isFile && msgFile.length() < 3 * 1024 * 1024) {
                val snippet = findSnippetInConversationJson(msgFile, q)
                if (snippet != null) {
                    out.add(
                        PaletteSearchResult(
                            id = "conv_msg:${summary.id}",
                            category = SearchResultCategory.CONVERSATION,
                            title = summary.title,
                            subtitle = snippet,
                            conversationSummary = summary,
                            score = 80
                        )
                    )
                }
            }
        }
        return out
    }

    private fun findSnippetInConversationJson(file: File, query: String): String? {
        return runCatching {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            for (i in (arr.length() - 1) downTo 0) {
                val obj = arr.optJSONObject(i) ?: continue
                val content = obj.optString("content", "")
                val idx = content.indexOf(query, ignoreCase = true)
                if (idx >= 0) {
                    val start = (idx - 24).coerceAtLeast(0)
                    val end = (idx + query.length + 56).coerceAtMost(content.length)
                    val role = obj.optString("role", "MSG")
                    return@runCatching "[$role] " + content.substring(start, end).replace('\n', ' ').trim()
                }
            }
            null
        }.getOrNull()
    }

    fun searchWorkspaceFiles(
        query: String,
        rootDir: File,
        includeFiles: Boolean = true,
        includeCodeLines: Boolean = true,
        maxFilesVisited: Int = 600
    ): List<PaletteSearchResult> {
        val out = mutableListOf<PaletteSearchResult>()
        val q = query.trim()
        val stack = ArrayDeque<File>()
        stack.add(rootDir)
        var visited = 0

        while (stack.isNotEmpty() && visited < maxFilesVisited && out.size < 45) {
            val cur = stack.removeFirst()
            val children = cur.listFiles() ?: continue
            for (child in children) {
                if (out.size >= 45) break
                if (child.isDirectory) {
                    if (child.name !in SKIP_DIRS && !child.name.startsWith(".")) {
                        stack.add(child)
                    }
                } else if (child.isFile) {
                    visited++
                    val relPath = child.relativeToOrSelf(rootDir).path.replace('\\', '/')
                    if (includeFiles && (q.isEmpty() || child.name.contains(q, true) || relPath.contains(q, true))) {
                        out.add(
                            PaletteSearchResult(
                                id = "file:${child.absolutePath}",
                                category = SearchResultCategory.FILE,
                                title = child.name,
                                subtitle = relPath,
                                filePath = child.absolutePath,
                                score = if (child.name.startsWith(q, true)) 86 else 72
                            )
                        )
                    }
                    if (includeCodeLines && q.length >= 2 && child.length() <= 256 * 1024 && isSearchableText(child)) {
                        runCatching {
                            var lineNo = 0
                            child.bufferedReader().useLines { seq ->
                                for (line in seq) {
                                    lineNo++
                                    if (line.contains(q, ignoreCase = true)) {
                                        out.add(
                                            PaletteSearchResult(
                                                id = "code:${child.absolutePath}:$lineNo",
                                                category = SearchResultCategory.CODE_LINE,
                                                title = "${child.name}:$lineNo",
                                                subtitle = "$relPath · ${line.trim().take(90)}",
                                                filePath = child.absolutePath,
                                                lineNumber = lineNo,
                                                score = 78
                                            )
                                        )
                                        if (out.size >= 45) break
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        return out
    }

    private fun isSearchableText(file: File): Boolean {
        val ext = file.extension.lowercase()
        val nonText = setOf("png", "jpg", "jpeg", "gif", "webp", "pdf", "zip", "jar", "apk", "so", "bin", "db")
        return ext !in nonText
    }
}
