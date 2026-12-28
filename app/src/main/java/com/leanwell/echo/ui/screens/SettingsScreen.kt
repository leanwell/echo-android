package com.leanwell.echo.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.IntrinsicSize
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
import com.leanwell.echo.ui.theme.InterFontFamily
import com.leanwell.echo.ui.theme.EchoTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uniffi.echo_core.AppSettings
import uniffi.echo_core.AudioFocusMode
import uniffi.echo_core.AudioQuality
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

private val SettingsCardBg = Color(0xFF1C1C1E)
private val SettingsGreen = Color(0xFF34C759)
private val SettingsHairline = Color(0xFFFFFFFF).copy(alpha = 0.08f)

private enum class SettingsPage(val title: String, val tab: EchoSettingsTab? = null) {
    Home("Settings"),
    General("General", EchoSettingsTab.General),
    Look("Look & Shaders", EchoSettingsTab.Look),
    Motion("Motion & Transitions", EchoSettingsTab.Motion),
    Audio("Audio & Crossfade", EchoSettingsTab.Audio),
    Equalizer("Equalizer", EchoSettingsTab.Equalizer),
    Karaoke("Karaoke & Vocal Removal", EchoSettingsTab.Karaoke),
    Lyrics("Lyrics & Translations", EchoSettingsTab.Lyrics),
    Backup("Backup & Reset"),
    CrashReports("Crash Reports"),
    About("About"),
}

private data class SettingsSearchEntry(
    val title: String,
    val subtitle: String,
    val page: SettingsPage,
)

private val AllSettingsSearchEntries = listOf(
    SettingsSearchEntry("Offline Mode", "Play downloaded songs only", SettingsPage.Home),
    SettingsSearchEntry("Audio Focus", "Pause, duck, or ignore other apps", SettingsPage.Home),
    SettingsSearchEntry("Sync Volume with Device", "Control system media volume directly", SettingsPage.Home),
    SettingsSearchEntry("Rotating Album Art", "Spin mini-player disc while playing", SettingsPage.Home),
    SettingsSearchEntry("Streaming Quality", "Auto, High, Medium, Data Saver", SettingsPage.Home),
    SettingsSearchEntry("Download Quality", "High, Medium, Data Saver", SettingsPage.Home),
    SettingsSearchEntry("Auto-Radio Queue", "Continue playing similar tracks", SettingsPage.Home),
    SettingsSearchEntry("Game Mode", "Minimal AMOLED backdrop", SettingsPage.General),
    SettingsSearchEntry("Include YouTube Videos", "Show videos in search results", SettingsPage.General),
    SettingsSearchEntry("Allow Explicit Content", "Show explicit songs in search", SettingsPage.General),
    SettingsSearchEntry("Animated Album Art", "Motion cover art loops", SettingsPage.General),
    SettingsSearchEntry("Temporary Files & Cache", "View size and clear cache", SettingsPage.General),
    SettingsSearchEntry("Backdrop Opacity & Blur", "Shaders, warp, saturation, dithering", SettingsPage.Look),
    SettingsSearchEntry("Seekbar Color", "Match album art or custom hue", SettingsPage.Look),
    SettingsSearchEntry("Glass Top Picks Cards", "Translucent home cards", SettingsPage.Look),
    SettingsSearchEntry("UI Fluidness & Curves", "Animation speed and spring feel", SettingsPage.Motion),
    SettingsSearchEntry("Cover Transitions", "Portrait, full-bleed, landscape", SettingsPage.Motion),
    SettingsSearchEntry("Audio Reactive Shaders", "Beat threshold and pulse boost", SettingsPage.Audio),
    SettingsSearchEntry("Crossfade Songs", "Smooth transition duration", SettingsPage.Audio),
    SettingsSearchEntry("Sleep Timer", "Auto-pause after duration", SettingsPage.Audio),
    SettingsSearchEntry("10-Band Equalizer", "Presets, intensity, frequency sliders", SettingsPage.Equalizer),
    SettingsSearchEntry("Karaoke & Vocal Removal", "Phase, Spectral, YTM Instrumental, AI Stem", SettingsPage.Karaoke),
    SettingsSearchEntry("Lyrics Theme & Glow", "Spotlight, Apple Music, Lucid, HDR", SettingsPage.Lyrics),
    SettingsSearchEntry("Translate & Romanize Lyrics", "Target language & script", SettingsPage.Lyrics),
    SettingsSearchEntry("Lyric Source Priority", "Unison, BetterLyrics, LRCLIB, NetEase, YTM", SettingsPage.Lyrics),
    SettingsSearchEntry("About Echo", "Version, updates, license, credits", SettingsPage.About),
    SettingsSearchEntry("Backup & Reset", "Export or import settings JSON", SettingsPage.Backup),
    SettingsSearchEntry("Crash Reports", "View, copy, share, or clear local crash logs", SettingsPage.CrashReports),
    SettingsSearchEntry("Timing Offset", "Fine-tune lyric sync", SettingsPage.Lyrics),
)

private enum class SettingsPickerSheet {
    AudioFocus,
    StreamQuality,
    DownloadQuality,
    License,
    Credits,
    PortraitTransition,
    FullBleedTransition,
    LandscapeTransition,
    SleepTimer,
    EqPreset,
    KaraokeMethod,
    LyricsTheme,
    LyricsLang,
    LyricsAlign,
    LyricsFontSize,
    LyricsLineGap,
    LyricsBounce,
}

private fun audioFocusLabel(mode: AudioFocusMode): String = when (mode) {
    AudioFocusMode.PAUSE -> "Pause"
    AudioFocusMode.DUCK -> "Duck"
    AudioFocusMode.IGNORE -> "Ignore"
}

private fun audioFocusDescription(mode: AudioFocusMode): String = when (mode) {
    AudioFocusMode.PAUSE -> "Pause playback completely when TikTok, YouTube, or other apps play audio."
    AudioFocusMode.DUCK -> "Temporarily lower Echo's volume while other apps play audio."
    AudioFocusMode.IGNORE -> "Keep playing at full volume regardless of other apps."
}

private fun audioQualityLabel(q: AudioQuality): String = when (q) {
    AudioQuality.AUTO -> "Auto"
    AudioQuality.HIGH -> "High"
    AudioQuality.MEDIUM -> "Medium"
    AudioQuality.DATA_SAVER -> "Data Saver"
}

private fun audioQualityDescription(q: AudioQuality): String = when (q) {
    AudioQuality.AUTO -> "Adapts to your connection · ~40–70 MB/hr"
    AudioQuality.HIGH -> "256 kbps best fidelity · ~115 MB/hr (~6.5 MB/song)"
    AudioQuality.MEDIUM -> "128 kbps balanced · ~58 MB/hr (~3.3 MB/song)"
    AudioQuality.DATA_SAVER -> "64 kbps low data · ~29 MB/hr (~1.6 MB/song)"
}

private fun nextAudioFocusMode(mode: AudioFocusMode): AudioFocusMode = when (mode) {
    AudioFocusMode.PAUSE -> AudioFocusMode.DUCK
    AudioFocusMode.DUCK -> AudioFocusMode.IGNORE
    AudioFocusMode.IGNORE -> AudioFocusMode.PAUSE
}

