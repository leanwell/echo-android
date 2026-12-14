package com.leanwell.echo.ui.screens.player

import androidx.compose.animation.core.CubicBezierEasing
import uniffi.echo_core.AppSettings
import uniffi.echo_core.LyricWord
import uniffi.echo_core.LyricsAlign
import uniffi.echo_core.LyricsTheme
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal const val BOUNCE_TAIL_MS = 200.0
internal const val INTRO_NOTE_MIN_GAP_MS = 2000L
internal const val INTERLUDE_NOTE_MIN_GAP_MS = 4500L
internal const val NOTE_FADE_IN_MS = 300.0
internal const val NOTE_FADE_OUT_MS = 300.0

internal data class InterludeSlot(
    val beforeLineIndex: Int,
    val startMs: Long,
    val endMs: Long,
) {
    val isIntro: Boolean
        get() = beforeLineIndex == 0

    val durationMs: Long
        get() = (endMs - startMs).coerceAtLeast(1L)
}

internal data class InterludeNoteVisual(
    val fillFrac: Float,
    val opacity: Float,
)

internal fun computeInterludeSlots(
    startMsList: List<Long>,
    effectiveEndMsList: List<Long>,
    isPlain: Boolean,
): List<InterludeSlot> {
    if (isPlain || startMsList.isEmpty()) {
        return emptyList()
    }
    val slots = ArrayList<InterludeSlot>()
    if (startMsList[0] >= INTRO_NOTE_MIN_GAP_MS) {
        slots += InterludeSlot(
            beforeLineIndex = 0,
            startMs = 0L,
            endMs = startMsList[0],
        )
    }
    var runningMaxEndMs = 0L
    for (i in 0 until startMsList.lastIndex) {
        val lineEnd = effectiveEndMsList.getOrElse(i) { startMsList[i] }.coerceAtLeast(startMsList[i])
        runningMaxEndMs = max(runningMaxEndMs, lineEnd)
        val nextStart = startMsList[i + 1]
        if (nextStart - runningMaxEndMs >= INTERLUDE_NOTE_MIN_GAP_MS) {
            slots += InterludeSlot(
                beforeLineIndex = i + 1,
                startMs = runningMaxEndMs,
                endMs = nextStart,
            )
        }
    }
    return slots
}

internal fun findActiveInterlude(
    slots: List<InterludeSlot>,
    posMs: Long,
): InterludeSlot? = slots.firstOrNull { posMs >= it.startMs && posMs < it.endMs }

internal fun computeInterludeNoteVisual(
    slot: InterludeSlot,
    smoothPosMs: Double,
): InterludeNoteVisual {
    val startD = slot.startMs.toDouble()
    val endD = slot.endMs.toDouble()
    if (smoothPosMs < startD) {
        return InterludeNoteVisual(fillFrac = 0f, opacity = 0f)
    }
    if (smoothPosMs < endD) {
        val raw = ((smoothPosMs - startD) / slot.durationMs.toDouble()).toFloat().coerceIn(0f, 1f)
        val fillFrac = (raw * 0.85f + (raw * raw * (3f - 2f * raw)) * 0.15f).coerceIn(0f, 1f)
        val opacity = if (slot.isIntro) {
            1f
        } else {
            val fadeIn = ((smoothPosMs - startD) / NOTE_FADE_IN_MS).toFloat().coerceIn(0f, 1f)
            fadeIn * fadeIn * (3f - 2f * fadeIn)
        }
        return InterludeNoteVisual(fillFrac = fillFrac, opacity = opacity)
    }
    if (smoothPosMs < endD + NOTE_FADE_OUT_MS) {
        val fadeOut = ((smoothPosMs - endD) / NOTE_FADE_OUT_MS).toFloat().coerceIn(0f, 1f)
        val opacity = 1f - fadeOut * fadeOut * (3f - 2f * fadeOut)
        return InterludeNoteVisual(fillFrac = 1f, opacity = opacity)
    }
    return InterludeNoteVisual(fillFrac = 1f, opacity = 0f)
}

