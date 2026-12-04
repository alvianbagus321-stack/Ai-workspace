package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.PersonAdd
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.AgentEntity
import com.example.core.database.AgentRuntimeEntity
import com.example.core.database.AgentSkillEntity
import com.example.core.database.AgentTeamEntity
import com.example.core.database.CustomEndpointEntity
import com.example.core.database.ExternalToolEntity
import com.example.core.database.PromptInstructionEntity
import com.example.core.model.AgentRole
import com.example.core.model.DeviceAccessMode
import com.example.core.model.OrchestrationMode
import com.example.core.model.PromptScope
import com.example.ui.components.BentoTile
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TeamsScreen(
    teams: List<AgentTeamEntity>,
    allAgents: List<AgentEntity>,
    runtimes: List<AgentRuntimeEntity>,
    skills: List<AgentSkillEntity>,
    promptInstructions: List<PromptInstructionEntity>,
    externalTools: List<ExternalToolEntity>,
    onCreateTeam: (name: String, description: String, mode: OrchestrationMode, maxConcurrency: Int) -> Unit,
    onDeleteTeam: (AgentTeamEntity) -> Unit,
    onChatWithTeam: (String) -> Unit,
    onAddAgent: (teamId: String, name: String, role: AgentRole, runtimeId: String, modelLabel: String, permissionMode: DeviceAccessMode, customEndpointId: String?) -> Unit,
    onRemoveAgent: (String) -> Unit,
    onUpdateTeamMode: (AgentTeamEntity, OrchestrationMode) -> Unit,
    onUpdateAgentRuntime: (AgentEntity, String) -> Unit = { _, _ -> },
    onUpdateAgentRuntimeAndEndpoint: (AgentEntity, String, String?) -> Unit = { ag, rt, _ -> onUpdateAgentRuntime(ag, rt) },
    customEndpoints: List<CustomEndpointEntity> = emptyList(),
    discoveredOpenCodeModels: List<String> = emptyList(),
    discoveredEndpointModels: Map<String, List<String>> = emptyMap(),
    testingEndpointId: String? = null,
    isScanningModels: Boolean = false,
    onUpdateAgentModel: (AgentEntity, String) -> Unit = { _, _ -> },
    onUpdateAgentAcpScript: (AgentEntity, String) -> Unit = { _, _ -> },
    onTestAgentAcpScript: (AgentEntity, String, (String) -> Unit) -> Unit = { _, _, _ -> },
    onScanAvailableModels: () -> Unit = {},
    onTestCustomEndpoint: (String) -> Unit = {},
    onDownloadSkillFromUrl: (url: String, optionalName: String, category: String) -> Unit,
    onCreateCustomSkill: (name: String, category: String, description: String, markdown: String, shared: Boolean) -> Unit,
    onToggleSkillEnabled: (String, Boolean) -> Unit,
    onToggleSkillShared: (String, Boolean) -> Unit,
    onDeleteSkill: (AgentSkillEntity) -> Unit,
    onSavePromptInstruction: (existingId: String?, title: String, scope: PromptScope, content: String, shared: Boolean) -> Unit,
    onTogglePromptEnabled: (String, Boolean) -> Unit,
    onTogglePromptShared: (String, Boolean) -> Unit,
    onDeletePromptInstruction: (String) -> Unit,
    onAddExternalTool: (name: String, category: String, binary: String, defaultArgs: String, installCmd: String, skillUrl: String, description: String) -> Unit,
    onToggleExternalToolEnabled: (String, Boolean) -> Unit,
    onToggleExternalToolShared: (String, Boolean) -> Unit,
    onDeleteExternalTool: (ExternalToolEntity) -> Unit,
    onProbeExternalTool: (ExternalToolEntity) -> Unit,
    onProbeAllExternalTools: () -> Unit,
    activeWorkspaceName: String = "Starter Project",
    activeWorkspacePath: String = "/files/workspaces/starter",
    probingMcpSlug: String? = null,
    onInstallMcpTemplate: (template: McpServerTemplate, apiToken: String) -> Unit = { _, _ -> },
    onStartMcpOAuthLogin: (
        template: McpServerTemplate?,
        existingTool: ExternalToolEntity?,
        endpointUrl: String,
        clientId: String,
        clientSecret: String,
        bearerToken: String
    ) -> Unit = { tpl, _, _, _, _, token ->
        if (tpl != null) onInstallMcpTemplate(tpl, token)
    },
    onProbeMcpServer: (ExternalToolEntity) -> Unit = {},
    onDisconnectMcpServer: (ExternalToolEntity) -> Unit = {},
    onAddCustomMcpServer: (name: String, binary: String, args: String, envVar: String, description: String) -> Unit = { _, _, _, _, _ -> },
    onAddCustomRemoteMcpServer: (
        name: String,
        transportType: String,
        endpointUrl: String,
        bearerToken: String,
        clientId: String,
        customHeaders: String,
        description: String,
        startOAuthImmediately: Boolean
    ) -> Unit = { _, _, _, _, _, _, _, _ -> },
    onUseMcpInChat: (String) -> Unit = {},
    contentPadding: PaddingValues
) {
    val nexaColors = LocalNexaColors.current
    var activeSectionIndex by remember { mutableStateOf(0) } // 0=Squads, 1=MCP, 2=Tools, 3=Skills, 4=Prompts
    var selectedTeamId by remember(teams) {
        mutableStateOf(teams.firstOrNull()?.id)
    }
    var showCreateTeamDialog by remember { mutableStateOf(false) }
    var teamPendingDelete by remember { mutableStateOf<AgentTeamEntity?>(null) }
    var addAgentTargetTeamId by remember { mutableStateOf<String?>(null) }
    var inspectedAgent by remember { mutableStateOf<AgentEntity?>(null) }
    var editingAcpAgent by remember { mutableStateOf<AgentEntity?>(null) }

    var showDownloadSkillDialog by remember { mutableStateOf(false) }
    var showCreateSkillDialog by remember { mutableStateOf(false) }
    var inspectedSkill by remember { mutableStateOf<AgentSkillEntity?>(null) }
    var showPromptDialog by remember { mutableStateOf(false) }
    var editingPrompt by remember { mutableStateOf<PromptInstructionEntity?>(null) }
    var showAddToolDialog by remember { mutableStateOf(false) }
    var inspectedTool by remember { mutableStateOf<ExternalToolEntity?>(null) }
    var configuringMcpTemplate by remember { mutableStateOf<McpServerTemplate?>(null) }
    var showCustomMcpDialog by remember { mutableStateOf(false) }

    val activeTeam = teams.firstOrNull { it.id == selectedTeamId } ?: teams.firstOrNull()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.lg)
    ) {
        // Editorial Top Header + Context-Aware Circular Create Button
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "${teams.size} SQUADS · ${externalTools.count { it.category.contains("MCP", ignoreCase = true) && it.enabled }} MCP · ${externalTools.count { it.enabled }} TOOLS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = when (activeSectionIndex) {
                            1 -> "MCP Setup"
                            2 -> "CLI Tools"
                            3 -> "Shared Skills"
                            4 -> "Prompt Rules"
                            else -> "AI Teams"
                        },
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                }
                TactileGlassCircleButton(
                    icon = Icons.Outlined.Add,
                    contentDescription = when (activeSectionIndex) {
                        1 -> "Add custom MCP server"
                        2 -> "Add external CLI tool"
                        3 -> "Add custom skill"
                        4 -> "Add prompt instruction"
                        else -> "Create team"
                    },
                    onClick = {
                        when (activeSectionIndex) {
                            1 -> showCustomMcpDialog = true
                            2 -> showAddToolDialog = true
                            3 -> showCreateSkillDialog = true
                            4 -> {
                                editingPrompt = null
                                showPromptDialog = true
                            }
                            else -> showCreateTeamDialog = true
                        }
                    },
                    active = true,
                    modifier = Modifier.testTag("create_team_button")
                )
            }
        }

        // Top Segmented Capsule Switcher: Squads | MCP | Tools | Skills | Prompts
        item {
            SegmentedCapsuleBar(
                labels = listOf("Squads", "MCP", "Tools", "Skills", "Prompts"),
                selectedIndex = activeSectionIndex,
                onSelect = { activeSectionIndex = it },
                tagPrefix = "teams_hub_tab"
            )
        }

        if (activeSectionIndex == 1) {
            mcpSetupLazyItems(
                workspaceName = activeWorkspaceName,
                workspaceRootPath = activeWorkspacePath,
                externalTools = externalTools,
                probingMcpSlug = probingMcpSlug,
                onQuickOAuthLoginTemplate = { tpl ->
                    val existing = externalTools.firstOrNull { it.slug == tpl.slug }
                    if (tpl.transportType == "MCP_TUNNEL" || tpl.transportType == "LOCAL_ENDPOINT") {
                        configuringMcpTemplate = tpl
                    } else {
                        onStartMcpOAuthLogin(
                            tpl,
                            existing,
                            existing?.endpointUrl?.ifBlank { tpl.endpointUrl } ?: tpl.endpointUrl,
                            "",
                            "",
                            ""
                        )
                    }
                },
                onConfigureTemplate = { tpl -> configuringMcpTemplate = tpl },
                onProbeMcpServer = onProbeMcpServer,
                onDisconnectMcpServer = onDisconnectMcpServer,
                onOpenCustomMcpDialog = { showCustomMcpDialog = true },
                onToggleToolEnabled = onToggleExternalToolEnabled,
                onDeleteTool = onDeleteExternalTool,
                onUseMcpInChat = onUseMcpInChat
            )
        } else if (activeSectionIndex == 2) {
            externalToolsListItems(
                externalTools = externalTools,
                onOpenAddToolDialog = { showAddToolDialog = true },
                onProbeAllTools = onProbeAllExternalTools,
                onInspectTool = { inspectedTool = it },
                onToggleEnabled = onToggleExternalToolEnabled,
                onToggleShared = onToggleExternalToolShared,
                onDeleteTool = onDeleteExternalTool
            )
        } else if (activeSectionIndex == 3) {
            sharedSkillsListItems(
                skills = skills,
                onOpenDownloadDialog = { showDownloadSkillDialog = true },
                onOpenCreateSkillDialog = { showCreateSkillDialog = true },
                onInspectSkill = { inspectedSkill = it },
                onToggleEnabled = onToggleSkillEnabled,
                onToggleShared = onToggleSkillShared,
                onDeleteSkill = onDeleteSkill
            )
        } else if (activeSectionIndex == 4) {
            promptInstructionsListItems(
                instructions = promptInstructions,
                onOpenCreatePromptDialog = {
                    editingPrompt = null
                    showPromptDialog = true
                },
                onEditPrompt = {
                    editingPrompt = it
                    showPromptDialog = true
                },
                onToggleEnabled = onTogglePromptEnabled,
                onToggleShared = onTogglePromptShared,
                onDeletePrompt = onDeletePromptInstruction
            )
        } else if (teams.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.Groups,
                    title = "No Agent Teams",
                    message = "Create a multi-agent team combining Antigravity CLI, OpenCode, or ACP workers.",
                    actionLabel = "Create Team",
                    onAction = { showCreateTeamDialog = true }
                )
            }
        } else if (activeTeam != null) {
            // Horizontal Team Selector Pills (48.dp touch target)
            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    items(teams, key = { it.id }) { team ->
                        val isSelected = team.id == activeTeam.id
                        Surface(
                            shape = RoundedCornerShape(NexaRadius.pill),
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainer,
                            border = BorderStroke(
                                NexaBorder.hairline,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                .clip(RoundedCornerShape(NexaRadius.pill))
                                .clickable { selectedTeamId = team.id }
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = team.name,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }
            }

            // Focused Team Overview + Tactile Mode Switcher + Direct Chat & Delete Controls
            val members = allAgents.filter { it.teamId == activeTeam.id }
            val currentMode = runCatching { OrchestrationMode.valueOf(activeTeam.orchestrationMode) }
                .getOrDefault(OrchestrationMode.HYBRID)

            item {
                BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(NexaSpacing.xxs)) {
                            Text(
                                text = if (activeTeam.isTemplate) "TEMPLATE SQUAD" else "CUSTOM SQUAD",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                            Text(activeTeam.name, style = MaterialTheme.typography.headlineSmall)
                            Text(
                                text = activeTeam.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(NexaSpacing.xs))
                        Row(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xsPlus)) {
                            TactileGlassCircleButton(
                                icon = Icons.Outlined.PersonAdd,
                                contentDescription = "Add agent to ${activeTeam.name}",
                                onClick = { addAgentTargetTeamId = activeTeam.id },
                                size = NexaTouchTarget.minSize,
                                modifier = Modifier.testTag("add_agent_to_${activeTeam.id}")
                            )
                            TactileGlassCircleButton(
                                icon = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete squad ${activeTeam.name}",
                                onClick = { teamPendingDelete = activeTeam },
                                size = NexaTouchTarget.minSize,
                                tint = nexaColors.danger,
                                accentColor = nexaColors.danger,
                                modifier = Modifier.testTag("delete_team_${activeTeam.id}")
                            )
                        }
                    }

                    Spacer(Modifier.height(NexaSpacing.md))

                    SegmentedCapsuleBar(
                        labels = OrchestrationMode.entries.map { it.label },
                        selectedIndex = currentMode.ordinal,
                        onSelect = { idx -> onUpdateTeamMode(activeTeam, OrchestrationMode.entries[idx]) },
                        tagPrefix = "team_mode"
                    )

                    Spacer(Modifier.height(NexaSpacing.sm))

                    Button(
                        onClick = { onChatWithTeam(activeTeam.id) },
                        shape = RoundedCornerShape(NexaRadius.md),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("chat_with_team_${activeTeam.id}")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Chat,
                            contentDescription = null,
                            modifier = Modifier.size(NexaIconSize.sm)
                        )
                        Spacer(Modifier.width(NexaSpacing.xs))
                        Text("Open Squad Chat")
                    }
                }
            }

            // 2-Column Agent Roster Bento Grid (Tap any tile for structured Agent Detail BottomSheet)
            if (members.isEmpty()) {
                item {
                    EmptyStatePanel(
                        icon = Icons.Outlined.SmartToy,
                        title = "No Agents Assigned",
                        message = "Tap + above to assign a Coordinator, Developer, Reviewer, or Tester instance to this team."
                    )
                }
            } else {
                val pairs = members.chunked(2)
                items(pairs.size) { rowIdx ->
                    val pair = pairs[rowIdx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                    ) {
                        pair.forEach { agent ->
                            val rt = runtimes.firstOrNull { it.id == agent.runtimeId }
                            val isCoord = agent.role == AgentRole.COORDINATOR.name
                            BentoTile(
                                accentBorder = if (isCoord) MaterialTheme.colorScheme.primary else null,
                                onClick = { inspectedAgent = agent },
                                modifier = Modifier.weight(1f)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(NexaSpacing.xxl)
                                            .clip(CircleShape)
                                            .background(
                                                if (isCoord) MaterialTheme.colorScheme.primaryContainer
                                                else MaterialTheme.colorScheme.surfaceContainerHigh
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.SmartToy,
                                            contentDescription = null,
                                            tint = if (isCoord) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(NexaIconSize.sm)
                                        )
                                    }
                                    IconButton(
                                        onClick = { onRemoveAgent(agent.id) },
                                        modifier = Modifier.size(NexaTouchTarget.minSize)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.DeleteOutline,
                                            contentDescription = "Remove ${agent.name}",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(NexaIconSize.sm)
                                        )
                                    }
                                }

                                Spacer(Modifier.height(NexaSpacing.sm))

                                Text(
                                    text = agent.role,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (isCoord) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = agent.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                val boundEp = if (agent.runtimeId == "rt_custom_api") {
                                    agent.customEndpointId?.let { eid -> customEndpoints.firstOrNull { it.id == eid } }
                                        ?: customEndpoints.firstOrNull { it.isDefault }
                                } else null
                                val rtSubtitle = when {
                                    agent.runtimeId == "rt_custom_api" && boundEp != null -> "API: ${boundEp.name}"
                                    agent.runtimeId == "rt_custom_api" -> "Custom HTTP API"
                                    else -> rt?.displayName ?: agent.runtimeId
                                }
                                Text(
                                    text = rtSubtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(NexaSpacing.xs))
                                StatusDotLabel(
                                    label = agent.status.lowercase(),
                                    color = if (agent.status == "RUNNING") nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (pair.size == 1) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    if (showCreateTeamDialog) {
        var name by remember { mutableStateOf("") }
        var desc by remember { mutableStateOf("") }
        var mode by remember { mutableStateOf(OrchestrationMode.HYBRID) }
        AlertDialog(
            onDismissRequest = { showCreateTeamDialog = false },
            title = { Text("Create AI Team") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Team Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = desc,
                        onValueChange = { desc = it },
                        label = { Text("Purpose") },
                        modifier = Modifier.fillMaxWidth()
                    )
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(OrchestrationMode.entries) { m ->
                            FilterChip(selected = m == mode, onClick = { mode = m }, label = { Text(m.label) })
                        }
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank()) {
                        onCreateTeam(name, desc, mode, 2)
                        showCreateTeamDialog = false
                    }
                }) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreateTeamDialog = false }) { Text("Cancel") }
            }
        )
    }

    teamPendingDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { teamPendingDelete = null },
            title = { Text("Delete Squad Permanently?") },
            text = {
                Text("Squad '${target.name}' and all its assigned agent instances will be removed permanently.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteTeam(target)
                        teamPendingDelete = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = nexaColors.danger,
                        contentColor = nexaColors.onDanger
                    ),
                    modifier = Modifier
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("confirm_delete_team_button")
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { teamPendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    addAgentTargetTeamId?.let { targetTeamId ->
        var name by remember { mutableStateOf("") }
        var role by remember { mutableStateOf(AgentRole.DEVELOPER) }
        var runtimeId by remember(runtimes) {
            mutableStateOf(
                runtimes.firstOrNull { it.id == "rt_opencode" }?.id
                    ?: runtimes.firstOrNull()?.id
                    ?: "rt_opencode"
            )
        }
        var selectedEndpointId by remember(customEndpoints) {
            mutableStateOf(customEndpoints.firstOrNull { it.isDefault }?.id ?: customEndpoints.firstOrNull()?.id)
        }
        var modelLabel by remember { mutableStateOf("Runtime default") }
        val selectedRuntime = runtimes.firstOrNull { it.id == runtimeId }
        val isCustomApiSelected = runtimeId == "rt_custom_api"
        val selectedEndpoint = selectedEndpointId?.let { eid -> customEndpoints.firstOrNull { it.id == eid } }

        AlertDialog(
            onDismissRequest = { addAgentTargetTeamId = null },
            title = { Text("Add Agent Instance") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Agent Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Role", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(AgentRole.entries) { r ->
                            FilterChip(selected = r == role, onClick = { role = r }, label = { Text(r.label) })
                        }
                    }
                    Text("Runtime", style = MaterialTheme.typography.labelLarge)
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(runtimes) { rt ->
                            FilterChip(
                                selected = rt.id == runtimeId,
                                onClick = {
                                    runtimeId = rt.id
                                    if (rt.id == "rt_custom_api" && selectedEndpoint != null && selectedEndpoint.defaultModel.isNotBlank()) {
                                        modelLabel = selectedEndpoint.defaultModel
                                    }
                                },
                                label = { Text(rt.displayName) }
                            )
                        }
                    }
                    if (isCustomApiSelected) {
                        Text("Custom HTTP API Endpoint:", style = MaterialTheme.typography.labelLarge)
                        if (customEndpoints.isEmpty()) {
                            Text(
                                text = "Belum ada Custom Endpoint. Tambahkan dulu di Settings -> Custom AI Endpoints.",
                                style = MaterialTheme.typography.bodySmall,
                                color = nexaColors.warning
                            )
                        } else {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                items(customEndpoints, key = { it.id }) { ep ->
                                    FilterChip(
                                        selected = ep.id == selectedEndpointId,
                                        onClick = {
                                            selectedEndpointId = ep.id
                                            if (ep.defaultModel.isNotBlank()) {
                                                modelLabel = ep.defaultModel
                                            }
                                        },
                                        label = { Text(ep.name) }
                                    )
                                }
                            }
                        }
                    }
                    selectedRuntime?.let { rt ->
                        Text(
                            text = rt.authGuidance,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text("Model AI", style = MaterialTheme.typography.labelLarge)
                    val epModels = selectedEndpointId?.let { discoveredEndpointModels[it] }.orEmpty()
                    val addPresets = remember(runtimeId, selectedEndpointId, discoveredOpenCodeModels, epModels) {
                        val isOpenCode = runtimeId.contains("opencode", ignoreCase = true)
                        buildList {
                            add("Runtime default")
                            if (isCustomApiSelected) {
                                selectedEndpoint?.defaultModel?.takeIf { it.isNotBlank() }?.let { add(it) }
                                addAll(epModels)
                                add("gpt-4o")
                                add("claude-sonnet-4-5")
                                add("gemini-2.5-pro")
                                add("deepseek-chat")
                            } else if (isOpenCode) {
                                addAll(discoveredOpenCodeModels)
                                add("opencode/big-pickle")
                                add("gemini-2.5-pro")
                                add("gemini-2.5-flash")
                                add("claude-sonnet-4-5")
                                add("gpt-4.1")
                                add("deepseek-r1")
                            } else {
                                add("gemini-2.5-pro")
                                add("gemini-2.5-flash")
                                add("claude-sonnet-4-5")
                                add("gpt-4.1")
                            }
                        }.distinct()
                    }
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(addPresets) { preset ->
                            FilterChip(
                                selected = modelLabel.equals(preset, ignoreCase = true),
                                onClick = { modelLabel = preset },
                                label = { Text(preset, maxLines = 1) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = modelLabel,
                        onValueChange = { modelLabel = it },
                        label = { Text("Model ID (contoh: gemini-2.5-pro)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (name.isNotBlank() && runtimeId.isNotBlank()) {
                        onAddAgent(
                            targetTeamId,
                            name,
                            role,
                            runtimeId,
                            modelLabel,
                            DeviceAccessMode.WORKSPACE_ONLY,
                            if (isCustomApiSelected) selectedEndpointId else null
                        )
                        addAgentTargetTeamId = null
                    }
                }) { Text("Add Agent") }
            },
            dismissButton = {
                TextButton(onClick = { addAgentTargetTeamId = null }) { Text("Cancel") }
            }
        )
    }

    inspectedAgent?.let { agent ->
        val rt = runtimes.firstOrNull { it.id == agent.runtimeId }
        var modelDraft by remember(agent.id, agent.modelLabel, agent.customEndpointId) { mutableStateOf(agent.modelLabel) }
        val isOpenCodeAgent = agent.runtimeId.contains("opencode", ignoreCase = true)
        val isCustomApiAgent = agent.runtimeId == "rt_custom_api"
        val boundEndpointId = agent.customEndpointId
            ?: customEndpoints.firstOrNull { it.isDefault }?.id
            ?: customEndpoints.firstOrNull()?.id
        val boundEndpoint = boundEndpointId?.let { eid -> customEndpoints.firstOrNull { it.id == eid } }
        val epModels = boundEndpointId?.let { discoveredEndpointModels[it] }.orEmpty()
        val modelPresets = remember(agent.runtimeId, boundEndpointId, discoveredOpenCodeModels, epModels) {
            buildList {
                add("Runtime default")
                if (isCustomApiAgent) {
                    boundEndpoint?.defaultModel?.takeIf { it.isNotBlank() }?.let { add(it) }
                    addAll(epModels)
                    add("gpt-4o")
                    add("claude-sonnet-4-5")
                    add("gemini-2.5-pro")
                    add("deepseek-chat")
                } else if (isOpenCodeAgent) {
                    addAll(discoveredOpenCodeModels)
                    add("opencode/big-pickle")
                    add("gemini-2.5-pro")
                    add("gemini-2.5-flash")
                    add("claude-sonnet-4-5")
                    add("gpt-4.1")
                    add("deepseek-r1")
                } else {
                    add("gemini-2.5-pro")
                    add("gemini-2.5-flash")
                    add("claude-sonnet-4-5")
                    add("gpt-4.1")
                }
            }.distinct()
        }
        ModalBottomSheet(
            onDismissRequest = { inspectedAgent = null },
            containerColor = MaterialTheme.colorScheme.surface,
            contentColor = MaterialTheme.colorScheme.onSurface
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = NexaSpacing.md)
                    .padding(bottom = NexaSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(agent.name, style = MaterialTheme.typography.headlineSmall)
                        Text(
                            text = "${agent.role} · ${agent.modelLabel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusDotLabel(
                        label = agent.status.lowercase(),
                        color = if (agent.status == "RUNNING") nexaColors.success else MaterialTheme.colorScheme.primary
                    )
                }

                Text(
                    text = "Pilih Runtime Agent (CLI atau Custom API)",
                    style = MaterialTheme.typography.labelLarge
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(runtimes) { candidateRt ->
                        FilterChip(
                            selected = candidateRt.id == agent.runtimeId,
                            onClick = {
                                val nextEpId = if (candidateRt.id == "rt_custom_api") boundEndpointId else null
                                onUpdateAgentRuntimeAndEndpoint(agent, candidateRt.id, nextEpId)
                                inspectedAgent = agent.copy(runtimeId = candidateRt.id, customEndpointId = nextEpId)
                            },
                            label = { Text(candidateRt.displayName) }
                        )
                    }
                }

                if (isCustomApiAgent) {
                    Text(
                        text = "Pilih Custom HTTP API Endpoint:",
                        style = MaterialTheme.typography.labelLarge
                    )
                    if (customEndpoints.isEmpty()) {
                        Text(
                            text = "Belum ada Custom Endpoint. Tambahkan di Settings -> Custom AI Endpoints.",
                            style = MaterialTheme.typography.bodySmall,
                            color = nexaColors.warning
                        )
                    } else {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(customEndpoints, key = { it.id }) { ep ->
                                FilterChip(
                                    selected = ep.id == boundEndpointId,
                                    onClick = {
                                        onUpdateAgentRuntimeAndEndpoint(agent, "rt_custom_api", ep.id)
                                        val nextModel = ep.defaultModel.ifBlank { agent.modelLabel }
                                        inspectedAgent = agent.copy(
                                            runtimeId = "rt_custom_api",
                                            customEndpointId = ep.id,
                                            modelLabel = nextModel
                                        )
                                        modelDraft = nextModel
                                    },
                                    label = { Text(ep.name) }
                                )
                            }
                        }
                        if (boundEndpointId != null) {
                            OutlinedButton(
                                onClick = { onTestCustomEndpoint(boundEndpointId) },
                                enabled = testingEndpointId == null,
                                shape = RoundedCornerShape(NexaRadius.pill),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                    .testTag("teams_fetch_endpoint_models_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Refresh,
                                    contentDescription = "Ambil daftar model endpoint",
                                    modifier = Modifier.size(NexaIconSize.sm)
                                )
                                Spacer(Modifier.width(NexaSpacing.xs))
                                Text(
                                    if (testingEndpointId == boundEndpointId) "Mengambil model dari endpoint..."
                                    else "Ambil Daftar Model Endpoint (${epModels.size})"
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Ganti Model AI",
                    style = MaterialTheme.typography.labelLarge
                )
                if (isOpenCodeAgent) {
                    OutlinedButton(
                        onClick = onScanAvailableModels,
                        enabled = !isScanningModels,
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("teams_scan_models_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = "Scan model OpenCode",
                            modifier = Modifier.size(NexaIconSize.sm)
                        )
                        Spacer(Modifier.width(NexaSpacing.xs))
                        Text(
                            if (isScanningModels) "Memindai model dari OpenCode CLI..."
                            else "Scan Model dari OpenCode CLI (${discoveredOpenCodeModels.size})"
                        )
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(modelPresets) { preset ->
                        FilterChip(
                            selected = modelDraft.equals(preset, ignoreCase = true),
                            onClick = { modelDraft = preset },
                            label = { Text(preset, maxLines = 1) }
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = modelDraft,
                        onValueChange = { modelDraft = it },
                        label = { Text("Model ID") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("teams_agent_model_input")
                    )
                    Button(
                        onClick = {
                            val normalized = modelDraft.trim().ifBlank { "Runtime default" }
                            onUpdateAgentModel(agent, normalized)
                            inspectedAgent = agent.copy(modelLabel = normalized)
                        },
                        shape = RoundedCornerShape(NexaRadius.md),
                        modifier = Modifier
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("teams_save_agent_model_button")
                    ) {
                        Text("Simpan")
                    }
                }

                PrecisionSectionGroup {
                    AgentDetailKvRow("Runtime", rt?.displayName ?: agent.runtimeId)
                    if (isCustomApiAgent && boundEndpoint != null) {
                        PrecisionHairlineDivider()
                        AgentDetailKvRow("Custom Endpoint", "${boundEndpoint.name} (${boundEndpoint.providerFormat}) · ${boundEndpoint.baseUrl}")
                    }
                    PrecisionHairlineDivider()
                    AgentDetailKvRow("Protocol", "${rt?.protocolType ?: "ACP"} (${rt?.executableCommand.orEmpty()} ${rt?.acpArgs.orEmpty()}".trim() + ")")
                    PrecisionHairlineDivider()
                    AgentDetailKvRow("Auth State", rt?.authState ?: "UNKNOWN")
                    PrecisionHairlineDivider()
                    AgentDetailKvRow("Permission Scope", agent.permissionMode)
                    PrecisionHairlineDivider()
                    AgentDetailKvRow("Last Activity", agent.lastActivitySummary.ifBlank { "Idle" })
                    if (rt != null) {
                        PrecisionHairlineDivider()
                        AgentDetailKvRow(
                            "Capabilities",
                            "ACP=${rt.supportsAcp} · Resume=${rt.supportsSessionResume} · Image=${rt.supportsImageInput} · MCP=${rt.supportsExternalMcpTools}"
                        )
                    }
                    PrecisionHairlineDivider()
                    AgentDetailKvRow(
                        "ACP Protocol Script",
                        if (agent.customAcpScript.isNotBlank()) "Custom Script Active (${agent.customAcpScript.lines().size} baris)"
                        else "Default Runtime Template (${agent.runtimeId})"
                    )
                }

                OutlinedButton(
                    onClick = { editingAcpAgent = agent },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("teams_edit_agent_acp_script_button")
                ) {
                    Text(
                        if (agent.customAcpScript.isNotBlank()) "Edit Script Protocol ACP (Kustom Aktif)"
                        else "Edit Script Protocol ACP / CLI"
                    )
                }

                Button(
                    onClick = { inspectedAgent = null },
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                ) {
                    Text("Close")
                }
            }
        }
    }

    editingAcpAgent?.let { acpTarget ->
        AcpProtocolScriptEditorDialog(
            agent = acpTarget,
            onSaveScript = { target, newScript ->
                onUpdateAgentAcpScript(target, newScript)
                if (inspectedAgent?.id == target.id) {
                    inspectedAgent = target.copy(customAcpScript = newScript)
                }
            },
            onTestScript = { target, draftScript, onResult ->
                onTestAgentAcpScript(target, draftScript, onResult)
            },
            onDismiss = { editingAcpAgent = null }
        )
    }

    if (showDownloadSkillDialog) {
        DownloadSkillUrlDialog(
            onDismiss = { showDownloadSkillDialog = false },
            onConfirm = onDownloadSkillFromUrl
        )
    }

    if (showCreateSkillDialog) {
        CreateCustomSkillDialog(
            onDismiss = { showCreateSkillDialog = false },
            onConfirm = onCreateCustomSkill
        )
    }

    inspectedSkill?.let { skill ->
        SkillDetailBottomSheet(
            skill = skill,
            onDismiss = { inspectedSkill = null }
        )
    }

    if (showPromptDialog) {
        EditPromptInstructionDialog(
            initial = editingPrompt,
            onDismiss = { showPromptDialog = false },
            onConfirm = onSavePromptInstruction
        )
    }

    if (showAddToolDialog) {
        AddExternalToolDialog(
            onDismiss = { showAddToolDialog = false },
            onConfirm = onAddExternalTool
        )
    }

    inspectedTool?.let { tool ->
        ExternalToolDetailBottomSheet(
            tool = tool,
            onProbeTool = onProbeExternalTool,
            onDownloadLinkedSkill = onDownloadSkillFromUrl,
            onDismiss = { inspectedTool = null }
        )
    }

    configuringMcpTemplate?.let { tpl ->
        val existing = externalTools.firstOrNull { it.slug == tpl.slug }
        ConfigureMcpTemplateDialog(
            template = tpl,
            existingTool = existing,
            workspaceName = activeWorkspaceName,
            onDismiss = { configuringMcpTemplate = null },
            onStartOAuthLogin = { endpointUrl, clientId, clientSecret ->
                onStartMcpOAuthLogin(tpl, existing, endpointUrl, clientId, clientSecret, "")
                configuringMcpTemplate = null
            },
            onSaveTokenOrEndpoint = { endpointUrl, bearerToken ->
                onStartMcpOAuthLogin(tpl, existing, endpointUrl, "", "", bearerToken)
                configuringMcpTemplate = null
            }
        )
    }

    if (showCustomMcpDialog) {
        AddCustomMcpDialog(
            onDismiss = { showCustomMcpDialog = false },
            onConfirmRemote = { name, transportType, endpointUrl, bearerToken, clientId, headers, desc, startOAuth ->
                onAddCustomRemoteMcpServer(name, transportType, endpointUrl, bearerToken, clientId, headers, desc, startOAuth)
                showCustomMcpDialog = false
            },
            onConfirmStdio = { name, binary, args, envVar, desc ->
                onAddCustomMcpServer(name, binary, args, envVar, desc)
                showCustomMcpDialog = false
            }
        )
    }
}

@Composable
private fun AgentDetailKvRow(label: String, value: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
