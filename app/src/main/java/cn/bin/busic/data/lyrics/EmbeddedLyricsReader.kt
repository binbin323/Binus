package cn.bin.busic.data.lyrics

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.DataInputStream
import java.io.FileInputStream
import java.nio.charset.Charset

/**
 * Lightweight zero-dependency reader for embedded lyrics inside local audio files:
 * - FLAC Vorbis Comment (`LYRICS` / `UNSYNCEDLYRICS`)
 * - MP3 ID3v2.3 / ID3v2.4 (`USLT` frame)
 * - MP4 / M4A (`©lyr` atom inside `moov/udta/meta/ilst`)
 */
object EmbeddedLyricsReader {

    private const val MAX_LYRIC_BYTES = 512 * 1024

    fun readFromUri(resolver: ContentResolver, uri: Uri, extension: String?): String? = runCatching {
        val descriptor = resolver.openFileDescriptor(uri, "r") ?: return@runCatching null
        ParcelFileDescriptor.AutoCloseInputStream(descriptor).use { stream ->
            val raf = SeekableAudio(stream)
            if (raf.length() < 16L) return@use null
            when (extension?.lowercase()) {
                "flac" -> readFlacVorbisLyrics(raf)
                "mp3" -> readId3v2Uslt(raf)
                "m4a", "mp4", "aac", "alac" -> readMp4LyricsAtom(raf)
                else -> readId3v2Uslt(raf) ?: readFlacVorbisLyrics(raf) ?: readMp4LyricsAtom(raf)
            }
        }
    }.getOrNull()?.trim()?.takeIf { it.isNotEmpty() }

    private class SeekableAudio(stream: FileInputStream) {
        private val channel = stream.channel
        private val input = DataInputStream(stream)
        val filePointer: Long get() = channel.position()
        fun length(): Long = channel.size()
        fun seek(position: Long) { channel.position(position) }
        fun read(bytes: ByteArray): Int = input.read(bytes)
        fun readFully(bytes: ByteArray) = input.readFully(bytes)
    }

    private fun readFlacVorbisLyrics(raf: SeekableAudio): String? {
        raf.seek(0L)
        val magic = ByteArray(4)
        if (raf.read(magic) != 4 || String(magic, Charsets.US_ASCII) != "fLaC") return null

        var isLast = false
        while (!isLast && raf.filePointer + 4 <= raf.length()) {
            val header = ByteArray(4)
            if (raf.read(header) != 4) break
            val firstByte = header[0].toInt() and 0xFF
            isLast = (firstByte and 0x80) != 0
            val blockType = firstByte and 0x7F
            val blockLen = ((header[1].toInt() and 0xFF) shl 16) or
                ((header[2].toInt() and 0xFF) shl 8) or
                (header[3].toInt() and 0xFF)

            if (blockType == 4 && blockLen in 8..MAX_LYRIC_BYTES) {
                val data = ByteArray(blockLen)
                raf.readFully(data)
                return parseVorbisCommentBlock(data)
            } else {
                val nextPos = raf.filePointer + blockLen
                if (nextPos > raf.length()) break
                raf.seek(nextPos)
            }
        }
        return null
    }

    private fun parseVorbisCommentBlock(data: ByteArray): String? {
        var pos = 0
        if (pos + 4 > data.size) return null
        val vendorLen = readIntLE(data, pos)
        pos += 4 + vendorLen
        if (vendorLen < 0 || pos + 4 > data.size) return null
        val count = readIntLE(data, pos)
        pos += 4
        if (count <= 0 || count > 10_000) return null

        for (i in 0 until count) {
            if (pos + 4 > data.size) break
            val commentLen = readIntLE(data, pos)
            pos += 4
            if (commentLen < 0 || pos + commentLen > data.size) break
            val comment = String(data, pos, commentLen, Charsets.UTF_8)
            pos += commentLen
            val eq = comment.indexOf('=')
            if (eq > 0) {
                val key = comment.substring(0, eq).trim().uppercase()
                if (key == "LYRICS" || key == "UNSYNCEDLYRICS" || key == "SYLT") {
                    val value = comment.substring(eq + 1).trim()
                    if (value.isNotEmpty()) return value
                }
            }
        }
        return null
    }

