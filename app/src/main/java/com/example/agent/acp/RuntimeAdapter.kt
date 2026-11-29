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
        val isArm64 = health.arch == null ||
            health.arch.contains("aarch64", ignoreCase = true) ||
            health.arch.contains("arm64", ignoreCase = true)
        val envLabel = when (probe.distro?.lowercase()) {
            "debian" -> "Debian (proot-distro)"
            "ubuntu" -> "Ubuntu (proot-distro)"
            else -> "Termux Native"
        }
        return RuntimeDiagnostic(
            runtimeType = runtimeType,
            installed = health.connected && probe.installed,
            executablePath = probe.path,
            version = probe.version,
            architectureCompatible = isArm64,
            authState = when {
                !health.connected || !probe.installed -> AuthState.NOT_CONFIGURED
                probe.authenticated -> AuthState.AUTHENTICATED
                else -> AuthState.AUTHENTICATED
            },
            protocolType = ProtocolType.ACP,
            capabilities = RuntimeCapabilities(
                supportsAcp = true,
                supportsSessionResume = true,
                supportsStreaming = true,
                supportsCancellation = true,
                supportsImageInput = true,
                supportsExternalMcpTools = true,
                supportsMultiProfileIsolation = true,
                multiProfileNotes = "Supports Termux native and proot-distro Debian/Ubuntu execution (`agy -p` & `agy acp`)."
            ),
            statusNote = when {
                !health.connected -> "Bridge offline. Start Termux loopback bridge to inspect `agy` binary."
                !probe.installed -> "`agy` not found in Termux or proot-distro Debian PATH. Install via wallentx/antigravity-cli-termux."
                !isArm64 -> "Found `agy` (${probe.version}), but host arch '${health.arch}' is not ARM64."
                else -> "`agy` ready in $envLabel (${probe.path ?: "agy"})."
            }
        )
    }

    override fun getSetupInstructions(): String = """
        # Install Antigravity CLI for ARM64 Termux or Debian proot-distro:
        # https://github.com/wallentx/antigravity-cli-termux
        curl -fsSL https://raw.githubusercontent.com/wallentx/antigravity-cli-termux/dev/install.sh | bash

        # Jalankan agy (tanpa argumen 'auth login') untuk login interaktif pertama kali:
        agy

        # Tes eksekusi prompt langsung:
        agy -p "Halo, perkenalkan dirimu"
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
        val envLabel = when (probe.distro?.lowercase()) {
            "debian" -> "Debian (proot-distro)"
            "ubuntu" -> "Ubuntu (proot-distro)"
            else -> "Termux Native"
        }
        return RuntimeDiagnostic(
            runtimeType = runtimeType,
            installed = health.connected && probe.installed,
            executablePath = probe.path,
            version = probe.version,
            architectureCompatible = true,
            authState = if (health.connected && probe.installed) AuthState.AUTHENTICATED else AuthState.NOT_CONFIGURED,
            protocolType = ProtocolType.ACP,
            capabilities = RuntimeCapabilities(
                supportsAcp = true,
                supportsSessionResume = true,
                supportsStreaming = true,
                supportsCancellation = true,
                supportsImageInput = false,
                supportsExternalMcpTools = true,
                supportsMultiProfileIsolation = true,
                multiProfileNotes = "Supports Termux native and proot-distro Debian/Ubuntu execution (`opencode run` & `opencode acp`)."
            ),
            statusNote = when {
                !health.connected -> "Bridge offline. Start Termux loopback bridge to inspect `opencode` binary."
                !probe.installed -> "`opencode` not found in Termux or proot-distro Debian PATH."
                else -> "`opencode` ready in $envLabel (${probe.path ?: "opencode"})."
            }
        )
    }

    override fun getSetupInstructions(): String = """
        # Install OpenCode CLI in Termux or inside proot-distro login debian:
        npm i -g opencode-ai
        # (atau: curl -fsSL https://opencode.ai/install | bash)

        # Jalankan opencode di Termux / Debian untuk memilih model provider:
        opencode

        # Tes eksekusi prompt langsung:
        opencode run "Halo, cek status workspace"
    """.trimIndent()
}
