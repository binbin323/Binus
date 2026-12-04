package cn.bin.busic.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.core.app.ActivityCompat
import cn.bin.busic.BusicUiState
import cn.bin.busic.BusicViewModel
import cn.bin.busic.DetailPage
import cn.bin.busic.R
import cn.bin.busic.data.qqmusic.QqMusicAccount
import cn.bin.busic.data.qqmusic.QqMusicLibraryState
import cn.bin.busic.data.qqmusic.QqMusicUiState
import cn.bin.busic.i18n.formatTrackCountLabel
import cn.bin.busic.i18n.localizedArtist
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.BusicBottomTab
import cn.bin.busic.model.NeteaseAccount
import cn.bin.busic.model.NeteaseAlbumMeta
import cn.bin.busic.model.NeteasePlaylistMeta
import cn.bin.busic.model.UserPlaylist
import cn.bin.busic.model.paletteForSeed
import cn.bin.busic.ui.components.ActionEmptyCard
import cn.bin.busic.ui.components.AlbumShelfTile
import cn.bin.busic.ui.components.BusicCircularLoadingCard
import cn.bin.busic.ui.components.BusicSplashOverlay
import cn.bin.busic.ui.components.BusicSplitBottomDock
import cn.bin.busic.ui.components.MediaShelfTile
import cn.bin.busic.ui.components.MiniPlayerDockVerticalPadding
import cn.bin.busic.ui.components.QuickEntryTile
import cn.bin.busic.ui.components.SourceIconBadge
import cn.bin.busic.ui.components.TrackArtwork
import cn.bin.busic.ui.components.TrackListRow
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.motion.BusicMotion
import cn.bin.busic.ui.theme.BusicTheme
import cn.bin.busic.ui.theme.NeteaseAccent
import cn.bin.busic.ui.theme.QuickCloudAccent
import cn.bin.busic.ui.theme.QuickFavoritesAccent
import cn.bin.busic.ui.theme.QuickLocalAccent
import cn.bin.busic.ui.theme.QuickRecentAccent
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
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollHorizontal
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

private enum class PlayerSurfaceState {
    MINI_DOCK,
    FULL_SCREEN
}

private data object SearchOverlay

