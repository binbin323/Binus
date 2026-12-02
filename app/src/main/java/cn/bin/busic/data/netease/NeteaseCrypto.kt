package cn.bin.busic.data.netease

import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.math.BigInteger
import java.net.URLEncoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.RSAPublicKey
import java.security.spec.X509EncodedKeySpec
import java.util.Base64
import java.util.zip.GZIPInputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin port of SPlayer-Next's NetEase Cloud Music crypto layer
 * (`electron/main/apis/netease/core/crypto.ts`), supporting:
 * - eapi  (PC client primary protocol: AES-128-ECB + MD5 salt)
 * - weapi (Web API protocol: double AES-128-CBC + raw 1024-bit RSA)
 * - xeapi (Anti-crawl protocol: AES-256-ECB + XOR/rotate + RFC 7748 X25519 ECDH + AES-128-GCM + HMAC-SHA256)
 */
object NeteaseCrypto {

    private const val IV = "0102030405060708"
    private const val PRESET_KEY = "0CoJUm6Qyw8W8jud"
    private const val EAPI_KEY = "e82ckenh8dichen8"
    private const val BASE62 = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789"
    private const val ID_XOR_KEY = "3go8&$8*3*3h0k(2)2"

    private const val PUBLIC_KEY_B64 =
        "MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDgtQn2JZ34ZC28NWYpAUd98iZ3" +
            "7BUrX/aKzmFbt7clFSs6sXqHauqKWqdtLkF2KexO40H1YTX8z2lSgBBOAxLsvakl" +
            "V8k4cBFK9snQXE9/DDaFt6Rr7iVZMldczhC0JNgTz+SHXT6CBHuX3e9SdB1Ua44o" +
            "ncaTWz7OBGLbCiK45wIDAQAB"

    private val XEAPI_STATIC_KEY = hexToBytes(
        "ab1d5a430f6bb04a3f01e81ddd72bd916d5ce591248ac128714806d7f8fb1b84"
    )
    private const val XEAPI_SIGN_KEY =
        "mUHCwVNWJbunMqAHf5MImuirT6plvs6VSFW62MGHstFQxhBGdEoIhLItH3djc4+FB/OKty3+lL2rGeoFBpVe5g=="

    private val secureRandom = SecureRandom()

    private val rsaKey: Pair<BigInteger, BigInteger> by lazy {
        val der = Base64.getDecoder().decode(PUBLIC_KEY_B64)
        val pub = KeyFactory.getInstance("RSA").generatePublic(X509EncodedKeySpec(der)) as RSAPublicKey
        pub.modulus to pub.publicExponent
    }

    data class XeapiPublicKey(
        val version: String,
        val publicKey: String,
        val sk: String
    )

    data class XeapiOptions(
        val publicKeyState: XeapiPublicKey,
        val sessionId: String = "",
        val sessionKey: String = "",
        val os: String = "android",
        val method: String = "POST",
        val contentType: String = "application/x-www-form-urlencoded;charset=utf-8"
    )

    data class XeapiPayload(
        val c: String,
        val s: String,
        val r: String
    )

    // ===== Standard Hashing & Encoding =====

    fun md5Hex(text: String): String {
        val digest = MessageDigest.getInstance("MD5").digest(text.toByteArray(Charsets.UTF_8))
        return bytesToHexLower(digest)
    }

    fun encodeAnonymousUsername(deviceId: String): String {
        val xored = ByteArray(deviceId.length)
        for (i in deviceId.indices) {
            xored[i] = (deviceId[i].code xor ID_XOR_KEY[i % ID_XOR_KEY.length].code).toByte()
        }
        val md5B64 = Base64.getEncoder().encodeToString(MessageDigest.getInstance("MD5").digest(xored))
        return Base64.getEncoder().encodeToString("$deviceId $md5B64".toByteArray(Charsets.UTF_8))
    }

    fun randomHex(byteCount: Int, upper: Boolean = false): String {
        val bytes = ByteArray(byteCount)
        secureRandom.nextBytes(bytes)
        return if (upper) bytesToHexUpper(bytes) else bytesToHexLower(bytes)
    }

    fun randomDigits(length: Int): String {
        val sb = StringBuilder(length)
        repeat(length) { sb.append(secureRandom.nextInt(10)) }
        return sb.toString()
    }

    // ===== EAPI (Primary PC NetEase Protocol) =====

    fun eapi(url: String, data: JSONObject): Map<String, String> {
        val text = data.toString()
        val message = "nobody${url}use${text}md5forencrypt"
        val digest = md5Hex(message)
        val payload = "$url-36cd479b6b5-$text-36cd479b6b5-$digest"
        val encrypted = aesEcbEncrypt(EAPI_KEY.toByteArray(Charsets.UTF_8), payload.toByteArray(Charsets.UTF_8))
        return mapOf("params" to bytesToHexUpper(encrypted))
    }

