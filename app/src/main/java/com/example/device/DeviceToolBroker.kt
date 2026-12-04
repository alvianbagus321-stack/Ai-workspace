package com.example.device

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import com.example.core.database.ApprovalRequestEntity
import com.example.core.database.ExecutionEventEntity
import com.example.core.database.ExternalToolEntity
import com.example.core.database.NexaRepository
import com.example.core.model.AgentPermissionPreset
import com.example.core.model.ApprovalDecision
import com.example.core.model.DeviceAccessMode
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.RiskTier
import com.example.core.model.ToolCallRequest
import com.example.core.model.ToolCallResult
import com.example.core.model.ToolCallStatus
import com.example.core.model.VerificationResult
import com.example.core.security.KeystoreSecretManager
import com.example.core.security.SensitiveContentDetector
import com.example.core.security.WorkspacePathGuard
import com.example.execution.acp.AcpProtocolScriptTemplates
import com.example.execution.api.ApiChatMessage
import com.example.execution.api.CustomApiEndpointClient
import com.example.execution.elevated.ElevatedBridgeManager
import com.example.execution.mcp.RemoteMcpClient
import com.example.execution.termux.TermuxBridgeClient
import com.example.execution.termux.TermuxEnvironmentDetector
import com.squareup.moshi.Moshi
import com.squareup.moshi.Types
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * Single enforcement point (Tool Broker) for every device, workspace, skill, and Termux/ADB/Shizuku tool call.
 * - Rejects unknown tool IDs and malformed arguments.
 * - Enforces bounded step budget and idempotency keys.
 * - Enforces DevicePermissionPolicy (Modes A–D, Risk Tiers 0–3, non-bypassable denials).
 * - Persists pending approvals and full execution audit trail in Room.
 * - Executes verified real adapters and returns structured ToolCallResult + VerificationResult.
 */
