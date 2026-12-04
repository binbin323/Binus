package cn.bin.busic

import android.content.ContentValues
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.bin.busic.data.LocalAudioScanner
import cn.bin.busic.data.localAudioFile
import cn.bin.busic.data.lyrics.EmbeddedLyricsReader
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.UUID

@RunWith(AndroidJUnit4::class)
class MediaStoreAudioInstrumentedTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val resolver = context.contentResolver

    @Test
    fun scansPublishedAudioAndKeepsItsLegacyTrackId() = runBlocking {
        val uri = insertAudio("wav", "audio/wav")
        try {
            resolver.openOutputStream(uri)!!.use { it.write(waveFile()) }
            val scanner = LocalAudioScanner(context)
            assertTrue(scanner.scanAll().none { it.uri == uri.toString() })
            resolver.update(uri, ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }, null, null)

            val track = withTimeout(10_000) {
                var found = scanner.scanAll().firstOrNull { it.uri == uri.toString() }
                while (found == null) {
                    delay(100)
                    found = scanner.scanAll().firstOrNull { it.uri == uri.toString() }
                }
                found
            }
            assertEquals("Busic MediaStore Test", track.folderName)
            assertEquals("WAV", track.formatBadge)
            val oldPath = checkNotNull(localAudioFile(context, uri)).canonicalPath
            val legacyHash = MessageDigest.getInstance("SHA-256").digest(oldPath.toByteArray())
                .take(8).joinToString("") { "%02x".format(it) }
            assertEquals("local_$legacyHash", track.id)
            MediaMetadataRetriever().use { retriever ->
                retriever.setDataSource(context, Uri.parse(track.uri))
                assertEquals("4000", retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION))
            }
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    @Test
    fun readsEmbeddedLyricsThroughTheMediaStoreUri() {
        val uri = insertAudio("mp3", "audio/mpeg")
        try {
            val lyrics = "[00:01.00]MediaStore lyrics"
            val frameData = byteArrayOf(3, 101, 110, 103, 0) + lyrics.toByteArray()
            val id3 = ByteBuffer.allocate(20 + frameData.size)
                .put("ID3".toByteArray()).put(byteArrayOf(3, 0, 0, 0, 0, 0, (10 + frameData.size).toByte()))
                .put("USLT".toByteArray()).putInt(frameData.size).putShort(0).put(frameData).array()
            resolver.openOutputStream(uri)!!.use { it.write(id3) }
            assertEquals(lyrics, EmbeddedLyricsReader.readFromUri(resolver, uri, "mp3"))
        } finally {
            resolver.delete(uri, null, null)
        }
    }

    private fun insertAudio(extension: String, mimeType: String): Uri = checkNotNull(resolver.insert(
        MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
        ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, "${UUID.randomUUID()}.$extension")
            put(MediaStore.Audio.Media.MIME_TYPE, mimeType)
            put(MediaStore.Audio.Media.RELATIVE_PATH, "Music/Busic MediaStore Test/")
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
    ))

    private fun waveFile(): ByteArray {
        val rate = 8000
        val sampleBytes = rate * 4 * Short.SIZE_BYTES
        return ByteBuffer.allocate(44 + sampleBytes).order(ByteOrder.LITTLE_ENDIAN)
            .put("RIFF".toByteArray()).putInt(36 + sampleBytes)
            .put("WAVEfmt ".toByteArray()).putInt(16).putShort(1).putShort(1)
            .putInt(rate).putInt(rate * Short.SIZE_BYTES).putShort(2).putShort(16)
            .put("data".toByteArray()).putInt(sampleBytes).array()
    }
}
