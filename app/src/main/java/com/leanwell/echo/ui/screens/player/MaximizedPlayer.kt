package com.leanwell.echo.ui.screens.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.leanwell.echo.R
import com.leanwell.echo.data.FakeData
import com.leanwell.echo.model.LyricLine
import com.leanwell.echo.model.PlayerMode
import com.leanwell.echo.model.QueueEntry
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.components.EchoDraggableBottomSheet
import com.leanwell.echo.ui.components.EchoSeekBar
import com.leanwell.echo.ui.components.LandscapePaneTabBar
import com.leanwell.echo.ui.components.LockedTimestamp
import com.leanwell.echo.ui.components.LyricOptionsBar
import com.leanwell.echo.ui.components.LyricOptionsModal
import com.leanwell.echo.ui.components.MotionArtCover
import com.leanwell.echo.ui.components.PlayerBottomBar
import com.leanwell.echo.ui.components.TransportRow
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.motion.CoverTransitionStyle
import com.leanwell.echo.ui.motion.EchoMotion
import com.leanwell.echo.ui.motion.coverTransitionSpec
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.shader.EchoAmbientBackdrop
import com.leanwell.echo.ui.shader.EchoShaderEngine
import com.leanwell.echo.ui.shader.resolveSeekbarColor
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.EchoTheme
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.util.TimeFormat
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uniffi.echo_core.AmbientPaletteBridge
import uniffi.echo_core.KaraokeMethod
import uniffi.echo_core.KaraokeRuntimeStatus
import uniffi.echo_core.LoadStateStatus
import uniffi.echo_core.LyricsData
import uniffi.echo_core.LyricsSettings
import uniffi.echo_core.LyricsSource
import uniffi.echo_core.LyricsSourceAttempt
import uniffi.echo_core.LyricsTheme
import uniffi.echo_core.RepeatMode
import uniffi.echo_core.ShaderSettings
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Full-screen Maximized Player supporting all 4 Figma modes:
 * - [PlayerMode.FullAlbum] (`17:1260`)
 * - [PlayerMode.Square] (`17:1288`)
 * - [PlayerMode.Lyrics] (`17:1318`)
 * - [PlayerMode.FullscreenLyrics] (`17:1361`)
 *
 * Uses its own dedicated [playerState] so backdrop `liquefiable(playerState)` never shares state
 * with the parent `mainState`, and all `echoLiquid(playerState)` pills are siblings of the backdrop.
 */
