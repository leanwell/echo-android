package com.leanwell.echo.data

import android.graphics.BitmapFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.util.concurrent.ConcurrentHashMap

private const val MIN_HIGH_RES_PX = 600

object OfflineArtworkStore {
    private val localUriByTrackId = ConcurrentHashMap<String, String>()
    private val remoteUrlByLocalUri = ConcurrentHashMap<String, String>()
    private val lowResTrackIds = ConcurrentHashMap.newKeySet<String>()

    private val _revision = MutableStateFlow(0)
    val revision: StateFlow<Int> = _revision.asStateFlow()

    internal fun readMaxDimension(file: File): Int {
        if (!file.exists() || file.length() <= 0L) return 0
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, opts)
        return maxOf(opts.outWidth, opts.outHeight)
    }

    fun init(downloadsDir: File) {
        if (!downloadsDir.exists()) return
        val files = downloadsDir.listFiles { file ->
            file.isFile && file.extension.equals("jpg", ignoreCase = true) && file.length() > 0L
        } ?: return
        var changed = false
        for (file in files) {
            val trackId = file.nameWithoutExtension
            if (trackId.isNotBlank()) {
                val uri = file.toURI().toString()
                if (localUriByTrackId.put(trackId, uri) != uri) {
                    changed = true
                }
                if (readMaxDimension(file) < MIN_HIGH_RES_PX) {
                    lowResTrackIds.add(trackId)
                } else {
                    lowResTrackIds.remove(trackId)
                }
            }
        }
        if (changed) {
            _revision.value += 1
        }
    }

    fun register(trackId: String, file: File, remoteUrl: String?) {
        if (trackId.isBlank() || !file.exists() || file.length() <= 0L) return
        val localUri = file.toURI().toString()
        localUriByTrackId[trackId] = localUri
        if (readMaxDimension(file) >= MIN_HIGH_RES_PX) {
            lowResTrackIds.remove(trackId)
        } else {
            lowResTrackIds.add(trackId)
        }
        if (!remoteUrl.isNullOrBlank() &&
            (remoteUrl.startsWith("http://", ignoreCase = true) ||
                remoteUrl.startsWith("https://", ignoreCase = true))
        ) {
            remoteUrlByLocalUri[localUri] = remoteUrl
        }
        _revision.value += 1
    }

    fun remove(trackId: String) {
        lowResTrackIds.remove(trackId)
        val removed = localUriByTrackId.remove(trackId)
        if (removed != null) {
            _revision.value += 1
        }
    }

    fun hasLocal(trackId: String): Boolean = localUriByTrackId.containsKey(trackId)

    fun needsHighResUpgrade(trackId: String): Boolean =
        !localUriByTrackId.containsKey(trackId) || lowResTrackIds.contains(trackId)

    fun resolveLocalOrRemote(trackId: String, remoteUrl: String?): String? {
        val localUri = localUriByTrackId[trackId] ?: return remoteUrl
        if (!remoteUrl.isNullOrBlank() &&
            (remoteUrl.startsWith("http://", ignoreCase = true) ||
                remoteUrl.startsWith("https://", ignoreCase = true))
        ) {
            remoteUrlByLocalUri[localUri] = remoteUrl
        }
        return localUri
    }

    fun unwrapToRemote(url: String?): String? {
        if (url.isNullOrBlank()) return url
        return remoteUrlByLocalUri[url] ?: url
    }
}
