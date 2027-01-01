package com.example.ui.editor

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChangeHistory
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.Circle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DonutLarge
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Hexagon
import androidx.compose.material.icons.rounded.Rectangle
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CornerStyle
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.ShapeParamConfig
import com.example.ui.theme.MonoFontFamily
import kotlin.math.roundToInt

/** All 13 live parametric shapes supported by the Shapes Inspector & non-destructive switcher. */
val PARAMETRIC_SHAPE_TYPES: Set<LayerType> = setOf(
    LayerType.RECTANGLE,
    LayerType.CIRCLE,
    LayerType.TRIANGLE,
    LayerType.POLYGON,
    LayerType.STAR,
    LayerType.COG,
    LayerType.CLOUD,
    LayerType.DONUT,
    LayerType.ARROW,
    LayerType.HEART,
    LayerType.CALLOUT,
    LayerType.CROSS,
    LayerType.SHIELD
)

private data class ShapeTypeChipMeta(
    val type: LayerType,
    val label: String,
    val icon: ImageVector
)

private val SHAPE_TYPE_CHIPS = listOf(
    ShapeTypeChipMeta(LayerType.RECTANGLE, "Rect", Icons.Rounded.Rectangle),
    ShapeTypeChipMeta(LayerType.CIRCLE, "Circle", Icons.Rounded.Circle),
    ShapeTypeChipMeta(LayerType.TRIANGLE, "Tri", Icons.Rounded.ChangeHistory),
    ShapeTypeChipMeta(LayerType.POLYGON, "Poly", Icons.Rounded.Hexagon),
    ShapeTypeChipMeta(LayerType.STAR, "Star", Icons.Rounded.Star),
    ShapeTypeChipMeta(LayerType.COG, "Cog", Icons.Rounded.Settings),
    ShapeTypeChipMeta(LayerType.CLOUD, "Cloud", Icons.Rounded.Cloud),
    ShapeTypeChipMeta(LayerType.DONUT, "Donut", Icons.Rounded.DonutLarge),
    ShapeTypeChipMeta(LayerType.ARROW, "Arrow", Icons.AutoMirrored.Rounded.ArrowForward),
    ShapeTypeChipMeta(LayerType.HEART, "Heart", Icons.Rounded.Favorite),
    ShapeTypeChipMeta(LayerType.CALLOUT, "Callout", Icons.Rounded.ChatBubbleOutline),
    ShapeTypeChipMeta(LayerType.CROSS, "Cross", Icons.Rounded.Add),
    ShapeTypeChipMeta(LayerType.SHIELD, "Shield", Icons.Rounded.Shield)
)

private data class ShapePreset(
    val id: String,
    val label: String,
    val apply: (DesignLayer) -> DesignLayer
)

private fun resetShapeGeometry(layer: DesignLayer): DesignLayer = layer.copy(
    cornerRadius = 0f,
    cornerRadiusTL = 0f,
    cornerRadiusTR = 0f,
    cornerRadiusBR = 0f,
    cornerRadiusBL = 0f,
    unlinkCorners = false,
    cornerStyle = CornerStyle.ROUNDED,
    startAngle = 0f,
    sweepAngle = 360f,
    pieClosed = true,
    vertexRounding = 0f,
    polygonSides = if (layer.type == LayerType.STAR) 5 else 6,
    innerRadiusRatio = 0.45f,
    teethCount = 8,
    toothDepthRatio = 0.28f,
    holeRadiusRatio = if (layer.type == LayerType.COG) 0.35f else 0.5f,
    scallopCount = 7,
    puffiness = 0.65f
).updateShapeParams { ShapeParamConfig() }

