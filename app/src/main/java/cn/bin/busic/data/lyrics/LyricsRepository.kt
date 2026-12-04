package cn.bin.busic.data.lyrics

import android.content.Context
import android.net.Uri
import android.util.LruCache
import cn.bin.busic.data.localAudioFile
import cn.bin.busic.data.netease.NeteaseClient
import cn.bin.busic.data.qqmusic.QqMusicCatalog
import cn.bin.busic.model.LyricBinding
import cn.bin.busic.executeWithRetry
import cn.bin.busic.i18n.isUnknownArtistName
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.LyricLine
import cn.bin.busic.model.LyricSourceType
import cn.bin.busic.model.LyricWord
import cn.bin.busic.model.ParsedLyrics
import cn.bin.busic.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import kotlin.math.abs

/**
 * Pure-JVM testable local sidecar lyric resolver supporting rich word-by-word formats
 * (`.ttml`, `.yrc`, `.lys`, `.qrc`, `.krc`, `.eslrc`, `.lrc`) plus companion translation/romaji files.
 */
internal object LocalSidecarLyricsResolver {

    // Priority order: word-by-word formats take precedence over standard `.lrc`
    val PRIMARY_EXTENSIONS = listOf("ttml", "yrc", "lys", "qrc", "krc", "eslrc", "elrc", "lrc")

    val TRANSLATION_SUFFIXES = listOf(".ytlrc", ".tlyric", ".tr.lrc", ".trans.lrc", ".zh.lrc")
    val ROMAJI_SUFFIXES = listOf(".yromalrc", ".romalrc", ".roma.lrc")

    private val ALL_RELEVANT_SUFFIXES: List<String> =
        PRIMARY_EXTENSIONS.map { ".$it" } + TRANSLATION_SUFFIXES + ROMAJI_SUFFIXES

    fun computeSidecarSignature(audioFile: File): String {
        val parent = audioFile.parentFile ?: return ""
        if (!parent.exists() || !parent.isDirectory) return ""
        val baseName = audioFile.nameWithoutExtension
        val prefix = "$baseName."
        val files = parent.listFiles() ?: return ""
        return files
            .asSequence()
            .filter { f ->
                f.isFile &&
                    f.name.startsWith(prefix, ignoreCase = true) &&
                    ALL_RELEVANT_SUFFIXES.any { suffix ->
                        f.name.equals("$baseName$suffix", ignoreCase = true)
                    }
            }
            .sortedBy { it.name.lowercase() }
            .joinToString("|") { "${it.name.lowercase()}:${it.lastModified()}:${it.length()}" }
    }

