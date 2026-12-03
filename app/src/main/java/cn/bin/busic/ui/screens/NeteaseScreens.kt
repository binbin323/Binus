package cn.bin.busic.ui.screens

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import cn.bin.busic.R
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.BusicUiState
import cn.bin.busic.DetailPage
import cn.bin.busic.executeWithRetry
import cn.bin.busic.data.netease.NeteaseClient
import cn.bin.busic.data.netease.NeteaseQrState
import cn.bin.busic.data.netease.QrCodeGenerator
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.NeteaseAccount
import cn.bin.busic.model.NeteasePlaylistMeta
import cn.bin.busic.model.paletteForSeed
import cn.bin.busic.ui.components.ActionEmptyCard
import cn.bin.busic.ui.components.BusicCircularLoadingCard
import cn.bin.busic.ui.components.SourceIconBadge
import cn.bin.busic.ui.components.TrackArtwork
import cn.bin.busic.ui.components.groupedTrackItems
import cn.bin.busic.ui.components.rememberExtraPaddingValues
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.theme.NeteaseAccent
import cn.bin.busic.ui.theme.QuickRecentAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextField
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassDialog
import top.yukonga.miuix.kmp.glass.GlassDialogButton
import top.yukonga.miuix.kmp.glass.GlassDialogButtonRole
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.squircle.squircleClip
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
fun NeteaseLoginDialog(
    show: Boolean,
    backdrop: LayerBackdrop,
    onDismiss: () -> Unit,
    onQrConfirmed: () -> Unit,
    onCookieLogin: (String, (Result<NeteaseAccount>) -> Unit) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val qrFetchingText = stringResource(R.string.netease_qr_fetching)
    val qrFetchFailedText = stringResource(R.string.netease_qr_fetch_failed)
    val qrRenderFailedText = stringResource(R.string.netease_qr_render_failed)
    val qrWaitingText = stringResource(R.string.netease_qr_waiting)
    val qrScannedFallbackText = stringResource(R.string.netease_qr_scanned_fallback)
    val qrExpiredText = stringResource(R.string.netease_qr_expired)
    val qrConfirmedText = stringResource(R.string.netease_qr_confirmed)
    val appSavedText = stringResource(R.string.netease_app_saved_launched)
    val appSavedNoAppText = stringResource(R.string.netease_app_saved_no_app)
    val appSaveFailedText = stringResource(R.string.netease_app_save_failed)
    val appNotInstalledText = stringResource(R.string.netease_app_not_installed)
    val appLaunchingText = stringResource(R.string.netease_app_launching)
    val appLoginText = stringResource(R.string.netease_app_login)
    val cookieFailedText = stringResource(R.string.netease_cookie_failed)
    val cookieVerifyingText = stringResource(R.string.netease_cookie_verifying)
    val cookieSubmitText = stringResource(R.string.netease_cookie_submit)
    var tabIndex by remember(show) { mutableIntStateOf(0) }
    var qrRefreshNonce by remember(show) { mutableIntStateOf(0) }
    var qrBitmap by remember(show) { mutableStateOf<ImageBitmap?>(null) }
    var qrUrl by remember(show) { mutableStateOf("") }
    var qrStatusText by remember(show) { mutableStateOf(qrFetchingText) }
    var qrError by remember(show) { mutableStateOf<String?>(null) }
    var qrState by remember(show) { mutableStateOf(NeteaseQrState.WAITING) }
    var scannedNickname by remember(show) { mutableStateOf<String?>(null) }
    var scannedAvatar by remember(show) { mutableStateOf<String?>(null) }
    var appLaunchNotice by remember(show) { mutableStateOf<String?>(null) }
    var isLaunchingApp by remember(show) { mutableStateOf(false) }
    var savedQrUri by remember(show) { mutableStateOf<Uri?>(null) }

    var cookieInput by remember(show) { mutableStateOf("") }
    var cookieError by remember(show) { mutableStateOf<String?>(null) }
    var isSubmittingCookie by remember(show) { mutableStateOf(false) }

    val resumeCheckSignal = remember(show) { Channel<Unit>(Channel.CONFLATED) }

    // Immediately re-check QR confirmation status when returning from NetEase Cloud Music App
    DisposableEffect(lifecycleOwner, show, tabIndex) {
        if (!show || tabIndex != 0) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    resumeCheckSignal.trySend(Unit)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
            }
        }
    }

    // Live PC NetEase QR generation & polling lifecycle
    LaunchedEffect(show, tabIndex, qrRefreshNonce) {
        if (!show || tabIndex != 0) return@LaunchedEffect
        val staleUri = savedQrUri
        if (staleUri != null) {
            savedQrUri = null
            withContext(Dispatchers.IO) { deleteSavedQrQuietly(context, staleUri) }
        }
        qrBitmap = null
        qrUrl = ""
        qrError = null
        appLaunchNotice = null
        qrState = NeteaseQrState.WAITING
        scannedNickname = null
        scannedAvatar = null
        qrStatusText = qrFetchingText

        val keyResult = runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.createQrKey() } }
        val keyData = keyResult.getOrNull()
        if (keyData == null) {
            qrError = keyResult.exceptionOrNull()?.message ?: qrFetchFailedText
            return@LaunchedEffect
        }

        qrUrl = keyData.qrUrl
        val bmp = withContext(Dispatchers.Default) {
            runCatching {
                QrCodeGenerator.encodeToImageBitmap(
                    content = keyData.qrUrl,
                    targetSizePx = 540,
                    quietZoneModules = 3
                )
            }.getOrNull()
        }
        if (bmp == null) {
            qrError = qrRenderFailedText
            return@LaunchedEffect
        }
        qrBitmap = bmp
        qrStatusText = qrWaitingText

        // Drain any stale resume signal before entering poll loop
        resumeCheckSignal.tryReceive()

        while (isActive && show && tabIndex == 0) {
            withTimeoutOrNull(1500L) {
                resumeCheckSignal.receive()
            }
            val check = runCatching { NeteaseClient.checkQrStatus(keyData.key) }.getOrNull() ?: continue
            qrState = check.state
            when (check.state) {
                NeteaseQrState.WAITING -> {
                    if (appLaunchNotice == null) {
                        qrStatusText = qrWaitingText
                    }
                }

                NeteaseQrState.SCANNED -> {
                    appLaunchNotice = null
                    scannedNickname = check.nickname
                    scannedAvatar = check.avatarUrl
                    qrStatusText = AppStrings.get(
                        R.string.netease_qr_scanned,
                        check.nickname ?: qrScannedFallbackText,
                        fallback = "%1\$s — confirm in NetEase Cloud Music"
                    )
                }

                NeteaseQrState.EXPIRED -> {
                    appLaunchNotice = null
                    qrStatusText = qrExpiredText
                    delay(700L)
                    qrRefreshNonce++
                    return@LaunchedEffect
                }

                NeteaseQrState.CONFIRMED -> {
                    appLaunchNotice = null
                    val cleanupUri = savedQrUri
                    if (cleanupUri != null) {
                        savedQrUri = null
                        withContext(Dispatchers.IO) { deleteSavedQrQuietly(context, cleanupUri) }
                    }
                    qrStatusText = qrConfirmedText
                    onQrConfirmed()
                    return@LaunchedEffect
                }
            }
        }
    }

    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = stringResource(R.string.netease_login_title),
        onDismissRequest = onDismiss
    ) {
        TabRowWithContour(
            tabs = listOf(
                stringResource(R.string.netease_tab_qr),
                stringResource(R.string.netease_tab_cookie)
            ),
            selectedTabIndex = tabIndex,
            onTabSelected = { tabIndex = it }
        )
        Spacer(modifier = Modifier.height(14.dp))

        if (tabIndex == 0) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(192.dp)
                        .squircleClip(18.dp)
                        .background(Color.White)
                        .padding(10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    val bmp = qrBitmap
                    when {
                        bmp != null -> {
                            Image(
                                bitmap = bmp,
                                contentDescription = stringResource(R.string.netease_qr_desc),
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        qrError != null -> {
                            Text(
                                text = stringResource(R.string.common_load_failed),
                                style = MiuixTheme.textStyles.body2,
                                color = Color(0xFF888888),
                                textAlign = TextAlign.Center
                            )
                        }

                        else -> {
                            CircularProgressIndicator(
                                progress = null,
                                size = 28.dp,
                                strokeWidth = 3.dp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                if (qrState == NeteaseQrState.SCANNED && !scannedAvatar.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(bottom = 4.dp)
                    ) {
                        TrackArtwork(
                            trackUri = null,
                            albumArtUri = scannedAvatar,
                            palette = paletteForSeed(scannedNickname ?: "ncm"),
                            cornerRadius = 14.dp,
                            placeholderIconSize = 14.dp,
                            modifier = Modifier.size(28.dp)
                        )
                        Text(
                            text = qrStatusText,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.primary,
                            fontWeight = FontWeight.Medium
                        )
                    }
                } else if (qrError != null) {
                    Text(
                        text = qrError!!,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error,
                        textAlign = TextAlign.Center
                    )
                } else {
                    Text(
                        text = appLaunchNotice ?: qrStatusText,
                        style = MiuixTheme.textStyles.footnote1,
                        color = if (appLaunchNotice != null) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                GlassDialogButton(
                    onClick = { qrRefreshNonce++ },
                    role = GlassDialogButtonRole.Normal,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.netease_qr_refresh),
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
                GlassDialogButton(
                    onClick = {
                        if (isLaunchingApp || qrUrl.isBlank() || qrState == NeteaseQrState.EXPIRED) {
                            return@GlassDialogButton
                        }
                        val targetQrUrl = qrUrl
                        isLaunchingApp = true
                        qrError = null
                        scope.launch {
                            val previousUri = savedQrUri
                            val newUri = withContext(Dispatchers.IO) {
                                deleteSavedQrQuietly(context, previousUri)
                                saveQrToGallery(context, targetQrUrl)
                            }
                            if (newUri != null) {
                                savedQrUri = newUri
                            }
                            val launched = launchNeteaseApp(context)
                            when {
                                newUri != null && launched -> {
                                    appLaunchNotice = appSavedText
                                }
                                newUri != null && !launched -> {
                                    appLaunchNotice = null
                                    qrError = appSavedNoAppText
                                }
                                launched -> {
                                    appLaunchNotice = null
                                    qrError = appSaveFailedText
                                }
                                else -> {
                                    appLaunchNotice = null
                                    qrError = appNotInstalledText
                                }
                            }
                            isLaunchingApp = false
                        }
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (isLaunchingApp) appLaunchingText else appLoginText,
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        } else {
            Text(
                text = stringResource(R.string.netease_cookie_hint),
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
            Spacer(modifier = Modifier.height(10.dp))
            TextField(
                value = cookieInput,
                onValueChange = {
                    cookieInput = it
                    cookieError = null
                },
                label = "MUSIC_U=...; __csrf=...",
                singleLine = false,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            if (cookieError != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = cookieError!!,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.error
                )
            }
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
                        if (!isSubmittingCookie && cookieInput.isNotBlank()) {
                            isSubmittingCookie = true
                            cookieError = null
                            onCookieLogin(cookieInput) { res ->
                                isSubmittingCookie = false
                                res.onFailure { err ->
                                    cookieError = err.message ?: cookieFailedText
                                }
                            }
                        }
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (isSubmittingCookie) cookieVerifyingText else cookieSubmitText,
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

private fun saveQrToGallery(context: Context, qrUrl: String): Uri? {
    val bitmap = runCatching {
        QrCodeGenerator.encodeToAndroidBitmap(
            content = qrUrl,
            targetSizePx = 768,
            quietZoneModules = 6
        )
    }.getOrNull() ?: return null

    val resolver = context.contentResolver
    val nowMs = System.currentTimeMillis()
    val values = ContentValues().apply {
        put(MediaStore.Images.Media.DISPLAY_NAME, "busic_netease_qr_$nowMs.png")
        put(MediaStore.Images.Media.MIME_TYPE, "image/png")
        put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/Busic")
        put(MediaStore.Images.Media.DATE_TAKEN, nowMs)
        put(MediaStore.Images.Media.IS_PENDING, 1)
    }

    val uri = runCatching {
        resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
    }.getOrNull() ?: run {
        bitmap.recycle()
        return null
    }

    val written = runCatching {
        resolver.openOutputStream(uri)?.use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        } == true
    }.getOrDefault(false)
    bitmap.recycle()

    if (!written) {
        runCatching { resolver.delete(uri, null, null) }
        return null
    }

    val commit = ContentValues().apply {
        put(MediaStore.Images.Media.IS_PENDING, 0)
    }
    runCatching { resolver.update(uri, commit, null, null) }
    return uri
}

private fun deleteSavedQrQuietly(context: Context, uri: Uri?) {
    if (uri == null) return
    runCatching { context.contentResolver.delete(uri, null, null) }
}

private fun launchNeteaseApp(context: Context): Boolean {
    val pm = context.packageManager
    val candidates = buildList {
        // 1. Standard launcher intent for com.netease.cloudmusic (cleanly opens native app home)
        pm.getLaunchIntentForPackage(NeteaseClient.NETEASE_ANDROID_PACKAGE)?.let { launchIntent ->
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            add(launchIntent)
        }
        // 2. Fallback URL schemes for alternative NetEase editions
        add(
            Intent(Intent.ACTION_VIEW, Uri.parse(NeteaseClient.NETEASE_APP_SCHEME)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
        add(
            Intent(Intent.ACTION_VIEW, Uri.parse(NeteaseClient.NETEASE_WIDGET_SCHEME)).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }

    for (intent in candidates) {
        if (intent.resolveActivity(pm) != null) {
            if (runCatching { context.startActivity(intent) }.isSuccess) return true
        }
    }
    for (intent in candidates) {
        if (runCatching { context.startActivity(intent) }.isSuccess) return true
    }
    return false
}

@Composable
fun NeteaseScreen(
    state: BusicUiState,
    onBack: () -> Unit,
    onOpenLogin: () -> Unit,
    onLogout: () -> Unit,
    onSyncLibrary: () -> Unit,
    onOpenDaily: () -> Unit,
    onOpenPlaylist: (NeteasePlaylistMeta) -> Unit,
    onOpenCloudSearch: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()
    val account = state.neteaseAccount

    Scaffold(
        topBar = {
            GlassTopAppBar(
                title = stringResource(R.string.common_netease_music),
                largeTitle = stringResource(R.string.common_netease_music),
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
                },
                actions = {
                    GlassIconButton(
                        onClick = onOpenCloudSearch,
                        modifier = Modifier.padding(end = if (account != null) 6.dp else 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Search,
                            contentDescription = stringResource(R.string.search_netease_title),
                            tint = MiuixTheme.colorScheme.onBackground
                        )
                    }
                    if (account != null) {
                        GlassIconButton(
                            onClick = onSyncLibrary,
                            modifier = Modifier.padding(end = 12.dp)
                        ) {
                            Icon(
                                imageVector = BusicIcons.Refresh,
                                contentDescription = stringResource(R.string.netease_sync_library),
                                tint = MiuixTheme.colorScheme.onBackground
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
                extraBottom = 36.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (account == null) {
                item(key = "ncmLoginPrompt") {
                    ActionEmptyCard(
                        title = stringResource(R.string.netease_login_title),
                        description = stringResource(R.string.netease_prompt_desc),
                        actionLabel = stringResource(R.string.netease_sign_in),
                        onActionClick = onOpenLogin,
                        secondaryLabel = stringResource(R.string.common_search),
                        onSecondaryClick = onOpenCloudSearch,
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                item(key = "ncmAccountCard") {
                    val actionBtnTextStyle = MiuixTheme.textStyles.button.copy(
                        fontSize = 13.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false)
                    )
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(16.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TrackArtwork(
                                trackUri = null,
                                albumArtUri = account.avatarUrl,
                                palette = paletteForSeed(account.nickname),
                                cornerRadius = 26.dp,
                                placeholderIconSize = 22.dp,
                                modifier = Modifier.size(52.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = account.nickname,
                                    style = MiuixTheme.textStyles.title4,
                                    fontWeight = FontWeight.Bold,
                                    color = MiuixTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (account.vipType > 0) {
                                    Text(
                                        text = stringResource(R.string.mine_vip_badge),
                                        style = MiuixTheme.textStyles.footnote1,
                                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = onSyncLibrary,
                                colors = ButtonDefaults.buttonColorsPrimary(),
                                cornerRadius = 12.dp,
                                minHeight = 36.dp,
                                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Refresh,
                                    contentDescription = null,
                                    tint = MiuixTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = if (state.isSyncingNetease) {
                                        stringResource(R.string.netease_syncing)
                                    } else {
                                        stringResource(R.string.netease_sync_playlists)
                                    },
                                    style = actionBtnTextStyle,
                                    color = MiuixTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Button(
                                onClick = onLogout,
                                colors = ButtonDefaults.buttonColors(),
                                cornerRadius = 12.dp,
                                minHeight = 36.dp,
                                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 0.dp),
                                modifier = Modifier.height(36.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.netease_sign_out),
                                    style = actionBtnTextStyle,
                                    color = MiuixTheme.colorScheme.error,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                }
            }

            if (!state.isSyncingNetease && !state.neteaseError.isNullOrBlank()) {
                item(key = "ncmErrorBanner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp),
                        insideMargin = PaddingValues(14.dp)
                    ) {
                        Text(
                            text = state.neteaseError,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.error
                        )
                    }
                }
            }

            item(key = "ncmDiscoveryTitle") {
                SmallTitle(text = stringResource(R.string.netease_section_discover))
            }

            item(key = "ncmDiscoveryCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    if (account != null) {
                        ArrowPreference(
                            title = stringResource(R.string.home_daily_recommend),
                            summary = if (state.neteaseDailySongs.isNotEmpty()) {
                                stringResource(R.string.netease_daily_count_summary, state.neteaseDailySongs.size)
                            } else {
                                stringResource(R.string.netease_daily_default_summary)
                            },
                            startAction = {
                                SourceIconBadge(
                                    icon = BusicIcons.FavoritesFill,
                                    tint = NeteaseAccent
                                )
                            },
                            onClick = onOpenDaily
                        )
                    }
                    ArrowPreference(
                        title = stringResource(R.string.search_netease_title),
                        summary = stringResource(R.string.netease_search_summary),
                        startAction = {
                            SourceIconBadge(
                                icon = BusicIcons.Search,
                                tint = QuickRecentAccent
                            )
                        },
                        onClick = onOpenCloudSearch
                    )
                    if (account == null) {
                        ArrowPreference(
                            title = stringResource(R.string.netease_account_login_title),
                            summary = stringResource(R.string.netease_account_login_summary),
                            startAction = {
                                SourceIconBadge(
                                    icon = BusicIcons.QrCode,
                                    tint = NeteaseAccent
                                )
                            },
                            onClick = onOpenLogin
                        )
                    }
                }
            }

            if (account != null) {
                item(key = "ncmPlaylistsTitle") {
                    SmallTitle(
                        text = if (state.isSyncingNetease && state.neteasePlaylists.isEmpty()) {
                            stringResource(R.string.netease_playlists_syncing)
                        } else {
                            stringResource(R.string.netease_my_playlists, state.neteasePlaylists.size)
                        }
                    )
                }

                if (state.neteasePlaylists.isEmpty()) {
                    item(key = "ncmPlaylistsEmpty") {
                        if (state.isSyncingNetease) {
                            BusicCircularLoadingCard(
                                message = stringResource(R.string.netease_playlists_syncing),
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        } else {
                            ActionEmptyCard(
                                title = if (!state.neteaseError.isNullOrBlank()) {
                                    stringResource(R.string.common_load_failed)
                                } else {
                                    stringResource(R.string.netease_no_playlists)
                                },
                                description = state.neteaseError ?: stringResource(R.string.netease_no_playlists_desc),
                                actionLabel = stringResource(R.string.netease_sync_now),
                                onActionClick = onSyncLibrary,
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        }
                    }
                } else {
                    item(key = "ncmPlaylistsCard") {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp)
                        ) {
                            state.neteasePlaylists.forEach { pl ->
                                ArrowPreference(
                                    title = pl.name,
                                    summary = buildString {
                                        append(stringResource(R.string.track_count, pl.trackCount))
                                        if (pl.creatorName.isNotBlank()) {
                                            append(" · ")
                                            append(pl.creatorName)
                                        }
                                    },
                                    startAction = {
                                        TrackArtwork(
                                            trackUri = null,
                                            albumArtUri = pl.coverUrl,
                                            palette = paletteForSeed(pl.name),
                                            cornerRadius = 10.dp,
                                            placeholderIconSize = 18.dp,
                                            modifier = Modifier
                                                .padding(end = 12.dp)
                                                .size(42.dp)
                                        )
                                    },
                                    onClick = { onOpenPlaylist(pl) }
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
fun NeteaseTracksScreen(
    page: DetailPage,
    state: BusicUiState,
    onBack: () -> Unit,
    onRefresh: () -> Unit,
    onPlayTrack: (AudioTrack, List<AudioTrack>) -> Unit,
    onTrackMore: (AudioTrack) -> Unit,
    onOpenLogin: () -> Unit
) {
    BackHandler(onBack = onBack)
    val scrollBehavior = MiuixScrollBehavior()

    val title: String
    val tracks: List<AudioTrack>
    val isLoading: Boolean
    val subtitle: String

    when (page) {
        DetailPage.NeteaseDaily -> {
            title = stringResource(R.string.home_daily_recommend)
            tracks = state.neteaseDailySongs
            isLoading = state.isSyncingNetease
            subtitle = if (tracks.isNotEmpty()) {
                stringResource(R.string.netease_daily_detail_count, tracks.size)
            } else {
                stringResource(R.string.netease_daily_detail_default)
            }
        }

        is DetailPage.NeteasePlaylist -> {
            title = page.title
            tracks = state.neteasePlaylistTracks[page.playlistId].orEmpty()
            isLoading = state.loadingNeteasePlaylistId == page.playlistId
            subtitle = if (tracks.isNotEmpty()) {
                stringResource(R.string.netease_playlist_detail_count, tracks.size)
            } else {
                stringResource(R.string.netease_playlist_default)
            }
        }

        is DetailPage.NeteaseAlbum -> {
            title = page.title
            tracks = state.neteaseAlbumTracks[page.albumId].orEmpty()
            isLoading = state.loadingNeteaseAlbumId == page.albumId
            subtitle = if (tracks.isNotEmpty()) {
                stringResource(
                    R.string.album_meta_tracks_artist,
                    page.artist,
                    stringResource(R.string.track_count, tracks.size)
                )
            } else {
                page.artist
            }
        }

        else -> {
            title = stringResource(R.string.common_netease_music)
            tracks = emptyList()
            isLoading = false
            subtitle = ""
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
                    GlassIconButton(
                        onClick = onRefresh,
                        modifier = Modifier.padding(end = 12.dp)
                    ) {
                        if (isLoading) {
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
            if (!state.playback.errorMessage.isNullOrBlank()) {
                item(key = "ncmPlaybackError") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, end = 12.dp, bottom = 12.dp),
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

            if (tracks.isNotEmpty()) {
                groupedTrackItems(
                    tracks = tracks,
                    currentTrackId = state.playback.currentTrack?.id,
                    isPlaying = state.playback.isPlaying,
                    onTrackClick = { track -> onPlayTrack(track, tracks) },
                    onTrackMore = onTrackMore,
                    keyPrefix = "ncm"
                )
            } else if (isLoading) {
                item(key = "ncmTracksLoading") {
                    BusicCircularLoadingCard(
                        message = stringResource(R.string.netease_loading_tracks),
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                item(key = "ncmTracksEmpty") {
                    ActionEmptyCard(
                        title = when {
                            state.neteaseAccount == null && page == DetailPage.NeteaseDaily ->
                                stringResource(R.string.netease_daily_login_required)
                            !state.neteaseError.isNullOrBlank() -> stringResource(R.string.common_load_failed)
                            else -> stringResource(R.string.detail_no_tracks)
                        },
                        description = when {
                            !state.neteaseError.isNullOrBlank() -> state.neteaseError
                            state.neteaseAccount == null && page == DetailPage.NeteaseDaily ->
                                stringResource(R.string.netease_daily_login_desc)
                            else -> stringResource(R.string.netease_reload_hint)
                        },
                        actionLabel = if (state.neteaseAccount == null && page == DetailPage.NeteaseDaily) {
                            stringResource(R.string.netease_sign_in_now)
                        } else {
                            stringResource(R.string.common_reload)
                        },
                        onActionClick = {
                            if (state.neteaseAccount == null && page == DetailPage.NeteaseDaily) {
                                onOpenLogin()
                            } else {
                                onRefresh()
                            }
                        },
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            }
        }
    }
}
