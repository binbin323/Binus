package cn.bin.busic

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import cn.bin.busic.data.BusicPersistence
import cn.bin.busic.data.LocalAudioScanner
import cn.bin.busic.data.OnlineSourceFetcher
import cn.bin.busic.data.PersistedBusicData
import cn.bin.busic.data.PersistedPlaybackState
import cn.bin.busic.data.lyrics.LyricsRepository
import cn.bin.busic.data.netease.NeteaseClient
import cn.bin.busic.data.qqmusic.QqMusicLogin
import cn.bin.busic.data.qqmusic.QqMusicLibrary
import cn.bin.busic.data.searchOnlineSongs
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.i18n.isUnknownArtistName
import cn.bin.busic.model.AlbumGroup
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.BusicBottomTab
import cn.bin.busic.model.FolderGroup
import cn.bin.busic.model.LibrarySubTab
import cn.bin.busic.model.LyricSecondaryMode
import cn.bin.busic.model.LyricBinding
import cn.bin.busic.model.toLyricBinding
import cn.bin.busic.model.LyricsDisplaySettings
import cn.bin.busic.model.LyricsLoadState
import cn.bin.busic.model.NeteaseAccount
import cn.bin.busic.model.NeteaseAlbumMeta
import cn.bin.busic.model.NeteasePlaylistMeta
import cn.bin.busic.model.NeteaseQuality
import cn.bin.busic.model.OnlineSourceConfig
import cn.bin.busic.model.OnlineSourceKind
import cn.bin.busic.model.OpenSourceComponent
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.PlaybackSettings
import cn.bin.busic.model.SleepTimerOption
import cn.bin.busic.model.SleepTimerState
import cn.bin.busic.model.StemEngineStatus
import cn.bin.busic.model.StemPreset
import cn.bin.busic.model.StemSeparationConfig
import cn.bin.busic.model.TrackSortOrder
import cn.bin.busic.model.TrackSource
import cn.bin.busic.model.UserPlaylist
import cn.bin.busic.playback.BusicPlayerEngine
import cn.bin.busic.playback.LivePlaybackConfig
import cn.bin.busic.playback.LiveStemController
import cn.bin.busic.playback.PlaybackProgress
import cn.bin.busic.playback.PlaybackSnapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

/**
 * Executes a suspending network request with automatic retries (default: 1 initial + 2 retries = 3 attempts).
 * CancellationException is always rethrown immediately.
 */
suspend fun <T> executeWithRetry(
    maxRetries: Int = 2,
    initialDelayMs: Long = 550L,
    block: suspend () -> T
): T {
    var lastError: Throwable? = null
    for (attempt in 0..maxRetries) {
        try {
            return block()
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            lastError = t
            if (attempt < maxRetries) {
                delay(initialDelayMs * (attempt + 1))
            }
        }
    }
    throw lastError ?: IllegalStateException(
        AppStrings.get(R.string.error_network_failed, "Network request failed")
    )
}

sealed interface DetailPage {
    data object Favorites : DetailPage
    data object Recent : DetailPage
    data object LocalMusic : DetailPage
    data class Album(val albumId: String) : DetailPage
    data class Folder(val folderPath: String) : DetailPage
    data class Playlist(val playlistId: String) : DetailPage
    data object OnlineSources : DetailPage
    data object LocalFolders : DetailPage
    data object Settings : DetailPage
    data object About : DetailPage
    data object OpenSourceLicenses : DetailPage
    data class OpenSourceLicense(val component: OpenSourceComponent) : DetailPage
    data object Netease : DetailPage
    data object QqMusic : DetailPage
    data object NeteaseDaily : DetailPage
    data class NeteasePlaylist(val playlistId: Long, val title: String) : DetailPage
    data class NeteaseAlbum(val albumId: Long, val title: String, val artist: String) : DetailPage
}

@Immutable
data class BusicUiState(
    val hasAudioPermission: Boolean = false,
    val hasNearbyDevicesPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val hasCompletedOnboarding: Boolean = false,
    val isOnboardingVisible: Boolean = false,
    val isScanningLocal: Boolean = false,
    val isSyncingOnline: Boolean = false,
    val localTracks: List<AudioTrack> = emptyList(),
    val onlineTracks: List<AudioTrack> = emptyList(),
    val onlineSources: List<OnlineSourceConfig> = emptyList(),
    val favoriteTrackIds: Set<String> = emptySet(),
    val recentTrackIds: List<String> = emptyList(),
    val playlists: List<UserPlaylist> = emptyList(),
    val settings: PlaybackSettings = PlaybackSettings(),
    val playback: PlaybackSnapshot = PlaybackSnapshot(),
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val selectedBottomTab: BusicBottomTab = BusicBottomTab.HOME,
    val selectedLibrarySubTab: LibrarySubTab = LibrarySubTab.SONGS,
    val trackSortOrder: TrackSortOrder = TrackSortOrder.DEFAULT,
    val pickShuffleSeed: Int = 0,
    val detailBackStack: List<DetailPage> = emptyList(),
    val isSearchOpen: Boolean = false,
    val isOnlineSearchTab: Boolean = false,
    val searchQuery: String = "",
    val isNowPlayingOpen: Boolean = false,
    val isLyricsMode: Boolean = false,
    val isQueueSheetOpen: Boolean = false,
    val isLyricsSettingsSheetOpen: Boolean = false,
    val isLyricsMatchSheetOpen: Boolean = false,
    val isStemMixerSheetOpen: Boolean = false,
    val isSleepTimerSheetOpen: Boolean = false,
    val stemConfig: StemSeparationConfig = StemSeparationConfig(),
    val stemStatus: StemEngineStatus = StemEngineStatus.IDLE,
    val isCreatePlaylistDialogOpen: Boolean = false,
    val isAddOnlineSourceDialogOpen: Boolean = false,
    val actionSheetTrack: AudioTrack? = null,
    val addToPlaylistTrack: AudioTrack? = null,
    // Lyrics state
    val lyricsState: LyricsLoadState = LyricsLoadState.Idle,
    val lyricOffsetsMs: Map<String, Long> = emptyMap(),
    val manualLyricBindings: Map<String, LyricBinding> = emptyMap(),
    val lyricSearchResults: List<AudioTrack> = emptyList(),
    val isSearchingLyrics: Boolean = false,
    val lyricSearchError: String? = null,
    // NetEase Cloud Music state
    val neteaseAccount: NeteaseAccount? = null,
    val neteasePlaylists: List<NeteasePlaylistMeta> = emptyList(),
    val neteaseDailySongs: List<AudioTrack> = emptyList(),
    val neteaseLibraryTracks: List<AudioTrack> = emptyList(),
    val neteaseRecommendPlaylists: List<NeteasePlaylistMeta> = emptyList(),
    val neteaseHomeAlbums: List<NeteaseAlbumMeta> = emptyList(),
    val neteasePublicPicks: List<AudioTrack> = emptyList(),
    val neteasePlaylistTracks: Map<Long, List<AudioTrack>> = emptyMap(),
    val neteaseAlbumTracks: Map<Long, List<AudioTrack>> = emptyMap(),
    val neteaseTrackCache: Map<String, AudioTrack> = emptyMap(),
    val neteaseLikedSongIds: Set<Long> = emptySet(),
    val isSyncingNetease: Boolean = false,
    val isLoadingNeteaseDiscovery: Boolean = false,
    val loadingNeteasePlaylistId: Long? = null,
    val loadingNeteaseAlbumId: Long? = null,
    val neteaseError: String? = null,
    val neteaseDiscoveryError: String? = null,
    val isNeteaseLoginDialogOpen: Boolean = false,
    val onlineSearchResults: List<AudioTrack> = emptyList(),
    val isSearchingOnline: Boolean = false,
    val onlineSearchError: String? = null,
    val qqMusicLikedIds: Set<String> = emptySet(),
    val qqMusicTrackCache: Map<String, AudioTrack> = emptyMap()
) {
    val activeDetailPage: DetailPage?
        get() = detailBackStack.lastOrNull()

    // Unified Library tracks: NetEase cloud library + Local audio + Online sources (deduplicated)
    val allTracks: List<AudioTrack> by lazy(LazyThreadSafetyMode.NONE) {
        val seen = HashSet<String>(localTracks.size + neteaseLibraryTracks.size + onlineTracks.size)
        buildList(localTracks.size + neteaseLibraryTracks.size + onlineTracks.size) {
            neteaseLibraryTracks.forEach { if (seen.add(it.id)) add(it) }
            localTracks.forEach { if (seen.add(it.id)) add(it) }
            onlineTracks.forEach { if (seen.add(it.id)) add(it) }
        }
    }

    val trackById: Map<String, AudioTrack> by lazy(LazyThreadSafetyMode.NONE) {
        buildMap(allTracks.size + playback.queue.size + neteaseTrackCache.size + neteaseDailySongs.size + onlineSearchResults.size) {
            playback.queue.forEach { put(it.id, it) }
            putAll(neteaseTrackCache)
            putAll(qqMusicTrackCache)
            neteaseAlbumTracks.values.forEach { list -> list.forEach { put(it.id, it) } }
            neteasePlaylistTracks.values.forEach { list -> list.forEach { put(it.id, it) } }
            neteasePublicPicks.forEach { put(it.id, it) }
            neteaseDailySongs.forEach { put(it.id, it) }
            onlineSearchResults.forEach { put(it.id, it) }
            neteaseLibraryTracks.forEach { put(it.id, it) }
            onlineTracks.forEach { put(it.id, it) }
            localTracks.forEach { put(it.id, it) }
        }
    }

    val favoriteTracks: List<AudioTrack> by lazy(LazyThreadSafetyMode.NONE) {
        val map = trackById
        val orderedIds = LinkedHashSet<String>(favoriteTrackIds.size + neteaseLikedSongIds.size)
        orderedIds.addAll(favoriteTrackIds)
        neteaseLikedSongIds.forEach { orderedIds.add("ncm_$it") }
        orderedIds.mapNotNull { map[it] }
    }

    fun isFavorite(trackId: String): Boolean {
        if (trackId.startsWith("qq_")) return trackId in qqMusicLikedIds
        if (trackId in favoriteTrackIds) return true
        val songId = trackId.removePrefix("ncm_").toLongOrNull()
        return songId != null && songId in neteaseLikedSongIds
    }

    val recentTracks: List<AudioTrack> by lazy(LazyThreadSafetyMode.NONE) {
        val map = trackById
        recentTrackIds.mapNotNull { map[it] }
    }

    val albums: List<AlbumGroup> by lazy(LazyThreadSafetyMode.NONE) {
        allTracks
            .groupBy { "${it.source.name}|${it.album}|${it.artist}" }
            .map { (key, list) ->
                val first = list.first()
                AlbumGroup(
                    id = key,
                    title = first.album,
                    artist = first.artist,
                    tracks = list,
                    badge = first.formatBadge,
                    source = first.source,
                    isHiRes = list.any { it.isHiRes },
                    albumArtUri = list.firstNotNullOfOrNull { it.albumArtUri },
                    palette = first.palette
                )
            }
            .sortedByDescending { it.tracks.size }
    }

    val localFolders: List<FolderGroup> by lazy(LazyThreadSafetyMode.NONE) {
        localTracks
            .groupBy { it.folderPath }
            .map { (path, list) ->
                FolderGroup(
                    name = list.first().folderName,
                    path = path,
                    tracks = list
                )
            }
            .sortedByDescending { it.tracks.size }
    }

    // Home quick picks powered by NetEase Cloud Music (daily recs -> cloud library -> public discovery)
    val homeQuickPicks: List<AudioTrack> by lazy(LazyThreadSafetyMode.NONE) {
        val base = when {
            neteaseDailySongs.isNotEmpty() -> neteaseDailySongs
            neteaseLibraryTracks.isNotEmpty() -> neteaseLibraryTracks
            else -> neteasePublicPicks
        }
        if (pickShuffleSeed == 0 || base.size <= 1) base
        else {
            val shift = (pickShuffleSeed * 5) % base.size
            base.drop(shift) + base.take(shift)
        }
    }

    val sortedAllTracks: List<AudioTrack> by lazy(LazyThreadSafetyMode.NONE) {
        sortTracks(allTracks, trackSortOrder)
    }

    fun currentLyricOffsetMs(trackId: String): Long = lyricOffsetsMs[trackId] ?: 0L

    fun tracksForPlaylist(playlist: UserPlaylist): List<AudioTrack> {
        val map = trackById
        return playlist.trackIds.mapNotNull { map[it] }
    }

    private fun sortTracks(list: List<AudioTrack>, order: TrackSortOrder): List<AudioTrack> = when (order) {
        TrackSortOrder.DEFAULT -> list
        TrackSortOrder.TITLE -> list.sortedBy { it.title.lowercase() }
        TrackSortOrder.ARTIST -> list.sortedBy { it.artist.lowercase() }
        TrackSortOrder.DURATION -> list.sortedByDescending { it.durationMs }
    }
}

