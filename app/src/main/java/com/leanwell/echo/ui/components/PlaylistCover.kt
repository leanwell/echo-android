package com.leanwell.echo.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.model.PlaylistCoverVariant
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTheme
import com.leanwell.echo.ui.theme.InterFontFamily

/**
 * 180x180dp Playlist Cover matching Figma `Components -> Playlist Cover` (`17:1380..1401`).
 */
@Composable
fun PlaylistCover(
    title: String,
    variant: PlaylistCoverVariant,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .size(180.dp)
            .clip(shape)
            .border(0.5.dp, Color(0x1A000000), shape),
    ) {
        when (variant) {
            PlaylistCoverVariant.DiagonalGradient -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.linearGradient(
                                colorStops = arrayOf(
                                    0.16f to EchoColors.Black,
                                    0.71f to EchoColors.PlaylistMidGray,
                                    1.0f to EchoColors.White,
                                ),
                                start = Offset(180f, 180f),
                                end = Offset(0f, 0f),
                            ),
                        )
                        .padding(16.dp),
                ) {
                    Text(
                        text = title,
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 20.sp,
                        lineHeight = 25.sp,
                        letterSpacing = (-0.45).sp,
                        color = EchoColors.Black,
                    )
                }
            }

            PlaylistCoverVariant.SectionGradient -> {
                val stripStarts = listOf(0.40f, 0.45f, 0.50f, 0.45f, 0.40f, 0.35f, 0.25f, 0.30f, 0.40f)
                Row(modifier = Modifier.fillMaxSize()) {
                    stripStarts.forEach { stop ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            stop to EchoColors.Black,
                                            (stop + 0.20f) to EchoColors.PlaylistLightGray,
                                            0.95f to EchoColors.White,
                                        ),
                                    ),
                                ),
                        )
                    }
                }
                Text(
                    text = title,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    letterSpacing = (-0.45).sp,
                    color = EchoColors.White,
                    modifier = Modifier.padding(16.dp),
                )
            }

            PlaylistCoverVariant.Bigradient -> {
                Row(modifier = Modifier.fillMaxSize()) {
                    repeat(2) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(
                                    Brush.verticalGradient(
                                        colorStops = arrayOf(
                                            0.05f to EchoColors.White,
                                            0.40f to EchoColors.PlaylistLightGray,
                                            1.0f to EchoColors.Black,
                                        ),
                                    ),
                                ),
                        )
                    }
                }
                Text(
                    text = title,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 20.sp,
                    lineHeight = 25.sp,
                    letterSpacing = (-0.45).sp,
                    color = EchoColors.Black,
                    modifier = Modifier.padding(16.dp),
                )
            }

            PlaylistCoverVariant.FavoriteStar -> {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(EchoColors.PlaylistFavoriteBg),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_star_filled),
                        contentDescription = "Favorite",
                        tint = EchoColors.PlaylistFavoriteStar,
                        modifier = Modifier.size(84.dp),
                    )
                }
            }
        }
    }
}

@Preview
@Composable
private fun PlaylistCoverPreview() {
    EchoTheme {
        Row {
            PlaylistCover("Chill", PlaylistCoverVariant.DiagonalGradient, Modifier.size(90.dp))
            PlaylistCover("Mix", PlaylistCoverVariant.SectionGradient, Modifier.size(90.dp))
            PlaylistCover("Night", PlaylistCoverVariant.Bigradient, Modifier.size(90.dp))
            PlaylistCover("Fav", PlaylistCoverVariant.FavoriteStar, Modifier.size(90.dp))
        }
    }
}
