package com.leanwell.echo.ui.components

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.model.AudioDevice
import com.leanwell.echo.model.AudioDeviceKind
import com.leanwell.echo.model.Track
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import io.github.fletchmckee.liquid.LiquidState

/**
 * Audio output picker matching Figma `Components -> Air Play Action Sheet` (`17:1455`).
 */
@Composable
fun AudioDeviceSheet(
    liquidState: LiquidState,
    track: Track,
    devices: List<AudioDevice>,
    shadersEnabled: Boolean,
    onSelectDevice: (AudioDevice) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val maxSheetHeight = (LocalConfiguration.current.screenHeightDp - 40).coerceAtLeast(180).dp
    val sheetShape = RoundedCornerShape(28.dp)
    val selectedDevice = devices.firstOrNull { it.isSelected } ?: devices.first()

    Box(
        modifier = modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .heightIn(max = maxSheetHeight)
                .verticalScroll(rememberScrollState())
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
        ) {
            Column(
                modifier = Modifier
                    .width(300.dp)
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.Popup,
                        shape = sheetShape,
                        enabled = shadersEnabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, sheetShape)
                    .padding(14.dp),
            ) {
                // Header: 50dp cover + Title/Artist + Soundwave bars
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EchoArtwork(
                        url = track.thumbnailUrl,
                        contentDescription = track.title,
                        fallbackRes = track.coverRes,
                        modifier = Modifier
                            .size(50.dp)
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            style = EchoTextStyles.SheetTitle,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = track.artist,
                            style = EchoTextStyles.SheetBody,
                            color = EchoColors.White.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    // Static soundwave motif matching Figma `Soundwave`
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        listOf(4, 7, 17, 15, 9, 3).forEach { h ->
                            Box(
                                modifier = Modifier
                                    .width(2.2.dp)
                                    .height(h.dp)
                                    .clip(RoundedCornerShape(1.dp))
                                    .background(EchoColors.SoundwaveBar),
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Device capsule rows (48dp height, r=100dp)
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    devices.forEach { device ->
                        val iconRes = when (device.kind) {
                            AudioDeviceKind.Headphones -> R.drawable.ic_device_headphones
                            AudioDeviceKind.Phone -> R.drawable.ic_device_phone
                            AudioDeviceKind.Laptop -> R.drawable.ic_device_laptop
                        }
                        if (device.isSelected) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(EchoColors.SheetSelectedOverlay)
                                    .clickable {
                                        onSelectDevice(device)
                                        openSystemMediaOutput(context)
                                    },
                            ) {
                                // Left bright pill portion matching Figma `Air Pods Max` highlight
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth(0.58f)
                                        .height(48.dp)
                                        .clip(
                                            RoundedCornerShape(
                                                topStart = 100.dp,
                                                bottomStart = 100.dp,
                                            ),
                                        )
                                        .background(EchoColors.White),
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            painter = painterResource(iconRes),
                                            contentDescription = null,
                                            tint = EchoColors.Black,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = device.name,
                                            style = EchoTextStyles.SheetButton,
                                            color = EchoColors.Black,
                                            maxLines = 1,
                                        )
                                    }
                                    Icon(
                                        painter = painterResource(R.drawable.ic_check),
                                        contentDescription = "Selected",
                                        tint = EchoColors.Black,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        } else {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(Color(0x28FFFFFF))
                                    .clickable {
                                        onSelectDevice(device)
                                        openSystemMediaOutput(context)
                                    }
                                    .padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    painter = painterResource(iconRes),
                                    contentDescription = null,
                                    tint = EchoColors.White,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = device.name,
                                    style = EchoTextStyles.SheetButton,
                                    color = EchoColors.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Active device chip below sheet (matching Figma `Frame 289`)
            Row(
                modifier = Modifier
                    .height(32.dp)
                    .echoLiquid(
                        state = liquidState,
                        target = GlassTarget.Popup,
                        shape = RoundedCornerShape(23.dp),
                        enabled = shadersEnabled,
                    )
                    .border(1.dp, EchoColors.GlassBorder, RoundedCornerShape(23.dp))
                    .clickable { openSystemMediaOutput(context) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_device_headphones),
                    contentDescription = null,
                    tint = EchoColors.White,
                    modifier = Modifier.size(13.dp),
                )
                Text(
                    text = selectedDevice.name,
                    style = EchoTextStyles.NavLabel.copy(fontSize = 11.sp),
                )
            }
        }
    }
}

private fun openSystemMediaOutput(context: Context) {
    val switcherIntent = Intent("com.android.systemui.action.LAUNCH_MEDIA_OUTPUT_DIALOG").apply {
        putExtra("package_name", context.packageName)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(switcherIntent) }.isSuccess) {
        return
    }
    val btIntent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    if (runCatching { context.startActivity(btIntent) }.isSuccess) {
        return
    }
    val soundIntent = Intent(Settings.ACTION_SOUND_SETTINGS).apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    runCatching { context.startActivity(soundIntent) }
}
