package com.leanwell.echo.ui.shader

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Shader
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.core.content.ContextCompat
import com.leanwell.echo.data.TrackArtworkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import uniffi.echo_core.ShaderSettings
import kotlin.math.abs

data class ProcessedShaderTexture(
    val bitmap: Bitmap,
    val shader: BitmapShader,
)

fun createProcessedTexture(pixels56: IntArray): ProcessedShaderTexture {
    val bmp = Bitmap.createBitmap(
        pixels56,
        SHADER_TEXTURE_SIZE,
        SHADER_TEXTURE_SIZE,
        Bitmap.Config.ARGB_8888,
    )
    val shader = BitmapShader(bmp, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        filterMode = BitmapShader.FILTER_MODE_LINEAR
    }
    return ProcessedShaderTexture(bitmap = bmp, shader = shader)
}

@Stable
class EchoShaderEngine {
    var currentTexture by mutableStateOf<ProcessedShaderTexture?>(null)
    var previousTexture by mutableStateOf<ProcessedShaderTexture?>(null)
    var transitionGen by mutableIntStateOf(0)
    val fadeAnimatable = Animatable(1f)
    var ambientAngleDeg by mutableFloatStateOf(0f)
    var audioLevelSmoothed by mutableFloatStateOf(0f)
    var beatPulse by mutableFloatStateOf(0f)

    val hasTexture: Boolean
        get() = currentTexture != null || previousTexture != null

    internal var shaderSource56: IntArray? = null
    internal var loadedArtKey: String? = null
    internal var lastBuiltSaturation: Float? = null
    internal var lastBuiltBlurPasses: Int? = null
    internal var artworkSeq = 0L
    internal var rebuildSeq = 0L
    internal var artworkJob: Job? = null
    internal var rebuildJob: Job? = null
    internal var cleanupJob: Job? = null

    fun releaseAll() {
        artworkJob?.cancel()
        artworkJob = null
        rebuildJob?.cancel()
        rebuildJob = null
        cleanupJob?.cancel()
        cleanupJob = null
        artworkSeq++
        rebuildSeq++
        shaderSource56 = null
        loadedArtKey = null
        lastBuiltSaturation = null
        lastBuiltBlurPasses = null
        // Drop references without synchronous Bitmap.recycle() so Skia RenderThread never sees a recycled bitmap.
        currentTexture = null
        previousTexture = null
        beatPulse = 0f
        audioLevelSmoothed = 0f
    }
}

