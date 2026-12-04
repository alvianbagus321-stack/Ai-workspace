package com.example.core.database

import com.example.core.model.AgentRole
import com.example.core.model.AuthState
import com.example.core.model.OrchestrationMode
import com.example.core.model.ProtocolType
import com.example.core.model.RuntimeType
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.util.UUID

class NexaRepository(
    private val database: NexaDatabase,
    private val appWorkspacesRoot: File
) {
    private val workspaceDao = database.workspaceDao()
    private val runtimeDao = database.runtimeDao()
    private val teamAndAgentDao = database.teamAndAgentDao()
    private val orchestrationDao = database.orchestrationDao()
    private val skillAndPromptDao = database.skillAndPromptDao()
    private val customEndpointDao = database.customEndpointDao()

    val activeWorkspaces: Flow<List<WorkspaceEntity>> = workspaceDao.observeActiveWorkspaces()
    val allWorkspaces: Flow<List<WorkspaceEntity>> = workspaceDao.observeAllWorkspaces()
    val runtimes: Flow<List<AgentRuntimeEntity>> = runtimeDao.observeRuntimes()
    val authProfiles: Flow<List<AuthProfileEntity>> = runtimeDao.observeAllProfiles()
    val teams: Flow<List<AgentTeamEntity>> = teamAndAgentDao.observeTeams()
    val allAgents: Flow<List<AgentEntity>> = teamAndAgentDao.observeAllAgents()
    val allTasks: Flow<List<TaskEntity>> = orchestrationDao.observeAllTasks()
    val allApprovals: Flow<List<ApprovalRequestEntity>> = orchestrationDao.observeAllApprovals()
    val pendingApprovals: Flow<List<ApprovalRequestEntity>> = orchestrationDao.observePendingApprovals()
    val recentEvents: Flow<List<ExecutionEventEntity>> = orchestrationDao.observeRecentEvents()
    val skills: Flow<List<AgentSkillEntity>> = skillAndPromptDao.observeAllSkills()
    val enabledSharedSkills: Flow<List<AgentSkillEntity>> = skillAndPromptDao.observeEnabledSharedSkills()
    val promptInstructions: Flow<List<PromptInstructionEntity>> = skillAndPromptDao.observeAllPromptInstructions()
    val externalTools: Flow<List<ExternalToolEntity>> = skillAndPromptDao.observeAllExternalTools()
    val customEndpoints: Flow<List<CustomEndpointEntity>> = customEndpointDao.observeAllEndpoints()

    fun observeTasksForWorkspace(workspaceId: String) = orchestrationDao.observeTasksForWorkspace(workspaceId)
    fun observeSessionsForWorkspace(workspaceId: String) = orchestrationDao.observeSessionsForWorkspace(workspaceId)
    fun observeMessagesForWorkspace(workspaceId: String) = orchestrationDao.observeMessagesForWorkspace(workspaceId)
    fun observeMessagesForSession(workspaceId: String, sessionId: String) =
        orchestrationDao.observeMessagesForSession(workspaceId, sessionId)
    fun observeWorkspaceEvents(workspaceId: String) = orchestrationDao.observeWorkspaceEvents(workspaceId)
    fun observeWorkspaceArtifacts(workspaceId: String) = orchestrationDao.observeWorkspaceArtifacts(workspaceId)
    fun observeAgentsByTeam(teamId: String) = teamAndAgentDao.observeAgentsByTeam(teamId)

    /**
     * Seeds verified runtime definitions and reusable team templates once on first launch.
     * Does NOT invent fake authenticated sessions, fake tokens, or fake device runtime installs.
     */
    suspend fun ensureDefaultsSeeded() {
        val existingById = runtimeDao.getAll().associateBy { it.id }
        val defaultRuntimes = listOf(
            AgentRuntimeEntity(
                id = "rt_antigravity_cli",
                runtimeType = RuntimeType.ANTIGRAVITY_CLI.name,
                displayName = "Antigravity (Auto: agyd / Debian / Termux)",
                executableCommand = "agyd / agy",
                acpArgs = "-p",
                detectedVersion = null,
                installed = false,
                authState = AuthState.LOGIN_REQUIRED.name,
                authGuidance = "Mencoba otomatis 3 cara: (1) script `agyd`, (2) `agy` di dalam distro `debian`, atau (3) `agy` di Termux.",
                supportsProfiles = true,
                multiProfileIsolationVerified = false,
                protocolType = ProtocolType.ACP.name,
                supportsAcp = true,
                supportsSessionResume = true,
                supportsImageInput = true,
                supportsExternalMcpTools = true,
                statusNote = "Otomatis mendeteksi agyd, agy di distro Debian, atau agy di Termux."
            ),
            AgentRuntimeEntity(
                id = "rt_antigravity_agyd",
                runtimeType = RuntimeType.ANTIGRAVITY_CLI.name,
                displayName = "Antigravity (agyd)",
                executableCommand = "agyd",
                acpArgs = "-p",
                detectedVersion = null,
                installed = false,
                authState = AuthState.LOGIN_REQUIRED.name,
                authGuidance = "Menjalankan script `agyd` di Termux yang otomatis login Debian dan membuka `agy`.",
                supportsProfiles = true,
                multiProfileIsolationVerified = false,
                protocolType = ProtocolType.ACP.name,
                supportsAcp = true,
                supportsSessionResume = true,
                supportsImageInput = true,
                supportsExternalMcpTools = true,
                statusNote = "Menggunakan script custom `agyd` di Termux."
            ),
            AgentRuntimeEntity(
                id = "rt_antigravity_debian",
                runtimeType = RuntimeType.ANTIGRAVITY_CLI.name,
                displayName = "Antigravity (agy di Distro Debian)",
                executableCommand = "proot-distro login debian -- agy",
                acpArgs = "-p",
                detectedVersion = null,
                installed = false,
                authState = AuthState.LOGIN_REQUIRED.name,
                authGuidance = "Menjalankan binary Linux resmi `agy` di dalam `proot-distro login debian`.",
                supportsProfiles = true,
                multiProfileIsolationVerified = false,
                protocolType = ProtocolType.ACP.name,
                supportsAcp = true,
                supportsSessionResume = true,
                supportsImageInput = true,
                supportsExternalMcpTools = true,
                statusNote = "Menggunakan `agy` di dalam proot-distro Debian."
            ),
            AgentRuntimeEntity(
                id = "rt_antigravity_termux",
                runtimeType = RuntimeType.ANTIGRAVITY_CLI.name,
                displayName = "Antigravity (agy di Termux)",
                executableCommand = "agy",
                acpArgs = "-p",
                detectedVersion = null,
                installed = false,
                authState = AuthState.LOGIN_REQUIRED.name,
                authGuidance = "Menjalankan `agy` langsung di Termux (native Termux di luar PRoot).",
                supportsProfiles = true,
                multiProfileIsolationVerified = false,
                protocolType = ProtocolType.ACP.name,
                supportsAcp = true,
                supportsSessionResume = true,
                supportsImageInput = true,
                supportsExternalMcpTools = true,
                statusNote = "Menggunakan `agy` langsung di Termux."
            ),
            AgentRuntimeEntity(
                id = "rt_opencode",
                runtimeType = RuntimeType.OPENCODE.name,
                displayName = "OpenCode (Distro Debian)",
                executableCommand = "opencode",
                acpArgs = "run",
                detectedVersion = null,
                installed = false,
                authState = AuthState.NOT_REQUIRED.name,
                authGuidance = "Wajib dijalankan di dalam `proot-distro login debian` dengan command `opencode`.",
                supportsProfiles = false,
                multiProfileIsolationVerified = false,
                protocolType = ProtocolType.ACP.name,
                supportsAcp = true,
                supportsSessionResume = true,
                supportsImageInput = false,
                supportsExternalMcpTools = true,
                statusNote = "Menjalankan `opencode` di dalam proot-distro Debian."
            ),
            AgentRuntimeEntity(
                id = "rt_custom_acp",
                runtimeType = RuntimeType.CUSTOM_ACP.name,
                displayName = "Custom ACP CLI",
                executableCommand = "",
                acpArgs = "acp",
                detectedVersion = null,
                installed = false,
                authState = AuthState.UNKNOWN.name,
                authGuidance = "Configure any local ARM64 CLI that speaks JSON-RPC 2.0 Agent Client Protocol over stdio.",
                supportsProfiles = false,
                multiProfileIsolationVerified = false,
                protocolType = ProtocolType.ACP.name,
                supportsAcp = true,
                supportsSessionResume = false,
                supportsImageInput = false,
                supportsExternalMcpTools = false,
                statusNote = "Awaiting user binary path and capability handshake."
            ),
            AgentRuntimeEntity(
                id = "rt_custom_api",
                runtimeType = RuntimeType.CUSTOM_API.name,
                displayName = "Custom HTTP API (OpenAI / Anthropic / Gemini)",
                executableCommand = "https",
                acpArgs = "REST JSON",
                detectedVersion = "Direct OkHttp",
                installed = true,
                authState = AuthState.AUTHENTICATED.name,
                authGuidance = "Memanggil endpoint API kustom (OpenAI-compatible, OpenRouter, DeepSeek, Groq, Anthropic, Gemini REST, Ollama) langsung dari Android tanpa perlu Termux bridge.",
                supportsProfiles = false,
                multiProfileIsolationVerified = false,
                protocolType = ProtocolType.NATIVE_API.name,
                supportsAcp = false,
                supportsSessionResume = true,
                supportsImageInput = false,
                supportsExternalMcpTools = false,
                statusNote = "Direct HTTP API client — kelola URL & API key di Settings -> Custom AI Endpoints."
            )
        )
        runtimeDao.upsertAll(
            defaultRuntimes.map { def ->
                val prev = existingById[def.id]
                if (prev != null) {
                    def.copy(
                        installed = prev.installed,
                        detectedVersion = prev.detectedVersion,
                        authState = prev.authState,
                        statusNote = prev.statusNote,
                        customAcpScript = prev.customAcpScript
                    )
                } else {
                    def
                }
            }
        )

        // Ensure default team templates exist
        if (teamAndAgentDao.getTeamById("team_android_dev") == null) {
            teamAndAgentDao.upsertTeam(
                AgentTeamEntity(
                    id = "team_android_dev",
                    name = "Android Dev Squad",
                    description = "Coordinator + OpenCode Developer + Reviewer + Tester operating with Reviewer Loop & dependency tracking.",
                    orchestrationMode = OrchestrationMode.HYBRID.name,
                    maxConcurrency = 2,
                    coordinatorAgentId = "agent_coord_1",
                    isTemplate = true
                )
            )
            teamAndAgentDao.upsertAgents(
                listOf(
                    AgentEntity(
                        id = "agent_coord_1",
                        teamId = "team_android_dev",
                        name = "Atlas Coordinator",
                        role = AgentRole.COORDINATOR.name,
                        runtimeId = "rt_antigravity_cli",
                        modelLabel = "Antigravity default",
                        instructions = AgentRole.COORDINATOR.defaultPromptHint,
                        permissionMode = "WORKSPACE_ONLY"
                    ),
                    AgentEntity(
                        id = "agent_dev_1",
                        teamId = "team_android_dev",
                        name = "Forge Developer",
                        role = AgentRole.DEVELOPER.name,
                        runtimeId = "rt_opencode",
                        modelLabel = "OpenCode configured provider",
                        instructions = AgentRole.DEVELOPER.defaultPromptHint,
                        permissionMode = "WORKSPACE_ONLY"
                    ),
                    AgentEntity(
                        id = "agent_rev_1",
                        teamId = "team_android_dev",
                        name = "Aegis Reviewer",
                        role = AgentRole.REVIEWER.name,
                        runtimeId = "rt_antigravity_cli",
                        modelLabel = "Antigravity default",
                        instructions = AgentRole.REVIEWER.defaultPromptHint,
                        permissionMode = "WORKSPACE_ONLY"
                    ),
                    AgentEntity(
                        id = "agent_test_1",
                        teamId = "team_android_dev",
                        name = "Pulse Tester",
                        role = AgentRole.TESTER.name,
                        runtimeId = "rt_opencode",
                        modelLabel = "OpenCode configured provider",
                        instructions = AgentRole.TESTER.defaultPromptHint,
                        permissionMode = "WORKSPACE_ONLY"
                    )
                )
            )
        }

        if (teamAndAgentDao.getTeamById("team_code_review") == null) {
            teamAndAgentDao.upsertTeam(
                AgentTeamEntity(
                    id = "team_code_review",
                    name = "Code Review & Audit Team",
                    description = "Read-only Researcher + Reviewer team for safe diff audits and security checks.",
                    orchestrationMode = OrchestrationMode.REVIEWER_LOOP.name,
                    maxConcurrency = 2,
                    coordinatorAgentId = "agent_rev_coord",
                    isTemplate = true
                )
            )
            teamAndAgentDao.upsertAgents(
                listOf(
                    AgentEntity(
                        id = "agent_rev_coord",
                        teamId = "team_code_review",
                        name = "Sentinel Coordinator",
                        role = AgentRole.COORDINATOR.name,
                        runtimeId = "rt_opencode",
                        modelLabel = "OpenCode configured provider",
                        instructions = "Coordinate static analysis and summarize actionable findings.",
                        permissionMode = "WORKSPACE_ONLY"
                    ),
                    AgentEntity(
                        id = "agent_rev_audit",
                        teamId = "team_code_review",
                        name = "Veritas Auditor",
                        role = AgentRole.REVIEWER.name,
                        runtimeId = "rt_antigravity_cli",
                        modelLabel = "Antigravity default",
                        instructions = "Inspect changed files for regressions, permission risks, and edge cases.",
                        permissionMode = "WORKSPACE_ONLY"
                    )
                )
            )
        }

        // Seed a real local starter workspace directory on disk if none exist yet
        if (workspaceDao.getById("ws_default_starter") == null) {
            val starterDir = File(appWorkspacesRoot, "nexa-starter-project").apply { mkdirs() }
            val readmeFile = File(starterDir, "README.md")
            if (!readmeFile.exists()) {
                readmeFile.writeText(
                    """
                    # Nexa Starter Workspace

                    This is a real app-private local workspace managed by Nexa Agent Hub.
                    You can inspect files, edit code, view diffs, create tasks, or import
                    an external project folder via Android's Storage Access Framework (SAF).

                    ## Recommended Next Steps
                    1. Open Settings -> Termux Setup to inspect and start the loopback bridge.
                    2. Probe installed CLI runtimes (`agy acp` / `opencode acp`).
                    3. Assign a team and submit a goal in Workspace -> Chat.
                    """.trimIndent()
                )
            }
            val configFile = File(starterDir, "nexa.workspace.json")
            if (!configFile.exists()) {
                configFile.writeText(
                    """
                    {
                      "workspace": "nexa-starter-project",
                      "isolationStrategy": "git-worktree-preferred-with-lock-fallback",
                      "defaultPermissionMode": "WORKSPACE_ONLY"
                    }
                    """.trimIndent()
                )
            }
            workspaceDao.upsert(
                WorkspaceEntity(
                    id = "ws_default_starter",
                    name = "Nexa Starter Project",
                    rootPath = starterDir.canonicalPath,
                    instructions = "Keep changes modular, run verification commands before reporting completion, and ask approval before destructive actions.",
                    defaultTeamId = "team_android_dev",
                    isGitRepo = File(starterDir, ".git").exists(),
                    gitBranch = null
                )
            )
        }
        if (orchestrationDao.getSessionsForWorkspace("ws_default_starter").isEmpty()) {
            orchestrationDao.upsertChatSession(
                ChatSessionEntity(
                    id = "session_default",
                    workspaceId = "ws_default_starter",
                    title = "Sesi Utama",
                    selectedAgentId = null,
                    selectedAgentName = "Auto (Squad Coordinator)"
                )
            )
        }

        // Seed starter built-in shared agent skills if none exist
        if (skillAndPromptDao.getAllSkills().isEmpty()) {
            skillAndPromptDao.upsertSkills(
                listOf(
                    AgentSkillEntity(
                        id = "skl_builtin_kotlin_compose",
                        name = "Kotlin & Compose Architecture",
                        slug = "kotlin-compose-architecture",
                        description = "Enforces MVVM, StateFlow, Material 3 tokens, and 48dp accessibility targets across Android tasks.",
                        category = "Android",
                        contentMarkdown = """
                            # Kotlin & Compose Architecture
                            - Use ViewModel + StateFlow with `collectAsStateWithLifecycle()`.
                            - Never hardcode hex colors inside UI screens; reference `MaterialTheme.colorScheme` or design tokens.
                            - Ensure every primary interactive target has at least 48dp touch area and meaningful `contentDescription`.
                            - Keep composables modular and split large screens cleanly.
                        """.trimIndent(),
                        sourceType = "BUILT_IN",
                        sharedWithAllAgents = true,
                        enabled = true
                    ),
                    AgentSkillEntity(
                        id = "skl_builtin_git_diff",
                        name = "Safe Git & Diff Workflow",
                        slug = "safe-git-diff-workflow",
                        description = "Guides agents to inspect git status/diff before editing and request approval before destructive commands.",
                        category = "Git & CLI",
                        contentMarkdown = """
                            # Safe Git & Diff Workflow
                            - Always run `git status --short` before modifying workspace files.
                            - Prefer isolated branches or git worktrees when multiple developers work concurrently.
                            - Never force-push or run destructive resets without explicit Tier 3 user approval.
                            - Summarize exact files changed and verification exit codes in the final report.
                        """.trimIndent(),
                        sourceType = "BUILT_IN",
                        sharedWithAllAgents = true,
                        enabled = true
                    ),
                    AgentSkillEntity(
                        id = "skl_builtin_adb_shizuku",
                        name = "Elevated ADB & Shizuku Safety",
                        slug = "elevated-adb-shizuku-safety",
                        description = "Rules for invoking Termux Wireless ADB (`adb shell`) and Shizuku (`rish`) safely with user approval.",
                        category = "Device Access",
                        contentMarkdown = """
                            # Elevated ADB & Shizuku Safety
                            - Verify `adb devices` or Shizuku binder status before running elevated commands.
                            - Every `adb.shell` and `shizuku.exec` invocation requires Tier 3 per-action user approval.
                            - Pass argument arrays without shell chaining (`;`, `&&`, `|`, backticks).
                            - Never capture or log sensitive fields (passwords, OTPs, tokens).
                        """.trimIndent(),
                        sourceType = "BUILT_IN",
                        sharedWithAllAgents = true,
                        enabled = true
                    )
                )
            )
        }

        // Seed starter global Prompt Instructions if none exist
        if (skillAndPromptDao.getAllPromptInstructions().isEmpty()) {
            skillAndPromptDao.upsertPromptInstructions(
                listOf(
                    PromptInstructionEntity(
                        id = "prm_global_verified_reporting",
                        title = "Verified Tool Evidence Only",
                        scope = "GLOBAL",
                        content = "Never claim a command, build, or device action succeeded unless verified by real Tool Broker output and exit code.",
                        priority = 1,
                        sharedWithAllAgents = true,
                        enabled = true
                    ),
                    PromptInstructionEntity(
                        id = "prm_global_modular_edits",
                        title = "Concise & Modular Engineering",
                        scope = "GLOBAL",
                        content = "Keep changes surgical, modular, and strictly inside approved workspace directories. Reuse shared skills whenever applicable.",
                        priority = 2,
                        sharedWithAllAgents = true,
                        enabled = true
                    )
                )
            )
        }

        // Seed starter external CLI tool definitions (marked unprobed/uninstalled until verified via Termux bridge)
        if (skillAndPromptDao.getAllExternalTools().isEmpty()) {
            skillAndPromptDao.upsertExternalTools(
                listOf(
                    ExternalToolEntity(
                        id = "ext_tool_remotion",
                        name = "Remotion Video CLI",
                        slug = "remotion",
                        category = "Video / React",
                        binaryCommand = "npx",
                        defaultArgs = "remotion",
                        installCommand = "pkg install -y nodejs-lts && npm install -g @remotion/cli",
                        skillUrl = "https://github.com/remotion-dev/skills/blob/main/skills/remotion/SKILL.md",
                        description = "Programmatic React video rendering via Termux Node.js (`npx remotion`). Includes 1-tap official SKILL.md link.",
                        installedInTermux = false,
                        sharedWithAllAgents = true,
                        enabled = true
                    ),
                    ExternalToolEntity(
                        id = "ext_tool_rea",
                        name = "Rea CLI Toolkit",
                        slug = "rea",
                        category = "AI / CLI",
                        binaryCommand = "rea",
                        defaultArgs = "--help",
                        installCommand = "npm install -g rea || pip install rea",
                        skillUrl = null,
                        description = "External Rea CLI command registered for multi-agent execution via Termux bridge (edit binary/install command to match your package).",
                        installedInTermux = false,
                        sharedWithAllAgents = true,
                        enabled = true
                    ),
                    ExternalToolEntity(
                        id = "ext_tool_node",
                        name = "Node.js & NPX",
                        slug = "node",
                        category = "Runtime",
                        binaryCommand = "node",
                        defaultArgs = "--version",
                        installCommand = "pkg install -y nodejs-lts",
                        skillUrl = null,
                        description = "JavaScript/TypeScript runtime inside Termux required for Remotion, MCP servers, and npm CLI tools.",
                        installedInTermux = false,
                        sharedWithAllAgents = true,
                        enabled = true
                    ),
                    ExternalToolEntity(
                        id = "ext_tool_ffmpeg",
                        name = "FFmpeg Media CLI",
                        slug = "ffmpeg",
                        category = "Video / Media",
                        binaryCommand = "ffmpeg",
                        defaultArgs = "-version",
                        installCommand = "pkg install -y ffmpeg",
                        skillUrl = null,
                        description = "Video/audio transcoding, trimming, and muxing companion for Remotion and media pipelines.",
                        installedInTermux = false,
                        sharedWithAllAgents = true,
                        enabled = true
                    )
                )
            )
        }
    }

    fun normalizeDirectoryPath(rawPath: String, fallbackSlug: String): String {
        val trimmed = rawPath.trim()
        if (trimmed.isBlank()) {
            val defaultDir = File(appWorkspacesRoot, fallbackSlug).apply { mkdirs() }
            return runCatching { defaultDir.canonicalPath }.getOrDefault(defaultDir.absolutePath)
        }
        val expanded = when {
            trimmed == "~" -> "/data/data/com.termux/files/home"
            trimmed.startsWith("~/") -> "/data/data/com.termux/files/home/" + trimmed.removePrefix("~/")
            trimmed == "/root" -> "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/debian/root"
            trimmed.startsWith("/root/") -> "/data/data/com.termux/files/usr/var/lib/proot-distro/installed-rootfs/debian" + trimmed
            trimmed.startsWith("/sdcard/") -> "/storage/emulated/0/" + trimmed.removePrefix("/sdcard/")
            trimmed == "/sdcard" -> "/storage/emulated/0"
            else -> trimmed
        }.trimEnd('/').ifBlank { "/data/data/com.termux/files/home/$fallbackSlug" }

        val dirFile = File(expanded)
        runCatching {
            if (dirFile.mkdirs() || dirFile.exists()) {
                val readme = File(dirFile, "README.md")
                if (dirFile.canWrite() && !readme.exists() && (dirFile.listFiles()?.isEmpty() == true)) {
                    readme.writeText("# Project Workspace\n\nManaged by Nexa Agent Hub.\n")
                }
            }
        }
        return runCatching {
            if (dirFile.exists()) dirFile.canonicalPath else expanded
        }.getOrDefault(expanded)
    }

    suspend fun createWorkspace(
        name: String,
        instructions: String,
        defaultTeamId: String?,
        safTreeUri: String? = null,
        customRootPath: String? = null
    ): WorkspaceEntity {
        val safeSlug = name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "workspace" }
        val id = "ws_${UUID.randomUUID().toString().take(8)}"
        val resolvedRootPath = if (!customRootPath.isNullOrBlank()) {
            normalizeDirectoryPath(customRootPath, "${safeSlug}_${id.takeLast(4)}")
        } else {
            val dir = File(appWorkspacesRoot, "${safeSlug}_${id.takeLast(4)}").apply { mkdirs() }
            val readme = File(dir, "README.md")
            if (!readme.exists()) {
                readme.writeText("# $name\n\nWorkspace created in Nexa Agent Hub.\n")
            }
            dir.canonicalPath
        }
        val dirObj = File(resolvedRootPath)
        val entity = WorkspaceEntity(
            id = id,
            name = name.trim(),
            rootPath = resolvedRootPath,
            safTreeUri = safTreeUri,
            instructions = instructions.trim(),
            defaultTeamId = defaultTeamId,
            isGitRepo = runCatching { File(dirObj, ".git").exists() }.getOrDefault(false)
        )
        workspaceDao.upsert(entity)
        orchestrationDao.upsertChatSession(
            ChatSessionEntity(
                id = "ses_${id}_main",
                workspaceId = id,
                title = "Sesi Utama",
                selectedAgentId = null,
                selectedAgentName = "Auto (Squad Coordinator)"
            )
        )
        return entity
    }

    suspend fun updateWorkspaceDirectory(
        workspace: WorkspaceEntity,
        newRootPath: String,
        safTreeUri: String? = workspace.safTreeUri
    ): WorkspaceEntity {
        val safeSlug = workspace.name.lowercase().replace(Regex("[^a-z0-9]+"), "-").trim('-').ifBlank { "workspace" }
        val normalized = normalizeDirectoryPath(newRootPath, safeSlug)
        val updated = workspace.copy(
            rootPath = normalized,
            safTreeUri = safTreeUri,
            isGitRepo = runCatching { File(normalized, ".git").exists() }.getOrDefault(workspace.isGitRepo),
            updatedAt = System.currentTimeMillis()
        )
        workspaceDao.upsert(updated)
        return updated
    }

    suspend fun updateWorkspace(workspace: WorkspaceEntity) =
        workspaceDao.upsert(workspace.copy(updatedAt = System.currentTimeMillis()))

    suspend fun archiveWorkspace(id: String) = workspaceDao.setArchived(id, true)

    suspend fun deleteWorkspace(id: String) = workspaceDao.deleteById(id)

    suspend fun getWorkspaceById(id: String) = workspaceDao.getById(id)

    suspend fun upsertRuntime(runtime: AgentRuntimeEntity) = runtimeDao.upsert(runtime)

    suspend fun getRuntimeById(id: String) = runtimeDao.getById(id)

    suspend fun upsertAuthProfile(profile: AuthProfileEntity) = runtimeDao.upsertProfile(profile)

    suspend fun deleteAuthProfile(id: String) = runtimeDao.deleteProfile(id)

    suspend fun upsertTeam(team: AgentTeamEntity) = teamAndAgentDao.upsertTeam(team)

    suspend fun deleteTeam(id: String) {
        teamAndAgentDao.deleteAgentsByTeam(id)
        teamAndAgentDao.deleteTeam(id)
    }

    suspend fun deleteWorkspacePermanently(workspaceId: String) {
        orchestrationDao.deleteMessagesForWorkspace(workspaceId)
        orchestrationDao.deleteChatSessionsForWorkspace(workspaceId)
        orchestrationDao.deleteTasksForWorkspace(workspaceId)
        workspaceDao.deleteById(workspaceId)
    }

    suspend fun deleteTask(taskId: String) = orchestrationDao.deleteTaskById(taskId)

    suspend fun clearWorkspaceMessages(workspaceId: String) = orchestrationDao.deleteMessagesForWorkspace(workspaceId)

    suspend fun clearSessionMessages(workspaceId: String, sessionId: String) =
        orchestrationDao.deleteMessagesForSession(workspaceId, sessionId)

    suspend fun createChatSession(
        workspaceId: String,
        title: String,
        selectedAgentId: String? = null,
        selectedAgentName: String = "Auto (Squad Coordinator)"
    ): ChatSessionEntity {
        val existingCount = orchestrationDao.getSessionsForWorkspace(workspaceId).size
        val cleanTitle = title.trim().ifBlank { "Sesi Chat #${existingCount + 1}" }
        val session = ChatSessionEntity(
            id = "ses_${UUID.randomUUID().toString().take(8)}",
            workspaceId = workspaceId,
            title = cleanTitle,
            selectedAgentId = selectedAgentId,
            selectedAgentName = selectedAgentName
        )
        orchestrationDao.upsertChatSession(session)
        return session
    }

    suspend fun ensureDefaultSessionForWorkspace(workspaceId: String): ChatSessionEntity {
        val existing = orchestrationDao.getSessionsForWorkspace(workspaceId)
        if (existing.isNotEmpty()) return existing.first()
        val created = ChatSessionEntity(
            id = if (workspaceId == "ws_default_starter") "session_default" else "ses_${workspaceId}_main",
            workspaceId = workspaceId,
            title = "Sesi Utama",
            selectedAgentId = null,
            selectedAgentName = "Auto (Squad Coordinator)"
        )
        orchestrationDao.upsertChatSession(created)
        return created
    }

    suspend fun updateChatSession(session: ChatSessionEntity) {
        orchestrationDao.upsertChatSession(session.copy(updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteChatSession(workspaceId: String, sessionId: String) {
        orchestrationDao.deleteMessagesForSession(workspaceId, sessionId)
        orchestrationDao.deleteChatSession(sessionId)
        ensureDefaultSessionForWorkspace(workspaceId)
    }

    suspend fun getTeamById(id: String) = teamAndAgentDao.getTeamById(id)

    suspend fun getAgentsByTeam(teamId: String) = teamAndAgentDao.getAgentsByTeam(teamId)

    suspend fun getAgentById(id: String) = teamAndAgentDao.getAgentById(id)

    suspend fun upsertAgent(agent: AgentEntity) = teamAndAgentDao.upsertAgent(agent)

    suspend fun deleteAgent(id: String) = teamAndAgentDao.deleteAgent(id)

    suspend fun updateAgentStatus(agentId: String, status: String, summary: String, taskId: String? = null) =
        teamAndAgentDao.updateAgentStatus(agentId, status, summary, taskId)

    suspend fun upsertTask(task: TaskEntity) = orchestrationDao.upsertTask(task)

    suspend fun getTasksForWorkspace(workspaceId: String) = orchestrationDao.getTasksForWorkspace(workspaceId)

    suspend fun getTaskById(id: String) = orchestrationDao.getTaskById(id)

    suspend fun insertMessage(message: AgentMessageEntity) = orchestrationDao.insertMessage(message)

    suspend fun upsertApproval(approval: ApprovalRequestEntity) = orchestrationDao.upsertApproval(approval)

    suspend fun getApprovalById(id: String) = orchestrationDao.getApprovalById(id)

    suspend fun resolveApproval(id: String, status: String) = orchestrationDao.resolveApproval(id, status)

    suspend fun insertEvent(event: ExecutionEventEntity) = orchestrationDao.insertEvent(event)

    suspend fun insertArtifact(artifact: ArtifactEntity) = orchestrationDao.insertArtifact(artifact)

    suspend fun deleteArtifact(id: String) = orchestrationDao.deleteArtifact(id)

    suspend fun markEmergencyStopInDb() {
        teamAndAgentDao.markAllActiveAgentsStopped()
        orchestrationDao.cancelAllActiveTasks()
        orchestrationDao.cancelAllPendingApprovals()
    }

    // Shared Skills & Prompt Instructions CRUD
    suspend fun getEnabledSharedSkills(): List<AgentSkillEntity> = skillAndPromptDao.getEnabledSharedSkills()
    suspend fun getSkillById(id: String): AgentSkillEntity? = skillAndPromptDao.getSkillById(id)
    suspend fun getSkillBySlug(slug: String): AgentSkillEntity? = skillAndPromptDao.getSkillBySlug(slug)
    suspend fun upsertSkill(skill: AgentSkillEntity) = skillAndPromptDao.upsertSkill(skill)
    suspend fun setSkillEnabled(id: String, enabled: Boolean) = skillAndPromptDao.setSkillEnabled(id, enabled)
    suspend fun setSkillShared(id: String, shared: Boolean) = skillAndPromptDao.setSkillShared(id, shared)
    suspend fun deleteSkill(id: String) = skillAndPromptDao.deleteSkill(id)

    suspend fun getEnabledPromptInstructions(): List<PromptInstructionEntity> = skillAndPromptDao.getEnabledPromptInstructions()
    suspend fun upsertPromptInstruction(instruction: PromptInstructionEntity) = skillAndPromptDao.upsertPromptInstruction(instruction)
    suspend fun setPromptEnabled(id: String, enabled: Boolean) = skillAndPromptDao.setPromptEnabled(id, enabled)
    suspend fun setPromptShared(id: String, shared: Boolean) = skillAndPromptDao.setPromptShared(id, shared)
    suspend fun deletePromptInstruction(id: String) = skillAndPromptDao.deletePromptInstruction(id)

    // External CLI Tools CRUD & Probe State
    suspend fun getEnabledSharedExternalTools(): List<ExternalToolEntity> = skillAndPromptDao.getEnabledSharedExternalTools()
    suspend fun getAllExternalTools(): List<ExternalToolEntity> = skillAndPromptDao.getAllExternalTools()
    suspend fun getExternalToolBySlug(slug: String): ExternalToolEntity? = skillAndPromptDao.getExternalToolBySlug(slug)
    suspend fun upsertExternalTool(tool: ExternalToolEntity) = skillAndPromptDao.upsertExternalTool(tool)
    suspend fun setExternalToolEnabled(id: String, enabled: Boolean) = skillAndPromptDao.setExternalToolEnabled(id, enabled)
    suspend fun setExternalToolShared(id: String, shared: Boolean) = skillAndPromptDao.setExternalToolShared(id, shared)
    suspend fun updateExternalToolProbe(id: String, installed: Boolean, path: String?) =
        skillAndPromptDao.updateExternalToolProbe(id, installed, path)
    suspend fun deleteExternalTool(id: String) = skillAndPromptDao.deleteExternalTool(id)

    suspend fun getRecentMessagesForSession(
        workspaceId: String,
        sessionId: String,
        limit: Int = 16
    ): List<AgentMessageEntity> =
        orchestrationDao.getRecentMessagesForSession(workspaceId, sessionId, limit).reversed()

    // Custom HTTP API Endpoints CRUD
    suspend fun getAllCustomEndpoints(): List<CustomEndpointEntity> = customEndpointDao.getAllEndpoints()
    suspend fun getCustomEndpointById(id: String): CustomEndpointEntity? = customEndpointDao.getEndpointById(id)
    suspend fun getDefaultCustomEndpoint(): CustomEndpointEntity? = customEndpointDao.getDefaultEndpoint()
    suspend fun upsertCustomEndpoint(endpoint: CustomEndpointEntity) {
        if (endpoint.isDefault) {
            customEndpointDao.clearAllDefaults()
        }
        customEndpointDao.upsertEndpoint(endpoint)
    }

    suspend fun setDefaultCustomEndpoint(id: String) {
        val target = customEndpointDao.getEndpointById(id) ?: return
        customEndpointDao.clearAllDefaults()
        customEndpointDao.upsertEndpoint(target.copy(isDefault = true, updatedAt = System.currentTimeMillis()))
    }

    suspend fun deleteCustomEndpoint(id: String) = customEndpointDao.deleteEndpointById(id)

    // ACP Protocol Script helpers
    suspend fun updateAgentAcpScript(agentId: String, customScript: String) {
        val existing = teamAndAgentDao.getAgentById(agentId) ?: return
        teamAndAgentDao.upsertAgent(existing.copy(customAcpScript = customScript.trim()))
    }

    suspend fun updateRuntimeAcpScript(runtimeId: String, customScript: String) {
        val existing = runtimeDao.getById(runtimeId) ?: return
        runtimeDao.upsert(existing.copy(customAcpScript = customScript.trim()))
    }
}
