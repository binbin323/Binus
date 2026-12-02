package cn.bin.busic.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.bin.busic.BusicUiState
import cn.bin.busic.model.LyricAlignment
import cn.bin.busic.model.LyricBackgroundStyle
import cn.bin.busic.model.LyricBottomControlStyle
import cn.bin.busic.model.LyricFontSize
import cn.bin.busic.model.LyricsDisplaySettings
import cn.bin.busic.ui.components.BusicRibbonLogo
import cn.bin.busic.ui.components.SourceIconBadge
import cn.bin.busic.ui.icons.BusicIcons
import cn.bin.busic.ui.theme.QuickCloudAccent
import cn.bin.busic.ui.theme.QuickFavoritesAccent
import cn.bin.busic.ui.theme.QuickLocalAccent
import cn.bin.busic.ui.theme.QuickRecentAccent
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BasicComponent
import top.yukonga.miuix.kmp.basic.Button
import top.yukonga.miuix.kmp.basic.ButtonDefaults
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.TabRowWithContour
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic
import kotlin.math.abs

private const val ONBOARDING_PAGE_COUNT = 5
private val OnboardingLightCard = Color(0xFFF6F6F6)
private val OnboardingDarkCard = Color(0xFF1C1C1E)
private val PreviewPalettePrimary = Color(0xFF2858D6)
private val PreviewPaletteSecondary = Color(0xFF5D5FEF)
private val PreviewPaletteDeep = Color(0xFF1A1F3C)
private val PreviewPaletteAccent = Color(0xFF8CD6FF)

@Composable
fun OnboardingScreen(
    state: BusicUiState,
    onRequestStoragePermission: () -> Unit,
    onRescanLocal: () -> Unit,
    onRequestMediaAudioPermission: () -> Unit,
    onRequestNearbyDevicesPermission: () -> Unit,
    onUpdateLyricsSettings: ((LyricsDisplaySettings) -> LyricsDisplaySettings) -> Unit,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val pureBackground = if (isDark) Color.Black else Color.White
    val cardColor = if (isDark) OnboardingDarkCard else OnboardingLightCard
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { ONBOARDING_PAGE_COUNT })
    val scope = rememberCoroutineScope()
    val blocker = remember { MutableInteractionSource() }

    // Skipping onboarding is strictly disabled; Back only navigates to previous step.
    BackHandler {
        if (pagerState.currentPage > 0) {
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize()
            .clickable(interactionSource = blocker, indication = null, onClick = {}),
        containerColor = pureBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            OnboardingTopBar(
                showBack = pagerState.currentPage > 0,
                onBack = {
                    if (pagerState.currentPage > 0) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
                    }
                }
            )
        },
        bottomBar = {
            OnboardingBottomBar(
                currentStep = pagerState.currentPage,
                stepCount = ONBOARDING_PAGE_COUNT,
                onSelectStep = { idx ->
                    scope.launch { pagerState.animateScrollToPage(idx) }
                },
                onPrimaryClick = {
                    if (pagerState.currentPage < ONBOARDING_PAGE_COUNT - 1) {
                        scope.launch { pagerState.animateScrollToPage(pagerState.currentPage + 1) }
                    } else {
                        onComplete()
                    }
                }
            )
        }
    ) { innerPadding ->
        HorizontalPager(
            state = pagerState,
            beyondViewportPageCount = 1,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) { page ->
            val isActive = pagerState.currentPage == page
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onboardingPageTransition(pagerState = pagerState, page = page)
            ) {
                when (page) {
                    0 -> OnboardingBrandWelcomePage(
                        pureBackground = pureBackground,
                        isActive = isActive
                    )
                    1 -> OnboardingCoreExperiencePage(
                        cardColor = cardColor,
                        isActive = isActive
                    )
                    2 -> OnboardingPermissionsPage(
                        state = state,
                        cardColor = cardColor,
                        isActive = isActive,
                        onRequestStoragePermission = onRequestStoragePermission,
                        onRescanLocal = onRescanLocal,
                        onRequestMediaAudioPermission = onRequestMediaAudioPermission,
                        onRequestNearbyDevicesPermission = onRequestNearbyDevicesPermission
                    )
                    3 -> OnboardingPlayerCustomizePage(
                        lyricsSettings = state.settings.lyricsSettings,
                        cardColor = cardColor,
                        isActive = isActive,
                        onUpdateLyricsSettings = onUpdateLyricsSettings
                    )
                    else -> OnboardingReadyWelcomePage(
                        state = state,
                        pureBackground = pureBackground,
                        cardColor = cardColor,
                        isActive = isActive
                    )
                }
            }
        }
    }
}

/**
 * Per-page GPU-accelerated scroll transition giving each step a distinct tactile handoff.
 */
private fun Modifier.onboardingPageTransition(
    pagerState: PagerState,
    page: Int
): Modifier = graphicsLayer {
    val pageOffset = pagerState.getOffsetDistanceInPages(page)
    val absOffset = abs(pageOffset).coerceIn(0f, 1f)
    when (page) {
        0 -> {
            // Hero logo lifts softly with zoom fade
            val s = 1f - absOffset * 0.08f
            scaleX = s
            scaleY = s
            translationY = -absOffset * 28.dp.toPx()
            alpha = 1f - absOffset * 0.58f
        }
        1 -> {
            // Core experience glides with horizontal counter-parallax
            val s = 1f - absOffset * 0.05f
            scaleX = s
            scaleY = s
            translationX = pageOffset * size.width * 0.14f
            alpha = 1f - absOffset * 0.45f
        }
        2 -> {
            // Permissions card pushes forward with depth scale
            val s = 1f - absOffset * 0.07f
            scaleX = s
            scaleY = s
            translationX = pageOffset * size.width * 0.10f
            alpha = 1f - absOffset * 0.50f
        }
        3 -> {
            // Player customization canvas focuses upward into frame
            val s = 1f - absOffset * 0.06f
            scaleX = s
            scaleY = s
            translationY = absOffset * 22.dp.toPx()
            alpha = 1f - absOffset * 0.45f
        }
        else -> {
            // Final welcome blossoms cleanly into view
            val s = 1f - absOffset * 0.10f
            scaleX = s
            scaleY = s
            alpha = 1f - absOffset * 0.60f
        }
    }
}

