package com.leanwell.echo.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.util.rememberEchoLayoutMetrics
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Apple-native draggable bottom sheet with slide-up enter animation, centered pill helper handle,
 * drag-UP to expand height when content overflows, and drag-DOWN to collapse or dismiss.
 */
@Composable
fun EchoDraggableBottomSheet(
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    scrimAlpha: Float = 0.58f,
    backgroundColor: Color = Color(0xFF1B1A1F),
    horizontalPaddingDp: Int = 20,
    content: @Composable ColumnScope.() -> Unit,
) {
    val metrics = rememberEchoLayoutMetrics()
    val density = LocalDensity.current
    val screenHeightDp = LocalConfiguration.current.screenHeightDp
    val scope = rememberCoroutineScope()

    val enterStartPx = with(density) { 420.dp.toPx() }
    val offsetY = remember { Animatable(enterStartPx) }
    val scrimAnim = remember { Animatable(0f) }
    var isExpanded by remember { mutableStateOf(false) }

    val maxHeightFraction by animateFloatAsState(
        targetValue = if (isExpanded) 0.94f else 0.78f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = 380f,
        ),
        label = "sheetHeightFrac",
    )

    val dismissThresholdPx = with(density) { 110.dp.toPx() }
    val expandThresholdPx = with(density) { 44.dp.toPx() }
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    LaunchedEffect(Unit) {
        launch {
            scrimAnim.animateTo(1f, spring(dampingRatio = 1f, stiffness = 360f))
        }
        offsetY.animateTo(
            targetValue = 0f,
            animationSpec = spring(dampingRatio = 0.88f, stiffness = 380f),
        )
    }

    val dragDimFactor = (1f - (offsetY.value.coerceAtLeast(0f) / (dismissThresholdPx * 2.5f))).coerceIn(0f, 1f)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = scrimAlpha * scrimAnim.value * dragDimFactor))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(if (metrics.isTablet) Modifier.widthIn(max = 520.dp) else Modifier)
                .heightIn(max = (screenHeightDp * maxHeightFraction).dp)
                .offset { IntOffset(0, offsetY.value.roundToInt().coerceAtLeast((-24 * density.density).roundToInt())) }
                .clip(sheetShape)
                .background(backgroundColor)
                .border(
                    width = 0.5.dp,
                    color = EchoColors.White.copy(alpha = 0.12f),
                    shape = sheetShape,
                )
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .navigationBarsPadding(),
        ) {
            // Draggable pill helper rectangle zone (drag UP to expand, drag DOWN to collapse/dismiss)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        val tracker = VelocityTracker()
                        detectVerticalDragGestures(
                            onDragStart = { tracker.resetTracking() },
                            onVerticalDrag = { change, dragAmount ->
                                change.consume()
                                tracker.addPosition(change.uptimeMillis, change.position)
                                val minDrag = if (isExpanded) -18f else -expandThresholdPx * 1.4f
                                val next = (offsetY.value + dragAmount).coerceAtLeast(minDrag)
                                scope.launch { offsetY.snapTo(next) }
                            },
                            onDragEnd = {
                                val velocityY = tracker.calculateVelocity().y
                                when {
                                    // Dragged UP → expand sheet
                                    !isExpanded && (offsetY.value < -expandThresholdPx || velocityY < -500f) -> {
                                        isExpanded = true
                                        scope.launch {
                                            offsetY.animateTo(
                                                0f,
                                                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f),
                                            )
                                        }
                                    }
                                    // Dragged DOWN while expanded → collapse back to default height
                                    isExpanded && (offsetY.value > expandThresholdPx * 1.4f || velocityY > 550f) -> {
                                        isExpanded = false
                                        scope.launch {
                                            offsetY.animateTo(
                                                0f,
                                                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f),
                                            )
                                        }
                                    }
                                    // Dragged DOWN while collapsed → dismiss
                                    !isExpanded && (offsetY.value > dismissThresholdPx || velocityY > 600f) -> {
                                        onDismiss()
                                    }
                                    else -> {
                                        scope.launch {
                                            offsetY.animateTo(
                                                0f,
                                                spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f),
                                            )
                                        }
                                    }
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    offsetY.animateTo(
                                        0f,
                                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f),
                                    )
                                }
                            },
                        )
                    }
                    .padding(top = 10.dp, bottom = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(if (isExpanded) 46.dp else 36.dp)
                        .height(5.dp)
                        .clip(RoundedCornerShape(2.5.dp))
                        .background(EchoColors.White.copy(alpha = if (isExpanded) 0.45f else 0.30f)),
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = horizontalPaddingDp.dp, end = horizontalPaddingDp.dp, bottom = 16.dp),
                content = content,
            )
        }
    }
}