internal data class CubicBezier(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
) {
    private fun sampleX(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * x1 + 3f * inv * u * u * x2 + u * u * u
    }

    private fun sampleXDeriv(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * x1 +
            6f * inv * u * (x2 - x1) +
            3f * u * u * (1f - x2)
    }

    private fun sampleY(u: Float): Float {
        val inv = 1f - u
        return 3f * inv * inv * u * y1 + 3f * inv * u * u * y2 + u * u * u
    }

    fun ease(t: Float): Float {
        val clamped = t.coerceIn(0f, 1f)
        if (clamped <= 0f) return 0f
        if (clamped >= 1f) return 1f

        var u = clamped
        var converged = false
        for (i in 0 until 8) {
            val err = sampleX(u) - clamped
            if (abs(err) < 1e-5f) {
                converged = true
                break
            }
            val d = sampleXDeriv(u)
            if (abs(d) < 1e-6f) {
                break
            }
            val next = u - err / d
            if (next < 0f || next > 1f) {
                break
            }
            u = next
        }

        if (!converged) {
            var lo = 0f
            var hi = 1f
            u = clamped
            for (i in 0 until 16) {
                val x = sampleX(u)
                if (abs(x - clamped) < 1e-5f) {
                    break
                }
                if (x < clamped) {
                    lo = u
                } else {
                    hi = u
                }
                u = 0.5f * (lo + hi)
            }
        }

        return sampleY(u).coerceIn(0f, 1f)
    }

    fun toComposeEasing(): CubicBezierEasing = CubicBezierEasing(x1, y1, x2, y2)
}

internal data class DepthStyle(
    val alpha: Float,
    val blurPx: Float,
    val scale: Float,
) {
    fun lerp(other: DepthStyle, t: Float): DepthStyle {
        val f = t.coerceIn(0f, 1f)
        return DepthStyle(
            alpha = alpha + (other.alpha - alpha) * f,
            blurPx = blurPx + (other.blurPx - blurPx) * f,
            scale = scale + (other.scale - scale) * f,
        )
    }
}

internal data class ThemeMotion(
    val scrollMs: Float,
    val scrollCurve: CubicBezier,
    val focusMs: Float,
    val focusCurve: CubicBezier,
    val anchor: Float,
    val unsweptAlpha: Float,
    val past: List<DepthStyle>,
    val upcoming: List<DepthStyle>,
    val activeScale: Float,
    val glowAlpha: Float,
    val glowRadius: Float,
    val liftPx: Float,
    val wordPush: Boolean,
    val sweep: Boolean,
    val crossfadeMs: Float,
    val staggerMs: Float,
    val edgeTop: Float,
    val edgeBottom: Float,
)

