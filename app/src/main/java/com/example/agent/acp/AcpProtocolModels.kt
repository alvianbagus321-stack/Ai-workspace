package com.example.agent.acp

/**
 * Verified Agent Client Protocol (ACP) JSON-RPC 2.0 message models over nd-JSON stdio.
 * Keeps stdout reserved strictly for JSON-RPC frames and stderr for diagnostics.
 */
data class AcpInitializeResult(
    val protocolVersion: Int,
    val agentName: String,
    val agentVersion: String,
    val supportsLoadSession: Boolean,
    val supportsModelSelector: Boolean,
    val supportsImagePrompt: Boolean,
    val supportsMcpServers: Boolean
)

data class AcpSessionCreated(
    val sessionId: String
)

data class AcpPromptResult(
    val sessionId: String,
    val stopReason: String
)

sealed class AcpStreamEvent {
    data class ContentDelta(val sessionId: String, val text: String) : AcpStreamEvent()
    data class ToolActivity(
        val sessionId: String,
        val toolCallId: String,
        val title: String,
        val status: String
    ) : AcpStreamEvent()
    data class PermissionRequested(
        val rpcId: Long,
        val sessionId: String,
        val toolCallId: String,
        val title: String,
        val kind: String
    ) : AcpStreamEvent()
    data class StderrDiagnostic(val line: String) : AcpStreamEvent()
    data class ProtocolError(val message: String) : AcpStreamEvent()
    data class Disconnected(val reason: String) : AcpStreamEvent()
}
