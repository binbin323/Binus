package cn.bin.busic.playback

import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor.AudioFormat
import androidx.media3.common.audio.AudioProcessor.StreamMetadata
import androidx.media3.common.audio.AudioProcessor.UnhandledAudioFormatException
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import cn.bin.busic.model.StemEngineStatus
import cn.bin.busic.model.StemSeparationConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.nio.ByteBuffer

/**
 * Lock-free real-time state bridge between UI / ViewModel and ExoPlayer's audio thread.
 */
object LiveStemController {

    @Volatile
    var desiredConfig: StemSeparationConfig = StemSeparationConfig()
        private set

    private val _status = MutableStateFlow(StemEngineStatus())
    val status: StateFlow<StemEngineStatus> = _status.asStateFlow()

    fun updateConfig(config: StemSeparationConfig) {
        desiredConfig = config
        _status.update { prev ->
            prev.copy(isActive = config.enabled && prev.isStereoSource)
        }
    }

    internal fun publishStreamFormat(sampleRateHz: Int, channelCount: Int, latencyMs: Int) {
        val stereo = channelCount >= 2
        _status.update { prev ->
            prev.copy(
                isStereoSource = stereo,
                sampleRateHz = sampleRateHz,
                latencyMs = latencyMs,
                isActive = desiredConfig.enabled && stereo
            )
        }
    }
}

/**
 * Ultra-lightweight, zero-model, single-pass Media3 [BaseAudioProcessor] for real-time
 * vocal & accompaniment separation via [SpectralVocalSeparator].
 *
 * - 0 MB model weight, 0 third-party ML runtimes, 0 background decoders, 0 disk cache.
 * - Instant real-time response (~46 ms STFT latency) on local, NetEase, and online audio.
 * - Zero-overhead passthrough when disabled; smooth wet/dry crossfade on toggle.
 */
@OptIn(UnstableApi::class)
class SpectralStemAudioProcessor : BaseAudioProcessor() {

    companion object {
        private const val TAG = "SpectralStemProcessor"
    }

    private val separator = SpectralVocalSeparator()
    private val outPair = FloatArray(2)

    private var smoothedWetMix = 0f
    private var primedSamples = 0

    override fun onConfigure(inputAudioFormat: AudioFormat): AudioFormat {
        val encoding = inputAudioFormat.encoding
        val channels = inputAudioFormat.channelCount
        val sampleRate = inputAudioFormat.sampleRate
        Log.i(TAG, "onConfigure: sr=$sampleRate ch=$channels enc=$encoding")
        if (sampleRate <= 0 || channels !in 1..2) {
            return AudioFormat.NOT_SET
        }
        separator.configure(sampleRate)
        primedSamples = 0
        LiveStemController.publishStreamFormat(
            sampleRateHz = sampleRate,
            channelCount = channels,
            latencyMs = separator.latencyMs
        )
        return when (encoding) {
            C.ENCODING_PCM_16BIT,
            C.ENCODING_PCM_FLOAT -> inputAudioFormat
            C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT -> AudioFormat(sampleRate, channels, C.ENCODING_PCM_FLOAT)
            else -> throw UnhandledAudioFormatException(inputAudioFormat)
        }
    }

    override fun onFlush(streamMetadata: StreamMetadata) {
        separator.reset()
        primedSamples = 0
        smoothedWetMix = 0f
        val cfg = LiveStemController.desiredConfig
        if (cfg.enabled) {
            separator.setGainsImmediate(cfg.vocalGain, cfg.accompanimentGain)
        }
    }

    override fun onReset() {
        separator.reset()
        primedSamples = 0
        smoothedWetMix = 0f
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining <= 0) return

