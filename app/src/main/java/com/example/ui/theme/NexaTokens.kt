package com.example.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.ui.unit.dp

/**
 * Centralized Design Tokens for Nexa Agent Hub — Precision Glass Workspace.
 * All screens and components must reference these tokens instead of scattering arbitrary values.
 */
object NexaSpacing {
    val xxxs = 2.dp
    val xxs = 4.dp
    val xsPlus = 6.dp
    val xs = 8.dp
    val sm = 12.dp
    val smPlus = 14.dp
    val md = 16.dp
    val mdPlus = 20.dp
    val lg = 24.dp
    val xl = 32.dp
    val xxl = 40.dp
    val sectionGap = 20.dp
    val screenHorizontal = 16.dp
    val dockClearance = 132.dp
}

object NexaRadius {
    val xs = 6.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 20.dp
    val dock = 28.dp
    val pill = 999.dp
}

object NexaBorder {
    val hairline = 0.75.dp
    val standard = 1.dp
    val emphasis = 1.25.dp
}

object NexaIconSize {
    val xs = 14.dp
    val sm = 18.dp
    val md = 20.dp
    val lg = 24.dp
}

object NexaTouchTarget {
    val minSize = 48.dp
    val heroButtonHeight = 52.dp
    val dockHeight = 68.dp
}

object NexaMotion {
    const val MICRO_MS = 130
    const val SMALL_MS = 200
    const val SHEET_MS = 260
    const val NAV_MS = 240

    fun <T> liquidSpring() = spring<T>(
        dampingRatio = 0.74f,
        stiffness = Spring.StiffnessMediumLow
    )

    fun <T> snapSpring() = spring<T>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMedium
    )
}
