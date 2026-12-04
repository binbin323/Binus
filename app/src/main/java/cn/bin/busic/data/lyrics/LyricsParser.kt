package cn.bin.busic.data.lyrics

import cn.bin.busic.data.netease.NeteaseLyricRawResult
import cn.bin.busic.model.LyricLine
import cn.bin.busic.model.LyricSourceType
import cn.bin.busic.model.LyricWord
import cn.bin.busic.model.ParsedLyrics
import java.nio.ByteBuffer
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction
import kotlin.math.abs

enum class LyricFormatHint(val label: String?) {
    AUTO(null),
    LRC("LRC"),
    ESLRC("ESLRC"),
    YRC("YRC"),
    TTML("TTML"),
    QRC("QRC"),
    KRC("KRC"),
    LYS("LYS");

    companion object {
        fun fromExtension(extension: String?): LyricFormatHint {
            return when (extension?.trim()?.lowercase()?.removePrefix(".")) {
                "yrc" -> YRC
                "ttml", "xml" -> TTML
                "qrc" -> QRC
                "krc" -> KRC
                "lys" -> LYS
                "eslrc", "elrc" -> ESLRC
                "lrc" -> LRC
                else -> AUTO
            }
        }
    }
}

object LyricsParser {

    private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val ENHANCED_WORD_TAG_REGEX = Regex("""<(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?>""")
    private val OFFSET_TAG_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val META_TAG_REGEX = Regex("""^\[(ti|ar|al|by|re|ve|length|total|id|hash|sign|qq|offset|language|type):.*]$""", RegexOption.IGNORE_CASE)

