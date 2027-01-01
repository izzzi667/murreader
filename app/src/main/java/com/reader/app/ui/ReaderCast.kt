package com.reader.app.ui

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.MediaInfo
import com.google.android.gms.cast.MediaLoadRequestData
import com.google.android.gms.cast.MediaMetadata
import com.google.android.gms.cast.MediaStatus
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastOptions
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.OptionsProvider
import com.google.android.gms.cast.framework.SessionManager
import com.google.android.gms.cast.framework.SessionManagerListener
import com.google.android.gms.cast.framework.SessionProvider
import com.google.android.gms.cast.framework.media.CastMediaOptions
import com.google.android.gms.cast.framework.media.RemoteMediaClient
import com.reader.app.R

private const val CAST_TAG = "MurReaderCast"

class ReaderCastOptions : OptionsProvider {
    override fun getCastOptions(context: Context): CastOptions = CastOptions.Builder()
        .setReceiverApplicationId(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID)
        .setCastMediaOptions(CastMediaOptions.Builder().setNotificationOptions(null).build())
        .build()

    override fun getAdditionalSessionProviders(context: Context): List<SessionProvider> = emptyList()
}

@Composable
internal fun CastButton(controller: TtsController) {
    val context = LocalContext.current
    val label = stringResource(R.string.tts_cast)
    if (controller.cast.available) {
        AndroidView(
            modifier = Modifier.size(48.dp),
            factory = {
                MediaRouteButton(it).apply {
                    contentDescription = label
                    CastButtonFactory.setUpMediaRouteButton(it, ContextCompat.getMainExecutor(it), this)
                }
            },
        )
    } else {
        IconButton(onClick = {
            Toast.makeText(context, R.string.tts_cast_unavailable, Toast.LENGTH_SHORT).show()
        }) {
            Icon(Icons.Default.Cast, label)
        }
    }
}

/** Одна сессия на процесс. Сворачивание экрана не прерывает передачу. */
internal class ReaderCast(private val controller: TtsController) : SessionManagerListener<CastSession> {
    var available by mutableStateOf(false)
        private set
    private var manager: SessionManager? = null
    private var client: RemoteMediaClient? = null
    private var preparing: RemoteMediaClient? = null
    private var server: CastAudioServer? = null
    private var currentUrl: String? = null
    private var connectToken = 0
    private val handler = Handler(Looper.getMainLooper())
    private val loadTimeout = Runnable {
        Log.w(CAST_TAG, "cast load timeout")
        controller.onCastError()
    }
    val connected get() = client != null

    fun initialize(context: Context) {
        if (manager != null) return
        val app = context.applicationContext
        runCatching { CastContext.getSharedInstance(app, ContextCompat.getMainExecutor(app)) }
            .getOrNull()?.addOnSuccessListener { cast ->
                if (manager != null) return@addOnSuccessListener
                val sessions = cast.sessionManager
                manager = sessions
                sessions.addSessionManagerListener(this, CastSession::class.java)
                available = true
                sessions.currentCastSession?.takeIf { it.isConnected }?.let(::connect)
            }
    }

    private val callback = object : RemoteMediaClient.Callback() {
        override fun onStatusUpdated() {
            val remote = client ?: return
            if (currentUrl == null || remote.mediaInfo?.contentId != currentUrl) return
            if (remote.isPlaying || remote.isPaused) handler.removeCallbacks(loadTimeout)
            when (remote.playerState) {
                MediaStatus.PLAYER_STATE_PLAYING -> controller.onCastPlaying(true)
                MediaStatus.PLAYER_STATE_PAUSED -> controller.onCastPlaying(false)
                MediaStatus.PLAYER_STATE_IDLE -> when (remote.idleReason) {
                    MediaStatus.IDLE_REASON_FINISHED -> {
                        handler.removeCallbacks(loadTimeout)
                        currentUrl = null
                        server?.clear()
                        controller.onCastFinished()
                    }
                    MediaStatus.IDLE_REASON_ERROR -> {
                        Log.w(CAST_TAG, "cast receiver reported error")
                        controller.onCastError()
                    }
                    MediaStatus.IDLE_REASON_CANCELED, MediaStatus.IDLE_REASON_INTERRUPTED -> {
                        handler.removeCallbacks(loadTimeout)
                        currentUrl = null
                        server?.clear()
                        controller.onCastPlaying(false)
                    }
                }
            }
        }
    }

