package com.example.ui.canvas

import android.graphics.Color
import android.graphics.ColorMatrixColorFilter
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Immutable
import com.example.data.model.CreativeFilterType
import com.example.data.model.DesignLayer
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.sin

/**
 * Multi-Vendor Mobile GPU Hardware Classification & Shader Pipeline for:
 * - Qualcomm Adreno (FlexRender hybrid tile/direct architecture, 32x32 tile alignment)
 * - ARM Mali & Immortalis (Tile-Based Transaction Elimination & AFBC, 16x16 tile alignment)
 * - Samsung Xclipse (AMD RDNA mobile architecture, 32x32 wave/tile alignment)
 * - Imagination PowerVR (Tile-Based Deferred Rendering TBDR, 32x32 tile alignment)
 * - Desktop / VirGL / Emulator OpenGL ES & Vulkan pipelines
 */
enum class GpuVendorArchitecture(
    val displayName: String,
    val pipelineStrategy: String,
    val tileSizePx: Int
) {
    QUALCOMM_ADRENO(
        displayName = "Qualcomm Adreno GPU",
        pipelineStrategy = "FlexRender GMEM Tile + Direct Mode (32×32 Tile Scissor)",
        tileSizePx = 32
    ),
    ARM_MALI_IMMORTALIS(
        displayName = "ARM Mali / Immortalis GPU",
        pipelineStrategy = "Tile-Based Transaction Elimination + AFBC (16×16 Tile CRC)",
        tileSizePx = 16
    ),
    SAMSUNG_XCLIPSE(
        displayName = "Samsung Xclipse (RDNA) GPU",
        pipelineStrategy = "Mobile RDNA Wave32 Fragment Pipeline (32×32 Tile Scissor)",
        tileSizePx = 32
    ),
    POWERVR_TBDR(
        displayName = "Imagination PowerVR GPU",
        pipelineStrategy = "Tile-Based Deferred Rendering (TBDR Hidden Surface Removal)",
        tileSizePx = 32
    ),
    GENERIC_HARDWARE_GPU(
        displayName = "Hardware OpenGL ES / Vulkan GPU",
        pipelineStrategy = "Hardware RenderNode DisplayList + Tile-Aligned FBO Caching",
        tileSizePx = 32
    );

    val preferredTileAlignmentPx: Int get() = tileSizePx
}

@Immutable
data class GpuHardwareProfile(
    val architecture: GpuVendorArchitecture,
    val rendererName: String,
    val socDescription: String,
    val apiTierLabel: String,
    val supportsAgslRuntimeShader: Boolean,
    val supportsHardwareRenderEffect: Boolean,
    val supportsHardwareRenderNode: Boolean,
    val tileSizePx: Int,
    val maxRenderNodeCacheSize: Int
)

object GpuHardwareAccelerator {

    @Volatile
    private var cachedGlRenderer: String? = null

    @Volatile
    private var cachedProfile: GpuHardwareProfile? = null

