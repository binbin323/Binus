package cn.bin.busic.data.qqmusic

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import org.json.JSONObject
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal class QqMusicSessionStore(context: Context) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "qq_music_session"))

    fun load(): QqMusicSession? = synchronized(fileLock) {
        val bytes = try {
            file.readFully()
        } catch (_: FileNotFoundException) {
            return@synchronized null
        }
        require(bytes.size > IV_LENGTH)
        val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: return@synchronized null
        val cipher = Cipher.getInstance(TRANSFORMATION).apply {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, bytes, 0, IV_LENGTH))
        }
        val json = JSONObject(cipher.doFinal(bytes, IV_LENGTH, bytes.size - IV_LENGTH).toString(Charsets.UTF_8))
        val expiresAt = json.optLong("expiresAtMs").takeIf { it > 0 }
        if (expiresAt != null && expiresAt <= System.currentTimeMillis()) {
            clear()
            return@synchronized null
        }
        QqMusicSession(
            QqMusicAccount(json.getString("id"), json.getString("nickname"), json.optString("avatarUrl").ifEmpty { null }),
            json.getString("musicKey"),
            QqMusicLoginMethod.valueOf(json.getString("method")),
            expiresAt,
            json.optString("encryptedUin").ifEmpty { null }
        )
    }

    fun save(session: QqMusicSession) = synchronized(fileLock) {
        val json = JSONObject()
            .put("id", session.account.id)
            .put("nickname", session.account.nickname)
            .put("avatarUrl", session.account.avatarUrl)
            .put("musicKey", session.musicKey)
            .put("method", session.method.name)
            .put("expiresAtMs", session.expiresAtMs)
            .put("encryptedUin", session.encryptedUin)
        val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey ?: generateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }
        check(cipher.iv.size == IV_LENGTH)
        val bytes = cipher.iv + cipher.doFinal(json.toString().toByteArray(Charsets.UTF_8))
        val stream = file.startWrite()
        try {
            stream.write(bytes)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
    }

    fun clear(): Unit = synchronized(fileLock) {
        file.delete()
        try {
            file.openRead().close()
        } catch (e: FileNotFoundException) {
            if (file.baseFile.exists()) throw e
            return@synchronized
        }
        throw IOException("Could not delete QQ Music session")
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }

    private fun generateKey(): SecretKey = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        .apply {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
        }.generateKey()

    private companion object {
        val fileLock = Any()
        const val KEY_ALIAS = "busic.qq_music.session"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val IV_LENGTH = 12
    }
}
