package com.example.core.model

enum class RuntimeType(val displayName: String, val defaultBinary: String, val defaultAcpArgs: List<String>) {
    ANTIGRAVITY_CLI(
        displayName = "Antigravity CLI (Termux)",
        defaultBinary = "agy",
        defaultAcpArgs = listOf("acp")
    ),
    OPENCODE(
        displayName = "OpenCode",
        defaultBinary = "opencode",
        defaultAcpArgs = listOf("acp")
    ),
    CUSTOM_ACP(
        displayName = "Custom ACP Runtime",
        defaultBinary = "",
        defaultAcpArgs = listOf("acp")
    )
}

enum class AuthState(val label: String) {
    NOT_REQUIRED("Not required"),
    NOT_CONFIGURED("Not configured"),
    LOGIN_REQUIRED("Login required"),
    AUTHENTICATED("Authenticated"),
    EXPIRED("Reauthentication required"),
    UNKNOWN("Unable to verify")
}

enum class ProtocolType(val label: String) {
    ACP("ACP (JSON-RPC 2.0)"),
    NATIVE_API("Native Structured API"),
    PTY_FALLBACK("PTY Fallback (Limited)")
}

enum class FeasibilityStatus(val label: String) {
    SUPPORTED_VERIFIED("Supported & Tested"),
    SUPPORTED_UNTESTED_ON_DEVICE("Supported (Untested on Device)"),
    PARTIAL("Partial / Limited"),
    UNSUPPORTED("Unsupported"),
    BLOCKED_PERMISSION("Blocked by Missing Permission"),
    DENIED_BY_USER("Denied by User")
}

data class RuntimeCapabilities(
    val supportsAcp: Boolean = true,
    val supportsSessionResume: Boolean = false,
    val supportsStreaming: Boolean = true,
    val supportsCancellation: Boolean = true,
    val supportsImageInput: Boolean = false,
    val supportsExternalMcpTools: Boolean = false,
    val supportsMultiProfileIsolation: Boolean = false,
    val multiProfileNotes: String = "Unverified until isolated config directory is tested on target device",
    val supportsPermissionCallbacks: Boolean = true
)

data class RuntimeDiagnostic(
    val runtimeType: RuntimeType,
    val installed: Boolean,
    val executablePath: String?,
    val version: String?,
    val architectureCompatible: Boolean,
    val authState: AuthState,
    val protocolType: ProtocolType,
    val capabilities: RuntimeCapabilities,
    val statusNote: String
)

data class FeasibilityMatrixItem(
    val capability: String,
    val area: String,
    val status: FeasibilityStatus,
    val details: String,
    val fallbackStrategy: String
)
