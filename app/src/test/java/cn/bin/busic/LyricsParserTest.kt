package cn.bin.busic

import cn.bin.busic.data.lyrics.LocalSidecarLyricsResolver
import cn.bin.busic.data.lyrics.LyricFormatHint
import cn.bin.busic.data.lyrics.LyricsParser
import cn.bin.busic.data.netease.NeteaseLyricRawResult
import cn.bin.busic.model.LyricLine
import cn.bin.busic.model.LyricSourceType
import cn.bin.busic.ui.screens.findActiveLineIndex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.charset.Charset
import java.nio.file.Files
import java.util.Base64
import java.util.zip.Deflater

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
        assertEquals("网易云", parsed.displaySourceBadge)
        assertFalse(parsed.displaySourceBadge.contains("逐字"))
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
    fun parseLocalYrcWithParenthesesOffsetAndInlineTranslation() {
        val yrc = """
            {"t":0,"c":[{"tx":"作曲: "},{"tx":"Tester"}]}
            [offset:+200]
            [1000,3000](1000,600,0)Hello (yeah)(1600,100,0) (1700,800,0)world
            [00:01.20]你好（耶）世界
        """.trimIndent()

        val parsed = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_yrc",
            bytes = yrc.toByteArray(Charsets.UTF_8),
            fileExtension = "yrc",
            sourceType = LyricSourceType.LOCAL_SIDECAR
        )

        assertEquals(LyricSourceType.LOCAL_SIDECAR, parsed.sourceType)
        assertEquals("YRC", parsed.formatLabel)
        assertEquals("本地 YRC", parsed.displaySourceBadge)
        assertTrue(parsed.hasWordTiming)
        assertTrue(parsed.hasTranslation)
        assertEquals(listOf("作曲: Tester"), parsed.credits)
        assertEquals(1, parsed.lines.size)

        val line = parsed.lines[0]
        assertEquals(1200L, line.startMs)
        assertEquals(4200L, line.endMs)
        assertEquals("Hello (yeah) world", line.text)
        assertEquals("你好（耶）世界", line.translation)
        assertEquals(2, line.words.size)
        assertEquals("Hello (yeah) ", line.words[0].text)
        assertEquals(1200L, line.words[0].startMs)
        assertEquals(600L, line.words[0].durationMs)
        assertEquals("world", line.words[1].text)
        assertEquals(1900L, line.words[1].startMs)
    }

    @Test
    fun parseLocalYrcNeteaseJsonExport() {
        val jsonYrc = """
            {
              "yrc": { "lyric": "[2000,3000](2000,500,0)星(2500,500,0)空" },
              "ytlrc": { "lyric": "[00:02.00]Starry Sky" },
              "yromalrc": { "lyric": "[00:02.00]xing kong" }
            }
        """.trimIndent()

        val parsed = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_yrc_json",
            bytes = jsonYrc.toByteArray(Charsets.UTF_8),
            fileExtension = "yrc"
        )

        assertTrue(parsed.hasWordTiming)
        assertTrue(parsed.hasTranslation)
        assertTrue(parsed.hasRomaji)
        assertEquals("本地 YRC", parsed.displaySourceBadge)
        assertEquals("星空", parsed.lines[0].text)
        assertEquals("Starry Sky", parsed.lines[0].translation)
        assertEquals("xing kong", parsed.lines[0].romaji)
        assertEquals(2, parsed.lines[0].words.size)
    }

    @Test
    fun parseLocalTtmlWithWordsDuetBackgroundAndItunesMetadata() {
        val ttml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <tt xmlns="http://www.w3.org/ns/ttml"
                xmlns:ttm="http://www.w3.org/ns/ttml#metadata"
                xmlns:itunes="http://music.apple.com/lyric-ttml-internal"
                itunes:timing="Word">
              <head>
                <metadata>
                  <ttm:agent type="person" xml:id="v1"/>
                  <ttm:agent type="person" xml:id="v2"/>
                  <iTunesMetadata xmlns="http://music.apple.com/lyric-ttml-internal">
                    <songwriters>
                      <songwriter>Ayase</songwriter>
                    </songwriters>
                    <translations>
                      <translation type="subtitle" xml:lang="en">
                        <text for="L1">English fallback</text>
                      </translation>
                      <translation type="subtitle" xml:lang="zh-Hans">
                        <text for="L1">你好世界</text>
                      </translation>
                    </translations>
                    <transliterations>
                      <transliteration xml:lang="ja-Latn">
                        <text for="L1">he-llo wo-rld</text>
                      </transliteration>
                    </transliterations>
                  </iTunesMetadata>
                </metadata>
              </head>
              <body>
                <div begin="00:01.000" end="00:15.000">
                  <p begin="00:01.000" end="00:05.000" ttm:agent="v1" itunes:key="L1"><span begin="00:01.000" end="00:01.600">Hello</span> <span begin="00:01.700" end="00:02.500">world</span><span ttm:role="x-bg" begin="00:02.600" end="00:04.800">(<span begin="00:02.600" end="00:03.400">oh</span> <span begin="00:03.500" end="00:04.500">yeah</span>)<span ttm:role="x-translation">哦耶</span></span></p>
                  <p begin="00:06.500" end="00:10.000" ttm:agent="v2" itunes:key="L2">
                    <span begin="6.5s" end="7.2s">夜</span>
                    <span begin="7200ms" end="8500ms">に駆ける</span>
                    <span ttm:role="x-translation" xml:lang="zh-CN">奔向夜晚</span>
                    <span ttm:role="x-roman">yoru ni kakeru</span>
                  </p>
                </div>
              </body>
            </tt>
        """.trimIndent()

        val parsed = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_ttml",
            bytes = ttml.toByteArray(Charsets.UTF_8),
            fileExtension = "ttml"
        )

        assertEquals("TTML", parsed.formatLabel)
        assertEquals("本地 TTML", parsed.displaySourceBadge)
        assertTrue(parsed.isSynced)
        assertTrue(parsed.hasWordTiming)
        assertTrue(parsed.hasTranslation)
        assertTrue(parsed.hasRomaji)
        // No Android Context in JVM tests, so AppStrings resolves to the English fallback
        assertEquals(listOf("Songwriters: Ayase"), parsed.credits)
        assertEquals(2, parsed.lines.size)

        val l1 = parsed.lines[0]
        assertEquals(1000L, l1.startMs)
        assertEquals(5000L, l1.endMs)
        assertFalse(l1.isDuet)
        assertEquals("Hello world", l1.text)
        assertEquals("你好世界", l1.translation)
        assertEquals("he-llo wo-rld", l1.romaji)
        assertEquals(2, l1.words.size)
        assertEquals("Hello ", l1.words[0].text)
        assertEquals(600L, l1.words[0].durationMs)
        assertEquals("world", l1.words[1].text)
        assertEquals(1700L, l1.words[1].startMs)

        val bg = l1.backgroundLine
        assertNotNull(bg)
        assertTrue(bg!!.isBackground)
        assertEquals("(oh yeah)", bg.text)
        assertEquals("哦耶", bg.translation)
        assertEquals(2, bg.words.size)
        assertEquals("(oh ", bg.words[0].text)
        assertEquals("yeah)", bg.words[1].text)

        val l2 = parsed.lines[1]
        assertTrue(l2.isDuet)
        assertEquals(6500L, l2.startMs)
        assertEquals(10000L, l2.endMs)
        assertEquals("夜に駆ける", l2.text)
        assertEquals("奔向夜晚", l2.translation)
        assertEquals("yoru ni kakeru", l2.romaji)
        assertEquals(2, l2.words.size)
        assertEquals(700L, l2.words[0].durationMs)
        assertEquals(7200L, l2.words[1].startMs)
        assertEquals(1300L, l2.words[1].durationMs)
    }

    @Test
    fun parseLocalQrcXmlPlainAndZlib() {
        val qrcXml = """
            <?xml version="1.0" encoding="utf-8"?>
            <QrcInfos>
              <QrcHeadInfo SaveTime="146" Version="100"/>
              <LyricInfo LyricCount="1">
                <Lyric_1 LyricType="1" LyricContent="[ti:晴天]&#10;[offset:+100]&#10;[4000,2500]故(4000,400)事(4400,400)的(4800,300)&quot;小&quot;(5100,500)黄花(5600,900)&#10;[7000,2000]普通逐行歌词"/>
              </LyricInfo>
            </QrcInfos>
        """.trimIndent()

        val parsedXml = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_qrc_xml",
            bytes = qrcXml.toByteArray(Charsets.UTF_8),
            fileExtension = "qrc"
        )

        assertEquals("QRC", parsedXml.formatLabel)
        assertEquals("本地 QRC", parsedXml.displaySourceBadge)
        assertTrue(parsedXml.hasWordTiming)
        assertEquals(2, parsedXml.lines.size)

        val first = parsedXml.lines[0]
        assertEquals(4100L, first.startMs)
        assertEquals(6600L, first.endMs)
        assertEquals("故事的\"小\"黄花", first.text)
        assertEquals(5, first.words.size)
        assertEquals("故", first.words[0].text)
        assertEquals(4100L, first.words[0].startMs)
        assertEquals(400L, first.words[0].durationMs)
        assertEquals("\"小\"", first.words[3].text)

        assertEquals("普通逐行歌词", parsedXml.lines[1].text)
        assertTrue(parsedXml.lines[1].words.isEmpty())

        // Also test zlib-compressed QRC binary stream
        val compressed = deflateZlib(qrcXml.toByteArray(Charsets.UTF_8))
        val parsedZlib = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_qrc_zlib",
            bytes = compressed,
            fileExtension = "qrc"
        )
        assertEquals(2, parsedZlib.lines.size)
        assertEquals("故事的\"小\"黄花", parsedZlib.lines[0].text)
    }

    @Test
    fun parseLocalKrcBinaryEncryptedAndPlainWithLanguage() {
        val langJson = """
            {
              "content": [
                {
                  "type": 1,
                  "lyricContent": [
                    ["沉沦般融化"],
                    ["只属于两人的天空"]
                  ]
                },
                {
                  "type": 0,
                  "lyricContent": [
                    ["shi", "zu", "mu"],
                    ["fu ", "ta ", "ri"]
                  ]
                }
              ],
              "version": 1
            }
        """.trimIndent()
        val langB64 = Base64.getEncoder().encodeToString(langJson.toByteArray(Charsets.UTF_8))

        val plainKrc = """
            [ti:夜に駆ける]
            [offset:+100]
            [language:$langB64]
            [4000,3000]<0,500,0>沈<500,600,0>む<1100,900,0>ように
            [8000,2500]<0,400,0>二<400,600,0>人<1000,800,0>だけの
        """.trimIndent()

        // Encrypt into genuine Kugou `krc1` binary format (zlib + 16-byte XOR + magic)
        val encryptedBytes = encodeKrc1Binary(plainKrc.toByteArray(Charsets.UTF_8))

        val parsed = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_krc",
            bytes = encryptedBytes,
            fileExtension = "krc"
        )

        assertEquals("KRC", parsed.formatLabel)
        assertEquals("本地 KRC", parsed.displaySourceBadge)
        assertTrue(parsed.isSynced)
        assertTrue(parsed.hasWordTiming)
        assertTrue(parsed.hasTranslation)
        assertTrue(parsed.hasRomaji)
        assertEquals(2, parsed.lines.size)

        val l1 = parsed.lines[0]
        assertEquals(4100L, l1.startMs)
        assertEquals(7100L, l1.endMs)
        assertEquals("沈むように", l1.text)
        assertEquals("沉沦般融化", l1.translation)
        assertEquals("shi zu mu", l1.romaji)
        assertEquals(3, l1.words.size)
        // Relative KRC offsets + lineStart(4000) + offset(+100)
        assertEquals(4100L, l1.words[0].startMs)
        assertEquals(500L, l1.words[0].durationMs)
        assertEquals(4600L, l1.words[1].startMs)
        assertEquals(600L, l1.words[1].durationMs)
        assertEquals(5200L, l1.words[2].startMs)
        assertEquals(900L, l1.words[2].durationMs)

        val l2 = parsed.lines[1]
        assertEquals("二人だけの", l2.text)
        assertEquals("只属于两人的天空", l2.translation)
        assertEquals("fu ta ri", l2.romaji)
    }

    @Test
    fun parseLocalEslrcAngleAndInlineBracketWithBilingual() {
        val eslrc = """
            [offset:0]
            [00:12.00]<00:12.00>这<00:12.35>是<00:12.70>逐<00:13.05>字<00:13.60>
            [00:12.00]This is word by word
            [00:15.00]Hello <00:15.40>world
            [00:20.00]天[00:20.30]青[00:20.60]色[00:21.10]
        """.trimIndent()

        val parsed = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_eslrc",
            bytes = eslrc.toByteArray(Charsets.UTF_8),
            fileExtension = "eslrc"
        )

        assertEquals("ESLRC", parsed.formatLabel)
        assertEquals("本地 ESLRC", parsed.displaySourceBadge)
        assertTrue(parsed.isSynced)
        assertTrue(parsed.hasWordTiming)
        assertTrue(parsed.hasTranslation)
        assertEquals(3, parsed.lines.size)

        val l1 = parsed.lines[0]
        assertEquals(12_000L, l1.startMs)
        assertEquals(13_600L, l1.endMs)
        assertEquals("这是逐字", l1.text)
        assertEquals("This is word by word", l1.translation)
        assertEquals(4, l1.words.size)
        assertEquals(350L, l1.words[0].durationMs)
        assertEquals(550L, l1.words[3].durationMs)

        val l2 = parsed.lines[1]
        assertEquals("Hello world", l2.text)
        assertEquals(2, l2.words.size)
        assertEquals("Hello ", l2.words[0].text)
        assertEquals(15_000L, l2.words[0].startMs)
        assertEquals(400L, l2.words[0].durationMs)
        assertEquals("world", l2.words[1].text)
        assertEquals(15_400L, l2.words[1].startMs)
        assertTrue(l2.words[1].durationMs >= 180L)

        val l3 = parsed.lines[2]
        assertEquals("天青色", l3.text)
        assertEquals(20_000L, l3.startMs)
        assertEquals(21_100L, l3.endMs)
        assertEquals(3, l3.words.size)
        assertEquals("天", l3.words[0].text)
        assertEquals(300L, l3.words[0].durationMs)
        assertEquals("色", l3.words[2].text)
        assertEquals(500L, l3.words[2].durationMs)
    }

    @Test
    fun parseLocalLysSyllablesDuetAndBackground() {
        val lys = """
            [ti:Test Song]
            [4]Hello (1000,400)(yeah)(1400,600)
            [7](echo)(1500,700)
            [5]Duet (4000,500)line(4500,600)
            [6](standalone bg)(8000,900)
            [00:01.00]你好（耶）
            [00:04.00]对唱句
        """.trimIndent()

        val parsed = LyricsParser.parseLocalLyricsBytes(
            trackId = "local_lys",
            bytes = lys.toByteArray(Charsets.UTF_8),
            fileExtension = "lys"
        )

        assertEquals("LYS", parsed.formatLabel)
        assertEquals("本地 LYS", parsed.displaySourceBadge)
        assertTrue(parsed.hasWordTiming)
        assertTrue(parsed.hasTranslation)
        // Overlapping [7] background line attaches to line 0, leaving 3 top-level lines
        assertEquals(3, parsed.lines.size)

        val l0 = parsed.lines[0]
        assertFalse(l0.isDuet)
        assertFalse(l0.isBackground)
        assertEquals("Hello (yeah)", l0.text)
        assertEquals("你好（耶）", l0.translation)
        assertEquals(2, l0.words.size)
        val l0Bg = requireNotNull(l0.backgroundLine)
        assertTrue(l0Bg.isBackground)
        assertEquals("(echo)", l0Bg.text)

        val l1 = parsed.lines[1]
        assertTrue(l1.isDuet)
        assertEquals("Duet line", l1.text)
        assertEquals("对唱句", l1.translation)

        val l2 = parsed.lines[2]
        assertTrue(l2.isBackground)
        assertEquals("(standalone bg)", l2.text)
    }

    @Test
    fun autoDetectWordByWordFormatsInEmbeddedTagsAndLrcExtension() {
        val embeddedYrc = "[1000,2000](1000,500,0)内(1500,500,0)嵌"
        val parsedEmbedded = LyricsParser.parseLocalLyrics(
            trackId = "emb_1",
            rawText = embeddedYrc,
            formatHint = LyricFormatHint.AUTO,
            sourceType = LyricSourceType.LOCAL_EMBEDDED
        )
        assertTrue(parsedEmbedded.hasWordTiming)
        assertEquals("YRC", parsedEmbedded.formatLabel)
        assertEquals("内嵌 YRC", parsedEmbedded.displaySourceBadge)
        assertEquals("内嵌", parsedEmbedded.lines[0].text)

        val enhancedInLrc = "[00:01.00]<00:01.00>歌<00:01.50>词<00:02.00>"
        val parsedLrc = LyricsParser.parseLocalLrc("lrc_word", enhancedInLrc)
        assertTrue(parsedLrc.hasWordTiming)
        assertEquals("本地 LRC", parsedLrc.displaySourceBadge)
        assertEquals(2, parsedLrc.lines[0].words.size)
    }

    @Test
    fun localSidecarResolverPrefersTrueWordTimedFileOverLineOnlyHigherExtension() {
        val tempDir = Files.createTempDirectory("busic_word_priority_test").toFile()
        try {
            val audioFile = File(tempDir, "Priority Song.flac").apply { writeText("stub") }
            // `.ttml` has higher extension priority, but here it only has line-level timing (no word spans) + translation
            File(tempDir, "Priority Song.ttml").writeText(
                """
                <tt xmlns="http://www.w3.org/ns/ttml" xmlns:ttm="http://www.w3.org/ns/ttml#metadata">
                  <body><div>
                    <p begin="00:04.200" end="00:07.200">沈むように溶けて<span ttm:role="x-translation">仿佛沉沦般融化</span></p>
                  </div></body>
                </tt>
                """.trimIndent(),
                Charsets.UTF_8
            )
            // `.yrc` has genuine word-by-word timing
            File(tempDir, "Priority Song.yrc").writeText(
                "[4200,3000](4200,700,0)沈む(4900,800,0)ように(5700,900,0)溶けて",
                Charsets.UTF_8
            )

            val resolved = LocalSidecarLyricsResolver.resolveForAudioFile("local_prio", audioFile)
            assertNotNull(resolved)
            assertEquals("YRC", resolved!!.formatLabel)
            assertEquals("本地 YRC", resolved.displaySourceBadge)
            assertTrue(resolved.hasWordTiming)
            assertTrue(resolved.hasTranslation)
            assertEquals("仿佛沉沦般融化", resolved.lines[0].translation)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun localSidecarResolverPrefersWordFormatsAndMergesCompanionTracks() {
        val tempDir = Files.createTempDirectory("busic_lyrics_test").toFile()
        try {
            val audioFile = File(tempDir, "Demo Track.flac").apply { writeText("stub") }
            // Bilingual `.lrc`
            File(tempDir, "Demo Track.lrc").writeText(
                """
                [00:04.20]沈むように溶けて
                [00:04.20]仿佛沉沦般融化
                """.trimIndent(),
                Charsets.UTF_8
            )
            // Higher-priority `.yrc` (original only)
            File(tempDir, "Demo Track.yrc").writeText(
                "[4200,3000](4200,700,0)沈む(4900,800,0)ように(5700,900,0)溶けて",
                Charsets.UTF_8
            )

            val sigBefore = LocalSidecarLyricsResolver.computeSidecarSignature(audioFile)
            val resolvedYrc = LocalSidecarLyricsResolver.resolveForAudioFile("local_demo", audioFile)
            assertNotNull(resolvedYrc)
            assertEquals("YRC", resolvedYrc!!.formatLabel)
            assertTrue(resolvedYrc.hasWordTiming)
            assertTrue(resolvedYrc.hasTranslation)
            assertEquals("沈むように溶けて", resolvedYrc.lines[0].text)
            assertEquals("仿佛沉沦般融化", resolvedYrc.lines[0].translation)

            // Add companion romaji file
            File(tempDir, "Demo Track.yromalrc").writeText(
                "[00:04.20]shizumu you ni tokete",
                Charsets.UTF_8
            )
            val resolvedWithRoma = LocalSidecarLyricsResolver.resolveForAudioFile("local_demo", audioFile)
            assertTrue(resolvedWithRoma!!.hasRomaji)
            assertEquals("shizumu you ni tokete", resolvedWithRoma.lines[0].romaji)

            // Add higher-priority `.ttml` and verify signature changes & `.ttml` wins
            File(tempDir, "Demo Track.ttml").writeText(
                """
                <tt xmlns="http://www.w3.org/ns/ttml">
                  <body><div><p begin="00:04.200" end="00:07.200"><span begin="00:04.200" end="00:04.900">沈む</span></p></div></body>
                </tt>
                """.trimIndent(),
                Charsets.UTF_8
            )
            val sigAfter = LocalSidecarLyricsResolver.computeSidecarSignature(audioFile)
            assertTrue(sigBefore != sigAfter)
            val resolvedTtml = LocalSidecarLyricsResolver.resolveForAudioFile("local_demo", audioFile)
            assertEquals("TTML", resolvedTtml!!.formatLabel)
            assertTrue(resolvedTtml.hasWordTiming)
            assertTrue(resolvedTtml.hasTranslation)
            assertTrue(resolvedTtml.hasRomaji)
        } finally {
            tempDir.deleteRecursively()
        }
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
        assertFalse(parsed.hasWordTiming)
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

    private fun deflateZlib(input: ByteArray): ByteArray {
        val deflater = Deflater()
        deflater.setInput(input)
        deflater.finish()
        val out = ByteArrayOutputStream()
        val buf = ByteArray(4096)
        while (!deflater.finished()) {
            val n = deflater.deflate(buf)
            if (n > 0) out.write(buf, 0, n)
        }
        deflater.end()
        return out.toByteArray()
    }

    private fun encodeKrc1Binary(utf8Plain: ByteArray): ByteArray {
        val key = byteArrayOf(
            0x40, 0x47, 0x61, 0x77,
            0x5E, 0x32, 0x74, 0x47,
            0x51, 0x36, 0x31, 0x2D,
            0xCE.toByte(), 0xD2.toByte(), 0x6E, 0x69
        )
        val compressed = deflateZlib(utf8Plain)
        val out = ByteArray(4 + compressed.size)
        out[0] = 'k'.code.toByte()
        out[1] = 'r'.code.toByte()
        out[2] = 'c'.code.toByte()
        out[3] = '1'.code.toByte()
        for (i in compressed.indices) {
            out[4 + i] = (compressed[i].toInt() xor key[i % key.size].toInt()).toByte()
        }
        return out
    }
}
