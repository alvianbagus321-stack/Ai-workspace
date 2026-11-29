package com.example.ui.components

import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalNexaColors
import com.example.ui.theme.LocalNexaUiConfig
import com.example.ui.theme.MonoCodeStyle
import com.example.ui.theme.NexaBorder
import com.example.ui.theme.NexaIconSize
import com.example.ui.theme.NexaMotion
import com.example.ui.theme.NexaRadius
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Interactive Optical Liquid Glass AGSL RuntimeShader (API 33+).
 * Renders overhead Fresnel specular glass rim lighting, live touch-tracking lens bloom,
 * and subtle refractive edge caustics over smoked obsidian or alabaster glass.
 */
private const val INTERACTIVE_LIQUID_GLASS_AGSL = """
    uniform float2 iResolution;
    uniform float4 baseTint;
    uniform float4 rimTint;
    uniform float touchX;
    uniform float pressProgress;

    half4 main(float2 fragCoord) {
        float2 uv = fragCoord / max(iResolution, float2(1.0, 1.0));
        float topRim = smoothstep(0.24, 0.0, uv.y) * (0.14 + 0.16 * pressProgress);
        float bottomBounce = smoothstep(0.78, 1.0, uv.y) * (0.06 + 0.10 * pressProgress);

        float dx = (uv.x - touchX) * 2.05;
        float dy = (uv.y - 0.46) * 1.45;
        float dist = sqrt(dx * dx + dy * dy);
        float lensGlow = smoothstep(0.90, 0.0, dist) * (0.08 + 0.26 * pressProgress);

        float caustic = smoothstep(0.40, 0.0, abs(uv.x - touchX)) * smoothstep(0.22, 0.0, uv.y) * (0.12 + 0.26 * pressProgress);

        float luminanceMix = clamp(topRim + bottomBounce + lensGlow + caustic, 0.0, 0.58);
        float3 finalRgb = mix(baseTint.rgb, rimTint.rgb, luminanceMix);
        float finalAlpha = clamp(baseTint.a + pressProgress * 0.06, 0.0, 0.96);
        return half4(finalRgb, finalAlpha);
    }
"""

/**
 * Subtle architectural studio backdrop providing depth behind floating smoked-glass chrome
 * without generic purple/neon gradients.
 */
@Composable
fun ObsidianAtmosphereBackground(
    modifier: Modifier = Modifier
) {
    val bg = MaterialTheme.colorScheme.background
    val nexaColors = LocalNexaColors.current
    val surfaceLift = if (nexaColors.isDark) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.surfaceContainerHigh

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(color = bg)
        // Soft overhead studio spotlight (dark graphite lift in dark mode, subtle mineral depth in light mode)
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    surfaceLift.copy(alpha = if (nexaColors.isDark) 0.52f else 0.36f),
                    Color.Transparent
                ),
                center = Offset(size.width * 0.5f, size.height * 0.10f),
                radius = size.width * 0.95f
            )
        )
        // Restrained selectable-accent ambient bloom anchored subtly to upper-left stage
        drawRect(
            brush = Brush.radialGradient(
                colors = listOf(
                    nexaColors.ambientGlow,
                    Color.Transparent
                ),
                center = Offset(size.width * 0.16f, size.height * 0.22f),
                radius = size.width * 0.72f
            )
        )
    }
}

