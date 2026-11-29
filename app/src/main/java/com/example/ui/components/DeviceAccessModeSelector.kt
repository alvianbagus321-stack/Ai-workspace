package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.FolderOpen
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.TouchApp
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.core.model.DeviceAccessMode
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget

private data class AccessModeDetailSpec(
    val icon: ImageVector,
    val allowedCapabilities: List<String>,
    val safetyGuardrails: List<String>,
    val recommendedFor: String
)

private fun detailSpecFor(mode: DeviceAccessMode): AccessModeDetailSpec = when (mode) {
    DeviceAccessMode.WORKSPACE_ONLY -> AccessModeDetailSpec(
        icon = Icons.Outlined.FolderOpen,
        allowedCapabilities = listOf(
            "Read, create, edit, and search files strictly inside approved workspace folders.",
            "Run Termux, Debian/Ubuntu proot-distro, Git worktree, and shared CLI tools (Remotion, Rea, FFmpeg).",
            "Download shared SKILL.md playbooks and install external CLI tools with explicit approval."
        ),
        safetyGuardrails = listOf(
            "All screen capture, Accessibility UI inspection, app launching, and ADB/Shizuku tools are strictly blocked.",
            "Destructive actions (file deletion, installing packages) always require per-action Tier 3 approval."
        ),
        recommendedFor = "Pure coding, refactoring, auditing, and local CLI automation without touching other Android apps."
    )

    DeviceAccessMode.DEVICE_OBSERVER -> AccessModeDetailSpec(
        icon = Icons.Outlined.Visibility,
        allowedCapabilities = listOf(
            "Includes everything from Mode A (Workspace Only).",
            "User-consented Android 14 single-frame MediaProjection screenshots (Activity → Live Device View).",
            "Task-scoped Accessibility UI hierarchy inspection to read on-screen text and layout."
        ),
        safetyGuardrails = listOf(
            "Read-only observation — agents CANNOT tap, scroll, type, launch apps, or run elevated ADB/Shizuku shell.",
            "Password, PIN, and OTP input fields are automatically masked and FLAG_SECURE windows are respected."
        ),
        recommendedFor = "Visual UI audits, debugging layouts, and letting agents see your screen without controlling it."
    )

    DeviceAccessMode.ASSISTED_DEVICE_CONTROL -> AccessModeDetailSpec(
        icon = Icons.Outlined.Shield,
        allowedCapabilities = listOf(
            "Includes everything from Mode A & Mode B.",
            "Launch approved Android apps and perform low-risk reversible UI navigation (scroll, back, semantic tap).",
            "Pause or stop immediately at any moment via the persistent top banner or notification."
        ),
        safetyGuardrails = listOf(
            "Asks explicit approval before text entry, form submission, or consequential state changes.",
            "Elevated ADB / Shizuku shell and Tier 3 destructive operations remain blocked or per-action gated."
        ),
        recommendedFor = "Assisted app testing, guided UI workflows, and step-by-step interactive device verification."
    )

    DeviceAccessMode.USER_APPROVED_AUTOMATION -> AccessModeDetailSpec(
        icon = Icons.Outlined.TouchApp,
        allowedCapabilities = listOf(
            "Includes everything from Mode A, Mode B, and Mode C.",
            "Scoped multi-step UI automation within selected apps with post-action re-observation.",
            "Unlocks elevated Termux Wireless ADB (`adb.shell`) and Shizuku (`shizuku.exec`) deep system tools."
        ),
        safetyGuardrails = listOf(
            "Tier 3 high-impact actions (ADB/Shizuku shell, file deletion, package install) ALWAYS require per-action confirmation and can never be auto-approved.",
            "Denying an action locks retries for that task, and global Stop All halts everything instantly."
        ),
        recommendedFor = "Power users running end-to-end Android device automation, Wireless ADB, or Shizuku workflows."
    )
}

