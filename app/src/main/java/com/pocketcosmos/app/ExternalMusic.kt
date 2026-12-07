package com.pocketcosmos.app

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import androidx.annotation.MainThread
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private const val RECONCILE_INTERVAL_MS = 12_000L
private const val REBIND_COOLDOWN_MS = 5_000L

internal data class ExternalMusicState(
    val playing: Boolean = false,
    val title: String? = null,
    val connected: Boolean = false,
    val appName: String? = null
)

internal object ExternalMusic {
    private val current = MutableStateFlow(ExternalMusicState())
    val state = current.asStateFlow()
    private val refreshRequests = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val refreshes = refreshRequests.asSharedFlow()
    private var lastRebindAt: Long? = null

    fun canRead(context: Context): Boolean =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            context.getSystemService(NotificationManager::class.java)
                .isNotificationListenerAccessGranted(ExternalMusicListener.component(context))
        } else {
            context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        }

    fun settingsIntent() = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    @MainThread
    fun recover(context: Context) {
        if (!canRead(context)) return
        if (state.value.connected) {
            refreshRequests.tryEmit(Unit)
            return
        }
        val now = SystemClock.elapsedRealtime()
        val previous = lastRebindAt
        if (previous != null && now - previous < REBIND_COOLDOWN_MS) return
        lastRebindAt = now
        try {
            NotificationListenerService.requestRebind(ExternalMusicListener.component(context))
        } catch (_: SecurityException) {
            // Notification access may have been revoked since the check above.
        }
    }

    fun publish(state: ExternalMusicState) {
        current.value = state
    }
}

class ExternalMusicListener : NotificationListenerService() {
    private val manager by lazy { getSystemService(MediaSessionManager::class.java) }
    private val power by lazy { getSystemService(PowerManager::class.java) }
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val sessions = mutableMapOf<MediaSession.Token, WatchedSession>()
    private var priority = emptyList<MediaSession.Token>()
    private var selected: MediaSession.Token? = null
    private var listener: MediaSessionManager.OnActiveSessionsChangedListener? = null
    private var connection: CoroutineScope? = null
    private var monitoring: Job? = null
    private val interactive = MutableStateFlow(false)
    private val screenEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            interactive.value = intent.action != Intent.ACTION_SCREEN_OFF && power.isInteractive
            if (interactive.value) reconcileSessions()
        }
    }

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
                .retrySettingsRead()
                .distinctUntilChanged()
                .collect { enabled -> if (enabled) startMonitoring() else stopMonitoring() }
        }
    }

    override fun onListenerDisconnected() {
        val wasMonitoring = monitoring != null
        disconnect()
        super.onListenerDisconnected()
        if (wasMonitoring) ExternalMusic.recover(applicationContext)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun startMonitoring() {
        if (monitoring != null) return
        val scope = connection ?: return
        ContextCompat.registerReceiver(
            this,
            screenEvents,
            IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_SCREEN_OFF)
                addAction(Intent.ACTION_USER_PRESENT)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        interactive.value = power.isInteractive
        monitoring = scope.launch {
            launch {
                ExternalMusic.refreshes.collect {
                    interactive.value = power.isInteractive
                    reconcileSessions()
                }
            }
            interactive.collectLatest { screenOn ->
                if (screenOn) {
                    while (true) {
                        delay(RECONCILE_INTERVAL_MS)
                        if (!power.isInteractive) {
                            interactive.value = false
                            break
                        }
                        reconcileSessions()
                    }
                }
            }
        }
        reconcileSessions()
    }

    private fun reconcileSessions() {
        if (monitoring == null) return
        val component = component(this)
        try {
            if (listener == null) registerSessionListener(component)
            updateSessions(manager.getActiveSessions(component))
        } catch (_: SecurityException) {
            clearSessions()
        }
    }

    private fun registerSessionListener(component: ComponentName) {
        val callback = object : MediaSessionManager.OnActiveSessionsChangedListener {
            override fun onActiveSessionsChanged(controllers: MutableList<MediaController>?) {
                // A queued snapshot can predate wake-up reconciliation.
                if (listener === this) reconcileSessions()
            }
        }
        manager.addOnActiveSessionsChangedListener(callback, component, handler)
        listener = callback
    }

    private fun updateSessions(controllers: List<MediaController>) {
        val external = controllers.filter { it.packageName != packageName }
            .distinctBy { it.sessionToken }
        priority = external.map { it.sessionToken }
        for (token in sessions.keys - priority.toSet()) {
            sessions.remove(token)?.let { it.controller.unregisterCallback(it) }
        }
        for (controller in external) {
            val watched = sessions.getOrPut(controller.sessionToken) {
                WatchedSession(controller).also { controller.registerCallback(it, handler) }
            }
            // Read after enrollment and again on reconciliation to repair missed callbacks.
            watched.refreshPlayback()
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
        monitoring?.let {
            monitoring = null
            it.cancel()
            unregisterReceiver(screenEvents)
        }
        clearSessions()
    }

    private fun clearSessions() {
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
        var playing = false
            private set

        private val token = controller.sessionToken

        fun refreshPlayback(): Boolean {
            val nowPlaying = controller.playbackState?.state == PlaybackState.STATE_PLAYING
            if (nowPlaying == playing) return false
            playing = nowPlaying
            return true
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            if (sessions[token] !== this) return
            if (refreshPlayback()) publishSelection()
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
