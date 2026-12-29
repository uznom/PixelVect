package com.example.ui.canvas

import android.graphics.Bitmap
import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.EGLContext
import android.opengl.EGLDisplay
import android.opengl.EGLSurface
import android.opengl.GLES30
import android.opengl.Matrix
import android.os.Handler
import android.os.HandlerThread
import com.example.data.model.Pro3DMaterialPreset
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.IntBuffer
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.max

/**
 * Hardware-accelerated Offscreen OpenGL ES 3.0 PBR Renderer with real 24-bit Z-buffer depth testing
 * and Cook-Torrance GGX fragment shading.
 *
 * Uses built-in Android EGL14 PBuffer + GLES 3.0 FBO with zero third-party dependencies.
 * Composites seamlessly into the existing 2D Android Canvas stack (preserving masks, blend modes,
 * opacity, and PNG/PDF/PSD/GIF export parity).
 *
 * Transparently returns `null` when EGL/GLES 3.0 is unavailable (e.g., headless JVM/Robolectric
 * tests), allowing `True3DStudioEngine` to fall back to the Z-buffered software rasterizer.
 */
object True3DGlRenderer {

    private const val VERTEX_SHADER = """#version 300 es
precision highp float;
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec3 aColor;

uniform mat4 uMvp;
uniform mat3 uNormalMat;

out vec3 vNormal;
out vec3 vColor;
out vec3 vViewPos;

void main() {
    vNormal = normalize(uNormalMat * aNormal);
    vColor = aColor;
    vec4 clipPos = uMvp * vec4(aPos, 1.0);
    vViewPos = clipPos.xyz;
    gl_Position = clipPos;
}
"""