private data class OverlayDestination(val route: Any?, val depth: Int)

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun BusicAppRoot(viewModel: BusicViewModel) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val qqMusic by viewModel.qqMusicLogin.state.collectAsStateWithLifecycle()
    val qqLibrary by viewModel.qqMusicLibrary.state.collectAsStateWithLifecycle()
    var showQqCreatePlaylist by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(qqLibrary.error) {
        if (qqLibrary.error == R.string.qq_music_library_write_failed &&
            state.activeDetailPage != DetailPage.QqMusic && qqLibrary.addingTrack == null
        ) Toast.makeText(context, R.string.qq_music_library_write_failed, Toast.LENGTH_SHORT).show()
    }

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshAudioPermissionAndScan()
                viewModel.qqMusicLogin.checkOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var triedAudioPermission by rememberSaveable { mutableStateOf(false) }
    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        triedAudioPermission = true
        viewModel.refreshAudioPermissionAndScan()
    }
    val requestAudioPermission: () -> Unit = {
        val activity = context as? Activity
        val permission = Manifest.permission.READ_MEDIA_AUDIO
        val canRetry = activity?.let { ActivityCompat.shouldShowRequestPermissionRationale(it, permission) } != false
        if (triedAudioPermission && !canRetry) {
            openAppPermissionSettings(context)
        } else {
            audioPermissionLauncher.launch(permission)
        }
    }

    BusicTheme {
        val playerSheetVisible = state.isNowPlayingOpen && state.playback.currentTrack != null
        val bgScaleState = animateFloatAsState(
            targetValue = if (playerSheetVisible) 0.92f else 1f,
            animationSpec = BusicMotion.sheetFloatSpring(),
            label = "bgDepthScale"
        )
        val bgCornerState = animateDpAsState(
            targetValue = if (playerSheetVisible) 28.dp else 0.dp,
            animationSpec = BusicMotion.bouncySpring(dampingRatio = 1f, stiffness = 380f),
            label = "bgDepthCorner"
        )
        val dimAlphaState = animateFloatAsState(
            targetValue = if (playerSheetVisible) 0.24f else 0f,
            animationSpec = tween(260),
            label = "bgDim"
        )
        val playerExpandProgressState = animateFloatAsState(
            targetValue = if (playerSheetVisible) 1f else 0f,
            animationSpec = BusicMotion.snappySpring(dampingRatio = 1f, stiffness = 360f),
            label = "playerExpandProgress"
        )
        val expandProgressProvider = remember(playerExpandProgressState) {
            { playerExpandProgressState.value }
        }

        val overlayRoute = if (state.isSearchOpen) SearchOverlay else state.activeDetailPage
        val overlayDestination = OverlayDestination(
            route = overlayRoute,
            depth = state.detailBackStack.size + if (state.isSearchOpen) 1 else 0
        )
        BackHandler(enabled = overlayRoute != null && !playerSheetVisible && !state.isOnboardingVisible) {
            if (state.isSearchOpen) viewModel.closeSearch() else viewModel.closeDetail()
        }
        val mainParallaxState = animateFloatAsState(
            targetValue = if (overlayRoute != null) 1f else 0f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 560f),
            label = "mainParallax"
        )
        val playerSurfaceState = if (playerSheetVisible) {
            PlayerSurfaceState.FULL_SCREEN
        } else {
            PlayerSurfaceState.MINI_DOCK
        }

        val dockBackdrop = rememberLayerBackdrop(
            backgroundColor = MiuixTheme.colorScheme.surface
        )
        val modalBackdrop = rememberLayerBackdrop(
            backgroundColor = MiuixTheme.colorScheme.surface
        )
        val anyModalOpen = state.isSleepTimerSheetOpen ||
            state.actionSheetTrack != null ||
            state.isCreatePlaylistDialogOpen ||
            state.addToPlaylistTrack != null ||
            state.isAddOnlineSourceDialogOpen ||
            state.isNeteaseLoginDialogOpen ||
            qqMusic.isOpen ||
            qqLibrary.addingTrack != null || showQqCreatePlaylist ||
            state.isQueueSheetOpen ||
            state.isLyricsSettingsSheetOpen ||
            state.isLyricsMatchSheetOpen ||
            state.isStemMixerSheetOpen
        var modalBackdropGrace by remember { mutableStateOf(false) }
        LaunchedEffect(anyModalOpen) {
            if (anyModalOpen) {
                modalBackdropGrace = true
            } else {
                delay(500)
                modalBackdropGrace = false
            }
        }
        val captureModalBackdrop = anyModalOpen || modalBackdropGrace

        // Root Scaffold hosts MiuixPopupHost above Layer 1 & Layer 2 so GlassBottomSheet / GlassDialog render cleanly everywhere
        var showSplash by remember { mutableStateOf(!viewModel.hasPlayedSplash) }
        // Defer live AGSL glass shaders & offscreen LayerBackdrop capture until AFTER splash dissolves
        // so zero shader compilation or 1080x2340 RenderTarget allocation competes with the splash fade-out!
        var glassReady by remember { mutableStateOf(viewModel.hasPlayedSplash) }
        LaunchedEffect(showSplash) {
            if (!showSplash && !glassReady) {
                withFrameNanos { }
                glassReady = true
            }
        }
        Box(modifier = Modifier.fillMaxSize()) {
            Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Black,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { _ ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(
                        if (captureModalBackdrop) {
                            Modifier.layerBackdrop(modalBackdrop)
                        } else {
                            Modifier
                        }
                    )
            ) {
                SharedTransitionLayout(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black)
                ) {
                    // Layer 1: Background Content with iOS Depth Scale-Back (all animated reads deferred to GPU draw/layer phase)
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val s = bgScaleState.value
                                scaleX = s
                                scaleY = s
                                val cornerDp = bgCornerState.value.coerceAtLeast(0.dp)
                                if (cornerDp > 0.1.dp) {
                                    shape = RoundedCornerShape(cornerDp)
                                    clip = true
                                } else {
                                    clip = false
                                }
                            }
                            .drawWithContent {
                                drawContent()
                                val alpha = dimAlphaState.value
                                if (alpha > 0.001f) {
                                    drawRect(Color.Black.copy(alpha = alpha))
                                }
                            }
                            .then(if (glassReady) Modifier.layerBackdrop(dockBackdrop) else Modifier)
                    ) {
                        // Base Layer: Persistent MainTabsContainer (never disposed on sub-page push/pop -> 0ms Back!)
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    val p = mainParallaxState.value
                                    translationX = -size.width * 0.22f * p
                                }
                                .drawWithContent {
                                    val p = mainParallaxState.value
                                    if (p < 0.999f) {
                                        drawContent()
                                        if (p > 0.001f) {
                                            drawRect(Color.Black.copy(alpha = 0.14f * p))
                                        }
                                    }
                                }
                        ) {
                            MainTabsContainer(
                                state = state,
                                qqMusicAccount = qqMusic.account,
                                viewModel = viewModel,
                                isSplashVisible = showSplash,
                                pauseBackgroundAnimations = playerSheetVisible || overlayRoute != null || showSplash,
                                onRequestPermission = requestAudioPermission
                            )
                        }

                        // Overlay Layer: Hardware-only horizontal slide for Sub-Screens & Search (zero alpha offscreen layer)
                        AnimatedContent(
                            targetState = overlayDestination,
                            contentKey = { it.route },
                            label = "rootOverlayNavigation",
                            transitionSpec = {
                                val returning = targetState.depth < initialState.depth
                                val motion = BusicMotion.pageOffsetSpring()
                                val enter = if (targetState.route == null) EnterTransition.None else {
                                    slideInHorizontally(motion) { width -> if (returning) -width / 4 else width }
                                }
                                val exit = if (initialState.route == null) ExitTransition.None else {
                                    slideOutHorizontally(motion) { width -> if (returning) width else -width / 4 }
                                }
                                (enter togetherWith exit).apply {
                                    targetContentZIndex = targetState.depth.toFloat()
                                } using null
                            },
                            modifier = Modifier.fillMaxSize()
                        ) { destination ->
                            val targetRoute = destination.route
                            if (targetRoute != null) {
                                val blockerSource = remember { MutableInteractionSource() }
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(MiuixTheme.colorScheme.surface)
                                        .imePadding()
                                        .clickable(
                                            interactionSource = blockerSource,
                                            indication = null,
                                            onClick = {}
                                        )
                                ) {
                                    when (targetRoute) {
                                        SearchOverlay -> {
                                            SearchScreen(
                                                state = state,
                                                onQueryChange = viewModel::updateSearchQuery,
                                                onSelectOnlineTab = viewModel::setOnlineSearchTab,
                                                onSearchOnline = viewModel::searchOnline,
                                                onClose = viewModel::closeSearch,
                                                onPlayTrack = viewModel::playTrack,
                                                onOpenAlbum = { albumId -> viewModel.openDetail(DetailPage.Album(albumId)) },
                                                onOpenFolder = { path -> viewModel.openDetail(DetailPage.Folder(path)) },
                                                onTrackMore = viewModel::openTrackActionSheet
                                            )
                                        }

                                        DetailPage.Settings -> {
                                            SettingsScreen(
                                                state = state,
                                                qqMusicAccount = qqMusic.account,
                                                onBack = viewModel::closeDetail,
                                                onUpdatePauseOnNoisy = viewModel::updatePauseOnNoisy,
                                                onUpdateHandleAudioFocus = viewModel::updateHandleAudioFocus,
                                                onSelectPlayMode = viewModel::setPlayMode,
                                                onSelectSleepTimer = viewModel::selectSleepTimer,
                                                onSelectSortOrder = viewModel::setTrackSortOrder,
                                                onSelectNeteaseQuality = viewModel::updateNeteaseQuality,
                                                onOpenStemMixer = { viewModel.setStemMixerSheetOpen(true) },
                                                onOpenLocalFolders = { viewModel.openDetail(DetailPage.LocalFolders) },
                                                onOpenNetease = { viewModel.openDetail(DetailPage.Netease) },
                                                onOpenQqMusic = viewModel::openQqMusic,
                                                onOpenOnlineSources = { viewModel.openDetail(DetailPage.OnlineSources) },
                                                onOpenAbout = { viewModel.openDetail(DetailPage.About) }
                                            )
                                        }

                                        DetailPage.About -> AboutScreen(
                                            onBack = viewModel::closeDetail,
                                            onOpenLicenses = { viewModel.openDetail(DetailPage.OpenSourceLicenses) }
                                        )

                                        DetailPage.OpenSourceLicenses -> OpenSourceLicensesScreen(
                                            onBack = viewModel::closeDetail,
                                            onOpenLicense = { viewModel.openDetail(DetailPage.OpenSourceLicense(it)) }
                                        )

                                        is DetailPage.OpenSourceLicense -> OpenSourceLicenseScreen(
                                            component = targetRoute.component,
                                            onBack = viewModel::closeDetail
                                        )

                                        DetailPage.QqMusic -> {
                                            val library = viewModel.qqMusicLibrary
                                            QqMusicLibraryScreen(
                                                state = qqLibrary,
                                                account = qqMusic.account,
                                                currentTrackId = state.playback.currentTrack?.id,
                                                isPlaying = state.playback.isPlaying,
                                                onBack = viewModel::closeDetail,
                                                onClosePlaylist = library::closePlaylist,
                                                onAccount = viewModel.qqMusicLogin::open,
                                                onSearch = { viewModel.openSearch(preferOnline = true) },
                                                onRefresh = library::refresh,
                                                onCreate = { showQqCreatePlaylist = true },
                                                onOpenLiked = library::showLiked,
                                                onOpenPlaylist = library::showPlaylist,
                                                onPlay = viewModel::playTrack,
                                                onMore = viewModel::openTrackActionSheet,
                                                onRemove = library::removeFromPlaylist
                                            )
                                        }

                                        DetailPage.Netease -> {
                                            NeteaseScreen(
                                                state = state,
                                                onBack = viewModel::closeDetail,
                                                onOpenLogin = { viewModel.setNeteaseLoginDialogOpen(true) },
                                                onLogout = viewModel::logoutNetease,
                                                onSyncLibrary = viewModel::syncNeteaseLibrary,
                                                onOpenDaily = viewModel::openNeteaseDaily,
                                                onOpenPlaylist = viewModel::openNeteasePlaylist,
                                                onOpenCloudSearch = { viewModel.openSearch(preferOnline = true) }
                                            )
                                        }

                                        DetailPage.NeteaseDaily,
                                        is DetailPage.NeteasePlaylist,
                                        is DetailPage.NeteaseAlbum -> {
                                            NeteaseTracksScreen(
                                                page = targetRoute as DetailPage,
                                                state = state,
                                                onBack = viewModel::closeDetail,
                                                onRefresh = {
                                                    when (targetRoute) {
                                                        DetailPage.NeteaseDaily -> viewModel.syncNeteaseLibrary()
                                                        is DetailPage.NeteasePlaylist -> viewModel.loadNeteasePlaylist(
                                                            targetRoute.playlistId,
                                                            targetRoute.title
                                                        )
                                                        is DetailPage.NeteaseAlbum -> viewModel.loadNeteaseAlbum(
                                                            targetRoute.albumId,
                                                            targetRoute.title
                                                        )
                                                    }
                                                },
                                                onPlayTrack = viewModel::playTrack,
                                                onTrackMore = viewModel::openTrackActionSheet,
                                                onOpenLogin = { viewModel.setNeteaseLoginDialogOpen(true) }
                                            )
                                        }

                                        DetailPage.LocalFolders -> {
                                            LocalFoldersScreen(
                                                state = state,
                                                onBack = viewModel::closeDetail,
                                                onRequestPermission = requestAudioPermission,
                                                onRescan = viewModel::scanLocalLibrary,
                                                onOpenFolder = { path -> viewModel.openDetail(DetailPage.Folder(path)) }
                                            )
                                        }

                                        DetailPage.OnlineSources -> {
                                            OnlineSourcesScreen(
                                                state = state,
                                                onBack = viewModel::closeDetail,
                                                onOpenAddDialog = { viewModel.setAddOnlineSourceDialogOpen(true) },
                                                onSyncSource = viewModel::syncOnlineSource,
                                                onSyncAll = viewModel::syncAllOnlineSources,
                                                onRemoveSource = viewModel::removeOnlineSource,
                                                onPlayTrack = viewModel::playTrack,
                                                onTrackMore = viewModel::openTrackActionSheet
                                            )
                                        }

                                        is DetailPage -> {
                                            CollectionDetailScreen(
                                                page = targetRoute,
                                                state = state,
                                                onBack = viewModel::closeDetail,
                                                onPlayTrack = viewModel::playTrack,
                                                onTrackMore = viewModel::openTrackActionSheet,
                                                onClearRecent = viewModel::clearRecentHistory,
                                                onDeletePlaylist = viewModel::deletePlaylist,
                                                onRemoveFromPlaylist = viewModel::removeTrackFromPlaylist,
                                                onRequestPermission = requestAudioPermission,
                                                onRescanLocal = viewModel::scanLocalLibrary,
                                                onOpenLocalFolders = { viewModel.openDetail(DetailPage.LocalFolders) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // Layer 2: Unscaled Shared-Element Player Surface (Persistent Mini-Dock <-> Full-Screen Seamless Morph)
                    AnimatedContent(
                        targetState = playerSurfaceState,
                        transitionSpec = {
                            if (targetState == PlayerSurfaceState.FULL_SCREEN) {
                                fadeIn(tween(70)) togetherWith fadeOut(tween(160))
                            } else {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(180))
                            }
                        },
                        modifier = Modifier.fillMaxSize(),
                        label = "playerSharedTransition"
                    ) { surfaceState ->
                        when (surfaceState) {
                            PlayerSurfaceState.MINI_DOCK -> {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    BusicSplitBottomDock(
                                        selectedTab = state.selectedBottomTab,
                                        onSelectTab = viewModel::selectBottomTab,
                                        currentTrack = state.playback.currentTrack,
                                        isPlaying = state.playback.isPlaying,
                                        playbackProgress = viewModel.playbackProgress,
                                        expandProgressProvider = expandProgressProvider,
                                        backdrop = dockBackdrop,
                                        sharedTransitionScope = this@SharedTransitionLayout,
                                        animatedVisibilityScope = this@AnimatedContent,
                                        onTogglePlayOrStart = {
                                            if (state.playback.currentTrack != null) {
                                                viewModel.togglePlayPause()
                                            } else if (state.allTracks.isNotEmpty()) {
                                                viewModel.playTracksAll(state.allTracks, shuffle = false)
                                            } else if (!state.hasAudioPermission) {
                                                requestAudioPermission()
                                            } else {
                                                viewModel.scanLocalLibrary()
                                            }
                                        },
                                        onOpenNowPlaying = viewModel::openNowPlaying,
                                        isMiniPlayerExpanded = overlayRoute != null,
                                        isGlassDeferred = !glassReady,
                                        modifier = Modifier
                                            .align(Alignment.BottomCenter)
                                            .navigationBarsPadding()
                                            .imePadding()
                                            .padding(horizontal = 12.dp, vertical = MiniPlayerDockVerticalPadding)
                                    )
                                }
                            }

                            PlayerSurfaceState.FULL_SCREEN -> {
                                val cur = state.playback.currentTrack
                                if (cur != null) {
                                    NowPlayingOverlay(
                                        playback = state.playback,
                                        playbackProgress = viewModel.playbackProgress,
                                        isFavorite = state.isFavorite(cur.id),
                                        sleepTimer = state.sleepTimer,
                                        isLyricsMode = state.isLyricsMode,
                                        lyricsState = state.lyricsState,
                                        lyricsSettings = state.settings.lyricsSettings,
                                        stemConfig = state.stemConfig,
                                        lyricOffsetMs = state.currentLyricOffsetMs(cur.id),
                                        expandProgressProvider = expandProgressProvider,
                                        sharedTransitionScope = this@SharedTransitionLayout,
                                        animatedVisibilityScope = this@AnimatedContent,
                                        onClose = viewModel::closeNowPlaying,
                                        onSetLyricsMode = viewModel::setLyricsMode,
                                        onTogglePlay = viewModel::togglePlayPause,
                                        onSkipPrevious = viewModel::skipPrevious,
                                        onSkipNext = viewModel::skipNext,
                                        onSeekTo = viewModel::seekTo,
                                        onCyclePlayMode = viewModel::cyclePlayMode,
                                        onToggleFavorite = { viewModel.toggleFavorite(cur.id) },
                                        onAddToPlaylist = viewModel::openAddToPlaylistDialog,
                                        onOpenSleepTimer = { viewModel.setSleepTimerSheetOpen(true) },
                                        onOpenStemMixer = { viewModel.setStemMixerSheetOpen(true) },
                                        onOpenQueue = { viewModel.setQueueSheetOpen(true) },
                                        onCycleLyricSecondaryMode = viewModel::cycleLyricSecondaryMode,
                                        onOpenLyricsSettings = { viewModel.setLyricsSettingsSheetOpen(true) },
                                        onOpenLyricsMatch = { viewModel.setLyricsMatchSheetOpen(true) },
                                        onReloadLyrics = viewModel::reloadCurrentLyrics
                                    )
                                }
                            }
                        }
                    }
                }

                OnboardingOverlayHost(
                    state = state,
                    viewModel = viewModel,
                    onRequestAudioPermission = requestAudioPermission
                )
            }

            // Deferred Glass Modals & Bottom Sheets hoisted at Root Scaffold level
            BusicRootModals(
                state = state,
                qqMusic = qqMusic,
                qqLibrary = qqLibrary,
                showQqCreatePlaylist = showQqCreatePlaylist,
                onDismissQqCreatePlaylist = { showQqCreatePlaylist = false },
                viewModel = viewModel,
                modalBackdrop = modalBackdrop
            )
        }

            if (showSplash) {
                val onSplashFinished = remember(viewModel) {
                    {
                        viewModel.hasPlayedSplash = true
                        showSplash = false
                    }
                }
                BusicSplashOverlay(
                    onFinished = onSplashFinished,
                    pureMonochromeBg = state.isOnboardingVisible
                )
            }
        }
    }
}