internal fun themeMotion(theme: LyricsTheme): ThemeMotion {
    val defaultCurve = CubicBezier(0.785f, 0.14f, 0.11f, 0.945f)
    return when (theme) {
        LyricsTheme.DEFAULT -> ThemeMotion(
            scrollMs = 490f,
            scrollCurve = defaultCurve,
            focusMs = 490f,
            focusCurve = defaultCurve,
            anchor = 0.39f,
            unsweptAlpha = 0.44f,
            past = List(4) { DepthStyle(0.42f, 0f, 1.0f) },
            upcoming = List(4) { DepthStyle(0.42f, 0f, 1.0f) },
            activeScale = 1.0f,
            glowAlpha = 0.10f,
            glowRadius = 8.0f,
            liftPx = 2.2f,
            wordPush = true,
            sweep = true,
            crossfadeMs = 0f,
            staggerMs = 0f,
            edgeTop = 0.08f,
            edgeBottom = 0.88f,
        )

        LyricsTheme.APPLE_MUSIC -> {
            val curve = CubicBezier(0.22f, 1.0f, 0.36f, 1.0f)
            ThemeMotion(
                scrollMs = 370f,
                scrollCurve = curve,
                focusMs = 380f,
                focusCurve = curve,
                anchor = 0.27f,
                unsweptAlpha = 0.42f,
                past = listOf(
                    DepthStyle(0.28f, 2.0f, 0.98f),
                    DepthStyle(0.22f, 3.2f, 0.98f),
                    DepthStyle(0.16f, 4.5f, 0.98f),
                    DepthStyle(0.10f, 4.5f, 0.98f),
                ),
                upcoming = listOf(
                    DepthStyle(0.28f, 1.25f, 0.98f),
                    DepthStyle(0.24f, 2.75f, 0.97f),
                    DepthStyle(0.18f, 5.0f, 0.96f),
                    DepthStyle(0.16f, 5.0f, 0.96f),
                ),
                activeScale = 1.0f,
                glowAlpha = 0.32f,
                glowRadius = 18.0f,
                liftPx = 2.8f,
                wordPush = true,
                sweep = true,
                crossfadeMs = 0f,
                staggerMs = 30.0f,
                edgeTop = 0.10f,
                edgeBottom = 0.88f,
            )
        }

        LyricsTheme.DYNAMIC_BACKGROUND -> {
            val curve = CubicBezier(0.80f, 0.22f, 0.085f, 0.835f)
            ThemeMotion(
                scrollMs = 400f,
                scrollCurve = curve,
                focusMs = 400f,
                focusCurve = curve,
                anchor = 0.37f,
                unsweptAlpha = 0.42f,
                past = List(4) { DepthStyle(0.40f, 0f, 1.0f) },
                upcoming = List(4) { DepthStyle(0.41f, 0f, 1.0f) },
                activeScale = 1.0f,
                glowAlpha = 0.10f,
                glowRadius = 10.0f,
                liftPx = 1.8f,
                wordPush = true,
                sweep = true,
                crossfadeMs = 0f,
                staggerMs = 0f,
                edgeTop = 0.14f,
                edgeBottom = 0.82f,
            )
        }

        LyricsTheme.HDR -> {
            val curve = CubicBezier(1.0f, 0.135f, 0.20f, 0.89f)
            ThemeMotion(
                scrollMs = 466f,
                scrollCurve = curve,
                focusMs = 450f,
                focusCurve = curve,
                anchor = 0.33f,
                unsweptAlpha = 0.29f,
                past = listOf(
                    DepthStyle(0.15f, 3.0f, 0.98f),
                    DepthStyle(0.13f, 3.0f, 0.98f),
                    DepthStyle(0.10f, 3.5f, 0.98f),
                    DepthStyle(0.06f, 3.5f, 0.98f),
                ),
                upcoming = List(4) { DepthStyle(0.25f, 0f, 1.0f) },
                activeScale = 1.0f,
                glowAlpha = 0.20f,
                glowRadius = 12.0f,
                liftPx = 3.0f,
                wordPush = true,
                sweep = true,
                crossfadeMs = 0f,
                staggerMs = 0f,
                edgeTop = 0.10f,
                edgeBottom = 0.88f,
            )
        }

        LyricsTheme.MINIMAL -> ThemeMotion(
            scrollMs = 370f,
            scrollCurve = CubicBezier(0.35f, 0.30f, 0.25f, 0.90f),
            focusMs = 215f,
            focusCurve = CubicBezier(0.25f, 0.1f, 0.25f, 1.0f),
            anchor = 0.405f,
            unsweptAlpha = 0.10f,
            past = listOf(
                DepthStyle(0.55f, 0f, 1.0f),
                DepthStyle(0.45f, 0f, 1.0f),
                DepthStyle(0.40f, 0f, 1.0f),
                DepthStyle(0.40f, 0f, 1.0f),
            ),
            upcoming = listOf(
                DepthStyle(0.10f, 0f, 1.0f),
                DepthStyle(0.08f, 0f, 1.0f),
                DepthStyle(0.06f, 0f, 1.0f),
                DepthStyle(0.06f, 0f, 1.0f),
            ),
            activeScale = 1.0f,
            glowAlpha = 0f,
            glowRadius = 0f,
            liftPx = 0f,
            wordPush = false,
            sweep = false,
            crossfadeMs = 215.0f,
            staggerMs = 0f,
            edgeTop = 0f,
            edgeBottom = 1.0f,
        )

        LyricsTheme.SPOTLIGHT -> {
            val curve = CubicBezier(0.80f, 0.11f, 0.08f, 0.90f)
            ThemeMotion(
                scrollMs = 517f,
                scrollCurve = curve,
                focusMs = 517f,
                focusCurve = curve,
                anchor = 0.388f,
                unsweptAlpha = 0.30f,
                past = listOf(
                    DepthStyle(0.20f, 2.5f, 0.98f),
                    DepthStyle(0.17f, 3.0f, 0.98f),
                    DepthStyle(0.14f, 3.5f, 0.98f),
                    DepthStyle(0.10f, 3.5f, 0.98f),
                ),
                upcoming = listOf(
                    DepthStyle(0.31f, 0f, 1.0f),
                    DepthStyle(0.23f, 0f, 1.0f),
                    DepthStyle(0.23f, 0f, 1.0f),
                    DepthStyle(0.23f, 0f, 1.0f),
                ),
                activeScale = 1.0f,
                glowAlpha = 0.24f,
                glowRadius = 14.0f,
                liftPx = 2.0f,
                wordPush = true,
                sweep = true,
                crossfadeMs = 0f,
                staggerMs = 0f,
                edgeTop = 0.06f,
                edgeBottom = 0.94f,
            )
        }

        LyricsTheme.LUCID -> ThemeMotion(
            scrollMs = 450f,
            scrollCurve = defaultCurve,
            focusMs = 280f,
            focusCurve = CubicBezier(0.33f, 1.0f, 0.68f, 1.0f),
            anchor = 0.50f,
            unsweptAlpha = 0.28f,
            past = listOf(
                DepthStyle(0.42f, 0f, 1.0f),
                DepthStyle(0.28f, 0f, 1.0f),
                DepthStyle(0.18f, 0f, 1.0f),
                DepthStyle(0.18f, 0f, 1.0f),
            ),
            upcoming = listOf(
                DepthStyle(0.42f, 0f, 1.0f),
                DepthStyle(0.28f, 0f, 1.0f),
                DepthStyle(0.18f, 0f, 1.0f),
                DepthStyle(0.18f, 0f, 1.0f),
            ),
            activeScale = 1.06f,
            glowAlpha = 0.13f,
            glowRadius = 8.0f,
            liftPx = 2.6f,
            wordPush = true,
            sweep = true,
            crossfadeMs = 0f,
            staggerMs = 0f,
            edgeTop = 0f,
            edgeBottom = 1.0f,
        )
    }
}