    fun eapiResDecrypt(rawBytes: ByteArray, isGzip: Boolean = false): JSONObject {
        val decrypted = aesEcbDecrypt(EAPI_KEY.toByteArray(Charsets.UTF_8), rawBytes)
        val plainBytes = if (isGzip || isGzipBytes(decrypted)) gunzip(decrypted) else decrypted
        return JSONObject(plainBytes.toString(Charsets.UTF_8))
    }

    // ===== WEAPI (Web Protocol used by login_status / user_playlist / recommend / like) =====

    fun weapi(data: JSONObject): Map<String, String> {
        val text = data.toString()
        val secretKey = CharArray(16) { BASE62[secureRandom.nextInt(BASE62.length)] }.concatToString()
        val first = Base64.getEncoder().encodeToString(
            aesCbcEncrypt(PRESET_KEY.toByteArray(Charsets.UTF_8), IV.toByteArray(Charsets.UTF_8), text.toByteArray(Charsets.UTF_8))
        )
        val params = Base64.getEncoder().encodeToString(
            aesCbcEncrypt(secretKey.toByteArray(Charsets.UTF_8), IV.toByteArray(Charsets.UTF_8), first.toByteArray(Charsets.UTF_8))
        )
        val encSecKey = rsaNoPaddingEncrypt(secretKey.reversed())
        return mapOf("params" to params, "encSecKey" to encSecKey)
    }

    private fun rsaNoPaddingEncrypt(str: String): String {
        val data = str.toByteArray(Charsets.UTF_8)
        val (modulus, exponent) = rsaKey
        val m = BigInteger(1, data)
        val c = m.modPow(exponent, modulus)
        val raw = c.toByteArray()
        val out = ByteArray(128)
        if (raw.size >= 128) {
            System.arraycopy(raw, raw.size - 128, out, 0, 128)
        } else {
            System.arraycopy(raw, 0, out, 128 - raw.size, raw.size)
        }
        return bytesToHexLower(out)
    }

    // ===== XEAPI (Anti-Crawl CSR Protocol used by register_anonimous & song_url v1) =====

