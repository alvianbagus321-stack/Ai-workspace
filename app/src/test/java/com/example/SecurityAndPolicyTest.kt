package com.example

import com.example.core.model.CommandPermissionClass
import com.example.core.model.DeviceAccessMode
import com.example.core.model.LinuxEnvironmentMode
import com.example.core.model.RiskTier
import com.example.core.model.ToolCallRequest
import com.example.core.security.SensitiveContentDetector
import com.example.core.security.WorkspacePathGuard
import com.example.device.DevicePermissionPolicy
import com.example.device.DeviceToolRegistry
import com.example.device.PolicyDecision
import com.example.device.SkillRepositoryManager
import com.example.execution.termux.TermuxBridgeClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class SecurityAndPolicyTest {

    @Test
    fun `workspace path guard blocks traversal and system paths`() {
        val root = File(System.getProperty("java.io.tmpdir"), "nexa_ws_test").apply { mkdirs() }
        val inside = WorkspacePathGuard.resolveInsideWorkspace(root, "src/Main.kt")
        assertTrue(inside is WorkspacePathGuard.PathValidationResult.Allowed)

        val traversal = WorkspacePathGuard.resolveInsideWorkspace(root, "../../etc/passwd")
        assertTrue(traversal is WorkspacePathGuard.PathValidationResult.Denied)

        val absEscape = WorkspacePathGuard.resolveInsideWorkspace(root, "/system/bin/sh")
        assertTrue(absEscape is WorkspacePathGuard.PathValidationResult.Denied)
    }

    @Test
    fun `command argument validation rejects shell metacharacters and classifies destructive commands`() {
        val injected = WorkspacePathGuard.validateCommandArguments(listOf("ls;rm -rf /"))
        assertTrue(injected.isFailure)

        val safe = WorkspacePathGuard.validateCommandArguments(listOf("git", "status", "--short"))
        assertTrue(safe.isSuccess)
        assertEquals(CommandPermissionClass.READ_ONLY, WorkspacePathGuard.classifyCommand(listOf("git", "status")))
        assertEquals(CommandPermissionClass.DESTRUCTIVE_SYSTEM, WorkspacePathGuard.classifyCommand(listOf("rm", "-rf", "build")))
    }

    @Test
    fun `sensitive content detector flags passwords and redacts tokens`() {
        assertTrue(SensitiveContentDetector.isSensitiveUiField(true, "Enter value", null))
        assertTrue(SensitiveContentDetector.isSensitiveUiField(false, "One-time verification code", null))
        assertFalse(SensitiveContentDetector.isSensitiveUiField(false, "Search repositories", "search_box"))

        val redacted = SensitiveContentDetector.redactForLog("Authorization: Bearer abc123SECRETtokenXYZ")
        assertFalse(redacted.contains("abc123SECRETtokenXYZ"))
        assertTrue(redacted.contains("[REDACTED]"))
    }

    @Test
    fun `tool registry rejects unknown tool IDs and missing required arguments`() {
        assertNull(DeviceToolRegistry.find("arbitrary.invented_tool"))
        val editTool = DeviceToolRegistry.find("workspace.edit_file")!!
        val err = DeviceToolRegistry.validateArguments(editTool, mapOf("path" to "README.md"))
        assertTrue(err != null && err.contains("content"))
    }

    @Test
    fun `permission policy enforces Mode A-D, never auto-approves Tier 3, and locks denials`() {
        val policy = DevicePermissionPolicy()
        val deleteTool = DeviceToolRegistry.find("workspace.delete_file")!!
        val launchTool = DeviceToolRegistry.find("app.launch")!!

        // Mode A blocks app.launch (requires Mode C)
        val launchReq = ToolCallRequest(
            toolCallId = "tc_1",
            agentId = "a1",
            agentName = "Dev",
            workspaceId = "ws1",
            taskId = "t1",
            toolId = "app.launch",
            arguments = mapOf("packageName" to "calculator"),
            requestedScope = "calculator",
            reason = "Open calculator"
        )
        val modeADecision = policy.evaluate(launchReq, launchTool, DeviceAccessMode.WORKSPACE_ONLY)
        assertTrue(modeADecision is PolicyDecision.BlockDenied)

        // Tier 3 delete ALWAYS requires per-action approval with allowTaskGrant = false even in Mode D
        val deleteReq = ToolCallRequest(
            toolCallId = "tc_2",
            agentId = "a1",
            agentName = "Dev",
            workspaceId = "ws1",
            taskId = "t1",
            toolId = "workspace.delete_file",
            arguments = mapOf("path" to "README.md"),
            requestedScope = "README.md",
            reason = "Delete README"
        )
        val tier3Decision = policy.evaluate(deleteReq, deleteTool, DeviceAccessMode.USER_APPROVED_AUTOMATION)
        assertTrue(tier3Decision is PolicyDecision.RequireUserApproval)
        val reqApproval = tier3Decision as PolicyDecision.RequireUserApproval
        assertEquals(RiskTier.TIER_3_HIGH_IMPACT, reqApproval.effectiveTier)
        assertFalse(reqApproval.allowTaskGrant)

        // Recording a denial prevents retry for the same task
        policy.recordDenial("t1", "app.launch", "calculator")
        val retryAfterDeny = policy.evaluate(launchReq, launchTool, DeviceAccessMode.USER_APPROVED_AUTOMATION)
        assertTrue(retryAfterDeny is PolicyDecision.BlockDenied)
    }

    @Test
    fun `skill downloader blocks http, private SSRF hosts, binary DCL extensions, and normalizes GitHub URLs`() {
        assertTrue(SkillRepositoryManager.validateAndNormalizeUrl("http://example.com/SKILL.md").isFailure)
        assertTrue(SkillRepositoryManager.validateAndNormalizeUrl("https://127.0.0.1/SKILL.md").isFailure)
        assertTrue(SkillRepositoryManager.validateAndNormalizeUrl("https://localhost/SKILL.md").isFailure)
        assertTrue(SkillRepositoryManager.validateAndNormalizeUrl("https://192.168.1.10/SKILL.md").isFailure)
        assertTrue(SkillRepositoryManager.validateAndNormalizeUrl("https://169.254.169.254/latest/meta-data").isFailure)
        assertTrue(SkillRepositoryManager.validateAndNormalizeUrl("https://example.com/payload.dex").isFailure)
        assertTrue(SkillRepositoryManager.validateAndNormalizeUrl("https://example.com/plugin.apk").isFailure)

        val normalized = SkillRepositoryManager.validateAndNormalizeUrl(
            "https://github.com/pbakaus/impeccable/blob/main/SKILL.md"
        )
        assertTrue(normalized.isSuccess)
        assertEquals(
            "https://raw.githubusercontent.com/pbakaus/impeccable/main/SKILL.md",
            normalized.getOrThrow()
        )
    }

    @Test
    fun `shared skill download requires Tier 2 approval and ADB or Shizuku shell always requires Tier 3 approval`() {
        val policy = DevicePermissionPolicy()
        val downloadSkillTool = DeviceToolRegistry.find("skills.download_skill")!!
        assertEquals(RiskTier.TIER_2_STATE_CHANGE, downloadSkillTool.riskTier)
        assertTrue(downloadSkillTool.dataMayLeaveDevice)

        val dlReq = ToolCallRequest(
            toolCallId = "tc_dl_1",
            agentId = "a1",
            agentName = "Forge Developer",
            workspaceId = "ws1",
            taskId = "t2",
            toolId = "skills.download_skill",
            arguments = mapOf("url" to "https://raw.githubusercontent.com/org/repo/main/SKILL.md"),
            requestedScope = "Shared Skill Pool",
            reason = "Download shared skill"
        )
        val dlDecision = policy.evaluate(dlReq, downloadSkillTool, DeviceAccessMode.WORKSPACE_ONLY)
        assertTrue(dlDecision is PolicyDecision.RequireUserApproval)

        val adbShellTool = DeviceToolRegistry.find("adb.shell")!!
        val shizukuTool = DeviceToolRegistry.find("shizuku.exec")!!
        assertEquals(RiskTier.TIER_3_HIGH_IMPACT, adbShellTool.riskTier)
        assertEquals(RiskTier.TIER_3_HIGH_IMPACT, shizukuTool.riskTier)

        val adbReq = ToolCallRequest(
            toolCallId = "tc_adb_1",
            agentId = "a1",
            agentName = "Forge Developer",
            workspaceId = "ws1",
            taskId = "t2",
            toolId = "adb.shell",
            arguments = mapOf("args" to "pm list packages"),
            requestedScope = "ADB Shell",
            reason = "Inspect installed packages"
        )
        assertTrue(policy.evaluate(adbReq, adbShellTool, DeviceAccessMode.WORKSPACE_ONLY) is PolicyDecision.BlockDenied)
        val elevatedDecision = policy.evaluate(adbReq, adbShellTool, DeviceAccessMode.USER_APPROVED_AUTOMATION)
        assertTrue(elevatedDecision is PolicyDecision.RequireUserApproval)
        assertFalse((elevatedDecision as PolicyDecision.RequireUserApproval).allowTaskGrant)
    }

    @Test
    fun `external CLI tools list is Tier 0 read-only and run requires Tier 2 approval`() {
        val policy = DevicePermissionPolicy()
        val listTool = DeviceToolRegistry.find("tools.list_external")!!
        val runTool = DeviceToolRegistry.find("tools.run_external")!!

        assertEquals(RiskTier.TIER_0_READ_ONLY, listTool.riskTier)
        assertEquals(RiskTier.TIER_2_STATE_CHANGE, runTool.riskTier)

        val runReq = ToolCallRequest(
            toolCallId = "tc_ext_1",
            agentId = "a1",
            agentName = "Forge Developer",
            workspaceId = "ws1",
            taskId = "t3",
            toolId = "tools.run_external",
            arguments = mapOf("toolSlug" to "remotion", "args" to "--version"),
            requestedScope = "External CLI Tool: remotion",
            reason = "Verify Remotion CLI version"
        )
        val decision = policy.evaluate(runReq, runTool, DeviceAccessMode.WORKSPACE_ONLY)
        assertTrue(decision is PolicyDecision.RequireUserApproval)
        assertEquals(RiskTier.TIER_2_STATE_CHANGE, (decision as PolicyDecision.RequireUserApproval).effectiveTier)

        val installTool = DeviceToolRegistry.find("tools.install_external")!!
        assertEquals(RiskTier.TIER_3_HIGH_IMPACT, installTool.riskTier)
        assertTrue(installTool.dataMayLeaveDevice)

        val installReq = ToolCallRequest(
            toolCallId = "tc_ext_install_1",
            agentId = "a1",
            agentName = "Forge Developer",
            workspaceId = "ws1",
            taskId = "t3",
            toolId = "tools.install_external",
            arguments = mapOf("toolSlug" to "remotion"),
            requestedScope = "Install & Share Tool: remotion",
            reason = "Install Remotion CLI in Termux and share with all agents"
        )
        val installDecision = policy.evaluate(installReq, installTool, DeviceAccessMode.WORKSPACE_ONLY)
        assertTrue(installDecision is PolicyDecision.RequireUserApproval)
        val reqInstall = installDecision as PolicyDecision.RequireUserApproval
        assertEquals(RiskTier.TIER_3_HIGH_IMPACT, reqInstall.effectiveTier)
        assertFalse(reqInstall.allowTaskGrant)
    }

    @Test
    fun `proot-distro wrapper routes glibc CLIs into Debian or Ubuntu while keeping host commands unwrapped`() {
        val remotionArgs = listOf("npx", "remotion", "--version")
        val wrappedDebian = TermuxBridgeClient.wrapForLinuxEnvironment(remotionArgs, LinuxEnvironmentMode.PROOT_DEBIAN)
        assertEquals(
            listOf("proot-distro", "login", "debian", "--shared-tmp", "--", "npx", "remotion", "--version"),
            wrappedDebian
        )

        val wrappedUbuntu = TermuxBridgeClient.wrapForLinuxEnvironment(remotionArgs, LinuxEnvironmentMode.PROOT_UBUNTU)
        assertEquals(
            listOf("proot-distro", "login", "ubuntu", "--shared-tmp", "--", "npx", "remotion", "--version"),
            wrappedUbuntu
        )

        val nativeUnwrapped = TermuxBridgeClient.wrapForLinuxEnvironment(remotionArgs, LinuxEnvironmentMode.TERMUX_NATIVE)
        assertEquals(remotionArgs, nativeUnwrapped)

        val adbHostArgs = listOf("adb", "devices")
        assertEquals(
            adbHostArgs,
            TermuxBridgeClient.wrapForLinuxEnvironment(adbHostArgs, LinuxEnvironmentMode.PROOT_DEBIAN)
        )
    }

    @Test
    fun `nexa plan parser parses inline JSON tool call blocks and bash blocks emitted by custom models`() {
        val targetAgent = com.example.core.database.AgentEntity(
            id = "agent_test_api",
            teamId = "team_android_dev",
            name = "test",
            role = "DEVELOPER",
            runtimeId = "rt_custom_api",
            customEndpointId = "ep_mercury",
            modelLabel = "mercury-3",
            instructions = "Developer"
        )
        val agents = listOf(targetAgent)

        val rawMercuryOutput = """
            Saya akan langsung cek status Termux bridge dan jalankan perintah verifikasi.
            Saya panggil beberapa tool secara berurutan:

            1. **Cek status Termux bridge & kemampuan runtime**:
            ```json
            {"type":"tool","tool":"device.get_runtime_capabilities","arguments":{}}
            ```

            2. **Cek direktori aktif (pwd)**:
            ```json
            {"type":"tool","tool":"terminal.execute","arguments":{"args":"pwd"}}
            ```

            3. **Cek identitas user (whoami)**:
            ```json
            {"type":"tool","tool":"terminal.execute","arguments":{"args":"whoami"}}
            ```

            4. **List isi folder Download**:
            ```json
            {"type":"tool","tool":"terminal.execute","arguments":{"args":"ls -la ${'$'}HOME/Download"}}
            ```
        """.trimIndent()

        val parsed = com.example.orchestration.NexaPlanParser.parseCoordinatorResponse(rawMercuryOutput, agents, targetAgent)
        org.junit.Assert.assertNotNull(parsed)
        assertEquals(4, parsed!!.delegations.size)
        assertEquals("device.get_runtime_capabilities", parsed.delegations[0].toolId)
        assertEquals("terminal.execute", parsed.delegations[1].toolId)
        assertEquals("pwd", parsed.delegations[1].arguments["args"])
        assertEquals("terminal.execute", parsed.delegations[2].toolId)
        assertEquals("whoami", parsed.delegations[2].arguments["args"])
        assertEquals("ls -la \$HOME/Download", parsed.delegations[3].arguments["args"])
        assertTrue(parsed.delegations.all { it.agentId == targetAgent.id })

        val rawBashOutput = """
            Sekarang saya coba cek shell dasar supaya kita tahu lokasinya:
            ```bash
            pwd
            whoami
            ls -la ~/Download
            ```
            Mohon approve prompt izin yang muncul supaya perintah ini benar-benar jalan.
        """.trimIndent()
        val parsedBash = com.example.orchestration.NexaPlanParser.parseCoordinatorResponse(rawBashOutput, agents, targetAgent)
        org.junit.Assert.assertNotNull(parsedBash)
        assertEquals(3, parsedBash!!.delegations.size)
        assertEquals("terminal.execute", parsedBash.delegations[0].toolId)
        assertEquals("pwd", parsedBash.delegations[0].arguments["args"])
        assertEquals("whoami", parsedBash.delegations[1].arguments["args"])
        assertEquals("ls -la ~/Download", parsedBash.delegations[2].arguments["args"])
    }

    @Test
    fun `full access permission preset auto-approves read-only and shell commands including whoami and HOME expansion`() {
        val policy = DevicePermissionPolicy()
        val termTool = DeviceToolRegistry.find("terminal.execute")!!

        val whoamiReq = ToolCallRequest(
            toolCallId = "tc_whoami",
            agentId = "agent_test_api",
            agentName = "test",
            workspaceId = "ws_1",
            taskId = "task_1",
            toolId = "terminal.execute",
            arguments = mapOf("args" to "whoami"),
            requestedScope = "terminal",
            reason = "Check user identity"
        )
        assertEquals(CommandPermissionClass.READ_ONLY, WorkspacePathGuard.classifyCommand(listOf("whoami")))
        val decision = policy.evaluate(
            request = whoamiReq,
            definition = termTool,
            activeMode = DeviceAccessMode.WORKSPACE_ONLY,
            permissionPreset = com.example.core.model.AgentPermissionPreset.FULL_ACCESS
        )
        assertTrue(decision is PolicyDecision.AllowImmediately)

        val homeLsReq = whoamiReq.copy(
            toolCallId = "tc_ls_home",
            arguments = mapOf("args" to "ls -la \$HOME/Download")
        )
        val homeDecision = policy.evaluate(
            request = homeLsReq,
            definition = termTool,
            activeMode = DeviceAccessMode.WORKSPACE_ONLY,
            permissionPreset = com.example.core.model.AgentPermissionPreset.FULL_ACCESS
        )
        assertTrue(homeDecision is PolicyDecision.AllowImmediately)
    }

    @Test
    fun `acp protocol script templates build executable runner script with placeholder substitution`() {
        val customScript = """
            cd "{{WORKDIR}}" 2>/dev/null || true
            echo "Agent={{AGENT_NAME}} Model={{MODEL}} Prompt={{PROMPT}}"
        """.trimIndent()
        val runner = com.example.execution.acp.AcpProtocolScriptTemplates.buildExecutableRunnerScript(customScript)
        assertTrue(runner.contains("export NEXA_PROMPT=\"\$1\""))
        assertTrue(runner.contains("export NEXA_WORKDIR=\"\$2\""))
        assertTrue(runner.contains("export NEXA_MODE=\"\$3\""))
        assertTrue(runner.contains("export NEXA_MODEL=\"\$4\""))
        assertTrue(runner.contains("export NEXA_AGENT_NAME=\"\$5\""))
        assertTrue(runner.contains("\$NEXA_PROMPT"))
        assertTrue(runner.contains("\$NEXA_WORKDIR"))

        // Verify Easy Variable Builder generates script and round-trips back to AcpVisualBuilderConfig
        val builderCfg = com.example.execution.acp.AcpVisualBuilderConfig(
            useDistroLogin = true,
            distroCommand = "proot-distro login debian --shared-tmp --",
            cliBinary = "opencode run",
            useAcpJsonRpc = false,
            promptFlag = "--",
            modelFlag = "-m",
            extraArgs = "--yes"
        )
        val generated = com.example.execution.acp.AcpProtocolScriptTemplates.generateScriptFromBuilder(builderCfg)
        assertTrue(generated.contains("proot-distro login debian --shared-tmp --"))
        assertTrue(generated.contains("opencode run -m \"\$MODEL\" --yes -- \"\$PROMPT\""))

        val parsedBack = com.example.execution.acp.AcpProtocolScriptTemplates.parseBuilderConfigFromScript(generated, "rt_opencode")
        assertEquals(true, parsedBack.useDistroLogin)
        assertEquals("proot-distro login debian --shared-tmp --", parsedBack.distroCommand)
        assertEquals("opencode run", parsedBack.cliBinary)
        assertEquals("--", parsedBack.promptFlag)
        assertEquals("-m", parsedBack.modelFlag)
        assertEquals("--yes", parsedBack.extraArgs)

        val preview = com.example.execution.acp.AcpProtocolScriptTemplates.buildCommandPreviewSummary(parsedBack)
        assertTrue(preview.contains("proot-distro login debian --shared-tmp -- opencode run -m \"<MODEL>\" --yes -- \"<PROMPT>\""))
    }

    @Test
    fun `remote mcp client allows local HTTP loopback endpoints and remote HTTPS while rejecting remote cleartext HTTP`() {
        val client = com.example.execution.mcp.RemoteMcpClient()
        assertTrue(client.isAllowedMcpUrl("http://127.0.0.1:3000/mcp"))
        assertTrue(client.isAllowedMcpUrl("http://127.0.0.1:8080/mcp"))
        assertTrue(client.isAllowedMcpUrl("http://localhost:8000/sse"))
        assertTrue(client.isAllowedMcpUrl("http://0.0.0.0:4000/mcp"))
        assertTrue(client.isAllowedMcpUrl("http://10.0.2.2:3000/mcp"))
        assertTrue(client.isAllowedMcpUrl("https://mcp.canva.com/mcp"))
        assertFalse(client.isAllowedMcpUrl("http://evil.example.com/mcp"))
        assertFalse(client.isAllowedMcpUrl("ftp://127.0.0.1:3000/mcp"))
    }
}




