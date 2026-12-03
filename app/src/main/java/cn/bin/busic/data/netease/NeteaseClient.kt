package cn.bin.busic.data.netease

import android.os.Build
import cn.bin.busic.R
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.NeteaseAccount
import cn.bin.busic.model.NeteaseAlbumMeta
import cn.bin.busic.model.NeteasePlaylistMeta
import cn.bin.busic.model.NeteaseQuality
import cn.bin.busic.model.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import kotlin.random.Random

enum class NeteaseQrState {
    WAITING,
    SCANNED,
    EXPIRED,
    CONFIRMED
}

data class NeteaseQrKeyResult(
    val key: String,
    val qrUrl: String
)

data class NeteaseQrCheckResult(
    val code: Int,
    val state: NeteaseQrState,
    val nickname: String? = null,
    val avatarUrl: String? = null
)

data class NeteaseSongUrlResult(
    val url: String? = null,
    val bitrate: Int = 0,
    val type: String = "",
    val level: String = "",
    val isTrial: Boolean = false,
    val expiresAtMs: Long = 0L,
    val errorMessage: String? = null
)

data class NeteaseLyricRawResult(
    val songId: Long,
    val lrc: String = "",
    val tlyric: String = "",
    val romalrc: String = "",
    val yrc: String = "",
    val ytlrc: String = "",
    val yromalrc: String = "",
    val isPureMusic: Boolean = false
) {
    val hasAnyLyric: Boolean
        get() = yrc.isNotBlank() || lrc.isNotBlank()
}

/**
 * NetEase Cloud Music client faithfully ported from SPlayer-Next's PC NetEase protocol
 * (`electron/main/apis/netease/`):
 * - PC Client fingerprint: os="pc", appver="3.1.29.205117", osver="Microsoft-Windows-10-Professional-build-19045-64bit", channel="netease"
 * - PC QR Login via EAPI (`https://interfacepc.music.163.com/eapi/login/qrcode/unikey` & `/eapi/login/qrcode/client/login`, type=3)
 * - Cookie Login (`MUSIC_U=...`) + Account Verification (`weapi /api/w/nuser/account/get`)
 * - Device name upload (`eapi /api/deviceinfo/center/upload`)
 * - Anonymous session initialization (`xeapi /api/register/anonimous`)
 * - User playlists, playlist details, batched song details, daily 30 recommendations, cloud search, like/likelist, and song_url v1 (`xeapi` with `eapi` fallback).
 */
object NeteaseClient {

    private const val DOMAIN = "https://music.163.com"
    private const val API_DOMAIN = "https://interface.music.163.com"
    private const val EAPI_DOMAIN = "https://interfacepc.music.163.com"
    private const val XEAPI_DOMAIN = "https://interface3.music.163.com"

    private const val PC_OS = "pc"
    private const val PC_APPVER = "3.1.29.205117"
    private const val PC_OSVER = "Microsoft-Windows-10-Professional-build-19045-64bit"
    private const val PC_CHANNEL = "netease"

    private const val UA_WEAPI_PC =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36 Edg/124.0.0.0"
    private const val UA_API_PC =
        "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36 (KHTML, like Gecko) Safari/537.36 Chrome/91.0.4472.164 NeteaseMusicDesktop/3.1.29.205117"
    private const val UA_API_ANDROID =
        "NeteaseMusic/9.5.61.260802021928(9005061);Dalvik/2.1.0 (Linux; U; Android 12; HBN-AL00 Build/cd737a2.0)"

    private val SPECIAL_STATUS_CODES = setOf(201, 302, 400, 502, 800, 801, 802, 803)
    private const val SONG_DETAIL_BATCH = 400

    private val sessionCookies = ConcurrentHashMap<String, String>()
    private val anonMutex = Mutex()
    private val xeapiKeyMutex = Mutex()

    @Volatile
    private var deviceId: String = NeteaseCrypto.randomHex(26, upper = true)

    @Volatile
    private var cachedNmtid: String = ""

    @Volatile
    private var nmtidRetriesLeft: Int = 3

    @Volatile
    private var xeapiPublicKey: NeteaseCrypto.XeapiPublicKey? = null

    @Volatile
    private var xeapiSessionId: String = ""

    @Volatile
    private var xeapiSessionKey: String = ""

    @Volatile
    private var onCookiesChanged: ((Map<String, String>) -> Unit)? = null

    @Volatile
    private var preferredQuality: NeteaseQuality = NeteaseQuality.EXHIGH

    private val streamUrlCache = ConcurrentHashMap<String, NeteaseSongUrlResult>()

    private val wnmcid: String by lazy {
        val letters = "abcdefghijklmnopqrstuvwxyz"
        val prefix = CharArray(6) { letters[Random.nextInt(letters.length)] }.concatToString()
        "$prefix.${System.currentTimeMillis()}.01.0"
    }

    private enum class CryptoMode {
        EAPI,
        WEAPI,
        XEAPI
    }

    private data class RawResponse(
        val status: Int,
        val body: JSONObject,
        val setCookies: List<String>
    )

    // ===== Session & Config Management =====

    fun setCookieChangeListener(listener: (Map<String, String>) -> Unit) {
        onCookiesChanged = listener
    }

    fun updatePreferredQuality(quality: NeteaseQuality) {
        preferredQuality = quality
    }

    fun getPreferredQuality(): NeteaseQuality = preferredQuality

    fun restoreCookies(saved: Map<String, String>) {
        sessionCookies.clear()
        sessionCookies.putAll(saved)
        saved["deviceId"]?.takeIf { it.isNotBlank() }?.let { deviceId = it }
        saved["NMTID"]?.takeIf { it.isNotBlank() }?.let { cachedNmtid = it }
    }

    fun exportCookies(): Map<String, String> = HashMap(sessionCookies)

    fun hasUserSession(): Boolean = !sessionCookies["MUSIC_U"].isNullOrBlank()

    fun clearSession() {
        sessionCookies.clear()
        cachedNmtid = ""
        nmtidRetriesLeft = 3
        xeapiPublicKey = null
        xeapiSessionId = ""
        xeapiSessionKey = ""
        streamUrlCache.clear()
        onCookiesChanged?.invoke(emptyMap())
    }

