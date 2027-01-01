package com.example.nativecore

import android.graphics.Bitmap

/**
 * Optional Rust Native Core (`libpixelvect_core.so`) JNI Bridge.
 *
 * When the APK is built with `cargo-ndk` (automatically enabled in GitHub Actions CI),
 * hot CPU & RAM loops dispatch to parallel SIMD Rust (`rayon`) and zero-copy `libjnigraphics`:
 * - Phase 1: Guided Filter, 3D SDF PBR shading, GIF Floyd-Steinberg, Sharpen/Motion/Radial/Grain, K-Means++
 * - Phase 2: Zero-copy Bitmap filters, Stage 1 Meijster SDF, full Lab BG Removal, GIF Median-Cut+LZW, 2D Booleans
 * - Phase 3: Vectorizer Contour Tracer, Zero-copy Clone/Heal/Liquify & Magic Wand, Adaptive PNG Filtering,
 *   Fused Tone Curves + Color Balance, Alpha/Luma Track Matte Compositing, High-Res 2D Mesh Gradient
 * - Stage 4: Schneider Cubic Bezier Fitting & Exact Offset Path, Parallel MLS Puppet & Envelope Mesh Warp,
 *   Zero-copy Procedural Brush/Smudge Dab Engine & Multi-Octave Value-Noise Grain Synthesis
 *
 * When the `.so` is not bundled (e.g., local JVM Robolectric unit tests or pure-Gradle
 * debug builds without Rust), every helper returns `false` / `null` / `-1` cleanly so callers
 * transparently run the pooled Kotlin / GPU AGSL implementation with zero crashes.
 */
object NativePixelVectBridge {

    const val POLY_OP_UNION = 0
    const val POLY_OP_SUBTRACT = 1
    const val POLY_OP_INTERSECT = 2
    const val POLY_OP_EXCLUDE = 3

    const val MATTE_ALPHA = 0
    const val MATTE_INVERTED_ALPHA = 1
    const val MATTE_LUMA = 2
    const val MATTE_INVERTED_LUMA = 3

    @Volatile
    var isNativeAvailable: Boolean = false
        private set

    @Volatile
    var nativeVersion: String = "unavailable"
        private set

    init {
        isNativeAvailable = try {
            System.loadLibrary("pixelvect_core")
            nativeVersion = runCatching { nativeVersionInfo() }.getOrDefault("pixelvect_core")
            true
        } catch (_: UnsatisfiedLinkError) {
            false
        } catch (t: Throwable) {
            runCatching {
                android.util.Log.w("NativePixelVectBridge", "Failed to initialize native core", t)
            }
            false
        }
    }

    val activeBackendLabel: String
        get() = if (isNativeAvailable) {
            "Rust Native Core ($nativeVersion)"
        } else {
            "Kotlin Pooled + GPU AGSL"
        }

    val supportsZeroCopyBitmap: Boolean
        get() = isNativeAvailable

    private fun safePixelCount(w: Int, h: Int): Int {
        if (w <= 0 || h <= 0) return -1
        val total = w.toLong() * h.toLong()
        return if (total in 1L..Int.MAX_VALUE.toLong()) total.toInt() else -1
    }

    fun tryGuidedFilterAlpha(
        guideI: FloatArray,
        srcP: FloatArray,
        w: Int,
        h: Int,
        radius: Int,
        eps: Float,
        outAlpha: FloatArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = w * h
        if (n <= 0 || guideI.size < n || srcP.size < n || outAlpha.size < n) return false
        return runCatching {
            nativeGuidedFilterAlpha(guideI, srcP, w, h, radius, eps, outAlpha)
        }.getOrDefault(false)
    }

    fun tryComputeSdfGeometryField(
        maskAlpha: IntArray,
        bmpW: Int,
        bmpH: Int,
        inflateVolume: Float,
        outDhdx: FloatArray,
        outDhdy: FloatArray,
        outSeamAo: FloatArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = bmpW * bmpH
        if (n <= 0 || maskAlpha.size < n || outDhdx.size < n || outDhdy.size < n || outSeamAo.size < n) {
            return false
        }
        return runCatching {
            nativeComputeSdfGeometryField(maskAlpha, bmpW, bmpH, inflateVolume, outDhdx, outDhdy, outSeamAo)
        }.getOrDefault(false)
    }

    fun tryRenderSdfInflatePbr(
        maskAlpha: IntArray,
        albedoRgb: IntArray,
        dhdx: FloatArray,
        dhdy: FloatArray,
        seamAo: FloatArray,
        bmpW: Int,
        bmpH: Int,
        rotMat9: FloatArray,
        lightDir3: FloatArray,
        materialOrd: Int,
        roughness: Float,
        metallic: Float,
        ambient: Float,
        lightIntensity: Float,
        showingBack: Boolean,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = bmpW * bmpH
        if (n <= 0 || outPixels.size < n || rotMat9.size < 9 || lightDir3.size < 3) return false
        return runCatching {
            nativeRenderSdfInflatePbr(
                maskAlpha, albedoRgb, dhdx, dhdy, seamAo,
                bmpW, bmpH, rotMat9, lightDir3,
                materialOrd, roughness, metallic, ambient, lightIntensity, showingBack,
                outPixels
            )
        }.getOrDefault(false)
    }

    fun tryQuantizeFloydSteinberg(
        pixels: IntArray,
        width: Int,
        height: Int,
        paletteRgb: IntArray,
        outIndices: ByteArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = width * height
        if (n <= 0 || pixels.size < n || paletteRgb.size < 256 || outIndices.size < n) return false
        return runCatching {
            nativeQuantizeFloydSteinberg(pixels, width, height, paletteRgb, outIndices)
        }.getOrDefault(false)
    }

