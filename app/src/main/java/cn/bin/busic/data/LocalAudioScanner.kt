package cn.bin.busic.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import cn.bin.busic.R
import cn.bin.busic.model.AudioTrack
import cn.bin.busic.model.TrackSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

class LocalAudioScanner(private val context: Context) {

    @Suppress("DEPRECATION") // DATA preserves the IDs of tracks saved before the MediaStore migration.
    suspend fun scanAll(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.VOLUME_NAME,
            MediaStore.Audio.Media.DISPLAY_NAME,
            MediaStore.Audio.Media.RELATIVE_PATH,
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.BITRATE,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.SIZE
        )
        val unknownArtist = context.getString(R.string.unknown_artist)
        val unknownAlbum = context.getString(R.string.unknown_album)
        val storageName = context.getString(R.string.local_storage_name)
        val cursor = context.contentResolver.query(
            collection,
            projection,
            "${MediaStore.Audio.Media.IS_PENDING} = 0 AND ${MediaStore.Audio.Media.IS_TRASHED} = 0",
            null,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC, ${MediaStore.Audio.Media._ID} DESC"
        ) ?: throw IOException("MediaStore audio query returned no cursor")
        cursor.use {
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
            val volumeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.VOLUME_NAME)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DISPLAY_NAME)
            val relativeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.RELATIVE_PATH)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATA)
            val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
            val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
            val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
            val albumIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)
            val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
            val bitrateCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.BITRATE)
            val addedCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DATE_ADDED)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.SIZE)
            buildList {
                while (cursor.moveToNext()) {
                    ensureActive()
                    val duration = cursor.getLong(durationCol).coerceAtLeast(0L)
                    if (duration in 1L..2999L || (!cursor.isNull(sizeCol) && cursor.getLong(sizeCol) <= 4096L)) continue
                    val name = cursor.getString(nameCol).orEmpty()
                    val ext = name.substringAfterLast('.', "").lowercase(Locale.ROOT)
                    val volume = cursor.getString(volumeCol) ?: continue
                    val trackUri = ContentUris.withAppendedId(
                        MediaStore.Audio.Media.getContentUri(volume), cursor.getLong(idCol)
                    ).toString()
                    val relativeFolder = cursor.getString(relativeCol).orEmpty().trim('/')
                    val folderPath = if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) {
                        relativeFolder
                    } else {
                        listOf(volume, relativeFolder).filter(String::isNotEmpty).joinToString("/")
                    }
                    val folderName = relativeFolder.substringAfterLast('/').ifBlank {
                        if (volume == MediaStore.VOLUME_EXTERNAL_PRIMARY) storageName else volume
                    }
                    val albumId = cursor.getLong(albumIdCol)
                    val artUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(Uri.parse("content://media/$volume/audio/albumart"), albumId)
                            .toString()
                    } else {
                        null
                    }
                    val format = detectFormat(ext, cursor.getInt(bitrateCol))
                    val identity = cursor.getString(pathCol)?.takeIf(String::isNotBlank) ?: trackUri
                    add(
                        AudioTrack(
                            id = "local_${stableHash(identity)}",
                            title = mediaText(cursor.getString(titleCol), name.substringBeforeLast('.')),
                            artist = mediaText(cursor.getString(artistCol), unknownArtist),
                            album = mediaText(cursor.getString(albumCol), unknownAlbum),
                            uri = trackUri,
                            albumArtUri = artUri,
                            durationMs = duration,
                            folderName = folderName,
                            folderPath = folderPath,
                            formatBadge = format.badge,
                            isLossless = format.isLossless,
                            isHiRes = format.isHiRes,
                            source = TrackSource.LOCAL,
                            dateAddedSec = cursor.getLong(addedCol)
                        )
                    )
                }
            }
        }
    }

    private fun mediaText(value: String?, fallback: String): String =
        value?.trim()?.takeUnless { it.isEmpty() || it.equals(MediaStore.UNKNOWN_STRING, ignoreCase = true) }
            ?: fallback

    private data class FormatInfo(
        val badge: String,
        val isLossless: Boolean,
        val isHiRes: Boolean
    )

    private fun detectFormat(ext: String, bitrate: Int): FormatInfo {
        return when (ext) {
            "dsf", "dff" -> FormatInfo("DSD", isLossless = true, isHiRes = true)
            "flac" -> FormatInfo("FLAC", isLossless = true, isHiRes = bitrate >= 1_200_000 || bitrate == 0)
            "wav" -> FormatInfo("WAV", isLossless = true, isHiRes = bitrate >= 1_411_000 || bitrate == 0)
            "alac", "ape", "wv", "aif", "aiff" -> FormatInfo(ext.uppercase(), isLossless = true, isHiRes = true)
            "opus" -> FormatInfo("OPUS", isLossless = false, isHiRes = false)
            "ogg" -> FormatInfo("OGG", isLossless = false, isHiRes = false)
            "m4a", "aac" -> FormatInfo("AAC", isLossless = false, isHiRes = false)
            "mp3" -> FormatInfo(if (bitrate >= 300_000) "MP3 HQ" else "MP3", isLossless = false, isHiRes = false)
            else -> FormatInfo(ext.uppercase().ifEmpty { context.getString(R.string.common_audio) }, isLossless = false, isHiRes = false)
        }
    }

    private fun stableHash(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray())
        return digest.take(8).joinToString("") { "%02x".format(it) }
    }
}

