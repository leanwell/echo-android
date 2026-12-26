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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.util.rememberEchoLayoutMetrics
import io.github.fletchmckee.liquid.LiquidState

private val CtxSheetBg = Color(0xFF1B1A1F)
private val CtxCardBg = Color(0xFF27262C)
private val CtxDestructiveRed = Color(0xFFF7313E)

private data class ContextMenuAction(
    val label: String,
    val subtitle: String? = null,
    @param:DrawableRes val iconRes: Int,
    val destructive: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Unified dark `#1B1A1F` Context Menu bottom sheet matching `12-26-26-ui`
 * with the profile-style circular close button.
 * Handles Tracks, Playlist Tracks (with destructive Remove from Playlist), and Album/Playlist cards.
 */
@Composable
fun ContextMenuSheet(
    liquidState: LiquidState,
    track: Track,
    isSaved: Boolean,
    shadersEnabled: Boolean,
    onDismiss: () -> Unit,
    onPlay: () -> Unit,
    onPlayNext: () -> Unit,
    onToggleSave: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    onCreateStation: () -> Unit,
    onGoToArtist: (() -> Unit)?,
    onGoToAlbum: (() -> Unit)?,
    onSuggestLess: () -> Unit,
    isDownloaded: Boolean = false,
    isDownloading: Boolean = false,
    onDownloadClick: (() -> Unit)? = null,
    keepScreenAwake: Boolean? = null,
    onToggleKeepScreenAwake: (() -> Unit)? = null,
    onRemoveFromPlaylist: (() -> Unit)? = null,
    isCollectionItem: Boolean = false,
    onShufflePlay: (() -> Unit)? = null,
    onShareAsImage: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val metrics = rememberEchoLayoutMetrics()

    val actions = buildList {
        if (isCollectionItem) {
            add(
                ContextMenuAction(
                    label = "Play All",
                    iconRes = R.drawable.ic_tracklist_play,
                    onClick = {
                        onPlay()
                        onDismiss()
                    },
                ),
            )
            if (onShufflePlay != null) {
                add(
                    ContextMenuAction(
                        label = "Shuffle Play",
                        iconRes = R.drawable.ic_shuffle,
                        onClick = {
                            onShufflePlay()
                            onDismiss()
                        },
                    ),
                )
            }
            add(
                ContextMenuAction(
                    label = if (isSaved) "Remove from Library" else "Save to Library",
                    iconRes = if (isSaved) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                    onClick = {
                        onToggleSave()
                        onDismiss()
                    },
                ),
            )
            add(
                ContextMenuAction(
                    label = "Share",
                    iconRes = R.drawable.ic_ctx_share,
                    onClick = {
                        val url = if (track.isPlaylist) {
                            "https://music.youtube.com/playlist?list=${track.id}"
                        } else {
                            "https://music.youtube.com/browse/${track.id}"
                        }
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, "${track.title} — ${track.artist}\n$url")
                        }
                        runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share")) }
                        onDismiss()
                    },
                ),
            )
        } else {
            add(
                ContextMenuAction(
                    label = "Play",
                    iconRes = R.drawable.ic_tracklist_play,
                    onClick = {
                        onPlay()
                        onDismiss()
                    },
                ),
            )
            add(
                ContextMenuAction(
                    label = "Play Next",
                    iconRes = R.drawable.ic_ctx_play_next,
                    onClick = {
                        onPlayNext()
                        onDismiss()
                    },
                ),
            )
            if (onShareAsImage != null) {
                add(
                    ContextMenuAction(
                        label = "Share Song as Image",
                        iconRes = R.drawable.ic_figma_share_alt,
                        onClick = {
                            onShareAsImage()
                        },
                    ),
                )
            }
            add(
                ContextMenuAction(
                    label = "Add to Queue",
                    iconRes = R.drawable.ic_ctx_add,
                    onClick = {
                        onAddToQueue()
                        onDismiss()
                    },
                ),
            )
            add(
                ContextMenuAction(
                    label = "Add to Playlist…",
                    iconRes = R.drawable.ic_ctx_playlist_add,
                    onClick = {
                        onAddToPlaylist()
                    },
                ),
            )
            add(
                ContextMenuAction(
                    label = "Create Station",
                    iconRes = R.drawable.ic_ctx_radio,
                    onClick = {
                        onCreateStation()
                        onDismiss()
                    },
                ),
            )
            if (onGoToArtist != null) {
                add(
                    ContextMenuAction(
                        label = "Go to Artist",
                        iconRes = R.drawable.ic_mic,
                        onClick = {
                            onGoToArtist()
                            onDismiss()
                        },
                    ),
                )
            }
            if (onGoToAlbum != null) {
                add(
                    ContextMenuAction(
                        label = "Go to Album",
                        iconRes = R.drawable.ic_ctx_album,
                        onClick = {
                            onGoToAlbum()
                            onDismiss()
                        },
                    ),
                )
            }
            if (keepScreenAwake != null && onToggleKeepScreenAwake != null) {
                add(
                    ContextMenuAction(
                        label = if (keepScreenAwake) "Keep Screen Awake: On" else "Keep Screen Awake",
                        iconRes = R.drawable.ic_ctx_pin,
                        onClick = {
                            onToggleKeepScreenAwake()
                            onDismiss()
                        },
                    ),
                )
            }
            add(
                ContextMenuAction(
                    label = "Suggest Less",
                    iconRes = R.drawable.ic_ctx_suggest_less,
                    onClick = {
                        onSuggestLess()
                        onDismiss()
                    },
                ),
            )
            if (onRemoveFromPlaylist != null) {
                add(
                    ContextMenuAction(
                        label = "Remove from Playlist",
                        iconRes = R.drawable.ic_trash,
                        destructive = true,
                        onClick = {
                            onRemoveFromPlaylist()
                            onDismiss()
                        },
                    ),
                )
            }
        }
    }

    EchoDraggableBottomSheet(
        onDismiss = onDismiss,
        backgroundColor = CtxSheetBg,
    ) {
            // Header: artwork + title/artist + profile-style circular close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                EchoArtwork(
                    url = track.thumbnailUrl,
                    contentDescription = track.title,
                    fallbackRes = track.coverRes,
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
                            text = track.title,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 16.sp,
                            color = EchoColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (track.isExplicit) {
                            ExplicitBadgeIcon(sizeDp = 14)
                        }
                    }
                    Text(
                        text = track.artist,
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        color = EchoColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                ProfileCloseButton(onClick = onDismiss)
            }

            if (!isCollectionItem) {
                Spacer(modifier = Modifier.height(16.dp))
                // 3 quick action tiles: Download, Favourite, Share
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    QuickTileButton(
                        iconRes = if (isDownloaded) R.drawable.ic_trash else R.drawable.ic_ctx_download,
                        label = when {
                            isDownloading -> "Saving…"
                            isDownloaded -> "Delete"
                            else -> "Download"
                        },
                        tint = if (isDownloaded) CtxDestructiveRed else EchoColors.White,
                        onClick = {
                            onDownloadClick?.invoke()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickTileButton(
                        iconRes = if (isSaved) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                        label = if (isSaved) "Saved" else "Favourite",
                        tint = if (isSaved) Color(0xFFFB2C48) else EchoColors.White,
                        onClick = {
                            onToggleSave()
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                    QuickTileButton(
                        iconRes = R.drawable.ic_ctx_share,
                        label = "Share",
                        tint = EchoColors.White,
                        onClick = {
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(
                                    Intent.EXTRA_TEXT,
                                    "${track.title} — ${track.artist}\nhttps://music.youtube.com/watch?v=${track.id}",
                                )
                            }
                            runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share")) }
                            onDismiss()
                        },
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Grouped action rows
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState())
                    .clip(RoundedCornerShape(20.dp))
                    .background(CtxCardBg),
            ) {
                actions.forEachIndexed { idx, action ->
                    val tint = if (action.destructive) CtxDestructiveRed else EchoColors.White
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = action.onClick)
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            painter = painterResource(action.iconRes),
                            contentDescription = null,
                            tint = tint,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(14.dp))
                        Text(
                            text = action.label,
                            style = EchoTextStyles.CardTitle.copy(
                                fontSize = 15.sp,
                                fontWeight = if (action.destructive) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = tint,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (idx < actions.lastIndex) {
                        HorizontalDivider(
                            color = EchoColors.White.copy(alpha = 0.08f),
                            thickness = 0.75.dp,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                }
            }
        }
}

@Composable
private fun QuickTileButton(
    @DrawableRes iconRes: Int,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(CtxCardBg)
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = label,
            tint = tint,
            modifier = Modifier.size(20.dp),
        )
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (tint == CtxDestructiveRed) CtxDestructiveRed else EchoColors.White.copy(alpha = 0.9f),
        )
    }
}
