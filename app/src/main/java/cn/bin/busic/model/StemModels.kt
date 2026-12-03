package cn.bin.busic.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import cn.bin.busic.R
import cn.bin.busic.i18n.AppStrings
import kotlin.math.abs

enum class StemPreset(
    val label: String,
    val shortLabel: String,
    @StringRes val labelRes: Int,
    @StringRes val shortLabelRes: Int
) {
    ORIGINAL("原唱", "原唱", R.string.stem_preset_original, R.string.stem_preset_original),
    ACCOMPANIMENT("纯伴奏", "伴奏", R.string.stem_preset_accompaniment, R.string.stem_accompaniment),
    VOCALS_ONLY("纯人声", "人声", R.string.stem_preset_vocals_only, R.string.stem_vocals),
    KARAOKE_GUIDE("跟唱微留", "跟唱", R.string.stem_preset_karaoke_guide, R.string.stem_preset_karaoke_guide),
    CUSTOM("自定义", "分轨", R.string.stem_preset_custom, R.string.stem_short)
}

@Immutable
data class StemSeparationConfig(
    val enabled: Boolean = false,
    val vocalGain: Float = 1f,
    val accompanimentGain: Float = 1f
) {
    val activePreset: StemPreset
        get() {
            if (!enabled) return StemPreset.ORIGINAL
            return when {
                isClose(vocalGain, 0f) && isClose(accompanimentGain, 1f) -> StemPreset.ACCOMPANIMENT
                isClose(vocalGain, 1f) && isClose(accompanimentGain, 0f) -> StemPreset.VOCALS_ONLY
                isClose(vocalGain, 0.22f) && isClose(accompanimentGain, 1f) -> StemPreset.KARAOKE_GUIDE
                isClose(vocalGain, 1f) && isClose(accompanimentGain, 1f) -> StemPreset.ORIGINAL
                else -> StemPreset.CUSTOM
            }
        }

    /**
     * Single-axis balance in `[-1f, +1f]`:
     * - `-1f`: pure vocals (`vocalGain = 1f, accompanimentGain = 0f`)
     * -  `0f`: original balanced mix (`vocalGain = 1f, accompanimentGain = 1f`)
     * - `+1f`: pure accompaniment (`vocalGain = 0f, accompanimentGain = 1f`)
     */
    val balance: Float
        get() = (accompanimentGain - vocalGain).coerceIn(-1f, 1f)

    val badgeLabel: String
        get() {
            if (!enabled) return "分轨"
            val b = balance
            return when {
                b <= -0.95f -> "纯人声"
                b < -0.04f -> "人声"
                b >= 0.95f -> "纯伴奏"
                b > 0.04f -> "伴奏"
                else -> "原声"
            }
        }

    @Composable
    fun localizedBadgeLabel(): String {
        if (!enabled) return stringResource(R.string.stem_short)
        val b = balance
        return when {
            b <= -0.95f -> stringResource(R.string.stem_pure_vocals)
            b < -0.04f -> stringResource(R.string.stem_vocals)
            b >= 0.95f -> stringResource(R.string.stem_pure_accompaniment)
            b > 0.04f -> stringResource(R.string.stem_accompaniment)
            else -> stringResource(R.string.stem_original)
        }
    }

    fun mixSample(vocal: Float, accompaniment: Float): Float {
        return (vocal * vocalGain + accompaniment * accompanimentGain).coerceIn(-1f, 1f)
    }

    companion object {
        fun fromBalance(balance: Float, enabled: Boolean = true): StemSeparationConfig {
            val b = balance.coerceIn(-1f, 1f)
            return if (b < 0f) {
                StemSeparationConfig(
                    enabled = enabled,
                    vocalGain = 1f,
                    accompanimentGain = (1f + b).coerceIn(0f, 1f)
                )
            } else {
                StemSeparationConfig(
                    enabled = enabled,
                    vocalGain = (1f - b).coerceIn(0f, 1f),
                    accompanimentGain = 1f
                )
            }
        }

        fun fromPreset(preset: StemPreset): StemSeparationConfig = when (preset) {
            StemPreset.ORIGINAL -> StemSeparationConfig(
                enabled = false,
                vocalGain = 1f,
                accompanimentGain = 1f
            )
            StemPreset.ACCOMPANIMENT -> StemSeparationConfig(
                enabled = true,
                vocalGain = 0f,
                accompanimentGain = 1f
            )
            StemPreset.VOCALS_ONLY -> StemSeparationConfig(
                enabled = true,
                vocalGain = 1f,
                accompanimentGain = 0f
            )
            StemPreset.KARAOKE_GUIDE -> StemSeparationConfig(
                enabled = true,
                vocalGain = 0.22f,
                accompanimentGain = 1f
            )
            StemPreset.CUSTOM -> StemSeparationConfig(
                enabled = true,
                vocalGain = 0.5f,
                accompanimentGain = 1f
            )
        }

        private fun isClose(a: Float, b: Float): Boolean = abs(a - b) < 0.025f
    }
}

@Immutable
data class StemEngineStatus(
    val isActive: Boolean = false,
    val isStereoSource: Boolean = true,
    val sampleRateHz: Int = 44_100,
    val latencyMs: Int = 46,
    val engineLabel: String = AppStrings.get(R.string.stem_engine_label, "Real-time Spectral DSP")
)
