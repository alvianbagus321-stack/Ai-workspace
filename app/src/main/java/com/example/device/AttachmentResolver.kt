package com.example.device

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID

enum class AttachmentKind(val label: String, val defaultBadge: String) {
    FILE("File (SAF)", "FILE"),
    PHOTO("Photo", "IMAGE"),
    VIDEO("Video", "VIDEO"),
    FOLDER("Folder (SAF)", "DIR"),
    WORKSPACE_FILE("Workspace File", "PROJECT"),
    RECENT("Recent File", "FILE")
}

data class ChatAttachmentItem(
    val id: String = "att_${UUID.randomUUID().toString().take(8)}",
    val uriString: String,
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long,
    val kind: AttachmentKind,
    val textSnippet: String? = null,
    val childSummary: String? = null,
    val addedAt: Long = System.currentTimeMillis()
) {
    val typeBadge: String
        get() = when (kind) {
            AttachmentKind.PHOTO -> "IMG"
            AttachmentKind.VIDEO -> "VID"
            AttachmentKind.FOLDER -> "DIR"
            AttachmentKind.WORKSPACE_FILE -> "WS"
            AttachmentKind.RECENT, AttachmentKind.FILE -> {
                val ext = displayName.substringAfterLast('.', "").uppercase(Locale.US)
                if (ext.length in 1..5) ext else kind.defaultBadge
            }
        }

    val formattedSize: String
        get() = when {
            sizeBytes <= 0L -> if (kind == AttachmentKind.FOLDER) "Folder" else "Unknown size"
            sizeBytes < 1024L -> "$sizeBytes B"
            sizeBytes < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", sizeBytes / 1024.0)
            else -> String.format(Locale.US, "%.1f MB", sizeBytes / (1024.0 * 1024.0))
        }
}

/**
 * Resolves Android Content URIs (SAF documents, Photo Picker media, SAF DocumentTrees)
 * and local WorkspaceFileNodes via ContentResolver without fabricating fake file paths.
 */
class AttachmentResolver(private val context: Context) {

    private val contentResolver = context.contentResolver

    suspend fun resolveContentUri(uri: Uri, kind: AttachmentKind): Result<ChatAttachmentItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                try {
                    val takeFlags = Intent.FLAG_GRANT_READ_URI_PERMISSION
                    contentResolver.takePersistableUriPermission(uri, takeFlags)
                } catch (_: SecurityException) {
                    // Photo Picker URIs or transient SAF URIs may not support persistable permission; session read grant still works.
                }

                var displayName = uri.lastPathSegment?.substringAfterLast('/') ?: "attachment"
                var sizeBytes = -1L

                contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIdx >= 0 && !cursor.isNull(nameIdx)) {
                            displayName = cursor.getString(nameIdx)
                        }
                        if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                            sizeBytes = cursor.getLong(sizeIdx)
                        }
                    }
                }

                val mimeType = contentResolver.getType(uri) ?: inferMimeType(displayName, kind)
                val textSnippet = if (isLikelyTextMimeOrName(mimeType, displayName)) {
                    readTextPreviewFromUri(uri, maxChars = 2_400)
                } else {
                    null
                }

                ChatAttachmentItem(
                    uriString = uri.toString(),
                    displayName = displayName,
                    mimeType = mimeType,
                    sizeBytes = sizeBytes.coerceAtLeast(0L),
                    kind = kind,
                    textSnippet = textSnippet
                )
            }
        }

    suspend fun resolveFolderTreeUri(treeUri: Uri): Result<ChatAttachmentItem> =
        withContext(Dispatchers.IO) {
            runCatching {
                try {
                    contentResolver.takePersistableUriPermission(
                        treeUri,
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                } catch (_: SecurityException) {
                    // Ignore if persistable permission is not supported by provider
                }

                val docId = DocumentsContract.getTreeDocumentId(treeUri)
                val folderName = docId.substringAfterLast(':').substringAfterLast('/').ifBlank {
                    treeUri.lastPathSegment ?: "SAF_Folder"
                }

                val childrenNames = mutableListOf<String>()
                try {
                    val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, docId)
                    contentResolver.query(
                        childrenUri,
                        arrayOf(
                            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                            DocumentsContract.Document.COLUMN_MIME_TYPE
                        ),
                        null,
                        null,
                        null
                    )?.use { cursor ->
                        val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                        val mimeIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_MIME_TYPE)
                        while (cursor.moveToNext() && childrenNames.size < 20) {
                            val name = if (nameIdx >= 0 && !cursor.isNull(nameIdx)) cursor.getString(nameIdx) else "item"
                            val mime = if (mimeIdx >= 0 && !cursor.isNull(mimeIdx)) cursor.getString(mimeIdx) else ""
                            val suffix = if (mime == DocumentsContract.Document.MIME_TYPE_DIR) "/" else ""
                            childrenNames.add("$name$suffix")
                        }
                    }
                } catch (_: Exception) {
                    // Fallback if provider restricts child query
                }

                val childSummary = if (childrenNames.isNotEmpty()) {
                    "Contents (${childrenNames.size} entries): ${childrenNames.joinToString(", ")}"
                } else {
                    "SAF DocumentTree URI granted"
                }

                ChatAttachmentItem(
                    uriString = treeUri.toString(),
                    displayName = folderName,
                    mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                    sizeBytes = 0L,
                    kind = AttachmentKind.FOLDER,
                    childSummary = childSummary
                )
            }
        }

    suspend fun resolveWorkspaceFile(
        workspaceRootPath: String,
        node: WorkspaceFileNode
    ): Result<ChatAttachmentItem> = withContext(Dispatchers.IO) {
        runCatching {
            val rootDir = File(workspaceRootPath).canonicalFile
            val target = File(rootDir, node.relativePath).canonicalFile
            require(target.path.startsWith(rootDir.path)) {
                "Path berada di luar workspace root."
            }
            require(target.exists()) {
                "File '${node.relativePath}' tidak ditemukan di workspace."
            }

            if (target.isDirectory) {
                val children = target.listFiles()?.take(20)?.map {
                    if (it.isDirectory) "${it.name}/" else it.name
                }.orEmpty()
                ChatAttachmentItem(
                    uriString = Uri.fromFile(target).toString(),
                    displayName = node.relativePath,
                    mimeType = DocumentsContract.Document.MIME_TYPE_DIR,
                    sizeBytes = 0L,
                    kind = AttachmentKind.WORKSPACE_FILE,
                    childSummary = if (children.isNotEmpty()) {
                        "Entries: ${children.joinToString(", ")}"
                    } else {
                        "Empty workspace directory"
                    }
                )
            } else {
                val mimeType = inferMimeType(target.name, AttachmentKind.WORKSPACE_FILE)
                val snippet = if (isLikelyTextMimeOrName(mimeType, target.name)) {
                    target.bufferedReader().use { reader ->
                        val buf = CharArray(2_400)
                        val read = reader.read(buf)
                        if (read > 0) String(buf, 0, read) else ""
                    }
                } else {
                    null
                }
                ChatAttachmentItem(
                    uriString = Uri.fromFile(target).toString(),
                    displayName = node.relativePath,
                    mimeType = mimeType,
                    sizeBytes = target.length(),
                    kind = AttachmentKind.WORKSPACE_FILE,
                    textSnippet = snippet
                )
            }
        }
    }

    fun formatAttachmentsForAgentContext(items: List<ChatAttachmentItem>): String {
        if (items.isEmpty()) return ""
        return buildString {
            append("[ATTACHED_CONTEXT count=${items.size}]\n")
            items.forEachIndexed { index, item ->
                append("${index + 1}. [${item.kind.label}] ${item.displayName} (${item.mimeType}, ${item.formattedSize})\n")
                append("   URI: ${item.uriString}\n")
                if (!item.childSummary.isNullOrBlank()) {
                    append("   Folder Info: ${item.childSummary}\n")
                }
                if (!item.textSnippet.isNullOrBlank()) {
                    val preview = item.textSnippet.trim().take(800)
                    append("   Content Preview:\n```\n$preview\n```\n")
                }
            }
            append("[/ATTACHED_CONTEXT]")
        }
    }

    private fun readTextPreviewFromUri(uri: Uri, maxChars: Int): String? {
        return try {
            contentResolver.openInputStream(uri)?.bufferedReader()?.use { reader ->
                val buffer = CharArray(maxChars)
                val count = reader.read(buffer)
                if (count > 0) String(buffer, 0, count) else null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun isLikelyTextMimeOrName(mimeType: String, name: String): Boolean {
        if (mimeType.startsWith("text/")) return true
        if (mimeType in setOf(
                "application/json",
                "application/xml",
                "application/javascript",
                "application/x-sh",
                "application/toml",
                "application/yaml"
            )
        ) return true
        val lower = name.lowercase(Locale.US)
        return lower.endsWith(".kt") ||
            lower.endsWith(".kts") ||
            lower.endsWith(".java") ||
            lower.endsWith(".py") ||
            lower.endsWith(".js") ||
            lower.endsWith(".ts") ||
            lower.endsWith(".tsx") ||
            lower.endsWith(".json") ||
            lower.endsWith(".md") ||
            lower.endsWith(".txt") ||
            lower.endsWith(".xml") ||
            lower.endsWith(".yaml") ||
            lower.endsWith(".yml") ||
            lower.endsWith(".toml") ||
            lower.endsWith(".sh") ||
            lower.endsWith(".html") ||
            lower.endsWith(".css")
    }

    private fun inferMimeType(displayName: String, kind: AttachmentKind): String {
        val lower = displayName.lowercase(Locale.US)
        return when {
            kind == AttachmentKind.PHOTO || lower.endsWith(".png") || lower.endsWith(".jpg") || lower.endsWith(".jpeg") || lower.endsWith(".webp") -> "image/*"
            kind == AttachmentKind.VIDEO || lower.endsWith(".mp4") || lower.endsWith(".mkv") || lower.endsWith(".webm") -> "video/*"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".md") -> "text/markdown"
            lower.endsWith(".kt") || lower.endsWith(".kts") || lower.endsWith(".py") || lower.endsWith(".js") || lower.endsWith(".ts") || lower.endsWith(".txt") -> "text/plain"
            else -> "application/octet-stream"
        }
    }
}
