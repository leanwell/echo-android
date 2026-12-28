package com.leanwell.echo.service

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.SimpleBasePlayer
import androidx.media3.common.util.UnstableApi
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.leanwell.echo.data.EchoCoreRepository
import com.leanwell.echo.data.PlaybackProgress
import com.leanwell.echo.data.TrackArtworkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import uniffi.echo_core.RepeatMode
import uniffi.echo_core.Track
import uniffi.echo_core.UiStateSnapshot
import java.io.ByteArrayOutputStream
import java.io.File

@OptIn(UnstableApi::class)
class EchoSimpleBasePlayer(
    private val context: Context,
    private val repository: EchoCoreRepository,
    private val onPlayRequested: () -> Boolean,
) : SimpleBasePlayer(Looper.getMainLooper()) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var snapshot: UiStateSnapshot = repository.state.value

    @Volatile
    private var progress: PlaybackProgress = repository.progress.value

    @Volatile
    private var artwork: TrackArtworkState = repository.artworkState.value

    // Monotonic anchor eliminates the 0:09 -> 0:00 notification jump when background updates slow down.
    @Volatile
    private var anchorPositionMs: Long = repository.progress.value.positionMs

    @Volatile
    private var anchorElapsedRealtimeMs: Long = SystemClock.elapsedRealtime()

    @Volatile
    private var lastInvalidatedPositionMs: Long = repository.progress.value.positionMs

    private var cachedArtworkKey: String? = null
    private var cachedArtworkBytes: ByteArray? = null

    init {
        scope.launch {
            combine(
                repository.state,
                repository.progress,
                repository.artworkState,
            ) { snap, prog, art ->
                Triple(snap, prog, art)
            }.collect { (snap, prog, art) ->
                val nowElapsed = SystemClock.elapsedRealtime()
                val trackChanged = snap.currentTrack?.id != snapshot.currentTrack?.id
                val playStateChanged = snap.isPlaying != snapshot.isPlaying
                val bufferChanged = snap.isBuffering != snapshot.isBuffering

                val predictedPos = if (snapshot.isPlaying && !snapshot.isBuffering) {
                    (anchorPositionMs + (nowElapsed - anchorElapsedRealtimeMs)).coerceAtLeast(0L)
                } else {
                    anchorPositionMs
                }
                val newReportedPos = if (prog.positionMs > 0L || trackChanged || !snap.isPlaying) {
                    prog.positionMs
                } else {
                    snap.positionMs.toLong()
                }
                val positionJumped = kotlin.math.abs(newReportedPos - predictedPos) > 1500L

                val needsInvalidate =
                    trackChanged ||
                        playStateChanged ||
                        bufferChanged ||
                        snap.shuffle != snapshot.shuffle ||
                        snap.repeatMode != snapshot.repeatMode ||
                        snap.queueTracks.size != snapshot.queueTracks.size ||
                        snap.currentIndex != snapshot.currentIndex ||
                        art.localFilePath != artwork.localFilePath ||
                        positionJumped

                // Always keep anchor accurate on state changes, seeks, or fresh progress ticks.
                if (trackChanged || playStateChanged || bufferChanged || positionJumped || prog.positionMs != progress.positionMs) {
                    anchorPositionMs = newReportedPos.coerceAtLeast(0L)
                    anchorElapsedRealtimeMs = nowElapsed
                }

                snapshot = snap
                progress = prog
                artwork = art
                if (needsInvalidate) {
                    lastInvalidatedPositionMs = anchorPositionMs
                    invalidateState()
                }
            }
        }
    }

    private fun computeCurrentPositionMs(snap: UiStateSnapshot): Long {
        val durMs = progress.durationMs.takeIf { it > 0L }
            ?: snap.durationMs.toLong().takeIf { it > 0L }
            ?: (snap.currentTrack?.durationSecs?.toLong()?.times(1000L) ?: 0L)
        val rawPos = if (snap.isPlaying && !snap.isBuffering) {
            anchorPositionMs + (SystemClock.elapsedRealtime() - anchorElapsedRealtimeMs).coerceAtLeast(0L)
        } else {
            anchorPositionMs
        }
        return if (durMs > 0L) rawPos.coerceIn(0L, durMs) else rawPos.coerceAtLeast(0L)
    }

    override fun getState(): State {
        val snap = snapshot
        val art = artwork

        val commands = Player.Commands.Builder()
            .addAll(
                COMMAND_PLAY_PAUSE,
                COMMAND_PREPARE,
                COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
                COMMAND_SEEK_TO_NEXT,
                COMMAND_SEEK_TO_PREVIOUS,
                COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                COMMAND_SEEK_TO_MEDIA_ITEM,
                COMMAND_SET_SHUFFLE_MODE,
                COMMAND_SET_REPEAT_MODE,
                COMMAND_GET_CURRENT_MEDIA_ITEM,
                COMMAND_GET_TIMELINE,
                COMMAND_GET_METADATA,
                COMMAND_STOP,
            )
            .build()

        val playbackState = when {
            snap.currentTrack == null -> STATE_IDLE
            snap.isBuffering -> STATE_BUFFERING
            else -> STATE_READY
        }

        val playlist = snap.queueTracks.mapIndexed { index, track ->
            buildMediaItemData("$index:${track.id}", track, snap.currentTrack?.id, art)
        }

        val currentIdx = snap.currentIndex?.toInt()?.takeIf { it in playlist.indices } ?: 0

        return State.Builder()
            .setAvailableCommands(commands)
            .setPlayWhenReady(snap.isPlaying || snap.isBuffering, PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST)
            .setPlaybackState(playbackState)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setShuffleModeEnabled(snap.shuffle)
            .setRepeatMode(
                when (snap.repeatMode) {
                    RepeatMode.OFF -> REPEAT_MODE_OFF
                    RepeatMode.ALL -> REPEAT_MODE_ALL
                    RepeatMode.ONE -> REPEAT_MODE_ONE
                },
            )
            .setPlaylist(playlist)
            .setCurrentMediaItemIndex(if (playlist.isEmpty()) C.INDEX_UNSET else currentIdx)
            .setContentPositionMs { computeCurrentPositionMs(snap) }
            .build()
    }

    private fun loadNotificationArtworkBytes(file: File): ByteArray? {
        val key = "${file.absolutePath}:${file.lastModified()}:${file.length()}"
        if (key == cachedArtworkKey && cachedArtworkBytes != null) {
            return cachedArtworkBytes
        }
        return runCatching {
            val raw = BitmapFactory.decodeFile(file.absolutePath) ?: return@runCatching null
            val maxSide = 512
            val scaled = if (raw.width > maxSide || raw.height > maxSide) {
                val ratio = raw.width.toFloat() / raw.height.coerceAtLeast(1).toFloat()
                val tw = if (ratio >= 1f) maxSide else (maxSide * ratio).toInt().coerceAtLeast(1)
                val th = if (ratio >= 1f) (maxSide / ratio).toInt().coerceAtLeast(1) else maxSide
                Bitmap.createScaledBitmap(raw, tw, th, true).also {
                    if (it !== raw) raw.recycle()
                }
            } else {
                raw
            }
            val bos = ByteArrayOutputStream()
            scaled.compress(Bitmap.CompressFormat.JPEG, 88, bos)
            scaled.recycle()
            bos.toByteArray().also { bytes ->
                cachedArtworkKey = key
                cachedArtworkBytes = bytes
            }
        }.getOrNull()
    }

    private fun buildMediaItemData(
        uid: String,
        track: Track,
        activeTrackId: String?,
        art: TrackArtworkState,
    ): MediaItemData {
        // Embed local cover bytes directly (SystemUI cannot read private FileProvider URIs).
        val localFile: File? = if (track.id == activeTrackId && !art.localFilePath.isNullOrBlank()) {
            File(art.localFilePath).takeIf { it.exists() && it.length() > 0L }
        } else {
            File(context.filesDir, "downloads/${track.id}.jpg").takeIf { it.exists() && it.length() > 0L }
        }
        val artworkBytes = if (track.id == activeTrackId && localFile != null) {
            loadNotificationArtworkBytes(localFile)
        } else {
            null
        }
        val remoteUri = track.thumbnailUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse)

        val metaBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
        if (artworkBytes != null && artworkBytes.isNotEmpty()) {
            metaBuilder.setArtworkData(artworkBytes, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
        } else if (remoteUri != null) {
            metaBuilder.setArtworkUri(remoteUri)
        }
        val metadata = metaBuilder.build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setMediaMetadata(metadata)
            .build()

        val durationUs = if (track.durationSecs > 0u) {
            track.durationSecs.toLong() * 1_000_000L
        } else {
            C.TIME_UNSET
        }

        return MediaItemData.Builder(uid)
            .setMediaItem(mediaItem)
            .setMediaMetadata(metadata)
            .setDurationUs(durationUs)
            .setIsSeekable(true)
            .build()
    }

    override fun handlePrepare(): ListenableFuture<*> {
        val snap = snapshot
        if (snap.currentTrack == null) {
            val fallback = snap.downloadedTracks.firstOrNull() ?: snap.homePicks.firstOrNull()
            if (fallback != null) {
                repository.playTrackWithRadio(fallback)
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) {
            if (onPlayRequested()) {
                val snap = snapshot
                if (snap.currentTrack == null) {
                    val fallback = snap.downloadedTracks.firstOrNull() ?: snap.homePicks.firstOrNull()
                    if (fallback != null) {
                        repository.playTrackWithRadio(fallback)
                    }
                } else {
                    repository.resume()
                }
            }
        } else {
            repository.pause()
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleStop(): ListenableFuture<*> {
        repository.pause()
        return Futures.immediateVoidFuture()
    }

    override fun handleSeek(
        mediaItemIndex: Int,
        positionMs: Long,
        seekCommand: Int,
    ): ListenableFuture<*> {
        when (seekCommand) {
            COMMAND_SEEK_TO_NEXT_MEDIA_ITEM, COMMAND_SEEK_TO_NEXT -> {
                if (onPlayRequested()) {
                    repository.nextTrack()
                }
            }
            COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM, COMMAND_SEEK_TO_PREVIOUS -> {
                if (onPlayRequested()) {
                    repository.prevTrack()
                }
            }
            COMMAND_SEEK_TO_MEDIA_ITEM -> {
                val curIdx = snapshot.currentIndex?.toInt()
                if (mediaItemIndex != C.INDEX_UNSET && mediaItemIndex != curIdx) {
                    if (onPlayRequested()) {
                        repository.jumpQueue(mediaItemIndex)
                    }
                } else if (positionMs != C.TIME_UNSET) {
                    anchorPositionMs = positionMs.coerceAtLeast(0L)
                    anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()
                    repository.seekTo(positionMs)
                }
            }
            else -> {
                if (positionMs != C.TIME_UNSET) {
                    anchorPositionMs = positionMs.coerceAtLeast(0L)
                    anchorElapsedRealtimeMs = SystemClock.elapsedRealtime()
                    repository.seekTo(positionMs)
                }
            }
        }
        return Futures.immediateVoidFuture()
    }

    override fun handleSetShuffleModeEnabled(shuffleModeEnabled: Boolean): ListenableFuture<*> {
        repository.setShuffle(shuffleModeEnabled)
        return Futures.immediateVoidFuture()
    }

    override fun handleSetRepeatMode(repeatMode: Int): ListenableFuture<*> {
        repository.cycleRepeatMode()
        return Futures.immediateVoidFuture()
    }

    fun shutdown() {
        scope.cancel()
    }
}
