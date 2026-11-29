package com.example.orchestration

import com.example.core.model.FeasibilityMatrixItem
import com.example.core.model.FeasibilityStatus
import com.example.device.AccessibilityRuntimeState
import com.example.device.ScreenCaptureState
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxEnvironmentStatus

/**
 * Generates an honest, live Compatibility & Feasibility Matrix separating:
 * - Supported & Verified (covered by automated tests / real Android APIs)
 * - Supported (Untested on physical ARM64 Termux device)
 * - Partial / Limited
 * - Blocked by Missing Permission
 * - Unsupported
 */
object FeasibilityMatrixProvider {

    fun buildMatrix(
        termux: TermuxEnvironmentStatus,
        bridge: BridgeHealthResponse,
        accessibility: AccessibilityRuntimeState,
        capture: ScreenCaptureState
    ): List<FeasibilityMatrixItem> = listOf(
        FeasibilityMatrixItem(
            capability = "ACP JSON-RPC 2.0 Client (nd-JSON stdio)",
            area = "Protocol",
            status = FeasibilityStatus.SUPPORTED_VERIFIED,
            details = "Implements initialize, session/new, session/prompt, streaming session/update, session/request_permission, and session/cancel with strict stdout/stderr separation. Verified against mock ACP server tests.",
            fallbackStrategy = "PTY fallback explicitly flagged as limited when CLI lacks ACP."
        ),
        FeasibilityMatrixItem(
            capability = "Termux Loopback Bridge (127.0.0.1 + Keystore Bearer Auth)",
            area = "Execution",
            status = when {
                bridge.connected -> FeasibilityStatus.SUPPORTED_VERIFIED
                termux.isTermuxInstalled -> FeasibilityStatus.BLOCKED_PERMISSION
                else -> FeasibilityStatus.SUPPORTED_UNTESTED_ON_DEVICE
            },
            details = if (bridge.connected) {
                "Connected to authenticated loopback bridge on 127.0.0.1:${bridge.port} (${bridge.arch ?: "unknown arch"})."
            } else {
                termux.diagnosticsSummary
            },
            fallbackStrategy = "Local app-private workspace file tools and Android device tools remain available offline."
        ),
        FeasibilityMatrixItem(
            capability = "Antigravity CLI (`agy acp`) in Termux",
            area = "Runtime",
            status = if (bridge.connected && bridge.agy.installed) {
                FeasibilityStatus.SUPPORTED_VERIFIED
            } else {
                FeasibilityStatus.SUPPORTED_UNTESTED_ON_DEVICE
            },
            details = "Targets wallentx/antigravity-cli-termux ARM64 release. Uses official guided login inside Termux; Nexa never extracts cookies or credentials.",
            fallbackStrategy = "Install via Termux setup guide and probe via loopback bridge."
        ),
        FeasibilityMatrixItem(
            capability = "OpenCode (`opencode acp`) without Forced Login",
            area = "Runtime",
            status = if (bridge.connected && bridge.opencode.installed) {
                FeasibilityStatus.SUPPORTED_VERIFIED
            } else {
                FeasibilityStatus.SUPPORTED_UNTESTED_ON_DEVICE
            },
            details = "Configured with AuthState.NOT_REQUIRED by default. Uses OpenCode's own configured provider/local LLM without requiring a Nexa account.",
            fallbackStrategy = "Install OpenCode CLI in Termux and configure desired provider."
        ),
        FeasibilityMatrixItem(
            capability = "Multi-Account Isolation (Antigravity Profiles)",
            area = "Auth",
            status = FeasibilityStatus.UNSUPPORTED,
            details = "Marked unsupported until separate config directory / XDG isolation is verified on a real ARM64 Termux installation. Quota-evasion rotation is permanently prohibited.",
            fallbackStrategy = "Use a single authenticated runtime session per CLI until isolation is proven."
        ),
        FeasibilityMatrixItem(
            capability = "Android MediaProjection Single-Use Screen Capture",
            area = "Device Control",
            status = if (capture.lastArtifact != null) {
                FeasibilityStatus.SUPPORTED_VERIFIED
            } else {
                FeasibilityStatus.BLOCKED_PERMISSION
            },
            details = "Android 14+ compliant foreground service (`mediaProjection`), single-use consent per capture, transient cache artifact with immediate delete & Stop controls. Respects FLAG_SECURE.",
            fallbackStrategy = "User can capture on demand in Activity -> Live Device View."
        ),
        FeasibilityMatrixItem(
            capability = "Task-Scoped AccessibilityService UI Automation",
            area = "Device Control",
            status = when {
                accessibility.serviceConnected && !accessibility.paused -> FeasibilityStatus.SUPPORTED_VERIFIED
                accessibility.serviceConnected && accessibility.paused -> FeasibilityStatus.PARTIAL
                else -> FeasibilityStatus.BLOCKED_PERMISSION
            },
            details = "Disabled by default, starts paused, masks password/OTP fields, uses semantic node actions with post-action re-observation.",
            fallbackStrategy = "Enable optionally in Device Access Center after reviewing disclosure."
        ),
        FeasibilityMatrixItem(
            capability = "Multi-Agent Orchestration, DAG Dependencies & Tool Broker",
            area = "Orchestration",
            status = FeasibilityStatus.SUPPORTED_VERIFIED,
            details = "Room-backed tasks, dependency DAG, concurrency semaphore, persistent Message Bus, Risk Tier 0–3 approval gate, non-bypassable denial lock, and global Stop All.",
            fallbackStrategy = "Works seamlessly with local workspace/device tools even before Termux is installed."
        ),
        FeasibilityMatrixItem(
            capability = "Git Worktree Multi-Agent File Isolation",
            area = "Workspace",
            status = if (bridge.connected && bridge.git.installed) {
                FeasibilityStatus.SUPPORTED_VERIFIED
            } else {
                FeasibilityStatus.PARTIAL
            },
            details = "Uses Git worktrees when Termux Git is available; falls back to task serialization & workspace canonical path locks when Git is unavailable.",
            fallbackStrategy = "Task assignment locks prevent concurrent writes to the same workspace."
        ),
        FeasibilityMatrixItem(
            capability = "Liquid Glass UI with API 24–36 Fallback",
            area = "UI / Motion",
            status = FeasibilityStatus.SUPPORTED_VERIFIED,
            details = "Selective Liquid Glass on floating navigation, status pills, and modal sheets using AGSL RuntimeShader (API 33+) & RenderEffect (API 31+) with automatic high-contrast translucent Material 3 fallback and Reduced Motion toggle.",
            fallbackStrategy = "Automatic translucent Material 3 surface fallback on older GPUs or Reduced Motion."
        )
    )
}
