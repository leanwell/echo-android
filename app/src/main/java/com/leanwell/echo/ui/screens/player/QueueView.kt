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
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Up Next",
                    style = EchoTextStyles.SectionTitle.copy(fontSize = 18.sp),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = "Playing from $playbackSource · ${queue.size} ${if (queue.size == 1) "song" else "songs"}",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val canShuffle = queue.size > 1
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .alpha(if (canShuffle) 1f else 0.45f)
                        .staticGlass(
                            shape = CircleShape,
                            tint = Color(0x1EFFFFFF),
                        )
                        .clickable(enabled = canShuffle, onClick = onShuffleQueue),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shuffle),
                        contentDescription = "Shuffle queue",
                        tint = EchoColors.White,
                        modifier = Modifier.size(15.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .staticGlass(
                            shape = RoundedCornerShape(14.dp),
                            tint = if (autoPlayEnabled) EchoColors.EchoPurple else Color(0x1EFFFFFF),
                        )
                        .clickable(onClick = onToggleAutoPlay)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Auto",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                        color = EchoColors.White,
                    )
                }

                if (queue.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .staticGlass(
                                shape = RoundedCornerShape(14.dp),
                                tint = Color(0x1EFFFFFF),
                            )
                            .clickable(onClick = onClearQueue)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Clear",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 11.sp,
                            color = EchoColors.White,
                        )
                    }
                }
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
                            .staticGlass(
                                shape = rowShape,
                                tint = if (isDragging) Color(0x38FFFFFF) else Color(0x16FFFFFF),
                            )
                            .clickable { onPlayQueueItem(currentIndex) }
                            .padding(start = 8.dp, end = 6.dp),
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
                            Text(
                                text = entry.track.title,
                                style = EchoTextStyles.CardTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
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
