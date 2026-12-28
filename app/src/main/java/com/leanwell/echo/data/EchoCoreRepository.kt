package com.leanwell.echo.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import uniffi.echo_core.AlbumItem
import uniffi.echo_core.AmbientPaletteBridge
import uniffi.echo_core.AppSettings
import uniffi.echo_core.ArtistDetail
import uniffi.echo_core.ArtistItem
import uniffi.echo_core.EchoCore
import uniffi.echo_core.EchoEventListener
import uniffi.echo_core.EqSettingsBridge
import uniffi.echo_core.ExpandedTab
import uniffi.echo_core.KaraokeSettings
import uniffi.echo_core.ListeningStats
import uniffi.echo_core.LyricsSource
import uniffi.echo_core.ProgressThrottleMode
import uniffi.echo_core.SearchFilterTab
import uniffi.echo_core.TempStorageStats
import uniffi.echo_core.Track
import uniffi.echo_core.UiStateSnapshot
import uniffi.echo_core.initEchoLogging
import com.leanwell.echo.ui.components.upgradeArtworkUrl
import java.io.File
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val audioLevel: Float = 0f,
)

data class TrackArtworkState(
    val trackId: String? = null,
    val localFilePath: String? = null,
    val coverLuminance: Float = 0f,
    val palette: AmbientPaletteBridge = AmbientPaletteBridge(
        primaryH = 0.68f,
        primaryS = 0.48f,
        primaryL = 0.16f,
        secondaryH = 0.80f,
        secondaryS = 0.45f,
        secondaryL = 0.14f,
    ),
)

data class UiToast(
    val message: String,
    val isError: Boolean,
    val id: Long = System.nanoTime(),
)

data class ErrorBanner(
    val summary: String,
    val rawDetail: String,
)

