package id.vern.antigravity.service

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.text.NumberFormat
import java.util.Locale

object CustomApiModelsService {
    const val CUSTOM_MODEL_PREFIX = "custom::"
    const val PROTOCOL_OPENAI = "openai"
    const val PROTOCOL_ANTHROPIC = "anthropic"

    const val DEFAULT_BASE_URL = "https://api.madeth.dev/v1"
    const val DEFAULT_PROTOCOL = PROTOCOL_OPENAI

    val DEFAULT_CUSTOM_MODELS = listOf(
        "claude-opus-5.5",
        "claude-sonnet-5.5",
        "claude-opus-5",
        "claude-sonnet-5",
        "ccmax-claude-opus-5.5",
        "claude-opus-4.8"
    )

    fun isCustomModelId(cliId: String?): Boolean =
        !cliId.isNullOrBlank() && cliId.startsWith(CUSTOM_MODEL_PREFIX)

    fun toCustomCliId(rawModelId: String): String =
        "$CUSTOM_MODEL_PREFIX${rawModelId.trim()}"

    fun rawModelId(cliId: String): String =
        cliId.removePrefix(CUSTOM_MODEL_PREFIX).trim()

    fun normalizeBaseUrl(raw: String): String {
        var clean = raw.trim().trimEnd('/')
        if (clean.isBlank()) return DEFAULT_BASE_URL
        if (!clean.startsWith("http://", ignoreCase = true) && !clean.startsWith("https://", ignoreCase = true)) {
            clean = "https://$clean"
        }
        val stripSuffixes = listOf("/chat/completions", "/messages", "/models")
        for (suffix in stripSuffixes) {
            if (clean.endsWith(suffix, ignoreCase = true)) {
                clean = clean.dropLast(suffix.length).trimEnd('/')
                break
            }
        }
        return try {
            val path = URI(clean).path?.trimEnd('/').orEmpty()
            if (path.isEmpty()) "$clean/v1" else clean
        } catch (_: Exception) {
            clean
        }
    }

    fun resolveModelsUrl(baseUrl: String): String =
        "${normalizeBaseUrl(baseUrl)}/models"

    fun resolveChatCompletionsUrl(baseUrl: String): String =
        "${normalizeBaseUrl(baseUrl)}/chat/completions"

    fun resolveAnthropicMessagesUrl(baseUrl: String): String =
        "${normalizeBaseUrl(baseUrl)}/messages"

    fun encodeModels(models: List<String>): String {
        val arr = JSONArray()
        models.map { it.trim() }.filter { it.isNotEmpty() }.distinct().forEach { arr.put(it) }
        return arr.toString()
    }

    fun decodeModels(raw: String?): List<String> {
        if (raw == null) return DEFAULT_CUSTOM_MODELS
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        return try {
            val arr = JSONArray(trimmed)
            buildList {
                for (i in 0 until arr.length()) {
                    val item = arr.optString(i).trim()
                    if (item.isNotEmpty() && !contains(item)) add(item)
                }
            }
        } catch (_: Exception) {
            trimmed.lines().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        }
    }

    suspend fun fetchModels(baseUrl: String, apiKey: String): Pair<List<String>, String?> = withContext(Dispatchers.IO) {
        val endpoint = resolveModelsUrl(baseUrl)
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                if (apiKey.isNotBlank()) {
                    setRequestProperty("Authorization", "Bearer ${apiKey.trim()}")
                    setRequestProperty("x-api-key", apiKey.trim())
                }
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
            val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
            if (code !in 200..299) {
                val errMsg = extractErrorMessage(body).ifBlank { "HTTP $code from $endpoint" }
                return@withContext Pair(emptyList(), errMsg)
            }
            val json = JSONObject(body)
            val arr = json.optJSONArray("data") ?: json.optJSONArray("models") ?: JSONArray()
            val out = mutableListOf<String>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i)
                val id = obj?.optString("id")?.ifBlank { obj.optString("name") }?.trim()
                    ?: arr.optString(i).trim()
                if (id.isNotEmpty() && id !in out) {
                    out.add(id)
                }
            }
            if (out.isEmpty()) {
                Pair(emptyList(), "No models returned by $endpoint")
            } else {
                Pair(out, null)
            }
        } catch (e: Exception) {
            Pair(emptyList(), e.message ?: "Failed to fetch models")
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun checkKeyQuota(baseUrl: String, apiKey: String): Pair<Boolean, String> = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isBlank()) return@withContext Pair(false, "API key is empty")
        val norm = normalizeBaseUrl(baseUrl)
        val encodedKey = URLEncoder.encode(cleanKey, "UTF-8")
        val origin = try {
            val u = URI(norm)
            val portPart = if (u.port > 0) ":${u.port}" else ""
            "${u.scheme}://${u.host}$portPart"
        } catch (_: Exception) {
            norm
        }
        val candidates = listOf(
            "$norm/api/checkkey?key=$encodedKey",
            "$origin/api/checkkey?key=$encodedKey"
        ).distinct()

        for (urlStr in candidates) {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 15_000
                    setRequestProperty("Accept", "application/json")
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else (conn.errorStream ?: conn.inputStream)
                val body = stream?.let { BufferedReader(InputStreamReader(it, Charsets.UTF_8)).use { r -> r.readText() } }.orEmpty()
                if (code == 404) continue
                if (code !in 200..299) {
                    val err = extractErrorMessage(body).ifBlank { "HTTP $code" }
                    return@withContext Pair(false, "Quota check failed: $err")
                }
                val json = JSONObject(body)
                if (!json.optBoolean("success", true)) {
                    val msg = json.optString("message").ifBlank { "Invalid or inactive API key" }
                    return@withContext Pair(false, msg)
                }
                val data = json.optJSONObject("data") ?: json
                val remaining = data.optLong("remainingTokens", json.optLong("remainingTokens", -1L))
                val total = data.optLong("totalTokens", json.optLong("totalTokens", -1L))
                val status = data.optString("status", json.optString("status", "active"))
                val expiresAt = data.optString("expiresAt", "")
                val pct = data.optString("usagePercentage", "")
                val nf = NumberFormat.getNumberInstance(Locale.US)
                val summary = buildString {
                    append("Status: ${status.uppercase(Locale.US)}")
                    if (remaining >= 0 && total > 0) {
                        append(" · Remaining: ${nf.format(remaining)} / ${nf.format(total)} tokens")
                    } else if (remaining >= 0) {
                        append(" · Remaining: ${nf.format(remaining)} tokens")
                    }
                    if (pct.isNotBlank()) append(" ($pct used)")
                    if (expiresAt.isNotBlank()) append(" · Expires: ${expiresAt.take(10)}")
                }
                return@withContext Pair(true, summary)
            } catch (e: Exception) {
                if (urlStr == candidates.last()) {
                    return@withContext Pair(false, e.message ?: "Quota check error")
                }
            } finally {
                conn?.disconnect()
            }
        }
        Pair(false, "Quota endpoint not supported by this Base URL")
    }

    fun extractErrorMessage(rawBody: String): String {
        val trimmed = rawBody.trim()
        if (trimmed.isEmpty()) return ""
        return try {
            val json = JSONObject(trimmed)
            val errObj = json.optJSONObject("error")
            errObj?.optString("message")?.takeIf { it.isNotBlank() }
                ?: json.optString("message").takeIf { it.isNotBlank() }
                ?: json.optString("detail").takeIf { it.isNotBlank() }
                ?: trimmed.take(300)
        } catch (_: Exception) {
            trimmed.take(300)
        }
    }
}
