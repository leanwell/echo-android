package com.leanwell.echo.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.LocalEchoGlassConfigs
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.theme.EchoColors
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * iOS 27 / Figma `43:2006` draggable toggle switch with Liquid Glass lens physics on drag/hold,
 * mirroring the sibling `liquefiable` + `liquid` architecture of `EchoBottomNav`.
 */
@Composable
fun EchoLiquidToggle(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    shadersEnabled: Boolean = true,
    activeColor: Color = Color(0xFF34C759),
    inactiveColor: Color = Color(0xFF39393D),
) {
    val trackW = 54.dp
    val trackH = 32.dp
    val idleThumbW = 30.dp
    val idleThumbH = 24.dp
    val lensThumbW = 38.dp
    val lensThumbH = 30.dp
    val padDp = 4f

    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isInspection = LocalInspectionMode.current
    val trackState = rememberLiquidState()
    val navIndicatorCfg = LocalEchoGlassConfigs.current.forTarget(GlassTarget.NavIndicator)
    val currentChecked by rememberUpdatedState(checked)
    val currentOnChange by rememberUpdatedState(onCheckedChange)

    val fraction = remember { Animatable(if (checked) 1f else 0f) }
    var isLensActive by remember { mutableStateOf(false) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(checked) {
        if (!isLensActive) {
            fraction.animateTo(
                targetValue = if (checked) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
            )
        }
    }

    val lensProgress by animateFloatAsState(
        targetValue = if (isLensActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 440f),
        label = "toggleLensProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isLensActive) (1f + (dragVelocity / 22f).coerceAtMost(0.10f)) else 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 460f),
        label = "toggleStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    val maxTravelDp = (trackW.value - idleThumbW.value - padDp * 2f).coerceAtLeast(1f)
    val trackShape = RoundedCornerShape(trackH / 2f)
    val idleShape = RoundedCornerShape(idleThumbH / 2f)
    val lensShape = RoundedCornerShape(lensThumbH / 2f)
    val trackColor = lerp(inactiveColor, activeColor, fraction.value.coerceIn(0f, 1f))

    Box(
        modifier = modifier
            .width(trackW)
            .height(trackH)
            .graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .pointerInput(enabled, density) {
                if (!enabled) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downX = down.position.x / density
                    var lastX = downX
                    var dragged = false
                    var lastHalf = currentChecked
                    isLensActive = true

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                if (!change.isConsumed) change.consume()
                                break
                            }
                            val x = change.position.x / density
                            val dx = x - lastX
                            lastX = x
                            if (abs(x - downX) > 4f) dragged = true
                            if (dragged) {
                                val nextFrac = ((x - padDp - idleThumbW.value / 2f) / maxTravelDp)
                                    .coerceIn(0f, 1f)
                                dragVelocity = (dragVelocity * 0.6f) + (abs(dx) * 0.4f)
                                scope.launch { fraction.snapTo(nextFrac) }
                                val overHalf = nextFrac >= 0.5f
                                if (overHalf != lastHalf) {
                                    lastHalf = overHalf
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }
                            if (change.positionChanged()) change.consume()
                        }
                    } finally {
                        isLensActive = false
                        dragVelocity = 0f
                    }

                    val targetBool = if (dragged) fraction.value >= 0.5f else !currentChecked
                    if (targetBool != currentChecked) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnChange(targetBool)
                    }
                    scope.launch {
                        fraction.animateTo(
                            targetValue = if (targetBool) 1f else 0f,
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
                        )
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Layer 1: Track source for Liquid Glass refraction
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquefiable(trackState),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(trackShape)
                    .background(trackColor),
            )
            // Resting solid white capsule thumb
            val idleOffsetX = ((padDp + fraction.value * maxTravelDp) * density).roundToInt()
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(idleOffsetX, 0) }
                    .width(idleThumbW)
                    .height(idleThumbH)
                    .graphicsLayer {
                        alpha = (1f - lensProgress).coerceIn(0f, 1f)
                    }
                    .shadow(2.dp, idleShape, clip = false)
                    .clip(idleShape)
                    .background(Color.White),
            )
        }

        // Layer 2: Sibling enlarged Liquid Glass lens thumb while pressed/dragging
        if (lensProgress > 0.01f) {
            val centerX = padDp + fraction.value * maxTravelDp + idleThumbW.value / 2f
            val lensOffsetX = ((centerX - lensThumbW.value / 2f) * density).roundToInt()
            val lensMod = if (!shadersEnabled || isInspection) {
                Modifier.staticGlass(
                    shape = lensShape,
                    tint = Color.White.copy(alpha = 0.22f),
                    borderColor = Color.White.copy(alpha = 0.60f),
                )
            } else {
                Modifier
                    .liquid(trackState) {
                        this.shape = lensShape
                        this.frost = (navIndicatorCfg.frostDp * 0.45f).coerceAtLeast(1f).dp
                        this.refraction = (navIndicatorCfg.refraction * 1.15f).coerceAtMost(0.45f)
                        this.curve = navIndicatorCfg.curve
                        this.edge = (navIndicatorCfg.edge * 1.25f).coerceAtMost(0.35f)
                        this.dispersion = navIndicatorCfg.dispersion
                        this.saturation = navIndicatorCfg.saturation
                        this.contrast = navIndicatorCfg.contrast
                        this.tint = Color.White.copy(alpha = 0.14f)
                    }
                    .border(0.9.dp, Color.White.copy(alpha = 0.58f), lensShape)
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(lensOffsetX, 0) }
                    .width(lensThumbW)
                    .height(lensThumbH)
                    .graphicsLayer {
                        scaleX = (0.85f + 0.20f * lensProgress) * stretchX
                        scaleY = (0.85f + 0.22f * lensProgress) * stretchY
                        alpha = lensProgress
                    }
                    .then(lensMod),
            )
        }
    }
}

