package cn.bin.busic

import cn.bin.busic.data.lyrics.LyricsParser
import cn.bin.busic.data.netease.NeteaseLyricRawResult
import cn.bin.busic.model.LyricLine
import cn.bin.busic.model.LyricSourceType
import cn.bin.busic.ui.screens.findActiveLineIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

class LyricsParserTest {

    @Test
    fun parseNeteaseYrcWithCreditsTranslationAndRomaji() {
        val raw = NeteaseLyricRawResult(
            songId = 1409311773L,
            yrc = """
                {"t":0,"c":[{"tx":"作词: "},{"tx":"Ayase"}]}
                [4200,5000](4200,700,0)沈む(4900,850,0)ように(5850,900,0)溶けて
                [9400,4800](9400,850,0)二人(10250,700,0)だけの(11000,750,0)空が
            """.trimIndent(),
            ytlrc = """
                [00:04.25]仿佛沉沦般 仿佛融化般
                [00:09.30]只属于两人的天空
            """.trimIndent(),
            yromalrc = """
                [00:04.20]shizumu you ni tokete
                [00:09.40]futari dake no sora ga
            """.trimIndent()
        )

        val parsed = LyricsParser.parseNetease("ncm_1409311773", raw)

        assertEquals(LyricSourceType.NETEASE_YRC, parsed.sourceType)
        assertTrue(parsed.isSynced)
        assertFalse(parsed.isPureMusic)
        assertTrue(parsed.hasWordTiming)
        assertTrue(parsed.hasTranslation)
        assertTrue(parsed.hasRomaji)
        assertEquals(listOf("作词: Ayase"), parsed.credits)
        assertEquals(2, parsed.lines.size)

        val first = parsed.lines[0]
        assertEquals(4200L, first.startMs)
        assertEquals(9200L, first.endMs)
        assertEquals("沈むように溶けて", first.text)
        assertEquals("仿佛沉沦般 仿佛融化般", first.translation)
        assertEquals("shizumu you ni tokete", first.romaji)
        assertEquals(3, first.words.size)
        assertEquals("沈む", first.words[0].text)
        assertEquals(700L, first.words[0].durationMs)
    }

    @Test
    fun parseLrcMultiTimestampOffsetAndInterludeEndMarker() {
        val lrc = """
            [ti:晴天]
            [offset:+500]
            [00:05.00][01:00.00]故事的小黄花
            [00:10.00]
            [00:20.00]吹着前奏望着天空
        """.trimIndent()

        val parsed = LyricsParser.parseLocalLrc("local_1", lrc)
        assertTrue(parsed.isSynced)
        assertEquals(3, parsed.lines.size)

        assertEquals(5500L, parsed.lines[0].startMs)
        // Explicit empty marker at 00:10.00 + 500ms = 10500ms marks end of vocal before interlude
        assertEquals(10500L, parsed.lines[0].endMs)
        assertEquals("故事的小黄花", parsed.lines[0].text)

        assertEquals(20500L, parsed.lines[1].startMs)
        assertEquals("吹着前奏望着天空", parsed.lines[1].text)

        assertEquals(60500L, parsed.lines[2].startMs)
        assertEquals("故事的小黄花", parsed.lines[2].text)
    }

    @Test
    fun parseLocalBilingualSameTimestampLrcAndGbkCharset() {
        val rawText = """
            [00:12.00]Hello world
            [00:12.00]你好世界
        """.trimIndent()
        val gbkBytes = rawText.toByteArray(Charset.forName("GB18030"))

        val parsed = LyricsParser.parseLocalLrcBytes("local_gbk", gbkBytes)
        assertTrue(parsed.isSynced)
        assertTrue(parsed.hasTranslation)
        assertEquals(1, parsed.lines.size)
        assertEquals("Hello world", parsed.lines[0].text)
        assertEquals("你好世界", parsed.lines[0].translation)
    }

    @Test
    fun detectPureMusicAndUnsyncedPlainText() {
        val pureFlag = LyricsParser.parseNetease(
            "ncm_1",
            NeteaseLyricRawResult(songId = 1L, isPureMusic = true)
        )
        assertTrue(pureFlag.isPureMusic)

        val pureHint = LyricsParser.parseLocalLrc("local_pure", "[00:00.00]纯音乐，请欣赏")
        assertTrue(pureHint.isPureMusic)

        val plain = LyricsParser.parseLocalLrc("local_plain", "第一句歌词\n第二句歌词")
        assertFalse(plain.isSynced)
        assertFalse(plain.isPureMusic)
        assertEquals(2, plain.lines.size)
        assertEquals("第二句歌词", plain.lines[1].text)
    }

    @Test
    fun findActiveLineIndexBinarySearchMatchesBoundaries() {
        val lines = listOf(
            LyricLine(startMs = 4000L, endMs = 8000L, text = "A"),
            LyricLine(startMs = 8000L, endMs = 12000L, text = "B"),
            LyricLine(startMs = 15000L, endMs = 20000L, text = "C")
        )
        assertEquals(-1, findActiveLineIndex(lines, 0L))
        assertEquals(-1, findActiveLineIndex(lines, 3999L))
        assertEquals(0, findActiveLineIndex(lines, 4000L))
        assertEquals(0, findActiveLineIndex(lines, 7999L))
        assertEquals(1, findActiveLineIndex(lines, 8000L))
        assertEquals(1, findActiveLineIndex(lines, 14999L))
        assertEquals(2, findActiveLineIndex(lines, 15000L))
        assertEquals(2, findActiveLineIndex(lines, 99999L))
    }
}