    private fun mergeSetCookies(setCookies: List<String>, extra: Map<String, String> = emptyMap()) {
        var changed = false
        for (raw in setCookies) {
            val first = raw.substringBefore(';')
            val eq = first.indexOf('=')
            if (eq <= 0) continue
            val k = first.substring(0, eq).trim()
            val v = first.substring(eq + 1).trim()
            if (k.isNotEmpty()) {
                if (k == "NMTID" && v.isNotEmpty()) cachedNmtid = v
                if (sessionCookies[k] != v) {
                    sessionCookies[k] = v
                    changed = true
                }
            }
        }
        for ((k, v) in extra) {
            if (k.isNotEmpty() && v.isNotEmpty() && sessionCookies[k] != v) {
                sessionCookies[k] = v
                changed = true
            }
        }
        if (changed) {
            sessionCookies["deviceId"] = deviceId
            onCookiesChanged?.invoke(exportCookies())
        }
    }

    // ===== PC Login Protocol (SPlayer-Next) =====

    const val NETEASE_ANDROID_PACKAGE = "com.netease.cloudmusic"
    const val NETEASE_APP_SCHEME = "orpheus://"
    const val NETEASE_WIDGET_SCHEME = "orpheuswidget://"

    suspend fun createQrKey(): NeteaseQrKeyResult = withContext(Dispatchers.IO) {
        val data = JSONObject().put("type", 3)
        val res = sendRequest("/api/login/qrcode/unikey", data, CryptoMode.EAPI)
        val unikey = res.body.optString("unikey")
            .ifEmpty { res.body.optJSONObject("data")?.optString("unikey").orEmpty() }
        if (unikey.isBlank()) {
            error(
                res.body.optString("message").ifEmpty {
                    AppStrings.get(R.string.error_netease_qr_key_failed, "Failed to get NetEase login QR code")
                }
            )
        }
        NeteaseQrKeyResult(
            key = unikey,
            qrUrl = "https://music.163.com/login?codekey=$unikey"
        )
    }

    suspend fun checkQrStatus(key: String): NeteaseQrCheckResult = withContext(Dispatchers.IO) {
        val data = JSONObject()
            .put("key", key)
            .put("type", 3)
        val res = sendRequest("/api/login/qrcode/client/login", data, CryptoMode.EAPI)
        val code = res.body.optInt("code", 801)
        val state = when (code) {
            800 -> NeteaseQrState.EXPIRED
            802 -> NeteaseQrState.SCANNED
            803 -> NeteaseQrState.CONFIRMED
            else -> NeteaseQrState.WAITING
        }
        if (code == 803) {
            mergeSetCookies(res.setCookies)
            streamUrlCache.clear()
            runCatching { uploadDeviceName() }
        }
        NeteaseQrCheckResult(
            code = code,
            state = state,
            nickname = res.body.optString("nickname").ifEmpty { null },
            avatarUrl = res.body.optString("avatarUrl").ifEmpty { null }
        )
    }

    suspend fun loginWithCookie(rawCookie: String): NeteaseAccount = withContext(Dispatchers.IO) {
        val parsed = parseCookieString(rawCookie)
        if (parsed["MUSIC_U"].isNullOrBlank()) {
            error(AppStrings.get(R.string.error_netease_cookie_missing, "Cookie is missing the MUSIC_U field"))
        }
        val previous = exportCookies()
        sessionCookies.clear()
        sessionCookies.putAll(parsed)
        sessionCookies["os"] = PC_OS
        sessionCookies["appver"] = PC_APPVER
        sessionCookies["osver"] = PC_OSVER
        sessionCookies["channel"] = PC_CHANNEL
        sessionCookies["deviceId"] = parsed["deviceId"]?.takeIf { it.isNotBlank() } ?: deviceId

        val account = runCatching { fetchLoginStatus() }.getOrNull()
        if (account == null) {
            sessionCookies.clear()
            sessionCookies.putAll(previous)
            error(
                AppStrings.get(
                    R.string.error_netease_cookie_invalid,
                    "Cookie is invalid or expired. Please obtain a new one."
                )
            )
        }
        streamUrlCache.clear()
        onCookiesChanged?.invoke(exportCookies())
        runCatching { uploadDeviceName() }
        account
    }

    suspend fun fetchLoginStatus(): NeteaseAccount? = withContext(Dispatchers.IO) {
        val res = sendRequest("/api/w/nuser/account/get", JSONObject(), CryptoMode.WEAPI)
        val code = res.body.optInt("code", 200)
        if (code != 200) return@withContext null

        val root = res.body.optJSONObject("data") ?: res.body
        val accountObj = root.optJSONObject("account") ?: return@withContext null
        if (accountObj.optBoolean("anonimousUser", false) || accountObj.optBoolean("anonimous", false)) {
            return@withContext null
        }
        val profileObj = root.optJSONObject("profile") ?: return@withContext null
        val userId = profileObj.optLong("userId", 0L)
        val nickname = profileObj.optString("nickname").trim()
        if (userId <= 0L || nickname.isEmpty()) return@withContext null

        NeteaseAccount(
            userId = userId,
            nickname = nickname,
            avatarUrl = withPicSize(profileObj.optString("avatarUrl").ifEmpty { null }, 200),
            vipType = profileObj.optInt("vipType", 0)
        )
    }