private fun presetsFor(layer: DesignLayer): List<ShapePreset> {
    val maxR = (minOf(layer.width, layer.height) / 2f).coerceAtLeast(20f)
    return when (layer.type) {
        LayerType.RECTANGLE -> listOf(
            ShapePreset("sharp", "Sharp") {
                it.copy(unlinkCorners = false, cornerRadius = 0f, cornerRadiusTL = 0f, cornerRadiusTR = 0f, cornerRadiusBR = 0f, cornerRadiusBL = 0f, cornerStyle = CornerStyle.ROUNDED)
            },
            ShapePreset("card", "Card") {
                val r = (minOf(it.width, it.height) * 0.12f).coerceIn(8f, maxR)
                it.copy(unlinkCorners = false, cornerRadius = r, cornerRadiusTL = r, cornerRadiusTR = r, cornerRadiusBR = r, cornerRadiusBL = r, cornerStyle = CornerStyle.ROUNDED)
            },
            ShapePreset("pill", "Pill") {
                it.copy(unlinkCorners = false, cornerRadius = maxR, cornerRadiusTL = maxR, cornerRadiusTR = maxR, cornerRadiusBR = maxR, cornerRadiusBL = maxR, cornerStyle = CornerStyle.ROUNDED)
            },
            ShapePreset("ticket", "Ticket") {
                val r = (minOf(it.width, it.height) * 0.18f).coerceIn(10f, maxR)
                it.copy(unlinkCorners = false, cornerRadius = r, cornerRadiusTL = r, cornerRadiusTR = r, cornerRadiusBR = r, cornerRadiusBL = r, cornerStyle = CornerStyle.CONCAVE)
            },
            ShapePreset("bevel", "Bevel") {
                val r = (minOf(it.width, it.height) * 0.16f).coerceIn(10f, maxR)
                it.copy(unlinkCorners = false, cornerRadius = r, cornerRadiusTL = r, cornerRadiusTR = r, cornerRadiusBR = r, cornerRadiusBL = r, cornerStyle = CornerStyle.STRAIGHT)
            },
            ShapePreset("notch", "Notch") {
                val r = (minOf(it.width, it.height) * 0.16f).coerceIn(10f, maxR)
                it.copy(unlinkCorners = false, cornerRadius = r, cornerRadiusTL = r, cornerRadiusTR = r, cornerRadiusBR = r, cornerRadiusBL = r, cornerStyle = CornerStyle.CUTOUT)
            }
        )
        LayerType.CIRCLE -> listOf(
            ShapePreset("full", "Full") { it.copy(startAngle = 0f, sweepAngle = 360f, pieClosed = true) },
            ShapePreset("half", "Half Pie") { it.copy(startAngle = 180f, sweepAngle = 180f, pieClosed = true) },
            ShapePreset("quarter", "Quarter") { it.copy(startAngle = -90f, sweepAngle = 90f, pieClosed = true) },
            ShapePreset("pacman", "Pac-Man") { it.copy(startAngle = 35f, sweepAngle = 290f, pieClosed = true) },
            ShapePreset("arc", "Open Arc") { it.copy(startAngle = 180f, sweepAngle = 180f, pieClosed = false) }
        )
        LayerType.TRIANGLE -> listOf(
            ShapePreset("iso", "Isosceles") { it.updateShapeParams { copy(triangleApexX = 0.5f) } },
            ShapePreset("right_l", "Right L") { it.updateShapeParams { copy(triangleApexX = 0.0f) } },
            ShapePreset("right_r", "Right R") { it.updateShapeParams { copy(triangleApexX = 1.0f) } },
            ShapePreset("soft", "Soft") { it.copy(vertexRounding = 0.25f).updateShapeParams { copy(triangleApexX = 0.5f) } }
        )
        LayerType.POLYGON -> listOf(
            ShapePreset("diamond", "Diamond") { it.copy(polygonSides = 4, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 0f) } },
            ShapePreset("pentagon", "Pentagon") { it.copy(polygonSides = 5, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 0f) } },
            ShapePreset("hex", "Hexagon") { it.copy(polygonSides = 6, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 0f) } },
            ShapePreset("hex_flat", "Flat Hex") { it.copy(polygonSides = 6, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 30f) } },
            ShapePreset("octagon", "Octagon") { it.copy(polygonSides = 8, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 22.5f) } },
            ShapePreset("badge", "Soft Hex") { it.copy(polygonSides = 6, vertexRounding = 0.3f).updateShapeParams { copy(shapeAngleOffset = 0f) } }
        )
        LayerType.STAR -> listOf(
            ShapePreset("sparkle", "4-Pt Sparkle") { it.copy(polygonSides = 4, innerRadiusRatio = 0.22f, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 0f, starTwistDeg = 0f) } },
            ShapePreset("classic", "5-Pt Classic") { it.copy(polygonSides = 5, innerRadiusRatio = 0.42f, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 0f, starTwistDeg = 0f) } },
            ShapePreset("burst", "8-Pt Burst") { it.copy(polygonSides = 8, innerRadiusRatio = 0.58f, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 0f, starTwistDeg = 0f) } },
            ShapePreset("seal", "12-Pt Seal") { it.copy(polygonSides = 12, innerRadiusRatio = 0.78f, vertexRounding = 0.25f).updateShapeParams { copy(shapeAngleOffset = 0f, starTwistDeg = 0f) } },
            ShapePreset("sunburst", "24-Pt Sun") { it.copy(polygonSides = 24, innerRadiusRatio = 0.62f, vertexRounding = 0f).updateShapeParams { copy(shapeAngleOffset = 0f, starTwistDeg = 0f) } },
            ShapePreset("twisted", "Swirl Star") { it.copy(polygonSides = 6, innerRadiusRatio = 0.45f, vertexRounding = 0.12f).updateShapeParams { copy(shapeAngleOffset = 0f, starTwistDeg = 18f) } }
        )
        LayerType.COG -> listOf(
            ShapePreset("gear8", "Gear 8") { it.copy(teethCount = 8, toothDepthRatio = 0.28f, holeRadiusRatio = 0.35f, vertexRounding = 0f).updateShapeParams { copy(toothWidthRatio = 0.5f, toothTaper = 0.2f) } },
            ShapePreset("fine16", "Fine 16") { it.copy(teethCount = 16, toothDepthRatio = 0.18f, holeRadiusRatio = 0.48f, vertexRounding = 0f).updateShapeParams { copy(toothWidthRatio = 0.5f, toothTaper = 0.3f) } },
            ShapePreset("pointed", "Sawtooth") { it.copy(teethCount = 12, toothDepthRatio = 0.32f, holeRadiusRatio = 0.28f, vertexRounding = 0f).updateShapeParams { copy(toothWidthRatio = 0.65f, toothTaper = 0.9f) } },
            ShapePreset("solid", "No Hole") { it.copy(holeRadiusRatio = 0f) }
        )
        LayerType.CLOUD -> listOf(
            ShapePreset("fluffy", "Fluffy") { it.copy(scallopCount = 8, puffiness = 0.72f).updateShapeParams { copy(cloudFlatBottom = false) } },
            ShapePreset("weather", "Flat Weather") { it.copy(scallopCount = 5, puffiness = 0.85f).updateShapeParams { copy(cloudFlatBottom = true) } },
            ShapePreset("thought", "Soft Puff") { it.copy(scallopCount = 11, puffiness = 0.58f).updateShapeParams { copy(cloudFlatBottom = false) } }
        )
        LayerType.DONUT -> listOf(
            ShapePreset("thick", "Thick Ring") { it.copy(holeRadiusRatio = 0.42f, startAngle = 0f, sweepAngle = 360f) },
            ShapePreset("thin", "Thin Ring") { it.copy(holeRadiusRatio = 0.78f, startAngle = 0f, sweepAngle = 360f) },
            ShapePreset("half", "Half Arc") { it.copy(holeRadiusRatio = 0.55f, startAngle = 180f, sweepAngle = 180f) },
            ShapePreset("progress", "75% Gauge") { it.copy(holeRadiusRatio = 0.68f, startAngle = -90f, sweepAngle = 270f) }
        )
        LayerType.ARROW -> listOf(
            ShapePreset("block", "Block") { it.copy(vertexRounding = 0f).updateShapeParams { copy(arrowDoubleHeaded = false, arrowShaftRatio = 0.42f, arrowHeadWidthRatio = 0.92f, arrowHeadLengthRatio = 0.36f) } },
            ShapePreset("slim", "Slim") { it.copy(vertexRounding = 0f).updateShapeParams { copy(arrowDoubleHeaded = false, arrowShaftRatio = 0.22f, arrowHeadWidthRatio = 0.72f, arrowHeadLengthRatio = 0.28f) } },
            ShapePreset("double", "Double") { it.copy(vertexRounding = 0f).updateShapeParams { copy(arrowDoubleHeaded = true, arrowShaftRatio = 0.36f, arrowHeadWidthRatio = 0.88f, arrowHeadLengthRatio = 0.28f) } },
            ShapePreset("soft", "Rounded") { it.copy(vertexRounding = 0.28f).updateShapeParams { copy(arrowDoubleHeaded = false, arrowShaftRatio = 0.46f, arrowHeadWidthRatio = 0.94f, arrowHeadLengthRatio = 0.38f) } }
        )
        LayerType.HEART -> listOf(
            ShapePreset("classic", "Classic") { it.updateShapeParams { copy(heartLobeHeight = 0.36f, heartWaistPinch = 0.22f) } },
            ShapePreset("plump", "Plump") { it.updateShapeParams { copy(heartLobeHeight = 0.24f, heartWaistPinch = 0.14f) } },
            ShapePreset("deep", "Deep Notch") { it.updateShapeParams { copy(heartLobeHeight = 0.44f, heartWaistPinch = 0.42f) } }
        )
        LayerType.CALLOUT -> listOf(
            ShapePreset("left", "Tail Left") { it.updateShapeParams { copy(calloutTailPos = 0.26f, calloutTailWidth = 0.18f, calloutTailLength = 0.22f, calloutCornerRadius = 22f) } },
            ShapePreset("center", "Tail Center") { it.updateShapeParams { copy(calloutTailPos = 0.50f, calloutTailWidth = 0.18f, calloutTailLength = 0.22f, calloutCornerRadius = 22f) } },
            ShapePreset("right", "Tail Right") { it.updateShapeParams { copy(calloutTailPos = 0.74f, calloutTailWidth = 0.18f, calloutTailLength = 0.22f, calloutCornerRadius = 22f) } },
            ShapePreset("sharp", "Sharp Box") { it.updateShapeParams { copy(calloutTailPos = 0.30f, calloutTailWidth = 0.16f, calloutTailLength = 0.24f, calloutCornerRadius = 0f) } }
        )
        LayerType.CROSS -> listOf(
            ShapePreset("bold", "Bold Plus") { it.copy(vertexRounding = 0f).updateShapeParams { copy(crossArmRatio = 0.36f) } },
            ShapePreset("thin", "Thin Cross") { it.copy(vertexRounding = 0f).updateShapeParams { copy(crossArmRatio = 0.20f) } },
            ShapePreset("rounded", "Rounded") { it.copy(vertexRounding = 0.38f).updateShapeParams { copy(crossArmRatio = 0.34f) } }
        )
        LayerType.SHIELD -> listOf(
            ShapePreset("crest", "Crest") { it.updateShapeParams { copy(shieldCurve = 0.55f, shieldArch = 0.16f) } },
            ShapePreset("flat", "Flat Top") { it.updateShapeParams { copy(shieldCurve = 0.65f, shieldArch = 0.0f) } },
            ShapePreset("badge", "Deep Arch") { it.updateShapeParams { copy(shieldCurve = 0.45f, shieldArch = 0.30f) } }
        )
        else -> emptyList()
    }
}

