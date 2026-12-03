package cn.bin.busic.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import cn.bin.busic.R
import cn.bin.busic.model.StemEngineStatus
import cn.bin.busic.model.StemSeparationConfig
import cn.bin.busic.ui.motion.bouncyClickable
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.LayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassBottomSheet
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Deterministic fixed time-domain audio waveform amplitudes (61 bars; index 30 sits dead center).
 * Shaped like a clean musical phrase envelope so the scrubber reads immediately as an audio waveform.
 */
private val FIXED_WAVEFORM_AMPLITUDES = floatArrayOf(
    0.16f, 0.24f, 0.34f, 0.22f, 0.42f, 0.56f, 0.38f, 0.68f, 0.84f, 0.62f,
    0.46f, 0.74f, 0.92f, 0.70f, 0.44f, 0.30f, 0.52f, 0.78f, 0.64f, 0.40f,
    0.58f, 0.86f, 0.96f, 0.76f, 0.50f, 0.36f, 0.60f, 0.82f, 0.68f, 0.48f,
    0.90f, // exact center bar (index 30)
    0.48f, 0.68f, 0.82f, 0.60f, 0.36f, 0.50f, 0.76f, 0.96f, 0.86f, 0.58f,
    0.40f, 0.64f, 0.78f, 0.52f, 0.30f, 0.44f, 0.70f, 0.92f, 0.74f, 0.46f,
    0.62f, 0.84f, 0.68f, 0.38f, 0.56f, 0.42f, 0.22f, 0.34f, 0.24f, 0.16f
)

@Composable
fun StemMixerBottomSheet(
    show: Boolean,
    backdrop: LayerBackdrop,
    config: StemSeparationConfig,
    status: StemEngineStatus,
    onDismiss: () -> Unit,
    onSetEnabled: (Boolean) -> Unit,
    onBalanceChange: (Float) -> Unit
) {
    val stemTitle = stringResource(R.string.stem_title)
    GlassBottomSheet(
        show = show,
        backdrop = backdrop,
        progressiveBlur = false,
        title = stemTitle,
        onDismissRequest = onDismiss
    ) { sheetPadding ->
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(sheetPadding)
                .padding(top = 4.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Card(modifier = Modifier.fillMaxWidth()) {
                val summary = when (if (config.enabled) status else StemEngineStatus.IDLE) {
                    StemEngineStatus.BUFFERING -> R.string.stem_engine_preparing
                    StemEngineStatus.UNSUPPORTED -> R.string.stem_engine_unsupported
                    StemEngineStatus.FAILED -> R.string.stem_engine_failed
                    StemEngineStatus.IDLE, StemEngineStatus.ACTIVE -> R.string.stem_engine_label
                }
                SwitchPreference(
                    checked = config.enabled,
                    onCheckedChange = onSetEnabled,
                    title = stemTitle,
                    summary = stringResource(summary)
                )
            }

            // 2. Fixed Time-Domain Waveform Balance Slider (Left = Vocals, Center = Original, Right = Accompaniment)
            Card(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 14.dp, vertical = 16.dp)
            ) {
                val balance = config.balance
                val isVocalSide = config.enabled && balance < -0.04f
                val isAccSide = config.enabled && balance > 0.04f

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = stringResource(R.string.stem_vocals),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = if (isVocalSide) FontWeight.Bold else FontWeight.Medium,
                        color = if (isVocalSide) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .bouncyClickable(pressedScale = 0.92f) { onBalanceChange(-1f) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )

                    val centerLabel = when {
                        !config.enabled || abs(balance) < 0.04f -> stringResource(R.string.stem_original)
                        balance <= -0.96f -> stringResource(R.string.stem_pure_vocals)
                        balance < 0f -> stringResource(R.string.stem_vocals_percent, (-balance * 100f).roundToInt())
                        balance >= 0.96f -> stringResource(R.string.stem_pure_accompaniment)
                        else -> stringResource(R.string.stem_accompaniment_percent, (balance * 100f).roundToInt())
                    }
                    Text(
                        text = centerLabel,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (config.enabled && abs(balance) >= 0.04f) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurface
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .bouncyClickable(pressedScale = 0.92f) { onBalanceChange(0f) }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                    )

                    Text(
                        text = stringResource(R.string.stem_accompaniment),
                        style = MiuixTheme.textStyles.body2,
                        fontWeight = if (isAccSide) FontWeight.Bold else FontWeight.Medium,
                        color = if (isAccSide) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.onSurfaceVariantSummary
                        },
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .bouncyClickable(pressedScale = 0.92f) { onBalanceChange(1f) }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                FixedWaveformBalanceSlider(
                    balance = balance,
                    enabled = config.enabled,
                    onBalanceChange = onBalanceChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                )
            }
        }
    }
}

