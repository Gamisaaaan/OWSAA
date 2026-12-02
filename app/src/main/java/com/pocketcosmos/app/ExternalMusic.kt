package com.pocketcosmos.app

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.core.app.NotificationManagerCompat
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

internal data class ExternalMusicState(
    val playing: Boolean = false,
    val title: String? = null,
    val connected: Boolean = false,
    val appName: String? = null
)

internal object ExternalMusic {
    private val current = MutableStateFlow(ExternalMusicState())
    val state = current.asStateFlow()

    fun canRead(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            context.getSystemService(NotificationManager::class.java)
                .isNotificationListenerAccessGranted(ExternalMusicListener.component(context))
        } else {
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        }

    fun settingsIntent() = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun publish(state: ExternalMusicState) {
        current.value = state
    }
}

class ExternalMusicListener : NotificationListenerService() {
    private val manager by lazy { getSystemService(MediaSessionManager::class.java) }
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val sessions = mutableMapOf<MediaSession.Token, WatchedSession>()
    private var priority = emptyList<MediaSession.Token>()
    private var selected: MediaSession.Token? = null
    private var listener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var connection: CoroutineScope? = null

    override fun onListenerConnected() {
        super.onListenerConnected()
        if (connection != null) return
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        connection = scope
        publishSelection()
        scope.launch { MusicOrbit.runExternal(applicationContext) }
        scope.launch {
            applicationContext.cosmosSettings().settings
                .map { it.externalMusicEnabled }
                .distinctUntilChanged()
                .catch { error ->
                    if (error !is IOException) throw error
                    stopMonitoring()
                }
                .collect { enabled -> if (enabled) startMonitoring() else stopMonitoring() }
        }
    }

    override fun onListenerDisconnected() {
        disconnect()
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun startMonitoring() {
        if (listener != null) return
        val callback = object : MediaSessionManager.OnActiveSessionsChangedListener {
            override fun onActiveSessionsChanged(controllers: MutableList<MediaController>?) {
                if (listener === this) updateSessions(controllers.orEmpty())
            }
        }
        listener = callback
        val component = component(this)
        try {
            manager.addOnActiveSessionsChangedListener(callback, component, handler)
            updateSessions(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            stopMonitoring()
        }
    }

    private fun updateSessions(controllers: List<MediaController>) {
        val external = controllers.filter { it.packageName != packageName }
            .distinctBy { it.sessionToken }
        priority = external.map { it.sessionToken }
        for (token in sessions.keys - priority.toSet()) {
            sessions.remove(token)?.let { it.controller.unregisterCallback(it) }
        }
        for (controller in external) {
            if (controller.sessionToken !in sessions) {
                val watched = WatchedSession(controller)
                sessions[controller.sessionToken] = watched
                controller.registerCallback(watched, handler)
            }
        }
        publishSelection()
    }

    private fun publishSelection() {
        if (connection == null) {
            ExternalMusic.publish(ExternalMusicState())
            return
        }
        val previous = selected?.let(sessions::get)
        val preferred = previous?.takeIf { it.playing }
            ?: priority.firstNotNullOfOrNull { sessions[it]?.takeIf { session -> session.playing } }
            ?: previous ?: priority.firstNotNullOfOrNull { sessions[it] }
        val controller = preferred?.controller
        selected = controller?.sessionToken
        val metadata = controller?.metadata
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)?.takeIf { it.isNotBlank() }
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)?.takeIf { it.isNotBlank() }
        ExternalMusic.publish(
            ExternalMusicState(
                playing = preferred?.playing == true,
                title = title,
                connected = true,
                appName = controller?.packageName?.let(::labelFor)
            )
        )
    }

    private fun labelFor(packageName: String): String? =
        try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }

    private fun stopMonitoring() {
        val callback = listener
        listener = null
        if (callback != null) manager.removeOnActiveSessionsChangedListener(callback)
        sessions.values.forEach { it.controller.unregisterCallback(it) }
        sessions.clear()
        priority = emptyList()
        selected = null
        publishSelection()
    }

    private fun disconnect() {
        val scope = connection ?: return
        connection = null
        stopMonitoring()
        scope.cancel()
    }

    private inner class WatchedSession(val controller: MediaController) : MediaController.Callback() {
        var playing = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            private set

        private val token = controller.sessionToken

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (sessions[token] !== this) return
            val nowPlaying = state?.state == PlaybackState.STATE_PLAYING
            if (nowPlaying == playing) return
            playing = nowPlaying
            publishSelection()
        }

        override fun onMetadataChanged(metadata: MediaMetadata?) {
            if (sessions[token] === this && selected == token) publishSelection()
        }

        override fun onSessionDestroyed() {
            if (sessions[token] !== this) return
            sessions.remove(token)
            priority = priority - token
            controller.unregisterCallback(this)
            publishSelection()
        }
    }

    companion object {
        internal fun component(context: Context) = ComponentName(context, ExternalMusicListener::class.java)
    }
}