@Composable
fun LiquidGlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(NexaRadius.dock),
    elevation: Dp = 10.dp,
    accentTint: Color? = null,
    touchNormalizedX: Float = 0.5f,
    pressProgress: Float = 0f,
    content: @Composable BoxScope.() -> Unit
) {
    val nexaColors = LocalNexaColors.current
    val uiConfig = LocalNexaUiConfig.current
    val useGlass = uiConfig.liquidGlassEnabled && !uiConfig.reducedMotion

    val baseSurfaceColor = remember(nexaColors, useGlass, accentTint) {
        val base = if (useGlass) nexaColors.glassSurface else nexaColors.glassFallbackSurface
        if (accentTint != null) {
            Color(
                red = base.red * 0.92f + accentTint.red * 0.08f,
                green = base.green * 0.92f + accentTint.green * 0.08f,
                blue = base.blue * 0.92f + accentTint.blue * 0.08f,
                alpha = base.alpha
            )
        } else {
            base
        }
    }

    val borderBrush = remember(nexaColors, useGlass, accentTint, pressProgress) {
        val topAlpha = (0.36f + 0.34f * pressProgress).coerceAtMost(0.78f)
        if (useGlass) {
            Brush.verticalGradient(
                colors = listOf(
                    (accentTint ?: nexaColors.glassSpecularTop).copy(alpha = topAlpha),
                    nexaColors.glassSpecularBottom,
                    nexaColors.glassSpecularTop.copy(alpha = topAlpha * 0.35f)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(nexaColors.hairline, nexaColors.hairline)
            )
        }
    }

    val surfaceDrawingModifier = if (useGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val shader = remember { runCatching { RuntimeShader(INTERACTIVE_LIQUID_GLASS_AGSL) }.getOrNull() }
        if (shader != null) {
            Modifier.drawBehind {
                shader.setFloatUniform("iResolution", size.width, size.height)
                shader.setFloatUniform(
                    "baseTint",
                    baseSurfaceColor.red,
                    baseSurfaceColor.green,
                    baseSurfaceColor.blue,
                    baseSurfaceColor.alpha
                )
                val rim = accentTint ?: nexaColors.glassSpecularTop
                shader.setFloatUniform("rimTint", rim.red, rim.green, rim.blue, 1f)
                shader.setFloatUniform("touchX", touchNormalizedX.coerceIn(0f, 1f))
                shader.setFloatUniform("pressProgress", pressProgress.coerceIn(0f, 1f))
                drawRect(brush = ShaderBrush(shader))
            }
        } else {
            Modifier.drawBehind {
                drawRect(baseSurfaceColor)
                val cx = size.width * touchNormalizedX.coerceIn(0f, 1f)
                val spotRadius = size.width * (0.28f + 0.20f * pressProgress)
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            (accentTint ?: nexaColors.glassSpecularTop).copy(alpha = 0.14f + 0.20f * pressProgress),
                            Color.Transparent
                        ),
                        center = Offset(cx, size.height * 0.35f),
                        radius = spotRadius.coerceAtLeast(1f)
                    )
                )
            }
        }
    } else if (useGlass) {
        Modifier.drawBehind {
            drawRect(baseSurfaceColor)
            val cx = size.width * touchNormalizedX.coerceIn(0f, 1f)
            val spotRadius = size.width * (0.28f + 0.20f * pressProgress)
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        (accentTint ?: nexaColors.glassSpecularTop).copy(alpha = 0.12f + 0.20f * pressProgress),
                        Color.Transparent
                    ),
                    center = Offset(cx, size.height * 0.35f),
                    radius = spotRadius.coerceAtLeast(1f)
                )
            )
        }
    } else {
        Modifier.background(baseSurfaceColor)
    }

    Box(
        modifier = modifier
            .shadow(
                elevation = if (useGlass) elevation else 3.dp,
                shape = shape,
                ambientColor = Color.Black.copy(alpha = if (nexaColors.isDark) 0.50f else 0.10f),
                spotColor = Color.Black.copy(alpha = if (nexaColors.isDark) 0.56f else 0.12f)
            )
            .clip(shape)
            .then(surfaceDrawingModifier)
            .border(
                width = if (useGlass) NexaBorder.standard else NexaBorder.hairline,
                brush = borderBrush,
                shape = shape
            ),
        content = content
    )
}

/**
 * Tactile circular smoked-glass hardware button with physical press-down spring,
 * overhead specular stroke, and optional active accent ring.
 */
