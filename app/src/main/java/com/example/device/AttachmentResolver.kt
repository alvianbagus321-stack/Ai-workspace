package com.example.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.core.security.WorkspacePathGuard
import java.io.File
import java.util.UUID

enum class AttachmentKind(val label: String) {
    FILE("File"),
    PHOTO("Photo"),
    VIDEO("Video"),
    FOLDER("Folder"),
    WORKSPACE_FILE("Workspace"),
    RECENT("Recent")
}

data class ChatAttachmentItem(
    val id: String = "att_${UUID.randomUUID().toString().take(8)}",
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: AttachmentKind,
    val workspaceRelativePath: String? = null,
    val isBinary: Boolean = false,
    val textPreview: String? = null,
    val childEntriesSummary: String? = null
) {
    val formattedSize: String
        get() = when {
            sizeBytes <= 0L -> kind.label
            sizeBytes < 1024L -> "${sizeBytes} B"
            sizeBytes < 1024L * 1024L -> "${sizeBytes / 1024L} KB"
            else -> String.format("%.1f MB", sizeBytes.toDouble() / (1024.0 * 1024.0))
        }

    val typeBadge: String
        get() = when (kind) {
            AttachmentKind.PHOTO -> "Photo"
            AttachmentKind.VIDEO -> "Video"
            AttachmentKind.FOLDER -> "Folder"
            AttachmentKind.WORKSPACE_FILE -> "Workspace"
            AttachmentKind.RECENT -> "Recent"
            AttachmentKind.FILE -> mimeType.substringAfterLast('/', "File").uppercase().take(8)
        }
}

/**
 * Resolves Android content:// URIs, SAF document trees, and workspace files without fabricating
 * fake filesystem paths. Uses ContentResolver to inspect metadata, retain persistable URI
 * permissions where supported, and safely extract text previews for code/text files while keeping
 * binary files (photos, videos, archives) as structured tool/URI references.
 */
class AttachmentResolver(private val context: Context) {

    private val textExtensions = setOf(
        "kt", "kts", "java", "xml", "json", "md", "txt", "py", "js", "ts", "tsx", "jsx",
        "html", "css", "sh", "yaml", "yml", "toml", "properties", "gradle", "sql", "csv", "c", "cpp", "rs", "go"
    )

