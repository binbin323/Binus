package cn.bin.busic.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.bin.busic.R
import cn.bin.busic.data.AlbumArtCache
import cn.bin.busic.i18n.formatTrackCountLabel
import cn.bin.busic.i18n.localizedAlbum
import cn.bin.busic.i18n.localizedArtist
import cn.bin.busic.model.AlbumGroup
import cn.bin.busic.model.ArtworkPalette
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.BusicBottomTab
import cn.bin.busic.model.TrackSource
import cn.bin.busic.playback.PlaybackProgress
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.motion.BusicMotion
import cn.bin.busic.ui.motion.BusicPlayerSharedKeys
import cn.bin.busic.ui.motion.PlayerArtworkMorphShape
import cn.bin.busic.ui.motion.PlayerSurfaceMorphShape
import cn.bin.busic.ui.motion.bouncyClickable
import cn.bin.busic.ui.theme.NeteaseAccent
import cn.bin.busic.ui.theme.QqMusicAccent
import cn.bin.busic.ui.theme.QuickCloudAccent
import kotlinx.coroutines.flow.StateFlow
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.glass
import top.yukonga.miuix.kmp.glass.glassShadow
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.PressFeedbackType

private val RowArtworkShape = RoundedCornerShape(11.dp)
private val ShelfArtworkShape = RoundedCornerShape(15.dp)
private val FormatBadgeShape = RoundedCornerShape(5.dp)
private val MiniPlayerDockHeight = 56.dp
internal val MiniPlayerDockVerticalPadding = 4.dp
internal val MiniPlayerDockContentPadding = MiniPlayerDockHeight + MiniPlayerDockVerticalPadding * 2 + 8.dp

private class ExtraPaddingValues(
    private val base: PaddingValues,
    private val extraTop: Dp,
    private val extraBottom: Dp
) : PaddingValues {
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp =
        base.calculateLeftPadding(layoutDirection)

    override fun calculateTopPadding(): Dp = base.calculateTopPadding() + extraTop

    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp =
        base.calculateRightPadding(layoutDirection)

    override fun calculateBottomPadding(): Dp = base.calculateBottomPadding() + extraBottom
}

/**
 * Wraps Miuix Scaffold's mutable innerPadding without reading calculateTopPadding() in composition,
 * preventing per-frame full-screen recomposition while collapsing/expanding GlassTopAppBar.
 */
@Composable
fun rememberExtraPaddingValues(
    base: PaddingValues,
    extraTop: Dp = 0.dp,
    extraBottom: Dp = 0.dp
): PaddingValues = remember(base, extraTop, extraBottom) {
    ExtraPaddingValues(base, extraTop, extraBottom)
}