class EchoCoreRepository(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private var stateFlowOpt: MutableStateFlow<UiStateSnapshot>? = null
    private val _state: MutableStateFlow<UiStateSnapshot>
    val state: StateFlow<UiStateSnapshot>

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private val _artworkState = MutableStateFlow(TrackArtworkState())
    val artworkState: StateFlow<TrackArtworkState> = _artworkState.asStateFlow()

    private val _toasts = MutableSharedFlow<UiToast>(extraBufferCapacity = 16)
    val toasts: SharedFlow<UiToast> = _toasts.asSharedFlow()

    private val _errorBanner = MutableStateFlow<ErrorBanner?>(null)
    val errorBanner: StateFlow<ErrorBanner?> = _errorBanner.asStateFlow()

    private val core: EchoCore
    private var artworkJob: Job? = null
    private var lastArtworkKey: String? = null

    private var isAppForeground: Boolean = true
    private var isExpandedOpen: Boolean = false
    private var isAudioMeterActive: Boolean = false
    private val backfillAttemptedIds = ConcurrentHashMap.newKeySet<String>()

    init {
        OfflineArtworkStore.init(File(appContext.filesDir, "downloads"))
        System.loadLibrary("echo_core")
        initEchoLogging()

        val tempDir = File(context.cacheDir, "echo-stream-tmp").apply { mkdirs() }
        val listener = object : EchoEventListener {
            override fun onStateChanged(snapshot: UiStateSnapshot) {
                stateFlowOpt?.value = snapshot
                _progress.value = PlaybackProgress(
                    positionMs = snapshot.positionMs.toLong(),
                    durationMs = snapshot.durationMs.toLong(),
                    audioLevel = _progress.value.audioLevel,
                )
                refreshArtworkIfNeeded(snapshot.currentTrack)
                backfillDownloadedArtwork(snapshot)
            }

            override fun onPlaybackProgress(posMs: ULong, durationMs: ULong, audioLevel: Float) {
                _progress.value = PlaybackProgress(
                    positionMs = posMs.toLong(),
                    durationMs = durationMs.toLong(),
                    audioLevel = audioLevel,
                )
            }

            override fun onToast(message: String, isError: Boolean) {
                _toasts.tryEmit(UiToast(message = message, isError = isError))
            }

            override fun onErrorBanner(summary: String, rawDetail: String) {
                _errorBanner.value = ErrorBanner(summary = summary, rawDetail = rawDetail)
            }
        }

        core = EchoCore(
            dataDir = context.filesDir.absolutePath,
            cacheDir = context.cacheDir.absolutePath,
            tempDir = tempDir.absolutePath,
            listener = listener,
        )
        val initial = core.snapshot()
        _state = MutableStateFlow(initial)
        stateFlowOpt = _state
        state = _state.asStateFlow()
        _progress.value = PlaybackProgress(
            positionMs = initial.positionMs.toLong(),
            durationMs = initial.durationMs.toLong(),
        )
        syncProgressThrottle()
    }

    private fun refreshArtworkIfNeeded(track: Track?) {
        if (track == null) {
            lastArtworkKey = null
            _artworkState.value = TrackArtworkState()
            return
        }
        val key = "${track.id}|${track.thumbnailUrl.orEmpty()}"
        if (key == lastArtworkKey) return
        lastArtworkKey = key

        val trackId = track.id
        val thumbUrl = track.thumbnailUrl
        artworkJob?.cancel()
        artworkJob = scope.launch {
            val localDownloadArt = File(appContext.filesDir, "downloads/$trackId.jpg")
            if (localDownloadArt.exists() && localDownloadArt.length() > 0L) {
                val info = runCatching {
                    core.prepareCroppedArtwork(trackId, localDownloadArt.toURI().toString())
                }.getOrNull()
                if (_state.value.currentTrack?.id == trackId) {
                    _artworkState.value = TrackArtworkState(
                        trackId = trackId,
                        localFilePath = info?.localFilePath ?: localDownloadArt.absolutePath,
                        coverLuminance = info?.coverLuminance ?: 0.25f,
                        palette = info?.palette ?: _artworkState.value.palette,
                    )
                }
                return@launch
            }
            if (_state.value.offlineMode || thumbUrl.isNullOrBlank()) {
                return@launch
            }
            val info = runCatching { core.prepareCroppedArtwork(trackId, thumbUrl) }.getOrNull()
                ?: return@launch
            if (_state.value.currentTrack?.id == trackId) {
                _artworkState.value = TrackArtworkState(
                    trackId = trackId,
                    localFilePath = info.localFilePath,
                    coverLuminance = info.coverLuminance,
                    palette = info.palette,
                )
            }
        }
    }

    private fun backfillDownloadedArtwork(snapshot: UiStateSnapshot) {
        if (snapshot.offlineMode) return
        for (track in snapshot.downloadedTracks) {
            if (OfflineArtworkStore.needsHighResUpgrade(track.id) && backfillAttemptedIds.add(track.id)) {
                cacheTrackArtworkForOffline(track, forceUpgrade = true)
            }
        }
    }

    private fun downloadUrlToFile(url: String, dest: File): Boolean = runCatching {
        URL(url).openStream().use { input ->
            dest.outputStream().use { output -> input.copyTo(output) }
        }
        dest.exists() && dest.length() > 0L
    }.getOrDefault(false)

    private fun cacheTrackArtworkForOffline(track: Track, forceUpgrade: Boolean = false) {
        val rawUrl = track.thumbnailUrl?.takeIf { it.isNotBlank() } ?: return
        val remoteUrl = OfflineArtworkStore.unwrapToRemote(rawUrl) ?: return
        if (!remoteUrl.startsWith("http://", ignoreCase = true) &&
            !remoteUrl.startsWith("https://", ignoreCase = true)
        ) {
            return
        }
        val upgradedUrl = upgradeArtworkUrl(remoteUrl, 1080)
        scope.launch {
            runCatching {
                val dir = File(appContext.filesDir, "downloads").apply { mkdirs() }
                val dest = File(dir, "${track.id}.jpg")
                if (dest.exists() &&
                    dest.length() > 0L &&
                    !forceUpgrade &&
                    !OfflineArtworkStore.needsHighResUpgrade(track.id)
                ) {
                    OfflineArtworkStore.register(track.id, dest, remoteUrl)
                    return@launch
                }
                val part = File(dir, "${track.id}.jpg.part")
                val downloaded = downloadUrlToFile(upgradedUrl, part) ||
                    (upgradedUrl != remoteUrl && downloadUrlToFile(remoteUrl, part))
                if (downloaded) {
                    val existingDim = OfflineArtworkStore.readMaxDimension(dest)
                    val newDim = OfflineArtworkStore.readMaxDimension(part)
                    if (dest.exists() && existingDim > 0 && newDim < existingDim) {
                        part.delete()
                        OfflineArtworkStore.register(track.id, dest, remoteUrl)
                        return@launch
                    }
                    if (dest.exists()) dest.delete()
                    if (part.renameTo(dest)) {
                        OfflineArtworkStore.register(track.id, dest, remoteUrl)
                    } else {
                        part.copyTo(dest, overwrite = true)
                        part.delete()
                        OfflineArtworkStore.register(track.id, dest, remoteUrl)
                    }
                } else {
                    part.delete()
                }
            }
        }
    }

    fun setAppForeground(foreground: Boolean) {
        isAppForeground = foreground
        syncProgressThrottle()
    }

    fun setExpandedOpen(expanded: Boolean) {
        isExpandedOpen = expanded
        core.setExpandedOpen(expanded)
        syncProgressThrottle()
    }

    fun setAudioMeterActive(active: Boolean) {
        if (isAudioMeterActive != active) {
            isAudioMeterActive = active
            syncProgressThrottle()
        }
    }

    private fun syncProgressThrottle() {
        val snap = _state.value
        val browseAudioActive = snap.shaderSettings.enabled &&
            snap.shaderSettings.audioReactive &&
            snap.shaderSettings.showOnBrowsePages
        val mode = when {
            !isAppForeground -> ProgressThrottleMode.BACKGROUND0_HZ
            snap.gameMode -> ProgressThrottleMode.GAME_MODE1_HZ
            isExpandedOpen || isAudioMeterActive || browseAudioActive -> ProgressThrottleMode.EXPANDED30_HZ
            else -> ProgressThrottleMode.BROWSE4_HZ
        }
        core.setProgressMode(mode)
    }

    fun setNetworkPolicy(isMetered: Boolean, isBatterySaver: Boolean) {
        core.setNetworkPolicy(isMetered, isBatterySaver)
    }

    fun setNetworkOffline(isOffline: Boolean) {
        core.setNetworkOffline(isOffline)
    }

    fun setFocusDuckGain(gain: Float) {
        core.setFocusDuckGain(gain)
    }

    fun setAudioOutputDevice(deviceId: Int) {
        core.setAudioOutputDevice(deviceId)
    }

    fun dismissErrorBanner() {
        _errorBanner.value = null
    }

    fun loadHome(forceRefresh: Boolean = false) = core.loadHome(forceRefresh)
    fun loadDiscover() = core.loadDiscover()
    fun refreshDiscover() = core.refreshDiscover()
    fun liveSearch(query: String) = core.liveSearch(query)
    fun submitSearch(query: String) = core.submitSearch(query)
    fun setSearchFilter(filter: SearchFilterTab) = core.setSearchFilter(filter)
    fun removeSearchHistoryItem(query: String) = core.removeSearchHistoryItem(query)
    fun clearSearchHistory() = core.clearSearchHistory()
    fun setIncludeYoutubeVideos(enabled: Boolean) = core.setIncludeYoutubeVideos(enabled)

    fun playTrackWithRadio(track: Track) = core.playTrackWithRadio(track)
    fun playCollectionAt(tracks: List<Track>, index: Int, isPlaylist: Boolean, shuffle: Boolean) {
        core.playCollectionAt(tracks, index.toUInt(), isPlaylist, shuffle)
    }

    fun togglePlayPause() = core.togglePlayPause()
    fun pause() = core.pause()
    fun resume() = core.resume()
    fun stop() = core.stop()
    fun nextTrack() = core.nextTrack()
    fun prevTrack() = core.prevTrack()
    fun seekTo(positionMs: Long) = core.seekTo(positionMs.coerceAtLeast(0L).toULong())
    fun jumpQueue(index: Int) = core.jumpQueue(index.toUInt())
    fun moveQueueTrack(fromIdx: Int, toIdx: Int) = core.moveQueueTrack(fromIdx.toUInt(), toIdx.toUInt())
    fun insertPlayNext(track: Track) = core.insertPlayNext(track)
    fun addToQueue(track: Track) = core.addToQueue(track)
    fun removeFromQueue(index: Int) = core.removeFromQueue(index.toUInt())

    fun setShuffle(enabled: Boolean) = core.setShuffle(enabled)
    fun cycleRepeatMode() = core.cycleRepeatMode()
    fun setRadioEnabled(enabled: Boolean) = core.setRadioEnabled(enabled)
    fun setVolume(volume: Float) = core.setVolume(volume)
    fun toggleMute() = core.toggleMute()

    fun toggleSaveTrack(track: Track) = core.toggleSaveTrack(track)
    fun toggleSaveAlbum(album: AlbumItem) = core.toggleSaveAlbum(album)
    fun downloadTrack(track: Track) {
        cacheTrackArtworkForOffline(track)
        core.downloadTrack(track)
    }
    fun cancelDownload(trackId: String) = core.cancelDownload(trackId)
    fun removeDownloadedTrack(trackId: String) {
        core.removeDownloadedTrack(trackId)
        File(appContext.filesDir, "downloads/$trackId.jpg").delete()
        OfflineArtworkStore.remove(trackId)
        backfillAttemptedIds.remove(trackId)
    }
    fun createCustomPlaylist(name: String) = core.createCustomPlaylist(name)
    fun createCustomPlaylistWithTrack(name: String, initialTrack: Track?) =
        core.createCustomPlaylistWithTrack(name, initialTrack)
    fun renameCustomPlaylist(playlistId: String, newName: String) =
        core.renameCustomPlaylist(playlistId, newName)
    fun deleteCustomPlaylist(playlistId: String) = core.deleteCustomPlaylist(playlistId)
    fun addTrackToPlaylist(playlistId: String, track: Track) =
        core.addTrackToPlaylist(playlistId, track)
    fun removeTrackFromPlaylist(playlistId: String, trackId: String) =
        core.removeTrackFromPlaylist(playlistId, trackId)
    fun removeHomeTrack(trackId: String) = core.removeHomeTrack(trackId)

    suspend fun openCollection(item: AlbumItem): List<Track> = core.openCollection(item)
    suspend fun openArtist(item: ArtistItem): ArtistDetail = core.openArtist(item)

    fun updateEq(settings: EqSettingsBridge) = core.updateEq(settings)
    fun updateKaraoke(settings: KaraokeSettings) = core.updateKaraoke(settings)
    fun updateCrossfade(enabled: Boolean, intensity: Float) = core.updateCrossfade(enabled, intensity)
    fun updateSettings(settings: AppSettings) {
        core.updateSettings(settings)
        syncProgressThrottle()
    }

    fun fetchLyricsForCurrent(
        forceRefresh: Boolean = false,
        targetSource: LyricsSource? = null,
    ) = core.fetchLyricsForCurrent(forceRefresh, targetSource)

    fun setLyricsOffsetMs(offsetMs: Long) = core.setLyricsOffsetMs(offsetMs)

    fun setGameMode(enabled: Boolean) {
        core.setGameMode(enabled)
        syncProgressThrottle()
    }

    fun setLastExpandedTab(tab: ExpandedTab) = core.setLastExpandedTab(tab)
    fun clearTempFiles(): Long = core.clearTempFiles().toLong()
    fun measureTempStorage(): TempStorageStats = core.measureTempStorage()
    fun getCachedAudioPath(trackId: String): String? = core.getCachedAudioPath(trackId)
    fun getListeningStats(): ListeningStats = core.getListeningStats()

    fun getListeningStatsForPeriod(period: uniffi.echo_core.StatsPeriod): ListeningStats =
        core.getListeningStatsForPeriod(period)

    fun playGenreRadio(genre: String) {
        core.playGenreRadio(genre)
    }
    fun enhanceCurrentLyricsInPlace() = core.enhanceCurrentLyricsInPlace()
    fun playLocalStemFile(trackId: String, wavPath: String) = core.playLocalStemFile(trackId, wavPath)
    fun restoreOriginalStream(trackId: String) = core.restoreOriginalStream(trackId)
}
