package com.leanwell.echo.ui.screens.player

import com.leanwell.echo.data.SettingsJsonCodec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.echo_core.LyricWord
import uniffi.echo_core.LyricsAlign
import uniffi.echo_core.LyricsTheme
import kotlin.math.abs

class LyricsMotionTest {

    @Test
    fun bezierEndpointsAndMonotonicity_holdForAllThemes() {
        for (theme in LyricsTheme.entries) {
            val m = themeMotion(theme)
            for (curve in listOf(m.scrollCurve, m.focusCurve)) {
                assertEquals(0f, curve.ease(0f), 1e-4f)
                assertEquals(1f, curve.ease(1f), 1e-4f)
                var prev = 0f
                for (i in 1..20) {
                    val y = curve.ease(i / 20f)
                    assertTrue("non-monotonic for $theme at $i: $y < $prev", y >= prev - 1e-4f)
                    prev = y
                }
            }
        }
    }

    @Test
    fun computeActive_handlesBeforeFirstLineOverlapAndPlain() {
        val starts = listOf(1000L, 4000L)
        val ends = listOf(6000L, 8000L)

        val before = computeActive(starts, ends, isPlain = false, adjPosMs = 500L)
        assertNull(before.focus)
        assertTrue(before.active.isEmpty())

        val overlap = computeActive(starts, ends, isPlain = false, adjPosMs = 5000L)
        assertEquals(1, overlap.focus)
        assertEquals(listOf(0, 1), overlap.active)

        val plain = computeActive(starts, ends, isPlain = true, adjPosMs = 5000L)
        assertNull(plain.focus)
        assertTrue(plain.active.isEmpty())
    }

    @Test
    fun rowFills_distributesSequentiallyAcrossWrappedRows() {
        val f1 = rowFills(floatArrayOf(100f, 50f), 0.5f)
        assertEquals(75f, f1[0], 1e-3f)
        assertEquals(0f, f1[1], 1e-3f)

        val f2 = rowFills(floatArrayOf(100f, 50f), 0.8f)
        assertEquals(100f, f2[0], 1e-3f)
        assertEquals(20f, f2[1], 1e-3f)
    }

    @Test
    fun wordBounceEnvelope_matchesAttackHoldAnd200msTail() {
        assertEquals(0f, wordBounceEnvelope(999.0, 1000L, 1400L), 1e-5f)
        assertEquals(0f, wordBounceEnvelope(1000.0, 1000L, 1400L), 1e-5f)
        val peak = wordBounceEnvelope(1140.0, 1000L, 1400L)
        assertEquals(1.0f, peak, 1e-3f)
        val atEnd = wordBounceEnvelope(1400.0, 1000L, 1400L)
        assertEquals(0.82f, atEnd, 1e-3f)
        val inTail = wordBounceEnvelope(1500.0, 1000L, 1400L)
        assertTrue(inTail > 0.35f && inTail < atEnd)
        assertEquals(0f, wordBounceEnvelope(1600.0, 1000L, 1400L), 1e-5f)
    }

    @Test
    fun stepSmoothClock_snapsOnPauseOrLargeDriftAndConvergesWithin180ms() {
        assertEquals(5000.0, stepSmoothClock(1000.0, 5000.0, 0.016, isPlaying = false), 1e-3)
        assertEquals(5000.0, stepSmoothClock(1000.0, 5000.0, 0.016, isPlaying = true), 1e-3)

        val stepped = stepSmoothClock(1000.0, 1060.0, 0.016, isPlaying = true)
        assertTrue(stepped > 1016.0 && stepped < 1060.0)
    }

    @Test
    fun resolveWordCharRanges_andFormatBackgroundText_workAccurately() {
        val text = "Look at the stars, look how they shine"
        val words = listOf(
            LyricWord(100uL, 300uL, "Look "),
            LyricWord(300uL, 500uL, "missingWord"),
            LyricWord(500uL, 800uL, "stars"),
            LyricWord(900uL, 1200uL, "look"),
        )
        val spans = resolveWordCharRanges(text, words)
        assertEquals(3, spans.size)
        assertEquals("Look", text.substring(spans[0].charStart, spans[0].charEnd))
        assertEquals("stars", text.substring(spans[1].charStart, spans[1].charEnd))
        assertEquals("look", text.substring(spans[2].charStart, spans[2].charEnd))

        assertEquals("(yeah yeah)", formatBackgroundText("yeah yeah"))
        assertEquals("(yeah yeah)", formatBackgroundText(" (yeah yeah) "))
        assertEquals("", formatBackgroundText("   "))
    }

