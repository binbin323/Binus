package cn.bin.busic.model

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import cn.bin.busic.R
import cn.bin.busic.i18n.AppStrings
import cn.bin.busic.i18n.localizedAlbum
import cn.bin.busic.i18n.localizedArtist
import kotlin.math.abs

enum class TrackSource(val shortLabel: String, @StringRes val shortLabelRes: Int) {
    LOCAL("本地", R.string.common_local),
    ONLINE("在线", R.string.common_online),
    NETEASE("网易云", R.string.common_netease),
    QQ_MUSIC("QQ 音乐", R.string.qq_music_title);

    val onlineBadge: String?
        get() = when (this) {
            NETEASE -> "NCM"
            QQ_MUSIC -> "QQ"
            else -> null
        }
}

enum class NeteaseQuality(
    val label: String,
    val apiLevel: String,
    @StringRes val labelRes: Int
) {
    STANDARD("标准 (128k)", "standard", R.string.quality_standard),
    EXHIGH("极高 (320k)", "exhigh", R.string.quality_exhigh),
    LOSSLESS("无损 SQ", "lossless", R.string.quality_lossless),
    HIRES("Hi-Res", "hires", R.string.quality_hires)
}

@Immutable
data class NeteaseAccount(
    val userId: Long,
    val nickname: String,
    val avatarUrl: String? = null,
    val vipType: Int = 0
)

@Immutable
data class NeteasePlaylistMeta(
    val id: Long,
    val name: String,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val creatorName: String = "",
    val isLikedPlaylist: Boolean = false,
    val isCreatedByUser: Boolean = true
)

@Immutable
data class NeteaseAlbumMeta(
    val id: Long,
    val name: String,
    val artist: String,
    val coverUrl: String? = null,
    val trackCount: Int = 0,
    val badge: String = ""
) {
    @Composable
    fun localizedBadge(): String = when (badge) {
        "", "网易云", "NetEase" -> stringResource(R.string.common_netease)
        "收藏专辑", "Saved" -> stringResource(R.string.netease_album_badge_saved)
        "新碟", "New" -> stringResource(R.string.netease_album_badge_new)
        else -> badge
    }
}

enum class OnlineSourceKind(val label: String, @StringRes val labelRes: Int) {
    DIRECT_AUDIO("直链音频", R.string.online_kind_direct),
    PLAYLIST_M3U("M3U 歌单", R.string.online_kind_m3u),
    JSON_FEED("JSON 曲单", R.string.online_kind_json)
}

enum class PlayMode(val label: String, @StringRes val labelRes: Int) {
    ORDER("列表循环", R.string.play_mode_order),
    SHUFFLE("随机播放", R.string.play_mode_shuffle),
    SINGLE("单曲循环", R.string.play_mode_single)
}

enum class HomeFilterTab(val label: String, @StringRes val labelRes: Int) {
    ALL("全部", R.string.home_filter_all),
    LOCAL("本地无损", R.string.home_filter_local),
    ONLINE("在线曲库", R.string.home_filter_online),
    HI_RES("Hi-Res", R.string.home_filter_hires)
}

enum class LibrarySubTab(val label: String, @StringRes val labelRes: Int) {
    SONGS("歌曲", R.string.library_tab_songs),
    ALBUMS("专辑", R.string.library_tab_albums),
    FOLDERS("文件夹", R.string.library_tab_folders),
    NETEASE("网易云", R.string.library_tab_netease)
}

enum class TrackSortOrder(val label: String, @StringRes val labelRes: Int) {
    DEFAULT("默认", R.string.sort_default),
    TITLE("按标题", R.string.sort_title),
    ARTIST("按歌手", R.string.sort_artist),
    DURATION("按时长", R.string.sort_duration)
}

enum class BusicBottomTab(val label: String, @StringRes val labelRes: Int) {
    HOME("首页", R.string.tab_home),
    MINE("我的", R.string.tab_mine)
}

enum class SleepTimerOption(
    val label: String,
    val minutes: Int?,
    @StringRes val labelRes: Int
) {
    OFF("关闭", null, R.string.sleep_timer_off),
    MIN_15("15 分钟", 15, R.string.sleep_timer_15m),
    MIN_30("30 分钟", 30, R.string.sleep_timer_30m),
    MIN_45("45 分钟", 45, R.string.sleep_timer_45m),
    MIN_60("60 分钟", 60, R.string.sleep_timer_60m),
    AFTER_TRACK("播完当前曲目", -1, R.string.sleep_timer_after_track)
}

@Immutable
data class ArtworkPalette(
    val start: Color,
    val mid: Color,
    val end: Color,
    val accent: Color
)

