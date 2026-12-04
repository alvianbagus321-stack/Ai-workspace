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
            appendLine("\n## Enabled External CLI & Remote OAuth/HTTPS/Tunnel MCP Tools")
            externalTools.take(12).forEach { tool ->
                val epUrl = tool.endpointUrl?.takeIf { it.isNotBlank() }
                if (epUrl != null) {
                    val authLabel = when (tool.oauthStatus) {
                        "CONNECTED" -> "OAuth/Token Connected"
                        "PENDING" -> "OAuth Pending"
                        else -> "Remote Endpoint"
                    }
                    val toolsNote = if (tool.discoveredToolsCsv.isNotBlank()) {
                        " | tools=[${tool.discoveredToolsCsv}]"
                    } else ""
                    appendLine("- mcpSlug=\"${tool.slug}\" (${tool.transportType} · $authLabel · $epUrl)$toolsNote")
                } else {
                    val status = if (tool.installedInTermux) "ready" else "unprobed"
                    appendLine("- ${tool.slug} (${tool.category}, $status): `${tool.binaryCommand} ${tool.defaultArgs}`.trim()")
                }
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
        appendLine("Decide whether to answer directly OR execute tools / orchestrate your squad:")
        appendLine("1. CASUAL / SIMPLE QUESTION: If the user is just chatting, greeting, or asking something you can answer accurately yourself without running workspace/terminal/device/MCP tools or worker specialists, answer normally in plain text (NO JSON block).")
        appendLine("2. TOOL EXECUTION OR MULTI-AGENT ORCHESTRATION: If the user asks to run terminal commands (`pwd`, `whoami`, `ls`, `git`, etc.), check Termux bridge/device capabilities, inspect/edit files, audit/review, run tests, or call MCP tools, DO NOT just describe the commands or ask the user to approve a prompt without emitting a tool block! You MUST emit a `nexa-plan` JSON block (or JSON tool call blocks) in THIS response so Nexa immediately executes them and feeds the real output back to you:")
        appendLine("```nexa-plan")
        appendLine("{")
        appendLine("  \"summary\": \"Short summary of the orchestration plan\",")
        appendLine("  \"delegations\": [")
        appendLine("    {")
        appendLine("      \"id\": \"step_1\",")
        appendLine("      \"agentId\": \"${coordinator.id}\",")
        appendLine("      \"title\": \"Short actionable step title\",")
        appendLine("      \"instruction\": \"Detailed prompt or task description for this agent\",")
        appendLine("      \"toolId\": \"terminal.execute\",")
        appendLine("      \"arguments\": {\"args\": \"pwd\"},")
        appendLine("      \"dependsOn\": [],")
        appendLine("      \"priority\": \"HIGH\"")
        appendLine("    }")
        appendLine("  ],")
        appendLine("  \"finalSynthesis\": true")
        appendLine("}")
        appendLine("```")
        appendLine("Rules for `nexa-plan`:")
        appendLine("- Only use `agentId` values from the Squad Roster above (use `${coordinator.id}` when running a tool yourself).")
        appendLine("- Only use `toolId` values from Available Nexa Tools above (default to `runtime.invoke_ai_agent` when a worker agent should reason/respond via its AI runtime).")
        appendLine("- When using `workspace.read_file`, include `\"arguments\": {\"path\": \"relative/path\"}`.")
        appendLine("- When using `workspace.edit_file`, include `\"arguments\": {\"path\": \"relative/path\", \"content\": \"...\"}`.")
        appendLine("- When using `terminal.execute`, include `\"arguments\": {\"args\": \"pwd\"}`.")
        appendLine("- When using `device.get_runtime_capabilities`, include `\"arguments\": {}`.")
        appendLine("- When using a Remote OAuth/HTTPS/Tunnel MCP server (e.g., Canva, GitHub, Notion, Figma, Linear, or Custom MCP), use `\"toolId\": \"mcp.list_tools\"` with `\"arguments\": {\"mcpSlug\": \"canva-mcp\"}` or `\"toolId\": \"mcp.call_tool\"` with `\"arguments\": {\"mcpSlug\": \"canva-mcp\", \"toolName\": \"<tool_name>\", \"argumentsJson\": \"{...}\"}`.")
        appendLine("- Use `dependsOn` (e.g. `[\"step_1\"]`) so Reviewer/Tester agents run AFTER Developer agents finish and receive their output.")
        appendLine("- CRITICAL: NEVER say 'Mohon approve prompt izin' or 'Tunggu sebentar' without emitting an executable tool block, and NEVER fabricate command output before tools actually run.")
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
        appendLine("IMPORTANT: Include the real stdout, stderr, exit codes, and tool outputs from the executed tasks. Only report actions/tests as succeeded if their status is COMPLETED. Clearly highlight any failed, blocked, or pending-approval steps.")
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
    private val listAdapter = moshi.adapter<List<Any?>>(
        Types.newParameterizedType(List::class.java, Any::class.java)
    )

    private val fencedPlanRegex = Regex("```(?:nexa-plan|json|tool|tool_call)\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)
    private val fencedBashRegex = Regex("```(?:bash|sh|shell|zsh)\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE)

    fun parseCoordinatorResponse(
        rawResponse: String,
        squadAgents: List<AgentEntity>,
        fallbackCoordinator: AgentEntity
    ): ParsedOrchestrationPlan? {
        if (rawResponse.isBlank()) return null

        // 1. Check for standard `nexa-plan` or `{"delegations": [...]}` block first
        val match = fencedPlanRegex.findAll(rawResponse)
            .firstOrNull { m -> m.groupValues[1].contains("\"delegations\"") }

        if (match != null || (rawResponse.trim().startsWith("{") && rawResponse.contains("\"delegations\""))) {
            val jsonCandidate = if (match != null) match.groupValues[1].trim() else rawResponse.trim()
            val prose = if (match != null) rawResponse.removeRange(match.range).trim() else ""
            val parsedFromDelegations = parseDelegationsRoot(jsonCandidate, prose, squadAgents, fallbackCoordinator)
            if (parsedFromDelegations != null) return parsedFromDelegations
        }

        // 2. Fallback: Check for inline JSON tool call blocks emitted by LLMs (e.g. mercury-3, OpenCode, Claude, GPT)
        // such as:
        // ```json
        // {"type":"tool","tool":"terminal.execute","arguments":{"args":"pwd"}}
        // ```
        val inlinePlan = parseInlineToolCalls(rawResponse, squadAgents, fallbackCoordinator)
        if (inlinePlan != null) return inlinePlan

        // 3. Fallback: If the LLM explicitly states it is executing terminal commands right now
        // (e.g. mentions `terminal.execute`, `mohon approve`, `saya jalankan`, `saya eksekusi`, `saya coba cek shell`)
        // and emitted a ```bash / ```sh block of shell commands, convert those commands into real `terminal.execute` steps!
        return parseExplicitBashExecutionBlock(rawResponse, fallbackCoordinator)
    }

    private fun parseDelegationsRoot(
        jsonCandidate: String,
        prose: String,
        squadAgents: List<AgentEntity>,
        fallbackCoordinator: AgentEntity
    ): ParsedOrchestrationPlan? {
        val root = runCatching { mapAdapter.fromJson(jsonCandidate) }.getOrNull() ?: return null
        val rawDelegations = root["delegations"] as? List<*> ?: return null
        if (rawDelegations.isEmpty()) return null

        val agentsById = squadAgents.associateBy { it.id }
        val agentsByName = squadAgents.associateBy { it.name.lowercase() }

        val parsedSteps = rawDelegations.mapIndexedNotNull { idx, item ->
            val map = item as? Map<*, *> ?: return@mapIndexedNotNull null
            parseSingleStepMap(map, idx, agentsById, agentsByName, squadAgents, fallbackCoordinator)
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

    /**
     * Parses one or more inline tool call JSON blocks or bare JSON tool call lines:
     * - `{"type":"tool","tool":"terminal.execute","arguments":{"args":"pwd"}}`
     * - `{"tool":"device.get_runtime_capabilities","arguments":{}}`
     * - `{"toolId":"workspace.read_file","arguments":{"path":"README.md"}}`
     */
    fun parseInlineToolCalls(
        rawResponse: String,
        squadAgents: List<AgentEntity>,
        fallbackCoordinator: AgentEntity
    ): ParsedOrchestrationPlan? {
        val agentsById = squadAgents.associateBy { it.id }
        val agentsByName = squadAgents.associateBy { it.name.lowercase() }
        val collectedMaps = mutableListOf<Map<*, *>>()
        val matchedRanges = mutableListOf<IntRange>()

        for (m in fencedPlanRegex.findAll(rawResponse)) {
            val blockBody = m.groupValues[1].trim()
            val extracted = extractToolMapsFromJsonSnippet(blockBody)
            if (extracted.isNotEmpty()) {
                collectedMaps.addAll(extracted)
                matchedRanges.add(m.range)
            }
        }

        if (collectedMaps.isEmpty()) {
            // Also check bare JSON lines starting with `{` and containing `"tool"` or `"toolId"`
            rawResponse.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.startsWith("{") && trimmed.endsWith("}") &&
                    (trimmed.contains("\"tool\"") || trimmed.contains("\"toolId\""))
                ) {
                    val extracted = extractToolMapsFromJsonSnippet(trimmed)
                    if (extracted.isNotEmpty()) {
                        collectedMaps.addAll(extracted)
                    }
                }
            }
        }

        if (collectedMaps.isEmpty()) return null

        val parsedSteps = collectedMaps.mapIndexedNotNull { idx, map ->
            val rawTool = (map["toolId"] ?: map["tool"] ?: map["name"] ?: map["action"])?.toString()?.trim().orEmpty()
            val resolvedTool = resolveKnownToolId(rawTool) ?: return@mapIndexedNotNull null
            val normalizedMap = LinkedHashMap<String, Any?>()
            map.forEach { (k, v) -> if (k != null) normalizedMap[k.toString()] = v }
            normalizedMap["toolId"] = resolvedTool
            if (normalizedMap["arguments"] == null) {
                val altArgs = map["args"] ?: map["params"] ?: map["parameters"] ?: map["input"]
                when (altArgs) {
                    is Map<*, *> -> normalizedMap["arguments"] = altArgs
                    is String -> if (resolvedTool == "terminal.execute") {
                        normalizedMap["arguments"] = mapOf("args" to altArgs)
                    }
                }
            }
            if (normalizedMap["title"] == null) {
                val argPreview = ((normalizedMap["arguments"] as? Map<*, *>)?.values?.firstOrNull()?.toString() ?: "")
                    .replace("\u001F", " ").trim().take(48)
                normalizedMap["title"] = if (argPreview.isNotBlank()) {
                    "Run $resolvedTool [$argPreview]"
                } else {
                    "Run $resolvedTool"
                }
            }
            parseSingleStepMap(normalizedMap, idx, agentsById, agentsByName, squadAgents, fallbackCoordinator)
        }

        if (parsedSteps.isEmpty()) return null

        var cleanedProse = rawResponse
        for (range in matchedRanges.sortedByDescending { it.first }) {
            cleanedProse = cleanedProse.removeRange(range)
        }
        cleanedProse = cleanedProse.lineSequence()
            .filterNot { line ->
                val t = line.trim()
                t.startsWith("{") && t.endsWith("}") && (t.contains("\"tool\"") || t.contains("\"toolId\""))
            }
            .joinToString("\n")
            .trim()

        val summary = cleanedProse.lineSequence().firstOrNull { it.isNotBlank() }?.take(160)
            ?: "Executing ${parsedSteps.size} tool call(s)"

        return ParsedOrchestrationPlan(
            summary = summary,
            visibleProse = cleanedProse.ifBlank { summary },
            delegations = parsedSteps,
            finalSynthesis = true
        )
    }

    private fun parseExplicitBashExecutionBlock(
        rawResponse: String,
        fallbackCoordinator: AgentEntity
    ): ParsedOrchestrationPlan? {
        val lower = rawResponse.lowercase()
        val claimsImmediateExecution = lower.contains("terminal.execute") ||
            lower.contains("mohon approve") ||
            lower.contains("saya jalankan") ||
            lower.contains("saya eksekusi") ||
            lower.contains("saya coba cek shell") ||
            lower.contains("jalankan perintah verifikasi")
        if (!claimsImmediateExecution) return null

        val bashMatch = fencedBashRegex.find(rawResponse) ?: return null
        val commands = bashMatch.groupValues[1]
            .lineSequence()
            .map { it.trim() }
            .filter { it.isNotBlank() && !it.startsWith("#") }
            .map { it.removePrefix("$ ").trim() }
            .filter { it.isNotBlank() }
            .take(6)
            .toList()
        if (commands.isEmpty()) return null

        val steps = commands.mapIndexed { idx, cmd ->
            ParsedDelegationStep(
                refId = "step_${idx + 1}",
                agentId = fallbackCoordinator.id,
                title = "Run Terminal Command [$cmd]",
                instruction = "Execute terminal command `$cmd` via Termux bridge",
                toolId = "terminal.execute",
                arguments = mapOf("args" to cmd),
                dependsOnRefs = emptyList(),
                priority = TaskPriority.HIGH
            )
        }
        val prose = rawResponse.removeRange(bashMatch.range).trim()
        val summary = "Executing ${steps.size} terminal command(s): ${commands.joinToString(", ")}"
        return ParsedOrchestrationPlan(
            summary = summary,
            visibleProse = prose.ifBlank { summary },
            delegations = steps,
            finalSynthesis = true
        )
    }

    private fun extractToolMapsFromJsonSnippet(snippet: String): List<Map<*, *>> {
        val results = mutableListOf<Map<*, *>>()
        val trimmed = snippet.trim()
        if (trimmed.startsWith("[")) {
            val list = runCatching { listAdapter.fromJson(trimmed) }.getOrNull().orEmpty()
            list.forEach { item ->
                val m = item as? Map<*, *>
                if (m != null && hasToolField(m)) results.add(m)
            }
            return results
        }
        val single = runCatching { mapAdapter.fromJson(trimmed) }.getOrNull()
        if (single != null) {
            if (hasToolField(single)) {
                results.add(single)
                return results
            }
            val nestedTools = (single["tools"] ?: single["tool_calls"] ?: single["calls"]) as? List<*>
            nestedTools?.forEach { item ->
                val m = item as? Map<*, *>
                if (m != null && hasToolField(m)) results.add(m)
            }
            return results
        }
        // Multiple JSON objects separated by newlines inside a single fenced block
        trimmed.lineSequence().forEach { line ->
            val l = line.trim().removeSuffix(",")
            if (l.startsWith("{") && l.endsWith("}")) {
                val m = runCatching { mapAdapter.fromJson(l) }.getOrNull()
                if (m != null && hasToolField(m)) results.add(m)
            }
        }
        return results
    }

    private fun hasToolField(map: Map<*, *>): Boolean {
        val rawTool = (map["toolId"] ?: map["tool"] ?: map["name"] ?: map["action"])?.toString()?.trim().orEmpty()
        return resolveKnownToolId(rawTool) != null
    }

    private fun resolveKnownToolId(rawTool: String): String? {
        if (rawTool.isBlank()) return null
        if (DeviceToolRegistry.find(rawTool) != null) return rawTool
        val normalized = rawTool.lowercase().trim()
        return when (normalized) {
            "terminal", "bash", "shell", "exec", "terminal_execute", "run_command" -> "terminal.execute"
            "get_runtime_capabilities", "runtime_capabilities", "bridge_status" -> "device.get_runtime_capabilities"
            "list_files", "ls" -> "workspace.list_files"
            "read_file", "cat" -> "workspace.read_file"
            "edit_file", "write_file" -> "workspace.edit_file"
            "git_status" -> "git.get_status"
            "adb_devices" -> "adb.devices"
            "mcp_list_tools" -> "mcp.list_tools"
            "mcp_call_tool" -> "mcp.call_tool"
            else -> null
        }
    }

    private fun parseSingleStepMap(
        map: Map<*, *>,
        idx: Int,
        agentsById: Map<String, AgentEntity>,
        agentsByName: Map<String, AgentEntity>,
        squadAgents: List<AgentEntity>,
        fallbackCoordinator: AgentEntity
    ): ParsedDelegationStep? {
        val refId = map["id"]?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: "step_${idx + 1}"
        val rawAgent = map["agentId"]?.toString()?.trim().orEmpty()
        val resolvedAgent = agentsById[rawAgent]
            ?: agentsByName[rawAgent.lowercase()]
            ?: squadAgents.firstOrNull { it.role.equals(rawAgent, ignoreCase = true) }
            ?: fallbackCoordinator

        val rawToolId = (map["toolId"] ?: map["tool"])?.toString()?.trim().orEmpty().ifBlank { "runtime.invoke_ai_agent" }
        val validatedToolId = resolveKnownToolId(rawToolId) ?: "runtime.invoke_ai_agent"

        val rawArgsObj = map["arguments"] ?: map["args"] ?: map["params"] ?: map["parameters"]
        val rawArgs: Map<String, String> = when (rawArgsObj) {
            is Map<*, *> -> rawArgsObj.entries.mapNotNull { (k, v) ->
                val key = k?.toString()?.trim()?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
                val valStr = when (v) {
                    is List<*> -> v.joinToString("\u001F") { it?.toString().orEmpty() }
                    null -> ""
                    else -> v.toString()
                }
                key to valStr
            }.toMap()
            is String -> if (validatedToolId == "terminal.execute" && rawArgsObj.isNotBlank()) {
                mapOf("args" to rawArgsObj)
            } else {
                emptyMap()
            }
            else -> emptyMap()
        }

        val normalizedArgs = if (validatedToolId == "terminal.execute" && !rawArgs.containsKey("args")) {
            val altCmd = rawArgs["command"] ?: rawArgs["cmd"] ?: map["command"]?.toString() ?: map["cmd"]?.toString()
            if (!altCmd.isNullOrBlank()) rawArgs + ("args" to altCmd) else rawArgs
        } else {
            rawArgs
        }

        val title = map["title"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
            ?: "${resolvedAgent.name}: Step ${idx + 1} ($validatedToolId)"
        val instruction = map["instruction"]?.toString()?.trim()?.takeIf { it.isNotBlank() }
            ?: title

        val rawDeps = (map["dependsOn"] as? List<*>)?.mapNotNull {
            it?.toString()?.trim()?.takeIf { s -> s.isNotBlank() }
        }.orEmpty()

        val priStr = map["priority"]?.toString()?.trim()?.uppercase()
        val priority = runCatching { TaskPriority.valueOf(priStr ?: "HIGH") }.getOrDefault(TaskPriority.HIGH)

        return ParsedDelegationStep(
            refId = refId,
            agentId = resolvedAgent.id,
            title = title,
            instruction = instruction,
            toolId = validatedToolId,
            arguments = normalizedArgs,
            dependsOnRefs = rawDeps,
            priority = priority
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
