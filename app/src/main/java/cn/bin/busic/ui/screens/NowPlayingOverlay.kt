package cn.bin.busic.ui.screens

import android.app.Activity
import android.content.ContextWrapper
import androidx.activity.compose.BackHandler
import androidx.core.view.WindowCompat
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.LyricBackgroundStyle
import cn.bin.busic.model.LyricBottomControlStyle
import cn.bin.busic.model.LyricsDisplaySettings
import cn.bin.busic.model.LyricsLoadState
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.SleepTimerState
import cn.bin.busic.model.StemSeparationConfig
import cn.bin.busic.model.formatDurationMs
import cn.bin.busic.playback.PlaybackProgress
import cn.bin.busic.playback.PlaybackSnapshot
import cn.bin.busic.ui.components.MiniEqualizerBars
import cn.bin.busic.ui.components.SharedPlayerArtwork
import cn.bin.busic.ui.components.SharedPlayerPlayButton
import cn.bin.busic.ui.components.SharedPlayerTrackMeta
import cn.bin.busic.ui.components.groupedCardShape
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.motion.BusicMotion
import cn.bin.busic.ui.motion.BusicPlayerSharedKeys
import cn.bin.busic.ui.motion.PlayerSurfaceMorphShape
import cn.bin.busic.ui.motion.bouncyClickable
import cn.bin.busic.ui.theme.QuickFavoritesAccent
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
import top.yukonga.miuix.kmp.basic.SliderDefaults
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import kotlin.math.roundToInt

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NowPlayingOverlay(
    playback: PlaybackSnapshot,
    playbackProgress: StateFlow<PlaybackProgress>,
    isFavorite: Boolean,
    sleepTimer: SleepTimerState,
    isQueueOpen: Boolean,
    isLyricsMode: Boolean,
    lyricsState: LyricsLoadState,
    lyricsSettings: LyricsDisplaySettings,
    stemConfig: StemSeparationConfig,
    lyricOffsetMs: Long,
    manualBoundSongId: Long?,
    isLyricsSettingsSheetOpen: Boolean,
    isLyricsMatchSheetOpen: Boolean,
    lyricSearchResults: List<AudioTrack>,
    isSearchingLyrics: Boolean,
    lyricSearchError: String?,
    modalBackdrop: LayerBackdrop,
    expandProgressProvider: () -> Float,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClose: () -> Unit,
    onSetLyricsMode: (Boolean) -> Unit,
    onTogglePlay: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenStemMixer: () -> Unit,
    onSetQueueOpen: (Boolean) -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit,
    onCycleLyricSecondaryMode: (hasTranslation: Boolean, hasRomaji: Boolean) -> Unit,
    onSetLyricsSettingsSheetOpen: (Boolean) -> Unit,
    onSetLyricsMatchSheetOpen: (Boolean) -> Unit,
    onAdjustLyricOffset: (Long) -> Unit,
    onResetLyricOffset: () -> Unit,
    onUpdateLyricsSettings: ((LyricsDisplaySettings) -> LyricsDisplaySettings) -> Unit,
    onSearchLyricsCandidates: (String) -> Unit,
    onBindManualLyrics: (Long) -> Unit,
    onClearManualLyricsBinding: () -> Unit,
    onReloadLyrics: () -> Unit
) {
    val track = playback.currentTrack ?: return
    BackHandler {
        if (isLyricsMode) {
            onSetLyricsMode(false)
        } else {
            onClose()
        }
    }

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }

    val isAmbient = lyricsSettings.backgroundStyle == LyricBackgroundStyle.AMBIENT
    val isSystemDark = isSystemInDarkTheme()
    val hostView = LocalView.current
    DisposableEffect(isAmbient, isSystemDark, hostView) {
        val window = generateSequence(hostView.context) { (it as? ContextWrapper)?.baseContext }
            .filterIsInstance<Activity>()
            .firstOrNull()
            ?.window
        val insetsController = window?.let { WindowCompat.getInsetsController(it, hostView) }
        val restoreLightBars = !isSystemDark
        if (insetsController != null) {
            val useLightIcons = isAmbient || isSystemDark
            insetsController.isAppearanceLightStatusBars = !useLightIcons
            insetsController.isAppearanceLightNavigationBars = !useLightIcons
        }
        onDispose {
            if (insetsController != null) {
                insetsController.isAppearanceLightStatusBars = restoreLightBars
                insetsController.isAppearanceLightNavigationBars = restoreLightBars
            }
        }
    }
    val fgColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White else MiuixTheme.colorScheme.onBackground,
        animationSpec = tween(320),
        label = "nowPlayingFg"
    )
    val subFgColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.68f) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        animationSpec = tween(320),
        label = "nowPlayingSubFg"
    )
    val pillBgColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.14f) else MiuixTheme.colorScheme.surfaceContainer,
        animationSpec = tween(320),
        label = "nowPlayingPillBg"
    )
    val pillActiveColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.24f) else MiuixTheme.colorScheme.surface,
        animationSpec = tween(320),
        label = "nowPlayingPillActive"
    )
    val grabberColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.28f) else MiuixTheme.colorScheme.onBackground.copy(alpha = 0.22f),
        animationSpec = tween(320),
        label = "nowPlayingGrabber"
    )
    val playBtnContainerColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White else MiuixTheme.colorScheme.primary,
        animationSpec = tween(320),
        label = "nowPlayingPlayBg"
    )
    val playBtnContentColor by animateColorAsState(
        targetValue = if (isAmbient) Color(0xFF121521) else MiuixTheme.colorScheme.onPrimary,
        animationSpec = tween(320),
        label = "nowPlayingPlayFg"
    )
    val activeAccentColor = if (isAmbient) Color(0xFF8CD6FF) else MiuixTheme.colorScheme.primary

    // Continuous morph progress: 0f = Cover Mode, 1f = Lyrics Mode (single artwork/meta instance, zero nested SharedTransition conflict!)
    val lyricsMorphProgress by animateFloatAsState(
        targetValue = if (isLyricsMode) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 360f),
        label = "lyricsMorphProgress"
    )

    // Favorite heart elastic pop
    val heartScale = remember { Animatable(1f) }
    LaunchedEffect(isFavorite) {
        heartScale.snapTo(0.68f)
        heartScale.animateTo(
            targetValue = 1f,
            animationSpec = BusicMotion.bouncySpring(dampingRatio = 0.32f, stiffness = 540f)
        )
    }
    val heartTint by animateColorAsState(
        targetValue = if (isFavorite) QuickFavoritesAccent else fgColor,
        animationSpec = BusicMotion.snappySpring(0.85f, 400f),
        label = "heartTint"
    )

    val isDraggingDown by remember { derivedStateOf { dragOffsetY.value > 4f } }
    val sheetCornerState = animateDpAsState(
        targetValue = if (isDraggingDown) 28.dp else 0.dp,
        animationSpec = BusicMotion.snappySpring(dampingRatio = 1f, stiffness = 450f),
        label = "dragCorner"
    )

    val nonSharedControlModifier = with(sharedTransitionScope) {
        with(animatedVisibilityScope) {
            Modifier
                .renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                .animateEnterExit(
                    enter = fadeIn(tween(180, delayMillis = 100)),
                    exit = fadeOut(tween(60))
                )
        }
    }

    // Reusable vertical swipe-down dismiss gesture:
    // Full-screen in Cover Mode; scoped to Top Header + Mini Header + Bottom Bar in Lyrics Mode so LazyColumn never conflicts.
    val swipeDismissModifier = Modifier.pointerInput(Unit) {
        detectVerticalDragGestures(
            onVerticalDrag = { _, dragAmount ->
                val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                scope.launch { dragOffsetY.snapTo(next) }
            },
            onDragEnd = {
                scope.launch {
                    if (dragOffsetY.value > dismissThresholdPx) {
                        onClose()
                    } else {
                        dragOffsetY.animateTo(
                            targetValue = 0f,
                            animationSpec = BusicMotion.bouncySpring(
                                dampingRatio = 0.56f,
                                stiffness = 440f
                            )
                        )
                    }
                }
            },
            onDragCancel = {
                scope.launch {
                    dragOffsetY.animateTo(
                        targetValue = 0f,
                        animationSpec = BusicMotion.bouncySpring(0.56f, 440f)
                    )
                }
            }
        )
    }

    with(sharedTransitionScope) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                // Offset applied on root container so swipe-down collapse starts directly from finger release position
                .offset { IntOffset(0, dragOffsetY.value.roundToInt().coerceAtLeast(0)) }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                )
                .then(if (!isLyricsMode) swipeDismissModifier else Modifier)
        ) {
            // Sibling Layer (z = 0): Shared Solid / Ambient Surface Background
            Box(
                modifier = Modifier
                    .sharedBounds(
                        sharedContentState = rememberSharedContentState(BusicPlayerSharedKeys.SURFACE),
                        animatedVisibilityScope = animatedVisibilityScope,
                        enter = fadeIn(tween(70)),
                        exit = fadeOut(tween(170, delayMillis = 40)),
                        boundsTransform = BusicMotion.sharedSurfaceTransform,
                        resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                        zIndexInOverlay = 0f
                    )
                    .matchParentSize()
                    .graphicsLayer {
                        shape = PlayerSurfaceMorphShape(
                            expandProgress = expandProgressProvider(),
                            dragCornerDp = sheetCornerState.value.coerceAtLeast(0.dp)
                        )
                        clip = true
                    }
                    .background(MiuixTheme.colorScheme.surface)
            ) {
                AnimatedVisibility(
                    visible = isAmbient,
                    enter = fadeIn(tween(380)),
                    exit = fadeOut(tween(320)),
                    modifier = Modifier.fillMaxSize()
                ) {
                    NowPlayingAmbientBackdrop(
                        track = track,
                        isPlaying = playback.isPlaying && !sharedTransitionScope.isTransitionActive,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }

            // Sibling Layer (z = 1 non-shared controls, z = 2 shared artwork/title/play button)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Top Chrome (always accepts swipe-down dismiss even in Lyrics Mode)
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isLyricsMode) swipeDismissModifier else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Subtle iOS Sheet Grabber Handle (swipe down or tap to collapse)
                    Box(
                        modifier = nonSharedControlModifier
                            .bouncyClickable(pressedScale = 0.88f, onClick = onClose)
                            .padding(horizontal = 24.dp, vertical = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(40.dp)
                                .height(4.5.dp)
                                .clip(CircleShape)
                                .background(grabberColor)
                        )
                    }

                    // Top Controls Row: Centered Segmented Cover/Lyrics Switch | Sleep Timer
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(40.dp)
                            .then(nonSharedControlModifier)
                    ) {
                        Box(modifier = Modifier.align(Alignment.Center)) {
                            CoverLyricsTopPillSwitch(
                                isLyricsMode = isLyricsMode,
                                pillBgColor = pillBgColor,
                                pillActiveColor = pillActiveColor,
                                activeTextColor = fgColor,
                                inactiveTextColor = subFgColor,
                                onSelect = onSetLyricsMode
                            )
                        }

                        Row(
                            modifier = Modifier.align(Alignment.CenterEnd),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (sleepTimer.isActive) {
                                Text(
                                    text = sleepTimer.badgeText,
                                    style = MiuixTheme.textStyles.footnote1,
                                    color = activeAccentColor,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .bouncyClickable(pressedScale = 0.82f, onClick = onOpenSleepTimer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Timer,
                                    contentDescription = "定时关闭",
                                    tint = if (sleepTimer.isActive) activeAccentColor else fgColor
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Unified Middle Morph Stage: Seamlessly morphs Cover Artwork + Title/Artist into Lyrics Mini-Header
                val coverInset by animateDpAsState(
                    targetValue = if (playback.isPlaying) 6.dp else 24.dp,
                    animationSpec = BusicMotion.bouncySpring(dampingRatio = 0.50f, stiffness = 360f),
                    label = "nowPlayingCoverInset"
                )
                val showCoverPreview = lyricsSettings.showCoverPreviewLyric

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                ) {
                    val stageW = maxWidth
                    val stageH = maxHeight
                    val p = lyricsMorphProgress.coerceIn(0f, 1f)

                    // Cover-mode geometry (p = 0f)
                    val formatPillH = 26.dp
                    val metaRowH = 56.dp
                    val previewSlotH = if (showCoverPreview) 36.dp else 0.dp
                    val bottomReserved = metaRowH + previewSlotH + 14.dp
                    val availArtH = (stageH - formatPillH - bottomReserved).coerceAtLeast(136.dp)
                    val maxCoverSquare = minOf(stageW * 0.87f, availArtH).coerceAtLeast(124.dp)
                    val coverSize0 = (maxCoverSquare - coverInset * 2).coerceAtLeast(112.dp)
                    val coverX0 = (stageW - coverSize0) / 2f
                    val coverY0 = formatPillH + ((availArtH - coverSize0) / 2f).coerceAtLeast(4.dp)

                    // Lyrics-mode Mini-Header geometry (p = 1f)
                    val miniHeaderH = 58.dp
                    val coverSize1 = 48.dp
                    val coverX1 = 0.dp
                    val coverY1 = 5.dp

                    val artSize = lerp(coverSize0, coverSize1, p)
                    val artX = lerp(coverX0, coverX1, p)
                    val artY = lerp(coverY0, coverY1, p)
                    val artCornerDp = lerp(28.dp, 12.dp, p)
                    val artShadowDp = lerp(
                        if (playback.isPlaying) 22.dp else 4.dp,
                        4.dp,
                        p
                    )

                    val metaY0 = (stageH - metaRowH).coerceAtLeast(coverY0 + coverSize0 + 8.dp)
                    val metaY1 = 7.dp
                    val metaX = lerp(0.dp, 60.dp, p)
                    val metaY = lerp(metaY0, metaY1, p)
                    val metaW = lerp(
                        (stageW - 126.dp).coerceAtLeast(120.dp),
                        (stageW - 108.dp).coerceAtLeast(120.dp),
                        p
                    )
                    val titleSizeSp = (22f + (16f - 22f) * p).sp
                    val subSizeSp = (14f + (12f - 14f) * p).sp

                    val heartX = (stageW - 40.dp).coerceAtLeast(0.dp)
                    val heartY = lerp(metaY0 + 6.dp, 9.dp, p)

                    val coverOnlyAlpha = (1f - p * 2.2f).coerceIn(0f, 1f)
                    val lyricsStageAlpha = ((p - 0.18f) / 0.82f).coerceIn(0f, 1f)

                    // 1. Subtle Source/Format Pill + Real-time Vocal/Accompaniment Stem Pill (Cover mode only)
                    if (coverOnlyAlpha > 0.01f) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .then(nonSharedControlModifier)
                                .graphicsLayer { alpha = coverOnlyAlpha },
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(pillBgColor)
                                    .padding(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = "${track.source.shortLabel} · ${track.formatBadge}",
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.SemiBold,
                                    color = subFgColor
                                )
                            }

                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(
                                        if (stemConfig.enabled) activeAccentColor.copy(alpha = 0.22f) else pillBgColor
                                    )
                                    .bouncyClickable(pressedScale = 0.88f, onClick = onOpenStemMixer)
                                    .padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = BusicIcons.StemMix,
                                    contentDescription = "实时分轨",
                                    tint = if (stemConfig.enabled) activeAccentColor else fgColor,
                                    modifier = Modifier.size(13.dp)
                                )
                                Text(
                                    text = if (stemConfig.enabled) "分轨 · ${stemConfig.badgeLabel}" else "分轨",
                                    style = MiuixTheme.textStyles.footnote1,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (stemConfig.enabled) activeAccentColor else subFgColor
                                )
                            }
                        }
                    }

                    // 2. Lyrics Mode Interactive Stage (below Mini-Header)
                    if (isLyricsMode || p > 0.02f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = miniHeaderH + 4.dp)
                                .then(nonSharedControlModifier)
                                .graphicsLayer {
                                    alpha = lyricsStageAlpha
                                    translationY = (1f - lyricsStageAlpha) * 24.dp.toPx()
                                }
                        ) {
                            NowPlayingLyricsStage(
                                track = track,
                                lyricsState = lyricsState,
                                settings = lyricsSettings,
                                stemConfig = stemConfig,
                                lyricOffsetMs = lyricOffsetMs,
                                isPlaying = playback.isPlaying,
                                isAmbient = isAmbient,
                                playbackProgress = playbackProgress,
                                onSeekTo = onSeekTo,
                                onCycleSecondaryMode = onCycleLyricSecondaryMode,
                                onOpenStemMixer = onOpenStemMixer,
                                onOpenSettingsSheet = { onSetLyricsSettingsSheetOpen(true) },
                                onOpenMatchSheet = { onSetLyricsMatchSheetOpen(true) },
                                onReloadLyrics = onReloadLyrics
                            )
                        }
                    }

                    // 3. Cover-only Single-Line Live Preview Lyric
                    if (showCoverPreview && coverOnlyAlpha > 0.01f) {
                        val previewY = (metaY0 - previewSlotH - 4.dp).coerceAtLeast(coverY0 + coverSize0)
                        Box(
                            modifier = Modifier
                                .offset(x = 0.dp, y = previewY)
                                .fillMaxWidth()
                                .then(nonSharedControlModifier)
                                .graphicsLayer { alpha = coverOnlyAlpha }
                        ) {
                            CoverSingleLineLyricPreview(
                                track = track,
                                lyricsState = lyricsState,
                                playbackProgress = playbackProgress,
                                lyricOffsetMs = lyricOffsetMs,
                                textColor = subFgColor,
                                onOpenLyrics = { onSetLyricsMode(true) }
                            )
                        }
                    }

                    // 4. Mini-header Swipe-Dismiss Hit Zone when in Lyrics Mode
                    if (isLyricsMode) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(miniHeaderH)
                                .then(swipeDismissModifier)
                        )
                    }

                    // 5. Single Shared Album Artwork (morphs cleanly between Cover & Lyrics Mini-Header & Mini-Dock!)
                    Box(
                        modifier = Modifier
                            .offset(x = artX, y = artY)
                            .size(artSize)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                onSetLyricsMode(!isLyricsMode)
                            }
                    ) {
                        AnimatedContent(
                            targetState = track,
                            transitionSpec = {
                                (slideInHorizontally(BusicMotion.bouncySpring(0.72f, 380f)) { it / 4 } +
                                    scaleIn(BusicMotion.bouncySpring(0.68f, 380f), initialScale = 0.90f) +
                                    fadeIn(tween(200)))
                                    .togetherWith(
                                        slideOutHorizontally { -it / 4 } +
                                            scaleOut(tween(150), targetScale = 0.90f) +
                                            fadeOut(tween(140))
                                    )
                            },
                            label = "nowPlayingArtworkSwitch"
                        ) { displayTrack ->
                            SharedPlayerArtwork(
                                track = displayTrack,
                                expandProgressProvider = expandProgressProvider,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                restingShadowElevation = artShadowDp,
                                placeholderIconSize = lerp(48.dp, 20.dp, p),
                                fullCornerDp = artCornerDp,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    // 6. Single Shared Track Meta (morphs cleanly between Cover Bottom & Lyrics Mini-Header & Mini-Dock!)
                    Box(
                        modifier = Modifier
                            .offset(x = metaX, y = metaY)
                            .width(metaW)
                            .then(
                                if (isLyricsMode) {
                                    Modifier.clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { onSetLyricsMode(false) }
                                } else {
                                    Modifier
                                }
                            )
                    ) {
                        SharedPlayerTrackMeta(
                            trackId = track.id,
                            title = track.title,
                            subtitle = "${track.artist} · ${track.album}",
                            titleStyle = MiuixTheme.textStyles.title2.copy(
                                fontSize = titleSizeSp,
                                lineHeight = (titleSizeSp.value * 1.24f).sp,
                                fontWeight = FontWeight.Bold
                            ),
                            subtitleStyle = MiuixTheme.textStyles.body2.copy(
                                fontSize = subSizeSp,
                                lineHeight = (subSizeSp.value * 1.3f).sp
                            ),
                            titleColor = fgColor,
                            subtitleColor = subFgColor,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            spacing = lerp(4.dp, 2.dp, p),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    // 7. Cover-only Action Icons (+ Playlist & Lyrics Shortcut)
                    if (coverOnlyAlpha > 0.01f) {
                        Row(
                            modifier = Modifier
                                .offset(x = (stageW - 124.dp).coerceAtLeast(0.dp), y = metaY0 + 6.dp)
                                .then(nonSharedControlModifier)
                                .graphicsLayer { alpha = coverOnlyAlpha },
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .bouncyClickable(pressedScale = 0.80f) { onAddToPlaylist(track) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Add,
                                    contentDescription = "添加到歌单",
                                    tint = fgColor
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .bouncyClickable(pressedScale = 0.80f) { onSetLyricsMode(true) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Lyrics,
                                    contentDescription = "查看歌词",
                                    tint = fgColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    // 8. Persistent Favorite Heart (glides smoothly from Cover Action Row up into Lyrics Mini-Header!)
                    Box(
                        modifier = Modifier
                            .offset(x = heartX, y = heartY)
                            .then(nonSharedControlModifier)
                            .size(40.dp)
                            .bouncyClickable(pressedScale = 0.78f, onClick = onToggleFavorite),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isFavorite) {
                                BusicIcons.FavoritesFill
                            } else {
                                BusicIcons.Favorites
                            },
                            contentDescription = if (isFavorite) "取消喜欢" else "喜欢",
                            tint = heartTint,
                            modifier = Modifier.graphicsLayer {
                                scaleX = heartScale.value
                                scaleY = heartScale.value
                            }
                        )
                    }
                }

                if (playback.errorMessage != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "无法播放当前音源（${playback.errorMessage}）",
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (isAmbient) Color(0xFFFF8A8A) else MiuixTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(nonSharedControlModifier)
                    )
                }

                // Bottom Controls Container (accepts swipe-down dismiss in Lyrics mode too)
                val useCompactTransport = isLyricsMode &&
                    lyricsSettings.bottomControlStyle == LyricBottomControlStyle.COMPACT

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(if (isLyricsMode) swipeDismissModifier else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(modifier = Modifier.height(if (useCompactTransport) 8.dp else 14.dp))

                    // Isolated Slider Scrubber & Timestamps (only this leaf recomposes on 300ms progress ticks)
                    NowPlayingScrubber(
                        trackId = track.id,
                        playbackProgress = playbackProgress,
                        isAmbient = isAmbient,
                        timestampColor = subFgColor,
                        onSeekTo = onSeekTo,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(nonSharedControlModifier)
                    )

                    Spacer(modifier = Modifier.height(if (useCompactTransport) 10.dp else 18.dp))

                    // Primary Transport Controls (Center Play/Pause Button Reused via Shared Element)
                    val playBtnSize by animateDpAsState(
                        targetValue = if (useCompactTransport) 52.dp else 68.dp,
                        animationSpec = BusicMotion.snappySpring(0.82f, 420f),
                        label = "playBtnSize"
                    )
                    val playIconSize by animateDpAsState(
                        targetValue = if (useCompactTransport) 24.dp else 30.dp,
                        animationSpec = BusicMotion.snappySpring(0.82f, 420f),
                        label = "playIconSize"
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = if (useCompactTransport) {
                            Arrangement.spacedBy(28.dp, Alignment.CenterHorizontally)
                        } else {
                            Arrangement.SpaceBetween
                        }
                    ) {
                        if (!useCompactTransport) {
                            Box(
                                modifier = nonSharedControlModifier
                                    .size(44.dp)
                                    .bouncyClickable(pressedScale = 0.78f, onClick = onCyclePlayMode),
                                contentAlignment = Alignment.Center
                            ) {
                                AnimatedContent(
                                    targetState = playback.playMode,
                                    transitionSpec = {
                                        (scaleIn(BusicMotion.bouncySpring(0.45f, 520f), initialScale = 0.6f) + fadeIn(tween(120)))
                                            .togetherWith(scaleOut(tween(100), targetScale = 0.6f) + fadeOut(tween(100)))
                                    },
                                    label = "playModeIcon"
                                ) { mode ->
                                    val modeIcon = when (mode) {
                                        PlayMode.ORDER -> BusicIcons.RepeatAll
                                        PlayMode.SHUFFLE -> BusicIcons.Shuffle
                                        PlayMode.SINGLE -> BusicIcons.RepeatOne
                                    }
                                    Icon(
                                        imageVector = modeIcon,
                                        contentDescription = mode.label,
                                        tint = fgColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        Box(
                            modifier = nonSharedControlModifier
                                .size(if (useCompactTransport) 44.dp else 52.dp)
                                .bouncyClickable(pressedScale = 0.78f, onClick = onSkipPrevious),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = BusicIcons.SkipPrevious,
                                contentDescription = "上一首",
                                tint = fgColor,
                                modifier = Modifier.size(if (useCompactTransport) 26.dp else 32.dp)
                            )
                        }

                        SharedPlayerPlayButton(
                            isPlaying = playback.isPlaying,
                            buttonSize = playBtnSize,
                            iconSize = playIconSize,
                            onClick = onTogglePlay,
                            sharedTransitionScope = sharedTransitionScope,
                            animatedVisibilityScope = animatedVisibilityScope,
                            enableSharedElement = true,
                            restingShadowElevation = if (useCompactTransport) 6.dp else 10.dp,
                            pressedScale = 0.82f,
                            containerColor = playBtnContainerColor,
                            contentColor = playBtnContentColor
                        )

                        Box(
                            modifier = nonSharedControlModifier
                                .size(if (useCompactTransport) 44.dp else 52.dp)
                                .bouncyClickable(pressedScale = 0.78f, onClick = onSkipNext),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = BusicIcons.SkipNext,
                                contentDescription = "下一首",
                                tint = fgColor,
                                modifier = Modifier.size(if (useCompactTransport) 26.dp else 32.dp)
                            )
                        }

                        if (!useCompactTransport) {
                            Box(
                                modifier = nonSharedControlModifier
                                    .size(44.dp)
                                    .bouncyClickable(pressedScale = 0.78f) { onSetQueueOpen(true) },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Playlist,
                                    contentDescription = "播放队列",
                                    tint = fgColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))
                }
            }
        }
    }

    // Defer GlassBottomSheet compositions until actually opened
    var hasOpenedQueue by remember { mutableStateOf(false) }
    if (isQueueOpen) hasOpenedQueue = true

    if (hasOpenedQueue || isQueueOpen) {
        GlassBottomSheet(
            show = isQueueOpen,
            backdrop = modalBackdrop,
            progressiveBlur = false,
            title = "当前播放队列 (${playback.queue.size})",
            onDismissRequest = { onSetQueueOpen(false) }
        ) { sheetPadding ->
            if (playback.queue.isEmpty()) {
                Text(
                    text = "当前队列为空",
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier
                        .padding(sheetPadding)
                        .padding(vertical = 24.dp)
                )
            } else {
                val queueCount = playback.queue.size
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 400.dp)
                        .overScrollVertical(),
                    contentPadding = rememberExtraPaddingValues(
                        base = sheetPadding,
                        extraTop = 4.dp,
                        extraBottom = 16.dp
                    )
                ) {
                    itemsIndexed(
                        items = playback.queue,
                        key = { index, item -> "${index}_${item.id}" },
                        contentType = { _, _ -> "queueRow" }
                    ) { index, item ->
                        val isCurrent = index == playback.currentIndex
                        val rowShape = groupedCardShape(index, queueCount)
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(rowShape)
                                .background(MiuixTheme.colorScheme.surfaceContainer)
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onJumpQueueIndex(index) }
                                    .padding(start = 16.dp, end = 8.dp, top = 11.dp, bottom = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                if (isCurrent) {
                                    MiniEqualizerBars(
                                        isPlaying = playback.isPlaying,
                                        barColor = MiuixTheme.colorScheme.primary
                                    )
                                } else {
                                    Text(
                                        text = "${index + 1}",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                    )
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.title,
                                        style = MiuixTheme.textStyles.body1,
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Normal,
                                        color = if (isCurrent) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${item.artist} · ${item.formatBadge}",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                IconButton(
                                    onClick = { onRemoveQueueIndex(index) },
                                    minWidth = 32.dp,
                                    minHeight = 32.dp
                                ) {
                                    Icon(
                                        imageVector = BusicIcons.Close,
                                        contentDescription = "移出队列",
                                        tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    var hasOpenedLyricsSettings by remember { mutableStateOf(false) }
    if (isLyricsSettingsSheetOpen) hasOpenedLyricsSettings = true
    if (hasOpenedLyricsSettings || isLyricsSettingsSheetOpen) {
        LyricsSettingsBottomSheet(
            show = isLyricsSettingsSheetOpen,
            backdrop = modalBackdrop,
            settings = lyricsSettings,
            lyricsState = lyricsState,
            offsetMs = lyricOffsetMs,
            hasManualBinding = manualBoundSongId != null,
            onDismiss = { onSetLyricsSettingsSheetOpen(false) },
            onAdjustOffset = onAdjustLyricOffset,
            onResetOffset = onResetLyricOffset,
            onUpdateSettings = onUpdateLyricsSettings,
            onOpenManualMatch = { onSetLyricsMatchSheetOpen(true) },
            onClearManualBinding = onClearManualLyricsBinding,
            onReloadLyrics = onReloadLyrics
        )
    }

    var hasOpenedLyricsMatch by remember { mutableStateOf(false) }
    if (isLyricsMatchSheetOpen) hasOpenedLyricsMatch = true
    if (hasOpenedLyricsMatch || isLyricsMatchSheetOpen) {
        LyricsMatchBottomSheet(
            show = isLyricsMatchSheetOpen,
            backdrop = modalBackdrop,
            currentTrack = track,
            searchResults = lyricSearchResults,
            isSearching = isSearchingLyrics,
            errorMessage = lyricSearchError,
            boundSongId = manualBoundSongId,
            onDismiss = { onSetLyricsMatchSheetOpen(false) },
            onSearch = onSearchLyricsCandidates,
            onSelectCandidate = onBindManualLyrics
        )
    }
}

@Composable
private fun CoverLyricsTopPillSwitch(
    isLyricsMode: Boolean,
    pillBgColor: Color,
    pillActiveColor: Color,
    activeTextColor: Color,
    inactiveTextColor: Color,
    onSelect: (Boolean) -> Unit
) {
    val tabWidth = 56.dp
    val innerPad = 3.dp
    val indicatorOffset by animateDpAsState(
        targetValue = if (isLyricsMode) tabWidth else 0.dp,
        animationSpec = BusicMotion.indicatorDpSpring(),
        label = "coverLyricsPillOffset"
    )

    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(pillBgColor)
            .padding(innerPad)
    ) {
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(tabWidth)
                .height(26.dp)
                .clip(CircleShape)
                .background(pillActiveColor)
        )

        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(tabWidth)
                    .height(26.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(false) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "封面",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = if (!isLyricsMode) FontWeight.Bold else FontWeight.Medium,
                    color = if (!isLyricsMode) activeTextColor else inactiveTextColor
                )
            }
            Box(
                modifier = Modifier
                    .width(tabWidth)
                    .height(26.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(true) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "歌词",
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = if (isLyricsMode) FontWeight.Bold else FontWeight.Medium,
                    color = if (isLyricsMode) activeTextColor else inactiveTextColor
                )
            }
        }
    }
}

@Composable
private fun NowPlayingScrubber(
    trackId: String,
    playbackProgress: StateFlow<PlaybackProgress>,
    isAmbient: Boolean,
    timestampColor: Color,
    onSeekTo: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    val progressState by playbackProgress.collectAsStateWithLifecycle()
    var isDraggingSlider by remember(trackId) { mutableStateOf(false) }
    var dragFraction by remember(trackId) { mutableFloatStateOf(progressState.progress) }
    val displayFraction = if (isDraggingSlider) dragFraction else progressState.progress
    val displayPositionMs = if (isDraggingSlider) {
        (dragFraction * progressState.durationMs).toLong()
    } else {
        progressState.positionMs
    }

    val sliderColors = if (isAmbient) {
        SliderDefaults.sliderColors(
            foregroundColor = Color.White,
            backgroundColor = Color.White.copy(alpha = 0.24f),
            thumbColor = Color.White
        )
    } else {
        SliderDefaults.sliderColors()
    }

    Column(modifier = modifier) {
        Slider(
            value = displayFraction,
            onValueChange = { fraction ->
                isDraggingSlider = true
                dragFraction = fraction
            },
            onValueChangeFinished = {
                isDraggingSlider = false
                if (progressState.durationMs > 0L) {
                    onSeekTo((dragFraction * progressState.durationMs).toLong())
                }
            },
            valueRange = 0f..1f,
            colors = sliderColors,
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(modifier = Modifier.height(6.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatDurationMs(displayPositionMs),
                style = MiuixTheme.textStyles.footnote1,
                color = timestampColor
            )
            Text(
                text = formatDurationMs(progressState.durationMs),
                style = MiuixTheme.textStyles.footnote1,
                color = timestampColor
            )
        }
    }
}
