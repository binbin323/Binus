package cn.bin.busic.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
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
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

class LocalAudioScanner(private val context: Context) {

    companion object {
        val SCAN_ROOT_DISPLAY = "/sdcard"

        private val AUDIO_EXTENSIONS = setOf(
            "flac", "dsf", "dff", "wav", "ape", "wv", "alac", "aif", "aiff",
            "mp3", "m4a", "aac", "ogg", "opus", "wma", "mka"
        )

        private val SKIPPED_DIR_NAMES = setOf(
            ".thumbnails", ".trash", ".trashed", "lost.dir"
        )
    }

    private data class IndexedMeta(
        val title: String,
        val artist: String,
        val album: String,
        val durationMs: Long,
        val bitrate: Int,
        val albumArtUri: String?,
        val dateAddedSec: Long
    )

    suspend fun scanAll(): List<AudioTrack> = withContext(Dispatchers.IO) {
        val rootDir = resolveSdcardRoot() ?: return@withContext emptyList()
        val rootCanonical = runCatching { rootDir.canonicalPath }.getOrDefault(rootDir.absolutePath)
        val indexedMap = loadMediaStoreIndex()

        val audioFiles = mutableListOf<File>()
        collectAudioFiles(
            dir = rootDir,
            rootCanonical = rootCanonical,
            out = audioFiles
        )

        val tracks = ArrayList<AudioTrack>(audioFiles.size)
        for (file in audioFiles) {
            val canonicalPath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)
            val ext = file.extension.lowercase()
            val cached = indexedMap[canonicalPath] ?: indexedMap[file.absolutePath]

            val title: String
            val artist: String
            val album: String
            val durationMs: Long
            val bitrate: Int
            val albumArtUri: String?
            val dateAddedSec: Long

            if (cached != null) {
                title = cached.title.ifBlank { file.nameWithoutExtension }
                artist = cached.artist
                album = cached.album
                durationMs = cached.durationMs
                bitrate = cached.bitrate
                albumArtUri = cached.albumArtUri
                dateAddedSec = cached.dateAddedSec
            } else {
                val extracted = extractFileMetadata(file)
                title = extracted.title
                artist = extracted.artist
                album = extracted.album
                durationMs = extracted.durationMs
                bitrate = extracted.bitrate
                albumArtUri = null
                dateAddedSec = file.lastModified() / 1000L
            }

            if (durationMs in 1L..2999L) continue

            val relativeDir = computeRelativeSdcardFolder(file.parentFile, rootCanonical)
            val folderName = relativeDir.substringAfterLast('/').ifEmpty { "sdcard" }
            val formatInfo = detectFormat(ext, bitrate)

            tracks += AudioTrack(
                id = "local_${stableHash(canonicalPath)}",
                title = title,
                artist = artist,
                album = album,
                uri = Uri.fromFile(file).toString(),
                albumArtUri = albumArtUri,
                durationMs = durationMs,
                folderName = folderName,
                folderPath = relativeDir,
                formatBadge = formatInfo.badge,
                isLossless = formatInfo.isLossless,
                isHiRes = formatInfo.isHiRes,
                source = TrackSource.LOCAL,
                dateAddedSec = dateAddedSec
            )
        }

