package com.leanwell.echo.ui.screens.player

import android.graphics.BlurMaskFilter
import android.graphics.Paint
import android.graphics.Typeface
import android.os.SystemClock
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.model.LyricLine
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.InterFontFamily
import kotlinx.coroutines.launch
import uniffi.echo_core.LoadStateStatus
import uniffi.echo_core.LyricsAlign
import uniffi.echo_core.LyricsData
import uniffi.echo_core.LyricsSettings
import uniffi.echo_core.LyricsTheme
import uniffi.echo_core.SyncKind
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

private enum class RowAlign {
    Left,
    Center,
    Right,
}

private data class LockedRow(
    val startChar: Int,
    val endChar: Int,
    val text: String,
)

private data class DisplayLyricLine(
    val key: String,
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val words: List<WordCharSpan>,
    val backgroundText: String?,
    val backgroundStartMs: Long?,
    val backgroundEndMs: Long?,
    val backgroundWords: List<WordCharSpan>,
    val translationText: String?,
    val romanizationText: String?,
    val secondaryVoice: Boolean,
)

private data class MeasuredLyricItem(
    val line: DisplayLyricLine,
    val primaryRows: List<LockedRow>,
    val primaryBlockHeightPx: Float,
    val bgRows: List<LockedRow>,
    val bgBlockHeightPx: Float,
    val romanText: String?,
    val romanHeightPx: Float,
    val transText: String?,
    val transHeightPx: Float,
    val yTopPx: Float,
    val totalHeightPx: Float,
)

private sealed interface SweepMode {
    data class Word(
        val wordSpans: List<WordCharSpan>,
        val posMs: Double,
    ) : SweepMode

    data class Line(
        val frac: Float,
    ) : SweepMode
}

private sealed interface BlockFill {
    data class Inactive(val alpha: Float) : BlockFill

    data class Crossfade(
        val fromAlpha: Float,
        val toAlpha: Float,
        val t: Float,
    ) : BlockFill

    data class Sweep(
        val unsweptAlpha: Float,
        val brightAlpha: Float,
        val mode: SweepMode,
    ) : BlockFill
}

private data class PaintParams(
    val align: RowAlign,
    val baseFontPx: Float,
    val baseLineHeightPx: Float,
    val paintScale: Float,
    val blurPx: Float,
    val distAbs: Int,
    val glow: Boolean,
    val glowAlpha: Float,
    val glowRadius: Float,
    val liftPx: Float,
    val wordPush: Boolean,
    val stylized: Boolean,
    val letterWave: Boolean,
    val waveElapsed: Float,
    val uiScale: Float,
    val activeTint: Color = Color.White,
)

private data class PushWord(
    val localStart: Int,
    val localEnd: Int,
    val frac: Float,
)

private data class RowSweepState(
    val sweepPx: Float,
    val winStart: Int,
    val winEnd: Int,
    val pushWord: PushWord?,
)

private fun extractLockedRows(text: String, layout: TextLayoutResult): List<LockedRow> {
    if (text.isEmpty() || layout.lineCount <= 0) return emptyList()
    val rows = ArrayList<LockedRow>(layout.lineCount)
    for (i in 0 until layout.lineCount) {
        val start = layout.getLineStart(i).coerceIn(0, text.length)
        var end = layout.getLineEnd(i).coerceIn(start, text.length)
        while (end > start && text[end - 1].isWhitespace()) {
            end--
        }
        rows += LockedRow(
            startChar = start,
            endChar = end,
            text = text.substring(start, end),
        )
    }
    return rows
}

/**
 * Synced lyrics renderer implementing Echo's lyrics specification:
 * per-theme motion tables, smoothed clock with 180 ms snap, overlapping duet
 * active lines, locked wrapping, cubic-bezier scroll + Apple Music stagger,
 * cheap multi-tap depth blur, word/line karaoke sweeps with word push, bounce
 * envelope, letter wave, soft glow, background vocals, and liquid intro note.
 */
