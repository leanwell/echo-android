package com.leanwell.echo.ui.components

import android.content.Intent
import androidx.annotation.DrawableRes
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import io.github.fletchmckee.liquid.LiquidState

private data class ContextMenuAction(
    val label: String,
    val subtitle: String? = null,
    @param:DrawableRes val iconRes: Int,
    val onClick: () -> Unit,
)

/**
 * Full Context Menu sheet matching Figma `Components -> Context Menu` (`17:1453` dark glass).
 * Placed as a sibling overlay outside `liquefiable(mainState)`.
 */
@Composable
fun ContextMenuSheet(
    liquidState: LiquidState,
    track: Track,
    isSaved: Boolean,
    shadersEnabled: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onToggleSave: () -> Unit,
    onAddToQueue: () -> Unit,
    onGoToAlbum: () -> Unit,
    modifier: Modifier = Modifier,
    onPlayNext: () -> Unit = onAddToQueue,
    onAddToPlaylist: () -> Unit = onDismiss,
    onCreateStation: () -> Unit = onPlay,
    onGoToArtist: (() -> Unit)? = null,
    onSuggestLess: () -> Unit = onDismiss,
    isDownloaded: Boolean = false,
    isDownloading: Boolean = false,
    onDownloadClick: () -> Unit = {},
    keepScreenAwake: Boolean? = null,
    onToggleKeepScreenAwake: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp - 32).coerceAtLeast(180).dp
    val shape = RoundedCornerShape(34.dp)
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
                .width(268.dp)
                .heightIn(max = maxSheetHeight)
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
                    onClick = {}, // consume clicks inside sheet
                )
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 14.dp),
        ) {
            // Quick actions row (Download, Favourite, Share)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                QuickActionTile(
                    label = when {
                        isDownloading -> "Downloading..."
                        isDownloaded -> "Delete"
                        else -> "Download"
                    },
                    iconRes = if (isDownloaded) R.drawable.ic_trash else R.drawable.ic_ctx_download,
                    tint = if (isDownloaded) Color(0xFFFF8A8A) else EchoColors.White,
                    onClick = {
                        onDownloadClick()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    label = if (isSaved) "Saved" else "Favourite",
                    iconRes = R.drawable.ic_ctx_favorite,
                    onClick = {
                        onToggleSave()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
                QuickActionTile(
                    label = "Share",
                    iconRes = R.drawable.ic_ctx_share,
                    onClick = {
                        val shareText = "${track.title} — ${track.artist}\nhttps://music.youtube.com/watch?v=${track.id}"
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, track.title)
                            putExtra(Intent.EXTRA_TEXT, shareText)
                        }
                        runCatching {
                            val chooser = Intent.createChooser(sendIntent, "Share song").apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(chooser)
                        }
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))
            HorizontalDivider(color = EchoColors.White.copy(alpha = 0.14f), thickness = 1.dp)
            Spacer(modifier = Modifier.height(6.dp))

            val rows = buildList {
                add(
                    ContextMenuAction("Play", null, R.drawable.ic_mini_play) {
                        onPlay()
                        onDismiss()
                    },
                )
                add(
                    ContextMenuAction("Play Next", null, R.drawable.ic_ctx_play_next) {
                        onPlayNext()
                        onDismiss()
                    },
                )
                add(
                    ContextMenuAction("Add to Queue", null, R.drawable.ic_ctx_play_next) {
                        onAddToQueue()
                        onDismiss()
                    },
                )
                add(
                    ContextMenuAction("Add to a Playlist...", null, R.drawable.ic_ctx_playlist_add) {
                        onAddToPlaylist()
                    },
                )
                add(
                    ContextMenuAction("Create station", null, R.drawable.ic_ctx_radio) {
                        onCreateStation()
                        onDismiss()
                    },
                )
                if (onGoToArtist != null && !track.artistId.isNullOrBlank()) {
                    add(
                        ContextMenuAction("Go to artist", track.artist, R.drawable.ic_ctx_credits) {
                            onGoToArtist()
                            onDismiss()
                        },
                    )
                }
                if (!track.albumId.isNullOrBlank()) {
                    add(
                        ContextMenuAction("Go to album", track.album ?: track.title, R.drawable.ic_ctx_album) {
                            onGoToAlbum()
                            onDismiss()
                        },
                    )
                }
                add(
                    ContextMenuAction("Suggest Less", null, R.drawable.ic_ctx_suggest_less) {
                        onSuggestLess()
                        onDismiss()
                    },
                )
                if (keepScreenAwake != null && onToggleKeepScreenAwake != null) {
                    add(
                        ContextMenuAction(
                            label = "Keep Screen Awake",
                            subtitle = if (keepScreenAwake) "On — screen stays awake" else "Off",
                            iconRes = R.drawable.ic_ctx_pin,
                        ) {
                            onToggleKeepScreenAwake()
                            onDismiss()
                        },
                    )
                }
            }

            rows.forEach { item ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = item.onClick)
                        .padding(horizontal = 8.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(item.iconRes),
                        contentDescription = item.label,
                        tint = EchoColors.White,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = item.label,
                            style = EchoTextStyles.SheetBody.copy(fontSize = 15.sp, lineHeight = 18.sp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.subtitle != null) {
                            Text(
                                text = item.subtitle,
                                style = EchoTextStyles.MiniPlayerArtist.copy(fontSize = 11.sp),
                                color = EchoColors.TextMuted,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = EchoColors.White,
) {
    Column(
        modifier = modifier
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0x22FFFFFF))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = label,
            style = EchoTextStyles.NavLabel.copy(fontSize = 11.sp),
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