    fun resolveForAudioFile(trackId: String, audioFile: File): ParsedLyrics? {
        val parent = audioFile.parentFile ?: return null
        if (!parent.exists() || !parent.isDirectory) return null
        val files = parent.listFiles()?.filter { it.isFile }.orEmpty()
        if (files.isEmpty()) return null

        val baseName = audioFile.nameWithoutExtension

        // Find primary lyric candidates in format priority order, always preferring true word-by-word timing
        val primaryCandidates = PRIMARY_EXTENSIONS.mapNotNull { ext ->
            val expectedName = "$baseName.$ext"
            files.firstOrNull { it.name.equals(expectedName, ignoreCase = true) }
        }
        if (primaryCandidates.isEmpty()) return null

        val parsedCandidates = ArrayList<Pair<File, ParsedLyrics>>(primaryCandidates.size)
        var chosenFile: File? = null
        var chosenParsed: ParsedLyrics? = null
        for (candidate in primaryCandidates) {
            val bytes = runCatching { candidate.readBytes() }.getOrNull() ?: continue
            val result = LyricsParser.parseLocalLyricsBytes(
                trackId = trackId,
                bytes = bytes,
                fileExtension = candidate.extension,
                sourceType = LyricSourceType.LOCAL_SIDECAR
            )
            if (result.lines.isNotEmpty() || result.isPureMusic) {
                parsedCandidates += candidate to result
                if (result.hasWordTiming) {
                    chosenFile = candidate
                    chosenParsed = result
                    break
                }
                if (chosenParsed == null) {
                    chosenFile = candidate
                    chosenParsed = result
                }
            }
        }
        val baseParsed = chosenParsed ?: return null
        if (baseParsed.isPureMusic) return baseParsed

        var enriched = baseParsed

        // 1. Merge explicit companion translation / romaji files (e.g. `song.ytlrc`, `song.tr.lrc`, `song.yromalrc`)
        if (!enriched.hasTranslation || !enriched.hasRomaji) {
            val transText = if (!enriched.hasTranslation) {
                findCompanionText(files, baseName, TRANSLATION_SUFFIXES)
            } else {
                ""
            }
            val romaText = if (!enriched.hasRomaji) {
                findCompanionText(files, baseName, ROMAJI_SUFFIXES)
            } else {
                ""
            }
            if (transText.isNotBlank() || romaText.isNotBlank()) {
                enriched = LyricsParser.mergeExternalSecondaryTracks(
                    base = enriched,
                    transText = transText,
                    romaText = romaText,
                    toleranceMs = 450L
                )
            }
        }

        // 2. If primary file still lacks translation/romaji, borrow secondary tracks from other
        // same-name lyric files in the same folder (e.g. a companion bilingual `.lrc` or `.ttml`).
        if (!enriched.hasTranslation || !enriched.hasRomaji) {
            val cachedByPath = parsedCandidates.associate { it.first.absolutePath to it.second }
            for (other in primaryCandidates) {
                if (other.absolutePath == chosenFile?.absolutePath) continue
                if (enriched.hasTranslation && enriched.hasRomaji) break
                val otherParsed = cachedByPath[other.absolutePath] ?: run {
                    val otherBytes = runCatching { other.readBytes() }.getOrNull() ?: return@run null
                    LyricsParser.parseLocalLyricsBytes(
                        trackId = trackId,
                        bytes = otherBytes,
                        fileExtension = other.extension,
                        sourceType = LyricSourceType.LOCAL_SIDECAR
                    )
                } ?: continue
                if (otherParsed.hasTranslation || otherParsed.hasRomaji) {
                    enriched = LyricsParser.mergeExternalSecondaryLines(
                        base = enriched,
                        companion = otherParsed,
                        toleranceMs = 450L
                    )
                }
            }
        }

        return enriched
    }

    private fun findCompanionText(files: List<File>, baseName: String, suffixes: List<String>): String {
        for (suffix in suffixes) {
            val targetName = "$baseName$suffix"
            val match = files.firstOrNull { it.name.equals(targetName, ignoreCase = true) } ?: continue
            val bytes = runCatching { match.readBytes() }.getOrNull() ?: continue
            val text = LyricsParser.decodeSmartCharset(bytes)
            if (text.isNotBlank()) return text
        }
        return ""
    }
}

class LyricsRepository(private val context: Context) {

    companion object {
        private const val CACHE_VERSION = 4
        private const val MIN_MATCH_SCORE_FALLBACK = 45
        private const val MIN_MATCH_SCORE_WORD_UPGRADE = 70
        private const val MAX_WORD_CANDIDATE_PROBES = 3
    }

    private val cacheDir = File(context.cacheDir, "lyrics_cache").apply {
        if (!exists()) mkdirs()
    }
    private val memoryCache = LruCache<String, Pair<String, ParsedLyrics>>(64)

    suspend fun loadLyrics(
        track: AudioTrack,
        binding: LyricBinding? = null,
        forceRefresh: Boolean = false
    ): ParsedLyrics? = withContext(Dispatchers.IO) {
        val cacheKey = buildCacheKey(track.id, binding)
        val companionAudioFile = if (track.source == TrackSource.LOCAL && binding == null) {
            localAudioFile(context, Uri.parse(track.uri))
        } else {
            null
        }
        val localSidecarSig = companionAudioFile?.let(LocalSidecarLyricsResolver::computeSidecarSignature).orEmpty()

        if (!forceRefresh) {
            memoryCache.get(cacheKey)?.let { (cachedSig, cachedLyrics) ->
                if (cachedSig == localSidecarSig) return@withContext cachedLyrics
            }
            readFromDiskCache(cacheKey, expectedLocalSig = localSidecarSig)?.let { cached ->
                memoryCache.put(cacheKey, localSidecarSig to cached)
                return@withContext cached
            }
        }

        if (binding != null) {
            val parsed = if (binding.source == TrackSource.QQ_MUSIC) {
                fetchQqLyrics(track.id, binding.songId)
            } else {
                val raw = executeWithRetry(maxRetries = 2) { NeteaseClient.fetchLyric(binding.songId) }
                LyricsParser.parseNetease(track.id, raw, isMatched = track.neteaseSongId != binding.songId)
            }
            if (parsed.lines.isNotEmpty() || parsed.isPureMusic) {
                saveToCache(cacheKey, localSidecarSig, parsed)
                return@withContext parsed
            }
            return@withContext null
        }

        // 2. Source-specific resolution pipeline
        val resolved: ParsedLyrics? = when (track.source) {
            TrackSource.QQ_MUSIC -> track.qqMusicSongId?.let { fetchQqLyrics(track.id, it) }
            TrackSource.NETEASE -> {
                val songId = track.neteaseSongId ?: track.id.removePrefix("ncm_").toLongOrNull()
                if (songId != null && songId > 0L) {
                    val raw = executeWithRetry(maxRetries = 2) { NeteaseClient.fetchLyric(songId) }
                    LyricsParser.parseNetease(track.id, raw, isMatched = false)
                        .takeIf { it.lines.isNotEmpty() || it.isPureMusic }
                } else {
                    matchFromNetease(track)
                }
            }

            TrackSource.LOCAL -> {
                resolveLocalTrackLyrics(track, companionAudioFile)
            }

            TrackSource.ONLINE -> {
                matchFromNetease(track)
            }
        }

        if (resolved != null && (resolved.lines.isNotEmpty() || resolved.isPureMusic)) {
            saveToCache(cacheKey, localSidecarSig, resolved)
        }
        resolved
    }

