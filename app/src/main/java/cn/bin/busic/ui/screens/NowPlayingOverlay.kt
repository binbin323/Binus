package cn.bin.busic.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.PlayMode
import cn.bin.busic.model.SleepTimerState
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
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Slider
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
    modalBackdrop: LayerBackdrop,
    expandProgressProvider: () -> Float,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onClose: () -> Unit,
    onTogglePlay: () -> Unit,
    onSkipPrevious: () -> Unit,
    onSkipNext: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onCyclePlayMode: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit,
    onOpenSleepTimer: () -> Unit,
    onSetQueueOpen: (Boolean) -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit
) {
    val track = playback.currentTrack ?: return
    BackHandler(onBack = onClose)

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }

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
        targetValue = if (isFavorite) QuickFavoritesAccent else MiuixTheme.colorScheme.onBackground,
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
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, dragAmount ->
                            val next = (dragOffsetY.value + dragAmount).coerceAtLeast(0f)
                            scope.launch { dragOffsetY.snapTo(next) }
                        },
                        onDragEnd = {
                            scope.launch {
                                if (dragOffsetY.value > dismissThresholdPx) {
                                    // Keep current dragOffsetY while exiting so shared elements morph smoothly from here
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
        ) {
            // Sibling Layer (z = 0): Shared Solid Surface Background (corner morph deferred to GPU layer phase)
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
            )

            // Sibling Layer (z = 1 non-shared controls, z = 2 shared artwork/title/play button)
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Subtle iOS Sheet Grabber Handle
                Box(
                    modifier = nonSharedControlModifier
                        .padding(top = 2.dp, bottom = 8.dp)
                        .width(40.dp)
                        .height(4.5.dp)
                        .clip(CircleShape)
                        .background(MiuixTheme.colorScheme.onBackground.copy(alpha = 0.22f))
                )

                // Top Controls
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(nonSharedControlModifier),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .bouncyClickable(pressedScale = 0.82f, onClick = onClose),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = BusicIcons.ExpandMore,
                            contentDescription = "收起播放页",
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }

                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(MiuixTheme.colorScheme.surfaceContainer)
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "${track.source.shortLabel} · ${track.formatBadge}",
                            style = MiuixTheme.textStyles.footnote1,
                            fontWeight = FontWeight.SemiBold,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (sleepTimer.isActive) {
                            Text(
                                text = sleepTimer.badgeText,
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.primary,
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
                                tint = if (sleepTimer.isActive) {
                                    MiuixTheme.colorScheme.primary
                                } else {
                                    MiuixTheme.colorScheme.onBackground
                                }
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.weight(0.55f))

                // Reused Shared Album Artwork with isolated Play/Pause Elastic Breath & Track Slide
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
                    NowPlayingArtworkBreathSlot(
                        track = displayTrack,
                        isPlaying = playback.isPlaying,
                        expandProgressProvider = expandProgressProvider,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope
                    )
                }

                Spacer(modifier = Modifier.weight(0.65f))

                // Reused Shared Title/Artist & Bouncy Action Buttons
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    SharedPlayerTrackMeta(
                        trackId = track.id,
                        title = track.title,
                        subtitle = "${track.artist} · ${track.album}",
                        titleStyle = MiuixTheme.textStyles.title2.copy(fontWeight = FontWeight.Bold),
                        subtitleStyle = MiuixTheme.textStyles.body2,
                        titleColor = MiuixTheme.colorScheme.onBackground,
                        subtitleColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        spacing = 4.dp,
                        modifier = Modifier.weight(1f)
                    )

                    Row(
                        modifier = nonSharedControlModifier,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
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
                                tint = MiuixTheme.colorScheme.onBackground
                            )
                        }
                        Box(
                            modifier = Modifier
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
                }

                if (playback.errorMessage != null) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "无法播放当前音源（${playback.errorMessage}）",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(nonSharedControlModifier)
                    )
                }

                Spacer(modifier = Modifier.height(18.dp))

                // Isolated Slider Scrubber & Timestamps (only this leaf recomposes on 300ms progress ticks)
                NowPlayingScrubber(
                    trackId = track.id,
                    playbackProgress = playbackProgress,
                    onSeekTo = onSeekTo,
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(nonSharedControlModifier)
                )

                Spacer(modifier = Modifier.height(20.dp))

                // Q-Bouncy Primary Transport Controls (Center Play/Pause Button Reused via Shared Element)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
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
                                tint = MiuixTheme.colorScheme.onBackground,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    Box(
                        modifier = nonSharedControlModifier
                            .size(52.dp)
                            .bouncyClickable(pressedScale = 0.78f, onClick = onSkipPrevious),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = BusicIcons.SkipPrevious,
                            contentDescription = "上一首",
                            tint = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    SharedPlayerPlayButton(
                        isPlaying = playback.isPlaying,
                        buttonSize = 68.dp,
                        iconSize = 30.dp,
                        onClick = onTogglePlay,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        enableSharedElement = true,
                        restingShadowElevation = 10.dp,
                        pressedScale = 0.82f
                    )

                    Box(
                        modifier = nonSharedControlModifier
                            .size(52.dp)
                            .bouncyClickable(pressedScale = 0.78f, onClick = onSkipNext),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = BusicIcons.SkipNext,
                            contentDescription = "下一首",
                            tint = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.size(32.dp)
                        )
                    }

                    Box(
                        modifier = nonSharedControlModifier
                            .size(44.dp)
                            .bouncyClickable(pressedScale = 0.78f) { onSetQueueOpen(true) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = BusicIcons.Playlist,
                            contentDescription = "播放队列",
                            tint = MiuixTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Text(
                    text = "${playback.playMode.label} · 队列 ${playback.queue.size} 首",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = nonSharedControlModifier
                )

                Spacer(modifier = Modifier.height(10.dp))
            }
        }
    }

    // Defer GlassBottomSheet composition until the user actually opens the queue sheet
    var hasOpenedQueue by remember { mutableStateOf(false) }
    if (isQueueOpen) hasOpenedQueue = true

    if (hasOpenedQueue || isQueueOpen) {
        // Live Playback Queue Glass Bottom Sheet (Miuix 0.9.5 OS4 refractive glass + progressive blur header)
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
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun NowPlayingArtworkBreathSlot(
    track: AudioTrack,
    isPlaying: Boolean,
    expandProgressProvider: () -> Float,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope
) {
    val coverInset by animateDpAsState(
        targetValue = if (isPlaying) 6.dp else 26.dp,
        animationSpec = BusicMotion.bouncySpring(dampingRatio = 0.50f, stiffness = 360f),
        label = "nowPlayingCoverInset"
    )
    Box(
        modifier = Modifier
            .fillMaxWidth(0.87f)
            .aspectRatio(1f)
            .padding(coverInset.coerceAtLeast(0.dp)),
        contentAlignment = Alignment.Center
    ) {
        SharedPlayerArtwork(
            track = track,
            expandProgressProvider = expandProgressProvider,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            restingShadowElevation = if (isPlaying) 22.dp else 4.dp,
            placeholderIconSize = 48.dp,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun NowPlayingScrubber(
    trackId: String,
    playbackProgress: StateFlow<PlaybackProgress>,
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
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Text(
                text = formatDurationMs(progressState.durationMs),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }
    }
}