@Composable
fun MaximizedPlayer(
    track: Track,
    mode: PlayerMode,
    playbackSource: String = "Search",
    trackChangeDirection: Int = 1,
    isPlaying: Boolean,
    isSaved: Boolean,
    positionMs: Long = 0L,
    positionMsProvider: (() -> Long)? = null,
    actualDurationMs: Long = 0L,
    isLandscape: Boolean = false,
    showRemainingTime: Boolean,
    repeatActive: Boolean,
    shuffleActive: Boolean,
    volume: Float,
    translateActive: Boolean,
    lyricSourceLabel: String,
    ytmActive: Boolean,
    karaokeActive: Boolean,
    karaokeVocalLevel: Float = 0.35f,
    shadersEnabled: Boolean,
    lyricsLines: List<LyricLine>,
    queue: List<QueueEntry>,
    autoPlayEnabled: Boolean,
    onMinimize: () -> Unit,
    onModeChange: (PlayerMode) -> Unit,
    onToggleQueue: () -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleCoverLayout: () -> Unit,
    onPlayQueueItem: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onShuffleQueue: () -> Unit,
    onClearQueue: () -> Unit,
    onToggleAutoPlay: () -> Unit,
    onRefillQueue: () -> Unit,
    onToggleSave: () -> Unit,
    onMoreClick: () -> Unit,
    onToggleRemainingTime: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onPrevClick: () -> Unit,
    onPlayPauseClick: () -> Unit,
    onNextClick: () -> Unit,
    onAudioDeviceClick: () -> Unit,
    onToggleRepeat: () -> Unit,
    onToggleShuffle: () -> Unit,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleTranslate: () -> Unit,
    onCycleLyricSource: () -> Unit,
    onSelectLyricSource: (String) -> Unit = {},
    onToggleYtm: () -> Unit,
    onSelectKaraokeMode: (Boolean) -> Unit = {},
    onToggleKaraoke: () -> Unit,
    onKaraokeVocalLevelChange: (Float) -> Unit = {},
    onSeekToMs: (Long) -> Unit,
    modifier: Modifier = Modifier,
    lyricsData: LyricsData? = null,
    lyricsStatus: LoadStateStatus? = null,
    lyricsOffsetMs: Long = 0L,
    lyricsTheme: LyricsTheme = LyricsTheme.SPOTLIGHT,
    lyricsAttempts: List<LyricsSourceAttempt> = emptyList(),
    karaokeMethod: KaraokeMethod = KaraokeMethod.HARD_PHASE_CANCEL,
    shaderSettings: ShaderSettings? = null,
    shaderEngine: EchoShaderEngine? = null,
    artworkPalette: AmbientPaletteBridge = AmbientPaletteBridge(0.68f, 0.48f, 0.16f, 0.80f, 0.45f, 0.14f),
    coverLuminance: Float = 0f,
    lyricsSettings: LyricsSettings? = null,
    audioLevel: Float = 0f,
    repeatMode: RepeatMode = if (repeatActive) RepeatMode.ALL else RepeatMode.OFF,
    motionArtPath: String? = null,
    karaokeStatus: KaraokeRuntimeStatus = KaraokeRuntimeStatus.Off,
    isAiModelDownloaded: Boolean = false,
    onSelectKaraokeMethod: ((KaraokeMethod) -> Unit)? = null,
    onOffsetChange: ((Long) -> Unit)? = null,
    onSelectLyricsTheme: ((LyricsTheme) -> Unit)? = null,
    onSelectLyricsSourceEnum: ((LyricsSource) -> Unit)? = null,
    onDownloadAiModel: (() -> Unit)? = null,
    portraitCoverTransition: CoverTransitionStyle = CoverTransitionStyle.CARD_SWAP,
    fullBleedCoverTransition: CoverTransitionStyle = CoverTransitionStyle.CROSSFADE,
    landscapeCoverTransition: CoverTransitionStyle = CoverTransitionStyle.SLIDE,
    onShareLyrics: ((Int, List<String>) -> Unit)? = null,
) {
    val layoutMetrics = com.leanwell.echo.ui.util.rememberEchoLayoutMetrics()
    val playerState = rememberLiquidState()
    var showVolumeBar by remember { mutableStateOf(false) }
    var showLyricOptionsModal by remember { mutableStateOf(false) }
    var fullscreenControlsVisible by remember { mutableStateOf(true) }
    var fullscreenInteractionNonce by remember { mutableIntStateOf(0) }
    var showResumeAutoScroll by remember { mutableStateOf(false) }
    var resumeAutoScrollNonce by remember { mutableIntStateOf(0) }
    var landscapeTabVisible by remember { mutableStateOf(true) }
    var landscapeTabNonce by remember { mutableIntStateOf(0) }
    var isHoldingLandscapeTab by remember { mutableStateOf(false) }
    var landscapeControlsVisible by remember { mutableStateOf(true) }
    var landscapeControlsNonce by remember { mutableIntStateOf(0) }
    var playerRootOffset by remember { mutableStateOf(Offset.Zero) }
    var playerRootSize by remember { mutableStateOf(IntSize.Zero) }
    var speakerAnchorRoot by remember { mutableStateOf<Offset?>(null) }

    val resolvedPosProvider: () -> Long = positionMsProvider ?: { positionMs }

    LaunchedEffect(isLandscape) {
        if (isLandscape) {
            landscapeControlsVisible = true
            landscapeControlsNonce++
        }
    }

    LaunchedEffect(isLandscape, landscapeControlsVisible, landscapeControlsNonce, showVolumeBar) {
        if (!isLandscape || !landscapeControlsVisible || showVolumeBar) {
            return@LaunchedEffect
        }
        delay(4000L)
        landscapeControlsVisible = false
    }

    LaunchedEffect(isLandscape, landscapeTabVisible, landscapeTabNonce, isHoldingLandscapeTab) {
        if (!isLandscape || !landscapeTabVisible || isHoldingLandscapeTab) {
            return@LaunchedEffect
        }
        delay(4000L)
        landscapeTabVisible = false
    }

    LaunchedEffect(mode) {
        if (mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics) {
            fullscreenControlsVisible = true
            fullscreenInteractionNonce = 0
        } else {
            fullscreenControlsVisible = true
            showLyricOptionsModal = false
            showResumeAutoScroll = false
        }
    }

    LaunchedEffect(mode, fullscreenControlsVisible, showLyricOptionsModal, fullscreenInteractionNonce, isLandscape) {
        val inLyrics = (mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics) ||
            (isLandscape && mode != PlayerMode.Queue)
        if (!inLyrics || !fullscreenControlsVisible || showLyricOptionsModal) {
            return@LaunchedEffect
        }
        delay(if (fullscreenInteractionNonce == 0) 1500L else 10_000L)
        fullscreenControlsVisible = false
    }
    val backdropBlurDp by animateDpAsState(
        targetValue = if (mode != PlayerMode.FullAlbum || isLandscape) 19.dp else 0.dp,
        animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
        label = "playerBackdropBlur",
    )
    val ambientActive = (mode != PlayerMode.FullAlbum || isLandscape) &&
        shadersEnabled &&
        (shaderSettings?.enabled ?: true)
    val durationMs = if (actualDurationMs > 1_500L) actualDurationMs else (track.durationSecs.coerceAtLeast(1) * 1000L)
    val coverRes = track.coverRes
    val coverKey = Triple(track.id, track.thumbnailUrl, coverRes)
    val dragOffsetY = remember { Animatable(0f) }
    var containerHeightPx by remember { mutableIntStateOf(1) }
    val dragScope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        dragOffsetY.snapTo(0f)
    }

    val handlePullDelta: (Float) -> Unit = { dragAmount ->
        dragScope.launch {
            val next = (dragOffsetY.value + dragAmount).coerceIn(0f, containerHeightPx.toFloat())
            dragOffsetY.snapTo(next)
        }
    }
    val handlePullRelease: (Float) -> Unit = { velocityY ->
        dragScope.launch {
            val h = containerHeightPx.toFloat().coerceAtLeast(1f)
            val shouldMinimize = dragOffsetY.value >= h * 0.5f ||
                (velocityY > 1100f && dragOffsetY.value > 24f)
            if (shouldMinimize) {
                dragOffsetY.animateTo(
                    targetValue = h,
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                )
                onMinimize()
            } else {
                dragOffsetY.animateTo(
                    targetValue = 0f,
                    animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                )
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged {
                containerHeightPx = it.height.coerceAtLeast(1)
                playerRootSize = it
            }
            .onGloballyPositioned { coords ->
                playerRootOffset = coords.positionInRoot()
            }
            .pointerInput(mode) {
                if (mode == PlayerMode.FullAlbum || mode == PlayerMode.Square) {
                    val tracker = VelocityTracker()
                    detectVerticalDragGestures(
                        onDragStart = { tracker.resetTracking() },
                        onVerticalDrag = { change, dragAmount ->
                            change.consume()
                            tracker.addPosition(change.uptimeMillis, change.position)
                            handlePullDelta(dragAmount)
                        },
                        onDragEnd = { handlePullRelease(tracker.calculateVelocity().y) },
                        onDragCancel = { handlePullRelease(0f) },
                    )
                }
            },
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val y = dragOffsetY.value.coerceAtLeast(0f)
                    translationY = y
                    val frac = (y / containerHeightPx.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)
                    shape = RoundedCornerShape((frac * 28f).dp)
                    clip = y > 1f
                }
                .background(EchoColors.Black),
        ) {
        // SOURCE LAYER for playerState (backdrop + album cover / lyrics)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquefiable(playerState),
        ) {
            if (!ambientActive) {
                AnimatedContent(
                    targetState = coverKey,
                    contentKey = { it.first },
                    transitionSpec = {
                        coverTransitionSpec(fullBleedCoverTransition, trackChangeDirection)
                    },
                    label = "playerCoverTransition",
                    modifier = Modifier.fillMaxSize(),
                ) { (keyTrackId, artUrl, artRes) ->
                    val activeMotionPath = if (mode == PlayerMode.FullAlbum && keyTrackId == track.id) {
                        motionArtPath
                    } else {
                        null
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        MotionArtCover(
                            url = artUrl,
                            fallbackRes = artRes,
                            motionFilePath = activeMotionPath,
                            isPlaying = isPlaying,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(
                                    if (backdropBlurDp > 0.5.dp) {
                                        Modifier.blur(backdropBlurDp)
                                    } else {
                                        Modifier
                                    },
                                ),
                        )

                        // Bottom fading shader blur over full-bleed artwork (fades out by ~40% height from bottom, top edge feathered only)
                        if (mode == PlayerMode.FullAlbum && !isLandscape && shadersEnabled) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clipToBounds()
                                    .graphicsLayer {
                                        compositingStrategy = CompositingStrategy.Offscreen
                                    }
                                    .drawWithContent {
                                        drawContent()
                                        drawRect(
                                            brush = Brush.verticalGradient(
                                                0.0f to Color.Transparent,
                                                0.52f to Color.Transparent,
                                                0.60f to Color(0x99000000),
                                                0.70f to Color.Black,
                                                1.0f to Color.Black,
                                            ),
                                            blendMode = BlendMode.DstIn,
                                        )
                                    },
                            ) {
                                val solidBlurMod = Modifier
                                    .fillMaxSize()
                                    .blur(radius = 28.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle)
                                if (shaderSettings?.fullBleedRotatingBlur == true) {
                                    EchoAmbientBackdrop(
                                        engine = shaderEngine,
                                        palette = artworkPalette,
                                        shaderSettings = shaderSettings,
                                        coverLuminance = coverLuminance,
                                        isExpanded = true,
                                        modifier = solidBlurMod,
                                    )
                                } else {
                                    EchoArtwork(
                                        url = artUrl,
                                        fallbackRes = artRes,
                                        highRes = true,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = solidBlurMod,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Album-art AGSL ambient backdrop inside liquefiable layer (for Square / Queue / Lyrics)
            if (ambientActive) {
                EchoAmbientBackdrop(
                    engine = shaderEngine,
                    palette = artworkPalette,
                    shaderSettings = shaderSettings,
                    coverLuminance = coverLuminance,
                    isExpanded = true,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            // Contrast scrim over backdrop so white text & controls stay legible
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        when {
                            mode == PlayerMode.FullAlbum -> Brush.verticalGradient(
                                0.0f to Color(0x0A000000),
                                0.52f to Color(0x18000000),
                                0.66f to Color(0x66000000),
                                0.85f to Color(0x99000000),
                                1.0f to Color(0xBA000000),
                            )
                            ambientActive -> Brush.verticalGradient(
                                0.0f to Color(0x14000000),
                                1.0f to Color(0x36000000),
                            )
                            else -> Brush.verticalGradient(
                                0.0f to Color(0x4D000000),
                                1.0f to Color(0x73000000),
                            )
                        },
                    ),
            )

            if (!isLandscape && mode == PlayerMode.FullAlbum) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .fillMaxHeight(0.55f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = onToggleCoverLayout,
                        ),
                )
            }

            if (!isLandscape) {
            AnimatedVisibility(
                visible = mode == PlayerMode.Square,
                enter = fadeIn(tween(220)) + scaleIn(
                    initialScale = 0.92f,
                    animationSpec = EchoMotion.SpatialFloatSpring,
                ),
                exit = fadeOut(tween(160)) + scaleOut(targetScale = 0.92f),
                modifier = Modifier.fillMaxSize(),
            ) {
                androidx.compose.foundation.layout.BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(
                            top = if (layoutMetrics.isTablet) 72.dp else 88.dp,
                            start = 24.dp,
                            end = 24.dp,
                            bottom = if (layoutMetrics.isTablet) 260.dp else 290.dp,
                        ),
                    contentAlignment = if (layoutMetrics.isTablet) Alignment.Center else Alignment.TopCenter,
                ) {
                    val maxCoverSide = minOf(maxWidth, maxHeight).coerceAtLeast(180.dp).let {
                        if (layoutMetrics.isTablet) it.coerceAtMost(480.dp) else it
                    }
                    AnimatedContent(
                        targetState = coverKey,
                        contentKey = { it.first },
                        transitionSpec = {
                            coverTransitionSpec(portraitCoverTransition, trackChangeDirection)
                        },
                        label = "squareCoverTransition",
                    ) { (keyTrackId, artUrl, artRes) ->
                        MotionArtCover(
                            url = artUrl,
                            fallbackRes = artRes,
                            motionFilePath = if (keyTrackId == track.id) motionArtPath else null,
                            isPlaying = isPlaying,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(maxCoverSide)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    onClick = onToggleCoverLayout,
                                ),
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = mode == PlayerMode.Queue,
                enter = fadeIn(tween(220)) +
                    slideInVertically(EchoMotion.SpatialIntOffsetSpring) { it / 10 } +
                    scaleIn(initialScale = 0.96f, animationSpec = EchoMotion.SpatialFloatSpring),
                exit = fadeOut(tween(150)) + slideOutVertically { it / 12 },
                modifier = Modifier.fillMaxSize(),
            ) {
                QueueView(
                    queue = queue,
                    playbackSource = playbackSource,
                    autoPlayEnabled = autoPlayEnabled,
                    onPlayQueueItem = onPlayQueueItem,
                    onMoveItem = onMoveQueueItem,
                    onRemoveItem = onRemoveQueueItem,
                    onShuffleQueue = onShuffleQueue,
                    onClearQueue = onClearQueue,
                    onToggleAutoPlay = onToggleAutoPlay,
                    onRefillQueue = onRefillQueue,
                    currentTrack = track,
                    isSaved = isSaved,
                    shuffleActive = shuffleActive,
                    repeatActive = repeatActive,
                    onToggleShuffle = onToggleShuffle,
                    onToggleRepeat = onToggleRepeat,
                    onToggleSave = onToggleSave,
                    onMoreClick = onMoreClick,
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = 34.dp, bottom = 330.dp),
                )
            }

            AnimatedVisibility(
                visible = mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics,
                enter = fadeIn(tween(240, easing = FastOutSlowInEasing)) +
                    slideInVertically(tween(260, easing = FastOutSlowInEasing)) { it / 28 },
                exit = fadeOut(tween(170, easing = FastOutSlowInEasing)),
                modifier = Modifier.fillMaxSize(),
            ) {
                val bottomReserved = if (mode == PlayerMode.FullscreenLyrics) 84.dp else 330.dp
                LyricsView(
                    lines = lyricsLines,
                    lyricsData = lyricsData,
                    lyricsStatus = lyricsStatus,
                    positionMsProvider = resolvedPosProvider,
                    offsetMs = lyricsOffsetMs,
                    theme = lyricsTheme,
                    showTranslation = translateActive,
                    showRomanization = translateActive,
                    isPlaying = isPlaying,
                    durationMs = durationMs,
                    lyricsSettings = lyricsSettings,
                    resumeAutoScrollNonce = resumeAutoScrollNonce,
                    onManualScrollStateChange = { showResumeAutoScroll = it },
                    onLineClick = { line -> onSeekToMs(line.startMs) },
                    onSeekToMs = onSeekToMs,
                    onLineLongPress = onShareLyrics,
                    onEmptySpaceTap = {
                        if (mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics) {
                            fullscreenControlsVisible = true
                            fullscreenInteractionNonce++
                        }
                    },
                    onUserScroll = {
                        if (mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics) {
                            fullscreenControlsVisible = true
                            fullscreenInteractionNonce++
                        }
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .padding(top = 24.dp, bottom = bottomReserved),
                )
            }
            }
        }

        // SIBLING CONTROLS LAYER (never inside liquefiable(playerState)!)
        if (isLandscape) {
            val rightShowsQueue = mode == PlayerMode.Queue
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp, vertical = 10.dp),
            ) {
                // LEFT PANE: Cover Art + Title/Artist always visible; Seekbar/Transport/Rect91 auto-hide
                Column(
                    modifier = Modifier
                        .weight(0.48f)
                        .fillMaxHeight()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                        ) {
                            landscapeControlsVisible = true
                            landscapeControlsNonce++
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        val coverSide = minOf(maxWidth, (maxHeight - 48.dp).coerceAtLeast(96.dp))
                            .coerceAtLeast(96.dp)
                        val headerWidth by animateDpAsState(
                            targetValue = if (landscapeControlsVisible) maxWidth else coverSide,
                            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing),
                            label = "landscapeHeaderWidth",
                        )
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            AnimatedContent(
                                targetState = coverKey,
                                contentKey = { it.first },
                                transitionSpec = {
                                    coverTransitionSpec(landscapeCoverTransition, trackChangeDirection)
                                },
                                label = "landscapeCoverTransition",
                            ) { (keyTrackId, artUrl, artRes) ->
                                MotionArtCover(
                                    url = artUrl,
                                    fallbackRes = artRes,
                                    motionFilePath = if (keyTrackId == track.id) motionArtPath else null,
                                    isPlaying = isPlaying,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .size(coverSide)
                                        .clip(RoundedCornerShape(14.dp))
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null,
                                        ) {
                                            if (landscapeControlsVisible) {
                                                showVolumeBar = false
                                                landscapeControlsVisible = false
                                            } else {
                                                landscapeControlsVisible = true
                                                landscapeControlsNonce++
                                            }
                                        },
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Box(modifier = Modifier.width(headerWidth)) {
                                PlayerTrackHeaderRow(
                                    liquidState = playerState,
                                    track = track,
                                    trackChangeDirection = trackChangeDirection,
                                    isSaved = isSaved,
                                    shadersEnabled = shadersEnabled,
                                    compact = true,
                                    showActionButtons = landscapeControlsVisible,
                                    onToggleSave = {
                                        landscapeControlsNonce++
                                        onToggleSave()
                                    },
                                    onMoreClick = {
                                        landscapeControlsNonce++
                                        onMoreClick()
                                    },
                                )
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = landscapeControlsVisible,
                        enter = fadeIn(tween(220, easing = FastOutSlowInEasing)) +
                            expandVertically(tween(260, easing = FastOutSlowInEasing)),
                        exit = fadeOut(tween(180, easing = FastOutSlowInEasing)) +
                            shrinkVertically(tween(240, easing = FastOutSlowInEasing)),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Spacer(modifier = Modifier.height(4.dp))
                            PlayerSeekSection(
                                liquidState = playerState,
                                durationMs = durationMs,
                                positionMsProvider = resolvedPosProvider,
                                showRemainingTime = showRemainingTime,
                                shadersEnabled = shadersEnabled,
                                shaderSettings = shaderSettings,
                                artworkPalette = artworkPalette,
                                compact = true,
                                onToggleRemainingTime = {
                                    landscapeControlsNonce++
                                    onToggleRemainingTime()
                                },
                                onSeekFraction = { frac ->
                                    landscapeControlsNonce++
                                    onSeekFraction(frac)
                                },
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            TransportRow(
                                isPlaying = isPlaying,
                                compact = true,
                                onPrevClick = {
                                    landscapeControlsNonce++
                                    onPrevClick()
                                },
                                onPlayPauseClick = {
                                    landscapeControlsNonce++
                                    onPlayPauseClick()
                                },
                                onNextClick = {
                                    landscapeControlsNonce++
                                    onNextClick()
                                },
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            PlayerBottomBar(
                                liquidState = playerState,
                                lyricsActive = !rightShowsQueue,
                                repeatActive = repeatActive,
                                repeatMode = repeatMode,
                                shuffleActive = shuffleActive,
                                queueActive = rightShowsQueue,
                                volume = volume,
                                shadersEnabled = shadersEnabled,
                                compact = true,
                                onAudioDeviceClick = {
                                    landscapeControlsNonce++
                                    onAudioDeviceClick()
                                },
                                onLyricsClick = {
                                    landscapeControlsNonce++
                                    if (rightShowsQueue) onToggleLyrics()
                                },
                                onRepeatClick = {
                                    landscapeControlsNonce++
                                    onToggleRepeat()
                                },
                                onShuffleClick = {
                                    landscapeControlsNonce++
                                    onToggleShuffle()
                                },
                                onQueueClick = {
                                    landscapeControlsNonce++
                                    if (!rightShowsQueue) onToggleQueue()
                                },
                                onVolumeClick = {
                                    landscapeControlsNonce++
                                    showVolumeBar = !showVolumeBar
                                },
                                onVolumeAnchorPositioned = { speakerAnchorRoot = it },
                            )
                        }
                    }
                }

                // RIGHT PANE: Auto-hiding Lyrics / Up Next switch + Fullscreen Lyrics or Queue
                Box(
                    modifier = Modifier
                        .weight(0.52f)
                        .fillMaxHeight()
                        .padding(start = 24.dp),
                ) {
                    androidx.compose.animation.AnimatedVisibility(
                        visible = landscapeTabVisible,
                        enter = fadeIn(tween(180)) + slideInVertically(tween(200)) { -it / 2 },
                        exit = fadeOut(tween(140)) + slideOutVertically(tween(160)) { -it / 2 },
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .zIndex(2f),
                    ) {
                        LandscapePaneTabBar(
                            liquidState = playerState,
                            rightShowsQueue = rightShowsQueue,
                            shadersEnabled = shadersEnabled,
                            onSelectLyrics = {
                                landscapeTabNonce++
                                if (rightShowsQueue) onToggleLyrics()
                            },
                            onSelectQueue = {
                                landscapeTabNonce++
                                if (!rightShowsQueue) onToggleQueue()
                            },
                            onInteractionChange = { holding ->
                                isHoldingLandscapeTab = holding
                                if (holding) landscapeTabNonce++
                            },
                        )
                    }

                    if (!landscapeTabVisible) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .fillMaxWidth()
                                .height(56.dp)
                                .zIndex(2f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                ) {
                                    landscapeTabVisible = true
                                    landscapeTabNonce++
                                },
                        )
                    }

                    if (rightShowsQueue) {
                        QueueView(
                            queue = queue,
                            playbackSource = playbackSource,
                            autoPlayEnabled = autoPlayEnabled,
                            onPlayQueueItem = onPlayQueueItem,
                            onMoveItem = onMoveQueueItem,
                            onRemoveItem = onRemoveQueueItem,
                            onShuffleQueue = onShuffleQueue,
                            onClearQueue = onClearQueue,
                            onToggleAutoPlay = onToggleAutoPlay,
                            onRefillQueue = onRefillQueue,
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp),
                        )
                    } else {
                        LyricsView(
                            lines = lyricsLines,
                            lyricsData = lyricsData,
                            lyricsStatus = lyricsStatus,
                            positionMsProvider = resolvedPosProvider,
                            offsetMs = lyricsOffsetMs,
                            theme = lyricsTheme,
                            showTranslation = translateActive,
                            showRomanization = translateActive,
                            isPlaying = isPlaying,
                            durationMs = durationMs,
                            lyricsSettings = lyricsSettings,
                            resumeAutoScrollNonce = resumeAutoScrollNonce,
                            onManualScrollStateChange = { showResumeAutoScroll = it },
                            onLineClick = { line -> onSeekToMs(line.startMs) },
                            onSeekToMs = onSeekToMs,
                            onLineLongPress = onShareLyrics,
                            onEmptySpaceTap = {
                                fullscreenControlsVisible = true
                                fullscreenInteractionNonce++
                                landscapeTabVisible = true
                                landscapeTabNonce++
                            },
                            onUserScroll = {
                                fullscreenControlsVisible = true
                                fullscreenInteractionNonce++
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = 8.dp),
                        )

                        androidx.compose.animation.AnimatedVisibility(
                            visible = showResumeAutoScroll,
                            enter = fadeIn(tween(180)),
                            exit = fadeOut(tween(180)),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .zIndex(2f)
                                .padding(bottom = 8.dp),
                        ) {
                            Box(
                                modifier = Modifier
                                    .echoLiquid(
                                        state = playerState,
                                        target = GlassTarget.ButtonBg,
                                        shape = RoundedCornerShape(18.dp),
                                        enabled = shadersEnabled,
                                    )
                                    .border(1.dp, EchoColors.GlassBorder, RoundedCornerShape(18.dp))
                                    .echoPressScale(0.92f) {
                                        resumeAutoScrollNonce++
                                        showResumeAutoScroll = false
                                    }
                                    .padding(horizontal = 16.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    text = "Resume auto-scroll",
                                    style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
                                    color = EchoColors.White,
                                )
                            }
                        }

                        androidx.compose.animation.AnimatedVisibility(
                            visible = fullscreenControlsVisible,
                            enter = fadeIn(tween(200)),
                            exit = fadeOut(tween(140)),
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .zIndex(2f)
                                .padding(bottom = 6.dp),
                        ) {
                            LyricOptionsBar(
                                liquidState = playerState,
                                isFullscreen = false,
                                karaokeActive = karaokeActive,
                                optionsOpen = showLyricOptionsModal,
                                shadersEnabled = shadersEnabled,
                                showFullscreenButton = false,
                                onToggleFullscreen = {},
                                onShareLyrics = onShareLyrics?.let { cb ->
                                    {
                                        val allLines = lyricsData?.lines?.map { it.text }
                                            ?.takeIf { it.isNotEmpty() }
                                            ?: lyricsLines.map { l -> l.syllables.joinToString(" ") { it.primary } }
                                        if (allLines.isNotEmpty()) {
                                            val curPos = resolvedPosProvider()
                                            val activeIdx = lyricsData?.lines?.indexOfLast { it.startMs.toLong() <= curPos }?.coerceAtLeast(0)
                                                ?: lyricsLines.indexOfFirst { it.isActive }.coerceAtLeast(0)
                                            cb(activeIdx, allLines)
                                        }
                                    }
                                },
                                onToggleOptions = {
                                    showLyricOptionsModal = !showLyricOptionsModal
                                    fullscreenInteractionNonce++
                                },
                            )
                        }

                        if (!fullscreenControlsVisible) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .width(120.dp)
                                    .height(80.dp)
                                    .zIndex(2f)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null,
                                    ) {
                                        fullscreenControlsVisible = true
                                        fullscreenInteractionNonce++
                                    },
                            )
                        }
                    }
                }
            }
        } else {
        if (mode != PlayerMode.FullscreenLyrics) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 4.dp, bottom = 10.dp, start = 40.dp, end = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .width(68.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(EchoColors.SeekbarTrack),
                )
                if (mode == PlayerMode.Square) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Playing from $playbackSource",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Normal,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        color = EchoColors.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 32.dp, vertical = 20.dp),
        ) {
            AnimatedVisibility(
                visible = (mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics) &&
                    fullscreenControlsVisible,
                enter = fadeIn(tween(200, easing = FastOutSlowInEasing)) +
                    expandVertically(tween(220, easing = FastOutSlowInEasing)),
                exit = fadeOut(tween(140)) + shrinkVertically(tween(160, easing = FastOutSlowInEasing)),
            ) {
                Column {
                    LyricOptionsBar(
                        liquidState = playerState,
                        isFullscreen = mode == PlayerMode.FullscreenLyrics,
                        karaokeActive = karaokeActive,
                        optionsOpen = showLyricOptionsModal,
                        shadersEnabled = shadersEnabled,
                        onToggleFullscreen = {
                            showLyricOptionsModal = false
                            onModeChange(
                                if (mode == PlayerMode.FullscreenLyrics) {
                                    PlayerMode.Lyrics
                                } else {
                                    PlayerMode.FullscreenLyrics
                                },
                            )
                        },
                        onShareLyrics = onShareLyrics?.let { cb ->
                            {
                                val allLines = lyricsData?.lines?.map { it.text }
                                    ?.takeIf { it.isNotEmpty() }
                                    ?: lyricsLines.map { l -> l.syllables.joinToString(" ") { it.primary } }
                                if (allLines.isNotEmpty()) {
                                    val curPos = resolvedPosProvider()
                                    val activeIdx = lyricsData?.lines?.indexOfLast { it.startMs.toLong() <= curPos }?.coerceAtLeast(0)
                                        ?: lyricsLines.indexOfFirst { it.isActive }.coerceAtLeast(0)
                                    cb(activeIdx, allLines)
                                }
                            }
                        },
                        onToggleOptions = {
                            showLyricOptionsModal = !showLyricOptionsModal
                            fullscreenInteractionNonce++
                        },
                    )
                    if (mode == PlayerMode.Lyrics) {
                        Spacer(modifier = Modifier.height(18.dp))
                    }
                }
            }

            if (mode != PlayerMode.FullscreenLyrics) {
                PlayerTrackHeaderRow(
                    liquidState = playerState,
                    track = track,
                    trackChangeDirection = trackChangeDirection,
                    isSaved = isSaved,
                    shadersEnabled = shadersEnabled,
                    onToggleSave = onToggleSave,
                    onMoreClick = onMoreClick,
                )

                Spacer(modifier = Modifier.height(14.dp))

                PlayerSeekSection(
                    liquidState = playerState,
                    durationMs = durationMs,
                    positionMsProvider = resolvedPosProvider,
                    showRemainingTime = showRemainingTime,
                    shadersEnabled = shadersEnabled,
                    shaderSettings = shaderSettings,
                    artworkPalette = artworkPalette,
                    onToggleRemainingTime = onToggleRemainingTime,
                    onSeekFraction = onSeekFraction,
                )

                Spacer(modifier = Modifier.height(12.dp))

                TransportRow(
                    isPlaying = isPlaying,
                    onPrevClick = onPrevClick,
                    onPlayPauseClick = onPlayPauseClick,
                    onNextClick = onNextClick,
                )

                Spacer(modifier = Modifier.height(36.dp))

                PlayerBottomBar(
                    liquidState = playerState,
                    lyricsActive = mode == PlayerMode.Lyrics,
                    repeatActive = repeatActive,
                    repeatMode = repeatMode,
                    shuffleActive = shuffleActive,
                    queueActive = mode == PlayerMode.Queue,
                    volume = volume,
                    shadersEnabled = shadersEnabled,
                    onAudioDeviceClick = onAudioDeviceClick,
                    onLyricsClick = onToggleLyrics,
                    onRepeatClick = onToggleRepeat,
                    onShuffleClick = onToggleShuffle,
                    onQueueClick = onToggleQueue,
                    onVolumeClick = { showVolumeBar = !showVolumeBar },
                    onVolumeAnchorPositioned = { speakerAnchorRoot = it },
                )
            }
        }
        }

        if (showVolumeBar && mode != PlayerMode.FullscreenLyrics) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { showVolumeBar = false },
                    ),
            )
        }

        val densityVol = LocalDensity.current
        val volModifier = speakerAnchorRoot?.takeIf { playerRootSize.width > 0 && playerRootSize.height > 0 }?.let { anchor ->
            val pillWidthPx = with(densityVol) { 58.dp.roundToPx() }
            val pillHeightPx = with(densityVol) { 186.dp.roundToPx() }
            val gapPx = with(densityVol) { 10.dp.roundToPx() }
            val marginPx = with(densityVol) { 12.dp.roundToPx() }
            val relX = (anchor.x - playerRootOffset.x).roundToInt()
            val relY = (anchor.y - playerRootOffset.y).roundToInt()
            val maxX = (playerRootSize.width - pillWidthPx - marginPx).coerceAtLeast(marginPx)
            val maxY = (playerRootSize.height - pillHeightPx - marginPx).coerceAtLeast(marginPx)
            val targetX = (relX - pillWidthPx / 2).coerceIn(marginPx, maxX)
            val targetY = (relY - pillHeightPx - gapPx).coerceIn(marginPx, maxY)
            Modifier
                .align(Alignment.TopStart)
                .offset { IntOffset(targetX, targetY) }
        } ?: Modifier
            .align(Alignment.BottomEnd)
            .navigationBarsPadding()
            .padding(end = 22.dp, bottom = 78.dp)

        AnimatedVisibility(
            visible = showVolumeBar && mode != PlayerMode.FullscreenLyrics,
            enter = fadeIn(tween(150)) +
                scaleIn(
                    initialScale = 0.65f,
                    transformOrigin = TransformOrigin(0.5f, 1f),
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                ) +
                slideInVertically(
                    animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                ) { it / 4 },
            exit = fadeOut(tween(120)) +
                scaleOut(
                    targetScale = 0.72f,
                    transformOrigin = TransformOrigin(0.5f, 1f),
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                ) +
                slideOutVertically(
                    animationSpec = tween(durationMillis = 150, easing = FastOutSlowInEasing),
                ) { it / 5 },
            modifier = volModifier,
        ) {
            val pillShape = RoundedCornerShape(29.dp)
            val density = LocalDensity.current
            val haptic = LocalHapticFeedback.current
            val currentOnVolumeChange by rememberUpdatedState(onVolumeChange)

            var trackHeightPx by remember { mutableIntStateOf(1) }
            var isDraggingVolume by remember { mutableStateOf(false) }
            var dragVolume by remember { mutableFloatStateOf(volume.coerceIn(0f, 1f)) }
            var dragVelocity by remember { mutableFloatStateOf(0f) }

            val animatedVolume by animateFloatAsState(
                targetValue = volume.coerceIn(0f, 1f),
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 500f),
                label = "volumeFill",
            )
            val displayedVolume = if (isDraggingVolume) dragVolume else animatedVolume
            val trackWidth by animateDpAsState(
                targetValue = if (isDraggingVolume) 15.dp else 12.dp,
                animationSpec = EchoMotion.SpatialDpSpring,
                label = "volumeTrackWidth",
            )
            val thumbProgress by animateFloatAsState(
                targetValue = if (isDraggingVolume) 1f else 0f,
                animationSpec = EchoMotion.BouncyFloatSpring,
                label = "volumeThumbProgress",
            )
            val stretchY by animateFloatAsState(
                targetValue = if (isDraggingVolume) (1f + (dragVelocity / 22f).coerceAtMost(0.12f)) else 1f,
                animationSpec = EchoMotion.PressSpring,
                label = "volumeStretchY",
            )
            val stretchX = 1f / sqrt(stretchY)

            Column(
                modifier = Modifier
                    .width(58.dp)
                    .height(186.dp)
                    .echoLiquid(
                        state = playerState,
                        target = GlassTarget.Popup,
                        shape = pillShape,
                        enabled = shadersEnabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, pillShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    )
                    .padding(vertical = 12.dp, horizontal = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .width(36.dp)
                        .onSizeChanged { trackHeightPx = it.height.coerceAtLeast(1) }
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                val down = awaitFirstDown(requireUnconsumed = false)
                                val height = size.height.toFloat().coerceAtLeast(1f)
                                var lastY = down.position.y
                                val initial = (1f - down.position.y / height).coerceIn(0f, 1f)
                                dragVolume = initial
                                dragVelocity = 0f
                                isDraggingVolume = true
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                currentOnVolumeChange(initial)

                                try {
                                    while (true) {
                                        val event = awaitPointerEvent()
                                        val change = event.changes.firstOrNull { it.id == down.id }
                                            ?: event.changes.firstOrNull()
                                        if (change == null || !change.pressed) {
                                            if (change != null && !change.isConsumed) change.consume()
                                            break
                                        }
                                        val dy = (change.position.y - lastY) / density.density
                                        lastY = change.position.y
                                        dragVelocity = (dragVelocity * 0.65f) + (abs(dy) * 0.35f)
                                        val fraction = (1f - change.position.y / height).coerceIn(0f, 1f)
                                        dragVolume = fraction
                                        currentOnVolumeChange(fraction)
                                        if (change.positionChanged()) {
                                            change.consume()
                                        }
                                    }
                                } finally {
                                    isDraggingVolume = false
                                    dragVelocity = 0f
                                }
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    val cornerRadius = trackWidth / 2f
                    Box(
                        modifier = Modifier
                            .width(trackWidth)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(cornerRadius))
                            .background(EchoColors.SeekbarTrack),
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(displayedVolume.coerceAtLeast(0.02f))
                                .clip(RoundedCornerShape(cornerRadius))
                                .background(EchoColors.SeekbarFill),
                        )
                    }

                    if (thumbProgress > 0.01f) {
                        val thumbHeightPx = with(density) { 34.dp.roundToPx() }
                        val centerYPx = ((1f - displayedVolume) * trackHeightPx).roundToInt()
                        val thumbYPx = (centerYPx - thumbHeightPx / 2)
                            .coerceIn(0, (trackHeightPx - thumbHeightPx).coerceAtLeast(0))
                        val thumbShape = RoundedCornerShape(13.dp)

                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .offset { IntOffset(0, thumbYPx) }
                                .width(26.dp)
                                .height(34.dp)
                                .graphicsLayer {
                                    scaleX = (0.45f + 0.55f * thumbProgress) * stretchX
                                    scaleY = (0.45f + 0.55f * thumbProgress) * stretchY
                                    alpha = thumbProgress
                                }
                                .echoLiquid(
                                    state = playerState,
                                    target = GlassTarget.NavIndicator,
                                    shape = thumbShape,
                                    enabled = shadersEnabled,
                                )
                                .border(1.dp, EchoColors.GlassBorder, thumbShape),
                        )
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "${(displayedVolume * 100f).roundToInt()}%",
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp,
                    maxLines = 1,
                    color = if (displayedVolume <= 0.001f) EchoColors.White.copy(alpha = 0.55f) else EchoColors.White,
                    modifier = Modifier.clickable(onClick = onToggleMute),
                )
            }
        }

        val showLyricModal = showLyricOptionsModal &&
            ((isLandscape && mode != PlayerMode.Queue) ||
                mode == PlayerMode.Lyrics ||
                mode == PlayerMode.FullscreenLyrics)

        if (showLyricModal) {
            EchoDraggableBottomSheet(
                onDismiss = {
                    showLyricOptionsModal = false
                    fullscreenInteractionNonce++
                },
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(30f),
            ) {
                LyricOptionsModal(
                    liquidState = playerState,
                    translateActive = translateActive,
                    lyricSourceLabel = lyricSourceLabel,
                    ytmActive = ytmActive,
                    karaokeActive = karaokeActive,
                    vocalLevel = karaokeVocalLevel,
                    shadersEnabled = shadersEnabled,
                    onToggleKaraoke = onToggleKaraoke,
                    onVocalLevelChange = onKaraokeVocalLevelChange,
                    onToggleTranslate = onToggleTranslate,
                    onSelectLyricSource = onSelectLyricSource,
                    onSelectKaraokeMode = onSelectKaraokeMode,
                    onUserInteraction = { fullscreenInteractionNonce++ },
                    karaokeMethod = karaokeMethod,
                    onSelectKaraokeMethod = onSelectKaraokeMethod,
                    lyricsOffsetMs = lyricsOffsetMs,
                    onOffsetChange = onOffsetChange,
                    lyricsTheme = lyricsTheme,
                    onSelectLyricsTheme = onSelectLyricsTheme,
                    lyricsAttempts = lyricsAttempts,
                    onSelectLyricsSourceEnum = onSelectLyricsSourceEnum,
                    karaokeStatus = karaokeStatus,
                    isAiModelDownloaded = isAiModelDownloaded,
                    onDownloadAiModel = onDownloadAiModel,
                    onDismiss = {
                        showLyricOptionsModal = false
                        fullscreenInteractionNonce++
                    },
                )
            }
        }

        AnimatedVisibility(
            visible = !isLandscape && showResumeAutoScroll &&
                (mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = if (mode == PlayerMode.FullscreenLyrics) 70.dp else 334.dp),
        ) {
            Box(
                modifier = Modifier
                    .echoLiquid(
                        state = playerState,
                        target = GlassTarget.ButtonBg,
                        shape = RoundedCornerShape(18.dp),
                        enabled = shadersEnabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, RoundedCornerShape(18.dp))
                    .echoPressScale(0.92f) {
                        resumeAutoScrollNonce++
                        showResumeAutoScroll = false
                    }
                    .padding(horizontal = 16.dp, vertical = 7.dp),
            ) {
                Text(
                    text = "Resume auto-scroll",
                    style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
                    color = EchoColors.White,
                )
            }
        }

        if (!isLandscape &&
            (mode == PlayerMode.Lyrics || mode == PlayerMode.FullscreenLyrics) &&
            !fullscreenControlsVisible
        ) {
            val revealBottomPadding = if (mode == PlayerMode.FullscreenLyrics) 8.dp else 280.dp
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .navigationBarsPadding()
                    .padding(start = 16.dp, bottom = revealBottomPadding)
                    .width(120.dp)
                    .height(80.dp)
                    .zIndex(2f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        fullscreenControlsVisible = true
                        fullscreenInteractionNonce++
                    },
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .navigationBarsPadding()
                    .padding(end = 16.dp, bottom = revealBottomPadding)
                    .width(120.dp)
                    .height(80.dp)
                    .zIndex(2f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) {
                        fullscreenControlsVisible = true
                        fullscreenInteractionNonce++
                    },
            )
        }
        }

        // Top-left Back/Minimize button for Landscape & Fullscreen Lyrics, synced with playback controls visibility.
        AnimatedVisibility(
            visible = (isLandscape && landscapeControlsVisible) ||
                (!isLandscape && mode == PlayerMode.FullscreenLyrics && fullscreenControlsVisible),
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(150)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .statusBarsPadding()
                .padding(start = 18.dp, top = 14.dp)
                .zIndex(5f),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .echoLiquid(
                        state = playerState,
                        target = GlassTarget.ButtonBg,
                        shape = CircleShape,
                        enabled = shadersEnabled,
                    )
                    .border(0.75.dp, EchoColors.GlassBorder, CircleShape)
                    .echoPressScale(0.92f) {
                        if (mode == PlayerMode.FullscreenLyrics && !isLandscape) {
                            onModeChange(PlayerMode.Lyrics)
                        } else {
                            onMinimize()
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_left),
                    contentDescription = "Back",
                    tint = EchoColors.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Non-translated top pullbar gesture strip (follows finger smoothly without translation feedback)
        if (!isLandscape && mode != PlayerMode.FullscreenLyrics) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .width(180.dp)
                    .height(44.dp)
                    .pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                handlePullDelta(dragAmount)
                            },
                            onDragEnd = { handlePullRelease(tracker.calculateVelocity().y) },
                            onDragCancel = { handlePullRelease(0f) },
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onMinimize,
                    ),
            )
        }
    }
}

