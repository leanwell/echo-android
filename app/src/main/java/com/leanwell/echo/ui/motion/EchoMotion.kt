package com.leanwell.echo.ui.motion

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize

/**
 * Shared Material 3 Expressive & HydroChroma motion tokens across Echo.
 */
object EchoMotion {
    val SpatialFloatSpring = spring<Float>(
        dampingRatio = 0.78f,
        stiffness = 340f,
    )
    val BouncyFloatSpring = spring<Float>(
        dampingRatio = 0.62f,
        stiffness = 380f,
    )
    val SpatialDpSpring = spring<Dp>(
        dampingRatio = 0.78f,
        stiffness = 340f,
    )
    val SpatialIntOffsetSpring = spring<IntOffset>(
        dampingRatio = 0.80f,
        stiffness = 340f,
    )
    val SpatialIntSizeSpring = spring<IntSize>(
        dampingRatio = 0.78f,
        stiffness = 340f,
    )
    val PressSpring = spring<Float>(
        dampingRatio = 0.65f,
        stiffness = 550f,
    )
}

fun Modifier.echoPressScale(
    pressedScale: Float = 0.90f,
    onClick: () -> Unit,
): Modifier = composed {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) pressedScale else 1f,
        animationSpec = EchoMotion.PressSpring,
        label = "echoPressScale",
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clickable(
            interactionSource = interactionSource,
            indication = null,
            onClick = onClick,
        )
}
