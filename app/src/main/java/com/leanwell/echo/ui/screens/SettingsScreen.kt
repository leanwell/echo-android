package com.leanwell.echo.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.leanwell.echo.R
import com.leanwell.echo.data.FakeData
import com.leanwell.echo.data.SettingsJsonCodec
import com.leanwell.echo.data.UpdateCheckState
import com.leanwell.echo.model.SettingsSection
import com.leanwell.echo.state.SleepTimerOption
import com.leanwell.echo.ui.glass.EchoGlassConfigs
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.motion.CoverTransitionStyle
import com.leanwell.echo.ui.motion.EchoMotion
import com.leanwell.echo.ui.screens.player.applyLyricsThemePreset
import com.leanwell.echo.ui.shader.colorToHueDeg
import com.leanwell.echo.ui.shader.hueDegToRgbaUInt
import com.leanwell.echo.ui.shader.rgbaUIntToColor
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.EchoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uniffi.echo_core.AppSettings
import uniffi.echo_core.EqPreset
import uniffi.echo_core.KaraokeDspFallback
import uniffi.echo_core.KaraokeMethod
import uniffi.echo_core.KaraokeRuntimeStatus
import uniffi.echo_core.LyricsAlign
import uniffi.echo_core.LyricsSource
import uniffi.echo_core.LyricsTheme
import uniffi.echo_core.TempStorageStats
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

private enum class EchoSettingsTab(val label: String) {
    General("General"),
    Look("Look"),
    Motion("Motion"),
    Audio("Audio"),
    Equalizer("EQ"),
    Karaoke("Karaoke"),
    Lyrics("Lyrics"),
}

/**
 * 7-tab Settings screen matching Echo Windows (`ECHO_ANDROID_PORT_SPEC.md` Section 9.4)
 * with a dedicated bottom About & Updates section and the hidden Liquid Glass Tuner
 * unlocked via tapping the Echo logo 7 times in About.
 */
