package com.example.device

import com.example.core.model.AgentPermissionPreset
import com.example.core.model.CommandPermissionClass
import com.example.core.model.DeviceAccessMode
import com.example.core.model.RiskTier
import com.example.core.model.ToolCallRequest
import com.example.core.model.ToolDefinition
import com.example.core.security.SensitiveContentDetector
import com.example.core.security.WorkspacePathGuard
import java.util.concurrent.ConcurrentHashMap

sealed class PolicyDecision {
    data object AllowImmediately : PolicyDecision()
    data class RequireUserApproval(
        val effectiveTier: RiskTier,
        val reason: String,
        val allowTaskGrant: Boolean
    ) : PolicyDecision()
    data class BlockDenied(val reason: String) : PolicyDecision()
}

/**
 * Deny-by-default least-privilege policy engine.
 * - Enforces DeviceAccessMode A–D.
 * - Never auto-approves Tier 3 high-impact/destructive operations.
 * - Remembers denials per task so an agent cannot bypass a user's denial via another tool or command.
 */
class DevicePermissionPolicy {

    // Task-scoped approvals: key = "${taskId ?: workspaceId}|${toolId}"
    private val taskApprovals = ConcurrentHashMap.newKeySet<String>()

    // Permanent denial memory for active task/workspace: prevents retry bypasses
    private val deniedScopes = ConcurrentHashMap.newKeySet<String>()

    fun recordTaskApproval(scopeKey: String, tier: RiskTier) {
        if (tier.allowsTaskGrant && tier != RiskTier.TIER_3_HIGH_IMPACT) {
            taskApprovals.add(scopeKey)
        }
    }

    fun recordDenial(taskOrWorkspaceId: String, toolId: String, targetScope: String) {
        deniedScopes.add("$taskOrWorkspaceId|$toolId")
        if (targetScope.isNotBlank()) {
            deniedScopes.add("$taskOrWorkspaceId|SCOPE|$targetScope")
        }
    }

    fun clearAllGrants() {
        taskApprovals.clear()
        deniedScopes.clear()
    }

    fun evaluate(
        request: ToolCallRequest,
        definition: ToolDefinition,
        activeMode: DeviceAccessMode,
        permissionPreset: AgentPermissionPreset = AgentPermissionPreset.ASK_PERMISSION
    ): PolicyDecision {
        val taskScope = request.taskId ?: request.workspaceId

        // 1. Enforce non-bypass of prior user denial
        if (deniedScopes.contains("$taskScope|${definition.toolId}") ||
            deniedScopes.contains("$taskScope|SCOPE|${request.requestedScope}")
        ) {
            return PolicyDecision.BlockDenied(
                "Previously denied by user for this task. Retrying or bypassing a denied action is blocked."
            )
        }

        // 2. Enforce DeviceAccessMode gate (Mode A < Mode B < Mode C < Mode D)
        val effectiveMode = when (permissionPreset) {
            AgentPermissionPreset.SANDBOXED -> DeviceAccessMode.WORKSPACE_ONLY
            AgentPermissionPreset.FULL_ACCESS -> if (activeMode.ordinal < DeviceAccessMode.USER_APPROVED_AUTOMATION.ordinal) {
                DeviceAccessMode.USER_APPROVED_AUTOMATION
            } else {
                activeMode
            }
            else -> activeMode
        }
        if (effectiveMode.ordinal < definition.minimumAccessMode.ordinal) {
            return PolicyDecision.BlockDenied(
                "Tool '${definition.toolId}' requires ${definition.minimumAccessMode.code} (${definition.minimumAccessMode.label}); active mode is ${effectiveMode.code}."
            )
        }

        // 3. Block sensitive text entry / secret extraction
        if (definition.toolId == "ui.input_text") {
            val label = request.arguments["targetLabel"]
            val text = request.arguments["text"].orEmpty()
            if (SensitiveContentDetector.isSensitiveUiField(false, label, null) ||
                SensitiveContentDetector.containsPotentialSecret(text)
            ) {
                return PolicyDecision.BlockDenied(
                    "Blocked: automated entry into password, OTP, or credential fields is prohibited. Please enter sensitive values directly."
                )
            }
        }

        // 4. Elevate effective risk tier for destructive or network terminal commands
        val effectiveTier = if (definition.toolId == "terminal.execute") {
            val rawCmd = (request.arguments["args"]
                ?: request.arguments["command"]
                ?: request.arguments["cmd"]).orEmpty()
            val args = if (rawCmd.contains("\u001F")) {
                rawCmd.split("\u001F").filter { it.isNotBlank() }
            } else {
                rawCmd.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            }
            when (WorkspacePathGuard.classifyCommand(args)) {
                CommandPermissionClass.READ_ONLY -> RiskTier.TIER_0_READ_ONLY
                CommandPermissionClass.DESTRUCTIVE_SYSTEM -> RiskTier.TIER_3_HIGH_IMPACT
                CommandPermissionClass.NETWORK_CAPABLE -> RiskTier.TIER_2_STATE_CHANGE
                CommandPermissionClass.WORKSPACE_WRITE, CommandPermissionClass.BUILD_TEST -> RiskTier.TIER_2_STATE_CHANGE
            }
        } else {
            definition.riskTier
        }

        // 4B. Sandboxed preset strictly blocks Tier 3 high-impact / destructive actions
        if (permissionPreset == AgentPermissionPreset.SANDBOXED && effectiveTier == RiskTier.TIER_3_HIGH_IMPACT) {
            return PolicyDecision.BlockDenied(
                "Blocked in Sandboxed mode: '${definition.displayName}' is a Tier 3 high-impact action. Switch to Ask Permission or Full Access to request approval."
            )
        }

        // 5. Tier 3 NEVER auto-approves (even in Full Access, high-impact actions require explicit tap)
        if (effectiveTier == RiskTier.TIER_3_HIGH_IMPACT) {
            return PolicyDecision.RequireUserApproval(
                effectiveTier = RiskTier.TIER_3_HIGH_IMPACT,
                reason = "Tier 3 high-impact or destructive action requires explicit per-action approval.",
                allowTaskGrant = false
            )
        }

        // 6. Tier 0 read-only workspace/device checks allowed immediately
        if (effectiveTier == RiskTier.TIER_0_READ_ONLY) {
            return PolicyDecision.AllowImmediately
        }

        // 6B. Full Access preset auto-approves routine Tier 1 & Tier 2 workspace/CLI/navigation actions
        if (permissionPreset == AgentPermissionPreset.FULL_ACCESS) {
            return PolicyDecision.AllowImmediately
        }

        // 7. Check existing task-scoped approval for eligible Tier 1 / Tier 2 tools
        val grantKey = "$taskScope|${definition.toolId}"
        if (taskApprovals.contains(grantKey)) {
            return PolicyDecision.AllowImmediately
        }

        // 8. Mode C allows Tier 1 reversible navigation after approval; Mode D may allow Tier 1 directly
        if (effectiveTier == RiskTier.TIER_1_REVERSIBLE_NAV && effectiveMode == DeviceAccessMode.USER_APPROVED_AUTOMATION) {
            return PolicyDecision.AllowImmediately
        }

        return PolicyDecision.RequireUserApproval(
            effectiveTier = effectiveTier,
            reason = "${effectiveTier.label} action requires user confirmation.",
            allowTaskGrant = effectiveTier.allowsTaskGrant && permissionPreset != AgentPermissionPreset.SANDBOXED
        )
    }
}
