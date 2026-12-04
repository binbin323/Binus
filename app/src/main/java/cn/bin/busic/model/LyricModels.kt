package cn.bin.busic.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.res.stringResource
import cn.bin.busic.R
import cn.bin.busic.i18n.AppStrings

enum class LyricSourceType(val label: String, @StringRes val labelRes: Int) {
    NETEASE_YRC("网易云", R.string.lyric_source_netease),
    NETEASE_LRC("网易云", R.string.lyric_source_netease),
    LOCAL_SIDECAR("本地 LRC", R.string.common_local),
    LOCAL_EMBEDDED("音频内嵌", R.string.lyric_source_embedded),
    NETEASE_MATCHED("在线匹配", R.string.lyric_source_matched),
    QQ_MUSIC("QQ 音乐", R.string.qq_music_title)
}

data class LyricBinding(val source: TrackSource, val songId: Long)

fun AudioTrack.toLyricBinding(): LyricBinding? = when (source) {
    TrackSource.NETEASE -> neteaseSongId?.let { LyricBinding(source, it) }
    TrackSource.QQ_MUSIC -> qqMusicSongId?.let { LyricBinding(source, it) }
    else -> null
}

enum class LyricBackgroundStyle(val label: String, @StringRes val labelRes: Int) {
    AMBIENT("封面流光", R.string.lyric_bg_ambient),
    SURFACE("Miuix 纯净", R.string.lyric_bg_surface)
}

enum class LyricAlignment(val label: String, @StringRes val labelRes: Int) {
    LEFT("左对齐", R.string.lyric_align_left),
    CENTER("居中", R.string.lyric_align_center)
}

enum class LyricFontSize(
    val label: String,
    val mainSp: Int,
    val subSp: Int,
    @StringRes val labelRes: Int
) {
    COMPACT("紧凑", 20, 13, R.string.lyric_size_compact),
    STANDARD("标准", 24, 15, R.string.lyric_size_standard),
    LARGE("大号", 28, 16, R.string.lyric_size_large)
}

enum class LyricSecondaryMode(
    val shortLabel: String,
    val label: String,
    @StringRes val shortLabelRes: Int,
    @StringRes val labelRes: Int
) {
    NONE("原", "仅原文", R.string.lyric_sec_none_short, R.string.lyric_sec_none_label),
    TRANSLATION("译", "双语", R.string.lyric_sec_trans_short, R.string.lyric_sec_trans_label),
    ROMAJI("音", "罗马音", R.string.lyric_sec_roma_short, R.string.lyric_sec_roma_label),
    BOTH("全", "译+音", R.string.lyric_sec_both_short, R.string.lyric_sec_both_label)
}

enum class LyricBottomControlStyle(val label: String, @StringRes val labelRes: Int) {
    FULL("完整播控", R.string.lyric_bottom_full),
    COMPACT("极简紧凑", R.string.lyric_bottom_compact)
}

@Immutable
data class LyricsDisplaySettings(
    val backgroundStyle: LyricBackgroundStyle = LyricBackgroundStyle.AMBIENT,
    val alignment: LyricAlignment = LyricAlignment.LEFT,
    val fontSize: LyricFontSize = LyricFontSize.STANDARD,
    val secondaryMode: LyricSecondaryMode = LyricSecondaryMode.TRANSLATION,
    val bottomControlStyle: LyricBottomControlStyle = LyricBottomControlStyle.FULL,
    val enableWordKaraoke: Boolean = true,
    val enableDepthBlur: Boolean = true,
    val showCoverPreviewLyric: Boolean = true
)

@Immutable
data class LyricWord(
    val startMs: Long,
    val durationMs: Long,
    val text: String
)

@Immutable
data class LyricLine(
    val startMs: Long,
    val endMs: Long,
    val text: String,
    val translation: String? = null,
    val romaji: String? = null,
    val words: List<LyricWord> = emptyList(),
    val isDuet: Boolean = false,
    val isBackground: Boolean = false,
    val backgroundLine: LyricLine? = null
)

