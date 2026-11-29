package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Screenshot
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.database.AgentRuntimeEntity
import com.example.core.database.ApprovalRequestEntity
import com.example.core.database.ExecutionEventEntity
import com.example.core.model.ApprovalDecision
import com.example.core.model.RiskTier
import com.example.device.AccessibilityRuntimeState
import com.example.device.ScreenCaptureController
import com.example.device.ScreenCaptureState
import com.example.ui.components.BentoTile
import com.example.ui.components.EmptyStatePanel
import com.example.ui.components.LiquidGlassSurface
import com.example.ui.components.PrecisionHairlineDivider
import com.example.ui.components.RiskTierBadge
import com.example.ui.components.SectionHeader
import com.example.ui.components.SegmentedCapsuleBar
import com.example.ui.components.StatusDotLabel
import com.example.ui.components.TactileGlassCircleButton
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ActivityScreen(
    pendingApprovals: List<ApprovalRequestEntity>,
    allApprovals: List<ApprovalRequestEntity>,
    recentEvents: List<ExecutionEventEntity>,
    runtimes: List<AgentRuntimeEntity>,
    captureState: ScreenCaptureState,
    accessibilityState: AccessibilityRuntimeState,
    onResolveApproval: (ApprovalRequestEntity, ApprovalDecision) -> Unit,
    onMediaProjectionResult: (Int, Intent?) -> Unit,
    onStopCapture: () -> Unit,
    onDeleteScreenshot: () -> Unit,
    onInspectAccessibilityTree: () -> Unit,
    contentPadding: PaddingValues
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    val tabs = listOf(
        "Gates (${pendingApprovals.size})",
        "Timeline",
        "Device"
    )

    val listContentPadding = PaddingValues(
        start = NexaSpacing.md,
        end = NexaSpacing.md,
        top = NexaSpacing.md,
        bottom = contentPadding.calculateBottomPadding()
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = contentPadding.calculateTopPadding())
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xs),
            verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
        ) {
            Column {
                Text(
                    text = "AUDIT & CONTROL",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = "Activity",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
            }

            SegmentedCapsuleBar(
                labels = tabs,
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it },
                tagPrefix = "activity_tab"
            )
        }

        when (selectedTab) {
            0 -> ApprovalsTab(
                pendingApprovals = pendingApprovals,
                historyApprovals = allApprovals.filter { it.status != "PENDING" },
                onResolve = onResolveApproval,
                listContentPadding = listContentPadding
            )
            1 -> ToolTimelineTab(
                events = recentEvents,
                listContentPadding = listContentPadding
            )
            2 -> LiveDeviceViewTab(
                captureState = captureState,
                accessibilityState = accessibilityState,
                runtimes = runtimes,
                onMediaProjectionResult = onMediaProjectionResult,
                onStopCapture = onStopCapture,
                onDeleteScreenshot = onDeleteScreenshot,
                onInspectAccessibilityTree = onInspectAccessibilityTree,
                listContentPadding = listContentPadding
            )
        }
    }
}