@Composable
fun TactileGlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    active: Boolean = false,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    accentColor: Color = MaterialTheme.colorScheme.primary
) {
    val uiConfig = LocalNexaUiConfig.current
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    val pressProgress by animateFloatAsState(
        targetValue = if (pressed && !uiConfig.reducedMotion) 1f else 0f,
        animationSpec = NexaMotion.snapSpring(),
        label = "circle_btn_press"
    )
    val scale = 1f - 0.06f * pressProgress

    LiquidGlassSurface(
        modifier = modifier
            .size(size)
            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics {
                role = Role.Button
                onClick(label = contentDescription) {
                    onClick()
                    true
                }
            }
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() }
                )
            },
        shape = CircleShape,
        elevation = if (pressed) 4.dp else 10.dp,
        accentTint = if (active) accentColor else null,
        touchNormalizedX = 0.5f,
        pressProgress = pressProgress
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = if (active) accentColor else tint,
            modifier = Modifier
                .align(Alignment.Center)
                .size(NexaIconSize.md)
        )
    }
}

/**
 * Tactile Industrial Glass Capsule Scrubber (inspired by physical hardware sliders).
 * Users can tap or drag horizontally across the recessed dark-glass trough to adjust discrete values
 * (such as Max Concurrent Agents 1..6) with smooth spring fill, optical rim glow, and haptic detents.
 */
@Composable
fun TactileGlassCapsuleScrubber(
    value: Int,
    minValue: Int,
    maxValue: Int,
    label: String,
    trailingIcon: ImageVector,
    onValueChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    valueFormatter: (Int) -> String = { it.toString() }
) {
    val nexaColors = LocalNexaColors.current
    val uiConfig = LocalNexaUiConfig.current
    val haptic = LocalHapticFeedback.current
    val range = (maxValue - minValue).coerceAtLeast(1)

    var widthPx by remember { mutableFloatStateOf(1f) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember(value) {
        mutableFloatStateOf(((value - minValue).toFloat() / range.toFloat()).coerceIn(0f, 1f))
    }
    var lastEmitted by remember(value) { mutableIntStateOf(value) }

    val animatedFraction by animateFloatAsState(
        targetValue = if (isDragging) dragFraction else ((value - minValue).toFloat() / range.toFloat()).coerceIn(0f, 1f),
        animationSpec = NexaMotion.liquidSpring(),
        label = "capsule_scrubber_fill"
    )
    val pressProgress by animateFloatAsState(
        targetValue = if (isDragging && !uiConfig.reducedMotion) 1f else 0f,
        animationSpec = NexaMotion.snapSpring(),
        label = "capsule_scrubber_press"
    )

    val displayValue = if (isDragging) {
        (minValue + (dragFraction * range).roundToInt()).coerceIn(minValue, maxValue)
    } else {
        value.coerceIn(minValue, maxValue)
    }

    fun updateFromX(x: Float) {
        val f = (x / widthPx).coerceIn(0f, 1f)
        dragFraction = f
        val nextVal = (minValue + (f * range).roundToInt()).coerceIn(minValue, maxValue)
        if (nextVal != lastEmitted) {
            lastEmitted = nextVal
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onValueChange(nextVal)
        }
    }

    Box(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(27.dp))
            .background(nexaColors.glassTrough)
            .border(
                width = NexaBorder.standard,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        nexaColors.glassSpecularTop.copy(alpha = 0.24f + 0.22f * pressProgress),
                        nexaColors.glassSpecularBottom
                    )
                ),
                shape = RoundedCornerShape(27.dp)
            )
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(minValue, maxValue) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isDragging = true
                    updateFromX(down.position.x)
                    var active = true
                    while (active) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            active = false
                        } else {
                            updateFromX(change.position.x)
                            change.consume()
                        }
                    }
                    isDragging = false
                }
            }
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val fillWidth = (maxWidth * (0.28f + 0.72f * animatedFraction)).coerceAtMost(maxWidth)
            Box(
                modifier = Modifier
                    .width(fillWidth)
                    .fillMaxHeight()
                    .padding(3.dp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.surfaceContainerHigh,
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.30f + 0.22f * pressProgress)
                            )
                        )
                    )
                    .border(
                        width = NexaBorder.hairline,
                        color = nexaColors.glassSpecularTop.copy(alpha = 0.36f + 0.26f * pressProgress),
                        shape = RoundedCornerShape(24.dp)
                    )
            )
        }

        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = valueFormatter(displayValue),
                    style = MonoCodeStyle,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                imageVector = trailingIcon,
                contentDescription = label,
                tint = if (isDragging) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(NexaIconSize.sm)
            )
        }
    }
}

