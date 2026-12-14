package com.leanwell.echo

import androidx.compose.ui.graphics.Color
import com.leanwell.echo.data.SettingsJsonCodec
import com.leanwell.echo.ui.shader.AMBIENT_TICK_SECS
import com.leanwell.echo.ui.shader.AmbientMotionState
import com.leanwell.echo.ui.shader.SHADER_TEXTURE_SIZE
import com.leanwell.echo.ui.shader.colorToHueDeg
import com.leanwell.echo.ui.shader.computeDimAlpha
import com.leanwell.echo.ui.shader.computeGaussianSigma
import com.leanwell.echo.ui.shader.computePulseScaleMult
import com.leanwell.echo.ui.shader.easeOutQuint
import com.leanwell.echo.ui.shader.hslToColor
import com.leanwell.echo.ui.shader.hueDegToRgbaUInt
import com.leanwell.echo.ui.shader.resolveSeekbarColor
import com.leanwell.echo.ui.shader.resolveTimestampColor
import com.leanwell.echo.ui.shader.rgbaUIntToColor
import com.leanwell.echo.ui.shader.saturateAndBlur56
import com.leanwell.echo.ui.shader.shouldRunAmbientTimer
import com.leanwell.echo.ui.shader.stepAmbientMotion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.echo_core.AmbientPaletteBridge
import kotlin.math.abs

class AmbientShaderMathTest {

    private fun solid56(argb: Int): IntArray =
        IntArray(SHADER_TEXTURE_SIZE * SHADER_TEXTURE_SIZE) { argb }

    @Test
    fun gaussianSigmaClampsAndMatchesDefault() {
        assertEquals(1.75f, computeGaussianSigma(1), 1e-4f)
        assertEquals(7.0f, computeGaussianSigma(8), 1e-4f)
        assertEquals(13.0f, computeGaussianSigma(16), 1e-4f)
        assertEquals(1.75f, computeGaussianSigma(0), 1e-4f)
        assertEquals(13.0f, computeGaussianSigma(99), 1e-4f)
    }

    @Test
    fun saturateAndBlurPreservesUniformColorAndNeutralGray() {
        val gray = 0xFF808080.toInt()
        val outGray = saturateAndBlur56(solid56(gray), saturation = 2.0f, blurPasses = 8)
        for (px in outGray) {
            assertEquals(gray, px)
        }

        // Pure uniform color with saturation=1.0 stays uniform.
        val coral = 0xFFE06040.toInt()
        val outCoral = saturateAndBlur56(solid56(coral), saturation = 1.0f, blurPasses = 8)
        val first = outCoral[0]
        assertTrue(abs(((first ushr 16) and 0xFF) - 0xE0) <= 1)
        assertTrue(abs(((first ushr 8) and 0xFF) - 0x60) <= 1)
        assertTrue(abs((first and 0xFF) - 0x40) <= 1)
    }

    @Test
    fun saturateBoostsChromaAroundRec709LumaBeforeBlur() {
        // Uniform pixel: (r=0.6, g=0.3, b=0.3) -> luma = 0.2126*0.6 + 0.7152*0.3 + 0.0722*0.3 = 0.36378
        val r0 = (0.6f * 255f).toInt()
        val g0 = (0.3f * 255f).toInt()
        val b0 = (0.3f * 255f).toInt()
        val px = (0xFF shl 24) or (r0 shl 16) or (g0 shl 8) or b0
        val out = saturateAndBlur56(solid56(px), saturation = 1.8f, blurPasses = 1)
        val outR = (out[0] ushr 16) and 0xFF
        val outG = (out[0] ushr 8) and 0xFF
        assertTrue("Expected boosted red > $r0, got $outR", outR > r0)
        assertTrue("Expected reduced green < $g0, got $outG", outG < g0)
    }