        val inFmt = inputAudioFormat
        val outFmt = outputAudioFormat
        val channels = inFmt.channelCount
        val bytesPerFrame = inFmt.bytesPerFrame
        val sampleRate = inFmt.sampleRate
        if (channels <= 0 || bytesPerFrame <= 0 || sampleRate <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val numFrames = remaining / bytesPerFrame
        if (numFrames <= 0) {
            inputBuffer.position(inputBuffer.limit())
            return
        }

        val config = LiveStemController.desiredConfig
        val wantWet = config.enabled && channels >= 2

        // True zero-overhead, zero-latency passthrough when disabled and fade-out completed
        if (!wantWet && smoothedWetMix <= 0.0005f) {
            smoothedWetMix = 0f
            if (primedSamples > 0) {
                separator.reset()
                primedSamples = 0
            }
            passthrough(inputBuffer, inFmt.encoding, outFmt.encoding)
            return
        }

        // When enabling mid-playback, initialize faders cleanly before priming STFT pipeline
        if (wantWet && primedSamples == 0) {
            separator.setGainsImmediate(config.vocalGain, config.accompanimentGain)
        }

        val outBytesPerSample = if (outFmt.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val outBuf = replaceOutputBuffer(numFrames * channels * outBytesPerSample)

        val wetStep = 1f / (sampleRate * 0.020f).coerceAtLeast(1f) // ~20ms click-free crossfade
        val targetVocal = if (wantWet) config.vocalGain else 1f
        val targetAcc = if (wantWet) config.accompanimentGain else 1f

        for (i in 0 until numFrames) {
            val dryL = readInputSample(inputBuffer, inFmt.encoding)
            val dryR = if (channels >= 2) readInputSample(inputBuffer, inFmt.encoding) else dryL

            separator.processStereoSample(dryL, dryR, targetVocal, targetAcc, outPair)
            val isPrimed = primedSamples >= SpectralVocalSeparator.FFT_SIZE
            if (!isPrimed) {
                primedSamples++
            }

            // Hold dry output during the initial 46ms STFT priming fill so enabling never dips volume
            smoothedWetMix = if (wantWet && isPrimed) {
                (smoothedWetMix + wetStep).coerceAtMost(1f)
            } else if (!wantWet) {
                (smoothedWetMix - wetStep).coerceAtLeast(0f)
            } else {
                smoothedWetMix
            }

            val outL: Float
            val outR: Float
            if (smoothedWetMix >= 0.9995f) {
                outL = outPair[0]
                outR = outPair[1]
            } else if (smoothedWetMix <= 0.0005f) {
                outL = dryL
                outR = dryR
            } else {
                val inv = 1f - smoothedWetMix
                outL = dryL * inv + outPair[0] * smoothedWetMix
                outR = dryR * inv + outPair[1] * smoothedWetMix
            }

            if (channels >= 2) {
                writeOutputSample(outBuf, outFmt.encoding, outL)
                writeOutputSample(outBuf, outFmt.encoding, outR)
            } else {
                writeOutputSample(outBuf, outFmt.encoding, (outL + outR) * 0.5f)
            }
        }

        outBuf.flip()
    }

    private fun passthrough(input: ByteBuffer, inEnc: Int, outEnc: Int) {
        if (inEnc == outEnc) {
            val out = replaceOutputBuffer(input.remaining())
            out.put(input)
            out.flip()
            return
        }
        val samples = when (inEnc) {
            C.ENCODING_PCM_24BIT -> input.remaining() / 3
            C.ENCODING_PCM_32BIT -> input.remaining() / 4
            else -> input.remaining() / 2
        }
        val out = replaceOutputBuffer(samples * 4)
        for (i in 0 until samples) {
            out.putFloat(readInputSample(input, inEnc))
        }
        out.flip()
    }

    private fun readInputSample(buf: ByteBuffer, encoding: Int): Float = when (encoding) {
        C.ENCODING_PCM_16BIT -> pcm16ToFloatSample(buf.short)
        C.ENCODING_PCM_FLOAT -> buf.float
        C.ENCODING_PCM_24BIT -> {
            val b0 = buf.get().toInt() and 0xFF
            val b1 = buf.get().toInt() and 0xFF
            val b2 = buf.get().toInt()
            (b0 or (b1 shl 8) or (b2 shl 16)) / 8388608f
        }
        C.ENCODING_PCM_32BIT -> buf.int / 2147483648f
        else -> 0f
    }

    private fun writeOutputSample(buf: ByteBuffer, encoding: Int, sample: Float) {
        if (encoding == C.ENCODING_PCM_FLOAT) {
            buf.putFloat(sample.coerceIn(-1f, 1f))
        } else {
            buf.putShort(floatSampleToPcm16(sample))
        }
    }
}

internal fun pcm16ToFloatSample(sample: Short): Float = sample.toFloat() / 32768f

internal fun floatSampleToPcm16(sample: Float): Short {
    val clamped = sample.coerceIn(-1f, 1f)
    val scaled = (clamped * 32767f).toInt().coerceIn(-32768, 32767)
    return scaled.toShort()
}
