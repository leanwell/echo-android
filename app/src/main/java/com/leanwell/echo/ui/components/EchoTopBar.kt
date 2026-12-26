package com.leanwell.echo.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.leanwell.echo.R
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.theme.EchoColors
import io.github.fletchmckee.liquid.LiquidState

/**
 * Top app bar matching Figma `top appbar`:
 * - Dashboard variant: Echo wordmark logo (100x18) on left, search icon (24x24) on right.
 * - Detail variant (`showBack = true`): 40dp glass back circle on left, 40dp glass search circle on right.
 */
@Composable
fun EchoTopBar(
    liquidState: LiquidState,
    showBack: Boolean,
    shadersEnabled: Boolean,
    onBackClick: () -> Unit,
    onSearchClick: () -> Unit,
    profileDisplayName: String = "Echo Listener",
    profileAvatarColorIndex: Int = 0,
    onProfileClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val paddingHorizontal = if (showBack) 17.dp else 23.dp
    val topPadding = if (showBack) 16.dp else 14.dp
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = paddingHorizontal, end = paddingHorizontal, top = topPadding),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (showBack) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.ButtonBg,
                        shape = CircleShape,
                        enabled = shadersEnabled,
                    )
                    .echoPressScale(0.90f, onClick = onBackClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_left),
                    contentDescription = "Back",
                    tint = EchoColors.White,
                    modifier = Modifier.size(26.dp),
                )
            }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.ButtonBg,
                        shape = CircleShape,
                        enabled = shadersEnabled,
                    )
                    .echoPressScale(0.90f, onClick = onSearchClick),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = "Search",
                    tint = EchoColors.White,
                    modifier = Modifier.size(22.dp),
                )
            }
        } else {
            Image(
                painter = painterResource(R.drawable.ic_echo_logo),
                contentDescription = "Echo",
                contentScale = ContentScale.Fit,
                colorFilter = ColorFilter.tint(EchoColors.White),
                modifier = Modifier
                    .width(100.dp)
                    .height(18.dp),
            )
            if (onProfileClick != null) {
                ProfileAvatarCircle(
                    displayName = profileDisplayName,
                    colorIndex = profileAvatarColorIndex,
                    sizeDp = 34,
                    onClick = onProfileClick,
                )
            }
        }
    }
}
