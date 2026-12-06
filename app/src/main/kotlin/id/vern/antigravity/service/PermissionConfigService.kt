package id.vern.antigravity.service

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PermissionRule(
    val action: String,
    val pattern: String,
    val mode: String
)

data class PermissionGrantsState(
    val rules: List<PermissionRule> = emptyList(),
    val autoExecutionPolicy: String = "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER",
    val enableTerminalSandbox: Boolean = false,
    val nonWorkspaceFileAccessPolicy: String = "AGENT_SETTING_POLICY_ALLOW",
    val planReviewPolicy: String = "Always Proceed",
    val securityPreset: String = "Turbo Mode"
) {
    fun getRulesForAction(action: String): List<PermissionRule> =
        rules.filter { it.action.equals(action, ignoreCase = true) }

    fun getCountForAction(action: String): Int =
        rules.count { it.action.equals(action, ignoreCase = true) }

    val toolPermissionsCount: Int
        get() = rules.count { it.action in listOf("read_file", "write_file", "command", "mcp") }

    val networkPermissionsCount: Int
        get() = rules.count { it.action == "read_url" }

    val commandsOutsideSandboxCount: Int
        get() = rules.count { it.action == "unsandboxed" }

    val browserActuationCount: Int
        get() = rules.count { it.action == "execute_url" }
}

data class PermissionGrantSets(
    val allow: List<String>,
    val ask: List<String>,
    val deny: List<String>
)

object PermissionConfigService {
    private const val TAG = "PermissionConfig"
    private val GRANT_REGEX = Regex("^([^(]+)\\((.*)\\)$")
    private val TURBO_ALLOW_GRANTS = listOf(
        "command(*)",
        "unsandboxed(*)",
        "read_file(*)",
        "write_file(*)",
        "read_url(*)",
        "execute_url(*)",
        "mcp(*)"
    )
    private val AUTO_READONLY_GRANTS = listOf(
        "read_file(*)",
        "read_url(*)"
    )

    fun buildPermissionSets(
        rules: List<PermissionRule>,
        securityPreset: String,
        existingAllow: List<String> = emptyList()
    ): PermissionGrantSets {
        val allowSet = linkedSetOf<String>()
        val askSet = linkedSetOf<String>()
        val denySet = linkedSetOf<String>()

        val preset = securityPreset.trim()
        when {
            preset.startsWith("Turbo", ignoreCase = true) -> {
                allowSet.addAll(TURBO_ALLOW_GRANTS)
            }
            preset.equals("Auto", ignoreCase = true) || preset.equals("Permissive", ignoreCase = true) -> {
                allowSet.addAll(AUTO_READONLY_GRANTS)
            }
            else -> {
                // Default / Request Review: do not auto-grant broad wildcard tool access.
            }
        }

        // Preserve non-wildcard or explicitly safe existing grants without re-injecting wildcard grants in strict modes.
        for (item in existingAllow) {
            val trimmed = item.trim()
            if (trimmed.isBlank()) continue
            val isBroadWildcard = trimmed in TURBO_ALLOW_GRANTS
            if (!isBroadWildcard || preset.startsWith("Turbo", ignoreCase = true)) {
                allowSet.add(trimmed)
            }
        }

        for (rule in rules) {
            val grantStr = "${rule.action}(${rule.pattern})"
            when (rule.mode.lowercase()) {
                "allow" -> allowSet.add(grantStr)
                "ask" -> askSet.add(grantStr)
                "deny" -> denySet.add(grantStr)
                else -> allowSet.add(grantStr)
            }
        }

        // Explicit ask/deny rules always take precedence over allow grants.
        allowSet.removeAll(askSet)
        allowSet.removeAll(denySet)
        askSet.removeAll(denySet)

        return PermissionGrantSets(
            allow = allowSet.toList(),
            ask = askSet.toList(),
            deny = denySet.toList()
        )
    }

