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
import com.example.core.database.ChatSessionEntity
import com.example.core.database.ExecutionEventEntity
import com.example.core.database.ExternalToolEntity
import com.example.core.database.NexaDatabase
import com.example.core.database.NexaRepository
import com.example.core.database.PromptInstructionEntity
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.model.AccentTheme
import com.example.core.model.AgentPermissionPreset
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
import com.example.device.AttachmentKind
import com.example.device.AttachmentResolver
import com.example.device.ChatAttachmentItem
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
import com.example.core.database.CustomEndpointEntity
import com.example.core.model.ApiProviderFormat
import com.example.core.model.TaskPriority
import com.example.execution.api.CustomApiEndpointClient
import com.example.execution.api.EndpointTestResult
import com.example.execution.mcp.PendingMcpOAuthSession
import com.example.execution.mcp.RemoteMcpClient
import com.example.orchestration.AgentHandoffPackage
import com.example.orchestration.FeasibilityMatrixProvider
import com.example.orchestration.OrchestrationEngine
import com.example.orchestration.OrchestrationRunState
import com.example.orchestration.PlanVersionSnapshot
import com.example.orchestration.SteeringInstructionRecord
import com.example.orchestration.SteeringType
import com.example.orchestration.StopAllReport
import com.example.orchestration.WorkspaceCheckpointSnapshot
import com.example.ui.screens.BuiltInMcpTemplates
import com.example.ui.screens.McpServerTemplate
import kotlinx.coroutines.Dispatchers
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
    val terminalSessionId: String = "",
    val agentName: String = "Command Console",
    val isRunning: Boolean = false,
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
    val attachmentResolver = AttachmentResolver(appContext)

    private val antigravityAdapter = AntigravityRuntimeAdapter()
    private val openCodeAdapter = OpenCodeRuntimeAdapter()
    val customApiClient = CustomApiEndpointClient()
    val remoteMcpClient = RemoteMcpClient()

    val toolBroker = DeviceToolBroker(
        context = appContext,
        repository = repository,
        permissionPolicy = permissionPolicy,
        workspaceFileManager = workspaceFileManager,
        intentController = intentController,
        termuxDetector = termuxDetector,
        termuxBridgeClient = termuxBridgeClient,
        skillRepositoryManager = skillRepositoryManager,
        elevatedBridgeManager = elevatedBridgeManager,
        secretManager = secretManager,
        customApiClient = customApiClient,
        remoteMcpClient = remoteMcpClient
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

    val customEndpoints: StateFlow<List<CustomEndpointEntity>> = repository.customEndpoints
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val orchestrationRunState: StateFlow<OrchestrationRunState> = orchestrationEngine.runState
    val steeringRecords: StateFlow<List<SteeringInstructionRecord>> = orchestrationEngine.steeringController.steeringRecords
    val planVersions: StateFlow<List<PlanVersionSnapshot>> = orchestrationEngine.steeringController.planVersions
    val activeConstraintsByWorkspace: StateFlow<Map<String, List<String>>> = orchestrationEngine.steeringController.activeConstraintsByWorkspace
    val agentHandoffs: StateFlow<List<AgentHandoffPackage>> = orchestrationEngine.steeringController.handoffs
    val workspaceCheckpoints: StateFlow<List<WorkspaceCheckpointSnapshot>> = orchestrationEngine.steeringController.checkpoints
    val pendingRollbackConfirmation: StateFlow<SteeringInstructionRecord?> = orchestrationEngine.steeringController.pendingRollbackConfirmation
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

    private val _pendingAttachments = MutableStateFlow<List<ChatAttachmentItem>>(emptyList())
    val pendingAttachments: StateFlow<List<ChatAttachmentItem>> = _pendingAttachments.asStateFlow()

    private val _recentAttachments = MutableStateFlow<List<ChatAttachmentItem>>(emptyList())
    val recentAttachments: StateFlow<List<ChatAttachmentItem>> = _recentAttachments.asStateFlow()

    private val _attachmentError = MutableStateFlow<String?>(null)
    val attachmentError: StateFlow<String?> = _attachmentError.asStateFlow()

    private val _bridgeTokenPreview = MutableStateFlow(secretManager.getRedactedTokenPreview())
    val bridgeTokenPreview: StateFlow<String> = _bridgeTokenPreview.asStateFlow()

    private val _discoveredOpenCodeModels = MutableStateFlow<List<String>>(emptyList())
    val discoveredOpenCodeModels: StateFlow<List<String>> = _discoveredOpenCodeModels.asStateFlow()

    private val _discoveredEndpointModels = MutableStateFlow<Map<String, List<String>>>(emptyMap())
    val discoveredEndpointModels: StateFlow<Map<String, List<String>>> = _discoveredEndpointModels.asStateFlow()

    private val _testingEndpointId = MutableStateFlow<String?>(null)
    val testingEndpointId: StateFlow<String?> = _testingEndpointId.asStateFlow()

    private val _lastEndpointTestResult = MutableStateFlow<EndpointTestResult?>(null)
    val lastEndpointTestResult: StateFlow<EndpointTestResult?> = _lastEndpointTestResult.asStateFlow()

    private val _isScanningModels = MutableStateFlow(false)
    val isScanningModels: StateFlow<Boolean> = _isScanningModels.asStateFlow()

    private val _probingMcpSlug = MutableStateFlow<String?>(null)
    val probingMcpSlug: StateFlow<String?> = _probingMcpSlug.asStateFlow()

    private val _pendingMcpOAuthSession = MutableStateFlow<PendingMcpOAuthSession?>(null)
    val pendingMcpOAuthSession: StateFlow<PendingMcpOAuthSession?> = _pendingMcpOAuthSession.asStateFlow()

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
            combine(settings, accessibilityState) { cfg, a11y -> cfg to a11y }
                .collect { (cfg, a11y) ->
                    termuxBridgeClient.defaultProfileId = cfg.activeProfileId
                    toolBroker.activePermissionPreset = cfg.agentPermissionPreset
                    _permissionSnapshot.value = devicePermissionsManager.inspect(
                        savedStorageTreeUri = cfg.grantedStorageTreeUri,
                        savedStorageLabel = cfg.grantedStorageLabel,
                        accessibilityConnected = a11y.serviceConnected
                    )
                }
        }
    }

    fun observeWorkspaceMessages(workspaceId: String) = repository.observeMessagesForWorkspace(workspaceId)
    fun observeWorkspaceSessions(workspaceId: String) = repository.observeSessionsForWorkspace(workspaceId)
    fun observeSessionMessages(workspaceId: String, sessionId: String) =
        repository.observeMessagesForSession(workspaceId, sessionId)
    fun observeWorkspaceTasks(workspaceId: String) = repository.observeTasksForWorkspace(workspaceId)
    fun observeWorkspaceEvents(workspaceId: String) = repository.observeWorkspaceEvents(workspaceId)
    fun observeTeamAgents(teamId: String): Flow<List<AgentEntity>> = repository.observeAgentsByTeam(teamId)

    fun ensureDefaultSession(workspaceId: String) {
        viewModelScope.launch {
            repository.ensureDefaultSessionForWorkspace(workspaceId)
        }
    }

    fun createChatSession(
        workspaceId: String,
        title: String,
        selectedAgent: AgentEntity?,
        onCreated: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val session = repository.createChatSession(
                workspaceId = workspaceId,
                title = title,
                selectedAgentId = selectedAgent?.id,
                selectedAgentName = selectedAgent?.let { "${it.name} (${it.role})" } ?: "Auto (Squad Coordinator)"
            )
            onCreated(session.id)
            _toastBanner.value = "Sesi chat '${session.title}' dibuat."
        }
    }

    fun selectAgentForSession(session: ChatSessionEntity, selectedAgent: AgentEntity?) {
        viewModelScope.launch {
            val label = selectedAgent?.let { "${it.name} (${it.role})" } ?: "Auto (Squad Paralel)"
            repository.updateChatSession(
                session.copy(
                    selectedAgentId = selectedAgent?.id,
                    selectedAgentName = label
                )
            )
            _toastBanner.value = "Target chat diubah ke $label."
        }
    }

    fun selectAllSquadForSession(session: ChatSessionEntity) {
        viewModelScope.launch {
            repository.updateChatSession(
                session.copy(
                    selectedAgentId = OrchestrationEngine.ALL_SQUAD_AGENT_ID,
                    selectedAgentName = "Semua Squad (Paralel)"
                )
            )
            _toastBanner.value = "Mode Semua Squad aktif — semua agent (OpenCode & Antigravity) akan menjawab paralel."
        }
    }

    fun deleteChatSession(workspaceId: String, sessionId: String) {
        viewModelScope.launch {
            repository.deleteChatSession(workspaceId, sessionId)
            _toastBanner.value = "Sesi chat dihapus."
        }
    }

    fun clearSessionChat(workspaceId: String, sessionId: String) {
        viewModelScope.launch {
            repository.clearSessionMessages(workspaceId, sessionId)
            _toastBanner.value = "Riwayat sesi chat dibersihkan."
        }
    }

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

            if (health.connected && settings.value.linuxEnvironmentMode == LinuxEnvironmentMode.TERMUX_NATIVE) {
                val hasDebian = health.installedDistros.any { it.equals("debian", ignoreCase = true) }
                val hasUbuntu = health.installedDistros.any { it.equals("ubuntu", ignoreCase = true) }
                val usesProotBinary = health.agy.distro in setOf("debian", "ubuntu") ||
                    health.opencode.distro in setOf("debian", "ubuntu")
                if (hasDebian && (usesProotBinary || !health.agy.installed || !health.opencode.installed)) {
                    preferences.setLinuxEnvironmentMode(LinuxEnvironmentMode.PROOT_DEBIAN)
                } else if (hasUbuntu && usesProotBinary) {
                    preferences.setLinuxEnvironmentMode(LinuxEnvironmentMode.PROOT_UBUNTU)
                }
            }

            // Update persisted runtime records honestly from live probe
            val agyDiag = antigravityAdapter.evaluateFromBridge(health)
            listOf(
                "rt_antigravity_cli",
                "rt_antigravity_agyd",
                "rt_antigravity_debian",
                "rt_antigravity_termux"
            ).forEach { rtId ->
                repository.getRuntimeById(rtId)?.let { existing ->
                    repository.upsertRuntime(
                        existing.copy(
                            installed = agyDiag.installed,
                            detectedVersion = agyDiag.version,
                            authState = agyDiag.authState.name,
                            statusNote = agyDiag.statusNote
                        )
                    )
                }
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

    fun resolveSafTreeUriToPath(treeUri: Uri): String? {
        val rawSeg = Uri.decode(treeUri.lastPathSegment ?: return null)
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
                if (vol.equals("home", ignoreCase = true)) {
                    "/storage/emulated/0/Documents/$rel".trimEnd('/')
                } else {
                    "/storage/$vol/$rel".trimEnd('/')
                }
            }
            else -> null
        }
    }

    private suspend fun ensureDirectoryViaBridgeIfNeeded(path: String) {
        if (path.startsWith("/data/data/com.termux") || path.startsWith("/storage/") || path.startsWith("/root")) {
            val port = settings.value.bridgePort
            if (_bridgeHealth.value.connected) {
                runCatching {
                    termuxBridgeClient.executeCommand(
                        port = port,
                        args = listOf("mkdir", "-p", path),
                        workingDir = "",
                        timeoutSec = 10,
                        agentId = "system",
                        agentName = "Workspace Directory Manager"
                    )
                }
            }
        }
    }

    fun createWorkspace(
        name: String,
        instructions: String,
        teamId: String?,
        customRootPath: String? = null,
        safTreeUri: Uri? = null
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val resolvedPath = customRootPath?.trim()?.takeIf { it.isNotBlank() }
                ?: safTreeUri?.let { resolveSafTreeUriToPath(it) }
            val created = repository.createWorkspace(
                name = name,
                instructions = instructions,
                defaultTeamId = teamId,
                safTreeUri = safTreeUri?.toString(),
                customRootPath = resolvedPath
            )
            ensureDirectoryViaBridgeIfNeeded(created.rootPath)
            if (safTreeUri != null) {
                runCatching {
                    workspaceFileManager.importFromSafTree(safTreeUri, created.rootPath)
                }
            }
            _toastBanner.value = "Created project '${created.name}' at ${created.rootPath}."
        }
    }

    fun updateWorkspaceDirectory(
        workspace: WorkspaceEntity,
        newRootPath: String,
        safTreeUri: Uri? = null
    ) {
        viewModelScope.launch {
            val resolvedPath = newRootPath.trim().ifBlank {
                safTreeUri?.let { resolveSafTreeUriToPath(it) } ?: workspace.rootPath
            }
            val updated = repository.updateWorkspaceDirectory(
                workspace = workspace,
                newRootPath = resolvedPath,
                safTreeUri = safTreeUri?.toString() ?: workspace.safTreeUri
            )
            ensureDirectoryViaBridgeIfNeeded(updated.rootPath)
            if (safTreeUri != null && updated.rootPath.startsWith(workspacesRoot.canonicalPath)) {
                runCatching {
                    workspaceFileManager.importFromSafTree(safTreeUri, updated.rootPath)
                }
            }
            refreshWorkspaceFiles(updated.rootPath)
            _toastBanner.value = "Direktori project '${updated.name}' diubah ke ${updated.rootPath}."
        }
    }

    fun importSafFolderIntoWorkspace(workspace: WorkspaceEntity, treeUri: Uri) {
        viewModelScope.launch {
            val resolvedDirectPath = resolveSafTreeUriToPath(treeUri)
            val targetWorkspace = if (!resolvedDirectPath.isNullOrBlank()) {
                repository.updateWorkspaceDirectory(
                    workspace = workspace,
                    newRootPath = resolvedDirectPath,
                    safTreeUri = treeUri.toString()
                )
            } else {
                workspace
            }
            ensureDirectoryViaBridgeIfNeeded(targetWorkspace.rootPath)
            val res = workspaceFileManager.importFromSafTree(treeUri, targetWorkspace.rootPath)
            if (res.isSuccess) {
                val count = res.getOrDefault(0)
                repository.updateWorkspace(targetWorkspace.copy(safTreeUri = treeUri.toString()))
                refreshWorkspaceFiles(targetWorkspace.rootPath)
                _toastBanner.value = "Direktori project diset ke ${targetWorkspace.rootPath} ($count file disinkronkan)."
            } else if (!resolvedDirectPath.isNullOrBlank()) {
                refreshWorkspaceFiles(targetWorkspace.rootPath)
                _toastBanner.value = "Direktori project '${targetWorkspace.name}' diset ke ${targetWorkspace.rootPath}."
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

    fun deleteWorkspace(workspace: WorkspaceEntity) {
        viewModelScope.launch {
            repository.deleteWorkspacePermanently(workspace.id)
            runCatching {
                val rootCanon = workspacesRoot.canonicalFile
                val targetCanon = File(workspace.rootPath).canonicalFile
                if (targetCanon != rootCanon && targetCanon.path.startsWith(rootCanon.path + File.separator)) {
                    targetCanon.deleteRecursively()
                }
            }
            _toastBanner.value = "Deleted project '${workspace.name}' permanently."
        }
    }

    fun clearWorkspaceChat(workspaceId: String) {
        viewModelScope.launch {
            repository.clearWorkspaceMessages(workspaceId)
            _toastBanner.value = "Cleared agent chat history."
        }
    }

    fun deleteTask(taskId: String) {
        viewModelScope.launch {
            repository.deleteTask(taskId)
            _toastBanner.value = "Deleted task."
        }
    }

    fun openOrCreateChatWorkspace(teamId: String? = null, onReady: (String) -> Unit) {
        viewModelScope.launch {
            val current = workspaces.value
            val matched = if (teamId != null) {
                current.firstOrNull { it.defaultTeamId == teamId } ?: current.firstOrNull()
            } else {
                current.firstOrNull()
            }
            if (matched != null) {
                if (teamId != null && matched.defaultTeamId != teamId) {
                    repository.updateWorkspace(matched.copy(defaultTeamId = teamId))
                }
                onReady(matched.id)
            } else {
                val assignedTeamId = teamId ?: teams.value.firstOrNull()?.id
                val created = repository.createWorkspace(
                    name = "My First Workspace",
                    instructions = "Collaborate clearly, ask approval before risky actions, and verify outputs.",
                    defaultTeamId = assignedTeamId
                )
                onReady(created.id)
            }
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

    fun addUriAttachments(uris: List<Uri>, kind: AttachmentKind) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _attachmentError.value = null
            val resolvedItems = mutableListOf<ChatAttachmentItem>()
            uris.forEach { uri ->
                val res = attachmentResolver.resolveContentUri(uri, kind)
                if (res.isSuccess) {
                    resolvedItems.add(res.getOrThrow())
                } else {
                    val err = res.exceptionOrNull()?.message ?: "File tidak dapat diakses melalui ContentResolver."
                    _attachmentError.value = err
                    _toastBanner.value = err
                }
            }
            if (resolvedItems.isNotEmpty()) {
                val existingUris = _pendingAttachments.value.map { it.uriString }.toSet()
                val newOnes = resolvedItems.filter { it.uriString !in existingUris }
                _pendingAttachments.value = _pendingAttachments.value + newOnes
                recordRecentAttachments(newOnes)
            }
        }
    }

    fun addFolderUriAttachment(treeUri: Uri) {
        viewModelScope.launch {
            _attachmentError.value = null
            val res = attachmentResolver.resolveFolderTreeUri(treeUri)
            if (res.isSuccess) {
                val item = res.getOrThrow()
                if (_pendingAttachments.value.none { it.uriString == item.uriString }) {
                    _pendingAttachments.value = _pendingAttachments.value + item
                    recordRecentAttachments(listOf(item))
                }
            } else {
                val err = res.exceptionOrNull()?.message ?: "Folder SAF tidak dapat diakses."
                _attachmentError.value = err
                _toastBanner.value = err
            }
        }
    }

    fun addWorkspaceFileAttachment(workspaceRootPath: String, node: WorkspaceFileNode) {
        viewModelScope.launch {
            _attachmentError.value = null
            val res = attachmentResolver.resolveWorkspaceFile(workspaceRootPath, node)
            if (res.isSuccess) {
                val item = res.getOrThrow()
                if (_pendingAttachments.value.none { it.uriString == item.uriString }) {
                    _pendingAttachments.value = _pendingAttachments.value + item
                    recordRecentAttachments(listOf(item))
                }
            } else {
                val err = res.exceptionOrNull()?.message ?: "File workspace tidak dapat diakses."
                _attachmentError.value = err
                _toastBanner.value = err
            }
        }
    }

    fun addRecentAttachment(item: ChatAttachmentItem) {
        _attachmentError.value = null
        if (_pendingAttachments.value.none { it.uriString == item.uriString }) {
            _pendingAttachments.value = _pendingAttachments.value + item
        }
    }

    fun removePendingAttachment(attachmentId: String) {
        _pendingAttachments.value = _pendingAttachments.value.filterNot { it.id == attachmentId }
    }

    fun clearPendingAttachments() {
        _pendingAttachments.value = emptyList()
    }

    fun clearAttachmentError() {
        _attachmentError.value = null
    }

    private fun recordRecentAttachments(items: List<ChatAttachmentItem>) {
        if (items.isEmpty()) return
        val merged = (items + _recentAttachments.value)
            .distinctBy { it.uriString }
            .take(15)
        _recentAttachments.value = merged
    }

    private fun consumeResolvedAttachmentsBlock(): String {
        val current = _pendingAttachments.value
        if (current.isEmpty()) return ""
        _pendingAttachments.value = emptyList()
        _attachmentError.value = null
        return attachmentResolver.formatAttachmentsForAgentContext(current)
    }

    fun submitGoalToCoordinator(
        workspace: WorkspaceEntity,
        goalText: String,
        sessionId: String = "session_default",
        targetAgentId: String? = null
    ) {
        val attachmentBlock = consumeResolvedAttachmentsBlock()
        if (goalText.isBlank() && attachmentBlock.isBlank()) return
        val fullGoalText = buildString {
            if (goalText.isNotBlank()) {
                append(goalText.trim())
            } else {
                append("Analisis dan proses lampiran berikut.")
            }
            if (attachmentBlock.isNotBlank()) {
                append("\n\n")
                append(attachmentBlock)
            }
        }
        val teamId = workspace.defaultTeamId ?: teams.value.firstOrNull()?.id ?: return
        val cfg = settings.value
        orchestrationEngine.dispatchUserGoal(
            workspace = workspace,
            teamId = teamId,
            goalText = fullGoalText,
            activeAccessMode = cfg.deviceAccessMode,
            maxConcurrency = cfg.maxConcurrentAgents,
            bridgePort = cfg.bridgePort,
            linuxMode = cfg.linuxEnvironmentMode,
            sessionId = sessionId,
            targetAgentId = targetAgentId
        )
    }

    fun submitSteeringInstruction(
        workspace: WorkspaceEntity,
        instruction: String,
        explicitType: SteeringType? = null,
        priority: TaskPriority = TaskPriority.HIGH,
        targetAgentId: String? = null,
        targetAgentName: String? = null,
        sessionId: String = "session_default"
    ) {
        val attachmentBlock = consumeResolvedAttachmentsBlock()
        if (instruction.isBlank() && attachmentBlock.isBlank()) return
        val fullInstruction = buildString {
            if (instruction.isNotBlank()) {
                append(instruction.trim())
            } else {
                append("Gunakan referensi lampiran baru ini dalam eksekusi saat ini.")
            }
            if (attachmentBlock.isNotBlank()) {
                append("\n\n")
                append(attachmentBlock)
            }
        }
        val teamId = workspace.defaultTeamId ?: teams.value.firstOrNull()?.id ?: return
        val cfg = settings.value
        orchestrationEngine.submitSteeringInstruction(
            workspace = workspace,
            teamId = teamId,
            sessionId = sessionId,
            instruction = fullInstruction,
            explicitType = explicitType,
            priority = priority,
            targetAgentId = targetAgentId,
            targetAgentName = targetAgentName,
            activeAccessMode = cfg.deviceAccessMode,
            maxConcurrency = cfg.maxConcurrentAgents,
            bridgePort = cfg.bridgePort,
            linuxMode = cfg.linuxEnvironmentMode
        )
    }

    fun pauseActiveRun(workspaceId: String, sessionId: String = "session_default") {
        orchestrationEngine.pauseActiveRun(workspaceId, sessionId)
    }

    fun resumeActiveRun(workspaceId: String, sessionId: String = "session_default") {
        orchestrationEngine.resumeActiveRun(workspaceId, sessionId)
    }

    fun cancelCurrentOperation(
        workspaceId: String,
        sessionId: String = "session_default",
        reason: String = "Cancelled current operation via Run Toolbar"
    ) {
        orchestrationEngine.cancelCurrentOperation(workspaceId, sessionId, reason)
    }

    fun confirmPendingRollback(workspace: WorkspaceEntity, sessionId: String = "session_default") {
        val teamId = workspace.defaultTeamId ?: teams.value.firstOrNull()?.id ?: return
        val cfg = settings.value
        orchestrationEngine.confirmPendingRollback(
            workspace = workspace,
            teamId = teamId,
            sessionId = sessionId,
            bridgePort = cfg.bridgePort,
            linuxMode = cfg.linuxEnvironmentMode
        )
    }

    fun dismissPendingRollback(workspaceId: String, sessionId: String = "session_default") {
        orchestrationEngine.dismissPendingRollback(workspaceId, sessionId)
    }

    fun installMcpTemplate(
        workspace: WorkspaceEntity?,
        template: McpServerTemplate,
        apiToken: String
    ) {
        startMcpOAuthLogin(
            workspace = workspace,
            template = template,
            existingTool = null,
            customEndpointUrl = template.endpointUrl,
            clientIdInput = "",
            clientSecretInput = "",
            bearerTokenInput = apiToken
        )
    }

    fun startMcpOAuthLogin(
        workspace: WorkspaceEntity?,
        template: McpServerTemplate?,
        existingTool: ExternalToolEntity?,
        customEndpointUrl: String = "",
        clientIdInput: String = "",
        clientSecretInput: String = "",
        bearerTokenInput: String = ""
    ) {
        viewModelScope.launch {
            val slug = existingTool?.slug ?: template?.slug ?: return@launch
            val name = existingTool?.name ?: template?.name ?: slug
            val endpointUrl = customEndpointUrl.trim().ifBlank {
                existingTool?.endpointUrl?.ifBlank { template?.endpointUrl.orEmpty() }
                    ?: template?.endpointUrl.orEmpty()
            }
            val transportType = existingTool?.transportType?.takeIf { it != "STDIO" }
                ?: template?.transportType
                ?: if (endpointUrl.isNotBlank()) "REMOTE_OAUTH" else "STDIO"

            if (clientIdInput.isNotBlank()) {
                secretManager.saveSecret(secretManager.mcpClientIdKey(slug), clientIdInput.trim())
            }
            if (clientSecretInput.isNotBlank()) {
                secretManager.saveSecret(secretManager.mcpClientSecretKey(slug), clientSecretInput.trim())
            }

            val existing = existingTool ?: repository.getExternalToolBySlug(slug)

            // Direct token / tunnel setup without browser redirect
            if (bearerTokenInput.isNotBlank() || (transportType == "MCP_TUNNEL" && clientIdInput.isBlank() && template?.transportType == "MCP_TUNNEL")) {
                if (bearerTokenInput.isNotBlank()) {
                    secretManager.saveSecret(secretManager.mcpAccessTokenKey(slug), bearerTokenInput.trim())
                }
                val savedEntity = ExternalToolEntity(
                    id = existing?.id ?: "mcp_${slug.replace(Regex("[^a-z0-9]+"), "_")}",
                    name = name,
                    slug = slug,
                    category = "MCP Server",
                    binaryCommand = if (endpointUrl.isNotBlank()) "https" else (template?.command ?: existing?.binaryCommand ?: "npx"),
                    defaultArgs = if (endpointUrl.isNotBlank()) endpointUrl else (template?.args ?: existing?.defaultArgs ?: ""),
                    installCommand = template?.installCommand ?: existing?.installCommand ?: "",
                    skillUrl = existing?.skillUrl,
                    description = template?.description ?: existing?.description ?: "Remote MCP Server ($endpointUrl)",
                    installedInTermux = true,
                    detectedPath = endpointUrl.ifBlank { existing?.detectedPath },
                    installedByAgent = if (bearerTokenInput.isNotBlank()) {
                        "TOKEN=${secretManager.redactPreview(bearerTokenInput.trim())}"
                    } else existing?.installedByAgent,
                    sharedWithAllAgents = true,
                    enabled = true,
                    transportType = transportType,
                    endpointUrl = endpointUrl,
                    oauthStatus = "CONNECTED",
                    oauthAccountLabel = if (bearerTokenInput.isNotBlank()) "Token Active" else "Tunnel Active",
                    discoveredToolsCsv = existing?.discoveredToolsCsv.orEmpty()
                )
                repository.upsertExternalTool(savedEntity)
                val targetWorkspace = workspace ?: workspaces.value.firstOrNull()
                if (targetWorkspace != null) {
                    writeWorkspaceMcpJson(targetWorkspace)
                    refreshWorkspaceFiles(targetWorkspace.rootPath)
                }
                if (endpointUrl.isNotBlank()) {
                    probeRemoteMcpTools(targetWorkspace, savedEntity)
                } else {
                    _toastBanner.value = "MCP '$name' diaktifkan."
                }
                return@launch
            }

            if (endpointUrl.isBlank()) {
                _toastBanner.value = "Endpoint URL MCP tidak boleh kosong."
                return@launch
            }

            _probingMcpSlug.value = slug
            try {
                val savedClientId = clientIdInput.trim().ifBlank {
                    secretManager.getSecret(secretManager.mcpClientIdKey(slug)).orEmpty()
                }
                val savedClientSecret = clientSecretInput.trim().ifBlank {
                    secretManager.getSecret(secretManager.mcpClientSecretKey(slug))
                }
                val prepResult = remoteMcpClient.prepareOAuthSession(
                    slug = slug,
                    serverName = name,
                    endpointUrl = endpointUrl,
                    existingClientId = savedClientId,
                    existingClientSecret = savedClientSecret,
                    fallbackAuthEndpoint = template?.oauthAuthorizeUrl,
                    fallbackTokenEndpoint = template?.oauthTokenUrl,
                    fallbackScopes = template?.oauthScopes
                        ?.split(Regex("\\s+"))
                        ?.filter { it.isNotBlank() }
                        .orEmpty()
                )
                if (prepResult.isFailure) {
                    _toastBanner.value = prepResult.exceptionOrNull()?.message
                        ?: "Gagal menyiapkan sesi OAuth untuk $name."
                    return@launch
                }

                val session = prepResult.getOrThrow()
                _pendingMcpOAuthSession.value = session
                secretManager.saveSecret(secretManager.mcpClientIdKey(slug), session.clientId)
                session.clientSecret?.takeIf { it.isNotBlank() }?.let {
                    secretManager.saveSecret(secretManager.mcpClientSecretKey(slug), it)
                }
                secretManager.saveSecret(secretManager.mcpTokenEndpointKey(slug), session.tokenEndpoint)
                session.revocationEndpoint?.takeIf { it.isNotBlank() }?.let {
                    secretManager.saveSecret(secretManager.mcpRevocationEndpointKey(slug), it)
                }

                val pendingEntity = ExternalToolEntity(
                    id = existing?.id ?: "mcp_${slug.replace(Regex("[^a-z0-9]+"), "_")}",
                    name = name,
                    slug = slug,
                    category = "MCP Server",
                    binaryCommand = "https",
                    defaultArgs = endpointUrl,
                    installCommand = "",
                    skillUrl = existing?.skillUrl,
                    description = template?.description ?: existing?.description ?: "OAuth 2.1 Remote MCP ($endpointUrl)",
                    installedInTermux = true,
                    detectedPath = endpointUrl,
                    installedByAgent = existing?.installedByAgent,
                    sharedWithAllAgents = true,
                    enabled = true,
                    transportType = "REMOTE_OAUTH",
                    endpointUrl = endpointUrl,
                    oauthStatus = "PENDING",
                    oauthAccountLabel = "Menunggu Login Browser",
                    discoveredToolsCsv = existing?.discoveredToolsCsv.orEmpty()
                )
                repository.upsertExternalTool(pendingEntity)
                val targetWorkspace = workspace ?: workspaces.value.firstOrNull()
                if (targetWorkspace != null) {
                    writeWorkspaceMcpJson(targetWorkspace)
                    refreshWorkspaceFiles(targetWorkspace.rootPath)
                }

                val openRes = intentController.openUrl(session.authorizationUrl)
                if (openRes.isSuccess) {
                    _toastBanner.value = "Membuka login OAuth '$name' di browser..."
                } else {
                    _toastBanner.value = "Gagal membuka browser OAuth: ${openRes.exceptionOrNull()?.message}"
                }
            } finally {
                _probingMcpSlug.value = null
            }
        }
    }

    fun handleOAuthCallbackUri(uri: Uri) {
        viewModelScope.launch {
            val pending = _pendingMcpOAuthSession.value
            if (pending == null) {
                val err = uri.getQueryParameter("error_description") ?: uri.getQueryParameter("error")
                _toastBanner.value = if (!err.isNullOrBlank()) {
                    "OAuth dibatalkan: $err"
                } else {
                    "Callback OAuth diterima, tetapi tidak ada sesi login MCP yang sedang menunggu."
                }
                return@launch
            }

            _probingMcpSlug.value = pending.slug
            try {
                val tokenResult = remoteMcpClient.exchangeAuthorizationCode(pending, uri)
                _pendingMcpOAuthSession.value = null
                val existing = repository.getExternalToolBySlug(pending.slug)

                if (tokenResult.isFailure) {
                    val errMsg = tokenResult.exceptionOrNull()?.message ?: "Pertukaran kode OAuth gagal."
                    if (existing != null) {
                        repository.upsertExternalTool(
                            existing.copy(
                                oauthStatus = "ERROR",
                                oauthAccountLabel = "Login Gagal"
                            )
                        )
                    }
                    _toastBanner.value = errMsg
                    return@launch
                }

                val tokens = tokenResult.getOrThrow()
                secretManager.saveSecret(secretManager.mcpAccessTokenKey(pending.slug), tokens.accessToken)
                tokens.refreshToken?.takeIf { it.isNotBlank() }?.let {
                    secretManager.saveSecret(secretManager.mcpRefreshTokenKey(pending.slug), it)
                }

                val probe = remoteMcpClient.initializeAndListTools(
                    endpointUrl = pending.endpointUrl,
                    bearerToken = tokens.accessToken
                )
                val discoveredCsv = probe.tools.joinToString(",") { it.name }

                if (existing != null) {
                    val updated = existing.copy(
                        enabled = true,
                        installedInTermux = true,
                        oauthStatus = "CONNECTED",
                        oauthAccountLabel = "OAuth Connected",
                        discoveredToolsCsv = discoveredCsv.ifBlank { existing.discoveredToolsCsv },
                        installedByAgent = "OAUTH=${secretManager.redactPreview(tokens.accessToken)}"
                    )
                    repository.upsertExternalTool(updated)
                }

                workspaces.value.firstOrNull()?.let { ws ->
                    writeWorkspaceMcpJson(ws)
                    refreshWorkspaceFiles(ws.rootPath)
                }

                _toastBanner.value = if (probe.tools.isNotEmpty()) {
                    "OAuth '${existing?.name ?: pending.slug}' berhasil! (${probe.tools.size} tool MCP siap dipakai)"
                } else {
                    "OAuth '${existing?.name ?: pending.slug}' berhasil terhubung!"
                }
            } finally {
                _probingMcpSlug.value = null
            }
        }
    }

    fun probeRemoteMcpTools(workspace: WorkspaceEntity?, tool: ExternalToolEntity) {
        viewModelScope.launch {
            val endpointUrl = tool.endpointUrl.orEmpty().trim().ifBlank { tool.defaultArgs.trim() }
            if (!endpointUrl.startsWith("http://") && !endpointUrl.startsWith("https://")) {
                probeExternalTool(tool)
                return@launch
            }
            _probingMcpSlug.value = tool.slug
            try {
                var accessToken = secretManager.getSecret(secretManager.mcpAccessTokenKey(tool.slug))
                val customHeaders = parseCustomHeaderPair(tool.installedByAgent)
                var res = remoteMcpClient.initializeAndListTools(
                    endpointUrl = endpointUrl,
                    bearerToken = accessToken,
                    customHeaders = customHeaders
                )
                if (res.requiresOAuth && !accessToken.isNullOrBlank()) {
                    val refreshToken = secretManager.getSecret(secretManager.mcpRefreshTokenKey(tool.slug))
                    val tokenEndpoint = secretManager.getSecret(secretManager.mcpTokenEndpointKey(tool.slug))
                    val clientId = secretManager.getSecret(secretManager.mcpClientIdKey(tool.slug))
                    val clientSecret = secretManager.getSecret(secretManager.mcpClientSecretKey(tool.slug))
                    if (!refreshToken.isNullOrBlank() && !tokenEndpoint.isNullOrBlank() && !clientId.isNullOrBlank()) {
                        val refreshed = remoteMcpClient.refreshAccessToken(
                            tokenEndpoint = tokenEndpoint,
                            clientId = clientId,
                            refreshToken = refreshToken,
                            clientSecret = clientSecret
                        )
                        if (refreshed.isSuccess) {
                            val newTokens = refreshed.getOrThrow()
                            accessToken = newTokens.accessToken
                            secretManager.saveSecret(secretManager.mcpAccessTokenKey(tool.slug), newTokens.accessToken)
                            res = remoteMcpClient.initializeAndListTools(
                                endpointUrl = endpointUrl,
                                bearerToken = accessToken,
                                customHeaders = customHeaders
                            )
                        }
                    }
                }

                val csv = res.tools.joinToString(",") { it.name }
                val newStatus = when {
                    res.connected -> "CONNECTED"
                    res.requiresOAuth -> "EXPIRED"
                    else -> tool.oauthStatus
                }
                repository.upsertExternalTool(
                    tool.copy(
                        installedInTermux = res.connected,
                        oauthStatus = newStatus,
                        discoveredToolsCsv = csv.ifBlank { tool.discoveredToolsCsv }
                    )
                )
                val targetWorkspace = workspace ?: workspaces.value.firstOrNull()
                if (targetWorkspace != null) {
                    writeWorkspaceMcpJson(targetWorkspace)
                    refreshWorkspaceFiles(targetWorkspace.rootPath)
                }
                _toastBanner.value = res.message
            } finally {
                _probingMcpSlug.value = null
            }
        }
    }

    fun disconnectAndRevokeMcp(workspace: WorkspaceEntity?, tool: ExternalToolEntity) {
        viewModelScope.launch {
            _probingMcpSlug.value = tool.slug
            try {
                val accessToken = secretManager.getSecret(secretManager.mcpAccessTokenKey(tool.slug))
                val revocationUrl = secretManager.getSecret(secretManager.mcpRevocationEndpointKey(tool.slug))
                val clientId = secretManager.getSecret(secretManager.mcpClientIdKey(tool.slug))
                if (!accessToken.isNullOrBlank()) {
                    remoteMcpClient.revokeTokenBestEffort(
                        revocationEndpoint = revocationUrl,
                        token = accessToken,
                        clientId = clientId
                    )
                }
                secretManager.deleteMcpSecrets(tool.slug)
                repository.upsertExternalTool(
                    tool.copy(
                        enabled = false,
                        installedInTermux = false,
                        installedByAgent = null,
                        oauthStatus = "NONE",
                        oauthAccountLabel = null,
                        discoveredToolsCsv = ""
                    )
                )
                val targetWorkspace = workspace ?: workspaces.value.firstOrNull()
                if (targetWorkspace != null) {
                    writeWorkspaceMcpJson(targetWorkspace)
                    refreshWorkspaceFiles(targetWorkspace.rootPath)
                }
                _toastBanner.value = "Akses OAuth / Token untuk '${tool.name}' berhasil dicabut & diputuskan."
            } finally {
                _probingMcpSlug.value = null
            }
        }
    }

    fun addCustomRemoteMcpServer(
        workspace: WorkspaceEntity?,
        name: String,
        transportType: String,
        endpointUrl: String,
        bearerToken: String,
        clientId: String,
        customHeaders: String,
        description: String,
        startOAuthImmediately: Boolean
    ) {
        if (name.isBlank() || endpointUrl.isBlank()) return
        viewModelScope.launch {
            val baseSlug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "custom" }
            val slug = if (baseSlug.endsWith("-mcp")) baseSlug else "$baseSlug-mcp"
            if (bearerToken.isNotBlank()) {
                secretManager.saveSecret(secretManager.mcpAccessTokenKey(slug), bearerToken.trim())
            }
            if (clientId.isNotBlank()) {
                secretManager.saveSecret(secretManager.mcpClientIdKey(slug), clientId.trim())
            }
            val entity = ExternalToolEntity(
                id = "mcp_${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                slug = slug,
                category = "MCP Server",
                binaryCommand = "https",
                defaultArgs = endpointUrl.trim(),
                installCommand = "",
                skillUrl = null,
                description = description.ifBlank {
                    when (transportType) {
                        "LOCAL_ENDPOINT" -> "Local MCP Endpoint (${endpointUrl.trim()})"
                        "MCP_TUNNEL" -> "Custom MCP Tunnel (${endpointUrl.trim()})"
                        "REMOTE_OAUTH" -> "Custom OAuth 2.1 MCP (${endpointUrl.trim()})"
                        else -> "Custom HTTPS MCP Endpoint (${endpointUrl.trim()})"
                    }
                },
                installedInTermux = true,
                detectedPath = endpointUrl.trim(),
                installedByAgent = customHeaders.takeIf { it.contains("=") },
                sharedWithAllAgents = true,
                enabled = true,
                transportType = transportType,
                endpointUrl = endpointUrl.trim(),
                oauthStatus = if (bearerToken.isNotBlank() || transportType == "MCP_TUNNEL" || transportType == "LOCAL_ENDPOINT") "CONNECTED" else "NONE",
                oauthAccountLabel = when {
                    bearerToken.isNotBlank() -> "Token Active"
                    transportType == "LOCAL_ENDPOINT" -> "Local Endpoint"
                    transportType == "MCP_TUNNEL" -> "Tunnel Ready"
                    else -> null
                },
                discoveredToolsCsv = ""
            )
            repository.upsertExternalTool(entity)
            val targetWorkspace = workspace ?: workspaces.value.firstOrNull()
            if (targetWorkspace != null) {
                writeWorkspaceMcpJson(targetWorkspace)
                refreshWorkspaceFiles(targetWorkspace.rootPath)
            }
            if (startOAuthImmediately) {
                startMcpOAuthLogin(
                    workspace = targetWorkspace,
                    template = null,
                    existingTool = entity,
                    customEndpointUrl = endpointUrl.trim(),
                    clientIdInput = clientId.trim(),
                    clientSecretInput = "",
                    bearerTokenInput = ""
                )
            } else {
                probeRemoteMcpTools(targetWorkspace, entity)
            }
        }
    }

    fun addCustomMcpServer(
        workspace: WorkspaceEntity?,
        name: String,
        binary: String,
        args: String,
        envVar: String,
        description: String
    ) {
        if (name.isBlank() || binary.isBlank()) return
        viewModelScope.launch {
            val baseSlug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "custom" }
            val slug = if (baseSlug.endsWith("-mcp")) baseSlug else "$baseSlug-mcp"
            val isUrl = binary.equals("https", ignoreCase = true) ||
                args.trim().startsWith("https://") ||
                args.trim().startsWith("http://")
            if (isUrl) {
                addCustomRemoteMcpServer(
                    workspace = workspace,
                    name = name,
                    transportType = "REMOTE_HTTP",
                    endpointUrl = args.trim(),
                    bearerToken = envVar.substringAfter("=", envVar).trim(),
                    clientId = "",
                    customHeaders = "",
                    description = description,
                    startOAuthImmediately = false
                )
                return@launch
            }
            val envKey = envVar.substringBefore("=").trim().takeIf { envVar.contains("=") }
            val envVal = envVar.substringAfter("=").trim().takeIf { envVar.contains("=") }.orEmpty()
            if (!envKey.isNullOrBlank() && envVal.isNotBlank()) {
                secretManager.saveSecret(secretManager.mcpAccessTokenKey(slug), envVal)
            }
            val entity = ExternalToolEntity(
                id = "mcp_${UUID.randomUUID().toString().take(8)}",
                name = name.trim(),
                slug = slug,
                category = "MCP Server",
                binaryCommand = binary.trim(),
                defaultArgs = args.trim(),
                installCommand = "",
                skillUrl = null,
                description = description.ifBlank { "Custom CLI MCP Server ($binary $args)" },
                installedInTermux = false,
                installedByAgent = if (!envKey.isNullOrBlank()) "$envKey=***" else null,
                sharedWithAllAgents = true,
                enabled = true,
                transportType = "STDIO",
                endpointUrl = "",
                oauthStatus = "NONE"
            )
            repository.upsertExternalTool(entity)
            val targetWorkspace = workspace ?: workspaces.value.firstOrNull()
            if (targetWorkspace != null) {
                writeWorkspaceMcpJson(targetWorkspace)
                refreshWorkspaceFiles(targetWorkspace.rootPath)
                _toastBanner.value = "Custom MCP '$name' ditulis ke ${targetWorkspace.name}/mcp.json!"
            } else {
                _toastBanner.value = "Custom MCP '$name' ditambahkan."
            }
        }
    }

    private fun parseCustomHeaderPair(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank() || !raw.contains("=") || raw.startsWith("TOKEN=") || raw.startsWith("OAUTH=")) {
            return emptyMap()
        }
        val k = raw.substringBefore("=").trim()
        val v = raw.substringAfter("=").trim()
        return if (k.isNotBlank() && v.isNotBlank()) mapOf(k to v) else emptyMap()
    }

    private suspend fun writeWorkspaceMcpJson(workspace: WorkspaceEntity) {
        val allMcp = repository.getAllExternalTools().filter {
            it.enabled && (it.category.contains("MCP", ignoreCase = true) || it.slug.endsWith("-mcp"))
        }
        val serversBlock = allMcp.joinToString(",\n") { tool ->
            val isRemote = tool.transportType != "STDIO" || !tool.endpointUrl.isNullOrBlank()
            if (isRemote) {
                val url = tool.endpointUrl.orEmpty().ifBlank { tool.defaultArgs }.replace("\"", "\\\"")
                val transportLabel = when (tool.transportType) {
                    "MCP_TUNNEL" -> "streamable-http"
                    "REMOTE_OAUTH" -> "streamable-http"
                    else -> "streamable-http"
                }
                val hasToken = secretManager.hasSecret(secretManager.mcpAccessTokenKey(tool.slug))
                val authLine = if (hasToken) {
                    ",\n      \"headers\": { \"Authorization\": \"Bearer \${NEXA_KEYSTORE_${tool.slug.uppercase().replace("-", "_")}}\" }"
                } else ""
                """    "${tool.slug}": {
      "transport": "$transportLabel",
      "url": "$url"$authLine
    }"""
            } else {
                val rawArgs = tool.defaultArgs.orEmpty()
                    .replace(".", workspace.rootPath)
                    .split(Regex("\\s+"))
                    .filter { it.isNotBlank() }
                val argsJson = rawArgs.joinToString(", ") { "\"${it.replace("\"", "\\\"")}\"" }
                """    "${tool.slug}": {
      "command": "${tool.binaryCommand}",
      "args": [$argsJson]
    }"""
            }
        }
        val jsonContent = "{\n  \"mcpServers\": {\n$serversBlock\n  }\n}\n"
        workspaceFileManager.writeFile(workspace.rootPath, "mcp.json", jsonContent)
    }

    fun runConsoleCommand(workspace: WorkspaceEntity, rawCommand: String) {
        val args = rawCommand.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (args.isEmpty()) return
        val tcId = "tc_cmd_${UUID.randomUUID().toString().take(6)}"
        val sessionId = "term_console_${UUID.randomUUID().toString().take(8)}"
        val pendingRecord = ConsoleCommandRecord(
            id = tcId,
            command = args.joinToString(" "),
            cwd = workspace.rootPath,
            terminalSessionId = sessionId,
            agentName = "Command Console",
            isRunning = true,
            result = BridgeExecResult(
                success = true,
                exitCode = 0,
                stdout = "Running in isolated session [$sessionId]...",
                stderr = "",
                durationMs = 0L,
                terminalSessionId = sessionId
            )
        )
        _consoleHistory.value = listOf(pendingRecord) + _consoleHistory.value.take(30)

        viewModelScope.launch(Dispatchers.IO) {
            val cfg = settings.value
            val result = toolBroker.submitToolCall(
                request = ToolCallRequest(
                    toolCallId = tcId,
                    agentId = "console_user",
                    agentName = "Command Console",
                    workspaceId = workspace.id,
                    toolId = "terminal.execute",
                    arguments = mapOf(
                        "args" to args.joinToString("\u001F"),
                        "cwd" to workspace.rootPath,
                        "terminalSessionId" to sessionId
                    ),
                    requestedScope = "${workspace.rootPath} :: ${args.joinToString(" ")}",
                    reason = "Execute command `${args.joinToString(" ")}` in session $sessionId"
                ),
                workspaceRootPath = workspace.rootPath,
                activeAccessMode = cfg.deviceAccessMode,
                bridgePort = cfg.bridgePort,
                linuxMode = cfg.linuxEnvironmentMode
            )

            val finalSessionId = result.structuredOutput["terminalSessionId"].orEmpty().ifBlank { sessionId }
            val completedRecord = ConsoleCommandRecord(
                id = result.toolCallId,
                command = args.joinToString(" "),
                cwd = workspace.rootPath,
                terminalSessionId = finalSessionId,
                agentName = "Command Console",
                isRunning = false,
                result = BridgeExecResult(
                    success = result.status.name == "SUCCEEDED",
                    exitCode = result.exitCode ?: -1,
                    stdout = result.structuredOutput["stdout"].orEmpty(),
                    stderr = result.structuredOutput["stderr"].orEmpty().ifBlank {
                        if (result.status.name != "SUCCEEDED") result.humanReadableSummary else ""
                    },
                    durationMs = result.durationMs,
                    terminalSessionId = finalSessionId
                )
            )
            _consoleHistory.value = _consoleHistory.value.map { existing ->
                if (existing.id == tcId) completedRecord else existing
            }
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
        permissionMode: DeviceAccessMode,
        customEndpointId: String? = null
    ) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = "agent_${UUID.randomUUID().toString().take(8)}"
            val resolvedEndpointId = if (runtimeId == "rt_custom_api") {
                customEndpointId ?: repository.getDefaultCustomEndpoint()?.id
            } else {
                null
            }
            repository.upsertAgent(
                AgentEntity(
                    id = id,
                    teamId = teamId,
                    name = name.trim(),
                    role = role.name,
                    runtimeId = runtimeId,
                    customEndpointId = resolvedEndpointId,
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

    fun updateAgentRuntime(agent: AgentEntity, newRuntimeId: String) {
        viewModelScope.launch {
            val defaultEndpoint = if (newRuntimeId == "rt_custom_api") {
                agent.customEndpointId?.let { repository.getCustomEndpointById(it) }
                    ?: repository.getDefaultCustomEndpoint()
            } else {
                null
            }
            updateAgentRuntimeAndEndpointInternal(agent, newRuntimeId, defaultEndpoint?.id)
        }
    }

    fun updateAgentRuntimeAndEndpoint(agent: AgentEntity, newRuntimeId: String, endpointId: String?) {
        viewModelScope.launch {
            updateAgentRuntimeAndEndpointInternal(agent, newRuntimeId, endpointId)
        }
    }

    private suspend fun updateAgentRuntimeAndEndpointInternal(
        agent: AgentEntity,
        newRuntimeId: String,
        endpointId: String?
    ) {
        val resolvedEndpointId = if (newRuntimeId == "rt_custom_api") {
            endpointId?.takeIf { it.isNotBlank() } ?: repository.getDefaultCustomEndpoint()?.id
        } else {
            null
        }
        val endpoint = resolvedEndpointId?.let { repository.getCustomEndpointById(it) }
        val runtimeLabel = when (newRuntimeId) {
            "rt_opencode" -> "OpenCode (Distro Debian)"
            "rt_antigravity_agyd" -> "Antigravity (agyd)"
            "rt_antigravity_debian" -> "Antigravity (agy Debian)"
            "rt_antigravity_termux" -> "Antigravity (agy Termux)"
            "rt_antigravity_cli" -> "Antigravity (Auto: agyd / Debian / Termux)"
            "rt_custom_acp" -> "Custom ACP CLI"
            "rt_custom_api" -> endpoint?.defaultModel?.takeIf { it.isNotBlank() } ?: "Custom HTTP API"
            else -> agent.modelLabel
        }
        val keepExistingCustomModel = agent.modelLabel.isNotBlank() &&
            !agent.modelLabel.contains(" ") &&
            !agent.modelLabel.contains("(") &&
            !agent.modelLabel.equals("default", ignoreCase = true) &&
            !agent.modelLabel.equals("Runtime default", ignoreCase = true)
        val nextModel = when {
            newRuntimeId == "rt_custom_api" && endpoint != null && endpoint.defaultModel.isNotBlank() &&
                (!keepExistingCustomModel || agent.runtimeId != "rt_custom_api") -> endpoint.defaultModel
            keepExistingCustomModel -> agent.modelLabel
            else -> runtimeLabel
        }
        repository.upsertAgent(
            agent.copy(
                runtimeId = newRuntimeId,
                customEndpointId = resolvedEndpointId,
                modelLabel = nextModel
            )
        )
        _toastBanner.value = if (endpoint != null && newRuntimeId == "rt_custom_api") {
            "Runtime '${agent.name}' diubah ke API '${endpoint.name}' ($nextModel)."
        } else {
            "Runtime '${agent.name}' diubah ke $runtimeLabel."
        }
    }

    fun updateAgentModel(agent: AgentEntity, newModel: String) {
        viewModelScope.launch {
            val trimmed = newModel.trim()
            val savedModel = if (trimmed.isBlank() || trimmed.equals("default", ignoreCase = true)) {
                "Default"
            } else {
                trimmed
            }
            repository.upsertAgent(agent.copy(modelLabel = savedModel))
            _toastBanner.value = "Model '${agent.name}' diubah ke $savedModel."
        }
    }

    fun updateAgentAcpScript(agent: AgentEntity, customScript: String) {
        viewModelScope.launch {
            val cleaned = customScript.trim()
            repository.updateAgentAcpScript(agent.id, cleaned)
            _toastBanner.value = if (cleaned.isBlank()) {
                "Script ACP '${agent.name}' direset ke default runtime."
            } else {
                "Script protocol ACP untuk '${agent.name}' berhasil disimpan."
            }
        }
    }

    fun updateRuntimeAcpScript(runtimeId: String, customScript: String) {
        viewModelScope.launch {
            val cleaned = customScript.trim()
            repository.updateRuntimeAcpScript(runtimeId, cleaned)
            _toastBanner.value = if (cleaned.isBlank()) {
                "Script ACP runtime '$runtimeId' direset ke default."
            } else {
                "Script protocol ACP runtime '$runtimeId' disimpan."
            }
        }
    }

    fun testAgentAcpScript(
        agent: AgentEntity,
        draftScript: String,
        workspaceDir: String = workspacesRoot.canonicalPath,
        onResult: (String) -> Unit = {}
    ) {
        viewModelScope.launch {
            val port = settings.value.bridgePort
            val effectiveScript = draftScript.trim().ifBlank {
                com.example.execution.acp.AcpProtocolScriptTemplates.defaultScriptForRuntime(agent.runtimeId)
            }
            val runner = com.example.execution.acp.AcpProtocolScriptTemplates.buildExecutableRunnerScript(effectiveScript)
            val modelArg = agent.modelLabel.trim().takeIf {
                it.isNotBlank() && !it.contains(" ") && !it.contains("(") && !it.equals("default", ignoreCase = true)
            }.orEmpty()
            val res = termuxBridgeClient.executeCommand(
                port = port,
                args = listOf("sh", "-c", runner, "nexa-acp-test", "Balas singkat: ACP_SCRIPT_OK", workspaceDir, "auto", modelArg, agent.name),
                workingDir = workspaceDir,
                timeoutSec = 45,
                agentId = agent.id,
                agentName = agent.name
            )
            val ansi = Regex("\u001B\\[[;?0-9]*[a-zA-Z]")
            val cleanOut = res.stdout.replace(ansi, "").trim()
            val cleanErr = res.stderr.replace(ansi, "").trim()
            val report = buildString {
                append("ExitCode=${res.exitCode} (${res.durationMs}ms)\n")
                if (cleanOut.isNotBlank()) {
                    append("STDOUT:\n${cleanOut.take(700)}\n")
                }
                if (cleanErr.isNotBlank()) {
                    append("STDERR:\n${cleanErr.take(500)}")
                }
                if (cleanOut.isBlank() && cleanErr.isBlank()) {
                    append("(Tidak ada output stdout/stderr)")
                }
            }.trim()
            onResult(report)
            _toastBanner.value = if (res.success && cleanOut.isNotBlank()) {
                "Tes Script ACP '${agent.name}' berhasil (exit 0)."
            } else {
                "Tes Script ACP selesai (exit ${res.exitCode}). Lihat log hasil tes."
            }
        }
    }

    fun hasEndpointApiKey(endpointId: String): Boolean =
        secretManager.hasSecret(secretManager.endpointSecretKey(endpointId))

    fun getEndpointKeyPreview(endpointId: String): String {
        val raw = secretManager.getSecret(secretManager.endpointSecretKey(endpointId)) ?: return ""
        return secretManager.redactPreview(raw)
    }

    fun clearEndpointTestResult() {
        _lastEndpointTestResult.value = null
    }

    fun saveCustomEndpoint(
        existingId: String?,
        name: String,
        providerFormat: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        customHeadersJson: String = "{}",
        isDefault: Boolean = false,
        enabled: Boolean = true
    ) {
        val cleanName = name.trim()
        val cleanUrl = baseUrl.trim()
        if (cleanName.isBlank() || cleanUrl.isBlank()) {
            _toastBanner.value = "Nama endpoint dan Base URL tidak boleh kosong."
            return
        }
        viewModelScope.launch {
            val id = existingId ?: "ep_${UUID.randomUUID().toString().take(8)}"
            val allExisting = repository.getAllCustomEndpoints()
            val makeDefault = isDefault || allExisting.isEmpty() || (existingId != null && repository.getCustomEndpointById(id)?.isDefault == true)
            val entity = CustomEndpointEntity(
                id = id,
                name = cleanName,
                providerFormat = providerFormat.name,
                baseUrl = cleanUrl,
                defaultModel = defaultModel.trim(),
                customHeadersJson = customHeadersJson.trim().ifBlank { "{}" },
                enabled = enabled,
                isDefault = makeDefault,
                updatedAt = System.currentTimeMillis()
            )
            repository.upsertCustomEndpoint(entity)
            if (apiKeyInput.isNotBlank()) {
                secretManager.saveSecret(secretManager.endpointSecretKey(id), apiKeyInput.trim())
            }
            _toastBanner.value = if (existingId == null) {
                "Endpoint API '$cleanName' disimpan (key terenkripsi di Keystore)."
            } else {
                "Endpoint API '$cleanName' diperbarui."
            }
        }
    }

    fun setDefaultCustomEndpoint(endpointId: String) {
        viewModelScope.launch {
            repository.setDefaultCustomEndpoint(endpointId)
            _toastBanner.value = "Endpoint default API diperbarui."
        }
    }

    fun toggleCustomEndpointEnabled(endpoint: CustomEndpointEntity, enabled: Boolean) {
        viewModelScope.launch {
            repository.upsertCustomEndpoint(
                endpoint.copy(enabled = enabled, updatedAt = System.currentTimeMillis())
            )
        }
    }

    fun deleteCustomEndpoint(endpoint: CustomEndpointEntity) {
        viewModelScope.launch {
            repository.deleteCustomEndpoint(endpoint.id)
            secretManager.deleteSecret(secretManager.endpointSecretKey(endpoint.id))
            _discoveredEndpointModels.value = _discoveredEndpointModels.value - endpoint.id
            _toastBanner.value = "Endpoint '${endpoint.name}' dan API key-nya dihapus."
        }
    }

    fun testAndFetchModelsCustomEndpoint(endpointId: String) {
        viewModelScope.launch {
            if (_testingEndpointId.value != null) return@launch
            _testingEndpointId.value = endpointId
            try {
                val ep = repository.getCustomEndpointById(endpointId)
                if (ep == null) {
                    _toastBanner.value = "Endpoint tidak ditemukan."
                    return@launch
                }
                val apiKey = secretManager.getSecret(secretManager.endpointSecretKey(ep.id))
                val res = customApiClient.fetchModels(ep, apiKey)
                _lastEndpointTestResult.value = res
                if (res.discoveredModels.isNotEmpty()) {
                    _discoveredEndpointModels.value = _discoveredEndpointModels.value + (ep.id to res.discoveredModels)
                }
                _toastBanner.value = res.message
            } finally {
                _testingEndpointId.value = null
            }
        }
    }

    fun testDraftCustomEndpoint(
        existingId: String?,
        name: String,
        providerFormat: ApiProviderFormat,
        baseUrl: String,
        defaultModel: String,
        apiKeyInput: String,
        customHeadersJson: String
    ) {
        viewModelScope.launch {
            val probeId = existingId ?: "ep_probe"
            _testingEndpointId.value = probeId
            try {
                val keyToUse = apiKeyInput.trim().takeIf { it.isNotBlank() }
                    ?: existingId?.let { secretManager.getSecret(secretManager.endpointSecretKey(it)) }
                val tempEntity = CustomEndpointEntity(
                    id = probeId,
                    name = name.ifBlank { providerFormat.displayName },
                    providerFormat = providerFormat.name,
                    baseUrl = baseUrl.trim(),
                    defaultModel = defaultModel.trim(),
                    customHeadersJson = customHeadersJson.trim().ifBlank { "{}" }
                )
                val res = customApiClient.fetchModels(tempEntity, keyToUse)
                _lastEndpointTestResult.value = res
                if (existingId != null && res.discoveredModels.isNotEmpty()) {
                    _discoveredEndpointModels.value = _discoveredEndpointModels.value + (existingId to res.discoveredModels)
                }
                _toastBanner.value = res.message
            } finally {
                _testingEndpointId.value = null
            }
        }
    }

    fun scanAvailableCliModels() {
        viewModelScope.launch {
            if (_isScanningModels.value) return@launch
            _isScanningModels.value = true
            try {
                val port = settings.value.bridgePort
                val script = """
                    if command -v proot-distro >/dev/null 2>&1; then
                      proot-distro login debian --shared-tmp -- bash -lc '
                        [ -f /root/.bashrc ] && . /root/.bashrc >/dev/null 2>&1 || true
                        export PATH="/root/.opencode/bin:/root/.local/bin:/root/.bun/bin:/root/.npm-global/bin:/root/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:${'$'}PATH"
                        for EXTRA_D in /root/.nvm/versions/node/*/bin; do [ -d "${'$'}EXTRA_D" ] && PATH="${'$'}EXTRA_D:${'$'}PATH"; done
                        opencode models 2>/dev/null || true
                      '
                    fi
                """.trimIndent()
                val res = termuxBridgeClient.executeCommand(
                    port = port,
                    args = listOf("sh", "-c", script),
                    workingDir = "",
                    timeoutSec = 25
                )
                val ansi = Regex("\u001B\\[[;?0-9]*[a-zA-Z]")
                val models = res.stdout
                    .replace(ansi, "")
                    .lineSequence()
                    .map { it.trim() }
                    .filter { line ->
                        line.isNotBlank() &&
                            !line.contains(" ") &&
                            (line.contains("/") || line.contains("-") || line.contains(".")) &&
                            line.length in 3..90
                    }
                    .distinct()
                    .toList()
                if (models.isNotEmpty()) {
                    _discoveredOpenCodeModels.value = models
                    _toastBanner.value = "Ditemukan ${models.size} model dari OpenCode CLI (Debian)."
                } else {
                    _toastBanner.value = "Tidak ada daftar model terdeteksi — kamu tetap bisa pilih preset atau ketik ID model manual."
                }
            } finally {
                _isScanningModels.value = false
            }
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

    fun deleteTeam(team: AgentTeamEntity) {
        viewModelScope.launch {
            repository.deleteTeam(team.id)
            _toastBanner.value = "Deleted squad '${team.name}'."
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

    fun getBridgeOnePasteInstaller(): String =
        TermuxBridgeScriptProvider.generateOnePasteInstallerCommand(
            port = settings.value.bridgePort,
            token = secretManager.getOrCreateBridgeToken()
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
    fun setAgentPermissionPreset(preset: AgentPermissionPreset) = viewModelScope.launch {
        preferences.setAgentPermissionPreset(preset)
        toolBroker.activePermissionPreset = preset
        _toastBanner.value = "Agent permission set to ${preset.label} (${preset.alignedAccessMode.code})."
    }
    fun setElevatedBackendMode(mode: ElevatedBackendMode) = viewModelScope.launch { preferences.setElevatedBackendMode(mode) }
    fun setLinuxEnvironmentMode(mode: LinuxEnvironmentMode) = viewModelScope.launch { preferences.setLinuxEnvironmentMode(mode) }
    fun setOnboardingCompleted(completed: Boolean) = viewModelScope.launch { preferences.setOnboardingCompleted(completed) }
    fun selectProfile(profileId: String) = viewModelScope.launch {
        preferences.setActiveProfile(profileId)
        _toastBanner.value = "Switched active CLI profile to '$profileId'."
    }
    fun addProfile(name: String) = viewModelScope.launch {
        val created = preferences.addProfile(name)
        _toastBanner.value = "Created & activated isolated profile '$created'."
    }
    fun removeProfile(profileId: String) = viewModelScope.launch {
        preferences.removeProfile(profileId)
        _toastBanner.value = "Removed profile '$profileId'."
    }
    fun getProfileLoginCommand(profileId: String): String =
        TermuxBridgeScriptProvider.generateProfileLoginCommand(profileId)
    fun setBridgePort(port: Int) = viewModelScope.launch { preferences.setBridgePort(port) }
    fun setMaxConcurrentAgents(limit: Int) = viewModelScope.launch { preferences.setMaxConcurrentAgents(limit) }

    fun startSavedBridgeViaRunCommand() {
        val result = termuxDetector.startSavedBridgeViaRunCommand()
        _toastBanner.value = if (result.isSuccess) {
            "Started Termux bridge via RUN_COMMAND. Probing connection..."
        } else {
            result.exceptionOrNull()?.message ?: "Run 1-Paste Setup inside Termux first to create ~/.nexa-bridge/start.sh."
        }
        viewModelScope.launch {
            kotlinx.coroutines.delay(2200)
            refreshTermuxAndBridge()
        }
    }

    /**
     * 1-Click Setup & Activate Loopback:
     * - Copies the Gboard-safe 1-Paste installer to clipboard via [onCopyToClipboard]
     * - If Termux is installed and RUN_COMMAND permission is granted, executes full setup & start automatically in the background
     * - If RUN_COMMAND isn't available yet, launches Termux with the 1-Paste installer ready on clipboard
     * - Automatically probes bridge health at 1.5s, 3.5s, and 6s so status turns green Connected automatically
     */
    fun oneClickSetupAndActivateLoopback(onCopyToClipboard: (String) -> Unit = {}) {
        val onePaste = getBridgeOnePasteInstaller()
        onCopyToClipboard(onePaste)
        val env = termuxDetector.inspect()
        _termuxStatus.value = env

        if (env.isTermuxInstalled && env.hasRunCommandPermission) {
            val res = termuxDetector.setupAndStartBridgeViaRunCommand(onePaste)
            if (res.isSuccess) {
                _toastBanner.value = "1-Click Loopback dijalankan otomatis di Termux! Memeriksa koneksi..."
            } else {
                termuxDetector.launchTermuxApp()
                _toastBanner.value = "Script 1-Paste disalin & Termux dibuka — cukup Paste + Enter."
            }
        } else if (env.isTermuxInstalled) {
            termuxDetector.launchTermuxApp()
            _toastBanner.value = "Script Loopback disalin & Termux dibuka — tempel (Paste) lalu tekan Enter."
        } else {
            _toastBanner.value = "Script Loopback disalin ke clipboard (${onePaste.length} chars). Pasang/buka Termux untuk menjalankan."
        }

        viewModelScope.launch {
            for (delayMs in listOf(1500L, 2200L, 3000L)) {
                kotlinx.coroutines.delay(delayMs)
                refreshTermuxAndBridge()
                if (_bridgeHealth.value.connected) {
                    _toastBanner.value = "Loopback Bridge aktif & terhubung di 127.0.0.1:${settings.value.bridgePort}!"
                    break
                }
            }
        }
    }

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
        workspaces.value.firstOrNull()?.let { ws ->
            writeWorkspaceMcpJson(ws)
            refreshWorkspaceFiles(ws.rootPath)
        }
    }

    fun toggleExternalToolShared(id: String, shared: Boolean) = viewModelScope.launch {
        repository.setExternalToolShared(id, shared)
    }

    fun deleteExternalTool(tool: ExternalToolEntity) = viewModelScope.launch {
        val accessToken = secretManager.getSecret(secretManager.mcpAccessTokenKey(tool.slug))
        val revocationUrl = secretManager.getSecret(secretManager.mcpRevocationEndpointKey(tool.slug))
        val clientId = secretManager.getSecret(secretManager.mcpClientIdKey(tool.slug))
        if (!accessToken.isNullOrBlank()) {
            remoteMcpClient.revokeTokenBestEffort(
                revocationEndpoint = revocationUrl,
                token = accessToken,
                clientId = clientId
            )
        }
        secretManager.deleteMcpSecrets(tool.slug)
        repository.deleteExternalTool(tool.id)
        workspaces.value.firstOrNull()?.let { ws ->
            writeWorkspaceMcpJson(ws)
            refreshWorkspaceFiles(ws.rootPath)
        }
        _toastBanner.value = "MCP / Tool '${tool.name}' dihapus & token OAuth dibersihkan."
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
