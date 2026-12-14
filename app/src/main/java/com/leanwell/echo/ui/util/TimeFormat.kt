package com.leanwell.echo.ui.util

/**
 * Time formatting and locked-width digit slot helpers per Echo spec §8.2 & §11.
 */
object TimeFormat {
    fun formatMmSs(totalSeconds: Long): String {
        val clamped = totalSeconds.coerceAtLeast(0L)
        val mins = clamped / 60L
        val secs = clamped % 60L
        return "%02d:%02d".format(mins, secs)
    }

    fun formatCompact(positionMs: Long): String {
        val secs = (positionMs.coerceAtLeast(0L)) / 1000L
        return formatMmSs(secs)
    }

    fun formatElapsed(positionMs: Long, durationMs: Long): String {
        val posSecs = positionMs.coerceAtLeast(0L) / 1000L
        val durSecs = durationMs.coerceAtLeast(0L) / 1000L
        return "${formatMmSs(posSecs)} / ${formatMmSs(durSecs)}"
    }

    /**
     * Remaining time strictly formatted as "-MM:SS" without any total duration suffix.
     */
    fun formatRemaining(positionMs: Long, durationMs: Long): String {
        val remainingSecs = ((durationMs - positionMs).coerceAtLeast(0L)) / 1000L
        return "-${formatMmSs(remainingSecs)}"
    }

    /**
     * Locked-width character slot multiplier relative to fontSize (spec §8.2).
     */
    fun slotWidthFactor(ch: Char): Float = when (ch) {
        in '0'..'9' -> 0.62f
        ':' -> 0.34f
        '-' -> 0.48f
        '/' -> 0.52f
        ' ' -> 0.30f
        else -> 0.55f
    }
}