    private const val FRAGMENT_SHADER = """#version 300 es
precision highp float;
in vec3 vNormal;
in vec3 vColor;
in vec3 vViewPos;

uniform vec3 uLightDir;
uniform float uRoughness;
uniform float uMetallic;
uniform float uAmbient;
uniform float uLightIntensity;
uniform int uMaterialPreset;
uniform int uTwoSided;

out vec4 fragColor;

const float PI = 3.14159265359;

float distributionGGX(vec3 N, vec3 H, float roughness) {
    float a = roughness * roughness;
    float a2 = a * a;
    float NdotH = max(dot(N, H), 0.0);
    float NdotH2 = NdotH * NdotH;
    float denom = (NdotH2 * (a2 - 1.0) + 1.0);
    return a2 / max(PI * denom * denom, 0.0001);
}

float geometrySchlickGGX(float NdotV, float roughness) {
    float r = roughness + 1.0;
    float k = (r * r) / 8.0;
    return NdotV / max(NdotV * (1.0 - k) + k, 0.0001);
}

float geometrySmith(vec3 N, vec3 V, vec3 L, float roughness) {
    float NdotV = max(dot(N, V), 0.0);
    float NdotL = max(dot(N, L), 0.0);
    return geometrySchlickGGX(NdotV, roughness) * geometrySchlickGGX(NdotL, roughness);
}

vec3 fresnelSchlick(float cosTheta, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - cosTheta, 0.0, 1.0), 5.0);
}

void main() {
    vec3 N = normalize(vNormal);
    if (uTwoSided != 0 && !gl_FrontFacing) {
        N = -N;
    }
    vec3 V = vec3(0.0, 0.0, 1.0);
    vec3 L = normalize(uLightDir);
    vec3 H = normalize(V + L);
    // Soft cool rim fill light for readable silhouette form
    vec3 L2 = normalize(vec3(-L.x * 0.8, -L.y * 0.4 + 0.4, 0.45));

    float rough = clamp(uRoughness, 0.05, 1.0);
    float metal = clamp(uMetallic, 0.0, 1.0);
    float NdotL = max(dot(N, L), 0.0);
    float NdotL2 = max(dot(N, L2), 0.0);
    float NdotV = max(dot(N, V), 0.0);

    vec3 baseCol = vColor;
    vec3 outCol;

    if (uMaterialPreset == 5) {
        // NEON_EMISSIVE
        float core = 0.78 + NdotV * 0.35;
        float rim = pow(clamp(1.0 - NdotV, 0.0, 1.0), 3.0) * 0.72;
        outCol = baseCol * core + (0.35 + baseCol * 0.65) * rim;
    } else {
        vec3 F0 = mix(vec3(0.04), baseCol, metal);
        float NDF = distributionGGX(N, H, rough);
        float G = geometrySmith(N, V, L, rough);
        vec3 F = fresnelSchlick(max(dot(H, V), 0.0), F0);
        vec3 spec = (NDF * G * F) / max(4.0 * NdotV * NdotL + 0.001, 0.001);
        vec3 kD = (vec3(1.0) - F) * (1.0 - metal);

        // Studio hemisphere + horizon reflection band
        float hemi = 0.5 + 0.5 * N.y;
        float envBand = pow(0.5 + 0.5 * sin(N.y * 4.2 + N.x * 2.1), 1.4);
        vec3 ibl = mix(vec3(0.16, 0.17, 0.22), vec3(0.92, 0.95, 1.0), hemi) * (0.45 + envBand * 0.55);

        if (uMaterialPreset == 2) {
            // METALLIC_CHROME
            vec3 chromeTint = mix(vec3(0.86, 0.91, 0.98), baseCol, 1.0 - metal * 0.7);
            outCol = chromeTint * ibl * (0.55 + NdotL * 0.45) + spec * uLightIntensity * 1.4 + F * 0.38;
        } else if (uMaterialPreset == 3) {
            // BRUSHED_GOLD
            vec3 goldBase = mix(baseCol, vec3(0.96, 0.78, 0.28), metal);
            outCol = goldBase * (uAmbient + NdotL * 0.8 * uLightIntensity + envBand * 0.32)
                + spec * vec3(1.0, 0.88, 0.45) * uLightIntensity * 1.3;
        } else if (uMaterialPreset == 4) {
            // FROSTED_GLASS
            float rim = pow(clamp(1.0 - NdotV, 0.0, 1.0), 3.0);
            outCol = baseCol * (uAmbient + 0.3 + NdotL * 0.55 * uLightIntensity) * 0.78
                + vec3(0.16, 0.20, 0.26)
                + spec * uLightIntensity
                + vec3(0.72, 0.90, 1.0) * rim * 0.62;
        } else if (uMaterialPreset == 1) {
            // GLOSSY_PLASTIC
            outCol = (kD * baseCol / PI) * (NdotL * uLightIntensity * 2.4 + NdotL2 * 0.45)
                + baseCol * uAmbient
                + spec * uLightIntensity * 1.25
                + F * 0.2;
        } else {
            // MATTE_CLAY
            outCol = (baseCol) * (uAmbient + NdotL * 0.85 * uLightIntensity + NdotL2 * 0.22)
                + spec * 0.14 * uLightIntensity;
        }
    }

    // Gentle tone-mapping to keep highlights luminous without harsh clipping
    outCol = outCol / (outCol + vec3(0.45)) * 1.35;
    fragColor = vec4(clamp(outCol, 0.0, 1.0), 1.0);
}
"""

    private var glThread: HandlerThread? = null
    private var glHandler: Handler? = null
    private var initialized = false
    private var glUnavailable = false

    private var eglDisplay: EGLDisplay? = null
    private var eglContext: EGLContext? = null
    private var eglSurface: EGLSurface? = null
    private var program = 0
    private var fbo = 0
    private var colorRb = 0
    private var depthRb = 0
    private var msaaFbo = 0
    private var msaaColorRb = 0
    private var msaaDepthRb = 0
    private var msaaSamples = 0
    private var msaaAvailable = true
    private var maxRbSize = 1536
    private var currentFboW = 0
    private var currentFboH = 0
    private var currentFboMsaa = false

    // Uniform locations
    private var uMvpLoc = -1
    private var uNormalMatLoc = -1
    private var uLightDirLoc = -1
    private var uRoughnessLoc = -1
    private var uMetallicLoc = -1
    private var uAmbientLoc = -1
    private var uLightIntensityLoc = -1
    private var uMaterialPresetLoc = -1
    private var uTwoSidedLoc = -1

