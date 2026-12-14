package com.leanwell.echo.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import com.leanwell.echo.ui.components.RecentCard
import com.leanwell.echo.ui.components.SectionHeader
import com.leanwell.echo.ui.components.TopPickCard
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.EchoTheme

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
    glassTopPicks: Boolean = false,
    discoverLatest: List<Track> = emptyList(),
    discoverArtists: List<ArtistSummary> = emptyList(),
    onRefresh: (() -> Unit)? = null,
    onDiscoverClick: (Track) -> Unit = onTopPickClick,
    onArtistClick: (ArtistSummary) -> Unit = {},
) {
    PullToRefreshBox(
        isRefreshing = isLoading,
        onRefresh = { onRefresh?.invoke() },
        modifier = modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .statusBarsPadding()
                .padding(top = 68.dp),
        ) {
            SectionHeader(title = "Your Top Picks")
        Spacer(modifier = Modifier.height(8.dp))
        if (isLoading && topPicks.isEmpty()) {
            SkeletonRow(cardWidthDp = 170, cardHeightDp = 230, spacingDp = 15)
        } else {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 21.dp),
                horizontalArrangement = Arrangement.spacedBy(15.dp),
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

        if (recentRow1.isNotEmpty() || isLoading) {
            Spacer(modifier = Modifier.height(35.dp))
            SectionHeader(title = "Recently Played")
            Spacer(modifier = Modifier.height(12.dp))
            if (isLoading && recentRow1.isEmpty()) {
                SkeletonRow(cardWidthDp = 150, cardHeightDp = 150, spacingDp = 30)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 21.dp),
                    horizontalArrangement = Arrangement.spacedBy(30.dp),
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

        if (recentRow2.isNotEmpty()) {
            Spacer(modifier = Modifier.height(35.dp))
            SectionHeader(title = "Featured Playlists")
            Spacer(modifier = Modifier.height(12.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 21.dp),
                horizontalArrangement = Arrangement.spacedBy(30.dp),
            ) {
                items(recentRow2, key = { "recent2_${it.id}" }) { item ->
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

        if (discoverLatest.isNotEmpty() || isLoading) {
            Spacer(modifier = Modifier.height(35.dp))
            SectionHeader(title = "Discover Latest")
            Spacer(modifier = Modifier.height(12.dp))
            if (isLoading && discoverLatest.isEmpty()) {
                SkeletonRow(cardWidthDp = 150, cardHeightDp = 150, spacingDp = 24)
            } else {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 21.dp),
                    horizontalArrangement = Arrangement.spacedBy(24.dp),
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
            Image(
                painter = painterResource(R.drawable.art_bg_mesh),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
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
