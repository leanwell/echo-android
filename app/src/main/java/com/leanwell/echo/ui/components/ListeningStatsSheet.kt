package com.leanwell.echo.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.InterFontFamily
import uniffi.echo_core.DailyPlayStat
import uniffi.echo_core.ListeningStats
import uniffi.echo_core.StatsPeriod

private val StatsSheetBg = Color(0xFF1B1A1F)
private val StatsCardBg = Color(0xFF27262C)

private fun formatListeningDuration(totalMs: Long): String {
    val totalMinutes = totalMs / 60_000L
    val hours = totalMinutes / 60L
    val mins = totalMinutes % 60L
    return when {
        hours > 0 -> "${hours}h ${mins}m"
        totalMinutes > 0 -> "${totalMinutes}m"
        else -> "0m"
    }
}

private fun StatsPeriod.displayLabel(): String = when (this) {
    StatsPeriod.DAILY -> "Daily"
    StatsPeriod.WEEKLY -> "Weekly"
    StatsPeriod.MONTHLY -> "Monthly"
    StatsPeriod.YEARLY -> "Yearly"
}

private fun StatsPeriod.chartTitle(): String = when (this) {
    StatsPeriod.DAILY -> "Last 24 Hours"
    StatsPeriod.WEEKLY -> "Last 7 Days"
    StatsPeriod.MONTHLY -> "Last 4 Weeks"
    StatsPeriod.YEARLY -> "Last 12 Months"
}

@Composable
fun ListeningStatsSheet(
    stats: ListeningStats,
    selectedPeriod: StatsPeriod = StatsPeriod.WEEKLY,
    onSelectPeriod: (StatsPeriod) -> Unit = {},
    onDismiss: () -> Unit,
) {
    EchoDraggableBottomSheet(
        onDismiss = onDismiss,
        backgroundColor = StatsSheetBg,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Listening Statistics",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = EchoColors.White,
                modifier = Modifier.weight(1f),
            )
            ProfileCloseButton(onClick = onDismiss)
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Apple-native draggable Liquid Glass segmented control: Daily | Weekly | Monthly | Yearly
        EchoLiquidSegmentedControl(
            options = StatsPeriod.entries.map { it.displayLabel() },
            selectedIndex = StatsPeriod.entries.indexOf(selectedPeriod).coerceAtLeast(0),
            onSelect = { idx ->
                StatsPeriod.entries.getOrNull(idx)?.let(onSelectPeriod)
            },
        )

        Spacer(modifier = Modifier.height(16.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(StatsCardBg)
                        .padding(16.dp),
                ) {
                    Text(
                        text = stats.totalTracksPlayed.toString(),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        color = EchoColors.White,
                    )
                    Text(
                        text = "Tracks Played",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = EchoColors.TextSecondary,
                    )
                }
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(StatsCardBg)
                        .padding(16.dp),
                ) {
                    Text(
                        text = formatListeningDuration(stats.totalListeningMs.toLong()),
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 26.sp,
                        color = Color(0xFFFB2C48),
                    )
                    Text(
                        text = "Total Time",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = EchoColors.TextSecondary,
                    )
                }
            }

            if (stats.dailyActivity.isNotEmpty()) {
                Text(
                    text = selectedPeriod.chartTitle(),
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = EchoColors.TextSecondary,
                )
                DailyBarChartCard(data = stats.dailyActivity)

                Text(
                    text = "Listening Trend",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = EchoColors.TextSecondary,
                )
                DailyGradientLineCard(data = stats.dailyActivity)
            }

            if (stats.topTracks.isNotEmpty()) {
                Text(
                    text = "Top Songs",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = EchoColors.TextSecondary,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(StatsCardBg),
                ) {
                    stats.topTracks.take(6).forEachIndexed { idx, stat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${idx + 1}",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = EchoColors.TextSecondary,
                                modifier = Modifier.width(22.dp),
                            )
                            EchoArtwork(
                                url = stat.track.thumbnailUrl,
                                contentDescription = stat.track.title,
                                fallbackRes = null,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stat.track.title,
                                    fontFamily = InterFontFamily,
                                    fontWeight = FontWeight.Medium,
                                    fontSize = 14.sp,
                                    color = EchoColors.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stat.track.artist,
                                    fontFamily = InterFontFamily,
                                    fontSize = 12.sp,
                                    color = EchoColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Text(
                                text = "${stat.playCount}x",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color(0xFFFB2C48),
                            )
                        }
                        if (idx < stats.topTracks.take(6).lastIndex) {
                            HorizontalDivider(
                                color = EchoColors.White.copy(alpha = 0.08f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            )
                        }
                    }
                }
            }

            if (stats.topArtists.isNotEmpty()) {
                Text(
                    text = "Top Artists",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    color = EchoColors.TextSecondary,
                )
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(StatsCardBg),
                ) {
                    stats.topArtists.take(5).forEachIndexed { idx, stat ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "${idx + 1}",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp,
                                color = EchoColors.TextSecondary,
                                modifier = Modifier.width(22.dp),
                            )
                            Text(
                                text = stat.artist,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = EchoColors.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = "${stat.playCount} plays",
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                color = EchoColors.TextSecondary,
                            )
                        }
                        if (idx < stats.topArtists.take(5).lastIndex) {
                            HorizontalDivider(
                                color = EchoColors.White.copy(alpha = 0.08f),
                                thickness = 0.5.dp,
                                modifier = Modifier.padding(horizontal = 14.dp),
                            )
                        }
                    }
                }
            }

            if (stats.topTracks.isEmpty() && stats.topArtists.isEmpty()) {
                Text(
                    text = "No listening data recorded for this period yet.",
                    fontFamily = InterFontFamily,
                    fontSize = 14.sp,
                    color = EchoColors.TextSecondary,
                    modifier = Modifier.padding(vertical = 24.dp),
                )
            }
        }
    }
}

