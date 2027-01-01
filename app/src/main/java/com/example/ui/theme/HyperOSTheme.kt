package com.example.ui.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Exact Xiaomi HyperOS palette tokens with zero Material tonal tinting.
 */
object HyperOSPalette {
    // Light Mode
    val LightBackground = Color(0xFFF7F7F7)
    val LightCardSurface = Color(0xFFFFFFFF)
    val LightPrimaryAccent = Color(0xFF0D84FF)
    val LightSecondaryPillFill = Color(0xFFEBEBEB)
    val LightPrimaryText = Color(0xFF1A1A1A)
    val LightSecondaryText = Color(0xFF757575)
    val LightDivider = Color(0xFFE6E6E6)

    // Dark Mode (OLED True Black)
    val DarkBackground = Color(0xFF000000)
    val DarkCardSurface = Color(0xFF1C1C1E)
    val DarkPrimaryAccent = Color(0xFF3498FF)
    val DarkSecondaryPillFill = Color(0xFF2C2C2E)
    val DarkPrimaryText = Color(0xFFF2F2F2)
    val DarkSecondaryText = Color(0xFF8E8E93)
    val DarkDivider = Color(0xFF2C2C2E)

    // Shared pure white switch thumb & semantic accents
    val SwitchThumb = Color(0xFFFFFFFF)
    val AccentGreen = Color(0xFF34C759)
    val AccentOrange = Color(0xFFFF9500)
    val AccentPurple = Color(0xFF7D5CF6)
    val AccentRed = Color(0xFFFF3B30)
}

@Immutable
data class HyperColors(
    val isDark: Boolean,
    val background: Color,
    val cardSurface: Color,
    val primaryAccent: Color,
    val secondaryPillFill: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val divider: Color,
    val switchThumb: Color = HyperOSPalette.SwitchThumb
)

private val LightHyperColors = HyperColors(
    isDark = false,
    background = HyperOSPalette.LightBackground,
    cardSurface = HyperOSPalette.LightCardSurface,
    primaryAccent = HyperOSPalette.LightPrimaryAccent,
    secondaryPillFill = HyperOSPalette.LightSecondaryPillFill,
    primaryText = HyperOSPalette.LightPrimaryText,
    secondaryText = HyperOSPalette.LightSecondaryText,
    divider = HyperOSPalette.LightDivider
)

private val DarkHyperColors = HyperColors(
    isDark = true,
    background = HyperOSPalette.DarkBackground,
    cardSurface = HyperOSPalette.DarkCardSurface,
    primaryAccent = HyperOSPalette.DarkPrimaryAccent,
    secondaryPillFill = HyperOSPalette.DarkSecondaryPillFill,
    primaryText = HyperOSPalette.DarkPrimaryText,
    secondaryText = HyperOSPalette.DarkSecondaryText,
    divider = HyperOSPalette.DarkDivider
)

val LocalHyperColors = staticCompositionLocalOf { LightHyperColors }

/**
 * Standard Material 3 ColorSchemes locked flat so zero purple/gray tonal wash appears.
 */
