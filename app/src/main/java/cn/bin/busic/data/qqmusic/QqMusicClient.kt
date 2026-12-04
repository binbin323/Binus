package cn.bin.busic.data.qqmusic

import androidx.annotation.StringRes
import cn.bin.busic.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import java.util.UUID
import kotlin.random.Random

enum class QqMusicLoginMethod(
    @StringRes val appNameRes: Int,
    @StringRes val tabLabelRes: Int,
    val packageName: String,
    internal val loginType: Int
) {
    QQ(R.string.qq_music_app_qq, R.string.qq_music_tab_qq, "com.tencent.mobileqq", 2),
    WECHAT(R.string.qq_music_app_wechat, R.string.qq_music_tab_wechat, "com.tencent.mm", 1)
}

data class QqMusicAccount(val id: String, val nickname: String, val avatarUrl: String?)

internal class QqMusicSession(
    val account: QqMusicAccount,
    val musicKey: String,
    val method: QqMusicLoginMethod,
    val expiresAtMs: Long?,
    val encryptedUin: String? = null
)

internal class QqMusicQrCode(val method: QqMusicLoginMethod, val key: String, val image: ByteArray)

internal sealed interface QqMusicQrCheck {
    data object Waiting : QqMusicQrCheck
    data object Scanned : QqMusicQrCheck
    data object Expired : QqMusicQrCheck
    data object Canceled : QqMusicQrCheck
    class Confirmed(val session: QqMusicSession) : QqMusicQrCheck
}

internal object QqMusicClient {
    private const val PTLOGIN = "https://ssl.ptlogin2.qq.com"
    private const val PTLOGIN_REFERER = "https://xui.ptlogin2.qq.com/"
    private const val WECHAT_SITE = "https://open.weixin.qq.com"
    private const val WECHAT_APP_ID = "wx48db31d50e334801"
    private const val MUSICU = "https://u.y.qq.com/cgi-bin/musicu.fcg"
    private const val MUSIC_REFERER = "https://y.qq.com"
    private const val WEB_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
    private const val MUSIC_AGENT = "QQMusic 14090008(android 15)"

    private val qqArgument = Regex("'((?:\\\\.|[^'\\\\])*)'")
    private val weChatUuid = Regex("uuid=([a-zA-Z0-9_-]+)")
    private val weChatStatus = Regex("window\\.wx_errcode\\s*=\\s*(\\d+)")
    private val weChatCode = Regex("window\\.wx_code\\s*=\\s*'([^']*)'")

    suspend fun createQr(method: QqMusicLoginMethod): QqMusicQrCode = when (method) {
        QqMusicLoginMethod.QQ -> {
            val response = request(
                "$PTLOGIN/ptqrshow?appid=716027609&e=2&l=M&s=3&d=72&v=4&t=${Random.nextDouble()}&daid=383&pt_3rd_aid=100497308",
                PTLOGIN_REFERER
            )
            val key = response.cookies["qrsig"] ?: throw IOException("Missing QQ QR key")
            QqMusicQrCode(method, key, response.body)
        }
        QqMusicLoginMethod.WECHAT -> {
            val query = form(
                "appid" to WECHAT_APP_ID,
                "redirect_uri" to redirectUri(method),
                "response_type" to "code",
                "scope" to "snsapi_login",
                "state" to "STATE",
                "href" to "https://y.qq.com/mediastyle/music_v17/src/css/popup_wechat.css#wechat_redirect"
            )
            val page = request("$WECHAT_SITE/connect/qrconnect?$query")
            val key = weChatUuid.find(page.text)?.groupValues?.get(1)
                ?: throw IOException("Missing WeChat QR key")
            val image = request("$WECHAT_SITE/connect/qrcode/$key", "$WECHAT_SITE/connect/qrconnect")
            QqMusicQrCode(method, key, image.body)
        }
    }

    suspend fun checkQr(qr: QqMusicQrCode): QqMusicQrCheck = when (qr.method) {
        QqMusicLoginMethod.QQ -> checkQq(qr.key)
        QqMusicLoginMethod.WECHAT -> checkWeChat(qr.key)
    }

