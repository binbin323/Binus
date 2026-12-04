package cn.bin.busic.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import cn.bin.busic.R
import cn.bin.busic.data.qqmusic.QqMusicAccount
import cn.bin.busic.data.qqmusic.QqMusicLibraryState
import cn.bin.busic.data.qqmusic.QqMusicPlaylist
import cn.bin.busic.i18n.formatTrackCountLabel
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.ui.components.ActionEmptyCard
import cn.bin.busic.ui.components.BusicCircularLoadingCard
import cn.bin.busic.ui.components.MiniPlayerDockContentPadding
import cn.bin.busic.ui.components.groupedTrackItems
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun QqMusicLibraryScreen(
    state: QqMusicLibraryState,
    account: QqMusicAccount?,
    currentTrackId: String?,
    isPlaying: Boolean,
    onBack: () -> Unit,
    onClosePlaylist: () -> Unit,
    onAccount: () -> Unit,
    onSearch: () -> Unit,
    onRefresh: () -> Unit,
    onCreate: () -> Unit,
    onOpenLiked: () -> Unit,
    onOpenPlaylist: (QqMusicPlaylist) -> Unit,
    onPlay: (AudioTrack, List<AudioTrack>) -> Unit,
    onMore: (AudioTrack) -> Unit,
    onRemove: (AudioTrack) -> Unit
) {
    val playlist = state.selected
    val back = if (playlist == null) onBack else onClosePlaylist
    BackHandler(enabled = playlist != null, onBack = back)
    val title = when {
        playlist == null -> stringResource(R.string.qq_music_title)
        playlist.isLiked -> stringResource(R.string.qq_music_liked)
        else -> playlist.name
    }
    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = title,
                backdrop = null,
                progressiveBlur = false,
                navigationIcon = {
                    GlassIconButton(onClick = back, modifier = Modifier.padding(start = 12.dp)) {
                        Icon(BusicIcons.Back, contentDescription = stringResource(R.string.common_back))
                    }
                },
                actions = {
                    GlassIconButton(onClick = onSearch) {
                        Icon(BusicIcons.Search, contentDescription = stringResource(R.string.search_online_title))
                    }
                    if (account != null) {
                        GlassIconButton(onClick = onRefresh, modifier = Modifier.padding(end = 12.dp)) {
                            Icon(BusicIcons.Refresh, contentDescription = stringResource(R.string.common_refresh))
                        }
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = rememberExtraPaddingValues(padding, extraTop = 8.dp, extraBottom = MiniPlayerDockContentPadding),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (playlist == null) {
                item("account") {
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        QqMusicAccountPreference(account, onAccount, showAvatar = true)
                        if (account != null) {
                            ArrowPreference(title = stringResource(R.string.qq_music_liked),
                                onClick = { if (!state.isBusy) onOpenLiked() })
                            ArrowPreference(title = stringResource(R.string.dialog_new_playlist_title),
                                onClick = { if (!state.isBusy) onCreate() })
                        }
                    }
                }
                items(state.playlists.filterNot { it.isLiked }, key = { it.directoryId }) { row ->
                    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp)) {
                        ArrowPreference(title = row.name, summary = formatTrackCountLabel(row.count),
                            onClick = { if (!state.isBusy) onOpenPlaylist(row) })
                    }
                }
            } else {
                if (!state.isBusy && state.error == null && state.tracks.isEmpty()) {
                    item("empty") {
                        ActionEmptyCard(title = stringResource(R.string.qq_music_empty_playlist),
                            description = stringResource(R.string.qq_music_empty_playlist_hint),
                            actionLabel = stringResource(R.string.common_search), onActionClick = onSearch,
                            modifier = Modifier.padding(horizontal = 12.dp))
                    }
                }
                groupedTrackItems(
                    tracks = state.tracks,
                    currentTrackId = currentTrackId,
                    isPlaying = isPlaying,
                    onTrackClick = { onPlay(it, state.tracks) },
                    onTrackMore = onMore,
                    keyPrefix = "qq_playlist",
                    trailingAction = { track ->
                        IconButton(onClick = { if (!state.isBusy) onRemove(track) }, modifier = Modifier.padding(end = 8.dp)) {
                            Icon(BusicIcons.Delete, contentDescription = stringResource(R.string.qq_music_remove_track),
                                tint = MiuixTheme.colorScheme.error)
                        }
                    }
                )
            }
            if (state.isBusy) item("loading") {
                BusicCircularLoadingCard(stringResource(R.string.common_loading), Modifier.padding(horizontal = 12.dp))
            }
            state.error?.let { error ->
                item("error") {
                    Text(stringResource(error), style = MiuixTheme.textStyles.body2, color = MiuixTheme.colorScheme.error,
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp))
                }
            }
        }
    }
}

@Composable
internal fun QqMusicPlaylistPicker(
    state: QqMusicLibraryState,
    backdrop: LayerBackdrop,
    onAdd: (QqMusicPlaylist) -> Unit,
    onDismiss: () -> Unit
) {
    GlassDialog(show = state.addingTrack != null, backdrop = backdrop,
        title = stringResource(R.string.qq_music_add_to_playlist), onDismissRequest = onDismiss) {
        val choices = state.playlists.filterNot { it.isLiked }
        if (state.isBusy) BusicCircularLoadingCard(stringResource(R.string.common_loading))
        state.error?.let { Text(stringResource(it), color = MiuixTheme.colorScheme.error) }
        if (choices.isEmpty() && !state.isBusy && state.error == null) {
            Text(stringResource(R.string.qq_music_no_created_playlists), style = MiuixTheme.textStyles.body2)
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 310.dp), contentPadding = PaddingValues(vertical = 4.dp)) {
                items(choices, key = { it.directoryId }) { row ->
                    ArrowPreference(title = row.name, summary = formatTrackCountLabel(row.count),
                        onClick = { if (!state.isBusy) onAdd(row) })
                }
            }
        }
    }
}
