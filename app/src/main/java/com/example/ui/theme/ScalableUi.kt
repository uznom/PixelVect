package com.example.ui.theme

import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.window.core.layout.WindowSizeClass
import com.example.data.model.StudioHingeSnapshot
import com.example.data.model.StudioPostureInfo
import com.example.data.model.StudioPostureResolver

enum class StudioLayoutClass {
    COMPACT,
    MEDIUM,
    EXPANDED
}

val LocalStudioLayoutClass = compositionLocalOf { StudioLayoutClass.COMPACT }
val LocalStudioPosture = compositionLocalOf { StudioPostureInfo() }
val LocalUiScale = compositionLocalOf { 1.0f }
val LocalNativeDensity = compositionLocalOf { Density(1f) }

/**
 * Provides adaptive WindowSizeClass and foldable Hinge/Posture information via
 * [LocalStudioLayoutClass] and [LocalStudioPosture], while applying the user-configured
 * in-app UI scale factor cleanly via LocalDensity and preserving unscaled [LocalNativeDensity]
 * for 1:1 drawing canvas coordinates.
 */
@Composable
fun ScalableStudioProvider(
    uiScale: Float,
    content: @Composable () -> Unit
) {
    val clampedScale = uiScale.coerceIn(0.80f, 1.30f)
    val nativeDensity = LocalDensity.current
    val adaptiveInfo = currentWindowAdaptiveInfoV2()
    val windowSizeClass = adaptiveInfo.windowSizeClass
    val windowPosture = adaptiveInfo.windowPosture

    val layoutClass = remember(windowSizeClass) {
        when {
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND) ->
                StudioLayoutClass.EXPANDED
            windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND) ->
                StudioLayoutClass.MEDIUM
            else -> StudioLayoutClass.COMPACT
        }
    }

    val postureInfo = remember(windowPosture, nativeDensity.density) {
        val hingeSnapshots = windowPosture.hingeList.map { hinge ->
            StudioHingeSnapshot(
                isVertical = hinge.isVertical,
                isSeparating = hinge.isSeparating,
                isOccluding = hinge.isOccluding,
                widthPx = hinge.bounds.width,
                heightPx = hinge.bounds.height
            )
        }
        StudioPostureResolver.resolve(
            hinges = hingeSnapshots,
            isTabletopHint = windowPosture.isTabletop,
            density = nativeDensity.density
        )
    }

    val scaledDensity = remember(nativeDensity, clampedScale) {
        Density(
            density = nativeDensity.density * clampedScale,
            fontScale = nativeDensity.fontScale
        )
    }

    CompositionLocalProvider(
        LocalNativeDensity provides nativeDensity,
        LocalStudioLayoutClass provides layoutClass,
        LocalStudioPosture provides postureInfo,
        LocalUiScale provides clampedScale,
        LocalDensity provides scaledDensity,
        content = content
    )
}
