package cn.bin.busic.data.qqmusic

import android.net.Uri
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.TrackSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.math.BigInteger
import java.util.Base64
import java.util.UUID
import kotlin.random.Random

internal data class QqMusicLyric(val text: String, val translation: String, val romaji: String)

internal data class QqMusicPlaylist(val directoryId: Int, val id: Long, val name: String, val count: Int) {
    val isLiked: Boolean get() = directoryId == LIKED_DIRECTORY

    companion object {
        const val LIKED_DIRECTORY = 201
    }
}

internal object QqMusicCatalog {
    suspend fun searchSongs(query: String, limit: Int): List<AudioTrack> {
        val id = BigInteger.valueOf(Random.nextLong(1, 21)).shiftLeft(54)
            .add(BigInteger.valueOf(Random.nextLong(4_194_305)).shiftLeft(32))
            .add(BigInteger.valueOf(System.currentTimeMillis() % 86_400_000L))
        val params = JSONObject()
            .put("search_id", id.toString()).put("remoteplace", "search.android.keyboard")
            .put("query", query).put("page_num", 1).put("num_per_page", limit)
            .put("search_type", 0).put("highlight", 0).put("nqc_flag", 0).put("page_id", 1).put("grp", 1)
        val result = QqMusicClient.musicRequest(
            null, "music.search.SearchCgiService", "DoSearchForQQMusicLite", params, search = true
        )
        return result.optJSONObject("body")?.optJSONArray("item_song").objects()
            .mapNotNull(::parseSong).distinctBy { it.id }.toList()
    }

    suspend fun resolveSongUrl(uri: Uri, session: QqMusicSession?): String? {
        val mid = uri.lastPathSegment?.takeIf { it.matches(MUSIC_ID) } ?: return null
        val mediaMid = uri.getQueryParameter("mediaMid")?.takeIf { it.matches(MUSIC_ID) }
        val songType = (uri.getQueryParameter("type")?.toIntOrNull() ?: 0).takeUnless { it == 1 } ?: 0
        val accountId = session?.account?.id.orEmpty()
        val gtk = QqMusicClient.hash33(session?.musicKey.orEmpty(), 5381)
        val comm = JSONObject().put("uin", accountId).put("format", "json").put("ct", 24).put("cv", 4747474)
            .put("platform", "yqq.json").put("chid", "0").put("g_tk", gtk).put("g_tk_new_20200303", gtk)
            .put("inCharset", "utf-8").put("outCharset", "utf-8").put("notice", 0).put("needNewCode", 1)
        val candidates = listOf("M800" to "mp3", "M500" to "mp3", "C400" to "m4a")
        val filenames = candidates.map { (prefix, ext) -> "$prefix${mediaMid ?: "$mid$mid"}.$ext" }
        val request = JSONObject().put("guid", UUID.randomUUID().toString().replace("-", ""))
            .put("songmid", JSONArray(filenames.map { mid })).put("filename", JSONArray(filenames))
            .put("songtype", JSONArray(filenames.map { songType })).put("uin", accountId).put("ctx", 0)
        val payload = JSONObject().put("comm", comm).put(
            "req_0", JSONObject().put("module", "music.vkey.GetVkey").put("method", "UrlGetVkey").put("param", request)
        )
        val root = QqMusicClient.postMusic(
            payload, QqMusicClient.musicCookies(accountId, session?.musicKey, session?.method), web = true
        )
        val result = root.optJSONObject("req_0")
        if (root.optInt("code", -1) != 0 || result?.optInt("code", -1) != 0) return null
        val data = result.optJSONObject("data") ?: return null
        val servers = data.optJSONArray("sip")
        val server = (0 until (servers?.length() ?: 0)).firstNotNullOfOrNull { index ->
            val item = servers?.optString(index)
            item?.takeIf { it.startsWith("https://") }
        } ?: "https://isure.stream.qqmusic.qq.com/"
        val streams = data.optJSONArray("midurlinfo").objects().toList()
        val path = filenames.firstNotNullOfOrNull { filename ->
            streams.firstOrNull { it.optString("filename") == filename && it.optString("purl").isNotBlank() }
                ?.optString("purl")
        } ?: return null
        return when {
            path.startsWith("https://") -> path
            path.startsWith("http://") -> path.replaceFirst("http://", "https://")
            else -> "${server.trimEnd('/')}/${path.trimStart('/')}"
        }
    }

    suspend fun fetchLyrics(songId: Long): QqMusicLyric {
        val empty = Base64.getEncoder().encodeToString(byteArrayOf())
        val params = JSONObject()
            .put("songID", songId).put("songName", empty).put("singerName", empty).put("albumName", empty)
            .put("crypt", 1).put("ct", 19).put("cv", 2111).put("interval", 0).put("type", 0)
            .put("lrc_t", 0).put("qrc", 1).put("qrc_t", 0).put("trans", 1).put("trans_t", 0)
            .put("roma", 1).put("roma_t", 0)
        val data = QqMusicClient.musicRequest(null, "music.musichallSong.PlayLyricInfo", "GetPlayLyricInfo", params)
        return QqMusicLyric(
            QrcDecoder.decode(data.optString("lyric")),
            runCatching { QrcDecoder.decode(data.optString("trans")) }.getOrDefault(""),
            runCatching { QrcDecoder.decode(data.optString("roma")) }.getOrDefault("")
        )
    }