@Composable
fun rememberEchoShaderEngine(
    context: Context,
    shaderSettings: ShaderSettings,
    shadersEnabled: Boolean,
    isGameMode: Boolean,
    artworkState: TrackArtworkState,
    fallbackCoverRes: Int?,
    fallbackTrackId: String?,
    isPlaying: Boolean,
    isExpandedOpen: Boolean,
    isAudioMeterVisible: Boolean,
    isAppVisible: Boolean,
    isWindowFocused: Boolean,
    rawAudioLevelProvider: () -> Float,
): EchoShaderEngine {
    val engine = remember { EchoShaderEngine() }
    val scope = rememberCoroutineScope()

    val effectiveEnabled = shadersEnabled && shaderSettings.enabled && !isGameMode
    val latestEffectiveEnabled by rememberUpdatedState(effectiveEnabled)
    val latestSaturation by rememberUpdatedState(shaderSettings.saturation)
    val latestBlurPasses by rememberUpdatedState(shaderSettings.blurPasses.toInt())
    val latestTransitionMs by rememberUpdatedState(shaderSettings.transitionDurationMs.toInt())
    val latestAudioReactive by rememberUpdatedState(shaderSettings.audioReactive)
    val latestAnimationSpeed by rememberUpdatedState(shaderSettings.animationSpeed)
    val latestBeatThreshold by rememberUpdatedState(shaderSettings.beatThreshold)
    val latestSpeedMultiplier by rememberUpdatedState(shaderSettings.speedMultiplier)
    val latestIsPlaying by rememberUpdatedState(isPlaying)
    val latestShowOnBrowse by rememberUpdatedState(shaderSettings.showOnBrowsePages)
    val latestPauseWhenInactive by rememberUpdatedState(shaderSettings.pauseWhenInactive)
    val latestExpandedOpen by rememberUpdatedState(isExpandedOpen)
    val latestAudioMeterVisible by rememberUpdatedState(isAudioMeterVisible)
    val latestAppVisible by rememberUpdatedState(isAppVisible)
    val latestWindowFocused by rememberUpdatedState(isWindowFocused)
    val latestAudioProvider by rememberUpdatedState(rawAudioLevelProvider)

    // Free everything immediately when shaders are disabled or Game Mode turns on.
    LaunchedEffect(effectiveEnabled) {
        if (!effectiveEnabled) {
            engine.releaseAll()
        }
    }

    // Bump shader_transition_gen when enabled or show_on_browse_pages toggles on.
    var prevEnabled by remember { mutableStateOf(effectiveEnabled) }
    var prevShowOnBrowse by remember { mutableStateOf(shaderSettings.showOnBrowsePages) }
    LaunchedEffect(effectiveEnabled, shaderSettings.showOnBrowsePages) {
        val enabledTurnedOn = !prevEnabled && effectiveEnabled
        val browseTurnedOn = !prevShowOnBrowse && shaderSettings.showOnBrowsePages
        prevEnabled = effectiveEnabled
        prevShowOnBrowse = shaderSettings.showOnBrowsePages
        if (effectiveEnabled && (enabledTurnedOn || browseTurnedOn) && engine.currentTexture != null) {
            engine.transitionGen += 1
        }
    }

    val artKey = remember(
        artworkState.trackId,
        artworkState.localFilePath,
        fallbackTrackId,
        fallbackCoverRes,
    ) {
        val localPath = artworkState.localFilePath
        when {
            !localPath.isNullOrBlank() &&
                (fallbackTrackId == null || artworkState.trackId == fallbackTrackId) ->
                "file:${artworkState.trackId}:$localPath"
            fallbackCoverRes != null ->
                "res:$fallbackTrackId:$fallbackCoverRes"
            !localPath.isNullOrBlank() ->
                "file:${artworkState.trackId}:$localPath"
            else -> null
        }
    }

    // Artwork decode -> 56x56 bilinear source -> saturate & blur -> crossfade transition.
    LaunchedEffect(effectiveEnabled, artKey) {
        if (!effectiveEnabled) return@LaunchedEffect
        if (artKey == null) {
            if (fallbackTrackId == null) {
                engine.releaseAll()
            }
            return@LaunchedEffect
        }
        if (artKey == engine.loadedArtKey && engine.currentTexture != null) {
            return@LaunchedEffect
        }

        engine.artworkJob?.cancel()
        engine.rebuildJob?.cancel()
        val seq = ++engine.artworkSeq
        engine.rebuildSeq++

        val filePath = artworkState.localFilePath?.takeIf { artKey.startsWith("file:") }
        val resId = fallbackCoverRes?.takeIf { artKey.startsWith("res:") }
        val targetSat = latestSaturation
        val targetBlur = latestBlurPasses

        engine.artworkJob = scope.launch {
            val source56 = withContext(Dispatchers.IO) {
                when {
                    filePath != null -> decodeAndDownscale56FromFile(filePath)
                    resId != null -> decodeAndDownscale56FromRes(context, resId)
                    else -> null
                }
            } ?: return@launch

            if (!isActive || seq != engine.artworkSeq || !latestEffectiveEnabled) return@launch

            val processedPixels = withContext(Dispatchers.Default) {
                saturateAndBlur56(source56, targetSat, targetBlur)
            }
            if (!isActive || seq != engine.artworkSeq || !latestEffectiveEnabled) return@launch

            val newTexture = createProcessedTexture(processedPixels)
            if (!isActive || seq != engine.artworkSeq || !latestEffectiveEnabled) return@launch

            commitNewTrackTexture(
                engine = engine,
                scope = scope,
                source56 = source56,
                artKey = artKey,
                saturation = targetSat,
                blurPasses = targetBlur,
                newTexture = newTexture,
                transitionMs = latestTransitionMs,
            )
        }
    }

    // Debounced 80ms rebuild when saturation or blurPasses changes on the same track.
    LaunchedEffect(effectiveEnabled, shaderSettings.saturation, shaderSettings.blurPasses) {
        if (!effectiveEnabled) return@LaunchedEffect
        val source56 = engine.shaderSource56 ?: return@LaunchedEffect
        val sat = shaderSettings.saturation
        val blur = shaderSettings.blurPasses.toInt()
        if (engine.lastBuiltSaturation == sat && engine.lastBuiltBlurPasses == blur) {
            return@LaunchedEffect
        }

        engine.rebuildJob?.cancel()
        val seq = ++engine.rebuildSeq
        engine.rebuildJob = scope.launch {
            delay(SHADER_REBUILD_DEBOUNCE_MS)
            if (!isActive || seq != engine.rebuildSeq || !latestEffectiveEnabled) return@launch

            val processedPixels = withContext(Dispatchers.Default) {
                saturateAndBlur56(source56, sat, blur)
            }
            if (!isActive || seq != engine.rebuildSeq || !latestEffectiveEnabled) return@launch

            val rebuilt = createProcessedTexture(processedPixels)
            if (!isActive || seq != engine.rebuildSeq || !latestEffectiveEnabled) return@launch

            // Swap directly without triggering a crossfade on same-track look edits.
            engine.currentTexture = rebuilt
            engine.lastBuiltSaturation = sat
            engine.lastBuiltBlurPasses = blur
        }
    }

    // Smooth fade-in keyed on transitionGen.
    LaunchedEffect(engine.transitionGen) {
        if (engine.transitionGen <= 0) return@LaunchedEffect
        val duration = latestTransitionMs.coerceIn(150, 2500)
        if (engine.fadeAnimatable.value > 0.01f) {
            engine.fadeAnimatable.snapTo(0f)
        }
        engine.fadeAnimatable.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = duration,
                easing = FastOutSlowInEasing,
            ),
        )
    }

    // Lifecycle & visibility gated animation loop (0% CPU when paused/hidden/unfocused/disabled).
    val shouldRun by remember {
        derivedStateOf {
            shouldRunAmbientTimer(
                enabled = latestEffectiveEnabled,
                hasTexture = engine.hasTexture,
                isExpandedOpen = latestExpandedOpen,
                showOnBrowsePages = latestShowOnBrowse,
                isAudioMeterVisible = latestAudioMeterVisible,
                isAppVisible = latestAppVisible,
                isWindowFocused = latestWindowFocused,
                pauseWhenInactive = latestPauseWhenInactive,
                isPlaying = latestIsPlaying,
                beatPulse = engine.beatPulse,
                animationSpeed = latestAnimationSpeed,
                audioReactive = latestAudioReactive,
                isGameMode = isGameMode,
            )
        }
    }

    LaunchedEffect(shouldRun) {
        if (!shouldRun) {
            if (!latestIsPlaying && engine.beatPulse < 0.01f) {
                engine.beatPulse = 0f
                engine.audioLevelSmoothed = 0f
            }
            return@LaunchedEffect
        }
        var lastNs = 0L
        while (isActive) {
            withFrameNanos { frameNs ->
                if (lastNs == 0L) {
                    lastNs = frameNs
                    return@withFrameNanos
                }
                val dt = ((frameNs - lastNs).coerceIn(0L, 100_000_000L)) / 1_000_000_000f
                lastNs = frameNs

                val next = stepAmbientMotion(
                    prev = AmbientMotionState(
                        ambientAngleDeg = engine.ambientAngleDeg,
                        audioLevelSmoothed = engine.audioLevelSmoothed,
                        beatPulse = engine.beatPulse,
                    ),
                    rawAudioLevel = latestAudioProvider(),
                    isPlaying = latestIsPlaying,
                    audioReactive = latestAudioReactive,
                    animationSpeed = latestAnimationSpeed,
                    beatThreshold = latestBeatThreshold,
                    speedMultiplier = latestSpeedMultiplier,
                    dtSeconds = dt,
                )

                if (abs(next.ambientAngleDeg - engine.ambientAngleDeg) > 0.0005f) {
                    engine.ambientAngleDeg = next.ambientAngleDeg
                }
                if (next.audioLevelSmoothed == 0f && engine.audioLevelSmoothed != 0f ||
                    abs(next.audioLevelSmoothed - engine.audioLevelSmoothed) > 0.0005f
                ) {
                    engine.audioLevelSmoothed = next.audioLevelSmoothed
                }
                if (next.beatPulse == 0f && engine.beatPulse != 0f ||
                    abs(next.beatPulse - engine.beatPulse) > 0.0005f
                ) {
                    engine.beatPulse = next.beatPulse
                }
            }
        }
    }

    DisposableEffect(engine) {
        onDispose {
            engine.releaseAll()
        }
    }

    return engine
}

