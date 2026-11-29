package com.example.core.model

enum class DeviceAccessMode(val code: String, val label: String, val description: String) {
    WORKSPACE_ONLY(
        code = "Mode A",
        label = "Workspace Only",
        description = "Approved project files and Termux commands inside workspace roots only. No other Android apps."
    ),
    DEVICE_OBSERVER(
        code = "Mode B",
        label = "Device Observer",
        description = "Adds user-consented screenshot capture and task-scoped UI tree inspection. No UI interaction."
    ),
    ASSISTED_DEVICE_CONTROL(
        code = "Mode C",
        label = "Assisted Device Control",
        description = "Adds app launch and low-risk reversible UI navigation. Asks before text entry or consequential changes."
    ),
    USER_APPROVED_AUTOMATION(
        code = "Mode D",
        label = "User-Approved Automation",
        description = "Scoped multi-step automation within selected apps. Tier 3 high-impact actions always require per-action confirmation."
    )
}

enum class AgentPermissionPreset(
    val label: String,
    val shortLabel: String,
    val summary: String,
    val alignedAccessMode: DeviceAccessMode
) {
    SANDBOXED(
        label = "Sandboxed",
        shortLabel = "Sandboxed",
        summary = "Strict workspace sandbox: read/audit freely, blocks file deletion, installs, and external app actions; confirms every write.",
        alignedAccessMode = DeviceAccessMode.WORKSPACE_ONLY
    ),
    ASK_PERMISSION(
        label = "Ask Permission",
        shortLabel = "Ask First",
        summary = "Balanced default: agents read freely and ask your approval before edits, commands, installs, or device control.",
        alignedAccessMode = DeviceAccessMode.ASSISTED_DEVICE_CONTROL
    ),
    FULL_ACCESS(
        label = "Full Access",
        shortLabel = "Full Access",
        summary = "Fast autonomous mode: unlocks Mode D and auto-approves routine Tier 0–2 workspace, CLI & UI steps (password/OTP masking & Stop All remain active).",
        alignedAccessMode = DeviceAccessMode.USER_APPROVED_AUTOMATION
    )
}

enum class RiskTier(val tierNumber: Int, val label: String, val allowsTaskGrant: Boolean) {
    TIER_0_READ_ONLY(0, "Tier 0 · Read-Only", true),
    TIER_1_REVERSIBLE_NAV(1, "Tier 1 · Reversible Nav", true),
    TIER_2_STATE_CHANGE(2, "Tier 2 · State Change", true),
    TIER_3_HIGH_IMPACT(3, "Tier 3 · High Impact", false)
}

enum class CommandPermissionClass(val label: String) {
    READ_ONLY("Read-Only"),
    WORKSPACE_WRITE("Workspace Write"),
    BUILD_TEST("Build / Test"),
    NETWORK_CAPABLE("Network-Capable"),
    DESTRUCTIVE_SYSTEM("Destructive / System-Sensitive")
}

enum class ToolCallStatus(val label: String) {
    PENDING_APPROVAL("Pending Approval"),
    APPROVED("Approved"),
    RUNNING("Running"),
    SUCCEEDED("Succeeded"),
    FAILED("Failed"),
    DENIED("Denied"),
    CANCELLED("Cancelled"),
    UNSUPPORTED("Unsupported"),
    BLOCKED_PERMISSION("Blocked")
}

enum class ApprovalDecision(val label: String) {
    APPROVE_ONCE("Approve Once"),
    APPROVE_FOR_TASK("Approve for Task"),
    DENY("Deny"),
    STOP_AGENT("Stop Agent")
}

data class ToolDefinition(
    val toolId: String,
    val displayName: String,
    val category: String,
    val description: String,
    val riskTier: RiskTier,
    val permissionClass: CommandPermissionClass,
    val minimumAccessMode: DeviceAccessMode,
    val requiredArguments: List<String> = emptyList(),
    val optionalArguments: List<String> = emptyList(),
    val reversible: Boolean = true,
    val dataMayLeaveDevice: Boolean = false
)

data class ToolCallRequest(
    val toolCallId: String,
    val agentId: String,
    val agentName: String,
    val workspaceId: String,
    val taskId: String? = null,
    val toolId: String,
    val arguments: Map<String, String> = emptyMap(),
    val requestedScope: String,
    val reason: String,
    val timeoutMs: Long = 30_000L,
    val idempotencyKey: String = toolCallId,
    val createdAt: Long = System.currentTimeMillis()
)

data class VerificationResult(
    val verified: Boolean,
    val summary: String,
    val evidence: String = ""
)

data class ToolCallResult(
    val toolCallId: String,
    val toolId: String,
    val status: ToolCallStatus,
    val structuredOutput: Map<String, String> = emptyMap(),
    val humanReadableSummary: String,
    val artifacts: List<String> = emptyList(),
    val exitCode: Int? = null,
    val durationMs: Long = 0L,
    val errorCode: String? = null,
    val diagnostics: String? = null,
    val verificationResult: VerificationResult = VerificationResult(false, "Not verified"),
    val completedAt: Long = System.currentTimeMillis()
)

data class ScreenshotArtifact(
    val artifactId: String,
    val filePath: String,
    val widthPx: Int,
    val heightPx: Int,
    val capturedAt: Long,
    val captureMethod: String,
    val isProtectedOrPartial: Boolean = false
)

data class AccessibleNodeSnapshot(
    val nodeId: String,
    val className: String,
    val text: String?,
    val contentDescription: String?,
    val viewIdResourceName: String?,
    val clickable: Boolean,
    val scrollable: Boolean,
    val editable: Boolean,
    val isPasswordMasked: Boolean,
    val boundsDescription: String
)
