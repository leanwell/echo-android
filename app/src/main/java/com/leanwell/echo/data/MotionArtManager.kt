package com.leanwell.echo.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Fetches, validates, and caches 720p Apple Music animated cover art loops
 * (`https://artwork.boidu.dev` -> `https://mvod.itunes.apple.com/...mp4`),
 * enforcing the `ECHO_ANDROID_PORT_SPEC.md` Section 6.2 security, rate-limit,
 * 7-day miss TTL, and 50 MB / 200 MB disk cache rules.
 */
class MotionArtManager(
    context: Context,
) {
    private val cacheDir = File(context.cacheDir, "echo-motion").apply { mkdirs() }
    private val metaFile = File(context.filesDir, "motion_art_meta.tsv")
    private val opMutex = Mutex()

    private val sessionUnsupported = HashSet<String>()
    private var backoffUntilMs: Long = 0L
    private var nextBackoffSecs: Long = INITIAL_BACKOFF_SECS

    // key -> (videoUrl nullable, checkedAtMs)
    private val metaMap = HashMap<String, Pair<String?, Long>>()

    init {
        loadMeta()
        pruneMotionDir()
    }

    suspend fun resolveMotionVideoPath(
        title: String,
        artist: String,
        album: String?,
        durationSecs: Int,
    ): String? = withContext(Dispatchers.IO) {
        val albumOrTitle = album?.takeIf { it.isNotBlank() } ?: title
        val key = buildCacheKey(artist = artist, albumOrTitle = albumOrTitle)
        if (key in sessionUnsupported) return@withContext null

        opMutex.withLock {
            val existingMeta = metaMap[key]
            var remoteUrl: String? = null
            if (existingMeta != null) {
                val (cachedUrl, checkedAt) = existingMeta
                if (cachedUrl != null && isAllowedMotionVideoUrl(cachedUrl)) {
                    val file = targetFileForUrl(cachedUrl)
                    if (file.exists() && file.length() > 1024L) {
                        file.setLastModified(System.currentTimeMillis())
                        return@withLock file.absolutePath
                    }
                    remoteUrl = cachedUrl
                } else if (cachedUrl == null) {
                    val ageMs = System.currentTimeMillis() - checkedAt
                    if (ageMs < NOT_FOUND_TTL_MS) {
                        return@withLock null
                    }
                }
            }

            if (remoteUrl == null) {
                val now = System.currentTimeMillis()
                if (now < backoffUntilMs) {
                    return@withLock null
                }
                remoteUrl = queryArtworkEndpoint(
                    title = title,
                    primaryArtist = extractPrimaryArtist(artist),
                    album = albumOrTitle,
                    durationSecs = durationSecs,
                )
                metaMap[key] = remoteUrl to System.currentTimeMillis()
                saveMeta()
            }

            val validUrl = remoteUrl?.takeIf { isAllowedMotionVideoUrl(it) } ?: return@withLock null
            val outFile = targetFileForUrl(validUrl)
            if (outFile.exists() && outFile.length() > 1024L) {
                return@withLock outFile.absolutePath
            }
            if (downloadVideo(validUrl, outFile)) {
                pruneMotionDir()
                return@withLock outFile.absolutePath
            } else {
                sessionUnsupported += key
                return@withLock null
            }
        }
    }

    fun markUnsupported(title: String, artist: String, album: String?) {
        val key = buildCacheKey(artist = artist, albumOrTitle = album?.takeIf { it.isNotBlank() } ?: title)
        sessionUnsupported += key
    }

    fun clearCache() {
        metaMap.clear()
        metaFile.delete()
        cacheDir.listFiles()?.forEach { it.delete() }
    }

    private fun queryArtworkEndpoint(
        title: String,
        primaryArtist: String,
        album: String,
        durationSecs: Int,
    ): String? {
        val qs = buildString {
            append("?s=").append(URLEncoder.encode(title, StandardCharsets.UTF_8.name()))
            append("&a=").append(URLEncoder.encode(primaryArtist, StandardCharsets.UTF_8.name()))
            append("&al=").append(URLEncoder.encode(album, StandardCharsets.UTF_8.name()))
            if (durationSecs > 0) {
                append("&d=").append(durationSecs)
            }
        }
        val conn = (URL("https://artwork.boidu.dev$qs").openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.connectTimeout = 5000
            conn.readTimeout = 5000
            conn.requestMethod = "GET"
            val code = conn.responseCode
            if (code == 429 || code == 502 || code == 503) {
                val now = System.currentTimeMillis()
                backoffUntilMs = now + nextBackoffSecs * 1000L
                nextBackoffSecs = (nextBackoffSecs * 2L).coerceAtMost(MAX_BACKOFF_SECS)
                return null
            }
            if (code !in 200..299) {
                return null
            }
            nextBackoffSecs = INITIAL_BACKOFF_SECS
            backoffUntilMs = 0L
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            extractVideoUrlFromJson(body)?.takeIf { isAllowedMotionVideoUrl(it) }
        } catch (_: Exception) {
            null
        } finally {
            conn.disconnect()
        }
    }

    private fun downloadVideo(videoUrl: String, destFile: File): Boolean {
        val partFile = File(cacheDir, "${destFile.name}.part")
        val conn = (URL(videoUrl).openConnection() as? HttpURLConnection) ?: return false
        return try {
            conn.connectTimeout = 10_000
            conn.readTimeout = 30_000
            conn.requestMethod = "GET"
            if (conn.responseCode !in 200..299) return false
            val declaredLen = conn.contentLengthLong
            if (declaredLen > MAX_SINGLE_FILE_BYTES) return false

            var total = 0L
            conn.inputStream.use { input ->
                FileOutputStream(partFile).use { out ->
                    val buf = ByteArray(16 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        total += read
                        if (total > MAX_SINGLE_FILE_BYTES) {
                            partFile.delete()
                            return false
                        }
                        out.write(buf, 0, read)
                    }
                }
            }
            if (total < 1024L) {
                partFile.delete()
                return false
            }
            if (destFile.exists()) destFile.delete()
            partFile.renameTo(destFile)
        } catch (_: Exception) {
            partFile.delete()
            false
        } finally {
            conn.disconnect()
        }
    }

    private fun targetFileForUrl(url: String): File {
        val hash = fnv1a64(url)
        return File(cacheDir, String.format(java.util.Locale.US, "%016x.mp4", hash))
    }

    private fun pruneMotionDir() {
        val files = cacheDir.listFiles() ?: return
        files.filter { it.name.endsWith(".part") }.forEach { it.delete() }
        val active = files.filter { it.isFile && it.name.endsWith(".mp4") }
            .sortedBy { it.lastModified() }
            .toMutableList()
        var total = active.sumOf { it.length() }
        while (total > MAX_MOTION_DIR_BYTES && active.isNotEmpty()) {
            val oldest = active.removeAt(0)
            total -= oldest.length()
            oldest.delete()
        }
    }

    private fun loadMeta() {
        if (!metaFile.exists()) return
        runCatching {
            metaFile.readLines().forEach { line ->
                val parts = line.split('\t')
                if (parts.size == 3) {
                    val key = parts[0]
                    val url = parts[1].takeIf { it.isNotBlank() && isAllowedMotionVideoUrl(it) }
                    val ts = parts[2].toLongOrNull() ?: 0L
                    metaMap[key] = url to ts
                }
            }
        }
    }

    private fun saveMeta() {
        runCatching {
            val content = buildString {
                metaMap.forEach { (k, pair) ->
                    append(k.replace('\t', ' ').replace('\n', ' '))
                    append('\t')
                    append(pair.first.orEmpty())
                    append('\t')
                    append(pair.second)
                    append('\n')
                }
            }
            metaFile.writeText(content)
        }
    }

    companion object {
        private const val NOT_FOUND_TTL_MS = 7L * 24L * 3600L * 1000L
        private const val INITIAL_BACKOFF_SECS = 600L
        private const val MAX_BACKOFF_SECS = 7200L
        private const val MAX_SINGLE_FILE_BYTES = 50L * 1024L * 1024L
        private const val MAX_MOTION_DIR_BYTES = 200L * 1024L * 1024L

        private val VIDEO_URL_REGEX = Regex(""""videoUrl"\s*:\s*"([^"]+)"""")

        fun isAllowedMotionVideoUrl(rawUrl: String): Boolean {
            if (rawUrl.isBlank()) return false
            val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
            val scheme = uri.scheme?.lowercase() ?: return false
            val host = uri.host?.lowercase() ?: return false
            return scheme == "https" && host == "mvod.itunes.apple.com"
        }

        fun extractPrimaryArtist(artist: String): String =
            artist.split(',', '&', '•')
                .firstOrNull { it.isNotBlank() }
                ?.trim()
                .orEmpty()

        fun buildCacheKey(artist: String, albumOrTitle: String): String {
            val primary = extractPrimaryArtist(artist).lowercase()
            val title = albumOrTitle.trim().lowercase()
            return "$primary|$title"
        }

        fun extractVideoUrlFromJson(body: String): String? {
            val raw = VIDEO_URL_REGEX.find(body)?.groupValues?.getOrNull(1) ?: return null
            return raw.replace("\\/", "/")
        }

        private fun fnv1a64(input: String): Long {
            var hash = -3750763034362895579L // 0xcbf29ce484222325UL.toLong()
            val prime = 1099511628211L
            for (b in input.toByteArray(StandardCharsets.UTF_8)) {
                hash = (hash xor (b.toLong() and 0xFFL)) * prime
            }
            return hash
        }
    }
}
