package com.leanwell.echo.data

import uniffi.echo_core.AppSettings
import uniffi.echo_core.AudioFocusMode
import uniffi.echo_core.AudioQuality
import uniffi.echo_core.EqPreset
import uniffi.echo_core.EqSettingsBridge
import uniffi.echo_core.KaraokeDspFallback
import uniffi.echo_core.KaraokeMethod
import uniffi.echo_core.KaraokeSettings
import uniffi.echo_core.LyricsAlign
import uniffi.echo_core.LyricsSettings
import uniffi.echo_core.LyricsSource
import uniffi.echo_core.LyricsSourcePref
import uniffi.echo_core.LyricsTheme
import uniffi.echo_core.MotionSettings
import uniffi.echo_core.ShaderSettings

/**
 * Pure-Kotlin JSON export/import codec matching Echo Windows (`EchoPreferencesExport`)
 * and Rust core defaults (`rust/echo-core/src/models.rs`), free of Android `org.json`
 * stubs so JVM unit tests and Android runtime execute the exact same parser.
 */
object SettingsJsonCodec {

    fun defaultLyricsSettings(): LyricsSettings = LyricsSettings(
        theme = LyricsTheme.SPOTLIGHT,
        glow = true,
        align = LyricsAlign.LEFT,
        fontSize = 32.0f,
        lineGap = 24.0f,
        wordSync = true,
        focusFade = true,
        showBackgroundVocals = true,
        offsetMs = 0L,
        stylizedAnimations = true,
        letterWave = false,
        bounceLevel = 1.0f,
        autoScrollUnsynced = true,
        translateLyrics = false,
        translationLang = "en",
        romanizeLyrics = false,
        sourceOrder = defaultSourceOrder(),
    )

    fun defaultSourceOrder(): List<LyricsSourcePref> = listOf(
        LyricsSourcePref(LyricsSource.BETTER_LYRICS_UNISON, true),
        LyricsSourcePref(LyricsSource.BETTER_LYRICS_API, true),
        LyricsSourcePref(LyricsSource.LRCLIB, true),
        LyricsSourcePref(LyricsSource.NET_EASE, true),
        LyricsSourcePref(LyricsSource.YOU_TUBE_MUSIC, true),
    )

    fun defaultShaderSettings(): ShaderSettings = ShaderSettings(
        enabled = true,
        audioReactive = true,
        showOnBrowsePages = false,
        pauseWhenInactive = true,
        opacity = 0.90f,
        warpIntensity = 0.70f,
        blurPasses = 8u,
        saturation = 1.50f,
        dithering = 0.0f,
        dimBrightArtwork = false,
        dimStrength = 0.30f,
        animationSpeed = 1.00f,
        transitionDurationMs = 1000u,
        beatThreshold = 0.75f,
        speedMultiplier = 4.0f,
        scaleBoostPct = 2.0f,
        seekbarMatchAlbumArt = true,
        seekbarCustomColor = 0x7B5CFAFFu,
        animatedCoverArt = false,
        fullBleedRotatingBlur = false,
        glassTopPicks = false,
    )

    fun defaultMotionSettings(): MotionSettings = MotionSettings(
        fluidness = 0.20f,
        sleekCurves = true,
    )

    fun defaultKaraokeSettings(): KaraokeSettings = KaraokeSettings(
        enabled = false,
        method = KaraokeMethod.HARD_PHASE_CANCEL,
        fallbackDsp = KaraokeDspFallback.HARD_PHASE_CANCEL,
        vocalReduction = 1.0f,
        lowCutHz = 140.0f,
        highCutHz = 10000.0f,
        sideBoost = 1.25f,
        spectralAggressiveness = 2.0f,
        spectralPanTolerance = 0.15f,
        ytmMaxDurationDiffSecs = 5u,
        aiPreviewDsp = true,
    )

