package cn.bin.busic.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Text
import kotlin.math.pow

/**
 * Scheme A Launch Animation ("织带打孔 · Ribbon Weave & Punch"):
 * Home is already composed & laid out during initial cold-start Frame 0 underneath the
 * native Android 14+ splash window, while live glass shaders & hidden Mine tab stay deferred
 * until after this overlay finishes. That eliminates any late composition/layout stall at the
 * end of the splash so the animation plays as one unbroken, silky motion straight into Home:
 * - Settle (2 frames): Absorbs cold-start Frame 0 before starting the clock.
 * - Phase 1 (0..640ms): Ribbon weave, staggered 0·1·0·1 punches, acoustic ripple & "Busic" wordmark.
 * - Phase 2 (90ms hold): Crisp hero settle beat while logo is completely calm.
 * - Phase 3 (220ms pure-GPU dissolve): Separate exitProgressState read ONLY by graphicsLayer
 *   (zero Canvas redraws during fade-out) for a locked 60/120fps reveal.
 */
@Composable
fun BusicSplashOverlay(
    onFinished: () -> Unit,
    pureMonochromeBg: Boolean = false,
    modifier: Modifier = Modifier
) {
    val isDark = isSystemInDarkTheme()
    val clockMsState = remember { mutableFloatStateOf(0f) }
    val exitProgressState = remember { mutableFloatStateOf(0f) }
    val blocker = remember { MutableInteractionSource() }

    LaunchedEffect(Unit) {
        // Wait for cold-start Frame 0 (Home mount + native splash handoff) to settle before starting clock
        repeat(2) { withFrameNanos { } }
        var lastNanos = withFrameNanos { it }
        var elapsed = 0f

        // Phase 1 (0..640ms) + Phase 2 (640..730ms brief hero breath)
        val totalIntroMs = 730f
        while (elapsed < totalIntroMs) {
            val now = withFrameNanos { it }
            val dtMs = ((now - lastNanos) / 1_000_000f).coerceIn(0f, 34f)
            lastNanos = now
            elapsed = (elapsed + dtMs).coerceAtMost(totalIntroMs)
            // Freeze clockMsState at 640f during the 90ms hero breath so Canvas skips unnecessary redraws
            val clampedIntro = elapsed.coerceAtMost(640f)
            if (clockMsState.floatValue != clampedIntro) {
                clockMsState.floatValue = clampedIntro
            }
        }

        // Phase 3 (220ms pure-GPU dissolve): only outer graphicsLayer reads exitProgressState
        lastNanos = withFrameNanos { it }
        var exitElapsed = 0f
        val exitDurationMs = 220f
        while (exitElapsed < exitDurationMs) {
            val now = withFrameNanos { it }
            val dtMs = ((now - lastNanos) / 1_000_000f).coerceIn(0f, 34f)
            lastNanos = now
            exitElapsed = (exitElapsed + dtMs).coerceAtMost(exitDurationMs)
            exitProgressState.floatValue = (exitElapsed / exitDurationMs).coerceIn(0f, 1f)
        }
        exitProgressState.floatValue = 1f
        onFinished()
    }

    val punchColor = when {
        pureMonochromeBg && isDark -> Color.Black
        pureMonochromeBg -> Color.White
        isDark -> Color(0xFF0D1017)
        else -> Color.White
    }
    val wordColor = when {
        pureMonochromeBg && isDark -> Color.White
        pureMonochromeBg -> Color.Black
        isDark -> Color(0xFFF1F5F9)
        else -> Color(0xFF141A29)
    }

    val lightBgColors = remember { listOf(Color(0xFFFFFFFF), Color(0xFFF2F6FC)) }
    val darkBgColors = remember { listOf(Color(0xFF161E31), Color(0xFF0D1017)) }

    // Pre-allocated geometry & brush cache rebuilt only when Canvas size changes
    val geomCache = remember { SplashRibbonGeometryCache() }

    Box(
        modifier = modifier
            .fillMaxSize()
            .graphicsLayer {
                val pOut = easeOutCubic(exitProgressState.floatValue)
                alpha = (1f - pOut).coerceIn(0f, 1f)
                val s = 1f + pOut * 0.045f
                scaleX = s
                scaleY = s
            }
            .drawBehind {
                if (pureMonochromeBg) {
                    drawRect(color = if (isDark) Color.Black else Color.White)
                } else if (isDark) {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = darkBgColors,
                            center = Offset(size.width * 0.5f, size.height * 0.44f),
                            radius = size.maxDimension * 0.65f
                        )
                    )
                } else {
                    drawRect(
                        brush = Brush.linearGradient(
                            colors = lightBgColors,
                            start = Offset.Zero,
                            end = Offset(size.width, size.height)
                        )
                    )
                }
            }
            .clickable(interactionSource = blocker, indication = null, onClick = {}),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Canvas(modifier = Modifier.size(116.dp)) {
                val ms = clockMsState.floatValue
                val u = size.width / 108f
                geomCache.ensureSize(size.width, u)

                // 1. Acoustic Ripple expanding softly upon binary punch climax (finishes cleanly at 640ms)
                val pRip = seg(ms, 340f, 300f)
                if (pRip > 0f && pRip < 1f) {
                    val radius = (30f + 42f * easeOutCubic(pRip)) * u
                    drawCircle(
                        color = Color(0xFF3B8DFF).copy(alpha = (1f - pRip) * 0.42f),
                        radius = radius,
                        center = Offset(54f * u, 54f * u),
                        style = Stroke(width = 2.0f * u)
                    )
                }

                val pBack = easeOutCubic(seg(ms, 10f, 300f))
                val pFront = easeOutQuart(seg(ms, 70f, 320f))

                // 2. Back Coral-Crimson Harmony Ribbon (with soft shadow)
                if (pBack > 0.005f) {
                    val drawPathBack = if (pBack >= 0.999f) {
                        geomCache.backFullPath
                    } else {
                        geomCache.backTrimPath.reset()
                        geomCache.backMeasure.getSegment(
                            0f,
                            geomCache.backMeasure.length * pBack,
                            geomCache.backTrimPath,
                            true
                        )
                        geomCache.backTrimPath
                    }
                    val backAlpha = 0.66f * (pBack * 2.5f).coerceAtMost(1f)
                    translate(top = 2.8f * u) {
                        drawPath(
                            path = drawPathBack,
                            color = Color(0xFFE83A52).copy(alpha = 0.12f * (backAlpha / 0.66f)),
                            style = Stroke(width = 17.2f * u, cap = StrokeCap.Round)
                        )
                    }
                    drawPath(
                        path = drawPathBack,
                        brush = geomCache.coralBrush,
                        alpha = backAlpha,
                        style = Stroke(width = 16.5f * u, cap = StrokeCap.Round)
                    )
                }

                // 3. Front Miuix Cobalt-Blue Melody Ribbon (with soft shadow)
                if (pFront > 0.005f) {
                    val drawPathFront = if (pFront >= 0.999f) {
                        geomCache.frontFullPath
                    } else {
                        geomCache.frontTrimPath.reset()
                        geomCache.frontMeasure.getSegment(
                            0f,
                            geomCache.frontMeasure.length * pFront,
                            geomCache.frontTrimPath,
                            true
                        )
                        geomCache.frontTrimPath
                    }
                    val shadowAlpha = if (isDark) 0.28f else 0.16f
                    translate(top = 3.2f * u) {
                        drawPath(
                            path = drawPathFront,
                            color = Color(0xFF2646A8).copy(alpha = shadowAlpha * pFront),
                            style = Stroke(width = 21.2f * u, cap = StrokeCap.Round)
                        )
                    }
                    drawPath(
                        path = drawPathFront,
                        brush = geomCache.blueBrush,
                        style = Stroke(width = 20.5f * u, cap = StrokeCap.Round)
                    )
                }

                // 4. Staggered Music-Box Binary Perforations: 0 · 1 · 0 · 1 (settled by 600ms)
                val s0 = popScale(seg(ms, 250f, 200f))
                if (s0 > 0.01f) {
                    drawCircle(
                        color = punchColor,
                        radius = 3.4f * u * s0,
                        center = Offset(35.2f * u, 69.5f * u)
                    )
                }

                val s1 = popScale(seg(ms, 300f, 200f))
                if (s1 > 0.01f) {
                    val pivot = Offset(48.4f * u, 58.4f * u)
                    scale(scaleX = s1, scaleY = s1, pivot = pivot) {
                        rotate(degrees = -45f, pivot = pivot) {
                            drawRoundRect(
                                color = punchColor,
                                topLeft = Offset(42.8f * u, 55.6f * u),
                                size = Size(11.2f * u, 5.6f * u),
                                cornerRadius = CornerRadius(2.8f * u, 2.8f * u)
                            )
                        }
                    }
                }

                val s2 = popScale(seg(ms, 350f, 200f))
                if (s2 > 0.01f) {
                    drawCircle(
                        color = punchColor,
                        radius = 3.4f * u * s2,
                        center = Offset(61.2f * u, 45.4f * u)
                    )
                }

                val s3 = popScale(seg(ms, 400f, 200f))
                if (s3 > 0.01f) {
                    val pivot = Offset(73.6f * u, 39.0f * u)
                    scale(scaleX = s3, scaleY = s3, pivot = pivot) {
                        rotate(degrees = -10f, pivot = pivot) {
                            drawRoundRect(
                                color = punchColor,
                                topLeft = Offset(68.5f * u, 36.2f * u),
                                size = Size(10.2f * u, 5.6f * u),
                                cornerRadius = CornerRadius(2.8f * u, 2.8f * u)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = "Busic",
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.4).sp,
                color = wordColor,
                modifier = Modifier.graphicsLayer {
                    val pw = easeOutCubic(seg(clockMsState.floatValue, 380f, 240f))
                    alpha = pw
                    translationY = (1f - pw) * 10.dp.toPx()
                }
            )
        }
    }
}