internal fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val span = edge1 - edge0
    if (abs(span) < 1e-6f) {
        return if (x >= edge1) 1f else 0f
    }
    val t = ((x - edge0) / span).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

internal fun depthFor(motion: ThemeMotion, dist: Int, focusFade: Boolean): DepthStyle {
    if (dist == 0) {
        return DepthStyle(alpha = 1.0f, blurPx = 0f, scale = motion.activeScale)
    }
    if (!focusFade) {
        return DepthStyle(alpha = 0.60f, blurPx = 0f, scale = 1.0f)
    }
    val slot = (abs(dist) - 1).coerceIn(0, 3)
    return if (dist < 0) motion.past[slot] else motion.upcoming[slot]
}

internal data class ActiveSet(
    val focus: Int?,
    val active: List<Int>,
)

internal fun computeActive(
    startMsList: List<Long>,
    endMsList: List<Long>,
    isPlain: Boolean,
    adjPosMs: Long,
): ActiveSet {
    if (isPlain || startMsList.isEmpty()) {
        return ActiveSet(focus = null, active = emptyList())
    }
    // Find first index where startMs > adjPosMs (partition_point(|l| l.start_ms <= pos_ms))
    var lo = 0
    var hi = startMsList.size
    while (lo < hi) {
        val mid = (lo + hi) ushr 1
        if (startMsList[mid] <= adjPosMs) {
            lo = mid + 1
        } else {
            hi = mid
        }
    }
    if (lo == 0) {
        return ActiveSet(focus = null, active = emptyList())
    }
    val focusIdx = lo - 1
    val startScan = (focusIdx - 8).coerceAtLeast(0)
    val active = ArrayList<Int>(focusIdx - startScan + 1)
    for (i in startScan..focusIdx) {
        val lineStart = startMsList[i]
        val lineEnd = endMsList.getOrElse(i) { lineStart }
        if (i == focusIdx || (lineStart <= adjPosMs && adjPosMs < lineEnd)) {
            active.add(i)
        }
    }
    return ActiveSet(focus = focusIdx, active = active)
}

