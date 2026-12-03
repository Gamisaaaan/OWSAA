package com.pocketcosmos.app

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val SAMPLE_INTERVAL_MS = 50L
private const val WIDGET_FRAME_INTERVAL_MS = 83L
private const val WIDGET_IDLE_INTERVAL_MS = 500L
private const val SAVE_INTERVAL_MS = 30_000L
private const val EXTERNAL_ORBIT_RATE = 3_000_000.0
private const val EXTERNAL_ACCELERATE_MS = 1_500.0
private const val EXTERNAL_DECELERATE_MS = 2_000.0

internal data class MusicOrbitSnapshot(
    val active: Boolean = false,
    val accumulatedMillis: Double = 0.0,
    val sampleMillis: Long = 0L,
    val rate: Double = 0.0
) {
    fun offsetAt(monotonicMillis: Long): Double =
        accumulatedMillis + (monotonicMillis - sampleMillis).coerceAtLeast(0) * rate

    fun withRate(monotonicMillis: Long, newRate: Double) =
        MusicOrbitSnapshot(true, offsetAt(monotonicMillis), monotonicMillis, newRate)

    fun stopped(monotonicMillis: Long) =
        MusicOrbitSnapshot(accumulatedMillis = offsetAt(monotonicMillis))
}

// This rate makes the inner planets visibly circulate even at the quietest part of a track.
internal fun musicOrbitRate(energy: Float): Double =
    1_500_000.0 + 5_000_000.0 * energy.coerceIn(0f, 1f)

internal fun externalOrbitRate(current: Double, playing: Boolean, elapsedMillis: Long): Double {
    val elapsed = elapsedMillis.coerceAtLeast(0)
    return if (playing) {
        (current + EXTERNAL_ORBIT_RATE * elapsed / EXTERNAL_ACCELERATE_MS).coerceAtMost(EXTERNAL_ORBIT_RATE)
    } else {
        (current - EXTERNAL_ORBIT_RATE * elapsed / EXTERNAL_DECELERATE_MS).coerceAtLeast(0.0)
    }
}

internal object MusicOrbit {
    private val motion = MutableStateFlow(MusicOrbitSnapshot())
    private val sessionLock = Mutex()
    val state = motion.asStateFlow()

    // The playback service owns this coroutine. Ending playback stops the live widget frames.
    suspend fun run(context: Context) = withContext(Dispatchers.Default) {
        val store = context.cosmosSettings()
        MusicPlayback.state.map { it.playing }.distinctUntilChanged().collectLatest { playing ->
            if (playing) {
                try {
                    animate(context, store, musicOrbitRate(MusicPlayback.state.value.energy)) { snapshot, _ ->
                        val target = musicOrbitRate(MusicPlayback.state.value.energy)
                        snapshot.rate + (target - snapshot.rate) * .65
                    }
                } catch (_: IOException) {
                    // Audio can continue if settings are temporarily unavailable.
                }
            }
        }
    }

    // Android binds the listener while notification access is granted.
    suspend fun runExternal(context: Context) = withContext(Dispatchers.Default) {
        val store = context.cosmosSettings()
        combine(
            store.settings.map { it.externalMusicEnabled }
                .catch { error ->
                    if (error !is IOException) throw error
                    emit(false)
                }
                .distinctUntilChanged(),
            MusicPlayback.state.map { it.title == null }.distinctUntilChanged(),
            ExternalMusic.state.map { it.connected }.distinctUntilChanged()
        ) { enabled, localPlayerIdle, connected -> enabled && localPlayerIdle && connected }
            .distinctUntilChanged()
            .collectLatest { enabled ->
                if (enabled) {
                    try {
                        while (true) {
                            ExternalMusic.state.first { it.playing }
                            animate(context, store, initialRate = 0.0) { snapshot, now ->
                                val playing = ExternalMusic.state.value.playing
                                val rate = externalOrbitRate(snapshot.rate, playing, now - snapshot.sampleMillis)
                                if (!playing && rate == 0.0) null else rate
                            }
                        }
                    } catch (_: IOException) {
                        // Leave the listener available if settings cannot be loaded.
                    }
                }
            }
    }

    private suspend fun animate(
        context: Context,
        store: SettingsStore,
        initialRate: Double,
        nextRate: (MusicOrbitSnapshot, Long) -> Double?
    ) = sessionLock.withLock {
        coroutineScope {
            renderMotion(context, store, initialRate, nextRate)
        }
    }

    private suspend fun CoroutineScope.renderMotion(
        context: Context,
        store: SettingsStore,
        initialRate: Double,
        nextRate: (MusicOrbitSnapshot, Long) -> Double?
    ) {
        // Load a checkpoint before advancing, so previously saved motion is never replayed.
        store.initialize()
        val settings = MutableStateFlow(store.settings.first())
        val settingsUpdates = launch { store.settings.collect { settings.value = it } }
        val start = SystemClock.elapsedRealtime()
        var savedAt = start
        var snapshot = MusicOrbitSnapshot(
            active = true,
            accumulatedMillis = maxOf(settings.value.musicMillis, motion.value.accumulatedMillis),
            sampleMillis = start,
            rate = initialRate
        )
        motion.value = snapshot
        val widgetUpdates = launch { renderWidgetFrames(context, settings) }
        try {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val rate = nextRate(snapshot, now) ?: break
                snapshot = snapshot.withRate(now, rate)
                motion.value = snapshot
                if (now - savedAt >= SAVE_INTERVAL_MS) {
                    checkpoint(store, snapshot.accumulatedMillis)
                    savedAt = now
                }
                val elapsed = SystemClock.elapsedRealtime() - now
                delay((SAMPLE_INTERVAL_MS - elapsed).coerceAtLeast(1))
            }
        } finally {
            settingsUpdates.cancel()
            val final = snapshot.stopped(SystemClock.elapsedRealtime())
            withContext(NonCancellable) {
                widgetUpdates.cancelAndJoin()
                motion.value = final
                checkpoint(store, final.accumulatedMillis)
                WidgetUpdates.request(context)
            }
        }
    }

    private suspend fun renderWidgetFrames(context: Context, settings: MutableStateFlow<CosmosSettings>) {
        val power = context.getSystemService(PowerManager::class.java)
        val frames = WidgetFrames(context, live = true)
        while (true) {
            val start = SystemClock.elapsedRealtime()
            val hasWidgets = power.isInteractive && WidgetUpdates.lock.withLock {
                val musicTime = motion.value.offsetAt(SystemClock.elapsedRealtime())
                frames.render(settings.value.orbitTime(System.currentTimeMillis(), musicTime))
            }
            val interval = if (hasWidgets) WIDGET_FRAME_INTERVAL_MS else WIDGET_IDLE_INTERVAL_MS
            // Drop late frames rather than trying to catch up with a burst of launcher updates.
            val elapsed = SystemClock.elapsedRealtime() - start
            delay((interval - elapsed).coerceAtLeast(1))
        }
    }

    private suspend fun checkpoint(store: SettingsStore, offset: Double) {
        try {
            store.saveMusicOffset(offset)
        } catch (_: IOException) {
            // Keep the in-process offset and retry at the next checkpoint or track.
        }
    }
}
