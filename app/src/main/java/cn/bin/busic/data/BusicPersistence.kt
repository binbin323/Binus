package cn.bin.busic.data

import android.content.Context
import cn.bin.busic.R
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.LyricAlignment
import cn.bin.busic.model.LyricBinding
import cn.bin.busic.model.LyricBackgroundStyle
import cn.bin.busic.model.LyricBottomControlStyle
import cn.bin.busic.model.LyricFontSize
import cn.bin.busic.model.LyricSecondaryMode
import cn.bin.busic.model.LyricsDisplaySettings
import cn.bin.busic.model.NeteaseAccount
import cn.bin.busic.model.NeteaseAlbumMeta
import cn.bin.busic.model.NeteasePlaylistMeta
import cn.bin.busic.model.NeteaseQuality
import cn.bin.busic.model.OnlineSourceConfig
import cn.bin.busic.model.OnlineSourceKind
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.PlaybackSettings
import cn.bin.busic.model.TrackSource
import cn.bin.busic.model.UserPlaylist
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class PersistedPlaybackState(
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrackId: String? = null,
    val positionMs: Long = 0L,
    val playMode: PlayMode = PlayMode.ORDER,
    val updatedAtMs: Long = 0L
) {
    val currentTrack: AudioTrack?
        get() = queue.getOrNull(currentIndex)
            ?: currentTrackId?.let { id -> queue.firstOrNull { it.id == id } }
}

internal const val MAX_PERSISTED_QUEUE_SIZE = 200

internal fun sliceQueueAroundCurrent(
    queue: List<AudioTrack>,
    currentIndex: Int,
    maxSize: Int = MAX_PERSISTED_QUEUE_SIZE
): Pair<List<AudioTrack>, Int> {
    if (queue.isEmpty()) return emptyList<AudioTrack>() to -1
    val safeIndex = currentIndex.coerceIn(0, queue.lastIndex)
    if (queue.size <= maxSize) return queue to safeIndex
    val half = maxSize / 2
    val start = (safeIndex - half).coerceIn(0, queue.size - maxSize)
    val endExclusive = (start + maxSize).coerceAtMost(queue.size)
    return queue.subList(start, endExclusive).toList() to (safeIndex - start)
}

internal fun clampRestoredPositionMs(positionMs: Long, durationMs: Long): Long {
    if (positionMs <= 0L) return 0L
    if (durationMs > 0L) {
        val nearEndThreshold = (durationMs - 1500L).coerceAtLeast(0L)
        if (positionMs >= nearEndThreshold) return 0L
        return positionMs.coerceIn(0L, durationMs)
    }
    return positionMs
}

data class PersistedBusicData(
    val favoriteTrackIds: Set<String> = emptySet(),
    val recentTrackIds: List<String> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    val onlineSources: List<OnlineSourceConfig> = emptyList(),
    val onlineTracks: List<AudioTrack> = emptyList(),
    val playMode: PlayMode = PlayMode.ORDER,
    val settings: PlaybackSettings = PlaybackSettings(),
    val lastTrackId: String? = null,
    val neteaseCookies: Map<String, String> = emptyMap(),
    val neteaseAccount: NeteaseAccount? = null,
    val neteasePlaylists: List<NeteasePlaylistMeta> = emptyList(),
    val neteaseDailySongs: List<AudioTrack> = emptyList(),
    val neteaseLikedSongIds: Set<Long> = emptySet(),
    val neteaseRecommendPlaylists: List<NeteasePlaylistMeta> = emptyList(),
    val neteaseHomeAlbums: List<NeteaseAlbumMeta> = emptyList(),
    val neteasePublicPicks: List<AudioTrack> = emptyList(),
    val neteasePlaylistTracks: Map<Long, List<AudioTrack>> = emptyMap(),
    val neteaseCachedTracks: List<AudioTrack> = emptyList(),
    val qqMusicCachedTracks: List<AudioTrack> = emptyList(),
    val neteaseLibraryTracks: List<AudioTrack> = emptyList(),
    val lyricOffsetsMs: Map<String, Long> = emptyMap(),
    val manualLyricBindings: Map<String, LyricBinding> = emptyMap(),
    val hasCompletedOnboarding: Boolean = false
)