@Suppress("DEPRECATION")
internal fun localAudioFile(context: Context, uri: Uri): File? = when {
    uri.scheme == "file" -> uri.path?.let(::File)
    uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY -> runCatching {
        context.contentResolver.query(uri, arrayOf(MediaStore.Audio.Media.DATA), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0)?.takeIf(String::isNotBlank)?.let(::File) else null
            }
    }.getOrNull()
    else -> null
}

@OptIn(ExperimentalCoroutinesApi::class)
object AlbumArtCache {
    // 14 MB memory cap (~56 thumbnails at 256px or ~14 large covers at 512px)
    private val cache = object : LruCache<String, ImageBitmap>(14 * 1024) {
        override fun sizeOf(key: String, value: ImageBitmap): Int {
            val bytes = value.width.toLong() * value.height.toLong() * 4L
            return (bytes / 1024L).toInt().coerceAtLeast(1)
        }
    }
    private val decodeDispatcher = Dispatchers.IO.limitedParallelism(3)
    private val cacheScope = CoroutineScope(SupervisorJob() + decodeDispatcher)
    private val inFlight = ConcurrentHashMap<String, Deferred<ImageBitmap?>>()
    private val missingLocalKeys = HashSet<String>()
    private val folderCoverNames = listOf(
        "cover.jpg", "cover.png", "folder.jpg", "folder.png", "front.jpg", "front.png", "album.jpg"
    )

    private fun normalizeBucket(maxSizePx: Int): Int = when {
        maxSizePx <= 200 -> 192
        maxSizePx <= 300 -> 256
        else -> 512
    }

    private fun buildCacheKey(trackUri: String?, albumArtUri: String?, maxSizePx: Int): String? {
        val bucket = normalizeBucket(maxSizePx)
        if (!albumArtUri.isNullOrBlank() &&
            (albumArtUri.startsWith("http://") || albumArtUri.startsWith("https://"))
        ) {
            return "$albumArtUri#$bucket"
        }
        val t = trackUri.orEmpty()
        val a = albumArtUri.orEmpty()
        if (t.isBlank() && a.isBlank()) return null
        return "$t|$a#$bucket"
    }

    fun getCached(trackUri: String?, albumArtUri: String?, maxSizePx: Int = 256): ImageBitmap? {
        val key = buildCacheKey(trackUri, albumArtUri, maxSizePx) ?: return null
        cache.get(key)?.let { return it }
        // Reuse higher-res cached image if already in memory (e.g. 512px covers satisfy 192px/256px slots)
        if (normalizeBucket(maxSizePx) < 512) {
            buildCacheKey(trackUri, albumArtUri, 512)?.let { hiKey ->
                cache.get(hiKey)?.let { return it }
            }
        }
        return null
    }