class BusicViewModel(application: Application) : AndroidViewModel(application) {

    private val scanner = LocalAudioScanner(application)
    private val onlineFetcher = OnlineSourceFetcher()
    private val persistence = BusicPersistence(application)
    private val lyricsRepository = LyricsRepository(application)
    internal val qqMusicLogin = QqMusicLogin(application, viewModelScope)
    internal val qqMusicLibrary = QqMusicLibrary(application, viewModelScope, qqMusicLogin)

    private val _uiState = MutableStateFlow(
        BusicUiState(
            hasAudioPermission = checkAudioPermission(),
            hasNearbyDevicesPermission = checkNearbyDevicesPermission(),
            hasNotificationPermission = checkNotificationPermission()
        )
    )
    val uiState: StateFlow<BusicUiState> = _uiState.asStateFlow()

    private var sleepTimerJob: Job? = null
    private var onlineSearchJob: Job? = null
    private var lyricsLoadJob: Job? = null
    private var lyricSearchJob: Job? = null
    private var persistJob: Job? = null
    private var playbackPersistJob: Job? = null
    private var playbackCheckpointJob: Job? = null
    private var initializedPersistence = false
    private var hasHydratedPlayback = false
    private var pendingLocalPlayback: PersistedPlaybackState? = null
    private var localScanJob: Job? = null
    private var lastLoadedLyricsKey: String? = null

    @Volatile
    var hasPlayedSplash: Boolean = false

    private val playerEngine = BusicPlayerEngine(
        context = application,
        onTrackStarted = { track -> recordTrackPlayed(track) },
        onTrackAutoTransition = { consumeStopAfterCurrentTrack() },
        onPlaybackPaused = { persistPlaybackState(immediate = true) }
    )
    val playbackProgress: StateFlow<PlaybackProgress> = playerEngine.progress

    init {
        AppStrings.init(application)
        viewModelScope.launch {
            qqMusicLibrary.state.collect { library -> _uiState.update { it.copy(qqMusicLikedIds = library.liked) } }
        }
        viewModelScope.launch {
            playerEngine.snapshot.collect { snap ->
                val prevPlayback = _uiState.value.playback
                val prevTrackId = prevPlayback.currentTrack?.id
                val wasPlaying = prevPlayback.isPlaying
                _uiState.update { it.copy(playback = snap) }
                if (snap.isPlaying && !wasPlaying) {
                    startPlaybackCheckpointLoop()
                } else if (!snap.isPlaying && wasPlaying) {
                    stopPlaybackCheckpointLoop()
                }
                val newTrack = snap.currentTrack
                if (newTrack != null && newTrack.id != prevTrackId) {
                    if (_uiState.value.isNowPlayingOpen) {
                        loadLyricsForTrack(newTrack, forceRefresh = false)
                    } else {
                        lastLoadedLyricsKey = null
                        _uiState.update { it.copy(lyricsState = LyricsLoadState.Idle) }
                    }
                } else if (newTrack == null && prevTrackId != null) {
                    lyricsLoadJob?.cancel()
                    lastLoadedLyricsKey = null
                    _uiState.update { it.copy(lyricsState = LyricsLoadState.Idle) }
                }
            }
        }
        viewModelScope.launch {
            LiveStemController.status.collect { st ->
                _uiState.update { it.copy(stemStatus = st) }
            }
        }
        viewModelScope.launch {
            // 1. Hydrate cached Home/Mine/NetEase data and last playback snapshot in parallel
            val (saved, savedPlayback) = coroutineScope {
                val stateDef = async { persistence.load() }
                val playbackDef = async { persistence.loadLastPlayback() }
                stateDef.await() to playbackDef.await()
            }
            NeteaseClient.restoreCookies(saved.neteaseCookies)
            NeteaseClient.updatePreferredQuality(saved.settings.neteaseQuality)
            _uiState.update {
                it.copy(
                    favoriteTrackIds = saved.favoriteTrackIds,
                    recentTrackIds = saved.recentTrackIds,
                    playlists = saved.playlists,
                    onlineSources = saved.onlineSources,
                    onlineTracks = saved.onlineTracks,
                    settings = saved.settings,
                    neteaseAccount = saved.neteaseAccount,
                    neteasePlaylists = saved.neteasePlaylists,
                    neteaseDailySongs = saved.neteaseDailySongs,
                    neteaseLikedSongIds = saved.neteaseLikedSongIds,
                    neteaseRecommendPlaylists = saved.neteaseRecommendPlaylists,
                    neteaseHomeAlbums = saved.neteaseHomeAlbums,
                    neteasePublicPicks = saved.neteasePublicPicks,
                    neteasePlaylistTracks = saved.neteasePlaylistTracks,
                    neteaseLibraryTracks = saved.neteaseLibraryTracks,
                    neteaseTrackCache = saved.neteaseCachedTracks.associateBy { t -> t.id },
                    qqMusicTrackCache = saved.qqMusicCachedTracks.associateBy { t -> t.id },
                    lyricOffsetsMs = saved.lyricOffsetsMs,
                    manualLyricBindings = saved.manualLyricBindings,
                    hasCompletedOnboarding = saved.hasCompletedOnboarding,
                    isOnboardingVisible = !saved.hasCompletedOnboarding
                )
            }
            initializedPersistence = true
            NeteaseClient.setCookieChangeListener {
                if (initializedPersistence) persistNow()
            }
            val effectivePlayMode = savedPlayback?.playMode ?: saved.playMode
            playerEngine.setPlayMode(effectivePlayMode)
            LivePlaybackConfig.update(saved.settings)

            // 2. Kick off NetEase Home pre-fetch IMMEDIATELY in parallel during launch animation!
            if (NeteaseClient.hasUserSession()) {
                if (saved.neteaseAccount != null) {
                    syncNeteaseLibrary()
                    verifyNeteaseSessionSilently()
                } else {
                    verifyAndSyncNeteaseSession()
                }
            } else {
                loadNeteaseDiscovery()
            }

            val hadAudioPermission = checkAudioPermission()
            val scannedLocal = hadAudioPermission && loadLocalLibrary()
            if (!scannedLocal && savedPlayback?.queue?.any { it.source == TrackSource.LOCAL } == true) {
                pendingLocalPlayback = savedPlayback
            }
            restorePersistedPlayback(
                savedPlayback = savedPlayback,
                legacyLastTrackId = saved.lastTrackId,
                playMode = effectivePlayMode
            )
            hasHydratedPlayback = true
            restoreLibraryQueueIfEmpty(saved.lastTrackId, effectivePlayMode)
            if (!hadAudioPermission && checkAudioPermission()) scanLocalLibrary()
        }
    }

