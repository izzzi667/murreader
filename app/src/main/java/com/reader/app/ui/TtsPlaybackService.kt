package com.reader.app.ui

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.reader.app.MainActivity
import com.reader.app.R
import com.reader.app.data.TtsEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Общий на процесс контроллер озвучки и запуск фонового сервиса-плеера. */
object TtsPlayback {

    @Volatile
    private var controllerRef: TtsController? = null

    fun controller(context: Context): TtsController =
        controllerRef ?: synchronized(this) {
            controllerRef ?: TtsController(context.applicationContext).also { controllerRef = it }
        }

    /** Поднимает foreground-сервис с уведомлением и блокировками на время озвучки. */
    fun start(context: Context) {
        val app = context.applicationContext
        ContextCompat.startForegroundService(app, Intent(app, TtsPlaybackService::class.java))
    }

    /** Отмечает активность пользователя (например, касание экрана) для таймера сна. */
    fun notifyActivity() {
        controllerRef?.noteActivity()
    }
}

/**
 * Фоновый сервис озвучки: держит процесс, CPU и Wi-Fi при воспроизведении,
 * показывает уведомление-плеер и принимает команды с экрана блокировки/наушников.
 */
class TtsPlaybackService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private lateinit var controller: TtsController
    private lateinit var notificationManager: NotificationManager
    private lateinit var audioManager: AudioManager
    private var mediaSession: MediaSession? = null
    private var wakeLock: PowerManager.WakeLock? = null
    private var wifiLock: WifiManager.WifiLock? = null
    private var audioFocusRequest: AudioFocusRequest? = null
    private var hasAudioFocus = false
    private var resumeOnFocusGain = false
    private var foregroundStarted = false
    private var noisyReceiverRegistered = false

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                resumeOnFocusGain = false
                pauseIfPlaying()
            }

            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                val state = controller.state.value
                if (state.active && (state.playing || state.loading)) {
                    resumeOnFocusGain = true
                    controller.pause()
                }
            }

            AudioManager.AUDIOFOCUS_GAIN -> {
                if (resumeOnFocusGain && controller.state.value.active) {
                    resumeOnFocusGain = false
                    controller.resume()
                }
            }
        }
    }

    /** Наушники отключили: не продолжаем говорить вслух на динамике. */
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != AudioManager.ACTION_AUDIO_BECOMING_NOISY) return
            resumeOnFocusGain = false
            pauseIfPlaying()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val tts = TtsPlayback.controller(this)
        controller = tts
        notificationManager = getSystemService(NotificationManager::class.java)
        audioManager = getSystemService(AudioManager::class.java)
        createNotificationChannel()

        val noisyFilter = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(noisyReceiver, noisyFilter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(noisyReceiver, noisyFilter)
            }
            noisyReceiverRegistered = true
        }

        mediaSession = MediaSession(this, "MurReaderTts").apply {
            setFlags(
                MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or
                    MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS,
            )
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    tts.noteActivity()
                    if (!tts.state.value.playing) tts.resume()
                }

                override fun onPause() {
                    tts.noteActivity()
                    tts.pause()
                }
                override fun onSkipToNext() = tts.next()
                override fun onSkipToPrevious() = tts.previous()
                override fun onStop() = tts.stop()
            })
            isActive = true
        }

        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "MurReader:TtsWake")
            .apply { setReferenceCounted(false) }
        wifiLock = (applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager)
            ?.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "MurReader:TtsWifi")
            ?.apply { setReferenceCounted(false) }

        scope.launch {
            controller.state.collect { state -> applyState(state) }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val state = controller.state.value
        if (!state.active) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!foregroundStarted) startInForeground(state)
        handleAction(intent?.action)
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        if (noisyReceiverRegistered) {
            runCatching { unregisterReceiver(noisyReceiver) }
            noisyReceiverRegistered = false
        }
        releaseLocks()
        abandonAudioFocus()
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        if (foregroundStarted) {
            runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
            foregroundStarted = false
        }
        scope.cancel()
        super.onDestroy()
    }

    private fun handleAction(action: String?) {
        controller.noteActivity()
        when (action) {
            ACTION_TOGGLE -> controller.togglePlayPause()
            ACTION_PLAY -> if (!controller.state.value.playing) controller.resume()
            ACTION_PAUSE -> controller.pause()
            ACTION_PREVIOUS -> controller.previous()
            ACTION_NEXT -> controller.next()
            ACTION_STOP -> controller.stop()
        }
    }

    private fun applyState(state: TtsUiState) {
        if (!state.active) {
            releaseLocks()
            abandonAudioFocus()
            mediaSession?.isActive = false
            if (foregroundStarted) {
                runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
                foregroundStarted = false
            }
            stopSelf()
            return
        }
        val activePlayback = state.playing || state.loading
        updateLocks(
            wakeNeeded = activePlayback,
            wifiNeeded = activePlayback && (state.engine == TtsEngine.Silero || controller.cast.connected),
        )
        if (state.engine == TtsEngine.Silero && activePlayback && !controller.cast.connected) {
            ensureAudioFocus()
        } else {
            // В паузе фокус не держим; системный TTS управляет аудиофокусом сам.
            abandonAudioFocus()
        }
        updateMediaSession(state)
        if (foregroundStarted) {
            notificationManager.notify(NOTIFICATION_ID, buildNotification(state))
        }
    }

    private fun startInForeground(state: TtsUiState) {
        val notification = buildNotification(state)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        foregroundStarted = true
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.tts_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.tts_notification_channel_desc)
            setShowBadge(false)
            lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            setSound(null, null)
            enableVibration(false)
        }
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(state: TtsUiState): Notification {
        val preview = when {
            state.error != null -> state.error
            state.segment != null -> state.segment.text
            else -> getString(R.string.tts_loading)
        }
        val title = state.title.ifBlank { getString(R.string.tts) }
        val toggleLabel = getString(if (state.playing) R.string.tts_pause else R.string.tts_play)
        val toggleIcon = if (state.playing) {
            android.R.drawable.ic_media_pause
        } else {
            android.R.drawable.ic_media_play
        }
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val openPending = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val actions = listOf(
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_previous),
                getString(R.string.tts_previous),
                actionPending(ACTION_PREVIOUS),
            ).build(),
            Notification.Action.Builder(
                Icon.createWithResource(this, toggleIcon),
                toggleLabel,
                actionPending(ACTION_TOGGLE),
            ).build(),
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_media_next),
                getString(R.string.tts_next),
                actionPending(ACTION_NEXT),
            ).build(),
            Notification.Action.Builder(
                Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                getString(R.string.tts_stop_short),
                actionPending(ACTION_STOP),
            ).build(),
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_cat_record_voice_over)
            .setContentTitle(title)
            .setContentText(preview)
            .setContentIntent(openPending)
            .setDeleteIntent(actionPending(ACTION_STOP))
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setShowWhen(false)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .addAction(actions[0])
            .addAction(actions[1])
            .addAction(actions[2])
            .addAction(actions[3])
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(mediaSession?.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2),
            )
            .build()
    }

    private fun actionPending(action: String): PendingIntent {
        val intent = Intent(this, TtsPlaybackService::class.java).setAction(action)
        return PendingIntent.getService(
            this,
            action.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun updateMediaSession(state: TtsUiState) {
        val session = mediaSession ?: return
        val actions = PlaybackState.ACTION_PLAY or
            PlaybackState.ACTION_PAUSE or
            PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_STOP or
            PlaybackState.ACTION_SKIP_TO_NEXT or
            PlaybackState.ACTION_SKIP_TO_PREVIOUS
        val playbackState = when {
            state.loading -> PlaybackState.STATE_BUFFERING
            state.playing -> PlaybackState.STATE_PLAYING
            else -> PlaybackState.STATE_PAUSED
        }
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(actions)
                .setState(
                    playbackState,
                    PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    if (state.playing) 1f else 0f,
                )
                .build(),
        )
        val engineLabel = getString(
            if (state.engine == TtsEngine.System) {
                R.string.tts_engine_system
            } else {
                R.string.tts_engine_silero
            },
        )
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(
                    MediaMetadata.METADATA_KEY_TITLE,
                    state.title.ifBlank { getString(R.string.tts) },
                )
                .putString(MediaMetadata.METADATA_KEY_ARTIST, engineLabel)
                .build(),
        )
    }

    private fun ensureAudioFocus() {
        if (hasAudioFocus) return
        val request = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAcceptsDelayedFocusGain(false)
            .setOnAudioFocusChangeListener(focusListener)
            .build()
        audioFocusRequest = request
        hasAudioFocus = runCatching {
            audioManager.requestAudioFocus(request) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }.getOrDefault(false)
    }

    private fun abandonAudioFocus() {
        if (!hasAudioFocus) return
        audioFocusRequest?.let { runCatching { audioManager.abandonAudioFocusRequest(it) } }
        hasAudioFocus = false
    }

    private fun pauseIfPlaying() {
        val state = controller.state.value
        if (state.active && (state.playing || state.loading)) controller.pause()
    }

    private fun updateLocks(wakeNeeded: Boolean, wifiNeeded: Boolean) {
        wakeLock?.let { lock ->
            if (wakeNeeded) {
                if (!lock.isHeld) runCatching { lock.acquire(WAKE_LOCK_TIMEOUT_MS) }
            } else if (lock.isHeld) {
                runCatching { lock.release() }
            }
        }
        wifiLock?.let { lock ->
            if (wifiNeeded) {
                if (!lock.isHeld) runCatching { lock.acquire() }
            } else if (lock.isHeld) {
                runCatching { lock.release() }
            }
        }
    }

    private fun releaseLocks() {
        wakeLock?.let { if (it.isHeld) runCatching { it.release() } }
        wifiLock?.let { if (it.isHeld) runCatching { it.release() } }
    }

    companion object {
        const val CHANNEL_ID = "murreader_tts_playback"
        const val NOTIFICATION_ID = 4102

        private const val WAKE_LOCK_TIMEOUT_MS = 60 * 60 * 1000L

        private const val ACTION_TOGGLE = "com.reader.app.tts.TOGGLE"
        private const val ACTION_PLAY = "com.reader.app.tts.PLAY"
        private const val ACTION_PAUSE = "com.reader.app.tts.PAUSE"
        private const val ACTION_PREVIOUS = "com.reader.app.tts.PREVIOUS"
        private const val ACTION_NEXT = "com.reader.app.tts.NEXT"
        private const val ACTION_STOP = "com.reader.app.tts.STOP"
    }
}
