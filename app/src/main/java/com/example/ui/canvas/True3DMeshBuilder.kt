package com.example.ui.canvas

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.model.DesignLayer
import com.example.data.model.Pro3DBevelStyle
import com.example.data.model.Pro3DMaterialPreset
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Watertight 3D triangle mesh generator & pure-Kotlin Z-buffered software PBR rasterizer.
 *
 * Eliminates the classic "stacked flat cutouts" artifact caused by 2D Painter's-algorithm
 * quad sorting and un-beveled `Matrix.setPolyToPoly` caps by providing:
 * - Hole-aware ear-clipping cap triangulation (outer contour + inner holes bridged cleanly)
 * - Miter-clamped bevel inset rings (no corner spikes or self-intersections)
 * - Smooth/crease vertex normal generation across rounded bevels and revolved lathes
 * - Solid flat end-caps for partial Revolve Lathe sweeps (< 360°)
 * - True closed double-sided Balloon SDF shell geometry (front + back convex domes stitched at rim)
 * - Per-pixel 32-bit float Z-buffer software rasterizer (fallback for headless/JVM/no-GLES3)
 */
object True3DMeshBuilder {

    /**
     * Packed vertex stride = 9 floats:
     * `[px, py, pz, nx, ny, nz, r, g, b]` in linear-ish 0..1 RGB.
     */
    const val VERTEX_STRIDE = 9

    class Mesh3D(
        val vertices: FloatArray,
        val indices: IntArray,
        val halfWidth: Float,
        val halfHeight: Float,
        val halfDepth: Float,
        val twoSided: Boolean = false
    ) {
        val vertexCount: Int get() = vertices.size / VERTEX_STRIDE
        val triangleCount: Int get() = indices.size / 3
    }

    internal data class Pt2(val x: Float, val y: Float)

    private data class RingInfo(
        val pts: List<Pt2>,
        val signedArea: Float,
        val absArea: Float,
        val holes: MutableList<List<Pt2>> = mutableListOf()
    )

    private class MeshAccumulator {
        private var verts = FloatArray(1024 * VERTEX_STRIDE)
        private var vCount = 0
        private var idxs = IntArray(2048)
        private var iCount = 0

        fun addVertex(
            px: Float, py: Float, pz: Float,
            nx: Float, ny: Float, nz: Float,
            r: Float, g: Float, b: Float
        ): Int {
            val needed = (vCount + 1) * VERTEX_STRIDE
            if (needed > verts.size) {
                verts = verts.copyOf(max(needed, verts.size * 2))
            }
            val off = vCount * VERTEX_STRIDE
            verts[off] = px
            verts[off + 1] = py
            verts[off + 2] = pz
            verts[off + 3] = nx
            verts[off + 4] = ny
            verts[off + 5] = nz
            verts[off + 6] = r
            verts[off + 7] = g
            verts[off + 8] = b
            return vCount++
        }

        fun addTri(a: Int, b: Int, c: Int) {
            if (a == b || b == c || a == c) return
            val needed = iCount + 3
            if (needed > idxs.size) {
                idxs = idxs.copyOf(max(needed, idxs.size * 2))
            }
            idxs[iCount++] = a
            idxs[iCount++] = b
            idxs[iCount++] = c
        }

        fun addQuad(a: Int, b: Int, c: Int, d: Int) {
            addTri(a, b, c)
            addTri(a, c, d)
        }