val HyperOSLightColorScheme: ColorScheme = lightColorScheme(
    primary = HyperOSPalette.LightPrimaryAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5F1FF),
    onPrimaryContainer = HyperOSPalette.LightPrimaryAccent,
    secondary = HyperOSPalette.LightPrimaryText,
    onSecondary = Color.White,
    secondaryContainer = HyperOSPalette.LightSecondaryPillFill,
    onSecondaryContainer = HyperOSPalette.LightPrimaryText,
    background = HyperOSPalette.LightBackground,
    onBackground = HyperOSPalette.LightPrimaryText,
    surface = HyperOSPalette.LightCardSurface,
    onSurface = HyperOSPalette.LightPrimaryText,
    surfaceVariant = HyperOSPalette.LightSecondaryPillFill,
    onSurfaceVariant = HyperOSPalette.LightSecondaryText,
    surfaceContainerLowest = HyperOSPalette.LightCardSurface,
    surfaceContainerLow = HyperOSPalette.LightCardSurface,
    surfaceContainer = HyperOSPalette.LightCardSurface,
    surfaceContainerHigh = HyperOSPalette.LightCardSurface,
    surfaceContainerHighest = HyperOSPalette.LightSecondaryPillFill,
    surfaceTint = Color.Transparent,
    inverseSurface = HyperOSPalette.DarkCardSurface,
    inverseOnSurface = HyperOSPalette.DarkPrimaryText,
    inversePrimary = HyperOSPalette.DarkPrimaryAccent,
    outline = HyperOSPalette.LightDivider,
    outlineVariant = HyperOSPalette.LightDivider,
    error = HyperOSPalette.AccentRed,
    onError = Color.White
)

val HyperOSDarkColorScheme: ColorScheme = darkColorScheme(
    primary = HyperOSPalette.DarkPrimaryAccent,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF0D2847),
    onPrimaryContainer = HyperOSPalette.DarkPrimaryAccent,
    secondary = HyperOSPalette.DarkPrimaryText,
    onSecondary = HyperOSPalette.DarkBackground,
    secondaryContainer = HyperOSPalette.DarkSecondaryPillFill,
    onSecondaryContainer = HyperOSPalette.DarkPrimaryText,
    background = HyperOSPalette.DarkBackground,
    onBackground = HyperOSPalette.DarkPrimaryText,
    surface = HyperOSPalette.DarkCardSurface,
    onSurface = HyperOSPalette.DarkPrimaryText,
    surfaceVariant = HyperOSPalette.DarkSecondaryPillFill,
    onSurfaceVariant = HyperOSPalette.DarkSecondaryText,
    surfaceContainerLowest = HyperOSPalette.DarkBackground,
    surfaceContainerLow = HyperOSPalette.DarkCardSurface,
    surfaceContainer = HyperOSPalette.DarkCardSurface,
    surfaceContainerHigh = HyperOSPalette.DarkCardSurface,
    surfaceContainerHighest = HyperOSPalette.DarkSecondaryPillFill,
    surfaceTint = Color.Transparent,
    inverseSurface = HyperOSPalette.DarkPrimaryText,
    inverseOnSurface = HyperOSPalette.DarkBackground,
    inversePrimary = HyperOSPalette.LightPrimaryAccent,
    outline = HyperOSPalette.DarkDivider,
    outlineVariant = HyperOSPalette.DarkDivider,
    error = HyperOSPalette.AccentRed,
    onError = Color.White
)

/**
 * HyperOS geometry system:
 * - 18.dp grouped cards
 * - 24.dp dialogs
 * - 28.dp bottom sheets
 */
val HyperOSShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

/**
 * Shared spring motion physics replicating HyperOS fluid responsiveness.
 */
object HyperMotion {
    const val DampingRatio = 0.8f
    const val Stiffness = Spring.StiffnessMediumLow

    fun <T> spec() = spring<T>(
        dampingRatio = DampingRatio,
        stiffness = Stiffness
    )

    val floatSpec = spring<Float>(
        dampingRatio = DampingRatio,
        stiffness = Stiffness
    )

    val intOffsetSpec = spring<IntOffset>(
        dampingRatio = DampingRatio,
        stiffness = Stiffness
    )

    val colorSpec = spring<Color>(
        dampingRatio = DampingRatio,
        stiffness = Stiffness
    )
}

@Composable
fun HyperOSTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val hyperColors = if (darkTheme) DarkHyperColors else LightHyperColors
    val colorScheme = if (darkTheme) HyperOSDarkColorScheme else HyperOSLightColorScheme

    CompositionLocalProvider(LocalHyperColors provides hyperColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            shapes = HyperOSShapes,
            typography = Typography,
            content = content
        )
    }
}