@Composable
fun LyricsView(
    lines: List<LyricLine> = emptyList(),
    showRomanization: Boolean = true,
    onLineClick: (LyricLine) -> Unit = {},
    onEmptySpaceTap: () -> Unit = {},
    modifier: Modifier = Modifier,
    lyricsData: LyricsData? = null,
    lyricsStatus: LoadStateStatus? = null,
    positionMs: Long = 0L,
    positionMsProvider: (() -> Long)? = null,
    offsetMs: Long = 0L,
    theme: LyricsTheme = LyricsTheme.SPOTLIGHT,
    showTranslation: Boolean = true,
    accentColor: Color = EchoColors.EchoPurple,
    onSeekToMs: ((Long) -> Unit)? = null,
    isPlaying: Boolean = true,
    durationMs: Long = 0L,
    lyricsSettings: LyricsSettings? = null,
    onUserScroll: () -> Unit = {},
    resumeAutoScrollNonce: Int = 0,
    onManualScrollStateChange: ((Boolean) -> Unit)? = null,
    onLineLongPress: ((Int, List<String>) -> Unit)? = null,
) {
    val activeTheme = lyricsSettings?.theme ?: theme
    val motion = remember(activeTheme) { themeMotion(activeTheme) }
    val effectiveOffsetMs = lyricsSettings?.offsetMs ?: offsetMs
    val wordSyncEnabled = lyricsSettings?.wordSync ?: true
    val glowEnabled = lyricsSettings?.glow ?: true
    val focusFadeEnabled = lyricsSettings?.focusFade ?: true
    val showBgVocals = lyricsSettings?.showBackgroundVocals ?: true
    val stylizedAnim = lyricsSettings?.stylizedAnimations ?: true
    val letterWaveEnabled = lyricsSettings?.letterWave ?: false
    val bounceLevel = (lyricsSettings?.bounceLevel ?: 1.0f).coerceIn(0f, 3f)
    val autoScrollUnsynced = lyricsSettings?.autoScrollUnsynced ?: true
    val showTrans = lyricsSettings?.translateLyrics ?: showTranslation
    val showRoman = lyricsSettings?.romanizeLyrics ?: showRomanization
    val alignSetting = lyricsSettings?.align

    val displayLines = remember(lyricsData, lines) {
        if (lyricsData != null && lyricsData.lines.isNotEmpty()) {
            lyricsData.lines.mapIndexed { idx, line ->
                val rawText = line.text
                val bgFormatted = line.backgroundText
                    ?.takeIf { it.isNotBlank() }
                    ?.let(::formatBackgroundText)
                    ?.takeIf { it.isNotEmpty() }
                val bgWords = if (bgFormatted != null) {
                    resolveWordCharRanges(bgFormatted, line.backgroundWords)
                } else {
                    emptyList()
                }
                DisplayLyricLine(
                    key = "${idx}_${line.startMs}",
                    startMs = line.startMs.toLong(),
                    endMs = line.endMs.toLong(),
                    text = rawText,
                    words = resolveWordCharRanges(rawText, line.words),
                    backgroundText = bgFormatted,
                    backgroundStartMs = line.backgroundStartMs?.toLong(),
                    backgroundEndMs = line.backgroundEndMs?.toLong(),
                    backgroundWords = bgWords,
                    translationText = line.translationText?.takeIf { it.isNotBlank() },
                    romanizationText = line.romanizationText?.takeIf { it.isNotBlank() },
                    secondaryVoice = line.secondaryVoice,
                )
            }
        } else {
            lines.mapIndexed { idx, line ->
                val text = line.syllables.joinToString(" ") { it.primary }.replace("  ", " ")
                val roman = line.syllables.mapNotNull { it.romanized }.joinToString(" ").takeIf { it.isNotBlank() }
                DisplayLyricLine(
                    key = "fb_${line.id}_$idx",
                    startMs = line.startMs,
                    endMs = line.startMs + 4000L,
                    text = text,
                    words = emptyList(),
                    backgroundText = null,
                    backgroundStartMs = null,
                    backgroundEndMs = null,
                    backgroundWords = emptyList(),
                    translationText = null,
                    romanizationText = roman,
                    secondaryVoice = false,
                )
            }
        }
    }

    if (displayLines.isEmpty()) {
        val statusMsg = when (lyricsStatus) {
            is LoadStateStatus.Loading -> "Loading Better Lyrics..."
            is LoadStateStatus.Error -> lyricsStatus.message
            else -> "No synchronized lyrics found for this track."
        }
        Box(
            modifier = modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onEmptySpaceTap,
                )
                .padding(horizontal = 32.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = statusMsg,
                style = EchoTextStyles.MiniPlayerArtist.copy(fontSize = 15.sp, lineHeight = 22.sp),
                color = EchoColors.TextSecondary,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val startMsList = remember(displayLines) { displayLines.map { it.startMs } }
    val endMsList = remember(displayLines) { displayLines.map { it.endMs } }
    val effectiveEndMsList = remember(displayLines) {
        displayLines.map { line ->
            val wordMax = line.words.maxOfOrNull { it.endMs } ?: 0L
            val bgEnd = line.backgroundEndMs ?: 0L
            maxOf(line.endMs, wordMax, bgEnd)
        }
    }
    val isPlain = lyricsData?.syncKind == SyncKind.PLAIN
    val interludeSlots = remember(startMsList, effectiveEndMsList, isPlain) {
        computeInterludeSlots(startMsList, effectiveEndMsList, isPlain)
    }
    val interludeByLineIdx = remember(interludeSlots) {
        interludeSlots.associateBy { it.beforeLineIndex }
    }

    // Smoothed playback clock (180 ms snap, 10/s convergence) and animation state
    val livePositionMs = positionMsProvider?.invoke() ?: positionMs
    var targetPosMsState by remember { mutableDoubleStateOf((livePositionMs + effectiveOffsetMs).coerceAtLeast(0L).toDouble()) }
    targetPosMsState = (livePositionMs + effectiveOffsetMs).coerceAtLeast(0L).toDouble()
    var smoothPosMs by remember { mutableDoubleStateOf(targetPosMsState) }
    var waveElapsed by remember { mutableFloatStateOf(0f) }
    var frameNowNanos by remember { mutableLongStateOf(SystemClock.elapsedRealtimeNanos()) }

    val adjPosMs = (livePositionMs + effectiveOffsetMs).coerceAtLeast(0L)
    val activeInterlude = remember(interludeSlots, adjPosMs) {
        findActiveInterlude(interludeSlots, adjPosMs)
    }
    val activeSet = remember(startMsList, endMsList, isPlain, adjPosMs, lyricsData, lines, activeInterlude) {
        if (lyricsData == null && lines.any { it.isActive }) {
            val idx = lines.indexOfFirst { it.isActive }
            ActiveSet(focus = idx, active = listOf(idx))
        } else if (activeInterlude != null && !activeInterlude.isIntro) {
            ActiveSet(focus = activeInterlude.beforeLineIndex - 1, active = emptyList())
        } else {
            computeActive(startMsList, endMsList, isPlain, adjPosMs)
        }
    }
    val focusIdx = activeSet.focus

    // Track focus transitions and per-line activation timestamps (for Minimal crossfade & depth lerp)
    var trackedFocusIdx by remember { mutableStateOf<Int?>(null) }
    var prevFocusIdx by remember { mutableStateOf<Int?>(null) }
    var focusTransitionStartNanos by remember { mutableLongStateOf(0L) }
    val lineActivatedAtNanos = remember { mutableStateMapOf<Int, Long>() }

    // Scroll state and tween tracking (for Apple Music stagger)
    val scope = rememberCoroutineScope()
    val scrollAnim = remember { Animatable(0f) }
    val decaySpec = rememberSplineBasedDecay<Float>()
    var isManualOverride by remember { mutableStateOf(false) }
    var scrollTweenActive by remember { mutableStateOf(false) }
    var scrollTweenStartNanos by remember { mutableLongStateOf(0L) }
    var scrollTweenFromY by remember { mutableFloatStateOf(0f) }
    var scrollTweenToY by remember { mutableFloatStateOf(0f) }
    var lastTweenKey by remember { mutableStateOf<Pair<Int?, Int?>?>(null) }

    // Reset viewport when track/lyrics data reloads or enters Loading state
    val dataResetKey = lyricsData ?: lines
    LaunchedEffect(dataResetKey, lyricsStatus is LoadStateStatus.Loading) {
        val now = SystemClock.elapsedRealtimeNanos()
        smoothPosMs = targetPosMsState
        frameNowNanos = now
        trackedFocusIdx = null
        prevFocusIdx = null
        focusTransitionStartNanos = 0L
        lineActivatedAtNanos.clear()
        isManualOverride = false
        scrollTweenActive = false
        lastTweenKey = null
        scrollAnim.snapTo(0f)
    }

    // Update focus transition & activation times synchronously when activeSet changes
    if (focusIdx != trackedFocusIdx) {
        val now = SystemClock.elapsedRealtimeNanos()
        prevFocusIdx = trackedFocusIdx
        trackedFocusIdx = focusIdx
        focusTransitionStartNanos = now
    }
    LaunchedEffect(activeSet) {
        val now = SystemClock.elapsedRealtimeNanos()
        val activeSetIds = activeSet.active.toHashSet()
        lineActivatedAtNanos.keys.retainAll(activeSetIds)
        for (idx in activeSet.active) {
            if (!lineActivatedAtNanos.containsKey(idx)) {
                lineActivatedAtNanos[idx] = now
            }
        }
    }

    val focusDurNs = (motion.focusMs.coerceAtLeast(1f) * 1_000_000f).toLong()
    val focusElapsedNs = (frameNowNanos - focusTransitionStartNanos).coerceAtLeast(0L)
    val focusRaw = if (prevFocusIdx != null) {
        (focusElapsedNs.toFloat() / focusDurNs.toFloat()).coerceIn(0f, 1f)
    } else {
        1f
    }
    val focusEased = motion.focusCurve.ease(focusRaw)
    val focusTransitionRunning = prevFocusIdx != null && focusRaw < 1f

    val anyInterludeAnimating = interludeSlots.any { slot ->
        smoothPosMs >= slot.startMs.toDouble() &&
            smoothPosMs < (slot.endMs.toDouble() + NOTE_FADE_OUT_MS)
    }

    val anyCrossfadeRunning = (!motion.sweep && motion.crossfadeMs > 0f && activeSet.active.any { idx ->
        val t0 = lineActivatedAtNanos[idx] ?: return@any false
        ((frameNowNanos - t0) / 1_000_000f) < motion.crossfadeMs
    }) || anyInterludeAnimating

    val needsFrameLoop = isPlaying || focusTransitionRunning || scrollTweenActive || anyCrossfadeRunning
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestTargetPos by rememberUpdatedState(targetPosMsState)

    LaunchedEffect(needsFrameLoop) {
        if (!needsFrameLoop) {
            smoothPosMs = latestTargetPos
            frameNowNanos = SystemClock.elapsedRealtimeNanos()
            return@LaunchedEffect
        }
        var lastNanos = SystemClock.elapsedRealtimeNanos()
        val waveOrigin = lastNanos
        while (true) {
            withFrameNanos {
                val now = SystemClock.elapsedRealtimeNanos()
                val dtSeconds = ((now - lastNanos).coerceAtLeast(0L)) / 1_000_000_000.0
                lastNanos = now
                frameNowNanos = now
                smoothPosMs = stepSmoothClock(
                    currentSmoothMs = smoothPosMs,
                    targetPosMs = latestTargetPos,
                    dtSeconds = dtSeconds,
                    isPlaying = latestIsPlaying,
                )
                waveElapsed = ((now - waveOrigin) / 1_000_000_000.0).toFloat()
            }
        }
    }

    LaunchedEffect(resumeAutoScrollNonce) {
        if (resumeAutoScrollNonce > 0) {
            isManualOverride = false
        }
    }

    LaunchedEffect(isManualOverride, isPlain, autoScrollUnsynced) {
        val showPill = isManualOverride && (!isPlain || autoScrollUnsynced)
        onManualScrollStateChange?.invoke(showPill)
    }

    val useCenterAlign = when (alignSetting) {
        LyricsAlign.LEFT -> false
        LyricsAlign.CENTER -> true
        null -> activeTheme == LyricsTheme.LUCID
    }
    // Scale desktop font sizes cleanly for phone vs tablet viewports while preserving theme hierarchy
    val layoutMetrics = com.leanwell.echo.ui.util.rememberEchoLayoutMetrics()
    val mobileFontScale = layoutMetrics.lyricsFontScale
    val rawThemeFont = lyricsSettings?.fontSize ?: when (activeTheme) {
        LyricsTheme.SPOTLIGHT -> 36f
        LyricsTheme.HDR, LyricsTheme.APPLE_MUSIC -> 34f
        LyricsTheme.MINIMAL -> 30f
        else -> 32f
    }
    val primaryFontSp = (rawThemeFont * mobileFontScale).coerceIn(18f, 34f).sp
    val bgFontSp = max(primaryFontSp.value * 0.60f, 13f).sp
    val romanFontSp = max(primaryFontSp.value * 0.54f, 12f).sp
    val transFontSp = max(primaryFontSp.value * 0.58f, 13f).sp

    val lineGapDp = (lyricsSettings?.lineGap ?: when (activeTheme) {
        LyricsTheme.LUCID -> 30f
        LyricsTheme.SPOTLIGHT -> 28f
        LyricsTheme.APPLE_MUSIC -> 26f
        LyricsTheme.MINIMAL -> 20f
        else -> 24f
    }).coerceIn(8f, 44f).dp

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val fontFamilyResolver = LocalFontFamilyResolver.current
    val boldTypeface = remember(fontFamilyResolver) {
        fontFamilyResolver.resolve(InterFontFamily, FontWeight.Bold).value as? Typeface ?: Typeface.DEFAULT_BOLD
    }
    val mediumTypeface = remember(fontFamilyResolver) {
        fontFamilyResolver.resolve(InterFontFamily, FontWeight.Medium).value as? Typeface ?: Typeface.DEFAULT
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val viewportWidthPx = constraints.maxWidth.coerceAtLeast(1)
        val viewportHeightPx = constraints.maxHeight.coerceAtLeast(1)
        val horizontalPadDp = 20.dp
        val horizontalPadPx = with(density) { horizontalPadDp.toPx() }
        val noteSlotHeightPx = with(density) { 44.dp.toPx() }
        val topPadPx = with(density) { 12.dp.toPx() }
        val bottomPadPx = max(viewportHeightPx * (1f - motion.anchor), with(density) { 120.dp.toPx() })
        val gapPx = with(density) { lineGapDp.toPx() }
        val itemGapPx = with(density) { 3.dp.toPx() }

        val primaryFontPx = with(density) { primaryFontSp.toPx() }
        val primaryLineHeightPx = primaryFontPx * 1.24f
        val bgFontPx = with(density) { bgFontSp.toPx() }
        val bgLineHeightPx = bgFontPx * 1.24f
        val primaryExtraPadPx = with(density) { 4.dp.toPx() }
        val bgExtraPadPx = with(density) { 2.dp.toPx() }

        val availWidthPx = (viewportWidthPx - horizontalPadPx * 2f).coerceAtLeast(160f)
        val pushHeadroomPx = if (stylizedAnim && motion.wordPush) 0.18f * primaryFontPx else 0f
        val wrapWidthPx = (availWidthPx / motion.activeScale.coerceAtLeast(1f) - pushHeadroomPx).coerceAtLeast(160f)
        val wrapConstraintWidth = wrapWidthPx.toInt().coerceAtLeast(160)

        val primaryMeasureStyle = remember(primaryFontSp) {
            TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = primaryFontSp,
                lineHeight = (primaryFontSp.value * 1.24f).sp,
            )
        }
        val bgMeasureStyle = remember(bgFontSp) {
            TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = bgFontSp,
                lineHeight = (bgFontSp.value * 1.24f).sp,
            )
        }
        val romanMeasureStyle = remember(romanFontSp, useCenterAlign) {
            TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = romanFontSp,
                lineHeight = (romanFontSp.value * 1.25f).sp,
            )
        }
        val transMeasureStyle = remember(transFontSp) {
            TextStyle(
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Medium,
                fontSize = transFontSp,
                lineHeight = (transFontSp.value * 1.25f).sp,
            )
        }

        val (measuredItems, interludeYTops) = remember(
            displayLines,
            interludeByLineIdx,
            wrapConstraintWidth,
            primaryMeasureStyle,
            bgMeasureStyle,
            romanMeasureStyle,
            transMeasureStyle,
            showBgVocals,
            showRoman,
            showTrans,
            gapPx,
            itemGapPx,
            topPadPx,
            noteSlotHeightPx,
            primaryLineHeightPx,
            bgLineHeightPx,
            primaryExtraPadPx,
            bgExtraPadPx,
        ) {
            var yCursor = topPadPx
            val noteTops = HashMap<Int, Float>(interludeByLineIdx.size)
            val items = displayLines.mapIndexed { idx, line ->
                if (interludeByLineIdx.containsKey(idx)) {
                    noteTops[idx] = yCursor
                    yCursor += noteSlotHeightPx + if (idx == 0) 0f else gapPx * 0.5f
                }
                val primaryLayout = textMeasurer.measure(
                    text = line.text,
                    style = primaryMeasureStyle,
                    constraints = Constraints(maxWidth = wrapConstraintWidth),
                )
                val primaryRows = extractLockedRows(line.text, primaryLayout)
                val primaryH = primaryRows.size.coerceAtLeast(1) * primaryLineHeightPx + primaryExtraPadPx

                val bgTxt = if (showBgVocals) line.backgroundText else null
                val bgRows = if (bgTxt != null) {
                    val bgLayout = textMeasurer.measure(
                        text = bgTxt,
                        style = bgMeasureStyle,
                        constraints = Constraints(maxWidth = wrapConstraintWidth),
                    )
                    extractLockedRows(bgTxt, bgLayout)
                } else {
                    emptyList()
                }
                val bgH = if (bgRows.isNotEmpty()) {
                    bgRows.size * bgLineHeightPx + bgExtraPadPx
                } else {
                    0f
                }

                val romanTxt = if (showRoman) line.romanizationText else null
                val romanH = romanTxt?.let {
                    textMeasurer.measure(
                        text = it,
                        style = romanMeasureStyle,
                        constraints = Constraints(maxWidth = availWidthPx.toInt().coerceAtLeast(160)),
                    ).size.height.toFloat()
                } ?: 0f

                val transTxt = if (showTrans) line.translationText else null
                val transH = transTxt?.let {
                    textMeasurer.measure(
                        text = it,
                        style = transMeasureStyle,
                        constraints = Constraints(maxWidth = availWidthPx.toInt().coerceAtLeast(160)),
                    ).size.height.toFloat()
                } ?: 0f

                var totalH = primaryH
                if (bgH > 0f) totalH += itemGapPx + bgH
                if (romanH > 0f) totalH += itemGapPx + romanH
                if (transH > 0f) totalH += itemGapPx + transH

                val item = MeasuredLyricItem(
                    line = line,
                    primaryRows = primaryRows,
                    primaryBlockHeightPx = primaryH,
                    bgRows = bgRows,
                    bgBlockHeightPx = bgH,
                    romanText = romanTxt,
                    romanHeightPx = romanH,
                    transText = transTxt,
                    transHeightPx = transH,
                    yTopPx = yCursor,
                    totalHeightPx = totalH,
                )
                yCursor += totalH + gapPx
                item
            }
            items to noteTops
        }

        val totalContentHeight = remember(measuredItems, bottomPadPx, viewportHeightPx) {
            measuredItems.lastOrNull()?.let { it.yTopPx + it.totalHeightPx + bottomPadPx }
                ?: viewportHeightPx.toFloat()
        }
        val maxScrollPx = (totalContentHeight - viewportHeightPx.toFloat()).coerceAtLeast(0f)

        // Synced anchor scroll tween + stagger origin
        LaunchedEffect(focusIdx, activeInterlude?.beforeLineIndex, isManualOverride, maxScrollPx, activeTheme, isPlain) {
            if (isManualOverride || isPlain) return@LaunchedEffect
            val targetScroll = when {
                activeInterlude != null -> {
                    if (activeInterlude.isIntro) {
                        0f
                    } else {
                        val noteY = interludeYTops[activeInterlude.beforeLineIndex]
                        if (noteY != null) {
                            val noteCenterY = noteY + noteSlotHeightPx * 0.5f
                            (noteCenterY - viewportHeightPx * motion.anchor).coerceIn(0f, maxScrollPx)
                        } else if (focusIdx != null && focusIdx in measuredItems.indices) {
                            val item = measuredItems[focusIdx]
                            (item.yTopPx + item.totalHeightPx * 0.5f - viewportHeightPx * motion.anchor)
                                .coerceIn(0f, maxScrollPx)
                        } else {
                            0f
                        }
                    }
                }
                focusIdx != null && focusIdx in measuredItems.indices -> {
                    val item = measuredItems[focusIdx]
                    val lineCenterY = item.yTopPx + item.totalHeightPx * 0.5f
                    (lineCenterY - viewportHeightPx * motion.anchor).coerceIn(0f, maxScrollPx)
                }
                else -> 0f
            }

            val tweenKey = focusIdx to activeInterlude?.beforeLineIndex
            val focusChanged = tweenKey != lastTweenKey
            if (!focusChanged && abs(targetScroll - scrollAnim.value) <= 1.5f) {
                return@LaunchedEffect
            }
            lastTweenKey = tweenKey
            scrollTweenStartNanos = SystemClock.elapsedRealtimeNanos()
            scrollTweenFromY = scrollAnim.value
            scrollTweenToY = targetScroll
            scrollTweenActive = true
            try {
                scrollAnim.animateTo(
                    targetValue = targetScroll,
                    animationSpec = tween(
                        durationMillis = motion.scrollMs.toInt().coerceAtLeast(1),
                        easing = motion.scrollCurve.toComposeEasing(),
                    ),
                )
            } finally {
                scrollTweenActive = false
            }
        }

        // Plain lyrics proportional scroll (12% ease per frame)
        LaunchedEffect(isPlain, autoScrollUnsynced, isManualOverride, durationMs, maxScrollPx) {
            if (!isPlain || !autoScrollUnsynced || isManualOverride || durationMs <= 0L || maxScrollPx <= 0f) {
                return@LaunchedEffect
            }
            while (true) {
                withFrameNanos {
                    val target = ((smoothPosMs / durationMs.toDouble()).toFloat().coerceIn(0f, 1f)) * maxScrollPx
                    val next = scrollAnim.value + (target - scrollAnim.value) * 0.12f
                    scope.launch {
                        scrollAnim.snapTo(next.coerceIn(0f, maxScrollPx))
                    }
                }
            }
        }

        val currentItems by rememberUpdatedState(measuredItems)
        val currentMaxScroll by rememberUpdatedState(maxScrollPx)
        val currentSeek by rememberUpdatedState(onSeekToMs)
        val currentLines by rememberUpdatedState(lines)
        val currentOnLineClick by rememberUpdatedState(onLineClick)
        val currentEmptyTap by rememberUpdatedState(onEmptySpaceTap)
        val currentOnUserScroll by rememberUpdatedState(onUserScroll)
        val currentOffsetMs by rememberUpdatedState(effectiveOffsetMs)
        val currentOnLineLongPress by rememberUpdatedState(onLineLongPress)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(isPlain) {
                    detectTapGestures(
                        onTap = { offset ->
                            val hitY = offset.y + scrollAnim.value
                            val hitIdx = currentItems.indexOfFirst { item ->
                                hitY >= item.yTopPx - 10f && hitY <= item.yTopPx + item.totalHeightPx + 10f
                            }
                            if (hitIdx in currentItems.indices) {
                                val item = currentItems[hitIdx]
                                if (!isPlain) {
                                    isManualOverride = false
                                    val seekTarget = (item.line.startMs - currentOffsetMs).coerceAtLeast(0L)
                                    if (currentSeek != null) {
                                        currentSeek?.invoke(seekTarget)
                                    } else {
                                        currentLines.getOrNull(hitIdx)?.let { currentOnLineClick(it) }
                                    }
                                } else {
                                    currentEmptyTap()
                                }
                            } else {
                                currentEmptyTap()
                            }
                        },
                        onLongPress = { offset ->
                            val cb = currentOnLineLongPress ?: return@detectTapGestures
                            val hitY = offset.y + scrollAnim.value
                            val hitIdx = currentItems.indexOfFirst { item ->
                                hitY >= item.yTopPx - 10f && hitY <= item.yTopPx + item.totalHeightPx + 10f
                            }.takeIf { it in currentItems.indices } ?: return@detectTapGestures
                            val allTexts = currentItems.map { it.line.text }
                            cb(hitIdx, allTexts)
                        },
                    )
                }
                .pointerInput(maxScrollPx) {
                    val tracker = VelocityTracker()
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        tracker.resetTracking()
                        val didDrag = verticalDrag(down.id) { change ->
                            val dy = change.positionChange().y
                            if (abs(dy) > 0.5f) {
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                if (!isManualOverride) {
                                    isManualOverride = true
                                }
                                scrollTweenActive = false
                                currentOnUserScroll()
                                scope.launch {
                                    val target = (scrollAnim.value - dy).coerceIn(0f, currentMaxScroll)
                                    scrollAnim.snapTo(target)
                                }
                            }
                        }
                        if (didDrag) {
                            isManualOverride = true
                            val velY = tracker.calculateVelocity().y
                            scope.launch {
                                val bounded = (-velY).coerceIn(-4800f, 4800f)
                                scrollAnim.updateBounds(lowerBound = 0f, upperBound = currentMaxScroll)
                                scrollAnim.animateDecay(bounded, decaySpec)
                                scrollAnim.updateBounds(lowerBound = null, upperBound = null)
                            }
                        }
                    }
                },
        ) {
            val scrollY = scrollAnim.value

            for (slot in interludeSlots) {
                if (smoothPosMs >= slot.startMs.toDouble() &&
                    smoothPosMs < (slot.endMs.toDouble() + NOTE_FADE_OUT_MS)
                ) {
                    val slotTop = interludeYTops[slot.beforeLineIndex] ?: continue
                    val noteScreenY = slotTop - scrollY
                    if (noteScreenY + noteSlotHeightPx > -80f && noteScreenY < viewportHeightPx + 80f) {
                        key("interlude_${slot.beforeLineIndex}_${slot.startMs}") {
                            InterludeMusicNote(
                                slot = slot,
                                smoothPosMs = smoothPosMs,
                                waveElapsed = waveElapsed,
                                center = useCenterAlign,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = horizontalPadDp)
                                    .height(44.dp)
                                    .graphicsLayer {
                                        translationY = noteScreenY
                                    },
                            )
                        }
                    }
                }
            }

            measuredItems.forEachIndexed { idx, item ->
                val lineTopOnScreen = item.yTopPx - scrollY
                val lineBottomOnScreen = lineTopOnScreen + item.totalHeightPx
                if (lineBottomOnScreen < -240f || lineTopOnScreen > viewportHeightPx + 240f) {
                    return@forEachIndexed
                }

                key(item.line.key) {
                    val line = item.line
                    val isActive = activeSet.active.contains(idx)
                    val currDist = when {
                        isActive -> 0
                        activeInterlude != null && !activeInterlude.isIntro -> {
                            if (idx < activeInterlude.beforeLineIndex) {
                                idx - activeInterlude.beforeLineIndex
                            } else {
                                idx - activeInterlude.beforeLineIndex + 1
                            }
                        }
                        else -> focusIdx?.let { idx - it } ?: (idx + 1)
                    }

                    val currDepth = if (isPlain) {
                        DepthStyle(alpha = 0.92f, blurPx = 0f, scale = 1.0f)
                    } else {
                        depthFor(motion, currDist, focusFadeEnabled)
                    }
                    val prevDepth = if (isPlain) {
                        currDepth
                    } else {
                        val prevDist = prevFocusIdx?.let { pf ->
                            if (isActive && focusIdx != idx) 0 else idx - pf
                        } ?: currDist
                        depthFor(motion, prevDist, focusFadeEnabled)
                    }
                    var depth = prevDepth.lerp(currDepth, focusEased)

                    if (!isActive && !isPlain) {
                        val edgeFade = computeEdgeFade(
                            lineCenterY = item.yTopPx + item.totalHeightPx * 0.5f,
                            scrollY = scrollY,
                            viewportHeight = viewportHeightPx.toFloat(),
                            edgeTop = motion.edgeTop,
                            edgeBottom = motion.edgeBottom,
                        )
                        depth = depth.copy(alpha = depth.alpha * edgeFade)
                    }

                    val leadAlign = if (useCenterAlign) RowAlign.Center else RowAlign.Left
                    val lineAlign = if (line.secondaryVoice && !useCenterAlign) {
                        RowAlign.Right
                    } else {
                        leadAlign
                    }
                    if (line.secondaryVoice && useCenterAlign) {
                        depth = depth.copy(
                            scale = depth.scale * 0.92f,
                            alpha = if (isActive) depth.alpha else depth.alpha * 0.90f,
                        )
                    }

                    val staggerDy = if (motion.staggerMs > 0f && scrollTweenActive && focusIdx != null && idx > focusIdx) {
                        val k = idx - focusIdx
                        if (k in 1..6) {
                            val elapsedMs = ((frameNowNanos - scrollTweenStartNanos).coerceAtLeast(0L)) / 1_000_000f
                            val durMs = motion.scrollMs.coerceAtLeast(1f)
                            val deltaY = scrollTweenToY - scrollTweenFromY
                            val delayMs = k * motion.staggerMs
                            val tLead = (elapsedMs / durMs).coerceIn(0f, 1f)
                            val lagDur = (durMs - delayMs).coerceAtLeast(80f)
                            val tLag = ((elapsedMs - delayMs).coerceAtLeast(0f) / lagDur).coerceIn(0f, 1f)
                            (motion.scrollCurve.ease(tLead) - motion.scrollCurve.ease(tLag)) * deltaY
                        } else {
                            0f
                        }
                    } else {
                        0f
                    }

                    val syncKind = lyricsData?.syncKind ?: SyncKind.LINE
                    val activeTint = when (activeTheme) {
                        LyricsTheme.DYNAMIC_BACKGROUND -> lerpColor(Color.White, accentColor, 0.18f)
                        else -> Color.White
                    }

                    val mainFill: BlockFill = when {
                        isPlain || !isActive -> BlockFill.Inactive(depth.alpha)
                        !motion.sweep && motion.crossfadeMs > 0f -> {
                            val t0 = lineActivatedAtNanos[idx]
                            val cfT = if (t0 != null) {
                                (((frameNowNanos - t0).coerceAtLeast(0L) / 1_000_000f) / motion.crossfadeMs.coerceAtLeast(1f))
                                    .coerceIn(0f, 1f)
                            } else {
                                1f
                            }
                            BlockFill.Crossfade(
                                fromAlpha = motion.unsweptAlpha,
                                toAlpha = depth.alpha,
                                t = motion.focusCurve.ease(cfT),
                            )
                        }
                        syncKind == SyncKind.RICH_WORD && wordSyncEnabled && line.words.isNotEmpty() -> {
                            BlockFill.Sweep(
                                unsweptAlpha = motion.unsweptAlpha,
                                brightAlpha = depth.alpha,
                                mode = SweepMode.Word(
                                    wordSpans = line.words,
                                    posMs = smoothPosMs,
                                ),
                            )
                        }
                        else -> {
                            val dur = max(400L, line.endMs - line.startMs).toDouble()
                            val frac = ((smoothPosMs - line.startMs.toDouble()) / dur).toFloat().coerceIn(0f, 1f)
                            BlockFill.Sweep(
                                unsweptAlpha = motion.unsweptAlpha,
                                brightAlpha = depth.alpha,
                                mode = SweepMode.Line(frac = frac),
                            )
                        }
                    }

                    val mainParams = PaintParams(
                        align = lineAlign,
                        baseFontPx = primaryFontPx,
                        baseLineHeightPx = primaryLineHeightPx,
                        paintScale = depth.scale,
                        blurPx = depth.blurPx,
                        distAbs = abs(currDist),
                        glow = glowEnabled && motion.glowAlpha > 0f && isActive,
                        glowAlpha = motion.glowAlpha,
                        glowRadius = motion.glowRadius,
                        liftPx = motion.liftPx * bounceLevel,
                        wordPush = motion.wordPush,
                        stylized = stylizedAnim,
                        letterWave = letterWaveEnabled,
                        waveElapsed = waveElapsed,
                        uiScale = density.density,
                        activeTint = activeTint,
                    )

                    val colHAlign = when (lineAlign) {
                        RowAlign.Left -> Alignment.Start
                        RowAlign.Center -> Alignment.CenterHorizontally
                        RowAlign.Right -> Alignment.End
                    }
                    val textAlignForExtras = when (lineAlign) {
                        RowAlign.Left -> TextAlign.Start
                        RowAlign.Center -> TextAlign.Center
                        RowAlign.Right -> TextAlign.End
                    }

                    Column(
                        horizontalAlignment = colHAlign,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = horizontalPadDp)
                            .graphicsLayer {
                                translationY = lineTopOnScreen + staggerDy
                            },
                    ) {
                        LyricBlockCanvas(
                            rows = item.primaryRows,
                            typeface = boldTypeface,
                            fill = mainFill,
                            params = mainParams,
                            blockHeightPx = item.primaryBlockHeightPx,
                        )

                        if (item.bgRows.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(3.dp))
                            val bgOwnActive = line.backgroundStartMs != null &&
                                line.backgroundEndMs != null &&
                                adjPosMs >= line.backgroundStartMs &&
                                adjPosMs < line.backgroundEndMs
                            val bgUnswept = motion.unsweptAlpha * 0.85f
                            val bgInactive = if (isActive) bgUnswept else depth.alpha * 0.85f

                            val bgFill: BlockFill = when {
                                !motion.sweep -> {
                                    if (bgOwnActive || (isActive && adjPosMs >= line.endMs)) {
                                        val elapsed = line.backgroundStartMs?.let { (adjPosMs - it).coerceAtLeast(0L) }
                                            ?: (adjPosMs - line.endMs).coerceAtLeast(0L)
                                        val t = (elapsed.toFloat() / 250f).coerceIn(0f, 1f)
                                        BlockFill.Crossfade(bgInactive, 0.92f, t)
                                    } else {
                                        BlockFill.Inactive(bgInactive)
                                    }
                                }
                                line.backgroundWords.isNotEmpty() && wordSyncEnabled -> {
                                    val firstS = line.backgroundWords.minOf { it.startMs }
                                    val lastE = line.backgroundWords.maxOf { it.endMs }
                                    when {
                                        adjPosMs < firstS -> BlockFill.Inactive(bgInactive)
                                        adjPosMs >= lastE -> BlockFill.Inactive(if (isActive || bgOwnActive) 0.92f else bgInactive)
                                        else -> BlockFill.Sweep(
                                            unsweptAlpha = bgUnswept,
                                            brightAlpha = 0.92f,
                                            mode = SweepMode.Word(
                                                wordSpans = line.backgroundWords,
                                                posMs = smoothPosMs,
                                            ),
                                        )
                                    }
                                }
                                line.backgroundStartMs != null && line.backgroundEndMs != null -> {
                                    val bs = line.backgroundStartMs
                                    val be = line.backgroundEndMs
                                    when {
                                        adjPosMs >= bs && adjPosMs < be -> {
                                            val dur = max(300L, be - bs).toDouble()
                                            val frac = ((smoothPosMs - bs.toDouble()) / dur).toFloat().coerceIn(0f, 1f)
                                            BlockFill.Sweep(
                                                unsweptAlpha = bgUnswept,
                                                brightAlpha = 0.92f,
                                                mode = SweepMode.Line(frac = frac),
                                            )
                                        }
                                        adjPosMs >= be && isActive -> BlockFill.Inactive(0.92f)
                                        else -> BlockFill.Inactive(bgInactive)
                                    }
                                }
                                isActive && adjPosMs >= line.endMs -> {
                                    val t = ((adjPosMs - line.endMs).coerceAtLeast(0L).toFloat() / 250f).coerceIn(0f, 1f)
                                    BlockFill.Crossfade(bgUnswept, 0.92f, t)
                                }
                                else -> BlockFill.Inactive(bgInactive)
                            }

                            val bgAlign = if (activeTheme == LyricsTheme.APPLE_MUSIC) {
                                RowAlign.Right
                            } else {
                                lineAlign
                            }
                            val bgParams = PaintParams(
                                align = bgAlign,
                                baseFontPx = bgFontPx,
                                baseLineHeightPx = bgLineHeightPx,
                                paintScale = 1.0f,
                                blurPx = if (bgOwnActive) 0f else depth.blurPx,
                                distAbs = abs(currDist),
                                glow = glowEnabled && motion.glowAlpha > 0f && (isActive || bgOwnActive),
                                glowAlpha = motion.glowAlpha * 0.7f,
                                glowRadius = motion.glowRadius * 0.8f,
                                liftPx = 0f,
                                wordPush = false,
                                stylized = stylizedAnim,
                                letterWave = false,
                                waveElapsed = waveElapsed,
                                uiScale = density.density,
                                activeTint = activeTint,
                            )

                            LyricBlockCanvas(
                                rows = item.bgRows,
                                typeface = mediumTypeface,
                                fill = bgFill,
                                params = bgParams,
                                blockHeightPx = item.bgBlockHeightPx,
                            )
                        }

                        if (item.romanText != null) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = item.romanText,
                                style = romanMeasureStyle,
                                color = if (isActive) EchoColors.TextSecondary else Color.White.copy(alpha = depth.alpha),
                                textAlign = textAlignForExtras,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }

                        if (item.transText != null) {
                            Spacer(modifier = Modifier.height(3.dp))
                            Text(
                                text = item.transText,
                                style = transMeasureStyle,
                                color = if (isActive) Color(0xECC8D4FF) else Color(0x55C8D4FF),
                                textAlign = textAlignForExtras,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }
        }

        // Fallback "Resume auto-scroll" pill when not hosted inside MaximizedPlayer
        AnimatedVisibility(
            visible = onManualScrollStateChange == null && isManualOverride && (!isPlain || autoScrollUnsynced),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp),
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(Color(0xD8141022))
                    .border(1.dp, EchoColors.GlassBorder, RoundedCornerShape(18.dp))
                    .clickable {
                        isManualOverride = false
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
    }
}