@Composable
fun SettingsScreen(
    sections: List<SettingsSection>,
    expandedIds: Map<String, Boolean>,
    toggles: Map<String, Boolean>,
    onToggleExpand: (String) -> Unit,
    onToggleSetting: (String) -> Unit,
    glassConfigs: EchoGlassConfigs = EchoGlassConfigs(),
    glassTunerUnlocked: Boolean = false,
    onGlassTunerUnlockedChange: (Boolean) -> Unit = {},
    onGlassConfigsChange: (EchoGlassConfigs) -> Unit = {},
    onResetGlassTarget: (GlassTarget) -> Unit = {},
    onResetAllGlass: () -> Unit = {},
    onShowToast: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier,
    appSettings: AppSettings? = null,
    storageStats: TempStorageStats? = null,
    onUpdateAppSettings: ((AppSettings) -> Unit)? = null,
    onClearCache: (() -> Unit)? = null,
    audioLevel: Float = 0f,
    beatPulse: Float = 0f,
    onAudioTabVisibleChanged: ((Boolean) -> Unit)? = null,
    karaokeStatus: KaraokeRuntimeStatus = KaraokeRuntimeStatus.Off,
    isAiModelDownloaded: Boolean = false,
    onRefreshLyrics: (() -> Unit)? = null,
    onExportJson: ((String) -> Unit)? = null,
    onImportJson: ((String) -> Unit)? = null,
    onResetSettings: ((String) -> Unit)? = null,
    onDownloadAiModel: (() -> Unit)? = null,
    onDeleteAiModel: (() -> Unit)? = null,
    onClearStemCache: (() -> Unit)? = null,
    onQuitApp: (() -> Unit)? = null,
    sleepTimerOption: SleepTimerOption = SleepTimerOption.Off,
    sleepTimerRemainingMs: Long = 0L,
    onSelectSleepTimer: (SleepTimerOption) -> Unit = {},
    portraitCoverTransition: CoverTransitionStyle = CoverTransitionStyle.CARD_SWAP,
    fullBleedCoverTransition: CoverTransitionStyle = CoverTransitionStyle.CROSSFADE,
    landscapeCoverTransition: CoverTransitionStyle = CoverTransitionStyle.SLIDE,
    onPortraitCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
    onFullBleedCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
    onLandscapeCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
    currentVersionName: String = "0.1.2",
    updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    autoCheckUpdates: Boolean = true,
    hideUpdateNotifications: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null,
    onToggleAutoCheckUpdates: ((Boolean) -> Unit)? = null,
    onToggleHideUpdateNotifications: ((Boolean) -> Unit)? = null,
    onOpenReleaseUrl: ((String) -> Unit)? = null,
) {
    var tunerExpanded by remember { mutableStateOf(false) }
    var selectedTarget by remember { mutableStateOf(GlassTarget.Navbar) }
    var copiedNotice by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(EchoSettingsTab.General) }
    var logoTapCount by remember { mutableIntStateOf(0) }
    var lastLogoTapMs by remember { mutableLongStateOf(0L) }
    var logoTapTick by remember { mutableIntStateOf(0) }
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    val coroutineScope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val effectiveSettings = appSettings ?: remember { SettingsJsonCodec.defaultAppSettings() }
    val updateSettings: (AppSettings) -> Unit = { updated ->
        onUpdateAppSettings?.invoke(updated)
    }

    LaunchedEffect(copiedNotice) {
        if (copiedNotice) {
            delay(2000L)
            copiedNotice = false
        }
    }

    DisposableEffect(selectedTab) {
        onAudioTabVisibleChanged?.invoke(selectedTab == EchoSettingsTab.Audio)
        onDispose {
            onAudioTabVisibleChanged?.invoke(false)
        }
    }

    val params = glassConfigs.forTarget(selectedTarget)

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 56.dp),
    ) {
        // Liquid Glass Tuner easter egg (unlocked via 7 taps on the Echo logo in About)
        AnimatedVisibility(visible = glassTunerUnlocked) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .staticGlass(
                            shape = RoundedCornerShape(18.dp),
                            tint = Color(0x22141022),
                            borderColor = EchoColors.GlassBorder,
                        )
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { tunerExpanded = !tunerExpanded },
                            ),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Liquid Glass Tuner",
                            style = EchoTextStyles.SectionTitle.copy(fontSize = 14.sp),
                        )
                        Text(
                            text = if (tunerExpanded) "Hide" else "Show",
                            style = EchoTextStyles.SettingsItem,
                            color = EchoColors.TextSecondary,
                        )
                    }

                    AnimatedVisibility(visible = tunerExpanded) {
                        Column(modifier = Modifier.padding(top = 10.dp)) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                GlassTarget.entries.forEach { target ->
                                    val isSelected = target == selectedTarget
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(if (isSelected) EchoColors.EchoPurple else Color(0x22FFFFFF))
                                            .clickable { selectedTarget = target }
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                    ) {
                                        Text(
                                            text = target.label,
                                            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                                        )
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            GlassSliderRow(
                                label = "Frost (dp)",
                                valueText = String.format(Locale.US, "%.1f dp", params.frostDp),
                                value = params.frostDp,
                                valueRange = 0f..30f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(frostDp = it)))
                                },
                            )
                            GlassSliderRow(
                                label = "Refraction",
                                valueText = String.format(Locale.US, "%.2f", params.refraction),
                                value = params.refraction,
                                valueRange = 0f..1f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(refraction = it)))
                                },
                            )
                            GlassSliderRow(
                                label = "Curve",
                                valueText = String.format(Locale.US, "%.2f", params.curve),
                                value = params.curve,
                                valueRange = 0f..1f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(curve = it)))
                                },
                            )
                            GlassSliderRow(
                                label = "Edge",
                                valueText = String.format(Locale.US, "%.2f", params.edge),
                                value = params.edge,
                                valueRange = 0f..0.5f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(edge = it)))
                                },
                            )
                            GlassSliderRow(
                                label = "Dispersion",
                                valueText = String.format(Locale.US, "%.2f", params.dispersion),
                                value = params.dispersion,
                                valueRange = 0f..1f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(dispersion = it)))
                                },
                            )
                            GlassSliderRow(
                                label = "Saturation",
                                valueText = String.format(Locale.US, "%.2f", params.saturation),
                                value = params.saturation,
                                valueRange = 0f..2.5f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(saturation = it)))
                                },
                            )
                            GlassSliderRow(
                                label = "Contrast",
                                valueText = String.format(Locale.US, "%.2f", params.contrast),
                                value = params.contrast,
                                valueRange = 0f..2.5f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(contrast = it)))
                                },
                            )
                            GlassSliderRow(
                                label = "Tint Alpha",
                                valueText = String.format(Locale.US, "%.2f", params.tintAlpha),
                                value = params.tintAlpha,
                                valueRange = 0f..0.6f,
                                onValueChange = {
                                    onGlassConfigsChange(glassConfigs.updateTarget(selectedTarget, params.copy(tintAlpha = it)))
                                },
                            )

                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(EchoColors.EchoPurple)
                                        .clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(
                                                ClipData.newPlainText(
                                                    "Echo Liquid Glass Config",
                                                    "${selectedTarget.label}: ${params.toCopyableSummary()}",
                                                ),
                                            )
                                            copiedNotice = true
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = if (copiedNotice) "Copied!" else "Copy ${selectedTarget.label}",
                                        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .height(36.dp)
                                        .clip(RoundedCornerShape(18.dp))
                                        .background(Color(0x26FFFFFF))
                                        .clickable { onResetGlassTarget(selectedTarget) }
                                        .padding(horizontal = 14.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Reset",
                                        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(17.dp))
                                        .background(Color(0x1EFFFFFF))
                                        .clickable {
                                            onResetAllGlass()
                                            onShowToast?.invoke("Reset all Liquid Glass values")
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Reset All",
                                        style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                                        color = EchoColors.TextSecondary,
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(34.dp)
                                        .clip(RoundedCornerShape(17.dp))
                                        .background(Color(0x1EFFFFFF))
                                        .clickable {
                                            tunerExpanded = false
                                            onGlassTunerUnlockedChange(false)
                                            onShowToast?.invoke("Liquid Glass Tuner hidden (tuned values kept)")
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = "Hide Tuner",
                                        style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                                        color = EchoColors.TextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }

        // Header strip + master shader toggle (mirrors Echo Windows Settings top bar)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Settings",
                style = EchoTextStyles.SectionTitle.copy(fontSize = 24.sp),
                color = EchoColors.White,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Shaders",
                    style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
                    color = EchoColors.TextSecondary,
                )
                EchoPillSwitch(
                    checked = effectiveSettings.shaderSettings.enabled,
                    onCheckedChange = {
                        val nextEnabled = !effectiveSettings.shaderSettings.enabled
                        if (appSettings == null) {
                            onToggleSetting("general")
                        }
                        updateSettings(
                            effectiveSettings.copy(
                                shaderSettings = effectiveSettings.shaderSettings.copy(enabled = nextEnabled),
                            ),
                        )
                    },
                )
            }
        }

        Spacer(modifier = Modifier.height(12.dp))

        // 7-Tab Horizontal Pill Selector
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            EchoSettingsTab.entries.forEach { tab ->
                val isSelected = tab == selectedTab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isSelected) EchoColors.EchoPurple else Color(0x1EFFFFFF))
                        .border(
                            1.dp,
                            if (isSelected) EchoColors.EchoPurple else EchoColors.GlassBorder,
                            RoundedCornerShape(16.dp),
                        )
                        .clickable { selectedTab = tab }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    Text(
                        text = tab.label,
                        style = EchoTextStyles.SettingsItem.copy(
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = EchoColors.White,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Active Tab Panel
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .staticGlass(
                    shape = RoundedCornerShape(20.dp),
                    tint = Color(0x1E141022),
                    borderColor = EchoColors.GlassBorder,
                )
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            when (selectedTab) {
                EchoSettingsTab.General -> GeneralTabContent(
                    settings = effectiveSettings,
                    storageStats = storageStats,
                    onUpdate = updateSettings,
                    onClearCache = onClearCache,
                )
                EchoSettingsTab.Look -> LookTabContent(
                    settings = effectiveSettings,
                    onUpdate = updateSettings,
                )
                EchoSettingsTab.Motion -> MotionTabContent(
                    settings = effectiveSettings,
                    onUpdate = updateSettings,
                    portraitCoverTransition = portraitCoverTransition,
                    fullBleedCoverTransition = fullBleedCoverTransition,
                    landscapeCoverTransition = landscapeCoverTransition,
                    onPortraitCoverTransitionChange = onPortraitCoverTransitionChange,
                    onFullBleedCoverTransitionChange = onFullBleedCoverTransitionChange,
                    onLandscapeCoverTransitionChange = onLandscapeCoverTransitionChange,
                )
                EchoSettingsTab.Audio -> AudioTabContent(
                    settings = effectiveSettings,
                    audioLevel = audioLevel,
                    beatPulse = beatPulse,
                    onUpdate = updateSettings,
                    sleepTimerOption = sleepTimerOption,
                    sleepTimerRemainingMs = sleepTimerRemainingMs,
                    onSelectSleepTimer = onSelectSleepTimer,
                )
                EchoSettingsTab.Equalizer -> EqTabContent(
                    settings = effectiveSettings,
                    onUpdate = updateSettings,
                )
                EchoSettingsTab.Karaoke -> KaraokeTabContent(
                    settings = effectiveSettings,
                    karaokeStatus = karaokeStatus,
                    isAiModelDownloaded = isAiModelDownloaded,
                    storageStats = storageStats,
                    onUpdate = updateSettings,
                    onClearCache = onClearStemCache ?: onClearCache,
                    onDownloadAiModel = onDownloadAiModel,
                    onDeleteAiModel = onDeleteAiModel,
                )
                EchoSettingsTab.Lyrics -> LyricsTabContent(
                    settings = effectiveSettings,
                    onUpdate = updateSettings,
                    onRefreshLyrics = onRefreshLyrics,
                )
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Import / Export / Reset Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SettingsActionButton(
                label = "Import",
                modifier = Modifier.weight(1f),
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                    if (text.isBlank()) {
                        onImportJson?.invoke("Clipboard is empty")
                    } else {
                        val res = SettingsJsonCodec.importAppSettingsJson(text, effectiveSettings)
                        res.onSuccess { parsed ->
                            updateSettings(parsed)
                            onImportJson?.invoke("Imported settings from clipboard")
                        }.onFailure { err ->
                            onImportJson?.invoke("Invalid settings JSON: ${err.message ?: "parse error"}")
                        }
                    }
                },
            )
            SettingsActionButton(
                label = "Export",
                modifier = Modifier.weight(1f),
                onClick = {
                    val json = SettingsJsonCodec.exportAppSettingsJson(effectiveSettings)
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Echo Preferences JSON", json))
                    onExportJson?.invoke("Settings copied to clipboard")
                },
            )
            SettingsActionButton(
                label = "Reset ${selectedTab.label}",
                modifier = Modifier.weight(1.2f),
                accent = true,
                onClick = {
                    val reset = resetTabSettings(selectedTab, effectiveSettings)
                    updateSettings(reset)
                    onResetSettings?.invoke("Reset ${selectedTab.label} defaults")
                },
            )
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Dedicated Bottom About & Updates Section
        val showAboutBadge = updateCheckState is UpdateCheckState.Available && !hideUpdateNotifications
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .staticGlass(
                    shape = RoundedCornerShape(20.dp),
                    tint = Color(0x1E141022),
                    borderColor = EchoColors.GlassBorder,
                )
                .padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "About",
                    style = EchoTextStyles.SectionTitle.copy(fontSize = 18.sp),
                    color = EchoColors.White,
                )
                if (showAboutBadge) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF9D7BFF)),
                    )
                }
            }
            AboutTabContent(
                onQuitApp = onQuitApp,
                logoTapTick = logoTapTick,
                currentVersionName = currentVersionName,
                updateCheckState = updateCheckState,
                autoCheckUpdates = autoCheckUpdates,
                hideUpdateNotifications = hideUpdateNotifications,
                onCheckForUpdates = onCheckForUpdates,
                onToggleAutoCheckUpdates = onToggleAutoCheckUpdates,
                onToggleHideUpdateNotifications = onToggleHideUpdateNotifications,
                onOpenReleaseUrl = onOpenReleaseUrl,
                onEchoLogoTap = {
                    logoTapTick += 1
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    val now = System.currentTimeMillis()
                    val nextCount = if (now - lastLogoTapMs > 2500L) 1 else logoTapCount + 1
                    lastLogoTapMs = now
                    logoTapCount = nextCount
                    if (!glassTunerUnlocked) {
                        when {
                            nextCount in 4..6 -> {
                                val remaining = 7 - nextCount
                                val noun = if (remaining == 1) "tap" else "taps"
                                onShowToast?.invoke("$remaining more $noun to unlock Glass Tuner")
                            }
                            nextCount >= 7 -> {
                                logoTapCount = 0
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onGlassTunerUnlockedChange(true)
                                tunerExpanded = true
                                onShowToast?.invoke("Liquid Glass Tuner unlocked!")
                                coroutineScope.launch {
                                    scrollState.animateScrollTo(0)
                                }
                            }
                        }
                    } else if (nextCount >= 7) {
                        logoTapCount = 0
                        tunerExpanded = true
                        onShowToast?.invoke("Liquid Glass Tuner is already unlocked")
                        coroutineScope.launch {
                            scrollState.animateScrollTo(0)
                        }
                    }
                },
            )
        }

        Spacer(modifier = Modifier.height(128.dp))
    }
}

