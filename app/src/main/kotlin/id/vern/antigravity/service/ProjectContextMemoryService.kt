package id.vern.antigravity.service

import android.content.Context
import android.util.Log
import id.vern.antigravity.data.AgentStepKind
import id.vern.antigravity.data.ChatMessage
import id.vern.antigravity.data.MessageRole
import id.vern.antigravity.data.MessageStatus
import java.io.File
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap

/**
 * Maintains ONE living, in-place updated Markdown history per conversation and
 * ONE living, in-place updated Markdown history per project/workspace under
 * `filesDir/context_memory/`.
 *
 * Ensures that long idle gaps, background restarts, unresumed sessions, or
 * cross-conversation work within the same project preserve seamless continuity
 * without accumulating duplicate history files.
 */
object ProjectContextMemoryService {

    private const val TAG = "ProjectContextMemory"
    private const val DIR_ROOT = "context_memory"
    private const val DIR_CONVERSATIONS = "conversations"
    private const val DIR_PROJECTS = "projects"

    const val MEMORY_MODE_PC_CLEAN = "pc_clean"
    const val MEMORY_MODE_SMART_FULL = "smart_full"
    const val MEMORY_MODE_OFF = "off"

    private const val RECENT_DETAILED_TURNS = 5
    private const val MAX_CONVERSATION_MEMORY_CHARS = 7_500
    private const val MAX_PROJECT_MEMORY_CHARS = 6_500
    private const val MAX_PC_RECOVERY_CONV_CHARS = 3_500
    private const val MAX_PC_RECOVERY_PROJ_CHARS = 1_500
    private const val MAX_PROJECT_CONV_ENTRIES = 12
    private const val MAX_PROJECT_FILES = 28
    private const val IDLE_CONTEXT_REMINDER_THRESHOLD_MS = 10 * 60 * 1000L

    private val convLocks = ConcurrentHashMap<String, Any>()
    private val projectLocks = ConcurrentHashMap<String, Any>()

    private data class ConversationTurn(
        val index: Int,
        val userPrompt: String,
        val attachmentNames: List<String>,
        val userTimestamp: Long,
        val assistantOutcome: String,
        val actions: List<String>,
        val touchedFiles: List<String>,
        val wasInterrupted: Boolean,
        val endTimestamp: Long
    )

    private data class ProjectConvEntry(
        val convId: String,
        var title: String,
        var cliSessionId: String?,
        var updatedAtMs: Long,
        var turnsCount: Int,
        var goal: String,
        var latestWork: String,
        var touchedFiles: List<String>,
        var statusTag: String
    )

