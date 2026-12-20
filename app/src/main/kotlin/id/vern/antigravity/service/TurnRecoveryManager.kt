package id.vern.antigravity.service

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import id.vern.antigravity.util.AppLogger
import id.vern.antigravity.viewmodel.AntigravityViewModel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class RecoveryRecord(
    val convId: String,
    val cliSessionId: String? = null,
    val startedAtMs: Long = System.currentTimeMillis(),
    val updatedAtMs: Long = System.currentTimeMillis(),
    val autoResumeCount: Int = 0,
    val isShellCommand: Boolean = false,
    val promptPreview: String = ""
)

/**
 * Tracks active non-shell agent turns atomically on disk so unexpected OS process kills
 * (LMK/OOM/OEM background killer) can auto-resume cleanly via CoreServerService or UI boot,
 * and records historical Android ApplicationExitInfo diagnostics.
 */
object TurnRecoveryManager {

    private const val TAG = "TurnRecovery"
    private const val RECOVERY_FILE_NAME = "active_turn_recovery.json"
    private const val EXIT_LOG_FILE_NAME = "last_exit_reasons.log"
    private const val KEY_LAST_LOGGED_EXIT_TS = "ag_last_logged_exit_ts"
    private const val KEY_LAST_EXIT_SUMMARY = "ag_last_exit_summary"

    const val MAX_AUTO_RESUME_ATTEMPTS = 3
    const val MAX_RECOVERY_AGE_MS = 2 * 60 * 60 * 1000L
    const val STABLE_RUN_RESET_MS = 5 * 60 * 1000L

    private val lock = Any()

    internal fun isEligibleForRecovery(
        record: RecoveryRecord,
        nowMs: Long,
        isExecuting: Boolean,
        maxAttempts: Int = MAX_AUTO_RESUME_ATTEMPTS,
        maxAgeMs: Long = MAX_RECOVERY_AGE_MS
    ): Boolean {
        if (record.convId.isBlank() || record.isShellCommand || isExecuting) return false
        if (record.autoResumeCount >= maxAttempts) return false
        val ageMs = nowMs - record.updatedAtMs
        return ageMs in -60_000L..maxAgeMs
    }

    internal fun exitReasonName(reason: Int): String = when (reason) {
        ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF"
        ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED"
        ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY"
        ApplicationExitInfo.REASON_CRASH -> "CRASH"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE"
        ApplicationExitInfo.REASON_ANR -> "ANR"
        ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INIT_FAILURE"
        ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE"
        ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE"
        ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED"
        ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED"
        ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED"
        ApplicationExitInfo.REASON_OTHER -> "OTHER"
        else -> "UNKNOWN($reason)"
    }

