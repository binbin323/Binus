package cn.bin.busic

import cn.bin.busic.model.StemPreset
import cn.bin.busic.model.StemSeparationConfig
import cn.bin.busic.playback.floatSampleToPcm16
import cn.bin.busic.playback.pcm16ToFloatSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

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
    fun pcm16FloatConversionsClampAndRoundTripAccurately() {
        assertEquals(0f, pcm16ToFloatSample(0), 0.0001f)
        assertEquals(-1f, pcm16ToFloatSample(Short.MIN_VALUE), 0.0001f)
        assertEquals(Short.MAX_VALUE, floatSampleToPcm16(1.5f))
        assertEquals(Short.MIN_VALUE, floatSampleToPcm16(-1.5f))
        for (value in Short.MIN_VALUE..Short.MAX_VALUE) {
            val sample = value.toShort()
            assertEquals(sample, floatSampleToPcm16(pcm16ToFloatSample(sample)))
        }
        val mid = floatSampleToPcm16(0.5f)
        assertEquals(0.5f, pcm16ToFloatSample(mid), 0.001f)
    }
}
