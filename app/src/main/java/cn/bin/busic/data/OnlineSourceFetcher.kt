package cn.bin.busic.data

import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.OnlineSourceConfig
import cn.bin.busic.model.OnlineSourceKind
import cn.bin.busic.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.security.MessageDigest

data class OnlineFetchResult(
    val source: OnlineSourceConfig,
    val tracks: List<AudioTrack>,
    val errorMessage: String? = null
)

class OnlineSourceFetcher {

    suspend fun fetchSource(source: OnlineSourceConfig): OnlineFetchResult = withContext(Dispatchers.IO) {
        val normalizedUrl = source.url.trim()
        if (!normalizedUrl.startsWith("http://") && !normalizedUrl.startsWith("https://")) {
            return@withContext OnlineFetchResult(
                source = source.copy(lastError = "请输入以 http:// 或 https:// 开头的地址"),
                tracks = emptyList(),
                errorMessage = "请输入以 http:// 或 https:// 开头的地址"
            )
        }

        if (source.kind == OnlineSourceKind.DIRECT_AUDIO || looksLikeDirectAudioUrl(normalizedUrl)) {
            val track = buildDirectTrack(source, normalizedUrl)
            return@withContext OnlineFetchResult(
                source = source.copy(
                    kind = OnlineSourceKind.DIRECT_AUDIO,
                    trackCount = 1,
                    lastSyncedEpochMs = System.currentTimeMillis(),
                    lastError = null
                ),
                tracks = listOf(track)
            )
        }

        runCatching {
            val connection = (URL(normalizedUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10_000
                readTimeout = 15_000
                instanceFollowRedirects = true
                requestMethod = "GET"
                setRequestProperty("User-Agent", "Busic/1.0")
            }
            try {
                val code = connection.responseCode
                if (code !in 200..299) {
                    error("HTTP $code")
                }
                val contentType = connection.contentType.orEmpty().lowercase()
                if (contentType.startsWith("audio/")) {
                    val track = buildDirectTrack(source, normalizedUrl)
                    return@runCatching OnlineFetchResult(
                        source = source.copy(
                            kind = OnlineSourceKind.DIRECT_AUDIO,
                            trackCount = 1,
                            lastSyncedEpochMs = System.currentTimeMillis(),
                            lastError = null
                        ),
                        tracks = listOf(track)
                    )
                }

                val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }.trim()
                val tracks = when {
                    source.kind == OnlineSourceKind.JSON_FEED || body.startsWith("[") || body.startsWith("{") ->
                        parseJsonFeed(body, source, normalizedUrl)
                    else ->
                        parseM3uPlaylist(body, source, normalizedUrl)
                }

                if (tracks.isEmpty()) {
                    error("未解析到可播放的音频地址")
                }

                OnlineFetchResult(
                    source = source.copy(
                        trackCount = tracks.size,
                        lastSyncedEpochMs = System.currentTimeMillis(),
                        lastError = null
                    ),
                    tracks = tracks
                )
            } finally {
                connection.disconnect()
            }
        }.getOrElse { throwable ->
            val msg = throwable.message?.take(80) ?: "网络连接失败"
            OnlineFetchResult(
                source = source.copy(lastError = msg),
                tracks = emptyList(),
                errorMessage = msg
            )
        }
    }

