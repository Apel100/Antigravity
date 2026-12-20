package id.vern.antigravity.util

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.core.content.FileProvider
import id.vern.antigravity.R
import id.vern.antigravity.provider.AntigravityDocumentsProvider
import java.io.File
import java.util.Locale

object ExternalFileOpener {

    private val MIME_OVERRIDES: Map<String, String> = mapOf(
        // Spreadsheets
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xls" to "application/vnd.ms-excel",
        "xlsm" to "application/vnd.ms-excel.sheet.macroEnabled.12",
        "xlsb" to "application/vnd.ms-excel.sheet.binary.macroEnabled.12",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "csv" to "text/csv",
        // Documents & Presentations
        "pdf" to "application/pdf",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "doc" to "application/msword",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "ppt" to "application/vnd.ms-powerpoint",
        "odt" to "application/vnd.oasis.opendocument.text",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "rtf" to "application/rtf",
        "epub" to "application/epub+zip",
        // Images
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "gif" to "image/gif",
        "webp" to "image/webp",
        "bmp" to "image/bmp",
        "svg" to "image/svg+xml",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "ico" to "image/x-icon",
        // Video
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "mov" to "video/quicktime",
        "avi" to "video/x-msvideo",
        "3gp" to "video/3gpp",
        // Audio
        "mp3" to "audio/mpeg",
        "wav" to "audio/wav",
        "ogg" to "audio/ogg",
        "m4a" to "audio/mp4",
        "flac" to "audio/flac",
        "aac" to "audio/aac",
        // Archives & Packages
        "zip" to "application/zip",
        "rar" to "application/vnd.rar",
        "7z" to "application/x-7z-compressed",
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "apk" to "application/vnd.android.package-archive",
        // Text & Web
        "txt" to "text/plain",
        "log" to "text/plain",
        "md" to "text/plain",
        "markdown" to "text/plain",
        "html" to "text/html",
        "htm" to "text/html",
        "json" to "application/json",
        "xml" to "application/xml",
        "yaml" to "text/plain",
        "yml" to "text/plain"
    )

    private val EXTERNAL_BINARY_EXTENSIONS: Set<String> = setOf(
        "xlsx", "xls", "xlsm", "xlsb", "ods",
        "docx", "doc", "pptx", "ppt", "odt", "odp", "epub", "rtf",
        "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "ico",
        "mp4", "m4v", "mkv", "webm", "mov", "avi", "3gp",
        "mp3", "wav", "ogg", "m4a", "flac", "aac",
        "zip", "rar", "7z", "apk"
    )

    fun isExternalBinaryFile(file: File): Boolean {
        val ext = file.extension.lowercase(Locale.ROOT)
        return ext in EXTERNAL_BINARY_EXTENSIONS
    }