    // Reusable GL-thread buffers & matrices (zero per-frame native/heap churn)
    private var readbackBuffer: ByteBuffer? = null
    private var readbackCapacity = 0
    private var glVerifiedNonEmpty = false
    private val projMat = FloatArray(16)
    private val modelMat = FloatArray(16)
    private val mvpMat = FloatArray(16)
    private val normalMat = FloatArray(9)

    // Lightweight GPU mesh VBO/IBO cache (single most recent few meshes)
    private class CachedGpuMesh(
        val key: String,
        val vao: Int,
        val vbo: Int,
        val ibo: Int,
        val indexCount: Int
    )
    private val gpuCache = LinkedHashMap<String, CachedGpuMesh>(8, 0.75f, true)

    @Synchronized
    private fun ensureThread(): Handler? {
        if (glUnavailable) return null
        if (glHandler != null) return glHandler
        return try {
            val thread = HandlerThread("PixelVectGL3D").apply { start() }
            val handler = Handler(thread.looper)
            glThread = thread
            glHandler = handler
            handler
        } catch (_: Throwable) {
            glUnavailable = true
            null
        }
    }

    fun renderMeshToBitmap(
        meshKey: String,
        mesh: True3DMeshBuilder.Mesh3D,
        width: Int,
        height: Int,
        rotMat: True3DStudioEngine.Mat3,
        focalLength: Float,
        worldScale: Float,
        lightDir: True3DStudioEngine.Vec3,
        material: Pro3DMaterialPreset,
        roughness: Float,
        metallic: Float,
        ambient: Float,
        lightIntensity: Float
    ): Bitmap? {
        if (glUnavailable || mesh.triangleCount <= 0) return null
        val handler = ensureThread() ?: return null
        val safeW = width.coerceIn(16, 2048)
        val safeH = height.coerceIn(16, 2048)

        var result: Bitmap? = null
        val latch = CountDownLatch(1)
        handler.post {
            try {
                if (!ensureContextInitialized()) {
                    glUnavailable = true
                    return@post
                }
                val clampedW = safeW.coerceAtMost(maxRbSize)
                val clampedH = safeH.coerceAtMost(maxRbSize)

                val useMsaa = msaaAvailable && msaaSamples >= 2
                val useSsaaFallback = !useMsaa &&
                    clampedW * 2 <= maxRbSize &&
                    clampedH * 2 <= maxRbSize &&
                    (clampedW.toLong() * clampedH.toLong() <= 786_432L)
                val renderW = if (useSsaaFallback) clampedW * 2 else clampedW
                val renderH = if (useSsaaFallback) clampedH * 2 else clampedH
                val effScale = if (useSsaaFallback) worldScale * 2f else worldScale
                val effFocal = if (useSsaaFallback && focalLength > 1f) focalLength * 2f else focalLength

                ensureFboSize(renderW, renderH, useMsaa)
                val gpuMesh = getOrUploadMesh(meshKey, mesh) ?: return@post

                val drawTargetFbo = if (useMsaa && msaaFbo != 0) msaaFbo else fbo
                GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, drawTargetFbo)
                if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                    if (useMsaa) {
                        msaaAvailable = false
                        ensureFboSize(renderW, renderH, false)
                        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                        if (GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER) != GLES30.GL_FRAMEBUFFER_COMPLETE) {
                            glUnavailable = true
                            return@post
                        }
                    } else {
                        glUnavailable = true
                        return@post
                    }
                }
                GLES30.glViewport(0, 0, renderW, renderH)
                GLES30.glClearColor(0f, 0f, 0f, 0f)
                GLES30.glClearDepthf(1f)
                GLES30.glClear(GLES30.GL_COLOR_BUFFER_BIT or GLES30.GL_DEPTH_BUFFER_BIT)
                GLES30.glEnable(GLES30.GL_DEPTH_TEST)
                GLES30.glDepthFunc(GLES30.GL_LESS)
                // Projection maps screen top (-halfH) directly to FBO row 0 so glReadPixels outputs
                // upright Android Bitmap rows without a second CPU flip allocation. GL_CW preserves
                // exact gl_FrontFacing parity for two-sided fragment normal flipping.
                GLES30.glFrontFace(GLES30.GL_CW)
                GLES30.glDisable(GLES30.GL_CULL_FACE)

