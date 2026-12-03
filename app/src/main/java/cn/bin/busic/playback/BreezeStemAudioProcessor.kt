package cn.bin.busic.playback

import android.content.res.AssetManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import cn.bin.busic.model.StemEngineStatus
import cn.bin.busic.model.StemSeparationConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import kotlin.math.roundToInt

object LiveStemController {
    private val config = MutableStateFlow(StemSeparationConfig())
    private val engineStatus = MutableStateFlow(StemEngineStatus.IDLE)
    val status: StateFlow<StemEngineStatus> = engineStatus.asStateFlow()
    val desiredConfig: StemSeparationConfig get() = config.value

    fun updateConfig(value: StemSeparationConfig) {
        config.value = value
    }

    internal fun publishStatus(value: StemEngineStatus) {
        engineStatus.value = value
    }
}

/** Separates decoded audio in playback order and preserves the input frame count and format rate. */
@OptIn(UnstableApi::class)
internal class BreezeStemAudioProcessor(private val assets: AssetManager) : BaseAudioProcessor() {
    private var model: BreezeModel? = null
    private var stream: BreezeStemStream? = null
    private var failed = false
    private var draining = false
    private var fadeStep = 0f
    private var vocalGain = 1f
    private var accompanimentGain = 1f

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        if (inputAudioFormat.channelCount !in 1..2 || inputAudioFormat.sampleRate !in 8_000..384_000) {
            return AudioFormat.NOT_SET
        }
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_16BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            C.ENCODING_PCM_24BIT, C.ENCODING_PCM_32BIT -> AudioFormat(
                inputAudioFormat.sampleRate, inputAudioFormat.channelCount, C.ENCODING_PCM_FLOAT
            )
            else -> AudioFormat.NOT_SET
        }
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        clearStream()
        fadeStep = 1f / (inputAudioFormat.sampleRate * 0.020f).coerceAtLeast(1f)
        val status = when {
            inputAudioFormat == AudioFormat.NOT_SET -> StemEngineStatus.IDLE
            outputAudioFormat == AudioFormat.NOT_SET -> StemEngineStatus.UNSUPPORTED
            else -> StemEngineStatus.IDLE
        }
        LiveStemController.publishStatus(status)
    }

    override fun onReset() {
        clearStream()
        releaseModel()
        LiveStemController.publishStatus(StemEngineStatus.IDLE)
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        val config = LiveStemController.desiredConfig
        if (!config.enabled) failed = false
        if (stream == null && config.enabled && !failed &&
            (config.vocalGain != 1f || config.accompanimentGain != 1f)
        ) {
            LiveStemController.publishStatus(StemEngineStatus.BUFFERING)
            stream = tryBreeze {
                val loaded = model ?: BreezeModel(assets).also { model = it }
                BreezeStemStream(inputAudioFormat.sampleRate, loaded)
            }
        }

        val active = stream
        if (active == null) {
            if (!failed) LiveStemController.publishStatus(StemEngineStatus.IDLE)
            passthrough(inputBuffer)
            return
        }
        if (!config.enabled && vocalGain == 1f && accompanimentGain == 1f) {
            stream = null
            LiveStemController.publishStatus(StemEngineStatus.IDLE)
            if (active.bufferedFrames > 0) outputPendingDry(active) else passthrough(inputBuffer)
            return
        }

        val block = active.input
        val channels = inputAudioFormat.channelCount
        val encoding = inputAudioFormat.encoding
        val count = minOf(block.frames - block.written, inputBuffer.remaining() / inputAudioFormat.bytesPerFrame)
        check(count > 0) { "Incomplete PCM frame" }
        repeat(count) { frame ->
            val left = readSample(inputBuffer, encoding)
            val index = (block.written + frame) * 2
            block.samples[index] = left
            block.samples[index + 1] = if (channels == 2) readSample(inputBuffer, encoding) else left
        }
        block.written += count
        if (block.written < block.frames) return

        val ready = tryBreeze { active.finishBlock() }
        if (failed) {
            outputPendingDry(active)
        } else if (ready != null) {
            val output = replaceOutputBuffer(ready.written * outputAudioFormat.bytesPerFrame)
            writeMix(output, ready, active.vocals, config)
            output.flip()
            LiveStemController.publishStatus(if (config.enabled) StemEngineStatus.ACTIVE else StemEngineStatus.IDLE)
        }
    }

    override fun onQueueEndOfStream() {
        // Media3 can signal EOS while it still owns our previous output buffer.
        draining = (stream?.bufferedFrames ?: 0) > 0
    }

    override fun isEnded(): Boolean = !draining && super.isEnded()

    override fun getOutput(): ByteBuffer {
        if (draining && !hasPendingOutput()) {
            val active = checkNotNull(stream)
            val config = LiveStemController.desiredConfig
            val output = replaceOutputBuffer(active.bufferedFrames * outputAudioFormat.bytesPerFrame)
            while (active.bufferedFrames > 0) {
                val ready = tryBreeze { active.finishBlock() }
                if (failed) {
                    writePendingDry(output, active)
                    break
                }
                if (ready != null) writeMix(output, ready, active.vocals, config)
            }
            output.flip()
            stream = null
            draining = false
            if (!failed) {
                LiveStemController.publishStatus(if (config.enabled) StemEngineStatus.ACTIVE else StemEngineStatus.IDLE)
            }
        }
        return super.getOutput()
    }

    private fun writeMix(
        output: ByteBuffer,
        block: BreezeStemStream.PcmBlock,
        vocals: FloatArray,
        config: StemSeparationConfig
    ) {
        val rate = inputAudioFormat.sampleRate
        val stereo = outputAudioFormat.channelCount == 2
        val targetVocal = if (config.enabled) config.vocalGain else 1f
        val targetAccompaniment = if (config.enabled) config.accompanimentGain else 1f
        var position = block.phase
        for (frame in 0 until block.written) {
            vocalGain += (targetVocal - vocalGain).coerceIn(-fadeStep, fadeStep)
            accompanimentGain += (targetAccompaniment - accompanimentGain).coerceIn(-fadeStep, fadeStep)
            val vocalWeight = vocalGain - accompanimentGain
            val vocalIndex = position / rate * 2
            val fraction = (position % rate).toFloat() / rate
            val vocalLeft = interpolate(vocals, vocalIndex, fraction)
            val vocalRight = interpolate(vocals, vocalIndex + 1, fraction)
            val dryLeft = block.samples[frame * 2] * accompanimentGain
            if (stereo) {
                writeSample(output, dryLeft + vocalLeft * vocalWeight)
                val dryRight = block.samples[frame * 2 + 1] * accompanimentGain
                writeSample(output, dryRight + vocalRight * vocalWeight)
            } else {
                writeSample(output, dryLeft + (vocalLeft + vocalRight) * 0.5f * vocalWeight)
            }
            position += BreezeStft.SAMPLE_RATE
        }
    }

    private fun interpolate(samples: FloatArray, index: Int, fraction: Float): Float =
        samples[index] + (samples[index + 2] - samples[index]) * fraction

    private fun passthrough(input: ByteBuffer) {
        val frames = input.remaining() / inputAudioFormat.bytesPerFrame
        val output = replaceOutputBuffer(frames * outputAudioFormat.bytesPerFrame)
        if (inputAudioFormat.encoding == outputAudioFormat.encoding) {
            output.put(input)
        } else {
            repeat(frames * inputAudioFormat.channelCount) {
                output.putFloat(readSample(input, inputAudioFormat.encoding))
            }
        }
        output.flip()
    }

    private fun outputPendingDry(active: BreezeStemStream) {
        val output = replaceOutputBuffer(active.bufferedFrames * outputAudioFormat.bytesPerFrame)
        writePendingDry(output, active)
        output.flip()
    }

    private fun writePendingDry(output: ByteBuffer, active: BreezeStemStream) {
        val channels = outputAudioFormat.channelCount
        for (index in 0 until active.bufferedBlocks) {
            val block = active.pendingBlock(index)
            for (frame in 0 until block.written) {
                writeSample(output, block.samples[frame * 2])
                if (channels == 2) writeSample(output, block.samples[frame * 2 + 1])
            }
        }
    }

    private fun readSample(input: ByteBuffer, encoding: Int): Float = when (encoding) {
        C.ENCODING_PCM_16BIT -> pcm16ToFloatSample(input.short)
        C.ENCODING_PCM_FLOAT -> input.float
        C.ENCODING_PCM_24BIT -> {
            val low = input.get().toInt() and 0xFF
            val mid = input.get().toInt() and 0xFF
            val high = input.get().toInt()
            (low or (mid shl 8) or (high shl 16)) / 8388608f
        }
        C.ENCODING_PCM_32BIT -> input.int / 2147483648f
        else -> error("Unsupported PCM encoding: $encoding")
    }

    private fun writeSample(output: ByteBuffer, sample: Float) {
        val value = if (sample.isFinite()) sample else 0f
        if (outputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
            output.putFloat(value.coerceIn(-1f, 1f))
        } else {
            output.putShort(floatSampleToPcm16(value))
        }
    }

    private fun clearStream() {
        stream = null
        failed = false
        draining = false
        vocalGain = 1f
        accompanimentGain = 1f
    }

    private inline fun <T> tryBreeze(block: () -> T): T? = try {
        block()
    } catch (error: Exception) {
        failBreeze(error)
        null
    } catch (error: LinkageError) {
        failBreeze(error)
        null
    }

    private fun failBreeze(error: Throwable) {
        Log.w(TAG, "Breeze processing failed; playing the original mix", error)
        clearStream()
        failed = true
        releaseModel()
        LiveStemController.publishStatus(StemEngineStatus.FAILED)
    }

    private fun releaseModel() {
        runCatching { model?.close() }.onFailure { Log.w(TAG, "Breeze session close failed", it) }
        model = null
    }

    companion object {
        private const val TAG = "BreezeStemProcessor"
    }
}

internal fun pcm16ToFloatSample(sample: Short): Float = sample.toFloat() / 32768f

internal fun floatSampleToPcm16(sample: Float): Short =
    (sample.coerceIn(-1f, 1f) * 32768f).roundToInt().coerceAtMost(32767).toShort()