@Composable
fun DeviceAccessModeGrid(
    selectedMode: DeviceAccessMode,
    onSelectMode: (DeviceAccessMode) -> Unit,
    modifier: Modifier = Modifier,
    tagPrefix: String = "access_mode"
) {
    var inspectedMode by remember { mutableStateOf<DeviceAccessMode?>(null) }

    val modes = DeviceAccessMode.entries.chunked(2)
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
    ) {
        modes.forEach { pair ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
            ) {
                pair.forEach { mode ->
                    val selected = selectedMode == mode
                    val spec = detailSpecFor(mode)
                    BentoTile(
                        highlighted = selected,
                        accentBorder = if (selected) MaterialTheme.colorScheme.primary else null,
                        onClick = { onSelectMode(mode) },
                        onLongClick = { inspectedMode = mode },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("${tagPrefix}_${mode.name}")
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (selected) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.surfaceContainerHigh
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = spec.icon,
                                    contentDescription = null,
                                    tint = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(NexaIconSize.sm)
                                )
                            }
                            Text(
                                text = mode.code,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(NexaSpacing.sm))
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = mode.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }

    inspectedMode?.let { mode ->
        DeviceAccessModeDetailCardDialog(
            mode = mode,
            isSelected = mode == selectedMode,
            onSelect = {
                onSelectMode(mode)
                inspectedMode = null
            },
            onDismiss = { inspectedMode = null }
        )
    }
}

@Composable
private fun DeviceAccessModeDetailCardDialog(
    mode: DeviceAccessMode,
    isSelected: Boolean,
    onSelect: () -> Unit,
    onDismiss: () -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val spec = remember(mode) { detailSpecFor(mode) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(NexaRadius.lg),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            contentColor = MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(
                NexaBorder.standard,
                if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                else MaterialTheme.colorScheme.outline
            ),
            tonalElevation = 6.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("access_mode_detail_dialog_${mode.name}")
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(NexaSpacing.lg),
                verticalArrangement = Arrangement.spacedBy(NexaSpacing.md)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.primaryContainer
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = spec.icon,
                            contentDescription = null,
                            tint = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(NexaIconSize.md)
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StatusChip(label = mode.code, color = MaterialTheme.colorScheme.primary)
                            if (isSelected) {
                                StatusChip(label = "Active", color = nexaColors.success)
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Full untruncated description
                Text(
                    text = mode.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )

                PrecisionHairlineDivider()

                // Allowed capabilities
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "WHAT AGENTS CAN DO",
                        style = MaterialTheme.typography.labelSmall,
                        color = nexaColors.success
                    )
                    spec.allowedCapabilities.forEach { bullet ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CheckCircle,
                                contentDescription = null,
                                tint = nexaColors.success,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(15.dp)
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                // Safety & Guardrails
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "SAFETY & APPROVAL GUARDRAILS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    spec.safetyGuardrails.forEach { bullet ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.Top
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(15.dp)
                            )
                            Text(
                                text = bullet,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                // Recommended For
                Surface(
                    shape = RoundedCornerShape(NexaRadius.md),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    border = BorderStroke(NexaBorder.hairline, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(NexaSpacing.sm),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            text = "BEST FOR",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = spec.recommendedFor,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
                    ) {
                        Text("Close")
                    }
                    Spacer(Modifier.width(NexaSpacing.xs))
                    Button(
                        onClick = onSelect,
                        enabled = !isSelected,
                        shape = RoundedCornerShape(NexaRadius.pill),
                        modifier = Modifier
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("select_mode_from_detail_button")
                    ) {
                        if (isSelected) {
                            Icon(Icons.Outlined.Check, contentDescription = null, modifier = Modifier.size(NexaIconSize.xs))
                            Spacer(Modifier.width(4.dp))
                            Text("Selected")
                        } else {
                            Text("Use ${mode.code}")
                        }
                    }
                }
            }
        }
    }
}
