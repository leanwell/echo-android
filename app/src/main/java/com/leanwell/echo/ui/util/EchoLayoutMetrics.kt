package com.leanwell.echo.ui.util

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@Immutable
data class EchoLayoutMetrics(
    val screenWidthDp: Int,
    val screenHeightDp: Int,
    val isTablet: Boolean,
    val isLandscape: Boolean,
    val modalMaxWidth: Dp,
    val bottomBarMaxWidth: Dp,
    val lyricsFontScale: Float,
)

@Composable
fun rememberEchoLayoutMetrics(): EchoLayoutMetrics {
    val cfg = LocalConfiguration.current
    val w = cfg.screenWidthDp
    val h = cfg.screenHeightDp
    val isTablet = minOf(w, h) >= 600
    val isLandscape = w > h
    return EchoLayoutMetrics(
        screenWidthDp = w,
        screenHeightDp = h,
        isTablet = isTablet,
        isLandscape = isLandscape,
        modalMaxWidth = if (isTablet) 480.dp else Dp.Unspecified,
        bottomBarMaxWidth = if (isTablet) 440.dp else Dp.Unspecified,
        lyricsFontScale = if (isTablet) 1.0f else 0.80f,
    )
}