@Composable
private fun GeneralTabContent(
    settings: AppSettings,
    storageStats: TempStorageStats?,
    onUpdate: (AppSettings) -> Unit,
    onClearCache: (() -> Unit)?,
) {
    SettingsToggleRow(
        label = "Game Mode (Minimal AMOLED)",
        checked = settings.gameMode,
        onToggle = { onUpdate(settings.copy(gameMode = !settings.gameMode)) },
    )
    SettingsToggleRow(
        label = "Auto-Radio Queue",
        checked = settings.radioEnabled,
        onToggle = { onUpdate(settings.copy(radioEnabled = !settings.radioEnabled)) },
    )
    SettingsToggleRow(
        label = "Include YouTube Videos in Search",
        checked = settings.includeYoutubeVideos,
        onToggle = { onUpdate(settings.copy(includeYoutubeVideos = !settings.includeYoutubeVideos)) },
    )
    SettingsToggleRow(
        label = "Audio Reactive Backdrop",
        checked = settings.shaderSettings.audioReactive,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = settings.shaderSettings.copy(audioReactive = !settings.shaderSettings.audioReactive)))
        },
    )
    SettingsToggleRow(
        label = "Show Shaders on Browse Pages",
        checked = settings.shaderSettings.showOnBrowsePages,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = settings.shaderSettings.copy(showOnBrowsePages = !settings.shaderSettings.showOnBrowsePages)))
        },
    )
    SettingsToggleRow(
        label = "Pause Shaders When Inactive",
        checked = settings.shaderSettings.pauseWhenInactive,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = settings.shaderSettings.copy(pauseWhenInactive = !settings.shaderSettings.pauseWhenInactive)))
        },
    )
    SettingsToggleRow(
        label = "Animated Album Art (720p Motion)",
        checked = settings.shaderSettings.animatedCoverArt,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = settings.shaderSettings.copy(animatedCoverArt = !settings.shaderSettings.animatedCoverArt)))
        },
    )

    val audioMb = (storageStats?.audioBytes?.toLong() ?: 0L) / (1024f * 1024f)
    val stemsMb = (storageStats?.stemsBytes?.toLong() ?: 0L) / (1024f * 1024f)
    val motionMb = (storageStats?.motionBytes?.toLong() ?: 0L) / (1024f * 1024f)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x16FFFFFF))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Temporary Files",
                style = EchoTextStyles.SettingsItem.copy(fontWeight = FontWeight.SemiBold, fontSize = 13.sp),
                color = EchoColors.White,
            )
            if (onClearCache != null) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0x2EFFFFFF))
                        .clickable(onClick = onClearCache)
                        .padding(horizontal = 12.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "Clear",
                        style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                    )
                }
            }
        }
        Text(
            text = String.format(
                Locale.US,
                "Audio: %.1f MB  •  Stems: %.1f MB  •  Motion: %.1f MB",
                audioMb,
                stemsMb,
                motionMb,
            ),
            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
            color = EchoColors.TextSecondary,
        )
    }
}

@Composable
private fun LookTabContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
) {
    val sh = settings.shaderSettings
    GlassSliderRow(
        label = "Backdrop Opacity",
        valueText = String.format(Locale.US, "%.2f", sh.opacity),
        value = sh.opacity,
        valueRange = 0.10f..1.00f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(opacity = it))) },
    )
    GlassSliderRow(
        label = "Warp Intensity",
        valueText = String.format(Locale.US, "%.2f", sh.warpIntensity),
        value = sh.warpIntensity,
        valueRange = 0.0f..1.0f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(warpIntensity = it))) },
    )
    GlassSliderRow(
        label = "Blur Passes",
        valueText = "${sh.blurPasses}",
        value = sh.blurPasses.toFloat(),
        valueRange = 1f..16f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(blurPasses = it.roundToInt().coerceIn(1, 16).toUInt()))) },
    )
    GlassSliderRow(
        label = "Saturation",
        valueText = String.format(Locale.US, "%.2f", sh.saturation),
        value = sh.saturation,
        valueRange = 0.50f..2.00f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(saturation = it))) },
    )
    GlassSliderRow(
        label = "Dithering",
        valueText = String.format(Locale.US, "%.3f", sh.dithering),
        value = sh.dithering,
        valueRange = 0.0f..0.024f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(dithering = it))) },
    )
    SettingsToggleRow(
        label = "Dim Bright Artwork",
        checked = sh.dimBrightArtwork,
        onToggle = { onUpdate(settings.copy(shaderSettings = sh.copy(dimBrightArtwork = !sh.dimBrightArtwork))) },
    )
    if (sh.dimBrightArtwork) {
        GlassSliderRow(
            label = "Dim Strength",
            valueText = "${(sh.dimStrength * 100f).roundToInt()}%",
            value = sh.dimStrength,
            valueRange = 0f..0.70f,
            onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(dimStrength = it))) },
        )
    }
    SettingsToggleRow(
        label = "Match Seekbar to Album Art",
        checked = sh.seekbarMatchAlbumArt,
        onToggle = { onUpdate(settings.copy(shaderSettings = sh.copy(seekbarMatchAlbumArt = !sh.seekbarMatchAlbumArt))) },
    )

    val swatches = listOf(
        0x7B5CFAFFu to "Echo Purple",
        0x939CFFFFu to "Periwinkle",
        0xEC4899FFu to "Rose",
        0x22C55EFFu to "Emerald",
        0x38BDF8FFu to "Sky",
        0xF59E0BFFu to "Amber",
        0xFFFFFFFFu to "White",
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val rgbHex = String.format(Locale.US, "#%06X", (sh.seekbarCustomColor.toLong() ushr 8) and 0xFFFFFFL)
        Text(
            text = "Seekbar Color ($rgbHex)",
            style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
            color = EchoColors.TextSecondary,
        )
        Text(
            text = "Reset",
            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
            color = EchoColors.EchoPurple,
            modifier = Modifier.clickable {
                onUpdate(settings.copy(shaderSettings = sh.copy(seekbarCustomColor = 0x7B5CFAFFu)))
            },
        )
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        swatches.forEach { (rgba, _) ->
            val argbColor = rgbaUIntToColor(rgba).copy(alpha = 1f)
            val selected = sh.seekbarCustomColor == rgba
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(argbColor)
                    .border(
                        width = if (selected) 2.dp else 1.dp,
                        color = if (selected) EchoColors.White else EchoColors.GlassBorder,
                        shape = CircleShape,
                    )
                    .clickable {
                        onUpdate(settings.copy(shaderSettings = sh.copy(seekbarCustomColor = rgba)))
                    },
            )
        }
    }

    SeekbarHuePickerRow(
        selectedRgba = sh.seekbarCustomColor,
        onHueSelected = { newRgba ->
            onUpdate(settings.copy(shaderSettings = sh.copy(seekbarCustomColor = newRgba)))
        },
    )

    SettingsToggleRow(
        label = "Full-Bleed Rotating Blur Shader",
        checked = sh.fullBleedRotatingBlur,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = sh.copy(fullBleedRotatingBlur = !sh.fullBleedRotatingBlur)))
        },
    )
    SettingsToggleRow(
        label = "Glass UI Top Picks Cards",
        checked = sh.glassTopPicks,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = sh.copy(glassTopPicks = !sh.glassTopPicks)))
        },
    )
}