private fun nextAudioQuality(q: AudioQuality): AudioQuality = when (q) {
    AudioQuality.AUTO -> AudioQuality.HIGH
    AudioQuality.HIGH -> AudioQuality.MEDIUM
    AudioQuality.MEDIUM -> AudioQuality.DATA_SAVER
    AudioQuality.DATA_SAVER -> AudioQuality.AUTO
}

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
    allowExplicitContent: Boolean = true,
    onToggleAllowExplicitContent: ((Boolean) -> Unit)? = null,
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
    currentVersionName: String = "0.2.0",
    updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    autoCheckUpdates: Boolean = true,
    hideUpdateNotifications: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null,
    onToggleAutoCheckUpdates: ((Boolean) -> Unit)? = null,
    onToggleHideUpdateNotifications: ((Boolean) -> Unit)? = null,
    onOpenReleaseUrl: ((String) -> Unit)? = null,
    rotateMiniPlayerArt: Boolean = true,
    onRotateMiniPlayerArtChange: (Boolean) -> Unit = {},
    syncVolumeWithDevice: Boolean = true,
    onSyncVolumeWithDeviceChange: (Boolean) -> Unit = {},
    profileDisplayName: String = "Echo Listener",
    profileAvatarColorIndex: Int = 0,
    profileAvatarUri: String? = null,
    profileEmoji: String? = null,
    onProfileClick: (() -> Unit)? = null,
    onBottomSheetVisibilityChange: (Boolean) -> Unit = {},
) {
    var tunerExpanded by remember { mutableStateOf(false) }
    var selectedTarget by remember { mutableStateOf(GlassTarget.Navbar) }
    var copiedNotice by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(EchoSettingsTab.General) }
    var currentPage by remember { mutableStateOf(SettingsPage.Home) }
    var activePickerSheet by remember { mutableStateOf<SettingsPickerSheet?>(null) }
    var searchQuery by remember { mutableStateOf("") }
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

    LaunchedEffect(currentPage) {
        scrollState.scrollTo(0)
    }

    LaunchedEffect(activePickerSheet) {
        onBottomSheetVisibilityChange(activePickerSheet != null)
    }

    DisposableEffect(Unit) {
        onDispose { onBottomSheetVisibilityChange(false) }
    }

    DisposableEffect(selectedTab) {
        onAudioTabVisibleChanged?.invoke(selectedTab == EchoSettingsTab.Audio)
        onDispose {
            onAudioTabVisibleChanged?.invoke(false)
        }
    }

    val params = glassConfigs.forTarget(selectedTarget)

    BackHandler(enabled = activePickerSheet != null || currentPage != SettingsPage.Home) {
        if (activePickerSheet != null) {
            activePickerSheet = null
        } else {
            currentPage = SettingsPage.Home
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scrollState)
            .statusBarsPadding()
            .padding(start = 18.dp, end = 18.dp, top = 16.dp),
    ) {
        // Liquid Glass Tuner easter egg (shown inside Look & Shaders once unlocked via 7 taps in About)
        AnimatedVisibility(visible = glassTunerUnlocked && currentPage == SettingsPage.Look) {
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

        // Header strip: Back button on sub-pages, centered title matching echo-music-settings-ui
        if (currentPage != SettingsPage.Home) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(SettingsCardBg)
                        .clickable { currentPage = SettingsPage.Home },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_chevron_left),
                        contentDescription = "Back",
                        tint = EchoColors.White,
                        modifier = Modifier.size(20.dp),
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Text(
                    text = currentPage.title,
                    style = EchoTextStyles.SectionTitle.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold),
                    color = EchoColors.White,
                    modifier = Modifier.weight(1f),
                )
                if (currentPage != SettingsPage.Backup &&
                    currentPage != SettingsPage.CrashReports &&
                    currentPage != SettingsPage.About
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0xFF2C2B30))
                            .border(0.6.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(14.dp))
                            .clickable {
                                val reset = resetTabSettings(selectedTab, effectiveSettings)
                                updateSettings(reset)
                                onShowToast?.invoke("Reset ${currentPage.title} settings")
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            text = "Reset",
                            fontFamily = InterFontFamily,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 12.sp,
                            color = Color(0xFFFB2C48),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Settings",
                    style = EchoTextStyles.SectionTitle.copy(fontSize = 34.sp, fontWeight = FontWeight.Bold),
                    color = EchoColors.White,
                )
                if (onProfileClick != null) {
                    com.leanwell.echo.ui.components.ProfileAvatarCircle(
                        displayName = profileDisplayName,
                        colorIndex = profileAvatarColorIndex,
                        avatarUri = profileAvatarUri,
                        avatarEmoji = profileEmoji,
                        sizeDp = 36,
                        onClick = onProfileClick,
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))

            // Search bar (from settings to organize screenshot)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SettingsCardBg)
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = "Search settings",
                    tint = EchoColors.TextSecondary,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                androidx.compose.foundation.text.BasicTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    singleLine = true,
                    textStyle = EchoTextStyles.SettingsItem.copy(color = EchoColors.White, fontSize = 15.sp),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(SettingsGreen),
                    decorationBox = { inner ->
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search settings",
                                style = EchoTextStyles.SettingsItem.copy(fontSize = 15.sp),
                                color = EchoColors.TextSecondary,
                            )
                        }
                        inner()
                    },
                    modifier = Modifier.weight(1f),
                )
                if (searchQuery.isNotEmpty()) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Clear search",
                        tint = EchoColors.TextSecondary,
                        modifier = Modifier
                            .size(16.dp)
                            .clickable { searchQuery = "" },
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))

            val trimmedQuery = searchQuery.trim()
            if (trimmedQuery.isNotEmpty()) {
                val matches = AllSettingsSearchEntries.filter {
                    it.title.contains(trimmedQuery, ignoreCase = true) ||
                        it.subtitle.contains(trimmedQuery, ignoreCase = true)
                }
                SettingsGroupCard(header = "Search Results") {
                    if (matches.isEmpty()) {
                        Text(
                            text = "No matching settings",
                            style = EchoTextStyles.SettingsItem.copy(fontSize = 14.sp),
                            color = EchoColors.TextSecondary,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                        )
                    } else {
                        matches.forEachIndexed { idx, entry ->
                            SettingsNavRow(
                                label = entry.title,
                                value = entry.page.title.takeIf { entry.page != SettingsPage.Home } ?: "Top",
                                showDivider = idx < matches.lastIndex,
                                onClick = {
                                    if (entry.page != SettingsPage.Home) {
                                        entry.page.tab?.let { selectedTab = it }
                                        currentPage = entry.page
                                    } else {
                                        searchQuery = ""
                                    }
                                },
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(120.dp))
                return@Column
            }

            // 1. Playback & Audio (clean grouped list — no quick-toggle tab strip)
            SettingsGroupCard(
                header = "Playback & Audio",
                footer = "Audio Focus controls whether Echo pauses, lowers volume, or keeps playing when apps like TikTok or YouTube play sound.",
            ) {
                SettingsNavRow(
                    label = "Audio Focus",
                    value = audioFocusLabel(effectiveSettings.audioFocusMode),
                    showDivider = true,
                    onClick = { activePickerSheet = SettingsPickerSheet.AudioFocus },
                )
                SettingsGroupToggleRow(
                    label = "Sync Volume with Device",
                    checked = syncVolumeWithDevice,
                    showDivider = true,
                    onToggle = { onSyncVolumeWithDeviceChange(!syncVolumeWithDevice) },
                )
                SettingsGroupToggleRow(
                    label = "Auto-Radio Queue",
                    checked = effectiveSettings.radioEnabled,
                    showDivider = true,
                    onToggle = { updateSettings(effectiveSettings.copy(radioEnabled = !effectiveSettings.radioEnabled)) },
                )
                SettingsNavRow(
                    label = "Audio & Crossfade",
                    value = if (effectiveSettings.crossfadeEnabled) "On" else "Off",
                    showDivider = true,
                    onClick = {
                        selectedTab = EchoSettingsTab.Audio
                        currentPage = SettingsPage.Audio
                    },
                )
                SettingsNavRow(
                    label = "EQ",
                    value = if (effectiveSettings.eqSettings.enabled) effectiveSettings.eqSettings.preset.name.lowercase().replaceFirstChar { it.uppercase() } else "Off",
                    showDivider = true,
                    onClick = {
                        selectedTab = EchoSettingsTab.Equalizer
                        currentPage = SettingsPage.Equalizer
                    },
                )
                SettingsNavRow(
                    label = "Karaoke & Vocal Removal",
                    value = if (effectiveSettings.karaokeSettings.enabled) "On" else "Off",
                    showDivider = false,
                    onClick = {
                        selectedTab = EchoSettingsTab.Karaoke
                        currentPage = SettingsPage.Karaoke
                    },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 2. Content & Display
            SettingsGroupCard(header = "Content & Display") {
                SettingsGroupToggleRow(
                    label = "Shaders & Ambient Backdrop",
                    checked = effectiveSettings.shaderSettings.enabled,
                    showDivider = true,
                    onToggle = {
                        val nextEnabled = !effectiveSettings.shaderSettings.enabled
                        if (appSettings == null) onToggleSetting("general")
                        updateSettings(
                            effectiveSettings.copy(
                                shaderSettings = effectiveSettings.shaderSettings.copy(enabled = nextEnabled),
                            ),
                        )
                    },
                )
                SettingsGroupToggleRow(
                    label = "Album Art Shader on Home",
                    checked = effectiveSettings.shaderSettings.showOnBrowsePages,
                    showDivider = true,
                    onToggle = {
                        val nextBrowse = !effectiveSettings.shaderSettings.showOnBrowsePages
                        if (appSettings == null) onToggleSetting("look")
                        updateSettings(
                            effectiveSettings.copy(
                                shaderSettings = effectiveSettings.shaderSettings.copy(
                                    showOnBrowsePages = nextBrowse,
                                    enabled = if (nextBrowse) true else effectiveSettings.shaderSettings.enabled,
                                ),
                            ),
                        )
                    },
                )
                SettingsGroupToggleRow(
                    label = "Game Mode (Minimal AMOLED)",
                    checked = effectiveSettings.gameMode,
                    showDivider = true,
                    onToggle = { updateSettings(effectiveSettings.copy(gameMode = !effectiveSettings.gameMode)) },
                )
                SettingsGroupToggleRow(
                    label = "Rotating Mini-Player Album Art",
                    checked = rotateMiniPlayerArt,
                    showDivider = true,
                    onToggle = { onRotateMiniPlayerArtChange(!rotateMiniPlayerArt) },
                )
                SettingsGroupToggleRow(
                    label = "Include YouTube Videos",
                    checked = effectiveSettings.includeYoutubeVideos,
                    showDivider = true,
                    onToggle = { updateSettings(effectiveSettings.copy(includeYoutubeVideos = !effectiveSettings.includeYoutubeVideos)) },
                )
                SettingsGroupToggleRow(
                    label = "Allow Explicit Content",
                    checked = allowExplicitContent,
                    showDivider = true,
                    onToggle = { onToggleAllowExplicitContent?.invoke(!allowExplicitContent) },
                )
                SettingsGroupToggleRow(
                    label = "Animated Album Art",
                    checked = effectiveSettings.shaderSettings.animatedCoverArt,
                    showDivider = true,
                    onToggle = {
                        updateSettings(
                            effectiveSettings.copy(
                                shaderSettings = effectiveSettings.shaderSettings.copy(
                                    animatedCoverArt = !effectiveSettings.shaderSettings.animatedCoverArt,
                                ),
                            ),
                        )
                    },
                )
                SettingsNavRow(
                    label = "General & Storage",
                    value = null,
                    showDivider = true,
                    onClick = {
                        selectedTab = EchoSettingsTab.General
                        currentPage = SettingsPage.General
                    },
                )
                SettingsNavRow(
                    label = "Look & Shaders",
                    value = null,
                    showDivider = true,
                    onClick = {
                        selectedTab = EchoSettingsTab.Look
                        currentPage = SettingsPage.Look
                    },
                )
                SettingsNavRow(
                    label = "Motion & Transitions",
                    value = null,
                    showDivider = false,
                    onClick = {
                        selectedTab = EchoSettingsTab.Motion
                        currentPage = SettingsPage.Motion
                    },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 3. Lyrics
            SettingsGroupCard(header = "Lyrics") {
                SettingsNavRow(
                    label = "Appearance, Translation & Sources",
                    value = if (effectiveSettings.lyricsSettings.translateLyrics) effectiveSettings.lyricsSettings.translationLang.uppercase() else null,
                    showDivider = false,
                    onClick = {
                        selectedTab = EchoSettingsTab.Lyrics
                        currentPage = SettingsPage.Lyrics
                    },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 4. Data-Saving & Offline
            val totalCacheMb = ((storageStats?.audioBytes?.toLong() ?: 0L) +
                (storageStats?.stemsBytes?.toLong() ?: 0L) +
                (storageStats?.motionBytes?.toLong() ?: 0L)) / (1024f * 1024f)
            SettingsGroupCard(
                header = "Data-Saving & Offline",
                footer = "In Offline Mode, Echo only plays downloaded songs and skips streaming/network lookups.",
            ) {
                SettingsGroupToggleRow(
                    label = "Offline Mode",
                    checked = effectiveSettings.offlineMode,
                    showDivider = true,
                    onToggle = { updateSettings(effectiveSettings.copy(offlineMode = !effectiveSettings.offlineMode)) },
                )
                SettingsNavRow(
                    label = "Streaming Quality",
                    value = audioQualityLabel(effectiveSettings.streamQuality),
                    showDivider = true,
                    onClick = { activePickerSheet = SettingsPickerSheet.StreamQuality },
                )
                SettingsNavRow(
                    label = "Download Quality",
                    value = audioQualityLabel(effectiveSettings.downloadQuality),
                    showDivider = true,
                    onClick = { activePickerSheet = SettingsPickerSheet.DownloadQuality },
                )
                SettingsNavRow(
                    label = "Clear Temporary Cache",
                    value = String.format(Locale.US, "%.1f MB", totalCacheMb),
                    showDivider = false,
                    onClick = { onClearCache?.invoke() },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            // 5. General & Support (dedicated About button + Backup & Reset)
            val showAboutDot = updateCheckState is UpdateCheckState.Available && !hideUpdateNotifications
            val crashReportCount = remember(currentPage) {
                com.leanwell.echo.data.CrashReportStore.listReports(context).size
            }
            SettingsGroupCard(header = "Support & About") {
                SettingsNavRow(
                    label = "Backup & Reset",
                    value = null,
                    showDivider = true,
                    onClick = { currentPage = SettingsPage.Backup },
                )
                SettingsNavRow(
                    label = "Crash Reports",
                    value = if (crashReportCount > 0) "$crashReportCount" else null,
                    showDivider = true,
                    onClick = { currentPage = SettingsPage.CrashReports },
                )
                SettingsNavRow(
                    label = "About",
                    value = if (showAboutDot) "Update" else "v$currentVersionName",
                    showDivider = false,
                    onClick = { currentPage = SettingsPage.About },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }

        // Sub-page active panel (shown when user drills into any category)
        if (currentPage != SettingsPage.Home &&
            currentPage != SettingsPage.Backup &&
            currentPage != SettingsPage.CrashReports &&
            currentPage != SettingsPage.About
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(SettingsCardBg)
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
                        onOpenPicker = { activePickerSheet = it },
                    )
                    EchoSettingsTab.Audio -> AudioTabContent(
                        settings = effectiveSettings,
                        audioLevel = audioLevel,
                        beatPulse = beatPulse,
                        onUpdate = updateSettings,
                        sleepTimerOption = sleepTimerOption,
                        sleepTimerRemainingMs = sleepTimerRemainingMs,
                        onOpenSleepTimerPicker = { activePickerSheet = SettingsPickerSheet.SleepTimer },
                    )
                    EchoSettingsTab.Equalizer -> EqTabContent(
                        settings = effectiveSettings,
                        onUpdate = updateSettings,
                        onOpenPresetPicker = { activePickerSheet = SettingsPickerSheet.EqPreset },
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
                        onOpenMethodPicker = { activePickerSheet = SettingsPickerSheet.KaraokeMethod },
                    )
                    EchoSettingsTab.Lyrics -> LyricsTabContent(
                        settings = effectiveSettings,
                        onUpdate = updateSettings,
                        onRefreshLyrics = onRefreshLyrics,
                        onOpenPicker = { activePickerSheet = it },
                    )
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }

        if (currentPage == SettingsPage.Backup) {
            var lastBackupTs by remember {
                mutableLongStateOf(com.leanwell.echo.data.EchoUiPrefs.getLastBackupTimestampMs(context))
            }
            var lastBackupAction by remember {
                mutableStateOf(com.leanwell.echo.data.EchoUiPrefs.getLastBackupAction(context))
            }
            val lastSavedText = remember(lastBackupTs, lastBackupAction) {
                if (lastBackupTs > 0L) {
                    val fmt = java.text.SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US)
                    val stamp = fmt.format(java.util.Date(lastBackupTs))
                    if (!lastBackupAction.isNullOrBlank()) "$stamp ($lastBackupAction)" else stamp
                } else {
                    "Never"
                }
            }

            SettingsGroupCard(
                header = "Backup & Restore",
                footer = "Export copies your Echo preferences JSON to the clipboard. Import restores settings from the clipboard.",
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "Last Saved",
                        style = EchoTextStyles.SettingsItem.copy(fontSize = 16.sp, fontWeight = FontWeight.Normal),
                        color = EchoColors.White,
                    )
                    Text(
                        text = lastSavedText,
                        style = EchoTextStyles.SettingsItem.copy(fontSize = 13.sp),
                        color = Color(0xFF8E8E93),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(start = 12.dp),
                    )
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp)
                        .height(0.5.dp)
                        .background(SettingsHairline),
                )
                SettingsNavRow(
                    label = "Export Settings",
                    value = "Copy JSON",
                    showDivider = true,
                    onClick = {
                        val json = SettingsJsonCodec.exportAppSettingsJson(effectiveSettings)
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        cm.setPrimaryClip(ClipData.newPlainText("Echo Preferences JSON", json))
                        val now = System.currentTimeMillis()
                        com.leanwell.echo.data.EchoUiPrefs.saveLastBackupEvent(context, "Exported", now)
                        lastBackupTs = now
                        lastBackupAction = "Exported"
                        onExportJson?.invoke("Settings copied to clipboard")
                    },
                )
                SettingsNavRow(
                    label = "Import Settings",
                    value = "From clipboard",
                    showDivider = false,
                    onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        val text = cm.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                        if (text.isBlank()) {
                            onImportJson?.invoke("Clipboard is empty")
                        } else {
                            val res = SettingsJsonCodec.importAppSettingsJson(text, effectiveSettings)
                            res.onSuccess { parsed ->
                                updateSettings(parsed)
                                val now = System.currentTimeMillis()
                                com.leanwell.echo.data.EchoUiPrefs.saveLastBackupEvent(context, "Imported", now)
                                lastBackupTs = now
                                lastBackupAction = "Imported"
                                onImportJson?.invoke("Imported settings from clipboard")
                            }.onFailure { err ->
                                onImportJson?.invoke("Invalid settings JSON: ${err.message ?: "parse error"}")
                            }
                        }
                    },
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            SettingsGroupCard(
                header = "Reset",
                footer = "Restores all Echo settings to their default values.",
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val reset = SettingsJsonCodec.defaultAppSettings(radioEnabled = effectiveSettings.radioEnabled)
                            updateSettings(reset)
                            val now = System.currentTimeMillis()
                            com.leanwell.echo.data.EchoUiPrefs.saveLastBackupEvent(context, "Reset", now)
                            lastBackupTs = now
                            lastBackupAction = "Reset"
                            onResetSettings?.invoke("Reset all defaults")
                        }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_trash),
                        contentDescription = null,
                        tint = Color(0xFFF7313E),
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "Reset All Settings",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Medium,
                        fontSize = 16.sp,
                        color = Color(0xFFF7313E),
                    )
                }
            }
            Spacer(modifier = Modifier.height(18.dp))
        }

        if (currentPage == SettingsPage.CrashReports) {
            var reports by remember {
                mutableStateOf(com.leanwell.echo.data.CrashReportStore.listReports(context))
            }
            var expandedFileName by remember { mutableStateOf<String?>(null) }
            val dateFmt = remember { java.text.SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US) }

            SettingsGroupCard(
                header = "Local Crash Logs",
                footer = "Crash reports are stored strictly on this device. Nothing is sent automatically.",
            ) {
                if (reports.isEmpty()) {
                    Text(
                        text = "No crash reports recorded.",
                        style = EchoTextStyles.SettingsItem.copy(fontSize = 14.sp, fontWeight = FontWeight.Normal),
                        color = Color(0xFF8E8E93),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 18.dp),
                    )
                } else {
                    reports.forEachIndexed { idx, report ->
                        val isExpanded = expandedFileName == report.fileName
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    expandedFileName = if (isExpanded) null else report.fileName
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = report.source,
                                    style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                    color = if (report.source.equals("Rust", ignoreCase = true)) {
                                        Color(0xFFFF9F0A)
                                    } else {
                                        Color(0xFFFB2C48)
                                    },
                                )
                                Text(
                                    text = dateFmt.format(java.util.Date(report.timestampMs)),
                                    style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp, fontWeight = FontWeight.Normal),
                                    color = Color(0xFF8E8E93),
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = report.summary,
                                style = EchoTextStyles.SettingsItem.copy(fontSize = 14.sp, fontWeight = FontWeight.Normal),
                                color = EchoColors.White,
                                maxLines = if (isExpanded) Int.MAX_VALUE else 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (isExpanded) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = report.content.trimEnd(),
                                    fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    lineHeight = 15.sp,
                                    color = Color.White.copy(alpha = 0.78f),
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Copy",
                                        style = EchoTextStyles.SettingsItem.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                        color = Color(0xFF0A84FF),
                                        modifier = Modifier.clickable {
                                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                            cm.setPrimaryClip(ClipData.newPlainText("Echo Crash Report", report.content))
                                            onShowToast?.invoke("Copied crash report")
                                        },
                                    )
                                    Text(
                                        text = "Share",
                                        style = EchoTextStyles.SettingsItem.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                        color = Color(0xFF0A84FF),
                                        modifier = Modifier.clickable {
                                            val sendIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(android.content.Intent.EXTRA_SUBJECT, "Echo Crash Report (${report.source})")
                                                putExtra(android.content.Intent.EXTRA_TEXT, report.content)
                                            }
                                            context.startActivity(android.content.Intent.createChooser(sendIntent, "Share Crash Report"))
                                        },
                                    )
                                    Text(
                                        text = "Delete",
                                        style = EchoTextStyles.SettingsItem.copy(fontSize = 13.sp, fontWeight = FontWeight.Medium),
                                        color = Color(0xFFFF453A),
                                        modifier = Modifier.clickable {
                                            com.leanwell.echo.data.CrashReportStore.deleteReport(context, report.fileName)
                                            reports = com.leanwell.echo.data.CrashReportStore.listReports(context)
                                            if (expandedFileName == report.fileName) expandedFileName = null
                                            onShowToast?.invoke("Deleted crash report")
                                        },
                                    )
                                }
                            }
                        }
                        if (idx < reports.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp)
                                    .height(0.5.dp)
                                    .background(Color.White.copy(alpha = 0.08f)),
                            )
                        }
                    }
                }
            }

            if (reports.isNotEmpty()) {
                Spacer(modifier = Modifier.height(14.dp))
                SettingsGroupCard(header = null) {
                    Text(
                        text = "Clear All Crash Reports",
                        style = EchoTextStyles.SettingsItem.copy(fontSize = 15.sp, fontWeight = FontWeight.Medium),
                        color = Color(0xFFFF453A),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                com.leanwell.echo.data.CrashReportStore.clearAll(context)
                                reports = emptyList()
                                expandedFileName = null
                                onShowToast?.invoke("Cleared all crash reports")
                            }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                    )
                }
            }
        }

        if (currentPage == SettingsPage.About) {
        // Dedicated About & Updates Section (accessible from Settings -> About)
        val showAboutBadge = updateCheckState is UpdateCheckState.Available && !hideUpdateNotifications
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(SettingsCardBg)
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
                onOpenLicense = { activePickerSheet = SettingsPickerSheet.License },
                onOpenCredits = { activePickerSheet = SettingsPickerSheet.Credits },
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
                                selectedTab = EchoSettingsTab.Look
                                currentPage = SettingsPage.Look
                                onShowToast?.invoke("Liquid Glass Tuner unlocked in Look & Shaders!")
                            }
                        }
                    } else if (nextCount >= 7) {
                        logoTapCount = 0
                        tunerExpanded = true
                        selectedTab = EchoSettingsTab.Look
                        currentPage = SettingsPage.Look
                        onShowToast?.invoke("Opened Liquid Glass Tuner in Look & Shaders")
                    }
                },
            )
        }
        }

        Spacer(modifier = Modifier.height(128.dp))
    }

    when (activePickerSheet) {
        SettingsPickerSheet.AudioFocus -> {
            var duckIntensity by remember {
                mutableFloatStateOf(com.leanwell.echo.data.EchoUiPrefs.getDuckIntensity(context))
            }
            SettingsOptionPickerSheet(
                title = "Audio Focus",
                subtitle = "Choose how Echo reacts when other apps play audio",
                options = AudioFocusMode.entries.map { mode ->
                    SettingsPickerOption(
                        label = audioFocusLabel(mode),
                        description = audioFocusDescription(mode),
                        selected = effectiveSettings.audioFocusMode == mode,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(audioFocusMode = mode))
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
                footerContent = {
                    Spacer(modifier = Modifier.height(14.dp))
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF27262C))
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = "Duck Volume Intensity",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.Medium,
                                fontSize = 14.sp,
                                color = EchoColors.White,
                            )
                            Text(
                                text = "${(duckIntensity * 100f).roundToInt()}%",
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 13.sp,
                                color = Color(0xFFFB2C48),
                            )
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Target playback volume when Duck mode is active",
                            fontFamily = InterFontFamily,
                            fontSize = 11.sp,
                            color = EchoColors.TextSecondary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        com.leanwell.echo.ui.components.EchoLiquidSlider(
                            value = duckIntensity,
                            onValueChange = { v ->
                                val clamped = v.coerceIn(0.05f, 0.75f)
                                duckIntensity = clamped
                                com.leanwell.echo.data.EchoUiPrefs.saveDuckIntensity(context, clamped)
                            },
                            valueRange = 0.05f..0.75f,
                            activeColor = EchoColors.EchoAccent,
                        )
                    }
                },
            )
        }
        SettingsPickerSheet.StreamQuality -> {
            SettingsOptionPickerSheet(
                title = "Streaming Quality",
                subtitle = "Average mobile data usage per hour of listening",
                options = AudioQuality.entries.map { q ->
                    SettingsPickerOption(
                        label = audioQualityLabel(q),
                        description = audioQualityDescription(q),
                        selected = effectiveSettings.streamQuality == q,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(streamQuality = q))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.DownloadQuality -> {
            SettingsOptionPickerSheet(
                title = "Download Quality",
                subtitle = "Average storage used per downloaded song and hour",
                options = AudioQuality.entries.map { q ->
                    SettingsPickerOption(
                        label = audioQualityLabel(q),
                        description = audioQualityDescription(q),
                        selected = effectiveSettings.downloadQuality == q,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(downloadQuality = q))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.License -> {
            com.leanwell.echo.ui.components.EchoDraggableBottomSheet(
                onDismiss = { activePickerSheet = null },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "License",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = EchoColors.White,
                        modifier = Modifier.weight(1f),
                    )
                    com.leanwell.echo.ui.components.ProfileCloseButton(onClick = { activePickerSheet = null })
                }
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF27262C))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "GNU General Public License v3.0 (GPL-3.0)",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = EchoColors.White,
                    )
                    Text(
                        text = "Echo Android is free and open-source software. You may redistribute and/or modify it under the terms of the GPL-3.0 license as published by the Free Software Foundation.",
                        fontFamily = InterFontFamily,
                        fontSize = 13.sp,
                        lineHeight = 19.sp,
                        color = EchoColors.TextSecondary,
                    )
                    Text(
                        text = "Source: github.com/leanwell/echo-android",
                        fontFamily = InterFontFamily,
                        fontSize = 12.sp,
                        color = Color(0xFFFB2C48),
                    )
                }
            }
        }
        SettingsPickerSheet.Credits -> {
            val creditItems = remember {
                listOf(
                    "Kotlin & Jetpack Compose" to "Native Android UI framework",
                    "fletchmckee/liquid" to "Real-time Liquid Glass shader refraction",
                    "Rust Core & UniFFI" to "Audio engine, storage, and lyrics bridge",
                    "RustyPipe" to "YouTube Music search & stream resolution",
                    "rodio & oboe" to "Low-latency native audio decoding & output",
                    "BetterLyrics Unison & API" to "Time-synced & word-by-word lyrics",
                    "LRCLIB & NetEase" to "Community & fallback synced lyrics",
                    "Boidu Artwork" to "Animated cover art loops (artwork.boidu.dev)",
                )
            }
            com.leanwell.echo.ui.components.EchoDraggableBottomSheet(
                onDismiss = { activePickerSheet = null },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Credits",
                        fontFamily = InterFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        color = EchoColors.White,
                        modifier = Modifier.weight(1f),
                    )
                    com.leanwell.echo.ui.components.ProfileCloseButton(onClick = { activePickerSheet = null })
                }
                Spacer(modifier = Modifier.height(14.dp))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0xFF27262C)),
                ) {
                    creditItems.forEachIndexed { idx, (title, role) ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        ) {
                            Text(
                                text = title,
                                fontFamily = InterFontFamily,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = EchoColors.White,
                            )
                            Text(
                                text = role,
                                fontFamily = InterFontFamily,
                                fontSize = 12.sp,
                                color = EchoColors.TextSecondary,
                            )
                        }
                        if (idx < creditItems.lastIndex) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp)
                                    .height(0.5.dp)
                                    .background(SettingsHairline),
                            )
                        }
                    }
                }
            }
        }
        SettingsPickerSheet.PortraitTransition -> {
            SettingsOptionPickerSheet(
                title = "Portrait Transition",
                subtitle = "Animation when switching songs in square cover layout",
                options = CoverTransitionStyle.entries.map { style ->
                    SettingsPickerOption(
                        label = style.label,
                        description = "Cover art transition style",
                        selected = portraitCoverTransition == style,
                        onSelect = {
                            onPortraitCoverTransitionChange(style)
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.FullBleedTransition -> {
            SettingsOptionPickerSheet(
                title = "Full-Bleed Transition",
                subtitle = "Animation when switching songs in full-bleed layout",
                options = CoverTransitionStyle.entries.map { style ->
                    SettingsPickerOption(
                        label = style.label,
                        description = "Cover art transition style",
                        selected = fullBleedCoverTransition == style,
                        onSelect = {
                            onFullBleedCoverTransitionChange(style)
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.LandscapeTransition -> {
            SettingsOptionPickerSheet(
                title = "Landscape Transition",
                subtitle = "Animation when switching songs in landscape mode",
                options = CoverTransitionStyle.entries.map { style ->
                    SettingsPickerOption(
                        label = style.label,
                        description = "Cover art transition style",
                        selected = landscapeCoverTransition == style,
                        onSelect = {
                            onLandscapeCoverTransitionChange(style)
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.SleepTimer -> {
            SettingsOptionPickerSheet(
                title = "Sleep Timer",
                subtitle = "Automatically pause playback after a duration",
                options = SleepTimerOption.entries.map { opt ->
                    SettingsPickerOption(
                        label = opt.label,
                        description = if (opt == SleepTimerOption.Off) "Playback continues normally" else "Echo pauses when timer completes",
                        selected = opt == sleepTimerOption,
                        onSelect = {
                            onSelectSleepTimer(opt)
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.EqPreset -> {
            val eqLabels = mapOf(
                EqPreset.FLAT to ("Flat" to "Neutral reference response"),
                EqPreset.BASS_BOOST to ("Bass Boost" to "Warm low-end punch"),
                EqPreset.VOCAL to ("Vocal" to "Clearer midrange & voices"),
                EqPreset.TREBLE_BOOST to ("Treble" to "Crisp highs & air"),
                EqPreset.ACOUSTIC to ("Acoustic" to "Natural instruments & warmth"),
                EqPreset.ELECTRONIC to ("Electronic" to "Tight bass & sparkling highs"),
                EqPreset.CUSTOM to ("Custom" to "Your manual band sliders"),
            )
            SettingsOptionPickerSheet(
                title = "Equalizer Preset",
                subtitle = "Choose a sound profile for the 10-band EQ",
                options = EqPreset.entries.filter { it != EqPreset.CUSTOM || effectiveSettings.eqSettings.preset == EqPreset.CUSTOM }.map { preset ->
                    val (label, desc) = eqLabels[preset] ?: (preset.name to "")
                    SettingsPickerOption(
                        label = label,
                        description = desc,
                        selected = preset == effectiveSettings.eqSettings.preset,
                        onSelect = {
                            if (preset != EqPreset.CUSTOM) {
                                updateSettings(
                                    effectiveSettings.copy(
                                        eqSettings = effectiveSettings.eqSettings.copy(
                                            preset = preset,
                                            bandsDb = eqPresetBands(preset, effectiveSettings.eqSettings.bandsDb),
                                        ),
                                    ),
                                )
                            }
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.KaraokeMethod -> {
            val methods = listOf(
                Triple(KaraokeMethod.HARD_PHASE_CANCEL, "Hard Phase", "Instant stereo center vocal cancellation"),
                Triple(KaraokeMethod.SPECTRAL_CENTER, "Spectral STFT", "Smoother frequency-domain suppression"),
                Triple(KaraokeMethod.YTM_INSTRUMENTAL, "YTM Instrumental", "Finds official instrumental when available"),
                Triple(KaraokeMethod.AI_STEM_SEPARATION, "AI Stem", "Highest quality on-device vocal separation"),
            )
            SettingsOptionPickerSheet(
                title = "Vocal Removal Method",
                subtitle = "Select how Karaoke isolates instrumentals",
                options = methods.map { (m, label, desc) ->
                    SettingsPickerOption(
                        label = label,
                        description = desc,
                        selected = effectiveSettings.karaokeSettings.method == m,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(karaokeSettings = effectiveSettings.karaokeSettings.copy(method = m)))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.LyricsTheme -> {
            val themes = listOf(
                LyricsTheme.DEFAULT to "Default",
                LyricsTheme.HDR to "HDR",
                LyricsTheme.SPOTLIGHT to "Spotlight",
                LyricsTheme.MINIMAL to "Minimal",
                LyricsTheme.APPLE_MUSIC to "Apple Music",
                LyricsTheme.DYNAMIC_BACKGROUND to "Dynamic Bg",
                LyricsTheme.LUCID to "Lucid",
            )
            SettingsOptionPickerSheet(
                title = "Lyrics Theme",
                subtitle = "Visual styling and highlight feel",
                options = themes.map { (theme, label) ->
                    SettingsPickerOption(
                        label = label,
                        description = "Preset styling for synced lyrics",
                        selected = effectiveSettings.lyricsSettings.theme == theme,
                        onSelect = {
                            updateSettings(applyLyricsThemePreset(effectiveSettings, theme))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.LyricsLang -> {
            val langs = listOf(
                "en" to "English",
                "es" to "Spanish",
                "ja" to "Japanese",
                "ko" to "Korean",
                "fr" to "French",
                "de" to "German",
                "pt" to "Portuguese",
                "tl" to "Tagalog / Filipino",
            )
            SettingsOptionPickerSheet(
                title = "Translation Language",
                subtitle = "Target language for translated lyrics",
                options = langs.map { (code, name) ->
                    SettingsPickerOption(
                        label = name,
                        description = code.uppercase(Locale.US),
                        selected = effectiveSettings.lyricsSettings.translationLang.equals(code, ignoreCase = true),
                        onSelect = {
                            updateSettings(effectiveSettings.copy(lyricsSettings = effectiveSettings.lyricsSettings.copy(translationLang = code)))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.LyricsAlign -> {
            SettingsOptionPickerSheet(
                title = "Lyrics Alignment",
                subtitle = "Horizontal alignment of lyric lines",
                options = listOf(
                    SettingsPickerOption(
                        label = "Left",
                        description = "Classic Apple Music reading edge",
                        selected = effectiveSettings.lyricsSettings.align == LyricsAlign.LEFT,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(lyricsSettings = effectiveSettings.lyricsSettings.copy(align = LyricsAlign.LEFT)))
                            activePickerSheet = null
                        },
                    ),
                    SettingsPickerOption(
                        label = "Center",
                        description = "Balanced centered layout",
                        selected = effectiveSettings.lyricsSettings.align == LyricsAlign.CENTER,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(lyricsSettings = effectiveSettings.lyricsSettings.copy(align = LyricsAlign.CENTER)))
                            activePickerSheet = null
                        },
                    ),
                ),
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.LyricsFontSize -> {
            val sizes = listOf(24f to "Small", 28f to "Medium", 32f to "Large", 38f to "Extra Large")
            SettingsOptionPickerSheet(
                title = "Lyrics Text Size",
                subtitle = "Adjust readability in fullscreen & split lyrics",
                options = sizes.map { (sz, label) ->
                    SettingsPickerOption(
                        label = label,
                        description = "${sz.roundToInt()} sp",
                        selected = abs(effectiveSettings.lyricsSettings.fontSize - sz) < 1.5f,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(lyricsSettings = effectiveSettings.lyricsSettings.copy(fontSize = sz)))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.LyricsLineGap -> {
            val gaps = listOf(16f to "Tight", 24f to "Normal", 32f to "Relaxed")
            SettingsOptionPickerSheet(
                title = "Lyrics Line Spacing",
                subtitle = "Vertical breathing room between lines",
                options = gaps.map { (gap, label) ->
                    SettingsPickerOption(
                        label = label,
                        description = "${gap.roundToInt()} dp",
                        selected = abs(effectiveSettings.lyricsSettings.lineGap - gap) < 2f,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(lyricsSettings = effectiveSettings.lyricsSettings.copy(lineGap = gap)))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        SettingsPickerSheet.LyricsBounce -> {
            val levels = listOf(0f to "Off", 0.5f to "Low", 1.0f to "Medium", 1.35f to "High", 1.65f to "Max")
            SettingsOptionPickerSheet(
                title = "Lyrics Bounce Intensity",
                subtitle = "Word & line spring energy during playback",
                options = levels.map { (lvl, label) ->
                    SettingsPickerOption(
                        label = label,
                        description = "${(lvl * 100f).roundToInt()}%",
                        selected = abs(effectiveSettings.lyricsSettings.bounceLevel - lvl) < 0.15f,
                        onSelect = {
                            updateSettings(effectiveSettings.copy(lyricsSettings = effectiveSettings.lyricsSettings.copy(bounceLevel = lvl)))
                            activePickerSheet = null
                        },
                    )
                },
                onDismiss = { activePickerSheet = null },
            )
        }
        null -> {}
    }
    }
}

private data class SettingsPickerOption(
    val label: String,
    val description: String,
    val selected: Boolean,
    val onSelect: () -> Unit,
)

@Composable
private fun SettingsOptionPickerSheet(
    title: String,
    subtitle: String,
    options: List<SettingsPickerOption>,
    onDismiss: () -> Unit,
    footerContent: (@Composable () -> Unit)? = null,
) {
    com.leanwell.echo.ui.components.EchoDraggableBottomSheet(onDismiss = onDismiss) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    fontFamily = InterFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = EchoColors.White,
                )
                Text(
                    text = subtitle,
                    fontFamily = InterFontFamily,
                    fontSize = 12.sp,
                    color = EchoColors.TextSecondary,
                )
            }
            com.leanwell.echo.ui.components.ProfileCloseButton(onClick = onDismiss)
        }
        Spacer(modifier = Modifier.height(14.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF27262C)),
        ) {
            options.forEachIndexed { idx, opt ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = opt.onSelect)
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = opt.label,
                            fontFamily = InterFontFamily,
                            fontWeight = if (opt.selected) FontWeight.SemiBold else FontWeight.Normal,
                            fontSize = 15.sp,
                            color = EchoColors.White,
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = opt.description,
                            fontFamily = InterFontFamily,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                            color = EchoColors.TextSecondary,
                        )
                    }
                    if (opt.selected) {
                        Spacer(modifier = Modifier.width(10.dp))
                        Icon(
                            painter = painterResource(R.drawable.ic_check),
                            contentDescription = "Selected",
                            tint = Color(0xFFFB2C48),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
                if (idx < options.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp)
                            .height(0.5.dp)
                            .background(SettingsHairline),
                    )
                }
            }
        }
        footerContent?.invoke()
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
        label = "Audio Reactive Backdrop",
        checked = settings.shaderSettings.audioReactive,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = settings.shaderSettings.copy(audioReactive = !settings.shaderSettings.audioReactive)))
        },
    )
    SettingsToggleRow(
        label = "Pause Shaders When Inactive",
        checked = settings.shaderSettings.pauseWhenInactive,
        onToggle = {
            onUpdate(settings.copy(shaderSettings = settings.shaderSettings.copy(pauseWhenInactive = !settings.shaderSettings.pauseWhenInactive)))
        },
    )

    val audioMb = (storageStats?.audioBytes?.toLong() ?: 0L) / (1024f * 1024f)
    val stemsMb = (storageStats?.stemsBytes?.toLong() ?: 0L) / (1024f * 1024f)
    val motionMb = (storageStats?.motionBytes?.toLong() ?: 0L) / (1024f * 1024f)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(0.5.dp)
            .background(SettingsHairline),
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = "Temporary Files",
                fontFamily = InterFontFamily,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
                color = EchoColors.White,
            )
            Text(
                text = String.format(
                    Locale.US,
                    "Audio: %.1f MB\nStems: %.1f MB\nMotion: %.1f MB",
                    audioMb,
                    stemsMb,
                    motionMb,
                ),
                fontFamily = InterFontFamily,
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = EchoColors.TextSecondary,
            )
        }
        if (onClearCache != null) {
            Box(
                modifier = Modifier
                    .width(52.dp)
                    .fillMaxHeight()
                    .clickable(onClick = onClearCache),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_trash),
                    contentDescription = "Clear temporary cache",
                    tint = Color(0xFFF7313E),
                    modifier = Modifier.size(20.dp),
                )
            }
        }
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
        0x3A3A3CFFu to "Dark Grey",
        0xFB2C48FFu to "Reddish Pink",
        0x7B5CFAFFu to "Echo Purple",
        0x939CFFFFu to "Periwinkle",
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
                onUpdate(settings.copy(shaderSettings = sh.copy(seekbarCustomColor = 0x3A3A3CFFu)))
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
    onOpenPicker: (SettingsPickerSheet) -> Unit = {},
    currentVersionName: String = "0.2.0",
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
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        presets.forEach { (level, label) ->
            val selected = abs(mo.fluidness - level) < 0.03f
            val chipShape = RoundedCornerShape(50)
            Row(
                modifier = Modifier
                    .height(34.dp)
                    .clip(chipShape)
                    .background(if (selected) Color(0xFFFB2C48) else Color(0xFF2C2C2E))
                    .border(
                        width = 0.6.dp,
                        color = if (selected) Color.White.copy(alpha = 0.35f) else Color.White.copy(alpha = 0.14f),
                        shape = chipShape,
                    )
                    .clickable { onUpdate(settings.copy(motionSettings = mo.copy(fluidness = level))) }
                    .padding(horizontal = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                if (selected) {
                    Icon(
                        painter = painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = EchoColors.White,
                        modifier = Modifier.size(13.dp),
                    )
                }
                Text(
                    text = label,
                    fontFamily = InterFontFamily,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    fontSize = 13.sp,
                    color = EchoColors.White,
                    maxLines = 1,
                )
            }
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF27262C)),
    ) {
        SettingsNavRow(
            label = "Portrait Square",
            value = portraitCoverTransition.label,
            showDivider = true,
            onClick = { onOpenPicker(SettingsPickerSheet.PortraitTransition) },
        )
        SettingsNavRow(
            label = "Full-Bleed",
            value = fullBleedCoverTransition.label,
            showDivider = true,
            onClick = { onOpenPicker(SettingsPickerSheet.FullBleedTransition) },
        )
        SettingsNavRow(
            label = "Landscape",
            value = landscapeCoverTransition.label,
            showDivider = false,
            onClick = { onOpenPicker(SettingsPickerSheet.LandscapeTransition) },
        )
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
    onOpenSleepTimerPicker: () -> Unit = {},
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

    val timerValue = if (sleepTimerOption == SleepTimerOption.Off) {
        "Off"
    } else if (sleepTimerOption == SleepTimerOption.EndOfTrack) {
        "End of track"
    } else {
        val secs = (sleepTimerRemainingMs / 1000L).coerceAtLeast(0L)
        String.format(Locale.US, "%d:%02d", secs / 60L, secs % 60L)
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF27262C)),
    ) {
        SettingsNavRow(
            label = "Sleep Timer",
            value = timerValue,
            showDivider = false,
            onClick = onOpenSleepTimerPicker,
        )
    }
}

@Composable
private fun EqTabContent(
    settings: AppSettings,
    onUpdate: (AppSettings) -> Unit,
    onOpenPresetPicker: () -> Unit = {},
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
    val presetLabel = when (settings.eqSettings.preset) {
        EqPreset.FLAT -> "Flat"
        EqPreset.BASS_BOOST -> "Bass Boost"
        EqPreset.VOCAL -> "Vocal"
        EqPreset.TREBLE_BOOST -> "Treble"
        EqPreset.ACOUSTIC -> "Acoustic"
        EqPreset.ELECTRONIC -> "Electronic"
        EqPreset.CUSTOM -> "Custom"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF27262C)),
    ) {
        SettingsNavRow(
            label = "Preset",
            value = presetLabel,
            showDivider = false,
            onClick = onOpenPresetPicker,
        )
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
    onOpenMethodPicker: () -> Unit = {},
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

    val methodLabel = when (k.method) {
        KaraokeMethod.HARD_PHASE_CANCEL -> "Hard Phase"
        KaraokeMethod.SPECTRAL_CENTER -> "Spectral STFT"
        KaraokeMethod.YTM_INSTRUMENTAL -> "YTM Instrumental"
        KaraokeMethod.AI_STEM_SEPARATION -> "AI Stem"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF27262C)),
    ) {
        SettingsNavRow(
            label = "Vocal Removal Method",
            value = methodLabel,
            showDivider = false,
            onClick = onOpenMethodPicker,
        )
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
    onOpenPicker: (SettingsPickerSheet) -> Unit = {},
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

    val themeLabel = when (ly.theme) {
        LyricsTheme.DEFAULT -> "Default"
        LyricsTheme.HDR -> "HDR"
        LyricsTheme.SPOTLIGHT -> "Spotlight"
        LyricsTheme.MINIMAL -> "Minimal"
        LyricsTheme.APPLE_MUSIC -> "Apple Music"
        LyricsTheme.DYNAMIC_BACKGROUND -> "Dynamic Bg"
        LyricsTheme.LUCID -> "Lucid"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF27262C)),
    ) {
        SettingsNavRow(
            label = "Theme",
            value = themeLabel,
            showDivider = false,
            onClick = { onOpenPicker(SettingsPickerSheet.LyricsTheme) },
        )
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
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF27262C)),
        ) {
            SettingsNavRow(
                label = "Translation Language",
                value = ly.translationLang.uppercase(Locale.US),
                showDivider = false,
                onClick = { onOpenPicker(SettingsPickerSheet.LyricsLang) },
            )
        }
    }
    SettingsToggleRow(
        label = "Romanize Lyrics",
        checked = ly.romanizeLyrics,
        onToggle = { onUpdate(settings.copy(lyricsSettings = ly.copy(romanizeLyrics = !ly.romanizeLyrics))) },
    )

    // Alignment, sizing & bounce via Apple-style chevron-right bottom sheet pickers
    val fontSizeLabel = when {
        abs(ly.fontSize - 24f) < 1.5f -> "Small"
        abs(ly.fontSize - 28f) < 1.5f -> "Medium"
        abs(ly.fontSize - 38f) < 1.5f -> "Extra Large"
        else -> "Large"
    }
    val lineGapLabel = when {
        abs(ly.lineGap - 16f) < 2f -> "Tight"
        abs(ly.lineGap - 32f) < 2f -> "Relaxed"
        else -> "Normal"
    }
    val bounceLabel = when {
        ly.bounceLevel < 0.15f -> "Off"
        ly.bounceLevel < 0.75f -> "Low"
        ly.bounceLevel < 1.15f -> "Medium"
        ly.bounceLevel < 1.50f -> "High"
        else -> "Max"
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color(0xFF27262C)),
    ) {
        SettingsNavRow(
            label = "Alignment",
            value = if (ly.align == LyricsAlign.CENTER) "Center" else "Left",
            showDivider = true,
            onClick = { onOpenPicker(SettingsPickerSheet.LyricsAlign) },
        )
        SettingsNavRow(
            label = "Text Size",
            value = fontSizeLabel,
            showDivider = true,
            onClick = { onOpenPicker(SettingsPickerSheet.LyricsFontSize) },
        )
        SettingsNavRow(
            label = "Line Spacing",
            value = lineGapLabel,
            showDivider = true,
            onClick = { onOpenPicker(SettingsPickerSheet.LyricsLineGap) },
        )
        SettingsNavRow(
            label = "Bounce Intensity",
            value = bounceLabel,
            showDivider = false,
            onClick = { onOpenPicker(SettingsPickerSheet.LyricsBounce) },
        )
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
    currentVersionName: String = "0.2.0",
    updateCheckState: UpdateCheckState = UpdateCheckState.Idle,
    autoCheckUpdates: Boolean = true,
    hideUpdateNotifications: Boolean = false,
    onCheckForUpdates: (() -> Unit)? = null,
    onToggleAutoCheckUpdates: ((Boolean) -> Unit)? = null,
    onToggleHideUpdateNotifications: ((Boolean) -> Unit)? = null,
    onOpenReleaseUrl: ((String) -> Unit)? = null,
    onOpenLicense: () -> Unit = {},
    onOpenCredits: () -> Unit = {},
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
            .background(Color(0xFF27262C)),
    ) {
        SettingsNavRow(
            label = "License",
            value = "GPL-3.0",
            showDivider = true,
            onClick = onOpenLicense,
        )
        SettingsNavRow(
            label = "Credits",
            value = "8 items",
            showDivider = false,
            onClick = onOpenCredits,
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
    // iOS 27 `.ios-chip` styling: filled capsule with subtle specular border
    val shape = RoundedCornerShape(50)
    Box(
        modifier = Modifier
            .height(32.dp)
            .clip(shape)
            .background(if (selected) Color(0xFFFB2C48) else Color(0xFF2C2C2E))
            .border(
                width = 0.6.dp,
                color = if (selected) Color.White.copy(alpha = 0.34f) else Color.White.copy(alpha = 0.14f),
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            fontSize = 12.sp,
            color = EchoColors.White,
            maxLines = 1,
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
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(shape)
            .background(if (accent) Color(0xFFFB2C48) else Color(0xFF2C2C2E))
            .border(
                width = 0.6.dp,
                color = if (accent) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.16f),
                shape = shape,
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            fontFamily = InterFontFamily,
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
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
        targetValue = if (isDragging) 12.dp else 10.dp,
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
        com.leanwell.echo.ui.components.EchoLiquidSlider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
            activeColor = EchoColors.EchoAccent,
        )
    }
}

@Composable
private fun SettingsGroupCard(
    header: String? = null,
    footer: String? = null,
    content: @Composable () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank()) {
            Text(
                text = header.uppercase(Locale.US),
                style = EchoTextStyles.SettingsItem.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    letterSpacing = 0.5.sp,
                ),
                color = Color(0xFF8E8E93),
                modifier = Modifier.padding(start = 16.dp, bottom = 7.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(SettingsCardBg),
        ) {
            content()
        }
        if (!footer.isNullOrBlank()) {
            Text(
                text = footer,
                style = EchoTextStyles.MiniPlayerArtist.copy(fontSize = 12.sp, lineHeight = 16.sp),
                color = Color(0xFF8A8A90),
                modifier = Modifier.padding(start = 14.dp, end = 14.dp, top = 7.dp),
            )
        }
    }
}

@Composable
private fun SettingsQuickTile(
    label: String,
    status: String,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) SettingsGreen.copy(alpha = 0.22f) else SettingsCardBg)
            .border(
                width = if (active) 1.dp else 0.dp,
                color = if (active) SettingsGreen.copy(alpha = 0.7f) else Color.Transparent,
                shape = RoundedCornerShape(16.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(
            text = label,
            style = EchoTextStyles.SettingsItem.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
            color = EchoColors.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = status,
            style = EchoTextStyles.MiniPlayerArtist.copy(fontSize = 11.sp),
            color = if (active) SettingsGreen else Color(0xFF9A9AA0),
        )
    }
}

@Composable
private fun SettingsNavRow(
    label: String,
    value: String? = null,
    showDivider: Boolean = true,
    onClick: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onClick)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = label,
                style = EchoTextStyles.SettingsItem.copy(fontSize = 16.sp, fontWeight = FontWeight.Normal),
                color = EchoColors.White,
                modifier = Modifier.weight(1f),
            )
            if (!value.isNullOrBlank()) {
                Text(
                    text = value,
                    style = EchoTextStyles.SettingsItem.copy(fontSize = 15.sp),
                    color = Color(0xFF8E8E93),
                    modifier = Modifier.padding(end = 6.dp),
                )
            }
            Icon(
                painter = painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = Color(0xFF636366),
                modifier = Modifier.size(14.dp),
            )
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp)
                    .height(0.5.dp)
                    .background(SettingsHairline),
            )
        }
    }
}

@Composable
private fun SettingsGroupToggleRow(
    label: String,
    checked: Boolean,
    showDivider: Boolean = true,
    onToggle: () -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggle)
                .padding(horizontal = 16.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = label,
                style = EchoTextStyles.SettingsItem.copy(fontSize = 16.sp, fontWeight = FontWeight.Normal),
                color = EchoColors.White,
                modifier = Modifier.weight(1f).padding(end = 12.dp),
            )
            EchoPillSwitch(checked = checked, onCheckedChange = onToggle)
        }
        if (showDivider) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp)
                    .height(0.5.dp)
                    .background(SettingsHairline),
            )
        }
    }
}

@Composable
private fun EchoPillSwitch(
    checked: Boolean,
    onCheckedChange: () -> Unit,
) {
    com.leanwell.echo.ui.components.EchoLiquidToggle(
        checked = checked,
        onCheckedChange = { next ->
            if (next != checked) onCheckedChange()
        },
    )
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