                GLES30.glUseProgram(program)

                val halfW = renderW * 0.5f
                val halfH = renderH * 0.5f
                val zSpan = max(max(mesh.halfWidth, mesh.halfHeight), mesh.halfDepth) * effScale * 4f + 256f
                Matrix.orthoM(projMat, 0, -halfW, halfW, -halfH, halfH, -zSpan, zSpan)
                if (effFocal > 10f) {
                    projMat[11] = -1f / (effFocal * 1.15f)
                }

                modelMat[0] = rotMat.m00 * effScale; modelMat[1] = rotMat.m10 * effScale; modelMat[2] = rotMat.m20 * effScale; modelMat[3] = 0f
                modelMat[4] = rotMat.m01 * effScale; modelMat[5] = rotMat.m11 * effScale; modelMat[6] = rotMat.m21 * effScale; modelMat[7] = 0f
                modelMat[8] = rotMat.m02 * effScale; modelMat[9] = rotMat.m12 * effScale; modelMat[10] = rotMat.m22 * effScale; modelMat[11] = 0f
                modelMat[12] = 0f; modelMat[13] = 0f; modelMat[14] = 0f; modelMat[15] = 1f
                Matrix.multiplyMM(mvpMat, 0, projMat, 0, modelMat, 0)

                normalMat[0] = rotMat.m00; normalMat[1] = rotMat.m10; normalMat[2] = rotMat.m20
                normalMat[3] = rotMat.m01; normalMat[4] = rotMat.m11; normalMat[5] = rotMat.m21
                normalMat[6] = rotMat.m02; normalMat[7] = rotMat.m12; normalMat[8] = rotMat.m22

                GLES30.glUniformMatrix4fv(uMvpLoc, 1, false, mvpMat, 0)
                GLES30.glUniformMatrix3fv(uNormalMatLoc, 1, false, normalMat, 0)
                GLES30.glUniform3f(uLightDirLoc, lightDir.x, lightDir.y, lightDir.z)
                GLES30.glUniform1f(uRoughnessLoc, roughness)
                GLES30.glUniform1f(uMetallicLoc, metallic)
                GLES30.glUniform1f(uAmbientLoc, ambient)
                GLES30.glUniform1f(uLightIntensityLoc, lightIntensity)
                GLES30.glUniform1i(uMaterialPresetLoc, material.ordinal)
                GLES30.glUniform1i(uTwoSidedLoc, if (mesh.twoSided) 1 else 0)

                GLES30.glBindVertexArray(gpuMesh.vao)
                GLES30.glDrawElements(GLES30.GL_TRIANGLES, gpuMesh.indexCount, GLES30.GL_UNSIGNED_INT, 0)
                GLES30.glBindVertexArray(0)

                // Resolve multisampled FBO into single-sampled FBO for readback
                if (useMsaa && currentFboMsaa && msaaFbo != 0) {
                    GLES30.glBindFramebuffer(GLES30.GL_READ_FRAMEBUFFER, msaaFbo)
                    GLES30.glBindFramebuffer(GLES30.GL_DRAW_FRAMEBUFFER, fbo)
                    GLES30.glBlitFramebuffer(
                        0, 0, renderW, renderH,
                        0, 0, renderW, renderH,
                        GLES30.GL_COLOR_BUFFER_BIT,
                        GLES30.GL_NEAREST
                    )
                    val blitErr = GLES30.glGetError()
                    if (blitErr != GLES30.GL_NO_ERROR) {
                        msaaAvailable = false
                        return@post
                    }
                    GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
                }