    private suspend fun checkQq(key: String): QqMusicQrCheck {
        val query = form(
            "u1" to "https://graph.qq.com/oauth2.0/login_jump",
            "ptqrtoken" to hash33(key, 0).toString(),
            "ptredirect" to "0", "h" to "1", "t" to "1", "g" to "1", "from_ui" to "1",
            "ptlang" to "2052", "action" to "0-0-${System.currentTimeMillis()}",
            "js_ver" to "20102616", "js_type" to "1", "pt_uistyle" to "40",
            "aid" to "716027609", "daid" to "383", "pt_3rd_aid" to "100497308", "has_onekey" to "1"
        )
        val qrCookie = mapOf("qrsig" to key)
        val response = request("$PTLOGIN/ptqrlogin?$query", PTLOGIN_REFERER, qrCookie)
        val callback = response.text.trim()
        if (!callback.startsWith("ptuiCB(")) throw IOException("Invalid QQ QR status response")
        val args = qqArgument.findAll(callback).map { it.groupValues[1] }.toList()
        return when (args.firstOrNull()) {
            "66" -> QqMusicQrCheck.Waiting
            "67" -> QqMusicQrCheck.Scanned
            "65" -> QqMusicQrCheck.Expired
            "68" -> QqMusicQrCheck.Canceled
            "0" -> {
                val jump = URI(args.getOrNull(2).orEmpty())
                val code = authorizeQq(jump, qrCookie + response.cookies)
                val session = exchangeCode(
                    QqMusicLoginMethod.QQ, code, jump.queryValue("uin"),
                    args.getOrNull(5)?.replace("\\'", "'")
                )
                QqMusicQrCheck.Confirmed(session)
            }
            else -> throw IOException("Unexpected QQ QR status")
        }
    }

    private suspend fun authorizeQq(jump: URI, qrCookies: Map<String, String>): String {
        val host = jump.host?.lowercase().orEmpty()
        val validHost = host == "ptlogin2.graph.qq.com" || host.endsWith(".ptlogin2.graph.qq.com") ||
            host == "ptlogin2.qq.com" || host.endsWith(".ptlogin2.qq.com")
        if (jump.scheme != "https" || !validHost || jump.userInfo != null ||
            jump.port !in listOf(-1, 443) || jump.path != "/check_sig"
        ) throw IOException("Invalid QQ authorization redirect")

        val verified = request(jump.toASCIIString(), PTLOGIN_REFERER, qrCookies, expectRedirect = true)
        val cookies = qrCookies + verified.cookies
        val sessionKey = cookies["p_skey"] ?: cookies["p_sKey"] ?: cookies["skey"] ?: cookies["pskey"]
            ?: throw IOException("Missing QQ authorization session")
        val state = UUID.randomUUID().toString()
        val auth = request(
            "https://graph.qq.com/oauth2.0/authorize", PTLOGIN_REFERER, cookies,
            contentType = "application/x-www-form-urlencoded",
            payload = form(
                "response_type" to "code", "client_id" to "100497308",
                "redirect_uri" to redirectUri(QqMusicLoginMethod.QQ), "scope" to "get_user_info,get_app_friends",
                "state" to state, "switch" to "", "from_ptlogin" to "1", "src" to "1", "update_auth" to "1",
                "openapi" to "1010_1030", "g_tk" to hash33(sessionKey, 5381).toString(),
                "auth_time" to System.currentTimeMillis().toString(), "ui" to UUID.randomUUID().toString()
            ),
            expectRedirect = true
        )
        val redirect = URI(auth.location ?: throw IOException("Missing QQ authorization redirect"))
        if (redirect.scheme != "https" || redirect.host != "y.qq.com" ||
            redirect.path != "/portal/wx_redirect.html" || redirect.queryValue("state") != state
        ) throw IOException("Invalid QQ authorization response")
        return redirect.queryValue("code")?.takeIf(String::isNotBlank)
            ?: throw IOException("Missing QQ authorization code")
    }

    private suspend fun checkWeChat(key: String): QqMusicQrCheck {
        val response = request(
            "https://lp.open.weixin.qq.com/connect/l/qrconnect?uuid=$key&_=${System.currentTimeMillis()}",
            "$WECHAT_SITE/", readTimeout = 35_000
        )
        val text = response.text
        return when (weChatStatus.find(text)?.groupValues?.get(1)) {
            "408" -> QqMusicQrCheck.Waiting
            "404" -> QqMusicQrCheck.Scanned
            "402" -> QqMusicQrCheck.Expired
            "403" -> QqMusicQrCheck.Canceled
            "405" -> {
                val code = weChatCode.find(text)?.groupValues?.get(1)?.takeIf(String::isNotBlank)
                    ?: throw IOException("Missing WeChat authorization code")
                QqMusicQrCheck.Confirmed(exchangeCode(QqMusicLoginMethod.WECHAT, code))
            }
            else -> throw IOException("Invalid WeChat QR status response")
        }
    }

