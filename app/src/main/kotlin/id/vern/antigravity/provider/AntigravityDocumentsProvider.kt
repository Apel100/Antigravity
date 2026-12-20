package id.vern.antigravity.provider

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import android.provider.DocumentsProvider
import id.vern.antigravity.R
import id.vern.antigravity.util.ExternalFileOpener
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.util.Locale

/**
 * Exposes Antigravity's internal home and app files directories via Android Storage Access Framework
 * so the system external File Manager (DocumentsUI / SAF-compatible file managers) can open and
 * browse folders inside app-private storage directly.
 */
class AntigravityDocumentsProvider : DocumentsProvider() {

    companion object {
        const val ROOT_HOME = "home"
        const val ROOT_FILES = "files"
        private const val DOC_ID_ROOT = "root"
        private const val DOC_ID_HOME = "root/home"

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            DocumentsContract.Root.COLUMN_ROOT_ID,
            DocumentsContract.Root.COLUMN_MIME_TYPES,
            DocumentsContract.Root.COLUMN_FLAGS,
            DocumentsContract.Root.COLUMN_ICON,
            DocumentsContract.Root.COLUMN_TITLE,
            DocumentsContract.Root.COLUMN_SUMMARY,
            DocumentsContract.Root.COLUMN_DOCUMENT_ID,
            DocumentsContract.Root.COLUMN_AVAILABLE_BYTES
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            DocumentsContract.Document.COLUMN_FLAGS,
            DocumentsContract.Document.COLUMN_SIZE
        )

