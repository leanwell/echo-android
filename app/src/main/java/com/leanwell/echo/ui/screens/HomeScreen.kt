package com.leanwell.echo.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.data.FakeData
import com.leanwell.echo.model.ArtistSummary
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.components.ProfileAvatarCircle
import com.leanwell.echo.ui.components.RecentCard
import com.leanwell.echo.ui.components.SectionHeader
import com.leanwell.echo.ui.components.TopPickCard
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.EchoTheme
import com.leanwell.echo.ui.theme.InterFontFamily

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    topPicks: List<Track>,
    recentRow1: List<Track>,
    recentRow2: List<Track>,
    isTrackSaved: (Track) -> Boolean,
    onTopPickClick: (Track) -> Unit,
    onRecentClick: (Track) -> Unit,
    onToggleSave: (Track) -> Unit,
    onCardMoreClick: (Track, Offset) -> Unit,
    onCardLongClick: (Track) -> Unit,
    modifier: Modifier = Modifier,
    isLoading: Boolean = false,
    isOffline: Boolean = false,
    glassTopPicks: Boolean = false,
    showBrowseShader: Boolean = false,
    discoverLatest: List<Track> = emptyList(),
    discoverArtists: List<ArtistSummary> = emptyList(),
    onRefresh: (() -> Unit)? = null,
    onDiscoverClick: (Track) -> Unit = onTopPickClick,
    onArtistClick: (ArtistSummary) -> Unit = {},
    profileDisplayName: String = "Echo Listener",
    profileAvatarColorIndex: Int = 0,
    profileAvatarUri: String? = null,
    profileEmoji: String? = null,
    onProfileClick: (() -> Unit)? = null,
) {
    val refreshState = rememberPullToRefreshState()
    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = { onRefresh?.invoke() },
        state = refreshState,
        indicator = {
            val dist = refreshState.distanceFraction.coerceIn(0f, 1.4f)
            if (isLoading || dist > 0.08f) {
                val inf = rememberInfiniteTransition(label = "echoPtr")
                val spin by inf.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(tween(750, easing = LinearEasing), RepeatMode.Restart),
                    label = "echoPtrSpin",
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .statusBarsPadding()
                        .padding(top = 12.dp + (dist * 34f).dp)
                        .size(40.dp)
                        .graphicsLayer {
                            val s = if (isLoading) 1f else dist.coerceIn(0.4f, 1f)
                            scaleX = s
                            scaleY = s
                            alpha = if (isLoading) 1f else dist.coerceIn(0f, 1f)
                        }
                        .clip(CircleShape)
                        .background(Color(0xFF1C1C1E))
                        .border(0.75.dp, Color.White.copy(alpha = 0.14f), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Canvas(
                        modifier = Modifier
                            .size(20.dp)
                            .graphicsLayer { rotationZ = if (isLoading) spin else dist * 240f },
                    ) {
                        drawArc(
                            color = Color.White.copy(alpha = 0.18f),
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round),
                        )
                        drawArc(
                            color = Color(0xFFFB2C48),
                            startAngle = -90f,
                            sweepAngle = if (isLoading) 110f else (dist * 260f).coerceAtMost(280f),
                            useCenter = false,
                            style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }
                }
            }
        },
        modifier = modifier
            .fillMaxSize()
            .background(if (showBrowseShader) Color.Transparent else Color.Black),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(top = 16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 21.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Home",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 32.sp,
                    color = EchoColors.White,
                )
                if (onProfileClick != null) {
                    ProfileAvatarCircle(
                        displayName = profileDisplayName,
                        colorIndex = profileAvatarColorIndex,
                        avatarUri = profileAvatarUri,
                        avatarEmoji = profileEmoji,
                        sizeDp = 36,
                        onClick = onProfileClick,
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
            val isHomeEmpty = !isLoading &&
                topPicks.isEmpty() &&
                recentRow1.isEmpty() &&
                discoverLatest.isEmpty() &&
                discoverArtists.isEmpty()
            if (isHomeEmpty) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp, vertical = 72.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    androidx.compose.material3.Icon(
                        painter = painterResource(R.drawable.ic_cloud_off),
                        contentDescription = if (isOffline) "No internet connection" else "No content",
                        tint = EchoColors.White.copy(alpha = 0.45f),
                        modifier = Modifier.size(48.dp),
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = if (isOffline) "No Internet Connection" else "Nothing Here Yet",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp,
                        color = EchoColors.White,
                        textAlign = TextAlign.Center,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isOffline) {
                            "No cached songs or albums yet. Connect to the internet and play a song to see your picks and listening history here."
                        } else {
                            "Couldn't load Home right now. Play a song or try again to see your picks here."
                        },
                        fontFamily = InterFontFamily,
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = EchoColors.White.copy(alpha = 0.62f),
                        textAlign = TextAlign.Center,
                    )
                    if (onRefresh != null) {
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Try Again",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 14.sp,
                            color = Color(0xFFFB2C48),
                            modifier = Modifier
                                .clickable { onRefresh() }
                                .padding(horizontal = 16.dp, vertical = 8.dp),
                        )
                    }
                }
            } else {
                SectionHeader(title = "Top Picks For You")
                Spacer(modifier = Modifier.height(8.dp))
                if (isLoading && topPicks.isEmpty()) {
                    SkeletonRow(cardWidthDp = 212, cardHeightDp = 282, spacingDp = 14)
                } else if (topPicks.isEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 21.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        androidx.compose.material3.Icon(
                            painter = painterResource(
                                if (isOffline) R.drawable.ic_cloud_off else R.drawable.ic_figma_note,
                            ),
                            contentDescription = if (isOffline) "No cached picks" else "Play a song",
                            tint = EchoColors.White.copy(alpha = 0.45f),
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = if (isOffline) {
                                "No cached picks yet. Connect or play a song to show them here."
                            } else {
                                "Play a song to see your Top Picks here."
                            },
                            fontFamily = InterFontFamily,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                            color = EchoColors.White.copy(alpha = 0.56f),
                            modifier = Modifier.weight(1f),
                        )
                    }
                } else {
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 21.dp),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        items(topPicks, key = { "pick_${it.id}" }) { item ->
                            TopPickCard(
                                track = item,
                                onClick = { onTopPickClick(item) },
                                onLongClick = { onCardLongClick(item) },
                                glassStyle = glassTopPicks,
                            )
                        }
                    }
                }
            }

        if (recentRow1.isNotEmpty() || isLoading) {
            Spacer(modifier = Modifier.height(35.dp))
            SectionHeader(title = "Recently Played")
            Spacer(modifier = Modifier.height(12.dp))
            if (isLoading && recentRow1.isEmpty()) {
                SkeletonRow(cardWidthDp = 154, cardHeightDp = 154, spacingDp = 16)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 21.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(recentRow1, key = { "recent1_${it.id}" }) { item ->
                        RecentCard(
                            track = item,
                            isSaved = isTrackSaved(item),
                            onClick = { onRecentClick(item) },
                            onToggleSave = { onToggleSave(item) },
                            onMoreClick = { anchor -> onCardMoreClick(item, anchor) },
                        )
                    }
                }
            }
        }

        if (discoverLatest.isNotEmpty() || isLoading) {
            Spacer(modifier = Modifier.height(35.dp))
            SectionHeader(title = "Discover Latest")
            Spacer(modifier = Modifier.height(12.dp))
            if (isLoading && discoverLatest.isEmpty()) {
                SkeletonRow(cardWidthDp = 154, cardHeightDp = 154, spacingDp = 16)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 21.dp),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    items(discoverLatest, key = { "discover_latest_${it.id}" }) { item ->
                        RecentCard(
                            track = item,
                            isSaved = isTrackSaved(item),
                            onClick = { onDiscoverClick(item) },
                            onToggleSave = { onToggleSave(item) },
                            onMoreClick = { anchor -> onCardMoreClick(item, anchor) },
                        )
                    }
                }
            }
        }

        if (discoverArtists.isNotEmpty()) {
            Spacer(modifier = Modifier.height(35.dp))
            SectionHeader(title = "Discover Artists")
            Spacer(modifier = Modifier.height(12.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 21.dp),
                horizontalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                items(discoverArtists, key = { "artist_${it.id}" }) { artist ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .width(136.dp)
                            .echoPressScale(0.94f) { onArtistClick(artist) },
                    ) {
                        EchoArtwork(
                            url = artist.thumbnailUrl,
                            contentDescription = artist.name,
                            fallbackRes = null,
                            modifier = Modifier
                                .size(128.dp)
                                .clip(CircleShape),
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = artist.name,
                            style = EchoTextStyles.CardTitle.copy(fontSize = 13.sp),
                            color = EchoColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(124.dp))
        }
    }
}

@Composable
private fun SkeletonRow(
    cardWidthDp: Int,
    cardHeightDp: Int,
    spacingDp: Int,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 21.dp),
        horizontalArrangement = Arrangement.spacedBy(spacingDp.dp),
        userScrollEnabled = false,
    ) {
        items(3) {
            Box(
                modifier = Modifier
                    .width(cardWidthDp.dp)
                    .height(cardHeightDp.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x16FFFFFF)),
            )
        }
    }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun HomeScreenPreview() {
    EchoTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(EchoColors.Black),
        ) {
            HomeScreen(
                topPicks = FakeData.topPicks,
                recentRow1 = FakeData.recentlyPlayedRow1,
                recentRow2 = FakeData.recentlyPlayedRow2,
                isTrackSaved = { true },
                onTopPickClick = {},
                onRecentClick = {},
                onToggleSave = {},
                onCardMoreClick = { _, _ -> },
                onCardLongClick = {},
            )
        }
    }
}