private suspend fun commitNewTrackTexture(
    engine: EchoShaderEngine,
    scope: CoroutineScope,
    source56: IntArray,
    artKey: String,
    saturation: Float,
    blurPasses: Int,
    newTexture: ProcessedShaderTexture,
    transitionMs: Int,
) {
    engine.cleanupJob?.cancel()
    engine.fadeAnimatable.snapTo(0f)
    engine.previousTexture = engine.currentTexture
    engine.currentTexture = newTexture
    engine.shaderSource56 = source56
    engine.loadedArtKey = artKey
    engine.lastBuiltSaturation = saturation
    engine.lastBuiltBlurPasses = blurPasses
    engine.transitionGen += 1
    val capturedGen = engine.transitionGen

    val holdMs = transitionMs.coerceIn(150, 2500).toLong() + SHADER_CROSSFADE_CLEANUP_BUFFER_MS
    engine.cleanupJob = scope.launch {
        delay(holdMs)
        if (engine.transitionGen == capturedGen) {
            engine.previousTexture = null
        }
    }
}

private fun decodeAndDownscale56FromFile(path: String): IntArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

    val opts = BitmapFactory.Options().apply {
        inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, SHADER_TEXTURE_SIZE * 2)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    val decoded = BitmapFactory.decodeFile(path, opts) ?: return null
    return bitmapToPixels56AndRecycle(decoded)
}

