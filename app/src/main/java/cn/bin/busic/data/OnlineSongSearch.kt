package cn.bin.busic.data

import cn.bin.busic.data.netease.NeteaseClient
import cn.bin.busic.data.qqmusic.QqMusicCatalog
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.TrackSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

internal data class OnlineSongSearchResult(val tracks: List<AudioTrack>, val unavailable: List<TrackSource>)

internal suspend fun searchOnlineSongs(query: String, limit: Int): OnlineSongSearchResult = coroutineScope {
    val netease = async { providerResults { NeteaseClient.searchSongs(query, limit = limit) } }
    val qq = async { providerResults { QqMusicCatalog.searchSongs(query, limit) } }
    val ncmSongs = netease.await()
    val qqSongs = qq.await()
    val unavailable = buildList {
        if (ncmSongs == null) add(TrackSource.NETEASE)
        if (qqSongs == null) add(TrackSource.QQ_MUSIC)
    }
    val first = ncmSongs.orEmpty().distinctBy { it.id }
    val second = qqSongs.orEmpty()
    val tracks = buildList(first.size + second.size) {
        for (i in 0 until maxOf(first.size, second.size)) {
            first.getOrNull(i)?.let(::add)
            second.getOrNull(i)?.let(::add)
        }
    }
    OnlineSongSearchResult(tracks, unavailable)
}

private suspend fun providerResults(search: suspend () -> List<AudioTrack>): List<AudioTrack>? = try {
    search()
} catch (e: CancellationException) {
    throw e
} catch (_: Exception) {
    null
}