    suspend fun playlists(session: QqMusicSession): List<QqMusicPlaylist> {
        val data = accountRequest(session, "PlaylistBaseRead", "GetPlaylistByUin", JSONObject().put("uin", session.account.id))
        val playlists = data.optJSONArray("v_playlist") ?: throw IOException("Missing QQ Music playlists")
        return playlists.objects().mapNotNull { item ->
            val directory = item.optInt("dirId", item.optInt("dirid"))
            val id = item.optLong("tid", item.optLong("id", item.optLong("dissid")))
            val name = listOf("dirName", "title", "name", "dissname").firstNotNullOfOrNull {
                item.optString(it).takeIf(String::isNotBlank)
            }.orEmpty()
            if (directory > 0) QqMusicPlaylist(directory, id, name, item.optInt("songNum", item.optInt("songnum"))) else null
        }.distinctBy { it.directoryId }.toList()
    }

    suspend fun playlistTracks(session: QqMusicSession, playlist: QqMusicPlaylist): List<AudioTrack> {
        val tracks = LinkedHashMap<String, AudioTrack>()
        var offset = 0
        while (true) {
            val params = JSONObject().put("disstid", playlist.id).put("dirid", playlist.directoryId)
                .put("song_begin", offset).put("song_num", 100).put("tag", false)
                .put("userinfo", true).put("orderlist", true).put("onlysonglist", false)
            if (playlist.id == 0L && playlist.isLiked) {
                session.encryptedUin?.let { params.put("enc_host_uin", it) }
            }
            val data = QqMusicClient.musicRequest(
                session.method, "music.srfDissInfo.DissInfo", "CgiGetDiss", params, session.account.id, session.musicKey
            )
            if (data.optInt("code") != 0 || data.optInt("subcode") != 0) throw IOException("QQ Music playlist unavailable")
            val page = data.optJSONArray("songlist") ?: throw IOException("Missing QQ Music playlist tracks")
            page.objects().mapNotNull(::parseSong).forEach { tracks[it.id] = it }
            offset += page.length()
            if (page.length() == 0 || data.optInt("hasmore") == 0 && !data.optBoolean("hasmore") &&
                offset >= data.optInt("total_song_num", offset)) break
        }
        return tracks.values.toList()
    }

    suspend fun createPlaylist(session: QqMusicSession, name: String): QqMusicPlaylist {
        val data = accountRequest(session, "PlaylistBaseWrite", "AddPlaylist", JSONObject().put("dirName", name))
        val result = data.optJSONObject("result")
        val dirId = result?.optInt("dirId") ?: 0
        if (data.optInt("retCode", -1) != 0 || dirId <= 0) throw IOException("Could not create QQ Music playlist")
        return QqMusicPlaylist(dirId, result?.optLong("tid") ?: 0, result?.optString("dirName").orEmpty().ifBlank { name }, 0)
    }

    suspend fun editPlaylist(session: QqMusicSession, playlist: QqMusicPlaylist, track: AudioTrack, add: Boolean) {
        val id = track.qqMusicSongId ?: throw IOException("Missing QQ Music song ID")
        val type = when (val original = Uri.parse(track.uri).getQueryParameter("type")?.toIntOrNull() ?: 0) {
            0, 1 -> 0
            5, 111, 112, 113 -> original
            else -> 1
        }
        val song = JSONObject().put("songId", id).put("songType", type)
        val params = JSONObject().put("dirId", playlist.directoryId).put("tid", playlist.id)
            .put("bFmtUtf8", true).put("v_songInfo", JSONArray().put(song))
        val result = accountRequest(session, "PlaylistDetailWrite", if (add) "AddSonglist" else "DelSonglist", params)
        if (result.optInt("retCode", -1) != 0) throw IOException("Could not update QQ Music playlist")
    }

    private suspend fun accountRequest(session: QqMusicSession, module: String, method: String, params: JSONObject): JSONObject =
        QqMusicClient.musicRequest(session.method, "music.musicasset.$module", method, params, session.account.id, session.musicKey)

    private fun parseSong(raw: JSONObject): AudioTrack? {
        val song = raw.optJSONObject("songInfo") ?: raw.optJSONObject("songinfo") ?: raw
        val mid = song.optString("mid").ifBlank { song.optString("songmid") }.takeIf { it.matches(MUSIC_ID) } ?: return null
        val title = song.optString("title").ifBlank { song.optString("name") }.ifBlank { song.optString("songname") }
        if (title.isBlank()) return null
        val album = song.optJSONObject("album")
        val albumMid = album?.optString("mid").orEmpty().ifBlank { album?.optString("pmid").orEmpty() }
            .ifBlank { song.optString("albummid") }
        val mediaMid = song.optJSONObject("file")?.optString("media_mid").orEmpty().ifBlank { song.optString("strMediaMid") }
        val type = song.optInt("type", song.optInt("songtype"))
        val uri = Uri.Builder().scheme("qqmusic").authority("song").appendPath(mid)
            .appendQueryParameter("mediaMid", mediaMid).appendQueryParameter("type", type.toString()).build()
        return AudioTrack(
            id = "qq_$mid",
            title = title,
            artist = song.optJSONArray("singer").objects().map { it.optString("name") }.filter(String::isNotBlank).joinToString(" / "),
            album = album?.optString("title").orEmpty().ifBlank { album?.optString("name").orEmpty() }.ifBlank { song.optString("albumname") },
            uri = uri.toString(),
            albumArtUri = albumMid.takeIf { it.matches(MUSIC_ID) }?.let { "https://y.gtimg.cn/music/photo_new/T002R300x300M000$it.jpg" },
            durationMs = song.optLong("interval") * 1000,
            formatBadge = "QQ",
            source = TrackSource.QQ_MUSIC,
            sourceId = song.optLong("id", song.optLong("songid")).takeIf { it > 0 }?.toString()
        )
    }

    private fun JSONArray?.objects(): Sequence<JSONObject> =
        (0 until (this?.length() ?: 0)).asSequence().mapNotNull { this?.optJSONObject(it) }

    private val MUSIC_ID = Regex("[A-Za-z0-9]+")
}
