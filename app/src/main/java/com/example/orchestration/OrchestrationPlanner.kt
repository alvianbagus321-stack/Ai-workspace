package com.example.orchestration

import com.example.core.database.AgentEntity
import com.example.core.database.AgentMessageEntity
import com.example.core.database.AgentSkillEntity
import com.example.core.database.ExternalToolEntity
import com.example.core.database.PromptInstructionEntity
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.model.AgentRole
import com.example.core.model.MessageType
import com.example.core.model.TaskPriority
import com.example.core.model.TaskStatus
import com.example.device.DeviceToolRegistry
import com.example.execution.api.ApiChatMessage
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.util.UUID

data class ParsedDelegationStep(
    val refId: String,
    val agentId: String,
    val title: String,
    val instruction: String,
    val toolId: String,
    val arguments: Map<String, String>,
    val dependsOnRefs: List<String>,
    val priority: TaskPriority
)

data class ParsedOrchestrationPlan(
    val summary: String,
    val visibleProse: String,
    val delegations: List<ParsedDelegationStep>,
    val finalSynthesis: Boolean = true
)

data class DelegatedTaskSpec(
    val toolId: String,
    val arguments: Map<String, String>,
    val systemPrompt: String,
    val isPureDirectReply: Boolean = false
)

object OrchestrationPromptBuilder {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val chatMsgListAdapter = moshi.adapter<List<ApiChatMessage>>(
        Types.newParameterizedType(List::class.java, ApiChatMessage::class.java)
    )

    fun buildHistoryPayloadJson(
        recentMessages: List<AgentMessageEntity>,
        currentGoalText: String
    ): String {
        val cleaned = recentMessages
            .filter { msg ->
                msg.content.isNotBlank() &&
                    msg.messageType !in setOf(
                        MessageType.STEERING_EVENT.name,
                        MessageType.PLAN_UPDATED.name
                    )
            }
            .toMutableList()
        // Drop trailing duplicate of the just-persisted user goal so userPrompt isn't sent twice
        if (cleaned.lastOrNull()?.senderRole == "USER" &&
            cleaned.lastOrNull()?.content?.trim() == currentGoalText.trim()
        ) {
            cleaned.removeAt(cleaned.lastIndex)
        }
        val mapped = cleaned.takeLast(12).map { msg ->
            val role = if (msg.senderRole == "USER") "user" else "assistant"
            val prefix = if (msg.senderRole != "USER" && msg.senderLabel.isNotBlank()) {
                "[${msg.senderLabel}] "
            } else {
                ""
            }
            ApiChatMessage(role = role, content = "$prefix${msg.content.take(1500)}")
        }
        return if (mapped.isEmpty()) "" else chatMsgListAdapter.toJson(mapped)
    }

    fun buildSharedKnowledgeBlock(
        workspace: WorkspaceEntity,
        skills: List<AgentSkillEntity>,
        prompts: List<PromptInstructionEntity>,
        externalTools: List<ExternalToolEntity>,
        activeConstraints: List<String>,
        workspaceFileNames: List<String>
    ): String = buildString {
        appendLine("## Workspace Context")
        appendLine("- Name: ${workspace.name}")
        appendLine("- Root Path: ${workspace.rootPath}")
        if (workspace.instructions.isNotBlank()) {
            appendLine("- Workspace Instructions: ${workspace.instructions}")
        }
        if (workspaceFileNames.isNotEmpty()) {
            appendLine("- Visible Files: ${workspaceFileNames.take(30).joinToString(", ")}")
        }
        if (activeConstraints.isNotEmpty()) {
            appendLine("\n## Active User Steering Constraints (MUST OBEY)")
            activeConstraints.forEach { appendLine("- $it") }
        }
        if (prompts.isNotEmpty()) {
            appendLine("\n## Global & Team Prompt Rules")
            prompts.sortedBy { it.priority }.take(8).forEach { rule ->
                appendLine("- [${rule.scope}] ${rule.title}: ${rule.content.take(400)}")
            }
        }
        if (skills.isNotEmpty()) {
            appendLine("\n## Shared Agent Skills")
            skills.take(6).forEach { skill ->
                val excerpt = skill.contentMarkdown.trim().take(360).replace("\n", " ")
                appendLine("- ${skill.name} (${skill.slug}): $excerpt")
            }
        }
        if (externalTools.isNotEmpty()) {
            appendLine("\n## Enabled External CLI & MCP Tools")
            externalTools.take(10).forEach { tool ->
                val status = if (tool.installedInTermux) "ready" else "unprobed"
                appendLine("- ${tool.slug} (${tool.category}, $status): `${tool.binaryCommand} ${tool.defaultArgs}`.trim()")
            }
        }
    }.trim()