    private suspend fun fetchQqLyrics(trackId: String, songId: Long): ParsedLyrics =
        LyricsParser.parseQqMusic(trackId, songId, QqMusicCatalog.fetchLyrics(songId))

    fun clearCacheForTrack(trackId: String, binding: LyricBinding? = null) {
        val key = buildCacheKey(trackId, binding)
        memoryCache.remove(key)
        runCatching { diskFileForKey(key).delete() }
    }

    private fun resolveLocalEmbedded(track: AudioTrack, audioFile: File?): ParsedLyrics? {
        val rawText = EmbeddedLyricsReader.readFromUri(
            context.contentResolver, Uri.parse(track.uri), audioFile?.extension
        ) ?: return null
        return LyricsParser.parseLocalLyrics(
            trackId = track.id,
            rawText = rawText,
            formatHint = LyricFormatHint.AUTO,
            sourceType = LyricSourceType.LOCAL_EMBEDDED
        ).takeIf { it.lines.isNotEmpty() || it.isPureMusic }
    }

    private suspend fun resolveLocalTrackLyrics(track: AudioTrack, audioFile: File?): ParsedLyrics? {
        val sidecar = audioFile?.let { LocalSidecarLyricsResolver.resolveForAudioFile(track.id, it) }
        if (sidecar != null && sidecar.hasWordTiming) {
            return sidecar
        }

        val embedded = resolveLocalEmbedded(track, audioFile)
        if (embedded != null && embedded.hasWordTiming) {
            return if (sidecar != null && (!embedded.hasTranslation || !embedded.hasRomaji)) {
                LyricsParser.mergeExternalSecondaryLines(embedded, sidecar, toleranceMs = 450L)
            } else {
                embedded
            }
        }

        val localFallback = sidecar ?: embedded
        if (localFallback?.isPureMusic == true) {
            return localFallback
        }

        if (localFallback == null) {
            return matchFromNetease(
                track = track,
                minScore = MIN_MATCH_SCORE_FALLBACK,
                requireWordTiming = false
            )
        }

        // Local track only has line-synced/plain lyrics: prefer high-confidence online word-by-word lyrics when available.
        val onlineWord = matchFromNetease(
            track = track,
            minScore = MIN_MATCH_SCORE_WORD_UPGRADE,
            requireWordTiming = true
        )
        if (onlineWord != null && onlineWord.hasWordTiming) {
            return if (!onlineWord.hasTranslation || !onlineWord.hasRomaji) {
                LyricsParser.mergeExternalSecondaryLines(onlineWord, localFallback, toleranceMs = 450L)
            } else {
                onlineWord
            }
        }
        return localFallback
    }

