package com.leanwell.echo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import uniffi.echo_core.EqPreset
import uniffi.echo_core.KaraokeDspFallback
import uniffi.echo_core.KaraokeMethod
import uniffi.echo_core.LyricsAlign
import uniffi.echo_core.LyricsSource
import uniffi.echo_core.LyricsTheme

class SettingsJsonCodecTest {

    @Test
    fun exportAndImport_roundTripsCustomizedSettings() {
        val base = SettingsJsonCodec.defaultAppSettings(radioEnabled = true)
        val customized = base.copy(
            uiScale = 1.15f,
            crossfadeEnabled = true,
            crossfadeIntensity = 0.80f,
            gameMode = true,
            includeYoutubeVideos = false,
            lyricsSettings = base.lyricsSettings.copy(
                theme = LyricsTheme.APPLE_MUSIC,
                align = LyricsAlign.LEFT,
                fontSize = 38.0f,
                lineGap = 32.0f,
                offsetMs = -250L,
                translateLyrics = true,
                translationLang = "ja",
                romanizeLyrics = true,
                bounceLevel = 1.3f,
            ),
            shaderSettings = base.shaderSettings.copy(
                opacity = 0.72f,
                saturation = 1.85f,
                dithering = 0.015f,
                dimBrightArtwork = true,
                dimStrength = 0.45f,
                beatThreshold = 0.55f,
                speedMultiplier = 6.0f,
                scaleBoostPct = 4.5f,
                animatedCoverArt = true,
                fullBleedRotatingBlur = true,
                glassTopPicks = true,
            ),
            motionSettings = base.motionSettings.copy(
                fluidness = 1.0f,
                sleekCurves = false,
            ),
            karaokeSettings = base.karaokeSettings.copy(
                enabled = true,
                method = KaraokeMethod.SPECTRAL_CENTER,
                fallbackDsp = KaraokeDspFallback.SPECTRAL_CENTER,
                vocalReduction = 0.85f,
                spectralAggressiveness = 3.0f,
            ),
            eqSettings = base.eqSettings.copy(
                enabled = true,
                preset = EqPreset.CUSTOM,
                bandsDb = listOf(4f, 3f, 2f, 0f, -1f, 1f, 2.5f, 3f, 4f, 5f),
                intensity = 1.25f,
            ),
        )

        val json = SettingsJsonCodec.exportAppSettingsJson(customized)
        val imported = SettingsJsonCodec.importAppSettingsJson(json, base).getOrThrow()

        assertEquals(customized.uiScale, imported.uiScale, 0.001f)
        assertEquals(customized.crossfadeEnabled, imported.crossfadeEnabled)
        assertEquals(customized.crossfadeIntensity, imported.crossfadeIntensity, 0.001f)
        assertEquals(customized.gameMode, imported.gameMode)
        assertEquals(customized.includeYoutubeVideos, imported.includeYoutubeVideos)
        assertEquals(LyricsTheme.APPLE_MUSIC, imported.lyricsSettings.theme)
        assertEquals(LyricsAlign.LEFT, imported.lyricsSettings.align)
        assertEquals(38.0f, imported.lyricsSettings.fontSize, 0.01f)
        assertEquals(-250L, imported.lyricsSettings.offsetMs)
        assertEquals("ja", imported.lyricsSettings.translationLang)
        assertEquals(5, imported.lyricsSettings.sourceOrder.size)
        assertEquals(0.72f, imported.shaderSettings.opacity, 0.001f)
        assertEquals(1.85f, imported.shaderSettings.saturation, 0.001f)
        assertEquals(0.015f, imported.shaderSettings.dithering, 0.0005f)
        assertTrue(imported.shaderSettings.dimBrightArtwork)
        assertTrue(imported.shaderSettings.animatedCoverArt)
        assertTrue(imported.shaderSettings.fullBleedRotatingBlur)
        assertTrue(imported.shaderSettings.glassTopPicks)
        assertEquals(1.0f, imported.motionSettings.fluidness, 0.001f)
        assertEquals(KaraokeMethod.SPECTRAL_CENTER, imported.karaokeSettings.method)
        assertEquals(EqPreset.CUSTOM, imported.eqSettings.preset)
        assertEquals(10, imported.eqSettings.bandsDb.size)
        assertEquals(4.0f, imported.eqSettings.bandsDb[0], 0.01f)
        assertEquals(1.25f, imported.eqSettings.intensity, 0.01f)
    }

    @Test
    fun import_normalizesMissingSourcesAndRejectsInvalidJson() {
        val base = SettingsJsonCodec.defaultAppSettings()
        val partial = """{"lyrics_settings":{"source_order":[{"source":"Lrclib","enabled":false}]}}"""
        val parsed = SettingsJsonCodec.importAppSettingsJson(partial, base).getOrThrow()

        assertEquals(5, parsed.lyricsSettings.sourceOrder.size)
        assertEquals(LyricsSource.LRCLIB, parsed.lyricsSettings.sourceOrder.first().source)
        assertEquals(false, parsed.lyricsSettings.sourceOrder.first().enabled)

        val invalid = SettingsJsonCodec.importAppSettingsJson("{not-json", base)
        assertTrue(invalid.isFailure)
    }
}