    fun buildCoordinatorSystemPrompt(
        coordinator: AgentEntity,
        squadAgents: List<AgentEntity>,
        sharedKnowledge: String
    ): String = buildString {
        appendLine("You are ${coordinator.name}, the Lead AI Coordinator inside Nexa Agent Hub.")
        if (coordinator.instructions.isNotBlank()) {
            appendLine("Coordinator Instructions: ${coordinator.instructions}")
        }
        appendLine()
        appendLine("## Squad Roster (Use EXACT `agentId` values when delegating)")
        squadAgents.forEach { ag ->
            appendLine("- agentId=\"${ag.id}\" | name=\"${ag.name}\" | role=${ag.role} | runtime=${ag.runtimeId} | model=${ag.modelLabel} | specialty=${ag.instructions.ifBlank { ag.role }}")
        }
        appendLine()
        appendLine("## Available Nexa Tools (`toolId` + required arguments)")
        DeviceToolRegistry.allTools.forEach { tool ->
            val req = if (tool.requiredArguments.isEmpty()) "none" else tool.requiredArguments.joinToString(", ")
            appendLine("- `${tool.toolId}` (req: $req) — ${tool.description}")
        }
        appendLine()
        if (sharedKnowledge.isNotBlank()) {
            appendLine(sharedKnowledge)
            appendLine()
        }
        appendLine("## How to Respond & Orchestrate")
        appendLine("Decide whether to answer directly OR orchestrate your squad:")
        appendLine("1. CASUAL / SIMPLE QUESTION: If the user is just chatting, greeting, or asking something you can answer accurately yourself without running workspace tools or worker specialists, answer normally in plain text (NO JSON block).")
        appendLine("2. MULTI-AGENT OR TOOL EXECUTION: If the user asks to inspect files, edit code, audit/review, run tests/commands, use external tools, or build a multi-step deliverable, briefly explain your plan in prose AND emit ONE fenced JSON block tagged `nexa-plan`:")
        appendLine("```nexa-plan")
        appendLine("{")
        appendLine("  \"summary\": \"Short summary of the orchestration plan\",")
        appendLine("  \"delegations\": [")
        appendLine("    {")
        appendLine("      \"id\": \"step_1\",")
        appendLine("      \"agentId\": \"<exact agentId from Squad Roster>\",")
        appendLine("      \"title\": \"Short actionable step title\",")
        appendLine("      \"instruction\": \"Detailed prompt or task description for this agent\",")
        appendLine("      \"toolId\": \"runtime.invoke_ai_agent\",")
        appendLine("      \"arguments\": {},")
        appendLine("      \"dependsOn\": [],")
        appendLine("      \"priority\": \"HIGH\"")
        appendLine("    }")
        appendLine("  ],")
        appendLine("  \"finalSynthesis\": true")
        appendLine("}")
        appendLine("```")
        appendLine("Rules for `nexa-plan`:")
        appendLine("- Only use `agentId` values from the Squad Roster above.")
        appendLine("- Only use `toolId` values from Available Nexa Tools above (default to `runtime.invoke_ai_agent` when the worker agent should reason/respond via its AI runtime).")
        appendLine("- When using `workspace.read_file`, include `\"arguments\": {\"path\": \"relative/path\"}`.")
        appendLine("- When using `workspace.edit_file`, include `\"arguments\": {\"path\": \"relative/path\", \"content\": \"...\"}`.")
        appendLine("- When using `terminal.execute`, include `\"arguments\": {\"args\": \"git status\"}`.")
        appendLine("- Use `dependsOn` (e.g. `[\"step_1\"]`) so Reviewer/Tester agents run AFTER Developer agents finish and receive their output.")
        appendLine("- Never fabricate command output or file contents before tools actually run.")
    }.trim()