@Composable
private fun ApprovalsTab(
    pendingApprovals: List<ApprovalRequestEntity>,
    historyApprovals: List<ApprovalRequestEntity>,
    onResolve: (ApprovalRequestEntity, ApprovalDecision) -> Unit,
    listContentPadding: PaddingValues
) {
    val nexaColors = LocalNexaColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = listContentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.lg)
    ) {
        if (pendingApprovals.isEmpty()) {
            item {
                BentoTile(modifier = Modifier.fillMaxWidth()) {
                    EmptyStatePanel(
                        icon = Icons.Outlined.CheckCircle,
                        title = "All Permission Gates Clear",
                        message = "Tier 1–3 actions requiring confirmation appear here. Tier 3 destructive actions always require per-action approval."
                    )
                }
            }
        } else {
            // Focused Decision Stage per pending approval
            items(pendingApprovals, key = { it.id }) { approval ->
                val tier = runCatching { RiskTier.valueOf(approval.riskTier) }.getOrDefault(RiskTier.TIER_3_HIGH_IMPACT)
                val isHighRisk = tier == RiskTier.TIER_3_HIGH_IMPACT
                val accent = if (isHighRisk) nexaColors.danger else MaterialTheme.colorScheme.primary

                BentoTile(
                    highlighted = true,
                    accentBorder = accent,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    // Centered emblem & title decision hero
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(CircleShape)
                                .background(accent.copy(alpha = 0.14f))
                                .border(NexaBorder.hairline, accent.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isHighRisk) Icons.Outlined.Lock else Icons.Outlined.WarningAmber,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(NexaIconSize.lg)
                            )
                        }
                        RiskTierBadge(tier = tier)
                        Text(
                            text = approval.toolId,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = approval.actionSummary,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }

                    Spacer(Modifier.height(NexaSpacing.md))
                    PrecisionHairlineDivider()
                    Spacer(Modifier.height(NexaSpacing.sm))

                    // Structured impact telemetry
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "AGENT · ${approval.agentName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "SCOPE · ${approval.affectedScope}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(NexaSpacing.md)) {
                            StatusDotLabel(
                                label = if (approval.reversible) "Reversible" else "Irreversible",
                                color = if (approval.reversible) nexaColors.info else nexaColors.danger
                            )
                            StatusDotLabel(
                                label = if (approval.dataLeavesDevice) "May Leave Device" else "On-Device",
                                color = if (approval.dataLeavesDevice) nexaColors.warning else nexaColors.success
                            )
                        }
                        Text(
                            text = approval.expectedOutcome,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Spacer(Modifier.height(NexaSpacing.md))

                    // Full-width Ember Primary CTA + Tactile Secondary Row
                    Button(
                        onClick = { onResolve(approval, ApprovalDecision.APPROVE_ONCE) },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .fillMaxWidth()
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("approve_once_${approval.id}")
                    ) {
                        Text("Approve Once")
                    }

                    Spacer(Modifier.height(NexaSpacing.xs))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
                    ) {
                        if (tier.allowsTaskGrant && tier != RiskTier.TIER_3_HIGH_IMPACT) {
                            OutlinedButton(
                                onClick = { onResolve(approval, ApprovalDecision.APPROVE_FOR_TASK) },
                                shape = RoundedCornerShape(NexaRadius.pill),
                                modifier = Modifier
                                    .weight(1f)
                                    .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            ) {
                                Text("For Task", maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = { onResolve(approval, ApprovalDecision.DENY) },
                            shape = RoundedCornerShape(NexaRadius.pill),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                                .testTag("deny_${approval.id}")
                        ) {
                            Text("Deny", maxLines = 1)
                        }
                        Button(
                            onClick = { onResolve(approval, ApprovalDecision.STOP_AGENT) },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = nexaColors.danger,
                                contentColor = nexaColors.onDanger
                            ),
                            shape = RoundedCornerShape(NexaRadius.pill),
                            modifier = Modifier
                                .weight(1f)
                                .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        ) {
                            Text("Stop", maxLines = 1)
                        }
                    }
                }
            }
        }

        if (historyApprovals.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)) {
                    SectionHeader(title = "Decision History")
                    historyApprovals.take(12).forEachIndexed { idx, past ->
                        if (idx > 0) PrecisionHairlineDivider()
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(past.toolId, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = past.actionSummary,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(NexaSpacing.xs))
                            StatusDotLabel(
                                label = past.status.lowercase(),
                                color = if (past.status.startsWith("APPROVED")) nexaColors.success else nexaColors.danger
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ToolTimelineTab(
    events: List<ExecutionEventEntity>,
    listContentPadding: PaddingValues
) {
    val nexaColors = LocalNexaColors.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = listContentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
    ) {
        if (events.isEmpty()) {
            item {
                EmptyStatePanel(
                    icon = Icons.Outlined.History,
                    title = "No Tool Calls Recorded",
                    message = "Run a workspace audit, console command, or agent task to inspect live Tool Broker telemetry."
                )
            }
        } else {
            items(events, key = { it.id }) { ev ->
                val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(ev.timestamp))
                val color = when (ev.status) {
                    "SUCCEEDED" -> nexaColors.success
                    "PENDING_APPROVAL" -> MaterialTheme.colorScheme.primary
                    "DENIED", "FAILED", "CANCELLED", "BLOCKED_PERMISSION" -> nexaColors.danger
                    else -> nexaColors.info
                }
                Column(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm),
                        verticalAlignment = Alignment.Top
                    ) {
                        Text(
                            text = time,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 2.dp)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = ev.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                StatusDotLabel(label = ev.status.lowercase(), color = color)
                            }
                            Text(
                                text = ev.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (ev.verificationNote.isNotBlank()) {
                                Text(
                                    text = "Verified · ${ev.verificationNote}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                    PrecisionHairlineDivider()
                }
            }
        }
    }
}

@Composable
private fun LiveDeviceViewTab(
    captureState: ScreenCaptureState,
    accessibilityState: AccessibilityRuntimeState,
    runtimes: List<AgentRuntimeEntity>,
    onMediaProjectionResult: (Int, Intent?) -> Unit,
    onStopCapture: () -> Unit,
    onDeleteScreenshot: () -> Unit,
    onInspectAccessibilityTree: () -> Unit,
    listContentPadding: PaddingValues
) {
    val context = LocalContext.current
    val nexaColors = LocalNexaColors.current

    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { activityResult ->
        onMediaProjectionResult(activityResult.resultCode, activityResult.data)
    }

    val imageCapableRuntimes = runtimes.filter { it.supportsImageInput }.map { it.displayName }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = listContentPadding,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
    ) {
        // Dark Viewfinder Viewport Card with Floating Glass Overlay Controls
        item {
            BentoTile(highlighted = true, modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(220.dp)
                        .clip(RoundedCornerShape(NexaRadius.md))
                        .background(nexaColors.terminalBg)
                        .border(NexaBorder.hairline, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(NexaRadius.md))
                ) {
                    val artifact = captureState.lastArtifact
                    val bitmap = remember(artifact?.filePath, artifact?.capturedAt) {
                        val path = artifact?.filePath ?: return@remember null
                        val file = File(path)
                        if (file.exists()) BitmapFactory.decodeFile(file.canonicalPath) else null
                    }

                    if (bitmap != null) {
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "User-authorized static screenshot",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Column(
                            modifier = Modifier.align(Alignment.Center),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Screenshot,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                text = "Single-Frame Capture Viewport",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // Floating smoked-glass live indicator pill inside viewport
                    LiquidGlassSurface(
                        shape = RoundedCornerShape(NexaRadius.pill),
                        elevation = 4.dp,
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (captureState.sessionActive) nexaColors.danger else MaterialTheme.colorScheme.onSurfaceVariant)
                            )
                            Text(
                                text = if (captureState.sessionActive) "LIVE CAPTURE" else "IDLE",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(Modifier.height(NexaSpacing.sm))

                Text(
                    text = captureState.statusMessage,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = if (imageCapableRuntimes.isNotEmpty()) {
                        "Vision runtimes: ${imageCapableRuntimes.joinToString(", ")}"
                    } else {
                        "Image input unsupported by active runtimes."
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )

                Spacer(Modifier.height(NexaSpacing.md))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = {
                            mediaProjectionLauncher.launch(ScreenCaptureController.createConsentIntent(context))
                        },
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("capture_screen_button")
                    ) {
                        Icon(Icons.Outlined.Screenshot, contentDescription = null, modifier = Modifier.size(NexaIconSize.sm))
                        Spacer(Modifier.width(6.dp))
                        Text("Capture Frame")
                    }
                    if (captureState.sessionActive) {
                        TactileGlassCircleButton(
                            icon = Icons.Outlined.StopCircle,
                            contentDescription = "Stop capture",
                            onClick = onStopCapture,
                            active = true,
                            tint = nexaColors.danger,
                            accentColor = nexaColors.danger,
                            size = 48.dp
                        )
                    }
                    if (captureState.lastArtifact != null) {
                        TactileGlassCircleButton(
                            icon = Icons.Outlined.DeleteOutline,
                            contentDescription = "Delete screenshot",
                            onClick = onDeleteScreenshot,
                            size = 48.dp,
                            modifier = Modifier.testTag("delete_screenshot_button")
                        )
                    }
                }
            }
        }

        // Semantic Accessibility Node Inspector Bento
        item {
            BentoTile(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(NexaIconSize.sm)
                        )
                        Text("Semantic UI Tree", style = MaterialTheme.typography.titleMedium)
                    }
                    StatusDotLabel(
                        label = when {
                            !accessibilityState.serviceConnected -> "Disabled"
                            accessibilityState.paused -> "Paused"
                            else -> "Active"
                        },
                        color = when {
                            !accessibilityState.serviceConnected -> MaterialTheme.colorScheme.onSurfaceVariant
                            accessibilityState.paused -> nexaColors.warning
                            else -> nexaColors.success
                        }
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Task-scoped semantic node inspection when enabled and unpaused. Password and OTP fields are automatically masked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(NexaSpacing.sm))
                OutlinedButton(
                    onClick = onInspectAccessibilityTree,
                    shape = RoundedCornerShape(NexaRadius.pill),
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("inspect_ui_tree_button")
                ) {
                    Icon(Icons.Outlined.AccessibilityNew, contentDescription = null, modifier = Modifier.size(NexaIconSize.sm))
                    Spacer(Modifier.width(6.dp))
                    Text("Inspect Visible UI Nodes")
                }
                if (accessibilityState.lastSnapshotNodes.isNotEmpty()) {
                    Spacer(Modifier.height(NexaSpacing.sm))
                    accessibilityState.lastSnapshotNodes.take(10).forEach { node ->
                        Text(
                            text = "• [${node.className}] ${node.text ?: node.contentDescription ?: "(unlabeled)"} ${if (node.clickable) "[clickable]" else ""} ${if (node.isPasswordMasked) "[MASKED]" else ""}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }
    }
}
