package cn.bin.busic.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.bin.busic.BusicUiState
import cn.bin.busic.DetailPage
import cn.bin.busic.R
import cn.bin.busic.i18n.AppLanguageOption
import cn.bin.busic.i18n.BusicLocaleManager
import cn.bin.busic.i18n.formatTrackCountLabel
import cn.bin.busic.i18n.localizedAlbum
import cn.bin.busic.i18n.localizedArtist
import cn.bin.busic.data.qqmusic.QqMusicAccount
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.NeteaseQuality
import cn.bin.busic.model.OnlineSourceKind
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.SleepTimerOption
import cn.bin.busic.model.TrackSortOrder
import cn.bin.busic.model.UserPlaylist
import cn.bin.busic.ui.components.ActionEmptyCard
import cn.bin.busic.ui.components.BusicCircularLoadingCard
import cn.bin.busic.ui.components.SourceIconBadge
import cn.bin.busic.ui.components.TrackArtwork
import cn.bin.busic.ui.components.TrackListRow
import cn.bin.busic.ui.components.groupedTrackItems
import cn.bin.busic.ui.components.MiniPlayerDockContentPadding
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.theme.NeteaseAccent
import cn.bin.busic.ui.theme.QuickCloudAccent
import cn.bin.busic.ui.theme.QuickFavoritesAccent
import cn.bin.busic.ui.theme.QuickLocalAccent
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.RadioButtonPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun SearchScreen(
    state: BusicUiState,
    onQueryChange: (String) -> Unit,
    onSelectOnlineTab: (Boolean) -> Unit,
    onSearchOnline: (String) -> Unit,
    onClose: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onTrackMore: (AudioTrack) -> Unit
) {
    val q = state.searchQuery.trim()
    val isOnlineTab = state.isOnlineSearchTab
    val searchTabs = listOf(
        stringResource(R.string.common_local),
        stringResource(R.string.search_online_title)
    )

    LaunchedEffect(q, isOnlineTab) {
        if (isOnlineTab) {
            if (q.isEmpty()) {
                onSearchOnline("")
            } else {
                delay(380L)
                onSearchOnline(q)
            }
        }
    }

    val matchedTracks = remember(q, state.allTracks) {
        if (q.isEmpty()) emptyList()
        else state.allTracks.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.artist.contains(q, ignoreCase = true) ||
                it.album.contains(q, ignoreCase = true) ||
                it.folderName.contains(q, ignoreCase = true)
        }
    }
    val matchedAlbums = remember(q, state.albums) {
        if (q.isEmpty()) emptyList()
        else state.albums.filter {
            it.title.contains(q, ignoreCase = true) || it.artist.contains(q, ignoreCase = true)
        }
    }
    val matchedFolders = remember(q, state.localFolders) {
        if (q.isEmpty()) emptyList()
        else state.localFolders.filter {
            it.name.contains(q, ignoreCase = true) || it.path.contains(q, ignoreCase = true)
        }
    }

    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = stringResource(R.string.common_search),
                expandable = false,
                progressiveBlur = false,
                backdrop = null,
                navigationIcon = {
                    GlassIconButton(
                        onClick = onClose,
                        modifier = Modifier.padding(start = 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Back,
                            contentDescription = stringResource(R.string.common_back),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                },
                bottomContent = {
                    TabRowWithContour(
                        tabs = searchTabs,
                        selectedTabIndex = if (isOnlineTab) 1 else 0,
                        onTabSelected = { idx -> onSelectOnlineTab(idx == 1) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical(),
            contentPadding = rememberExtraPaddingValues(
                base = innerPadding,
                extraTop = 8.dp,
                extraBottom = MiniPlayerDockContentPadding
            )
        ) {
            item(key = "searchInput") {
                TextField(
                    value = state.searchQuery,
                    onValueChange = onQueryChange,
                    label = stringResource(
                        if (isOnlineTab) R.string.search_hint_online else R.string.search_hint_local
                    ),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (isOnlineTab && q.isNotEmpty()) {
                                onSearchOnline(q)
                            }
                        }
                    ),
                    leadingIcon = {
                        Icon(
                            imageVector = BusicIcons.Search,
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier
                                .padding(start = 14.dp, end = 6.dp)
                                .size(18.dp)
                        )
                    },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onQueryChange("") },
                                minWidth = 34.dp,
                                minHeight = 34.dp
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Clear,
                                    contentDescription = stringResource(R.string.common_clear),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                )
            }

            if (isOnlineTab) {
                if (!state.playback.errorMessage.isNullOrBlank()) {
                    item(key = "ncmSearchPlaybackError") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp),
                            insideMargin = PaddingValues(14.dp)
                        ) {
                            Text(
                                text = state.playback.errorMessage,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.error
                            )
                        }
                    }
                }

                when {
                    q.isEmpty() -> {
                        item(key = "ncmSearchHint") {
                            ActionEmptyCard(
                                title = stringResource(R.string.search_online_title),
                                description = stringResource(R.string.search_online_desc),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    state.isSearchingOnline && state.onlineSearchResults.isEmpty() -> {
                        item(key = "ncmSearching") {
                            BusicCircularLoadingCard(
                                message = stringResource(R.string.search_searching, q),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    !state.isSearchingOnline && state.onlineSearchError != null && state.onlineSearchResults.isEmpty() -> {
                        item(key = "ncmSearchError") {
                            ActionEmptyCard(
                                title = stringResource(R.string.search_failed),
                                description = state.onlineSearchError,
                                actionLabel = stringResource(R.string.common_retry),
                                onActionClick = { onSearchOnline(q) },
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    state.onlineSearchResults.isEmpty() -> {
                        item(key = "ncmSearchEmpty") {
                            ActionEmptyCard(
                                title = stringResource(R.string.search_no_tracks_title),
                                description = stringResource(R.string.search_no_tracks_desc, q),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    else -> {
                        item(key = "ncmSearchResultsTitle") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                SmallTitle(
                                    text = stringResource(
                                        R.string.search_online_results,
                                        state.onlineSearchResults.size
                                    )
                                )
                                if (state.isSearchingOnline) {
                                    CircularProgressIndicator(
                                        progress = null,
                                        size = 16.dp,
                                        strokeWidth = 2.dp
                                    )
                                }
                            }
                        }
                        state.onlineSearchError?.let { message ->
                            item(key = "onlineSearchPartialError") {
                                Text(message, style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.error, modifier = Modifier.padding(horizontal = 20.dp))
                            }
                        }
                        groupedTrackItems(
                            tracks = state.onlineSearchResults,
                            currentTrackId = state.playback.currentTrack?.id,
                            isPlaying = state.playback.isPlaying,
                            onTrackClick = { track -> onPlayTrack(track, state.onlineSearchResults) },
                            onTrackMore = onTrackMore,
                            keyPrefix = "online_search",
                            showOnlineSource = true
                        )
                    }
                }
            } else if (q.isEmpty()) {
                item(key = "searchHint") {
                    ActionEmptyCard(
                        title = stringResource(R.string.search_local_title),
                        description = stringResource(R.string.search_local_desc),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else if (matchedTracks.isEmpty() && matchedAlbums.isEmpty() && matchedFolders.isEmpty()) {
                item(key = "searchEmpty") {
                    ActionEmptyCard(
                        title = stringResource(R.string.search_local_empty_title),
                        description = stringResource(R.string.search_local_empty_desc, q),
                        actionLabel = stringResource(R.string.search_in_online),
                        onActionClick = { onSelectOnlineTab(true) },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                if (matchedTracks.isNotEmpty()) {
                    item(key = "searchTracksTitle") {
                        SmallTitle(text = stringResource(R.string.search_section_songs, matchedTracks.size))
                    }
                    groupedTrackItems(
                        tracks = matchedTracks,
                        currentTrackId = state.playback.currentTrack?.id,
                        isPlaying = state.playback.isPlaying,
                        onTrackClick = { track -> onPlayTrack(track, matchedTracks) },
                        onTrackMore = onTrackMore,
                        keyPrefix = "local_search"
                    )
                    item(key = "searchTracksSpacer") { Spacer(modifier = Modifier.height(12.dp)) }
                }

                if (matchedAlbums.isNotEmpty()) {
                    item(key = "searchAlbumsTitle") {
                        SmallTitle(text = stringResource(R.string.search_section_albums, matchedAlbums.size))
                    }
                    item(key = "searchAlbumsCard") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        ) {
                            matchedAlbums.forEach { album ->
                                ArrowPreference(
                                    title = localizedAlbum(album.title),
                                    summary = stringResource(
                                        R.string.album_meta_tracks_artist,
                                        localizedArtist(album.artist),
                                        formatTrackCountLabel(album.tracks.size)
                                    ),
                                    startAction = {
                                        TrackArtwork(
                                            trackUri = album.tracks.firstOrNull()?.uri,
                                            albumArtUri = album.albumArtUri,
                                            palette = album.palette,
                                            cornerRadius = 10.dp,
                                            modifier = Modifier
                                                .padding(end = 12.dp)
                                                .size(40.dp)
                                        )
                                    },
                                    onClick = { onOpenAlbum(album.id) }
                                )
                            }
                        }
                    }
                }

                if (matchedFolders.isNotEmpty()) {
                    item(key = "searchFoldersTitle") {
                        SmallTitle(text = stringResource(R.string.search_section_folders, matchedFolders.size))
                    }
                    item(key = "searchFoldersCard") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        ) {
                            matchedFolders.forEach { folder ->
                                ArrowPreference(
                                    title = folder.name,
                                    summary = stringResource(
                                        R.string.album_meta_tracks_artist,
                                        formatTrackCountLabel(folder.tracks.size),
                                        folder.path
                                    ),
                                    startAction = {
                                        SourceIconBadge(
                                            icon = BusicIcons.FolderFill,
                                            tint = QuickLocalAccent
                                        )
                                    },
                                    onClick = { onOpenFolder(folder.path) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CollectionDetailScreen(
    page: DetailPage,
    state: BusicUiState,
    onBack: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onTrackMore: (AudioTrack) -> Unit,
    onClearRecent: () -> Unit,
    onDeletePlaylist: (String) -> Unit,
    onRemoveFromPlaylist: (String, String) -> Unit,
    onRequestPermission: () -> Unit = {},
    onRescanLocal: () -> Unit = {},
    onOpenLocalFolders: () -> Unit = {}
) {
    val scrollBehavior = MiuixScrollBehavior()

    val title: String
    val subtitle: String
    val tracks: List<AudioTrack>
    var playlistId: String? = null

    when (page) {
        DetailPage.Favorites -> {
            title = stringResource(R.string.home_favorites)
            tracks = state.favoriteTracks
            subtitle = stringResource(R.string.favorite_count_subtitle, tracks.size)
        }
        DetailPage.Recent -> {
            title = stringResource(R.string.home_recent)
            tracks = state.recentTracks
            subtitle = stringResource(R.string.recent_count_subtitle, tracks.size)
        }
        DetailPage.LocalMusic -> {
            title = stringResource(R.string.home_local_music)
            tracks = state.localTracks
            subtitle = if (!state.hasAudioPermission) {
                stringResource(R.string.detail_permission_missing_summary)
            } else {
                stringResource(R.string.local_summary_tracks_folders, tracks.size, state.localFolders.size)
            }
        }
        is DetailPage.Album -> {
            val album = state.albums.firstOrNull { it.id == page.albumId }
            title = album?.let { localizedAlbum(it.title) } ?: stringResource(R.string.detail_album)
            tracks = album?.tracks.orEmpty()
            subtitle = if (album != null) {
                stringResource(
                    R.string.album_meta_tracks_artist,
                    localizedArtist(album.artist),
                    formatTrackCountLabel(tracks.size)
                )
            } else {
                formatTrackCountLabel(0)
            }
        }
        is DetailPage.Folder -> {
            val folder = state.localFolders.firstOrNull { it.path == page.folderPath }
            title = folder?.name ?: stringResource(R.string.detail_folder)
            tracks = folder?.tracks.orEmpty()
            subtitle = folder?.path ?: ""
        }
        is DetailPage.Playlist -> {
            val pl = state.playlists.firstOrNull { it.id == page.playlistId }
            playlistId = pl?.id
            title = pl?.name ?: stringResource(R.string.detail_playlist)
            tracks = if (pl != null) state.tracksForPlaylist(pl) else emptyList()
            subtitle = formatTrackCountLabel(tracks.size)
        }
        else -> {
            title = ""
            subtitle = ""
            tracks = emptyList()
        }
    }

    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = title,
                expandable = false,
                progressiveBlur = false,
                backdrop = null,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    GlassIconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Back,
                            contentDescription = stringResource(R.string.common_back),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    if (page == DetailPage.LocalMusic) {
                        GlassIconButton(
                            onClick = {
                                if (state.hasAudioPermission) onRescanLocal() else onRequestPermission()
                            },
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Icon(
                                imageVector = BusicIcons.Refresh,
                                contentDescription = stringResource(R.string.detail_scan_local),
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                    } else if (page == DetailPage.Recent && tracks.isNotEmpty()) {
                        GlassIconButton(
                            onClick = onClearRecent,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Icon(
                                imageVector = BusicIcons.Delete,
                                contentDescription = stringResource(R.string.detail_clear_history),
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                    } else if (playlistId != null) {
                        val idToDelete = playlistId
                        GlassIconButton(
                            onClick = { onDeletePlaylist(idToDelete) },
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Icon(
                                imageVector = BusicIcons.Delete,
                                contentDescription = stringResource(R.string.detail_delete_playlist),
                                tint = MiuixTheme.colorScheme.error
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = rememberExtraPaddingValues(
                base = innerPadding,
                extraTop = 8.dp,
                extraBottom = 120.dp
            )
        ) {
            if (tracks.isEmpty()) {
                item(key = "detailEmpty") {
                    if (page == DetailPage.LocalMusic && state.isScanningLocal) {
                        BusicCircularLoadingCard(
                            message = stringResource(R.string.detail_scanning_local),
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    } else {
                        ActionEmptyCard(
                            title = if (page == DetailPage.LocalMusic) {
                                stringResource(
                                    if (!state.hasAudioPermission) R.string.detail_permission_needed
                                    else R.string.detail_no_local_audio
                                )
                            } else {
                                stringResource(R.string.detail_no_tracks)
                            },
                            description = when (page) {
                                DetailPage.Favorites -> stringResource(R.string.detail_empty_favorites)
                                DetailPage.Recent -> stringResource(R.string.detail_empty_recent)
                                DetailPage.LocalMusic -> stringResource(
                                    if (!state.hasAudioPermission) R.string.detail_empty_local_permission
                                    else R.string.detail_empty_local_rescan
                                )
                                is DetailPage.Playlist -> stringResource(R.string.detail_empty_playlist)
                                else -> stringResource(R.string.detail_empty_default)
                            },
                            actionLabel = if (page == DetailPage.LocalMusic) {
                                stringResource(
                                    if (!state.hasAudioPermission) R.string.common_go_grant
                                    else R.string.detail_scan_audio
                                )
                            } else null,
                            onActionClick = if (page == DetailPage.LocalMusic) {
                                { if (!state.hasAudioPermission) onRequestPermission() else onRescanLocal() }
                            } else null,
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    }
                }
            } else {
                val activePlaylistId = playlistId
                groupedTrackItems(
                    tracks = tracks,
                    currentTrackId = state.playback.currentTrack?.id,
                    isPlaying = state.playback.isPlaying,
                    onTrackClick = { track -> onPlayTrack(track, tracks) },
                    onTrackMore = onTrackMore,
                    keyPrefix = "detail",
                    trailingAction = if (activePlaylistId != null) {
                        { track ->
                            IconButton(
                                onClick = { onRemoveFromPlaylist(activePlaylistId, track.id) },
                                minWidth = 34.dp,
                                minHeight = 34.dp
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Delete,
                                    contentDescription = stringResource(R.string.detail_remove_from_playlist),
                                    tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    } else null
                )
            }
        }
    }
}

@Composable
fun SettingsScreen(
    state: BusicUiState,
    qqMusicAccount: QqMusicAccount?,
    onBack: () -> Unit,
    onUpdatePauseOnNoisy: (Boolean) -> Unit,
    onUpdateHandleAudioFocus: (Boolean) -> Unit,
    onSelectPlayMode: (PlayMode) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onSelectSortOrder: (TrackSortOrder) -> Unit,
    onSelectNeteaseQuality: (NeteaseQuality) -> Unit,
    onOpenStemMixer: () -> Unit,
    onOpenLocalFolders: () -> Unit,
    onOpenNetease: () -> Unit,
    onOpenQqMusic: () -> Unit,
    onOpenOnlineSources: () -> Unit,
    onOpenAbout: () -> Unit
) {
    val context = LocalContext.current
    val scrollBehavior = MiuixScrollBehavior()
    val screenBackdrop = rememberLayerBackdrop(
        backgroundColor = MiuixTheme.colorScheme.surface
    )
    val playModeLabels = PlayMode.entries.map { stringResource(it.labelRes) }
    val sleepTimerLabels = SleepTimerOption.entries.map { stringResource(it.labelRes) }
    val neteaseQualityLabels = NeteaseQuality.entries.map { stringResource(it.labelRes) }
    val languageLabels = AppLanguageOption.entries.map { stringResource(it.labelRes) }
    var selectedLanguage by remember(context) {
        mutableStateOf(BusicLocaleManager.currentSelection(context))
    }
    val settingsTitle = stringResource(R.string.common_settings)

    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = settingsTitle,
                largeTitle = settingsTitle,
                expandable = true,
                progressiveBlur = false,
                backdrop = null,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    GlassIconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Back,
                            contentDescription = stringResource(R.string.common_back),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(screenBackdrop)
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = rememberExtraPaddingValues(
                base = innerPadding,
                extraTop = 8.dp,
                extraBottom = MiniPlayerDockContentPadding
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "settingsPlaybackTitle") {
                SmallTitle(text = stringResource(R.string.settings_section_playback))
            }

            item(key = "settingsPlaybackCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    SwitchPreference(
                        checked = state.settings.pauseOnNoisy,
                        onCheckedChange = onUpdatePauseOnNoisy,
                        title = stringResource(R.string.settings_pause_noisy_title),
                        summary = stringResource(R.string.settings_pause_noisy_summary)
                    )
                    SwitchPreference(
                        checked = state.settings.handleAudioFocus,
                        onCheckedChange = onUpdateHandleAudioFocus,
                        title = stringResource(R.string.settings_audio_focus_title),
                        summary = stringResource(R.string.settings_audio_focus_summary)
                    )
                    GlassDropdownPreference(
                        items = playModeLabels,
                        selectedIndex = PlayMode.entries.indexOf(state.playback.playMode).coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> onSelectPlayMode(PlayMode.entries[idx]) },
                        title = stringResource(R.string.settings_play_mode_title),
                        summary = stringResource(R.string.settings_play_mode_summary),
                        backdrop = screenBackdrop,
                        renderInRootScaffold = false
                    )
                    GlassDropdownPreference(
                        items = sleepTimerLabels,
                        selectedIndex = SleepTimerOption.entries.indexOf(state.sleepTimer.activeOption).coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> onSelectSleepTimer(SleepTimerOption.entries[idx]) },
                        title = stringResource(R.string.settings_sleep_timer_title),
                        summary = if (state.sleepTimer.isActive) {
                            stringResource(R.string.sleep_timer_remaining_short, state.sleepTimer.localizedBadgeText())
                        } else {
                            stringResource(R.string.settings_sleep_timer_summary)
                        },
                        backdrop = screenBackdrop,
                        renderInRootScaffold = false
                    )
                    GlassDropdownPreference(
                        items = neteaseQualityLabels,
                        selectedIndex = NeteaseQuality.entries.indexOf(state.settings.neteaseQuality).coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> onSelectNeteaseQuality(NeteaseQuality.entries[idx]) },
                        title = stringResource(R.string.settings_quality_title),
                        summary = stringResource(R.string.settings_quality_summary),
                        backdrop = screenBackdrop,
                        renderInRootScaffold = false
                    )
                    val stemBadge = state.stemConfig.localizedBadgeLabel()
                    ArrowPreference(
                        title = stringResource(R.string.settings_stem_title),
                        summary = if (state.stemConfig.enabled) {
                            stringResource(R.string.settings_stem_on_summary, stemBadge)
                        } else {
                            stringResource(R.string.settings_stem_off_summary)
                        },
                        endActions = {
                            Text(
                                text = if (state.stemConfig.enabled) stemBadge else stringResource(R.string.common_off),
                                style = MiuixTheme.textStyles.body2,
                                color = if (state.stemConfig.enabled) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantActions
                                }
                            )
                        },
                        onClick = onOpenStemMixer
                    )
                }
            }

            item(key = "settingsLibraryTitle") {
                SmallTitle(text = stringResource(R.string.settings_section_library))
            }

            item(key = "settingsLibraryCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.settings_scan_audio_title),
                        summary = if (!state.hasAudioPermission) {
                            stringResource(R.string.detail_permission_missing_summary)
                        } else {
                            formatTrackCountLabel(state.localTracks.size)
                        },
                        startAction = {
                            SourceIconBadge(
                                icon = BusicIcons.FolderFill,
                                tint = QuickLocalAccent
                            )
                        },
                        onClick = onOpenLocalFolders
                    )
                    ArrowPreference(
                        title = stringResource(R.string.common_netease_music),
                        summary = if (state.neteaseAccount != null) {
                            state.neteaseAccount.nickname
                        } else {
                            stringResource(R.string.settings_netease_tap_sign_in)
                        },
                        startAction = {
                            SourceIconBadge(
                                icon = BusicIcons.Music,
                                tint = NeteaseAccent
                            )
                        },
                        endActions = {
                            Text(
                                text = stringResource(
                                    if (state.neteaseAccount != null) R.string.settings_netease_signed_in
                                    else R.string.settings_netease_signed_out
                                ),
                                style = MiuixTheme.textStyles.body2,
                                color = if (state.neteaseAccount != null) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onSurfaceVariantActions
                                }
                            )
                        },
                        onClick = onOpenNetease
                    )
                    QqMusicAccountPreference(account = qqMusicAccount, onClick = onOpenQqMusic)
                    ArrowPreference(
                        title = stringResource(R.string.settings_online_sources_title),
                        summary = if (state.onlineSources.isEmpty()) {
                            stringResource(R.string.settings_online_sources_empty_summary)
                        } else {
                            stringResource(
                                R.string.online_sources_summary,
                                state.onlineSources.size,
                                state.onlineTracks.size
                            )
                        },
                        startAction = {
                            SourceIconBadge(
                                icon = BusicIcons.CloudFill,
                                tint = QuickCloudAccent
                            )
                        },
                        endActions = {
                            if (state.onlineSources.isNotEmpty()) {
                                Text(
                                    text = stringResource(
                                        R.string.online_sources_count_short,
                                        state.onlineSources.size
                                    ),
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantActions
                                )
                            }
                        },
                        onClick = onOpenOnlineSources
                    )
                }
            }

            item(key = "settingsGeneralTitle") {
                SmallTitle(text = stringResource(R.string.settings_section_general))
            }

            item(key = "settingsGeneralCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    GlassDropdownPreference(
                        items = languageLabels,
                        selectedIndex = AppLanguageOption.entries.indexOf(selectedLanguage).coerceAtLeast(0),
                        onSelectedIndexChange = { idx ->
                            val picked = AppLanguageOption.entries[idx]
                            selectedLanguage = picked
                            BusicLocaleManager.applySelection(context, picked)
                        },
                        title = stringResource(R.string.settings_language_title),
                        summary = stringResource(R.string.settings_language_summary),
                        backdrop = screenBackdrop,
                        renderInRootScaffold = false
                    )
                    ArrowPreference(
                        title = stringResource(R.string.settings_about_title),
                        onClick = onOpenAbout
                    )
                }
            }
        }
    }
}

@Composable
fun LocalFoldersScreen(
    state: BusicUiState,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onRescan: () -> Unit,
    onOpenFolder: (String) -> Unit
) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = stringResource(R.string.local_folders_title),
                expandable = false,
                progressiveBlur = false,
                backdrop = null,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    GlassIconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Back,
                            contentDescription = stringResource(R.string.common_back),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    GlassIconButton(
                        onClick = {
                            if (state.hasAudioPermission) onRescan() else onRequestPermission()
                        },
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Refresh,
                            contentDescription = stringResource(R.string.local_folders_rescan),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = rememberExtraPaddingValues(
                base = innerPadding,
                extraTop = 8.dp,
                extraBottom = 120.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!state.hasAudioPermission) {
                item(key = "permCard") {
                    ActionEmptyCard(
                        title = stringResource(R.string.detail_scan_audio),
                        description = stringResource(R.string.local_folders_grant_desc),
                        actionLabel = stringResource(R.string.common_go_grant),
                        onActionClick = onRequestPermission,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else if (state.localFolders.isEmpty()) {
                item(key = "localEmpty") {
                    ActionEmptyCard(
                        title = stringResource(
                            if (state.isScanningLocal) R.string.detail_scanning_local
                            else R.string.detail_no_local_audio
                        ),
                        description = stringResource(R.string.local_folders_empty_desc),
                        actionLabel = stringResource(R.string.detail_scan_audio),
                        onActionClick = onRescan,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                item(key = "folderTitle") {
                    SmallTitle(
                        text = stringResource(
                            R.string.local_folders_summary,
                            state.localFolders.size,
                            state.localTracks.size
                        )
                    )
                }
                item(key = "folderCard") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                    ) {
                        state.localFolders.forEach { folder ->
                            ArrowPreference(
                                title = folder.name,
                                summary = stringResource(
                                    R.string.album_meta_tracks_artist,
                                    formatTrackCountLabel(folder.tracks.size),
                                    folder.path
                                ),
                                startAction = {
                                    SourceIconBadge(
                                        icon = BusicIcons.FolderFill,
                                        tint = QuickLocalAccent
                                    )
                                },
                                onClick = { onOpenFolder(folder.path) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun OnlineSourcesScreen(
    state: BusicUiState,
    onBack: () -> Unit,
    onOpenAddDialog: () -> Unit,
    onSyncSource: (String) -> Unit,
    onSyncAll: () -> Unit,
    onRemoveSource: (String) -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onTrackMore: (AudioTrack) -> Unit
) {
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = stringResource(R.string.online_sources_title),
                expandable = false,
                progressiveBlur = false,
                backdrop = null,
                scrollBehavior = scrollBehavior,
                navigationIcon = {
                    GlassIconButton(
                        onClick = onBack,
                        modifier = Modifier.padding(start = 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Back,
                            contentDescription = stringResource(R.string.common_back),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                },
                actions = {
                    if (state.onlineSources.isNotEmpty()) {
                        GlassIconButton(
                            onClick = onSyncAll,
                            modifier = Modifier.padding(end = 6.dp)
                        ) {
                            Icon(
                                imageVector = BusicIcons.Refresh,
                                contentDescription = stringResource(R.string.online_sources_sync_all),
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                    }
                    GlassIconButton(
                        onClick = onOpenAddDialog,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Add,
                            contentDescription = stringResource(R.string.online_sources_add),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .scrollEndHaptic()
                .overScrollVertical()
                .nestedScroll(scrollBehavior.nestedScrollConnection),
            contentPadding = rememberExtraPaddingValues(
                base = innerPadding,
                extraTop = 8.dp,
                extraBottom = 120.dp
            )
        ) {
            if (state.onlineSources.isEmpty()) {
                item(key = "emptyOnline") {
                    ActionEmptyCard(
                        title = stringResource(R.string.online_sources_empty_title),
                        description = stringResource(R.string.online_sources_empty_desc),
                        actionLabel = stringResource(R.string.online_sources_add),
                        onActionClick = onOpenAddDialog,
                        modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                    )
                }
            } else {
                item(key = "sourcesHeader") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(end = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SmallTitle(
                            text = stringResource(
                                R.string.online_sources_configured,
                                state.onlineSources.size,
                                state.onlineTracks.size
                            )
                        )
                        if (state.isSyncingOnline) {
                            CircularProgressIndicator(
                                progress = null,
                                size = 16.dp,
                                strokeWidth = 2.dp
                            )
                        }
                    }
                }
                item(key = "sourcesList") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp)
                    ) {
                        state.onlineSources.forEach { src ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                SourceIconBadge(
                                    icon = BusicIcons.CloudFill,
                                    tint = QuickCloudAccent
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = src.name,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = FontWeight.SemiBold,
                                        color = MiuixTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    val showErr = !state.isSyncingOnline && src.lastError != null
                                    Text(
                                        text = if (showErr) {
                                            stringResource(R.string.online_source_sync_failed, src.lastError.orEmpty())
                                        } else {
                                            stringResource(
                                                R.string.online_source_item_summary,
                                                stringResource(src.kind.labelRes),
                                                formatTrackCountLabel(src.trackCount)
                                            )
                                        },
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = if (showErr) {
                                            MiuixTheme.colorScheme.error
                                        } else {
                                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { onSyncSource(src.id) },
                                    minWidth = 34.dp,
                                    minHeight = 34.dp
                                ) {
                                    Icon(
                                        imageVector = BusicIcons.Refresh,
                                        contentDescription = stringResource(R.string.common_sync),
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onRemoveSource(src.id) },
                                    minWidth = 34.dp,
                                    minHeight = 34.dp
                                ) {
                                    Icon(
                                        imageVector = BusicIcons.Delete,
                                        contentDescription = stringResource(R.string.common_delete),
                                        tint = MiuixTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (state.onlineTracks.isNotEmpty()) {
                item(key = "onlineTracksTitle") {
                    SmallTitle(text = stringResource(R.string.online_tracks_section, state.onlineTracks.size))
                }
                groupedTrackItems(
                    tracks = state.onlineTracks,
                    currentTrackId = state.playback.currentTrack?.id,
                    isPlaying = state.playback.isPlaying,
                    onTrackClick = { track -> onPlayTrack(track, state.onlineTracks) },
                    onTrackMore = onTrackMore,
                    keyPrefix = "online"
                )
            }
        }
    }
}

@Composable
fun SleepTimerBottomSheet(
    show: Boolean,
    backdrop: LayerBackdrop,
    activeOption: SleepTimerOption,
    badgeText: String,
    onSelect: (SleepTimerOption) -> Unit,
    onDismiss: () -> Unit
) {
    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        title = if (badgeText.isNotEmpty()) {
            stringResource(R.string.sleep_timer_title_remaining, badgeText)
        } else {
            stringResource(R.string.sleep_timer_title)
        },
        onDismissRequest = onDismiss
    ) { sheetPadding ->
        Column(modifier = Modifier.padding(sheetPadding)) {
            Card(modifier = Modifier.fillMaxWidth()) {
                SleepTimerOption.entries.forEach { option ->
                    RadioButtonPreference(
                        title = stringResource(option.labelRes),
                        selected = option == activeOption,
                        onClick = { onSelect(option) }
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun TrackActionBottomSheet(
    track: AudioTrack?,
    backdrop: LayerBackdrop,
    isFavorite: Boolean,
    onDismiss: () -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onOpenAlbum: (AudioTrack) -> Unit
) {
    GlassBottomSheet(
        show = track != null,
        backdrop = backdrop,
        title = track?.title ?: "",
        onDismissRequest = onDismiss
    ) { sheetPadding ->
        if (track != null) {
            val localizedAlbumName = localizedAlbum(track.album)
            Column(modifier = Modifier.padding(sheetPadding)) {
                Text(
                    text = "${localizedArtist(track.artist)} · $localizedAlbumName · ${track.localizedFormatBadge()}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = stringResource(R.string.track_action_play_next),
                        startAction = {
                            Icon(
                                imageVector = BusicIcons.Play,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(20.dp)
                            )
                        },
                        onClick = { onPlayNext(track) }
                    )
                    ArrowPreference(
                        title = stringResource(
                            if (isFavorite) R.string.track_action_remove_favorite
                            else R.string.track_action_add_favorite
                        ),
                        startAction = {
                            Icon(
                                imageVector = if (isFavorite) {
                                    BusicIcons.FavoritesFill
                                } else {
                                    BusicIcons.Favorites
                                },
                                contentDescription = null,
                                tint = if (isFavorite) QuickFavoritesAccent else MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(20.dp)
                            )
                        },
                        onClick = {
                            onToggleFavorite(track)
                            onDismiss()
                        }
                    )
                    ArrowPreference(
                        title = stringResource(if (track.source == cn.bin.busic.model.TrackSource.QQ_MUSIC)
                            R.string.qq_music_add_to_playlist else R.string.track_action_add_playlist),
                        startAction = {
                            Icon(
                                imageVector = BusicIcons.Playlist,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(20.dp)
                            )
                        },
                        onClick = { onAddToPlaylist(track) }
                    )
                    if (track.source != cn.bin.busic.model.TrackSource.QQ_MUSIC) ArrowPreference(
                        title = stringResource(R.string.track_action_view_album),
                        summary = localizedAlbumName,
                        startAction = {
                            Icon(
                                imageVector = BusicIcons.Album,
                                contentDescription = null,
                                tint = MiuixTheme.colorScheme.onSurface,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(20.dp)
                            )
                        },
                        onClick = {
                            onDismiss()
                            onOpenAlbum(track)
                        }
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun CreatePlaylistDialog(
    show: Boolean,
    backdrop: LayerBackdrop,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember(show) { mutableStateOf("") }
    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = stringResource(R.string.dialog_new_playlist_title),
        onDismissRequest = onDismiss
    ) {
        TextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.dialog_new_playlist_hint),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassDialogButton(
                onClick = onDismiss,
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium
                )
            }
            GlassDialogButton(
                onClick = {
                    if (name.isNotBlank()) onConfirm(name)
                },
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.common_create),
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

@Composable
fun AddToPlaylistDialog(
    track: AudioTrack?,
    backdrop: LayerBackdrop,
    playlists: List<UserPlaylist>,
    onDismiss: () -> Unit,
    onPickPlaylist: (String, String) -> Unit,
    onCreateAndAdd: (String, String) -> Unit
) {
    var newName by remember(track?.id) { mutableStateOf("") }
    GlassDialog(
        show = track != null,
        backdrop = backdrop,
        title = stringResource(R.string.dialog_add_to_playlist_title),
        onDismissRequest = onDismiss
    ) {
        if (track != null) {
            if (playlists.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    playlists.forEach { pl ->
                        ArrowPreference(
                            title = pl.name,
                            summary = formatTrackCountLabel(pl.trackIds.size),
                            onClick = { onPickPlaylist(pl.id, track.id) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            TextField(
                value = newName,
                onValueChange = { newName = it },
                label = stringResource(R.string.dialog_add_to_playlist_new_hint),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassDialogButton(
                    onClick = onDismiss,
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.common_cancel),
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium
                    )
                }
                GlassDialogButton(
                    onClick = {
                        if (newName.isNotBlank()) onCreateAndAdd(newName, track.id)
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.dialog_create_and_add),
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

@Composable
fun AddOnlineSourceDialog(
    show: Boolean,
    backdrop: LayerBackdrop,
    onDismiss: () -> Unit,
    onConfirm: (name: String, url: String, kind: OnlineSourceKind) -> Unit
) {
    var name by remember(show) { mutableStateOf("") }
    var url by remember(show) { mutableStateOf("") }
    var kindIndex by remember(show) { mutableIntStateOf(0) }
    val kinds = OnlineSourceKind.entries

    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = stringResource(R.string.dialog_add_online_title),
        summary = stringResource(R.string.dialog_add_online_summary),
        onDismissRequest = onDismiss
    ) {
        TabRowWithContour(
            tabs = kinds.map { stringResource(it.labelRes) },
            selectedTabIndex = kindIndex,
            onTabSelected = { kindIndex = it }
        )
        Spacer(modifier = Modifier.height(12.dp))
        TextField(
            value = name,
            onValueChange = { name = it },
            label = stringResource(R.string.dialog_add_online_name_hint),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))
        TextField(
            value = url,
            onValueChange = { url = it },
            label = stringResource(R.string.dialog_add_online_url_hint),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            GlassDialogButton(
                onClick = onDismiss,
                role = GlassDialogButtonRole.Normal,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.common_cancel),
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium
                )
            }
            GlassDialogButton(
                onClick = {
                    if (url.isNotBlank()) onConfirm(name, url, kinds[kindIndex])
                },
                role = GlassDialogButtonRole.Primary,
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.dialog_add_and_sync),
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
