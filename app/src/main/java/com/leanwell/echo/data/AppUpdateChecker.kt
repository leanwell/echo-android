package com.leanwell.echo.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

data class ReleaseUpdateInfo(
    val version: String,
    val tag: String,
    val name: String,
    val notes: String,
    val releaseUrl: String,
    val downloadUrl: String,
)

sealed interface UpdateCheckState {
    data object Idle : UpdateCheckState
    data object Checking : UpdateCheckState
    data class Available(val info: ReleaseUpdateInfo) : UpdateCheckState
    data class UpToDate(val currentVersion: String) : UpdateCheckState
    data class Error(val message: String) : UpdateCheckState
}

object UpdatePrefs {
    private const val PREFS_NAME = "echo_ui_prefs"
    private const val KEY_AUTO_CHECK = "updates_auto_check"
    private const val KEY_HIDE_NOTIFS = "updates_hide_notifications"

    fun isAutoCheckEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_AUTO_CHECK, true)

    fun setAutoCheckEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_AUTO_CHECK, enabled)
            .apply()
    }

    fun isHideNotificationsEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_HIDE_NOTIFS, false)

    fun setHideNotificationsEnabled(context: Context, hidden: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_HIDE_NOTIFS, hidden)
            .apply()
    }
}

object AppUpdateChecker {
    const val GITHUB_LATEST_RELEASE_URL =
        "https://api.github.com/repos/leanwell/echo-android/releases/latest"
    const val GITHUB_RELEASES_PAGE_URL =
        "https://github.com/leanwell/echo-android/releases"
    private const val DEFAULT_VERSION = "0.1.2"

    fun installedVersion(context: Context): String {
        val raw = runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(context.packageName, 0)
            }
            info.versionName
        }.getOrNull()
        return raw?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_VERSION
    }

    fun parseSemverTriplet(raw: String): Triple<Long, Long, Long>? {
        val core = raw.trim()
            .trimStart('v', 'V')
            .split('-', '+', limit = 2)
            .firstOrNull()
            ?: return null
        if (core.isEmpty()) return null
        val parts = core.split('.')
        val major = parts.getOrNull(0)?.toLongOrNull() ?: return null
        val minor = parts.getOrNull(1)?.toLongOrNull() ?: 0L
        val patch = parts.getOrNull(2)?.toLongOrNull() ?: 0L
        return Triple(major, minor, patch)
    }

    fun isNewerSemver(latestTag: String, currentVersion: String): Boolean {
        val latest = parseSemverTriplet(latestTag) ?: return false
        val current = parseSemverTriplet(currentVersion) ?: return false
        if (latest.first != current.first) return latest.first > current.first
        if (latest.second != current.second) return latest.second > current.second
        return latest.third > current.third
    }

    fun selectApkDownloadUrl(assets: List<Pair<String, String>>, fallbackUrl: String): String {
        val apkAssets = assets.filter { (name, url) ->
            name.endsWith(".apk", ignoreCase = true) && url.isNotBlank()
        }
        val preferred = apkAssets.firstOrNull { (name, _) ->
            name.contains("arm64", ignoreCase = true) || name.contains("universal", ignoreCase = true)
        } ?: apkAssets.firstOrNull()
        return preferred?.second ?: fallbackUrl
    }

    fun parseLatestReleaseJson(json: String, currentVersion: String): UpdateCheckState {
        return runCatching {
            val root = SettingsJsonCodec.parseJsonObject(json)
            val tagName = (root["tag_name"] as? String)?.trim().orEmpty()
            if (tagName.isEmpty()) {
                return UpdateCheckState.Error("Invalid release response: missing tag_name")
            }
            if (!isNewerSemver(tagName, currentVersion)) {
                return UpdateCheckState.UpToDate(currentVersion)
            }
            val version = tagName.trimStart('v', 'V')
            val name = (root["name"] as? String)?.trim().orEmpty().ifEmpty { tagName }
            val htmlUrl = (root["html_url"] as? String)?.trim().orEmpty()
                .ifEmpty { GITHUB_RELEASES_PAGE_URL }
            val body = (root["body"] as? String).orEmpty()
            val notes = body.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(3)
                .joinToString(" · ")
            @Suppress("UNCHECKED_CAST")
            val rawAssets = (root["assets"] as? List<Any?>).orEmpty()
            val assetPairs = rawAssets.mapNotNull { entry ->
                val obj = entry as? Map<String, Any?> ?: return@mapNotNull null
                val assetName = obj["name"] as? String ?: return@mapNotNull null
                val assetUrl = obj["browser_download_url"] as? String ?: return@mapNotNull null
                assetName to assetUrl
            }
            val downloadUrl = selectApkDownloadUrl(assetPairs, htmlUrl)
            UpdateCheckState.Available(
                ReleaseUpdateInfo(
                    version = version,
                    tag = tagName,
                    name = name,
                    notes = notes,
                    releaseUrl = htmlUrl,
                    downloadUrl = downloadUrl,
                ),
            )
        }.getOrElse { err ->
            UpdateCheckState.Error("Invalid release response: ${err.message ?: "parse error"}")
        }
    }

    suspend fun checkLatestRelease(currentVersion: String): UpdateCheckState = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(GITHUB_LATEST_RELEASE_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 10_000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "Echo/$currentVersion (Android)")
            }
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                return@withContext UpdateCheckState.UpToDate(currentVersion)
            }
            if (code !in 200..299) {
                return@withContext UpdateCheckState.Error("GitHub API returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            parseLatestReleaseJson(body, currentVersion)
        } catch (err: Exception) {
            UpdateCheckState.Error(err.message ?: "Network error")
        } finally {
            conn?.disconnect()
        }
    }
}
