package com.leanwell.echo.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MotionArtValidationTest {

    @Test
    fun isAllowedMotionVideoUrl_acceptsOnlyHttpsMvodAppleHost() {
        assertTrue(
            MotionArtManager.isAllowedMotionVideoUrl(
                "https://mvod.itunes.apple.com/itunes-assets/HLSVideo123/loop.mp4",
            ),
        )
        assertTrue(
            MotionArtManager.isAllowedMotionVideoUrl(
                "HTTPS://MVOD.ITUNES.APPLE.COM/path/cover.mp4",
            ),
        )
        assertFalse(MotionArtManager.isAllowedMotionVideoUrl("http://mvod.itunes.apple.com/loop.mp4"))
        assertFalse(MotionArtManager.isAllowedMotionVideoUrl("https://evil.com/mvod.itunes.apple.com.mp4"))
        assertFalse(MotionArtManager.isAllowedMotionVideoUrl("file:///sdcard/evil.mp4"))
        assertFalse(MotionArtManager.isAllowedMotionVideoUrl(""))
    }

    @Test
    fun buildCacheKey_splitsPrimaryArtistAndNormalizesCase() {
        assertEquals(
            "the weeknd|after hours",
            MotionArtManager.buildCacheKey("The Weeknd, Ariana Grande", "  After Hours  "),
        )
        assertEquals(
            "ive|i've mine",
            MotionArtManager.buildCacheKey("IVE & Friends", "I'VE MINE"),
        )
    }

    @Test
    fun extractVideoUrlFromJson_parsesEscapedUrlSafely() {
        val body = """{"videoUrl":"https:\/\/mvod.itunes.apple.com\/assets\/cover720.mp4"}"""
        assertEquals(
            "https://mvod.itunes.apple.com/assets/cover720.mp4",
            MotionArtManager.extractVideoUrlFromJson(body),
        )
    }
}