    private fun restorePersistedPlayback(
        savedPlayback: PersistedPlaybackState?,
        legacyLastTrackId: String?,
        playMode: PlayMode
    ): Boolean {
        if (savedPlayback != null && savedPlayback.queue.isNotEmpty()) {
            val localById = _uiState.value.localTracks.associateBy { it.id }
            val localByUri = _uiState.value.localTracks.associateBy { it.uri }
            val validQueue = savedPlayback.queue.mapNotNull { track ->
                if (track.source == TrackSource.LOCAL) localById[track.id] ?: localByUri[track.uri] else track
            }
            if (validQueue.isNotEmpty() &&
                (pendingLocalPlayback == null || savedPlayback.currentTrack?.source != TrackSource.LOCAL)
            ) {
                val targetId = savedPlayback.currentTrackId ?: savedPlayback.currentTrack?.id
                val exactIdx = validQueue.indexOfFirst {
                    it.id == targetId || it.uri == savedPlayback.currentTrack?.uri
                }.takeIf { it >= 0 }
                val targetIdx = exactIdx ?: savedPlayback.currentIndex.coerceIn(0, validQueue.lastIndex)
                val targetPos = if (exactIdx != null) savedPlayback.positionMs else 0L
                playerEngine.restoreQueueWithoutPlaying(
                    queue = validQueue,
                    startIndex = targetIdx,
                    startPositionMs = targetPos,
                    mode = playMode
                )
                return true
            }
        }

        // Legacy fallback when upgrading from older state that only stored lastTrackId
        if (pendingLocalPlayback == null && !legacyLastTrackId.isNullOrBlank()) {
            val state = _uiState.value
            val found = state.trackById[legacyLastTrackId]
            if (found != null) {
                val pool = when {
                    state.allTracks.any { it.id == found.id } -> state.allTracks
                    state.neteaseDailySongs.any { it.id == found.id } -> state.neteaseDailySongs
                    state.neteasePublicPicks.any { it.id == found.id } -> state.neteasePublicPicks
                    else -> state.neteasePlaylistTracks.values.firstOrNull { list ->
                        list.any { it.id == found.id }
                    } ?: listOf(found)
                }
                val idx = pool.indexOfFirst { it.id == found.id }.coerceAtLeast(0)
                playerEngine.restoreQueueWithoutPlaying(
                    queue = pool,
                    startIndex = idx,
                    startPositionMs = 0L,
                    mode = playMode
                )
                return true
            }
        }
        return false
    }

    private fun checkAudioPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.READ_MEDIA_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkNearbyDevicesPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun checkNotificationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            getApplication(),
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun updateNearbyDevicesPermission(granted: Boolean) {
        _uiState.update { it.copy(hasNearbyDevicesPermission = granted) }
    }

    fun updateNotificationPermission(granted: Boolean) {
        _uiState.update { it.copy(hasNotificationPermission = granted) }
    }

    fun completeOnboarding() {
        _uiState.update {
            it.copy(
                hasCompletedOnboarding = true,
                isOnboardingVisible = false,
                detailBackStack = emptyList()
            )
        }
        persistNow(immediate = true)
    }

    fun reopenOnboarding() {
        _uiState.update { it.copy(isOnboardingVisible = true) }
    }

    fun refreshAudioPermissionAndScan() {
        val granted = checkAudioPermission()
        val wasGranted = _uiState.value.hasAudioPermission
        _uiState.update {
            it.copy(
                hasAudioPermission = granted,
                localTracks = if (granted) it.localTracks else emptyList(),
                hasNearbyDevicesPermission = checkNearbyDevicesPermission(),
                hasNotificationPermission = checkNotificationPermission()
            )
        }
        if (!granted) localScanJob?.cancel()
        if (granted && (!wasGranted || _uiState.value.localTracks.isEmpty())) scanLocalLibrary()
    }

    fun scanLocalLibrary() {
        if (!hasHydratedPlayback || localScanJob?.isActive == true) return
        if (!checkAudioPermission()) {
            _uiState.update { it.copy(hasAudioPermission = false, localTracks = emptyList()) }
            return
        }
        localScanJob = viewModelScope.launch {
            if (!loadLocalLibrary()) return@launch
            val playback = playerEngine.snapshot.value
            val pending = pendingLocalPlayback
            pendingLocalPlayback = null
            if (pending != null && !playback.isPlaying) {
                restorePersistedPlayback(pending, pending.currentTrackId, playback.playMode)
            }
            restoreLibraryQueueIfEmpty(playback.currentTrack?.id, playback.playMode)
        }
    }

    private suspend fun loadLocalLibrary(): Boolean {
        _uiState.update { it.copy(hasAudioPermission = true, isScanningLocal = true) }
        return try {
            val local = scanner.scanAll()
            if (!checkAudioPermission()) return false
            _uiState.update { it.copy(localTracks = local) }
            playerEngine.refreshQueueTrackMetadata(local.associateBy { it.id })
            true
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            Log.w("BusicViewModel", "Could not query MediaStore audio", error)
            false
        } finally {
            val granted = checkAudioPermission()
            _uiState.update {
                it.copy(
                    hasAudioPermission = granted,
                    localTracks = if (granted) it.localTracks else emptyList(),
                    isScanningLocal = false
                )
            }
        }
    }

    private fun restoreLibraryQueueIfEmpty(lastTrackId: String?, playMode: PlayMode) {
        val combined = _uiState.value.allTracks
        if (pendingLocalPlayback == null && playerEngine.snapshot.value.queue.isEmpty() && combined.isNotEmpty()) {
            restoreLastQueue(combined, lastTrackId, playMode)
        }
    }

    private fun restoreLastQueue(tracks: List<AudioTrack>, lastTrackId: String?, mode: PlayMode) {
        val idx = lastTrackId?.let { id -> tracks.indexOfFirst { it.id == id } }
            ?.takeIf { it >= 0 } ?: 0
        playerEngine.restoreQueueWithoutPlaying(
            queue = tracks,
            startIndex = idx,
            startPositionMs = 0L,
            mode = mode
        )
    }

    // ===== Navigation & UI Panels =====
    fun selectBottomTab(tab: BusicBottomTab) {
        _uiState.update { it.copy(selectedBottomTab = tab, detailBackStack = emptyList()) }
    }

    fun selectLibrarySubTab(tab: LibrarySubTab) {
        _uiState.update { it.copy(selectedLibrarySubTab = tab) }
    }

    fun cycleSortOrder() {
        val orders = TrackSortOrder.entries
        _uiState.update {
            val next = orders[(orders.indexOf(it.trackSortOrder) + 1) % orders.size]
            it.copy(trackSortOrder = next)
        }
    }

    fun setTrackSortOrder(order: TrackSortOrder) {
        _uiState.update { it.copy(trackSortOrder = order) }
    }

    fun rotateQuickPicks() {
        _uiState.update { it.copy(pickShuffleSeed = it.pickShuffleSeed + 1) }
    }

    fun openDetail(page: DetailPage) {
        _uiState.update { state ->
            val nextStack = if (state.detailBackStack.lastOrNull() == page) {
                state.detailBackStack
            } else {
                state.detailBackStack + page
            }
            state.copy(detailBackStack = nextStack, isSearchOpen = false)
        }
    }