    // NetEase YRC line: [startMs,durationMs](wordStart,wordDur,0)text...
    private val YRC_LINE_REGEX = Regex("""^\[(-?\d+),(-?\d+)](.*)$""")
    private val YRC_WORD_TAG_REGEX = Regex("""\((\d+),(\d+)(?:,-?\d+)?\)""")
    private val JSON_TX_REGEX = Regex(""""tx"\s*:\s*"((?:\\.|[^"\\])*)"""")

    // Content auto-detection patterns
    private val DETECT_KRC_LINE_REGEX = Regex("""^\[-?\d+,-?\d+]\s*<-?\d+,-?\d+(?:,-?\d+)?>""", RegexOption.MULTILINE)
    private val DETECT_YRC_LINE_REGEX = Regex("""^\[-?\d+,-?\d+]\s*\(\d+,\d+(?:,-?\d+)?\)""", RegexOption.MULTILINE)
    private val DETECT_QRC_LINE_REGEX = Regex("""^\[-?\d+,-?\d+][^(\r\n]+\(-?\d+,-?\d+(?:,-?\d+)?\)""", RegexOption.MULTILINE)
    private val DETECT_LYS_LINE_REGEX = Regex("""^\[\d+][^\r\n]*\(-?\d+,-?\d+(?:,-?\d+)?\)""", RegexOption.MULTILINE)

    private val PURE_MUSIC_HINTS = listOf(
        "纯音乐，请欣赏",
        "纯音乐,请欣赏",
        "纯音乐，请尽情欣赏",
        "纯音乐，敬请欣赏",
        "pure music"
    )

    private val CREDIT_LINE_PREFIXES = listOf(
        "作词", "作曲", "编曲", "制作人", "混音", "母带", "录音", "监制", "出品",
        "和声", "吉他", "贝斯", "鼓", "弦乐", "钢琴", "词：", "曲：", "词:", "曲:"
    )

    internal data class RawTimedEntry(
        val startMs: Long,
        val text: String,
        val words: List<LyricWord> = emptyList(),
        val explicitEndMs: Long? = null
    )

    fun decodeSmartCharset(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // UTF-8 BOM
        if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()) {
            return String(bytes, 3, bytes.size - 3, Charsets.UTF_8)
        }
        // UTF-16 LE BOM
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE)
        }
        // UTF-16 BE BOM
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE)
        }
        // Strict UTF-8 check
        val utf8Valid = runCatching {
            val decoder = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            decoder.decode(ByteBuffer.wrap(bytes)).toString()
        }.getOrNull()
        if (utf8Valid != null) return utf8Valid

        // Fallback to GB18030 (superset of GBK/GB2312 for legacy Chinese .lrc files)
        return runCatching {
            String(bytes, Charset.forName("GB18030"))
        }.getOrElse {
            String(bytes, Charsets.UTF_8)
        }
    }

    fun parseNetease(
        trackId: String,
        raw: NeteaseLyricRawResult,
        isMatched: Boolean = false
    ): ParsedLyrics {
        return parseNeteaseWithSource(
            trackId = trackId,
            raw = raw,
            yrcSourceType = if (isMatched) LyricSourceType.NETEASE_MATCHED else LyricSourceType.NETEASE_YRC,
            lrcSourceType = if (isMatched) LyricSourceType.NETEASE_MATCHED else LyricSourceType.NETEASE_LRC
        )
    }

    internal fun parseQqMusic(trackId: String, songId: Long, lyric: cn.bin.busic.data.qqmusic.QqMusicLyric): ParsedLyrics {
        val source = LyricSourceType.QQ_MUSIC
        val qrc = WordLyricFormatParsers.parseQrc(trackId, lyric.text, source)
        if (qrc.lines.isNotEmpty()) {
            val merged = mergeSecondaryTimelines(qrc.lines, parseTimedLrcEntries(lyric.translation).first,
                parseTimedLrcEntries(lyric.romaji).first, toleranceMs = 450L)
            return qrc.copy(lines = merged, matchedSongId = songId,
                hasTranslation = merged.any { !it.translation.isNullOrBlank() },
                hasRomaji = merged.any { !it.romaji.isNullOrBlank() })
        }
        return parseLrcBundle(trackId, lyric.text, lyric.translation, lyric.romaji, source, songId, "LRC")
    }

    private fun parseNeteaseWithSource(
        trackId: String,
        raw: NeteaseLyricRawResult,
        yrcSourceType: LyricSourceType,
        lrcSourceType: LyricSourceType
    ): ParsedLyrics {
        if (raw.isPureMusic) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = lrcSourceType,
                isPureMusic = true,
                matchedSongId = raw.songId.takeIf { it > 0L },
                formatLabel = if (raw.yrc.isNotBlank()) "YRC" else "LRC"
            )
        }

        // Prefer YRC word-by-word lyrics when available
        if (raw.yrc.isNotBlank()) {
            val yrcParsed = parseYrc(
                trackId = trackId,
                yrcText = raw.yrc,
                transText = raw.ytlrc.ifBlank { raw.tlyric },
                romaText = raw.yromalrc.ifBlank { raw.romalrc },
                sourceType = yrcSourceType,
                matchedSongId = raw.songId.takeIf { it > 0L }
            )
            if (yrcParsed.lines.isNotEmpty() || yrcParsed.isPureMusic) {
                return yrcParsed
            }
        }

        // Standard / Enhanced LRC with optional translation & romaji
        return parseLrcBundle(
            trackId = trackId,
            lrcText = raw.lrc,
            transText = raw.tlyric,
            romaText = raw.romalrc,
            sourceType = lrcSourceType,
            matchedSongId = raw.songId.takeIf { it > 0L },
            formatLabel = "LRC"
        )
    }

    /**
     * Unified local bytes entry supporting binary KRC (`krc1`), zlib QRC, and text formats
     * (`.yrc`, `.ttml`, `.qrc`, `.krc`, `.eslrc`, `.lys`, `.lrc`).
     */
    fun parseLocalLyricsBytes(
        trackId: String,
        bytes: ByteArray,
        fileExtension: String? = null,
        sourceType: LyricSourceType = LyricSourceType.LOCAL_SIDECAR
    ): ParsedLyrics {
        if (bytes.isEmpty()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType)
        }
        val hint = LyricFormatHint.fromExtension(fileExtension)

        if (WordLyricFormatParsers.isKrcBinary(bytes)) {
            val decoded = WordLyricFormatParsers.decodeKrcBytes(bytes)
            if (!decoded.isNullOrBlank()) {
                return WordLyricFormatParsers.parseKrc(trackId, decoded, sourceType)
            }
        }

        if (hint == LyricFormatHint.QRC) {
            val inflated = WordLyricFormatParsers.tryInflateZlibBytes(bytes)
            if (!inflated.isNullOrBlank()) {
                return parseLocalLyrics(trackId, inflated, LyricFormatHint.QRC, sourceType)
            }
        }

        return parseLocalLyrics(
            trackId = trackId,
            rawText = decodeSmartCharset(bytes),
            formatHint = hint,
            sourceType = sourceType
        )
    }

    /**
     * Unified local text entry supporting `.yrc`, `.ttml`, `.qrc`, `.krc`, `.eslrc`, `.lys`,
     * Enhanced LRC, standard LRC, and NetEase JSON-wrapped `.yrc` exports.
     */
    fun parseLocalLyrics(
        trackId: String,
        rawText: String,
        formatHint: LyricFormatHint = LyricFormatHint.AUTO,
        sourceType: LyricSourceType = LyricSourceType.LOCAL_SIDECAR
    ): ParsedLyrics {
        val cleaned = rawText.removePrefix("\uFEFF")
        if (cleaned.isBlank()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType, formatLabel = formatHint.label)
        }

        // Support raw NetEase lyric JSON exports saved directly as `.yrc` / `.lrc`
        tryParseNeteaseJsonExport(trackId, cleaned, sourceType)?.let { return it }

        val detected = detectFormat(cleaned)
        val primaryFormat = when {
            formatHint == LyricFormatHint.AUTO -> detected
            // If a `.lrc` file or embedded tag actually holds rich word-format content, promote automatically
            formatHint == LyricFormatHint.LRC && detected != LyricFormatHint.LRC -> detected
            else -> formatHint
        }

        val primary = parseWithFormat(trackId, cleaned, primaryFormat, sourceType)
        if (primary.lines.isNotEmpty() || primary.isPureMusic) {
            return primary
        }

        // Graceful fallback if file extension did not match actual content
        if (detected != primaryFormat) {
            val fallback = parseWithFormat(trackId, cleaned, detected, sourceType)
            if (fallback.lines.isNotEmpty() || fallback.isPureMusic) {
                return fallback
            }
        }
        if (primaryFormat != LyricFormatHint.LRC && detected != LyricFormatHint.LRC) {
            return parseWithFormat(trackId, cleaned, LyricFormatHint.LRC, sourceType)
        }
        return primary
    }

    fun parseLocalLrc(
        trackId: String,
        rawText: String,
        sourceType: LyricSourceType = LyricSourceType.LOCAL_SIDECAR
    ): ParsedLyrics {
        return parseLocalLyrics(
            trackId = trackId,
            rawText = rawText,
            formatHint = LyricFormatHint.LRC,
            sourceType = sourceType
        )
    }

    fun parseLocalLrcBytes(
        trackId: String,
        bytes: ByteArray,
        sourceType: LyricSourceType = LyricSourceType.LOCAL_SIDECAR
    ): ParsedLyrics {
        return parseLocalLyricsBytes(
            trackId = trackId,
            bytes = bytes,
            fileExtension = "lrc",
            sourceType = sourceType
        )
    }

    /**
     * Merge optional external translation / romaji LRC text into an already-parsed lyric object
     * (e.g., companion `.ytlrc` / `.tr.lrc` / `.yromalrc` next to a local `.yrc` file).
     */
    fun mergeExternalSecondaryTracks(
        base: ParsedLyrics,
        transText: String = "",
        romaText: String = "",
        toleranceMs: Long = 450L
    ): ParsedLyrics {
        if (base.lines.isEmpty() || (transText.isBlank() && romaText.isBlank())) return base
        val transEntries = parseTimedLrcEntries(transText).first
        val romaEntries = parseTimedLrcEntries(romaText).first
        if (transEntries.isEmpty() && romaEntries.isEmpty()) return base

        val merged = mergeSecondaryTimelines(
            primary = base.lines,
            translations = transEntries,
            romajis = romaEntries,
            toleranceMs = toleranceMs
        )
        return base.copy(
            lines = merged,
            hasTranslation = merged.any {
                !it.translation.isNullOrBlank() || !it.backgroundLine?.translation.isNullOrBlank()
            },
            hasRomaji = merged.any {
                !it.romaji.isNullOrBlank() || !it.backgroundLine?.romaji.isNullOrBlank()
            }
        )
    }

    /**
     * Merge parsed secondary tracks from a companion bilingual `.lrc` into a primary word-timed lyric.
     */
    fun mergeExternalSecondaryLines(
        base: ParsedLyrics,
        companion: ParsedLyrics,
        toleranceMs: Long = 450L
    ): ParsedLyrics {
        if (base.lines.isEmpty() || companion.lines.isEmpty()) return base
        val transEntries = if (!base.hasTranslation && companion.hasTranslation) {
            companion.lines.mapNotNull { line ->
                line.translation?.takeIf { it.isNotBlank() }?.let { RawTimedEntry(line.startMs, it) }
            }
        } else {
            emptyList()
        }
        val romaEntries = if (!base.hasRomaji && companion.hasRomaji) {
            companion.lines.mapNotNull { line ->
                line.romaji?.takeIf { it.isNotBlank() }?.let { RawTimedEntry(line.startMs, it) }
            }
        } else {
            emptyList()
        }
        if (transEntries.isEmpty() && romaEntries.isEmpty()) return base

        val merged = mergeSecondaryTimelines(
            primary = base.lines,
            translations = transEntries,
            romajis = romaEntries,
            toleranceMs = toleranceMs
        )
        return base.copy(
            lines = merged,
            hasTranslation = merged.any {
                !it.translation.isNullOrBlank() || !it.backgroundLine?.translation.isNullOrBlank()
            },
            hasRomaji = merged.any {
                !it.romaji.isNullOrBlank() || !it.backgroundLine?.romaji.isNullOrBlank()
            }
        )
    }

    private fun parseWithFormat(
        trackId: String,
        text: String,
        format: LyricFormatHint,
        sourceType: LyricSourceType
    ): ParsedLyrics {
        return when (format) {
            LyricFormatHint.TTML -> WordLyricFormatParsers.parseTtml(trackId, text, sourceType)
            LyricFormatHint.KRC -> WordLyricFormatParsers.parseKrc(trackId, text, sourceType)
            LyricFormatHint.QRC -> WordLyricFormatParsers.parseQrc(trackId, text, sourceType)
            LyricFormatHint.LYS -> WordLyricFormatParsers.parseLys(trackId, text, sourceType)
            LyricFormatHint.YRC -> parseYrc(
                trackId = trackId,
                yrcText = text,
                transText = "",
                romaText = "",
                sourceType = sourceType,
                matchedSongId = null
            )
            LyricFormatHint.ESLRC -> parseLrcBundle(
                trackId = trackId,
                lrcText = text,
                transText = "",
                romaText = "",
                sourceType = sourceType,
                matchedSongId = null,
                formatLabel = "ESLRC"
            )
            LyricFormatHint.LRC,
            LyricFormatHint.AUTO -> parseLrcBundle(
                trackId = trackId,
                lrcText = text,
                transText = "",
                romaText = "",
                sourceType = sourceType,
                matchedSongId = null,
                formatLabel = "LRC"
            )
        }
    }

    private fun detectFormat(text: String): LyricFormatHint {
        val trimmed = text.trimStart()
        val headSample = trimmed.take(4096)

        // 1. TTML XML
        if ((headSample.contains("<tt", ignoreCase = true) || trimmed.contains("</tt>", ignoreCase = true)) &&
            trimmed.contains("<p", ignoreCase = true)
        ) {
            return LyricFormatHint.TTML
        }

        // 2. QRC XML wrapper
        if (headSample.contains("<QrcInfos", ignoreCase = true) ||
            headSample.contains("LyricContent=", ignoreCase = true)
        ) {
            return LyricFormatHint.QRC
        }

        // 3. KRC plain text
        if (DETECT_KRC_LINE_REGEX.containsMatchIn(text)) {
            return LyricFormatHint.KRC
        }

        // 4. YRC word-by-word
        if (DETECT_YRC_LINE_REGEX.containsMatchIn(text)) {
            return LyricFormatHint.YRC
        }

        // 5. QRC plain text (must be checked after YRC because YRC puts (...) before text)
        if (DETECT_QRC_LINE_REGEX.containsMatchIn(text)) {
            return LyricFormatHint.QRC
        }

        // 6. Lyricify Syllable (.lys)
        if (DETECT_LYS_LINE_REGEX.containsMatchIn(text)) {
            return LyricFormatHint.LYS
        }

        return LyricFormatHint.LRC
    }

    private fun tryParseNeteaseJsonExport(
        trackId: String,
        rawText: String,
        sourceType: LyricSourceType
    ): ParsedLyrics? {
        val trimmed = rawText.trim()
        if (!trimmed.startsWith("{") || !trimmed.endsWith("}")) return null
        // Skip single-line credit objects like {"t":0,"c":[{"tx":"..."}]}
        if (!trimmed.contains("\"yrc\"") && !trimmed.contains("\"lrc\"")) return null

        val root = MiniJsonParser.parse(trimmed) as? Map<*, *> ?: return null
        fun extractLyricField(key: String): String {
            return when (val v = root[key]) {
                is String -> v
                is Map<*, *> -> (v["lyric"] as? String).orEmpty()
                else -> ""
            }
        }
        val yrc = extractLyricField("yrc")
        val lrc = extractLyricField("lrc")
        val pureMusic = (root["pureMusic"] as? Boolean == true) || (root["nolyric"] as? Boolean == true)
        if (yrc.isBlank() && lrc.isBlank() && !pureMusic) return null

        val raw = NeteaseLyricRawResult(
            songId = (root["songId"] as? Number)?.toLong() ?: 0L,
            lrc = lrc,
            tlyric = extractLyricField("tlyric"),
            romalrc = extractLyricField("romalrc"),
            yrc = yrc,
            ytlrc = extractLyricField("ytlrc"),
            yromalrc = extractLyricField("yromalrc"),
            isPureMusic = pureMusic
        )
        return parseNeteaseWithSource(
            trackId = trackId,
            raw = raw,
            yrcSourceType = sourceType,
            lrcSourceType = sourceType
        )
    }

    private fun parseYrc(
        trackId: String,
        yrcText: String,
        transText: String,
        romaText: String,
        sourceType: LyricSourceType,
        matchedSongId: Long?
    ): ParsedLyrics {
        val globalOffsetMs = extractOffsetMs(yrcText)
        val credits = mutableListOf<String>()
        val rawLines = mutableListOf<LyricLine>()
        val inlineExtraLrc = StringBuilder()

        for (rawLine in yrcText.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                extractJsonCredit(trimmed)?.let { credits += it }
                continue
            }
            val match = YRC_LINE_REGEX.matchEntire(trimmed)
            if (match == null) {
                if (looksLikeLrcTimedLine(trimmed)) {
                    inlineExtraLrc.appendLine(trimmed)
                }
                continue
            }
            val rawLineStart = match.groupValues[1].toLongOrNull() ?: continue
            val lineStart = (rawLineStart + globalOffsetMs).coerceAtLeast(0L)
            val lineDur = match.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val body = match.groupValues[3]

            val wordMatches = YRC_WORD_TAG_REGEX.findAll(body).toList()
            val parsedWords = if (wordMatches.isNotEmpty()) {
                buildList(wordMatches.size) {
                    for (idx in wordMatches.indices) {
                        val wm = wordMatches[idx]
                        val rawWStart = wm.groupValues[1].toLongOrNull() ?: rawLineStart
                        val wStart = (rawWStart + globalOffsetMs).coerceAtLeast(0L)
                        val wDur = wm.groupValues[2].toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                        val textStart = wm.range.last + 1
                        val textEnd = if (idx + 1 < wordMatches.size) wordMatches[idx + 1].range.first else body.length
                        val wText = body.substring(textStart, textEnd)
                        if (wText.isNotEmpty()) {
                            add(LyricWord(startMs = wStart, durationMs = wDur, text = wText))
                        }
                    }
                }
            } else {
                emptyList()
            }

            val words = normalizeWords(parsedWords)
            val combinedText = if (words.isNotEmpty()) {
                words.joinToString("") { it.text }.trim()
            } else {
                body.trim()
            }
            if (combinedText.isEmpty()) continue

            val endMs = if (lineDur > 0L) {
                lineStart + lineDur
            } else {
                words.lastOrNull()?.let { it.startMs + it.durationMs } ?: (lineStart + 4000L)
            }.coerceAtLeast(lineStart + 200L)

            rawLines += LyricLine(
                startMs = lineStart,
                endMs = endMs,
                text = combinedText,
                words = words
            )
        }

        if (rawLines.isEmpty()) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                credits = credits,
                matchedSongId = matchedSongId,
                formatLabel = "YRC"
            )
        }

        if (isPureMusicLines(rawLines.map { it.text })) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                isPureMusic = true,
                credits = credits,
                matchedSongId = matchedSongId,
                formatLabel = "YRC"
            )
        }

        val sorted = rawLines.sortedBy { it.startMs }
        val (cleanLines, allCredits) = separateLeadingCredits(sorted, credits)

        val transEntries = parseTimedLrcEntries(transText).first
        val romaEntries = parseTimedLrcEntries(romaText).first

        var merged = mergeSecondaryTimelines(
            primary = cleanLines,
            translations = transEntries,
            romajis = romaEntries,
            toleranceMs = 450L
        )

        // Support local `.yrc` files that include inline `[mm:ss.xx]` translation lines
        val extraLrcStr = inlineExtraLrc.toString()
        if (extraLrcStr.isNotBlank()) {
            merged = mergeInlineExtraLrc(merged, extraLrcStr, toleranceMs = 450L)
        }

        return ParsedLyrics(
            trackId = trackId,
            sourceType = sourceType,
            lines = merged,
            isSynced = true,
            isPureMusic = false,
            hasWordTiming = merged.any { it.words.isNotEmpty() },
            hasTranslation = merged.any { !it.translation.isNullOrBlank() },
            hasRomaji = merged.any { !it.romaji.isNullOrBlank() },
            credits = allCredits,
            matchedSongId = matchedSongId,
            formatLabel = "YRC"
        )
    }

    private fun parseLrcBundle(
        trackId: String,
        lrcText: String,
        transText: String,
        romaText: String,
        sourceType: LyricSourceType,
        matchedSongId: Long?,
        formatLabel: String = "LRC"
    ): ParsedLyrics {
        if (lrcText.isBlank()) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                matchedSongId = matchedSongId,
                formatLabel = formatLabel
            )
        }

        val (timedEntries, credits, endMarkers) = parseTimedLrcEntries(lrcText)
        if (timedEntries.isEmpty()) {
            // Check plain unsynced text
            val plainLines = lrcText.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !META_TAG_REGEX.matches(it) && !(it.startsWith("{") && it.endsWith("}")) }
                .toList()
            if (plainLines.isEmpty()) {
                return ParsedLyrics(
                    trackId = trackId,
                    sourceType = sourceType,
                    credits = credits,
                    matchedSongId = matchedSongId,
                    formatLabel = formatLabel
                )
            }
            if (isPureMusicLines(plainLines)) {
                return ParsedLyrics(
                    trackId = trackId,
                    sourceType = sourceType,
                    isPureMusic = true,
                    credits = credits,
                    matchedSongId = matchedSongId,
                    formatLabel = formatLabel
                )
            }
            val unsynced = plainLines.mapIndexed { idx, txt ->
                LyricLine(startMs = idx * 1000L, endMs = (idx + 1) * 1000L, text = txt)
            }
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                lines = unsynced,
                isSynced = false,
                isPureMusic = false,
                credits = credits,
                matchedSongId = matchedSongId,
                formatLabel = formatLabel
            )
        }

        if (isPureMusicLines(timedEntries.map { it.text })) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                isPureMusic = true,
                credits = credits,
                matchedSongId = matchedSongId,
                formatLabel = formatLabel
            )
        }

        // Group same-timestamp lines (supports bilingual single-file LRC & Enhanced LRC)
        val groupedByTime = ArrayList<Pair<LyricLine, Long?>>()
        val sorted = timedEntries.sortedBy { it.startMs }
        var i = 0
        while (i < sorted.size) {
            val current = sorted[i]
            val sameGroup = mutableListOf(current)
            var j = i + 1
            while (j < sorted.size && sorted[j].startMs == current.startMs) {
                if (sameGroup.none { it.text == sorted[j].text }) {
                    sameGroup += sorted[j]
                }
                j++
            }
            // Prefer the entry that carries word timings as the primary line
            val primaryEntry = sameGroup.firstOrNull { it.words.isNotEmpty() } ?: sameGroup[0]
            val secondaryEntry = sameGroup.firstOrNull { it !== primaryEntry }
            groupedByTime += LyricLine(
                startMs = primaryEntry.startMs,
                endMs = primaryEntry.explicitEndMs ?: (primaryEntry.startMs + 5000L),
                text = primaryEntry.text,
                translation = secondaryEntry?.text?.takeIf { it.isNotBlank() && it != primaryEntry.text },
                words = primaryEntry.words
            ) to primaryEntry.explicitEndMs
            i = j
        }

        // Compute realistic endMs using explicit trailing word tag, explicit empty-line markers, or next line start
        val withEndTimes = groupedByTime.mapIndexed { idx, (line, explicitWordEnd) ->
            val nextStart = groupedByTime.getOrNull(idx + 1)?.first?.startMs
            val explicitMarkerEnd = endMarkers.firstOrNull { marker ->
                marker > line.startMs && (nextStart == null || marker <= nextStart)
            }
            val computedEnd = when {
                explicitWordEnd != null && explicitWordEnd > line.startMs -> explicitWordEnd
                explicitMarkerEnd != null -> explicitMarkerEnd
                nextStart != null -> nextStart
                else -> line.startMs + 6000L
            }.coerceAtLeast(line.startMs + 500L)

            val finalizedWords = finalizeEnhancedWords(line.words, computedEnd)
            line.copy(endMs = computedEnd, words = finalizedWords)
        }

        val transEntries = parseTimedLrcEntries(transText).first
        val romaEntries = parseTimedLrcEntries(romaText).first

        val merged = mergeSecondaryTimelines(
            primary = withEndTimes,
            translations = transEntries,
            romajis = romaEntries,
            toleranceMs = 280L
        )

        val hasWordTiming = merged.any { it.words.isNotEmpty() }
        return ParsedLyrics(
            trackId = trackId,
            sourceType = sourceType,
            lines = merged,
            isSynced = true,
            isPureMusic = false,
            hasWordTiming = hasWordTiming,
            hasTranslation = merged.any { !it.translation.isNullOrBlank() },
            hasRomaji = merged.any { !it.romaji.isNullOrBlank() },
            credits = credits,
            matchedSongId = matchedSongId,
            formatLabel = formatLabel
        )
    }

    private fun finalizeEnhancedWords(words: List<LyricWord>, lineEndMs: Long): List<LyricWord> {
        if (words.isEmpty()) return emptyList()
        if (words.none { it.durationMs <= 0L }) return words
        return words.mapIndexed { idx, w ->
            if (w.durationMs > 0L) {
                w
            } else {
                val nextStart = words.getOrNull(idx + 1)?.startMs ?: lineEndMs
                val dur = (nextStart - w.startMs).coerceIn(180L, 4000L)
                w.copy(durationMs = dur)
            }
        }
    }

    private fun parseTimedLrcEntries(
        text: String
    ): Triple<List<RawTimedEntry>, List<String>, List<Long>> {
        if (text.isBlank()) return Triple(emptyList(), emptyList(), emptyList())

        val globalOffsetMs = extractOffsetMs(text)
        val entries = mutableListOf<RawTimedEntry>()
        val credits = mutableListOf<String>()
        val emptyEndMarkers = mutableListOf<Long>()

        for (rawLine in text.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                extractJsonCredit(trimmed)?.let { credits += it }
                continue
            }
            val matches = LRC_TAG_REGEX.findAll(trimmed).toList()
            if (matches.isEmpty()) continue

            // Case 1: Inline bracket Enhanced LRC (ESLyric style), e.g.
            // `[00:12.00]这[00:12.35]是[00:12.70]逐[00:13.05]字[00:13.60]`
            if (isInlineBracketEnhancedLine(trimmed, matches)) {
                parseInlineBracketEnhancedLine(trimmed, matches, globalOffsetMs)?.let { entry ->
                    entries += entry
                }
                continue
            }

            // Case 2: Standard / Angle-bracket Enhanced LRC, e.g.
            // `[00:12.00]<00:12.00>这<00:12.35>是<00:12.70>逐<00:13.05>字<00:13.60>`
            val rawBody = LRC_TAG_REGEX.replace(trimmed, "")
            val hasAngleWordTags = ENHANCED_WORD_TAG_REGEX.containsMatchIn(rawBody)

            if (hasAngleWordTags) {
                val baseTs = parseLrcTagToMs(matches.first(), globalOffsetMs)
                val (parsedWords, explicitEnd) = parseAngleEnhancedWords(rawBody, baseTs, globalOffsetMs)
                val normalizedWords = normalizeWords(parsedWords)
                val cleanText = normalizedWords.joinToString("") { it.text }.trim()
                if (cleanText.isNotEmpty()) {
                    for (m in matches) {
                        val lineTs = parseLrcTagToMs(m, globalOffsetMs)
                        val delta = lineTs - baseTs
                        val shiftedWords = if (delta == 0L) {
                            normalizedWords
                        } else {
                            normalizedWords.map { w ->
                                w.copy(startMs = (w.startMs + delta).coerceAtLeast(0L))
                            }
                        }
                        val shiftedEnd = explicitEnd?.let { (it + delta).coerceAtLeast(lineTs + 100L) }
                        entries += RawTimedEntry(
                            startMs = lineTs,
                            text = cleanText,
                            words = shiftedWords,
                            explicitEndMs = shiftedEnd
                        )
                    }
                }
                continue
            }

            // Case 3: Standard line-synced LRC (supports multi-timestamp repeated lines)
            val lyricText = rawBody.trim()
            for (m in matches) {
                val ts = parseLrcTagToMs(m, globalOffsetMs)
                if (lyricText.isEmpty()) {
                    emptyEndMarkers += ts
                } else {
                    entries += RawTimedEntry(startMs = ts, text = lyricText)
                }
            }
        }

        // Separate leading credit lines at t <= 2000ms if there are many lyrics following
        val filteredCredits = credits.toMutableList()
        if (entries.size > 6) {
            val clean = mutableListOf<RawTimedEntry>()
            for (e in entries) {
                val isLeadingCredit = e.startMs <= 2000L &&
                    CREDIT_LINE_PREFIXES.any { p -> e.text.startsWith(p) } &&
                    (e.text.contains(":") || e.text.contains("："))
                if (isLeadingCredit) {
                    filteredCredits += e.text
                } else {
                    clean += e
                }
            }
            return Triple(clean, filteredCredits, emptyEndMarkers.sorted())
        }

        return Triple(entries, filteredCredits, emptyEndMarkers.sorted())
    }

    /**
     * Distinguishes inline word-by-word bracket LRC (`[00:01.00]A[00:01.40]B[00:02.00]`)
     * from standard multi-timestamp repeated lines (`[00:05.00][01:00.00]Chorus`).
     */
    private fun isInlineBracketEnhancedLine(line: String, matches: List<MatchResult>): Boolean {
        if (matches.size < 2) return false
        for (idx in 0 until matches.lastIndex) {
            val between = line.substring(matches[idx].range.last + 1, matches[idx + 1].range.first)
            if (between.isNotBlank()) return true
        }
        return false
    }

    private fun parseInlineBracketEnhancedLine(
        line: String,
        matches: List<MatchResult>,
        globalOffsetMs: Long
    ): RawTimedEntry? {
        val rawWords = mutableListOf<LyricWord>()
        var explicitEnd: Long? = null

        for (idx in matches.indices) {
            val curStart = parseLrcTagToMs(matches[idx], globalOffsetMs)
            val textStart = matches[idx].range.last + 1
            val textEnd = if (idx + 1 < matches.size) matches[idx + 1].range.first else line.length
            val segment = line.substring(textStart, textEnd)
            val nextStart = if (idx + 1 < matches.size) {
                parseLrcTagToMs(matches[idx + 1], globalOffsetMs)
            } else {
                null
            }

            if (segment.isNotEmpty()) {
                val dur = if (nextStart != null && nextStart > curStart) {
                    (nextStart - curStart).coerceAtLeast(1L)
                } else {
                    0L // filled later from line endMs
                }
                rawWords += LyricWord(startMs = curStart, durationMs = dur, text = segment)
            } else if (idx == matches.lastIndex && rawWords.isNotEmpty()) {
                explicitEnd = curStart
            }
        }

        val normalized = normalizeWords(rawWords)
        val fullText = normalized.joinToString("") { it.text }.trim()
        if (normalized.isEmpty() || fullText.isEmpty()) return null

        val lineStart = normalized.first().startMs
        return RawTimedEntry(
            startMs = lineStart,
            text = fullText,
            words = normalized,
            explicitEndMs = explicitEnd
        )
    }

    private fun parseAngleEnhancedWords(
        body: String,
        lineStartMs: Long,
        globalOffsetMs: Long
    ): Pair<List<LyricWord>, Long?> {
        val matches = ENHANCED_WORD_TAG_REGEX.findAll(body).toList()
        if (matches.isEmpty()) return emptyList<LyricWord>() to null

        val rawWords = mutableListOf<LyricWord>()
        var explicitEnd: Long? = null

        // Support optional leading word before the first `<mm:ss.xx>` tag
        val leadingText = body.substring(0, matches.first().range.first).trimStart()
        if (leadingText.isNotEmpty()) {
            val firstTagMs = parseLrcTagToMs(matches.first(), globalOffsetMs)
            val dur = if (firstTagMs > lineStartMs) (firstTagMs - lineStartMs).coerceAtLeast(1L) else 0L
            rawWords += LyricWord(startMs = lineStartMs, durationMs = dur, text = leadingText)
        }

        for (idx in matches.indices) {
            val curStart = parseLrcTagToMs(matches[idx], globalOffsetMs)
            val textStart = matches[idx].range.last + 1
            val textEnd = if (idx + 1 < matches.size) matches[idx + 1].range.first else body.length
            val segment = body.substring(textStart, textEnd)
            val nextStart = if (idx + 1 < matches.size) {
                parseLrcTagToMs(matches[idx + 1], globalOffsetMs)
            } else {
                null
            }

            if (segment.isNotEmpty()) {
                val dur = if (nextStart != null && nextStart > curStart) {
                    (nextStart - curStart).coerceAtLeast(1L)
                } else {
                    0L // filled later from line endMs
                }
                rawWords += LyricWord(startMs = curStart, durationMs = dur, text = segment)
            } else if (idx == matches.lastIndex && rawWords.isNotEmpty()) {
                explicitEnd = curStart
            }
        }

        return rawWords to explicitEnd
    }

    private fun parseLrcTagToMs(match: MatchResult, globalOffsetMs: Long): Long {
        val mins = match.groupValues[1].toLongOrNull() ?: 0L
        val secs = match.groupValues[2].toLongOrNull() ?: 0L
        val fracRaw = match.groupValues[3]
        val millis = when (fracRaw.length) {
            0 -> 0L
            1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
            2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
            else -> fracRaw.take(3).toLongOrNull() ?: 0L
        }
        return (mins * 60_000L + secs * 1000L + millis + globalOffsetMs).coerceAtLeast(0L)
    }

    internal fun extractOffsetMs(text: String): Long {
        return OFFSET_TAG_REGEX.find(text)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: 0L
    }

    internal fun looksLikeLrcTimedLine(trimmedLine: String): Boolean {
        return LRC_TAG_REGEX.containsMatchIn(trimmedLine)
    }

    /**
     * Merges standalone whitespace tokens onto the previous word's trailing text so FlowRow
     * wraps cleanly without orphaned leading-space tokens on wrapped lines.
     */
    internal fun normalizeWords(words: List<LyricWord>): List<LyricWord> {
        if (words.isEmpty()) return emptyList()
        val result = ArrayList<LyricWord>(words.size)
        for (word in words) {
            if (word.text.isEmpty()) continue
            if (word.text.isBlank()) {
                if (result.isNotEmpty()) {
                    val prev = result.last()
                    if (!prev.text.endsWith(' ')) {
                        result[result.lastIndex] = prev.copy(text = prev.text + " ")
                    }
                }
            } else {
                result += word
            }
        }
        return result
    }

    internal fun separateLeadingCredits(
        lines: List<LyricLine>,
        existingCredits: List<String>
    ): Pair<List<LyricLine>, List<String>> {
        if (lines.size <= 6) return lines to existingCredits
        val credits = existingCredits.toMutableList()
        val clean = ArrayList<LyricLine>(lines.size)
        for (line in lines) {
            val isLeadingCredit = line.startMs <= 2000L &&
                CREDIT_LINE_PREFIXES.any { p -> line.text.startsWith(p) } &&
                (line.text.contains(":") || line.text.contains("："))
            if (isLeadingCredit) {
                credits += line.text
            } else {
                clean += line
            }
        }
        return clean to credits
    }

    internal fun mergeInlineExtraLrc(
        primary: List<LyricLine>,
        extraLrcText: String,
        toleranceMs: Long
    ): List<LyricLine> {
        val entries = parseTimedLrcEntries(extraLrcText).first
        if (entries.isEmpty()) return primary
        return mergeSecondaryTimelines(
            primary = primary,
            translations = entries,
            romajis = emptyList(),
            toleranceMs = toleranceMs
        )
    }

    internal fun isPureMusicTextList(lines: List<String>): Boolean = isPureMusicLines(lines)

    private fun mergeSecondaryTimelines(
        primary: List<LyricLine>,
        translations: List<RawTimedEntry>,
        romajis: List<RawTimedEntry>,
        toleranceMs: Long
    ): List<LyricLine> {
        if (translations.isEmpty() && romajis.isEmpty()) return primary
        val transSorted = translations.sortedBy { it.startMs }
        val romaSorted = romajis.sortedBy { it.startMs }

        return primary.map { line ->
            val matchedTrans = if (line.translation.isNullOrBlank() && transSorted.isNotEmpty()) {
                findNearestEntry(transSorted, line.startMs, toleranceMs)?.text
            } else {
                line.translation
            }
            val matchedRoma = if (line.romaji.isNullOrBlank() && romaSorted.isNotEmpty()) {
                findNearestEntry(romaSorted, line.startMs, toleranceMs)?.text
            } else {
                line.romaji
            }
            line.copy(
                translation = matchedTrans?.takeIf { it.isNotBlank() && it != line.text },
                romaji = matchedRoma?.takeIf { it.isNotBlank() && it != line.text }
            )
        }
    }

    private fun findNearestEntry(
        sorted: List<RawTimedEntry>,
        targetMs: Long,
        toleranceMs: Long
    ): RawTimedEntry? {
        if (sorted.isEmpty()) return null
        var low = 0
        var high = sorted.lastIndex
        while (low < high) {
            val mid = (low + high) ushr 1
            if (sorted[mid].startMs < targetMs) low = mid + 1 else high = mid
        }
        var best: RawTimedEntry? = null
        var bestDiff = Long.MAX_VALUE
        for (idx in (low - 1)..(low + 1)) {
            if (idx !in sorted.indices) continue
            val diff = abs(sorted[idx].startMs - targetMs)
            if (diff <= toleranceMs && diff < bestDiff) {
                bestDiff = diff
                best = sorted[idx]
            }
        }
        return best
    }

    private fun extractJsonCredit(jsonLine: String): String? {
        val sb = StringBuilder()
        for (match in JSON_TX_REGEX.findAll(jsonLine)) {
            val raw = match.groupValues[1]
            sb.append(
                raw.replace("\\\"", "\"")
                    .replace("\\\\", "\\")
                    .replace("\\n", " ")
            )
        }
        return sb.toString().trim().takeIf { it.isNotEmpty() }
    }

    private fun isPureMusicLines(lines: List<String>): Boolean {
        if (lines.isEmpty() || lines.size > 3) return false
        return lines.any { line ->
            val lower = line.lowercase()
            PURE_MUSIC_HINTS.any { hint -> lower.contains(hint) }
        }
    }
}
