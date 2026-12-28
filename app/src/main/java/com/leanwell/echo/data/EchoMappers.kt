package com.leanwell.echo.data

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioManager
import com.leanwell.echo.model.Album
import com.leanwell.echo.model.ArtistDetailUi
import com.leanwell.echo.model.ArtistSummary
import com.leanwell.echo.model.AudioDevice
import com.leanwell.echo.model.AudioDeviceKind
import com.leanwell.echo.model.Track
import uniffi.echo_core.AlbumItem as RustAlbumItem
import uniffi.echo_core.ArtistDetail as RustArtistDetail
import uniffi.echo_core.ArtistItem as RustArtistItem
import uniffi.echo_core.CustomPlaylist as RustCustomPlaylist
import uniffi.echo_core.Track as RustTrack

private val YTM_VIDEO_ID_REGEX = Regex("^[A-Za-z0-9_-]{11}$")

fun isValidYtmVideoId(id: String): Boolean = YTM_VIDEO_ID_REGEX.matches(id)

fun RustTrack.toUiTrack(savedIds: Set<String> = emptySet()): Track = Track(
    id = id,
    title = title,
    artist = artist,
    album = album,
    year = year,
    durationSecs = durationSecs.toInt().coerceAtLeast(1),
    coverRes = null,
    isSaved = id in savedIds,
    thumbnailUrl = OfflineArtworkStore.resolveLocalOrRemote(id, thumbnailUrl),
    artistId = artistId,
    albumId = albumId,
    isVideo = isVideo,
    isExplicit = isExplicit,
)

fun Track.toRustTrack(): RustTrack = RustTrack(
    id = id,
    title = title,
    artist = artist,
    artistId = artistId,
    album = album,
    albumId = albumId,
    year = year,
    durationSecs = durationSecs.coerceAtLeast(0).toUInt(),
    thumbnailUrl = OfflineArtworkStore.unwrapToRemote(thumbnailUrl),
    isVideo = isVideo,
    isExplicit = isExplicit,
)

fun RustAlbumItem.toUiAlbum(savedAlbumIds: Set<String> = emptySet()): Album = Album(
    id = id,
    title = title,
    artist = subtitle,
    year = if (isPlaylist) "Playlist" else "Album",
    coverRes = null,
    tracks = emptyList(),
    isSaved = id in savedAlbumIds,
    thumbnailUrl = thumbnailUrl,
    isPlaylist = isPlaylist,
)

fun RustAlbumItem.toUiCardTrack(savedAlbumIds: Set<String> = emptySet()): Track = Track(
    id = id,
    title = title,
    artist = subtitle,
    album = title,
    albumId = id,
    durationSecs = 1,
    isPlaylist = isPlaylist,
    isSaved = id in savedAlbumIds,
    thumbnailUrl = thumbnailUrl,
)

fun Album.toRustAlbumItem(): RustAlbumItem = RustAlbumItem(
    id = id,
    title = title,
    subtitle = artist,
    thumbnailUrl = thumbnailUrl,
    isPlaylist = isPlaylist,
)

fun Track.toRustAlbumItem(): RustAlbumItem = RustAlbumItem(
    id = albumId ?: id,
    title = album ?: title,
    subtitle = artist,
    thumbnailUrl = thumbnailUrl,
    isPlaylist = isPlaylist,
)

fun RustCustomPlaylist.toUiAlbum(savedTrackIds: Set<String> = emptySet()): Album {
    val cover = coverUrl?.takeIf { it.isNotBlank() }
        ?: tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
    return Album(
        id = id,
        title = name,
        artist = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
        year = "Custom Playlist",
        coverRes = null,
        tracks = tracks.map { it.toUiTrack(savedTrackIds) },
        isSaved = true,
        thumbnailUrl = cover,
        isPlaylist = true,
    )
}

fun RustCustomPlaylist.toUiCardTrack(): Track {
    val cover = coverUrl?.takeIf { it.isNotBlank() }
        ?: tracks.firstOrNull { !it.thumbnailUrl.isNullOrBlank() }?.thumbnailUrl
    val totalSecs = tracks.sumOf { it.durationSecs.toInt() }.coerceAtLeast(0)
    return Track(
        id = id,
        title = name,
        artist = "${tracks.size} ${if (tracks.size == 1) "song" else "songs"}",
        album = name,
        albumId = id,
        durationSecs = totalSecs,
        isPlaylist = true,
        isSaved = true,
        thumbnailUrl = cover,
    )
}

fun RustArtistItem.toArtistSummary(): ArtistSummary = ArtistSummary(
    id = id,
    name = name,
    thumbnailUrl = thumbnailUrl,
)

fun ArtistSummary.toRustArtistItem(): RustArtistItem = RustArtistItem(
    id = id,
    name = name,
    thumbnailUrl = thumbnailUrl,
)

fun RustArtistDetail.toArtistDetailUi(
    savedTrackIds: Set<String> = emptySet(),
    savedAlbumIds: Set<String> = emptySet(),
): ArtistDetailUi = ArtistDetailUi(
    id = id,
    name = name,
    thumbnailUrl = thumbnailUrl,
    description = description,
    subscriberCount = subscriberCount?.toLong(),
    tracks = tracks.map { it.toUiTrack(savedTrackIds) },
    albums = albums.map { it.toUiAlbum(savedAlbumIds) },
    similarArtists = similarArtists.map { it.toArtistSummary() },
)

fun queryAudioOutputDevices(
    context: Context,
    preferredDeviceId: Int? = null,
): List<AudioDevice> {
    val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return emptyList()
    val outputs = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
    if (outputs.isEmpty()) return emptyList()

    val currentComm = am.communicationDevice
    val devices = mutableListOf<AudioDevice>()
    val seenLabels = HashSet<String>()

    // Prefer external/Bluetooth/USB headsets first so selection reflects active media route.
    val prioritized = outputs.sortedByDescending { info ->
        when (info.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET -> 2
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> 1
            else -> 0
        }
    }

    val hasPreferredMatch = preferredDeviceId != null &&
        preferredDeviceId > 0 &&
        prioritized.any { it.id == preferredDeviceId }

    var selectedAssigned = false
    for (info in prioritized) {
        val kind = when (info.type) {
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
            AudioDeviceInfo.TYPE_BLE_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADSET,
            AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
            AudioDeviceInfo.TYPE_USB_HEADSET -> AudioDeviceKind.Headphones
            AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> AudioDeviceKind.Phone
            AudioDeviceInfo.TYPE_BLE_SPEAKER,
            AudioDeviceInfo.TYPE_HDMI,
            AudioDeviceInfo.TYPE_USB_DEVICE -> AudioDeviceKind.Laptop
            else -> continue
        }
        val productName = info.productName?.toString()?.trim().orEmpty()
        val label = when {
            info.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "Phone Speaker"
            productName.isNotEmpty() -> productName
            kind == AudioDeviceKind.Headphones -> "Headphones"
            else -> "Audio Output"
        }
        if (!seenLabels.add("$kind|$label")) continue

        val isSelected = when {
            hasPreferredMatch -> info.id == preferredDeviceId
            currentComm != null -> currentComm.id == info.id
            else -> !selectedAssigned && devices.isEmpty()
        }
        if (isSelected) selectedAssigned = true

        devices += AudioDevice(
            id = info.id.toString(),
            name = label,
            kind = kind,
            isSelected = isSelected,
        )
    }

    if (devices.isNotEmpty() && devices.none { it.isSelected }) {
        devices[0] = devices[0].copy(isSelected = true)
    }
    return devices
}
