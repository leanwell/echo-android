package com.leanwell.echo.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.data.FakeData
import com.leanwell.echo.model.Album
import com.leanwell.echo.model.Track
import com.leanwell.echo.state.DOWNLOADS_ALBUM_ID
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.EchoTheme
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.util.rememberDominantArtworkColor
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState

/**
 * Album / Artist Tracklist screen matching Figma `album/artist tracklist` (`17:1130`).
 * Uses a dedicated `detailState` over the cover/gradient backdrop so its 40dp glass circles
 * use real `echoLiquid` safely as siblings without sharing `mainState`.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AlbumTracklistScreen(
    album: Album,
    isAlbumSaved: Boolean,
    isRepeatActive: Boolean,
    shadersEnabled: Boolean = true,
    onPlayAlbum: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleSaveAlbum: () -> Unit,
    onTrackClick: (Track) -> Unit,
    onTrackMoreClick: (Track) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    onEditPlaylistClick: (() -> Unit)? = null,
    onAddAllToQueue: () -> Unit = {},
    onPlayAllNext: () -> Unit = {},
    onShufflePlay: () -> Unit = {},
    downloadingProgress: Map<String, Float> = emptyMap(),
    downloadedTrackIds: Set<String> = emptySet(),
    onCancelDownload: (String) -> Unit = {},
    onDownloadAllClick: (() -> Unit)? = null,
) {
    val detailState = rememberLiquidState()
    val haptics = LocalHapticFeedback.current
    var showPlayQueueModal by remember { mutableStateOf(false) }
    var offlineOnlyFilter by remember(album.id) { mutableStateOf(false) }
    val displayedTracks = remember(album.tracks, offlineOnlyFilter, downloadedTrackIds) {
        if (offlineOnlyFilter) {
            album.tracks.filter { it.id in downloadedTrackIds }
        } else {
            album.tracks
        }
    }
    val dominantColor = rememberDominantArtworkColor(
        url = album.thumbnailUrl,
        fallback = if (album.coverRes != null) EchoColors.TracklistGradientEnd else Color(0xFF14131A),
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(dominantColor),
    ) {
        // SOURCE LAYER for detailState (artwork + dynamic dominant gradient)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(dominantColor)
                .liquefiable(detailState),
        ) {
            // Full-bleed top album artwork (542dp area) with resolution-independent fade to dominantColor
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(542.dp),
            ) {
                EchoArtwork(
                    url = album.thumbnailUrl,
                    contentDescription = album.title,
                    fallbackRes = album.coverRes,
                    highRes = true,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.35f to Color.Transparent,
                                0.82f to dominantColor.copy(alpha = 0.92f),
                                1.0f to dominantColor,
                            ),
                        ),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(426.dp))

            Text(
                text = album.title,
                style = EchoTextStyles.TracklistTitle,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = album.artist,
                style = EchoTextStyles.TracklistArtist,
                textAlign = TextAlign.Center,
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = album.year,
                style = EchoTextStyles.TracklistYear,
                textAlign = TextAlign.Center,
            )
            if (onEditPlaylistClick != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "Rename / Delete Playlist",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onEditPlaylistClick)
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                )
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Repeat (40dp) + White Play Pill (190x63dp) + Bookmark (40dp)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .echoLiquid(
                            state = detailState,
                            target = GlassTarget.ButtonBg,
                            shape = CircleShape,
                            enabled = shadersEnabled,
                        )
                        .echoPressScale(0.90f, onClick = onToggleRepeat),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_repeat),
                        contentDescription = "Repeat",
                        tint = if (isRepeatActive) EchoColors.White else EchoColors.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(22.dp),
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                Row(
                    modifier = Modifier
                        .width(190.dp)
                        .height(63.dp)
                        .clip(RoundedCornerShape(31.5.dp))
                        .background(EchoColors.White)
                        .combinedClickable(
                            onClick = onPlayAlbum,
                            onLongClick = {
                                if (album.tracks.isNotEmpty()) {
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
                        fontSize = 22.sp,
                        lineHeight = 26.63.sp,
                        color = EchoColors.DarkPlayText,
                    )
                }

                Spacer(modifier = Modifier.width(16.dp))

                if (album.id == DOWNLOADS_ALBUM_ID) {
                    Spacer(modifier = Modifier.size(40.dp))
                } else {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .echoLiquid(
                                state = detailState,
                                target = GlassTarget.ButtonBg,
                                shape = CircleShape,
                                enabled = shadersEnabled,
                            )
                            .echoPressScale(0.90f, onClick = onToggleSaveAlbum),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isAlbumSaved) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                            ),
                            contentDescription = if (isAlbumSaved) "Saved" else "Save album",
                            tint = EchoColors.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }

            if (album.id.startsWith("local-pl-")) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (onDownloadAllClick != null) {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color(0x24FFFFFF))
                                .echoPressScale(0.94f, onClick = onDownloadAllClick)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_ctx_download),
                                contentDescription = null,
                                tint = EchoColors.White,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Download All",
                                style = EchoTextStyles.MiniPlayerArtist,
                                color = EchoColors.White,
                            )
                        }
                    }
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (offlineOnlyFilter) EchoColors.EchoPurple else Color(0x24FFFFFF))
                            .echoPressScale(0.94f) { offlineOnlyFilter = !offlineOnlyFilter }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = if (offlineOnlyFilter) "Offline Only ✓" else "Offline Only",
                            style = EchoTextStyles.MiniPlayerArtist,
                            color = EchoColors.White,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(32.dp))

            // Tracklist rows (49dp row rhythm matching Figma `Group 9`)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 28.dp),
            ) {
                if (isLoading && displayedTracks.isEmpty()) {
                    Text(
                        text = "Loading tracks...",
                        style = EchoTextStyles.MiniPlayerArtist,
                        color = EchoColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else if (displayedTracks.isEmpty()) {
                    Text(
                        text = if (offlineOnlyFilter) "No downloaded songs in this playlist yet." else "No songs in this collection yet.",
                        style = EchoTextStyles.MiniPlayerArtist,
                        color = EchoColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 12.dp),
                    )
                } else {
                    displayedTracks.forEachIndexed { idx, track ->
                        val activeProgress = downloadingProgress[track.id]
                        val isDownloaded = track.id in downloadedTrackIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(49.dp)
                                .clickable { onTrackClick(track) },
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
                                modifier = Modifier.width(26.dp),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = track.title,
                                style = EchoTextStyles.TracklistRow,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (activeProgress != null) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .clickable { onCancelDownload(track.id) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    val sweep = (activeProgress.coerceIn(0.03f, 1f) * 360f)
                                    Canvas(modifier = Modifier.size(24.dp)) {
                                        val strokePx = 2.2.dp.toPx()
                                        drawCircle(
                                            color = Color(0x40FFFFFF),
                                            style = Stroke(width = strokePx),
                                        )
                                        drawArc(
                                            color = Color.White,
                                            startAngle = -90f,
                                            sweepAngle = sweep,
                                            useCenter = false,
                                            style = Stroke(width = strokePx, cap = StrokeCap.Round),
                                        )
                                    }
                                    Icon(
                                        painter = painterResource(R.drawable.ic_close),
                                        contentDescription = "Cancel download",
                                        tint = EchoColors.White,
                                        modifier = Modifier.size(12.dp),
                                    )
                                }
                            } else {
                                if (isDownloaded && album.id != DOWNLOADS_ALBUM_ID) {
                                    Icon(
                                        painter = painterResource(R.drawable.ic_ctx_download),
                                        contentDescription = "Downloaded",
                                        tint = EchoColors.White.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .padding(end = 4.dp)
                                            .size(13.dp),
                                    )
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
            }

            Spacer(modifier = Modifier.height(124.dp))
        }

        if (showPlayQueueModal) {
            PlayLongPressQueueModal(
                liquidState = detailState,
                title = album.title,
                trackCount = album.tracks.size,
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
                    onShufflePlay()
                    showPlayQueueModal = false
                },
                onDismiss = { showPlayQueueModal = false },
            )
        }
    }
}

@Composable
internal fun PlayLongPressQueueModal(
    liquidState: io.github.fletchmckee.liquid.LiquidState,
    title: String,
    trackCount: Int,
    shadersEnabled: Boolean,
    onAddAllToQueue: () -> Unit,
    onPlayNext: () -> Unit,
    onShufflePlay: () -> Unit,
    onDismiss: () -> Unit,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(256.dp)
                .echoLiquid(
                    state = liquidState,
                    target = GlassTarget.OtherModal,
                    shape = shape,
                    enabled = shadersEnabled,
                )
                .border(1.dp, EchoColors.GlassBorder, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = title,
                style = EchoTextStyles.SheetTitle,
                color = EchoColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = "$trackCount ${if (trackCount == 1) "song" else "songs"}",
                style = EchoTextStyles.MiniPlayerArtist,
                color = EchoColors.TextSecondary,
            )
            Spacer(modifier = Modifier.height(6.dp))
            listOf(
                Triple("Add all to Queue", R.drawable.ic_ctx_play_next, onAddAllToQueue),
                Triple("Play Next", R.drawable.ic_mini_play, onPlayNext),
                Triple("Shuffle Play", R.drawable.ic_shuffle, onShufflePlay),
            ).forEach { (label, iconRes, action) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = action)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(iconRes),
                        contentDescription = label,
                        tint = EchoColors.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = label,
                        style = EchoTextStyles.SheetBody.copy(fontSize = 15.sp),
                        color = EchoColors.White,
                    )
                }
            }
        }
    }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun AlbumTracklistPreview() {
    EchoTheme {
        AlbumTracklistScreen(
            album = FakeData.humanAlbum,
            isAlbumSaved = true,
            isRepeatActive = false,
            onPlayAlbum = {},
            onToggleRepeat = {},
            onToggleSaveAlbum = {},
            onTrackClick = {},
            onTrackMoreClick = {},
        )
    }
}