private fun openAppPermissionSettings(context: android.content.Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

@Composable
private fun OnboardingOverlayHost(
    state: BusicUiState,
    viewModel: BusicViewModel,
    onRequestAudioPermission: () -> Unit
) {
    val context = LocalContext.current
    var triedNearbyDevices by remember { mutableStateOf(false) }

    val nearbyDevicesLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        triedNearbyDevices = true
        viewModel.updateNearbyDevicesPermission(granted)
    }

    AnimatedVisibility(
        visible = state.isOnboardingVisible,
        enter = fadeIn(tween(220)),
        exit = fadeOut(tween(260)),
        modifier = Modifier
            .fillMaxSize()
            .zIndex(20f)
    ) {
        OnboardingScreen(
            state = state,
            onRequestAudioPermission = {
                if (state.hasAudioPermission) viewModel.scanLocalLibrary() else onRequestAudioPermission()
            },
            onRequestNearbyDevicesPermission = {
                if (state.hasNearbyDevicesPermission) {
                    // Already granted
                } else if (triedNearbyDevices) {
                    openAppPermissionSettings(context)
                } else {
                    nearbyDevicesLauncher.launch(Manifest.permission.BLUETOOTH_CONNECT)
                }
            },
            onUpdateLyricsSettings = viewModel::updateLyricsSettings,
            onComplete = viewModel::completeOnboarding
        )
    }
}

