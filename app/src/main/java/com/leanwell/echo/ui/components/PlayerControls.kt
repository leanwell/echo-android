package com.leanwell.echo.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import uniffi.echo_core.KaraokeMethod
import uniffi.echo_core.KaraokeRuntimeStatus
import uniffi.echo_core.LyricsSource
import uniffi.echo_core.LyricsSourceAttempt
import uniffi.echo_core.LyricsSourceAttemptStatus
import uniffi.echo_core.LyricsTheme
import uniffi.echo_core.RepeatMode
import java.util.Locale
import com.leanwell.echo.R
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.LocalEchoGlassConfigs
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.motion.EchoMotion
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.InterFontFamily
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Scrubbable 10dp rounded seekbar matching Figma `seekbar full` (`17:1276`) & `seekbar current`,
 * displaying an enlarged Liquid Glass pill thumb with HydroChroma stretch while manually seeking.
 */
@Composable
fun EchoSeekBar(
    liquidState: LiquidState,
    progress: Float,
    onSeek: (Float) -> Unit,
    modifier: Modifier = Modifier,
    shadersEnabled: Boolean = true,
    fillColor: Color = EchoColors.SeekbarFill,
    compact: Boolean = false,
) {
    val clamped = progress.coerceIn(0f, 1f)
    val currentOnSeek by rememberUpdatedState(onSeek)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(clamped) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val displayedProgress = if (isSeeking) seekFraction else clamped
    val restTrackH = if (compact) 4.5.dp else 10.dp
    val dragTrackH = if (compact) 7.dp else 13.dp
    val barTouchH = if (compact) 22.dp else 28.dp
    val thumbW = if (compact) 26.dp else 34.dp
    val thumbH = if (compact) 17.dp else 22.dp
    val trackHeight by animateDpAsState(
        targetValue = if (isSeeking) dragTrackH else restTrackH,
        animationSpec = EchoMotion.SpatialDpSpring,
        label = "seekbarTrackHeight",
    )
    val thumbProgress by animateFloatAsState(
        targetValue = if (isSeeking) 1f else 0f,
        animationSpec = EchoMotion.BouncyFloatSpring,
        label = "seekbarThumbProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isSeeking) (1f + (dragVelocity / 18f).coerceAtMost(0.16f)) else 1f,
        animationSpec = EchoMotion.PressSpring,
        label = "seekbarStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(barTouchH)
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    var lastX = down.position.x
                    val initialFraction = (down.position.x / width).coerceIn(0f, 1f)
                    seekFraction = initialFraction
                    dragVelocity = 0f
                    isSeeking = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnSeek(initialFraction)

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                if (change != null && !change.isConsumed) change.consume()
                                break
                            }
                            val dx = (change.position.x - lastX) / density.density
                            lastX = change.position.x
                            dragVelocity = (dragVelocity * 0.65f) + (abs(dx) * 0.35f)
                            val fraction = (change.position.x / width).coerceIn(0f, 1f)
                            seekFraction = fraction
                            currentOnSeek(fraction)
                            if (change.positionChanged()) {
                                change.consume()
                            }
                        }
                    } finally {
                        isSeeking = false
                        dragVelocity = 0f
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val cornerRadius = trackHeight / 2f
        val trackShape = RoundedCornerShape(cornerRadius)
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .echoLiquid(
                    state = liquidState,
                    target = GlassTarget.ButtonBg,
                    shape = trackShape,
                    enabled = shadersEnabled,
                )
                .background(Color.White.copy(alpha = 0.70f), trackShape)
                .clip(trackShape),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(displayedProgress.coerceAtLeast(0.03f))
                    .fillMaxHeight()
                    .clip(trackShape)
                    .background(fillColor),
            )
        }

        if (thumbProgress > 0.01f) {
            val thumbWidthPx = with(density) { thumbW.roundToPx() }
            val centerXPx = (displayedProgress * trackWidthPx).roundToInt()
            val thumbXPx = (centerXPx - thumbWidthPx / 2)
                .coerceIn(0, (trackWidthPx - thumbWidthPx).coerceAtLeast(0))
            val thumbShape = RoundedCornerShape(thumbH / 2f)

            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(thumbXPx, 0) }
                    .width(thumbW)
                    .height(thumbH)
                    .graphicsLayer {
                        scaleX = (0.45f + 0.55f * thumbProgress) * stretchX
                        scaleY = (0.45f + 0.55f * thumbProgress) * stretchY
                        alpha = thumbProgress
                    }
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.NavIndicator,
                        shape = thumbShape,
                        enabled = shadersEnabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, thumbShape),
            )
        }
    }
}

/**
 * Main transport row matching Figma `17:1274..1279`:
 * 43dp rewind, 70dp play/pause, 43dp fast-forward.
 */
