package cn.bin.busic.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import cn.bin.busic.R
import cn.bin.busic.data.clampRestoredPositionMs
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.TrackSource
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

internal object AudioTrackMediaItemCodec {
    private const val EXTRA_TRACK_URI = "busic_uri"
    private const val EXTRA_ALBUM_ART_URI = "busic_album_art_uri"
    private const val EXTRA_DURATION_MS = "busic_duration_ms"
    private const val EXTRA_FOLDER_NAME = "busic_folder_name"
    private const val EXTRA_FOLDER_PATH = "busic_folder_path"
    private const val EXTRA_FORMAT_BADGE = "busic_format_badge"
    private const val EXTRA_IS_LOSSLESS = "busic_is_lossless"
    private const val EXTRA_IS_HIRES = "busic_is_hires"
    private const val EXTRA_SOURCE = "busic_source"
    private const val EXTRA_SOURCE_ID = "busic_source_id"
    private const val EXTRA_NETEASE_SONG_ID = "busic_netease_song_id"
    private const val EXTRA_DATE_ADDED_SEC = "busic_date_added_sec"

    fun toMediaItem(track: AudioTrack): MediaItem {
        val extras = Bundle().apply {
            putString(EXTRA_TRACK_URI, track.uri)
            if (!track.albumArtUri.isNullOrBlank()) {
                putString(EXTRA_ALBUM_ART_URI, track.albumArtUri)
            }
            putLong(EXTRA_DURATION_MS, track.durationMs)
            putString(EXTRA_FOLDER_NAME, track.folderName)
            putString(EXTRA_FOLDER_PATH, track.folderPath)
            putString(EXTRA_FORMAT_BADGE, track.formatBadge)
            putBoolean(EXTRA_IS_LOSSLESS, track.isLossless)
            putBoolean(EXTRA_IS_HIRES, track.isHiRes)
            putString(EXTRA_SOURCE, track.source.name)
            if (!track.sourceId.isNullOrBlank()) {
                putString(EXTRA_SOURCE_ID, track.sourceId)
            }
            if (track.neteaseSongId != null && track.neteaseSongId > 0L) {
                putLong(EXTRA_NETEASE_SONG_ID, track.neteaseSongId)
            }
            putLong(EXTRA_DATE_ADDED_SEC, track.dateAddedSec)
        }
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setExtras(extras)
        if (!track.albumArtUri.isNullOrBlank()) {
            metadataBuilder.setArtworkUri(Uri.parse(track.albumArtUri))
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uri))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    fun fromMediaItem(item: MediaItem?): AudioTrack? {
        if (item == null) return null
        val id = item.mediaId.trim()
        val extras = item.mediaMetadata.extras
        val uri = extras?.getString(EXTRA_TRACK_URI)?.takeIf { it.isNotBlank() }
            ?: item.localConfiguration?.uri?.toString()?.takeIf { it.isNotBlank() }
            ?: return null
        if (id.isEmpty()) return null
        val source = runCatching {
            TrackSource.valueOf(extras?.getString(EXTRA_SOURCE) ?: TrackSource.LOCAL.name)
        }.getOrDefault(
            when {
                uri.startsWith("netease://") -> TrackSource.NETEASE
                uri.startsWith("qqmusic://") -> TrackSource.QQ_MUSIC
                uri.startsWith("http://") || uri.startsWith("https://") -> TrackSource.ONLINE
                else -> TrackSource.LOCAL
            }
        )
        val ncmId = extras?.getLong(EXTRA_NETEASE_SONG_ID, 0L)?.takeIf { it > 0L }
            ?: if (source == TrackSource.NETEASE) id.removePrefix("ncm_").toLongOrNull() else null
        return AudioTrack(
            id = id,
            title = item.mediaMetadata.title?.toString().orEmpty(),
            artist = item.mediaMetadata.artist?.toString().orEmpty(),
            album = item.mediaMetadata.albumTitle?.toString().orEmpty(),
            uri = uri,
            albumArtUri = extras?.getString(EXTRA_ALBUM_ART_URI)?.ifEmpty { null }
                ?: item.mediaMetadata.artworkUri?.toString()?.ifEmpty { null },
            durationMs = extras?.getLong(EXTRA_DURATION_MS, 0L) ?: 0L,
            folderName = extras?.getString(EXTRA_FOLDER_NAME).orEmpty(),
            folderPath = extras?.getString(EXTRA_FOLDER_PATH).orEmpty(),
            formatBadge = extras?.getString(EXTRA_FORMAT_BADGE)?.ifEmpty { null }
                ?: AppStrings.get(R.string.common_audio, "Audio"),
            isLossless = extras?.getBoolean(EXTRA_IS_LOSSLESS, false) ?: false,
            isHiRes = extras?.getBoolean(EXTRA_IS_HIRES, false) ?: false,
            source = source,
            sourceId = extras?.getString(EXTRA_SOURCE_ID)?.ifEmpty { null },
            neteaseSongId = ncmId,
            dateAddedSec = extras?.getLong(EXTRA_DATE_ADDED_SEC, 0L) ?: 0L
        )
    }

