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
    val cardShape = RoundedCornerShape(12.dp)
    val containerColor = if (track.isPurpleCard) EchoColors.EchoPurple else EchoColors.DarkSurface
    Box(
        modifier = modifier
            .width(170.dp)
            .height(230.dp)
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
                .padding(5.dp),
        ) {
        if (!track.thumbnailUrl.isNullOrBlank() || track.coverRes != null) {
            EchoArtwork(
                url = track.thumbnailUrl,
                contentDescription = track.title,
                fallbackRes = track.coverRes,
                modifier = Modifier
                    .width(160.dp)
                    .height(179.dp)
                    .clip(RoundedCornerShape(8.dp)),
            )
        } else {
            Box(
                modifier = Modifier
                    .width(160.dp)
                    .height(179.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(EchoColors.White),
            )
        }

        Spacer(modifier = Modifier.height(7.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 3.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = track.title,
                style = EchoTextStyles.CardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (!track.isPlaylist) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = TimeFormat.formatMmSs(track.durationSecs.toLong()),
                    style = EchoTextStyles.CardMeta,
                    maxLines = 1,
                )
            }
        }

        Spacer(modifier = Modifier.height(2.dp))

        if (track.isPlaylist) {
            Text(
                text = TimeFormat.formatMmSs(track.durationSecs.toLong()),
                style = EchoTextStyles.CardMeta,
                maxLines = 1,
                modifier = Modifier.padding(horizontal = 3.dp),
            )
        } else {
            val metaParts = listOfNotNull(track.artist.takeIf { it.isNotBlank() }, track.album, track.year)
            Text(
                text = metaParts.joinToString("  "),
                style = EchoTextStyles.CardMeta,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(horizontal = 3.dp),
            )
        }
        }
    }
}

/**
 * Square 150x150dp card matching Figma `Recently Played` / `Saved Songs` / `Saved Playlist`,
 * with enlarged 30dp touch targets on Save and More icons and filled/outline bookmark states.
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
    Box(
        modifier = modifier
            .size(150.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(EchoColors.CardPlaceholder)
            .combinedClickable(
                onClick = onClick,
                onLongClick = { onMoreClick(moreAnchor) },
            ),
    ) {
        if (!track.thumbnailUrl.isNullOrBlank() || track.coverRes != null) {
            EchoArtwork(
                url = track.thumbnailUrl,
                contentDescription = track.title,
                fallbackRes = track.coverRes,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // Bottom gradient scrim (height 84dp matching Figma `album art description bg`)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(84.dp)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(EchoColors.CardScrimStart, EchoColors.CardScrimEnd),
                    ),
                ),
        )

        Row(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 8.dp, end = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(bottom = 4.dp),
            ) {
                Text(
                    text = track.title,
                    style = EchoTextStyles.CardTitle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = track.artist,
                    style = EchoTextStyles.CardMeta,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clickable(onClick = onToggleSave),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(
                        if (isSaved) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                    ),
                    contentDescription = if (isSaved) "Saved" else "Save",
                    tint = EchoColors.White,
                    modifier = Modifier.size(15.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .onGloballyPositioned { coords ->
                        moreAnchor = coords.positionInRoot()
                    }
                    .clickable { onMoreClick(moreAnchor) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = "More options",
                    tint = EchoColors.White,
                    modifier = Modifier.size(15.dp),
                )
            }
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
