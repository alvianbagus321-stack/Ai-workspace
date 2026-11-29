package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import com.example.core.database.ApprovalRequestEntity
import com.example.core.database.ExecutionEventEntity
import com.example.core.database.TaskEntity
import com.example.core.database.WorkspaceEntity
import com.example.core.model.AgentPermissionPreset
import com.example.core.model.DeviceAccessMode
import com.example.core.model.TaskStatus
import com.example.execution.termux.BridgeHealthResponse
import com.example.execution.termux.TermuxEnvironmentStatus
import com.example.orchestration.OrchestrationRunState
import com.example.ui.components.BentoTile
import com.example.ui.components.OrchestrationCoreStage
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCapsuleScrubber
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoMetricStyle
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HomeDashboardScreen(
    workspaces: List<WorkspaceEntity>,
    runtimes: List<AgentRuntimeEntity>,
    agents: List<AgentEntity>,
    tasks: List<TaskEntity>,
    pendingApprovals: List<ApprovalRequestEntity>,
    recentEvents: List<ExecutionEventEntity>,
    termuxStatus: TermuxEnvironmentStatus,
    bridgeHealth: BridgeHealthResponse,
    runState: OrchestrationRunState,
    accessMode: DeviceAccessMode,
    permissionPreset: AgentPermissionPreset = AgentPermissionPreset.ASK_PERMISSION,
    maxConcurrency: Int = 2,
    onSetMaxConcurrency: (Int) -> Unit = {},
    onSelectPermissionPreset: (AgentPermissionPreset) -> Unit = {},
    onOpenAgentChat: () -> Unit = {},
    onQuickDispatchToWorkspace: (workspace: WorkspaceEntity, prompt: String, agentId: String?) -> Unit = { _, _, _ -> },
    onOpenWorkspaceMcpSetup: (workspaceId: String) -> Unit = {},
    onOpenUsageGuide: () -> Unit = {},
    onRefreshBridge: () -> Unit,
    onOpenWorkspace: (String) -> Unit,
    onNavigateToTeams: () -> Unit,
    onNavigateToActivity: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onRequestStopAll: () -> Unit,
    contentPadding: PaddingValues
) {
    val nexaColors = LocalNexaColors.current
    val completedTasks = tasks.count { it.status == TaskStatus.COMPLETED.name }
    val activeAgents = agents.count {
        it.status == "RUNNING" || it.status == "PLANNING" || it.status == "WAITING_APPROVAL"
    }
    var selectedWorkspaceId by remember(workspaces) {
        mutableStateOf(workspaces.firstOrNull()?.id)
    }
    val featuredWorkspace = workspaces.firstOrNull { it.id == selectedWorkspaceId } ?: workspaces.firstOrNull()
    var selectedBotAgentId by remember { mutableStateOf<String?>(null) }
    var quickPrompt by remember { mutableStateOf("") }
    var showProjectPickerDialog by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.lg)
    ) {
        // 1. Minimal Studio Top Chrome (Title + Circular Tactile Glass Controls)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "NEXA AGENT HUB",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (runState.isRunning) runState.currentStage.label else "AI Agent Bot",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    TactileGlassCircleButton(
                        icon = Icons.Outlined.HelpOutline,
                        contentDescription = "Panduan Cara Pakai & Setup",
                        onClick = onOpenUsageGuide,
                        size = 48.dp,
                        modifier = Modifier.testTag("home_open_guide_button")
                    )
                    TactileGlassCircleButton(
                        icon = Icons.Outlined.Refresh,
                        contentDescription = "Probe Termux bridge",
                        onClick = onRefreshBridge,
                        size = 48.dp,
                        modifier = Modifier.testTag("refresh_bridge_button")
                    )
                    TactileGlassCircleButton(
                        icon = Icons.Outlined.PowerSettingsNew,
                        contentDescription = "Emergency Stop All",
                        onClick = onRequestStopAll,
                        size = 48.dp,
                        active = runState.isRunning || pendingApprovals.isNotEmpty(),
                        tint = nexaColors.danger,
                        accentColor = nexaColors.danger,
                        modifier = Modifier.testTag("home_stop_all_button")
                    )
                }
            }
        }

        // 1B. Chat-First AI Agent Bot Command Center (Project Directory + Agent Selector + Quick Input + MCP Templates)
        item {
            BentoTile(
                highlighted = true,
                accentBorder = MaterialTheme.colorScheme.primary,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "AI CHAT / AGENT BOT",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Suruh Agent di Direktori Proyek",
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    StatusDotLabel(
                        label = permissionPreset.shortLabel,
                        color = when (permissionPreset) {
                            AgentPermissionPreset.SANDBOXED -> nexaColors.success
                            AgentPermissionPreset.ASK_PERMISSION -> MaterialTheme.colorScheme.primary
                            AgentPermissionPreset.FULL_ACCESS -> nexaColors.warning
                        }
                    )
                }

                Spacer(Modifier.height(NexaSpacing.xs))

                // 1) Active Project Directory Selector Pill
                Surface(
                    shape = RoundedCornerShape(NexaRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    border = BorderStroke(NexaBorder.hairline, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(NexaRadius.md))
                        .clickable {
                            if (workspaces.size > 1) {
                                showProjectPickerDialog = true
                            } else {
                                onOpenAgentChat()
                            }
                        }
                        .testTag("home_select_project_directory")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(NexaIconSize.sm)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Direktori Proyek: ${featuredWorkspace?.name ?: "Starter Project"}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = featuredWorkspace?.rootPath ?: "/files/workspaces/starter",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Text(
                            text = if (workspaces.size > 1) "Ganti ▾" else "Aktif",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Spacer(Modifier.height(NexaSpacing.sm))

                // Action Buttons: Open Multi-Session Chat & 1-Tap MCP Templates (Canva, GitHub, dll.)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                ) {
                    Button(
                        onClick = onOpenAgentChat,
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("home_open_agent_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.Chat,
                            contentDescription = null,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Buka Sesi Chat", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    FilledTonalButton(
                        onClick = {
                            if (featuredWorkspace != null) {
                                onOpenWorkspaceMcpSetup(featuredWorkspace.id)
                            } else {
                                onNavigateToTeams()
                            }
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("home_open_mcp_setup_button")
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Extension,
                            contentDescription = null,
                            modifier = Modifier.size(NexaIconSize.xs)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("MCP (Canva/GitHub)", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }

                Spacer(Modifier.height(NexaSpacing.sm))
                Text(
                    text = "Izin Agent: ${permissionPreset.summary}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(NexaSpacing.xs))
                SegmentedCapsuleBar(
                    labels = AgentPermissionPreset.entries.map { it.shortLabel },
                    selectedIndex = permissionPreset.ordinal,
                    onSelect = { idx -> onSelectPermissionPreset(AgentPermissionPreset.entries[idx]) },
                    tagPrefix = "home_permission_preset"
                )
            }
        }

        // 2. Sculptural Orchestration Core Stage (Radial Loop Instrument + Asymmetric Telemetry Pills)
        item {
            OrchestrationCoreStage(
                activeAgents = activeAgents,
                totalAgents = agents.size,
                currentStage = runState.currentStage,
                isRunning = runState.isRunning,
                bridgeConnected = bridgeHealth.connected,
                bridgePort = bridgeHealth.port,
                accessMode = accessMode,
                deviceAbi = termuxStatus.devicePrimaryAbi,
                onProbeBridge = onRefreshBridge,
                onOpenSettings = onNavigateToSettings
            )
        }

        // 3. Tactile Hardware Control Row (Circular Access Trigger + Interactive Glass Concurrency Scrubber)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
            ) {
                TactileGlassCircleButton(
                    icon = Icons.Outlined.Shield,
                    contentDescription = "Open Device Access Center",
                    onClick = onNavigateToSettings,
                    size = 54.dp,
                    active = accessMode != DeviceAccessMode.WORKSPACE_ONLY,
                    modifier = Modifier.testTag("quick_open_settings")
                )
                TactileGlassCapsuleScrubber(
                    value = maxConcurrency,
                    minValue = 1,
                    maxValue = 6,
                    label = "Max Parallel Agents",
                    trailingIcon = Icons.Outlined.Memory,
                    onValueChange = onSetMaxConcurrency,
                    valueFormatter = { "${it}x" },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // 4. Asymmetric Spatial Bento Grid (Tall Featured Workspace + Two Stacked Modular Tiles)
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
            ) {
                // Left Dominant Featured Workspace Tile
                BentoTile(
                    highlighted = true,
                    onClick = featuredWorkspace?.let { ws -> { onOpenWorkspace(ws.id) } },
                    modifier = Modifier
                        .weight(1.18f)
                        .fillMaxHeight()
                        .then(
                            if (featuredWorkspace != null) {
                                Modifier.testTag("home_workspace_card_${featuredWorkspace.id}")
                            } else Modifier
                        )
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.FolderOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(NexaIconSize.md)
                            )
                        }
                        if (featuredWorkspace != null) {
                            StatusDotLabel(
                                label = if (featuredWorkspace.isGitRepo) "Git" else "Local",
                                color = if (featuredWorkspace.isGitRepo) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(Modifier.height(NexaSpacing.lg))

                    Text(
                        text = "PRIMARY WORKSPACE",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = featuredWorkspace?.name ?: "No Workspace",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = featuredWorkspace?.rootPath?.substringAfterLast("/") ?: "Create one in Projects",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(Modifier.weight(1f))
                    Spacer(Modifier.height(NexaSpacing.sm))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Chat & Plan · $completedTasks/${tasks.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                                contentDescription = "Open workspace",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(NexaIconSize.xs)
                            )
                        }
                    }
                }

                // Right Stacked Compact Bento Tiles (Teams & Approval Gates)
                Column(
                    modifier = Modifier.weight(0.82f),
                    verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                ) {
                    BentoTile(
                        onClick = onNavigateToTeams,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("quick_open_teams")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Groups,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(NexaIconSize.md)
                            )
                            Text(
                                text = agents.size.toString(),
                                style = MonoMetricStyle,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(Modifier.height(NexaSpacing.sm))
                        Text("AI Teams", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "${runtimes.count { it.installed }} CLI ready",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    val hasGates = pendingApprovals.isNotEmpty()
                    BentoTile(
                        highlighted = hasGates,
                        accentBorder = if (hasGates) MaterialTheme.colorScheme.primary else null,
                        onClick = onNavigateToActivity,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = if (hasGates) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(NexaIconSize.md)
                            )
                            Text(
                                text = pendingApprovals.size.toString(),
                                style = MonoMetricStyle,
                                color = if (hasGates) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Spacer(Modifier.height(NexaSpacing.sm))
                        Text("Gates", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = if (hasGates) "Review now" else "All clear",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (hasGates) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 5. Additional Workspaces Horizontal Dock (only when >1 workspace)
        if (workspaces.size > 1) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    SectionHeader(title = "Other Projects")
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)) {
                        items(workspaces.drop(1), key = { it.id }) { ws ->
                            BentoTile(
                                onClick = { onOpenWorkspace(ws.id) },
                                modifier = Modifier
                                    .width(184.dp)
                                    .testTag("home_workspace_card_${ws.id}")
                            ) {
                                Text(
                                    text = ws.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = ws.rootPath.substringAfterLast("/"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Clean Unboxed CLI Runtimes Strip (No Heavy Card Container)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                SectionHeader(
                    title = "CLI Runtimes",
                    subtitle = if (bridgeHealth.connected) "Bridge verified on 127.0.0.1:${bridgeHealth.port}" else "Start Termux loopback bridge to inspect binaries"
                )
                Column(modifier = Modifier.fillMaxWidth()) {
                    if (runtimes.isEmpty()) {
                        Text(
                            text = "No runtimes seeded yet.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = NexaSpacing.xs)
                        )
                    } else {
                        runtimes.forEachIndexed { idx, rt ->
                            if (idx > 0) PrecisionHairlineDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Terminal,
                                    contentDescription = null,
                                    tint = if (rt.installed) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(NexaIconSize.sm)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = rt.displayName,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${if (rt.supportsAcp) "ACP" else "PTY"} · ${rt.statusNote}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                StatusDotLabel(
                                    label = if (rt.installed) "Ready" else "Offline",
                                    color = if (rt.installed) nexaColors.success else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        // 7. Minimal Unboxed Telemetry Feed
        if (recentEvents.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    SectionHeader(
                        title = "Telemetry",
                        action = { TextButton(onClick = onNavigateToActivity) { Text("Timeline") } }
                    )
                    recentEvents.take(4).forEachIndexed { idx, ev ->
                        if (idx > 0) PrecisionHairlineDivider()
                        val timeStr = SimpleDateFormat("HH:mm", Locale.US).format(Date(ev.timestamp))
                        val dotColor = when (ev.status) {
                            "SUCCEEDED" -> nexaColors.success
                            "DENIED", "FAILED", "CANCELLED" -> nexaColors.danger
                            else -> MaterialTheme.colorScheme.primary
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
                        ) {
                            Text(
                                text = timeStr,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = ev.title,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            StatusDotLabel(label = ev.status.lowercase(), color = dotColor)
                        }
                    }
                }
            }
        }
    }

    if (showProjectPickerDialog) {
        AlertDialog(
            onDismissRequest = { showProjectPickerDialog = false },
            title = { Text("Pilih Direktori Proyek") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    workspaces.forEach { ws ->
                        val isSelected = ws.id == featuredWorkspace?.id
                        Surface(
                            shape = RoundedCornerShape(NexaRadius.md),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(NexaRadius.md))
                                .clickable {
                                    selectedWorkspaceId = ws.id
                                    showProjectPickerDialog = false
                                }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = ws.name,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = ws.rootPath,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showProjectPickerDialog = false }) {
                    Text("Tutup")
                }
            }
        )
    }
}
