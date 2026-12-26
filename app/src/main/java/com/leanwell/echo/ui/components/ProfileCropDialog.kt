package com.leanwell.echo.ui.components

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.InterFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max
import kotlin.math.min

@Composable
fun ProfileCropDialog(
    sourceUri: Uri,
    onCropped: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var srcBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var isSaving by remember { mutableStateOf(false) }

    LaunchedEffect(sourceUri) {
        srcBitmap = withContext(Dispatchers.IO) {
            runCatching {
                context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                    BitmapFactory.decodeStream(stream)
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.92f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 24.dp, vertical = 48.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Crop Profile Photo",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = EchoColors.White,
            )

            val cropBoxDp = 280.dp
            Box(
                modifier = Modifier
                    .size(cropBoxDp)
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF141416))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 4f)
                            val maxOff = 220f * scale
                            offsetX = (offsetX + pan.x).coerceIn(-maxOff, maxOff)
                            offsetY = (offsetY + pan.y).coerceIn(-maxOff, maxOff)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                srcBitmap?.let { bmp ->
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = "Crop preview",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                                translationX = offsetX
                                translationY = offsetY
                            },
                    )
                }
                // Dark vignette leaving circular cutout clear
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val radius = min(size.width, size.height) * 0.44f
                    val center = Offset(size.width / 2f, size.height / 2f)
                    val path = androidx.compose.ui.graphics.Path().apply {
                        addRect(Rect(0f, 0f, size.width, size.height))
                        addOval(Rect(center.x - radius, center.y - radius, center.x + radius, center.y + radius))
                        fillType = androidx.compose.ui.graphics.PathFillType.EvenOdd
                    }
                    drawPath(path, Color.Black.copy(alpha = 0.62f))
                    drawCircle(
                        color = Color.White.copy(alpha = 0.85f),
                        radius = radius,
                        center = center,
                        style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2.dp.toPx()),
                    )
                }
            }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = "Pinch to zoom · Drag to position",
                    fontFamily = InterFontFamily,
                    fontSize = 13.sp,
                    color = Color(0xFF9A9AA0),
                )
                Spacer(modifier = Modifier.height(20.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF27262C))
                            .clickable(onClick = onDismiss),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Cancel",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = EchoColors.White,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(EchoColors.EchoAccent)
                            .clickable(enabled = !isSaving && srcBitmap != null) {
                                val bmp = srcBitmap ?: return@clickable
                                isSaving = true
                                scope.launch {
                                    val savedPath = withContext(Dispatchers.IO) {
                                        runCatching {
                                            val outSize = 512
                                            val out = Bitmap.createBitmap(outSize, outSize, Bitmap.Config.ARGB_8888)
                                            val canvas = Canvas(out)
                                            val clipPath = Path().apply {
                                                addCircle(outSize / 2f, outSize / 2f, outSize / 2f, Path.Direction.CW)
                                            }
                                            canvas.clipPath(clipPath)
                                            val baseScale = max(
                                                outSize.toFloat() / bmp.width.toFloat(),
                                                outSize.toFloat() / bmp.height.toFloat(),
                                            ) * scale
                                            val drawW = bmp.width * baseScale
                                            val drawH = bmp.height * baseScale
                                            val left = (outSize - drawW) / 2f + (offsetX * (outSize / 700f))
                                            val top = (outSize - drawH) / 2f + (offsetY * (outSize / 700f))
                                            val dst = android.graphics.RectF(left, top, left + drawW, top + drawH)
                                            canvas.drawBitmap(bmp, null, dst, Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG))

                                            val file = File(context.filesDir, "profile_avatar.png")
                                            file.outputStream().use { fos ->
                                                out.compress(Bitmap.CompressFormat.PNG, 95, fos)
                                            }
                                            out.recycle()
                                            "${file.absolutePath}?t=${System.currentTimeMillis()}"
                                        }.getOrNull()
                                    }
                                    isSaving = false
                                    if (savedPath != null) onCropped(savedPath) else onDismiss()
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (isSaving) "Saving…" else "Save Photo",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 15.sp,
                            color = EchoColors.White,
                        )
                    }
                }
            }
        }
    }
}
