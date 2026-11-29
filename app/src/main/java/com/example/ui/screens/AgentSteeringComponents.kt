package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AltRoute
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material.icons.outlined.AccountTree
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Cancel
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LowPriority
import androidx.compose.material.icons.outlined.Pause
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.Videocam
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.AgentEntity
import com.example.core.database.AgentMessageEntity
import com.example.core.database.ChatSessionEntity
import com.example.core.database.ExternalToolEntity
import com.example.core.model.ActiveAgentVisualStatus
import com.example.core.model.AgentPermissionPreset
import com.example.core.model.MessageType
import com.example.core.model.TaskPriority
import com.example.device.AttachmentKind
import com.example.device.ChatAttachmentItem
import com.example.device.WorkspaceFileNode
import com.example.orchestration.AgentHandoffPackage
import com.example.orchestration.BuiltInSteeringPresets
import com.example.orchestration.OrchestrationRunState
import com.example.orchestration.PlanTaskChangeTag
import com.example.orchestration.PlanVersionSnapshot
import com.example.orchestration.SteeringDeliveryStatus
import com.example.orchestration.SteeringInstructionRecord
import com.example.orchestration.SteeringType
import com.example.orchestration.WorkspaceCheckpointSnapshot
import com.example.ui.components.BentoTile
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.PrecisionSectionGroup
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusChip
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.components.TerminalOutputBlock
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

/**
 * 1. Single-Bar Compact Agent Status Indicator:
 *    Example: "● Atlas Coordinator · Ready · Plan v1"
 *    When tapped, opens the comprehensive AgentWorkspaceControlSheet bottom sheet.
 */