private class SplashRibbonGeometryCache {
    private var cachedWidth: Float = -1f
    val backFullPath = Path()
    val frontFullPath = Path()
    val backTrimPath = Path()
    val frontTrimPath = Path()
    val backMeasure = PathMeasure()
    val frontMeasure = PathMeasure()
    var coralBrush: Brush = Brush.linearGradient(listOf(Color(0xFFFF6B7A), Color(0xFFE83A52)))
        private set
    var blueBrush: Brush = Brush.linearGradient(listOf(Color(0xFF3B8DFF), Color(0xFF1B5FF0)))
        private set

    fun ensureSize(width: Float, u: Float) {
        if (cachedWidth == width) return
        cachedWidth = width

        backFullPath.reset()
        backFullPath.moveTo(29f * u, 43f * u)
        backFullPath.cubicTo(46f * u, 27f * u, 62f * u, 79f * u, 79f * u, 65f * u)
        backMeasure.setPath(backFullPath, false)

        frontFullPath.reset()
        frontFullPath.moveTo(28f * u, 69f * u)
        frontFullPath.cubicTo(45f * u, 77f * u, 63f * u, 31f * u, 80f * u, 39f * u)
        frontMeasure.setPath(frontFullPath, false)

        coralBrush = Brush.linearGradient(
            colors = listOf(Color(0xFFFF6B7A), Color(0xFFE83A52)),
            start = Offset(25f * u, 30f * u),
            end = Offset(83f * u, 74f * u)
        )
        blueBrush = Brush.linearGradient(
            colors = listOf(Color(0xFF3B8DFF), Color(0xFF1B5FF0)),
            start = Offset(24f * u, 34f * u),
            end = Offset(84f * u, 74f * u)
        )
    }
}

