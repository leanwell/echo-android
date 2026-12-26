package com.leanwell.echo.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.motion.EchoMotion
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.InterFontFamily
import io.github.fletchmckee.liquid.LiquidState
import kotlin.math.abs

/**
 * Compact circular mini-player matching Figma `navbar fix -playing minimal` (`23:2873`):
 * 65dp clear-glass circle (`r=32.5`) with 0.5dp white base ring + 1.5dp progress arc,
 * and 57dp circular album cover inside (or translucent glass disc when coverRes is null).
 */
@Composable
fun MiniPlayerDisc(
    liquidState: LiquidState,
    track: Track,
    progress: Float,
    isPlaying: Boolean,
    shadersEnabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    rotateArt: Boolean = true,
) {
    val animatedProgress = remember(track.id) { Animatable(progress.coerceIn(0f, 1f)) }
    var discRotationDeg by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(isPlaying, rotateArt) {
        if (!rotateArt) {
            discRotationDeg = 0f
            return@LaunchedEffect
        }
        if (!isPlaying) return@LaunchedEffect
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs == 0L) {
                    lastNs = frameNs
                } else {
                    val dt = (frameNs - lastNs).coerceIn(0L, 100_000_000L) / 1_000_000_000f
                    lastNs = frameNs
                    discRotationDeg = (discRotationDeg + dt * 18f) % 360f
                }
            }
        }
    }

    LaunchedEffect(progress, isPlaying, track.id) {
        val target = progress.coerceIn(0f, 1f)
        if (!isPlaying || target < animatedProgress.value || abs(target - animatedProgress.value) > 0.08f) {
            animatedProgress.snapTo(target)
        } else {
            animatedProgress.animateTo(
                targetValue = target,
                animationSpec = tween(durationMillis = 250, easing = LinearEasing),
            )
        }
    }

    Box(
        modifier = modifier
            .size(65.dp)
            .echoLiquid(
                state = liquidState,
                target = GlassTarget.Navbar,
                shape = CircleShape,
                enabled = shadersEnabled,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (!track.thumbnailUrl.isNullOrBlank() || track.coverRes != null) {
            EchoArtwork(
                url = track.thumbnailUrl,
                contentDescription = track.title,
                fallbackRes = track.coverRes,
                modifier = Modifier
                    .size(57.dp)
                    .graphicsLayer { rotationZ = discRotationDeg }
                    .clip(CircleShape),
            )
        }
        // 0.5dp base ring + progress arc along the 65dp outer edge (inset so stroke never clips)
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 1.75.dp.toPx()
            val pad = strokePx / 2f + 0.5.dp.toPx()
            val arcTopLeft = Offset(pad, pad)
            val arcSize = Size(size.width - pad * 2f, size.height - pad * 2f)
            drawArc(
                color = EchoColors.White.copy(alpha = 0.55f),
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = 0.75.dp.toPx(), cap = StrokeCap.Round),
            )
            drawArc(
                color = EchoColors.White,
                startAngle = -90f,
                sweepAngle = 360f * animatedProgress.value.coerceIn(0f, 1f),
                useCenter = false,
                topLeft = arcTopLeft,
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
        }
    }
}

/**
 * Expanded mini-player pill matching Figma `navbar fix -playing expanded` (`23:2874`):
 * 293x65dp clear-glass pill (`r=35`), 48x48dp rounded-square (`r=12`) cover on left,
 * Title (16sp Bold) + Artist (12sp Normal), and Play/Pause + Fast-Forward controls on right.
 */
@Composable
fun MiniPlayerExpandedPill(
    liquidState: LiquidState,
    track: Track,
    isPlaying: Boolean,
    shadersEnabled: Boolean,
    onExpandPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
    trackChangeDirection: Int = 1,
) {
    val shape = RoundedCornerShape(35.dp)
    val coverShape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .width(293.dp)
            .height(65.dp)
            .echoLiquid(
                state = liquidState,
                target = GlassTarget.Navbar,
                shape = shape,
                enabled = shadersEnabled,
            )
            .clickable(onClick = onExpandPlayer)
            .padding(start = 12.dp, end = 16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxSize(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!track.thumbnailUrl.isNullOrBlank() || track.coverRes != null) {
                EchoArtwork(
                    url = track.thumbnailUrl,
                    contentDescription = track.title,
                    fallbackRes = track.coverRes,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(coverShape),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(coverShape)
                        .background(Color(0x14D9D9D9))
                        .border(0.75.dp, EchoColors.White.copy(alpha = 0.25f), coverShape),
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            AnimatedContent(
                targetState = track,
                contentKey = { it.id },
                modifier = Modifier.weight(1f),
                label = "miniTrackMeta",
                transitionSpec = {
                    (slideInHorizontally(tween(220, easing = FastOutSlowInEasing)) { (trackChangeDirection * it) / 4 } +
                        fadeIn(tween(200)))
                        .togetherWith(
                            slideOutHorizontally(tween(160, easing = FastOutSlowInEasing)) { (-trackChangeDirection * it) / 4 } +
                                fadeOut(tween(140)),
                        )
                },
            ) { current ->
                Column(verticalArrangement = Arrangement.Center) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = current.title,
                            style = EchoTextStyles.MiniPlayerTitle,
                            maxLines = 1,
                            modifier = Modifier
                                .weight(1f, fill = false)
                                .basicMarquee(
                                    iterations = Int.MAX_VALUE,
                                    initialDelayMillis = 1200,
                                    velocity = 30.dp,
                                ),
                        )
                        if (current.isExplicit) {
                            ExplicitBadgeIcon(
                                tint = EchoColors.White.copy(alpha = 0.72f),
                                sizeDp = 12,
                            )
                        }
                    }
                    Text(
                        text = current.artist,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 14.52.sp,
                        color = EchoColors.White,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(
                            iterations = Int.MAX_VALUE,
                            initialDelayMillis = 1200,
                            velocity = 30.dp,
                        ),
                    )
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Box(
                modifier = Modifier
                    .size(28.dp)
                    .echoPressScale(0.88f, onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center,
            ) {
                AnimatedContent(
                    targetState = isPlaying,
                    label = "miniPlayPause",
                    transitionSpec = {
                        (scaleIn(initialScale = 0.72f, animationSpec = EchoMotion.BouncyFloatSpring) + fadeIn(tween(140)))
                            .togetherWith(scaleOut(targetScale = 0.72f) + fadeOut(tween(100)))
                    },
                ) { playing ->
                    Icon(
                        painter = painterResource(
                            if (playing) R.drawable.ic_pause else R.drawable.ic_mini_play,
                        ),
                        contentDescription = if (playing) "Pause" else "Play",
                        tint = EchoColors.White,
                        modifier = if (playing) {
                            Modifier.size(28.dp)
                        } else {
                            Modifier
                                .offset(x = 1.dp)
                                .size(19.dp)
                        },
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Icon(
                painter = painterResource(R.drawable.ic_fast_forward),
                contentDescription = "Next",
                tint = EchoColors.White,
                modifier = Modifier
                    .size(28.dp)
                    .echoPressScale(0.88f, onClick = onNext),
            )
        }
    }
}