@Composable
fun ShapePrecisionStepperRow(
    label: String,
    valueText: String,
    value: Float,
    min: Float,
    max: Float,
    step: Float,
    onValueChange: (Float) -> Unit,
    testTagPrefix: String
) {
    val colorScheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            InspectorPropertyLabel(label)
            Text(
                text = valueText,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = colorScheme.primary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { onValueChange((value - step).coerceIn(min, max)) },
                modifier = Modifier.testTag("${testTagPrefix}_dec")
            ) {
                Icon(
                    Icons.Rounded.Remove,
                    contentDescription = "Decrease $label",
                    modifier = Modifier.size(18.dp)
                )
            }
            StudioSlider(
                value = value.coerceIn(min, max),
                onValueChange = onValueChange,
                valueRange = min..max,
                modifier = Modifier
                    .weight(1f)
                    .height(32.dp)
                    .testTag("${testTagPrefix}_slider")
            )
            IconButton(
                onClick = { onValueChange((value + step).coerceIn(min, max)) },
                modifier = Modifier.testTag("${testTagPrefix}_inc")
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = "Increase $label",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun ShapeConvertStrip(
    currentType: LayerType,
    onSelectType: (LayerType) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        SHAPE_TYPE_CHIPS.forEach { chip ->
            FilterChip(
                selected = currentType == chip.type,
                onClick = { onSelectType(chip.type) },
                label = { Text(chip.label, style = MaterialTheme.typography.labelSmall) },
                leadingIcon = {
                    Icon(
                        chip.icon,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("shape_convert_${chip.type.name.lowercase()}")
            )
        }
    }
}

@Composable
fun ShapePresetsRow(
    layer: DesignLayer,
    onUpdate: (DesignLayer) -> Unit
) {
    val presets = presetsFor(layer)
    if (presets.isEmpty()) return
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        presets.forEach { preset ->
            Surface(
                onClick = { onUpdate(preset.apply(layer)) },
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("shape_preset_${preset.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}

/**
 * Full Illustrator/Photoshop-style Live Shapes inspector for all 13 parametric shapes.
 */
@Composable
fun ShapeInspectorSection(
    selectedLayer: DesignLayer,
    onUpdate: (DesignLayer) -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    if (selectedLayer.type !in PARAMETRIC_SHAPE_TYPES) {
        InspectorCardSection(title = "Shape Info") {
            Text(
                text = "Use the Layout, Style, and FX tabs to customize position, fills, strokes, blend modes, and 3D effects for this ${selectedLayer.type.name.lowercase().replace("_", " ")}.",
                style = MaterialTheme.typography.bodySmall,
                color = colorScheme.onSurfaceVariant
            )
        }
        return
    }

    val title = when (selectedLayer.type) {
        LayerType.RECTANGLE -> "Live Corners & Presets"
        LayerType.CIRCLE -> "Circle Pie & Arc"
        LayerType.TRIANGLE -> "Triangle Geometry"
        LayerType.POLYGON -> "Polygon Geometry"
        LayerType.STAR -> "Star Geometry"
        LayerType.COG -> "Cog / Gear Geometry"
        LayerType.CLOUD -> "Cloud Geometry"
        LayerType.DONUT -> "Donut & Ring Sector"
        LayerType.ARROW -> "Arrow Geometry"
        LayerType.HEART -> "Heart Geometry"
        LayerType.CALLOUT -> "Speech Callout"
        LayerType.CROSS -> "Cross / Plus Geometry"
        LayerType.SHIELD -> "Shield / Crest Geometry"
        else -> "Shape Geometry"
    }

    InspectorCardSection(title = title) {
        InspectorPropertyLabel("Switch Shape (Non-Destructive)")
        Spacer(modifier = Modifier.height(4.dp))
        ShapeConvertStrip(
            currentType = selectedLayer.type,
            onSelectType = { nextType ->
                if (nextType != selectedLayer.type) {
                    onUpdate(selectedLayer.copy(type = nextType))
                }
            }
        )
        Spacer(modifier = Modifier.height(8.dp))
        InspectorPropertyLabel("Quick Presets")
        Spacer(modifier = Modifier.height(4.dp))
        ShapePresetsRow(layer = selectedLayer, onUpdate = onUpdate)
        Spacer(modifier = Modifier.height(10.dp))
        LiveShapeGeometryControls(layer = selectedLayer, onUpdate = onUpdate, compact = false)
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(
            onClick = { onUpdate(resetShapeGeometry(selectedLayer)) },
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .testTag("inspector_shape_reset_btn")
        ) {
            Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Reset Shape Geometry")
        }
    }
}

@Composable
fun LiveShapeGeometryControls(
    layer: DesignLayer,
    onUpdate: (DesignLayer) -> Unit,
    compact: Boolean
) {
    val sp = layer.shapeParams
    when (layer.type) {
        LayerType.RECTANGLE -> {
            val maxR = (minOf(layer.width, layer.height) / 2f).coerceAtLeast(20f)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InspectorPropertyLabel("Unlink 4 Corners")
                Switch(
                    checked = layer.unlinkCorners,
                    onCheckedChange = { unlinked ->
                        val r = layer.cornerRadius
                        onUpdate(
                            layer.copy(
                                unlinkCorners = unlinked,
                                cornerRadiusTL = if (unlinked && layer.cornerRadiusTL == 0f) r else layer.cornerRadiusTL,
                                cornerRadiusTR = if (unlinked && layer.cornerRadiusTR == 0f) r else layer.cornerRadiusTR,
                                cornerRadiusBR = if (unlinked && layer.cornerRadiusBR == 0f) r else layer.cornerRadiusBR,
                                cornerRadiusBL = if (unlinked && layer.cornerRadiusBL == 0f) r else layer.cornerRadiusBL
                            )
                        )
                    },
                    modifier = Modifier.testTag("inspector_unlink_corners_switch")
                )
            }
            if (!layer.unlinkCorners) {
                ShapePrecisionStepperRow(
                    label = "Corner Radius",
                    valueText = "${layer.cornerRadius.roundToInt()}px",
                    value = layer.cornerRadius,
                    min = 0f,
                    max = maxR,
                    step = 2f,
                    onValueChange = {
                        onUpdate(
                            layer.copy(
                                cornerRadius = it,
                                cornerRadiusTL = it,
                                cornerRadiusTR = it,
                                cornerRadiusBR = it,
                                cornerRadiusBL = it
                            )
                        )
                    },
                    testTagPrefix = "shape_rect_radius"
                )
            } else if (compact) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        InspectorPropertyLabel("TL (${layer.cornerRadiusTL.roundToInt()}px)")
                        InspectorSlider(layer.cornerRadiusTL, 0f, maxR, { onUpdate(layer.copy(cornerRadiusTL = it)) })
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        InspectorPropertyLabel("TR (${layer.cornerRadiusTR.roundToInt()}px)")
                        InspectorSlider(layer.cornerRadiusTR, 0f, maxR, { onUpdate(layer.copy(cornerRadiusTR = it)) })
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(modifier = Modifier.weight(1f)) {
                        InspectorPropertyLabel("BL (${layer.cornerRadiusBL.roundToInt()}px)")
                        InspectorSlider(layer.cornerRadiusBL, 0f, maxR, { onUpdate(layer.copy(cornerRadiusBL = it)) })
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        InspectorPropertyLabel("BR (${layer.cornerRadiusBR.roundToInt()}px)")
                        InspectorSlider(layer.cornerRadiusBR, 0f, maxR, { onUpdate(layer.copy(cornerRadiusBR = it)) })
                    }
                }
            } else {
                ShapePrecisionStepperRow("Top-Left", "${layer.cornerRadiusTL.roundToInt()}px", layer.cornerRadiusTL, 0f, maxR, 2f, { onUpdate(layer.copy(cornerRadiusTL = it)) }, "shape_rect_tl")
                ShapePrecisionStepperRow("Top-Right", "${layer.cornerRadiusTR.roundToInt()}px", layer.cornerRadiusTR, 0f, maxR, 2f, { onUpdate(layer.copy(cornerRadiusTR = it)) }, "shape_rect_tr")
                ShapePrecisionStepperRow("Bottom-Right", "${layer.cornerRadiusBR.roundToInt()}px", layer.cornerRadiusBR, 0f, maxR, 2f, { onUpdate(layer.copy(cornerRadiusBR = it)) }, "shape_rect_br")
                ShapePrecisionStepperRow("Bottom-Left", "${layer.cornerRadiusBL.roundToInt()}px", layer.cornerRadiusBL, 0f, maxR, 2f, { onUpdate(layer.copy(cornerRadiusBL = it)) }, "shape_rect_bl")
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CornerStyle.entries.forEach { style ->
                    FilterChip(
                        selected = layer.cornerStyle == style,
                        onClick = { onUpdate(layer.copy(cornerStyle = style)) },
                        label = { Text(style.name.lowercase().replaceFirstChar { it.uppercase() }, style = MaterialTheme.typography.labelSmall) },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("shape_corner_style_${style.name.lowercase()}")
                    )
                }
            }
        }

        LayerType.CIRCLE -> {
            ShapePrecisionStepperRow("Start Angle", "${layer.startAngle.roundToInt()}°", layer.startAngle, 0f, 360f, 5f, { onUpdate(layer.copy(startAngle = it)) }, "shape_circle_start")
            ShapePrecisionStepperRow("Sweep Angle", "${layer.sweepAngle.roundToInt()}°", layer.sweepAngle, 15f, 360f, 5f, { onUpdate(layer.copy(sweepAngle = it)) }, "shape_circle_sweep")
            if (layer.sweepAngle < 359.5f) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    InspectorPropertyLabel("Close Pie Wedge to Center")
                    Switch(checked = layer.pieClosed, onCheckedChange = { onUpdate(layer.copy(pieClosed = it)) })
                }
            }
        }

        LayerType.TRIANGLE -> {
            ShapePrecisionStepperRow("Apex Horizontal", "${(sp.triangleApexX * 100).roundToInt()}%", sp.triangleApexX, 0f, 1f, 0.05f, { v -> onUpdate(layer.updateShapeParams { copy(triangleApexX = v) }) }, "shape_tri_apex")
            ShapePrecisionStepperRow("Corner Rounding", "${(layer.vertexRounding * 100).roundToInt()}%", layer.vertexRounding, 0f, 1f, 0.05f, { onUpdate(layer.copy(vertexRounding = it)) }, "shape_tri_round")
        }

        LayerType.POLYGON -> {
            ShapePrecisionStepperRow("Sides", "${layer.polygonSides}", layer.polygonSides.toFloat(), 3f, 30f, 1f, { onUpdate(layer.copy(polygonSides = it.roundToInt())) }, "shape_poly_sides")
            ShapePrecisionStepperRow("Vertex Rounding", "${(layer.vertexRounding * 100).roundToInt()}%", layer.vertexRounding, 0f, 1f, 0.05f, { onUpdate(layer.copy(vertexRounding = it)) }, "shape_poly_round")
            ShapePrecisionStepperRow("Angle Offset", "${sp.shapeAngleOffset.roundToInt()}°", sp.shapeAngleOffset, -180f, 180f, 5f, { v -> onUpdate(layer.updateShapeParams { copy(shapeAngleOffset = v) }) }, "shape_poly_angle")
        }

        LayerType.STAR -> {
            ShapePrecisionStepperRow("Points", "${layer.polygonSides}", layer.polygonSides.toFloat(), 3f, 30f, 1f, { onUpdate(layer.copy(polygonSides = it.roundToInt())) }, "shape_star_points")
            ShapePrecisionStepperRow("Inner Radius", "${(layer.innerRadiusRatio * 100).roundToInt()}%", layer.innerRadiusRatio, 0.05f, 0.95f, 0.02f, { onUpdate(layer.copy(innerRadiusRatio = it)) }, "shape_star_inner")
            ShapePrecisionStepperRow("Vertex Rounding", "${(layer.vertexRounding * 100).roundToInt()}%", layer.vertexRounding, 0f, 1f, 0.05f, { onUpdate(layer.copy(vertexRounding = it)) }, "shape_star_round")
            ShapePrecisionStepperRow("Inner Point Twist", "${sp.starTwistDeg.roundToInt()}°", sp.starTwistDeg, -45f, 45f, 2f, { v -> onUpdate(layer.updateShapeParams { copy(starTwistDeg = v) }) }, "shape_star_twist")
            if (!compact) {
                ShapePrecisionStepperRow("Angle Offset", "${sp.shapeAngleOffset.roundToInt()}°", sp.shapeAngleOffset, -180f, 180f, 5f, { v -> onUpdate(layer.updateShapeParams { copy(shapeAngleOffset = v) }) }, "shape_star_angle")
            }
        }

        LayerType.COG -> {
            ShapePrecisionStepperRow("Teeth Count", "${layer.teethCount}", layer.teethCount.toFloat(), 4f, 40f, 1f, { onUpdate(layer.copy(teethCount = it.roundToInt())) }, "shape_cog_teeth")
            ShapePrecisionStepperRow("Tooth Depth", "${(layer.toothDepthRatio * 100).roundToInt()}%", layer.toothDepthRatio, 0.05f, 0.7f, 0.02f, { onUpdate(layer.copy(toothDepthRatio = it)) }, "shape_cog_depth")
            ShapePrecisionStepperRow("Center Hole", "${(layer.holeRadiusRatio * 100).roundToInt()}%", layer.holeRadiusRatio, 0f, 0.8f, 0.02f, { onUpdate(layer.copy(holeRadiusRatio = it)) }, "shape_cog_hole")
            ShapePrecisionStepperRow("Tooth Taper", "${(sp.toothTaper * 100).roundToInt()}%", sp.toothTaper, 0f, 1f, 0.05f, { v -> onUpdate(layer.updateShapeParams { copy(toothTaper = v) }) }, "shape_cog_taper")
            if (!compact) {
                ShapePrecisionStepperRow("Tooth Width", "${(sp.toothWidthRatio * 100).roundToInt()}%", sp.toothWidthRatio, 0.2f, 0.8f, 0.05f, { v -> onUpdate(layer.updateShapeParams { copy(toothWidthRatio = v) }) }, "shape_cog_width")
                ShapePrecisionStepperRow("Corner Rounding", "${(layer.vertexRounding * 100).roundToInt()}%", layer.vertexRounding, 0f, 1f, 0.05f, { onUpdate(layer.copy(vertexRounding = it)) }, "shape_cog_round")
                ShapePrecisionStepperRow("Angle Offset", "${sp.shapeAngleOffset.roundToInt()}°", sp.shapeAngleOffset, -180f, 180f, 5f, { v -> onUpdate(layer.updateShapeParams { copy(shapeAngleOffset = v) }) }, "shape_cog_angle")
            }
        }

        LayerType.CLOUD -> {
            ShapePrecisionStepperRow("Scallops", "${layer.scallopCount}", layer.scallopCount.toFloat(), 4f, 24f, 1f, { onUpdate(layer.copy(scallopCount = it.roundToInt())) }, "shape_cloud_scallops")
            ShapePrecisionStepperRow("Puffiness", "${(layer.puffiness * 100).roundToInt()}%", layer.puffiness, 0.2f, 1.2f, 0.05f, { onUpdate(layer.copy(puffiness = it)) }, "shape_cloud_puff")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InspectorPropertyLabel("Flat Weather Bottom")
                Switch(
                    checked = sp.cloudFlatBottom,
                    onCheckedChange = { v -> onUpdate(layer.updateShapeParams { copy(cloudFlatBottom = v) }) },
                    modifier = Modifier.testTag("shape_cloud_flat_bottom")
                )
            }
        }

        LayerType.DONUT -> {
            ShapePrecisionStepperRow("Inner Hole", "${(layer.holeRadiusRatio * 100).roundToInt()}%", layer.holeRadiusRatio, 0.1f, 0.9f, 0.02f, { onUpdate(layer.copy(holeRadiusRatio = it)) }, "shape_donut_hole")
            ShapePrecisionStepperRow("Start Angle", "${layer.startAngle.roundToInt()}°", layer.startAngle, 0f, 360f, 5f, { onUpdate(layer.copy(startAngle = it)) }, "shape_donut_start")
            ShapePrecisionStepperRow("Sweep Angle", "${layer.sweepAngle.roundToInt()}°", layer.sweepAngle, 15f, 360f, 5f, { onUpdate(layer.copy(sweepAngle = it)) }, "shape_donut_sweep")
        }

        LayerType.ARROW -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                InspectorPropertyLabel("Double-Headed")
                Switch(
                    checked = sp.arrowDoubleHeaded,
                    onCheckedChange = { v -> onUpdate(layer.updateShapeParams { copy(arrowDoubleHeaded = v) }) },
                    modifier = Modifier.testTag("shape_arrow_double")
                )
            }
            ShapePrecisionStepperRow("Shaft Thickness", "${(sp.arrowShaftRatio * 100).roundToInt()}%", sp.arrowShaftRatio, 0.12f, 0.85f, 0.04f, { v -> onUpdate(layer.updateShapeParams { copy(arrowShaftRatio = v) }) }, "shape_arrow_shaft")
            ShapePrecisionStepperRow("Head Length", "${(sp.arrowHeadLengthRatio * 100).roundToInt()}%", sp.arrowHeadLengthRatio, 0.15f, 0.75f, 0.04f, { v -> onUpdate(layer.updateShapeParams { copy(arrowHeadLengthRatio = v) }) }, "shape_arrow_hlen")
            if (!compact) {
                ShapePrecisionStepperRow("Head Width", "${(sp.arrowHeadWidthRatio * 100).roundToInt()}%", sp.arrowHeadWidthRatio, 0.35f, 1.0f, 0.04f, { v -> onUpdate(layer.updateShapeParams { copy(arrowHeadWidthRatio = v) }) }, "shape_arrow_hwidth")
                ShapePrecisionStepperRow("Corner Rounding", "${(layer.vertexRounding * 100).roundToInt()}%", layer.vertexRounding, 0f, 1f, 0.05f, { onUpdate(layer.copy(vertexRounding = it)) }, "shape_arrow_round")
            }
        }

        LayerType.HEART -> {
            ShapePrecisionStepperRow("Lobe Height", "${(sp.heartLobeHeight * 100).roundToInt()}%", sp.heartLobeHeight, 0.18f, 0.60f, 0.02f, { v -> onUpdate(layer.updateShapeParams { copy(heartLobeHeight = v) }) }, "shape_heart_lobe")
            ShapePrecisionStepperRow("Center Notch", "${(sp.heartWaistPinch * 100).roundToInt()}%", sp.heartWaistPinch, 0.08f, 0.55f, 0.02f, { v -> onUpdate(layer.updateShapeParams { copy(heartWaistPinch = v) }) }, "shape_heart_pinch")
        }

        LayerType.CALLOUT -> {
            ShapePrecisionStepperRow("Tail Position", "${(sp.calloutTailPos * 100).roundToInt()}%", sp.calloutTailPos, 0.12f, 0.88f, 0.04f, { v -> onUpdate(layer.updateShapeParams { copy(calloutTailPos = v) }) }, "shape_callout_pos")
            ShapePrecisionStepperRow("Tail Length", "${(sp.calloutTailLength * 100).roundToInt()}%", sp.calloutTailLength, 0.08f, 0.48f, 0.02f, { v -> onUpdate(layer.updateShapeParams { copy(calloutTailLength = v) }) }, "shape_callout_len")
            if (!compact) {
                ShapePrecisionStepperRow("Tail Width", "${(sp.calloutTailWidth * 100).roundToInt()}%", sp.calloutTailWidth, 0.08f, 0.40f, 0.02f, { v -> onUpdate(layer.updateShapeParams { copy(calloutTailWidth = v) }) }, "shape_callout_width")
                ShapePrecisionStepperRow("Corner Radius", "${sp.calloutCornerRadius.roundToInt()}px", sp.calloutCornerRadius, 0f, 64f, 2f, { v -> onUpdate(layer.updateShapeParams { copy(calloutCornerRadius = v) }) }, "shape_callout_radius")
            }
        }

        LayerType.CROSS -> {
            ShapePrecisionStepperRow("Arm Thickness", "${(sp.crossArmRatio * 100).roundToInt()}%", sp.crossArmRatio, 0.14f, 0.78f, 0.02f, { v -> onUpdate(layer.updateShapeParams { copy(crossArmRatio = v) }) }, "shape_cross_arm")
            ShapePrecisionStepperRow("Corner Rounding", "${(layer.vertexRounding * 100).roundToInt()}%", layer.vertexRounding, 0f, 1f, 0.05f, { onUpdate(layer.copy(vertexRounding = it)) }, "shape_cross_round")
        }

        LayerType.SHIELD -> {
            ShapePrecisionStepperRow("Side Curve", "${(sp.shieldCurve * 100).roundToInt()}%", sp.shieldCurve, 0.15f, 1.0f, 0.05f, { v -> onUpdate(layer.updateShapeParams { copy(shieldCurve = v) }) }, "shape_shield_curve")
            ShapePrecisionStepperRow("Top Arch", "${(sp.shieldArch * 100).roundToInt()}%", sp.shieldArch, 0f, 0.38f, 0.02f, { v -> onUpdate(layer.updateShapeParams { copy(shieldArch = v) }) }, "shape_shield_arch")
        }

        else -> Unit
    }
}
