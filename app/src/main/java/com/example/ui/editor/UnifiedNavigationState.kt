package com.example.ui.editor

import androidx.annotation.DrawableRes
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import com.composables.icons.lucide.R as LucideR
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType

/**
 * Unified navigation destinations for PixelVect Studio phones.
 * Layers lives prominently in the Editor Header while the 4 primary creative modes
 * sit inside the floating HyperOS 4 pill navigation bar.
 */
enum class EditorBottomTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    @DrawableRes val lucideIconRes: Int,
    val testTag: String
) {
    CREATE("Create", Icons.Rounded.AddCircle, Icons.Rounded.AddCircleOutline, LucideR.drawable.lucide_ic_circle_plus, "nav_tab_create"),
    EDIT("Edit", Icons.Rounded.Tune, Icons.Rounded.Tune, LucideR.drawable.lucide_ic_sliders_horizontal, "nav_tab_edit"),
    PHOTO("Photo", Icons.Rounded.AutoAwesome, Icons.Rounded.AutoAwesome, LucideR.drawable.lucide_ic_sparkles, "nav_tab_photo"),
    LAYERS("Layers", Icons.Rounded.Layers, Icons.Rounded.Layers, LucideR.drawable.lucide_ic_layers, "nav_tab_layers"),
    MORE("More", Icons.Rounded.GridView, Icons.Rounded.GridView, LucideR.drawable.lucide_ic_layout_grid, "nav_tab_more");

    companion object {
        val bottomBarTabs: List<EditorBottomTab> = listOf(CREATE, EDIT, PHOTO, MORE)
    }
}

/**
 * Edit sheet density modes inside the unified Edit tab.
 */
enum class EditSheetMode {
    QUICK,
    FULL
}

/**
 * Mutually exclusive primary bottom sheet slot on compact phones.
 * At most one sheet is open at a time so sheets never stack or fight for z-order.
 */
sealed interface EditorSheetSlot {
    data object None : EditorSheetSlot
    data object CreateTray : EditorSheetSlot
    data class EditSheet(val mode: EditSheetMode = EditSheetMode.QUICK) : EditorSheetSlot
    data object PhotoSheet : EditorSheetSlot
    data object LayersSheet : EditorSheetSlot
    data object MoreSheet : EditorSheetSlot

    fun owningTab(): EditorBottomTab? = when (this) {
        None -> null
        CreateTray -> EditorBottomTab.CREATE
        is EditSheet -> EditorBottomTab.EDIT
        PhotoSheet -> EditorBottomTab.PHOTO
        LayersSheet -> EditorBottomTab.LAYERS
        MoreSheet -> EditorBottomTab.MORE
    }
}

/**
 * Mutually exclusive precision canvas focus modes. When active on phones, the 5-tab
 * bottom bar collapses into a slim commit/control bar so the artwork stays unobstructed.
 */
sealed interface CanvasFocusMode {
    data object None : CanvasFocusMode
    data object SwipeTune : CanvasFocusMode
    data object SelectivePins : CanvasFocusMode
    data object AtmosphereTray : CanvasFocusMode
    data object LensBlurTray : CanvasFocusMode
    data object ExpandTray : CanvasFocusMode
    data object DoubleExposureTray : CanvasFocusMode
    data object FramesTray : CanvasFocusMode
    data object PerspectivePin : CanvasFocusMode
    data object PuppetWarp : CanvasFocusMode
    data object FreeformGradient : CanvasFocusMode
    data object IntertwineWeave : CanvasFocusMode
    data object CropEdit : CanvasFocusMode
    data object BezierMaskEdit : CanvasFocusMode
    data object GradientHandleEdit : CanvasFocusMode
    data object BgCutoutBrush : CanvasFocusMode
    data object Gizmo3D : CanvasFocusMode
    data object MarqueeSelect : CanvasFocusMode
    data object MotionTimeline : CanvasFocusMode