    internal fun formatExitReasonLine(
        reason: Int,
        status: Int,
        pssKb: Long,
        rssKb: Long,
        timestampMs: Long,
        description: String?
    ): String {
        val ts = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date(timestampMs))
        val pssMb = pssKb / 1024L
        val rssMb = rssKb / 1024L
        val desc = description?.trim()?.takeIf { it.isNotEmpty() } ?: "none"
        return "[$ts] reason=${exitReasonName(reason)} status=$status pss=${pssMb}MB rss=${rssMb}MB desc=$desc"
    }

    fun isAutoResumeEnabled(context: Context): Boolean {
        val prefs = context.getSharedPreferences(AntigravityViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getBoolean(AntigravityViewModel.KEY_AUTO_RESUME_INTERRUPTED, true)
    }

    fun recordProcessExitReasons(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
            val reasons = am.getHistoricalProcessExitReasons(context.packageName, 0, 5)
            if (reasons.isEmpty()) return

            val prefs = context.getSharedPreferences(AntigravityViewModel.PREFS_NAME, Context.MODE_PRIVATE)
            val lastSeenTs = prefs.getLong(KEY_LAST_LOGGED_EXIT_TS, 0L)
            val newestFirst = reasons.sortedByDescending { it.timestamp }
            val latest = newestFirst.firstOrNull() ?: return

            if (latest.timestamp <= lastSeenTs) return

            val newLines = newestFirst
                .filter { it.timestamp > lastSeenTs }
                .sortedBy { it.timestamp }
                .map { info ->
                    val line = formatExitReasonLine(
                        reason = info.reason,
                        status = info.status,
                        pssKb = info.pss,
                        rssKb = info.rss,
                        timestampMs = info.timestamp,
                        description = info.description
                    )
                    AppLogger.log("SystemExit", line, isError = info.reason != ApplicationExitInfo.REASON_EXIT_SELF)
                    line
                }

            val latestSummary = formatExitReasonLine(
                reason = latest.reason,
                status = latest.status,
                pssKb = latest.pss,
                rssKb = latest.rss,
                timestampMs = latest.timestamp,
                description = latest.description
            )
            prefs.edit()
                .putLong(KEY_LAST_LOGGED_EXIT_TS, latest.timestamp)
                .putString(KEY_LAST_EXIT_SUMMARY, latestSummary)
                .apply()

            if (newLines.isNotEmpty()) {
                val logFile = File(context.filesDir, EXIT_LOG_FILE_NAME)
                val existing = if (logFile.exists()) logFile.readLines().takeLast(20) else emptyList()
                logFile.writeText((existing + newLines).joinToString("\n") + "\n")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading process exit reasons: ${e.message}")
        }
    }

    fun getLastExitSummary(context: Context): String? {
        val prefs = context.getSharedPreferences(AntigravityViewModel.PREFS_NAME, Context.MODE_PRIVATE)
        return prefs.getString(KEY_LAST_EXIT_SUMMARY, null)?.takeIf { it.isNotBlank() }
    }

    fun markTurnStarted(
        context: Context,
        convId: String,
        cliSessionId: String?,
        isShellCommand: Boolean,
        promptPreview: String,
        initialAttempts: Int = 0
    ) {
        if (isShellCommand || convId.isBlank()) return
        synchronized(lock) {
            val map = loadMapLocked(context).toMutableMap()
            val now = System.currentTimeMillis()
            val existing = map[convId]
            val resolvedAttempts = if (initialAttempts > 0) initialAttempts else (existing?.autoResumeCount ?: 0)
            map[convId] = RecoveryRecord(
                convId = convId,
                cliSessionId = cliSessionId ?: existing?.cliSessionId,
                startedAtMs = now,
                updatedAtMs = now,
                autoResumeCount = resolvedAttempts,
                isShellCommand = false,
                promptPreview = promptPreview.take(120)
            )
            saveMapLocked(context, map)
        }
    }

    fun updateTurnProgress(
        context: Context,
        convId: String,
        cliSessionId: String?,
        resetAttemptsIfStableMs: Long = STABLE_RUN_RESET_MS
    ) {
        if (convId.isBlank()) return
        synchronized(lock) {
            val map = loadMapLocked(context).toMutableMap()
            val existing = map[convId] ?: return
            val now = System.currentTimeMillis()
            val updatedAttempts = if (now - existing.startedAtMs >= resetAttemptsIfStableMs) {
                0
            } else {
                existing.autoResumeCount
            }
            val resolvedSession = cliSessionId?.takeIf { it.isNotBlank() } ?: existing.cliSessionId
            if (resolvedSession == existing.cliSessionId &&
                updatedAttempts == existing.autoResumeCount &&
                (now - existing.updatedAtMs) < 15_000L
            ) {
                return
            }
            map[convId] = existing.copy(
                cliSessionId = resolvedSession,
                updatedAtMs = now,
                autoResumeCount = updatedAttempts
            )
            saveMapLocked(context, map)
        }
    }

    fun clearTurn(context: Context, convId: String?) {
        if (convId.isNullOrBlank()) return
        synchronized(lock) {
            val map = loadMapLocked(context).toMutableMap()
            if (map.remove(convId) != null) {
                saveMapLocked(context, map)
            }
        }
    }

    fun clearAll(context: Context) {
        synchronized(lock) {
            saveMapLocked(context, emptyMap())
        }
    }

    fun claimRecoverableTurns(
        context: Context,
        isExecuting: (String) -> Boolean
    ): List<RecoveryRecord> {
        if (!isAutoResumeEnabled(context)) return emptyList()
        synchronized(lock) {
            val map = loadMapLocked(context).toMutableMap()
            if (map.isEmpty()) return emptyList()
            val now = System.currentTimeMillis()
            val claimed = mutableListOf<RecoveryRecord>()
            var changed = false

            val keys = map.keys.toList()
            for (convId in keys) {
                val rec = map[convId] ?: continue
                if (now - rec.updatedAtMs > MAX_RECOVERY_AGE_MS || rec.autoResumeCount >= MAX_AUTO_RESUME_ATTEMPTS) {
                    map.remove(convId)
                    changed = true
                    continue
                }
                if (isEligibleForRecovery(rec, now, isExecuting(convId))) {
                    val bumped = rec.copy(
                        autoResumeCount = rec.autoResumeCount + 1,
                        startedAtMs = now,
                        updatedAtMs = now
                    )
                    map[convId] = bumped
                    claimed.add(bumped)
                    changed = true
                }
            }
            if (changed) {
                saveMapLocked(context, map)
            }
            return claimed
        }
    }

    private fun loadMapLocked(context: Context): Map<String, RecoveryRecord> {
        val file = File(context.filesDir, RECOVERY_FILE_NAME)
        if (!file.exists()) return emptyMap()
        return try {
            val arr = JSONArray(file.readText(Charsets.UTF_8))
            val result = linkedMapOf<String, RecoveryRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val convId = obj.optString("convId").trim()
                if (convId.isEmpty()) continue
                result[convId] = RecoveryRecord(
                    convId = convId,
                    cliSessionId = obj.optString("cliSessionId").ifBlank { null },
                    startedAtMs = obj.optLong("startedAtMs", 0L),
                    updatedAtMs = obj.optLong("updatedAtMs", 0L),
                    autoResumeCount = obj.optInt("autoResumeCount", 0),
                    isShellCommand = obj.optBoolean("isShellCommand", false),
                    promptPreview = obj.optString("promptPreview", "")
                )
            }
            result
        } catch (e: Exception) {
            Log.w(TAG, "Failed reading recovery file: ${e.message}")
            emptyMap()
        }
    }

    private fun saveMapLocked(context: Context, map: Map<String, RecoveryRecord>) {
        val file = File(context.filesDir, RECOVERY_FILE_NAME)
        val tmpFile = File(context.filesDir, "$RECOVERY_FILE_NAME.tmp")
        try {
            if (map.isEmpty()) {
                file.delete()
                tmpFile.delete()
                return
            }
            val arr = JSONArray()
            for (rec in map.values) {
                arr.put(JSONObject().apply {
                    put("convId", rec.convId)
                    if (rec.cliSessionId != null) put("cliSessionId", rec.cliSessionId)
                    put("startedAtMs", rec.startedAtMs)
                    put("updatedAtMs", rec.updatedAtMs)
                    put("autoResumeCount", rec.autoResumeCount)
                    put("isShellCommand", rec.isShellCommand)
                    put("promptPreview", rec.promptPreview)
                })
            }
            tmpFile.writeText(arr.toString(), Charsets.UTF_8)
            if (!tmpFile.renameTo(file)) {
                file.writeText(arr.toString(), Charsets.UTF_8)
                tmpFile.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed writing recovery file: ${e.message}")
        }
    }
}
