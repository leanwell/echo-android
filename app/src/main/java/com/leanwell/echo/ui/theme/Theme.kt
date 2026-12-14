package com.leanwell.echo.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val EchoDarkColorScheme = darkColorScheme(
    primary = EchoColors.EchoPurple,
    onPrimary = EchoColors.White,
    secondary = EchoColors.TextSecondary,
    onSecondary = EchoColors.Black,
    background = EchoColors.Black,
    onBackground = EchoColors.White,
    surface = EchoColors.DarkSurface,
    onSurface = EchoColors.White,
)

@Composable
fun EchoTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = EchoDarkColorScheme,
        typography = EchoMaterialTypography,
        content = content,
    )
}