@Composable
private fun DailyBarChartCard(data: List<DailyPlayStat>) {
    val maxVal = (data.maxOfOrNull { it.playCount.toFloat() } ?: 1f).coerceAtLeast(1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StatsCardBg)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
            val count = data.size.coerceAtLeast(1)
            val slotW = size.width / count
            val barW = (slotW * 0.44f).coerceIn(6.dp.toPx(), 24.dp.toPx())
            data.forEachIndexed { idx, stat ->
                val frac = (stat.playCount.toFloat() / maxVal).coerceIn(0.06f, 1f)
                val barH = size.height * frac
                val left = idx * slotW + (slotW - barW) / 2f
                val top = size.height - barH
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.08f),
                    topLeft = Offset(left, 0f),
                    size = Size(barW, size.height),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFFFF6B81), Color(0xFFFB2C48)),
                        startY = top,
                        endY = size.height,
                    ),
                    topLeft = Offset(left, top),
                    size = Size(barW, barH),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceAround,
        ) {
            data.forEach { stat ->
                Text(
                    text = stat.dayLabel,
                    fontFamily = InterFontFamily,
                    fontSize = if (data.size > 8) 9.sp else 11.sp,
                    color = EchoColors.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun DailyGradientLineCard(data: List<DailyPlayStat>) {
    val maxVal = (data.maxOfOrNull { it.playedMs.toFloat() } ?: 1f).coerceAtLeast(1f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(StatsCardBg)
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(110.dp),
        ) {
            if (data.size < 2) return@Canvas
            val padY = 10.dp.toPx()
            val usableH = (size.height - padY * 2f).coerceAtLeast(10f)
            val stepX = size.width / (data.size - 1).coerceAtLeast(1)
            val pts = data.mapIndexed { idx, stat ->
                val x = idx * stepX
                val y = padY + usableH * (1f - (stat.playedMs.toFloat() / maxVal).coerceIn(0f, 1f))
                Offset(x, y)
            }
            val linePath = Path().apply {
                moveTo(pts.first().x, pts.first().y)
                for (i in 0 until pts.lastIndex) {
                    val c1 = Offset((pts[i].x + pts[i + 1].x) / 2f, pts[i].y)
                    val c2 = Offset((pts[i].x + pts[i + 1].x) / 2f, pts[i + 1].y)
                    cubicTo(c1.x, c1.y, c2.x, c2.y, pts[i + 1].x, pts[i + 1].y)
                }
            }
            val fillPath = Path().apply {
                addPath(linePath)
                lineTo(pts.last().x, size.height)
                lineTo(pts.first().x, size.height)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    listOf(Color(0xFFFB2C48).copy(alpha = 0.36f), Color.Transparent),
                ),
            )
            drawPath(
                path = linePath,
                color = Color(0xFFFB2C48),
                style = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round),
            )
            pts.forEach { p ->
                drawCircle(Color(0xFFFB2C48), radius = 4.dp.toPx(), center = p)
                drawCircle(Color.White, radius = 1.8.dp.toPx(), center = p)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = data.firstOrNull()?.dayLabel.orEmpty(),
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = EchoColors.TextSecondary,
            )
            Text(
                text = data.lastOrNull()?.dayLabel.orEmpty(),
                fontFamily = InterFontFamily,
                fontSize = 11.sp,
                color = EchoColors.TextSecondary,
            )
        }
    }
}