        fun docIdForFile(context: Context, file: File): String? {
            return try {
                val base = context.filesDir.canonicalFile
                val target = file.canonicalFile
                if (target == base) {
                    DOC_ID_ROOT
                } else {
                    val prefix = base.path + File.separator
                    if (target.path.startsWith(prefix)) {
                        val rel = target.path.removePrefix(prefix).replace(File.separatorChar, '/')
                        "$DOC_ID_ROOT/$rel"
                    } else {
                        null
                    }
                }
            } catch (_: Exception) {
                null
            }
        }
    }

    override fun onCreate(): Boolean = true

    private fun appFilesDir(): File {
        val ctx = context ?: throw FileNotFoundException("Provider context unavailable")
        return try {
            ctx.filesDir.canonicalFile
        } catch (_: IOException) {
            ctx.filesDir
        }
    }

    private fun appHomeDir(): File {
        val home = File(appFilesDir(), "home")
        if (!home.exists()) {
            home.mkdirs()
        }
        return try {
            home.canonicalFile
        } catch (_: IOException) {
            home
        }
    }

    @Throws(FileNotFoundException::class)
    private fun getFileForDocId(docId: String): File {
        val base = appFilesDir()
        val resolved = when {
            docId == DOC_ID_ROOT -> base
            docId.startsWith("$DOC_ID_ROOT/") -> {
                val rel = docId.removePrefix("$DOC_ID_ROOT/")
                if (rel.isEmpty()) base else File(base, rel)
            }
            else -> throw FileNotFoundException("Invalid document ID: $docId")
        }
        val canonical = try {
            resolved.canonicalFile
        } catch (_: IOException) {
            throw FileNotFoundException("Failed resolving path for $docId")
        }
        if (canonical != base && !canonical.path.startsWith(base.path + File.separator)) {
            throw FileNotFoundException("Access outside files directory denied: $docId")
        }
        if (!canonical.exists()) {
            throw FileNotFoundException("Missing file for $docId")
        }
        return canonical
    }

    private fun docIdForCanonicalFile(file: File): String {
        val base = appFilesDir()
        if (file == base) return DOC_ID_ROOT
        val prefix = base.path + File.separator
        if (!file.path.startsWith(prefix)) {
            throw FileNotFoundException("File outside provider root: ${file.path}")
        }
        val rel = file.path.removePrefix(prefix).replace(File.separatorChar, '/')
        return "$DOC_ID_ROOT/$rel"
    }

    private fun mimeTypeForFile(file: File): String {
        if (file.isDirectory) return DocumentsContract.Document.MIME_TYPE_DIR
        val resolved = ExternalFileOpener.resolveMimeType(file.name, null)
        return if (resolved == "*/*" || resolved.isBlank()) "application/octet-stream" else resolved
    }

    private fun appendFileRow(result: MatrixCursor, docId: String, file: File) {
        val isDir = file.isDirectory
        val flags = if (isDir) {
            DocumentsContract.Document.FLAG_DIR_SUPPORTS_CREATE or
                DocumentsContract.Document.FLAG_SUPPORTS_DELETE or
                DocumentsContract.Document.FLAG_SUPPORTS_RENAME
        } else {
            DocumentsContract.Document.FLAG_SUPPORTS_WRITE or
                DocumentsContract.Document.FLAG_SUPPORTS_DELETE or
                DocumentsContract.Document.FLAG_SUPPORTS_RENAME
        }
        val row = result.newRow()
        row.add(DocumentsContract.Document.COLUMN_DOCUMENT_ID, docId)
        row.add(DocumentsContract.Document.COLUMN_DISPLAY_NAME, file.name)
        row.add(DocumentsContract.Document.COLUMN_SIZE, if (isDir) 0L else file.length())
        row.add(DocumentsContract.Document.COLUMN_MIME_TYPE, mimeTypeForFile(file))
        row.add(DocumentsContract.Document.COLUMN_LAST_MODIFIED, file.lastModified())
        row.add(DocumentsContract.Document.COLUMN_FLAGS, flags)
    }

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val ctx = context ?: return MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)
        val homeDir = appHomeDir()
        val filesDir = appFilesDir()
        val result = MatrixCursor(projection ?: DEFAULT_ROOT_PROJECTION)

        result.newRow().apply {
            add(DocumentsContract.Root.COLUMN_ROOT_ID, ROOT_HOME)
            add(DocumentsContract.Root.COLUMN_DOCUMENT_ID, DOC_ID_HOME)
            add(DocumentsContract.Root.COLUMN_TITLE, ctx.getString(R.string.app_name))
            add(DocumentsContract.Root.COLUMN_SUMMARY, "Home")
            add(
                DocumentsContract.Root.COLUMN_FLAGS,
                DocumentsContract.Root.FLAG_SUPPORTS_CREATE or
                    DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD or
                    DocumentsContract.Root.FLAG_LOCAL_ONLY
            )
            add(DocumentsContract.Root.COLUMN_MIME_TYPES, "*/*")
            add(DocumentsContract.Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES, homeDir.freeSpace)
        }

        result.newRow().apply {
            add(DocumentsContract.Root.COLUMN_ROOT_ID, ROOT_FILES)
            add(DocumentsContract.Root.COLUMN_DOCUMENT_ID, DOC_ID_ROOT)
            add(DocumentsContract.Root.COLUMN_TITLE, "${ctx.getString(R.string.app_name)} Files")
            add(DocumentsContract.Root.COLUMN_SUMMARY, "Internal Storage")
            add(
                DocumentsContract.Root.COLUMN_FLAGS,
                DocumentsContract.Root.FLAG_SUPPORTS_CREATE or
                    DocumentsContract.Root.FLAG_SUPPORTS_IS_CHILD or
                    DocumentsContract.Root.FLAG_LOCAL_ONLY
            )
            add(DocumentsContract.Root.COLUMN_MIME_TYPES, "*/*")
            add(DocumentsContract.Root.COLUMN_ICON, R.mipmap.ic_launcher)
            add(DocumentsContract.Root.COLUMN_AVAILABLE_BYTES, filesDir.freeSpace)
        }

        return result
    }

    @Throws(FileNotFoundException::class)
    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val file = getFileForDocId(documentId)
        appendFileRow(result, documentId, file)
        return result
    }

    @Throws(FileNotFoundException::class)
    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        val result = MatrixCursor(projection ?: DEFAULT_DOCUMENT_PROJECTION)
        val parent = getFileForDocId(parentDocumentId)
        val children = parent.listFiles() ?: emptyArray()
        children
            .sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
            .forEach { child ->
                try {
                    val childCanonical = child.canonicalFile
                    val childDocId = docIdForCanonicalFile(childCanonical)
                    appendFileRow(result, childDocId, childCanonical)
                } catch (_: Exception) {}
            }
        return result
    }

    @Throws(FileNotFoundException::class)
    override fun getDocumentType(documentId: String): String {
        return mimeTypeForFile(getFileForDocId(documentId))
    }

    @Throws(FileNotFoundException::class)
    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?
    ): ParcelFileDescriptor {
        val file = getFileForDocId(documentId)
        if (!file.isFile) {
            throw FileNotFoundException("Not a regular file: $documentId")
        }
        val accessMode = ParcelFileDescriptor.parseMode(mode)
        return ParcelFileDescriptor.open(file, accessMode)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        return try {
            val parent = getFileForDocId(parentDocumentId)
            val child = getFileForDocId(documentId)
            child == parent || child.path.startsWith(parent.path + File.separator)
        } catch (_: Exception) {
            false
        }
    }

    @Throws(FileNotFoundException::class)
    override fun findDocumentPath(
        parentDocumentId: String?,
        childDocumentId: String
    ): DocumentsContract.Path {
        val child = getFileForDocId(childDocumentId)
        val home = appHomeDir()
        val files = appFilesDir()

        val rootId: String?
        val baseFile: File
        val baseDocId: String

        if (parentDocumentId == null) {
            if (child == home || child.path.startsWith(home.path + File.separator)) {
                rootId = ROOT_HOME
                baseFile = home
                baseDocId = DOC_ID_HOME
            } else {
                rootId = ROOT_FILES
                baseFile = files
                baseDocId = DOC_ID_ROOT
            }
        } else {
            rootId = null
            baseFile = getFileForDocId(parentDocumentId)
            baseDocId = parentDocumentId
        }

        if (child != baseFile && !child.path.startsWith(baseFile.path + File.separator)) {
            throw FileNotFoundException("$childDocumentId is not under $baseDocId")
        }

        val pathSegments = mutableListOf(baseDocId)
        if (child != baseFile) {
            val rel = child.path.removePrefix(baseFile.path + File.separator)
            var currentId = baseDocId
            for (part in rel.split(File.separatorChar)) {
                if (part.isNotEmpty()) {
                    currentId = "$currentId/$part"
                    pathSegments.add(currentId)
                }
            }
        }
        return DocumentsContract.Path(rootId, pathSegments)
    }

    @Throws(FileNotFoundException::class)
    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String
    ): String {
        val parent = getFileForDocId(parentDocumentId)
        if (!parent.isDirectory) {
            throw FileNotFoundException("Parent is not a directory: $parentDocumentId")
        }
        val safeName = File(displayName).name
        if (safeName.isBlank() || safeName == "." || safeName == "..") {
            throw FileNotFoundException("Invalid display name: $displayName")
        }
        var target = File(parent, safeName)
        var counter = 1
        while (target.exists()) {
            val dotIdx = safeName.lastIndexOf('.')
            val numbered = if (dotIdx > 0) {
                val base = safeName.substring(0, dotIdx)
                val ext = safeName.substring(dotIdx + 1)
                "$base ($counter).$ext"
            } else {
                "$safeName ($counter)"
            }
            target = File(parent, numbered)
            counter++
        }
        val created = if (mimeType == DocumentsContract.Document.MIME_TYPE_DIR) {
            target.mkdir()
        } else {
            try {
                target.createNewFile()
            } catch (_: IOException) {
                false
            }
        }
        if (!created) {
            throw FileNotFoundException("Failed creating document: ${target.absolutePath}")
        }
        return docIdForCanonicalFile(target.canonicalFile)
    }

    @Throws(FileNotFoundException::class)
    override fun deleteDocument(documentId: String) {
        val target = getFileForDocId(documentId)
        if (target == appFilesDir() || target == appHomeDir()) {
            throw FileNotFoundException("Cannot delete root directory")
        }
        if (!target.deleteRecursively()) {
            throw FileNotFoundException("Failed deleting $documentId")
        }
    }

    @Throws(FileNotFoundException::class)
    override fun renameDocument(documentId: String, displayName: String): String {
        val target = getFileForDocId(documentId)
        if (target == appFilesDir() || target == appHomeDir()) {
            throw FileNotFoundException("Cannot rename root directory")
        }
        val safeName = File(displayName).name
        if (safeName.isBlank() || safeName == "." || safeName == "..") {
            throw FileNotFoundException("Invalid display name: $displayName")
        }
        val dest = File(target.parentFile ?: throw FileNotFoundException("No parent"), safeName)
        if (dest.exists() || !target.renameTo(dest)) {
            throw FileNotFoundException("Failed renaming $documentId to $safeName")
        }
        return docIdForCanonicalFile(dest.canonicalFile)
    }
}
