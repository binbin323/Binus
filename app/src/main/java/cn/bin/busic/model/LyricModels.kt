package cn.bin.busic.model

import androidx.compose.runtime.Immutable

enum class LyricSourceType(val label: String) {
    NETEASE_YRC("网易云"),
    NETEASE_LRC("网易云"),
    LOCAL_SIDECAR("本地 LRC"),
    LOCAL_EMBEDDED("音频内嵌"),
    NETEASE_MATCHED("在线匹配")
}

enum class LyricBackgroundStyle(val label: String) {
    AMBIENT("封面流光"),
    SURFACE("Miuix 纯净")
}

enum class LyricAlignment(val label: String) {
    LEFT("左对齐"),
    CENTER("居中")
}

enum class LyricFontSize(val label: String, val mainSp: Int, val subSp: Int) {
    COMPACT("紧凑", 20, 13),
    STANDARD("标准", 24, 15),
    LARGE("大号", 28, 16)
}

enum class LyricSecondaryMode(val shortLabel: String, val label: String) {
    NONE("原", "仅原文"),
    TRANSLATION("译", "双语"),
    ROMAJI("音", "罗马音"),
    BOTH("全", "译+音")
}

enum class LyricBottomControlStyle(val label: String) {
    FULL("完整播控"),
    COMPACT("极简紧凑")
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
            LyricSourceType.LOCAL_SIDECAR -> {
                val fmt = formatLabel?.takeIf { it.isNotBlank() } ?: "LRC"
                "本地 $fmt"
            }
            LyricSourceType.LOCAL_EMBEDDED -> {
                val fmt = formatLabel?.takeIf { it.isNotBlank() && it != "LRC" }
                if (fmt != null) "内嵌 $fmt" else "音频内嵌"
            }
        }

    fun toCopyableText(secondaryMode: LyricSecondaryMode): String {
        if (isPureMusic) return "纯音乐，请尽情欣赏"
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
    data class Empty(val trackId: String, val reason: String = "暂无匹配歌词") : LyricsLoadState
    data class Error(val trackId: String, val message: String) : LyricsLoadState
}
