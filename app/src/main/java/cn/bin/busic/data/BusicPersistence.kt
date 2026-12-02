package cn.bin.busic.data

import android.content.Context
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.LyricAlignment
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
    val neteaseLibraryTracks: List<AudioTrack> = emptyList(),
    val lyricOffsetsMs: Map<String, Long> = emptyMap(),
    val manualLyricBindings: Map<String, Long> = emptyMap()
)

class BusicPersistence(context: Context) {

    private val stateFile = File(context.filesDir, "busic_state.json")

    suspend fun load(): PersistedBusicData = withContext(Dispatchers.IO) {
        if (!stateFile.exists()) return@withContext PersistedBusicData()
        runCatching {
            val root = JSONObject(stateFile.readText(Charsets.UTF_8))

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
                            formatBadge = o.optString("formatBadge", "在线"),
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
                            name = o.optString("name").ifBlank { "网易云专辑" },
                            artist = o.optString("artist"),
                            coverUrl = o.optString("coverUrl").ifEmpty { null },
                            trackCount = o.optInt("trackCount", 0),
                            badge = o.optString("badge").ifBlank { "网易云" }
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
                        val v = obj.optLong(k, 0L)
                        if (k.isNotEmpty() && v > 0L) put(k, v)
                    }
                }
            }

            PersistedBusicData(
                favoriteTrackIds = favorites,
                recentTrackIds = recents,
                playlists = playlists,
                onlineSources = sources,
                onlineTracks = onlineTracks,
                playMode = playMode,
                settings = settings,
                lastTrackId = root.optString("lastTrackId").ifEmpty { null },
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
                neteaseLibraryTracks = neteaseLibraryTracks,
                lyricOffsetsMs = lyricOffsetsMs,
                manualLyricBindings = manualLyricBindings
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
                            .filter { it.value > 0L }
                            .take(200)
                            .forEach { (k, v) -> put(k, v) }
                    }
                )
            }

            val tmpFile = File(stateFile.parentFile, "${stateFile.name}.tmp")
            tmpFile.writeText(root.toString(), Charsets.UTF_8)
            tmpFile.renameTo(stateFile)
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
                        name = o.optString("name").ifBlank { "网易云歌单" },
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
                        folderName = o.optString("folderName", "网易云音乐"),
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
