package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.StopCircle
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.model.DeviceAccessMode
import com.example.core.model.FeasibilityStatus
import com.example.core.model.RiskTier
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import com.example.ui.theme.NexaTouchTarget
import com.example.ui.theme.TerminalStderrText
import com.example.ui.theme.TerminalStdoutText

/**
 * Grouped inset surface eliminating nested card-in-card clutter.
 * Multiple related rows live inside a single matte container separated by crisp 0.75dp hairlines.
 */
@Composable
fun PrecisionSectionGroup(
    modifier: Modifier = Modifier,
    borderColor: Color? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val resolvedBorder = borderColor ?: if (nexaColors.isDark) {
        MaterialTheme.colorScheme.outlineVariant
    } else {
        MaterialTheme.colorScheme.outline
    }
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(NexaRadius.md),
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = if (nexaColors.isDark) 0.dp else 2.dp,
        border = BorderStroke(if (nexaColors.isDark) NexaBorder.hairline else NexaBorder.standard, resolvedBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

@Composable
fun PrecisionHairlineDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = NexaBorder.hairline,
        color = MaterialTheme.colorScheme.outlineVariant
    )
}

/**
 * Quiet, restrained section eyebrow + title header with optional inline action.
 */
@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    action: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (action != null) {
            Spacer(Modifier.width(NexaSpacing.xs))
            action()
        }
    }
}

/**
 * Quiet status indicator (6dp dot + clean typography) to avoid noisy rainbow pill overload.
 */