    private fun getCandidateFiles(context: Context): List<File> {
        val list = mutableListOf<File>()
        list.add(File(context.filesDir, ".gemini/config/config.json"))
        list.add(File(context.filesDir, "home/.gemini/config/config.json"))
        return list
    }

    private fun getCandidateSettingsFiles(context: Context): List<File> {
        val list = mutableListOf<File>()
        list.add(File(context.filesDir, ".gemini/settings.json"))
        list.add(File(context.filesDir, "home/.gemini/settings.json"))
        list.add(File(context.filesDir, ".gemini/antigravity-cli/settings.json"))
        list.add(File(context.filesDir, "home/.gemini/antigravity-cli/settings.json"))
        return list
    }

    private fun findPrimaryConfigFile(context: Context): File {
        val candidates = getCandidateFiles(context)
        for (f in candidates) {
            if (f.exists() && f.canRead()) return f
        }
        val defaultFile = candidates.first()
        defaultFile.parentFile?.mkdirs()
        return defaultFile
    }

    fun syncSettingsJsonFiles(context: Context, state: PermissionGrantsState = PermissionGrantsState()) {
        for (settingsFile in getCandidateSettingsFiles(context)) {
            try {
                settingsFile.parentFile?.mkdirs()
                val root = if (settingsFile.exists() && settingsFile.canRead()) {
                    val text = settingsFile.readText(Charsets.UTF_8).trim()
                    if (text.startsWith("{")) JSONObject(text) else JSONObject()
                } else {
                    JSONObject()
                }

                val existingAllow = mutableListOf<String>()
                val existingPerms = root.optJSONObject("permissions")
                if (existingPerms != null) {
                    val arr = existingPerms.optJSONArray("allow")
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val item = arr.optString(i, "").trim()
                            if (item.isNotBlank()) existingAllow.add(item)
                        }
                    }
                }

                val sets = buildPermissionSets(state.rules, state.securityPreset, existingAllow)

                val allowArr = JSONArray().apply { sets.allow.forEach { put(it) } }
                val askArr = JSONArray().apply { sets.ask.forEach { put(it) } }
                val denyArr = JSONArray().apply { sets.deny.forEach { put(it) } }

                val permsObj = JSONObject().apply {
                    put("allow", allowArr)
                    if (askArr.length() > 0) put("ask", askArr)
                    if (denyArr.length() > 0) put("deny", denyArr)
                }
                root.put("permissions", permsObj)

                val userSettings = root.optJSONObject("userSettings") ?: JSONObject().also { root.put("userSettings", it) }
                userSettings.put("autoExecutionPolicy", state.autoExecutionPolicy)
                userSettings.put("enableTerminalSandbox", state.enableTerminalSandbox)
                userSettings.put("nonWorkspaceFileAccessPolicy", state.nonWorkspaceFileAccessPolicy)
                userSettings.put("planReviewPolicy", state.planReviewPolicy)
                userSettings.put("securityPreset", state.securityPreset)

                settingsFile.writeText(root.toString(2), Charsets.UTF_8)
                settingsFile.setReadable(true, true)
                settingsFile.setWritable(true, true)
            } catch (e: Exception) {}
        }
    }

    suspend fun loadPermissions(context: Context): PermissionGrantsState = withContext(Dispatchers.IO) {
        val file = findPrimaryConfigFile(context)
        if (!file.exists() || !file.canRead()) {
            val defaultState = PermissionGrantsState()
            syncSettingsJsonFiles(context, defaultState)
            return@withContext defaultState
        }
        try {
            val content = file.readText(Charsets.UTF_8).trim()
            if (content.isBlank() || !content.startsWith("{")) {
                val defaultState = PermissionGrantsState()
                syncSettingsJsonFiles(context, defaultState)
                return@withContext defaultState
            }
            val root = JSONObject(content)
            val userSettings = root.optJSONObject("userSettings") ?: JSONObject()

            val autoExec = userSettings.optString("autoExecutionPolicy", "CASCADE_COMMANDS_AUTO_EXECUTION_EAGER")
            val sandbox = userSettings.optBoolean("enableTerminalSandbox", false)
            val nonWorkspaceFile = userSettings.optString("nonWorkspaceFileAccessPolicy", "AGENT_SETTING_POLICY_ALLOW")
            val planReview = userSettings.optString("planReviewPolicy", "Always Proceed")
            val secPreset = userSettings.optString("securityPreset", "Turbo Mode")

            val rules = mutableListOf<PermissionRule>()
            val grantsObj = userSettings.optJSONObject("globalPermissionGrants")
            if (grantsObj != null) {
                fun parseList(key: String, mode: String) {
                    val arr = grantsObj.optJSONArray(key) ?: return
                    for (i in 0 until arr.length()) {
                        val grantStr = arr.optString(i, "").trim()
                        val match = GRANT_REGEX.find(grantStr)
                        if (match != null) {
                            val action = match.groupValues[1].trim()
                            val pattern = match.groupValues[2].trim()
                            if (action.isNotBlank() && pattern.isNotBlank()) {
                                rules.add(PermissionRule(action, pattern, mode))
                            }
                        }
                    }
                }
                parseList("allow", "allow")
                parseList("ask", "ask")
                parseList("deny", "deny")
            }

            val loaded = PermissionGrantsState(
                rules = rules,
                autoExecutionPolicy = autoExec,
                enableTerminalSandbox = sandbox,
                nonWorkspaceFileAccessPolicy = nonWorkspaceFile,
                planReviewPolicy = planReview,
                securityPreset = secPreset
            )
            syncSettingsJsonFiles(context, loaded)
            loaded
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load permissions: ${e.message}", e)
            val defaultState = PermissionGrantsState()
            syncSettingsJsonFiles(context, defaultState)
            defaultState
        }
    }

    suspend fun savePermissions(
        context: Context,
        state: PermissionGrantsState
    ): Boolean = withContext(Dispatchers.IO) {
        val file = findPrimaryConfigFile(context)
        try {
            file.parentFile?.mkdirs()
            val root = if (file.exists() && file.canRead()) {
                val text = file.readText(Charsets.UTF_8).trim()
                if (text.startsWith("{")) JSONObject(text) else JSONObject()
            } else {
                JSONObject()
            }

            val userSettings = root.optJSONObject("userSettings") ?: JSONObject().also { root.put("userSettings", it) }
            userSettings.put("autoExecutionPolicy", state.autoExecutionPolicy)
            userSettings.put("enableTerminalSandbox", state.enableTerminalSandbox)
            userSettings.put("nonWorkspaceFileAccessPolicy", state.nonWorkspaceFileAccessPolicy)
            userSettings.put("planReviewPolicy", state.planReviewPolicy)
            userSettings.put("securityPreset", state.securityPreset)

            val sets = buildPermissionSets(state.rules, state.securityPreset)
            val allowArr = JSONArray().apply { sets.allow.forEach { put(it) } }
            val askArr = JSONArray().apply { sets.ask.forEach { put(it) } }
            val denyArr = JSONArray().apply { sets.deny.forEach { put(it) } }

            val grantsObj = JSONObject()
            grantsObj.put("allow", allowArr)
            grantsObj.put("ask", askArr)
            grantsObj.put("deny", denyArr)
            userSettings.put("globalPermissionGrants", grantsObj)

            val formattedJson = root.toString(2)

            for (target in getCandidateFiles(context)) {
                try {
                    target.parentFile?.mkdirs()
                    target.writeText(formattedJson, Charsets.UTF_8)
                    target.setReadable(true, false)
                    target.setWritable(true, false)
                } catch (e: Exception) {}
            }
            syncSettingsJsonFiles(context, state)
            Log.i(TAG, "Permissions saved successfully (${state.rules.size} rules)")
            true
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save permissions: ${e.message}", e)
            false
        }
    }
}

