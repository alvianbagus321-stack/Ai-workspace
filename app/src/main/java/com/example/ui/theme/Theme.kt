package com.example.ui.theme

import android.app.Activity
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import com.example.core.model.AccentTheme
import com.example.core.model.ThemeMode

private fun buildDarkColorScheme(accent: AccentPalette): ColorScheme = darkColorScheme(
    primary = accent.primary,
    onPrimary = accent.onPrimary,
    primaryContainer = accent.primaryContainer,
    onPrimaryContainer = accent.onPrimaryContainer,
    secondary = SteelSecondaryDark,
    onSecondary = SteelOnSecondaryDark,
    secondaryContainer = SteelContainerDark,
    onSecondaryContainer = SteelOnContainerDark,
    tertiary = TactileSuccessDark,
    onTertiary = Color(0xFF0B1F15),
    tertiaryContainer = Color(0xFF162A20),
    onTertiaryContainer = Color(0xFFBEEBD2),
    background = ObsidianBg,
    onBackground = ObsidianText,
    surface = ObsidianSurface,
    onSurface = ObsidianText,
    surfaceVariant = ObsidianElevated,
    onSurfaceVariant = ObsidianMuted,
    surfaceContainerLowest = ObsidianBg,
    surfaceContainerLow = ObsidianSurface,
    surfaceContainer = ObsidianElevated,
    surfaceContainerHigh = ObsidianHigh,
    outline = ObsidianBorder,
    outlineVariant = ObsidianHairline,
    error = TactileDangerDark,
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFF331817),
    onErrorContainer = Color(0xFFFAD2CE)
)

private fun buildLightColorScheme(accent: AccentPalette): ColorScheme = lightColorScheme(
    primary = accent.primary,
    onPrimary = accent.onPrimary,
    primaryContainer = accent.primaryContainer,
    onPrimaryContainer = accent.onPrimaryContainer,
    secondary = SteelSecondaryLight,
    onSecondary = SteelOnSecondaryLight,
    secondaryContainer = SteelContainerLight,
    onSecondaryContainer = SteelOnContainerLight,
    tertiary = TactileSuccessLight,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDF1E7),
    onTertiaryContainer = Color(0xFF103826),
    background = AlabasterBg,
    onBackground = AlabasterText,
    surface = AlabasterSurface,
    onSurface = AlabasterText,
    surfaceVariant = AlabasterElevated,
    onSurfaceVariant = AlabasterMuted,
    surfaceContainerLowest = AlabasterBg,
    surfaceContainerLow = AlabasterSurface,
    surfaceContainer = AlabasterElevated,
    surfaceContainerHigh = AlabasterHigh,
    outline = AlabasterBorder,
    outlineVariant = AlabasterHairline,
    error = TactileDangerLight,
    onError = Color.White,
    errorContainer = Color(0xFFFCE6E4),
    onErrorContainer = Color(0xFF6E1C17)
)

val NexaShapes = Shapes(
    extraSmall = RoundedCornerShape(NexaRadius.xs),
    small = RoundedCornerShape(NexaRadius.sm),
    medium = RoundedCornerShape(NexaRadius.md),
    large = RoundedCornerShape(NexaRadius.lg),
    extraLarge = RoundedCornerShape(NexaRadius.dock)
)

@Immutable
data class NexaSemanticColors(
    val isDark: Boolean,
    val success: Color,
    val warning: Color,
    val onWarning: Color,
    val danger: Color,
    val onDanger: Color,
    val info: Color,
    val hairline: Color,
    val glassSurface: Color,
    val glassTrough: Color,
    val glassLensSurface: Color,
    val glassSpecularTop: Color,
    val glassSpecularBottom: Color,
    val glassFallbackSurface: Color,
    val ambientGlow: Color,
    val terminalBg: Color
)

