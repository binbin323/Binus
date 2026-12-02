package cn.bin.busic.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.PlayMode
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
    private val onTrackAutoTransition: () -> Boolean
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private var progressJob: Job? = null
    private var pendingAction: ((MediaController) -> Unit)? = null

    private val _snapshot = MutableStateFlow(PlaybackSnapshot())
    val snapshot: StateFlow<PlaybackSnapshot> = _snapshot.asStateFlow()

    private val _progress = MutableStateFlow(PlaybackProgress())
    val progress: StateFlow<PlaybackProgress> = _progress.asStateFlow()

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _snapshot.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) startProgressPolling() else stopProgressPolling()
            syncSnapshotFromPlayer()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            _snapshot.update {
                it.copy(
                    isBuffering = buffering,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                )
            }
            syncSnapshotFromPlayer()
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) {
                val shouldStopNow = onTrackAutoTransition()
                if (shouldStopNow) {
                    controller?.pause()
                }
            }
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
                    applyPlayModeToPlayer(mediaController, _snapshot.value.playMode)
                    pendingAction?.invoke(mediaController)
                    pendingAction = null
                    syncSnapshotFromPlayer()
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
            pendingAction = block
        }
    }

    fun restoreQueueWithoutPlaying(queue: List<AudioTrack>, startIndex: Int, mode: PlayMode) {
        if (queue.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, queue.lastIndex)
        _snapshot.update {
            it.copy(
                queue = queue,
                currentIndex = safeIndex,
                currentTrack = queue[safeIndex],
                playMode = mode
            )
        }
        _progress.value = PlaybackProgress(positionMs = 0L, durationMs = queue[safeIndex].durationMs)
        withController { player ->
            if (player.mediaItemCount == 0) {
                player.setMediaItems(queue.map(::toMediaItem), safeIndex, 0L)
                applyPlayModeToPlayer(player, mode)
                player.prepare()
            } else {
                syncSnapshotFromPlayer()
            }
        }
    }

    fun playTrack(track: AudioTrack, queue: List<AudioTrack>) {
        val effectiveQueue = if (queue.any { it.id == track.id }) queue else listOf(track) + queue
        val targetIndex = effectiveQueue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)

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
            player.setMediaItems(effectiveQueue.map(::toMediaItem), targetIndex, 0L)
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
        val insertIndex = (state.currentIndex + 1).coerceIn(0, state.queue.size)
        val updatedQueue = state.queue.toMutableList().apply {
            val existingIdx = indexOfFirst { it.id == track.id }
            if (existingIdx >= 0 && existingIdx != state.currentIndex) {
                removeAt(existingIdx)
            }
            val safeInsert = (state.currentIndex + 1).coerceIn(0, size)
            add(safeInsert, track)
        }
        _snapshot.update { it.copy(queue = updatedQueue) }
        withController { player ->
            val targetIdx = (player.currentMediaItemIndex + 1).coerceIn(0, player.mediaItemCount)
            player.addMediaItem(targetIdx, toMediaItem(track))
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val queue = _snapshot.value.queue
        if (index !in queue.indices) return
        val target = queue[index]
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
                player.play()
            } else {
                player.setMediaItems(queue.map(::toMediaItem), index, 0L)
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
        withController { player ->
            if (player.mediaItemCount == 0 && state.queue.isNotEmpty()) {
                val idx = state.currentIndex.coerceIn(0, state.queue.lastIndex)
                player.setMediaItems(state.queue.map(::toMediaItem), idx, _progress.value.positionMs)
                player.prepare()
                player.play()
            } else if (player.isPlaying) {
                player.pause()
            } else {
                if (player.playbackState == Player.STATE_IDLE || player.playbackState == Player.STATE_ENDED) {
                    player.prepare()
                    if (player.playbackState == Player.STATE_ENDED) {
                        player.seekTo(0L)
                    }
                }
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
        withController { player ->
            if (player.hasNextMediaItem()) {
                player.seekToNextMediaItem()
                player.play()
            } else {
                player.seekToDefaultPosition(0)
                player.play()
            }
        }
    }

    fun skipPrevious() {
        val state = _snapshot.value
        if (state.queue.isEmpty()) return
        withController { player ->
            if (player.currentPosition > 3500L) {
                player.seekTo(0L)
            } else if (player.hasPreviousMediaItem()) {
                player.seekToPreviousMediaItem()
                player.play()
            } else {
                player.seekToDefaultPosition(state.queue.lastIndex.coerceAtLeast(0))
                player.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceAtLeast(0L)
        _progress.update { it.copy(positionMs = clamped) }
        controller?.seekTo(clamped)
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
            ?: currentState.currentTrack
        val duration = player.duration.takeIf { it > 0L } ?: matchedTrack?.durationMs ?: 0L
        val pos = player.currentPosition.coerceAtLeast(0L)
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

    private fun toMediaItem(track: AudioTrack): MediaItem {
        val metadataBuilder = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
        if (!track.albumArtUri.isNullOrBlank()) {
            metadataBuilder.setArtworkUri(Uri.parse(track.albumArtUri))
        }
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(Uri.parse(track.uri))
            .setMediaMetadata(metadataBuilder.build())
            .build()
    }

    fun release() {
        stopProgressPolling()
        controller?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controller = null
        controllerFuture = null
        scope.cancel()
    }
}
