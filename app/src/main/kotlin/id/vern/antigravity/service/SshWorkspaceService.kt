package id.vern.antigravity.service

import android.content.Context
import id.vern.antigravity.executor.EngineExecutor
import id.vern.antigravity.util.SecurePrefsHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class SshServerProfile(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val host: String,
    val port: Int = 22,
    val username: String,
    val remotePath: String = "~",
    val keyPath: String = "",
    val password: String = ""
)

/**
 * Manages saved SSH remote server profiles (with encrypted optional passwords)
 * and uses the Bionic Linux userspace ssh/scp tools to test, browse, sync,
 * and push files for remote workspaces on the phone.
 */
object SshWorkspaceService {

    private const val PREFS_NAME = "antigravity_ssh_profiles_v1"
    private const val KEY_PROFILES = "profiles_json"
    private const val KEY_ACTIVE_MIRROR_MAP = "mirror_map_json"

    private val mutableProfiles = MutableStateFlow<List<SshServerProfile>>(emptyList())
    val profiles: StateFlow<List<SshServerProfile>> = mutableProfiles.asStateFlow()

    fun loadProfiles(context: Context): List<SshServerProfile> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_PROFILES, "[]") ?: "[]"
        val list = mutableListOf<SshServerProfile>()
        runCatching {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val encPass = obj.optString("passwordEnc", "")
                val plainPass = if (encPass.isNotBlank()) SecurePrefsHelper.decrypt(encPass) else ""
                list.add(
                    SshServerProfile(
                        id = obj.optString("id", UUID.randomUUID().toString()),
                        label = obj.optString("label", obj.optString("host", "Remote")),
                        host = obj.optString("host", ""),
                        port = obj.optInt("port", 22).coerceIn(1, 65535),
                        username = obj.optString("username", "root"),
                        remotePath = obj.optString("remotePath", "~"),
                        keyPath = obj.optString("keyPath", ""),
                        password = plainPass
                    )
                )
            }
        }
        mutableProfiles.value = list
        return list
    }

    fun saveProfile(context: Context, profile: SshServerProfile) {
        val current = loadProfiles(context).toMutableList()
        val idx = current.indexOfFirst { it.id == profile.id }
        if (idx >= 0) current[idx] = profile else current.add(profile)
        persistProfiles(context, current)
    }

    fun deleteProfile(context: Context, profileId: String) {
        val current = loadProfiles(context).filterNot { it.id == profileId }
        persistProfiles(context, current)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val map = runCatching { JSONObject(prefs.getString(KEY_ACTIVE_MIRROR_MAP, "{}") ?: "{}") }.getOrNull() ?: return
        val staleKeys = mutableListOf<String>()
        val keys = map.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            if (map.optString(k) == profileId) staleKeys.add(k)
        }
        if (staleKeys.isNotEmpty()) {
            staleKeys.forEach { map.remove(it) }
            prefs.edit().putString(KEY_ACTIVE_MIRROR_MAP, map.toString()).apply()
        }
    }

    private fun persistProfiles(context: Context, list: List<SshServerProfile>) {
        mutableProfiles.value = list
        val arr = JSONArray()
        list.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("label", p.label)
                put("host", p.host)
                put("port", p.port)
                put("username", p.username)
                put("remotePath", p.remotePath)
                put("keyPath", p.keyPath)
                if (p.password.isNotBlank()) {
                    put("passwordEnc", SecurePrefsHelper.encrypt(p.password))
                }
            })
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PROFILES, arr.toString())
            .apply()
    }

    fun getLocalMirrorDir(context: Context, profile: SshServerProfile): File {
        val safeName = (profile.label.ifBlank { profile.host })
            .replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .take(36)
        return File(context.filesDir, "ssh_workspaces/${safeName}_${profile.id.take(6)}").apply { mkdirs() }
    }

    internal fun isSafeHostOrUser(value: String): Boolean {
        val t = value.trim()
        return t.isNotEmpty() && !t.startsWith("-") && t.none { it.isWhitespace() || it == '\u0000' }
    }

    fun buildSshCommand(profile: SshServerProfile, remoteCmd: String): String {
        val hostPart = "${shellQuote(profile.username)}@${shellQuote(profile.host)}"
        val keyArg = if (profile.keyPath.isNotBlank()) "-i ${shellQuote(profile.keyPath)} " else ""
        val batchOpt = if (profile.password.isBlank()) "-o BatchMode=yes " else ""
        val sshPrefix = if (profile.password.isNotBlank()) {
            "SSHPASS=${shellQuote(profile.password)} sshpass -e "
        } else {
            ""
        }
        return "${sshPrefix}ssh $batchOpt-o StrictHostKeyChecking=accept-new -o ConnectTimeout=10 -p ${profile.port} $keyArg-- $hostPart ${shellQuote(remoteCmd)}"
    }

    fun buildScpPullCommand(profile: SshServerProfile, localDestDir: File): String {
        val hostPart = "${shellQuote(profile.username)}@${shellQuote(profile.host)}"
        val keyArg = if (profile.keyPath.isNotBlank()) "-i ${shellQuote(profile.keyPath)} " else ""
        val batchOpt = if (profile.password.isBlank()) "-o BatchMode=yes " else ""
        val sshPrefix = if (profile.password.isNotBlank()) {
            "SSHPASS=${shellQuote(profile.password)} sshpass -e "
        } else {
            ""
        }
        val remoteTarget = "$hostPart:${shellQuoteRemotePath(profile.remotePath.trimEnd('/') + "/.")}"
        return "${sshPrefix}scp -r $batchOpt-o StrictHostKeyChecking=accept-new -o ConnectTimeout=12 -P ${profile.port} $keyArg$remoteTarget ${shellQuote(localDestDir.absolutePath)}"
    }

    suspend fun testConnection(context: Context, profile: SshServerProfile): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        if (!isSafeHostOrUser(profile.host) || !isSafeHostOrUser(profile.username)) {
            return@withContext Pair(false, "Invalid host or username.")
        }
        val out = StringBuilder()
        val cmd = buildSshCommand(profile, "uname -a && ls -la ${shellQuoteRemotePath(profile.remotePath)} | head -n 8")
        val exit = EngineExecutor.executeCommand(context, cmd) { line, _ ->
            out.appendLine(line)
        }
        val text = out.toString().trim()
        Pair(exit == 0, text.ifBlank { if (exit == 0) "Connected successfully" else "SSH failed (exit $exit). Check ssh/key or password." })
    }

    suspend fun listRemoteDirectory(context: Context, profile: SshServerProfile, remoteDir: String = profile.remotePath): Pair<Boolean, List<String>> = withContext(Dispatchers.IO) {
        val lines = mutableListOf<String>()
        val cmd = buildSshCommand(profile, "ls -1ap ${shellQuoteRemotePath(remoteDir)} | head -n 60")
        val exit = EngineExecutor.executeCommand(context, cmd) { line, _ ->
            if (line.isNotBlank()) lines.add(line.trim())
        }
        Pair(exit == 0, lines)
    }

    suspend fun syncRemoteWorkspaceToLocal(context: Context, profile: SshServerProfile): Triple<Boolean, File, String> = withContext(Dispatchers.IO) {
        val mirrorDir = getLocalMirrorDir(context, profile)
        val out = StringBuilder()
        val scpCmd = buildScpPullCommand(profile, mirrorDir)
        val exit = EngineExecutor.executeCommand(context, scpCmd) { line, _ ->
            if (line.isNotBlank()) out.appendLine(line)
        }
        if (exit == 0) {
            recordMirrorBinding(context, mirrorDir.absolutePath, profile.id)
        }
        Triple(
            exit == 0,
            mirrorDir,
            out.toString().trim().ifBlank { if (exit == 0) "Synced to ${mirrorDir.absolutePath}" else "Sync exited with $exit" }
        )
    }

    suspend fun pushMirrorFileIfBound(context: Context, localFile: File): Pair<Boolean, String>? = withContext(Dispatchers.IO) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val map = runCatching { JSONObject(prefs.getString(KEY_ACTIVE_MIRROR_MAP, "{}") ?: "{}") }.getOrNull() ?: return@withContext null
        val path = localFile.absolutePath
        var matchedMirrorRoot: String? = null
        var matchedProfileId: String? = null
        val keys = map.keys()
        while (keys.hasNext()) {
            val root = keys.next()
            if (path.startsWith("$root/")) {
                matchedMirrorRoot = root
                matchedProfileId = map.optString(root)
                break
            }
        }
        if (matchedMirrorRoot == null || matchedProfileId.isNullOrBlank()) return@withContext null
        val profile = loadProfiles(context).firstOrNull { it.id == matchedProfileId } ?: return@withContext null
        val rel = path.removePrefix(matchedMirrorRoot).trimStart('/')
        val remoteDest = profile.remotePath.trimEnd('/') + "/" + rel
        val hostPart = "${shellQuote(profile.username)}@${shellQuote(profile.host)}"
        val keyArg = if (profile.keyPath.isNotBlank()) "-i ${shellQuote(profile.keyPath)} " else ""
        val batchOpt = if (profile.password.isBlank()) "-o BatchMode=yes " else ""
        val sshPrefix = if (profile.password.isNotBlank()) "SSHPASS=${shellQuote(profile.password)} sshpass -e " else ""
        val cmd = "${sshPrefix}scp $batchOpt-o StrictHostKeyChecking=accept-new -P ${profile.port} $keyArg${shellQuote(localFile.absolutePath)} $hostPart:${shellQuoteRemotePath(remoteDest)}"
        val out = StringBuilder()
        val exit = EngineExecutor.executeCommand(context, cmd) { line, _ ->
            if (line.isNotBlank()) out.appendLine(line)
        }
        Pair(exit == 0, out.toString().trim().ifBlank { if (exit == 0) "Uploaded to $remoteDest" else "Upload failed ($exit)" })
    }

    private fun recordMirrorBinding(context: Context, mirrorRoot: String, profileId: String) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val obj = runCatching { JSONObject(prefs.getString(KEY_ACTIVE_MIRROR_MAP, "{}") ?: "{}") }.getOrDefault(JSONObject())
        obj.put(mirrorRoot, profileId)
        prefs.edit().putString(KEY_ACTIVE_MIRROR_MAP, obj.toString()).apply()
    }

    fun availableSshKeys(context: Context): List<File> {
        val sshDir = File(context.filesDir, "home/.ssh")
        if (!sshDir.exists() || !sshDir.isDirectory) return emptyList()
        return sshDir.listFiles()?.filter {
            it.isFile && !it.name.endsWith(".pub") && it.name != "known_hosts" && it.name != "config"
        }.orEmpty()
    }

    internal fun shellQuoteRemotePath(path: String): String {
        val trimmed = path.trim().ifEmpty { "~" }
        return when {
            trimmed == "~" -> "~"
            trimmed.startsWith("~/") -> "~/" + shellQuote(trimmed.removePrefix("~/"))
            else -> shellQuote(trimmed)
        }
    }

    private fun shellQuote(s: String): String = "'" + s.replace("'", "'\"'\"'") + "'"
}
