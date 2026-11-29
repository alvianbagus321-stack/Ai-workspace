package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.core.model.DeviceAccessMode
import com.example.core.model.ExecutionLoopStage
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.LocalNexaUiConfig
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaRadius
import com.example.ui.theme.NexaSpacing
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Sculptural Multi-Agent Orchestration Instrument Stage for Home Dashboard.
 * Renders a machined obsidian radial ring visualizing the 9-stage Execution Loop,
 * live agent node occupancy, and asymmetric floating smoked-glass telemetry pills.
 */
@Composable
fun OrchestrationCoreStage(
    activeAgents: Int,
    totalAgents: Int,
    currentStage: ExecutionLoopStage,
    isRunning: Boolean,
    bridgeConnected: Boolean,
    bridgePort: Int,
    accessMode: DeviceAccessMode,
    deviceAbi: String,
    onProbeBridge: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    val primary = MaterialTheme.colorScheme.primary
    val surfaceColor = MaterialTheme.colorScheme.surface
    val surfaceHigh = MaterialTheme.colorScheme.surfaceContainerHigh
    val outline = MaterialTheme.colorScheme.outline
    val onSurface = MaterialTheme.colorScheme.onSurface
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(232.dp)
    ) {
        // Machined radial orchestration dial offset slightly left-of-center for asymmetric balance
        Canvas(
            modifier = Modifier
                .fillMaxSize()
        ) {
            val cx = size.width * 0.36f
            val cy = size.height * 0.52f
            val outerR = size.height * 0.44f
            val midR = outerR * 0.78f
            val innerR = outerR * 0.56f

            // Ambient shadow halo beneath machined housing
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (if (isRunning) primary else surfaceHigh).copy(alpha = if (nexaColors.isDark) 0.24f else 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = outerR * 1.42f
                ),
                radius = outerR * 1.42f,
                center = Offset(cx, cy)
            )

            // Outer obsidian chassis disc with directional overhead highlight
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        surfaceHigh,
                        surfaceColor
                    ),
                    start = Offset(cx - outerR, cy - outerR),
                    end = Offset(cx + outerR, cy + outerR)
                ),
                radius = outerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        nexaColors.glassSpecularTop.copy(alpha = 0.40f),
                        outline.copy(alpha = 0.30f)
                    ),
                    startY = cy - outerR,
                    endY = cy + outerR
                ),
                radius = outerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Precision micro-perforation ring (industrial hardware mesh detail)
            val tickCount = 36
            val dotRadius = 1.15.dp.toPx()
            for (i in 0 until tickCount) {
                val angleRad = (i * (360f / tickCount) - 90f) * (PI / 180.0)
                val px = cx + (outerR * 0.89f) * cos(angleRad).toFloat()
                val py = cy + (outerR * 0.89f) * sin(angleRad).toFloat()
                drawCircle(
                    color = outline.copy(alpha = if (i % 4 == 0) 0.65f else 0.28f),
                    radius = dotRadius,
                    center = Offset(px, py)
                )
            }

            // 9-Stage Execution Loop segmented arc ring
            val stages = ExecutionLoopStage.entries
            val sweepPerStage = (360f / stages.size) - 6f
            val arcTopLeft = Offset(cx - midR, cy - midR)
            val arcSize = Size(midR * 2f, midR * 2f)
            stages.forEachIndexed { idx, stage ->
                val startAngle = -90f + idx * (360f / stages.size) + 3f
                val isCurrent = isRunning && currentStage == stage
                val isPassed = currentStage.stepIndex > stage.stepIndex
                val segColor = when {
                    isCurrent -> primary
                    isPassed -> nexaColors.success
                    else -> outline.copy(alpha = 0.42f)
                }
                drawArc(
                    color = segColor,
                    startAngle = startAngle,
                    sweepAngle = sweepPerStage,
                    useCenter = false,
                    topLeft = arcTopLeft,
                    size = arcSize,
                    style = Stroke(
                        width = if (isCurrent) 5.dp.toPx() else 2.5.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                )
            }

            // Inner recessed core aperture
            drawCircle(
                color = nexaColors.glassTrough,
                radius = innerR,
                center = Offset(cx, cy)
            )
            drawCircle(
                color = outline.copy(alpha = 0.35f),
                radius = innerR,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )

            // Plot configured agent nodes orbiting the inner ring
            val plottedNodes = totalAgents.coerceIn(1, 8)
            for (i in 0 until plottedNodes) {
                val angleRad = (-45f + i * (360f / plottedNodes)) * (PI / 180.0)
                val nx = cx + innerR * cos(angleRad).toFloat()
                val ny = cy + innerR * sin(angleRad).toFloat()
                val isNodeActive = i < activeAgents
                drawCircle(
                    color = if (isNodeActive) primary else muted.copy(alpha = 0.55f),
                    radius = if (isNodeActive) 4.dp.toPx() else 2.5.dp.toPx(),
                    center = Offset(nx, ny)
                )
            }
        }

        // Core numerical readout centered inside the left-anchored machined dial
        Box(
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "$activeAgents/$totalAgents",
                    style = MaterialTheme.typography.displaySmall.copy(
                        fontSize = 30.sp,
                        fontFeatureSettings = "tnum"
                    ),
                    color = onSurface
                )
                Text(
                    text = if (isRunning) currentStage.label.uppercase() else "AGENTS READY",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isRunning) primary else muted
                )
            }
        }

        // Asymmetric Right-Side Floating Smoked-Glass Telemetry Pills (Zero Clutter)
        Column(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Bridge Pill (Tappable to probe Termux bridge)
            LiquidGlassSurface(
                shape = RoundedCornerShape(NexaRadius.pill),
                elevation = 8.dp,
                accentTint = if (bridgeConnected) nexaColors.success else null,
                modifier = Modifier
                    .defaultMinSize(minHeight = 40.dp)
                    .clickable(onClick = onProbeBridge)
                    .testTag("core_stage_bridge_pill")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(if (bridgeConnected) nexaColors.success else primary)
                    )
                    Text(
                        text = if (bridgeConnected) "127.0.0.1:$bridgePort" else "Bridge Offline",
                        style = MonoCodeStyle.copy(fontSize = 11.5.sp),
                        color = onSurface,
                        maxLines = 1
                    )
                }
            }

            // Access Mode Pill
            LiquidGlassSurface(
                shape = RoundedCornerShape(NexaRadius.pill),
                elevation = 6.dp,
                modifier = Modifier
                    .defaultMinSize(minHeight = 36.dp)
                    .clickable(onClick = onOpenSettings)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "${accessMode.code} · ${deviceAbi.uppercase()}",
                        style = MaterialTheme.typography.labelSmall,
                        color = muted,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Tactile dark modular Bento Tile with subtle overhead light bevel and crisp surface contrast.
 * Used to compose asymmetric spatial dashboards instead of monotonous full-width lists.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BentoTile(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    accentBorder: Color? = null,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val haptic = LocalHapticFeedback.current
    val shape = RoundedCornerShape(NexaRadius.lg)
    val bgBrush = if (nexaColors.isDark) {
        if (highlighted) {
            Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surfaceContainerHigh,
                    MaterialTheme.colorScheme.surface
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surfaceContainer,
                    MaterialTheme.colorScheme.surface
                )
            )
        }
    } else {
        if (highlighted) {
            Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surface,
                    MaterialTheme.colorScheme.surfaceContainer
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    MaterialTheme.colorScheme.surface,
                    MaterialTheme.colorScheme.surface
                )
            )
        }
    }
    val borderBrush = if (nexaColors.isDark) {
        Brush.verticalGradient(
            colors = listOf(
                (accentBorder ?: nexaColors.glassSpecularTop).copy(alpha = if (accentBorder != null) 0.58f else 0.24f),
                MaterialTheme.colorScheme.outlineVariant
            )
        )
    } else {
        Brush.verticalGradient(
            colors = listOf(
                accentBorder?.copy(alpha = 0.72f) ?: MaterialTheme.colorScheme.outline,
                accentBorder?.copy(alpha = 0.45f) ?: MaterialTheme.colorScheme.outlineVariant
            )
        )
    }

    val clickMod = when {
        onLongClick != null -> Modifier.combinedClickable(
            onClick = { onClick?.invoke() },
            onLongClick = {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                onLongClick()
            }
        )
        onClick != null -> Modifier.clickable(onClick = onClick)
        else -> Modifier
    }

    CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
        Column(
            modifier = modifier
                .shadow(
                    elevation = if (nexaColors.isDark) 0.dp else if (highlighted) 6.dp else 2.dp,
                    shape = shape,
                    ambientColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f),
                    spotColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f)
                )
                .clip(shape)
                .background(bgBrush)
                .border(width = NexaBorder.standard, brush = borderBrush, shape = shape)
                .then(clickMod)
                .padding(NexaSpacing.md),
            content = content
        )
    }
}