    fun resolveContentUri(uri: Uri, kind: AttachmentKind): Result<ChatAttachmentItem> {
        return runCatching {
            val resolver = context.contentResolver

            // Attempt to retain persistable read permission when offered by SAF / DocumentProvider
            runCatching {
                resolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            if (kind == AttachmentKind.FOLDER) {
                return resolveFolderTreeUri(uri)
            }

            var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
            var sizeBytes = 0L

            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0 && !cursor.isNull(nameIndex)) {
                        displayName = cursor.getString(nameIndex) ?: displayName
                    }
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                        sizeBytes = cursor.getLong(sizeIndex)
                    }
                }
            }

            val detectedMime = resolver.getType(uri) ?: inferMimeFromName(displayName, kind)
            val isTextLike = isTextMimeOrExtension(detectedMime, displayName) &&
                kind != AttachmentKind.PHOTO &&
                kind != AttachmentKind.VIDEO

            // Verify actual stream accessibility via ContentResolver
            var textPreview: String? = null
            resolver.openInputStream(uri)?.use { stream ->
                if (isTextLike && (sizeBytes in 0..(128 * 1024))) {
                    val bytes = stream.readBytes()
                    if (sizeBytes == 0L) sizeBytes = bytes.size.toLong()
                    textPreview = bytes.toString(Charsets.UTF_8).take(2400)
                } else {
                    // Verify at least 1 byte can be read without loading full binary into memory
                    val probe = ByteArray(64)
                    stream.read(probe)
                }
            } ?: throw IllegalStateException("File URI tidak dapat diakses melalui ContentResolver: $displayName")

            ChatAttachmentItem(
                uriString = uri.toString(),
                displayName = displayName,
                mimeType = detectedMime,
                sizeBytes = sizeBytes,
                kind = kind,
                workspaceRelativePath = null,
                isBinary = !isTextLike,
                textPreview = textPreview
            )
        }
    }

    fun resolveFolderTreeUri(treeUri: Uri): Result<ChatAttachmentItem> {
        return runCatching {
            val resolver = context.contentResolver
            runCatching {
                resolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }

            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            var folderName = treeDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "SAF Folder" }

            resolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    folderName = cursor.getString(0) ?: folderName
                }
            }

            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, treeDocId)
            val childNames = mutableListOf<String>()
            resolver.query(
                childrenUri,
                arrayOf(
                    DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                    DocumentsContract.Document.COLUMN_MIME_TYPE
                ),
                null,
                null,
                null
            )?.use { cursor ->
                while (cursor.moveToNext() && childNames.size < 25) {
                    val name = cursor.getString(0) ?: continue
                    val mime = cursor.getString(1).orEmpty()
                    val suffix = if (mime == DocumentsContract.Document.MIME_TYPE_DIR) "/" else ""
                    childNames.add("$name$suffix")
                }
            } ?: throw IllegalStateException("Folder SAF tidak dapat dibaca melalui ContentResolver.")

            ChatAttachmentItem(
                uriString = treeUri.toString(),
                displayName = folderName,
                mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                sizeBytes = 0L,
                kind = AttachmentKind.FOLDER,
                workspaceRelativePath = null,
                isBinary = false,
                childEntriesSummary = if (childNames.isEmpty()) "(Folder kosong)" else childNames.joinToString(", ")
            )
        }
    }

    fun resolveWorkspaceFile(workspaceRootPath: String, node: WorkspaceFileNode): Result<ChatAttachmentItem> {
        return runCatching {
            val root = File(workspaceRootPath)
            val resolved = when (val res = WorkspacePathGuard.resolveInsideWorkspace(root, node.relativePath)) {
                is WorkspacePathGuard.PathValidationResult.Allowed -> res.canonicalFile
                is WorkspacePathGuard.PathValidationResult.Denied -> throw SecurityException(res.reason)
            }
            if (!resolved.exists()) {
                throw IllegalArgumentException("File workspace tidak ditemukan: ${node.relativePath}")
            }

            if (resolved.isDirectory) {
                val children = resolved.listFiles()?.take(25)?.joinToString(", ") {
                    if (it.isDirectory) "${it.name}/" else it.name
                }.orEmpty()
                ChatAttachmentItem(
                    uriString = Uri.fromFile(resolved).toString(),
                    displayName = node.name,
                    mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                    sizeBytes = 0L,
                    kind = AttachmentKind.WORKSPACE_FILE,
                    workspaceRelativePath = node.relativePath,
                    isBinary = false,
                    childEntriesSummary = children.ifBlank { "(Direktori kosong)" }
                )
            } else {
                val mime = inferMimeFromName(node.name, AttachmentKind.WORKSPACE_FILE)
                val isText = isTextMimeOrExtension(mime, node.name)
                val preview = if (isText && resolved.length() <= 128 * 1024) {
                    runCatching { resolved.readText(Charsets.UTF_8).take(2400) }.getOrNull()
                } else null
                ChatAttachmentItem(
                    uriString = Uri.fromFile(resolved).toString(),
                    displayName = node.name,
                    mimeType = mime,
                    sizeBytes = resolved.length(),
                    kind = AttachmentKind.WORKSPACE_FILE,
                    workspaceRelativePath = node.relativePath,
                    isBinary = !isText,
                    textPreview = preview
                )
            }
        }
    }

    /**
     * Formats resolved attachments into a structured tool/reference block for the agent orchestrator.
     * Binary attachments (images, videos, archives) are passed as verified Android URI references
     * without dumping binary bytes into the LLM context.
     */
    fun formatAttachmentsForAgentContext(attachments: List<ChatAttachmentItem>): String {
        if (attachments.isEmpty()) return ""
        return buildString {
            appendLine("[ATTACHMENTS RESOLVED VIA ANDROID ATTACHMENT_RESOLVER (${attachments.size})]")
            attachments.forEachIndexed { idx, item ->
                append("${idx + 1}. ${item.displayName} [${item.kind.label} · ${item.mimeType} · ${item.formattedSize}]")
                if (item.workspaceRelativePath != null) {
                    appendLine(" -> workspace_path: ${item.workspaceRelativePath}")
                } else {
                    appendLine(" -> android_uri: ${item.uriString}")
                }
                when {
                    !item.childEntriesSummary.isNullOrBlank() -> {
                        appendLine("   Folder contents: ${item.childEntriesSummary}")
                    }
                    item.isBinary -> {
                        appendLine("   [Binary Media/Document Reference: accessible via ContentResolver URI ${item.uriString}; binary bytes omitted from prompt]")
                    }
                    !item.textPreview.isNullOrBlank() -> {
                        val snippet = item.textPreview.lines().take(24).joinToString("\n   ")
                        appendLine("   Content Preview:\n   $snippet")
                    }
                }
            }
        }.trim()
    }

    private fun isTextMimeOrExtension(mimeType: String, fileName: String): Boolean {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return mimeType.startsWith("text/") ||
            mimeType.contains("json") ||
            mimeType.contains("xml") ||
            mimeType.contains("javascript") ||
            ext in textExtensions
    }

    private fun inferMimeFromName(fileName: String, kind: AttachmentKind): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            kind == AttachmentKind.PHOTO -> "image/*"
            kind == AttachmentKind.VIDEO -> "video/*"
            kind == AttachmentKind.FOLDER -> DocumentsContract.Document.MIME_TYPE_DIR
            ext in setOf("png", "jpg", "jpeg", "webp", "gif") -> "image/$ext"
            ext in setOf("mp4", "mkv", "webm", "mov") -> "video/$ext"
            ext == "json" -> "application/json"
            ext == "pdf" -> "application/pdf"
            ext in textExtensions -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
