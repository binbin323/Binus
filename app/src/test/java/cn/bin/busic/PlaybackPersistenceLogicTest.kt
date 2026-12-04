package cn.bin.busic

import cn.bin.busic.data.PersistedPlaybackState
import cn.bin.busic.data.clampRestoredPositionMs
import cn.bin.busic.data.sliceQueueAroundCurrent
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.TrackSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackPersistenceLogicTest {

    private fun fakeTrack(index: Int, source: TrackSource = TrackSource.LOCAL): AudioTrack = AudioTrack(
        id = "track_$index",
        title = "Song $index",
        artist = "Artist $index",
        album = "Album $index",
        uri = when (source) {
            TrackSource.LOCAL -> "file:///sdcard/Music/song_$index.flac"
            TrackSource.ONLINE -> "https://example.com/song_$index.mp3"
            TrackSource.NETEASE -> "netease://song/${10000L + index}"
            TrackSource.QQ_MUSIC -> "qqmusic://song/test$index"
        },
        durationMs = 240_000L,
        source = source,
        neteaseSongId = if (source == TrackSource.NETEASE) 10000L + index else null
    )

    @Test
    fun sliceQueueAroundCurrent_keepsSmallQueueIntact() {
        val tracks = (0 until 24).map { fakeTrack(it) }
        val (sliced, idx) = sliceQueueAroundCurrent(tracks, currentIndex = 7, maxSize = 200)
        assertEquals(24, sliced.size)
        assertEquals(7, idx)
        assertEquals("track_7", sliced[idx].id)
    }

    @Test
    fun sliceQueueAroundCurrent_centersWindowAroundDeepIndex() {
        val tracks = (0 until 500).map { fakeTrack(it) }
        val (sliced, idx) = sliceQueueAroundCurrent(tracks, currentIndex = 350, maxSize = 200)
        assertEquals(200, sliced.size)
        assertEquals(100, idx)
        assertEquals("track_350", sliced[idx].id)
        assertEquals("track_250", sliced.first().id)
        assertEquals("track_449", sliced.last().id)
    }

    @Test
    fun sliceQueueAroundCurrent_clampsAtTailOfLargeQueue() {
        val tracks = (0 until 500).map { fakeTrack(it) }
        val (sliced, idx) = sliceQueueAroundCurrent(tracks, currentIndex = 495, maxSize = 200)
        assertEquals(200, sliced.size)
        assertEquals(195, idx)
        assertEquals("track_495", sliced[idx].id)
        assertEquals("track_300", sliced.first().id)
        assertEquals("track_499", sliced.last().id)
    }

    @Test
    fun sliceQueueAroundCurrent_handlesEmptyQueue() {
        val (sliced, idx) = sliceQueueAroundCurrent(emptyList(), currentIndex = 0, maxSize = 200)
        assertEquals(0, sliced.size)
        assertEquals(-1, idx)
    }

    @Test
    fun clampRestoredPositionMs_clampsAndResetsNearEnd() {
        assertEquals(0L, clampRestoredPositionMs(-500L, 200_000L))
        assertEquals(0L, clampRestoredPositionMs(0L, 200_000L))
        assertEquals(45_123L, clampRestoredPositionMs(45_123L, 200_000L))
        // Within 1.5s of track end -> restart cleanly from 0
        assertEquals(0L, clampRestoredPositionMs(198_600L, 200_000L))
        assertEquals(0L, clampRestoredPositionMs(250_000L, 200_000L))
        // Unknown duration (0L) preserves positive position
        assertEquals(33_000L, clampRestoredPositionMs(33_000L, 0L))
    }

    @Test
    fun persistedPlaybackState_resolvesCurrentTrackByIndexOrId() {
        val tracks = listOf(fakeTrack(0), fakeTrack(1, TrackSource.NETEASE), fakeTrack(2))
        val byIndex = PersistedPlaybackState(
            queue = tracks,
            currentIndex = 1,
            currentTrackId = "track_1",
            positionMs = 12_000L,
            playMode = PlayMode.SHUFFLE
        )
        assertEquals("track_1", byIndex.currentTrack?.id)

        val byIdFallback = PersistedPlaybackState(
            queue = tracks,
            currentIndex = 99,
            currentTrackId = "track_2"
        )
        assertEquals("track_2", byIdFallback.currentTrack?.id)

        assertNull(PersistedPlaybackState().currentTrack)
    }
}