    val label: String
        get() = when (this) {
            None -> ""
            SwipeTune -> "Swipe Tune"
            SelectivePins -> "Selective (U-Point)"
            AtmosphereTray -> "Atmosphere"
            LensBlurTray -> "Lens Blur"
            ExpandTray -> "Expand Canvas"
            DoubleExposureTray -> "Double Exposure"
            FramesTray -> "Photo Frames"
            PerspectivePin -> "Perspective Pin"
            PuppetWarp -> "Puppet Warp"
            FreeformGradient -> "Freeform Gradient"
            IntertwineWeave -> "Intertwine Weave"
            CropEdit -> "Crop & Frame"
            BezierMaskEdit -> "Bezier Mask"
            GradientHandleEdit -> "Gradient Handles"
            BgCutoutBrush -> "Cutout Brush"
            Gizmo3D -> "3D Trackball"
            MarqueeSelect -> "Marquee Select"
            MotionTimeline -> "Motion Timeline"
        }

    fun snapseedTrayKey(): String? = when (this) {
        SelectivePins -> "SELECTIVE"
        AtmosphereTray -> "ATMOSPHERE"
        LensBlurTray -> "LENS_BLUR"
        ExpandTray -> "EXPAND"
        DoubleExposureTray -> "DOUBLE_EXP"
        FramesTray -> "FRAMES"
        else -> null
    }

    companion object {
        fun fromSnapseedTrayKey(key: String?): CanvasFocusMode = when (key) {
            "SELECTIVE" -> SelectivePins
            "ATMOSPHERE" -> AtmosphereTray
            "LENS_BLUR" -> LensBlurTray
            "EXPAND" -> ExpandTray
            "DOUBLE_EXP" -> DoubleExposureTray
            "FRAMES" -> FramesTray
            else -> None
        }
    }
}

/**
 * Mutually exclusive modal dialogs / full-screen studio utilities.
 */
sealed interface EditorModalSlot {
    data object None : EditorModalSlot
    data object CommandPalette : EditorModalSlot
    data object KeyboardShortcuts : EditorModalSlot
    data object Settings : EditorModalSlot
    data object InsertMedia : EditorModalSlot
    data object VectorGenerators : EditorModalSlot
    data object Vectorizer : EditorModalSlot
    data object CustomBrushStudio : EditorModalSlot
    data object PatternMaker : EditorModalSlot
    data object BrandKits : EditorModalSlot
    data object CustomLooksQr : EditorModalSlot
    data object HistoryTimeline : EditorModalSlot
    data object RepeatDialog : EditorModalSlot
    data object ShapePicker : EditorModalSlot
    data class QuickTextEdit(val layer: DesignLayer) : EditorModalSlot
}

/**
 * One-tap recovery actions paired with dimmed-tool compatibility hints.
 */
enum class CompatibilityQuickAction(val label: String) {
    ADD_PHOTO("Add Photo"),
    SELECT_EXISTING_PHOTO("Select Photo"),
    ADD_ADJUSTMENT("Add Adjust"),
    EXPAND_TEXT_TO_OUTLINES("Outline Text"),
    SELECT_VECTOR_LAYER("Select Shape")
}

/**
 * Unified tool/feature compatibility result returned by [ToolCompatibilityMatrix].
 */
@Immutable
sealed interface ToolCompatibilityResult {
    data object Enabled : ToolCompatibilityResult
    data class Dimmed(
        val reason: String,
        val quickAction: CompatibilityQuickAction? = null,
        val quickActionTargetId: String? = null
    ) : ToolCompatibilityResult

    val isEnabled: Boolean get() = this is Enabled
}

/**
 * Transient inline hint shown above the dock whenever the user taps a dimmed tool.
 */
@Immutable
data class CompatibilityHintEvent(
    val id: Long,
    val message: String,
    val quickAction: CompatibilityQuickAction? = null,
    val targetLayerId: String? = null
)

/**
 * Single typed navigation shell state replacing scattered modal/sheet/overlay booleans.
 */
