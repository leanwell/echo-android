package com.leanwell.echo.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Color tokens extracted directly from Figma `Mobile Ui` (node 20:1569) digests.
 */
object EchoColors {
    val White = Color(0xFFFFFFFF)
    val Black = Color(0xFF000000)
    val DarkSurface = Color(0xFF141414)
    val DarkPlayText = Color(0xFF121212)
    val CardPlaceholder = Color(0xFFD9D9D9)

    // 12-26-26-ui Reddish-Pink Accent tokens from Figma (node 39:4113)
    val EchoAccent = Color(0xFFFB2C48)
    val EchoAccentRed = Color(0xFFF7313E)
    val EchoPurple = EchoAccent
    val TracklistGradientStart = Color(0x00FB2C48)
    val TracklistGradientEnd = Color(0xFF6B0F22)

    // Glass & frosted surfaces from Figma digests
    val GlassNavbarStart = Color(0x7AFFFFFF)
    val GlassNavbarEnd = Color(0x1FEDEDED)
    val GlassIndicatorStart = Color(0x02FFFFFF)
    val GlassIndicatorEnd = Color(0x01EDEDED)
    val GlassPillTint = Color(0x1AFFFFFF)
    val GlassCircleTint = Color(0x03FFFFFF)
    val GlassBorder = Color(0x24FFFFFF)
    val GlassSheenStart = Color(0x18FFFFFF)
    val GlassSheenEnd = Color(0x04FFFFFF)

    // Menu popup (static glass in content)
    val MenuPopupStart = Color(0x66363636)
    val MenuPopupEnd = Color(0x1AEDEDED)

    // Card scrim gradient
    val CardScrimStart = Color(0x00666666)
    val CardScrimEnd = Color(0xFF000000)

    // Seekbar & Pull Bar
    val SeekbarTrack = Color(0x80FFFFFF)
    val SeekbarFill = Color(0xFFFFFFFF)

    // Lyrics alphas
    val LyricsInactive = Color(0x40FFFFFF) // 25%
    val LyricsActiveUnswept = Color(0x66FFFFFF) // 40%
    val LyricsActiveSwept = Color(0xFFFFFFFF) // 100%

    // AirPlay / Context menu sheet tokens
    val SheetDarkBg = Color(0xFF101010)
    val SheetRowDark = Color(0xFF121212)
    val SheetSeparatorDark = Color(0xFF1A1A1A)
    val SheetSelectedBg = Color(0xFFCCCCCC)
    val SheetSelectedOverlay = Color(0x80E0E0E0)
    val TextSecondary = Color(0xFFD4D6F5)
    val TextMuted = Color(0xFF999999)
    val SoundwaveBar = Color(0x804D4D4D)

    // Playlist cover tokens
    val PlaylistLightGray = Color(0xFFC5C5C5)
    val PlaylistMidGray = Color(0xFFC7C7C7)
    val PlaylistFavoriteBg = Color(0xFFF2F2F7)
    val PlaylistFavoriteStar = Color(0xFFFF2D55)
}