@Composable
private fun FixedWaveformBalanceSlider(
    balance: Float,
    enabled: Boolean,
    onBalanceChange: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val latestOnChange by rememberUpdatedState(onBalanceChange)
    var isDragging by remember { mutableStateOf(false) }
    var lastDetentZone by remember { mutableFloatStateOf(0f) }

    val primaryColor = MiuixTheme.colorScheme.primary
    val onSurfaceColor = MiuixTheme.colorScheme.onSurface
    val trackBgColor = MiuixTheme.colorScheme.surfaceContainer

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .background(trackBgColor)
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    isDragging = true
                    val sidePad = 14.dp.toPx()

                    fun updateFromX(x: Float) {
                        val usable = (size.width - sidePad * 2f).coerceAtLeast(1f)
                        val norm = ((x - sidePad) / usable).coerceIn(0f, 1f)
                        val raw = norm * 2f - 1f
                        // Gentle magnetic snap around dead-center (0f)
                        val snapped = when {
                            abs(raw) < 0.045f -> 0f
                            raw <= -0.975f -> -1f
                            raw >= 0.975f -> 1f
                            else -> raw
                        }
                        val detentZone = when (snapped) {
                            0f -> 0f
                            -1f -> -1f
                            1f -> 1f
                            else -> 99f
                        }
                        if (detentZone != 99f && detentZone != lastDetentZone) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        lastDetentZone = detentZone
                        latestOnChange(snapped)
                    }

                    updateFromX(down.position.x)
                    down.consume()

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (abs(change.positionChange().x) > 0.1f) {
                            updateFromX(change.position.x)
                            change.consume()
                        }
                    }
                    isDragging = false
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val sidePad = 14.dp.toPx()
            val usableWidth = (size.width - sidePad * 2f).coerceAtLeast(1f)
            val centerY = size.height * 0.5f
            val centerX = sidePad + usableWidth * 0.5f
            val maxBarHalfH = size.height * 0.36f

            val clampedBalance = balance.coerceIn(-1f, 1f)
            val normPos = (clampedBalance + 1f) * 0.5f
            val thumbX = sidePad + normPos * usableWidth

            // Subtle horizontal center baseline
            drawLine(
                color = onSurfaceColor.copy(alpha = if (enabled) 0.09f else 0.05f),
                start = Offset(sidePad, centerY),
                end = Offset(size.width - sidePad, centerY),
                strokeWidth = 1.dp.toPx()
            )

            // Fixed time-domain waveform bars
            val barCount = FIXED_WAVEFORM_AMPLITUDES.size
            val slotW = usableWidth / barCount
            val barW = (slotW * 0.56f).coerceIn(1.8.dp.toPx(), 3.6.dp.toPx())
            val barRadius = CornerRadius(barW * 0.5f, barW * 0.5f)

            val activeMinX = minOf(centerX, thumbX)
            val activeMaxX = maxOf(centerX, thumbX)
            val hasOffset = enabled && abs(clampedBalance) >= 0.04f

            val inactiveBarColor: Color = onSurfaceColor.copy(alpha = if (enabled) 0.22f else 0.13f)

            for (i in 0 until barCount) {
                val barCenterX = sidePad + (i + 0.5f) * slotW
                val amp = FIXED_WAVEFORM_AMPLITUDES[i]
                val halfH = (amp * maxBarHalfH).coerceAtLeast(2.5.dp.toPx())

                val inActiveSpan = hasOffset && barCenterX in activeMinX..activeMaxX
                val color = if (inActiveSpan) {
                    val distFrac = (abs(barCenterX - centerX) / (usableWidth * 0.5f)).coerceIn(0f, 1f)
                    primaryColor.copy(alpha = 0.62f + 0.38f * distFrac)
                } else {
                    inactiveBarColor
                }

                drawRoundRect(
                    color = color,
                    topLeft = Offset(barCenterX - barW * 0.5f, centerY - halfH),
                    size = Size(barW, halfH * 2f),
                    cornerRadius = barRadius
                )
            }

            // Crisp top & bottom center reference ticks at 50%
            val tickH = 5.dp.toPx()
            val tickColor = onSurfaceColor.copy(alpha = if (enabled) 0.28f else 0.14f)
            drawLine(
                color = tickColor,
                start = Offset(centerX, 6.dp.toPx()),
                end = Offset(centerX, 6.dp.toPx() + tickH),
                strokeWidth = 1.4.dp.toPx()
            )
            drawLine(
                color = tickColor,
                start = Offset(centerX, size.height - 6.dp.toPx() - tickH),
                end = Offset(centerX, size.height - 6.dp.toPx()),
                strokeWidth = 1.4.dp.toPx()
            )

            // Precision scrubber needle & subtle halo
            val needleW = if (isDragging) 4.dp.toPx() else 3.2.dp.toPx()
            val needlePadV = 9.dp.toPx()
            val needleH = (size.height - needlePadV * 2f).coerceAtLeast(16.dp.toPx())
            val needleColor = if (enabled) primaryColor else onSurfaceColor.copy(alpha = 0.45f)

            if (enabled) {
                drawRoundRect(
                    color = primaryColor.copy(alpha = if (isDragging) 0.22f else 0.13f),
                    topLeft = Offset(thumbX - needleW * 2.1f, needlePadV - 2.dp.toPx()),
                    size = Size(needleW * 4.2f, needleH + 4.dp.toPx()),
                    cornerRadius = CornerRadius(needleW * 2.1f, needleW * 2.1f)
                )
            }

            drawRoundRect(
                color = needleColor,
                topLeft = Offset(thumbX - needleW * 0.5f, needlePadV),
                size = Size(needleW, needleH),
                cornerRadius = CornerRadius(needleW * 0.5f, needleW * 0.5f)
            )
        }
    }
}
