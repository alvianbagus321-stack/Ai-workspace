package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.agent.acp.AntigravityRuntimeAdapter
import com.example.agent.acp.OpenCodeRuntimeAdapter
import com.example.core.database.AgentEntity
import com.example.core.database.AgentRuntimeEntity
import com.example.core.database.AgentSkillEntity
import com.example.core.database.AgentTeamEntity
import com.example.core.database.ApprovalRequestEntity
import com.example.core.database.AuthProfileEntity
import com.example.core.database.ExecutionEventEntity
import com.example.core.database.ExternalToolEntity
import com.example.core.database.NexaDatabase
import com.example.core.database.NexaRepository
import com.example.core.database.PromptInstructionEntity
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.model.AccentTheme
import com.example.core.model.AgentRole
import com.example.core.model.ApprovalDecision
import com.example.core.model.AuthState
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ElevatedBackendMode
import com.example.core.model.FeasibilityMatrixItem
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.OrchestrationMode
import com.example.core.model.PromptScope
import com.example.core.model.ThemeMode
import com.example.core.model.ToolCallRequest
import com.example.core.preferences.NexaPreferencesRepository
import com.example.core.preferences.NexaSettings
import com.example.core.security.KeystoreSecretManager
import com.example.device.AccessibilityRuntimeState
import com.example.device.AndroidIntentController
import com.example.device.DevicePermissionPolicy
import com.example.device.DevicePermissionSnapshot
import com.example.device.DevicePermissionsManager
import com.example.device.DeviceToolBroker
import com.example.device.DiffLine
import com.example.device.NexaAccessibilityService
import com.example.device.ScreenCaptureController
import com.example.device.ScreenCaptureState
import com.example.device.SkillRepositoryManager
import com.example.device.WorkspaceFileManager
import com.example.device.WorkspaceFileNode
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.elevated.ElevatedConnectionStatus
import com.example.execution.termux.BridgeExecResult
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxBridgeClient
import com.example.execution.termux.TermuxBridgeScriptProvider
import com.example.execution.termux.TermuxEnvironmentDetector
import com.example.execution.termux.TermuxEnvironmentStatus
import com.example.orchestration.FeasibilityMatrixProvider
import com.example.orchestration.OrchestrationEngine
import com.example.orchestration.OrchestrationRunState
import com.example.orchestration.StopAllReport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

data class ConsoleCommandRecord(
    val id: String,
    val command: String,
    val cwd: String,
    val result: BridgeExecResult,
    val timestamp: Long = System.currentTimeMillis()
)

data class WorkspaceFileEditorState(
    val selectedRelativePath: String? = null,
    val originalContent: String = "",
    val draftContent: String = "",
    val diffLines: List<DiffLine> = emptyList(),
    val statusNote: String? = null
)

class NexaViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext = application.applicationContext
    private val workspacesRoot = File(appContext.filesDir, "nexa_workspaces").apply { mkdirs() }
    private val sharedSkillsRoot = File(appContext.filesDir, "nexa_shared_skills").apply { mkdirs() }
    private val database = NexaDatabase.getInstance(appContext)
    val repository = NexaRepository(database, workspacesRoot)
    val preferences = NexaPreferencesRepository(appContext)
    val secretManager = KeystoreSecretManager(appContext)
    val termuxDetector = TermuxEnvironmentDetector(appContext)
    val termuxBridgeClient = TermuxBridgeClient(secretManager)
    val workspaceFileManager = WorkspaceFileManager(appContext)
    val intentController = AndroidIntentController(appContext)
    val permissionPolicy = DevicePermissionPolicy()
    val skillRepositoryManager = SkillRepositoryManager(repository, sharedSkillsRoot)
    val elevatedBridgeManager = ElevatedBridgeManager(appContext, termuxBridgeClient)
    val devicePermissionsManager = DevicePermissionsManager(appContext)

    private val antigravityAdapter = AntigravityRuntimeAdapter()
    private val openCodeAdapter = OpenCodeRuntimeAdapter()

    val toolBroker = DeviceToolBroker(
        context = appContext,
        repository = repository,
        permissionPolicy = permissionPolicy,
        workspaceFileManager = workspaceFileManager,
        intentController = intentController,
        termuxDetector = termuxDetector,
        termuxBridgeClient = termuxBridgeClient,
        skillRepositoryManager = skillRepositoryManager,
        elevatedBridgeManager = elevatedBridgeManager
    )

    val orchestrationEngine = OrchestrationEngine(
        repository = repository,
        toolBroker = toolBroker,
        scope = viewModelScope
    )

    val settings: StateFlow<NexaSettings> = preferences.settingsFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NexaSettings())

    val workspaces: StateFlow<List<WorkspaceEntity>> = repository.activeWorkspaces
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val runtimes: StateFlow<List<AgentRuntimeEntity>> = repository.runtimes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val authProfiles: StateFlow<List<AuthProfileEntity>> = repository.authProfiles
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val teams: StateFlow<List<AgentTeamEntity>> = repository.teams
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allAgents: StateFlow<List<AgentEntity>> = repository.allAgents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allTasks: StateFlow<List<TaskEntity>> = repository.allTasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val pendingApprovals: StateFlow<List<ApprovalRequestEntity>> = repository.pendingApprovals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val allApprovals: StateFlow<List<ApprovalRequestEntity>> = repository.allApprovals
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val recentEvents: StateFlow<List<ExecutionEventEntity>> = repository.recentEvents
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val skills: StateFlow<List<AgentSkillEntity>> = repository.skills
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val promptInstructions: StateFlow<List<PromptInstructionEntity>> = repository.promptInstructions
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val externalTools: StateFlow<List<ExternalToolEntity>> = repository.externalTools
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val orchestrationRunState: StateFlow<OrchestrationRunState> = orchestrationEngine.runState
    val accessibilityState: StateFlow<AccessibilityRuntimeState> = NexaAccessibilityService.state
    val screenCaptureState: StateFlow<ScreenCaptureState> = ScreenCaptureController.state

    private val _termuxStatus = MutableStateFlow(termuxDetector.inspect())
    val termuxStatus: StateFlow<TermuxEnvironmentStatus> = _termuxStatus.asStateFlow()

    private val _bridgeHealth = MutableStateFlow(BridgeHealthResponse(connected = false))
    val bridgeHealth: StateFlow<BridgeHealthResponse> = _bridgeHealth.asStateFlow()

    private val _elevatedStatus = MutableStateFlow(ElevatedConnectionStatus())
    val elevatedStatus: StateFlow<ElevatedConnectionStatus> = _elevatedStatus.asStateFlow()

    private val _permissionSnapshot = MutableStateFlow(DevicePermissionSnapshot())
    val permissionSnapshot: StateFlow<DevicePermissionSnapshot> = _permissionSnapshot.asStateFlow()

    private val _consoleHistory = MutableStateFlow<List<ConsoleCommandRecord>>(emptyList())
    val consoleHistory: StateFlow<List<ConsoleCommandRecord>> = _consoleHistory.asStateFlow()

    private val _workspaceFiles = MutableStateFlow<List<WorkspaceFileNode>>(emptyList())
    val workspaceFiles: StateFlow<List<WorkspaceFileNode>> = _workspaceFiles.asStateFlow()

    private val _fileEditorState = MutableStateFlow(WorkspaceFileEditorState())
    val fileEditorState: StateFlow<WorkspaceFileEditorState> = _fileEditorState.asStateFlow()

    private val _lastStopAllReport = MutableStateFlow<StopAllReport?>(null)
    val lastStopAllReport: StateFlow<StopAllReport?> = _lastStopAllReport.asStateFlow()

    private val _toastBanner = MutableStateFlow<String?>(null)
    val toastBanner: StateFlow<String?> = _toastBanner.asStateFlow()

    private val _bridgeTokenPreview = MutableStateFlow(secretManager.getRedactedTokenPreview())
    val bridgeTokenPreview: StateFlow<String> = _bridgeTokenPreview.asStateFlow()

    val feasibilityMatrix: StateFlow<List<FeasibilityMatrixItem>> = combine(
        termuxStatus,
        bridgeHealth,
        accessibilityState,
        screenCaptureState
    ) { termux, bridge, a11y, cap ->
        FeasibilityMatrixProvider.buildMatrix(termux, bridge, a11y, cap)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch {
            repository.ensureDefaultsSeeded()
            refreshTermuxAndBridge()
            refreshPermissionSnapshot()
        }
        viewModelScope.launch {
            settings.collect { cfg ->
                _permissionSnapshot.value = devicePermissionsManager.inspect(
                    savedStorageTreeUri = cfg.grantedStorageTreeUri,
                    savedStorageLabel = cfg.grantedStorageLabel,
                    accessibilityConnected = accessibilityState.value.serviceConnected
                )
            }
        }
    }

    fun observeWorkspaceMessages(workspaceId: String) = repository.observeMessagesForWorkspace(workspaceId)
    fun observeWorkspaceTasks(workspaceId: String) = repository.observeTasksForWorkspace(workspaceId)
    fun observeWorkspaceEvents(workspaceId: String) = repository.observeWorkspaceEvents(workspaceId)
    fun observeTeamAgents(teamId: String): Flow<List<AgentEntity>> = repository.observeAgentsByTeam(teamId)

    fun clearBanner() {
        _toastBanner.value = null
    }

    fun clearStopAllReport() {
        _lastStopAllReport.value = null
    }

    fun refreshTermuxAndBridge() {
        viewModelScope.launch {
            val env = termuxDetector.inspect()
            _termuxStatus.value = env
            val port = settings.value.bridgePort
            val health = termuxBridgeClient.probeHealth(port)
            _bridgeHealth.value = health

            // Update persisted runtime records honestly from live probe
            val agyDiag = antigravityAdapter.evaluateFromBridge(health)
            repository.getRuntimeById(antigravityAdapter.runtimeId)?.let { existing ->
                repository.upsertRuntime(
                    existing.copy(
                        installed = agyDiag.installed,
                        detectedVersion = agyDiag.version,
                        authState = agyDiag.authState.name,
                        statusNote = agyDiag.statusNote
                    )
                )
            }
            val ocDiag = openCodeAdapter.evaluateFromBridge(health)
            repository.getRuntimeById(openCodeAdapter.runtimeId)?.let { existing ->
                repository.upsertRuntime(
                    existing.copy(
                        installed = ocDiag.installed,
                        detectedVersion = ocDiag.version,
                        authState = ocDiag.authState.name,
                        statusNote = ocDiag.statusNote
                    )
                )
            }
            _elevatedStatus.value = elevatedBridgeManager.inspectStatus(
                bridgePort = port,
                bridgeHealth = health,
                workingDir = workspacesRoot.canonicalPath
            )
            refreshPermissionSnapshot()
        }
    }

    fun refreshPermissionSnapshot() {
        val cfg = settings.value
        _permissionSnapshot.value = devicePermissionsManager.inspect(
            savedStorageTreeUri = cfg.grantedStorageTreeUri,
            savedStorageLabel = cfg.grantedStorageLabel,
            accessibilityConnected = accessibilityState.value.serviceConnected
        )
    }

    fun createWorkspace(name: String, instructions: String, teamId: String?) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val created = repository.createWorkspace(name, instructions, teamId)
            _toastBanner.value = "Created workspace '${created.name}'."
        }
    }

    fun importSafFolderIntoWorkspace(workspace: WorkspaceEntity, treeUri: Uri) {
        viewModelScope.launch {
            val res = workspaceFileManager.importFromSafTree(treeUri, workspace.rootPath)
            if (res.isSuccess) {
                val count = res.getOrDefault(0)
                repository.updateWorkspace(workspace.copy(safTreeUri = treeUri.toString()))
                refreshWorkspaceFiles(workspace.rootPath)
                _toastBanner.value = "Imported $count file(s) from SAF folder into '${workspace.name}'."
            } else {
                _toastBanner.value = "SAF import failed: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun archiveWorkspace(id: String) {
        viewModelScope.launch {
            repository.archiveWorkspace(id)
            _toastBanner.value = "Workspace archived."
        }
    }

    fun refreshWorkspaceFiles(workspaceRootPath: String, subDir: String = "") {
        val res = workspaceFileManager.listFiles(workspaceRootPath, subDir)
        _workspaceFiles.value = res.getOrDefault(emptyList())
    }

    fun openWorkspaceFile(workspaceRootPath: String, relativePath: String) {
        val res = workspaceFileManager.readFile(workspaceRootPath, relativePath)
        if (res.isSuccess) {
            val content = res.getOrThrow()
            _fileEditorState.value = WorkspaceFileEditorState(
                selectedRelativePath = relativePath,
                originalContent = content,
                draftContent = content,
                diffLines = emptyList(),
                statusNote = null
            )
        } else {
            _fileEditorState.value = _fileEditorState.value.copy(
                statusNote = res.exceptionOrNull()?.message
            )
        }
    }

    fun updateDraftFileContent(newText: String) {
        val current = _fileEditorState.value
        val diff = workspaceFileManager.computeSimpleDiff(current.originalContent, newText)
        _fileEditorState.value = current.copy(draftContent = newText, diffLines = diff)
    }

    fun saveOpenFileViaToolBroker(workspace: WorkspaceEntity) {
        val state = _fileEditorState.value
        val path = state.selectedRelativePath ?: return
        viewModelScope.launch {
            val result = toolBroker.submitToolCall(
                request = ToolCallRequest(
                    toolCallId = "tc_edit_${UUID.randomUUID().toString().take(6)}",
                    agentId = "user_editor",
                    agentName = "Workspace Editor",
                    workspaceId = workspace.id,
                    toolId = "workspace.edit_file",
                    arguments = mapOf("path" to path, "content" to state.draftContent),
                    requestedScope = "${workspace.name}/$path",
                    reason = "Save edited workspace file '$path'"
                ),
                workspaceRootPath = workspace.rootPath,
                activeAccessMode = settings.value.deviceAccessMode,
                bridgePort = settings.value.bridgePort
            )
            if (result.status.name == "SUCCEEDED") {
                _fileEditorState.value = state.copy(
                    originalContent = state.draftContent,
                    diffLines = emptyList(),
                    statusNote = "Saved and verified on disk."
                )
                refreshWorkspaceFiles(workspace.rootPath)
            } else {
                _fileEditorState.value = state.copy(statusNote = result.humanReadableSummary)
                _toastBanner.value = result.humanReadableSummary
            }
        }
    }

    fun requestFileDeleteViaToolBroker(workspace: WorkspaceEntity, relativePath: String) {
        viewModelScope.launch {
            val result = toolBroker.submitToolCall(
                request = ToolCallRequest(
                    toolCallId = "tc_del_${UUID.randomUUID().toString().take(6)}",
                    agentId = "user_editor",
                    agentName = "Workspace Explorer",
                    workspaceId = workspace.id,
                    toolId = "workspace.delete_file",
                    arguments = mapOf("path" to relativePath),
                    requestedScope = "${workspace.name}/$relativePath",
                    reason = "Delete file '$relativePath' (Tier 3 requires explicit approval)"
                ),
                workspaceRootPath = workspace.rootPath,
                activeAccessMode = settings.value.deviceAccessMode,
                bridgePort = settings.value.bridgePort
            )
            _toastBanner.value = result.humanReadableSummary
        }
    }

    fun createNewWorkspaceFile(workspace: WorkspaceEntity, fileName: String, initialContent: String) {
        if (fileName.isBlank()) return
        viewModelScope.launch {
            val res = workspaceFileManager.writeFile(workspace.rootPath, fileName.trim(), initialContent)
            if (res.isSuccess) {
                refreshWorkspaceFiles(workspace.rootPath)
                openWorkspaceFile(workspace.rootPath, fileName.trim())
                _toastBanner.value = "Created '$fileName'."
            } else {
                _toastBanner.value = res.exceptionOrNull()?.message ?: "Could not create file."
            }
        }
    }

    fun submitGoalToCoordinator(workspace: WorkspaceEntity, goalText: String) {
        if (goalText.isBlank()) return
        val teamId = workspace.defaultTeamId ?: teams.value.firstOrNull()?.id ?: return
        val cfg = settings.value
        orchestrationEngine.dispatchUserGoal(
            workspace = workspace,
            teamId = teamId,
            goalText = goalText,
            activeAccessMode = cfg.deviceAccessMode,
            maxConcurrency = cfg.maxConcurrentAgents,
            bridgePort = cfg.bridgePort,
            linuxMode = cfg.linuxEnvironmentMode
        )
    }

    fun runConsoleCommand(workspace: WorkspaceEntity, rawCommand: String) {
        val args = rawCommand.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (args.isEmpty()) return
        viewModelScope.launch {
            val cfg = settings.value
            val result = toolBroker.submitToolCall(
                request = ToolCallRequest(
                    toolCallId = "tc_cmd_${UUID.randomUUID().toString().take(6)}",
                    agentId = "console_user",
                    agentName = "Command Console",
                    workspaceId = workspace.id,
                    toolId = "terminal.execute",
                    arguments = mapOf(
                        "args" to args.joinToString("\u001F"),
                        "cwd" to workspace.rootPath
                    ),
                    requestedScope = "${workspace.rootPath} :: ${args.joinToString(" ")}",
                    reason = "Execute command `${args.joinToString(" ")}`"
                ),
                workspaceRootPath = workspace.rootPath,
                activeAccessMode = cfg.deviceAccessMode,
                bridgePort = cfg.bridgePort,
                linuxMode = cfg.linuxEnvironmentMode
            )

            val record = ConsoleCommandRecord(
                id = result.toolCallId,
                command = args.joinToString(" "),
                cwd = workspace.rootPath,
                result = BridgeExecResult(
                    success = result.status.name == "SUCCEEDED",
                    exitCode = result.exitCode ?: -1,
                    stdout = result.structuredOutput["stdout"].orEmpty(),
                    stderr = result.structuredOutput["stderr"].orEmpty().ifBlank {
                        if (result.status.name != "SUCCEEDED") result.humanReadableSummary else ""
                    },
                    durationMs = result.durationMs
                )
            )
            _consoleHistory.value = listOf(record) + _consoleHistory.value.take(30)
            if (result.status.name == "PENDING_APPROVAL") {
                _toastBanner.value = "Command queued in Approval Center (${result.structuredOutput["riskTier"]})."
            }
        }
    }

    fun resolveApproval(approval: ApprovalRequestEntity, decision: ApprovalDecision) {
        viewModelScope.launch {
            val ws = repository.getWorkspaceById(approval.workspaceId)
            val rootPath = ws?.rootPath ?: workspacesRoot.canonicalPath
            val res = toolBroker.resolveApproval(
                approvalId = approval.id,
                decision = decision,
                workspaceRootPath = rootPath,
                bridgePort = settings.value.bridgePort,
                linuxMode = settings.value.linuxEnvironmentMode
            )
            if (ws != null) {
                refreshWorkspaceFiles(ws.rootPath)
            }
            if (res != null) {
                _toastBanner.value = "${approval.toolId}: ${res.humanReadableSummary}"
            }
        }
    }

    fun handleMediaProjectionResult(resultCode: Int, data: Intent?) {
        viewModelScope.launch {
            val res = ScreenCaptureController.captureSingleFrameFromConsent(appContext, resultCode, data)
            if (res.isSuccess) {
                val artifact = res.getOrThrow()
                _toastBanner.value = "Captured static screenshot (${artifact.widthPx}x${artifact.heightPx})."
            } else {
                _toastBanner.value = res.exceptionOrNull()?.message ?: "Screen capture unsuccessful."
            }
        }
    }

    fun stopScreenCapture() {
        ScreenCaptureController.stopActiveCaptureSession(appContext)
        _toastBanner.value = "Screen capture stopped."
    }

    fun deleteLastScreenshot() {
        ScreenCaptureController.deleteLastScreenshotArtifact()
        _toastBanner.value = "Screenshot artifact deleted."
    }

    fun inspectAccessibilityTreeNow() {
        val service = NexaAccessibilityService.getActiveService()
        if (service == null) {
            _toastBanner.value = "Accessibility Service is disabled. Enable it in Settings -> Device Access Center."
            return
        }
        val res = service.captureAccessibleTree()
        _toastBanner.value = if (res.isSuccess) {
            "Captured ${res.getOrThrow().size} accessible UI node(s) (sensitive fields masked)."
        } else {
            res.exceptionOrNull()?.message ?: "Unable to inspect UI tree."
        }
    }

    fun toggleAccessibilityPaused(paused: Boolean) {
        NexaAccessibilityService.setPaused(paused)
        viewModelScope.launch { preferences.setAccessibilityPaused(paused) }
    }

    fun openAccessibilitySettings() {
        val res = intentController.openAccessibilitySettings()
        if (res.isFailure) _toastBanner.value = "Unable to open Android Accessibility Settings."
    }

    fun launchTermux() {
        val res = termuxDetector.launchTermuxApp()
        if (res.isFailure) _toastBanner.value = res.exceptionOrNull()?.message
    }

    fun testSafeCalculatorFlow(workspace: WorkspaceEntity) {
        submitGoalToCoordinator(
            workspace = workspace,
            goalText = "Open the calculator app and show me its current screen."
        )
    }

    fun createTeam(name: String, description: String, mode: OrchestrationMode, maxConcurrency: Int) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = "team_${UUID.randomUUID().toString().take(8)}"
            repository.upsertTeam(
                AgentTeamEntity(
                    id = id,
                    name = name.trim(),
                    description = description.trim().ifBlank { "Custom multi-agent orchestration squad" },
                    orchestrationMode = mode.name,
                    maxConcurrency = maxConcurrency.coerceIn(1, 6),
                    isTemplate = false
                )
            )
            _toastBanner.value = "Created team '$name'."
        }
    }

    fun addAgentToTeam(
        teamId: String,
        name: String,
        role: AgentRole,
        runtimeId: String,
        modelLabel: String,
        permissionMode: DeviceAccessMode
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = "agent_${UUID.randomUUID().toString().take(8)}"
            repository.upsertAgent(
                AgentEntity(
                    id = id,
                    teamId = teamId,
                    name = name.trim(),
                    role = role.name,
                    runtimeId = runtimeId,
                    modelLabel = modelLabel.ifBlank { "Runtime default" },
                    instructions = role.defaultPromptHint,
                    permissionMode = permissionMode.name
                )
            )
            if (role == AgentRole.COORDINATOR) {
                repository.getTeamById(teamId)?.let { team ->
                    repository.upsertTeam(team.copy(coordinatorAgentId = id))
                }
            }
            _toastBanner.value = "Added ${role.label} '$name' to team."
        }
    }

    fun removeAgent(agentId: String) {
        viewModelScope.launch {
            repository.deleteAgent(agentId)
            _toastBanner.value = "Removed agent from team."
        }
    }

    fun updateTeamMode(team: AgentTeamEntity, mode: OrchestrationMode) {
        viewModelScope.launch {
            repository.upsertTeam(team.copy(orchestrationMode = mode.name))
        }
    }

    fun rotateBridgeToken() {
        secretManager.rotateBridgeToken()
        _bridgeTokenPreview.value = secretManager.getRedactedTokenPreview()
        _toastBanner.value = "Rotated Keystore-backed loopback bridge token. Update NEXA_BRIDGE_TOKEN in Termux."
    }

    fun getBridgeSetupCommands(): String =
        TermuxBridgeScriptProvider.generateSetupCommands(
            port = settings.value.bridgePort,
            tokenPlaceholder = secretManager.getOrCreateBridgeToken()
        )

    fun getBridgeScriptSource(): String = TermuxBridgeScriptProvider.bridgePythonScript

    fun getAntigravitySetupGuide(): String = antigravityAdapter.getSetupInstructions()
    fun getOpenCodeSetupGuide(): String = openCodeAdapter.getSetupInstructions()
    fun getElevatedSetupGuide(): String = elevatedBridgeManager.getElevatedSetupGuide()
    fun getLinuxDistroSetupGuide(): String = TermuxBridgeScriptProvider.generateLinuxDistroSetupCommands(
        distro = settings.value.linuxEnvironmentMode.distroId ?: "debian"
    )

    fun setThemeMode(mode: ThemeMode) = viewModelScope.launch { preferences.setThemeMode(mode) }
    fun setAccentTheme(accent: AccentTheme) = viewModelScope.launch { preferences.setAccentTheme(accent) }
    fun setLiquidGlassEnabled(enabled: Boolean) = viewModelScope.launch { preferences.setLiquidGlassEnabled(enabled) }
    fun setReducedMotion(enabled: Boolean) = viewModelScope.launch { preferences.setReducedMotion(enabled) }
    fun setDeviceAccessMode(mode: DeviceAccessMode) = viewModelScope.launch { preferences.setDeviceAccessMode(mode) }
    fun setElevatedBackendMode(mode: ElevatedBackendMode) = viewModelScope.launch { preferences.setElevatedBackendMode(mode) }
    fun setLinuxEnvironmentMode(mode: LinuxEnvironmentMode) = viewModelScope.launch { preferences.setLinuxEnvironmentMode(mode) }
    fun setBridgePort(port: Int) = viewModelScope.launch { preferences.setBridgePort(port) }
    fun setMaxConcurrentAgents(limit: Int) = viewModelScope.launch { preferences.setMaxConcurrentAgents(limit) }

    // Elevated Termux Wireless ADB & Shizuku actions
    fun connectWirelessAdb(host: String, port: Int) {
        viewModelScope.launch {
            preferences.setAdbTarget(host, port)
            val res = elevatedBridgeManager.connectWirelessAdb(
                bridgePort = settings.value.bridgePort,
                host = host,
                port = port,
                workingDir = workspacesRoot.canonicalPath
            )
            _toastBanner.value = if (res.success) {
                res.stdout.trim().ifBlank { "Connected to Wireless ADB $host:$port." }
            } else {
                res.stderr.ifBlank { "ADB connect failed (exit ${res.exitCode})." }
            }
            refreshTermuxAndBridge()
        }
    }

    fun pairWirelessAdb(host: String, pairPort: Int, pairCode: String) {
        viewModelScope.launch {
            val res = elevatedBridgeManager.pairWirelessAdb(
                bridgePort = settings.value.bridgePort,
                host = host,
                pairPort = pairPort,
                pairCode = pairCode,
                workingDir = workspacesRoot.canonicalPath
            )
            _toastBanner.value = if (res.success) {
                res.stdout.trim().ifBlank { "Paired Wireless ADB on $host:$pairPort." }
            } else {
                res.stderr.ifBlank { "ADB pairing failed (exit ${res.exitCode})." }
            }
            refreshTermuxAndBridge()
        }
    }

    fun launchShizukuApp() {
        val res = elevatedBridgeManager.launchShizukuApp()
        if (res.isFailure) {
            _toastBanner.value = res.exceptionOrNull()?.message
        }
    }

    // Play-Policy Compliant Storage (SAF Persistable Tree) & Device Permissions
    fun onStorageTreeGranted(treeUri: Uri) {
        viewModelScope.launch {
            val res = devicePermissionsManager.persistSafFolderPermission(treeUri)
            if (res.isSuccess) {
                val label = res.getOrThrow()
                preferences.setGrantedStorageTree(treeUri.toString(), label)
                refreshPermissionSnapshot()
                _toastBanner.value = "Storage folder granted: $label"
            } else {
                _toastBanner.value = "Unable to persist storage access: ${res.exceptionOrNull()?.message}"
            }
        }
    }

    fun clearStorageTreeGrant() {
        viewModelScope.launch {
            preferences.setGrantedStorageTree(null, null)
            refreshPermissionSnapshot()
            _toastBanner.value = "Cleared saved external storage folder grant."
        }
    }

    fun openBatteryOptimizationSettings() {
        val res = devicePermissionsManager.openBatteryOptimizationSettings()
        if (res.isFailure) _toastBanner.value = "Unable to open Battery Optimization settings."
    }

    fun openAppDetailsSettings() {
        val res = devicePermissionsManager.openAppDetailsSettings()
        if (res.isFailure) _toastBanner.value = "Unable to open Android App Settings."
    }

    // Shared Agent Skills & Prompt Instructions CRUD
    fun downloadSkillFromUrl(url: String, optionalName: String, category: String) {
        if (url.isBlank()) return
        viewModelScope.launch {
            val res = skillRepositoryManager.downloadAndInstallSkill(
                rawUrl = url,
                optionalName = optionalName.takeIf { it.isNotBlank() },
                category = category.ifBlank { "Downloaded" },
                installedByAgent = null,
                sharedWithAllAgents = true
            )
            _toastBanner.value = if (res.isSuccess) {
                val saved = res.getOrThrow()
                "Downloaded '${saved.name}' — shared across all agents & teams."
            } else {
                res.exceptionOrNull()?.message ?: "Skill download failed."
            }
        }
    }

    fun createCustomSkill(
        name: String,
        category: String,
        description: String,
        contentMarkdown: String,
        sharedWithAllAgents: Boolean
    ) {
        viewModelScope.launch {
            val res = skillRepositoryManager.saveCustomSkill(
                name = name,
                category = category,
                description = description,
                contentMarkdown = contentMarkdown,
                sharedWithAllAgents = sharedWithAllAgents
            )
            _toastBanner.value = if (res.isSuccess) {
                "Added skill '${res.getOrThrow().name}'."
            } else {
                res.exceptionOrNull()?.message ?: "Could not save skill."
            }
        }
    }

    fun toggleSkillEnabled(skillId: String, enabled: Boolean) = viewModelScope.launch {
        repository.setSkillEnabled(skillId, enabled)
    }

    fun toggleSkillShared(skillId: String, shared: Boolean) = viewModelScope.launch {
        repository.setSkillShared(skillId, shared)
    }

    fun deleteSkill(skill: AgentSkillEntity) = viewModelScope.launch {
        skillRepositoryManager.deleteSkillAndMirror(skill)
        _toastBanner.value = "Removed skill '${skill.name}'."
    }

    fun savePromptInstruction(
        existingId: String?,
        title: String,
        scope: PromptScope,
        content: String,
        sharedWithAllAgents: Boolean
    ) {
        if (title.isBlank() || content.isBlank()) return
        viewModelScope.launch {
            val now = System.currentTimeMillis()
            repository.upsertPromptInstruction(
                PromptInstructionEntity(
                    id = existingId ?: "prm_${UUID.randomUUID().toString().take(8)}",
                    title = title.trim(),
                    scope = scope.name,
                    content = content.trim(),
                    priority = 1,
                    sharedWithAllAgents = sharedWithAllAgents,
                    enabled = true,
                    updatedAt = now
                )
            )
            _toastBanner.value = if (existingId == null) "Added prompt instruction '$title'." else "Updated '$title'."
        }
    }

    fun togglePromptEnabled(id: String, enabled: Boolean) = viewModelScope.launch {
        repository.setPromptEnabled(id, enabled)
    }

    fun togglePromptShared(id: String, shared: Boolean) = viewModelScope.launch {
        repository.setPromptShared(id, shared)
    }

    fun deletePromptInstruction(id: String) = viewModelScope.launch {
        repository.deletePromptInstruction(id)
        _toastBanner.value = "Deleted prompt instruction."
    }

    // External CLI Tools (Remotion, Rea, FFmpeg, custom Termux binaries)
    fun addExternalTool(
        name: String,
        category: String,
        binaryCommand: String,
        defaultArgs: String,
        installCommand: String,
        skillUrl: String,
        description: String
    ) {
        if (name.isBlank() || binaryCommand.isBlank()) return
        viewModelScope.launch {
            val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank {
                binaryCommand.lowercase().replace(Regex("[^a-z0-9]+"), "")
            }
            val entity = ExternalToolEntity(
                id = "ext_${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                slug = slug,
                category = category.ifBlank { "CLI Tool" },
                binaryCommand = binaryCommand.trim(),
                defaultArgs = defaultArgs.trim(),
                installCommand = installCommand.trim(),
                skillUrl = skillUrl.trim().takeIf { it.isNotBlank() },
                description = description.trim().ifBlank { "Custom external Termux CLI tool (`${binaryCommand.trim()}`)." },
                installedInTermux = false,
                sharedWithAllAgents = true,
                enabled = true
            )
            repository.upsertExternalTool(entity)
            _toastBanner.value = "Added tool '${entity.name}' (shared with all agents)."
            if (skillUrl.isNotBlank() && skillUrl.startsWith("https://")) {
                downloadSkillFromUrl(skillUrl, "${entity.name} Skill", entity.category)
            }
        }
    }

    fun toggleExternalToolEnabled(id: String, enabled: Boolean) = viewModelScope.launch {
        repository.setExternalToolEnabled(id, enabled)
    }

    fun toggleExternalToolShared(id: String, shared: Boolean) = viewModelScope.launch {
        repository.setExternalToolShared(id, shared)
    }

    fun deleteExternalTool(tool: ExternalToolEntity) = viewModelScope.launch {
        repository.deleteExternalTool(tool.id)
        _toastBanner.value = "Removed tool '${tool.name}'."
    }

    fun probeExternalTool(tool: ExternalToolEntity) = viewModelScope.launch {
        val cfg = settings.value
        val exec = termuxBridgeClient.executeCommand(
            port = cfg.bridgePort,
            args = listOf("which", tool.binaryCommand.trim()),
            workingDir = workspacesRoot.canonicalPath,
            timeoutSec = 10,
            linuxMode = cfg.linuxEnvironmentMode
        )
        val detectedPath = exec.stdout.trim().takeIf { exec.success && it.isNotBlank() }
        repository.updateExternalToolProbe(
            id = tool.id,
            installed = detectedPath != null,
            path = detectedPath
        )
        _toastBanner.value = if (detectedPath != null) {
            "Verified '${tool.binaryCommand}' in ${cfg.linuxEnvironmentMode.label} at $detectedPath."
        } else {
            "'${tool.binaryCommand}' not found in ${cfg.linuxEnvironmentMode.label}. Install it or verify your Termux bridge."
        }
    }

    fun probeAllExternalTools() = viewModelScope.launch {
        val tools = repository.getAllExternalTools()
        if (tools.isEmpty()) return@launch
        val cfg = settings.value
        var foundCount = 0
        for (tool in tools) {
            val exec = termuxBridgeClient.executeCommand(
                port = cfg.bridgePort,
                args = listOf("which", tool.binaryCommand.trim()),
                workingDir = workspacesRoot.canonicalPath,
                timeoutSec = 8,
                linuxMode = cfg.linuxEnvironmentMode
            )
            val path = exec.stdout.trim().takeIf { exec.success && it.isNotBlank() }
            if (path != null) foundCount++
            repository.updateExternalToolProbe(tool.id, path != null, path)
        }
        _toastBanner.value = "Probed ${tools.size} tool(s) in ${cfg.linuxEnvironmentMode.label}: $foundCount ready."
    }

    /**
     * Emergency Stop All:
     * 1. Cancels all active orchestration coroutines
     * 2. Stops active MediaProjection capture session
     * 3. Pauses AccessibilityService automation
     * 4. Sends stop-all to Termux loopback bridge
     * 5. Marks active tasks/agents/approvals stopped in Room & reports exact outcome
     */
    fun executeEmergencyStopAll() {
        viewModelScope.launch {
            val cancelledJobs = orchestrationEngine.cancelAllActiveRuns()
            ScreenCaptureController.stopActiveCaptureSession(appContext)
            NexaAccessibilityService.setPaused(true)
            preferences.setAccessibilityPaused(true)
            permissionPolicy.clearAllGrants()
            val bridgeResult = termuxBridgeClient.stopAllSessions(settings.value.bridgePort)
            repository.markEmergencyStopInDb()
            repository.insertEvent(
                ExecutionEventEntity(
                    id = "evt_stop_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = workspaces.value.firstOrNull()?.id ?: "global",
                    eventType = "EMERGENCY_STOP_ALL",
                    title = "Stop All executed",
                    detail = "Cancelled $cancelledJobs active loop(s); ${bridgeResult.note}; screen capture stopped; accessibility paused.",
                    status = "CANCELLED",
                    verificationNote = "All Nexa-owned operations halted"
                )
            )
            _lastStopAllReport.value = StopAllReport(
                cancelledOrchestrationJobs = cancelledJobs,
                bridgeNote = bridgeResult.note,
                captureStopped = true,
                accessibilityPaused = true
            )
        }
    }
}
