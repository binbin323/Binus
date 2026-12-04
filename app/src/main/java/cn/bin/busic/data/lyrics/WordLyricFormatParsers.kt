package cn.bin.busic.data.lyrics

import cn.bin.busic.R
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.model.LyricLine
import cn.bin.busic.model.LyricSourceType
import cn.bin.busic.model.LyricWord
import cn.bin.busic.model.ParsedLyrics
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Inflater
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Dedicated parsers for rich word-by-word lyric formats:
 * - `.ttml` (Apple Music / AMLL Timed Text Markup Language)
 * - `.qrc` (QQ Music XML or plain syllable lyrics, plus zlib-compressed stream)
 * - `.krc` (Kugou encrypted `krc1` binary XOR+zlib and plain text, with `[language:...]` translation/romaji)
 * - `.lys` (Lyricify Syllable format with vocal/duet/background properties)
 */
internal object WordLyricFormatParsers {

    private const val MAX_INFLATED_BYTES = 4 * 1024 * 1024

    // Standard Kugou KRC1 16-byte XOR key: "@Gaw^2tGQ61-ÎÒni"
    private val KRC_XOR_KEY = byteArrayOf(
        0x40, 0x47, 0x61, 0x77,
        0x5E, 0x32, 0x74, 0x47,
        0x51, 0x36, 0x31, 0x2D,
        0xCE.toByte(), 0xD2.toByte(), 0x6E, 0x69
    )

    private val LINE_MS_REGEX = Regex("""^\[(-?\d+),(-?\d+)](.*)$""")
    private val KRC_WORD_TAG_REGEX = Regex("""<(-?\d+),(-?\d+)(?:,-?\d+)?>""")
    private val KRC_LANGUAGE_TAG_REGEX = Regex("""^\[language:([^]]+)]$""", RegexOption.IGNORE_CASE)
    private val POSTFIX_WORD_TAG_REGEX = Regex("""\((-?\d+),(-?\d+)(?:,-?\d+)?\)""")
    private val LYS_PROP_LINE_REGEX = Regex("""^\[(\d+)](.*)$""")
    private val QRC_LYRIC_CONTENT_ATTR_REGEX = Regex("""(\bLyricContent\s*=\s*)(["'])(.*?)\2""", RegexOption.DOT_MATCHES_ALL)

    private val TTML_HMS_REGEX = Regex("""^(\d+):(\d{1,2}):(\d{1,2})(?:[.,](\d+))?$""")
    private val TTML_MS_REGEX = Regex("""^(\d+):(\d{1,2})(?:[.,](\d+))?$""")
    private val TTML_OFFSET_REGEX = Regex("""^(\d+(?:[.,]\d+)?)(ms|s|m|h)?$""", RegexOption.IGNORE_CASE)
    private val LATIN_ROMAJI_TOKEN_REGEX = Regex("""^[A-Za-z0-9'\-.,!?]+$""")

    fun isKrcBinary(bytes: ByteArray): Boolean {
        return bytes.size >= 8 &&
            bytes[0] == 'k'.code.toByte() &&
            bytes[1] == 'r'.code.toByte() &&
            bytes[2] == 'c'.code.toByte() &&
            bytes[3] == '1'.code.toByte()
    }

    fun decodeKrcBytes(bytes: ByteArray): String? {
        if (!isKrcBinary(bytes)) return null
        val xored = ByteArray(bytes.size - 4)
        for (i in xored.indices) {
            xored[i] = (bytes[i + 4].toInt() xor KRC_XOR_KEY[i % KRC_XOR_KEY.size].toInt()).toByte()
        }
        val inflated = inflateZlib(xored) ?: return null
        return LyricsParser.decodeSmartCharset(inflated)
    }

    fun tryInflateZlibBytes(bytes: ByteArray): String? {
        if (bytes.size < 6) return null
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        if ((b0 and 0x0F) != 8 || ((b0 shl 8) or b1) % 31 != 0) return null
        val inflated = inflateZlib(bytes) ?: return null
        return LyricsParser.decodeSmartCharset(inflated)
    }