    fun defaultEqSettings(): EqSettingsBridge = EqSettingsBridge(
        enabled = false,
        preset = EqPreset.FLAT,
        bandsDb = List(10) { 0.0f },
        intensity = 1.0f,
    )

    fun defaultAppSettings(radioEnabled: Boolean = true): AppSettings = AppSettings(
        uiScale = 1.00f,
        lyricsSettings = defaultLyricsSettings(),
        shaderSettings = defaultShaderSettings(),
        motionSettings = defaultMotionSettings(),
        karaokeSettings = defaultKaraokeSettings(),
        eqSettings = defaultEqSettings(),
        crossfadeEnabled = false,
        crossfadeIntensity = 0.50f,
        gameMode = false,
        includeYoutubeVideos = true,
        radioEnabled = radioEnabled,
        audioFocusMode = AudioFocusMode.PAUSE,
        offlineMode = false,
        streamQuality = AudioQuality.AUTO,
        downloadQuality = AudioQuality.HIGH,
    )

    fun exportAppSettingsJson(settings: AppSettings): String {
        val lyricsMap = linkedMapOf<String, Any?>(
            "theme" to lyricsThemeToSerde(settings.lyricsSettings.theme),
            "glow" to settings.lyricsSettings.glow,
            "align" to lyricsAlignToSerde(settings.lyricsSettings.align),
            "font_size" to settings.lyricsSettings.fontSize.toDouble(),
            "line_gap" to settings.lyricsSettings.lineGap.toDouble(),
            "word_sync" to settings.lyricsSettings.wordSync,
            "focus_fade" to settings.lyricsSettings.focusFade,
            "show_background_vocals" to settings.lyricsSettings.showBackgroundVocals,
            "offset_ms" to settings.lyricsSettings.offsetMs,
            "stylized_animations" to settings.lyricsSettings.stylizedAnimations,
            "letter_wave" to settings.lyricsSettings.letterWave,
            "bounce_level" to settings.lyricsSettings.bounceLevel.toDouble(),
            "auto_scroll_unsynced" to settings.lyricsSettings.autoScrollUnsynced,
            "translate_lyrics" to settings.lyricsSettings.translateLyrics,
            "translation_lang" to settings.lyricsSettings.translationLang,
            "romanize_lyrics" to settings.lyricsSettings.romanizeLyrics,
            "source_order" to normalizeSources(settings.lyricsSettings.sourceOrder).map { pref ->
                linkedMapOf<String, Any?>(
                    "source" to lyricsSourceToSerde(pref.source),
                    "enabled" to pref.enabled,
                )
            },
        )

        val s = settings.shaderSettings
        val shaderMap = linkedMapOf<String, Any?>(
            "enabled" to s.enabled,
            "audio_reactive" to s.audioReactive,
            "show_on_browse_pages" to s.showOnBrowsePages,
            "pause_when_inactive" to s.pauseWhenInactive,
            "opacity" to s.opacity.toDouble(),
            "warp_intensity" to s.warpIntensity.toDouble(),
            "blur_passes" to s.blurPasses.toLong(),
            "saturation" to s.saturation.toDouble(),
            "dithering" to s.dithering.toDouble(),
            "dim_bright_artwork" to s.dimBrightArtwork,
            "dim_strength" to s.dimStrength.toDouble(),
            "animation_speed" to s.animationSpeed.toDouble(),
            "transition_duration_ms" to s.transitionDurationMs.toLong(),
            "beat_threshold" to s.beatThreshold.toDouble(),
            "speed_multiplier" to s.speedMultiplier.toDouble(),
            "scale_boost_pct" to s.scaleBoostPct.toDouble(),
            "seekbar_match_album_art" to s.seekbarMatchAlbumArt,
            "seekbar_custom_color" to s.seekbarCustomColor.toLong(),
            "animated_cover_art" to s.animatedCoverArt,
            "full_bleed_rotating_blur" to s.fullBleedRotatingBlur,
            "glass_top_picks" to s.glassTopPicks,
        )

        val motionMap = linkedMapOf<String, Any?>(
            "fluidness" to settings.motionSettings.fluidness.toDouble(),
            "sleek_curves" to settings.motionSettings.sleekCurves,
        )

        val k = settings.karaokeSettings
        val karaokeMap = linkedMapOf<String, Any?>(
            "enabled" to k.enabled,
            "method" to karaokeMethodToSerde(k.method),
            "fallback_dsp" to karaokeFallbackToSerde(k.fallbackDsp),
            "vocal_reduction" to k.vocalReduction.toDouble(),
            "low_cut_hz" to k.lowCutHz.toDouble(),
            "high_cut_hz" to k.highCutHz.toDouble(),
            "side_boost" to k.sideBoost.toDouble(),
            "spectral_aggressiveness" to k.spectralAggressiveness.toDouble(),
            "spectral_pan_tolerance" to k.spectralPanTolerance.toDouble(),
            "ytm_max_duration_diff_secs" to k.ytmMaxDurationDiffSecs.toLong(),
            "ai_preview_dsp" to k.aiPreviewDsp,
        )

        val eqMap = linkedMapOf<String, Any?>(
            "enabled" to settings.eqSettings.enabled,
            "preset" to eqPresetToSerde(settings.eqSettings.preset),
            "bands_db" to List(10) { idx ->
                settings.eqSettings.bandsDb.getOrElse(idx) { 0f }.coerceIn(-12f, 12f).toDouble()
            },
            "intensity" to settings.eqSettings.intensity.coerceIn(0f, 1.5f).toDouble(),
        )

        val root = linkedMapOf<String, Any?>(
            "ui_scale" to settings.uiScale.toDouble(),
            "lyrics_settings" to lyricsMap,
            "shader_settings" to shaderMap,
            "motion_settings" to motionMap,
            "karaoke_settings" to karaokeMap,
            "eq_settings" to eqMap,
            "crossfade_enabled" to settings.crossfadeEnabled,
            "crossfade_intensity" to settings.crossfadeIntensity.toDouble(),
            "game_mode" to settings.gameMode,
            "include_youtube_videos" to settings.includeYoutubeVideos,
            "audio_focus_mode" to audioFocusModeToSerde(settings.audioFocusMode),
            "offline_mode" to settings.offlineMode,
            "stream_quality" to audioQualityToSerde(settings.streamQuality),
            "download_quality" to audioQualityToSerde(settings.downloadQuality),
        )

        return StringBuilder().apply { writeJsonValue(root, 0) }.toString()
    }

