package cn.bin.busic.data.qqmusic

import android.content.Context
import androidx.annotation.StringRes
import cn.bin.busic.R
import cn.bin.busic.model.AudioTrack
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal data class QqMusicLibraryState(
    val playlists: List<QqMusicPlaylist> = emptyList(),
    val selected: QqMusicPlaylist? = null,
    val tracks: List<AudioTrack> = emptyList(),
    val liked: Set<String> = emptySet(),
    val addingTrack: AudioTrack? = null,
    val isBusy: Boolean = false,
    @StringRes val error: Int? = null
)

internal class QqMusicLibrary(context: Context, private val scope: CoroutineScope, private val login: QqMusicLogin) {
    private val store = QqMusicSessionStore(context)
    private val mutableState = MutableStateFlow(QqMusicLibraryState())
    val state = mutableState.asStateFlow()
    private var job: Job? = null

    init {
        scope.launch {
            login.state.map { it.account?.id }.distinctUntilChanged().collect { id ->
                job?.cancel()
                mutableState.value = QqMusicLibraryState()
                if (id != null) refresh()
            }
        }
    }

    fun refresh() {
        val selected = state.value.selected
        if (selected != null) loadPlaylist(selected) else execute(R.string.qq_music_library_read_failed) { session ->
            val playlists = QqMusicCatalog.playlists(session)
            mutableState.update { it.copy(playlists = playlists) }
            val liked = QqMusicCatalog.playlistTracks(session, likedPlaylist())
            mutableState.update { it.copy(liked = liked.mapTo(HashSet()) { track -> track.id }) }
        }
    }

    fun showPlaylist(playlist: QqMusicPlaylist) {
        if (state.value.isBusy) return
        mutableState.update { it.copy(selected = playlist, tracks = emptyList()) }
        loadPlaylist(playlist)
    }

    fun showLiked() = showPlaylist(likedPlaylist())

    fun closePlaylist() {
        mutableState.update { it.copy(selected = null, tracks = emptyList(), error = null) }
    }

    fun create(name: String) = execute(R.string.qq_music_library_write_failed) { session ->
        val playlist = QqMusicCatalog.createPlaylist(session, name)
        mutableState.update { it.copy(playlists = (it.playlists + playlist).distinctBy { row -> row.directoryId }) }
    }

    fun toggleLiked(track: AudioTrack) = execute(R.string.qq_music_library_write_failed) { session ->
        val add = track.id !in state.value.liked
        edit(session, likedPlaylist(), track, add)
    }

    fun prepareAdd(track: AudioTrack) {
        if (track.qqMusicSongId == null) return
        if (login.state.value.account == null) {
            login.open()
            return
        }
        mutableState.update { it.copy(addingTrack = track, error = null) }
        if (state.value.playlists.isEmpty() && !state.value.isBusy) refresh()
    }

    fun dismissAdd() {
        mutableState.update { it.copy(addingTrack = null, error = null) }
    }

    fun addToPlaylist(playlist: QqMusicPlaylist) {
        val track = state.value.addingTrack ?: return
        execute(R.string.qq_music_library_write_failed) { session ->
            edit(session, playlist, track, add = true)
            mutableState.update { if (it.addingTrack == track) it.copy(addingTrack = null) else it }
        }
    }

    fun removeFromPlaylist(track: AudioTrack) {
        val playlist = state.value.selected ?: return
        execute(R.string.qq_music_library_write_failed) { session -> edit(session, playlist, track, add = false) }
    }

    private fun likedPlaylist(): QqMusicPlaylist = state.value.playlists.firstOrNull { it.isLiked }
        ?: QqMusicPlaylist(QqMusicPlaylist.LIKED_DIRECTORY, 0L, "", 0)

    private fun loadPlaylist(playlist: QqMusicPlaylist) = execute(R.string.qq_music_library_read_failed) { session ->
        val tracks = QqMusicCatalog.playlistTracks(session, playlist)
        mutableState.update { current ->
            current.copy(
                tracks = if (current.selected == playlist) tracks else current.tracks,
                liked = if (playlist.isLiked) tracks.mapTo(HashSet()) { it.id } else current.liked
            )
        }
    }

    private suspend fun edit(session: QqMusicSession, playlist: QqMusicPlaylist, track: AudioTrack, add: Boolean) {
        QqMusicCatalog.editPlaylist(session, playlist, track, add)
        mutableState.update { current ->
            current.copy(
                liked = if (!playlist.isLiked) current.liked else if (add) current.liked + track.id else current.liked - track.id,
                tracks = if (current.selected?.directoryId != playlist.directoryId) current.tracks
                    else if (add) (listOf(track) + current.tracks).distinctBy { it.id }
                    else current.tracks.filterNot { it.id == track.id }
            )
        }
    }

    private fun execute(@StringRes error: Int, action: suspend (QqMusicSession) -> Unit) {
        if (state.value.isBusy) return
        val account = login.state.value.account ?: run {
            login.open()
            return
        }
        mutableState.update { it.copy(isBusy = true, error = null) }
        job = scope.launch {
            try {
                val session = withContext(Dispatchers.IO) { store.load()?.takeIf { it.account.id == account.id } }
                if (session == null) {
                    login.expire(account.id)
                    return@launch
                }
                action(session)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                mutableState.update { it.copy(error = error) }
            } finally {
                if (login.state.value.account?.id == account.id) mutableState.update { it.copy(isBusy = false) }
            }
        }
    }
}