    @Test
    fun higherBlurPassesSpreadsImpulseWider() {
        val src = IntArray(SHADER_TEXTURE_SIZE * SHADER_TEXTURE_SIZE) { 0xFF000000.toInt() }
        val c = SHADER_TEXTURE_SIZE / 2
        src[c * SHADER_TEXTURE_SIZE + c] = 0xFFFFFFFF.toInt()

        val lowBlur = saturateAndBlur56(src, saturation = 1.0f, blurPasses = 1)
        val highBlur = saturateAndBlur56(src, saturation = 1.0f, blurPasses = 12)

        val centerLow = lowBlur[c * SHADER_TEXTURE_SIZE + c] and 0xFF
        val centerHigh = highBlur[c * SHADER_TEXTURE_SIZE + c] and 0xFF
        assertTrue("Low blur center ($centerLow) should exceed high blur center ($centerHigh)", centerLow > centerHigh)

        // Symmetric horizontally and vertically around impulse
        assertEquals(
            highBlur[c * SHADER_TEXTURE_SIZE + (c - 3)] and 0xFF,
            highBlur[c * SHADER_TEXTURE_SIZE + (c + 3)] and 0xFF,
        )
        assertEquals(
            highBlur[(c - 3) * SHADER_TEXTURE_SIZE + c] and 0xFF,
            highBlur[(c + 3) * SHADER_TEXTURE_SIZE + c] and 0xFF,
        )
    }

    @Test
    fun motionStepRotatesAt36DegPerSecAndPulsesOnBeat() {
        // 1.0x speed, no beat -> 10 seconds (200 ticks of 50ms) = 360 deg (wraps to 0)
        var state = AmbientMotionState()
        repeat(200) {
            state = stepAmbientMotion(
                prev = state,
                rawAudioLevel = 0.2f,
                isPlaying = true,
                audioReactive = true,
                animationSpeed = 1.0f,
                beatThreshold = 0.75f,
                speedMultiplier = 4.0f,
                dtSeconds = AMBIENT_TICK_SECS,
            )
        }
        assertTrue(state.ambientAngleDeg < 0.01f || abs(state.ambientAngleDeg - 360f) < 0.01f)
        assertEquals(0f, state.beatPulse, 1e-4f)
        assertEquals(0.2f, state.audioLevelSmoothed, 1e-3f)

        // Loud beat at threshold -> jumps to at least 0.25 and boosts rotation speed
        val afterBeat = stepAmbientMotion(
            prev = AmbientMotionState(),
            rawAudioLevel = 0.75f,
            isPlaying = true,
            audioReactive = true,
            animationSpeed = 1.0f,
            beatThreshold = 0.75f,
            speedMultiplier = 4.0f,
            dtSeconds = AMBIENT_TICK_SECS,
        )
        assertEquals(0.25f, afterBeat.beatPulse, 1e-4f)
        // boost = 1 + 0.25*(4-1) = 1.75 -> 1.8 * 1.75 = 3.15 deg in 50ms
        assertEquals(3.15f, afterBeat.ambientAngleDeg, 1e-3f)
        assertEquals(0.75f * 0.35f, afterBeat.audioLevelSmoothed, 1e-4f)

        // Next silent tick decays beatPulse by 0.80x
        val decayed = stepAmbientMotion(
            prev = afterBeat,
            rawAudioLevel = 0.0f,
            isPlaying = true,
            audioReactive = true,
            animationSpeed = 1.0f,
            beatThreshold = 0.75f,
            speedMultiplier = 4.0f,
            dtSeconds = AMBIENT_TICK_SECS,
        )
        assertEquals(0.20f, decayed.beatPulse, 1e-4f)

        // When paused and pulse falls below 0.01, both beatPulse and audioLevelSmoothed snap to 0
        val pausedSnapped = stepAmbientMotion(
            prev = AmbientMotionState(ambientAngleDeg = 42f, audioLevelSmoothed = 0.4f, beatPulse = 0.011f),
            rawAudioLevel = 0.9f,
            isPlaying = false,
            audioReactive = true,
            animationSpeed = 1.0f,
            beatThreshold = 0.75f,
            speedMultiplier = 4.0f,
            dtSeconds = AMBIENT_TICK_SECS,
        )
        assertEquals(42f, pausedSnapped.ambientAngleDeg, 1e-4f)
        assertEquals(0f, pausedSnapped.beatPulse, 1e-4f)
        assertEquals(0f, pausedSnapped.audioLevelSmoothed, 1e-4f)
    }