@Composable
fun TransportRow(
    isPlaying: Boolean,
    onPrevClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    val prevNudgeDp = remember { Animatable(0f) }
    val nextNudgeDp = remember { Animatable(0f) }
    val skipSize = if (compact) 32.dp else 43.dp
    val playBoxSize = if (compact) 50.dp else 70.dp
    val playIconOffsetX = if (compact) 2.5.dp else 3.5.dp

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_fast_rewind),
            contentDescription = "Previous",
            tint = EchoColors.White,
            modifier = Modifier
                .offset(x = prevNudgeDp.value.dp)
                .size(skipSize)
                .echoPressScale(0.86f) {
                    scope.launch {
                        prevNudgeDp.snapTo(-6f)
                        prevNudgeDp.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.72f,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                    onPrevClick()
                },
        )
        Box(
            modifier = Modifier
                .size(playBoxSize)
                .echoPressScale(0.86f, onClick = onPlayPauseClick),
            contentAlignment = Alignment.Center,
        ) {
            AnimatedContent(
                targetState = isPlaying,
                label = "transportPlayPause",
                transitionSpec = {
                    (scaleIn(initialScale = 0.72f, animationSpec = EchoMotion.BouncyFloatSpring) + fadeIn(tween(140)))
                        .togetherWith(scaleOut(targetScale = 0.72f) + fadeOut(tween(100)))
                },
            ) { playing ->
                Icon(
                    painter = painterResource(if (playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = if (playing) "Pause" else "Play",
                    tint = EchoColors.White,
                    modifier = Modifier
                        .offset(x = if (playing) 0.dp else playIconOffsetX)
                        .size(playBoxSize),
                )
            }
        }
        Icon(
            painter = painterResource(R.drawable.ic_fast_forward),
            contentDescription = "Next",
            tint = EchoColors.White,
            modifier = Modifier
                .offset(x = nextNudgeDp.value.dp)
                .size(skipSize)
                .echoPressScale(0.86f) {
                    scope.launch {
                        nextNudgeDp.snapTo(6f)
                        nextNudgeDp.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(
                                dampingRatio = 0.72f,
                                stiffness = Spring.StiffnessMedium,
                            ),
                        )
                    }
                    onNextClick()
                },
        )
    }
}

@DrawableRes
fun volumeIconRes(volume: Float): Int = when {
    volume <= 0.001f -> R.drawable.ic_volume_muted
    volume <= 0.25f -> R.drawable.ic_volume_min
    volume <= 0.65f -> R.drawable.ic_volume
    else -> R.drawable.ic_volume_loud
}

/**
 * Bottom utility row inside MaximizedPlayer matching Figma `17:1280..1286`:
 * - Left: audio device icon (23dp)
 * - Center: 220x44dp r=66dp glass pill containing Lyrics, Repeat, Shuffle, Queue/Square toggle
 * - Right: dynamic volume icon opening the floating volume bar
 */
@Composable
fun PlayerBottomBar(
    liquidState: LiquidState,
    lyricsActive: Boolean,
    repeatActive: Boolean,
    shuffleActive: Boolean,
    queueActive: Boolean,
    volume: Float,
    shadersEnabled: Boolean,
    onAudioDeviceClick: () -> Unit,
    onLyricsClick: () -> Unit,
    onRepeatClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onQueueClick: () -> Unit,
    onVolumeClick: () -> Unit,
    modifier: Modifier = Modifier,
    repeatMode: RepeatMode = if (repeatActive) RepeatMode.ALL else RepeatMode.OFF,
    compact: Boolean = false,
    onVolumeAnchorPositioned: ((Offset) -> Unit)? = null,
) {
    val sideIconSize = if (compact) 20.dp else 24.dp
    val sideBoxSize = if (compact) 28.dp else 32.dp
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_audio_device),
            contentDescription = "Audio output device",
            tint = EchoColors.White,
            modifier = Modifier
                .size(sideIconSize)
                .echoPressScale(0.88f, onClick = onAudioDeviceClick),
        )

        Rectangle91HoldBar(
            liquidState = liquidState,
            lyricsActive = lyricsActive,
            repeatMode = repeatMode,
            shuffleActive = shuffleActive,
            queueActive = queueActive,
            shadersEnabled = shadersEnabled,
            compact = compact,
            onLyricsClick = onLyricsClick,
            onRepeatClick = onRepeatClick,
            onShuffleClick = onShuffleClick,
            onQueueClick = onQueueClick,
        )

        Box(
            modifier = Modifier
                .size(sideBoxSize)
                .onGloballyPositioned { coords ->
                    val pos = coords.positionInRoot()
                    onVolumeAnchorPositioned?.invoke(
                        Offset(pos.x + coords.size.width / 2f, pos.y),
                    )
                }
                .clip(CircleShape)
                .echoPressScale(0.88f, onClick = onVolumeClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(volumeIconRes(volume)),
                contentDescription = "Volume",
                tint = if (volume <= 0.001f) EchoColors.White.copy(alpha = 0.55f) else EchoColors.White,
                modifier = Modifier.size(sideIconSize),
            )
        }
    }
}

/**
 * 29dp circular glass pills matching Figma `lyric settings autohide` (`17:1347` & `17:1365`):
 * Left: Fullscreen / Exit Fullscreen.
 * Right: Karaoke Mic button opening [LyricOptionsModal].
 */
