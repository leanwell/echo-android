package com.leanwell.echo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import io.github.fletchmckee.liquid.LiquidState
import uniffi.echo_core.CustomPlaylist

/**
 * Scrim-free Liquid Glass modal to create or rename/delete a custom playlist (`GlassTarget.OtherModal`).
 */
@Composable
fun CreateEditPlaylistModal(
    liquidState: LiquidState,
    shadersEnabled: Boolean,
    initialName: String = "",
    isEditing: Boolean = false,
    onConfirm: (String) -> Unit,
    onDelete: (() -> Unit)? = null,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var name by remember(initialName) { mutableStateOf(initialName) }
    val maxModalHeight = (LocalConfiguration.current.screenHeightDp - 32).coerceAtLeast(160).dp
    val shape = RoundedCornerShape(28.dp)

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .width(304.dp)
                .heightIn(max = maxModalHeight)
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
                .verticalScroll(rememberScrollState())
                .padding(18.dp),
        ) {
            Text(
                text = if (isEditing) "Edit Playlist" else "New Playlist",
                style = EchoTextStyles.SheetTitle,
            )
            Spacer(modifier = Modifier.height(12.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x24FFFFFF))
                    .padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (name.isEmpty()) {
                    Text(
                        text = "Playlist name",
                        style = EchoTextStyles.PlayerArtist,
                        color = EchoColors.TextMuted,
                    )
                }
                BasicTextField(
                    value = name,
                    onValueChange = { name = it.take(80) },
                    singleLine = true,
                    textStyle = EchoTextStyles.PlayerArtist,
                    cursorBrush = SolidColor(EchoColors.White),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isEditing && onDelete != null) {
                    Text(
                        text = "Delete",
                        style = EchoTextStyles.MiniPlayerArtist.copy(fontWeight = FontWeight.SemiBold),
                        color = Color(0xFFFF6B6B),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .echoPressScale(0.92f, onClick = onDelete)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                    Spacer(modifier = Modifier.weight(1f))
                }
                Text(
                    text = "Cancel",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .echoPressScale(0.92f, onClick = onDismiss)
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(EchoColors.EchoPurple)
                        .echoPressScale(0.92f) {
                            val trimmed = name.trim()
                            if (trimmed.isNotEmpty()) {
                                onConfirm(trimmed)
                            }
                        }
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = if (isEditing) "Save" else "Create",
                        style = EchoTextStyles.MiniPlayerArtist.copy(fontWeight = FontWeight.SemiBold),
                        color = EchoColors.White,
                    )
                }
            }
        }
    }
}

/**
 * Scrim-free Liquid Glass sheet for adding a track to one of the user's custom playlists.
 */
@Composable
fun AddToPlaylistSheet(
    liquidState: LiquidState,
    shadersEnabled: Boolean,
    track: Track,
    playlists: List<CustomPlaylist>,
    onSelectPlaylist: (CustomPlaylist) -> Unit,
    onCreateNewPlaylist: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val maxModalHeight = (LocalConfiguration.current.screenHeightDp - 32).coerceAtLeast(180).dp
    val shape = RoundedCornerShape(30.dp)
    Box(
        modifier = modifier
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
                .width(292.dp)
                .heightIn(max = maxModalHeight)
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                text = "Add to Playlist",
                style = EchoTextStyles.SheetTitle,
            )
            Text(
                text = "${track.title} · ${track.artist}",
                style = EchoTextStyles.MiniPlayerArtist,
                color = EchoColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = EchoColors.White.copy(alpha = 0.14f), thickness = 1.dp)
            Spacer(modifier = Modifier.height(6.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .echoPressScale(0.96f, onClick = onCreateNewPlaylist)
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_ctx_playlist_add),
                    contentDescription = null,
                    tint = EchoColors.EchoPurple,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "+ New Playlist",
                    style = EchoTextStyles.SheetBody.copy(fontSize = 15.sp, fontWeight = FontWeight.SemiBold),
                    color = EchoColors.White,
                )
            }

            if (playlists.isEmpty()) {
                Text(
                    text = "No playlists yet. Tap above to create one.",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextMuted,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    playlists.forEach { pl ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .echoPressScale(0.97f) { onSelectPlaylist(pl) }
                                .padding(horizontal = 8.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EchoArtwork(
                                url = pl.coverUrl ?: pl.tracks.firstOrNull()?.thumbnailUrl,
                                contentDescription = pl.name,
                                fallbackRes = null,
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = pl.name,
                                    style = EchoTextStyles.SheetBody.copy(fontSize = 14.sp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = "${pl.tracks.size} ${if (pl.tracks.size == 1) "song" else "songs"}",
                                    style = EchoTextStyles.MiniPlayerArtist,
                                    color = EchoColors.TextMuted,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Scrim-free Liquid Glass modal showing full error details with Copy + Close.
 */
@Composable
fun ErrorDetailModal(
    liquidState: LiquidState,
    shadersEnabled: Boolean,
    summary: String,
    rawDetail: String,
    onCopy: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(24.dp)
    Box(
        modifier = modifier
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
                .width(320.dp)
                .echoLiquid(
                    state = liquidState,
                    target = GlassTarget.OtherModal,
                    shape = shape,
                    enabled = shadersEnabled,
                )
                .border(1.dp, Color(0x66FF5E5E), shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = summary,
                style = EchoTextStyles.SheetTitle,
                color = EchoColors.White,
            )
            Text(
                text = rawDetail,
                style = EchoTextStyles.MiniPlayerArtist,
                color = EchoColors.TextSecondary,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 200.dp)
                    .verticalScroll(rememberScrollState()),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    text = "Copy",
                    style = EchoTextStyles.MiniPlayerArtist.copy(fontWeight = FontWeight.SemiBold),
                    color = EchoColors.EchoPurple,
                    modifier = Modifier
                        .echoPressScale(0.92f, onClick = onCopy)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
                Text(
                    text = "Close",
                    style = EchoTextStyles.MiniPlayerArtist.copy(fontWeight = FontWeight.SemiBold),
                    color = EchoColors.White,
                    modifier = Modifier
                        .echoPressScale(0.92f, onClick = onDismiss)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}
