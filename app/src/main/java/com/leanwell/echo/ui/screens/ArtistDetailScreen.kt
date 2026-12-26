package com.leanwell.echo.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.model.Album
import com.leanwell.echo.model.ArtistDetailUi
import com.leanwell.echo.model.ArtistSummary
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.components.SectionHeader
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.util.rememberDominantArtworkColor
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState

/**
 * Artist detail screen using an isolated [detailState] so all glass buttons use real
 * `echoLiquid` safely as siblings of the backdrop artwork.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ArtistDetailScreen(
    artist: ArtistDetailUi?,
    isLoading: Boolean,
    shadersEnabled: Boolean,
    onPlayTopSongs: () -> Unit,
    onShuffleTopSongs: () -> Unit,
    onTrackClick: (Int, Track) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    onAlbumClick: (Album) -> Unit,
    onSimilarArtistClick: (ArtistSummary) -> Unit,
    onAddAllToQueue: () -> Unit = {},
    onPlayAllNext: () -> Unit = {},
    isArtistSaved: Boolean = false,
    onToggleSaveArtist: (() -> Unit)? = null,
    onBottomSheetVisibilityChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val detailState = rememberLiquidState()
    val haptics = LocalHapticFeedback.current
    val scrollState = rememberScrollState()
    var showPlayQueueModal by remember { mutableStateOf(false) }

    LaunchedEffect(showPlayQueueModal) {
        onBottomSheetVisibilityChange(showPlayQueueModal)
    }
    DisposableEffect(Unit) {
        onDispose { onBottomSheetVisibilityChange(false) }
    }
    val dominantColor = rememberDominantArtworkColor(
        url = artist?.thumbnailUrl,
        fallback = androidx.compose.ui.graphics.Color(0xFF14131A),
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(dominantColor),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(dominantColor)
                .liquefiable(detailState),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(480.dp)
                    .graphicsLayer {
                        translationY = -scrollState.value.toFloat()
                    },
            ) {
                EchoArtwork(
                    url = artist?.thumbnailUrl,
                    contentDescription = artist?.name,
                    fallbackRes = null,
                    highRes = true,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to androidx.compose.ui.graphics.Color.Transparent,
                                0.45f to dominantColor.copy(alpha = 0.35f),
                                0.82f to dominantColor.copy(alpha = 0.90f),
                                1.0f to dominantColor,
                            ),
                        ),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(scrollState),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(340.dp))

            Text(
                text = artist?.name ?: if (isLoading) "Loading Artist..." else "Artist",
                style = EchoTextStyles.TracklistTitle,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 24.dp),
            )
            val subCount = artist?.subscriberCount
            if (subCount != null && subCount > 0L) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatSubscriberCount(subCount),
                    style = EchoTextStyles.TracklistYear,
                    textAlign = TextAlign.Center,
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .echoLiquid(
                            state = detailState,
                            target = GlassTarget.ButtonBg,
                            shape = CircleShape,
                            enabled = shadersEnabled,
                        )
                        .echoPressScale(0.90f, onClick = onShuffleTopSongs),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shuffle),
                        contentDescription = "Shuffle",
                        tint = EchoColors.White,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Row(
                    modifier = Modifier
                        .width(190.dp)
                        .height(58.dp)
                        .clip(RoundedCornerShape(30.dp))
                        .background(EchoColors.White)
                        .combinedClickable(
                            onClick = onPlayTopSongs,
                            onLongClick = {
                                if (artist != null && artist.tracks.isNotEmpty()) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showPlayQueueModal = true
                                }
                            },
                        ),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_tracklist_play),
                        contentDescription = null,
                        tint = EchoColors.DarkPlayText,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Play",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 20.sp,
                        color = EchoColors.DarkPlayText,
                    )
                }

                if (onToggleSaveArtist != null) {
                    Spacer(modifier = Modifier.width(16.dp))
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .echoLiquid(
                                state = detailState,
                                target = GlassTarget.ButtonBg,
                                shape = CircleShape,
                                enabled = shadersEnabled,
                            )
                            .echoPressScale(0.90f, onClick = onToggleSaveArtist),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isArtistSaved) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                            ),
                            contentDescription = if (isArtistSaved) "Saved artist" else "Save artist",
                            tint = if (isArtistSaved) androidx.compose.ui.graphics.Color(0xFFFB2C48) else EchoColors.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (isLoading && (artist == null || artist.tracks.isEmpty())) {
                Spacer(modifier = Modifier.height(32.dp))
                Text(
                    text = "Loading discography...",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                )
            }

            if (artist != null && artist.tracks.isNotEmpty()) {
                Spacer(modifier = Modifier.height(32.dp))
                SectionHeader(title = "Top Songs")
                Spacer(modifier = Modifier.height(8.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                ) {
                    artist.tracks.forEachIndexed { idx, track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(54.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onTrackClick(idx, track) }
                                .padding(horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${idx + 1}.",
                                style = EchoTextStyles.TracklistRow.copy(
                                    color = EchoColors.TextSecondary,
                                    fontFeatureSettings = "tnum",
                                ),
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(24.dp),
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            EchoArtwork(
                                url = track.thumbnailUrl,
                                contentDescription = track.title,
                                fallbackRes = track.coverRes,
                                modifier = Modifier
                                    .size(42.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                ) {
                                    Text(
                                        text = track.title,
                                        style = EchoTextStyles.TracklistRow,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false),
                                    )
                                    if (track.isExplicit) {
                                        com.leanwell.echo.ui.components.ExplicitBadgeIcon(sizeDp = 14)
                                    }
                                }
                                track.album?.let { alb ->
                                    Text(
                                        text = alb,
                                        style = EchoTextStyles.MiniPlayerArtist,
                                        color = EchoColors.TextSecondary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .clickable { onTrackMoreClick(track) },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_more_horiz),
                                    contentDescription = "Track options",
                                    tint = EchoColors.White.copy(alpha = 0.82f),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }

            if (artist != null && artist.albums.isNotEmpty()) {
                Spacer(modifier = Modifier.height(30.dp))
                SectionHeader(title = "Albums & Singles")
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 21.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(artist.albums, key = { "art_alb_${it.id}" }) { album ->
                        Column(
                            modifier = Modifier
                                .width(136.dp)
                                .echoPressScale(0.94f) { onAlbumClick(album) },
                        ) {
                            EchoArtwork(
                                url = album.thumbnailUrl,
                                contentDescription = album.title,
                                fallbackRes = album.coverRes,
                                modifier = Modifier
                                    .size(136.dp)
                                    .clip(RoundedCornerShape(12.dp)),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = album.title,
                                style = EchoTextStyles.CardTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = album.artist,
                                style = EchoTextStyles.CardMeta,
                                color = EchoColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }

            if (artist != null && artist.similarArtists.isNotEmpty()) {
                Spacer(modifier = Modifier.height(30.dp))
                SectionHeader(title = "Similar Artists")
                Spacer(modifier = Modifier.height(12.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 21.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                ) {
                    items(artist.similarArtists, key = { "sim_${it.id}" }) { sim ->
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier
                                .width(88.dp)
                                .echoPressScale(0.94f) { onSimilarArtistClick(sim) },
                        ) {
                            EchoArtwork(
                                url = sim.thumbnailUrl,
                                contentDescription = sim.name,
                                fallbackRes = null,
                                modifier = Modifier
                                    .size(82.dp)
                                    .clip(CircleShape),
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = sim.name,
                                style = EchoTextStyles.CardMeta,
                                color = EchoColors.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(124.dp))
        }

        if (showPlayQueueModal && artist != null) {
            PlayLongPressQueueModal(
                liquidState = detailState,
                title = artist.name,
                trackCount = artist.tracks.size,
                shadersEnabled = shadersEnabled,
                onAddAllToQueue = {
                    onAddAllToQueue()
                    showPlayQueueModal = false
                },
                onPlayNext = {
                    onPlayAllNext()
                    showPlayQueueModal = false
                },
                onShufflePlay = {
                    onShuffleTopSongs()
                    showPlayQueueModal = false
                },
                onDismiss = { showPlayQueueModal = false },
            )
        }
    }
}

private fun formatSubscriberCount(count: Long): String = when {
    count >= 1_000_000 -> String.format("%.1fM subscribers", count / 1_000_000.0)
    count >= 1_000 -> String.format("%.1fK subscribers", count / 1_000.0)
    else -> "$count subscribers"
}
