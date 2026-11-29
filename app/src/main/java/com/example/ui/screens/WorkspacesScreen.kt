package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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

@Composable
fun WorkspacesScreen(
    workspaces: List<WorkspaceEntity>,
    teams: List<AgentTeamEntity>,
    onOpenWorkspace: (String) -> Unit,
    onCreateWorkspace: (name: String, instructions: String, teamId: String?) -> Unit,
    onImportSafFolder: (WorkspaceEntity, Uri) -> Unit,
    onArchiveWorkspace: (String) -> Unit,
    onDeleteWorkspace: (WorkspaceEntity) -> Unit,
    contentPadding: PaddingValues
) {
    val nexaColors = LocalNexaColors.current
    var showCreateDialog by remember { mutableStateOf(false) }
    var safTargetWorkspace by remember { mutableStateOf<WorkspaceEntity?>(null) }
    var workspacePendingDelete by remember { mutableStateOf<WorkspaceEntity?>(null) }

    val safLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val ws = safTargetWorkspace
        if (uri != null && ws != null) {
            onImportSafFolder(ws, uri)
        }
        safTargetWorkspace = null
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
                    onClick = { showCreateDialog = true },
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
                    message = "Create a workspace to organize agent teams, tasks, files, diffs, and Termux sessions.",
                    actionLabel = "Create Workspace",
                    onAction = { showCreateDialog = true }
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
                            label = if (ws.isGitRepo) "Git Repository" else "Confined Local Root",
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
                    Text(
                        text = ws.rootPath,
                        style = MonoCodeStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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
                            contentDescription = "Import SAF folder for ${ws.name}",
                            onClick = {
                                safTargetWorkspace = ws
                                safLauncher.launch(null)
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

        AlertDialog(
            onDismissRequest = { showCreateDialog = false },
            title = { Text("Create Workspace") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Project Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("workspace_name_input")
                    )
                    OutlinedTextField(
                        value = instructions,
                        onValueChange = { instructions = it },
                        label = { Text("Workspace Instructions") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (name.isNotBlank()) {
                            onCreateWorkspace(name, instructions, defaultTeamId)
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