    fun buildWorkerSystemPrompt(
        worker: AgentEntity,
        sharedKnowledge: String
    ): String = buildString {
        appendLine("You are ${worker.name}, acting as ${worker.role} in Nexa Agent Hub.")
        if (worker.instructions.isNotBlank()) {
            appendLine("Role Instructions: ${worker.instructions}")
        }
        if (sharedKnowledge.isNotBlank()) {
            appendLine()
            appendLine(sharedKnowledge)
        }
        appendLine()
        appendLine("Provide concrete, accurate technical work for your assigned step. Never claim unexecuted commands or edits succeeded.")
    }.trim()

    fun buildSynthesisSystemPrompt(
        coordinator: AgentEntity,
        workspaceName: String,
        sharedKnowledge: String
    ): String = buildString {
        appendLine("You are ${coordinator.name}, the Lead Coordinator for project '$workspaceName'.")
        appendLine("Synthesize the verified outputs from your squad into a clear, honest final report for the user.")
        appendLine("IMPORTANT: Only report actions/tests as succeeded if their status is COMPLETED. Clearly highlight any failed, blocked, or pending-approval steps.")
        if (sharedKnowledge.isNotBlank()) {
            appendLine()
            appendLine(sharedKnowledge)
        }
    }.trim()
}

object NexaPlanParser {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )

    private val fencedPlanRegex = Regex("```(?:nexa-plan|json)\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

    fun parseCoordinatorResponse(
        rawResponse: String,
        squadAgents: List<AgentEntity>,
        fallbackCoordinator: AgentEntity
    ): ParsedOrchestrationPlan? {
        if (rawResponse.isBlank()) return null

        val match = fencedPlanRegex.findAll(rawResponse)
            .firstOrNull { m -> m.groupValues[1].contains("\"delegations\"") }
        val jsonCandidate: String
        val prose: String

        if (match != null) {
            jsonCandidate = match.groupValues[1].trim()
            prose = rawResponse.removeRange(match.range).trim()
        } else {
            val trimmed = rawResponse.trim()
            if (trimmed.startsWith("{") && trimmed.contains("\"delegations\"")) {
                jsonCandidate = trimmed
                prose = ""
            } else {
                return null
            }
        }

        val root = runCatching { mapAdapter.fromJson(jsonCandidate) }.getOrNull() ?: return null
        val rawDelegations = root["delegations"] as? List<*> ?: return null
        if (rawDelegations.isEmpty()) return null

        val agentsById = squadAgents.associateBy { it.id }
        val agentsByName = squadAgents.associateBy { it.name.lowercase() }

        val parsedSteps = rawDelegations.mapIndexedNotNull { idx, item ->
            val map = item as? Map<*, *> ?: return@mapIndexedNotNull null
            val refId = map["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "step_${idx + 1}"
            val rawAgent = map["agentId"]?.toString()?.trim().orEmpty()
            val resolvedAgent = agentsById[rawAgent]
                ?: agentsByName[rawAgent.lowercase()]
                ?: squadAgents.firstOrNull { it.role.equals(rawAgent, ignoreCase = true) }
                ?: fallbackCoordinator

            val rawToolId = map["toolId"]?.toString()?.trim().orEmpty().ifBlank { "runtime.invoke_ai_agent" }
            val validatedToolId = if (DeviceToolRegistry.find(rawToolId) != null) rawToolId else "runtime.invoke_ai_agent"

            val rawArgs = (map["arguments"] as? Map<*, *>)?.entries
                ?.mapNotNull { (k, v) ->
                    val key = k?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                    val valStr = when (v) {
                        is List<*> -> v.joinToString("\u001F") { it?.toString().orEmpty() }
                        null -> ""
                        else -> v.toString()
                    }
                    key to valStr
                }?.toMap().orEmpty()

            val title = map["title"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
                ?: "${resolvedAgent.name}: Step ${idx + 1}"
            val instruction = map["instruction"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
                ?: title

            val rawDeps = (map["dependsOn"] as? List<*>)?.mapNotNull {
                it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() }
            }.orEmpty()

            val priStr = map["priority"]?.toString()?.trim()?.uppercase()
            val priority = runCatching { TaskPriority.valueOf(priStr ?: "HIGH") }.getOrDefault(TaskPriority.HIGH)

            ParsedDelegationStep(
                refId = refId,
                agentId = resolvedAgent.id,
                title = title,
                instruction = instruction,
                toolId = validatedToolId,
                arguments = rawArgs,
                dependsOnRefs = rawDeps,
                priority = priority
            )
        }

        if (parsedSteps.isEmpty()) return null

        val summary = root["summary"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
            ?: prose.lineSequence().firstOrNull()?.take(160).orEmpty().ifBlank { "Multi-agent orchestration plan (${parsedSteps.size} steps)" }
        val finalSynthesis = (root["finalSynthesis"] as? Boolean) ?: true

        return ParsedOrchestrationPlan(
            summary = summary,
            visibleProse = prose.ifBlank { summary },
            delegations = parsedSteps,
            finalSynthesis = finalSynthesis
        )
    }

    fun materializeTasks(
        workspace: WorkspaceEntity,
        teamId: String,
        plan: ParsedOrchestrationPlan,
        agentsById: Map<String, AgentEntity>,
        fallbackCoordinator: AgentEntity,
        sharedKnowledge: String
    ): Pair<List<TaskEntity>, Map<String, DelegatedTaskSpec>> {
        val baseTime = System.currentTimeMillis()
        val refToTaskId = LinkedHashMap<String, String>()
        val idxToTaskId = LinkedHashMap<String, String>()

        plan.delegations.forEachIndexed { idx, step ->
            val taskId = "tsk_ai_${UUID.randomUUID().toString().take(6)}"
            refToTaskId[step.refId] = taskId
            idxToTaskId[idx.toString()] = taskId
            idxToTaskId[(idx + 1).toString()] = taskId
        }

        val tasks = mutableListOf<TaskEntity>()
        val specs = LinkedHashMap<String, DelegatedTaskSpec>()
        val adjacency = HashMap<String, MutableList<String>>()
        fun createsCycle(fromId: String, depId: String): Boolean {
            if (fromId == depId) return true
            val visited = HashSet<String>()
            val stack = ArrayDeque<String>()
            stack.add(depId)
            while (stack.isNotEmpty()) {
                val curr = stack.removeLast()
                if (curr == fromId) return true
                if (visited.add(curr)) {
                    adjacency[curr]?.forEach { next -> stack.add(next) }
                }
            }
            return false
        }

        plan.delegations.forEachIndexed { idx, step ->
            val taskId = refToTaskId[step.refId]!!
            val agent = agentsById[step.agentId] ?: fallbackCoordinator

            val resolvedDeps = step.dependsOnRefs.mapNotNull { depRef ->
                val targetId = refToTaskId[depRef] ?: idxToTaskId[depRef]
                targetId?.takeIf { !createsCycle(taskId, it) }
            }.distinct()
            adjacency.getOrPut(taskId) { mutableListOf() }.addAll(resolvedDeps)

            val task = TaskEntity(
                id = taskId,
                workspaceId = workspace.id,
                teamId = teamId,
                title = step.title,
                description = step.instruction,
                priority = step.priority.name,
                assignedAgentId = agent.id,
                assignedAgentName = agent.name,
                dependencyIdsCsv = resolvedDeps.joinToString(","),
                status = if (resolvedDeps.isEmpty()) TaskStatus.ASSIGNED.name else TaskStatus.PENDING.name,
                createdAt = baseTime + idx,
                updatedAt = baseTime + idx
            )
            tasks.add(task)
            specs[taskId] = DelegatedTaskSpec(
                toolId = step.toolId,
                arguments = step.arguments,
                systemPrompt = OrchestrationPromptBuilder.buildWorkerSystemPrompt(agent, sharedKnowledge)
            )
        }

        return tasks to specs
    }
}
