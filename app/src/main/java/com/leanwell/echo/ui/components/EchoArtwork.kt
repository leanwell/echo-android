package com.leanwell.echo.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.leanwell.echo.data.OfflineArtworkStore
import java.io.File
import java.net.URI
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.request.transformations
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.util.LetterboxCropTransformation

@Composable
fun EchoArtwork(
    url: String?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    @DrawableRes fallbackRes: Int? = null,
    contentScale: ContentScale = ContentScale.Crop,
    highRes: Boolean = false,
    applyLetterboxCrop: Boolean = true,
    emptyColor: Color = EchoColors.CardPlaceholder,
) {
    val isInspection = LocalInspectionMode.current
    val resolvedUrl = remember(url, highRes) {
        if (url.isNullOrBlank()) null else upgradeArtworkUrl(url, if (highRes) 1080 else 360)
    }

    if (isInspection || resolvedUrl == null) {
        if (fallbackRes != null) {
            Image(
                painter = painterResource(fallbackRes),
                contentDescription = contentDescription,
                contentScale = contentScale,
                modifier = modifier,
            )
        } else {
            Box(modifier = modifier.background(emptyColor))
        }
    } else {
        val context = LocalContext.current
        val offlineArtRevision by OfflineArtworkStore.revision.collectAsState()
        val isLocalFile = resolvedUrl.startsWith("file://", ignoreCase = true)
        val fileVersion = remember(resolvedUrl, offlineArtRevision, isLocalFile) {
            if (isLocalFile) {
                runCatching { File(URI(resolvedUrl)).lastModified() }.getOrDefault(0L)
            } else {
                0L
            }
        }
        val request = remember(resolvedUrl, applyLetterboxCrop, fileVersion) {
            ImageRequest.Builder(context)
                .data(resolvedUrl)
                .crossfade(true)
                .apply {
                    if (isLocalFile) {
                        memoryCacheKey("$resolvedUrl#$fileVersion")
                    }
                    if (applyLetterboxCrop) {
                        transformations(LetterboxCropTransformation())
                    }
                }
                .build()
        }
        val fallbackPainter = fallbackRes?.let { painterResource(it) }
        Box(modifier = modifier.background(emptyColor)) {
            AsyncImage(
                model = request,
                contentDescription = contentDescription,
                placeholder = fallbackPainter,
                error = fallbackPainter,
                fallback = fallbackPainter,
                contentScale = contentScale,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

internal fun upgradeArtworkUrl(url: String, dim: Int): String {
    if (url.contains("i.ytimg.com") || url.contains("img.youtube.com")) {
        if (dim >= 720) {
            val base = url.substringBefore('?')
            return base
                .replace("/default.jpg", "/sddefault.jpg")
                .replace("/mqdefault.jpg", "/sddefault.jpg")
                .replace("/hqdefault.jpg", "/sddefault.jpg")
        }
        return url
    }
    if (!url.contains("googleusercontent.com") && !url.contains("ggpht.com")) {
        return url
    }
    val slashIdx = url.lastIndexOf('/')
    if (slashIdx < 0) return url
    val tail = url.substring(slashIdx + 1)
    val eqIdx = tail.indexOf('=')
    if (eqIdx >= 0) {
        val param = tail.substring(eqIdx + 1)
        if (param.startsWith('w') || param.startsWith('s')) {
            return "${url.take(slashIdx + 1 + eqIdx)}=w$dim-h$dim-l90-rj"
        }
        return url
    }
    return "$url=w$dim-h$dim-l90-rj"
}
