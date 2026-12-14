package com.leanwell.echo.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.leanwell.echo.R
import com.leanwell.echo.data.FakeData
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.components.RecentCard
import com.leanwell.echo.ui.components.SectionHeader
import com.leanwell.echo.ui.components.TopPickCard
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.EchoTheme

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
    onOpenDownloads: () -> Unit = {},
    glassTopPicks: Boolean = false,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(top = 68.dp),
    ) {
        SectionHeader(title = "Offline")
        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 21.dp)
                .clip(RoundedCornerShape(16.dp))
                .staticGlass(
                    shape = RoundedCornerShape(16.dp),
                    tint = Color(0x22141022),
                    borderColor = EchoColors.GlassBorder,
                )
                .echoPressScale(0.97f, onClick = onOpenDownloads)
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .staticGlass(
                        shape = RoundedCornerShape(12.dp),
                        tint = Color(0x24FFFFFF),
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (!downloadedCoverUrl.isNullOrBlank()) {
                    EchoArtwork(
                        url = downloadedCoverUrl,
                        contentDescription = "Downloads",
                        fallbackRes = null,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0x55000000)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_ctx_download),
                            contentDescription = "Downloads",
                            tint = EchoColors.White,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                } else {
                    Icon(
                        painter = painterResource(R.drawable.ic_ctx_download),
                        contentDescription = "Downloads",
                        tint = EchoColors.White,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Downloads",
                    style = EchoTextStyles.CardTitle,
                    color = EchoColors.White,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "$downloadedCount offline ${if (downloadedCount == 1) "song" else "songs"}",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = "Open Downloads",
                tint = EchoColors.TextSecondary,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(modifier = Modifier.height(28.dp))

        if (favorites.isNotEmpty()) {
            SectionHeader(title = "Favorite")
            Spacer(modifier = Modifier.height(8.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 21.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
            ) {
                items(favorites, key = { "fav_${it.id}" }) { item ->
                    TopPickCard(
                        track = item,
                        onClick = { onFavoriteClick(item) },
                        onLongClick = { onCardLongClick(item) },
                        glassStyle = glassTopPicks,
                    )
                }
            }
            Spacer(modifier = Modifier.height(35.dp))
        }

        SectionHeader(title = "Saved Songs")
        Spacer(modifier = Modifier.height(12.dp))
        if (savedSongs.isEmpty()) {
            androidx.compose.material3.Text(
                text = "Tap the star on any song to save it here.",
                style = com.leanwell.echo.ui.theme.EchoTextStyles.MiniPlayerArtist,
                color = EchoColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 21.dp, vertical = 12.dp),
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 21.dp),
                horizontalArrangement = Arrangement.spacedBy(30.dp),
            ) {
                items(savedSongs, key = { "saved_song_${it.id}" }) { item ->
                    RecentCard(
                        track = item,
                        isSaved = isTrackSaved(item),
                        onClick = { onSongClick(item) },
                        onToggleSave = { onToggleSave(item) },
                        onMoreClick = { anchor -> onMoreClick(item, anchor) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(35.dp))
        SectionHeader(
            title = "Saved Playlist",
            actionLabel = if (onCreatePlaylistClick != null) "+ New Playlist" else null,
            onActionClick = onCreatePlaylistClick,
        )
        Spacer(modifier = Modifier.height(12.dp))
        if (savedPlaylists.isEmpty()) {
            androidx.compose.material3.Text(
                text = "No saved albums or custom playlists yet.",
                style = com.leanwell.echo.ui.theme.EchoTextStyles.MiniPlayerArtist,
                color = EchoColors.TextSecondary,
                modifier = Modifier.padding(horizontal = 21.dp, vertical = 12.dp),
            )
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 21.dp),
                horizontalArrangement = Arrangement.spacedBy(30.dp),
            ) {
                items(savedPlaylists, key = { "saved_pl_${it.id}" }) { item ->
                    RecentCard(
                        track = item,
                        isSaved = isTrackSaved(item),
                        onClick = { onPlaylistClick(item) },
                        onToggleSave = { onToggleSave(item) },
                        onMoreClick = { anchor -> onPlaylistMoreClick(item, anchor) },
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(124.dp))
    }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun SavedScreenPreview() {
    EchoTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(EchoColors.Black),
        ) {
            Image(
                painter = painterResource(R.drawable.art_bg_mesh),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            SavedScreen(
                favorites = FakeData.topPicks,
                savedSongs = FakeData.recentlyPlayedRow1,
                savedPlaylists = FakeData.recentlyPlayedRow2,
                isTrackSaved = { true },
                onFavoriteClick = {},
                onSongClick = {},
                onToggleSave = {},
                onMoreClick = { _, _ -> },
            )
        }
    }
}