@Composable
private fun InterludeMusicNote(
    slot: InterludeSlot,
    smoothPosMs: Double,
    waveElapsed: Float,
    center: Boolean,
    modifier: Modifier = Modifier,
) {
    val notePath = remember { Path() }
    Canvas(modifier = modifier) {
        val visual = computeInterludeNoteVisual(slot, smoothPosMs)
        val fillFrac = visual.fillFrac
        val opacity = visual.opacity
        if (opacity <= 0.005f) return@Canvas

        val iconSize = 28.dp.toPx()
        val originX = if (center) (size.width - iconSize) * 0.5f else 0f
        val originY = (size.height - iconSize) * 0.5f

        buildEighthNotePath(notePath, originX, originY, iconSize)
        drawPath(path = notePath, color = Color.White.copy(alpha = 0.28f * opacity))

        val slices = 14
        val sliceW = iconSize / slices.toFloat()
        val waveAmp = if (fillFrac > 0.02f && fillFrac < 0.98f) {
            iconSize * 0.075f * sqrt((fillFrac * (1f - fillFrac) * 4f).coerceAtLeast(0f))
        } else {
            0f
        }
        val tau = (2.0 * PI).toFloat()
        val activeColor = Color.White.copy(alpha = opacity)

        for (i in 0 until slices) {
            val x = originX + i * sliceW
            val u = (i + 0.5f) / slices.toFloat()
            val waveY = waveAmp * (
                sin(u * tau * 1.35f - waveElapsed * 4.2f) +
                    0.35f * cos(u * tau * 2.5f + waveElapsed * 2.6f)
                )
            val sliceH = (iconSize * fillFrac + waveY).coerceIn(0f, iconSize)
            if (sliceH <= 0.2f) continue
            clipRect(
                left = x,
                top = originY + iconSize - sliceH,
                right = x + sliceW + 0.6f,
                bottom = originY + iconSize,
            ) {
                drawPath(path = notePath, color = activeColor)
            }
        }
    }
}

