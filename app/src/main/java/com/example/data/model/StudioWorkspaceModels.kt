package com.example.data.model

import androidx.compose.runtime.Immutable

/**
 * One-tap adaptive workspace presets tailoring dock visibility, precision guides,
 * and workflow ergonomics across Phone, Foldable, and Tablet displays.
 */
enum class StudioWorkspacePreset(
    val label: String,
    val shortLabel: String,
    val tagline: String,
    val defaultShowRulers: Boolean,
    val defaultSmartGuides: Boolean,
    val defaultShowDualSideDocksOnExpanded: Boolean
) {
    QUICK_CREATOR(
        label = "PixelLab Quick",
        shortLabel = "Quick",
        tagline = "Maximum canvas space with thumb-first text, shape, and poster actions",
        defaultShowRulers = false,
        defaultSmartGuides = true,
        defaultShowDualSideDocksOnExpanded = false
    ),
    VECTOR_PRO(
        label = "Vector Pro",
        shortLabel = "Vector",
        tagline = "Rulers, smart guides, precision Bezier controls, and dual Layers + Inspector",
        defaultShowRulers = true,
        defaultSmartGuides = true,
        defaultShowDualSideDocksOnExpanded = true
    ),
    PHOTO_RETOUCH(
        label = "Photo Retouch",
        shortLabel = "Retouch",
        tagline = "Inspector-first grading, curves, HSL, and retouch workspace",
        defaultShowRulers = false,
        defaultSmartGuides = false,
        defaultShowDualSideDocksOnExpanded = true
    );

    companion object {
        fun fromStoredName(raw: String?): StudioWorkspacePreset {
            if (raw.isNullOrBlank()) return VECTOR_PRO
            return entries.firstOrNull { it.name == raw } ?: VECTOR_PRO
        }
    }
}

/**
 * Physical display folding posture resolved from Jetpack WindowAdaptiveInfo.
 */
enum class FoldPosture(val label: String) {
    FLAT("Flat"),
    BOOK_VERTICAL("Book Split"),
    TABLETOP_HORIZONTAL("Tabletop Flex")
}

/**
 * Platform-independent snapshot of a display hinge used for deterministic posture calculation.
 */
@Immutable
data class StudioHingeSnapshot(
    val isVertical: Boolean,
    val isSeparating: Boolean,
    val isOccluding: Boolean,
    val widthPx: Float,
    val heightPx: Float
)

/**
 * Resolved studio folding posture and crease clearance metrics consumed by the adaptive shell.
 */
@Immutable
data class StudioPostureInfo(
    val posture: FoldPosture = FoldPosture.FLAT,
    val hingeSizeDp: Float = 0f,
    val isSeparating: Boolean = false
) {
    val isFoldedSplit: Boolean
        get() = posture != FoldPosture.FLAT && isSeparating
}

object StudioPostureResolver {

    /**
     * Resolves [StudioPostureInfo] from display hinge descriptors and density.
     * Separating horizontal hinges enter [FoldPosture.TABLETOP_HORIZONTAL];
     * separating vertical hinges enter [FoldPosture.BOOK_VERTICAL].
     */
    fun resolve(
        hinges: List<StudioHingeSnapshot>,
        isTabletopHint: Boolean,
        density: Float
    ): StudioPostureInfo {
        val safeDensity = density.coerceAtLeast(0.5f)
        val activeHinge = hinges.firstOrNull { it.isSeparating || it.isOccluding }
            ?: if (isTabletopHint) {
                return StudioPostureInfo(
                    posture = FoldPosture.TABLETOP_HORIZONTAL,
                    hingeSizeDp = 16f,
                    isSeparating = true
                )
            } else {
                return StudioPostureInfo()
            }

        return if (activeHinge.isVertical) {
            val widthDp = (activeHinge.widthPx / safeDensity).coerceIn(8f, 72f)
            StudioPostureInfo(
                posture = FoldPosture.BOOK_VERTICAL,
                hingeSizeDp = widthDp,
                isSeparating = true
            )
        } else {
            val heightDp = (activeHinge.heightPx / safeDensity).coerceIn(8f, 72f)
            StudioPostureInfo(
                posture = FoldPosture.TABLETOP_HORIZONTAL,
                hingeSizeDp = heightDp,
                isSeparating = true
            )
        }
    }
}
