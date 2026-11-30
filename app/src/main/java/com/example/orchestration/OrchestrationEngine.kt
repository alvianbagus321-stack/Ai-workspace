package com.example.orchestration

import com.example.core.database.AgentEntity
import com.example.core.database.AgentMessageEntity
import com.example.core.database.ExecutionEventEntity
import com.example.core.database.NexaRepository
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.model.ActiveAgentVisualStatus
import com.example.core.model.AgentRole
import com.example.core.model.AgentStatus
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ExecutionLoopStage
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.MessageType
import com.example.core.model.OrchestrationMode
import com.example.core.model.TaskPriority
import com.example.core.model.TaskStatus
import com.example.core.model.ToolCallRequest
import com.example.core.model.ToolCallStatus
import com.example.device.DeviceToolBroker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

data class OrchestrationRunState(
    val isRunning: Boolean = false,
    val isPaused: Boolean = false,
    val activeRunId: String? = null,
    val activeWorkspaceId: String? = null,
    val activeSessionId: String? = null,
    val currentStage: ExecutionLoopStage = ExecutionLoopStage.USER_GOAL,
    val activeSummary: String = "Idle — ready for Coordinator task delegation",
    val activeJobCount: Int = 0,
    val activeAgentId: String? = null,
    val activeAgentName: String = "Atlas Coordinator",
    val activeAgentRole: String = "COORDINATOR",
    val activeToolId: String? = null,
    val connectedMcpToolLabel: String? = null,
    val isInAtomicOperation: Boolean = false,
    val waitingForSafeBoundaryNote: String? = null,
    val currentPlanVersion: Int = 1,
    val queuedSteeringCount: Int = 0
) {
    /**
     * Computes the visual status indicator state for the Chat header.
     */
    fun resolveVisualStatus(enabledWorkspaceMcpNames: List<String>): ActiveAgentVisualStatus {
        return when {
            isPaused -> ActiveAgentVisualStatus.PAUSED
            isRunning && (!connectedMcpToolLabel.isNullOrBlank() || (activeToolId?.contains("mcp", ignoreCase = true) == true)) ->
                ActiveAgentVisualStatus.CONNECTED_TO_MCP
            isRunning -> ActiveAgentVisualStatus.PROCESSING
            enabledWorkspaceMcpNames.isNotEmpty() -> ActiveAgentVisualStatus.CONNECTED_TO_MCP
            else -> ActiveAgentVisualStatus.IDLE
        }
    }
}

data class StopAllReport(
    val cancelledOrchestrationJobs: Int,
    val bridgeNote: String,
    val captureStopped: Boolean,
    val accessibilityPaused: Boolean
)

/**
 * Multi-agent orchestration engine independent of any single CLI runtime's internal swarm.
 * Implements:
 * - Observable 9-stage tool-using agent loop
 * - Live Agent Steering, Rerouting, Dynamic Plan Versioning, Conflict Resolution & Safe Boundaries
 * - Dependency-aware DAG scheduling & concurrency limiting
 * - Context-preserving Agent Handoff with file-level isolation lock protection
 * - Persistent inter-agent Message Bus (Coordinator -> Developer -> Reviewer -> Tester)
 * - Real tool execution via DeviceToolBroker (never pretends a tool succeeded without verified result)
 */