    private suspend fun exchangeCode(
        method: QqMusicLoginMethod,
        code: String,
        qqId: String? = null,
        scannedNickname: String? = null
    ): QqMusicSession {
        val params = JSONObject().put("code", code)
        val login = when (method) {
            QqMusicLoginMethod.QQ -> musicRequest(method, "QQConnectLogin.LoginServer", "QQLogin", params)
            QqMusicLoginMethod.WECHAT -> musicRequest(
                method, "music.login.LoginServer", "Login", params.put("strAppid", WECHAT_APP_ID)
            )
        }
        val id = sequenceOf(login.field("str_musicid"), login.field("musicid"), qqId)
            .filterNotNull().map { it.removePrefix("o") }
            .firstOrNull { it != "0" && it.isNotEmpty() && it.all { char -> char in '0'..'9' } }
            ?: throw IOException("Missing QQ Music account ID")
        val musicKey = login.field("musickey") ?: throw IOException("Missing QQ Music key")
        val nickname = login.field("nick") ?: login.field("nickname")
        val avatar = avatarUrl(login.field("logo") ?: login.field("avatarUrl"))
        val profile = if (nickname == null || avatar == null) fetchProfile(method, id, musicKey) else null
        val account = QqMusicAccount(
            id = id,
            nickname = nickname ?: profile?.field("nick") ?: profile?.field("nickname") ?: profile?.field("name")
                ?: scannedNickname?.takeIf(String::isNotBlank) ?: id,
            avatarUrl = avatar ?: avatarUrl(profile?.field("logo")) ?: qqId?.removePrefix("o")
                ?.takeIf { it.isNotEmpty() && it.all { char -> char in '0'..'9' } }
                ?.let { "https://q.qlogo.cn/headimg_dl?dst_uin=$it&spec=100" }
        )
        val createdAt = login.optLong("musickeyCreateTime")
        val lifetime = login.optLong("keyExpiresIn")
        val expiresAt = if (createdAt > 0 && lifetime > 0) {
            val createdAtMs = if (createdAt < 100_000_000_000L) createdAt * 1000 else createdAt
            createdAtMs + lifetime * 1000
        } else null
        return QqMusicSession(account, musicKey, method, expiresAt, login.field("encryptUin"))
    }

    private suspend fun fetchProfile(method: QqMusicLoginMethod, id: String, key: String): JSONObject? = try {
        musicRequest(method, "music.UserInfo.userInfoServer", "GetLoginUserInfo", JSONObject(), id, key)
            .optJSONObject("info")
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }

    internal suspend fun musicRequest(
        method: QqMusicLoginMethod?,
        module: String,
        operation: String,
        params: JSONObject,
        id: String = "0",
        key: String? = null,
        search: Boolean = false
    ): JSONObject {
        val comm = JSONObject()
            .put("ct", 11).put("cv", 14090008).put("v", 14090008).put("chid", "10003505")
            .put("os_ver", "15").put("phonetype", "24122RKC7C").put("tmeAppID", "qqmusic")
            .put("nettype", "NETWORK_WIFI").put("udid", "0").put("OpenUDID", "0").put("QIMEI36", "0")
            .put("uin", id)
        if (method != null) comm.put("tmeLoginType", method.loginType)
        if (key != null) comm.put("qq", id).put("authst", key)
        if (search) {
            comm.put("tmeAppID", "qqmusiclight").put("cv", "1003006").put("v", "1003006")
        }
        val payload = JSONObject().put("comm", comm).put(
            "request", JSONObject().put("module", module).put("method", operation).put("param", params)
        )
        val root = postMusic(payload, musicCookies(id, key, method), search = search)
        val result = root.optJSONObject("request")
        val code = root.optInt("code", -1).takeIf { it != 0 } ?: result?.optInt("code", -1) ?: -1
        if (code != 0 || result == null) {
            throw QqMusicApiException(code)
        }
        return result.optJSONObject("data") ?: throw IOException("Missing QQ Music response data")
    }

    internal suspend fun postMusic(
        payload: JSONObject,
        cookies: Map<String, String>,
        search: Boolean = false,
        web: Boolean = false
    ): JSONObject {
        val body = payload.toString()
        val endpoint = if (search) {
            "https://u.y.qq.com/cgi-bin/musics.fcg?sign=${signSearchPayload(body)}"
        } else MUSICU
        val response = request(
            endpoint, "$MUSIC_REFERER/", cookies, if (web) WEB_AGENT else MUSIC_AGENT,
            "application/json", body, origin = MUSIC_REFERER.takeIf { web }
        )
        return JSONObject(response.text)
    }