@Composable
private fun MotionTabContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    portraitCoverTransition: CoverTransitionStyle = CoverTransitionStyle.CARD_SWAP,
    fullBleedCoverTransition: CoverTransitionStyle = CoverTransitionStyle.CROSSFADE,
    landscapeCoverTransition: CoverTransitionStyle = CoverTransitionStyle.SLIDE,
    onPortraitCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
    onFullBleedCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
    onLandscapeCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
    currentVersionName: String = "0.1.2",
    updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    autoCheckUpdates: Boolean = true,
    hideUpdateNotifications: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null,
    onToggleAutoCheckUpdates: ((Boolean) -> Unit)? = null,
    onToggleHideUpdateNotifications: ((Boolean) -> Unit)? = null,
    onOpenReleaseUrl: ((String) -> Unit)? = null,
) {
    val mo = settings.motionSettings
    val sh = settings.shaderSettings
    Text(
        text = "UI Fluidness Presets",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
        color = EchoColors.TextSecondary,
    )
    val presets = listOf(
        0.0f to "Off",
        0.50f to "Snappy",
        0.80f to "Balanced",
        1.00f to "Fluid",
        1.40f to "Silky",
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        presets.forEach { (level, label) ->
            val selected = abs(mo.fluidness - level) < 0.03f
            SettingsChoicePill(
                label = label,
                selected = selected,
                onClick = { onUpdate(settings.copy(motionSettings = mo.copy(fluidness = level))) },
            )
        }
    }
    GlassSliderRow(
        label = "Fluidness Level",
        valueText = "${(mo.fluidness * 100f).roundToInt()}%",
        value = mo.fluidness,
        valueRange = 0.0f..1.50f,
        onValueChange = {
            val snapped = ((it * 20f).roundToInt() / 20f).coerceIn(0f, 1.5f)
            onUpdate(settings.copy(motionSettings = mo.copy(fluidness = snapped)))
        },
    )
    SettingsToggleRow(
        label = "Sleek Spring Curves",
        checked = mo.sleekCurves,
        onToggle = { onUpdate(settings.copy(motionSettings = mo.copy(sleekCurves = !mo.sleekCurves))) },
    )
    Text(
        text = "Background Shader Motion",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        color = EchoColors.TextSecondary,
        modifier = Modifier.padding(top = 4.dp),
    )
    GlassSliderRow(
        label = "Animation Speed",
        valueText = String.format(Locale.US, "%.2f×", sh.animationSpeed),
        value = sh.animationSpeed,
        valueRange = 0.0f..2.50f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(animationSpeed = it))) },
    )
    GlassSliderRow(
        label = "Transition Duration",
        valueText = "${sh.transitionDurationMs} ms",
        value = sh.transitionDurationMs.toFloat(),
        valueRange = 200f..2000f,
        onValueChange = {
            val snapped = ((it / 50f).roundToInt() * 50).coerceIn(200, 2000)
            onUpdate(settings.copy(shaderSettings = sh.copy(transitionDurationMs = snapped.toUInt())))
        },
    )
    Text(
        text = "Album Art Transitions",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        color = EchoColors.TextSecondary,
        modifier = Modifier.padding(top = 6.dp),
    )
    Text(
        text = "Portrait Square Transition",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
        color = EchoColors.TextMuted,
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CoverTransitionStyle.entries.forEach { style ->
            SettingsChoicePill(
                label = style.label,
                selected = portraitCoverTransition == style,
                onClick = { onPortraitCoverTransitionChange(style) },
            )
        }
    }
    Text(
        text = "Full-Bleed Transition",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
        color = EchoColors.TextMuted,
        modifier = Modifier.padding(top = 2.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CoverTransitionStyle.entries.forEach { style ->
            SettingsChoicePill(
                label = style.label,
                selected = fullBleedCoverTransition == style,
                onClick = { onFullBleedCoverTransitionChange(style) },
            )
        }
    }
    Text(
        text = "Landscape Transition",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
        color = EchoColors.TextMuted,
        modifier = Modifier.padding(top = 2.dp),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CoverTransitionStyle.entries.forEach { style ->
            SettingsChoicePill(
                label = style.label,
                selected = landscapeCoverTransition == style,
                onClick = { onLandscapeCoverTransitionChange(style) },
            )
        }
    }
}

@Composable
private fun AudioTabContent(
    settings: AppSettings,
    audioLevel: Float,
    beatPulse: Float,
    onUpdate: (AppSettings) -> Unit,
    sleepTimerOption: SleepTimerOption = SleepTimerOption.Off,
    sleepTimerRemainingMs: Long = 0L,
    onSelectSleepTimer: (SleepTimerOption) -> Unit = {},
    portraitCoverTransition: CoverTransitionStyle = CoverTransitionStyle.CARD_SWAP,
    landscapeCoverTransition: CoverTransitionStyle = CoverTransitionStyle.SLIDE,
    onPortraitCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
    onLandscapeCoverTransitionChange: (CoverTransitionStyle) -> Unit = {},
) {
    val sh = settings.shaderSettings
    SettingsToggleRow(
        label = "Audio Reactive Shaders",
        checked = sh.audioReactive,
        onToggle = { onUpdate(settings.copy(shaderSettings = sh.copy(audioReactive = !sh.audioReactive))) },
    )

    // Live Signal Meter Card
    val isBeat = beatPulse > 0.12f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x16FFFFFF))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = String.format(Locale.US, "Live signal: %.2f", audioLevel.coerceIn(0f, 1f)),
                style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
                color = EchoColors.TextSecondary,
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(if (isBeat) EchoColors.EchoPurple else Color(0x28FFFFFF))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(
                    text = if (isBeat) "BEAT" else "IDLE",
                    style = EchoTextStyles.SettingsItem.copy(fontSize = 10.sp, fontWeight = FontWeight.Bold),
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0x28FFFFFF)),
        ) {
            val meterFrac = audioLevel.coerceIn(0f, 1f)
            if (meterFrac > 0.005f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(meterFrac)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(3.dp))
                        .background(if (isBeat) EchoColors.EchoPurple else EchoColors.White),
                )
            }
        }
    }

    GlassSliderRow(
        label = "Beat Threshold",
        valueText = String.format(Locale.US, "%.3f", sh.beatThreshold),
        value = sh.beatThreshold,
        valueRange = 0.10f..1.00f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(beatThreshold = it))) },
    )
    GlassSliderRow(
        label = "Beat Speed Multiplier",
        valueText = String.format(Locale.US, "%.1fx", sh.speedMultiplier),
        value = sh.speedMultiplier,
        valueRange = 1.0f..8.0f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(speedMultiplier = it))) },
    )
    GlassSliderRow(
        label = "Beat Scale Boost",
        valueText = String.format(Locale.US, "%.1f%%", sh.scaleBoostPct),
        value = sh.scaleBoostPct,
        valueRange = 0.0f..10.0f,
        onValueChange = { onUpdate(settings.copy(shaderSettings = sh.copy(scaleBoostPct = it))) },
    )
    SettingsToggleRow(
        label = "Crossfade Songs",
        checked = settings.crossfadeEnabled,
        onToggle = { onUpdate(settings.copy(crossfadeEnabled = !settings.crossfadeEnabled)) },
    )
    val cfSecs = (1000f + settings.crossfadeIntensity.coerceIn(0.10f, 1f) * 11000f) / 1000f
    GlassSliderRow(
        label = "Crossfade Duration",
        valueText = String.format(Locale.US, "%.1fs (%d%%)", cfSecs, (settings.crossfadeIntensity * 100f).roundToInt()),
        value = settings.crossfadeIntensity,
        valueRange = 0.10f..1.00f,
        onValueChange = { onUpdate(settings.copy(crossfadeIntensity = it)) },
    )

    Spacer(modifier = Modifier.height(4.dp))
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Sleep Timer",
            style = EchoTextStyles.SettingsItem.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = EchoColors.White,
        )
        if (sleepTimerOption != SleepTimerOption.Off) {
            val badge = if (sleepTimerOption == SleepTimerOption.EndOfTrack) {
                "End of track"
            } else {
                val secs = (sleepTimerRemainingMs / 1000L).coerceAtLeast(0L)
                String.format(Locale.US, "%d:%02d left", secs / 60L, secs % 60L)
            }
            Text(
                text = badge,
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.EchoPurple,
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SleepTimerOption.entries.forEach { opt ->
            SettingsChoicePill(
                label = opt.label,
                selected = opt == sleepTimerOption,
                onClick = { onSelectSleepTimer(opt) },
            )
        }
    }
}

