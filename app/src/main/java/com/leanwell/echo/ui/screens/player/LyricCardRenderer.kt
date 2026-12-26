package com.leanwell.echo.ui.screens.player

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.URL
import kotlin.math.max

enum class LyricCardRatio(val label: String, val width: Int, val height: Int) {
    Square("1:1", 1080, 1080),
    Classic("4:3", 1440, 1080),
    Story("9:16", 1080, 1920),
}

enum class LyricCardStyle(val label: String) {
    AlbumBlur("Blur"),
    Accent("Accent"),
    Dark("Dark"),
    Transparent("Clear"),
}

object LyricCardRenderer {

    suspend fun loadArtworkBitmap(
        context: Context,
        trackId: String,
        thumbnailUrl: String?,
        localFilePath: String?,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val localCandidates = listOfNotNull(
            localFilePath?.takeIf { it.isNotBlank() }?.let(::File),
            File(context.filesDir, "downloads/$trackId.jpg"),
        )
        var localFallback: Bitmap? = null
        for (f in localCandidates) {
            if (f.exists() && f.length() > 0L) {
                val decoded = BitmapFactory.decodeFile(f.absolutePath)
                if (decoded != null) {
                    // Use local file immediately if it's already high-res (>= 500px).
                    if (max(decoded.width, decoded.height) >= 500) {
                        return@withContext decoded
                    }
                    if (localFallback == null) localFallback = decoded
                }
            }
        }
        val rawUrl = thumbnailUrl?.takeIf { it.isNotBlank() } ?: return@withContext localFallback
        val candidates = buildHighResUrlCandidates(rawUrl)
        for (u in candidates) {
            val fetched = runCatching {
                URL(u).openStream().use { BitmapFactory.decodeStream(it) }
            }.getOrNull()
            if (fetched != null && max(fetched.width, fetched.height) >= 300) {
                if (localFallback != null && localFallback !== fetched) localFallback.recycle()
                return@withContext fetched
            }
        }
        localFallback
    }

    private fun buildHighResUrlCandidates(url: String): List<String> {
        val out = mutableListOf<String>()
        when {
            url.contains("googleusercontent.com") || url.contains("ggpht.com") -> {
                val upgraded = Regex("=w\\d+-h\\d+[^?]*").replace(url, "=w1080-h1080-l90-rj")
                if (upgraded != url) out.add(upgraded)
                val upgradedS = Regex("=s\\d+[^?]*").replace(url, "=s1080")
                if (upgradedS != url && upgradedS != upgraded) out.add(upgradedS)
            }
            url.contains("i.ytimg.com") -> {
                out.add(
                    url.replace("/hqdefault.jpg", "/maxresdefault.jpg")
                        .replace("/mqdefault.jpg", "/maxresdefault.jpg")
                        .replace("/sddefault.jpg", "/maxresdefault.jpg"),
                )
                out.add(
                    url.replace("/hqdefault.jpg", "/sddefault.jpg")
                        .replace("/mqdefault.jpg", "/sddefault.jpg"),
                )
            }
        }
        out.add(url)
        return out.distinct()
    }