/**
 * iOS 27 / Figma `43:2015` horizontal capsule slider with solid white pill thumb when idle
 * and enlarged refracting Liquid Glass lens thumb when pressed/dragging.
 */
@Composable
fun EchoLiquidSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    valueRange: ClosedFloatingPointRange<Float> = 0f..1f,
    activeColor: Color = EchoColors.EchoAccent,
    inactiveColor: Color = Color(0xFF3A3A3C),
    shadersEnabled: Boolean = true,
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clampedFraction = ((value - valueRange.start) / span).coerceIn(0f, 1f)

    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val isInspection = LocalInspectionMode.current
    val trackState = rememberLiquidState()
    val navIndicatorCfg = LocalEchoGlassConfigs.current.forTarget(GlassTarget.NavIndicator)
    val currentOnChange by rememberUpdatedState(onValueChange)
    val currentRange by rememberUpdatedState(valueRange)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(clampedFraction) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val rawFraction = if (isDragging) dragFraction else clampedFraction
    val displayedFraction by animateFloatAsState(
        targetValue = rawFraction,
        animationSpec = spring(dampingRatio = 0.86f, stiffness = 540f),
        label = "sliderSmoothFraction",
    )
    val lensProgress by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = 440f),
        label = "sliderLensProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isDragging) (1f + (dragVelocity / 20f).coerceAtMost(0.14f)) else 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 460f),
        label = "sliderStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    val trackH = 5.dp
    val idleThumbW = 32.dp
    val idleThumbH = 20.dp
    val lensThumbW = 40.dp
    val lensThumbH = 26.dp
    val trackShape = RoundedCornerShape(trackH / 2f)
    val idleShape = RoundedCornerShape(idleThumbH / 2f)
    val lensShape = RoundedCornerShape(lensThumbH / 2f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(34.dp)
            .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    var lastX = down.position.x
                    val initFrac = (down.position.x / w).coerceIn(0f, 1f)
                    dragFraction = initFrac
                    dragVelocity = 0f
                    isDragging = true
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnChange(
                        currentRange.start + initFrac * (currentRange.endInclusive - currentRange.start),
                    )
                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null || !change.pressed) {
                                if (change != null && !change.isConsumed) change.consume()
                                break
                            }
                            val dx = (change.position.x - lastX) / density
                            lastX = change.position.x
                            dragVelocity = (dragVelocity * 0.65f) + (abs(dx) * 0.35f)
                            val frac = (change.position.x / w).coerceIn(0f, 1f)
                            dragFraction = frac
                            currentOnChange(
                                currentRange.start + frac * (currentRange.endInclusive - currentRange.start),
                            )
                            if (change.positionChanged()) change.consume()
                        }
                    } finally {
                        isDragging = false
                        dragVelocity = 0f
                    }
                }
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        // Layer 1: Track source for Liquid Glass lens
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquefiable(trackState),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackH)
                    .clip(trackShape)
                    .background(inactiveColor),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(displayedFraction.coerceAtLeast(0.01f))
                        .fillMaxHeight()
                        .clip(trackShape)
                        .background(activeColor),
                )
            }
        }

        // Layer 2: Resting white pill thumb
        val idleWPx = idleThumbW.value * density
        val idleXPx = ((displayedFraction * trackWidthPx) - idleWPx / 2f)
            .coerceIn(0f, (trackWidthPx - idleWPx).coerceAtLeast(0f))
            .roundToInt()
        Box(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .offset { IntOffset(idleXPx, 0) }
                .width(idleThumbW)
                .height(idleThumbH)
                .graphicsLayer { alpha = (1f - lensProgress).coerceIn(0f, 1f) }
                .shadow(3.dp, idleShape, clip = false)
                .clip(idleShape)
                .background(Color.White),
        )

        // Layer 3: Enlarged refracting Liquid Glass pill thumb while dragging
        if (lensProgress > 0.01f) {
            val lensWPx = lensThumbW.value * density
            val lensXPx = ((displayedFraction * trackWidthPx) - lensWPx / 2f)
                .coerceIn(0f, (trackWidthPx - lensWPx).coerceAtLeast(0f))
                .roundToInt()
            val lensMod = if (!shadersEnabled || isInspection) {
                Modifier.staticGlass(
                    shape = lensShape,
                    tint = Color.White.copy(alpha = 0.22f),
                    borderColor = Color.White.copy(alpha = 0.62f),
                )
            } else {
                Modifier
                    .liquid(trackState) {
                        this.shape = lensShape
                        this.frost = (navIndicatorCfg.frostDp * 0.4f).coerceAtLeast(1f).dp
                        this.refraction = (navIndicatorCfg.refraction * 1.2f).coerceAtMost(0.45f)
                        this.curve = navIndicatorCfg.curve
                        this.edge = (navIndicatorCfg.edge * 1.3f).coerceAtMost(0.35f)
                        this.dispersion = navIndicatorCfg.dispersion
                        this.saturation = navIndicatorCfg.saturation
                        this.contrast = navIndicatorCfg.contrast
                        this.tint = Color.White.copy(alpha = 0.14f)
                    }
                    .border(0.9.dp, Color.White.copy(alpha = 0.58f), lensShape)
            }

            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(lensXPx, 0) }
                    .width(lensThumbW)
                    .height(lensThumbH)
                    .graphicsLayer {
                        scaleX = (0.86f + 0.16f * lensProgress) * stretchX
                        scaleY = (0.86f + 0.18f * lensProgress) * stretchY
                        alpha = lensProgress
                    }
                    .then(lensMod),
            )
        }
    }
}