class BusicPersistence internal constructor(filesDir: File) {

    constructor(context: Context) : this(context.filesDir)

    private val stateFile = File(filesDir, "busic_state.json")
    private val playbackFile = File(filesDir, "busic_playback.json")

    companion object {
        private val stateFileLock = Any()
        private val playbackFileLock = Any()
    }

    suspend fun load(): PersistedBusicData = withContext(Dispatchers.IO) {
        val raw = synchronized(stateFileLock) {
            if (!stateFile.exists()) null else runCatching { stateFile.readText(Charsets.UTF_8) }.getOrNull()
        } ?: return@withContext PersistedBusicData()
        runCatching {
            val root = JSONObject(raw)

            val favorites = buildSet {
                val arr = root.optJSONArray("favorites") ?: JSONArray()
                for (i in 0 until arr.length()) add(arr.getString(i))
            }

            val recents = buildList {
                val arr = root.optJSONArray("recents") ?: JSONArray()
                for (i in 0 until arr.length()) add(arr.getString(i))
            }

            val playlists = buildList {
                val arr = root.optJSONArray("playlists") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val ids = buildList {
                        val tArr = o.optJSONArray("trackIds") ?: JSONArray()
                        for (j in 0 until tArr.length()) add(tArr.getString(j))
                    }
                    add(
                        UserPlaylist(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            trackIds = ids,
                            createdAtMs = o.optLong("createdAtMs", 0L)
                        )
                    )
                }
            }

            val sources = buildList {
                val arr = root.optJSONArray("onlineSources") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val kind = runCatching {
                        OnlineSourceKind.valueOf(o.optString("kind", OnlineSourceKind.PLAYLIST_M3U.name))
                    }.getOrDefault(OnlineSourceKind.PLAYLIST_M3U)
                    add(
                        OnlineSourceConfig(
                            id = o.optString("id"),
                            name = o.optString("name"),
                            url = o.optString("url"),
                            kind = kind,
                            trackCount = o.optInt("trackCount", 0),
                            lastSyncedEpochMs = o.optLong("lastSyncedEpochMs", 0L),
                            lastError = o.optString("lastError").ifEmpty { null }
                        )
                    )
                }
            }