    @Test
    fun shouldRunAmbientTimerEnforcesAllGates() {
        fun check(
            enabled: Boolean = true,
            hasTexture: Boolean = true,
            isExpandedOpen: Boolean = true,
            showOnBrowsePages: Boolean = false,
            isAudioMeterVisible: Boolean = false,
            isAppVisible: Boolean = true,
            isWindowFocused: Boolean = true,
            pauseWhenInactive: Boolean = true,
            isPlaying: Boolean = true,
            beatPulse: Float = 0f,
            animationSpeed: Float = 1.0f,
            audioReactive: Boolean = true,
            isGameMode: Boolean = false,
        ) = shouldRunAmbientTimer(
            enabled = enabled,
            hasTexture = hasTexture,
            isExpandedOpen = isExpandedOpen,
            showOnBrowsePages = showOnBrowsePages,
            isAudioMeterVisible = isAudioMeterVisible,
            isAppVisible = isAppVisible,
            isWindowFocused = isWindowFocused,
            pauseWhenInactive = pauseWhenInactive,
            isPlaying = isPlaying,
            beatPulse = beatPulse,
            animationSpeed = animationSpeed,
            audioReactive = audioReactive,
            isGameMode = isGameMode,
        )

        assertTrue(check())
        assertFalse(check(enabled = false))
        assertFalse(check(hasTexture = false))
        assertFalse(check(isGameMode = true))
        assertFalse(check(isAppVisible = false))
        assertFalse(check(isWindowFocused = false, pauseWhenInactive = true))
        assertTrue(check(isWindowFocused = false, pauseWhenInactive = false))
        assertFalse(check(isExpandedOpen = false, showOnBrowsePages = false))
        assertTrue(check(isExpandedOpen = false, showOnBrowsePages = true))
        assertFalse(check(isPlaying = false, beatPulse = 0f))
        assertTrue(check(isPlaying = false, beatPulse = 0.1f))
        assertFalse(check(animationSpeed = 0f, audioReactive = false))
        assertTrue(check(enabled = false, hasTexture = false, isExpandedOpen = false, isAudioMeterVisible = true, audioReactive = true))
    }

    @Test
    fun dimAlphaPulseScaleEaseOutQuintAndAdaptiveColorsMatchSpec() {
        assertEquals(1.0f, computePulseScaleMult(audioReactive = false, beatPulse = 1f, scaleBoostPct = 5f), 1e-4f)
        assertEquals(1.02f, computePulseScaleMult(audioReactive = true, beatPulse = 1f, scaleBoostPct = 2f), 1e-4f)

        assertEquals(0f, computeDimAlpha(dimBrightArtwork = false, coverLuminance = 0.9f, dimStrength = 0.5f), 1e-4f)
        assertEquals(0f, computeDimAlpha(dimBrightArtwork = true, coverLuminance = 0.50f, dimStrength = 0.5f), 1e-4f)
        assertEquals(0.35f, computeDimAlpha(dimBrightArtwork = true, coverLuminance = 1.0f, dimStrength = 0.35f), 1e-4f)

        assertEquals(0f, easeOutQuint(0f), 1e-5f)
        assertEquals(1f, easeOutQuint(1f), 1e-5f)
        assertEquals(1f - 0.5f * 0.5f * 0.5f * 0.5f * 0.5f, easeOutQuint(0.5f), 1e-5f)

        // HSL pure red -> (1, 0, 0)
        val red = hslToColor(0f, 1f, 0.5f)
        assertEquals(1f, red.red, 1e-3f)
        assertEquals(0f, red.green, 1e-3f)
        assertEquals(0f, red.blue, 1e-3f)

        // Timestamp adaptive contrast
        assertEquals(Color(0xE012101A), resolveTimestampColor(shaderActive = true, coverLuminance = 0.45f))
        assertEquals(Color(0xDCE8EAF6), resolveTimestampColor(shaderActive = true, coverLuminance = 0.44f))
        assertEquals(Color(0xDCE8EAF6), resolveTimestampColor(shaderActive = false, coverLuminance = 0.90f))

        // Seekbar color: match album art vs custom
        val defaults = SettingsJsonCodec.defaultShaderSettings()
        val palette = AmbientPaletteBridge(0.0f, 0.50f, 0.18f, 0.25f, 0.45f, 0.14f)
        val matched = resolveSeekbarColor(defaults, palette, shadersEnabled = true)
        val expectedMatched = hslToColor(0.0f, 0.575f, 0.62f)
        assertEquals(expectedMatched.red, matched.red, 1e-3f)
        assertEquals(expectedMatched.green, matched.green, 1e-3f)
        assertEquals(expectedMatched.blue, matched.blue, 1e-3f)

        val custom = resolveSeekbarColor(defaults.copy(seekbarMatchAlbumArt = false), palette, shadersEnabled = true)
        assertEquals(rgbaUIntToColor(0x7B5CFAFFu), custom)

        // Hue roundtrip
        val encoded = hueDegToRgbaUInt(120f)
        assertEquals(120f, colorToHueDeg(encoded), 1.5f)
    }
}
