package com.leanwell.echo.model

import androidx.annotation.DrawableRes
import androidx.compose.ui.geometry.Offset

enum class NavTab {
    Home,
    Saved,
    Search,
    Settings,
}

enum class PlayerMode {
    FullAlbum,
    Square,
    Lyrics,
    FullscreenLyrics,
    Queue,
}

data class QueueEntry(
    val uid: Long,
    val track: Track,
)

enum class PlaylistCoverVariant {
    DiagonalGradient,
    SectionGradient,
    Bigradient,
    FavoriteStar,
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val year: String? = null,
    val durationSecs: Int,
    @param:DrawableRes val coverRes: Int? = null,
    val isPurpleCard: Boolean = false,
    val isPlaylist: Boolean = false,
    val isSaved: Boolean = true,
    val thumbnailUrl: String? = null,
    val artistId: String? = null,
    val albumId: String? = null,
    val isVideo: Boolean = false,
    val isExplicit: Boolean = false,
)

data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val year: String,
    @param:DrawableRes val coverRes: Int? = null,
    val tracks: List<Track>,
    val isSaved: Boolean = true,
    val thumbnailUrl: String? = null,
    val isPlaylist: Boolean = false,
)

data class LyricSyllable(
    val primary: String,
    val romanized: String? = null,
    val sweepFraction: Float = 0f,
)

data class LyricLine(
    val id: String,
    val startMs: Long,
    val syllables: List<LyricSyllable>,
    val isActive: Boolean = false,
    val isPast: Boolean = false,
    val blurDp: Float = 0f,
)

data class AudioDevice(
    val id: String,
    val name: String,
    val kind: AudioDeviceKind,
    val isSelected: Boolean = false,
)

enum class AudioDeviceKind {
    Headphones,
    Phone,
    Laptop,
}

data class SettingsSection(
    val id: String,
    val title: String,
    val toggleLabel: String? = null,
    val toggleValue: Boolean = true,
    val expandedByDefault: Boolean = false,
)

data class ArtistSummary(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
)

data class ArtistDetailUi(
    val id: String,
    val name: String,
    val thumbnailUrl: String? = null,
    val description: String? = null,
    val subscriberCount: Long? = null,
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val similarArtists: List<ArtistSummary> = emptyList(),
)

sealed interface OverlayState {
    data object None : OverlayState
    data class CardMenuPopup(val track: Track, val anchorOffset: Offset = Offset.Zero) : OverlayState
    data class ContextMenu(
        val track: Track,
        val darkStyle: Boolean = true,
        val playlistId: String? = null,
        val albumItem: Album? = null,
    ) : OverlayState
    data object Profile : OverlayState
    data object ListeningStats : OverlayState
    data class ShareLyrics(
        val track: Track,
        val lines: List<String>,
        val initialLineIndex: Int = 0,
    ) : OverlayState
    data class ShareSong(val track: Track) : OverlayState
    data object AudioDevices : OverlayState
    data object SearchSheet : OverlayState
    data class CreatePlaylist(val initialTrack: Track? = null) : OverlayState
    data class EditPlaylist(val playlistId: String, val currentName: String) : OverlayState
    data class AddToPlaylist(val track: Track) : OverlayState
    data class ErrorDetail(val summary: String, val rawDetail: String) : OverlayState
}
