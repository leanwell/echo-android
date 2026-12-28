package com.leanwell.echo.state

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.leanwell.echo.data.EchoCoreRepository
import com.leanwell.echo.data.FakeData
import com.leanwell.echo.data.PlaybackProgress
import com.leanwell.echo.data.isValidYtmVideoId
import com.leanwell.echo.data.toArtistDetailUi
import com.leanwell.echo.data.toRustAlbumItem
import com.leanwell.echo.data.toRustArtistItem
import com.leanwell.echo.data.toRustTrack
import com.leanwell.echo.data.toUiAlbum
import com.leanwell.echo.data.toUiTrack
import com.leanwell.echo.model.Album
import com.leanwell.echo.model.ArtistDetailUi
import com.leanwell.echo.model.ArtistSummary
import com.leanwell.echo.model.AudioDevice
import com.leanwell.echo.model.NavTab
import com.leanwell.echo.model.OverlayState
import com.leanwell.echo.model.PlayerMode
import com.leanwell.echo.model.QueueEntry
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.glass.EchoGlassConfigs
import com.leanwell.echo.ui.glass.GlassTarget
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.echo_core.AlbumItem
import uniffi.echo_core.RepeatMode
import uniffi.echo_core.UiStateSnapshot

@Stable
class EchoAppState(
    val repository: EchoCoreRepository? = null,
    initialGlassConfigs: EchoGlassConfigs = EchoGlassConfigs(),
) {
    var currentTab by mutableStateOf(NavTab.Home)
    var openAlbum by mutableStateOf<Album?>(null)
    var openAlbumLoading by mutableStateOf(false)
    var openArtist by mutableStateOf<ArtistDetailUi?>(null)
    var openArtistLoading by mutableStateOf(false)
    private var parentArtistBeforeAlbum by mutableStateOf<ArtistDetailUi?>(null)
    private var detailJob: Job? = null

    // Playback state (preview falls back to FakeData; live app starts clean until first track plays)
    var currentTrack by mutableStateOf<Track?>(if (repository == null) FakeData.roarTrack else null)
    var trackChangeDirection by mutableIntStateOf(1)
    var playbackSource by mutableStateOf("Home")
    var isPlaying by mutableStateOf(false)
    var positionMs by mutableLongStateOf(if (repository == null) 30_000L else 0L)
    var durationMs by mutableLongStateOf(0L)
    var isPlayerExpanded by mutableStateOf(false)
    var playerMode by mutableStateOf(PlayerMode.FullAlbum)
    var lastCoverMode by mutableStateOf(PlayerMode.FullAlbum)
    var autoPlayEnabled by mutableStateOf(true)
    var miniPlayerExpandedPill by mutableStateOf(false)
    var showRemainingTime by mutableStateOf(false)

    private var nextQueueUid = 1L
    private var backendCurrentIndex: Int = -1
    var rustSavedTrackIdSet by mutableStateOf<Set<String>>(emptySet())
        private set
    var rustSavedAlbumIdSet by mutableStateOf<Set<String>>(emptySet())
        private set
    var downloadedTracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var downloadedTrackIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var downloadingTrackIds by mutableStateOf<Set<String>>(emptySet())
        private set
    var activeDownloadTracks by mutableStateOf<List<Track>>(emptyList())
        private set
    var activeDownloadProgress by mutableStateOf<Map<String, Float>>(emptyMap())
        private set
    var downloadsOrderIds by mutableStateOf<List<String>>(emptyList())
    var playlistOrderIdsById by mutableStateOf<Map<String, List<String>>>(emptyMap())
        private set
    var keepScreenAwake by mutableStateOf(false)
    var sleepTimerOption by mutableStateOf(SleepTimerOption.Off)
    var sleepTimerRemainingMs by mutableLongStateOf(0L)
    var rotateMiniPlayerArt by mutableStateOf(true)
    var syncVolumeWithDevice by mutableStateOf(true)
    var profileDisplayName by mutableStateOf("Echo Listener")
    var profileAvatarUri by mutableStateOf<String?>(null)
    var profileEmoji by mutableStateOf<String?>(null)
    var profileAvatarColorIndex by mutableStateOf(0)
    val upNextQueue = mutableStateListOf<QueueEntry>()

    init {
        if (repository == null) {
            refillDefaultQueue()
        }
    }

    // Toggles inside player & lyrics
    var isShuffle by mutableStateOf(false)
    var isRepeat by mutableStateOf(false)
    var repeatMode by mutableStateOf(RepeatMode.OFF)
    var volume by mutableFloatStateOf(0.75f)
    private var lastNonZeroVolume = 0.75f
    val isMuted: Boolean
        get() = volume <= 0.001f
    var karaokeActive by mutableStateOf(false)
    var karaokeVocalLevel by mutableFloatStateOf(0.35f)
    var ytmInstrumentalActive by mutableStateOf(false)
    var translateActive by mutableStateOf(true)
    var lyricSourceLabel by mutableStateOf("LRCLIB")

    // Settings state
    val settingsSections = FakeData.settingsSections
    val expandedSettingsIds = mutableStateMapOf<String, Boolean>().apply {
        settingsSections.forEach { put(it.id, it.expandedByDefault) }
    }
    val settingsToggles = mutableStateMapOf<String, Boolean>().apply {
        settingsSections.forEach { put(it.id, it.toggleValue) }
    }

    // Audio devices & overlays
    var devices by mutableStateOf(FakeData.audioDevices)
    var selectedAudioDeviceId by mutableStateOf<Int?>(null)
    var overlay by mutableStateOf<OverlayState>(OverlayState.None)
    var glassConfigs by mutableStateOf(initialGlassConfigs)
    val savedTrackIds = mutableStateMapOf<String, Boolean>().apply {
        put(FakeData.roarTrack.id, true)
        put(FakeData.somedayTrack.id, true)
    }

    fun applyBackendState(snapshot: UiStateSnapshot, progress: PlaybackProgress) {
        val savedSet = snapshot.savedTrackIds.toHashSet()
        val savedAlbSet = snapshot.savedAlbumIds.toHashSet()
        rustSavedTrackIdSet = savedSet
        rustSavedAlbumIdSet = savedAlbSet
        downloadedTrackIds = snapshot.downloadedTrackIds.toHashSet()
        downloadingTrackIds = snapshot.downloadingTrackIds.toHashSet()
        downloadedTracks = snapshot.downloadedTracks.map { it.toUiTrack(savedSet) }
        activeDownloadTracks = snapshot.activeDownloads.map { it.track.toUiTrack(savedSet) }
        activeDownloadProgress = snapshot.activeDownloads.associate { it.track.id to it.progress }
        isShuffle = snapshot.shuffle
        repeatMode = snapshot.repeatMode
        isRepeat = snapshot.repeatMode != RepeatMode.OFF
        autoPlayEnabled = snapshot.radioEnabled
        if (!syncVolumeWithDevice) {
            volume = if (snapshot.muted) 0f else snapshot.volume
            if (snapshot.volume > 0.001f) {
                lastNonZeroVolume = snapshot.volume
            }
        }
        karaokeActive = snapshot.karaokeSettings.enabled
        karaokeVocalLevel = snapshot.karaokeSettings.vocalReduction
        ytmInstrumentalActive = snapshot.karaokeSettings.method == uniffi.echo_core.KaraokeMethod.YTM_INSTRUMENTAL
        translateActive = snapshot.lyricsSettings.translateLyrics || snapshot.lyricsSettings.romanizeLyrics
        val activeSource = snapshot.lyrics?.source ?: snapshot.lyricsAttempts.firstOrNull {
            it.status is uniffi.echo_core.LyricsSourceAttemptStatus.Found
        }?.source
        if (activeSource != null) {
            lyricSourceLabel = when (activeSource) {
                uniffi.echo_core.LyricsSource.BETTER_LYRICS_UNISON -> "UNISON"
                uniffi.echo_core.LyricsSource.BETTER_LYRICS_API -> "API"
                uniffi.echo_core.LyricsSource.LRCLIB -> "LRCLIB"
                uniffi.echo_core.LyricsSource.NET_EASE -> "NETEASE"
                uniffi.echo_core.LyricsSource.YOU_TUBE_MUSIC -> "YTM"
            }
        }
        settingsToggles["general"] = snapshot.shaderSettings.enabled
        settingsToggles["look"] = snapshot.shaderSettings.showOnBrowsePages
        settingsToggles["motion"] = snapshot.motionSettings.sleekCurves
        settingsToggles["audio"] = snapshot.crossfadeEnabled
        settingsToggles["eq"] = snapshot.eqSettings.enabled
        settingsToggles["karaoke"] = snapshot.karaokeSettings.enabled
        settingsToggles["lyrics"] = snapshot.lyricsSettings.wordSync
        settingsToggles["display"] = snapshot.gameMode

        val curAlbum = openAlbum
        if (curAlbum != null && curAlbum.id.startsWith("local-pl-")) {
            val matching = snapshot.customPlaylists.firstOrNull { it.id == curAlbum.id }
            if (matching != null) {
                val mapped = matching.toUiAlbum(savedSet)
                val orderIds = playlistOrderIdsById[curAlbum.id].orEmpty()
                openAlbum = if (orderIds.isNotEmpty()) {
                    mapped.copy(tracks = applyDownloadsOrder(mapped.tracks, orderIds))
                } else {
                    mapped
                }
            }
        } else if (curAlbum != null && curAlbum.id == DOWNLOADS_ALBUM_ID) {
            openAlbum = buildDownloadsAlbum(downloadedTracks)
        }

        val backendTrack = snapshot.currentTrack
        backendCurrentIndex = snapshot.currentIndex?.toInt() ?: -1

        if (backendTrack != null) {
            isPlaying = snapshot.isPlaying || snapshot.isBuffering
            val prevId = currentTrack?.id
            val uiTrack = backendTrack.toUiTrack(savedSet).let { mapped ->
                if (prevId == mapped.id && currentTrack?.coverRes != null) {
                    mapped.copy(coverRes = currentTrack?.coverRes)
                } else {
                    mapped
                }
            }
            currentTrack = uiTrack
            positionMs = progress.positionMs.coerceAtLeast(0L)
            durationMs = when {
                progress.durationMs > 1_500L -> progress.durationMs
                snapshot.durationMs > 1_500uL -> snapshot.durationMs.toLong()
                uiTrack.durationSecs > 1 -> uiTrack.durationSecs.toLong() * 1000L
                else -> 0L
            }

            val afterIdx = if (backendCurrentIndex >= 0) backendCurrentIndex + 1 else 0
            val effectiveEnd = if (!snapshot.radioEnabled || snapshot.offlineMode) {
                snapshot.playlistEndIdx.toInt().coerceIn(afterIdx, snapshot.queueTracks.size)
            } else {
                snapshot.queueTracks.size
            }
            val upcoming = if (afterIdx < effectiveEnd) {
                snapshot.queueTracks.subList(afterIdx, effectiveEnd)
            } else {
                emptyList()
            }
            val existingById = upNextQueue.groupBy { it.track.id }.mapValues { it.value.toMutableList() }
            val rebuilt = upcoming.map { rustTrack ->
                val ui = rustTrack.toUiTrack(savedSet)
                val reused = existingById[ui.id]?.removeFirstOrNull()
                QueueEntry(uid = reused?.uid ?: nextQueueUid++, track = ui)
            }
            if (rebuilt.map { it.track } != upNextQueue.map { it.track }) {
                upNextQueue.clear()
                upNextQueue.addAll(rebuilt)
            }
        }
    }

    fun selectTab(tab: NavTab) {
        detailJob?.cancel()
        currentTab = tab
        openAlbum = null
        openAlbumLoading = false
        openArtist = null
        openArtistLoading = false
        parentArtistBeforeAlbum = null
        overlay = OverlayState.None
    }

    fun openAlbumDetail(album: Album = FakeData.humanAlbum, scope: CoroutineScope? = null) {
        detailJob?.cancel()
        parentArtistBeforeAlbum = openArtist
        openArtist = null
        openArtistLoading = false
        openAlbum = album
        overlay = OverlayState.None

        val repo = repository
        if (repo != null && scope != null && album.id.isNotBlank() && album.id != FakeData.humanAlbum.id) {
            openAlbumLoading = true
            val rustItem = album.toRustAlbumItem()
            detailJob = scope.launch {
                val tracks = runCatching {
                    withContext(Dispatchers.IO) { repo.openCollection(rustItem) }
                }.getOrDefault(emptyList())
                openAlbum = album.copy(tracks = tracks.map { it.toUiTrack(rustSavedTrackIdSet) })
                openAlbumLoading = false
            }
        } else {
            openAlbumLoading = false
        }
    }

    fun openCollectionFromItem(item: AlbumItem, scope: CoroutineScope) {
        openAlbumDetail(item.toUiAlbum(rustSavedAlbumIdSet), scope)
    }

    fun openDownloads() {
        detailJob?.cancel()
        openArtist = null
        openArtistLoading = false
        parentArtistBeforeAlbum = null
        openAlbumLoading = false
        openAlbum = buildDownloadsAlbum(downloadedTracks)
        overlay = OverlayState.None
    }

    private fun buildDownloadsAlbum(tracks: List<Track>): Album {
        val orderedCompleted = applyDownloadsOrder(tracks, downloadsOrderIds)
        val combined = (activeDownloadTracks + orderedCompleted).distinctBy { it.id }
        val cover = combined.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
        val dlCount = downloadedTracks.size
        val activeCount = activeDownloadTracks.size
        val subtitle = if (activeCount > 0) {
            "$dlCount offline • $activeCount downloading"
        } else {
            "$dlCount offline ${if (dlCount == 1) "song" else "songs"}"
        }
        return Album(
            id = DOWNLOADS_ALBUM_ID,
            title = "Downloads",
            artist = subtitle,
            year = "Offline Library",
            coverRes = null,
            tracks = combined,
            isSaved = false,
            thumbnailUrl = cover,
            isPlaylist = true,
        )
    }

    fun setInitialDownloadsOrder(orderIds: List<String>) {
        downloadsOrderIds = orderIds
        if (openAlbum?.id == DOWNLOADS_ALBUM_ID) {
            openAlbum = buildDownloadsAlbum(downloadedTracks)
        }
    }

    fun moveDownloadedTrack(
        fromDisplayedIndex: Int,
        toDisplayedIndex: Int,
        onPersist: (List<String>) -> Unit,
    ) {
        val ordered = applyDownloadsOrder(downloadedTracks, downloadsOrderIds)
        val activeIds = activeDownloadTracks.map { it.id }.toHashSet()
        val pinnedPrefix = activeDownloadTracks.distinctBy { it.id }.size
        // Only reorder completed downloads below any active in-progress rows
        val fromIdx = fromDisplayedIndex - pinnedPrefix
        val toIdx = toDisplayedIndex - pinnedPrefix
        if (fromIdx !in ordered.indices || toIdx !in ordered.indices || fromIdx == toIdx) return
        val mutable = ordered.filterNot { it.id in activeIds }.toMutableList()
        if (fromIdx !in mutable.indices || toIdx !in mutable.indices) return
        val moved = mutable.removeAt(fromIdx)
        mutable.add(toIdx, moved)
        val newIds = mutable.map { it.id }
        downloadsOrderIds = newIds
        onPersist(newIds)
        if (openAlbum?.id == DOWNLOADS_ALBUM_ID) {
            openAlbum = buildDownloadsAlbum(downloadedTracks)
        }
    }

    fun setInitialPlaylistOrder(playlistId: String, orderIds: List<String>) {
        playlistOrderIdsById = playlistOrderIdsById + (playlistId to orderIds)
        val cur = openAlbum
        if (cur != null && cur.id == playlistId && orderIds.isNotEmpty()) {
            openAlbum = cur.copy(tracks = applyDownloadsOrder(cur.tracks, orderIds))
        }
    }

    fun moveOpenPlaylistTrack(
        fromIdx: Int,
        toIdx: Int,
        onPersist: (List<String>) -> Unit,
    ) {
        val cur = openAlbum ?: return
        if (!cur.id.startsWith("local-pl-")) return
        val orderIds = playlistOrderIdsById[cur.id].orEmpty()
        val ordered = applyDownloadsOrder(cur.tracks, orderIds)
        val mutable = ordered.toMutableList()
        if (fromIdx !in mutable.indices || toIdx !in mutable.indices || fromIdx == toIdx) return
        val moved = mutable.removeAt(fromIdx)
        mutable.add(toIdx, moved)
        val newIds = mutable.map { it.id }
        playlistOrderIdsById = playlistOrderIdsById + (cur.id to newIds)
        openAlbum = cur.copy(tracks = mutable)
        onPersist(newIds)
    }

    fun resetDownloadsOrder(onClear: () -> Unit) {
        downloadsOrderIds = emptyList()
        onClear()
        if (openAlbum?.id == DOWNLOADS_ALBUM_ID) {
            openAlbum = buildDownloadsAlbum(downloadedTracks)
        }
    }

    fun deleteAllDownloads() {
        val repo = repository ?: return
        downloadedTrackIds.toList().forEach { id ->
            repo.removeDownloadedTrack(id)
        }
    }

    fun openArtistDetail(artist: ArtistSummary, scope: CoroutineScope) {
        if (artist.id.isBlank()) return
        detailJob?.cancel()
        openAlbum = null
        openAlbumLoading = false
        parentArtistBeforeAlbum = null
        openArtist = ArtistDetailUi(
            id = artist.id,
            name = artist.name,
            thumbnailUrl = artist.thumbnailUrl,
        )
        openArtistLoading = true
        overlay = OverlayState.None
        isPlayerExpanded = false

        val repo = repository ?: return
        detailJob = scope.launch {
            runCatching {
                withContext(Dispatchers.IO) {
                    repo.openArtist(artist.toRustArtistItem())
                }
            }.onSuccess { detail ->
                openArtist = detail.toArtistDetailUi(rustSavedTrackIdSet, rustSavedAlbumIdSet)
                openArtistLoading = false
            }.onFailure {
                openArtistLoading = false
            }
        }
    }

    fun closeDetailScreen() {
        detailJob?.cancel()
        if (openAlbum != null) {
            openAlbum = null
            openAlbumLoading = false
            val parent = parentArtistBeforeAlbum
            if (parent != null) {
                openArtist = parent
                parentArtistBeforeAlbum = null
            }
        } else if (openArtist != null) {
            openArtist = null
            openArtistLoading = false
        }
    }

    fun playCollection(tracks: List<Track>, startIndex: Int, isPlaylist: Boolean, source: String, shuffle: Boolean = false) {
        playbackSource = source
        val repo = repository
        val valid = tracks.filter { isValidYtmVideoId(it.id) }
        if (repo != null && valid.isNotEmpty()) {
            val targetId = tracks.getOrNull(startIndex)?.id
            val validIdx = valid.indexOfFirst { it.id == targetId }.takeIf { it >= 0 } ?: 0
            repo.playCollectionAt(valid.map { it.toRustTrack() }, validIdx, isPlaylist, shuffle)
            isPlayerExpanded = true
        } else if (tracks.isNotEmpty()) {
            playTrack(tracks[startIndex.coerceIn(tracks.indices)], expand = true, source = source)
        }
    }

    fun isAlbumSaved(album: Album): Boolean {
        if (repository != null && album.id.isNotBlank() && album.id != FakeData.humanAlbum.id) {
            return album.id in rustSavedAlbumIdSet
        }
        return album.isSaved
    }

    fun toggleSaveAlbum(album: Album) {
        val repo = repository
        if (repo != null && album.id.isNotBlank() && !album.id.startsWith("local-pl-")) {
            repo.toggleSaveAlbum(album.toRustAlbumItem())
        } else if (openAlbum?.id == album.id) {
            openAlbum = album.copy(isSaved = !album.isSaved)
        }
    }

    fun playNextUp(track: Track) {
        val repo = repository
        if (repo != null && isValidYtmVideoId(track.id)) {
            repo.insertPlayNext(track.toRustTrack())
        } else {
            upNextQueue.add(0, QueueEntry(uid = nextQueueUid++, track = track))
        }
    }

    fun suggestLessTrack(track: Track) {
        if (isValidYtmVideoId(track.id)) {
            repository?.removeHomeTrack(track.id)
        }
    }

    fun createPlaylist(name: String, initialTrack: Track? = null) {
        if (initialTrack != null && isValidYtmVideoId(initialTrack.id)) {
            repository?.createCustomPlaylistWithTrack(name, initialTrack.toRustTrack())
        } else {
            repository?.createCustomPlaylist(name)
        }
    }

    fun renamePlaylist(playlistId: String, newName: String) {
        repository?.renameCustomPlaylist(playlistId, newName)
    }

    fun deletePlaylist(playlistId: String) {
        repository?.deleteCustomPlaylist(playlistId)
        if (openAlbum?.id == playlistId) {
            closeDetailScreen()
        }
    }

    fun addTrackToPlaylist(playlistId: String, track: Track) {
        if (isValidYtmVideoId(track.id)) {
            repository?.addTrackToPlaylist(playlistId, track.toRustTrack())
        }
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        repository?.removeTrackFromPlaylist(playlistId, trackId)
    }

    fun playTrack(track: Track, expand: Boolean = false, source: String? = null) {
        if (source != null) {
            playbackSource = source
        }
        val repo = repository
        if (repo != null) {
            if (isValidYtmVideoId(track.id)) {
                repo.playTrackWithRadio(track.toRustTrack())
                currentTrack = track
                positionMs = 0L
                isPlaying = true
                if (expand) isPlayerExpanded = true
                return
            }
            val fallbackReal = repo.state.value.homePicks.firstOrNull { isValidYtmVideoId(it.id) }
            if (fallbackReal != null) {
                repo.playTrackWithRadio(fallbackReal)
                currentTrack = fallbackReal.toUiTrack(rustSavedTrackIdSet)
                positionMs = 0L
                isPlaying = true
                if (expand) isPlayerExpanded = true
                return
            }
        }

        currentTrack = track
        positionMs = 30_000L.coerceAtMost(track.durationSecs * 1000L)
        isPlaying = true
        if (expand) {
            isPlayerExpanded = true
        }
    }

    fun togglePlayPause() {
        val repo = repository
        if (repo != null) {
            val snap = repo.state.value
            if (snap.currentTrack != null) {
                repo.togglePlayPause()
                return
            }
            val firstReal = snap.homePicks.firstOrNull { isValidYtmVideoId(it.id) }
            if (firstReal != null) {
                repo.playTrackWithRadio(firstReal)
                return
            }
        }
        if (currentTrack == null) {
            currentTrack = FakeData.somedayTrack
            positionMs = 30_000L
        }
        isPlaying = !isPlaying
    }

    fun seekToFraction(fraction: Float) {
        val trackDur = (currentTrack?.durationSecs ?: 210).toLong() * 1000L
        val durMs = if (durationMs > 1_500L) durationMs else trackDur.coerceAtLeast(1_000L)
        val targetMs = (durMs * fraction.coerceIn(0f, 1f)).toLong()
        seekToMs(targetMs)
    }

    fun seekToMs(ms: Long) {
        val clamped = ms.coerceAtLeast(0L)
        positionMs = clamped
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null) {
            repo.seekTo(clamped)
        }
    }

    fun toggleSaveTrack(track: Track) {
        val repo = repository
        if (repo != null && isValidYtmVideoId(track.id)) {
            repo.toggleSaveTrack(track.toRustTrack())
            return
        }
        val prev = savedTrackIds[track.id] ?: track.isSaved
        savedTrackIds[track.id] = !prev
    }

    fun isTrackSaved(track: Track): Boolean {
        if (repository != null && isValidYtmVideoId(track.id)) {
            return track.id in rustSavedTrackIdSet
        }
        return savedTrackIds[track.id] ?: track.isSaved
    }

    fun isTrackDownloaded(track: Track): Boolean = track.id in downloadedTrackIds

    fun isTrackDownloading(track: Track): Boolean = track.id in downloadingTrackIds

    fun toggleDownloadTrack(track: Track) {
        val repo = repository ?: return
        if (!isValidYtmVideoId(track.id)) return
        if (track.id in downloadedTrackIds) {
            repo.removeDownloadedTrack(track.id)
        } else if (track.id !in downloadingTrackIds) {
            repo.downloadTrack(track.toRustTrack())
        }
    }

    fun cancelDownload(trackId: String) {
        repository?.cancelDownload(trackId)
    }

    fun downloadTracks(tracks: List<Track>) {
        val repo = repository ?: return
        tracks.filter { isValidYtmVideoId(it.id) }
            .filter { it.id !in downloadedTrackIds && it.id !in downloadingTrackIds }
            .forEach { repo.downloadTrack(it.toRustTrack()) }
    }

    fun removeDownloadedTracks(tracks: List<Track>): Int {
        val repo = repository ?: return 0
        val targets = tracks.filter { it.id in downloadedTrackIds }.distinctBy { it.id }
        targets.forEach { repo.removeDownloadedTrack(it.id) }
        return targets.size
    }

    fun setSleepTimer(option: SleepTimerOption) {
        sleepTimerOption = option
        val dur = option.durationMs
        sleepTimerRemainingMs = if (dur != null && dur > 0L) dur else 0L
    }

    fun addTracksToQueue(tracks: List<Track>) {
        val valid = tracks.filter { isValidYtmVideoId(it.id) }
        val repo = repository
        if (repo != null && valid.isNotEmpty()) {
            valid.forEach { repo.addToQueue(it.toRustTrack()) }
        } else {
            tracks.forEach { addToQueue(it) }
        }
    }

    fun playTracksNext(tracks: List<Track>) {
        val valid = tracks.filter { isValidYtmVideoId(it.id) }
        val repo = repository
        if (repo != null && valid.isNotEmpty()) {
            valid.asReversed().forEach { repo.insertPlayNext(it.toRustTrack()) }
        } else {
            tracks.asReversed().forEach { playNextUp(it) }
        }
    }

    fun stopPlayback() {
        repository?.stop()
        isPlaying = false
    }

    fun setVolumeLevel(level: Float, updateRust: Boolean = true) {
        val coerced = level.coerceIn(0f, 1f)
        volume = coerced
        if (coerced > 0.001f) {
            lastNonZeroVolume = coerced
        }
        if (updateRust) {
            if (syncVolumeWithDevice) {
                // Keep Rust gain at 1.0 when synced to STREAM_MUSIC to prevent double attenuation.
                repository?.setVolume(if (coerced <= 0.001f) 0f else 1f)
            } else {
                repository?.setVolume(coerced)
            }
        }
    }

    fun toggleMute() {
        if (syncVolumeWithDevice) {
            if (volume > 0.001f) {
                setVolumeLevel(0f)
            } else {
                setVolumeLevel(lastNonZeroVolume.coerceAtLeast(0.5f))
            }
            return
        }
        val repo = repository
        if (repo != null) {
            repo.toggleMute()
            return
        }
        if (volume > 0.001f) {
            volume = 0f
        } else {
            volume = lastNonZeroVolume.coerceAtLeast(0.5f)
        }
    }

    fun toggleShuffle() {
        val next = !isShuffle
        isShuffle = next
        repository?.setShuffle(next)
    }

    fun toggleRepeat(): RepeatMode {
        val next = when (repeatMode) {
            RepeatMode.OFF -> RepeatMode.ALL
            RepeatMode.ALL -> RepeatMode.ONE
            RepeatMode.ONE -> RepeatMode.OFF
        }
        repeatMode = next
        isRepeat = next != RepeatMode.OFF
        val repo = repository
        if (repo != null) {
            repo.cycleRepeatMode()
        }
        return next
    }

    fun toggleAutoPlay() {
        val next = !autoPlayEnabled
        autoPlayEnabled = next
        repository?.setRadioEnabled(next)
    }

    fun selectAudioDevice(device: AudioDevice) {
        val devId = device.id.toIntOrNull() ?: 0
        selectedAudioDeviceId = devId
        devices = devices.map { it.copy(isSelected = it.id == device.id) }
        repository?.setAudioOutputDevice(devId)
    }

    fun resetGlassConfig(target: GlassTarget) {
        glassConfigs = glassConfigs.resetTarget(target)
    }

    fun resetAllGlassConfigs() {
        glassConfigs = EchoGlassConfigs()
    }

    fun updatePlayerMode(mode: PlayerMode) {
        playerMode = mode
        if (mode == PlayerMode.FullAlbum || mode == PlayerMode.Square) {
            lastCoverMode = mode
        }
    }

    fun toggleQueueMode() {
        updatePlayerMode(if (playerMode == PlayerMode.Queue) lastCoverMode else PlayerMode.Queue)
    }

    fun toggleLyricsMode() {
        updatePlayerMode(if (playerMode == PlayerMode.Lyrics) lastCoverMode else PlayerMode.Lyrics)
    }

    fun toggleCoverLayout() {
        updatePlayerMode(
            if (playerMode == PlayerMode.FullAlbum) PlayerMode.Square else PlayerMode.FullAlbum,
        )
    }

    fun addToQueue(track: Track) {
        val repo = repository
        if (repo != null && isValidYtmVideoId(track.id)) {
            repo.addToQueue(track.toRustTrack())
            return
        }
        upNextQueue.add(QueueEntry(uid = nextQueueUid++, track = track))
    }

    fun playFromQueue(index: Int) {
        if (index !in upNextQueue.indices) return
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null && backendCurrentIndex >= 0) {
            repo.jumpQueue(backendCurrentIndex + 1 + index)
            isPlayerExpanded = true
            return
        }
        val entry = upNextQueue.removeAt(index)
        playTrack(entry.track, expand = true)
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        if (fromIndex !in upNextQueue.indices || toIndex !in upNextQueue.indices || fromIndex == toIndex) {
            return
        }
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null && backendCurrentIndex >= 0) {
            val offset = backendCurrentIndex + 1
            repo.moveQueueTrack(offset + fromIndex, offset + toIndex)
            return
        }
        val item = upNextQueue.removeAt(fromIndex)
        upNextQueue.add(toIndex, item)
    }

    fun removeQueueItem(index: Int) {
        if (index !in upNextQueue.indices) return
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null && backendCurrentIndex >= 0) {
            repo.removeFromQueue(backendCurrentIndex + 1 + index)
            return
        }
        upNextQueue.removeAt(index)
    }

    fun clearQueue() {
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null && backendCurrentIndex >= 0) {
            val offset = backendCurrentIndex + 1
            val count = upNextQueue.size
            for (i in (count - 1) downTo 0) {
                repo.removeFromQueue(offset + i)
            }
            return
        }
        upNextQueue.clear()
    }

    fun shuffleQueue() {
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null) {
            repo.setShuffle(true)
            return
        }
        if (upNextQueue.size <= 1) return
        val shuffled = upNextQueue.shuffled()
        upNextQueue.clear()
        upNextQueue.addAll(shuffled)
    }

    fun refillDefaultQueue() {
        val repo = repository
        if (repo != null) {
            val existingIds = repo.state.value.queueTracks.mapTo(HashSet()) { it.id }
            val picks = repo.state.value.homePicks
                .filter { isValidYtmVideoId(it.id) && it.id !in existingIds }
                .distinctBy { it.id }
            if (picks.isNotEmpty() && repo.state.value.currentTrack != null) {
                picks.take(6).forEach { repo.addToQueue(it) }
            }
            return
        }
        if (upNextQueue.isNotEmpty()) return
        val seeds = (listOf(FakeData.somedayTrack, FakeData.topPicks[1]) +
            FakeData.humanAlbum.tracks +
            listOf(FakeData.roarTrack))
            .distinctBy { it.id }
            .take(6)
        seeds.forEach { addToQueue(it) }
    }

    fun playNextTrack(expand: Boolean = false) {
        trackChangeDirection = 1
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null) {
            repo.nextTrack()
            if (expand) isPlayerExpanded = true
            return
        }
        if (upNextQueue.isNotEmpty()) {
            val next = upNextQueue.removeAt(0)
            playTrack(next.track, expand = expand)
        } else {
            val next = if (currentTrack?.id == FakeData.somedayTrack.id) {
                FakeData.roarTrack
            } else {
                FakeData.somedayTrack
            }
            playTrack(next, expand = expand)
        }
    }

    fun playPrevTrack(expand: Boolean = true) {
        trackChangeDirection = -1
        val repo = repository
        if (repo != null && repo.state.value.currentTrack != null) {
            repo.prevTrack()
            if (expand) isPlayerExpanded = true
            return
        }
        val prev = when (currentTrack?.id) {
            FakeData.somedayTrack.id -> FakeData.topPicks[1]
            FakeData.topPicks[1].id -> FakeData.roarTrack
            else -> FakeData.somedayTrack
        }
        playTrack(prev, expand = expand)
    }

    fun handleBack(): Boolean {
        if (overlay != OverlayState.None) {
            overlay = OverlayState.None
            return true
        }
        if (isPlayerExpanded && playerMode == PlayerMode.FullscreenLyrics) {
            updatePlayerMode(PlayerMode.Lyrics)
            return true
        }
        if (isPlayerExpanded && (playerMode == PlayerMode.Queue || playerMode == PlayerMode.Lyrics)) {
            updatePlayerMode(lastCoverMode)
            return true
        }
        if (isPlayerExpanded) {
            isPlayerExpanded = false
            return true
        }
        if (openAlbum != null || openArtist != null) {
            closeDetailScreen()
            return true
        }
        return false
    }
}

