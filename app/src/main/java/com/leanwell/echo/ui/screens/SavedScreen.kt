package com.leanwell.echo.ui.screens

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.data.SavedArtistEntry
import com.leanwell.echo.model.ArtistSummary
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.InterFontFamily
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState

private val LibraryAccentRed = Color(0xFFFB2C48)
private val LibraryDivider = Color(0xFFFFFFFF).copy(alpha = 0.10f)

private enum class LibrarySubPage(val title: String) {
    Root("Library"),
    Playlists("Playlists"),
    Songs("Songs"),
    Artists("Artists"),
    Albums("Albums"),
    Genres("Genres"),
}

/**
 * Apple-Music-style Library root & drill-down views matching Figma `12-26-26-ui`:
 * `new-library-page` (`39:3454`), `Playlist` (`39:3811`), `artists` (`39:3812`), `albums` (`39:3813`).
 */
@Composable
fun SavedScreen(
    favorites: List<Track>,
    savedSongs: List<Track>,
    savedPlaylists: List<Track>,
    isTrackSaved: (Track) -> Boolean,
    onFavoriteClick: (Track) -> Unit,
    onSongClick: (Track) -> Unit,
    onToggleSave: (Track) -> Unit,
    onMoreClick: (Track, Offset) -> Unit,
    onCardLongClick: (Track) -> Unit = {},
    onPlaylistClick: (Track) -> Unit = onSongClick,
    onPlaylistMoreClick: (Track, Offset) -> Unit = onMoreClick,
    onCreatePlaylistClick: (() -> Unit)? = null,
    downloadedCount: Int = 0,
    downloadedCoverUrl: String? = null,
    downloadedTracks: List<Track> = emptyList(),
    onOpenDownloads: () -> Unit = {},
    onGenreClick: (String) -> Unit = {},
    savedArtists: List<SavedArtistEntry> = emptyList(),
    onArtistClick: (ArtistSummary) -> Unit = {},
    glassTopPicks: Boolean = false,
    shadersEnabled: Boolean = true,
    profileDisplayName: String = "Echo Listener",
    profileAvatarColorIndex: Int = 0,
    profileAvatarUri: String? = null,
    profileEmoji: String? = null,
    onProfileClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    var activeSubPage by remember { mutableStateOf(LibrarySubPage.Root) }

    val playlistsOnly = remember(savedPlaylists) {
        savedPlaylists.filter { it.isPlaylist || it.id.startsWith("local-pl-") }
    }
    val albumsOnly = remember(savedPlaylists) {
        savedPlaylists.filter { !it.isPlaylist && !it.id.startsWith("local-pl-") }
    }
    val derivedArtists = remember(favorites, savedSongs, savedArtists) {
        val map = LinkedHashMap<String, ArtistSummary>()
        savedArtists.forEach { entry ->
            val name = entry.name.trim()
            if (name.isNotBlank()) {
                val key = name.lowercase()
                map[key] = ArtistSummary(
                    id = entry.id,
                    name = name,
                    thumbnailUrl = entry.thumbnailUrl,
                )
            }
        }
        (favorites + savedSongs).forEach { track ->
            val name = track.artist.trim()
            if (name.isBlank() || name.equals("Unknown Artist", ignoreCase = true)) return@forEach
            val key = name.lowercase()
            val existing = map[key]
            if (existing == null) {
                map[key] = ArtistSummary(
                    id = track.artistId.orEmpty(),
                    name = name,
                    thumbnailUrl = track.thumbnailUrl,
                )
            } else if (existing.id.isBlank() && !track.artistId.isNullOrBlank()) {
                map[key] = existing.copy(
                    id = track.artistId,
                    thumbnailUrl = existing.thumbnailUrl ?: track.thumbnailUrl,
                )
            } else if (existing.thumbnailUrl.isNullOrBlank() && !track.thumbnailUrl.isNullOrBlank()) {
                map[key] = existing.copy(thumbnailUrl = track.thumbnailUrl)
            }
        }
        map.values.sortedBy { it.name.lowercase() }
    }

    val recentlyAdded = remember(savedSongs, favorites, savedPlaylists, downloadedTracks) {
        (savedSongs.reversed() + savedPlaylists.reversed() + downloadedTracks + favorites)
            .distinctBy { it.id }
            .take(12)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(top = 16.dp, start = 20.dp, end = 20.dp),
    ) {
        if (activeSubPage != LibrarySubPage.Root) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF1C1C1E))
                        .clickable { activeSubPage = LibrarySubPage.Root },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_left),
                        contentDescription = "Back",
                        tint = EchoColors.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = activeSubPage.title,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 26.sp,
                    color = EchoColors.White,
                    modifier = Modifier.weight(1f),
                )
                if (activeSubPage == LibrarySubPage.Playlists && onCreatePlaylistClick != null) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color(0xFF1C1C1E))
                            .clickable(onClick = onCreatePlaylistClick)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "+ New",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            color = LibraryAccentRed,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Library",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    color = EchoColors.White,
                    modifier = Modifier.weight(1f),
                )
                // Liquid Glass pill matching Figma `07_new-library-page`: [list-plus | list-check]
                // Uses GlassTarget.ButtonBg from the Liquid Glass Tuner via a sibling LiquidState.
                if (onCreatePlaylistClick != null) {
                    val pillBgState = rememberLiquidState()
                    val pillShape = RoundedCornerShape(50)
                    Box {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .liquefiable(pillBgState)
                                .clip(pillShape)
                                .background(Color.Black),
                        )
                        Row(
                            modifier = Modifier
                                .echoLiquid(
                                    state = pillBgState,
                                    target = GlassTarget.ButtonBg,
                                    shape = pillShape,
                                    enabled = shadersEnabled,
                                )
                                .padding(horizontal = 4.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable(onClick = onCreatePlaylistClick),
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_figma_list_plus),
                                    contentDescription = "Create playlist",
                                    tint = EchoColors.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .clickable { activeSubPage = LibrarySubPage.Playlists },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_figma_list_check),
                                    contentDescription = "Manage playlists",
                                    tint = EchoColors.White,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                }
                if (onProfileClick != null) {
                    com.leanwell.echo.ui.components.ProfileAvatarCircle(
                        displayName = profileDisplayName,
                        colorIndex = profileAvatarColorIndex,
                        avatarUri = profileAvatarUri,
                        avatarEmoji = profileEmoji,
                        sizeDp = 36,
                        onClick = onProfileClick,
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }

        when (activeSubPage) {
            LibrarySubPage.Root -> {
                LibraryCategoryRow(R.drawable.ic_figma_playlists, "Playlists", "${playlistsOnly.size}", onClick = { activeSubPage = LibrarySubPage.Playlists })
                LibraryCategoryRow(R.drawable.ic_figma_artists, "Artists", "${derivedArtists.size}", onClick = { activeSubPage = LibrarySubPage.Artists })
                LibraryCategoryRow(R.drawable.ic_figma_albums, "Albums", "${albumsOnly.size}", onClick = { activeSubPage = LibrarySubPage.Albums })
                LibraryCategoryRow(R.drawable.ic_figma_note, "Songs", "${savedSongs.size}", onClick = { activeSubPage = LibrarySubPage.Songs })
                LibraryCategoryRow(R.drawable.ic_figma_genres, "Genres", null, onClick = { activeSubPage = LibrarySubPage.Genres })
                LibraryCategoryRow(
                    R.drawable.ic_figma_download_circle,
                    "Downloaded",
                    if (downloadedCount > 0) "$downloadedCount" else null,
                    showDivider = false,
                    onClick = onOpenDownloads,
                )

                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    text = "Recently Added",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 22.sp,
                    color = EchoColors.White,
                )
                Spacer(modifier = Modifier.height(12.dp))

                if (recentlyAdded.isEmpty()) {
                    Text(
                        text = "Save songs, albums, or create playlists to see them here.",
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        color = EchoColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        recentlyAdded.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { item ->
                                    LibraryGridCard(
                                        item = item,
                                        onClick = {
                                            if (item.isPlaylist || item.id.startsWith("local-pl-") || item.albumId == item.id) {
                                                onPlaylistClick(item)
                                            } else {
                                                onSongClick(item)
                                            }
                                        },
                                        onMoreClick = { anchor ->
                                            if (item.isPlaylist || item.id.startsWith("local-pl-")) {
                                                onPlaylistMoreClick(item, anchor)
                                            } else {
                                                onMoreClick(item, anchor)
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) {
                                    Spacer(modifier = Modifier.weight(1f))
                                }
                            }
                        }
                    }
                }
            }

            LibrarySubPage.Playlists -> {
                if (playlistsOnly.isEmpty()) {
                    Text(
                        text = "No playlists yet. Tap + New to create one.",
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        color = EchoColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    playlistsOnly.forEachIndexed { idx, pl ->
                        LibraryListRow(
                            title = pl.title,
                            subtitle = pl.artist.ifBlank { "Playlist" },
                            thumbnailUrl = pl.thumbnailUrl,
                            fallbackRes = pl.coverRes,
                            circular = false,
                            showDivider = idx < playlistsOnly.lastIndex,
                            onClick = { onPlaylistClick(pl) },
                            onMoreClick = { anchor -> onPlaylistMoreClick(pl, anchor) },
                        )
                    }
                }
            }

            LibrarySubPage.Songs -> {
                val all = (savedSongs + favorites).distinctBy { it.id }
                if (all.isEmpty()) {
                    Text(
                        text = "No saved songs yet.",
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        color = EchoColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    all.forEachIndexed { idx, song ->
                        LibraryListRow(
                            title = song.title,
                            subtitle = song.artist,
                            thumbnailUrl = song.thumbnailUrl,
                            fallbackRes = song.coverRes,
                            circular = false,
                            showDivider = idx < all.lastIndex,
                            isExplicit = song.isExplicit,
                            onClick = { onSongClick(song) },
                            onMoreClick = { anchor -> onMoreClick(song, anchor) },
                        )
                    }
                }
            }

            LibrarySubPage.Artists -> {
                if (derivedArtists.isEmpty()) {
                    Text(
                        text = "Save songs or artists to see them here.",
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        color = EchoColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    derivedArtists.forEachIndexed { idx, artist ->
                        LibraryListRow(
                            title = artist.name,
                            subtitle = "Artist",
                            thumbnailUrl = artist.thumbnailUrl,
                            fallbackRes = null,
                            circular = true,
                            showDivider = idx < derivedArtists.lastIndex,
                            onClick = { onArtistClick(artist) },
                            onMoreClick = null,
                        )
                    }
                }
            }

            LibrarySubPage.Albums -> {
                if (albumsOnly.isEmpty()) {
                    Text(
                        text = "No saved albums yet.",
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        color = EchoColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 20.dp),
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        albumsOnly.chunked(2).forEach { pair ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                pair.forEach { album ->
                                    LibraryGridCard(
                                        item = album,
                                        onClick = { onPlaylistClick(album) },
                                        onMoreClick = { anchor -> onMoreClick(album, anchor) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                                if (pair.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                }
            }

            LibrarySubPage.Genres -> {
                val genreList = remember {
                    listOf(
                        "Pop",
                        "Original Pilipino Music",
                        "K-Pop",
                        "Rock",
                        "R&B & Soul",
                        "Hip-Hop",
                        "Indie",
                        "Electronic",
                        "Chill",
                        "Classical",
                    )
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF1C1C1E)),
                ) {
                    genreList.forEachIndexed { idx, genre ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onGenreClick(genre) }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_figma_genres),
                                contentDescription = null,
                                tint = LibraryAccentRed,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(14.dp))
                            Text(
                                text = genre,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 16.sp,
                                color = EchoColors.White,
                                modifier = Modifier.weight(1f),
                            )
                            Icon(
                                painter = painterResource(R.drawable.ic_chevron_right),
                                contentDescription = null,
                                tint = Color(0xFF636366),
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        if (idx < genreList.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 50.dp)
                                    .height(0.5.dp)
                                    .background(LibraryDivider),
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(140.dp))
    }
}

@Composable
private fun LibraryCategoryRow(
    @DrawableRes iconRes: Int,
    label: String,
    countLabel: String? = null,
    showDivider: Boolean = true,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = LibraryAccentRed,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = label,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 18.sp,
                color = EchoColors.White,
                modifier = Modifier.weight(1f),
            )
            if (!countLabel.isNullOrBlank()) {
                Text(
                    text = countLabel,
                    fontFamily = InterFontFamily,
                    fontSize = 14.sp,
                    color = EchoColors.TextSecondary,
                    modifier = Modifier.padding(end = 8.dp),
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = EchoColors.White.copy(alpha = 0.45f),
                modifier = Modifier.size(14.dp),
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 36.dp)
                    .height(0.6.dp)
                    .background(LibraryDivider),
            )
        }
    }
}

@Composable
private fun LibraryGridCard(
    item: Track,
    onClick: () -> Unit,
    onMoreClick: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    var anchor by remember { mutableStateOf(Offset.Zero) }
    Column(
        modifier = modifier
            .clickable(onClick = onClick),
    ) {
        EchoArtwork(
            url = item.thumbnailUrl,
            contentDescription = item.title,
            fallbackRes = item.coverRes,
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(14.dp)),
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = item.title,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = EchoColors.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (item.isExplicit) {
                        com.leanwell.echo.ui.components.ExplicitBadgeIcon(sizeDp = 13)
                    }
                }
                Text(
                    text = item.artist,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = EchoColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .onGloballyPositioned { anchor = it.positionInRoot() }
                    .clickable { onMoreClick(anchor) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_horiz),
                    contentDescription = "More",
                    tint = EchoColors.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun LibraryListRow(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    @DrawableRes fallbackRes: Int?,
    circular: Boolean,
    showDivider: Boolean,
    isExplicit: Boolean = false,
    onClick: () -> Unit,
    onMoreClick: ((Offset) -> Unit)?,
) {
    var anchor by remember { mutableStateOf(Offset.Zero) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            EchoArtwork(
                url = thumbnailUrl,
                contentDescription = title,
                fallbackRes = fallbackRes,
                modifier = Modifier
                    .size(48.dp)
                    .clip(if (circular) CircleShape else RoundedCornerShape(10.dp)),
            )
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = title,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 15.sp,
                        color = EchoColors.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (isExplicit) {
                        com.leanwell.echo.ui.components.ExplicitBadgeIcon(sizeDp = 14)
                    }
                }
                Text(
                    text = subtitle,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = EchoColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onMoreClick != null) {
                Box(
                    modifier = Modifier
                        .size(32.dp)
                        .onGloballyPositioned { anchor = it.positionInRoot() }
                        .clickable { onMoreClick(anchor) },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_horiz),
                        contentDescription = "More",
                        tint = EchoColors.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(18.dp),
                    )
                }
            } else {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = EchoColors.White.copy(alpha = 0.45f),
                    modifier = Modifier.size(14.dp),
                )
            }
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 60.dp)
                    .height(0.6.dp)
                    .background(LibraryDivider),
            )
        }
    }
}
