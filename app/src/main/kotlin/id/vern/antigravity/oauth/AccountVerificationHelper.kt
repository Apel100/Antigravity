package id.vern.antigravity.oauth

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import id.vern.antigravity.data.ChatMessage
import id.vern.antigravity.data.MessageRole
import id.vern.antigravity.data.MessageStatus
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Extracts, validates, targets, and launches Google account verification URLs
 * returned on HTTP 403 PERMISSION_DENIED (reason: VALIDATION_REQUIRED).
 */
object AccountVerificationHelper {

    private const val ACCOUNTS_GOOGLE_HOST = "accounts.google.com"
    private const val MAX_SCAN_LOG_FILES = 12
    private const val EXTRA_CUSTOM_TABS_SESSION = "android.support.customtabs.extra.SESSION"

    private val VALIDATION_URL_KEY_REGEX = Regex(
        """"(?:validation_url|validationUrl)"\s*:\s*"(https://accounts\.google\.com/[^"\s\\]+)"""
    )
    private val HELP_LINK_URL_REGEX = Regex(
        """"url"\s*:\s*"(https://accounts\.google\.com/[^"\s\\]*signin/continue[^"\s\\]*)""""
    )
    private val SIGNIN_CONTINUE_URL_REGEX = Regex(
        """https://accounts\.google\.com/[^\s"'<>\\]*signin/continue[^\s"'<>\\]*"""
    )
    private val AUTHUSER_EMPTY_PARAM_REGEX = Regex(
        """([?&])authuser(?:=(?=&|#|$)|(?=&|#|$))"""
    )

    fun isVerificationRequiredError(
        output: String,
        diagnosticPayload: String = "",
        exitCode: Int = 0,
        hasToolSteps: Boolean = false
    ): Boolean {
        val trimmedOut = output.trim()
        val combined = if (diagnosticPayload.isBlank()) trimmedOut else "$diagnosticPayload\n$trimmedOut"
        if (combined.isBlank()) return false

        val strippedExact = trimmedOut.removePrefix("⚠️").removePrefix("⚠").trim()
        if (strippedExact.equals("Verification Required", ignoreCase = true) ||
            strippedExact.equals("Verify your account to continue.", ignoreCase = true) ||
            strippedExact.equals("Verify your account to continue", ignoreCase = true)
        ) {
            return true
        }

        if (diagnosticPayload.contains("VALIDATION_REQUIRED", ignoreCase = true)) {
            return true
        }
        if (diagnosticPayload.contains("Verify your account to continue", ignoreCase = true) &&
            (diagnosticPayload.contains("403") ||
                diagnosticPayload.contains("PERMISSION_DENIED", ignoreCase = true) ||
                diagnosticPayload.contains("validation_url", ignoreCase = true) ||
                exitCode != 0)
        ) {
            return true
        }

        val isShortOrFailed = exitCode != 0 || (!hasToolSteps && trimmedOut.length < 1000)
        if (!isShortOrFailed) return false

        if (trimmedOut.contains("VALIDATION_REQUIRED", ignoreCase = true)) return true
        if (trimmedOut.contains("Verify your account to continue", ignoreCase = true)) return true
        if ((trimmedOut.contains("403") || trimmedOut.contains("PERMISSION_DENIED", ignoreCase = true)) &&
            (trimmedOut.contains("Verification Required", ignoreCase = true) ||
                trimmedOut.contains("validation_url", ignoreCase = true))
        ) {
            return true
        }
        return false
    }

    fun isVerificationBubble(message: ChatMessage): Boolean {
        if (message.role != MessageRole.ASSISTANT) return false
        if (!message.verificationUrl.isNullOrBlank()) return true
        val trimmed = message.content.trim()
        if (message.status == MessageStatus.ERROR &&
            isVerificationRequiredError(output = trimmed, exitCode = 1)
        ) {
            return true
        }
        val stripped = trimmed.removePrefix("⚠️").removePrefix("⚠").trim()
        return stripped.equals("Verification Required", ignoreCase = true) ||
            stripped.equals("Verify your account to continue.", ignoreCase = true) ||
            stripped.equals("Verify your account to continue", ignoreCase = true)
    }

