package com.example.ui.editor

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.max

enum class UpdateChannel(val label: String, val subtitle: String) {
    STABLE("Stable", "Verified public releases only"),
    PRERELEASE("Pre-release", "Includes beta & RC builds")
}

data class AppUpdateInfo(
    val tagName: String,
    val versionName: String,
    val releaseName: String,
    val bodyNotes: String,
    val publishedAt: String,
    val releasePageUrl: String,
    val apkDownloadUrl: String?,
    val apkName: String?,
    val apkSizeBytes: Long,
    val isPreRelease: Boolean
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class UpToDate(val currentVersion: String, val checkedAtMillis: Long) : UpdateCheckState
    data class UpdateAvailable(val info: AppUpdateInfo) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

/**
 * Privacy-first, Google Play-compliant GitHub Releases update checker.
 *
 * - Zero dynamic code execution and zero restricted `REQUEST_INSTALL_PACKAGES` permission.
 * - Uses only standard HTTPS `releases` JSON API on user request (or opt-in auto-check).
 * - Opens verified `https://github.com/` release/APK links via `Intent.ACTION_VIEW`.
 */
object AppUpdater {
    private const val REPO_OWNER = "uznom"
    private const val REPO_NAME = "PixelVect"
    private const val LATEST_RELEASE_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases/latest"
    private const val ALL_RELEASES_URL =
        "https://api.github.com/repos/$REPO_OWNER/$REPO_NAME/releases?per_page=10"
    const val RELEASES_PAGE_URL =
        "https://github.com/$REPO_OWNER/$REPO_NAME/releases"

    private const val PREFS_NAME = "pixelvect_updater_prefs"
    private const val KEY_AUTO_CHECK = "auto_check_enabled"
    private const val KEY_CHANNEL = "update_channel"
    private const val KEY_LAST_CHECKED_MS = "last_checked_ms"
    private const val KEY_DISMISSED_TAG = "dismissed_tag"
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 10_000

    fun isAutoCheckEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_AUTO_CHECK, false)
    }

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_AUTO_CHECK, enabled).apply()
    }

    fun getChannel(context: Context): UpdateChannel {
        val raw = prefs(context).getString(KEY_CHANNEL, UpdateChannel.STABLE.name)
        return runCatching { UpdateChannel.valueOf(raw ?: UpdateChannel.STABLE.name) }
            .getOrDefault(UpdateChannel.STABLE)
    }

    fun setChannel(context: Context, channel: UpdateChannel) {
        prefs(context).edit().putString(KEY_CHANNEL, channel.name).apply()
    }

    fun getLastCheckedMillis(context: Context): Long {
        return prefs(context).getLong(KEY_LAST_CHECKED_MS, 0L)
    }

    fun setLastCheckedMillis(context: Context, timestampMs: Long) {
        prefs(context).edit().putLong(KEY_LAST_CHECKED_MS, timestampMs).apply()
    }

    fun getDismissedTag(context: Context): String? {
        return prefs(context).getString(KEY_DISMISSED_TAG, null)?.takeIf { it.isNotBlank() }
    }

    fun dismissTag(context: Context, tagName: String) {
        prefs(context).edit().putString(KEY_DISMISSED_TAG, tagName).apply()
    }

    fun shouldAutoCheckNow(context: Context, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (!isAutoCheckEnabled(context)) return false
        val last = getLastCheckedMillis(context)
        val oneDayMs = 24L * 60L * 60L * 1000L
        return (nowMs - last) >= oneDayMs
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    suspend fun checkForUpdates(
        context: Context,
        channel: UpdateChannel = getChannel(context),
        currentVersion: String = BuildConfig.VERSION_NAME
    ): UpdateCheckState = withContext(Dispatchers.IO) {
        val endpoint = if (channel == UpdateChannel.STABLE) LATEST_RELEASE_URL else ALL_RELEASES_URL
        var conn: HttpURLConnection? = null
        try {
            val url = URL(endpoint)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "PixelVectStudio/$currentVersion")
            }

            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                val now = System.currentTimeMillis()
                setLastCheckedMillis(context, now)
                return@withContext UpdateCheckState.UpToDate(currentVersion, now)
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckState.Error(
                    when (code) {
                        403, 429 -> "GitHub API rate limit reached. Try again later."
                        else -> "Update server returned HTTP $code."
                    }
                )
            }

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val releaseObj = if (channel == UpdateChannel.STABLE) {
                JSONObject(body)
            } else {
                val arr = JSONArray(body)
                var chosen: JSONObject? = null
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    if (obj.optBoolean("draft", false)) continue
                    chosen = obj
                    break
                }
                chosen
            }

            val now = System.currentTimeMillis()
            setLastCheckedMillis(context, now)

            if (releaseObj == null || releaseObj.optBoolean("draft", false)) {
                return@withContext UpdateCheckState.UpToDate(currentVersion, now)
            }

            val info = parseReleaseJson(releaseObj)
                ?: return@withContext UpdateCheckState.Error("Could not parse release metadata.")

            if (compareVersions(info.versionName, currentVersion) > 0) {
                UpdateCheckState.UpdateAvailable(info)
            } else {
                UpdateCheckState.UpToDate(currentVersion, now)
            }
        } catch (e: java.net.UnknownHostException) {
            UpdateCheckState.Error("No internet connection. PixelVect works offline.")
        } catch (e: java.net.SocketTimeoutException) {
            UpdateCheckState.Error("Connection timed out while checking GitHub Releases.")
        } catch (e: Exception) {
            UpdateCheckState.Error("Unable to check for updates right now.")
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseReleaseJson(obj: JSONObject): AppUpdateInfo? {
        val tagName = obj.optString("tag_name", "").trim()
        if (tagName.isEmpty()) return null
        val versionName = normalizeVersion(tagName)
        val releaseName = obj.optString("name", tagName).trim().ifEmpty { tagName }
        val bodyNotes = obj.optString("body", "").trim()
        val publishedAt = obj.optString("published_at", "").trim()
        val htmlUrl = obj.optString("html_url", RELEASES_PAGE_URL).trim()
        val isPreRelease = obj.optBoolean("prerelease", false)

        var apkUrl: String? = null
        var apkName: String? = null
        var apkSize = 0L
        val assets = obj.optJSONArray("assets")
        if (assets != null) {
            for (i in 0 until assets.length()) {
                val asset = assets.optJSONObject(i) ?: continue
                val name = asset.optString("name", "")
                val dl = asset.optString("browser_download_url", "")
                if (name.lowercase(Locale.US).endsWith(".apk") && isAllowedUpdateUrl(dl)) {
                    apkUrl = dl
                    apkName = name
                    apkSize = asset.optLong("size", 0L)
                    // Prefer universal or release APK if multiple exist
                    if (name.lowercase(Locale.US).contains("release") || name.lowercase(Locale.US).contains("universal")) {
                        break
                    }
                }
            }
        }

        return AppUpdateInfo(
            tagName = tagName,
            versionName = versionName,
            releaseName = releaseName,
            bodyNotes = bodyNotes,
            publishedAt = publishedAt,
            releasePageUrl = if (isAllowedUpdateUrl(htmlUrl)) htmlUrl else RELEASES_PAGE_URL,
            apkDownloadUrl = apkUrl,
            apkName = apkName,
            apkSizeBytes = apkSize,
            isPreRelease = isPreRelease
        )
    }

    internal fun normalizeVersion(raw: String): String {
        return raw.trim().removePrefix("v").removePrefix("V").trim()
    }

    /**
     * Compares semantic versions (`1.2.3`, `v1.2.3-beta.1`, `1.10.0`).
     * Returns `> 0` if `remote` is newer than `local`, `< 0` if older, `0` if equal.
     */
    fun compareVersions(remote: String, local: String): Int {
        val rClean = normalizeVersion(remote)
        val lClean = normalizeVersion(local)
        val rCore = rClean.substringBefore("-").substringBefore("+")
        val lCore = lClean.substringBefore("-").substringBefore("+")
        val rParts = rCore.split(".").map { it.toIntOrNull() ?: 0 }
        val lParts = lCore.split(".").map { it.toIntOrNull() ?: 0 }
        val count = max(rParts.size, lParts.size)
        for (i in 0 until count) {
            val rv = rParts.getOrElse(i) { 0 }
            val lv = lParts.getOrElse(i) { 0 }
            if (rv != lv) return rv.compareTo(lv)
        }
        val rPre = rClean.substringAfter("-", missingDelimiterValue = "")
        val lPre = lClean.substringAfter("-", missingDelimiterValue = "")
        if (rPre.isEmpty() && lPre.isNotEmpty()) return 1
        if (rPre.isNotEmpty() && lPre.isEmpty()) return -1
        if (rPre != lPre) return rPre.compareTo(lPre, ignoreCase = true)
        return 0
    }

    internal fun isAllowedUpdateUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("https://github.com/$REPO_OWNER/$REPO_NAME".lowercase(Locale.US)) ||
            lower.startsWith("https://github.com/") ||
            lower.startsWith("https://objects.githubusercontent.com/")
    }

    fun openUpdateUrl(context: Context, url: String) {
        if (!isAllowedUpdateUrl(url)) {
            Toast.makeText(context, "Invalid update link.", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(context, "No browser found to open release page.", Toast.LENGTH_SHORT).show()
        }
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return ""
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1.0) String.format(Locale.US, "%.1f MB", mb)
        else String.format(Locale.US, "%d KB", (bytes / 1024L).coerceAtLeast(1L))
    }

    fun formatTimestamp(ms: Long): String {
        if (ms <= 0L) return "Never checked"
        return try {
            SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()).format(Date(ms))
        } catch (_: Exception) {
            "Recently"
        }
    }

    fun formatPublishedDate(iso: String): String {
        if (iso.length < 10) return iso
        return iso.substring(0, 10)
    }
}
