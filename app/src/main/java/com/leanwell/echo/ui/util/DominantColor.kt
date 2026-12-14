package com.leanwell.echo.ui.util

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun rememberDominantArtworkColor(
    url: String?,
    fallback: Color = Color(0xFF14131A),
): Color {
    val isInspection = LocalInspectionMode.current
    val context = LocalContext.current
    var targetColor by remember(url, fallback) { mutableStateOf(fallback) }

    if (!isInspection && !url.isNullOrBlank()) {
        LaunchedEffect(url) {
            val extracted = withContext(Dispatchers.IO) {
                runCatching {
                    val loader = SingletonImageLoader.get(context)
                    val request = ImageRequest.Builder(context)
                        .data(url)
                        .size(48, 48)
                        .allowHardware(false)
                        .build()
                    val result = loader.execute(request)
                    val bmp = result.image?.toBitmap() ?: return@runCatching null
                    extractDeepDominantColor(bmp)
                }.getOrNull()
            }
            if (extracted != null) {
                targetColor = extracted
            }
        }
    }

    val animated by animateColorAsState(
        targetValue = targetColor,
        animationSpec = tween(durationMillis = 420),
        label = "dominantArtworkColor",
    )
    return animated
}

private fun extractDeepDominantColor(bitmap: Bitmap): Color {
    val buckets = FloatArray(36)
    val bucketR = FloatArray(36)
    val bucketG = FloatArray(36)
    val bucketB = FloatArray(36)
    val hsv = FloatArray(3)

    val w = bitmap.width
    val h = bitmap.height
    var totalWeight = 0f
    var avgR = 0f
    var avgG = 0f
    var avgB = 0f

    for (y in 0 until h step 2) {
        for (x in 0 until w step 2) {
            val px = bitmap.getPixel(x, y)
            if (AndroidColor.alpha(px) < 128) continue
            val r = AndroidColor.red(px)
            val g = AndroidColor.green(px)
            val b = AndroidColor.blue(px)
            AndroidColor.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            if (value < 0.08f) continue

            // Favor colorful, mid-bright artwork pixels over washed highlights or near-black shadows.
            val chromaWeight = (0.15f + sat * 2.2f) * (1f - kotlin.math.abs(value - 0.55f) * 0.5f)
            val hueBucket = ((hsv[0] / 10f).toInt()).coerceIn(0, 35)
            buckets[hueBucket] += chromaWeight
            bucketR[hueBucket] += r * chromaWeight
            bucketG[hueBucket] += g * chromaWeight
            bucketB[hueBucket] += b * chromaWeight

            avgR += r
            avgG += g
            avgB += b
            totalWeight += 1f
        }
    }

    val bestIdx = buckets.indices.maxByOrNull { buckets[it] } ?: 0
    val bestW = buckets[bestIdx]
    val (rawR, rawG, rawB) = if (bestW > 0.01f) {
        Triple(bucketR[bestIdx] / bestW, bucketG[bestIdx] / bestW, bucketB[bestIdx] / bestW)
    } else if (totalWeight > 0f) {
        Triple(avgR / totalWeight, avgG / totalWeight, avgB / totalWeight)
    } else {
        return Color(0xFF14131A)
    }

    AndroidColor.RGBToHSV(
        rawR.toInt().coerceIn(0, 255),
        rawG.toInt().coerceIn(0, 255),
        rawB.toInt().coerceIn(0, 255),
        hsv,
    )
    // Clamp into a rich, moody backdrop that preserves white text readability across the entire screen.
    val deepSat = if (hsv[1] < 0.12f) hsv[1] else hsv[1].coerceIn(0.32f, 0.72f)
    val deepVal = hsv[2].coerceIn(0.18f, 0.34f)
    val argb = AndroidColor.HSVToColor(floatArrayOf(hsv[0], deepSat, deepVal))
    return Color(argb)
}