class DeviceToolBroker(
    private val context: Context,
    private val repository: NexaRepository,
    private val permissionPolicy: DevicePermissionPolicy,
    private val workspaceFileManager: WorkspaceFileManager,
    private val intentController: AndroidIntentController,
    private val termuxDetector: TermuxEnvironmentDetector,
    private val termuxBridgeClient: TermuxBridgeClient,
    private val skillRepositoryManager: SkillRepositoryManager,
    private val elevatedBridgeManager: ElevatedBridgeManager,
    private val secretManager: KeystoreSecretManager = KeystoreSecretManager(context),
    private val customApiClient: CustomApiEndpointClient = CustomApiEndpointClient(),
    private val remoteMcpClient: RemoteMcpClient = RemoteMcpClient()
) {
    private val moshi = Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build()
    private val mapAdapter = moshi.adapter<Map<String, String>>(
        Types.newParameterizedType(Map::class.java, String::class.java, String::class.java)
    )
    private val anyMapAdapter = moshi.adapter<Map<String, Any?>>(
        Types.newParameterizedType(Map::class.java, String::class.java, Any::class.java)
    )
    private val apiChatListAdapter = moshi.adapter<List<ApiChatMessage>>(
        Types.newParameterizedType(List::class.java, ApiChatMessage::class.java)
    )

    private val idempotencyCache = ConcurrentHashMap<String, ToolCallResult>()
    private val pendingRequests = ConcurrentHashMap<String, ToolCallRequest>()
    private val taskIterationCounts = ConcurrentHashMap<String, Int>()

    @Volatile
    var activePermissionPreset: AgentPermissionPreset = AgentPermissionPreset.ASK_PERMISSION

    companion object {
        const val MAX_TOOL_STEPS_PER_TASK = 25
    }

    suspend fun submitToolCall(
        request: ToolCallRequest,
        workspaceRootPath: String,
        activeAccessMode: DeviceAccessMode,
        bridgePort: Int,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE
    ): ToolCallResult {
        // 1. Idempotency check (bypass for live AI CLI and terminal commands so parallel agents always execute in fresh sessions)
        val isLiveSessionTool = request.toolId == "runtime.invoke_ai_agent" || request.toolId == "terminal.execute"
        if (!isLiveSessionTool) {
            idempotencyCache[request.idempotencyKey]?.let { cached ->
                return cached
            }
        }

        // 2. Bounded step / loop protection
        val taskKey = request.taskId ?: request.workspaceId
        val steps = taskIterationCounts.merge(taskKey, 1) { old, one -> old + one } ?: 1
        if (steps > MAX_TOOL_STEPS_PER_TASK) {
            return recordAndReturn(
                request = request,
                result = ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.FAILED,
                    humanReadableSummary = "Tool iteration budget exceeded ($MAX_TOOL_STEPS_PER_TASK steps). Stopped to prevent unbounded loop.",
                    errorCode = "LOOP_BUDGET_EXCEEDED",
                    verificationResult = VerificationResult(false, "Stopped by bounded execution guard")
                )
            )
        }

        // 3. Registry validation (AI cannot invent arbitrary tools)
        val definition = DeviceToolRegistry.find(request.toolId)
            ?: return recordAndReturn(
                request = request,
                result = ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.FAILED,
                    humanReadableSummary = "Rejected unregistered tool ID '${request.toolId}'.",
                    errorCode = "UNKNOWN_TOOL_ID",
                    verificationResult = VerificationResult(false, "Rejected by DeviceToolRegistry")
                )
            )

        // 4. Typed argument validation
        val argError = DeviceToolRegistry.validateArguments(definition, request.arguments)
        if (argError != null) {
            return recordAndReturn(
                request = request,
                result = ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.FAILED,
                    humanReadableSummary = argError,
                    errorCode = "INVALID_ARGUMENTS",
                    verificationResult = VerificationResult(false, "Argument validation failed")
                )
            )
        }

        // 5. Permission Policy Gate
        when (val decision = permissionPolicy.evaluate(request, definition, activeAccessMode, activePermissionPreset)) {
            is PolicyDecision.BlockDenied -> {
                return recordAndReturn(
                    request = request,
                    result = ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.DENIED,
                        humanReadableSummary = decision.reason,
                        errorCode = "PERMISSION_POLICY_DENIED",
                        verificationResult = VerificationResult(false, "Blocked by DevicePermissionPolicy")
                    )
                )
            }
            is PolicyDecision.RequireUserApproval -> {
                val approvalId = "apr_${UUID.randomUUID().toString().take(8)}"
                pendingRequests[approvalId] = request
                val safeArgs = request.arguments.mapValues { (_, v) ->
                    SensitiveContentDetector.redactForLog(v.take(240))
                }
                repository.upsertApproval(
                    ApprovalRequestEntity(
                        id = approvalId,
                        workspaceId = request.workspaceId,
                        taskId = request.taskId,
                        agentId = request.agentId,
                        agentName = request.agentName,
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        actionSummary = "${definition.displayName}: ${request.reason}",
                        affectedScope = request.requestedScope,
                        riskTier = decision.effectiveTier.name,
                        reversible = definition.reversible,
                        dataLeavesDevice = definition.dataMayLeaveDevice,
                        expectedOutcome = definition.description,
                        argumentsJson = mapAdapter.toJson(safeArgs),
                        status = "PENDING"
                    )
                )
                return recordAndReturn(
                    request = request,
                    result = ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.PENDING_APPROVAL,
                        structuredOutput = mapOf("approvalId" to approvalId, "riskTier" to decision.effectiveTier.name),
                        humanReadableSummary = "Awaiting user approval (${decision.effectiveTier.label}) for ${definition.displayName}.",
                        verificationResult = VerificationResult(false, "Pending explicit approval")
                    ),
                    riskTier = decision.effectiveTier
                )
            }
            is PolicyDecision.AllowImmediately -> {
                return executeApprovedTool(request, workspaceRootPath, bridgePort, definition.riskTier, linuxMode)
            }
        }
    }

    suspend fun resolveApproval(
        approvalId: String,
        decision: ApprovalDecision,
        workspaceRootPath: String,
        bridgePort: Int,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE
    ): ToolCallResult? {
        val approval = repository.getApprovalById(approvalId) ?: return null
        val riskTier = runCatching { RiskTier.valueOf(approval.riskTier) }.getOrDefault(RiskTier.TIER_3_HIGH_IMPACT)
        val taskScope = approval.taskId ?: approval.workspaceId

        when (decision) {
            ApprovalDecision.DENY, ApprovalDecision.STOP_AGENT -> {
                val statusLabel = if (decision == ApprovalDecision.STOP_AGENT) "STOPPED" else "DENIED"
                repository.resolveApproval(approvalId, statusLabel)
                permissionPolicy.recordDenial(taskScope, approval.toolId, approval.affectedScope)
                pendingRequests.remove(approvalId)
                val deniedResult = ToolCallResult(
                    toolCallId = approval.toolCallId,
                    toolId = approval.toolId,
                    status = ToolCallStatus.DENIED,
                    humanReadableSummary = "User chose '${decision.label}'. Denial locked for this task.",
                    errorCode = "USER_DENIED",
                    verificationResult = VerificationResult(true, "Denial enforced and logged")
                )
                repository.insertEvent(
                    ExecutionEventEntity(
                        id = "evt_${UUID.randomUUID().toString().take(8)}",
                        workspaceId = approval.workspaceId,
                        agentId = approval.agentId,
                        agentName = approval.agentName,
                        toolCallId = approval.toolCallId,
                        toolId = approval.toolId,
                        eventType = "TOOL_DENIED",
                        riskTier = approval.riskTier,
                        title = "${approval.toolId} denied",
                        detail = deniedResult.humanReadableSummary,
                        status = ToolCallStatus.DENIED.name,
                        verificationNote = "Cannot be retried for this task"
                    )
                )
                return deniedResult
            }
            ApprovalDecision.APPROVE_ONCE -> {
                repository.resolveApproval(approvalId, "APPROVED_ONCE")
            }
            ApprovalDecision.APPROVE_FOR_TASK -> {
                if (riskTier == RiskTier.TIER_3_HIGH_IMPACT) {
                    // Safety invariant: Tier 3 NEVER gets a blanket task grant
                    repository.resolveApproval(approvalId, "APPROVED_ONCE")
                } else {
                    repository.resolveApproval(approvalId, "APPROVED_FOR_TASK")
                    permissionPolicy.recordTaskApproval("$taskScope|${approval.toolId}", riskTier)
                }
            }
        }

        val request = pendingRequests.remove(approvalId) ?: reconstructRequestFromApproval(approval)
        return executeApprovedTool(request, workspaceRootPath, bridgePort, riskTier, linuxMode)
    }

    fun resetTaskBudgets() {
        taskIterationCounts.clear()
        idempotencyCache.clear()
    }

    private fun reconstructRequestFromApproval(approval: ApprovalRequestEntity): ToolCallRequest {
        val args = runCatching { mapAdapter.fromJson(approval.argumentsJson) }.getOrNull().orEmpty()
        return ToolCallRequest(
            toolCallId = approval.toolCallId,
            agentId = approval.agentId,
            agentName = approval.agentName,
            workspaceId = approval.workspaceId,
            taskId = approval.taskId,
            toolId = approval.toolId,
            arguments = args,
            requestedScope = approval.affectedScope,
            reason = approval.actionSummary
        )
    }

    private suspend fun executeApprovedTool(
        request: ToolCallRequest,
        workspaceRootPath: String,
        bridgePort: Int,
        riskTier: RiskTier,
        linuxMode: LinuxEnvironmentMode = LinuxEnvironmentMode.TERMUX_NATIVE
    ): ToolCallResult {
        val started = System.currentTimeMillis()
        val result: ToolCallResult = when (request.toolId) {
            "runtime.invoke_ai_agent" -> {
                val rawPrompt = request.arguments["prompt"].orEmpty().trim()
                val requestedRuntimeId = request.arguments["runtimeId"].orEmpty().trim()
                val agentEntity = runCatching { repository.getAgentById(request.agentId) }.getOrNull()
                val effectiveRuntimeId = agentEntity?.runtimeId?.takeIf { it.isNotBlank() }
                    ?: requestedRuntimeId.ifBlank { "rt_antigravity_cli" }
                val requestedEndpointId = request.arguments["customEndpointId"]?.trim().orEmpty()
                    .ifBlank { agentEntity?.customEndpointId?.trim().orEmpty() }
                val useCustomApi = effectiveRuntimeId == "rt_custom_api" || requestedEndpointId.isNotBlank()

                val files = workspaceFileManager.listFiles(workspaceRootPath, "").getOrDefault(emptyList())
                val fileNames = files.take(25).joinToString(", ") {
                    if (it.isDirectory) "${it.relativePath}/" else it.relativePath
                }
                val lowerPrompt = rawPrompt.lowercase()
                val wantsProjectFiles = lowerPrompt.contains("readme") ||
                    lowerPrompt.contains("project") ||
                    lowerPrompt.contains("workspace") ||
                    lowerPrompt.contains("file") ||
                    lowerPrompt.contains("baca") ||
                    lowerPrompt.contains("analisis") ||
                    lowerPrompt.contains("kode") ||
                    lowerPrompt.contains("code")
                val matchedFilesContent = files
                    .filter { node ->
                        !node.isDirectory && (
                            rawPrompt.contains(node.name, ignoreCase = true) ||
                                (wantsProjectFiles && node.name.equals("README.md", ignoreCase = true))
                            )
                    }
                    .take(2)
                    .mapNotNull { node ->
                        workspaceFileManager.readFile(workspaceRootPath, node.relativePath).getOrNull()?.let { content ->
                            "--- File: ${node.relativePath} ---\n${content.take(2500)}"
                        }
                    }
                    .joinToString("\n\n")

                val contextualPrompt = buildString {
                    if (wantsProjectFiles || matchedFilesContent.isNotBlank()) {
                        appendLine("[Workspace Files: ${fileNames.ifBlank { "empty" }}]")
                        if (matchedFilesContent.isNotBlank()) {
                            appendLine(matchedFilesContent)
                        }
                        appendLine()
                    }
                    append(rawPrompt)
                }

                val explicitSystemPrompt = request.arguments["systemPrompt"].orEmpty().trim()
                val effectiveSystemPrompt = explicitSystemPrompt.ifBlank {
                    buildString {
                        val roleLabel = agentEntity?.role ?: request.arguments["agentRole"] ?: "AGENT"
                        appendLine("You are ${request.agentName} (role: $roleLabel) in Nexa Agent Hub.")
                        agentEntity?.instructions?.takeIf { it.isNotBlank() }?.let {
                            appendLine("Role Instructions: $it")
                        }
                        append("Workspace Directory: $workspaceRootPath")
                    }
                }
                val historyJson = request.arguments["conversationContext"].orEmpty().trim()
                val historyMessages = if (historyJson.isNotBlank()) {
                    runCatching { apiChatListAdapter.fromJson(historyJson) }.getOrNull().orEmpty()
                } else {
                    emptyList()
                }

                val rawModelCandidate = request.arguments["model"]?.trim().orEmpty()
                    .ifBlank { agentEntity?.modelLabel?.trim().orEmpty() }
                val configuredModel = rawModelCandidate.takeIf { candidate ->
                    candidate.isNotBlank() &&
                        !candidate.contains(" ") &&
                        !candidate.contains("(") &&
                        !candidate.equals("default", ignoreCase = true) &&
                        !candidate.equals("auto", ignoreCase = true) &&
                        !candidate.equals("Runtime default", ignoreCase = true)
                }.orEmpty()

                if (useCustomApi) {
                    val endpoint = if (requestedEndpointId.isNotBlank()) {
                        repository.getCustomEndpointById(requestedEndpointId)
                    } else {
                        repository.getDefaultCustomEndpoint()
                    }
                    if (endpoint == null || !endpoint.enabled) {
                        ToolCallResult(
                            toolCallId = request.toolCallId,
                            toolId = request.toolId,
                            status = ToolCallStatus.FAILED,
                            humanReadableSummary = "Custom HTTP API endpoint belum dikonfigurasi atau nonaktif untuk '${request.agentName}'. Buka Settings -> Custom AI Endpoints untuk menambahkan endpoint & API Key.",
                            errorCode = "CUSTOM_ENDPOINT_NOT_CONFIGURED",
                            durationMs = System.currentTimeMillis() - started,
                            verificationResult = VerificationResult(false, "No enabled CustomEndpointEntity configured")
                        )
                    } else {
                        val apiKey = secretManager.getSecret(secretManager.endpointSecretKey(endpoint.id))
                        val apiRes = customApiClient.sendChatCompletion(
                            endpoint = endpoint,
                            apiKey = apiKey,
                            systemPrompt = effectiveSystemPrompt,
                            historyMessages = historyMessages,
                            userPrompt = contextualPrompt,
                            overrideModel = configuredModel.ifBlank { null }
                        )
                        if (apiRes.isSuccess) {
                            val completion = apiRes.getOrThrow()
                            val runtimeBadge = "${endpoint.name} · ${completion.modelUsed}"
                            ToolCallResult(
                                toolCallId = request.toolCallId,
                                toolId = request.toolId,
                                status = ToolCallStatus.SUCCEEDED,
                                structuredOutput = buildMap {
                                    put("aiResponse", completion.content)
                                    put("runtimeUsed", runtimeBadge)
                                    put("environment", "HTTP API (${endpoint.providerFormat})")
                                    put("endpointId", endpoint.id)
                                    put("modelUsed", completion.modelUsed)
                                    put("terminalSessionId", "api_${endpoint.id.takeLast(6)}")
                                    if (completion.usageSummary.isNotBlank()) {
                                        put("usage", completion.usageSummary)
                                    }
                                },
                                humanReadableSummary = completion.content,
                                exitCode = 0,
                                durationMs = completion.latencyMs,
                                verificationResult = VerificationResult(
                                    true,
                                    "Executed via $runtimeBadge (${completion.latencyMs}ms${if (completion.usageSummary.isNotBlank()) " · ${completion.usageSummary}" else ""})"
                                )
                            )
                        } else {
                            val errMsg = apiRes.exceptionOrNull()?.message ?: "Custom API request failed"
                            ToolCallResult(
                                toolCallId = request.toolCallId,
                                toolId = request.toolId,
                                status = ToolCallStatus.FAILED,
                                structuredOutput = mapOf(
                                    "runtimeUsed" to endpoint.name,
                                    "environment" to "HTTP API (${endpoint.providerFormat})",
                                    "error" to errMsg
                                ),
                                humanReadableSummary = errMsg,
                                exitCode = -1,
                                durationMs = System.currentTimeMillis() - started,
                                errorCode = "CUSTOM_API_CALL_FAILED",
                                diagnostics = errMsg,
                                verificationResult = VerificationResult(false, errMsg)
                            )
                        }
                    }
                } else {
                    val health = termuxBridgeClient.lastHealthSnapshot?.takeIf { it.connected }
                        ?: termuxBridgeClient.probeHealth(bridgePort)

                    if (!health.connected) {
                        ToolCallResult(
                            toolCallId = request.toolCallId,
                            toolId = request.toolId,
                            status = ToolCallStatus.FAILED,
                            humanReadableSummary = "Termux Loopback Bridge belum aktif di 127.0.0.1:$bridgePort. Jalankan `bash ~/.nexa-bridge/start.sh` di Termux, atau pilih runtime Custom HTTP API di Teams/Chat.",
                            errorCode = "BRIDGE_OFFLINE",
                            durationMs = System.currentTimeMillis() - started,
                            verificationResult = VerificationResult(false, "Termux bridge offline on 127.0.0.1:$bridgePort")
                        )
                    } else {
                        val cliPromptWithSystemAndHistory = buildString {
                            if (effectiveSystemPrompt.isNotBlank()) {
                                appendLine("[SYSTEM INSTRUCTIONS]")
                                appendLine(effectiveSystemPrompt.take(5000))
                                appendLine()
                            }
                            if (historyMessages.isNotEmpty()) {
                                appendLine("[RECENT CONVERSATION HISTORY]")
                                historyMessages.takeLast(6).forEach { msg ->
                                    appendLine("${msg.role.uppercase()}: ${msg.content.take(500)}")
                                }
                                appendLine()
                            }
                            appendLine("[CURRENT TASK / USER MESSAGE]")
                            append(contextualPrompt)
                        }

                        val isOpenCode = effectiveRuntimeId.contains("opencode", ignoreCase = true)
                        val agyMode = when (effectiveRuntimeId) {
                            "rt_antigravity_agyd" -> "agyd"
                            "rt_antigravity_debian" -> "debian"
                            "rt_antigravity_termux" -> "termux"
                            else -> "auto"
                        }
                        val chosenRuntime = when {
                            isOpenCode -> "opencode (debian)"
                            agyMode == "agyd" -> "agyd"
                            agyMode == "debian" -> "agy (debian)"
                            agyMode == "termux" -> "agy (termux)"
                            else -> "agyd / agy"
                        } + if (configuredModel.isNotBlank()) " · $configuredModel" else ""

                        val ansiRegex = Regex("\u001B\\[[;?0-9]*[a-zA-Z]")
                        val cleanAgentSlug = request.agentId.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(12).ifBlank { "agent" }
                        val agentTermSessionId = "term_${cleanAgentSlug}_${request.toolCallId.takeLast(6)}"

                        val runtimeEntity = runCatching { repository.getRuntimeById(effectiveRuntimeId) }.getOrNull()
                        val customAcpScript = request.arguments["customAcpScript"]?.trim()?.takeIf { it.isNotBlank() }
                            ?: agentEntity?.customAcpScript?.trim()?.takeIf { it.isNotBlank() }
                            ?: runtimeEntity?.customAcpScript?.trim()?.takeIf { it.isNotBlank() }

                        val runnerScript = if (customAcpScript != null) {
                            AcpProtocolScriptTemplates.buildExecutableRunnerScript(customAcpScript)
                        } else if (isOpenCode) {
                            // OpenCode: wajib dijalankan di dalam distro debian dengan command opencode non-interaktif
                            """
                            PROMPT="${'$'}1"
                            TARGET_DIR="${'$'}2"
                            MODEL="${'$'}4"
                            if ! command -v proot-distro >/dev/null 2>&1; then
                              echo "proot-distro tidak ditemukan di Termux. OpenCode wajib dijalankan di dalam distro debian." >&2
                              exit 127
                            fi
                            export CI=true TERM=dumb NO_COLOR=1
                            run_with_timeout() {
                              if command -v timeout >/dev/null 2>&1; then
                                timeout -k 5 60s "${'$'}@"
                              else
                                "${'$'}@"
                              fi
                            }
                            run_with_timeout proot-distro login debian --shared-tmp -- bash -c '
                              PROMPT="${'$'}1"
                              TARGET_DIR="${'$'}2"
                              MODEL="${'$'}3"
                              export CI=true TERM=dumb NO_COLOR=1
                              if [ -n "${'$'}TARGET_DIR" ] && [ -d "${'$'}TARGET_DIR" ]; then
                                cd "${'$'}TARGET_DIR" 2>/dev/null || true
                              fi
                              export PATH="/root/.opencode/bin:/root/.local/bin:/root/.bun/bin:/root/.npm-global/bin:/root/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin:${'$'}PATH"
                              for EXTRA_D in /root/.nvm/versions/node/*/bin /home/*/.opencode/bin /home/*/.local/bin /home/*/.bun/bin; do
                                [ -d "${'$'}EXTRA_D" ] && PATH="${'$'}EXTRA_D:${'$'}PATH"
                              done
                              if ! command -v opencode >/dev/null 2>&1; then
                                echo "opencode tidak ditemukan di dalam proot-distro debian." >&2
                                exit 127
                              fi
                              if [ -n "${'$'}MODEL" ]; then
                                opencode run -m "${'$'}MODEL" "${'$'}PROMPT" </dev/null
                                RC=${'$'}?
                                if [ ${'$'}RC -ne 0 ]; then
                                  opencode -m "${'$'}MODEL" -p "${'$'}PROMPT" </dev/null
                                  RC=${'$'}?
                                fi
                              else
                                opencode run "${'$'}PROMPT" </dev/null
                                RC=${'$'}?
                                if [ ${'$'}RC -ne 0 ]; then
                                  opencode -p "${'$'}PROMPT" </dev/null
                                  RC=${'$'}?
                                fi
                              fi
                              exit ${'$'}RC
                            ' nexa-opencode "${'$'}PROMPT" "${'$'}TARGET_DIR" "${'$'}MODEL" </dev/null
                            exit ${'$'}?
                            """.trimIndent()
                        } else {
                            // Antigravity: PENTING! Script `agyd` milik user hanya berisi `proot-distro login debian -- agy`
                            // untuk membuka TUI interaktif tanpa meneruskan argumen `-p "$PROMPT"`.
                            // Jika `agyd` dipanggil langsung di background, `agy` akan masuk mode TUI dan menunggu stdin selamanya (loading terus).
                            // Karena itu, untuk mode `agyd` maupun `debian`, kita langsung mengeksekusi `agy -p "$PROMPT" </dev/null`
                            // di dalam `proot-distro login debian` secara non-interaktif dengan timeout tegas.
                            """
                            PROMPT="${'$'}1"
                            TARGET_DIR="${'$'}2"
                            MODE="${'$'}3"
                            MODEL="${'$'}4"
                            export CI=true TERM=dumb NO_COLOR=1
                            if [ -n "${'$'}TARGET_DIR" ] && [ -d "${'$'}TARGET_DIR" ]; then
                              cd "${'$'}TARGET_DIR" 2>/dev/null || true
                            fi
                            export PATH="${'$'}HOME/.local/bin:${'$'}HOME/bin:${'$'}HOME/.antigravity/bin:${'$'}HOME/.agy/bin:/data/data/com.termux/files/usr/bin:${'$'}PATH"

                            run_with_timeout() {
                              if command -v timeout >/dev/null 2>&1; then
                                timeout -k 5 60s "${'$'}@"
                              else
                                "${'$'}@"
                              fi
                            }

                            # Eksekusi non-interaktif `agy -p` di dalam proot-distro debian (digunakan untuk mode `agyd` & `debian`)
                            run_agy_debian() {
                              command -v proot-distro >/dev/null 2>&1 || return 127
                              DISTRO_NAME="debian"
                              AGYD_BIN=$(command -v agyd 2>/dev/null || true)
                              if [ -z "${'$'}AGYD_BIN" ]; then
                                for CAND in "${'$'}HOME/agyd" "${'$'}HOME/bin/agyd" "${'$'}HOME/.local/bin/agyd" "/data/data/com.termux/files/usr/bin/agyd"; do
                                  if [ -f "${'$'}CAND" ]; then AGYD_BIN="${'$'}CAND"; break; fi
                                done
                              fi
                              if [ -n "${'$'}AGYD_BIN" ] && grep -qi 'ubuntu' "${'$'}AGYD_BIN" 2>/dev/null; then
                                DISTRO_NAME="ubuntu"
                              fi
                              OUT=$(run_with_timeout proot-distro login "${'$'}DISTRO_NAME" --shared-tmp -- bash -c '
                                PROMPT="${'$'}1"
                                TARGET_DIR="${'$'}2"
                                MODEL="${'$'}3"
                                export CI=true TERM=dumb NO_COLOR=1
                                if [ -n "${'$'}TARGET_DIR" ] && [ -d "${'$'}TARGET_DIR" ]; then
                                  cd "${'$'}TARGET_DIR" 2>/dev/null || true
                                fi
                                CLEAN_PATH="/root/.antigravity/bin:/root/.agy/bin:/root/.local/bin:/root/bin:/usr/local/sbin:/usr/local/bin:/usr/sbin:/usr/bin:/sbin:/bin"
                                for EXTRA_D in /root/.nvm/versions/node/*/bin /root/.bun/bin /root/.npm-global/bin /home/*/.antigravity/bin /home/*/.agy/bin /home/*/.local/bin; do
                                  [ -d "${'$'}EXTRA_D" ] && CLEAN_PATH="${'$'}EXTRA_D:${'$'}CLEAN_PATH"
                                done
                                export PATH="${'$'}CLEAN_PATH"
                                AGY_BIN=$(command -v agy 2>/dev/null || true)
                                [ -n "${'$'}AGY_BIN" ] || exit 127
                                if [ -n "${'$'}MODEL" ]; then
                                  "${'$'}AGY_BIN" -m "${'$'}MODEL" -p "${'$'}PROMPT" </dev/null
                                else
                                  "${'$'}AGY_BIN" -p "${'$'}PROMPT" </dev/null
                                fi
                              ' nexa-agy-debian "${'$'}PROMPT" "${'$'}TARGET_DIR" "${'$'}MODEL" </dev/null 2>&1)
                              RC=${'$'}?
                              if printf "%s" "${'$'}OUT" | grep -q "agy-termux"; then
                                return 1
                              fi
                              if [ -n "${'$'}OUT" ]; then
                                printf "%s\n" "${'$'}OUT"
                              fi
                              return ${'$'}RC
                            }

                            # Eksekusi `agy -p` langsung di Termux Native (di luar PRoot)
                            run_agy_termux() {
                              HOST_AGY=$(command -v agy 2>/dev/null || true)
                              [ -n "${'$'}HOST_AGY" ] || return 127
                              if grep -q "proot-distro" "${'$'}HOST_AGY" 2>/dev/null && ! grep -qE '\${'$'}@|\${'$'}\*|\${'$'}1' "${'$'}HOST_AGY" 2>/dev/null; then
                                # Wrapper tanpa diteruskan argumen -> jalankan lewat run_agy_debian agar tidak hang
                                run_agy_debian
                                return ${'$'}?
                              fi
                              unset PROOT_TMP_DIR PROOT_ROOTFS PROOT_L2S_DIR
                              if [ -n "${'$'}MODEL" ]; then
                                run_with_timeout "${'$'}HOST_AGY" -m "${'$'}MODEL" -p "${'$'}PROMPT" </dev/null
                              else
                                run_with_timeout "${'$'}HOST_AGY" -p "${'$'}PROMPT" </dev/null
                              fi
                              return ${'$'}?
                            }

                            case "${'$'}MODE" in
                              termux)
                                run_agy_termux || run_agy_debian
                                exit ${'$'}?
                                ;;
                              *)
                                run_agy_debian || run_agy_termux
                                exit ${'$'}?
                                ;;
                            esac
                            """.trimIndent()
                        }

                        val effectiveRuntimeBadge = if (customAcpScript != null) {
                            "$chosenRuntime (Custom ACP)"
                        } else {
                            chosenRuntime
                        }

                        val lastExec = termuxBridgeClient.executeCommand(
                            port = bridgePort,
                            args = listOf(
                                "sh",
                                "-c",
                                runnerScript,
                                "nexa-ai",
                                cliPromptWithSystemAndHistory,
                                workspaceRootPath,
                                agyMode,
                                configuredModel,
                                request.agentName
                            ),
                            workingDir = workspaceRootPath,
                            timeoutSec = 70,
                            linuxMode = linuxMode,
                            agentId = request.agentId,
                            agentName = request.agentName,
                            terminalSessionId = agentTermSessionId
                        )

                        val cleanOut = lastExec.stdout.replace(ansiRegex, "").trim()
                        val cleanErr = lastExec.stderr.replace(ansiRegex, "").trim()
                        val runtimeProbe = if (isOpenCode) health.opencode else health.agy
                        val envUsed = runtimeProbe.distro?.takeIf { it.isNotBlank() } ?: linuxMode.label

                        if (lastExec.success || (cleanOut.isNotBlank() && !cleanOut.contains("[agy-termux] This standalone port"))) {
                            val replyText = cleanOut.ifBlank { cleanErr.ifBlank { "Perintah selesai dieksekusi oleh $effectiveRuntimeBadge." } }
                            ToolCallResult(
                                toolCallId = request.toolCallId,
                                toolId = request.toolId,
                                status = ToolCallStatus.SUCCEEDED,
                                structuredOutput = mapOf(
                                    "aiResponse" to replyText,
                                    "runtimeUsed" to effectiveRuntimeBadge,
                                    "environment" to envUsed,
                                    "terminalSessionId" to lastExec.terminalSessionId
                                ),
                                humanReadableSummary = replyText,
                                exitCode = lastExec.exitCode,
                                durationMs = lastExec.durationMs,
                                verificationResult = VerificationResult(true, "Executed via $effectiveRuntimeBadge ($envUsed · session ${lastExec.terminalSessionId})")
                            )
                        } else {
                            val combinedErr = listOf(cleanOut, cleanErr).filter { it.isNotBlank() }.joinToString("\n")
                            val diagnosticMsg = buildString {
                                append("Gagal menjalankan AI CLI `$effectiveRuntimeBadge` di $envUsed [Sesi ${lastExec.terminalSessionId}] (exit ${lastExec.exitCode}). ")
                                if (combinedErr.isNotBlank()) {
                                    append("\nOutput CLI: ${combinedErr.take(500)}")
                                } else if (isOpenCode) {
                                    append("Pastikan `opencode` sudah terpasang dan dikonfigurasi di Termux atau `proot-distro login debian`.")
                                } else {
                                    append("Pastikan `agyd` atau `agy` sudah terpasang dan sudah login di `proot-distro login debian` atau Termux.")
                                }
                            }
                            ToolCallResult(
                                toolCallId = request.toolCallId,
                                toolId = request.toolId,
                                status = ToolCallStatus.FAILED,
                                structuredOutput = mapOf(
                                    "runtimeUsed" to effectiveRuntimeBadge,
                                    "environment" to envUsed,
                                    "stderr" to combinedErr,
                                    "terminalSessionId" to lastExec.terminalSessionId
                                ),
                                humanReadableSummary = diagnosticMsg,
                                exitCode = lastExec.exitCode,
                                durationMs = lastExec.durationMs,
                                errorCode = "AI_CLI_EXEC_FAILED",
                                diagnostics = combinedErr,
                                verificationResult = VerificationResult(false, "CLI exited with ${lastExec.exitCode} in ${lastExec.terminalSessionId}")
                            )
                        }
                    }
                }
            }

            "device.get_basic_info" -> {
                val abis = Build.SUPPORTED_ABIS?.joinToString(", ") ?: "unknown"
                val info = mapOf(
                    "sdkInt" to Build.VERSION.SDK_INT.toString(),
                    "release" to Build.VERSION.RELEASE,
                    "manufacturer" to Build.MANUFACTURER,
                    "model" to Build.MODEL,
                    "abis" to abis
                )
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.SUCCEEDED,
                    structuredOutput = info,
                    humanReadableSummary = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}), ${Build.MANUFACTURER} ${Build.MODEL}, ABIs: $abis",
                    durationMs = System.currentTimeMillis() - started,
                    verificationResult = VerificationResult(true, "Verified via android.os.Build")
                )
            }

            "device.get_battery_status" -> {
                val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
                val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
                val pct = if (level >= 0 && scale > 0) (level * 100 / scale) else -1
                val statusInt = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
                val charging = statusInt == BatteryManager.BATTERY_STATUS_CHARGING || statusInt == BatteryManager.BATTERY_STATUS_FULL
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.SUCCEEDED,
                    structuredOutput = mapOf("batteryPercent" to pct.toString(), "charging" to charging.toString()),
                    humanReadableSummary = if (pct >= 0) "Battery at $pct% (${if (charging) "charging" else "on battery"})." else "Battery telemetry unavailable.",
                    durationMs = System.currentTimeMillis() - started,
                    verificationResult = VerificationResult(pct >= 0, "Read live Android battery broadcast")
                )
            }

            "device.get_runtime_capabilities" -> {
                val termux = termuxDetector.inspect()
                val health = termuxBridgeClient.probeHealth(bridgePort)
                val a11y = NexaAccessibilityService.state.value
                val capture = ScreenCaptureController.state.value
                val summary = buildString {
                    append("Termux: ${if (termux.isTermuxInstalled) "installed (${termux.termuxVersionName})" else "not installed"}; ")
                    append("Bridge: ${if (health.connected) "connected on 127.0.0.1:$bridgePort" else "offline"}; ")
                    append("Accessibility: ${if (a11y.serviceConnected && !a11y.paused) "active" else if (a11y.serviceConnected) "paused" else "disabled"}; ")
                    append("Screen capture: ${if (capture.sessionActive) "active" else "idle"}.")
                }
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.SUCCEEDED,
                    structuredOutput = mapOf(
                        "termuxInstalled" to termux.isTermuxInstalled.toString(),
                        "bridgeConnected" to health.connected.toString(),
                        "accessibilityConnected" to a11y.serviceConnected.toString(),
                        "accessibilityPaused" to a11y.paused.toString(),
                        "screenCaptureActive" to capture.sessionActive.toString()
                    ),
                    humanReadableSummary = summary,
                    durationMs = System.currentTimeMillis() - started,
                    verificationResult = VerificationResult(true, "Live capability probe completed")
                )
            }

            "workspace.list_files" -> {
                val sub = request.arguments["path"].orEmpty()
                val res = workspaceFileManager.listFiles(workspaceRootPath, sub)
                if (res.isSuccess) {
                    val files = res.getOrThrow()
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf(
                            "count" to files.size.toString(),
                            "files" to files.joinToString("\n") { if (it.isDirectory) "${it.relativePath}/" else it.relativePath }
                        ),
                        humanReadableSummary = "Listed ${files.size} item(s) inside workspace.",
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Canonical path confinement verified")
                    )
                } else {
                    failedResult(request, started, "WORKSPACE_LIST_ERROR", res.exceptionOrNull()?.message ?: "Unable to list files")
                }
            }

            "workspace.read_file" -> {
                val path = request.arguments["path"].orEmpty()
                val res = workspaceFileManager.readFile(workspaceRootPath, path)
                if (res.isSuccess) {
                    val text = res.getOrThrow()
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf("path" to path, "bytes" to text.length.toString(), "content" to text.take(8_000)),
                        humanReadableSummary = "Read '$path' (${text.length} chars).",
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "File read inside approved workspace root")
                    )
                } else {
                    failedResult(request, started, "WORKSPACE_READ_ERROR", res.exceptionOrNull()?.message ?: "Read failed")
                }
            }

            "workspace.edit_file" -> {
                val path = request.arguments["path"].orEmpty()
                val content = request.arguments["content"].orEmpty()
                val res = workspaceFileManager.writeFile(workspaceRootPath, path, content)
                if (res.isSuccess) {
                    val file = res.getOrThrow()
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf("path" to path, "bytesWritten" to file.length().toString()),
                        humanReadableSummary = "Updated '$path' (${file.length()} bytes).",
                        artifacts = listOf(file.canonicalPath),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(file.exists(), "Verified file exists on disk after write")
                    )
                } else {
                    failedResult(request, started, "WORKSPACE_WRITE_ERROR", res.exceptionOrNull()?.message ?: "Write failed")
                }
            }

            "workspace.delete_file" -> {
                val path = request.arguments["path"].orEmpty()
                val res = workspaceFileManager.deleteFile(workspaceRootPath, path)
                if (res.isSuccess && res.getOrDefault(false)) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf("deletedPath" to path),
                        humanReadableSummary = "Deleted '$path' after explicit Tier 3 user approval.",
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Verified removal on disk")
                    )
                } else {
                    failedResult(request, started, "WORKSPACE_DELETE_ERROR", res.exceptionOrNull()?.message ?: "Delete failed")
                }
            }

            "git.get_status" -> {
                val exec = termuxBridgeClient.executeCommand(bridgePort, listOf("git", "status", "--short", "--branch"), workspaceRootPath, linuxMode = linuxMode)
                if (exec.success) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf("stdout" to exec.stdout, "stderr" to exec.stderr),
                        humanReadableSummary = exec.stdout.ifBlank { "Working tree clean." },
                        exitCode = exec.exitCode,
                        durationMs = exec.durationMs,
                        verificationResult = VerificationResult(true, "Verified via git status exit code 0")
                    )
                } else {
                    val hasGitDir = File(workspaceRootPath, ".git").exists()
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.FAILED,
                        structuredOutput = mapOf("hasGitDir" to hasGitDir.toString(), "stderr" to exec.stderr),
                        humanReadableSummary = exec.stderr.ifBlank { "Git status unavailable (Termux bridge offline or not a Git repo)." },
                        exitCode = exec.exitCode,
                        durationMs = exec.durationMs,
                        errorCode = "GIT_UNAVAILABLE",
                        verificationResult = VerificationResult(false, "Requires running Termux bridge + git binary")
                    )
                }
            }

            "git.list_worktrees" -> {
                val exec = termuxBridgeClient.executeCommand(bridgePort, listOf("git", "worktree", "list", "--porcelain"), workspaceRootPath, linuxMode = linuxMode)
                if (exec.success) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf("stdout" to exec.stdout),
                        humanReadableSummary = exec.stdout.ifBlank { "No worktrees found." },
                        exitCode = exec.exitCode,
                        durationMs = exec.durationMs,
                        verificationResult = VerificationResult(true, "Listed active Git worktrees")
                    )
                } else {
                    failedResult(request, started, "GIT_WORKTREE_LIST_FAILED", exec.stderr.ifBlank { "Git worktree list requires Termux bridge + Git repo." })
                }
            }

            "git.create_worktree" -> {
                val safeBranch = request.arguments["branch"].orEmpty().trim().replace(Regex("[^a-zA-Z0-9._/-]"), "-")
                if (safeBranch.isBlank() || safeBranch.contains("..")) {
                    failedResult(request, started, "INVALID_BRANCH", "Invalid Git worktree branch name.")
                } else {
                    val worktreeDirName = safeBranch.replace("/", "-")
                    val targetRel = ".nexa-worktrees/$worktreeDirName"
                    val pathCheck = WorkspacePathGuard.resolveInsideWorkspace(File(workspaceRootPath), targetRel)
                    if (pathCheck !is WorkspacePathGuard.PathValidationResult.Allowed) {
                        failedResult(request, started, "PATH_DENIED", "Worktree path must remain inside workspace.")
                    } else {
                        val baseRef = request.arguments["baseRef"]?.trim()?.takeIf { it.isNotBlank() } ?: "HEAD"
                        val args = listOf("git", "worktree", "add", "-b", safeBranch, pathCheck.canonicalFile.canonicalPath, baseRef)
                        val exec = termuxBridgeClient.executeCommand(bridgePort, args, workspaceRootPath, linuxMode = linuxMode)
                        if (exec.success) {
                            ToolCallResult(
                                toolCallId = request.toolCallId,
                                toolId = request.toolId,
                                status = ToolCallStatus.SUCCEEDED,
                                structuredOutput = mapOf(
                                    "branch" to safeBranch,
                                    "worktreePath" to pathCheck.canonicalFile.canonicalPath,
                                    "stdout" to exec.stdout
                                ),
                                humanReadableSummary = "Created isolated Git worktree '$safeBranch' at $targetRel.",
                                exitCode = exec.exitCode,
                                durationMs = exec.durationMs,
                                verificationResult = VerificationResult(true, "Verified isolated worktree creation")
                            )
                        } else {
                            failedResult(request, started, "GIT_WORKTREE_CREATE_FAILED", exec.stderr.ifBlank { "Could not create Git worktree." })
                        }
                    }
                }
            }

            "git.remove_worktree" -> {
                val safeBranch = request.arguments["branch"].orEmpty().trim().replace(Regex("[^a-zA-Z0-9._/-]"), "-")
                val worktreeDirName = safeBranch.replace("/", "-")
                val targetRel = ".nexa-worktrees/$worktreeDirName"
                val pathCheck = WorkspacePathGuard.resolveInsideWorkspace(File(workspaceRootPath), targetRel)
                if (safeBranch.isBlank() || safeBranch.contains("..") || pathCheck !is WorkspacePathGuard.PathValidationResult.Allowed) {
                    failedResult(request, started, "INVALID_WORKTREE", "Invalid or out-of-workspace worktree target.")
                } else {
                    val exec = termuxBridgeClient.executeCommand(
                        bridgePort,
                        listOf("git", "worktree", "remove", pathCheck.canonicalFile.canonicalPath),
                        workspaceRootPath,
                        linuxMode = linuxMode
                    )
                    if (exec.success) {
                        ToolCallResult(
                            toolCallId = request.toolCallId,
                            toolId = request.toolId,
                            status = ToolCallStatus.SUCCEEDED,
                            structuredOutput = mapOf("removed" to targetRel, "stdout" to exec.stdout),
                            humanReadableSummary = "Removed isolated Git worktree '$targetRel'.",
                            exitCode = exec.exitCode,
                            durationMs = exec.durationMs,
                            verificationResult = VerificationResult(true, "Verified Git worktree removal")
                        )
                    } else {
                        failedResult(request, started, "GIT_WORKTREE_REMOVE_FAILED", exec.stderr.ifBlank { "Could not remove Git worktree." })
                    }
                }
            }

            "terminal.execute" -> {
                val rawArgs = (request.arguments["args"]
                    ?: request.arguments["command"]
                    ?: request.arguments["cmd"]).orEmpty()
                val rawCmdDisplay = rawArgs.replace("\u001F", " ").trim()
                val needsShellExpansion = rawCmdDisplay.any { it in setOf('$', '~', '|', '&', ';', '>', '<', '*', '"', '\'') }
                val argList = if (needsShellExpansion) {
                    val distroId = linuxMode.distroId
                    if (distroId != null) {
                        listOf("proot-distro", "login", distroId, "--shared-tmp", "--", "sh", "-c", rawCmdDisplay)
                    } else {
                        listOf("sh", "-c", rawCmdDisplay)
                    }
                } else if (rawArgs.contains("\u001F")) {
                    rawArgs.split("\u001F").filter { it.isNotBlank() }
                } else {
                    rawArgs.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                }
                val requestedCwd = request.arguments["cwd"]?.takeIf { it.isNotBlank() } ?: workspaceRootPath
                val pathCheck = WorkspacePathGuard.resolveTerminalWorkingDir(File(workspaceRootPath), requestedCwd)
                if (pathCheck is WorkspacePathGuard.PathValidationResult.Denied) {
                    failedResult(request, started, "PATH_OUTSIDE_WORKSPACE", pathCheck.reason)
                } else {
                    val safeCwd = (pathCheck as WorkspacePathGuard.PathValidationResult.Allowed).canonicalFile.path
                    val requestedTermSession = request.arguments["terminalSessionId"]
                    val exec = termuxBridgeClient.executeCommand(
                        port = bridgePort,
                        args = argList,
                        workingDir = safeCwd,
                        linuxMode = linuxMode,
                        agentId = request.agentId,
                        agentName = request.agentName,
                        terminalSessionId = requestedTermSession
                    )
                    val outTrimmed = exec.stdout.trim()
                    val errTrimmed = exec.stderr.trim()
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = if (exec.success) ToolCallStatus.SUCCEEDED else ToolCallStatus.FAILED,
                        structuredOutput = mapOf(
                            "stdout" to exec.stdout,
                            "stderr" to exec.stderr,
                            "cwd" to safeCwd,
                            "linuxEnv" to linuxMode.label,
                            "terminalSessionId" to exec.terminalSessionId
                        ),
                        humanReadableSummary = if (exec.success) {
                            buildString {
                                append("Command `$rawCmdDisplay` [${linuxMode.label} · ${exec.terminalSessionId}] exited 0 (${exec.durationMs}ms).")
                                if (outTrimmed.isNotBlank()) {
                                    append("\nOutput:\n${outTrimmed.take(1500)}")
                                }
                            }
                        } else {
                            buildString {
                                append("Command `$rawCmdDisplay` [${linuxMode.label} · ${exec.terminalSessionId}] failed (exit ${exec.exitCode}).")
                                if (errTrimmed.isNotBlank()) append("\nStderr: ${errTrimmed.take(500)}")
                                if (outTrimmed.isNotBlank()) append("\nStdout: ${outTrimmed.take(500)}")
                            }
                        },
                        exitCode = exec.exitCode,
                        durationMs = exec.durationMs,
                        errorCode = if (exec.success) null else "COMMAND_FAILED",
                        diagnostics = exec.stderr.takeIf { it.isNotBlank() },
                        verificationResult = VerificationResult(exec.success, "Exit code ${exec.exitCode} observed in session ${exec.terminalSessionId}")
                    )
                }
            }

            "app.launch" -> {
                val pkg = request.arguments["packageName"].orEmpty()
                val res = if (pkg.equals("calculator", ignoreCase = true)) {
                    intentController.launchCalculator()
                } else {
                    intentController.launchApp(pkg)
                }
                if (res.isSuccess) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf("packageName" to pkg),
                        humanReadableSummary = res.getOrThrow(),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Android accepted launch intent")
                    )
                } else {
                    failedResult(request, started, "APP_LAUNCH_FAILED", res.exceptionOrNull()?.message ?: "Launch failed")
                }
            }

            "app.open_url" -> {
                val url = request.arguments["url"].orEmpty()
                val res = intentController.openUrl(url)
                if (res.isSuccess) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf("url" to url),
                        humanReadableSummary = res.getOrThrow(),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Validated HTTP/HTTPS intent dispatched")
                    )
                } else {
                    failedResult(request, started, "URL_OPEN_FAILED", res.exceptionOrNull()?.message ?: "Failed")
                }
            }

            "screen.capture" -> {
                val artifact = ScreenCaptureController.state.value.lastArtifact
                if (artifact != null && File(artifact.filePath).exists()) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf(
                            "artifactId" to artifact.artifactId,
                            "widthPx" to artifact.widthPx.toString(),
                            "heightPx" to artifact.heightPx.toString(),
                            "captureMethod" to artifact.captureMethod
                        ),
                        humanReadableSummary = "Latest user-authorized screenshot ready (${artifact.widthPx}x${artifact.heightPx}).",
                        artifacts = listOf(artifact.filePath),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Verified PNG artifact exists on disk")
                    )
                } else {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.BLOCKED_PERMISSION,
                        humanReadableSummary = "No authorized screen capture available. Trigger MediaProjection consent in Live Device View to capture a screenshot.",
                        errorCode = "CAPTURE_CONSENT_REQUIRED",
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(false, "Android 14+ requires explicit per-session MediaProjection consent")
                    )
                }
            }

            "screen.get_accessibility_tree" -> {
                val service = NexaAccessibilityService.getActiveService()
                if (service == null) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.BLOCKED_PERMISSION,
                        humanReadableSummary = "AccessibilityService is not enabled. Enable 'Nexa Agent Hub Device Assistant' in Android Accessibility Settings first.",
                        errorCode = "ACCESSIBILITY_DISABLED",
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(false, "AccessibilityService disabled")
                    )
                } else {
                    val res = service.captureAccessibleTree()
                    if (res.isSuccess) {
                        val nodes = res.getOrThrow()
                        ToolCallResult(
                            toolCallId = request.toolCallId,
                            toolId = request.toolId,
                            status = ToolCallStatus.SUCCEEDED,
                            structuredOutput = mapOf("nodeCount" to nodes.size.toString()),
                            humanReadableSummary = "Captured ${nodes.size} accessible UI node(s) (sensitive fields masked).",
                            durationMs = System.currentTimeMillis() - started,
                            verificationResult = VerificationResult(true, "Observed real Android AccessibilityNodeInfo hierarchy")
                        )
                    } else {
                        failedResult(request, started, "ACCESSIBILITY_PAUSED_OR_BLOCKED", res.exceptionOrNull()?.message ?: "Failed")
                    }
                }
            }

            "ui.tap_node" -> {
                val service = NexaAccessibilityService.getActiveService()
                    ?: return recordAndReturn(request, blockedAccessibility(request, started), riskTier)
                val label = request.arguments["targetLabel"].orEmpty()
                val res = service.tapNodeByLabel(label)
                if (res.isSuccess) {
                    val afterTree = service.captureAccessibleTree().getOrNull()?.size ?: 0
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        humanReadableSummary = res.getOrThrow(),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Re-observed UI hierarchy ($afterTree nodes) after tap")
                    )
                } else {
                    failedResult(request, started, "UI_TAP_FAILED", res.exceptionOrNull()?.message ?: "Tap failed")
                }
            }

            "ui.scroll" -> {
                val service = NexaAccessibilityService.getActiveService()
                    ?: return recordAndReturn(request, blockedAccessibility(request, started), riskTier)
                val forward = !request.arguments["direction"].equals("backward", ignoreCase = true)
                val res = service.scrollActiveContainer(forward)
                if (res.isSuccess) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        humanReadableSummary = res.getOrThrow(),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Scroll gesture accepted by Android AccessibilityService")
                    )
                } else {
                    failedResult(request, started, "UI_SCROLL_FAILED", res.exceptionOrNull()?.message ?: "Scroll failed")
                }
            }

            "ui.press_back" -> {
                val service = NexaAccessibilityService.getActiveService()
                    ?: return recordAndReturn(request, blockedAccessibility(request, started), riskTier)
                val res = service.navigateBack()
                if (res.isSuccess) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        humanReadableSummary = res.getOrThrow(),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "GLOBAL_ACTION_BACK confirmed")
                    )
                } else {
                    failedResult(request, started, "UI_BACK_FAILED", res.exceptionOrNull()?.message ?: "Back failed")
                }
            }

            "ui.input_text" -> {
                val service = NexaAccessibilityService.getActiveService()
                    ?: return recordAndReturn(request, blockedAccessibility(request, started), riskTier)
                val label = request.arguments["targetLabel"].orEmpty()
                val text = request.arguments["text"].orEmpty()
                val res = service.inputNonSensitiveText(label, text)
                if (res.isSuccess) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        humanReadableSummary = res.getOrThrow(),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Verified non-sensitive ACTION_SET_TEXT")
                    )
                } else {
                    failedResult(request, started, "UI_INPUT_FAILED", res.exceptionOrNull()?.message ?: "Input failed")
                }
            }

            "skills.list_shared" -> {
                val sharedSkills = repository.getEnabledSharedSkills()
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.SUCCEEDED,
                    structuredOutput = mapOf(
                        "count" to sharedSkills.size.toString(),
                        "skills" to sharedSkills.joinToString("\n") { "${it.name} [${it.slug}] (${it.sourceType})" }
                    ),
                    humanReadableSummary = if (sharedSkills.isEmpty()) {
                        "No shared skills enabled yet."
                    } else {
                        "Found ${sharedSkills.size} shared skill(s) available to all agents: ${sharedSkills.joinToString(", ") { it.name }}."
                    },
                    durationMs = System.currentTimeMillis() - started,
                    verificationResult = VerificationResult(true, "Queried shared Room skill registry")
                )
            }

            "skills.read_skill" -> {
                val query = request.arguments["skillIdOrName"].orEmpty().trim()
                val allShared = repository.getEnabledSharedSkills()
                val matched = allShared.firstOrNull {
                    it.id == query || it.slug.equals(query, ignoreCase = true) || it.name.equals(query, ignoreCase = true)
                }
                if (matched != null) {
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf(
                            "skillId" to matched.id,
                            "name" to matched.name,
                            "slug" to matched.slug,
                            "localFilePath" to matched.localFilePath.orEmpty(),
                            "content" to matched.contentMarkdown.take(8_000)
                        ),
                        humanReadableSummary = "Loaded shared skill '${matched.name}' (${matched.contentMarkdown.length} chars).",
                        artifacts = listOfNotNull(matched.localFilePath),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Verified shared skill available across all agents")
                    )
                } else {
                    failedResult(request, started, "SKILL_NOT_FOUND", "No enabled shared skill matching '$query'.")
                }
            }

            "skills.download_skill" -> {
                val url = request.arguments["url"].orEmpty()
                val name = request.arguments["name"]
                val category = request.arguments["category"] ?: "Agent Downloaded"
                val dl = skillRepositoryManager.downloadAndInstallSkill(
                    rawUrl = url,
                    optionalName = name,
                    category = category,
                    installedByAgent = request.agentName,
                    sharedWithAllAgents = true
                )
                if (dl.isSuccess) {
                    val saved = dl.getOrThrow()
                    ToolCallResult(
                        toolCallId = request.toolCallId,
                        toolId = request.toolId,
                        status = ToolCallStatus.SUCCEEDED,
                        structuredOutput = mapOf(
                            "skillId" to saved.id,
                            "name" to saved.name,
                            "slug" to saved.slug,
                            "sourceUrl" to saved.sourceUrl.orEmpty(),
                            "localFilePath" to saved.localFilePath.orEmpty(),
                            "sharedWithAllAgents" to saved.sharedWithAllAgents.toString()
                        ),
                        humanReadableSummary = "Downloaded skill '${saved.name}' and shared it with all agents & teams.",
                        artifacts = listOfNotNull(saved.localFilePath),
                        durationMs = System.currentTimeMillis() - started,
                        verificationResult = VerificationResult(true, "Saved to Room + shared mirror (${saved.slug}.md)")
                    )
                } else {
                    failedResult(request, started, "SKILL_DOWNLOAD_FAILED", dl.exceptionOrNull()?.message ?: "Skill download failed")
                }
            }

            "adb.devices" -> {
                val exec = elevatedBridgeManager.probeAdbDevices(bridgePort, workspaceRootPath)
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = if (exec.success) ToolCallStatus.SUCCEEDED else ToolCallStatus.FAILED,
                    structuredOutput = mapOf("stdout" to exec.stdout, "stderr" to exec.stderr),
                    humanReadableSummary = if (exec.success) {
                        exec.stdout.trim().ifBlank { "No ADB devices attached." }
                    } else {
                        exec.stderr.ifBlank { "ADB unavailable (ensure Termux bridge is running & android-tools installed)." }
                    },
                    exitCode = exec.exitCode,
                    durationMs = exec.durationMs,
                    errorCode = if (exec.success) null else "ADB_UNAVAILABLE",
                    verificationResult = VerificationResult(exec.success, "Exit code ${exec.exitCode} via Termux ADB")
                )
            }

            "adb.shell" -> {
                val rawArgs = request.arguments["args"].orEmpty()
                val argList = if (rawArgs.contains("\u001F")) {
                    rawArgs.split("\u001F").filter { it.isNotBlank() }
                } else {
                    rawArgs.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                }
                val exec = elevatedBridgeManager.runAdbShellArgs(bridgePort, argList, workspaceRootPath)
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = if (exec.success) ToolCallStatus.SUCCEEDED else ToolCallStatus.FAILED,
                    structuredOutput = mapOf("stdout" to exec.stdout, "stderr" to exec.stderr),
                    humanReadableSummary = if (exec.success) {
                        "ADB shell `${argList.joinToString(" ")}` succeeded (${exec.durationMs}ms)."
                    } else {
                        "ADB shell failed (exit ${exec.exitCode}): ${exec.stderr.take(180)}"
                    },
                    exitCode = exec.exitCode,
                    durationMs = exec.durationMs,
                    errorCode = if (exec.success) null else "ADB_SHELL_FAILED",
                    diagnostics = exec.stderr.takeIf { it.isNotBlank() },
                    verificationResult = VerificationResult(exec.success, "Executed via Termux Wireless ADB (Tier 3 approved)")
                )
            }

            "shizuku.exec" -> {
                val rawArgs = request.arguments["args"].orEmpty()
                val argList = if (rawArgs.contains("\u001F")) {
                    rawArgs.split("\u001F").filter { it.isNotBlank() }
                } else {
                    rawArgs.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                }
                val exec = elevatedBridgeManager.runShizukuRishArgs(bridgePort, argList, workspaceRootPath)
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = if (exec.success) ToolCallStatus.SUCCEEDED else ToolCallStatus.FAILED,
                    structuredOutput = mapOf("stdout" to exec.stdout, "stderr" to exec.stderr),
                    humanReadableSummary = if (exec.success) {
                        "Shizuku rish `${argList.joinToString(" ")}` succeeded (${exec.durationMs}ms)."
                    } else {
                        "Shizuku rish failed (exit ${exec.exitCode}): ${exec.stderr.take(180)}"
                    },
                    exitCode = exec.exitCode,
                    durationMs = exec.durationMs,
                    errorCode = if (exec.success) null else "SHIZUKU_EXEC_FAILED",
                    diagnostics = exec.stderr.takeIf { it.isNotBlank() },
                    verificationResult = VerificationResult(exec.success, "Executed via Shizuku rish (Tier 3 approved)")
                )
            }

            "tools.list_external" -> {
                val externalTools = repository.getEnabledSharedExternalTools()
                ToolCallResult(
                    toolCallId = request.toolCallId,
                    toolId = request.toolId,
                    status = ToolCallStatus.SUCCEEDED,
                    structuredOutput = mapOf(
                        "count" to externalTools.size.toString(),
                        "tools" to externalTools.joinToString("\n") { tool ->
                            val state = if (tool.installedInTermux) "installed" else "not-probed"
                            "${tool.name} [${tool.slug}] -> `${tool.binaryCommand} ${tool.defaultArgs}`.trim() ($state)"
                        }
                    ),
                    humanReadableSummary = if (externalTools.isEmpty()) {
                        "No external CLI tools enabled. Add tools like Remotion or Rea under Teams -> Tools."
                    } else {
                        "Registered external CLI tools (${externalTools.size}): ${externalTools.joinToString(", ") { "${it.name} (${it.slug})" }}."
                    },
                    durationMs = System.currentTimeMillis() - started,
                    verificationResult = VerificationResult(true, "Queried Room external_tools registry")
                )
            }

            "tools.run_external" -> {
                val slug = request.arguments["toolSlug"].orEmpty().trim().lowercase()
                val tool = repository.getExternalToolBySlug(slug)
                if (tool == null || !tool.enabled) {
                    failedResult(
                        request,
                        started,
                        "EXTERNAL_TOOL_NOT_FOUND",
                        "External CLI tool '$slug' is not registered or is disabled. Add or enable it in Teams -> Tools."
                    )
                } else {
                    val binary = tool.binaryCommand.trim()
                    val extraRaw = request.arguments["args"].orEmpty().trim()
                    val combinedArgs = buildList {
                        add(binary)
                        if (extraRaw.isNotBlank()) {
                            // Keep first subcommand prefix (e.g. `remotion` for `npx remotion`) if not already supplied
                            val defaultParts = tool.defaultArgs.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
                            val userParts = extraRaw.split(Regex("\\s+")).filter { it.isNotBlank() }
                            if (defaultParts.isNotEmpty() && !defaultParts.first().startsWith("-") && userParts.firstOrNull() != defaultParts.first()) {
                                add(defaultParts.first())
                            }
                            addAll(userParts)
                        } else {
                            addAll(tool.defaultArgs.trim().split(Regex("\\s+")).filter { it.isNotBlank() })
                        }
                    }
                    val forbiddenShellMeta = Regex("[;|&`<>\\n\\r]")
                    if (binary.isBlank() || combinedArgs.any { forbiddenShellMeta.containsMatchIn(it) }) {
                        failedResult(
                            request,
                            started,
                            "UNSAFE_TOOL_ARGUMENTS",
                            "Rejected unsafe shell metacharacters in external tool arguments."
                        )
                    } else {
                        val exec = termuxBridgeClient.executeCommand(bridgePort, combinedArgs, workspaceRootPath, linuxMode = linuxMode)
                        ToolCallResult(
                            toolCallId = request.toolCallId,
                            toolId = request.toolId,
                            status = if (exec.success) ToolCallStatus.SUCCEEDED else ToolCallStatus.FAILED,
                            structuredOutput = mapOf(
                                "toolSlug" to tool.slug,
                                "command" to combinedArgs.joinToString(" "),
                                "linuxEnv" to linuxMode.label,
                                "stdout" to exec.stdout,
                                "stderr" to exec.stderr
                            ),
                            humanReadableSummary = if (exec.success) {
                                "${tool.name} (`${combinedArgs.joinToString(" ")}`) [${linuxMode.label}] exited 0 (${exec.durationMs}ms)."
                            } else {
                                "${tool.name} [${linuxMode.label}] failed (exit ${exec.exitCode}): ${exec.stderr.ifBlank { "Ensure Termux bridge is running and `${tool.installCommand}` is installed." }.take(200)}"
                            },
                            exitCode = exec.exitCode,
                            durationMs = exec.durationMs,
                            errorCode = if (exec.success) null else "EXTERNAL_TOOL_EXEC_FAILED",
                            diagnostics = exec.stderr.takeIf { it.isNotBlank() },
                            verificationResult = VerificationResult(exec.success, "Exit code ${exec.exitCode} via ${linuxMode.label}")
                        )
                    }
                }
            }

            "tools.install_external" -> {
                val rawSlug = request.arguments["toolSlug"].orEmpty().trim().lowercase()
                val safeSlug = rawSlug.replace(Regex("[^a-z0-9._-]+"), "-").trim('-')
                if (safeSlug.isBlank()) {
                    failedResult(request, started, "INVALID_TOOL_SLUG", "Tool slug must not be empty.")
                } else {
                    val existing = repository.getExternalToolBySlug(safeSlug)
                    val isProotDistro = linuxMode.distroId != null
                    val (defaultMgr, defaultPkg, defaultBin, defaultSubArgs, defaultSkillUrl) = when (safeSlug) {
                        "remotion" -> listOf("npm", "@remotion/cli", "npx", "remotion", "https://github.com/remotion-dev/skills/blob/main/skills/remotion/SKILL.md")
                        "rea" -> listOf("npm", "rea", "rea", "--help", "")
                        "ffmpeg" -> listOf(if (isProotDistro) "apt" else "pkg", "ffmpeg", "ffmpeg", "-version", "")
                        "node", "nodejs" -> listOf(if (isProotDistro) "apt" else "pkg", if (isProotDistro) "nodejs" else "nodejs-lts", "node", "--version", "")
                        "claude", "claude-code" -> listOf("npm", "@anthropic-ai/claude-code", "claude", "--version", "")
                        "codex" -> listOf("npm", "@openai/codex", "codex", "--version", "")
                        else -> listOf("npm", safeSlug, existing?.binaryCommand ?: safeSlug, existing?.defaultArgs.orEmpty(), existing?.skillUrl.orEmpty())
                    }

                    val packageManager = request.arguments["packageManager"]?.trim()?.lowercase()?.takeIf { it.isNotBlank() } ?: defaultMgr
                    val packageName = request.arguments["packageName"]?.trim()?.takeIf { it.isNotBlank() } ?: defaultPkg
                    val binaryCommand = request.arguments["binaryCommand"]?.trim()?.takeIf { it.isNotBlank() } ?: existing?.binaryCommand ?: defaultBin
                    val skillUrl = request.arguments["skillUrl"]?.trim()?.takeIf { it.isNotBlank() }
                        ?: existing?.skillUrl
                        ?: defaultSkillUrl.takeIf { it.isNotBlank() }

                    val allowedManagers = setOf("npm", "pip", "pkg", "apt")
                    val safePkgPattern = Regex("^[a-zA-Z0-9@._/+:-]{1,120}$")
                    val safeBinPattern = Regex("^[a-zA-Z0-9._-]{1,64}$")

                    if (packageManager !in allowedManagers) {
                        failedResult(request, started, "UNSUPPORTED_PACKAGE_MANAGER", "Only allowlisted package managers (npm, pip, pkg, apt) are permitted.")
                    } else if (!safePkgPattern.matches(packageName) || packageName.startsWith("-") || packageName.contains("..")) {
                        failedResult(request, started, "INVALID_PACKAGE_NAME", "Rejected invalid or unsafe package name '$packageName'.")
                    } else if (!safeBinPattern.matches(binaryCommand) || binaryCommand.startsWith("-")) {
                        failedResult(request, started, "INVALID_BINARY_NAME", "Rejected invalid binary name '$binaryCommand'.")
                    } else {
                        val installArgs = when (packageManager) {
                            "npm" -> listOf("npm", "install", "-g", packageName)
                            "pip" -> listOf("pip", "install", packageName)
                            "apt" -> listOf("apt-get", "install", "-y", packageName)
                            else -> if (isProotDistro) listOf("apt-get", "install", "-y", packageName) else listOf("pkg", "install", "-y", packageName)
                        }
                        val exec = termuxBridgeClient.executeCommand(
                            port = bridgePort,
                            args = installArgs,
                            workingDir = workspaceRootPath,
                            timeoutSec = 120,
                            linuxMode = linuxMode
                        )
                        val probe = if (exec.success) {
                            termuxBridgeClient.executeCommand(
                                port = bridgePort,
                                args = listOf("which", binaryCommand),
                                workingDir = workspaceRootPath,
                                timeoutSec = 10,
                                linuxMode = linuxMode
                            )
                        } else null
                        val detectedPath = probe?.stdout?.trim()?.takeIf { probe.success && it.isNotBlank() }

                        if (exec.success) {
                            val now = System.currentTimeMillis()
                            val savedEntity = (existing ?: ExternalToolEntity(
                                id = "ext_${UUID.randomUUID().toString().take(8)}",
                                name = safeSlug.replaceFirstChar { it.uppercase() } + " CLI",
                                slug = safeSlug,
                                category = if (packageManager == "pkg") "Termux Package" else "Agent Installed",
                                binaryCommand = binaryCommand,
                                defaultArgs = defaultSubArgs,
                                installCommand = installArgs.joinToString(" "),
                                skillUrl = skillUrl,
                                description = "Installed in Termux via `${installArgs.joinToString(" ")}` by ${request.agentName} and shared across all agents."
                            )).copy(
                                binaryCommand = binaryCommand,
                                installCommand = installArgs.joinToString(" "),
                                skillUrl = skillUrl ?: existing?.skillUrl,
                                installedInTermux = true,
                                detectedPath = detectedPath ?: existing?.detectedPath,
                                installedByAgent = request.agentName,
                                sharedWithAllAgents = true,
                                enabled = true,
                                updatedAt = now
                            )
                            repository.upsertExternalTool(savedEntity)

                            // If the tool has a linked declarative SKILL.md, also download & share it across all agents
                            val skillNote = if (!skillUrl.isNullOrBlank()) {
                                val skRes = skillRepositoryManager.downloadAndInstallSkill(
                                    rawUrl = skillUrl,
                                    optionalName = "${savedEntity.name} Skill",
                                    category = savedEntity.category,
                                    installedByAgent = request.agentName,
                                    sharedWithAllAgents = true
                                )
                                if (skRes.isSuccess) " + shared SKILL.md downloaded" else ""
                            } else ""

                            ToolCallResult(
                                toolCallId = request.toolCallId,
                                toolId = request.toolId,
                                status = ToolCallStatus.SUCCEEDED,
                                structuredOutput = mapOf(
                                    "toolSlug" to savedEntity.slug,
                                    "installCommand" to installArgs.joinToString(" "),
                                    "detectedPath" to detectedPath.orEmpty(),
                                    "installedByAgent" to request.agentName,
                                    "sharedWithAllAgents" to "true",
                                    "stdout" to exec.stdout.take(4_000)
                                ),
                                humanReadableSummary = "${request.agentName} installed '${savedEntity.name}' via `${installArgs.joinToString(" ")}` and shared it with all agents & teams$skillNote.",
                                exitCode = exec.exitCode,
                                durationMs = System.currentTimeMillis() - started,
                                verificationResult = VerificationResult(true, "Installed via Termux bridge (${detectedPath ?: "exit 0"}) & registered in shared Room catalog")
                            )
                        } else {
                            ToolCallResult(
                                toolCallId = request.toolCallId,
                                toolId = request.toolId,
                                status = ToolCallStatus.FAILED,
                                structuredOutput = mapOf(
                                    "toolSlug" to safeSlug,
                                    "installCommand" to installArgs.joinToString(" "),
                                    "stdout" to exec.stdout,
                                    "stderr" to exec.stderr
                                ),
                                humanReadableSummary = "Install failed for '$safeSlug' (`${installArgs.joinToString(" ")}`, exit ${exec.exitCode}): ${exec.stderr.ifBlank { "Ensure Termux loopback bridge is running and `$packageManager` is installed." }.take(200)}",
                                exitCode = exec.exitCode,
                                durationMs = System.currentTimeMillis() - started,
                                errorCode = "EXTERNAL_TOOL_INSTALL_FAILED",
                                diagnostics = exec.stderr.takeIf { it.isNotBlank() },
                                verificationResult = VerificationResult(false, "Termux bridge returned exit code ${exec.exitCode}")
                            )
                        }
                    }
                }
            }

            "mcp.list_tools" -> {
                val rawSlug = request.arguments["mcpSlug"].orEmpty().trim()
                val tool = repository.getExternalToolBySlug(rawSlug)
                    ?: repository.getAllExternalTools().firstOrNull {
                        it.slug.equals(rawSlug, ignoreCase = true) || it.name.equals(rawSlug, ignoreCase = true)
                    }
                val endpointUrl = tool?.endpointUrl?.takeIf { it.isNotBlank() }
                    ?: tool?.defaultArgs?.takeIf { remoteMcpClient.isAllowedMcpUrl(it) }
                if (tool == null || endpointUrl.isNullOrBlank()) {
                    failedResult(
                        request,
                        started,
                        "MCP_NOT_FOUND",
                        "Server MCP '$rawSlug' belum terpasang atau tidak memiliki URL endpoint Local/HTTPS/Tunnel."
                    )
                } else {
                    val token = secretManager.getSecret(secretManager.mcpAccessTokenKey(tool.slug))
                    val customHeaders = parseMcpHeaders(tool.installedByAgent)
                    val res = remoteMcpClient.initializeAndListTools(endpointUrl, token, customHeaders)
                    if (res.ok) {
                        val toolLines = res.tools.joinToString("\n") { t ->
                            "- `${t.name}`: ${t.description.ifBlank { "MCP tool" }} (schema: ${t.inputSchemaJson.take(200)})"
                        }.ifBlank { "(Server MCP terhubung tetapi belum mengekspos daftar tool.)" }
                        ToolCallResult(
                            toolCallId = request.toolCallId,
                            toolId = request.toolId,
                            status = ToolCallStatus.SUCCEEDED,
                            structuredOutput = mapOf(
                                "mcpSlug" to tool.slug,
                                "endpointUrl" to endpointUrl,
                                "toolCount" to res.tools.size.toString(),
                                "tools" to toolLines
                            ),
                            humanReadableSummary = "MCP '${tool.name}' ($endpointUrl) menyediakan ${res.tools.size} tool:\n$toolLines",
                            exitCode = 0,
                            durationMs = res.latencyMs,
                            verificationResult = VerificationResult(true, res.message)
                        )
                    } else {
                        failedResult(request, started, "MCP_LIST_FAILED", "${tool.name}: ${res.message}")
                    }
                }
            }

            "mcp.call_tool" -> {
                val rawSlug = request.arguments["mcpSlug"].orEmpty().trim()
                val mcpToolName = request.arguments["toolName"].orEmpty().trim()
                val argsJson = request.arguments["argumentsJson"].orEmpty().trim().ifBlank { "{}" }
                val tool = repository.getExternalToolBySlug(rawSlug)
                    ?: repository.getAllExternalTools().firstOrNull {
                        it.slug.equals(rawSlug, ignoreCase = true) || it.name.equals(rawSlug, ignoreCase = true)
                    }
                val endpointUrl = tool?.endpointUrl?.takeIf { it.isNotBlank() }
                    ?: tool?.defaultArgs?.takeIf { remoteMcpClient.isAllowedMcpUrl(it) }
                if (tool == null || endpointUrl.isNullOrBlank()) {
                    failedResult(
                        request,
                        started,
                        "MCP_NOT_FOUND",
                        "Server MCP '$rawSlug' belum terpasang atau tidak memiliki URL endpoint Local/HTTPS/Tunnel."
                    )
                } else if (mcpToolName.isBlank()) {
                    failedResult(request, started, "MCP_TOOL_NAME_EMPTY", "Parameter 'toolName' wajib diisi untuk mcp.call_tool.")
                } else {
                    val token = secretManager.getSecret(secretManager.mcpAccessTokenKey(tool.slug))
                    val customHeaders = parseMcpHeaders(tool.installedByAgent)
                    val parsedArgs = runCatching { anyMapAdapter.fromJson(argsJson) }.getOrNull().orEmpty()
                    val callRes = remoteMcpClient.callTool(
                        endpointUrl = endpointUrl,
                        bearerToken = token,
                        toolName = mcpToolName,
                        argumentsMap = parsedArgs,
                        customHeaders = customHeaders
                    )
                    if (callRes.ok) {
                        ToolCallResult(
                            toolCallId = request.toolCallId,
                            toolId = request.toolId,
                            status = ToolCallStatus.SUCCEEDED,
                            structuredOutput = mapOf(
                                "mcpSlug" to tool.slug,
                                "toolName" to mcpToolName,
                                "output" to callRes.content
                            ),
                            humanReadableSummary = callRes.content,
                            exitCode = 0,
                            durationMs = callRes.latencyMs,
                            verificationResult = VerificationResult(true, "MCP ${tool.name} -> $mcpToolName (${callRes.latencyMs}ms)")
                        )
                    } else {
                        failedResult(request, started, "MCP_CALL_FAILED", callRes.content)
                    }
                }
            }

            else -> ToolCallResult(
                toolCallId = request.toolCallId,
                toolId = request.toolId,
                status = ToolCallStatus.UNSUPPORTED,
                humanReadableSummary = "Tool '${request.toolId}' is registered but has no active adapter.",
                errorCode = "TOOL_UNSUPPORTED",
                durationMs = System.currentTimeMillis() - started,
                verificationResult = VerificationResult(false, "No adapter implemented")
            )
        }

        if (result.status == ToolCallStatus.SUCCEEDED) {
            idempotencyCache[request.idempotencyKey] = result
        }
        return recordAndReturn(request, result, riskTier)
    }

    private fun blockedAccessibility(request: ToolCallRequest, started: Long) = ToolCallResult(
        toolCallId = request.toolCallId,
        toolId = request.toolId,
        status = ToolCallStatus.BLOCKED_PERMISSION,
        humanReadableSummary = "AccessibilityService is disabled. Enable it in Device Access Center first.",
        errorCode = "ACCESSIBILITY_DISABLED",
        durationMs = System.currentTimeMillis() - started,
        verificationResult = VerificationResult(false, "Requires explicit user enablement")
    )

    private fun failedResult(request: ToolCallRequest, started: Long, code: String, message: String) = ToolCallResult(
        toolCallId = request.toolCallId,
        toolId = request.toolId,
        status = ToolCallStatus.FAILED,
        humanReadableSummary = message,
        errorCode = code,
        durationMs = System.currentTimeMillis() - started,
        verificationResult = VerificationResult(false, message)
    )

    private suspend fun recordAndReturn(
        request: ToolCallRequest,
        result: ToolCallResult,
        riskTier: RiskTier? = null
    ): ToolCallResult {
        repository.insertEvent(
            ExecutionEventEntity(
                id = "evt_${UUID.randomUUID().toString().take(8)}",
                workspaceId = request.workspaceId,
                agentId = request.agentId,
                agentName = request.agentName,
                toolCallId = request.toolCallId,
                toolId = request.toolId,
                eventType = "TOOL_${result.status.name}",
                riskTier = riskTier?.name,
                title = "${request.toolId} · ${result.status.label}",
                detail = SensitiveContentDetector.redactForLog(result.humanReadableSummary),
                exitCode = result.exitCode,
                durationMs = result.durationMs,
                status = result.status.name,
                verificationNote = result.verificationResult.summary
            )
        )
        return result
    }

    private fun parseMcpHeaders(rawConfig: String?): Map<String, String> {
        if (rawConfig.isNullOrBlank()) return emptyMap()
        val trimmed = rawConfig.trim()
        if (trimmed.startsWith("{")) {
            return runCatching { mapAdapter.fromJson(trimmed) }.getOrNull().orEmpty()
        }
        return trimmed.split(";", "\n")
            .mapNotNull { entry ->
                val idx = entry.indexOf('=').takeIf { it > 0 } ?: entry.indexOf(':').takeIf { it > 0 } ?: return@mapNotNull null
                val k = entry.substring(0, idx).trim()
                val v = entry.substring(idx + 1).trim()
                if (k.isNotBlank() && v.isNotBlank() && !v.endsWith("***")) k to v else null
            }
            .toMap()
    }
}
