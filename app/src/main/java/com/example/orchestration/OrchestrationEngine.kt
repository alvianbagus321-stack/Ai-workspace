package com.example.orchestration

import com.example.core.database.AgentEntity
import com.example.core.database.AgentMessageEntity
import com.example.core.database.ExecutionEventEntity
import com.example.core.database.NexaRepository
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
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
    val activeWorkspaceId: String? = null,
    val currentStage: ExecutionLoopStage = ExecutionLoopStage.USER_GOAL,
    val activeSummary: String = "Idle — ready for Coordinator task delegation",
    val activeJobCount: Int = 0
)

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
 * - Dependency-aware DAG scheduling & concurrency limiting
 * - Duplicate-assignment & bounded-retry protection
 * - Persistent inter-agent Message Bus (Coordinator -> Developer -> Reviewer -> Tester)
 * - Real tool execution via DeviceToolBroker (never pretends a tool succeeded without verified result)
 */
class OrchestrationEngine(
    private val repository: NexaRepository,
    private val toolBroker: DeviceToolBroker,
    private val scope: CoroutineScope
) {
    private val _runState = MutableStateFlow(OrchestrationRunState())
    val runState: StateFlow<OrchestrationRunState> = _runState.asStateFlow()

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val assignedTaskLocks = ConcurrentHashMap.newKeySet<String>()

    /**
     * Submits a user goal to the team Coordinator, decomposes it into real dependency-tracked tasks,
     * runs real inspection/device tools through DeviceToolBroker, relays findings across the Message Bus,
     * and produces an honest verified consolidation report.
     */
    fun dispatchUserGoal(
        workspace: WorkspaceEntity,
        teamId: String,
        goalText: String,
        activeAccessMode: DeviceAccessMode,
        maxConcurrency: Int,
        bridgePort: Int,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE
    ): Job {
        val runId = "run_${UUID.randomUUID().toString().take(8)}"
        val job = scope.launch {
            try {
                _runState.value = OrchestrationRunState(
                    isRunning = true,
                    activeWorkspaceId = workspace.id,
                    currentStage = ExecutionLoopStage.USER_GOAL,
                    activeSummary = "Goal received by Coordinator",
                    activeJobCount = activeJobs.size + 1
                )

                // 1. Persist User Goal on Message Bus
                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        senderAgentId = "user",
                        senderLabel = "You",
                        senderRole = "USER",
                        recipientAgentId = "COORDINATOR",
                        messageType = MessageType.USER_GOAL.name,
                        content = goalText.trim()
                    )
                )

                val team = repository.getTeamById(teamId)
                val agents = repository.getAgentsByTeam(teamId)
                val coordinator = agents.firstOrNull { it.role == AgentRole.COORDINATOR.name }
                    ?: agents.firstOrNull()
                val developer = agents.firstOrNull { it.role == AgentRole.DEVELOPER.name } ?: coordinator
                val reviewer = agents.firstOrNull { it.role == AgentRole.REVIEWER.name }
                val tester = agents.firstOrNull { it.role == AgentRole.TESTER.name }

                if (coordinator == null) {
                    postSystemNotice(workspace.id, "No agents configured in selected team. Add a Coordinator in AI Teams.")
                    return@launch
                }

                // 2. Planner Stage — load active shared skills & prompt instructions for all agents
                updateStage(workspace.id, ExecutionLoopStage.PLANNER, "${coordinator.name} loading shared skills, prompts & planning...")
                repository.updateAgentStatus(coordinator.id, AgentStatus.PLANNING.name, "Loading shared skills & prompt rules")

                val activeSharedSkills = repository.getEnabledSharedSkills()
                val activeExternalTools = repository.getEnabledSharedExternalTools()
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
                    externalToolSlugs = activeExternalTools.map { it.slug }
                )
                plannedTasks.forEach { repository.upsertTask(it) }

                val mode = team?.orchestrationMode?.let { runCatching { OrchestrationMode.valueOf(it) }.getOrNull() }
                    ?: OrchestrationMode.HYBRID

                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        senderAgentId = coordinator.id,
                        senderLabel = coordinator.name,
                        senderRole = AgentRole.COORDINATOR.name,
                        recipientAgentId = "TEAM",
                        messageType = MessageType.COORDINATOR_PLAN.name,
                        content = buildString {
                            appendLine("Orchestration Mode: ${mode.label} (Concurrency limit: $maxConcurrency) · Linux Env: ${linuxMode.label}")
                            if (activePrompts.isNotEmpty()) {
                                appendLine("Active Prompt Instructions (${activePrompts.size}): ${activePrompts.joinToString(" · ") { it.title }}")
                            }
                            if (activeSharedSkills.isNotEmpty()) {
                                appendLine("Shared Agent Skills Loaded (${activeSharedSkills.size}): ${activeSharedSkills.joinToString(", ") { it.name }}")
                            }
                            if (activeExternalTools.isNotEmpty()) {
                                appendLine("Registered External CLI Tools (${activeExternalTools.size}): ${activeExternalTools.joinToString(", ") { "${it.name} [${it.slug}]" }}")
                            }
                            appendLine("Planned ${plannedTasks.size} task(s) with explicit dependencies:")
                            plannedTasks.forEachIndexed { idx, task ->
                                val deps = if (task.dependencyIdsCsv.isBlank()) "independent" else "depends on ${task.dependencyIdsCsv}"
                                appendLine("${idx + 1}. [${task.assignedAgentName}] ${task.title} ($deps)")
                            }
                        }.trim()
                    )
                )

                // 3. Execute DAG honoring dependencies & concurrency limits
                val concurrencyLimit = if (mode == OrchestrationMode.SEQUENTIAL || mode == OrchestrationMode.PIPELINE) {
                    1
                } else {
                    maxConcurrency.coerceIn(1, 6)
                }
                val semaphore = Semaphore(concurrencyLimit)
                val completedTaskIds = ConcurrentHashMap.newKeySet<String>()
                val failedTaskIds = ConcurrentHashMap.newKeySet<String>()
                val remaining = plannedTasks.toMutableList()
                val taskSummaries = ConcurrentHashMap<String, String>()

                var guardRounds = 0
                while (remaining.isNotEmpty() && guardRounds < 20) {
                    guardRounds++
                    val readyBatch = remaining.filter { task ->
                        val deps = task.dependencyIdsCsv.split(",").filter { it.isNotBlank() }
                        deps.all { it in completedTaskIds }
                    }

                    if (readyBatch.isEmpty()) {
                        // Mark remaining tasks blocked if a prerequisite failed or waiting for approval
                        remaining.forEach { blocked ->
                            repository.upsertTask(
                                blocked.copy(
                                    status = TaskStatus.BLOCKED.name,
                                    errorMessage = "Prerequisite task did not complete (failed or awaiting user approval).",
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                        break
                    }

                    remaining.removeAll(readyBatch.toSet())

                    coroutineScope {
                        readyBatch.map { task ->
                            async {
                                semaphore.withPermit {
                                    if (!assignedTaskLocks.add(task.id)) return@withPermit
                                    try {
                                        val ok = executeSingleTask(
                                            workspace = workspace,
                                            task = task,
                                            goalText = goalText,
                                            activeAccessMode = activeAccessMode,
                                            bridgePort = bridgePort,
                                            linuxMode = linuxMode,
                                            taskSummaries = taskSummaries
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

                // 4. Final Verification & Consolidated Coordinator Report
                updateStage(workspace.id, ExecutionLoopStage.FINAL_REPORT, "${coordinator.name} consolidating verified outcomes...")
                repository.updateAgentStatus(coordinator.id, AgentStatus.IDLE.name, "Consolidation complete")

                val finalReport = buildString {
                    appendLine("Consolidated Execution Report")
                    appendLine("Completed: ${completedTaskIds.size}/${plannedTasks.size} · Blocked/Pending/Failed: ${plannedTasks.size - completedTaskIds.size}")
                    appendLine()
                    plannedTasks.forEach { task ->
                        val summary = taskSummaries[task.id] ?: "Blocked by prerequisite or awaiting approval."
                        appendLine("• ${task.title}: $summary")
                    }
                    appendLine()
                    append("Note: Every action above reflects real observed Tool Broker output. Uninstalled runtimes, offline Termux bridge, or pending permissions are never simulated as completed.")
                }

                repository.insertMessage(
                    AgentMessageEntity(
                        id = "msg_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        senderAgentId = coordinator.id,
                        senderLabel = coordinator.name,
                        senderRole = AgentRole.COORDINATOR.name,
                        recipientAgentId = "USER",
                        messageType = MessageType.FINAL_REPORT.name,
                        content = finalReport
                    )
                )
            } catch (_: CancellationException) {
                repository.insertEvent(
                    ExecutionEventEntity(
                        id = "evt_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = workspace.id,
                        eventType = "ORCHESTRATION_CANCELLED",
                        title = "Orchestration cancelled",
                        detail = "Active agent execution loop cancelled safely.",
                        status = "CANCELLED"
                    )
                )
            } finally {
                activeJobs.remove(runId)
                _runState.value = OrchestrationRunState(
                    isRunning = activeJobs.isNotEmpty(),
                    activeWorkspaceId = if (activeJobs.isEmpty()) null else workspace.id,
                    currentStage = ExecutionLoopStage.FINAL_REPORT,
                    activeSummary = if (activeJobs.isEmpty()) "Idle — latest run finished" else "Running (${activeJobs.size} active)",
                    activeJobCount = activeJobs.size
                )
            }
        }
        activeJobs[runId] = job
        return job
    }

    private suspend fun executeSingleTask(
        workspace: WorkspaceEntity,
        task: TaskEntity,
        goalText: String,
        activeAccessMode: DeviceAccessMode,
        bridgePort: Int,
        linuxMode: LinuxEnvironmentMode,
        taskSummaries: ConcurrentHashMap<String, String>
    ): Boolean {
        val agentId = task.assignedAgentId ?: "agent_unknown"
        val agentName = task.assignedAgentName ?: "Worker"
        repository.updateAgentStatus(agentId, AgentStatus.RUNNING.name, task.title, task.id)
        repository.upsertTask(task.copy(status = TaskStatus.RUNNING.name, updatedAt = System.currentTimeMillis()))

        repository.insertMessage(
            AgentMessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(8)}",
                workspaceId = workspace.id,
                taskId = task.id,
                senderAgentId = agentId,
                senderLabel = agentName,
                senderRole = "WORKER",
                recipientAgentId = "COORDINATOR",
                messageType = MessageType.TASK_ASSIGNMENT.name,
                content = "Started task: ${task.title}"
            )
        )

        // Select real tool based on task nature
        updateStage(workspace.id, ExecutionLoopStage.TOOL_SELECTION, "$agentName selecting verified tool for ${task.title}")
        val toolCallRequest = chooseToolRequestForTask(workspace, task, goalText)

        updateStage(workspace.id, ExecutionLoopStage.PERMISSION_GATE, "Evaluating permission policy for ${toolCallRequest.toolId}")
        updateStage(workspace.id, ExecutionLoopStage.TOOL_BROKER, "Dispatching ${toolCallRequest.toolId} via Tool Broker")

        val result = toolBroker.submitToolCall(
            request = toolCallRequest,
            workspaceRootPath = workspace.rootPath,
            activeAccessMode = activeAccessMode,
            bridgePort = bridgePort,
            linuxMode = linuxMode
        )

        updateStage(workspace.id, ExecutionLoopStage.OBSERVATION, "Observed ${result.status.label} from ${result.toolId}")
        updateStage(workspace.id, ExecutionLoopStage.VERIFICATION, result.verificationResult.summary)

        val finalStatus = when (result.status) {
            ToolCallStatus.SUCCEEDED -> TaskStatus.COMPLETED
            ToolCallStatus.PENDING_APPROVAL -> TaskStatus.WAITING
            ToolCallStatus.DENIED, ToolCallStatus.BLOCKED_PERMISSION -> TaskStatus.BLOCKED
            ToolCallStatus.CANCELLED -> TaskStatus.CANCELLED
            else -> TaskStatus.FAILED
        }

        val agentStatus = when (result.status) {
            ToolCallStatus.PENDING_APPROVAL -> AgentStatus.WAITING_APPROVAL
            ToolCallStatus.DENIED, ToolCallStatus.BLOCKED_PERMISSION -> AgentStatus.BLOCKED
            ToolCallStatus.FAILED -> AgentStatus.ERROR
            else -> AgentStatus.IDLE
        }

        repository.updateAgentStatus(agentId, agentStatus.name, result.humanReadableSummary.take(80), null)
        repository.upsertTask(
            task.copy(
                status = finalStatus.name,
                outputSummary = result.humanReadableSummary,
                reviewStatus = if (task.title.contains("Review", ignoreCase = true) && finalStatus == TaskStatus.COMPLETED) "APPROVED" else task.reviewStatus,
                errorMessage = if (finalStatus == TaskStatus.FAILED || finalStatus == TaskStatus.BLOCKED) result.humanReadableSummary else null,
                updatedAt = System.currentTimeMillis()
            )
        )

        taskSummaries[task.id] = "[${finalStatus.label}] ${result.humanReadableSummary}"

        repository.insertMessage(
            AgentMessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(8)}",
                workspaceId = workspace.id,
                taskId = task.id,
                senderAgentId = agentId,
                senderLabel = agentName,
                senderRole = "WORKER",
                recipientAgentId = "COORDINATOR",
                messageType = MessageType.TOOL_RESULT.name,
                content = "${result.toolId} -> ${result.status.label}\n${result.humanReadableSummary}\nVerification: ${result.verificationResult.summary}"
            )
        )

        return finalStatus == TaskStatus.COMPLETED
    }

    private fun buildStructuredPlan(
        workspace: WorkspaceEntity,
        teamId: String,
        goalText: String,
        coordinator: AgentEntity,
        developer: AgentEntity,
        reviewer: AgentEntity?,
        tester: AgentEntity?,
        externalToolSlugs: List<String> = emptyList()
    ): List<TaskEntity> {
        val lower = goalText.lowercase()
        val tasks = mutableListOf<TaskEntity>()

        // Independent Task 1: Inspect workspace files (always safe Tier 0 read-only)
        val t1Id = "tsk_${UUID.randomUUID().toString().take(6)}"
        tasks.add(
            TaskEntity(
                id = t1Id,
                workspaceId = workspace.id,
                teamId = teamId,
                title = "Inspect workspace structure",
                description = "List files inside approved workspace root '${workspace.name}' to establish real project context.",
                priority = TaskPriority.HIGH.name,
                assignedAgentId = developer.id,
                assignedAgentName = developer.name,
                status = TaskStatus.ASSIGNED.name
            )
        )

        // Independent Task 2: Probe live runtime & device capabilities (runs in parallel in Hybrid/Parallel modes!)
        val t2Id = "tsk_${UUID.randomUUID().toString().take(6)}"
        tasks.add(
            TaskEntity(
                id = t2Id,
                workspaceId = workspace.id,
                teamId = teamId,
                title = "Verify runtime & bridge capabilities",
                description = "Check real Termux bridge reachability, Accessibility state, and device capabilities.",
                priority = TaskPriority.NORMAL.name,
                assignedAgentId = (tester ?: coordinator).id,
                assignedAgentName = (tester ?: coordinator).name,
                status = TaskStatus.ASSIGNED.name
            )
        )

        // Conditional Device / Calculator / Screenshot / Git / Review tasks
        var lastPrimaryId = t1Id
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
                    dependencyIdsCsv = t2Id,
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tAppId
        }

        if (lower.contains("screenshot") || lower.contains("screen") || lower.contains("show me")) {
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
                    dependencyIdsCsv = lastPrimaryId,
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tCapId
        }

        if (lower.contains("git") || lower.contains("diff") || lower.contains("branch") || lower.contains("commit")) {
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
                    dependencyIdsCsv = t1Id,
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tGitId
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
                    dependencyIdsCsv = t1Id,
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tDlId
        } else if (lower.contains("skill")) {
            val tSkillsId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tSkillsId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Load shared agent skills",
                    description = "Inspect all enabled shared skills available across teams.",
                    priority = TaskPriority.NORMAL.name,
                    assignedAgentId = coordinator.id,
                    assignedAgentName = coordinator.name,
                    dependencyIdsCsv = t1Id,
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tSkillsId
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
                    dependencyIdsCsv = t2Id,
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tAdbId
        }

        // Match install/download intent for external CLI tools (e.g. "install remotion", "download tool rea", "install npm @remotion/cli", "install pip yt-dlp")
        val hasInstallIntent = lower.contains("install") || lower.contains("download") || lower.contains("unduh") || lower.contains("pasang")
        val explicitPkgInstall = extractInstallPackageIntent(goalText)
        val matchedExternalSlug = externalToolSlugs.firstOrNull { slug ->
            slug.length >= 2 && Regex("\\b${Regex.escape(slug.lowercase())}\\b").containsMatchIn(lower)
        }
        val knownPresetSlug = listOf("remotion", "rea", "ffmpeg", "claude", "codex", "node").firstOrNull { slug ->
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
                    dependencyIdsCsv = "$t1Id,$t2Id",
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tInstId
        } else if (matchedExternalSlug != null) {
            val tExtId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tExtId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Run external CLI tool [$matchedExternalSlug]",
                    description = "Invoke registered external Termux CLI tool `$matchedExternalSlug` via Tool Broker (Tier 2 approval required).",
                    priority = TaskPriority.HIGH.name,
                    assignedAgentId = developer.id,
                    assignedAgentName = developer.name,
                    dependencyIdsCsv = "$t1Id,$t2Id",
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tExtId
        } else if (lower.contains("tool") || lower.contains("cli")) {
            val tExtListId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tExtListId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "List registered external CLI tools",
                    description = "Inspect all external CLI tools shared across agents (Remotion, Rea, Node, FFmpeg, custom).",
                    priority = TaskPriority.NORMAL.name,
                    assignedAgentId = coordinator.id,
                    assignedAgentName = coordinator.name,
                    dependencyIdsCsv = t1Id,
                    status = TaskStatus.PENDING.name
                )
            )
            lastPrimaryId = tExtListId
        }

        // Dependent Reviewer verification task
        if (reviewer != null) {
            val tRevId = "tsk_${UUID.randomUUID().toString().take(6)}"
            tasks.add(
                TaskEntity(
                    id = tRevId,
                    workspaceId = workspace.id,
                    teamId = teamId,
                    title = "Review workspace & battery safety constraints",
                    description = "Verify battery state and review collected observations before consolidation.",
                    priority = TaskPriority.NORMAL.name,
                    assignedAgentId = reviewer.id,
                    assignedAgentName = reviewer.name,
                    dependencyIdsCsv = "$lastPrimaryId,$t2Id",
                    status = TaskStatus.PENDING.name
                )
            )
        }

        return tasks
    }

    private fun extractFirstHttpsUrl(text: String): String? {
        val match = Regex("https://[^\\s)\\]>\"']+").find(text)
        return match?.value?.trimEnd('.', ',', ';')
    }

    /**
     * Parses explicit package manager requests such as `npm @remotion/cli`, `pip yt-dlp`, `pkg ripgrep`, or `apt chromium`.
     */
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
            lowerTitle.contains("workspace structure") ->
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
            lowerTitle.contains("registered external cli tools") ->
                Triple("tools.list_external", emptyMap(), "Shared External CLI Tools Registry")
            else ->
                Triple("device.get_battery_status", emptyMap(), "Android Power Telemetry")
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
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        assignedTaskLocks.clear()
        toolBroker.resetTaskBudgets()
        _runState.value = OrchestrationRunState(
            isRunning = false,
            currentStage = ExecutionLoopStage.USER_GOAL,
            activeSummary = "Stopped by user (Stop All)",
            activeJobCount = 0
        )
        return count
    }

    private fun updateStage(workspaceId: String, stage: ExecutionLoopStage, summary: String) {
        _runState.value = _runState.value.copy(
            isRunning = true,
            activeWorkspaceId = workspaceId,
            currentStage = stage,
            activeSummary = summary
        )
    }

    private suspend fun postSystemNotice(workspaceId: String, text: String) {
        repository.insertMessage(
            AgentMessageEntity(
                id = "msg_${UUID.randomUUID().toString().take(8)}",
                workspaceId = workspaceId,
                senderAgentId = "system",
                senderLabel = "Orchestrator",
                senderRole = "SYSTEM",
                recipientAgentId = "USER",
                messageType = MessageType.BLOCKED_NOTICE.name,
                content = text
            )
        )
    }
}
