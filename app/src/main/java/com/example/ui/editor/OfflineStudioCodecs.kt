package com.example.ui.editor

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.net.Uri
import android.util.Base64
import android.util.Xml
import com.example.data.model.ArtboardBackgroundType
import com.example.data.model.ArtboardPage
import com.example.data.model.DesignLayer
import com.example.data.model.FillType
import com.example.data.model.GlobalSwatch
import com.example.data.model.GradientStop
import com.example.data.model.LayerType
import com.example.data.model.PathShapeNode
import com.example.data.model.SymbolDefinition
import com.example.data.model.TextAlignment
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.canvas.normalizePathLayer
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.StringReader
import java.util.UUID
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

// ─────────────────────────────────────────────────────────────────────────────
// 1. Custom Offline Color Palettes
// ─────────────────────────────────────────────────────────────────────────────

data class CustomColorPalette(
    val id: String,
    val name: String,
    val colors: List<Int>
)

fun defaultCustomPalettes(): List<CustomColorPalette> = listOf(
    CustomColorPalette(
        id = "palette_bento",
        name = "PixelVect Bento",
        colors = listOf(
            0xFF0035EA.toInt(),
            0xFF3D5AFE.toInt(),
            0xFF00BFA5.toInt(),
            0xFFFF6D00.toInt(),
            0xFFF50057.toInt(),
            0xFF1A1C2E.toInt()
        )
    ),
    CustomColorPalette(
        id = "palette_terracotta",
        name = "Warm Editorial",
        colors = listOf(
            0xFFC8553D.toInt(),
            0xFFF28F3B.toInt(),
            0xFFFFD5C2.toInt(),
            0xFF588B8B.toInt(),
            0xFF2D3047.toInt(),
            0xFFFAF3DD.toInt()
        )
    ),
    CustomColorPalette(
        id = "palette_synth",
        name = "Neon Synth",
        colors = listOf(
            0xFF0D0221.toInt(),
            0xFF541388.toInt(),
            0xFFD90368.toInt(),
            0xFF00F5D4.toInt(),
            0xFFFEE440.toInt(),
            0xFFFFFFFF.toInt()
        )
    )
)

fun serializePalettesToJson(palettes: List<CustomColorPalette>): String {
    val arr = JSONArray()
    palettes.forEach { palette ->
        val obj = JSONObject()
        obj.put("id", palette.id)
        obj.put("name", palette.name)
        val colArr = JSONArray()
        palette.colors.forEach { colArr.put(it) }
        obj.put("colors", colArr)
        arr.put(obj)
    }
    return arr.toString()
}

fun deserializePalettesFromJson(json: String?): List<CustomColorPalette> {
    if (json.isNullOrBlank()) return defaultCustomPalettes()
    return try {
        val arr = JSONArray(json)
        val list = mutableListOf<CustomColorPalette>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            val colArr = obj.optJSONArray("colors") ?: JSONArray()
            val colors = mutableListOf<Int>()
            for (c in 0 until colArr.length()) {
                colors.add(colArr.getInt(c))
            }
            list.add(
                CustomColorPalette(
                    id = obj.optString("id", UUID.randomUUID().toString()),
                    name = obj.optString("name", "Palette ${i + 1}"),
                    colors = colors
                )
            )
        }
        if (list.isEmpty()) defaultCustomPalettes() else list
    } catch (e: Exception) {
        defaultCustomPalettes()
    }
}

fun serializeFloatList(values: List<Float>): String {
    val arr = JSONArray()
    values.forEach { arr.put(it.toDouble()) }
    return arr.toString()
}