@Composable
fun LyricOptionsBar(
    liquidState: LiquidState,
    isFullscreen: Boolean,
    karaokeActive: Boolean,
    optionsOpen: Boolean,
    shadersEnabled: Boolean,
    onToggleFullscreen: () -> Unit,
    onToggleOptions: () -> Unit,
    showFullscreenButton: Boolean = true,
    onShareLyrics: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (showFullscreenButton) Arrangement.SpaceBetween else Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showFullscreenButton) {
            LyricCirclePill(
                liquidState = liquidState,
                active = isFullscreen,
                shadersEnabled = shadersEnabled,
                onClick = onToggleFullscreen,
            ) {
                Icon(
                    painter = painterResource(
                        if (isFullscreen) R.drawable.ic_fullscreen_exit else R.drawable.ic_fullscreen,
                    ),
                    contentDescription = if (isFullscreen) "Exit fullscreen" else "Fullscreen lyrics",
                    tint = EchoColors.White,
                    modifier = Modifier.size(19.dp),
                )
            }
        }

        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (onShareLyrics != null) {
                LyricCirclePill(
                    liquidState = liquidState,
                    active = false,
                    shadersEnabled = shadersEnabled,
                    onClick = onShareLyrics,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_ctx_share_lyrics),
                        contentDescription = "Share lyrics",
                        tint = EchoColors.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            LyricCirclePill(
                liquidState = liquidState,
                active = karaokeActive || optionsOpen,
                shadersEnabled = shadersEnabled,
                onClick = onToggleOptions,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_mic),
                    contentDescription = "Lyric options",
                    tint = if (karaokeActive) EchoColors.EchoPurple else EchoColors.White,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

/**
 * Floating glass Lyric Options modal matching Figma `Lyric Options` (`17:1456`):
 * houses Karaoke toggle + vocal level slider, Translate (ENG), Lyric Provider chooser,
 * and Karaoke Mode chooser when the user taps the Mic icon.
 */
@Composable
fun LyricOptionsModal(
    liquidState: LiquidState,
    translateActive: Boolean,
    lyricSourceLabel: String,
    ytmActive: Boolean,
    karaokeActive: Boolean,
    vocalLevel: Float,
    shadersEnabled: Boolean,
    onToggleKaraoke: () -> Unit,
    onVocalLevelChange: (Float) -> Unit,
    onToggleTranslate: () -> Unit,
    onSelectLyricSource: (String) -> Unit,
    onSelectKaraokeMode: (Boolean) -> Unit,
    onUserInteraction: () -> Unit,
    modifier: Modifier = Modifier,
    karaokeMethod: KaraokeMethod = if (ytmActive) KaraokeMethod.YTM_INSTRUMENTAL else KaraokeMethod.HARD_PHASE_CANCEL,
    onSelectKaraokeMethod: ((KaraokeMethod) -> Unit)? = null,
    lyricsOffsetMs: Long = 0L,
    onOffsetChange: ((Long) -> Unit)? = null,
    lyricsTheme: LyricsTheme = LyricsTheme.SPOTLIGHT,
    onSelectLyricsTheme: ((LyricsTheme) -> Unit)? = null,
    lyricsAttempts: List<LyricsSourceAttempt> = emptyList(),
    onSelectLyricsSourceEnum: ((LyricsSource) -> Unit)? = null,
    karaokeStatus: KaraokeRuntimeStatus = KaraokeRuntimeStatus.Off,
    isAiModelDownloaded: Boolean = false,
    onDownloadAiModel: (() -> Unit)? = null,
    onDismiss: (() -> Unit)? = null,
) {
    val groupShape = RoundedCornerShape(20.dp)
    val groupBg = Color(0xFF27262C)
    val hairline = Color.White.copy(alpha = 0.08f)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        // Header row with title + ProfileCloseButton
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Lyrics & Karaoke",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = EchoColors.White,
            )
            if (onDismiss != null) {
                ProfileCloseButton(onClick = onDismiss)
            }
        }
        Spacer(modifier = Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Group 1: Karaoke toggle + Vocal Level slider + Translate toggle
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(groupShape)
                    .background(groupBg)
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Karaoke Mode",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = EchoColors.White,
                    )
                    EchoLiquidToggle(
                        checked = karaokeActive,
                        onCheckedChange = {
                            onUserInteraction()
                            onToggleKaraoke()
                        },
                        shadersEnabled = shadersEnabled,
                    )
                }

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Vocal Level",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Normal,
                            fontSize = 12.sp,
                            color = EchoColors.TextSecondary,
                        )
                        Text(
                            text = "${(vocalLevel * 100f).roundToInt()}%",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.sp,
                            color = EchoColors.TextSecondary,
                        )
                    }
                    EchoLiquidSlider(
                        value = vocalLevel,
                        onValueChange = {
                            onUserInteraction()
                            onVocalLevelChange(it)
                        },
                        shadersEnabled = shadersEnabled,
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(0.5.dp)
                        .background(hairline),
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Translate / Romanize",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 14.sp,
                        color = EchoColors.White,
                    )
                    EchoLiquidToggle(
                        checked = translateActive,
                        onCheckedChange = {
                            onUserInteraction()
                            onToggleTranslate()
                        },
                        shadersEnabled = shadersEnabled,
                    )
                }
            }

            // Group 2: Karaoke Engine
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(groupShape)
                    .background(groupBg)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Karaoke Engine",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = EchoColors.TextSecondary,
                )
                listOf(
                    listOf(
                        KaraokeMethod.HARD_PHASE_CANCEL to "Mid-Side",
                        KaraokeMethod.SPECTRAL_CENTER to "Spectral",
                    ),
                    listOf(
                        KaraokeMethod.YTM_INSTRUMENTAL to "YTM Inst.",
                        KaraokeMethod.AI_STEM_SEPARATION to "AI Stem",
                    ),
                ).forEach { pair ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        pair.forEach { (method, label) ->
                            LyricOptionChip(
                                label = label,
                                selected = karaokeMethod == method,
                                onClick = {
                                    onUserInteraction()
                                    if (onSelectKaraokeMethod != null) {
                                        onSelectKaraokeMethod(method)
                                    } else {
                                        onSelectKaraokeMode(method == KaraokeMethod.YTM_INSTRUMENTAL)
                                    }
                                },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }

                val showAiDetail = karaokeMethod == KaraokeMethod.AI_STEM_SEPARATION ||
                    karaokeStatus is KaraokeRuntimeStatus.AiDownloadingModel ||
                    karaokeStatus is KaraokeRuntimeStatus.AiSeparating
                if (showAiDetail) {
                    val aiLabel = when (karaokeStatus) {
                        is KaraokeRuntimeStatus.AiDownloadingModel ->
                            "Downloading MDX-Net ${(karaokeStatus.progress * 100f).roundToInt()}%"
                        is KaraokeRuntimeStatus.AiSeparating ->
                            "Separating stems ${(karaokeStatus.progress * 100f).roundToInt()}% (${karaokeStatus.backend})"
                        is KaraokeRuntimeStatus.AiReady ->
                            "AI Stem active (${karaokeStatus.backend})"
                        KaraokeRuntimeStatus.AiModelMissing -> "AI model not downloaded (~70 MB)"
                        is KaraokeRuntimeStatus.Error -> karaokeStatus.message
                        else -> if (isAiModelDownloaded) "MDX-Net AI ready" else "MDX-Net ONNX required (~70 MB)"
                    }
                    Text(
                        text = aiLabel,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 11.sp,
                        color = EchoColors.TextSecondary,
                    )
                    val activeProg = when (karaokeStatus) {
                        is KaraokeRuntimeStatus.AiDownloadingModel -> karaokeStatus.progress
                        is KaraokeRuntimeStatus.AiSeparating -> karaokeStatus.progress
                        else -> null
                    }
                    if (activeProg != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(RoundedCornerShape(100.dp))
                                .background(Color.White.copy(alpha = 0.14f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(activeProg.coerceIn(0.02f, 1f))
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(Color(0xFFFB2C48)),
                            )
                        }
                    }
                    if (!isAiModelDownloaded &&
                        karaokeStatus !is KaraokeRuntimeStatus.AiDownloadingModel &&
                        onDownloadAiModel != null
                    ) {
                        LyricOptionChip(
                            label = "Download AI Model (~70 MB)",
                            selected = true,
                            onClick = {
                                onUserInteraction()
                                onDownloadAiModel()
                            },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }

            // Group 3: Lyric Provider & Sync Offset
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(groupShape)
                    .background(groupBg)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Lyric Provider",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = EchoColors.TextSecondary,
                )
                val providers = listOf(
                    LyricsSource.BETTER_LYRICS_UNISON to "UNISON",
                    LyricsSource.BETTER_LYRICS_API to "API",
                    LyricsSource.LRCLIB to "LRCLIB",
                    LyricsSource.NET_EASE to "NETEASE",
                    LyricsSource.YOU_TUBE_MUSIC to "YTM",
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    providers.forEach { (sourceEnum, shortLabel) ->
                        val status = lyricsAttempts.firstOrNull { it.source == sourceEnum }?.status
                        val dotColor = when (status) {
                            LyricsSourceAttemptStatus.Found -> Color(0xFF4ADE80)
                            is LyricsSourceAttemptStatus.Error -> Color(0xFFFF6B6B)
                            LyricsSourceAttemptStatus.NotFound -> EchoColors.White.copy(alpha = 0.35f)
                            else -> null
                        }
                        val isSelected = lyricSourceLabel.equals(shortLabel, ignoreCase = true) ||
                            lyricSourceLabel.equals(sourceEnum.name, ignoreCase = true)
                        LyricOptionChip(
                            label = shortLabel,
                            selected = isSelected,
                            statusDotColor = dotColor,
                            onClick = {
                                onUserInteraction()
                                onSelectLyricSource(shortLabel)
                                onSelectLyricsSourceEnum?.invoke(sourceEnum)
                            },
                        )
                    }
                }

                if (onOffsetChange != null) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(0.5.dp)
                            .background(hairline),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Sync Offset",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.Medium,
                            fontSize = 13.sp,
                            color = EchoColors.White,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            LyricOptionChip(
                                label = "-0.1s",
                                selected = false,
                                onClick = {
                                    onUserInteraction()
                                    onOffsetChange((lyricsOffsetMs - 100L).coerceIn(-5000L, 5000L))
                                },
                            )
                            LyricOptionChip(
                                label = String.format(Locale.US, "%+.1fs", lyricsOffsetMs / 1000f),
                                selected = lyricsOffsetMs != 0L,
                                onClick = {
                                    onUserInteraction()
                                    onOffsetChange(0L)
                                },
                            )
                            LyricOptionChip(
                                label = "+0.1s",
                                selected = false,
                                onClick = {
                                    onUserInteraction()
                                    onOffsetChange((lyricsOffsetMs + 100L).coerceIn(-5000L, 5000L))
                                },
                            )
                        }
                    }
                }
            }

            // Group 4: 7 Lyric Visual Themes
            if (onSelectLyricsTheme != null) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(groupShape)
                        .background(groupBg)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Lyric Theme",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = EchoColors.TextSecondary,
                    )
                    val themeItems = listOf(
                        LyricsTheme.DEFAULT to "Default",
                        LyricsTheme.HDR to "HDR",
                        LyricsTheme.SPOTLIGHT to "Spotlight",
                        LyricsTheme.MINIMAL to "Minimal",
                        LyricsTheme.APPLE_MUSIC to "Apple",
                        LyricsTheme.DYNAMIC_BACKGROUND to "Dynamic",
                        LyricsTheme.LUCID to "Lucid",
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        themeItems.forEach { (themeEnum, label) ->
                            LyricOptionChip(
                                label = label,
                                selected = lyricsTheme == themeEnum,
                                onClick = {
                                    onUserInteraction()
                                    onSelectLyricsTheme(themeEnum)
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LyricOptionChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    statusDotColor: Color? = null,
) {
    val bgTint by animateColorAsState(
        targetValue = if (selected) Color(0xFFFB2C48) else Color.White.copy(alpha = 0.08f),
        animationSpec = tween(durationMillis = 160),
        label = "lyricChipTint",
    )
    val chipShape = RoundedCornerShape(100.dp)
    Row(
        modifier = modifier
            .clip(chipShape)
            .background(bgTint)
            .border(
                width = 0.5.dp,
                color = if (selected) Color(0x66FFFFFF) else Color.White.copy(alpha = 0.12f),
                shape = chipShape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (statusDotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(statusDotColor),
            )
            Spacer(modifier = Modifier.width(6.dp))
        }
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = FontWeight.SemiBold,
            fontSize = 11.5.sp,
            color = EchoColors.White,
            maxLines = 1,
        )
    }
}

@Composable
private fun LyricVocalLevelSlider(
    liquidState: LiquidState,
    value: Float,
    enabled: Boolean,
    onValueChange: (Float) -> Unit,
    onUserInteraction: () -> Unit,
) {
    val clamped = value.coerceIn(0f, 1f)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    val currentOnInteraction by rememberUpdatedState(onUserInteraction)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(clamped) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val displayed = if (isDragging) dragFraction else clamped
    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 11.dp else 8.dp,
        animationSpec = EchoMotion.SpatialDpSpring,
        label = "lyricSliderTrackHeight",
    )
    val thumbProgress by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = EchoMotion.BouncyFloatSpring,
        label = "lyricSliderThumbProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isDragging) (1f + (dragVelocity / 18f).coerceAtMost(0.14f)) else 1f,
        animationSpec = EchoMotion.PressSpring,
        label = "lyricSliderStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(26.dp)
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val width = size.width.toFloat().coerceAtLeast(1f)
                    var lastX = down.position.x
                    val initial = (down.position.x / width).coerceIn(0f, 1f)
                    dragFraction = initial
                    dragVelocity = 0f
                    isDragging = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnInteraction()
                    currentOnValueChange(initial)

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                if (change != null && !change.isConsumed) change.consume()
                                break
                            }
                            val dx = (change.position.x - lastX) / density.density
                            lastX = change.position.x
                            dragVelocity = (dragVelocity * 0.65f) + (abs(dx) * 0.35f)
                            val frac = (change.position.x / width).coerceIn(0f, 1f)
                            dragFraction = frac
                            currentOnInteraction()
                            currentOnValueChange(frac)
                            if (change.positionChanged()) {
                                change.consume()
                            }
                        }
                    } finally {
                        isDragging = false
                        dragVelocity = 0f
                        currentOnInteraction()
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val cornerRadius = trackHeight / 2f
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(RoundedCornerShape(cornerRadius))
                .background(EchoColors.SeekbarTrack),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(displayed.coerceAtLeast(0.03f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(EchoColors.SeekbarFill),
            )
        }

        if (thumbProgress > 0.01f) {
            val thumbWidthPx = with(density) { 28.dp.roundToPx() }
            val thumbXPx = ((displayed * trackWidthPx).roundToInt() - thumbWidthPx / 2)
                .coerceIn(0, (trackWidthPx - thumbWidthPx).coerceAtLeast(0))
            val thumbShape = RoundedCornerShape(10.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(thumbXPx, 0) }
                    .width(28.dp)
                    .height(20.dp)
                    .graphicsLayer {
                        scaleX = (0.45f + 0.55f * thumbProgress) * stretchX
                        scaleY = (0.45f + 0.55f * thumbProgress) * stretchY
                        alpha = thumbProgress
                    }
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.NavIndicator,
                        shape = thumbShape,
                        enabled = enabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, thumbShape),
            )
        }
    }
}