@Immutable
data class EditorShellState(
    val activeTab: EditorBottomTab = EditorBottomTab.EDIT,
    val activeSheet: EditorSheetSlot = EditorSheetSlot.None,
    val editSheetMode: EditSheetMode = EditSheetMode.QUICK,
    val canvasFocusMode: CanvasFocusMode = CanvasFocusMode.None,
    val activeModal: EditorModalSlot = EditorModalSlot.None,
    val hintEvent: CompatibilityHintEvent? = null,
    val workspaceMenuOpen: Boolean = false,
    val exportMenuOpen: Boolean = false,
    val clipboardMenuOpen: Boolean = false,
    val zoomMenuOpen: Boolean = false,
    val activeSelectivePinIndex: Int = 0
) {
    fun toggleTab(tab: EditorBottomTab): EditorShellState {
        val currentOwner = activeSheet.owningTab()
        val nextSheet = if (currentOwner == tab) {
            EditorSheetSlot.None
        } else {
            when (tab) {
                EditorBottomTab.CREATE -> EditorSheetSlot.CreateTray
                EditorBottomTab.EDIT -> EditorSheetSlot.EditSheet(editSheetMode)
                EditorBottomTab.PHOTO -> EditorSheetSlot.PhotoSheet
                EditorBottomTab.LAYERS -> EditorSheetSlot.LayersSheet
                EditorBottomTab.MORE -> EditorSheetSlot.MoreSheet
            }
        }
        val clearFocus = if (nextSheet != EditorSheetSlot.None && canvasFocusMode != CanvasFocusMode.MotionTimeline) {
            CanvasFocusMode.None
        } else {
            canvasFocusMode
        }
        return copy(
            activeTab = tab,
            activeSheet = nextSheet,
            canvasFocusMode = clearFocus,
            hintEvent = null
        )
    }

    fun openSheet(sheet: EditorSheetSlot): EditorShellState {
        val tab = sheet.owningTab() ?: activeTab
        val mode = if (sheet is EditorSheetSlot.EditSheet) sheet.mode else editSheetMode
        return copy(
            activeTab = tab,
            activeSheet = sheet,
            editSheetMode = mode,
            canvasFocusMode = if (sheet != EditorSheetSlot.None && canvasFocusMode != CanvasFocusMode.MotionTimeline) {
                CanvasFocusMode.None
            } else {
                canvasFocusMode
            },
            hintEvent = null
        )
    }

    fun setEditMode(mode: EditSheetMode): EditorShellState {
        return copy(
            activeTab = EditorBottomTab.EDIT,
            editSheetMode = mode,
            activeSheet = EditorSheetSlot.EditSheet(mode)
        )
    }

    fun enterFocusMode(mode: CanvasFocusMode): EditorShellState {
        return copy(
            activeSheet = EditorSheetSlot.None,
            canvasFocusMode = mode,
            hintEvent = null
        )
    }

    fun exitFocusMode(): EditorShellState = copy(canvasFocusMode = CanvasFocusMode.None)

    fun openModal(modal: EditorModalSlot): EditorShellState {
        return copy(
            activeModal = modal,
            workspaceMenuOpen = false,
            exportMenuOpen = false,
            clipboardMenuOpen = false,
            zoomMenuOpen = false,
            hintEvent = null
        )
    }

    fun closeModal(): EditorShellState = copy(activeModal = EditorModalSlot.None)

    fun showHint(
        message: String,
        quickAction: CompatibilityQuickAction? = null,
        targetLayerId: String? = null
    ): EditorShellState = copy(
        hintEvent = CompatibilityHintEvent(
            id = System.nanoTime(),
            message = message,
            quickAction = quickAction,
            targetLayerId = targetLayerId
        )
    )

    fun dismissHint(): EditorShellState = copy(hintEvent = null)
}

/**
 * Deterministic 5-rule Back stack resolution action.
 */
sealed interface ShellBackOutcome {
    data object CloseMenus : ShellBackOutcome
    data object CloseModal : ShellBackOutcome
    data object ExitViewModelModal : ShellBackOutcome
    data class ExitFocusMode(val mode: CanvasFocusMode) : ShellBackOutcome
    data object CloseSheet : ShellBackOutcome
    data object ResetToolToSelect : ShellBackOutcome
    data object ConfirmExitEditor : ShellBackOutcome
}

