package cn.bin.busic.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.bin.busic.BusicUiState
import cn.bin.busic.DetailPage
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
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.theme.NeteaseAccent
import cn.bin.busic.ui.theme.QuickCloudAccent
import cn.bin.busic.ui.theme.QuickFavoritesAccent
import cn.bin.busic.ui.theme.QuickLocalAccent
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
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
    onSelectNeteaseTab: (Boolean) -> Unit,
    onSearchNetease: (String) -> Unit,
    onOpenNeteaseLogin: () -> Unit,
    onClose: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onOpenAlbum: (String) -> Unit,
    onOpenFolder: (String) -> Unit,
    onTrackMore: (AudioTrack) -> Unit
) {
    BackHandler(onBack = onClose)
    val q = state.searchQuery.trim()
    val isNeteaseTab = state.isNeteaseSearchTab
    val searchTabs = remember { listOf("本地", "网易云") }

    LaunchedEffect(q, isNeteaseTab) {
        if (isNeteaseTab) {
            if (q.isEmpty()) {
                onSearchNetease("")
            } else {
                delay(380L)
                onSearchNetease(q)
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
                title = "搜索",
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
                            contentDescription = "返回",
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                },
                bottomContent = {
                    TabRowWithContour(
                        tabs = searchTabs,
                        selectedTabIndex = if (isNeteaseTab) 1 else 0,
                        onTabSelected = { idx -> onSelectNeteaseTab(idx == 1) },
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
                extraBottom = 32.dp
            )
        ) {
            item(key = "searchInput") {
                TextField(
                    value = state.searchQuery,
                    onValueChange = onQueryChange,
                    label = if (isNeteaseTab) "搜索网易云歌曲、歌手或专辑" else "搜索歌曲、歌手、专辑或文件夹",
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(
                        onSearch = {
                            if (isNeteaseTab && q.isNotEmpty()) {
                                onSearchNetease(q)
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
                                    contentDescription = "清除",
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

            if (isNeteaseTab) {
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
                                title = "网易云搜索",
                                description = "输入歌名、歌手或专辑即可在线搜索与播放。",
                                actionLabel = if (state.neteaseAccount == null) "登录网易云" else null,
                                onActionClick = onOpenNeteaseLogin,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    state.isSearchingNetease && state.neteaseSearchResults.isEmpty() -> {
                        item(key = "ncmSearching") {
                            BusicCircularLoadingCard(
                                message = "正在检索「$q」…",
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    !state.isSearchingNetease && state.neteaseSearchError != null && state.neteaseSearchResults.isEmpty() -> {
                        item(key = "ncmSearchError") {
                            ActionEmptyCard(
                                title = "搜索失败",
                                description = state.neteaseSearchError,
                                actionLabel = "重试",
                                onActionClick = { onSearchNetease(q) },
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }

                    state.neteaseSearchResults.isEmpty() -> {
                        item(key = "ncmSearchEmpty") {
                            ActionEmptyCard(
                                title = "未找到相关曲目",
                                description = "未找到与「$q」匹配的歌曲。",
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
                                SmallTitle(text = "网易云曲目 (${state.neteaseSearchResults.size})")
                                if (state.isSearchingNetease) {
                                    CircularProgressIndicator(
                                        progress = null,
                                        size = 16.dp,
                                        strokeWidth = 2.dp
                                    )
                                }
                            }
                        }
                        groupedTrackItems(
                            tracks = state.neteaseSearchResults,
                            currentTrackId = state.playback.currentTrack?.id,
                            isPlaying = state.playback.isPlaying,
                            onTrackClick = { track -> onPlayTrack(track, state.neteaseSearchResults) },
                            onTrackMore = onTrackMore,
                            keyPrefix = "ncm_search"
                        )
                    }
                }
            } else if (q.isEmpty()) {
                item(key = "searchHint") {
                    ActionEmptyCard(
                        title = "搜索本地音乐",
                        description = "输入歌曲、歌手或专辑名进行查找。",
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else if (matchedTracks.isEmpty() && matchedAlbums.isEmpty() && matchedFolders.isEmpty()) {
                item(key = "searchEmpty") {
                    ActionEmptyCard(
                        title = "未找到匹配内容",
                        description = "本地未找到与「$q」相关的歌曲。",
                        actionLabel = "在网易云中搜索",
                        onActionClick = { onSelectNeteaseTab(true) },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                if (matchedTracks.isNotEmpty()) {
                    item(key = "searchTracksTitle") { SmallTitle(text = "歌曲 (${matchedTracks.size})") }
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
                    item(key = "searchAlbumsTitle") { SmallTitle(text = "专辑 (${matchedAlbums.size})") }
                    item(key = "searchAlbumsCard") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        ) {
                            matchedAlbums.forEach { album ->
                                ArrowPreference(
                                    title = album.title,
                                    summary = "${album.artist} · ${album.tracks.size} 首",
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
                    item(key = "searchFoldersTitle") { SmallTitle(text = "本地目录 (${matchedFolders.size})") }
                    item(key = "searchFoldersCard") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        ) {
                            matchedFolders.forEach { folder ->
                                ArrowPreference(
                                    title = folder.name,
                                    summary = "${folder.tracks.size} 首 · ${folder.path}",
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
    BackHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()

    val title: String
    val subtitle: String
    val tracks: List<AudioTrack>
    var playlistId: String? = null

    when (page) {
        DetailPage.Favorites -> {
            title = "我喜欢"
            tracks = state.favoriteTracks
            subtitle = "${tracks.size} 首收藏曲目"
        }
        DetailPage.Recent -> {
            title = "最近播放"
            tracks = state.recentTracks
            subtitle = "${tracks.size} 条播放记录"
        }
        DetailPage.LocalMusic -> {
            title = "本地音乐"
            tracks = state.localTracks
            subtitle = if (!state.hasAudioPermission) {
                "未授予本地文件访问权限"
            } else {
                "${tracks.size} 首本地音频 · ${state.localFolders.size} 个目录"
            }
        }
        is DetailPage.Album -> {
            val album = state.albums.firstOrNull { it.id == page.albumId }
            title = album?.title ?: "专辑"
            tracks = album?.tracks.orEmpty()
            subtitle = if (album != null) "${album.artist} · ${tracks.size} 首" else "0 首"
        }
        is DetailPage.Folder -> {
            val folder = state.localFolders.firstOrNull { it.path == page.folderPath }
            title = folder?.name ?: "本地目录"
            tracks = folder?.tracks.orEmpty()
            subtitle = folder?.path ?: ""
        }
        is DetailPage.Playlist -> {
            val pl = state.playlists.firstOrNull { it.id == page.playlistId }
            playlistId = pl?.id
            title = pl?.name ?: "歌单"
            tracks = if (pl != null) state.tracksForPlaylist(pl) else emptyList()
            subtitle = "${tracks.size} 首曲目"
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
                            contentDescription = "返回",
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
                                contentDescription = "扫描本地音频",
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
                                contentDescription = "清空记录",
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
                                contentDescription = "删除歌单",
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
                            message = "正在扫描本地音频…",
                            modifier = Modifier.padding(horizontal = 12.dp)
                        )
                    } else {
                        ActionEmptyCard(
                            title = if (page == DetailPage.LocalMusic) {
                                if (!state.hasAudioPermission) "需要文件访问权限" else "暂无本地音频"
                            } else {
                                "暂无曲目"
                            },
                            description = when (page) {
                                DetailPage.Favorites -> "点击播放页或曲目菜单中的红心即可收藏歌曲。"
                                DetailPage.Recent -> "播放过的曲目会自动记录在这里。"
                                DetailPage.LocalMusic -> if (!state.hasAudioPermission) {
                                    "授予所有文件访问权限后，将自动扫描本地 FLAC、DSD、WAV、APE、MP3 等音频文件。"
                                } else {
                                    "将音频文件存入本地存储后，点击重新扫描即可入库。"
                                }
                                is DetailPage.Playlist -> "在任意歌曲的更多菜单中选择「添加到歌单」即可加入。"
                                else -> "该分组下暂无可播放音频。"
                            },
                            actionLabel = if (page == DetailPage.LocalMusic) {
                                if (!state.hasAudioPermission) "前往授权" else "扫描音频"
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
                                    contentDescription = "移出歌单",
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
    onBack: () -> Unit,
    onUpdatePauseOnNoisy: (Boolean) -> Unit,
    onUpdateHandleAudioFocus: (Boolean) -> Unit,
    onSelectPlayMode: (PlayMode) -> Unit,
    onSelectSleepTimer: (SleepTimerOption) -> Unit,
    onSelectSortOrder: (TrackSortOrder) -> Unit,
    onSelectNeteaseQuality: (NeteaseQuality) -> Unit,
    onOpenStemMixer: () -> Unit,
    onClearRecent: () -> Unit,
    onOpenLocalFolders: () -> Unit,
    onOpenNetease: () -> Unit,
    onOpenOnlineSources: () -> Unit,
    onOpenOnboarding: () -> Unit = {}
) {
    BackHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()
    val screenBackdrop = rememberLayerBackdrop(
        backgroundColor = MiuixTheme.colorScheme.surface
    )
    val playModeLabels = remember { PlayMode.entries.map { it.label } }
    val sleepTimerLabels = remember { SleepTimerOption.entries.map { it.label } }
    val sortOrderLabels = remember { TrackSortOrder.entries.map { it.label } }
    val neteaseQualityLabels = remember { NeteaseQuality.entries.map { it.label } }

    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = "设置",
                largeTitle = "设置",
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
                            contentDescription = "返回",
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
                extraBottom = 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "settingsPlaybackTitle") {
                SmallTitle(text = "播放设置")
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
                        title = "断开音频设备时自动暂停",
                        summary = "拔出有线耳机或断开蓝牙后停止播放"
                    )
                    SwitchPreference(
                        checked = state.settings.handleAudioFocus,
                        onCheckedChange = onUpdateHandleAudioFocus,
                        title = "遵循系统音频焦点",
                        summary = "其他应用播放声音时自动暂停或压低音量"
                    )
                    GlassDropdownPreference(
                        items = playModeLabels,
                        selectedIndex = PlayMode.entries.indexOf(state.playback.playMode).coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> onSelectPlayMode(PlayMode.entries[idx]) },
                        title = "播放模式",
                        summary = "控制队列播放顺序与循环方式",
                        backdrop = screenBackdrop,
                        renderInRootScaffold = false
                    )
                    GlassDropdownPreference(
                        items = sleepTimerLabels,
                        selectedIndex = SleepTimerOption.entries.indexOf(state.sleepTimer.activeOption).coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> onSelectSleepTimer(SleepTimerOption.entries[idx]) },
                        title = "定时关闭",
                        summary = if (state.sleepTimer.isActive) {
                            "剩余 ${state.sleepTimer.badgeText}"
                        } else {
                            "到达设定时间后自动停止播放"
                        },
                        backdrop = screenBackdrop,
                        renderInRootScaffold = false
                    )
                    GlassDropdownPreference(
                        items = neteaseQualityLabels,
                        selectedIndex = NeteaseQuality.entries.indexOf(state.settings.neteaseQuality).coerceAtLeast(0),
                        onSelectedIndexChange = { idx -> onSelectNeteaseQuality(NeteaseQuality.entries[idx]) },
                        title = "在线播放音质",
                        summary = "调整网易云在线播放音质",
                        backdrop = screenBackdrop,
                        renderInRootScaffold = false
                    )
                    ArrowPreference(
                        title = "人声分轨",
                        summary = if (state.stemConfig.enabled) {
                            "已开启 · ${state.stemConfig.badgeLabel}"
                        } else {
                            "实时调节人声与伴奏比例"
                        },
                        endActions = {
                            Text(
                                text = if (state.stemConfig.enabled) state.stemConfig.badgeLabel else "已关闭",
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
                SmallTitle(text = "音乐与音源")
            }

            item(key = "settingsLibraryCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = "扫描音频",
                        summary = if (!state.hasAudioPermission) {
                            "未授予文件访问权限"
                        } else {
                            "${state.localTracks.size} 首"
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
                        title = "网易云音乐",
                        summary = if (state.neteaseAccount != null) {
                            state.neteaseAccount.nickname
                        } else {
                            "点击登录"
                        },
                        startAction = {
                            SourceIconBadge(
                                icon = BusicIcons.Music,
                                tint = NeteaseAccent
                            )
                        },
                        endActions = {
                            Text(
                                text = if (state.neteaseAccount != null) "已登录" else "未登录",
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
                    ArrowPreference(
                        title = "在线音源管理",
                        summary = if (state.onlineSources.isEmpty()) {
                            "支持音频直链、M3U 与 JSON 曲单"
                        } else {
                            "${state.onlineSources.size} 个音源 · ${state.onlineTracks.size} 首在线曲目"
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
                                    text = "${state.onlineSources.size} 个",
                                    style = MiuixTheme.textStyles.body2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantActions
                                )
                            }
                        },
                        onClick = onOpenOnlineSources
                    )
                }
            }

            item(key = "settingsHistoryTitle") {
                SmallTitle(text = "播放记录")
            }

            item(key = "settingsHistoryCard") {
                val hasRecent = state.recentTracks.isNotEmpty()
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = "清空最近播放记录",
                        titleColor = if (hasRecent) {
                            BasicComponentDefaults.titleColor(color = MiuixTheme.colorScheme.error)
                        } else {
                            BasicComponentDefaults.titleColor()
                        },
                        summary = if (hasRecent) {
                            "清除全部 ${state.recentTracks.size} 条播放历史"
                        } else {
                            "暂无最近播放记录"
                        },
                        enabled = hasRecent,
                        startAction = {
                            Icon(
                                imageVector = BusicIcons.Delete,
                                contentDescription = null,
                                tint = if (hasRecent) {
                                    MiuixTheme.colorScheme.error
                                } else {
                                    MiuixTheme.colorScheme.disabledOnSecondaryVariant
                                },
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(20.dp)
                            )
                        },
                        onClick = onClearRecent
                    )
                }
            }

            item(key = "settingsGuideTitle") {
                SmallTitle(text = "使用引导")
            }

            item(key = "settingsGuideCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = "重新查看首次引导",
                        summary = "重新配置系统权限与播放页自定义样式",
                        onClick = onOpenOnboarding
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
    BackHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = "本地目录",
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
                            contentDescription = "返回",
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
                            contentDescription = "重新扫描",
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
                        title = "扫描音频",
                        description = "授予所有文件访问权限后，将自动扫描本地 FLAC、DSD、WAV、APE、MP3、AAC 等音频文件。",
                        actionLabel = "前往授权",
                        onActionClick = onRequestPermission,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else if (state.localFolders.isEmpty()) {
                item(key = "localEmpty") {
                    ActionEmptyCard(
                        title = if (state.isScanningLocal) "正在扫描音频…" else "未检测到本地音频",
                        description = "将音乐文件存入本地存储后，点击扫描音频即可入库。",
                        actionLabel = "扫描音频",
                        onActionClick = onRescan,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                item(key = "folderTitle") {
                    SmallTitle(text = "共 ${state.localFolders.size} 个目录 · ${state.localTracks.size} 首音频")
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
                                summary = "${folder.tracks.size} 首 · ${folder.path}",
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
    BackHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()
    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = "在线音源",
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
                            contentDescription = "返回",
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
                                contentDescription = "全部同步",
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
                            contentDescription = "添加在线音源",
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
                        title = "添加在线音频或歌单",
                        description = "支持直接输入 HTTP/HTTPS 音频直链（FLAC / MP3 / M4A / OGG）、M3U/M3U8 歌单链接或 JSON 曲单地址。",
                        actionLabel = "添加在线音源",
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
                            text = "已配置 ${state.onlineSources.size} 个音源 · ${state.onlineTracks.size} 首在线曲目"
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
                                            "同步失败：${src.lastError}"
                                        } else {
                                            "${src.kind.label} · ${src.trackCount} 首"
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
                                        contentDescription = "同步",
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
                                        contentDescription = "删除",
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
                item(key = "onlineTracksTitle") { SmallTitle(text = "在线曲目 (${state.onlineTracks.size})") }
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
        title = if (badgeText.isNotEmpty()) "定时关闭 · 剩余 $badgeText" else "定时关闭",
        onDismissRequest = onDismiss
    ) { sheetPadding ->
        Column(modifier = Modifier.padding(sheetPadding)) {
            Card(modifier = Modifier.fillMaxWidth()) {
                SleepTimerOption.entries.forEach { option ->
                    RadioButtonPreference(
                        title = option.label,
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
            Column(modifier = Modifier.padding(sheetPadding)) {
                Text(
                    text = "${track.artist} · ${track.album} · ${track.formatBadge}",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                Card(modifier = Modifier.fillMaxWidth()) {
                    ArrowPreference(
                        title = "下一首播放",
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
                        title = if (isFavorite) "取消收藏" else "添加到我喜欢",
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
                        title = "添加到歌单",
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
                    ArrowPreference(
                        title = "查看所属专辑",
                        summary = track.album,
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
        title = "新建歌单",
        onDismissRequest = onDismiss
    ) {
        TextField(
            value = name,
            onValueChange = { name = it },
            label = "输入歌单名称",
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
                    text = "取消",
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
                    text = "创建",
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
        title = "添加到歌单",
        onDismissRequest = onDismiss
    ) {
        if (track != null) {
            if (playlists.isNotEmpty()) {
                Card(modifier = Modifier.fillMaxWidth()) {
                    playlists.forEach { pl ->
                        ArrowPreference(
                            title = pl.name,
                            summary = "${pl.trackIds.size} 首",
                            onClick = { onPickPlaylist(pl.id, track.id) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(12.dp))
            }
            TextField(
                value = newName,
                onValueChange = { newName = it },
                label = "或输入新歌单名直接加入",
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
                        text = "取消",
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
                        text = "新建并加入",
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
        title = "添加在线音源",
        summary = "支持音频直链、M3U/M3U8 歌单或 JSON 曲单",
        onDismissRequest = onDismiss
    ) {
        TabRowWithContour(
            tabs = kinds.map { it.label },
            selectedTabIndex = kindIndex,
            onTabSelected = { kindIndex = it }
        )
        Spacer(modifier = Modifier.height(12.dp))
        TextField(
            value = name,
            onValueChange = { name = it },
            label = "音源名称（如：私人歌单）",
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))
        TextField(
            value = url,
            onValueChange = { url = it },
            label = "http(s):// 音频或歌单地址",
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
                    text = "取消",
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
                    text = "添加并同步",
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}
