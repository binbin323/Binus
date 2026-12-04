package cn.bin.busic

import cn.bin.busic.data.lyrics.LyricsParser
import cn.bin.busic.data.qqmusic.QqMusicLyric
import cn.bin.busic.data.qqmusic.QrcDecoder
import cn.bin.busic.model.LyricSourceType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QqMusicLyricsTest {
    @Test
    fun cloudQrcXmlPreservesLiteralLineBreaksInLyricContent() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <QrcInfos>
              <LyricInfo LyricCount="1">
                <Lyric_1 LyricType="1" LyricContent="[ti:Sample]
            [offset:0]
            [1000,900]A &amp; (1000,300)B(1300,600)
            [3000,600]Go(3000,600)"/>
              </LyricInfo>
            </QrcInfos>
        """.trimIndent().replace("[offset:0]\n", "[offset:0]\r\n")

        val lyrics = LyricsParser.parseQqMusic("qq_sample", 42, QqMusicLyric(xml, "", ""))

        assertEquals("QRC", lyrics.formatLabel)
        assertTrue(lyrics.hasWordTiming)
        assertEquals(listOf(1000L, 3000L), lyrics.lines.map { it.startMs })
        assertEquals("A & B", lyrics.lines.first().text)
        assertEquals(listOf(1000L, 1300L), lyrics.lines.first().words.map { it.startMs })
    }

    @Test
    fun encryptedCloudQrcRetainsWordTimingAndMergesTranslation() {
        val ciphertext = "d6a2be95d6447372846d5b9db9f7e78fb2c64c07079b6fa634ba44bfbfa0f5ebf8e00a48ee265cd5"
        val qrc = QrcDecoder.decode(ciphertext)
        assertEquals("[1000,900]He(1000,300)llo(1300,600)", qrc)

        val result = LyricsParser.parseQqMusic("local_track", 42, QqMusicLyric(qrc, "[00:01.00]你好", ""))
        val line = result.lines.single()
        assertEquals(LyricSourceType.QQ_MUSIC, result.sourceType)
        assertEquals("QRC", result.formatLabel)
        assertEquals(42L, result.matchedSongId)
        assertEquals("Hello", line.text)
        assertEquals("你好", line.translation)
        assertEquals(listOf(1000L, 1300L), line.words.map { it.startMs })
    }
}