    private fun inflateZlib(input: ByteArray): ByteArray? {
        val inflater = Inflater()
        return runCatching {
            inflater.setInput(input)
            val out = ByteArrayOutputStream()
            val buf = ByteArray(8192)
            var total = 0
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    total += count
                    if (total > MAX_INFLATED_BYTES) return null
                    out.write(buf, 0, count)
                }
            }
            out.toByteArray().takeIf { it.isNotEmpty() }
        }.getOrNull().also {
            inflater.end()
        }
    }

    // ===== KRC (Kugou) =====

    fun parseKrc(
        trackId: String,
        krcText: String,
        sourceType: LyricSourceType
    ): ParsedLyrics {
        val globalOffsetMs = LyricsParser.extractOffsetMs(krcText)
        var translationsByLine: List<String?> = emptyList()
        var romajisByLine: List<String?> = emptyList()

        val rawLines = mutableListOf<LyricLine>()
        val extraLrcLines = StringBuilder()

        for (rawLine in krcText.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val langMatch = KRC_LANGUAGE_TAG_REGEX.matchEntire(trimmed)
            if (langMatch != null) {
                val decoded = decodeKrcLanguagePayload(langMatch.groupValues[1].trim())
                if (decoded.first.isNotEmpty()) translationsByLine = decoded.first
                if (decoded.second.isNotEmpty()) romajisByLine = decoded.second
                continue
            }

            val lineMatch = LINE_MS_REGEX.matchEntire(trimmed)
            if (lineMatch != null) {
                val rawStart = lineMatch.groupValues[1].toLongOrNull() ?: continue
                val lineDur = lineMatch.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val lineStart = (rawStart + globalOffsetMs).coerceAtLeast(0L)
                val body = lineMatch.groupValues[3]

                val wordMatches = KRC_WORD_TAG_REGEX.findAll(body).toList()
                val parsedWords = if (wordMatches.isNotEmpty()) {
                    buildList(wordMatches.size) {
                        for (idx in wordMatches.indices) {
                            val wm = wordMatches[idx]
                            val wOffset = wm.groupValues[1].toLongOrNull() ?: 0L
                            val wDur = wm.groupValues[2].toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                            val textStart = wm.range.last + 1
                            val textEnd = if (idx + 1 < wordMatches.size) wordMatches[idx + 1].range.first else body.length
                            val wText = body.substring(textStart, textEnd)
                            if (wText.isNotEmpty()) {
                                add(
                                    LyricWord(
                                        startMs = (lineStart + wOffset).coerceAtLeast(0L),
                                        durationMs = wDur,
                                        text = wText
                                    )
                                )
                            }
                        }
                    }
                } else {
                    emptyList()
                }

                val words = LyricsParser.normalizeWords(parsedWords)
                val text = if (words.isNotEmpty()) {
                    words.joinToString("") { it.text }.trim()
                } else {
                    body.trim()
                }

                // Keep positional alignment for KRC `[language:...]` array indexing before filtering empties
                val endMs = if (lineDur > 0L) {
                    lineStart + lineDur
                } else {
                    words.lastOrNull()?.let { it.startMs + it.durationMs } ?: (lineStart + 4000L)
                }.coerceAtLeast(lineStart + 200L)

                rawLines += LyricLine(
                    startMs = lineStart,
                    endMs = endMs,
                    text = text,
                    words = words
                )
            } else if (LyricsParser.looksLikeLrcTimedLine(trimmed)) {
                extraLrcLines.appendLine(trimmed)
            }
        }

        if (rawLines.isEmpty()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType, formatLabel = "KRC")
        }

        // Bind `[language:...]` translations & romaji strictly by raw line index before stripping blanks/credits
        val boundLines = rawLines.mapIndexedNotNull { idx, line ->
            if (line.text.isBlank()) return@mapIndexedNotNull null
            val tr = translationsByLine.getOrNull(idx)?.takeIf { it.isNotBlank() && it != line.text }
            val ro = romajisByLine.getOrNull(idx)?.takeIf { it.isNotBlank() && it != line.text }
            line.copy(translation = tr, romaji = ro)
        }

        return finalizeWordParsedLines(
            trackId = trackId,
            lines = boundLines,
            initialCredits = emptyList(),
            extraLrcText = extraLrcLines.toString(),
            sourceType = sourceType,
            formatLabel = "KRC"
        )
    }

    private fun decodeKrcLanguagePayload(base64Payload: String): Pair<List<String?>, List<String?>> {
        val jsonText = runCatching {
            val decoded = Base64.getMimeDecoder().decode(base64Payload)
            LyricsParser.decodeSmartCharset(decoded)
        }.getOrNull() ?: return emptyList<String?>() to emptyList()

        val root = MiniJsonParser.parse(jsonText) as? Map<*, *> ?: return emptyList<String?>() to emptyList()
        val contentArr = root["content"] as? List<*> ?: return emptyList<String?>() to emptyList()

        var translations: List<String?> = emptyList()
        var romajis: List<String?> = emptyList()

        for (item in contentArr) {
            val obj = item as? Map<*, *> ?: continue
            val type = (obj["type"] as? Number)?.toInt() ?: continue
            val lyricContent = obj["lyricContent"] as? List<*> ?: continue
            val extractedLines = lyricContent.map { row ->
                val parts = (row as? List<*>)?.mapNotNull { it?.toString() }.orEmpty()
                joinKrcLanguageRow(parts, isRomaji = type == 0)
            }
            when (type) {
                1 -> if (translations.isEmpty()) translations = extractedLines
                0 -> if (romajis.isEmpty()) romajis = extractedLines
            }
        }
        return translations to romajis
    }

    private fun joinKrcLanguageRow(parts: List<String>, isRomaji: Boolean): String? {
        if (parts.isEmpty()) return null
        if (!isRomaji) {
            return parts.joinToString("").trim().takeIf { it.isNotEmpty() }
        }
        val nonEmpty = parts.filter { it.isNotEmpty() }
        if (nonEmpty.isEmpty()) return null
        val alreadySpaced = nonEmpty.any { it.endsWith(' ') || it.startsWith(' ') }
        val needsSpaceJoin = !alreadySpaced &&
            nonEmpty.size > 1 &&
            nonEmpty.count { LATIN_ROMAJI_TOKEN_REGEX.matches(it) } * 2 >= nonEmpty.size
        val joined = if (needsSpaceJoin) {
            nonEmpty.joinToString(" ")
        } else {
            nonEmpty.joinToString("")
        }
        return joined.trim().takeIf { it.isNotEmpty() }
    }

    // ===== QRC (QQ Music) =====

    fun parseQrc(
        trackId: String,
        qrcText: String,
        sourceType: LyricSourceType
    ): ParsedLyrics {
        val content = extractQrcContent(qrcText)
        val globalOffsetMs = LyricsParser.extractOffsetMs(content)
        val rawLines = mutableListOf<LyricLine>()
        val extraLrcLines = StringBuilder()

        for (rawLine in content.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val lineMatch = LINE_MS_REGEX.matchEntire(trimmed)
            if (lineMatch != null) {
                val rawStart = lineMatch.groupValues[1].toLongOrNull() ?: continue
                val lineDur = lineMatch.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val lineStart = (rawStart + globalOffsetMs).coerceAtLeast(0L)
                val body = lineMatch.groupValues[3]

                val parsedWords = parsePostfixSyllables(
                    body = body,
                    offsetMs = globalOffsetMs,
                    fallbackLineStartMs = rawStart,
                    fallbackLineDurMs = lineDur
                )
                val words = LyricsParser.normalizeWords(parsedWords)
                val text = if (words.isNotEmpty()) {
                    words.joinToString("") { it.text }.trim()
                } else {
                    body.trim()
                }
                if (text.isEmpty()) continue

                val endMs = if (lineDur > 0L) {
                    lineStart + lineDur
                } else {
                    words.lastOrNull()?.let { it.startMs + it.durationMs } ?: (lineStart + 4000L)
                }.coerceAtLeast(lineStart + 200L)

                rawLines += LyricLine(
                    startMs = lineStart,
                    endMs = endMs,
                    text = text,
                    words = words
                )
            } else if (LyricsParser.looksLikeLrcTimedLine(trimmed)) {
                extraLrcLines.appendLine(trimmed)
            }
        }

        if (rawLines.isEmpty()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType, formatLabel = "QRC")
        }

        return finalizeWordParsedLines(
            trackId = trackId,
            lines = rawLines,
            initialCredits = emptyList(),
            extraLrcText = extraLrcLines.toString(),
            sourceType = sourceType,
            formatLabel = "QRC"
        )
    }

    private fun extractQrcContent(raw: String): String {
        val trimmed = raw.trim().removePrefix("\uFEFF")
        if (!trimmed.contains("LyricContent", ignoreCase = true)) return trimmed

        // XML normalizes literal line breaks in attributes. Preserve the lyric line boundaries in cloud QRC.
        val xmlWithLyricLineBreaks = QRC_LYRIC_CONTENT_ATTR_REGEX.replace(trimmed) { match ->
            val (_, prefix, quote, lyrics) = match.groupValues
            val escapedLyrics = lyrics.replace("\r\n", "&#10;").replace("\r", "&#10;").replace("\n", "&#10;")
            "$prefix$quote$escapedLyrics$quote"
        }
        val xmlExtracted = runCatching {
            val doc = parseXmlDocument(xmlWithLyricLineBreaks)
            val allNodes = doc.getElementsByTagName("*")
            var best: String? = null
            for (i in 0 until allNodes.length) {
                val el = allNodes.item(i) as? Element ?: continue
                val attr = el.getAttribute("LyricContent")
                if (!attr.isNullOrBlank()) {
                    val lyricType = el.getAttribute("LyricType")
                    if (lyricType == "1" || el.tagName.equals("Lyric_1", ignoreCase = true)) {
                        return@runCatching attr
                    }
                    if (best == null) best = attr
                }
            }
            best
        }.getOrNull()
        if (!xmlExtracted.isNullOrBlank()) return xmlExtracted

        // Fallback regex extraction when XML contains unescaped characters inside LyricContent
        val match = QRC_LYRIC_CONTENT_ATTR_REGEX.find(trimmed)
        return if (match != null) {
            decodeXmlEntities(match.groupValues[3])
        } else {
            trimmed
        }
    }

    // ===== LYS (Lyricify Syllable) =====

    fun parseLys(
        trackId: String,
        lysText: String,
        sourceType: LyricSourceType
    ): ParsedLyrics {
        val globalOffsetMs = LyricsParser.extractOffsetMs(lysText)
        val rawLines = mutableListOf<LyricLine>()
        val extraLrcLines = StringBuilder()

        for (rawLine in lysText.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue

            val propMatch = LYS_PROP_LINE_REGEX.matchEntire(trimmed)
            if (propMatch != null) {
                val prop = propMatch.groupValues[1].toIntOrNull() ?: 0
                val body = propMatch.groupValues[2]
                val parsedWords = parsePostfixSyllables(
                    body = body,
                    offsetMs = globalOffsetMs,
                    fallbackLineStartMs = null,
                    fallbackLineDurMs = null
                )
                val words = LyricsParser.normalizeWords(parsedWords)
                if (words.isEmpty()) continue

                val text = words.joinToString("") { it.text }.trim()
                if (text.isEmpty()) continue

                val lineStart = words.first().startMs
                val lineEnd = words.maxOf { it.startMs + it.durationMs }.coerceAtLeast(lineStart + 200L)
                // Lyricify Syllable 3x3 property table:
                // 0..2: unspecified bg, 3..5: main vocal, 6..8: background vocal
                // prop % 3 == 2 (2, 5, 8): right/duet vocal
                val isBackground = prop in 6..8
                val isDuet = (prop in 0..8) && (prop % 3 == 2)

                rawLines += LyricLine(
                    startMs = lineStart,
                    endMs = lineEnd,
                    text = text,
                    words = words,
                    isDuet = isDuet,
                    isBackground = isBackground
                )
            } else if (POSTFIX_WORD_TAG_REGEX.containsMatchIn(trimmed) && !trimmed.startsWith("[")) {
                val words = LyricsParser.normalizeWords(
                    parsePostfixSyllables(trimmed, globalOffsetMs, null, null)
                )
                val text = words.joinToString("") { it.text }.trim()
                if (words.isNotEmpty() && text.isNotEmpty()) {
                    val lineStart = words.first().startMs
                    val lineEnd = words.maxOf { it.startMs + it.durationMs }.coerceAtLeast(lineStart + 200L)
                    rawLines += LyricLine(
                        startMs = lineStart,
                        endMs = lineEnd,
                        text = text,
                        words = words
                    )
                }
            } else if (LyricsParser.looksLikeLrcTimedLine(trimmed)) {
                extraLrcLines.appendLine(trimmed)
            }
        }

        if (rawLines.isEmpty()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType, formatLabel = "LYS")
        }

        // Attach overlapping background vocal lines to their parent main line so both highlight simultaneously
        val attached = attachOverlappingBackgroundLines(rawLines.sortedBy { it.startMs })

        return finalizeWordParsedLines(
            trackId = trackId,
            lines = attached,
            initialCredits = emptyList(),
            extraLrcText = extraLrcLines.toString(),
            sourceType = sourceType,
            formatLabel = "LYS"
        )
    }

    private fun parsePostfixSyllables(
        body: String,
        offsetMs: Long,
        fallbackLineStartMs: Long?,
        fallbackLineDurMs: Long?
    ): List<LyricWord> {
        val matches = POSTFIX_WORD_TAG_REGEX.findAll(body).toList()
        if (matches.isEmpty()) return emptyList()

        val rawWords = ArrayList<Triple<Long, Long, String>>(matches.size)
        var cursor = 0
        for (m in matches) {
            val wStart = m.groupValues[1].toLongOrNull() ?: 0L
            val wDur = m.groupValues[2].toLongOrNull()?.coerceAtLeast(1L) ?: 1L
            val text = body.substring(cursor, m.range.first)
            cursor = m.range.last + 1
            if (text.isNotEmpty()) {
                rawWords += Triple(wStart, wDur, text)
            }
        }
        if (rawWords.isEmpty()) return emptyList()

        // Safety fallback for rare non-standard QRC generators that store word start relative to lineStart
        val treatAsRelative = fallbackLineStartMs != null &&
            fallbackLineStartMs >= 1000L &&
            rawWords.all { it.first < fallbackLineStartMs } &&
            (fallbackLineDurMs == null || fallbackLineDurMs <= 0L ||
                rawWords.maxOf { it.first + it.second } <= fallbackLineDurMs + 1000L)

        val base = if (treatAsRelative) fallbackLineStartMs else 0L
        return rawWords.map { (s, d, t) ->
            LyricWord(
                startMs = (base + s + offsetMs).coerceAtLeast(0L),
                durationMs = d.coerceAtLeast(1L),
                text = t
            )
        }
    }

    private fun attachOverlappingBackgroundLines(sorted: List<LyricLine>): List<LyricLine> {
        val result = ArrayList<LyricLine>(sorted.size)
        for (line in sorted) {
            if (line.isBackground && result.isNotEmpty()) {
                val prev = result.last()
                val overlapsPrev = !prev.isBackground &&
                    prev.backgroundLine == null &&
                    line.startMs >= prev.startMs &&
                    line.startMs < prev.endMs - 100L &&
                    line.endMs <= prev.endMs + 1500L
                if (overlapsPrev) {
                    result[result.lastIndex] = prev.copy(
                        endMs = maxOf(prev.endMs, line.endMs),
                        backgroundLine = line
                    )
                    continue
                }
            }
            result += line
        }
        return result
    }

    // ===== TTML (Apple Music / AMLL) =====

    private data class TtmlHeadMetadata(
        val primaryAgentId: String?,
        val duetAgentIds: Set<String>,
        val otherAgentIds: Set<String>,
        val credits: List<String>,
        val translationsByKey: Map<String, String>,
        val romajisByKey: Map<String, String>
    )

    private data class TtmlContentResult(
        val words: List<LyricWord>,
        val plainText: String,
        val translation: String?,
        val romaji: String?,
        val backgroundLine: LyricLine?
    )

    fun parseTtml(
        trackId: String,
        ttmlText: String,
        sourceType: LyricSourceType
    ): ParsedLyrics {
        val cleaned = ttmlText.trim().removePrefix("\uFEFF")
        val doc = runCatching { parseXmlDocument(cleaned) }.getOrNull()
            ?: return ParsedLyrics(trackId = trackId, sourceType = sourceType, formatLabel = "TTML")

        val headMeta = parseTtmlHeadMetadata(doc)
        val bodyElements = findElementsByLocalName(doc.documentElement, "body")
        val pElements = if (bodyElements.isNotEmpty()) {
            findElementsByLocalName(bodyElements.first(), "p")
        } else {
            findElementsByLocalName(doc.documentElement, "p")
        }

        val observedAgents = LinkedHashSet<String>()
        val rawLines = mutableListOf<LyricLine>()

        for (p in pElements) {
            val pBegin = parseTtmlTimeMs(getAttr(p, "begin"))
            val pEnd = parseTtmlTimeMs(getAttr(p, "end"))
            val agent = getAttr(p, "agent")?.trim()?.takeIf { it.isNotEmpty() }
            if (agent != null) observedAgents += agent
            val key = getAttr(p, "key")?.trim()?.takeIf { it.isNotEmpty() }
                ?: getAttr(p, "id")?.trim()?.takeIf { it.isNotEmpty() }

            val content = parseTtmlContainer(p, allowBackground = true)
            val words = LyricsParser.normalizeWords(content.words)
            val mainText = if (words.isNotEmpty()) {
                words.joinToString("") { it.text }.trim()
            } else {
                content.plainText.trim()
            }

            val lineStart = pBegin
                ?: words.firstOrNull()?.startMs
                ?: content.backgroundLine?.startMs
                ?: continue
            val lineEnd = (pEnd
                ?: words.maxOfOrNull { it.startMs + it.durationMs }
                ?: content.backgroundLine?.endMs
                ?: (lineStart + 4000L)).coerceAtLeast(lineStart + 200L)

            val trans = content.translation
                ?: key?.let { headMeta.translationsByKey[it] }
            val roma = content.romaji
                ?: key?.let { headMeta.romajisByKey[it] }

            val isDuet = isTtmlDuetAgent(agent, headMeta, observedAgents)

            if (mainText.isEmpty()) {
                val bgOnly = content.backgroundLine
                if (bgOnly != null && bgOnly.text.isNotBlank()) {
                    rawLines += bgOnly.copy(
                        startMs = bgOnly.startMs.takeIf { it > 0L } ?: lineStart,
                        endMs = bgOnly.endMs.coerceAtLeast(lineStart + 200L),
                        translation = bgOnly.translation ?: trans?.takeIf { it != bgOnly.text },
                        romaji = bgOnly.romaji ?: roma?.takeIf { it != bgOnly.text },
                        isDuet = isDuet,
                        isBackground = true
                    )
                }
                continue
            }

            val resolvedBg = content.backgroundLine?.takeIf { it.text.isNotBlank() }?.let { bg ->
                val bgStart = if (bg.startMs >= 0L) bg.startMs else lineStart
                val bgEnd = bg.endMs.coerceAtLeast(bgStart + 200L)
                bg.copy(
                    startMs = bgStart,
                    endMs = bgEnd,
                    isDuet = isDuet,
                    isBackground = true
                )
            }

            rawLines += LyricLine(
                startMs = lineStart,
                endMs = maxOf(lineEnd, resolvedBg?.endMs ?: lineEnd),
                text = mainText,
                translation = trans?.takeIf { it.isNotBlank() && it != mainText },
                romaji = roma?.takeIf { it.isNotBlank() && it != mainText },
                words = words,
                isDuet = isDuet,
                isBackground = false,
                backgroundLine = resolvedBg
            )
        }

        if (rawLines.isEmpty()) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                credits = headMeta.credits,
                formatLabel = "TTML"
            )
        }

        if (LyricsParser.isPureMusicTextList(rawLines.map { it.text })) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                isPureMusic = true,
                credits = headMeta.credits,
                formatLabel = "TTML"
            )
        }

        val sorted = rawLines.sortedBy { it.startMs }
        val hasWordTiming = sorted.any {
            it.words.isNotEmpty() || (it.backgroundLine?.words?.isNotEmpty() == true)
        }
        val hasTranslation = sorted.any {
            !it.translation.isNullOrBlank() || !it.backgroundLine?.translation.isNullOrBlank()
        }
        val hasRomaji = sorted.any {
            !it.romaji.isNullOrBlank() || !it.backgroundLine?.romaji.isNullOrBlank()
        }

        return ParsedLyrics(
            trackId = trackId,
            sourceType = sourceType,
            lines = sorted,
            isSynced = true,
            isPureMusic = false,
            hasWordTiming = hasWordTiming,
            hasTranslation = hasTranslation,
            hasRomaji = hasRomaji,
            credits = headMeta.credits,
            formatLabel = "TTML"
        )
    }

    private fun parseTtmlHeadMetadata(doc: org.w3c.dom.Document): TtmlHeadMetadata {
        val head = findElementsByLocalName(doc.documentElement, "head").firstOrNull()
            ?: return TtmlHeadMetadata(null, emptySet(), emptySet(), emptyList(), emptyMap(), emptyMap())

        val personAgents = mutableListOf<String>()
        val otherAgents = mutableSetOf<String>()
        for (agentEl in findElementsByLocalName(head, "agent")) {
            val id = getAttr(agentEl, "id")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
            val type = getAttr(agentEl, "type")?.trim()?.lowercase().orEmpty()
            if (type == "other" || type == "group") {
                otherAgents += id
            } else {
                personAgents += id
            }
        }
        val primaryAgent = when {
            "v1" in personAgents -> "v1"
            else -> personAgents.firstOrNull()
        }
        val duetAgents = personAgents.filter { it != primaryAgent }.toSet()

        val credits = mutableListOf<String>()
        val songwriters = findElementsByLocalName(head, "songwriter")
            .mapNotNull { it.textContent?.trim()?.takeIf { t -> t.isNotEmpty() } }
        if (songwriters.isNotEmpty()) {
            val joined = songwriters.joinToString(" / ")
            credits += AppStrings.get(
                R.string.lyric_credit_songwriters,
                joined,
                fallback = "Songwriters: $joined"
            )
        }

        // Apple Music <iTunesMetadata> translations (prefer Simplified Chinese -> other Chinese -> first)
        val translationCandidates = mutableListOf<Pair<String, Map<String, String>>>()
        for (trBlock in findElementsByLocalName(head, "translation")) {
            val lang = getAttr(trBlock, "lang")?.lowercase().orEmpty()
            val map = LinkedHashMap<String, String>()
            for (textEl in findElementsByLocalName(trBlock, "text")) {
                val forKey = getAttr(textEl, "for")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val value = extractFlattenedNodeText(textEl).trim()
                if (value.isNotEmpty()) map[forKey] = value
            }
            if (map.isNotEmpty()) translationCandidates += lang to map
        }
        val bestTranslations = selectPreferredLanguageMap(translationCandidates)

        val romajiCandidates = mutableListOf<Pair<String, Map<String, String>>>()
        for (roBlock in findElementsByLocalName(head, "transliteration")) {
            val lang = getAttr(roBlock, "lang")?.lowercase().orEmpty()
            val map = LinkedHashMap<String, String>()
            for (textEl in findElementsByLocalName(roBlock, "text")) {
                val forKey = getAttr(textEl, "for")?.trim()?.takeIf { it.isNotEmpty() } ?: continue
                val value = extractFlattenedNodeText(textEl).trim()
                if (value.isNotEmpty()) map[forKey] = value
            }
            if (map.isNotEmpty()) romajiCandidates += lang to map
        }
        val bestRomajis = romajiCandidates.firstOrNull()?.second.orEmpty()

        return TtmlHeadMetadata(
            primaryAgentId = primaryAgent,
            duetAgentIds = duetAgents,
            otherAgentIds = otherAgents,
            credits = credits,
            translationsByKey = bestTranslations,
            romajisByKey = bestRomajis
        )
    }

    private fun selectPreferredLanguageMap(
        candidates: List<Pair<String, Map<String, String>>>
    ): Map<String, String> {
        if (candidates.isEmpty()) return emptyMap()
        return candidates.maxByOrNull { (lang, _) ->
            when {
                lang.startsWith("zh-hans") || lang == "zh-cn" || lang == "zh" -> 4
                lang.startsWith("zh") -> 3
                lang.startsWith("en") -> 2
                else -> 1
            }
        }?.second.orEmpty()
    }

    private fun isTtmlDuetAgent(
        agent: String?,
        meta: TtmlHeadMetadata,
        observedAgents: Set<String>
    ): Boolean {
        if (agent.isNullOrBlank()) return false
        if (agent in meta.otherAgentIds) return false
        if (meta.duetAgentIds.isNotEmpty()) return agent in meta.duetAgentIds
        if (meta.primaryAgentId != null) return agent != meta.primaryAgentId
        val firstObserved = observedAgents.firstOrNull() ?: return false
        return agent != firstObserved && agent != "v1"
    }

    private fun parseTtmlContainer(
        element: Element,
        allowBackground: Boolean
    ): TtmlContentResult {
        val words = mutableListOf<LyricWord>()
        val plainBuilder = StringBuilder()
        var translation: String? = null
        var translationLangScore = -1
        var romaji: String? = null
        var backgroundLine: LyricLine? = null

        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val raw = node.nodeValue.orEmpty()
                    if (raw.isEmpty()) continue
                    val isPrettyIndentOnly = raw.isBlank() && (raw.contains('\n') || raw.contains('\r'))
                    if (isPrettyIndentOnly) continue

                    if (raw.isBlank()) {
                        // Significant inline space between two <span> elements (e.g. English words)
                        if (words.isNotEmpty() && !words.last().text.endsWith(' ')) {
                            val last = words.last()
                            words[words.lastIndex] = last.copy(text = last.text + " ")
                        }
                        if (plainBuilder.isNotEmpty() && !plainBuilder.endsWith(' ')) {
                            plainBuilder.append(' ')
                        }
                    } else {
                        val cleaned = raw.replace(Regex("""[\r\n\t]+"""), " ")
                        plainBuilder.append(cleaned)
                        if (words.isNotEmpty()) {
                            // Attach un-timed punctuation (e.g. parentheses or commas) to adjacent word
                            val last = words.last()
                            words[words.lastIndex] = last.copy(text = last.text + cleaned)
                        }
                    }
                }

                Node.ELEMENT_NODE -> {
                    val el = node as Element
                    val tag = localNameOf(el).lowercase()
                    if (tag == "br") {
                        if (words.isNotEmpty() && !words.last().text.endsWith(' ')) {
                            val last = words.last()
                            words[words.lastIndex] = last.copy(text = last.text + " ")
                        }
                        if (plainBuilder.isNotEmpty() && !plainBuilder.endsWith(' ')) {
                            plainBuilder.append(' ')
                        }
                        continue
                    }
                    if (tag != "span") continue

                    val role = getAttr(el, "role")?.trim()?.lowercase().orEmpty()
                    when (role) {
                        "x-translation" -> {
                            val txt = extractFlattenedNodeText(el).trim()
                            if (txt.isNotEmpty()) {
                                val lang = getAttr(el, "lang")?.lowercase().orEmpty()
                                val score = when {
                                    lang.startsWith("zh-hans") || lang == "zh-cn" || lang == "zh" -> 4
                                    lang.startsWith("zh") -> 3
                                    lang.isEmpty() -> 2
                                    else -> 1
                                }
                                if (score > translationLangScore) {
                                    translation = txt
                                    translationLangScore = score
                                }
                            }
                        }

                        "x-roman" -> {
                            val txt = extractFlattenedNodeText(el).trim()
                            if (txt.isNotEmpty() && romaji == null) {
                                romaji = txt
                            }
                        }

                        "x-bg" -> {
                            if (allowBackground) {
                                val bgParsed = parseTtmlContainer(el, allowBackground = false)
                                val bgWords = LyricsParser.normalizeWords(bgParsed.words)
                                val bgText = if (bgWords.isNotEmpty()) {
                                    bgWords.joinToString("") { it.text }.trim()
                                } else {
                                    bgParsed.plainText.trim()
                                }
                                if (bgText.isNotEmpty()) {
                                    val bgStart = parseTtmlTimeMs(getAttr(el, "begin"))
                                        ?: bgWords.firstOrNull()?.startMs
                                        ?: -1L
                                    val bgEnd = parseTtmlTimeMs(getAttr(el, "end"))
                                        ?: bgWords.maxOfOrNull { it.startMs + it.durationMs }
                                        ?: (bgStart.coerceAtLeast(0L) + 2000L)
                                    backgroundLine = LyricLine(
                                        startMs = bgStart,
                                        endMs = bgEnd,
                                        text = bgText,
                                        translation = bgParsed.translation?.takeIf { it != bgText },
                                        romaji = bgParsed.romaji?.takeIf { it != bgText },
                                        words = bgWords,
                                        isBackground = true
                                    )
                                }
                            }
                        }

                        else -> {
                            val wBegin = parseTtmlTimeMs(getAttr(el, "begin"))
                            val wEnd = parseTtmlTimeMs(getAttr(el, "end"))
                            val wDur = parseTtmlTimeMs(getAttr(el, "dur"))
                            if (wBegin != null) {
                                val wordText = extractFlattenedNodeText(el)
                                if (wordText.isNotEmpty()) {
                                    val durationMs = when {
                                        wEnd != null -> (wEnd - wBegin).coerceAtLeast(1L)
                                        wDur != null -> wDur.coerceAtLeast(1L)
                                        else -> 250L
                                    }
                                    // Preserve leading un-timed text (e.g. "(" before first timed span in x-bg)
                                    val leadingUntimed = if (words.isEmpty() && plainBuilder.isNotEmpty()) {
                                        val prefix = plainBuilder.toString().trimStart()
                                        prefix
                                    } else {
                                        ""
                                    }
                                    words += LyricWord(
                                        startMs = wBegin.coerceAtLeast(0L),
                                        durationMs = durationMs,
                                        text = leadingUntimed + wordText
                                    )
                                    plainBuilder.append(wordText)
                                }
                            } else {
                                // Untimed wrapper span: recurse to collect any nested spans or text
                                val nested = parseTtmlContainer(el, allowBackground = allowBackground)
                                words += nested.words
                                if (nested.plainText.isNotEmpty()) plainBuilder.append(nested.plainText)
                                if (translation == null && nested.translation != null) translation = nested.translation
                                if (romaji == null && nested.romaji != null) romaji = nested.romaji
                                if (backgroundLine == null && nested.backgroundLine != null) backgroundLine = nested.backgroundLine
                            }
                        }
                    }
                }
            }
        }

        return TtmlContentResult(
            words = words,
            plainText = plainBuilder.toString(),
            translation = translation,
            romaji = romaji,
            backgroundLine = backgroundLine
        )
    }

    private fun extractFlattenedNodeText(element: Element): String {
        val sb = StringBuilder()
        val children = element.childNodes
        for (i in 0 until children.length) {
            val node = children.item(i)
            when (node.nodeType) {
                Node.TEXT_NODE, Node.CDATA_SECTION_NODE -> {
                    val raw = node.nodeValue.orEmpty()
                    if (raw.isBlank() && (raw.contains('\n') || raw.contains('\r'))) continue
                    sb.append(raw.replace(Regex("""[\r\n\t]+"""), " "))
                }
                Node.ELEMENT_NODE -> {
                    val childEl = node as Element
                    val role = getAttr(childEl, "role")?.trim()?.lowercase().orEmpty()
                    if (role == "x-translation" || role == "x-roman" || role == "x-bg") continue
                    if (localNameOf(childEl).equals("br", ignoreCase = true)) {
                        if (sb.isNotEmpty() && !sb.endsWith(' ')) sb.append(' ')
                    } else {
                        sb.append(extractFlattenedNodeText(childEl))
                    }
                }
            }
        }
        return sb.toString()
    }

    internal fun parseTtmlTimeMs(raw: String?): Long? {
        val trimmed = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null

        TTML_HMS_REGEX.matchEntire(trimmed)?.let { m ->
            val hours = m.groupValues[1].toLongOrNull() ?: return null
            val mins = m.groupValues[2].toLongOrNull() ?: return null
            val secs = m.groupValues[3].toLongOrNull() ?: return null
            val frac = parseFractionToMs(m.groupValues[4])
            return hours * 3_600_000L + mins * 60_000L + secs * 1000L + frac
        }

        TTML_MS_REGEX.matchEntire(trimmed)?.let { m ->
            val mins = m.groupValues[1].toLongOrNull() ?: return null
            val secs = m.groupValues[2].toLongOrNull() ?: return null
            val frac = parseFractionToMs(m.groupValues[3])
            return mins * 60_000L + secs * 1000L + frac
        }

        TTML_OFFSET_REGEX.matchEntire(trimmed)?.let { m ->
            val value = m.groupValues[1].replace(',', '.').toDoubleOrNull() ?: return null
            val unit = m.groupValues[2].lowercase()
            return when (unit) {
                "ms" -> value.toLong()
                "m" -> (value * 60_000.0).toLong()
                "h" -> (value * 3_600_000.0).toLong()
                else -> (value * 1000.0).toLong() // default seconds
            }.coerceAtLeast(0L)
        }

        return null
    }

    private fun parseFractionToMs(fracRaw: String): Long {
        return when (fracRaw.length) {
            0 -> 0L
            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
            else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
    }

    // ===== Shared Helpers =====

    private fun finalizeWordParsedLines(
        trackId: String,
        lines: List<LyricLine>,
        initialCredits: List<String>,
        extraLrcText: String,
        sourceType: LyricSourceType,
        formatLabel: String
    ): ParsedLyrics {
        if (lines.isEmpty()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType, formatLabel = formatLabel)
        }
        if (LyricsParser.isPureMusicTextList(lines.map { it.text })) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                isPureMusic = true,
                credits = initialCredits,
                formatLabel = formatLabel
            )
        }

        val (cleanLines, credits) = LyricsParser.separateLeadingCredits(lines.sortedBy { it.startMs }, initialCredits)
        val merged = if (extraLrcText.isNotBlank()) {
            LyricsParser.mergeInlineExtraLrc(cleanLines, extraLrcText, toleranceMs = 450L)
        } else {
            cleanLines
        }

        return ParsedLyrics(
            trackId = trackId,
            sourceType = sourceType,
            lines = merged,
            isSynced = true,
            isPureMusic = false,
            hasWordTiming = merged.any {
                it.words.isNotEmpty() || (it.backgroundLine?.words?.isNotEmpty() == true)
            },
            hasTranslation = merged.any {
                !it.translation.isNullOrBlank() || !it.backgroundLine?.translation.isNullOrBlank()
            },
            hasRomaji = merged.any {
                !it.romaji.isNullOrBlank() || !it.backgroundLine?.romaji.isNullOrBlank()
            },
            credits = credits,
            formatLabel = formatLabel
        )
    }

    private fun parseXmlDocument(xml: String): org.w3c.dom.Document {
        val factory = DocumentBuilderFactory.newInstance().apply {
            isNamespaceAware = true
            isCoalescing = true
            runCatching { setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
            runCatching { setFeature("http://xml.org/sax/features/external-general-entities", false) }
            runCatching { setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        }
        return factory.newDocumentBuilder().parse(ByteArrayInputStream(xml.toByteArray(Charsets.UTF_8)))
    }

    private fun localNameOf(node: Node): String {
        return node.localName ?: node.nodeName.substringAfter(':')
    }

    private fun getAttr(element: Element, localName: String): String? {
        val attrs = element.attributes ?: return null
        for (i in 0 until attrs.length) {
            val attr = attrs.item(i)
            val attrLocal = attr.localName ?: attr.nodeName.substringAfter(':')
            if (attrLocal.equals(localName, ignoreCase = true)) {
                return attr.nodeValue
            }
        }
        return null
    }

    private fun findElementsByLocalName(root: Element?, targetLocalName: String): List<Element> {
        if (root == null) return emptyList()
        val result = mutableListOf<Element>()
        fun walk(el: Element) {
            if (localNameOf(el).equals(targetLocalName, ignoreCase = true)) {
                result += el
            }
            val children = el.childNodes
            for (i in 0 until children.length) {
                val child = children.item(i)
                if (child.nodeType == Node.ELEMENT_NODE) {
                    walk(child as Element)
                }
            }
        }
        walk(root)
        return result
    }

    private fun decodeXmlEntities(input: String): String {
        if (!input.contains('&')) return input
        val numericReplaced = Regex("""&#(x?[0-9a-fA-F]+);""").replace(input) { m ->
            val body = m.groupValues[1]
            val codePoint = if (body.startsWith("x", ignoreCase = true)) {
                body.substring(1).toIntOrNull(16)
            } else {
                body.toIntOrNull(10)
            }
            if (codePoint != null && Character.isValidCodePoint(codePoint)) {
                String(Character.toChars(codePoint))
            } else {
                m.value
            }
        }
        return numericReplaced
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&amp;", "&")
    }
}

/**
 * Minimal pure-Kotlin RFC-8259 JSON parser (zero Android stub dependency so JVM unit tests work natively).
 */
internal object MiniJsonParser {

    fun parse(input: String): Any? {
        return runCatching {
            val cursor = Cursor(input)
            cursor.skipWhitespace()
            val value = cursor.readValue()
            cursor.skipWhitespace()
            if (!cursor.isEnd()) null else value
        }.getOrNull()
    }

    private class Cursor(private val s: String) {
        private var pos = 0

        fun isEnd(): Boolean = pos >= s.length

        fun skipWhitespace() {
            while (pos < s.length && s[pos].isWhitespace()) pos++
        }

        fun readValue(): Any? {
            skipWhitespace()
            if (pos >= s.length) error("Unexpected EOF")
            return when (s[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                '-', in '0'..'9' -> readNumber()
                else -> error("Unexpected char '${s[pos]}' at $pos")
            }
        }

        private fun readObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < s.length && s[pos] == '}') {
                pos++
                return map
            }
            while (pos < s.length) {
                skipWhitespace()
                if (s[pos] != '"') error("Expected string key at $pos")
                val key = readString()
                skipWhitespace()
                if (pos >= s.length || s[pos] != ':') error("Expected ':' at $pos")
                pos++
                val value = readValue()
                map[key] = value
                skipWhitespace()
                if (pos >= s.length) error("Unterminated object")
                when (s[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> error("Expected ',' or '}' at $pos")
                }
            }
            error("Unterminated object")
        }

        private fun readArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < s.length && s[pos] == ']') {
                pos++
                return list
            }
            while (pos < s.length) {
                list += readValue()
                skipWhitespace()
                if (pos >= s.length) error("Unterminated array")
                when (s[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> error("Expected ',' or ']' at $pos")
                }
            }
            error("Unterminated array")
        }

        private fun readString(): String {
            pos++ // '"'
            val sb = StringBuilder()
            while (pos < s.length) {
                val ch = s[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= s.length) error("Unterminated escape")
                        when (val esc = s[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > s.length) error("Invalid unicode escape")
                                val hex = s.substring(pos, pos + 4)
                                sb.append(hex.toInt(16).toChar())
                                pos += 4
                            }
                            else -> sb.append(esc)
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            error("Unterminated string")
        }

        private fun readNumber(): Number {
            val start = pos
            if (s[pos] == '-') pos++
            while (pos < s.length && s[pos] in '0'..'9') pos++
            var isFloat = false
            if (pos < s.length && s[pos] == '.') {
                isFloat = true
                pos++
                while (pos < s.length && s[pos] in '0'..'9') pos++
            }
            if (pos < s.length && (s[pos] == 'e' || s[pos] == 'E')) {
                isFloat = true
                pos++
                if (pos < s.length && (s[pos] == '+' || s[pos] == '-')) pos++
                while (pos < s.length && s[pos] in '0'..'9') pos++
            }
            val token = s.substring(start, pos)
            return if (isFloat) token.toDouble() else token.toLong()
        }

        private fun readLiteral(literal: String, value: Any?): Any? {
            if (!s.startsWith(literal, pos)) error("Expected $literal at $pos")
            pos += literal.length
            return value
        }
    }
}