private fun buildEighthNotePath(path: Path, ox: Float, oy: Float, s: Float) {
    path.reset()
    // Exact single eighth note matching assets/icons/music-note.svg (24x24 viewBox)
    val k = s / 24f
    path.moveTo(ox + 12f * k, oy + 3f * k)
    path.lineTo(ox + 12f * k, oy + 13.55f * k)
    path.arcTo(
        rect = androidx.compose.ui.geometry.Rect(
            left = ox + 6f * k,
            top = oy + 13f * k,
            right = ox + 14f * k,
            bottom = oy + 21f * k,
        ),
        startAngleDegrees = -60f,
        sweepAngleDegrees = -300f,
        forceMoveTo = false,
    )
    path.lineTo(ox + 14f * k, oy + 7f * k)
    path.lineTo(ox + 18f * k, oy + 7f * k)
    path.lineTo(ox + 18f * k, oy + 3f * k)
    path.close()
}

private class MaskFilterCache {
    var lastRadius: Float = -1f
    var filter: BlurMaskFilter? = null

    fun applyTo(paint: Paint, radiusPx: Float) {
        val quantized = (radiusPx * 4f).roundToInt() / 4f
        if (quantized != lastRadius) {
            lastRadius = quantized
            filter = if (quantized > 0.1f) {
                BlurMaskFilter(quantized, BlurMaskFilter.Blur.NORMAL)
            } else {
                null
            }
            paint.maskFilter = filter
        }
    }
}

