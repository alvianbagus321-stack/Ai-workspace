package com.example.device

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.example.core.security.WorkspacePathGuard
import java.io.File

data class WorkspaceFileNode(
    val relativePath: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val lastModified: Long
)

data class DiffLine(
    val prefix: Char, // ' ', '+', '-'
    val lineNumber: Int,
    val text: String
)

/**
 * Manages real local workspace files with strict canonical path confinement (WorkspacePathGuard)
 * and Storage Access Framework (SAF) document tree import into app-managed workspace storage.
 */
class WorkspaceFileManager(private val context: Context) {

    fun listFiles(workspaceRootPath: String, relativeSubDir: String = ""): Result<List<WorkspaceFileNode>> {
        val root = File(workspaceRootPath)
        val target = if (relativeSubDir.isBlank()) {
            root
        } else {
            when (val res = WorkspacePathGuard.resolveInsideWorkspace(root, relativeSubDir)) {
                is WorkspacePathGuard.PathValidationResult.Allowed -> res.canonicalFile
                is WorkspacePathGuard.PathValidationResult.Denied -> return Result.failure(SecurityException(res.reason))
            }
        }

        if (!target.exists() || !target.isDirectory) {
            return Result.success(emptyList())
        }

        val canonicalRoot = root.canonicalFile
        val entries = target.listFiles()
            ?.filter { it.name != ".git" }
            ?.sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            ?.map { file ->
                val rel = file.canonicalFile.relativeTo(canonicalRoot).path
                WorkspaceFileNode(
                    relativePath = rel,
                    name = file.name,
                    isDirectory = file.isDirectory,
                    sizeBytes = if (file.isFile) file.length() else 0L,
                    lastModified = file.lastModified()
                )
            }
            .orEmpty()

        return Result.success(entries)
    }

    fun readFile(workspaceRootPath: String, relativePath: String): Result<String> {
        val root = File(workspaceRootPath)
        val resolved = when (val res = WorkspacePathGuard.resolveInsideWorkspace(root, relativePath)) {
            is WorkspacePathGuard.PathValidationResult.Allowed -> res.canonicalFile
            is WorkspacePathGuard.PathValidationResult.Denied -> return Result.failure(SecurityException(res.reason))
        }
        if (!resolved.exists() || !resolved.isFile) {
            return Result.failure(IllegalArgumentException("File not found: $relativePath"))
        }
        if (resolved.length() > 512 * 1024) {
            return Result.failure(IllegalArgumentException("File exceeds 512 KB preview limit."))
        }
        return runCatching { resolved.readText(Charsets.UTF_8) }
    }

    fun writeFile(workspaceRootPath: String, relativePath: String, content: String): Result<File> {
        val root = File(workspaceRootPath)
        val resolved = when (val res = WorkspacePathGuard.resolveInsideWorkspace(root, relativePath)) {
            is WorkspacePathGuard.PathValidationResult.Allowed -> res.canonicalFile
            is WorkspacePathGuard.PathValidationResult.Denied -> return Result.failure(SecurityException(res.reason))
        }
        return runCatching {
            resolved.parentFile?.mkdirs()
            resolved.writeText(content, Charsets.UTF_8)
            resolved
        }
    }

    fun deleteFile(workspaceRootPath: String, relativePath: String): Result<Boolean> {
        val root = File(workspaceRootPath)
        val resolved = when (val res = WorkspacePathGuard.resolveInsideWorkspace(root, relativePath)) {
            is WorkspacePathGuard.PathValidationResult.Allowed -> res.canonicalFile
            is WorkspacePathGuard.PathValidationResult.Denied -> return Result.failure(SecurityException(res.reason))
        }
        if (resolved.canonicalPath == root.canonicalPath) {
            return Result.failure(SecurityException("Cannot delete workspace root directory."))
        }
        return runCatching { resolved.deleteRecursively() }
    }

    /**
     * Imports readable text/project files from an Android Storage Access Framework tree URI
     * into the local workspace directory so Termux/ACP tools have a real filesystem path.
     */
    fun importFromSafTree(treeUri: Uri, workspaceRootPath: String, maxFiles: Int = 40): Result<Int> {
        val root = File(workspaceRootPath).apply { mkdirs() }
        return runCatching {
            var importedCount = 0
            val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(
                treeUri,
                DocumentsContract.getTreeDocumentId(treeUri)
            )
            val projection = arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE
            )
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && importedCount < maxFiles) {
                    val docId = cursor.getString(0) ?: continue
                    val name = cursor.getString(1) ?: continue
                    val mime = cursor.getString(2) ?: ""
                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    val safeName = name.replace(Regex("[/\\\\]"), "_")
                    val validation = WorkspacePathGuard.resolveInsideWorkspace(root, safeName)
                    if (validation is WorkspacePathGuard.PathValidationResult.Allowed) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        context.contentResolver.openInputStream(docUri)?.use { input ->
                            validation.canonicalFile.outputStream().use { out ->
                                input.copyTo(out)
                            }
                            importedCount++
                        }
                    }
                }
            }
            importedCount
        }
    }

    fun computeSimpleDiff(original: String, updated: String): List<DiffLine> {
        val oldLines = original.lines()
        val newLines = updated.lines()
        val result = mutableListOf<DiffLine>()
        val maxLen = maxOf(oldLines.size, newLines.size)
        for (i in 0 until maxLen) {
            val oldLine = oldLines.getOrNull(i)
            val newLine = newLines.getOrNull(i)
            when {
                oldLine == newLine && oldLine != null -> result.add(DiffLine(' ', i + 1, oldLine))
                else -> {
                    if (oldLine != null) result.add(DiffLine('-', i + 1, oldLine))
                    if (newLine != null) result.add(DiffLine('+', i + 1, newLine))
                }
            }
        }
        return result
    }
}
