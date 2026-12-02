package com.pocketcosmos.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.IBinder
import androidx.annotation.MainThread
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sqrt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

private const val ACTION_PLAY = "com.pocketcosmos.app.music.PLAY"
private const val ACTION_STOP = "com.pocketcosmos.app.music.STOP"
private const val EXTRA_REQUEST = "request"
private const val EXTRA_TITLE = "title"
private const val CHANNEL_ID = "music_playback"
private const val NOTIFICATION_ID = 101
private const val SAMPLE_INTERVAL_MS = 50L
private const val PLAYBACK_ERROR = "曲を再生できませんでした。別の音楽ファイルを選んでください。"

internal data class MusicState(
    val playing: Boolean = false,
    val energy: Float = 0f,
    val title: String? = null,
    val error: String? = null
)

internal object MusicPlayback {
    private val current = MutableStateFlow(MusicState())
    val state = current.asStateFlow()
    private var request = 0L

    @MainThread
    fun play(context: Context, uri: Uri, title: String) {
        val previous = current.value
        val id = ++request
        current.value = MusicState(title = title)
        val intent = Intent(context, MusicPlaybackService::class.java)
            .setAction(ACTION_PLAY)
            .setData(uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .putExtra(EXTRA_REQUEST, id)
            .putExtra(EXTRA_TITLE, title)
        try {
            context.startForegroundService(intent)
        } catch (_: SecurityException) {
            request--
            current.value = previous.copy(error = PLAYBACK_ERROR)
        } catch (_: IllegalStateException) {
            request--
            current.value = previous.copy(error = PLAYBACK_ERROR)
        }
    }

    @MainThread
    fun stop(context: Context) {
        val previous = current.value
        if (previous.title == null) return
        ++request
        current.value = MusicState()
        try {
            // Queue the stop behind any pending foreground start so the service can promote first.
            context.startService(Intent(context, MusicPlaybackService::class.java).setAction(ACTION_STOP))
        } catch (_: IllegalStateException) {
            request--
            current.value = previous
        }
    }

    @MainThread
    fun isCurrent(id: Long) = id == request

    @MainThread
    fun publish(id: Long, state: MusicState) {
        if (isCurrent(id)) current.value = state
    }
}

@OptIn(UnstableApi::class)
class MusicPlaybackService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var energyUpdates: Job? = null
    private var player: ExoPlayer? = null
    private var session: MediaSession? = null
    private var activeRequest = 0L
    private var currentStartId = 0
    private var trackTitle: String? = null

    override fun onCreate() {
        super.onCreate()
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "音楽の再生", NotificationManager.IMPORTANCE_LOW)
        )
        scope.launch { MusicOrbit.run(applicationContext) }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        currentStartId = startId
        when (intent?.action) {
            ACTION_PLAY -> {
                val id = intent.getLongExtra(EXTRA_REQUEST, 0L)
                val title = intent.getStringExtra(EXTRA_TITLE).orEmpty().ifBlank { "音楽" }
                val mediaSession = session ?: createMediaSession().also { session = it }
                startForeground(NOTIFICATION_ID, notification(title, mediaSession))
                val uri = intent.data
                if (uri != null && MusicPlayback.isCurrent(id)) {
                    releasePlayer()
                    activeRequest = id
                    trackTitle = title
                    mediaSession.setMetadata(
                        MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).build()
                    )
                    updateMediaSession(PlaybackState.STATE_BUFFERING)
                    try {
                        play(uri, id)
                    } catch (_: SecurityException) {
                        finish(PLAYBACK_ERROR)
                    } catch (_: IllegalArgumentException) {
                        finish(PLAYBACK_ERROR)
                    }
                } else {
                    stopSelf(startId)
                }
            }
            ACTION_STOP -> finish()
            else -> stopSelf(startId)
        }
        return START_NOT_STICKY
    }

    private fun play(uri: Uri, id: Long) {
        val samples = PlaybackEnergy()
        val factory = object : DefaultRenderersFactory(this) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                val sink = DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(BeatAudioProcessor(samples)))
                    .build()
                // Force decoding to PCM so the analyzer also sees audio on passthrough-capable devices.
                return object : ForwardingAudioSink(sink) {
                    override fun getFormatSupport(format: Format): Int =
                        if (format.sampleMimeType == MimeTypes.AUDIO_RAW) super.getFormatSupport(format)
                        else AudioSink.SINK_FORMAT_UNSUPPORTED

                    override fun supportsFormat(format: Format): Boolean =
                        getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED
                }
            }
        }
        val exoPlayer = ExoPlayer.Builder(this, factory).build()
        player = exoPlayer
        exoPlayer.setAudioAttributes(AudioAttributes.DEFAULT, true)
        exoPlayer.setHandleAudioBecomingNoisy(true)
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            .build()
        exoPlayer.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (player !== exoPlayer || !MusicPlayback.isCurrent(id)) return
                energyUpdates?.cancel()
                MusicPlayback.publish(id, MusicState(playing = isPlaying, title = trackTitle))
                updateMediaSession(if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_BUFFERING)
                if (isPlaying) {
                    energyUpdates = scope.launch {
                        while (isActive) {
                            val energy = samples.at(exoPlayer.currentPosition)
                            MusicPlayback.publish(id, MusicState(playing = true, energy = energy, title = trackTitle))
                            delay(SAMPLE_INTERVAL_MS)
                        }
                    }
                }
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (player === exoPlayer && !playWhenReady && MusicPlayback.isCurrent(id)) finish()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player === exoPlayer && playbackState == Player.STATE_ENDED) finish()
            }

            override fun onPlayerError(error: PlaybackException) {
                if (player === exoPlayer) finish(PLAYBACK_ERROR)
            }
        })
        exoPlayer.setMediaItem(MediaItem.fromUri(uri))
        exoPlayer.playWhenReady = true
        exoPlayer.prepare()
    }

    private fun createMediaSession() = MediaSession(this, "PocketCosmos").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPause() = finish()
            override fun onStop() = finish()
        })
        isActive = true
    }

    private fun updateMediaSession(state: Int) {
        session?.setPlaybackState(
            PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_STOP)
                .setState(state, player?.currentPosition ?: 0L, if (state == PlaybackState.STATE_PLAYING) 1f else 0f)
                .build()
        )
    }

    private fun notification(title: String, mediaSession: MediaSession): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stop = PendingIntent.getService(
            this, 0, Intent(this, MusicPlaybackService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText("Pocket Cosmos")
            .setContentIntent(open)
            .setVisibility(Notification.VISIBILITY_PRIVATE)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "停止", stop).build())
            .setStyle(Notification.MediaStyle().setMediaSession(mediaSession.sessionToken).setShowActionsInCompactView(0))
            .build()
    }

    private fun finish(error: String? = null) {
        MusicPlayback.publish(activeRequest, MusicState(error = error))
        releasePlayer()
        trackTitle = null
        if (stopSelfResult(currentStartId)) stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun releasePlayer() {
        energyUpdates?.cancel()
        energyUpdates = null
        val previous = player
        player = null
        previous?.release()
    }

    override fun onDestroy() {
        if (trackTitle != null) MusicPlayback.publish(activeRequest, MusicState())
        releasePlayer()
        scope.cancel()
        session?.release()
        session = null
        super.onDestroy()
    }
}