    fun xeapiSign(timestamp: String, nonce: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(XEAPI_SIGN_KEY.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal((timestamp + nonce).toByteArray(Charsets.UTF_8))
        return Base64.getEncoder().encodeToString(digest)
    }

    fun xeapiDecryptPublicKey(encryptedDataB64: String): XeapiPublicKey {
        val raw = Base64.getDecoder().decode(encryptedDataB64)
        val decrypted = aesEcbDecrypt(XEAPI_STATIC_KEY, raw).toString(Charsets.UTF_8)
        val json = JSONObject(decrypted)
        return XeapiPublicKey(
            version = json.optString("version"),
            publicKey = json.optString("publicKey"),
            sk = json.optString("sk")
        )
    }

    fun xeapi(uri: String, data: Map<String, String>, options: XeapiOptions): XeapiPayload {
        val activeSessionKey = options.sessionKey.takeIf { it.isNotEmpty() }?.toByteArray(Charsets.UTF_8)
        val dynamicKey = activeSessionKey ?: ByteArray(16).also { secureRandom.nextBytes(it) }
        val plaintext = buildXeapiPlaintext(uri, data, options).toByteArray(Charsets.UTF_8)
        val layer1 = aesEcbEncrypt(XEAPI_STATIC_KEY, plaintext)
        val mid = xeapiMidTransform(layer1)
        val cBytes = aesEcbEncrypt(dynamicKey, mid)
        val sBytes = xeapiEncryptS(dynamicKey, options.publicKeyState, options.os)
        val meta = "${options.publicKeyState.version}|${if (activeSessionKey != null) options.sessionId else ""}"
        val rBytes = aesEcbEncrypt(XEAPI_STATIC_KEY, meta.toByteArray(Charsets.UTF_8))
        return XeapiPayload(
            c = Base64.getUrlEncoder().withoutPadding().encodeToString(cBytes),
            s = Base64.getEncoder().encodeToString(sBytes),
            r = Base64.getEncoder().encodeToString(rBytes)
        )
    }

    fun xeapiResDecrypt(rawBytes: ByteArray): JSONObject {
        val decrypted = aesEcbDecrypt(EAPI_KEY.toByteArray(Charsets.UTF_8), rawBytes)
        val plainBytes = if (isGzipBytes(decrypted)) gunzip(decrypted) else decrypted
        return JSONObject(plainBytes.toString(Charsets.UTF_8))
    }

    private fun buildXeapiPlaintext(
        uri: String,
        data: Map<String, String>,
        options: XeapiOptions
    ): String {
        val fields = JSONObject()
        val mediaType = options.contentType.substringBefore(';').lowercase()
        if (mediaType != "application/x-www-form-urlencoded") {
            fields.put("contentType", options.contentType)
        }
        val method = options.method.uppercase()
        if (method != "POST") {
            fields.put("method", method)
        }
        val existingQuery = uri.substringAfter('?', "")
        val filtered = data.filterKeys { it != "e_r" }
        val encodedBody = formEncode(filtered)
        if (encodedBody.isNotEmpty()) {
            if (mediaType == "application/x-www-form-urlencoded") {
                fields.put("content", encodedBody)
            } else {
                fields.put("body", Base64.getEncoder().encodeToString(encodedBody.toByteArray(Charsets.UTF_8)))
            }
        }
        fields.put(
            "queryString",
            if (existingQuery.isNotEmpty()) "$existingQuery&e_r=true" else "e_r=true"
        )
        return fields.toString()
    }

    private fun xeapiMidTransform(ciphertext: ByteArray): ByteArray {
        val random = ByteArray(16).also { secureRandom.nextBytes(it) }
        val xored = ByteArray(ciphertext.size)
        for (i in ciphertext.indices) {
            xored[i] = (ciphertext[i].toInt() xor random[i and 0x0f].toInt()).toByte()
        }
        val rot = if (xored.isNotEmpty()) (random[0].toInt() and 0x0f) % xored.size else 0
        val out = ByteArray(16 + xored.size)
        System.arraycopy(random, 0, out, 0, 16)
        if (xored.isNotEmpty()) {
            val tailLen = xored.size - rot
            System.arraycopy(xored, rot, out, 16, tailLen)
            System.arraycopy(xored, 0, out, 16 + tailLen, rot)
        }
        return out
    }

    private fun xeapiEncryptS(
        dynamicKey: ByteArray,
        publicKeyState: XeapiPublicKey,
        os: String
    ): ByteArray {
        val peerPublic = Base64.getDecoder().decode(publicKeyState.publicKey)
        val ephemeralPrivate = ByteArray(32).also { secureRandom.nextBytes(it) }
        val ephemeralPublic = X25519.publicFromPrivate(ephemeralPrivate)
        val sharedSecret = X25519.scalarMult(ephemeralPrivate, peerPublic)
        val aesKey = deriveX25519AesKey(sharedSecret, ephemeralPublic)

        val iv = ByteArray(12).also { secureRandom.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(aesKey, "AES"), GCMParameterSpec(128, iv))
        val envelope = "${Base64.getEncoder().encodeToString(dynamicKey)}|$os|${publicKeyState.sk}"
        // In JCE AES/GCM, doFinal returns ciphertext || 16-byte auth tag
        val encryptedWithTag = cipher.doFinal(envelope.toByteArray(Charsets.UTF_8))

        val out = ByteArray(32 + 12 + encryptedWithTag.size)
        System.arraycopy(ephemeralPublic, 0, out, 0, 32)
        System.arraycopy(iv, 0, out, 32, 12)
        System.arraycopy(encryptedWithTag, 0, out, 44, encryptedWithTag.size)
        return out
    }

    private fun deriveX25519AesKey(sharedSecret: ByteArray, ephemeralPublic: ByteArray): ByteArray {
        val zeroKey = ByteArray(32)
        val prkMac = Mac.getInstance("HmacSHA256")
        prkMac.init(SecretKeySpec(zeroKey, "HmacSHA256"))
        val prk = prkMac.doFinal(if (sharedSecret.isNotEmpty()) sharedSecret else zeroKey)

        val okmMac = Mac.getInstance("HmacSHA256")
        okmMac.init(SecretKeySpec(prk, "HmacSHA256"))
        okmMac.update(ephemeralPublic)
        okmMac.update(byteArrayOf(1))
        return okmMac.doFinal().copyOfRange(0, 16)
    }

    // ===== AES / Compression / Form Helpers =====

    private fun aesEcbEncrypt(key: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(plaintext)
    }

    private fun aesEcbDecrypt(key: ByteArray, ciphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"))
        return cipher.doFinal(ciphertext)
    }

    private fun aesCbcEncrypt(key: ByteArray, iv: ByteArray, plaintext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/CBC/PKCS5Padding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return cipher.doFinal(plaintext)
    }

    private fun isGzipBytes(bytes: ByteArray): Boolean =
        bytes.size >= 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()

    private fun gunzip(bytes: ByteArray): ByteArray =
        GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }

    fun formEncode(params: Map<String, String>): String =
        params.entries.joinToString("&") { (k, v) ->
            "${URLEncoder.encode(k, "UTF-8").replace("+", "%20")}=${URLEncoder.encode(v, "UTF-8").replace("+", "%20")}"
        }

    fun bytesToHexUpper(bytes: ByteArray): String {
        val hex = "0123456789ABCDEF"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = hex[v ushr 4]
            out[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(out)
    }

    fun bytesToHexLower(bytes: ByteArray): String {
        val hex = "0123456789abcdef"
        val out = CharArray(bytes.size * 2)
        for (i in bytes.indices) {
            val v = bytes[i].toInt() and 0xFF
            out[i * 2] = hex[v ushr 4]
            out[i * 2 + 1] = hex[v and 0x0F]
        }
        return String(out)
    }

    fun hexToBytes(hex: String): ByteArray {
        val len = hex.length / 2
        val out = ByteArray(len)
        for (i in 0 until len) {
            out[i] = ((Character.digit(hex[i * 2], 16) shl 4) + Character.digit(hex[i * 2 + 1], 16)).toByte()
        }
        return out
    }

    /**
     * Pure-Kotlin RFC 7748 Curve25519 (X25519) Montgomery ladder using BigInteger.
     * Avoids Android/JCE provider inconsistencies across OEM ROMs and API levels.
     */
    private object X25519 {
        private val P = BigInteger.ONE.shiftLeft(255).subtract(BigInteger.valueOf(19))
        private val A24 = BigInteger.valueOf(121665)
        private val BASE_POINT = ByteArray(32).apply { this[0] = 9 }

        fun publicFromPrivate(privateKey: ByteArray): ByteArray = scalarMult(privateKey, BASE_POINT)

        fun scalarMult(scalar: ByteArray, uBytes: ByteArray): ByteArray {
            val k = decodeScalar25519(scalar)
            val u = decodeUCoordinate(uBytes)
            var x1 = u
            var x2 = BigInteger.ONE
            var z2 = BigInteger.ZERO
            var x3 = u
            var z3 = BigInteger.ONE
            var swap = 0

            for (t in 254 downTo 0) {
                val kt = if (k.testBit(t)) 1 else 0
                swap = swap xor kt
                if (swap != 0) {
                    val tx = x2; x2 = x3; x3 = tx
                    val tz = z2; z2 = z3; z3 = tz
                }
                swap = kt

                val a = x2.add(z2).mod(P)
                val aa = a.multiply(a).mod(P)
                val b = x2.subtract(z2).mod(P)
                val bb = b.multiply(b).mod(P)
                val e = aa.subtract(bb).mod(P)
                val c = x3.add(z3).mod(P)
                val d = x3.subtract(z3).mod(P)
                val da = d.multiply(a).mod(P)
                val cb = c.multiply(b).mod(P)

                val x3Sum = da.add(cb).mod(P)
                x3 = x3Sum.multiply(x3Sum).mod(P)
                val z3Diff = da.subtract(cb).mod(P)
                z3 = x1.multiply(z3Diff.multiply(z3Diff).mod(P)).mod(P)
                x2 = aa.multiply(bb).mod(P)
                z2 = e.multiply(aa.add(A24.multiply(e)).mod(P)).mod(P)
            }
            if (swap != 0) {
                x2 = x3
                z2 = z3
            }
            val result = x2.multiply(z2.modPow(P.subtract(BigInteger.TWO), P)).mod(P)
            return encodeUCoordinate(result)
        }

        private fun decodeScalar25519(k: ByteArray): BigInteger {
            val clamped = k.copyOf(32)
            clamped[0] = (clamped[0].toInt() and 248).toByte()
            clamped[31] = ((clamped[31].toInt() and 127) or 64).toByte()
            return decodeLittleEndian(clamped)
        }

        private fun decodeUCoordinate(u: ByteArray): BigInteger {
            val copy = u.copyOf(32)
            copy[31] = (copy[31].toInt() and 127).toByte()
            return decodeLittleEndian(copy).mod(P)
        }

        private fun decodeLittleEndian(bytes: ByteArray): BigInteger {
            val be = ByteArray(bytes.size)
            for (i in bytes.indices) be[bytes.size - 1 - i] = bytes[i]
            return BigInteger(1, be)
        }

        private fun encodeUCoordinate(value: BigInteger): ByteArray {
            val be = value.mod(P).toByteArray()
            val out = ByteArray(32)
            var idx = 0
            for (i in be.size - 1 downTo 0) {
                if (idx >= 32) break
                out[idx++] = be[i]
            }
            return out
        }
    }
}