@Composable
private fun BusicRootModals(
    state: BusicUiState,
    qqMusic: QqMusicUiState,
    qqLibrary: QqMusicLibraryState,
    showQqCreatePlaylist: Boolean,
    onDismissQqCreatePlaylist: () -> Unit,
    viewModel: BusicViewModel,
    modalBackdrop: LayerBackdrop
) {
    var mountedSleep by remember { mutableStateOf(false) }
    if (state.isSleepTimerSheetOpen) mountedSleep = true
    if (mountedSleep) {
        SleepTimerBottomSheet(
            show = state.isSleepTimerSheetOpen,
            backdrop = modalBackdrop,
            activeOption = state.sleepTimer.activeOption,
            badgeText = state.sleepTimer.localizedBadgeText(),
            onSelect = viewModel::selectSleepTimer,
            onDismiss = { viewModel.setSleepTimerSheetOpen(false) }
        )
    }

    var mountedStemMixer by remember { mutableStateOf(false) }
    if (state.isStemMixerSheetOpen) mountedStemMixer = true
    if (mountedStemMixer) {
        StemMixerBottomSheet(
            show = state.isStemMixerSheetOpen,
            backdrop = modalBackdrop,
            config = state.stemConfig,
            status = state.stemStatus,
            onDismiss = { viewModel.setStemMixerSheetOpen(false) },
            onSetEnabled = viewModel::setStemSeparationEnabled,
            onBalanceChange = viewModel::setStemBalance
        )
    }

    var mountedQueue by remember { mutableStateOf(false) }
    if (state.isQueueSheetOpen) mountedQueue = true
    if (mountedQueue) {
        QueueBottomSheet(
            show = state.isQueueSheetOpen,
            backdrop = modalBackdrop,
            playback = state.playback,
            onDismiss = { viewModel.setQueueSheetOpen(false) },
            onJumpQueueIndex = viewModel::jumpToQueueIndex,
            onRemoveQueueIndex = viewModel::removeFromQueue
        )
    }

    val currentTrack = state.playback.currentTrack
    var mountedLyricsSettings by remember { mutableStateOf(false) }
    if (state.isLyricsSettingsSheetOpen) mountedLyricsSettings = true
    if (mountedLyricsSettings && currentTrack != null) {
        LyricsSettingsBottomSheet(
            show = state.isLyricsSettingsSheetOpen,
            backdrop = modalBackdrop,
            settings = state.settings.lyricsSettings,
            lyricsState = state.lyricsState,
            offsetMs = state.currentLyricOffsetMs(currentTrack.id),
            hasManualBinding = state.manualLyricBindings[currentTrack.id] != null,
            onDismiss = { viewModel.setLyricsSettingsSheetOpen(false) },
            onAdjustOffset = viewModel::adjustCurrentTrackLyricOffset,
            onResetOffset = viewModel::resetCurrentTrackLyricOffset,
            onUpdateSettings = viewModel::updateLyricsSettings,
            onOpenManualMatch = { viewModel.setLyricsMatchSheetOpen(true) },
            onClearManualBinding = viewModel::clearManualLyricsBinding,
            onReloadLyrics = viewModel::reloadCurrentLyrics
        )
    }

    var mountedLyricsMatch by remember { mutableStateOf(false) }
    if (state.isLyricsMatchSheetOpen) mountedLyricsMatch = true
    if (mountedLyricsMatch && currentTrack != null) {
        LyricsMatchBottomSheet(
            show = state.isLyricsMatchSheetOpen,
            backdrop = modalBackdrop,
            currentTrack = currentTrack,
            searchResults = state.lyricSearchResults,
            isSearching = state.isSearchingLyrics,
            errorMessage = state.lyricSearchError,
            boundSongId = state.manualLyricBindings[currentTrack.id],
            onDismiss = { viewModel.setLyricsMatchSheetOpen(false) },
            onSearch = viewModel::searchLyricsCandidates,
            onSelectCandidate = viewModel::bindManualLyrics
        )
    }

    var mountedTrackAction by remember { mutableStateOf(false) }
    if (state.actionSheetTrack != null) mountedTrackAction = true
    if (mountedTrackAction) {
        TrackActionBottomSheet(
            track = state.actionSheetTrack,
            backdrop = modalBackdrop,
            isFavorite = state.actionSheetTrack?.let { state.isFavorite(it.id) } ?: false,
            onDismiss = { viewModel.openTrackActionSheet(null) },
            onPlayNext = viewModel::playNextInQueue,
            onToggleFavorite = { track -> viewModel.toggleFavorite(track.id) },
            onAddToPlaylist = viewModel::openAddToPlaylistDialog,
            onOpenAlbum = { track ->
                val albumKey = "${track.source.name}|${track.album}|${track.artist}"
                viewModel.openDetail(DetailPage.Album(albumKey))
            }
        )
    }

    var mountedCreatePl by remember { mutableStateOf(false) }
    if (state.isCreatePlaylistDialogOpen) mountedCreatePl = true
    if (mountedCreatePl) {
        CreatePlaylistDialog(
            show = state.isCreatePlaylistDialogOpen,
            backdrop = modalBackdrop,
            onDismiss = { viewModel.setCreatePlaylistDialogOpen(false) },
            onConfirm = { name -> viewModel.createPlaylist(name) }
        )
    }

    var mountedAddToPl by remember { mutableStateOf(false) }
    if (state.addToPlaylistTrack != null) mountedAddToPl = true
    if (mountedAddToPl) {
        AddToPlaylistDialog(
            track = state.addToPlaylistTrack,
            backdrop = modalBackdrop,
            playlists = state.playlists,
            onDismiss = { viewModel.openAddToPlaylistDialog(null) },
            onPickPlaylist = viewModel::addTrackToPlaylist,
            onCreateAndAdd = { name, trackId -> viewModel.createPlaylist(name, trackId) }
        )
    }

    var mountedAddSource by remember { mutableStateOf(false) }
    if (state.isAddOnlineSourceDialogOpen) mountedAddSource = true
    if (mountedAddSource) {
        AddOnlineSourceDialog(
            show = state.isAddOnlineSourceDialogOpen,
            backdrop = modalBackdrop,
            onDismiss = { viewModel.setAddOnlineSourceDialogOpen(false) },
            onConfirm = viewModel::addOnlineSource
        )
    }

    var mountedNeteaseLogin by remember { mutableStateOf(false) }
    if (state.isNeteaseLoginDialogOpen) mountedNeteaseLogin = true
    if (mountedNeteaseLogin) {
        NeteaseLoginDialog(
            show = state.isNeteaseLoginDialogOpen,
            backdrop = modalBackdrop,
            onDismiss = { viewModel.setNeteaseLoginDialogOpen(false) },
            onQrConfirmed = viewModel::onNeteaseQrLoginSuccess,
            onCookieLogin = viewModel::loginNeteaseWithCookie
        )
    }

    var mountedQqMusic by remember { mutableStateOf(false) }
    if (qqMusic.isOpen) mountedQqMusic = true
    if (mountedQqMusic) {
        QqMusicAccountDialog(
            state = qqMusic,
            backdrop = modalBackdrop,
            onDismiss = viewModel.qqMusicLogin::dismiss,
            onSelectMethod = viewModel.qqMusicLogin::selectMethod,
            onSaveAndOpenApp = viewModel.qqMusicLogin::saveAndOpenApp,
            onSignOut = viewModel.qqMusicLogin::signOut
        )
    }
    var mountedQqPicker by remember { mutableStateOf(false) }
    if (qqLibrary.addingTrack != null) mountedQqPicker = true
    if (mountedQqPicker) QqMusicPlaylistPicker(qqLibrary, modalBackdrop,
        viewModel.qqMusicLibrary::addToPlaylist, viewModel.qqMusicLibrary::dismissAdd)

    var mountedQqCreate by remember { mutableStateOf(false) }
    if (showQqCreatePlaylist) mountedQqCreate = true
    if (mountedQqCreate) CreatePlaylistDialog(showQqCreatePlaylist, modalBackdrop, onDismissQqCreatePlaylist) { name ->
        viewModel.qqMusicLibrary.create(name.trim())
        onDismissQqCreatePlaylist()
    }
}