    data class TurnContextPreparation(
        val resolvedProjectPath: String,
        val conversationMemory: String,
        val projectMemory: String,
        val hasPriorTurns: Boolean,
        val idleGapMs: Long,
        val wasInterrupted: Boolean,
        val projectUpdatedByOtherConv: Boolean
    ) {
        fun decoratePrompt(
            rawPrompt: String,
            wasResumedSession: Boolean,
            memoryMode: String = MEMORY_MODE_PC_CLEAN
        ): String {
            if (memoryMode.equals(MEMORY_MODE_OFF, ignoreCase = true)) {
                return rawPrompt
            }
            if (!memoryMode.equals(MEMORY_MODE_SMART_FULL, ignoreCase = true)) {
                // PC Clean + Crash Recovery: 0 extra tokens on normal resumed or brand-new chats;
                // compact recovery summary ONLY when session resume failed on an existing chat or mid-turn crashed.
                if (wasResumedSession) {
                    if (!wasInterrupted || !hasPriorTurns || conversationMemory.isBlank()) {
                        return rawPrompt
                    }
                    return buildString {
                        appendLine("[CONTEXT CONTINUITY REFRESH]")
                        appendLine("Resuming conversation (the previous turn was interrupted before completion). Latest verified state:")
                        appendLine()
                        appendLine("<conversation_living_history>")
                        appendLine(extractRecentConversationSlice(conversationMemory, maxChars = 2_400))
                        appendLine("</conversation_living_history>")
                        appendLine()
                        appendLine("[CURRENT USER REQUEST]")
                        append(rawPrompt)
                    }
                }
                if (!hasPriorTurns || conversationMemory.isBlank()) {
                    return rawPrompt
                }
                return buildString {
                    appendLine("[AUTOMATIC SESSION RECOVERY — DO NOT ASK USER TO REPEAT]")
                    appendLine("Continuing existing conversation in `$resolvedProjectPath` after ACP session reset. Prior verified history:")
                    appendLine()
                    appendLine("<conversation_living_history>")
                    appendLine(extractRecentConversationSlice(conversationMemory, maxChars = MAX_PC_RECOVERY_CONV_CHARS))
                    appendLine("</conversation_living_history>")
                    if (projectMemory.isNotBlank()) {
                        appendLine()
                        appendLine("<project_living_history>")
                        appendLine(projectMemory.trim().take(MAX_PC_RECOVERY_PROJ_CHARS))
                        appendLine("</project_living_history>")
                    }
                    appendLine()
                    appendLine("[CURRENT USER REQUEST]")
                    append(rawPrompt)
                }
            }

            if (!wasResumedSession) {
                val hasConvMem = hasPriorTurns && conversationMemory.isNotBlank()
                val hasProjMem = projectMemory.isNotBlank()
                if (!hasConvMem && !hasProjMem) return rawPrompt

                return buildString {
                    appendLine("[AUTOMATIC CONTEXT MEMORY — DO NOT ASK USER TO REPEAT]")
                    appendLine("Continuing in project `$resolvedProjectPath` on a fresh/new ACP session. Use the verified local history below as established prior context:")
                    if (hasConvMem) {
                        appendLine()
                        appendLine("<conversation_living_history>")
                        appendLine(conversationMemory.trim())
                        appendLine("</conversation_living_history>")
                    }
                    if (hasProjMem) {
                        appendLine()
                        appendLine("<project_living_history>")
                        appendLine(projectMemory.trim())
                        appendLine("</project_living_history>")
                    }
                    appendLine()
                    appendLine("[CURRENT USER REQUEST]")
                    append(rawPrompt)
                }
            }

            val isLongIdle = idleGapMs >= IDLE_CONTEXT_REMINDER_THRESHOLD_MS
            if (!isLongIdle && !wasInterrupted && !projectUpdatedByOtherConv) {
                return rawPrompt
            }

            val hasProj = projectMemory.isNotBlank()
            val hasConv = hasPriorTurns && conversationMemory.isNotBlank()
            if (!hasProj && !hasConv) return rawPrompt

            val reason = when {
                wasInterrupted -> "the previous turn was interrupted before completion"
                projectUpdatedByOtherConv -> "another conversation updated this project since this chat's last turn"
                else -> "the user returned to this conversation after an idle gap (${formatDuration(idleGapMs)})"
            }
            return buildString {
                appendLine("[CONTEXT CONTINUITY REFRESH]")
                appendLine("Resuming conversation ($reason). Latest verified state:")
                if (hasConv && (wasInterrupted || isLongIdle)) {
                    appendLine()
                    appendLine("<conversation_living_history>")
                    appendLine(extractRecentConversationSlice(conversationMemory, maxChars = 3_200))
                    appendLine("</conversation_living_history>")
                }
                if (hasProj && (projectUpdatedByOtherConv || isLongIdle)) {
                    appendLine()
                    appendLine("<project_living_history>")
                    appendLine(projectMemory.trim().take(2_800))
                    appendLine("</project_living_history>")
                }
                appendLine()
                appendLine("[CURRENT USER REQUEST]")
                append(rawPrompt)
            }
        }
    }