@Composable
fun StatusDotLabel(
    label: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(color)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Compact badge reserved strictly for high-signal risk tiers, feasibility verdicts, and urgent gates.
 */
@Composable
fun StatusChip(
    label: String,
    color: Color,
    icon: ImageVector? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(NexaRadius.xs),
        color = color.copy(alpha = 0.12f),
        border = BorderStroke(NexaBorder.hairline, color.copy(alpha = 0.30f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = color,
                    modifier = Modifier.size(12.dp)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = color,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun RiskTierBadge(tier: RiskTier, modifier: Modifier = Modifier) {
    val colors = LocalNexaColors.current
    val (tint, icon) = when (tier) {
        RiskTier.TIER_0_READ_ONLY -> colors.success to Icons.Outlined.CheckCircle
        RiskTier.TIER_1_REVERSIBLE_NAV -> colors.info to Icons.Outlined.Shield
        RiskTier.TIER_2_STATE_CHANGE -> colors.warning to Icons.Outlined.WarningAmber
        RiskTier.TIER_3_HIGH_IMPACT -> colors.danger to Icons.Outlined.Lock
    }
    StatusChip(label = tier.label, color = tint, icon = icon, modifier = modifier)
}

@Composable
fun FeasibilityBadge(status: FeasibilityStatus, modifier: Modifier = Modifier) {
    val colors = LocalNexaColors.current
    val (tint, icon) = when (status) {
        FeasibilityStatus.SUPPORTED_VERIFIED -> colors.success to Icons.Outlined.CheckCircle
        FeasibilityStatus.SUPPORTED_UNTESTED_ON_DEVICE -> colors.info to Icons.Outlined.Shield
        FeasibilityStatus.PARTIAL -> colors.warning to Icons.Outlined.WarningAmber
        FeasibilityStatus.BLOCKED_PERMISSION -> colors.warning to Icons.Outlined.Lock
        FeasibilityStatus.UNSUPPORTED, FeasibilityStatus.DENIED_BY_USER -> colors.danger to Icons.Outlined.ErrorOutline
    }
    StatusChip(label = status.label, color = tint, icon = icon, modifier = modifier)
}

/**
 * Clean interactive list row adhering to minimum 48dp touch target & Layout -> Decoration -> Interaction modifier order.
 */
@Composable
fun PrecisionListRow(
    title: String,
    subtitle: String? = null,
    leadingIcon: ImageVector? = null,
    leadingTint: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    trailing: (@Composable () -> Unit)? = null,
    onClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val clickableModifier = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 56.dp)
            .then(clickableModifier)
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.sm),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(NexaSpacing.sm)
    ) {
        if (leadingIcon != null) {
            Icon(
                imageVector = leadingIcon,
                contentDescription = null,
                tint = leadingTint,
                modifier = Modifier.size(NexaIconSize.md)
            )
        }
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (trailing != null) {
            trailing()
        }
    }
}

/**
 * Persistent floating Liquid Glass safety bar shown ONLY while screen capture,
 * active accessibility automation, running orchestration, or pending approvals exist.
 */
@Composable
fun ActiveDeviceAccessBanner(
    accessMode: DeviceAccessMode,
    captureActive: Boolean,
    accessibilityActive: Boolean,
    orchestrationRunning: Boolean,
    pendingApprovalCount: Int,
    onStopAllClick: () -> Unit,
    onOpenApprovals: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalNexaColors.current
    val showBanner = captureActive || accessibilityActive || orchestrationRunning || pendingApprovalCount > 0

    AnimatedVisibility(
        visible = showBanner,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        val accent = when {
            captureActive -> colors.danger
            pendingApprovalCount > 0 -> colors.warning
            orchestrationRunning -> colors.info
            else -> colors.success
        }
        LiquidGlassSurface(
            shape = RoundedCornerShape(NexaRadius.md),
            elevation = 8.dp,
            accentTint = accent,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = NexaSpacing.sm, vertical = NexaSpacing.xs),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
            ) {
                Icon(
                    imageVector = when {
                        captureActive -> Icons.Outlined.RadioButtonChecked
                        pendingApprovalCount > 0 -> Icons.Outlined.WarningAmber
                        else -> Icons.Outlined.Shield
                    },
                    contentDescription = "Active device session status",
                    tint = accent,
                    modifier = Modifier.size(NexaIconSize.md)
                )
                Column(modifier = Modifier.weight(1f)) {
                    val headline = when {
                        captureActive -> "Screen Capture Active"
                        pendingApprovalCount > 0 -> "$pendingApprovalCount Pending Approval${if (pendingApprovalCount > 1) "s" else ""}"
                        orchestrationRunning -> "Orchestration Running"
                        else -> "UI Assist Active · ${accessMode.code}"
                    }
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(accessMode.code)
                            if (accessibilityActive) append(" · Accessibility On")
                            if (captureActive) append(" · Sharing Screen")
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (pendingApprovalCount > 0 && !captureActive) {
                    Button(
                        onClick = onOpenApprovals,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.warning,
                            contentColor = colors.onWarning
                        ),
                        shape = RoundedCornerShape(NexaRadius.sm),
                        modifier = Modifier
                            .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                            .testTag("banner_review_approvals_button")
                    ) {
                        Text("Review", style = MaterialTheme.typography.labelLarge)
                    }
                }
                Button(
                    onClick = onStopAllClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = colors.danger,
                        contentColor = colors.onDanger
                    ),
                    shape = RoundedCornerShape(NexaRadius.sm),
                    modifier = Modifier
                        .defaultMinSize(minHeight = NexaTouchTarget.minSize)
                        .testTag("banner_stop_all_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.StopCircle,
                        contentDescription = "Stop All",
                        modifier = Modifier.size(NexaIconSize.xs)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Stop", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

/**
 * High-contrast solid terminal block — NEVER uses glass/blur behind code or logs.
 */
@Composable
fun TerminalOutputBlock(
    title: String,
    stdout: String,
    stderr: String = "",
    exitCode: Int? = null,
    modifier: Modifier = Modifier
) {
    val colors = LocalNexaColors.current
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(NexaRadius.sm),
        color = colors.terminalBg,
        border = BorderStroke(NexaBorder.hairline, MaterialTheme.colorScheme.outline)
    ) {
        Column(modifier = Modifier.padding(NexaSpacing.sm)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (exitCode != null) {
                    Spacer(Modifier.width(NexaSpacing.xs))
                    Text(
                        text = "exit $exitCode",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (exitCode == 0) colors.success else colors.danger
                    )
                }
            }
            Spacer(Modifier.height(NexaSpacing.xs))
            if (stdout.isNotBlank()) {
                Text(
                    text = stdout,
                    style = MonoCodeStyle,
                    color = TerminalStdoutText,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                )
            }
            if (stderr.isNotBlank()) {
                if (stdout.isNotBlank()) Spacer(Modifier.height(NexaSpacing.xs))
                Text(
                    text = "stderr:\n$stderr",
                    style = MonoCodeStyle,
                    color = TerminalStderrText,
                    modifier = Modifier.horizontalScroll(rememberScrollState())
                )
            }
            if (stdout.isBlank() && stderr.isBlank()) {
                Text(
                    text = "(no output)",
                    style = MonoCodeStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun EmptyStatePanel(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = NexaSpacing.md, vertical = NexaSpacing.xl),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(NexaSpacing.xs)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(NexaIconSize.lg)
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(NexaSpacing.xs))
            Button(
                onClick = onAction,
                shape = RoundedCornerShape(NexaRadius.sm),
                modifier = Modifier.defaultMinSize(minHeight = NexaTouchTarget.minSize)
            ) {
                Text(actionLabel)
            }
        }
    }
}