    suspend fun refreshLogin(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val res = sendRequest("/api/login/token/refresh", JSONObject(), CryptoMode.EAPI)
            if (res.body.optInt("code") == 200 && res.setCookies.isNotEmpty()) {
                mergeSetCookies(res.setCookies)
                true
            } else {
                false
            }
        }.getOrDefault(false)
    }

    suspend fun logout() = withContext(Dispatchers.IO) {
        runCatching { sendRequest("/api/logout", JSONObject(), CryptoMode.EAPI) }
        clearSession()
    }

    private suspend fun uploadDeviceName() {
        val model = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Android"
        val data = JSONObject().put("deviceName", "Busic ($model)")
        sendRequest("/api/deviceinfo/center/upload", data, CryptoMode.EAPI)
    }

    // ===== Anonymous Session (allows public search & playback without login) =====

    suspend fun ensureAnonymousSession() {
        if (!sessionCookies["MUSIC_U"].isNullOrBlank() || !sessionCookies["MUSIC_A"].isNullOrBlank()) return
        anonMutex.withLock {
            if (!sessionCookies["MUSIC_U"].isNullOrBlank() || !sessionCookies["MUSIC_A"].isNullOrBlank()) return
            withContext(Dispatchers.IO) {
                runCatching {
                    deviceId = NeteaseCrypto.randomHex(26, upper = true)
                    val username = NeteaseCrypto.encodeAnonymousUsername(deviceId)
                    val res = sendRequest(
                        uri = "/api/register/anonimous",
                        data = JSONObject().put("username", username),
                        crypto = CryptoMode.XEAPI
                    )
                    val token = res.body.optString("token")
                    val extra = buildMap {
                        if (token.isNotBlank()) put("MUSIC_A", token)
                        put("deviceId", deviceId)
                    }
                    mergeSetCookies(res.setCookies, extra)
                }
            }
        }
    }

    // ===== Music Library, Playlists, Daily Recommendations, Search & Like =====

    suspend fun fetchUserPlaylists(uid: Long): List<NeteasePlaylistMeta> = withContext(Dispatchers.IO) {
        val data = JSONObject()
            .put("uid", uid)
            .put("limit", 1000)
            .put("offset", 0)
            .put("includeVideo", true)
        val res = sendRequest("/api/user/playlist", data, CryptoMode.WEAPI)
        ensureOk(res.body)
        val arr = res.body.optJSONArray("playlist") ?: JSONArray()
        buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                val specialType = obj.optInt("specialType", 0)
                val creatorObj = obj.optJSONObject("creator")
                val creator = creatorObj?.optString("nickname").orEmpty()
                val creatorId = creatorObj?.optLong("userId", 0L) ?: 0L
                val isLiked = specialType == 5 || i == 0
                add(
                    NeteasePlaylistMeta(
                        id = id,
                        name = obj.optString("name").ifBlank {
                            AppStrings.get(R.string.netease_playlist_default, "NetEase Playlist")
                        },
                        coverUrl = withPicSize(obj.optString("coverImgUrl").ifEmpty { null }, 300),
                        trackCount = obj.optInt("trackCount", 0),
                        creatorName = creator,
                        isLikedPlaylist = isLiked,
                        isCreatedByUser = creatorId == uid || creatorId == 0L
                    )
                )
            }
        }
    }

    suspend fun fetchPlaylistTracks(playlistId: Long, playlistNameHint: String = ""): List<AudioTrack> =
        withContext(Dispatchers.IO) {
            ensureAnonymousSession()
            val data = JSONObject()
                .put("id", playlistId)
                .put("n", 100000)
                .put("s", 8)
            val res = sendRequest("/api/v6/playlist/detail", data, CryptoMode.EAPI)
            ensureOk(res.body)
            val playlistObj = res.body.optJSONObject("playlist") ?: return@withContext emptyList()
            val fallbackName = playlistNameHint.ifBlank {
                AppStrings.get(R.string.netease_playlist_default, "NetEase Playlist")
            }
            val folderName = playlistObj.optString("name").ifBlank { fallbackName }
            val initialSongs = parseSongsArray(
                playlistObj.optJSONArray("tracks"),
                folderName = folderName,
                sourceId = "ncm_pl_$playlistId"
            )

            val haveIds = initialSongs.mapNotNullTo(HashSet()) { it.neteaseSongId }
            val trackIdsArr = playlistObj.optJSONArray("trackIds") ?: JSONArray()
            val missingIds = ArrayList<Long>()
            for (i in 0 until trackIdsArr.length()) {
                val tid = trackIdsArr.optJSONObject(i)?.optLong("id", 0L) ?: 0L
                if (tid > 0L && tid !in haveIds) {
                    missingIds.add(tid)
                }
            }

            if (missingIds.isEmpty()) return@withContext initialSongs

            val allTracks = ArrayList<AudioTrack>(initialSongs.size + missingIds.size)
            allTracks.addAll(initialSongs)
            // Fetch remaining truncated track IDs in batches (up to 1200 tracks to keep mobile UI snappy)
            val cappedMissing = missingIds.take(1200)
            for (start in cappedMissing.indices step SONG_DETAIL_BATCH) {
                val chunk = cappedMissing.subList(start, minOf(start + SONG_DETAIL_BATCH, cappedMissing.size))
                val batch = runCatching { fetchSongsByIds(chunk, folderName, "ncm_pl_$playlistId") }
                    .getOrDefault(emptyList())
                allTracks.addAll(batch)
            }
            allTracks
        }

    suspend fun fetchSongsByIds(
        songIds: List<Long>,
        folderName: String = "",
        sourceId: String = "netease"
    ): List<AudioTrack> = withContext(Dispatchers.IO) {
        if (songIds.isEmpty()) return@withContext emptyList()
        ensureAnonymousSession()
        val resolvedFolderName = folderName.ifBlank {
            AppStrings.get(R.string.common_netease_music, "NetEase Cloud Music")
        }
        val cArray = songIds.joinToString(prefix = "[", postfix = "]") { "{\"id\":$it}" }
        val data = JSONObject().put("c", cArray)
        val res = sendRequest("/api/v3/song/detail", data, CryptoMode.EAPI)
        ensureOk(res.body)
        parseSongsArray(res.body.optJSONArray("songs"), resolvedFolderName, sourceId)
    }

    suspend fun fetchDailyRecommendSongs(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val res = sendRequest(
            uri = "/api/v3/discovery/recommend/songs",
            data = JSONObject(),
            crypto = CryptoMode.WEAPI,
            cookieOverride = mapOf("os" to "ios")
        )
        ensureOk(res.body)
        val dailyArr = res.body.optJSONObject("data")?.optJSONArray("dailySongs")
            ?: res.body.optJSONArray("recommend")
        parseSongsArray(
            dailyArr,
            folderName = AppStrings.get(R.string.home_daily_recommend, "Daily Picks"),
            sourceId = "ncm_daily"
        )
    }

    suspend fun fetchLikeList(uid: Long): Set<Long> = withContext(Dispatchers.IO) {
        val data = JSONObject().put("uid", uid)
        val res = sendRequest("/api/song/like/get", data, CryptoMode.EAPI)
        ensureOk(res.body)
        val arr = res.body.optJSONArray("ids") ?: return@withContext emptySet()
        buildSet(arr.length()) {
            for (i in 0 until arr.length()) {
                val id = arr.optLong(i, 0L)
                if (id > 0L) add(id)
            }
        }
    }

    suspend fun toggleLikeSong(songId: Long, like: Boolean): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val data = JSONObject()
                .put("alg", "itembased")
                .put("trackId", songId.toString())
                .put("like", like)
                .put("time", "3")
            val res = sendRequest("/api/radio/like", data, CryptoMode.WEAPI)
            res.body.optInt("code") == 200
        }.getOrDefault(false)
    }

    suspend fun searchSongs(keywords: String, limit: Int = 30, offset: Int = 0): List<AudioTrack> =
        withContext(Dispatchers.IO) {
            val q = keywords.trim()
            if (q.isEmpty()) return@withContext emptyList()
            ensureAnonymousSession()
            val data = JSONObject()
                .put("s", q)
                .put("type", 1)
                .put("limit", limit)
                .put("offset", offset)
                .put("total", true)
            val res = sendRequest("/api/cloudsearch/pc", data, CryptoMode.EAPI)
            ensureOk(res.body)
            val songs = res.body.optJSONObject("result")?.optJSONArray("songs")
            parseSongsArray(
                songs,
                folderName = AppStrings.get(R.string.search_netease_title, "NetEase Search"),
                sourceId = "ncm_search"
            )
        }

    // ===== Lyrics (YRC word-by-word + LRC + Translation + Romaji via /api/song/lyric/new) =====

    suspend fun fetchLyric(songId: Long): NeteaseLyricRawResult = withContext(Dispatchers.IO) {
        ensureAnonymousSession()

        val newData = JSONObject()
            .put("id", songId)
            .put("cp", false)
            .put("tv", 0)
            .put("lv", 0)
            .put("rv", 0)
            .put("kv", 0)
            .put("yv", 0)
            .put("ytv", 0)
            .put("yrv", 0)

        val primary = runCatching {
            val res = sendRequest("/api/song/lyric/new", newData, CryptoMode.EAPI)
            ensureOk(res.body)
            parseLyricResponse(songId, res.body)
        }.getOrNull()

        if (primary != null && (primary.hasAnyLyric || primary.isPureMusic)) {
            return@withContext primary
        }

        val fallbackData = JSONObject()
            .put("id", songId)
            .put("lv", -1)
            .put("kv", -1)
            .put("tv", -1)
            .put("rv", -1)
            .put("yv", -1)
            .put("ytv", -1)
            .put("yrv", -1)
        val fallbackRes = sendRequest("/api/song/lyric", fallbackData, CryptoMode.WEAPI)
        ensureOk(fallbackRes.body)
        parseLyricResponse(songId, fallbackRes.body)
    }

    private fun parseLyricResponse(songId: Long, body: JSONObject): NeteaseLyricRawResult {
        val lrc = body.optJSONObject("lrc")?.optString("lyric").orEmpty()
        val tlyric = body.optJSONObject("tlyric")?.optString("lyric").orEmpty()
        val romalrc = body.optJSONObject("romalrc")?.optString("lyric").orEmpty()
        val yrc = body.optJSONObject("yrc")?.optString("lyric").orEmpty()
        val ytlrc = body.optJSONObject("ytlrc")?.optString("lyric").orEmpty()
        val yromalrc = body.optJSONObject("yromalrc")?.optString("lyric").orEmpty()
        val pureMusic = body.optBoolean("pureMusic", false) ||
            body.optBoolean("nolyric", false)
        return NeteaseLyricRawResult(
            songId = songId,
            lrc = lrc,
            tlyric = tlyric,
            romalrc = romalrc,
            yrc = yrc,
            ytlrc = ytlrc,
            yromalrc = yromalrc,
            isPureMusic = pureMusic
        )
    }

    // ===== Home & Library Discovery (SPlayer-Next personalized / recommend_resource / album_new / album) =====

    suspend fun fetchRecommendPlaylists(limit: Int = 12): List<NeteasePlaylistMeta> =
        withContext(Dispatchers.IO) {
            if (hasUserSession()) {
                val dailyPl = runCatching {
                    val res = sendRequest("/api/v1/discovery/recommend/resource", JSONObject(), CryptoMode.WEAPI)
                    if (res.body.optInt("code") == 200) {
                        parseRecommendPlaylistArray(res.body.optJSONArray("recommend"), limit)
                    } else emptyList()
                }.getOrDefault(emptyList())
                if (dailyPl.isNotEmpty()) return@withContext dailyPl
            }

            ensureAnonymousSession()
            val data = JSONObject()
                .put("limit", limit)
                .put("total", true)
                .put("n", 1000)
            val res = sendRequest("/api/personalized/playlist", data, CryptoMode.WEAPI)
            ensureOk(res.body)
            parseRecommendPlaylistArray(res.body.optJSONArray("result"), limit)
        }

    private fun parseRecommendPlaylistArray(arr: JSONArray?, limit: Int): List<NeteasePlaylistMeta> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList(minOf(arr.length(), limit)) {
            for (i in 0 until arr.length()) {
                if (size >= limit) break
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                val cover = obj.optString("picUrl").ifEmpty { obj.optString("coverImgUrl") }
                val creator = obj.optJSONObject("creator")?.optString("nickname").orEmpty()
                val copywriter = obj.optString("copywriter").trim()
                add(
                    NeteasePlaylistMeta(
                        id = id,
                        name = obj.optString("name").ifBlank {
                            AppStrings.get(R.string.netease_recommend_playlist_default, "Recommended Playlist")
                        },
                        coverUrl = withPicSize(cover.ifEmpty { null }, 360),
                        trackCount = obj.optInt("trackCount", 0),
                        creatorName = creator.ifEmpty { copywriter },
                        isLikedPlaylist = false
                    )
                )
            }
        }
    }

    suspend fun fetchHomeAlbums(limit: Int = 12): List<NeteaseAlbumMeta> = withContext(Dispatchers.IO) {
        val collected = ArrayList<NeteaseAlbumMeta>(limit)
        val seenIds = HashSet<Long>()

        if (hasUserSession()) {
            runCatching {
                val subData = JSONObject()
                    .put("limit", limit)
                    .put("offset", 0)
                    .put("total", true)
                val res = sendRequest("/api/album/sublist", subData, CryptoMode.WEAPI)
                if (res.body.optInt("code") == 200) {
                    val savedBadge = AppStrings.get(R.string.netease_album_badge_saved, "Saved")
                    parseAlbumsArray(res.body.optJSONArray("data"), badge = savedBadge).forEach { album ->
                        if (collected.size < limit && seenIds.add(album.id)) {
                            collected.add(album)
                        }
                    }
                }
            }
        }

        if (collected.size < limit) {
            ensureAnonymousSession()
            runCatching {
                val newData = JSONObject()
                    .put("area", "ALL")
                    .put("offset", 0)
                    .put("total", true)
                    .put("limit", limit)
                val res = sendRequest("/api/album/new", newData, CryptoMode.WEAPI)
                if (res.body.optInt("code") == 200) {
                    val newBadge = AppStrings.get(R.string.netease_album_badge_new, "New")
                    parseAlbumsArray(res.body.optJSONArray("albums"), badge = newBadge).forEach { album ->
                        if (collected.size < limit && seenIds.add(album.id)) {
                            collected.add(album)
                        }
                    }
                }
            }
        }
        collected
    }

    suspend fun fetchAlbumTracks(albumId: Long, albumNameHint: String = ""): List<AudioTrack> =
        withContext(Dispatchers.IO) {
            ensureAnonymousSession()
            val res = sendRequest("/api/v1/album/$albumId", JSONObject(), CryptoMode.WEAPI)
            ensureOk(res.body)
            val albumObj = res.body.optJSONObject("album")
            val fallbackName = albumNameHint.ifBlank {
                AppStrings.get(R.string.netease_album_default, "NetEase Album")
            }
            val albumName = albumObj?.optString("name")?.ifBlank { fallbackName } ?: fallbackName
            val fallbackCover = withPicSize(albumObj?.optString("picUrl")?.ifEmpty { null }, 400)
            parseSongsArray(
                arr = res.body.optJSONArray("songs"),
                folderName = albumName,
                sourceId = "ncm_album_$albumId"
            ).map { track ->
                if (track.albumArtUri.isNullOrBlank() && fallbackCover != null) {
                    track.copy(albumArtUri = fallbackCover)
                } else {
                    track
                }
            }
        }

    private fun parseAlbumsArray(arr: JSONArray?, badge: String): List<NeteaseAlbumMeta> {
        if (arr == null || arr.length() == 0) return emptyList()
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optLong("id", 0L)
                if (id <= 0L) continue
                val artistsArr = obj.optJSONArray("artists")
                val artistNames = buildList {
                    if (artistsArr != null) {
                        for (j in 0 until artistsArr.length()) {
                            val n = artistsArr.optJSONObject(j)?.optString("name")?.trim().orEmpty()
                            if (n.isNotEmpty()) add(n)
                        }
                    }
                }
                val singleArtist = obj.optJSONObject("artist")?.optString("name")?.trim().orEmpty()
                val artist = when {
                    artistNames.isNotEmpty() -> artistNames.joinToString(" / ")
                    singleArtist.isNotEmpty() -> singleArtist
                    else -> AppStrings.get(R.string.unknown_artist, "Unknown Artist")
                }
                add(
                    NeteaseAlbumMeta(
                        id = id,
                        name = obj.optString("name").ifBlank {
                            AppStrings.get(R.string.unknown_album, "Unknown Album")
                        },
                        coverUrl = withPicSize(obj.optString("picUrl").ifEmpty { null }, 360),
                        artist = artist,
                        trackCount = obj.optInt("size", 0),
                        badge = badge
                    )
                )
            }
        }
    }

    // ===== Song Stream URL Resolution (xeapi primary + eapi fallback) =====

    suspend fun resolveSongUrl(
        songId: Long,
        quality: NeteaseQuality = preferredQuality
    ): NeteaseSongUrlResult = withContext(Dispatchers.IO) {
        val cacheKey = "${songId}_${quality.apiLevel}"
        val now = System.currentTimeMillis()
        streamUrlCache[cacheKey]?.let { cached ->
            if (!cached.url.isNullOrBlank() && cached.expiresAtMs - 60_000L > now) {
                return@withContext cached
            }
        }

        ensureAnonymousSession()
        val requestedAt = System.currentTimeMillis()
        val data = JSONObject()
            .put("ids", "[$songId]")
            .put("level", quality.apiLevel)
            .put("encodeType", "flac")

        val item = runCatching {
            val xeapiRes = sendRequest("/api/song/enhance/player/url/v1", data, CryptoMode.XEAPI)
            xeapiRes.body.optJSONArray("data")?.optJSONObject(0)
        }.getOrNull() ?: runCatching {
            val eapiRes = sendRequest("/api/song/enhance/player/url/v1", data, CryptoMode.EAPI)
            eapiRes.body.optJSONArray("data")?.optJSONObject(0)
        }.getOrNull()

        val result = parseSongUrlItem(item, requestedAt)
        if (!result.url.isNullOrBlank()) {
            streamUrlCache[cacheKey] = result
            return@withContext result
        }

        // If user requested Hi-Res/Lossless and song doesn't provide it, retry exhigh/standard once
        if (quality != NeteaseQuality.EXHIGH && quality != NeteaseQuality.STANDARD) {
            val fallbackData = JSONObject()
                .put("ids", "[$songId]")
                .put("level", NeteaseQuality.EXHIGH.apiLevel)
                .put("encodeType", "mp3")
            val fallbackItem = runCatching {
                sendRequest("/api/song/enhance/player/url/v1", fallbackData, CryptoMode.XEAPI)
                    .body.optJSONArray("data")?.optJSONObject(0)
            }.getOrNull() ?: runCatching {
                sendRequest("/api/song/enhance/player/url/v1", fallbackData, CryptoMode.EAPI)
                    .body.optJSONArray("data")?.optJSONObject(0)
            }.getOrNull()
            val fallbackResult = parseSongUrlItem(fallbackItem, System.currentTimeMillis())
            if (!fallbackResult.url.isNullOrBlank()) {
                streamUrlCache[cacheKey] = fallbackResult
                return@withContext fallbackResult
            }
        }

        result
    }

    fun resolveSongUrlBlocking(songId: Long): String {
        val result = kotlinx.coroutines.runBlocking {
            resolveSongUrl(songId, preferredQuality)
        }
        val url = result.url
        if (url.isNullOrBlank()) {
            throw IOException(
                result.errorMessage ?: AppStrings.get(
                    R.string.error_netease_unplayable,
                    "Track is unplayable (VIP or copyright restricted)"
                )
            )
        }
        return url
    }

    private fun parseSongUrlItem(item: JSONObject?, requestedAt: Long): NeteaseSongUrlResult {
        if (item == null) {
            return NeteaseSongUrlResult(
                errorMessage = AppStrings.get(
                    R.string.error_netease_url_failed,
                    "Failed to get NetEase stream URL"
                )
            )
        }
        val rawUrl = item.optString("url").takeIf { it.startsWith("http") }
        if (rawUrl != null) {
            val expiSec = item.optLong("expi", 1200L).coerceAtLeast(180L)
            return NeteaseSongUrlResult(
                url = rawUrl,
                bitrate = item.optInt("br", 0),
                type = item.optString("type"),
                level = item.optString("level"),
                isTrial = !item.isNull("freeTrialInfo"),
                expiresAtMs = requestedAt + expiSec * 1000L
            )
        }
        val fee = item.optInt("fee", 0)
        val msg = when (fee) {
            1, 4 -> AppStrings.get(
                R.string.error_netease_vip_required,
                "Requires NetEase VIP or digital album purchase"
            )
            else -> AppStrings.get(
                R.string.error_netease_no_copyright,
                "Track is unavailable due to copyright restrictions"
            )
        }
        return NeteaseSongUrlResult(errorMessage = msg)
    }

    // ===== Song JSON -> AudioTrack Mapping (aligned with SPlayer-Next format/netease.ts) =====

    private fun parseSongsArray(
        arr: JSONArray?,
        folderName: String,
        sourceId: String
    ): List<AudioTrack> {
        if (arr == null || arr.length() == 0) return emptyList()
        val nowSec = System.currentTimeMillis() / 1000L
        val unknownSong = AppStrings.get(R.string.unknown_song, "Unknown Track")
        val unknownArtist = AppStrings.get(R.string.unknown_artist, "Unknown Artist")
        val unknownAlbum = AppStrings.get(R.string.unknown_album, "Unknown Album")
        return buildList(arr.length()) {
            for (i in 0 until arr.length()) {
                val song = arr.optJSONObject(i) ?: continue
                val songId = song.optLong("id", 0L)
                if (songId <= 0L) continue
                val title = song.optString("name").trim().ifEmpty { unknownSong }
                val artistsArr = song.optJSONArray("ar") ?: song.optJSONArray("artists")
                val artistNames = buildList {
                    if (artistsArr != null) {
                        for (j in 0 until artistsArr.length()) {
                            val name = artistsArr.optJSONObject(j)?.optString("name")?.trim().orEmpty()
                            if (name.isNotEmpty()) add(name)
                        }
                    }
                }
                val artist = if (artistNames.isEmpty()) unknownArtist else artistNames.joinToString(" / ")
                val albumObj = song.optJSONObject("al") ?: song.optJSONObject("album")
                val albumName = albumObj?.optString("name")?.trim().orEmpty().ifEmpty { unknownAlbum }
                val coverUrl = withPicSize(albumObj?.optString("picUrl")?.ifEmpty { null }, 400)
                val durationMs = song.optLong("dt", song.optLong("duration", 0L)).coerceAtLeast(0L)

                val hasHr = !song.isNull("hr")
                val hasSq = !song.isNull("sq")
                val fee = song.optInt("fee", 0)
                val badge = when {
                    hasHr -> "Hi-Res"
                    hasSq -> "SQ"
                    fee == 1 -> "VIP"
                    else -> "HQ"
                }

                add(
                    AudioTrack(
                        id = "ncm_$songId",
                        title = title,
                        artist = artist,
                        album = albumName,
                        uri = "netease://song/$songId",
                        albumArtUri = coverUrl,
                        durationMs = durationMs,
                        folderName = folderName,
                        folderPath = "netease://$sourceId",
                        formatBadge = badge,
                        isLossless = hasHr || hasSq,
                        isHiRes = hasHr,
                        source = TrackSource.NETEASE,
                        sourceId = sourceId,
                        neteaseSongId = songId,
                        dateAddedSec = nowSec - i
                    )
                )
            }
        }
    }

    private fun withPicSize(url: String?, size: Int): String? {
        if (url.isNullOrBlank()) return null
        val httpsUrl = if (url.startsWith("http://")) "https://${url.removePrefix("http://")}" else url
        return if (httpsUrl.contains("?param=")) httpsUrl else "$httpsUrl?param=${size}y${size}"
    }

    private fun ensureOk(body: JSONObject) {
        val code = body.optInt("code", 200)
        if (code != 200) {
            val msg = body.optString("message").ifEmpty { body.optString("msg") }
            error(
                msg.ifEmpty {
                    AppStrings.get(R.string.error_netease_api_code, code, fallback = "NetEase API error ($code)")
                }
            )
        }
    }

    // ===== Core HTTP & PC Protocol Pipeline (mirrors SPlayer-Next core/request.ts) =====

    private suspend fun sendRequest(
        uri: String,
        data: JSONObject,
        crypto: CryptoMode,
        cookieOverride: Map<String, String> = emptyMap()
    ): RawResponse {
        val cookies = buildProcessedCookies(crypto, cookieOverride)
        val csrf = cookies["__csrf"].orEmpty()
        val headers = LinkedHashMap<String, String>()
        val targetUrl: String
        val formFields: Map<String, String>
        val needDecrypt: Boolean

        when (crypto) {
            CryptoMode.WEAPI -> {
                headers["Referer"] = DOMAIN
                headers["User-Agent"] = UA_WEAPI_PC
                headers["Cookie"] = serializeCookies(cookies)
                val payload = JSONObject(data.toString()).apply {
                    put("csrf_token", csrf)
                }
                formFields = NeteaseCrypto.weapi(payload)
                targetUrl = DOMAIN + "/weapi/" + uri.removePrefix("/api/")
                needDecrypt = false
            }

            CryptoMode.EAPI -> {
                val eapiHeader = JSONObject().apply {
                    put("osver", cookies["osver"] ?: PC_OSVER)
                    put("deviceId", cookies["deviceId"] ?: deviceId)
                    put("os", cookies["os"] ?: PC_OS)
                    put("appver", cookies["appver"] ?: PC_APPVER)
                    put("versioncode", cookies["versioncode"] ?: "140")
                    put("mobilename", "")
                    put("buildver", (System.currentTimeMillis() / 1000L).toString())
                    put("resolution", "1920x1080")
                    put("__csrf", csrf)
                    put("channel", cookies["channel"] ?: PC_CHANNEL)
                    put("requestId", generateRequestId())
                    cookies["MUSIC_U"]?.takeIf { it.isNotEmpty() }?.let { put("MUSIC_U", it) }
                    cookies["MUSIC_A"]?.takeIf { it.isNotEmpty() }?.let { put("MUSIC_A", it) }
                    cookies["NMTID"]?.takeIf { it.isNotEmpty() }?.let { put("NMTID", it) }
                }
                headers["Cookie"] = serializeJsonAsCookies(eapiHeader)
                headers["User-Agent"] = UA_API_PC
                val payload = JSONObject(data.toString()).apply {
                    put("e_r", false)
                    put("header", eapiHeader)
                }
                formFields = NeteaseCrypto.eapi(uri, payload)
                targetUrl = EAPI_DOMAIN + "/eapi/" + uri.removePrefix("/api/")
                needDecrypt = false
            }

            CryptoMode.XEAPI -> {
                val publicKey = ensureXeapiPublicKey()
                val xeapiOs = "android"
                val xeapiAppver = "9.1.65"
                val xeapiOsver = "16"
                val xeapiBuildver = (System.currentTimeMillis() / 1000L).toString()
                val devId = cookies["deviceId"] ?: deviceId

                headers["User-Agent"] = UA_API_ANDROID
                headers["X-Client-Enc-State"] = "ENCRYPTED"
                headers["x-aeapi"] = "true"
                headers["x-deviceid"] = devId
                headers["x-os"] = xeapiOs
                headers["x-osver"] = xeapiOsver
                headers["x-appver"] = xeapiAppver
                headers["x-sdeviceid"] = devId
                headers["x-buildver"] = xeapiBuildver
                cookies["MUSIC_U"]?.takeIf { it.isNotEmpty() }?.let { headers["x-music-u"] = it }

                val xeapiCookies = LinkedHashMap(cookies).apply {
                    put("os", xeapiOs)
                    put("osver", xeapiOsver)
                    put("appver", xeapiAppver)
                    put("buildver", xeapiBuildver)
                    put("sDeviceId", devId)
                }
                headers["Cookie"] = serializeCookies(xeapiCookies)

                val stringData = LinkedHashMap<String, String>()
                val keys = data.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    if (k != "e_r") {
                        stringData[k] = data.opt(k)?.toString().orEmpty()
                    }
                }
                val encrypted = NeteaseCrypto.xeapi(
                    uri = uri,
                    data = stringData,
                    options = NeteaseCrypto.XeapiOptions(
                        publicKeyState = publicKey,
                        sessionId = xeapiSessionId,
                        sessionKey = xeapiSessionKey,
                        os = xeapiOs
                    )
                )
                formFields = mapOf("C" to encrypted.c, "S" to encrypted.s, "R" to encrypted.r)
                targetUrl = XEAPI_DOMAIN + "/xeapi/" + uri.removePrefix("/api/")
                needDecrypt = true
            }
        }

        val postBody = NeteaseCrypto.formEncode(formFields)
        headers["Content-Type"] = "application/x-www-form-urlencoded"

        var lastError: Throwable? = null
        for (attempt in 1..2) {
            try {
                val conn = (URL(targetUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 9_000
                    readTimeout = 12_000
                    doOutput = true
                    instanceFollowRedirects = true
                    for ((k, v) in headers) setRequestProperty(k, v)
                }
                try {
                    conn.outputStream.use { it.write(postBody.toByteArray(Charsets.UTF_8)) }
                    val httpStatus = conn.responseCode
                    val stream = if (httpStatus in 200..399) conn.inputStream else conn.errorStream
                    val rawBytes = stream?.use { it.readBytes() } ?: ByteArray(0)

                    val setCookies = extractSetCookies(conn)
                    if (crypto == CryptoMode.EAPI && cachedNmtid.isEmpty() && nmtidRetriesLeft > 0) {
                        nmtidRetriesLeft--
                        for (c in setCookies) {
                            val m = Regex("(?:^|;\\s*)NMTID=([^;]+)").find(c)
                            if (m != null) {
                                cachedNmtid = m.groupValues[1]
                                sessionCookies["NMTID"] = cachedNmtid
                            }
                        }
                    }
                    if (crypto == CryptoMode.XEAPI) {
                        val ssid = conn.getHeaderField("x-encr-ssid")
                        val sskey = conn.getHeaderField("x-encr-sskey")
                        if (!ssid.isNullOrBlank() && !sskey.isNullOrBlank()) {
                            xeapiSessionId = ssid
                            xeapiSessionKey = sskey
                        }
                    }

                    val bodyJson = if (rawBytes.isEmpty()) {
                        JSONObject().put("code", httpStatus)
                    } else if (needDecrypt) {
                        runCatching { NeteaseCrypto.xeapiResDecrypt(rawBytes) }
                            .getOrElse { JSONObject(rawBytes.toString(Charsets.UTF_8)) }
                    } else {
                        JSONObject(rawBytes.toString(Charsets.UTF_8))
                    }

                    val bizCode = bodyJson.optInt("code", httpStatus)
                    val normalizedStatus = if (bizCode in SPECIAL_STATUS_CODES) 200 else bizCode
                    return RawResponse(
                        status = if (normalizedStatus in 100..599) normalizedStatus else 200,
                        body = bodyJson,
                        setCookies = setCookies
                    )
                } finally {
                    conn.disconnect()
                }
            } catch (t: Throwable) {
                lastError = t
                if (crypto == CryptoMode.XEAPI && attempt == 1) {
                    xeapiPublicKey = null
                    xeapiSessionId = ""
                    xeapiSessionKey = ""
                }
            }
        }
        val reason = lastError?.message ?: AppStrings.get(R.string.error_timeout, "Connection timed out")
        throw IOException(
            AppStrings.get(
                R.string.error_netease_network_timeout,
                reason,
                fallback = "NetEase request failed: $reason"
            ),
            lastError
        )
    }

    private suspend fun ensureXeapiPublicKey(): NeteaseCrypto.XeapiPublicKey {
        xeapiPublicKey?.let { return it }
        return xeapiKeyMutex.withLock {
            xeapiPublicKey?.let { return it }
            val nonce = NeteaseCrypto.randomDigits(16)
            val timestamp = System.currentTimeMillis().toString()
            val form = linkedMapOf(
                "appVersion" to "9.5.61",
                "currentKeyVersion" to "",
                "deviceId" to deviceId,
                "nonce" to nonce,
                "os" to "android",
                "requestType" to "active",
                "signature" to NeteaseCrypto.xeapiSign(timestamp, nonce),
                "t1" to "",
                "t2" to "",
                "timestamp" to timestamp,
                "uid" to ""
            )
            val conn = (URL("$API_DOMAIN/api/bsr/sk/get").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 10_000
                doOutput = true
                setRequestProperty("User-Agent", UA_API_ANDROID)
                setRequestProperty("Content-Type", "application/x-www-form-urlencoded")
                setRequestProperty("Cookie", "deviceId=${URLEncoder.encode(deviceId, "UTF-8")}")
            }
            try {
                conn.outputStream.use { it.write(NeteaseCrypto.formEncode(form).toByteArray(Charsets.UTF_8)) }
                val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                val json = JSONObject(text)
                val payload = json.optJSONObject("data")
                val encryptedData = payload?.optString("encryptedData").orEmpty()
                if (json.optInt("code") != 200 || encryptedData.isEmpty()) {
                    error("Failed to fetch xeapi public key")
                }
                val decrypted = NeteaseCrypto.xeapiDecryptPublicKey(encryptedData)
                if (decrypted.sk.isEmpty()) error("xeapi public key missing sk")
                xeapiPublicKey = decrypted
                decrypted
            } finally {
                conn.disconnect()
            }
        }
    }

    private fun buildProcessedCookies(
        crypto: CryptoMode,
        override: Map<String, String>
    ): Map<String, String> {
        val out = LinkedHashMap<String, String>(sessionCookies)
        out.putAll(override)
        val nuid = out["_ntes_nuid"] ?: NeteaseCrypto.randomHex(16)
        out.putIfAbsent("__remember_me", "true")
        out.putIfAbsent("ntes_kaola_ad", "1")
        out.putIfAbsent("_ntes_nuid", nuid)
        out.putIfAbsent("_ntes_nnid", "$nuid,${System.currentTimeMillis()}")
        out.putIfAbsent("WNMCID", wnmcid)
        out.putIfAbsent("WEVNSM", "1.0.0")
        out.putIfAbsent("os", PC_OS)
        out.putIfAbsent("appver", PC_APPVER)
        out.putIfAbsent("osver", PC_OSVER)
        out.putIfAbsent("channel", PC_CHANNEL)
        out.putIfAbsent("deviceId", deviceId)

        if (out["NMTID"].isNullOrBlank()) {
            if (cachedNmtid.isNotBlank()) {
                out["NMTID"] = cachedNmtid
            } else if (nmtidRetriesLeft <= 0 || crypto != CryptoMode.EAPI) {
                out["NMTID"] = "00O" + NeteaseCrypto.randomHex(19)
            }
        }
        return out
    }

    private fun generateRequestId(): String {
        val rand = Random.nextInt(1000).toString().padStart(4, '0')
        return "${System.currentTimeMillis()}_$rand"
    }

    private fun extractSetCookies(conn: HttpURLConnection): List<String> {
        val result = ArrayList<String>()
        for ((k, values) in conn.headerFields) {
            if (k != null && k.equals("Set-Cookie", ignoreCase = true) && values != null) {
                result.addAll(values)
            }
        }
        return result
    }

    private fun serializeCookies(cookies: Map<String, String>): String =
        cookies.entries.joinToString("; ") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8").replace("+", "%20")}=${URLEncoder.encode(v, "UTF-8").replace("+", "%20")}"
        }

    private fun serializeJsonAsCookies(obj: JSONObject): String {
        val parts = ArrayList<String>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = obj.opt(k)?.toString().orEmpty()
            parts.add("${URLEncoder.encode(k, "UTF-8").replace("+", "%20")}=${URLEncoder.encode(v, "UTF-8").replace("+", "%20")}")
        }
        return parts.joinToString("; ")
    }

    private fun parseCookieString(raw: String): Map<String, String> {
        val out = LinkedHashMap<String, String>()
        val normalized = raw.replace("\n", ";").replace("\r", ";")
        for (part in normalized.split(';')) {
            val eq = part.indexOf('=')
            if (eq <= 0) continue
            val k = part.substring(0, eq).trim()
            val v = part.substring(eq + 1).trim()
            if (k.isNotEmpty() && !k.equals("Path", true) && !k.equals("Domain", true) &&
                !k.equals("Expires", true) && !k.equals("Max-Age", true) && !k.equals("SameSite", true)
            ) {
                out[k] = v
            }
        }
        return out
    }
}
