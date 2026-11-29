package com.example.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import com.example.core.model.AccentTheme

// ============================================================================
// Tactile Obsidian Glass — Dark Palette (Matte Carbon + Selectable Chromatic Accent)
// ============================================================================
val ObsidianBg = Color(0xFF0A0B0D)
val ObsidianSurface = Color(0xFF131518)
val ObsidianElevated = Color(0xFF1B1E23)
val ObsidianHigh = Color(0xFF242830)
val ObsidianBorder = Color(0xFF2E333D)
val ObsidianHairline = Color(0xFF1F232A)

// Signature Default Chromatic Accent — Industrial Signal Ember
val EmberPrimaryDark = Color(0xFFEB602A)
val EmberOnPrimaryDark = Color(0xFFFFFFFF)
val EmberContainerDark = Color(0xFF331B12)
val EmberOnContainerDark = Color(0xFFFFC7B0)

// Neutral Steel Secondary (zero competing neon hues)
val SteelSecondaryDark = Color(0xFFB4BCC8)
val SteelOnSecondaryDark = Color(0xFF14171C)
val SteelContainerDark = Color(0xFF23272F)
val SteelOnContainerDark = Color(0xFFE1E5EC)

val ObsidianText = Color(0xFFF3F4F6)
val ObsidianMuted = Color(0xFF8B929E)

// Restrained Functional Semantics (Dark)
val TactileSuccessDark = Color(0xFF5BB98B)
val TactileWarningDark = Color(0xFFE3A84B)
val TactileDangerDark = Color(0xFFE25C54)
val TactileInfoDark = Color(0xFF9EB8E0)

// ============================================================================
// Architectural Alabaster — Light Palette (Cool Mineral Canvas + Crisp Ceramic Surfaces)
// ============================================================================
val AlabasterBg = Color(0xFFE5E8EE)
val AlabasterSurface = Color(0xFFFFFFFF)
val AlabasterElevated = Color(0xFFF6F7FA)
val AlabasterHigh = Color(0xFFD8DEE8)
val AlabasterBorder = Color(0xFFB5BECC)
val AlabasterHairline = Color(0xFFC9D0DC)

val EmberPrimaryLight = Color(0xFFD14B1A)
val EmberOnPrimaryLight = Color(0xFFFFFFFF)
val EmberContainerLight = Color(0xFFFCE7DF)
val EmberOnContainerLight = Color(0xFF541C08)

val SteelSecondaryLight = Color(0xFF3E4654)
val SteelOnSecondaryLight = Color(0xFFFFFFFF)
val SteelContainerLight = Color(0xFFDCE1EA)
val SteelOnContainerLight = Color(0xFF171C24)

val AlabasterText = Color(0xFF101318)
val AlabasterMuted = Color(0xFF4C5462)

// Restrained Functional Semantics (Light)
val TactileSuccessLight = Color(0xFF237A52)
val TactileWarningLight = Color(0xFFA66B14)
val TactileDangerLight = Color(0xFFC13B33)
val TactileInfoLight = Color(0xFF355C96)

// Solid High-Contrast Terminal & Code Surfaces (Never Blurred)
val TerminalBgDark = Color(0xFF07080A)
val TerminalBgLight = Color(0xFF121418)
val TerminalStdoutText = Color(0xFFE9ECF0)
val TerminalStderrText = Color(0xFFF49D96)
val TerminalDiffAddBg = Color(0x245BB98B)
val TerminalDiffDelBg = Color(0x24E25C54)
val TerminalDiffAddText = Color(0xFF97E0BA)
val TerminalDiffDelText = Color(0xFFF6A7A1)

@Immutable
data class AccentPalette(
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val ambientGlow: Color
)

fun accentSwatchColor(accentTheme: AccentTheme, darkTheme: Boolean): Color =
    Color(if (darkTheme) accentTheme.darkSwatchHex else accentTheme.lightSwatchHex)

fun accentPaletteFor(accentTheme: AccentTheme, darkTheme: Boolean): AccentPalette {
    return if (darkTheme) {
        when (accentTheme) {
            AccentTheme.SIGNAL_EMBER -> AccentPalette(
                primary = EmberPrimaryDark,
                onPrimary = EmberOnPrimaryDark,
                primaryContainer = EmberContainerDark,
                onPrimaryContainer = EmberOnContainerDark,
                ambientGlow = Color(0x1CEB602A)
            )
            AccentTheme.ICE_COBALT -> AccentPalette(
                primary = Color(0xFF4C8DFF),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFF142442),
                onPrimaryContainer = Color(0xFFC5DCFF),
                ambientGlow = Color(0x1C4C8DFF)
            )
            AccentTheme.JADE_MINT -> AccentPalette(
                primary = Color(0xFF34B388),
                onPrimary = Color(0xFF071E16),
                primaryContainer = Color(0xFF122C23),
                onPrimaryContainer = Color(0xFFADEAD3),
                ambientGlow = Color(0x1C34B388)
            )
            AccentTheme.TITANIUM_VIOLET -> AccentPalette(
                primary = Color(0xFF8E74F7),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFF221A40),
                onPrimaryContainer = Color(0xFFDCD2FF),
                ambientGlow = Color(0x1C8E74F7)
            )
            AccentTheme.AMBER_GOLD -> AccentPalette(
                primary = Color(0xFFE3A037),
                onPrimary = Color(0xFF1E1404),
                primaryContainer = Color(0xFF33250F),
                onPrimaryContainer = Color(0xFFFFE0A8),
                ambientGlow = Color(0x1CE3A037)
            )
            AccentTheme.MONOCHROME_STEEL -> AccentPalette(
                primary = Color(0xFFB4BCC8),
                onPrimary = Color(0xFF101318),
                primaryContainer = Color(0xFF262B33),
                onPrimaryContainer = Color(0xFFE6EAF0),
                ambientGlow = Color(0x18B4BCC8)
            )
        }
    } else {
        when (accentTheme) {
            AccentTheme.SIGNAL_EMBER -> AccentPalette(
                primary = EmberPrimaryLight,
                onPrimary = EmberOnPrimaryLight,
                primaryContainer = EmberContainerLight,
                onPrimaryContainer = EmberOnContainerLight,
                ambientGlow = Color(0x14D14B1A)
            )
            AccentTheme.ICE_COBALT -> AccentPalette(
                primary = Color(0xFF2864D9),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE2ECFF),
                onPrimaryContainer = Color(0xFF102B63),
                ambientGlow = Color(0x142864D9)
            )
            AccentTheme.JADE_MINT -> AccentPalette(
                primary = Color(0xFF1E8764),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFDDF5EC),
                onPrimaryContainer = Color(0xFF0B3D2C),
                ambientGlow = Color(0x141E8764)
            )
            AccentTheme.TITANIUM_VIOLET -> AccentPalette(
                primary = Color(0xFF664CD9),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFEDE8FF),
                onPrimaryContainer = Color(0xFF281966),
                ambientGlow = Color(0x14664CD9)
            )
            AccentTheme.AMBER_GOLD -> AccentPalette(
                primary = Color(0xFFB87812),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFFCF0D9),
                onPrimaryContainer = Color(0xFF4D3105),
                ambientGlow = Color(0x14B87812)
            )
            AccentTheme.MONOCHROME_STEEL -> AccentPalette(
                primary = Color(0xFF3F4754),
                onPrimary = Color(0xFFFFFFFF),
                primaryContainer = Color(0xFFE5E8ED),
                onPrimaryContainer = Color(0xFF171B21),
                ambientGlow = Color(0x123F4754)
            )
        }
    }
}