/** Small shared buffer of bass measurements indexed by their position in the selected track. */
internal class PlaybackEnergy {
    private data class Reading(val positionMs: Long, val value: Float)

    private val readings = ArrayDeque<Reading>()
    private var lastPlayedMs = 0L

    @Synchronized
    fun flush(): Long {
        readings.clear()
        return lastPlayedMs
    }

    @Synchronized
    fun add(positionMs: Long, value: Float) {
        if (readings.size == 120) readings.removeFirst()
        readings.addLast(Reading(positionMs, value))
    }

    @Synchronized
    fun at(positionMs: Long): Float {
        lastPlayedMs = positionMs
        while (readings.size > 1 && readings[1].positionMs <= positionMs) readings.removeFirst()
        val reading = readings.firstOrNull() ?: return 0f
        return if (positionMs - reading.positionMs in 0..200) reading.value else 0f
    }
}

@OptIn(UnstableApi::class)
internal class BeatAudioProcessor(private val samples: PlaybackEnergy) : BaseAudioProcessor() {
    private var rate = 0
    private var bass = DoubleArray(0)
    private var sub = DoubleArray(0)
    private var bassCoefficient = 0.0
    private var subCoefficient = 0.0
    private var originMs = 0L
    private var frames = 0L
    private var framesInWindow = 0
    private var power = 0.0
    private var baseline = 0.0
    private var previousLevel = 0.0
    private var energy = 0.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat
        else AudioProcessor.AudioFormat.NOT_SET

    override fun onFlush() {
        originMs = samples.flush()
        rate = inputAudioFormat.sampleRate
        frames = 0
        framesInWindow = 0
        power = 0.0
        baseline = 0.0
        previousLevel = 0.0
        energy = 0.0
        if (rate <= 0) return
        bass = DoubleArray(inputAudioFormat.channelCount)
        sub = DoubleArray(inputAudioFormat.channelCount)
        bassCoefficient = 1 - exp(-2 * PI * 180 / rate)
        subCoefficient = 1 - exp(-2 * PI * 35 / rate)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val pcm = inputBuffer.duplicate().order(ByteOrder.nativeOrder())
        val windowFrames = (rate * SAMPLE_INTERVAL_MS / 1000).toInt().coerceAtLeast(1)
        while (bass.isNotEmpty() && pcm.remaining() >= bass.size * 2) {
            for (channel in bass.indices) {
                val amplitude = pcm.short / 32768.0
                bass[channel] += bassCoefficient * (amplitude - bass[channel])
                sub[channel] += subCoefficient * (amplitude - sub[channel])
                val filtered = bass[channel] - sub[channel]
                power += filtered * filtered
            }
            frames++
            framesInWindow++
            if (framesInWindow == windowFrames) {
                val level = sqrt(power / (framesInWindow * bass.size))
                // Track the baseline slowly, emphasizing bass accents above the preceding windows.
                baseline += 0.035 * (level - baseline)
                val sustained = (level / maxOf(0.02, baseline * 2)).coerceIn(0.0, 1.0)
                val attack = ((level - previousLevel) / maxOf(0.008, baseline)).coerceIn(0.0, 1.0)
                previousLevel = level
                val target = 0.7 * sustained + 0.3 * attack
                energy += (if (target > energy) 0.75 else 0.35) * (target - energy)
                val centerMs = (frames * 1000 - framesInWindow * 500) / rate
                samples.add(originMs + centerMs, energy.toFloat())
                framesInWindow = 0
                power = 0.0
            }
        }
        replaceOutputBuffer(inputBuffer.remaining()).put(inputBuffer).flip()
    }
}
