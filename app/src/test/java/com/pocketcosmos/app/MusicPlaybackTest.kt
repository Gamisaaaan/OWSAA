package com.pocketcosmos.app

import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(UnstableApi::class)
class MusicPlaybackTest {
    @Test
    fun bassChangesEnergyWithoutChangingAudioSamples() {
        val samples = PlaybackEnergy()
        val processor = BeatAudioProcessor(samples)
        processor.configure(AudioProcessor.AudioFormat(8_000, 1, C.ENCODING_PCM_16BIT))
        processor.flush()

        val silence = pcmWindow { 0 }
        processor.queueInput(silence)
        assertEquals(0f, samples.at(25), 0f)
        assertEquals(800, processor.output.remaining())

        val bass = pcmWindow { frame -> (16_000 * sin(2 * PI * 80 * frame / 8_000)).toInt() }
        val expected = ByteArray(bass.remaining()).also { bass.duplicate().get(it) }
        processor.queueInput(bass)
        val output = processor.output
        val actual = ByteArray(output.remaining()).also { output.get(it) }

        assertArrayEquals(expected, actual)
        assertEquals(0f, samples.at(49), 0f)
        assertTrue(samples.at(75) > .4f)
        assertEquals(0f, samples.at(400), 0f)
    }

    private fun pcmWindow(sampleAt: (Int) -> Int): ByteBuffer =
        ByteBuffer.allocateDirect(800).order(ByteOrder.nativeOrder()).apply {
            repeat(400) { frame -> putShort(sampleAt(frame).toShort()) }
            flip()
        }
}