internal fun rowFills(rowWidths: FloatArray, frac: Float): FloatArray {
    var total = 0f
    for (w in rowWidths) {
        total += w
    }
    var remaining = frac.coerceIn(0f, 1f) * total
    return FloatArray(rowWidths.size) { idx ->
        val w = rowWidths[idx].coerceAtLeast(0f)
        val fill = remaining.coerceIn(0f, w)
        remaining = (remaining - w).coerceAtLeast(0f)
        fill
    }
}

internal fun wordBounceEnvelope(posMs: Double, startMs: Long, endMs: Long): Float {
    val start = startMs.toDouble()
    val end = max(endMs, startMs + 120L).toDouble()
    if (posMs <= start || posMs >= end + BOUNCE_TAIL_MS) {
        return 0f
    }
    val dur = end - start
    val attack = min((dur * 0.35).coerceIn(60.0, 180.0), dur * 0.8)
    return if (posMs < start + attack) {
        val t = ((posMs - start) / attack).coerceIn(0.0, 1.0).toFloat()
        sin(t * (PI.toFloat() / 2f))
    } else if (posMs <= end) {
        val holdDur = max(dur - attack, 1.0)
        val t = ((posMs - (start + attack)) / holdDur).coerceIn(0.0, 1.0).toFloat()
        1f - 0.18f * (1f - cos(t * (PI.toFloat() / 2f)))
    } else {
        val t = ((posMs - end) / BOUNCE_TAIL_MS).coerceIn(0.0, 1.0).toFloat()
        0.82f * (1f - t * t * (3f - 2f * t))
    }
}

internal fun stepSmoothClock(
    currentSmoothMs: Double,
    targetPosMs: Double,
    dtSeconds: Double,
    isPlaying: Boolean,
): Double {
    val dt = dtSeconds.coerceIn(0.0, 0.05)
    if (!isPlaying || abs(targetPosMs - currentSmoothMs) > 180.0) {
        return targetPosMs.coerceAtLeast(0.0)
    }
    val predicted = currentSmoothMs + dt * 1000.0
    val diff = targetPosMs - predicted
    return (predicted + diff * min(dt * 10.0, 1.0)).coerceAtLeast(0.0)
}

internal fun computeEdgeFade(
    lineCenterY: Float,
    scrollY: Float,
    viewportHeight: Float,
    edgeTop: Float,
    edgeBottom: Float,
): Float {
    val vpH = max(viewportHeight, 1f)
    val vpY = lineCenterY - scrollY
    val yFrac = (vpY / vpH).coerceIn(0f, 1f)
    val topFade = if (edgeTop > 0f) smoothstep(0f, edgeTop, yFrac) else 1f
    val botFade = if (edgeBottom < 1f) 1f - smoothstep(edgeBottom, 1f, yFrac) else 1f
    return (topFade * botFade).coerceIn(0f, 1f)
}