fun resolveShellBackOutcome(
    shell: EditorShellState,
    hasViewModelModal: Boolean,
    hasViewModelFocusMode: Boolean,
    activeTool: ToolType
): ShellBackOutcome = when {
    shell.workspaceMenuOpen || shell.exportMenuOpen || shell.clipboardMenuOpen || shell.zoomMenuOpen ->
        ShellBackOutcome.CloseMenus
    shell.activeModal != EditorModalSlot.None -> ShellBackOutcome.CloseModal
    hasViewModelModal -> ShellBackOutcome.ExitViewModelModal
    shell.canvasFocusMode != CanvasFocusMode.None -> ShellBackOutcome.ExitFocusMode(shell.canvasFocusMode)
    hasViewModelFocusMode -> ShellBackOutcome.ExitFocusMode(CanvasFocusMode.None)
    shell.activeSheet != EditorSheetSlot.None -> ShellBackOutcome.CloseSheet
    activeTool != ToolType.SELECT -> ShellBackOutcome.ResetToolToSelect
    else -> ShellBackOutcome.ConfirmExitEditor
}

/**
 * Single source of truth determining whether a tool or feature is enabled or dimmed
 * for the currently selected layer, along with a plain-English reason and 1-tap fix.
 */
object ToolCompatibilityMatrix {

    private fun isVectorGeometryLayer(layer: DesignLayer?): Boolean {
        return layer != null &&
            layer.type != LayerType.IMAGE &&
            layer.type != LayerType.TEXT &&
            layer.type != LayerType.GROUP &&
            layer.type != LayerType.ADJUSTMENT
    }

    private fun findFirstPhotoId(allLayers: List<DesignLayer>): String? =
        allLayers.firstOrNull { it.type == LayerType.IMAGE }?.id

    private fun findFirstVectorId(allLayers: List<DesignLayer>): String? =
        allLayers.firstOrNull { isVectorGeometryLayer(it) }?.id

    fun evaluateTool(
        tool: ToolType,
        selectedLayer: DesignLayer?,
        allLayers: List<DesignLayer> = emptyList()
    ): ToolCompatibilityResult {
        return when (tool) {
            ToolType.MAGIC_WAND,
            ToolType.LASSO,
            ToolType.CLONE_STAMP,
            ToolType.LIQUIFY,
            ToolType.DODGE,
            ToolType.BURN,
            ToolType.SMUDGE -> {
                if (selectedLayer?.type == LayerType.IMAGE) {
                    ToolCompatibilityResult.Enabled
                } else {
                    val photoId = findFirstPhotoId(allLayers)
                    val toolName = friendlyToolName(tool)
                    if (photoId != null) {
                        ToolCompatibilityResult.Dimmed(
                            reason = "$toolName needs a photo layer selected.",
                            quickAction = CompatibilityQuickAction.SELECT_EXISTING_PHOTO,
                            quickActionTargetId = photoId
                        )
                    } else {
                        ToolCompatibilityResult.Dimmed(
                            reason = "$toolName requires a photo layer.",
                            quickAction = CompatibilityQuickAction.ADD_PHOTO
                        )
                    }
                }
            }

            ToolType.WIDTH_TOOL,
            ToolType.SHAPE_BUILDER,
            ToolType.SCISSORS,
            ToolType.KNIFE -> {
                when {
                    isVectorGeometryLayer(selectedLayer) -> ToolCompatibilityResult.Enabled
                    selectedLayer?.type == LayerType.TEXT -> ToolCompatibilityResult.Dimmed(
                        reason = "${friendlyToolName(tool)} works on paths. Outline this text first.",
                        quickAction = CompatibilityQuickAction.EXPAND_TEXT_TO_OUTLINES,
                        quickActionTargetId = selectedLayer.id
                    )
                    else -> {
                        val vecId = findFirstVectorId(allLayers)
                        ToolCompatibilityResult.Dimmed(
                            reason = "${friendlyToolName(tool)} requires a vector shape or path.",
                            quickAction = if (vecId != null) CompatibilityQuickAction.SELECT_VECTOR_LAYER else null,
                            quickActionTargetId = vecId
                        )
                    }
                }
            }

            ToolType.ERASER -> {
                if (selectedLayer != null && selectedLayer.type != LayerType.ADJUSTMENT) {
                    ToolCompatibilityResult.Enabled
                } else {
                    ToolCompatibilityResult.Dimmed(
                        reason = "Select a visual layer to erase or mask."
                    )
                }
            }

            else -> ToolCompatibilityResult.Enabled
        }
    }