@Composable
private fun EqTabContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
) {
    SettingsToggleRow(
        label = "Enable 10-Band Equalizer",
        checked = settings.eqSettings.enabled,
        onToggle = {
            onUpdate(settings.copy(eqSettings = settings.eqSettings.copy(enabled = !settings.eqSettings.enabled)))
        },
    )
    GlassSliderRow(
        label = "General EQ Intensity",
        valueText = "${(settings.eqSettings.intensity * 100f).roundToInt()}%",
        value = settings.eqSettings.intensity,
        valueRange = 0f..1.5f,
        onValueChange = { v ->
            val snapped = ((v * 20f).roundToInt() / 20f).coerceIn(0f, 1.5f)
            onUpdate(
                settings.copy(
                    eqSettings = settings.eqSettings.copy(intensity = snapped),
                ),
            )
        },
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        EqPreset.entries.forEach { preset ->
            val selected = preset == settings.eqSettings.preset
            SettingsChoicePill(
                label = when (preset) {
                    EqPreset.FLAT -> "Flat"
                    EqPreset.BASS_BOOST -> "Bass Boost"
                    EqPreset.VOCAL -> "Vocal"
                    EqPreset.TREBLE_BOOST -> "Treble"
                    EqPreset.ACOUSTIC -> "Acoustic"
                    EqPreset.ELECTRONIC -> "Electronic"
                    EqPreset.CUSTOM -> "Custom"
                },
                selected = selected,
                onClick = {
                    if (preset != EqPreset.CUSTOM) {
                        onUpdate(
                            settings.copy(
                                eqSettings = settings.eqSettings.copy(
                                    preset = preset,
                                    bandsDb = eqPresetBands(preset, settings.eqSettings.bandsDb),
                                ),
                            ),
                        )
                    }
                },
            )
        }
    }
    val freqs = listOf("32", "64", "125", "250", "500", "1k", "2k", "4k", "8k", "16k")
    val bands = settings.eqSettings.bandsDb
    freqs.forEachIndexed { idx, hz ->
        val db = bands.getOrElse(idx) { 0f }
        GlassSliderRow(
            label = "${hz} Hz",
            valueText = String.format(Locale.US, "%+.1f dB", db),
            value = db,
            valueRange = -12f..12f,
            onValueChange = { v ->
                val snapped = ((v * 2f).roundToInt() / 2f).coerceIn(-12f, 12f)
                val updated = bands.toMutableList()
                while (updated.size < 10) updated.add(0f)
                updated[idx] = snapped
                onUpdate(
                    settings.copy(
                        eqSettings = settings.eqSettings.copy(
                            enabled = true,
                            preset = EqPreset.CUSTOM,
                            bandsDb = updated,
                        ),
                    ),
                )
            },
        )
    }
}

