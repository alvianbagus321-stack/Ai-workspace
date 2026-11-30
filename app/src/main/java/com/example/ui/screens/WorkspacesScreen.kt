package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DriveFolderUpload
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.AgentTeamEntity
import com.example.core.database.WorkspaceEntity
import com.example.ui.components.BentoTile
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

private fun decodeTreeUriPreviewPath(treeUri: Uri): String {
    val rawSeg = Uri.decode(treeUri.lastPathSegment.orEmpty())
    val authority = treeUri.authority.orEmpty()
    return when {
        authority.contains("com.termux.documents", ignoreCase = true) -> {
            when {
                rawSeg.startsWith("/data/data/com.termux") -> rawSeg
                rawSeg.startsWith("home:") -> "/data/data/com.termux/files/home/" + rawSeg.removePrefix("home:").trimStart('/')
                else -> "/data/data/com.termux/files/home/" + rawSeg.trimStart('/')
            }
        }
        rawSeg.startsWith("primary:") -> {
            val rel = rawSeg.removePrefix("primary:").trimStart('/')
            if (rel.isBlank()) "/storage/emulated/0" else "/storage/emulated/0/$rel"
        }
        rawSeg.startsWith("raw:") -> rawSeg.removePrefix("raw:")
        rawSeg.startsWith("/storage/") || rawSeg.startsWith("/data/data/com.termux") -> rawSeg
        rawSeg.contains(":") -> {
            val vol = rawSeg.substringBefore(":")
            val rel = rawSeg.substringAfter(":").trimStart('/')
            "/storage/$vol/$rel".trimEnd('/')
        }
        else -> treeUri.toString()
    }
}