                val totalBytes = renderW * renderH * 4
                var buf = readbackBuffer
                if (buf == null || readbackCapacity < totalBytes) {
                    buf = ByteBuffer.allocateDirect(totalBytes).order(ByteOrder.nativeOrder())
                    readbackBuffer = buf
                    readbackCapacity = totalBytes
                }
                buf.position(0)
                buf.limit(totalBytes)
                GLES30.glReadPixels(0, 0, renderW, renderH, GLES30.GL_RGBA, GLES30.GL_UNSIGNED_BYTE, buf)
                if (GLES30.glGetError() != GLES30.GL_NO_ERROR) {
                    glUnavailable = true
                    return@post
                }
                if (!glVerifiedNonEmpty) {
                    // Guard once against stub/virtual EGL drivers that report success but output empty FBO buffers
                    var hasOpaquePixel = false
                    var idx = 3
                    while (idx < totalBytes) {
                        if (buf.get(idx).toInt() != 0) {
                            hasOpaquePixel = true
                            break
                        }
                        idx += 4
                    }
                    if (!hasOpaquePixel) {
                        glUnavailable = true
                        return@post
                    }
                    glVerifiedNonEmpty = true
                }
                buf.position(0)

                val uprightBmp = Bitmap.createBitmap(renderW, renderH, Bitmap.Config.ARGB_8888)
                uprightBmp.copyPixelsFromBuffer(buf)