    /**
     * Ensures both conversation and project living histories reflect all prior
     * completed/interrupted turns, then returns [TurnContextPreparation] for
     * prompt decoration depending on whether ACP `session/resume` succeeds.
     */
    fun prepareContextForTurn(
        context: Context,
        convId: String,
        title: String,
        projectPath: String?,
        cliSessionId: String?,
        priorMessages: List<ChatMessage>
    ): TurnContextPreparation {
        val normalizedProject = normalizeProjectPath(context, projectPath)
        val completedPrior = priorMessages.filter {
            it.role != MessageRole.ASSISTANT || it.status != MessageStatus.SENDING
        }

        val convMem = if (completedPrior.isNotEmpty()) {
            updateConversationMemory(
                context = context,
                convId = convId,
                title = title,
                projectPath = normalizedProject,
                cliSessionId = cliSessionId,
                messages = completedPrior
            )
        } else {
            readConversationMemory(context, convId)
        }

        val projKey = projectKeyForPath(normalizedProject)
        val projFile = projectMemoryFile(context, projKey)
        val (existingProjText, lastUpdatedConvId) = synchronized(projectLocks.computeIfAbsent(projKey) { Any() }) {
            val txt = runCatching { if (projFile.exists()) projFile.readText() else "" }.getOrDefault("")
            txt to parseMetaField(txt, "Last Updated By Conversation ID")
        }

        val projectMem = if (existingProjText.isBlank() && completedPrior.isNotEmpty()) {
            updateProjectMemory(
                context = context,
                convId = convId,
                title = title,
                projectPath = normalizedProject,
                cliSessionId = cliSessionId,
                messages = completedPrior
            )
        } else {
            existingProjText
        }

        val turns = extractTurns(completedPrior)
        val lastTurn = turns.lastOrNull()
        val lastActivityMs = lastTurn?.endTimestamp?.takeIf { it > 0L } ?: 0L
        val idleGapMs = if (lastActivityMs > 0L) (System.currentTimeMillis() - lastActivityMs).coerceAtLeast(0L) else 0L
        val wasInterrupted = lastTurn?.wasInterrupted == true
        val projectUpdatedByOtherConv = !lastUpdatedConvId.isNullOrBlank() && lastUpdatedConvId != convId

        return TurnContextPreparation(
            resolvedProjectPath = normalizedProject,
            conversationMemory = convMem,
            projectMemory = projectMem,
            hasPriorTurns = turns.isNotEmpty(),
            idleGapMs = idleGapMs,
            wasInterrupted = wasInterrupted,
            projectUpdatedByOtherConv = projectUpdatedByOtherConv
        )
    }

    /**
     * Updates BOTH the single conversation history file and the single project
     * history file atomically in-place.
     */
    fun updateMemoryForConversation(
        context: Context,
        convId: String,
        title: String,
        projectPath: String?,
        cliSessionId: String?,
        messages: List<ChatMessage>
    ) {
        if (convId.isBlank() || messages.isEmpty()) return
        val normalizedProject = normalizeProjectPath(context, projectPath)
        updateConversationMemory(context, convId, title, normalizedProject, cliSessionId, messages)
        updateProjectMemory(context, convId, title, normalizedProject, cliSessionId, messages)
    }

    fun clearConversationMemory(context: Context, convId: String) {
        if (convId.isBlank()) return
        synchronized(convLocks.computeIfAbsent(convId) { Any() }) {
            runCatching {
                conversationMemoryFile(context, convId).delete()
                File(conversationMemoryFile(context, convId).parentFile, "$convId.md.tmp").delete()
            }
        }
    }