    private fun parseM3uPlaylist(
        content: String,
        source: OnlineSourceConfig,
        baseUrl: String
    ): List<AudioTrack> {
        val tracks = mutableListOf<AudioTrack>()
        var pendingDurationSec = 0L
        var pendingTitle = ""
        var pendingArtist = ""

        content.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty()) return@forEach
            if (line.startsWith("#EXTINF:", ignoreCase = true)) {
                val meta = line.substringAfter(':')
                val durationPart = meta.substringBefore(',').substringBefore(' ').trim()
                pendingDurationSec = durationPart.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val label = meta.substringAfter(',', "").trim()
                if (label.contains(" - ")) {
                    pendingArtist = label.substringBefore(" - ").trim()
                    pendingTitle = label.substringAfter(" - ").trim()
                } else {
                    pendingTitle = label
                    pendingArtist = ""
                }
            } else if (!line.startsWith("#")) {
                val resolvedUrl = resolveUrl(baseUrl, line)
                if (resolvedUrl.startsWith("http://") || resolvedUrl.startsWith("https://")) {
                    val format = inferFormatFromUrl(resolvedUrl)
                    val fallbackName = extractFilename(resolvedUrl)
                    tracks += AudioTrack(
                        id = "online_${stableHash("${source.id}|$resolvedUrl")}",
                        title = pendingTitle.ifEmpty { fallbackName },
                        artist = pendingArtist.ifEmpty { source.name },
                        album = source.name,
                        uri = resolvedUrl,
                        durationMs = pendingDurationSec * 1000L,
                        folderName = source.name,
                        folderPath = source.url,
                        formatBadge = format.first,
                        isLossless = format.second,
                        isHiRes = format.second,
                        source = TrackSource.ONLINE,
                        sourceId = source.id,
                        dateAddedSec = System.currentTimeMillis() / 1000L
                    )
                }
                pendingDurationSec = 0L
                pendingTitle = ""
                pendingArtist = ""
            }
        }
        return tracks
    }

    private fun parseJsonFeed(
        body: String,
        source: OnlineSourceConfig,
        baseUrl: String
    ): List<AudioTrack> {
        val array: JSONArray = if (body.startsWith("[")) {
            JSONArray(body)
        } else {
            val root = JSONObject(body)
            root.optJSONArray("tracks")
                ?: root.optJSONArray("songs")
                ?: root.optJSONArray("items")
                ?: root.optJSONArray("data")
                ?: JSONArray()
        }

        val tracks = mutableListOf<AudioTrack>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val rawUrl = obj.optString("url")
                .ifEmpty { obj.optString("src") }
                .ifEmpty { obj.optString("streamUrl") }
                .trim()
            if (rawUrl.isEmpty()) continue
            val resolved = resolveUrl(baseUrl, rawUrl)
            val format = inferFormatFromUrl(resolved)
            val title = obj.optString("title")
                .ifEmpty { obj.optString("name") }
                .ifEmpty { extractFilename(resolved) }
            val artist = obj.optString("artist")
                .ifEmpty { obj.optString("author") }
                .ifEmpty { source.name }
            val album = obj.optString("album").ifEmpty { source.name }
            val durationRaw = obj.optLong("durationMs", -1L).let { ms ->
                if (ms >= 0L) ms else obj.optLong("duration", 0L) * 1000L
            }
            val badge = obj.optString("format").ifEmpty { format.first }

            tracks += AudioTrack(
                id = "online_${stableHash("${source.id}|$resolved")}",
                title = title,
                artist = artist,
                album = album,
                uri = resolved,
                albumArtUri = obj.optString("cover").ifEmpty { obj.optString("artwork") }.ifEmpty { null },
                durationMs = durationRaw.coerceAtLeast(0L),
                folderName = source.name,
                folderPath = source.url,
                formatBadge = badge,
                isLossless = format.second || badge.contains("FLAC", true) || badge.contains("DSD", true),
                isHiRes = format.second || badge.contains("HI-RES", true) || badge.contains("FLAC", true),
                source = TrackSource.ONLINE,
                sourceId = source.id,
                dateAddedSec = System.currentTimeMillis() / 1000L
            )
        }
        return tracks
    }

    private fun buildDirectTrack(source: OnlineSourceConfig, url: String): AudioTrack {
        val format = inferFormatFromUrl(url)
        return AudioTrack(
            id = "online_${stableHash("${source.id}|$url")}",
            title = source.name.ifBlank { extractFilename(url) },
            artist = "在线曲库",
            album = source.name.ifBlank { "在线单曲" },
            uri = url,
            durationMs = 0L,
            folderName = "在线直链",
            folderPath = url,
            formatBadge = format.first,
            isLossless = format.second,
            isHiRes = format.second,
            source = TrackSource.ONLINE,
            sourceId = source.id,
            dateAddedSec = System.currentTimeMillis() / 1000L
        )
    }

    private fun looksLikeDirectAudioUrl(url: String): Boolean {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        return listOf(".mp3", ".flac", ".wav", ".m4a", ".aac", ".ogg", ".opus", ".alac", ".dsf")
            .any { clean.endsWith(it) }
    }

    private fun inferFormatFromUrl(url: String): Pair<String, Boolean> {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            clean.endsWith(".flac") -> "FLAC" to true
            clean.endsWith(".wav") -> "WAV" to true
            clean.endsWith(".dsf") || clean.endsWith(".dff") -> "DSD" to true
            clean.endsWith(".alac") -> "ALAC" to true
            clean.endsWith(".m4a") || clean.endsWith(".aac") -> "AAC" to false
            clean.endsWith(".opus") -> "OPUS" to false
            clean.endsWith(".ogg") -> "OGG" to false
            clean.endsWith(".mp3") -> "MP3" to false
            else -> "在线" to false
        }
    }

    private fun resolveUrl(baseUrl: String, target: String): String {
        return runCatching {
            URI(baseUrl).resolve(target).toString()
        }.getOrDefault(target)
    }

    private fun extractFilename(url: String): String {
        val raw = url.substringBefore('?').substringBefore('#').substringAfterLast('/')
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        return decoded.substringBeforeLast('.').ifBlank { "在线音频" }
    }

    private fun stableHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}
