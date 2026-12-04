package cn.bin.busic.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import cn.bin.busic.R
import cn.bin.busic.data.qqmusic.QqMusicAccount
import cn.bin.busic.data.qqmusic.QqMusicLoginMethod
import cn.bin.busic.data.qqmusic.QqMusicQrStatus
import cn.bin.busic.data.qqmusic.QqMusicQrUiState
import cn.bin.busic.data.qqmusic.QqMusicUiState
import cn.bin.busic.model.paletteForSeed
import cn.bin.busic.ui.components.SourceIconBadge
import cn.bin.busic.ui.components.TrackArtwork
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.theme.QqMusicAccent
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun QqMusicAccountPreference(
    account: QqMusicAccount?,
    onClick: () -> Unit,
    showAvatar: Boolean = false
) {
    ArrowPreference(
        title = stringResource(R.string.qq_music_title),
        summary = account?.nickname ?: stringResource(R.string.qq_music_tap_sign_in),
        startAction = {
            if (showAvatar && account != null) {
                QqMusicAvatar(account, Modifier.padding(end = 12.dp).size(48.dp))
            } else {
                SourceIconBadge(icon = BusicIcons.Music, tint = QqMusicAccent)
            }
        },
        endActions = {
            Text(
                text = stringResource(if (account == null) R.string.qq_music_signed_out else R.string.qq_music_signed_in),
                style = MiuixTheme.textStyles.body2,
                color = if (account == null) MiuixTheme.colorScheme.onSurfaceVariantActions else MiuixTheme.colorScheme.primary
            )
        },
        onClick = onClick
    )
}

@Composable
internal fun QqMusicAccountDialog(
    state: QqMusicUiState,
    backdrop: LayerBackdrop,
    onDismiss: () -> Unit,
    onSelectMethod: (QqMusicLoginMethod) -> Unit,
    onSaveAndOpenApp: () -> Unit,
    onSignOut: () -> Unit
) {
    val account = state.account
    GlassDialog(
        show = state.isOpen,
        backdrop = backdrop,
        title = stringResource(if (account == null) R.string.qq_music_login_title else R.string.qq_music_title),
        onDismissRequest = onDismiss
    ) {
        when {
            account != null -> Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    QqMusicAvatar(account, Modifier.size(56.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(account.nickname, style = MiuixTheme.textStyles.title4)
                        Text(
                            stringResource(R.string.qq_music_account_id, account.id),
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
                if (state.signOutFailed) {
                    Text(
                        stringResource(R.string.qq_music_sign_out_failed),
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    GlassDialogButton(
                        onClick = onDismiss,
                        role = GlassDialogButtonRole.Normal,
                        enabled = !state.isSigningOut,
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(R.string.common_cancel), style = MiuixTheme.textStyles.button) }
                    GlassDialogButton(
                        onClick = onSignOut,
                        role = GlassDialogButtonRole.Primary,
                        enabled = !state.isSigningOut,
                        modifier = Modifier.weight(1f)
                    ) { Text(stringResource(R.string.qq_music_sign_out), style = MiuixTheme.textStyles.button) }
                }
            }
            state.qr != null -> QqMusicQrContent(state.qr, onSelectMethod, onSaveAndOpenApp)
            state.isRestoring -> Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(progress = null, size = 28.dp, strokeWidth = 3.dp)
            }
        }
    }
}

@Composable
private fun QqMusicQrContent(
    qr: QqMusicQrUiState,
    onSelectMethod: (QqMusicLoginMethod) -> Unit,
    onSaveAndOpenApp: () -> Unit
) {
    val methods = QqMusicLoginMethod.entries
    val appName = stringResource(qr.method.appNameRes)
    val error = qr.error ?: qr.appMessage?.takeUnless { it == R.string.qq_music_qr_saved_opened }
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        TabRowWithContour(
            tabs = methods.map { stringResource(it.tabLabelRes) },
            selectedTabIndex = qr.method.ordinal,
            onTabSelected = { index -> if (methods[index] != qr.method) onSelectMethod(methods[index]) }
        )
        Box(
            modifier = Modifier.size(184.dp).squircleClip(18.dp).background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            val bitmap = qr.image
            when {
                bitmap != null -> Image(
                    bitmap = remember(bitmap) { bitmap.asImageBitmap() },
                    contentDescription = stringResource(R.string.qq_music_qr_accessibility, appName),
                    filterQuality = FilterQuality.None,
                    modifier = Modifier.fillMaxSize()
                )
                qr.status == QqMusicQrStatus.LOADING || qr.status == QqMusicQrStatus.SAVING -> {
                    CircularProgressIndicator(progress = null, size = 28.dp, strokeWidth = 3.dp)
                }
                else -> Text(
                    text = stringResource(R.string.qq_music_qr_unavailable),
                    style = MiuixTheme.textStyles.body2,
                    color = Color.DarkGray,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
        Text(
            text = stringResource(qr.error ?: qr.appMessage ?: qr.status.message, appName),
            style = MiuixTheme.textStyles.footnote1,
            color = if (error != null) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary,
            textAlign = TextAlign.Center
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            GlassDialogButton(
                onClick = { onSelectMethod(qr.method) },
                role = GlassDialogButtonRole.Normal,
                enabled = qr.status != QqMusicQrStatus.LOADING && qr.status != QqMusicQrStatus.SAVING,
                modifier = Modifier.weight(1f)
            ) { Text(stringResource(R.string.common_refresh), style = MiuixTheme.textStyles.button) }
            GlassDialogButton(
                onClick = onSaveAndOpenApp,
                role = GlassDialogButtonRole.Primary,
                enabled = qr.canOpenApp && !qr.openingApp,
                modifier = Modifier.weight(1.5f)
            ) {
                Text(
                    text = if (qr.openingApp) stringResource(R.string.qq_music_qr_saving)
                    else stringResource(R.string.qq_music_save_and_open, appName),
                    style = MiuixTheme.textStyles.button,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
private fun QqMusicAvatar(account: QqMusicAccount, modifier: Modifier) {
    TrackArtwork(
        trackUri = null,
        albumArtUri = account.avatarUrl,
        palette = paletteForSeed(account.id),
        cornerRadius = 28.dp,
        maxSizePx = 192,
        modifier = modifier
    )
}
