package com.example.ui.screens

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Save
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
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
import com.example.core.database.AgentEntity
import com.example.core.database.AgentMessageEntity
import com.example.core.database.ChatSessionEntity
import com.example.core.database.CustomEndpointEntity
import com.example.core.database.ExternalToolEntity
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.model.AgentPermissionPreset
import com.example.core.model.TaskPriority
import com.example.core.model.TaskStatus
import com.example.device.AttachmentKind
import com.example.device.ChatAttachmentItem
import com.example.device.WorkspaceFileNode
import com.example.orchestration.AgentHandoffPackage
import com.example.orchestration.OrchestrationRunState
import com.example.orchestration.PlanVersionSnapshot
import com.example.orchestration.SteeringInstructionRecord
import com.example.orchestration.SteeringType
import com.example.orchestration.WorkspaceCheckpointSnapshot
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
    allWorkspaces: List<WorkspaceEntity> = listOf(workspace),
    sessions: List<ChatSessionEntity> = emptyList(),
    activeSession: ChatSessionEntity? = null,
    availableAgents: List<AgentEntity> = emptyList(),
    externalTools: List<ExternalToolEntity> = emptyList(),
    messages: List<AgentMessageEntity>,
    tasks: List<TaskEntity>,
    files: List<WorkspaceFileNode>,
    editorState: WorkspaceFileEditorState,
    consoleHistory: List<ConsoleCommandRecord>,
    runState: OrchestrationRunState,
    steeringRecords: List<SteeringInstructionRecord> = emptyList(),
    planVersions: List<PlanVersionSnapshot> = emptyList(),
    activeConstraints: List<String> = emptyList(),
    agentHandoffs: List<AgentHandoffPackage> = emptyList(),
    latestCheckpoint: WorkspaceCheckpointSnapshot? = null,
    pendingRollbackConfirmation: SteeringInstructionRecord? = null,
    pendingAttachments: List<ChatAttachmentItem> = emptyList(),
    recentAttachments: List<ChatAttachmentItem> = emptyList(),
    attachmentError: String? = null,
    onAddUriAttachments: (List<Uri>, AttachmentKind) -> Unit = { _, _ -> },
    onAddFolderUriAttachment: (Uri) -> Unit = {},
    onAddWorkspaceFileAttachment: (WorkspaceFileNode) -> Unit = {},
    onAddRecentAttachment: (ChatAttachmentItem) -> Unit = {},
    onRemovePendingAttachment: (String) -> Unit = {},
    onClearAttachmentError: () -> Unit = {},
    permissionPreset: AgentPermissionPreset = AgentPermissionPreset.ASK_PERMISSION,
    onSelectPermissionPreset: (AgentPermissionPreset) -> Unit = {},
    onSelectWorkspace: (String) -> Unit = {},
    onSelectSession: (String) -> Unit = {},
    onCreateSession: (title: String, selectedAgent: AgentEntity?) -> Unit = { _, _ -> },
    onDeleteSession: (String) -> Unit = {},
    onSelectSessionAgent: (AgentEntity?) -> Unit = {},
    onSelectAllSquad: () -> Unit = {},
    customEndpoints: List<CustomEndpointEntity> = emptyList(),
    discoveredOpenCodeModels: List<String> = emptyList(),
    discoveredEndpointModels: Map<String, List<String>> = emptyMap(),
    testingEndpointId: String? = null,
    isScanningModels: Boolean = false,
    onUpdateAgentModel: (AgentEntity, String) -> Unit = { _, _ -> },
    onUpdateAgentRuntimeAndEndpoint: (AgentEntity, String, String?) -> Unit = { _, _, _ -> },
    onUpdateAgentAcpScript: (AgentEntity, String) -> Unit = { _, _ -> },
    onTestAgentAcpScript: (AgentEntity, String, (String) -> Unit) -> Unit = { _, _, _ -> },
    onScanAvailableModels: () -> Unit = {},
    onTestCustomEndpoint: (String) -> Unit = {},
    probingMcpSlug: String? = null,
    onInstallMcpTemplate: (McpServerTemplate, String) -> Unit = { _, _ -> },
    onStartMcpOAuthLogin: (
        template: McpServerTemplate?,
        existingTool: ExternalToolEntity?,
        endpointUrl: String,
        clientId: String,
        clientSecret: String,
        bearerToken: String
    ) -> Unit = { tpl, _, _, _, _, token ->
        if (tpl != null) onInstallMcpTemplate(tpl, token)
    },
    onProbeMcpServer: (ExternalToolEntity) -> Unit = {},
    onDisconnectMcpServer: (ExternalToolEntity) -> Unit = {},
    onAddCustomMcp: (name: String, binary: String, args: String, envVar: String, description: String) -> Unit = { _, _, _, _, _ -> },
    onAddCustomRemoteMcp: (
        name: String,
        transportType: String,
        endpointUrl: String,
        bearerToken: String,
        clientId: String,
        customHeaders: String,
        description: String,
        startOAuthImmediately: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onToggleMcpEnabled: (String, Boolean) -> Unit = { _, _ -> },
    onDeleteMcpTool: (ExternalToolEntity) -> Unit = {},
    onClearChat: () -> Unit = {},
    onDeleteTask: (String) -> Unit = {},
    onBack: () -> Unit,
    onSubmitGoal: (String) -> Unit,
    onSubmitSteering: (instruction: String, explicitType: SteeringType?, priority: TaskPriority, targetAgent: AgentEntity?) -> Unit = { _, _, _, _ -> },
    onPauseRun: () -> Unit = {},
    onResumeRun: () -> Unit = {},
    onCancelCurrentOperation: () -> Unit = {},
    onConfirmRollback: () -> Unit = {},
    onDismissRollback: () -> Unit = {},
    onRunSafeCalculatorExample: () -> Unit,
    onStopAll: () -> Unit,
    onRefreshFiles: () -> Unit,
    onOpenFile: (String) -> Unit,
    onUpdateDraft: (String) -> Unit,
    onSaveFile: () -> Unit,
    onRequestDeleteFile: (String) -> Unit,
    onCreateFile: (String, String) -> Unit,
    onRunConsoleCommand: (String) -> Unit,
    onUpdateWorkspaceDirectory: (String, Uri?) -> Unit = { _, _ -> },
    contentPadding: PaddingValues
) {
    BackHandler(onBack = onBack)

    LaunchedEffect(workspace.id) {
        onRefreshFiles()
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    var showClearChatConfirm by remember { mutableStateOf(false) }
    var showNewSessionDialog by remember { mutableStateOf(false) }
    var showSwitchProjectDialog by remember { mutableStateOf(false) }
    var showEditDirectoryDialog by remember { mutableStateOf(false) }
    var editDirDraftPath by remember(workspace.rootPath) { mutableStateOf(workspace.rootPath) }
    var editDirPickedUri by remember { mutableStateOf<Uri?>(null) }
    var showPlanSheet by remember { mutableStateOf(false) }
    var showAgentControlsSheet by remember { mutableStateOf(false) }
    var showAttachmentSheet by remember { mutableStateOf(false) }
    var showModelPickerDialog by remember { mutableStateOf(false) }
    var editingAcpAgent by remember { mutableStateOf<AgentEntity?>(null) }

    val projectDirPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            editDirPickedUri = treeUri
            val rawSeg = Uri.decode(treeUri.lastPathSegment.orEmpty())
            val authority = treeUri.authority.orEmpty()
            editDirDraftPath = when {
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
                else -> workspace.rootPath
            }
        }
    }

    // Composer state lifted here so AgentWorkspaceControlSheet can also prefill or trigger steering seamlessly
    var chatPrompt by remember { mutableStateOf("") }
    var isSteeringModeForced by remember { mutableStateOf(false) }
    var selectedSteeringType by remember { mutableStateOf<SteeringType?>(null) }
    var selectedTargetAgent by remember(availableAgents) {
        mutableStateOf(availableAgents.firstOrNull())
    }

    // Android Storage Access Framework & Photo Picker Launchers (Zero broad storage permissions)
    val filesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddUriAttachments(uris, AttachmentKind.FILE)
        }
    }

    val photosPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddUriAttachments(uris, AttachmentKind.PHOTO)
        }
    }

    val videosPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia()
    ) { uris ->
        if (uris.isNotEmpty()) {
            onAddUriAttachments(uris, AttachmentKind.VIDEO)
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri ->
        if (treeUri != null) {
            onAddFolderUriAttachment(treeUri)
        }
    }

    val enabledMcpTools = remember(externalTools) {
        externalTools.filter {
            it.enabled && (it.category.contains("MCP", ignoreCase = true) || it.slug.endsWith("-mcp"))
        }
    }
    val mcpCount = enabledMcpTools.size
    val workspacePlanVersions = remember(planVersions, workspace.id) {
        planVersions.filter { it.workspaceId == workspace.id }.sortedBy { it.versionNumber }
    }
    val workspaceSteeringRecords = remember(steeringRecords, workspace.id) {
        steeringRecords.filter { it.workspaceId == workspace.id }
    }
    val workspaceHandoffs = remember(agentHandoffs, workspace.id) {
        agentHandoffs.filter { it.workspaceId == workspace.id }
    }
    val latestPlanVersionNum = workspacePlanVersions.lastOrNull()?.versionNumber ?: runState.currentPlanVersion

    val isAllSquadSelected = activeSession?.selectedAgentId == com.example.orchestration.OrchestrationEngine.ALL_SQUAD_AGENT_ID
    val selectedSessionAgent = remember(activeSession?.selectedAgentId, availableAgents) {
        activeSession?.selectedAgentId
            ?.takeIf { it != com.example.orchestration.OrchestrationEngine.ALL_SQUAD_AGENT_ID }
            ?.let { id -> availableAgents.firstOrNull { it.id == id } }
    }
    val workspaceSquadAgents = remember(workspace.defaultTeamId, availableAgents) {
        availableAgents.filter { it.teamId == workspace.defaultTeamId }.ifEmpty { availableAgents }
    }
    val defaultTeamCoordinator = remember(workspaceSquadAgents) {
        workspaceSquadAgents.firstOrNull { it.role == "COORDINATOR" }
            ?: workspaceSquadAgents.firstOrNull()
    }
    val activeModelAgent = selectedSessionAgent ?: defaultTeamCoordinator
    val activeAgentName = when {
        isAllSquadSelected -> "Semua Squad (${workspaceSquadAgents.size} Agent)"
        selectedSessionAgent != null -> selectedSessionAgent.name
        else -> defaultTeamCoordinator?.name ?: "Atlas Coordinator"
    }
    val activeAgentRole = when {
        isAllSquadSelected -> "Paralel"
        selectedSessionAgent != null -> selectedSessionAgent.role
        else -> "Auto Squad"
    }

    val tabs = listOf("Chat", "MCP ($mcpCount)", "Files", "Plan (${tasks.size})", "Console")

    Column(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime.union(WindowInsets.navigationBars))
            .padding(
                top = contentPadding.calculateTopPadding(),
                bottom = 8.dp
            )
    ) {
        // 1. Project Header with Project Name, Directory Info & Menu / Controls Button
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
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(vertical = 2.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(NexaRadius.sm))
                        .clickable(enabled = allWorkspaces.size > 1) { showSwitchProjectDialog = true }
                ) {
                    Text(
                        text = workspace.name,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (allWorkspaces.size > 1) {
                        Text(
                            text = "▾",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(NexaRadius.sm))
                        .clickable {
                            editDirDraftPath = workspace.rootPath
                            editDirPickedUri = null
                            showEditDirectoryDialog = true
                        }
                        .testTag("workspace_header_directory_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.FolderOpen,
                        contentDescription = "Ubah Direktori Project",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = workspace.rootPath,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (selectedTab == 0 && (messages.isNotEmpty() || sessions.size > 1) && !runState.isRunning) {
                TactileGlassCircleButton(
                    icon = Icons.Outlined.DeleteOutline,
                    contentDescription = "Hapus / Bersihkan Sesi Chat",
                    onClick = { showClearChatConfirm = true },
                    size = 44.dp,
                    tint = LocalNexaColors.current.danger,
                    accentColor = LocalNexaColors.current.danger,
                    modifier = Modifier.testTag("workspace_clear_chat_button")
                )
            }
            TactileGlassCircleButton(
                icon = Icons.Outlined.Tune,
                contentDescription = "Menu Agent, Steering & Pengaturan Project",
                onClick = { showAgentControlsSheet = true },
                size = 44.dp,
                active = runState.isRunning || activeConstraints.isNotEmpty(),
                modifier = Modifier.testTag("workspace_agent_controls_menu_button")
            )
        }

        // 2. Simple Primary Navigation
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
                workspace = workspace,
                activeSession = activeSession,
                activeAgentName = activeAgentName,
                activeAgentRole = activeAgentRole,
                squadAgents = workspaceSquadAgents,
                activeModelAgent = activeModelAgent,
                isAllSquadSelected = isAllSquadSelected,
                onSelectAllSquad = onSelectAllSquad,
                onSelectSessionAgent = onSelectSessionAgent,
                onOpenModelPicker = { showModelPickerDialog = true },
                enabledMcpTools = enabledMcpTools,
                messages = messages,
                runState = runState,
                steeringRecords = workspaceSteeringRecords,
                latestPlanVersionNumber = latestPlanVersionNum,
                activeConstraintsCount = activeConstraints.size,
                prompt = chatPrompt,
                onPromptChange = { chatPrompt = it },
                pendingAttachments = pendingAttachments,
                attachmentError = attachmentError,
                onRemoveAttachment = onRemovePendingAttachment,
                onDismissAttachmentError = onClearAttachmentError,
                onOpenAttachmentSheet = { showAttachmentSheet = true },
                onOpenAgentControlSheet = { showAgentControlsSheet = true },
                onOpenPlanSheet = { showPlanSheet = true },
                isSteeringModeForced = isSteeringModeForced,
                selectedSteeringType = selectedSteeringType,
                onClearSteeringMode = {
                    isSteeringModeForced = false
                    selectedSteeringType = null
                },
                selectedTargetAgent = selectedTargetAgent,
                onSubmitGoal = onSubmitGoal,
                onSubmitSteering = onSubmitSteering,
                onStopOrCancelRun = {
                    if (runState.isRunning) {
                        onCancelCurrentOperation()
                    } else {
                        onStopAll()
                    }
                }
            )
            1 -> WorkspaceMcpTab(
                workspaceName = workspace.name,
                workspaceRootPath = workspace.rootPath,
                externalTools = externalTools,
                probingMcpSlug = probingMcpSlug,
                onInstallMcpTemplate = onInstallMcpTemplate,
                onStartMcpOAuthLogin = onStartMcpOAuthLogin,
                onProbeMcpServer = onProbeMcpServer,
                onDisconnectMcpServer = onDisconnectMcpServer,
                onAddCustomMcp = onAddCustomMcp,
                onAddCustomRemoteMcp = onAddCustomRemoteMcp,
                onToggleToolEnabled = onToggleMcpEnabled,
                onDeleteTool = onDeleteMcpTool,
                onUseMcpInChat = { samplePrompt ->
                    selectedTab = 0
                    onSubmitGoal(samplePrompt)
                }
            )
            2 -> WorkspaceFilesTab(
                files = files,
                editorState = editorState,
                onOpenFile = onOpenFile,
                onUpdateDraft = onUpdateDraft,
                onSaveFile = onSaveFile,
                onRequestDeleteFile = onRequestDeleteFile,
                onCreateFile = onCreateFile
            )
            3 -> WorkspaceTasksTab(
                tasks = tasks,
                planVersions = workspacePlanVersions,
                activeConstraints = activeConstraints,
                steeringRecords = workspaceSteeringRecords,
                handoffs = workspaceHandoffs,
                onDeleteTask = onDeleteTask
            )
            4 -> WorkspaceConsoleTab(
                workspaceRoot = workspace.rootPath,
                history = consoleHistory,
                onRunCommand = onRunConsoleCommand
            )
        }
    }

    // Bottom Sheet 1: Comprehensive Agent Status, Squad, Plan, Steering & Permission Controls
    if (showAgentControlsSheet) {
        AgentWorkspaceControlSheet(
            activeAgentName = activeAgentName,
            activeAgentRole = activeAgentRole,
            sessions = sessions,
            activeSession = activeSession,
            availableAgents = availableAgents,
            enabledMcpTools = enabledMcpTools,
            mcpCount = mcpCount,
            runState = runState,
            planVersions = workspacePlanVersions,
            activeConstraints = activeConstraints,
            steeringRecords = workspaceSteeringRecords,
            handoffs = workspaceHandoffs,
            permissionPreset = permissionPreset,
            onSelectPermissionPreset = onSelectPermissionPreset,
            onSelectSession = onSelectSession,
            onOpenNewSessionDialog = { showNewSessionDialog = true },
            onSelectSessionAgent = onSelectSessionAgent,
            onPauseRun = onPauseRun,
            onResumeRun = onResumeRun,
            onStopRun = onStopAll,
            onCancelCurrentOperation = onCancelCurrentOperation,
            onTriggerSteeringAction = { type, instruction, targetAgent ->
                selectedTab = 0
                if (runState.isRunning) {
                    onSubmitSteering(instruction, type, TaskPriority.HIGH, targetAgent)
                } else {
                    isSteeringModeForced = true
                    selectedSteeringType = type
                    if (targetAgent != null) {
                        selectedTargetAgent = targetAgent
                    }
                    chatPrompt = instruction
                }
            },
            onAuditFolderProject = {
                selectedTab = 0
                onSubmitGoal("Inspect project files, check bridge capabilities, and prepare a status review.")
            },
            onRunSafeCalculatorExample = {
                selectedTab = 0
                onRunSafeCalculatorExample()
            },
            onOpenMcpTab = { selectedTab = 1 },
            onOpenFullPlanSheet = { showPlanSheet = true },
            onDismiss = { showAgentControlsSheet = false }
        )
    }

    // Bottom Sheet 2: Attachment Picker Bottom Sheet (Files, Photos, Videos, Folders, Workspace Files, Recent Files)
    if (showAttachmentSheet) {
        AttachmentPickerBottomSheet(
            workspaceName = workspace.name,
            workspaceFiles = files,
            recentAttachments = recentAttachments,
            onPickSafFiles = {
                filesPickerLauncher.launch(arrayOf("*/*"))
            },
            onPickPhotos = {
                photosPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            },
            onPickVideos = {
                videosPickerLauncher.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                )
            },
            onPickSafFolder = {
                folderPickerLauncher.launch(null)
            },
            onAttachWorkspaceFile = { node ->
                onAddWorkspaceFileAttachment(node)
            },
            onAttachRecentFile = { item ->
                onAddRecentAttachment(item)
            },
            onDismiss = { showAttachmentSheet = false }
        )
    }

    if (showPlanSheet) {
        PlanVersionModalBottomSheet(
            planVersions = workspacePlanVersions,
            activeConstraints = activeConstraints,
            steeringRecords = workspaceSteeringRecords,
            handoffs = workspaceHandoffs,
            onDismiss = { showPlanSheet = false }
        )
    }

    if (pendingRollbackConfirmation != null) {
        RollbackCheckpointConfirmationDialog(
            pendingRecord = pendingRollbackConfirmation,
            latestCheckpoint = latestCheckpoint,
            onConfirm = onConfirmRollback,
            onDismiss = onDismissRollback
        )
    }

    if (showNewSessionDialog) {
        var sessionTitle by remember { mutableStateOf("") }
        var chosenAgent by remember { mutableStateOf<AgentEntity?>(null) }

        AlertDialog(
            onDismissRequest = { showNewSessionDialog = false },
            title = { Text("Buat Sesi Chat Baru") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    Text(
                        text = "Sesi chat baru di folder '${workspace.name}'. Kamu bebas memilih Agent spesifik atau seluruh Squad.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = sessionTitle,
                        onValueChange = { sessionTitle = it },
                        label = { Text("Nama Sesi (opsional, misal: Setup MCP GitHub)") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("new_session_title_input")
                    )
                    Text("Pilih Agent / Bot untuk Sesi Ini:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        item {
                            FilterChip(
                                selected = chosenAgent == null,
                                onClick = { chosenAgent = null },
                                label = { Text("Auto (Semua Squad)") }
                            )
                        }
                        items(availableAgents, key = { it.id }) { agent ->
                            FilterChip(
                                selected = chosenAgent?.id == agent.id,
                                onClick = { chosenAgent = agent },
                                label = { Text("${agent.name} · ${agent.role}") }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onCreateSession(sessionTitle, chosenAgent)
                        showNewSessionDialog = false
                    },
                    modifier = Modifier.testTag("confirm_create_session_button")
                ) {
                    Text("Buat Sesi")
                }
            },
            dismissButton = {
                TextButton(onClick = { showNewSessionDialog = false }) { Text("Batal") }
            }
        )
    }

    if (showEditDirectoryDialog) {
        val slugPreview = workspace.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "project" }
        AlertDialog(
            onDismissRequest = { showEditDirectoryDialog = false },
            title = { Text("Pilih Direktori Project · ${workspace.name}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    Text(
                        text = "Pilih direktori kerja untuk '${workspace.name}'. Semua perintah agent dan terminal di project ini akan dijalankan di folder ini:",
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
                            .testTag("detail_edit_directory_input")
                    )
                    OutlinedButton(
                        onClick = { projectDirPickerLauncher.launch(null) },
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
                        if (editDirDraftPath.isNotBlank() || editDirPickedUri != null) {
                            onUpdateWorkspaceDirectory(editDirDraftPath.trim(), editDirPickedUri)
                        }
                        showEditDirectoryDialog = false
                    }
                ) {
                    Text("Simpan Direktori")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDirectoryDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }

    if (showSwitchProjectDialog) {
        AlertDialog(
            onDismissRequest = { showSwitchProjectDialog = false },
            title = { Text("Pilih Project Direktori") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    allWorkspaces.forEach { ws ->
                        Surface(
                            shape = RoundedCornerShape(NexaRadius.md),
                            color = if (ws.id == workspace.id) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(NexaRadius.md))
                                .clickable {
                                    onSelectWorkspace(ws.id)
                                    showSwitchProjectDialog = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(NexaSpacing.sm)) {
                                Text(ws.name, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = ws.rootPath,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showSwitchProjectDialog = false }) { Text("Tutup") }
            }
        )
    }

    if (showClearChatConfirm) {
        val currentSessionTitle = activeSession?.title ?: "Sesi Ini"
        AlertDialog(
            onDismissRequest = { showClearChatConfirm = false },
            title = { Text("Hapus / Bersihkan Sesi '$currentSessionTitle'?") },
            text = {
                Text("Kamu bisa membersihkan isi pesan di '$currentSessionTitle' atau menghapus sesi chat ini. File project sama sekali tidak terpengaruh.")
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (sessions.size > 1 && activeSession != null) {
                        OutlinedButton(
                            onClick = {
                                onDeleteSession(activeSession.id)
                                showClearChatConfirm = false
                            },
                            modifier = Modifier.testTag("confirm_delete_session_button")
                        ) {
                            Text("Hapus Sesi")
                        }
                    }
                    Button(
                        onClick = {
                            onClearChat()
                            showClearChatConfirm = false
                        },
                        modifier = Modifier.testTag("confirm_clear_chat_button")
                    ) {
                        Text("Bersihkan Pesan")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearChatConfirm = false }) { Text("Batal") }
            }
        )
    }

    if (showModelPickerDialog) {
        var targetAgentForModel by remember(activeModelAgent, workspaceSquadAgents) {
            mutableStateOf(activeModelAgent ?: workspaceSquadAgents.firstOrNull())
        }
        var selectedRuntimeDraft by remember(targetAgentForModel?.id, targetAgentForModel?.runtimeId) {
            mutableStateOf(targetAgentForModel?.runtimeId ?: "rt_antigravity_cli")
        }
        var selectedEndpointDraftId by remember(targetAgentForModel?.id, targetAgentForModel?.customEndpointId, customEndpoints) {
            mutableStateOf(
                targetAgentForModel?.customEndpointId
                    ?: customEndpoints.firstOrNull { it.isDefault }?.id
                    ?: customEndpoints.firstOrNull()?.id
            )
        }
        var modelDraft by remember(
            targetAgentForModel?.id,
            targetAgentForModel?.modelLabel,
            targetAgentForModel?.customEndpointId
        ) {
            val cur = targetAgentForModel?.modelLabel.orEmpty()
            mutableStateOf(
                if (cur.contains(" ") || cur.contains("(") || cur.equals("default", ignoreCase = true) ||
                    cur.equals("Runtime default", ignoreCase = true)
                ) "" else cur
            )
        }
        val isOcAgent = selectedRuntimeDraft.contains("opencode", ignoreCase = true)
        val isApiAgent = selectedRuntimeDraft == "rt_custom_api"
        val chosenEndpoint = selectedEndpointDraftId?.let { eid -> customEndpoints.firstOrNull { it.id == eid } }
        val discoveredEpModels = selectedEndpointDraftId?.let { discoveredEndpointModels[it] }.orEmpty()

        val modelChoices = remember(
            selectedRuntimeDraft,
            selectedEndpointDraftId,
            discoveredOpenCodeModels,
            discoveredEpModels
        ) {
            when {
                isApiAgent -> (listOfNotNull(
                    "Default",
                    chosenEndpoint?.defaultModel?.takeIf { it.isNotBlank() }
                ) + discoveredEpModels + listOf(
                    "gpt-4o",
                    "claude-sonnet-4-5",
                    "gemini-2.5-pro",
                    "gemini-2.5-flash",
                    "deepseek-chat"
                )).distinct()

                isOcAgent -> (listOf("Default") + discoveredOpenCodeModels + listOf(
                    "opencode/big-pickle",
                    "opencode/glm-4.7-free",
                    "google/gemini-2.5-pro",
                    "google/gemini-2.5-flash",
                    "anthropic/claude-sonnet-4-5",
                    "openai/gpt-4o"
                )).distinct()

                else -> listOf(
                    "Default",
                    "gemini-2.5-pro",
                    "gemini-2.5-flash",
                    "claude-sonnet-4-5",
                    "claude-opus-4-6",
                    "gpt-4o"
                )
            }
        }

        AlertDialog(
            onDismissRequest = { showModelPickerDialog = false },
            title = { Text("Ganti Runtime & Model AI") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    Text(
                        text = "Pilih agent, runtime (CLI atau Custom HTTP API), dan model yang dipakai:",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (workspaceSquadAgents.size > 1) {
                        Text("Agent:", style = MaterialTheme.typography.labelLarge)
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(workspaceSquadAgents, key = { it.id }) { ag ->
                                val rtShort = when {
                                    ag.runtimeId == "rt_custom_api" || !ag.customEndpointId.isNullOrBlank() -> "API"
                                    ag.runtimeId.contains("opencode", ignoreCase = true) -> "OpenCode"
                                    ag.runtimeId == "rt_custom_acp" -> "ACP"
                                    else -> "agy"
                                }
                                FilterChip(
                                    selected = targetAgentForModel?.id == ag.id,
                                    onClick = { targetAgentForModel = ag },
                                    label = { Text("${ag.name} ($rtShort)") }
                                )
                            }
                        }
                    }

                    Text("Runtime Eksekusi:", style = MaterialTheme.typography.labelLarge)
                    val quickRuntimes = listOf(
                        "rt_antigravity_cli" to "Antigravity CLI",
                        "rt_opencode" to "OpenCode (Debian)",
                        "rt_custom_acp" to "Custom ACP Script",
                        "rt_custom_api" to "Custom HTTP API"
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(quickRuntimes) { (rtId, rtTitle) ->
                            val isSelected = if (rtId == "rt_antigravity_cli") {
                                selectedRuntimeDraft.startsWith("rt_antigravity")
                            } else {
                                selectedRuntimeDraft == rtId
                            }
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    selectedRuntimeDraft = rtId
                                    if (rtId == "rt_custom_api" && chosenEndpoint != null && chosenEndpoint.defaultModel.isNotBlank() && modelDraft.isBlank()) {
                                        modelDraft = chosenEndpoint.defaultModel
                                    }
                                },
                                label = { Text(rtTitle) }
                            )
                        }
                    }

                    if (isApiAgent) {
                        Text("Custom API Endpoint:", style = MaterialTheme.typography.labelLarge)
                        if (customEndpoints.isEmpty()) {
                            Text(
                                text = "Belum ada Custom Endpoint. Tambahkan dulu di tab Access -> Custom AI Endpoints.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(customEndpoints, key = { it.id }) { ep ->
                                    FilterChip(
                                        selected = ep.id == selectedEndpointDraftId,
                                        onClick = {
                                            selectedEndpointDraftId = ep.id
                                            if (ep.defaultModel.isNotBlank()) {
                                                modelDraft = ep.defaultModel
                                            }
                                        },
                                        label = { Text(ep.name) }
                                    )
                                }
                            }
                            if (selectedEndpointDraftId != null) {
                                OutlinedButton(
                                    onClick = { onTestCustomEndpoint(selectedEndpointDraftId!!) },
                                    enabled = testingEndpointId == null,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("fetch_endpoint_models_dialog_button")
                                ) {
                                    Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (testingEndpointId == selectedEndpointDraftId) "Mengambil model dari endpoint..."
                                        else "Ambil Daftar Model Endpoint (${discoveredEpModels.size})"
                                    )
                                }
                            }
                        }
                    }

                    if (isOcAgent) {
                        OutlinedButton(
                            onClick = onScanAvailableModels,
                            enabled = !isScanningModels,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scan_opencode_models_button")
                        ) {
                            Icon(Icons.Outlined.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (isScanningModels) "Memindai model dari Debian..." else "Scan Model dari OpenCode CLI")
                        }
                    }
                    Text("Pilih Preset / Model Terdeteksi:", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(modelChoices) { choice ->
                            val isChosen = if (choice == "Default") {
                                modelDraft.isBlank()
                            } else {
                                modelDraft.equals(choice, ignoreCase = true)
                            }
                            FilterChip(
                                selected = isChosen,
                                onClick = {
                                    modelDraft = if (choice == "Default") "" else choice
                                },
                                label = { Text(choice) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        label = { Text("Model ID Kustom (kosongkan = Default)") },
                        placeholder = {
                            Text(
                                when {
                                    isApiAgent -> chosenEndpoint?.defaultModel?.ifBlank { "gpt-4o" } ?: "gpt-4o"
                                    isOcAgent -> "Contoh: google/gemini-2.5-pro"
                                    else -> "Contoh: gemini-2.5-pro"
                                }
                            )
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("custom_model_id_input")
                    )

                    if (!isApiAgent && targetAgentForModel != null) {
                        OutlinedButton(
                            onClick = {
                                editingAcpAgent = targetAgentForModel?.copy(runtimeId = selectedRuntimeDraft)
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("chat_edit_acp_script_button")
                        ) {
                            Text(
                                if (!targetAgentForModel?.customAcpScript.isNullOrBlank()) {
                                    "Edit Script Protocol ACP (Kustom Aktif)"
                                } else {
                                    "Edit Script Protocol ACP / CLI"
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        targetAgentForModel?.let { ag ->
                            val nextEpId = if (isApiAgent) selectedEndpointDraftId else null
                            if (selectedRuntimeDraft != ag.runtimeId || nextEpId != ag.customEndpointId) {
                                onUpdateAgentRuntimeAndEndpoint(ag, selectedRuntimeDraft, nextEpId)
                            }
                            val nextModel = modelDraft.trim().ifBlank {
                                if (isApiAgent) chosenEndpoint?.defaultModel?.ifBlank { "Default" } ?: "Default" else "Default"
                            }
                            onUpdateAgentModel(ag.copy(runtimeId = selectedRuntimeDraft, customEndpointId = nextEpId), nextModel)
                        }
                        showModelPickerDialog = false
                    },
                    modifier = Modifier.testTag("confirm_save_model_button")
                ) {
                    Text("Simpan")
                }
            },
            dismissButton = {
                TextButton(onClick = { showModelPickerDialog = false }) { Text("Batal") }
            }
        )
    }

    editingAcpAgent?.let { acpTarget ->
        AcpProtocolScriptEditorDialog(
            agent = acpTarget,
            onSaveScript = { target, newScript ->
                onUpdateAgentAcpScript(target, newScript)
            },
            onTestScript = { target, draftScript, onResult ->
                onTestAgentAcpScript(target, draftScript, onResult)
            },
            onDismiss = { editingAcpAgent = null }
        )
    }
}

@Composable
private fun WorkspaceChatTab(
    workspace: WorkspaceEntity,
    activeSession: ChatSessionEntity?,
    activeAgentName: String,
    activeAgentRole: String,
    squadAgents: List<AgentEntity>,
    activeModelAgent: AgentEntity?,
    isAllSquadSelected: Boolean,
    onSelectAllSquad: () -> Unit,
    onSelectSessionAgent: (AgentEntity?) -> Unit,
    onOpenModelPicker: () -> Unit,
    enabledMcpTools: List<ExternalToolEntity>,
    messages: List<AgentMessageEntity>,
    runState: OrchestrationRunState,
    steeringRecords: List<SteeringInstructionRecord>,
    latestPlanVersionNumber: Int,
    activeConstraintsCount: Int,
    prompt: String,
    onPromptChange: (String) -> Unit,
    pendingAttachments: List<ChatAttachmentItem>,
    attachmentError: String?,
    onRemoveAttachment: (String) -> Unit,
    onDismissAttachmentError: () -> Unit,
    onOpenAttachmentSheet: () -> Unit,
    onOpenAgentControlSheet: () -> Unit,
    onOpenPlanSheet: () -> Unit,
    isSteeringModeForced: Boolean,
    selectedSteeringType: SteeringType?,
    onClearSteeringMode: () -> Unit,
    selectedTargetAgent: AgentEntity?,
    onSubmitGoal: (String) -> Unit,
    onSubmitSteering: (instruction: String, explicitType: SteeringType?, priority: TaskPriority, targetAgent: AgentEntity?) -> Unit,
    onStopOrCancelRun: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
    ) {
        // 1. Compact Single-Bar Agent Status Indicator (e.g., "● Atlas Coordinator · Ready · Plan v1")
        CompactAgentStatusBar(
            activeAgentName = activeAgentName,
            activeAgentRole = activeAgentRole,
            sessionTitle = activeSession?.title ?: "Sesi Utama",
            runState = runState,
            enabledMcpTools = enabledMcpTools,
            latestPlanVersionNumber = latestPlanVersionNumber,
            activeConstraintsCount = activeConstraintsCount,
            onOpenControlSheet = onOpenAgentControlSheet,
            onOpenPlanSheet = onOpenPlanSheet
        )

        // 1b. Quick Agent & Model Switcher Strip (1-tap switch between Semua Squad, Auto, agy, opencode, and Model)
        val currentModelShort = activeModelAgent?.modelLabel?.takeIf {
            it.isNotBlank() && !it.contains(" ") && !it.contains("(") && !it.equals("default", ignoreCase = true)
        } ?: "Default"
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            item(key = "chip_model_picker") {
                FilterChip(
                    selected = currentModelShort != "Default",
                    onClick = onOpenModelPicker,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Memory,
                            contentDescription = "Ganti Model AI",
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = {
                        Text(
                            text = "Model: $currentModelShort ▾",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("chat_quick_model_chip")
                )
            }
            item(key = "chip_all_squad") {
                FilterChip(
                    selected = isAllSquadSelected,
                    onClick = onSelectAllSquad,
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Outlined.Groups,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = { Text("Semua Squad") },
                    modifier = Modifier.testTag("chat_quick_all_squad_chip")
                )
            }
            item(key = "chip_auto_squad") {
                FilterChip(
                    selected = activeSession?.selectedAgentId == null,
                    onClick = { onSelectSessionAgent(null) },
                    label = { Text("Auto") },
                    modifier = Modifier.testTag("chat_quick_auto_chip")
                )
            }
            items(squadAgents, key = { it.id }) { ag ->
                val rtBadge = when {
                    ag.runtimeId == "rt_custom_api" || !ag.customEndpointId.isNullOrBlank() -> "api"
                    ag.runtimeId.contains("opencode", ignoreCase = true) -> "opencode"
                    ag.runtimeId == "rt_custom_acp" -> "acp"
                    else -> "agy"
                }
                FilterChip(
                    selected = activeSession?.selectedAgentId == ag.id,
                    onClick = { onSelectSessionAgent(ag) },
                    label = { Text("${ag.name} · $rtBadge") },
                    modifier = Modifier.testTag("chat_quick_agent_${ag.id}")
                )
            }
        }

        // 2. Primary Conversation Area
        val listState = rememberLazyListState()
        LaunchedEffect(messages.size) {
            if (messages.isNotEmpty()) {
                listState.animateScrollToItem(messages.lastIndex)
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            if (messages.isEmpty()) {
                item {
                    BentoTile(modifier = Modifier.fillMaxWidth()) {
                        EmptyStatePanel(
                            icon = Icons.Outlined.SmartToy,
                            title = "$activeAgentName Siap",
                            message = "Ketik tugas di bawah atau tekan '+' untuk melampirkan file, foto, video, atau folder project. Tekan bar status di atas untuk mengatur agent, steering, plan, atau permission."
                        )
                    }
                }
            }
            items(messages, key = { it.id }) { msg ->
                ChatAndSteeringMessageItem(
                    msg = msg,
                    steeringRecords = steeringRecords,
                    onOpenPlanSheet = onOpenPlanSheet
                )
            }
        }

        // 3. Composer with Attachment ("+") & Send / Stop
        PrecisionAttachmentComposerBar(
            prompt = prompt,
            onPromptChange = onPromptChange,
            pendingAttachments = pendingAttachments,
            attachmentError = attachmentError,
            onRemoveAttachment = onRemoveAttachment,
            onDismissAttachmentError = onDismissAttachmentError,
            onOpenAttachmentSheet = onOpenAttachmentSheet,
            runState = runState,
            isSteeringModeForced = isSteeringModeForced,
            selectedSteeringType = selectedSteeringType,
            onClearSteeringMode = onClearSteeringMode,
            selectedTargetAgent = selectedTargetAgent,
            onSubmitGoal = onSubmitGoal,
            onSubmitSteering = onSubmitSteering,
            onStopOrCancelRun = onStopOrCancelRun
        )
    }
}

@Composable
private fun WorkspaceTasksTab(
    tasks: List<TaskEntity>,
    planVersions: List<PlanVersionSnapshot>,
    activeConstraints: List<String>,
    steeringRecords: List<SteeringInstructionRecord>,
    handoffs: List<AgentHandoffPackage>,
    onDeleteTask: (String) -> Unit
) {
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
        item {
            PlanVersionHistorySection(
                planVersions = planVersions,
                activeConstraints = activeConstraints,
                steeringRecords = steeringRecords,
                handoffs = handoffs
            )
        }
        if (tasks.isEmpty()) {
            item {
                BentoTile(modifier = Modifier.fillMaxWidth()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.Description,
                        title = "No Tasks Created",
                        message = "Tasks generated by the Coordinator with dependencies, steering changes, and review status appear here."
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
                                IconButton(
                                    onClick = { onDeleteTask(task.id) },
                                    modifier = Modifier
                                        .defaultMinSize(minWidth = NexaTouchTarget.minSize, minHeight = NexaTouchTarget.minSize)
                                        .testTag("delete_task_${task.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteOutline,
                                        contentDescription = "Delete task ${task.title}",
                                        tint = nexaColors.danger,
                                        modifier = Modifier.size(NexaIconSize.sm)
                                    )
                                }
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
                val sessionTag = item.terminalSessionId.ifBlank { "term_session" }
                val timingTag = if (item.isRunning) "RUNNING..." else "${item.result.durationMs}ms"
                TerminalOutputBlock(
                    title = "[$sessionTag · ${item.agentName}] $ ${item.command}  ($timingTag)",
                    stdout = item.result.stdout,
                    stderr = item.result.stderr,
                    exitCode = item.result.exitCode
                )
            }
        }
    }
}
