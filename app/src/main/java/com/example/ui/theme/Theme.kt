package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.example.localcast.core.model.AccentPreset
import com.example.localcast.core.model.ThemeMode

private val LocalCastShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

private fun buildDarkScheme(accent: AccentPreset): ColorScheme {
    val (primary, secondary, container, onContainer) = when (accent) {
        AccentPreset.ELECTRIC_VIOLET -> Quad(ElectricViolet, ElectricVioletBright, ElectricVioletContainerDark, Color(0xFFEDE9FE))
        AccentPreset.CYAN_PULSE -> Quad(CyanPulse, CyanPulseBright, CyanContainerDark, Color(0xFFCFFAFE))
        AccentPreset.INDIGO_GLASS -> Quad(IndigoGlass, IndigoGlassBright, IndigoContainerDark, Color(0xFFE0E7FF))
        AccentPreset.MAGENTA_NOVA -> Quad(MagentaNova, MagentaNovaBright, MagentaContainerDark, Color(0xFFFCE7F3))
    }
    return darkColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = secondary,
        onSecondary = VoidBlack,
        secondaryContainer = GlassElevated,
        onSecondaryContainer = TextPrimaryDark,
        tertiary = CyanPulseBright,
        onTertiary = VoidBlack,
        background = VoidBlack,
        onBackground = TextPrimaryDark,
        surface = DeepSlate,
        onSurface = TextPrimaryDark,
        surfaceVariant = GlassSurface,
        onSurfaceVariant = TextSecondaryDark,
        surfaceContainerLowest = VoidBlack,
        surfaceContainerLow = DeepSlate,
        surfaceContainer = GlassSurface,
        surfaceContainerHigh = GlassElevated,
        surfaceContainerHighest = GlassHighlight,
        outline = OutlineDark,
        outlineVariant = Color(0x1FFFFFFF),
        error = StatusError,
        onError = Color.White,
    )
}

private fun buildLightScheme(accent: AccentPreset): ColorScheme {
    val (primary, secondary, container, onContainer) = when (accent) {
        AccentPreset.ELECTRIC_VIOLET -> Quad(ElectricVioletDeep, ElectricViolet, ElectricVioletContainerLight, Color(0xFF2E1065))
        AccentPreset.CYAN_PULSE -> Quad(Color(0xFF0E7490), CyanPulse, CyanContainerLight, Color(0xFF164E63))
        AccentPreset.INDIGO_GLASS -> Quad(Color(0xFF4338CA), IndigoGlass, IndigoContainerLight, Color(0xFF1E1B4B))
        AccentPreset.MAGENTA_NOVA -> Quad(Color(0xFFBE185D), MagentaNova, MagentaContainerLight, Color(0xFF500724))
    }
    return lightColorScheme(
        primary = primary,
        onPrimary = Color.White,
        primaryContainer = container,
        onPrimaryContainer = onContainer,
        secondary = secondary,
        onSecondary = Color.White,
        secondaryContainer = FrostElevated,
        onSecondaryContainer = TextPrimaryLight,
        tertiary = CyanPulse,
        onTertiary = Color.White,
        background = MistBackground,
        onBackground = TextPrimaryLight,
        surface = FrostSurface,
        onSurface = TextPrimaryLight,
        surfaceVariant = FrostElevated,
        onSurfaceVariant = TextSecondaryLight,
        surfaceContainerLowest = FrostSurface,
        surfaceContainerLow = MistBackground,
        surfaceContainer = FrostSurface,
        surfaceContainerHigh = FrostElevated,
        surfaceContainerHighest = FrostHighlight,
        outline = OutlineLight,
        outlineVariant = Color(0x1A161326),
        error = StatusError,
        onError = Color.White,
    )
}

private data class Quad(
    val primary: Color,
    val secondary: Color,
    val container: Color,
    val onContainer: Color,
)

@Composable
fun LocalCastTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    accentPreset: AccentPreset = AccentPreset.ELECTRIC_VIOLET,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.AUTO -> isSystemInDarkTheme()
    }
    val colorScheme = if (useDark) buildDarkScheme(accentPreset) else buildLightScheme(accentPreset)

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LocalCastTypography,
        shapes = LocalCastShapes,
        content = content,
    )
}