/**
 * Recessed dark-glass / ceramic-slate segmented pill bar replacing plain underlined Material tab strips.
 */
@Composable
fun SegmentedCapsuleBar(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    tagPrefix: String,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    val uiConfig = LocalNexaUiConfig.current

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(NexaRadius.pill),
        color = nexaColors.glassTrough,
        border = BorderStroke(
            NexaBorder.hairline,
            if (nexaColors.isDark) MaterialTheme.colorScheme.outlineVariant else MaterialTheme.colorScheme.outline
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            labels.forEachIndexed { idx, label ->
                val selected = idx == selectedIndex
                val selectedBg = if (nexaColors.isDark) {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                } else {
                    MaterialTheme.colorScheme.surface
                }
                val pillBg by animateColorAsState(
                    targetValue = if (selected) selectedBg else Color.Transparent,
                    animationSpec = tween(uiConfig.microDurationMs),
                    label = "seg_pill_bg"
                )
                val textColor by animateColorAsState(
                    targetValue = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(uiConfig.microDurationMs),
                    label = "seg_pill_text"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .defaultMinSize(minHeight = 40.dp)
                        .then(
                            if (selected && !nexaColors.isDark) {
                                Modifier.shadow(
                                    elevation = 2.dp,
                                    shape = RoundedCornerShape(NexaRadius.pill),
                                    ambientColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.14f),
                                    spotColor = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.18f)
                                )
                            } else Modifier
                        )
                        .clip(RoundedCornerShape(NexaRadius.pill))
                        .background(pillBg)
                        .then(
                            if (selected) {
                                Modifier.border(
                                    width = NexaBorder.hairline,
                                    color = if (nexaColors.isDark) nexaColors.glassSpecularTop.copy(alpha = 0.28f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(NexaRadius.pill)
                                )
                            } else Modifier
                        )
                        .clickable { onSelect(idx) }
                        .testTag("${tagPrefix}_$idx"),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 8.dp)
                    )
                }
            }
        }
    }
}
