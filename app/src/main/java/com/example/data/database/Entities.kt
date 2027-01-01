package com.example.data.database

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.model.CustomBrushPreset
import com.example.data.model.CustomBrushTipType
import com.example.data.model.CustomPatternPreset
import com.example.data.model.SeamlessPatternLayout
import com.example.data.model.VectorBrushMode
import com.example.data.model.VectorBrushMotif

@Entity(
    tableName = "projects",
    indices = [Index(value = ["modifiedAt"])]
)
data class ProjectEntity(
    @PrimaryKey val id: String,
    val name: String,
    val modifiedAt: Long,
    val createdAt: Long,
    val widthPx: Float,
    val heightPx: Float,
    val thumbnailPath: String?,
    val layersJson: String
)

@Entity(
    tableName = "recent_colors",
    indices = [Index(value = ["lastUsed"])]
)
data class RecentColorEntity(
    @PrimaryKey val argbValue: Int,
    val lastUsed: Long
)

@Entity(
    tableName = "custom_brushes",
    indices = [Index(value = ["createdAt"])]
)
data class CustomBrushEntity(
    @PrimaryKey val id: String,
    val name: String,
    val tipType: String,
    val brushMode: String,
    val motif: String,
    val stampImagePath: String?,
    val spacingPx: Float,
    val scatterJitterPx: Float,
    val scaleJitter: Float,
    val baseRotationDeg: Float,
    val angleJitterDeg: Float,
    val followTangent: Boolean,
    val taperStart: Float,
    val taperEnd: Float,
    val tintWithStrokeColor: Boolean,
    val opacity: Float,
    val strokeWidth: Float,
    val pressureSizeSensitivity: Float = 0.65f,
    val pressureOpacitySensitivity: Float = 0f,
    val strokeSmoothing: Float = 0.55f,
    val createdAt: Long
) {
    fun toPreset(): CustomBrushPreset = CustomBrushPreset(
        id = id,
        name = name,
        tipType = runCatching { CustomBrushTipType.valueOf(tipType) }.getOrDefault(CustomBrushTipType.BUILT_IN_MOTIF),
        brushMode = runCatching { VectorBrushMode.valueOf(brushMode) }.getOrDefault(VectorBrushMode.PATTERN_REPEAT),
        motif = runCatching { VectorBrushMotif.valueOf(motif) }.getOrDefault(VectorBrushMotif.LAUREL_LEAF),
        stampImagePath = stampImagePath,
        spacingPx = spacingPx,
        scatterJitterPx = scatterJitterPx,
        scaleJitter = scaleJitter,
        baseRotationDeg = baseRotationDeg,
        angleJitterDeg = angleJitterDeg,
        followTangent = followTangent,
        taperStart = taperStart,
        taperEnd = taperEnd,
        tintWithStrokeColor = tintWithStrokeColor,
        opacity = opacity,
        strokeWidth = strokeWidth,
        pressureSizeSensitivity = pressureSizeSensitivity,
        pressureOpacitySensitivity = pressureOpacitySensitivity,
        strokeSmoothing = strokeSmoothing,
        createdAt = createdAt
    )

    companion object {
        fun fromPreset(preset: CustomBrushPreset): CustomBrushEntity = CustomBrushEntity(
            id = preset.id,
            name = preset.name,
            tipType = preset.tipType.name,
            brushMode = preset.brushMode.name,
            motif = preset.motif.name,
            stampImagePath = preset.stampImagePath,
            spacingPx = preset.spacingPx,
            scatterJitterPx = preset.scatterJitterPx,
            scaleJitter = preset.scaleJitter,
            baseRotationDeg = preset.baseRotationDeg,
            angleJitterDeg = preset.angleJitterDeg,
            followTangent = preset.followTangent,
            taperStart = preset.taperStart,
            taperEnd = preset.taperEnd,
            tintWithStrokeColor = preset.tintWithStrokeColor,
            opacity = preset.opacity,
            strokeWidth = preset.strokeWidth,
            pressureSizeSensitivity = preset.pressureSizeSensitivity,
            pressureOpacitySensitivity = preset.pressureOpacitySensitivity,
            strokeSmoothing = preset.strokeSmoothing,
            createdAt = preset.createdAt
        )
    }
}

@Entity(
    tableName = "custom_patterns",
    indices = [Index(value = ["createdAt"])]
)
data class CustomPatternEntity(
    @PrimaryKey val id: String,
    val name: String,
    val layout: String,
    val tileWidth: Float,
    val tileHeight: Float,
    val spacingX: Float,
    val spacingY: Float,
    val scale: Float,
    val rotationDeg: Float,
    val backgroundColor: Int,
    val opacity: Float,
    val tileLayersJson: String,
    val createdAt: Long
) {
    fun toPreset(): CustomPatternPreset = CustomPatternPreset(
        id = id,
        name = name,
        layout = runCatching { SeamlessPatternLayout.valueOf(layout) }.getOrDefault(SeamlessPatternLayout.GRID),
        tileWidth = tileWidth,
        tileHeight = tileHeight,
        spacingX = spacingX,
        spacingY = spacingY,
        scale = scale,
        rotationDeg = rotationDeg,
        backgroundColor = backgroundColor,
        opacity = opacity,
        tileLayersJson = tileLayersJson,
        createdAt = createdAt
    )

    companion object {
        fun fromPreset(preset: CustomPatternPreset): CustomPatternEntity = CustomPatternEntity(
            id = preset.id,
            name = preset.name,
            layout = preset.layout.name,
            tileWidth = preset.tileWidth,
            tileHeight = preset.tileHeight,
            spacingX = preset.spacingX,
            spacingY = preset.spacingY,
            scale = preset.scale,
            rotationDeg = preset.rotationDeg,
            backgroundColor = preset.backgroundColor,
            opacity = preset.opacity,
            tileLayersJson = preset.tileLayersJson,
            createdAt = preset.createdAt
        )
    }
}
