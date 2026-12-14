package com.leanwell.echo.ui

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.res.Configuration
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.SystemClock
import android.view.WindowManager
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import kotlin.math.abs
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import com.leanwell.echo.R
import coil3.SingletonImageLoader
import com.leanwell.echo.audio.AiStemSeparator
import com.leanwell.echo.data.AppUpdateChecker
import com.leanwell.echo.data.EchoCoreRepository
import com.leanwell.echo.data.ErrorBanner
import com.leanwell.echo.data.FakeData
import com.leanwell.echo.data.MotionArtManager
import com.leanwell.echo.data.SettingsJsonCodec
import com.leanwell.echo.data.TrackArtworkState
import com.leanwell.echo.data.UpdateCheckState
import com.leanwell.echo.data.UpdatePrefs
import com.leanwell.echo.data.isValidYtmVideoId
import com.leanwell.echo.data.queryAudioOutputDevices
import com.leanwell.echo.data.toArtistSummary
import com.leanwell.echo.data.toRustAlbumItem
import com.leanwell.echo.data.toUiAlbum
import com.leanwell.echo.data.toUiCardTrack
import com.leanwell.echo.data.toUiTrack
import com.leanwell.echo.model.ArtistSummary
import com.leanwell.echo.model.NavTab
import com.leanwell.echo.model.OverlayState
import com.leanwell.echo.model.PlayerMode
import com.leanwell.echo.model.Track
import com.leanwell.echo.service.EchoPlaybackService
import com.leanwell.echo.state.DOWNLOADS_ALBUM_ID
import com.leanwell.echo.state.DownloadsOrderPrefs
import com.leanwell.echo.state.EchoAppState
import com.leanwell.echo.state.SleepTimerOption
import com.leanwell.echo.state.rememberEchoAppState
import com.leanwell.echo.ui.components.AddToPlaylistSheet
import com.leanwell.echo.ui.components.AudioDeviceSheet
import com.leanwell.echo.ui.components.ContextMenuSheet
import com.leanwell.echo.ui.components.CreateEditPlaylistModal
import com.leanwell.echo.ui.components.EchoArtwork
import com.leanwell.echo.ui.components.EchoBottomNav
import com.leanwell.echo.ui.components.EchoTopBar
import com.leanwell.echo.ui.components.ErrorDetailModal
import com.leanwell.echo.ui.components.MenuPopup
import com.leanwell.echo.ui.components.MiniPlayerDisc
import com.leanwell.echo.ui.components.MiniPlayerExpandedPill
import com.leanwell.echo.ui.glass.EchoGlassConfigs
import com.leanwell.echo.ui.glass.GlassConfigPrefs
import com.leanwell.echo.ui.glass.GlassTarget
import com.leanwell.echo.ui.glass.LocalEchoGlassConfigs
import com.leanwell.echo.ui.glass.echoLiquid
import com.leanwell.echo.ui.glass.staticGlass
import com.leanwell.echo.ui.motion.CoverTransitionPrefs
import com.leanwell.echo.ui.motion.CoverTransitionStyle
import com.leanwell.echo.ui.motion.EchoMotion
import com.leanwell.echo.ui.motion.echoPressScale
import com.leanwell.echo.ui.screens.AlbumTracklistScreen
import com.leanwell.echo.ui.screens.ArtistDetailScreen
import com.leanwell.echo.ui.screens.GameModeScreen
import com.leanwell.echo.ui.screens.player.applyLyricsThemePreset
import com.leanwell.echo.ui.screens.HomeScreen
import com.leanwell.echo.ui.screens.SavedScreen
import com.leanwell.echo.ui.screens.SettingsScreen
import com.leanwell.echo.ui.screens.player.MaximizedPlayer
import com.leanwell.echo.ui.shader.EchoAmbientBackdrop
import com.leanwell.echo.ui.shader.rememberEchoShaderEngine
import com.leanwell.echo.ui.theme.EchoColors
import com.leanwell.echo.ui.theme.EchoTextStyles
import com.leanwell.echo.ui.theme.EchoTheme
import io.github.fletchmckee.liquid.LiquidState
import io.github.fletchmckee.liquid.liquefiable
import io.github.fletchmckee.liquid.rememberLiquidState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import uniffi.echo_core.AmbientPaletteBridge
import uniffi.echo_core.AppSettings
import uniffi.echo_core.KaraokeMethod
import uniffi.echo_core.KaraokeRuntimeStatus
import uniffi.echo_core.LoadStateStatus
import uniffi.echo_core.LyricsSource
import uniffi.echo_core.SearchResults
import uniffi.echo_core.TempStorageStats
import uniffi.echo_core.UiStateSnapshot