            val onlineTracks = buildList {
                val arr = root.optJSONArray("onlineTracks") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    add(
                        AudioTrack(
                            id = o.optString("id"),
                            title = o.optString("title"),
                            artist = o.optString("artist"),
                            album = o.optString("album"),
                            uri = o.optString("uri"),
                            albumArtUri = o.optString("albumArtUri").ifEmpty { null },
                            durationMs = o.optLong("durationMs", 0L),
                            folderName = o.optString("folderName"),
                            folderPath = o.optString("folderPath"),
                            formatBadge = o.optString("formatBadge", AppStrings.get(R.string.common_online, "Online")),
                            isLossless = o.optBoolean("isLossless", false),
                            isHiRes = o.optBoolean("isHiRes", false),
                            source = TrackSource.ONLINE,
                            sourceId = o.optString("sourceId").ifEmpty { null },
                            dateAddedSec = o.optLong("dateAddedSec", 0L)
                        )
                    )
                }
            }

            val playMode = runCatching {
                PlayMode.valueOf(root.optString("playMode", PlayMode.ORDER.name))
            }.getOrDefault(PlayMode.ORDER)

            val settingsObj = root.optJSONObject("settings")
            val neteaseQuality = runCatching {
                NeteaseQuality.valueOf(
                    settingsObj?.optString("neteaseQuality", NeteaseQuality.EXHIGH.name)
                        ?: NeteaseQuality.EXHIGH.name
                )
            }.getOrDefault(NeteaseQuality.EXHIGH)
            val lyricsObj = settingsObj?.optJSONObject("lyrics")
            val lyricsSettings = LyricsDisplaySettings(
                backgroundStyle = runCatching {
                    LyricBackgroundStyle.valueOf(
                        lyricsObj?.optString("backgroundStyle", LyricBackgroundStyle.AMBIENT.name)
                            ?: LyricBackgroundStyle.AMBIENT.name
                    )
                }.getOrDefault(LyricBackgroundStyle.AMBIENT),
                alignment = runCatching {
                    LyricAlignment.valueOf(
                        lyricsObj?.optString("alignment", LyricAlignment.LEFT.name)
                            ?: LyricAlignment.LEFT.name
                    )
                }.getOrDefault(LyricAlignment.LEFT),
                fontSize = runCatching {
                    LyricFontSize.valueOf(
                        lyricsObj?.optString("fontSize", LyricFontSize.STANDARD.name)
                            ?: LyricFontSize.STANDARD.name
                    )
                }.getOrDefault(LyricFontSize.STANDARD),
                secondaryMode = runCatching {
                    LyricSecondaryMode.valueOf(
                        lyricsObj?.optString("secondaryMode", LyricSecondaryMode.TRANSLATION.name)
                            ?: LyricSecondaryMode.TRANSLATION.name
                    )
                }.getOrDefault(LyricSecondaryMode.TRANSLATION),
                bottomControlStyle = runCatching {
                    LyricBottomControlStyle.valueOf(
                        lyricsObj?.optString("bottomControlStyle", LyricBottomControlStyle.FULL.name)
                            ?: LyricBottomControlStyle.FULL.name
                    )
                }.getOrDefault(LyricBottomControlStyle.FULL),
                enableWordKaraoke = lyricsObj?.optBoolean("enableWordKaraoke", true) ?: true,
                enableDepthBlur = lyricsObj?.optBoolean("enableDepthBlur", true) ?: true,
                showCoverPreviewLyric = lyricsObj?.optBoolean("showCoverPreviewLyric", true) ?: true
            )
            val settings = PlaybackSettings(
                pauseOnNoisy = settingsObj?.optBoolean("pauseOnNoisy", true) ?: true,
                handleAudioFocus = settingsObj?.optBoolean("handleAudioFocus", true) ?: true,
                neteaseQuality = neteaseQuality,
                lyricsSettings = lyricsSettings
            )

            val neteaseCookies = buildMap {
                val obj = root.optJSONObject("neteaseCookies")
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optString(k)
                        if (k.isNotEmpty() && v.isNotEmpty()) put(k, v)
                    }
                }
            }

            val neteaseAccount = root.optJSONObject("neteaseAccount")?.let { a ->
                val uid = a.optLong("userId", 0L)
                val nick = a.optString("nickname").trim()
                if (uid > 0L && nick.isNotEmpty()) {
                    NeteaseAccount(
                        userId = uid,
                        nickname = nick,
                        avatarUrl = a.optString("avatarUrl").ifEmpty { null },
                        vipType = a.optInt("vipType", 0)
                    )
                } else null
            }

            val neteasePlaylists = parseNeteasePlaylistsArray(root.optJSONArray("neteasePlaylists"))
            val neteaseDailySongs = parseNeteaseTracksArray(root.optJSONArray("neteaseDailySongs"))
            val neteaseLikedSongIds = buildSet {
                val arr = root.optJSONArray("neteaseLikedSongIds") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val id = arr.optLong(i, 0L)
                    if (id > 0L) add(id)
                }
            }
            val neteaseRecommendPlaylists = parseNeteasePlaylistsArray(root.optJSONArray("neteaseRecommendPlaylists"))
            val neteaseHomeAlbums = buildList {
                val arr = root.optJSONArray("neteaseHomeAlbums") ?: JSONArray()
                for (i in 0 until arr.length()) {
                    val o = arr.optJSONObject(i) ?: continue
                    val id = o.optLong("id", 0L)
                    if (id <= 0L) continue
                    add(
                        NeteaseAlbumMeta(
                            id = id,
                            name = o.optString("name").ifBlank { AppStrings.get(R.string.netease_album_default, "NetEase Album") },
                            artist = o.optString("artist"),
                            coverUrl = o.optString("coverUrl").ifEmpty { null },
                            trackCount = o.optInt("trackCount", 0),
                            badge = o.optString("badge").ifBlank { AppStrings.get(R.string.common_netease, "NetEase") }
                        )
                    )
                }
            }
            val neteasePublicPicks = parseNeteaseTracksArray(root.optJSONArray("neteasePublicPicks"))
            val neteasePlaylistTracks = buildMap {
                val obj = root.optJSONObject("neteasePlaylistTracks")
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val plId = k.toLongOrNull() ?: continue
                        val list = parseNeteaseTracksArray(obj.optJSONArray(k))
                        if (list.isNotEmpty()) put(plId, list)
                    }
                }
            }
            val neteaseCachedTracks = parseNeteaseTracksArray(root.optJSONArray("neteaseCachedTracks"))
            val neteaseLibraryTracks = parseNeteaseTracksArray(root.optJSONArray("neteaseLibraryTracks"))
            val lyricOffsetsMs = buildMap {
                val obj = root.optJSONObject("lyricOffsetsMs")
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val v = obj.optLong(k, 0L)
                        if (k.isNotEmpty() && v != 0L) put(k, v)
                    }
                }
            }
            val manualLyricBindings = buildMap {
                val obj = root.optJSONObject("manualLyricBindings")
                if (obj != null) {
                    val keys = obj.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        val qq = obj.optJSONObject(k)?.takeIf { it.optString("source") == TrackSource.QQ_MUSIC.name }
                        val id = qq?.optLong("songId") ?: obj.optLong(k, 0L)
                        if (k.isNotEmpty() && id > 0L) put(k, LyricBinding(if (qq == null) TrackSource.NETEASE else TrackSource.QQ_MUSIC, id))
                    }
                }
            }

            val lastTrackId = root.optString("lastTrackId").ifEmpty { null }
            val hasCompletedOnboarding = if (root.has("hasCompletedOnboarding")) {
                root.optBoolean("hasCompletedOnboarding", false)
            } else {
                // Existing users upgrading from an older version with persisted history skip first-run onboarding
                favorites.isNotEmpty() ||
                    recents.isNotEmpty() ||
                    playlists.isNotEmpty() ||
                    sources.isNotEmpty() ||
                    neteaseAccount != null ||
                    lastTrackId != null
            }

            PersistedBusicData(
                favoriteTrackIds = favorites,
                recentTrackIds = recents,
                playlists = playlists,
                onlineSources = sources,
                onlineTracks = onlineTracks,
                playMode = playMode,
                settings = settings,
                lastTrackId = lastTrackId,
                neteaseCookies = neteaseCookies,
                neteaseAccount = neteaseAccount,
                neteasePlaylists = neteasePlaylists,
                neteaseDailySongs = neteaseDailySongs,
                neteaseLikedSongIds = neteaseLikedSongIds,
                neteaseRecommendPlaylists = neteaseRecommendPlaylists,
                neteaseHomeAlbums = neteaseHomeAlbums,
                neteasePublicPicks = neteasePublicPicks,
                neteasePlaylistTracks = neteasePlaylistTracks,
                neteaseCachedTracks = neteaseCachedTracks,
                qqMusicCachedTracks = parseAudioTracksArray(root.optJSONArray("qqMusicCachedTracks")),
                neteaseLibraryTracks = neteaseLibraryTracks,
                lyricOffsetsMs = lyricOffsetsMs,
                manualLyricBindings = manualLyricBindings,
                hasCompletedOnboarding = hasCompletedOnboarding
            )
        }.getOrDefault(PersistedBusicData())
    }

    suspend fun save(data: PersistedBusicData) = withContext(Dispatchers.IO) {
        runCatching {
            val root = JSONObject().apply {
                put("favorites", JSONArray(data.favoriteTrackIds.toList()))
                put("recents", JSONArray(data.recentTrackIds.take(50)))
                put(
                    "playlists",
                    JSONArray().apply {
                        data.playlists.forEach { p ->
                            put(
                                JSONObject().apply {
                                    put("id", p.id)
                                    put("name", p.name)
                                    put("trackIds", JSONArray(p.trackIds))
                                    put("createdAtMs", p.createdAtMs)
                                }
                            )
                        }
                    }
                )
                put(
                    "onlineSources",
                    JSONArray().apply {
                        data.onlineSources.forEach { s ->
                            put(
                                JSONObject().apply {
                                    put("id", s.id)
                                    put("name", s.name)
                                    put("url", s.url)
                                    put("kind", s.kind.name)
                                    put("trackCount", s.trackCount)
                                    put("lastSyncedEpochMs", s.lastSyncedEpochMs)
                                    put("lastError", s.lastError.orEmpty())
                                }
                            )
                        }
                    }
                )
                put(
                    "onlineTracks",
                    JSONArray().apply {
                        data.onlineTracks.forEach { t ->
                            put(
                                JSONObject().apply {
                                    put("id", t.id)
                                    put("title", t.title)
                                    put("artist", t.artist)
                                    put("album", t.album)
                                    put("uri", t.uri)
                                    put("albumArtUri", t.albumArtUri.orEmpty())
                                    put("durationMs", t.durationMs)
                                    put("folderName", t.folderName)
                                    put("folderPath", t.folderPath)
                                    put("formatBadge", t.formatBadge)
                                    put("isLossless", t.isLossless)
                                    put("isHiRes", t.isHiRes)
                                    put("sourceId", t.sourceId.orEmpty())
                                    put("dateAddedSec", t.dateAddedSec)
                                }
                            )
                        }
                    }
                )
                put("playMode", data.playMode.name)
                put(
                    "settings",
                    JSONObject().apply {
                        put("pauseOnNoisy", data.settings.pauseOnNoisy)
                        put("handleAudioFocus", data.settings.handleAudioFocus)
                        put("neteaseQuality", data.settings.neteaseQuality.name)
                        put(
                            "lyrics",
                            JSONObject().apply {
                                val ls = data.settings.lyricsSettings
                                put("backgroundStyle", ls.backgroundStyle.name)
                                put("alignment", ls.alignment.name)
                                put("fontSize", ls.fontSize.name)
                                put("secondaryMode", ls.secondaryMode.name)
                                put("bottomControlStyle", ls.bottomControlStyle.name)
                                put("enableWordKaraoke", ls.enableWordKaraoke)
                                put("enableDepthBlur", ls.enableDepthBlur)
                                put("showCoverPreviewLyric", ls.showCoverPreviewLyric)
                            }
                        )
                    }
                )
                put("lastTrackId", data.lastTrackId.orEmpty())
                put(
                    "neteaseCookies",
                    JSONObject().apply {
                        data.neteaseCookies.forEach { (k, v) -> put(k, v) }
                    }
                )
                data.neteaseAccount?.let { a ->
                    put(
                        "neteaseAccount",
                        JSONObject().apply {
                            put("userId", a.userId)
                            put("nickname", a.nickname)
                            put("avatarUrl", a.avatarUrl.orEmpty())
                            put("vipType", a.vipType)
                        }
                    )
                }
                put("neteasePlaylists", serializeNeteasePlaylistsArray(data.neteasePlaylists))
                put("neteaseDailySongs", serializeNeteaseTracksArray(data.neteaseDailySongs.take(60)))
                put("neteaseLikedSongIds", JSONArray(data.neteaseLikedSongIds.take(2000)))
                put("neteaseRecommendPlaylists", serializeNeteasePlaylistsArray(data.neteaseRecommendPlaylists.take(16)))
                put(
                    "neteaseHomeAlbums",
                    JSONArray().apply {
                        data.neteaseHomeAlbums.take(16).forEach { al ->
                            put(
                                JSONObject().apply {
                                    put("id", al.id)
                                    put("name", al.name)
                                    put("artist", al.artist)
                                    put("coverUrl", al.coverUrl.orEmpty())
                                    put("trackCount", al.trackCount)
                                    put("badge", al.badge)
                                }
                            )
                        }
                    }
                )
                put("neteasePublicPicks", serializeNeteaseTracksArray(data.neteasePublicPicks.take(30)))
                put(
                    "neteasePlaylistTracks",
                    JSONObject().apply {
                        data.neteasePlaylistTracks.entries.take(6).forEach { (plId, list) ->
                            if (list.isNotEmpty()) {
                                put(plId.toString(), serializeNeteaseTracksArray(list.take(200)))
                            }
                        }
                    }
                )
                put("neteaseCachedTracks", serializeNeteaseTracksArray(data.neteaseCachedTracks.take(150)))
                put("qqMusicCachedTracks", serializeAudioTracksArray(data.qqMusicCachedTracks.take(50)))
                put("neteaseLibraryTracks", serializeNeteaseTracksArray(data.neteaseLibraryTracks.take(250)))
                put(
                    "lyricOffsetsMs",
                    JSONObject().apply {
                        data.lyricOffsetsMs.entries
                            .filter { it.value != 0L }
                            .take(200)
                            .forEach { (k, v) -> put(k, v) }
                    }
                )
                put(
                    "manualLyricBindings",
                    JSONObject().apply {
                        data.manualLyricBindings.entries
                            .filter { it.value.songId > 0L }
                            .take(200)
                            .forEach { (k, v) ->
                                put(k, if (v.source == TrackSource.QQ_MUSIC) {
                                    JSONObject().put("source", v.source.name).put("songId", v.songId)
                                } else v.songId)
                            }
                    }
                )
                put("hasCompletedOnboarding", data.hasCompletedOnboarding)
            }

            synchronized(stateFileLock) {
                writeAtomically(stateFile, root.toString())
            }
        }
    }

    suspend fun loadLastPlayback(): PersistedPlaybackState? = withContext(Dispatchers.IO) {
        loadLastPlaybackBlocking()
    }

    fun loadLastPlaybackBlocking(): PersistedPlaybackState? = synchronized(playbackFileLock) {
        if (!playbackFile.exists()) return@synchronized null
        runCatching {
            val root = JSONObject(playbackFile.readText(Charsets.UTF_8))
            val queue = parseAudioTracksArray(root.optJSONArray("queue"))
            if (queue.isEmpty()) return@runCatching null

            val savedTrackId = root.optString("currentTrackId").ifEmpty { null }
            val rawIndex = root.optInt("currentIndex", -1)
            val resolvedIndex = when {
                rawIndex in queue.indices && (savedTrackId == null || queue[rawIndex].id == savedTrackId) -> rawIndex
                savedTrackId != null -> queue.indexOfFirst { it.id == savedTrackId }.takeIf { it >= 0 }
                    ?: rawIndex.coerceIn(0, queue.lastIndex)
                else -> rawIndex.coerceIn(0, queue.lastIndex)
            }
            val playMode = runCatching {
                PlayMode.valueOf(root.optString("playMode", PlayMode.ORDER.name))
            }.getOrDefault(PlayMode.ORDER)
            val positionMs = root.optLong("positionMs", 0L).coerceAtLeast(0L)
            val updatedAtMs = root.optLong("updatedAtMs", 0L)

            PersistedPlaybackState(
                queue = queue,
                currentIndex = resolvedIndex,
                currentTrackId = queue[resolvedIndex].id,
                positionMs = positionMs,
                playMode = playMode,
                updatedAtMs = updatedAtMs
            )
        }.getOrNull()
    }

    suspend fun saveLastPlayback(state: PersistedPlaybackState) = withContext(Dispatchers.IO) {
        saveLastPlaybackBlocking(state)
    }

    fun saveLastPlaybackBlocking(state: PersistedPlaybackState) = synchronized(playbackFileLock) {
        runCatching {
            if (state.queue.isEmpty()) {
                if (playbackFile.exists()) playbackFile.delete()
                return@runCatching
            }
            val rawIndex = when {
                state.currentIndex in state.queue.indices -> state.currentIndex
                state.currentTrackId != null -> state.queue.indexOfFirst { it.id == state.currentTrackId }
                    .takeIf { it >= 0 } ?: 0
                else -> 0
            }
            val (slicedQueue, slicedIndex) = sliceQueueAroundCurrent(state.queue, rawIndex)
            if (slicedQueue.isEmpty() || slicedIndex !in slicedQueue.indices) {
                if (playbackFile.exists()) playbackFile.delete()
                return@runCatching
            }
            val currentTrack = slicedQueue[slicedIndex]
            val root = JSONObject().apply {
                put("version", 1)
                put("currentIndex", slicedIndex)
                put("currentTrackId", currentTrack.id)
                put("positionMs", state.positionMs.coerceAtLeast(0L))
                put("playMode", state.playMode.name)
                put("updatedAtMs", state.updatedAtMs.takeIf { it > 0L } ?: System.currentTimeMillis())
                put("queue", serializeAudioTracksArray(slicedQueue))
            }
            writeAtomically(playbackFile, root.toString())
        }
    }

    fun updateLastPlaybackPositionBlocking(
        trackId: String?,
        positionMs: Long,
        playMode: PlayMode? = null,
        fallbackTrack: AudioTrack? = null
    ) = synchronized(playbackFileLock) {
        val cleanPos = positionMs.coerceAtLeast(0L)
        val existing = loadLastPlaybackBlocking()
        val effectiveId = trackId?.takeIf { it.isNotBlank() } ?: fallbackTrack?.id
        if (existing != null) {
            val matchedIndex = effectiveId?.let { id -> existing.queue.indexOfFirst { it.id == id } }
                ?.takeIf { it >= 0 }
            val nextState = when {
                matchedIndex != null -> existing.copy(
                    currentIndex = matchedIndex,
                    currentTrackId = existing.queue[matchedIndex].id,
                    positionMs = cleanPos,
                    playMode = playMode ?: existing.playMode,
                    updatedAtMs = System.currentTimeMillis()
                )
                fallbackTrack != null -> {
                    val updatedQueue = listOf(fallbackTrack) + existing.queue.filterNot { it.id == fallbackTrack.id }
                    existing.copy(
                        queue = updatedQueue,
                        currentIndex = 0,
                        currentTrackId = fallbackTrack.id,
                        positionMs = cleanPos,
                        playMode = playMode ?: existing.playMode,
                        updatedAtMs = System.currentTimeMillis()
                    )
                }
                else -> existing.copy(
                    positionMs = cleanPos,
                    playMode = playMode ?: existing.playMode,
                    updatedAtMs = System.currentTimeMillis()
                )
            }
            saveLastPlaybackBlocking(nextState)
        } else if (fallbackTrack != null) {
            saveLastPlaybackBlocking(
                PersistedPlaybackState(
                    queue = listOf(fallbackTrack),
                    currentIndex = 0,
                    currentTrackId = fallbackTrack.id,
                    positionMs = cleanPos,
                    playMode = playMode ?: PlayMode.ORDER,
                    updatedAtMs = System.currentTimeMillis()
                )
            )
        }
    }

    private fun writeAtomically(destFile: File, content: String) {
        destFile.parentFile?.let { parent ->
            if (!parent.exists()) parent.mkdirs()
        }
        val tmpFile = File(destFile.parentFile, "${destFile.name}.tmp")
        tmpFile.writeText(content, Charsets.UTF_8)
        if (!tmpFile.renameTo(destFile)) {
            if (destFile.exists()) {
                destFile.delete()
            }
            if (!tmpFile.renameTo(destFile)) {
                tmpFile.copyTo(destFile, overwrite = true)
                tmpFile.delete()
            }
        }
    }

    private fun parseAudioTracksArray(arr: JSONArray?): List<AudioTrack> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                parseAudioTrack(o)?.let(::add)
            }
        }
    }

    private fun parseAudioTrack(o: JSONObject): AudioTrack? {
        val id = o.optString("id").trim()
        val uri = o.optString("uri").trim()
        if (id.isEmpty() || uri.isEmpty()) return null
        val source = runCatching {
            TrackSource.valueOf(o.optString("source", TrackSource.LOCAL.name))
        }.getOrDefault(TrackSource.LOCAL)
        val neteaseSongId = o.optLong("neteaseSongId", 0L).takeIf { it > 0L }
        return AudioTrack(
            id = id,
            title = o.optString("title"),
            artist = o.optString("artist"),
            album = o.optString("album"),
            uri = uri,
            albumArtUri = o.optString("albumArtUri").ifEmpty { null },
            durationMs = o.optLong("durationMs", 0L),
            folderName = o.optString("folderName"),
            folderPath = o.optString("folderPath"),
            formatBadge = o.optString("formatBadge", AppStrings.get(R.string.common_audio, "Audio")),
            isLossless = o.optBoolean("isLossless", false),
            isHiRes = o.optBoolean("isHiRes", false),
            source = source,
            sourceId = o.optString("sourceId").ifEmpty { null },
            neteaseSongId = neteaseSongId,
            dateAddedSec = o.optLong("dateAddedSec", 0L)
        )
    }

    private fun serializeAudioTracksArray(tracks: List<AudioTrack>): JSONArray = JSONArray().apply {
        tracks.forEach { t ->
            put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("uri", t.uri)
                    put("albumArtUri", t.albumArtUri.orEmpty())
                    put("durationMs", t.durationMs)
                    put("folderName", t.folderName)
                    put("folderPath", t.folderPath)
                    put("formatBadge", t.formatBadge)
                    put("isLossless", t.isLossless)
                    put("isHiRes", t.isHiRes)
                    put("source", t.source.name)
                    put("sourceId", t.sourceId.orEmpty())
                    if (t.neteaseSongId != null && t.neteaseSongId > 0L) {
                        put("neteaseSongId", t.neteaseSongId)
                    }
                    put("dateAddedSec", t.dateAddedSec)
                }
            )
        }
    }

    private fun parseNeteasePlaylistsArray(arr: JSONArray?): List<NeteasePlaylistMeta> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optLong("id", 0L)
                if (id <= 0L) continue
                add(
                    NeteasePlaylistMeta(
                        id = id,
                        name = o.optString("name").ifBlank { AppStrings.get(R.string.netease_playlist_default, "NetEase Playlist") },
                        coverUrl = o.optString("coverUrl").ifEmpty { null },
                        trackCount = o.optInt("trackCount", 0),
                        creatorName = o.optString("creatorName"),
                        isLikedPlaylist = o.optBoolean("isLikedPlaylist", false),
                        isCreatedByUser = o.optBoolean("isCreatedByUser", true)
                    )
                )
            }
        }
    }

    private fun serializeNeteasePlaylistsArray(list: List<NeteasePlaylistMeta>): JSONArray = JSONArray().apply {
        list.forEach { pl ->
            put(
                JSONObject().apply {
                    put("id", pl.id)
                    put("name", pl.name)
                    put("coverUrl", pl.coverUrl.orEmpty())
                    put("trackCount", pl.trackCount)
                    put("creatorName", pl.creatorName)
                    put("isLikedPlaylist", pl.isLikedPlaylist)
                    put("isCreatedByUser", pl.isCreatedByUser)
                }
            )
        }
    }

    private fun parseNeteaseTracksArray(arr: JSONArray?): List<AudioTrack> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val songId = o.optLong("neteaseSongId", 0L).takeIf { it > 0L } ?: continue
                add(
                    AudioTrack(
                        id = o.optString("id").ifBlank { "ncm_$songId" },
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        uri = o.optString("uri").ifBlank { "netease://song/$songId" },
                        albumArtUri = o.optString("albumArtUri").ifEmpty { null },
                        durationMs = o.optLong("durationMs", 0L),
                        folderName = o.optString("folderName", AppStrings.get(R.string.common_netease_music, "NetEase Cloud Music")),
                        folderPath = o.optString("folderPath"),
                        formatBadge = o.optString("formatBadge", "HQ"),
                        isLossless = o.optBoolean("isLossless", false),
                        isHiRes = o.optBoolean("isHiRes", false),
                        source = TrackSource.NETEASE,
                        sourceId = o.optString("sourceId").ifEmpty { null },
                        neteaseSongId = songId,
                        dateAddedSec = o.optLong("dateAddedSec", 0L)
                    )
                )
            }
        }
    }

    private fun serializeNeteaseTracksArray(tracks: List<AudioTrack>): JSONArray = JSONArray().apply {
        tracks.forEach { t ->
            val songId = t.neteaseSongId ?: return@forEach
            put(
                JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("artist", t.artist)
                    put("album", t.album)
                    put("uri", t.uri)
                    put("albumArtUri", t.albumArtUri.orEmpty())
                    put("durationMs", t.durationMs)
                    put("folderName", t.folderName)
                    put("folderPath", t.folderPath)
                    put("formatBadge", t.formatBadge)
                    put("isLossless", t.isLossless)
                    put("isHiRes", t.isHiRes)
                    put("sourceId", t.sourceId.orEmpty())
                    put("neteaseSongId", songId)
                    put("dateAddedSec", t.dateAddedSec)
                }
            )
        }
    }
}
