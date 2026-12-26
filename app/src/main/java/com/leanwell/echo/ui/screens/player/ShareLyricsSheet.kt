package com.leanwell.echo.ui.screens.player

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.util.rememberEchoLayoutMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SheetBgDark = Color(0xFF1B1A1F)
private val SheetCardDark = Color(0xFF27262C)

@Composable
fun ShareLyricsSheet(
    track: Track,
    lines: List<String>,
    initialLineIndex: Int,
    artworkLocalPath: String?,
    accentColorInt: Int = 0xFF7B5CFA.toInt(),
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val metrics = rememberEchoLayoutMetrics()

    var selectedRatio by remember { mutableStateOf(LyricCardRatio.Square) }
    var selectedStyle by remember { mutableStateOf(LyricCardStyle.AlbumBlur) }
    var selectedAccentInt by remember(track.id, accentColorInt) { androidx.compose.runtime.mutableIntStateOf(accentColorInt) }
    var artworkBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var showLinePicker by remember { mutableStateOf(false) }
    var showWatermark by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }

    val selectedIndices = remember(track.id, lines.size) {
        mutableStateListOf<Int>().apply {
            if (lines.isNotEmpty()) {
                val start = initialLineIndex.coerceIn(0, lines.lastIndex)
                val end = (start + 2).coerceAtMost(lines.lastIndex)
                for (i in start..end) {
                    if (lines[i].isNotBlank()) add(i)
                }
                if (isEmpty()) add(start)
            }
        }
    }

    LaunchedEffect(track.id, artworkLocalPath, track.thumbnailUrl) {
        artworkBitmap = LyricCardRenderer.loadArtworkBitmap(
            context = context,
            trackId = track.id,
            thumbnailUrl = track.thumbnailUrl,
            localFilePath = artworkLocalPath,
        )
    }

    val chosenLines = selectedIndices.sorted().mapNotNull { lines.getOrNull(it) }
    LaunchedEffect(chosenLines, selectedRatio, selectedStyle, artworkBitmap, selectedAccentInt, showWatermark) {
        previewBitmap = withContext(Dispatchers.Default) {
            LyricCardRenderer.render(
                lines = chosenLines.ifEmpty { listOf(track.title) },
                title = track.title,
                artist = track.artist,
                artwork = artworkBitmap,
                ratio = selectedRatio,
                style = selectedStyle,
                accentColor = selectedAccentInt,
                showWatermark = showWatermark,
            )
        }
    }

    com.leanwell.echo.ui.components.EchoDraggableBottomSheet(
        onDismiss = onDismiss,
        backgroundColor = SheetBgDark,
    ) {
            // Header with profile-style circular close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Share Lyrics",
                        style = EchoTextStyles.CardTitle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                        color = EchoColors.White,
                    )
                    Text(
                        text = "${selectedIndices.size}/6 lines selected · ${track.title}",
                        style = EchoTextStyles.MiniPlayerArtist,
                        color = EchoColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(EchoColors.White.copy(alpha = 0.08f))
                        .border(0.75.dp, EchoColors.White.copy(alpha = 0.25f), CircleShape)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Close",
                        tint = EchoColors.White,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (showLinePicker) {
                Text(
                    text = "Tap up to 6 consecutive lines",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 300.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SheetCardDark)
                        .padding(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    itemsIndexed(lines) { index, line ->
                        if (line.isBlank()) return@itemsIndexed
                        val isSelected = index in selectedIndices
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(
                                    if (isSelected) Color(0xFFFB2C48).copy(alpha = 0.25f)
                                    else Color.Transparent,
                                )
                                .border(
                                    width = if (isSelected) 1.dp else 0.dp,
                                    color = if (isSelected) Color(0xFFFB2C48) else Color.Transparent,
                                    shape = RoundedCornerShape(10.dp),
                                )
                                .clickable {
                                    if (isSelected) {
                                        if (selectedIndices.size > 1) selectedIndices.remove(index)
                                    } else {
                                        if (selectedIndices.isEmpty()) {
                                            selectedIndices.add(index)
                                        } else {
                                            val minIdx = selectedIndices.minOrNull() ?: index
                                            val maxIdx = selectedIndices.maxOrNull() ?: index
                                            if (index == minIdx - 1 || index == maxIdx + 1) {
                                                if (selectedIndices.size < 6) {
                                                    selectedIndices.add(index)
                                                } else {
                                                    onToast("Maximum 6 lines per card")
                                                }
                                            } else {
                                                // Start a new selection from the tapped line
                                                selectedIndices.clear()
                                                selectedIndices.add(index)
                                            }
                                        }
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = line,
                                style = EchoTextStyles.CardTitle.copy(
                                    fontSize = 14.sp,
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                ),
                                color = if (isSelected) EchoColors.White else EchoColors.TextSecondary,
                                modifier = Modifier.weight(1f),
                            )
                            if (isSelected) {
                                Icon(
                                    painter = painterResource(R.drawable.ic_check),
                                    contentDescription = "Selected",
                                    tint = Color(0xFFFB2C48),
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                // Live aspect-ratio card preview
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = previewBitmap
                    val aspect = selectedRatio.width.toFloat() / selectedRatio.height.toFloat()
                    Box(
                        modifier = Modifier
                            .aspectRatio(aspect)
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color.Black),
                    ) {
                        if (selectedStyle == LyricCardStyle.Transparent) {
                            TransparencyCheckerboard(modifier = Modifier.fillMaxSize())
                        }
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = "Lyric card preview",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Ratio selector + Edit lines toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                LyricCardRatio.entries.forEach { ratio ->
                    val active = selectedRatio == ratio
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) EchoColors.White else SheetCardDark)
                            .clickable {
                                selectedRatio = ratio
                                showLinePicker = false
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = ratio.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) Color(0xFF121212) else EchoColors.White,
                        )
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(if (showLinePicker) Color(0xFFFB2C48) else SheetCardDark)
                        .clickable { showLinePicker = !showLinePicker }
                        .padding(horizontal = 12.dp, vertical = 7.dp),
                ) {
                    Text(
                        text = if (showLinePicker) "Preview" else "Edit Lines",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EchoColors.White,
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Background style selector
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LyricCardStyle.entries.forEach { style ->
                    val active = selectedStyle == style
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) EchoColors.White.copy(alpha = 0.22f) else SheetCardDark)
                            .border(
                                width = if (active) 1.dp else 0.5.dp,
                                color = if (active) EchoColors.White.copy(alpha = 0.6f) else EchoColors.White.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                selectedStyle = style
                                showLinePicker = false
                            }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = style.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                            color = EchoColors.White,
                        )
                    }
                }
            }

            if (selectedStyle == LyricCardStyle.Accent) {
                Spacer(modifier = Modifier.height(10.dp))
                val accentSwatches = remember(accentColorInt) {
                    listOf(
                        accentColorInt,
                        0xFFFB2C48.toInt(),
                        0xFF7B5CFA.toInt(),
                        0xFF0A84FF.toInt(),
                        0xFF30D158.toInt(),
                        0xFFFF9F0A.toInt(),
                        0xFF32ADE6.toInt(),
                        0xFF3A3A3F.toInt(),
                    ).distinct()
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    accentSwatches.forEach { swatchInt ->
                        val isPicked = selectedAccentInt == swatchInt
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(Color(swatchInt))
                                .border(
                                    width = if (isPicked) 2.dp else 0.75.dp,
                                    color = if (isPicked) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = CircleShape,
                                )
                                .clickable { selectedAccentInt = swatchInt },
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(SheetCardDark)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "Show Echo Name",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = EchoColors.White,
                )
                com.leanwell.echo.ui.components.EchoLiquidToggle(
                    checked = showWatermark,
                    onCheckedChange = { showWatermark = it },
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Primary action buttons: Save to Device & Share
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(SheetCardDark)
                        .border(0.75.dp, EchoColors.White.copy(alpha = 0.2f), RoundedCornerShape(24.dp))
                        .clickable(enabled = !isSaving && previewBitmap != null) {
                            val bmp = previewBitmap ?: return@clickable
                            isSaving = true
                            scope.launch {
                                val ok = LyricCardRenderer.saveToDevice(context, bmp, track.title)
                                isSaving = false
                                onToast(if (ok) "Saved to Pictures/Echo" else "Failed to save image")
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ctx_download),
                        contentDescription = null,
                        tint = EchoColors.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (isSaving) "Saving…" else "Save",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EchoColors.White,
                    )
                }

                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFFFB2C48))
                        .clickable(enabled = previewBitmap != null) {
                            val bmp = previewBitmap ?: return@clickable
                            scope.launch {
                                val ok = LyricCardRenderer.shareImage(context, bmp, track.title)
                                if (!ok) onToast("Failed to open share sheet")
                            }
                        },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ctx_share),
                        contentDescription = null,
                        tint = EchoColors.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Share",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = EchoColors.White,
                    )
                }
            }
    }
}