                if (useSsaaFallback && (renderW != clampedW || renderH != clampedH)) {
                    val scaled = Bitmap.createScaledBitmap(uprightBmp, clampedW, clampedH, true)
                    if (scaled !== uprightBmp) uprightBmp.recycle()
                    result = scaled
                } else {
                    result = uprightBmp
                }
            } catch (_: Throwable) {
                result = null
            } finally {
                latch.countDown()
            }
        }
        try {
            latch.await(2000, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            return null
        }
        return result
    }

    private fun ensureContextInitialized(): Boolean {
        if (initialized) return true
        val disp = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (disp == null || disp == EGL14.EGL_NO_DISPLAY) return false
        eglDisplay = disp
        val version = IntArray(2)
        if (!EGL14.eglInitialize(disp, version, 0, version, 1)) return false

        val configAttribs = intArrayOf(
            EGL14.EGL_RENDERABLE_TYPE, 0x0040, // EGL_OPENGL_ES3_BIT_KHR
            EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT,
            EGL14.EGL_RED_SIZE, 8,
            EGL14.EGL_GREEN_SIZE, 8,
            EGL14.EGL_BLUE_SIZE, 8,
            EGL14.EGL_ALPHA_SIZE, 8,
            EGL14.EGL_DEPTH_SIZE, 24,
            EGL14.EGL_NONE
        )
        val configs = arrayOfNulls<EGLConfig>(1)
        val numConfigs = IntArray(1)
        if (!EGL14.eglChooseConfig(disp, configAttribs, 0, configs, 0, 1, numConfigs, 0) ||
            numConfigs[0] <= 0 ||
            configs[0] == null
        ) {
            return false
        }
        val cfg = configs[0] ?: return false
        val ctxAttribs = intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 3, EGL14.EGL_NONE)
        val ctx = EGL14.eglCreateContext(disp, cfg, EGL14.EGL_NO_CONTEXT, ctxAttribs, 0)
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) return false
        eglContext = ctx

        val pbufAttribs = intArrayOf(EGL14.EGL_WIDTH, 16, EGL14.EGL_HEIGHT, 16, EGL14.EGL_NONE)
        val surf = EGL14.eglCreatePbufferSurface(disp, cfg, pbufAttribs, 0)
        if (surf == null || surf == EGL14.EGL_NO_SURFACE) return false
        eglSurface = surf
        if (!EGL14.eglMakeCurrent(disp, surf, surf, ctx)) return false

        val vs = compileShader(GLES30.GL_VERTEX_SHADER, VERTEX_SHADER)
        val fs = compileShader(GLES30.GL_FRAGMENT_SHADER, FRAGMENT_SHADER)
        if (vs == 0 || fs == 0) return false
        program = GLES30.glCreateProgram()
        GLES30.glAttachShader(program, vs)
        GLES30.glAttachShader(program, fs)
        GLES30.glLinkProgram(program)
        val linked = IntArray(1)
        GLES30.glGetProgramiv(program, GLES30.GL_LINK_STATUS, linked, 0)
        GLES30.glDeleteShader(vs)
        GLES30.glDeleteShader(fs)
        if (linked[0] == 0) return false

        uMvpLoc = GLES30.glGetUniformLocation(program, "uMvp")
        uNormalMatLoc = GLES30.glGetUniformLocation(program, "uNormalMat")
        uLightDirLoc = GLES30.glGetUniformLocation(program, "uLightDir")
        uRoughnessLoc = GLES30.glGetUniformLocation(program, "uRoughness")
        uMetallicLoc = GLES30.glGetUniformLocation(program, "uMetallic")
        uAmbientLoc = GLES30.glGetUniformLocation(program, "uAmbient")
        uLightIntensityLoc = GLES30.glGetUniformLocation(program, "uLightIntensity")
        uMaterialPresetLoc = GLES30.glGetUniformLocation(program, "uMaterialPreset")
        uTwoSidedLoc = GLES30.glGetUniformLocation(program, "uTwoSided")

        val maxSamplesArr = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_SAMPLES, maxSamplesArr, 0)
        msaaSamples = maxSamplesArr[0].coerceIn(0, 4)
        msaaAvailable = msaaSamples >= 2

        val maxRbArr = IntArray(1)
        GLES30.glGetIntegerv(GLES30.GL_MAX_RENDERBUFFER_SIZE, maxRbArr, 0)
        if (maxRbArr[0] >= 512) {
            maxRbSize = maxRbArr[0].coerceAtMost(2048)
        }

        initialized = true
        return true
    }

    private fun ensureFboSize(w: Int, h: Int, withMsaa: Boolean) {
        if (fbo != 0 && currentFboW == w && currentFboH == h && currentFboMsaa == withMsaa) return
        if (fbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(fbo), 0)
            GLES30.glDeleteRenderbuffers(2, intArrayOf(colorRb, depthRb), 0)
            fbo = 0; colorRb = 0; depthRb = 0
        }
        if (msaaFbo != 0) {
            GLES30.glDeleteFramebuffers(1, intArrayOf(msaaFbo), 0)
            GLES30.glDeleteRenderbuffers(2, intArrayOf(msaaColorRb, msaaDepthRb), 0)
            msaaFbo = 0; msaaColorRb = 0; msaaDepthRb = 0
        }

        val fbos = IntArray(1)
        GLES30.glGenFramebuffers(1, fbos, 0)
        fbo = fbos[0]
        val rbs = IntArray(2)
        GLES30.glGenRenderbuffers(2, rbs, 0)
        colorRb = rbs[0]
        depthRb = rbs[1]

        GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, fbo)
        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, colorRb)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_RGBA8, w, h)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, colorRb)

        GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, depthRb)
        GLES30.glRenderbufferStorage(GLES30.GL_RENDERBUFFER, GLES30.GL_DEPTH_COMPONENT24, w, h)
        GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, depthRb)

        var activeMsaa = false
        if (withMsaa && msaaSamples >= 2) {
            val mfbos = IntArray(1)
            GLES30.glGenFramebuffers(1, mfbos, 0)
            val mrbs = IntArray(2)
            GLES30.glGenRenderbuffers(2, mrbs, 0)
            GLES30.glBindFramebuffer(GLES30.GL_FRAMEBUFFER, mfbos[0])
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, mrbs[0])
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, msaaSamples, GLES30.GL_RGBA8, w, h)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_COLOR_ATTACHMENT0, GLES30.GL_RENDERBUFFER, mrbs[0])
            GLES30.glBindRenderbuffer(GLES30.GL_RENDERBUFFER, mrbs[1])
            GLES30.glRenderbufferStorageMultisample(GLES30.GL_RENDERBUFFER, msaaSamples, GLES30.GL_DEPTH_COMPONENT24, w, h)
            GLES30.glFramebufferRenderbuffer(GLES30.GL_FRAMEBUFFER, GLES30.GL_DEPTH_ATTACHMENT, GLES30.GL_RENDERBUFFER, mrbs[1])
            val status = GLES30.glCheckFramebufferStatus(GLES30.GL_FRAMEBUFFER)
            val err = GLES30.glGetError()
            if (status == GLES30.GL_FRAMEBUFFER_COMPLETE && err == GLES30.GL_NO_ERROR) {
                msaaFbo = mfbos[0]
                msaaColorRb = mrbs[0]
                msaaDepthRb = mrbs[1]
                activeMsaa = true
            } else {
                GLES30.glDeleteFramebuffers(1, mfbos, 0)
                GLES30.glDeleteRenderbuffers(2, mrbs, 0)
                msaaAvailable = false
            }
        }

        currentFboW = w
        currentFboH = h
        currentFboMsaa = activeMsaa
    }

    private fun getOrUploadMesh(key: String, mesh: True3DMeshBuilder.Mesh3D): CachedGpuMesh? {
        gpuCache[key]?.let { return it }
        if (gpuCache.size >= 8) {
            val oldest = gpuCache.entries.firstOrNull()
            if (oldest != null) {
                val c = oldest.value
                GLES30.glDeleteVertexArrays(1, intArrayOf(c.vao), 0)
                GLES30.glDeleteBuffers(2, intArrayOf(c.vbo, c.ibo), 0)
                gpuCache.remove(oldest.key)
            }
        }
        val vaos = IntArray(1)
        GLES30.glGenVertexArrays(1, vaos, 0)
        val bufs = IntArray(2)
        GLES30.glGenBuffers(2, bufs, 0)
        val vao = vaos[0]; val vbo = bufs[0]; val ibo = bufs[1]

        val vBuf: FloatBuffer = ByteBuffer.allocateDirect(mesh.vertices.size * 4)
            .order(ByteOrder.nativeOrder()).asFloatBuffer().apply {
                put(mesh.vertices); position(0)
            }
        val iBuf: IntBuffer = ByteBuffer.allocateDirect(mesh.indices.size * 4)
            .order(ByteOrder.nativeOrder()).asIntBuffer().apply {
                put(mesh.indices); position(0)
            }

        val strideBytes = True3DMeshBuilder.VERTEX_STRIDE * 4
        GLES30.glBindVertexArray(vao)
        GLES30.glBindBuffer(GLES30.GL_ARRAY_BUFFER, vbo)
        GLES30.glBufferData(GLES30.GL_ARRAY_BUFFER, mesh.vertices.size * 4, vBuf, GLES30.GL_STATIC_DRAW)
        GLES30.glBindBuffer(GLES30.GL_ELEMENT_ARRAY_BUFFER, ibo)
        GLES30.glBufferData(GLES30.GL_ELEMENT_ARRAY_BUFFER, mesh.indices.size * 4, iBuf, GLES30.GL_STATIC_DRAW)

        GLES30.glEnableVertexAttribArray(0)
        GLES30.glVertexAttribPointer(0, 3, GLES30.GL_FLOAT, false, strideBytes, 0)
        GLES30.glEnableVertexAttribArray(1)
        GLES30.glVertexAttribPointer(1, 3, GLES30.GL_FLOAT, false, strideBytes, 3 * 4)
        GLES30.glEnableVertexAttribArray(2)
        GLES30.glVertexAttribPointer(2, 3, GLES30.GL_FLOAT, false, strideBytes, 6 * 4)
        GLES30.glBindVertexArray(0)

        val entry = CachedGpuMesh(key, vao, vbo, ibo, mesh.indices.size)
        gpuCache[key] = entry
        return entry
    }

    private fun compileShader(type: Int, src: String): Int {
        val sh = GLES30.glCreateShader(type)
        GLES30.glShaderSource(sh, src)
        GLES30.glCompileShader(sh)
        val ok = IntArray(1)
        GLES30.glGetShaderiv(sh, GLES30.GL_COMPILE_STATUS, ok, 0)
        if (ok[0] == 0) {
            GLES30.glDeleteShader(sh)
            return 0
        }
        return sh
    }
}
