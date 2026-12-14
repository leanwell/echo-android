package com.leanwell.echo.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.leanwell.echo.ui.theme.EchoColors
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquid
import java.util.Locale

enum class GlassTarget(val label: String) {
    Navbar("Navbar"),
    NavIndicator("Indicator"),
    Rectangle91("Rect 91"),
    Popup("Popups"),
    OtherModal("Modals"),
    ButtonBg("Button BG"),
}

@Immutable
data class GlassParams(
    val frostDp: Float,
    val refraction: Float,
    val curve: Float,
    val edge: Float,
    val dispersion: Float,
    val saturation: Float,
    val contrast: Float,
    val tintAlpha: Float,
) {
    fun toCopyableSummary(): String = String.format(
        Locale.US,
        "frostDp=%.1f, refraction=%.2f, curve=%.2f, edge=%.2f, dispersion=%.2f, saturation=%.2f, contrast=%.2f, tintAlpha=%.2f",
        frostDp,
        refraction,
        curve,
        edge,
        dispersion,
        saturation,
        contrast,
        tintAlpha,
    )
}

@Immutable
data class EchoGlassConfigs(
    val navbar: GlassParams = DefaultNavbar,
    val navIndicator: GlassParams = DefaultNavIndicator,
    val rectangle91: GlassParams = DefaultRectangle91,
    val popup: GlassParams = DefaultPopup,
    val otherModal: GlassParams = DefaultOtherModal,
    val buttonBg: GlassParams = DefaultButtonBg,
) {
    fun forTarget(target: GlassTarget): GlassParams = when (target) {
        GlassTarget.Navbar -> navbar
        GlassTarget.NavIndicator -> navIndicator
        GlassTarget.Rectangle91 -> rectangle91
        GlassTarget.Popup -> popup
        GlassTarget.OtherModal -> otherModal
        GlassTarget.ButtonBg -> buttonBg
    }

    fun updateTarget(target: GlassTarget, params: GlassParams): EchoGlassConfigs = when (target) {
        GlassTarget.Navbar -> copy(navbar = params)
        GlassTarget.NavIndicator -> copy(navIndicator = params)
        GlassTarget.Rectangle91 -> copy(rectangle91 = params)
        GlassTarget.Popup -> copy(popup = params)
        GlassTarget.OtherModal -> copy(otherModal = params)
        GlassTarget.ButtonBg -> copy(buttonBg = params)
    }

    fun resetTarget(target: GlassTarget): EchoGlassConfigs = when (target) {
        GlassTarget.Navbar -> copy(navbar = DefaultNavbar)
        GlassTarget.NavIndicator -> copy(navIndicator = DefaultNavIndicator)
        GlassTarget.Rectangle91 -> copy(rectangle91 = DefaultRectangle91)
        GlassTarget.Popup -> copy(popup = DefaultPopup)
        GlassTarget.OtherModal -> copy(otherModal = DefaultOtherModal)
        GlassTarget.ButtonBg -> copy(buttonBg = DefaultButtonBg)
    }

    companion object {
        val DefaultNavbar = GlassParams(
            frostDp = 1.5f,
            refraction = 0.70f,
            curve = 0.47f,
            edge = 0.06f,
            dispersion = 0.10f,
            saturation = 1.15f,
            contrast = 1.00f,
            tintAlpha = 0.05f,
        )
        val DefaultNavIndicator = GlassParams(
            frostDp = 1.6f,
            refraction = 0.54f,
            curve = 0.57f,
            edge = 0.03f,
            dispersion = 0.27f,
            saturation = 1.15f,
            contrast = 1.00f,
            tintAlpha = 0.05f,
        )
        val DefaultRectangle91 = GlassParams(
            frostDp = 1.6f,
            refraction = 0.50f,
            curve = 0.47f,
            edge = 0.10f,
            dispersion = 0.10f,
            saturation = 1.15f,
            contrast = 1.00f,
            tintAlpha = 0.00f,
        )
        val DefaultPopup = GlassParams(
            frostDp = 4.0f,
            refraction = 0.46f,
            curve = 0.32f,
            edge = 0.05f,
            dispersion = 0.27f,
            saturation = 0.54f,
            contrast = 0.49f,
            tintAlpha = 0.22f,
        )
        val DefaultOtherModal = GlassParams(
            frostDp = 11.7f,
            refraction = 0.36f,
            curve = 0.29f,
            edge = 0.01f,
            dispersion = 0.14f,
            saturation = 1.00f,
            contrast = 0.64f,
            tintAlpha = 0.04f,
        )
        val DefaultButtonBg = GlassParams(
            frostDp = 1.3f,
            refraction = 0.36f,
            curve = 0.29f,
            edge = 0.06f,
            dispersion = 0.18f,
            saturation = 1.00f,
            contrast = 1.00f,
            tintAlpha = 0.01f,
        )
    }
}

val LocalEchoGlassConfigs = compositionLocalOf { EchoGlassConfigs() }

object GlassDefaults {
    fun sheenBrush(): Brush = Brush.linearGradient(
        colors = listOf(EchoColors.GlassSheenStart, EchoColors.GlassSheenEnd),
        start = Offset.Zero,
        end = Offset(400f, 400f),
    )
}

/**
 * Applies Liquid 1.1.1 GPU glass effect using the calibrated [GlassTarget] parameters from
 * [LocalEchoGlassConfigs], falling back to [staticGlass] in Preview or when shaders are off.
 *
 * IMPORTANT: Never apply [echoLiquid] to a descendant of a `Modifier.liquefiable(state)` node
 * that shares the same [LiquidState].
 */
fun Modifier.echoLiquid(
    state: LiquidState,
    target: GlassTarget,
    shape: Shape = CircleShape,
    tintOverride: Color? = null,
    enabled: Boolean = true,
): Modifier = composed {
    val cfg = LocalEchoGlassConfigs.current.forTarget(target)
    val resolvedTint = tintOverride ?: Color.White.copy(alpha = cfg.tintAlpha)
    if (!enabled || LocalInspectionMode.current) {
        staticGlass(
            shape = shape,
            tint = if (resolvedTint.alpha <= 0.01f) Color(0x14FFFFFF) else resolvedTint,
        )
    } else {
        this.liquid(state) {
            this.shape = shape
            this.frost = cfg.frostDp.dp
            this.refraction = cfg.refraction
            this.curve = cfg.curve
            this.edge = cfg.edge
            this.tint = resolvedTint
            this.saturation = cfg.saturation
            this.dispersion = cfg.dispersion
            this.contrast = cfg.contrast
        }
    }
}

/**
 * Non-sampling static glass lookalike (fill + diagonal specular sheen + 1dp rim border)
 * for non-overlay elements inside `liquefiable` subtrees and @Preview inspection mode.
 */
fun Modifier.staticGlass(
    shape: Shape = CircleShape,
    tint: Color = EchoColors.GlassNavbarStart.copy(alpha = 0.22f),
    borderColor: Color = EchoColors.GlassBorder,
    borderWidth: Dp = 1.dp,
): Modifier = this
    .background(color = tint, shape = shape)
    .background(brush = GlassDefaults.sheenBrush(), shape = shape)
    .border(width = borderWidth, color = borderColor, shape = shape)
