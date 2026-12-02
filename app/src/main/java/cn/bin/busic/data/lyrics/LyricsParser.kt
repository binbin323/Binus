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

object LyricsParser {

    private val LRC_TAG_REGEX = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]""")
    private val OFFSET_TAG_REGEX = Regex("""\[offset:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val META_TAG_REGEX = Regex("""^\[(ti|ar|al|by|re|ve|length|total|id|hash|sign|qq|offset):.*]$""", RegexOption.IGNORE_CASE)

    // NetEase YRC line: [startMs,durationMs](wordStart,wordDur,0)text...
    private val YRC_LINE_REGEX = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val YRC_WORD_REGEX = Regex("""\((\d+),(\d+)(?:,\d+)?\)([^(]*)""")
    private val JSON_TX_REGEX = Regex(""""tx"\s*:\s*"((?:\\.|[^"\\])*)"""")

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

    private data class RawTimedEntry(
        val startMs: Long,
        val text: String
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
        if (raw.isPureMusic) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = if (isMatched) LyricSourceType.NETEASE_MATCHED else LyricSourceType.NETEASE_LRC,
                isPureMusic = true,
                matchedSongId = raw.songId
            )
        }

        // Prefer YRC word-by-word lyrics when available
        if (raw.yrc.isNotBlank()) {
            val yrcParsed = parseYrc(
                trackId = trackId,
                yrcText = raw.yrc,
                transText = raw.ytlrc.ifBlank { raw.tlyric },
                romaText = raw.yromalrc.ifBlank { raw.romalrc },
                sourceType = if (isMatched) LyricSourceType.NETEASE_MATCHED else LyricSourceType.NETEASE_YRC,
                matchedSongId = raw.songId
            )
            if (yrcParsed.lines.isNotEmpty() || yrcParsed.isPureMusic) {
                return yrcParsed
            }
        }

        // Standard LRC with optional translation & romaji
        return parseLrcBundle(
            trackId = trackId,
            lrcText = raw.lrc,
            transText = raw.tlyric,
            romaText = raw.romalrc,
            sourceType = if (isMatched) LyricSourceType.NETEASE_MATCHED else LyricSourceType.NETEASE_LRC,
            matchedSongId = raw.songId
        )
    }

    fun parseLocalLrc(
        trackId: String,
        rawText: String,
        sourceType: LyricSourceType = LyricSourceType.LOCAL_SIDECAR
    ): ParsedLyrics {
        return parseLrcBundle(
            trackId = trackId,
            lrcText = rawText,
            transText = "",
            romaText = "",
            sourceType = sourceType,
            matchedSongId = null
        )
    }

    fun parseLocalLrcBytes(
        trackId: String,
        bytes: ByteArray,
        sourceType: LyricSourceType = LyricSourceType.LOCAL_SIDECAR
    ): ParsedLyrics {
        return parseLocalLrc(trackId, decodeSmartCharset(bytes), sourceType)
    }

    private fun parseYrc(
        trackId: String,
        yrcText: String,
        transText: String,
        romaText: String,
        sourceType: LyricSourceType,
        matchedSongId: Long?
    ): ParsedLyrics {
        val credits = mutableListOf<String>()
        val rawLines = mutableListOf<LyricLine>()

        for (rawLine in yrcText.lineSequence()) {
            val trimmed = rawLine.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("{") && trimmed.endsWith("}")) {
                extractJsonCredit(trimmed)?.let { credits += it }
                continue
            }
            val match = YRC_LINE_REGEX.matchEntire(trimmed) ?: continue
            val lineStart = match.groupValues[1].toLongOrNull() ?: continue
            val lineDur = match.groupValues[2].toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val body = match.groupValues[3]

            val words = mutableListOf<LyricWord>()
            val textBuilder = StringBuilder()
            for (wm in YRC_WORD_REGEX.findAll(body)) {
                val wStart = wm.groupValues[1].toLongOrNull() ?: lineStart
                val wDur = wm.groupValues[2].toLongOrNull()?.coerceAtLeast(1L) ?: 1L
                val wText = wm.groupValues[3]
                if (wText.isNotEmpty()) {
                    words += LyricWord(startMs = wStart, durationMs = wDur, text = wText)
                    textBuilder.append(wText)
                }
            }
            val combinedText = textBuilder.toString().trim()
            if (combinedText.isEmpty()) continue

            val endMs = if (lineDur > 0L) {
                lineStart + lineDur
            } else {
                words.lastOrNull()?.let { it.startMs + it.durationMs } ?: (lineStart + 4000L)
            }
            rawLines += LyricLine(
                startMs = lineStart,
                endMs = endMs,
                text = combinedText,
                words = words
            )
        }

        if (rawLines.isEmpty()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType, matchedSongId = matchedSongId)
        }

        if (isPureMusicLines(rawLines.map { it.text })) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                isPureMusic = true,
                credits = credits,
                matchedSongId = matchedSongId
            )
        }

        val sorted = rawLines.sortedBy { it.startMs }
        val transEntries = parseTimedLrcEntries(transText).first
        val romaEntries = parseTimedLrcEntries(romaText).first

        val merged = mergeSecondaryTimelines(
            primary = sorted,
            translations = transEntries,
            romajis = romaEntries,
            toleranceMs = 450L
        )

        return ParsedLyrics(
            trackId = trackId,
            sourceType = sourceType,
            lines = merged,
            isSynced = true,
            isPureMusic = false,
            hasWordTiming = merged.any { it.words.isNotEmpty() },
            hasTranslation = merged.any { !it.translation.isNullOrBlank() },
            hasRomaji = merged.any { !it.romaji.isNullOrBlank() },
            credits = credits,
            matchedSongId = matchedSongId
        )
    }

    private fun parseLrcBundle(
        trackId: String,
        lrcText: String,
        transText: String,
        romaText: String,
        sourceType: LyricSourceType,
        matchedSongId: Long?
    ): ParsedLyrics {
        if (lrcText.isBlank()) {
            return ParsedLyrics(trackId = trackId, sourceType = sourceType, matchedSongId = matchedSongId)
        }

        val (timedEntries, credits, endMarkers) = parseTimedLrcEntries(lrcText)
        if (timedEntries.isEmpty()) {
            // Check plain unsynced text
            val plainLines = lrcText.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && !META_TAG_REGEX.matches(it) && !(it.startsWith("{") && it.endsWith("}")) }
                .toList()
            if (plainLines.isEmpty()) {
                return ParsedLyrics(trackId = trackId, sourceType = sourceType, credits = credits, matchedSongId = matchedSongId)
            }
            if (isPureMusicLines(plainLines)) {
                return ParsedLyrics(
                    trackId = trackId,
                    sourceType = sourceType,
                    isPureMusic = true,
                    credits = credits,
                    matchedSongId = matchedSongId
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
                matchedSongId = matchedSongId
            )
        }

        if (isPureMusicLines(timedEntries.map { it.text })) {
            return ParsedLyrics(
                trackId = trackId,
                sourceType = sourceType,
                isPureMusic = true,
                credits = credits,
                matchedSongId = matchedSongId
            )
        }

        // Group same-timestamp lines (supports bilingual single-file LRC)
        val groupedByTime = ArrayList<LyricLine>()
        val sorted = timedEntries.sortedBy { it.startMs }
        var i = 0
        while (i < sorted.size) {
            val current = sorted[i]
            val sameTs = mutableListOf(current.text)
            var j = i + 1
            while (j < sorted.size && sorted[j].startMs == current.startMs) {
                if (sorted[j].text != current.text) {
                    sameTs += sorted[j].text
                }
                j++
            }
            val mainText = sameTs[0]
            val inlineTrans = sameTs.getOrNull(1)
            groupedByTime += LyricLine(
                startMs = current.startMs,
                endMs = current.startMs + 5000L,
                text = mainText,
                translation = inlineTrans
            )
            i = j
        }

        // Compute realistic endMs using next line start or explicit empty-line end markers
        val withEndTimes = groupedByTime.mapIndexed { idx, line ->
            val nextStart = groupedByTime.getOrNull(idx + 1)?.startMs
            val explicitEnd = endMarkers.firstOrNull { marker ->
                marker > line.startMs && (nextStart == null || marker <= nextStart)
            }
            val computedEnd = when {
                explicitEnd != null -> explicitEnd
                nextStart != null -> nextStart
                else -> line.startMs + 6000L
            }.coerceAtLeast(line.startMs + 500L)
            line.copy(endMs = computedEnd)
        }

        val transEntries = parseTimedLrcEntries(transText).first
        val romaEntries = parseTimedLrcEntries(romaText).first

        val merged = mergeSecondaryTimelines(
            primary = withEndTimes,
            translations = transEntries,
            romajis = romaEntries,
            toleranceMs = 280L
        )

        return ParsedLyrics(
            trackId = trackId,
            sourceType = sourceType,
            lines = merged,
            isSynced = true,
            isPureMusic = false,
            hasWordTiming = false,
            hasTranslation = merged.any { !it.translation.isNullOrBlank() },
            hasRomaji = merged.any { !it.romaji.isNullOrBlank() },
            credits = credits,
            matchedSongId = matchedSongId
        )
    }

    private fun parseTimedLrcEntries(
        text: String
    ): Triple<List<RawTimedEntry>, List<String>, List<Long>> {
        if (text.isBlank()) return Triple(emptyList(), emptyList(), emptyList())

        var globalOffsetMs = 0L
        OFFSET_TAG_REGEX.find(text)?.let { m ->
            globalOffsetMs = m.groupValues[1].toLongOrNull() ?: 0L
        }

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

            val lyricText = LRC_TAG_REGEX.replace(trimmed, "").trim()
            for (m in matches) {
                val mins = m.groupValues[1].toLongOrNull() ?: continue
                val secs = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val millis = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val ts = (mins * 60_000L + secs * 1000L + millis + globalOffsetMs).coerceAtLeast(0L)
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
