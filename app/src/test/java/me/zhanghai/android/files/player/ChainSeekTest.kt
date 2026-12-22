/*
 * Copyright (c) 2026 Ordo contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package me.zhanghai.android.files.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * #272: with Klang on, 96/192 kHz and 5.1 files stayed in BUFFERING after a seek. The music chain must give out
 * sound again right after the input that follows the seek's flush, at every rate and channel count it accepts.
 */
class ChainSeekTest {
    private fun playSeekPlay(rate: Int, channels: Int) {
        val klang = KlangProcessors().apply {
            reverb.effectEnabled = true
            warmth.effectEnabled = true
            truePeak.armed = true
        }
        val pipeline = AudioProcessingPipeline(ImmutableList.copyOf(klang.chain))
        val outFormat = pipeline.configure(AudioProcessor.AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
        val outFrameBytes = 2 * outFormat.channelCount
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        fun play(frames: Int): Long {
            var out = 0L
            val chunkFrames = 1_024
            var left = frames
            var phase = 0
            while (left > 0) {
                val n = minOf(chunkFrames, left)
                val input = ByteBuffer.allocateDirect(n * 2 * channels).order(ByteOrder.nativeOrder())
                repeat(n) {
                    val v = (Math.sin(phase++ * 0.05) * 30_000).toInt().toShort()
                    repeat(channels) { input.putShort(v) }
                }
                input.flip()
                var passes = 0
                while (input.hasRemaining() && passes++ < 100) {
                    pipeline.queueInput(input)
                    val buffer = pipeline.getOutput()
                    out += buffer.remaining()
                    buffer.position(buffer.limit())
                }
                assertEquals("input not taken at $rate Hz x $channels", 0, input.remaining())
                left -= n
            }
            return out / outFrameBytes
        }
        val frames = rate / 2
        val before = play(frames)
        assertEquals(frames - TruePeakLimiter.LATENCY.toLong(), before)
        pipeline.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val after = play(frames)
        assertEquals("after the seek at $rate Hz x $channels", frames - TruePeakLimiter.LATENCY.toLong(), after)
    }

    @Test fun stereo48k() = playSeekPlay(48_000, 2)
    @Test fun stereo96k() = playSeekPlay(96_000, 2)
    @Test fun stereo192k() = playSeekPlay(192_000, 2)
    @Test fun surround51At48k() = playSeekPlay(48_000, 6)

    // The detection fell behind real time on a Galaxy A15 at 96/192 kHz; above 48 kHz part of the 4x grid is the
    // file's own samples.
    @Test fun detectionChecksOnlyTheMissingPointsOfThe4xGrid() {
        assertArrayEquals(intArrayOf(0, 1, 2), TruePeakLimiter.phasesFor(48_000))
        assertArrayEquals(intArrayOf(1), TruePeakLimiter.phasesFor(96_000))
        assertArrayEquals(intArrayOf(), TruePeakLimiter.phasesFor(192_000))
    }

    // A 5.1 track after a stereo one: Klang skips it, so the stereo track's flag must not arm the limiter.
    @Test fun skippedFormatClearsTheProcessingFlag() {
        val klang = KlangProcessors().apply { reverb.effectEnabled = true }
        val stereo = AudioProcessingPipeline(ImmutableList.of<AudioProcessor>(klang.processor))
        stereo.configure(AudioProcessor.AudioFormat(48_000, 2, C.ENCODING_PCM_16BIT))
        stereo.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val input = ByteBuffer.allocateDirect(4_096).order(ByteOrder.nativeOrder())
        while (input.hasRemaining()) input.putShort(10_000)
        input.flip()
        stereo.queueInput(input)
        assertTrue(klang.processor.processing)
        AudioProcessingPipeline(ImmutableList.of<AudioProcessor>(klang.processor))
            .configure(AudioProcessor.AudioFormat(48_000, 6, C.ENCODING_PCM_16BIT))
        assertFalse(klang.processor.processing)
    }
}
