package com.leanwell.echo.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.leanwell.echo.R
import com.leanwell.echo.model.NavTab
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.LocalEchoGlassConfigs
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.motion.EchoMotion
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.liquid
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

private data class NavTabSpec(
    val tab: NavTab,
    val label: String,
    @param:DrawableRes val iconRes: Int,
    val iconSizeDp: Int,
)

private val navTabSpecs = listOf(
    NavTabSpec(NavTab.Home, "Home", R.drawable.ic_nav_home, 28),
    NavTabSpec(NavTab.Saved, "Library", R.drawable.ic_nav_library, 26),
    NavTabSpec(NavTab.Search, "Search", R.drawable.ic_search, 24),
    NavTabSpec(NavTab.Settings, "Settings", R.drawable.ic_nav_settings, 24),
)

private fun slotOffsetX(index: Int, scale: Float = 1f): Float = 4f + index * (70.25f * scale)

private fun slotForX(xDp: Float, scale: Float = 1f): Int =
    ((xDp - 4f) / (70.25f * scale)).toInt().coerceIn(0, 3)

/**
 * Floating clear-glass bottom navbar matching Figma `navbar-fix-mobile` (`23:2771`, `23:2852`, `23:2935`):
 * - Outer pill uses [GlassTarget.Navbar]; resting indicator uses [GlassTarget.NavIndicator]
 * - Uses Material 3 Expressive spring motion + HydroChroma velocity squash-and-stretch on a single
 *   unified indicator [Animatable] so drags never snap back or replay animations on release
 * - Collapsed pill (`collapsedToActiveOnly = true`, `23:2874`): 65x65dp circle with no inner indicator
 */
@Composable
fun EchoBottomNav(
    liquidState: LiquidState,
    currentTab: NavTab,
    collapsedToActiveOnly: Boolean,
    shadersEnabled: Boolean,
    onSelectTab: (NavTab) -> Unit,
    isLandscape: Boolean = false,
    showSettingsUpdateBadge: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val navShape = RoundedCornerShape(35.dp)
    val indicatorShape = RoundedCornerShape(27.5.dp)

    AnimatedContent(
        targetState = collapsedToActiveOnly,
        modifier = modifier,
        label = "bottomNavMorph",
        transitionSpec = {
            (fadeIn(tween(180)) + scaleIn(
                initialScale = 0.96f,
                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
            ))
                .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.96f))
                .using(
                    SizeTransform(clip = false) { _, _ ->
                        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 420f)
                    },
                )
        },
    ) { isCollapsed ->
        if (isCollapsed) {
            val active = navTabSpecs.first { it.tab == currentTab }
            Box(
                modifier = Modifier
                    .size(65.dp)
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.Navbar,
                        shape = CircleShape,
                        enabled = shadersEnabled,
                    )
                    .echoPressScale(0.92f) { onSelectTab(currentTab) },
                contentAlignment = Alignment.Center,
            ) {
                NavItemContent(
                    spec = active,
                    showBadge = showSettingsUpdateBadge && active.tab == NavTab.Settings,
                )
            }
        } else {
            ExpandedEchoBottomNav(
                liquidState = liquidState,
                currentTab = currentTab,
                navShape = navShape,
                indicatorShape = indicatorShape,
                shadersEnabled = shadersEnabled,
                isLandscape = isLandscape,
                showSettingsUpdateBadge = showSettingsUpdateBadge,
                onSelectTab = onSelectTab,
            )
        }
    }
}