/**
 * Draggable Liquid Glass segmented control (tabs) mirroring `EchoBottomNav` sibling
 * `liquefiable` + `liquid` lens physics for Daily/Weekly/Monthly/Yearly and similar tab bars.
 */
@Composable
fun EchoLiquidSegmentedControl(
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    shadersEnabled: Boolean = true,
) {
    if (options.isEmpty()) return
    val count = options.size
    val safeSelected = selectedIndex.coerceIn(0, count - 1)
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val isInspection = LocalInspectionMode.current
    val segState = rememberLiquidState()
    val navIndicatorCfg = LocalEchoGlassConfigs.current.forTarget(GlassTarget.NavIndicator)
    val currentOnSelect by rememberUpdatedState(onSelect)

    var widthPx by remember { mutableIntStateOf(1) }
    var isLensActive by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableStateOf(safeSelected) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }
    val thumbSlot = remember { Animatable(safeSelected.toFloat()) }

    LaunchedEffect(safeSelected) {
        if (!isLensActive) {
            thumbSlot.animateTo(
                targetValue = safeSelected.toFloat(),
                animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
            )
        }
    }

    val lensProgress by animateFloatAsState(
        targetValue = if (isLensActive) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 440f),
        label = "segLensProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isLensActive) (1f + (dragVelocity / 24f).coerceAtMost(0.08f)) else 1f,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = 460f),
        label = "segStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    val outerShape = RoundedCornerShape(14.dp)
    val pillShape = RoundedCornerShape(11.dp)
    val padPx = 3f * density
    val innerWPx = (widthPx - padPx * 2f).coerceAtLeast(1f)
    val slotWPx = innerWPx / count

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(count, widthPx) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val totalW = size.width.toFloat().coerceAtLeast(1f)
                    val slotW = ((totalW - padPx * 2f).coerceAtLeast(1f)) / count
                    var lastX = down.position.x
                    var dragged = false
                    var lastSlot = ((down.position.x - padPx) / slotW).toInt().coerceIn(0, count - 1)
                    hoveredIndex = lastSlot
                    isLensActive = true

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                if (!change.isConsumed) change.consume()
                                break
                            }
                            val x = change.position.x
                            val dx = (x - lastX) / density
                            lastX = x
                            if (abs(x - down.position.x) > 5f) dragged = true
                            val clampedFrac = ((x - padPx - slotW / 2f) / slotW)
                                .coerceIn(0f, (count - 1).toFloat())
                            if (dragged) {
                                dragVelocity = (dragVelocity * 0.6f) + (abs(dx) * 0.4f)
                                scope.launch { thumbSlot.snapTo(clampedFrac) }
                            }
                            val slot = ((x - padPx) / slotW).toInt().coerceIn(0, count - 1)
                            if (slot != lastSlot) {
                                lastSlot = slot
                                hoveredIndex = slot
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            if (change.positionChanged()) change.consume()
                        }
                    } finally {
                        isLensActive = false
                        dragVelocity = 0f
                    }

                    val targetIdx = hoveredIndex.coerceIn(0, count - 1)
                    currentOnSelect(targetIdx)
                    scope.launch {
                        thumbSlot.animateTo(
                            targetValue = targetIdx.toFloat(),
                            animationSpec = spring(dampingRatio = 0.88f, stiffness = 420f),
                        )
                    }
                }
            },
    ) {
        // Layer 1: Track + resting pill + labels source for Liquid Glass
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquefiable(segState),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clip(outerShape)
                    .background(Color(0xFF2C2B31)),
            )
            val restXPx = (padPx + thumbSlot.value * slotWPx).roundToInt()
            val pillWDp = (slotWPx / density).dp
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(restXPx, 0) }
                    .width(pillWDp)
                    .height(32.dp)
                    .graphicsLayer { alpha = (1f - lensProgress * 0.65f).coerceIn(0.35f, 1f) }
                    .clip(pillShape)
                    .background(Color(0xFF4A4A52)),
            )
            androidx.compose.foundation.layout.Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 3.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                options.forEachIndexed { idx, label ->
                    val isSelected = idx == (if (isLensActive) hoveredIndex else safeSelected)
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .graphicsLayer {
                                alpha = if (idx == hoveredIndex) {
                                    (1f - 0.9f * lensProgress).coerceIn(0.1f, 1f)
                                } else {
                                    1f
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Text(
                            text = label,
                            fontFamily = com.leanwell.echo.ui.theme.InterFontFamily,
                            fontWeight = if (isSelected) androidx.compose.ui.text.font.FontWeight.SemiBold else androidx.compose.ui.text.font.FontWeight.Normal,
                            fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
                            color = if (isSelected) EchoColors.White else EchoColors.TextSecondary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }

        // Layer 2: Sibling enlarged Liquid Glass lens over hovered tab while dragging + crisp text on top
        if (lensProgress > 0.01f) {
            val lensXPx = (padPx + thumbSlot.value * slotWPx).roundToInt()
            val lensWDp = (slotWPx / density).dp
            val lensMod = if (!shadersEnabled || isInspection) {
                Modifier.staticGlass(
                    shape = pillShape,
                    tint = Color.White.copy(alpha = 0.22f),
                    borderColor = Color.White.copy(alpha = 0.55f),
                )
            } else {
                Modifier
                    .liquid(segState) {
                        this.shape = pillShape
                        this.frost = (navIndicatorCfg.frostDp * 0.45f).coerceAtLeast(1f).dp
                        this.refraction = (navIndicatorCfg.refraction * 1.15f).coerceAtMost(0.45f)
                        this.curve = navIndicatorCfg.curve
                        this.edge = (navIndicatorCfg.edge * 1.25f).coerceAtMost(0.35f)
                        this.dispersion = navIndicatorCfg.dispersion
                        this.saturation = navIndicatorCfg.saturation
                        this.contrast = navIndicatorCfg.contrast
                        this.tint = Color.White.copy(alpha = 0.14f)
                    }
                    .border(0.85.dp, Color.White.copy(alpha = 0.52f), pillShape)
            }
            Box(
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .offset { IntOffset(lensXPx, 0) }
                    .width(lensWDp)
                    .height(34.dp)
                    .graphicsLayer {
                        scaleX = (1f + 0.08f * lensProgress) * stretchX
                        scaleY = (1f + 0.12f * lensProgress) * stretchY
                        alpha = lensProgress
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.fillMaxSize().then(lensMod))
                androidx.compose.animation.Crossfade(
                    targetState = hoveredIndex.coerceIn(0, count - 1),
                    animationSpec = androidx.compose.animation.core.tween(durationMillis = 100),
                    label = "segLensText",
                ) { idx ->
                    androidx.compose.material3.Text(
                        text = options[idx],
                        fontFamily = com.leanwell.echo.ui.theme.InterFontFamily,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        fontSize = androidx.compose.ui.unit.TextUnit(13f, androidx.compose.ui.unit.TextUnitType.Sp),
                        color = EchoColors.White,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