@Composable
private fun LyricBlockCanvas(
    rows: List<LockedRow>,
    typeface: Typeface,
    fill: BlockFill,
    params: PaintParams,
    blockHeightPx: Float,
) {
    val density = LocalDensity.current
    val heightDp = with(density) { blockHeightPx.toDp().coerceAtLeast(16.dp) }
    val paint = remember(typeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
            this.typeface = typeface
        }
    }
    val glowPaint = remember(typeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
            this.typeface = typeface
        }
    }
    val blurPaint = remember(typeface) {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            isSubpixelText = true
            this.typeface = typeface
        }
    }
    val glowMaskCache = remember { MaskFilterCache() }
    val blurMaskCache = remember { MaskFilterCache() }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp),
    ) {
        if (rows.isEmpty()) return@Canvas

        val blockH = rows.size * params.baseLineHeightPx
        val paintFontPx = params.baseFontPx * params.paintScale
        val paintLineHPx = params.baseLineHeightPx * params.paintScale
        val yOffset = blockH * (1f - params.paintScale) * 0.5f

        paint.textSize = paintFontPx
        glowPaint.textSize = paintFontPx
        blurPaint.textSize = paintFontPx

        val fm = paint.fontMetrics
        val glyphH = fm.descent - fm.ascent
        val baselineDelta = (paintLineHPx - glyphH) * 0.5f - fm.ascent
        val canvas = drawContext.canvas.nativeCanvas
        val tintRgb = params.activeTint

        fun rowXFor(rowWidth: Float, pushShift: Float): Float {
            val base = when (params.align) {
                RowAlign.Left -> 0f
                RowAlign.Center -> (size.width - rowWidth) * 0.5f
                RowAlign.Right -> size.width - rowWidth
            }
            return base + pushShift
        }

        fun paintWithAlpha(
            targetPaint: Paint,
            text: String,
            x: Float,
            baselineY: Float,
            alpha: Float,
            tint: Color = tintRgb,
        ) {
            val clamped = alpha.coerceIn(0f, 1f)
            val a = (clamped * 255f).toInt()
            if (a <= 0) return
            targetPaint.color = tint.copy(alpha = clamped).toArgb()
            canvas.drawText(text, x, baselineY, targetPaint)
        }

        fun paintSubpixelChar(
            targetPaint: Paint,
            ch: String,
            x: Float,
            baselineY: Float,
            alpha: Float,
            tint: Color = tintRgb,
        ) {
            if (alpha <= 0.004f) return
            val yFloor = floor(baselineY)
            val frac = baselineY - yFloor
            if (frac < 0.01f || frac > 0.99f) {
                paintWithAlpha(targetPaint, ch, x, if (frac >= 0.99f) yFloor + 1f else yFloor, alpha, tint)
            } else {
                paintWithAlpha(targetPaint, ch, x, yFloor, alpha * sqrt(1f - frac), tint)
                paintWithAlpha(targetPaint, ch, x, yFloor + 1f, alpha * sqrt(frac), tint)
            }
        }

        when (fill) {
            is BlockFill.Inactive, is BlockFill.Crossfade -> {
                val effAlpha = when (fill) {
                    is BlockFill.Inactive -> fill.alpha
                    is BlockFill.Crossfade -> fill.fromAlpha + (fill.toAlpha - fill.fromAlpha) * fill.t.coerceIn(0f, 1f)
                    is BlockFill.Sweep -> 1f
                }
                val doBlur = params.blurPx > 0.3f && params.distAbs <= 4
                if (doBlur) {
                    val blurRadiusPx = (params.blurPx * params.uiScale * 0.85f).coerceIn(0.5f, 20f * params.uiScale)
                    blurMaskCache.applyTo(blurPaint, blurRadiusPx)
                }
                for (rowIdx in rows.indices) {
                    val row = rows[rowIdx]
                    if (row.text.isEmpty()) continue
                    val rowW = paint.measureText(row.text)
                    val rowX = rowXFor(rowW, 0f)
                    val baselineY = yOffset + rowIdx * paintLineHPx + baselineDelta
                    if (doBlur) {
                        paintWithAlpha(blurPaint, row.text, rowX, baselineY, effAlpha, Color.White)
                    } else {
                        paintWithAlpha(paint, row.text, rowX, baselineY, effAlpha, Color.White)
                    }
                }
            }

            is BlockFill.Sweep -> {
                val unsweptAlpha = fill.unsweptAlpha
                val brightAlpha = fill.brightAlpha
                val mode = fill.mode
                val rowWidths = FloatArray(rows.size) { idx ->
                    if (rows[idx].text.isEmpty()) 0f else paint.measureText(rows[idx].text)
                }
                val lineRowFills = when (mode) {
                    is SweepMode.Line -> rowFills(rowWidths, mode.frac)
                    is SweepMode.Word -> null
                }
                val curWordInLine = when (mode) {
                    is SweepMode.Word -> mode.wordSpans.firstOrNull { mode.posMs < it.endMs.toDouble() }
                    is SweepMode.Line -> null
                }
                val glowEnabledNow = params.glow && params.glowAlpha > 0f
                val glowBlurPx = if (glowEnabledNow) {
                    (params.glowRadius * 0.65f * params.uiScale).coerceIn(2f, 24f * params.uiScale)
                } else {
                    0f
                }
                if (glowEnabledNow) {
                    glowMaskCache.applyTo(glowPaint, glowBlurPx)
                }
                val softEdgePx = 20f * params.uiScale
                val halfSoftPx = softEdgePx * 0.5f
                var globalCharIdx = 0

                for (rowIdx in rows.indices) {
                    val row = rows[rowIdx]
                    val len = row.text.length
                    if (len == 0) continue

                    val rawRowY = yOffset + rowIdx * paintLineHPx
                    val rowY = floor(rawRowY)
                    val baselineY = rowY + baselineDelta
                    val dimW = rowWidths[rowIdx]

                    // Precompute prefix widths for accurate kerning-aware character positions
                    val xPos = FloatArray(len + 1)
                    for (k in 1..len) {
                        xPos[k] = paint.measureText(row.text, 0, k)
                    }

                    val rowBounceWords: List<WordCharSpan> = if (mode is SweepMode.Word && params.stylized && params.liftPx > 0f) {
                        mode.wordSpans.filter { w ->
                            w.charEnd > row.startChar &&
                                w.charStart < row.endChar &&
                                wordBounceEnvelope(mode.posMs, w.startMs, w.endMs) > 0.001f
                        }
                    } else {
                        emptyList()
                    }

                    val baseState: RowSweepState = when (mode) {
                        is SweepMode.Word -> {
                            if (curWordInLine != null) {
                                val dur = max(120L, curWordInLine.endMs - curWordInLine.startMs).toDouble()
                                val frac = ((mode.posMs - curWordInLine.startMs.toDouble()) / dur)
                                    .toFloat()
                                    .coerceIn(0f, 1f)
                                when {
                                    row.endChar <= curWordInLine.charStart -> RowSweepState(dimW + 24f, len, len, null)
                                    row.startChar >= curWordInLine.charEnd -> RowSweepState(-1f, 0, 0, null)
                                    else -> {
                                        val ls = (curWordInLine.charStart - row.startChar).coerceIn(0, len)
                                        val le = (curWordInLine.charEnd - row.startChar).coerceIn(0, len)
                                        val x0 = xPos[ls]
                                        val x1 = xPos[le]
                                        RowSweepState(
                                            sweepPx = x0 + (x1 - x0) * frac,
                                            winStart = ls,
                                            winEnd = le,
                                            pushWord = PushWord(ls, le, frac),
                                        )
                                    }
                                }
                            } else {
                                RowSweepState(dimW + 24f, len, len, null)
                            }
                        }

                        is SweepMode.Line -> {
                            val fillPx = lineRowFills?.getOrNull(rowIdx) ?: 0f
                            when {
                                fillPx >= dimW - 0.5f -> RowSweepState(dimW + 24f, len, len, null)
                                fillPx <= 0.01f -> RowSweepState(-1f, 0, 0, null)
                                else -> {
                                    val halfWin = 1.5f * paintFontPx
                                    var ws = len
                                    for (i in 0 until len) {
                                        if (xPos[i + 1] >= fillPx - halfWin) {
                                            ws = i
                                            break
                                        }
                                    }
                                    var we = ws
                                    for (i in ws until len) {
                                        if (xPos[i] <= fillPx + halfWin) {
                                            we = i + 1
                                        } else {
                                            break
                                        }
                                    }
                                    RowSweepState(fillPx, ws, we, null)
                                }
                            }
                        }
                    }

                    var winS = baseState.winStart
                    var winE = baseState.winEnd
                    val sweepPx = baseState.sweepPx
                    val pushWord = baseState.pushWord

                    if (rowBounceWords.isNotEmpty()) {
                        if (pushWord == null) {
                            winS = len
                            winE = 0
                        }
                        for (w in rowBounceWords) {
                            val ls = (w.charStart - row.startChar).coerceIn(0, len)
                            val le = (w.charEnd - row.startChar).coerceIn(0, len)
                            if (ls < le) {
                                winS = min(winS, ls)
                                winE = max(winE, le)
                            }
                        }
                    }

                    // Fast path: completely unswept row with no bouncing words
                    if (sweepPx < 0f && rowBounceWords.isEmpty()) {
                        val rowX = rowXFor(dimW, 0f)
                        paintWithAlpha(paint, row.text, rowX, baselineY, unsweptAlpha, Color.White)
                        globalCharIdx += row.text.codePointCount(0, len)
                        continue
                    }

                    // Fast path: completely swept row with no active window or bouncing words
                    if (sweepPx >= dimW + 1f && winS >= len && rowBounceWords.isEmpty()) {
                        val rowX = rowXFor(dimW, 0f)
                        if (glowEnabledNow) {
                            val gAlpha = (params.glowAlpha * 0.85f * brightAlpha).coerceIn(0f, 1f)
                            paintWithAlpha(glowPaint, row.text, rowX, baselineY, gAlpha)
                        }
                        paintWithAlpha(paint, row.text, rowX, baselineY, brightAlpha)
                        globalCharIdx += row.text.codePointCount(0, len)
                        continue
                    }

                    val hasWin = winS < winE
                    val tp: Float
                    val pushTotal: Float
                    if (params.stylized && params.wordPush && pushWord != null) {
                        val wf = pushWord.frac
                        val env = smoothstep(0f, 0.25f, wf) * (1f - smoothstep(0.85f, 1f, wf))
                        val perChar = 0.035f * paintFontPx * env
                        val nChars = row.text.codePointCount(pushWord.localStart, pushWord.localEnd)
                        val maxPush = 0.18f * paintFontPx
                        tp = perChar
                        pushTotal = min(max(0, nChars - 1) * perChar, maxPush)
                    } else {
                        tp = 0f
                        pushTotal = 0f
                    }

                    val alignShift = when (params.align) {
                        RowAlign.Left -> 0f
                        RowAlign.Center -> -pushTotal * 0.5f
                        RowAlign.Right -> -pushTotal
                    }
                    val rowX = rowXFor(dimW, alignShift)
                    val xWs = xPos[winS]
                    val xWe = xPos[winE]

                    // 1) Bright segment before active window
                    if (winS > 0) {
                        clipRect(
                            left = rowX - glowBlurPx - 4f,
                            top = rowY - glowBlurPx - 8f,
                            right = rowX + xWs,
                            bottom = rowY + paintLineHPx + glowBlurPx + 8f,
                        ) {
                            if (glowEnabledNow) {
                                val gAlpha = (params.glowAlpha * 0.85f * brightAlpha).coerceIn(0f, 1f)
                                paintWithAlpha(glowPaint, row.text, rowX, baselineY, gAlpha)
                            }
                            paintWithAlpha(paint, row.text, rowX, baselineY, brightAlpha)
                        }
                    }

                    // 2) Per-character active window (soft sweep + push + bounce + wave + glow)
                    if (hasWin) {
                        val prefixCodePoints = row.text.codePointCount(0, winS)
                        var idx = winS
                        var j = 0
                        while (idx < winE) {
                            val cp = row.text.codePointAt(idx)
                            val charCount = Character.charCount(cp)
                            val nextIdx = (idx + charCount).coerceAtMost(winE)
                            val lineCharIdx = row.startChar + idx
                            val cxL = xPos[idx]
                            val cxR = xPos[nextIdx]
                            val cxMid = 0.5f * (cxL + cxR)

                            val charPush: Float
                            val charSweep: Float
                            if (pushWord != null) {
                                charPush = when {
                                    idx < pushWord.localStart -> 0f
                                    idx < pushWord.localEnd -> {
                                        val jPush = row.text.codePointCount(pushWord.localStart, idx)
                                        min(jPush * tp, pushTotal)
                                    }
                                    else -> pushTotal
                                }
                                charSweep = if (idx < pushWord.localStart) {
                                    1f
                                } else {
                                    ((sweepPx - cxMid + halfSoftPx) / softEdgePx).coerceIn(0f, 1f)
                                }
                            } else if (sweepPx >= dimW + 1f) {
                                charPush = 0f
                                charSweep = 1f
                            } else {
                                charPush = 0f
                                charSweep = ((sweepPx - cxMid + halfSoftPx) / softEdgePx).coerceIn(0f, 1f)
                            }

                            val bounceDy = if (!params.stylized || params.liftPx <= 0f) {
                                0f
                            } else if (mode is SweepMode.Word) {
                                val bw = rowBounceWords.firstOrNull { lineCharIdx >= it.charStart && lineCharIdx < it.charEnd }
                                if (bw != null) {
                                    -params.liftPx * params.uiScale * wordBounceEnvelope(mode.posMs, bw.startMs, bw.endMs)
                                } else {
                                    0f
                                }
                            } else {
                                val dn = (cxMid - sweepPx) / max(0.6f * paintFontPx, 1f)
                                -params.liftPx * params.uiScale * exp(-dn * dn)
                            }

                            val waveDy = if (params.letterWave) {
                                val waveEnv = when {
                                    pushWord != null -> sin(pushWord.frac * PI.toFloat())
                                    mode is SweepMode.Word -> 0f
                                    else -> {
                                        val dn = (cxMid - sweepPx) / max(0.9f * paintFontPx, 1f)
                                        exp(-dn * dn)
                                    }
                                }
                                val gIdx = globalCharIdx + prefixCodePoints + j
                                sin(params.waveElapsed * 2.6f - gIdx * 0.28f) * (1.2f * params.uiScale) * waveEnv
                            } else {
                                0f
                            }

                            val chStr = row.text.substring(idx, nextIdx)
                            val chX = rowX + cxL + charPush
                            val chBaselineY = baselineY + bounceDy + waveDy
                            val chAlpha = unsweptAlpha + (brightAlpha - unsweptAlpha) * charSweep

                            if (glowEnabledNow && charSweep > 0.08f) {
                                val gAlpha = (params.glowAlpha * 0.90f * brightAlpha * charSweep).coerceIn(0f, 1f)
                                paintSubpixelChar(glowPaint, chStr, chX, chBaselineY, gAlpha)
                            }

                            paintSubpixelChar(paint, chStr, chX, chBaselineY, chAlpha)
                            idx = nextIdx
                            j++
                        }
                    }

                    // 3) Unswept dim segment after active window
                    if (winE < len) {
                        val afterX = rowX + pushTotal
                        val maskX = rowX + xWe + pushTotal
                        val maskW = max(0f, dimW - xWe + 8f)
                        clipRect(
                            left = maskX,
                            top = rowY - 8f,
                            right = maskX + maskW,
                            bottom = rowY + paintLineHPx + 8f,
                        ) {
                            paintWithAlpha(paint, row.text, afterX, baselineY, unsweptAlpha, Color.White)
                        }
                    }

                    globalCharIdx += row.text.codePointCount(0, len)
                }
            }
        }
    }
}

private fun lerpColor(a: Color, b: Color, t: Float): Color {
    val f = t.coerceIn(0f, 1f)
    return Color(
        red = a.red + (b.red - a.red) * f,
        green = a.green + (b.green - a.green) * f,
        blue = a.blue + (b.blue - a.blue) * f,
        alpha = a.alpha + (b.alpha - a.alpha) * f,
    )
}