@Composable
private fun PlayerTrackHeaderRow(
    liquidState: io.github.fletchmckee.liquid.LiquidState,
    track: Track,
    trackChangeDirection: Int,
    isSaved: Boolean,
    shadersEnabled: Boolean,
    compact: Boolean = false,
    showActionButtons: Boolean = true,
    onToggleSave: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val titleStyle = if (compact) {
        EchoTextStyles.PlayerTitle.copy(fontSize = 17.sp, lineHeight = 20.sp)
    } else {
        EchoTextStyles.PlayerTitle
    }
    val artistStyle = if (compact) {
        EchoTextStyles.PlayerArtist.copy(fontSize = 13.sp, lineHeight = 16.sp)
    } else {
        EchoTextStyles.PlayerArtist
    }
    val btnSize = if (compact) 25.dp else 29.dp
    val saveIconSize = if (compact) 12.dp else 14.dp
    val moreIconSize = if (compact) 14.dp else 16.dp
    val spacerGap = if (compact) 8.dp else 10.dp

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AnimatedContent(
            targetState = track,
            contentKey = { it.id },
            modifier = Modifier.weight(1f),
            label = "playerTrackMeta",
            transitionSpec = {
                (slideInHorizontally(tween(240, easing = FastOutSlowInEasing)) {
                    (trackChangeDirection * it) / 4
                } + fadeIn(tween(220)))
                    .togetherWith(
                        slideOutHorizontally(tween(180, easing = FastOutSlowInEasing)) {
                            (-trackChangeDirection * it) / 4
                        } + fadeOut(tween(140)),
                    )
            },
        ) { current ->
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = current.title,
                        style = titleStyle,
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
                        com.leanwell.echo.ui.components.ExplicitBadgeIcon(
                            tint = EchoColors.White.copy(alpha = 0.72f),
                            sizeDp = 16,
                        )
                    }
                }
                Text(
                    text = current.artist,
                    style = artistStyle,
                    maxLines = 1,
                    modifier = Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = 1200,
                        velocity = 30.dp,
                    ),
                )
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = showActionButtons,
            enter = fadeIn(tween(200)) + expandHorizontally(tween(220, easing = FastOutSlowInEasing)),
            exit = fadeOut(tween(160)) + shrinkHorizontally(tween(200, easing = FastOutSlowInEasing)),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(modifier = Modifier.width(if (compact) 8.dp else 12.dp))
                Box(
                    modifier = Modifier
                        .size(btnSize)
                        .echoLiquid(
                            state = liquidState,
                            target = GlassTarget.ButtonBg,
                            shape = CircleShape,
                            enabled = shadersEnabled,
                        )
                        .border(1.dp, EchoColors.GlassBorder, CircleShape)
                        .echoPressScale(0.88f, onClick = onToggleSave),
                    contentAlignment = Alignment.Center,
                ) {
                    AnimatedContent(
                        targetState = isSaved,
                        label = "playerSaveIcon",
                        transitionSpec = {
                            (scaleIn(
                                initialScale = 0.75f,
                                animationSpec = EchoMotion.BouncyFloatSpring,
                            ) + fadeIn(tween(140)))
                                .togetherWith(scaleOut(targetScale = 0.75f) + fadeOut(tween(100)))
                        },
                    ) { saved ->
                        Icon(
                            painter = painterResource(
                                if (saved) R.drawable.ic_star_filled else R.drawable.ic_star_outline,
                            ),
                            contentDescription = if (saved) "Saved" else "Save",
                            tint = EchoColors.White,
                            modifier = Modifier.size(saveIconSize),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(spacerGap))
                Box(
                    modifier = Modifier
                        .size(btnSize)
                        .echoLiquid(
                            state = liquidState,
                            target = GlassTarget.ButtonBg,
                            shape = CircleShape,
                            enabled = shadersEnabled,
                        )
                        .border(1.dp, EchoColors.GlassBorder, CircleShape)
                        .echoPressScale(0.88f, onClick = onMoreClick),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_horiz),
                        contentDescription = "More options",
                        tint = EchoColors.White,
                        modifier = Modifier.size(moreIconSize),
                    )
                }
            }
        }
    }
}

