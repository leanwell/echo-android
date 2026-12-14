package com.leanwell.echo.ui.shader

import androidx.compose.ui.graphics.Color
import uniffi.echo_core.AmbientPaletteBridge
import uniffi.echo_core.ShaderSettings
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

const val SHADER_TEXTURE_SIZE = 56
const val SHADER_INV_ZOOM = 1f / 1.82f
const val SHADER_REBUILD_DEBOUNCE_MS = 80L
const val SHADER_CROSSFADE_CLEANUP_BUFFER_MS = 120L
const val AMBIENT_TICK_SECS = 0.05f

data class AmbientMotionState(
    val ambientAngleDeg: Float = 0f,
    val audioLevelSmoothed: Float = 0f,
    val beatPulse: Float = 0f,
)

fun computeGaussianSigma(blurPasses: Int): Float =
    (1.0f + blurPasses.coerceIn(1, 16) * 0.75f).coerceIn(1.5f, 14.0f)

/**
 * Applies Rec.709 saturation boost and a 2-pass separable Gaussian blur to a 56x56 ARGB buffer.
 */
fun saturateAndBlur56(
    sourceArgb: IntArray,
    saturation: Float,
    blurPasses: Int,
): IntArray {
    val size = SHADER_TEXTURE_SIZE
    val count = size * size
    require(sourceArgb.size == count) {
        "Expected ${count} pixels for 56x56 shader source, got ${sourceArgb.size}"
    }

    val sat = saturation.coerceIn(0.5f, 2.0f)
    val rIn = FloatArray(count)
    val gIn = FloatArray(count)
    val bIn = FloatArray(count)

    for (i in 0 until count) {
        val px = sourceArgb[i]
        val r = ((px ushr 16) and 0xFF) / 255f
        val g = ((px ushr 8) and 0xFF) / 255f
        val b = (px and 0xFF) / 255f
        val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
        rIn[i] = (luma + (r - luma) * sat).coerceIn(0f, 1f)
        gIn[i] = (luma + (g - luma) * sat).coerceIn(0f, 1f)
        bIn[i] = (luma + (b - luma) * sat).coerceIn(0f, 1f)
    }

    val sigma = computeGaussianSigma(blurPasses)
    val radius = ceil((sigma * 3.0f).toDouble()).toInt().coerceAtLeast(1)
    val kernel = FloatArray(radius * 2 + 1)
    var weightSum = 0f
    for (k in -radius..radius) {
        val d = k / sigma
        val w = exp((-0.5f * d * d).toDouble()).toFloat()
        kernel[k + radius] = w
        weightSum += w
    }
    if (weightSum > 0f) {
        for (i in kernel.indices) {
            kernel[i] /= weightSum
        }
    }

    val rTmp = FloatArray(count)
    val gTmp = FloatArray(count)
    val bTmp = FloatArray(count)

    // Horizontal pass with clamp-to-edge
    for (y in 0 until size) {
        val rowOffset = y * size
        for (x in 0 until size) {
            var sr = 0f
            var sg = 0f
            var sb = 0f
            for (k in -radius..radius) {
                val sx = (x + k).coerceIn(0, size - 1)
                val w = kernel[k + radius]
                val idx = rowOffset + sx
                sr += rIn[idx] * w
                sg += gIn[idx] * w
                sb += bIn[idx] * w
            }
            val outIdx = rowOffset + x
            rTmp[outIdx] = sr
            gTmp[outIdx] = sg
            bTmp[outIdx] = sb
        }
    }

    val outArgb = IntArray(count)
    // Vertical pass with clamp-to-edge
    for (y in 0 until size) {
        for (x in 0 until size) {
            var sr = 0f
            var sg = 0f
            var sb = 0f
            for (k in -radius..radius) {
                val sy = (y + k).coerceIn(0, size - 1)
                val w = kernel[k + radius]
                val idx = sy * size + x
                sr += rTmp[idx] * w
                sg += gTmp[idx] * w
                sb += bTmp[idx] * w
            }
            val ri = (sr * 255f).roundToInt().coerceIn(0, 255)
            val gi = (sg * 255f).roundToInt().coerceIn(0, 255)
            val bi = (sb * 255f).roundToInt().coerceIn(0, 255)
            outArgb[y * size + x] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
    }

    return outArgb
}

fun stepAmbientMotion(
    prev: AmbientMotionState,
    rawAudioLevel: Float,
    isPlaying: Boolean,
    audioReactive: Boolean,
    animationSpeed: Float,
    beatThreshold: Float,
    speedMultiplier: Float,
    dtSeconds: Float,
): AmbientMotionState {
    val dt = dtSeconds.coerceIn(0f, 0.1f)
    if (dt <= 0f) return prev

    val ticks = dt / AMBIENT_TICK_SECS
    val raw = if (isPlaying && audioReactive) rawAudioLevel.coerceIn(0f, 1f) else 0f

    val alphaSmooth = 1f - 0.65f.pow(ticks)
    var audioLevel = prev.audioLevelSmoothed + (raw - prev.audioLevelSmoothed) * alphaSmooth

    val thr = beatThreshold.coerceIn(0.05f, 1.0f)
    val target = if (isPlaying && audioReactive && raw >= thr) {
        ((raw - thr) / max(1f - thr, 0.05f)).coerceIn(0.25f, 1.0f)
    } else {
        0f
    }
    val decay = 0.80f.pow(ticks)
    var beatPulse = max(prev.beatPulse * decay, target)

    if (!isPlaying && beatPulse < 0.01f) {
        beatPulse = 0f
        audioLevel = 0f
    }

    val angle = if (isPlaying) {
        val baseDeg = 36f * animationSpeed.coerceAtLeast(0f) * dt
        val boost = if (audioReactive) {
            1f + beatPulse * (speedMultiplier - 1f).coerceAtLeast(0f)
        } else {
            1f
        }
        (((prev.ambientAngleDeg + baseDeg * boost) % 360f) + 360f) % 360f
    } else {
        prev.ambientAngleDeg
    }

    return AmbientMotionState(
        ambientAngleDeg = angle,
        audioLevelSmoothed = audioLevel.coerceIn(0f, 1f),
        beatPulse = beatPulse.coerceIn(0f, 1f),
    )
}

fun shouldRunAmbientTimer(
    enabled: Boolean,
    hasTexture: Boolean,
    isExpandedOpen: Boolean,
    showOnBrowsePages: Boolean,
    isAudioMeterVisible: Boolean,
    isAppVisible: Boolean,
    isWindowFocused: Boolean,
    pauseWhenInactive: Boolean,
    isPlaying: Boolean,
    beatPulse: Float,
    animationSpeed: Float,
    audioReactive: Boolean,
    isGameMode: Boolean,
): Boolean {
    if (isGameMode || !isAppVisible) return false
    if (pauseWhenInactive && !isWindowFocused) return false
    val activePlayOrPulse = isPlaying || beatPulse > 0.01f
    if (!activePlayOrPulse) return false

    val shaderVisible = enabled && hasTexture && (isExpandedOpen || showOnBrowsePages)
    val shaderNeedsTick = shaderVisible && (animationSpeed > 0.001f || audioReactive)
    val meterNeedsTick = isAudioMeterVisible && audioReactive
    return shaderNeedsTick || meterNeedsTick
}

fun computePulseScaleMult(
    audioReactive: Boolean,
    beatPulse: Float,
    scaleBoostPct: Float,
): Float = if (audioReactive) {
    1f + beatPulse.coerceIn(0f, 1f) * (scaleBoostPct.coerceIn(0f, 10f) / 100f)
} else {
    1f
}

fun computeDimAlpha(
    dimBrightArtwork: Boolean,
    coverLuminance: Float,
    dimStrength: Float,
): Float = if (dimBrightArtwork && coverLuminance > 0.50f) {
    (((coverLuminance - 0.50f) / 0.50f).coerceIn(0f, 1f) * dimStrength.coerceAtLeast(0f))
        .coerceIn(0f, 0.75f)
} else {
    0f
}

fun easeOutQuint(t: Float): Float {
    val inv = 1f - t.coerceIn(0f, 1f)
    return 1f - inv * inv * inv * inv * inv
}

fun hslToColor(h: Float, s: Float, l: Float): Color {
    val hue = ((h % 1f) + 1f) % 1f
    val sat = s.coerceIn(0f, 1f)
    val light = l.coerceIn(0f, 1f)
    if (sat <= 0f) {
        return Color(red = light, green = light, blue = light, alpha = 1f)
    }
    val q = if (light < 0.5f) {
        light * (1f + sat)
    } else {
        light + sat - light * sat
    }
    val p = 2f * light - q
    return Color(
        red = hueToRgbChannel(p, q, hue + 1f / 3f).coerceIn(0f, 1f),
        green = hueToRgbChannel(p, q, hue).coerceIn(0f, 1f),
        blue = hueToRgbChannel(p, q, hue - 1f / 3f).coerceIn(0f, 1f),
        alpha = 1f,
    )
}

private fun hueToRgbChannel(p: Float, q: Float, rawT: Float): Float {
    var t = rawT
    if (t < 0f) t += 1f
    if (t > 1f) t -= 1f
    if (t < 1f / 6f) return p + (q - p) * 6f * t
    if (t < 0.5f) return q
    if (t < 2f / 3f) return p + (q - p) * (2f / 3f - t) * 6f
    return p
}

fun rgbaUIntToColor(rgba: UInt): Color {
    val r = ((rgba shr 24) and 0xFFu).toInt() / 255f
    val g = ((rgba shr 16) and 0xFFu).toInt() / 255f
    val b = ((rgba shr 8) and 0xFFu).toInt() / 255f
    val a = (rgba and 0xFFu).toInt() / 255f
    return Color(red = r, green = g, blue = b, alpha = a)
}

fun colorToHueDeg(rgba: UInt): Float {
    val r = ((rgba shr 24) and 0xFFu).toInt() / 255f
    val g = ((rgba shr 16) and 0xFFu).toInt() / 255f
    val b = ((rgba shr 8) and 0xFFu).toInt() / 255f
    val maxC = maxOf(r, g, b)
    val minC = minOf(r, g, b)
    val delta = maxC - minC
    if (delta < 1e-5f) return 0f
    val rawHue = when (maxC) {
        r -> ((g - b) / delta) % 6f
        g -> ((b - r) / delta) + 2f
        else -> ((r - g) / delta) + 4f
    }
    val deg = rawHue * 60f
    return ((deg % 360f) + 360f) % 360f
}

fun hueDegToRgbaUInt(hueDeg: Float): UInt {
    val normalizedHue = (((hueDeg % 360f) + 360f) % 360f) / 360f
    val col = hslToColor(normalizedHue, 0.80f, 0.62f)
    val ri = (col.red * 255f).roundToInt().coerceIn(0, 255).toUInt()
    val gi = (col.green * 255f).roundToInt().coerceIn(0, 255).toUInt()
    val bi = (col.blue * 255f).roundToInt().coerceIn(0, 255).toUInt()
    return (ri shl 24) or (gi shl 16) or (bi shl 8) or 0xFFu
}

fun resolveSeekbarColor(
    shaderSettings: ShaderSettings?,
    palette: AmbientPaletteBridge,
    shadersEnabled: Boolean,
): Color {
    val effectiveEnabled = shadersEnabled && (shaderSettings?.enabled ?: true)
    return if (effectiveEnabled && (shaderSettings?.seekbarMatchAlbumArt ?: true)) {
        hslToColor(
            h = palette.primaryH,
            s = (palette.primaryS * 1.15f).coerceIn(0.45f, 0.90f),
            l = 0.62f,
        )
    } else {
        rgbaUIntToColor(shaderSettings?.seekbarCustomColor ?: 0x7B5CFAFFu)
    }
}

fun resolveTimestampColor(
    shaderActive: Boolean,
    coverLuminance: Float,
): Color = if (shaderActive && coverLuminance >= 0.45f) {
    Color(0xE012101A)
} else {
    Color(0xDCE8EAF6)
}