    private suspend fun matchFromNetease(
        track: AudioTrack,
        minScore: Int = MIN_MATCH_SCORE_FALLBACK,
        requireWordTiming: Boolean = false
    ): ParsedLyrics? {
        val cleanTitle = cleanQuerySegment(track.title)
        if (cleanTitle.isBlank()) return null
        val cleanArtist = cleanQuerySegment(track.artist)
            .takeIf { it.isNotBlank() && !isUnknownArtistName(it) }
            .orEmpty()
        val query = if (cleanArtist.isNotEmpty()) "$cleanTitle $cleanArtist" else cleanTitle

        val candidates = runCatching {
            executeWithRetry(maxRetries = 1) { NeteaseClient.searchSongs(query, limit = 10) }
        }.getOrNull().orEmpty()
        if (candidates.isEmpty()) return null

        val ranked = candidates
            .mapNotNull { candidate ->
                val songId = candidate.neteaseSongId ?: return@mapNotNull null
                val score = scoreMatchCandidate(track, candidate, cleanTitle, cleanArtist)
                if (score >= minScore) songId to score else null
            }
            .sortedByDescending { it.second }
            .distinctBy { it.first }
        if (ranked.isEmpty()) return null

        val topScore = ranked.first().second
        val topTierThreshold = maxOf(minScore, topScore - 10)
        val probeIds = ranked
            .filter { it.second >= topTierThreshold }
            .take(MAX_WORD_CANDIDATE_PROBES)
            .map { it.first }

        var firstValid: ParsedLyrics? = null
        for (songId in probeIds) {
            val raw = runCatching {
                executeWithRetry(maxRetries = 1) { NeteaseClient.fetchLyric(songId) }
            }.getOrNull() ?: continue

            val parsed = LyricsParser.parseNetease(
                trackId = track.id,
                raw = raw,
                isMatched = true
            ).takeIf { it.lines.isNotEmpty() || it.isPureMusic } ?: continue

            if (parsed.hasWordTiming) {
                return parsed
            }
            if (firstValid == null) {
                firstValid = parsed
            }
        }

        return if (requireWordTiming) null else firstValid
    }

    private fun scoreMatchCandidate(
        source: AudioTrack,
        candidate: AudioTrack,
        cleanSourceTitle: String,
        cleanSourceArtist: String
    ): Int {
        var score = 0
        val srcTitle = cleanSourceTitle.lowercase()
        val candTitle = cleanQuerySegment(candidate.title).lowercase()

        when {
            srcTitle == candTitle -> score += 55
            candTitle.contains(srcTitle) || srcTitle.contains(candTitle) -> score += 38
        }

        if (cleanSourceArtist.isNotBlank()) {
            val srcArtist = cleanSourceArtist.lowercase()
            val candArtist = cleanQuerySegment(candidate.artist).lowercase()
            when {
                srcArtist == candArtist -> score += 30
                candArtist.contains(srcArtist) || srcArtist.contains(candArtist) -> score += 22
            }
        } else {
            score += 10
        }

        if (source.durationMs > 0L && candidate.durationMs > 0L) {
            val diffSec = abs(source.durationMs - candidate.durationMs) / 1000L
            when {
                diffSec <= 2L -> score += 20
                diffSec <= 6L -> score += 12
                diffSec <= 15L -> score += 4
                diffSec >= 40L -> score -= 20
            }
        }
        return score
    }

