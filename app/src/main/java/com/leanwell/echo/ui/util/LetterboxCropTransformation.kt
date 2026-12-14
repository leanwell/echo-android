package com.leanwell.echo.ui.util

import android.graphics.Bitmap
import android.graphics.Color
import coil3.size.Size
import coil3.transform.Transformation
import kotlin.math.abs
import kotlin.math.max

/**
 * Strips symmetric black letterbox bars from 4:3 YouTube video thumbnails
 * while leaving square covers, 16:9 covers, and dark album art untouched.
 */
class LetterboxCropTransformation : Transformation() {
    override val cacheKey: String = "echo_letterbox_crop_v1"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        val w = input.width
        val h = input.height
        if (w <= 0 || h <= 0 || w <= h) return input

        val ratio = w.toFloat() / h.toFloat()
        if (ratio < 1.25f || ratio > 1.45f) return input

        val stepX = max(w / 64, 1)

        fun isBlackRow(y: Int): Boolean {
            var total = 0
            var black = 0
            var x = 0
            while (x < w) {
                val px = input.getPixel(x, y)
                total++
                if (Color.red(px) <= 14 && Color.green(px) <= 14 && Color.blue(px) <= 14) {
                    black++
                }
                x += stepX
            }
            return total > 0 && black * 100 >= total * 98
        }

        val maxScan = h / 4
        var top = 0
        while (top < maxScan && isBlackRow(top)) {
            top++
        }

        var bottom = 0
        while (bottom < maxScan && isBlackRow(h - 1 - bottom)) {
            bottom++
        }

        val minBar = max(h / 16, 8)
        if (top < minBar || bottom < minBar) return input
        if (abs(top - bottom) > max(h / 20, 4)) return input

        val newH = h - (top + bottom)
        if (newH < h / 2) return input

        val stepY = max(newH / 16, 1)
        var hasNonBlackCenter = false
        var y = top
        outer@ while (y < h - bottom) {
            var x = 0
            while (x < w) {
                val px = input.getPixel(x, y)
                if (Color.red(px) > 24 || Color.green(px) > 24 || Color.blue(px) > 24) {
                    hasNonBlackCenter = true
                    break@outer
                }
                x += stepX
            }
            y += stepY
        }

        if (!hasNonBlackCenter) return input

        return Bitmap.createBitmap(input, 0, top, w, newH)
    }
}
