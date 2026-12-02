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
    var tabIndex by remember(show) { mutableIntStateOf(0) }
    var qrRefreshNonce by remember(show) { mutableIntStateOf(0) }
    var qrBitmap by remember(show) { mutableStateOf<ImageBitmap?>(null) }
    var qrUrl by remember(show) { mutableStateOf("") }
    var qrStatusText by remember(show) { mutableStateOf("正在获取二维码…") }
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
        qrStatusText = "正在获取二维码…"

        val keyResult = runCatching { executeWithRetry(maxRetries = 2) { NeteaseClient.createQrKey() } }
        val keyData = keyResult.getOrNull()
        if (keyData == null) {
            qrError = keyResult.exceptionOrNull()?.message ?: "获取二维码失败，请检查网络连接"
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
            qrError = "生成二维码图像失败"
            return@LaunchedEffect
        }
        qrBitmap = bmp
        qrStatusText = "使用网易云音乐扫码，或点击 APP 登录"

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
                        qrStatusText = "使用网易云音乐扫码，或点击 APP 登录"
                    }
                }

                NeteaseQrState.SCANNED -> {
                    appLaunchNotice = null
                    scannedNickname = check.nickname
                    scannedAvatar = check.avatarUrl
                    qrStatusText = "${check.nickname ?: "已扫码"}，请在网易云音乐中点击确认"
                }

                NeteaseQrState.EXPIRED -> {
                    appLaunchNotice = null
                    qrStatusText = "二维码已过期，正在自动刷新…"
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
                    qrStatusText = "登录成功"
                    onQrConfirmed()
                    return@LaunchedEffect
                }
            }
        }
    }

    GlassDialog(
        show = show,
        backdrop = backdrop,
        title = "登录网易云音乐",
        onDismissRequest = onDismiss
    ) {
        TabRowWithContour(
            tabs = listOf("扫码登录", "Cookie 登录"),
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
                                contentDescription = "网易云 PC 登录二维码",
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.None,
                                modifier = Modifier.fillMaxSize()
                            )
                        }

                        qrError != null -> {
                            Text(
                                text = "加载失败",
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
                        text = "刷新二维码",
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
                                    appLaunchNotice = "二维码已保存至相册，请在网易云「扫一扫 → 相册」确认登录"
                                }
                                newUri != null && !launched -> {
                                    appLaunchNotice = null
                                    qrError = "二维码已保存至相册，未检测到网易云音乐 App"
                                }
                                launched -> {
                                    appLaunchNotice = null
                                    qrError = "二维码保存失败，请使用另一台设备扫码登录"
                                }
                                else -> {
                                    appLaunchNotice = null
                                    qrError = "未检测到网易云音乐 App，请安装后扫码登录"
                                }
                            }
                            isLaunchingApp = false
                        }
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (isLaunchingApp) "正在打开…" else "APP 登录",
                        style = MiuixTheme.textStyles.button,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1
                    )
                }
            }
        } else {
            Text(
                text = "粘贴包含 MUSIC_U 的 Cookie",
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
                        text = "取消",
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
                                    cookieError = err.message ?: "Cookie 登录失败"
                                }
                            }
                        }
                    },
                    role = GlassDialogButtonRole.Primary,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = if (isSubmittingCookie) "验证中…" else "验证登录",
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
                title = "网易云音乐",
                largeTitle = "网易云音乐",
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
                },
                actions = {
                    GlassIconButton(
                        onClick = onOpenCloudSearch,
                        modifier = Modifier.padding(end = if (account != null) 6.dp else 12.dp)
                    ) {
                        Icon(
                            imageVector = BusicIcons.Search,
                            contentDescription = "网易云搜索",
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
                                contentDescription = "同步曲库",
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
                        title = "登录网易云音乐",
                        description = "登录后可同步个人歌单、喜欢的音乐与每日推荐。",
                        actionLabel = "登录",
                        onActionClick = onOpenLogin,
                        secondaryLabel = "搜索",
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
                                        text = "黑胶 VIP",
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
                                    text = if (state.isSyncingNetease) "同步中…" else "同步歌单",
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
                                    text = "退出登录",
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
                SmallTitle(text = "云端探索")
            }

            item(key = "ncmDiscoveryCard") {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp)
                ) {
                    if (account != null) {
                        ArrowPreference(
                            title = "每日推荐",
                            summary = if (state.neteaseDailySongs.isNotEmpty()) {
                                "今日 ${state.neteaseDailySongs.size} 首专属推荐曲目"
                            } else {
                                "根据你的听歌记录每日更新"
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
                        title = "网易云搜索",
                        summary = "搜索歌曲、歌手或专辑",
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
                            title = "登录账号",
                            summary = "扫码或 Cookie 登录",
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
                            "正在同步网易云歌单…"
                        } else {
                            "我的网易云歌单 (${state.neteasePlaylists.size})"
                        }
                    )
                }

                if (state.neteasePlaylists.isEmpty()) {
                    item(key = "ncmPlaylistsEmpty") {
                        if (state.isSyncingNetease) {
                            BusicCircularLoadingCard(
                                message = "正在同步网易云歌单…",
                                modifier = Modifier.padding(horizontal = 12.dp)
                            )
                        } else {
                            ActionEmptyCard(
                                title = if (!state.neteaseError.isNullOrBlank()) "加载失败" else "暂无网易云歌单",
                                description = state.neteaseError ?: "点击上方「同步歌单」重新拉取账号歌单。",
                                actionLabel = "立即同步",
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
                                        append("${pl.trackCount} 首")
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
            title = "每日推荐"
            tracks = state.neteaseDailySongs
            isLoading = state.isSyncingNetease
            subtitle = if (tracks.isNotEmpty()) "${tracks.size} 首网易云每日推荐" else "网易云个性化每日推荐"
        }

        is DetailPage.NeteasePlaylist -> {
            title = page.title
            tracks = state.neteasePlaylistTracks[page.playlistId].orEmpty()
            isLoading = state.loadingNeteasePlaylistId == page.playlistId
            subtitle = if (tracks.isNotEmpty()) "${tracks.size} 首网易云曲目" else "网易云歌单"
        }

        is DetailPage.NeteaseAlbum -> {
            title = page.title
            tracks = state.neteaseAlbumTracks[page.albumId].orEmpty()
            isLoading = state.loadingNeteaseAlbumId == page.albumId
            subtitle = if (tracks.isNotEmpty()) "${page.artist} · ${tracks.size} 首" else page.artist
        }

        else -> {
            title = "网易云音乐"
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
                            contentDescription = "返回",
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
                                contentDescription = "刷新",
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
                        message = "正在加载曲目…",
                        modifier = Modifier.padding(horizontal = 12.dp)
                    )
                }
            } else {
                item(key = "ncmTracksEmpty") {
                    ActionEmptyCard(
                        title = when {
                            state.neteaseAccount == null && page == DetailPage.NeteaseDaily -> "需要登录网易云账号"
                            !state.neteaseError.isNullOrBlank() -> "加载失败"
                            else -> "暂无曲目"
                        },
                        description = when {
                            !state.neteaseError.isNullOrBlank() -> state.neteaseError
                            state.neteaseAccount == null && page == DetailPage.NeteaseDaily ->
                                "登录网易云账号后获取每日推荐。"
                            else -> "点击刷新以重新加载。"
                        },
                        actionLabel = if (state.neteaseAccount == null && page == DetailPage.NeteaseDaily) "立即登录" else "重新加载",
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
