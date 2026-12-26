package com.leanwell.echo.ui.components

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.leanwell.echo.R

/**
 * Apple-Music-style explicit (`E`) badge using the exact Figma `48:2053` vector (`ic_figma_explicit`).
 */
@Composable
fun ExplicitBadgeIcon(
    modifier: Modifier = Modifier,
    tint: Color = Color(0xFF9A9AA0),
    sizeDp: Int = 14,
) {
    Icon(
        painter = painterResource(R.drawable.ic_figma_explicit),
        contentDescription = "Explicit",
        tint = tint,
        modifier = modifier.size(sizeDp.dp),
    )
}