        fun build(halfW: Float, halfH: Float, halfD: Float, twoSided: Boolean = false): Mesh3D {
            return Mesh3D(
                vertices = verts.copyOf(vCount * VERTEX_STRIDE),
                indices = idxs.copyOf(iCount),
                halfWidth = halfW,
                halfHeight = halfH,
                halfDepth = halfD,
                twoSided = twoSided
            )
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // MODE 1: WATERTIGHT EXTRUDE & BEVEL MESH (HOLE-AWARE CAPS + MITER CLAMPING)
    // ───────────────────────────────────────────────────────────────────────────

    fun buildExtrudeBevelMesh(
        contoursRaw: List<List<Pair<Float, Float>>>,
        cx: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        depth: Float,
        bevelStyle: Pro3DBevelStyle,
        bevelSizeRaw: Float,
        frontColorSampler: (x: Float, y: Float) -> Int,
        sideBaseColor: Int,
        sideEndColor: Int,
        backColor: Int
    ): Mesh3D {
        val acc = MeshAccumulator()
        val halfD = (depth * 0.5f).coerceAtLeast(1f)
        val bevelSize = when (bevelStyle) {
            Pro3DBevelStyle.NONE -> 0f
            else -> bevelSizeRaw.coerceIn(0f, min(depth * 0.36f, min(halfW, halfH) * 0.34f))
        }
        val zProfile = buildBevelProfile(halfD, bevelSize, bevelStyle)
        val frontInset = zProfile.first().first
        val backInset = zProfile.last().first

        // Center contours around (0, 0) in screen Y-down space, flipped to right-handed +Y-up for GL math
        // Note: We keep Y-down convention inside mesh vertices and match in projection so screen orientation matches 2D Canvas identically!
        val centeredRings = contoursRaw.mapNotNull { raw ->
            val cleaned = cleanupClosedContour(raw.map { Pt2(it.first - cx, it.second - cy) })
            if (cleaned.size >= 3) cleaned else null
        }
        if (centeredRings.isEmpty()) {
            return acc.build(halfW, halfH, halfD)
        }

        val groups = classifyOuterAndHoles(centeredRings)

        // Precompute miter-clamped inset rings for every contour across every bevel Z step
        for (group in groups) {
            val outer = group.pts
            val outerIsCcw = group.signedArea < 0f
            // For outer contour in Y-down coords, CCW (signedArea < 0) means outward normal is (dy, -dx)
            val frontOuter = if (frontInset > 0.05f) {
                insetPolygonMiterClamped(outer, frontInset, outwardIsRight = !outerIsCcw)
            } else outer
            val backOuter = if (backInset > 0.05f) {
                insetPolygonMiterClamped(outer, backInset, outwardIsRight = !outerIsCcw)
            } else outer

            val frontHoles = group.holes.map { hole ->
                val holeArea = computeSignedArea(hole)
                val holeIsCcw = holeArea < 0f
                // Hole interior is EMPTY, so shrinking the solid away from the hole moves outward relative to the hole ring
                if (frontInset > 0.05f) {
                    insetPolygonMiterClamped(hole, -frontInset, outwardIsRight = !holeIsCcw)
                } else hole
            }
            val backHoles = group.holes.map { hole ->
                val holeArea = computeSignedArea(hole)
                val holeIsCcw = holeArea < 0f
                if (backInset > 0.05f) {
                    insetPolygonMiterClamped(hole, -backInset, outwardIsRight = !holeIsCcw)
                } else hole
            }

            // 1. Front Cap (actual beveled inner ring, with holes ear-clipped out!)
            val frontTris = triangulateWithHoles(frontOuter, frontHoles)
            for (t in frontTris.indices step 3) {
                val p0 = frontTris[t]
                val p1 = frontTris[t + 1]
                val p2 = frontTris[t + 2]
                val c0 = frontColorSampler(p0.x + cx, p0.y + cy)
                val c1 = frontColorSampler(p1.x + cx, p1.y + cy)
                val c2 = frontColorSampler(p2.x + cx, p2.y + cy)
                val i0 = acc.addVertex(p0.x, p0.y, halfD, 0f, 0f, 1f, redF(c0), greenF(c0), blueF(c0))
                val i1 = acc.addVertex(p1.x, p1.y, halfD, 0f, 0f, 1f, redF(c1), greenF(c1), blueF(c1))
                val i2 = acc.addVertex(p2.x, p2.y, halfD, 0f, 0f, 1f, redF(c2), greenF(c2), blueF(c2))
                // Enforce front (+Z) winding in Y-down space
                val crossZ = (p1.x - p0.x) * (p2.y - p0.y) - (p1.y - p0.y) * (p2.x - p0.x)
                if (crossZ >= 0f) acc.addTri(i0, i1, i2) else acc.addTri(i0, i2, i1)
            }

            // 2. Back Cap (actual back beveled ring, facing -Z)
            val br = redF(backColor)
            val bg = greenF(backColor)
            val bb = blueF(backColor)
            val backTris = triangulateWithHoles(backOuter, backHoles)
            for (t in backTris.indices step 3) {
                val p0 = backTris[t]
                val p1 = backTris[t + 1]
                val p2 = backTris[t + 2]
                val i0 = acc.addVertex(p0.x, p0.y, -halfD, 0f, 0f, -1f, br, bg, bb)
                val i1 = acc.addVertex(p1.x, p1.y, -halfD, 0f, 0f, -1f, br, bg, bb)
                val i2 = acc.addVertex(p2.x, p2.y, -halfD, 0f, 0f, -1f, br, bg, bb)
                val crossZ = (p1.x - p0.x) * (p2.y - p0.y) - (p1.y - p0.y) * (p2.x - p0.x)
                if (crossZ < 0f) acc.addTri(i0, i1, i2) else acc.addTri(i0, i2, i1)
            }

            // 3. Outer & Hole Bevel + Side Walls with crease-split smooth vertex normals
            emitExtrudeWalls(acc, outer, isHole = false, zProfile, depth, halfD, sideBaseColor, sideEndColor, bevelStyle)
            for (hole in group.holes) {
                emitExtrudeWalls(acc, hole, isHole = true, zProfile, depth, halfD, sideBaseColor, sideEndColor, bevelStyle)
            }
        }

        return acc.build(halfW, halfH, halfD + bevelSize, twoSided = false)
    }

    private fun emitExtrudeWalls(
        acc: MeshAccumulator,
        ring: List<Pt2>,
        isHole: Boolean,
        zProfile: List<Pair<Float, Float>>,
        depth: Float,
        halfD: Float,
        sideBaseColor: Int,
        sideEndColor: Int,
        bevelStyle: Pro3DBevelStyle
    ) {
        val n = ring.size
        if (n < 3) return
        val area = computeSignedArea(ring)
        val isCcw = area < 0f
        val outwardIsRight = if (isHole) isCcw else !isCcw

        // Compute rings across Z steps
        val stepRings = zProfile.map { (inset, z) ->
            val actualInset = if (isHole) -inset else inset
            val rPts = if (abs(actualInset) > 0.05f) {
                insetPolygonMiterClamped(ring, actualInset, outwardIsRight = !isCcw)
            } else ring
            rPts to z
        }

        // Precompute smooth vs crease normals at each 2D ring vertex
        val edgeNormals = Array(n) { i ->
            val a = ring[i]
            val b = ring[(i + 1) % n]
            val ex = b.x - a.x
            val ey = b.y - a.y
            val len = sqrt(ex * ex + ey * ey).coerceAtLeast(1e-4f)
            if (outwardIsRight) Pt2(ey / len, -ex / len) else Pt2(-ey / len, ex / len)
        }

        val cosCrease = cos(42.0 * PI / 180.0).toFloat()
        val smoothAround = BooleanArray(n) { i ->
            val prevN = edgeNormals[(i - 1 + n) % n]
            val curN = edgeNormals[i]
            (prevN.x * curN.x + prevN.y * curN.y) >= cosCrease
        }

        val smoothBevel = bevelStyle == Pro3DBevelStyle.ROUND
        val segCount = stepRings.size - 1
        val segOut = FloatArray(segCount)
        val segZ = FloatArray(segCount)
        for (s in 0 until segCount) {
            val dInset = zProfile[s + 1].first - zProfile[s].first
            val dZ = stepRings[s + 1].second - stepRings[s].second
            val nOutComp = -dZ
            val nZComp = -dInset
            val slopeLen = sqrt(nOutComp * nOutComp + nZComp * nZComp).coerceAtLeast(1e-5f)
            segOut[s] = abs(nOutComp) / slopeLen
            val rawZ = (nZComp / slopeLen) * if (nOutComp < 0f) -1f else 1f
            segZ[s] = if (abs(zProfile[s].first - zProfile[s + 1].first) > 0.01f) {
                val midZ = (stepRings[s].second + stepRings[s + 1].second) * 0.5f
                if (midZ >= 0f) abs(rawZ) else -abs(rawZ)
            } else 0f
        }

        // For ROUND bevels, average adjacent segment slopes at each ring vertex so highlights
        // glide continuously across the curved shoulder instead of forming horizontal bands.
        val ringOut = FloatArray(stepRings.size)
        val ringZ = FloatArray(stepRings.size)
        if (smoothBevel && segCount >= 2) {
            for (k in stepRings.indices) {
                when (k) {
                    0 -> {
                        ringOut[k] = 0f
                        ringZ[k] = 1f
                    }
                    stepRings.lastIndex -> {
                        ringOut[k] = 0f
                        ringZ[k] = -1f
                    }
                    else -> {
                        val ax = segOut[k - 1] + segOut[k]
                        val az = segZ[k - 1] + segZ[k]
                        val len = sqrt(ax * ax + az * az).coerceAtLeast(1e-5f)
                        ringOut[k] = ax / len
                        ringZ[k] = az / len
                    }
                }
            }
        }

        for (s in 0 until segCount) {
            val (ringA, zA) = stepRings[s]
            val (ringB, zB) = stepRings[s + 1]
            val progressA = ((halfD - zA) / depth).coerceIn(0f, 1f)
            val progressB = ((halfD - zB) / depth).coerceIn(0f, 1f)
            val colA = lerpColor(sideBaseColor, sideEndColor, progressA)
            val colB = lerpColor(sideBaseColor, sideEndColor, progressB)
            val ra = redF(colA); val ga = greenF(colA); val ba = blueF(colA)
            val rb = redF(colB); val gb = greenF(colB); val bb = blueF(colB)

            val outWeightA = if (smoothBevel && segCount >= 2) ringOut[s] else segOut[s]
            val zWeightA = if (smoothBevel && segCount >= 2) ringZ[s] else segZ[s]
            val outWeightB = if (smoothBevel && segCount >= 2) ringOut[s + 1] else segOut[s]
            val zWeightB = if (smoothBevel && segCount >= 2) ringZ[s + 1] else segZ[s]
            val signedZ = segZ[s]

            for (i in 0 until n) {
                val j = (i + 1) % n
                val a0 = ringA[i]
                val a1 = ringA[j]
                val b0 = ringB[i]
                val b1 = ringB[j]

                val en = edgeNormals[i]
                val ni2 = if (smoothAround[i]) {
                    val prev = edgeNormals[(i - 1 + n) % n]
                    normalize2(prev.x + en.x, prev.y + en.y)
                } else en
                val nj2 = if (smoothAround[j]) {
                    val next = edgeNormals[j]
                    normalize2(en.x + next.x, en.y + next.y)
                } else en

                val n0A = normalize3(ni2.x * outWeightA, ni2.y * outWeightA, zWeightA)
                val n1A = normalize3(nj2.x * outWeightA, nj2.y * outWeightA, zWeightA)
                val n0B = normalize3(ni2.x * outWeightB, ni2.y * outWeightB, zWeightB)
                val n1B = normalize3(nj2.x * outWeightB, nj2.y * outWeightB, zWeightB)

                // Exact face normal cross product for winding consistency
                val v0 = acc.addVertex(a0.x, a0.y, zA, n0A[0], n0A[1], n0A[2], ra, ga, ba)
                val v1 = acc.addVertex(a1.x, a1.y, zA, n1A[0], n1A[1], n1A[2], ra, ga, ba)
                val v2 = acc.addVertex(b1.x, b1.y, zB, n1B[0], n1B[1], n1B[2], rb, gb, bb)
                val v3 = acc.addVertex(b0.x, b0.y, zB, n0B[0], n0B[1], n0B[2], rb, gb, bb)

                // Verify outward winding matches geometric normal
                val e1x = a1.x - a0.x; val e1y = a1.y - a0.y; val e1z = 0f
                val e2x = b0.x - a0.x; val e2y = b0.y - a0.y; val e2z = zB - zA
                val fx = e1y * e2z - e1z * e2y
                val fy = e1z * e2x - e1x * e2z
                val fz = e1x * e2y - e1y * e2x
                if (fx * en.x + fy * en.y + fz * signedZ >= 0f) {
                    acc.addQuad(v0, v1, v2, v3)
                } else {
                    acc.addQuad(v0, v3, v2, v1)
                }
            }
        }
    }

    private fun buildBevelProfile(
        halfD: Float,
        bevelSize: Float,
        style: Pro3DBevelStyle
    ): List<Pair<Float, Float>> {
        if (bevelSize < 0.8f || style == Pro3DBevelStyle.NONE) {
            return listOf(0f to halfD, 0f to -halfD)
        }
        return when (style) {
            Pro3DBevelStyle.CLASSIC -> listOf(
                bevelSize to halfD,
                0f to (halfD - bevelSize),
                0f to (-halfD + bevelSize),
                bevelSize to -halfD
            )
            Pro3DBevelStyle.ROUND -> {
                val arcSteps = 6
                val pts = ArrayList<Pair<Float, Float>>(arcSteps * 2 + 2)
                // Front convex quarter-circle shoulder: (bevelSize, halfD) -> (0, halfD - bevelSize)
                for (k in 0..arcSteps) {
                    val phi = (k.toFloat() / arcSteps) * (PI * 0.5).toFloat()
                    pts.add((bevelSize * (1f - sin(phi))) to ((halfD - bevelSize) + bevelSize * cos(phi)))
                }
                // Back convex quarter-circle shoulder: (0, -halfD + bevelSize) -> (bevelSize, -halfD)
                for (k in 0..arcSteps) {
                    val phi = ((arcSteps - k).toFloat() / arcSteps) * (PI * 0.5).toFloat()
                    pts.add((bevelSize * (1f - sin(phi))) to ((-halfD + bevelSize) - bevelSize * cos(phi)))
                }
                pts
            }
            Pro3DBevelStyle.CHISEL -> listOf(
                (bevelSize * 1.15f) to halfD,
                (bevelSize * 0.55f) to (halfD - bevelSize * 0.26f),
                0f to (halfD - bevelSize * 1.05f),
                0f to (-halfD + bevelSize * 1.05f),
                (bevelSize * 0.55f) to (-halfD + bevelSize * 0.26f),
                (bevelSize * 1.15f) to -halfD
            )
            Pro3DBevelStyle.NONE -> listOf(0f to halfD, 0f to -halfD)
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // MODE 2: DOUBLE-SIDED VOLUMETRIC SDF BALLOON SHELL MESH
    // ───────────────────────────────────────────────────────────────────────────

    internal fun buildBalloonShellMesh(
        field: True3DStudioEngine.SdfGeometryField,
        halfW: Float,
        halfH: Float,
        inflateThickness: Float,
        stepPx: Int = 2,
        inflateBothSides: Boolean = true,
        inflateVolume: Float = 1.0f
    ): Mesh3D {
        val acc = MeshAccumulator()
        val w = field.bmpW
        val h = field.bmpH
        val step = stepPx.coerceIn(1, 5)
        val cols = (w - 1) / step + 1
        val rows = (h - 1) / step + 1
        val cellCount = cols * rows
        val halfT = (inflateThickness * 0.5f).coerceAtLeast(6f)
        val invW = if (w > 1) 1f / (w - 1).toFloat() else 1f
        val invH = if (h > 1) 1f / (h - 1).toFloat() else 1f
        val puffVol = inflateVolume.coerceIn(0.15f, 2.5f)
        val shoulderPower = (1.9f + (puffVol - 0.6f).coerceIn(0f, 1.4f) * 0.75f).coerceIn(1.75f, 2.95f)

        val frontIdx = IntArray(cellCount) { -1 }
        val backIdx = IntArray(cellCount) { -1 }
        val insideCell = BooleanArray(cellCount)
        val normDist = FloatArray(cellCount)
        val heightAt = FloatArray(cellCount)
        val exactNormHeight = field.exactNormHeight

        for (ry in 0 until rows) {
            val py = min(ry * step, h - 1)
            for (rx in 0 until cols) {
                val px = min(rx * step, w - 1)
                val idx = py * w + px
                if (field.maskAlpha[idx] < 16) continue
                insideCell[ry * cols + rx] = true
            }
        }

        if (exactNormHeight != null && exactNormHeight.size == w * h) {
            // Use exact Euclidean Meijster SDF heightfield directly and remap through pneumatic balloon curve
            for (ry in 0 until rows) {
                val py = min(ry * step, h - 1)
                for (rx in 0 until cols) {
                    val ci = ry * cols + rx
                    if (!insideCell[ci]) continue
                    val px = min(rx * step, w - 1)
                    val baseDome = exactNormHeight[py * w + px].coerceIn(0f, 1f)
                    // Recover normalized distance u from circular dome: dome = sqrt(1 - (1 - u)^2)
                    val rim = sqrt((1f - baseDome * baseDome).coerceAtLeast(0f))
                    val u = (1f - rim).coerceIn(0f, 1f)
                    normDist[ci] = u
                    val plumpDome = sqrt((1f - rim.toDouble().pow(shoulderPower.toDouble()).toFloat()).coerceIn(0f, 1f))
                    heightAt[ci] = plumpDome * halfT
                }
            }
        } else {
            // Exact 2-pass Meijster Euclidean Distance Transform (zero octagonal/diamond ridges!)
            val inf = (cols + rows) * (cols + rows)
            val g = IntArray(cellCount)
            for (rx in 0 until cols) {
                var d = if (!insideCell[rx]) 0 else inf
                g[rx] = d
                for (ry in 1 until rows) {
                    val ci = ry * cols + rx
                    d = if (!insideCell[ci]) 0 else min(inf, g[(ry - 1) * cols + rx] + 1)
                    g[ci] = d
                }
                for (ry in rows - 2 downTo 0) {
                    val ci = ry * cols + rx
                    val below = g[(ry + 1) * cols + rx] + 1
                    if (below < g[ci]) g[ci] = below
                }
            }
            val distGrid = FloatArray(cellCount)
            val sArr = IntArray(cols)
            val tArr = IntArray(cols)
            var maxDist = 1f
            for (ry in 0 until rows) {
                val rowOff = ry * cols
                var q = 0
                sArr[0] = 0
                tArr[0] = 0
                for (u in 1 until cols) {
                    val gu = g[rowOff + u].toLong()
                    val guSq = gu * gu
                    while (q >= 0) {
                        val sq = sArr[q].toLong()
                        val tq = tArr[q].toLong()
                        val gsq = g[rowOff + sArr[q]].toLong()
                        val lhs = (tq - sq) * (tq - sq) + gsq * gsq
                        val rhs = (tq - u) * (tq - u) + guSq
                        if (lhs > rhs) q-- else break
                    }
                    if (q < 0) {
                        q = 0
                        sArr[0] = u
                        tArr[0] = 0
                    } else {
                        val sq = sArr[q].toLong()
                        val gsq = g[rowOff + sArr[q]].toLong()
                        val num = u.toLong() * u - sq * sq + guSq - gsq * gsq
                        val den = 2L * (u.toLong() - sq)
                        val sep = if (den > 0L) (num / den).toInt() + 1 else cols
                        if (sep < cols) {
                            q++
                            sArr[q] = u
                            tArr[q] = max(0, sep)
                        }
                    }
                }
                for (u in cols - 1 downTo 0) {
                    while (q > 0 && u < tArr[q]) q--
                    val sq = sArr[q]
                    val dx = (u - sq).toFloat()
                    val dy = g[rowOff + sq].toFloat()
                    val dVal = sqrt(dx * dx + dy * dy)
                    distGrid[rowOff + u] = dVal
                    if (dVal > maxDist) maxDist = dVal
                }
            }
            val invMax = 1f / maxDist.coerceAtLeast(1f)
            for (ci in 0 until cellCount) {
                if (!insideCell[ci]) continue
                val u = (distGrid[ci] * invMax).coerceIn(0f, 1f)
                normDist[ci] = u
                val rim = 1f - u
                val plumpDome = sqrt((1f - rim.toDouble().pow(shoulderPower.toDouble()).toFloat()).coerceIn(0f, 1f))
                heightAt[ci] = plumpDome * halfT
            }
        }

        // Apply 2 passes of masked interior-only [1,2,1]/4 smoothing so thin text stems
        // stay plump and rounded instead of shrinking toward zero at outside edges.
        val scratch = FloatArray(cellCount)
        repeat(2) {
            for (ry in 0 until rows) {
                val row = ry * cols
                for (rx in 0 until cols) {
                    val ci = row + rx
                    if (!insideCell[ci]) {
                        scratch[ci] = 0f
                        continue
                    }
                    var sum = heightAt[ci] * 2f
                    var wt = 2f
                    if (rx > 0 && insideCell[ci - 1]) { sum += heightAt[ci - 1]; wt += 1f }
                    if (rx + 1 < cols && insideCell[ci + 1]) { sum += heightAt[ci + 1]; wt += 1f }
                    scratch[ci] = sum / wt
                }
            }
            for (ry in 0 until rows) {
                val row = ry * cols
                for (rx in 0 until cols) {
                    val ci = row + rx
                    if (!insideCell[ci]) {
                        heightAt[ci] = 0f
                        continue
                    }
                    var sum = scratch[ci] * 2f
                    var wt = 2f
                    if (ry > 0 && insideCell[ci - cols]) { sum += scratch[ci - cols]; wt += 1f }
                    if (ry + 1 < rows && insideCell[ci + cols]) { sum += scratch[ci + cols]; wt += 1f }
                    heightAt[ci] = sum / wt
                }
            }
        }

        // Precompute rounded vertex normals and sub-pixel silhouette positions so boundary edges
        // follow smooth contours and wrap specular highlights like a genuine inflatable balloon.
        val vX = FloatArray(cellCount)
        val vY = FloatArray(cellCount)
        val vNx = FloatArray(cellCount)
        val vNy = FloatArray(cellCount)
        val vNz = FloatArray(cellCount)
        val cellStepWorldX = (step * invW * 2f * halfW).coerceAtLeast(0.5f)
        val cellStepWorldY = (step * invH * 2f * halfH).coerceAtLeast(0.5f)
        val isBoundary = BooleanArray(cellCount)

        for (ry in 0 until rows) {
            val py = min(ry * step, h - 1)
            val yBase = (py * invH - 0.5f) * 2f * halfH
            for (rx in 0 until cols) {
                val ci = ry * cols + rx
                if (!insideCell[ci]) continue
                val px = min(rx * step, w - 1)
                val xBase = (px * invW - 0.5f) * 2f * halfW
                val upOut = ry == 0 || !insideCell[ci - cols]
                val dnOut = ry + 1 >= rows || !insideCell[ci + cols]
                val ltOut = rx == 0 || !insideCell[ci - 1]
                val rtOut = rx + 1 >= cols || !insideCell[ci + 1]
                isBoundary[ci] = upOut || dnOut || ltOut || rtOut

                var xPos = xBase
                var yPos = yBase
                if (isBoundary[ci]) {
                    val pushX = (if (ltOut) 1f else 0f) - (if (rtOut) 1f else 0f)
                    val pushY = (if (upOut) 1f else 0f) - (if (dnOut) 1f else 0f)
                    val aNorm = (field.maskAlpha[py * w + px] / 255f).coerceIn(0f, 1f)
                    val pull = (1f - aNorm) * 0.42f
                    xPos += pushX * pull * cellStepWorldX
                    yPos += pushY * pull * cellStepWorldY
                }
                vX[ci] = xPos
                vY[ci] = yPos

                // Compute smooth balloon gradient using both height difference and distance field slope
                val hL = if (rx > 0 && insideCell[ci - 1]) heightAt[ci - 1] else 0f
                val hR = if (rx + 1 < cols && insideCell[ci + 1]) heightAt[ci + 1] else 0f
                val hU = if (ry > 0 && insideCell[ci - cols]) heightAt[ci - cols] else 0f
                val hD = if (ry + 1 < rows && insideCell[ci + cols]) heightAt[ci + cols] else 0f
                val slopeBoost = (1.55f + puffVol * 0.65f).coerceIn(1.5f, 3.2f)
                var gx = -(hR - hL) / (2f * cellStepWorldX) * slopeBoost
                var gy = -(hD - hU) / (2f * cellStepWorldY) * slopeBoost

                // Near the balloon seam, tilt the normal sharply outward for a true glossy puffy rim!
                val u = normDist[ci]
                val rimWeight = (1f - u * 2.1f).coerceIn(0f, 1f)
                if (rimWeight > 0.01f) {
                    val gLen = sqrt(gx * gx + gy * gy)
                    if (gLen > 1e-4f) {
                        val push = rimWeight * rimWeight * 1.4f
                        gx += (gx / gLen) * push
                        gy += (gy / gLen) * push
                    }
                }

                val nzRaw = (1f - rimWeight * 0.72f).coerceAtLeast(0.18f)
                val nLen = sqrt(gx * gx + gy * gy + nzRaw * nzRaw).coerceAtLeast(1e-5f)
                vNx[ci] = gx / nLen
                vNy[ci] = gy / nLen
                vNz[ci] = nzRaw / nLen
            }
        }

        // Smooth boundary vertex coordinates along the contour (Laplacian 1-pass) to eliminate jagged steps
        val smoothX = vX.copyOf()
        val smoothY = vY.copyOf()
        for (ry in 1 until rows - 1) {
            val row = ry * cols
            for (rx in 1 until cols - 1) {
                val ci = row + rx
                if (!isBoundary[ci]) continue
                var sx = vX[ci] * 2f
                var sy = vY[ci] * 2f
                var wt = 2f
                val neighbors = intArrayOf(ci - 1, ci + 1, ci - cols, ci + cols)
                for (nb in neighbors) {
                    if (isBoundary[nb]) {
                        sx += vX[nb]
                        sy += vY[nb]
                        wt += 1f
                    }
                }
                smoothX[ci] = sx / wt
                smoothY[ci] = sy / wt
            }
        }

        // Emit front (+Z) and back (-Z or flat taut back when inflateBothSides == false)
        for (ry in 0 until rows) {
            val py = min(ry * step, h - 1)
            for (rx in 0 until cols) {
                val ci = ry * cols + rx
                if (!insideCell[ci]) continue
                val px = min(rx * step, w - 1)
                val rgb = field.albedoRgb[py * w + px]
                val cr = redF(rgb); val cg = greenF(rgb); val cb = blueF(rgb)
                // Pin outermost rim cleanly at Z = 0 so front & back domes kiss seamlessly
                val hVal = if (isBoundary[ci]) 0f else heightAt[ci]
                val nx = vNx[ci]; val ny = vNy[ci]; val nz = vNz[ci]
                frontIdx[ci] = acc.addVertex(smoothX[ci], smoothY[ci], hVal, nx, ny, nz, cr, cg, cb)
                if (inflateBothSides) {
                    backIdx[ci] = acc.addVertex(smoothX[ci], smoothY[ci], -hVal, nx, ny, -nz, cr, cg, cb)
                } else {
                    backIdx[ci] = acc.addVertex(smoothX[ci], smoothY[ci], 0f, 0f, 0f, -1f, cr * 0.85f, cg * 0.85f, cb * 0.85f)
                }
            }
        }

        for (ry in 0 until rows - 1) {
            for (rx in 0 until cols - 1) {
                val i00 = ry * cols + rx
                val i10 = i00 + 1
                val i01 = i00 + cols
                val i11 = i01 + 1
                if (frontIdx[i00] >= 0 && frontIdx[i10] >= 0 && frontIdx[i11] >= 0 && frontIdx[i01] >= 0) {
                    acc.addQuad(frontIdx[i00], frontIdx[i10], frontIdx[i11], frontIdx[i01])
                    acc.addQuad(backIdx[i00], backIdx[i01], backIdx[i11], backIdx[i10])
                }
            }
        }

        // Stitch boundary edges between front dome and back dome so side profiles are watertight
        for (ry in 0 until rows - 1) {
            for (rx in 0 until cols - 1) {
                val i00 = ry * cols + rx
                val i10 = i00 + 1
                val i01 = i00 + cols
                if (insideCell[i00] && insideCell[i10]) {
                    val upEmpty = ry == 0 || !insideCell[i00 - cols] || !insideCell[i10 - cols]
                    val dnEmpty = ry + 1 >= rows || !insideCell[i00 + cols] || !insideCell[i10 + cols]
                    if (upEmpty || dnEmpty) {
                        acc.addQuad(frontIdx[i00], backIdx[i00], backIdx[i10], frontIdx[i10])
                    }
                }
                if (insideCell[i00] && insideCell[i01]) {
                    val lEmpty = rx == 0 || !insideCell[i00 - 1] || !insideCell[i01 - 1]
                    val rEmpty = rx + 1 >= cols || !insideCell[i00 + 1] || !insideCell[i01 + 1]
                    if (lEmpty || rEmpty) {
                        acc.addQuad(frontIdx[i00], frontIdx[i01], backIdx[i01], backIdx[i00])
                    }
                }
            }
        }

        return acc.build(halfW, halfH, halfT, twoSided = false)
    }

    // ───────────────────────────────────────────────────────────────────────────
    // MODE 3: INDEXED 360° REVOLVE LATHE MESH (+ SOLID END-CAPS FOR PARTIAL SWEEP)
    // ───────────────────────────────────────────────────────────────────────────

    fun buildRevolveLatheMesh(
        contoursRaw: List<List<Pair<Float, Float>>>,
        axisX: Float,
        cy: Float,
        halfW: Float,
        halfH: Float,
        sweepDeg: Float,
        segments: Int,
        baseColor: Int,
        endCapColor: Int
    ): Mesh3D {
        val acc = MeshAccumulator()
        val safeSweep = sweepDeg.coerceIn(20f, 360f)
        val sweepRad = (safeSweep * PI / 180.0).toFloat()
        val isClosed360 = safeSweep >= 355f
        val segs = segments.coerceIn(12, 96)
        val cr = redF(baseColor); val cg = greenF(baseColor); val cb = blueF(baseColor)
        val er = redF(endCapColor); val eg = greenF(endCapColor); val eb = blueF(endCapColor)

        val profiles = contoursRaw.mapNotNull { raw ->
            val p = cleanupClosedContour(raw.map { Pt2(it.first - axisX, it.second - cy) })
            if (p.size >= 3) p else null
        }
        if (profiles.isEmpty()) return acc.build(halfW, halfH, halfW)

        var maxR = 1f
        for (profile in profiles) {
            val n = profile.size
            val signed = computeSignedArea(profile)
            val outwardSign = if (signed >= 0f) 1f else -1f

            // Compute smooth 2D profile normals
            val pNorm = Array(n) { i ->
                val prev = profile[(i - 1 + n) % n]
                val next = profile[(i + 1) % n]
                val tx = next.x - prev.x
                val ty = next.y - prev.y
                val len = sqrt(tx * tx + ty * ty).coerceAtLeast(1e-4f)
                Pt2((ty / len) * outwardSign, (-tx / len) * outwardSign)
            }

            val ringIds = Array(segs + 1) { s ->
                val theta = (s.toFloat() / segs.toFloat()) * sweepRad
                val cosT = cos(theta)
                val sinT = sin(theta)
                IntArray(n) { i ->
                    val r = profile[i].x
                    val y = profile[i].y
                    maxR = max(maxR, abs(r))
                    val px = r * cosT
                    val pz = r * sinT
                    val nr = pNorm[i].x
                    val ny = pNorm[i].y
                    val nVec = normalize3(nr * cosT, ny, nr * sinT)
                    acc.addVertex(px, y, pz, nVec[0], nVec[1], nVec[2], cr, cg, cb)
                }
            }

            for (s in 0 until segs) {
                val rA = ringIds[s]
                val rB = ringIds[s + 1]
                for (i in 0 until n) {
                    val j = (i + 1) % n
                    acc.addQuad(rA[i], rA[j], rB[j], rB[i])
                }
            }

            // Solid cut-away end caps for partial sweeps (< 355°) so the object is never paper-thin!
            if (!isClosed360) {
                val capTris = earClipSimple(profile)
                // Start cap (theta = 0, facing -Z)
                for (t in capTris.indices step 3) {
                    val p0 = capTris[t]; val p1 = capTris[t + 1]; val p2 = capTris[t + 2]
                    val i0 = acc.addVertex(p0.x, p0.y, 0f, 0f, 0f, -1f, er, eg, eb)
                    val i1 = acc.addVertex(p1.x, p1.y, 0f, 0f, 0f, -1f, er, eg, eb)
                    val i2 = acc.addVertex(p2.x, p2.y, 0f, 0f, 0f, -1f, er, eg, eb)
                    acc.addTri(i0, i2, i1)
                }
                // End cap (theta = sweepRad)
                val cosE = cos(sweepRad)
                val sinE = sin(sweepRad)
                val nEnd = normalize3(-sinE, 0f, cosE)
                for (t in capTris.indices step 3) {
                    val p0 = capTris[t]; val p1 = capTris[t + 1]; val p2 = capTris[t + 2]
                    val i0 = acc.addVertex(p0.x * cosE, p0.y, p0.x * sinE, nEnd[0], nEnd[1], nEnd[2], er, eg, eb)
                    val i1 = acc.addVertex(p1.x * cosE, p1.y, p1.x * sinE, nEnd[0], nEnd[1], nEnd[2], er, eg, eb)
                    val i2 = acc.addVertex(p2.x * cosE, p2.y, p2.x * sinE, nEnd[0], nEnd[1], nEnd[2], er, eg, eb)
                    acc.addTri(i0, i1, i2)
                }
            }
        }

        return acc.build(max(halfW, maxR), halfH, maxR, twoSided = !isClosed360)
    }

    // ───────────────────────────────────────────────────────────────────────────
    // PURE-KOTLIN Z-BUFFERED SOFTWARE PBR TRIANGLE RASTERIZER (FALLBACK / JVM)
    // ───────────────────────────────────────────────────────────────────────────

    fun rasterizeMeshSoftware(
        mesh: Mesh3D,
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
        lightIntensity: Float,
        supersample: Boolean = false
    ): Bitmap {
        val outW = width.coerceIn(16, 1536)
        val outH = height.coerceIn(16, 1536)
        val useSsaa = supersample && outW <= 1024 && outH <= 1024 && (outW.toLong() * outH.toLong() <= 786_432L)
        val ssScale = if (useSsaa) 2 else 1
        val w = outW * ssScale
        val h = outH * ssScale
        val totalPixels = w * h
        val effScale = worldScale * ssScale
        val effFocal = if (focalLength > 1f) focalLength * ssScale else 0f

        // Zero-copy Rust parallel PBR triangle rasterizer fast path for uniform-color meshes
        if (com.example.nativecore.NativePixelVectBridge.supportsZeroCopyBitmap &&
            mesh.vertexCount > 0 && mesh.indices.size >= 3
        ) {
            val verts = mesh.vertices
            val vCount = mesh.vertexCount
            val r0 = verts[6]; val g0 = verts[7]; val b0 = verts[8]
            var uniformColor = true
            var vi = 1
            while (vi < vCount) {
                val off = vi * VERTEX_STRIDE
                if (abs(verts[off + 6] - r0) > 0.01f ||
                    abs(verts[off + 7] - g0) > 0.01f ||
                    abs(verts[off + 8] - b0) > 0.01f
                ) {
                    uniformColor = false
                    break
                }
                vi++
            }
            if (uniformColor) {
                val m00 = rotMat.m00; val m01 = rotMat.m01; val m02 = rotMat.m02
                val m10 = rotMat.m10; val m11 = rotMat.m11; val m12 = rotMat.m12
                val m20 = rotMat.m20; val m21 = rotMat.m21; val m22 = rotMat.m22
                val positions = FloatArray(vCount * 3)
                val normals = FloatArray(vCount * 3)
                val maxSafePz = if (effFocal > 1f) effFocal * 0.78f else Float.POSITIVE_INFINITY
                var allInFront = true
                for (i in 0 until vCount) {
                    val off = i * VERTEX_STRIDE
                    val vx = verts[off]
                    val vy = verts[off + 1]
                    val vz = verts[off + 2]
                    if (effFocal > 1f) {
                        val pz = (m20 * vx + m21 * vy + m22 * vz) * effScale
                        if (pz >= maxSafePz) {
                            allInFront = false
                            break
                        }
                    }
                    val pOff = i * 3
                    positions[pOff] = vx
                    positions[pOff + 1] = vy
                    positions[pOff + 2] = vz
                    normals[pOff] = verts[off + 3]
                    normals[pOff + 1] = verts[off + 4]
                    normals[pOff + 2] = verts[off + 5]
                }
                if (allInFront) {
                    val rx = (2f * effScale) / w.toFloat()
                    val ry = (-2f * effScale) / h.toFloat()
                    val rz = -0.5f
                    val rw = if (effFocal > 1f) -effScale / effFocal else 0f
                    // Column-major MVP matching Kotlin screen-space projection with negated Z for Rust `< z` depth test
                    val mvp16 = floatArrayOf(
                        rx * m00, ry * m10, rz * m20, rw * m20,
                        rx * m01, ry * m11, rz * m21, rw * m21,
                        rx * m02, ry * m12, rz * m22, rw * m22,
                        0f, 0f, 0f, 1f
                    )
                    val rotMat9 = floatArrayOf(
                        m00, m01, m02,
                        m10, m11, m12,
                        m20, m21, m22
                    )
                    val baseColorArgb = (0xFF shl 24) or
                        ((r0.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 16) or
                        ((g0.coerceIn(0f, 1f) * 255f + 0.5f).toInt() shl 8) or
                        (b0.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
                    val outBmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    val ok = com.example.nativecore.NativePixelVectBridge.tryRasterizeMesh3DBitmap(
                        mutableArgb8888Bitmap = outBmp,
                        positions = positions,
                        normals = normals,
                        indices = mesh.indices,
                        mvp16 = mvp16,
                        rotMat9 = rotMat9,
                        lightDir3 = floatArrayOf(lightDir.x, lightDir.y, lightDir.z),
                        baseColorArgb = baseColorArgb,
                        materialOrd = material.ordinal,
                        roughness = roughness.coerceIn(0.04f, 1f),
                        metallic = metallic.coerceIn(0f, 1f),
                        ambient = ambient,
                        lightIntensity = lightIntensity,
                        ssaaScale = ssScale,
                        backfaceCull = false
                    )
                    if (ok) return outBmp
                    outBmp.recycle()
                }
            }
        }

        val pixels = StudioMemoryPool.obtainIntArray(totalPixels, zeroFill = true)
        val zBuf = StudioMemoryPool.obtainFloatArray(totalPixels)

        try {
            val verts = mesh.vertices
            val idxs = mesh.indices
            val vCount = mesh.vertexCount

            // Zero-allocation vertex transformation
            val sx = FloatArray(vCount)
            val sy = FloatArray(vCount)
            val sz = FloatArray(vCount)
            val rnx = FloatArray(vCount)
            val rny = FloatArray(vCount)
            val rnz = FloatArray(vCount)
            val cx = w * 0.5f
            val cy = h * 0.5f
            val m00 = rotMat.m00; val m01 = rotMat.m01; val m02 = rotMat.m02
            val m10 = rotMat.m10; val m11 = rotMat.m11; val m12 = rotMat.m12
            val m20 = rotMat.m20; val m21 = rotMat.m21; val m22 = rotMat.m22
            val minFocalDenom = effFocal * 0.22f

            for (i in 0 until vCount) {
                val off = i * VERTEX_STRIDE
                val vx = verts[off] * effScale
                val vy = verts[off + 1] * effScale
                val vz = verts[off + 2] * effScale
                val px = m00 * vx + m01 * vy + m02 * vz
                val py = m10 * vx + m11 * vy + m12 * vz
                val pz = m20 * vx + m21 * vy + m22 * vz

                val nx0 = verts[off + 3]
                val ny0 = verts[off + 4]
                val nz0 = verts[off + 5]
                val tnx = m00 * nx0 + m01 * ny0 + m02 * nz0
                val tny = m10 * nx0 + m11 * ny0 + m12 * nz0
                val tnz = m20 * nx0 + m21 * ny0 + m22 * nz0
                val nInv = 1f / sqrt(tnx * tnx + tny * tny + tnz * tnz).coerceAtLeast(1e-5f)

                val sc = if (effFocal > 1f) effFocal / (effFocal - pz).coerceAtLeast(minFocalDenom) else 1f
                sx[i] = cx + px * sc
                sy[i] = cy + py * sc
                sz[i] = pz
                rnx[i] = tnx * nInv
                rny[i] = tny * nInv
                rnz[i] = tnz * nInv
            }

            // Pre-cull and pack visible triangles for lock-free multi-core scanline-band rasterization
            val maxTris = idxs.size / 3
            val triI0 = IntArray(maxTris)
            val triI1 = IntArray(maxTris)
            val triI2 = IntArray(maxTris)
            val triMinX = IntArray(maxTris)
            val triMaxX = IntArray(maxTris)
            val triMinY = IntArray(maxTris)
            val triMaxY = IntArray(maxTris)
            val triInvArea = FloatArray(maxTris)
            val triNSign = FloatArray(maxTris)
            var activeTris = 0

            val twoSided = mesh.twoSided
            for (t in idxs.indices step 3) {
                val i0 = idxs[t]; val i1 = idxs[t + 1]; val i2 = idxs[t + 2]
                val x0 = sx[i0]; val y0 = sy[i0]
                val x1 = sx[i1]; val y1 = sy[i1]
                val x2 = sx[i2]; val y2 = sy[i2]

                val area2 = (x1 - x0) * (y2 - y0) - (y1 - y0) * (x2 - x0)
                if (abs(area2) < 0.01f) continue
                val flipNormal = area2 < 0f
                if (flipNormal && !twoSided) {
                    val avgNz = (rnz[i0] + rnz[i1] + rnz[i2]) * 0.333f
                    if (avgNz < -0.25f) continue
                }

                val minX = max(0, floorInt(min(x0, min(x1, x2))))
                val maxX = min(w - 1, ceilInt(max(x0, max(x1, x2))))
                val minY = max(0, floorInt(min(y0, min(y1, y2))))
                val maxY = min(h - 1, ceilInt(max(y0, max(y1, y2))))
                if (minX > maxX || minY > maxY) continue

                triI0[activeTris] = i0
                triI1[activeTris] = i1
                triI2[activeTris] = i2
                triMinX[activeTris] = minX
                triMaxX[activeTris] = maxX
                triMinY[activeTris] = minY
                triMaxY[activeTris] = maxY
                triInvArea[activeTris] = 1f / area2
                triNSign[activeTris] = if (flipNormal && twoSided) -1f else 1f
                activeTris++
            }

            // Precompute lighting invariants once outside the pixel loop
            val lx = lightDir.x; val ly = lightDir.y; val lz = lightDir.z
            val hxRaw = lx; val hyRaw = ly; val hzRaw = lz + 1f
            val hInv = 1f / sqrt(hxRaw * hxRaw + hyRaw * hyRaw + hzRaw * hzRaw).coerceAtLeast(1e-5f)
            val hx = hxRaw * hInv; val hy = hyRaw * hInv; val hz = hzRaw * hInv
            val matOrd = material.ordinal
            val safeRough = roughness.coerceIn(0.04f, 1f)
            val safeMetal = metallic.coerceIn(0f, 1f)
            val oneMinusR = 1f - safeRough
            val shininess = 2f + oneMinusR * oneMinusR * 96f

            // Disjoint horizontal scanline bands -> parallel across all CPU cores with zero Z-buffer races
            OfflineParallelCompute.parallelRows(0, h, w, minPixels = 8_192) { bandStartY, bandEndY ->
                // Clear this band's Z-buffer slice in parallel
                java.util.Arrays.fill(zBuf, bandStartY * w, bandEndY * w, Float.NEGATIVE_INFINITY)

                val bandMaxY = bandEndY - 1
                for (ti in 0 until activeTris) {
                    val tMaxY = triMaxY[ti]
                    if (tMaxY < bandStartY) continue
                    val tMinY = triMinY[ti]
                    if (tMinY > bandMaxY) continue

                    val i0 = triI0[ti]; val i1 = triI1[ti]; val i2 = triI2[ti]
                    val x0 = sx[i0]; val y0 = sy[i0]; val z0 = sz[i0]
                    val x1 = sx[i1]; val y1 = sy[i1]; val z1 = sz[i1]
                    val x2 = sx[i2]; val y2 = sy[i2]; val z2 = sz[i2]
                    val invArea = triInvArea[ti]
                    val nSign = triNSign[ti]
                    val minX = triMinX[ti]
                    val maxX = triMaxX[ti]
                    val yStart = max(tMinY, bandStartY)
                    val yEnd = min(tMaxY, bandMaxY)

                    val o0 = i0 * VERTEX_STRIDE
                    val o1 = i1 * VERTEX_STRIDE
                    val o2 = i2 * VERTEX_STRIDE
                    val r0 = verts[o0 + 6]; val g0 = verts[o0 + 7]; val b0 = verts[o0 + 8]
                    val r1 = verts[o1 + 6]; val g1 = verts[o1 + 7]; val b1 = verts[o1 + 8]
                    val r2 = verts[o2 + 6]; val g2 = verts[o2 + 7]; val b2 = verts[o2 + 8]
                    val nx0 = rnx[i0] * nSign; val ny0 = rny[i0] * nSign; val nz0 = rnz[i0] * nSign
                    val nx1 = rnx[i1] * nSign; val ny1 = rny[i1] * nSign; val nz1 = rnz[i1] * nSign
                    val nx2 = rnx[i2] * nSign; val ny2 = rny[i2] * nSign; val nz2 = rnz[i2] * nSign

                    // Incremental barycentric step deltas
                    val dw0dx = (y1 - y2) * invArea
                    val dw1dx = (y2 - y0) * invArea
                    val dw0dy = (x2 - x1) * invArea
                    val dw1dy = (x0 - x2) * invArea

                    val startFx = minX + 0.5f
                    val startFy = yStart + 0.5f
                    var w0Row = ((x1 - startFx) * (y2 - startFy) - (y1 - startFy) * (x2 - startFx)) * invArea
                    var w1Row = ((x2 - startFx) * (y0 - startFy) - (y2 - startFy) * (x0 - startFx)) * invArea

                    for (py in yStart..yEnd) {
                        var w0 = w0Row
                        var w1 = w1Row
                        val row = py * w
                        for (px in minX..maxX) {
                            val w2 = 1f - w0 - w1
                            if (w0 >= -0.001f && w1 >= -0.001f && w2 >= -0.001f) {
                                val pz = w0 * z0 + w1 * z1 + w2 * z2
                                val pIdx = row + px
                                if (pz > zBuf[pIdx]) {
                                    zBuf[pIdx] = pz
                                    val nx = w0 * nx0 + w1 * nx1 + w2 * nx2
                                    val ny = w0 * ny0 + w1 * ny1 + w2 * ny2
                                    val nz = w0 * nz0 + w1 * nz1 + w2 * nz2
                                    val nInv = 1f / sqrt(nx * nx + ny * ny + nz * nz).coerceAtLeast(1e-5f)
                                    val cr = (w0 * r0 + w1 * r1 + w2 * r2).coerceIn(0f, 1f)
                                    val cg = (w0 * g0 + w1 * g1 + w2 * g2).coerceIn(0f, 1f)
                                    val cb = (w0 * b0 + w1 * b1 + w2 * b2).coerceIn(0f, 1f)

                                    pixels[pIdx] = True3DStudioEngine.evaluatePbrScalar(
                                        r = cr, g = cg, b = cb,
                                        nx = nx * nInv, ny = ny * nInv, nz = nz * nInv,
                                        lx = lx, ly = ly, lz = lz,
                                        hx = hx, hy = hy, hz = hz,
                                        materialOrd = matOrd,
                                        safeRough = safeRough,
                                        safeMetal = safeMetal,
                                        shininess = shininess,
                                        ambient = ambient,
                                        lightIntensity = lightIntensity
                                    )
                                }
                            }
                            w0 += dw0dx
                            w1 += dw1dx
                        }
                        w0Row += dw0dy
                        w1Row += dw1dy
                    }
                }
            }

            if (useSsaa) {
                val outPixels = StudioMemoryPool.obtainIntArray(outW * outH, zeroFill = true)
                try {
                    OfflineParallelCompute.parallelRows(0, outH, outW, minPixels = 8_192) { oyStart, oyEnd ->
                        for (oy in oyStart until oyEnd) {
                            val r0 = (oy * 2) * w
                            val r1 = r0 + w
                            val outRow = oy * outW
                            for (ox in 0 until outW) {
                                val sx0 = ox * 2
                                val p0 = pixels[r0 + sx0]
                                val p1 = pixels[r0 + sx0 + 1]
                                val p2 = pixels[r1 + sx0]
                                val p3 = pixels[r1 + sx0 + 1]

                                val a0 = (p0 ushr 24) and 0xFF
                                val a1 = (p1 ushr 24) and 0xFF
                                val a2 = (p2 ushr 24) and 0xFF
                                val a3 = (p3 ushr 24) and 0xFF
                                val aSum = a0 + a1 + a2 + a3
                                if (aSum == 0) continue

                                val rSum = ((p0 ushr 16) and 0xFF) * a0 +
                                    ((p1 ushr 16) and 0xFF) * a1 +
                                    ((p2 ushr 16) and 0xFF) * a2 +
                                    ((p3 ushr 16) and 0xFF) * a3
                                val gSum = ((p0 ushr 8) and 0xFF) * a0 +
                                    ((p1 ushr 8) and 0xFF) * a1 +
                                    ((p2 ushr 8) and 0xFF) * a2 +
                                    ((p3 ushr 8) and 0xFF) * a3
                                val bSum = (p0 and 0xFF) * a0 +
                                    (p1 and 0xFF) * a1 +
                                    (p2 and 0xFF) * a2 +
                                    (p3 and 0xFF) * a3

                                val halfA = aSum ushr 1
                                val outA = (aSum + 2) ushr 2
                                val outR = (rSum + halfA) / aSum
                                val outG = (gSum + halfA) / aSum
                                val outB = (bSum + halfA) / aSum
                                outPixels[outRow + ox] = (outA shl 24) or (outR shl 16) or (outG shl 8) or outB
                            }
                        }
                    }
                    val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                    bmp.setPixels(outPixels, 0, outW, 0, 0, outW, outH)
                    return bmp
                } finally {
                    StudioMemoryPool.recycleIntArray(outPixels)
                }
            }

            val bmp = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
            bmp.setPixels(pixels, 0, outW, 0, 0, outW, outH)
            return bmp
        } finally {
            StudioMemoryPool.recycleIntArray(pixels)
            StudioMemoryPool.recycleFloatArray(zBuf)
        }
    }

    // ───────────────────────────────────────────────────────────────────────────
    // GEOMETRY HELPERS: MITER-CLAMPED INSET & HOLE-AWARE EAR CLIPPING
    // ───────────────────────────────────────────────────────────────────────────

    internal fun insetPolygonMiterClamped(
        pts: List<Pt2>,
        inset: Float,
        outwardIsRight: Boolean
    ): List<Pt2> {
        val n = pts.size
        if (n < 3 || abs(inset) < 0.01f) return pts
        val maxMiter = abs(inset) * 2.2f
        val out = ArrayList<Pt2>(n)
        for (i in 0 until n) {
            val prev = pts[(i - 1 + n) % n]
            val cur = pts[i]
            val next = pts[(i + 1) % n]

            val e1x = cur.x - prev.x
            val e1y = cur.y - prev.y
            val e2x = next.x - cur.x
            val e2y = next.y - cur.y
            val e1 = normalize2(e1x, e1y)
            val e2 = normalize2(e2x, e2y)
            // Inward normals point opposite to outward normals
            val n1 = if (outwardIsRight) Pt2(-e1.y, e1.x) else Pt2(e1.y, -e1.x)
            val n2 = if (outwardIsRight) Pt2(-e2.y, e2.x) else Pt2(e2.y, -e2.x)

            val bx = n1.x + n2.x
            val by = n1.y + n2.y
            val bLen = sqrt(bx * bx + by * by)
            if (bLen < 0.05f) {
                val safeIn = inset.coerceIn(-maxMiter, maxMiter)
                out.add(Pt2(cur.x + n1.x * safeIn, cur.y + n1.y * safeIn))
            } else {
                val bnx = bx / bLen
                val bny = by / bLen
                val dot = (bnx * n1.x + bny * n1.y).coerceAtLeast(0.30f)
                val miterLen = (inset / dot).coerceIn(-maxMiter, maxMiter)
                out.add(Pt2(cur.x + bnx * miterLen, cur.y + bny * miterLen))
            }
        }

        // Collapse any short edge whose inset direction inverted relative to the original contour
        // so sharp tips and narrow text stems never form flipped/self-crossing bevel quads.
        val stabilized = out.toMutableList()
        for (i in 0 until n) {
            val j = (i + 1) % n
            val origDx = pts[j].x - pts[i].x
            val origDy = pts[j].y - pts[i].y
            val newDx = stabilized[j].x - stabilized[i].x
            val newDy = stabilized[j].y - stabilized[i].y
            if (origDx * newDx + origDy * newDy < 0f) {
                val mx = (stabilized[i].x + stabilized[j].x) * 0.5f
                val my = (stabilized[i].y + stabilized[j].y) * 0.5f
                stabilized[i] = Pt2(mx, my)
                stabilized[j] = Pt2(mx, my)
            }
        }
        return stabilized
    }

    private fun classifyOuterAndHoles(rings: List<List<Pt2>>): List<RingInfo> {
        val infos = rings.map { r ->
            val sa = computeSignedArea(r)
            RingInfo(r, sa, abs(sa))
        }.sortedByDescending { it.absArea }

        val outers = mutableListOf<RingInfo>()
        for (i in infos.indices) {
            val cur = infos[i]
            val sample = cur.pts.first()
            var enclosingIdx = -1
            var depth = 0
            for (j in 0 until i) {
                if (pointInPolygon(sample, infos[j].pts)) {
                    depth++
                    enclosingIdx = j
                }
            }
            if (depth % 2 == 1 && enclosingIdx >= 0) {
                infos[enclosingIdx].holes.add(cur.pts)
            } else {
                outers.add(cur)
            }
        }
        return outers
    }

    internal fun triangulateWithHoles(outer: List<Pt2>, holes: List<List<Pt2>>): List<Pt2> {
        val cleanOuter = cleanupClosedContour(outer)
        if (cleanOuter.size < 3) return emptyList()
        var merged = if (computeSignedArea(cleanOuter) < 0f) cleanOuter.reversed() else cleanOuter.toList()

        // Sort holes by rightmost X descending for clean non-crossing bridges
        val sortedHoles = holes
            .map { cleanupClosedContour(it) }
            .filter { it.size >= 3 }
            .map { h -> if (computeSignedArea(h) > 0f) h.reversed() else h }
            .sortedByDescending { h -> h.maxOf { it.x } }

        for (hole in sortedHoles) {
            merged = bridgeHoleIntoOuter(merged, hole)
        }
        return earClipSimple(merged)
    }

    private fun bridgeHoleIntoOuter(outer: List<Pt2>, hole: List<Pt2>): List<Pt2> {
        var maxIdx = 0
        for (i in 1 until hole.size) {
            if (hole[i].x > hole[maxIdx].x) maxIdx = i
        }
        val m = hole[maxIdx]
        var bestOuterIdx = 0
        var bestDistSq = Float.MAX_VALUE

        for (i in outer.indices) {
            val o = outer[i]
            if (o.x < m.x - 1e-3f) continue
            val dx = o.x - m.x
            val dy = o.y - m.y
            val d2 = dx * dx + dy * dy
            if (d2 < bestDistSq) {
                bestDistSq = d2
                bestOuterIdx = i
            }
        }

        val combined = ArrayList<Pt2>(outer.size + hole.size + 2)
        for (i in 0..bestOuterIdx) combined.add(outer[i])
        for (i in 0 until hole.size) combined.add(hole[(maxIdx + i) % hole.size])
        combined.add(hole[maxIdx])
        for (i in bestOuterIdx until outer.size) combined.add(outer[i])
        return combined
    }

    private fun earClipSimple(polyIn: List<Pt2>): List<Pt2> {
        if (polyIn.size < 3) return emptyList()
        val poly = ArrayList(if (computeSignedArea(polyIn) < 0f) polyIn.reversed() else polyIn)
        val tris = ArrayList<Pt2>((poly.size - 2) * 3)
        var guard = poly.size * poly.size + 64

        while (poly.size > 3 && guard-- > 0) {
            // Strip any consecutive duplicate or zero-area collinear spike left by hole bridging or bevel collapse
            var removedDegenerate = false
            var k = 0
            while (k < poly.size && poly.size > 3) {
                val nCur = poly.size
                val prev = poly[(k - 1 + nCur) % nCur]
                val cur = poly[k]
                val next = poly[(k + 1) % nCur]
                if (hypotSq(prev, cur) < 0.04f) {
                    poly.removeAt(k)
                    removedDegenerate = true
                    break
                }
                val crossSpike = (cur.x - prev.x) * (next.y - prev.y) - (cur.y - prev.y) * (next.x - prev.x)
                if (abs(crossSpike) < 1e-3f) {
                    poly.removeAt(k)
                    removedDegenerate = true
                    break
                }
                k++
            }
            if (removedDegenerate) continue

            val n = poly.size
            var clipped = false
            for (i in 0 until n) {
                val a = poly[(i - 1 + n) % n]
                val b = poly[i]
                val c = poly[(i + 1) % n]
                val cross = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
                if (cross <= 1e-4f) continue // reflex or collinear

                var containsAny = false
                for (j in 0 until n) {
                    if (j == i || j == (i - 1 + n) % n || j == (i + 1) % n) continue
                    val pj = poly[j]
                    // Hole-bridging duplicates bridge endpoint coordinates; skip coincident vertices
                    // so valid ears touching the seam are not falsely rejected.
                    if (hypotSq(pj, a) < 1e-4f || hypotSq(pj, b) < 1e-4f || hypotSq(pj, c) < 1e-4f) continue
                    if (pointInTriangle(pj, a, b, c)) {
                        containsAny = true
                        break
                    }
                }
                if (!containsAny) {
                    tris.add(a); tris.add(b); tris.add(c)
                    poly.removeAt(i)
                    clipped = true
                    break
                }
            }
            if (!clipped) {
                // Pick the smallest-area positive ear even if near-degenerate, before ever falling back to a fan
                var bestIdx = -1
                var bestCross = Float.MAX_VALUE
                for (i in 0 until n) {
                    val a = poly[(i - 1 + n) % n]
                    val b = poly[i]
                    val c = poly[(i + 1) % n]
                    val cross = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x)
                    if (cross > 1e-3f && cross < bestCross) {
                        bestCross = cross
                        bestIdx = i
                    }
                }
                if (bestIdx >= 0) {
                    val a = poly[(bestIdx - 1 + n) % n]
                    val b = poly[bestIdx]
                    val c = poly[(bestIdx + 1) % n]
                    tris.add(a); tris.add(b); tris.add(c)
                    poly.removeAt(bestIdx)
                    continue
                }
                // Safe fan fallback only if polygon is strictly degenerate/self-intersecting
                val p0 = poly[0]
                for (m in 1 until poly.size - 1) {
                    tris.add(p0); tris.add(poly[m]); tris.add(poly[m + 1])
                }
                return tris
            }
        }
        if (poly.size == 3) {
            tris.add(poly[0]); tris.add(poly[1]); tris.add(poly[2])
        }
        return tris
    }

    private fun cleanupClosedContour(pts: List<Pt2>): List<Pt2> {
        if (pts.size < 3) return pts
        val out = ArrayList<Pt2>(pts.size)
        for (p in pts) {
            if (out.isEmpty() || hypotSq(p, out.last()) > 0.25f) {
                out.add(p)
            }
        }
        if (out.size >= 3 && hypotSq(out.first(), out.last()) <= 0.25f) {
            out.removeAt(out.lastIndex)
        }
        return out
    }

    private fun computeSignedArea(pts: List<Pt2>): Float {
        var sum = 0f
        val n = pts.size
        for (i in 0 until n) {
            val a = pts[i]
            val b = pts[(i + 1) % n]
            sum += (a.x * b.y - b.x * a.y)
        }
        return sum * 0.5f
    }

    private fun pointInPolygon(p: Pt2, poly: List<Pt2>): Boolean {
        var inside = false
        val n = poly.size
        var j = n - 1
        for (i in 0 until n) {
            val pi = poly[i]; val pj = poly[j]
            if (((pi.y > p.y) != (pj.y > p.y)) &&
                (p.x < (pj.x - pi.x) * (p.y - pi.y) / ((pj.y - pi.y).takeIf { abs(it) > 1e-6f } ?: 1e-6f) + pi.x)
            ) {
                inside = !inside
            }
            j = i
        }
        return inside
    }

    private fun pointInTriangle(p: Pt2, a: Pt2, b: Pt2, c: Pt2): Boolean {
        val d1 = (p.x - b.x) * (a.y - b.y) - (a.x - b.x) * (p.y - b.y)
        val d2 = (p.x - c.x) * (b.y - c.y) - (b.x - c.x) * (p.y - c.y)
        val d3 = (p.x - a.x) * (c.y - a.y) - (c.x - a.x) * (p.y - a.y)
        val hasNeg = (d1 < -1e-4f) || (d2 < -1e-4f) || (d3 < -1e-4f)
        val hasPos = (d1 > 1e-4f) || (d2 > 1e-4f) || (d3 > 1e-4f)
        return !(hasNeg && hasPos)
    }

    private fun hypotSq(a: Pt2, b: Pt2): Float = (a.x - b.x) * (a.x - b.x) + (a.y - b.y) * (a.y - b.y)
    private fun normalize2(x: Float, y: Float): Pt2 {
        val len = sqrt(x * x + y * y).coerceAtLeast(1e-5f)
        return Pt2(x / len, y / len)
    }
    private fun normalize3(x: Float, y: Float, z: Float): FloatArray {
        val len = sqrt(x * x + y * y + z * z).coerceAtLeast(1e-5f)
        return floatArrayOf(x / len, y / len, z / len)
    }
    private fun redF(c: Int): Float = Color.red(c) / 255f
    private fun greenF(c: Int): Float = Color.green(c) / 255f
    private fun blueF(c: Int): Float = Color.blue(c) / 255f
    private fun floorInt(v: Float): Int = kotlin.math.floor(v).toInt()
    private fun ceilInt(v: Float): Int = kotlin.math.ceil(v).toInt()
    private fun lerpColor(a: Int, b: Int, t: Float): Int {
        val f = t.coerceIn(0f, 1f)
        return Color.rgb(
            (Color.red(a) + (Color.red(b) - Color.red(a)) * f).roundToInt().coerceIn(0, 255),
            (Color.green(a) + (Color.green(b) - Color.green(a)) * f).roundToInt().coerceIn(0, 255),
            (Color.blue(a) + (Color.blue(b) - Color.blue(a)) * f).roundToInt().coerceIn(0, 255)
        )
    }
}