@Composable
private fun OnboardingTopBar(
    showBack: Boolean,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .height(44.dp),
        horizontalArrangement = Arrangement.Start,
        verticalAlignment = Alignment.CenterVertically
    ) {
        AnimatedContent(
            targetState = showBack,
            transitionSpec = {
                (fadeIn(tween(200)) + scaleIn(initialScale = 0.85f, animationSpec = tween(200)))
                    .togetherWith(fadeOut(tween(150)) + scaleOut(targetScale = 0.85f, animationSpec = tween(150)))
            },
            label = "onboardingBackButton"
        ) { visible ->
            if (visible) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = BusicIcons.Back,
                        contentDescription = "上一步",
                        tint = MiuixTheme.colorScheme.onBackground
                    )
                }
            } else {
                Spacer(modifier = Modifier.size(40.dp))
            }
        }
    }
}

// ===== Page 1: Logo & Welcome Only =====
@Composable
private fun OnboardingBrandWelcomePage(
    pureBackground: Color,
    isActive: Boolean
) {
    val logoScale = remember { Animatable(0.76f) }
    val logoAlpha = remember { Animatable(0f) }
    val rippleProgress = remember { Animatable(0f) }
    val titleProgress = remember { Animatable(0f) }
    val subtitleProgress = remember { Animatable(0f) }

    LaunchedEffect(isActive) {
        if (isActive) {
            logoScale.snapTo(0.76f)
            logoAlpha.snapTo(0f)
            rippleProgress.snapTo(0f)
            titleProgress.snapTo(0f)
            subtitleProgress.snapTo(0f)

            launch {
                logoAlpha.animateTo(1f, tween(340, easing = FastOutSlowInEasing))
            }
            launch {
                logoScale.animateTo(
                    1f,
                    spring(dampingRatio = 0.68f, stiffness = Spring.StiffnessMediumLow)
                )
            }
            launch {
                delay(120L)
                rippleProgress.animateTo(1f, tween(780, easing = FastOutSlowInEasing))
            }
            launch {
                delay(130L)
                titleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
            launch {
                delay(230L)
                subtitleProgress.animateTo(1f, tween(380, easing = FastOutSlowInEasing))
            }
        }
    }

    val accentColor = MiuixTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(bottom = 36.dp)
        ) {
            Box(
                modifier = Modifier.size(152.dp),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val p = rippleProgress.value
                    if (p > 0.01f && p < 0.99f) {
                        val radius = size.minDimension * (0.28f + 0.22f * p)
                        drawCircle(
                            color = accentColor.copy(alpha = (1f - p) * 0.28f),
                            radius = radius,
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
                BusicRibbonLogo(
                    punchColor = pureBackground,
                    modifier = Modifier
                        .size(114.dp)
                        .graphicsLayer {
                            scaleX = logoScale.value
                            scaleY = logoScale.value
                            alpha = logoAlpha.value
                        }
                )
            }

            Spacer(modifier = Modifier.height(18.dp))

            Text(
                text = "欢迎使用 Busic",
                style = MiuixTheme.textStyles.title1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = titleProgress.value
                    translationY = (1f - titleProgress.value) * 22.dp.toPx()
                }
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "纯粹听歌，静享每一刻",
                style = MiuixTheme.textStyles.body1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center,
                modifier = Modifier.graphicsLayer {
                    alpha = subtitleProgress.value
                    translationY = (1f - subtitleProgress.value) * 18.dp.toPx()
                }
            )
        }
    }
}

// ===== Page 2: Core Experience (No Intro Copy) =====
private data class CoreFeatureItem(
    val title: String,
    val badge: String,
    val icon: ImageVector,
    val tint: Color
)

