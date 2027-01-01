package com.example.data.security

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * Centralized file confinement, bounded I/O, and XML escaping safeguards for PixelVect.
 */
object SafeFileUtils {

    const val MAX_TEXT_IMPORT_BYTES: Int = 24 * 1024 * 1024
    const val MAX_FONT_IMPORT_BYTES: Long = 20L * 1024L * 1024L
    const val MAX_IMAGE_EMBED_BYTES: Int = 16 * 1024 * 1024

    private val ALLOWED_FONT_EXTENSIONS = setOf("ttf", "otf")

    /**
     * Strips directory traversal segments, path separators, and unsafe characters from a file name.
     */
    fun sanitizeFileName(
        raw: String,
        fallback: String = "file",
        maxLength: Int = 64
    ): String {
        val baseOnly = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace("\u0000", "")
        val cleaned = baseOnly
            .replace(Regex("[^A-Za-z0-9._ -]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trim(' ', '.', '_')
            .take(maxLength)
        return cleaned.ifBlank { fallback }
    }

    /**
     * Produces a strict ASCII slug safe for export file names, project thumbnails, and ZIP entry names.
     */
    fun sanitizeSlug(
        raw: String,
        fallback: String = "pixelvect",
        maxLength: Int = 48
    ): String {
        val cleaned = raw
            .replace('\\', '/')
            .substringAfterLast('/')
            .replace(Regex("\\s+"), "_")
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .replace(Regex("_+"), "_")
            .trim('_', '-')
            .take(maxLength)
        return cleaned.ifBlank { fallback }
    }

    /**
     * Resolves [fileName] strictly inside [baseDir], returning null if the canonical path escapes [baseDir].
     */
    fun resolveConfinedFile(baseDir: File, fileName: String): File? {
        if (fileName.isBlank()) return null
        if (fileName.contains('/') || fileName.contains('\\') || fileName.contains('\u0000')) return null
        if (fileName == "." || fileName == "..") return null
        return runCatching {
            val canonicalBase = baseDir.canonicalFile
            val candidate = File(canonicalBase, fileName).canonicalFile
            val basePrefix = canonicalBase.path.let { if (it.endsWith(File.separator)) it else "$it${File.separator}" }
            if (candidate.path.startsWith(basePrefix)) candidate else null
        }.getOrNull()
    }

    /**
     * Resolves a custom font file strictly inside `filesDir/fonts` with an allowlisted extension.
     */
    fun resolveConfinedFontFile(context: Context, fontName: String, extension: String): File? {
        val ext = extension.lowercase().trimStart('.')
        if (ext !in ALLOWED_FONT_EXTENSIONS) return null
        if (fontName.isBlank() || fontName.contains('/') || fontName.contains('\\') || fontName.contains("..") || fontName.contains('\u0000')) {
            return null
        }
        val fontsDir = File(context.filesDir, "fonts")
        return resolveConfinedFile(fontsDir, "$fontName.$ext")
    }

    /**
     * Sanitizes an imported font base name so it can be safely stored inside `filesDir/fonts`.
     */
    fun sanitizeFontBaseName(rawDisplayName: String, fallback: String): String {
        val baseOnly = rawDisplayName
            .replace('\\', '/')
            .substringAfterLast('/')
            .substringBeforeLast('.')
        val cleaned = baseOnly
            .replace(Regex("[^A-Za-z0-9 _-]"), "")
            .trim()
            .take(36)
        return cleaned.ifBlank { fallback }
    }

    /**
     * Verifies that a local filesystem asset path resides strictly within app-managed asset or cache storage,
     * preventing untrusted `.pvect` project files from reading private databases, preferences, or snapshots.
     */
    fun isAllowedLocalAssetFile(context: Context, candidate: File): Boolean {
        return runCatching {
            val canonicalTarget = candidate.canonicalFile.path
            val allowedRoots = buildList {
                add(File(context.filesDir, "images"))
                add(File(context.filesDir, "textures"))
                add(File(context.filesDir, "imported_assets"))
                add(File(context.filesDir, "custom_brushes"))
                add(File(context.filesDir, "custom_patterns"))
                add(File(context.filesDir, "retouched"))
                add(File(context.filesDir, "merged"))
                add(File(context.filesDir, "thumbnails"))
                add(context.cacheDir)
                context.getExternalFilesDir(null)?.let { add(it) }
            }
            allowedRoots.any { root ->
                val canonicalRoot = root.canonicalFile.path
                val prefix = if (canonicalRoot.endsWith(File.separator)) canonicalRoot else "$canonicalRoot${File.separator}"
                canonicalTarget.startsWith(prefix)
            }
        }.getOrDefault(false)
    }

    /**
     * Resolves a local file reference (`file://` URI or absolute path) only if it lies inside allowed app asset storage.
     */
    fun resolveAllowedLocalAssetFile(context: Context, uriString: String?): File? {
        if (uriString.isNullOrBlank()) return null
        val rawFile = when {
            uriString.startsWith("/") -> File(uriString)
            uriString.startsWith("file://", ignoreCase = true) -> Uri.parse(uriString).path?.let { File(it) }
            else -> null
        } ?: return null
        return if (isAllowedLocalAssetFile(context, rawFile) && rawFile.exists() && rawFile.isFile) {
            rawFile
        } else {
            null
        }
    }

    /**
     * Reads UTF-8 text from [input] up to [maxBytes], returning null if the input exceeds the limit.
     */
    fun readTextBounded(input: InputStream, maxBytes: Int = MAX_TEXT_IMPORT_BYTES): String? {
        val bytes = readBytesBounded(input, maxBytes) ?: return null
        return bytes.toString(Charsets.UTF_8)
    }

    /**
     * Reads bytes from [input] up to [maxBytes], returning null if the stream exceeds the limit.
     */
    fun readBytesBounded(input: InputStream, maxBytes: Int): ByteArray? {
        val baos = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return null
            baos.write(buffer, 0, read)
        }
        return baos.toByteArray()
    }

    /**
     * Copies from [input] to [output] while enforcing [maxBytes]. Returns total bytes copied, or -1 if exceeded.
     */
    fun copyStreamBounded(input: InputStream, output: OutputStream, maxBytes: Long = MAX_FONT_IMPORT_BYTES): Long {
        val buffer = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxBytes) return -1L
            output.write(buffer, 0, read)
        }
        return total
    }

    /**
     * Escapes XML text and attribute values safely (`&`, `<`, `>`, `"`, `'`).
     */
    fun escapeXml(raw: String): String {
        val sb = StringBuilder(raw.length + 16)
        for (ch in raw) {
            when (ch) {
                '&' -> sb.append("&amp;")
                '<' -> sb.append("&lt;")
                '>' -> sb.append("&gt;")
                '"' -> sb.append("&quot;")
                '\'' -> sb.append("&apos;")
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    /**
     * Sanitizes a string for inclusion inside an XML comment so `--` or `>` cannot break out of the comment.
     */
    fun escapeXmlComment(raw: String): String {
        return raw
            .replace("--", "-")
            .replace("<", "")
            .replace(">", "")
            .replace("\r", " ")
            .replace("\n", " ")
            .trim()
    }

    /**
     * Verifies standard raster image container magic headers (PNG, JPEG, WebP, GIF) before decoding or saving.
     */
    fun hasValidImageMagicBytes(bytes: ByteArray): Boolean {
        if (bytes.size < 12) return false
        val isPng = bytes[0] == 0x89.toByte() &&
            bytes[1] == 0x50.toByte() &&
            bytes[2] == 0x4E.toByte() &&
            bytes[3] == 0x47.toByte() &&
            bytes[4] == 0x0D.toByte() &&
            bytes[5] == 0x0A.toByte() &&
            bytes[6] == 0x1A.toByte() &&
            bytes[7] == 0x0A.toByte()
        if (isPng) return true

        val isJpeg = bytes[0] == 0xFF.toByte() &&
            bytes[1] == 0xD8.toByte() &&
            bytes[2] == 0xFF.toByte()
        if (isJpeg) return true

        val isWebp = bytes[0] == 'R'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == 'F'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() &&
            bytes[9] == 'E'.code.toByte() &&
            bytes[10] == 'B'.code.toByte() &&
            bytes[11] == 'P'.code.toByte()
        if (isWebp) return true

        val isGif = bytes[0] == 'G'.code.toByte() &&
            bytes[1] == 'I'.code.toByte() &&
            bytes[2] == 'F'.code.toByte() &&
            bytes[3] == '8'.code.toByte() &&
            (bytes[4] == '7'.code.toByte() || bytes[4] == '9'.code.toByte()) &&
            bytes[5] == 'a'.code.toByte()
        return isGif
    }

    /**
     * Safely decodes an inline `data:image/...;base64,...` URI while enforcing a strict byte cap
     * and image container magic-byte validation.
     */
    fun decodeBoundedBase64DataImage(
        dataUri: String?,
        maxBytes: Int = MAX_IMAGE_EMBED_BYTES
    ): ByteArray? {
        if (dataUri.isNullOrBlank()) return null
        val trimmed = dataUri.trim()
        if (!trimmed.startsWith("data:image/", ignoreCase = true)) return null
        val commaIdx = trimmed.indexOf(',')
        if (commaIdx <= 0) return null
        val meta = trimmed.substring(0, commaIdx)
        if (!meta.contains(";base64", ignoreCase = true)) return null
        val b64Payload = trimmed.substring(commaIdx + 1).trim()
        if (b64Payload.isEmpty()) return null
        // Base64 expands 3 bytes into 4 chars; reject oversized payloads before allocating
        val maxBase64Chars = ((maxBytes.toLong() * 4L) / 3L) + 64L
        if (b64Payload.length.toLong() > maxBase64Chars) return null
        val bytes = runCatching {
            android.util.Base64.decode(b64Payload, android.util.Base64.DEFAULT)
        }.getOrNull() ?: return null
        if (bytes.size > maxBytes || !hasValidImageMagicBytes(bytes)) return null
        return bytes
    }

    /**
     * Produces a valid, injection-free SVG element ID.
     */
    fun sanitizeSvgId(raw: String, fallback: String = "layer"): String {
        val cleaned = raw.replace(Regex("[^A-Za-z0-9_-]"), "_").take(64)
        return when {
            cleaned.isBlank() -> fallback
            cleaned.first().isDigit() -> "id_$cleaned"
            else -> cleaned
        }
    }
}
