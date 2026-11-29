package com.example.agent.acp

import com.example.core.model.AuthState
import com.example.core.model.ProtocolType
import com.example.core.model.RuntimeCapabilities
import com.example.core.model.RuntimeDiagnostic
import com.example.core.model.RuntimeType
import com.example.execution.termux.BridgeHealthResponse

/**
 * Runtime Adapter abstraction decoupling UI and orchestration from specific CLI flags or auth workflows.
 */
interface AgentRuntimeAdapter {
    val runtimeId: String
    val runtimeType: RuntimeType
    val displayName: String
    val command: String
    val acpArguments: List<String>

    fun evaluateFromBridge(health: BridgeHealthResponse): RuntimeDiagnostic
    fun buildAcpInvocation(): List<String> = listOf(command) + acpArguments
    fun getSetupInstructions(): String
}

class AntigravityRuntimeAdapter : AgentRuntimeAdapter {
    override val runtimeId = "rt_antigravity_cli"
    override val runtimeType = RuntimeType.ANTIGRAVITY_CLI
    override val displayName = "Antigravity CLI (Termux)"
    override val command = "agy"
    override val acpArguments = listOf("acp")

    override fun evaluateFromBridge(health: BridgeHealthResponse): RuntimeDiagnostic {
        val probe = health.agy
        val isArm64 = health.arch?.contains("aarch64", ignoreCase = true) == true ||
            health.arch?.contains("arm64", ignoreCase = true) == true
        return RuntimeDiagnostic(
            runtimeType = runtimeType,
            installed = health.connected && probe.installed,
            executablePath = probe.path,
            version = probe.version,
            architectureCompatible = isArm64,
            authState = if (probe.installed) AuthState.LOGIN_REQUIRED else AuthState.NOT_CONFIGURED,
            protocolType = ProtocolType.ACP,
            capabilities = RuntimeCapabilities(
                supportsAcp = true,
                supportsSessionResume = true,
                supportsStreaming = true,
                supportsCancellation = true,
                supportsImageInput = true,
                supportsExternalMcpTools = true,
                supportsMultiProfileIsolation = false,
                multiProfileNotes = "Multi-account isolation is marked UNVERIFIED until isolated XDG/config paths are tested on target ARM64 Termux."
            ),
            statusNote = when {
                !health.connected -> "Bridge offline. Start Termux loopback bridge to inspect `agy` binary."
                !probe.installed -> "`agy` not found in Termux PATH. Install via wallentx/antigravity-cli-termux."
                !isArm64 -> "Found `agy` (${probe.version}), but host arch '${health.arch}' is not ARM64."
                else -> "`agy` ${probe.version ?: ""} ready for ACP (`agy acp`). Complete official login inside Termux if prompted."
            }
        )
    }

    override fun getSetupInstructions(): String = """
        # Install Antigravity CLI for ARM64 Termux (community Termux build)
        # Review install script before running:
        # https://github.com/wallentx/antigravity-cli-termux
        curl -fsSL https://raw.githubusercontent.com/wallentx/antigravity-cli-termux/dev/install.sh | bash

        # Authenticate using the official interactive flow in Termux:
        agy

        # Verify ACP entrypoint:
        agy acp --help
    """.trimIndent()
}

class OpenCodeRuntimeAdapter : AgentRuntimeAdapter {
    override val runtimeId = "rt_opencode"
    override val runtimeType = RuntimeType.OPENCODE
    override val displayName = "OpenCode"
    override val command = "opencode"
    override val acpArguments = listOf("acp")

    override fun evaluateFromBridge(health: BridgeHealthResponse): RuntimeDiagnostic {
        val probe = health.opencode
        return RuntimeDiagnostic(
            runtimeType = runtimeType,
            installed = health.connected && probe.installed,
            executablePath = probe.path,
            version = probe.version,
            architectureCompatible = true,
            // OpenCode never forces a Nexa-managed account profile
            authState = if (probe.installed) AuthState.NOT_REQUIRED else AuthState.NOT_CONFIGURED,
            protocolType = ProtocolType.ACP,
            capabilities = RuntimeCapabilities(
                supportsAcp = true,
                supportsSessionResume = true,
                supportsStreaming = true,
                supportsCancellation = true,
                supportsImageInput = false,
                supportsExternalMcpTools = true,
                supportsMultiProfileIsolation = false,
                multiProfileNotes = "OpenCode uses local provider configuration; separate Nexa account profiles are not required."
            ),
            statusNote = when {
                !health.connected -> "Bridge offline. OpenCode can be pre-configured without a Nexa account login."
                !probe.installed -> "`opencode` not found in Termux PATH. Install OpenCode CLI and verify `opencode acp`."
                else -> "`opencode` ${probe.version ?: ""} detected. No Nexa account required; uses configured provider."
            }
        )
    }

    override fun getSetupInstructions(): String = """
        # Install OpenCode CLI in Termux (see https://opencode.ai/docs/cli/)
        # Configure your chosen model provider or local LLM in OpenCode directly.
        # No Nexa-managed login account is required.

        # Verify ACP stdio server:
        opencode acp --help
    """.trimIndent()
}