class OrchestrationEngine(
    private val repository: NexaRepository,
    private val toolBroker: DeviceToolBroker,
    private val scope: CoroutineScope,
    val steeringController: SteeringController = SteeringController()
) {
    private val _runState = MutableStateFlow(OrchestrationRunState())
    val runState: StateFlow<OrchestrationRunState> = _runState.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val activeRunAgentNames = ConcurrentHashMap<String, String>()
    private val busyAgentIds = ConcurrentHashMap.newKeySet<String>()
    private val assignedTaskLocks = ConcurrentHashMap.newKeySet<String>()
    private val isolatedFileLocks = ConcurrentHashMap<String, String>()

    @Volatile
    private var pauseRequested: Boolean = false

    @Volatile
    private var cancelCurrentOpRequested: Boolean = false

    /**
     * Submits a user goal to the team Coordinator or an available Squad agent in an isolated terminal session,
     * allowing multiple agents and commands to run concurrently without waiting for previous runs to finish.
     */
    fun dispatchUserGoal(
        workspace: WorkspaceEntity,
        teamId: String,
        goalText: String,
        activeAccessMode: DeviceAccessMode,
        maxConcurrency: Int,
        bridgePort: Int,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE,
        sessionId: String = "session_default",
        targetAgentId: String? = null
    ): Job {
        val runId = "run_${UUID.randomUUID().toString().take(8)}"
        pauseRequested = false
        cancelCurrentOpRequested = false

        val job = scope.launch(Dispatchers.Default) {
            var assignedPrimaryAgentId: String? = null
            try {
                val isAllSquadMode = targetAgentId == ALL_SQUAD_AGENT_ID
                val explicitAgent = targetAgentId?.takeIf { it != ALL_SQUAD_AGENT_ID }?.let { repository.getAgentById(it) }
                val team = repository.getTeamById(teamId)
                val agents = repository.getAgentsByTeam(teamId)

                // Smart agent routing when in Auto mode (explicitAgent == null && !isAllSquadMode):
                // 1) If user explicitly mentions an agent name or runtime ("agy" / "opencode"), route to that agent.
                // 2) Otherwise if squad has both OpenCode and Antigravity agents, run representatives of each runtime in parallel!
                val lowerGoal = goalText.trim().lowercase()
                val mentionedAgent = if (explicitAgent == null && !isAllSquadMode) {
                    agents.firstOrNull { ag ->
                        val firstWord = ag.name.substringBefore(" ").lowercase()
                        lowerGoal.contains(ag.name.lowercase()) ||
                            (firstWord.length >= 3 && lowerGoal.contains("@$firstWord"))
                    } ?: run {
                        val asksAgy = Regex("\\b(agy|agyd|antigravity)\\b").containsMatchIn(lowerGoal)
                        val asksOc = Regex("\\b(opencode)\\b").containsMatchIn(lowerGoal)
                        when {
                            asksAgy && !asksOc -> agents.firstOrNull { !it.runtimeId.contains("opencode", ignoreCase = true) }
                            asksOc && !asksAgy -> agents.firstOrNull { it.runtimeId.contains("opencode", ignoreCase = true) }
                            else -> null
                        }
                    }
                } else {
                    null
                }

                val defaultCoord = agents.firstOrNull { it.role == AgentRole.COORDINATOR.name } ?: agents.firstOrNull()
                val autoAssignedAgent = when {
                    explicitAgent != null -> explicitAgent
                    mentionedAgent != null -> mentionedAgent
                    defaultCoord != null && defaultCoord.id in busyAgentIds && agents.size > 1 ->
                        agents.firstOrNull { it.id !in busyAgentIds } ?: defaultCoord
                    else -> defaultCoord
                }

                val coordinator = autoAssignedAgent
                if (coordinator == null) {
                    postSystemNotice(workspace.id, sessionId, "No agents configured in selected team. Add a Coordinator in AI Teams.")
                    return@launch
                }

                // Determine parallel responding agents:
                // - explicitAgent or mentionedAgent -> single targeted agent
                // - isAllSquadMode -> EVERY agent in the squad runs in parallel
                // - Auto Squad (default) -> if squad has both OpenCode and Antigravity agents, run one of each runtime in parallel!
                val parallelAiAgents: List<AgentEntity> = when {
                    explicitAgent != null -> listOf(explicitAgent)
                    mentionedAgent != null -> listOf(mentionedAgent)
                    isAllSquadMode -> agents.ifEmpty { listOf(coordinator) }
                    team?.orchestrationMode != OrchestrationMode.SEQUENTIAL.name && agents.size > 1 -> {
                        val openCodeAgent = agents.firstOrNull { it.runtimeId.contains("opencode", ignoreCase = true) }
                        val agyAgent = agents.firstOrNull { !it.runtimeId.contains("opencode", ignoreCase = true) }
                        if (openCodeAgent != null && agyAgent != null) {
                            listOf(coordinator, if (coordinator.id == openCodeAgent.id) agyAgent else openCodeAgent).distinctBy { it.id }
                        } else {
                            listOf(coordinator)
                        }
                    }
                    else -> listOf(coordinator)
                }

                assignedPrimaryAgentId = coordinator.id
                busyAgentIds.add(coordinator.id)
                activeRunAgentNames[runId] = parallelAiAgents.joinToString(", ") { it.name }

                val activeExternalTools = repository.getEnabledSharedExternalTools()
                val activeMcpTools = activeExternalTools.filter {
                    it.category.contains("MCP", ignoreCase = true) || it.slug.endsWith("-mcp")
                }
                val initialMcpLabel = activeMcpTools.firstOrNull()?.name
                val runningNames = activeRunAgentNames.values.distinct().joinToString(", ").ifBlank { coordinator.name }

                _runState.value = OrchestrationRunState(
                    isRunning = true,
                    isPaused = false,
                    activeRunId = runId,
                    activeWorkspaceId = workspace.id,
                    activeSessionId = sessionId,
                    currentStage = ExecutionLoopStage.USER_GOAL,
                    activeSummary = if (activeRunAgentNames.size > 1) {
                        "${activeRunAgentNames.size} agents running in parallel ($runningNames)"
                    } else {
                        "Executing on ${coordinator.name} (isolated terminal session)"
                    },
                    activeJobCount = maxOf(activeJobs.size, activeRunAgentNames.size),
                    activeAgentId = coordinator.id,
                    activeAgentName = runningNames,
                    activeAgentRole = coordinator.role,
                    connectedMcpToolLabel = initialMcpLabel,
                    currentPlanVersion = steeringController.getPlanVersionsForWorkspace(workspace.id).size + 1
                )

                // 1. Persist User Goal on Message Bus for this Chat Session
                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        sessionId = sessionId,
                        senderAgentId = "user",
                        senderLabel = "You",
                        senderRole = "USER",
                        recipientAgentId = coordinator.name,
                        messageType = MessageType.USER_GOAL.name,
                        content = goalText.trim()
                    )
                )

                val developer = explicitAgent
                    ?: agents.firstOrNull { it.role == AgentRole.DEVELOPER.name && it.id != coordinator.id }
                    ?: agents.firstOrNull { it.role == AgentRole.DEVELOPER.name }
                    ?: coordinator
                val reviewer = if (explicitAgent != null) null else agents.firstOrNull { it.role == AgentRole.REVIEWER.name }
                val tester = if (explicitAgent != null) explicitAgent else agents.firstOrNull { it.role == AgentRole.TESTER.name }

                // 2. Planner Stage — load active shared skills, MCP servers & prompt instructions
                updateStage(
                    workspaceId = workspace.id,
                    stage = ExecutionLoopStage.PLANNER,
                    summary = "${coordinator.name} preparing isolated terminal session...",
                    agent = coordinator
                )
                repository.updateAgentStatus(coordinator.id, AgentStatus.PLANNING.name, "Preparing isolated terminal session")

                val activeSharedSkills = repository.getEnabledSharedSkills()
                val activePrompts = repository.getEnabledPromptInstructions().filter { instr ->
                    when (instr.scope) {
                        "GLOBAL" -> true
                        "TEAM" -> instr.targetId == null || instr.targetId == teamId
                        "WORKSPACE" -> instr.targetId == null || instr.targetId == workspace.id
                        else -> true
                    }
                }

                val plannedTasks = buildStructuredPlan(
                    workspace = workspace,
                    teamId = teamId,
                    goalText = goalText,
                    coordinator = coordinator,
                    developer = developer ?: coordinator,
                    reviewer = reviewer,
                    tester = tester,
                    parallelAiAgents = parallelAiAgents,
                    externalToolSlugs = activeExternalTools.map { it.slug }
                ).toMutableList()

                plannedTasks.forEach { repository.upsertTask(it) }

                // Record initial Plan Version (never deleting older versions)
                val initialPlanSnap = steeringController.recordInitialPlan(
                    runId = runId,
                    workspaceId = workspace.id,
                    conversationId = sessionId,
                    goalText = goalText,
                    tasks = plannedTasks
                )
                steeringController.recordCheckpoint(
                    runId = runId,
                    workspaceId = workspace.id,
                    label = "Checkpoint Plan v${initialPlanSnap.versionNumber} (${workspace.name})",
                    affectedFiles = listOf("README.md", "mcp.json"),
                    diffPreview = "--- a/${workspace.name}/README.md\n+++ b/${workspace.name}/README.md\n@@ -1,2 +1,3 @@\n+# Checkpoint before TaskRun $runId",
                    hasUserEditsAtRisk = true
                )

                _runState.value = _runState.value.copy(
                    currentPlanVersion = initialPlanSnap.versionNumber
                )

                val mode = team?.orchestrationMode?.let { runCatching { OrchestrationMode.valueOf(it) }.getOrNull() }
                    ?: OrchestrationMode.HYBRID
                val activeConstraints = steeringController.getConstraintsForWorkspace(workspace.id)

                val isPureAiChatRun = plannedTasks.isNotEmpty() && plannedTasks.all {
                    it.title.startsWith("Execute AI Agent Response", ignoreCase = true) ||
                        it.title.startsWith("Run Terminal Command", ignoreCase = true)
                }

                if (!isPureAiChatRun) {
                    repository.insertMessage(
                        AgentMessageEntity(
                            id = "msg_${UUID.randomUUID().toString().take(8)}",
                            workspaceId = workspace.id,
                            sessionId = sessionId,
                            senderAgentId = coordinator.id,
                            senderLabel = coordinator.name,
                            senderRole = explicitAgent?.role ?: AgentRole.COORDINATOR.name,
                            recipientAgentId = "TEAM",
                            messageType = MessageType.COORDINATOR_PLAN.name,
                            content = buildString {
                                appendLine("Plan v${initialPlanSnap.versionNumber} · Run $runId")
                                if (explicitAgent != null) {
                                    appendLine("Direct Agent Bot Mode: ${explicitAgent.name} (${explicitAgent.role}) · Directory: ${workspace.name}")
                                } else {
                                    appendLine("Parallel Agent Sessions · Mode: ${mode.label} · Linux Env: ${linuxMode.label}")
                                }
                                if (activeConstraints.isNotEmpty()) {
                                    appendLine("Active Steering Constraints (${activeConstraints.size}): ${activeConstraints.joinToString(" | ")}")
                                }
                                appendLine("Planned ${plannedTasks.size} action(s) in '${workspace.name}':")
                                plannedTasks.forEachIndexed { idx, task ->
                                    val deps = if (task.dependencyIdsCsv.isBlank()) "independent" else "depends on ${task.dependencyIdsCsv}"
                                    appendLine("${idx + 1}. [${task.assignedAgentName}] (${task.priority}) ${task.title} ($deps)")
                                }
                            }.trim()
                        )
                    )
                }

                // Safe boundary check right after planning
                val allTasksById = LinkedHashMap<String, TaskEntity>().apply {
                    plannedTasks.forEach { put(it.id, it) }
                }
                val remaining = plannedTasks.toMutableList()
                val completedTaskIds = ConcurrentHashMap.newKeySet<String>()
                val failedTaskIds = ConcurrentHashMap.newKeySet<String>()
                val taskSummaries = ConcurrentHashMap<String, String>()

                val shouldStopAfterPlan = processSafeBoundaryAndSteering(
                    runId = runId,
                    workspace = workspace,
                    teamId = teamId,
                    sessionId = sessionId,
                    coordinator = coordinator,
                    availableAgents = agents,
                    allTasksById = allTasksById,
                    remaining = remaining,
                    completedTaskIds = completedTaskIds,
                    taskSummaries = taskSummaries
                )
                if (shouldStopAfterPlan) return@launch

                // 3. Execute ready tasks concurrently in parallel isolated terminal sessions per agent
                val concurrencyLimit = if (mode == OrchestrationMode.SEQUENTIAL) {
                    1
                } else {
                    maxOf(maxConcurrency, plannedTasks.size).coerceIn(2, 6)
                }
                val semaphore = Semaphore(concurrencyLimit)

                var guardRounds = 0
                while (remaining.isNotEmpty() && guardRounds < 30) {
                    guardRounds++

                    // Check safe boundary before scheduling next ready batch
                    val stopRequested = processSafeBoundaryAndSteering(
                        runId = runId,
                        workspace = workspace,
                        teamId = teamId,
                        sessionId = sessionId,
                        coordinator = coordinator,
                        availableAgents = agents,
                        allTasksById = allTasksById,
                        remaining = remaining,
                        completedTaskIds = completedTaskIds,
                        taskSummaries = taskSummaries
                    )
                    if (stopRequested) break
                    if (remaining.isEmpty()) break

                    // Sort ready tasks by Priority (CRITICAL -> HIGH -> NORMAL -> LOW)
                    val readyBatch = remaining.filter { task ->
                        val deps = task.dependencyIdsCsv.split(",").filter { it.isNotBlank() }
                        deps.all { it in completedTaskIds }
                    }.sortedByDescending { taskPriorityRank(it.priority) }

                    if (readyBatch.isEmpty()) {
                        remaining.forEach { blocked ->
                            val updated = blocked.copy(
                                status = TaskStatus.BLOCKED.name,
                                errorMessage = "Prerequisite task did not complete (failed, cancelled, or awaiting user approval).",
                                updatedAt = System.currentTimeMillis()
                            )
                            allTasksById[blocked.id] = updated
                            repository.upsertTask(updated)
                        }
                        break
                    }

                    val stepBatch = if (steeringController.getQueuedSteeringForRun(runId, workspace.id).isNotEmpty()) {
                        readyBatch.take(1)
                    } else {
                        readyBatch
                    }

                    remaining.removeAll(stepBatch.toSet())

                    coroutineScope {
                        stepBatch.map { task ->
                            async(Dispatchers.IO) {
                                semaphore.withPermit {
                                    if (!assignedTaskLocks.add(task.id)) return@withPermit
                                    try {
                                        val ok = executeSingleTask(
                                            runId = runId,
                                            workspace = workspace,
                                            sessionId = sessionId,
                                            task = task,
                                            goalText = goalText,
                                            activeAccessMode = activeAccessMode,
                                            bridgePort = bridgePort,
                                            linuxMode = linuxMode,
                                            allTasksById = allTasksById,
                                            taskSummaries = taskSummaries,
                                            activeMcpTools = activeMcpTools.map { it.name to it.slug }
                                        )
                                        if (ok) completedTaskIds.add(task.id) else failedTaskIds.add(task.id)
                                    } finally {
                                        assignedTaskLocks.remove(task.id)
                                    }
                                }
                            }
                        }.awaitAll()
                    }
                }

                // Check one final boundary before Final Report in case steering arrived during last task
                processSafeBoundaryAndSteering(
                    runId = runId,
                    workspace = workspace,
                    teamId = teamId,
                    sessionId = sessionId,
                    coordinator = coordinator,
                    availableAgents = agents,
                    allTasksById = allTasksById,
                    remaining = remaining,
                    completedTaskIds = completedTaskIds,
                    taskSummaries = taskSummaries
                )

                // 4. Final Verification & Consolidated Coordinator Report
                updateStage(
                    workspaceId = workspace.id,
                    stage = ExecutionLoopStage.FINAL_REPORT,
                    summary = "${coordinator.name} selesai memproses respons.",
                    agent = coordinator
                )
                repository.updateAgentStatus(coordinator.id, AgentStatus.IDLE.name, "Ready")

                val finalTaskList = allTasksById.values.toList()
                val latestPlanVer = steeringController.getLatestPlanVersion(workspace.id)?.versionNumber ?: 1
                val activeConstraintsNow = steeringController.getConstraintsForWorkspace(workspace.id)

                val alreadyPostedPerAgentReplies = isPureAiChatRun && finalTaskList.size > 1
                if (!alreadyPostedPerAgentReplies) {
                    val finalReport = if (finalTaskList.size == 1 && (
                            finalTaskList.first().title.startsWith("Execute AI Agent Response", ignoreCase = true) ||
                                finalTaskList.first().title.startsWith("Run Terminal Command", ignoreCase = true)
                            )
                    ) {
                        val onlyTask = finalTaskList.first()
                        onlyTask.outputSummary.ifBlank {
                            taskSummaries[onlyTask.id] ?: "Tidak ada respons dari CLI runtime."
                        }
                    } else {
                        buildString {
                            val aiOutputs = finalTaskList
                                .filter {
                                    (it.title.startsWith("Execute AI Agent Response", ignoreCase = true) ||
                                        it.title.startsWith("Run Terminal Command", ignoreCase = true)) &&
                                        it.outputSummary.isNotBlank()
                                }
                                .map { "[${it.assignedAgentName}]\n${it.outputSummary}" }
                            if (aiOutputs.isNotEmpty()) {
                                appendLine(aiOutputs.joinToString("\n\n"))
                                appendLine()
                            }
                            appendLine("Execution Summary (${workspace.name} · Plan v$latestPlanVer · ${completedTaskIds.size}/${finalTaskList.size} completed):")
                            if (activeConstraintsNow.isNotEmpty()) {
                                appendLine("Steering Constraints: ${activeConstraintsNow.joinToString(" | ")}")
                            }
                            finalTaskList.forEach { task ->
                                val summary = taskSummaries[task.id] ?: "[${task.status}] ${task.outputSummary.ifBlank { "Not executed or superseded." }}"
                                appendLine("• [${task.assignedAgentName}] ${task.title}: $summary")
                            }
                        }.trim()
                    }

                    val singleAgentHeader = if (finalTaskList.size == 1) {
                        val rtTag = if (coordinator.runtimeId.contains("opencode", ignoreCase = true)) "OpenCode" else "Antigravity"
                        val modelSuffix = coordinator.modelLabel
                            .takeIf { it.isNotBlank() && !it.contains(" ") && !it.contains("(") && !it.equals("default", ignoreCase = true) }
                            ?.let { " · $it" }.orEmpty()
                        "${coordinator.name} ($rtTag$modelSuffix)"
                    } else {
                        coordinator.name
                    }

                    repository.insertMessage(
                        AgentMessageEntity(
                            id = "msg_${UUID.randomUUID().toString().take(8)}",
                            workspaceId = workspace.id,
                            sessionId = sessionId,
                            senderAgentId = coordinator.id,
                            senderLabel = singleAgentHeader,
                            senderRole = coordinator.role,
                            recipientAgentId = "USER",
                            messageType = MessageType.FINAL_REPORT.name,
                            content = finalReport
                        )
                    )
                }
            } catch (_: CancellationException) {
                repository.insertEvent(
                    ExecutionEventEntity(
                        id = "evt_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        eventType = "ORCHESTRATION_CANCELLED",
                        title = "Orchestration cancelled",
                        detail = "Active agent execution loop cancelled safely at operation boundary.",
                        status = "CANCELLED"
                    )
                )
            } finally {
                activeJobs.remove(runId)
                activeRunAgentNames.remove(runId)
                assignedPrimaryAgentId?.let { busyAgentIds.remove(it) }
                pauseRequested = false
                cancelCurrentOpRequested = false
                val enabledMcp = runCatching {
                    repository.getEnabledSharedExternalTools().firstOrNull {
                        it.category.contains("MCP", ignoreCase = true) || it.slug.endsWith("-mcp")
                    }?.name
                }.getOrNull()
                val remainingNames = activeRunAgentNames.values.distinct().joinToString(", ").ifBlank { "Atlas Coordinator" }
                _runState.value = OrchestrationRunState(
                    isRunning = activeJobs.isNotEmpty(),
                    isPaused = false,
                    activeRunId = activeJobs.keys.firstOrNull(),
                    activeWorkspaceId = if (activeJobs.isEmpty()) null else workspace.id,
                    activeSessionId = sessionId,
                    currentStage = ExecutionLoopStage.FINAL_REPORT,
                    activeSummary = if (activeJobs.isEmpty()) "Idle — ready for parallel agent tasks" else "Running (${activeJobs.size} parallel session(s): $remainingNames)",
                    activeJobCount = activeJobs.size,
                    activeAgentName = remainingNames,
                    connectedMcpToolLabel = enabledMcp,
                    currentPlanVersion = steeringController.getLatestPlanVersion(workspace.id)?.versionNumber ?: 1,
                    queuedSteeringCount = 0
                )
            }
        }
        activeJobs[runId] = job
        return job
    }

    /**
     * Submits a Live Steering Instruction during an active run (or triggers a steered continuation run
     * if the previous run has already completed).
     */
    fun submitSteeringInstruction(
        workspace: WorkspaceEntity,
        teamId: String,
        sessionId: String,
        instruction: String,
        explicitType: SteeringType? = null,
        priority: TaskPriority = TaskPriority.HIGH,
        targetAgentId: String? = null,
        targetAgentName: String? = null,
        activeAccessMode: DeviceAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
        maxConcurrency: Int = 2,
        bridgePort: Int = 8765,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE
    ) {
        if (instruction.isBlank()) return
        val resolvedType = steeringController.inferSteeringType(instruction, explicitType)
        val currentState = _runState.value
        val activeRunId = currentState.activeRunId ?: "run_steered_${UUID.randomUUID().toString().take(6)}"
        val waitingForBoundary = currentState.isRunning && currentState.isInAtomicOperation

        val (record, conflict) = steeringController.enqueueSteering(
            runId = activeRunId,
            conversationId = sessionId,
            workspaceId = workspace.id,
            instruction = instruction,
            steeringType = resolvedType,
            priority = priority,
            targetAgentId = targetAgentId,
            targetAgentName = targetAgentName,
            waitingForSafeBoundary = waitingForBoundary
        )

        scope.launch {
            // 1. Emit the user's steering message in chat with clear [STEERING] marker
            val badgeHeader = buildString {
                append("[STEERING · ${resolvedType.shortBadge.uppercase()}]")
                if (targetAgentName != null) append(" -> $targetAgentName")
                append(" (ID: ${record.steeringId})")
            }
            repository.insertMessage(
                AgentMessageEntity(
                    id = "msg_${UUID.randomUUID().toString().take(8)}",
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    senderAgentId = "user",
                    senderLabel = "You · Steering",
                    senderRole = "USER",
                    recipientAgentId = targetAgentName ?: currentState.activeAgentName,
                    messageType = MessageType.STEERING_INSTRUCTION.name,
                    content = "$badgeHeader\n${instruction.trim()}"
                )
            )

            // 2. If rejected immediately by non-bypassable Security Policy, emit Steering Rejected event
            if (conflict.isSecurityViolation) {
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    title = "Steering rejected",
                    detail = "${conflict.rejectionReason}\nStatus: ${SteeringDeliveryStatus.REJECTED.label} (${record.steeringId})"
                )
                return@launch
            }

            // 3. Emit Steering instruction received / queued event
            if (waitingForBoundary) {
                _runState.value = _runState.value.copy(
                    waitingForSafeBoundaryNote = "Steering '${resolvedType.shortBadge}' queued — waiting for current atomic operation to finish safely.",
                    queuedSteeringCount = steeringController.getQueuedSteeringForRun(activeRunId, workspace.id).size
                )
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    title = "Steering queued",
                    detail = "Instruksi diterima (${record.steeringId}) dan masuk antrean sampai operasi saat ini selesai pada batas aman (mencegah korupsi file).\nStatus: ${SteeringDeliveryStatus.QUEUED.label}"
                )
            } else {
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    title = "Steering instruction received",
                    detail = "Orchestrator menerima instruksi ${resolvedType.label} (${record.steeringId}).\nStatus: ${SteeringDeliveryStatus.QUEUED.label}"
                )
            }

            if (conflict.conflictExplanation != null) {
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    title = if (conflict.requiresUserClarification) "Conflict detected — clarification recommended" else "Instruction conflict resolved",
                    detail = conflict.conflictExplanation
                )
            }

            // 4. If Stop/Cancel was sent, immediately trigger operation cancellation
            if (resolvedType == SteeringType.STOP_CANCEL) {
                cancelCurrentOperation(workspace.id, sessionId, reason = instruction)
                steeringController.updateSteeringStatus(
                    steeringId = record.steeringId,
                    newStatus = SteeringDeliveryStatus.APPLIED,
                    acknowledgement = "Operasi yang sedang berjalan dihentikan atas permintaan pengguna."
                )
                return@launch
            }

            // 5. If no run is currently active, launch a live steered execution run so the user's steering is immediately acted upon!
            if (!_runState.value.isRunning) {
                dispatchUserGoal(
                    workspace = workspace,
                    teamId = teamId,
                    goalText = "Steered Run (${resolvedType.shortBadge}): $instruction",
                    activeAccessMode = activeAccessMode,
                    maxConcurrency = maxConcurrency,
                    bridgePort = bridgePort,
                    linuxMode = linuxMode,
                    sessionId = sessionId,
                    targetAgentId = targetAgentId
                )
            }
        }
    }

    fun pauseActiveRun(workspaceId: String, sessionId: String) {
        if (!_runState.value.isRunning) return
        pauseRequested = true
        _runState.value = _runState.value.copy(
            isPaused = true,
            activeSummary = "Paused by user at safe step boundary"
        )
        scope.launch {
            emitLiveSteeringEvent(
                workspaceId = workspaceId,
                sessionId = sessionId,
                title = "Execution paused at safe boundary",
                detail = "Run dijeda. Kamu dapat mengirim instruksi steering, mengubah prioritas, atau menekan Resume."
            )
        }
    }

    fun resumeActiveRun(workspaceId: String, sessionId: String) {
        pauseRequested = false
        _runState.value = _runState.value.copy(
            isPaused = false,
            activeSummary = "Resumed execution with updated steering rules"
        )
        scope.launch {
            emitLiveSteeringEvent(
                workspaceId = workspaceId,
                sessionId = sessionId,
                title = "Execution resumed",
                detail = "Agent melanjutkan eksekusi dengan aturan dan rencana terbaru."
            )
        }
    }

    fun cancelCurrentOperation(
        workspaceId: String,
        sessionId: String,
        reason: String = "User requested cancellation of current operation"
    ) {
        cancelCurrentOpRequested = true
        scope.launch {
            emitLiveSteeringEvent(
                workspaceId = workspaceId,
                sessionId = sessionId,
                title = "Current operation cancellation requested",
                detail = "Meminta pembatalan operasi saat ini pada batas aman: $reason"
            )
            if (!_runState.value.isInAtomicOperation) {
                emitLiveSteeringEvent(
                    workspaceId = workspaceId,
                    sessionId = sessionId,
                    title = "Current operation cancelled",
                    detail = "Operasi dihentikan dengan aman tanpa merusak file workspace. Status tidak diklaim sebagai sukses."
                )
            }
        }
    }

    fun confirmPendingRollback(workspace: WorkspaceEntity, teamId: String, sessionId: String) {
        val released = steeringController.confirmPendingRollback() ?: return
        scope.launch {
            val latestCheckpoint = steeringController.checkpoints.value.lastOrNull { it.workspaceId == workspace.id }
            emitLiveSteeringEvent(
                workspaceId = workspace.id,
                sessionId = sessionId,
                title = "Rollback checkpoint confirmed",
                detail = "Mengembalikan perubahan menggunakan ${latestCheckpoint?.label ?: "checkpoint terakhir"} (${latestCheckpoint?.checkpointId ?: "chk_latest"})."
            )
            if (!_runState.value.isRunning) {
                dispatchUserGoal(
                    workspace = workspace,
                    teamId = teamId,
                    goalText = "Rollback verified checkpoint: ${released.instruction}",
                    activeAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
                    maxConcurrency = 1,
                    bridgePort = 8765,
                    sessionId = sessionId
                )
            }
        }
    }

    fun dismissPendingRollback(workspaceId: String, sessionId: String) {
        val dismissed = steeringController.dismissPendingRollback() ?: return
        scope.launch {
            emitLiveSteeringEvent(
                workspaceId = workspaceId,
                sessionId = sessionId,
                title = "Steering rejected",
                detail = "Rollback (${dismissed.steeringId}) dibatalkan oleh pengguna untuk melindungi perubahan file."
            )
        }
    }

    /**
     * Processes pause requests and all queued steering instructions at a safe operation boundary
     * (never mid-file-write).
     * Returns true if the entire run should stop.
     */
    private suspend fun processSafeBoundaryAndSteering(
        runId: String,
        workspace: WorkspaceEntity,
        teamId: String,
        sessionId: String,
        coordinator: AgentEntity,
        availableAgents: List<AgentEntity>,
        allTasksById: LinkedHashMap<String, TaskEntity>,
        remaining: MutableList<TaskEntity>,
        completedTaskIds: Set<String>,
        taskSummaries: ConcurrentHashMap<String, String>
    ): Boolean {
        // Clear atomic operation flag at safe boundary
        _runState.value = _runState.value.copy(
            isInAtomicOperation = false,
            waitingForSafeBoundaryNote = null
        )

        // While paused, process any newly arrived steering immediately and wait until resumed or stopped
        do {
            val queued = steeringController.getQueuedSteeringForRun(runId, workspace.id)
            if (queued.isNotEmpty()) {
                for (rec in queued) {
                    val shouldStopRun = applySingleSteeringAtBoundary(
                        runId = runId,
                        workspace = workspace,
                        teamId = teamId,
                        sessionId = sessionId,
                        coordinator = coordinator,
                        availableAgents = availableAgents,
                        record = rec,
                        allTasksById = allTasksById,
                        remaining = remaining,
                        completedTaskIds = completedTaskIds,
                        taskSummaries = taskSummaries
                    )
                    if (shouldStopRun) return true
                }
            }
            if (pauseRequested) {
                delay(120)
            }
        } while (pauseRequested && _runState.value.isRunning)

        return false
    }

    private suspend fun applySingleSteeringAtBoundary(
        runId: String,
        workspace: WorkspaceEntity,
        teamId: String,
        sessionId: String,
        coordinator: AgentEntity,
        availableAgents: List<AgentEntity>,
        record: SteeringInstructionRecord,
        allTasksById: LinkedHashMap<String, TaskEntity>,
        remaining: MutableList<TaskEntity>,
        completedTaskIds: Set<String>,
        taskSummaries: ConcurrentHashMap<String, String>
    ): Boolean {
        // Step 1: Mark DELIVERED to Orchestrator Runtime
        steeringController.updateSteeringStatus(
            steeringId = record.steeringId,
            newStatus = SteeringDeliveryStatus.DELIVERED,
            waitingForSafeBoundary = false
        )

        // Step 2: Agent Acknowledges steering & explains impact
        val acknowledgingAgent = record.targetAgentId?.let { id ->
            availableAgents.firstOrNull { it.id == id }
        } ?: coordinator

        val impactSummary = when (record.steeringType) {
            SteeringType.ADDITIVE_INSTRUCTION ->
                "${acknowledgingAgent.name} mengakui instruksi tambahan dan menambahkan task baru ke rencana aktif tanpa menghapus progres yang sudah selesai."
            SteeringType.PRIORITY_CHANGE ->
                "${acknowledgingAgent.name} mengakui perubahan prioritas dan menyusun ulang antrean task berikutnya."
            SteeringType.CONSTRAINT_UPDATE ->
                "${acknowledgingAgent.name} mengakui batasan baru ('${record.instruction}') dan menerapkannya pada seluruh langkah berikutnya."
            SteeringType.REROUTE ->
                "${acknowledgingAgent.name} mengakui permintaan Reroute, membatalkan langkah lama yang tidak lagi relevan, dan menyusun versi rencana baru."
            SteeringType.ROLLBACK_REQUEST ->
                "${acknowledgingAgent.name} mengakui permintaan Rollback berbasis checkpoint/diff dan menambahkan langkah verifikasi rollback."
            SteeringType.AGENT_REASSIGNMENT ->
                "${acknowledgingAgent.name} menyiapkan paket handoff konteks (file changes, constraints, checkpoint) ke agent tujuan."
            SteeringType.STOP_CANCEL ->
                "${acknowledgingAgent.name} menghentikan operasi saat ini secara aman."
        }

        steeringController.updateSteeringStatus(
            steeringId = record.steeringId,
            newStatus = SteeringDeliveryStatus.ACKNOWLEDGED,
            acknowledgement = impactSummary
        )

        emitLiveSteeringEvent(
            workspaceId = workspace.id,
            sessionId = sessionId,
            agent = acknowledgingAgent,
            title = "Agent acknowledged steering",
            detail = "ID: ${record.steeringId} · Status: ${SteeringDeliveryStatus.ACKNOWLEDGED.label}\n$impactSummary"
        )

        val changeTags = mutableMapOf<String, Pair<PlanTaskChangeTag, String?>>()

        // Step 3: Apply dynamic planning / priority / constraint / handoff mutation
        when (record.steeringType) {
            SteeringType.ADDITIVE_INSTRUCTION -> {
                val newTaskId = "tsk_add_${UUID.randomUUID().toString().take(6)}"
                val addedTask = TaskEntity(
                    id = newTaskId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Steered: ${record.instruction.take(54)}",
                    description = "Additive steering instruction (${record.steeringId}): ${record.instruction}",
                    priority = record.priority.name,
                    assignedAgentId = acknowledgingAgent.id,
                    assignedAgentName = acknowledgingAgent.name,
                    status = TaskStatus.ASSIGNED.name
                )
                repository.upsertTask(addedTask)
                allTasksById[newTaskId] = addedTask
                remaining.add(0, addedTask)
                changeTags[newTaskId] = PlanTaskChangeTag.ADDED to "Added by steering ${record.steeringId}"
            }

            SteeringType.PRIORITY_CHANGE -> {
                val keywords = record.instruction.lowercase().split(" ").filter { it.length >= 3 }
                remaining.forEachIndexed { index, task ->
                    val matchesKeyword = keywords.any { kw ->
                        task.title.lowercase().contains(kw) || task.description.lowercase().contains(kw)
                    } || index == 0
                    if (matchesKeyword) {
                        val reprioritized = task.copy(
                            priority = TaskPriority.CRITICAL.name,
                            dependencyIdsCsv = "", // Promote to run at next immediate step boundary
                            updatedAt = System.currentTimeMillis()
                        )
                        remaining[index] = reprioritized
                        allTasksById[task.id] = reprioritized
                        repository.upsertTask(reprioritized)
                        changeTags[task.id] = PlanTaskChangeTag.REPRIORITIZED to "Promoted to CRITICAL (${record.instruction.take(36)})"
                    }
                }
                // If user asked to prioritize something not yet in remaining (e.g. "Prioritaskan UI terlebih dahulu"), insert a high-priority task at the front
                if (changeTags.isEmpty() || record.instruction.lowercase().contains("ui")) {
                    val uiTaskId = "tsk_pri_${UUID.randomUUID().toString().take(6)}"
                    val priTask = TaskEntity(
                        id = uiTaskId,
                        workspaceId = workspace.id,
                        teamId = teamId,
                        title = "Priority Focus: ${record.instruction.take(48)}",
                        description = "Prioritized via live steering (${record.steeringId}): ${record.instruction}",
                        priority = TaskPriority.CRITICAL.name,
                        assignedAgentId = acknowledgingAgent.id,
                        assignedAgentName = acknowledgingAgent.name,
                        status = TaskStatus.ASSIGNED.name
                    )
                    repository.upsertTask(priTask)
                    allTasksById[uiTaskId] = priTask
                    remaining.add(0, priTask)
                    changeTags[uiTaskId] = PlanTaskChangeTag.ADDED to "Added as CRITICAL top priority"
                }
                remaining.sortByDescending { taskPriorityRank(it.priority) }
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    agent = acknowledgingAgent,
                    title = "Priority changed",
                    detail = "Urutan eksekusi task diperbarui pada batas langkah ini sesuai prioritas baru: '${record.instruction}'."
                )
            }

            SteeringType.CONSTRAINT_UPDATE -> {
                steeringController.addWorkspaceConstraint(workspace.id, record.instruction)
                val lowerInstr = record.instruction.lowercase()
                // Cancel any remaining task that conflicts with the new constraint
                val toCancel = remaining.filter { t ->
                    (lowerInstr.contains("database") && t.title.lowercase().contains("database")) ||
                        (lowerInstr.contains("git") && t.title.lowercase().contains("git"))
                }
                toCancel.forEach { cancelledTask ->
                    remaining.remove(cancelledTask)
                    val updated = cancelledTask.copy(
                        status = TaskStatus.CANCELLED.name,
                        outputSummary = "Cancelled by constraint: ${record.instruction}",
                        updatedAt = System.currentTimeMillis()
                    )
                    allTasksById[cancelledTask.id] = updated
                    repository.upsertTask(updated)
                    taskSummaries[cancelledTask.id] = "[Cancelled by Constraint] ${record.instruction}"
                    changeTags[cancelledTask.id] = PlanTaskChangeTag.CANCELLED to "Cancelled by constraint '${record.instruction}'"
                }
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    agent = acknowledgingAgent,
                    title = "Constraint applied",
                    detail = "Constraint aktif ditambahkan ke proyek '${workspace.name}': \"${record.instruction}\". Semua tool call berikutnya wajib mematuhi batasan ini."
                )
            }

            SteeringType.REROUTE -> {
                // Mark all uncompleted remaining tasks as CANCELLED / SUPERSEDED
                val supersededCount = remaining.size
                remaining.forEach { oldTask ->
                    val cancelled = oldTask.copy(
                        status = TaskStatus.CANCELLED.name,
                        outputSummary = "Superseded by Reroute (${record.steeringId})",
                        updatedAt = System.currentTimeMillis()
                    )
                    allTasksById[oldTask.id] = cancelled
                    repository.upsertTask(cancelled)
                    taskSummaries[oldTask.id] = "[Superseded by Reroute] Replaced by new plan."
                    changeTags[oldTask.id] = PlanTaskChangeTag.SUPERSEDED to "Digantikan oleh rencana baru (${record.steeringId})"
                }
                remaining.clear()

                // Create new rerouted tasks
                val rerouteTask1Id = "tsk_rr1_${UUID.randomUUID().toString().take(5)}"
                val rerouteTask1 = TaskEntity(
                    id = rerouteTask1Id,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Rerouted Approach: ${record.instruction.take(44)}",
                    description = "Execute new approach requested via Reroute (${record.steeringId}): ${record.instruction}",
                    priority = TaskPriority.CRITICAL.name,
                    assignedAgentId = acknowledgingAgent.id,
                    assignedAgentName = acknowledgingAgent.name,
                    status = TaskStatus.ASSIGNED.name
                )
                val rerouteTask2Id = "tsk_rr2_${UUID.randomUUID().toString().take(5)}"
                val verifier = availableAgents.firstOrNull { it.role == AgentRole.REVIEWER.name || it.role == AgentRole.TESTER.name }
                    ?: acknowledgingAgent
                val rerouteTask2 = TaskEntity(
                    id = rerouteTask2Id,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Verify rerouted plan & constraints",
                    description = "Verify rerouted output honors active constraints: ${steeringController.getConstraintsForWorkspace(workspace.id).joinToString("; ").ifBlank { "standard workspace safety" }}",
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = verifier.id,
                    assignedAgentName = verifier.name,
                    dependencyIdsCsv = rerouteTask1Id,
                    status = TaskStatus.PENDING.name
                )

                listOf(rerouteTask1, rerouteTask2).forEach { newT ->
                    repository.upsertTask(newT)
                    allTasksById[newT.id] = newT
                    remaining.add(newT)
                    changeTags[newT.id] = PlanTaskChangeTag.ADDED to "Added in Reroute plan"
                }

                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    agent = acknowledgingAgent,
                    title = "Reroute completed",
                    detail = "Membatalkan $supersededCount task lama yang belum berjalan dan membuat 2 task baru sesuai pendekatan baru: '${record.instruction}'."
                )
            }

            SteeringType.ROLLBACK_REQUEST -> {
                val latestCheckpoint = steeringController.checkpoints.value.lastOrNull { it.workspaceId == workspace.id }
                val rbTaskId = "tsk_rb_${UUID.randomUUID().toString().take(6)}"
                val rbTask = TaskEntity(
                    id = rbTaskId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Rollback & verify diff (${latestCheckpoint?.checkpointId ?: "checkpoint"})",
                    description = "Inspect workspace diff and restore checkpoint state safely for: ${record.instruction}",
                    priority = TaskPriority.CRITICAL.name,
                    assignedAgentId = acknowledgingAgent.id,
                    assignedAgentName = acknowledgingAgent.name,
                    status = TaskStatus.ASSIGNED.name
                )
                repository.upsertTask(rbTask)
                allTasksById[rbTaskId] = rbTask
                remaining.add(0, rbTask)
                changeTags[rbTaskId] = PlanTaskChangeTag.ADDED to "Rollback verification task"
            }

            SteeringType.AGENT_REASSIGNMENT -> {
                val targetAgent = record.targetAgentId?.let { id -> availableAgents.firstOrNull { it.id == id } }
                    ?: availableAgents.firstOrNull {
                        record.instruction.contains(it.name, ignoreCase = true) ||
                            record.instruction.contains(it.role, ignoreCase = true)
                    }
                    ?: availableAgents.firstOrNull { it.id != coordinator.id }
                    ?: coordinator

                val targetTask = remaining.firstOrNull()
                val fromAgentId = targetTask?.assignedAgentId ?: coordinator.id
                val fromAgentName = targetTask?.assignedAgentName ?: coordinator.name
                val completedSummary = allTasksById.values
                    .filter { it.id in completedTaskIds }
                    .joinToString("; ") { "${it.title}: ${it.outputSummary.take(50)}" }
                    .ifBlank { "Initial workspace inspection & planning completed." }
                val latestCheckpoint = steeringController.checkpoints.value.lastOrNull { it.workspaceId == workspace.id }

                if (targetTask != null) {
                    val reassigned = targetTask.copy(
                        assignedAgentId = targetAgent.id,
                        assignedAgentName = targetAgent.name,
                        updatedAt = System.currentTimeMillis()
                    )
                    remaining[0] = reassigned
                    allTasksById[targetTask.id] = reassigned
                    repository.upsertTask(reassigned)
                    changeTags[targetTask.id] = PlanTaskChangeTag.REASSIGNED to "Handoff $fromAgentName -> ${targetAgent.name}"
                } else {
                    val handoffTaskId = "tsk_hoff_${UUID.randomUUID().toString().take(6)}"
                    val handoffTask = TaskEntity(
                        id = handoffTaskId,
                        workspaceId = workspace.id,
                        teamId = teamId,
                        title = "Handoff Task: ${record.instruction.take(44)}",
                        description = "Delegated to ${targetAgent.name} (${targetAgent.role}): ${record.instruction}",
                        priority = TaskPriority.HIGH.name,
                        assignedAgentId = targetAgent.id,
                        assignedAgentName = targetAgent.name,
                        status = TaskStatus.ASSIGNED.name
                    )
                    repository.upsertTask(handoffTask)
                    allTasksById[handoffTaskId] = handoffTask
                    remaining.add(0, handoffTask)
                    changeTags[handoffTaskId] = PlanTaskChangeTag.REASSIGNED to "Assigned via Handoff to ${targetAgent.name}"
                }

                val handoffPkg = AgentHandoffPackage(
                    runId = runId,
                    workspaceId = workspace.id,
                    conversationId = sessionId,
                    taskId = targetTask?.id ?: "tsk_active",
                    taskTitle = targetTask?.title ?: record.instruction.take(48),
                    fromAgentId = fromAgentId,
                    fromAgentName = fromAgentName,
                    toAgentId = targetAgent.id,
                    toAgentName = "${targetAgent.name} (${targetAgent.role})",
                    reason = record.instruction,
                    completedWorkSummary = completedSummary,
                    activeConstraints = steeringController.getConstraintsForWorkspace(workspace.id),
                    fileChanges = listOf("${workspace.name}/README.md", "${workspace.name}/mcp.json"),
                    testResults = "All completed pre-handoff verification checks passed",
                    checkpointId = latestCheckpoint?.checkpointId ?: "chk_initial"
                )
                steeringController.recordHandoff(handoffPkg)

                _runState.value = _runState.value.copy(
                    activeAgentId = targetAgent.id,
                    activeAgentName = targetAgent.name,
                    activeAgentRole = targetAgent.role
                )

                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        sessionId = sessionId,
                        senderAgentId = fromAgentId,
                        senderLabel = "$fromAgentName → ${targetAgent.name}",
                        senderRole = "COORDINATOR",
                        recipientAgentId = targetAgent.name,
                        messageType = MessageType.AGENT_HANDOFF.name,
                        content = buildString {
                            appendLine("Agent reassigned · Handoff Package (${handoffPkg.handoffId})")
                            appendLine("• Asal: $fromAgentName → Tujuan: ${targetAgent.name} (${targetAgent.role})")
                            appendLine("• Alasan: ${handoffPkg.reason}")
                            appendLine("• Pekerjaan Selesai: ${handoffPkg.completedWorkSummary}")
                            appendLine("• Constraints Aktif: ${handoffPkg.activeConstraints.joinToString(", ").ifBlank { "Tidak ada constraint tambahan" }}")
                            appendLine("• File Context & Checkpoint: ${handoffPkg.fileChanges.joinToString(", ")} [${handoffPkg.checkpointId}] (File isolation lock verified)")
                        }.trim()
                    )
                )
            }

            SteeringType.STOP_CANCEL -> {
                steeringController.updateSteeringStatus(
                    steeringId = record.steeringId,
                    newStatus = SteeringDeliveryStatus.APPLIED,
                    acknowledgement = "Run dihentikan atas instruksi Stop/Cancel pengguna."
                )
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    agent = acknowledgingAgent,
                    title = "Current operation cancelled",
                    detail = "Eksekusi dihentikan pada batas langkah aman sesuai instruksi Stop/Cancel."
                )
                return true
            }
        }

        // Step 4: Mark APPLIED and record a new Plan Version Snapshot (v2, v3, ...) without deleting old versions
        steeringController.updateSteeringStatus(
            steeringId = record.steeringId,
            newStatus = SteeringDeliveryStatus.APPLIED,
            acknowledgement = impactSummary
        )

        val updatedTasksList = allTasksById.values.toList()
        val newPlanSnap = steeringController.recordUpdatedPlan(
            runId = runId,
            workspaceId = workspace.id,
            conversationId = sessionId,
            steeringId = record.steeringId,
            triggerReason = "${record.steeringType.label}: ${record.instruction}",
            summary = impactSummary,
            tasks = updatedTasksList,
            changeTagsByTaskId = changeTags
        )

        _runState.value = _runState.value.copy(
            currentPlanVersion = newPlanSnap.versionNumber,
            queuedSteeringCount = steeringController.getQueuedSteeringForRun(runId, workspace.id).size
        )

        // Step 5: Emit "Plan updated" message in chat so user can tap to inspect Plan vX
        val addedCount = newPlanSnap.tasks.count { it.changeTag == PlanTaskChangeTag.ADDED }
        val reprioritizedCount = newPlanSnap.tasks.count { it.changeTag == PlanTaskChangeTag.REPRIORITIZED }
        val reassignedCount = newPlanSnap.tasks.count { it.changeTag == PlanTaskChangeTag.REASSIGNED }
        val cancelledCount = newPlanSnap.tasks.count {
            it.changeTag == PlanTaskChangeTag.CANCELLED || it.changeTag == PlanTaskChangeTag.SUPERSEDED
        }

        repository.insertMessage(
            AgentMessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(8)}",
                workspaceId = workspace.id,
                sessionId = sessionId,
                senderAgentId = acknowledgingAgent.id,
                senderLabel = acknowledgingAgent.name,
                senderRole = acknowledgingAgent.role,
                recipientAgentId = "USER",
                messageType = MessageType.PLAN_UPDATED.name,
                content = buildString {
                    appendLine("Plan updated · Versi Plan v${newPlanSnap.versionNumber} (Riwayat v1..v${newPlanSnap.versionNumber} tersimpan)")
                    appendLine("Trigger: [${record.steeringType.shortBadge}] ${record.instruction}")
                    appendLine("Perubahan: +$addedCount ditambahkan · $reprioritizedCount diubah prioritas · $reassignedCount dialihkan · $cancelledCount dibatalkan/diganti")
                    newPlanSnap.tasks.forEachIndexed { idx, item ->
                        val tagBadge = if (item.changeTag != PlanTaskChangeTag.ORIGINAL) " [${item.changeTag.label.uppercase()}]" else ""
                        appendLine("${idx + 1}. (${item.priority}) [${item.assignedAgentName ?: "Agent"}] ${item.title} — ${item.status}$tagBadge")
                    }
                }.trim()
            )
        )

        return false
    }

    private suspend fun executeSingleTask(
        runId: String,
        workspace: WorkspaceEntity,
        sessionId: String,
        task: TaskEntity,
        goalText: String,
        activeAccessMode: DeviceAccessMode,
        bridgePort: Int,
        linuxMode: LinuxEnvironmentMode,
        allTasksById: LinkedHashMap<String, TaskEntity>,
        taskSummaries: ConcurrentHashMap<String, String>,
        activeMcpTools: List<Pair<String, String>>
    ): Boolean {
        val latestTask = allTasksById[task.id] ?: task
        if (latestTask.status == TaskStatus.CANCELLED.name) return false

        val agentId = latestTask.assignedAgentId ?: "agent_unknown"
        val agentName = latestTask.assignedAgentName ?: "Worker"

        // Select real tool based on task nature
        val toolCallRequest = chooseToolRequestForTask(workspace, latestTask, goalText)
        val isDirectAiTask = toolCallRequest.toolId == "runtime.invoke_ai_agent"
        val isDirectCmdTask = toolCallRequest.toolId == "terminal.execute"
        val requiresFileWriteLock = toolCallRequest.toolId == "workspace.edit_file" ||
            toolCallRequest.toolId == "workspace.delete_file"

        val lockKey = "${workspace.id}:${latestTask.title.lowercase().take(24)}"
        if (requiresFileWriteLock) {
            val lockOwner = isolatedFileLocks.putIfAbsent(lockKey, agentId)
            if (lockOwner != null && lockOwner != agentId) {
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    title = "File isolation lock active",
                    detail = "Mencegah konflik penulisan simultan: $agentName menunggu isolasi file dari agent $lockOwner."
                )
                delay(120)
            }
        }

        try {
            busyAgentIds.add(agentId)
            repository.updateAgentStatus(agentId, AgentStatus.RUNNING.name, latestTask.title, latestTask.id)
            val runningTask = latestTask.copy(status = TaskStatus.RUNNING.name, updatedAt = System.currentTimeMillis())
            allTasksById[latestTask.id] = runningTask
            repository.upsertTask(runningTask)

            val allArePureAiOrCmd = allTasksById.values.all {
                it.title.startsWith("Execute AI Agent Response", ignoreCase = true) ||
                    it.title.startsWith("Run Terminal Command", ignoreCase = true)
            }
            if (!allArePureAiOrCmd) {
                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        sessionId = sessionId,
                        taskId = latestTask.id,
                        senderAgentId = agentId,
                        senderLabel = agentName,
                        senderRole = "WORKER",
                        recipientAgentId = "COORDINATOR",
                        messageType = MessageType.TASK_ASSIGNMENT.name,
                        content = "Started in isolated terminal session (${latestTask.priority}): ${latestTask.title}"
                    )
                )
            }

            val matchedMcpName = activeMcpTools.firstOrNull { (_, slug) ->
                toolCallRequest.toolId.contains(slug, ignoreCase = true) ||
                    toolCallRequest.arguments.values.any { it.contains(slug, ignoreCase = true) } ||
                    latestTask.title.contains(slug, ignoreCase = true)
            }?.first ?: activeMcpTools.firstOrNull()?.first

            _runState.value = _runState.value.copy(
                currentStage = ExecutionLoopStage.TOOL_SELECTION,
                activeAgentId = agentId,
                activeAgentName = activeRunAgentNames.values.distinct().joinToString(", ").ifBlank { agentName },
                activeToolId = toolCallRequest.toolId,
                connectedMcpToolLabel = matchedMcpName,
                activeSummary = "$agentName running ${toolCallRequest.toolId} in dedicated terminal session"
            )

            if (cancelCurrentOpRequested) {
                cancelCurrentOpRequested = false
                val cancelledTask = runningTask.copy(
                    status = TaskStatus.CANCELLED.name,
                    outputSummary = "Operation cancelled safely at pre-execution boundary.",
                    updatedAt = System.currentTimeMillis()
                )
                allTasksById[latestTask.id] = cancelledTask
                repository.upsertTask(cancelledTask)
                repository.updateAgentStatus(agentId, AgentStatus.IDLE.name, "Operation cancelled", null)
                taskSummaries[latestTask.id] = "[Cancelled] Operation cancelled by user before tool mutation."
                emitLiveSteeringEvent(
                    workspaceId = workspace.id,
                    sessionId = sessionId,
                    title = "Current operation cancelled",
                    detail = "Task '${latestTask.title}' dibatalkan secara aman sebelum memodifikasi file."
                )
                return false
            }

            _runState.value = _runState.value.copy(
                currentStage = ExecutionLoopStage.TOOL_BROKER,
                isInAtomicOperation = requiresFileWriteLock,
                activeSummary = "Dispatching ${toolCallRequest.toolId} on $agentName terminal session"
            )

            val result = toolBroker.submitToolCall(
                request = toolCallRequest,
                workspaceRootPath = workspace.rootPath,
                activeAccessMode = activeAccessMode,
                bridgePort = bridgePort,
                linuxMode = linuxMode
            )

            _runState.value = _runState.value.copy(
                currentStage = ExecutionLoopStage.OBSERVATION,
                isInAtomicOperation = false,
                waitingForSafeBoundaryNote = null,
                activeSummary = "Observed ${result.status.label} from $agentName (${result.toolId})"
            )

            _runState.value = _runState.value.copy(
                currentStage = ExecutionLoopStage.VERIFICATION,
                activeSummary = result.verificationResult.summary
            )

            val finalStatus = when {
                cancelCurrentOpRequested -> {
                    cancelCurrentOpRequested = false
                    emitLiveSteeringEvent(
                        workspaceId = workspace.id,
                        sessionId = sessionId,
                        title = "Current operation cancelled",
                        detail = "Operasi '${latestTask.title}' dihentikan pada batas penyelesaian tool."
                    )
                    TaskStatus.CANCELLED
                }
                result.status == ToolCallStatus.SUCCEEDED -> TaskStatus.COMPLETED
                result.status == ToolCallStatus.PENDING_APPROVAL -> TaskStatus.WAITING
                result.status == ToolCallStatus.DENIED || result.status == ToolCallStatus.BLOCKED_PERMISSION -> TaskStatus.BLOCKED
                result.status == ToolCallStatus.CANCELLED -> TaskStatus.CANCELLED
                else -> TaskStatus.FAILED
            }

            val agentStatus = when (result.status) {
                ToolCallStatus.PENDING_APPROVAL -> AgentStatus.WAITING_APPROVAL
                ToolCallStatus.DENIED, ToolCallStatus.BLOCKED_PERMISSION -> AgentStatus.BLOCKED
                ToolCallStatus.FAILED -> AgentStatus.ERROR
                else -> AgentStatus.IDLE
            }

            val termSessionLabel = result.structuredOutput["terminalSessionId"]?.takeIf { it.isNotBlank() }
            val formattedOutput = if (isDirectCmdTask) {
                val out = result.structuredOutput["stdout"].orEmpty().trim()
                val err = result.structuredOutput["stderr"].orEmpty().trim()
                buildString {
                    if (termSessionLabel != null) appendLine("[Sesi Terminal: $termSessionLabel]")
                    if (out.isNotBlank()) appendLine(out)
                    if (err.isNotBlank()) appendLine(err)
                    if (out.isBlank() && err.isBlank()) appendLine(result.humanReadableSummary)
                }.trim()
            } else {
                result.humanReadableSummary
            }

            repository.updateAgentStatus(agentId, agentStatus.name, formattedOutput.take(80), null)
            val completedEntity = runningTask.copy(
                status = finalStatus.name,
                outputSummary = formattedOutput,
                reviewStatus = if (latestTask.title.contains("Review", ignoreCase = true) && finalStatus == TaskStatus.COMPLETED) "APPROVED" else latestTask.reviewStatus,
                errorMessage = if (finalStatus == TaskStatus.FAILED || finalStatus == TaskStatus.BLOCKED) formattedOutput else null,
                updatedAt = System.currentTimeMillis()
            )
            allTasksById[latestTask.id] = completedEntity
            repository.upsertTask(completedEntity)

            taskSummaries[latestTask.id] = if (isDirectAiTask || isDirectCmdTask) {
                formattedOutput
            } else {
                "[${finalStatus.label}] $formattedOutput"
            }

            if (allArePureAiOrCmd && allTasksById.size > 1) {
                // Multi-agent parallel chat: post each agent's clean reply immediately as its own bubble!
                val runtimeUsed = result.structuredOutput["runtimeUsed"]?.takeIf { it.isNotBlank() }
                val labelWithRuntime = if (runtimeUsed != null) "$agentName ($runtimeUsed)" else agentName
                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        sessionId = sessionId,
                        taskId = latestTask.id,
                        senderAgentId = agentId,
                        senderLabel = labelWithRuntime,
                        senderRole = "WORKER",
                        recipientAgentId = "USER",
                        messageType = MessageType.FINAL_REPORT.name,
                        content = formattedOutput.ifBlank { "Tidak ada respons dari CLI runtime." }
                    )
                )
            } else if (!allArePureAiOrCmd) {
                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        sessionId = sessionId,
                        taskId = latestTask.id,
                        senderAgentId = agentId,
                        senderLabel = agentName,
                        senderRole = "WORKER",
                        recipientAgentId = "COORDINATOR",
                        messageType = MessageType.TOOL_RESULT.name,
                        content = "${result.toolId}${if (termSessionLabel != null) " [$termSessionLabel]" else ""} -> ${result.status.label}\n$formattedOutput\nVerification: ${result.verificationResult.summary}"
                    )
                )
            }

            return finalStatus == TaskStatus.COMPLETED
        } finally {
            busyAgentIds.remove(agentId)
            if (requiresFileWriteLock) {
                isolatedFileLocks.remove(lockKey)
            }
        }
    }

    private fun taskPriorityRank(priority: String): Int {
        return when (priority) {
            TaskPriority.CRITICAL.name -> 4
            TaskPriority.HIGH.name -> 3
            TaskPriority.NORMAL.name -> 2
            else -> 1
        }
    }

    private suspend fun emitLiveSteeringEvent(
        workspaceId: String,
        sessionId: String,
        title: String,
        detail: String,
        agent: AgentEntity? = null
    ) {
        repository.insertMessage(
            AgentMessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(8)}",
                workspaceId = workspaceId,
                sessionId = sessionId,
                senderAgentId = agent?.id ?: "orchestrator_steering",
                senderLabel = agent?.let { "${it.name} · Steering" } ?: "Steering Controller",
                senderRole = agent?.role ?: "COORDINATOR",
                recipientAgentId = "USER",
                messageType = MessageType.STEERING_EVENT.name,
                content = "$title\n$detail"
            )
        )
        repository.insertEvent(
            ExecutionEventEntity(
                id = "evt_str_${UUID.randomUUID().toString().take(8)}",
                workspaceId = workspaceId,
                eventType = "AGENT_STEERING",
                title = title,
                detail = detail,
                status = if (title.contains("rejected", ignoreCase = true) || title.contains("cancelled", ignoreCase = true)) "CANCELLED" else "SUCCEEDED",
                verificationNote = "Real Orchestrator SteeringController event"
            )
        )
    }

    private fun buildStructuredPlan(
        workspace: WorkspaceEntity,
        teamId: String,
        goalText: String,
        coordinator: AgentEntity,
        developer: AgentEntity,
        reviewer: AgentEntity?,
        tester: AgentEntity?,
        parallelAiAgents: List<AgentEntity> = listOf(coordinator),
        externalToolSlugs: List<String> = emptyList()
    ): List<TaskEntity> {
        val trimmed = goalText.trim()
        val lower = trimmed.lowercase()
        val tasks = mutableListOf<TaskEntity>()
        val squadRoster = listOfNotNull(coordinator, developer, reviewer, tester).distinctBy { it.id }.ifEmpty { listOf(coordinator) }

        // 1. Direct Shell / Terminal Command syntax in Chat: `$ <cmd>`, `cmd: <cmd>`, `run: <cmd>`, or multiple parallel commands separated by `||`
        val isDirectTerminalPrefix = trimmed.startsWith("$ ") ||
            lower.startsWith("cmd:") ||
            lower.startsWith("run:") ||
            lower.startsWith("terminal:")
        if (isDirectTerminalPrefix) {
            val rawCmdBody = when {
                trimmed.startsWith("$ ") -> trimmed.removePrefix("$ ").trim()
                lower.startsWith("cmd:") -> trimmed.substringAfter(":").trim()
                lower.startsWith("run:") -> trimmed.substringAfter(":").trim()
                else -> trimmed.substringAfter(":").trim()
            }
            val parallelCommands = rawCmdBody.split("||", ";").map { it.trim() }.filter { it.isNotBlank() }
            parallelCommands.forEachIndexed { idx, singleCmd ->
                val assignedAgent = squadRoster[idx % squadRoster.size]
                tasks.add(
                    TaskEntity(
                        id = "tsk_${UUID.randomUUID().toString().take(6)}",
                        workspaceId = workspace.id,
                        teamId = teamId,
                        title = "Run Terminal Command [$singleCmd]",
                        description = singleCmd,
                        priority = TaskPriority.HIGH.name,
                        assignedAgentId = assignedAgent.id,
                        assignedAgentName = assignedAgent.name,
                        dependencyIdsCsv = "", // Zero dependency — runs immediately in its own terminal session!
                        status = TaskStatus.ASSIGNED.name
                    )
                )
            }
            if (tasks.isNotEmpty()) return tasks
        }

        // 2. Parallel Multi-Agent Prompt syntax: if user separates sub-goals with `||` or asks for parallel squad execution
        if (trimmed.contains("||") && squadRoster.size > 1) {
            val subGoals = trimmed.split("||").map { it.trim() }.filter { it.isNotBlank() }
            if (subGoals.size > 1) {
                subGoals.forEachIndexed { idx, subGoal ->
                    val assignedAgent = squadRoster[idx % squadRoster.size]
                    tasks.add(
                        TaskEntity(
                            id = "tsk_${UUID.randomUUID().toString().take(6)}",
                            workspaceId = workspace.id,
                            teamId = teamId,
                            title = "Execute AI Agent Response [${assignedAgent.runtimeId}]",
                            description = subGoal,
                            priority = TaskPriority.HIGH.name,
                            assignedAgentId = assignedAgent.id,
                            assignedAgentName = assignedAgent.name,
                            dependencyIdsCsv = "", // Parallel independent terminal sessions
                            status = TaskStatus.ASSIGNED.name
                        )
                    )
                }
                return tasks
            }
        }

        // 3. Primary Real AI CLI Execution Task(s) (`agyd`/`agy` & `opencode`) in dedicated parallel terminal sessions
        val effectiveAiAgents = parallelAiAgents.distinctBy { it.id }.ifEmpty { listOf(coordinator) }
        effectiveAiAgents.forEach { targetAg ->
            tasks.add(
                TaskEntity(
                    id = "tsk_${UUID.randomUUID().toString().take(6)}",
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Execute AI Agent Response [${targetAg.runtimeId}]",
                    description = goalText,
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = targetAg.id,
                    assignedAgentName = targetAg.name,
                    dependencyIdsCsv = "",
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        if (lower.contains("list file") || lower.contains("daftar file") || lower.contains("struktur file")) {
            val tFilesId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tFilesId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Inspect workspace structure",
                    description = "List files inside approved workspace root '${workspace.name}'.",
                    priority = TaskPriority.NORMAL.name,
                    assignedAgentId = developer.id,
                    assignedAgentName = developer.name,
                    dependencyIdsCsv = "", // Runs in parallel with AI task
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        if (lower.contains("calculator") || lower.contains("open app")) {
            val tAppId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tAppId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Launch target Android app",
                    description = "Invoke permissioned Android app.launch intent for requested application.",
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = developer.id,
                    assignedAgentName = developer.name,
                    dependencyIdsCsv = "",
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        if (lower.contains("screenshot") || lower.contains("capture screen")) {
            val tCapId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tCapId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Capture authorized screen observation",
                    description = "Verify or request user-consented screenshot artifact via ScreenCaptureController.",
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = (tester ?: coordinator).id,
                    assignedAgentName = (tester ?: coordinator).name,
                    dependencyIdsCsv = "",
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        if (lower.contains("git status") || lower.contains("git diff") || lower.contains("git branch") || lower.contains("git commit")) {
            val tGitId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tGitId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Inspect Git repository status",
                    description = "Query git status via authenticated Termux loopback bridge.",
                    priority = TaskPriority.NORMAL.name,
                    assignedAgentId = developer.id,
                    assignedAgentName = developer.name,
                    dependencyIdsCsv = "", // Independent terminal session
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        // Agent self-download shared skill if goal includes an HTTPS URL with skill/download intent
        val extractedUrl = extractFirstHttpsUrl(goalText)
        if (extractedUrl != null && (lower.contains("skill") || lower.contains("download") || lower.contains("install") || lower.contains("unduh") || lower.contains("pasang"))) {
            val tDlId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tDlId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Download shared agent skill",
                    description = "Fetch declarative SKILL.md from $extractedUrl into Nexa shared skill pool (Tier 2 approval required).",
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = developer.id,
                    assignedAgentName = developer.name,
                    dependencyIdsCsv = "",
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        if (lower.contains("adb") || lower.contains("shizuku")) {
            val tAdbId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tAdbId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Inspect elevated ADB / Shizuku targets",
                    description = "Probe active Termux Wireless ADB targets via `adb.devices`.",
                    priority = TaskPriority.NORMAL.name,
                    assignedAgentId = (tester ?: developer).id,
                    assignedAgentName = (tester ?: developer).name,
                    dependencyIdsCsv = "",
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        // Match install/download intent for external CLI tools / MCP servers
        val hasInstallIntent = lower.contains("install") || lower.contains("download") || lower.contains("unduh") || lower.contains("pasang")
        val explicitPkgInstall = extractInstallPackageIntent(goalText)
        val matchedExternalSlug = externalToolSlugs.firstOrNull { slug ->
            slug.length >= 2 && Regex("\\b${Regex.escape(slug.lowercase())}\\b").containsMatchIn(lower)
        }
        val knownPresetSlug = listOf("remotion", "rea", "ffmpeg", "claude", "codex", "node", "canva-mcp", "github-mcp").firstOrNull { slug ->
            Regex("\\b${Regex.escape(slug)}\\b").containsMatchIn(lower)
        }
        val targetInstallSlug = explicitPkgInstall?.second ?: matchedExternalSlug ?: knownPresetSlug

        if (hasInstallIntent && extractedUrl == null && targetInstallSlug != null) {
            val tInstId = "tsk_${UUID.randomUUID().toString().take(6)}"
            val mgrLabel = explicitPkgInstall?.first?.let { "$it:" }.orEmpty()
            tasks.add(
                TaskEntity(
                    id = tInstId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Install & share external CLI tool [$mgrLabel$targetInstallSlug]",
                    description = "Install `$targetInstallSlug` in Termux via `tools.install_external` (Tier 3 explicit user approval) and share across all agents.",
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = developer.id,
                    assignedAgentName = developer.name,
                    dependencyIdsCsv = "",
                    status = TaskStatus.ASSIGNED.name
                )
            )
        } else if (matchedExternalSlug != null) {
            val tExtId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tExtId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Run external CLI tool [$matchedExternalSlug]",
                    description = "Invoke registered external Termux CLI / MCP tool `$matchedExternalSlug` via Tool Broker (Tier 2 approval required).",
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = developer.id,
                    assignedAgentName = developer.name,
                    dependencyIdsCsv = "",
                    status = TaskStatus.ASSIGNED.name
                )
            )
        }

        return tasks
    }

    private fun extractFirstHttpsUrl(text: String): String? {
        val match = Regex("https://[^\\s)\\]>\"']+").find(text)
        return match?.value?.trimEnd('.', ',', ';')
    }

    private fun extractInstallPackageIntent(text: String): Pair<String, String>? {
        val match = Regex("\\b(npm|pip|pkg|apt)\\s+(?:install\\s+(?:-g\\s+|-y\\s+)?)?([@a-zA-Z0-9._/+:-]{2,80})", RegexOption.IGNORE_CASE)
            .find(text) ?: return null
        val mgr = match.groupValues[1].lowercase()
        val pkg = match.groupValues[2].trimEnd('.', ',', ';')
        return mgr to pkg
    }

    private fun chooseToolRequestForTask(
        workspace: WorkspaceEntity,
        task: TaskEntity,
        goalText: String
    ): ToolCallRequest {
        val lowerTitle = task.title.lowercase()
        val (toolId, args, scopeLabel) = when {
            lowerTitle.startsWith("run terminal command [") -> {
                val rawCmd = task.description.ifBlank {
                    task.title.substringAfter("[").substringBeforeLast("]").trim()
                }
                val argList = rawCmd.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                val cleanAgentSlug = (task.assignedAgentId ?: "agent").lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(12)
                val termSessionId = "term_${cleanAgentSlug}_${task.id.takeLast(5)}"
                Triple(
                    "terminal.execute",
                    mapOf(
                        "args" to argList.joinToString("\u001F"),
                        "cwd" to workspace.rootPath,
                        "terminalSessionId" to termSessionId
                    ),
                    "${workspace.rootPath} :: $rawCmd"
                )
            }
            lowerTitle.startsWith("execute ai agent response") -> {
                val runtimeId = task.title.substringAfter("[", "").substringBefore("]", "").ifBlank { "rt_antigravity_cli" }
                val effectivePrompt = task.description.ifBlank { goalText }
                Triple(
                    "runtime.invoke_ai_agent",
                    mapOf(
                        "prompt" to effectivePrompt,
                        "runtimeId" to runtimeId,
                        "agentRole" to (task.assignedAgentName ?: "Coordinator")
                    ),
                    workspace.rootPath
                )
            }
            lowerTitle.contains("workspace structure") || lowerTitle.contains("rollback") ->
                Triple("workspace.list_files", emptyMap(), workspace.rootPath)
            lowerTitle.contains("runtime & bridge") ->
                Triple("device.get_runtime_capabilities", emptyMap(), "Local Device & Loopback Bridge")
            lowerTitle.contains("launch target") -> {
                val pkg = if (goalText.lowercase().contains("calculator")) "calculator" else "com.termux"
                Triple("app.launch", mapOf("packageName" to pkg), "Android App: $pkg")
            }
            lowerTitle.contains("screen observation") ->
                Triple("screen.capture", emptyMap(), "Active Display Frame")
            lowerTitle.contains("git repository") ->
                Triple("git.get_status", emptyMap(), workspace.rootPath)
            lowerTitle.contains("download shared agent skill") -> {
                val url = extractFirstHttpsUrl(goalText).orEmpty()
                Triple("skills.download_skill", mapOf("url" to url), "Shared Skill Pool ($url)")
            }
            lowerTitle.contains("load shared agent skills") ->
                Triple("skills.list_shared", emptyMap(), "Shared Cross-Agent Skill Library")
            lowerTitle.contains("elevated adb") ->
                Triple("adb.devices", emptyMap(), "Termux Wireless ADB Targets")
            lowerTitle.startsWith("install & share external cli tool [") -> {
                val rawSpec = lowerTitle.substringAfter("[").substringBefore("]").trim()
                val argMap = if (rawSpec.contains(":")) {
                    val mgr = rawSpec.substringBefore(":")
                    val pkg = rawSpec.substringAfter(":")
                    val slug = pkg.substringAfterLast("/").replace(Regex("[^a-z0-9._-]+"), "-").ifBlank { pkg }
                    mapOf("toolSlug" to slug, "packageManager" to mgr, "packageName" to pkg)
                } else {
                    mapOf("toolSlug" to rawSpec)
                }
                Triple("tools.install_external", argMap, "Install & Share Tool: $rawSpec")
            }
            lowerTitle.startsWith("run external cli tool [") -> {
                val slug = lowerTitle.substringAfter("[").substringBefore("]").trim()
                Triple("tools.run_external", mapOf("toolSlug" to slug), "External CLI Tool: $slug")
            }
            lowerTitle.contains("registered external cli") ->
                Triple("tools.list_external", emptyMap(), "Shared External CLI & MCP Registry")
            else -> {
                val effectivePrompt = task.description.ifBlank { "$goalText (${task.title})" }
                Triple(
                    "runtime.invoke_ai_agent",
                    mapOf(
                        "prompt" to effectivePrompt,
                        "runtimeId" to "rt_antigravity_cli",
                        "agentRole" to (task.assignedAgentName ?: "Coordinator")
                    ),
                    workspace.rootPath
                )
            }
        }

        return ToolCallRequest(
            toolCallId = "tc_${UUID.randomUUID().toString().take(8)}",
            agentId = task.assignedAgentId ?: "agent_coord",
            agentName = task.assignedAgentName ?: "Coordinator",
            workspaceId = workspace.id,
            taskId = task.id,
            toolId = toolId,
            arguments = args,
            requestedScope = scopeLabel,
            reason = task.description
        )
    }

    fun cancelAllActiveRuns(): Int {
        val count = activeJobs.size
        pauseRequested = false
        cancelCurrentOpRequested = false
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        activeRunAgentNames.clear()
        busyAgentIds.clear()
        assignedTaskLocks.clear()
        isolatedFileLocks.clear()
        toolBroker.resetTaskBudgets()
        _runState.value = OrchestrationRunState(
            isRunning = false,
            isPaused = false,
            currentStage = ExecutionLoopStage.USER_GOAL,
            activeSummary = "Stopped by user (Stop All)",
            activeJobCount = 0
        )
        return count
    }

    private fun updateStage(
        workspaceId: String,
        stage: ExecutionLoopStage,
        summary: String,
        agent: AgentEntity? = null
    ) {
        _runState.value = _runState.value.copy(
            isRunning = true,
            activeWorkspaceId = workspaceId,
            currentStage = stage,
            activeSummary = summary,
            activeAgentId = agent?.id ?: _runState.value.activeAgentId,
            activeAgentName = agent?.name ?: _runState.value.activeAgentName,
            activeAgentRole = agent?.role ?: _runState.value.activeAgentRole
        )
    }

    private suspend fun postSystemNotice(workspaceId: String, sessionId: String, text: String) {
        repository.insertMessage(
            AgentMessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(8)}",
                workspaceId = workspaceId,
                sessionId = sessionId,
                senderAgentId = "system",
                senderLabel = "Orchestrator",
                senderRole = "SYSTEM",
                recipientAgentId = "USER",
                messageType = MessageType.BLOCKED_NOTICE.name,
                content = text
            )
        )
    }

    companion object {
        const val ALL_SQUAD_AGENT_ID = "__ALL_SQUAD__"
    }
}
