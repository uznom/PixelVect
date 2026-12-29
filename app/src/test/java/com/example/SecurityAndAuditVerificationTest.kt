package com.example

import android.app.Application
import android.graphics.Bitmap
import android.util.Base64
import androidx.test.core.app.ApplicationProvider
import com.example.data.model.ArtboardPage
import com.example.data.model.DesignLayer
import com.example.data.model.LayerType
import com.example.data.model.TextStyleSpan
import com.example.data.security.SafeFileUtils
import com.example.ui.canvas.VectorDrawingEngine
import com.example.ui.editor.CustomFontManager
import com.example.ui.editor.ProjectOrganizationStore
import com.example.ui.editor.PvectArchive
import com.example.ui.editor.buildMultiArtboardZipBytes
import com.example.ui.editor.generateSVGString
import com.example.ui.editor.parseSvgToLayers
import com.example.ui.editor.renderProjectThumbnail
import com.example.ui.editor.unpackPvectEmbeddedAssets
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SecurityAndAuditVerificationTest {

    private val context: Application
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun fontConfinementBlocksPathTraversalOnImportDeleteAndLoad() {
        // 1. Confined font resolution rejects traversal and disallowed extensions
        assertNull(SafeFileUtils.resolveConfinedFontFile(context, "../../evil", "ttf"))
        assertNull(SafeFileUtils.resolveConfinedFontFile(context, "sub/font", "otf"))
        assertNull(SafeFileUtils.resolveConfinedFontFile(context, "valid_font", "sh"))

        // 2. Font display name sanitization strips directories and special chars
        val sanitized = SafeFileUtils.sanitizeFontBaseName("../../etc/my..font!.ttf", "FallbackFont")
        assertFalse(sanitized.contains("/"))
        assertFalse(sanitized.contains(".."))
        assertEquals("myfont", sanitized)

        // 3. Canary file outside filesDir/fonts cannot be deleted via traversal in deleteImportedFont
        val canaryFile = File(context.filesDir, "canary_protected.ttf")
        canaryFile.writeText("protected-content")
        try {
            val deleted = CustomFontManager.deleteImportedFont(context, "../canary_protected")
            assertFalse("Traversal delete must be blocked", deleted)
            assertTrue("Canary file outside fonts dir must remain intact", canaryFile.exists())

            // Loading traversal font name safely falls back without reading outside fonts dir
            val tf = VectorDrawingEngine(context).getCachedTypeface("../canary_protected", isBold = false, isItalic = false)
            assertNotNull(tf)
        } finally {
            canaryFile.delete()
        }
    }

    @Test
    fun thumbnailAndMultiArtboardZipSanitizeTraversalInputs() {
        val thumbDirCanonical = File(context.filesDir, "thumbnails").canonicalFile.path + File.separator
        val rect = DesignLayer(id = "r1", name = "Rect", type = LayerType.RECTANGLE, x = 10f, y = 10f, width = 80f, height = 80f)

        val thumbPath1 = renderProjectThumbnail(
            context = context,
            projectId = "../../escaped_thumb",
            layers = listOf(rect),
            artboardWidth = 200f,
            artboardHeight = 200f,
            artboardColor = 0xFFFFFFFF.toInt()
        )
        assertNotNull(thumbPath1)
        assertTrue(
            "Thumbnail must be strictly confined inside thumbnails directory",
            File(thumbPath1!!).canonicalPath.startsWith(thumbDirCanonical)
        )

        val thumbPath2 = ProjectOrganizationStore.renderLiveProjectThumbnail(
            context = context,
            projectId = "../../escaped_live",
            artboardWidth = 200f,
            artboardHeight = 200f,
            bgType = com.example.data.model.ArtboardBackgroundType.SOLID,
            bgColor = 0xFFFFFFFF.toInt(),
            bgColorEnd = 0xFF000000.toInt(),
            gradientAngle = 0f,
            bgImageUri = null,
            layers = listOf(rect)
        )
        assertNotNull(thumbPath2)
        assertTrue(
            "Live thumbnail must be strictly confined inside thumbnails directory",
            File(thumbPath2!!).canonicalPath.startsWith(thumbDirCanonical)
        )

        // ZIP export entries must not contain path separators or '..' (Zip Slip prevention)
        val zipBytes = buildMultiArtboardZipBytes(
            context = context,
            pages = listOf(
                ArtboardPage(name = "../../evil/page_one", width = 120f, height = 120f, layers = listOf(rect))
            ),
            format = "SVG",
            baseFileName = "../../malicious/project"
        )
        val entryNames = mutableListOf<String>()
        ZipInputStream(ByteArrayInputStream(zipBytes)).use { zis ->
            var entry = zis.nextEntry
            while (entry != null) {
                entryNames.add(entry.name)
                entry = zis.nextEntry
            }
        }
        assertEquals(1, entryNames.size)
        val entryName = entryNames.first()
        assertFalse("ZIP entry must not contain '..'", entryName.contains(".."))
        assertFalse("ZIP entry must not contain '/'", entryName.contains("/"))
        assertFalse("ZIP entry must not contain '\\'", entryName.contains("\\"))
    }

    @Test
    fun pvectUnpackingValidatesImagePayloadsAndLocalAssetConfinement() {
        // Build a valid tiny 4x4 PNG
        val bmp = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val pngBytes = ByteArrayOutputStream().use { baos ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, baos)
            baos.toByteArray()
        }
        bmp.recycle()
        val validPngB64 = Base64.encodeToString(pngBytes, Base64.NO_WRAP)
        val invalidPayloadB64 = Base64.encodeToString("not-a-valid-image".toByteArray(), Base64.NO_WRAP)

        val archive = PvectArchive(
            projectName = "ImportSecurityTest",
            artboardWidth = 400f,
            artboardHeight = 400f,
            artboardColor = 0xFFFFFFFF.toInt(),
            layers = listOf(
                DesignLayer(id = "img_ok", name = "Valid Image", type = LayerType.IMAGE, imageAssetUri = "embedded://../../good.png"),
                DesignLayer(id = "img_bad", name = "Fake Image", type = LayerType.IMAGE, imageAssetUri = "embedded://fake.png")
            ),
            embeddedAssets = mapOf(
                "../../good.png" to validPngB64,
                "fake.png" to invalidPayloadB64
            )
        )

        val unpacked = unpackPvectEmbeddedAssets(context, archive)
        val importedDirCanonical = File(context.filesDir, "imported_assets").canonicalFile.path + File.separator

        // Valid image unpacked strictly inside imported_assets
        val resolvedOkUri = unpacked.layers[0].imageAssetUri
        assertNotNull(resolvedOkUri)
        assertTrue(resolvedOkUri!!.startsWith("file://"))
        val okFile = File(android.net.Uri.parse(resolvedOkUri).path!!)
        assertTrue(okFile.exists())
        assertTrue(okFile.canonicalPath.startsWith(importedDirCanonical))

        // Invalid non-image payload was rejected and not written to disk
        assertEquals("embedded://fake.png", unpacked.layers[1].imageAssetUri)

        // Private app root files (e.g., recovery snapshot) are blocked from local asset reads
        val privateSnapshot = File(context.filesDir, "pixelvect_recovery_snapshot.json")
        privateSnapshot.writeText("{}")
        try {
            assertNull(SafeFileUtils.resolveAllowedLocalAssetFile(context, privateSnapshot.absolutePath))
            assertNull(SafeFileUtils.resolveAllowedLocalAssetFile(context, "file://${privateSnapshot.absolutePath}"))
        } finally {
            privateSnapshot.delete()
        }

        // Valid asset inside allowed directory is permitted
        assertNotNull(SafeFileUtils.resolveAllowedLocalAssetFile(context, okFile.absolutePath))
    }

    @Test
    fun svgExportEscapesAttributesCommentsAndTextSafely() {
        val maliciousText = DesignLayer(
            id = "bad\" onload=\"alert(1)",
            name = "Malicious Text",
            type = LayerType.TEXT,
            text = "<script>alert('xss') & \"quote\"</script>",
            fontName = "Inter\" onclick=\"hack()",
            x = 20f,
            y = 40f,
            width = 240f,
            height = 60f,
            textSpans = listOf(
                TextStyleSpan(start = 0, end = 8, fontName = "Mono\" onmouseover=\"x")
            )
        )
        val maliciousAdjustment = DesignLayer(
            id = "adj_1",
            name = "Grade --> <script>alert(1)</script>",
            type = LayerType.ADJUSTMENT
        )
        val maliciousGroup = DesignLayer(
            id = "grp\"/><script>x</script>",
            name = "Malicious Group",
            type = LayerType.GROUP,
            isGroup = true
        )

        val svg = generateSVGString(
            context = context,
            layers = listOf(maliciousGroup, maliciousText, maliciousAdjustment),
            w = 400f,
            h = 300f,
            bgColor = 0xFFFFFFFF.toInt(),
            transparentBg = false
        )

        assertFalse("SVG must not contain raw <script> tags", svg.contains("<script>"))
        assertFalse("SVG must not allow attribute breakout via onload=", svg.contains("onload=\""))
        assertFalse("SVG must not allow attribute breakout via onclick=", svg.contains("onclick=\""))
        assertFalse("SVG must not allow attribute breakout via onmouseover=", svg.contains("onmouseover=\""))
        assertTrue("SVG must escape text XML entities", svg.contains("&lt;script&gt;"))
        assertTrue("SVG must escape quotes in text/attributes", svg.contains("&quot;"))
        assertTrue("SVG must escape apostrophes", svg.contains("&apos;"))
        assertFalse("Adjustment XML comment must not break out with '--> <script>'", svg.contains("--> <script>"))
    }

    @Test
    fun boundedIoAndSvgElementCapsEnforceLimits() {
        val overLimitBytes = ByteArray(2048) { 'A'.code.toByte() }
        assertNull(SafeFileUtils.readTextBounded(ByteArrayInputStream(overLimitBytes), maxBytes = 1024))
        assertEquals(
            -1L,
            SafeFileUtils.copyStreamBounded(ByteArrayInputStream(overLimitBytes), ByteArrayOutputStream(), maxBytes = 1024L)
        )

        val withinLimitBytes = "hello".toByteArray()
        assertEquals("hello", SafeFileUtils.readTextBounded(ByteArrayInputStream(withinLimitBytes), maxBytes = 1024))

        // SVG parser ignores DOCTYPE/entity payloads and caps layers cleanly
        val svgWithDoctype = """
            <?xml version="1.0"?>
            <!DOCTYPE svg [ <!ENTITY xxe "ignored"> ]>
            <svg width="200" height="200" xmlns="http://www.w3.org/2000/svg">
              <rect x="10" y="10" width="50" height="50" fill="#FF0000" />
            </svg>
        """.trimIndent()
        val parsed = parseSvgToLayers(svgWithDoctype)
        assertEquals(200f, parsed.width, 0.1f)
        assertEquals(1, parsed.layers.size)
    }
}
