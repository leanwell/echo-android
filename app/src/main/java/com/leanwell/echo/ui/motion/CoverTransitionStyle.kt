package com.leanwell.echo.ui.motion

import android.content.Context
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith

enum class CoverTransitionStyle(
    val key: String,
    val label: String,
) {
    CARD_SWAP("card_swap", "Card Swap"),
    STACK_DEPTH("stack_depth", "Depth Stack"),
    ZOOM_FADE("zoom_fade", "Zoom Fade"),
    SLIDE("slide", "Slide"),
    CROSSFADE("crossfade", "Crossfade"),
    ;

    companion object {
        fun fromKey(
            key: String?,
            default: CoverTransitionStyle = CARD_SWAP,
        ): CoverTransitionStyle = entries.firstOrNull { it.key == key } ?: default
    }
}

object CoverTransitionPrefs {
    private const val PREFS_NAME = "echo_ui_prefs"
    private const val KEY_PORTRAIT = "cover_transition_portrait"
    private const val KEY_FULL_BLEED = "cover_transition_full_bleed"
    private const val KEY_LANDSCAPE = "cover_transition_landscape"

    fun loadPortrait(context: Context): CoverTransitionStyle {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_PORTRAIT, null)
        return CoverTransitionStyle.fromKey(raw, CoverTransitionStyle.CARD_SWAP)
    }

    fun savePortrait(context: Context, style: CoverTransitionStyle) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_PORTRAIT, style.key)
            .apply()
    }

    fun loadFullBleed(context: Context): CoverTransitionStyle {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_FULL_BLEED, null)
        return CoverTransitionStyle.fromKey(raw, CoverTransitionStyle.CROSSFADE)
    }

    fun saveFullBleed(context: Context, style: CoverTransitionStyle) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_FULL_BLEED, style.key)
            .apply()
    }

    fun loadLandscape(context: Context): CoverTransitionStyle {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_LANDSCAPE, null)
        return CoverTransitionStyle.fromKey(raw, CoverTransitionStyle.SLIDE)
    }

    fun saveLandscape(context: Context, style: CoverTransitionStyle) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_LANDSCAPE, style.key)
            .apply()
    }
}

fun coverTransitionSpec(
    style: CoverTransitionStyle,
    direction: Int,
): ContentTransform {
    val dir = if (direction >= 0) 1 else -1
    val transform = when (style) {
        CoverTransitionStyle.CARD_SWAP -> {
            (slideInHorizontally(tween(340, easing = FastOutSlowInEasing)) { (dir * it) / 3 } +
                scaleIn(
                    initialScale = 0.90f,
                    animationSpec = tween(340, easing = FastOutSlowInEasing),
                ) +
                fadeIn(tween(260, easing = FastOutSlowInEasing)))
                .togetherWith(
                    slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { (-dir * it) / 3 } +
                        scaleOut(
                            targetScale = 0.88f,
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                        ) +
                        fadeOut(tween(220, easing = FastOutSlowInEasing)),
                )
        }

        CoverTransitionStyle.STACK_DEPTH -> {
            (scaleIn(
                initialScale = 0.84f,
                animationSpec = tween(320, easing = FastOutSlowInEasing),
            ) + fadeIn(tween(260, easing = FastOutSlowInEasing)))
                .togetherWith(
                    slideOutHorizontally(tween(280, easing = FastOutSlowInEasing)) { (-dir * it) / 2 } +
                        fadeOut(tween(240, easing = FastOutSlowInEasing)),
                )
        }

        CoverTransitionStyle.ZOOM_FADE -> {
            (scaleIn(
                initialScale = 0.92f,
                animationSpec = tween(320, easing = FastOutSlowInEasing),
            ) + fadeIn(tween(260, easing = FastOutSlowInEasing)))
                .togetherWith(
                    scaleOut(
                        targetScale = 1.04f,
                        animationSpec = tween(240, easing = FastOutSlowInEasing),
                    ) + fadeOut(tween(220, easing = FastOutSlowInEasing)),
                )
        }

        CoverTransitionStyle.SLIDE -> {
            (slideInHorizontally(tween(320, easing = FastOutSlowInEasing)) { (dir * it) / 2 } +
                fadeIn(tween(260, easing = FastOutSlowInEasing)))
                .togetherWith(
                    slideOutHorizontally(tween(260, easing = FastOutSlowInEasing)) { (-dir * it) / 2 } +
                        fadeOut(tween(220, easing = FastOutSlowInEasing)),
                )
        }

        CoverTransitionStyle.CROSSFADE -> {
            fadeIn(tween(300, easing = FastOutSlowInEasing))
                .togetherWith(fadeOut(tween(260, easing = FastOutSlowInEasing)))
        }
    }
    return ContentTransform(
        targetContentEnter = transform.targetContentEnter,
        initialContentExit = transform.initialContentExit,
        sizeTransform = SizeTransform(clip = false),
    )
}
