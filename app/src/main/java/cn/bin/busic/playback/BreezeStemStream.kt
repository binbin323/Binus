package cn.bin.busic.playback

import cn.bin.busic.playback.BreezeStft.Companion.BLOCK_FRAMES
import cn.bin.busic.playback.BreezeStft.Companion.CHANNELS
import cn.bin.busic.playback.BreezeStft.Companion.HOP_SIZE
import cn.bin.busic.playback.BreezeStft.Companion.SAMPLE_RATE
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

internal class BreezeStemStream(private val sampleRate: Int, private val model: BreezeModel) {
    private val stft = BreezeStft()
    private val blockNumerator = BLOCK_FRAMES * sampleRate
    // Keep the two pending blocks and the input block. Rotate into a spare slot so the caller can mix the output.
    private val blocks = Array(4) { PcmBlock((blockNumerator + SAMPLE_RATE - 1) / SAMPLE_RATE) }
    private val resampler = if (sampleRate == SAMPLE_RATE) null else BreezeInputResampler(sampleRate)
    private val analysisBlock = FloatArray(BLOCK_FRAMES * CHANNELS)
    private val lookahead = FloatArray(HOP_SIZE * CHANNELS)
    val vocals = FloatArray((BLOCK_FRAMES + 1) * CHANNELS)

    private var inputSlot = 0
    private var completeBlocks = 0
    val input: PcmBlock get() = blockBack(0)
    val bufferedFrames: Int get() = (0..completeBlocks).sumOf { blockBack(it).written }
    val bufferedBlocks: Int get() = completeBlocks + 1

    init {
        model.reset()
        prepareInput(phase = 0)
    }

    /** Finalize the current block and return the oldest block once its vocal overlap is complete. */
    fun finishBlock(): PcmBlock? {
        val current = input
        if (current.written < current.frames) {
            current.samples.fill(0f, current.written * CHANNELS, current.frames * CHANNELS)
        }
        val previous = if (completeBlocks >= 1) blockBack(1) else null
        val oldest = if (completeBlocks >= 2) blockBack(2) else null
        if (previous != null) {
            if (resampler == null) {
                previous.samples.copyInto(analysisBlock)
                current.samples.copyInto(lookahead, endIndex = lookahead.size)
            } else {
                resampler.convert(previous, oldest, current, analysisBlock)
                resampler.convert(current, previous, null, lookahead)
            }
            stft.analyze(analysisBlock, lookahead, model.spectrum)
            model.run()
            check(stft.synthesizeVocals(model.stems, vocals) == (oldest != null))
        }

        val nextPhase = current.phase + current.frames * SAMPLE_RATE - blockNumerator
        inputSlot = (inputSlot + 1) % blocks.size
        completeBlocks = (completeBlocks + 1).coerceAtMost(2)
        prepareInput(nextPhase)
        return oldest
    }

    fun pendingBlock(index: Int): PcmBlock = blockBack(completeBlocks - index)

    private fun blockBack(offset: Int): PcmBlock = blocks[(inputSlot + blocks.size - offset) % blocks.size]

    private fun prepareInput(phase: Int) {
        input.phase = phase
        input.frames = (blockNumerator - phase + SAMPLE_RATE - 1) / SAMPLE_RATE
        input.written = 0
    }

    class PcmBlock(capacity: Int) {
        val samples = FloatArray(capacity * CHANNELS)
        // Distance from the exact model block boundary to the first native sample, in SAMPLE_RATE units.
        var phase = 0
        var frames = 0
        var written = 0
    }
}

/** Band-limited input resampling with phase carried across blocks, including Hi-Res sources. */
private class BreezeInputResampler(private val sampleRate: Int) {
    private val coefficients = Array(PHASES) { phase ->
        val cutoff = minOf(1.0, SAMPLE_RATE.toDouble() / sampleRate) * 0.95
        val fraction = phase.toDouble() / PHASES
        val weights = FloatArray(TAPS) { tap ->
            val offset = tap - FIRST_TAP - fraction
            val angle = PI * offset
            val sinc = if (angle == 0.0) cutoff else sin(angle * cutoff) / angle
            val window = 0.5 + 0.5 * cos(angle / (TAPS / 2))
            (sinc * window).toFloat()
        }
        val sum = weights.sum()
        for (tap in weights.indices) weights[tap] /= sum
        weights
    }

    fun convert(
        block: BreezeStemStream.PcmBlock,
        before: BreezeStemStream.PcmBlock?,
        after: BreezeStemStream.PcmBlock?,
        output: FloatArray
    ) {
        var position = -block.phase
        for (i in output.indices step CHANNELS) {
            val center = Math.floorDiv(position, SAMPLE_RATE)
            val phase = position - center * SAMPLE_RATE
            val weights = coefficients[phase * PHASES / SAMPLE_RATE]
            var left = 0f
            var right = 0f
            for (tap in weights.indices) {
                val frame = center - FIRST_TAP + tap
                val source: BreezeStemStream.PcmBlock
                val index: Int
                when {
                    frame < 0 -> {
                        source = before ?: continue
                        index = source.frames + frame
                    }
                    frame >= block.frames -> {
                        source = after ?: continue
                        index = frame - block.frames
                    }
                    else -> {
                        source = block
                        index = frame
                    }
                }
                left += source.samples[index * CHANNELS] * weights[tap]
                right += source.samples[index * CHANNELS + 1] * weights[tap]
            }
            output[i] = left
            output[i + 1] = right
            position += sampleRate
        }
    }

    companion object {
        private const val TAPS = 32
        private const val FIRST_TAP = TAPS / 2 - 1
        private const val PHASES = 256
    }
}