@Composable
private fun MainTabsContainer(
    state: BusicUiState,
    qqMusicAccount: QqMusicAccount?,
    viewModel: BusicViewModel,
    isSplashVisible: Boolean,
    pauseBackgroundAnimations: Boolean,
    onRequestPermission: () -> Unit
) {
    val homeScrollBehavior = MiuixScrollBehavior()
    val mineScrollBehavior = MiuixScrollBehavior()
    val homeScrollState = rememberScrollState()
    val mineListState = rememberLazyListState()
    val bottomContentSpacer = 84.dp
    val isMineSelected = state.selectedBottomTab == BusicBottomTab.MINE
    // Lazy-mount hidden Mine tab after splash finishes (cuts cold startup mount cost by ~35% while keeping 0ms tab switches)
    var mineTabMounted by remember { mutableStateOf(isMineSelected) }
    LaunchedEffect(isMineSelected, isSplashVisible) {
        if (isMineSelected) {
            mineTabMounted = true
        } else if (!isSplashVisible && !mineTabMounted) {
            delay(350)
            mineTabMounted = true
        }
    }
    val tabSlideProgress = animateFloatAsState(
        targetValue = if (isMineSelected) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 580f),
        label = "mainTabSlide"
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            when (state.selectedBottomTab) {
                BusicBottomTab.HOME -> {
                    GlassTopAppBar(
                        title = stringResource(R.string.app_name),
                        largeTitle = stringResource(R.string.app_name),
                        progressiveBlur = false,
                        backdrop = null,
                        scrollBehavior = homeScrollBehavior,
                        actions = {
                            if (state.sleepTimer.isActive) {
                                Text(
                                    text = state.sleepTimer.localizedBadgeText(),
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = MiuixTheme.colorScheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(end = 6.dp)
                                )
                            }
                            GlassIconButton(
                                onClick = { viewModel.openSearch() },
                                modifier = Modifier.padding(end = 6.dp)
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Search,
                                    contentDescription = stringResource(R.string.common_search),
                                    tint = MiuixTheme.colorScheme.onBackground
                                )
                            }
                            GlassIconButton(
                                onClick = { viewModel.openDetail(DetailPage.Settings) },
                                modifier = Modifier.padding(end = 12.dp)
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Settings,
                                    contentDescription = stringResource(R.string.common_settings),
                                    tint = MiuixTheme.colorScheme.onBackground
                                )
                            }
                        }
                    )
                }

                BusicBottomTab.MINE -> {
                    val mineTitle = stringResource(R.string.tab_mine)
                    GlassTopAppBar(
                        title = mineTitle,
                        largeTitle = mineTitle,
                        progressiveBlur = false,
                        backdrop = null,
                        scrollBehavior = mineScrollBehavior,
                        actions = {
                            if (state.neteaseAccount != null) {
                                GlassIconButton(
                                    onClick = viewModel::syncNeteaseLibrary,
                                    modifier = Modifier.padding(end = 6.dp)
                                ) {
                                    if (state.isSyncingNetease) {
                                        CircularProgressIndicator(
                                            progress = null,
                                            size = 18.dp,
                                            strokeWidth = 2.2.dp
                                        )
                                    } else {
                                        Icon(
                                            imageVector = BusicIcons.Refresh,
                                            contentDescription = stringResource(R.string.common_refresh),
                                            tint = MiuixTheme.colorScheme.onBackground
                                        )
                                    }
                                }
                            }
                            GlassIconButton(
                                onClick = { viewModel.openDetail(DetailPage.Settings) },
                                modifier = Modifier.padding(end = 12.dp)
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Settings,
                                    contentDescription = stringResource(R.string.common_settings),
                                    tint = MiuixTheme.colorScheme.onBackground
                                )
                            }
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.fillMaxSize()) {
            val contentPadding = rememberExtraPaddingValues(
                base = innerPadding,
                extraTop = 8.dp,
                extraBottom = bottomContentSpacer
            )
            val surfaceColor = MiuixTheme.colorScheme.surface
            val homeBlocker = remember { MutableInteractionSource() }
            val mineBlocker = remember { MutableInteractionSource() }

            // Persistent Home Tab (0ms switch back, preserves exact scroll position, skips recomposition on route/modal changes)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(if (!isMineSelected) 1f else 0f)
                    .graphicsLayer {
                        val p = tabSlideProgress.value
                        alpha = (1f - p).coerceIn(0f, 1f)
                        translationX = -size.width * 0.10f * p
                    }
                    .drawWithContent {
                        if (tabSlideProgress.value < 0.999f) drawContent()
                    }
                    .background(surfaceColor)
                    .clickable(interactionSource = homeBlocker, indication = null, onClick = {})
            ) {
                HomeTabContent(
                    hasAudioPermission = state.hasAudioPermission,
                    isScanningLocal = state.isScanningLocal,
                    localTrackCount = state.localTracks.size,
                    favoriteCount = state.favoriteTracks.size,
                    recentCount = state.recentTracks.size,
                    neteaseAccount = state.neteaseAccount,
                    neteaseDailyCount = state.neteaseDailySongs.size,
                    isSyncingNetease = state.isSyncingNetease,
                    isLoadingNeteaseDiscovery = state.isLoadingNeteaseDiscovery,
                    homeError = state.neteaseDiscoveryError ?: state.neteaseError,
                    homeTracks = state.homeQuickPicks,
                    recPlaylists = state.neteaseRecommendPlaylists,
                    homeAlbums = state.neteaseHomeAlbums,
                    currentTrackId = state.playback.currentTrack?.id,
                    animatePlayingIndicators = state.playback.isPlaying && !pauseBackgroundAnimations && !isMineSelected,
                    viewModel = viewModel,
                    scrollState = homeScrollState,
                    onRequestPermission = onRequestPermission,
                    modifier = Modifier
                        .fillMaxSize()
                        .scrollEndHaptic()
                        .overScrollVertical()
                        .nestedScroll(homeScrollBehavior.nestedScrollConnection),
                    contentPadding = contentPadding
                )
            }

            // Persistent Mine Tab (lazy-mounted post-splash; 0ms switch once warm, preserves exact scroll position)
            if (mineTabMounted) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .zIndex(if (isMineSelected) 1f else 0f)
                        .graphicsLayer {
                            val p = tabSlideProgress.value
                            alpha = p.coerceIn(0f, 1f)
                            translationX = size.width * 0.10f * (1f - p)
                        }
                        .drawWithContent {
                            if (tabSlideProgress.value > 0.001f) drawContent()
                        }
                        .background(surfaceColor)
                        .clickable(interactionSource = mineBlocker, indication = null, onClick = {})
                ) {
                    MineTabContent(
                        account = state.neteaseAccount,
                        qqMusicAccount = qqMusicAccount,
                        neteasePlaylists = state.neteasePlaylists,
                        favoriteCount = state.favoriteTracks.size,
                        localPlaylists = state.playlists,
                        trackCountProvider = state::tracksForPlaylist,
                        viewModel = viewModel,
                        listState = mineListState,
                        modifier = Modifier
                            .fillMaxSize()
                            .scrollEndHaptic()
                            .overScrollVertical()
                            .nestedScroll(mineScrollBehavior.nestedScrollConnection),
                        contentPadding = contentPadding
                    )
                }
            }
        }
    }
}

