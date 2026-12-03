package cn.bin.busic

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.util.UnstableApi
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.bin.busic.model.StemEngineStatus
import cn.bin.busic.model.StemPreset
import cn.bin.busic.model.StemSeparationConfig
import cn.bin.busic.playback.BreezeStemAudioProcessor
import cn.bin.busic.playback.LiveStemController
import com.google.common.collect.ImmutableList
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

@RunWith(AndroidJUnit4::class)
@OptIn(UnstableApi::class)
class BreezeStemInstrumentedTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun modelProducesComplementaryStemsAndPreservesThePartialTail() {
        withPipeline { pipeline ->
            for ((rate, channels) in listOf(44_100 to 2, 48_000 to 2, 192_000 to 1)) {
                val input = signal(rate, channels)
                pipeline.configure(AudioFormat(rate, channels, C.ENCODING_PCM_16BIT))
                val vocals = render(pipeline, input, StemPreset.VOCALS_ONLY)
                assertEquals(StemEngineStatus.ACTIVE, LiveStemController.status.value)
                val accompaniment = render(pipeline, input, StemPreset.ACCOMPANIMENT)
                assertEquals(StemEngineStatus.ACTIVE, LiveStemController.status.value)
                assertEquals(input.size, vocals.size)
                assertEquals(input.size, accompaniment.size)
                val settled = rate * channels / 50
                for (i in settled until input.size) {
                    assertTrue("Invalid mix at $rate Hz, sample $i", abs(input[i] - vocals[i] - accompaniment[i]) <= 1)
                }
                val changedSamples = (settled until input.size).count { abs(vocals[it] - input[it]) > 1_000 }
                assertTrue("Output matches dry audio at $rate Hz", changedSamples > input.size / 4)
            }
        }
    }

    @Test
    fun bypassAndSeekDiscardModelHistoryWithoutDroppingAudio() {
        withPipeline { pipeline ->
            val rate = 48_000
            val input = signal(rate, channels = 2)
            pipeline.configure(AudioFormat(rate, 2, C.ENCODING_PCM_16BIT))

            LiveStemController.updateConfig(StemSeparationConfig.fromPreset(StemPreset.ACCOMPANIMENT))
            pipeline.flush(StreamMetadata.DEFAULT)
            val output = ByteArrayOutputStream()
            val inputBytes = pcmBuffer(input)
            val end = inputBytes.limit()
            inputBytes.limit(4_517 * 4)
            queue(pipeline, inputBytes, output)
            assertEquals(0, output.size())

            LiveStemController.updateConfig(StemSeparationConfig())
            inputBytes.limit(end)
            queue(pipeline, inputBytes, output)
            drain(pipeline, output)
            assertArrayEquals(input, samples(output))

            val expected = render(pipeline, input, StemPreset.ACCOMPANIMENT)
            pipeline.flush(StreamMetadata.DEFAULT)
            queue(pipeline, pcmBuffer(ShortArray(input.size) { 12_000 }), ByteArrayOutputStream())
            pipeline.flush(StreamMetadata.DEFAULT)
            val afterSeek = ByteArrayOutputStream()
            queue(pipeline, pcmBuffer(input), afterSeek)
            drain(pipeline, afterSeek)
            assertArrayEquals(expected, samples(afterSeek))
        }
    }

    private fun withPipeline(test: (AudioProcessingPipeline) -> Unit) {
        val pipeline = AudioProcessingPipeline(ImmutableList.of(BreezeStemAudioProcessor(context.assets)))
        try {
            test(pipeline)
        } finally {
            LiveStemController.updateConfig(StemSeparationConfig())
            pipeline.reset()
        }
    }

    private fun render(pipeline: AudioProcessingPipeline, input: ShortArray, preset: StemPreset): ShortArray {
        LiveStemController.updateConfig(StemSeparationConfig.fromPreset(preset))
        pipeline.flush(StreamMetadata.DEFAULT)
        val output = ByteArrayOutputStream()
        queue(pipeline, pcmBuffer(input), output)
        drain(pipeline, output)
        return samples(output)
    }

    private fun queue(pipeline: AudioProcessingPipeline, input: ByteBuffer, output: ByteArrayOutputStream) {
        while (input.hasRemaining()) {
            val before = input.position()
            val bytesWritten = output.size()
            pipeline.queueInput(input)
            output.append(pipeline.output)
            assertTrue("PCM input stalled", input.position() > before || output.size() > bytesWritten)
        }
    }

    private fun drain(pipeline: AudioProcessingPipeline, output: ByteArrayOutputStream) {
        pipeline.queueEndOfStream()
        while (!pipeline.isEnded) {
            val tail = pipeline.output
            assertTrue("PCM tail stalled", tail.hasRemaining() || pipeline.isEnded)
            output.append(tail)
        }
    }

    private fun ByteArrayOutputStream.append(buffer: ByteBuffer) {
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        write(bytes)
    }

    private fun pcmBuffer(samples: ShortArray): ByteBuffer =
        ByteBuffer.allocateDirect(samples.size * 2).order(ByteOrder.nativeOrder()).apply {
            asShortBuffer().put(samples)
        }

    private fun samples(bytes: ByteArrayOutputStream): ShortArray {
        val buffer = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.nativeOrder()).asShortBuffer()
        return ShortArray(buffer.remaining()).also { buffer.get(it) }
    }

    private fun signal(rate: Int, channels: Int): ShortArray = ShortArray((rate / 2 + 7) * channels) { i ->
        val time = (i / channels).toDouble() / rate
        (8_000 * sin(2 * PI * 70 * time) + 1_500 * sin(2 * PI * (430 + i % channels * 137) * time)).toInt().toShort()
    }
}