    suspend fun load(
        context: Context,
        trackUri: String,
        albumArtUri: String?,
        maxSizePx: Int = 256
    ): ImageBitmap? {
        getCached(trackUri, albumArtUri, maxSizePx)?.let { return it }
        val bucket = normalizeBucket(maxSizePx)
        val key = buildCacheKey(trackUri, albumArtUri, bucket) ?: return null

        val isRemoteArt = !albumArtUri.isNullOrBlank() &&
            (albumArtUri.startsWith("http://") || albumArtUri.startsWith("https://"))
        if (!isRemoteArt) {
            synchronized(missingLocalKeys) {
                if (key in missingLocalKeys) return null
            }
        }

        val appContext = context.applicationContext
        val deferred = inFlight.computeIfAbsent(key) {
            cacheScope.async {
                try {
                    val bitmap: Bitmap? = decodeArtBitmap(appContext, trackUri, albumArtUri, isRemoteArt, bucket)
                    if (bitmap != null) {
                        val imageBitmap = bitmap.asImageBitmap()
                        cache.put(key, imageBitmap)
                        imageBitmap
                    } else {
                        if (!isRemoteArt) {
                            synchronized(missingLocalKeys) { missingLocalKeys.add(key) }
                        }
                        null
                    }
                } finally {
                    inFlight.remove(key)
                }
            }
        }
        return deferred.await()
    }

    private fun decodeArtBitmap(
        context: Context,
        trackUri: String,
        albumArtUri: String?,
        isRemoteArt: Boolean,
        maxSizePx: Int
    ): Bitmap? {
        val uri = Uri.parse(trackUri)
        if (uri.scheme == "file" || (uri.scheme == "content" && uri.authority == MediaStore.AUTHORITY)) {
            val embedded = runCatching {
                MediaMetadataRetriever().use { retriever ->
                    retriever.setDataSource(context, uri)
                    retriever.embeddedPicture?.let { decodeSampledBitmap(it, maxSizePx) }
                }
            }.getOrNull()
            if (embedded != null) return embedded

            val fromFolder = runCatching {
                val parent = localAudioFile(context, uri)?.parentFile
                parent?.let { dir ->
                    folderCoverNames.firstNotNullOfOrNull { name ->
                        File(dir, name).takeIf { it.isFile }?.let { decodeSampledFile(it, maxSizePx) }
                    }
                }
            }.getOrNull()
            if (fromFolder != null) return fromFolder
        }

        return if (isRemoteArt && albumArtUri != null) {
            loadRemoteBitmap(context, albumArtUri, maxSizePx)
        } else if (!albumArtUri.isNullOrBlank()) {
            runCatching {
                context.contentResolver.openInputStream(Uri.parse(albumArtUri))?.use { stream ->
                    decodeSampledBitmap(stream.readBytes(), maxSizePx)
                }
            }.getOrNull()
        } else {
            null
        }
    }

    private fun loadRemoteBitmap(context: Context, imageUrl: String, maxSizePx: Int): Bitmap? {
        val cacheDir = File(context.cacheDir, "art_cache").apply { if (!exists()) mkdirs() }
        val hash = MessageDigest.getInstance("SHA-256")
            .digest(imageUrl.toByteArray())
            .take(12)
            .joinToString("") { "%02x".format(it) }
        val diskFile = File(cacheDir, "$hash.img")

        if (diskFile.exists() && diskFile.length() > 64L) {
            runCatching { decodeSampledFile(diskFile, maxSizePx) }.getOrNull()?.let { return it }
            diskFile.delete()
        }

        return runCatching {
            val conn = (URL(imageUrl).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 6_000
                readTimeout = 8_000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "Mozilla/5.0 (Windows NT 10.0; WOW64) AppleWebKit/537.36")
            }
            try {
                if (conn.responseCode !in 200..299) return@runCatching null
                val bytes = conn.inputStream.use { it.readBytes() }
                if (bytes.size < 64) return@runCatching null
                val decoded = decodeSampledBitmap(bytes, maxSizePx) ?: return@runCatching null
                runCatching {
                    val tmpFile = File(cacheDir, "$hash.${Thread.currentThread().id}.tmp")
                    tmpFile.writeBytes(bytes)
                    if (!tmpFile.renameTo(diskFile)) {
                        tmpFile.delete()
                    }
                }
                decoded
            } finally {
                conn.disconnect()
            }
        }.getOrNull()
    }

    private fun decodeSampledBitmap(bytes: ByteArray, maxSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxSize)
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
    }

    private fun decodeSampledFile(file: File, maxSize: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxSize)
        }
        return BitmapFactory.decodeFile(file.absolutePath, opts)
    }

    private fun computeInSampleSize(width: Int, height: Int, maxSize: Int): Int {
        var sample = 1
        while (width / (sample * 2) >= maxSize && height / (sample * 2) >= maxSize) {
            sample *= 2
        }
        return sample
    }
}