@Composable
private fun HomeTabContent(
    hasAudioPermission: Boolean,
    isScanningLocal: Boolean,
    localTrackCount: Int,
    favoriteCount: Int,
    recentCount: Int,
    neteaseAccount: NeteaseAccount?,
    neteaseDailyCount: Int,
    isSyncingNetease: Boolean,
    isLoadingNeteaseDiscovery: Boolean,
    homeError: String?,
    homeTracks: List<AudioTrack>,
    recPlaylists: List<NeteasePlaylistMeta>,
    homeAlbums: List<NeteaseAlbumMeta>,
    currentTrackId: String?,
    animatePlayingIndicators: Boolean,
    viewModel: BusicViewModel,
    scrollState: ScrollState,
    onRequestPermission: () -> Unit,
    modifier: Modifier,
    contentPadding: PaddingValues
) {
    val account = neteaseAccount
    val previewList = remember(homeTracks) { homeTracks.take(6) }
    val recSlice = remember(recPlaylists) { recPlaylists.take(12) }
    val albumSlice = remember(homeAlbums) { homeAlbums.take(12) }

    // Fixed 5-section Miuix Home layout using verticalScroll (zero LazyRow disposal/re-subcomposition on vertical scroll)
    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(contentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Local Music Entry Card (shows track count only)
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
        ) {
            ArrowPreference(
                title = stringResource(R.string.home_local_music),
                summary = when {
                    !hasAudioPermission -> stringResource(R.string.home_local_grant_hint)
                    isScanningLocal -> stringResource(R.string.home_local_scanning)
                    else -> formatTrackCountLabel(localTrackCount)
                },
                startAction = {
                    SourceIconBadge(
                        icon = BusicIcons.FolderFill,
                        tint = QuickLocalAccent
                    )
                },
                endActions = {
                    if (!hasAudioPermission) {
                        Text(
                            text = stringResource(R.string.common_grant),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.primary
                        )
                    }
                },
                onClick = {
                    if (hasAudioPermission) {
                        viewModel.openDetail(DetailPage.LocalMusic)
                    } else {
                        onRequestPermission()
                    }
                }
            )
        }

        // 2. 3-Column Quick Access Row (Daily, Favorites, Recent)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            QuickEntryTile(
                title = stringResource(R.string.home_daily_recommend),
                subtitle = when {
                    neteaseDailyCount > 0 -> formatTrackCountLabel(neteaseDailyCount)
                    isSyncingNetease -> stringResource(R.string.common_loading)
                    else -> stringResource(R.string.home_daily_subtitle)
                },
                icon = BusicIcons.Music,
                accentColor = NeteaseAccent,
                highlighted = false,
                onClick = {
                    if (account != null) {
                        viewModel.openNeteaseDaily()
                    } else {
                        viewModel.setNeteaseLoginDialogOpen(true)
                    }
                },
                modifier = Modifier.weight(1f)
            )
            QuickEntryTile(
                title = stringResource(R.string.home_favorites),
                subtitle = formatTrackCountLabel(favoriteCount),
                icon = BusicIcons.FavoritesFill,
                accentColor = QuickFavoritesAccent,
                highlighted = false,
                onClick = { viewModel.openDetail(DetailPage.Favorites) },
                modifier = Modifier.weight(1f)
            )
            QuickEntryTile(
                title = stringResource(R.string.home_recent),
                subtitle = formatTrackCountLabel(recentCount),
                icon = BusicIcons.Recent,
                accentColor = QuickRecentAccent,
                highlighted = false,
                onClick = { viewModel.openDetail(DetailPage.Recent) },
                modifier = Modifier.weight(1f)
            )
        }

        // 3. NetEase Quick Picks Grouped Card (Miuix Card, divider-free, zero login prompt card on Home)
        val isHomeLoading = isSyncingNetease || isLoadingNeteaseDiscovery
        if (previewList.isNotEmpty() || isHomeLoading || !homeError.isNullOrBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(end = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                SmallTitle(text = stringResource(R.string.home_quick_picks))
                IconButton(
                    onClick = {
                        if (homeTracks.size > 1) {
                            viewModel.rotateQuickPicks()
                        } else if (account != null) {
                            viewModel.syncNeteaseLibrary()
                        } else {
                            viewModel.loadNeteaseDiscovery()
                        }
                    },
                    minWidth = 34.dp,
                    minHeight = 34.dp
                ) {
                    if (isHomeLoading && previewList.isNotEmpty()) {
                        CircularProgressIndicator(
                            progress = null,
                            size = 16.dp,
                            strokeWidth = 2.dp
                        )
                    } else {
                        Icon(
                            imageVector = BusicIcons.Refresh,
                            contentDescription = stringResource(R.string.home_refresh_picks),
                            tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }

            if (previewList.isEmpty()) {
                if (isHomeLoading) {
                    BusicCircularLoadingCard(
                        message = stringResource(R.string.home_loading_picks),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                } else if (!homeError.isNullOrBlank()) {
                    ActionEmptyCard(
                        title = stringResource(R.string.common_load_failed),
                        description = homeError,
                        actionLabel = stringResource(R.string.common_retry),
                        onActionClick = {
                            if (account != null) {
                                viewModel.syncNeteaseLibrary()
                            } else {
                                viewModel.loadNeteaseDiscovery()
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    previewList.forEach { track ->
                        val isCur = track.id == currentTrackId
                        TrackListRow(
                            track = track,
                            isCurrent = isCur,
                            isPlaying = isCur && animatePlayingIndicators,
                            onClick = { viewModel.playTrack(track, homeTracks) },
                            onMoreClick = { viewModel.openTrackActionSheet(track) }
                        )
                    }
                }
            }
        }

        // 4. NetEase Recommended Playlists Carousel
        if (recSlice.isNotEmpty()) {
            SmallTitle(text = stringResource(R.string.home_recommend_playlists))
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .overScrollHorizontal(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(recSlice, key = { it.id }, contentType = { "mediaShelf" }) { pl ->
                    val countLabel = if (pl.trackCount > 0) formatTrackCountLabel(pl.trackCount) else null
                    MediaShelfTile(
                        title = pl.name,
                        subtitle = pl.creatorName.ifBlank {
                            countLabel ?: stringResource(R.string.home_recommend_playlists)
                        },
                        coverUrl = pl.coverUrl,
                        palette = remember(pl.id) { paletteForSeed(pl.name) },
                        badgeText = countLabel,
                        onClick = { viewModel.openNeteasePlaylist(pl) }
                    )
                }
            }
        }

        // 5. NetEase Albums Horizontal Carousel
        if (albumSlice.isNotEmpty()) {
            SmallTitle(text = stringResource(R.string.home_featured_albums))
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .overScrollHorizontal(),
                contentPadding = PaddingValues(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(albumSlice, key = { it.id }, contentType = { "mediaShelf" }) { album ->
                    val artistLabel = localizedArtist(album.artist)
                    MediaShelfTile(
                        title = album.name,
                        subtitle = if (album.trackCount > 0) {
                            stringResource(
                                R.string.album_meta_tracks_artist,
                                formatTrackCountLabel(album.trackCount),
                                artistLabel
                            )
                        } else {
                            artistLabel
                        },
                        coverUrl = album.coverUrl,
                        palette = remember(album.id) { paletteForSeed("${album.name}|${album.artist}") },
                        badgeText = album.localizedBadge(),
                        onClick = { viewModel.openNeteaseAlbum(album) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MineTabContent(
    account: NeteaseAccount?,
    qqMusicAccount: QqMusicAccount?,
    neteasePlaylists: List<NeteasePlaylistMeta>,
    favoriteCount: Int,
    localPlaylists: List<UserPlaylist>,
    trackCountProvider: (UserPlaylist) -> List<AudioTrack>,
    viewModel: BusicViewModel,
    listState: LazyListState,
    modifier: Modifier,
    contentPadding: PaddingValues
) {
    val likedPlaylist = remember(neteasePlaylists) {
        neteasePlaylists.firstOrNull { it.isLikedPlaylist }
    }
    val createdPlaylists = remember(neteasePlaylists) {
        neteasePlaylists.filter { !it.isLikedPlaylist && it.isCreatedByUser }
    }

    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "mineProfileCard") {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp)
            ) {
                if (account != null) {
                    ArrowPreference(
                        title = account.nickname,
                        summary = if (account.vipType > 0) stringResource(R.string.mine_vip_badge) else null,
                        startAction = {
                            TrackArtwork(
                                trackUri = null,
                                albumArtUri = account.avatarUrl,
                                palette = paletteForSeed(account.nickname),
                                cornerRadius = 26.dp,
                                placeholderIconSize = 22.dp,
                                maxSizePx = 192,
                                modifier = Modifier
                                    .padding(end = 14.dp)
                                    .size(52.dp)
                            )
                        },
                        onClick = { viewModel.openDetail(DetailPage.Netease) }
                    )
                } else {
                    ArrowPreference(
                        title = stringResource(R.string.mine_login_netease_title),
                        summary = stringResource(R.string.mine_login_netease_summary),
                        startAction = {
                            SourceIconBadge(
                                icon = BusicIcons.Music,
                                tint = NeteaseAccent
                            )
                        },
                        onClick = { viewModel.setNeteaseLoginDialogOpen(true) }
                    )
                }
                QqMusicAccountPreference(
                    account = qqMusicAccount,
                    showAvatar = true,
                    onClick = viewModel::openQqMusic
                )
            }
        }

        // 2. NetEase Liked Music Card
        if (likedPlaylist != null) {
            item(key = "mineLikedMusicCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = likedPlaylist.name,
                        summary = formatTrackCountLabel(likedPlaylist.trackCount),
                        startAction = {
                            TrackArtwork(
                                trackUri = null,
                                albumArtUri = likedPlaylist.coverUrl,
                                palette = paletteForSeed(likedPlaylist.name),
                                cornerRadius = 11.dp,
                                placeholderIconSize = 18.dp,
                                maxSizePx = 192,
                                modifier = Modifier
                                    .padding(end = 12.dp)
                                    .size(44.dp)
                            )
                        },
                        onClick = { viewModel.openNeteasePlaylist(likedPlaylist) }
                    )
                }
            }
        } else if (account == null && favoriteCount > 0) {
            item(key = "mineLocalFavoritesCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    ArrowPreference(
                        title = stringResource(R.string.home_favorites),
                        summary = formatTrackCountLabel(favoriteCount),
                        startAction = {
                            SourceIconBadge(
                                icon = BusicIcons.FavoritesFill,
                                tint = QuickFavoritesAccent
                            )
                        },
                        onClick = { viewModel.openDetail(DetailPage.Favorites) }
                    )
                }
            }
        }

        // 3. NetEase Created Playlists
        if (createdPlaylists.isNotEmpty()) {
            item(key = "mineCreatedTitle") {
                SmallTitle(text = stringResource(R.string.mine_created_playlists))
            }
            item(key = "mineCreatedCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    createdPlaylists.forEach { pl ->
                        ArrowPreference(
                            title = pl.name,
                            summary = formatTrackCountLabel(pl.trackCount),
                            startAction = {
                                TrackArtwork(
                                    trackUri = null,
                                    albumArtUri = pl.coverUrl,
                                    palette = remember(pl.id) { paletteForSeed(pl.name) },
                                    cornerRadius = 10.dp,
                                    placeholderIconSize = 16.dp,
                                    maxSizePx = 192,
                                    modifier = Modifier
                                        .padding(end = 12.dp)
                                        .size(42.dp)
                                )
                            },
                            onClick = { viewModel.openNeteasePlaylist(pl) }
                        )
                    }
                }
            }
        }

        // 4. Local Custom Playlists (only shown if user created any)
        if (localPlaylists.isNotEmpty()) {
            item(key = "mineLocalPlaylistsTitle") {
                SmallTitle(text = stringResource(R.string.mine_local_playlists))
            }
            item(key = "mineLocalPlaylistsCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    localPlaylists.forEach { pl ->
                        ArrowPreference(
                            title = pl.name,
                            summary = formatTrackCountLabel(trackCountProvider(pl).size),
                            startAction = {
                                SourceIconBadge(
                                    icon = BusicIcons.Playlist,
                                    tint = MiuixTheme.colorScheme.primary
                                )
                            },
                            onClick = { viewModel.openDetail(DetailPage.Playlist(pl.id)) }
                        )
                    }
                }
            }
        }
    }
}