    /**
     * Evaluates Snapseed-style Photo FX tools (Swipe Tune, Selective, Atmosphere,
     * Lens Blur, Expand, Double Exposure, Frames).
     */
    fun evaluatePhotoFx(
        featureKey: String,
        selectedLayer: DesignLayer?,
        allLayers: List<DesignLayer> = emptyList()
    ): ToolCompatibilityResult {
        val requiresDirectImage = featureKey == "EXPAND" || featureKey == "DOUBLE_EXP"
        val isPhoto = selectedLayer?.type == LayerType.IMAGE
        val isAdjustment = selectedLayer?.type == LayerType.ADJUSTMENT
        if (isPhoto || (!requiresDirectImage && isAdjustment)) {
            return ToolCompatibilityResult.Enabled
        }
        val existingPhotoId = findFirstPhotoId(allLayers)
        val featureName = when (featureKey) {
            "SWIPE_TUNE" -> "Swipe Tune"
            "SELECTIVE" -> "Selective (U-Point)"
            "ATMOSPHERE" -> "Atmosphere"
            "LENS_BLUR" -> "Lens Blur"
            "EXPAND" -> "Expand Canvas"
            "DOUBLE_EXP" -> "Double Exposure"
            "FRAMES" -> "Photo Frames"
            else -> "Photo FX"
        }
        return when {
            existingPhotoId != null -> ToolCompatibilityResult.Dimmed(
                reason = "$featureName requires a photo${if (requiresDirectImage) "" else " or adjustment"} layer.",
                quickAction = CompatibilityQuickAction.SELECT_EXISTING_PHOTO,
                quickActionTargetId = existingPhotoId
            )
            requiresDirectImage -> ToolCompatibilityResult.Dimmed(
                reason = "$featureName requires a photo layer.",
                quickAction = CompatibilityQuickAction.ADD_PHOTO
            )
            else -> ToolCompatibilityResult.Dimmed(
                reason = "$featureName requires a photo or adjustment layer.",
                quickAction = CompatibilityQuickAction.ADD_PHOTO
            )
        }
    }

    /**
     * Evaluates non-raster Looks presets on the currently selected layer.
     */
    fun evaluatePhotoLook(
        selectedLayer: DesignLayer?,
        allLayers: List<DesignLayer> = emptyList()
    ): ToolCompatibilityResult {
        if (selectedLayer?.type == LayerType.IMAGE || selectedLayer?.type == LayerType.ADJUSTMENT) {
            return ToolCompatibilityResult.Enabled
        }
        val existingPhotoId = findFirstPhotoId(allLayers)
        return if (existingPhotoId != null) {
            ToolCompatibilityResult.Dimmed(
                reason = "Photo Looks apply to a photo or adjustment layer.",
                quickAction = CompatibilityQuickAction.SELECT_EXISTING_PHOTO,
                quickActionTargetId = existingPhotoId
            )
        } else {
            ToolCompatibilityResult.Dimmed(
                reason = "Photo Looks apply to a photo or adjustment layer.",
                quickAction = CompatibilityQuickAction.ADD_ADJUSTMENT
            )
        }
    }

    /**
     * Evaluates layer-transform & 3D capabilities (Perspective, Puppet Warp,
     * Freeform Gradient, Intertwine, 3D Trackball/Inflate/Extrude).
     */
    fun evaluateVectorOr3D(
        featureLabel: String,
        selectedLayer: DesignLayer?,
        allowImage: Boolean = false,
        allLayers: List<DesignLayer> = emptyList()
    ): ToolCompatibilityResult {
        val ok = when {
            selectedLayer == null -> false
            selectedLayer.type == LayerType.ADJUSTMENT -> false
            selectedLayer.isGroup -> false
            !allowImage && selectedLayer.type == LayerType.IMAGE -> false
            else -> true
        }
        if (ok) return ToolCompatibilityResult.Enabled
        val vecId = findFirstVectorId(allLayers)
        return ToolCompatibilityResult.Dimmed(
            reason = if (allowImage) {
                "$featureLabel requires a shape, text, path, or photo layer."
            } else {
                "$featureLabel requires a vector shape, path, or text layer."
            },
            quickAction = if (vecId != null) CompatibilityQuickAction.SELECT_VECTOR_LAYER else null,
            quickActionTargetId = vecId
        )
    }

