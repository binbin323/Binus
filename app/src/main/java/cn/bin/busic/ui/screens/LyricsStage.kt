package cn.bin.busic.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import cn.bin.busic.data.AlbumArtCache
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.LyricAlignment
import cn.bin.busic.model.LyricLine
import androidx.compose.ui.res.stringResource
import cn.bin.busic.R
import cn.bin.busic.i18n.localizedArtist
import cn.bin.busic.model.LyricSecondaryMode
import cn.bin.busic.model.LyricWord
import cn.bin.busic.model.LyricsDisplaySettings
import cn.bin.busic.model.LyricsLoadState
import cn.bin.busic.model.ParsedLyrics
import cn.bin.busic.model.StemSeparationConfig
import cn.bin.busic.model.formatDurationMs
import cn.bin.busic.playback.PlaybackProgress
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.motion.BusicMotion
import cn.bin.busic.ui.motion.bouncyClickable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

private data class AmbientColors(
    val primary: Color,
    val secondary: Color,
    val deep: Color,
    val accent: Color
)

/**
 * Dynamic ambient mesh backdrop extracted from album artwork (or track fallback palette) with
 * slow GPU-only radial drift and a readability scrim so white lyrics maintain crisp contrast.
 */
@Composable
fun NowPlayingAmbientBackdrop(
    track: AudioTrack,
    isPlaying: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fallback = remember(track.id) {
        AmbientColors(
            primary = track.palette.start,
            secondary = track.palette.mid,
            deep = track.palette.end,
            accent = track.palette.accent
        )
    }
    var extracted by remember(track.id) { mutableStateOf(fallback) }

    LaunchedEffect(track.id, track.uri, track.albumArtUri) {
        val bitmap = AlbumArtCache.getCached(track.uri, track.albumArtUri, 192)
            ?: AlbumArtCache.load(context, track.uri, track.albumArtUri, 192)
        if (bitmap != null) {
            val colors = withContext(Dispatchers.Default) {
                sampleAmbientColors(bitmap.asAndroidBitmap(), fallback)
            }
            extracted = colors
        } else {
            extracted = fallback
        }
    }

    val c1 by animateColorAsState(extracted.primary, tween(650), label = "ambientC1")
    val c2 by animateColorAsState(extracted.secondary, tween(650), label = "ambientC2")
    val c3 by animateColorAsState(extracted.deep, tween(650), label = "ambientC3")
    val c4 by animateColorAsState(extracted.accent, tween(650), label = "ambientC4")

    val phase = if (isPlaying) {
        val transition = rememberInfiniteTransition(label = "ambientMeshDrift")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = (2.0 * PI).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 22_000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "ambientPhase"
        ).value
    } else {
        0.6f
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas

        // Deep base canvas
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    blendDark(c3, 0.58f),
                    Color(0xFF0C0E18),
                    blendDark(c3, 0.70f)
                )
            )
        )

        val dx1 = cos(phase) * w * 0.14f
        val dy1 = sin(phase) * h * 0.08f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1.copy(alpha = 0.62f), c1.copy(alpha = 0.0f)),
                center = Offset(w * 0.18f + dx1, h * 0.16f + dy1),
                radius = w * 0.92f
            ),
            radius = w * 0.92f,
            center = Offset(w * 0.18f + dx1, h * 0.16f + dy1)
        )

        val dx2 = sin(phase * 0.85f) * w * 0.15f
        val dy2 = cos(phase * 0.85f) * h * 0.10f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c2.copy(alpha = 0.54f), c2.copy(alpha = 0.0f)),
                center = Offset(w * 0.88f + dx2, h * 0.44f + dy2),
                radius = w * 0.88f
            ),
            radius = w * 0.88f,
            center = Offset(w * 0.88f + dx2, h * 0.44f + dy2)
        )

        val dx3 = cos(phase * 1.15f + 1.2f) * w * 0.12f
        val dy3 = sin(phase * 1.15f + 1.2f) * h * 0.07f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c4.copy(alpha = 0.34f), c4.copy(alpha = 0.0f)),
                center = Offset(w * 0.32f + dx3, h * 0.88f + dy3),
                radius = w * 0.82f
            ),
            radius = w * 0.82f,
            center = Offset(w * 0.32f + dx3, h * 0.88f + dy3)
        )

        // Balanced dark vignette for guaranteed white-text readability
        drawRect(
            brush = Brush.verticalGradient(
                0f to Color(0x52090B14),
                0.35f to Color(0x38090B14),
                0.75f to Color(0x5A090B14),
                1f to Color(0x88080A12)
            )
        )
    }
}

private fun blendDark(color: Color, darkness: Float): Color {
    val inv = (1f - darkness).coerceIn(0f, 1f)
    return Color(
        red = color.red * inv,
        green = color.green * inv,
        blue = color.blue * inv,
        alpha = 1f
    )
}

private fun sampleAmbientColors(bitmap: android.graphics.Bitmap, fallback: AmbientColors): AmbientColors {
    val w = bitmap.width
    val h = bitmap.height
    if (w < 4 || h < 4) return fallback

    val stepX = (w / 10).coerceAtLeast(1)
    val stepY = (h / 10).coerceAtLeast(1)
    var rSum = 0L
    var gSum = 0L
    var bSum = 0L
    var count = 0

    var bestVibrant = 0
    var bestVibrantScore = -1f
    var secondVibrant = 0
    var secondVibrantScore = -1f

    val hsv = FloatArray(3)
    var y = stepY / 2
    while (y < h) {
        var x = stepX / 2
        while (x < w) {
            val px = bitmap.getPixel(x, y)
            val r = (px shr 16) and 0xFF
            val g = (px shr 8) and 0xFF
            val b = px and 0xFF
            rSum += r
            gSum += g
            bSum += b
            count++

            android.graphics.Color.RGBToHSV(r, g, b, hsv)
            val sat = hsv[1]
            val value = hsv[2]
            // Prefer moderately bright, saturated colors for ambient glow
            val score = sat * 1.4f + (1f - abs(value - 0.58f)) * 0.8f
            if (value > 0.14f && value < 0.94f) {
                if (score > bestVibrantScore) {
                    if (bestVibrantScore > 0f && hueDistance(bestVibrant, px) > 28f) {
                        secondVibrant = bestVibrant
                        secondVibrantScore = bestVibrantScore
                    }
                    bestVibrant = px
                    bestVibrantScore = score
                } else if (score > secondVibrantScore && hueDistance(bestVibrant, px) > 28f) {
                    secondVibrant = px
                    secondVibrantScore = score
                }
            }
            x += stepX
        }
        y += stepY
    }

    if (count == 0) return fallback
    val avgColor = Color(
        red = ((rSum / count) / 255f).coerceIn(0.08f, 0.72f),
        green = ((gSum / count) / 255f).coerceIn(0.08f, 0.72f),
        blue = ((bSum / count) / 255f).coerceIn(0.08f, 0.72f),
        alpha = 1f
    )
    val primary = if (bestVibrantScore > 0f) tuneAmbientColor(bestVibrant, targetVal = 0.62f) else avgColor
    val secondary = if (secondVibrantScore > 0f) tuneAmbientColor(secondVibrant, targetVal = 0.54f) else primary
    val deep = blendDark(avgColor, 0.65f)
    val accent = if (bestVibrantScore > 0f) tuneAmbientColor(bestVibrant, targetVal = 0.78f) else fallback.accent
    return AmbientColors(primary = primary, secondary = secondary, deep = deep, accent = accent)
}