    fun tryBuildMedianCut256Palette(packedPixels: IntArray, outPalette768: ByteArray): Boolean {
        if (!isNativeAvailable || packedPixels.isEmpty() || outPalette768.size < 768) return false
        return runCatching {
            nativeBuildMedianCut256Palette(packedPixels, outPalette768)
        }.getOrDefault(false)
    }

    fun tryEncodeGifLzw(indices: ByteArray, minCodeSize: Int): ByteArray? {
        if (!isNativeAvailable) return null
        return runCatching {
            nativeEncodeGifLzw(indices, minCodeSize)
        }.getOrNull()
    }

    fun tryApplyExtraPhotoFilters(
        pixels: IntArray,
        w: Int,
        h: Int,
        sharpenAmount: Float,
        motionBlurRadius: Float,
        motionBlurAngle: Float,
        radialBlurAmount: Float,
        grainAmount: Float,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = w * h
        if (n <= 0 || pixels.size < n || outPixels.size < n) return false
        return runCatching {
            nativeApplyExtraPhotoFilters(
                pixels, w, h,
                sharpenAmount, motionBlurRadius, motionBlurAngle, radialBlurAmount, grainAmount,
                outPixels
            )
        }.getOrDefault(false)
    }

    fun tryApplyExtraPhotoFiltersBitmap(
        mutableArgb8888Bitmap: Bitmap,
        sharpenAmount: Float,
        motionBlurRadius: Float,
        motionBlurAngle: Float,
        radialBlurAmount: Float,
        grainAmount: Float
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyExtraPhotoFiltersBitmap(
                mutableArgb8888Bitmap,
                sharpenAmount,
                motionBlurRadius,
                motionBlurAngle,
                radialBlurAmount,
                grainAmount
            )
        }.getOrDefault(false)
    }

    fun tryApplyExtraPhotoFiltersV2(
        pixels: IntArray,
        w: Int,
        h: Int,
        sharpenAmount: Float,
        motionBlurRadius: Float,
        motionBlurAngle: Float,
        radialBlurAmount: Float,
        grainAmount: Float,
        noiseTypeOrd: Int,
        noiseScale: Float,
        noiseMonochrome: Boolean,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = safePixelCount(w, h)
        if (n <= 0 || pixels.size < n || outPixels.size < n) return false
        return runCatching {
            nativeApplyExtraPhotoFiltersV2(
                pixels, w, h,
                sharpenAmount, motionBlurRadius, motionBlurAngle, radialBlurAmount,
                grainAmount, noiseTypeOrd, noiseScale, noiseMonochrome,
                outPixels
            )
        }.getOrDefault(false)
    }

    fun tryApplyExtraPhotoFiltersBitmapV2(
        mutableArgb8888Bitmap: Bitmap,
        sharpenAmount: Float,
        motionBlurRadius: Float,
        motionBlurAngle: Float,
        radialBlurAmount: Float,
        grainAmount: Float,
        noiseTypeOrd: Int,
        noiseScale: Float,
        noiseMonochrome: Boolean
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        if (safePixelCount(mutableArgb8888Bitmap.width, mutableArgb8888Bitmap.height) <= 0) return false
        return runCatching {
            nativeApplyExtraPhotoFiltersBitmapV2(
                mutableArgb8888Bitmap,
                sharpenAmount,
                motionBlurRadius,
                motionBlurAngle,
                radialBlurAmount,
                grainAmount,
                noiseTypeOrd,
                noiseScale,
                noiseMonochrome
            )
        }.getOrDefault(false)
    }

    fun tryApplyHalftoneFilterColoredBitmap(
        mutableArgb8888Bitmap: Bitmap,
        dotSize: Float,
        angleDeg: Float,
        dotColorArgb: Int,
        paperColorArgb: Int,
        monochrome: Boolean
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        if (safePixelCount(mutableArgb8888Bitmap.width, mutableArgb8888Bitmap.height) <= 0) return false
        return runCatching {
            nativeApplyHalftoneFilterColoredBitmap(
                mutableArgb8888Bitmap, dotSize, angleDeg, dotColorArgb, paperColorArgb, monochrome
            )
        }.getOrDefault(false)
    }

    fun tryApplyGaussianBlurBitmap(
        mutableArgb8888Bitmap: Bitmap,
        radiusPx: Float
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        if (!radiusPx.isFinite() || radiusPx <= 0f) return false
        if (safePixelCount(mutableArgb8888Bitmap.width, mutableArgb8888Bitmap.height) <= 0) return false
        return runCatching {
            nativeApplyGaussianBlurBitmap(mutableArgb8888Bitmap, radiusPx)
        }.getOrDefault(false)
    }

    fun tryRemoveBackgroundLab(
        pixels: IntArray,
        w: Int,
        h: Int,
        sensitivity: Float,
        featherPx: Float,
        decontaminate: Float,
        keepMask: ByteArray,
        removeMask: ByteArray,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = w * h
        if (n <= 0 || pixels.size < n || keepMask.size < n || removeMask.size < n || outPixels.size < n) {
            return false
        }
        return runCatching {
            nativeRemoveBackgroundLab(
                pixels, w, h, sensitivity, featherPx, decontaminate, keepMask, removeMask, outPixels
            )
        }.getOrDefault(false)
    }

    fun tryKMeansQuantize(pixels: IntArray, k: Int): IntArray? {
        if (!isNativeAvailable || pixels.isEmpty() || k < 2) return null
        val outPalette = IntArray(k.coerceAtMost(64))
        val count = runCatching {
            nativeKMeansQuantize(pixels, outPalette.size, outPalette)
        }.getOrDefault(0)
        return if (count > 0) outPalette.copyOf(count) else null
    }

    fun tryBooleanPolygonOp(polyAFlat: FloatArray, polyBFlat: FloatArray, opCode: Int): FloatArray? {
        if (!isNativeAvailable || polyAFlat.size < 6 || polyBFlat.size < 6) return null
        return runCatching {
            nativeBooleanPolygonOp(polyAFlat, polyBFlat, opCode)
        }.getOrNull()
    }

    // --- Phase 3 High-ROI Wrappers ---

    fun tryTraceColorContours(
        labels: IntArray,
        w: Int,
        h: Int,
        denoise: Boolean,
        minComponentPixels: Int,
        rdpEpsilon: Float,
        maxComponents: Int = 180
    ): FloatArray? {
        if (!isNativeAvailable || w <= 0 || h <= 0 || labels.size < w * h) return null
        return runCatching {
            nativeTraceColorContours(labels, w, h, denoise, minComponentPixels, rdpEpsilon, maxComponents)
        }.getOrNull()
    }

    fun tryBilateralFilterArgb(
        pixels: IntArray,
        w: Int,
        h: Int,
        strength: Float,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable || w <= 0 || h <= 0 || pixels.size < w * h || outPixels.size < w * h) return false
        return runCatching {
            nativeBilateralFilterArgb(pixels, w, h, strength, outPixels)
        }.getOrDefault(false)
    }

    fun tryQuantizeOklabKMeans(pixels: IntArray, k: Int): IntArray? {
        if (!isNativeAvailable || pixels.isEmpty() || k < 2) return null
        val outPalette = IntArray(k.coerceAtMost(48))
        val count = runCatching {
            nativeQuantizeOklabKMeans(pixels, outPalette.size, outPalette)
        }.getOrDefault(0)
        return if (count > 0) outPalette.copyOf(count) else null
    }

    fun tryTraceSubpixelContours(
        labels: IntArray,
        w: Int,
        h: Int,
        minComponentPixels: Int,
        smoothPasses: Int,
        cornerDeg: Float,
        rdpMicroEpsilon: Float,
        maxComponents: Int = 420
    ): FloatArray? {
        if (!isNativeAvailable || w <= 0 || h <= 0 || labels.size < w * h) return null
        return runCatching {
            nativeTraceSubpixelContours(
                labels, w, h, minComponentPixels, smoothPasses, cornerDeg, rdpMicroEpsilon, maxComponents
            )
        }.getOrNull()
    }

    fun tryApplyCloneStampBitmap(
        mutableArgb8888Bitmap: Bitmap,
        ptsXy: FloatArray,
        srcOffsetX: Float,
        srcOffsetY: Float,
        brushRadiusPx: Float,
        hardness: Float,
        healBlend: Boolean
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable || ptsXy.size < 2) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyCloneStampBitmap(
                mutableArgb8888Bitmap, ptsXy, srcOffsetX, srcOffsetY, brushRadiusPx, hardness, healBlend
            )
        }.getOrDefault(false)
    }

    fun tryApplyLiquifyBitmap(
        mutableArgb8888Bitmap: Bitmap,
        ptsXy: FloatArray,
        modeOrd: Int,
        brushRadiusPx: Float,
        strength: Float
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable || ptsXy.size < 2) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyLiquifyBitmap(mutableArgb8888Bitmap, ptsXy, modeOrd, brushRadiusPx, strength)
        }.getOrDefault(false)
    }

    fun tryMagicWandMask(
        pixels: IntArray,
        w: Int,
        h: Int,
        seedX: Int,
        seedY: Int,
        tolerance: Float,
        contiguous: Boolean,
        outMask: ByteArray
    ): Int {
        if (!isNativeAvailable || w <= 0 || h <= 0) return -1
        val n = w * h
        if (pixels.size < n || outMask.size < n) return -1
        return runCatching {
            nativeMagicWandMask(pixels, w, h, seedX, seedY, tolerance, contiguous, outMask)
        }.getOrDefault(-1)
    }

    fun tryFilterPngStripAdaptive(
        pixels: IntArray,
        width: Int,
        height: Int,
        cmykSoftProof: Boolean,
        prevRowRgbaInOut: ByteArray,
        outFiltered: ByteArray
    ): Boolean {
        if (!isNativeAvailable || width <= 0 || height <= 0) return false
        val rowBytes = width * 4
        if (pixels.size < width * height ||
            prevRowRgbaInOut.size < rowBytes ||
            outFiltered.size < (rowBytes + 1) * height
        ) {
            return false
        }
        return runCatching {
            nativeFilterPngStripAdaptive(pixels, width, height, cmykSoftProof, prevRowRgbaInOut, outFiltered)
        }.getOrDefault(false)
    }

    fun tryApplyColorGrading(
        pixels: IntArray,
        count: Int,
        useCurves: Boolean,
        masterLut: IntArray,
        redLut: IntArray,
        greenLut: IntArray,
        blueLut: IntArray,
        useBalance: Boolean,
        balance9: FloatArray
    ): Boolean {
        if (!isNativeAvailable || count <= 0 || pixels.size < count) return false
        if (useCurves && (masterLut.size < 256 || redLut.size < 256 || greenLut.size < 256 || blueLut.size < 256)) {
            return false
        }
        if (useBalance && balance9.size < 9) return false
        return runCatching {
            nativeApplyColorGrading(
                pixels, count, useCurves, masterLut, redLut, greenLut, blueLut, useBalance, balance9
            )
        }.getOrDefault(false)
    }

    fun tryCompositeMatte(
        basePixels: IntArray,
        clipPixels: IntArray,
        modeOrd: Int,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable || outPixels.isEmpty()) return false
        if (basePixels.size < outPixels.size || clipPixels.size < outPixels.size) return false
        return runCatching {
            nativeCompositeMatte(basePixels, clipPixels, modeOrd, outPixels)
        }.getOrDefault(false)
    }

    fun tryRasterizeMeshGradient(
        us: FloatArray,
        vs: FloatArray,
        colors: IntArray,
        bmpW: Int,
        bmpH: Int,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable || bmpW <= 0 || bmpH <= 0 || colors.isEmpty()) return false
        if (us.size < colors.size || vs.size < colors.size || outPixels.size < bmpW * bmpH) return false
        return runCatching {
            nativeRasterizeMeshGradient(us, vs, colors, bmpW, bmpH, outPixels)
        }.getOrDefault(false)
    }

    // --- Stage 4 Deep Vector Math, Parallel Mesh Warp & Procedural Brush Wrappers ---

    fun tryFitCubicBeziers(ptsXy: FloatArray, maxError: Float, closed: Boolean): FloatArray? {
        if (!isNativeAvailable || ptsXy.size < 4) return null
        return runCatching {
            nativeFitCubicBeziers(ptsXy, maxError, closed)
        }.getOrNull()
    }

    fun tryOffsetPolygon(
        polyXy: FloatArray,
        offsetPx: Float,
        joinStyle: Int,
        miterLimit: Float = 4.0f
    ): FloatArray? {
        if (!isNativeAvailable || polyXy.size < 6) return null
        return runCatching {
            nativeOffsetPolygon(polyXy, offsetPx, joinStyle, miterLimit)
        }.getOrNull()
    }

    fun tryDeformGridMlsPuppet(
        w: Float,
        h: Float,
        cols: Int,
        rows: Int,
        pinOriginsXy: FloatArray,
        pinTargetsXy: FloatArray,
        pinStiffnesses: FloatArray,
        outVertsXy: FloatArray
    ): Boolean {
        if (!isNativeAvailable || cols <= 0 || rows <= 0 || pinStiffnesses.isEmpty()) return false
        val needed = (cols + 1) * (rows + 1) * 2
        if (pinOriginsXy.size < pinStiffnesses.size * 2 ||
            pinTargetsXy.size < pinStiffnesses.size * 2 ||
            outVertsXy.size < needed
        ) return false
        return runCatching {
            nativeDeformGridMlsPuppet(w, h, cols, rows, pinOriginsXy, pinTargetsXy, pinStiffnesses, outVertsXy)
        }.getOrDefault(false)
    }

    fun tryDeformGridEnvelope(
        w: Float,
        h: Float,
        cols: Int,
        rows: Int,
        warpTypeOrd: Int,
        bend: Float,
        distortH: Float,
        distortV: Float,
        outVertsXy: FloatArray
    ): Boolean {
        if (!isNativeAvailable || cols <= 0 || rows <= 0) return false
        val needed = (cols + 1) * (rows + 1) * 2
        if (outVertsXy.size < needed) return false
        return runCatching {
            nativeDeformGridEnvelope(w, h, cols, rows, warpTypeOrd, bend, distortH, distortV, outVertsXy)
        }.getOrDefault(false)
    }

    fun tryApplyBrushDabStrokeBitmap(
        mutableArgb8888Bitmap: Bitmap,
        samplesXypt: FloatArray,
        argbColor: Int,
        baseRadius: Float,
        hardness: Float,
        opacity: Float,
        smudgeStrength: Float = 0f,
        grainAmount: Float = 0f
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable || samplesXypt.size < 4) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyBrushDabStrokeBitmap(
                mutableArgb8888Bitmap, samplesXypt, argbColor, baseRadius, hardness, opacity, smudgeStrength, grainAmount
            )
        }.getOrDefault(false)
    }

    fun trySynthesizeProceduralGrain(
        w: Int,
        h: Int,
        scale: Float,
        octaves: Int,
        seed: Int,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable || w <= 0 || h <= 0 || outPixels.size < w * h) return false
        return runCatching {
            nativeSynthesizeProceduralGrain(w, h, scale, octaves, seed, outPixels)
        }.getOrDefault(false)
    }

    fun tryAnalyzeAndProofCmykTac(
        srcPixels: IntArray,
        outPixels: IntArray,
        tacLimitPercent: Float = 300f,
        applySoftProof: Boolean = false,
        highlightOverTac: Boolean = false,
        outMetrics4: FloatArray
    ): Boolean {
        if (!isNativeAvailable || srcPixels.isEmpty() || outPixels.size < srcPixels.size || outMetrics4.size < 4) {
            return false
        }
        return runCatching {
            nativeAnalyzeAndProofCmykTac(
                srcPixels, outPixels, tacLimitPercent, applySoftProof, highlightOverTac, outMetrics4
            )
        }.getOrDefault(false)
    }

    @JvmStatic private external fun nativeVersionInfo(): String

    @JvmStatic
    private external fun nativeGuidedFilterAlpha(
        guideI: FloatArray, srcP: FloatArray, w: Int, h: Int, radius: Int, eps: Float, outAlpha: FloatArray
    ): Boolean

    @JvmStatic
    private external fun nativeComputeSdfGeometryField(
        maskAlpha: IntArray, bmpW: Int, bmpH: Int, inflateVolume: Float,
        outDhdx: FloatArray, outDhdy: FloatArray, outSeamAo: FloatArray
    ): Boolean

    @JvmStatic
    private external fun nativeRenderSdfInflatePbr(
        maskAlpha: IntArray, albedoRgb: IntArray, dhdx: FloatArray, dhdy: FloatArray, seamAo: FloatArray,
        bmpW: Int, bmpH: Int, rotMat9: FloatArray, lightDir3: FloatArray,
        materialOrd: Int, roughness: Float, metallic: Float, ambient: Float, lightIntensity: Float,
        showingBack: Boolean, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeQuantizeFloydSteinberg(
        pixels: IntArray, width: Int, height: Int, paletteRgb: IntArray, outIndices: ByteArray
    ): Boolean

    @JvmStatic
    private external fun nativeBuildMedianCut256Palette(
        packedPixels: IntArray, outPalette768: ByteArray
    ): Boolean

    @JvmStatic
    private external fun nativeEncodeGifLzw(indices: ByteArray, minCodeSize: Int): ByteArray?

    @JvmStatic
    private external fun nativeApplyExtraPhotoFilters(
        pixels: IntArray, w: Int, h: Int,
        sharpenAmount: Float, motionBlurRadius: Float, motionBlurAngle: Float,
        radialBlurAmount: Float, grainAmount: Float, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeApplyExtraPhotoFiltersBitmap(
        bitmap: Bitmap, sharpenAmount: Float, motionBlurRadius: Float,
        motionBlurAngle: Float, radialBlurAmount: Float, grainAmount: Float
    ): Boolean

    @JvmStatic
    private external fun nativeRemoveBackgroundLab(
        pixels: IntArray, w: Int, h: Int, sensitivity: Float, featherPx: Float, decontaminate: Float,
        keepMask: ByteArray, removeMask: ByteArray, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeKMeansQuantize(pixels: IntArray, k: Int, outPalette: IntArray): Int

    @JvmStatic
    private external fun nativeBooleanPolygonOp(
        polyAFlat: FloatArray, polyBFlat: FloatArray, opCode: Int
    ): FloatArray?

    @JvmStatic
    private external fun nativeTraceColorContours(
        labels: IntArray, w: Int, h: Int, denoise: Boolean,
        minComponentPixels: Int, rdpEpsilon: Float, maxComponents: Int
    ): FloatArray?

    @JvmStatic
    private external fun nativeApplyCloneStampBitmap(
        bitmap: Bitmap, ptsXy: FloatArray, srcOffsetX: Float, srcOffsetY: Float,
        brushRadiusPx: Float, hardness: Float, healBlend: Boolean
    ): Boolean

    @JvmStatic
    private external fun nativeApplyLiquifyBitmap(
        bitmap: Bitmap, ptsXy: FloatArray, modeOrd: Int, brushRadiusPx: Float, strength: Float
    ): Boolean

    @JvmStatic
    private external fun nativeMagicWandMask(
        pixels: IntArray, w: Int, h: Int, seedX: Int, seedY: Int,
        tolerance: Float, contiguous: Boolean, outMask: ByteArray
    ): Int

    @JvmStatic
    private external fun nativeFilterPngStripAdaptive(
        pixels: IntArray, width: Int, height: Int, cmykSoftProof: Boolean,
        prevRowRgbaInOut: ByteArray, outFiltered: ByteArray
    ): Boolean

    @JvmStatic
    private external fun nativeApplyColorGrading(
        pixels: IntArray, count: Int, useCurves: Boolean,
        masterLut: IntArray, redLut: IntArray, greenLut: IntArray, blueLut: IntArray,
        useBalance: Boolean, balance9: FloatArray
    ): Boolean

    @JvmStatic
    private external fun nativeCompositeMatte(
        basePixels: IntArray, clipPixels: IntArray, modeOrd: Int, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeRasterizeMeshGradient(
        us: FloatArray, vs: FloatArray, colors: IntArray, bmpW: Int, bmpH: Int, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeFitCubicBeziers(
        ptsXy: FloatArray, maxError: Float, closed: Boolean
    ): FloatArray?

    @JvmStatic
    private external fun nativeOffsetPolygon(
        polyXy: FloatArray, offsetPx: Float, joinStyle: Int, miterLimit: Float
    ): FloatArray?

    @JvmStatic
    private external fun nativeDeformGridMlsPuppet(
        w: Float, h: Float, cols: Int, rows: Int,
        pinOriginsXy: FloatArray, pinTargetsXy: FloatArray, pinStiffnesses: FloatArray,
        outVertsXy: FloatArray
    ): Boolean

    @JvmStatic
    private external fun nativeDeformGridEnvelope(
        w: Float, h: Float, cols: Int, rows: Int,
        warpTypeOrd: Int, bend: Float, distortH: Float, distortV: Float,
        outVertsXy: FloatArray
    ): Boolean

    @JvmStatic
    private external fun nativeApplyBrushDabStrokeBitmap(
        bitmap: Bitmap, samplesXypt: FloatArray, argbColor: Int, baseRadius: Float,
        hardness: Float, opacity: Float, smudgeStrength: Float, grainAmount: Float
    ): Boolean

    @JvmStatic
    private external fun nativeSynthesizeProceduralGrain(
        w: Int, h: Int, scale: Float, octaves: Int, seed: Int, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeAnalyzeAndProofCmykTac(
        srcPixels: IntArray,
        outPixels: IntArray,
        tacLimitPercent: Float,
        applySoftProof: Boolean,
        highlightOverTac: Boolean,
        outMetrics4: FloatArray
    ): Boolean

    @JvmStatic
    private external fun nativeBilateralFilterArgb(
        pixels: IntArray,
        w: Int,
        h: Int,
        strength: Float,
        outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeQuantizeOklabKMeans(
        pixels: IntArray,
        k: Int,
        outPalette: IntArray
    ): Int

    @JvmStatic
    private external fun nativeTraceSubpixelContours(
        labels: IntArray,
        w: Int,
        h: Int,
        minComponentPixels: Int,
        smoothPasses: Int,
        cornerDeg: Float,
        rdpMicroEpsilon: Float,
        maxComponents: Int
    ): FloatArray?

    // --- Full Rust + NEON + Zero-Copy + Fused Pipeline Wrappers ---

    fun tryApplyLiveHslSplitToneClarityBitmap(
        mutableArgb8888Bitmap: Bitmap,
        hue8: FloatArray,
        sat8: FloatArray,
        lum8: FloatArray,
        useHsl: Boolean,
        shadowRgb3: FloatArray,
        highlightRgb3: FloatArray,
        splitBalance: Float,
        splitStrength: Float,
        clarity: Float
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyLiveHslSplitToneClarityBitmap(
                mutableArgb8888Bitmap, hue8, sat8, lum8, useHsl,
                shadowRgb3, highlightRgb3, splitBalance, splitStrength, clarity
            )
        }.getOrDefault(false)
    }

    fun tryRasterizeMesh3D(
        positions: FloatArray,
        normals: FloatArray,
        indices: IntArray,
        mvp16: FloatArray,
        rotMat9: FloatArray,
        lightDir3: FloatArray,
        baseColorArgb: Int,
        materialOrd: Int,
        roughness: Float,
        metallic: Float,
        ambient: Float,
        lightIntensity: Float,
        outW: Int,
        outH: Int,
        ssaaScale: Int,
        backfaceCull: Boolean,
        outPixels: IntArray
    ): Boolean {
        if (!isNativeAvailable || outW <= 0 || outH <= 0 || outPixels.size < outW * outH) return false
        if (positions.isEmpty() || normals.size < positions.size || indices.size < 3) return false
        if (mvp16.size < 16 || rotMat9.size < 9 || lightDir3.size < 3) return false
        return runCatching {
            nativeRasterizeMesh3D(
                positions, normals, indices, mvp16, rotMat9, lightDir3,
                baseColorArgb, materialOrd, roughness, metallic, ambient, lightIntensity,
                outW, outH, ssaaScale, backfaceCull, outPixels
            )
        }.getOrDefault(false)
    }

    fun tryRasterizeMesh3DBitmap(
        mutableArgb8888Bitmap: Bitmap,
        positions: FloatArray,
        normals: FloatArray,
        indices: IntArray,
        mvp16: FloatArray,
        rotMat9: FloatArray,
        lightDir3: FloatArray,
        baseColorArgb: Int,
        materialOrd: Int,
        roughness: Float,
        metallic: Float,
        ambient: Float,
        lightIntensity: Float,
        ssaaScale: Int,
        backfaceCull: Boolean
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        if (positions.isEmpty() || normals.size < positions.size || indices.size < 3) return false
        if (mvp16.size < 16 || rotMat9.size < 9 || lightDir3.size < 3) return false
        return runCatching {
            nativeRasterizeMesh3DBitmap(
                mutableArgb8888Bitmap, positions, normals, indices, mvp16, rotMat9, lightDir3,
                baseColorArgb, materialOrd, roughness, metallic, ambient, lightIntensity,
                ssaaScale, backfaceCull
            )
        }.getOrDefault(false)
    }

    fun tryRenderSdfInflatePbrBitmap(
        mutableArgb8888Bitmap: Bitmap,
        maskAlpha: IntArray,
        albedoRgb: IntArray,
        dhdx: FloatArray,
        dhdy: FloatArray,
        seamAo: FloatArray,
        rotMat9: FloatArray,
        lightDir3: FloatArray,
        materialOrd: Int,
        roughness: Float,
        metallic: Float,
        ambient: Float,
        lightIntensity: Float,
        showingBack: Boolean
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        val n = mutableArgb8888Bitmap.width * mutableArgb8888Bitmap.height
        if (n <= 0 || maskAlpha.size < n || albedoRgb.size < n || dhdx.size < n || dhdy.size < n || seamAo.size < n) {
            return false
        }
        if (rotMat9.size < 9 || lightDir3.size < 3) return false
        return runCatching {
            nativeRenderSdfInflatePbrBitmap(
                mutableArgb8888Bitmap, maskAlpha, albedoRgb, dhdx, dhdy, seamAo,
                rotMat9, lightDir3, materialOrd, roughness, metallic, ambient, lightIntensity, showingBack
            )
        }.getOrDefault(false)
    }

    fun tryApplyColorGradingBitmap(
        mutableArgb8888Bitmap: Bitmap,
        useCurves: Boolean,
        masterLut: IntArray,
        redLut: IntArray,
        greenLut: IntArray,
        blueLut: IntArray,
        useBalance: Boolean,
        balance9: FloatArray
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyColorGradingBitmap(
                mutableArgb8888Bitmap, useCurves, masterLut, redLut, greenLut, blueLut, useBalance, balance9
            )
        }.getOrDefault(false)
    }

    fun tryCompositeMatteBitmaps(
        baseBitmap: Bitmap,
        clipBitmap: Bitmap,
        outMutableBitmap: Bitmap,
        modeOrd: Int
    ): Boolean {
        if (!isNativeAvailable || !outMutableBitmap.isMutable) return false
        if (baseBitmap.config != Bitmap.Config.ARGB_8888 ||
            clipBitmap.config != Bitmap.Config.ARGB_8888 ||
            outMutableBitmap.config != Bitmap.Config.ARGB_8888
        ) return false
        return runCatching {
            nativeCompositeMatteBitmaps(baseBitmap, clipBitmap, outMutableBitmap, modeOrd)
        }.getOrDefault(false)
    }

    fun tryApplyHalftoneFilterBitmap(
        mutableArgb8888Bitmap: Bitmap,
        dotSize: Float,
        angleDeg: Float,
        monochrome: Boolean
    ): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyHalftoneFilterBitmap(mutableArgb8888Bitmap, dotSize, angleDeg, monochrome)
        }.getOrDefault(false)
    }

    fun tryApplyPixelateFilterBitmap(mutableArgb8888Bitmap: Bitmap, blockSize: Int): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyPixelateFilterBitmap(mutableArgb8888Bitmap, blockSize)
        }.getOrDefault(false)
    }

    fun tryApplyCrystallizeFilterBitmap(mutableArgb8888Bitmap: Bitmap, cellSize: Float): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyCrystallizeFilterBitmap(mutableArgb8888Bitmap, cellSize)
        }.getOrDefault(false)
    }

    fun tryApplyChromaticAberrationFilterBitmap(mutableArgb8888Bitmap: Bitmap, offsetPx: Float): Boolean {
        if (!isNativeAvailable || !mutableArgb8888Bitmap.isMutable) return false
        if (mutableArgb8888Bitmap.config != Bitmap.Config.ARGB_8888) return false
        return runCatching {
            nativeApplyChromaticAberrationFilterBitmap(mutableArgb8888Bitmap, offsetPx)
        }.getOrDefault(false)
    }

    fun tryComputeRgbHistogramBitmap(bitmap: Bitmap, out1024: IntArray): Boolean {
        if (!isNativeAvailable || bitmap.config != Bitmap.Config.ARGB_8888 || out1024.size < 1024) return false
        return runCatching {
            nativeComputeRgbHistogramBitmap(bitmap, out1024)
        }.getOrDefault(false)
    }

    fun tryRasterizeLassoMask(polyXy: FloatArray, w: Int, h: Int, outMask: ByteArray): Boolean {
        if (!isNativeAvailable || w <= 0 || h <= 0 || polyXy.size < 6 || outMask.size < w * h) return false
        return runCatching {
            nativeRasterizeLassoMask(polyXy, w, h, outMask)
        }.getOrDefault(false)
    }

    fun tryExtractPhotoPaletteBitmap(bitmap: Bitmap, k: Int): IntArray? {
        if (!isNativeAvailable || bitmap.config != Bitmap.Config.ARGB_8888 || k < 1) return null
        val out = IntArray(k.coerceAtMost(24))
        val count = runCatching {
            nativeExtractPhotoPaletteBitmap(bitmap, out.size, out)
        }.getOrDefault(0)
        return if (count > 0) out.copyOf(count) else null
    }

    fun tryTraceColorContoursEndToEnd(
        pixels: IntArray,
        w: Int,
        h: Int,
        kColors: Int,
        bilateralStrength: Float,
        denoiseMajority: Boolean,
        minComponentPixels: Int,
        smoothPasses: Int,
        cornerDeg: Float,
        rdpMicroEpsilon: Float,
        maxComponents: Int = 420
    ): FloatArray? {
        if (!isNativeAvailable || w <= 0 || h <= 0 || pixels.size < w * h) return null
        return runCatching {
            nativeTraceColorContoursEndToEnd(
                pixels, w, h, kColors, bilateralStrength, denoiseMajority,
                minComponentPixels, smoothPasses, cornerDeg, rdpMicroEpsilon, maxComponents
            )
        }.getOrNull()
    }

    fun tryTraceColorContoursEndToEndBitmap(
        bitmap: Bitmap,
        kColors: Int,
        bilateralStrength: Float,
        denoiseMajority: Boolean,
        minComponentPixels: Int,
        smoothPasses: Int,
        cornerDeg: Float,
        rdpMicroEpsilon: Float,
        maxComponents: Int = 420
    ): FloatArray? {
        if (!isNativeAvailable || bitmap.config != Bitmap.Config.ARGB_8888) return null
        return runCatching {
            nativeTraceColorContoursEndToEndBitmap(
                bitmap, kColors, bilateralStrength, denoiseMajority,
                minComponentPixels, smoothPasses, cornerDeg, rdpMicroEpsilon, maxComponents
            )
        }.getOrNull()
    }

    fun tryQuantizeOrderedBayer(
        pixels: IntArray,
        width: Int,
        height: Int,
        paletteRgb: IntArray,
        outIndices: ByteArray
    ): Boolean {
        if (!isNativeAvailable) return false
        val n = width * height
        if (n <= 0 || pixels.size < n || paletteRgb.size < 256 || outIndices.size < n) return false
        return runCatching {
            nativeQuantizeOrderedBayer(pixels, width, height, paletteRgb, outIndices)
        }.getOrDefault(false)
    }

    fun tryEncodePackBitsRle(input: ByteArray): ByteArray? {
        if (!isNativeAvailable || input.isEmpty()) return null
        return runCatching { nativeEncodePackBitsRle(input) }.getOrNull()
    }

    fun tryCrc32Ieee(initial: Int, data: ByteArray): Int? {
        if (!isNativeAvailable) return null
        return runCatching { nativeCrc32Ieee(initial, data) }.getOrNull()
    }

    fun tryAdler32Fast(initial: Int, data: ByteArray): Int? {
        if (!isNativeAvailable) return null
        return runCatching { nativeAdler32Fast(initial, data) }.getOrNull()
    }

    @JvmStatic
    private external fun nativeApplyLiveHslSplitToneClarityBitmap(
        bitmap: Bitmap, hue8: FloatArray, sat8: FloatArray, lum8: FloatArray, useHsl: Boolean,
        shadowRgb3: FloatArray, highlightRgb3: FloatArray, splitBalance: Float, splitStrength: Float, clarity: Float
    ): Boolean

    @JvmStatic
    private external fun nativeRasterizeMesh3D(
        positions: FloatArray, normals: FloatArray, indices: IntArray,
        mvp16: FloatArray, rotMat9: FloatArray, lightDir3: FloatArray,
        baseColorArgb: Int, materialOrd: Int, roughness: Float, metallic: Float,
        ambient: Float, lightIntensity: Float, outW: Int, outH: Int,
        ssaaScale: Int, backfaceCull: Boolean, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeRasterizeMesh3DBitmap(
        bitmap: Bitmap, positions: FloatArray, normals: FloatArray, indices: IntArray,
        mvp16: FloatArray, rotMat9: FloatArray, lightDir3: FloatArray,
        baseColorArgb: Int, materialOrd: Int, roughness: Float, metallic: Float,
        ambient: Float, lightIntensity: Float, ssaaScale: Int, backfaceCull: Boolean
    ): Boolean

    @JvmStatic
    private external fun nativeRenderSdfInflatePbrBitmap(
        bitmap: Bitmap, maskAlpha: IntArray, albedoRgb: IntArray,
        dhdx: FloatArray, dhdy: FloatArray, seamAo: FloatArray,
        rotMat9: FloatArray, lightDir3: FloatArray, materialOrd: Int,
        roughness: Float, metallic: Float, ambient: Float, lightIntensity: Float, showingBack: Boolean
    ): Boolean

    @JvmStatic
    private external fun nativeApplyColorGradingBitmap(
        bitmap: Bitmap, useCurves: Boolean, masterLut: IntArray, redLut: IntArray,
        greenLut: IntArray, blueLut: IntArray, useBalance: Boolean, balance9: FloatArray
    ): Boolean

    @JvmStatic
    private external fun nativeCompositeMatteBitmaps(
        baseBitmap: Bitmap, clipBitmap: Bitmap, outBitmap: Bitmap, modeOrd: Int
    ): Boolean

    @JvmStatic
    private external fun nativeApplyHalftoneFilterBitmap(
        bitmap: Bitmap, dotSize: Float, angleDeg: Float, monochrome: Boolean
    ): Boolean

    @JvmStatic
    private external fun nativeApplyPixelateFilterBitmap(bitmap: Bitmap, blockSize: Int): Boolean

    @JvmStatic
    private external fun nativeApplyCrystallizeFilterBitmap(bitmap: Bitmap, cellSize: Float): Boolean

    @JvmStatic
    private external fun nativeApplyChromaticAberrationFilterBitmap(bitmap: Bitmap, offsetPx: Float): Boolean

    @JvmStatic
    private external fun nativeComputeRgbHistogramBitmap(bitmap: Bitmap, out1024: IntArray): Boolean

    @JvmStatic
    private external fun nativeRasterizeLassoMask(
        polyXy: FloatArray, w: Int, h: Int, outMask: ByteArray
    ): Boolean

    @JvmStatic
    private external fun nativeExtractPhotoPaletteBitmap(
        bitmap: Bitmap, k: Int, outPalette: IntArray
    ): Int

    @JvmStatic
    private external fun nativeTraceColorContoursEndToEnd(
        pixels: IntArray, w: Int, h: Int, kColors: Int, bilateralStrength: Float,
        denoiseMajority: Boolean, minComponentPixels: Int, smoothPasses: Int,
        cornerDeg: Float, rdpMicroEpsilon: Float, maxComponents: Int
    ): FloatArray?

    @JvmStatic
    private external fun nativeTraceColorContoursEndToEndBitmap(
        bitmap: Bitmap, kColors: Int, bilateralStrength: Float,
        denoiseMajority: Boolean, minComponentPixels: Int, smoothPasses: Int,
        cornerDeg: Float, rdpMicroEpsilon: Float, maxComponents: Int
    ): FloatArray?

    @JvmStatic
    private external fun nativeQuantizeOrderedBayer(
        pixels: IntArray, width: Int, height: Int, paletteRgb: IntArray, outIndices: ByteArray
    ): Boolean

    @JvmStatic
    private external fun nativeEncodePackBitsRle(input: ByteArray): ByteArray?

    @JvmStatic
    private external fun nativeCrc32Ieee(initial: Int, data: ByteArray): Int

    @JvmStatic
    private external fun nativeAdler32Fast(initial: Int, data: ByteArray): Int

    @JvmStatic
    private external fun nativeApplyExtraPhotoFiltersV2(
        pixels: IntArray, w: Int, h: Int,
        sharpenAmount: Float, motionBlurRadius: Float, motionBlurAngle: Float,
        radialBlurAmount: Float, grainAmount: Float, noiseTypeOrd: Int,
        noiseScale: Float, noiseMonochrome: Boolean, outPixels: IntArray
    ): Boolean

    @JvmStatic
    private external fun nativeApplyExtraPhotoFiltersBitmapV2(
        bitmap: Bitmap, sharpenAmount: Float, motionBlurRadius: Float,
        motionBlurAngle: Float, radialBlurAmount: Float, grainAmount: Float,
        noiseTypeOrd: Int, noiseScale: Float, noiseMonochrome: Boolean
    ): Boolean

    @JvmStatic
    private external fun nativeApplyHalftoneFilterColoredBitmap(
        bitmap: Bitmap, dotSize: Float, angleDeg: Float,
        dotColorArgb: Int, paperColorArgb: Int, monochrome: Boolean
    ): Boolean

    @JvmStatic
    private external fun nativeApplyGaussianBlurBitmap(bitmap: Bitmap, radiusPx: Float): Boolean
}
