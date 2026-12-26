package com.leanwell.echo.ui.screens.player

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.leanwell.echo.R
import com.leanwell.echo.model.QueueEntry
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.util.TimeFormat

/**
 * Draggable "Up Next" queue overlay shown inside `MaximizedPlayer` above the track title when
 * [com.leanwell.echo.model.PlayerMode.Queue] is active. Uses `staticGlass` because it sits inside
 * the `liquefiable(playerState)` layer.
 */
@Composable
fun QueueView(
    queue: List<QueueEntry>,
    playbackSource: String,
    autoPlayEnabled: Boolean,
    onPlayQueueItem: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveItem: (Int) -> Unit,
    onShuffleQueue: () -> Unit,
    onClearQueue: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onRefillQueue: () -> Unit,
    currentTrack: com.leanwell.echo.model.Track? = null,
    isSaved: Boolean = false,
    shuffleActive: Boolean = false,
    repeatActive: Boolean = false,
    onToggleShuffle: (() -> Unit)? = null,
    onToggleRepeat: (() -> Unit)? = null,
    onToggleSave: (() -> Unit)? = null,
    onMoreClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
    ) {
        // Now Playing header matching Figma `14_current_queue_track_list`
        if (currentTrack != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EchoArtwork(
                    url = currentTrack.thumbnailUrl,
                    contentDescription = currentTrack.title,
                    fallbackRes = currentTrack.coverRes,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(10.dp)),
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = currentTrack.title,
                            style = EchoTextStyles.CardTitle.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
                            color = EchoColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (currentTrack.isExplicit) {
                            com.leanwell.echo.ui.components.ExplicitBadgeIcon(sizeDp = 14)
                        }
                    }
                    Text(
                        text = currentTrack.artist,
                        style = EchoTextStyles.MiniPlayerArtist.copy(fontSize = 13.sp),
                        color = EchoColors.White.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (onToggleSave != null) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onToggleSave),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(
                                if (isSaved) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                            ),
                            contentDescription = "Save",
                            tint = if (isSaved) EchoColors.EchoAccent else EchoColors.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                if (onMoreClick != null) {
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onMoreClick),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_horiz),
                            contentDescription = "More",
                            tint = EchoColors.White,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        // 3 Pill Toggle Buttons: Shuffle | Repeat | Autoplay ∞
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QueuePillToggle(
                iconRes = R.drawable.ic_shuffle,
                contentDescription = "Shuffle",
                active = shuffleActive,
                onClick = { onToggleShuffle?.invoke() ?: onShuffleQueue() },
                modifier = Modifier.weight(1f),
            )
            QueuePillToggle(
                iconRes = R.drawable.ic_repeat,
                contentDescription = "Repeat",
                active = repeatActive,
                onClick = { onToggleRepeat?.invoke() },
                modifier = Modifier.weight(1f),
            )
            QueuePillToggle(
                iconRes = R.drawable.ic_figma_infinity,
                contentDescription = "Autoplay",
                active = autoPlayEnabled,
                onClick = onToggleAutoPlay,
                modifier = Modifier.weight(1f),
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Continue Playing",
                style = EchoTextStyles.SectionTitle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
                color = EchoColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (queue.isNotEmpty()) {
                Text(
                    text = "Clear",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Medium,
                    fontSize = 13.sp,
                    color = EchoColors.White.copy(alpha = 0.72f),
                    modifier = Modifier
                        .clickable(onClick = onClearQueue)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (queue.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Up Next is empty",
                        style = EchoTextStyles.CardTitle,
                        color = EchoColors.White,
                    )
                    Text(
                        text = if (autoPlayEnabled) {
                            "Autoplay will continue with similar tracks"
                        } else {
                            "Add songs from Home, Library, or Search"
                        },
                        style = EchoTextStyles.MiniPlayerArtist,
                        color = EchoColors.TextSecondary,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .staticGlass(
                                shape = RoundedCornerShape(16.dp),
                                tint = EchoColors.EchoPurple,
                            )
                            .clickable(onClick = onRefillQueue)
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = "Refill Queue",
                            style = EchoTextStyles.MiniPlayerArtist,
                            color = EchoColors.White,
                        )
                    }
                }
            }
        } else {
            var draggedUid by remember { mutableStateOf<Long?>(null) }
            var dragOffsetY by remember { mutableFloatStateOf(0f) }
            val rowStepPx = with(LocalDensity.current) { 68.dp.toPx() }
            val currentQueueSize by rememberUpdatedState(queue.size)

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                itemsIndexed(
                    items = queue,
                    key = { _, entry -> entry.uid },
                ) { index, entry ->
                    val currentIndex by rememberUpdatedState(index)
                    val isDragging = draggedUid == entry.uid
                    val rowShape = RoundedCornerShape(14.dp)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(60.dp)
                            .zIndex(if (isDragging) 1f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                scaleX = if (isDragging) 1.03f else 1f
                                scaleY = if (isDragging) 1.03f else 1f
                                shadowElevation = if (isDragging) 12f else 0f
                            }
                            .clip(rowShape)
                            .then(
                                if (isDragging) Modifier.background(Color(0x28FFFFFF)) else Modifier,
                            )
                            .clickable { onPlayQueueItem(currentIndex) }
                            .padding(start = 2.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        val artShape = RoundedCornerShape(8.dp)
                        if (!entry.track.thumbnailUrl.isNullOrBlank() || entry.track.coverRes != null) {
                            EchoArtwork(
                                url = entry.track.thumbnailUrl,
                                contentDescription = entry.track.title,
                                fallbackRes = entry.track.coverRes,
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(artShape),
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(artShape)
                                    .background(
                                        Brush.linearGradient(
                                            colors = listOf(
                                                EchoColors.EchoPurple.copy(alpha = 0.75f),
                                                EchoColors.DarkSurface,
                                            ),
                                        ),
                                    ),
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp),
                            ) {
                                Text(
                                    text = entry.track.title,
                                    style = EchoTextStyles.CardTitle,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                                if (entry.track.isExplicit) {
                                    com.leanwell.echo.ui.components.ExplicitBadgeIcon(sizeDp = 13)
                                }
                            }
                            Text(
                                text = "${entry.track.artist.ifBlank { "Echo" }} · ${
                                    TimeFormat.formatCompact(entry.track.durationSecs * 1000L)
                                }",
                                style = EchoTextStyles.MiniPlayerArtist,
                                color = EchoColors.TextSecondary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .clickable { onRemoveItem(currentIndex) },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "×",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 16.sp,
                                color = EchoColors.TextSecondary,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(width = 32.dp, height = 44.dp)
                                .pointerInput(entry.uid) {
                                    detectVerticalDragGestures(
                                        onDragStart = {
                                            draggedUid = entry.uid
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            draggedUid = null
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggedUid = null
                                            dragOffsetY = 0f
                                        },
                                        onVerticalDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetY += dragAmount
                                            val idx = currentIndex
                                            val maxIdx = currentQueueSize - 1
                                            if (dragOffsetY > rowStepPx * 0.5f && idx < maxIdx) {
                                                onMoveItem(idx, idx + 1)
                                                dragOffsetY -= rowStepPx
                                            } else if (dragOffsetY < -rowStepPx * 0.5f && idx > 0) {
                                                onMoveItem(idx, idx - 1)
                                                dragOffsetY += rowStepPx
                                            }
                                        },
                                    )
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(3.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                repeat(3) {
                                    Box(
                                        modifier = Modifier
                                            .width(14.dp)
                                            .height(1.8.dp)
                                            .clip(RoundedCornerShape(1.dp))
                                            .background(EchoColors.White.copy(alpha = 0.7f)),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuePillToggle(
    iconRes: Int,
    contentDescription: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(19.dp))
            .background(if (active) EchoColors.White else Color.White.copy(alpha = 0.16f))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = if (active) Color(0xFF121212) else EchoColors.White,
            modifier = Modifier.size(19.dp),
        )
    }
}