data class GlassNavDestination(
    val id: String,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val badgeCount: Int = 0
)

/**
 * Interactive Liquid Glass Floating Navigation Dock:
 * - Tap any icon to switch immediately.
 * - Press & Hold ("ditahan") anywhere on the dock to inflate the optical Liquid Glass capsule lens,
 *   intensify specular edge refraction & caustic highlight, and trigger haptic feedback.
 * - Drag / Scrub horizontally ("scroll di ikon bawah") across the bottom icons so the translucent
 *   Liquid Glass lens glides smoothly with velocity-responsive liquid squash-and-stretch, magnifies
 *   the hovered icon with haptic detents, and commits the destination upon release.
 */
@Composable
fun InteractiveLiquidGlassDock(
    destinations: List<GlassNavDestination>,
    selectedIndex: Int,
    onSelectIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val nexaColors = LocalNexaColors.current
    val uiConfig = LocalNexaUiConfig.current
    val haptic = LocalHapticFeedback.current
    val coroutineScope = rememberCoroutineScope()
    val density = LocalDensity.current

    val count = destinations.size.coerceAtLeast(1)
    var dockWidthPx by remember { mutableFloatStateOf(1f) }
    var isPressedOrDragging by remember { mutableStateOf(false) }
    var hoveredIndex by remember(selectedIndex) { mutableIntStateOf(selectedIndex.coerceIn(0, count - 1)) }
    var rawDragStretch by remember { mutableFloatStateOf(0f) }

    val lensSlotAnim = remember { Animatable(selectedIndex.toFloat()) }

    LaunchedEffect(selectedIndex, isPressedOrDragging) {
        if (!isPressedOrDragging) {
            hoveredIndex = selectedIndex.coerceIn(0, count - 1)
            rawDragStretch = 0f
            if (uiConfig.reducedMotion) {
                lensSlotAnim.snapTo(selectedIndex.toFloat())
            } else {
                lensSlotAnim.animateTo(
                    targetValue = selectedIndex.toFloat(),
                    animationSpec = NexaMotion.liquidSpring()
                )
            }
        }
    }

    val pressProgress by animateFloatAsState(
        targetValue = if (isPressedOrDragging && !uiConfig.reducedMotion) 1f else 0f,
        animationSpec = NexaMotion.liquidSpring(),
        label = "glass_press_progress"
    )

    val liquidStretch by animateFloatAsState(
        targetValue = if (isPressedOrDragging && !uiConfig.reducedMotion) rawDragStretch else 0f,
        animationSpec = NexaMotion.snapSpring(),
        label = "glass_liquid_stretch"
    )

    val dockScale by animateFloatAsState(
        targetValue = if (isPressedOrDragging && !uiConfig.reducedMotion) 1.024f else 1f,
        animationSpec = NexaMotion.liquidSpring(),
        label = "dock_hold_scale"
    )

    val normalizedTouchX = ((lensSlotAnim.value + 0.5f) / count.toFloat()).coerceIn(0.05f, 0.95f)

    fun slotFromX(xPx: Float): Float {
        val paddingPx = with(density) { 6.dp.toPx() }
        val usableWidth = (dockWidthPx - paddingPx * 2f).coerceAtLeast(1f)
        val slotWidth = usableWidth / count.toFloat()
        return ((xPx - paddingPx) / slotWidth - 0.5f).coerceIn(0f, (count - 1).toFloat())
    }

    LiquidGlassSurface(
        modifier = modifier
            .fillMaxWidth()
            .widthIn(max = 500.dp)
            .height(68.dp)
            .graphicsLayer {
                scaleX = dockScale
                scaleY = dockScale
            }
            .onSizeChanged { dockWidthPx = it.width.toFloat().coerceAtLeast(1f) }
            .pointerInput(count, uiConfig.reducedMotion) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val initialSlot = slotFromX(down.position.x)
                    val initialIdx = initialSlot.roundToInt().coerceIn(0, count - 1)

                    isPressedOrDragging = true
                    hoveredIndex = initialIdx
                    rawDragStretch = 0f
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    coroutineScope.launch {
                        if (uiConfig.reducedMotion) {
                            lensSlotAnim.snapTo(initialSlot)
                        } else {
                            lensSlotAnim.animateTo(initialSlot, NexaMotion.snapSpring())
                        }
                    }

                    var lastPointerX = down.position.x
                    var pointerActive = true
                    while (pointerActive) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null || !change.pressed) {
                            pointerActive = false
                        } else {
                            val x = change.position.x
                            val deltaX = x - lastPointerX
                            if (abs(deltaX) > 1.2f) {
                                lastPointerX = x
                                val dragSlot = slotFromX(x)
                                val nextIdx = dragSlot.roundToInt().coerceIn(0, count - 1)
                                if (nextIdx != hoveredIndex) {
                                    hoveredIndex = nextIdx
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                rawDragStretch = (abs(deltaX) / 36f).coerceIn(0f, 1f)
                                coroutineScope.launch {
                                    lensSlotAnim.snapTo(dragSlot)
                                }
                                change.consume()
                            } else {
                                rawDragStretch *= 0.8f
                            }
                        }
                    }

                    val finalIdx = hoveredIndex.coerceIn(0, count - 1)
                    rawDragStretch = 0f
                    isPressedOrDragging = false
                    onSelectIndex(finalIdx)
                    coroutineScope.launch {
                        if (uiConfig.reducedMotion) {
                            lensSlotAnim.snapTo(finalIdx.toFloat())
                        } else {
                            lensSlotAnim.animateTo(finalIdx.toFloat(), NexaMotion.liquidSpring())
                        }
                    }
                }
            },
        shape = RoundedCornerShape(NexaRadius.dock),
        elevation = if (isPressedOrDragging) 18.dp else 12.dp,
        accentTint = if (isPressedOrDragging) MaterialTheme.colorScheme.primary else null,
        touchNormalizedX = normalizedTouchX,
        pressProgress = pressProgress
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 6.dp)
        ) {
            val slotWidthDp = maxWidth / count
            val slotWidthPx = with(density) { slotWidthDp.toPx() }

            val lensScaleX = 1f + 0.09f * pressProgress + 0.14f * liquidStretch
            val lensScaleY = 1f + 0.13f * pressProgress - 0.04f * liquidStretch
            val lensBorderAlpha = if (nexaColors.isDark) 0.30f + 0.44f * pressProgress else 0.48f + 0.38f * pressProgress

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(x = (lensSlotAnim.value * slotWidthPx).roundToInt(), y = 0)
                    }
                    .width(slotWidthDp)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleX = lensScaleX
                        scaleY = lensScaleY
                    }
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        if (uiConfig.liquidGlassEnabled && !uiConfig.reducedMotion) {
                            Brush.verticalGradient(
                                colors = listOf(
                                    nexaColors.glassSpecularTop.copy(
                                        alpha = (if (nexaColors.isDark) 0.14f else 0.38f) + 0.14f * pressProgress
                                    ),
                                    nexaColors.glassLensSurface.copy(
                                        alpha = (nexaColors.glassLensSurface.alpha + 0.14f * pressProgress).coerceAtMost(0.55f)
                                    ),
                                    MaterialTheme.colorScheme.primary.copy(
                                        alpha = 0.08f + 0.16f * pressProgress
                                    )
                                )
                            )
                        } else {
                            Brush.verticalGradient(
                                listOf(
                                    MaterialTheme.colorScheme.primaryContainer,
                                    MaterialTheme.colorScheme.primaryContainer
                                )
                            )
                        }
                    )
                    .border(
                        width = if (isPressedOrDragging) NexaBorder.emphasis else NexaBorder.hairline,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                nexaColors.glassSpecularTop.copy(alpha = lensBorderAlpha),
                                nexaColors.glassSpecularBottom.copy(alpha = lensBorderAlpha * 0.45f)
                            )
                        ),
                        shape = RoundedCornerShape(22.dp)
                    )
            )

            Row(
                modifier = Modifier.fillMaxSize(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEachIndexed { idx, dest ->
                    val isFocused = idx == hoveredIndex
                    val proximity = (1f - abs(lensSlotAnim.value - idx.toFloat())).coerceIn(0f, 1f)
                    val iconScale = if (uiConfig.reducedMotion) {
                        1f
                    } else {
                        1f + proximity * (0.08f + 0.16f * pressProgress)
                    }
                    val liftPx = if (uiConfig.reducedMotion) {
                        0f
                    } else {
                        with(density) { (-proximity * (2.dp.toPx() + 4.dp.toPx() * pressProgress)) }
                    }
                    val slotAlpha = if (uiConfig.reducedMotion) {
                        1f
                    } else {
                        1f - (1f - proximity) * 0.24f * pressProgress
                    }
                    val contentColor = if (isFocused) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .defaultMinSize(minHeight = 48.dp)
                            .graphicsLayer { alpha = slotAlpha }
                            .semantics(mergeDescendants = true) {
                                role = Role.Tab
                                selected = isFocused
                                onClick(label = dest.label) {
                                    onSelectIndex(idx)
                                    true
                                }
                            }
                            .testTag("nav_${dest.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier.graphicsLayer {
                                scaleX = iconScale
                                scaleY = iconScale
                                translationY = liftPx
                            }
                        ) {
                            val icon = if (isFocused) dest.selectedIcon else dest.unselectedIcon
                            if (dest.badgeCount > 0) {
                                BadgedBox(badge = { Badge { Text(dest.badgeCount.toString()) } }) {
                                    Icon(
                                        imageVector = icon,
                                        contentDescription = dest.label,
                                        tint = contentColor,
                                        modifier = Modifier.size(NexaIconSize.md)
                                    )
                                }
                            } else {
                                Icon(
                                    imageVector = icon,
                                    contentDescription = dest.label,
                                    tint = contentColor,
                                    modifier = Modifier.size(NexaIconSize.md)
                                )
                            }
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = dest.label,
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Normal,
                            color = contentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

/**
 * Tactile Press-and-Hold Liquid Glass Pill for floating contextual controls.
 */
@Composable
fun InteractiveLiquidGlassPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    accentTint: Color? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val uiConfig = LocalNexaUiConfig.current
    val haptic = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    var touchXNorm by remember { mutableFloatStateOf(0.5f) }
    var widthPx by remember { mutableFloatStateOf(1f) }

    val pressProgress by animateFloatAsState(
        targetValue = if (pressed && !uiConfig.reducedMotion) 1f else 0f,
        animationSpec = NexaMotion.liquidSpring(),
        label = "pill_press_progress"
    )
    val scale = 1f + 0.025f * pressProgress

    LiquidGlassSurface(
        modifier = modifier
            .defaultMinSize(minHeight = 48.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .onSizeChanged { widthPx = it.width.toFloat().coerceAtLeast(1f) }
            .semantics(mergeDescendants = true) {
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            }
            .pointerInput(onClick) {
                detectTapGestures(
                    onPress = { offset ->
                        touchXNorm = (offset.x / widthPx).coerceIn(0f, 1f)
                        pressed = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { onClick() }
                )
            },
        shape = RoundedCornerShape(NexaRadius.lg),
        elevation = if (pressed) 14.dp else 6.dp,
        accentTint = accentTint,
        touchNormalizedX = touchXNorm,
        pressProgress = pressProgress,
        content = content
    )
}