    fun render(
        lines: List<String>,
        title: String,
        artist: String,
        artwork: Bitmap?,
        ratio: LyricCardRatio,
        style: LyricCardStyle,
        accentColor: Int = 0xFF7B5CFA.toInt(),
        showWatermark: Boolean = true,
    ): Bitmap {
        val w = ratio.width
        val h = ratio.height
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        drawBackground(canvas, w, h, artwork, style, accentColor)

        val minDim = minOf(w, h).toFloat()
        val cardWidth = when (ratio) {
            LyricCardRatio.Square -> (w * 0.84f)
            LyricCardRatio.Classic -> (w * 0.72f)
            LyricCardRatio.Story -> (w * 0.86f)
        }
        val cardPad = minDim * 0.055f
        val cornerRadius = minDim * 0.045f
        val innerWidth = (cardWidth - cardPad * 2f).toInt().coerceAtLeast(200)

        val lyricText = lines.filter { it.isNotBlank() }.joinToString("\n").ifBlank { title }
        val baseFontSize = when {
            lyricText.length > 160 -> minDim * 0.048f
            lyricText.length > 90 -> minDim * 0.056f
            else -> minDim * 0.068f
        }
        val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = baseFontSize
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = -0.015f
        }
        val textLayout = StaticLayout.Builder
            .obtain(lyricText, 0, lyricText.length, textPaint, innerWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setLineSpacing(baseFontSize * 0.14f, 1.0f)
            .setIncludePad(false)
            .build()

        val artThumbSize = minDim * 0.125f
        val gapBetweenLyricsAndFooter = minDim * 0.055f
        val contentHeight = textLayout.height + gapBetweenLyricsAndFooter + artThumbSize
        val cardHeight = (contentHeight + cardPad * 2f).coerceAtMost(h * 0.82f)
        val cardLeft = (w - cardWidth) / 2f
        val cardTop = (h - cardHeight) / 2f
        val cardRect = RectF(cardLeft, cardTop, cardLeft + cardWidth, cardTop + cardHeight)

        // Subtle drop shadow + dark translucent card (matches Figma share lyrics reference)
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, 0, 0, 0)
            setShadowLayer(minDim * 0.045f, 0f, minDim * 0.018f, Color.argb(140, 0, 0, 0))
        }
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, shadowPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (style) {
                LyricCardStyle.AlbumBlur -> Color.argb(208, 28, 24, 28)
                LyricCardStyle.Accent -> Color.argb(215, 22, 20, 30)
                LyricCardStyle.Dark -> Color.argb(255, 27, 26, 31)
                LyricCardStyle.Transparent -> Color.argb(205, 20, 19, 24)
            }
        }
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, cardPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = max(1.5f, minDim * 0.002f)
            color = Color.argb(46, 255, 255, 255)
        }
        canvas.drawRoundRect(cardRect, cornerRadius, cornerRadius, borderPaint)

        // Lyrics text block
        canvas.save()
        canvas.translate(cardLeft + cardPad, cardTop + cardPad)
        textLayout.draw(canvas)
        canvas.restore()

        // Footer: artwork thumbnail + title + artist + Echo brand mark
        val footerTop = cardTop + cardPad + textLayout.height + gapBetweenLyricsAndFooter
        val thumbRect = RectF(
            cardLeft + cardPad,
            footerTop,
            cardLeft + cardPad + artThumbSize,
            footerTop + artThumbSize,
        )
        drawRoundedThumbnail(canvas, thumbRect, artwork, accentColor, minDim * 0.018f)

        val metaLeft = thumbRect.right + minDim * 0.03f
        val metaMaxWidth = (cardRect.right - cardPad - metaLeft).toInt().coerceAtLeast(100)

        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = minDim * 0.034f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(205, 255, 255, 255)
            textSize = minDim * 0.029f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val brandPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 255, 255, 255)
            textSize = minDim * 0.024f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.06f
        }

        val clippedTitle = ellipsize(title, titlePaint, metaMaxWidth.toFloat())
        val clippedArtist = ellipsize(artist, artistPaint, metaMaxWidth.toFloat())

        val line1Y = if (showWatermark) footerTop + artThumbSize * 0.30f else footerTop + artThumbSize * 0.42f
        val line2Y = if (showWatermark) footerTop + artThumbSize * 0.62f else footerTop + artThumbSize * 0.78f
        val line3Y = footerTop + artThumbSize * 0.92f
        canvas.drawText(clippedTitle, metaLeft, line1Y, titlePaint)
        canvas.drawText(clippedArtist, metaLeft, line2Y, artistPaint)
        if (showWatermark) {
            canvas.drawText("ECHO", metaLeft, line3Y, brandPaint)
        }

        return bitmap
    }

    fun renderSongCard(
        title: String,
        artist: String,
        album: String?,
        year: String?,
        artwork: Bitmap?,
        ratio: LyricCardRatio,
        style: LyricCardStyle,
        accentColor: Int = 0xFFFB2C48.toInt(),
        showWatermark: Boolean = true,
    ): Bitmap {
        val w = ratio.width
        val h = ratio.height
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)

        drawBackground(canvas, w, h, artwork, style, accentColor)

        val minDim = minOf(w, h).toFloat()
        val cardWidth = when (ratio) {
            LyricCardRatio.Square -> w * 0.78f
            LyricCardRatio.Classic -> w * 0.58f
            LyricCardRatio.Story -> w * 0.80f
        }
        val pad = minDim * 0.055f
        val artSize = cardWidth - pad * 2f
        val cardHeight = artSize + pad * 2f + minDim * 0.165f
        val cardLeft = (w - cardWidth) / 2f
        val cardTop = (h - cardHeight) / 2f
        val cardRect = RectF(cardLeft, cardTop, cardLeft + cardWidth, cardTop + cardHeight)
        val cardRadius = minDim * 0.048f

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(125, 0, 0, 0)
            setShadowLayer(minDim * 0.05f, 0f, minDim * 0.02f, Color.argb(150, 0, 0, 0))
        }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, shadowPaint)

        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = when (style) {
                LyricCardStyle.Transparent -> Color.argb(205, 20, 19, 24)
                LyricCardStyle.Dark -> Color.argb(255, 27, 26, 31)
                else -> Color.argb(214, 24, 22, 28)
            }
        }
        canvas.drawRoundRect(cardRect, cardRadius, cardRadius, cardPaint)
        canvas.drawRoundRect(
            cardRect,
            cardRadius,
            cardRadius,
            Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = max(1.5f, minDim * 0.002f)
                color = Color.argb(46, 255, 255, 255)
            },
        )

        val artRect = RectF(cardLeft + pad, cardTop + pad, cardLeft + pad + artSize, cardTop + pad + artSize)
        drawRoundedThumbnail(canvas, artRect, artwork, accentColor, minDim * 0.032f)

        val metaTop = artRect.bottom + minDim * 0.032f
        val maxTextW = artSize
        val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = minDim * 0.046f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
        }
        val artistPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(205, 255, 255, 255)
            textSize = minDim * 0.034f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
        }
        val subPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(145, 255, 255, 255)
            textSize = minDim * 0.025f
            typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
            letterSpacing = 0.06f
        }
        canvas.drawText(ellipsize(title, titlePaint, maxTextW), artRect.left, metaTop + titlePaint.textSize, titlePaint)
        val subLine = listOfNotNull(artist.takeIf { it.isNotBlank() }, album?.takeIf { it.isNotBlank() && it != title }, year?.takeIf { it.isNotBlank() }).joinToString(" · ")
        canvas.drawText(ellipsize(subLine, artistPaint, maxTextW), artRect.left, metaTop + titlePaint.textSize + artistPaint.textSize * 1.25f, artistPaint)
        if (showWatermark) {
            canvas.drawText("ECHO", artRect.left, cardRect.bottom - pad * 0.65f, subPaint)
        }

        return bitmap
    }

    private fun drawBackground(
        canvas: Canvas,
        w: Int,
        h: Int,
        artwork: Bitmap?,
        style: LyricCardStyle,
        accentColor: Int,
    ) {
        when (style) {
            LyricCardStyle.Transparent -> {
                canvas.drawColor(Color.TRANSPARENT, android.graphics.PorterDuff.Mode.CLEAR)
            }
            LyricCardStyle.Dark -> {
                val grad = LinearGradient(
                    0f,
                    0f,
                    w.toFloat(),
                    h.toFloat(),
                    intArrayOf(0xFF131218.toInt(), 0xFF0A0A0D.toInt()),
                    null,
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = grad })
            }
            LyricCardStyle.Accent -> {
                val darker = darkenColor(accentColor, 0.32f)
                val mid = darkenColor(accentColor, 0.62f)
                val grad = LinearGradient(
                    0f,
                    0f,
                    w.toFloat(),
                    h.toFloat(),
                    intArrayOf(mid, darker, 0xFF0D0C12.toInt()),
                    floatArrayOf(0f, 0.55f, 1f),
                    Shader.TileMode.CLAMP,
                )
                canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = grad })
            }
            LyricCardStyle.AlbumBlur -> {
                if (artwork != null) {
                    val blurred = smoothBlurBitmap(artwork, targetSize = 180, radius = 14)
                    val src = Rect(0, 0, blurred.width, blurred.height)
                    val dst = centerCropRect(blurred.width, blurred.height, w, h)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG or Paint.DITHER_FLAG)
                    canvas.drawBitmap(blurred, src, dst, paint)
                    // Gentle vignette overlay for strong contrast behind card
                    val overlay = LinearGradient(
                        0f,
                        0f,
                        0f,
                        h.toFloat(),
                        intArrayOf(Color.argb(60, 0, 0, 0), Color.argb(105, 0, 0, 0)),
                        null,
                        Shader.TileMode.CLAMP,
                    )
                    canvas.drawRect(0f, 0f, w.toFloat(), h.toFloat(), Paint().apply { shader = overlay })
                    if (blurred !== artwork) blurred.recycle()
                } else {
                    drawBackground(canvas, w, h, null, LyricCardStyle.Accent, accentColor)
                }
            }
        }
    }

    private fun drawRoundedThumbnail(
        canvas: Canvas,
        rect: RectF,
        artwork: Bitmap?,
        accentColor: Int,
        radius: Float,
    ) {
        val path = android.graphics.Path().apply {
            addRoundRect(rect, radius, radius, android.graphics.Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(path)
        if (artwork != null) {
            val src = Rect(0, 0, artwork.width, artwork.height)
            canvas.drawBitmap(artwork, src, rect, Paint(Paint.FILTER_BITMAP_FLAG))
        } else {
            canvas.drawRect(rect, Paint().apply { color = darkenColor(accentColor, 0.7f) })
        }
        canvas.restore()
    }

    // Smooth 3-pass separable box blur approximating a true Gaussian blur with zero pixelation.
    private fun smoothBlurBitmap(src: Bitmap, targetSize: Int, radius: Int): Bitmap {
        val aspect = src.width.toFloat() / src.height.coerceAtLeast(1).toFloat()
        val bw = if (aspect >= 1f) targetSize else (targetSize * aspect).toInt().coerceAtLeast(32)
        val bh = if (aspect >= 1f) (targetSize / aspect).toInt().coerceAtLeast(32) else targetSize
        val bmp = Bitmap.createScaledBitmap(src, bw, bh, true)
        val pixels = IntArray(bw * bh)
        val temp = IntArray(bw * bh)
        bmp.getPixels(pixels, 0, bw, 0, 0, bw, bh)
        val r = radius.coerceIn(2, 24)
        repeat(3) {
            boxBlurPassH(pixels, temp, bw, bh, r)
            boxBlurPassV(temp, pixels, bw, bh, r)
        }
        val out = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
        out.setPixels(pixels, 0, bw, 0, 0, bw, bh)
        if (bmp !== src) bmp.recycle()
        return out
    }

    private fun boxBlurPassH(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (y in 0 until h) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            val rowOff = y * w
            for (i in -r..r) {
                val px = src[rowOff + i.coerceIn(0, w - 1)]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (x in 0 until w) {
                dst[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outPx = src[rowOff + (x - r).coerceIn(0, w - 1)]
                val inPx = src[rowOff + (x + r + 1).coerceIn(0, w - 1)]
                rSum += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                gSum += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                bSum += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
    }

    private fun boxBlurPassV(src: IntArray, dst: IntArray, w: Int, h: Int, r: Int) {
        val div = r * 2 + 1
        for (x in 0 until w) {
            var rSum = 0
            var gSum = 0
            var bSum = 0
            for (i in -r..r) {
                val px = src[i.coerceIn(0, h - 1) * w + x]
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
            }
            for (y in 0 until h) {
                dst[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                val outPx = src[(y - r).coerceIn(0, h - 1) * w + x]
                val inPx = src[(y + r + 1).coerceIn(0, h - 1) * w + x]
                rSum += ((inPx shr 16) and 0xFF) - ((outPx shr 16) and 0xFF)
                gSum += ((inPx shr 8) and 0xFF) - ((outPx shr 8) and 0xFF)
                bSum += (inPx and 0xFF) - (outPx and 0xFF)
            }
        }
    }

    private fun centerCropRect(srcW: Int, srcH: Int, dstW: Int, dstH: Int): Rect {
        val scale = max(dstW.toFloat() / srcW.toFloat(), dstH.toFloat() / srcH.toFloat())
        val outW = (srcW * scale).toInt()
        val outH = (srcH * scale).toInt()
        val left = (dstW - outW) / 2
        val top = (dstH - outH) / 2
        return Rect(left, top, left + outW, top + outH)
    }

    private fun ellipsize(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var end = text.length
        while (end > 1 && paint.measureText(text.substring(0, end) + "…") > maxWidth) {
            end--
        }
        return text.substring(0, end).trimEnd() + "…"
    }

    private fun darkenColor(color: Int, factor: Float): Int {
        val r = (Color.red(color) * factor).toInt().coerceIn(0, 255)
        val g = (Color.green(color) * factor).toInt().coerceIn(0, 255)
        val b = (Color.blue(color) * factor).toInt().coerceIn(0, 255)
        return Color.argb(255, r, g, b)
    }

    suspend fun shareImage(context: Context, bitmap: Bitmap, trackTitle: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val dir = File(context.cacheDir, "shared_lyrics").apply { mkdirs() }
                val file = File(dir, "echo_lyric_${System.currentTimeMillis()}.png")
                file.outputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                }
                val uri: Uri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    file,
                )
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "image/png"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    putExtra(Intent.EXTRA_SUBJECT, trackTitle)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                val chooser = Intent.createChooser(shareIntent, "Share Lyrics").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                true
            }.getOrDefault(false)
        }

    suspend fun saveToDevice(context: Context, bitmap: Bitmap, trackTitle: String): Boolean =
        withContext(Dispatchers.IO) {
            runCatching {
                val safeTitle = trackTitle.replace(Regex("[^A-Za-z0-9_-]"), "_").take(32).ifBlank { "lyric" }
                val fileName = "Echo_${safeTitle}_${System.currentTimeMillis()}.png"
                val values = ContentValues().apply {
                    put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                    put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Echo")
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                }
                val resolver = context.contentResolver
                val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                    ?: return@withContext false
                resolver.openOutputStream(uri)?.use { out ->
                    bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
                } ?: return@withContext false
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                }
                true
            }.getOrDefault(false)
        }
}