private fun rect91SlotX(index: Int, compact: Boolean = false): Float {
    val step = if (compact) 44f else 53f
    return 4f + index * step
}

private fun rect91SlotForX(xDp: Float, compact: Boolean = false): Int {
    val step = if (compact) 44f else 53f
    return ((xDp - 4f) / step).toInt().coerceIn(0, 3)
}

private data class Rect91SlotSpec(
    val iconRes: Int,
    val contentDescription: String,
    val active: Boolean,
    val badgeText: String?,
)

@Composable
private fun Rectangle91HoldBar(
    liquidState: LiquidState,
    lyricsActive: Boolean,
    repeatMode: RepeatMode,
    shuffleActive: Boolean,
    queueActive: Boolean,
    shadersEnabled: Boolean,
    compact: Boolean = false,
    onLyricsClick: () -> Unit,
    onRepeatClick: () -> Unit,
    onShuffleClick: () -> Unit,
    onQueueClick: () -> Unit,
) {
    val barWidth = if (compact) 184.dp else 220.dp
    val barHeight = if (compact) 36.dp else 44.dp
    val lensWidthDp = if (compact) 44f else 53f
    val lensHeightDp = if (compact) 30f else 38f
    val maxLensXDp = if (compact) 136f else 163f
    val rectContentState = rememberLiquidState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val isInspection = LocalInspectionMode.current
    val indicatorCfg = LocalEchoGlassConfigs.current.forTarget(GlassTarget.NavIndicator)
    val lensShape = RoundedCornerShape(20.dp)

    val currentLyricsClick by rememberUpdatedState(onLyricsClick)
    val currentRepeatClick by rememberUpdatedState(onRepeatClick)
    val currentShuffleClick by rememberUpdatedState(onShuffleClick)
    val currentQueueClick by rememberUpdatedState(onQueueClick)

    val slots = listOf(
        Rect91SlotSpec(R.drawable.ic_lyrics, "Lyrics", lyricsActive, null),
        Rect91SlotSpec(
            R.drawable.ic_repeat,
            when (repeatMode) {
                RepeatMode.ONE -> "Repeat One"
                RepeatMode.ALL -> "Repeat All"
                RepeatMode.OFF -> "Repeat Off"
            },
            repeatMode != RepeatMode.OFF,
            if (repeatMode == RepeatMode.ONE) "1" else null,
        ),
        Rect91SlotSpec(R.drawable.ic_shuffle, "Shuffle", shuffleActive, null),
        Rect91SlotSpec(R.drawable.ic_playlist, "Up Next", queueActive, null),
    )

    var isLensActive by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(0) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    val lensOffsetXDp = remember(compact) { Animatable(rect91SlotX(0, compact)) }

    val lensProgress by animateFloatAsState(
        targetValue = if (isLensActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 460f),
        label = "rect91LensProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isLensActive) (1f + (dragVelocity / 28f).coerceAtMost(0.08f)) else 1f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f),
        label = "rect91StretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    Box(
        modifier = Modifier
            .width(barWidth)
            .height(barHeight)
            .pointerInput(density, compact) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downXDp = down.position.x / density
                    val downSlot = rect91SlotForX(downXDp, compact)
                    var lastXDp = downXDp
                    var activatedLens = false
                    var completed = false

                    val holdJob = scope.launch {
                        delay(90L)
                        activatedLens = true
                        hoveredIndex = downSlot
                        lensOffsetXDp.snapTo(rect91SlotX(downSlot, compact))
                        isLensActive = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                if (!change.isConsumed) change.consume()
                                completed = true
                                break
                            }
                            val xDp = change.position.x / density
                            val dx = xDp - lastXDp
                            lastXDp = xDp

                            if (!activatedLens && abs(xDp - downXDp) > 5f) {
                                holdJob.cancel()
                                activatedLens = true
                                hoveredIndex = rect91SlotForX(xDp, compact)
                                scope.launch { lensOffsetXDp.snapTo(rect91SlotX(hoveredIndex, compact)) }
                                isLensActive = true
                            }

                            if (activatedLens) {
                                val targetX = (xDp - lensWidthDp / 2f).coerceIn(4f, maxLensXDp)
                                dragVelocity = (dragVelocity * 0.65f) + (abs(dx) * 0.35f)
                                scope.launch { lensOffsetXDp.snapTo(targetX) }
                                val slot = rect91SlotForX(xDp, compact)
                                if (slot != hoveredIndex) {
                                    hoveredIndex = slot
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }

                            if (change.positionChanged()) {
                                change.consume()
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        dragVelocity = 0f
                        isLensActive = false
                    }

                    if (completed) {
                        val finalIndex = if (activatedLens) hoveredIndex else downSlot
                        when (finalIndex) {
                            0 -> currentLyricsClick()
                            1 -> currentRepeatClick()
                            2 -> currentShuffleClick()
                            3 -> currentQueueClick()
                        }
                    }
                }
            },
    ) {
        // LAYER 1: Source layer for rectContentState (Rectangle91 base + 4 button slots)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquefiable(rectContentState),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.Rectangle91,
                        shape = RoundedCornerShape(66.dp),
                        enabled = shadersEnabled,
                    ),
            )
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                slots.forEachIndexed { index, slot ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                alpha = if (index == hoveredIndex) {
                                    (1f - 0.9f * lensProgress).coerceIn(0.1f, 1f)
                                } else {
                                    1f
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Rectangle91SlotContent(
                            iconRes = slot.iconRes,
                            contentDescription = slot.contentDescription,
                            active = slot.active,
                            badgeText = slot.badgeText,
                            tint = EchoColors.White,
                            compact = compact,
                        )
                    }
                }
            }
        }

        // LAYER 2: Ephemeral enlarged Liquid Glass lens shown ONLY while holding/dragging
        if (lensProgress > 0.01f) {
            val lensModifier = if (!shadersEnabled || isInspection) {
                Modifier.staticGlass(
                    shape = lensShape,
                    tint = Color.White.copy(alpha = indicatorCfg.tintAlpha),
                )
            } else {
                Modifier.liquid(rectContentState) {
                    this.shape = lensShape
                    this.frost = indicatorCfg.frostDp.dp
                    this.refraction = indicatorCfg.refraction
                    this.curve = indicatorCfg.curve
                    this.edge = indicatorCfg.edge
                    this.dispersion = indicatorCfg.dispersion
                    this.saturation = indicatorCfg.saturation
                    this.contrast = indicatorCfg.contrast
                    this.tint = Color.White.copy(alpha = indicatorCfg.tintAlpha)
                }
            }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (lensOffsetXDp.value * density).roundToInt(),
                            y = (3f * density).roundToInt(),
                        )
                    }
                    .width(lensWidthDp.dp)
                    .height(lensHeightDp.dp)
                    .graphicsLayer {
                        scaleX = (0.85f + 0.35f * lensProgress) * stretchX
                        scaleY = (0.85f + 0.41f * lensProgress) * stretchY
                        alpha = lensProgress
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.fillMaxSize().then(lensModifier))
                Crossfade(
                    targetState = hoveredIndex.coerceIn(0, slots.lastIndex),
                    animationSpec = tween(durationMillis = 100),
                    label = "rect91LensIcon",
                ) { idx ->
                    val slot = slots[idx]
                    Rectangle91SlotContent(
                        iconRes = slot.iconRes,
                        contentDescription = slot.contentDescription,
                        active = slot.active,
                        badgeText = slot.badgeText,
                        tint = EchoColors.White,
                        compact = compact,
                    )
                }
            }
        }
    }
}