@Composable
fun EchoApp(
    repository: EchoCoreRepository? = null,
    motionArtManager: MotionArtManager? = null,
    aiStemSeparator: AiStemSeparator? = null,
    state: EchoAppState = rememberEchoAppState(
        repository = repository,
        initialGlassConfigs = if (LocalInspectionMode.current) {
            EchoGlassConfigs()
        } else {
            val ctx = LocalContext.current
            remember(ctx) { GlassConfigPrefs.load(ctx) }
        },
    ),
    modifier: Modifier = Modifier,
) {
    val mainState = rememberLiquidState()
    val context = LocalContext.current
    val isInspection = LocalInspectionMode.current
    val coroutineScope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var isAppVisible by remember {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> isAppVisible = true
                Lifecycle.Event.ON_STOP -> isAppVisible = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val isWindowFocused = LocalWindowInfo.current.isWindowFocused
    val isLandscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val hostView = LocalView.current
    var isAudioSettingsTabVisible by remember { mutableStateOf(false) }
    var portraitCoverTransition by remember { mutableStateOf(CoverTransitionPrefs.loadPortrait(context)) }
    var fullBleedCoverTransition by remember { mutableStateOf(CoverTransitionPrefs.loadFullBleed(context)) }
    var landscapeCoverTransition by remember { mutableStateOf(CoverTransitionPrefs.loadLandscape(context)) }
    var glassTunerUnlocked by remember(context, isInspection) {
        mutableStateOf(if (isInspection) false else GlassConfigPrefs.isTunerUnlocked(context))
    }
    val currentVersionName = remember(context, isInspection) {
        if (isInspection) "0.1.2" else AppUpdateChecker.installedVersion(context)
    }
    var autoCheckUpdates by remember(context, isInspection) {
        mutableStateOf(if (isInspection) true else UpdatePrefs.isAutoCheckEnabled(context))
    }
    var hideUpdateNotifications by remember(context, isInspection) {
        mutableStateOf(if (isInspection) false else UpdatePrefs.isHideNotificationsEnabled(context))
    }
    var updateCheckState by remember { mutableStateOf<UpdateCheckState>(UpdateCheckState.Idle) }
    var lastAutoCheckElapsedMs by remember { mutableStateOf(-1L) }

    LaunchedEffect(state, context, isInspection) {
        if (!isInspection) {
            state.setInitialDownloadsOrder(DownloadsOrderPrefs.loadOrder(context))
        }
    }

    // Hide status bar & Android navigation bar automatically in Landscape and Portrait Fullscreen Lyrics
    DisposableEffect(isLandscape, state.isPlayerExpanded, state.playerMode, context, hostView) {
        val window = context.findActivityWindow()
        val immersive = isLandscape ||
            (state.isPlayerExpanded && state.playerMode == PlayerMode.FullscreenLyrics)
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, hostView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (immersive) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (immersive && window != null) {
                WindowCompat.getInsetsController(window, hostView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Keep screen awake whenever "Keep Screen Awake" is enabled, in Landscape, or in Fullscreen Lyrics.
    DisposableEffect(state.keepScreenAwake, isLandscape, state.isPlayerExpanded, state.playerMode, context) {
        val window = context.findActivityWindow()
        val keepAwake = state.keepScreenAwake ||
            isLandscape ||
            (state.isPlayerExpanded && state.playerMode == PlayerMode.FullscreenLyrics)
        if (keepAwake) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            if (keepAwake) {
                window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }
    }

    // Monitor network connectivity for Offline Mode detection
    var isOffline by remember { mutableStateOf(false) }
    DisposableEffect(context, isInspection) {
        if (isInspection) {
            onDispose {}
        } else {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            if (cm == null) {
                onDispose {}
            } else {
                fun checkConnected(): Boolean {
                    val active = cm.activeNetwork ?: return false
                    val caps = cm.getNetworkCapabilities(active) ?: return false
                    return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                }
                isOffline = !checkConnected()
                val callback = object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) {
                        isOffline = !checkConnected()
                    }
                    override fun onLost(network: Network) {
                        isOffline = !checkConnected()
                    }
                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        isOffline = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    }
                }
                val request = NetworkRequest.Builder()
                    .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
                    .build()
                runCatching { cm.registerNetworkCallback(request, callback) }
                onDispose {
                    runCatching { cm.unregisterNetworkCallback(callback) }
                }
            }
        }
    }

    // Auto-fetch lyrics when entering 2-pane landscape Maximized Player
    LaunchedEffect(isLandscape, state.isPlayerExpanded, state.currentTrack?.id) {
        if (isLandscape && state.isPlayerExpanded && repository != null && state.playerMode != PlayerMode.Queue) {
            val cur = repository.state.value
            if (cur.lyrics == null && cur.lyricsStatus !is LoadStateStatus.Loading) {
                repository.fetchLyricsForCurrent(forceRefresh = false, targetSource = null)
            }
        }
    }

    LaunchedEffect(state.isPlayerExpanded, state.openAlbum, state.openArtist) {
        if (state.isPlayerExpanded || state.openAlbum != null || state.openArtist != null) {
            focusManager.clearFocus(force = true)
            keyboardController?.hide()
        }
    }
    val audioManager = remember(context, isInspection) {
        if (isInspection) {
            null
        } else {
            context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
        }
    }

    LaunchedEffect(audioManager) {
        val am = audioManager ?: return@LaunchedEffect
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        if (max > 0) {
            val cur = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            state.setVolumeLevel(cur.toFloat() / max.toFloat())
        }
    }

    var activeToast by remember { mutableStateOf<String?>(null) }
    var storageStats by remember { mutableStateOf<TempStorageStats?>(null) }

    fun triggerUpdateCheck(manual: Boolean) {
        if (isInspection || updateCheckState is UpdateCheckState.Checking) return
        updateCheckState = UpdateCheckState.Checking
        coroutineScope.launch {
            val result = AppUpdateChecker.checkLatestRelease(currentVersionName)
            updateCheckState = result
            when (result) {
                is UpdateCheckState.Available -> {
                    if (manual || !hideUpdateNotifications) {
                        activeToast = "Update available: v${result.info.version}"
                    }
                }
                is UpdateCheckState.UpToDate -> {
                    if (manual) {
                        activeToast = "Echo is up to date (v${result.currentVersion})"
                    }
                }
                is UpdateCheckState.Error -> {
                    if (manual) {
                        activeToast = "Update check failed: ${result.message}"
                    }
                }
                else -> Unit
            }
        }
    }

    LaunchedEffect(isAppVisible, autoCheckUpdates, isInspection) {
        if (isInspection || !isAppVisible || !autoCheckUpdates) return@LaunchedEffect
        val now = SystemClock.elapsedRealtime()
        val shouldCheck = updateCheckState is UpdateCheckState.Idle ||
            updateCheckState is UpdateCheckState.Error ||
            (lastAutoCheckElapsedMs >= 0L && now - lastAutoCheckElapsedMs >= 3_600_000L)
        if (!shouldCheck) return@LaunchedEffect
        delay(1500L)
        lastAutoCheckElapsedMs = SystemClock.elapsedRealtime()
        triggerUpdateCheck(manual = false)
    }

    val showUpdateBadge = updateCheckState is UpdateCheckState.Available && !hideUpdateNotifications

    LaunchedEffect(activeToast) {
        if (activeToast != null) {
            delay(2600L)
            activeToast = null
        }
    }

    // Sleep timer countdown + 4-second smooth fade-out before pausing
    val trackIdForTimer = state.currentTrack?.id
    var endOfTrackArmedId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(state.sleepTimerOption) {
        endOfTrackArmedId = if (state.sleepTimerOption == SleepTimerOption.EndOfTrack) trackIdForTimer else null
        val totalMs = state.sleepTimerOption.durationMs ?: return@LaunchedEffect
        if (totalMs <= 0L) return@LaunchedEffect
        var remaining = totalMs
        state.sleepTimerRemainingMs = remaining
        val origVolume = state.volume.coerceIn(0.05f, 1f)
        while (remaining > 0L && isActive) {
            delay(1000L)
            remaining = (remaining - 1000L).coerceAtLeast(0L)
            state.sleepTimerRemainingMs = remaining
            if (remaining in 1L..4000L) {
                state.setVolumeLevel(origVolume * (remaining / 4000f))
            }
        }
        if (isActive && remaining == 0L && state.sleepTimerOption != SleepTimerOption.Off) {
            if (state.isPlaying) state.togglePlayPause()
            state.setVolumeLevel(origVolume)
            state.setSleepTimer(SleepTimerOption.Off)
            activeToast = "Sleep timer paused playback"
        }
    }
    LaunchedEffect(trackIdForTimer, state.sleepTimerOption) {
        val armed = endOfTrackArmedId ?: return@LaunchedEffect
        if (state.sleepTimerOption == SleepTimerOption.EndOfTrack && trackIdForTimer != null && trackIdForTimer != armed) {
            if (state.isPlaying) state.togglePlayPause()
            state.setSleepTimer(SleepTimerOption.Off)
            endOfTrackArmedId = null
            activeToast = "Sleep timer paused after track"
        }
    }

    if (repository != null) {
        LaunchedEffect(repository) {
            repository.loadHome(forceRefresh = false)
            repository.loadDiscover()
            storageStats = repository.measureTempStorage()
        }
        LaunchedEffect(repository) {
            combine(repository.state, repository.progress) { snap, prog -> snap to prog }
                .collect { (snap, prog) ->
                    state.applyBackendState(snap, prog)
                }
        }
        LaunchedEffect(repository) {
            repository.toasts.collect { toast ->
                activeToast = toast.message
                delay(2600L)
                if (activeToast == toast.message) {
                    activeToast = null
                }
            }
        }
        LaunchedEffect(repository, state.isPlayerExpanded) {
            repository.setExpandedOpen(state.isPlayerExpanded)
        }
    }

    LaunchedEffect(state.overlay, context, isInspection) {
        if (!isInspection && state.overlay == OverlayState.AudioDevices) {
            val realDevices = queryAudioOutputDevices(context, state.selectedAudioDeviceId)
            if (realDevices.isNotEmpty()) {
                state.devices = realDevices
            }
        }
    }

    val backendSnapshot: UiStateSnapshot? = if (repository != null) {
        repository.state.collectAsState().value
    } else {
        null
    }
    val errorBanner: ErrorBanner? = if (repository != null) {
        repository.errorBanner.collectAsState().value
    } else {
        null
    }
    val artworkState: TrackArtworkState = if (repository != null) {
        repository.artworkState.collectAsState().value
    } else {
        TrackArtworkState()
    }
    val artworkPalette: AmbientPaletteBridge = artworkState.palette

    val syncAudioManagerVolume: (Float) -> Unit = { level ->
        audioManager?.let { am ->
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
            if (max > 0) {
                val target = (level.coerceIn(0f, 1f) * max).roundToInt().coerceIn(0, max)
                runCatching { am.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0) }
            }
        }
    }

    val aiStatus = if (aiStemSeparator != null) {
        aiStemSeparator.status.collectAsState().value
    } else {
        KaraokeRuntimeStatus.Off
    }
    val isAiModelDownloaded = if (aiStemSeparator != null) {
        aiStemSeparator.isModelDownloaded.collectAsState().value
    } else {
        false
    }

    var motionArtPath by remember { mutableStateOf<String?>(null) }
    val motionEnabled = backendSnapshot?.shaderSettings?.animatedCoverArt == true
    val isGameMode = backendSnapshot?.gameMode == true
    val effectiveShaderSettings = remember(backendSnapshot?.shaderSettings, state.settingsToggles["general"], state.settingsToggles["look"]) {
        backendSnapshot?.shaderSettings ?: SettingsJsonCodec.defaultShaderSettings().copy(
            enabled = state.settingsToggles["general"] ?: true,
            showOnBrowsePages = state.settingsToggles["look"] ?: false,
        )
    }
    val shadersEnabled = backendSnapshot?.shaderSettings?.enabled ?: (state.settingsToggles["general"] ?: true)
    val shaderEngine = rememberEchoShaderEngine(
        context = context,
        shaderSettings = effectiveShaderSettings,
        shadersEnabled = shadersEnabled,
        isGameMode = isGameMode,
        artworkState = artworkState,
        fallbackCoverRes = state.currentTrack?.coverRes,
        fallbackTrackId = state.currentTrack?.id,
        isPlaying = state.isPlaying,
        isExpandedOpen = state.isPlayerExpanded && state.currentTrack != null,
        isAudioMeterVisible = !isGameMode &&
            !state.isPlayerExpanded &&
            state.currentTab == NavTab.Settings &&
            isAudioSettingsTabVisible,
        isAppVisible = isAppVisible,
        isWindowFocused = isWindowFocused,
        rawAudioLevelProvider = { repository?.progress?.value?.audioLevel ?: 0f },
    )
    LaunchedEffect(repository, isAudioSettingsTabVisible, state.currentTab, state.isPlayerExpanded, isGameMode) {
        repository?.setAudioMeterActive(
            !isGameMode &&
                !state.isPlayerExpanded &&
                state.currentTab == NavTab.Settings &&
                isAudioSettingsTabVisible,
        )
    }
    val curTrackId = state.currentTrack?.id
    val curTrackTitle = state.currentTrack?.title
    val curTrackArtist = state.currentTrack?.artist
    val curTrackAlbum = state.currentTrack?.album
    val curTrackDur = state.currentTrack?.durationSecs ?: 0

    LaunchedEffect(
        isGameMode,
        motionEnabled,
        state.isPlayerExpanded,
        state.isPlaying,
        curTrackId,
        curTrackAlbum,
    ) {
        if (motionArtManager == null || isGameMode || !motionEnabled) {
            motionArtPath = null
            return@LaunchedEffect
        }
        if (!state.isPlayerExpanded) {
            // Retain cached loop cleanly for 5s after collapsing expanded view
            delay(5000L)
            motionArtPath = null
            return@LaunchedEffect
        }
        val title = curTrackTitle ?: return@LaunchedEffect
        val artist = curTrackArtist ?: return@LaunchedEffect
        if (!state.isPlaying) return@LaunchedEffect

        delay(400L)
        if (!isActive) return@LaunchedEffect
        motionArtPath = motionArtManager.resolveMotionVideoPath(
            title = title,
            artist = artist,
            album = curTrackAlbum,
            durationSecs = curTrackDur,
        )
    }

    var activeAiStemTrackId by remember { mutableStateOf<String?>(null) }
    val karaokeEnabled = backendSnapshot?.karaokeSettings?.enabled == true
    val karaokeMethodNow = backendSnapshot?.karaokeSettings?.method
    val aiPreviewDsp = backendSnapshot?.karaokeSettings?.aiPreviewDsp ?: true

    LaunchedEffect(isGameMode, karaokeEnabled, karaokeMethodNow, curTrackId) {
        val prevStemTrack = activeAiStemTrackId
        if (isGameMode || !karaokeEnabled || karaokeMethodNow != KaraokeMethod.AI_STEM_SEPARATION) {
            if (prevStemTrack != null && repository != null) {
                repository.restoreOriginalStream(prevStemTrack)
                activeAiStemTrackId = null
            }
            return@LaunchedEffect
        }
        if (repository == null || aiStemSeparator == null || curTrackId == null) return@LaunchedEffect
        if (prevStemTrack != null && prevStemTrack != curTrackId) {
            activeAiStemTrackId = null
        }

        val cachedWav = aiStemSeparator.getCachedStemFile(curTrackId)
        if (cachedWav != null) {
            activeAiStemTrackId = curTrackId
            repository.playLocalStemFile(curTrackId, cachedWav.absolutePath)
            storageStats = repository.measureTempStorage()
            return@LaunchedEffect
        }

        // Wait up to 20s for Rust's background prefetch to cache the active audio track
        var cachedAudio: String? = null
        for (attempt in 0 until 40) {
            if (!isActive) return@LaunchedEffect
            cachedAudio = repository.getCachedAudioPath(curTrackId)
            if (cachedAudio != null) break
            delay(500L)
        }
        if (cachedAudio == null || !isActive) return@LaunchedEffect

        val wavFile = aiStemSeparator.separateTrack(
            trackId = curTrackId,
            inputAudioPath = cachedAudio,
            usingPreviewDsp = aiPreviewDsp,
        )
        if (wavFile != null && isActive && state.currentTrack?.id == curTrackId) {
            activeAiStemTrackId = curTrackId
            repository.playLocalStemFile(curTrackId, wavFile.absolutePath)
            storageStats = repository.measureTempStorage()
        }
    }

    // AMOLED Game Mode branch (zero glass, zero images, zero animations, 45s burn-in shift)
    if (isGameMode) {
        LaunchedEffect(Unit) {
            SingletonImageLoader.get(context).memoryCache?.clear()
            aiStemSeparator?.unloadSession()
            motionArtPath = null
        }
        var gameSearchQuery by remember { mutableStateOf("") }
        val searchSongs = remember(backendSnapshot?.searchResults?.songs, state.rustSavedTrackIdSet) {
            backendSnapshot?.searchResults?.songs.orEmpty().map { it.toUiTrack(state.rustSavedTrackIdSet) }
        }
        val searchVideos = remember(backendSnapshot?.searchResults?.videos, state.rustSavedTrackIdSet) {
            backendSnapshot?.searchResults?.videos.orEmpty().map { it.toUiTrack(state.rustSavedTrackIdSet) }
        }
        val gameSavedTracks = remember(backendSnapshot?.savedTracks, state.rustSavedTrackIdSet) {
            backendSnapshot?.savedTracks.orEmpty().map { it.toUiTrack(state.rustSavedTrackIdSet) }
        }
        GameModeScreen(
            currentTrack = state.currentTrack,
            isPlaying = state.isPlaying,
            positionMs = state.positionMs,
            showRemainingTime = state.showRemainingTime,
            isShuffle = state.isShuffle,
            repeatMode = state.repeatMode,
            volume = state.volume,
            autoPlayEnabled = state.autoPlayEnabled,
            queue = state.upNextQueue,
            savedTracks = gameSavedTracks,
            searchQuery = gameSearchQuery,
            searchSongs = searchSongs,
            searchVideos = searchVideos,
            onSearchQueryChange = { q ->
                gameSearchQuery = q
                repository?.liveSearch(q)
            },
            onSearchSubmit = { q ->
                gameSearchQuery = q
                repository?.submitSearch(q)
            },
            onPlayTrack = { track -> state.playTrack(track, expand = false, source = "Game Mode") },
            onPlayQueueItem = state::playFromQueue,
            onToggleAutoPlay = state::toggleAutoPlay,
            onTogglePlayPause = state::togglePlayPause,
            onPrevClick = { state.playPrevTrack(expand = false) },
            onNextClick = { state.playNextTrack(expand = false) },
            onToggleShuffle = state::toggleShuffle,
            onToggleRepeat = { state.toggleRepeat() },
            onSeekFraction = state::seekToFraction,
            onToggleRemainingTime = { state.showRemainingTime = !state.showRemainingTime },
            onVolumeChange = { lvl ->
                state.setVolumeLevel(lvl)
                syncAudioManagerVolume(lvl)
            },
            onToggleMute = {
                state.toggleMute()
                syncAudioManagerVolume(state.volume)
            },
            onExitGameMode = { repository?.setGameMode(false) },
        )
        return
    }

    // 4 Hz playback progress ticker fallback for Compose @Preview (when repository == null)
    LaunchedEffect(repository, state.isPlaying, state.currentTrack) {
        while (repository == null && state.isPlaying && state.currentTrack != null) {
            delay(250L)
            val durMs = (state.currentTrack?.durationSecs ?: 210) * 1000L
            val next = state.positionMs + 250L
            state.positionMs = if (next >= durMs) 0L else next
        }
    }

    // Back handler order: overlay -> fullscreen lyrics -> maximized player -> detail screens
    BackHandler(
        enabled = state.overlay != OverlayState.None ||
            state.isPlayerExpanded ||
            state.openAlbum != null ||
            state.openArtist != null,
    ) {
        state.handleBack()
    }

    var topBarVisible by remember { mutableStateOf(true) }
    LaunchedEffect(state.currentTab, state.openAlbum?.id, state.openArtist?.id) {
        topBarVisible = true
    }
    val topBarScrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && abs(available.y) > abs(available.x)) {
                    if (available.y < -6f && topBarVisible) {
                        topBarVisible = false
                    } else if (available.y > 6f && !topBarVisible) {
                        topBarVisible = true
                    }
                }
                return Offset.Zero
            }
        }
    }

    CompositionLocalProvider(LocalEchoGlassConfigs provides state.glassConfigs) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(EchoColors.Black),
    ) {
        // 1. SOURCE LAYER for mainState (NO echoLiquid(mainState) inside this subtree!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(topBarScrollConnection)
                .liquefiable(mainState),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF161124)),
            )
            Image(
                painter = painterResource(R.drawable.art_bg_mesh),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0x38161124)),
            )
            if (shadersEnabled &&
                effectiveShaderSettings.enabled &&
                effectiveShaderSettings.showOnBrowsePages &&
                shaderEngine.hasTexture
            ) {
                EchoAmbientBackdrop(
                    engine = shaderEngine,
                    palette = artworkPalette,
                    shaderSettings = effectiveShaderSettings,
                    coverLuminance = artworkState.coverLuminance,
                    isExpanded = false,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            val openAlbum = state.openAlbum
            val openArtist = state.openArtist
            if (openAlbum != null) {
                AlbumTracklistScreen(
                    album = openAlbum,
                    isAlbumSaved = state.isAlbumSaved(openAlbum),
                    isRepeatActive = state.isRepeat,
                    shadersEnabled = shadersEnabled,
                    isLoading = state.openAlbumLoading,
                    onEditPlaylistClick = if (openAlbum.id.startsWith("local-pl-")) {
                        {
                            state.overlay = OverlayState.EditPlaylist(openAlbum.id, openAlbum.title)
                        }
                    } else {
                        null
                    },
                    onPlayAlbum = {
                        state.playCollection(
                            tracks = openAlbum.tracks,
                            startIndex = 0,
                            isPlaylist = openAlbum.isPlaylist,
                            source = openAlbum.title,
                            shuffle = state.isShuffle,
                        )
                    },
                    onToggleRepeat = {
                    val next = state.toggleRepeat()
                    activeToast = when (next) {
                        uniffi.echo_core.RepeatMode.ALL -> "Repeat: All"
                        uniffi.echo_core.RepeatMode.ONE -> "Repeat: One"
                        uniffi.echo_core.RepeatMode.OFF -> "Repeat: Off"
                    }
                },
                    onToggleSaveAlbum = { state.toggleSaveAlbum(openAlbum) },
                    onTrackClick = { track ->
                        val idx = openAlbum.tracks.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
                        state.playCollection(
                            tracks = openAlbum.tracks,
                            startIndex = idx,
                            isPlaylist = openAlbum.isPlaylist,
                            source = openAlbum.title,
                        )
                    },
                    onTrackMoreClick = { track ->
                        state.overlay = OverlayState.ContextMenu(track)
                    },
                    onAddAllToQueue = {
                        state.addTracksToQueue(openAlbum.tracks)
                        activeToast = "Added ${openAlbum.tracks.size} songs to queue"
                    },
                    onPlayAllNext = {
                        state.playTracksNext(openAlbum.tracks)
                        activeToast = "Playing ${openAlbum.tracks.size} songs next"
                    },
                    onShufflePlay = {
                        state.playCollection(
                            tracks = openAlbum.tracks,
                            startIndex = 0,
                            isPlaylist = openAlbum.isPlaylist,
                            source = openAlbum.title,
                            shuffle = true,
                        )
                    },
                    downloadingProgress = state.activeDownloadProgress,
                    downloadedTrackIds = state.downloadedTrackIds,
                    onCancelDownload = { trackId -> state.cancelDownload(trackId) },
                    onDownloadAllClick = if (openAlbum.id.startsWith("local-pl-")) {
                        {
                            state.downloadTracks(openAlbum.tracks)
                        }
                    } else {
                        null
                    },
                    onMoveDownloadTrack = if (openAlbum.id == DOWNLOADS_ALBUM_ID) {
                        { fromIdx, toIdx ->
                            state.moveDownloadedTrack(fromIdx, toIdx) { ordered ->
                                if (!isInspection) {
                                    DownloadsOrderPrefs.saveOrder(context, ordered)
                                }
                            }
                        }
                    } else {
                        null
                    },
                    hasCustomDownloadsOrder = state.downloadsOrderIds.isNotEmpty(),
                    onResetDownloadsOrder = if (openAlbum.id == DOWNLOADS_ALBUM_ID) {
                        {
                            state.resetDownloadsOrder {
                                if (!isInspection) {
                                    DownloadsOrderPrefs.clearOrder(context)
                                }
                            }
                            activeToast = "Reset Downloads order"
                        }
                    } else {
                        null
                    },
                    onDeleteAllDownloads = if (openAlbum.id == DOWNLOADS_ALBUM_ID) {
                        {
                            state.deleteAllDownloads()
                            if (!isInspection) {
                                DownloadsOrderPrefs.clearOrder(context)
                            }
                        }
                    } else {
                        null
                    },
                )
            } else if (openArtist != null) {
                ArtistDetailScreen(
                    artist = openArtist,
                    isLoading = state.openArtistLoading,
                    shadersEnabled = shadersEnabled,
                    onPlayTopSongs = {
                        state.playCollection(
                            tracks = openArtist.tracks,
                            startIndex = 0,
                            isPlaylist = false,
                            source = openArtist.name,
                            shuffle = false,
                        )
                    },
                    onShuffleTopSongs = {
                        state.playCollection(
                            tracks = openArtist.tracks,
                            startIndex = 0,
                            isPlaylist = false,
                            source = openArtist.name,
                            shuffle = true,
                        )
                    },
                    onTrackClick = { idx, _ ->
                        state.playCollection(
                            tracks = openArtist.tracks,
                            startIndex = idx,
                            isPlaylist = false,
                            source = openArtist.name,
                        )
                    },
                    onTrackMoreClick = { track ->
                        state.overlay = OverlayState.ContextMenu(track)
                    },
                    onAlbumClick = { alb ->
                        state.openAlbumDetail(alb, coroutineScope)
                    },
                    onSimilarArtistClick = { sim ->
                        state.openArtistDetail(sim, coroutineScope)
                    },
                    onAddAllToQueue = {
                        state.addTracksToQueue(openArtist.tracks)
                        activeToast = "Added ${openArtist.tracks.size} songs to queue"
                    },
                    onPlayAllNext = {
                        state.playTracksNext(openArtist.tracks)
                        activeToast = "Playing ${openArtist.tracks.size} songs next"
                    },
                )
            } else {
                Crossfade(targetState = state.currentTab, label = "tabCrossfade") { tab ->
                    when (tab) {
                        NavTab.Home -> {
                            val homeSnap = backendSnapshot
                            val homeLoading = homeSnap != null &&
                                (homeSnap.homeStatus is LoadStateStatus.Loading ||
                                    homeSnap.discoverStatus is LoadStateStatus.Loading)
                            val homePicks = if (homeSnap != null) {
                                homeSnap.homePicks.map { it.toUiTrack(state.rustSavedTrackIdSet) }
                            } else {
                                FakeData.topPicks
                            }
                            val recentRow = if (homeSnap != null) {
                                homeSnap.homeRecentlyPlayed.map { it.toUiTrack(state.rustSavedTrackIdSet) }
                            } else {
                                FakeData.recentlyPlayedRow1
                            }
                            val featuredPlaylists = if (homeSnap != null) {
                                homeSnap.homePlaylists.map { it.toUiCardTrack(state.rustSavedAlbumIdSet) }
                            } else {
                                FakeData.recentlyPlayedRow2
                            }
                            val discoverLatest = homeSnap?.discoverLatest?.map {
                                it.toUiCardTrack(state.rustSavedAlbumIdSet)
                            }.orEmpty()
                            val discoverArtists = homeSnap?.discoverArtists?.map {
                                it.toArtistSummary()
                            }.orEmpty()

                            HomeScreen(
                                topPicks = homePicks,
                                recentRow1 = recentRow,
                                recentRow2 = featuredPlaylists,
                                isTrackSaved = state::isTrackSaved,
                                isLoading = homeLoading,
                                glassTopPicks = effectiveShaderSettings.glassTopPicks,
                                discoverLatest = discoverLatest,
                                discoverArtists = discoverArtists,
                                onRefresh = if (repository != null) {
                                    {
                                        repository.loadHome(forceRefresh = true)
                                        repository.refreshDiscover()
                                    }
                                } else {
                                    null
                                },
                                onTopPickClick = { item ->
                                    if (item.isPlaylist || (repository == null && item.id == FakeData.somedayTrack.id)) {
                                        if (repository != null) {
                                            state.openAlbumDetail(
                                                item.toRustAlbumItem().toUiAlbum(state.rustSavedAlbumIdSet),
                                                coroutineScope,
                                            )
                                        } else {
                                            state.openAlbumDetail(FakeData.humanAlbum)
                                        }
                                    } else {
                                        state.playTrack(item, expand = false, source = "Home")
                                    }
                                },
                                onRecentClick = { item ->
                                    if (repository != null && item.isPlaylist) {
                                        state.openAlbumDetail(
                                            item.toRustAlbumItem().toUiAlbum(state.rustSavedAlbumIdSet),
                                            coroutineScope,
                                        )
                                    } else if (repository == null && item.id == FakeData.somedayTrack.id) {
                                        state.openAlbumDetail(FakeData.humanAlbum)
                                    } else {
                                        state.playTrack(item, expand = false, source = "Home")
                                    }
                                },
                                onDiscoverClick = { item ->
                                    if (repository != null) {
                                        state.openAlbumDetail(
                                            item.toRustAlbumItem().toUiAlbum(state.rustSavedAlbumIdSet),
                                            coroutineScope,
                                        )
                                    } else {
                                        state.openAlbumDetail(FakeData.humanAlbum)
                                    }
                                },
                                onArtistClick = { artist ->
                                    state.openArtistDetail(artist, coroutineScope)
                                },
                                onToggleSave = { item ->
                                    if (repository != null && (item.isPlaylist || (item.albumId != null && item.durationSecs <= 1))) {
                                        repository.toggleSaveAlbum(item.toRustAlbumItem())
                                    } else {
                                        state.toggleSaveTrack(item)
                                    }
                                },
                                onCardMoreClick = { item, anchor ->
                                    state.overlay = OverlayState.CardMenuPopup(item, anchor)
                                },
                                onCardLongClick = { item ->
                                    state.overlay = OverlayState.ContextMenu(item)
                                },
                            )
                        }

                        NavTab.Saved -> {
                            val savedSnap = backendSnapshot
                            val favTracks = if (savedSnap != null) {
                                savedSnap.savedTracks.take(4).map { it.toUiTrack(state.rustSavedTrackIdSet) }
                            } else {
                                FakeData.topPicks
                            }
                            val savedSongs = if (savedSnap != null) {
                                savedSnap.savedTracks.map { it.toUiTrack(state.rustSavedTrackIdSet) }
                            } else {
                                FakeData.recentlyPlayedRow1
                            }
                            val savedPlaylists = if (savedSnap != null) {
                                val custom = savedSnap.customPlaylists.map { it.toUiCardTrack() }
                                val albums = savedSnap.savedAlbums.map { it.toUiCardTrack(state.rustSavedAlbumIdSet) }
                                (custom + albums).distinctBy { it.id }
                            } else {
                                FakeData.recentlyPlayedRow2
                            }

                            SavedScreen(
                                favorites = favTracks,
                                savedSongs = savedSongs,
                                savedPlaylists = savedPlaylists,
                                isTrackSaved = state::isTrackSaved,
                                onFavoriteClick = { item ->
                                    if (repository == null && item.isPlaylist) {
                                        state.openAlbumDetail(FakeData.humanAlbum)
                                    } else {
                                        state.playCollection(
                                            tracks = favTracks,
                                            startIndex = favTracks.indexOfFirst { it.id == item.id }.coerceAtLeast(0),
                                            isPlaylist = false,
                                            source = "Library",
                                        )
                                    }
                                },
                                onSongClick = { item ->
                                    val idx = savedSongs.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                                    state.playCollection(
                                        tracks = savedSongs,
                                        startIndex = idx,
                                        isPlaylist = false,
                                        source = "Library",
                                    )
                                },
                                onPlaylistClick = { item ->
                                    if (repository == null) {
                                        state.openAlbumDetail(FakeData.humanAlbum)
                                    } else if (item.id.startsWith("local-pl-")) {
                                        val pl = savedSnap?.customPlaylists?.firstOrNull { it.id == item.id }
                                        if (pl != null) {
                                            state.openAlbumDetail(
                                                pl.toUiAlbum(state.rustSavedTrackIdSet),
                                                coroutineScope,
                                            )
                                        }
                                    } else {
                                        state.openAlbumDetail(
                                            item.toRustAlbumItem().toUiAlbum(state.rustSavedAlbumIdSet),
                                            coroutineScope,
                                        )
                                    }
                                },
                                onPlaylistMoreClick = { item, anchor ->
                                    if (item.id.startsWith("local-pl-")) {
                                        state.overlay = OverlayState.EditPlaylist(item.id, item.title)
                                    } else {
                                        state.overlay = OverlayState.CardMenuPopup(item, anchor)
                                    }
                                },
                                onCreatePlaylistClick = if (repository != null) {
                                    { state.overlay = OverlayState.CreatePlaylist }
                                } else {
                                    null
                                },
                                downloadedCount = state.downloadedTracks.size,
                                downloadedCoverUrl = state.downloadedTracks
                                    .firstOrNull { !it.thumbnailUrl.isNullOrBlank() }
                                    ?.thumbnailUrl,
                                onOpenDownloads = state::openDownloads,
                                glassTopPicks = effectiveShaderSettings.glassTopPicks,
                                onToggleSave = { item ->
                                    if (repository != null && item.albumId == item.id) {
                                        repository.toggleSaveAlbum(item.toRustAlbumItem())
                                    } else {
                                        state.toggleSaveTrack(item)
                                    }
                                },
                                onMoreClick = { item, anchor ->
                                    state.overlay = OverlayState.CardMenuPopup(item, anchor)
                                },
                                onCardLongClick = { item ->
                                    state.overlay = OverlayState.ContextMenu(item)
                                },
                            )
                        }

                        NavTab.Search -> SearchTabScreen(
                            repository = repository,
                            backendSnapshot = backendSnapshot,
                            onSelectTrack = { track ->
                                state.playTrack(track, expand = true, source = "Search")
                            },
                            onSelectAlbum = { item ->
                                state.openAlbumDetail(
                                    item.toRustAlbumItem().toUiAlbum(state.rustSavedAlbumIdSet),
                                    coroutineScope,
                                )
                            },
                            onSelectArtist = { artist ->
                                state.openArtistDetail(artist, coroutineScope)
                            },
                            onMoreClick = { track, anchor ->
                                state.overlay = OverlayState.CardMenuPopup(track, anchor)
                            },
                        )

                        NavTab.Settings -> {
                            val currentAppSettings = backendSnapshot?.let { snapshotToAppSettings(it) }
                            SettingsScreen(
                                sections = state.settingsSections,
                                expandedIds = state.expandedSettingsIds,
                                toggles = state.settingsToggles,
                                onToggleExpand = { id ->
                                    val cur = state.expandedSettingsIds[id] ?: false
                                    state.expandedSettingsIds[id] = !cur
                                    if (!cur && repository != null && id == "audio") {
                                        storageStats = repository.measureTempStorage()
                                    }
                                },
                                onToggleSetting = { id ->
                                    val cur = state.settingsToggles[id] ?: false
                                    val next = !cur
                                    state.settingsToggles[id] = next
                                    if (repository != null && currentAppSettings != null) {
                                        val updated = when (id) {
                                            "general" -> currentAppSettings.copy(
                                                shaderSettings = currentAppSettings.shaderSettings.copy(enabled = next),
                                            )
                                            "look" -> currentAppSettings.copy(
                                                shaderSettings = currentAppSettings.shaderSettings.copy(showOnBrowsePages = next),
                                            )
                                            "motion" -> currentAppSettings.copy(
                                                motionSettings = currentAppSettings.motionSettings.copy(sleekCurves = next),
                                            )
                                            "audio" -> currentAppSettings.copy(crossfadeEnabled = next)
                                            "eq" -> currentAppSettings.copy(
                                                eqSettings = currentAppSettings.eqSettings.copy(enabled = next),
                                            )
                                            "karaoke" -> currentAppSettings.copy(
                                                karaokeSettings = currentAppSettings.karaokeSettings.copy(enabled = next),
                                            )
                                            "lyrics" -> currentAppSettings.copy(
                                                lyricsSettings = currentAppSettings.lyricsSettings.copy(wordSync = next),
                                            )
                                            else -> null
                                        }
                                        if (updated != null) {
                                            repository.updateSettings(updated)
                                        }
                                    }
                                },
                                glassConfigs = state.glassConfigs,
                                glassTunerUnlocked = glassTunerUnlocked,
                                onGlassTunerUnlockedChange = { unlocked ->
                                    glassTunerUnlocked = unlocked
                                    if (!isInspection) {
                                        GlassConfigPrefs.setTunerUnlocked(context, unlocked)
                                    }
                                },
                                onGlassConfigsChange = { updated ->
                                    state.glassConfigs = updated
                                    if (!isInspection) {
                                        GlassConfigPrefs.save(context, updated)
                                    }
                                },
                                onResetGlassTarget = { target ->
                                    state.resetGlassConfig(target)
                                    if (!isInspection) {
                                        GlassConfigPrefs.save(context, state.glassConfigs)
                                    }
                                },
                                onResetAllGlass = {
                                    state.resetAllGlassConfigs()
                                    if (!isInspection) {
                                        GlassConfigPrefs.save(context, state.glassConfigs)
                                    }
                                },
                                onShowToast = { msg -> activeToast = msg },
                                appSettings = currentAppSettings,
                                storageStats = storageStats,
                                onUpdateAppSettings = if (repository != null) {
                                    { updated -> repository.updateSettings(updated) }
                                } else {
                                    null
                                },
                                onClearCache = if (repository != null) {
                                    {
                                        motionArtManager?.clearCache()
                                        aiStemSeparator?.clearStemCache()
                                        repository.clearTempFiles()
                                        storageStats = repository.measureTempStorage()
                                    }
                                } else {
                                    null
                                },
                                audioLevel = shaderEngine.audioLevelSmoothed,
                                beatPulse = shaderEngine.beatPulse,
                                onAudioTabVisibleChanged = { isAudioSettingsTabVisible = it },
                                karaokeStatus = when {
                                    backendSnapshot?.karaokeSettings?.enabled == true &&
                                        backendSnapshot.karaokeSettings.method == KaraokeMethod.AI_STEM_SEPARATION -> aiStatus
                                    backendSnapshot?.karaokeSettings?.enabled == true ->
                                        KaraokeRuntimeStatus.DspActive(backendSnapshot.karaokeSettings.method)
                                    aiStatus is KaraokeRuntimeStatus.AiDownloadingModel -> aiStatus
                                    else -> KaraokeRuntimeStatus.Off
                                },
                                isAiModelDownloaded = isAiModelDownloaded,
                                onRefreshLyrics = if (repository != null) {
                                    { repository.fetchLyricsForCurrent(forceRefresh = true, targetSource = null) }
                                } else {
                                    null
                                },
                                onExportJson = { msg -> activeToast = msg },
                                onImportJson = { msg -> activeToast = msg },
                                onResetSettings = { msg -> activeToast = msg },
                                onDownloadAiModel = if (aiStemSeparator != null) {
                                    { aiStemSeparator.downloadModel() }
                                } else {
                                    null
                                },
                                onDeleteAiModel = if (aiStemSeparator != null) {
                                    { aiStemSeparator.deleteModel() }
                                } else {
                                    null
                                },
                                portraitCoverTransition = portraitCoverTransition,
                                fullBleedCoverTransition = fullBleedCoverTransition,
                                landscapeCoverTransition = landscapeCoverTransition,
                                onPortraitCoverTransitionChange = { style ->
                                    portraitCoverTransition = style
                                    CoverTransitionPrefs.savePortrait(context, style)
                                },
                                onFullBleedCoverTransitionChange = { style ->
                                    fullBleedCoverTransition = style
                                    CoverTransitionPrefs.saveFullBleed(context, style)
                                },
                                onLandscapeCoverTransitionChange = { style ->
                                    landscapeCoverTransition = style
                                    CoverTransitionPrefs.saveLandscape(context, style)
                                },
                                currentVersionName = currentVersionName,
                                updateCheckState = updateCheckState,
                                autoCheckUpdates = autoCheckUpdates,
                                hideUpdateNotifications = hideUpdateNotifications,
                                onCheckForUpdates = { triggerUpdateCheck(manual = true) },
                                onToggleAutoCheckUpdates = { enabled ->
                                    autoCheckUpdates = enabled
                                    if (!isInspection) {
                                        UpdatePrefs.setAutoCheckEnabled(context, enabled)
                                    }
                                    if (enabled && updateCheckState is UpdateCheckState.Idle) {
                                        triggerUpdateCheck(manual = false)
                                    }
                                },
                                onToggleHideUpdateNotifications = { hidden ->
                                    hideUpdateNotifications = hidden
                                    if (!isInspection) {
                                        UpdatePrefs.setHideNotificationsEnabled(context, hidden)
                                    }
                                },
                                onOpenReleaseUrl = { url ->
                                    runCatching {
                                        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                    }.onFailure {
                                        activeToast = "Unable to open release link"
                                    }
                                },
                                onClearStemCache = if (aiStemSeparator != null && repository != null) {
                                    {
                                        aiStemSeparator.clearStemCache()
                                        storageStats = repository.measureTempStorage()
                                    }
                                } else {
                                    null
                                },
                                onQuitApp = {
                                    state.stopPlayback()
                                    runCatching {
                                        context.stopService(Intent(context, EchoPlaybackService::class.java))
                                    }
                                    (context as? Activity)?.finishAndRemoveTask()
                                },
                                sleepTimerOption = state.sleepTimerOption,
                                sleepTimerRemainingMs = state.sleepTimerRemainingMs,
                                onSelectSleepTimer = { opt ->
                                    state.setSleepTimer(opt)
                                    activeToast = if (opt == SleepTimerOption.Off) {
                                        "Sleep timer cancelled"
                                    } else {
                                        "Sleep timer set: ${opt.label}"
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }

        // 2. SIBLING CHROME: Top bar & Floating Bottom Dock (slides below screen when player opens)
        AnimatedVisibility(
            visible = !state.isPlayerExpanded && topBarVisible,
            enter = slideInVertically(
                tween(durationMillis = 220, easing = FastOutSlowInEasing),
            ) { -it } + fadeIn(tween(180)),
            exit = slideOutVertically(
                tween(durationMillis = 180, easing = FastOutSlowInEasing),
            ) { -it } + fadeOut(tween(140)),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            EchoTopBar(
                liquidState = mainState,
                showBack = state.openAlbum != null || state.openArtist != null,
                shadersEnabled = shadersEnabled,
                onBackClick = state::closeDetailScreen,
                onSearchClick = { state.overlay = OverlayState.SearchSheet },
            )
        }

        // Scrim-free Liquid Glass Toast, Offline Pill & Error Banner (top sibling chrome)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .zIndex(25f)
                .statusBarsPadding()
                .padding(top = 60.dp, start = 20.dp, end = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AnimatedVisibility(visible = isOffline && !state.isPlayerExpanded) {
                Box(
                    modifier = Modifier
                        .echoLiquid(
                            state = mainState,
                            target = GlassTarget.Popup,
                            shape = RoundedCornerShape(20.dp),
                            enabled = shadersEnabled,
                        )
                        .border(1.dp, EchoColors.GlassBorder, RoundedCornerShape(20.dp))
                        .clickable { state.openDownloads() }
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "Offline • Open Downloads (${state.downloadedTracks.size})",
                        style = EchoTextStyles.MiniPlayerArtist,
                        color = EchoColors.White,
                        maxLines = 1,
                    )
                }
            }
            AnimatedVisibility(visible = activeToast != null) {
                activeToast?.let { msg ->
                    Box(
                        modifier = Modifier
                            .echoLiquid(
                                state = mainState,
                                target = GlassTarget.Popup,
                                shape = RoundedCornerShape(20.dp),
                                enabled = shadersEnabled,
                            )
                            .border(1.dp, EchoColors.GlassBorder, RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                    ) {
                        Text(
                            text = msg,
                            style = EchoTextStyles.MiniPlayerArtist,
                            color = EchoColors.White,
                            maxLines = 1,
                        )
                    }
                }
            }

            AnimatedVisibility(visible = errorBanner != null && !state.isPlayerExpanded) {
                errorBanner?.let { banner ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .echoLiquid(
                                state = mainState,
                                target = GlassTarget.Popup,
                                shape = RoundedCornerShape(14.dp),
                                enabled = shadersEnabled,
                            )
                            .border(1.dp, Color(0x66FF5E5E), RoundedCornerShape(14.dp))
                            .clickable {
                                state.overlay = OverlayState.ErrorDetail(banner.summary, banner.rawDetail)
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = banner.summary,
                            style = EchoTextStyles.MiniPlayerArtist,
                            color = EchoColors.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = "Dismiss",
                            style = EchoTextStyles.MiniPlayerArtist.copy(fontWeight = FontWeight.SemiBold),
                            color = EchoColors.TextSecondary,
                            modifier = Modifier
                                .clickable { repository?.dismissErrorBanner() }
                                .padding(start = 10.dp),
                        )
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !state.isPlayerExpanded,
            enter = slideInVertically(
                animationSpec = tween(
                    durationMillis = 260,
                    delayMillis = 90,
                    easing = FastOutSlowInEasing,
                ),
            ) { it + 120 } + fadeIn(tween(220, delayMillis = 90)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
            ) { it + 120 } + fadeOut(tween(160)),
            modifier = Modifier.align(Alignment.BottomCenter),
        ) {
            val track = state.currentTrack
            val bottomDockModifier = Modifier
                .navigationBarsPadding()
                .padding(bottom = 18.dp, start = 16.dp, end = 16.dp)

            if (track == null) {
                EchoBottomNav(
                    liquidState = mainState,
                    currentTab = state.currentTab,
                    collapsedToActiveOnly = false,
                    shadersEnabled = shadersEnabled,
                    isLandscape = isLandscape,
                    showSettingsUpdateBadge = showUpdateBadge,
                    onSelectTab = state::selectTab,
                    modifier = bottomDockModifier,
                )
            } else {
                val durMs = (track.durationSecs.coerceAtLeast(1) * 1000L)
                val progress = (state.positionMs.toFloat() / durMs.toFloat()).coerceIn(0f, 1f)
                val dockGap by animateDpAsState(
                    targetValue = if (state.miniPlayerExpandedPill) 6.dp else 10.dp,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = 420f,
                    ),
                    label = "dockGap",
                )
                Row(
                    modifier = bottomDockModifier,
                    horizontalArrangement = Arrangement.spacedBy(dockGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    EchoBottomNav(
                        liquidState = mainState,
                        currentTab = state.currentTab,
                        collapsedToActiveOnly = state.miniPlayerExpandedPill,
                        shadersEnabled = shadersEnabled,
                        isLandscape = isLandscape,
                        showSettingsUpdateBadge = showUpdateBadge,
                        onSelectTab = { tab ->
                            if (state.miniPlayerExpandedPill) {
                                state.miniPlayerExpandedPill = false
                            } else {
                                state.selectTab(tab)
                            }
                        },
                    )
                    AnimatedContent(
                        targetState = state.miniPlayerExpandedPill,
                        label = "miniPlayerMorph",
                        transitionSpec = {
                            (fadeIn(tween(180)) + scaleIn(
                                initialScale = 0.96f,
                                animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing),
                            ))
                                .togetherWith(fadeOut(tween(120)) + scaleOut(targetScale = 0.96f))
                                .using(
                                    SizeTransform(clip = false) { _, _ ->
                                        spring(
                                            dampingRatio = Spring.DampingRatioNoBouncy,
                                            stiffness = 420f,
                                        )
                                    },
                                )
                        },
                    ) { expandedPill ->
                        if (expandedPill) {
                            MiniPlayerExpandedPill(
                                liquidState = mainState,
                                track = track,
                                isPlaying = state.isPlaying,
                                shadersEnabled = shadersEnabled,
                                trackChangeDirection = state.trackChangeDirection,
                                onExpandPlayer = { state.isPlayerExpanded = true },
                                onTogglePlayPause = state::togglePlayPause,
                                onNext = { state.playNextTrack(expand = false) },
                            )
                        } else {
                            MiniPlayerDisc(
                                liquidState = mainState,
                                track = track,
                                progress = progress,
                                isPlaying = state.isPlaying,
                                shadersEnabled = shadersEnabled,
                                onClick = { state.miniPlayerExpandedPill = true },
                            )
                        }
                    }
                }
            }
        }

        // 3. MAXIMIZED PLAYER OVERLAY (sibling of main content Box; owns its own playerState)
        AnimatedVisibility(
            visible = state.isPlayerExpanded && state.currentTrack != null,
            enter = slideInVertically(
                animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            ) { it } + fadeIn(tween(220)),
            exit = slideOutVertically(
                animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
            ) { it } + fadeOut(tween(180)),
        ) {
            val activeTrack = state.currentTrack ?: FakeData.somedayTrack
            val snapForPlayer = backendSnapshot
            MaximizedPlayer(
                track = activeTrack,
                mode = state.playerMode,
                playbackSource = state.playbackSource,
                trackChangeDirection = state.trackChangeDirection,
                isPlaying = state.isPlaying,
                isSaved = state.isTrackSaved(activeTrack),
                positionMsProvider = { state.positionMs },
                isLandscape = isLandscape,
                showRemainingTime = state.showRemainingTime,
                repeatActive = state.isRepeat,
                repeatMode = state.repeatMode,
                shuffleActive = state.isShuffle,
                volume = state.volume,
                translateActive = state.translateActive,
                lyricSourceLabel = state.lyricSourceLabel,
                ytmActive = state.ytmInstrumentalActive,
                karaokeActive = state.karaokeActive,
                karaokeVocalLevel = state.karaokeVocalLevel,
                shadersEnabled = shadersEnabled,
                portraitCoverTransition = portraitCoverTransition,
                fullBleedCoverTransition = fullBleedCoverTransition,
                landscapeCoverTransition = landscapeCoverTransition,
                lyricsLines = if (repository == null) FakeData.lyricsLines else emptyList(),
                lyricsData = snapForPlayer?.lyrics,
                lyricsStatus = snapForPlayer?.lyricsStatus,
                lyricsOffsetMs = snapForPlayer?.lyricsSettings?.offsetMs ?: 0L,
                lyricsTheme = snapForPlayer?.lyricsSettings?.theme ?: uniffi.echo_core.LyricsTheme.SPOTLIGHT,
                lyricsAttempts = snapForPlayer?.lyricsAttempts.orEmpty(),
                karaokeMethod = snapForPlayer?.karaokeSettings?.method ?: KaraokeMethod.HARD_PHASE_CANCEL,
                shaderSettings = effectiveShaderSettings,
                shaderEngine = shaderEngine,
                artworkPalette = artworkPalette,
                coverLuminance = artworkState.coverLuminance,
                lyricsSettings = snapForPlayer?.lyricsSettings,
                audioLevel = shaderEngine.audioLevelSmoothed,
                motionArtPath = motionArtPath,
                karaokeStatus = when {
                    snapForPlayer?.karaokeSettings?.enabled == true &&
                        snapForPlayer.karaokeSettings.method == KaraokeMethod.AI_STEM_SEPARATION -> aiStatus
                    snapForPlayer?.karaokeSettings?.enabled == true ->
                        KaraokeRuntimeStatus.DspActive(snapForPlayer.karaokeSettings.method)
                    aiStatus is KaraokeRuntimeStatus.AiDownloadingModel -> aiStatus
                    else -> KaraokeRuntimeStatus.Off
                },
                isAiModelDownloaded = isAiModelDownloaded,
                onDownloadAiModel = if (aiStemSeparator != null) {
                    { aiStemSeparator.downloadModel() }
                } else {
                    null
                },
                queue = state.upNextQueue,
                autoPlayEnabled = state.autoPlayEnabled,
                onMinimize = { state.isPlayerExpanded = false },
                onModeChange = state::updatePlayerMode,
                onToggleQueue = state::toggleQueueMode,
                onToggleLyrics = {
                    state.toggleLyricsMode()
                    if (repository != null && state.playerMode == PlayerMode.Lyrics) {
                        val cur = repository.state.value
                        if (cur.lyrics == null && cur.lyricsStatus !is LoadStateStatus.Loading) {
                            repository.fetchLyricsForCurrent(forceRefresh = false, targetSource = null)
                        }
                    }
                },
                onToggleCoverLayout = state::toggleCoverLayout,
                onPlayQueueItem = state::playFromQueue,
                onMoveQueueItem = state::moveQueueItem,
                onRemoveQueueItem = state::removeQueueItem,
                onShuffleQueue = state::shuffleQueue,
                onClearQueue = state::clearQueue,
                onToggleAutoPlay = state::toggleAutoPlay,
                onRefillQueue = state::refillDefaultQueue,
                onToggleSave = { state.toggleSaveTrack(activeTrack) },
                onMoreClick = { state.overlay = OverlayState.ContextMenu(activeTrack) },
                onToggleRemainingTime = { state.showRemainingTime = !state.showRemainingTime },
                onSeekFraction = state::seekToFraction,
                onPrevClick = { state.playPrevTrack(expand = true) },
                onPlayPauseClick = state::togglePlayPause,
                onNextClick = { state.playNextTrack(expand = true) },
                onAudioDeviceClick = { state.overlay = OverlayState.AudioDevices },
                onToggleRepeat = {
                    val next = state.toggleRepeat()
                    activeToast = when (next) {
                        uniffi.echo_core.RepeatMode.ALL -> "Repeat: All"
                        uniffi.echo_core.RepeatMode.ONE -> "Repeat: One"
                        uniffi.echo_core.RepeatMode.OFF -> "Repeat: Off"
                    }
                },
                onToggleShuffle = state::toggleShuffle,
                onVolumeChange = { level ->
                    state.setVolumeLevel(level)
                    syncAudioManagerVolume(level)
                },
                onToggleMute = {
                    state.toggleMute()
                    syncAudioManagerVolume(state.volume)
                },
                onToggleTranslate = {
                    if (repository != null && snapForPlayer != null) {
                        val next = !(snapForPlayer.lyricsSettings.translateLyrics || snapForPlayer.lyricsSettings.romanizeLyrics)
                        state.translateActive = next
                        val appCfg = snapshotToAppSettings(snapForPlayer).copy(
                            lyricsSettings = snapForPlayer.lyricsSettings.copy(
                                translateLyrics = next,
                                romanizeLyrics = next,
                            ),
                        )
                        repository.updateSettings(appCfg)
                        repository.fetchLyricsForCurrent(
                            forceRefresh = false,
                            targetSource = snapForPlayer.lyrics?.source,
                        )
                    } else {
                        state.translateActive = !state.translateActive
                    }
                },
                onCycleLyricSource = {
                    state.lyricSourceLabel = when (state.lyricSourceLabel) {
                        "LRCLIB" -> "UNISON"
                        "UNISON" -> "BOIDU"
                        else -> "LRCLIB"
                    }
                },
                onSelectLyricSource = { state.lyricSourceLabel = it },
                onSelectLyricsSourceEnum = { sourceEnum ->
                    repository?.fetchLyricsForCurrent(forceRefresh = true, targetSource = sourceEnum)
                },
                onOffsetChange = { newOffsetMs ->
                    repository?.setLyricsOffsetMs(newOffsetMs)
                },
                onSelectLyricsTheme = { newTheme ->
                    if (repository != null && snapForPlayer != null) {
                        repository.updateSettings(
                            applyLyricsThemePreset(snapshotToAppSettings(snapForPlayer), newTheme),
                        )
                    }
                },
                onToggleYtm = { state.ytmInstrumentalActive = !state.ytmInstrumentalActive },
                onSelectKaraokeMode = { state.ytmInstrumentalActive = it },
                onSelectKaraokeMethod = { method ->
                    if (repository != null && snapForPlayer != null) {
                        val nextCfg = snapForPlayer.karaokeSettings.copy(method = method)
                        repository.updateKaraoke(nextCfg)
                    }
                },
                onToggleKaraoke = {
                    if (repository != null && snapForPlayer != null) {
                        val nextEnabled = !snapForPlayer.karaokeSettings.enabled
                        state.karaokeActive = nextEnabled
                        repository.updateKaraoke(
                            snapForPlayer.karaokeSettings.copy(enabled = nextEnabled),
                        )
                    } else {
                        state.karaokeActive = !state.karaokeActive
                    }
                },
                onKaraokeVocalLevelChange = { level ->
                    val clamped = level.coerceIn(0f, 1f)
                    state.karaokeVocalLevel = clamped
                    if (repository != null && snapForPlayer != null) {
                        repository.updateKaraoke(
                            snapForPlayer.karaokeSettings.copy(vocalReduction = clamped),
                        )
                    }
                },
                onSeekToMs = state::seekToMs,
                modifier = Modifier.liquefiable(mainState),
            )
        }

        // 4. MODAL OVERLAYS (siblings of liquefiable layers using mainState)
        AnimatedContent(
            targetState = state.overlay,
            label = "overlayTransition",
            transitionSpec = {
                val enter = when (targetState) {
                    OverlayState.None -> EnterTransition.None
                    OverlayState.SearchSheet ->
                        slideInVertically(EchoMotion.SpatialIntOffsetSpring) { -it / 6 } +
                            scaleIn(
                                initialScale = 0.95f,
                                animationSpec = EchoMotion.SpatialFloatSpring,
                            ) +
                            fadeIn(tween(180))
                    is OverlayState.CardMenuPopup,
                    is OverlayState.ContextMenu,
                    OverlayState.AudioDevices,
                    OverlayState.CreatePlaylist,
                    is OverlayState.EditPlaylist,
                    is OverlayState.AddToPlaylist,
                    is OverlayState.ErrorDetail ->
                        scaleIn(
                            initialScale = 0.92f,
                            animationSpec = EchoMotion.SpatialFloatSpring,
                        ) +
                            fadeIn(tween(180))
                }
                val exit = when (initialState) {
                    OverlayState.None -> ExitTransition.None
                    OverlayState.SearchSheet ->
                        slideOutVertically(tween(130)) { -it / 8 } +
                            scaleOut(targetScale = 0.95f) +
                            fadeOut(tween(130))
                    is OverlayState.CardMenuPopup,
                    is OverlayState.ContextMenu,
                    OverlayState.AudioDevices,
                    OverlayState.CreatePlaylist,
                    is OverlayState.EditPlaylist,
                    is OverlayState.AddToPlaylist,
                    is OverlayState.ErrorDetail ->
                        scaleOut(targetScale = 0.94f) + fadeOut(tween(130))
                }
                enter.togetherWith(exit).using(SizeTransform(clip = false))
            },
        ) { ov ->
            when (ov) {
                OverlayState.None -> Unit

                is OverlayState.CardMenuPopup -> {
                    val density = LocalDensity.current
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                onClick = { state.overlay = OverlayState.None },
                            ),
                    ) {
                        val popupWidthPx = with(density) { 136.dp.roundToPx() }
                        val popupHeightPx = with(density) { 104.dp.roundToPx() }
                        val marginPx = with(density) { 12.dp.roundToPx() }
                        val maxX = (constraints.maxWidth - popupWidthPx - marginPx).coerceAtLeast(marginPx)
                        val maxY = (constraints.maxHeight - popupHeightPx - marginPx).coerceAtLeast(marginPx)
                        val xPx = (ov.anchorOffset.x.roundToInt() - popupWidthPx / 2).coerceIn(marginPx, maxX)
                        val yPx = (ov.anchorOffset.y.roundToInt() - popupHeightPx - marginPx / 2).coerceIn(marginPx, maxY)

                        MenuPopup(
                            liquidState = mainState,
                            isSaved = state.isTrackSaved(ov.track),
                            shadersEnabled = shadersEnabled,
                            isDownloaded = state.isTrackDownloaded(ov.track),
                            isDownloading = state.isTrackDownloading(ov.track),
                            onSave = {
                                state.toggleSaveTrack(ov.track)
                                state.overlay = OverlayState.None
                            },
                            onAddToQueue = {
                                state.addToQueue(ov.track)
                                state.overlay = OverlayState.None
                            },
                            onAddToPlaylist = {
                                state.overlay = OverlayState.AddToPlaylist(ov.track)
                            },
                            onDownload = if (repository != null && isValidYtmVideoId(ov.track.id)) {
                                {
                                    state.toggleDownloadTrack(ov.track)
                                    state.overlay = OverlayState.None
                                }
                            } else {
                                null
                            },
                            modifier = Modifier.offset { IntOffset(xPx, yPx) },
                        )
                    }
                }

                is OverlayState.ContextMenu -> {
                    ContextMenuSheet(
                        liquidState = mainState,
                        track = ov.track,
                        isSaved = state.isTrackSaved(ov.track),
                        shadersEnabled = shadersEnabled,
                        isDownloaded = state.isTrackDownloaded(ov.track),
                        isDownloading = state.isTrackDownloading(ov.track),
                        onDownloadClick = { state.toggleDownloadTrack(ov.track) },
                        keepScreenAwake = if (state.isPlayerExpanded) state.keepScreenAwake else null,
                        onToggleKeepScreenAwake = if (state.isPlayerExpanded) {
                            {
                                state.keepScreenAwake = !state.keepScreenAwake
                                activeToast = if (state.keepScreenAwake) {
                                    "Screen sleep paused"
                                } else {
                                    "Screen sleep restored"
                                }
                            }
                        } else {
                            null
                        },
                        onDismiss = { state.overlay = OverlayState.None },
                        onPlay = {
                            val source = state.openAlbum?.title ?: state.openArtist?.name ?: when (state.currentTab) {
                                NavTab.Home -> "Home"
                                NavTab.Saved -> "Library"
                                NavTab.Search -> "Search"
                                NavTab.Settings -> "Settings"
                            }
                            state.playTrack(ov.track, expand = true, source = source)
                        },
                        onPlayNext = { state.playNextUp(ov.track) },
                        onToggleSave = { state.toggleSaveTrack(ov.track) },
                        onAddToQueue = {
                            state.addToQueue(ov.track)
                            state.overlay = OverlayState.None
                        },
                        onAddToPlaylist = {
                            state.overlay = OverlayState.AddToPlaylist(ov.track)
                        },
                        onCreateStation = {
                            state.playTrack(ov.track, expand = true, source = "Radio")
                        },
                        onGoToArtist = ov.track.artistId?.takeIf { it.isNotBlank() }?.let { artId ->
                            {
                                state.isPlayerExpanded = false
                                state.openArtistDetail(
                                    ArtistSummary(id = artId, name = ov.track.artist),
                                    coroutineScope,
                                )
                            }
                        },
                        onGoToAlbum = {
                            state.isPlayerExpanded = false
                            val albId = ov.track.albumId
                            if (repository != null && !albId.isNullOrBlank()) {
                                state.openAlbumDetail(
                                    com.leanwell.echo.model.Album(
                                        id = albId,
                                        title = ov.track.album ?: ov.track.title,
                                        artist = ov.track.artist,
                                        year = ov.track.year ?: "Album",
                                        tracks = emptyList(),
                                        thumbnailUrl = ov.track.thumbnailUrl,
                                        isPlaylist = ov.track.isPlaylist,
                                    ),
                                    coroutineScope,
                                )
                            } else if (repository == null) {
                                state.openAlbumDetail(FakeData.humanAlbum)
                            }
                        },
                        onSuggestLess = { state.suggestLessTrack(ov.track) },
                    )
                }

                OverlayState.AudioDevices -> {
                    AudioDeviceSheet(
                        liquidState = mainState,
                        track = state.currentTrack ?: FakeData.somedayTrack,
                        devices = state.devices,
                        shadersEnabled = shadersEnabled,
                        onSelectDevice = { dev ->
                            state.selectAudioDevice(dev)
                            activeToast = "Audio output: ${dev.name}"
                        },
                        onDismiss = { state.overlay = OverlayState.None },
                    )
                }

                OverlayState.SearchSheet -> {
                    QuickSearchOverlay(
                        liquidState = mainState,
                        shadersEnabled = shadersEnabled,
                        repository = repository,
                        backendSnapshot = backendSnapshot,
                        onSelectTrack = { track ->
                            state.overlay = OverlayState.None
                            state.playTrack(track, expand = true, source = "Search")
                        },
                        onSelectAlbum = { item ->
                            state.overlay = OverlayState.None
                            state.openAlbumDetail(
                                item.toRustAlbumItem().toUiAlbum(state.rustSavedAlbumIdSet),
                                coroutineScope,
                            )
                        },
                        onSelectArtist = { artist ->
                            state.overlay = OverlayState.None
                            state.openArtistDetail(artist, coroutineScope)
                        },
                        onMoreClick = { track, anchor ->
                            state.overlay = OverlayState.CardMenuPopup(track, anchor)
                        },
                        onDismiss = { state.overlay = OverlayState.None },
                    )
                }

                OverlayState.CreatePlaylist -> {
                    CreateEditPlaylistModal(
                        liquidState = mainState,
                        shadersEnabled = shadersEnabled,
                        onConfirm = { name ->
                            state.createPlaylist(name)
                            state.overlay = OverlayState.None
                        },
                        onDismiss = { state.overlay = OverlayState.None },
                    )
                }

                is OverlayState.EditPlaylist -> {
                    CreateEditPlaylistModal(
                        liquidState = mainState,
                        shadersEnabled = shadersEnabled,
                        initialName = ov.currentName,
                        isEditing = true,
                        onConfirm = { newName ->
                            state.renamePlaylist(ov.playlistId, newName)
                            state.overlay = OverlayState.None
                        },
                        onDelete = {
                            state.deletePlaylist(ov.playlistId)
                            state.overlay = OverlayState.None
                        },
                        onDismiss = { state.overlay = OverlayState.None },
                    )
                }

                is OverlayState.AddToPlaylist -> {
                    AddToPlaylistSheet(
                        liquidState = mainState,
                        shadersEnabled = shadersEnabled,
                        track = ov.track,
                        playlists = backendSnapshot?.customPlaylists.orEmpty(),
                        onSelectPlaylist = { pl ->
                            state.addTrackToPlaylist(pl.id, ov.track)
                            state.overlay = OverlayState.None
                        },
                        onCreateNewPlaylist = {
                            state.overlay = OverlayState.CreatePlaylist
                        },
                        onDismiss = { state.overlay = OverlayState.None },
                    )
                }

                is OverlayState.ErrorDetail -> {
                    ErrorDetailModal(
                        liquidState = mainState,
                        shadersEnabled = shadersEnabled,
                        summary = ov.summary,
                        rawDetail = ov.rawDetail,
                        onCopy = {
                            val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cb.setPrimaryClip(ClipData.newPlainText("Echo Error", ov.rawDetail))
                            activeToast = "Copied error details"
                        },
                        onDismiss = { state.overlay = OverlayState.None },
                    )
                }
            }
        }
    }
    }
}

private fun snapshotToAppSettings(snap: UiStateSnapshot): AppSettings = AppSettings(
    uiScale = snap.uiScale,
    lyricsSettings = snap.lyricsSettings,
    shaderSettings = snap.shaderSettings,
    motionSettings = snap.motionSettings,
    karaokeSettings = snap.karaokeSettings,
    eqSettings = snap.eqSettings,
    crossfadeEnabled = snap.crossfadeEnabled,
    crossfadeIntensity = snap.crossfadeIntensity,
    gameMode = snap.gameMode,
    includeYoutubeVideos = snap.includeYoutubeVideos,
    radioEnabled = snap.radioEnabled,
)

private enum class SearchFilter(val label: String) {
    All("All"),
    Songs("Songs"),
    Videos("Videos"),
    Albums("Albums"),
    Playlists("Playlists"),
    Artists("Artists"),
}

private fun filterSearchTracks(
    tracks: List<Track>,
    query: String,
    filter: SearchFilter,
    emptyQueryLimit: Int? = null,
): List<Track> {
    val byType = tracks.filter { track ->
        when (filter) {
            SearchFilter.All -> true
            SearchFilter.Songs -> !track.isPlaylist && !track.isVideo
            SearchFilter.Videos -> track.isVideo
            SearchFilter.Albums -> !track.isPlaylist && (track.album != null || track.id == "human")
            SearchFilter.Playlists -> track.isPlaylist
            SearchFilter.Artists -> false
        }
    }
    val q = query.trim()
    return if (q.isEmpty()) {
        if (emptyQueryLimit != null) byType.take(emptyQueryLimit) else byType
    } else {
        byType.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true)
        }
    }
}

@Composable
private fun SearchFilterRow(
    selected: SearchFilter,
    onSelect: (SearchFilter) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SearchFilter.entries.forEach { filter ->
            val isSelected = filter == selected
            val chipTint by animateColorAsState(
                targetValue = if (isSelected) EchoColors.EchoPurple.copy(alpha = 0.85f) else Color(0x22141022),
                animationSpec = tween(durationMillis = 180),
                label = "searchFilterTint",
            )
            Box(
                modifier = Modifier
                    .staticGlass(
                        shape = RoundedCornerShape(16.dp),
                        tint = chipTint,
                        borderColor = if (isSelected) EchoColors.EchoPurple else EchoColors.GlassBorder,
                    )
                    .echoPressScale(0.93f) { onSelect(filter) }
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = filter.label,
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.White,
                )
            }
        }
    }
}