    /**
     * Records the OpenGL ES / HWUI renderer string if queried on a GL thread, or falls back to
     * Android 12+ `Build.SOC_MANUFACTURER` / `Build.SOC_MODEL` / `Build.HARDWARE` inspection.
     */
    fun detectHardwareProfile(): GpuHardwareProfile {
        cachedProfile?.let { return it }

        val glRenderer = cachedGlRenderer?.takeIf { it.isNotBlank() }

        val socManufacturer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MANUFACTURER ?: ""
        } else ""
        val socModel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            Build.SOC_MODEL ?: ""
        } else ""
        val hardware = Build.HARDWARE ?: ""
        val board = Build.BOARD ?: ""

        val combinedProbe = "$glRenderer $socManufacturer $socModel $hardware $board".lowercase()
        val arch = classifyVendorArchitecture(combinedProbe)

        val rendererLabel = when {
            !glRenderer.isNullOrBlank() -> glRenderer
            socManufacturer.isNotBlank() || socModel.isNotBlank() ->
                "${socManufacturer.trim()} ${socModel.trim()} (${arch.displayName})".trim()
            else -> "${arch.displayName} (${hardware.ifBlank { "SoC" }})"
        }

        val socDesc = buildString {
            if (socManufacturer.isNotBlank()) append(socManufacturer).append(" ")
            if (socModel.isNotBlank() && socModel != "unknown") append(socModel).append(" • ")
            append("SDK ").append(Build.VERSION.SDK_INT)
        }.trim()

        val hasAgsl = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
        val hasRenderEffect = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
        val hasRenderNode = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

        val apiTier = when {
            hasAgsl -> "AGSL RuntimeShader + RenderEffect + RenderNode (API 33+)"
            hasRenderEffect -> "Hardware RenderEffect Chain + RenderNode (API 31+)"
            hasRenderNode -> "Hardware RenderNode DisplayList Cache (API 29+)"
            else -> "Hardware Canvas Layer Cache"
        }

        val profile = GpuHardwareProfile(
            architecture = arch,
            rendererName = rendererLabel,
            socDescription = socDesc,
            apiTierLabel = apiTier,
            supportsAgslRuntimeShader = hasAgsl,
            supportsHardwareRenderEffect = hasRenderEffect,
            supportsHardwareRenderNode = hasRenderNode,
            tileSizePx = arch.tileSizePx,
            maxRenderNodeCacheSize = if (hasRenderEffect) 96 else 64
        )
        cachedProfile = profile
        return profile
    }

    fun classifyVendorArchitecture(probeString: String): GpuVendorArchitecture {
        val s = probeString.lowercase()
        return when {
            s.contains("adreno") || s.contains("qualcomm") || s.contains("qcom") || s.contains("snapdragon") || s.contains("sm8") || s.contains("sm7") ->
                GpuVendorArchitecture.QUALCOMM_ADRENO
            s.contains("mali") || s.contains("immortalis") || s.contains("arm") || s.contains("mediatek") || s.contains("mt6") || s.contains("dimensity") || s.contains("tensor") || s.contains("helio") ->
                GpuVendorArchitecture.ARM_MALI_IMMORTALIS
            s.contains("xclipse") || s.contains("s5e99") ->
                GpuVendorArchitecture.SAMSUNG_XCLIPSE
            s.contains("powervr") || s.contains("rogue") || s.contains("img") ->
                GpuVendorArchitecture.POWERVR_TBDR
            else -> GpuVendorArchitecture.GENERIC_HARDWARE_GPU
        }
    }

    fun classifyVendorArchitecture(
        vendor: String,
        renderer: String,
        soc: String = ""
    ): GpuVendorArchitecture = classifyVendorArchitecture("$vendor $renderer $soc")

    /**
     * Aligns an offscreen `saveLayer` or `RenderNode` bounding box to the GPU's native tile grid
     * (16x16 on ARM Mali for Transaction Elimination CRC match; 32x32 on Qualcomm Adreno for FlexRender GMEM tiles).
     */
    fun alignBoundsToGpuTileGrid(
        bounds: RectF,
        tileSizePx: Int = detectHardwareProfile().tileSizePx
    ): RectF = alignBoundsToGpuTileGrid(bounds.left, bounds.top, bounds.right, bounds.bottom, tileSizePx)

    fun alignBoundsToGpuTileGrid(
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
        tileSizePx: Int = detectHardwareProfile().tileSizePx
    ): RectF {
        val tile = tileSizePx.coerceIn(8, 64).toFloat()
        val alignedL = floor(left / tile) * tile
        val alignedT = floor(top / tile) * tile
        val alignedR = ceil(max(right, alignedL + tile) / tile) * tile
        val alignedB = ceil(max(bottom, alignedT + tile) / tile) * tile
        return RectF(alignedL, alignedT, alignedR, alignedB)
    }

    /**
     * Checks whether a layer's active creative filter can be executed 100% on the GPU fragment unit
     * via Android 13+ AGSL `RuntimeShader` + `RenderEffect`, bypassing CPU `getPixels`/`setPixels` allocation.
     */
    fun canAccelerateCreativeFilterOnGpu(
        layer: DesignLayer,
        gpuShadersEnabled: Boolean
    ): Boolean {
        if (!gpuShadersEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        // Only bypass CPU pixel pass if no CPU-only operations (Chroma Key flood-fill or Tone Curves LUT) are active
        if (layer.eraseColorEnabled || ColorGradingEngine.hasActiveToneCurves(layer)) return false
        return when (layer.creativeFilterType) {
            CreativeFilterType.CHROMATIC_ABERRATION,
            CreativeFilterType.PIXELATE,
            CreativeFilterType.HALFTONE,
            CreativeFilterType.DUOTONE,
            CreativeFilterType.POSTERIZE,
            CreativeFilterType.THRESHOLD -> true
            else -> false
        }
    }

    /**
     * Checks whether ALL active pixel-level effects on [layer] (Gaussian Blur, Levels Gamma,
     * Shadows/Midtones/Highlights Color Balance, Creative Filters except Voronoi Crystallize,
     * Sharpen, Motion Blur, Radial Blur, and Film Grain) can execute 100% on the GPU via
     * chained Android 12+ RenderEffect / Android 13+ AGSL RuntimeShaders with zero temporary Bitmap RAM.
     */
    fun canAccelerateLayerEffectsOnGpu(
        layer: DesignLayer,
        gpuShadersEnabled: Boolean
    ): Boolean {
        if (!gpuShadersEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return false
        if (layer.eraseColorEnabled || ColorGradingEngine.hasActiveToneCurves(layer)) return false
        if (layer.creativeFilterType == CreativeFilterType.CRYSTALLIZE) return false

        val hasBlur = layer.gaussianBlurRadius > 0.5f
        val hasGamma = kotlin.math.abs(layer.levelsGamma - 1f) > 0.02f
        val hasColorBalance = ColorGradingEngine.hasActiveColorBalance(layer)
        val hasExtraFx = ColorGradingEngine.hasExtraPhotoFilters(layer)
        val hasAgslCreative = when (layer.creativeFilterType) {
            CreativeFilterType.CHROMATIC_ABERRATION,
            CreativeFilterType.PIXELATE,
            CreativeFilterType.HALFTONE,
            CreativeFilterType.DUOTONE,
            CreativeFilterType.POSTERIZE,
            CreativeFilterType.THRESHOLD -> true
            else -> false
        }
        val needsAgsl = hasGamma || hasColorBalance || hasExtraFx || hasAgslCreative
        if (needsAgsl && Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return false
        return hasBlur || needsAgsl
    }

    /**
     * Builds a combined hardware `RenderEffect` for Android 12+ (API 31+) and Android 13+ (API 33+ AGSL RuntimeShader)
     * chaining Gaussian Blur, Levels Gamma + Color Balance, Creative Filters, Sharpen, Motion Blur,
     * Radial Blur, and Film Grain directly on the layer's `RenderNode`.
     */
    fun buildHardwareRenderEffectForLayer(
        layer: DesignLayer,
        gpuShadersEnabled: Boolean,
        layerWidthPx: Float = layer.width.coerceAtLeast(1f),
        layerHeightPx: Float = layer.height.coerceAtLeast(1f),
        nodePadPx: Float = 0f
    ): RenderEffect? {
        if (!gpuShadersEnabled || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return null

        var effect: RenderEffect? = null
        fun chain(next: RenderEffect?) {
            if (next == null) return
            effect = if (effect != null) RenderEffect.createChainEffect(next, effect!!) else next
        }

        // 1. Hardware Gaussian Blur on RenderNode (API 31+)
        if (layer.gaussianBlurRadius > 0.5f) {
            val r = layer.gaussianBlurRadius.coerceIn(0.5f, 80f)
            chain(RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL))
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return effect

        // 2. Levels Gamma + Shadows/Midtones/Highlights Color Balance (API 33+ AGSL)
        if (kotlin.math.abs(layer.levelsGamma - 1f) > 0.02f || ColorGradingEngine.hasActiveColorBalance(layer)) {
            chain(buildAgslGammaAndColorBalanceEffect(layer))
        }

        // 3. Creative Filters (API 33+ AGSL)
        if (canAccelerateCreativeFilterOnGpu(layer, gpuShadersEnabled)) {
            chain(buildAgslCreativeFilterEffect(layer))
        }

        // 4. Extra Photo Filters (Sharpen, Motion Blur, Radial Blur, Film Grain) on API 33+ AGSL
        if (layer.sharpenAmount > 0.5f) {
            chain(buildAgslSharpenEffect(layer.sharpenAmount))
        }
        if (layer.motionBlurRadius > 0.5f) {
            chain(buildAgslMotionBlurEffect(layer.motionBlurRadius, layer.motionBlurAngle))
        }
        if (layer.radialBlurAmount > 0.5f) {
            val cx = nodePadPx + layerWidthPx * 0.5f
            val cy = nodePadPx + layerHeightPx * 0.5f
            chain(buildAgslRadialBlurEffect(layer.radialBlurAmount, cx, cy))
        }
        if (layer.grainAmount > 0.5f) {
            chain(buildAgslFilmGrainEffect(layer.grainAmount))
        }

        return effect
    }

    internal fun buildAgslGammaAndColorBalanceEffect(layer: DesignLayer): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val shader = RuntimeShader(AGSL_GAMMA_AND_COLOR_BALANCE)
            val invGamma = (1f / layer.levelsGamma.coerceIn(0.25f, 3.0f))
            shader.setFloatUniform("invGamma", invGamma)
            val sh = layer.colorBalanceShadows
            val md = layer.colorBalanceMidtones
            val hi = layer.colorBalanceHighlights
            val normScale = 0.85f / 255f
            shader.setFloatUniform("shShift", sh.cyanRed * normScale, sh.magentaGreen * normScale, sh.yellowBlue * normScale)
            shader.setFloatUniform("mdShift", md.cyanRed * normScale, md.magentaGreen * normScale, md.yellowBlue * normScale)
            shader.setFloatUniform("hiShift", hi.cyanRed * normScale, hi.magentaGreen * normScale, hi.yellowBlue * normScale)
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        }.getOrNull()
    }

    internal fun buildAgslSharpenEffect(sharpenAmount: Float): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val shader = RuntimeShader(AGSL_SHARPEN)
            shader.setFloatUniform("amount", (sharpenAmount.coerceIn(0f, 100f) / 100f) * 1.6f)
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        }.getOrNull()
    }

    internal fun buildAgslMotionBlurEffect(radius: Float, angleDeg: Float): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val shader = RuntimeShader(AGSL_MOTION_BLUR)
            val clampedR = radius.coerceIn(1f, 36f)
            val rad = Math.toRadians(angleDeg.toDouble())
            shader.setFloatUniform("dirVec", (cos(rad) * clampedR).toFloat(), (sin(rad) * clampedR).toFloat())
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        }.getOrNull()
    }

    internal fun buildAgslRadialBlurEffect(amount: Float, centerX: Float, centerY: Float): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val shader = RuntimeShader(AGSL_RADIAL_BLUR)
            shader.setFloatUniform("strength", (amount / 40f).coerceIn(0.02f, 0.45f))
            shader.setFloatUniform("center", centerX, centerY)
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        }.getOrNull()
    }

    internal fun buildAgslFilmGrainEffect(grainAmount: Float): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            val shader = RuntimeShader(AGSL_FILM_GRAIN)
            shader.setFloatUniform("amp", ((grainAmount.coerceIn(0f, 100f) / 100f) * 58f) / 255f)
            RenderEffect.createRuntimeShaderEffect(shader, "content")
        }.getOrNull()
    }

    private fun buildAgslCreativeFilterEffect(layer: DesignLayer): RenderEffect? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null
        return runCatching {
            when (layer.creativeFilterType) {
                CreativeFilterType.CHROMATIC_ABERRATION -> {
                    val shader = RuntimeShader(AGSL_CHROMATIC_ABERRATION)
                    val shift = layer.aberrationShiftPx.coerceIn(0f, 40f)
                    val rad = Math.toRadians(layer.filterAngle.toDouble())
                    shader.setFloatUniform("shiftVec", (cos(rad) * shift).toFloat(), (sin(rad) * shift).toFloat())
                    RenderEffect.createRuntimeShaderEffect(shader, "content")
                }
                CreativeFilterType.PIXELATE -> {
                    val shader = RuntimeShader(AGSL_PIXELATE)
                    shader.setFloatUniform("cellSize", layer.filterCellSize.coerceIn(4f, 64f))
                    RenderEffect.createRuntimeShaderEffect(shader, "content")
                }
                CreativeFilterType.HALFTONE -> {
                    val shader = RuntimeShader(AGSL_HALFTONE)
                    shader.setFloatUniform("cellSize", layer.filterCellSize.coerceIn(4f, 64f))
                    val rad = Math.toRadians(layer.filterAngle.toDouble())
                    shader.setFloatUniform("cosA", cos(rad).toFloat())
                    shader.setFloatUniform("sinA", sin(rad).toFloat())
                    RenderEffect.createRuntimeShaderEffect(shader, "content")
                }
                CreativeFilterType.DUOTONE -> {
                    val shader = RuntimeShader(AGSL_DUOTONE)
                    val sc = layer.duotoneShadowColor
                    val hc = layer.duotoneHighlightColor
                    shader.setFloatUniform(
                        "shadowRgb",
                        Color.red(sc) / 255f,
                        Color.green(sc) / 255f,
                        Color.blue(sc) / 255f
                    )
                    shader.setFloatUniform(
                        "highlightRgb",
                        Color.red(hc) / 255f,
                        Color.green(hc) / 255f,
                        Color.blue(hc) / 255f
                    )
                    RenderEffect.createRuntimeShaderEffect(shader, "content")
                }
                CreativeFilterType.POSTERIZE -> {
                    val shader = RuntimeShader(AGSL_POSTERIZE)
                    shader.setFloatUniform("levels", layer.posterizeLevels.coerceIn(2, 16).toFloat())
                    RenderEffect.createRuntimeShaderEffect(shader, "content")
                }
                CreativeFilterType.THRESHOLD -> {
                    val shader = RuntimeShader(AGSL_THRESHOLD)
                    shader.setFloatUniform("thresh", (layer.thresholdValue.coerceIn(1, 254) / 255f))
                    RenderEffect.createRuntimeShaderEffect(shader, "content")
                }
                else -> null
            }
        }.getOrNull()
    }

    private const val AGSL_GAMMA_AND_COLOR_BALANCE = """
        uniform shader content;
        uniform float invGamma;
        uniform float3 shShift;
        uniform float3 mdShift;
        uniform float3 hiShift;
        half4 main(float2 coord) {
            half4 src = content.eval(coord);
            float a = float(src.a);
            if (a < 0.002) return src;
            float3 rgb = clamp(float3(src.rgb) / a, 0.0, 1.0);
            rgb = pow(max(rgb, float3(0.0001)), float3(invGamma));
            float lum = dot(rgb, float3(0.299, 0.587, 0.114));
            float ds = lum / 0.35;
            float dm = (lum - 0.5) / 0.28;
            float dh = (1.0 - lum) / 0.35;
            float ws = exp(-ds * ds);
            float wm = exp(-dm * dm);
            float wh = exp(-dh * dh);
            rgb = clamp(rgb + shShift * ws + mdShift * wm + hiShift * wh, 0.0, 1.0);
            return half4(half3(rgb * a), src.a);
        }
    """

    private const val AGSL_SHARPEN = """
        uniform shader content;
        uniform float amount;
        half4 main(float2 coord) {
            half4 c = content.eval(coord);
            if (c.a < 0.004) return c;
            half4 u = content.eval(coord + float2(0.0, -1.0));
            half4 d = content.eval(coord + float2(0.0,  1.0));
            half4 l = content.eval(coord + float2(-1.0, 0.0));
            half4 r = content.eval(coord + float2( 1.0, 0.0));
            float3 avg = (float3(u.rgb) + float3(d.rgb) + float3(l.rgb) + float3(r.rgb)) * 0.25;
            float3 sharp = clamp(float3(c.rgb) + (float3(c.rgb) - avg) * amount, 0.0, float(c.a));
            return half4(half3(sharp), c.a);
        }
    """

    private const val AGSL_MOTION_BLUR = """
        uniform shader content;
        uniform float2 dirVec;
        half4 main(float2 coord) {
            float4 acc = float4(0.0);
            for (int i = -6; i <= 6; i++) {
                float frac = float(i) / 6.0;
                acc += float4(content.eval(coord + dirVec * frac));
            }
            return half4(acc / 13.0);
        }
    """

    private const val AGSL_RADIAL_BLUR = """
        uniform shader content;
        uniform float strength;
        uniform float2 center;
        half4 main(float2 coord) {
            float2 v = coord - center;
            float4 acc = float4(0.0);
            for (int i = 0; i < 9; i++) {
                float s = 1.0 - strength * (float(i) / 8.0);
                acc += float4(content.eval(center + v * s));
            }
            return half4(acc / 9.0);
        }
    """

    private const val AGSL_FILM_GRAIN = """
        uniform shader content;
        uniform float amp;
        half4 main(float2 coord) {
            half4 src = content.eval(coord);
            float a = float(src.a);
            if (a < 0.004) return src;
            float h = fract(sin(dot(floor(coord), float2(12.9898, 78.233))) * 43758.5453);
            float n = (h * 2.0 - 1.0) * amp;
            float3 unpremul = clamp(float3(src.rgb) / a + float3(n), 0.0, 1.0);
            return half4(half3(unpremul * a), src.a);
        }
    """

    private const val AGSL_CHROMATIC_ABERRATION = """
        uniform shader content;
        uniform float2 shiftVec;
        half4 main(float2 coord) {
            half4 cR = content.eval(coord - shiftVec);
            half4 cG = content.eval(coord);
            half4 cB = content.eval(coord + shiftVec);
            return half4(cR.r, cG.g, cB.b, max(max(cR.a, cG.a), cB.a));
        }
    """

    private const val AGSL_PIXELATE = """
        uniform shader content;
        uniform float cellSize;
        half4 main(float2 coord) {
            float2 snapped = (floor(coord / cellSize) + 0.5) * cellSize;
            return content.eval(snapped);
        }
    """

    private const val AGSL_HALFTONE = """
        uniform shader content;
        uniform float cellSize;
        uniform float cosA;
        uniform float sinA;
        half4 main(float2 coord) {
            half4 src = content.eval(coord);
            if (src.a < 0.02) return src;
            float2 rot = float2(coord.x * cosA - coord.y * sinA, coord.x * sinA + coord.y * cosA);
            float2 cellCenter = (floor(rot / cellSize) + 0.5) * cellSize;
            float2 d = rot - cellCenter;
            float dist = sqrt(d.x * d.x + d.y * d.y) / (cellSize * 0.7071);
            float lum = dot(src.rgb, half3(0.299, 0.587, 0.114));
            float dotRadius = sqrt(max(0.0, 1.0 - lum));
            half ink = dist <= dotRadius ? half(0.12) : half(0.98);
            return half4(ink * src.a, ink * src.a, ink * src.a, src.a);
        }
    """

    private const val AGSL_DUOTONE = """
        uniform shader content;
        uniform float3 shadowRgb;
        uniform float3 highlightRgb;
        half4 main(float2 coord) {
            half4 src = content.eval(coord);
            float lum = dot(src.rgb, half3(0.299, 0.587, 0.114));
            float3 mixed = mix(shadowRgb, highlightRgb, lum) * float(src.a);
            return half4(half3(mixed), src.a);
        }
    """

    private const val AGSL_POSTERIZE = """
        uniform shader content;
        uniform float levels;
        half4 main(float2 coord) {
            half4 src = content.eval(coord);
            float a = max(float(src.a), 0.001);
            float3 unpremul = float3(src.rgb) / a;
            float3 quant = floor(unpremul * levels + 0.5) / levels;
            return half4(half3(quant * a), src.a);
        }
    """

    private const val AGSL_THRESHOLD = """
        uniform shader content;
        uniform float thresh;
        half4 main(float2 coord) {
            half4 src = content.eval(coord);
            float a = max(float(src.a), 0.001);
            float lum = dot(float3(src.rgb) / a, float3(0.299, 0.587, 0.114));
            half bw = lum >= thresh ? half(a) : half(0.0);
            return half4(bw, bw, bw, src.a);
        }
    """
}