    fun resolveMimeType(fileName: String, fallbackMime: String? = null): String {
        val ext = fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)
        if (ext.isNotEmpty()) {
            MIME_OVERRIDES[ext]?.let { return it }
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)?.let {
                if (it.isNotBlank()) return it
            }
        }
        if (!fallbackMime.isNullOrBlank() && fallbackMime != "application/octet-stream") {
            return fallbackMime
        }
        return "*/*"
    }

    private val SECONDARY_STORAGE_REGEX = Regex("""^/storage/([0-9A-Fa-f]{4}-[0-9A-Fa-f]{4})(?:/(.*))?$""")

    fun openUrlOrFile(context: Context, rawUrl: String): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false

        // Handle local file:// URIs or absolute filesystem paths
        if (trimmed.startsWith("file://", ignoreCase = true) || trimmed.startsWith("/")) {
            val file = resolveLocalFile(trimmed)
            if (file != null && file.exists()) {
                return if (file.isDirectory) openContainingFolder(context, file) else openFile(context, file)
            }
            Toast.makeText(context, context.getString(R.string.file_opener_not_found, file?.name ?: trimmed), Toast.LENGTH_SHORT).show()
            return false
        }

        // Handle content:// URIs
        if (trimmed.startsWith("content://", ignoreCase = true)) {
            val uri = Uri.parse(trimmed)
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            return launchViewIntent(context, uri, mime, uri.lastPathSegment ?: "File")
        }

        // Handle web or other scheme URLs (http, https, mailto, etc.)
        return launchExternalWebOrSchemeUrl(context, trimmed)
    }

    /**
     * Opens web/scheme URLs normally, while any local file link (`file://`, `/path`, or relative
     * path resolved against [workspacePath]) opens its containing folder in the phone's external
     * File Manager instead of opening the file directly.
     */
    fun openUrlOrContainingFolder(
        context: Context,
        rawUrl: String,
        workspacePath: String? = null
    ): Boolean {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) return false

        val isExplicitLocal = trimmed.startsWith("file://", ignoreCase = true) || trimmed.startsWith("/")
        if (isExplicitLocal) {
            val file = resolveLocalFile(trimmed, workspacePath)
            if (file != null && (file.exists() || file.parentFile?.exists() == true)) {
                return openContainingFolder(context, file)
            }
            Toast.makeText(
                context,
                context.getString(R.string.file_opener_not_found, file?.name ?: trimmed),
                Toast.LENGTH_SHORT
            ).show()
            return false
        }

        if (isLocalFileReference(trimmed)) {
            val relFile = resolveLocalFile(trimmed, workspacePath)
            val hasSlashAndParent = trimmed.contains('/') && relFile?.parentFile?.exists() == true
            if (relFile != null && (relFile.exists() || hasSlashAndParent)) {
                return openContainingFolder(context, relFile)
            }
        }

        if (trimmed.startsWith("content://", ignoreCase = true)) {
            val uri = Uri.parse(trimmed)
            val authority = uri.authority
            if (authority == "com.android.externalstorage.documents" ||
                authority == "${context.packageName}.documents"
            ) {
                val isOwn = authority == "${context.packageName}.documents"
                if (launchDocumentDirectoryInExternalFileManager(context, uri, null, isOwn)) {
                    return true
                }
            }
            val mime = context.contentResolver.getType(uri) ?: "*/*"
            return launchViewIntent(context, uri, mime, uri.lastPathSegment ?: "File")
        }

        return launchExternalWebOrSchemeUrl(context, trimmed)
    }

    fun openContainingFolder(context: Context, fileOrDir: File): Boolean {
        val targetDir = when {
            fileOrDir.isDirectory -> fileOrDir
            fileOrDir.exists() -> fileOrDir.parentFile ?: fileOrDir
            else -> fileOrDir.parentFile
        }
        if (targetDir == null || !targetDir.exists() || !targetDir.isDirectory) {
            Toast.makeText(
                context,
                context.getString(R.string.file_opener_not_found, fileOrDir.name),
                Toast.LENGTH_SHORT
            ).show()
            return false
        }

        val canonicalDir = try {
            targetDir.canonicalFile
        } catch (_: Exception) {
            targetDir
        }

        val ownDocId = AntigravityDocumentsProvider.docIdForFile(context, canonicalDir)
        val ownDocUri = ownDocId?.let {
            DocumentsContract.buildDocumentUri("${context.packageName}.documents", it)
        }
        val extDocUri = if (ownDocUri == null) buildExternalStorageDocumentUri(canonicalDir) else null
        val docUri = ownDocUri ?: extDocUri
        val isOwnAuthority = ownDocUri != null

        if (launchDocumentDirectoryInExternalFileManager(context, docUri, canonicalDir, isOwnAuthority)) {
            return true
        }

        Toast.makeText(
            context,
            context.getString(R.string.file_opener_no_folder_app, canonicalDir.absolutePath),
            Toast.LENGTH_LONG
        ).show()
        return false
    }

    private fun launchDocumentDirectoryInExternalFileManager(
        context: Context,
        docUri: Uri?,
        canonicalDir: File?,
        isOwnAuthority: Boolean
    ): Boolean {
        if (docUri != null) {
            val docViewIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, DocumentsContract.Document.MIME_TYPE_DIR)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (isOwnAuthority) {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            if (tryStartActivityIfResolvable(context, docViewIntent)) {
                return true
            }
        }

        if (canonicalDir != null && !isOwnAuthority) {
            val fpUri = runCatching {
                FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", canonicalDir)
            }.getOrNull()
            if (fpUri != null) {
                val resourceFolderIntent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(fpUri, "resource/folder")
                    clipData = ClipData.newRawUri(canonicalDir.name.ifBlank { "Folder" }, fpUri)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                if (tryStartActivityIfResolvable(context, resourceFolderIntent)) {
                    return true
                }
            }
        }

        if (docUri != null) {
            val docResourceIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(docUri, "resource/folder")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                if (isOwnAuthority) {
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
            }
            if (tryStartActivityIfResolvable(context, docResourceIntent)) {
                return true
            }

            val treeIntent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
                putExtra(DocumentsContract.EXTRA_INITIAL_URI, docUri)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (tryStartActivityIfResolvable(context, treeIntent)) {
                return true
            }
        }

        return false
    }

    private fun tryStartActivityIfResolvable(context: Context, intent: Intent): Boolean {
        return try {
            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun buildExternalStorageDocumentUri(canonicalDir: File): Uri? {
        val dirPath = canonicalDir.path
        val extRootPath = try {
            Environment.getExternalStorageDirectory()?.canonicalPath
        } catch (_: Exception) {
            null
        }
        val primaryCandidates = listOfNotNull(extRootPath, "/storage/emulated/0", "/sdcard").distinct()
        for (root in primaryCandidates) {
            if (dirPath == root) {
                return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:")
            }
            if (dirPath.startsWith("$root/")) {
                val rel = dirPath.removePrefix("$root/").trimStart('/')
                val docId = if (rel.isEmpty()) "primary:" else "primary:$rel"
                return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
            }
        }
        val secondaryMatch = SECONDARY_STORAGE_REGEX.find(dirPath)
        if (secondaryMatch != null) {
            val volId = secondaryMatch.groupValues[1]
            val rel = secondaryMatch.groupValues[2].trim('/')
            val docId = if (rel.isEmpty()) "$volId:" else "$volId:$rel"
            return DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", docId)
        }
        return null
    }

    private fun isLocalFileReference(trimmed: String): Boolean {
        if (trimmed.startsWith("file://", ignoreCase = true) || trimmed.startsWith("/")) {
            return true
        }
        val lower = trimmed.lowercase(Locale.ROOT)
        if (lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("content://") ||
            lower.startsWith("mailto:") ||
            lower.startsWith("tel:") ||
            lower.startsWith("antigravity://") ||
            lower.contains("://")
        ) {
            return false
        }
        return true
    }

    private fun launchExternalWebOrSchemeUrl(context: Context, trimmed: String): Boolean {
        return try {
            val uri = Uri.parse(trimmed)
            val intent = Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            true
        } catch (_: Exception) {
            Toast.makeText(context, context.getString(R.string.file_opener_cannot_open, trimmed), Toast.LENGTH_SHORT).show()
            false
        }
    }

    fun openAttachment(
        context: Context,
        localPath: String?,
        uri: Uri,
        mimeType: String?,
        fileName: String
    ): Boolean {
        if (!localPath.isNullOrBlank()) {
            val localFile = File(localPath)
            if (localFile.exists() && localFile.isFile) {
                return openFile(context, localFile, mimeType)
            }
        }
        val resolvedMime = resolveMimeType(fileName, mimeType ?: context.contentResolver.getType(uri))
        return launchViewIntent(context, uri, resolvedMime, fileName)
    }

    fun openFile(context: Context, file: File, fallbackMime: String? = null): Boolean {
        if (!file.exists()) {
            Toast.makeText(context, context.getString(R.string.file_opener_not_found, file.name), Toast.LENGTH_SHORT).show()
            return false
        }
        val targetFile = try {
            file.canonicalFile
        } catch (_: Exception) {
            file
        }
        val authority = "${context.packageName}.fileprovider"
        val contentUri = try {
            FileProvider.getUriForFile(context, authority, targetFile)
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.file_opener_cannot_share, targetFile.name), Toast.LENGTH_SHORT).show()
            return false
        }

        val mimeType = resolveMimeType(targetFile.name, fallbackMime)
        return launchViewIntent(context, contentUri, mimeType, targetFile.name)
    }

    private fun launchViewIntent(
        context: Context,
        uri: Uri,
        mimeType: String,
        displayName: String
    ): Boolean {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            clipData = ClipData.newRawUri(displayName, uri)
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_ACTIVITY_NEW_TASK
            )
        }

        return try {
            // Launch ACTION_VIEW directly so Android's native resolver dialog appears
            // with all compatible apps (e.g., Google Sheets / MS Excel, Google Photos / Gallery)
            // along with standard "Just once" / "Always" options.
            context.startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            // Fallback to wildcard MIME chooser if no app explicitly registered this exact MIME
            try {
                val fallback = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, "*/*")
                    clipData = ClipData.newRawUri(displayName, uri)
                    addFlags(
                        Intent.FLAG_GRANT_READ_URI_PERMISSION or
                            Intent.FLAG_ACTIVITY_NEW_TASK
                    )
                }
                val chooser = Intent.createChooser(fallback, displayName).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            } catch (_: Exception) {
                Toast.makeText(context, context.getString(R.string.file_opener_no_app, displayName), Toast.LENGTH_SHORT).show()
                false
            }
        } catch (e: Exception) {
            Toast.makeText(context, context.getString(R.string.file_opener_cannot_open, displayName), Toast.LENGTH_SHORT).show()
            false
        }
    }

    private fun resolveLocalFile(raw: String, workspacePath: String? = null): File? {
        if (!raw.startsWith("file://", ignoreCase = true) && !workspacePath.isNullOrBlank() && !raw.startsWith("/")) {
            val exactRel = File(workspacePath, raw)
            if (exactRel.exists()) return exactRel
        }
        val withoutFragment = raw.substringBefore('#').substringBefore('?')
        val path = if (withoutFragment.startsWith("file://", ignoreCase = true)) {
            val parsedPath = Uri.parse(withoutFragment).path
            if (!parsedPath.isNullOrBlank()) {
                parsedPath
            } else {
                val stripped = withoutFragment.removePrefix("file://").removePrefix("FILE://")
                Uri.decode(stripped) ?: stripped
            }
        } else {
            val decoded = Uri.decode(withoutFragment) ?: withoutFragment
            if (decoded.startsWith("/")) {
                decoded
            } else if (!workspacePath.isNullOrBlank()) {
                val rawRelative = File(workspacePath, withoutFragment)
                if (rawRelative.exists() || rawRelative.parentFile?.exists() == true) {
                    rawRelative.absolutePath
                } else {
                    File(workspacePath, decoded).absolutePath
                }
            } else {
                return null
            }
        }
        if (path.isBlank()) return null
        val direct = File(path)
        if (direct.exists() || direct.parentFile?.exists() == true) return direct
        val decodedFallback = File(Uri.decode(path) ?: path)
        return if (decodedFallback.exists() || decodedFallback.parentFile?.exists() == true) decodedFallback else direct
    }
}