    fun closeDetail() {
        _uiState.update { state ->
            state.copy(detailBackStack = state.detailBackStack.dropLast(1))
        }
    }

    fun openSearch(preferOnline: Boolean = false) {
        _uiState.update {
            it.copy(
                isSearchOpen = true,
                isOnlineSearchTab = preferOnline
            )
        }
    }

    fun openQqMusic() {
        if (qqMusicLogin.state.value.account == null) {
            qqMusicLogin.open()
        } else {
            qqMusicLibrary.closePlaylist()
            openDetail(DetailPage.QqMusic)
        }
    }

    fun setOnlineSearchTab(enabled: Boolean) {
        if (!enabled) onlineSearchJob?.cancel()
        _uiState.update { it.copy(isOnlineSearchTab = enabled, isSearchingOnline = enabled && it.searchQuery.isNotBlank()) }
    }

    fun closeSearch() {
        onlineSearchJob?.cancel()
        _uiState.update {
            it.copy(
                isSearchOpen = false,
                searchQuery = "",
                onlineSearchResults = emptyList(),
                isSearchingOnline = false,
                onlineSearchError = null
            )
        }
    }

    fun updateSearchQuery(query: String) {
        if (_uiState.value.searchQuery.trim() == query.trim()) {
            _uiState.update { it.copy(searchQuery = query) }
            return
        }
        onlineSearchJob?.cancel()
        _uiState.update {
            it.copy(searchQuery = query, onlineSearchResults = emptyList(), onlineSearchError = null,
                isSearchingOnline = it.isOnlineSearchTab && query.isNotBlank())
        }
    }

    fun openNowPlaying() {
        // Media controls can launch the Activity before the playback controller has connected.
        _uiState.update { it.copy(isNowPlayingOpen = true) }
        _uiState.value.playback.currentTrack?.let { loadLyricsForTrack(it, forceRefresh = false) }
    }

    fun closeNowPlaying() {
        _uiState.update {
            it.copy(
                isNowPlayingOpen = false,
                isQueueSheetOpen = false,
                isLyricsSettingsSheetOpen = false,
                isLyricsMatchSheetOpen = false,
                isStemMixerSheetOpen = false
            )
        }
    }

    // ===== Real-time Vocal / Accompaniment Stem Separation =====