fun deserializeFloatList(json: String?): List<Float> {
    if (json.isNullOrBlank()) return emptyList()
    return try {
        val arr = JSONArray(json)
        List(arr.length()) { idx -> arr.optDouble(idx, 0.0).toFloat() }
    } catch (e: Exception) {
        emptyList()
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2. Portable .pvect Project Archive Codec (100% Offline Backup / Restore)
// ─────────────────────────────────────────────────────────────────────────────

data class PvectArchive(
    val formatVersion: Int = 3,
    val projectName: String,
    val artboardWidth: Float,
    val artboardHeight: Float,
    val artboardColor: Int,
    val artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    val artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    val artboardGradientAngle: Float = 135f,
    val artboardImageUri: String? = null,
    val horizontalGuides: List<Float> = emptyList(),
    val verticalGuides: List<Float> = emptyList(),
    val layers: List<DesignLayer>,
    val artboards: List<ArtboardPage> = emptyList(),
    val activeArtboardIndex: Int = 0,
    val globalSwatches: List<GlobalSwatch> = emptyList(),
    val symbols: List<SymbolDefinition> = emptyList(),
    val embeddedAssets: Map<String, String> = emptyMap()
)

fun encodePvectArchive(archive: PvectArchive): String {
    val root = JSONObject()
    root.put("format", "pixelvect_project")
    root.put("formatVersion", archive.formatVersion)
    root.put("projectName", archive.projectName)
    root.put("artboardWidth", archive.artboardWidth.toDouble())
    root.put("artboardHeight", archive.artboardHeight.toDouble())
    root.put("artboardColor", archive.artboardColor)
    root.put("artboardBgType", archive.artboardBgType.name)
    root.put("artboardColorEnd", archive.artboardColorEnd)
    root.put("artboardGradientAngle", archive.artboardGradientAngle.toDouble())
    if (archive.artboardImageUri != null) {
        root.put("artboardImageUri", archive.artboardImageUri)
    }

    val hArr = JSONArray()
    archive.horizontalGuides.forEach { hArr.put(it.toDouble()) }
    root.put("horizontalGuides", hArr)

    val vArr = JSONArray()
    archive.verticalGuides.forEach { vArr.put(it.toDouble()) }
    root.put("verticalGuides", vArr)

    val layersArr = JSONArray()
    archive.layers.forEach { layersArr.put(it.toJson()) }
    root.put("layers", layersArr)

    // v3 Portable Extensions: Multi-Artboards, Global Swatches, Live Symbols, Embedded Assets
    if (archive.artboards.isNotEmpty()) {
        val abArr = JSONArray()
        archive.artboards.forEach { abArr.put(it.toJson()) }
        root.put("artboards", abArr)
        root.put("activeArtboardIndex", archive.activeArtboardIndex)
    }
    if (archive.globalSwatches.isNotEmpty()) {
        val swArr = JSONArray()
        archive.globalSwatches.forEach { swArr.put(it.toJson()) }
        root.put("globalSwatches", swArr)
    }
    if (archive.symbols.isNotEmpty()) {
        val symArr = JSONArray()
        archive.symbols.forEach { symArr.put(it.toJson()) }
        root.put("symbols", symArr)
    }
    if (archive.embeddedAssets.isNotEmpty()) {
        val assetObj = JSONObject()
        archive.embeddedAssets.forEach { (k, v) -> assetObj.put(k, v) }
        root.put("embeddedAssets", assetObj)
    }

    return root.toString(2)
}

fun decodePvectArchive(rawJson: String): PvectArchive? {
    return try {
        val root = JSONObject(rawJson)
        if (!root.has("layers") && !root.has("artboards")) return null
        val layersArr = root.optJSONArray("layers") ?: JSONArray()
        val layers = mutableListOf<DesignLayer>()
        for (i in 0 until layersArr.length()) {
            layers.add(DesignLayer.fromJson(layersArr.getJSONObject(i)))
        }

        val hGuides = mutableListOf<Float>()
        root.optJSONArray("horizontalGuides")?.let { hArr ->
            for (i in 0 until hArr.length()) hGuides.add(hArr.optDouble(i, 0.0).toFloat())
        }

        val vGuides = mutableListOf<Float>()
        root.optJSONArray("verticalGuides")?.let { vArr ->
            for (i in 0 until vArr.length()) vGuides.add(vArr.optDouble(i, 0.0).toFloat())
        }

        val bgType = try {
            ArtboardBackgroundType.valueOf(root.optString("artboardBgType", ArtboardBackgroundType.SOLID.name))
        } catch (_: Exception) {
            ArtboardBackgroundType.SOLID
        }

        val parsedArtboards = mutableListOf<ArtboardPage>()
        root.optJSONArray("artboards")?.let { abArr ->
            for (i in 0 until abArr.length()) {
                parsedArtboards.add(ArtboardPage.fromJson(abArr.getJSONObject(i)))
            }
        }
        val parsedSwatches = mutableListOf<GlobalSwatch>()
        root.optJSONArray("globalSwatches")?.let { swArr ->
            for (i in 0 until swArr.length()) {
                parsedSwatches.add(GlobalSwatch.fromJson(swArr.getJSONObject(i)))
            }
        }
        val parsedSymbols = mutableListOf<SymbolDefinition>()
        root.optJSONArray("symbols")?.let { symArr ->
            for (i in 0 until symArr.length()) {
                parsedSymbols.add(SymbolDefinition.fromJson(symArr.getJSONObject(i)))
            }
        }
        val parsedAssets = mutableMapOf<String, String>()
        root.optJSONObject("embeddedAssets")?.let { assetObj ->
            val keys = assetObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = assetObj.optString(k, "")
                if (v.isNotEmpty()) parsedAssets[k] = v
            }
        }

        val activeIdx = root.optInt("activeArtboardIndex", 0)
            .coerceIn(0, (parsedArtboards.size - 1).coerceAtLeast(0))
        val effectiveLayers = if (layers.isNotEmpty()) layers else parsedArtboards.getOrNull(activeIdx)?.layers.orEmpty()

        PvectArchive(
            formatVersion = root.optInt("formatVersion", 1),
            projectName = root.optString("projectName", "Imported PixelVect Project").ifBlank { "Imported Project" },
            artboardWidth = root.optDouble("artboardWidth", 800.0).toFloat().coerceIn(64f, 8192f),
            artboardHeight = root.optDouble("artboardHeight", 1000.0).toFloat().coerceIn(64f, 8192f),
            artboardColor = root.optInt("artboardColor", 0xFFFFFFFF.toInt()),
            artboardBgType = bgType,
            artboardColorEnd = root.optInt("artboardColorEnd", 0xFF3D5AFE.toInt()),
            artboardGradientAngle = root.optDouble("artboardGradientAngle", 135.0).toFloat(),
            artboardImageUri = root.optString("artboardImageUri", "").ifEmpty { null },
            horizontalGuides = hGuides,
            verticalGuides = vGuides,
            layers = effectiveLayers,
            artboards = parsedArtboards,
            activeArtboardIndex = activeIdx,
            globalSwatches = parsedSwatches,
            symbols = parsedSymbols,
            embeddedAssets = parsedAssets
        )
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

/**
 * Packs local file:// or content:// image/texture/background URIs into Base64 PNG payloads inside
 * a portable .pvect v3 archive so shared projects open cleanly on any device without missing assets.
 */
fun packPvectWithEmbeddedAssets(context: Context, archive: PvectArchive): PvectArchive {
    val uriToKey = mutableMapOf<String, String>()
    val assets = archive.embeddedAssets.toMutableMap()

    fun embedUri(rawUri: String?): String? {
        if (rawUri.isNullOrBlank() || rawUri.startsWith("ascii_colors:") || rawUri.startsWith("embedded://")) {
            return rawUri
        }
        uriToKey[rawUri]?.let { return "embedded://$it" }
        val bmp = loadBitmapForEmbedding(context, rawUri) ?: return rawUri
        val scaled = if (bmp.width > 1600 || bmp.height > 1600) {
            val s = min(1600f / bmp.width, 1600f / bmp.height)
            Bitmap.createScaledBitmap(bmp, (bmp.width * s).toInt().coerceAtLeast(1), (bmp.height * s).toInt().coerceAtLeast(1), true)
        } else bmp
        val baos = ByteArrayOutputStream()
        scaled.compress(Bitmap.CompressFormat.PNG, 95, baos)
        val b64 = Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
        val key = "asset_${assets.size + 1}.png"
        assets[key] = b64
        uriToKey[rawUri] = key
        if (scaled !== bmp) scaled.recycle()
        bmp.recycle()
        return "embedded://$key"
    }

    fun packLayers(list: List<DesignLayer>): List<DesignLayer> = list.map { layer ->
        val embeddedStamp = embedUri(layer.vectorBrushStampPath)
        val updated = layer.copy(
            imageAssetUri = embedUri(layer.imageAssetUri),
            textureImageUri = embedUri(layer.textureImageUri)
        )
        if (embeddedStamp != layer.vectorBrushStampPath) {
            updated.updateProStyle { copy(vectorBrushStampPath = embeddedStamp) }
        } else {
            updated
        }
    }

    val packedArtboards = archive.artboards.map { page ->
        page.copy(
            backgroundImageUri = embedUri(page.backgroundImageUri),
            layers = packLayers(page.layers)
        )
    }
    val packedSymbols = archive.symbols.map { sym ->
        sym.copy(masterLayers = packLayers(sym.masterLayers))
    }

    return archive.copy(
        formatVersion = 3,
        artboardImageUri = embedUri(archive.artboardImageUri),
        layers = packLayers(archive.layers),
        artboards = packedArtboards,
        symbols = packedSymbols,
        embeddedAssets = assets
    )
}

/**
 * Unpacks Base64-embedded assets from an imported .pvect v3 archive into app-private storage
 * and rewrites `embedded://...` references to local `file://` URIs (and absolute paths for brush stamps).
 */
fun unpackPvectEmbeddedAssets(context: Context, archive: PvectArchive): PvectArchive {
    if (archive.embeddedAssets.isEmpty()) return archive
    val assetDir = File(context.filesDir, "imported_assets")
    if (!assetDir.exists()) assetDir.mkdirs()

    val maxAssetCount = 64
    val maxSingleAssetBytes = 12L * 1024L * 1024L
    val maxTotalBytes = 48L * 1024L * 1024L
    val maxDecodedDim = 8192
    var totalWritten = 0L
    val keyToUri = mutableMapOf<String, String>()
    val keyToPath = mutableMapOf<String, String>()
    archive.embeddedAssets.entries.take(maxAssetCount).forEach { (key, b64) ->
        try {
            if (b64.length.toLong() > (maxSingleAssetBytes * 4L) / 3L + 64L) return@forEach
            val bytes = Base64.decode(b64, Base64.DEFAULT)
            if (bytes.isEmpty() || bytes.size.toLong() > maxSingleAssetBytes) return@forEach
            if (totalWritten + bytes.size.toLong() > maxTotalBytes) return@forEach

            // Validate decoded payload is a real image (magic header + decodable bounds) before writing to disk
            if (!com.example.data.security.SafeFileUtils.hasValidImageMagicBytes(bytes)) return@forEach
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            if (bounds.outWidth !in 1..maxDecodedDim || bounds.outHeight !in 1..maxDecodedDim) return@forEach

            val safeKey = com.example.data.security.SafeFileUtils.sanitizeFileName(key, fallback = "asset.png")
            val outFile = com.example.data.security.SafeFileUtils.resolveConfinedFile(
                assetDir,
                "${UUID.randomUUID().toString().take(8)}_$safeKey"
            ) ?: return@forEach
            FileOutputStream(outFile).use { it.write(bytes) }
            totalWritten += bytes.size.toLong()
            keyToUri[key] = Uri.fromFile(outFile).toString()
            keyToPath[key] = outFile.absolutePath
        } catch (e: Exception) {
            runCatching { android.util.Log.w("OfflineStudioCodecs", "Skipped embedded asset '$key': ${e.message}") }
        }
    }

    fun resolveUri(rawUri: String?): String? {
        if (rawUri == null || !rawUri.startsWith("embedded://")) return rawUri
        val key = rawUri.removePrefix("embedded://")
        return keyToUri[key] ?: rawUri
    }

    fun resolveStampPath(rawPath: String?): String? {
        if (rawPath == null || !rawPath.startsWith("embedded://")) return rawPath
        val key = rawPath.removePrefix("embedded://")
        return keyToPath[key] ?: rawPath
    }

    fun unpackLayers(list: List<DesignLayer>): List<DesignLayer> = list.map { layer ->
        val resolvedStamp = resolveStampPath(layer.vectorBrushStampPath)
        val updated = layer.copy(
            imageAssetUri = resolveUri(layer.imageAssetUri),
            textureImageUri = resolveUri(layer.textureImageUri)
        )
        if (resolvedStamp != layer.vectorBrushStampPath) {
            updated.updateProStyle { copy(vectorBrushStampPath = resolvedStamp) }
        } else {
            updated
        }
    }

    return archive.copy(
        artboardImageUri = resolveUri(archive.artboardImageUri),
        layers = unpackLayers(archive.layers),
        artboards = archive.artboards.map { page ->
            page.copy(
                backgroundImageUri = resolveUri(page.backgroundImageUri),
                layers = unpackLayers(page.layers)
            )
        },
        symbols = archive.symbols.map { sym ->
            sym.copy(masterLayers = unpackLayers(sym.masterLayers))
        }
    )
}

private fun loadBitmapForEmbedding(context: Context, uriStr: String): Bitmap? {
    return try {
        if (uriStr.trimStart().startsWith("data:image/", ignoreCase = true)) {
            val rawBytes = com.example.data.security.SafeFileUtils.decodeBoundedBase64DataImage(uriStr)
                ?: return null
            return BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size)
        }
        val isLocalRef = uriStr.startsWith("/") || uriStr.startsWith("file://", ignoreCase = true)
        if (isLocalRef) {
            val safeLocal = com.example.data.security.SafeFileUtils.resolveAllowedLocalAssetFile(context, uriStr)
                ?: return null
            return BitmapFactory.decodeFile(safeLocal.absolutePath)
        }
        val uri = Uri.parse(uriStr)
        if (uri.scheme == "content") {
            context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
        } else {
            null
        }
    } catch (_: Exception) {
        null
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 2.5 Atomic Crash Recovery Checkpoint Manager
// ─────────────────────────────────────────────────────────────────────────────

data class CrashRecoverySnapshot(
    val projectId: String,
    val projectName: String,
    val savedAtMillis: Long,
    val artboardWidth: Float,
    val artboardHeight: Float,
    val artboardColor: Int,
    val artboardBgType: ArtboardBackgroundType,
    val artboardColorEnd: Int,
    val artboardGradientAngle: Float,
    val artboardImageUri: String?,
    val layersJson: String,
    val activeArtboardIndex: Int
)

object CrashRecoveryManager {
    private const val SNAPSHOT_FILE = "pixelvect_recovery_snapshot.json"
    private const val SNAPSHOT_TMP = "pixelvect_recovery_snapshot.tmp"

    fun writeSnapshot(context: Context, snapshot: CrashRecoverySnapshot): Boolean {
        return runCatching {
            val obj = JSONObject().apply {
                put("projectId", snapshot.projectId)
                put("projectName", snapshot.projectName)
                put("savedAtMillis", snapshot.savedAtMillis)
                put("artboardWidth", snapshot.artboardWidth.toDouble())
                put("artboardHeight", snapshot.artboardHeight.toDouble())
                put("artboardColor", snapshot.artboardColor)
                put("artboardBgType", snapshot.artboardBgType.name)
                put("artboardColorEnd", snapshot.artboardColorEnd)
                put("artboardGradientAngle", snapshot.artboardGradientAngle.toDouble())
                if (!snapshot.artboardImageUri.isNullOrBlank()) put("artboardImageUri", snapshot.artboardImageUri)
                put("layersJson", snapshot.layersJson)
                put("activeArtboardIndex", snapshot.activeArtboardIndex)
            }
            val tmpFile = File(context.filesDir, SNAPSHOT_TMP)
            val targetFile = File(context.filesDir, SNAPSHOT_FILE)
            tmpFile.writeText(obj.toString(), Charsets.UTF_8)
            if (targetFile.exists()) targetFile.delete()
            tmpFile.renameTo(targetFile)
        }.getOrDefault(false)
    }

    fun readSnapshot(context: Context): CrashRecoverySnapshot? {
        val targetFile = File(context.filesDir, SNAPSHOT_FILE)
        if (!targetFile.exists() || !targetFile.isFile) return null
        return runCatching {
            val obj = JSONObject(targetFile.readText(Charsets.UTF_8))
            val id = obj.optString("projectId", "")
            val layersJson = obj.optString("layersJson", "")
            if (id.isBlank() || layersJson.isBlank()) return null
            CrashRecoverySnapshot(
                projectId = id,
                projectName = obj.optString("projectName", "Recovered Artwork").ifBlank { "Recovered Artwork" },
                savedAtMillis = obj.optLong("savedAtMillis", System.currentTimeMillis()),
                artboardWidth = obj.optDouble("artboardWidth", 800.0).toFloat().coerceAtLeast(64f),
                artboardHeight = obj.optDouble("artboardHeight", 1000.0).toFloat().coerceAtLeast(64f),
                artboardColor = obj.optInt("artboardColor", 0xFFFFFFFF.toInt()),
                artboardBgType = runCatching {
                    ArtboardBackgroundType.valueOf(obj.optString("artboardBgType", ArtboardBackgroundType.SOLID.name))
                }.getOrDefault(ArtboardBackgroundType.SOLID),
                artboardColorEnd = obj.optInt("artboardColorEnd", 0xFF3D5AFE.toInt()),
                artboardGradientAngle = obj.optDouble("artboardGradientAngle", 135.0).toFloat(),
                artboardImageUri = obj.optString("artboardImageUri", "").takeIf { it.isNotBlank() },
                layersJson = layersJson,
                activeArtboardIndex = obj.optInt("activeArtboardIndex", 0)
            )
        }.getOrNull()
    }

    fun clearSnapshot(context: Context) {
        runCatching {
            File(context.filesDir, SNAPSHOT_FILE).takeIf { it.exists() }?.delete()
            File(context.filesDir, SNAPSHOT_TMP).takeIf { it.exists() }?.delete()
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 3. Live Project Thumbnail Renderer (Off-UI-Thread PNG into filesDir/thumbnails)
// ─────────────────────────────────────────────────────────────────────────────

fun renderProjectThumbnail(
    context: Context,
    projectId: String,
    layers: List<DesignLayer>,
    artboardWidth: Float,
    artboardHeight: Float,
    artboardColor: Int,
    artboardBgType: ArtboardBackgroundType = ArtboardBackgroundType.SOLID,
    artboardColorEnd: Int = 0xFF3D5AFE.toInt(),
    artboardGradientAngle: Float = 135f,
    artboardImageUri: String? = null
): String? {
    return try {
        val safeW = artboardWidth.coerceAtLeast(1f)
        val safeH = artboardHeight.coerceAtLeast(1f)
        val maxDim = 320f
        val scale = min(maxDim / safeW, maxDim / safeH).coerceIn(0.05f, 1f)
        val outW = (safeW * scale).toInt().coerceIn(32, 320)
        val outH = (safeH * scale).toInt().coerceIn(32, 320)

        val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.scale(scale, scale)

        val engine = VectorDrawingEngine(context)
        engine.drawArtboardBackground(
            canvas = canvas,
            width = safeW,
            height = safeH,
            bgType = artboardBgType,
            color = artboardColor,
            colorEnd = artboardColorEnd,
            gradientAngle = artboardGradientAngle,
            imageUri = artboardImageUri,
            drawCheckerboard = artboardBgType == ArtboardBackgroundType.TRANSPARENT
        )
        engine.render(
            canvas = canvas,
            layers = layers,
            selectedIds = emptySet(),
            canvasZoom = scale,
            activeToolType = ToolType.SELECT,
            gpuShadersEnabled = false
        )

        val thumbDir = File(context.filesDir, "thumbnails")
        if (!thumbDir.exists()) thumbDir.mkdirs()
        val safeProjectId = com.example.data.security.SafeFileUtils.sanitizeSlug(projectId, fallback = "project")
        val outFile = com.example.data.security.SafeFileUtils.resolveConfinedFile(thumbDir, "$safeProjectId.png")
        if (outFile == null) {
            bitmap.recycle()
            return null
        }
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 90, fos)
        }
        bitmap.recycle()
        outFile.absolutePath
    } catch (e: Exception) {
        e.printStackTrace()
        null
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// 4. Offline Pure-Kotlin SVG Importer (XmlPullParser -> Editable DesignLayers)
// ─────────────────────────────────────────────────────────────────────────────

data class SvgImportResult(
    val width: Float,
    val height: Float,
    val layers: List<DesignLayer>
)

private data class SvgTransform(
    val tx: Float = 0f,
    val ty: Float = 0f,
    val sx: Float = 1f,
    val sy: Float = 1f,
    val rotation: Float = 0f
)

private data class SvgStyleInherit(
    val fill: Int? = null,
    val stroke: Int? = null,
    val strokeWidth: Float? = null,
    val opacity: Float = 1f,
    val transform: SvgTransform = SvgTransform()
)

private data class SvgParsedGradient(
    val isRadial: Boolean,
    val angle: Float = 0f,
    val cx: Float = 0.5f,
    val cy: Float = 0.5f,
    val radiusScale: Float = 0.67f,
    val stops: List<GradientStop> = emptyList()
)

private data class SvgParsedClip(
    val nodes: List<PathShapeNode> = emptyList(),
    val isCircle: Boolean = false
)

private fun extractUrlRefId(attr: String?): String? {
    if (attr.isNullOrBlank()) return null
    val match = Regex("url\\(\\s*#([^)\\s\"']+)\\s*\\)", RegexOption.IGNORE_CASE).find(attr)
    return match?.groupValues?.getOrNull(1)
}

fun parseSvgToLayers(svgXml: String): SvgImportResult {
    var docWidth = 800f
    var docHeight = 800f
    var vbMinX = 0f
    var vbMinY = 0f
    val layers = mutableListOf<DesignLayer>()
    val gradientsById = mutableMapOf<String, SvgParsedGradient>()
    val clipPathsById = mutableMapOf<String, SvgParsedClip>()

    try {
        val parser = Xml.newPullParser()
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        runCatching { parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false) }
        runCatching { parser.setFeature("http://xmlpull.org/v1/doc/features.html#process-docdecl", false) }
        parser.setInput(StringReader(svgXml))

        val styleStack = ArrayDeque<SvgStyleInherit>()
        styleStack.addLast(SvgStyleInherit())

        var eventType = parser.eventType
        var parsedElementCount = 0
        val maxSvgElements = 20_000
        val maxSvgLayers = 500
        var pendingTextLayer: DesignLayer? = null
        var inDefsDepth = 0
        var activeGradId: String? = null
        var activeGradRadial = false
        var activeGradAngle = 0f
        var activeGradCx = 0.5f
        var activeGradCy = 0.5f
        var activeGradR = 0.67f
        val activeGradStops = mutableListOf<GradientStop>()
        var activeClipId: String? = null
        val activeClipNodes = mutableListOf<PathShapeNode>()
        var activeClipCircle = false

        fun applyFillGradientAndClip(
            layer: DesignLayer,
            fillRefId: String?,
            clipRefId: String?,
            clipToBelow: Boolean = parser.getAttributeValue(null, "data-clip-to-below")?.equals("true", true) == true
        ): DesignLayer {
            var res = if (clipToBelow) {
                layer.copy(clipToBelow = true)
            } else {
                layer
            }
            val grad = fillRefId?.let { gradientsById[it] }
            if (grad != null && grad.stops.isNotEmpty()) {
                val sorted = grad.stops.sortedBy { it.offset }
                res = res.copy(
                    fillType = if (grad.isRadial) FillType.RADIAL_GRADIENT else FillType.LINEAR_GRADIENT,
                    fillColor = sorted.first().color,
                    fillColorEnd = sorted.last().color,
                    fillGradientAngle = grad.angle,
                    gradientCenterX = grad.cx,
                    gradientCenterY = grad.cy,
                    gradientRadiusScale = grad.radiusScale,
                    gradientStops = sorted
                )
            }
            val clip = clipRefId?.let { clipPathsById[it] }
            if (clip != null) {
                if (clip.isCircle && res.type == LayerType.IMAGE) {
                    res = res.copy(cornerRadius = min(res.width, res.height) * 0.5f)
                } else if (clip.nodes.size >= 3) {
                    val localNodes = clip.nodes.map { n ->
                        n.copy(
                            x = n.x - res.x, y = n.y - res.y,
                            cp1x = n.cp1x - res.x, cp1y = n.cp1y - res.y,
                            cp2x = n.cp2x - res.x, cp2y = n.cp2y - res.y
                        )
                    }
                    res = res.copy(
                        bezierMaskEnabled = true,
                        bezierMaskInvert = true,
                        bezierMaskNodes = localNodes
                    )
                }
            }
            return res
        }

        while (eventType != XmlPullParser.END_DOCUMENT && parsedElementCount < maxSvgElements && layers.size < maxSvgLayers) {
            when (eventType) {
                XmlPullParser.START_TAG -> {
                    parsedElementCount++
                    val tag = parser.name.lowercase().substringAfter(":")
                    val parentStyle = styleStack.last()

                    if (tag == "defs" || tag == "mask") {
                        inDefsDepth++
                        styleStack.addLast(parentStyle)
                        eventType = parser.next()
                        continue
                    }

                    if (tag == "lineargradient" || tag == "radialgradient") {
                        activeGradId = parser.getAttributeValue(null, "id")
                        activeGradRadial = (tag == "radialgradient")
                        activeGradStops.clear()
                        if (activeGradRadial) {
                            activeGradCx = (parser.getAttributeValue(null, "cx")?.removeSuffix("%")?.toFloatOrNull()?.div(100f) ?: 0.5f).coerceIn(0f, 1f)
                            activeGradCy = (parser.getAttributeValue(null, "cy")?.removeSuffix("%")?.toFloatOrNull()?.div(100f) ?: 0.5f).coerceIn(0f, 1f)
                            activeGradR = (parser.getAttributeValue(null, "r")?.removeSuffix("%")?.toFloatOrNull()?.div(100f) ?: 0.67f).coerceIn(0.15f, 1.6f)
                        } else {
                            val x1 = parser.getAttributeValue(null, "x1")?.removeSuffix("%")?.toFloatOrNull() ?: 0f
                            val y1 = parser.getAttributeValue(null, "y1")?.removeSuffix("%")?.toFloatOrNull() ?: 0f
                            val x2 = parser.getAttributeValue(null, "x2")?.removeSuffix("%")?.toFloatOrNull() ?: 100f
                            val y2 = parser.getAttributeValue(null, "y2")?.removeSuffix("%")?.toFloatOrNull() ?: 0f
                            activeGradAngle = Math.toDegrees(kotlin.math.atan2((y2 - y1).toDouble(), (x2 - x1).toDouble())).toFloat()
                        }
                        styleStack.addLast(parentStyle)
                        eventType = parser.next()
                        continue
                    }

                    if (tag == "stop" && activeGradId != null) {
                        val stStyle = parseInlineStyleMap(parser.getAttributeValue(null, "style"))
                        val rawOff = (parser.getAttributeValue(null, "offset") ?: "0").trim()
                        val off = if (rawOff.endsWith("%")) {
                            (rawOff.removeSuffix("%").toFloatOrNull() ?: 0f) / 100f
                        } else {
                            rawOff.toFloatOrNull() ?: 0f
                        }.coerceIn(0f, 1f)
                        val rawCol = parser.getAttributeValue(null, "stop-color") ?: stStyle["stop-color"] ?: "#000000"
                        val op = (parser.getAttributeValue(null, "stop-opacity") ?: stStyle["stop-opacity"])?.toFloatOrNull()?.coerceIn(0f, 1f) ?: 1f
                        val baseCol = parseSvgColor(rawCol) ?: Color.BLACK
                        val alpha = ((Color.alpha(baseCol) * op).toInt()).coerceIn(0, 255)
                        val finalCol = (alpha shl 24) or (baseCol and 0x00FFFFFF)
                        activeGradStops.add(GradientStop(offset = off, color = finalCol))
                        styleStack.addLast(parentStyle)
                        eventType = parser.next()
                        continue
                    }

                    if (tag == "clippath") {
                        activeClipId = parser.getAttributeValue(null, "id")
                        activeClipNodes.clear()
                        activeClipCircle = false
                        inDefsDepth++
                        styleStack.addLast(parentStyle)
                        eventType = parser.next()
                        continue
                    }

                    // Collect shapes inside <clipPath>
                    if (activeClipId != null) {
                        when (tag) {
                            "circle" -> {
                                activeClipCircle = true
                                val cx = (parseSvgDimension(parser.getAttributeValue(null, "cx")) ?: 0f) - vbMinX
                                val cy = (parseSvgDimension(parser.getAttributeValue(null, "cy")) ?: 0f) - vbMinY
                                val r = (parseSvgDimension(parser.getAttributeValue(null, "r")) ?: 40f).coerceAtLeast(1f)
                                val pts = List(16) { k ->
                                    val ang = k * Math.PI * 2.0 / 16.0
                                    Pair((cx + r * cos(ang)).toFloat(), (cy + r * sin(ang)).toFloat())
                                }
                                activeClipNodes.addAll(polygonNodes(pts))
                            }
                            "rect" -> {
                                val rx = (parseSvgDimension(parser.getAttributeValue(null, "x")) ?: 0f) - vbMinX
                                val ry = (parseSvgDimension(parser.getAttributeValue(null, "y")) ?: 0f) - vbMinY
                                val rw = (parseSvgDimension(parser.getAttributeValue(null, "width")) ?: 100f).coerceAtLeast(1f)
                                val rh = (parseSvgDimension(parser.getAttributeValue(null, "height")) ?: 100f).coerceAtLeast(1f)
                                activeClipNodes.addAll(polygonNodes(listOf(rx to ry, (rx + rw) to ry, (rx + rw) to (ry + rh), rx to (ry + rh))))
                            }
                            "path" -> {
                                val d = parser.getAttributeValue(null, "d") ?: ""
                                val (pNodes, _) = parseSvgPathData(d, vbMinX, vbMinY)
                                activeClipNodes.addAll(pNodes)
                            }
                            "polygon" -> {
                                val nums = extractSvgNumbers(parser.getAttributeValue(null, "points") ?: "")
                                val pts = mutableListOf<Pair<Float, Float>>()
                                var k = 0
                                while (k + 1 < nums.size) {
                                    pts.add((nums[k] - vbMinX) to (nums[k + 1] - vbMinY))
                                    k += 2
                                }
                                activeClipNodes.addAll(polygonNodes(pts))
                            }
                        }
                        styleStack.addLast(parentStyle)
                        eventType = parser.next()
                        continue
                    }

                    if (inDefsDepth > 0) {
                        styleStack.addLast(parentStyle)
                        eventType = parser.next()
                        continue
                    }

                    val inlineStyle = parseInlineStyleMap(parser.getAttributeValue(null, "style"))
                    val fillAttr = parser.getAttributeValue(null, "fill") ?: inlineStyle["fill"]
                    val strokeAttr = parser.getAttributeValue(null, "stroke") ?: inlineStyle["stroke"]
                    val strokeWAttr = parser.getAttributeValue(null, "stroke-width") ?: inlineStyle["stroke-width"]
                    val opacityAttr = parser.getAttributeValue(null, "opacity") ?: inlineStyle["opacity"]
                    val fillOpacityAttr = parser.getAttributeValue(null, "fill-opacity") ?: inlineStyle["fill-opacity"]
                    val strokeOpacityAttr = parser.getAttributeValue(null, "stroke-opacity") ?: inlineStyle["stroke-opacity"]
                    val transformAttr = parser.getAttributeValue(null, "transform")
                    val clipPathAttr = parser.getAttributeValue(null, "clip-path") ?: inlineStyle["clip-path"]
                    val fillRefId = extractUrlRefId(fillAttr)
                    val clipRefId = extractUrlRefId(clipPathAttr)

                    val parsedFillBase = when {
                        fillAttr == null -> parentStyle.fill
                        fillAttr.trim().equals("none", true) -> Color.TRANSPARENT
                        fillRefId != null -> gradientsById[fillRefId]?.stops?.firstOrNull()?.color ?: parentStyle.fill
                        else -> parseSvgColor(fillAttr) ?: parentStyle.fill
                    }
                    val parsedFill = fillOpacityAttr?.toFloatOrNull()?.coerceIn(0f, 1f)?.let { fOp ->
                        parsedFillBase?.let { c ->
                            val a = (Color.alpha(c) * fOp).toInt().coerceIn(0, 255)
                            (a shl 24) or (c and 0x00FFFFFF)
                        }
                    } ?: parsedFillBase
                    val parsedStrokeBase = when {
                        strokeAttr == null -> parentStyle.stroke
                        strokeAttr.trim().equals("none", true) -> Color.TRANSPARENT
                        else -> parseSvgColor(strokeAttr) ?: parentStyle.stroke
                    }
                    val parsedStroke = strokeOpacityAttr?.toFloatOrNull()?.coerceIn(0f, 1f)?.let { sOp ->
                        parsedStrokeBase?.let { c ->
                            val a = (Color.alpha(c) * sOp).toInt().coerceIn(0, 255)
                            (a shl 24) or (c and 0x00FFFFFF)
                        }
                    } ?: parsedStrokeBase
                    val parsedStrokeW = parseSvgDimension(strokeWAttr) ?: parentStyle.strokeWidth
                    val parsedOpacity = (opacityAttr?.toFloatOrNull() ?: 1f).coerceIn(0f, 1f) * parentStyle.opacity
                    val localTransform = parseSvgTransform(transformAttr)
                    val combinedTransform = SvgTransform(
                        tx = parentStyle.transform.tx + localTransform.tx * parentStyle.transform.sx,
                        ty = parentStyle.transform.ty + localTransform.ty * parentStyle.transform.sy,
                        sx = parentStyle.transform.sx * localTransform.sx,
                        sy = parentStyle.transform.sy * localTransform.sy,
                        rotation = parentStyle.transform.rotation + localTransform.rotation
                    )

                    val currentStyle = SvgStyleInherit(
                        fill = parsedFill,
                        stroke = parsedStroke,
                        strokeWidth = parsedStrokeW,
                        opacity = parsedOpacity,
                        transform = combinedTransform
                    )
                    styleStack.addLast(currentStyle)

                    val effectiveFill = currentStyle.fill ?: 0xFF1F2436.toInt()
                    val effectiveStroke = currentStyle.stroke ?: Color.TRANSPARENT
                    val effectiveStrokeW = if (effectiveStroke == Color.TRANSPARENT) 0f else (currentStyle.strokeWidth ?: 2f)

                    when (tag) {
                        "svg" -> {
                            val vb = parser.getAttributeValue(null, "viewBox")
                                ?: parser.getAttributeValue(null, "viewbox")
                            if (!vb.isNullOrBlank()) {
                                val parts = vb.trim().split(Regex("[\\s,]+")).mapNotNull { it.toFloatOrNull() }
                                if (parts.size >= 4) {
                                    vbMinX = parts[0]
                                    vbMinY = parts[1]
                                    docWidth = parts[2].coerceAtLeast(16f)
                                    docHeight = parts[3].coerceAtLeast(16f)
                                }
                            }
                            parseSvgDimension(parser.getAttributeValue(null, "width"))?.let {
                                if (vb.isNullOrBlank()) docWidth = it.coerceAtLeast(16f)
                            }
                            parseSvgDimension(parser.getAttributeValue(null, "height"))?.let {
                                if (vb.isNullOrBlank()) docHeight = it.coerceAtLeast(16f)
                            }
                        }

                        "image" -> {
                            val ix = ((parseSvgDimension(parser.getAttributeValue(null, "x")) ?: 0f) - vbMinX) * combinedTransform.sx + combinedTransform.tx
                            val iy = ((parseSvgDimension(parser.getAttributeValue(null, "y")) ?: 0f) - vbMinY) * combinedTransform.sy + combinedTransform.ty
                            val iw = ((parseSvgDimension(parser.getAttributeValue(null, "width")) ?: 200f) * kotlin.math.abs(combinedTransform.sx)).coerceAtLeast(8f)
                            val ih = ((parseSvgDimension(parser.getAttributeValue(null, "height")) ?: 200f) * kotlin.math.abs(combinedTransform.sy)).coerceAtLeast(8f)
                            val href = parser.getAttributeValue(null, "href")
                                ?: parser.getAttributeValue(null, "xlink:href")
                                ?: ""
                            if (href.isNotBlank()) {
                                layers.add(
                                    applyFillGradientAndClip(
                                        DesignLayer(
                                            id = UUID.randomUUID().toString(),
                                            name = parser.getAttributeValue(null, "id") ?: "SVG Image ${layers.size + 1}",
                                            type = LayerType.IMAGE,
                                            x = ix,
                                            y = iy,
                                            width = iw,
                                            height = ih,
                                            rotation = combinedTransform.rotation,
                                            opacity = currentStyle.opacity,
                                            imageAssetUri = href
                                        ),
                                        fillRefId = null,
                                        clipRefId = clipRefId
                                    )
                                )
                            }
                        }

                        "rect" -> {
                            val x = (parseSvgDimension(parser.getAttributeValue(null, "x")) ?: 0f) - vbMinX
                            val y = (parseSvgDimension(parser.getAttributeValue(null, "y")) ?: 0f) - vbMinY
                            val w = (parseSvgDimension(parser.getAttributeValue(null, "width")) ?: 100f).coerceAtLeast(1f)
                            val h = (parseSvgDimension(parser.getAttributeValue(null, "height")) ?: 100f).coerceAtLeast(1f)
                            val rx = parseSvgDimension(parser.getAttributeValue(null, "rx"))
                                ?: parseSvgDimension(parser.getAttributeValue(null, "ry")) ?: 0f
                            val layerId = parser.getAttributeValue(null, "id") ?: "SVG Rect ${layers.size + 1}"
                            layers.add(
                                applyFillGradientAndClip(
                                    DesignLayer(
                                        id = UUID.randomUUID().toString(),
                                        name = layerId,
                                        type = LayerType.RECTANGLE,
                                        x = x * combinedTransform.sx + combinedTransform.tx,
                                        y = y * combinedTransform.sy + combinedTransform.ty,
                                        width = (w * kotlin.math.abs(combinedTransform.sx)).coerceAtLeast(4f),
                                        height = (h * kotlin.math.abs(combinedTransform.sy)).coerceAtLeast(4f),
                                        rotation = combinedTransform.rotation,
                                        opacity = currentStyle.opacity,
                                        fillColor = effectiveFill,
                                        strokeColor = effectiveStroke,
                                        strokeWidth = effectiveStrokeW,
                                        cornerRadius = rx
                                    ),
                                    fillRefId,
                                    clipRefId
                                )
                            )
                        }

                        "circle" -> {
                            val cx = (parseSvgDimension(parser.getAttributeValue(null, "cx")) ?: 0f) - vbMinX
                            val cy = (parseSvgDimension(parser.getAttributeValue(null, "cy")) ?: 0f) - vbMinY
                            val r = (parseSvgDimension(parser.getAttributeValue(null, "r")) ?: 40f).coerceAtLeast(1f)
                            layers.add(
                                applyFillGradientAndClip(
                                    DesignLayer(
                                        id = UUID.randomUUID().toString(),
                                        name = parser.getAttributeValue(null, "id") ?: "SVG Circle ${layers.size + 1}",
                                        type = LayerType.CIRCLE,
                                        x = (cx - r) * combinedTransform.sx + combinedTransform.tx,
                                        y = (cy - r) * combinedTransform.sy + combinedTransform.ty,
                                        width = (r * 2f * kotlin.math.abs(combinedTransform.sx)).coerceAtLeast(4f),
                                        height = (r * 2f * kotlin.math.abs(combinedTransform.sy)).coerceAtLeast(4f),
                                        rotation = combinedTransform.rotation,
                                        opacity = currentStyle.opacity,
                                        fillColor = effectiveFill,
                                        strokeColor = effectiveStroke,
                                        strokeWidth = effectiveStrokeW
                                    ),
                                    fillRefId,
                                    clipRefId
                                )
                            )
                        }

                        "ellipse" -> {
                            val cx = (parseSvgDimension(parser.getAttributeValue(null, "cx")) ?: 0f) - vbMinX
                            val cy = (parseSvgDimension(parser.getAttributeValue(null, "cy")) ?: 0f) - vbMinY
                            val rx = (parseSvgDimension(parser.getAttributeValue(null, "rx")) ?: 50f).coerceAtLeast(1f)
                            val ry = (parseSvgDimension(parser.getAttributeValue(null, "ry")) ?: 30f).coerceAtLeast(1f)
                            layers.add(
                                applyFillGradientAndClip(
                                    DesignLayer(
                                        id = UUID.randomUUID().toString(),
                                        name = parser.getAttributeValue(null, "id") ?: "SVG Ellipse ${layers.size + 1}",
                                        type = LayerType.CIRCLE,
                                        x = (cx - rx) * combinedTransform.sx + combinedTransform.tx,
                                        y = (cy - ry) * combinedTransform.sy + combinedTransform.ty,
                                        width = (rx * 2f * kotlin.math.abs(combinedTransform.sx)).coerceAtLeast(4f),
                                        height = (ry * 2f * kotlin.math.abs(combinedTransform.sy)).coerceAtLeast(4f),
                                        rotation = combinedTransform.rotation,
                                        opacity = currentStyle.opacity,
                                        fillColor = effectiveFill,
                                        strokeColor = effectiveStroke,
                                        strokeWidth = effectiveStrokeW
                                    ),
                                    fillRefId,
                                    clipRefId
                                )
                            )
                        }

                        "polygon", "polyline" -> {
                            val ptsStr = parser.getAttributeValue(null, "points") ?: ""
                            val nums = extractSvgNumbers(ptsStr)
                            if (nums.size >= 4) {
                                val nodes = mutableListOf<PathShapeNode>()
                                var idx = 0
                                while (idx + 1 < nums.size) {
                                    val px = (nums[idx] - vbMinX) * combinedTransform.sx + combinedTransform.tx
                                    val py = (nums[idx + 1] - vbMinY) * combinedTransform.sy + combinedTransform.ty
                                    nodes.add(
                                        PathShapeNode(
                                            x = px, y = py,
                                            cp1x = px, cp1y = py,
                                            cp2x = px, cp2y = py,
                                            isSmooth = false,
                                            isMoveTo = idx == 0
                                        )
                                    )
                                    idx += 2
                                }
                                val isClosed = tag == "polygon"
                                val raw = DesignLayer(
                                    id = UUID.randomUUID().toString(),
                                    name = parser.getAttributeValue(null, "id") ?: "SVG ${tag.replaceFirstChar { it.uppercase() }} ${layers.size + 1}",
                                    type = LayerType.PATH,
                                    x = 0f,
                                    y = 0f,
                                    width = docWidth,
                                    height = docHeight,
                                    rotation = combinedTransform.rotation,
                                    opacity = currentStyle.opacity,
                                    fillColor = if (isClosed) effectiveFill else Color.TRANSPARENT,
                                    strokeColor = if (!isClosed && effectiveStroke == Color.TRANSPARENT) effectiveFill else effectiveStroke,
                                    strokeWidth = if (!isClosed && effectiveStrokeW <= 0f) 3f else effectiveStrokeW,
                                    pathNodes = nodes,
                                    pathClosed = isClosed
                                )
                                layers.add(normalizePathLayer(raw))
                            }
                        }

                        "line" -> {
                            val x1 = ((parseSvgDimension(parser.getAttributeValue(null, "x1")) ?: 0f) - vbMinX) * combinedTransform.sx + combinedTransform.tx
                            val y1 = ((parseSvgDimension(parser.getAttributeValue(null, "y1")) ?: 0f) - vbMinY) * combinedTransform.sy + combinedTransform.ty
                            val x2 = ((parseSvgDimension(parser.getAttributeValue(null, "x2")) ?: 100f) - vbMinX) * combinedTransform.sx + combinedTransform.tx
                            val y2 = ((parseSvgDimension(parser.getAttributeValue(null, "y2")) ?: 0f) - vbMinY) * combinedTransform.sy + combinedTransform.ty
                            val nodes = listOf(
                                PathShapeNode(x1, y1, x1, y1, x1, y1, isSmooth = false, isMoveTo = true),
                                PathShapeNode(x2, y2, x2, y2, x2, y2, isSmooth = false)
                            )
                            val raw = DesignLayer(
                                id = UUID.randomUUID().toString(),
                                name = parser.getAttributeValue(null, "id") ?: "SVG Line ${layers.size + 1}",
                                type = LayerType.PATH,
                                x = 0f,
                                y = 0f,
                                width = docWidth,
                                height = docHeight,
                                opacity = currentStyle.opacity,
                                fillColor = Color.TRANSPARENT,
                                strokeColor = if (effectiveStroke != Color.TRANSPARENT) effectiveStroke else effectiveFill,
                                strokeWidth = effectiveStrokeW.coerceAtLeast(2f),
                                pathNodes = nodes,
                                pathClosed = false
                            )
                            layers.add(normalizePathLayer(raw))
                        }

                        "path" -> {
                            val d = parser.getAttributeValue(null, "d") ?: ""
                            val (nodes, closed) = parseSvgPathData(
                                d = d,
                                vbMinX = vbMinX,
                                vbMinY = vbMinY,
                                sx = combinedTransform.sx,
                                sy = combinedTransform.sy,
                                tx = combinedTransform.tx,
                                ty = combinedTransform.ty
                            )
                            if (nodes.size >= 2) {
                                val raw = DesignLayer(
                                    id = UUID.randomUUID().toString(),
                                    name = parser.getAttributeValue(null, "id") ?: "SVG Path ${layers.size + 1}",
                                    type = LayerType.PATH,
                                    x = 0f,
                                    y = 0f,
                                    width = docWidth,
                                    height = docHeight,
                                    rotation = combinedTransform.rotation,
                                    opacity = currentStyle.opacity,
                                    fillColor = if (closed) effectiveFill else (currentStyle.fill ?: Color.TRANSPARENT),
                                    strokeColor = if (!closed && effectiveStroke == Color.TRANSPARENT) effectiveFill else effectiveStroke,
                                    strokeWidth = if (!closed && effectiveStrokeW <= 0f) 3f else effectiveStrokeW,
                                    pathNodes = nodes,
                                    pathClosed = closed
                                )
                                layers.add(applyFillGradientAndClip(normalizePathLayer(raw), fillRefId, clipRefId))
                            }
                        }

                        "text" -> {
                            val tx = ((parseSvgDimension(parser.getAttributeValue(null, "x")) ?: 0f) - vbMinX) * combinedTransform.sx + combinedTransform.tx
                            val ty = ((parseSvgDimension(parser.getAttributeValue(null, "y")) ?: 40f) - vbMinY) * combinedTransform.sy + combinedTransform.ty
                            val fontSize = (parseSvgDimension(
                                parser.getAttributeValue(null, "font-size") ?: inlineStyle["font-size"]
                            ) ?: 36f).coerceIn(8f, 200f)
                            val anchor = parser.getAttributeValue(null, "text-anchor") ?: inlineStyle["text-anchor"]
                            val align = when (anchor?.lowercase()) {
                                "middle" -> TextAlignment.CENTER
                                "end" -> TextAlignment.RIGHT
                                else -> TextAlignment.LEFT
                            }
                            val weight = parser.getAttributeValue(null, "font-weight") ?: inlineStyle["font-weight"]
                            val fontStyle = parser.getAttributeValue(null, "font-style") ?: inlineStyle["font-style"]
                            pendingTextLayer = DesignLayer(
                                id = UUID.randomUUID().toString(),
                                name = parser.getAttributeValue(null, "id") ?: "SVG Text ${layers.size + 1}",
                                type = LayerType.TEXT,
                                x = tx,
                                y = (ty - fontSize).coerceAtLeast(0f),
                                width = (fontSize * 8f).coerceAtLeast(120f),
                                height = (fontSize * 1.6f).coerceAtLeast(44f),
                                rotation = combinedTransform.rotation,
                                opacity = currentStyle.opacity,
                                fillColor = effectiveFill,
                                strokeColor = effectiveStroke,
                                strokeWidth = effectiveStrokeW,
                                text = "",
                                textSize = fontSize,
                                textAlignment = align,
                                isBold = weight?.contains("bold", true) == true || (weight?.toIntOrNull() ?: 400) >= 600,
                                isItalic = fontStyle?.contains("italic", true) == true
                            )
                        }
                    }
                }

                XmlPullParser.TEXT -> {
                    val content = parser.text?.trim()
                    val currentText = pendingTextLayer
                    if (!content.isNullOrEmpty() && currentText != null) {
                        val existing = currentText.text
                        val merged = if (existing.isEmpty()) content else "$existing\n$content"
                        pendingTextLayer = currentText.copy(
                            text = merged,
                            width = max(currentText.width, merged.lines().maxOf { it.length } * currentText.textSize * 0.65f),
                            height = max(currentText.height, merged.lines().size * currentText.textSize * 1.4f)
                        )
                    }
                }

                XmlPullParser.END_TAG -> {
                    val tag = parser.name.lowercase().substringAfter(":")
                    val gradId = activeGradId
                    val clipId = activeClipId
                    val textLayer = pendingTextLayer
                    if (tag == "defs" || tag == "mask") {
                        inDefsDepth = (inDefsDepth - 1).coerceAtLeast(0)
                    } else if ((tag == "lineargradient" || tag == "radialgradient") && gradId != null) {
                        gradientsById[gradId] = SvgParsedGradient(
                            isRadial = activeGradRadial,
                            angle = activeGradAngle,
                            cx = activeGradCx,
                            cy = activeGradCy,
                            radiusScale = activeGradR,
                            stops = activeGradStops.toList()
                        )
                        activeGradId = null
                    } else if (tag == "clippath" && clipId != null) {
                        clipPathsById[clipId] = SvgParsedClip(
                            nodes = activeClipNodes.toList(),
                            isCircle = activeClipCircle
                        )
                        activeClipId = null
                        inDefsDepth = (inDefsDepth - 1).coerceAtLeast(0)
                    } else if (tag == "text" && textLayer != null) {
                        if (textLayer.text.isNotBlank()) {
                            layers.add(textLayer)
                        }
                        pendingTextLayer = null
                    }
                    if (styleStack.size > 1) {
                        styleStack.removeLast()
                    }
                }
            }
            eventType = parser.next()
        }
    } catch (e: Exception) {
        e.printStackTrace()
    }

    return SvgImportResult(width = docWidth, height = docHeight, layers = layers)
}

private fun parseInlineStyleMap(style: String?): Map<String, String> {
    if (style.isNullOrBlank()) return emptyMap()
    val map = mutableMapOf<String, String>()
    style.split(";").forEach { entry ->
        val parts = entry.split(":")
        if (parts.size == 2) {
            map[parts[0].trim().lowercase()] = parts[1].trim()
        }
    }
    return map
}

private fun parseSvgDimension(raw: String?): Float? {
    if (raw.isNullOrBlank()) return null
    val cleaned = raw.trim()
        .removeSuffix("px")
        .removeSuffix("pt")
        .removeSuffix("dp")
        .trim()
    return cleaned.toFloatOrNull()
}

private fun parseSvgColor(raw: String): Int? {
    val trimmed = raw.trim()
    if (trimmed.equals("none", true) || trimmed.equals("transparent", true)) return Color.TRANSPARENT
    if (trimmed.startsWith("url(", true)) return null
    if (trimmed.startsWith("#")) {
        return try {
            if (trimmed.length == 4) {
                val r = trimmed[1]
                val g = trimmed[2]
                val b = trimmed[3]
                Color.parseColor("#$r$r$g$g$b$b")
            } else {
                Color.parseColor(trimmed)
            }
        } catch (_: Exception) {
            null
        }
    }
    if (trimmed.startsWith("rgba(", true) && trimmed.endsWith(")")) {
        val nums = extractSvgNumbers(trimmed.substring(5, trimmed.length - 1))
        if (nums.size >= 4) {
            val a = if (nums[3] <= 1f) (nums[3] * 255f).toInt() else nums[3].toInt()
            return Color.argb(
                a.coerceIn(0, 255),
                nums[0].toInt().coerceIn(0, 255),
                nums[1].toInt().coerceIn(0, 255),
                nums[2].toInt().coerceIn(0, 255)
            )
        }
    }
    if (trimmed.startsWith("rgb(", true) && trimmed.endsWith(")")) {
        val nums = extractSvgNumbers(trimmed.substring(4, trimmed.length - 1))
        if (nums.size >= 3) {
            return Color.rgb(
                nums[0].toInt().coerceIn(0, 255),
                nums[1].toInt().coerceIn(0, 255),
                nums[2].toInt().coerceIn(0, 255)
            )
        }
    }
    return when (trimmed.lowercase()) {
        "black" -> Color.BLACK
        "white" -> Color.WHITE
        "red" -> Color.RED
        "green" -> 0xFF008000.toInt()
        "blue" -> Color.BLUE
        "yellow" -> Color.YELLOW
        "cyan", "aqua" -> Color.CYAN
        "magenta", "fuchsia" -> Color.MAGENTA
        "gray", "grey" -> Color.GRAY
        "orange" -> 0xFFFF9800.toInt()
        "purple" -> 0xFF800080.toInt()
        "pink" -> 0xFFE91E63.toInt()
        else -> try {
            Color.parseColor(trimmed)
        } catch (_: Exception) {
            null
        }
    }
}

private fun parseSvgTransform(raw: String?): SvgTransform {
    if (raw.isNullOrBlank()) return SvgTransform()
    val composed = android.graphics.Matrix()
    val stepMat = android.graphics.Matrix()
    val regex = Regex("(translate|scale|rotate|skewx|skewy|matrix)\\(([^)]*)\\)", RegexOption.IGNORE_CASE)
    regex.findAll(raw).forEach { match ->
        val fn = match.groupValues[1].lowercase()
        val nums = extractSvgNumbers(match.groupValues[2])
        stepMat.reset()
        when (fn) {
            "translate" -> {
                stepMat.setTranslate(nums.getOrElse(0) { 0f }, nums.getOrElse(1) { 0f })
            }
            "scale" -> {
                val x = nums.getOrElse(0) { 1f }
                val y = nums.getOrElse(1) { x }
                stepMat.setScale(x, y)
            }
            "rotate" -> {
                val angle = nums.getOrElse(0) { 0f }
                if (nums.size >= 3) {
                    stepMat.setRotate(angle, nums[1], nums[2])
                } else {
                    stepMat.setRotate(angle)
                }
            }
            "skewx" -> {
                val deg = nums.getOrElse(0) { 0f }
                stepMat.setSkew(kotlin.math.tan(Math.toRadians(deg.toDouble())).toFloat(), 0f)
            }
            "skewy" -> {
                val deg = nums.getOrElse(0) { 0f }
                stepMat.setSkew(0f, kotlin.math.tan(Math.toRadians(deg.toDouble())).toFloat())
            }
            "matrix" -> {
                if (nums.size >= 6) {
                    stepMat.setValues(
                        floatArrayOf(
                            nums[0], nums[2], nums[4],
                            nums[1], nums[3], nums[5],
                            0f, 0f, 1f
                        )
                    )
                }
            }
        }
        composed.preConcat(stepMat)
    }
    val v = FloatArray(9)
    composed.getValues(v)
    val a = v[android.graphics.Matrix.MSCALE_X]
    val c = v[android.graphics.Matrix.MSKEW_X]
    val tx = v[android.graphics.Matrix.MTRANS_X]
    val b = v[android.graphics.Matrix.MSKEW_Y]
    val d = v[android.graphics.Matrix.MSCALE_Y]
    val ty = v[android.graphics.Matrix.MTRANS_Y]
    val det = a * d - b * c
    val sx = kotlin.math.hypot(a.toDouble(), b.toDouble()).toFloat().coerceAtLeast(1e-4f)
    val sy = (kotlin.math.hypot(c.toDouble(), d.toDouble()).toFloat().coerceAtLeast(1e-4f)) * if (det < 0f) -1f else 1f
    val rot = Math.toDegrees(kotlin.math.atan2(b.toDouble(), a.toDouble())).toFloat()
    return SvgTransform(tx, ty, sx, sy, rot)
}

private fun extractSvgNumbers(text: String): List<Float> {
    val regex = Regex("[-+]?(?:\\d+\\.\\d*|\\.\\d+|\\d+)(?:[eE][-+]?\\d+)?")
    return regex.findAll(text).mapNotNull { it.value.toFloatOrNull() }.toList()
}

/**
 * Parses SVG path `d` commands (M/m, L/l, H/h, V/v, C/c, Q/q, S/s, Z/z) into editable PathShapeNodes.
 */
internal fun parseSvgPathData(
    d: String,
    vbMinX: Float = 0f,
    vbMinY: Float = 0f,
    sx: Float = 1f,
    sy: Float = 1f,
    tx: Float = 0f,
    ty: Float = 0f
): Pair<List<PathShapeNode>, Boolean> {
    val tokens = Regex("[MmLlHhVvCcSsQqTtAaZz]|[-+]?(?:\\d+\\.\\d*|\\.\\d+|\\d+)(?:[eE][-+]?\\d+)?")
        .findAll(d)
        .map { it.value }
        .toList()

    val nodes = mutableListOf<PathShapeNode>()
    var closed = false
    var i = 0
    var cmd = ' '
    var curX = 0f
    var curY = 0f
    var startX = 0f
    var startY = 0f

    fun mapX(x: Float) = (x - vbMinX) * sx + tx
    fun mapY(y: Float) = (y - vbMinY) * sy + ty
    fun nextFloat(): Float? = if (i < tokens.size) tokens[i].toFloatOrNull()?.also { i++ } else null

    while (i < tokens.size) {
        val tok = tokens[i]
        if (tok.length == 1 && tok[0].isLetter()) {
            cmd = tok[0]
            i++
            if (cmd == 'Z' || cmd == 'z') {
                closed = true
                curX = startX
                curY = startY
                continue
            }
        }
        when (cmd) {
            'M', 'm' -> {
                val x = nextFloat() ?: break
                val y = nextFloat() ?: break
                curX = if (cmd == 'm') curX + x else x
                curY = if (cmd == 'm') curY + y else y
                startX = curX
                startY = curY
                val mx = mapX(curX)
                val my = mapY(curY)
                nodes.add(PathShapeNode(mx, my, mx, my, mx, my, isSmooth = false, isMoveTo = true))
                cmd = if (cmd == 'm') 'l' else 'L'
            }
            'L', 'l' -> {
                val x = nextFloat() ?: break
                val y = nextFloat() ?: break
                curX = if (cmd == 'l') curX + x else x
                curY = if (cmd == 'l') curY + y else y
                val mx = mapX(curX)
                val my = mapY(curY)
                nodes.add(PathShapeNode(mx, my, mx, my, mx, my, isSmooth = false))
            }
            'H', 'h' -> {
                val x = nextFloat() ?: break
                curX = if (cmd == 'h') curX + x else x
                val mx = mapX(curX)
                val my = mapY(curY)
                nodes.add(PathShapeNode(mx, my, mx, my, mx, my, isSmooth = false))
            }
            'V', 'v' -> {
                val y = nextFloat() ?: break
                curY = if (cmd == 'v') curY + y else y
                val mx = mapX(curX)
                val my = mapY(curY)
                nodes.add(PathShapeNode(mx, my, mx, my, mx, my, isSmooth = false))
            }
            'C', 'c' -> {
                val x1 = nextFloat() ?: break
                val y1 = nextFloat() ?: break
                val x2 = nextFloat() ?: break
                val y2 = nextFloat() ?: break
                val x = nextFloat() ?: break
                val y = nextFloat() ?: break
                val absX1 = if (cmd == 'c') curX + x1 else x1
                val absY1 = if (cmd == 'c') curY + y1 else y1
                val absX2 = if (cmd == 'c') curX + x2 else x2
                val absY2 = if (cmd == 'c') curY + y2 else y2
                curX = if (cmd == 'c') curX + x else x
                curY = if (cmd == 'c') curY + y else y

                if (nodes.isNotEmpty()) {
                    val last = nodes.last()
                    nodes[nodes.lastIndex] = last.copy(cp2x = mapX(absX1), cp2y = mapY(absY1), isSmooth = true)
                }
                val mx = mapX(curX)
                val my = mapY(curY)
                nodes.add(PathShapeNode(mx, my, mapX(absX2), mapY(absY2), mx, my, isSmooth = true))
            }
            'Q', 'q' -> {
                val qx = nextFloat() ?: break
                val qy = nextFloat() ?: break
                val x = nextFloat() ?: break
                val y = nextFloat() ?: break
                val absQx = if (cmd == 'q') curX + qx else qx
                val absQy = if (cmd == 'q') curY + qy else qy
                val endX = if (cmd == 'q') curX + x else x
                val endY = if (cmd == 'q') curY + y else y
                // Elevate quadratic Bezier to exact cubic control points
                val c1x = curX + (2f / 3f) * (absQx - curX)
                val c1y = curY + (2f / 3f) * (absQy - curY)
                val c2x = endX + (2f / 3f) * (absQx - endX)
                val c2y = endY + (2f / 3f) * (absQy - endY)
                curX = endX
                curY = endY
                if (nodes.isNotEmpty()) {
                    val last = nodes.last()
                    nodes[nodes.lastIndex] = last.copy(cp2x = mapX(c1x), cp2y = mapY(c1y), isSmooth = true)
                }
                val mx = mapX(curX)
                val my = mapY(curY)
                nodes.add(PathShapeNode(mx, my, mapX(c2x), mapY(c2y), mx, my, isSmooth = true))
            }
            'S', 's' -> {
                val x2 = nextFloat() ?: break
                val y2 = nextFloat() ?: break
                val x = nextFloat() ?: break
                val y = nextFloat() ?: break
                val absX2 = if (cmd == 's') curX + x2 else x2
                val absY2 = if (cmd == 's') curY + y2 else y2
                curX = if (cmd == 's') curX + x else x
                curY = if (cmd == 's') curY + y else y
                if (nodes.isNotEmpty()) {
                    val last = nodes.last()
                    val refX = 2f * last.x - last.cp1x
                    val refY = 2f * last.y - last.cp1y
                    nodes[nodes.lastIndex] = last.copy(cp2x = refX, cp2y = refY, isSmooth = true)
                }
                val mx = mapX(curX)
                val my = mapY(curY)
                nodes.add(PathShapeNode(mx, my, mapX(absX2), mapY(absY2), mx, my, isSmooth = true))
            }
            'A', 'a' -> {
                val rxRaw = nextFloat() ?: break
                val ryRaw = nextFloat() ?: break
                val xAxisRot = nextFloat() ?: break
                val largeArcFlag = (nextFloat() ?: break) != 0f
                val sweepFlag = (nextFloat() ?: break) != 0f
                val xRaw = nextFloat() ?: break
                val yRaw = nextFloat() ?: break
                val endX = if (cmd == 'a') curX + xRaw else xRaw
                val endY = if (cmd == 'a') curY + yRaw else yRaw
                val cubicSegs = svgArcToCubicBeziers(curX, curY, rxRaw, ryRaw, xAxisRot, largeArcFlag, sweepFlag, endX, endY)
                if (cubicSegs.isEmpty()) {
                    val mx = mapX(endX)
                    val my = mapY(endY)
                    nodes.add(PathShapeNode(mx, my, mx, my, mx, my, isSmooth = false))
                } else {
                    for (seg in cubicSegs) {
                        if (nodes.isNotEmpty()) {
                            val last = nodes.last()
                            nodes[nodes.lastIndex] = last.copy(cp2x = mapX(seg[0]), cp2y = mapY(seg[1]), isSmooth = true)
                        }
                        val ex = mapX(seg[4])
                        val ey = mapY(seg[5])
                        nodes.add(PathShapeNode(ex, ey, mapX(seg[2]), mapY(seg[3]), ex, ey, isSmooth = true))
                    }
                }
                curX = endX
                curY = endY
            }
            else -> i++
        }
    }
    return Pair(nodes, closed)
}

/**
 * Converts an SVG elliptical arc (W3C SVG F.6.5/F.6.6) into 1..4 cubic Bezier segments
 * `[c1x, c1y, c2x, c2y, ex, ey]`.
 */
private fun svgArcToCubicBeziers(
    x1: Float, y1: Float,
    rxIn: Float, ryIn: Float,
    phiDeg: Float,
    largeArc: Boolean,
    sweep: Boolean,
    x2: Float, y2: Float
): List<FloatArray> {
    var rx = kotlin.math.abs(rxIn).toDouble()
    var ry = kotlin.math.abs(ryIn).toDouble()
    if (rx < 1e-4 || ry < 1e-4 || (kotlin.math.abs(x1 - x2) < 1e-4f && kotlin.math.abs(y1 - y2) < 1e-4f)) {
        return emptyList()
    }
    val phi = Math.toRadians(phiDeg.toDouble())
    val cosPhi = cos(phi)
    val sinPhi = sin(phi)
    val dx2 = (x1 - x2) / 2.0
    val dy2 = (y1 - y2) / 2.0
    val x1p = cosPhi * dx2 + sinPhi * dy2
    val y1p = -sinPhi * dx2 + cosPhi * dy2

    val rxSq = rx * rx
    val rySq = ry * ry
    val x1pSq = x1p * x1p
    val y1pSq = y1p * y1p

    val lambda = x1pSq / rxSq + y1pSq / rySq
    if (lambda > 1.0) {
        val s = kotlin.math.sqrt(lambda)
        rx *= s
        ry *= s
    }

    val rx2 = rx * rx
    val ry2 = ry * ry
    val num = (rx2 * ry2 - rx2 * y1pSq - ry2 * x1pSq).coerceAtLeast(0.0)
    val den = (rx2 * y1pSq + ry2 * x1pSq).coerceAtLeast(1e-9)
    val coef = (if (largeArc == sweep) -1.0 else 1.0) * kotlin.math.sqrt(num / den)
    val cxp = coef * (rx * y1p / ry)
    val cyp = coef * (-ry * x1p / rx)

    val cx = cosPhi * cxp - sinPhi * cyp + (x1 + x2) / 2.0
    val cy = sinPhi * cxp + cosPhi * cyp + (y1 + y2) / 2.0

    fun vecAngle(ux: Double, uy: Double, vx: Double, vy: Double): Double {
        val dot = ux * vx + uy * vy
        val len = kotlin.math.sqrt((ux * ux + uy * uy) * (vx * vx + vy * vy)).coerceAtLeast(1e-9)
        var ang = kotlin.math.acos((dot / len).coerceIn(-1.0, 1.0))
        if (ux * vy - uy * vx < 0) ang = -ang
        return ang
    }

    val theta1 = vecAngle(1.0, 0.0, (x1p - cxp) / rx, (y1p - cyp) / ry)
    var dTheta = vecAngle((x1p - cxp) / rx, (y1p - cyp) / ry, (-x1p - cxp) / rx, (-y1p - cyp) / ry)
    if (!sweep && dTheta > 0) dTheta -= 2.0 * Math.PI
    if (sweep && dTheta < 0) dTheta += 2.0 * Math.PI

    val segCount = kotlin.math.ceil(kotlin.math.abs(dTheta) / (Math.PI / 2.0)).toInt().coerceIn(1, 8)
    val delta = dTheta / segCount
    val alpha = (4.0 / 3.0) * kotlin.math.tan(delta / 4.0)

    val out = mutableListOf<FloatArray>()
    var t1 = theta1
    for (k in 0 until segCount) {
        val t2 = t1 + delta
        val cos1 = cos(t1); val sin1 = sin(t1)
        val cos2 = cos(t2); val sin2 = sin(t2)

        val p1x = cos1 - alpha * sin1
        val p1y = sin1 + alpha * cos1
        val p2x = cos2 + alpha * sin2
        val p2y = sin2 - alpha * cos2

        fun mapPt(ux: Double, uy: Double): Pair<Float, Float> {
            val px = cx + cosPhi * (rx * ux) - sinPhi * (ry * uy)
            val py = cy + sinPhi * (rx * ux) + cosPhi * (ry * uy)
            return Pair(px.toFloat(), py.toFloat())
        }
        val c1 = mapPt(p1x, p1y)
        val c2 = mapPt(p2x, p2y)
        val ep = mapPt(cos2, sin2)
        out.add(floatArrayOf(c1.first, c1.second, c2.first, c2.second, ep.first, ep.second))
        t1 = t2
    }
    return out
}

/**
 * Helper to create a clean polygon-based PATH node list for stickers and vector stamps.
 */
internal fun polygonNodes(points: List<Pair<Float, Float>>): List<PathShapeNode> {
    return points.mapIndexed { idx, (px, py) ->
        PathShapeNode(
            x = px, y = py,
            cp1x = px, cp1y = py,
            cp2x = px, cp2y = py,
            isSmooth = false,
            isMoveTo = idx == 0
        )
    }
}

internal fun radialStarNodes(
    cx: Float,
    cy: Float,
    outerR: Float,
    innerR: Float,
    points: Int
): List<PathShapeNode> {
    val coords = mutableListOf<Pair<Float, Float>>()
    val total = points * 2
    for (i in 0 until total) {
        val angle = (i * Math.PI / points) - Math.PI / 2.0
        val r = if (i % 2 == 0) outerR else innerR
        coords.add((cx + r * cos(angle)).toFloat() to (cy + r * sin(angle)).toFloat())
    }
    return polygonNodes(coords)
}