@Composable
fun rememberEchoAppState(
    repository: EchoCoreRepository? = null,
    initialGlassConfigs: EchoGlassConfigs = EchoGlassConfigs(),
): EchoAppState =
    remember(repository) { EchoAppState(repository, initialGlassConfigs) }

const val DOWNLOADS_ALBUM_ID = "local-downloads"

fun applyDownloadsOrder(tracks: List<Track>, savedOrder: List<String>): List<Track> {
    if (savedOrder.isEmpty() || tracks.isEmpty()) return tracks
    val rank = HashMap<String, Int>(savedOrder.size)
    savedOrder.forEachIndexed { idx, id ->
        if (!rank.containsKey(id)) rank[id] = idx
    }
    val unranked = tracks.filter { !rank.containsKey(it.id) }
    val ranked = tracks.filter { rank.containsKey(it.id) }.sortedBy { rank[it.id] }
    return unranked + ranked
}

object DownloadsOrderPrefs {
    private const val PREFS_NAME = "echo_ui_prefs"
    private const val KEY_ORDER = "downloads_custom_order"

    fun loadOrder(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_ORDER, null)
            ?.trim()
            .orEmpty()
        if (raw.isEmpty()) return emptyList()
        return raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }
    }

    fun saveOrder(context: Context, orderedIds: List<String>) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_ORDER, orderedIds.joinToString(","))
            .apply()
    }

    fun clearOrder(context: Context) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_ORDER)
            .apply()
    }
}

enum class SleepTimerOption(val label: String, val durationMs: Long?) {
    Off("Off", null),
    Min15("15m", 15 * 60_000L),
    Min30("30m", 30 * 60_000L),
    Min45("45m", 45 * 60_000L),
    Min60("60m", 60 * 60_000L),
    EndOfTrack("End of Track", -1L),
}