    @Suppress("DEPRECATION") // getIpAddress() — способ явно предпочесть IPv4 при dual-stack.
    private fun connect(session: CastSession) {
        val remote = session.remoteMediaClient ?: return
        if (client === remote || preparing === remote) return
        disconnect()
        val device = session.castDevice
        val receiver = device?.ipAddress ?: device?.inetAddress
        val token = ++connectToken
        preparing = remote
        // Создание сервера — сетевая операция. На Android 8/9 UDP-connect в
        // главном потоке запрещён (NetworkOnMainThreadException), а сам сервер
        // нужен до первой загрузки фрагмента, поэтому готовим его отдельно.
        Thread({
            val local = runCatching { castLocalAddress(receiver) }.getOrNull()
            val created = local?.let { runCatching { CastAudioServer(it) }.getOrNull() }
            handler.post {
                if (token != connectToken) {
                    created?.close()
                    return@post
                }
                preparing = null
                if (created == null) {
                    Log.w(CAST_TAG, "cast server setup failed: receiver=$receiver")
                    controller.onCastError()
                    return@post
                }
                Log.i(CAST_TAG, "cast server $local:${created.port}, receiver=$receiver")
                created.onRequest = { detail -> Log.i(CAST_TAG, detail) }
                server = created
                client = remote
                remote.registerCallback(callback)
                controller.onCastConnected()
            }
        }, "MurReader Cast Setup").apply { isDaemon = true }.start()
    }

    fun load(bytes: ByteArray, type: String) {
        val remote = client ?: return
        val url = server?.publish(bytes, type) ?: return
        currentUrl = url
        val state = controller.state.value
        val metadata = MediaMetadata(MediaMetadata.MEDIA_TYPE_MUSIC_TRACK).apply {
            putString(MediaMetadata.KEY_TITLE, state.title)
            putString(MediaMetadata.KEY_ARTIST, state.chapterTitle.orEmpty())
        }
        val info = MediaInfo.Builder(url)
            .setContentType(type)
            .setStreamType(MediaInfo.STREAM_TYPE_BUFFERED)
            .setMetadata(metadata)
            .build()
        val request = MediaLoadRequestData.Builder().setMediaInfo(info).setAutoplay(true).build()
        handler.removeCallbacks(loadTimeout)
        handler.postDelayed(loadTimeout, 30_000L)
        remote.load(request).setResultCallback { result ->
            if (currentUrl == url && !result.status.isSuccess) {
                Log.w(CAST_TAG, "cast load failed: ${result.status}")
                controller.onCastError()
            }
        }
    }

    fun resume(): Boolean {
        if (currentUrl == null) return false
        client?.play()
        return true
    }

    fun pause() {
        if (currentUrl != null) client?.pause()
    }

    fun stop() {
        handler.removeCallbacks(loadTimeout)
        if (currentUrl != null) {
            currentUrl = null
            client?.stop()
        }
        server?.clear()
    }

    private fun disconnect() {
        connectToken++
        preparing = null
        val remote = client
        handler.removeCallbacks(loadTimeout)
        remote?.unregisterCallback(callback)
        client = null
        currentUrl = null
        server?.close()
        server = null
        if (remote != null) controller.onCastDisconnected()
    }

    override fun onSessionStarted(session: CastSession, sessionId: String) = connect(session)
    override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = connect(session)
    override fun onSessionEnded(session: CastSession, error: Int) {
        val remote = session.remoteMediaClient
        if (remote === client || remote === preparing || manager?.currentCastSession == null) {
            disconnect()
        }
    }
    override fun onSessionSuspended(session: CastSession, reason: Int) = disconnect()
    override fun onSessionStartFailed(session: CastSession, error: Int) = controller.onCastError()
    override fun onSessionResumeFailed(session: CastSession, error: Int) = disconnect()
    override fun onSessionStarting(session: CastSession) = Unit
    override fun onSessionEnding(session: CastSession) = Unit
    override fun onSessionResuming(session: CastSession, sessionId: String) = Unit
}