@Composable
private fun OnboardingCoreExperiencePage(
    cardColor: Color,
    isActive: Boolean
) {
    val features = remember {
        listOf(
            CoreFeatureItem("本地无损与云端聚合", "Hi-Res", BusicIcons.Music, QuickLocalAccent),
            CoreFeatureItem("沉浸逐字歌词", "YRC", BusicIcons.Lyrics, QuickRecentAccent),
            CoreFeatureItem("实时频域人声分轨", "DSP", BusicIcons.StemMix, QuickFavoritesAccent),
            CoreFeatureItem("后台无缝续播", "Media3", BusicIcons.Play, QuickCloudAccent)
        )
    }
    val headerProgress = remember { Animatable(0f) }
    val itemProgresses = remember { List(features.size) { Animatable(0f) } }

    LaunchedEffect(isActive) {
        if (isActive) {
            headerProgress.snapTo(0f)
            itemProgresses.forEach { it.snapTo(0f) }
            launch {
                headerProgress.animateTo(1f, tween(300, easing = FastOutSlowInEasing))
            }
            itemProgresses.forEachIndexed { idx, anim ->
                launch {
                    delay(70L * (idx + 1))
                    anim.animateTo(
                        1f,
                        spring(dampingRatio = 0.82f, stiffness = 360f)
                    )
                }
            }
        }
    }

    val scrollState = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical()
            .verticalScroll(scrollState)
            .padding(bottom = 16.dp)
    ) {
        Text(
            text = "核心体验",
            style = MiuixTheme.textStyles.title1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp)
                .graphicsLayer {
                    alpha = headerProgress.value
                    translationY = (1f - headerProgress.value) * 16.dp.toPx()
                }
        )

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            colors = CardDefaults.defaultColors(color = cardColor)
        ) {
            features.forEachIndexed { idx, item ->
                val p = itemProgresses[idx].value
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = p.coerceIn(0f, 1f)
                            translationY = (1f - p) * 26.dp.toPx()
                        }
                ) {
                    BasicComponent(
                        title = item.title,
                        startAction = {
                            SourceIconBadge(
                                icon = item.icon,
                                tint = item.tint
                            )
                        },
                        endActions = {
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(item.tint.copy(alpha = 0.13f))
                                    .padding(horizontal = 9.dp, vertical = 4.dp)
                            ) {
                                Text(
                                    text = item.badge,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = item.tint
                                )
                            }
                        }
                    )
                }
                if (idx < features.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(horizontal = 16.dp),
                        color = MiuixTheme.colorScheme.dividerLine
                    )
                }
            }
        }
    }
}

// ===== Page 3: Permissions (Storage, Music & Audio, Nearby Devices) =====
@Composable
private fun OnboardingPermissionsPage(
    state: BusicUiState,
    cardColor: Color,
    isActive: Boolean,
    onRequestStoragePermission: () -> Unit,
    onRescanLocal: () -> Unit,
    onRequestMediaAudioPermission: () -> Unit,
    onRequestNearbyDevicesPermission: () -> Unit
) {
    val headerProgress = remember { Animatable(0f) }
    val cardProgress = remember { Animatable(0f) }
    val rowProgresses = remember { List(3) { Animatable(0f) } }

    LaunchedEffect(isActive) {
        if (isActive) {
            headerProgress.snapTo(0f)
            cardProgress.snapTo(0f)
            rowProgresses.forEach { it.snapTo(0f) }
            launch { headerProgress.animateTo(1f, tween(280, easing = FastOutSlowInEasing)) }
            launch {
                delay(60L)
                cardProgress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 380f))
            }
            rowProgresses.forEachIndexed { idx, anim ->
                launch {
                    delay(80L + idx * 65L)
                    anim.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 360f))
                }
            }
        }
    }

    val scrollState = rememberScrollState()
    val grantedCount = (if (state.hasAudioPermission) 1 else 0) +
        (if (state.hasMediaAudioPermission) 1 else 0) +
        (if (state.hasNearbyDevicesPermission) 1 else 0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .scrollEndHaptic()
            .overScrollVertical()
            .verticalScroll(scrollState)
            .padding(bottom = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 18.dp)
                .graphicsLayer {
                    alpha = headerProgress.value
                    translationY = (1f - headerProgress.value) * 16.dp.toPx()
                },
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "权限授权",
                style = MiuixTheme.textStyles.title1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onBackground
            )
            Text(
                text = "授权存储、音乐音频与附近设备以获得完整本地播放体验",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
            )
        }

        SmallTitle(text = "所需权限（已授权 $grantedCount / 3）")

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .graphicsLayer {
                    val c = cardProgress.value.coerceIn(0f, 1f)
                    alpha = c
                    val s = 0.95f + 0.05f * c
                    scaleX = s
                    scaleY = s
                },
            colors = CardDefaults.defaultColors(color = cardColor)
        ) {
            // 1. Storage Permission (All Files Access)
            val storageSummary = when {
                state.isScanningLocal -> "正在扫描本地音频文件…"
                state.hasAudioPermission && state.localTracks.isNotEmpty() ->
                    "已扫描 ${state.localTracks.size} 首本地音频"
                state.hasAudioPermission -> "已授予全盘文件访问权限"
                else -> "扫描本地无损音频目录与内嵌歌词"
            }
            PermissionRowItem(
                progress = rowProgresses[0].value,
                title = "存储权限",
                summary = storageSummary,
                icon = BusicIcons.FolderFill,
                tint = QuickLocalAccent,
                granted = state.hasAudioPermission,
                busyLabel = if (state.isScanningLocal) "扫描中…" else null,
                onClick = {
                    if (state.hasAudioPermission) onRescanLocal() else onRequestStoragePermission()
                }
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MiuixTheme.colorScheme.dividerLine
            )

            // 2. Music & Audio Permission (READ_MEDIA_AUDIO)
            PermissionRowItem(
                progress = rowProgresses[1].value,
                title = "音乐和音频",
                summary = if (state.hasMediaAudioPermission) {
                    "已允许读取媒体库音频与封面"
                } else {
                    "读取媒体库音频与专辑封面"
                },
                icon = BusicIcons.Music,
                tint = QuickRecentAccent,
                granted = state.hasMediaAudioPermission,
                busyLabel = null,
                onClick = onRequestMediaAudioPermission
            )

            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MiuixTheme.colorScheme.dividerLine
            )

            // 3. Nearby Devices Permission (BLUETOOTH_CONNECT)
            PermissionRowItem(
                progress = rowProgresses[2].value,
                title = "附近设备",
                summary = if (state.hasNearbyDevicesPermission) {
                    "已允许识别蓝牙耳机与音箱"
                } else {
                    "识别蓝牙耳机与音箱连接状态"
                },
                icon = BusicIcons.Bluetooth,
                tint = QuickCloudAccent,
                granted = state.hasNearbyDevicesPermission,
                busyLabel = null,
                onClick = onRequestNearbyDevicesPermission
            )
        }
    }
}

