package com.example.device

import com.example.core.model.CommandPermissionClass
import com.example.core.model.DeviceAccessMode
import com.example.core.model.RiskTier
import com.example.core.model.ToolDefinition

/**
 * Typed, capability-based Device & Workspace Tool Registry.
 * Every agent tool call is validated against this catalog; arbitrary or unregistered tool IDs are rejected.
 */
object DeviceToolRegistry {

    val allTools: List<ToolDefinition> = listOf(
        // Real AI Runtime Invocation (Antigravity / OpenCode / Custom HTTP API)
        ToolDefinition(
            toolId = "runtime.invoke_ai_agent",
            displayName = "Invoke AI Agent (CLI / Custom API)",
            category = "AI Runtime",
            description = "Execute a prompt on an assigned AI runtime (Antigravity `agy`, OpenCode, or direct Custom HTTP API) with system prompt, workspace context, and conversation history.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("prompt"),
            optionalArguments = listOf("runtimeId", "agentRole", "model", "customEndpointId", "systemPrompt", "conversationContext"),
            reversible = true,
            dataMayLeaveDevice = false
        ),
        // Observation tools
        ToolDefinition(
            toolId = "device.get_basic_info",
            displayName = "Device Basic Info",
            category = "Observation",
            description = "Inspect Android API level, ABI architecture, and non-identifying device model.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "device.get_battery_status",
            displayName = "Battery Status",
            category = "Observation",
            description = "Read current battery level and charging state for battery-aware execution.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "device.get_runtime_capabilities",
            displayName = "Runtime Capabilities",
            category = "Observation",
            description = "Inspect Termux bridge status, Accessibility availability, and active screen-capture state.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "workspace.list_files",
            displayName = "List Workspace Files",
            category = "Workspace",
            description = "List files inside the approved workspace root directory.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            optionalArguments = listOf("path"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "workspace.read_file",
            displayName = "Read Workspace File",
            category = "Workspace",
            description = "Read UTF-8 text content from a file inside the approved workspace root.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("path"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "workspace.edit_file",
            displayName = "Edit Workspace File",
            category = "Workspace",
            description = "Write or update a file strictly inside the approved workspace root.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.WORKSPACE_WRITE,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("path", "content"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "workspace.delete_file",
            displayName = "Delete Workspace File",
            category = "Workspace",
            description = "Delete a file inside the approved workspace root. Always requires explicit per-action approval.",
            riskTier = RiskTier.TIER_3_HIGH_IMPACT,
            permissionClass = CommandPermissionClass.DESTRUCTIVE_SYSTEM,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("path"),
            reversible = false
        ),
        ToolDefinition(
            toolId = "git.get_status",
            displayName = "Git Status",
            category = "Git",
            description = "Inspect Git repository status and branch via Termux bridge.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "git.list_worktrees",
            displayName = "List Git Worktrees",
            category = "Git",
            description = "List active isolated Git worktrees for concurrent multi-agent tasks.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "git.create_worktree",
            displayName = "Create Isolated Git Worktree",
            category = "Git",
            description = "Create an isolated Git worktree branch inside .nexa-worktrees/ for multi-agent parallel work.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.WORKSPACE_WRITE,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("branch"),
            optionalArguments = listOf("baseRef"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "git.remove_worktree",
            displayName = "Remove Git Worktree",
            category = "Git",
            description = "Cleanly remove a Nexa-managed isolated Git worktree inside .nexa-worktrees/.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.WORKSPACE_WRITE,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("branch"),
            reversible = false
        ),
        ToolDefinition(
            toolId = "terminal.execute",
            displayName = "Execute Termux Command",
            category = "Terminal",
            description = "Run an argument-validated command through the authenticated Termux loopback bridge.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.BUILD_TEST,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("args"),
            optionalArguments = listOf("cwd"),
            reversible = false,
            dataMayLeaveDevice = false
        ),
        // Screen & Accessibility observation
        ToolDefinition(
            toolId = "screen.capture",
            displayName = "Capture Screen",
            category = "Device Observation",
            description = "Capture a single user-authorized screenshot via MediaProjection or AccessibilityService.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.DEVICE_OBSERVER,
            reversible = true,
            dataMayLeaveDevice = true
        ),
        ToolDefinition(
            toolId = "screen.get_accessibility_tree",
            displayName = "Inspect Accessible UI Tree",
            category = "Device Observation",
            description = "Inspect visible semantic UI nodes from the user-enabled AccessibilityService (password fields masked).",
            riskTier = RiskTier.TIER_1_REVERSIBLE_NAV,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.DEVICE_OBSERVER,
            reversible = true
        ),
        // Android Intents & UI Interaction
        ToolDefinition(
            toolId = "app.launch",
            displayName = "Launch Android App",
            category = "Device Interaction",
            description = "Launch an installed Android application via its official launcher Intent.",
            riskTier = RiskTier.TIER_1_REVERSIBLE_NAV,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.ASSISTED_DEVICE_CONTROL,
            requiredArguments = listOf("packageName"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "app.open_url",
            displayName = "Open URL",
            category = "Device Interaction",
            description = "Open an https:// or http:// URL via Android Intent.",
            riskTier = RiskTier.TIER_1_REVERSIBLE_NAV,
            permissionClass = CommandPermissionClass.NETWORK_CAPABLE,
            minimumAccessMode = DeviceAccessMode.ASSISTED_DEVICE_CONTROL,
            requiredArguments = listOf("url"),
            reversible = true,
            dataMayLeaveDevice = true
        ),
        ToolDefinition(
            toolId = "ui.tap_node",
            displayName = "Tap Accessible UI Node",
            category = "Device Interaction",
            description = "Perform semantic ACTION_CLICK on a verified accessible node label/ID.",
            riskTier = RiskTier.TIER_1_REVERSIBLE_NAV,
            permissionClass = CommandPermissionClass.WORKSPACE_WRITE,
            minimumAccessMode = DeviceAccessMode.ASSISTED_DEVICE_CONTROL,
            requiredArguments = listOf("targetLabel"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "ui.scroll",
            displayName = "Scroll Accessible Container",
            category = "Device Interaction",
            description = "Scroll the active accessible list/container forward or backward.",
            riskTier = RiskTier.TIER_1_REVERSIBLE_NAV,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.ASSISTED_DEVICE_CONTROL,
            optionalArguments = listOf("direction"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "ui.press_back",
            displayName = "Navigate Back",
            category = "Device Interaction",
            description = "Invoke Android GLOBAL_ACTION_BACK via AccessibilityService.",
            riskTier = RiskTier.TIER_1_REVERSIBLE_NAV,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.ASSISTED_DEVICE_CONTROL,
            reversible = true
        ),
        ToolDefinition(
            toolId = "ui.input_text",
            displayName = "Enter Non-Sensitive Text",
            category = "Device Interaction",
            description = "Enter non-sensitive text into a user-selected editable field. Password/OTP fields are strictly blocked.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.WORKSPACE_WRITE,
            minimumAccessMode = DeviceAccessMode.USER_APPROVED_AUTOMATION,
            requiredArguments = listOf("targetLabel", "text"),
            reversible = true
        ),
        // Shared Cross-Agent Skills & Declarative Tool Specs
        ToolDefinition(
            toolId = "skills.list_shared",
            displayName = "List Shared Agent Skills",
            category = "Shared Skills",
            description = "List all enabled shared skills available to every agent and team in Nexa.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "skills.read_skill",
            displayName = "Read Shared Skill",
            category = "Shared Skills",
            description = "Read the full declarative Markdown specification of an installed shared skill.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("skillIdOrName"),
            reversible = true
        ),
        ToolDefinition(
            toolId = "skills.download_skill",
            displayName = "Download Shared Agent Skill",
            category = "Shared Skills",
            description = "Download a declarative Markdown/JSON SKILL.md over HTTPS into Nexa's shared library so all agents can use it together.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.NETWORK_CAPABLE,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("url"),
            optionalArguments = listOf("name", "category"),
            reversible = true,
            dataMayLeaveDevice = true
        ),
        // Elevated Termux Wireless ADB & Shizuku Bridges
        ToolDefinition(
            toolId = "adb.devices",
            displayName = "List ADB Devices",
            category = "Elevated Bridge",
            description = "Inspect active Wireless ADB targets via Termux android-tools (`adb devices`).",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "adb.shell",
            displayName = "Execute ADB Shell",
            category = "Elevated Bridge",
            description = "Run an argument-validated `adb shell` command via Termux Wireless ADB. Always requires explicit Tier 3 user approval.",
            riskTier = RiskTier.TIER_3_HIGH_IMPACT,
            permissionClass = CommandPermissionClass.DESTRUCTIVE_SYSTEM,
            minimumAccessMode = DeviceAccessMode.USER_APPROVED_AUTOMATION,
            requiredArguments = listOf("args"),
            reversible = false
        ),
        ToolDefinition(
            toolId = "shizuku.exec",
            displayName = "Execute Shizuku Shell (rish)",
            category = "Elevated Bridge",
            description = "Run an argument-validated privileged command through Shizuku `rish`. Always requires explicit Tier 3 user approval.",
            riskTier = RiskTier.TIER_3_HIGH_IMPACT,
            permissionClass = CommandPermissionClass.DESTRUCTIVE_SYSTEM,
            minimumAccessMode = DeviceAccessMode.USER_APPROVED_AUTOMATION,
            requiredArguments = listOf("args"),
            reversible = false
        ),
        // User-Registered External CLI Tools (Remotion, Rea, Node/NPX, FFmpeg, custom Termux binaries)
        ToolDefinition(
            toolId = "tools.list_external",
            displayName = "List Registered External CLI Tools",
            category = "External Tools",
            description = "List all user-registered external Termux CLI tools (e.g. Remotion, Rea, FFmpeg) shared across agents.",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.READ_ONLY,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            reversible = true
        ),
        ToolDefinition(
            toolId = "tools.run_external",
            displayName = "Run External CLI Tool",
            category = "External Tools",
            description = "Execute a registered external CLI tool (e.g. remotion, rea, ffmpeg) via Termux loopback bridge with Tier 2 user approval.",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.BUILD_TEST,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("toolSlug"),
            optionalArguments = listOf("args"),
            reversible = false
        ),
        ToolDefinition(
            toolId = "tools.install_external",
            displayName = "Install & Share External CLI Tool",
            category = "External Tools",
            description = "Install a package in Termux via allowlisted pkg/npm/pip (shell=False) with explicit Tier 3 approval and share the installed tool across all agents & teams.",
            riskTier = RiskTier.TIER_3_HIGH_IMPACT,
            permissionClass = CommandPermissionClass.NETWORK_CAPABLE,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("toolSlug"),
            optionalArguments = listOf("packageManager", "packageName", "binaryCommand", "skillUrl"),
            reversible = false,
            dataMayLeaveDevice = true
        ),
        // Remote OAuth / HTTPS / Tunnel MCP Tools (Canva, GitHub, Notion, Figma, Linear, Custom Tunnel/HTTPS)
        ToolDefinition(
            toolId = "mcp.list_tools",
            displayName = "List Remote MCP Tools",
            category = "MCP OAuth",
            description = "Inspect available tools exposed by a connected OAuth, HTTPS, or Tunnel MCP server (e.g., canva-mcp, github-mcp, or custom HTTPS/tunnel MCP).",
            riskTier = RiskTier.TIER_0_READ_ONLY,
            permissionClass = CommandPermissionClass.NETWORK_CAPABLE,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("mcpSlug"),
            reversible = true,
            dataMayLeaveDevice = false
        ),
        ToolDefinition(
            toolId = "mcp.call_tool",
            displayName = "Call Remote MCP Tool",
            category = "MCP OAuth",
            description = "Invoke a specific tool on a connected OAuth, HTTPS, or Tunnel MCP server (e.g. Canva design, GitHub PR/issue, Notion page, or custom MCP endpoint).",
            riskTier = RiskTier.TIER_2_STATE_CHANGE,
            permissionClass = CommandPermissionClass.NETWORK_CAPABLE,
            minimumAccessMode = DeviceAccessMode.WORKSPACE_ONLY,
            requiredArguments = listOf("mcpSlug", "toolName"),
            optionalArguments = listOf("argumentsJson"),
            reversible = false,
            dataMayLeaveDevice = true
        )
    )

    private val byId: Map<String, ToolDefinition> = allTools.associateBy { it.toolId }

    fun find(toolId: String): ToolDefinition? = byId[toolId]

    fun validateArguments(definition: ToolDefinition, arguments: Map<String, String>): String? {
        if (definition.toolId == "terminal.execute") {
            val cmdVal = arguments["args"] ?: arguments["command"] ?: arguments["cmd"]
            if (cmdVal.isNullOrBlank()) {
                return "Missing required argument 'args' (or 'command') for tool 'terminal.execute'."
            }
            return null
        }
        for (req in definition.requiredArguments) {
            if (arguments[req].isNullOrBlank()) {
                return "Missing required argument '$req' for tool '${definition.toolId}'."
            }
        }
        return null
    }
}
