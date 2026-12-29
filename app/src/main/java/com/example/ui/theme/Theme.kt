package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.expressiveLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val BentoDarkColorScheme = darkColorScheme(
    primary = BentoDarkPrimary,
    onPrimary = BentoDarkOnPrimary,
    primaryContainer = BentoDarkPrimaryContainer,
    onPrimaryContainer = BentoDarkOnPrimaryContainer,
    secondary = BentoDarkSecondary,
    onSecondary = BentoDarkOnSecondary,
    secondaryContainer = BentoDarkSecondaryContainer,
    onSecondaryContainer = BentoDarkOnSecondaryContainer,
    tertiary = BentoDarkTertiary,
    onTertiary = BentoDarkOnTertiary,
    tertiaryContainer = BentoDarkTertiaryContainer,
    onTertiaryContainer = BentoDarkOnTertiaryContainer,
    error = BentoDarkError,
    onError = BentoDarkOnError,
    errorContainer = BentoDarkErrorContainer,
    onErrorContainer = BentoDarkOnErrorContainer,
    background = BentoDarkBg,
    onBackground = BentoDarkOnSurface,
    surface = BentoDarkSurfaceLow,
    onSurface = BentoDarkOnSurface,
    surfaceVariant = BentoDarkSurfaceHigh,
    onSurfaceVariant = BentoDarkOnSurfaceVariant,
    surfaceContainerLowest = BentoDarkSurfaceLowest,
    surfaceContainerLow = BentoDarkSurfaceLow,
    surfaceContainer = BentoDarkSurfaceContainer,
    surfaceContainerHigh = BentoDarkSurfaceHigh,
    surfaceContainerHighest = BentoDarkSurfaceHighest,
    outline = BentoDarkOutline,
    outlineVariant = BentoDarkOutlineVariant
)

private val BentoLightColorScheme = lightColorScheme(
    primary = BentoIndigoPrimary,
    onPrimary = Color.White,
    primaryContainer = BentoBlueBg,
    onPrimaryContainer = BentoBlueText,
    secondary = BentoPurpleText,
    onSecondary = Color.White,
    secondaryContainer = BentoPurpleBg,
    onSecondaryContainer = BentoPurpleText,
    tertiary = BentoTealPrimary,
    onTertiary = Color.White,
    tertiaryContainer = BentoTealBg,
    onTertiaryContainer = BentoTealText,
    error = BentoRedPrimary,
    onError = Color.White,
    errorContainer = BentoRedBg,
    onErrorContainer = BentoRedText,
    background = BentoBg,
    onBackground = BentoTextPrimary,
    surface = BentoSurfaceLowest,
    onSurface = BentoTextPrimary,
    surfaceVariant = BentoGreyBg,
    onSurfaceVariant = BentoTextSecondary,
    surfaceContainerLowest = BentoSurfaceLowest,
    surfaceContainerLow = BentoSurfaceLow,
    surfaceContainer = BentoSurfaceContainer,
    surfaceContainerHigh = BentoSurfaceHigh,
    surfaceContainerHighest = BentoSurfaceHighest,
    outline = BentoGreyBorder,
    outlineVariant = BentoGreyBorder
)

val ExpressiveShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

private fun ColorScheme.applyContrastBoost(contrastLevel: String, darkTheme: Boolean): ColorScheme {
    return when (contrastLevel.lowercase()) {
        "medium" -> copy(
            outline = if (darkTheme) onSurface.copy(alpha = 0.45f) else onSurface.copy(alpha = 0.42f),
            onSurfaceVariant = if (darkTheme) onSurface.copy(alpha = 0.85f) else onSurface.copy(alpha = 0.78f)
        )
        "high" -> copy(
            outline = onSurface,
            outlineVariant = onSurface.copy(alpha = 0.7f),
            onSurfaceVariant = onSurface,
            surface = if (darkTheme) Color(0xFF08090E) else Color.White,
            background = if (darkTheme) Color(0xFF000000) else Color.White
        )
        else -> this
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun MyApplicationTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    contrastLevel: String = "default",
    content: @Composable () -> Unit,
) {
    val baseColorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> BentoDarkColorScheme
        else -> BentoLightColorScheme
    }

    val colorScheme = baseColorScheme.applyContrastBoost(contrastLevel, darkTheme)

    MaterialExpressiveTheme(
        colorScheme = colorScheme,
        motionScheme = MotionScheme.expressive(),
        shapes = ExpressiveShapes,
        typography = Typography,
        content = content
    )
}