@Composable
private fun KaraokeTabContent(
    settings: AppSettings,
    karaokeStatus: KaraokeRuntimeStatus,
    isAiModelDownloaded: Boolean,
    storageStats: TempStorageStats?,
    onUpdate: (AppSettings) -> Unit,
    onClearCache: (() -> Unit)?,
    onDownloadAiModel: (() -> Unit)?,
    onDeleteAiModel: (() -> Unit)?,
) {
    val k = settings.karaokeSettings
    SettingsToggleRow(
        label = "Karaoke Vocal Removal",
        checked = k.enabled,
        onToggle = { onUpdate(settings.copy(karaokeSettings = k.copy(enabled = !k.enabled))) },
    )

    val statusText = when (karaokeStatus) {
        KaraokeRuntimeStatus.Off -> "Status: Inactive"
        is KaraokeRuntimeStatus.DspActive -> "Status: Active (${karaokeStatus.method.name})"
        KaraokeRuntimeStatus.SearchingYtm -> "Status: Searching YTM Instrumentals..."
        is KaraokeRuntimeStatus.YtmMatched -> "Status: Playing ${karaokeStatus.matched.title}"
        is KaraokeRuntimeStatus.YtmFallbackDsp -> "Status: Fallback DSP (${karaokeStatus.reason})"
        KaraokeRuntimeStatus.AiModelMissing -> "Status: AI ONNX model not downloaded"
        is KaraokeRuntimeStatus.AiDownloadingModel -> "Status: Downloading AI model ${(karaokeStatus.progress * 100).roundToInt()}%"
        is KaraokeRuntimeStatus.AiSeparating -> "Status: Separating ${(karaokeStatus.progress * 100).roundToInt()}% (${karaokeStatus.backend})"
        is KaraokeRuntimeStatus.AiReady -> "Status: AI Stem Ready (${karaokeStatus.backend})"
        is KaraokeRuntimeStatus.Error -> "Status: Error - ${karaokeStatus.message}"
    }
    Text(
        text = statusText,
        style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
        color = EchoColors.TextSecondary,
    )

    val activeProg = when (karaokeStatus) {
        is KaraokeRuntimeStatus.AiDownloadingModel -> karaokeStatus.progress
        is KaraokeRuntimeStatus.AiSeparating -> karaokeStatus.progress
        else -> null
    }
    if (activeProg != null) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Color(0x28FFFFFF)),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(activeProg.coerceIn(0.02f, 1f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(EchoColors.EchoPurple),
            )
        }
    }

    if (onDownloadAiModel != null || onDeleteAiModel != null) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = if (isAiModelDownloaded) "MDX-Net ONNX Model Ready" else "MDX-Net ONNX (~70 MB)",
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.TextSecondary,
            )
            if (isAiModelDownloaded && onDeleteAiModel != null) {
                SettingsChoicePill(label = "Delete Model", selected = false, onClick = onDeleteAiModel)
            } else if (!isAiModelDownloaded && onDownloadAiModel != null) {
                SettingsChoicePill(label = "Download Model", selected = true, onClick = onDownloadAiModel)
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            KaraokeMethod.HARD_PHASE_CANCEL to "Hard Phase",
            KaraokeMethod.SPECTRAL_CENTER to "Spectral STFT",
            KaraokeMethod.YTM_INSTRUMENTAL to "YTM Instrumental",
            KaraokeMethod.AI_STEM_SEPARATION to "AI Stem",
        ).forEach { (method, label) ->
            SettingsChoicePill(
                label = label,
                selected = method == k.method,
                onClick = { onUpdate(settings.copy(karaokeSettings = k.copy(method = method))) },
            )
        }
    }

    GlassSliderRow(
        label = "Vocal Reduction",
        valueText = "${(k.vocalReduction * 100f).roundToInt()}%",
        value = k.vocalReduction,
        valueRange = 0f..1f,
        onValueChange = { onUpdate(settings.copy(karaokeSettings = k.copy(vocalReduction = it))) },
    )
    GlassSliderRow(
        label = "Low Cut (Preserve Bass)",
        valueText = "${k.lowCutHz.roundToInt()} Hz",
        value = k.lowCutHz,
        valueRange = 80f..350f,
        onValueChange = { v ->
            val high = k.highCutHz.coerceAtLeast(v + 500f)
            onUpdate(settings.copy(karaokeSettings = k.copy(lowCutHz = v, highCutHz = high)))
        },
    )
    GlassSliderRow(
        label = "High Cut (Preserve Air)",
        valueText = "${k.highCutHz.roundToInt()} Hz",
        value = k.highCutHz,
        valueRange = (k.lowCutHz + 500f).coerceAtMost(3000f)..16000f,
        onValueChange = { v ->
            onUpdate(settings.copy(karaokeSettings = k.copy(highCutHz = v.coerceAtLeast(k.lowCutHz + 500f))))
        },
    )
    GlassSliderRow(
        label = "Side Boost",
        valueText = String.format(Locale.US, "%.2fx", k.sideBoost),
        value = k.sideBoost,
        valueRange = 1.0f..1.8f,
        onValueChange = { onUpdate(settings.copy(karaokeSettings = k.copy(sideBoost = it))) },
    )
    GlassSliderRow(
        label = "Spectral Aggressiveness",
        valueText = String.format(Locale.US, "%.2f", k.spectralAggressiveness),
        value = k.spectralAggressiveness,
        valueRange = 0.5f..4.0f,
        onValueChange = { onUpdate(settings.copy(karaokeSettings = k.copy(spectralAggressiveness = it))) },
    )
    GlassSliderRow(
        label = "Spectral Pan Tolerance",
        valueText = String.format(Locale.US, "%.2f", k.spectralPanTolerance),
        value = k.spectralPanTolerance,
        valueRange = 0.0f..0.5f,
        onValueChange = { onUpdate(settings.copy(karaokeSettings = k.copy(spectralPanTolerance = it))) },
    )
    GlassSliderRow(
        label = "YTM Max Duration Diff",
        valueText = "${k.ytmMaxDurationDiffSecs}s",
        value = k.ytmMaxDurationDiffSecs.toFloat(),
        valueRange = 2f..15f,
        onValueChange = {
            onUpdate(settings.copy(karaokeSettings = k.copy(ytmMaxDurationDiffSecs = it.roundToInt().coerceIn(2, 15).toUInt())))
        },
    )

    Text(
        text = "Fallback DSP Mode",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
        color = EchoColors.TextSecondary,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            KaraokeDspFallback.HARD_PHASE_CANCEL to "Hard Phase Cancel",
            KaraokeDspFallback.SPECTRAL_CENTER to "Spectral Center",
        ).forEach { (fb, label) ->
            SettingsChoicePill(
                label = label,
                selected = k.fallbackDsp == fb,
                onClick = { onUpdate(settings.copy(karaokeSettings = k.copy(fallbackDsp = fb))) },
            )
        }
    }
    SettingsToggleRow(
        label = "AI Preview DSP While Separating",
        checked = k.aiPreviewDsp,
        onToggle = { onUpdate(settings.copy(karaokeSettings = k.copy(aiPreviewDsp = !k.aiPreviewDsp))) },
    )
    val stemsMb = (storageStats?.stemsBytes?.toLong() ?: 0L) / (1024f * 1024f)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = String.format(Locale.US, "Stem Cache: %.1f MB (max 8 tracks)", stemsMb),
            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
            color = EchoColors.TextSecondary,
        )
        if (onClearCache != null) {
            SettingsChoicePill(label = "Clear Cache", selected = false, onClick = onClearCache)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsTabContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onRefreshLyrics: (() -> Unit)?,
) {
    val ly = settings.lyricsSettings
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Lyrics Appearance & Sources",
            style = EchoTextStyles.SettingsItem.copy(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
            color = EchoColors.White,
        )
        if (onRefreshLyrics != null) {
            SettingsChoicePill(label = "Refresh Lyrics", selected = true, onClick = onRefreshLyrics)
        }
    }

    Text(
        text = "Theme",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
        color = EchoColors.TextSecondary,
    )
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        listOf(
            LyricsTheme.DEFAULT to "Default",
            LyricsTheme.HDR to "HDR",
            LyricsTheme.SPOTLIGHT to "Spotlight",
            LyricsTheme.MINIMAL to "Minimal",
            LyricsTheme.APPLE_MUSIC to "Apple Music",
            LyricsTheme.DYNAMIC_BACKGROUND to "Dynamic Bg",
            LyricsTheme.LUCID to "Lucid",
        ).forEach { (theme, label) ->
            SettingsChoicePill(
                label = label,
                selected = ly.theme == theme,
                onClick = { onUpdate(applyLyricsThemePreset(settings, theme)) },
            )
        }
    }

    SettingsToggleRow(
        label = "Stylized Animations",
        checked = ly.stylizedAnimations,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(stylizedAnimations = !ly.stylizedAnimations))) },
    )
    SettingsToggleRow(
        label = "Glow Effect",
        checked = ly.glow,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(glow = !ly.glow))) },
    )
    SettingsToggleRow(
        label = "Letter Wave",
        checked = ly.letterWave,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(letterWave = !ly.letterWave))) },
    )
    SettingsToggleRow(
        label = "Word-by-Word Sweep",
        checked = ly.wordSync,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(wordSync = !ly.wordSync))) },
    )
    SettingsToggleRow(
        label = "Focus Fade (Depth Dimming)",
        checked = ly.focusFade,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(focusFade = !ly.focusFade))) },
    )
    SettingsToggleRow(
        label = "Background Vocals",
        checked = ly.showBackgroundVocals,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(showBackgroundVocals = !ly.showBackgroundVocals))) },
    )
    SettingsToggleRow(
        label = "Auto-Scroll Unsynced Lyrics",
        checked = ly.autoScrollUnsynced,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(autoScrollUnsynced = !ly.autoScrollUnsynced))) },
    )
    SettingsToggleRow(
        label = "Translate Song Lyrics",
        checked = ly.translateLyrics,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(translateLyrics = !ly.translateLyrics))) },
    )
    if (ly.translateLyrics) {
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            listOf("en", "es", "ja", "ko", "fr", "de", "pt", "tl").forEach { code ->
                SettingsChoicePill(
                    label = code.uppercase(Locale.US),
                    selected = ly.translationLang.equals(code, ignoreCase = true),
                    onClick = { onUpdate(settings.copy(lyricsSettings = ly.copy(translationLang = code))) },
                )
            }
        }
    }
    SettingsToggleRow(
        label = "Romanize Lyrics",
        checked = ly.romanizeLyrics,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(romanizeLyrics = !ly.romanizeLyrics))) },
    )

    // Alignment & Sizing pills
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "Alignment", style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp), color = EchoColors.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsChoicePill("Left", ly.align == LyricsAlign.LEFT) {
                onUpdate(settings.copy(lyricsSettings = ly.copy(align = LyricsAlign.LEFT)))
            }
            SettingsChoicePill("Center", ly.align == LyricsAlign.CENTER) {
                onUpdate(settings.copy(lyricsSettings = ly.copy(align = LyricsAlign.CENTER)))
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "Text Size", style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp), color = EchoColors.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(24f to "S", 28f to "M", 32f to "L", 38f to "XL").forEach { (sz, label) ->
                SettingsChoicePill(label, abs(ly.fontSize - sz) < 1.5f) {
                    onUpdate(settings.copy(lyricsSettings = ly.copy(fontSize = sz)))
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "Line Spacing", style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp), color = EchoColors.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(16f to "Tight", 24f to "Normal", 32f to "Relaxed").forEach { (gap, label) ->
                SettingsChoicePill(label, abs(ly.lineGap - gap) < 2f) {
                    onUpdate(settings.copy(lyricsSettings = ly.copy(lineGap = gap)))
                }
            }
        }
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = "Bounce Level", style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp), color = EchoColors.TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            listOf(0f to "Off", 0.5f to "Low", 1.0f to "Med", 1.35f to "High", 1.65f to "Max").forEach { (lvl, label) ->
                SettingsChoicePill(label, abs(ly.bounceLevel - lvl) < 0.15f) {
                    onUpdate(settings.copy(lyricsSettings = ly.copy(bounceLevel = lvl)))
                }
            }
        }
    }

    // Timing Offset
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = String.format(Locale.US, "Timing Offset: %+.2fs", ly.offsetMs / 1000f),
            style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
            color = EchoColors.TextSecondary,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SettingsChoicePill("-0.25s", false) {
                val next = (ly.offsetMs - 250L).coerceIn(-2000L, 2000L)
                onUpdate(settings.copy(lyricsSettings = ly.copy(offsetMs = next)))
            }
            SettingsChoicePill("0s", false) {
                onUpdate(settings.copy(lyricsSettings = ly.copy(offsetMs = 0L)))
            }
            SettingsChoicePill("+0.25s", false) {
                val next = (ly.offsetMs + 250L).coerceIn(-2000L, 2000L)
                onUpdate(settings.copy(lyricsSettings = ly.copy(offsetMs = next)))
            }
        }
    }

    // Reorderable Lyric Source Priority List
    val normalizedOrder = SettingsJsonCodec.normalizeSources(ly.sourceOrder)
    Text(
        text = "Lyric Source Priority",
        style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
        color = EchoColors.White,
    )
    normalizedOrder.forEachIndexed { idx, pref ->
        val label = when (pref.source) {
            LyricsSource.BETTER_LYRICS_UNISON -> "BetterLyrics Unison (Syllable)"
            LyricsSource.BETTER_LYRICS_API -> "BetterLyrics API (Line/TTML)"
            LyricsSource.LRCLIB -> "LRCLIB (Line/Plain)"
            LyricsSource.NET_EASE -> "NetEase (Line/Synced)"
            LyricsSource.YOU_TUBE_MUSIC -> "YouTube Music (Plain)"
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x14FFFFFF))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "${idx + 1}. $label",
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (idx > 0) {
                SettingsChoicePill("↑", false) {
                    val swapped = normalizedOrder.toMutableList()
                    val prev = swapped[idx - 1]
                    swapped[idx - 1] = pref
                    swapped[idx] = prev
                    onUpdate(settings.copy(lyricsSettings = ly.copy(sourceOrder = swapped)))
                }
            }
            if (idx < normalizedOrder.lastIndex) {
                SettingsChoicePill("↓", false) {
                    val swapped = normalizedOrder.toMutableList()
                    val next = swapped[idx + 1]
                    swapped[idx + 1] = pref
                    swapped[idx] = next
                    onUpdate(settings.copy(lyricsSettings = ly.copy(sourceOrder = swapped)))
                }
            }
            EchoPillSwitch(
                checked = pref.enabled,
                onCheckedChange = {
                    val edited = normalizedOrder.mapIndexed { i, item ->
                        if (i == idx) item.copy(enabled = !item.enabled) else item
                    }
                    onUpdate(settings.copy(lyricsSettings = ly.copy(sourceOrder = edited)))
                },
            )
        }
    }
}

