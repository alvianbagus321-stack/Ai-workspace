package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.AgentMessageEntity
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.model.TaskStatus
import com.example.device.WorkspaceFileNode
import com.example.orchestration.OrchestrationRunState
import com.example.ui.ConsoleCommandRecord
import com.example.ui.WorkspaceFileEditorState
import com.example.ui.components.BentoTile
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget
import com.example.ui.theme.TerminalDiffAddBg
import com.example.ui.theme.TerminalDiffAddText
import com.example.ui.theme.TerminalDiffDelBg
import com.example.ui.theme.TerminalDiffDelText

@Composable
fun WorkspaceDetailScreen(
    workspace: WorkspaceEntity,
    messages: List<AgentMessageEntity>,
    tasks: List<TaskEntity>,
    files: List<WorkspaceFileNode>,
    editorState: WorkspaceFileEditorState,
    consoleHistory: List<ConsoleCommandRecord>,
    runState: OrchestrationRunState,
    onBack: () -> Unit,
    onSubmitGoal: (String) -> Unit,
    onRunSafeCalculatorExample: () -> Unit,
    onStopAll: () -> Unit,
    onRefreshFiles: () -> Unit,
    onOpenFile: (String) -> Unit,
    onUpdateDraft: (String) -> Unit,
    onSaveFile: () -> Unit,
    onRequestDeleteFile: (String) -> Unit,
    onCreateFile: (String, String) -> Unit,
    onRunConsoleCommand: (String) -> Unit,
    contentPadding: PaddingValues
) {
    BackHandler(onBack = onBack)

    LaunchedEffect(workspace.id) {
        onRefreshFiles()
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf("Chat", "Tasks (${tasks.size})", "Files", "Console")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding()
            )
    ) {
        // Tactile Top Header with Circular Back Glass Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            TactileGlassCircleButton(
                icon = Icons.AutoMirrored.Outlined.ArrowBack,
                contentDescription = "Back to workspaces",
                onClick = onBack,
                size = 46.dp,
                modifier = Modifier.testTag("workspace_back_button")
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = workspace.name,
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = workspace.rootPath.substringAfterLast("/"),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (runState.isRunning) {
                TactileGlassCircleButton(
                    icon = Icons.Outlined.PowerSettingsNew,
                    contentDescription = "Stop",
                    onClick = onStopAll,
                    size = 46.dp,
                    active = true,
                    tint = LocalNexaColors.current.danger,
                    accentColor = LocalNexaColors.current.danger
                )
            }
        }

        Box(modifier = Modifier.padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs)) {
            SegmentedCapsuleBar(
                labels = tabs,
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                tagPrefix = "workspace_tab"
            )
        }

        when (selectedTab) {
            0 -> WorkspaceChatTab(
                messages = messages,
                runState = runState,
                onSubmitGoal = onSubmitGoal,
                onRunSafeCalculatorExample = onRunSafeCalculatorExample
            )
            1 -> WorkspaceTasksTab(tasks = tasks)
            2 -> WorkspaceFilesTab(
                files = files,
                editorState = editorState,
                onOpenFile = onOpenFile,
                onUpdateDraft = onUpdateDraft,
                onSaveFile = onSaveFile,
                onRequestDeleteFile = onRequestDeleteFile,
                onCreateFile = onCreateFile
            )
            3 -> WorkspaceConsoleTab(
                workspaceRoot = workspace.rootPath,
                history = consoleHistory,
                onRunCommand = onRunConsoleCommand
            )
        }
    }
}

