package com.leanwell.echo.ui.shader

import android.graphics.RuntimeShader
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import uniffi.echo_core.AmbientPaletteBridge
import uniffi.echo_core.ShaderSettings
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

private const val ALBUM_ART_AGSL_SHADER = """
uniform shader uTex;
uniform float2 uRes;
uniform float uAngle;
uniform float uPulseMult;
uniform float uWarp;
uniform float uDither;
uniform float uOpacity;
const float SIZE = 56.0;
const float INV_ZOOM = 1.0 / 1.82;
const float CENTER = 27.5;

float hash(float2 p) {
    float d = mod(dot(p, float2(12.9898, 78.233)) + uAngle, 628.31853);
    return fract(sin(d) * 43758.5453);
}

half4 main(float2 fragCoord) {
    float2 res = max(uRes, float2(1.0, 1.0));
    float side = max(res.x, res.y) * 1.08 * max(uPulseMult, 0.5);
    float2 uv = (fragCoord - 0.5 * res) / side;
    float2 d = uv * SIZE * INV_ZOOM;
    float c = cos(uAngle);
    float s = sin(uAngle);
    float2 p = float2(d.x * c - d.y * s, d.x * s + d.y * c) + CENTER;
    if (uWarp > 0.01) {
        float phaseX = p.x * 0.09 + uAngle;
        float phaseY = p.y * 0.09 - uAngle;
        p += float2(sin(phaseY), cos(phaseX)) * uWarp;
    }
    float3 col = uTex.eval(p + 0.5).rgb;
    if (uDither > 0.0001) {
        col += (hash(fragCoord) - 0.5) * uDither * 2.0;
    }
    col = clamp(col, 0.0, 1.0);
    float a = clamp(uOpacity, 0.0, 1.0);
    return half4(half3(col * a), half(a));
}
"""