    fun evaluateBooleanOps(selectedCount: Int): ToolCompatibilityResult {
        return if (selectedCount >= 2) {
            ToolCompatibilityResult.Enabled
        } else {
            ToolCompatibilityResult.Dimmed(
                reason = "Select 2 or more layers to run Boolean combine."
            )
        }
    }

    fun evaluateRepeat(selectedLayer: DesignLayer?): ToolCompatibilityResult {
        return if (selectedLayer != null) {
            ToolCompatibilityResult.Enabled
        } else {
            ToolCompatibilityResult.Dimmed(reason = "Select a layer to repeat or grid-copy.")
        }
    }

    fun friendlyToolName(tool: ToolType): String = when (tool) {
        ToolType.SELECT -> "Select"
        ToolType.EYEDROPPER -> "Eyedropper"
        ToolType.PEN -> "Bezier Pen"
        ToolType.PENCIL -> "Draw Brush"
        ToolType.TEXT -> "Text"
        ToolType.MAGIC_WAND -> "Magic Wand"
        ToolType.LASSO -> "Lasso Select"
        ToolType.CLONE_STAMP -> "Clone Stamp"
        ToolType.LIQUIFY -> "Liquify"
        ToolType.DODGE -> "Dodge Brush"
        ToolType.BURN -> "Burn Brush"
        ToolType.SMUDGE -> "Smudge Brush"
        ToolType.ERASER -> "Mask Eraser"
        ToolType.SCISSORS -> "Scissors"
        ToolType.KNIFE -> "Knife Slice"
        ToolType.WIDTH_TOOL -> "Width Tool"
        ToolType.SHAPE_BUILDER -> "Shape Builder"
        else -> "Shape Tool"
    }
}

/**
 * Pure, testable visibility policy for floating HUD pills over the canvas
 * (Selection Quick Action Bar, Ratio Lock pill, Active Custom Brush pill).
 */
@Immutable
data class CanvasOverlayVisibilityPolicy(
    val showFloatingSelectionBar: Boolean,
    val showAspectLockHud: Boolean,
    val showCustomBrushHud: Boolean
)

fun resolveCanvasOverlayVisibility(
    isWideLayout: Boolean,
    activeSheet: EditorSheetSlot,
    canvasFocusMode: CanvasFocusMode,
    hasViewModelFocusMode: Boolean,
    isWideInspectorOpen: Boolean,
    activeTool: ToolType,
    hasSingleNonAdjustmentSelection: Boolean,
    hasCustomBrushActive: Boolean,
    hasModalOpen: Boolean
): CanvasOverlayVisibilityPolicy {
    val obstructedBySheetOrFocus = activeSheet != EditorSheetSlot.None ||
        canvasFocusMode != CanvasFocusMode.None ||
        hasViewModelFocusMode ||
        hasModalOpen

    if (obstructedBySheetOrFocus) {
        return CanvasOverlayVisibilityPolicy(
            showFloatingSelectionBar = false,
            showAspectLockHud = false,
            showCustomBrushHud = false
        )
    }

    // On wide screens where the Inspector dock is already visible, avoid repeating
    // the floating selection bar and aspect-ratio lock pill over the artwork.
    val suppressedByWideInspector = isWideLayout && isWideInspectorOpen

    return CanvasOverlayVisibilityPolicy(
        showFloatingSelectionBar = !suppressedByWideInspector && activeTool == ToolType.SELECT,
        showAspectLockHud = !suppressedByWideInspector &&
            hasSingleNonAdjustmentSelection &&
            activeTool == ToolType.SELECT,
        showCustomBrushHud = hasCustomBrushActive
    )
}

