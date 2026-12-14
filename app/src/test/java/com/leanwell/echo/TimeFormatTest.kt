package com.leanwell.echo

import com.leanwell.echo.ui.util.TimeFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class TimeFormatTest {

    @Test
    fun formatMmSs_formatsZeroPaddedMinutesAndSeconds() {
        assertEquals("00:00", TimeFormat.formatMmSs(0L))
        assertEquals("00:30", TimeFormat.formatMmSs(30L))
        assertEquals("02:22", TimeFormat.formatMmSs(142L))
        assertEquals("30:52", TimeFormat.formatMmSs(1852L))
        assertEquals("00:00", TimeFormat.formatMmSs(-5L))
    }

    @Test
    fun formatCompact_formatsPositionWithoutDurationSuffix() {
        assertEquals("00:30", TimeFormat.formatCompact(30_000L))
        assertEquals("03:30", TimeFormat.formatCompact(210_000L))
    }

    @Test
    fun formatElapsed_includesSlashAndTotalDuration() {
        assertEquals("00:30 / 03:30", TimeFormat.formatElapsed(30_000L, 210_000L))
        assertEquals("00:00 / 02:22", TimeFormat.formatElapsed(0L, 142_000L))
    }

    @Test
    fun formatRemaining_formatsMinusMmSsStrictlyWithoutTotalSuffix() {
        val rem = TimeFormat.formatRemaining(30_000L, 210_000L)
        assertEquals("-03:00", rem)
        assertFalse("Remaining time must not include '/' duration suffix", rem.contains("/"))

        assertEquals("-00:00", TimeFormat.formatRemaining(250_000L, 210_000L))
    }

    @Test
    fun slotWidthFactor_matchesLockedWidthSpec() {
        for (digit in '0'..'9') {
            assertEquals(0.62f, TimeFormat.slotWidthFactor(digit), 0.0001f)
        }
        assertEquals(0.34f, TimeFormat.slotWidthFactor(':'), 0.0001f)
        assertEquals(0.48f, TimeFormat.slotWidthFactor('-'), 0.0001f)
        assertEquals(0.52f, TimeFormat.slotWidthFactor('/'), 0.0001f)
        assertEquals(0.30f, TimeFormat.slotWidthFactor(' '), 0.0001f)
    }
}