@Composable
private fun AboutTabContent(
    onQuitApp: (() -> Unit)? = null,
    logoTapTick: Int = 0,
    currentVersionName: String = "0.1.2",
    updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    autoCheckUpdates: Boolean = true,
    hideUpdateNotifications: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null,
    onToggleAutoCheckUpdates: ((Boolean) -> Unit)? = null,
    onToggleHideUpdateNotifications: ((Boolean) -> Unit)? = null,
    onOpenReleaseUrl: ((String) -> Unit)? = null,
    onEchoLogoTap: () -> Unit = {},
) {
    var logoPressedPulse by remember { mutableStateOf(false) }
    LaunchedEffect(logoTapTick) {
        if (logoTapTick > 0) {
            logoPressedPulse = true
            delay(110L)
            logoPressedPulse = false
        }
    }
    val logoScale by animateFloatAsState(
        targetValue = if (logoPressedPulse) 0.86f else 1f,
        animationSpec = EchoMotion.PressSpring,
        label = "aboutLogoTapScale",
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onEchoLogoTap,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_echo_logo),
                contentDescription = "Echo",
                colorFilter = ColorFilter.tint(EchoColors.White),
                modifier = Modifier
                    .size(34.dp)
                    .graphicsLayer {
                        scaleX = logoScale
                        scaleY = logoScale
                    },
            )
        }
        Column {
            Text(
                text = "Echo Android",
                style = EchoTextStyles.SectionTitle.copy(fontSize = 18.sp),
                color = EchoColors.White,
            )
            Text(
                text = "v$currentVersionName  •  leanwell © 2026",
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.TextSecondary,
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x16FFFFFF))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = "Updates",
            style = EchoTextStyles.SettingsItem.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
            color = EchoColors.White,
        )
        val updateStatusText = when (updateCheckState) {
            UpdateCheckState.Idle -> "Check GitHub for the latest Echo Android release."
            UpdateCheckState.Checking -> "Checking GitHub releases..."
            is UpdateCheckState.Available -> "Update available: ${updateCheckState.info.tag} (current v$currentVersionName)"
            is UpdateCheckState.UpToDate -> "Echo is up to date (v${updateCheckState.currentVersion})"
            is UpdateCheckState.Error -> "Update check failed: ${updateCheckState.message}"
        }
        Text(
            text = updateStatusText,
            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp, lineHeight = 16.sp),
            color = if (updateCheckState is UpdateCheckState.Available) EchoColors.White else EchoColors.TextSecondary,
        )
        if (updateCheckState is UpdateCheckState.Available) {
            if (updateCheckState.info.notes.isNotBlank()) {
                Text(
                    text = updateCheckState.info.notes,
                    style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp, lineHeight = 15.sp),
                    color = EchoColors.TextSecondary,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (onOpenReleaseUrl != null) {
                SettingsActionButton(
                    label = "Download / View ${updateCheckState.info.tag}",
                    accent = true,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { onOpenReleaseUrl(updateCheckState.info.downloadUrl) },
                )
            }
        }
        if (onCheckForUpdates != null) {
            SettingsActionButton(
                label = if (updateCheckState is UpdateCheckState.Checking) "Checking..." else "Check for Updates",
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    if (updateCheckState !is UpdateCheckState.Checking) {
                        onCheckForUpdates()
                    }
                },
            )
        }
        if (onToggleAutoCheckUpdates != null) {
            EchoCheckboxRow(
                label = "Auto-check for updates on app open",
                checked = autoCheckUpdates,
                onToggle = { onToggleAutoCheckUpdates(!autoCheckUpdates) },
            )
        }
        if (onToggleHideUpdateNotifications != null) {
            EchoCheckboxRow(
                label = "Hide update notifications",
                subtitle = "Hides navbar badge and startup update toast",
                checked = hideUpdateNotifications,
                onToggle = { onToggleHideUpdateNotifications(!hideUpdateNotifications) },
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x16FFFFFF))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "License",
            style = EchoTextStyles.SettingsItem.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
            color = EchoColors.White,
        )
        Text(
            text = "GNU General Public License v3.0 (GPL-3.0) — github.com/leanwell/echo-android",
            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
            color = EchoColors.TextSecondary,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0x16FFFFFF))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            text = "Credits",
            style = EchoTextStyles.SettingsItem.copy(fontWeight = FontWeight.SemiBold, fontSize = 12.sp),
            color = EchoColors.White,
        )
        Text(
            text = "Pure Kotlin + Jetpack Compose + fletchmckee/liquid • Rust Core via UniFFI • RustyPipe • BetterLyrics Unison & API • LRCLIB • NetEase • Boidu Artwork (artwork.boidu.dev)",
            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp, lineHeight = 16.sp),
            color = EchoColors.TextSecondary,
        )
    }

    if (onQuitApp != null) {
        SettingsActionButton(
            label = "Quit Echo",
            accent = true,
            modifier = Modifier.fillMaxWidth(),
            onClick = onQuitApp,
        )
    }
}

private fun resetTabSettings(tab: EchoSettingsTab, cur: AppSettings): AppSettings {
    val def = SettingsJsonCodec.defaultAppSettings(radioEnabled = cur.radioEnabled)
    return when (tab) {
        EchoSettingsTab.General -> cur.copy(
            gameMode = def.gameMode,
            radioEnabled = true,
            includeYoutubeVideos = def.includeYoutubeVideos,
            shaderSettings = cur.shaderSettings.copy(
                enabled = def.shaderSettings.enabled,
                audioReactive = def.shaderSettings.audioReactive,
                showOnBrowsePages = def.shaderSettings.showOnBrowsePages,
                pauseWhenInactive = def.shaderSettings.pauseWhenInactive,
                animatedCoverArt = def.shaderSettings.animatedCoverArt,
            ),
        )
        EchoSettingsTab.Look -> cur.copy(
            shaderSettings = cur.shaderSettings.copy(
                opacity = def.shaderSettings.opacity,
                warpIntensity = def.shaderSettings.warpIntensity,
                blurPasses = def.shaderSettings.blurPasses,
                saturation = def.shaderSettings.saturation,
                dithering = def.shaderSettings.dithering,
                dimBrightArtwork = def.shaderSettings.dimBrightArtwork,
                dimStrength = def.shaderSettings.dimStrength,
                seekbarMatchAlbumArt = def.shaderSettings.seekbarMatchAlbumArt,
                seekbarCustomColor = def.shaderSettings.seekbarCustomColor,
            ),
        )
        EchoSettingsTab.Motion -> cur.copy(
            motionSettings = def.motionSettings,
            shaderSettings = cur.shaderSettings.copy(
                animationSpeed = def.shaderSettings.animationSpeed,
                transitionDurationMs = def.shaderSettings.transitionDurationMs,
            ),
        )
        EchoSettingsTab.Audio -> cur.copy(
            crossfadeEnabled = def.crossfadeEnabled,
            crossfadeIntensity = def.crossfadeIntensity,
            shaderSettings = cur.shaderSettings.copy(
                audioReactive = def.shaderSettings.audioReactive,
                beatThreshold = def.shaderSettings.beatThreshold,
                speedMultiplier = def.shaderSettings.speedMultiplier,
                scaleBoostPct = def.shaderSettings.scaleBoostPct,
            ),
        )
        EchoSettingsTab.Equalizer -> cur.copy(eqSettings = def.eqSettings)
        EchoSettingsTab.Karaoke -> cur.copy(karaokeSettings = def.karaokeSettings)
        EchoSettingsTab.Lyrics -> cur.copy(lyricsSettings = def.lyricsSettings)
    }
}

@Composable
private fun SettingsChoicePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) EchoColors.EchoPurple else Color(0x22FFFFFF))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            text = label,
            style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
            color = EchoColors.White,
        )
    }
}