private fun hueDistance(c1: Int, c2: Int): Float {
    val h1 = FloatArray(3)
    val h2 = FloatArray(3)
    android.graphics.Color.colorToHSV(c1, h1)
    android.graphics.Color.colorToHSV(c2, h2)
    val diff = abs(h1[0] - h2[0])
    return minOf(diff, 360f - diff)
}

private fun tuneAmbientColor(argb: Int, targetVal: Float): Color {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(argb, hsv)
    hsv[1] = (hsv[1] * 1.15f).coerceIn(0.24f, 0.85f)
    hsv[2] = ((hsv[2] + targetVal) * 0.5f).coerceIn(0.28f, 0.78f)
    return Color(android.graphics.Color.HSVToColor(hsv))
}

private data class CoverLyricPreviewState(
    val key: String,
    val text: String,
    val activeLine: LyricLine? = null
)

/**
 * Isolated single-line live lyric preview displayed on the Cover page between artwork and title.
 * Supports 60/120fps GPU word-by-word sweep whenever word-timed lyrics are active.
 */
@Composable
fun CoverSingleLineLyricPreview(
    track: AudioTrack,
    lyricsState: LyricsLoadState,
    playbackProgress: StateFlow<PlaybackProgress>,
    lyricOffsetMs: Long,
    textColor: Color,
    activeTextColor: Color = textColor,
    isPlaying: Boolean = true,
    enableWordKaraoke: Boolean = true,
    onOpenLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val readyLyrics = (lyricsState as? LyricsLoadState.Ready)?.lyrics?.takeIf { it.trackId == track.id }
    val useFrameSync = readyLyrics != null &&
        readyLyrics.isSynced &&
        readyLyrics.hasWordTiming &&
        enableWordKaraoke

    val syncedPosState = rememberSyncedLyricPositionMs(
        playbackProgress = playbackProgress,
        isPlaying = isPlaying && useFrameSync,
        offsetMs = lyricOffsetMs
    )

    val trackArtistLabel = localizedArtist(track.artist)
    val tapToViewText = stringResource(R.string.lyric_cover_tap_to_view)
    val pureMusicPreviewText = stringResource(R.string.lyric_pure_music_preview)
    val loadingText = stringResource(R.string.lyric_loading)
    val coverEmptyText = stringResource(R.string.lyric_cover_empty)
    val coverErrorText = stringResource(R.string.lyric_cover_error)
    val previewState by remember(track.id, lyricsState, enableWordKaraoke, tapToViewText) {
        derivedStateOf {
            val effectiveMs = syncedPosState.value
            when (lyricsState) {
                is LyricsLoadState.Ready -> {
                    val parsed = lyricsState.lyrics
                    when {
                        parsed.trackId != track.id -> CoverLyricPreviewState("idle", tapToViewText)
                        parsed.isPureMusic -> CoverLyricPreviewState("pure", pureMusicPreviewText)
                        !parsed.isSynced -> {
                            val first = parsed.lines.firstOrNull()?.text ?: tapToViewText
                            CoverLyricPreviewState("plain_$first", first)
                        }
                        parsed.lines.isEmpty() -> CoverLyricPreviewState("empty_lines", tapToViewText)
                        else -> {
                            val idx = findActiveLineIndex(parsed.lines, effectiveMs)
                            if (idx >= 0) {
                                val line = parsed.lines[idx]
                                CoverLyricPreviewState(
                                    key = "line_${parsed.trackId}_${idx}_${line.startMs}",
                                    text = line.text,
                                    activeLine = line.takeIf { enableWordKaraoke && it.words.isNotEmpty() }
                                )
                            } else {
                                CoverLyricPreviewState("intro_${track.id}", "♪ ${track.title} · $trackArtistLabel")
                            }
                        }
                    }
                }
                is LyricsLoadState.Loading -> CoverLyricPreviewState("loading", loadingText)
                is LyricsLoadState.Empty -> CoverLyricPreviewState("empty", coverEmptyText)
                is LyricsLoadState.Error -> CoverLyricPreviewState("error", coverErrorText)
                LyricsLoadState.Idle -> CoverLyricPreviewState("idle", tapToViewText)
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .bouncyClickable(pressedScale = 0.96f, onClick = onOpenLyrics)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        AnimatedContent(
            targetState = previewState,
            contentKey = { it.key },
            transitionSpec = {
                (slideInVertically(tween(220)) { it / 3 } + fadeIn(tween(220)))
                    .togetherWith(slideOutVertically(tween(160)) { -it / 3 } + fadeOut(tween(160)))
            },
            label = "coverSingleLineLyric"
        ) { state ->
            val wordLine = state.activeLine
            if (wordLine != null && wordLine.words.isNotEmpty()) {
                SingleLineWordKaraokeText(
                    line = wordLine,
                    activeColor = activeTextColor,
                    dimColor = textColor.copy(alpha = 0.56f),
                    positionMsProvider = { syncedPosState.value }
                )
            } else {
                Text(
                    text = state.text,
                    style = MiuixTheme.textStyles.body2,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private data class WordCharSpan(
    val word: LyricWord,
    val startChar: Int,
    val endChar: Int
)

@Composable
private fun SingleLineWordKaraokeText(
    line: LyricLine,
    activeColor: Color,
    dimColor: Color,
    positionMsProvider: () -> Long
) {
    val wordSpans = remember(line.text, line.words) {
        val len = line.text.length
        var cursor = 0
        buildList<WordCharSpan>(line.words.size) {
            for (word in line.words) {
                val segment = if (cursor == 0) word.text.trimStart() else word.text
                if (segment.isEmpty()) continue
                val start = cursor.coerceAtMost(len)
                val end = (cursor + segment.length).coerceAtMost(len)
                cursor = end
                add(WordCharSpan(word = word, startChar = start, endChar = end))
            }
        }
    }
    var layoutResult by remember(line.text) { mutableStateOf<TextLayoutResult?>(null) }

    Text(
        text = line.text,
        style = MiuixTheme.textStyles.body2,
        fontWeight = FontWeight.Medium,
        color = activeColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        onTextLayout = { layoutResult = it },
        modifier = Modifier
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val layout = layoutResult
                val w = size.width
                if (layout == null || w <= 0f || layout.lineCount <= 0 || wordSpans.isEmpty()) {
                    return@drawWithContent
                }
                val now = positionMsProvider()
                val firstStart = wordSpans.first().word.startMs
                val lastEnd = wordSpans.maxOf { it.word.startMs + it.word.durationMs }
                when {
                    now <= firstStart -> {
                        drawRect(color = dimColor, blendMode = BlendMode.SrcIn)
                    }
                    now >= lastEnd -> {
                        drawRect(color = activeColor, blendMode = BlendMode.SrcIn)
                    }
                    else -> {
                        val visibleEnd = layout.getLineEnd(0, visibleEnd = true).coerceAtLeast(0)
                        var sweepX = layout.getLineLeft(0)
                        for (span in wordSpans) {
                            val word = span.word
                            val sIdx = span.startChar.coerceIn(0, visibleEnd)
                            val eIdx = span.endChar.coerceIn(sIdx, visibleEnd)
                            val startX = runCatching {
                                layout.getHorizontalPosition(sIdx, usePrimaryDirection = true)
                            }.getOrDefault(sweepX)
                            val endX = runCatching {
                                layout.getHorizontalPosition(eIdx, usePrimaryDirection = true)
                            }.getOrDefault(startX)

                            if (now < word.startMs) {
                                sweepX = startX
                                break
                            }
                            val wordEndMs = word.startMs + word.durationMs.coerceAtLeast(1L)
                            if (now < wordEndMs) {
                                val frac = ((now - word.startMs).toFloat() / word.durationMs.coerceAtLeast(1L).toFloat())
                                    .coerceIn(0f, 1f)
                                sweepX = startX + (endX - startX) * frac
                                break
                            }
                            sweepX = endX
                        }
                        val featherPx = 12f
                        val softStart = ((sweepX - featherPx * 0.45f) / w).coerceIn(0f, 1f)
                        val softEnd = ((sweepX + featherPx * 0.55f) / w).coerceIn((softStart + 0.001f).coerceAtMost(1f), 1f)
                        if (softStart >= 0.999f) {
                            drawRect(color = activeColor, blendMode = BlendMode.SrcIn)
                        } else if (softEnd <= 0.001f) {
                            drawRect(color = dimColor, blendMode = BlendMode.SrcIn)
                        } else {
                            drawRect(
                                brush = Brush.horizontalGradient(
                                    0f to activeColor,
                                    softStart to activeColor,
                                    softEnd to dimColor,
                                    1f to dimColor
                                ),
                                blendMode = BlendMode.SrcIn
                            )
                        }
                    }
                }
            }
    )
}

private sealed interface LyricStageItem {
    val key: String
    data class Credits(val items: List<String>) : LyricStageItem {
        override val key: String = "credits_header"
    }
    data class Interlude(val id: String, val startMs: Long, val endMs: Long) : LyricStageItem {
        override val key: String = "interlude_$id"
    }
    data class Line(val lineIndex: Int, val line: LyricLine) : LyricStageItem {
        override val key: String = "line_${lineIndex}_${line.startMs}"
    }
}

/**
 * Full interactive lyrics stage with 60/120fps frame-synced YRC word-by-word sweep,
 * progressive depth blur, feathered edge fade, interlude breathing dots,
 * click-to-seek, long-press copy, and manual scroll seek guide.
 */
@Composable
fun NowPlayingLyricsStage(
    track: AudioTrack,
    lyricsState: LyricsLoadState,
    settings: LyricsDisplaySettings,
    stemConfig: StemSeparationConfig,
    lyricOffsetMs: Long,
    isPlaying: Boolean,
    isAmbient: Boolean,
    playbackProgress: StateFlow<PlaybackProgress>,
    onSeekTo: (Long) -> Unit,
    onCycleSecondaryMode: (hasTranslation: Boolean, hasRomaji: Boolean) -> Unit,
    onOpenStemMixer: () -> Unit,
    onOpenSettingsSheet: () -> Unit,
    onOpenMatchSheet: () -> Unit,
    onReloadLyrics: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val primaryTextColor = if (isAmbient) Color.White else MiuixTheme.colorScheme.onBackground
    val secondaryTextColor = if (isAmbient) {
        Color.White.copy(alpha = 0.66f)
    } else {
        MiuixTheme.colorScheme.onSurfaceVariantSummary
    }
    val pillBgColor = if (isAmbient) {
        Color.White.copy(alpha = 0.14f)
    } else {
        MiuixTheme.colorScheme.surfaceContainer
    }
    val accentColor = if (isAmbient) Color(0xFF8CD6FF) else MiuixTheme.colorScheme.primary

    val copiedLineText = stringResource(R.string.lyric_copied_line)
    var toastMessage by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toastMessage) {
        if (toastMessage != null) {
            delay(1600L)
            toastMessage = null
        }
    }

    val syncedPosState = rememberSyncedLyricPositionMs(
        playbackProgress = playbackProgress,
        isPlaying = isPlaying,
        offsetMs = lyricOffsetMs
    )

    Column(modifier = modifier.fillMaxSize()) {
        // Main Lyrics Content Viewport
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
        ) {
            when (lyricsState) {
                LyricsLoadState.Idle,
                is LyricsLoadState.Loading -> {
                    LyricsLoadingSkeleton(
                        barColor = primaryTextColor,
                        captionColor = secondaryTextColor
                    )
                }

                is LyricsLoadState.Error -> {
                    LyricsEmptyOrErrorView(
                        title = stringResource(R.string.lyric_stage_error_title),
                        subtitle = lyricsState.message,
                        primaryTextColor = primaryTextColor,
                        secondaryTextColor = secondaryTextColor,
                        pillBgColor = pillBgColor,
                        primaryBtnBg = if (isAmbient) Color.White else MiuixTheme.colorScheme.primary,
                        primaryBtnFg = if (isAmbient) Color(0xFF121521) else MiuixTheme.colorScheme.onPrimary,
                        onOpenMatch = onOpenMatchSheet,
                        onRetry = onReloadLyrics
                    )
                }

                is LyricsLoadState.Empty -> {
                    LyricsEmptyOrErrorView(
                        title = stringResource(R.string.lyric_stage_empty_title),
                        subtitle = stringResource(R.string.lyric_stage_empty_subtitle),
                        primaryTextColor = primaryTextColor,
                        secondaryTextColor = secondaryTextColor,
                        pillBgColor = pillBgColor,
                        primaryBtnBg = if (isAmbient) Color.White else MiuixTheme.colorScheme.primary,
                        primaryBtnFg = if (isAmbient) Color(0xFF121521) else MiuixTheme.colorScheme.onPrimary,
                        onOpenMatch = onOpenMatchSheet,
                        onRetry = onReloadLyrics
                    )
                }

                is LyricsLoadState.Ready -> {
                    val parsed = lyricsState.lyrics
                    when {
                        parsed.isPureMusic -> {
                            LyricsPureMusicView(
                                track = track,
                                primaryTextColor = primaryTextColor,
                                secondaryTextColor = secondaryTextColor,
                                pillBgColor = pillBgColor
                            )
                        }

                        parsed.lines.isEmpty() -> {
                            LyricsEmptyOrErrorView(
                                title = stringResource(R.string.lyric_stage_no_content_title),
                                subtitle = stringResource(R.string.lyric_stage_no_content_subtitle),
                                primaryTextColor = primaryTextColor,
                                secondaryTextColor = secondaryTextColor,
                                pillBgColor = pillBgColor,
                                primaryBtnBg = if (isAmbient) Color.White else MiuixTheme.colorScheme.primary,
                                primaryBtnFg = if (isAmbient) Color(0xFF121521) else MiuixTheme.colorScheme.onPrimary,
                                onOpenMatch = onOpenMatchSheet,
                                onRetry = onReloadLyrics
                            )
                        }

                        else -> {
                            SyncedOrPlainLyricsList(
                                lyrics = parsed,
                                settings = settings,
                                isPlaying = isPlaying,
                                isAmbient = isAmbient,
                                primaryTextColor = primaryTextColor,
                                secondaryTextColor = secondaryTextColor,
                                pillBgColor = pillBgColor,
                                positionMsProvider = { syncedPosState.value },
                                onSeekTo = onSeekTo,
                                onCopyLine = { line ->
                                    val copyText = buildString {
                                        append(line.text)
                                        val showTrans = (settings.secondaryMode == LyricSecondaryMode.TRANSLATION ||
                                            settings.secondaryMode == LyricSecondaryMode.BOTH) &&
                                            !line.translation.isNullOrBlank()
                                        if (showTrans) {
                                            append('\n')
                                            append(line.translation)
                                        }
                                    }
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(ClipData.newPlainText("busic_lyric_line", copyText))
                                    toastMessage = copiedLineText
                                }
                            )
                        }
                    }
                }
            }

            // Transient Copy / Jump Pill Toast
            androidx.compose.animation.AnimatedVisibility(
                visible = toastMessage != null,
                enter = fadeIn(tween(160)) + slideInVertically(tween(180)) { -it / 2 },
                exit = fadeOut(tween(160)),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(
                            if (isAmbient) Color(0xCC1B1F30) else MiuixTheme.colorScheme.surfaceContainer
                        )
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = toastMessage.orEmpty(),
                        style = MiuixTheme.textStyles.footnote1,
                        color = primaryTextColor,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }

        // Lightweight Bottom Lyrics Toolbar
        val readyLyrics = (lyricsState as? LyricsLoadState.Ready)?.lyrics
        val hasSecondary = readyLyrics != null && (readyLyrics.hasTranslation || readyLyrics.hasRomaji)
        LyricsUtilityToolbar(
            sourceLabel = readyLyrics?.localizedSourceBadge(),
            hasSecondary = hasSecondary,
            secondaryMode = settings.secondaryMode,
            stemConfig = stemConfig,
            offsetMs = lyricOffsetMs,
            primaryTextColor = primaryTextColor,
            secondaryTextColor = secondaryTextColor,
            pillBgColor = pillBgColor,
            accentColor = accentColor,
            onCycleSecondary = {
                if (readyLyrics != null) {
                    onCycleSecondaryMode(readyLyrics.hasTranslation, readyLyrics.hasRomaji)
                }
            },
            onOpenStemMixer = onOpenStemMixer,
            onOpenSettings = onOpenSettingsSheet,
            onOpenMatch = onOpenMatchSheet
        )
    }
}

@Composable
private fun rememberSyncedLyricPositionMs(
    playbackProgress: StateFlow<PlaybackProgress>,
    isPlaying: Boolean,
    offsetMs: Long
): State<Long> {
    val progress by playbackProgress.collectAsStateWithLifecycle()
    var anchorPosMs by remember { mutableLongStateOf(progress.positionMs) }
    var anchorRealtimeMs by remember { mutableLongStateOf(SystemClock.elapsedRealtime()) }
    val displayPosMs = remember { mutableLongStateOf((progress.positionMs + offsetMs).coerceAtLeast(0L)) }

    // Re-anchor whenever playback engine emits a fresh progress tick or seek
    LaunchedEffect(progress.positionMs, progress.durationMs, offsetMs) {
        anchorPosMs = progress.positionMs
        anchorRealtimeMs = SystemClock.elapsedRealtime()
        displayPosMs.longValue = (progress.positionMs + offsetMs).coerceAtLeast(0L)
    }

    // High-frequency 60/120fps interpolation ONLY while playing
    LaunchedEffect(isPlaying, anchorPosMs, anchorRealtimeMs, progress.durationMs, offsetMs) {
        if (!isPlaying) {
            displayPosMs.longValue = (anchorPosMs + offsetMs).coerceAtLeast(0L)
            return@LaunchedEffect
        }
        while (isActive) {
            withFrameMillis {
                val elapsed = (SystemClock.elapsedRealtime() - anchorRealtimeMs).coerceAtLeast(0L)
                val raw = anchorPosMs + elapsed
                val clamped = if (progress.durationMs > 0L) raw.coerceAtMost(progress.durationMs) else raw
                displayPosMs.longValue = (clamped + offsetMs).coerceAtLeast(0L)
            }
        }
    }

    return displayPosMs
}

@Composable
private fun SyncedOrPlainLyricsList(
    lyrics: ParsedLyrics,
    settings: LyricsDisplaySettings,
    isPlaying: Boolean,
    isAmbient: Boolean,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    pillBgColor: Color,
    positionMsProvider: () -> Long,
    onSeekTo: (Long) -> Unit,
    onCopyLine: (LyricLine) -> Unit
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()

    val stageItems = remember(lyrics.trackId, lyrics.lines, lyrics.credits, lyrics.isSynced) {
        buildList {
            if (lyrics.credits.isNotEmpty()) {
                add(LyricStageItem.Credits(lyrics.credits))
            }
            if (lyrics.isSynced && lyrics.lines.isNotEmpty()) {
                val firstStart = lyrics.lines.first().startMs
                if (firstStart >= 3500L) {
                    add(LyricStageItem.Interlude("intro", 0L, firstStart))
                }
            }
            lyrics.lines.forEachIndexed { idx, line ->
                add(LyricStageItem.Line(idx, line))
                if (lyrics.isSynced && idx < lyrics.lines.lastIndex) {
                    val nextStart = lyrics.lines[idx + 1].startMs
                    if (nextStart - line.endMs >= 4500L) {
                        add(LyricStageItem.Interlude("gap_$idx", line.endMs, nextStart))
                    }
                }
            }
        }
    }

    val lineIndexToItemIndex = remember(stageItems) {
        val map = HashMap<Int, Int>(lyrics.lines.size)
        stageItems.forEachIndexed { itemIdx, item ->
            if (item is LyricStageItem.Line) {
                map[item.lineIndex] = itemIdx
            }
        }
        map
    }

    val activeLineIndex by remember(lyrics.lines, lyrics.isSynced) {
        derivedStateOf {
            if (!lyrics.isSynced || lyrics.lines.isEmpty()) -1
            else findActiveLineIndex(lyrics.lines, positionMsProvider())
        }
    }

    // Track manual dragging vs automatic follow
    val isDragged by listState.interactionSource.collectIsDraggedAsState()
    var isUserScrolling by remember(lyrics.trackId) { mutableStateOf(false) }

    LaunchedEffect(isDragged, listState.isScrollInProgress, lyrics.isSynced) {
        if (!lyrics.isSynced) return@LaunchedEffect
        if (isDragged) {
            isUserScrolling = true
        } else if (isUserScrolling && !listState.isScrollInProgress) {
            delay(3500L)
            isUserScrolling = false
            val targetItem = lineIndexToItemIndex[activeLineIndex.coerceAtLeast(0)]
            if (targetItem != null) {
                listState.animateScrollToItem(index = targetItem, scrollOffset = 0)
            }
        }
    }

    // Auto-scroll smoothly when active lyric line advances
    LaunchedEffect(activeLineIndex, lyrics.trackId, lyrics.isSynced) {
        if (!lyrics.isSynced || isUserScrolling) return@LaunchedEffect
        val targetItem = lineIndexToItemIndex[activeLineIndex.coerceAtLeast(0)] ?: return@LaunchedEffect
        listState.animateScrollToItem(index = targetItem, scrollOffset = 0)
    }

    // Determine hovered lyric line at the 34% guide line during manual scrolling
    val hoveredSeekLine by remember(stageItems, lyrics.isSynced) {
        derivedStateOf {
            if (!lyrics.isSynced || !isUserScrolling) return@derivedStateOf null
            val visible = listState.layoutInfo.visibleItemsInfo
            if (visible.isEmpty()) return@derivedStateOf null
            // Because top contentPadding is 34% of viewport, offset 0 sits right at the 34% guide!
            val anchor = 0
            val closest = visible
                .mapNotNull { info ->
                    val item = stageItems.getOrNull(info.index) as? LyricStageItem.Line ?: return@mapNotNull null
                    val centerDist = abs((info.offset + info.size / 2) - anchor)
                    item.line to centerDist
                }
                .minByOrNull { it.second }
            closest?.first
        }
    }

    val verticalMaskBrush = remember {
        Brush.verticalGradient(
            0.00f to Color.Transparent,
            0.11f to Color.Black,
            0.84f to Color.Black,
            1.00f to Color.Transparent
        )
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val viewportHeight = maxHeight
        val topPad = if (lyrics.isSynced) viewportHeight * 0.34f else 16.dp
        val bottomPad = if (lyrics.isSynced) viewportHeight * 0.56f else 48.dp

        Column(modifier = Modifier.fillMaxSize()) {
            if (!lyrics.isSynced) {
                Box(
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .clip(CircleShape)
                        .background(pillBgColor)
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = stringResource(R.string.lyric_unsynced_banner),
                        style = MiuixTheme.textStyles.footnote1,
                        color = secondaryTextColor
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(top = topPad, bottom = bottomPad),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .overScrollVertical()
                        .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                        .drawWithContent {
                            drawContent()
                            drawRect(
                                brush = verticalMaskBrush,
                                blendMode = BlendMode.DstIn
                            )
                        }
                ) {
                    itemsIndexed(
                        items = stageItems,
                        key = { _, item -> item.key },
                        contentType = { _, item -> item::class.simpleName }
                    ) { _, item ->
                        when (item) {
                            is LyricStageItem.Credits -> {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp),
                                    horizontalAlignment = if (settings.alignment == LyricAlignment.CENTER) {
                                        Alignment.CenterHorizontally
                                    } else {
                                        Alignment.Start
                                    },
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    item.items.take(4).forEach { credit ->
                                        Text(
                                            text = credit,
                                            style = MiuixTheme.textStyles.footnote1,
                                            color = secondaryTextColor.copy(alpha = 0.72f),
                                            textAlign = if (settings.alignment == LyricAlignment.CENTER) {
                                                TextAlign.Center
                                            } else {
                                                TextAlign.Start
                                            }
                                        )
                                    }
                                }
                            }

                            is LyricStageItem.Interlude -> {
                                InterludeBreathingDots(
                                    startMs = item.startMs,
                                    endMs = item.endMs,
                                    isPlaying = isPlaying,
                                    alignment = settings.alignment,
                                    dotColor = primaryTextColor,
                                    positionMsProvider = positionMsProvider
                                )
                            }

                            is LyricStageItem.Line -> {
                                val isCurrent = lyrics.isSynced && item.lineIndex == activeLineIndex
                                val distance = if (!lyrics.isSynced || activeLineIndex < 0) {
                                    0
                                } else {
                                    abs(item.lineIndex - activeLineIndex)
                                }

                                LyricLineItemRow(
                                    line = item.line,
                                    isSynced = lyrics.isSynced,
                                    isActive = isCurrent,
                                    distanceFromActive = distance,
                                    isUserScrolling = isUserScrolling,
                                    settings = settings,
                                    primaryTextColor = primaryTextColor,
                                    secondaryTextColor = secondaryTextColor,
                                    positionMsProvider = positionMsProvider,
                                    onClick = {
                                        if (lyrics.isSynced) {
                                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            onSeekTo(item.line.startMs)
                                            isUserScrolling = false
                                            scope.launch {
                                                val targetIdx = lineIndexToItemIndex[item.lineIndex]
                                                if (targetIdx != null) {
                                                    listState.animateScrollToItem(targetIdx, 0)
                                                }
                                            }
                                        }
                                    },
                                    onLongClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        onCopyLine(item.line)
                                    }
                                )
                            }
                        }
                    }
                }

                // Manual Scroll Seek Guide Overlay positioned right at 34% height
                val seekTarget = hoveredSeekLine
                androidx.compose.animation.AnimatedVisibility(
                    visible = isUserScrolling && seekTarget != null,
                    enter = fadeIn(tween(150)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = (viewportHeight * 0.34f - 14.dp).coerceAtLeast(0.dp))
                ) {
                    if (seekTarget != null) {
                        LyricSeekGuideBar(
                            timestampText = formatDurationMs(seekTarget.startMs),
                            lineColor = secondaryTextColor.copy(alpha = 0.45f),
                            pillBgColor = if (isAmbient) Color(0x55FFFFFF) else MiuixTheme.colorScheme.surfaceContainer,
                            textColor = primaryTextColor,
                            onJumpClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onSeekTo(seekTarget.startMs)
                                isUserScrolling = false
                            }
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun LyricLineItemRow(
    line: LyricLine,
    isSynced: Boolean,
    isActive: Boolean,
    distanceFromActive: Int,
    isUserScrolling: Boolean,
    settings: LyricsDisplaySettings,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    positionMsProvider: () -> Long,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()

    val targetScale = when {
        isPressed -> 0.96f
        !isSynced -> 1f
        isActive -> 1f
        isUserScrolling -> 0.95f
        else -> 0.91f
    }
    val scaleState = animateFloatAsState(
        targetValue = targetScale,
        animationSpec = BusicMotion.bouncySpring(dampingRatio = 0.70f, stiffness = 380f),
        label = "lyricLineScale"
    )

    val targetAlpha = when {
        !isSynced -> 0.92f
        isActive -> 1f
        isUserScrolling -> 0.68f
        distanceFromActive <= 1 -> 0.38f
        else -> 0.25f
    }
    val alphaState = animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(260),
        label = "lyricLineAlpha"
    )

    val targetBlurDp = when {
        !isSynced || isActive || isUserScrolling || !settings.enableDepthBlur -> 0.dp
        distanceFromActive == 1 -> 0.9.dp
        distanceFromActive == 2 -> 1.8.dp
        else -> 2.8.dp
    }
    val blurDp by animateDpAsState(
        targetValue = targetBlurDp,
        animationSpec = tween(220),
        label = "lyricLineBlur"
    )

    val isCentered = settings.alignment == LyricAlignment.CENTER
    val isRightAligned = !isCentered && line.isDuet
    val align = when {
        isCentered -> Alignment.CenterHorizontally
        isRightAligned -> Alignment.End
        else -> Alignment.Start
    }
    val textAlign = when {
        isCentered -> TextAlign.Center
        isRightAligned -> TextAlign.End
        else -> TextAlign.Start
    }
    val flowArrangement = when {
        isCentered -> Arrangement.Center
        isRightAligned -> Arrangement.End
        else -> Arrangement.Start
    }
    val origin = when {
        isCentered -> TransformOrigin.Center
        isRightAligned -> TransformOrigin(1f, 0.5f)
        else -> TransformOrigin(0f, 0.5f)
    }

    val effectiveMainSp = if (line.isBackground) {
        (settings.fontSize.mainSp * 0.78f).toInt().coerceAtLeast(15)
    } else {
        settings.fontSize.mainSp
    }
    val mainFontSize = effectiveMainSp.sp
    val mainLineHeight = (effectiveMainSp * 1.36f).sp
    val subFontSize = settings.fontSize.subSp.sp
    val subLineHeight = (settings.fontSize.subSp * 1.35f).sp
    val effectivePrimaryColor = if (line.isBackground) {
        primaryTextColor.copy(alpha = if (isActive) 0.86f else 0.78f)
    } else {
        primaryTextColor
    }

    val showRomaji = (settings.secondaryMode == LyricSecondaryMode.ROMAJI ||
        settings.secondaryMode == LyricSecondaryMode.BOTH) && !line.romaji.isNullOrBlank()
    val showTranslation = (settings.secondaryMode == LyricSecondaryMode.TRANSLATION ||
        settings.secondaryMode == LyricSecondaryMode.BOTH) && !line.translation.isNullOrBlank()

    val useWordKaraoke = isSynced && isActive && settings.enableWordKaraoke && line.words.isNotEmpty()

    Column(
        horizontalAlignment = align,
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (blurDp > 0.1.dp) {
                    Modifier.blur(blurDp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                }
            )
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
                alpha = alphaState.value
                transformOrigin = origin
            }
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(vertical = 3.dp, horizontal = 2.dp)
    ) {
        if (useWordKaraoke) {
            WordKaraokeLine(
                words = line.words,
                horizontalArrangement = flowArrangement,
                fontSizeSp = effectiveMainSp,
                activeColor = effectivePrimaryColor,
                dimColor = effectivePrimaryColor.copy(alpha = 0.30f),
                positionMsProvider = positionMsProvider
            )
        } else {
            Text(
                text = line.text,
                fontSize = mainFontSize,
                lineHeight = mainLineHeight,
                fontWeight = if (isActive || !isSynced) FontWeight.Bold else FontWeight.SemiBold,
                color = effectivePrimaryColor,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showRomaji) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = line.romaji.orEmpty(),
                fontSize = (settings.fontSize.subSp - 1).coerceAtLeast(12).sp,
                lineHeight = subLineHeight,
                fontWeight = FontWeight.Medium,
                color = secondaryTextColor.copy(alpha = if (isActive) 0.78f else 0.70f),
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (showTranslation) {
            Spacer(modifier = Modifier.height(5.dp))
            Text(
                text = line.translation.orEmpty(),
                fontSize = subFontSize,
                lineHeight = subLineHeight,
                fontWeight = FontWeight.Medium,
                color = if (isActive) primaryTextColor.copy(alpha = 0.78f) else secondaryTextColor,
                textAlign = textAlign,
                modifier = Modifier.fillMaxWidth()
            )
        }

        val bg = line.backgroundLine
        if (bg != null && bg.text.isNotBlank()) {
            val bgSp = (settings.fontSize.mainSp * 0.72f).toInt().coerceAtLeast(14)
            val bgColor = primaryTextColor.copy(alpha = if (isActive) 0.78f else 0.62f)
            val useBgKaraoke = isSynced && isActive && settings.enableWordKaraoke && bg.words.isNotEmpty()
            Spacer(modifier = Modifier.height(6.dp))
            if (useBgKaraoke) {
                WordKaraokeLine(
                    words = bg.words,
                    horizontalArrangement = flowArrangement,
                    fontSizeSp = bgSp,
                    activeColor = bgColor,
                    dimColor = bgColor.copy(alpha = 0.32f),
                    positionMsProvider = positionMsProvider
                )
            } else {
                Text(
                    text = bg.text,
                    fontSize = bgSp.sp,
                    lineHeight = (bgSp * 1.35f).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = bgColor,
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            val showBgRomaji = (settings.secondaryMode == LyricSecondaryMode.ROMAJI ||
                settings.secondaryMode == LyricSecondaryMode.BOTH) && !bg.romaji.isNullOrBlank()
            val showBgTranslation = (settings.secondaryMode == LyricSecondaryMode.TRANSLATION ||
                settings.secondaryMode == LyricSecondaryMode.BOTH) && !bg.translation.isNullOrBlank()

            if (showBgRomaji) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = bg.romaji.orEmpty(),
                    fontSize = (settings.fontSize.subSp - 2).coerceAtLeast(11).sp,
                    lineHeight = ((settings.fontSize.subSp - 2).coerceAtLeast(11) * 1.32f).sp,
                    fontWeight = FontWeight.Medium,
                    color = secondaryTextColor.copy(alpha = if (isActive) 0.68f else 0.56f),
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (showBgTranslation) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = bg.translation.orEmpty(),
                    fontSize = (settings.fontSize.subSp - 1).coerceAtLeast(12).sp,
                    lineHeight = ((settings.fontSize.subSp - 1).coerceAtLeast(12) * 1.32f).sp,
                    fontWeight = FontWeight.Medium,
                    color = secondaryTextColor.copy(alpha = if (isActive) 0.72f else 0.60f),
                    textAlign = textAlign,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/**
 * Draw-phase GPU word-by-word karaoke sweep supporting YRC / TTML / QRC / KRC / ESLRC / LYS:
 * zero recomposition at 60/120fps.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WordKaraokeLine(
    words: List<LyricWord>,
    horizontalArrangement: Arrangement.Horizontal,
    fontSizeSp: Int,
    activeColor: Color,
    dimColor: Color,
    positionMsProvider: () -> Long
) {
    val lineHeightSp = (fontSizeSp * 1.36f).sp
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = horizontalArrangement,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        words.forEach { word ->
            Text(
                text = word.text,
                fontSize = fontSizeSp.sp,
                lineHeight = lineHeightSp,
                fontWeight = FontWeight.Bold,
                color = activeColor,
                modifier = Modifier
                    .graphicsLayer {
                        compositingStrategy = CompositingStrategy.Offscreen
                        val now = positionMsProvider()
                        val progress = ((now - word.startMs).toFloat() / word.durationMs.coerceAtLeast(1L).toFloat())
                            .coerceIn(0f, 1f)
                        val liftPx = (-1.6f).dp.toPx()
                        translationY = if (progress <= 0f) {
                            0f
                        } else if (progress >= 1f) {
                            liftPx
                        } else {
                            liftPx * sin(progress * (PI / 2.0)).toFloat()
                        }
                    }
                    .drawWithContent {
                        drawContent()
                        val now = positionMsProvider()
                        val progress = ((now - word.startMs).toFloat() / word.durationMs.coerceAtLeast(1L).toFloat())
                            .coerceIn(0f, 1f)
                        when {
                            progress <= 0f -> {
                                drawRect(color = dimColor, blendMode = BlendMode.SrcIn)
                            }
                            progress >= 1f -> {
                                drawRect(color = activeColor, blendMode = BlendMode.SrcIn)
                            }
                            else -> {
                                val feather = 0.14f
                                val softStart = (progress - feather * 0.45f).coerceIn(0f, 1f)
                                val softEnd = (progress + feather * 0.55f).coerceIn(softStart + 0.001f, 1f)
                                drawRect(
                                    brush = Brush.horizontalGradient(
                                        0f to activeColor,
                                        softStart to activeColor,
                                        softEnd to dimColor,
                                        1f to dimColor
                                    ),
                                    blendMode = BlendMode.SrcIn
                                )
                            }
                        }
                    }
            )
        }
    }
}

/**
 * Three breathing dots shown only during long intros (>3.5s) or instrumental interludes (>4.5s).
 */
@Composable
private fun InterludeBreathingDots(
    startMs: Long,
    endMs: Long,
    isPlaying: Boolean,
    alignment: LyricAlignment,
    dotColor: Color,
    positionMsProvider: () -> Long
) {
    val visible by remember(startMs, endMs) {
        derivedStateOf {
            val now = positionMsProvider()
            now in startMs until (endMs - 250L).coerceAtLeast(startMs)
        }
    }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)) + expandVertically(tween(260)),
        exit = fadeOut(tween(220)) + shrinkVertically(tween(220))
    ) {
        val pulse = if (isPlaying) {
            val transition = rememberInfiniteTransition(label = "interludeDots")
            transition.animateFloat(
                initialValue = 0.88f,
                targetValue = 1.15f,
                animationSpec = infiniteRepeatable(
                    animation = tween(1200, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "dotScale"
            )
        } else {
            remember { mutableStateOf(1f) }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp),
            contentAlignment = if (alignment == LyricAlignment.CENTER) Alignment.Center else Alignment.CenterStart
        ) {
            Canvas(modifier = Modifier.size(width = 44.dp, height = 14.dp)) {
                val now = positionMsProvider()
                val total = (endMs - startMs).coerceAtLeast(1L).toFloat()
                val frac = ((now - startMs).toFloat() / total).coerceIn(0f, 1f)
                val baseRadius = 3.8.dp.toPx()
                val spacing = 13.dp.toPx()
                val cy = size.height / 2f
                val breath = pulse.value

                for (i in 0..2) {
                    val seg = ((frac - i * 0.30f) / 0.35f).coerceIn(0f, 1f)
                    val dotAlpha = 0.22f + seg * 0.78f
                    val r = baseRadius * (0.92f + seg * 0.14f) * if (seg > 0f && seg < 1f) breath else 1f
                    drawCircle(
                        color = dotColor.copy(alpha = dotAlpha),
                        radius = r,
                        center = Offset(baseRadius + spacing * i, cy)
                    )
                }
            }
        }
    }
}

@Composable
private fun LyricSeekGuideBar(
    timestampText: String,
    lineColor: Color,
    pillBgColor: Color,
    textColor: Color,
    onJumpClick: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .clip(CircleShape)
                .background(pillBgColor)
                .padding(horizontal = 9.dp, vertical = 3.dp)
        ) {
            Text(
                text = timestampText,
                style = MiuixTheme.textStyles.footnote1,
                fontWeight = FontWeight.SemiBold,
                color = textColor
            )
        }

        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(1.dp)
        ) {
            drawLine(
                color = lineColor,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = 1.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f), 0f)
            )
        }

        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(CircleShape)
                .background(pillBgColor)
                .bouncyClickable(pressedScale = 0.82f, onClick = onJumpClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = BusicIcons.Play,
                contentDescription = stringResource(R.string.lyric_seek_here),
                tint = textColor,
                modifier = Modifier.size(14.dp)
            )
        }
    }
}

@Composable
private fun LyricsUtilityToolbar(
    sourceLabel: String?,
    hasSecondary: Boolean,
    secondaryMode: LyricSecondaryMode,
    stemConfig: StemSeparationConfig,
    offsetMs: Long,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    pillBgColor: Color,
    accentColor: Color,
    onCycleSecondary: () -> Unit,
    onOpenStemMixer: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenMatch: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (hasSecondary) {
                Row(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBgColor)
                        .bouncyClickable(pressedScale = 0.88f, onClick = onCycleSecondary)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Text(
                        text = stringResource(secondaryMode.shortLabelRes),
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.Bold,
                        color = if (secondaryMode == LyricSecondaryMode.NONE) secondaryTextColor else primaryTextColor
                    )
                    Text(
                        text = stringResource(secondaryMode.labelRes),
                        style = MiuixTheme.textStyles.footnote1,
                        color = secondaryTextColor
                    )
                }
            }

            // Real-time Vocal/Accompaniment Stem Mixer quick capsule
            Row(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(
                        if (stemConfig.enabled) accentColor.copy(alpha = 0.22f) else pillBgColor
                    )
                    .bouncyClickable(pressedScale = 0.88f, onClick = onOpenStemMixer)
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = BusicIcons.StemMix,
                    contentDescription = stringResource(R.string.stem_realtime_desc),
                    tint = if (stemConfig.enabled) accentColor else primaryTextColor,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = stemConfig.localizedBadgeLabel(),
                    style = MiuixTheme.textStyles.footnote1,
                    fontWeight = if (stemConfig.enabled) FontWeight.Bold else FontWeight.Medium,
                    color = if (stemConfig.enabled) accentColor else primaryTextColor
                )
            }

            if (offsetMs != 0L) {
                val sign = if (offsetMs > 0L) "+" else ""
                val text = "${sign}${"%.1f".format(offsetMs / 1000f)}s"
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBgColor)
                        .bouncyClickable(pressedScale = 0.88f, onClick = onOpenSettings)
                        .padding(horizontal = 9.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.footnote1,
                        fontWeight = FontWeight.SemiBold,
                        color = accentColor
                    )
                }
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!sourceLabel.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(pillBgColor)
                        .bouncyClickable(pressedScale = 0.90f, onClick = onOpenMatch)
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text(
                        text = sourceLabel,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = secondaryTextColor
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(pillBgColor)
                    .bouncyClickable(pressedScale = 0.84f, onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = BusicIcons.Tune,
                    contentDescription = stringResource(R.string.lyric_settings_title),
                    tint = primaryTextColor,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun LyricsLoadingSkeleton(
    barColor: Color,
    captionColor: Color
) {
    val transition = rememberInfiniteTransition(label = "lyricSkeleton")
    val pulse by transition.animateFloat(
        initialValue = 0.16f,
        targetValue = 0.42f,
        animationSpec = infiniteRepeatable(
            animation = tween(950, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lyricSkeletonAlpha"
    )
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.Start
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.76f)
                .height(22.dp)
                .clip(CircleShape)
                .background(barColor.copy(alpha = pulse))
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.56f)
                .height(18.dp)
                .clip(CircleShape)
                .background(barColor.copy(alpha = pulse * 0.78f))
        )
        Spacer(modifier = Modifier.height(14.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.86f)
                .height(22.dp)
                .clip(CircleShape)
                .background(barColor.copy(alpha = pulse * 0.65f))
        )
        Spacer(modifier = Modifier.height(18.dp))
        Text(
            text = stringResource(R.string.lyric_loading),
            style = MiuixTheme.textStyles.footnote1,
            color = captionColor
        )
    }
}

@Composable
private fun LyricsPureMusicView(
    track: AudioTrack,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    pillBgColor: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(54.dp)
                .clip(CircleShape)
                .background(pillBgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = BusicIcons.Music,
                contentDescription = null,
                tint = primaryTextColor.copy(alpha = 0.85f),
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.lyric_pure_music_title),
            style = MiuixTheme.textStyles.title3,
            fontWeight = FontWeight.Bold,
            color = primaryTextColor,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = "${track.artist} · ${track.album}",
            style = MiuixTheme.textStyles.footnote1,
            color = secondaryTextColor,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun LyricsEmptyOrErrorView(
    title: String,
    subtitle: String,
    primaryTextColor: Color,
    secondaryTextColor: Color,
    pillBgColor: Color,
    primaryBtnBg: Color,
    primaryBtnFg: Color,
    onOpenMatch: () -> Unit,
    onRetry: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(pillBgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = BusicIcons.Lyrics,
                contentDescription = null,
                tint = secondaryTextColor,
                modifier = Modifier.size(24.dp)
            )
        }
        Spacer(modifier = Modifier.height(14.dp))
        Text(
            text = title,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Bold,
            color = primaryTextColor,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = subtitle,
            style = MiuixTheme.textStyles.footnote1,
            color = secondaryTextColor,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(18.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(primaryBtnBg)
                    .bouncyClickable(pressedScale = 0.90f, onClick = onOpenMatch)
                    .padding(horizontal = 18.dp, vertical = 9.dp)
            ) {
                Text(
                    text = stringResource(R.string.lyric_action_match),
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.SemiBold,
                    color = primaryBtnFg
                )
            }
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(pillBgColor)
                    .bouncyClickable(pressedScale = 0.90f, onClick = onRetry)
                    .padding(horizontal = 16.dp, vertical = 9.dp)
            ) {
                Text(
                    text = stringResource(R.string.common_retry),
                    style = MiuixTheme.textStyles.body2,
                    fontWeight = FontWeight.Medium,
                    color = primaryTextColor
                )
            }
        }
    }
}

internal fun findActiveLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
    if (lines.isEmpty() || positionMs < lines.first().startMs) return -1
    var low = 0
    var high = lines.lastIndex
    var ans = -1
    while (low <= high) {
        val mid = (low + high) ushr 1
        if (lines[mid].startMs <= positionMs) {
            ans = mid
            low = mid + 1
        } else {
            high = mid - 1
        }
    }
    return ans
}
