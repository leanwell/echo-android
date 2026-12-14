package com.leanwell.echo.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.PowerManager
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.leanwell.echo.EchoApplication
import com.leanwell.echo.MainActivity
import com.leanwell.echo.data.EchoCoreRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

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
    private var noisyReceiverRegistered = false

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                resumeOnFocusGain = false
                repository.pause()
            }
        }
    }

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_GAIN -> {
                hasAudioFocus = true
                repository.setFocusDuckGain(1.0f)
                if (resumeOnFocusGain) {
                    resumeOnFocusGain = false
                    repository.resume()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                repository.setFocusDuckGain(0.25f)
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val wasPlaying = repository.state.value.isPlaying
                resumeOnFocusGain = wasPlaying
                if (wasPlaying) {
                    repository.pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS -> {
                hasAudioFocus = false
                resumeOnFocusGain = false
                repository.setFocusDuckGain(1.0f)
                repository.pause()
                abandonAudioFocus()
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
            onPlayRequested = { requestAudioFocus() },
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
                if (snap.isPlaying && !hasAudioFocus) {
                    if (!requestAudioFocus()) {
                        repository.pause()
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

    private fun requestAudioFocus(): Boolean {
        if (hasAudioFocus) return true
        val res = audioManager.requestAudioFocus(focusRequest)
        hasAudioFocus = res == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        if (hasAudioFocus) {
            repository.setFocusDuckGain(1.0f)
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
