package cn.bin.busic.data.lyrics

import android.content.Context
import android.net.Uri
import android.util.LruCache
import cn.bin.busic.data.netease.NeteaseClient
import cn.bin.busic.executeWithRetry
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

class LyricsRepository(context: Context) {

    private val cacheDir = File(context.cacheDir, "lyrics_cache").apply {
        if (!exists()) mkdirs()
    }
    private val memoryCache = LruCache<String, ParsedLyrics>(64)

    suspend fun loadLyrics(
        track: AudioTrack,
        manualBoundSongId: Long? = null,
        forceRefresh: Boolean = false
    ): ParsedLyrics? = withContext(Dispatchers.IO) {
        val cacheKey = buildCacheKey(track.id, manualBoundSongId)

        if (!forceRefresh) {
            memoryCache.get(cacheKey)?.let { return@withContext it }
            readFromDiskCache(cacheKey)?.let { cached ->
                memoryCache.put(cacheKey, cached)
                return@withContext cached
            }
        }

        // 1. User manually bound a NetEase song ID
        if (manualBoundSongId != null && manualBoundSongId > 0L) {
            val raw = executeWithRetry(maxRetries = 2) {
                NeteaseClient.fetchLyric(manualBoundSongId)
            }
            val parsed = LyricsParser.parseNetease(
                trackId = track.id,
                raw = raw,
                isMatched = track.neteaseSongId != manualBoundSongId
            )
            if (parsed.lines.isNotEmpty() || parsed.isPureMusic) {
                saveToCache(cacheKey, parsed)
                return@withContext parsed
            }
            return@withContext null
        }

        // 2. Source-specific resolution pipeline
        val resolved: ParsedLyrics? = when (track.source) {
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
                resolveLocalSidecar(track)
                    ?: resolveLocalEmbedded(track)
                    ?: matchFromNetease(track)
            }

            TrackSource.ONLINE -> {
                matchFromNetease(track)
            }
        }

        if (resolved != null && (resolved.lines.isNotEmpty() || resolved.isPureMusic)) {
            saveToCache(cacheKey, resolved)
        }
        resolved
    }

    fun clearCacheForTrack(trackId: String, manualBoundSongId: Long? = null) {
        val key = buildCacheKey(trackId, manualBoundSongId)
        memoryCache.remove(key)
        runCatching { diskFileForKey(key).delete() }
    }

    private fun resolveLocalSidecar(track: AudioTrack): ParsedLyrics? {
        if (!track.uri.startsWith("file://")) return null
        val path = Uri.parse(track.uri).path ?: return null
        val audioFile = File(path)
        val parent = audioFile.parentFile ?: return null
        if (!parent.exists() || !parent.isDirectory) return null

        val baseName = audioFile.nameWithoutExtension
        val direct = File(parent, "$baseName.lrc")
        val targetFile = if (direct.exists() && direct.isFile) {
            direct
        } else {
            parent.listFiles()?.firstOrNull { candidate ->
                candidate.isFile &&
                    candidate.extension.equals("lrc", ignoreCase = true) &&
                    candidate.nameWithoutExtension.equals(baseName, ignoreCase = true)
            }
        } ?: return null

        val bytes = runCatching { targetFile.readBytes() }.getOrNull() ?: return null
        return LyricsParser.parseLocalLrcBytes(
            trackId = track.id,
            bytes = bytes,
            sourceType = LyricSourceType.LOCAL_SIDECAR
        ).takeIf { it.lines.isNotEmpty() || it.isPureMusic }
    }

    private fun resolveLocalEmbedded(track: AudioTrack): ParsedLyrics? {
        if (!track.uri.startsWith("file://")) return null
        val path = Uri.parse(track.uri).path ?: return null
        val file = File(path)
        val rawText = EmbeddedLyricsReader.readFromFile(file) ?: return null
        return LyricsParser.parseLocalLrc(
            trackId = track.id,
            rawText = rawText,
            sourceType = LyricSourceType.LOCAL_EMBEDDED
        ).takeIf { it.lines.isNotEmpty() || it.isPureMusic }
    }

    private suspend fun matchFromNetease(track: AudioTrack): ParsedLyrics? {
        val cleanTitle = cleanQuerySegment(track.title)
        if (cleanTitle.isBlank()) return null
        val cleanArtist = cleanQuerySegment(track.artist)
            .takeIf { it.isNotBlank() && it != "未知歌手" }
            .orEmpty()
        val query = if (cleanArtist.isNotEmpty()) "$cleanTitle $cleanArtist" else cleanTitle

        val candidates = runCatching {
            executeWithRetry(maxRetries = 1) { NeteaseClient.searchSongs(query, limit = 10) }
        }.getOrNull().orEmpty()
        if (candidates.isEmpty()) return null

        val best = candidates
            .mapNotNull { candidate ->
                val songId = candidate.neteaseSongId ?: return@mapNotNull null
                val score = scoreMatchCandidate(track, candidate, cleanTitle, cleanArtist)
                if (score >= 45) songId to score else null
            }
            .maxByOrNull { it.second }
            ?.first ?: return null

        val raw = runCatching {
            executeWithRetry(maxRetries = 1) { NeteaseClient.fetchLyric(best) }
        }.getOrNull() ?: return null

        return LyricsParser.parseNetease(
            trackId = track.id,
            raw = raw,
            isMatched = true
        ).takeIf { it.lines.isNotEmpty() || it.isPureMusic }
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

    private fun buildCacheKey(trackId: String, manualBoundSongId: Long?): String {
        return if (manualBoundSongId != null && manualBoundSongId > 0L) {
            "${trackId}#bind_${manualBoundSongId}"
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

    private fun saveToCache(key: String, lyrics: ParsedLyrics) {
        memoryCache.put(key, lyrics)
        runCatching {
            val root = JSONObject().apply {
                put("trackId", lyrics.trackId)
                put("sourceType", lyrics.sourceType.name)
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
                            put(
                                JSONObject().apply {
                                    put("s", line.startMs)
                                    put("e", line.endMs)
                                    put("t", line.text)
                                    if (!line.translation.isNullOrBlank()) put("tr", line.translation)
                                    if (!line.romaji.isNullOrBlank()) put("ro", line.romaji)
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
                                }
                            )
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

    private fun readFromDiskCache(key: String): ParsedLyrics? {
        val file = diskFileForKey(key)
        if (!file.exists() || file.length() < 8L) return null
        return runCatching {
            val root = JSONObject(file.readText(Charsets.UTF_8))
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
                    add(
                        LyricLine(
                            startMs = o.optLong("s", 0L),
                            endMs = o.optLong("e", 0L),
                            text = o.optString("t"),
                            translation = o.optString("tr").ifEmpty { null },
                            romaji = o.optString("ro").ifEmpty { null },
                            words = words
                        )
                    )
                }
            }
            val matchedId = root.optLong("matchedSongId", -1L).takeIf { it > 0L }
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
                matchedSongId = matchedId
            )
        }.getOrNull()
    }
}
