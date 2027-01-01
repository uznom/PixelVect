package com.example

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.CreativeFilterType
import com.example.data.model.DesignLayer
import com.example.data.model.DoubleExposureBlend
import com.example.data.model.DoubleExposureConfig
import com.example.data.model.ExpandConfig
import com.example.data.model.ExpandFillMode
import com.example.data.model.LayerType
import com.example.data.model.LensBlurConfig
import com.example.data.model.LensBlurShape
import com.example.data.model.SavedCustomLook
import com.example.data.model.SelectiveControlPoint
import com.example.data.model.SnapseedFrameConfig
import com.example.data.model.SnapseedFrameStyle
import com.example.data.model.SnapseedLayerConfig
import com.example.data.model.SwipeTuneParameter
import com.example.ui.canvas.SnapseedPhotoEngine
import com.example.ui.editor.CategorizedStudioToolbar
import com.example.ui.editor.OfflineQrGenerator
import com.example.ui.editor.SelectivePinsVisualOverlay
import com.example.ui.editor.SnapseedAtmosphereTray
import com.example.ui.editor.SnapseedCustomLookDialog
import com.example.ui.editor.SnapseedDoubleExposureTray
import com.example.ui.editor.SnapseedExpandTray
import com.example.ui.editor.SnapseedFramesTray
import com.example.ui.editor.SnapseedLensBlurTray
import com.example.ui.editor.SnapseedSelectiveControlTray
import com.example.ui.editor.SnapseedSwipeTuneOverlay
import com.example.ui.editor.SnapseedToolsGridSheet
import com.example.ui.editor.ToolType
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.theme.ScalableStudioProvider
import com.github.takahirom.roborazzi.RobolectricDeviceQualifiers
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = RobolectricDeviceQualifiers.Pixel8, sdk = [36])
class SnapseedAllFeaturesScreenshotTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private fun basePhotoLayer(snapseed: SnapseedLayerConfig = SnapseedLayerConfig()): DesignLayer =
        DesignLayer(
            id = "photo-1",
            name = "Alpine Sunset",
            type = LayerType.IMAGE,
            x = 0f,
            y = 0f,
            width = 480f,
            height = 360f
        ).withSnapseed(snapseed)

    /**
     * Generates a rich, high-detail procedural landscape photo (480x360) with sunset sky,
     * crisp mountain ridges, sunlit clouds, reflective lake, pine silhouettes, and architectural
     * dock lines so Structure, HDR, Glow, Drama, U-Point, Blur, Expand, Double Exposure,
     * and Frames effects are clearly visible in screenshots and measurable in pixel tests.
     */
    private fun createSampleLandscapeBitmap(width: Int = 480, height: Int = 360): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)

        // Sunset gradient sky
        p.shader = LinearGradient(
            0f, 0f, 0f, height * 0.62f,
            intArrayOf(
                Color.rgb(24, 38, 78),
                Color.rgb(92, 72, 128),
                Color.rgb(218, 118, 86),
                Color.rgb(252, 206, 128)
            ),
            floatArrayOf(0f, 0.36f, 0.72f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, width.toFloat(), height * 0.62f, p)
        p.shader = null

        // Sun glow
        p.shader = RadialGradient(
            width * 0.56f, height * 0.44f, width * 0.24f,
            intArrayOf(Color.rgb(255, 250, 224), Color.argb(180, 255, 198, 112), Color.argb(0, 255, 130, 80)),
            floatArrayOf(0f, 0.32f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawCircle(width * 0.56f, height * 0.44f, width * 0.24f, p)
        p.shader = null

        // Wispy clouds with sunlit edges
        val cloudPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(150, 255, 214, 170) }
        c.drawOval(width * 0.08f, height * 0.16f, width * 0.42f, height * 0.24f, cloudPaint)
        c.drawOval(width * 0.58f, height * 0.12f, width * 0.94f, height * 0.21f, cloudPaint)
        cloudPaint.color = Color.argb(100, 120, 84, 112)
        c.drawOval(width * 0.12f, height * 0.19f, width * 0.45f, height * 0.25f, cloudPaint)

        // Distant mountain range (cool violet-blue with ridge texture)
        val farMtn = Path().apply {
            moveTo(0f, height * 0.62f)
            lineTo(width * 0.12f, height * 0.40f)
            lineTo(width * 0.24f, height * 0.50f)
            lineTo(width * 0.39f, height * 0.31f)
            lineTo(width * 0.53f, height * 0.49f)
            lineTo(width * 0.69f, height * 0.35f)
            lineTo(width * 0.84f, height * 0.47f)
            lineTo(width.toFloat(), height * 0.37f)
            lineTo(width.toFloat(), height * 0.62f)
            close()
        }
        p.color = Color.rgb(72, 68, 108)
        c.drawPath(farMtn, p)

        // Snow/ridge highlights for crisp micro-contrast
        val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(180, 255, 224, 190)
            strokeWidth = 2.5f
            style = Paint.Style.STROKE
        }
        c.drawLine(width * 0.39f, height * 0.31f, width * 0.45f, height * 0.39f, ridgePaint)
        c.drawLine(width * 0.69f, height * 0.35f, width * 0.75f, height * 0.42f, ridgePaint)

        // Midground ridge
        val midMtn = Path().apply {
            moveTo(0f, height * 0.62f)
            lineTo(width * 0.18f, height * 0.45f)
            lineTo(width * 0.34f, height * 0.56f)
            lineTo(width * 0.51f, height * 0.48f)
            lineTo(width * 0.76f, height * 0.54f)
            lineTo(width.toFloat(), height * 0.44f)
            lineTo(width.toFloat(), height * 0.62f)
            close()
        }
        p.color = Color.rgb(42, 48, 72)
        c.drawPath(midMtn, p)

        // Lake water with warm sunset reflection
        p.shader = LinearGradient(
            0f, height * 0.62f, 0f, height.toFloat(),
            intArrayOf(Color.rgb(184, 122, 98), Color.rgb(58, 74, 104), Color.rgb(22, 30, 48)),
            floatArrayOf(0f, 0.45f, 1f),
            Shader.TileMode.CLAMP
        )
        c.drawRect(0f, height * 0.62f, width.toFloat(), height.toFloat(), p)
        p.shader = null

        // Crisp water shimmer bands
        val shimmerPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        for (i in 0 until 22) {
            val y = height * 0.64f + i * (height * 0.015f)
            val halfW = width * (0.14f - i * 0.004f).coerceAtLeast(0.03f)
            shimmerPaint.color = Color.argb((170 - i * 5).coerceAtLeast(25), 255, 212, 148)
            c.drawRoundRect(
                width * 0.56f - halfW, y, width * 0.56f + halfW, y + 2.5f,
                2f, 2f, shimmerPaint
            )
        }

        // Foreground rocky shoreline + pine silhouettes
        p.color = Color.rgb(18, 24, 34)
        val shore = Path().apply {
            moveTo(0f, height.toFloat())
            lineTo(0f, height * 0.78f)
            lineTo(width * 0.24f, height * 0.88f)
            lineTo(width * 0.14f, height.toFloat())
            close()
        }
        c.drawPath(shore, p)
        val trees = listOf(0.06f to 0.52f, 0.11f to 0.58f, 0.16f to 0.64f, 0.90f to 0.54f, 0.95f to 0.48f)
        trees.forEach { (tx, topY) ->
            val cx = width * tx
            val baseY = height * 0.84f
            val h = baseY - height * topY
            val tri = Path().apply {
                moveTo(cx, height * topY)
                lineTo(cx - h * 0.26f, baseY)
                lineTo(cx + h * 0.26f, baseY)
                close()
            }
            c.drawPath(tri, p)
        }

        // Wooden dock planks on right for sharp architectural edge verification
        val dockPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(92, 62, 44)
            strokeWidth = 3f
        }
        c.drawLine(width * 0.68f, height * 0.86f, width * 0.96f, height * 0.78f, dockPaint)
        c.drawLine(width * 0.68f, height * 0.92f, width * 0.96f, height * 0.82f, dockPaint)
        for (i in 0..8) {
            val t = i / 8f
            val px = width * (0.68f + t * 0.28f)
            val py1 = height * (0.86f - t * 0.08f)
            val py2 = height * (0.92f - t * 0.10f)
            c.drawLine(px, py1, px, py2, dockPaint)
        }

        return bmp
    }

    /**
     * Secondary glowing bokeh/sunburst silhouette texture for Double Exposure testing.
     */
    private fun createDoubleExposureOverlay(width: Int = 480, height: Int = 360): Bitmap {
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val p = Paint(Paint.ANTI_ALIAS_FLAG)
        p.shader = LinearGradient(
            0f, 0f, width.toFloat(), height.toFloat(),
            intArrayOf(Color.rgb(20, 12, 44), Color.rgb(180, 62, 130), Color.rgb(255, 196, 84)),
            null, Shader.TileMode.CLAMP
        )
        c.drawRect(0f, 0f, width.toFloat(), height.toFloat(), p)
        p.shader = null
        val orbs = listOf(
            Triple(0.22f, 0.28f, 0.16f),
            Triple(0.45f, 0.20f, 0.11f),
            Triple(0.74f, 0.34f, 0.19f),
            Triple(0.32f, 0.68f, 0.14f),
            Triple(0.66f, 0.72f, 0.12f)
        )
        orbs.forEach { (ox, oy, orad) ->
            p.color = Color.argb(115, 255, 232, 180)
            c.drawCircle(width * ox, height * oy, width * orad, p)
        }
        return bmp
    }

    private fun meanLuma(bmp: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        var sum = 0.0
        var count = 0
        for (y in y0.coerceAtLeast(0) until y1.coerceAtMost(bmp.height)) {
            for (x in x0.coerceAtLeast(0) until x1.coerceAtMost(bmp.width)) {
                val c = bmp.getPixel(x, y)
                sum += 0.299 * Color.red(c) + 0.587 * Color.green(c) + 0.114 * Color.blue(c)
                count++
            }
        }
        return if (count == 0) 0.0 else sum / count
    }

    private fun meanAbsDiff(a: Bitmap, b: Bitmap): Double {
        val w = minOf(a.width, b.width)
        val h = minOf(a.height, b.height)
        var sum = 0.0
        var count = 0
        for (y in 0 until h step 2) {
            for (x in 0 until w step 2) {
                val pa = a.getPixel(x, y)
                val pb = b.getPixel(x, y)
                sum += abs(Color.red(pa) - Color.red(pb)) +
                    abs(Color.green(pa) - Color.green(pb)) +
                    abs(Color.blue(pa) - Color.blue(pb))
                count += 3
            }
        }
        return if (count == 0) 0.0 else sum / count
    }

    private fun edgeEnergy(bmp: Bitmap, x0: Int, y0: Int, x1: Int, y1: Int): Double {
        var sum = 0.0
        var count = 0
        for (y in y0.coerceAtLeast(1) until y1.coerceAtMost(bmp.height - 1)) {
            for (x in x0.coerceAtLeast(1) until x1.coerceAtMost(bmp.width - 1)) {
                val c1 = bmp.getPixel(x, y)
                val c2 = bmp.getPixel(x + 1, y)
                val c3 = bmp.getPixel(x, y + 1)
                val l1 = 0.299 * Color.red(c1) + 0.587 * Color.green(c1) + 0.114 * Color.blue(c1)
                val l2 = 0.299 * Color.red(c2) + 0.587 * Color.green(c2) + 0.114 * Color.blue(c2)
                val l3 = 0.299 * Color.red(c3) + 0.587 * Color.green(c3) + 0.114 * Color.blue(c3)
                sum += abs(l2 - l1) + abs(l3 - l1)
                count++
            }
        }
        return if (count == 0) 0.0 else sum / count
    }

    @Composable
    private fun LabeledPhotoCard(
        title: String,
        bitmap: Bitmap,
        modifier: Modifier = Modifier
    ) {
        val cs = MaterialTheme.colorScheme
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = cs.surfaceContainerHigh,
            border = BorderStroke(1.dp, cs.outlineVariant),
            modifier = modifier
        ) {
            Column {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = title,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = cs.onSurface,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }

    @Test
    fun test_01_swipe_tune_overlay() {
        val base = basePhotoLayer()
        val adjusted = SwipeTuneParameter.BRIGHTNESS.applyValue(base, 0.24f)
            .let { SwipeTuneParameter.STRUCTURE.applyValue(it, 55f) }
            .let { SwipeTuneParameter.HDR_SCAPE.applyValue(it, 40f) }

        assertEquals("24", SwipeTuneParameter.BRIGHTNESS.formatValue(SwipeTuneParameter.BRIGHTNESS.readValue(adjusted)))
        assertEquals("55", SwipeTuneParameter.STRUCTURE.formatValue(SwipeTuneParameter.STRUCTURE.readValue(adjusted)))
        assertEquals("40", SwipeTuneParameter.HDR_SCAPE.formatValue(SwipeTuneParameter.HDR_SCAPE.readValue(adjusted)))

        val photo = createSampleLandscapeBitmap()
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        Image(
                            bitmap = photo.asImageBitmap(),
                            contentDescription = "Sample landscape",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(4f / 3f)
                                .align(Alignment.Center)
                        )
                        SnapseedSwipeTuneOverlay(
                            layer = adjusted,
                            initialParameter = SwipeTuneParameter.STRUCTURE,
                            showParameterMenuInitially = true,
                            onUpdateLayer = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_swipe_tune_overlay").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_swipe_readout_bar").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_swipe_param_menu").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_01_swipe_tune.png")
    }

    @Test
    fun test_02_selective_upoint() {
        val original = createSampleLandscapeBitmap()
        val points = listOf(
            SelectiveControlPoint(
                id = "p1",
                normX = 0.56f,
                normY = 0.44f,
                radius = 0.24f,
                brightness = 65f,
                saturation = 35f,
                structure = 40f
            ),
            SelectiveControlPoint(
                id = "p2",
                normX = 0.20f,
                normY = 0.72f,
                radius = 0.18f,
                brightness = -30f,
                contrast = 25f
            )
        )
        val cfg = SnapseedLayerConfig(selectivePoints = points)
        val processed = SnapseedPhotoEngine.applyEffects(original, cfg)

        // Inside bright pin 1 should gain significantly more luma than the far top-left corner.
        val insideOrig = meanLuma(original, 240, 130, 300, 185)
        val insideAfter = meanLuma(processed, 240, 130, 300, 185)
        val cornerOrig = meanLuma(original, 4, 4, 40, 40)
        val cornerAfter = meanLuma(processed, 4, 4, 40, 40)
        assertTrue(
            "Expected U-Point center gain (${insideAfter - insideOrig}) > corner gain (${cornerAfter - cornerOrig})",
            (insideAfter - insideOrig) > (cornerAfter - cornerOrig) + 8.0
        )

        val layer = basePhotoLayer(cfg)
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(4f / 3f)
                                    .clip(RoundedCornerShape(16.dp))
                            ) {
                                Image(
                                    bitmap = processed.asImageBitmap(),
                                    contentDescription = "Selective U-Point preview",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                SelectivePinsVisualOverlay(
                                    points = points,
                                    activeIndex = 1,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        SnapseedSelectiveControlTray(
                            layer = layer,
                            onUpdateLayer = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_selective_tray").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_02_selective_upoint.png")
    }

    @Test
    fun test_03_atmosphere_structure_hdr_glow_drama() {
        val original = createSampleLandscapeBitmap()
        val withStructure = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(structure = 80f))
        val withHdr = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(hdrScape = 80f))
        val withGlowDrama = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(glamourGlow = 75f, drama = 60f))

        assertTrue("Structure should visibly alter pixels", meanAbsDiff(original, withStructure) > 3.0)
        assertTrue("HDR Scape should visibly alter pixels", meanAbsDiff(original, withHdr) > 5.0)
        assertTrue("Glow+Drama should visibly alter pixels", meanAbsDiff(original, withGlowDrama) > 5.0)

        val layer = basePhotoLayer(SnapseedLayerConfig(structure = 80f, hdrScape = 45f, glamourGlow = 30f, drama = 35f))
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Atmosphere & Detail Comparison",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LabeledPhotoCard("Original", original, Modifier.weight(1f))
                                LabeledPhotoCard("Structure +80", withStructure, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LabeledPhotoCard("HDR Scape +80", withHdr, Modifier.weight(1f))
                                LabeledPhotoCard("Glow +75 / Drama +60", withGlowDrama, Modifier.weight(1f))
                            }
                        }
                        SnapseedAtmosphereTray(
                            layer = layer,
                            onUpdateLayer = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_atmosphere_tray").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_03_atmosphere.png")
    }

    @Test
    fun test_04_lens_blur_and_tilt_shift() {
        val original = createSampleLandscapeBitmap()
        val radialCfg = LensBlurConfig(
            enabled = true,
            shape = LensBlurShape.RADIAL,
            focusRadius = 0.24f,
            transitionWidth = 0.18f,
            blurStrength = 85f,
            vignetteStrength = 35f
        )
        val linearCfg = LensBlurConfig(
            enabled = true,
            shape = LensBlurShape.LINEAR,
            focusRadius = 0.18f,
            transitionWidth = 0.18f,
            blurStrength = 85f,
            angleDeg = -12f,
            vignetteStrength = 25f
        )
        val radialBmp = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(lensBlur = radialCfg))
        val linearBmp = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(lensBlur = linearCfg))

        val centerSharpOrig = edgeEnergy(original, 190, 140, 290, 220)
        val centerSharpAfter = edgeEnergy(radialBmp, 190, 140, 290, 220)
        val cornerSharpOrig = edgeEnergy(original, 10, 260, 110, 350)
        val cornerSharpAfter = edgeEnergy(radialBmp, 10, 260, 110, 350)
        assertTrue(
            "Radial focus center should remain sharp ($centerSharpAfter vs $centerSharpOrig)",
            centerSharpAfter > centerSharpOrig * 0.75
        )
        assertTrue(
            "Blurred corner energy should drop ($cornerSharpAfter vs $cornerSharpOrig)",
            cornerSharpAfter < cornerSharpOrig * 0.90
        )

        val layer = basePhotoLayer(SnapseedLayerConfig(lensBlur = linearCfg))
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Lens Blur & Tilt-Shift",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            LabeledPhotoCard("Radial Bokeh (Focus 24%, Blur 85)", radialBmp, Modifier.fillMaxWidth())
                            LabeledPhotoCard("Linear Tilt-Shift (-12°, Blur 85)", linearBmp, Modifier.fillMaxWidth())
                        }
                        SnapseedLensBlurTray(
                            layer = layer,
                            onUpdateLayer = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_lens_blur_tray").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_04_lens_blur.png")
    }

    @Test
    fun test_05_expand_outpainting() {
        val original = createSampleLandscapeBitmap(320, 240)
        val mirrorCfg = ExpandConfig(
            topRatio = 0.22f,
            bottomRatio = 0.22f,
            leftRatio = 0.22f,
            rightRatio = 0.22f,
            fillMode = ExpandFillMode.MIRROR
        )
        val solidCfg = ExpandConfig(
            topRatio = 0.20f,
            bottomRatio = 0.20f,
            leftRatio = 0.20f,
            rightRatio = 0.20f,
            fillMode = ExpandFillMode.SOLID_MATTE,
            matteColorArgb = 0xFFF3EEE4.toInt()
        )
        val mirrorBmp = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(expand = mirrorCfg))
        val solidBmp = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(expand = solidCfg))

        assertTrue("Mirror expand width (${mirrorBmp.width}) > original (${original.width})", mirrorBmp.width > original.width)
        assertTrue("Mirror expand height (${mirrorBmp.height}) > original (${original.height})", mirrorBmp.height > original.height)
        assertTrue("Solid expand width (${solidBmp.width}) > original (${original.width})", solidBmp.width > original.width)

        val layer = basePhotoLayer(SnapseedLayerConfig(expand = mirrorCfg))
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Expand Canvas (Offline Outpainting)",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            LabeledPhotoCard(
                                "Mirror Seamless (${mirrorBmp.width}×${mirrorBmp.height})",
                                mirrorBmp,
                                Modifier.fillMaxWidth()
                            )
                            LabeledPhotoCard(
                                "Solid Matte (${solidBmp.width}×${solidBmp.height})",
                                solidBmp,
                                Modifier.fillMaxWidth()
                            )
                        }
                        SnapseedExpandTray(
                            layer = layer,
                            onUpdateLayer = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_expand_tray").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_05_expand.png")
    }

    @Test
    fun test_06_double_exposure() {
        val original = createSampleLandscapeBitmap()
        val overlay = createDoubleExposureOverlay()

        val screenCfg = DoubleExposureConfig(
            enabled = true,
            overlayImageUri = "local://overlay",
            blendMode = DoubleExposureBlend.SCREEN,
            opacity = 0.62f
        )
        val overlayCfg = DoubleExposureConfig(
            enabled = true,
            overlayImageUri = "local://overlay",
            blendMode = DoubleExposureBlend.OVERLAY,
            opacity = 0.72f
        )
        val screenBmp = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(doubleExposure = screenCfg), overlay)
        val overlayBmp = SnapseedPhotoEngine.applyEffects(original, SnapseedLayerConfig(doubleExposure = overlayCfg), overlay)

        assertTrue("Screen double exposure should change pixels", meanAbsDiff(original, screenBmp) > 8.0)
        assertTrue("Overlay double exposure should change pixels", meanAbsDiff(original, overlayBmp) > 8.0)

        val layer = basePhotoLayer(SnapseedLayerConfig(doubleExposure = screenCfg))
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Double Exposure Composites",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Image(
                                        bitmap = screenBmp.asImageBitmap(),
                                        contentDescription = "Screen Blend",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 10f)
                                            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                                    )
                                    Text(
                                        text = "Screen Blend • 62% Opacity",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column {
                                    Image(
                                        bitmap = overlayBmp.asImageBitmap(),
                                        contentDescription = "Overlay Blend",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(16f / 10f)
                                            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                                    )
                                    Text(
                                        text = "Overlay Blend • 72% Opacity",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                        SnapseedDoubleExposureTray(
                            layer = layer,
                            onUpdateLayer = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_double_exp_tray").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_06_double_exposure.png")
    }

    @Test
    fun test_07_frames_showcase() {
        val original = createSampleLandscapeBitmap(400, 300)
        val polaroid = SnapseedPhotoEngine.applyEffects(
            original,
            SnapseedLayerConfig(
                frame = SnapseedFrameConfig(
                    style = SnapseedFrameStyle.POLAROID,
                    thickness = 0.08f,
                    colorArgb = 0xFFF7F4EC.toInt(),
                    caption = "Golden Hour"
                )
            )
        )
        val film = SnapseedPhotoEngine.applyEffects(
            original,
            SnapseedLayerConfig(
                frame = SnapseedFrameConfig(
                    style = SnapseedFrameStyle.FILM_BORDER,
                    thickness = 0.09f,
                    colorArgb = 0xFF14161B.toInt()
                )
            )
        )
        val gallery = SnapseedPhotoEngine.applyEffects(
            original,
            SnapseedLayerConfig(
                frame = SnapseedFrameConfig(
                    style = SnapseedFrameStyle.DARK_GALLERY,
                    thickness = 0.08f,
                    colorArgb = 0xFF1A1E28.toInt()
                )
            )
        )
        val grunge = SnapseedPhotoEngine.applyEffects(
            original,
            SnapseedLayerConfig(
                frame = SnapseedFrameConfig(
                    style = SnapseedFrameStyle.GRUNGE_EDGE,
                    thickness = 0.09f,
                    colorArgb = 0xFFEFE6D6.toInt()
                )
            )
        )
        assertTrue("Polaroid frame changed pixels", meanAbsDiff(original, polaroid) > 8.0)
        assertTrue("Film frame changed pixels", meanAbsDiff(original, film) > 8.0)

        val layer = basePhotoLayer(
            SnapseedLayerConfig(
                frame = SnapseedFrameConfig(
                    style = SnapseedFrameStyle.POLAROID,
                    thickness = 0.08f,
                    colorArgb = 0xFFF7F4EC.toInt(),
                    caption = "Golden Hour"
                )
            )
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Photo Frames Showcase",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LabeledPhotoCard("Polaroid + Caption", polaroid, Modifier.weight(1f))
                                LabeledPhotoCard("Film Sprockets", film, Modifier.weight(1f))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                LabeledPhotoCard("Dark Gallery", gallery, Modifier.weight(1f))
                                LabeledPhotoCard("Grunge Edge", grunge, Modifier.weight(1f))
                            }
                        }
                        SnapseedFramesTray(
                            layer = layer,
                            onUpdateLayer = {},
                            onDismiss = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_frames_tray").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_07_frames.png")
    }

    @Test
    fun test_08_custom_look_and_qr_dialog() {
        val sampleLook = SavedCustomLook(
            id = "look-1",
            name = "Alpine Film",
            exposure = 0.12f,
            temperature = 0.18f,
            brightness = 0.04f,
            contrast = 1.18f,
            saturation = 1.12f,
            vignette = 0.28f,
            grain = 20f,
            sharpen = 18f,
            structure = 42f,
            hdrScape = 35f,
            glamourGlow = 15f,
            drama = 28f,
            creativeFilter = CreativeFilterType.NONE,
            frameStyle = SnapseedFrameStyle.POLAROID
        )
        val jsonRoundtrip = SavedCustomLook.fromJson(sampleLook.toJson())
        assertEquals(sampleLook.name, jsonRoundtrip.name)
        assertEquals(sampleLook.structure, jsonRoundtrip.structure, 0.01f)
        assertEquals(sampleLook.frameStyle, jsonRoundtrip.frameStyle)

        val payload = sampleLook.encodeToQrPayload()
        assertTrue("QR payload must fit ISO v6 Level-M (<=104 bytes), got ${payload.toByteArray(Charsets.UTF_8).size}",
            payload.toByteArray(Charsets.UTF_8).size <= 104)
        val decoded = SavedCustomLook.decodeFromQrPayload(payload)
        assertNotNull("QR payload must decode cleanly", decoded)
        assertEquals("Alpine Film", decoded!!.name)
        assertEquals(42f, decoded.structure, 1f)
        assertEquals(SnapseedFrameStyle.POLAROID, decoded.frameStyle)

        val qrMatrix = OfflineQrGenerator.encodeToMatrix(payload)
        assertTrue("QR matrix size should be valid ISO size", qrMatrix.size >= 21)

        val savedLooks = listOf(
            sampleLook,
            SavedCustomLook(id = "look-2", name = "Noir Punch", contrast = 1.38f, drama = 55f, grain = 34f)
        )
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                        Box(Modifier.fillMaxSize())
                    }
                    SnapseedCustomLookDialog(
                        activeLayer = sampleLook.applyTo(basePhotoLayer()),
                        savedLooks = savedLooks,
                        onSaveLook = {},
                        onApplyLook = {},
                        onDeleteLook = {},
                        onImportPayload = { true },
                        onDismiss = {}
                    )
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("custom_look_qr_card").assertIsDisplayed()
        composeTestRule.onNode(isDialog()).captureRoboImage(filePath = "src/test/screenshots/snapseed_08_custom_look_qr.png")
    }

    @Test
    fun test_09_tools_grid_full_photo_layer() {
        val layer = basePhotoLayer()
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        SnapseedToolsGridSheet(
                            visible = true,
                            activeTool = ToolType.SELECT,
                            selectedLayer = layer,
                            marqueeSelectMode = false,
                            clipboardCount = 1,
                            beforeAfterSplitEnabled = false,
                            onDismiss = {},
                            onSelectTool = {},
                            onToggleMarquee = {},
                            onQuickPaste = {},
                            onOpenQuickTray = {},
                            onOpenInspector = {},
                            onToggleQuickBar = {},
                            onOpenLayers = {},
                            onOpenHistoryStack = {},
                            onOpenMedia = {},
                            onOpenVectorGenerators = {},
                            onOpenBrushStudio = {},
                            onOpenPatternMaker = {},
                            onToggleBeforeAfter = {},
                            onOpenMotionTimeline = {},
                            onFitArtboard = {},
                            onOpenSwipeTune = {},
                            onOpenSnapseedTray = {},
                            onOpenCustomLooksDialog = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_tools_filter_all").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tools_filter_photo_fx").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tools_filter_adjust").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tools_filter_select").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_swipe_tune").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_selective").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_atmosphere").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_lens_blur").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_expand").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_double_exp").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_frames").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_looks_qr").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_09_tools_grid.png")

        // Verify Studio & Transform filter tab surfaces all previously buried studio tools
        composeTestRule.onNodeWithTag("snapseed_tools_filter_studio").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_tool_search").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_brand_kits").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_vectorizer").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_artboards").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_perspective").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_puppet").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_freeform_grad").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_intertwine").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_repeat").assertIsDisplayed()
    }

    @Test
    fun test_10_tools_grid_no_photo_shows_hint_and_looks_qr() {
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    ) {
                        SnapseedToolsGridSheet(
                            visible = true,
                            activeTool = ToolType.SELECT,
                            selectedLayer = null,
                            marqueeSelectMode = false,
                            clipboardCount = 0,
                            beforeAfterSplitEnabled = false,
                            onDismiss = {},
                            onSelectTool = {},
                            onToggleMarquee = {},
                            onQuickPaste = {},
                            onOpenQuickTray = {},
                            onOpenInspector = {},
                            onToggleQuickBar = {},
                            onOpenLayers = {},
                            onOpenHistoryStack = {},
                            onOpenMedia = {},
                            onOpenVectorGenerators = {},
                            onOpenBrushStudio = {},
                            onOpenPatternMaker = {},
                            onToggleBeforeAfter = {},
                            onOpenMotionTimeline = {},
                            onFitArtboard = {}
                        )
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("snapseed_photo_hint_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_looks_qr").assertIsDisplayed()
        composeTestRule.onNodeWithTag("snapseed_tool_clone").assertDoesNotExist()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_10_tools_grid_no_photo.png")
    }

    @Test
    fun test_11_wide_toolbar_photo_fx_flyout() {
        val layer = basePhotoLayer()
        composeTestRule.setContent {
            MyApplicationTheme(darkTheme = true, dynamicColor = false) {
                ScalableStudioProvider(uiScale = 1f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                            .padding(24.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Surface(
                            shape = RoundedCornerShape(24.dp),
                            color = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        ) {
                            Column(
                                modifier = Modifier.padding(6.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                CategorizedStudioToolbar(
                                    activeTool = ToolType.SELECT,
                                    clipboardCount = 0,
                                    selectedLayer = layer,
                                    marqueeSelectMode = false,
                                    isVertical = true,
                                    onToolSelect = {},
                                    onOpenMedia = {},
                                    onQuickPaste = {},
                                    onOpenSwipeTune = {},
                                    onOpenSnapseedTray = {},
                                    onOpenCustomLooksDialog = {}
                                )
                            }
                        }
                    }
                }
            }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_snapseed_photo_fx").assertIsDisplayed().performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("tool_flyout_photo_fx").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_swipe_tune").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_selective").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_atmosphere").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_lens_blur").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_expand").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_double_exp").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_frames").assertIsDisplayed()
        composeTestRule.onNodeWithTag("wide_snapseed_looks_qr").assertIsDisplayed()
        composeTestRule.onRoot().captureRoboImage(filePath = "src/test/screenshots/snapseed_11_wide_photo_fx_flyout.png")
    }
}