    @Test
    fun applyLyricsThemePreset_appliesAllThemePresets() {
        val base = SettingsJsonCodec.defaultAppSettings()

        val def = applyLyricsThemePreset(base, LyricsTheme.DEFAULT)
        assertEquals(LyricsAlign.LEFT, def.lyricsSettings.align)
        assertTrue(def.lyricsSettings.glow)
        assertFalse(def.lyricsSettings.letterWave)
        assertEquals(32f, def.lyricsSettings.fontSize, 0.01f)
        assertEquals(24f, def.lyricsSettings.lineGap, 0.01f)

        val hdr = applyLyricsThemePreset(base, LyricsTheme.HDR)
        assertEquals(LyricsAlign.LEFT, hdr.lyricsSettings.align)
        assertEquals(34f, hdr.lyricsSettings.fontSize, 0.01f)
        assertEquals(1.75f, hdr.shaderSettings.saturation, 0.01f)
        assertEquals(0.95f, hdr.shaderSettings.opacity, 0.01f)
        assertTrue(hdr.shaderSettings.dimBrightArtwork)
        assertEquals(0.35f, hdr.shaderSettings.dimStrength, 0.01f)

        val spot = applyLyricsThemePreset(base, LyricsTheme.SPOTLIGHT)
        assertEquals(36f, spot.lyricsSettings.fontSize, 0.01f)
        assertEquals(28f, spot.lyricsSettings.lineGap, 0.01f)

        val minimal = applyLyricsThemePreset(base, LyricsTheme.MINIMAL)
        assertFalse(minimal.lyricsSettings.glow)
        assertEquals(30f, minimal.lyricsSettings.fontSize, 0.01f)
        assertEquals(20f, minimal.lyricsSettings.lineGap, 0.01f)

        val apple = applyLyricsThemePreset(base, LyricsTheme.APPLE_MUSIC)
        assertFalse(apple.lyricsSettings.glow)
        assertEquals(34f, apple.lyricsSettings.fontSize, 0.01f)
        assertEquals(26f, apple.lyricsSettings.lineGap, 0.01f)

        val dyn = applyLyricsThemePreset(base, LyricsTheme.DYNAMIC_BACKGROUND)
        assertTrue(dyn.shaderSettings.enabled)
        assertEquals(1.0f, dyn.shaderSettings.opacity, 0.01f)
        assertEquals(1.65f, dyn.shaderSettings.saturation, 0.01f)
        assertEquals(0.85f, dyn.shaderSettings.warpIntensity, 0.01f)

        val lucid = applyLyricsThemePreset(base, LyricsTheme.LUCID)
        assertEquals(LyricsAlign.CENTER, lucid.lyricsSettings.align)
        assertTrue(lucid.lyricsSettings.glow)
        assertTrue(lucid.lyricsSettings.letterWave)
        assertEquals(32f, lucid.lyricsSettings.fontSize, 0.01f)
        assertEquals(30f, lucid.lyricsSettings.lineGap, 0.01f)
    }

    @Test
    fun depthFor_matchesDistanceAndFocusFadeRules() {
        val spot = themeMotion(LyricsTheme.SPOTLIGHT)
        assertEquals(1.0f, depthFor(spot, 0, focusFade = true).alpha, 1e-4f)
        assertEquals(0.60f, depthFor(spot, -2, focusFade = false).alpha, 1e-4f)
        assertEquals(0.20f, depthFor(spot, -1, focusFade = true).alpha, 1e-4f)
        assertEquals(2.5f, depthFor(spot, -1, focusFade = true).blurPx, 1e-4f)
        assertEquals(0.31f, depthFor(spot, 1, focusFade = true).alpha, 1e-4f)
        assertEquals(0.10f, depthFor(spot, -10, focusFade = true).alpha, 1e-4f)

        val lucid = themeMotion(LyricsTheme.LUCID)
        assertEquals(1.06f, depthFor(lucid, 0, focusFade = true).scale, 1e-4f)
        assertTrue(abs(computeEdgeFade(100f, 0f, 1000f, 0.1f, 0.9f) - 1f) < 1e-3f)
    }

    @Test
    fun computeInterludeSlots_detectsIntroAndMidSongBreaksRespectingDuetEnds() {
        val starts = listOf(3000L, 6000L, 14000L, 16500L, 25000L)
        val ends = listOf(8000L, 8500L, 16000L, 21000L, 29000L)

        val slots = computeInterludeSlots(starts, ends, isPlain = false)
        assertEquals(2, slots.size)
        // Intro slot before line 0 (>= 2000ms)
        assertEquals(0, slots[0].beforeLineIndex)
        assertEquals(0L, slots[0].startMs)
        assertEquals(3000L, slots[0].endMs)
        assertTrue(slots[0].isIntro)
        // Mid-song slot before line 2: max end is 8500ms, next start is 14000ms (gap 5500ms >= 4500ms)
        // Line 3->4 gap is 25000 - 21000 = 4000ms (< 4500ms), so omitted.
        assertEquals(2, slots[1].beforeLineIndex)
        assertEquals(8500L, slots[1].startMs)
        assertEquals(14000L, slots[1].endMs)
        assertFalse(slots[1].isIntro)

        assertTrue(computeInterludeSlots(starts, ends, isPlain = true).isEmpty())
    }

    @Test
    fun interludeVisual_handlesActiveFillAndFadeTransitions() {
        val midSlot = InterludeSlot(beforeLineIndex = 2, startMs = 10_000L, endMs = 20_000L)
        assertEquals(midSlot, findActiveInterlude(listOf(midSlot), 12_000L))
        assertNull(findActiveInterlude(listOf(midSlot), 20_000L))

        val early = computeInterludeNoteVisual(midSlot, 10_150.0)
        assertTrue(early.opacity > 0.1f && early.opacity < 0.9f)
        assertTrue(early.fillFrac > 0f && early.fillFrac < 0.1f)

        val mid = computeInterludeNoteVisual(midSlot, 15_000.0)
        assertEquals(1f, mid.opacity, 1e-4f)
        assertEquals(0.5f, mid.fillFrac, 1e-4f)

        val fadeOut = computeInterludeNoteVisual(midSlot, 20_150.0)
        assertEquals(1f, fadeOut.fillFrac, 1e-4f)
        assertEquals(0.5f, fadeOut.opacity, 1e-3f)

        val done = computeInterludeNoteVisual(midSlot, 20_350.0)
        assertEquals(0f, done.opacity, 1e-4f)
    }
}
