package id.vern.antigravity.service

import android.content.Context
import id.vern.antigravity.data.CustomAgentItem
import id.vern.antigravity.data.HookRuleItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

object AgentAndHookConfigService {

    private fun getAgentDirs(context: Context): List<File> = listOf(
        File(context.filesDir, ".gemini/config/agents"),
        File(context.filesDir, "home/.gemini/config/agents")
    )

    private fun getHooksFiles(context: Context): List<File> = listOf(
        File(context.filesDir, ".gemini/config/hooks.json"),
        File(context.filesDir, "home/.gemini/config/hooks.json")
    )

    suspend fun loadCustomAgents(context: Context): List<CustomAgentItem> = withContext(Dispatchers.IO) {
        val seen = linkedMapOf<String, CustomAgentItem>()
        for (dir in getAgentDirs(context)) {
            if (!dir.exists() || !dir.isDirectory) continue
            dir.listFiles()?.filter { it.isFile && it.extension.equals("md", ignoreCase = true) }?.forEach { file ->
                val name = file.nameWithoutExtension
                if (!seen.containsKey(name)) {
                    val content = runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("")
                    val desc = extractFrontmatterDescription(content)
                        ?: content.lines().firstOrNull { it.isNotBlank() && !it.startsWith("---") && !it.startsWith("#") }?.trim()
                        ?: "Custom agent from ${file.name}"
                    seen[name] = CustomAgentItem(
                        name = name,
                        description = desc,
                        filePath = file.absolutePath,
                        body = content
                    )
                }
            }
        }
        seen.values.toList()
    }

    suspend fun saveCustomAgent(context: Context, name: String, description: String, instructions: String): Boolean = withContext(Dispatchers.IO) {
        val safeName = name.trim().lowercase().replace(Regex("[^a-z0-9_-]"), "-")
        if (safeName.isBlank()) return@withContext false
        val markdown = buildString {
            appendLine("---")
            appendLine("name: $safeName")
            if (description.isNotBlank()) {
                appendLine("description: ${description.trim()}")
            }
            appendLine("---")
            appendLine()
            append(instructions.trim())
            appendLine()
        }
        var savedAny = false
        for (dir in getAgentDirs(context)) {
            try {
                dir.mkdirs()
                val f = File(dir, "$safeName.md")
                f.writeText(markdown, Charsets.UTF_8)
                f.setReadable(true, false)
                savedAny = true
            } catch (_: Exception) {}
        }
        savedAny
    }

    suspend fun deleteCustomAgent(context: Context, name: String): Boolean = withContext(Dispatchers.IO) {
        var deleted = false
        for (dir in getAgentDirs(context)) {
            val f = File(dir, "$name.md")
            if (f.exists() && f.delete()) deleted = true
        }
        deleted
    }

    private fun extractFrontmatterDescription(md: String): String? {
        val lines = md.lines()
        if (lines.firstOrNull()?.trim() != "---") return null
        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            if (line == "---") break
            if (line.startsWith("description:", ignoreCase = true)) {
                return line.substringAfter(":").trim().trim('"', '\'')
            }
        }
        return null
    }

    suspend fun loadHooks(context: Context): Pair<List<HookRuleItem>, String> = withContext(Dispatchers.IO) {
        val file = getHooksFiles(context).firstOrNull { it.exists() && it.canRead() }
        val raw = if (file != null) runCatching { file.readText(Charsets.UTF_8) }.getOrDefault("{}") else "{}"
        val trimmed = raw.trim().ifBlank { "{}" }
        val list = mutableListOf<HookRuleItem>()
        try {
            val root = JSONObject(trimmed)
            val keys = root.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val obj = root.optJSONObject(key) ?: continue
                val enabled = obj.optBoolean("enabled", true)
                val eventTypes = listOf("SessionStart", "PreToolUse", "PostToolUse", "PreInvocation", "PostInvocation", "Stop")
                    .filter { obj.has(it) }
                list.add(
                    HookRuleItem(
                        name = key,
                        enabled = enabled,
                        events = eventTypes,
                        summary = if (eventTypes.isEmpty()) "Custom hook" else eventTypes.joinToString(", "),
                        rawJson = obj.toString(2)
                    )
                )
            }
        } catch (_: Exception) {}
        Pair(list, trimmed)
    }

    suspend fun saveRawHooks(context: Context, rawJson: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val formatted = JSONObject(rawJson).toString(2)
            for (target in getHooksFiles(context)) {
                try {
                    target.parentFile?.mkdirs()
                    target.writeText(formatted, Charsets.UTF_8)
                    target.setReadable(true, false)
                } catch (_: Exception) {}
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun toggleHookEnabled(context: Context, hookName: String, enabled: Boolean): Boolean = withContext(Dispatchers.IO) {
        val (_, raw) = loadHooks(context)
        try {
            val root = JSONObject(raw)
            val obj = root.optJSONObject(hookName) ?: return@withContext false
            obj.put("enabled", enabled)
            saveRawHooks(context, root.toString(2))
        } catch (_: Exception) {
            false
        }
    }

    suspend fun deleteHook(context: Context, hookName: String): Boolean = withContext(Dispatchers.IO) {
        val (_, raw) = loadHooks(context)
        try {
            val root = JSONObject(raw)
            root.remove(hookName)
            saveRawHooks(context, root.toString(2))
        } catch (_: Exception) {
            false
        }
    }
}
