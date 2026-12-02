package com.pocketcosmos.app

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

private const val SAMPLE_INTERVAL_MS = 50L
private const val WIDGET_FRAME_INTERVAL_MS = 250L
private const val SAVE_INTERVAL_MS = 30_000L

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

internal object MusicOrbit {
    private val motion = MutableStateFlow(MusicOrbitSnapshot())
    private val sessionLock = Mutex()
    val state = motion.asStateFlow()

    // The playback service owns this coroutine. Ending playback stops the live widget frames.
    suspend fun run(context: Context) = withContext(Dispatchers.Default) {
        sessionLock.withLock {
            val store = context.cosmosSettings()
            MusicPlayback.state.map { it.playing }.distinctUntilChanged().collectLatest { playing ->
                if (playing) {
                    try {
                        animate(context, store)
                    } catch (_: IOException) {
                        // Audio can continue if settings are temporarily unavailable.
                    }
                }
            }
        }
    }

    private suspend fun animate(context: Context, store: SettingsStore) = coroutineScope {
        // Load a checkpoint before advancing, so previously saved motion is never replayed.
        store.initialize()
        val settings = store.settings.stateIn(this)
        val power = context.getSystemService(PowerManager::class.java)
        val frames = WidgetFrames(context)
        val start = SystemClock.elapsedRealtime()
        var savedAt = start
        var nextWidgetFrame = start
        var snapshot = MusicOrbitSnapshot(
            active = true,
            accumulatedMillis = maxOf(settings.value.musicMillis, motion.value.accumulatedMillis),
            sampleMillis = start,
            rate = musicOrbitRate(MusicPlayback.state.value.energy)
        )
        try {
            while (true) {
                val now = SystemClock.elapsedRealtime()
                val target = musicOrbitRate(MusicPlayback.state.value.energy)
                snapshot = snapshot.withRate(now, snapshot.rate + (target - snapshot.rate) * .65)
                motion.value = snapshot
                if (now >= nextWidgetFrame) {
                    nextWidgetFrame = now + WIDGET_FRAME_INTERVAL_MS
                    if (power.isInteractive) {
                        val ids = WidgetUpdates.ids(context)
                        if (ids.isNotEmpty()) {
                            WidgetUpdates.lock.withLock {
                                val wallTime = System.currentTimeMillis()
                                val musicTime = snapshot.offsetAt(SystemClock.elapsedRealtime())
                                frames.render(settings.value.orbitTime(wallTime, musicTime), ids)
                            }
                        }
                    }
                }
                if (now - savedAt >= SAVE_INTERVAL_MS) {
                    checkpoint(store, snapshot.accumulatedMillis)
                    savedAt = now
                }
                val elapsed = SystemClock.elapsedRealtime() - now
                delay((SAMPLE_INTERVAL_MS - elapsed).coerceAtLeast(1))
            }
        } finally {
            val final = snapshot.stopped(SystemClock.elapsedRealtime())
            motion.value = final
            withContext(NonCancellable) {
                checkpoint(store, final.accumulatedMillis)
                WidgetUpdates.request(context)
            }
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
