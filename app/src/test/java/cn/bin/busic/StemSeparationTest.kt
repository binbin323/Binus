package cn.bin.busic

import cn.bin.busic.model.StemPreset
import cn.bin.busic.model.StemSeparationConfig
import cn.bin.busic.playback.SpectralVocalSeparator
import cn.bin.busic.playback.floatSampleToPcm16
import cn.bin.busic.playback.pcm16ToFloatSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class StemSeparationTest {

    @Test
    fun presetsProduceExpectedVocalAndAccompanimentMixes() {
        val acc = StemSeparationConfig.fromPreset(StemPreset.ACCOMPANIMENT)
        assertTrue(acc.enabled)
        assertEquals(StemPreset.ACCOMPANIMENT, acc.activePreset)
        assertEquals("纯伴奏", acc.badgeLabel)
        assertEquals(0.4f, acc.mixSample(vocal = 0.6f, accompaniment = 0.4f), 0.001f)

        val vocalOnly = StemSeparationConfig.fromPreset(StemPreset.VOCALS_ONLY)
        assertTrue(vocalOnly.enabled)
        assertEquals(StemPreset.VOCALS_ONLY, vocalOnly.activePreset)
        assertEquals("纯人声", vocalOnly.badgeLabel)
        assertEquals(0.6f, vocalOnly.mixSample(vocal = 0.6f, accompaniment = 0.4f), 0.001f)

        val karaokeGuide = StemSeparationConfig.fromPreset(StemPreset.KARAOKE_GUIDE)
        assertTrue(karaokeGuide.enabled)
        assertEquals(StemPreset.KARAOKE_GUIDE, karaokeGuide.activePreset)
        assertEquals("伴奏", karaokeGuide.badgeLabel)
        assertEquals(0.22f * 0.5f + 0.4f, karaokeGuide.mixSample(vocal = 0.5f, accompaniment = 0.4f), 0.001f)

        val orig = StemSeparationConfig.fromPreset(StemPreset.ORIGINAL)
        assertFalse(orig.enabled)
        assertEquals(StemPreset.ORIGINAL, orig.activePreset)
        assertEquals("分轨", orig.badgeLabel)

        // Single-axis balance slider mapping: -1 = vocals, 0 = original, +1 = accompaniment
        val center = StemSeparationConfig.fromBalance(0f)
        assertEquals(1f, center.vocalGain, 0.001f)
        assertEquals(1f, center.accompanimentGain, 0.001f)
        assertEquals(0f, center.balance, 0.001f)
        assertEquals("原声", center.badgeLabel)

        val leftVoc = StemSeparationConfig.fromBalance(-1f)
        assertEquals(1f, leftVoc.vocalGain, 0.001f)
        assertEquals(0f, leftVoc.accompanimentGain, 0.001f)
        assertEquals(-1f, leftVoc.balance, 0.001f)
        assertEquals("纯人声", leftVoc.badgeLabel)

        val leftHalf = StemSeparationConfig.fromBalance(-0.5f)
        assertEquals(1f, leftHalf.vocalGain, 0.001f)
        assertEquals(0.5f, leftHalf.accompanimentGain, 0.001f)
        assertEquals(-0.5f, leftHalf.balance, 0.001f)
        assertEquals("人声", leftHalf.badgeLabel)

        val rightAcc = StemSeparationConfig.fromBalance(1f)
        assertEquals(0f, rightAcc.vocalGain, 0.001f)
        assertEquals(1f, rightAcc.accompanimentGain, 0.001f)
        assertEquals(1f, rightAcc.balance, 0.001f)
        assertEquals("纯伴奏", rightAcc.badgeLabel)
    }

    @Test
    fun spectralSeparatorUnityGainReconstructsStereoExactly() {
        val sr = 44_100
        val sep = SpectralVocalSeparator(sr)
        sep.setGainsImmediate(1f, 1f)

        val totalFrames = 16_384
        val orig = FloatArray(totalFrames * 2)
        for (n in 0 until totalFrames) {
            val t = n.toDouble() / sr
            orig[n * 2] = (0.30 * sin(2 * PI * 440.0 * t) + 0.25 * sin(2 * PI * 80.0 * t)).toFloat()
            orig[n * 2 + 1] = (0.30 * sin(2 * PI * 440.0 * t) + 0.25 * sin(2 * PI * 1320.0 * t)).toFloat()
        }

        val processed = orig.copyOf()
        sep.processStereoInterleaved(processed, totalFrames, targetVocalGain = 1f, targetAccGain = 1f)

        // After exact FFT_SIZE latency, reconstruction error must be near floating-point noise floor
        val lag = SpectralVocalSeparator.FFT_SIZE
        var maxErr = 0f
        for (n in lag + 2048 until totalFrames) {
            val errL = abs(processed[n * 2] - orig[(n - lag) * 2])
            val errR = abs(processed[n * 2 + 1] - orig[(n - lag) * 2 + 1])
            if (errL > maxErr) maxErr = errL
            if (errR > maxErr) maxErr = errR
        }
        assertTrue("Expected near-zero COLA unity error, got $maxErr", maxErr < 1e-4f)
    }

    @Test
    fun spectralSeparatorCancelsCenterVocalWhilePreservingBassAndStereoInstruments() {
        val sr = 44_100
        val totalFrames = 24_576
        val vocalFreq = 660.0   // Center-panned vocal
        val bassFreq = 75.0     // Center-panned kick/bass (must stay in accompaniment!)
        val leftInstFreq = 1380.0  // Hard-left guitar
        val rightInstFreq = 2420.0 // Hard-right synth

        val mix = FloatArray(totalFrames * 2)
        for (n in 0 until totalFrames) {
            val t = n.toDouble() / sr
            val voc = 0.28 * sin(2 * PI * vocalFreq * t)
            val bass = 0.28 * sin(2 * PI * bassFreq * t)
            val leftInst = 0.28 * sin(2 * PI * leftInstFreq * t)
            val rightInst = 0.28 * sin(2 * PI * rightInstFreq * t)
            mix[n * 2] = (voc + bass + leftInst).toFloat()
            mix[n * 2 + 1] = (voc + bass + rightInst).toFloat()
        }

        val measureStart = 12_288
        val measureLen = 8_192

        // 1. Accompaniment-only mode (voc=0, acc=1)
        val accOut = mix.copyOf()
        val accSep = SpectralVocalSeparator(sr).apply { setGainsImmediate(0f, 1f) }
        accSep.processStereoInterleaved(accOut, totalFrames, targetVocalGain = 0f, targetAccGain = 1f)

        val vocInAccDb = toneDb(accOut, 0, measureStart, measureLen, sr, vocalFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, vocalFreq)
        val bassInAccDb = toneDb(accOut, 0, measureStart, measureLen, sr, bassFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, bassFreq)
        val leftInAccDb = toneDb(accOut, 0, measureStart, measureLen, sr, leftInstFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, leftInstFreq)
        val rightInAccDb = toneDb(accOut, 1, measureStart, measureLen, sr, rightInstFreq) -
            toneDb(mix, 1, measureStart, measureLen, sr, rightInstFreq)

        assertTrue("Center vocal should drop >= 18 dB in accompaniment, got $vocInAccDb dB", vocInAccDb <= -18.0)
        assertTrue("Sub-bass (<130Hz) must be preserved within 1 dB, got $bassInAccDb dB", abs(bassInAccDb) < 1.0)
        assertTrue("Hard-left instrument must keep stereo gain within 1 dB, got $leftInAccDb dB", abs(leftInAccDb) < 1.0)
        assertTrue("Hard-right instrument must keep stereo gain within 1 dB, got $rightInAccDb dB", abs(rightInAccDb) < 1.0)

        // 2. Vocals-only mode (voc=1, acc=0)
        val vocOut = mix.copyOf()
        val vocSep = SpectralVocalSeparator(sr).apply { setGainsImmediate(1f, 0f) }
        vocSep.processStereoInterleaved(vocOut, totalFrames, targetVocalGain = 1f, targetAccGain = 0f)

        val vocInVocDb = toneDb(vocOut, 0, measureStart, measureLen, sr, vocalFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, vocalFreq)
        val bassInVocDb = toneDb(vocOut, 0, measureStart, measureLen, sr, bassFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, bassFreq)
        val leftInVocDb = toneDb(vocOut, 0, measureStart, measureLen, sr, leftInstFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, leftInstFreq)

        assertTrue("Center vocal should stay intact within 1 dB, got $vocInVocDb dB", abs(vocInVocDb) < 1.0)
        assertTrue("Sub-bass must be rejected >= 25 dB in vocals-only, got $bassInVocDb dB", bassInVocDb <= -25.0)
        assertTrue("Hard-left instrument must be rejected >= 20 dB in vocals-only, got $leftInVocDb dB", leftInVocDb <= -20.0)
    }

    @Test
    fun accompanimentModeAlsoRemovesStereoPartOfWidenedVocal() {
        val sr = 44_100
        val totalFrames = 24_576
        val vocalFreq = 660.0
        val leftInstFreq = 1380.0

        // Centre vocal plus a stereo-widening component (+w on L, -w on R), like a chorus/reverb return
        val mix = FloatArray(totalFrames * 2)
        for (n in 0 until totalFrames) {
            val t = n.toDouble() / sr
            val voc = 0.28 * sin(2 * PI * vocalFreq * t)
            val wide = 0.10 * cos(2 * PI * vocalFreq * t)
            val leftInst = 0.28 * sin(2 * PI * leftInstFreq * t)
            mix[n * 2] = (voc + wide + leftInst).toFloat()
            mix[n * 2 + 1] = (voc - wide).toFloat()
        }

        val out = mix.copyOf()
        SpectralVocalSeparator(sr).apply { setGainsImmediate(0f, 1f) }
            .processStereoInterleaved(out, totalFrames, targetVocalGain = 0f, targetAccGain = 1f)

        val measureStart = 12_288
        val measureLen = 8_192
        for (ch in 0..1) {
            val vocDb = toneDb(out, ch, measureStart, measureLen, sr, vocalFreq) -
                toneDb(mix, ch, measureStart, measureLen, sr, vocalFreq)
            assertTrue("Widened vocal should drop >= 18 dB on channel $ch, got $vocDb dB", vocDb <= -18.0)
        }
        val leftDb = toneDb(out, 0, measureStart, measureLen, sr, leftInstFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, leftInstFreq)
        assertTrue("Hard-left instrument must keep gain within 1 dB, got $leftDb dB", abs(leftDb) < 1.0)
    }

    @Test
    fun vocalsOnlyModeRejectsPartiallyPannedInstrument() {
        val sr = 44_100
        val totalFrames = 24_576
        val vocalFreq = 660.0
        val instFreq = 1380.0

        // Instrument panned ~4.4 dB to the left: strongly correlated L/R but clearly off-centre
        val mix = FloatArray(totalFrames * 2)
        for (n in 0 until totalFrames) {
            val t = n.toDouble() / sr
            val voc = 0.28 * sin(2 * PI * vocalFreq * t)
            val inst = 0.28 * sin(2 * PI * instFreq * t)
            mix[n * 2] = (voc + inst).toFloat()
            mix[n * 2 + 1] = (voc + 0.6 * inst).toFloat()
        }

        val out = mix.copyOf()
        SpectralVocalSeparator(sr).apply { setGainsImmediate(1f, 0f) }
            .processStereoInterleaved(out, totalFrames, targetVocalGain = 1f, targetAccGain = 0f)

        val measureStart = 12_288
        val measureLen = 8_192
        val vocDb = toneDb(out, 0, measureStart, measureLen, sr, vocalFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, vocalFreq)
        val instDb = toneDb(out, 0, measureStart, measureLen, sr, instFreq) -
            toneDb(mix, 0, measureStart, measureLen, sr, instFreq)
        assertTrue("Centre vocal should stay within 1 dB, got $vocDb dB", abs(vocDb) < 1.0)
        assertTrue("Panned instrument must be rejected >= 20 dB in vocals-only, got $instDb dB", instDb <= -20.0)
    }

    @Test
    fun accompanimentModeSuppressesDiffuseCentreReverbAfterDryVocalStops() {
        for (sr in listOf(44_100, 48_000, 96_000, 192_000)) {
            val n = sr
            val dryEnd = (sr * 0.4).toInt()
            val mix = FloatArray(n * 2)
            for (i in 0 until n) {
                val t = i.toDouble() / sr
                val dry = if (i < dryEnd) 0.28 * sin(2 * PI * 660 * t) else 0.0
                val decay = if (i >= dryEnd) kotlin.math.exp(-(i - dryEnd).toDouble() / (sr * 0.16)) else 0.0
                // Diffuse reverb has more Side than Mid energy, so the centre-coherence mask closes.
                val mid = dry + 0.04 * decay * sin(2 * PI * 660 * t)
                val side = 0.10 * decay * cos(2 * PI * 660 * t)
                mix[i * 2] = (mid + side).toFloat()
                mix[i * 2 + 1] = (mid - side).toFloat()
            }
            val output = mix.copyOf()
            SpectralVocalSeparator(sr).apply { setGainsImmediate(0f, 1f) }
                .processStereoInterleaved(output, n, 0f, 1f)
            var inputEnergy = 0.0
            var outputEnergy = 0.0
            for (i in (sr * 0.48).toInt() until (sr * 0.58).toInt()) {
                val j = i + SpectralVocalSeparator.FFT_SIZE
                val before = (mix[i * 2] + mix[i * 2 + 1]) * 0.5
                val after = (output[j * 2] + output[j * 2 + 1]) * 0.5
                inputEnergy += before * before
                outputEnergy += after * after
            }
            val db = 10 * log10((outputEnergy + 1e-20) / inputEnergy)
            assertTrue("Centre reverb should drop >= 12 dB at $sr Hz, got $db dB", db <= -12.0)
        }
    }

    @Test
    fun separatorResetClearsVocalAndReverbHistory() {
        val sep = SpectralVocalSeparator().apply { setGainsImmediate(0f, 1f) }
        val signal = FloatArray(32_768) { i ->
            (0.3 * sin(2 * PI * 660 * (i / 2) / 44_100)).toFloat()
        }
        sep.processStereoInterleaved(signal, signal.size / 2, 0f, 1f)
        sep.reset()
        val silence = FloatArray(16_384)
        sep.processStereoInterleaved(silence, silence.size / 2, 0f, 1f)
        assertTrue("Reset must not leave audio from the previous track", silence.all { it == 0f })

        val next = FloatArray(32_768) { i ->
            (0.3 * sin(2 * PI * 1380 * (i / 2) / 44_100)).toFloat()
        }
        val fresh = next.copyOf()
        sep.processStereoInterleaved(next, next.size / 2, 0f, 1f)
        SpectralVocalSeparator().apply { setGainsImmediate(0f, 1f) }
            .processStereoInterleaved(fresh, fresh.size / 2, 0f, 1f)
        for (i in next.indices) {
            assertEquals("Reset state differs from a fresh separator at $i", fresh[i], next[i], 1e-6f)
        }
    }

    @Test
    fun sampleAndBlockProcessingAgreeAcrossSampleRates() {
        for (sr in listOf(8_000, 44_100, 48_000, 96_000, 192_000)) {
            val n = 16_384
            val input = FloatArray(n * 2)
            for (i in 0 until n) {
                val t = i.toDouble() / sr
                val mid = 0.25 * sin(2 * PI * 660 * t)
                val side = 0.08 * cos(2 * PI * 660 * t)
                input[i * 2] = (mid + side + 0.1 * sin(2 * PI * 1380 * t)).toFloat()
                input[i * 2 + 1] = (mid - side).toFloat()
            }
            val block = input.copyOf()
            SpectralVocalSeparator(sr).apply { setGainsImmediate(0f, 1f) }
                .processStereoInterleaved(block, n, 0f, 1f)
            val single = SpectralVocalSeparator(sr).apply { setGainsImmediate(0f, 1f) }
            val pair = FloatArray(2)
            for (i in 0 until n) {
                single.processStereoSample(input[i * 2], input[i * 2 + 1], 0f, 1f, pair)
                assertTrue("Non-finite output at $sr Hz", pair.all { it.isFinite() })
                assertEquals("Left mismatch at $sr Hz, frame $i", block[i * 2], pair[0], 1e-6f)
                assertEquals("Right mismatch at $sr Hz, frame $i", block[i * 2 + 1], pair[1], 1e-6f)
            }
        }
    }

    @Test
    fun hiResFaderDoesNotSpeedUpWithSampleRate() {
        for (sr in listOf(96_000, 192_000)) {
            val sep = SpectralVocalSeparator(sr).apply { setGainsImmediate(1f, 1f) }
            val pair = FloatArray(2)
            val changeAt = sr / 2
            val probeAt = changeAt + (sr * 0.04).toInt() + SpectralVocalSeparator.FFT_SIZE
            for (n in 0..probeAt) {
                val gain = if (n < changeAt) 1f else 0f
                // Equal stem gains bypass all masks; DC makes the fader envelope observable.
                sep.processStereoSample(0.25f, 0.25f, gain, gain, pair)
            }
            val remainingGain = pair[0] / 0.25f
            assertTrue(
                "40 ms into the fade at $sr Hz, expected the calibrated envelope, got $remainingGain",
                remainingGain in 0.035f..0.18f
            )
        }
    }

    @Test
    fun pcm16FloatConversionsClampAndRoundTripAccurately() {
        assertEquals(0f, pcm16ToFloatSample(0), 0.0001f)
        assertEquals(-1f, pcm16ToFloatSample(Short.MIN_VALUE), 0.0001f)
        assertEquals(Short.MAX_VALUE, floatSampleToPcm16(1.5f))
        assertEquals((-32767).toShort(), floatSampleToPcm16(-1.5f))
        val mid = floatSampleToPcm16(0.5f)
        assertEquals(0.5f, pcm16ToFloatSample(mid), 0.001f)
    }

    private fun toneDb(
        interleaved: FloatArray,
        channel: Int,
        startFrame: Int,
        length: Int,
        sampleRate: Int,
        freqHz: Double
    ): Double {
        var re = 0.0
        var im = 0.0
        val w = 2.0 * PI * freqHz / sampleRate
        for (i in 0 until length) {
            val s = interleaved[(startFrame + i) * 2 + channel].toDouble()
            // Hann window for clean single-tone Goertzel/DFT magnitude
            val win = 0.5 * (1.0 - cos(2.0 * PI * i / length))
            val sw = s * win
            re += sw * cos(w * i)
            im -= sw * sin(w * i)
        }
        val mag = sqrt(re * re + im * im) / (length * 0.25)
        return 20.0 * log10(mag.coerceAtLeast(1e-9))
    }
}