@Composable
fun TrackArtwork(
    trackUri: String?,
    albumArtUri: String?,
    palette: ArtworkPalette,
    cornerRadius: Dp,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    placeholderIconSize: Dp = 20.dp,
    maxSizePx: Int = 256
) {
    val context = LocalContext.current
    var bitmap by remember(trackUri, albumArtUri, maxSizePx) {
        mutableStateOf(AlbumArtCache.getCached(trackUri, albumArtUri, maxSizePx))
    }

    if (bitmap == null && (!trackUri.isNullOrBlank() || !albumArtUri.isNullOrBlank())) {
        LaunchedEffect(trackUri, albumArtUri, maxSizePx) {
            bitmap = AlbumArtCache.load(context, trackUri.orEmpty(), albumArtUri, maxSizePx)
        }
    }

    val containerModifier = when {
        cornerRadius <= 0.dp -> modifier
        cornerRadius == 11.dp -> modifier.clip(RowArtworkShape)
        cornerRadius == 15.dp -> modifier.clip(ShelfArtworkShape)
        else -> modifier.clip(remember(cornerRadius) { RoundedCornerShape(cornerRadius) })
    }

    Box(modifier = containerModifier) {
        val loaded = bitmap
        if (loaded != null) {
            Image(
                bitmap = loaded,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            val gradientColors = remember(palette) {
                listOf(palette.start, palette.mid, palette.end)
            }
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawRect(
                    brush = Brush.linearGradient(
                        colors = gradientColors,
                        start = Offset.Zero,
                        end = Offset(size.width, size.height)
                    )
                )
                drawCircle(
                    color = palette.accent.copy(alpha = 0.50f),
                    radius = size.minDimension * 0.34f,
                    center = Offset(size.width * 0.76f, size.height * 0.24f)
                )
                drawCircle(
                    color = Color.Black.copy(alpha = 0.22f),
                    radius = size.minDimension * 0.44f,
                    center = Offset(size.width * 0.22f, size.height * 0.86f)
                )
            }
            Icon(
                imageVector = BusicIcons.Music,
                contentDescription = null,
                tint = Color.White.copy(alpha = 0.72f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(placeholderIconSize)
            )
        }

        if (badgeText != null) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(8.dp)
                    .clip(CircleShape)
                    .background(Color(0xA6101218))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = badgeText,
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun QuickEntryTile(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accentColor: Color,
    highlighted: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bgColor = if (highlighted) {
        MiuixTheme.colorScheme.primary.copy(alpha = 0.10f)
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.defaultColors(
            color = bgColor,
            contentColor = MiuixTheme.colorScheme.onSurface
        ),
        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 14.dp),
        pressFeedbackType = PressFeedbackType.Sink,
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RowArtworkShape)
                    .background(accentColor.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(18.dp)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = title,
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun TrackListRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isPlaying: Boolean,
    onClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    showOnlineSource: Boolean = false
) {
    val titleColor = if (isCurrent) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onSurface
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TrackArtwork(
            trackUri = track.uri,
            albumArtUri = track.albumArtUri,
            palette = track.palette,
            cornerRadius = 11.dp,
            maxSizePx = 192,
            modifier = Modifier.size(46.dp)
        )

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = track.title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val badgeBg = when {
                    track.source == TrackSource.LOCAL -> MiuixTheme.colorScheme.primary.copy(alpha = 0.12f)
                    track.source == TrackSource.NETEASE && track.formatBadge == "VIP" ->
                        QuickCloudAccent.copy(alpha = 0.15f)
                    track.source == TrackSource.NETEASE -> NeteaseAccent.copy(alpha = 0.12f)
                    track.source == TrackSource.QQ_MUSIC -> QqMusicAccent.copy(alpha = 0.12f)
                    else -> MiuixTheme.colorScheme.secondaryContainer
                }
                val badgeFg = when {
                    track.source == TrackSource.LOCAL -> MiuixTheme.colorScheme.primary
                    track.source == TrackSource.NETEASE && track.formatBadge == "VIP" -> QuickCloudAccent
                    track.source == TrackSource.NETEASE -> NeteaseAccent
                    track.source == TrackSource.QQ_MUSIC -> QqMusicAccent
                    else -> MiuixTheme.colorScheme.onSecondaryContainer
                }
                if (!showOnlineSource) Box(
                    modifier = Modifier
                        .clip(FormatBadgeShape)
                        .background(badgeBg)
                        .padding(horizontal = 5.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = track.localizedFormatBadge(),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = badgeFg
                    )
                }

                Text(
                    text = track.localizedSubtitleText(),
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        if (showOnlineSource) {
            track.source.onlineBadge?.let { label ->
                val color = if (track.source == TrackSource.QQ_MUSIC) QqMusicAccent else NeteaseAccent
                Text(label, style = MiuixTheme.textStyles.footnote1, color = color,
                    modifier = Modifier.clip(FormatBadgeShape).background(color.copy(alpha = 0.12f))
                        .padding(horizontal = 6.dp, vertical = 2.dp))
            }
        }
        if (isCurrent) {
            MiniEqualizerBars(
                isPlaying = isPlaying,
                barColor = MiuixTheme.colorScheme.primary
            )
        } else if (track.durationMs > 0L) {
            Text(
                text = track.durationText,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .clickable(onClick = onMoreClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = BusicIcons.More,
                contentDescription = stringResource(R.string.common_more_actions),
                tint = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private val GroupedCardSingleShape = RoundedCornerShape(16.dp)
private val GroupedCardTopShape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
private val GroupedCardBottomShape = RoundedCornerShape(bottomStart = 16.dp, bottomEnd = 16.dp)
private val GroupedCardMiddleShape = RoundedCornerShape(0.dp)

fun groupedCardShape(index: Int, totalCount: Int): RoundedCornerShape = when {
    totalCount <= 1 -> GroupedCardSingleShape
    index == 0 -> GroupedCardTopShape
    index == totalCount - 1 -> GroupedCardBottomShape
    else -> GroupedCardMiddleShape
}

/**
 * True virtualized track list rendered as a seamless Miuix grouped card inside LazyColumn.
 * Only visible rows are composed/measured/drawn, eliminating multi-hundred-ms page-open freezes.
 */
fun LazyListScope.groupedTrackItems(
    tracks: List<AudioTrack>,
    currentTrackId: String?,
    isPlaying: Boolean,
    onTrackClick: (AudioTrack) -> Unit,
    onTrackMore: (AudioTrack) -> Unit,
    keyPrefix: String = "track",
    trailingAction: (@Composable (AudioTrack) -> Unit)? = null,
    showOnlineSource: Boolean = false
) {
    val count = tracks.size
    itemsIndexed(
        items = tracks,
        key = { _, track -> "${keyPrefix}_${track.id}" },
        contentType = { _, _ -> "groupedTrackRow" }
    ) { index, track ->
        val shape = groupedCardShape(index, count)
        val isCurrent = track.id == currentTrackId
        val rowPlaying = isCurrent && isPlaying
        val cardBg = MiuixTheme.colorScheme.surfaceContainer
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .then(if (shape === GroupedCardMiddleShape) Modifier else Modifier.clip(shape))
                .background(cardBg)
        ) {
            if (trailingAction == null) {
                TrackListRow(
                    track = track,
                    isCurrent = isCurrent,
                    isPlaying = rowPlaying,
                    onClick = { onTrackClick(track) },
                    onMoreClick = { onTrackMore(track) },
                    showOnlineSource = showOnlineSource
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackListRow(
                        track = track,
                        isCurrent = isCurrent,
                        isPlaying = rowPlaying,
                        onClick = { onTrackClick(track) },
                        onMoreClick = { onTrackMore(track) },
                        modifier = Modifier.weight(1f),
                        showOnlineSource = showOnlineSource
                    )
                    trailingAction(track)
                }
            }
        }
    }
}

@Composable
fun MiniEqualizerBars(
    isPlaying: Boolean,
    barColor: Color,
    modifier: Modifier = Modifier
) {
    // Only tick infinite animation when actually playing; draw directly in Canvas for zero layout/recomposition cost
    if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "eq")
        val h1 = transition.animateFloat(
            initialValue = 0.30f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(420, easing = LinearEasing), RepeatMode.Reverse),
            label = "eq1"
        )
        val h2 = transition.animateFloat(
            initialValue = 0.90f,
            targetValue = 0.28f,
            animationSpec = infiniteRepeatable(tween(520, easing = LinearEasing), RepeatMode.Reverse),
            label = "eq2"
        )
        val h3 = transition.animateFloat(
            initialValue = 0.45f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(tween(380, easing = LinearEasing), RepeatMode.Reverse),
            label = "eq3"
        )
        Canvas(modifier = modifier.size(width = 14.dp, height = 14.dp)) {
            val barW = 3.dp.toPx()
            val gap = 2.5.dp.toPx()
            val radius = CornerRadius(barW / 2f, barW / 2f)
            val f1 = h1.value
            val f2 = h2.value
            val f3 = h3.value
            drawRoundRect(
                color = barColor,
                topLeft = Offset(0f, size.height * (1f - f1)),
                size = Size(barW, size.height * f1),
                cornerRadius = radius
            )
            drawRoundRect(
                color = barColor,
                topLeft = Offset(barW + gap, size.height * (1f - f2)),
                size = Size(barW, size.height * f2),
                cornerRadius = radius
            )
            drawRoundRect(
                color = barColor,
                topLeft = Offset((barW + gap) * 2f, size.height * (1f - f3)),
                size = Size(barW, size.height * f3),
                cornerRadius = radius
            )
        }
    } else {
        Canvas(modifier = modifier.size(width = 14.dp, height = 14.dp)) {
            val barW = 3.dp.toPx()
            val gap = 2.5.dp.toPx()
            val radius = CornerRadius(barW / 2f, barW / 2f)
            val barH = size.height * 0.35f
            val top = size.height - barH
            for (i in 0..2) {
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset((barW + gap) * i, top),
                    size = Size(barW, barH),
                    cornerRadius = radius
                )
            }
        }
    }
}

@Composable
fun AlbumShelfTile(
    album: AlbumGroup,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.width(142.dp),
        insideMargin = PaddingValues(10.dp),
        pressFeedbackType = PressFeedbackType.None,
        onClick = onClick
    ) {
        val firstTrack = album.tracks.firstOrNull()
        TrackArtwork(
            trackUri = firstTrack?.uri,
            albumArtUri = album.albumArtUri,
            palette = album.palette,
            cornerRadius = 15.dp,
            badgeText = album.badge,
            modifier = Modifier
                .fillMaxWidth()
                .height(122.dp)
        )
        Spacer(modifier = Modifier.height(9.dp))
        Text(
            text = localizedAlbum(album.title),
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = stringResource(
                R.string.album_meta_tracks_artist,
                formatTrackCountLabel(album.tracks.size),
                localizedArtist(album.artist)
            ),
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun MediaShelfTile(
    title: String,
    subtitle: String,
    coverUrl: String?,
    palette: ArtworkPalette,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null
) {
    Card(
        modifier = modifier.width(142.dp),
        insideMargin = PaddingValues(10.dp),
        pressFeedbackType = PressFeedbackType.None,
        onClick = onClick
    ) {
        TrackArtwork(
            trackUri = null,
            albumArtUri = coverUrl,
            palette = palette,
            cornerRadius = 15.dp,
            badgeText = badgeText,
            modifier = Modifier
                .fillMaxWidth()
                .height(122.dp)
        )
        Spacer(modifier = Modifier.height(9.dp))
        Text(
            text = title,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.SemiBold,
            color = MiuixTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = subtitle,
            style = MiuixTheme.textStyles.footnote1,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun BusicCircularLoadingCard(
    message: String? = stringResource(R.string.common_loading),
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(horizontal = 18.dp, vertical = 28.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CircularProgressIndicator(
                progress = null,
                size = 30.dp,
                strokeWidth = 3.dp
            )
            if (!message.isNullOrBlank()) {
                Text(
                    text = message,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
fun ActionEmptyCard(
    title: String,
    description: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondaryClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        insideMargin = PaddingValues(18.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = title,
                style = MiuixTheme.textStyles.body1,
                fontWeight = FontWeight.SemiBold,
                color = MiuixTheme.colorScheme.onSurface
            )
            Text(
                text = description,
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            if (actionLabel != null && onActionClick != null) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onActionClick,
                        colors = ButtonDefaults.buttonColorsPrimary(),
                        cornerRadius = 12.dp,
                        minHeight = 38.dp,
                        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = actionLabel,
                            style = MiuixTheme.textStyles.button,
                            color = MiuixTheme.colorScheme.onPrimary,
                            fontSize = 13.sp
                        )
                    }
                    if (secondaryLabel != null && onSecondaryClick != null) {
                        Button(
                            onClick = onSecondaryClick,
                            colors = ButtonDefaults.buttonColors(),
                            cornerRadius = 12.dp,
                            minHeight = 38.dp,
                            insideMargin = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = secondaryLabel,
                                style = MiuixTheme.textStyles.button,
                                color = MiuixTheme.colorScheme.onSecondaryContainer,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SourceIconBadge(
    icon: ImageVector,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .padding(end = 12.dp)
            .size(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(18.dp)
        )
    }
}

/**
 * Reusable shared-element album artwork morphed seamlessly between the circular
 * Mini-Player disc and the full-screen rounded cover without placeholder flicker.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedPlayerArtwork(
    track: AudioTrack,
    expandProgressProvider: () -> Float,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    modifier: Modifier = Modifier,
    restingShadowElevation: Dp = 0.dp,
    placeholderIconSize: Dp = 20.dp,
    fullCornerDp: Dp = 28.dp
) {
    val animatedShadowState = animateDpAsState(
        targetValue = if (sharedTransitionScope.isTransitionActive) 0.dp else restingShadowElevation,
        animationSpec = if (sharedTransitionScope.isTransitionActive) {
            tween(durationMillis = 70)
        } else {
            tween(durationMillis = 260)
        },
        label = "sharedArtworkShadow"
    )

    with(sharedTransitionScope) {
        Box(
            modifier = Modifier
                .sharedBounds(
                    sharedContentState = rememberSharedContentState(
                        key = "${BusicPlayerSharedKeys.ARTWORK}_${track.id}"
                    ),
                    animatedVisibilityScope = animatedVisibilityScope,
                    enter = fadeIn(tween(120)),
                    exit = fadeOut(tween(120)),
                    boundsTransform = BusicMotion.sharedArtworkTransform,
                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                    zIndexInOverlay = 2f
                )
                .then(modifier)
                // Shadow & corner morph deferred to GPU RenderNode layers (zero per-frame recomposition)
                .graphicsLayer {
                    val sh = animatedShadowState.value.coerceAtLeast(0.dp)
                    val morphShape = PlayerArtworkMorphShape(expandProgressProvider(), fullCornerDp)
                    shadowElevation = sh.toPx()
                    shape = morphShape
                    clip = false
                }
                .graphicsLayer {
                    shape = PlayerArtworkMorphShape(expandProgressProvider(), fullCornerDp)
                    clip = true
                }
        ) {
            TrackArtwork(
                trackUri = track.uri,
                albumArtUri = track.albumArtUri,
                palette = track.palette,
                cornerRadius = 0.dp,
                placeholderIconSize = placeholderIconSize,
                maxSizePx = 512,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Reusable shared-element track title & artist block shared between Mini-Player and Now Playing.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedPlayerTrackMeta(
    trackId: String?,
    title: String,
    subtitle: String,
    titleStyle: TextStyle,
    subtitleStyle: TextStyle,
    titleColor: Color,
    subtitleColor: Color,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    spacing: Dp = 2.dp,
    modifier: Modifier = Modifier
) {
    AnimatedContent(
        targetState = Triple(trackId, title, subtitle),
        transitionSpec = {
            (slideInVertically(BusicMotion.bouncySpring(0.72f, 400f)) { it / 3 } + fadeIn(tween(180)))
                .togetherWith(slideOutVertically { -it / 3 } + fadeOut(tween(120)))
        },
        modifier = modifier,
        label = "sharedTrackMeta"
    ) { (displayId, displayTitle, displaySubtitle) ->
        with(sharedTransitionScope) {
            Column(verticalArrangement = Arrangement.spacedBy(spacing)) {
                Text(
                    text = displayTitle,
                    style = titleStyle,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (displayId != null) {
                        Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(
                                key = "${BusicPlayerSharedKeys.TITLE}_$displayId"
                            ),
                            animatedVisibilityScope = animatedVisibilityScope,
                            enter = fadeIn(tween(90)),
                            exit = fadeOut(tween(70)),
                            boundsTransform = BusicMotion.sharedTextTransform,
                            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart
                            ),
                            zIndexInOverlay = 2f
                        )
                    } else {
                        Modifier
                    }
                )
                Text(
                    text = displaySubtitle,
                    style = subtitleStyle,
                    color = subtitleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = if (displayId != null) {
                        Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(
                                key = "${BusicPlayerSharedKeys.ARTIST}_$displayId"
                            ),
                            animatedVisibilityScope = animatedVisibilityScope,
                            enter = fadeIn(tween(90)),
                            exit = fadeOut(tween(70)),
                            boundsTransform = BusicMotion.sharedTextTransform,
                            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.CenterStart
                            ),
                            zIndexInOverlay = 2f
                        )
                    } else {
                        Modifier
                    }
                )
            }
        }
    }
}

/**
 * Reusable shared-element Play/Pause circular button reused across Mini-Player & Full-Screen Player.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun SharedPlayerPlayButton(
    isPlaying: Boolean,
    buttonSize: Dp,
    iconSize: Dp,
    onClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    enableSharedElement: Boolean = true,
    restingShadowElevation: Dp = 0.dp,
    pressedScale: Float = 0.80f,
    containerColor: Color = MiuixTheme.colorScheme.primary,
    contentColor: Color = MiuixTheme.colorScheme.onPrimary,
    modifier: Modifier = Modifier
) {
    val animatedShadowState = animateDpAsState(
        targetValue = if (sharedTransitionScope.isTransitionActive) 0.dp else restingShadowElevation,
        animationSpec = if (sharedTransitionScope.isTransitionActive) {
            tween(durationMillis = 70)
        } else {
            tween(durationMillis = 260)
        },
        label = "sharedPlayBtnShadow"
    )

    with(sharedTransitionScope) {
        Box(
            modifier = modifier
                .then(
                    if (enableSharedElement) {
                        Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(BusicPlayerSharedKeys.PLAY_BUTTON),
                            animatedVisibilityScope = animatedVisibilityScope,
                            enter = fadeIn(tween(80)),
                            exit = fadeOut(tween(80)),
                            boundsTransform = BusicMotion.sharedControlTransform,
                            resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(
                                contentScale = ContentScale.Fit,
                                alignment = Alignment.Center
                            ),
                            zIndexInOverlay = 2f
                        )
                    } else {
                        Modifier
                    }
                )
                .size(buttonSize)
                .bouncyClickable(pressedScale = pressedScale, onClick = onClick)
                .graphicsLayer {
                    shadowElevation = animatedShadowState.value.coerceAtLeast(0.dp).toPx()
                    shape = CircleShape
                    clip = false
                }
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            AnimatedContent(
                targetState = isPlaying,
                transitionSpec = {
                    (scaleIn(BusicMotion.bouncySpring(0.44f, 520f), initialScale = 0.52f) + fadeIn(tween(120)))
                        .togetherWith(scaleOut(tween(100), targetScale = 0.52f) + fadeOut(tween(100)))
                },
                label = "sharedPlayPauseIcon"
            ) { playingNow ->
                Icon(
                    imageVector = if (playingNow) BusicIcons.Pause else BusicIcons.Play,
                    contentDescription = stringResource(
                        if (playingNow) R.string.player_pause else R.string.player_play
                    ),
                    tint = contentColor,
                    modifier = Modifier.size(iconSize)
                )
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun BusicSplitBottomDock(
    selectedTab: BusicBottomTab,
    onSelectTab: (BusicBottomTab) -> Unit,
    currentTrack: AudioTrack?,
    isPlaying: Boolean,
    playbackProgress: StateFlow<PlaybackProgress>,
    expandProgressProvider: () -> Float,
    backdrop: LayerBackdrop,
    sharedTransitionScope: SharedTransitionScope,
    animatedVisibilityScope: AnimatedVisibilityScope,
    onTogglePlayOrStart: () -> Unit,
    onOpenNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
    isMiniPlayerExpanded: Boolean = false,
    isGlassDeferred: Boolean = false
) {
    val pillHeight = MiniPlayerDockHeight
    val pillGlassShape = remember { GlassShape(28.dp) }
    val tabWidth = 60.dp
    val tabGap = 2.dp
    val navContentPadding = 5.dp
    val navPillWidth = tabWidth * BusicBottomTab.entries.size +
        tabGap * (BusicBottomTab.entries.size - 1) + navContentPadding * 2
    val navWidthProgress = animateFloatAsState(
        targetValue = if (isMiniPlayerExpanded) 0f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 560f),
        label = "dockNavigationWidth"
    )
    val isNavVisible by remember(navWidthProgress) { derivedStateOf { navWidthProgress.value > 0f } }
    val baseNavMaterial = GlassNavigationBarDefaults.material()
    val navGlassMaterial = remember(baseNavMaterial) {
        baseNavMaterial.copy(blurRadius = 8.dp)
    }
    val navGlassStroke = GlassNavigationBarDefaults.stroke()
    val navIndicatorColor = GlassNavigationBarDefaults.indicatorColor()
    val dockGlassStyle = GlassDefaults.style(isSystemInDarkTheme())
    val transitionSurfaceFallback = MiuixTheme.colorScheme.surfaceContainer.copy(alpha = 0.94f)
    val transitionRimColor = MiuixTheme.colorScheme.outline.copy(alpha = 0.22f)
    val primaryColor = MiuixTheme.colorScheme.primary
    val inactiveTabColor = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.62f)
    val trackRingBg = MiuixTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val backdropEnabled = !sharedTransitionScope.isTransitionActive && !isGlassDeferred

    // Deferred layout-phase indicator offset (zero recomposition during tab switch)
    val indicatorOffsetXState = animateDpAsState(
        targetValue = (tabWidth + tabGap) * selectedTab.ordinal,
        animationSpec = BusicMotion.indicatorDpSpring(),
        label = "navPillSlide"
    )

    // Deferred GPU-layer fade for glass shadow & live shader (zero shader GPU cost during morph or splash dissolve)
    val miniShadowProgressState = animateFloatAsState(
        targetValue = if (sharedTransitionScope.isTransitionActive || isGlassDeferred) 0f else 1f,
        animationSpec = if (sharedTransitionScope.isTransitionActive) {
            tween(durationMillis = 60)
        } else {
            tween(durationMillis = 220)
        },
        label = "miniDockShadowProgress"
    )

    // Deferred GPU-layer cover breath scale (zero recomposition on play/pause)
    val miniCoverScaleState = animateFloatAsState(
        targetValue = if (isPlaying && currentTrack != null) 1.03f else 0.94f,
        animationSpec = BusicMotion.bouncySpring(0.55f, 400f),
        label = "miniCoverScale"
    )

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // The navigation width and gap come from one animation. The weighted player takes the remaining width.
        if (!isMiniPlayerExpanded || isNavVisible) with(animatedVisibilityScope) {
            Box(
                modifier = Modifier
                    .animateEnterExit(
                        enter = slideInVertically(BusicMotion.sheetOffsetSpring()) { it } +
                            fadeIn(tween(180, delayMillis = 60)),
                        exit = slideOutVertically(BusicMotion.sheetOffsetSpring()) { it } +
                            fadeOut(tween(90))
                    )
                    .layout { measurable, constraints ->
                        val progress = navWidthProgress.value.coerceIn(0f, 1f)
                        val width = (navPillWidth * progress).roundToPx().coerceAtMost(constraints.maxWidth)
                        val gap = (8.dp * progress).roundToPx().coerceAtMost(constraints.maxWidth - width)
                        val pill = measurable.measure(constraints.copy(minWidth = width, maxWidth = width))
                        layout(width + gap, pill.height) {
                            pill.placeRelative(0, 0)
                        }
                    }
                    .height(pillHeight)
                    .graphicsLayer { alpha = navWidthProgress.value.coerceIn(0f, 1f) }
                    .then(
                        if (!isGlassDeferred) {
                            Modifier.glassShadow(
                                shape = pillGlassShape,
                                shadow = GlassShadows.Float
                            )
                        } else {
                            Modifier
                        }
                    )
                    .glass(
                        backdrop = backdrop,
                        shape = pillGlassShape,
                        style = dockGlassStyle,
                        material = navGlassMaterial,
                        noiseCoefficient = 0f,
                        stroke = navGlassStroke,
                        enabled = backdropEnabled,
                        shading = false
                    )
                    .clip(pillGlassShape)
                    .drawWithContent {
                        val fallbackAlpha = (1f - miniShadowProgressState.value).coerceIn(0f, 1f)
                        if (fallbackAlpha > 0.01f) {
                            drawRect(transitionSurfaceFallback.copy(alpha = transitionSurfaceFallback.alpha * fallbackAlpha))
                        }
                        drawContent()
                        if (fallbackAlpha > 0.01f) {
                            val outline = pillGlassShape.createOutline(size, layoutDirection, this)
                            drawOutline(
                                outline = outline,
                                color = transitionRimColor.copy(alpha = transitionRimColor.alpha * fallbackAlpha),
                                style = Stroke(width = 0.75.dp.toPx())
                            )
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .wrapContentWidth(Alignment.Start, unbounded = true)
                        .width(navPillWidth)
                        .height(pillHeight)
                        .padding(horizontal = navContentPadding),
                    contentAlignment = Alignment.CenterStart
                ) {
                    // Elastic Sliding Active Pill (layout-phase offset only)
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(indicatorOffsetXState.value.roundToPx(), 0) }
                            .width(tabWidth)
                            .height(46.dp)
                            .clip(CircleShape)
                            .background(navIndicatorColor)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(tabGap)
                    ) {
                        BusicBottomTab.entries.forEach { tab ->
                            DockNavTabItem(
                                tab = tab,
                                selected = tab == selectedTab,
                                enabled = !isMiniPlayerExpanded,
                                activeColor = primaryColor,
                                inactiveColor = inactiveTabColor,
                                tabWidth = tabWidth,
                                onSelect = { onSelectTab(tab) }
                            )
                        }
                    }
                }
            }
        }

        // Right: Shared-Element Miuix 0.9.5 OS4 Refractive Glass Mini-Player Capsule
        with(sharedTransitionScope) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(pillHeight)
                    .bouncyClickable(
                        enabled = !isTransitionActive,
                        pressedScale = 0.95f
                    ) {
                        if (currentTrack != null) onOpenNowPlaying() else onTogglePlayOrStart()
                    }
            ) {
                // Sibling Layer (z = 0): GPU-deferred glass shadow that smoothly fades in on collapse
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .graphicsLayer {
                            alpha = miniShadowProgressState.value.coerceIn(0f, 1f)
                        }
                        .glassShadow(
                            shape = pillGlassShape,
                            shadow = GlassShadows.Float
                        )
                )

                // Sibling Layer (z = 0): Shared Refractive Glass Surface -> morphs into Full-Screen Background
                Box(
                    modifier = Modifier
                        .then(
                            if (currentTrack != null) {
                                Modifier.sharedBounds(
                                    sharedContentState = rememberSharedContentState(BusicPlayerSharedKeys.SURFACE),
                                    animatedVisibilityScope = animatedVisibilityScope,
                                    enter = fadeIn(tween(150, delayMillis = 60)),
                                    exit = fadeOut(tween(80)),
                                    boundsTransform = BusicMotion.sharedSurfaceTransform,
                                    resizeMode = SharedTransitionScope.ResizeMode.RemeasureToBounds,
                                    zIndexInOverlay = 0f
                                )
                            } else {
                                Modifier
                            }
                        )
                        .matchParentSize()
                        .glass(
                            backdrop = backdrop,
                            shape = pillGlassShape,
                            style = dockGlassStyle,
                            material = navGlassMaterial,
                            noiseCoefficient = 0f,
                            stroke = navGlassStroke,
                            enabled = backdropEnabled,
                            shading = false
                        )
                        .graphicsLayer {
                            shape = PlayerSurfaceMorphShape(expandProgressProvider())
                            clip = true
                        }
                        .drawWithContent {
                            val fallbackAlpha = (1f - miniShadowProgressState.value).coerceIn(0f, 1f)
                            if (fallbackAlpha > 0.01f) {
                                drawRect(
                                    transitionSurfaceFallback.copy(
                                        alpha = transitionSurfaceFallback.alpha * fallbackAlpha
                                    )
                                )
                            }
                            drawContent()
                            if (fallbackAlpha > 0.01f) {
                                val outline = PlayerSurfaceMorphShape(expandProgressProvider())
                                    .createOutline(size, layoutDirection, this)
                                drawOutline(
                                    outline = outline,
                                    color = transitionRimColor.copy(alpha = transitionRimColor.alpha * fallbackAlpha),
                                    style = Stroke(width = 0.75.dp.toPx())
                                )
                            }
                        }
                )

                // Sibling Layer (z = 2 for shared elements): Mini-Player Content Row
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = 7.dp, end = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    // Isolated Circular Progress Ring Leaf + Shared Album Artwork
                    Box(
                        modifier = Modifier.size(42.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        MiniPlayerProgressRing(
                            hasTrack = currentTrack != null,
                            playbackProgress = playbackProgress,
                            isTransitionActive = isTransitionActive,
                            trackRingBg = trackRingBg,
                            primaryColor = primaryColor,
                            modifier = Modifier.fillMaxSize()
                        )

                        if (currentTrack != null) {
                            SharedPlayerArtwork(
                                track = currentTrack,
                                expandProgressProvider = expandProgressProvider,
                                sharedTransitionScope = sharedTransitionScope,
                                animatedVisibilityScope = animatedVisibilityScope,
                                placeholderIconSize = 16.dp,
                                modifier = Modifier
                                    .size(33.dp)
                                    .graphicsLayer {
                                        val s = miniCoverScaleState.value
                                        scaleX = s
                                        scaleY = s
                                    }
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(primaryColor.copy(alpha = 0.14f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Music,
                                    contentDescription = null,
                                    tint = primaryColor,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }

                    // Shared Track Title & Artist
                    SharedPlayerTrackMeta(
                        trackId = currentTrack?.id,
                        title = currentTrack?.title ?: stringResource(R.string.player_not_playing),
                        subtitle = currentTrack?.let { localizedArtist(it.artist) }
                            ?: stringResource(R.string.player_tap_to_play),
                        titleStyle = TextStyle(
                            fontSize = 13.sp,
                            lineHeight = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        subtitleStyle = TextStyle(
                            fontSize = 10.sp,
                            lineHeight = 13.sp
                        ),
                        titleColor = MiuixTheme.colorScheme.onSurface,
                        subtitleColor = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        spacing = 1.dp,
                        modifier = Modifier.weight(1f)
                    )

                    // Shared Play/Pause Button
                    SharedPlayerPlayButton(
                        isPlaying = isPlaying && currentTrack != null,
                        buttonSize = 34.dp,
                        iconSize = 15.dp,
                        onClick = onTogglePlayOrStart,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                        enableSharedElement = currentTrack != null,
                        restingShadowElevation = 0.dp,
                        pressedScale = 0.78f
                    )
                }
            }
        }
    }
}

/**
 * Isolated leaf composable for each bottom dock tab item so color/pop animations
 * never recompose the parent BusicSplitBottomDock or its refractive glass layers.
 */
@Composable
private fun DockNavTabItem(
    tab: BusicBottomTab,
    selected: Boolean,
    enabled: Boolean,
    activeColor: Color,
    inactiveColor: Color,
    tabWidth: Dp,
    onSelect: () -> Unit
) {
    val icon = when (tab) {
        BusicBottomTab.HOME -> BusicIcons.Home
        BusicBottomTab.MINE -> BusicIcons.Person
    }
    val contentTint = if (selected) activeColor else inactiveColor
    val iconPop = remember { Animatable(1f) }
    LaunchedEffect(selected) {
        if (selected) {
            iconPop.snapTo(0.84f)
            iconPop.animateTo(
                targetValue = 1f,
                animationSpec = BusicMotion.bouncySpring(0.42f, 520f)
            )
        }
    }

    Column(
        modifier = Modifier
            .width(tabWidth)
            .height(46.dp)
            .clip(CircleShape)
            .bouncyClickable(enabled = enabled, pressedScale = 0.86f, onClick = onSelect),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        val tabLabel = stringResource(tab.labelRes)
        Icon(
            imageVector = icon,
            contentDescription = tabLabel,
            tint = contentTint,
            modifier = Modifier
                .size(19.dp)
                .graphicsLayer {
                    scaleX = iconPop.value
                    scaleY = iconPop.value
                }
        )
        Spacer(modifier = Modifier.height(1.dp))
        Text(
            text = tabLabel,
            color = contentTint,
            fontSize = 10.sp,
            lineHeight = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1
        )
    }
}

/**
 * Isolated leaf composable for the mini-player circular progress ring so 300ms playback ticks
 * only redraw this 42.dp Canvas without recomposing BusicSplitBottomDock or any parent scope.
 */
@Composable
private fun MiniPlayerProgressRing(
    hasTrack: Boolean,
    playbackProgress: StateFlow<PlaybackProgress>,
    isTransitionActive: Boolean,
    trackRingBg: Color,
    primaryColor: Color,
    modifier: Modifier = Modifier
) {
    val progressSnapshot by playbackProgress.collectAsStateWithLifecycle()
    val smoothProgressState = animateFloatAsState(
        targetValue = if (hasTrack) progressSnapshot.progress else 0f,
        animationSpec = BusicMotion.snappySpring(0.88f, 340f),
        label = "miniArcProgress"
    )
    val ringAlphaState = animateFloatAsState(
        targetValue = if (isTransitionActive) 0f else 1f,
        animationSpec = if (isTransitionActive) {
            tween(durationMillis = 70)
        } else {
            tween(durationMillis = 280, delayMillis = 20)
        },
        label = "miniRingAlpha"
    )

    Canvas(
        modifier = modifier.graphicsLayer {
            val a = ringAlphaState.value.coerceIn(0f, 1f)
            alpha = a
            val s = 0.90f + 0.10f * a
            scaleX = s
            scaleY = s
        }
    ) {
        val strokePx = 2.2.dp.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(size.width - strokePx, size.height - strokePx)
        drawArc(
            color = trackRingBg,
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = Offset(inset, inset),
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        val p = smoothProgressState.value
        if (hasTrack && p > 0f) {
            drawArc(
                color = primaryColor,
                startAngle = -90f,
                sweepAngle = p * 360f,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = arcSize,
                style = Stroke(width = strokePx, cap = StrokeCap.Round)
            )
        }
    }
}