private fun decodeAndDownscale56FromRes(context: Context, resId: Int): IntArray? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeResource(context.resources, resId, bounds)
    if (bounds.outWidth > 0 && bounds.outHeight > 0) {
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeSampleSize(bounds.outWidth, bounds.outHeight, SHADER_TEXTURE_SIZE * 2)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeResource(context.resources, resId, opts)
        if (decoded != null) {
            return bitmapToPixels56AndRecycle(decoded)
        }
    }

    val drawable = ContextCompat.getDrawable(context, resId) ?: return null
    val bmp = Bitmap.createBitmap(SHADER_TEXTURE_SIZE, SHADER_TEXTURE_SIZE, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, SHADER_TEXTURE_SIZE, SHADER_TEXTURE_SIZE)
    drawable.draw(canvas)
    val pixels = IntArray(SHADER_TEXTURE_SIZE * SHADER_TEXTURE_SIZE)
    bmp.getPixels(pixels, 0, SHADER_TEXTURE_SIZE, 0, 0, SHADER_TEXTURE_SIZE, SHADER_TEXTURE_SIZE)
    bmp.recycle()
    return pixels
}

private fun bitmapToPixels56AndRecycle(decoded: Bitmap): IntArray {
    val scaled = if (decoded.width == SHADER_TEXTURE_SIZE && decoded.height == SHADER_TEXTURE_SIZE) {
        decoded
    } else {
        Bitmap.createScaledBitmap(decoded, SHADER_TEXTURE_SIZE, SHADER_TEXTURE_SIZE, true)
    }
    val argb = if (scaled.config == Bitmap.Config.ARGB_8888) {
        scaled
    } else {
        scaled.copy(Bitmap.Config.ARGB_8888, false)
    }
    val pixels = IntArray(SHADER_TEXTURE_SIZE * SHADER_TEXTURE_SIZE)
    argb.getPixels(pixels, 0, SHADER_TEXTURE_SIZE, 0, 0, SHADER_TEXTURE_SIZE, SHADER_TEXTURE_SIZE)
    if (argb !== scaled) argb.recycle()
    if (scaled !== decoded) scaled.recycle()
    decoded.recycle()
    return pixels
}

private fun computeSampleSize(width: Int, height: Int, reqMinDim: Int): Int {
    var sampleSize = 1
    if (width > reqMinDim && height > reqMinDim) {
        val halfW = width / 2
        val halfH = height / 2
        while ((halfW / sampleSize) >= reqMinDim && (halfH / sampleSize) >= reqMinDim) {
            sampleSize *= 2
        }
    }
    return sampleSize
}
