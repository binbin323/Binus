package cn.bin.busic.playback

import java.nio.FloatBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Periodic Hann analysis and weighted overlap-add for Breeze's planar complex tensors. */
internal class BreezeStft {
    private val real = FloatArray(FFT_SIZE)
    private val imaginary = FloatArray(FFT_SIZE)
    private val history = FloatArray(CENTER * CHANNELS)
    private val overlap = Array(CHANNELS) { FloatArray(BLOCK_FRAMES * 2 + FFT_SIZE) }
    private val weights = FloatArray(overlap[0].size)
    private var primed = false

    fun analyze(audio: FloatArray, lookahead: FloatArray, spectrum: FloatBuffer) {
        for (hop in 0 until HOPS_PER_BLOCK) {
            val start = hop * HOP_SIZE - CENTER
            for (channel in 0 until CHANNELS) {
                for (i in 0 until FFT_SIZE) {
                    val frame = start + i
                    val index = frame * CHANNELS + channel
                    val sample = when {
                        frame < 0 -> history[index + history.size]
                        frame >= BLOCK_FRAMES -> lookahead[index - audio.size]
                        else -> audio[index]
                    }
                    real[i] = sample * window[i]
                }
                imaginary.fill(0f)
                fft(inverse = false)
                val base = (hop * 4 + channel * 2) * BINS
                spectrum.position(base)
                spectrum.put(real, 0, BINS)
                spectrum.put(imaginary, 0, BINS)
            }
        }
        spectrum.clear()
        audio.copyInto(history, startIndex = audio.size - history.size)
    }

    fun synthesizeVocals(stems: FloatBuffer, vocals: FloatArray): Boolean {
        val offset = if (primed) BLOCK_FRAMES else 0
        for (hop in 0 until HOPS_PER_BLOCK) {
            val start = offset + hop * HOP_SIZE
            for (i in 0 until FFT_SIZE) weights[start + i] += window[i] * window[i]

            // Each hop emits four stems in [L real, L imaginary, R real, R imaginary] planes.
            // The first stem is vocals. Its aligned residual in the input is the accompaniment.
            for (channel in 0 until CHANNELS) {
                val base = (hop * 16 + channel * 2) * BINS
                stems.position(base)
                stems.get(real, 0, BINS)
                stems.get(imaginary, 0, BINS)
                imaginary[0] = 0f
                real[BINS] = 0f
                imaginary[BINS] = 0f
                for (bin in 1 until BINS) {
                    real[FFT_SIZE - bin] = real[bin]
                    imaginary[FFT_SIZE - bin] = -imaginary[bin]
                }
                fft(inverse = true)
                val sum = overlap[channel]
                for (i in 0 until FFT_SIZE) sum[start + i] += real[i] * window[i] / FFT_SIZE
            }
        }
        stems.clear()

        if (!primed) {
            primed = true
            return false
        }
        // Include one sample from the next block for interpolation back to the playback rate.
        for (i in 0..BLOCK_FRAMES) {
            val pos = CENTER + i
            for (channel in 0 until CHANNELS) {
                val sample = overlap[channel][pos] / weights[pos]
                check(sample.isFinite()) { "Non-finite Breeze output" }
                vocals[i * CHANNELS + channel] = sample
            }
        }
        for (sum in overlap) shiftBlock(sum)
        shiftBlock(weights)
        return true
    }

    private fun shiftBlock(values: FloatArray) {
        values.copyInto(values, startIndex = BLOCK_FRAMES)
        values.fill(0f, fromIndex = values.size - BLOCK_FRAMES)
    }

    private fun fft(inverse: Boolean) {
        for (i in 0 until FFT_SIZE) {
            val reversed = bitReverse[i]
            if (i < reversed) {
                val re = real[i]
                val im = imaginary[i]
                real[i] = real[reversed]
                imaginary[i] = imaginary[reversed]
                real[reversed] = re
                imaginary[reversed] = im
            }
        }

        val sine = if (inverse) inverseSine else forwardSine
        var length = 2
        while (length <= FFT_SIZE) {
            val half = length / 2
            val step = FFT_SIZE / length
            for (start in 0 until FFT_SIZE step length) {
                var twiddle = 0
                for (i in start until start + half) {
                    val pair = i + half
                    val cos = cosine[twiddle]
                    val sin = sine[twiddle]
                    val re = real[pair] * cos - imaginary[pair] * sin
                    val im = real[pair] * sin + imaginary[pair] * cos
                    real[pair] = real[i] - re
                    imaginary[pair] = imaginary[i] - im
                    real[i] += re
                    imaginary[i] += im
                    twiddle += step
                }
            }
            length *= 2
        }
    }

    companion object {
        const val SAMPLE_RATE = 44_100
        const val CHANNELS = 2
        const val HOP_SIZE = 512
        const val BLOCK_FRAMES = 4096
        private const val HOPS_PER_BLOCK = BLOCK_FRAMES / HOP_SIZE
        private const val FFT_SIZE = 2048
        private const val CENTER = FFT_SIZE / 2
        private const val BINS = FFT_SIZE / 2

        private val bitReverse = IntArray(FFT_SIZE) { Integer.reverse(it) ushr 21 }
        private val window = FloatArray(FFT_SIZE) { (0.5 - 0.5 * cos(2 * PI * it / FFT_SIZE)).toFloat() }
        private val cosine = FloatArray(BINS) { cos(2 * PI * it / FFT_SIZE).toFloat() }
        private val forwardSine = FloatArray(BINS) { sin(-2 * PI * it / FFT_SIZE).toFloat() }
        private val inverseSine = FloatArray(BINS) { -forwardSine[it] }
    }
}