@Composable
private fun SettingsActionButton(
    label: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .height(38.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (accent) EchoColors.EchoPurple else Color(0x24FFFFFF))
            .border(1.dp, if (accent) EchoColors.EchoPurple else EchoColors.GlassBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium),
            color = EchoColors.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun GlassSliderRow(
    label: String,
    valueText: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    val span = (valueRange.endInclusive - valueRange.start).coerceAtLeast(0.0001f)
    val clamped = value.coerceIn(valueRange.start, valueRange.endInclusive)
    val fraction = ((clamped - valueRange.start) / span).coerceIn(0f, 1f)
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)

    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(fraction) }
    var dragVelocity by remember { mutableFloatStateOf(0f) }

    val displayedFraction = if (isDragging) dragFraction else fraction
    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 11.dp else 8.dp,
        animationSpec = EchoMotion.SpatialDpSpring,
        label = "tunerTrackHeight",
    )
    val thumbProgress by animateFloatAsState(
        targetValue = if (isDragging) 1f else 0f,
        animationSpec = EchoMotion.BouncyFloatSpring,
        label = "tunerThumbProgress",
    )
    val stretchX by animateFloatAsState(
        targetValue = if (isDragging) (1f + (dragVelocity / 18f).coerceAtMost(0.14f)) else 1f,
        animationSpec = EchoMotion.PressSpring,
        label = "tunerStretchX",
    )
    val stretchY = 1f / sqrt(stretchX)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.White.copy(alpha = 0.9f),
            )
            Text(
                text = valueText,
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.TextSecondary,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(valueRange) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        var lastX = down.position.x
                        val initialFrac = (down.position.x / width).coerceIn(0f, 1f)
                        dragFraction = initialFrac
                        dragVelocity = 0f
                        isDragging = true
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnValueChange(valueRange.start + initialFrac * span)

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    if (change != null && !change.isConsumed) change.consume()
                                    break
                                }
                                val dx = (change.position.x - lastX) / density.density
                                lastX = change.position.x
                                dragVelocity = (dragVelocity * 0.65f) + (abs(dx) * 0.35f)
                                val frac = (change.position.x / width).coerceIn(0f, 1f)
                                dragFraction = frac
                                currentOnValueChange(valueRange.start + frac * span)
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        } finally {
                            isDragging = false
                            dragVelocity = 0f
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            val cornerRadius = trackHeight / 2f
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(cornerRadius))
                    .background(Color(0x33FFFFFF)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(displayedFraction.coerceAtLeast(0.02f))
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(cornerRadius))
                        .background(EchoColors.EchoPurple),
                )
            }

            if (thumbProgress < 0.99f) {
                val knobPx = with(density) { 12.dp.roundToPx() }
                val knobXPx = ((displayedFraction * trackWidthPx).roundToInt() - knobPx / 2)
                    .coerceIn(0, (trackWidthPx - knobPx).coerceAtLeast(0))
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(knobXPx, 0) }
                        .size(12.dp)
                        .graphicsLayer { alpha = (1f - thumbProgress).coerceIn(0f, 1f) }
                        .clip(CircleShape)
                        .background(EchoColors.White),
                )
            }

            if (thumbProgress > 0.01f) {
                val thumbWidthPx = with(density) { 30.dp.roundToPx() }
                val thumbXPx = ((displayedFraction * trackWidthPx).roundToInt() - thumbWidthPx / 2)
                    .coerceIn(0, (trackWidthPx - thumbWidthPx).coerceAtLeast(0))
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterStart)
                        .offset { IntOffset(thumbXPx, 0) }
                        .width(30.dp)
                        .height(20.dp)
                        .graphicsLayer {
                            scaleX = (0.5f + 0.5f * thumbProgress) * stretchX
                            scaleY = (0.5f + 0.5f * thumbProgress) * stretchY
                            alpha = thumbProgress
                        }
                        .staticGlass(
                            shape = RoundedCornerShape(10.dp),
                            tint = Color(0x2EFFFFFF),
                        ),
                )
            }
        }
    }
}

@Composable
private fun EchoPillSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    val trackColor = if (checked) EchoColors.White else Color(0x40FFFFFF)
    val thumbColor = if (checked) Color(0xFF1A2044) else EchoColors.White
    Box(
        modifier = Modifier
            .width(30.dp)
            .height(17.dp)
            .clip(RoundedCornerShape(50))
            .background(trackColor)
            .border(1.dp, EchoColors.White.copy(alpha = 0.7f), RoundedCornerShape(50))
            .clickable(onClick = onCheckedChange)
            .padding(2.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(
            modifier = Modifier
                .offset(x = if (checked) 13.dp else 0.dp)
                .size(13.dp)
                .clip(CircleShape)
                .background(thumbColor),
        )
    }
}

@Composable
private fun SeekbarHuePickerRow(
    selectedRgba: UInt,
    onHueSelected: (UInt) -> Unit,
) {
    val hueDeg = colorToHueDeg(selectedRgba)
    val fraction = (hueDeg / 360f).coerceIn(0f, 1f)
    val density = LocalDensity.current
    val currentOnHueSelected by rememberUpdatedState(onHueSelected)
    var trackWidthPx by remember { mutableIntStateOf(1) }
    var isDragging by remember { mutableStateOf(false) }
    var dragFrac by remember { mutableFloatStateOf(fraction) }
    val displayedFrac = if (isDragging) dragFrac else fraction
    val rainbowColors = remember {
        listOf(
            Color(0xFFFF3B30),
            Color(0xFFFFCC00),
            Color(0xFF34C759),
            Color(0xFF00C7BE),
            Color(0xFF007AFF),
            Color(0xFFAF52DE),
            Color(0xFFFF3B30),
        )
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Custom Hue",
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.White.copy(alpha = 0.9f),
            )
            Text(
                text = "${(displayedFrac * 360f).roundToInt()}°",
                style = EchoTextStyles.SettingsItem.copy(fontSize = 11.sp),
                color = EchoColors.TextSecondary,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(28.dp)
                .onSizeChanged { trackWidthPx = it.width.coerceAtLeast(1) }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val width = size.width.toFloat().coerceAtLeast(1f)
                        val initFrac = (down.position.x / width).coerceIn(0f, 1f)
                        dragFrac = initFrac
                        isDragging = true
                        currentOnHueSelected(hueDegToRgbaUInt(initFrac * 360f))

                        try {
                            while (true) {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: event.changes.firstOrNull()
                                if (change == null || !change.pressed) {
                                    if (change != null && !change.isConsumed) change.consume()
                                    break
                                }
                                val frac = (change.position.x / width).coerceIn(0f, 1f)
                                dragFrac = frac
                                currentOnHueSelected(hueDegToRgbaUInt(frac * 360f))
                                if (change.positionChanged()) {
                                    change.consume()
                                }
                            }
                        } finally {
                            isDragging = false
                        }
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(rainbowColors)),
            )
            val thumbPx = with(density) { 16.dp.roundToPx() }
            val thumbXPx = ((displayedFrac * trackWidthPx).roundToInt() - thumbPx / 2)
                .coerceIn(0, (trackWidthPx - thumbPx).coerceAtLeast(0))
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbXPx, 0) }
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(rgbaUIntToColor(hueDegToRgbaUInt(displayedFrac * 360f)))
                    .border(2.dp, EchoColors.White, CircleShape),
            )
        }
    }
}

@Composable
private fun EchoCheckboxRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
    subtitle: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onToggle)
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (checked) EchoColors.EchoPurple else Color(0x1AFFFFFF))
                .border(
                    width = 1.dp,
                    color = if (checked) EchoColors.EchoPurple else EchoColors.GlassBorder,
                    shape = RoundedCornerShape(6.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = EchoColors.White,
                    modifier = Modifier.size(13.dp),
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp),
                color = EchoColors.White,
            )
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = EchoTextStyles.SettingsItem.copy(fontSize = 10.sp),
                    color = EchoColors.TextSecondary,
                )
            }
        }
    }
}

@Composable
private fun SettingsToggleRow(
    label: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggle,
            )
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = EchoTextStyles.SettingsItem.copy(fontSize = 13.sp),
            color = EchoColors.TextSecondary,
            modifier = Modifier.weight(1f).padding(end = 10.dp),
        )
        EchoPillSwitch(checked = checked, onCheckedChange = onToggle)
    }
}

private fun eqPresetBands(preset: EqPreset, current: List<Float>): List<Float> = when (preset) {
    EqPreset.FLAT -> List(10) { 0f }
    EqPreset.BASS_BOOST -> listOf(6f, 5f, 3.5f, 1.5f, 0f, 0f, 0f, 0.5f, 1f, 1f)
    EqPreset.VOCAL -> listOf(-2f, -1.5f, -0.5f, 1.5f, 3.5f, 4.5f, 4f, 2.5f, 1f, 0f)
    EqPreset.TREBLE_BOOST -> listOf(0f, 0f, 0f, 0f, 0.5f, 1.5f, 3f, 4.5f, 5.5f, 6f)
    EqPreset.ACOUSTIC -> listOf(2.5f, 2f, 1f, 0.5f, 1.5f, 2f, 2.5f, 3f, 2.5f, 1.5f)
    EqPreset.ELECTRONIC -> listOf(4.5f, 4f, 1.5f, 0f, -1.5f, 0.5f, 2f, 3.5f, 4.5f, 5f)
    EqPreset.CUSTOM -> current.ifEmpty { List(10) { 0f } }
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun SettingsScreenPreview() {
    EchoTheme {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(EchoColors.Black),
        ) {
            Image(
                painter = painterResource(R.drawable.art_bg_mesh),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            SettingsScreen(
                sections = FakeData.settingsSections,
                expandedIds = mapOf("general" to true),
                toggles = mapOf("general" to true),
                onToggleExpand = {},
                onToggleSetting = {},
            )
        }
    }
}