    fun importAppSettingsJson(json: String, base: AppSettings): Result<AppSettings> = runCatching {
        val parsed = MiniJsonParser(json).parseRootObject()

        val uiScale = parsed.float("ui_scale", base.uiScale).coerceIn(0.55f, 1.35f)

        val lBase = base.lyricsSettings
        val lObj = parsed.obj("lyrics_settings")
        val lyrics = if (lObj != null) {
            val parsedOrder = mutableListOf<LyricsSourcePref>()
            val arr = lObj.list("source_order")
            if (arr != null) {
                for (entry in arr) {
                    @Suppress("UNCHECKED_CAST")
                    val item = entry as? Map<String, Any?> ?: continue
                    val src = parseLyricsSource(item.str("source", "")) ?: continue
                    if (parsedOrder.none { it.source == src }) {
                        parsedOrder += LyricsSourcePref(src, item.bool("enabled", true))
                    }
                }
            }
            LyricsSettings(
                theme = parseLyricsTheme(lObj.str("theme", "")) ?: lBase.theme,
                glow = lObj.bool("glow", lBase.glow),
                align = parseLyricsAlign(lObj.str("align", "")) ?: lBase.align,
                fontSize = lObj.float("font_size", lBase.fontSize).coerceIn(16f, 52f),
                lineGap = lObj.float("line_gap", lBase.lineGap).coerceIn(8f, 48f),
                wordSync = lObj.bool("word_sync", lBase.wordSync),
                focusFade = lObj.bool("focus_fade", lBase.focusFade),
                showBackgroundVocals = lObj.bool("show_background_vocals", lBase.showBackgroundVocals),
                offsetMs = lObj.long("offset_ms", lBase.offsetMs).coerceIn(-2000L, 2000L),
                stylizedAnimations = lObj.bool("stylized_animations", lBase.stylizedAnimations),
                letterWave = lObj.bool("letter_wave", lBase.letterWave),
                bounceLevel = lObj.float("bounce_level", lBase.bounceLevel).coerceIn(0f, 2f),
                autoScrollUnsynced = lObj.bool("auto_scroll_unsynced", lBase.autoScrollUnsynced),
                translateLyrics = lObj.bool("translate_lyrics", lBase.translateLyrics),
                translationLang = lObj.str("translation_lang", lBase.translationLang).ifBlank { "en" },
                romanizeLyrics = lObj.bool("romanize_lyrics", lBase.romanizeLyrics),
                sourceOrder = normalizeSources(if (parsedOrder.isNotEmpty()) parsedOrder else lBase.sourceOrder),
            )
        } else {
            lBase
        }

        val sBase = base.shaderSettings
        val sObj = parsed.obj("shader_settings")
        val shader = if (sObj != null) {
            ShaderSettings(
                enabled = sObj.bool("enabled", sBase.enabled),
                audioReactive = sObj.bool("audio_reactive", sBase.audioReactive),
                showOnBrowsePages = sObj.bool("show_on_browse_pages", sBase.showOnBrowsePages),
                pauseWhenInactive = sObj.bool("pause_when_inactive", sBase.pauseWhenInactive),
                opacity = sObj.float("opacity", sBase.opacity).coerceIn(0.10f, 1.0f),
                warpIntensity = sObj.float("warp_intensity", sBase.warpIntensity).coerceIn(0.0f, 1.0f),
                blurPasses = sObj.long("blur_passes", sBase.blurPasses.toLong()).toInt().coerceIn(1, 16).toUInt(),
                saturation = sObj.float("saturation", sBase.saturation).coerceIn(0.5f, 2.0f),
                dithering = sObj.float("dithering", sBase.dithering).coerceIn(0.0f, 0.03f),
                dimBrightArtwork = sObj.bool("dim_bright_artwork", sBase.dimBrightArtwork),
                dimStrength = sObj.float("dim_strength", sBase.dimStrength).coerceIn(0.0f, 0.70f),
                animationSpeed = sObj.float("animation_speed", sBase.animationSpeed).coerceIn(0.0f, 2.5f),
                transitionDurationMs = sObj.long("transition_duration_ms", sBase.transitionDurationMs.toLong()).toInt().coerceIn(150, 2500).toUInt(),
                beatThreshold = sObj.float("beat_threshold", sBase.beatThreshold).coerceIn(0.05f, 1.0f),
                speedMultiplier = sObj.float("speed_multiplier", sBase.speedMultiplier).coerceIn(1.0f, 8.0f),
                scaleBoostPct = sObj.float("scale_boost_pct", sBase.scaleBoostPct).coerceIn(0.0f, 10.0f),
                seekbarMatchAlbumArt = sObj.bool("seekbar_match_album_art", sBase.seekbarMatchAlbumArt),
                seekbarCustomColor = if (sObj.containsKey("seekbar_custom_color")) {
                    sObj.long("seekbar_custom_color", sBase.seekbarCustomColor.toLong()).toUInt()
                } else {
                    sBase.seekbarCustomColor
                },
                animatedCoverArt = sObj.bool("animated_cover_art", sBase.animatedCoverArt),
                fullBleedRotatingBlur = sObj.bool("full_bleed_rotating_blur", sBase.fullBleedRotatingBlur),
                glassTopPicks = sObj.bool("glass_top_picks", sBase.glassTopPicks),
            )
        } else {
            sBase
        }

        val mBase = base.motionSettings
        val mObj = parsed.obj("motion_settings")
        val motion = if (mObj != null) {
            MotionSettings(
                fluidness = mObj.float("fluidness", mBase.fluidness).coerceIn(0.0f, 1.5f),
                sleekCurves = mObj.bool("sleek_curves", mBase.sleekCurves),
            )
        } else {
            mBase
        }

        val kBase = base.karaokeSettings
        val kObj = parsed.obj("karaoke_settings")
        val karaoke = if (kObj != null) {
            val lowCut = kObj.float("low_cut_hz", kBase.lowCutHz).coerceIn(80f, 350f)
            val highCut = kObj.float("high_cut_hz", kBase.highCutHz).coerceIn(3000f, 16000f).coerceAtLeast(lowCut + 500f)
            KaraokeSettings(
                enabled = kObj.bool("enabled", kBase.enabled),
                method = parseKaraokeMethod(kObj.str("method", "")) ?: kBase.method,
                fallbackDsp = parseKaraokeFallback(kObj.str("fallback_dsp", "")) ?: kBase.fallbackDsp,
                vocalReduction = kObj.float("vocal_reduction", kBase.vocalReduction).coerceIn(0f, 1f),
                lowCutHz = lowCut,
                highCutHz = highCut,
                sideBoost = kObj.float("side_boost", kBase.sideBoost).coerceIn(1f, 1.8f),
                spectralAggressiveness = kObj.float("spectral_aggressiveness", kBase.spectralAggressiveness).coerceIn(0.5f, 4.0f),
                spectralPanTolerance = kObj.float("spectral_pan_tolerance", kBase.spectralPanTolerance).coerceIn(0.0f, 0.5f),
                ytmMaxDurationDiffSecs = kObj.long("ytm_max_duration_diff_secs", kBase.ytmMaxDurationDiffSecs.toLong()).toInt().coerceIn(2, 15).toUInt(),
                aiPreviewDsp = kObj.bool("ai_preview_dsp", kBase.aiPreviewDsp),
            )
        } else {
            kBase
        }

        val eBase = base.eqSettings
        val eObj = parsed.obj("eq_settings")
        val eq = if (eObj != null) {
            val bands = MutableList(10) { idx -> eBase.bandsDb.getOrElse(idx) { 0f } }
            val arr = eObj.list("bands_db")
            if (arr != null) {
                for (i in 0 until minOf(10, arr.size)) {
                    val num = (arr[i] as? Number)?.toFloat() ?: bands[i]
                    bands[i] = num.coerceIn(-12f, 12f)
                }
            }
            EqSettingsBridge(
                enabled = eObj.bool("enabled", eBase.enabled),
                preset = parseEqPreset(eObj.str("preset", "")) ?: eBase.preset,
                bandsDb = bands,
                intensity = eObj.float("intensity", eBase.intensity).coerceIn(0f, 1.5f),
            )
        } else {
            eBase
        }

        AppSettings(
            uiScale = uiScale,
            lyricsSettings = lyrics,
            shaderSettings = shader,
            motionSettings = motion,
            karaokeSettings = karaoke,
            eqSettings = eq,
            crossfadeEnabled = parsed.bool("crossfade_enabled", base.crossfadeEnabled),
            crossfadeIntensity = parsed.float("crossfade_intensity", base.crossfadeIntensity).coerceIn(0.10f, 1.0f),
            gameMode = parsed.bool("game_mode", base.gameMode),
            includeYoutubeVideos = parsed.bool("include_youtube_videos", base.includeYoutubeVideos),
            radioEnabled = base.radioEnabled,
            audioFocusMode = parseAudioFocusMode(parsed.str("audio_focus_mode", "")) ?: base.audioFocusMode,
            offlineMode = parsed.bool("offline_mode", base.offlineMode),
            streamQuality = parseAudioQuality(parsed.str("stream_quality", "")) ?: base.streamQuality,
            downloadQuality = parseAudioQuality(parsed.str("download_quality", "")) ?: base.downloadQuality,
        )
    }