@Immutable
data class ParsedLyrics(
    val trackId: String,
    val sourceType: LyricSourceType,
    val lines: List<LyricLine> = emptyList(),
    val isSynced: Boolean = true,
    val isPureMusic: Boolean = false,
    val hasWordTiming: Boolean = false,
    val hasTranslation: Boolean = false,
    val hasRomaji: Boolean = false,
    val credits: List<String> = emptyList(),
    val matchedSongId: Long? = null,
    val formatLabel: String? = null
) {
    val displaySourceBadge: String
        get() = when (sourceType) {
            LyricSourceType.NETEASE_YRC,
            LyricSourceType.NETEASE_LRC -> "网易云"
            LyricSourceType.NETEASE_MATCHED -> "在线匹配"
            LyricSourceType.QQ_MUSIC -> "QQ 音乐"
            LyricSourceType.LOCAL_SIDECAR -> {
                val fmt = formatLabel?.takeIf { it.isNotBlank() } ?: "LRC"
                "本地 $fmt"
            }
            LyricSourceType.LOCAL_EMBEDDED -> {
                val fmt = formatLabel?.takeIf { it.isNotBlank() && it != "LRC" }
                if (fmt != null) "内嵌 $fmt" else "音频内嵌"
            }
        }

    @Composable
    fun localizedSourceBadge(): String = when (sourceType) {
        LyricSourceType.NETEASE_YRC,
        LyricSourceType.NETEASE_LRC -> stringResource(R.string.lyric_source_netease)
        LyricSourceType.NETEASE_MATCHED -> stringResource(R.string.lyric_source_matched)
        LyricSourceType.QQ_MUSIC -> stringResource(R.string.qq_music_title)
        LyricSourceType.LOCAL_SIDECAR -> {
            val fmt = formatLabel?.takeIf { it.isNotBlank() } ?: "LRC"
            stringResource(R.string.lyric_source_local_fmt, fmt)
        }
        LyricSourceType.LOCAL_EMBEDDED -> {
            val fmt = formatLabel?.takeIf { it.isNotBlank() && it != "LRC" }
            if (fmt != null) {
                stringResource(R.string.lyric_source_embedded_fmt, fmt)
            } else {
                stringResource(R.string.lyric_source_embedded)
            }
        }
    }

    fun toCopyableText(secondaryMode: LyricSecondaryMode): String {
        if (isPureMusic) {
            return AppStrings.get(R.string.lyric_pure_music_title, "Instrumental — enjoy the music")
        }
        return buildString {
            lines.forEachIndexed { idx, line ->
                if (idx > 0) append('\n')
                append(line.text)
                val showRoma = (secondaryMode == LyricSecondaryMode.ROMAJI || secondaryMode == LyricSecondaryMode.BOTH) &&
                    !line.romaji.isNullOrBlank()
                val showTrans = (secondaryMode == LyricSecondaryMode.TRANSLATION || secondaryMode == LyricSecondaryMode.BOTH) &&
                    !line.translation.isNullOrBlank()
                if (showRoma) {
                    append('\n')
                    append(line.romaji)
                }
                if (showTrans) {
                    append('\n')
                    append(line.translation)
                }
                val bg = line.backgroundLine
                if (bg != null && bg.text.isNotBlank()) {
                    append('\n')
                    append(bg.text)
                    val showBgRoma = (secondaryMode == LyricSecondaryMode.ROMAJI || secondaryMode == LyricSecondaryMode.BOTH) &&
                        !bg.romaji.isNullOrBlank()
                    val showBgTrans = (secondaryMode == LyricSecondaryMode.TRANSLATION || secondaryMode == LyricSecondaryMode.BOTH) &&
                        !bg.translation.isNullOrBlank()
                    if (showBgRoma) {
                        append('\n')
                        append(bg.romaji)
                    }
                    if (showBgTrans) {
                        append('\n')
                        append(bg.translation)
                    }
                }
            }
        }
    }
}

@Immutable
sealed interface LyricsLoadState {
    data object Idle : LyricsLoadState
    data class Loading(val trackId: String) : LyricsLoadState
    data class Ready(val lyrics: ParsedLyrics) : LyricsLoadState
    data class Empty(
        val trackId: String,
        val reason: String = AppStrings.get(R.string.error_lyrics_not_found, "No lyrics found for this track")
    ) : LyricsLoadState
    data class Error(val trackId: String, val message: String) : LyricsLoadState
}