    private fun readId3v2Uslt(raf: SeekableAudio): String? {
        raf.seek(0L)
        val header = ByteArray(10)
        if (raf.read(header) != 10) return null
        if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
            return null
        }
        val majorVersion = header[3].toInt() and 0xFF
        if (majorVersion !in 3..4) return null
        val flags = header[5].toInt() and 0xFF
        val tagSize = readSyncSafeInt(header, 6)
        val tagEnd = (10L + tagSize).coerceAtMost(raf.length())

        // Skip extended header if present
        if ((flags and 0x40) != 0 && raf.filePointer + 4 <= tagEnd) {
            val extSizeBytes = ByteArray(4)
            raf.readFully(extSizeBytes)
            val extSize = if (majorVersion == 4) readSyncSafeInt(extSizeBytes, 0) else readIntBE(extSizeBytes, 0)
            val skip = if (majorVersion == 4) (extSize - 4).coerceAtLeast(0) else extSize.coerceAtLeast(0)
            raf.seek((raf.filePointer + skip).coerceAtMost(tagEnd))
        }

        while (raf.filePointer + 10 <= tagEnd) {
            val frameHeader = ByteArray(10)
            raf.readFully(frameHeader)
            if (frameHeader[0].toInt() == 0) break // padding
            val frameId = String(frameHeader, 0, 4, Charsets.US_ASCII)
            val frameSize = if (majorVersion == 4) {
                readSyncSafeInt(frameHeader, 4)
            } else {
                readIntBE(frameHeader, 4)
            }
            if (frameSize <= 0 || raf.filePointer + frameSize > tagEnd) break

            if (frameId == "USLT" && frameSize <= MAX_LYRIC_BYTES) {
                val frameData = ByteArray(frameSize)
                raf.readFully(frameData)
                decodeUsltFrame(frameData)?.let { return it }
            } else {
                raf.seek(raf.filePointer + frameSize)
            }
        }
        return null
    }

    private fun decodeUsltFrame(data: ByteArray): String? {
        if (data.size < 5) return null
        val encoding = data[0].toInt() and 0xFF
        // Bytes 1..3 are ISO-639-2 language code; descriptor starts at byte 4
        var idx = 4
        val textBytes: ByteArray
        when (encoding) {
            0 -> { // ISO-8859-1 (often GBK in Chinese MP3s)
                while (idx < data.size && data[idx].toInt() != 0) idx++
                idx++ // skip 0x00 terminator
                if (idx >= data.size) return null
                textBytes = data.copyOfRange(idx, data.size)
                return LyricsParser.decodeSmartCharset(textBytes)
            }
            1 -> { // UTF-16 with BOM
                while (idx + 1 < data.size && !(data[idx].toInt() == 0 && data[idx + 1].toInt() == 0)) {
                    idx += 2
                }
                idx += 2
                if (idx >= data.size) return null
                return LyricsParser.decodeSmartCharset(data.copyOfRange(idx, data.size))
            }
            2 -> { // UTF-16BE without BOM
                while (idx + 1 < data.size && !(data[idx].toInt() == 0 && data[idx + 1].toInt() == 0)) {
                    idx += 2
                }
                idx += 2
                if (idx >= data.size) return null
                return String(data, idx, data.size - idx, Charsets.UTF_16BE)
            }
            3 -> { // UTF-8
                while (idx < data.size && data[idx].toInt() != 0) idx++
                idx++
                if (idx >= data.size) return null
                return String(data, idx, data.size - idx, Charsets.UTF_8)
            }
            else -> return null
        }
    }

    private fun readMp4LyricsAtom(raf: SeekableAudio): String? =
        scanMp4Container(raf, 0L, raf.length(), depth = 0)

    private fun scanMp4Container(
        raf: SeekableAudio,
        start: Long,
        end: Long,
        depth: Int
    ): String? {
        if (depth > 8) return null
        var pos = start
        val header = ByteArray(8)
        while (pos + 8 <= end) {
            raf.seek(pos)
            if (raf.read(header) != 8) break
            var size = readIntBE(header, 0).toLong() and 0xFFFFFFFFL
            var headerLen = 8L
            if (size == 1L && pos + 16 <= end) {
                val ext = ByteArray(8)
                raf.readFully(ext)
                size = ((readIntBE(ext, 0).toLong() and 0xFFFFFFFFL) shl 32) or
                    (readIntBE(ext, 4).toLong() and 0xFFFFFFFFL)
                headerLen = 16L
            } else if (size == 0L) {
                size = end - pos
            }
            if (size < headerLen || pos + size > end) break

            val typeBytes = header.copyOfRange(4, 8)
            val isLyr = typeBytes[0] == 0xA9.toByte() &&
                typeBytes[1] == 'l'.code.toByte() &&
                typeBytes[2] == 'y'.code.toByte() &&
                typeBytes[3] == 'r'.code.toByte()
            val atomType = String(typeBytes, Charset.forName("ISO-8859-1"))
            val bodyStart = pos + headerLen
            val boxEnd = pos + size

            if (isLyr) {
                // Inside ©lyr lies a `data` atom: [size:4][data:4][type:4][locale:4][utf8...]
                var p = bodyStart
                while (p + 16 <= boxEnd) {
                    raf.seek(p)
                    val dh = ByteArray(8)
                    if (raf.read(dh) != 8) break
                    val dSize = readIntBE(dh, 0).toLong() and 0xFFFFFFFFL
                    val dType = String(dh, 4, 4, Charsets.US_ASCII)
                    if (dSize < 16 || p + dSize > boxEnd) break
                    if (dType == "data") {
                        val payloadLen = (dSize - 16).toInt()
                        if (payloadLen in 1..MAX_LYRIC_BYTES) {
                            raf.seek(p + 16)
                            val payload = ByteArray(payloadLen)
                            raf.readFully(payload)
                            return LyricsParser.decodeSmartCharset(payload)
                        }
                    }
                    p += dSize
                }
            } else if (atomType == "moov" || atomType == "udta" || atomType == "ilst") {
                scanMp4Container(raf, bodyStart, boxEnd, depth + 1)?.let { return it }
            } else if (atomType == "meta") {
                // `meta` is a FullBox (4 bytes version+flags before children)
                if (bodyStart + 4 < boxEnd) {
                    scanMp4Container(raf, bodyStart + 4, boxEnd, depth + 1)?.let { return it }
                }
            }

            pos = boxEnd
        }
        return null
    }

    private fun readIntLE(buf: ByteArray, offset: Int): Int {
        return (buf[offset].toInt() and 0xFF) or
            ((buf[offset + 1].toInt() and 0xFF) shl 8) or
            ((buf[offset + 2].toInt() and 0xFF) shl 16) or
            ((buf[offset + 3].toInt() and 0xFF) shl 24)
    }

    private fun readIntBE(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0xFF) shl 24) or
            ((buf[offset + 1].toInt() and 0xFF) shl 16) or
            ((buf[offset + 2].toInt() and 0xFF) shl 8) or
            (buf[offset + 3].toInt() and 0xFF)
    }

    private fun readSyncSafeInt(buf: ByteArray, offset: Int): Int {
        return ((buf[offset].toInt() and 0x7F) shl 21) or
            ((buf[offset + 1].toInt() and 0x7F) shl 14) or
            ((buf[offset + 2].toInt() and 0x7F) shl 7) or
            (buf[offset + 3].toInt() and 0x7F)
    }
}