@Composable
private fun Rectangle91SlotContent(
    @DrawableRes iconRes: Int,
    contentDescription: String,
    active: Boolean,
    badgeText: String? = null,
    tint: Color = EchoColors.White,
    compact: Boolean = false,
) {
    val boxW = if (compact) 40.dp else 44.dp
    val boxH = if (compact) 30.dp else 38.dp
    val iconSize = if (compact) 20.dp else 24.dp
    val dotOffsetY = if (compact) 9.5.dp else 12.dp
    Box(
        modifier = Modifier.size(width = boxW, height = boxH),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier
                .offset(y = (-1.5).dp)
                .size(iconSize),
        )
        if (badgeText != null) {
            Text(
                text = badgeText,
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (compact) 8.sp else 9.sp,
                lineHeight = 10.sp,
                color = tint,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = if (compact) 2.dp else 3.dp, end = if (compact) 4.dp else 6.dp),
            )
        }
        AnimatedVisibility(
            visible = active,
            enter = scaleIn(EchoMotion.BouncyFloatSpring) + fadeIn(tween(120)),
            exit = scaleOut() + fadeOut(tween(90)),
            modifier = Modifier
                .align(Alignment.Center)
                .offset(y = dotOffsetY),
        ) {
            Box(
                modifier = Modifier
                    .size(3.dp)
                    .clip(CircleShape)
                    .background(tint),
            )
        }
    }
}

