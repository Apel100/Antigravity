package id.vern.antigravity.util

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import id.vern.antigravity.R
import id.vern.antigravity.ui.MainActivity
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

class UpdateChecker(private val context: Context) {
    private val TAG = "UpdateChecker"

    companion object {
        const val OTA_NOTIFICATION_CHANNEL_ID = "ota_updates_channel"
        const val OTA_NOTIFICATION_ID = 1009
        const val GITHUB_OWNER = "Apel100"
        const val GITHUB_REPO = "Antigravity"

        private val SEMVER_TAG_REGEX = Regex("""^v?(\d+(?:\.\d+)+)(?:[-+].*)?$""", RegexOption.IGNORE_CASE)
        private val ATOM_ENTRY_REGEX = Regex("""<entry>([\s\S]*?)</entry>""")
        private val ATOM_LINK_TAG_REGEX = Regex("""href=["'][^"']*?/releases/tag/([^"'?#<]+)["']""")
        private val ATOM_ID_TAG_REGEX = Regex("""<id>[^<]*?/tag/([^<]+)</id>""")
        private val ATOM_CONTENT_REGEX = Regex("""<content[^>]*>([\s\S]*?)</content>""")

        fun isSemverTag(tag: String): Boolean = SEMVER_TAG_REGEX.matches(tag.trim())

        fun isNewerVersion(currentVersion: String, remoteVersion: String): Boolean {
            val cleanRemote = SEMVER_TAG_REGEX.find(remoteVersion.trim())?.groupValues?.getOrNull(1) ?: return false
            val cleanCurrent = SEMVER_TAG_REGEX.find(currentVersion.trim())?.groupValues?.getOrNull(1)
                ?: currentVersion.lowercase().replace("v", "").trim()
            val currentParts = cleanCurrent.split(".")
            val remoteParts = cleanRemote.split(".")
            val maxLength = maxOf(currentParts.size, remoteParts.size)
            for (i in 0 until maxLength) {
                val currentPart = currentParts.getOrNull(i)?.toIntOrNull() ?: 0
                val remotePart = remoteParts.getOrNull(i)?.toIntOrNull() ?: 0
                if (remotePart > currentPart) return true
                if (remotePart < currentPart) return false
            }
            return false
        }

        fun parseAtomLatestSemverRelease(atomXml: String): Pair<String, String>? {
            var bestTag: String? = null
            var bestBody = ""
            for (match in ATOM_ENTRY_REGEX.findAll(atomXml)) {
                val entryXml = match.groupValues[1]
                val tag = ATOM_LINK_TAG_REGEX.find(entryXml)?.groupValues?.getOrNull(1)
                    ?: ATOM_ID_TAG_REGEX.find(entryXml)?.groupValues?.getOrNull(1)
                    ?: continue
                if (!isSemverTag(tag)) continue
                if (bestTag == null || isNewerVersion(bestTag, tag)) {
                    bestTag = tag
                    val rawContent = ATOM_CONTENT_REGEX.find(entryXml)?.groupValues?.getOrNull(1).orEmpty()
                    bestBody = decodeHtmlSummary(rawContent)
                }
            }
            return bestTag?.let { Pair(it, bestBody) }
        }

        fun extractApkUrlFromExpandedAssets(html: String, owner: String, repo: String, tagName: String): Pair<String, String>? {
            val regex = Regex("""href=["'](/${Regex.escape(owner)}/${Regex.escape(repo)}/releases/download/[^"']+\.apk)["']""", RegexOption.IGNORE_CASE)
            val path = regex.find(html)?.groupValues?.getOrNull(1) ?: return null
            val fullUrl = "https://github.com$path"
            val fileName = path.substringAfterLast('/').ifBlank { "Antigravity-$tagName.apk" }
            return Pair(fullUrl, fileName)
        }

        private val SHA256_HEX_REGEX = Regex("""^[0-9a-fA-F]{64}$""")

        fun parseSha256Digest(raw: String?): String? {
            val cleaned = raw?.trim()?.removePrefix("sha256:")?.removePrefix("SHA256:")?.trim().orEmpty()
            return if (SHA256_HEX_REGEX.matches(cleaned)) cleaned.lowercase() else null
        }

        fun verifySha256(actualHex: String, expectedHex: String?): Boolean {
            val expected = parseSha256Digest(expectedHex) ?: return expectedHex.isNullOrBlank()
            return actualHex.equals(expected, ignoreCase = true)
        }

        fun computeFileSha256(file: File): String {
            val md = MessageDigest.getInstance("SHA-256")
            FileInputStream(file).use { input ->
                val buf = ByteArray(65536)
                var read: Int
                while (input.read(buf).also { read = it } != -1) {
                    md.update(buf, 0, read)
                }
            }
            return md.digest().joinToString("") { "%02x".format(it) }
        }

        fun describeDownloadError(reasonCode: Int): String = when (reasonCode) {
            DownloadManager.ERROR_CANNOT_RESUME -> "Download could not be resumed. Please try again."
            DownloadManager.ERROR_DEVICE_NOT_FOUND -> "Storage not found. Check device storage and retry."
            DownloadManager.ERROR_FILE_ALREADY_EXISTS -> "Update file already exists in Downloads."
            DownloadManager.ERROR_FILE_ERROR -> "Could not save the update file to storage."
            DownloadManager.ERROR_HTTP_DATA_ERROR -> "Network connection interrupted while downloading."
            DownloadManager.ERROR_INSUFFICIENT_SPACE -> "Not enough free storage space to download the update."
            DownloadManager.ERROR_TOO_MANY_REDIRECTS -> "Download server redirected too many times."
            DownloadManager.ERROR_UNHANDLED_HTTP_CODE -> "Server returned an unexpected HTTP response."
            in 400..599 -> "Server error (HTTP $reasonCode) while downloading update."
            else -> "Update download failed (code $reasonCode). Check your internet connection."
        }

        private fun decodeHtmlSummary(encoded: String): String {
            val unescaped = encoded
                .replace("&lt;", "<")
                .replace("&gt;", ">")
                .replace("&amp;", "&")
                .replace("&quot;", "\"")
                .replace("&#39;", "'")
            return unescaped
                .replace(Regex("</?(?:li|p|br|h[1-6]|tr)[^>]*>", RegexOption.IGNORE_CASE), "\n")
                .replace(Regex("<[^>]+>"), "")
                .replace(Regex("\n{3,}"), "\n\n")
                .trim()
        }
    }