        tracks.sortByDescending { it.dateAddedSec }
        tracks
    }

    private fun resolveSdcardRoot(): File? {
        val primary = Environment.getExternalStorageDirectory()
        if (primary != null && primary.exists() && primary.isDirectory) return primary
        val fallback = File("/sdcard")
        return fallback.takeIf { it.exists() && it.isDirectory }
    }

    private fun collectAudioFiles(
        dir: File,
        rootCanonical: String,
        out: MutableList<File>
    ) {
        val children = dir.listFiles() ?: return
        for (child in children) {
            if (child.isDirectory) {
                val nameLower = child.name.lowercase()
                if (nameLower in SKIPPED_DIR_NAMES) continue
                val childCanonical = runCatching { child.canonicalPath }.getOrDefault(child.absolutePath)
                val rel = childCanonical.removePrefix(rootCanonical).trimStart('/')
                if (rel.equals("Android/data", ignoreCase = true) ||
                    rel.equals("Android/obb", ignoreCase = true)
                ) {
                    continue
                }
                collectAudioFiles(child, rootCanonical, out)
            } else if (child.isFile && child.length() > 4096L) {
                val ext = child.extension.lowercase()
                if (ext in AUDIO_EXTENSIONS) {
                    out += child
                }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun loadMediaStoreIndex(): Map<String, IndexedMeta> {
        val map = HashMap<String, IndexedMeta>()
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Audio.Media.DATA,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.ALBUM_ID,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.BITRATE,
            MediaStore.Audio.Media.DATE_ADDED
        )

        runCatching {
            context.contentResolver.query(
                collection,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                val dataCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATA)
                if (dataCol < 0) return@use
                val titleCol = cursor.getColumnIndex(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndex(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM)
                val albumIdCol = cursor.getColumnIndex(MediaStore.Audio.Media.ALBUM_ID)
                val durationCol = cursor.getColumnIndex(MediaStore.Audio.Media.DURATION)
                val bitrateCol = cursor.getColumnIndex(MediaStore.Audio.Media.BITRATE)
                val dateAddedCol = cursor.getColumnIndex(MediaStore.Audio.Media.DATE_ADDED)

                while (cursor.moveToNext()) {
                    val path = cursor.getString(dataCol)?.takeIf { it.isNotBlank() } ?: continue
                    val rawTitle = if (titleCol >= 0) cursor.getString(titleCol).orEmpty().trim() else ""
                    val rawArtist = if (artistCol >= 0) cursor.getString(artistCol).orEmpty().trim() else ""
                    val rawAlbum = if (albumCol >= 0) cursor.getString(albumCol).orEmpty().trim() else ""
                    val albumId = if (albumIdCol >= 0) cursor.getLong(albumIdCol) else 0L
                    val albumArtUri = if (albumId > 0L) {
                        ContentUris.withAppendedId(
                            Uri.parse("content://media/external/audio/albumart"),
                            albumId
                        ).toString()
                    } else {
                        null
                    }
                    val unknownArtist = context.getString(R.string.unknown_artist)
                    val unknownAlbum = context.getString(R.string.unknown_album)
                    val meta = IndexedMeta(
                        title = rawTitle,
                        artist = if (rawArtist.isEmpty() || rawArtist == "<unknown>") unknownArtist else rawArtist,
                        album = if (rawAlbum.isEmpty() || rawAlbum == "<unknown>") unknownAlbum else rawAlbum,
                        durationMs = if (durationCol >= 0) cursor.getLong(durationCol) else 0L,
                        bitrate = if (bitrateCol >= 0) cursor.getInt(bitrateCol) else 0,
                        albumArtUri = albumArtUri,
                        dateAddedSec = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                    )
                    map[path] = meta
                    runCatching { File(path).canonicalPath }.getOrNull()?.let { map[it] = meta }
                }
            }
        }
        return map
    }

    private fun extractFileMetadata(file: File): IndexedMeta {
        val unknownArtist = context.getString(R.string.unknown_artist)
        val unknownAlbum = context.getString(R.string.unknown_album)
        val fallbackTitle = file.nameWithoutExtension.ifBlank { file.name }
        val fallbackAlbum = file.parentFile?.name?.ifBlank { unknownAlbum } ?: unknownAlbum
        return runCatching {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(file.absolutePath)
                val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                    ?.trim()?.ifEmpty { null } ?: fallbackTitle
                val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                    ?.trim()?.ifEmpty { null } ?: unknownArtist
                val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                    ?.trim()?.ifEmpty { null } ?: fallbackAlbum
                val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                    ?.toIntOrNull() ?: 0
                IndexedMeta(
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    bitrate = bitrate,
                    albumArtUri = null,
                    dateAddedSec = file.lastModified() / 1000L
                )
            } finally {
                retriever.release()
            }
        }.getOrElse {
            IndexedMeta(
                title = fallbackTitle,
                artist = unknownArtist,
                album = fallbackAlbum,
                durationMs = 0L,
                bitrate = 0,
                albumArtUri = null,
                dateAddedSec = file.lastModified() / 1000L
            )
        }
    }

    private fun computeRelativeSdcardFolder(parent: File?, rootCanonical: String): String {
        if (parent == null) return SCAN_ROOT_DISPLAY
        val parentCanonical = runCatching { parent.canonicalPath }.getOrDefault(parent.absolutePath)
        val rel = parentCanonical.removePrefix(rootCanonical).trim('/')
        return if (rel.isEmpty()) SCAN_ROOT_DISPLAY else "$SCAN_ROOT_DISPLAY/$rel"
    }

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
        if (trackUri.startsWith("file://")) {
            val path = Uri.parse(trackUri).path.orEmpty()
            val file = File(path)
            if (file.exists()) {
                val embedded = runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(file.absolutePath)
                        retriever.embeddedPicture?.let { bytes ->
                            decodeSampledBitmap(bytes, maxSizePx)
                        }
                    } finally {
                        retriever.release()
                    }
                }.getOrNull()
                if (embedded != null) return embedded

                val folderCover = file.parentFile?.let { parent ->
                    folderCoverNames.firstNotNullOfOrNull { name ->
                        val candidate = File(parent, name)
                        if (candidate.exists() && candidate.isFile) candidate else null
                    }
                }
                if (folderCover != null) {
                    val fromFolder = runCatching {
                        decodeSampledFile(folderCover, maxSizePx)
                    }.getOrNull()
                    if (fromFolder != null) return fromFolder
                }
            }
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