@Composable
fun EchoAmbientBackdrop(
    engine: EchoShaderEngine?,
    palette: AmbientPaletteBridge,
    shaderSettings: ShaderSettings?,
    coverLuminance: Float,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
) {
    val isInspection = LocalInspectionMode.current
    val prevShader = remember(isInspection) {
        if (isInspection) null else runCatching { RuntimeShader(ALBUM_ART_AGSL_SHADER) }.getOrNull()
    }
    val currShader = remember(isInspection) {
        if (isInspection) null else runCatching { RuntimeShader(ALBUM_ART_AGSL_SHADER) }.getOrNull()
    }

    val transitionMs = (shaderSettings?.transitionDurationMs?.toInt() ?: 800).coerceIn(200, 2500)
    val targetPrimaryColor = remember(palette.primaryH, palette.primaryS, palette.primaryL) {
        hslToColor(palette.primaryH, palette.primaryS, palette.primaryL)
    }
    val targetSecondaryColor = remember(palette.secondaryH, palette.secondaryS, palette.secondaryL) {
        hslToColor(palette.secondaryH, palette.secondaryS, palette.secondaryL)
    }
    val primaryColor by animateColorAsState(
        targetValue = targetPrimaryColor,
        animationSpec = tween(durationMillis = transitionMs, easing = FastOutSlowInEasing),
        label = "ambientPrimaryColor",
    )
    val secondaryColor by animateColorAsState(
        targetValue = targetSecondaryColor,
        animationSpec = tween(durationMillis = transitionMs, easing = FastOutSlowInEasing),
        label = "ambientSecondaryColor",
    )

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val w = size.width.coerceAtLeast(1f)
        val h = size.height.coerceAtLeast(1f)

        val angleDeg = engine?.ambientAngleDeg ?: 0f
        val angleRad = (angleDeg * (PI / 180.0)).toFloat()
        val beatPulse = engine?.beatPulse ?: 0f
        val fadeProgress = (engine?.fadeAnimatable?.value ?: 1f).coerceIn(0f, 1f)
        val prevTex = engine?.previousTexture
        val currTex = engine?.currentTexture

        val shaderOpacity = (shaderSettings?.opacity ?: 0.90f).coerceIn(0.05f, 1.0f)
        val warpAmp = (shaderSettings?.warpIntensity ?: 0.70f).coerceIn(0f, 1f) * 6.5f
        val dither = (shaderSettings?.dithering ?: 0f).coerceIn(0f, 0.03f)
        val pulseMult = computePulseScaleMult(
            audioReactive = shaderSettings?.audioReactive ?: true,
            beatPulse = beatPulse,
            scaleBoostPct = shaderSettings?.scaleBoostPct ?: 2.0f,
        )
        val dimAlpha = computeDimAlpha(
            dimBrightArtwork = shaderSettings?.dimBrightArtwork ?: false,
            coverLuminance = coverLuminance,
            dimStrength = shaderSettings?.dimStrength ?: 0.30f,
        )

        // 1. Expanded palette gradient rotating with ambient_angle_deg
        if (isExpanded) {
            val halfDiag = hypot(w, h) * 0.5f
            val cx = w * 0.5f
            val cy = h * 0.5f
            val dx = sin(angleRad) * halfDiag
            val dy = -cos(angleRad) * halfDiag
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(primaryColor, secondaryColor),
                    start = Offset(cx - dx, cy - dy),
                    end = Offset(cx + dx, cy + dy),
                ),
            )
        }

        // 2 & 3. Previous and current shader layers (or @Preview fallback)
        if (prevShader != null && currShader != null) {
            if (prevTex != null) {
                val prevAlpha = if (currTex != null) shaderOpacity * (1f - fadeProgress) else shaderOpacity
                if (prevAlpha > 0.005f) {
                    prevShader.setInputShader("uTex", prevTex.shader)
                    prevShader.setFloatUniform("uRes", w, h)
                    prevShader.setFloatUniform("uAngle", angleRad)
                    prevShader.setFloatUniform("uPulseMult", pulseMult)
                    prevShader.setFloatUniform("uWarp", warpAmp)
                    prevShader.setFloatUniform("uDither", dither)
                    prevShader.setFloatUniform("uOpacity", prevAlpha)
                    drawRect(brush = ShaderBrush(prevShader))
                }
            }
            if (currTex != null) {
                currShader.setInputShader("uTex", currTex.shader)
                currShader.setFloatUniform("uRes", w, h)
                currShader.setFloatUniform("uAngle", angleRad)
                currShader.setFloatUniform("uPulseMult", pulseMult)
                currShader.setFloatUniform("uWarp", warpAmp)
                currShader.setFloatUniform("uDither", dither)
                currShader.setFloatUniform("uOpacity", shaderOpacity * fadeProgress)
                drawRect(brush = ShaderBrush(currShader))
            }
        } else {
            val side = max(w, h) * 1.08f * pulseMult
            val sideInt = side.roundToInt().coerceAtLeast(1)
            val left = ((w - side) * 0.5f).roundToInt()
            val top = ((h - side) * 0.5f).roundToInt()
            val prevBmp = prevTex?.bitmap
            val currBmp = currTex?.bitmap
            if (prevBmp != null && fadeProgress < 0.995f) {
                val prevAlpha = if (currBmp != null) shaderOpacity * (1f - fadeProgress) else shaderOpacity
                withTransform({
                    rotate(degrees = angleDeg, pivot = Offset(w * 0.5f, h * 0.5f))
                }) {
                    drawImage(
                        image = prevBmp.asImageBitmap(),
                        dstOffset = IntOffset(left, top),
                        dstSize = IntSize(sideInt, sideInt),
                        alpha = prevAlpha,
                        filterQuality = FilterQuality.Low,
                    )
                }
            }
            if (currBmp != null) {
                withTransform({
                    rotate(degrees = angleDeg, pivot = Offset(w * 0.5f, h * 0.5f))
                }) {
                    drawImage(
                        image = currBmp.asImageBitmap(),
                        dstOffset = IntOffset(left, top),
                        dstSize = IntSize(sideInt, sideInt),
                        alpha = shaderOpacity * fadeProgress,
                        filterQuality = FilterQuality.Low,
                    )
                }
            } else if (!isExpanded && prevBmp == null) {
                drawRect(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            primaryColor.copy(alpha = shaderOpacity),
                            secondaryColor.copy(alpha = (shaderOpacity * 0.85f)),
                            Color(0xFF161124),
                        ),
                        center = Offset(w * 0.45f, h * 0.40f),
                        radius = max(w, h) * 0.85f,
                    ),
                )
            }
        }

        // 4. Dim overlay for bright covers
        if (dimAlpha > 0.01f) {
            drawRect(color = Color.Black.copy(alpha = dimAlpha))
        }
    }
}