    fun removeConversationMemory(context: Context, convId: String, projectPath: String?) {
        clearConversationMemory(context, convId)
        val normalizedProject = normalizeProjectPath(context, projectPath)
        val projKey = projectKeyForPath(normalizedProject)
        synchronized(projectLocks.computeIfAbsent(projKey) { Any() }) {
            val file = projectMemoryFile(context, projKey)
            if (!file.exists()) return@synchronized
            try {
                val existingText = file.readText()
                val (_, knownFiles, entries) = parseProjectMemory(existingText)
                if (entries.remove(convId) != null) {
                    val lastConv = entries.values.firstOrNull()
                    val rendered = renderProjectMemory(
                        projectPath = normalizedProject,
                        lastByConvId = lastConv?.convId,
                        lastByTitle = lastConv?.title,
                        knownFiles = knownFiles,
                        entries = entries.values.toList()
                    )
                    writeAtomicText(file, rendered)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed removing conversation $convId from project memory: ${e.message}")
            }
        }
    }

    fun getConversationMemoryFile(context: Context, convId: String): File =
        conversationMemoryFile(context, convId)

    fun getProjectMemoryFile(context: Context, projectPath: String?): File =
        projectMemoryFile(context, projectKeyForPath(normalizeProjectPath(context, projectPath)))

    private fun readConversationMemory(context: Context, convId: String): String {
        return synchronized(convLocks.computeIfAbsent(convId) { Any() }) {
            val f = conversationMemoryFile(context, convId)
            runCatching { if (f.exists()) f.readText() else "" }.getOrDefault("")
        }
    }

    private fun updateConversationMemory(
        context: Context,
        convId: String,
        title: String,
        projectPath: String,
        cliSessionId: String?,
        messages: List<ChatMessage>
    ): String {
        val turns = extractTurns(messages)
        if (turns.isEmpty()) return ""
        val rendered = renderConversationMemory(convId, title, projectPath, cliSessionId, turns)
        synchronized(convLocks.computeIfAbsent(convId) { Any() }) {
            writeAtomicText(conversationMemoryFile(context, convId), rendered)
        }
        return rendered
    }

    private fun updateProjectMemory(
        context: Context,
        convId: String,
        title: String,
        projectPath: String,
        cliSessionId: String?,
        messages: List<ChatMessage>
    ): String {
        val turns = extractTurns(messages)
        if (turns.isEmpty()) return ""

        val projKey = projectKeyForPath(projectPath)
        val file = projectMemoryFile(context, projKey)
        val latestTurn = turns.last()
        val firstTurn = turns.first()
        val allTouchedFiles = linkedSetOf<String>()
        val allActions = linkedSetOf<String>()
        for (t in turns) {
            t.touchedFiles.forEach { if (it.isNotBlank()) allTouchedFiles.add(it) }
            t.actions.forEach { if (it.isNotBlank()) allActions.add(it) }
        }
        val statusTag = if (latestTurn.wasInterrupted) "INTERRUPTED_RESUME_NEEDED" else "ACTIVE"
        val goalText = compactSingleLine(firstTurn.userPrompt, 180)
        val latestWorkText = buildString {
            append("Last request: ").append(compactSingleLine(latestTurn.userPrompt, 180))
            if (latestTurn.assistantOutcome.isNotBlank()) {
                append(" | Outcome: ").append(compactSingleLine(latestTurn.assistantOutcome, 240))
            } else if (allActions.isNotEmpty()) {
                append(" | Actions: ").append(allActions.toList().takeLast(4).joinToString("; "))
            }
        }

        val entry = ProjectConvEntry(
            convId = convId,
            title = compactSingleLine(title.ifBlank { "Conversation" }, 80),
            cliSessionId = cliSessionId?.takeIf { it.isNotBlank() },
            updatedAtMs = System.currentTimeMillis(),
            turnsCount = turns.size,
            goal = goalText,
            latestWork = latestWorkText,
            touchedFiles = allTouchedFiles.toList().takeLast(10),
            statusTag = statusTag
        )

        return synchronized(projectLocks.computeIfAbsent(projKey) { Any() }) {
            val existingText = runCatching { if (file.exists()) file.readText() else "" }.getOrDefault("")
            val (_, existingFiles, entriesMap) = parseProjectMemory(existingText)

            val mergedFiles = LinkedHashSet<String>()
            allTouchedFiles.forEach { mergedFiles.add(it) }
            existingFiles.forEach { mergedFiles.add(it) }
            val trimmedFiles = mergedFiles.toList().take(MAX_PROJECT_FILES)

            val updatedEntries = LinkedHashMap<String, ProjectConvEntry>()
            updatedEntries[convId] = entry
            for ((k, v) in entriesMap) {
                if (k != convId && updatedEntries.size < MAX_PROJECT_CONV_ENTRIES) {
                    updatedEntries[k] = v
                }
            }

            val rendered = renderProjectMemory(
                projectPath = projectPath,
                lastByConvId = convId,
                lastByTitle = entry.title,
                knownFiles = trimmedFiles,
                entries = updatedEntries.values.toList()
            )
            writeAtomicText(file, rendered)
            rendered
        }
    }

    private fun extractTurns(messages: List<ChatMessage>): List<ConversationTurn> {
        val turns = mutableListOf<ConversationTurn>()
        var currentUserMsg: ChatMessage? = null
        val assistantMsgs = mutableListOf<ChatMessage>()
        var seq = 0

        fun flushTurn() {
            val u = currentUserMsg ?: return
            seq++
            val combinedOutcome = buildString {
                for (a in assistantMsgs) {
                    if (a.content.isNotBlank()) {
                        if (isNotEmpty()) append("\n")
                        append(a.content.trim())
                    }
                    if (!a.commandOutput.isNullOrBlank()) {
                        if (isNotEmpty()) append("\n")
                        append("[Shell output]: ").append(compactHeadTail(a.commandOutput.trim(), 300))
                    }
                }
            }.trim()

            val actions = linkedSetOf<String>()
            val files = linkedSetOf<String>()
            var interrupted = false
            var endTs = u.timestamp

            for (a in assistantMsgs) {
                if (a.timestamp > endTs) endTs = a.timestamp
                if (a.status == MessageStatus.SENDING ||
                    a.content.contains("Interrupted before completion", ignoreCase = true) ||
                    a.content.contains("Task interrupted", ignoreCase = true)
                ) {
                    interrupted = true
                }
                if (!a.commandRun.isNullOrBlank()) {
                    actions.add("cmd: ${compactSingleLine(a.commandRun, 80)}")
                }
                a.fileChanges?.files?.forEach { fc ->
                    val path = fc.relativePath.ifBlank { fc.name }
                    if (path.isNotBlank()) files.add("${path} (${fc.status})")
                }
                for (s in a.steps) {
                    if (s.kind == AgentStepKind.THOUGHT) continue
                    val target = s.filePath?.takeIf { it.isNotBlank() } ?: s.title
                    when (s.kind) {
                        AgentStepKind.EDITED -> {
                            if (target.isNotBlank()) files.add(target)
                            actions.add("edit: ${compactSingleLine(s.title, 70)}")
                        }
                        AgentStepKind.ANALYZED -> {
                            if (target.isNotBlank()) files.add(target)
                            actions.add("read: ${compactSingleLine(s.title, 70)}")
                        }
                        AgentStepKind.COMMAND -> actions.add("cmd: ${compactSingleLine(s.title, 80)}")
                        AgentStepKind.SEARCH -> actions.add("search: ${compactSingleLine(s.title, 70)}")
                        AgentStepKind.THOUGHT, AgentStepKind.WORKING -> {}
                    }
                }
            }

            turns.add(
                ConversationTurn(
                    index = seq,
                    userPrompt = u.content.trim(),
                    attachmentNames = u.attachments.map { it.name },
                    userTimestamp = u.timestamp,
                    assistantOutcome = combinedOutcome,
                    actions = actions.toList(),
                    touchedFiles = files.toList(),
                    wasInterrupted = interrupted,
                    endTimestamp = endTs
                )
            )
        }

        for (m in messages) {
            if (m.role == MessageRole.USER) {
                flushTurn()
                currentUserMsg = m
                assistantMsgs.clear()
            } else if (m.role == MessageRole.ASSISTANT) {
                if (currentUserMsg == null) {
                    currentUserMsg = ChatMessage(
                        id = "implicit_${m.id}",
                        role = MessageRole.USER,
                        content = "(Previous context)",
                        timestamp = m.timestamp
                    )
                }
                assistantMsgs.add(m)
            }
        }
        flushTurn()
        return turns
    }

    private fun renderConversationMemory(
        convId: String,
        title: String,
        projectPath: String,
        cliSessionId: String?,
        turns: List<ConversationTurn>
    ): String {
        val updatedIso = formatUtcTimestamp(System.currentTimeMillis())
        val allFiles = linkedSetOf<String>()
        for (t in turns) {
            t.touchedFiles.forEach { allFiles.add(it) }
        }

        val olderTurns = if (turns.size > RECENT_DETAILED_TURNS) {
            turns.subList(0, turns.size - RECENT_DETAILED_TURNS)
        } else {
            emptyList()
        }
        val recentTurns = turns.takeLast(RECENT_DETAILED_TURNS)

        val raw = buildString {
            appendLine("# Conversation Living History: ${compactSingleLine(title.ifBlank { "Conversation" }, 100)}")
            appendLine("- Conversation ID: $convId")
            if (!cliSessionId.isNullOrBlank()) {
                appendLine("- ACP Session ID: $cliSessionId")
            }
            appendLine("- Project Path: $projectPath")
            appendLine("- Total Turns: ${turns.size}")
            appendLine("- Updated At: $updatedIso")

            if (allFiles.isNotEmpty()) {
                appendLine()
                appendLine("## Key Files Touched In This Conversation")
                for (f in allFiles.toList().takeLast(24)) {
                    appendLine("- $f")
                }
            }

            if (olderTurns.isNotEmpty()) {
                appendLine()
                appendLine("## Earlier Turns Summary")
                val initial = olderTurns.first()
                appendLine("- Turn ${initial.index} (Initial Goal): ${compactSingleLine(initial.userPrompt, 240)}")
                if (initial.assistantOutcome.isNotBlank()) {
                    appendLine("  -> Result: ${compactSingleLine(initial.assistantOutcome, 200)}")
                }
                val middleTurns = olderTurns.drop(1)
                if (middleTurns.isNotEmpty()) {
                    val tailOlder = middleTurns.takeLast(8)
                    val skippedCount = (middleTurns.size - tailOlder.size).coerceAtLeast(0)
                    if (skippedCount > 0) {
                        appendLine("- [${skippedCount} intermediate turn(s) compacted into key files above]")
                    }
                    for (t in tailOlder) {
                        val req = compactSingleLine(t.userPrompt, 130)
                        val act = if (t.actions.isNotEmpty()) " [${t.actions.take(3).joinToString(", ")}]" else ""
                        val res = if (t.assistantOutcome.isNotBlank()) " -> ${compactSingleLine(t.assistantOutcome, 140)}" else ""
                        appendLine("- Turn ${t.index}: $req$act$res")
                    }
                }
            }

            appendLine()
            appendLine("## Recent Turns & Current State")
            for (t in recentTurns) {
                appendLine("### Turn ${t.index} (${formatUtcTimestamp(t.userTimestamp)})")
                val attNote = if (t.attachmentNames.isNotEmpty()) " [Attachments: ${t.attachmentNames.joinToString(", ")}]" else ""
                appendLine("- User: ${compactHeadTail(t.userPrompt, 500)}$attNote")
                if (t.actions.isNotEmpty()) {
                    appendLine("- Work Done: ${t.actions.take(10).joinToString("; ")}")
                }
                if (t.assistantOutcome.isNotBlank()) {
                    appendLine("- Outcome: ${compactHeadTail(t.assistantOutcome, 800)}")
                } else if (t.wasInterrupted) {
                    appendLine("- Outcome: [Interrupted mid-execution]")
                }
            }
        }
        return clampMemoryTailPreservingHeader(raw, MAX_CONVERSATION_MEMORY_CHARS)
    }

    private fun renderProjectMemory(
        projectPath: String,
        lastByConvId: String?,
        lastByTitle: String?,
        knownFiles: List<String>,
        entries: List<ProjectConvEntry>
    ): String {
        val nowMs = System.currentTimeMillis()
        val rendered = buildString {
            appendLine("# Project Living History")
            appendLine("- Project Path: $projectPath")
            appendLine("- Last Updated At: $nowMs")
            appendLine("- Last Updated UTC: ${formatUtcTimestamp(nowMs)}")
            if (!lastByConvId.isNullOrBlank()) {
                appendLine("- Last Updated By Conversation ID: $lastByConvId")
            }
            if (!lastByTitle.isNullOrBlank()) {
                appendLine("- Last Updated By Title: ${compactSingleLine(lastByTitle, 100)}")
            }

            if (knownFiles.isNotEmpty()) {
                appendLine()
                appendLine("## Recent Project Files")
                for (f in knownFiles.take(MAX_PROJECT_FILES)) {
                    appendLine("- $f")
                }
            }

            if (entries.isNotEmpty()) {
                appendLine()
                appendLine("## Work By Conversation")
                for (e in entries.take(MAX_PROJECT_CONV_ENTRIES)) {
                    appendLine("### [conv:${e.convId}] ${e.title}")
                    appendLine("- Updated At: ${e.updatedAtMs} (${formatUtcTimestamp(e.updatedAtMs)})")
                    if (!e.cliSessionId.isNullOrBlank()) {
                        appendLine("- ACP Session ID: ${e.cliSessionId}")
                    }
                    appendLine("- Turns: ${e.turnsCount} | Status: ${e.statusTag}")
                    if (e.goal.isNotBlank()) {
                        appendLine("- Goal: ${e.goal}")
                    }
                    if (e.latestWork.isNotBlank()) {
                        appendLine("- Work Summary: ${e.latestWork}")
                    }
                    if (e.touchedFiles.isNotEmpty()) {
                        appendLine("- Files: ${e.touchedFiles.joinToString(", ")}")
                    }
                }
            }
        }
        return if (rendered.length <= MAX_PROJECT_MEMORY_CHARS) rendered else rendered.take(MAX_PROJECT_MEMORY_CHARS)
    }

    private fun parseProjectMemory(text: String): Triple<String?, List<String>, LinkedHashMap<String, ProjectConvEntry>> {
        val files = mutableListOf<String>()
        val entries = LinkedHashMap<String, ProjectConvEntry>()
        if (text.isBlank()) return Triple(null, files, entries)

        val lastConv = parseMetaField(text, "Last Updated By Conversation ID")
        var section = ""
        var currentEntry: ProjectConvEntry? = null
        val convHeaderRegex = Regex("""^### \[conv:([^\]]+)]\s*(.*)$""")

        for (rawLine in text.lineSequence()) {
            val line = rawLine.trimEnd()
            when {
                line == "## Recent Project Files" -> {
                    section = "files"
                    currentEntry = null
                }
                line == "## Work By Conversation" -> {
                    section = "convs"
                    currentEntry = null
                }
                section == "files" && line.startsWith("- ") -> {
                    val f = line.removePrefix("- ").trim()
                    if (f.isNotBlank()) files.add(f)
                }
                section == "convs" -> {
                    val m = convHeaderRegex.matchEntire(line)
                    if (m != null) {
                        val cid = m.groupValues[1].trim()
                        val title = m.groupValues[2].trim().ifBlank { "Conversation" }
                        currentEntry = ProjectConvEntry(
                            convId = cid,
                            title = title,
                            cliSessionId = null,
                            updatedAtMs = 0L,
                            turnsCount = 1,
                            goal = "",
                            latestWork = "",
                            touchedFiles = emptyList(),
                            statusTag = "ACTIVE"
                        )
                        entries[cid] = currentEntry
                    } else if (currentEntry != null && line.startsWith("- ")) {
                        val body = line.removePrefix("- ")
                        when {
                            body.startsWith("Updated At: ") -> {
                                currentEntry.updatedAtMs = body.removePrefix("Updated At: ").substringBefore(" ").toLongOrNull() ?: 0L
                            }
                            body.startsWith("ACP Session ID: ") -> {
                                currentEntry.cliSessionId = body.removePrefix("ACP Session ID: ").trim().ifBlank { null }
                            }
                            body.startsWith("Turns: ") -> {
                                val tStr = body.removePrefix("Turns: ").substringBefore(" |").trim()
                                currentEntry.turnsCount = tStr.toIntOrNull() ?: 1
                                currentEntry.statusTag = body.substringAfter("Status: ", "ACTIVE").trim()
                            }
                            body.startsWith("Goal: ") -> currentEntry.goal = body.removePrefix("Goal: ").trim()
                            body.startsWith("Work Summary: ") -> currentEntry.latestWork = body.removePrefix("Work Summary: ").trim()
                            body.startsWith("Files: ") -> {
                                currentEntry.touchedFiles = body.removePrefix("Files: ").split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            }
                        }
                    }
                }
            }
        }
        return Triple(lastConv, files, entries)
    }

    private fun parseMetaField(text: String, key: String): String? {
        if (text.isBlank()) return null
        val prefix = "- $key: "
        for (line in text.lineSequence()) {
            if (line.startsWith(prefix)) {
                return line.removePrefix(prefix).trim().ifBlank { null }
            }
        }
        return null
    }

    private fun extractRecentConversationSlice(markdown: String, maxChars: Int): String {
        val marker = "## Recent Turns & Current State"
        val idx = markdown.indexOf(marker)
        if (idx >= 0) {
            val headerEnd = markdown.indexOf("\n\n").takeIf { it > 0 } ?: 0
            val header = markdown.substring(0, headerEnd)
            val tail = markdown.substring(idx)
            val combined = "$header\n\n$tail"
            return if (combined.length <= maxChars) combined else combined.take(maxChars)
        }
        return markdown.takeLast(maxChars)
    }

    private fun clampMemoryTailPreservingHeader(text: String, maxChars: Int): String {
        if (text.length <= maxChars) return text
        val recentIdx = text.indexOf("## Recent Turns & Current State")
        if (recentIdx > 0) {
            val headerEnd = text.indexOf("\n\n").takeIf { it > 0 } ?: 0
            val header = text.substring(0, headerEnd)
            val recent = text.substring(recentIdx)
            val combined = "$header\n\n$recent"
            if (combined.length <= maxChars) return combined
        }
        val head = text.take(maxChars / 4)
        val tail = text.takeLast((maxChars * 3 / 4) - 48)
        return "$head\n\n… [older turns compacted] …\n\n$tail"
    }

    private fun conversationMemoryFile(context: Context, convId: String): File {
        val safeConv = convId.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val dir = File(File(context.filesDir, DIR_ROOT), DIR_CONVERSATIONS).apply { mkdirs() }
        return File(dir, "$safeConv.md")
    }

    private fun projectMemoryFile(context: Context, projectKey: String): File {
        val dir = File(File(context.filesDir, DIR_ROOT), DIR_PROJECTS).apply { mkdirs() }
        return File(dir, "$projectKey.md")
    }

    private fun normalizeProjectPath(context: Context, projectPath: String?): String {
        val fallback = File(context.filesDir, "home").absolutePath
        val raw = projectPath?.trim().orEmpty().ifBlank { fallback }
        val normalized = runCatching { File(raw).canonicalPath }.getOrElse { File(raw).absolutePath }
        return normalized.trimEnd('/').ifBlank { "/" }
    }

    private fun projectKeyForPath(normalizedPath: String): String {
        val folderName = File(normalizedPath).name.replace(Regex("[^a-zA-Z0-9._-]"), "_").take(32).ifBlank { "workspace" }
        val digest = MessageDigest.getInstance("SHA-256").digest(normalizedPath.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }.take(12)
        return "${folderName}_$hex"
    }

    private fun writeAtomicText(target: File, content: String) {
        try {
            target.parentFile?.mkdirs()
            val tmp = File(target.parentFile, "${target.name}.tmp")
            tmp.writeText(content)
            if (!tmp.renameTo(target)) {
                target.writeText(content)
                tmp.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing ${target.name}: ${e.message}")
        }
    }

    private fun compactSingleLine(text: String, maxChars: Int): String {
        val flat = text.replace(Regex("\\s+"), " ").trim()
        return if (flat.length <= maxChars) flat else flat.take(maxChars - 1) + "…"
    }

    private fun compactHeadTail(text: String, maxChars: Int): String {
        val trimmed = text.trim()
        if (trimmed.length <= maxChars) return trimmed
        val head = trimmed.take((maxChars * 2) / 5)
        val tail = trimmed.takeLast(maxChars - head.length - 16)
        return "$head … $tail"
    }

    private fun formatUtcTimestamp(epochMs: Long): String {
        if (epochMs <= 0L) return "unknown"
        val sdf = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return sdf.format(Date(epochMs))
    }

    private fun formatDuration(ms: Long): String {
        val min = ms / 60_000L
        return when {
            min >= 60L -> "${min / 60L}h ${min % 60L}m"
            min >= 1L -> "${min}m"
            else -> "${(ms / 1000L).coerceAtLeast(1L)}s"
        }
    }
}
