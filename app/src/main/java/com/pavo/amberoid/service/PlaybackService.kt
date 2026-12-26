package com.pavo.amberoid.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.pavo.amberoid.data.local.PlaybackPreferences
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.time.Duration.Companion.milliseconds

class PlaybackService : MediaSessionService() {
    companion object {
        private var instance: PlaybackService? = null
        fun getInstance(): PlaybackService? = instance
    }

    private var mediaSession: MediaSession? = null
    private var player: ExoPlayer? = null
    private lateinit var preferences: PlaybackPreferences
    
    private val serviceScope = CoroutineScope(Dispatchers.Main + Job())
    private var progressLogJob: Job? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (isPlaying) {
                startProgressTracking()
            } else {
                stopProgressTracking()
                saveCurrentPosition()
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            mediaItem?.mediaId?.toLongOrNull()?.let { songId ->
                preferences.saveLastPosition(songId, 0L)
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        instance = this
        preferences = PlaybackPreferences(applicationContext)
        createNotificationChannel()
        
        val notificationProvider = androidx.media3.session.DefaultMediaNotificationProvider(this)
        notificationProvider.setSmallIcon(com.pavo.amberoid.R.mipmap.ic_launcher)
        setMediaNotificationProvider(notificationProvider)

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val exoPlayer = ExoPlayer.Builder(this)
            .setAudioAttributes(audioAttributes, true)
            .build()

        player = exoPlayer
        exoPlayer.addListener(playerListener)
        
        val intent = android.content.Intent(this, com.pavo.amberoid.MainActivity::class.java).apply {
            flags = android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP or android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = android.app.PendingIntent.getActivity(
            this,
            0,
            intent,
            android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
        )
        
        mediaSession = MediaSession.Builder(this, exoPlayer)
            .setSessionActivity(pendingIntent)
            .build()
    }

    private fun startProgressTracking() {
        progressLogJob?.cancel()
        progressLogJob = serviceScope.launch {
            while (true) {
                saveCurrentPosition()
                delay(1000.milliseconds)
            }
        }
    }

    private fun stopProgressTracking() {
        progressLogJob?.cancel()
        progressLogJob = null
    }

    private fun saveCurrentPosition() {
        val p = player ?: return
        val currentMediaItem = p.currentMediaItem
        currentMediaItem?.mediaId?.toLongOrNull()?.let { songId ->
            val pos = p.currentPosition.coerceAtLeast(0L)
            preferences.saveLastPosition(songId, pos)
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onDestroy() {
        instance = null
        stopProgressTracking()
        player?.removeListener(playerListener)
        player?.release()
        player = null

        mediaSession?.run {
            release()
        }
        mediaSession = null

        super.onDestroy()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                "amberoid_playback_channel",
                "Media Playback",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Controls for media playback"
                setShowBadge(true)
            }
            val manager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private val _sleepTimerText = MutableStateFlow("Off")
    val sleepTimerText: StateFlow<String> = _sleepTimerText.asStateFlow()

    private var sleepTimerJob: Job? = null

    fun setSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _sleepTimerText.value = "Off"
            return
        }

        sleepTimerJob = serviceScope.launch {
            var totalSeconds = minutes * 60
            while (totalSeconds > 0) {
                val mins = totalSeconds / 60
                val secs = totalSeconds % 60
                _sleepTimerText.value = String.format(Locale.US, "%02d:%02d", mins, secs)
                delay(1000.milliseconds)
                totalSeconds--
            }
            _sleepTimerText.value = "Off"
            player?.pause()
        }
    }
}
