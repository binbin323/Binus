package cn.bin.busic.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.bin.busic.R
import cn.bin.busic.i18n.isUnknownArtistName
import cn.bin.busic.i18n.localizedAlbum
import cn.bin.busic.i18n.localizedArtist
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.LyricAlignment
import cn.bin.busic.model.LyricBinding
import cn.bin.busic.model.toLyricBinding
import cn.bin.busic.model.LyricBackgroundStyle
import cn.bin.busic.model.LyricBottomControlStyle
import cn.bin.busic.model.LyricFontSize
import cn.bin.busic.model.LyricsDisplaySettings
import cn.bin.busic.model.LyricsLoadState
import cn.bin.busic.playback.PlaybackSnapshot
import cn.bin.busic.ui.components.MiniEqualizerBars
import cn.bin.busic.ui.components.TrackArtwork
import cn.bin.busic.ui.components.groupedCardShape
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.motion.bouncyClickable
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical

@Composable
fun LyricsSettingsBottomSheet(
    show: Boolean,
    backdrop: LayerBackdrop,
    settings: LyricsDisplaySettings,
    lyricsState: LyricsLoadState,
    offsetMs: Long,
    hasManualBinding: Boolean,
    onDismiss: () -> Unit,
    onAdjustOffset: (Long) -> Unit,
    onResetOffset: () -> Unit,
    onUpdateSettings: ((LyricsDisplaySettings) -> LyricsDisplaySettings) -> Unit,
    onOpenManualMatch: () -> Unit,
    onClearManualBinding: () -> Unit,
    onReloadLyrics: () -> Unit
) {
    val context = LocalContext.current
    var copiedFeedback by remember(show) { mutableStateOf(false) }

    LaunchedEffect(copiedFeedback) {
        if (copiedFeedback) {
            delay(1600L)
            copiedFeedback = false
        }
    }

    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        progressiveBlur = false,
        title = stringResource(R.string.lyric_settings_title),
        onDismissRequest = onDismiss
    ) { sheetPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .verticalScroll(rememberScrollState())
                .padding(sheetPadding)
                .padding(top = 4.dp, bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Time Axis Offset Control
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.lyric_offset_title),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.SemiBold,
                        color = MiuixTheme.colorScheme.onSurface
                    )
                    val sign = if (offsetMs > 0L) "+" else ""
                    Text(
                        text = "${sign}${"%.1f".format(offsetMs / 1000f)}s",
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Bold,
                        color = if (offsetMs == 0L) {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        } else {
                            MiuixTheme.colorScheme.primary
                        }
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OffsetStepButton("-0.5s", Modifier.weight(1f)) { onAdjustOffset(-500L) }
                    OffsetStepButton("-0.1s", Modifier.weight(1f)) { onAdjustOffset(-100L) }
                    OffsetStepButton(
                        stringResource(R.string.common_reset),
                        Modifier.weight(1f),
                        highlighted = offsetMs != 0L
                    ) { onResetOffset() }
                    OffsetStepButton("+0.1s", Modifier.weight(1f)) { onAdjustOffset(100L) }
                    OffsetStepButton("+0.5s", Modifier.weight(1f)) { onAdjustOffset(500L) }
                }
            }

            // 2. Visual & Typography Choices
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(14.dp)
            ) {
                OptionPillRow(
                    label = stringResource(R.string.lyric_bg_style_label),
                    options = LyricBackgroundStyle.entries.map { stringResource(it.labelRes) },
                    selectedIndex = LyricBackgroundStyle.entries.indexOf(settings.backgroundStyle),
                    onSelect = { idx ->
                        onUpdateSettings { it.copy(backgroundStyle = LyricBackgroundStyle.entries[idx]) }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                OptionPillRow(
                    label = stringResource(R.string.lyric_alignment_label),
                    options = LyricAlignment.entries.map { stringResource(it.labelRes) },
                    selectedIndex = LyricAlignment.entries.indexOf(settings.alignment),
                    onSelect = { idx ->
                        onUpdateSettings { it.copy(alignment = LyricAlignment.entries[idx]) }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                OptionPillRow(
                    label = stringResource(R.string.lyric_font_size_label),
                    options = LyricFontSize.entries.map { stringResource(it.labelRes) },
                    selectedIndex = LyricFontSize.entries.indexOf(settings.fontSize),
                    onSelect = { idx ->
                        onUpdateSettings { it.copy(fontSize = LyricFontSize.entries[idx]) }
                    }
                )
                Spacer(modifier = Modifier.height(12.dp))
                OptionPillRow(
                    label = stringResource(R.string.lyric_bottom_controls_label),
                    options = LyricBottomControlStyle.entries.map { stringResource(it.labelRes) },
                    selectedIndex = LyricBottomControlStyle.entries.indexOf(settings.bottomControlStyle),
                    onSelect = { idx ->
                        onUpdateSettings { it.copy(bottomControlStyle = LyricBottomControlStyle.entries[idx]) }
                    }
                )
            }

            // 3. Switches
            Card(modifier = Modifier.fillMaxWidth()) {
                SwitchPreference(
                    checked = settings.enableWordKaraoke,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(enableWordKaraoke = enabled) }
                    },
                    title = stringResource(R.string.lyric_word_karaoke_title),
                    summary = stringResource(R.string.lyric_word_karaoke_summary)
                )
                SwitchPreference(
                    checked = settings.enableDepthBlur,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(enableDepthBlur = enabled) }
                    },
                    title = stringResource(R.string.lyric_depth_blur_title),
                    summary = stringResource(R.string.lyric_depth_blur_summary)
                )
                SwitchPreference(
                    checked = settings.showCoverPreviewLyric,
                    onCheckedChange = { enabled ->
                        onUpdateSettings { it.copy(showCoverPreviewLyric = enabled) }
                    },
                    title = stringResource(R.string.lyric_cover_preview_title),
                    summary = stringResource(R.string.lyric_cover_preview_summary)
                )
            }

            // 4. Source & Clipboard Actions
            val readyLyrics = (lyricsState as? LyricsLoadState.Ready)?.lyrics
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onOpenManualMatch,
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    cornerRadius = 14.dp,
                    minHeight = 42.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.lyric_action_match),
                        style = MiuixTheme.textStyles.button,
                        color = MiuixTheme.colorScheme.onPrimary,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }

                Button(
                    onClick = {
                        onReloadLyrics()
                        onDismiss()
                    },
                    colors = ButtonDefaults.buttonColors(),
                    cornerRadius = 14.dp,
                    minHeight = 42.dp,
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.common_reload),
                        style = MiuixTheme.textStyles.button,
                        color = MiuixTheme.colorScheme.onSecondaryContainer,
                        fontSize = 13.sp,
                        maxLines = 1
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (readyLyrics != null && readyLyrics.lines.isNotEmpty()) {
                    Button(
                        onClick = {
                            val text = readyLyrics.toCopyableText(settings.secondaryMode)
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            cm?.setPrimaryClip(ClipData.newPlainText("busic_lyrics", text))
                            copiedFeedback = true
                        },
                        colors = ButtonDefaults.buttonColors(),
                        cornerRadius = 14.dp,
                        minHeight = 40.dp,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(
                                if (copiedFeedback) R.string.lyric_action_copied_all
                                else R.string.lyric_action_copy_all
                            ),
                            style = MiuixTheme.textStyles.button,
                            color = MiuixTheme.colorScheme.onSecondaryContainer,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }
                }
                if (hasManualBinding) {
                    Button(
                        onClick = {
                            onClearManualBinding()
                            onDismiss()
                        },
                        colors = ButtonDefaults.buttonColors(),
                        cornerRadius = 14.dp,
                        minHeight = 40.dp,
                        insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(R.string.lyric_action_reset_match),
                            style = MiuixTheme.textStyles.button,
                            color = MiuixTheme.colorScheme.error,
                            fontSize = 13.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsMatchBottomSheet(
    show: Boolean,
    backdrop: LayerBackdrop,
    currentTrack: AudioTrack,
    searchResults: List<AudioTrack>,
    isSearching: Boolean,
    errorMessage: String?,
    boundSongId: LyricBinding?,
    onDismiss: () -> Unit,
    onSearch: (String) -> Unit,
    onSelectCandidate: (LyricBinding) -> Unit
) {
    val defaultQuery = remember(currentTrack.id) {
        buildString {
            append(currentTrack.title)
            if (!isUnknownArtistName(currentTrack.artist)) {
                append(' ')
                append(currentTrack.artist)
            }
        }.trim()
    }
    var query by remember(show, currentTrack.id) { mutableStateOf(defaultQuery) }

    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        progressiveBlur = false,
        title = stringResource(R.string.lyric_match_title),
        onDismissRequest = onDismiss
    ) { sheetPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 460.dp)
                .padding(sheetPadding)
                .padding(top = 4.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                TextField(
                    value = query,
                    onValueChange = { query = it },
                    label = stringResource(R.string.lyric_match_hint),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { onSearch(query) }),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { onSearch(query) },
                    colors = ButtonDefaults.buttonColorsPrimary(),
                    cornerRadius = 14.dp,
                    minHeight = 44.dp,
                    insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = stringResource(R.string.common_search),
                        style = MiuixTheme.textStyles.button,
                        color = MiuixTheme.colorScheme.onPrimary,
                        fontSize = 13.sp
                    )
                }
            }

            when {
                isSearching -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(progress = null, size = 26.dp, strokeWidth = 2.8.dp)
                            Text(
                                text = stringResource(R.string.lyric_match_searching),
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }
                }

                !errorMessage.isNullOrBlank() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = errorMessage,
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.error
                        )
                    }
                }

                searchResults.isEmpty() -> {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 28.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = stringResource(R.string.lyric_match_empty_hint),
                            style = MiuixTheme.textStyles.body2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }

                else -> {
                    val count = searchResults.size
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .overScrollVertical(),
                        contentPadding = rememberExtraPaddingValues(
                            base = PaddingValues(0.dp),
                            extraTop = 2.dp,
                            extraBottom = 8.dp
                        )
                    ) {
                        itemsIndexed(
                            items = searchResults,
                            key = { idx, item -> "${idx}_${item.id}" }
                        ) { index, candidate ->
                            val binding = candidate.toLyricBinding() ?: return@itemsIndexed
                            val isBound = boundSongId == binding
                            val shape = groupedCardShape(index, count)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(shape)
                                    .background(MiuixTheme.colorScheme.surfaceContainer)
                                    .clickable { onSelectCandidate(binding) }
                                    .padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                TrackArtwork(
                                    trackUri = null,
                                    albumArtUri = candidate.albumArtUri,
                                    palette = candidate.palette,
                                    cornerRadius = 10.dp,
                                    maxSizePx = 128,
                                    modifier = Modifier.size(42.dp)
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = candidate.title,
                                        style = MiuixTheme.textStyles.body2,
                                        fontWeight = if (isBound) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isBound) {
                                            MiuixTheme.colorScheme.primary
                                        } else {
                                            MiuixTheme.colorScheme.onSurface
                                        },
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${localizedArtist(candidate.artist)} · ${localizedAlbum(candidate.album)} · ${candidate.durationText}",
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                candidate.source.onlineBadge?.let { label ->
                                    Text(label, style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary)
                                }
                                if (isBound) {
                                    Box(
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(MiuixTheme.colorScheme.primary.copy(alpha = 0.14f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = stringResource(R.string.common_current),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MiuixTheme.colorScheme.primary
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
}

@Composable
fun QueueBottomSheet(
    show: Boolean,
    backdrop: LayerBackdrop,
    playback: PlaybackSnapshot,
    onDismiss: () -> Unit,
    onJumpQueueIndex: (Int) -> Unit,
    onRemoveQueueIndex: (Int) -> Unit
) {
    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        progressiveBlur = false,
        title = stringResource(R.string.queue_sheet_title, playback.queue.size),
        onDismissRequest = onDismiss
    ) { sheetPadding ->
        if (playback.queue.isEmpty()) {
            Text(
                text = stringResource(R.string.queue_sheet_empty),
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
                                    text = "${localizedArtist(item.artist)} · ${item.localizedFormatBadge()}",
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
                                    contentDescription = stringResource(R.string.queue_remove_item),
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

@Composable
private fun OffsetStepButton(
    label: String,
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (highlighted) {
                    MiuixTheme.colorScheme.primary.copy(alpha = 0.14f)
                } else {
                    MiuixTheme.colorScheme.secondaryContainer
                }
            )
            .bouncyClickable(pressedScale = 0.90f, onClick = onClick)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.footnote1,
            fontWeight = FontWeight.SemiBold,
            color = if (highlighted) {
                MiuixTheme.colorScheme.primary
            } else {
                MiuixTheme.colorScheme.onSecondaryContainer
            },
            maxLines = 1
        )
    }
}

@Composable
private fun OptionPillRow(
    label: String,
    options: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.width(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            options.forEachIndexed { idx, optLabel ->
                val selected = idx == selectedIndex
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (selected) {
                                MiuixTheme.colorScheme.primary
                            } else {
                                MiuixTheme.colorScheme.secondaryContainer
                            }
                        )
                        .bouncyClickable(pressedScale = 0.90f) { onSelect(idx) }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = optLabel,
                        fontSize = 12.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (selected) {
                            MiuixTheme.colorScheme.onPrimary
                        } else {
                            MiuixTheme.colorScheme.onSecondaryContainer
                        },
                        maxLines = 1
                    )
                }
            }
        }
    }
}
