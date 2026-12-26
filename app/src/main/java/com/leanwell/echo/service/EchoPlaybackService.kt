package com.leanwell.echo.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.PowerManager
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.leanwell.echo.EchoApplication
import com.leanwell.echo.MainActivity
import com.leanwell.echo.data.EchoCoreRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import uniffi.echo_core.AudioFocusMode

@OptIn(UnstableApi::class)
class EchoPlaybackService : MediaSessionService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var repository: EchoCoreRepository
    private lateinit var audioManager: AudioManager
    private lateinit var powerManager: PowerManager
    private var wakeLock: PowerManager.WakeLock? = null
    private var player: EchoSimpleBasePlayer? = null
    private var mediaSession: MediaSession? = null

    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var suppressFocusReacquire = false
    private var lastFocusMode: AudioFocusMode = AudioFocusMode.PAUSE
    private var noisyReceiverRegistered = false

    // Multi-tap headset button disambiguation (1x = play/pause, 2x = next, 3x = prev)
    private var headsetClickCount = 0
    private var headsetClickJob: Job? = null

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                resumeOnFocusGain = false
                suppressFocusReacquire = true
                repository.pause()
            }
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        val mode = repository.state.value.audioFocusMode
        if (mode == AudioFocusMode.IGNORE) {
            repository.setFocusDuckGain(1.0f)
            return@OnAudioFocusChangeListener
        }

        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                suppressFocusReacquire = false
                repository.setFocusDuckGain(1.0f)
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    repository.resume()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                repository.setFocusDuckGain(
                    com.leanwell.echo.data.EchoUiPrefs.getDuckIntensity(this@EchoPlaybackService),
                )
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (mode == AudioFocusMode.DUCK) {
                    repository.setFocusDuckGain(
                        com.leanwell.echo.data.EchoUiPrefs.getDuckIntensity(this@EchoPlaybackService),
                    )
                } else {
                    val wasActive = repository.state.value.isPlaying || repository.state.value.isBuffering
                    resumeOnFocusGain = wasActive
                    suppressFocusReacquire = true
                    if (wasActive) {
                        repository.pause()
                    }
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                if (mode == AudioFocusMode.DUCK) {
                    hasAudioFocus = false
                    repository.setFocusDuckGain(
                        com.leanwell.echo.data.EchoUiPrefs.getDuckIntensity(this@EchoPlaybackService),
                    )
                } else {
                    hasAudioFocus = false
                    resumeOnFocusGain = false
                    suppressFocusReacquire = true
                    repository.setFocusDuckGain(1.0f)
                    repository.pause()
                    abandonAudioFocus()
                }
            }
        }
    }

    private val focusRequest: AudioFocusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build(),
            )
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener(focusChangeListener)
            .build()
    }

    private val sessionCallback = object : MediaSession.Callback {
        override fun onMediaButtonEvent(
            session: MediaSession,
            controllerInfo: MediaSession.ControllerInfo,
            intent: Intent,
        ): Boolean {
            val keyEvent: KeyEvent? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent.getParcelableExtra(Intent.EXTRA_KEY_EVENT)
            }
            if (keyEvent == null || keyEvent.action != KeyEvent.ACTION_DOWN) {
                return super.onMediaButtonEvent(session, controllerInfo, intent)
            }
            return when (keyEvent.keyCode) {
                KeyEvent.KEYCODE_HEADSETHOOK -> {
                    headsetClickCount += 1
                    headsetClickJob?.cancel()
                    headsetClickJob = serviceScope.launch {
                        delay(420L)
                        when (headsetClickCount) {
                            1 -> handlePlayPauseToggle()
                            2 -> if (requestAudioFocusForUserAction()) repository.nextTrack()
                            else -> if (requestAudioFocusForUserAction()) repository.prevTrack()
                        }
                        headsetClickCount = 0
                    }
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    handlePlayPauseToggle()
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    if (requestAudioFocusForUserAction()) {
                        val snap = repository.state.value
                        if (snap.currentTrack == null) {
                            val fallback = snap.downloadedTracks.firstOrNull() ?: snap.homePicks.firstOrNull()
                            if (fallback != null) repository.playTrackWithRadio(fallback)
                        } else {
                            repository.resume()
                        }
                    }
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    suppressFocusReacquire = true
                    resumeOnFocusGain = false
                    repository.pause()
                    true
                }
                KeyEvent.KEYCODE_MEDIA_STOP -> {
                    suppressFocusReacquire = true
                    resumeOnFocusGain = false
                    repository.stop()
                    true
                }
                KeyEvent.KEYCODE_MEDIA_NEXT -> {
                    if (requestAudioFocusForUserAction()) repository.nextTrack()
                    true
                }
                KeyEvent.KEYCODE_MEDIA_PREVIOUS -> {
                    if (requestAudioFocusForUserAction()) repository.prevTrack()
                    true
                }
                else -> super.onMediaButtonEvent(session, controllerInfo, intent)
            }
        }
    }

    private fun handlePlayPauseToggle() {
        val snap = repository.state.value
        if (snap.isPlaying || snap.isBuffering) {
            suppressFocusReacquire = true
            resumeOnFocusGain = false
            repository.pause()
        } else if (requestAudioFocusForUserAction()) {
            if (snap.currentTrack == null) {
                val fallback = snap.downloadedTracks.firstOrNull() ?: snap.homePicks.firstOrNull()
                if (fallback != null) repository.playTrackWithRadio(fallback)
            } else {
                repository.resume()
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        repository = (application as EchoApplication).container.repository
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        powerManager = getSystemService(Context.POWER_SERVICE) as PowerManager
        wakeLock = powerManager.newWakeLock(
            PowerManager.PARTIAL_WAKE_LOCK,
            "Echo:PlaybackWakeLock",
        ).apply {
            setReferenceCounted(false)
        }

        val echoPlayer = EchoSimpleBasePlayer(
            context = applicationContext,
            repository = repository,
            onPlayRequested = { requestAudioFocusForUserAction() },
        )
        player = echoPlayer

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionActivityPendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, echoPlayer)
            .setSessionActivity(sessionActivityPendingIntent)
            .setCallback(sessionCallback)
            .build()

        registerReceiver(
            noisyReceiver,
            IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
        )
        noisyReceiverRegistered = true

        serviceScope.launch {
            repository.state.collect { snap ->
                val active = snap.isPlaying || snap.isBuffering
                updateWakeLock(active)

                if (snap.audioFocusMode != lastFocusMode) {
                    lastFocusMode = snap.audioFocusMode
                    if (snap.audioFocusMode == AudioFocusMode.IGNORE) {
                        abandonAudioFocus()
                        repository.setFocusDuckGain(1.0f)
                        suppressFocusReacquire = false
                    }
                }

                if (!active) {
                    // Once playback stops/pauses cleanly, clear suppression so a future user play works.
                    suppressFocusReacquire = false
                } else if (snap.audioFocusMode != AudioFocusMode.IGNORE && !hasAudioFocus && !suppressFocusReacquire) {
                    if (!requestAudioFocus()) {
                        if (snap.audioFocusMode == AudioFocusMode.PAUSE) {
                            suppressFocusReacquire = true
                            repository.pause()
                        } else {
                            repository.setFocusDuckGain(0.25f)
                        }
                    }
                }
            }
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        repository.stop()
        updateWakeLock(false)
        abandonAudioFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        headsetClickJob?.cancel()
        updateWakeLock(false)
        if (noisyReceiverRegistered) {
            unregisterReceiver(noisyReceiver)
            noisyReceiverRegistered = false
        }
        abandonAudioFocus()
        mediaSession?.release()
        mediaSession = null
        player?.shutdown()
        player?.release()
        player = null
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun requestAudioFocusForUserAction(): Boolean {
        suppressFocusReacquire = false
        return requestAudioFocus()
    }

    private fun requestAudioFocus(): Boolean {
        val mode = repository.state.value.audioFocusMode
        if (mode == AudioFocusMode.IGNORE) {
            repository.setFocusDuckGain(1.0f)
            return true
        }
        if (hasAudioFocus) return true
        val res = audioManager.requestAudioFocus(focusRequest)
        hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (hasAudioFocus) {
            repository.setFocusDuckGain(1.0f)
        } else if (mode == AudioFocusMode.DUCK) {
            repository.setFocusDuckGain(0.25f)
            return true
        }
        return hasAudioFocus
    }

    private fun abandonAudioFocus() {
        hasAudioFocus = false
        audioManager.abandonAudioFocusRequest(focusRequest)
    }

    private fun updateWakeLock(hold: Boolean) {
        val lock = wakeLock ?: return
        if (hold) {
            if (!lock.isHeld) {
                lock.acquire(4 * 60 * 60 * 1000L)
            }
        } else {
            if (lock.isHeld) {
                lock.release()
            }
        }
    }
}