@Composable
private fun PermissionRowItem(
    progress: Float,
    title: String,
    summary: String,
    icon: ImageVector,
    tint: Color,
    granted: Boolean,
    busyLabel: String?,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                alpha = progress.coerceIn(0f, 1f)
                translationY = (1f - progress) * 20.dp.toPx()
            }
    ) {
        ArrowPreference(
            title = title,
            summary = summary,
            startAction = {
                SourceIconBadge(icon = icon, tint = tint)
            },
            endActions = {
                val statusLabel = busyLabel ?: if (granted) "已授权" else "去授权"
                val statusColor by animateColorAsState(
                    targetValue = if (granted && busyLabel == null) {
                        QuickLocalAccent
                    } else {
                        MiuixTheme.colorScheme.primary
                    },
                    animationSpec = tween(220),
                    label = "permStatusColor"
                )
                AnimatedContent(
                    targetState = statusLabel,
                    transitionSpec = {
                        (fadeIn(tween(180)) + slideInVertically { it / 2 })
                            .togetherWith(fadeOut(tween(140)) + slideOutVertically { -it / 2 })
                    },
                    label = "permStatusText"
                ) { text ->
                    Text(
                        text = text,
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = FontWeight.Medium,
                        color = statusColor
                    )
                }
            },
            onClick = onClick
        )
    }
}

// ===== Page 4: Now Playing Customization with Live Preview Area =====
@Composable
private fun OnboardingPlayerCustomizePage(
    lyricsSettings: LyricsDisplaySettings,
    cardColor: Color,
    isActive: Boolean,
    onUpdateLyricsSettings: ((LyricsDisplaySettings) -> LyricsDisplaySettings) -> Unit
) {
    val previewScale = remember { Animatable(0.92f) }
    val previewAlpha = remember { Animatable(0f) }
    val controlsProgress = remember { Animatable(0f) }
    var previewLyricsMode by remember { mutableStateOf(true) }

    LaunchedEffect(isActive) {
        if (isActive) {
            previewScale.snapTo(0.92f)
            previewAlpha.snapTo(0f)
            controlsProgress.snapTo(0f)
            launch {
                previewAlpha.animateTo(1f, tween(320, easing = FastOutSlowInEasing))
            }
            launch {
                previewScale.animateTo(1f, spring(dampingRatio = 0.78f, stiffness = 360f))
            }
            launch {
                delay(110L)
                controlsProgress.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 360f))
            }
        }
    }

    val bgTabs = remember { listOf("封面流光", "Miuix 纯净") }
    val alignTabs = remember { listOf("左对齐", "居中") }
    val fontTabs = remember { listOf("紧凑", "标准", "大号") }
    val bottomTabs = remember { listOf("完整播控", "极简紧凑") }

    val selectedBgIdx = if (lyricsSettings.backgroundStyle == LyricBackgroundStyle.SURFACE) 1 else 0
    val selectedAlignIdx = if (lyricsSettings.alignment == LyricAlignment.CENTER) 1 else 0
    val selectedFontIdx = LyricFontSize.entries.indexOf(lyricsSettings.fontSize).coerceIn(0, 2)
    val selectedBottomIdx = if (lyricsSettings.bottomControlStyle == LyricBottomControlStyle.COMPACT) 1 else 0

    Column(
        modifier = Modifier.fillMaxSize()
    ) {
        Text(
            text = "播放页自定义",
            style = MiuixTheme.textStyles.title1,
            fontWeight = FontWeight.Bold,
            color = MiuixTheme.colorScheme.onBackground,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp)
        )

        // Pinned live Now Playing preview matching actual NowPlayingOverlay (Cover & Lyrics modes)
        OnboardingNowPlayingPreview(
            settings = lyricsSettings,
            isLyricsMode = previewLyricsMode,
            onSelectLyricsMode = { previewLyricsMode = it },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp)
                .graphicsLayer {
                    scaleX = previewScale.value
                    scaleY = previewScale.value
                    alpha = previewAlpha.value
                }
        )

        Spacer(modifier = Modifier.height(12.dp))

        // Scrollable Miuix customization controls
        val scrollState = rememberScrollState()
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .scrollEndHaptic()
                .overScrollVertical()
                .verticalScroll(scrollState)
                .padding(bottom = 12.dp)
                .graphicsLayer {
                    val p = controlsProgress.value.coerceIn(0f, 1f)
                    alpha = p
                    translationY = (1f - p) * 24.dp.toPx()
                }
        ) {
            SmallTitle(text = "界面与歌词样式")
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp),
                colors = CardDefaults.defaultColors(color = cardColor)
            ) {
                CustomizeSegmentRow(
                    label = "背景风格",
                    tabs = bgTabs,
                    selectedIndex = selectedBgIdx,
                    tabWidthDp = 186,
                    onSelected = { idx ->
                        val next = if (idx == 1) LyricBackgroundStyle.SURFACE else LyricBackgroundStyle.AMBIENT
                        onUpdateLyricsSettings { it.copy(backgroundStyle = next) }
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MiuixTheme.colorScheme.dividerLine
                )
                CustomizeSegmentRow(
                    label = "歌词对齐",
                    tabs = alignTabs,
                    selectedIndex = selectedAlignIdx,
                    tabWidthDp = 160,
                    onSelected = { idx ->
                        previewLyricsMode = true
                        val next = if (idx == 1) LyricAlignment.CENTER else LyricAlignment.LEFT
                        onUpdateLyricsSettings { it.copy(alignment = next) }
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MiuixTheme.colorScheme.dividerLine
                )
                CustomizeSegmentRow(
                    label = "歌词字号",
                    tabs = fontTabs,
                    selectedIndex = selectedFontIdx,
                    tabWidthDp = 186,
                    onSelected = { idx ->
                        previewLyricsMode = true
                        onUpdateLyricsSettings { it.copy(fontSize = LyricFontSize.entries[idx]) }
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MiuixTheme.colorScheme.dividerLine
                )
                CustomizeSegmentRow(
                    label = "底部播控",
                    tabs = bottomTabs,
                    selectedIndex = selectedBottomIdx,
                    tabWidthDp = 186,
                    onSelected = { idx ->
                        previewLyricsMode = true
                        val next = if (idx == 1) LyricBottomControlStyle.COMPACT else LyricBottomControlStyle.FULL
                        onUpdateLyricsSettings { it.copy(bottomControlStyle = next) }
                    }
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MiuixTheme.colorScheme.dividerLine
                )
                SwitchPreference(
                    checked = lyricsSettings.enableWordKaraoke,
                    onCheckedChange = { enabled ->
                        previewLyricsMode = true
                        onUpdateLyricsSettings { it.copy(enableWordKaraoke = enabled) }
                    },
                    title = "逐字卡拉 OK 高亮"
                )
                HorizontalDivider(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    color = MiuixTheme.colorScheme.dividerLine
                )
                SwitchPreference(
                    checked = lyricsSettings.showCoverPreviewLyric,
                    onCheckedChange = { enabled ->
                        previewLyricsMode = false
                        onUpdateLyricsSettings { it.copy(showCoverPreviewLyric = enabled) }
                    },
                    title = "封面页单行歌词"
                )
            }
        }
    }
}

