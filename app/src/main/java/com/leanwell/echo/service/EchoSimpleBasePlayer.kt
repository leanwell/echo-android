package com.leanwell.echo.service

import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.annotation.OptIn
import androidx.core.content.FileProvider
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

    init {
        scope.launch {
            combine(
                repository.state,
                repository.progress,
                repository.artworkState,
            ) { snap, prog, art ->
                Triple(snap, prog, art)
            }.collect { (snap, prog, art) ->
                val needsInvalidate =
                    snap.currentTrack?.id != snapshot.currentTrack?.id ||
                        snap.isPlaying != snapshot.isPlaying ||
                        snap.isBuffering != snapshot.isBuffering ||
                        snap.shuffle != snapshot.shuffle ||
                        snap.repeatMode != snapshot.repeatMode ||
                        snap.queueTracks.size != snapshot.queueTracks.size ||
                        snap.currentIndex != snapshot.currentIndex ||
                        art.localFilePath != artwork.localFilePath ||
                        kotlin.math.abs(prog.positionMs - progress.positionMs) > 900L

                snapshot = snap
                progress = prog
                artwork = art
                if (needsInvalidate) {
                    invalidateState()
                }
            }
        }
    }

    override fun getState(): State {
        val snap = snapshot
        val prog = progress
        val art = artwork

        val commands = Player.Commands.Builder()
            .addAll(
                COMMAND_PLAY_PAUSE,
                COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM,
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

        val playlist = snap.queueTracks.map { track ->
            buildMediaItemData(track, snap.currentTrack?.id, art)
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
            .setContentPositionMs {
                if (snap.isPlaying) {
                    progress.positionMs
                } else {
                    snap.positionMs.toLong()
                }
            }
            .build()
    }

    private fun buildMediaItemData(
        track: Track,
        activeTrackId: String?,
        art: TrackArtworkState,
    ): MediaItemData {
        val artUri: Uri? = if (track.id == activeTrackId && !art.localFilePath.isNullOrBlank()) {
            runCatching {
                FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    File(art.localFilePath),
                )
            }.getOrNull()
        } else {
            track.thumbnailUrl?.takeIf { it.isNotBlank() }?.let(Uri::parse)
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(artUri)
            .build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setMediaMetadata(metadata)
            .build()

        val durationUs = if (track.durationSecs > 0u) {
            track.durationSecs.toLong() * 1_000_000L
        } else {
            C.TIME_UNSET
        }

        return MediaItemData.Builder(track.id)
            .setMediaItem(mediaItem)
            .setMediaMetadata(metadata)
            .setDurationUs(durationUs)
            .setIsSeekable(true)
            .build()
    }

    override fun handleSetPlayWhenReady(playWhenReady: Boolean): ListenableFuture<*> {
        if (playWhenReady) {
            if (onPlayRequested()) {
                repository.resume()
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
                    repository.seekTo(positionMs)
                }
            }
            else -> {
                if (positionMs != C.TIME_UNSET) {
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