    fun setStemMixerSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isStemMixerSheetOpen = open) }
    }

    fun setStemSeparationEnabled(enabled: Boolean) {
        updateStemConfig { current -> current.copy(enabled = enabled) }
    }

    fun setStemBalance(balance: Float) {
        val next = StemSeparationConfig.fromBalance(balance = balance, enabled = true)
        LiveStemController.updateConfig(next)
        _uiState.update { it.copy(stemConfig = next) }
    }

    fun applyStemPreset(preset: StemPreset) {
        val next = StemSeparationConfig.fromPreset(preset)
        LiveStemController.updateConfig(next)
        _uiState.update { it.copy(stemConfig = next) }
    }

    fun updateStemConfig(transform: (StemSeparationConfig) -> StemSeparationConfig) {
        val next = transform(_uiState.value.stemConfig)
        LiveStemController.updateConfig(next)
        _uiState.update { it.copy(stemConfig = next) }
    }

    fun setLyricsMode(enabled: Boolean) {
        _uiState.update { it.copy(isLyricsMode = enabled) }
        if (enabled) {
            _uiState.value.playback.currentTrack?.let { loadLyricsForTrack(it, forceRefresh = false) }
        }
    }

    fun toggleLyricsMode() {
        setLyricsMode(!_uiState.value.isLyricsMode)
    }

    fun setLyricsSettingsSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isLyricsSettingsSheetOpen = open) }
    }

    fun setLyricsMatchSheetOpen(open: Boolean) {
        if (!open) {
            lyricSearchJob?.cancel()
            _uiState.update {
                it.copy(
                    isLyricsMatchSheetOpen = false,
                    isSearchingLyrics = false,
                    lyricSearchError = null
                )
            }
        } else {
            _uiState.update {
                it.copy(
                    isLyricsMatchSheetOpen = true,
                    isLyricsSettingsSheetOpen = false,
                    lyricSearchResults = emptyList(),
                    lyricSearchError = null
                )
            }
            val current = _uiState.value.playback.currentTrack
            if (current != null) {
                val defaultQuery = buildString {
                    append(current.title)
                    if (!isUnknownArtistName(current.artist)) {
                        append(' ')
                        append(current.artist)
                    }
                }.trim()
                if (defaultQuery.isNotEmpty()) {
                    searchLyricsCandidates(defaultQuery)
                }
            }
        }
    }

    fun reloadCurrentLyrics() {
        val current = _uiState.value.playback.currentTrack ?: return
        val boundId = _uiState.value.manualLyricBindings[current.id]
        lyricsRepository.clearCacheForTrack(current.id, boundId)
        lastLoadedLyricsKey = null
        loadLyricsForTrack(current, forceRefresh = true)
    }

    fun updateLyricsSettings(transform: (LyricsDisplaySettings) -> LyricsDisplaySettings) {
        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(
                    lyricsSettings = transform(state.settings.lyricsSettings)
                )
            )
        }
        persistNow()
    }

    fun cycleLyricSecondaryMode(hasTranslation: Boolean, hasRomaji: Boolean) {
        val available = buildList {
            add(LyricSecondaryMode.NONE)
            if (hasTranslation) add(LyricSecondaryMode.TRANSLATION)
            if (hasRomaji) add(LyricSecondaryMode.ROMAJI)
            if (hasTranslation && hasRomaji) add(LyricSecondaryMode.BOTH)
        }
        if (available.size <= 1) return
        updateLyricsSettings { current ->
            val idx = available.indexOf(current.secondaryMode)
            val next = available[(idx + 1) % available.size]
            current.copy(secondaryMode = next)
        }
    }

    fun adjustCurrentTrackLyricOffset(deltaMs: Long) {
        val trackId = _uiState.value.playback.currentTrack?.id ?: return
        _uiState.update { state ->
            val current = state.lyricOffsetsMs[trackId] ?: 0L
            val next = (current + deltaMs).coerceIn(-15_000L, 15_000L)
            val updated = if (next == 0L) state.lyricOffsetsMs - trackId else state.lyricOffsetsMs + (trackId to next)
            state.copy(lyricOffsetsMs = updated)
        }
        persistNow()
    }

    fun resetCurrentTrackLyricOffset() {
        val trackId = _uiState.value.playback.currentTrack?.id ?: return
        _uiState.update { state ->
            state.copy(lyricOffsetsMs = state.lyricOffsetsMs - trackId)
        }
        persistNow()
    }

    fun searchLyricsCandidates(query: String) {
        lyricSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    lyricSearchResults = emptyList(),
                    isSearchingLyrics = false,
                    lyricSearchError = null
                )
            }
            return
        }
        lyricSearchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearchingLyrics = true, lyricSearchError = null) }
            val result = searchOnlineSongs(trimmed, limit = 15)
            val songs = result.tracks.filter { it.toLyricBinding() != null }
            val error = if (songs.isEmpty() && result.unavailable.isNotEmpty()) {
                AppStrings.get(R.string.error_search_lyrics_failed, "Failed to search lyrics. Please try again.")
            } else null
            _uiState.update {
                it.copy(lyricSearchResults = songs, isSearchingLyrics = false, lyricSearchError = error)
            }
        }
    }

    fun bindManualLyrics(binding: LyricBinding) {
        val current = _uiState.value.playback.currentTrack ?: return
        val prevBound = _uiState.value.manualLyricBindings[current.id]
        lyricsRepository.clearCacheForTrack(current.id, prevBound)
        _uiState.update { state ->
            state.copy(
                manualLyricBindings = state.manualLyricBindings + (current.id to binding),
                isLyricsMatchSheetOpen = false
            )
        }
        lastLoadedLyricsKey = null
        persistNow()
        loadLyricsForTrack(current, forceRefresh = true)
    }

    fun clearManualLyricsBinding() {
        val current = _uiState.value.playback.currentTrack ?: return
        val prevBound = _uiState.value.manualLyricBindings[current.id] ?: return
        lyricsRepository.clearCacheForTrack(current.id, prevBound)
        _uiState.update { state ->
            state.copy(manualLyricBindings = state.manualLyricBindings - current.id)
        }
        lastLoadedLyricsKey = null
        persistNow()
        loadLyricsForTrack(current, forceRefresh = true)
    }

    private fun loadLyricsForTrack(track: AudioTrack, forceRefresh: Boolean) {
        val boundId = _uiState.value.manualLyricBindings[track.id]
        val requestKey = "${track.id}#${boundId?.source?.name.orEmpty()}:${boundId?.songId ?: 0L}"
        val existing = _uiState.value.lyricsState
        if (!forceRefresh && lastLoadedLyricsKey == requestKey &&
            (existing is LyricsLoadState.Ready || existing is LyricsLoadState.Loading)
        ) {
            return
        }

        lyricsLoadJob?.cancel()
        lastLoadedLyricsKey = requestKey
        lyricsLoadJob = viewModelScope.launch {
            _uiState.update { it.copy(lyricsState = LyricsLoadState.Loading(track.id)) }
            runCatching {
                lyricsRepository.loadLyrics(
                    track = track,
                    binding = boundId,
                    forceRefresh = forceRefresh
                )
            }.onSuccess { parsed ->
                if (_uiState.value.playback.currentTrack?.id != track.id) return@onSuccess
                val nextState = if (parsed != null && (parsed.lines.isNotEmpty() || parsed.isPureMusic)) {
                    LyricsLoadState.Ready(parsed)
                } else {
                    LyricsLoadState.Empty(
                        track.id,
                        AppStrings.get(R.string.error_lyrics_not_found, "No lyrics found for this track")
                    )
                }
                _uiState.update { it.copy(lyricsState = nextState) }
            }.onFailure { err ->
                if (err is CancellationException) throw err
                if (_uiState.value.playback.currentTrack?.id != track.id) return@onFailure
                lastLoadedLyricsKey = null
                _uiState.update {
                    it.copy(
                        lyricsState = LyricsLoadState.Error(
                            trackId = track.id,
                            message = err.message ?: AppStrings.get(
                                R.string.error_lyrics_fetch_failed,
                                "Failed to fetch lyrics. Check your connection."
                            )
                        )
                    )
                }
            }
        }
    }

    fun setQueueSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isQueueSheetOpen = open) }
    }

    fun setSleepTimerSheetOpen(open: Boolean) {
        _uiState.update { it.copy(isSleepTimerSheetOpen = open) }
    }

    fun setCreatePlaylistDialogOpen(open: Boolean) {
        _uiState.update { it.copy(isCreatePlaylistDialogOpen = open) }
    }

    fun setAddOnlineSourceDialogOpen(open: Boolean) {
        _uiState.update { it.copy(isAddOnlineSourceDialogOpen = open) }
    }

    fun openTrackActionSheet(track: AudioTrack?) {
        _uiState.update { it.copy(actionSheetTrack = track) }
    }

    fun openAddToPlaylistDialog(track: AudioTrack?) {
        if (track?.source == TrackSource.QQ_MUSIC) {
            _uiState.update { it.copy(actionSheetTrack = null) }
            qqMusicLibrary.prepareAdd(track)
            return
        }
        _uiState.update { it.copy(addToPlaylistTrack = track, actionSheetTrack = null) }
    }

    // ===== Playback Controls =====
    fun playTrack(track: AudioTrack, queue: List<AudioTrack> = _uiState.value.allTracks) {
        pendingLocalPlayback = null
        playerEngine.playTrack(track, queue)
    }

    fun playTracksAll(tracks: List<AudioTrack>, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        pendingLocalPlayback = null
        val mode = if (shuffle) PlayMode.SHUFFLE else PlayMode.ORDER
        playerEngine.setPlayMode(mode)
        val first = if (shuffle) tracks.random() else tracks.first()
        playerEngine.playTrack(first, tracks)
        persistPlaybackState(immediate = true)
        persistNow()
    }

    fun playNextInQueue(track: AudioTrack) {
        pendingLocalPlayback = null
        playerEngine.playNextInQueue(track)
        _uiState.update { it.copy(actionSheetTrack = null) }
        persistPlaybackState(immediate = true)
    }

    fun togglePlayPause() {
        if (playerEngine.snapshot.value.currentTrack != null) pendingLocalPlayback = null
        playerEngine.togglePlayPause()
    }
    fun skipNext() = playerEngine.skipNext()
    fun skipPrevious() = playerEngine.skipPrevious()
    fun seekTo(positionMs: Long) {
        playerEngine.seekTo(positionMs)
        persistPlaybackState(immediate = false)
    }
    fun jumpToQueueIndex(index: Int) = playerEngine.jumpToQueueIndex(index)
    fun removeFromQueue(index: Int) {
        pendingLocalPlayback = null
        playerEngine.removeFromQueue(index)
        persistPlaybackState(immediate = true)
    }

    fun cyclePlayMode() {
        playerEngine.cyclePlayMode()
        persistPlaybackState(immediate = true)
        persistNow()
    }

    fun setPlayMode(mode: PlayMode) {
        playerEngine.setPlayMode(mode)
        persistPlaybackState(immediate = true)
        persistNow()
    }

    // ===== Favorites & Recent History =====
    fun toggleFavorite(trackId: String) {
        val currentState = _uiState.value
        if (trackId.startsWith("qq_")) {
            val track = currentState.trackById[trackId] ?: qqMusicLibrary.state.value.tracks.firstOrNull { it.id == trackId }
            if (track != null) qqMusicLibrary.toggleLiked(track)
            return
        }
        val ncmSongId = if (trackId.startsWith("ncm_")) {
            trackId.removePrefix("ncm_").toLongOrNull()
        } else {
            currentState.trackById[trackId]?.neteaseSongId
        }
        val wasFav = currentState.isFavorite(trackId)
        val nowFav = !wasFav
        val trackObj = currentState.trackById[trackId]

        _uiState.update { state ->
            val updatedFavs = if (nowFav) state.favoriteTrackIds + trackId else state.favoriteTrackIds - trackId
            val updatedLiked = if (ncmSongId != null) {
                if (nowFav) state.neteaseLikedSongIds + ncmSongId else state.neteaseLikedSongIds - ncmSongId
            } else {
                state.neteaseLikedSongIds
            }
            val updatedCache = if (trackObj != null && trackObj.source == TrackSource.NETEASE) {
                state.neteaseTrackCache + (trackObj.id to trackObj)
            } else {
                state.neteaseTrackCache
            }
            state.copy(
                favoriteTrackIds = updatedFavs,
                neteaseLikedSongIds = updatedLiked,
                neteaseTrackCache = updatedCache
            )
        }
        persistNow()

        if (ncmSongId != null && _uiState.value.neteaseAccount != null) {
            viewModelScope.launch {
                NeteaseClient.toggleLikeSong(ncmSongId, nowFav)
            }
        }
    }

    private fun recordTrackPlayed(track: AudioTrack) {
        _uiState.update { state ->
            val updated = (listOf(track.id) + state.recentTrackIds.filterNot { it == track.id }).take(50)
            val updatedCache = if (track.source == TrackSource.NETEASE) {
                state.neteaseTrackCache + (track.id to track)
            } else {
                state.neteaseTrackCache
            }
            val qqCache = if (track.source == TrackSource.QQ_MUSIC) {
                (state.qqMusicTrackCache + (track.id to track)).filterKeys { it in updated }
            } else state.qqMusicTrackCache
            state.copy(recentTrackIds = updated, neteaseTrackCache = updatedCache, qqMusicTrackCache = qqCache)
        }
        persistPlaybackState(immediate = true)
        persistNow()
    }

    fun clearRecentHistory() {
        _uiState.update { it.copy(recentTrackIds = emptyList(), qqMusicTrackCache = emptyMap()) }
        persistNow()
    }

    // ===== User Playlists =====
    fun createPlaylist(name: String, initialTrackId: String? = null) {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return
        val newPlaylist = UserPlaylist(
            id = "pl_${UUID.randomUUID().toString().take(8)}",
            name = trimmed,
            trackIds = listOfNotNull(initialTrackId)
        )
        _uiState.update {
            it.copy(
                playlists = listOf(newPlaylist) + it.playlists,
                isCreatePlaylistDialogOpen = false,
                addToPlaylistTrack = null
            )
        }
        persistNow()
    }

    fun deletePlaylist(playlistId: String) {
        _uiState.update { state ->
            state.copy(
                playlists = state.playlists.filterNot { it.id == playlistId },
                detailBackStack = state.detailBackStack.filterNot {
                    it is DetailPage.Playlist && it.playlistId == playlistId
                }
            )
        }
        persistNow()
    }

    fun addTrackToPlaylist(playlistId: String, trackId: String) {
        _uiState.update { state ->
            val trackObj = state.trackById[trackId]
            val updatedCache = if (trackObj != null && trackObj.source == TrackSource.NETEASE) {
                state.neteaseTrackCache + (trackObj.id to trackObj)
            } else {
                state.neteaseTrackCache
            }
            val updated = state.playlists.map { pl ->
                if (pl.id == playlistId && trackId !in pl.trackIds) {
                    pl.copy(trackIds = pl.trackIds + trackId)
                } else {
                    pl
                }
            }
            state.copy(
                playlists = updated,
                neteaseTrackCache = updatedCache,
                addToPlaylistTrack = null
            )
        }
        persistNow()
    }

    fun removeTrackFromPlaylist(playlistId: String, trackId: String) {
        _uiState.update { state ->
            val updated = state.playlists.map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(trackIds = pl.trackIds.filterNot { it == trackId })
                } else {
                    pl
                }
            }
            state.copy(playlists = updated)
        }
        persistNow()
    }

    // ===== Online Audio Sources =====
    fun addOnlineSource(name: String, url: String, kind: OnlineSourceKind) {
        val cleanUrl = url.trim()
        if (cleanUrl.isEmpty()) return
        val cleanName = name.trim().ifEmpty {
            cleanUrl.substringAfter("://").substringBefore('/').ifEmpty {
                AppStrings.get(R.string.online_default_playlist_name, "Online Playlist")
            }
        }
        val config = OnlineSourceConfig(
            id = "src_${UUID.randomUUID().toString().take(8)}",
            name = cleanName,
            url = cleanUrl,
            kind = kind
        )
        _uiState.update {
            it.copy(
                onlineSources = listOf(config) + it.onlineSources,
                isAddOnlineSourceDialogOpen = false
            )
        }
        syncOnlineSource(config.id)
    }

    fun syncOnlineSource(sourceId: String) {
        val target = _uiState.value.onlineSources.firstOrNull { it.id == sourceId } ?: return
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isSyncingOnline = true,
                    onlineSources = state.onlineSources.map {
                        if (it.id == sourceId) it.copy(lastError = null) else it
                    }
                )
            }
            val result = fetchOnlineSourceWithRetry(target)
            _uiState.update { state ->
                val updatedSources = state.onlineSources.map {
                    if (it.id == sourceId) result.source else it
                }
                val keptTracks = state.onlineTracks.filterNot { it.sourceId == sourceId }
                val updatedTracks = if (result.errorMessage == null) {
                    result.tracks + keptTracks
                } else {
                    state.onlineTracks
                }
                state.copy(
                    onlineSources = updatedSources,
                    onlineTracks = updatedTracks,
                    isSyncingOnline = false
                )
            }
            persistNow()
        }
    }

    fun syncAllOnlineSources() {
        val sources = _uiState.value.onlineSources
        if (sources.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { state ->
                state.copy(
                    isSyncingOnline = true,
                    onlineSources = state.onlineSources.map { it.copy(lastError = null) }
                )
            }
            val updatedSources = mutableListOf<OnlineSourceConfig>()
            val newTracks = mutableListOf<AudioTrack>()
            val oldTracks = _uiState.value.onlineTracks
            for (src in sources) {
                val res = fetchOnlineSourceWithRetry(src)
                updatedSources += res.source
                if (res.errorMessage == null) {
                    newTracks += res.tracks
                } else {
                    newTracks += oldTracks.filter { it.sourceId == src.id }
                }
            }
            _uiState.update {
                it.copy(
                    onlineSources = updatedSources,
                    onlineTracks = newTracks,
                    isSyncingOnline = false
                )
            }
            persistNow()
        }
    }

    private suspend fun fetchOnlineSourceWithRetry(
        source: OnlineSourceConfig,
        maxRetries: Int = 2
    ): cn.bin.busic.data.OnlineFetchResult {
        var latest = onlineFetcher.fetchSource(source)
        var attempt = 0
        while (latest.errorMessage != null && attempt < maxRetries) {
            attempt++
            delay(550L * attempt)
            latest = onlineFetcher.fetchSource(source)
        }
        return latest
    }

    fun removeOnlineSource(sourceId: String) {
        _uiState.update { state ->
            state.copy(
                onlineSources = state.onlineSources.filterNot { it.id == sourceId },
                onlineTracks = state.onlineTracks.filterNot { it.sourceId == sourceId }
            )
        }
        persistNow()
    }

    // ===== Sleep Timer =====
    fun selectSleepTimer(option: SleepTimerOption) {
        sleepTimerJob?.cancel()
        sleepTimerJob = null

        when (option) {
            SleepTimerOption.OFF -> {
                _uiState.update {
                    it.copy(
                        sleepTimer = SleepTimerState(),
                        isSleepTimerSheetOpen = false
                    )
                }
            }
            SleepTimerOption.AFTER_TRACK -> {
                _uiState.update {
                    it.copy(
                        sleepTimer = SleepTimerState(
                            activeOption = option,
                            remainingSeconds = 0,
                            stopAfterCurrentTrack = true
                        ),
                        isSleepTimerSheetOpen = false
                    )
                }
            }
            else -> {
                val totalSeconds = (option.minutes ?: 0) * 60
                _uiState.update {
                    it.copy(
                        sleepTimer = SleepTimerState(
                            activeOption = option,
                            remainingSeconds = totalSeconds,
                            stopAfterCurrentTrack = false
                        ),
                        isSleepTimerSheetOpen = false
                    )
                }
                sleepTimerJob = viewModelScope.launch {
                    var left = totalSeconds
                    while (isActive && left > 0) {
                        delay(1000L)
                        left -= 1
                        _uiState.update {
                            it.copy(sleepTimer = it.sleepTimer.copy(remainingSeconds = left))
                        }
                    }
                    if (isActive && left <= 0) {
                        playerEngine.pause()
                        _uiState.update { it.copy(sleepTimer = SleepTimerState()) }
                    }
                }
            }
        }
    }

    private fun consumeStopAfterCurrentTrack(): Boolean {
        val active = _uiState.value.sleepTimer.stopAfterCurrentTrack
        if (active) {
            _uiState.update { it.copy(sleepTimer = SleepTimerState()) }
        }
        return active
    }

    // ===== NetEase Cloud Music (PC Protocol) =====

    fun setNeteaseLoginDialogOpen(open: Boolean) {
        _uiState.update { it.copy(isNeteaseLoginDialogOpen = open) }
    }

    private fun verifyNeteaseSessionSilently() {
        viewModelScope.launch {
            runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchLoginStatus() } }
                .onSuccess { account ->
                    if (account != null) {
                        _uiState.update { it.copy(neteaseAccount = account) }
                        persistNow()
                    } else {
                        val refreshed = runCatching { NeteaseClient.refreshLogin() }.getOrDefault(false)
                        val retryAccount = if (refreshed) {
                            runCatching { executeWithRetry(maxRetries = 1) { NeteaseClient.fetchLoginStatus() } }.getOrNull()
                        } else null
                        if (retryAccount != null) {
                            _uiState.update { it.copy(neteaseAccount = retryAccount) }
                            persistNow()
                        } else if (refreshed) {
                            // Server explicitly confirmed session invalid
                            NeteaseClient.clearSession()
                            _uiState.update {
                                it.copy(
                                    neteaseAccount = null,
                                    neteasePlaylists = emptyList(),
                                    neteaseDailySongs = emptyList(),
                                    neteaseLibraryTracks = emptyList(),
                                    neteaseLikedSongIds = emptySet()
                                )
                            }
                            persistNow()
                            loadNeteaseDiscovery()
                        }
                    }
                }
            // On network failure (offline/poor connection), keep cached account & cached Home data intact!
        }
    }

    private fun verifyAndSyncNeteaseSession() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingNetease = true, neteaseError = null) }
            runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchLoginStatus() } }
                .onSuccess { account ->
                    if (account != null) {
                        _uiState.update { it.copy(neteaseAccount = account, neteaseError = null) }
                        persistNow()
                        syncNeteaseLibrary()
                    } else {
                        val refreshed = runCatching { NeteaseClient.refreshLogin() }.getOrDefault(false)
                        val retryAccount = if (refreshed) {
                            runCatching { executeWithRetry(maxRetries = 1) { NeteaseClient.fetchLoginStatus() } }.getOrNull()
                        } else null
                        if (retryAccount != null) {
                            _uiState.update { it.copy(neteaseAccount = retryAccount, neteaseError = null) }
                            persistNow()
                            syncNeteaseLibrary()
                        } else {
                            NeteaseClient.clearSession()
                            _uiState.update {
                                it.copy(
                                    neteaseAccount = null,
                                    neteasePlaylists = emptyList(),
                                    neteaseDailySongs = emptyList(),
                                    neteaseLibraryTracks = emptyList(),
                                    neteaseLikedSongIds = emptySet(),
                                    isSyncingNetease = false
                                )
                            }
                            persistNow()
                            loadNeteaseDiscovery()
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSyncingNetease = false,
                            neteaseError = err.message ?: AppStrings.get(
                                R.string.error_netease_connect_failed,
                                "Failed to connect to NetEase servers"
                            )
                        )
                    }
                }
        }
    }

    fun onNeteaseQrLoginSuccess() {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncingNetease = true, neteaseError = null) }
            runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchLoginStatus() } }
                .onSuccess { account ->
                    if (account != null) {
                        _uiState.update {
                            it.copy(
                                neteaseAccount = account,
                                isNeteaseLoginDialogOpen = false,
                                neteaseError = null
                            )
                        }
                        persistNow()
                        syncNeteaseLibrary()
                    } else {
                        _uiState.update {
                            it.copy(
                                isSyncingNetease = false,
                                neteaseError = AppStrings.get(
                                    R.string.error_netease_qr_account_failed,
                                    "QR confirmed, but failed to load account profile"
                                )
                            )
                        }
                    }
                }
                .onFailure { err ->
                    _uiState.update {
                        it.copy(
                            isSyncingNetease = false,
                            neteaseError = err.message ?: AppStrings.get(
                                R.string.error_netease_verify_failed,
                                "Failed to verify NetEase sign-in status"
                            )
                        )
                    }
                }
        }
    }

    fun loginNeteaseWithCookie(rawCookie: String, onResult: (Result<NeteaseAccount>) -> Unit) {
        viewModelScope.launch {
            val result = runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.loginWithCookie(rawCookie) } }
            result.onSuccess { account ->
                _uiState.update {
                    it.copy(
                        neteaseAccount = account,
                        isNeteaseLoginDialogOpen = false,
                        neteaseError = null
                    )
                }
                persistNow()
                syncNeteaseLibrary()
            }
            onResult(result)
        }
    }

    fun logoutNetease() {
        viewModelScope.launch {
            NeteaseClient.logout()
            _uiState.update { state ->
                state.copy(
                    neteaseAccount = null,
                    neteasePlaylists = emptyList(),
                    neteaseDailySongs = emptyList(),
                    neteaseLibraryTracks = emptyList(),
                    neteasePlaylistTracks = emptyMap(),
                    neteaseLikedSongIds = emptySet(),
                    neteaseError = null,
                    detailBackStack = state.detailBackStack.filterNot {
                        it is DetailPage.NeteaseDaily || it is DetailPage.NeteasePlaylist
                    }
                )
            }
            persistNow()
            loadNeteaseDiscovery()
        }
    }

    fun loadNeteaseDiscovery() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingNeteaseDiscovery = true, neteaseDiscoveryError = null) }
            val (recResult, albumsResult) = coroutineScope {
                val recDef = async { runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchRecommendPlaylists(12) } } }
                val albDef = async { runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchHomeAlbums(12) } } }
                recDef.await() to albDef.await()
            }

            val recPlaylists = recResult.getOrElse { _uiState.value.neteaseRecommendPlaylists }
            val homeAlbums = albumsResult.getOrElse { _uiState.value.neteaseHomeAlbums }

            var publicPicks = _uiState.value.neteasePublicPicks
            var picksError: Throwable? = null
            if (_uiState.value.neteaseDailySongs.isEmpty() && recPlaylists.isNotEmpty()) {
                val firstPl = recPlaylists.first()
                val fetched = runCatching {
                    executeWithRetry(maxRetries = 2) {
                        NeteaseClient.fetchPlaylistTracks(firstPl.id, firstPl.name).take(24)
                    }
                }
                if (fetched.isSuccess && !fetched.getOrNull().isNullOrEmpty()) {
                    publicPicks = fetched.getOrThrow()
                } else {
                    picksError = fetched.exceptionOrNull()
                }
            }

            val anySucceeded = recResult.isSuccess || albumsResult.isSuccess ||
                (publicPicks.isNotEmpty() && picksError == null)
            val errMsg = if (!anySucceeded) {
                recResult.exceptionOrNull()?.message
                    ?: albumsResult.exceptionOrNull()?.message
                    ?: picksError?.message
                    ?: AppStrings.get(
                        R.string.error_network_check,
                        "Network request failed. Please check your connection."
                    )
            } else {
                null
            }

            _uiState.update { state ->
                state.copy(
                    neteaseRecommendPlaylists = recPlaylists,
                    neteaseHomeAlbums = homeAlbums,
                    neteasePublicPicks = publicPicks,
                    isLoadingNeteaseDiscovery = false,
                    neteaseDiscoveryError = errMsg
                )
            }
            if (anySucceeded) {
                persistNow()
            }
        }
    }

    fun syncNeteaseLibrary() {
        val account = _uiState.value.neteaseAccount ?: run {
            loadNeteaseDiscovery()
            return
        }
        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isSyncingNetease = true,
                    neteaseError = null,
                    neteaseDiscoveryError = null
                )
            }

            // Fire all 5 Home/Mine NetEase endpoints concurrently (each auto-retries 2x on failure -> 3 attempts)
            val results = coroutineScope {
                val playlistsDef = async { runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchUserPlaylists(account.userId) } } }
                val dailyDef = async { runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchDailyRecommendSongs() } } }
                val likeDef = async { runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchLikeList(account.userId) } } }
                val recDef = async { runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchRecommendPlaylists(12) } } }
                val albumsDef = async { runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchHomeAlbums(12) } } }
                listOf(playlistsDef.await(), dailyDef.await(), likeDef.await(), recDef.await(), albumsDef.await())
            }

            @Suppress("UNCHECKED_CAST")
            val playlistsResult = results[0] as Result<List<NeteasePlaylistMeta>>
            @Suppress("UNCHECKED_CAST")
            val dailyResult = results[1] as Result<List<AudioTrack>>
            @Suppress("UNCHECKED_CAST")
            val likeResult = results[2] as Result<Set<Long>>
            @Suppress("UNCHECKED_CAST")
            val recResult = results[3] as Result<List<NeteasePlaylistMeta>>
            @Suppress("UNCHECKED_CAST")
            val albumsResult = results[4] as Result<List<NeteaseAlbumMeta>>

            val playlists = playlistsResult.getOrElse { _uiState.value.neteasePlaylists }
            val daily = dailyResult.getOrElse { _uiState.value.neteaseDailySongs }
            val likedIds = likeResult.getOrElse { _uiState.value.neteaseLikedSongIds }
            val recPlaylists = recResult.getOrElse { _uiState.value.neteaseRecommendPlaylists }
            val homeAlbums = albumsResult.getOrElse { _uiState.value.neteaseHomeAlbums }

            val anyHomeSucceeded = playlistsResult.isSuccess || dailyResult.isSuccess ||
                likeResult.isSuccess || recResult.isSuccess || albumsResult.isSuccess
            val finalError = if (!anyHomeSucceeded) {
                dailyResult.exceptionOrNull()?.message
                    ?: playlistsResult.exceptionOrNull()?.message
                    ?: recResult.exceptionOrNull()?.message
                    ?: AppStrings.get(
                        R.string.error_netease_connect_check,
                        "Failed to connect to NetEase servers. Check your network."
                    )
            } else if (playlistsResult.isFailure && playlists.isEmpty()) {
                playlistsResult.exceptionOrNull()?.message
            } else {
                null
            }

            // Immediately publish fresh Home/Mine results so UI updates without waiting for secondary playlist tracks
            _uiState.update { state ->
                state.copy(
                    neteasePlaylists = playlists,
                    neteaseDailySongs = daily,
                    neteaseLikedSongIds = likedIds,
                    neteaseRecommendPlaylists = recPlaylists,
                    neteaseHomeAlbums = homeAlbums,
                    neteaseError = finalError,
                    neteaseDiscoveryError = if (!anyHomeSucceeded) finalError else null
                )
            }

            // Sync tracks from user's top NetEase playlists (liked playlist first) in parallel with auto-retry
            val syncedMap = LinkedHashMap(_uiState.value.neteasePlaylistTracks)
            val orderedPlaylists = playlists.sortedByDescending { it.isLikedPlaylist }.take(6)
            if (orderedPlaylists.isNotEmpty() && anyHomeSucceeded) {
                val fetchedPairs = coroutineScope {
                    orderedPlaylists.map { pl ->
                        async {
                            pl.id to runCatching {
                                executeWithRetry(maxRetries = 2) {
                                    NeteaseClient.fetchPlaylistTracks(pl.id, pl.name)
                                }
                            }.getOrNull()
                        }
                    }.map { it.await() }
                }
                fetchedPairs.forEach { (plId, tracks) ->
                    if (!tracks.isNullOrEmpty()) {
                        syncedMap[plId] = tracks
                    }
                }
            }

            val seen = HashSet<String>()
            val mergedLibrary = ArrayList<AudioTrack>()
            orderedPlaylists.forEach { pl ->
                syncedMap[pl.id]?.forEach { t ->
                    if (seen.add(t.id)) mergedLibrary.add(t)
                }
            }
            if (mergedLibrary.isEmpty()) {
                daily.forEach { t ->
                    if (seen.add(t.id)) mergedLibrary.add(t)
                }
            }

            _uiState.update { state ->
                state.copy(
                    neteasePlaylistTracks = syncedMap,
                    neteaseLibraryTracks = if (mergedLibrary.isNotEmpty()) mergedLibrary else state.neteaseLibraryTracks,
                    isSyncingNetease = false
                )
            }
            if (anyHomeSucceeded) {
                persistNow()
            }
        }
    }

    fun openNeteaseAlbum(meta: NeteaseAlbumMeta) {
        openDetail(DetailPage.NeteaseAlbum(meta.id, meta.name, meta.artist))
        if (_uiState.value.neteaseAlbumTracks[meta.id].isNullOrEmpty()) {
            loadNeteaseAlbum(meta.id, meta.name)
        }
    }

    fun loadNeteaseAlbum(albumId: Long, titleHint: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(loadingNeteaseAlbumId = albumId, neteaseError = null) }
            runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchAlbumTracks(albumId, titleHint) } }
                .onSuccess { tracks ->
                    _uiState.update { state ->
                        state.copy(
                            neteaseAlbumTracks = state.neteaseAlbumTracks + (albumId to tracks),
                            loadingNeteaseAlbumId = if (state.loadingNeteaseAlbumId == albumId) null else state.loadingNeteaseAlbumId,
                            neteaseError = null
                        )
                    }
                }
                .onFailure { err ->
                    _uiState.update { state ->
                        state.copy(
                            loadingNeteaseAlbumId = if (state.loadingNeteaseAlbumId == albumId) null else state.loadingNeteaseAlbumId,
                            neteaseError = err.message ?: AppStrings.get(
                                R.string.error_netease_album_failed,
                                "Failed to load NetEase album"
                            )
                        )
                    }
                }
        }
    }

    fun refreshAllLibrary() {
        if (checkAudioPermission()) {
            scanLocalLibrary()
        }
        if (_uiState.value.neteaseAccount != null) {
            syncNeteaseLibrary()
        } else {
            loadNeteaseDiscovery()
        }
        syncAllOnlineSources()
    }

    fun openNeteasePlaylist(meta: NeteasePlaylistMeta) {
        openDetail(DetailPage.NeteasePlaylist(meta.id, meta.name))
        if (_uiState.value.neteasePlaylistTracks[meta.id].isNullOrEmpty()) {
            loadNeteasePlaylist(meta.id, meta.name)
        }
    }

    fun loadNeteasePlaylist(playlistId: Long, titleHint: String) {
        viewModelScope.launch {
            _uiState.update { it.copy(loadingNeteasePlaylistId = playlistId, neteaseError = null) }
            runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.fetchPlaylistTracks(playlistId, titleHint) } }
                .onSuccess { tracks ->
                    _uiState.update { state ->
                        state.copy(
                            neteasePlaylistTracks = state.neteasePlaylistTracks + (playlistId to tracks),
                            loadingNeteasePlaylistId = if (state.loadingNeteasePlaylistId == playlistId) null else state.loadingNeteasePlaylistId,
                            neteaseError = null
                        )
                    }
                    persistNow()
                }
                .onFailure { err ->
                    _uiState.update { state ->
                        state.copy(
                            loadingNeteasePlaylistId = if (state.loadingNeteasePlaylistId == playlistId) null else state.loadingNeteasePlaylistId,
                            neteaseError = err.message ?: AppStrings.get(
                                R.string.error_netease_playlist_failed,
                                "Failed to load NetEase playlist"
                            )
                        )
                    }
                }
        }
    }

    fun openNeteaseDaily() {
        openDetail(DetailPage.NeteaseDaily)
        if (_uiState.value.neteaseDailySongs.isEmpty() && _uiState.value.neteaseAccount != null) {
            syncNeteaseLibrary()
        }
    }

    fun searchOnline(query: String) {
        onlineSearchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update {
                it.copy(
                    onlineSearchResults = emptyList(),
                    isSearchingOnline = false,
                    onlineSearchError = null
                )
            }
            return
        }
        onlineSearchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearchingOnline = true, onlineSearchError = null) }
            val results = searchOnlineSongs(trimmed, limit = 30)
            val error = results.unavailable.takeIf { it.isNotEmpty() }?.let { sources ->
                val names = sources.joinToString(" / ") { it.onlineBadge.orEmpty() }
                AppStrings.get(R.string.search_online_unavailable, names, fallback = "$names search is unavailable")
            }
            _uiState.update { it.copy(onlineSearchResults = results.tracks, isSearchingOnline = false, onlineSearchError = error) }
        }
    }

    fun updateNeteaseQuality(quality: NeteaseQuality) {
        _uiState.update { it.copy(settings = it.settings.copy(neteaseQuality = quality)) }
        NeteaseClient.updatePreferredQuality(quality)
        persistNow()
    }

    // ===== Settings =====
    fun updatePauseOnNoisy(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(pauseOnNoisy = enabled)) }
        LivePlaybackConfig.update(_uiState.value.settings)
        persistNow()
    }

    fun updateHandleAudioFocus(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(handleAudioFocus = enabled)) }
        LivePlaybackConfig.update(_uiState.value.settings)
        persistNow()
    }

    private fun startPlaybackCheckpointLoop() {
        if (playbackCheckpointJob?.isActive == true) return
        playbackCheckpointJob = viewModelScope.launch {
            while (isActive) {
                delay(5_000L)
                if (playerEngine.snapshot.value.isPlaying) {
                    persistPlaybackState(immediate = true)
                }
            }
        }
    }

    private fun stopPlaybackCheckpointLoop() {
        playbackCheckpointJob?.cancel()
        playbackCheckpointJob = null
    }

    private fun buildCurrentPlaybackSnapshot(): PersistedPlaybackState {
        val snap = playerEngine.snapshot.value
        val prog = playerEngine.progress.value
        return PersistedPlaybackState(
            queue = snap.queue,
            currentIndex = snap.currentIndex,
            currentTrackId = snap.currentTrack?.id,
            positionMs = prog.positionMs.coerceAtLeast(0L),
            playMode = snap.playMode,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    private fun persistPlaybackState(immediate: Boolean = false) {
        if (!hasHydratedPlayback || pendingLocalPlayback != null) return
        playbackPersistJob?.cancel()
        playbackPersistJob = viewModelScope.launch {
            if (!immediate) {
                delay(400L)
            }
            val snapshot = buildCurrentPlaybackSnapshot()
            withContext(NonCancellable) {
                persistence.saveLastPlayback(snapshot)
            }
        }
    }

    fun flushPlaybackPersistence() {
        if (!hasHydratedPlayback || pendingLocalPlayback != null) return
        val snapshot = buildCurrentPlaybackSnapshot()
        if (snapshot.queue.isEmpty()) return
        playbackPersistJob?.cancel()
        playbackPersistJob = viewModelScope.launch(Dispatchers.IO + NonCancellable) {
            persistence.saveLastPlaybackBlocking(snapshot)
        }
    }

    private fun persistNow(immediate: Boolean = false) {
        persistJob?.cancel()
        persistJob = viewModelScope.launch {
            if (!immediate) {
                delay(800L)
            }
            val s = _uiState.value
            val livePlayback = playerEngine.snapshot.value
            val currentTrackId = livePlayback.currentTrack?.id ?: s.playback.currentTrack?.id
            val referencedIds = HashSet<String>().apply {
                addAll(s.favoriteTrackIds)
                addAll(s.recentTrackIds)
                s.playlists.forEach { addAll(it.trackIds) }
                currentTrackId?.let { add(it) }
            }
            val persistedNeteaseTracks = s.neteaseTrackCache.values
                .filter { it.id in referencedIds }
                .take(150)

            val snapshot = PersistedBusicData(
                favoriteTrackIds = s.favoriteTrackIds,
                recentTrackIds = s.recentTrackIds,
                playlists = s.playlists,
                onlineSources = s.onlineSources,
                onlineTracks = s.onlineTracks,
                playMode = livePlayback.playMode,
                settings = s.settings,
                lastTrackId = currentTrackId,
                neteaseCookies = NeteaseClient.exportCookies(),
                neteaseAccount = s.neteaseAccount,
                neteasePlaylists = s.neteasePlaylists,
                neteaseDailySongs = s.neteaseDailySongs.take(60),
                neteaseLikedSongIds = s.neteaseLikedSongIds,
                neteaseRecommendPlaylists = s.neteaseRecommendPlaylists.take(16),
                neteaseHomeAlbums = s.neteaseHomeAlbums.take(16),
                neteasePublicPicks = s.neteasePublicPicks.take(30),
                neteasePlaylistTracks = s.neteasePlaylistTracks,
                neteaseCachedTracks = persistedNeteaseTracks,
                qqMusicCachedTracks = s.qqMusicTrackCache.values.toList(),
                neteaseLibraryTracks = s.neteaseLibraryTracks.take(250),
                lyricOffsetsMs = s.lyricOffsetsMs,
                manualLyricBindings = s.manualLyricBindings,
                hasCompletedOnboarding = s.hasCompletedOnboarding
            )
            withContext(NonCancellable) {
                persistence.save(snapshot)
            }
        }
    }

    override fun onCleared() {
        if (hasHydratedPlayback && pendingLocalPlayback == null) {
            val snapshot = buildCurrentPlaybackSnapshot()
            if (snapshot.queue.isNotEmpty()) {
                persistence.saveLastPlaybackBlocking(snapshot)
            }
        }
        sleepTimerJob?.cancel()
        onlineSearchJob?.cancel()
        lyricsLoadJob?.cancel()
        lyricSearchJob?.cancel()
        persistJob?.cancel()
        playbackPersistJob?.cancel()
        playbackCheckpointJob?.cancel()
        playerEngine.release()
        super.onCleared()
    }
}
