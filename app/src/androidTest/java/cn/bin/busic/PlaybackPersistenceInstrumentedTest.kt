package cn.bin.busic

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cn.bin.busic.data.BusicPersistence
import cn.bin.busic.data.PersistedBusicData
import cn.bin.busic.data.PersistedPlaybackState
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.TrackSource
import cn.bin.busic.playback.AudioTrackMediaItemCodec
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PlaybackPersistenceInstrumentedTest {

    private lateinit var tempDir: File
    private lateinit var persistence: BusicPersistence

    @Before
    fun setUp() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        tempDir = File(ctx.cacheDir, "playback_persist_test_${System.nanoTime()}").apply { mkdirs() }
        persistence = BusicPersistence(tempDir)
    }

    @After
    fun tearDown() {
        tempDir.deleteRecursively()
    }

    private fun sampleMixedQueue(): List<AudioTrack> = listOf(
        AudioTrack(
            id = "local_0123456789abcdef",
            title = "晴天",
            artist = "周杰伦",
            album = "叶惠美",
            uri = "file:///sdcard/Music/qingtian.flac",
            albumArtUri = "content://media/external/audio/albumart/42",
            durationMs = 269_000L,
            folderName = "Music",
            folderPath = "/sdcard/Music",
            formatBadge = "FLAC",
            isLossless = true,
            isHiRes = true,
            source = TrackSource.LOCAL,
            dateAddedSec = 1710000000L
        ),
        AudioTrack(
            id = "ncm_186016",
            title = "晴天 (网易云)",
            artist = "周杰伦",
            album = "叶惠美",
            uri = "netease://song/186016",
            albumArtUri = "https://p1.music.126.net/example/cover.jpg",
            durationMs = 269_500L,
            folderName = "网易云音乐",
            folderPath = "网易云/热门",
            formatBadge = "SQ",
            isLossless = true,
            isHiRes = false,
            source = TrackSource.NETEASE,
            sourceId = "ncm_pl_1",
            neteaseSongId = 186016L,
            dateAddedSec = 1710000001L
        ),
        AudioTrack(
            id = "online_abc",
            title = "Lofi Radio",
            artist = "Stream",
            album = "Live",
            uri = "https://stream.example.com/lofi.mp3",
            albumArtUri = null,
            durationMs = 180_000L,
            folderName = "在线曲单",
            folderPath = "https://stream.example.com",
            formatBadge = "在线",
            isLossless = false,
            isHiRes = false,
            source = TrackSource.ONLINE,
            sourceId = "src_1",
            dateAddedSec = 1710000002L
        )
    )

    @Test
    fun saveAndLoadLastPlayback_roundTripsAllTrackSourcesAndPosition() {
        val queue = sampleMixedQueue()
        val state = PersistedPlaybackState(
            queue = queue,
            currentIndex = 1,
            currentTrackId = queue[1].id,
            positionMs = 83_450L,
            playMode = PlayMode.SHUFFLE,
            updatedAtMs = 1712345678900L
        )

        persistence.saveLastPlaybackBlocking(state)
        val loaded = persistence.loadLastPlaybackBlocking()

        assertNotNull(loaded)
        assertEquals(3, loaded!!.queue.size)
        assertEquals(1, loaded.currentIndex)
        assertEquals("ncm_186016", loaded.currentTrackId)
        assertEquals(83_450L, loaded.positionMs)
        assertEquals(PlayMode.SHUFFLE, loaded.playMode)
        assertEquals(queue, loaded.queue)
    }

    @Test
    fun updateLastPlaybackPosition_updatesTrackAndPositionWhilePreservingQueue() {
        val queue = sampleMixedQueue()
        persistence.saveLastPlaybackBlocking(
            PersistedPlaybackState(
                queue = queue,
                currentIndex = 0,
                currentTrackId = queue[0].id,
                positionMs = 10_000L,
                playMode = PlayMode.ORDER
            )
        )

        persistence.updateLastPlaybackPositionBlocking(
            trackId = queue[2].id,
            positionMs = 54_321L,
            playMode = PlayMode.SINGLE,
            fallbackTrack = queue[2]
        )

        val loaded = persistence.loadLastPlaybackBlocking()
        assertNotNull(loaded)
        assertEquals(3, loaded!!.queue.size)
        assertEquals(2, loaded.currentIndex)
        assertEquals(queue[2].id, loaded.currentTrackId)
        assertEquals(54_321L, loaded.positionMs)
        assertEquals(PlayMode.SINGLE, loaded.playMode)
    }

    @Test
    fun saveEmptyQueue_removesPersistedPlaybackFile() {
        val queue = sampleMixedQueue()
        persistence.saveLastPlaybackBlocking(
            PersistedPlaybackState(queue = queue, currentIndex = 0, currentTrackId = queue[0].id)
        )
        assertNotNull(persistence.loadLastPlaybackBlocking())

        persistence.saveLastPlaybackBlocking(PersistedPlaybackState())
        assertNull(persistence.loadLastPlaybackBlocking())
    }

    @Test
    fun corruptedPlaybackFile_returnsNullSafely() {
        File(tempDir, "busic_playback.json").writeText("{not-valid-json", Charsets.UTF_8)
        assertNull(persistence.loadLastPlaybackBlocking())
    }

    @Test
    fun mediaItemCodec_roundTripsAllTrackFields() {
        val queue = sampleMixedQueue()
        queue.forEach { original ->
            val mediaItem = AudioTrackMediaItemCodec.toMediaItem(original)
            val decoded = AudioTrackMediaItemCodec.fromMediaItem(mediaItem)
            assertEquals(original, decoded)
        }
    }

    @Test
    fun onboardingFlag_defaultsFalseForFreshInstallAndTrueForLegacyUsers() = runBlocking {
        // Fresh install: no state file
        assertFalse(persistence.load().hasCompletedOnboarding)

        // Legacy state file without hasCompletedOnboarding key but with existing user history
        File(tempDir, "busic_state.json").writeText(
            """{"recents":["local_1"],"favorites":["local_1"]}""",
            Charsets.UTF_8
        )
        assertTrue(persistence.load().hasCompletedOnboarding)

        // Explicit flag round-trip
        persistence.save(PersistedBusicData(hasCompletedOnboarding = true))
        assertTrue(persistence.load().hasCompletedOnboarding)

        persistence.save(PersistedBusicData(hasCompletedOnboarding = false))
        assertFalse(persistence.load().hasCompletedOnboarding)
    }
}