internal fun formatBackgroundText(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return ""
    return if (trimmed.startsWith('(') && trimmed.endsWith(')')) {
        trimmed
    } else {
        "($trimmed)"
    }
}

internal data class WordCharSpan(
    val charStart: Int,
    val charEnd: Int,
    val startMs: Long,
    val endMs: Long,
)

internal fun resolveWordCharRanges(text: String, words: List<LyricWord>): List<WordCharSpan> {
    if (text.isEmpty() || words.isEmpty()) return emptyList()
    val spans = ArrayList<WordCharSpan>(words.size)
    var cursor = 0
    for (w in words) {
        val needle = w.text.trim()
        if (needle.isEmpty()) continue
        val foundAt = text.indexOf(needle, startIndex = cursor)
        if (foundAt < 0) continue
        val charEnd = (foundAt + needle.length).coerceAtMost(text.length)
        cursor = charEnd
        spans += WordCharSpan(
            charStart = foundAt,
            charEnd = charEnd,
            startMs = w.startMs.toLong(),
            endMs = w.endMs.toLong(),
        )
    }
    return spans
}

internal fun applyLyricsThemePreset(settings: AppSettings, theme: LyricsTheme): AppSettings {
    var lyrics = settings.lyricsSettings.copy(theme = theme)
    var shader = settings.shaderSettings
    when (theme) {
        LyricsTheme.DEFAULT -> {
            lyrics = lyrics.copy(
                align = LyricsAlign.LEFT,
                glow = true,
                focusFade = true,
                stylizedAnimations = true,
                letterWave = false,
                fontSize = 32f,
                lineGap = 24f,
            )
        }

        LyricsTheme.HDR -> {
            lyrics = lyrics.copy(
                align = LyricsAlign.LEFT,
                glow = true,
                focusFade = true,
                stylizedAnimations = true,
                fontSize = 34f,
            )
            shader = shader.copy(
                saturation = 1.75f,
                opacity = 0.95f,
                dimBrightArtwork = true,
                dimStrength = 0.35f,
            )
        }

        LyricsTheme.SPOTLIGHT -> {
            lyrics = lyrics.copy(
                align = LyricsAlign.LEFT,
                glow = true,
                focusFade = true,
                stylizedAnimations = true,
                fontSize = 36f,
                lineGap = 28f,
            )
        }

        LyricsTheme.MINIMAL -> {
            lyrics = lyrics.copy(
                align = LyricsAlign.LEFT,
                glow = false,
                focusFade = true,
                stylizedAnimations = true,
                letterWave = false,
                fontSize = 30f,
                lineGap = 20f,
            )
        }

        LyricsTheme.APPLE_MUSIC -> {
            lyrics = lyrics.copy(
                align = LyricsAlign.LEFT,
                glow = false,
                focusFade = true,
                stylizedAnimations = true,
                letterWave = false,
                fontSize = 34f,
                lineGap = 26f,
            )
        }

        LyricsTheme.DYNAMIC_BACKGROUND -> {
            lyrics = lyrics.copy(
                align = LyricsAlign.LEFT,
                glow = true,
                focusFade = true,
                stylizedAnimations = true,
            )
            shader = shader.copy(
                enabled = true,
                opacity = 1.0f,
                saturation = 1.65f,
                warpIntensity = 0.85f,
            )
        }

        LyricsTheme.LUCID -> {
            lyrics = lyrics.copy(
                align = LyricsAlign.CENTER,
                glow = true,
                focusFade = true,
                stylizedAnimations = true,
                letterWave = true,
                fontSize = 32f,
                lineGap = 30f,
            )
        }
    }
    return settings.copy(
        lyricsSettings = lyrics,
        shaderSettings = shader,
    )
}