@Composable
fun CompactAgentStatusBar(
    activeAgentName: String,
    activeAgentRole: String,
    sessionTitle: String,
    runState: OrchestrationRunState,
    enabledMcpTools: List<ExternalToolEntity>,
    latestPlanVersionNumber: Int,
    activeConstraintsCount: Int,
    onOpenControlSheet: () -> Unit,
    onOpenPlanSheet: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val enabledMcpNames = remember(enabledMcpTools) { enabledMcpTools.map { it.name } }
    val visualStatus = runState.resolveVisualStatus(enabledMcpNames)

    val statusColor = when (visualStatus) {
        ActiveAgentVisualStatus.PROCESSING -> MaterialTheme.colorScheme.primary
        ActiveAgentVisualStatus.PAUSED -> nexaColors.warning
        ActiveAgentVisualStatus.CONNECTED_TO_MCP -> nexaColors.success
        ActiveAgentVisualStatus.IDLE -> nexaColors.success
    }

    val compactStatusWord = when (visualStatus) {
        ActiveAgentVisualStatus.PAUSED -> "Paused (${runState.currentStage.label})"
        ActiveAgentVisualStatus.PROCESSING -> {
            if (runState.activeJobCount > 1) {
                "${runState.activeJobCount} Parallel Sessions · ${runState.currentStage.label}"
            } else {
                "Processing · ${runState.currentStage.label}"
            }
        }
        ActiveAgentVisualStatus.CONNECTED_TO_MCP -> {
            val mcpLabel = runState.connectedMcpToolLabel
                ?: enabledMcpNames.firstOrNull()
                ?: "MCP"
            if (runState.isRunning) "Running ($mcpLabel)" else "Ready · $mcpLabel"
        }
        ActiveAgentVisualStatus.IDLE -> "Ready"
    }

    val shownAgentName = if (runState.isRunning) runState.activeAgentName else activeAgentName

    Surface(
        shape = RoundedCornerShape(NexaRadius.md),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            width = NexaBorder.hairline,
            color = if (runState.isRunning) {
                statusColor.copy(alpha = 0.65f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NexaRadius.md))
            .clickable { onOpenControlSheet() }
            .testTag("active_agent_status_indicator")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = "$shownAgentName · $compactStatusWord · Plan v$latestPlanVersionNumber",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("active_agent_status_label")
                    )
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (activeConstraintsCount > 0) {
                        Surface(
                            shape = RoundedCornerShape(NexaRadius.pill),
                            color = nexaColors.warning.copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "$activeConstraintsCount Lock",
                                style = MaterialTheme.typography.labelSmall,
                                color = nexaColors.warning,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(NexaRadius.pill),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .clip(RoundedCornerShape(NexaRadius.pill))
                            .clickable { onOpenPlanSheet() }
                            .testTag("run_toolbar_open_plan")
                    ) {
                        Text(
                            text = sessionTitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Icon(
                        imageVector = Icons.Outlined.KeyboardArrowDown,
                        contentDescription = "Buka pengaturan agent dan steering",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (!runState.waitingForSafeBoundaryNote.isNullOrBlank()) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Schedule,
                        contentDescription = null,
                        tint = nexaColors.warning,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = runState.waitingForSafeBoundaryNote,
                        style = MaterialTheme.typography.labelSmall,
                        color = nexaColors.warning,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

/**
 * 2. Comprehensive Agent Status, Steering, Plan & Configuration ModalBottomSheet:
 *    Houses all advanced controls moved off the main chat screen so the chat viewport stays clean
 *    while preserving 100% of Nexa's orchestration and steering capabilities.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AgentWorkspaceControlSheet(
    activeAgentName: String,
    activeAgentRole: String,
    sessions: List<ChatSessionEntity>,
    activeSession: ChatSessionEntity?,
    availableAgents: List<AgentEntity>,
    enabledMcpTools: List<ExternalToolEntity>,
    mcpCount: Int,
    runState: OrchestrationRunState,
    planVersions: List<PlanVersionSnapshot>,
    activeConstraints: List<String>,
    steeringRecords: List<SteeringInstructionRecord>,
    handoffs: List<AgentHandoffPackage>,
    permissionPreset: AgentPermissionPreset,
    onSelectPermissionPreset: (AgentPermissionPreset) -> Unit,
    onSelectSession: (String) -> Unit,
    onOpenNewSessionDialog: () -> Unit,
    onSelectSessionAgent: (AgentEntity?) -> Unit,
    onPauseRun: () -> Unit,
    onResumeRun: () -> Unit,
    onStopRun: () -> Unit,
    onCancelCurrentOperation: () -> Unit,
    onTriggerSteeringAction: (SteeringType, String, AgentEntity?) -> Unit,
    onAuditFolderProject: () -> Unit,
    onRunSafeCalculatorExample: () -> Unit,
    onOpenMcpTab: () -> Unit,
    onOpenFullPlanSheet: () -> Unit,
    onDismiss: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val latestPlan = planVersions.lastOrNull()
    var reassignTargetAgent by remember(availableAgents) {
        mutableStateOf(availableAgents.firstOrNull())
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("agent_workspace_control_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
        ) {
            // Header: Active Agent + Squad + Task Status
            BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "AGENT & SQUAD AKTIF",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = if (runState.isRunning) runState.activeAgentName else activeAgentName,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Squad Mode: $activeAgentRole · Stage: ${runState.currentStage.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StatusDotLabel(
                        label = if (runState.isRunning) {
                            if (runState.isPaused) "Paused" else "Running"
                        } else {
                            "Ready"
                        },
                        color = when {
                            runState.isPaused -> nexaColors.warning
                            runState.isRunning -> MaterialTheme.colorScheme.primary
                            else -> nexaColors.success
                        }
                    )
                }

                // Live Run Execution Controls (Pause / Resume / Stop / Cancel Current Operation)
                Spacer(Modifier.height(NexaSpacing.xs))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (runState.isRunning) {
                        if (runState.isPaused) {
                            Button(
                                onClick = {
                                    onResumeRun()
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(NexaRadius.pill),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sheet_resume_run_button")
                            ) {
                                Icon(Icons.Outlined.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume")
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    onPauseRun()
                                    onDismiss()
                                },
                                shape = RoundedCornerShape(NexaRadius.pill),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("sheet_pause_run_button")
                            ) {
                                Icon(Icons.Outlined.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Pause")
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onCancelCurrentOperation()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(NexaRadius.pill),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = nexaColors.warning),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sheet_cancel_op_button")
                        ) {
                            Icon(Icons.Outlined.Cancel, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel Op")
                        }
                        OutlinedButton(
                            onClick = {
                                onStopRun()
                                onDismiss()
                            },
                            shape = RoundedCornerShape(NexaRadius.pill),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = nexaColors.danger),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sheet_stop_run_button")
                        ) {
                            Icon(Icons.Outlined.PowerSettingsNew, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Stop")
                        }
                    } else {
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onTriggerSteeringAction(
                                    SteeringType.REROUTE,
                                    "Abaikan rencana sebelumnya dan buat rencana baru dengan pendekatan yang lebih sederhana.",
                                    null
                                )
                            },
                            shape = RoundedCornerShape(NexaRadius.pill),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sheet_replan_button")
                        ) {
                            Icon(Icons.AutoMirrored.Outlined.AltRoute, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Replan / Reroute")
                        }
                        OutlinedButton(
                            onClick = {
                                onDismiss()
                                onOpenFullPlanSheet()
                            },
                            shape = RoundedCornerShape(NexaRadius.pill),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("sheet_open_plan_history_button")
                        ) {
                            Icon(Icons.Outlined.AccountTree, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Plan v${latestPlan?.versionNumber ?: runState.currentPlanVersion}")
                        }
                    }
                }
            }

            // Section A: Active Agent & Squad Reassignment
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Pilih Agent / Squad untuk Sesi Ini",
                    style = MaterialTheme.typography.titleSmall
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    item {
                        FilterChip(
                            selected = activeSession?.selectedAgentId == null,
                            onClick = { onSelectSessionAgent(null) },
                            leadingIcon = {
                                Icon(Icons.Outlined.Groups, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("Auto Squad") },
                            modifier = Modifier.testTag("select_agent_auto_squad")
                        )
                    }
                    items(availableAgents, key = { it.id }) { agent ->
                        val isSelected = activeSession?.selectedAgentId == agent.id
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onSelectSessionAgent(agent)
                                reassignTargetAgent = agent
                                if (runState.isRunning) {
                                    onTriggerSteeringAction(
                                        SteeringType.AGENT_REASSIGNMENT,
                                        "Delegasikan dan alihkan task aktif ke ${agent.name} (${agent.role}).",
                                        agent
                                    )
                                }
                            },
                            leadingIcon = {
                                Icon(Icons.Outlined.SmartToy, contentDescription = null, modifier = Modifier.size(16.dp))
                            },
                            label = { Text("${agent.name} (${agent.role.lowercase()})") },
                            modifier = Modifier.testTag("select_agent_${agent.id}")
                        )
                    }
                }
            }

            // Section B: Chat Sessions Switcher
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Sesi Percakapan", style = MaterialTheme.typography.titleSmall)
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenNewSessionDialog()
                        },
                        modifier = Modifier.testTag("chat_add_session_chip")
                    ) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Sesi Baru")
                    }
                }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(sessions, key = { it.id }) { session ->
                        val isSelected = session.id == activeSession?.id
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                onSelectSession(session.id)
                                onDismiss()
                            },
                            label = { Text(session.title) },
                            modifier = Modifier.testTag("chat_session_pill_${session.id}")
                        )
                    }
                }
            }

            // Section C: Live Steering & Rerouting Controls (Connected directly to Orchestrator SteeringController)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "Steering & Live Instruction Controls",
                    style = MaterialTheme.typography.titleSmall
                )
                Text(
                    text = "Kirim instruksi steering langsung ke orchestrator atau isi ke composer:",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(BuiltInSteeringPresets, key = { it.label }) { preset ->
                        FilledTonalButton(
                            onClick = {
                                onDismiss()
                                onTriggerSteeringAction(preset.type, preset.instruction, reassignTargetAgent)
                            },
                            shape = RoundedCornerShape(NexaRadius.pill),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.defaultMinSize(minHeight = 38.dp)
                        ) {
                            Text(preset.label, style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onTriggerSteeringAction(
                                SteeringType.PRIORITY_CHANGE,
                                "Prioritaskan UI terlebih dahulu.",
                                null
                            )
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.LowPriority, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Prioritas", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onTriggerSteeringAction(
                                SteeringType.CONSTRAINT_UPDATE,
                                "Jangan edit file database.",
                                null
                            )
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Constraint", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onTriggerSteeringAction(
                                SteeringType.ROLLBACK_REQUEST,
                                "Hentikan perubahan pada file ini dan rollback ke checkpoint terakhir.",
                                null
                            )
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Outlined.History, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Rollback", style = MaterialTheme.typography.labelMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }

            // Section D: Current Plan Summary
            BentoTile(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "CURRENT PLAN · v${latestPlan?.versionNumber ?: runState.currentPlanVersion}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = latestPlan?.summary ?: "Rencana kerja dinamis siap disesuaikan lewat chat atau steering.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = {
                            onDismiss()
                            onOpenFullPlanSheet()
                        }
                    ) {
                        Text("Lihat Diff (${planVersions.size})")
                    }
                }
            }

            // Section E: Permission Mode Selector (Sandboxed / Ask Permission / Full Access)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Permission Mode Agent (${permissionPreset.label})",
                    style = MaterialTheme.typography.titleSmall
                )
                SegmentedCapsuleBar(
                    labels = AgentPermissionPreset.entries.map { it.shortLabel },
                    selectedIndex = permissionPreset.ordinal,
                    onSelect = { idx -> onSelectPermissionPreset(AgentPermissionPreset.entries[idx]) },
                    tagPrefix = "chat_permission_preset"
                )
            }

            // Section F: Secondary Workspace Tools & Diagnostics (Moved off primary chat screen)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Workspace & Runtime Actions",
                    style = MaterialTheme.typography.titleSmall
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onAuditFolderProject()
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preset_goal_audit")
                    ) {
                        Text("Audit Folder", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onOpenMcpTab()
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preset_goal_mcp")
                    ) {
                        Text("MCP ($mcpCount)", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = {
                            onDismiss()
                            onRunSafeCalculatorExample()
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("preset_goal_calculator")
                    ) {
                        Text("Test Flow", maxLines = 1, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Spacer(Modifier.height(NexaSpacing.md))
        }
    }
}

/**
 * 3. Precision Attachment & Live Steering Composer Bar:
 *    Layout:
 *    [Attachment chips if any]
 *    [Compact active steering mode pill if selected]
 *    [ + ] [ Ketik instruksi atau tugas... ] [ Send / Stop ]
 */
@Composable
fun PrecisionAttachmentComposerBar(
    prompt: String,
    onPromptChange: (String) -> Unit,
    pendingAttachments: List<ChatAttachmentItem>,
    attachmentError: String?,
    onRemoveAttachment: (String) -> Unit,
    onDismissAttachmentError: () -> Unit,
    onOpenAttachmentSheet: () -> Unit,
    runState: OrchestrationRunState,
    isSteeringModeForced: Boolean,
    selectedSteeringType: SteeringType?,
    onClearSteeringMode: () -> Unit,
    selectedTargetAgent: AgentEntity?,
    onSubmitGoal: (String) -> Unit,
    onSubmitSteering: (instruction: String, type: SteeringType?, priority: TaskPriority, targetAgent: AgentEntity?) -> Unit,
    onStopOrCancelRun: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val isLiveSteering = isSteeringModeForced
    val hasPayload = prompt.isNotBlank() || pendingAttachments.isNotEmpty()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Error banner if an attachment URI failed to resolve
        AnimatedVisibility(visible = !attachmentError.isNullOrBlank()) {
            Surface(
                shape = RoundedCornerShape(NexaRadius.sm),
                color = nexaColors.danger.copy(alpha = 0.14f),
                border = BorderStroke(NexaBorder.hairline, nexaColors.danger.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("composer_attachment_error_banner")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.WarningAmber,
                            contentDescription = null,
                            tint = nexaColors.danger,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = attachmentError.orEmpty(),
                            style = MaterialTheme.typography.labelSmall,
                            color = nexaColors.danger,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(
                        onClick = onDismissAttachmentError,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "Tutup pesan error lampiran",
                            tint = nexaColors.danger,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
            }
        }

        // Compact 1-line steering status pill when run is active or steering mode was chosen
        AnimatedVisibility(visible = isLiveSteering) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(NexaRadius.sm))
                    .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
                    .testTag("live_steering_banner"),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.AltRoute,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = buildString {
                            append(if (runState.isRunning) "Steering Run Aktif" else "Mode Steering")
                            selectedSteeringType?.let { append(" · ${it.shortBadge}") }
                        },
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!runState.isRunning && isSteeringModeForced) {
                    Text(
                        text = "Reset ✕",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .clickable { onClearSteeringMode() }
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    )
                }
            }
        }

        // Attachment Chips Row (displayed above the input field when files/photos/videos/folders are attached)
        AnimatedVisibility(visible = pendingAttachments.isNotEmpty()) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("composer_attachment_chips_row"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(pendingAttachments, key = { it.id }) { item ->
                    AttachmentChipItem(
                        item = item,
                        onRemove = { onRemoveAttachment(item.id) }
                    )
                }
            }
        }

        // Main Composer Row: [ + ] [ Ketik instruksi atau tugas... ] [ Send / Stop ]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Left: Always-visible "+" Attachment Button (48.dp minimum touch target)
            TactileGlassCircleButton(
                icon = Icons.Outlined.Add,
                contentDescription = "Tambah Lampiran (File, Foto, Video, Folder)",
                onClick = onOpenAttachmentSheet,
                size = 48.dp,
                active = pendingAttachments.isNotEmpty(),
                modifier = Modifier.testTag("composer_add_attachment_button")
            )

            // Center: Auto-expanding multiline input
            OutlinedTextField(
                value = prompt,
                onValueChange = onPromptChange,
                placeholder = {
                    Text(
                        text = if (isLiveSteering) {
                            "Ketik instruksi steering..."
                        } else {
                            "Ketik instruksi atau tugas..."
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                shape = RoundedCornerShape(NexaRadius.lg),
                modifier = Modifier
                    .weight(1f)
                    .testTag("coordinator_goal_input"),
                maxLines = 4
            )

            // Right: Send button, morphing into Stop when runState.isRunning && !hasPayload
            if (runState.isRunning && !hasPayload) {
                Button(
                    onClick = onStopOrCancelRun,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = nexaColors.danger,
                        contentColor = nexaColors.onDanger
                    ),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                    modifier = Modifier
                        .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                        .testTag("send_goal_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.PowerSettingsNew,
                        contentDescription = "Stop active task run",
                        modifier = Modifier.size(18.dp)
                    )
                }
            } else {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (runState.isRunning) {
                        TactileGlassCircleButton(
                            icon = Icons.Outlined.PowerSettingsNew,
                            contentDescription = "Stop active task run",
                            onClick = onStopOrCancelRun,
                            size = 44.dp,
                            active = true,
                            tint = nexaColors.danger,
                            accentColor = nexaColors.danger,
                            modifier = Modifier.testTag("composer_inline_stop_button")
                        )
                    }
                    Button(
                        onClick = {
                            val trimmed = prompt.trim()
                            if (trimmed.isNotEmpty() || pendingAttachments.isNotEmpty()) {
                                if (isLiveSteering) {
                                    onSubmitSteering(
                                        trimmed,
                                        selectedSteeringType,
                                        TaskPriority.HIGH,
                                        selectedTargetAgent
                                    )
                                } else {
                                    onSubmitGoal(trimmed)
                                }
                                onPromptChange("")
                                if (!runState.isRunning) {
                                    onClearSteeringMode()
                                }
                            }
                        },
                        enabled = hasPayload,
                        shape = RoundedCornerShape(NexaRadius.pill),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            .testTag("send_goal_button")
                    ) {
                        Icon(
                            imageVector = if (isLiveSteering) Icons.AutoMirrored.Outlined.AltRoute else Icons.AutoMirrored.Outlined.Send,
                            contentDescription = if (isLiveSteering) "Kirim Instruksi Steering" else "Kirim Tugas",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AttachmentChipItem(
    item: ChatAttachmentItem,
    onRemove: () -> Unit
) {
    val icon = when (item.kind) {
        AttachmentKind.PHOTO -> Icons.Outlined.Image
        AttachmentKind.VIDEO -> Icons.Outlined.Videocam
        AttachmentKind.FOLDER -> Icons.Outlined.Folder
        AttachmentKind.WORKSPACE_FILE -> Icons.Outlined.FolderOpen
        AttachmentKind.RECENT -> Icons.Outlined.History
        AttachmentKind.FILE -> Icons.Outlined.Description
    }

    Surface(
        shape = RoundedCornerShape(NexaRadius.pill),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(NexaBorder.hairline, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.testTag("attachment_chip_${item.id}")
    ) {
        Row(
            modifier = Modifier.padding(start = 10.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = item.displayName,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Surface(
                shape = RoundedCornerShape(NexaRadius.pill),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            ) {
                Text(
                    text = item.typeBadge,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .clickable { onRemove() }
                    .testTag("remove_attachment_${item.id}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "Hapus lampiran ${item.displayName}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}

/**
 * 4. Ergonomic One-Handed Attachment Bottom Sheet:
 *    Options:
 *    - Files (Android SAF OpenMultipleDocuments)
 *    - Photos (Android Photo Picker ImageOnly)
 *    - Videos (Android Photo Picker VideoOnly)
 *    - Folders (Android SAF OpenDocumentTree)
 *    - Workspace Files (select from active workspace project directory)
 *    - Recent Files (select from recently used files)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AttachmentPickerBottomSheet(
    workspaceName: String,
    workspaceFiles: List<WorkspaceFileNode>,
    recentAttachments: List<ChatAttachmentItem>,
    onPickSafFiles: () -> Unit,
    onPickPhotos: () -> Unit,
    onPickVideos: () -> Unit,
    onPickSafFolder: () -> Unit,
    onAttachWorkspaceFile: (WorkspaceFileNode) -> Unit,
    onAttachRecentFile: (ChatAttachmentItem) -> Unit,
    onDismiss: () -> Unit
) {
    var activeSubSection by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("attachment_picker_bottom_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            Text(
                text = "Lampirkan ke Agent",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "File dibaca melalui Android URI & ContentResolver tanpa membuat path palsu.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // 2x3 Ergonomic Grid of Attachment Sources
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AttachmentOptionTile(
                    icon = Icons.Outlined.Description,
                    title = "Files",
                    subtitle = "Dokumen / Kode (SAF)",
                    tag = "attachment_option_files",
                    onClick = {
                        onDismiss()
                        onPickSafFiles()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachmentOptionTile(
                    icon = Icons.Outlined.Image,
                    title = "Photos",
                    subtitle = "Photo Picker",
                    tag = "attachment_option_photos",
                    onClick = {
                        onDismiss()
                        onPickPhotos()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AttachmentOptionTile(
                    icon = Icons.Outlined.Videocam,
                    title = "Videos",
                    subtitle = "Pilih Video",
                    tag = "attachment_option_videos",
                    onClick = {
                        onDismiss()
                        onPickVideos()
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachmentOptionTile(
                    icon = Icons.Outlined.Folder,
                    title = "Folders",
                    subtitle = "Folder via SAF",
                    tag = "attachment_option_folders",
                    onClick = {
                        onDismiss()
                        onPickSafFolder()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AttachmentOptionTile(
                    icon = Icons.Outlined.FolderOpen,
                    title = "Workspace Files",
                    subtitle = "${workspaceFiles.size} item di $workspaceName",
                    tag = "attachment_option_workspace_files",
                    selected = activeSubSection == "workspace",
                    onClick = {
                        activeSubSection = if (activeSubSection == "workspace") null else "workspace"
                    },
                    modifier = Modifier.weight(1f)
                )
                AttachmentOptionTile(
                    icon = Icons.Outlined.History,
                    title = "Recent Files",
                    subtitle = "${recentAttachments.size} baru digunakan",
                    tag = "attachment_option_recent_files",
                    selected = activeSubSection == "recent",
                    onClick = {
                        activeSubSection = if (activeSubSection == "recent") null else "recent"
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // Expandable Workspace Files Picker
            AnimatedVisibility(visible = activeSubSection == "workspace") {
                PrecisionSectionGroup {
                    if (workspaceFiles.isEmpty()) {
                        Text(
                            text = "Belum ada file di workspace '$workspaceName'.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(NexaSpacing.md)
                        )
                    } else {
                        workspaceFiles.forEachIndexed { idx, node ->
                            if (idx > 0) PrecisionHairlineDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAttachWorkspaceFile(node)
                                        onDismiss()
                                    }
                                    .padding(horizontal = NexaSpacing.md, vertical = 12.dp)
                                    .testTag("attach_workspace_node_${node.relativePath}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Icon(
                                        imageVector = if (node.isDirectory) Icons.Outlined.Folder else Icons.Outlined.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = node.relativePath,
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = if (node.isDirectory) "Directory" else "${node.sizeBytes} B",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                Text(
                                    text = "+ Lampirkan",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Recent Files Picker
            AnimatedVisibility(visible = activeSubSection == "recent") {
                PrecisionSectionGroup {
                    if (recentAttachments.isEmpty()) {
                        Text(
                            text = "Belum ada riwayat lampiran terbaru.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(NexaSpacing.md)
                        )
                    } else {
                        recentAttachments.forEachIndexed { idx, item ->
                            if (idx > 0) PrecisionHairlineDivider()
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        onAttachRecentFile(item)
                                        onDismiss()
                                    }
                                    .padding(horizontal = NexaSpacing.md, vertical = 12.dp)
                                    .testTag("attach_recent_item_${item.id}"),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.displayName,
                                        style = MaterialTheme.typography.titleSmall
                                    )
                                    Text(
                                        text = "${item.kind.label} · ${item.formattedSize}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Text(
                                    text = "+ Lampirkan",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(NexaSpacing.md))
        }
    }
}

@Composable
private fun AttachmentOptionTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tag: String,
    selected: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(NexaRadius.md),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = BorderStroke(
            width = NexaBorder.hairline,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .clip(RoundedCornerShape(NexaRadius.md))
            .clickable { onClick() }
            .defaultMinSize(minHeight = 64.dp)
            .testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * 5. Renders chat messages with special badges for STEERING_INSTRUCTION, STEERING_EVENT, PLAN_UPDATED, and AGENT_HANDOFF.
 */
@Composable
fun ChatAndSteeringMessageItem(
    msg: AgentMessageEntity,
    steeringRecords: List<SteeringInstructionRecord>,
    onOpenPlanSheet: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val isUser = msg.senderRole == "USER"
    val isSteeringUserMsg = msg.messageType == MessageType.STEERING_INSTRUCTION.name
    val isSteeringEvent = msg.messageType == MessageType.STEERING_EVENT.name
    val isPlanUpdated = msg.messageType == MessageType.PLAN_UPDATED.name
    val isHandoff = msg.messageType == MessageType.AGENT_HANDOFF.name

    val matchedSteering = remember(msg.content, steeringRecords) {
        val idMatch = Regex("str_[a-zA-Z0-9]+").find(msg.content)?.value
        idMatch?.let { id -> steeringRecords.firstOrNull { it.steeringId == id } }
    }

    val roleAccent = when {
        isSteeringUserMsg -> MaterialTheme.colorScheme.primary
        isPlanUpdated -> nexaColors.success
        isHandoff -> MaterialTheme.colorScheme.tertiary
        isSteeringEvent -> nexaColors.warning
        isUser -> MaterialTheme.colorScheme.primary
        msg.senderRole == "COORDINATOR" -> MaterialTheme.colorScheme.secondary
        msg.senderRole in setOf("WORKER", "DEVELOPER", "REVIEWER", "TESTER") -> nexaColors.success
        else -> nexaColors.warning
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(NexaRadius.md))
            .background(
                when {
                    isSteeringUserMsg -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    isPlanUpdated -> nexaColors.success.copy(alpha = 0.12f)
                    isHandoff -> MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.35f)
                    isSteeringEvent -> MaterialTheme.colorScheme.surfaceContainerHigh
                    isUser -> MaterialTheme.colorScheme.surfaceContainerHigh
                    else -> MaterialTheme.colorScheme.surface
                }
            )
            .padding(NexaSpacing.md),
        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
    ) {
        Box(
            modifier = Modifier
                .width(3.dp)
                .height(38.dp)
                .background(roleAccent, RoundedCornerShape(2.dp))
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = msg.senderLabel,
                        style = MaterialTheme.typography.titleSmall,
                        color = roleAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isSteeringUserMsg) {
                        StatusChip(
                            label = "STEERING",
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else if (isPlanUpdated) {
                        StatusChip(
                            label = "PLAN UPDATED",
                            color = nexaColors.success
                        )
                    } else if (isHandoff) {
                        StatusChip(
                            label = "HANDOFF",
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                if (matchedSteering != null) {
                    val deliveryColor = when (matchedSteering.deliveryStatus) {
                        SteeringDeliveryStatus.APPLIED -> nexaColors.success
                        SteeringDeliveryStatus.ACKNOWLEDGED, SteeringDeliveryStatus.DELIVERED -> MaterialTheme.colorScheme.primary
                        SteeringDeliveryStatus.QUEUED -> nexaColors.warning
                        SteeringDeliveryStatus.REJECTED, SteeringDeliveryStatus.FAILED -> nexaColors.danger
                        SteeringDeliveryStatus.SUPERSEDED -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    StatusDotLabel(
                        label = matchedSteering.deliveryStatus.label,
                        color = deliveryColor
                    )
                } else {
                    Text(
                        text = msg.messageType.replace("_", " ").lowercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = msg.content,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            if (isPlanUpdated) {
                OutlinedButton(
                    onClick = onOpenPlanSheet,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .defaultMinSize(minHeight = 36.dp)
                        .testTag("chat_open_updated_plan_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.AccountTree,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("Buka Riwayat Versi Plan & Diff", style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/**
 * 6. Plan Version & Diff Section (used inside Plan BottomSheet & Tasks/Plan Tab).
 */
@Composable
fun PlanVersionHistorySection(
    planVersions: List<PlanVersionSnapshot>,
    activeConstraints: List<String>,
    steeringRecords: List<SteeringInstructionRecord>,
    handoffs: List<AgentHandoffPackage>
) {
    val nexaColors = LocalNexaColors.current
    var selectedVersionNumber by remember(planVersions.size) {
        mutableStateOf(planVersions.lastOrNull()?.versionNumber ?: 1)
    }
    val activePlan = planVersions.firstOrNull { it.versionNumber == selectedVersionNumber }
        ?: planVersions.lastOrNull()

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
    ) {
        BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "DYNAMIC PLAN VERSIONING",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = if (activePlan != null) "Plan v${activePlan.versionNumber} (${planVersions.size} versi tersimpan)" else "Plan v1",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                if (activeConstraints.isNotEmpty()) {
                    StatusChip(
                        label = "${activeConstraints.size} Constraint Aktif",
                        color = nexaColors.warning
                    )
                }
            }

            if (planVersions.size > 1) {
                Spacer(Modifier.height(NexaSpacing.xs))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(planVersions, key = { it.versionId }) { ver ->
                        FilterChip(
                            selected = ver.versionNumber == activePlan?.versionNumber,
                            onClick = { selectedVersionNumber = ver.versionNumber },
                            label = { Text("Versi v${ver.versionNumber}") },
                            modifier = Modifier.testTag("plan_version_chip_${ver.versionNumber}")
                        )
                    }
                }
            }

            if (activeConstraints.isNotEmpty()) {
                Spacer(Modifier.height(NexaSpacing.xs))
                Text(
                    text = "Active Constraints:",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                activeConstraints.forEach { c ->
                    Text(
                        text = "• $c",
                        style = MaterialTheme.typography.bodySmall,
                        color = nexaColors.warning
                    )
                }
            }

            if (activePlan != null) {
                Spacer(Modifier.height(NexaSpacing.xs))
                Text(
                    text = "Trigger: ${activePlan.triggerReason}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = activePlan.summary,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(NexaSpacing.xs))

                PrecisionSectionGroup {
                    activePlan.tasks.forEachIndexed { idx, item ->
                        if (idx > 0) PrecisionHairlineDivider()
                        val tagColor = when (item.changeTag) {
                            PlanTaskChangeTag.ADDED -> nexaColors.success
                            PlanTaskChangeTag.REPRIORITIZED -> MaterialTheme.colorScheme.primary
                            PlanTaskChangeTag.REASSIGNED -> MaterialTheme.colorScheme.tertiary
                            PlanTaskChangeTag.CANCELLED, PlanTaskChangeTag.SUPERSEDED -> nexaColors.danger
                            PlanTaskChangeTag.ORIGINAL -> MaterialTheme.colorScheme.onSurfaceVariant
                        }
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "${idx + 1}. ${item.title}",
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                StatusChip(label = item.changeTag.label, color = tagColor)
                            }
                            Text(
                                text = "Agent: ${item.assignedAgentName ?: "Coordinator"} · Priority: ${item.priority} · Status: ${item.status}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            item.changeNote?.let { note ->
                                Text(
                                    text = note,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = tagColor
                                )
                            }
                        }
                    }
                }
            }
        }

        if (steeringRecords.isNotEmpty()) {
            BentoTile(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "STEERING DELIVERY & ACKNOWLEDGEMENT LOG (${steeringRecords.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(NexaSpacing.xs))
                steeringRecords.reversed().take(8).forEachIndexed { idx, rec ->
                    if (idx > 0) PrecisionHairlineDivider()
                    val statusColor = when (rec.deliveryStatus) {
                        SteeringDeliveryStatus.APPLIED -> nexaColors.success
                        SteeringDeliveryStatus.ACKNOWLEDGED, SteeringDeliveryStatus.DELIVERED -> MaterialTheme.colorScheme.primary
                        SteeringDeliveryStatus.QUEUED -> nexaColors.warning
                        SteeringDeliveryStatus.REJECTED, SteeringDeliveryStatus.FAILED -> nexaColors.danger
                        SteeringDeliveryStatus.SUPERSEDED -> MaterialTheme.colorScheme.onSurfaceVariant
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "[${rec.steeringType.shortBadge}] ${rec.instruction}",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            StatusDotLabel(label = rec.deliveryStatus.label, color = statusColor)
                        }
                        rec.acknowledgement?.let { ack ->
                            Text(
                                text = ack,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        rec.conflictNote?.let { cNote ->
                            Text(
                                text = "Conflict Resolution: $cNote",
                                style = MaterialTheme.typography.labelSmall,
                                color = nexaColors.warning
                            )
                        }
                    }
                }
            }
        }

        if (handoffs.isNotEmpty()) {
            BentoTile(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "AGENT HANDOFF & CONTEXT REROUTING (${handoffs.size})",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.height(NexaSpacing.xs))
                handoffs.reversed().take(5).forEachIndexed { idx, hoff ->
                    if (idx > 0) PrecisionHairlineDivider()
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "${hoff.fromAgentName} → ${hoff.toAgentName}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = "Task: ${hoff.taskTitle} · Checkpoint: ${hoff.checkpointId}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Reason: ${hoff.reason}",
                            style = MaterialTheme.typography.bodySmall
                        )
                        Text(
                            text = "Context Passed: ${hoff.completedWorkSummary}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlanVersionModalBottomSheet(
    planVersions: List<PlanVersionSnapshot>,
    activeConstraints: List<String>,
    steeringRecords: List<SteeringInstructionRecord>,
    handoffs: List<AgentHandoffPackage>,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            PlanVersionHistorySection(
                planVersions = planVersions,
                activeConstraints = activeConstraints,
                steeringRecords = steeringRecords,
                handoffs = handoffs
            )
            Button(
                onClick = onDismiss,
                shape = RoundedCornerShape(NexaRadius.pill),
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
            ) {
                Text("Tutup Panel Plan")
            }
            Spacer(Modifier.height(NexaSpacing.md))
        }
    }
}

@Composable
fun RollbackCheckpointConfirmationDialog(
    pendingRecord: SteeringInstructionRecord,
    latestCheckpoint: WorkspaceCheckpointSnapshot?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Konfirmasi Rollback Checkpoint?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                Text(
                    text = "Permintaan Rollback: \"${pendingRecord.instruction}\"",
                    style = MaterialTheme.typography.bodyMedium
                )
                Text(
                    text = "Operasi rollback menggunakan diff/checkpoint dan memerlukan konfirmasi agar tidak menghapus perubahan manual pengguna secara tidak sengaja.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                TerminalOutputBlock(
                    title = latestCheckpoint?.label ?: "Workspace Diff Checkpoint",
                    stdout = latestCheckpoint?.diffPreview
                        ?: "--- a/workspace/file\n+++ b/workspace/file\n@@ Rollback to last verified checkpoint @@"
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(
                    containerColor = nexaColors.warning,
                    contentColor = Color.Black
                ),
                modifier = Modifier.testTag("confirm_rollback_checkpoint_button")
            ) {
                Text("Jalankan Rollback")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batalkan")
            }
        }
    )
}