@Composable
private fun WorkspaceChatTab(
    messages: List<AgentMessageEntity>,
    runState: OrchestrationRunState,
    onSubmitGoal: (String) -> Unit,
    onRunSafeCalculatorExample: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    var prompt by remember { mutableStateOf("") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
    ) {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
            item {
                OutlinedButton(
                    onClick = { onSubmitGoal("Inspect project files, check bridge capabilities, and prepare a status review.") },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("preset_goal_audit")
                ) {
                    Text("Run Project Audit", maxLines = 1)
                }
            }
            item {
                OutlinedButton(
                    onClick = onRunSafeCalculatorExample,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 44.dp)
                        .testTag("preset_goal_calculator")
                ) {
                    Text("Safe Calculator Flow", maxLines = 1)
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            if (messages.isEmpty()) {
                item {
                    BentoTile(modifier = Modifier.fillMaxWidth()) {
                        EmptyStatePanel(
                            icon = Icons.Outlined.Terminal,
                            title = "Coordinator Ready",
                            message = "Delegate a goal below. Tasks, dependencies, tool calls, and verification evidence are persisted on the workspace message bus."
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                val isUser = msg.senderRole == "USER"
                val roleAccent = when (msg.senderRole) {
                    "USER" -> MaterialTheme.colorScheme.primary
                    "COORDINATOR" -> MaterialTheme.colorScheme.secondary
                    "WORKER" -> nexaColors.success
                    else -> nexaColors.warning
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NexaRadius.md))
                        .background(
                            if (isUser) MaterialTheme.colorScheme.surfaceContainerHigh
                            else MaterialTheme.colorScheme.surface
                        )
                        .padding(NexaSpacing.md),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(34.dp)
                            .background(roleAccent, RoundedCornerShape(2.dp))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = msg.senderLabel,
                                style = MaterialTheme.typography.titleSmall,
                                color = roleAccent
                            )
                            Text(
                                text = msg.messageType.replace("_", " ").lowercase(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(
                            text = msg.content,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
        ) {
            OutlinedTextField(
                value = prompt,
                onValueChange = { prompt = it },
                placeholder = { Text("Delegate a goal to the Coordinator...") },
                shape = RoundedCornerShape(NexaRadius.lg),
                modifier = Modifier
                    .weight(1f)
                    .testTag("coordinator_goal_input"),
                maxLines = 3
            )
            Button(
                onClick = {
                    if (prompt.isNotBlank()) {
                        onSubmitGoal(prompt)
                        prompt = ""
                    }
                },
                enabled = !runState.isRunning && prompt.isNotBlank(),
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .defaultMinSize(minWidth = 54.dp, minHeight = 54.dp)
                    .testTag("send_goal_button")
            ) {
                Icon(Icons.AutoMirrored.Outlined.Send, contentDescription = "Send goal")
            }
        }
    }
}

@Composable
private fun WorkspaceTasksTab(tasks: List<TaskEntity>) {
    val nexaColors = LocalNexaColors.current
    val completedCount = tasks.count { it.status == TaskStatus.COMPLETED.name }
    val rawProgress = if (tasks.isEmpty()) 0f else completedCount.toFloat() / tasks.size.toFloat()
    val animatedProgress by animateFloatAsState(
        targetValue = rawProgress,
        label = "workspace_task_progress"
    )

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
    ) {
        if (tasks.isEmpty()) {
            item {
                BentoTile(modifier = Modifier.fillMaxWidth()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.Description,
                        title = "No Tasks Created",
                        message = "Tasks generated by the Coordinator with dependencies and review status appear here."
                    )
                }
            }
        } else {
            item {
                BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Execution Progress", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "$completedCount / ${tasks.size} completed",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(NexaSpacing.xs))
                    LinearProgressIndicator(
                        progress = { animatedProgress },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(NexaRadius.pill)),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceVariant
                    )
                }
            }
            item {
                PrecisionSectionGroup {
                    tasks.forEachIndexed { index, task ->
                        if (index > 0) PrecisionHairlineDivider()
                        val statusColor = when (task.status) {
                            TaskStatus.COMPLETED.name -> nexaColors.success
                            TaskStatus.RUNNING.name, TaskStatus.ASSIGNED.name -> MaterialTheme.colorScheme.primary
                            TaskStatus.WAITING.name, TaskStatus.REVIEW.name -> nexaColors.warning
                            TaskStatus.FAILED.name, TaskStatus.BLOCKED.name, TaskStatus.CANCELLED.name -> nexaColors.danger
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(NexaSpacing.md),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = task.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                StatusDotLabel(label = task.status.lowercase(), color = statusColor)
                            }
                            Text(
                                text = "${task.assignedAgentName ?: "Unassigned"}${if (task.dependencyIdsCsv.isNotBlank()) " · deps: ${task.dependencyIdsCsv}" else ""}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = task.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (task.outputSummary.isNotBlank()) {
                                Text(
                                    text = "Observed: ${task.outputSummary}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WorkspaceFilesTab(
    files: List<WorkspaceFileNode>,
    editorState: WorkspaceFileEditorState,
    onOpenFile: (String) -> Unit,
    onUpdateDraft: (String) -> Unit,
    onSaveFile: () -> Unit,
    onRequestDeleteFile: (String) -> Unit,
    onCreateFile: (String, String) -> Unit
) {
    var showNewFileDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Files (${files.size})", style = MaterialTheme.typography.titleMedium)
                TactileGlassCircleButton(
                    icon = Icons.Outlined.Add,
                    contentDescription = "New file",
                    onClick = { showNewFileDialog = true },
                    size = 44.dp,
                    modifier = Modifier.testTag("new_file_button")
                )
            }
        }

        if (files.isNotEmpty()) {
            item {
                PrecisionSectionGroup {
                    files.forEachIndexed { idx, node ->
                        if (idx > 0) PrecisionHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .defaultMinSize(minHeight = 52.dp)
                                .clickable(enabled = !node.isDirectory) { onOpenFile(node.relativePath) }
                                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                        ) {
                            Icon(
                                imageVector = if (node.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(NexaIconSize.md)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = node.relativePath,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (node.isDirectory) "directory" else "${node.sizeBytes} bytes",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!node.isDirectory) {
                                IconButton(
                                    onClick = { onRequestDeleteFile(node.relativePath) },
                                    modifier = Modifier.defaultMinSize(
                                        minWidth = NexaTouchTarget.minSize,
                                        minHeight = NexaTouchTarget.minSize
                                    )
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Request delete ${node.name}",
                                        tint = LocalNexaColors.current.danger,
                                        modifier = Modifier.size(NexaIconSize.sm)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        if (editorState.selectedRelativePath != null) {
            item {
                PrecisionSectionGroup {
                    Column(
                        modifier = Modifier.padding(NexaSpacing.md),
                        verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = editorState.selectedRelativePath,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Button(
                                onClick = onSaveFile,
                                shape = RoundedCornerShape(NexaRadius.pill),
                                modifier = Modifier
                                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                    .testTag("save_file_button")
                            ) {
                                Icon(Icons.Outlined.Save, contentDescription = "Save", modifier = Modifier.size(NexaIconSize.xs))
                                Spacer(Modifier.width(4.dp))
                                Text("Save")
                            }
                        }

                        OutlinedTextField(
                            value = editorState.draftContent,
                            onValueChange = onUpdateDraft,
                            textStyle = MonoCodeStyle,
                            minLines = 6,
                            maxLines = 14,
                            modifier = Modifier.fillMaxWidth()
                        )

                        editorState.statusNote?.let { note ->
                            Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }

                        if (editorState.diffLines.any { it.prefix != ' ' }) {
                            Text("Pending Diff", style = MaterialTheme.typography.labelLarge)
                            Surface(
                                shape = RoundedCornerShape(NexaRadius.sm),
                                color = LocalNexaColors.current.terminalBg,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.padding(NexaSpacing.xs)) {
                                    editorState.diffLines.filter { it.prefix != ' ' }.take(24).forEach { line ->
                                        Text(
                                            text = "${line.prefix} ${line.lineNumber}: ${line.text}",
                                            style = MonoCodeStyle,
                                            color = if (line.prefix == '+') TerminalDiffAddText else TerminalDiffDelText,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .background(if (line.prefix == '+') TerminalDiffAddBg else TerminalDiffDelBg)
                                                .padding(horizontal = 6.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewFileDialog) {
        var fileName by remember { mutableStateOf("notes.md") }
        var fileBody by remember { mutableStateOf("# Notes\n") }
        AlertDialog(
            onDismissRequest = { showNewFileDialog = false },
            title = { Text("Create Workspace File") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    OutlinedTextField(
                        value = fileName,
                        onValueChange = { fileName = it },
                        label = { Text("Relative Path") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = fileBody,
                        onValueChange = { fileBody = it },
                        label = { Text("Initial Content") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    onCreateFile(fileName, fileBody)
                    showNewFileDialog = false
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showNewFileDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun WorkspaceConsoleTab(
    workspaceRoot: String,
    history: List<ConsoleCommandRecord>,
    onRunCommand: (String) -> Unit
) {
    var cmdInput by remember { mutableStateOf("git status --short") }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
    ) {
        BentoTile(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "CWD · $workspaceRoot",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(NexaSpacing.xs))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = cmdInput,
                    onValueChange = { cmdInput = it },
                    singleLine = true,
                    textStyle = MonoCodeStyle,
                    shape = RoundedCornerShape(NexaRadius.lg),
                    label = { Text("Command & args") },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("console_command_input")
                )
                Button(
                    onClick = { onRunCommand(cmdInput) },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 54.dp, minHeight = 54.dp)
                        .testTag("console_run_button")
                ) {
                    Icon(Icons.Outlined.PlayArrow, contentDescription = "Run")
                }
            }
            Spacer(Modifier.height(NexaSpacing.xs))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                val presets = listOf(
                    "ls -la" to "ls -la",
                    "git status" to "git status --short",
                    "git diff" to "git diff --stat",
                    "git log" to "git log -n 5 --oneline",
                    "worktrees" to "git worktree list"
                )
                items(presets) { (label, cmd) ->
                    OutlinedButton(
                        onClick = { onRunCommand(cmd) },
                        shape = RoundedCornerShape(NexaRadius.pill)
                    ) {
                        Text(label, maxLines = 1)
                    }
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            items(history, key = { it.id }) { item ->
                TerminalOutputBlock(
                    title = "$ ${item.command}  (${item.result.durationMs}ms)",
                    stdout = item.result.stdout,
                    stderr = item.result.stderr,
                    exitCode = item.result.exitCode
                )
            }
        }
    }
}
