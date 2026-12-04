package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Dashboard
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.ui.components.ActiveDeviceAccessBanner
import com.example.ui.components.GlassNavDestination
import com.example.ui.components.InteractiveLiquidGlassDock
import com.example.ui.components.ObsidianAtmosphereBackground
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.SettingsScreen
import com.example.ui.screens.SetupOnboardingScreen
import com.example.ui.screens.TeamsScreen
import com.example.ui.screens.WorkspaceDetailScreen
import com.example.ui.screens.WorkspacesScreen
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.LocalNexaUiConfig
import com.example.ui.theme.NexaAgentHubTheme
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

enum class NexaDestination(
    val route: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("home", "Home", Icons.Filled.Dashboard, Icons.Outlined.Dashboard),
    WORKSPACES("workspaces", "Projects", Icons.Filled.FolderOpen, Icons.Outlined.FolderOpen),
    TEAMS("teams", "Teams", Icons.Filled.Groups, Icons.Outlined.Groups),
    ACTIVITY("activity", "Activity", Icons.Filled.NotificationsActive, Icons.Outlined.NotificationsActive),
    SETTINGS("settings", "Access", Icons.Filled.Tune, Icons.Outlined.Tune)
}

@Composable
fun NexaAppRoot(viewModel: NexaViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val workspaces by viewModel.workspaces.collectAsStateWithLifecycle()
    val runtimes by viewModel.runtimes.collectAsStateWithLifecycle()
    val teams by viewModel.teams.collectAsStateWithLifecycle()
    val allAgents by viewModel.allAgents.collectAsStateWithLifecycle()
    val allTasks by viewModel.allTasks.collectAsStateWithLifecycle()
    val pendingApprovals by viewModel.pendingApprovals.collectAsStateWithLifecycle()
    val allApprovals by viewModel.allApprovals.collectAsStateWithLifecycle()
    val recentEvents by viewModel.recentEvents.collectAsStateWithLifecycle()
    val skills by viewModel.skills.collectAsStateWithLifecycle()
    val promptInstructions by viewModel.promptInstructions.collectAsStateWithLifecycle()
    val externalTools by viewModel.externalTools.collectAsStateWithLifecycle()
    val runState by viewModel.orchestrationRunState.collectAsStateWithLifecycle()
    val steeringRecords by viewModel.steeringRecords.collectAsStateWithLifecycle()
    val planVersions by viewModel.planVersions.collectAsStateWithLifecycle()
    val activeConstraintsByWorkspace by viewModel.activeConstraintsByWorkspace.collectAsStateWithLifecycle()
    val agentHandoffs by viewModel.agentHandoffs.collectAsStateWithLifecycle()
    val workspaceCheckpoints by viewModel.workspaceCheckpoints.collectAsStateWithLifecycle()
    val pendingRollbackConfirmation by viewModel.pendingRollbackConfirmation.collectAsStateWithLifecycle()
    val termuxStatus by viewModel.termuxStatus.collectAsStateWithLifecycle()
    val bridgeHealth by viewModel.bridgeHealth.collectAsStateWithLifecycle()
    val elevatedStatus by viewModel.elevatedStatus.collectAsStateWithLifecycle()
    val permissionSnapshot by viewModel.permissionSnapshot.collectAsStateWithLifecycle()
    val accessibilityState by viewModel.accessibilityState.collectAsStateWithLifecycle()
    val captureState by viewModel.screenCaptureState.collectAsStateWithLifecycle()
    val feasibilityMatrix by viewModel.feasibilityMatrix.collectAsStateWithLifecycle()
    val workspaceFiles by viewModel.workspaceFiles.collectAsStateWithLifecycle()
    val fileEditorState by viewModel.fileEditorState.collectAsStateWithLifecycle()
    val consoleHistory by viewModel.consoleHistory.collectAsStateWithLifecycle()
    val bridgeTokenPreview by viewModel.bridgeTokenPreview.collectAsStateWithLifecycle()
    val stopAllReport by viewModel.lastStopAllReport.collectAsStateWithLifecycle()
    val toastBanner by viewModel.toastBanner.collectAsStateWithLifecycle()
    val pendingAttachments by viewModel.pendingAttachments.collectAsStateWithLifecycle()
    val recentAttachments by viewModel.recentAttachments.collectAsStateWithLifecycle()
    val attachmentError by viewModel.attachmentError.collectAsStateWithLifecycle()
    val discoveredOpenCodeModels by viewModel.discoveredOpenCodeModels.collectAsStateWithLifecycle()
    val customEndpoints by viewModel.customEndpoints.collectAsStateWithLifecycle()
    val discoveredEndpointModels by viewModel.discoveredEndpointModels.collectAsStateWithLifecycle()
    val testingEndpointId by viewModel.testingEndpointId.collectAsStateWithLifecycle()
    val lastEndpointTestResult by viewModel.lastEndpointTestResult.collectAsStateWithLifecycle()
    val isScanningModels by viewModel.isScanningModels.collectAsStateWithLifecycle()
    val probingMcpSlug by viewModel.probingMcpSlug.collectAsStateWithLifecycle()

    var currentDestination by remember { mutableStateOf(NexaDestination.HOME) }
    var openWorkspaceId by remember { mutableStateOf<String?>(null) }
    var showStopAllConfirm by remember { mutableStateOf(false) }
    var showSetupWizardManually by remember { mutableStateOf(false) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(toastBanner) {
        toastBanner?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearBanner()
        }
    }

    NexaAgentHubTheme(
        themeMode = settings.themeMode,
        accentTheme = settings.accentTheme,
        liquidGlassEnabled = settings.liquidGlassEnabled,
        reducedMotion = settings.reducedMotion
    ) {
        val uiConfig = LocalNexaUiConfig.current
        val nexaColors = LocalNexaColors.current

        val dockDestinations = remember(pendingApprovals.size) {
            NexaDestination.entries.map { dest ->
                GlassNavDestination(
                    id = dest.route,
                    label = dest.label,
                    selectedIcon = dest.selectedIcon,
                    unselectedIcon = dest.unselectedIcon,
                    badgeCount = if (dest == NexaDestination.ACTIVITY) pendingApprovals.size else 0
                )
            }
        }

        val showOnboarding = settings.isHydrated && (!settings.onboardingCompleted || showSetupWizardManually)

        if (!settings.isHydrated) {
            Box(modifier = Modifier.fillMaxSize()) {
                ObsidianAtmosphereBackground()
            }
            return@NexaAgentHubTheme
        }

        if (showOnboarding) {
            Box(modifier = Modifier.fillMaxSize()) {
                SetupOnboardingScreen(
                    settings = settings,
                    termuxStatus = termuxStatus,
                    bridgeHealth = bridgeHealth,
                    permissionSnapshot = permissionSnapshot,
                    accessibilityState = accessibilityState,
                    onStorageTreeGranted = viewModel::onStorageTreeGranted,
                    onRefreshPermissions = viewModel::refreshPermissionSnapshot,
                    onToggleAccessibilityPaused = viewModel::toggleAccessibilityPaused,
                    onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                    onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                    onOpenAppSettings = viewModel::openAppDetailsSettings,
                    onRefreshBridge = viewModel::refreshTermuxAndBridge,
                    onLaunchTermux = viewModel::launchTermux,
                    onStartSavedBridgeViaRunCommand = viewModel::startSavedBridgeViaRunCommand,
                    onOneClickSetupLoopback = viewModel::oneClickSetupAndActivateLoopback,
                    onGetBridgeOnePasteInstaller = viewModel::getBridgeOnePasteInstaller,
                    onSetLinuxEnvironmentMode = viewModel::setLinuxEnvironmentMode,
                    onGetLinuxDistroSetupGuide = viewModel::getLinuxDistroSetupGuide,
                    onGetAntigravityGuide = viewModel::getAntigravitySetupGuide,
                    onGetOpenCodeGuide = viewModel::getOpenCodeSetupGuide,
                    onSetDeviceAccessMode = viewModel::setDeviceAccessMode,
                    onSetAgentPermissionPreset = viewModel::setAgentPermissionPreset,
                    onCompleteSetup = {
                        showSetupWizardManually = false
                        viewModel.setOnboardingCompleted(true)
                    }
                )
                SnackbarHost(
                    hostState = snackbarHostState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 84.dp)
                        .navigationBarsPadding()
                )
            }
            return@NexaAgentHubTheme
        }

        BoxWithConstraints(
            modifier = Modifier.fillMaxSize()
        ) {
            ObsidianAtmosphereBackground()
            val isExpandedWidth = maxWidth >= 700.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isExpandedWidth) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Spacer(Modifier.height(NexaSpacing.sm))
                        NexaDestination.entries.forEach { dest ->
                            val selected = currentDestination == dest && openWorkspaceId == null
                            NavigationRailItem(
                                selected = selected,
                                onClick = {
                                    openWorkspaceId = null
                                    currentDestination = dest
                                },
                                icon = {
                                    val icon = if (selected) dest.selectedIcon else dest.unselectedIcon
                                    val badge = if (dest == NexaDestination.ACTIVITY) pendingApprovals.size else 0
                                    if (badge > 0) {
                                        BadgedBox(badge = { Badge { Text(badge.toString()) } }) {
                                            Icon(icon, contentDescription = dest.label, modifier = Modifier.size(NexaIconSize.md))
                                        }
                                    } else {
                                        Icon(icon, contentDescription = dest.label, modifier = Modifier.size(NexaIconSize.md))
                                    }
                                },
                                label = { Text(dest.label, maxLines = 1) },
                                modifier = Modifier.testTag("nav_${dest.route}")
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    val activeWorkspace = openWorkspaceId?.let { id -> workspaces.firstOrNull { it.id == id } }
                    val bottomDockPadding = if (isExpandedWidth || activeWorkspace != null) NexaSpacing.mdPlus else NexaSpacing.dockClearance

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 880.dp)
                            .statusBarsPadding()
                    ) {
                        ActiveDeviceAccessBanner(
                            accessMode = settings.deviceAccessMode,
                            captureActive = captureState.sessionActive,
                            accessibilityActive = accessibilityState.serviceConnected && !accessibilityState.paused,
                            orchestrationRunning = runState.isRunning,
                            pendingApprovalCount = pendingApprovals.size,
                            onStopAllClick = { showStopAllConfirm = true },
                            onOpenApprovals = {
                                openWorkspaceId = null
                                currentDestination = NexaDestination.ACTIVITY
                            },
                            modifier = Modifier.padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs)
                        )

                        Box(modifier = Modifier.weight(1f)) {
                            if (activeWorkspace != null) {
                                LaunchedEffect(activeWorkspace.id) {
                                    viewModel.ensureDefaultSession(activeWorkspace.id)
                                    viewModel.refreshWorkspaceFiles(activeWorkspace.rootPath)
                                }
                                val wsSessions by viewModel.observeWorkspaceSessions(activeWorkspace.id)
                                    .collectAsStateWithLifecycle(initialValue = emptyList())
                                var selectedSessionId by remember(activeWorkspace.id) {
                                    mutableStateOf<String?>(null)
                                }
                                val activeSession = wsSessions.firstOrNull { it.id == selectedSessionId }
                                    ?: wsSessions.firstOrNull()
                                val activeSessionId = activeSession?.id ?: "session_default"

                                val wsMessages by viewModel.observeSessionMessages(activeWorkspace.id, activeSessionId)
                                    .collectAsStateWithLifecycle(initialValue = emptyList())
                                val wsTasks by viewModel.observeWorkspaceTasks(activeWorkspace.id)
                                    .collectAsStateWithLifecycle(initialValue = emptyList())

                                WorkspaceDetailScreen(
                                    workspace = activeWorkspace,
                                    allWorkspaces = workspaces,
                                    sessions = wsSessions,
                                    activeSession = activeSession,
                                    availableAgents = allAgents,
                                    externalTools = externalTools,
                                    messages = wsMessages,
                                    tasks = wsTasks,
                                    files = workspaceFiles,
                                    editorState = fileEditorState,
                                    consoleHistory = consoleHistory,
                                    runState = runState,
                                    steeringRecords = steeringRecords,
                                    planVersions = planVersions,
                                    activeConstraints = activeConstraintsByWorkspace[activeWorkspace.id].orEmpty(),
                                    agentHandoffs = agentHandoffs,
                                    latestCheckpoint = workspaceCheckpoints.lastOrNull { it.workspaceId == activeWorkspace.id },
                                    pendingRollbackConfirmation = pendingRollbackConfirmation?.takeIf { it.workspaceId == activeWorkspace.id },
                                    pendingAttachments = pendingAttachments,
                                    recentAttachments = recentAttachments,
                                    attachmentError = attachmentError,
                                    onAddUriAttachments = viewModel::addUriAttachments,
                                    onAddFolderUriAttachment = viewModel::addFolderUriAttachment,
                                    onAddWorkspaceFileAttachment = { node ->
                                        viewModel.addWorkspaceFileAttachment(activeWorkspace.rootPath, node)
                                    },
                                    onAddRecentAttachment = viewModel::addRecentAttachment,
                                    onRemovePendingAttachment = viewModel::removePendingAttachment,
                                    onClearAttachmentError = viewModel::clearAttachmentError,
                                    permissionPreset = settings.agentPermissionPreset,
                                    onSelectPermissionPreset = viewModel::setAgentPermissionPreset,
                                    onSelectWorkspace = { newWsId -> openWorkspaceId = newWsId },
                                    onSelectSession = { sessId -> selectedSessionId = sessId },
                                    onCreateSession = { title, selectedAgent ->
                                        viewModel.createChatSession(activeWorkspace.id, title, selectedAgent) { createdId ->
                                            selectedSessionId = createdId
                                        }
                                    },
                                    onDeleteSession = { sessId ->
                                        viewModel.deleteChatSession(activeWorkspace.id, sessId)
                                        if (selectedSessionId == sessId) {
                                            selectedSessionId = null
                                        }
                                    },
                                    onSelectSessionAgent = { selectedAgent ->
                                        if (activeSession != null) {
                                            viewModel.selectAgentForSession(activeSession, selectedAgent)
                                        }
                                    },
                                    onSelectAllSquad = {
                                        if (activeSession != null) {
                                            viewModel.selectAllSquadForSession(activeSession)
                                        }
                                    },
                                    customEndpoints = customEndpoints,
                                    discoveredOpenCodeModels = discoveredOpenCodeModels,
                                    discoveredEndpointModels = discoveredEndpointModels,
                                    testingEndpointId = testingEndpointId,
                                    isScanningModels = isScanningModels,
                                    onUpdateAgentModel = viewModel::updateAgentModel,
                                    onUpdateAgentRuntimeAndEndpoint = viewModel::updateAgentRuntimeAndEndpoint,
                                    onUpdateAgentAcpScript = viewModel::updateAgentAcpScript,
                                    onTestAgentAcpScript = { ag, draftScript, onResult ->
                                        viewModel.testAgentAcpScript(ag, draftScript, activeWorkspace.rootPath, onResult)
                                    },
                                    onScanAvailableModels = viewModel::scanAvailableCliModels,
                                    onTestCustomEndpoint = viewModel::testAndFetchModelsCustomEndpoint,
                                    probingMcpSlug = probingMcpSlug,
                                    onInstallMcpTemplate = { tpl, apiToken ->
                                        viewModel.installMcpTemplate(activeWorkspace, tpl, apiToken)
                                    },
                                    onStartMcpOAuthLogin = { tpl, existing, url, clientId, clientSecret, token ->
                                        viewModel.startMcpOAuthLogin(
                                            workspace = activeWorkspace,
                                            template = tpl,
                                            existingTool = existing,
                                            customEndpointUrl = url,
                                            clientIdInput = clientId,
                                            clientSecretInput = clientSecret,
                                            bearerTokenInput = token
                                        )
                                    },
                                    onProbeMcpServer = { tool ->
                                        viewModel.probeRemoteMcpTools(activeWorkspace, tool)
                                    },
                                    onDisconnectMcpServer = { tool ->
                                        viewModel.disconnectAndRevokeMcp(activeWorkspace, tool)
                                    },
                                    onAddCustomMcp = { name, binary, args, envVar, desc ->
                                        viewModel.addCustomMcpServer(activeWorkspace, name, binary, args, envVar, desc)
                                    },
                                    onAddCustomRemoteMcp = { name, transport, url, token, clientId, headers, desc, startOAuth ->
                                        viewModel.addCustomRemoteMcpServer(
                                            workspace = activeWorkspace,
                                            name = name,
                                            transportType = transport,
                                            endpointUrl = url,
                                            bearerToken = token,
                                            clientId = clientId,
                                            customHeaders = headers,
                                            description = desc,
                                            startOAuthImmediately = startOAuth
                                        )
                                    },
                                    onToggleMcpEnabled = { id, enabled ->
                                        viewModel.toggleExternalToolEnabled(id, enabled)
                                    },
                                    onDeleteMcpTool = { tool ->
                                        viewModel.deleteExternalTool(tool)
                                    },
                                    onClearChat = {
                                        viewModel.clearSessionChat(activeWorkspace.id, activeSessionId)
                                    },
                                    onDeleteTask = viewModel::deleteTask,
                                    onBack = { openWorkspaceId = null },
                                    onSubmitGoal = { goal ->
                                        viewModel.submitGoalToCoordinator(
                                            workspace = activeWorkspace,
                                            goalText = goal,
                                            sessionId = activeSessionId,
                                            targetAgentId = activeSession?.selectedAgentId
                                        )
                                    },
                                    onSubmitSteering = { instruction, explicitType, priority, targetAgent ->
                                        viewModel.submitSteeringInstruction(
                                            workspace = activeWorkspace,
                                            instruction = instruction,
                                            explicitType = explicitType,
                                            priority = priority,
                                            targetAgentId = targetAgent?.id ?: activeSession?.selectedAgentId,
                                            targetAgentName = targetAgent?.name,
                                            sessionId = activeSessionId
                                        )
                                    },
                                    onPauseRun = {
                                        viewModel.pauseActiveRun(activeWorkspace.id, activeSessionId)
                                    },
                                    onResumeRun = {
                                        viewModel.resumeActiveRun(activeWorkspace.id, activeSessionId)
                                    },
                                    onCancelCurrentOperation = {
                                        viewModel.cancelCurrentOperation(activeWorkspace.id, activeSessionId)
                                    },
                                    onConfirmRollback = {
                                        viewModel.confirmPendingRollback(activeWorkspace, activeSessionId)
                                    },
                                    onDismissRollback = {
                                        viewModel.dismissPendingRollback(activeWorkspace.id, activeSessionId)
                                    },
                                    onRunSafeCalculatorExample = { viewModel.testSafeCalculatorFlow(activeWorkspace) },
                                    onStopAll = { showStopAllConfirm = true },
                                    onRefreshFiles = { viewModel.refreshWorkspaceFiles(activeWorkspace.rootPath) },
                                    onOpenFile = { path -> viewModel.openWorkspaceFile(activeWorkspace.rootPath, path) },
                                    onUpdateDraft = viewModel::updateDraftFileContent,
                                    onSaveFile = { viewModel.saveOpenFileViaToolBroker(activeWorkspace) },
                                    onRequestDeleteFile = { path -> viewModel.requestFileDeleteViaToolBroker(activeWorkspace, path) },
                                    onCreateFile = { name, body -> viewModel.createNewWorkspaceFile(activeWorkspace, name, body) },
                                    onRunConsoleCommand = { cmd -> viewModel.runConsoleCommand(activeWorkspace, cmd) },
                                    onUpdateWorkspaceDirectory = { newPath, uri ->
                                        viewModel.updateWorkspaceDirectory(activeWorkspace, newPath, uri)
                                    },
                                    contentPadding = PaddingValues(top = 4.dp, bottom = NexaSpacing.md)
                                )
                            } else {
                                val screenPadding = PaddingValues(
                                    start = NexaSpacing.screenHorizontal,
                                    end = NexaSpacing.screenHorizontal,
                                    top = NexaSpacing.sm,
                                    bottom = bottomDockPadding
                                )
                                val defaultWorkspace = workspaces.firstOrNull()
                                AnimatedContent(
                                    targetState = currentDestination,
                                    transitionSpec = {
                                        fadeIn(tween(uiConfig.navDurationMs)) togetherWith fadeOut(tween(uiConfig.navDurationMs))
                                    },
                                    label = "nexa_nav_transition"
                                ) { dest ->
                                    when (dest) {
                                        NexaDestination.HOME -> HomeDashboardScreen(
                                            workspaces = workspaces,
                                            runtimes = runtimes,
                                            agents = allAgents,
                                            tasks = allTasks,
                                            pendingApprovals = pendingApprovals,
                                            recentEvents = recentEvents,
                                            termuxStatus = termuxStatus,
                                            bridgeHealth = bridgeHealth,
                                            runState = runState,
                                            accessMode = settings.deviceAccessMode,
                                            permissionPreset = settings.agentPermissionPreset,
                                            maxConcurrency = settings.maxConcurrentAgents,
                                            onSetMaxConcurrency = viewModel::setMaxConcurrentAgents,
                                            onSelectPermissionPreset = viewModel::setAgentPermissionPreset,
                                            onOpenAgentChat = {
                                                viewModel.openOrCreateChatWorkspace { wsId ->
                                                    openWorkspaceId = wsId
                                                }
                                            },
                                            onQuickDispatchToWorkspace = { ws, prompt, agentId ->
                                                openWorkspaceId = ws.id
                                                viewModel.submitGoalToCoordinator(
                                                    workspace = ws,
                                                    goalText = prompt,
                                                    sessionId = "session_default",
                                                    targetAgentId = agentId
                                                )
                                            },
                                            onOpenWorkspaceMcpSetup = { wsId ->
                                                openWorkspaceId = wsId
                                            },
                                            onOpenUsageGuide = { showSetupWizardManually = true },
                                            onRefreshBridge = viewModel::refreshTermuxAndBridge,
                                            onOpenWorkspace = { id -> openWorkspaceId = id },
                                            onNavigateToTeams = { currentDestination = NexaDestination.TEAMS },
                                            onNavigateToActivity = { currentDestination = NexaDestination.ACTIVITY },
                                            onNavigateToSettings = { currentDestination = NexaDestination.SETTINGS },
                                            onRequestStopAll = { showStopAllConfirm = true },
                                            contentPadding = screenPadding
                                        )

                                        NexaDestination.WORKSPACES -> WorkspacesScreen(
                                            workspaces = workspaces,
                                            teams = teams,
                                            onOpenWorkspace = { id -> openWorkspaceId = id },
                                            onCreateWorkspace = viewModel::createWorkspace,
                                            onUpdateWorkspaceDirectory = viewModel::updateWorkspaceDirectory,
                                            onImportSafFolder = viewModel::importSafFolderIntoWorkspace,
                                            onArchiveWorkspace = viewModel::archiveWorkspace,
                                            onDeleteWorkspace = { ws ->
                                                if (openWorkspaceId == ws.id) openWorkspaceId = null
                                                viewModel.deleteWorkspace(ws)
                                            },
                                            contentPadding = screenPadding
                                        )

                                        NexaDestination.TEAMS -> TeamsScreen(
                                            teams = teams,
                                            allAgents = allAgents,
                                            runtimes = runtimes,
                                            skills = skills,
                                            promptInstructions = promptInstructions,
                                            externalTools = externalTools,
                                            onCreateTeam = viewModel::createTeam,
                                            onDeleteTeam = viewModel::deleteTeam,
                                            onChatWithTeam = { teamId ->
                                                viewModel.openOrCreateChatWorkspace(teamId = teamId) { wsId ->
                                                    openWorkspaceId = wsId
                                                }
                                            },
                                            onAddAgent = viewModel::addAgentToTeam,
                                            onRemoveAgent = viewModel::removeAgent,
                                            onUpdateTeamMode = viewModel::updateTeamMode,
                                            onUpdateAgentRuntime = viewModel::updateAgentRuntime,
                                            onUpdateAgentRuntimeAndEndpoint = viewModel::updateAgentRuntimeAndEndpoint,
                                            customEndpoints = customEndpoints,
                                            discoveredOpenCodeModels = discoveredOpenCodeModels,
                                            discoveredEndpointModels = discoveredEndpointModels,
                                            testingEndpointId = testingEndpointId,
                                            isScanningModels = isScanningModels,
                                            onUpdateAgentModel = viewModel::updateAgentModel,
                                            onUpdateAgentAcpScript = viewModel::updateAgentAcpScript,
                                            onTestAgentAcpScript = { ag, draftScript, onResult ->
                                                viewModel.testAgentAcpScript(
                                                    agent = ag,
                                                    draftScript = draftScript,
                                                    workspaceDir = defaultWorkspace?.rootPath ?: "",
                                                    onResult = onResult
                                                )
                                            },
                                            onScanAvailableModels = viewModel::scanAvailableCliModels,
                                            onTestCustomEndpoint = viewModel::testAndFetchModelsCustomEndpoint,
                                            onDownloadSkillFromUrl = viewModel::downloadSkillFromUrl,
                                            onCreateCustomSkill = viewModel::createCustomSkill,
                                            onToggleSkillEnabled = viewModel::toggleSkillEnabled,
                                            onToggleSkillShared = viewModel::toggleSkillShared,
                                            onDeleteSkill = viewModel::deleteSkill,
                                            onSavePromptInstruction = viewModel::savePromptInstruction,
                                            onTogglePromptEnabled = viewModel::togglePromptEnabled,
                                            onTogglePromptShared = viewModel::togglePromptShared,
                                            onDeletePromptInstruction = viewModel::deletePromptInstruction,
                                            onAddExternalTool = viewModel::addExternalTool,
                                            onToggleExternalToolEnabled = viewModel::toggleExternalToolEnabled,
                                            onToggleExternalToolShared = viewModel::toggleExternalToolShared,
                                            onDeleteExternalTool = viewModel::deleteExternalTool,
                                            onProbeExternalTool = viewModel::probeExternalTool,
                                            onProbeAllExternalTools = viewModel::probeAllExternalTools,
                                            activeWorkspaceName = defaultWorkspace?.name ?: "Starter Project",
                                            activeWorkspacePath = defaultWorkspace?.rootPath ?: "/files/workspaces/starter",
                                            probingMcpSlug = probingMcpSlug,
                                            onInstallMcpTemplate = { tpl, apiToken ->
                                                viewModel.installMcpTemplate(defaultWorkspace, tpl, apiToken)
                                            },
                                            onStartMcpOAuthLogin = { tpl, existing, url, clientId, clientSecret, token ->
                                                viewModel.startMcpOAuthLogin(
                                                    workspace = defaultWorkspace,
                                                    template = tpl,
                                                    existingTool = existing,
                                                    customEndpointUrl = url,
                                                    clientIdInput = clientId,
                                                    clientSecretInput = clientSecret,
                                                    bearerTokenInput = token
                                                )
                                            },
                                            onProbeMcpServer = { tool ->
                                                viewModel.probeRemoteMcpTools(defaultWorkspace, tool)
                                            },
                                            onDisconnectMcpServer = { tool ->
                                                viewModel.disconnectAndRevokeMcp(defaultWorkspace, tool)
                                            },
                                            onAddCustomMcpServer = { name, binary, args, envVar, desc ->
                                                viewModel.addCustomMcpServer(defaultWorkspace, name, binary, args, envVar, desc)
                                            },
                                            onAddCustomRemoteMcpServer = { name, transport, url, token, clientId, headers, desc, startOAuth ->
                                                viewModel.addCustomRemoteMcpServer(
                                                    workspace = defaultWorkspace,
                                                    name = name,
                                                    transportType = transport,
                                                    endpointUrl = url,
                                                    bearerToken = token,
                                                    clientId = clientId,
                                                    customHeaders = headers,
                                                    description = desc,
                                                    startOAuthImmediately = startOAuth
                                                )
                                            },
                                            onUseMcpInChat = { prompt ->
                                                viewModel.openOrCreateChatWorkspace { wsId ->
                                                    openWorkspaceId = wsId
                                                    val targetWs = workspaces.firstOrNull { it.id == wsId }
                                                    if (targetWs != null) {
                                                        viewModel.submitGoalToCoordinator(
                                                            workspace = targetWs,
                                                            goalText = prompt,
                                                            sessionId = "session_default",
                                                            targetAgentId = null
                                                        )
                                                    }
                                                }
                                            },
                                            contentPadding = screenPadding
                                        )

                                        NexaDestination.ACTIVITY -> ActivityScreen(
                                            pendingApprovals = pendingApprovals,
                                            allApprovals = allApprovals,
                                            recentEvents = recentEvents,
                                            runtimes = runtimes,
                                            captureState = captureState,
                                            accessibilityState = accessibilityState,
                                            onResolveApproval = viewModel::resolveApproval,
                                            onMediaProjectionResult = viewModel::handleMediaProjectionResult,
                                            onStopCapture = viewModel::stopScreenCapture,
                                            onDeleteScreenshot = viewModel::deleteLastScreenshot,
                                            onInspectAccessibilityTree = viewModel::inspectAccessibilityTreeNow,
                                            contentPadding = PaddingValues(top = NexaSpacing.xs, bottom = bottomDockPadding)
                                        )

                                        NexaDestination.SETTINGS -> SettingsScreen(
                                            settings = settings,
                                            termuxStatus = termuxStatus,
                                            bridgeHealth = bridgeHealth,
                                            elevatedStatus = elevatedStatus,
                                            permissionSnapshot = permissionSnapshot,
                                            bridgeTokenPreview = bridgeTokenPreview,
                                            accessibilityState = accessibilityState,
                                            feasibilityMatrix = feasibilityMatrix,
                                            onSetThemeMode = viewModel::setThemeMode,
                                            onSetAccentTheme = viewModel::setAccentTheme,
                                            onSetLiquidGlass = viewModel::setLiquidGlassEnabled,
                                            onSetReducedMotion = viewModel::setReducedMotion,
                                            onSetDeviceAccessMode = viewModel::setDeviceAccessMode,
                                            onSetAgentPermissionPreset = viewModel::setAgentPermissionPreset,
                                            onSetElevatedBackendMode = viewModel::setElevatedBackendMode,
                                            onSetLinuxEnvironmentMode = viewModel::setLinuxEnvironmentMode,
                                            onSetMaxConcurrency = viewModel::setMaxConcurrentAgents,
                                            onToggleAccessibilityPaused = viewModel::toggleAccessibilityPaused,
                                            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
                                            onRefreshBridge = viewModel::refreshTermuxAndBridge,
                                            onRotateBridgeToken = viewModel::rotateBridgeToken,
                                            onLaunchTermux = viewModel::launchTermux,
                                            onStartSavedBridgeViaRunCommand = viewModel::startSavedBridgeViaRunCommand,
                                            onOneClickSetupLoopback = viewModel::oneClickSetupAndActivateLoopback,
                                            onConnectWirelessAdb = viewModel::connectWirelessAdb,
                                            onPairWirelessAdb = viewModel::pairWirelessAdb,
                                            onLaunchShizuku = viewModel::launchShizukuApp,
                                            onStorageTreeGranted = viewModel::onStorageTreeGranted,
                                            onRefreshPermissions = viewModel::refreshPermissionSnapshot,
                                            onOpenBatterySettings = viewModel::openBatteryOptimizationSettings,
                                            onOpenAppSettings = viewModel::openAppDetailsSettings,
                                            onOpenSetupWizard = { showSetupWizardManually = true },
                                            onSelectProfile = viewModel::selectProfile,
                                            onAddProfile = viewModel::addProfile,
                                            onRemoveProfile = viewModel::removeProfile,
                                            onGetProfileLoginCommand = viewModel::getProfileLoginCommand,
                                            onGetBridgeSetupCommands = viewModel::getBridgeSetupCommands,
                                            onGetBridgeOnePasteInstaller = viewModel::getBridgeOnePasteInstaller,
                                            onGetBridgeScriptSource = viewModel::getBridgeScriptSource,
                                            onGetLinuxDistroSetupGuide = viewModel::getLinuxDistroSetupGuide,
                                            onGetElevatedSetupGuide = viewModel::getElevatedSetupGuide,
                                            onGetAntigravityGuide = viewModel::getAntigravitySetupGuide,
                                            onGetOpenCodeGuide = viewModel::getOpenCodeSetupGuide,
                                            onRequestStopAll = { showStopAllConfirm = true },
                                            customEndpoints = customEndpoints,
                                            discoveredEndpointModels = discoveredEndpointModels,
                                            testingEndpointId = testingEndpointId,
                                            lastEndpointTestResult = lastEndpointTestResult,
                                            onHasEndpointApiKey = viewModel::hasEndpointApiKey,
                                            onGetEndpointKeyPreview = viewModel::getEndpointKeyPreview,
                                            onSaveCustomEndpoint = viewModel::saveCustomEndpoint,
                                            onDeleteCustomEndpoint = viewModel::deleteCustomEndpoint,
                                            onSetDefaultCustomEndpoint = viewModel::setDefaultCustomEndpoint,
                                            onToggleCustomEndpointEnabled = viewModel::toggleCustomEndpointEnabled,
                                            onTestCustomEndpoint = viewModel::testAndFetchModelsCustomEndpoint,
                                            onTestDraftCustomEndpoint = viewModel::testDraftCustomEndpoint,
                                            onClearEndpointTestResult = viewModel::clearEndpointTestResult,
                                            contentPadding = screenPadding
                                        )
                                    }
                                }
                            }
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = if (isExpandedWidth || activeWorkspace != null) 16.dp else 98.dp)
                            .navigationBarsPadding()
                    )

                    // Interactive Liquid Glass Bottom Navigation Dock (Tap, Press-Hold & Horizontal Scrub)
                    if (!isExpandedWidth && activeWorkspace == null) {
                        InteractiveLiquidGlassDock(
                            destinations = dockDestinations,
                            selectedIndex = currentDestination.ordinal,
                            onSelectIndex = { idx ->
                                currentDestination = NexaDestination.entries[idx.coerceIn(0, NexaDestination.entries.lastIndex)]
                            },
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .navigationBarsPadding()
                                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs)
                        )
                    }
                }
            }

            if (showStopAllConfirm) {
                AlertDialog(
                    onDismissRequest = { showStopAllConfirm = false },
                    title = { Text("Confirm Stop All?") },
                    text = {
                        Text(
                            "Cancels active multi-agent loops, stops screen capture, pauses Accessibility automation, clears task permission grants, and instructs the Termux bridge to stop Nexa-owned sessions."
                        )
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                showStopAllConfirm = false
                                viewModel.executeEmergencyStopAll()
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = nexaColors.danger,
                                contentColor = nexaColors.onDanger
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                .testTag("confirm_stop_all_button")
                        ) { Text("Stop All Now") }
                    },
                    dismissButton = {
                        TextButton(onClick = { showStopAllConfirm = false }) { Text("Cancel") }
                    }
                )
            }

            stopAllReport?.let { report ->
                AlertDialog(
                    onDismissRequest = { viewModel.clearStopAllReport() },
                    title = { Text("Stop All Complete") },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text("• Orchestration loops cancelled: ${report.cancelledOrchestrationJobs}")
                            Text("• Termux bridge: ${report.bridgeNote}")
                            Text("• Screen capture stopped: ${report.captureStopped}")
                            Text("• Accessibility automation paused: ${report.accessibilityPaused}")
                        }
                    },
                    confirmButton = {
                        Button(onClick = { viewModel.clearStopAllReport() }) { Text("OK") }
                    }
                )
            }
        }
    }
}