    sealed class OtaCheckOutcome {
        data class Available(val info: UpdateInfo) : OtaCheckOutcome()
        object UpToDate : OtaCheckOutcome()
        data class Error(val message: String, val isRateLimited: Boolean = false) : OtaCheckOutcome()
    }

    private fun fetchGitHubApi(apiUrl: String): Pair<Int, String?> {
        return NetworkDownloader.httpGetString(
            url = apiUrl,
            headers = mapOf("Accept" to "application/vnd.github.v3+json"),
            userAgent = "Antigravity-OTA-Checker",
            connectTimeout = 15000,
            readTimeout = 15000
        )
    }

    suspend fun checkForUpdates(
        currentVersion: String,
        isManualCheck: Boolean = false
    ): UpdateInfo? {
        return when (val outcome = checkForUpdatesDetailed(currentVersion)) {
            is OtaCheckOutcome.Available -> outcome.info
            else -> null
        }
    }

    suspend fun checkForUpdatesDetailed(
        currentVersion: String
    ): OtaCheckOutcome = withContext(Dispatchers.IO) {
        val owner = GITHUB_OWNER
        val repo = GITHUB_REPO

        var foundReleaseObj: JSONObject? = null
        var sawRateLimit = false
        var lastHttpCode = -1

        val latestUrl = "https://api.github.com/repos/$owner/$repo/releases/latest"
        val (codeLatest, bodyLatest) = fetchGitHubApi(latestUrl)
        lastHttpCode = codeLatest
        if (codeLatest == 403) sawRateLimit = true

        if (codeLatest == HttpURLConnection.HTTP_OK && !bodyLatest.isNullOrBlank()) {
            try {
                val obj = JSONObject(bodyLatest)
                if (isSemverTag(obj.optString("tag_name", ""))) {
                    foundReleaseObj = obj
                }
            } catch (e: Exception) {
                Log.w(TAG, "Parse error for latest release: ${e.localizedMessage}")
            }
        }

        if (foundReleaseObj == null) {
            val listUrl = "https://api.github.com/repos/$owner/$repo/releases?per_page=8"
            val (codeList, bodyList) = fetchGitHubApi(listUrl)
            lastHttpCode = codeList
            if (codeList == 403) sawRateLimit = true
            if (codeList == HttpURLConnection.HTTP_OK && !bodyList.isNullOrBlank()) {
                try {
                    val array = JSONArray(bodyList)
                    for (i in 0 until array.length()) {
                        val r = array.getJSONObject(i)
                        if (!r.optBoolean("draft", false) && isSemverTag(r.optString("tag_name", ""))) {
                            foundReleaseObj = r
                            break
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Parse error for releases list: ${e.localizedMessage}")
                }
            }
        }

        if (foundReleaseObj != null) {
            try {
                val tagName = foundReleaseObj.getString("tag_name")
                val body = foundReleaseObj.optString("body", "")
                val assets = foundReleaseObj.optJSONArray("assets") ?: JSONArray()

                var downloadUrl = ""
                var originalFileName = ""
                var expectedSha256: String? = null

                for (i in 0 until assets.length()) {
                    val asset = assets.getJSONObject(i)
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        val browserDownloadUrl = asset.optString("browser_download_url")
                        if (browserDownloadUrl.isNotBlank()) {
                            downloadUrl = browserDownloadUrl
                            originalFileName = File(name).name
                            expectedSha256 = parseSha256Digest(asset.optString("digest", ""))
                            break
                        }
                    }
                }

                if (downloadUrl.isNotBlank()) {
                    if (!isNewerVersion(currentVersion, tagName)) {
                        return@withContext OtaCheckOutcome.UpToDate
                    }
                    val finalFileName = originalFileName.ifBlank {
                        downloadUrl.substringAfterLast("/").substringBefore("?").ifBlank { "antigravity-update-$tagName.apk" }
                    }
                    val updateInfo = UpdateInfo(
                        version = tagName,
                        changelog = body,
                        downloadUrl = downloadUrl,
                        fileName = finalFileName,
                        expectedSha256 = expectedSha256
                    )
                    showUpdateNotification(updateInfo)
                    return@withContext OtaCheckOutcome.Available(updateInfo)
                }
            } catch (e: Exception) {
                Log.e(TAG, "OTA check parse error", e)
            }
        }

        // Fallback via public GitHub Atom feed & expanded_assets HTML (not subject to 60/hr API rate limit)
        val atomUrl = "https://github.com/$owner/$repo/releases.atom"
        val (atomCode, atomBody) = NetworkDownloader.httpGetString(
            url = atomUrl,
            headers = mapOf("Accept" to "application/atom+xml, application/xml, text/xml"),
            userAgent = "Antigravity-OTA-Checker",
            connectTimeout = 15000,
            readTimeout = 15000
        )
        if (atomCode == HttpURLConnection.HTTP_OK && !atomBody.isNullOrBlank()) {
            val webMeta = parseAtomLatestSemverRelease(atomBody)
            if (webMeta != null) {
                val (tagName, changelog) = webMeta
                if (!isNewerVersion(currentVersion, tagName)) {
                    return@withContext OtaCheckOutcome.UpToDate
                }
                val assetsHtmlUrl = "https://github.com/$owner/$repo/releases/expanded_assets/$tagName"
                val (assetsCode, assetsHtml) = NetworkDownloader.httpGetString(
                    url = assetsHtmlUrl,
                    userAgent = "Antigravity-OTA-Checker",
                    connectTimeout = 15000,
                    readTimeout = 15000
                )
                val resolvedApk = if (assetsCode == HttpURLConnection.HTTP_OK && !assetsHtml.isNullOrBlank()) {
                    extractApkUrlFromExpandedAssets(assetsHtml, owner, repo, tagName)
                } else null
                val dlUrl = resolvedApk?.first ?: "https://github.com/$owner/$repo/releases/download/$tagName/Antigravity-$tagName.apk"
                val fileName = resolvedApk?.second ?: "Antigravity-$tagName.apk"
                val updateInfo = UpdateInfo(
                    version = tagName,
                    changelog = changelog,
                    downloadUrl = dlUrl,
                    fileName = fileName
                )
                showUpdateNotification(updateInfo)
                return@withContext OtaCheckOutcome.Available(updateInfo)
            }
        }

        val errMsg = if (sawRateLimit) {
            "GitHub API rate limit exceeded (HTTP 403) and web fallback unavailable (HTTP $atomCode)."
        } else {
            "Unable to reach GitHub releases (API $lastHttpCode / Web $atomCode)."
        }
        return@withContext OtaCheckOutcome.Error(errMsg, isRateLimited = sawRateLimit)
    }

    fun showUpdateNotification(updateInfo: UpdateInfo, force: Boolean = false) {
        try {
            val prefs = context.getSharedPreferences("antigravity_ota_prefs", Context.MODE_PRIVATE)
            val lastNotifiedVersion = prefs.getString("last_notified_ota_version", "") ?: ""
            if (!force && lastNotifiedVersion == updateInfo.version) {
                return
            }

            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channelName = context.getString(R.string.ota_notification_channel_name)
                val channelDesc = context.getString(R.string.ota_notification_channel_desc)
                val channel = NotificationChannel(OTA_NOTIFICATION_CHANNEL_ID, channelName, NotificationManager.IMPORTANCE_HIGH).apply {
                    description = channelDesc
                    enableLights(true)
                    enableVibration(true)
                }
                notificationManager.createNotificationChannel(channel)
            }

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                OTA_NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
            )

            val title = context.getString(R.string.ota_notification_title, updateInfo.version)
            val content = context.getString(R.string.ota_notification_desc, updateInfo.version)

            val bigText = buildString {
                append(content)
                if (updateInfo.changelog.isNotBlank()) {
                    append("\n\n")
                    append(updateInfo.changelog.take(300))
                }
            }

            val notification = NotificationCompat.Builder(context, OTA_NOTIFICATION_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification)
                .setContentTitle(title)
                .setContentText(content)
                .setStyle(NotificationCompat.BigTextStyle().bigText(bigText))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setCategory(NotificationCompat.CATEGORY_STATUS)
                .setAutoCancel(true)
                .setContentIntent(pendingIntent)
                .build()

            notificationManager.notify(OTA_NOTIFICATION_ID, notification)
            prefs.edit().putString("last_notified_ota_version", updateInfo.version).apply()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to post OTA update notification", e)
        }
    }

    fun startDownload(info: UpdateInfo): Long {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val effectiveUrl = info.downloadUrl
        val rawFileName = if (info.fileName.isNotBlank()) {
            info.fileName
        } else {
            effectiveUrl.substringAfterLast("/").substringBefore("?").ifBlank { "antigravity-update-${info.version}.apk" }
        }
        val safeBase = File(rawFileName).name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
            .ifBlank { "antigravity-update-${info.version}.apk" }
        val targetFileName = if (safeBase.endsWith(".apk", ignoreCase = true)) safeBase else "$safeBase.apk"

        val downloadDir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
        if (downloadDir != null) {
            val existingFile = File(downloadDir, targetFileName)
            if (existingFile.exists()) {
                try { existingFile.delete() } catch (e: Exception) {}
            }
        }

        val request = DownloadManager.Request(Uri.parse(effectiveUrl)).apply {
            setTitle(context.getString(R.string.ota_download_title, targetFileName))
            setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, targetFileName)
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setMimeType("application/vnd.android.package-archive")
        }
        return dm.enqueue(request)
    }

    fun installApk(downloadId: Long, expectedSha256: String? = null): Boolean {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!context.packageManager.canRequestPackageInstalls()) {
                    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:${context.packageName}")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    context.startActivity(intent)
                    return false
                }
            }

            val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            var contentUri: Uri? = null
            var resolvedFile: File? = null

            try {
                val query = DownloadManager.Query().setFilterById(downloadId)
                var localUriString: String? = null
                dm.query(query)?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val localUriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                        if (localUriIdx >= 0) {
                            localUriString = cursor.getString(localUriIdx)
                        }
                    }
                }

                if (!localUriString.isNullOrBlank()) {
                    val file = if (localUriString.startsWith("file://")) {
                        File(Uri.parse(localUriString).path ?: "")
                    } else {
                        File(localUriString)
                    }
                    if (file.exists() && file.length() > 0) {
                        resolvedFile = file
                        contentUri = FileProvider.getUriForFile(
                            context,
                            "${context.packageName}.fileprovider",
                            file
                        )
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Failed resolving FileProvider URI: ${e.message}")
            }

            if (!expectedSha256.isNullOrBlank()) {
                val fileToCheck = resolvedFile
                if (fileToCheck == null) {
                    Log.e(TAG, "APK integrity verification failed: downloaded file path unavailable")
                    android.widget.Toast.makeText(
                        context,
                        "Update verification failed: downloaded file not found.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return false
                }
                val actualHash = computeFileSha256(fileToCheck)
                if (!verifySha256(actualHash, expectedSha256)) {
                    Log.e(TAG, "APK SHA-256 mismatch! Expected=$expectedSha256 actual=$actualHash")
                    runCatching { fileToCheck.delete() }
                    android.widget.Toast.makeText(
                        context,
                        "Update file verification failed (checksum mismatch). Please download again.",
                        android.widget.Toast.LENGTH_LONG
                    ).show()
                    return false
                }
            }

            if (contentUri == null) {
                contentUri = dm.getUriForDownloadedFile(downloadId)
            }

            if (contentUri == null) {
                return false
            }

            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(installIntent)
            return true
        } catch (e: Exception) {
            Log.e(TAG, "OTA install error: ${e.localizedMessage}", e)
            return false
        }
    }

    suspend fun trackDownloadProgress(
        downloadId: Long,
        expectedSha256: String? = null,
        onState: (AppUpdateState) -> Unit
    ) {
        val dm = context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        var downloading = true
        while (downloading) {
            val cursor = dm.query(DownloadManager.Query().setFilterById(downloadId))
            if (cursor == null) {
                onState(AppUpdateState.Error("Download manager unavailable."))
                downloading = false
            } else {
                cursor.use { c ->
                    if (!c.moveToFirst()) {
                        onState(AppUpdateState.Error("Download was cancelled or removed."))
                        downloading = false
                    } else {
                        val statusIdx = c.getColumnIndex(DownloadManager.COLUMN_STATUS)
                        val status = if (statusIdx >= 0) c.getInt(statusIdx) else DownloadManager.STATUS_FAILED
                        when (status) {
                            DownloadManager.STATUS_SUCCESSFUL -> {
                                onState(AppUpdateState.ReadyToInstall(downloadId, expectedSha256))
                                downloading = false
                            }
                            DownloadManager.STATUS_FAILED -> {
                                val reasonIdx = c.getColumnIndex(DownloadManager.COLUMN_REASON)
                                val reason = if (reasonIdx >= 0) c.getInt(reasonIdx) else DownloadManager.ERROR_UNKNOWN
                                onState(AppUpdateState.Error(describeDownloadError(reason)))
                                downloading = false
                            }
                            else -> {
                                val dlIdx = c.getColumnIndex(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR)
                                val totIdx = c.getColumnIndex(DownloadManager.COLUMN_TOTAL_SIZE_BYTES)
                                val downloaded = if (dlIdx >= 0) c.getLong(dlIdx) else 0L
                                val total = if (totIdx >= 0) c.getLong(totIdx) else 0L
                                if (total > 0) {
                                    val progress = ((downloaded * 100L) / total).toInt().coerceIn(0, 100)
                                    onState(AppUpdateState.Downloading(progress))
                                }
                            }
                        }
                    }
                }
            }
            if (downloading) {
                delay(300)
            }
        }
    }

    data class UpdateInfo(
        val version: String,
        val changelog: String,
        val downloadUrl: String,
        val fileName: String = "",
        val expectedSha256: String? = null
    )
}

sealed class AppUpdateState {
    object Idle : AppUpdateState()
    data class Available(val info: UpdateChecker.UpdateInfo) : AppUpdateState()
    data class Downloading(val progress: Int) : AppUpdateState()
    data class ReadyToInstall(val downloadId: Long, val expectedSha256: String? = null) : AppUpdateState()
    data class Error(val message: String) : AppUpdateState()
}

typealias OtaState = AppUpdateState
