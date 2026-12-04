package cn.bin.busic

import android.content.ContextWrapper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.bin.busic.data.qqmusic.QqMusicAccount
import cn.bin.busic.data.qqmusic.QqMusicLoginMethod
import cn.bin.busic.data.qqmusic.QqMusicSession
import cn.bin.busic.data.qqmusic.QqMusicSessionStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
class QqMusicSessionInstrumentedTest {
    @Test
    fun sessionIsEncryptedRestoredAndRemovedOnSignOut() {
        val appContext = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = Files.createTempDirectory(appContext.cacheDir.toPath(), "qq-session-test").toFile()
        val context = object : ContextWrapper(appContext) {
            override fun getNoBackupFilesDir(): File = directory
        }
        try {
            val store = QqMusicSessionStore(context)
            val account = QqMusicAccount("123456", "测试账号", "https://example.com/avatar.png")
            val key = "qq-test-music-key"
            val expiry = System.currentTimeMillis() + 60_000L
            store.save(QqMusicSession(account, key, QqMusicLoginMethod.WECHAT, expiry))

            val contents = File(directory, "qq_music_session").readBytes().toString(Charsets.UTF_8)
            assertFalse(contents.contains(key))
            assertFalse(contents.contains(account.nickname))

            val restored = checkNotNull(QqMusicSessionStore(context).load())
            assertEquals(account, restored.account)
            assertEquals(key, restored.musicKey)
            assertEquals(QqMusicLoginMethod.WECHAT, restored.method)
            assertEquals(expiry, restored.expiresAtMs)

            QqMusicSessionStore(context).clear()
            assertNull(store.load())

            store.save(QqMusicSession(account, key, QqMusicLoginMethod.QQ, System.currentTimeMillis() - 1L))
            assertNull(store.load())
            assertFalse(File(directory, "qq_music_session").exists())
        } finally {
            directory.deleteRecursively()
        }
    }
}