@Composable
private fun SearchResultRow(
    track: Track,
    onSelectTrack: (Track) -> Unit,
    onMoreClick: (Track, Offset) -> Unit,
    horizontalPaddingDp: Int = 10,
    glassContainer: Boolean = true,
) {
    var moreAnchor by remember { mutableStateOf(Offset.Zero) }
    val rowShape = RoundedCornerShape(14.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (glassContainer) {
                    Modifier.staticGlass(
                        shape = rowShape,
                        tint = Color(0x1C141022),
                        borderColor = EchoColors.GlassBorder.copy(alpha = 0.55f),
                    )
                } else {
                    Modifier.clip(RoundedCornerShape(12.dp))
                },
            )
            .echoPressScale(0.97f) { onSelectTrack(track) }
            .padding(horizontal = horizontalPaddingDp.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        EchoArtwork(
            url = track.thumbnailUrl,
            contentDescription = track.title,
            fallbackRes = track.coverRes,
            modifier = Modifier
                .size(42.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = track.title,
                style = EchoTextStyles.CardTitle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (track.artist.isNotBlank()) {
                Text(
                    text = track.artist,
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_mini_play),
                contentDescription = "Play",
                tint = EchoColors.White,
                modifier = Modifier.size(14.dp),
            )
            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .onGloballyPositioned { moreAnchor = it.positionInRoot() }
                    .echoPressScale(0.88f) { onMoreClick(track, moreAnchor) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_more_vert),
                    contentDescription = "More options",
                    tint = EchoColors.White,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

private fun activeSearchResults(q: String, snap: UiStateSnapshot): SearchResults {
    val liveHas = snap.liveSearchResults.songs.isNotEmpty() ||
        snap.liveSearchResults.videos.isNotEmpty() ||
        snap.liveSearchResults.albums.isNotEmpty() ||
        snap.liveSearchResults.artists.isNotEmpty()
    return if (snap.searchQuery.equals(q, ignoreCase = true) &&
        (snap.searchResults.songs.isNotEmpty() || snap.searchResults.albums.isNotEmpty() || snap.searchResults.artists.isNotEmpty())
    ) {
        snap.searchResults
    } else if (liveHas) {
        snap.liveSearchResults
    } else {
        snap.searchResults
    }
}

private fun resolveLiveSearchTracks(
    query: String,
    filter: SearchFilter,
    backendSnapshot: UiStateSnapshot?,
    fallbackTracks: List<Track>,
    emptyQueryLimit: Int? = null,
): List<Track> {
    val q = query.trim()
    if (backendSnapshot == null) {
        return filterSearchTracks(fallbackTracks, query, filter, emptyQueryLimit)
    }
    if (q.isEmpty()) {
        val savedSet = backendSnapshot.savedTrackIds.toHashSet()
        val recent = backendSnapshot.searchSongHistory.map { it.toUiTrack(savedSet) }
        return if (emptyQueryLimit != null) recent.take(emptyQueryLimit) else recent
    }
    val res = activeSearchResults(q, backendSnapshot)
    val savedSet = backendSnapshot.savedTrackIds.toHashSet()
    val savedAlbSet = backendSnapshot.savedAlbumIds.toHashSet()
    val songs = res.songs.map { it.toUiTrack(savedSet) }
    val videos = res.videos.map { it.toUiTrack(savedSet) }
    val albums = res.albums.map { it.toUiCardTrack(savedAlbSet) }
    return when (filter) {
        SearchFilter.All -> (songs + videos).distinctBy { it.id }
        SearchFilter.Songs -> songs
        SearchFilter.Videos -> videos
        SearchFilter.Albums -> albums.filter { !it.isPlaylist }
        SearchFilter.Playlists -> albums.filter { it.isPlaylist }
        SearchFilter.Artists -> emptyList()
    }
}

@Composable
private fun SearchTabScreen(
    onSelectTrack: (Track) -> Unit,
    onMoreClick: (Track, Offset) -> Unit,
    repository: EchoCoreRepository? = null,
    backendSnapshot: UiStateSnapshot? = null,
    onSelectAlbum: (Track) -> Unit = {},
    onSelectArtist: (ArtistSummary) -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(SearchFilter.All) }
    val allTracks = remember {
        (FakeData.topPicks + FakeData.recentlyPlayedRow1 + FakeData.humanAlbum.tracks)
            .distinctBy { it.id }
    }
    if (repository != null) {
        LaunchedEffect(query) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                repository.liveSearch("")
            } else {
                delay(280L)
                repository.liveSearch(trimmed)
            }
        }
    }
    val filtered = remember(query, selectedFilter, backendSnapshot) {
        resolveLiveSearchTracks(query, selectedFilter, backendSnapshot, allTracks)
    }
    val artists = remember(query, backendSnapshot) {
        val q = query.trim()
        if (q.isEmpty() || backendSnapshot == null) {
            emptyList()
        } else {
            activeSearchResults(q, backendSnapshot).artists.map { it.toArtistSummary() }
        }
    }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }
    val historyQueries = backendSnapshot?.searchHistory.orEmpty()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .padding(start = 21.dp, end = 21.dp, top = 68.dp),
    ) {
        Text(
            text = "Search",
            style = EchoTextStyles.SectionTitle,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .staticGlass(
                    shape = RoundedCornerShape(22.dp),
                    tint = Color(0x26141022),
                    borderColor = EchoColors.GlassBorder,
                )
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_search),
                contentDescription = null,
                tint = EchoColors.White,
                modifier = Modifier.size(18.dp),
            )
            Spacer(modifier = Modifier.width(10.dp))
            Box(modifier = Modifier.weight(1f)) {
                if (query.isEmpty()) {
                    Text(
                        text = "Search songs, albums, artists...",
                        style = EchoTextStyles.PlayerArtist,
                        color = EchoColors.TextMuted,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = EchoTextStyles.PlayerArtist,
                    cursorBrush = SolidColor(EchoColors.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (query.isNotBlank()) repository?.submitSearch(query.trim())
                            dismissKeyboard()
                        },
                    ),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .clickable { query = "" },
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = "Clear search",
                        tint = EchoColors.TextSecondary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(12.dp))
        SearchFilterRow(
            selected = selectedFilter,
            onSelect = { selectedFilter = it },
        )

        if (query.isBlank() && historyQueries.isNotEmpty()) {
            Spacer(modifier = Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Recent Searches",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextSecondary,
                )
                Text(
                    text = "Clear",
                    style = EchoTextStyles.MiniPlayerArtist,
                    color = EchoColors.TextMuted,
                    modifier = Modifier
                        .clickable { repository?.clearSearchHistory() }
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                historyQueries.forEach { hist ->
                    Row(
                        modifier = Modifier
                            .staticGlass(
                                shape = RoundedCornerShape(14.dp),
                                tint = Color(0x22141022),
                                borderColor = EchoColors.GlassBorder,
                            )
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = hist,
                            style = EchoTextStyles.MiniPlayerArtist,
                            color = EchoColors.White,
                            modifier = Modifier.clickable {
                                query = hist
                                repository?.submitSearch(hist)
                                dismissKeyboard()
                            },
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "×",
                            style = EchoTextStyles.MiniPlayerArtist,
                            color = EchoColors.TextMuted,
                            modifier = Modifier.clickable { repository?.removeSearchHistoryItem(hist) },
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .animateContentSize(EchoMotion.SpatialIntSizeSpring),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (selectedFilter == SearchFilter.Artists || (selectedFilter == SearchFilter.All && artists.isNotEmpty())) {
                artists.take(if (selectedFilter == SearchFilter.All) 3 else 15).forEach { artist ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .staticGlass(
                                shape = RoundedCornerShape(14.dp),
                                tint = Color(0x1C141022),
                                borderColor = EchoColors.GlassBorder.copy(alpha = 0.55f),
                            )
                            .echoPressScale(0.97f) {
                                dismissKeyboard()
                                onSelectArtist(artist)
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        EchoArtwork(
                            url = artist.thumbnailUrl,
                            contentDescription = artist.name,
                            fallbackRes = null,
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape),
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = artist.name,
                                style = EchoTextStyles.CardTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "Artist",
                                style = EchoTextStyles.MiniPlayerArtist,
                                color = EchoColors.TextSecondary,
                            )
                        }
                    }
                }
            }

            filtered.forEach { track ->
                SearchResultRow(
                    track = track,
                    onSelectTrack = { item ->
                        dismissKeyboard()
                        if (selectedFilter == SearchFilter.Albums || selectedFilter == SearchFilter.Playlists) {
                            onSelectAlbum(item)
                        } else {
                            if (query.isNotBlank()) repository?.submitSearch(query.trim())
                            onSelectTrack(item)
                        }
                    },
                    onMoreClick = { item, anchor ->
                        dismissKeyboard()
                        onMoreClick(item, anchor)
                    },
                    horizontalPaddingDp = 10,
                )
            }

            if (filtered.isEmpty() && !(selectedFilter == SearchFilter.Artists && artists.isNotEmpty())) {
                val isSearching = backendSnapshot != null &&
                    (backendSnapshot.liveSearchStatus is LoadStateStatus.Loading ||
                        backendSnapshot.searchStatus is LoadStateStatus.Loading)
                val emptyText = when {
                    isSearching && query.isNotBlank() -> "Searching..."
                    query.isNotBlank() -> "No results found for \"${query.trim()}\""
                    backendSnapshot != null -> "Type to search songs, albums, or artists"
                    else -> ""
                }
                if (emptyText.isNotEmpty()) {
                    Text(
                        text = emptyText,
                        style = EchoTextStyles.MiniPlayerArtist,
                        color = EchoColors.TextMuted,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(124.dp))
    }
}

@Composable
private fun QuickSearchOverlay(
    liquidState: LiquidState,
    shadersEnabled: Boolean,
    onSelectTrack: (Track) -> Unit,
    onMoreClick: (Track, Offset) -> Unit,
    onDismiss: () -> Unit,
    repository: EchoCoreRepository? = null,
    backendSnapshot: UiStateSnapshot? = null,
    onSelectAlbum: (Track) -> Unit = {},
    onSelectArtist: (ArtistSummary) -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(SearchFilter.All) }
    val allTracks = remember {
        (FakeData.topPicks + FakeData.recentlyPlayedRow1 + FakeData.humanAlbum.tracks)
            .distinctBy { it.id }
    }
    if (repository != null) {
        LaunchedEffect(query) {
            val trimmed = query.trim()
            if (trimmed.isEmpty()) {
                repository.liveSearch("")
            } else {
                delay(250L)
                repository.liveSearch(trimmed)
            }
        }
    }
    val filtered = remember(query, selectedFilter, backendSnapshot) {
        resolveLiveSearchTracks(
            query = query,
            filter = selectedFilter,
            backendSnapshot = backendSnapshot,
            fallbackTracks = allTracks,
            emptyQueryLimit = 5,
        )
    }
    val artists = remember(query, backendSnapshot) {
        val q = query.trim()
        if (q.isEmpty() || backendSnapshot == null) {
            emptyList()
        } else {
            activeSearchResults(q, backendSnapshot).artists.map { it.toArtistSummary() }
        }
    }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val dismissKeyboard: () -> Unit = {
        focusManager.clearFocus(force = true)
        keyboardController?.hide()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            )
            .statusBarsPadding()
            .padding(horizontal = 20.dp, vertical = 18.dp),
    ) {
        val shape = RoundedCornerShape(24.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .echoLiquid(
                    state = liquidState,
                    target = GlassTarget.OtherModal,
                    shape = shape,
                    enabled = shadersEnabled,
                )
                .border(1.dp, EchoColors.GlassBorder, shape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                )
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .staticGlass(
                        shape = RoundedCornerShape(22.dp),
                        tint = Color(0x26141022),
                        borderColor = EchoColors.GlassBorder,
                    )
                    .padding(horizontal = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = null,
                    tint = EchoColors.White,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
                Box(modifier = Modifier.weight(1f)) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search songs, albums...",
                            style = EchoTextStyles.PlayerArtist,
                            color = EchoColors.TextMuted,
                        )
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = EchoTextStyles.PlayerArtist,
                        cursorBrush = SolidColor(EchoColors.White),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (query.isNotBlank()) repository?.submitSearch(query.trim())
                                dismissKeyboard()
                            },
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            SearchFilterRow(
                selected = selectedFilter,
                onSelect = { selectedFilter = it },
            )
            Spacer(modifier = Modifier.height(10.dp))

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .animateContentSize(EchoMotion.SpatialIntSizeSpring),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (selectedFilter == SearchFilter.Artists) {
                    artists.take(5).forEach { artist ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .staticGlass(
                                    shape = RoundedCornerShape(14.dp),
                                    tint = Color(0x1C141022),
                                    borderColor = EchoColors.GlassBorder.copy(alpha = 0.55f),
                                )
                                .echoPressScale(0.97f) {
                                    dismissKeyboard()
                                    onSelectArtist(artist)
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            EchoArtwork(
                                url = artist.thumbnailUrl,
                                contentDescription = artist.name,
                                fallbackRes = null,
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape),
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = artist.name,
                                style = EchoTextStyles.CardTitle,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
                filtered.take(6).forEach { track ->
                    SearchResultRow(
                        track = track,
                        onSelectTrack = { item ->
                            dismissKeyboard()
                            if (selectedFilter == SearchFilter.Albums || selectedFilter == SearchFilter.Playlists) {
                                onSelectAlbum(item)
                            } else {
                                if (query.isNotBlank()) repository?.submitSearch(query.trim())
                                onSelectTrack(item)
                            }
                        },
                        onMoreClick = { item, anchor ->
                            dismissKeyboard()
                            onMoreClick(item, anchor)
                        },
                        horizontalPaddingDp = 8,
                    )
                }

                if (filtered.isEmpty() && !(selectedFilter == SearchFilter.Artists && artists.isNotEmpty())) {
                    val isSearching = backendSnapshot != null &&
                        (backendSnapshot.liveSearchStatus is LoadStateStatus.Loading ||
                            backendSnapshot.searchStatus is LoadStateStatus.Loading)
                    val emptyText = when {
                        isSearching && query.isNotBlank() -> "Searching..."
                        query.isNotBlank() -> "No results found"
                        backendSnapshot != null -> "Search songs, albums, or artists"
                        else -> ""
                    }
                    if (emptyText.isNotEmpty()) {
                        Text(
                            text = emptyText,
                            style = EchoTextStyles.MiniPlayerArtist,
                            color = EchoColors.TextMuted,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
                        )
                    }
                }
            }
        }
    }
}

private tailrec fun Context.findActivityWindow(): android.view.Window? = when (this) {
    is Activity -> this.window
    is ContextWrapper -> this.baseContext.findActivityWindow()
    else -> null
}

@Preview(showBackground = true, widthDp = 440, heightDp = 956)
@Composable
private fun EchoAppPreview() {
    EchoTheme {
        EchoApp()
    }
}