    fun isValidAccountsGoogleUrl(rawUrl: String?, requireSignInContinue: Boolean = false): Boolean {
        val candidate = rawUrl?.trim()?.takeIf { it.isNotEmpty() } ?: return false
        return try {
            val uri = URI(candidate)
            val scheme = uri.scheme?.lowercase()
            val host = uri.host?.lowercase()
            val path = uri.path.orEmpty()
            if (scheme != "https" || host != ACCOUNTS_GOOGLE_HOST) return false
            if (!uri.userInfo.isNullOrBlank()) return false
            if (path.startsWith("/o/oauth2/", ignoreCase = true)) return false
            if (requireSignInContinue && !path.contains("signin/continue", ignoreCase = true)) {
                return false
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    internal fun normalizeEscapedUrlText(raw: String): String {
        return raw
            .replace("\\u0026", "&")
            .replace("\\u003d", "=")
            .replace("\\u003D", "=")
            .replace("\\/", "/")
    }

    fun extractValidationUrlFromPayload(rawText: String?): String? {
        if (rawText.isNullOrBlank()) return null

        // 1. Try structured JSON extraction across any JSON objects present in rawText
        var searchFrom = 0
        while (searchFrom < rawText.length) {
            val braceIdx = rawText.indexOf('{', searchFrom)
            if (braceIdx < 0) break
            val parsedObj = try {
                JSONTokener(rawText.substring(braceIdx)).nextValue() as? JSONObject
            } catch (_: Exception) {
                null
            }
            if (parsedObj != null) {
                extractFromJsonObject(parsedObj)?.let { return it }
            }
            searchFrom = braceIdx + 1
        }

        // 2. Regex fallback (handles multiline/truncated JSON or plain text error messages)
        val normalized = normalizeEscapedUrlText(rawText)
        VALIDATION_URL_KEY_REGEX.findAll(normalized).lastOrNull()?.groupValues?.getOrNull(1)
            ?.takeIf { isValidAccountsGoogleUrl(it) }
            ?.let { return it }

        HELP_LINK_URL_REGEX.findAll(normalized).lastOrNull()?.groupValues?.getOrNull(1)
            ?.takeIf { isValidAccountsGoogleUrl(it, requireSignInContinue = true) }
            ?.let { return it }

        SIGNIN_CONTINUE_URL_REGEX.findAll(normalized).lastOrNull()?.value
            ?.trimEnd('.', ',', ';', ')', ']')
            ?.takeIf { isValidAccountsGoogleUrl(it, requireSignInContinue = true) }
            ?.let { return it }

        return null
    }

    private fun extractFromJsonObject(obj: JSONObject, depth: Int = 0): String? {
        if (depth > 8) return null

        val directValidationUrl = obj.optString("validation_url")
            .ifBlank { obj.optString("validationUrl") }
            .trim()
        if (isValidAccountsGoogleUrl(directValidationUrl)) {
            return directValidationUrl
        }

        obj.optJSONObject("metadata")?.let { meta ->
            extractFromJsonObject(meta, depth + 1)?.let { return it }
        }
        obj.optJSONObject("error")?.let { err ->
            extractFromJsonObject(err, depth + 1)?.let { return it }
        }
        obj.optJSONObject("data")?.let { data ->
            extractFromJsonObject(data, depth + 1)?.let { return it }
        }
        obj.optJSONObject("result")?.let { res ->
            extractFromJsonObject(res, depth + 1)?.let { return it }
        }

        obj.optJSONArray("details")?.let { details ->
            extractFromDetailsArray(details, depth + 1)?.let { return it }
        }
        obj.optJSONArray("links")?.let { links ->
            extractFromLinksArray(links)?.let { return it }
        }

        // Handle stringified nested JSON or raw URL inside message/data string fields
        for (key in listOf("data", "message", "detail", "response")) {
            val strVal = obj.optString(key).trim()
            if (strVal.isNotEmpty() && (
                strVal.contains("validation_url") ||
                    strVal.contains("validationUrl") ||
                    strVal.contains("signin/continue")
                )
            ) {
                extractValidationUrlFromPayload(strVal)?.let { return it }
            }
        }

        return null
    }

    private fun extractFromDetailsArray(details: JSONArray, depth: Int): String? {
        // Prefer ErrorInfo.metadata.validation_url first, then google.rpc.Help links
        for (i in 0 until details.length()) {
            val item = details.optJSONObject(i) ?: continue
            val type = item.optString("@type")
            val reason = item.optString("reason")
            if (reason.equals("VALIDATION_REQUIRED", ignoreCase = true) ||
                type.endsWith("ErrorInfo", ignoreCase = true)
            ) {
                extractFromJsonObject(item, depth + 1)?.let { return it }
            }
        }
        for (i in 0 until details.length()) {
            val item = details.optJSONObject(i) ?: continue
            extractFromJsonObject(item, depth + 1)?.let { return it }
        }
        return null
    }

    private fun extractFromLinksArray(links: JSONArray): String? {
        var fallbackAccountsUrl: String? = null
        for (i in 0 until links.length()) {
            val linkObj = links.optJSONObject(i) ?: continue
            val candidate = linkObj.optString("url").trim()
            if (isValidAccountsGoogleUrl(candidate, requireSignInContinue = true)) {
                return candidate
            }
            if (fallbackAccountsUrl == null && isValidAccountsGoogleUrl(candidate)) {
                fallbackAccountsUrl = candidate
            }
        }
        return fallbackAccountsUrl
    }

    fun extractLatestValidationUrlFromLogs(context: Context): String? {
        val filesDir = context.filesDir
        val homeDir = File(filesDir, "home")
        val candidateDirs = linkedSetOf<File>()
        candidateDirs.add(File(homeDir, ".gemini/antigravity-cli/log"))
        candidateDirs.add(File(filesDir, ".gemini/antigravity-cli/log"))
        System.getenv("ANTIGRAVITY_APP_DATA_DIR")
            ?.takeIf { it.isNotBlank() }
            ?.let { candidateDirs.add(File(it, "log")) }
        System.getenv("HOME")
            ?.takeIf { it.isNotBlank() }
            ?.let { candidateDirs.add(File(it, ".gemini/antigravity-cli/log")) }

        return extractLatestValidationUrlFromLogDirs(candidateDirs.toList())
    }

    fun extractLatestValidationUrlFromLogDir(logDir: File): String? {
        return extractLatestValidationUrlFromLogDirs(listOf(logDir))
    }

    private fun extractLatestValidationUrlFromLogDirs(logDirs: List<File>): String? {
        val seenPaths = hashSetOf<String>()
        val candidateLogs = mutableListOf<File>()

        for (dir in logDirs) {
            if (!dir.exists() || !dir.isDirectory) continue
            val canonicalDir = runCatching { dir.canonicalPath }.getOrDefault(dir.absolutePath)
            if (!seenPaths.add(canonicalDir)) continue
            val files = dir.listFiles { file ->
                file.isFile && file.length() > 0L && file.name.endsWith(".log") &&
                    (file.name.startsWith("cli-") || file.name.startsWith("acp-server-"))
            } ?: continue
            candidateLogs.addAll(files)
        }

        if (candidateLogs.isEmpty()) return null

        val sorted = candidateLogs.sortedWith(
            compareByDescending<File> { it.lastModified() }
                .thenByDescending { if (it.name.startsWith("cli-")) 1 else 0 }
                .thenByDescending { it.name }
        )

        for (logFile in sorted.take(MAX_SCAN_LOG_FILES)) {
            extractLatestValidationUrlFromLogFile(logFile)?.let { return it }
        }
        return null
    }

    internal fun extractLatestValidationUrlFromLogFile(file: File): String? {
        return try {
            var latestUrl: String? = null
            file.bufferedReader(StandardCharsets.UTF_8).useLines { lines ->
                lines.forEach { rawLine ->
                    if (!rawLine.contains("signin/continue") && !rawLine.contains("validation_url")) {
                        return@forEach
                    }
                    val line = normalizeEscapedUrlText(rawLine)
                    VALIDATION_URL_KEY_REGEX.findAll(line).forEach { m ->
                        val url = m.groupValues[1]
                        if (isValidAccountsGoogleUrl(url, requireSignInContinue = true)) {
                            latestUrl = url
                        }
                    }
                    SIGNIN_CONTINUE_URL_REGEX.findAll(line).forEach { m ->
                        val url = m.value.trimEnd('.', ',', ';', ')', ']')
                        if (isValidAccountsGoogleUrl(url, requireSignInContinue = true)) {
                            latestUrl = url
                        }
                    }
                }
            }
            latestUrl
        } catch (_: Exception) {
            null
        }
    }

    fun applyAuthUserHint(url: String, signedInEmail: String?): String {
        val email = signedInEmail?.trim()?.takeIf { it.isNotEmpty() } ?: return url
        val encodedEmail = try {
            URLEncoder.encode(email, StandardCharsets.UTF_8.name())
        } catch (_: Exception) {
            return url
        }
        val match = AUTHUSER_EMPTY_PARAM_REGEX.find(url)
        if (match != null) {
            return url.replaceRange(match.range, "${match.groupValues[1]}authuser=$encodedEmail")
        }
        if (Regex("""[?&]authuser=[^&#]+""").containsMatchIn(url)) {
            return url
        }
        val hashIdx = url.indexOf('#')
        val base = if (hashIdx >= 0) url.substring(0, hashIdx) else url
        val fragment = if (hashIdx >= 0) url.substring(hashIdx) else ""
        val sep = if (base.contains('?')) "&" else "?"
        return "${base}${sep}authuser=$encodedEmail$fragment"
    }

    fun resolveSignedInEmail(context: Context, stateEmail: String? = null): String? {
        stateEmail?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        OAuthManager.getUserEmail(context)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        val prefs = context.getSharedPreferences(OAuthManager.PREFS_NAME, Context.MODE_PRIVATE)
        prefs.getString(OAuthManager.KEY_USER_EMAIL, null)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }
        return AccountManager.getActiveAccount(context)?.email?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun resolveVerificationUrl(
        context: Context,
        payloadText: String?,
        signedInEmail: String? = null
    ): String? {
        val rawUrl = extractValidationUrlFromPayload(payloadText)
            ?: extractLatestValidationUrlFromLogs(context)
            ?: return null
        val email = resolveSignedInEmail(context, signedInEmail)
        return applyAuthUserHint(rawUrl, email)
    }

    fun openVerificationUrl(context: Context, rawUrl: String): Boolean {
        val sanitized = rawUrl.trim()
        if (!isValidAccountsGoogleUrl(sanitized)) return false
        val uri = Uri.parse(sanitized)
        val activity = findActivity(context)

        val customTabIntent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            putExtras(Bundle().apply {
                putBinder(EXTRA_CUSTOM_TABS_SESSION, null)
            })
            if (activity == null) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }

        return try {
            (activity ?: context).startActivity(customTabIntent)
            true
        } catch (_: Exception) {
            try {
                val fallbackIntent = Intent(Intent.ACTION_VIEW, uri).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallbackIntent)
                true
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun findActivity(context: Context): Activity? {
        var current: Context? = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