@Composable
fun WorkspacesScreen(
    workspaces: List<WorkspaceEntity>,
    teams: List<AgentTeamEntity>,
    onOpenWorkspace: (String) -> Unit,
    onCreateWorkspace: (name: String, instructions: String, teamId: String?, customRootPath: String?, safTreeUri: Uri?) -> Unit,
    onUpdateWorkspaceDirectory: (WorkspaceEntity, String, Uri?) -> Unit,
    onImportSafFolder: (WorkspaceEntity, Uri) -> Unit,
    onArchiveWorkspace: (String) -> Unit,
    onDeleteWorkspace: (WorkspaceEntity) -> Unit,
    contentPadding: PaddingValues
) {
    val nexaColors = LocalNexaColors.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var directoryEditWorkspace by remember { mutableStateOf<WorkspaceEntity?>(null) }
    var editDirDraftPath by remember { mutableStateOf("") }
    var editDirPickedUri by remember { mutableStateOf<Uri?>(null) }

    var createDirDraftPath by remember { mutableStateOf("") }
    var createDirPickedUri by remember { mutableStateOf<Uri?>(null) }

    var workspacePendingDelete by remember { mutableStateOf<WorkspaceEntity?>(null) }

    val editFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            editDirPickedUri = uri
            editDirDraftPath = decodeTreeUriPreviewPath(uri)
        }
    }

    val createFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            createDirPickedUri = uri
            createDirDraftPath = decodeTreeUriPreviewPath(uri)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
    ) {
        // Minimal Header + Add Workspace Trigger
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${workspaces.size} ACTIVE ROOTS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Projects",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                TactileGlassCircleButton(
                    icon = Icons.Outlined.Add,
                    contentDescription = "New workspace",
                    onClick = {
                        createDirDraftPath = ""
                        createDirPickedUri = null
                        showCreateDialog = true
                    },
                    size = NexaTouchTarget.minSize,
                    active = true,
                    modifier = Modifier.testTag("create_workspace_button")
                )
            }
        }

        if (workspaces.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.FolderOpen,
                    title = "No Active Workspaces",
                    message = "Create a workspace and choose any project directory (Termux, Debian, Storage, or App Sandbox).",
                    actionLabel = "Create Workspace",
                    onAction = {
                        createDirDraftPath = ""
                        createDirPickedUri = null
                        showCreateDialog = true
                    }
                )
            }
        } else {
            itemsIndexed(workspaces, key = { _, ws -> ws.id }) { index, ws ->
                val isPrimary = index == 0
                val teamName = teams.firstOrNull { it.id == ws.defaultTeamId }?.name ?: "Unassigned team"
                BentoTile(
                    highlighted = isPrimary,
                    onClick = { onOpenWorkspace(ws.id) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("workspace_item_${ws.id}")
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StatusDotLabel(
                            label = if (ws.isGitRepo) "Git Repository" else "Project Directory",
                            color = if (ws.isGitRepo) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = teamName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(NexaSpacing.xs))
                    Text(
                        text = ws.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(NexaSpacing.xxxs))
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                directoryEditWorkspace = ws
                                editDirDraftPath = ws.rootPath
                                editDirPickedUri = null
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = "Ubah Direktori",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = ws.rootPath,
                            style = MonoCodeStyle,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (ws.instructions.isNotBlank()) {
                        Spacer(Modifier.height(NexaSpacing.xs))
                        Text(
                            text = ws.instructions,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(NexaSpacing.sm))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Button(
                            onClick = { onOpenWorkspace(ws.id) },
                            shape = RoundedCornerShape(NexaRadius.md),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        ) {
                            Text("Open Workspace", maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(NexaSpacing.xsPlus))
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = null,
                                modifier = Modifier.size(NexaIconSize.xs)
                            )
                        }
                        TactileGlassCircleButton(
                            icon = Icons.Outlined.DriveFolderUpload,
                            contentDescription = "Pilih / Ubah Direktori untuk ${ws.name}",
                            onClick = {
                                directoryEditWorkspace = ws
                                editDirDraftPath = ws.rootPath
                                editDirPickedUri = null
                            },
                            size = NexaTouchTarget.minSize,
                            modifier = Modifier.testTag("import_saf_${ws.id}")
                        )
                        TactileGlassCircleButton(
                            icon = Icons.Outlined.Archive,
                            contentDescription = "Archive ${ws.name}",
                            onClick = { onArchiveWorkspace(ws.id) },
                            size = NexaTouchTarget.minSize
                        )
                        TactileGlassCircleButton(
                            icon = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete ${ws.name} permanently",
                            onClick = { workspacePendingDelete = ws },
                            size = NexaTouchTarget.minSize,
                            tint = nexaColors.danger,
                            accentColor = nexaColors.danger,
                            modifier = Modifier.testTag("delete_workspace_${ws.id}")
                        )
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        var name by remember { mutableStateOf("") }
        var instructions by remember {
            mutableStateOf("Follow modular Kotlin architecture, verify builds, and require approval before destructive edits.")
        }
        val defaultTeamId = teams.firstOrNull()?.id
        val slugPreview = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "my-project" }

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Project Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Project Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("workspace_name_input")
                    )
                    Text(
                        text = "Direktori Project (Pilih Preset, Browse Folder, atau Ketik Path)",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val presets = listOf(
                        "Termux (~)" to "/data/data/com.termux/files/home/$slugPreview",
                        "Storage (/sdcard)" to "/storage/emulated/0/Projects/$slugPreview",
                        "Debian (/root)" to "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/debian/root/$slugPreview",
                        "App Sandbox" to ""
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(presets) { (label, presetPath) ->
                            FilterChip(
                                selected = createDirDraftPath == presetPath,
                                onClick = {
                                    createDirDraftPath = presetPath
                                    createDirPickedUri = null
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = createDirDraftPath,
                        onValueChange = { createDirDraftPath = it },
                        label = { Text("Direktori Path (kosongkan = App Sandbox)") },
                        placeholder = { Text("/data/data/com.termux/files/home/$slugPreview") },
                        singleLine = true,
                        textStyle = MonoCodeStyle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("workspace_directory_input")
                    )
                    OutlinedButton(
                        onClick = { createFolderLauncher.launch(null) },
                        shape = RoundedCornerShape(NexaRadius.md),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Pilih Folder dari Penyimpanan / Termux")
                    }
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it },
                        label = { Text("Workspace Instructions") },
                        minLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateWorkspace(
                                name,
                                instructions,
                                defaultTeamId,
                                createDirDraftPath.trim().ifBlank { null },
                                createDirPickedUri
                            )
                            showCreateDialog = false
                        }
                    },
                    modifier = Modifier
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("confirm_create_workspace")
                ) {
                    Text("Create")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCreateDialog = false },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) { Text("Cancel") }
            }
        )
    }

    directoryEditWorkspace?.let { targetWs ->
        val slugPreview = targetWs.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "project" }
        AlertDialog(
            onDismissRequest = { directoryEditWorkspace = null },
            title = { Text("Pilih Direktori Project · ${targetWs.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    Text(
                        text = "Pilih lokasi folder untuk '${targetWs.name}' (mendukung folder Termux, Debian proot-distro, maupun penyimpanan internal):",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val presets = listOf(
                        "Termux (~)" to "/data/data/com.termux/files/home/$slugPreview",
                        "Storage (/sdcard)" to "/storage/emulated/0/Projects/$slugPreview",
                        "Debian (/root)" to "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/debian/root/$slugPreview"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(presets) { (label, presetPath) ->
                            FilterChip(
                                selected = editDirDraftPath == presetPath,
                                onClick = {
                                    editDirDraftPath = presetPath
                                    editDirPickedUri = null
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = editDirDraftPath,
                        onValueChange = { editDirDraftPath = it },
                        label = { Text("Path Direktori Project") },
                        singleLine = true,
                        textStyle = MonoCodeStyle,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_workspace_directory_input")
                    )
                    OutlinedButton(
                        onClick = { editFolderLauncher.launch(null) },
                        shape = RoundedCornerShape(NexaRadius.md),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.FolderOpen,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Browse Folder dari Penyimpanan / Termux")
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val pickedUri = editDirPickedUri
                        if (pickedUri != null && editDirDraftPath == decodeTreeUriPreviewPath(pickedUri)) {
                            onImportSafFolder(targetWs, pickedUri)
                        } else if (editDirDraftPath.isNotBlank()) {
                            onUpdateWorkspaceDirectory(targetWs, editDirDraftPath.trim(), pickedUri)
                        }
                        directoryEditWorkspace = null
                    },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) {
                    Text("Simpan Direktori")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { directoryEditWorkspace = null },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) {
                    Text("Batal")
                }
            }
        )
    }

    workspacePendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { workspacePendingDelete = null },
            title = { Text("Delete Project Permanently?") },
            text = {
                Text(
                    "Project '${target.name}', its agent chat history, tasks, and local folder files will be permanently deleted. This cannot be undone."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteWorkspace(target)
                        workspacePendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = nexaColors.danger,
                        contentColor = nexaColors.onDanger
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("confirm_delete_workspace_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { workspacePendingDelete = null },
                    modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) { Text("Cancel") }
            }
        )
    }
}
