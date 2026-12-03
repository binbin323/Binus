package cn.bin.busic.i18n

import android.app.LocaleManager
import android.content.Context
import android.os.LocaleList
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import cn.bin.busic.R

/**
 * Lightweight runtime string resolver for non-Composable layers (ViewModel, Data, Service).
 * Automatically follows the active Android per-app / system locale (English default fallback),
 * while gracefully returning English fallbacks in pure-JVM unit tests without an Android Context.
 */
object AppStrings {
    @Volatile
    private var appContext: Context? = null

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    fun get(@StringRes resId: Int, fallback: String): String {
        val ctx = appContext ?: return fallback
        return runCatching { ctx.getString(resId) }.getOrDefault(fallback)
    }

    fun get(@StringRes resId: Int, vararg formatArgs: Any, fallback: String): String {
        val ctx = appContext ?: return fallback
        return runCatching { ctx.getString(resId, *formatArgs) }.getOrDefault(fallback)
    }
}

enum class AppLanguageOption(@StringRes val labelRes: Int, val languageTag: String?) {
    SYSTEM(R.string.language_system, null),
    ENGLISH(R.string.language_english, "en"),
    CHINESE(R.string.language_chinese, "zh-CN")
}

object BusicLocaleManager {

    fun currentSelection(context: Context): AppLanguageOption {
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return AppLanguageOption.SYSTEM
        val locales = localeManager.applicationLocales
        if (locales.isEmpty) return AppLanguageOption.SYSTEM
        val lang = locales[0]?.language?.lowercase().orEmpty()
        return when {
            lang == "zh" -> AppLanguageOption.CHINESE
            lang == "en" -> AppLanguageOption.ENGLISH
            else -> AppLanguageOption.SYSTEM
        }
    }

    fun applySelection(context: Context, option: AppLanguageOption) {
        val localeManager = context.getSystemService(LocaleManager::class.java) ?: return
        val target = if (option.languageTag == null) {
            LocaleList.getEmptyLocaleList()
        } else {
            LocaleList.forLanguageTags(option.languageTag)
        }
        localeManager.applicationLocales = target
    }
}

fun isUnknownArtistName(artist: String): Boolean {
    val trimmed = artist.trim()
    return trimmed.isEmpty() ||
        trimmed.equals("<unknown>", ignoreCase = true) ||
        trimmed == "未知歌手" ||
        trimmed.equals("Unknown Artist", ignoreCase = true)
}

fun isUnknownAlbumName(album: String): Boolean {
    val trimmed = album.trim()
    return trimmed.isEmpty() ||
        trimmed.equals("<unknown>", ignoreCase = true) ||
        trimmed == "未知专辑" ||
        trimmed.equals("Unknown Album", ignoreCase = true)
}

@Composable
fun localizedArtist(artist: String): String {
    return if (isUnknownArtistName(artist)) {
        stringResource(R.string.unknown_artist)
    } else {
        artist
    }
}

@Composable
fun localizedAlbum(album: String): String {
    return if (isUnknownAlbumName(album)) {
        stringResource(R.string.unknown_album)
    } else {
        album
    }
}

@Composable
fun formatTrackCountLabel(count: Int): String {
    return if (count == 1) {
        stringResource(R.string.track_count_one)
    } else {
        stringResource(R.string.track_count, count)
    }
}
