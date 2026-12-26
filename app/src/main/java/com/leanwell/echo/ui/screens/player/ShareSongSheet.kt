package com.leanwell.echo.ui.screens.player

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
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
import com.leanwell.echo.ui.components.ProfileCloseButton
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.util.rememberEchoLayoutMetrics
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun TransparencyCheckerboard(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cell = 12.dp.toPx()
        val cols = (size.width / cell).toInt() + 1
        val rows = (size.height / cell).toInt() + 1
        for (y in 0 until rows) {
            for (x in 0 until cols) {
                val c = if ((x + y) % 2 == 0) Color(0xFF2D2C33) else Color(0xFF1F1E24)
                drawRect(c, Offset(x * cell, y * cell), Size(cell, cell))
            }
        }
    }
}

@Composable
fun ShareSongSheet(
    track: Track,
    artworkLocalPath: String?,
    accentColorInt: Int = 0xFFFB2C48.toInt(),
    onDismiss: () -> Unit,
    onToast: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val metrics = rememberEchoLayoutMetrics()

    var selectedRatio by remember { mutableStateOf(LyricCardRatio.Square) }
    var selectedStyle by remember { mutableStateOf(LyricCardStyle.AlbumBlur) }
    var selectedAccentInt by remember(track.id, accentColorInt) { androidx.compose.runtime.mutableIntStateOf(accentColorInt) }
    var showWatermark by remember { mutableStateOf(true) }
    var artworkBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(track.id, artworkLocalPath, track.thumbnailUrl) {
        artworkBitmap = LyricCardRenderer.loadArtworkBitmap(
            context = context,
            trackId = track.id,
            thumbnailUrl = track.thumbnailUrl,
            localFilePath = artworkLocalPath,
        )
    }

    LaunchedEffect(track, selectedRatio, selectedStyle, artworkBitmap, selectedAccentInt, showWatermark) {
        previewBitmap = withContext(Dispatchers.Default) {
            LyricCardRenderer.renderSongCard(
                title = track.title,
                artist = track.artist,
                album = track.album,
                year = track.year,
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
        backgroundColor = Color(0xFF1B1A1F),
    ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Share Song",
                        style = EchoTextStyles.CardTitle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                        color = EchoColors.White,
                    )
                    Text(
                        text = "${track.title} · ${track.artist}",
                        style = EchoTextStyles.MiniPlayerArtist,
                        color = EchoColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                ProfileCloseButton(onClick = onDismiss)
            }

            Spacer(modifier = Modifier.height(14.dp))

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp),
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
                            contentDescription = "Song card preview",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                LyricCardRatio.entries.forEach { ratio ->
                    val active = selectedRatio == ratio
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) EchoColors.White else Color(0xFF27262C))
                            .clickable { selectedRatio = ratio }
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = ratio.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (active) Color(0xFF121212) else EchoColors.White,
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                LyricCardStyle.entries.forEach { style ->
                    val active = selectedStyle == style
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(12.dp))
                            .background(if (active) Color.White.copy(alpha = 0.22f) else Color(0xFF27262C))
                            .border(
                                width = if (active) 1.dp else 0.5.dp,
                                color = if (active) Color.White.copy(alpha = 0.6f) else Color.White.copy(alpha = 0.1f),
                                shape = RoundedCornerShape(12.dp),
                            )
                            .clickable { selectedStyle = style }
                            .padding(vertical = 8.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = style.label,
                            fontSize = 11.sp,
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
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(Color(swatchInt))
                                .border(
                                    width = if (isPicked) 2.dp else 0.75.dp,
                                    color = if (isPicked) Color.White else Color.White.copy(alpha = 0.25f),
                                    shape = androidx.compose.foundation.shape.CircleShape,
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
                    .background(Color(0xFF27262C))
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF27262C))
                        .border(0.75.dp, Color.White.copy(alpha = 0.2f), RoundedCornerShape(24.dp))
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
                        painter = painterResource(R.drawable.ic_figma_download_circle),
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
                        .background(EchoColors.EchoAccent)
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
                        painter = painterResource(R.drawable.ic_figma_share_alt),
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