    fun normalizeSources(order: List<LyricsSourcePref>): List<LyricsSourcePref> {
        val result = order.distinctBy { it.source }.toMutableList()
        defaultSourceOrder().forEach { def ->
            if (result.none { it.source == def.source }) {
                result += def
            }
        }
        return result
    }

    private fun StringBuilder.writeJsonValue(value: Any?, indent: Int) {
        when (value) {
            null -> append("null")
            is Boolean -> append(value)
            is Number -> {
                if (value is Double || value is Float) {
                    val d = value.toDouble()
                    if (d.isNaN() || d.isInfinite()) append("0.0") else append(d)
                } else {
                    append(value)
                }
            }
            is String -> writeQuoted(value)
            is Map<*, *> -> {
                if (value.isEmpty()) {
                    append("{}")
                    return
                }
                append("{\n")
                var first = true
                for ((k, v) in value) {
                    if (!first) append(",\n")
                    first = false
                    appendIndent(indent + 2)
                    writeQuoted(k.toString())
                    append(": ")
                    writeJsonValue(v, indent + 2)
                }
                append('\n')
                appendIndent(indent)
                append('}')
            }
            is List<*> -> {
                if (value.isEmpty()) {
                    append("[]")
                    return
                }
                append("[\n")
                value.forEachIndexed { idx, elem ->
                    if (idx > 0) append(",\n")
                    appendIndent(indent + 2)
                    writeJsonValue(elem, indent + 2)
                }
                append('\n')
                appendIndent(indent)
                append(']')
            }
            else -> writeQuoted(value.toString())
        }
    }