@Immutable
data class NexaUiConfig(
    val liquidGlassEnabled: Boolean = true,
    val reducedMotion: Boolean = false
) {
    val microDurationMs: Int get() = if (reducedMotion) 0 else NexaMotion.MICRO_MS
    val smallDurationMs: Int get() = if (reducedMotion) 0 else NexaMotion.SMALL_MS
    val sheetDurationMs: Int get() = if (reducedMotion) 0 else NexaMotion.SHEET_MS
    val navDurationMs: Int get() = if (reducedMotion) 0 else NexaMotion.NAV_MS
}

val LocalNexaColors = staticCompositionLocalOf {
    NexaSemanticColors(
        isDark = true,
        success = TactileSuccessDark,
        warning = TactileWarningDark,
        onWarning = Color(0xFF1F1606),
        danger = TactileDangerDark,
        onDanger = Color(0xFFFFFFFF),
        info = TactileInfoDark,
        hairline = ObsidianHairline,
        glassSurface = Color(0xCC16181C),
        glassTrough = Color(0x990D0E11),
        glassLensSurface = Color(0x3DFFFFFF),
        glassSpecularTop = Color(0x47FFFFFF),
        glassSpecularBottom = Color(0x14FFFFFF),
        glassFallbackSurface = Color(0xF515171B),
        ambientGlow = Color(0x1AEB602A),
        terminalBg = TerminalBgDark
    )
}

val LocalNexaUiConfig = staticCompositionLocalOf { NexaUiConfig() }

@Composable
fun NexaAgentHubTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentTheme: AccentTheme = AccentTheme.SIGNAL_EMBER,
    liquidGlassEnabled: Boolean = true,
    reducedMotion: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            var ctx = view.context
            while (ctx is ContextWrapper) {
                if (ctx is Activity) break
                ctx = ctx.baseContext
            }
            val window = (ctx as? Activity)?.window
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme
                controller.isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    val accent = accentPaletteFor(accentTheme, darkTheme)
    val colorScheme = if (darkTheme) buildDarkColorScheme(accent) else buildLightColorScheme(accent)
    val semanticColors = if (darkTheme) {
        NexaSemanticColors(
            isDark = true,
            success = TactileSuccessDark,
            warning = TactileWarningDark,
            onWarning = Color(0xFF1F1606),
            danger = TactileDangerDark,
            onDanger = Color(0xFFFFFFFF),
            info = TactileInfoDark,
            hairline = ObsidianHairline,
            glassSurface = Color(0xCC17191E),
            glassTrough = Color(0xA60D0F12),
            glassLensSurface = Color(0x36FFFFFF),
            glassSpecularTop = Color(0x47FFFFFF),
            glassSpecularBottom = Color(0x14FFFFFF),
            glassFallbackSurface = Color(0xF515171B),
            ambientGlow = accent.ambientGlow,
            terminalBg = TerminalBgDark
        )
    } else {
        NexaSemanticColors(
            isDark = false,
            success = TactileSuccessLight,
            warning = TactileWarningLight,
            onWarning = Color(0xFFFFFFFF),
            danger = TactileDangerLight,
            onDanger = Color(0xFFFFFFFF),
            info = TactileInfoLight,
            hairline = AlabasterHairline,
            glassSurface = Color(0xEBFFFFFF),
            glassTrough = Color(0xE0D4DAE4),
            glassLensSurface = Color(0x28101318),
            glassSpecularTop = Color(0xFFFFFFFF),
            glassSpecularBottom = Color(0x3D101318),
            glassFallbackSurface = Color(0xFAFFFFFF),
            ambientGlow = accent.ambientGlow,
            terminalBg = TerminalBgLight
        )
    }

    CompositionLocalProvider(
        LocalNexaColors provides semanticColors,
        LocalNexaUiConfig provides NexaUiConfig(
            liquidGlassEnabled = liquidGlassEnabled,
            reducedMotion = reducedMotion
        )
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = NexaTypography,
            shapes = NexaShapes,
            content = content
        )
    }
}

@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    NexaAgentHubTheme(
        themeMode = if (darkTheme) ThemeMode.DARK else ThemeMode.LIGHT,
        content = content
    )
}