@Composable
fun BusicRibbonLogo(
    punchColor: Color,
    modifier: Modifier = Modifier
) {
    val geomCache = remember { SplashRibbonGeometryCache() }
    Canvas(modifier = modifier) {
        val u = size.width / 108f
        geomCache.ensureSize(size.width, u)

        drawPath(
            path = geomCache.backFullPath,
            brush = geomCache.coralBrush,
            alpha = 0.66f,
            style = Stroke(width = 16.5f * u, cap = StrokeCap.Round)
        )
        drawPath(
            path = geomCache.frontFullPath,
            brush = geomCache.blueBrush,
            style = Stroke(width = 20.5f * u, cap = StrokeCap.Round)
        )

        drawCircle(
            color = punchColor,
            radius = 3.4f * u,
            center = Offset(35.2f * u, 69.5f * u)
        )
        rotate(degrees = -45f, pivot = Offset(48.4f * u, 58.4f * u)) {
            drawRoundRect(
                color = punchColor,
                topLeft = Offset(42.8f * u, 55.6f * u),
                size = Size(11.2f * u, 5.6f * u),
                cornerRadius = CornerRadius(2.8f * u, 2.8f * u)
            )
        }
        drawCircle(
            color = punchColor,
            radius = 3.4f * u,
            center = Offset(61.2f * u, 45.4f * u)
        )
        rotate(degrees = -10f, pivot = Offset(73.6f * u, 39.0f * u)) {
            drawRoundRect(
                color = punchColor,
                topLeft = Offset(68.5f * u, 36.2f * u),
                size = Size(10.2f * u, 5.6f * u),
                cornerRadius = CornerRadius(2.8f * u, 2.8f * u)
            )
        }
    }
}

private fun seg(ms: Float, start: Float, duration: Float): Float =
    ((ms - start) / duration).coerceIn(0f, 1f)

private fun easeOutCubic(t: Float): Float = 1f - (1f - t).pow(3)

private fun easeOutQuart(t: Float): Float = 1f - (1f - t).pow(4)

private fun popScale(t: Float): Float {
    if (t <= 0f) return 0f
    val s = 2.15f
    val u = t - 1f
    return (1f + (s + 1f) * u * u * u + s * u * u).coerceAtLeast(0f)
}
