package id.vern.antigravity.service

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

data class ParsedTokenUsage(
    val inputTokens: Int,
    val outputTokens: Int,
    val cachedTokens: Int = 0,
    val totalTokens: Int = inputTokens + outputTokens
)

data class SessionTokenStats(
    val totalInputTokens: Long = 0L,
    val totalOutputTokens: Long = 0L,
    val totalCachedTokens: Long = 0L,
    val lastTurnTokens: Int = 0,
    val turnCount: Int = 0,
    val source: String = "idle"
) {
    val grandTotalTokens: Long get() = totalInputTokens + totalOutputTokens
}

/**
 * Tracks real API/ACP token usage across turns and parses usage payloads from
 * Gemini, OpenAI, Anthropic, and Antigravity ACP responses.
 */
object TokenUsageTracker {
    private const val PREFS_NAME = "antigravity_prefs"
    private const val KEY_SESSION_TOKEN_STATS = "ag_real_token_usage_v1"

    private val perConversation = ConcurrentHashMap<String, SessionTokenStats>()
    private val mutableGlobalStats = MutableStateFlow(SessionTokenStats())
    val globalStats: StateFlow<SessionTokenStats> = mutableGlobalStats.asStateFlow()

    fun loadSaved(context: Context) {
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_SESSION_TOKEN_STATS, null) ?: return
            val obj = JSONObject(raw)
            mutableGlobalStats.value = SessionTokenStats(
                totalInputTokens = obj.optLong("input", 0L),
                totalOutputTokens = obj.optLong("output", 0L),
                totalCachedTokens = obj.optLong("cached", 0L),
                lastTurnTokens = obj.optInt("lastTurn", 0),
                turnCount = obj.optInt("turns", 0),
                source = obj.optString("source", "saved")
            )
        }
    }

    fun recordTurnUsage(
        context: Context?,
        conversationId: String,
        usage: ParsedTokenUsage,
        source: String
    ) {
        if (usage.inputTokens <= 0 && usage.outputTokens <= 0 && usage.totalTokens <= 0) return
        val inTok = usage.inputTokens.coerceAtLeast(0)
        val outTok = usage.outputTokens.coerceAtLeast(0)
        val cachedTok = usage.cachedTokens.coerceAtLeast(0)
        val turnTot = (if (inTok + outTok > 0) inTok + outTok else usage.totalTokens).coerceAtLeast(0)

        perConversation.compute(conversationId) { _, cur ->
            val prev = cur ?: SessionTokenStats()
            prev.copy(
                totalInputTokens = prev.totalInputTokens + inTok,
                totalOutputTokens = prev.totalOutputTokens + outTok,
                totalCachedTokens = prev.totalCachedTokens + cachedTok,
                lastTurnTokens = turnTot,
                turnCount = prev.turnCount + 1,
                source = source
            )
        }

        val updated = mutableGlobalStats.updateAndGet { prevGlobal ->
            prevGlobal.copy(
                totalInputTokens = prevGlobal.totalInputTokens + inTok,
                totalOutputTokens = prevGlobal.totalOutputTokens + outTok,
                totalCachedTokens = prevGlobal.totalCachedTokens + cachedTok,
                lastTurnTokens = turnTot,
                turnCount = prevGlobal.turnCount + 1,
                source = source
            )
        }

        if (context != null) {
            runCatching {
                val obj = JSONObject().apply {
                    put("input", updated.totalInputTokens)
                    put("output", updated.totalOutputTokens)
                    put("cached", updated.totalCachedTokens)
                    put("lastTurn", updated.lastTurnTokens)
                    put("turns", updated.turnCount)
                    put("source", updated.source)
                }
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_SESSION_TOKEN_STATS, obj.toString())
                    .apply()
            }
        }
    }

    fun getConversationStats(conversationId: String): SessionTokenStats =
        perConversation[conversationId] ?: SessionTokenStats()

    fun reset(context: Context? = null) {
        perConversation.clear()
        mutableGlobalStats.value = SessionTokenStats()
        if (context != null) {
            runCatching {
                context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_SESSION_TOKEN_STATS)
                    .apply()
            }
        }
    }

    fun parseUsageJson(obj: JSONObject?): ParsedTokenUsage? {
        if (obj == null) return null
        val usageNode = obj.optJSONObject("usage")
            ?: obj.optJSONObject("usageMetadata")
            ?: obj.optJSONObject("tokenUsage")
            ?: obj.optJSONObject("stats")?.optJSONObject("tokens")
            ?: obj.optJSONObject("result")?.optJSONObject("usage")
            ?: obj

        val input = firstPositiveInt(
            usageNode,
            "prompt_tokens",
            "input_tokens",
            "promptTokenCount",
            "inputTokens",
            "input"
        )
        val output = firstPositiveInt(
            usageNode,
            "completion_tokens",
            "output_tokens",
            "candidatesTokenCount",
            "outputTokens",
            "output"
        )
        val cached = firstPositiveInt(
            usageNode,
            "cached_tokens",
            "cache_read_input_tokens",
            "cachedContentTokenCount",
            "cachedTokens",
            "cached"
        )
        val total = firstPositiveInt(
            usageNode,
            "total_tokens",
            "totalTokenCount",
            "totalTokens"
        )
        if (input == 0 && output == 0 && total == 0) return null
        val resolvedTotal = if (total > 0) total else (input + output)
        return ParsedTokenUsage(
            inputTokens = input,
            outputTokens = output,
            cachedTokens = cached,
            totalTokens = resolvedTotal
        )
    }

    private fun firstPositiveInt(obj: JSONObject, vararg keys: String): Int {
        for (k in keys) {
            if (obj.has(k) && !obj.isNull(k)) {
                val v = obj.optInt(k, -1)
                if (v > 0) return v
            }
        }
        return 0
    }
}
