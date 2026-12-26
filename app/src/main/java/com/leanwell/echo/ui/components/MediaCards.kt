package com.leanwell.echo.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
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
import com.leanwell.echo.ui.util.TimeFormat
import io.github.fletchmckee.liquid.LiquidState

@Composable
fun SectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 21.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = title,
            style = EchoTextStyles.SectionTitle,
        )
        if (!actionLabel.isNullOrBlank() && onActionClick != null) {
            Text(
                text = actionLabel,
                style = EchoTextStyles.MiniPlayerArtist,
                color = EchoColors.TextSecondary,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

/**
 * Large 170x230dp Top Pick card matching Figma `Playlis1 Top Picks` (#141414)
 * and `Song1 Top picks` (#8A33D8 purple).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TopPickCard(
    track: Track,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    glassStyle: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val cardShape = RoundedCornerShape(18.dp)
    val dominant = com.leanwell.echo.ui.util.rememberDominantArtworkColor(
        url = track.thumbnailUrl,
        fallback = Color(0xFF141416),
    )
    val containerColor = if (track.isPurpleCard) {
        dominant
    } else {
        Color(0xFF141416)
    }
    Box(
        modifier = modifier
            .width(212.dp)
            .height(282.dp)
            .clip(cardShape)
            .then(
                if (glassStyle) {
                    Modifier
                        .background(Color(0x2814141C))
                        .border(1.dp, EchoColors.GlassBorder, cardShape)
                } else {
                    Modifier.background(containerColor)
                },
            )
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick,
            ),
    ) {
        if (glassStyle && (!track.thumbnailUrl.isNullOrBlank() || track.coverRes != null)) {
            EchoArtwork(
                url = track.thumbnailUrl,
                contentDescription = null,
                fallbackRes = track.coverRes,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(26.dp),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color(0x28FFFFFF),
                            0.45f to Color(0x4512121A),
                            1.0f to Color(0x880C0C12),
                        ),
                    ),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
        ) {
            if (!track.thumbnailUrl.isNullOrBlank() || track.coverRes != null) {
                EchoArtwork(
                    url = track.thumbnailUrl,
                    contentDescription = track.title,
                    fallbackRes = track.coverRes,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(206.dp)
                        .clip(RoundedCornerShape(12.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(206.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF232328)),
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier.padding(horizontal = 2.dp),
            ) {
                Text(
                    text = track.title,
                    style = EchoTextStyles.CardTitle.copy(
                        fontSize = 15.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    ),
                    color = EchoColors.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (track.isExplicit) {
                    ExplicitBadgeIcon(sizeDp = 13)
                }
            }

            Spacer(modifier = Modifier.height(3.dp))

            val metaLine = if (track.isPlaylist) {
                TimeFormat.formatMmSs(track.durationSecs.toLong())
            } else {
                listOfNotNull(
                    track.artist.takeIf { it.isNotBlank() },
                    track.album?.takeIf { it.isNotBlank() && it != track.title },
                    track.year?.takeIf { it.isNotBlank() },
                ).joinToString("   ")
            }
            Text(
                text = metaLine,
                style = EchoTextStyles.CardMeta.copy(fontSize = 12.sp),
                color = EchoColors.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 2.dp),
            )
        }
    }
}

/**
 * Clean borderless square card matching Figma `04_Main_Dashboard_Mobile` (`Recently Played`):
 * 154dp rounded artwork with title & artist cleanly underneath (no scrim or overlay buttons).
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun RecentCard(
    track: Track,
    isSaved: Boolean,
    onClick: () -> Unit,
    onToggleSave: () -> Unit,
    onMoreClick: (Offset) -> Unit,
    modifier: Modifier = Modifier,
) {
    var moreAnchor by remember { mutableStateOf(Offset.Zero) }
    Column(
        modifier = modifier
            .width(154.dp)
            .onGloballyPositioned { coords -> moreAnchor = coords.positionInRoot() }
            .combinedClickable(
                onClick = onClick,
                onLongClick = { onMoreClick(moreAnchor) },
            ),
    ) {
        Box(
            modifier = Modifier
                .size(154.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF1C1C1E)),
        ) {
            if (!track.thumbnailUrl.isNullOrBlank() || track.coverRes != null) {
                EchoArtwork(
                    url = track.thumbnailUrl,
                    contentDescription = track.title,
                    fallbackRes = track.coverRes,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = track.title,
                style = EchoTextStyles.CardTitle.copy(
                    fontSize = 14.sp,
                    fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                ),
                color = EchoColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (track.isExplicit) {
                ExplicitBadgeIcon(sizeDp = 12)
            }
        }
        if (track.artist.isNotBlank()) {
            Spacer(modifier = Modifier.height(1.dp))
            Text(
                text = track.artist,
                style = EchoTextStyles.CardMeta.copy(fontSize = 12.sp),
                color = Color(0xFF9A9AA0),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/**
 * Compact popup menu matching Figma `Menu popup` (`17:1050`),
 * driven by [GlassTarget.Popup].
 */
@Composable
fun MenuPopup(
    liquidState: LiquidState,
    isSaved: Boolean,
    shadersEnabled: Boolean,
    onSave: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    isDownloaded: Boolean = false,
    isDownloading: Boolean = false,
    onDownload: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier
            .width(136.dp)
            .echoLiquid(
                state = liquidState,
                target = GlassTarget.Popup,
                shape = shape,
                enabled = shadersEnabled,
            )
            .padding(vertical = 3.dp),
    ) {
        val items = buildList {
            add((if (isSaved) "Saved ✓" else "Save") to onSave)
            add("Add to Queue" to onAddToQueue)
            add("Add to Playlist" to onAddToPlaylist)
            if (onDownload != null) {
                val dlLabel = when {
                    isDownloading -> "Downloading..."
                    isDownloaded -> "Delete Download"
                    else -> "Download"
                }
                add(dlLabel to onDownload)
            }
        }
        items.forEachIndexed { idx, (label, action) ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
                    .then(
                        if (idx == 0) {
                            Modifier.echoLiquid(
                                state = liquidState,
                                target = GlassTarget.Popup,
                                shape = shape,
                                enabled = shadersEnabled,
                            )
                        } else {
                            Modifier
                        },
                    )
                    .clickable(onClick = action)
                    .padding(horizontal = 8.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    text = label,
                    style = EchoTextStyles.MenuPopupItem,
                    maxLines = 1,
                )
            }
        }
    }
}
