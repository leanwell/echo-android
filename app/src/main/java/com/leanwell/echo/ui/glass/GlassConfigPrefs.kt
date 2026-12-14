package com.leanwell.echo.ui.glass

import android.content.Context
import java.util.Locale

/**
 * Pure-Kotlin codec for serializing and clamping [GlassParams] values so JVM unit tests
 * and Android runtime share the exact same validation rules.
 */
object GlassConfigCodec {
    private val FIELD_RANGES = arrayOf(
        0f..30f,   // frostDp
        0f..1f,    // refraction
        0f..1f,    // curve
        0f..0.5f,  // edge
        0f..1f,    // dispersion
        0f..2.5f,  // saturation
        0f..2.5f,  // contrast
        0f..0.6f,  // tintAlpha
    )

    fun serializeParams(params: GlassParams): String = String.format(
        Locale.US,
        "%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f,%.4f",
        params.frostDp,
        params.refraction,
        params.curve,
        params.edge,
        params.dispersion,
        params.saturation,
        params.contrast,
        params.tintAlpha,
    )

    fun deserializeParams(raw: String?, fallback: GlassParams): GlassParams {
        if (raw.isNullOrBlank()) return fallback
        val parts = raw.split(',')
        if (parts.size != FIELD_RANGES.size) return fallback

        val parsed = FloatArray(FIELD_RANGES.size)
        for (i in parts.indices) {
            val value = parts[i].trim().toFloatOrNull() ?: return fallback
            if (!value.isFinite()) return fallback
            val range = FIELD_RANGES[i]
            parsed[i] = value.coerceIn(range.start, range.endInclusive)
        }

        return GlassParams(
            frostDp = parsed[0],
            refraction = parsed[1],
            curve = parsed[2],
            edge = parsed[3],
            dispersion = parsed[4],
            saturation = parsed[5],
            contrast = parsed[6],
            tintAlpha = parsed[7],
        )
    }
}

object GlassConfigPrefs {
    private const val PREFS_NAME = "echo_ui_prefs"
    private const val KEY_TUNER_UNLOCKED = "glass_tuner_unlocked"

    private fun keyFor(target: GlassTarget): String =
        "glass_target_${target.name.lowercase(Locale.US)}"

    fun isTunerUnlocked(context: Context): Boolean =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getBoolean(KEY_TUNER_UNLOCKED, false)

    fun setTunerUnlocked(context: Context, unlocked: Boolean) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putBoolean(KEY_TUNER_UNLOCKED, unlocked)
            .apply()
    }

    fun load(context: Context): EchoGlassConfigs {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return EchoGlassConfigs(
            navbar = GlassConfigCodec.deserializeParams(
                prefs.getString(keyFor(GlassTarget.Navbar), null),
                EchoGlassConfigs.DefaultNavbar,
            ),
            navIndicator = GlassConfigCodec.deserializeParams(
                prefs.getString(keyFor(GlassTarget.NavIndicator), null),
                EchoGlassConfigs.DefaultNavIndicator,
            ),
            rectangle91 = GlassConfigCodec.deserializeParams(
                prefs.getString(keyFor(GlassTarget.Rectangle91), null),
                EchoGlassConfigs.DefaultRectangle91,
            ),
            popup = GlassConfigCodec.deserializeParams(
                prefs.getString(keyFor(GlassTarget.Popup), null),
                EchoGlassConfigs.DefaultPopup,
            ),
            otherModal = GlassConfigCodec.deserializeParams(
                prefs.getString(keyFor(GlassTarget.OtherModal), null),
                EchoGlassConfigs.DefaultOtherModal,
            ),
            buttonBg = GlassConfigCodec.deserializeParams(
                prefs.getString(keyFor(GlassTarget.ButtonBg), null),
                EchoGlassConfigs.DefaultButtonBg,
            ),
        )
    }

    fun save(context: Context, configs: EchoGlassConfigs) {
        val editor = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
        for (target in GlassTarget.entries) {
            editor.putString(keyFor(target), GlassConfigCodec.serializeParams(configs.forTarget(target)))
        }
        editor.apply()
    }
}