@Composable
private fun LyricCirclePill(
    liquidState: LiquidState,
    active: Boolean,
    shadersEnabled: Boolean,
    onClick: () -> Unit,
    content: @Composable () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .echoPressScale(0.88f, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .echoLiquid(
                    state = liquidState,
                    target = GlassTarget.ButtonBg,
                    shape = CircleShape,
                    enabled = shadersEnabled,
                )
                .border(1.dp, EchoColors.GlassBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            content()
        }
    }
}

/**
 * Landscape right-pane segmented switch (`Lyrics | Up Next`) rendered with Liquid Glass and an
 * ephemeral hold-to-magnify drag lens matching the bottom navbar / Rectangle 91 interaction.
 */
@Composable
fun LandscapePaneTabBar(
    liquidState: LiquidState,
    rightShowsQueue: Boolean,
    shadersEnabled: Boolean,
    onSelectLyrics: () -> Unit,
    onSelectQueue: () -> Unit,
    onInteractionChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val tabContentState = rememberLiquidState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val isInspection = LocalInspectionMode.current
    val indicatorCfg = LocalEchoGlassConfigs.current.forTarget(GlassTarget.NavIndicator)
    val outerShape = RoundedCornerShape(19.dp)
    val pillShape = RoundedCornerShape(15.dp)

    val currentSelectLyrics by rememberUpdatedState(onSelectLyrics)
    val currentSelectQueue by rememberUpdatedState(onSelectQueue)
    val currentInteractionChange by rememberUpdatedState(onInteractionChange)

    val labels = listOf("Lyrics", "Up Next")
    val activeSlot = if (rightShowsQueue) 1 else 0

    var isLensActive by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(activeSlot) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val activeSlideXDp = remember { Animatable(if (rightShowsQueue) 96f else 4f) }
    val lensOffsetXDp = remember { Animatable(if (rightShowsQueue) 96f else 4f) }

    LaunchedEffect(activeSlot, isLensActive) {
        if (!isLensActive) {
            activeSlideXDp.animateTo(
                targetValue = if (activeSlot == 0) 4f else 96f,
                animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
            )
        }
    }

    val lensProgress by animateFloatAsState(
        targetValue = if (isLensActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 460f),
        label = "landscapeTabLensProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isLensActive) (1f + (dragVelocity / 28f).coerceAtMost(0.08f)) else 1f,
        animationSpec = spring(dampingRatio = 0.92f, stiffness = 460f),
        label = "landscapeTabStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    Box(
        modifier = modifier
            .width(192.dp)
            .height(38.dp)
            .pointerInput(density) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downXDp = down.position.x / density
                    val downSlot = if (downXDp < 96f) 0 else 1
                    var lastXDp = downXDp
                    var activatedLens = false
                    var completed = false
                    currentInteractionChange(true)

                    val holdJob = scope.launch {
                        delay(90L)
                        activatedLens = true
                        hoveredIndex = downSlot
                        lensOffsetXDp.snapTo(if (downSlot == 0) 4f else 96f)
                        isLensActive = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                if (!change.isConsumed) change.consume()
                                completed = true
                                break
                            }
                            val xDp = change.position.x / density
                            val dx = xDp - lastXDp
                            lastXDp = xDp

                            if (!activatedLens && abs(xDp - downXDp) > 5f) {
                                holdJob.cancel()
                                activatedLens = true
                                hoveredIndex = if (xDp < 96f) 0 else 1
                                scope.launch {
                                    lensOffsetXDp.snapTo(if (hoveredIndex == 0) 4f else 96f)
                                }
                                isLensActive = true
                            }

                            if (activatedLens) {
                                val targetX = (xDp - 46f).coerceIn(4f, 96f)
                                dragVelocity = (dragVelocity * 0.65f) + (abs(dx) * 0.35f)
                                scope.launch { lensOffsetXDp.snapTo(targetX) }
                                val slot = if (xDp < 96f) 0 else 1
                                if (slot != hoveredIndex) {
                                    hoveredIndex = slot
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }

                            if (change.positionChanged()) {
                                change.consume()
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        dragVelocity = 0f
                        isLensActive = false
                        currentInteractionChange(false)
                    }

                    if (completed) {
                        val finalIndex = if (activatedLens) hoveredIndex else downSlot
                        if (finalIndex == 0) {
                            currentSelectLyrics()
                        } else {
                            currentSelectQueue()
                        }
                    }
                }
            },
    ) {
        // LAYER 1: Source layer for tabContentState (base glass pill + sliding indicator + labels)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquefiable(tabContentState),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.Rectangle91,
                        shape = outerShape,
                        enabled = shadersEnabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, outerShape),
            )

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (activeSlideXDp.value * density).roundToInt(),
                            y = (4f * density).roundToInt(),
                        )
                    }
                    .width(92.dp)
                    .height(30.dp)
                    .graphicsLayer {
                        alpha = (1f - lensProgress).coerceIn(0f, 1f)
                    }
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.NavIndicator,
                        shape = pillShape,
                        enabled = shadersEnabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, pillShape),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                labels.forEachIndexed { idx, label ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                alpha = if (idx == hoveredIndex) {
                                    (1f - 0.88f * lensProgress).coerceIn(0.12f, 1f)
                                } else {
                                    1f
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = EchoColors.White,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // LAYER 2: Enlarged magnified Liquid Glass lens shown while holding or dragging
        if (lensProgress > 0.01f) {
            val lensModifier = if (!shadersEnabled || isInspection) {
                Modifier.staticGlass(
                    shape = pillShape,
                    tint = Color.White.copy(alpha = indicatorCfg.tintAlpha),
                )
            } else {
                Modifier.liquid(tabContentState) {
                    this.shape = pillShape
                    this.frost = indicatorCfg.frostDp.dp
                    this.refraction = indicatorCfg.refraction
                    this.curve = indicatorCfg.curve
                    this.edge = indicatorCfg.edge
                    this.dispersion = indicatorCfg.dispersion
                    this.saturation = indicatorCfg.saturation
                    this.contrast = indicatorCfg.contrast
                    this.tint = Color.White.copy(alpha = indicatorCfg.tintAlpha)
                }
            }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (lensOffsetXDp.value * density).roundToInt(),
                            y = (4f * density).roundToInt(),
                        )
                    }
                    .width(92.dp)
                    .height(30.dp)
                    .graphicsLayer {
                        scaleX = (0.90f + 0.24f * lensProgress) * stretchX
                        scaleY = (0.90f + 0.30f * lensProgress) * stretchY
                        alpha = lensProgress
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.fillMaxSize().then(lensModifier))
                Crossfade(
                    targetState = hoveredIndex.coerceIn(0, 1),
                    animationSpec = tween(durationMillis = 100),
                    label = "landscapeTabLensLabel",
                ) { idx ->
                    Text(
                        text = labels[idx],
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp,
                        color = EchoColors.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