@Composable
private fun ExpandedEchoBottomNav(
    liquidState: LiquidState,
    currentTab: NavTab,
    navShape: RoundedCornerShape,
    indicatorShape: RoundedCornerShape,
    shadersEnabled: Boolean,
    isLandscape: Boolean,
    showSettingsUpdateBadge: Boolean,
    onSelectTab: (NavTab) -> Unit,
) {
    val layoutMetrics = com.leanwell.echo.ui.util.rememberEchoLayoutMetrics()
    val navScale = when {
        isLandscape -> 1.25f
        layoutMetrics.isTablet -> 1.18f
        else -> 1f
    }
    val navWidthDp = 289f * navScale
    val indicatorWidthDp = 70f * navScale
    val selectedIndex = navTabSpecs.indexOfFirst { it.tab == currentTab }.coerceAtLeast(0)
    // 289dp pill (361.25dp in landscape) with 4dp side padding
    val pillOffsetXDp = remember { Animatable(slotOffsetX(selectedIndex, navScale)) }
    val navContentState = rememberLiquidState()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current.density
    val isInspection = LocalInspectionMode.current
    val currentOnSelectTab by rememberUpdatedState(onSelectTab)
    val currentSelectedIndex by rememberUpdatedState(selectedIndex)
    val navIndicatorCfg = LocalEchoGlassConfigs.current.forTarget(GlassTarget.NavIndicator)

    var isLensActive by remember { mutableStateOf(false) }
    var hoveredIndex by remember { mutableIntStateOf(selectedIndex) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val clickSlideSpec = remember {
        spring<Float>(
            dampingRatio = 0.96f,
            stiffness = 300f,
        )
    }
    val dragSettleSpec = remember {
        spring<Float>(
            dampingRatio = 0.95f,
            stiffness = 420f,
        )
    }

    LaunchedEffect(selectedIndex, navScale) {
        val target = slotOffsetX(selectedIndex, navScale)
        if (!isLensActive && abs(pillOffsetXDp.targetValue - target) > 0.5f) {
            pillOffsetXDp.animateTo(targetValue = target, animationSpec = clickSlideSpec)
        }
    }

    val lensProgress by animateFloatAsState(
        targetValue = if (isLensActive) 1f else 0f,
        animationSpec = spring(
            dampingRatio = 0.92f,
            stiffness = 420f,
        ),
        label = "navLensProgress",
    )
    val slideStretchX by animateFloatAsState(
        targetValue = if (!isLensActive && pillOffsetXDp.isRunning) 1.03f else 1f,
        animationSpec = spring(
            dampingRatio = 0.95f,
            stiffness = 400f,
        ),
        label = "navSlideStretchX",
    )
    val slideStretchY = 1f / sqrt(slideStretchX)
    val stretchX by animateFloatAsState(
        targetValue = if (isLensActive) (1f + (dragVelocity / 30f).coerceAtMost(0.06f)) else 1f,
        animationSpec = spring(
            dampingRatio = 0.92f,
            stiffness = 460f,
        ),
        label = "navStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    Box(
        modifier = Modifier
            .width(navWidthDp.dp)
            .height(65.dp)
            .pointerInput(density, navScale) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val downXDp = down.position.x / density
                    val downSlot = slotForX(downXDp, navScale)
                    var lastXDp = downXDp
                    var activatedLens = false
                    var completed = false

                    val holdJob = scope.launch {
                        delay(120L)
                        activatedLens = true
                        hoveredIndex = downSlot
                        isLensActive = true
                        pillOffsetXDp.animateTo(
                            targetValue = slotOffsetX(downSlot, navScale),
                            animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                        )
                    }

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (change == null) break
                            if (!change.pressed) {
                                if (!change.isConsumed) change.consume()
                                completed = true
                                break
                            }
                            val xDp = change.position.x / density
                            val dx = xDp - lastXDp
                            lastXDp = xDp

                            if (!activatedLens && abs(xDp - downXDp) > 6f) {
                                holdJob.cancel()
                                activatedLens = true
                                isLensActive = true
                            }

                            if (activatedLens) {
                                val maxOffset = (navWidthDp - indicatorWidthDp - 4f).coerceAtLeast(4f)
                                val targetX = (xDp - indicatorWidthDp / 2f).coerceIn(4f, maxOffset)
                                dragVelocity = (dragVelocity * 0.65f) + (abs(dx) * 0.35f)
                                scope.launch {
                                    pillOffsetXDp.snapTo(targetX)
                                }
                                val slot = slotForX(xDp, navScale)
                                if (slot != hoveredIndex) {
                                    hoveredIndex = slot
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            }

                            if (change.positionChanged()) {
                                change.consume()
                            }
                        }
                    } finally {
                        holdJob.cancel()
                        dragVelocity = 0f
                        isLensActive = false
                    }

                    val finalIndex = if (activatedLens) hoveredIndex else downSlot
                    if (completed) {
                        currentOnSelectTab(navTabSpecs[finalIndex].tab)
                        if (activatedLens) {
                            val target = slotOffsetX(finalIndex, navScale)
                            if (abs(pillOffsetXDp.value - target) > 0.25f) {
                                scope.launch {
                                    pillOffsetXDp.animateTo(
                                        targetValue = target,
                                        animationSpec = dragSettleSpec,
                                    )
                                }
                            }
                        }
                    } else {
                        val fallback = slotOffsetX(currentSelectedIndex, navScale)
                        scope.launch {
                            pillOffsetXDp.animateTo(
                                targetValue = fallback,
                                animationSpec = dragSettleSpec,
                            )
                        }
                    }
                }
            },
    ) {
        // LAYER 1: Source layer for navContentState (outer navbar glass + resting indicator + tab icons)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .liquefiable(navContentState),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.Navbar,
                        shape = navShape,
                        enabled = shadersEnabled,
                    ),
            )

            // Resting active pill indicator (70x55dp, r=27.5dp, vertical inset 5dp)
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (pillOffsetXDp.value * density).roundToInt(),
                            y = (5f * density).roundToInt(),
                        )
                    }
                    .width(indicatorWidthDp.dp)
                    .height(55.dp)
                    .graphicsLayer {
                        scaleX = slideStretchX
                        scaleY = slideStretchY
                        alpha = (1f - lensProgress).coerceIn(0f, 1f)
                    }
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.NavIndicator,
                        shape = indicatorShape,
                        enabled = shadersEnabled,
                    ),
            )

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                navTabSpecs.forEachIndexed { index, spec ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .graphicsLayer {
                                alpha = if (index == hoveredIndex) {
                                    (1f - 0.9f * lensProgress).coerceIn(0.1f, 1f)
                                } else {
                                    1f
                                }
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        NavItemContent(
                            spec = spec,
                            showBadge = showSettingsUpdateBadge && spec.tab == NavTab.Settings,
                        )
                    }
                }
            }
        }

        // LAYER 2: Sibling enlarged Liquid Glass pill over navContentState + enlarged hovered icon on top
        if (lensProgress > 0.01f) {
            val lensModifier = if (!shadersEnabled || isInspection) {
                Modifier.staticGlass(
                    shape = indicatorShape,
                    tint = Color.White.copy(alpha = navIndicatorCfg.tintAlpha),
                )
            } else {
                Modifier.liquid(navContentState) {
                    this.shape = indicatorShape
                    this.frost = navIndicatorCfg.frostDp.dp
                    this.refraction = navIndicatorCfg.refraction
                    this.curve = navIndicatorCfg.curve
                    this.edge = navIndicatorCfg.edge
                    this.dispersion = navIndicatorCfg.dispersion
                    this.saturation = navIndicatorCfg.saturation
                    this.contrast = navIndicatorCfg.contrast
                    this.tint = Color.White.copy(alpha = navIndicatorCfg.tintAlpha)
                }
            }

            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            x = (pillOffsetXDp.value * density).roundToInt(),
                            y = (5f * density).roundToInt(),
                        )
                    }
                    .width(indicatorWidthDp.dp)
                    .height(55.dp)
                    .graphicsLayer {
                        scaleX = (1f + 0.18f * lensProgress) * stretchX
                        scaleY = (1f + 0.22f * lensProgress) * stretchY
                        alpha = lensProgress
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(modifier = Modifier.fillMaxSize().then(lensModifier))
                Crossfade(
                    targetState = hoveredIndex,
                    animationSpec = tween(durationMillis = 110),
                    label = "navLensIcon",
                ) { idx ->
                    val hoveredSpec = navTabSpecs[idx]
                    NavItemContent(
                        spec = hoveredSpec,
                        showBadge = showSettingsUpdateBadge && hoveredSpec.tab == NavTab.Settings,
                    )
                }
            }
        }
    }
}

@Composable
private fun NavItemContent(
    spec: NavTabSpec,
    showBadge: Boolean = false,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier.size(30.dp),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painter = painterResource(spec.iconRes),
                contentDescription = spec.label,
                tint = EchoColors.White,
                modifier = Modifier.size(spec.iconSizeDp.dp),
            )
            if (showBadge) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .offset(x = (-1).dp, y = 1.dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF9D7BFF))
                        .border(1.5.dp, Color(0xE6100D1A), CircleShape),
                )
            }
        }
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = spec.label,
            style = EchoTextStyles.NavLabel,
            maxLines = 1,
        )
    }
}