@Composable
private fun CustomizeSegmentRow(
    label: String,
    tabs: List<String>,
    selectedIndex: Int,
    tabWidthDp: Int,
    onSelected: (Int) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MiuixTheme.textStyles.body1,
            fontWeight = FontWeight.Medium,
            color = MiuixTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.width(12.dp))
        Box(modifier = Modifier.width(tabWidthDp.dp)) {
            TabRowWithContour(
                tabs = tabs,
                selectedTabIndex = selectedIndex,
                onTabSelected = onSelected,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OnboardingNowPlayingPreview(
    settings: LyricsDisplaySettings,
    isLyricsMode: Boolean,
    onSelectLyricsMode: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val isAmbient = settings.backgroundStyle == LyricBackgroundStyle.AMBIENT
    val surfaceBg = MiuixTheme.colorScheme.surface
    val dividerColor = MiuixTheme.colorScheme.dividerLine

    // Exact semantic color tokens mirrored from NowPlayingOverlay
    val fgColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White else MiuixTheme.colorScheme.onBackground,
        animationSpec = tween(280),
        label = "previewFg"
    )
    val subFgColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.68f) else MiuixTheme.colorScheme.onSurfaceVariantSummary,
        animationSpec = tween(280),
        label = "previewSubFg"
    )
    val pillBgColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.14f) else MiuixTheme.colorScheme.surfaceContainer,
        animationSpec = tween(280),
        label = "previewPillBg"
    )
    val pillActiveColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.24f) else MiuixTheme.colorScheme.surface,
        animationSpec = tween(280),
        label = "previewPillActive"
    )
    val grabberColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.28f) else MiuixTheme.colorScheme.onBackground.copy(alpha = 0.22f),
        animationSpec = tween(280),
        label = "previewGrabber"
    )
    val playBtnContainerColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White else MiuixTheme.colorScheme.primary,
        animationSpec = tween(280),
        label = "previewPlayBg"
    )
    val playBtnContentColor by animateColorAsState(
        targetValue = if (isAmbient) Color(0xFF121521) else MiuixTheme.colorScheme.onPrimary,
        animationSpec = tween(280),
        label = "previewPlayFg"
    )
    val sliderActiveColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White else MiuixTheme.colorScheme.primary,
        animationSpec = tween(280),
        label = "previewSliderActive"
    )
    val sliderTrackColor by animateColorAsState(
        targetValue = if (isAmbient) Color.White.copy(alpha = 0.24f) else MiuixTheme.colorScheme.onBackground.copy(alpha = 0.16f),
        animationSpec = tween(280),
        label = "previewSliderTrack"
    )

    val mainFontSp by animateFloatAsState(
        targetValue = when (settings.fontSize) {
            LyricFontSize.COMPACT -> 12.5f
            LyricFontSize.STANDARD -> 14.5f
            LyricFontSize.LARGE -> 16.5f
        },
        animationSpec = spring(dampingRatio = 0.85f, stiffness = 420f),
        label = "previewFontSp"
    )
    val textAlign = if (settings.alignment == LyricAlignment.CENTER) TextAlign.Center else TextAlign.Start
    val useCompactTransport = isLyricsMode && settings.bottomControlStyle == LyricBottomControlStyle.COMPACT

    val infiniteTransition = rememberInfiniteTransition(label = "previewKaraoke")
    val sweepFraction by infiniteTransition.animateFloat(
        initialValue = 0.22f,
        targetValue = 0.88f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "karaokeSweep"
    )
    val karaokeBrush = Brush.horizontalGradient(
        0.0f to fgColor,
        sweepFraction to fgColor,
        (sweepFraction + 0.06f).coerceAtMost(1f) to fgColor.copy(alpha = 0.36f),
        1.0f to fgColor.copy(alpha = 0.36f)
    )

    val previewShape = RoundedCornerShape(22.dp)
    Box(
        modifier = modifier
            .clip(previewShape)
            .background(surfaceBg)
            .then(
                if (!isAmbient) {
                    Modifier.border(0.75.dp, dividerColor, previewShape)
                } else {
                    Modifier
                }
            )
    ) {
        // Real NowPlayingAmbientBackdrop mesh layer
        AnimatedVisibility(
            visible = isAmbient,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(260)),
            modifier = Modifier.matchParentSize()
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                if (w <= 0f || h <= 0f) return@Canvas
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(Color(0xFF0E1224), Color(0xFF0C0E18), Color(0xFF0A0D19))
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PreviewPalettePrimary.copy(alpha = 0.60f), Color.Transparent),
                        center = Offset(w * 0.20f, h * 0.18f),
                        radius = w * 0.85f
                    ),
                    radius = w * 0.85f,
                    center = Offset(w * 0.20f, h * 0.18f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PreviewPaletteSecondary.copy(alpha = 0.50f), Color.Transparent),
                        center = Offset(w * 0.86f, h * 0.48f),
                        radius = w * 0.78f
                    ),
                    radius = w * 0.78f,
                    center = Offset(w * 0.86f, h * 0.48f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(PreviewPaletteAccent.copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(w * 0.30f, h * 0.90f),
                        radius = w * 0.72f
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.30f, h * 0.90f)
                )
                drawRect(
                    brush = Brush.verticalGradient(
                        0f to Color(0x48090B14),
                        0.4f to Color(0x30090B14),
                        1f to Color(0x78080A12)
                    )
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 1. Real NowPlayingTopChrome: Grabber + Centered Cover/Lyrics Pill + Timer
            Box(
                modifier = Modifier
                    .width(28.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(grabberColor)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp)
            ) {
                PreviewCoverLyricsPillSwitch(
                    isLyricsMode = isLyricsMode,
                    pillBgColor = pillBgColor,
                    pillActiveColor = pillActiveColor,
                    activeTextColor = fgColor,
                    inactiveTextColor = subFgColor,
                    onSelect = onSelectLyricsMode,
                    modifier = Modifier.align(Alignment.Center)
                )
                Icon(
                    imageVector = BusicIcons.Timer,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(15.dp)
                )
            }

            Spacer(modifier = Modifier.height(8.dp))

            // 2. Real Middle Stage: Cover Mode vs Lyrics Mode
            AnimatedContent(
                targetState = isLyricsMode,
                transitionSpec = {
                    fadeIn(tween(220)).togetherWith(fadeOut(tween(160)))
                },
                label = "previewModeContent"
            ) { lyricsMode ->
                if (lyricsMode) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(126.dp),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        // Exact Lyrics Mini-Header (Artwork + Title/Subtitle + Heart)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                PreviewArtworkTile(
                                    sizeDp = 30,
                                    cornerDp = 8,
                                    iconDp = 14
                                )
                                Column {
                                    Text(
                                        text = "晴天",
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = fgColor,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "周杰伦 · 叶惠美",
                                        fontSize = 9.5.sp,
                                        color = subFgColor,
                                        maxLines = 1
                                    )
                                }
                            }
                            Icon(
                                imageVector = BusicIcons.Favorites,
                                contentDescription = null,
                                tint = fgColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }

                        // Exact Lyrics Stage lines
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Text(
                                text = "从前从前 有个人爱你很久",
                                fontSize = 10.sp,
                                color = fgColor.copy(alpha = 0.34f),
                                textAlign = textAlign,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "但偏偏 风渐渐 把距离吹得好远",
                                style = if (settings.enableWordKaraoke) {
                                    TextStyle(
                                        brush = karaokeBrush,
                                        fontSize = mainFontSp.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    TextStyle(
                                        color = fgColor,
                                        fontSize = mainFontSp.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                },
                                textAlign = textAlign,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Text(
                                text = "But somehow the wind blew us far apart",
                                fontSize = 10.sp,
                                color = subFgColor,
                                textAlign = textAlign,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Subtle spacer matching LyricsStage rhythm
                        Spacer(modifier = Modifier.height(2.dp))
                    }
                } else {
                    // Exact Cover Mode Stage (Format/Stem pills + Square Cover + Optional Single-Line Lyric + Meta & Action Icons)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(126.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(pillBgColor)
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            ) {
                                Text(
                                    text = "本地 · FLAC",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = subFgColor
                                )
                            }
                            Row(
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(pillBgColor)
                                    .padding(horizontal = 7.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(
                                    imageVector = BusicIcons.StemMix,
                                    contentDescription = null,
                                    tint = fgColor,
                                    modifier = Modifier.size(9.dp)
                                )
                                Text(
                                    text = "分轨",
                                    fontSize = 8.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = subFgColor
                                )
                            }
                        }

                        PreviewArtworkTile(
                            sizeDp = if (settings.showCoverPreviewLyric) 52 else 64,
                            cornerDp = 12,
                            iconDp = 22
                        )

                        AnimatedVisibility(
                            visible = settings.showCoverPreviewLyric,
                            enter = fadeIn(tween(180)) + expandVertically(),
                            exit = fadeOut(tween(140)) + shrinkVertically()
                        ) {
                            Text(
                                text = "但偏偏 风渐渐 把距离吹得好远",
                                fontSize = 9.5.sp,
                                color = subFgColor,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "晴天",
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = fgColor,
                                    maxLines = 1
                                )
                                Text(
                                    text = "周杰伦 · 叶惠美",
                                    fontSize = 9.5.sp,
                                    color = subFgColor,
                                    maxLines = 1
                                )
                            }
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = BusicIcons.Add,
                                    contentDescription = null,
                                    tint = fgColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Icon(
                                    imageVector = BusicIcons.Lyrics,
                                    contentDescription = null,
                                    tint = fgColor,
                                    modifier = Modifier.size(14.dp)
                                )
                                Icon(
                                    imageVector = BusicIcons.Favorites,
                                    contentDescription = null,
                                    tint = fgColor,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (useCompactTransport) 6.dp else 8.dp))

            // 3. Exact NowPlayingBottomTransport (Scrubber + Timestamps + 5-Icon FULL vs 3-Icon COMPACT)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(sliderTrackColor)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.38f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(sliderActiveColor)
                )
            }
            Spacer(modifier = Modifier.height(3.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(text = "01:12", fontSize = 9.sp, color = subFgColor)
                Text(text = "04:29", fontSize = 9.sp, color = subFgColor)
            }

            Spacer(modifier = Modifier.height(if (useCompactTransport) 5.dp else 7.dp))

            val playBtnSize by animateDpAsState(
                targetValue = if (useCompactTransport) 26.dp else 34.dp,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                label = "previewPlayBtnSize"
            )
            val playIconSize by animateDpAsState(
                targetValue = if (useCompactTransport) 13.dp else 16.dp,
                animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                label = "previewPlayIconSize"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = if (useCompactTransport) {
                    Arrangement.spacedBy(22.dp, Alignment.CenterHorizontally)
                } else {
                    Arrangement.SpaceBetween
                }
            ) {
                if (!useCompactTransport) {
                    Icon(
                        imageVector = BusicIcons.RepeatAll,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
                Icon(
                    imageVector = BusicIcons.SkipPrevious,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(if (useCompactTransport) 16.dp else 19.dp)
                )
                Box(
                    modifier = Modifier
                        .size(playBtnSize)
                        .clip(CircleShape)
                        .background(playBtnContainerColor),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = BusicIcons.Pause,
                        contentDescription = null,
                        tint = playBtnContentColor,
                        modifier = Modifier.size(playIconSize)
                    )
                }
                Icon(
                    imageVector = BusicIcons.SkipNext,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(if (useCompactTransport) 16.dp else 19.dp)
                )
                if (!useCompactTransport) {
                    Icon(
                        imageVector = BusicIcons.Playlist,
                        contentDescription = null,
                        tint = fgColor,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PreviewCoverLyricsPillSwitch(
    isLyricsMode: Boolean,
    pillBgColor: Color,
    pillActiveColor: Color,
    activeTextColor: Color,
    inactiveTextColor: Color,
    onSelect: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabWidth = 38.dp
    val indicatorOffset by animateDpAsState(
        targetValue = if (isLyricsMode) tabWidth else 0.dp,
        animationSpec = spring(dampingRatio = 0.80f, stiffness = 420f),
        label = "previewPillOffset"
    )
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(pillBgColor)
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(tabWidth)
                .height(18.dp)
                .clip(CircleShape)
                .background(pillActiveColor)
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .width(tabWidth)
                    .height(18.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(false) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "封面",
                    fontSize = 9.5.sp,
                    fontWeight = if (!isLyricsMode) FontWeight.Bold else FontWeight.Medium,
                    color = if (!isLyricsMode) activeTextColor else inactiveTextColor
                )
            }
            Box(
                modifier = Modifier
                    .width(tabWidth)
                    .height(18.dp)
                    .clip(CircleShape)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { onSelect(true) },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "歌词",
                    fontSize = 9.5.sp,
                    fontWeight = if (isLyricsMode) FontWeight.Bold else FontWeight.Medium,
                    color = if (isLyricsMode) activeTextColor else inactiveTextColor
                )
            }
        }
    }
}

@Composable
private fun PreviewArtworkTile(
    sizeDp: Int,
    cornerDp: Int,
    iconDp: Int
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(RoundedCornerShape(cornerDp.dp))
            .background(
                Brush.linearGradient(
                    listOf(PreviewPalettePrimary, PreviewPaletteSecondary, PreviewPaletteDeep)
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = BusicIcons.Music,
            contentDescription = null,
            tint = Color.White,
            modifier = Modifier.size(iconDp.dp)
        )
    }
}

// ===== Page 5: Final Welcome ("欢迎使用") =====
@Composable
private fun OnboardingReadyWelcomePage(
    state: BusicUiState,
    pureBackground: Color,
    cardColor: Color,
    isActive: Boolean
) {
    val emblemScale = remember { Animatable(0.70f) }
    val emblemAlpha = remember { Animatable(0f) }
    val ring1 = remember { Animatable(0f) }
    val ring2 = remember { Animatable(0f) }
    val textProgress = remember { Animatable(0f) }
    val cardProgress = remember { Animatable(0f) }

    LaunchedEffect(isActive) {
        if (isActive) {
            emblemScale.snapTo(0.70f)
            emblemAlpha.snapTo(0f)
            ring1.snapTo(0f)
            ring2.snapTo(0f)
            textProgress.snapTo(0f)
            cardProgress.snapTo(0f)

            launch { emblemAlpha.animateTo(1f, tween(300, easing = FastOutSlowInEasing)) }
            launch {
                emblemScale.animateTo(
                    1f,
                    spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow)
                )
            }
            launch {
                delay(100L)
                ring1.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
            }
            launch {
                delay(240L)
                ring2.animateTo(1f, tween(760, easing = FastOutSlowInEasing))
            }
            launch {
                delay(160L)
                textProgress.animateTo(1f, tween(360, easing = FastOutSlowInEasing))
            }
            launch {
                delay(260L)
                cardProgress.animateTo(1f, spring(dampingRatio = 0.84f, stiffness = 360f))
            }
        }
    }

    val grantedCount = (if (state.hasAudioPermission) 1 else 0) +
        (if (state.hasMediaAudioPermission) 1 else 0) +
        (if (state.hasNearbyDevicesPermission) 1 else 0)
    val ls = state.settings.lyricsSettings
    val styleSummary = "${ls.backgroundStyle.label} · ${ls.alignment.label} · ${ls.fontSize.label}"

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 12.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier.size(164.dp),
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val p1 = ring1.value
                if (p1 > 0.01f && p1 < 0.99f) {
                    drawCircle(
                        color = QuickLocalAccent.copy(alpha = (1f - p1) * 0.34f),
                        radius = size.minDimension * (0.28f + 0.22f * p1),
                        style = Stroke(width = 2.dp.toPx())
                    )
                }
                val p2 = ring2.value
                if (p2 > 0.01f && p2 < 0.99f) {
                    drawCircle(
                        color = QuickRecentAccent.copy(alpha = (1f - p2) * 0.26f),
                        radius = size.minDimension * (0.26f + 0.24f * p2),
                        style = Stroke(width = 1.6.dp.toPx())
                    )
                }
            }

            Box(
                modifier = Modifier.graphicsLayer {
                    scaleX = emblemScale.value
                    scaleY = emblemScale.value
                    alpha = emblemAlpha.value
                }
            ) {
                BusicRibbonLogo(
                    punchColor = pureBackground,
                    modifier = Modifier.size(104.dp)
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(pureBackground)
                        .padding(3.dp)
                        .clip(CircleShape)
                        .background(QuickLocalAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = BusicIcons.Check,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .padding(horizontal = 20.dp)
                .graphicsLayer {
                    alpha = textProgress.value
                    translationY = (1f - textProgress.value) * 20.dp.toPx()
                }
        ) {
            Text(
                text = "欢迎使用",
                style = MiuixTheme.textStyles.title1,
                fontWeight = FontWeight.Bold,
                color = MiuixTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = "一切已准备就绪，开启你的 Busic 音乐之旅",
                style = MiuixTheme.textStyles.body2,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                textAlign = TextAlign.Center
            )
        }

        Spacer(modifier = Modifier.height(28.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer {
                    val c = cardProgress.value.coerceIn(0f, 1f)
                    alpha = c
                    translationY = (1f - c) * 20.dp.toPx()
                },
            colors = CardDefaults.defaultColors(color = cardColor)
        ) {
            BasicComponent(
                title = "系统权限",
                summary = "已完成 $grantedCount / 3 项权限配置",
                startAction = {
                    SourceIconBadge(icon = BusicIcons.Check, tint = QuickLocalAccent)
                }
            )
            HorizontalDivider(
                modifier = Modifier.padding(horizontal = 16.dp),
                color = MiuixTheme.colorScheme.dividerLine
            )
            BasicComponent(
                title = "播放页样式",
                summary = styleSummary,
                startAction = {
                    SourceIconBadge(icon = BusicIcons.Lyrics, tint = QuickRecentAccent)
                }
            )
        }
    }
}

@Composable
private fun OnboardingBottomBar(
    currentStep: Int,
    stepCount: Int,
    onSelectStep: (Int) -> Unit,
    onPrimaryClick: () -> Unit
) {
    val buttonLabel = when (currentStep) {
        0 -> "开始体验"
        stepCount - 1 -> "进入 Busic"
        else -> "下一步"
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 18.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (idx in 0 until stepCount) {
                val active = idx == currentStep
                val width by animateDpAsState(
                    targetValue = if (active) 20.dp else 6.dp,
                    animationSpec = spring(dampingRatio = 0.82f, stiffness = 420f),
                    label = "stepDotWidth"
                )
                val color by animateColorAsState(
                    targetValue = if (active) {
                        MiuixTheme.colorScheme.primary
                    } else {
                        MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.28f)
                    },
                    animationSpec = tween(220),
                    label = "stepDotColor"
                )
                Box(
                    modifier = Modifier
                        .height(6.dp)
                        .width(width)
                        .clip(CircleShape)
                        .background(color)
                        .clickable { onSelectStep(idx) }
                )
            }
        }

        Button(
            onClick = onPrimaryClick,
            colors = ButtonDefaults.buttonColorsPrimary(),
            cornerRadius = 16.dp,
            minHeight = 50.dp,
            insideMargin = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            AnimatedContent(
                targetState = buttonLabel,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInVertically { it / 3 })
                        .togetherWith(fadeOut(tween(130)) + slideOutVertically { -it / 3 })
                },
                label = "onboardingPrimaryLabel"
            ) { label ->
                Text(
                    text = label,
                    style = MiuixTheme.textStyles.button,
                    fontWeight = FontWeight.SemiBold,
                    color = MiuixTheme.colorScheme.onPrimary
                )
            }
        }
    }
}
