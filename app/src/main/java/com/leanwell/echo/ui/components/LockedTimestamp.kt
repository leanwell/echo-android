package com.leanwell.echo.ui.components

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.util.TimeFormat

/**
 * Renders a timestamp string with fixed per-character slot widths so proportional Inter digits
 * never jitter horizontally during 1 Hz playback updates (spec §8.2 & §11).
 */
@Composable
fun LockedTimestamp(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = EchoTextStyles.PlayerTimestamp,
    color: Color = style.color,
) {
    val fontSizePx = with(LocalDensity.current) { style.fontSize.toDp() }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        text.forEach { ch ->
            val slotWidth = fontSizePx * TimeFormat.slotWidthFactor(ch)
            Box(
                modifier = Modifier.width(slotWidth),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = ch.toString(),
                    style = style,
                    color = color,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    softWrap = false,
                )
            }
        }
    }
}