    fun derivePlayMode(player: Player): PlayMode = when {
        player.repeatMode == Player.REPEAT_MODE_ONE -> PlayMode.SINGLE
        player.shuffleModeEnabled -> PlayMode.SHUFFLE
        else -> PlayMode.ORDER
    }
}

@Immutable
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val durationMs: Long = 0L
) {
    val progress: Float
        get() = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
}

@Immutable
data class PlaybackSnapshot(
    val queue: List<AudioTrack> = emptyList(),
    val currentIndex: Int = -1,
    val currentTrack: AudioTrack? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val playMode: PlayMode = PlayMode.ORDER,
    val errorMessage: String? = null
)

class BusicPlayerEngine(
    context: Context,
    private val onTrackStarted: (AudioTrack) -> Unit,
    private val onTrackAutoTransition: () -> Boolean,
    private val onPlaybackPaused: () -> Unit = {}
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private val pendingActions = mutableListOf<(MediaController) -> Unit>()
    private var suppressNextPlaylistTransitionCallback = false
    private var pendingRestoredPositionMs: Long? = null
    private var wasPlaying = false

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val previouslyPlaying = wasPlaying
            wasPlaying = isPlaying
            _snapshot.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                pendingRestoredPositionMs = null
                startProgressPolling()
            } else {
                stopProgressPolling()
            }
            syncSnapshotFromPlayer()
            if (previouslyPlaying && !isPlaying) {
                onPlaybackPaused()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            if (playbackState == Player.STATE_READY) {
                pendingRestoredPositionMs = null
            }
            _snapshot.update {
                it.copy(
                    isBuffering = buffering,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                )
            }
            syncSnapshotFromPlayer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (suppressNextPlaylistTransitionCallback &&
                reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
            ) {
                suppressNextPlaylistTransitionCallback = false
                syncSnapshotFromPlayer()
                return
            }
            suppressNextPlaylistTransitionCallback = false
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                val shouldStopNow = onTrackAutoTransition()
                if (shouldStopNow) {
                    controller?.pause()
                }
            }
            pendingRestoredPositionMs = null
            syncSnapshotFromPlayer()
            _snapshot.value.currentTrack?.let(onTrackStarted)
        }

        override fun onPlayerError(error: PlaybackException) {
            val detail = generateSequence<Throwable>(error.cause) { it.cause }
                .mapNotNull { it.message?.trim()?.takeIf(String::isNotEmpty) }
                .firstOrNull()
            _snapshot.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = detail ?: error.errorCodeName
                )
            }
        }
    }

    init {
        connectController()
    }

    private fun connectController() {
        val token = SessionToken(appContext, ComponentName(appContext, BusicPlaybackService::class.java))
        val future = MediaController.Builder(appContext, token).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { mediaController ->
                    controller = mediaController
                    mediaController.addListener(playerListener)
                    wasPlaying = mediaController.isPlaying
                    if (pendingActions.isNotEmpty()) {
                        val queued = pendingActions.toList()
                        pendingActions.clear()
                        queued.forEach { action -> action(mediaController) }
                    } else if (mediaController.mediaItemCount == 0) {
                        applyPlayModeToPlayer(mediaController, _snapshot.value.playMode)
                    } else {
                        reconcileFromLivePlayer(mediaController, _snapshot.value.queue)
                    }
                    syncSnapshotFromPlayer()
                    if (mediaController.isPlaying) {
                        startProgressPolling()
                    }
                }
            },
            ContextCompat.getMainExecutor(appContext)
        )
    }

    private fun withController(block: (MediaController) -> Unit) {
        val current = controller
        if (current != null) {
            block(current)
        } else {
            pendingActions.add(block)
        }
    }

    fun restoreQueueWithoutPlaying(
        queue: List<AudioTrack>,
        startIndex: Int,
        startPositionMs: Long = 0L,
        mode: PlayMode
    ) {
        if (queue.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, queue.lastIndex)
        val targetTrack = queue[safeIndex]
        val clampedPos = clampRestoredPositionMs(startPositionMs, targetTrack.durationMs)
        pendingRestoredPositionMs = clampedPos
        _snapshot.update {
            it.copy(
                queue = queue,
                currentIndex = safeIndex,
                currentTrack = targetTrack,
                playMode = mode,
                errorMessage = null
            )
        }
        _progress.value = PlaybackProgress(positionMs = clampedPos, durationMs = targetTrack.durationMs)
        withController { player ->
            if (player.mediaItemCount == 0) {
                // Lazy restore: populate timeline + position without calling prepare(),
                // avoiding startup network/decoder overhead and premature notifications.
                suppressNextPlaylistTransitionCallback = true
                player.setMediaItems(queue.map(AudioTrackMediaItemCodec::toMediaItem), safeIndex, clampedPos)
                applyPlayModeToPlayer(player, mode)
            } else {
                pendingRestoredPositionMs = null
                reconcileFromLivePlayer(player, queue)
                syncSnapshotFromPlayer()
                if (player.isPlaying) {
                    startProgressPolling()
                }
            }
        }
    }

    fun refreshQueueTrackMetadata(tracksById: Map<String, AudioTrack>) {
        if (tracksById.isEmpty()) return
        val state = _snapshot.value
        if (state.queue.isEmpty()) return
        var changed = false
        val refreshed = state.queue.map { old ->
            val fresh = tracksById[old.id]
            if (fresh != null && fresh != old) {
                changed = true
                fresh
            } else {
                old
            }
        }
        if (!changed) return
        val currentTrack = refreshed.getOrNull(state.currentIndex)
            ?: state.currentTrack?.id?.let { id -> refreshed.firstOrNull { it.id == id } }
            ?: state.currentTrack
        _snapshot.update {
            it.copy(
                queue = refreshed,
                currentTrack = currentTrack
            )
        }
        if (currentTrack != null && _progress.value.durationMs <= 0L && currentTrack.durationMs > 0L) {
            _progress.update { it.copy(durationMs = currentTrack.durationMs) }
        }
    }

    fun playTrack(track: AudioTrack, queue: List<AudioTrack>) {
        val effectiveQueue = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        val targetIndex = effectiveQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        suppressNextPlaylistTransitionCallback = false
        pendingRestoredPositionMs = null

        _snapshot.update {
            it.copy(
                queue = effectiveQueue,
                currentIndex = targetIndex,
                currentTrack = track,
                errorMessage = null
            )
        }
        _progress.value = PlaybackProgress(positionMs = 0L, durationMs = track.durationMs)
        onTrackStarted(track)

        withController { player ->
            player.setMediaItems(effectiveQueue.map(AudioTrackMediaItemCodec::toMediaItem), targetIndex, 0L)
            applyPlayModeToPlayer(player, _snapshot.value.playMode)
            player.prepare()
            player.play()
        }
    }

    fun playNextInQueue(track: AudioTrack) {
        val state = _snapshot.value
        if (state.queue.isEmpty()) {
            playTrack(track, listOf(track))
            return
        }
        var adjustedCurrentIndex = state.currentIndex.coerceIn(0, state.queue.lastIndex)
        val existingIdx = state.queue.indexOfFirst { it.id == track.id }
        val updatedQueue = state.queue.toMutableList().apply {
            if (existingIdx >= 0 && existingIdx != adjustedCurrentIndex) {
                removeAt(existingIdx)
                if (existingIdx < adjustedCurrentIndex) {
                    adjustedCurrentIndex -= 1
                }
            }
            val safeInsert = (adjustedCurrentIndex + 1).coerceIn(0, size)
            add(safeInsert, track)
        }
        _snapshot.update {
            it.copy(
                queue = updatedQueue,
                currentIndex = adjustedCurrentIndex,
                currentTrack = updatedQueue.getOrNull(adjustedCurrentIndex) ?: it.currentTrack
            )
        }
        withController { player ->
            if (player.mediaItemCount == 0) {
                val pos = pendingRestoredPositionMs ?: _progress.value.positionMs
                suppressNextPlaylistTransitionCallback = true
                player.setMediaItems(
                    updatedQueue.map(AudioTrackMediaItemCodec::toMediaItem),
                    adjustedCurrentIndex,
                    pos
                )
                applyPlayModeToPlayer(player, _snapshot.value.playMode)
            } else {
                if (existingIdx >= 0 && existingIdx != state.currentIndex && existingIdx < player.mediaItemCount) {
                    player.removeMediaItem(existingIdx)
                }
                val targetIdx = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
                player.addMediaItem(targetIdx, AudioTrackMediaItemCodec.toMediaItem(track))
            }
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val queue = _snapshot.value.queue
        if (index !in queue.indices) return
        val target = queue[index]
        suppressNextPlaylistTransitionCallback = false
        pendingRestoredPositionMs = null
        _snapshot.update {
            it.copy(
                currentIndex = index,
                currentTrack = target,
                errorMessage = null
            )
        }
        _progress.value = PlaybackProgress(positionMs = 0L, durationMs = target.durationMs)
        onTrackStarted(target)
        withController { player ->
            if (index < player.mediaItemCount) {
                player.seekToDefaultPosition(index)
                if (player.playbackState == Player.STATE_IDLE) {
                    player.prepare()
                }
                player.play()
            } else {
                player.setMediaItems(queue.map(AudioTrackMediaItemCodec::toMediaItem), index, 0L)
                applyPlayModeToPlayer(player, _snapshot.value.playMode)
                player.prepare()
                player.play()
            }
        }
    }

    fun removeFromQueue(index: Int) {
        val state = _snapshot.value
        if (index !in state.queue.indices) return
        val updated = state.queue.toMutableList().apply { removeAt(index) }
        val nextIndex = when {
            updated.isEmpty() -> -1
            index < state.currentIndex -> state.currentIndex - 1
            index == state.currentIndex -> state.currentIndex.coerceAtMost(updated.lastIndex)
            else -> state.currentIndex
        }
        if (updated.isEmpty() || index == state.currentIndex) {
            pendingRestoredPositionMs = null
            _progress.value = PlaybackProgress(
                positionMs = 0L,
                durationMs = updated.getOrNull(nextIndex)?.durationMs ?: 0L
            )
        }
        _snapshot.update {
            it.copy(
                queue = updated,
                currentIndex = nextIndex,
                currentTrack = updated.getOrNull(nextIndex)
            )
        }
        withController { player ->
            if (index < player.mediaItemCount) {
                player.removeMediaItem(index)
            }
        }
    }

    fun togglePlayPause() {
        val state = _snapshot.value
        val currentTrack = state.currentTrack ?: return
        suppressNextPlaylistTransitionCallback = false
        val targetPos = pendingRestoredPositionMs ?: _progress.value.positionMs
        withController { player ->
            if (player.mediaItemCount == 0 && state.queue.isNotEmpty()) {
                val idx = state.currentIndex.coerceIn(0, state.queue.lastIndex)
                player.setMediaItems(state.queue.map(AudioTrackMediaItemCodec::toMediaItem), idx, targetPos)
                applyPlayModeToPlayer(player, state.playMode)
                player.prepare()
                player.play()
                pendingRestoredPositionMs = null
                onTrackStarted(currentTrack)
            } else if (player.isPlaying) {
                player.pause()
            } else {
                val wasIdle = player.playbackState == Player.STATE_IDLE
                val wasEnded = player.playbackState == Player.STATE_ENDED
                if (wasIdle) {
                    if (targetPos > 0L && abs(player.currentPosition - targetPos) > 500L) {
                        player.seekTo(targetPos)
                    }
                    player.prepare()
                } else if (wasEnded) {
                    player.prepare()
                    player.seekTo(0L)
                }
                pendingRestoredPositionMs = null
                player.play()
                onTrackStarted(currentTrack)
            }
        }
    }

    fun pause() {
        controller?.pause()
    }

    fun skipNext() {
        val state = _snapshot.value
        if (state.queue.isEmpty()) return
        suppressNextPlaylistTransitionCallback = false
        pendingRestoredPositionMs = null
        withController { player ->
            if (player.mediaItemCount == 0) {
                val nextIdx = if (state.queue.size > 1) (state.currentIndex + 1) % state.queue.size else 0
                player.setMediaItems(state.queue.map(AudioTrackMediaItemCodec::toMediaItem), nextIdx, 0L)
                applyPlayModeToPlayer(player, state.playMode)
                player.prepare()
                player.play()
                return@withController
            }
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
            } else {
                player.seekToDefaultPosition(0)
            }
            if (player.playbackState == Player.STATE_IDLE) {
                player.prepare()
            }
            player.play()
        }
    }

    fun skipPrevious() {
        val state = _snapshot.value
        if (state.queue.isEmpty()) return
        suppressNextPlaylistTransitionCallback = false
        pendingRestoredPositionMs = null
        withController { player ->
            if (player.mediaItemCount == 0) {
                val prevIdx = if (state.currentIndex > 0) state.currentIndex - 1 else state.queue.lastIndex
                player.setMediaItems(state.queue.map(AudioTrackMediaItemCodec::toMediaItem), prevIdx, 0L)
                applyPlayModeToPlayer(player, state.playMode)
                player.prepare()
                player.play()
                return@withController
            }
            val effectivePos = player.currentPosition.coerceAtLeast(_progress.value.positionMs)
            if (effectivePos > 3500L && player.playbackState != Player.STATE_IDLE) {
                player.seekTo(0L)
            } else if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
            } else {
                player.seekToDefaultPosition(state.queue.lastIndex.coerceAtLeast(0))
            }
            if (player.playbackState == Player.STATE_IDLE) {
                player.prepare()
            }
            player.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _progress.update { it.copy(positionMs = clamped) }
        val current = controller
        if (current == null || current.playbackState == Player.STATE_IDLE) {
            pendingRestoredPositionMs = clamped
        }
        current?.seekTo(clamped)
    }

    fun setPlayMode(mode: PlayMode) {
        _snapshot.update { it.copy(playMode = mode) }
        controller?.let { applyPlayModeToPlayer(it, mode) }
    }

    fun cyclePlayMode(): PlayMode {
        val modes = PlayMode.entries
        val next = modes[(modes.indexOf(_snapshot.value.playMode) + 1) % modes.size]
        setPlayMode(next)
        return next
    }

    private fun applyPlayModeToPlayer(player: MediaController, mode: PlayMode) {
        when (mode) {
            PlayMode.ORDER -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
            PlayMode.SHUFFLE -> {
                player.shuffleModeEnabled = true
                player.repeatMode = Player.REPEAT_MODE_ALL
            }
            PlayMode.SINGLE -> {
                player.shuffleModeEnabled = false
                player.repeatMode = Player.REPEAT_MODE_ONE
            }
        }
    }

    private fun reconcileFromLivePlayer(player: MediaController, knownTracks: List<AudioTrack>) {
        val count = player.mediaItemCount
        if (count <= 0) return
        val knownById = knownTracks.associateBy { it.id }
        val liveQueue = buildList(count) {
            for (i in 0 until count) {
                val item = player.getMediaItemAt(i)
                val track = knownById[item.mediaId] ?: AudioTrackMediaItemCodec.fromMediaItem(item)
                if (track != null) add(track)
            }
        }
        val liveMode = AudioTrackMediaItemCodec.derivePlayMode(player)
        if (liveQueue.isNotEmpty()) {
            val idx = player.currentMediaItemIndex.coerceIn(0, liveQueue.lastIndex)
            _snapshot.update {
                it.copy(
                    queue = liveQueue,
                    currentIndex = idx,
                    currentTrack = liveQueue[idx],
                    playMode = liveMode
                )
            }
        } else {
            _snapshot.update { it.copy(playMode = liveMode) }
        }
    }

    private fun startProgressPolling() {
        if (progressJob?.isActive == true) return
        progressJob = scope.launch {
            while (isActive) {
                syncPositionOnly()
                delay(300L)
            }
        }
    }

    private fun stopProgressPolling() {
        progressJob?.cancel()
        progressJob = null
    }

    private fun syncPositionOnly() {
        val player = controller ?: return
        val duration = player.duration.takeIf { it > 0L } ?: _snapshot.value.currentTrack?.durationMs ?: 0L
        val pos = player.currentPosition.coerceAtLeast(0L)
        val nextProgress = PlaybackProgress(positionMs = pos, durationMs = duration)
        if (_progress.value != nextProgress) {
            _progress.value = nextProgress
        }
        val playing = player.isPlaying
        if (_snapshot.value.isPlaying != playing) {
            _snapshot.update { it.copy(isPlaying = playing) }
        }
    }

    private fun syncSnapshotFromPlayer() {
        val player = controller ?: return
        val currentState = _snapshot.value
        val currentQueue = currentState.queue
        val idx = player.currentMediaItemIndex
        val matchedTrack = currentQueue.getOrNull(idx)
            ?: player.currentMediaItem?.mediaId?.let { id -> currentQueue.firstOrNull { it.id == id } }
            ?: AudioTrackMediaItemCodec.fromMediaItem(player.currentMediaItem)
            ?: currentState.currentTrack
        val duration = player.duration.takeIf { it > 0L } ?: matchedTrack?.durationMs ?: 0L
        val rawPos = player.currentPosition.coerceAtLeast(0L)
        val pos = if (player.playbackState == Player.STATE_IDLE &&
            pendingRestoredPositionMs != null &&
            rawPos == 0L
        ) {
            pendingRestoredPositionMs!!
        } else {
            rawPos
        }
        val nextProgress = PlaybackProgress(positionMs = pos, durationMs = duration)
        if (_progress.value != nextProgress) {
            _progress.value = nextProgress
        }
        val nextIndex = if (idx in currentQueue.indices) idx else currentState.currentIndex
        val nextPlaying = player.isPlaying
        val nextBuffering = player.playbackState == Player.STATE_BUFFERING
        if (currentState.currentIndex != nextIndex ||
            currentState.currentTrack != matchedTrack ||
            currentState.isPlaying != nextPlaying ||
            currentState.isBuffering != nextBuffering
        ) {
            _snapshot.update {
                it.copy(
                    currentIndex = nextIndex,
                    currentTrack = matchedTrack,
                    isPlaying = nextPlaying,
                    isBuffering = nextBuffering
                )
            }
        }
    }

    fun release() {
        stopProgressPolling()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
        pendingActions.clear()
        scope.cancel()
    }
}