@Immutable
data class AudioTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val uri: String,
    val albumArtUri: String? = null,
    val durationMs: Long = 0L,
    val folderName: String = "",
    val folderPath: String = "",
    val formatBadge: String = "Audio",
    val isLossless: Boolean = false,
    val isHiRes: Boolean = false,
    val source: TrackSource = TrackSource.LOCAL,
    val sourceId: String? = null,
    val neteaseSongId: Long? = null,
    val dateAddedSec: Long = 0L
) {
    val qqMusicSongId: Long?
        get() = if (source == TrackSource.QQ_MUSIC) sourceId?.toLongOrNull()?.takeIf { it > 0 } else null

    @Composable
    fun localizedFormatBadge(): String = when (formatBadge) {
        "音频", "Audio", "" -> stringResource(R.string.common_audio)
        "在线", "Online" -> stringResource(R.string.common_online)
        else -> formatBadge
    }

    @Composable
    fun localizedSubtitleText(): String = "${localizedArtist(artist)} · ${localizedAlbum(album)}"

    val durationText: String by lazy(LazyThreadSafetyMode.NONE) {
        formatDurationMs(durationMs)
    }

    val subtitleText: String by lazy(LazyThreadSafetyMode.NONE) {
        "$artist · $album"
    }

    val palette: ArtworkPalette by lazy(LazyThreadSafetyMode.NONE) {
        paletteForSeed("$album|$artist|$title")
    }
}

@Immutable
data class AlbumGroup(
    val id: String,
    val title: String,
    val artist: String,
    val tracks: List<AudioTrack>,
    val badge: String,
    val source: TrackSource,
    val isHiRes: Boolean,
    val albumArtUri: String?,
    val palette: ArtworkPalette
)

@Immutable
data class FolderGroup(
    val name: String,
    val path: String,
    val tracks: List<AudioTrack>
)

@Immutable
data class OnlineSourceConfig(
    val id: String,
    val name: String,
    val url: String,
    val kind: OnlineSourceKind = OnlineSourceKind.PLAYLIST_M3U,
    val trackCount: Int = 0,
    val lastSyncedEpochMs: Long = 0L,
    val lastError: String? = null
)

@Immutable
data class UserPlaylist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

@Immutable
data class PlaybackSettings(
    val pauseOnNoisy: Boolean = true,
    val handleAudioFocus: Boolean = true,
    val neteaseQuality: NeteaseQuality = NeteaseQuality.EXHIGH,
    val lyricsSettings: LyricsDisplaySettings = LyricsDisplaySettings()
)

@Immutable
data class SleepTimerState(
    val activeOption: SleepTimerOption = SleepTimerOption.OFF,
    val remainingSeconds: Int = 0,
    val stopAfterCurrentTrack: Boolean = false
) {
    val isActive: Boolean
        get() = stopAfterCurrentTrack || remainingSeconds > 0

    val badgeText: String
        get() = when {
            stopAfterCurrentTrack -> AppStrings.get(R.string.sleep_timer_badge_current, "End")
            remainingSeconds > 0 -> {
                val mins = remainingSeconds / 60
                val secs = remainingSeconds % 60
                "%02d:%02d".format(mins, secs)
            }
            else -> ""
        }

    @Composable
    fun localizedBadgeText(): String = when {
        stopAfterCurrentTrack -> stringResource(R.string.sleep_timer_badge_current)
        remainingSeconds > 0 -> {
            val mins = remainingSeconds / 60
            val secs = remainingSeconds % 60
            "%02d:%02d".format(mins, secs)
        }
        else -> ""
    }
}

fun formatDurationMs(durationMs: Long): String {
    if (durationMs <= 0L) return "00:00"
    val totalSec = durationMs / 1000L
    val hours = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hours > 0L) {
        "%d:%02d:%02d".format(hours, mins, secs)
    } else {
        "%02d:%02d".format(mins, secs)
    }
}

private val DefaultPalettes = listOf(
    ArtworkPalette(Color(0xFF2858D6), Color(0xFF5D5FEF), Color(0xFF1A1F3C), Color(0xFF8CD6FF)),
    ArtworkPalette(Color(0xFF0096C7), Color(0xFF3E7CB1), Color(0xFF15294B), Color(0xFFFF88B0)),
    ArtworkPalette(Color(0xFF0F9B8E), Color(0xFF266D8A), Color(0xFF102A43), Color(0xFFA8FFCE)),
    ArtworkPalette(Color(0xFFD96B43), Color(0xFFB5483A), Color(0xFF3E1C28), Color(0xFFFFE1A8)),
    ArtworkPalette(Color(0xFF5B6CE2), Color(0xFF7B4CC9), Color(0xFF21183D), Color(0xFF9BE7FF)),
    ArtworkPalette(Color(0xFF2D6A4F), Color(0xFF40916C), Color(0xFF1B4332), Color(0xFFD8F3DC)),
    ArtworkPalette(Color(0xFF8C4A32), Color(0xFFC97B4B), Color(0xFF2E1B16), Color(0xFFFFE5C2)),
    ArtworkPalette(Color(0xFF43536B), Color(0xFF2D3C54), Color(0xFF161E2B), Color(0xFF94C5F8))
)

fun paletteForSeed(seed: String): ArtworkPalette {
    val index = abs(seed.hashCode()) % DefaultPalettes.size
    return DefaultPalettes[index]
}
