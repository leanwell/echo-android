package com.leanwell.echo.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.Window
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.model.QueueEntry
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.components.LockedTimestamp
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.util.TimeFormat
import kotlinx.coroutines.delay
import uniffi.echo_core.RepeatMode
import kotlin.math.roundToInt

private object GamePalette {
    val BgBlack = Color(0xFF000000)
    val SurfacePrimary = Color(0xFF0D0D0D)
    val SurfaceElevated = Color(0xFF141414)
    val BorderSubtle = Color(0xFF242424)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF9A9A9A)
    val AccentPurple = Color(0xFF7B5CFA)
}

private enum class GameTab(val label: String) {
    Queue("Queue"),
    Search("Search"),
    Saved("Saved"),
}

/**
 * Pure `#000000` flat AMOLED Game Mode UI (`ECHO_ANDROID_PORT_SPEC.md` Section 9.5):
 * Zero images, zero SVGs, zero gradients, zero shadows, zero Compose spring animations,
 * zero AGSL shaders, burn-in-safe 45s subtle pixel-shift, and `FLAG_KEEP_SCREEN_ON`.
 */
@Composable
fun GameModeScreen(
    currentTrack: Track?,
    isPlaying: Boolean,
    positionMs: Long,
    showRemainingTime: Boolean,
    isShuffle: Boolean,
    repeatMode: RepeatMode,
    volume: Float,
    autoPlayEnabled: Boolean,
    queue: List<QueueEntry>,
    savedTracks: List<Track>,
    searchQuery: String,
    searchSongs: List<Track>,
    searchVideos: List<Track>,
    onSearchQueryChange: (String) -> Unit,
    onSearchSubmit: (String) -> Unit,
    onPlayTrack: (Track) -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    onToggleAutoPlay: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevClick: () -> Unit,
    onNextClick: () -> Unit,
    onToggleShuffle: () -> Unit,
    onToggleRepeat: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onToggleRemainingTime: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onExitGameMode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    DisposableEffect(context) {
        val window = context.findGameWindow()
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Burn-in protection: shift content subtly by +-2dp every 45 seconds
    val shiftCycle = remember {
        listOf(0 to 0, 2 to 0, 2 to 2, 0 to 2, -2 to 2, -2 to 0, -2 to -2, 0 to -2, 2 to -2)
    }
    var shiftIdx by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            delay(45_000L)
            shiftIdx = (shiftIdx + 1) % shiftCycle.size
        }
    }
    val (shiftX, shiftY) = shiftCycle[shiftIdx]

    var activeTab by remember { mutableStateOf(GameTab.Queue) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(GamePalette.BgBlack)
            .statusBarsPadding()
            .navigationBarsPadding()
            .offset(x = shiftX.dp, y = shiftY.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        // Header: ECHO + GAME MODE badge + Exit
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "ECHO",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = GamePalette.TextPrimary,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(GamePalette.SurfaceElevated)
                        .border(1.dp, GamePalette.AccentPurple, RoundedCornerShape(6.dp))
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "GAME MODE",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 10.sp,
                        color = GamePalette.AccentPurple,
                    )
                }
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(GamePalette.SurfacePrimary)
                    .border(1.dp, GamePalette.BorderSubtle, RoundedCornerShape(8.dp))
                    .clickable(onClick = onExitGameMode)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = "Exit Game Mode",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = GamePalette.TextPrimary,
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Now-Playing Flat Strip
        val durationMs = ((currentTrack?.durationSecs ?: 1).coerceAtLeast(1)) * 1000L
        val progress = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(GamePalette.SurfacePrimary)
                .border(1.dp, GamePalette.BorderSubtle, RoundedCornerShape(10.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = currentTrack?.title ?: "Nothing playing",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp,
                    color = GamePalette.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val meta = buildString {
                    append(currentTrack?.artist ?: "Pick a track below")
                    currentTrack?.album?.takeIf { it.isNotBlank() }?.let { alb ->
                        append("  •  ")
                        append(alb)
                    }
                }
                Text(
                    text = meta,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Normal,
                    fontSize = 12.sp,
                    color = GamePalette.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            // Flat 6dp Seekbar + Timestamp Row
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                GameFlatSeekbar(progress = progress, onSeek = onSeekFraction)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    val leftLabel = if (showRemainingTime) {
                        TimeFormat.formatRemaining(positionMs, durationMs)
                    } else {
                        TimeFormat.formatCompact(positionMs)
                    }
                    val tsStyle = TextStyle(
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 11.5.sp,
                        color = GamePalette.TextSecondary,
                    )
                    LockedTimestamp(
                        text = leftLabel,
                        style = tsStyle,
                        modifier = Modifier.clickable(onClick = onToggleRemainingTime),
                    )
                    LockedTimestamp(
                        text = TimeFormat.formatCompact(durationMs),
                        style = tsStyle,
                    )
                }
            }

            // Flat Transport Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameButton(
                    label = "SHF",
                    active = isShuffle,
                    modifier = Modifier.weight(1f),
                    onClick = onToggleShuffle,
                )
                GameButton(
                    label = "<<",
                    modifier = Modifier.weight(1f),
                    onClick = onPrevClick,
                )
                GameButton(
                    label = if (isPlaying) "Pause" else "Play",
                    primaryAccent = true,
                    modifier = Modifier.weight(1.4f),
                    onClick = onTogglePlayPause,
                )
                GameButton(
                    label = ">>",
                    modifier = Modifier.weight(1f),
                    onClick = onNextClick,
                )
                val rptLabel = when (repeatMode) {
                    RepeatMode.OFF -> "RPT"
                    RepeatMode.ALL -> "RPT ALL"
                    RepeatMode.ONE -> "RPT 1"
                }
                GameButton(
                    label = rptLabel,
                    active = repeatMode != RepeatMode.OFF,
                    modifier = Modifier.weight(1.1f),
                    onClick = onToggleRepeat,
                )
            }

            // Volume Row
            val volPct = (volume.coerceIn(0f, 1f) * 100f).roundToInt()
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                GameButton(
                    label = if (volume <= 0.001f) "Unmute" else "Mute",
                    active = volume <= 0.001f,
                    modifier = Modifier.weight(1.1f),
                    onClick = onToggleMute,
                )
                GameButton(
                    label = "-5%",
                    modifier = Modifier.weight(0.9f),
                    onClick = { onVolumeChange((volume - 0.05f).coerceIn(0f, 1f)) },
                )
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "$volPct%",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = GamePalette.TextPrimary,
                    )
                }
                GameButton(
                    label = "+5%",
                    modifier = Modifier.weight(0.9f),
                    onClick = { onVolumeChange((volume + 0.05f).coerceIn(0f, 1f)) },
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // Flat Tab Row (Queue / Search / Saved)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            GameTab.entries.forEach { tab ->
                GameButton(
                    label = tab.label,
                    active = tab == activeTab,
                    modifier = Modifier.weight(1f),
                    onClick = { activeTab = tab },
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // Tab Body
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            when (activeTab) {
                GameTab.Queue -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 8.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "UP NEXT (${queue.size})",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                color = GamePalette.TextSecondary,
                            )
                            GameButton(
                                label = if (autoPlayEnabled) "Radio: On" else "Radio: Off",
                                active = autoPlayEnabled,
                                onClick = onToggleAutoPlay,
                            )
                        }
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (currentTrack != null) {
                                item(key = "cur_${currentTrack.id}") {
                                    GameTrackRow(
                                        track = currentTrack,
                                        isActive = true,
                                        onClick = {},
                                    )
                                }
                            }
                            itemsIndexed(queue, key = { _, entry -> entry.uid }) { idx, entry ->
                                GameTrackRow(
                                    track = entry.track,
                                    isActive = false,
                                    onClick = { onPlayQueueItem(idx) },
                                )
                            }
                        }
                    }
                }

                GameTab.Search -> {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .background(GamePalette.SurfaceElevated)
                                .border(1.dp, GamePalette.BorderSubtle, RoundedCornerShape(8.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            if (searchQuery.isEmpty()) {
                                Text(
                                    text = "Search songs & YouTube videos...",
                                    fontFamily = InterFontFamily,
                                    fontSize = 13.sp,
                                    color = GamePalette.TextSecondary,
                                )
                            }
                            BasicTextField(
                                value = searchQuery,
                                onValueChange = onSearchQueryChange,
                                singleLine = true,
                                textStyle = TextStyle(
                                    fontFamily = InterFontFamily,
                                    fontSize = 13.sp,
                                    color = GamePalette.TextPrimary,
                                ),
                                cursorBrush = SolidColor(GamePalette.AccentPurple),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = { onSearchSubmit(searchQuery) }),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        if (searchSongs.isEmpty() && searchVideos.isEmpty()) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = if (searchQuery.isBlank()) {
                                        "Type a query above to search."
                                    } else {
                                        "No matching songs or videos found."
                                    },
                                    fontFamily = InterFontFamily,
                                    fontSize = 13.sp,
                                    color = GamePalette.TextSecondary,
                                )
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (searchSongs.isNotEmpty()) {
                                    item(key = "hdr_songs") {
                                        Text(
                                            text = "SONGS (${searchSongs.size})",
                                            fontFamily = InterFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = GamePalette.TextSecondary,
                                            modifier = Modifier.padding(vertical = 4.dp),
                                        )
                                    }
                                    itemsIndexed(searchSongs, key = { i, t -> "gs_${t.id}_$i" }) { _, track ->
                                        GameTrackRow(
                                            track = track,
                                            isActive = track.id == currentTrack?.id,
                                            onClick = { onPlayTrack(track) },
                                        )
                                    }
                                }
                                if (searchVideos.isNotEmpty()) {
                                    item(key = "hdr_videos") {
                                        Text(
                                            text = "VIDEOS (${searchVideos.size})",
                                            fontFamily = InterFontFamily,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 11.sp,
                                            color = GamePalette.TextSecondary,
                                            modifier = Modifier.padding(top = 8.dp, bottom = 4.dp),
                                        )
                                    }
                                    itemsIndexed(searchVideos, key = { i, t -> "gv_${t.id}_$i" }) { _, track ->
                                        GameTrackRow(
                                            track = track,
                                            isActive = track.id == currentTrack?.id,
                                            onClick = { onPlayTrack(track) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                GameTab.Saved -> {
                    if (savedTracks.isEmpty()) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "No saved songs yet.",
                                fontFamily = InterFontFamily,
                                fontSize = 13.sp,
                                color = GamePalette.TextSecondary,
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            itemsIndexed(savedTracks, key = { i, t -> "sv_${t.id}_$i" }) { _, track ->
                                GameTrackRow(
                                    track = track,
                                    isActive = track.id == currentTrack?.id,
                                    onClick = { onPlayTrack(track) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GameFlatSeekbar(
    progress: Float,
    onSeek: (Float) -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(22.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { pos ->
                    onSeek((pos.x / widthPx.toFloat()).coerceIn(0f, 1f))
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSeek((change.position.x / widthPx.toFloat()).coerceIn(0f, 1f))
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(GamePalette.SurfaceElevated),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress.coerceIn(0.01f, 1f))
                    .fillMaxHeight()
                    .background(GamePalette.AccentPurple),
            )
        }
    }
}

@Composable
private fun GameButton(
    label: String,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    primaryAccent: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = when {
        primaryAccent -> GamePalette.AccentPurple
        active -> GamePalette.SurfaceElevated
        else -> GamePalette.SurfacePrimary
    }
    val border = when {
        primaryAccent -> GamePalette.AccentPurple
        active -> GamePalette.AccentPurple
        else -> GamePalette.BorderSubtle
    }
    Box(
        modifier = modifier
            .height(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, border, RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 12.sp,
            color = GamePalette.TextPrimary,
            maxLines = 1,
        )
    }
}

@Composable
private fun GameTrackRow(
    track: Track,
    isActive: Boolean,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(if (isActive) GamePalette.SurfaceElevated else GamePalette.SurfacePrimary)
            .border(
                1.dp,
                if (isActive) GamePalette.AccentPurple else GamePalette.BorderSubtle,
                RoundedCornerShape(8.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp,
                color = if (isActive) GamePalette.AccentPurple else GamePalette.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = track.artist,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 11.5.sp,
                color = GamePalette.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = TimeFormat.formatCompact(track.durationSecs * 1000L),
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 11.5.sp,
            color = GamePalette.TextSecondary,
        )
    }
}

private tailrec fun Context.findGameWindow(): Window? = when (this) {
    is Activity -> this.window
    is ContextWrapper -> this.baseContext.findGameWindow()
    else -> null
}
