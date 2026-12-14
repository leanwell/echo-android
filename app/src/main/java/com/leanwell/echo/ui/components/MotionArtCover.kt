package com.leanwell.echo.ui.components

import android.graphics.Matrix
import android.view.TextureView
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer

/**
 * Renders static artwork via [EchoArtwork] and smoothly fades in a muted,
 * looping 720p Apple Music motion cover video (`TextureView` + Media3 `ExoPlayer`)
 * when [motionFilePath] is available (`ECHO_ANDROID_PORT_SPEC.md` Section 6.2).
 */
@Composable
fun MotionArtCover(
    url: String?,
    fallbackRes: Int?,
    motionFilePath: String?,
    isPlaying: Boolean,
    contentDescription: String?,
    contentScale: ContentScale = ContentScale.Crop,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        EchoArtwork(
            url = url,
            fallbackRes = fallbackRes,
            highRes = true,
            contentDescription = contentDescription,
            contentScale = contentScale,
            modifier = Modifier.fillMaxSize(),
        )

        if (!motionFilePath.isNullOrBlank()) {
            val context = LocalContext.current
            var firstFrameRendered by remember(motionFilePath) { mutableStateOf(false) }
            val videoAlpha by animateFloatAsState(
                targetValue = if (firstFrameRendered) 1f else 0f,
                animationSpec = tween(durationMillis = 500),
                label = "motionArtFadeIn",
            )

            val exoPlayer = remember(motionFilePath) {
                ExoPlayer.Builder(context).build().apply {
                    volume = 0f
                    repeatMode = Player.REPEAT_MODE_ONE
                    setMediaItem(MediaItem.fromUri(android.net.Uri.fromFile(java.io.File(motionFilePath))))
                    prepare()
                    playWhenReady = true
                }
            }
            var videoSize by remember(motionFilePath) { mutableStateOf(exoPlayer.videoSize) }
            val latestVideoSize = remember(motionFilePath) { arrayOf(videoSize) }
            latestVideoSize[0] = videoSize

            DisposableEffect(exoPlayer) {
                val listener = object : Player.Listener {
                    override fun onRenderedFirstFrame() {
                        firstFrameRendered = true
                    }

                    override fun onVideoSizeChanged(newSize: VideoSize) {
                        videoSize = newSize
                    }
                }
                exoPlayer.addListener(listener)
                onDispose {
                    exoPlayer.removeListener(listener)
                    exoPlayer.setVideoTextureView(null)
                    exoPlayer.release()
                }
            }

            DisposableEffect(exoPlayer, isPlaying) {
                exoPlayer.playWhenReady = isPlaying
                onDispose {}
            }

            AndroidView(
                factory = { ctx ->
                    TextureView(ctx).also { tv ->
                        tv.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                            applyCenterCropTransform(tv, latestVideoSize[0])
                        }
                        exoPlayer.setVideoTextureView(tv)
                    }
                },
                update = { tv ->
                    latestVideoSize[0] = videoSize
                    exoPlayer.setVideoTextureView(tv)
                    applyCenterCropTransform(tv, videoSize)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer { alpha = videoAlpha },
            )
        }
    }
}

private fun applyCenterCropTransform(textureView: TextureView, videoSize: VideoSize) {
    val viewWidth = textureView.width.toFloat()
    val viewHeight = textureView.height.toFloat()
    if (viewWidth <= 0f || viewHeight <= 0f || videoSize.width <= 0 || videoSize.height <= 0) {
        return
    }
    val viewAspect = viewWidth / viewHeight
    val videoAspect = (videoSize.width * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
    if (videoAspect <= 0f) return

    val (scaleX, scaleY) = if (videoAspect > viewAspect) {
        (videoAspect / viewAspect) to 1f
    } else {
        1f to (viewAspect / videoAspect)
    }

    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, viewWidth / 2f, viewHeight / 2f)
    }
    textureView.setTransform(matrix)
}
