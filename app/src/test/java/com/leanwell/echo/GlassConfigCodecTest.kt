package com.leanwell.echo

import com.leanwell.echo.ui.glass.EchoGlassConfigs
import com.leanwell.echo.ui.glass.GlassConfigCodec
import com.leanwell.echo.ui.glass.GlassParams
import com.leanwell.echo.ui.glass.GlassTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassConfigCodecTest {

    @Test
    fun serializeAndDeserialize_roundTripsCustomParamsAndDefaults() {
        val custom = GlassParams(
            frostDp = 14.25f,
            refraction = 0.62f,
            curve = 0.44f,
            edge = 0.12f,
            dispersion = 0.35f,
            saturation = 1.75f,
            contrast = 1.25f,
            tintAlpha = 0.18f,
        )
        val encoded = GlassConfigCodec.serializeParams(custom)
        val decoded = GlassConfigCodec.deserializeParams(encoded, EchoGlassConfigs.DefaultNavbar)

        assertEquals(custom.frostDp, decoded.frostDp, 0.001f)
        assertEquals(custom.refraction, decoded.refraction, 0.001f)
        assertEquals(custom.curve, decoded.curve, 0.001f)
        assertEquals(custom.edge, decoded.edge, 0.001f)
        assertEquals(custom.dispersion, decoded.dispersion, 0.001f)
        assertEquals(custom.saturation, decoded.saturation, 0.001f)
        assertEquals(custom.contrast, decoded.contrast, 0.001f)
        assertEquals(custom.tintAlpha, decoded.tintAlpha, 0.001f)

        val defaults = EchoGlassConfigs()
        for (target in GlassTarget.entries) {
            val orig = defaults.forTarget(target)
            val roundTripped = GlassConfigCodec.deserializeParams(
                GlassConfigCodec.serializeParams(orig),
                GlassParams(0f, 0f, 0f, 0f, 0f, 0f, 0f, 0f),
            )
            assertEquals(orig.frostDp, roundTripped.frostDp, 0.001f)
            assertEquals(orig.refraction, roundTripped.refraction, 0.001f)
            assertEquals(orig.curve, roundTripped.curve, 0.001f)
            assertEquals(orig.edge, roundTripped.edge, 0.001f)
            assertEquals(orig.dispersion, roundTripped.dispersion, 0.001f)
            assertEquals(orig.saturation, roundTripped.saturation, 0.001f)
            assertEquals(orig.contrast, roundTripped.contrast, 0.001f)
            assertEquals(orig.tintAlpha, roundTripped.tintAlpha, 0.001f)
        }
    }

    @Test
    fun deserialize_clampsOutOfRangeValues() {
        val fallback = EchoGlassConfigs.DefaultPopup
        val tooHigh = GlassConfigCodec.deserializeParams("99,5,2,1.5,3,9,9,2", fallback)
        assertEquals(30f, tooHigh.frostDp, 0.0001f)
        assertEquals(1f, tooHigh.refraction, 0.0001f)
        assertEquals(1f, tooHigh.curve, 0.0001f)
        assertEquals(0.5f, tooHigh.edge, 0.0001f)
        assertEquals(1f, tooHigh.dispersion, 0.0001f)
        assertEquals(2.5f, tooHigh.saturation, 0.0001f)
        assertEquals(2.5f, tooHigh.contrast, 0.0001f)
        assertEquals(0.6f, tooHigh.tintAlpha, 0.0001f)

        val tooLow = GlassConfigCodec.deserializeParams("-5,-1,-1,-0.2,-1,-3,-2,-0.5", fallback)
        assertEquals(0f, tooLow.frostDp, 0.0001f)
        assertEquals(0f, tooLow.refraction, 0.0001f)
        assertEquals(0f, tooLow.curve, 0.0001f)
        assertEquals(0f, tooLow.edge, 0.0001f)
        assertEquals(0f, tooLow.dispersion, 0.0001f)
        assertEquals(0f, tooLow.saturation, 0.0001f)
        assertEquals(0f, tooLow.contrast, 0.0001f)
        assertEquals(0f, tooLow.tintAlpha, 0.0001f)
    }

    @Test
    fun deserialize_returnsFallbackOnInvalidOrNonFiniteInputs() {
        val fallback = EchoGlassConfigs.DefaultOtherModal

        assertEquals(fallback, GlassConfigCodec.deserializeParams(null, fallback))
        assertEquals(fallback, GlassConfigCodec.deserializeParams("   ", fallback))
        assertEquals(fallback, GlassConfigCodec.deserializeParams("1,2,3", fallback))
        assertEquals(fallback, GlassConfigCodec.deserializeParams("1,2,3,4,5,6,7,8,9", fallback))
        assertEquals(fallback, GlassConfigCodec.deserializeParams("1,abc,3,4,5,6,7,8", fallback))
        assertEquals(fallback, GlassConfigCodec.deserializeParams("NaN,0.5,0.3,0.1,0.1,1.0,1.0,0.1", fallback))
        assertEquals(fallback, GlassConfigCodec.deserializeParams("Infinity,0.5,0.3,0.1,0.1,1.0,1.0,0.1", fallback))
        assertEquals(fallback, GlassConfigCodec.deserializeParams("1.0,0.5,0.3,0.1,0.1,1.0,1.0,-Infinity", fallback))
    }
}