    internal fun musicCookies(id: String, key: String?, method: QqMusicLoginMethod?): Map<String, String> {
        if (key == null || method == null) return mapOf("tmeLoginType" to "-1")
        return buildMap {
            put("uin", id)
            put("qm_str_musicid", id)
            put("qm_keyst", key)
            put("qqmusic_key", key)
            put("tmeLoginType", method.loginType.toString())
            if (method == QqMusicLoginMethod.WECHAT) put("wxuin", id)
        }
    }

    private fun signSearchPayload(body: String): String {
        val digest = java.security.MessageDigest.getInstance("SHA-1").digest(body.toByteArray(Charsets.UTF_8))
        val hash = digest.toHexString()
        val prefix = intArrayOf(23, 14, 6, 36, 16, 7, 19).map { hash[it] }.joinToString("")
        val suffix = intArrayOf(16, 1, 32, 12, 19, 27, 8, 5).map { hash[it] }.joinToString("")
        val mask = intArrayOf(89, 39, 179, 150, 218, 82, 58, 252, 177, 52, 186, 123, 120, 64, 242, 133, 143, 161, 121, 179)
        val middle = java.util.Base64.getEncoder().withoutPadding().encodeToString(
            ByteArray(mask.size) { (mask[it] xor (digest[it].toInt() and 255)).toByte() }
        ).replace("/", "").replace("+", "")
        return "zzc$prefix$middle$suffix".lowercase()
    }

    private class Response(val body: ByteArray, val cookies: Map<String, String>, val location: String?) {
        val text get() = body.toString(Charsets.UTF_8)
    }

    private suspend fun request(
        url: String,
        referer: String? = null,
        cookies: Map<String, String> = emptyMap(),
        agent: String = WEB_AGENT,
        contentType: String? = null,
        payload: String? = null,
        readTimeout: Int = 8_000,
        expectRedirect: Boolean = false,
        origin: String? = null
    ): Response = withContext(Dispatchers.IO) {
        val connection = (URI(url).toURL().openConnection() as HttpURLConnection).apply {
            instanceFollowRedirects = false
            connectTimeout = 8_000
            this.readTimeout = readTimeout
            useCaches = false
            setRequestProperty("User-Agent", agent)
            referer?.let { setRequestProperty("Referer", it) }
            origin?.let { setRequestProperty("Origin", it) }
            if (cookies.isNotEmpty()) {
                setRequestProperty("Cookie", cookies.entries.joinToString("; ") { (name, value) -> "$name=$value" })
            }
        }
        try {
            if (payload != null) {
                val bytes = payload.toByteArray(Charsets.UTF_8)
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", contentType)
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use { it.write(bytes) }
            }
            val status = connection.responseCode
            if (status !in 200..299 && !(expectRedirect && status in 300..399)) {
                throw IOException("QQ Music login HTTP $status")
            }
            val setCookies = buildMap {
                for ((header, values) in connection.headerFields) {
                    if (!header.equals("Set-Cookie", ignoreCase = true)) continue
                    for (value in values.asReversed()) {
                        val pair = value.substringBefore(';')
                        val name = pair.substringBefore('=').trim()
                        val cookie = pair.substringAfter('=', "").trim()
                        if (name.isNotEmpty() && cookie.isNotEmpty()) put(name, cookie)
                    }
                }
            }
            val body = if (expectRedirect) byteArrayOf() else connection.inputStream.use { it.readBytes() }
            Response(body, setCookies, connection.getHeaderField("Location"))
        } finally {
            connection.disconnect()
        }
    }

    private fun redirectUri(method: QqMusicLoginMethod): String =
        "$MUSIC_REFERER/portal/wx_redirect.html?login_type=${if (method == QqMusicLoginMethod.QQ) 1 else 2}&surl=$MUSIC_REFERER/"

    internal fun hash33(value: String, seed: Int): Int =
        value.fold(seed) { hash, char -> hash * 33 + char.code } and Int.MAX_VALUE

    private fun form(vararg fields: Pair<String, String>): String = fields.joinToString("&") { (name, value) ->
        "$name=${URLEncoder.encode(value, "UTF-8")}"
    }

    private fun URI.queryValue(name: String): String? = rawQuery?.split('&')
        ?.firstOrNull { it.substringBefore('=') == name }
        ?.let { java.net.URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }

    private fun JSONObject.field(name: String): String? =
        if (isNull(name)) null else optString(name).takeIf(String::isNotBlank)

    private fun avatarUrl(value: String?): String? = when {
        value == null -> null
        value.startsWith("https://") -> value
        value.startsWith("http://") -> "https://${value.removePrefix("http://")}"
        value.startsWith("//") -> "https:$value"
        else -> null
    }
}

internal class QqMusicApiException(val code: Int) : IOException("QQ Music API error ($code)")