    private fun cleanQuerySegment(raw: String): String {
        return raw
            .replace(Regex("""\[[^]]*]"""), " ")
            .replace(Regex("""\((?:feat\.?|ft\.?|flac|hi-res|sq|hq|无损|伴奏)[^)]*\)""", RegexOption.IGNORE_CASE), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
    }

    private fun buildCacheKey(trackId: String, binding: LyricBinding?): String {
        return if (binding != null) {
            if (binding.source == TrackSource.QQ_MUSIC) "${trackId}#bind_qq_${binding.songId}" else "${trackId}#bind_${binding.songId}"
        } else {
            trackId
        }
    }

    private fun diskFileForKey(key: String): File {
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(key.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        return File(cacheDir, "$hash.json")
    }

    private fun serializeLyricLine(line: LyricLine): JSONObject {
        return JSONObject().apply {
            put("s", line.startMs)
            put("e", line.endMs)
            put("t", line.text)
            if (!line.translation.isNullOrBlank()) put("tr", line.translation)
            if (!line.romaji.isNullOrBlank()) put("ro", line.romaji)
            if (line.isDuet) put("duet", true)
            if (line.isBackground) put("bgFlag", true)
            if (line.words.isNotEmpty()) {
                put(
                    "w",
                    JSONArray().apply {
                        line.words.forEach { w ->
                            put(
                                JSONObject().apply {
                                    put("s", w.startMs)
                                    put("d", w.durationMs)
                                    put("t", w.text)
                                }
                            )
                        }
                    }
                )
            }
            line.backgroundLine?.let { bg ->
                put("bg", serializeLyricLine(bg))
            }
        }
    }

    private fun deserializeLyricLine(o: JSONObject): LyricLine {
        val wArr = o.optJSONArray("w")
        val words = if (wArr != null && wArr.length() > 0) {
            buildList(wArr.length()) {
                for (j in 0 until wArr.length()) {
                    val wo = wArr.optJSONObject(j) ?: continue
                    add(
                        LyricWord(
                            startMs = wo.optLong("s", 0L),
                            durationMs = wo.optLong("d", 1L),
                            text = wo.optString("t")
                        )
                    )
                }
            }
        } else {
            emptyList()
        }
        val bgObj = o.optJSONObject("bg")
        return LyricLine(
            startMs = o.optLong("s", 0L),
            endMs = o.optLong("e", 0L),
            text = o.optString("t"),
            translation = o.optString("tr").ifEmpty { null },
            romaji = o.optString("ro").ifEmpty { null },
            words = words,
            isDuet = o.optBoolean("duet", false),
            isBackground = o.optBoolean("bgFlag", false),
            backgroundLine = bgObj?.let { deserializeLyricLine(it) }
        )
    }

    private fun saveToCache(key: String, localSidecarSig: String, lyrics: ParsedLyrics) {
        memoryCache.put(key, localSidecarSig to lyrics)
        runCatching {
            val root = JSONObject().apply {
                put("v", CACHE_VERSION)
                put("localSig", localSidecarSig)
                put("trackId", lyrics.trackId)
                put("sourceType", lyrics.sourceType.name)
                if (!lyrics.formatLabel.isNullOrBlank()) put("fmt", lyrics.formatLabel)
                put("isSynced", lyrics.isSynced)
                put("isPureMusic", lyrics.isPureMusic)
                put("hasWordTiming", lyrics.hasWordTiming)
                put("hasTranslation", lyrics.hasTranslation)
                put("hasRomaji", lyrics.hasRomaji)
                put("matchedSongId", lyrics.matchedSongId ?: -1L)
                put("credits", JSONArray(lyrics.credits))
                put(
                    "lines",
                    JSONArray().apply {
                        lyrics.lines.forEach { line ->
                            put(serializeLyricLine(line))
                        }
                    }
                )
            }
            val target = diskFileForKey(key)
            val tmp = File(cacheDir, "${target.name}.tmp")
            tmp.writeText(root.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                tmp.delete()
            }
        }
    }

    private fun readFromDiskCache(key: String, expectedLocalSig: String): ParsedLyrics? {
        val file = diskFileForKey(key)
        if (!file.exists() || file.length() < 8L) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
            if (root.optInt("v", 1) != CACHE_VERSION) return@runCatching null
            if (root.optString("localSig", "") != expectedLocalSig) return@runCatching null

            val sourceType = runCatching {
                LyricSourceType.valueOf(root.optString("sourceType", LyricSourceType.NETEASE_LRC.name))
            }.getOrDefault(LyricSourceType.NETEASE_LRC)
            val creditsArr = root.optJSONArray("credits") ?: JSONArray()
            val credits = buildList(creditsArr.length()) {
                for (i in 0 until creditsArr.length()) {
                    val s = creditsArr.optString(i)
                    if (s.isNotBlank()) add(s)
                }
            }
            val linesArr = root.optJSONArray("lines") ?: JSONArray()
            val lines = buildList(linesArr.length()) {
                for (i in 0 until linesArr.length()) {
                    val o = linesArr.optJSONObject(i) ?: continue
                    add(deserializeLyricLine(o))
                }
            }
            val matchedId = root.optLong("matchedSongId", -1L).takeIf { it > 0L }
            val formatLabel = root.optString("fmt").ifEmpty { null }
            ParsedLyrics(
                trackId = root.optString("trackId"),
                sourceType = sourceType,
                lines = lines,
                isSynced = root.optBoolean("isSynced", true),
                isPureMusic = root.optBoolean("isPureMusic", false),
                hasWordTiming = root.optBoolean("hasWordTiming", false),
                hasTranslation = root.optBoolean("hasTranslation", false),
                hasRomaji = root.optBoolean("hasRomaji", false),
                credits = credits,
                matchedSongId = matchedId,
                formatLabel = formatLabel
            )
        }.getOrNull()
    }
}