    private fun StringBuilder.appendIndent(n: Int) {
        repeat(n) { append(' ') }
    }

    private fun StringBuilder.writeQuoted(s: String) {
        append('"')
        for (ch in s) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        append(String.format(java.util.Locale.US, "\\u%04x", ch.code))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.obj(key: String): Map<String, Any?>? = this[key] as? Map<String, Any?>

    @Suppress("UNCHECKED_CAST")
    private fun Map<String, Any?>.list(key: String): List<Any?>? = this[key] as? List<Any?>

    private fun Map<String, Any?>.bool(key: String, fallback: Boolean): Boolean =
        (this[key] as? Boolean) ?: fallback

    private fun Map<String, Any?>.float(key: String, fallback: Float): Float =
        (this[key] as? Number)?.toFloat() ?: fallback

    private fun Map<String, Any?>.long(key: String, fallback: Long): Long =
        (this[key] as? Number)?.toLong() ?: fallback

    private fun Map<String, Any?>.str(key: String, fallback: String): String =
        (this[key] as? String) ?: fallback

    internal fun parseJsonObject(json: String): Map<String, Any?> =
        MiniJsonParser(json).parseRootObject()

    private class MiniJsonParser(private val src: String) {
        private var pos = 0

        fun parseRootObject(): Map<String, Any?> {
            skipWs()
            if (pos >= src.length || src[pos] != '{') {
                throw IllegalArgumentException("Expected JSON object")
            }
            val obj = parseObject()
            skipWs()
            if (pos != src.length) {
                throw IllegalArgumentException("Unexpected trailing characters in JSON")
            }
            return obj
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) throw IllegalArgumentException("Unexpected end of JSON")
            return when (val ch = src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> expectLiteral("true", true)
                'f' -> expectLiteral("false", false)
                'n' -> expectLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '$ch' at $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            skipWs()
            val map = linkedMapOf<String, Any?>()
            if (pos < src.length && src[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWs()
                if (pos >= src.length || src[pos] != '"') {
                    throw IllegalArgumentException("Expected string key at $pos")
                }
                val key = parseString()
                skipWs()
                if (pos >= src.length || src[pos] != ':') {
                    throw IllegalArgumentException("Expected ':' at $pos")
                }
                pos++
                map[key] = parseValue()
                skipWs()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated object")
                when (src[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            skipWs()
            val list = mutableListOf<Any?>()
            if (pos < src.length && src[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list += parseValue()
                skipWs()
                if (pos >= src.length) throw IllegalArgumentException("Unterminated array")
                when (src[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at $pos")
                }
            }
        }

        private fun parseString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Bad unicode escape")
                                val hex = src.substring(pos, pos + 4).toInt(16)
                                pos += 4
                                sb.append(hex.toChar())
                            }
                            else -> throw IllegalArgumentException("Invalid escape '\\$esc'")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated string")
        }

        private fun parseNumber(): Number {
            val start = pos
            if (src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < src.length && src[pos] == '.') {
                isFloat = true
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val raw = src.substring(start, pos)
            return if (isFloat) raw.toDouble() else raw.toLongOrNull() ?: raw.toDouble()
        }

        private fun <T> expectLiteral(lit: String, value: T): T {
            if (!src.startsWith(lit, pos)) {
                throw IllegalArgumentException("Expected $lit at $pos")
            }
            pos += lit.length
            return value
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }
    }

    private fun lyricsThemeToSerde(t: LyricsTheme): String = when (t) {
        LyricsTheme.DEFAULT -> "Default"
        LyricsTheme.HDR -> "Hdr"
        LyricsTheme.SPOTLIGHT -> "Spotlight"
        LyricsTheme.MINIMAL -> "Minimal"
        LyricsTheme.APPLE_MUSIC -> "AppleMusic"
        LyricsTheme.DYNAMIC_BACKGROUND -> "DynamicBackground"
        LyricsTheme.LUCID -> "Lucid"
    }

    private fun parseLyricsTheme(raw: String): LyricsTheme? = when (raw.trim().lowercase()) {
        "default" -> LyricsTheme.DEFAULT
        "hdr" -> LyricsTheme.HDR
        "spotlight" -> LyricsTheme.SPOTLIGHT
        "minimal" -> LyricsTheme.MINIMAL
        "applemusic", "apple_music" -> LyricsTheme.APPLE_MUSIC
        "dynamicbackground", "dynamic_background" -> LyricsTheme.DYNAMIC_BACKGROUND
        "lucid" -> LyricsTheme.LUCID
        else -> null
    }

    private fun lyricsAlignToSerde(a: LyricsAlign): String = when (a) {
        LyricsAlign.LEFT -> "Left"
        LyricsAlign.CENTER -> "Center"
    }

    private fun parseLyricsAlign(raw: String): LyricsAlign? = when (raw.trim().lowercase()) {
        "left" -> LyricsAlign.LEFT
        "center" -> LyricsAlign.CENTER
        else -> null
    }

    private fun lyricsSourceToSerde(s: LyricsSource): String = when (s) {
        LyricsSource.BETTER_LYRICS_UNISON -> "BetterLyricsUnison"
        LyricsSource.BETTER_LYRICS_API -> "BetterLyricsApi"
        LyricsSource.LRCLIB -> "Lrclib"
        LyricsSource.NET_EASE -> "NetEase"
        LyricsSource.YOU_TUBE_MUSIC -> "YouTubeMusic"
    }

    private fun parseLyricsSource(raw: String): LyricsSource? = when (raw.trim().lowercase()) {
        "betterlyricsunison", "better_lyrics_unison" -> LyricsSource.BETTER_LYRICS_UNISON
        "betterlyricsapi", "better_lyrics_api" -> LyricsSource.BETTER_LYRICS_API
        "lrclib" -> LyricsSource.LRCLIB
        "netease", "net_ease" -> LyricsSource.NET_EASE
        "youtubemusic", "you_tube_music", "youtube_music" -> LyricsSource.YOU_TUBE_MUSIC
        else -> null
    }

    private fun karaokeMethodToSerde(m: KaraokeMethod): String = when (m) {
        KaraokeMethod.HARD_PHASE_CANCEL -> "HardPhaseCancel"
        KaraokeMethod.SPECTRAL_CENTER -> "SpectralCenter"
        KaraokeMethod.YTM_INSTRUMENTAL -> "YtmInstrumental"
        KaraokeMethod.AI_STEM_SEPARATION -> "AiStemSeparation"
    }

    private fun parseKaraokeMethod(raw: String): KaraokeMethod? = when (raw.trim().lowercase()) {
        "hardphasecancel", "hard_phase_cancel" -> KaraokeMethod.HARD_PHASE_CANCEL
        "spectralcenter", "spectral_center" -> KaraokeMethod.SPECTRAL_CENTER
        "ytminstrumental", "ytm_instrumental" -> KaraokeMethod.YTM_INSTRUMENTAL
        "aistemseparation", "ai_stem_separation" -> KaraokeMethod.AI_STEM_SEPARATION
        else -> null
    }

    private fun karaokeFallbackToSerde(f: KaraokeDspFallback): String = when (f) {
        KaraokeDspFallback.HARD_PHASE_CANCEL -> "HardPhaseCancel"
        KaraokeDspFallback.SPECTRAL_CENTER -> "SpectralCenter"
    }

    private fun parseKaraokeFallback(raw: String): KaraokeDspFallback? = when (raw.trim().lowercase()) {
        "hardphasecancel", "hard_phase_cancel" -> KaraokeDspFallback.HARD_PHASE_CANCEL
        "spectralcenter", "spectral_center" -> KaraokeDspFallback.SPECTRAL_CENTER
        else -> null
    }

    private fun eqPresetToSerde(p: EqPreset): String = when (p) {
        EqPreset.FLAT -> "Flat"
        EqPreset.BASS_BOOST -> "BassBoost"
        EqPreset.VOCAL -> "Vocal"
        EqPreset.TREBLE_BOOST -> "TrebleBoost"
        EqPreset.ACOUSTIC -> "Acoustic"
        EqPreset.ELECTRONIC -> "Electronic"
        EqPreset.CUSTOM -> "Custom"
    }

    private fun parseEqPreset(raw: String): EqPreset? = when (raw.trim().lowercase()) {
        "flat" -> EqPreset.FLAT
        "bassboost", "bass_boost" -> EqPreset.BASS_BOOST
        "vocal" -> EqPreset.VOCAL
        "trebleboost", "treble_boost" -> EqPreset.TREBLE_BOOST
        "acoustic" -> EqPreset.ACOUSTIC
        "electronic" -> EqPreset.ELECTRONIC
        "custom" -> EqPreset.CUSTOM
        else -> null
    }

    private fun audioFocusModeToSerde(m: AudioFocusMode): String = when (m) {
        AudioFocusMode.PAUSE -> "Pause"
        AudioFocusMode.DUCK -> "Duck"
        AudioFocusMode.IGNORE -> "Ignore"
    }

    private fun parseAudioFocusMode(raw: String): AudioFocusMode? = when (raw.trim().lowercase()) {
        "pause" -> AudioFocusMode.PAUSE
        "duck" -> AudioFocusMode.DUCK
        "ignore" -> AudioFocusMode.IGNORE
        else -> null
    }

    private fun audioQualityToSerde(q: AudioQuality): String = when (q) {
        AudioQuality.AUTO -> "Auto"
        AudioQuality.HIGH -> "High"
        AudioQuality.MEDIUM -> "Medium"
        AudioQuality.DATA_SAVER -> "DataSaver"
    }

    private fun parseAudioQuality(raw: String): AudioQuality? = when (raw.trim().lowercase()) {
        "auto" -> AudioQuality.AUTO
        "high" -> AudioQuality.HIGH
        "medium" -> AudioQuality.MEDIUM
        "datasaver", "data_saver" -> AudioQuality.DATA_SAVER
        else -> null
    }
}