@Composable
private fun PlayerSeekSection(
    liquidState: io.github.fletchmckee.liquid.LiquidState,
    durationMs: Long,
    positionMsProvider: () -> Long,
    showRemainingTime: Boolean,
    shadersEnabled: Boolean,
    shaderSettings: ShaderSettings?,
    artworkPalette: AmbientPaletteBridge,
    compact: Boolean = false,
    onToggleRemainingTime: () -> Unit,
    onSeekFraction: (Float) -> Unit,
) {
    val positionMs = positionMsProvider()
    val progress = (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    val seekbarTargetColor = resolveSeekbarColor(
        shaderSettings = shaderSettings,
        palette = artworkPalette,
        shadersEnabled = shadersEnabled,
    )
    val animatedSeekbarColor by animateColorAsState(
        targetValue = seekbarTargetColor,
        animationSpec = tween(durationMillis = 300),
        label = "seekbarAccent",
    )
    EchoSeekBar(
        liquidState = liquidState,
        progress = progress,
        onSeek = onSeekFraction,
        shadersEnabled = shadersEnabled,
        fillColor = animatedSeekbarColor,
        compact = compact,
    )

    val timestampStyle = if (compact) {
        EchoTextStyles.PlayerTimestamp.copy(fontSize = 11.sp, lineHeight = 13.sp)
    } else {
        EchoTextStyles.PlayerTimestamp
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val timestampColor = EchoColors.White.copy(alpha = 0.88f)
        val leftLabel = if (showRemainingTime) {
            TimeFormat.formatRemaining(positionMs, durationMs)
        } else {
            TimeFormat.formatCompact(positionMs)
        }
        LockedTimestamp(
            text = leftLabel,
            style = timestampStyle,
            color = timestampColor,
            modifier = Modifier.clickable(onClick = onToggleRemainingTime),
        )
        LockedTimestamp(
            text = TimeFormat.formatCompact(durationMs),
            style = timestampStyle,
            color = timestampColor,
        )
    }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun MaximizedPlayerFullPreview() {
    EchoTheme {
        MaximizedPlayerPreviewHost(PlayerMode.FullAlbum)
    }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun MaximizedPlayerSquarePreview() {
    EchoTheme {
        MaximizedPlayerPreviewHost(PlayerMode.Square)
    }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun MaximizedPlayerLyricsPreview() {
    EchoTheme {
        MaximizedPlayerPreviewHost(PlayerMode.Lyrics)
    }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun MaximizedPlayerFullscreenLyricsPreview() {
    EchoTheme {
        MaximizedPlayerPreviewHost(PlayerMode.FullscreenLyrics)
    }
}

@Composable
private fun MaximizedPlayerPreviewHost(mode: PlayerMode) {
    MaximizedPlayer(
        track = FakeData.somedayTrack,
        mode = mode,
        playbackSource = "Search",
        isPlaying = true,
        isSaved = true,
        positionMs = 30_000L,
        showRemainingTime = false,
        repeatActive = false,
        shuffleActive = false,
        volume = 0.75f,
        translateActive = true,
        lyricSourceLabel = "LRCLIB",
        ytmActive = false,
        karaokeActive = false,
        shadersEnabled = true,
        lyricsLines = FakeData.lyricsLines,
        queue = FakeData.humanAlbum.tracks.mapIndexed { idx, t -> QueueEntry(idx.toLong() + 1L, t) },
        autoPlayEnabled = true,
        onMinimize = {},
        onModeChange = {},
        onToggleQueue = {},
        onToggleLyrics = {},
        onToggleCoverLayout = {},
        onPlayQueueItem = {},
        onMoveQueueItem = { _, _ -> },
        onRemoveQueueItem = {},
        onShuffleQueue = {},
        onClearQueue = {},
        onToggleAutoPlay = {},
        onRefillQueue = {},
        onToggleSave = {},
        onMoreClick = {},
        onToggleRemainingTime = {},
        onSeekFraction = {},
        onPrevClick = {},
        onPlayPauseClick = {},
        onNextClick = {},
        onAudioDeviceClick = {},
        onToggleRepeat = {},
        onToggleShuffle = {},
        onVolumeChange = {},
        onToggleMute = {},
        onToggleTranslate = {},
        onCycleLyricSource = {},
        onToggleYtm = {},
        onToggleKaraoke = {},
        onSeekToMs = {},
    )
}
