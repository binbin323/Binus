package cn.bin.busic.data.qqmusic

import java.io.ByteArrayInputStream
import java.util.zip.InflaterInputStream

/** The DES variant used by QQ Music cloud QRC, based on SPlayer-Next and LDDC. */
internal object QrcDecoder {
    private val key = "!@#)(*\$%123ZXC!@!@#)(NHL".toByteArray(Charsets.US_ASCII)
    private val substitutions = arrayOf(
        intArrayOf(14, 4, 13, 1, 2, 15, 11, 8, 3, 10, 6, 12, 5, 9, 0, 7, 0, 15, 7, 4, 14, 2, 13, 1, 10, 6, 12, 11, 9, 5, 3, 8, 4, 1, 14, 8, 13, 6, 2, 11, 15, 12, 9, 7, 3, 10, 5, 0, 15, 12, 8, 2, 4, 9, 1, 7, 5, 11, 3, 14, 10, 0, 6, 13),
        intArrayOf(15, 1, 8, 14, 6, 11, 3, 4, 9, 7, 2, 13, 12, 0, 5, 10, 3, 13, 4, 7, 15, 2, 8, 15, 12, 0, 1, 10, 6, 9, 11, 5, 0, 14, 7, 11, 10, 4, 13, 1, 5, 8, 12, 6, 9, 3, 2, 15, 13, 8, 10, 1, 3, 15, 4, 2, 11, 6, 7, 12, 0, 5, 14, 9),
        intArrayOf(10, 0, 9, 14, 6, 3, 15, 5, 1, 13, 12, 7, 11, 4, 2, 8, 13, 7, 0, 9, 3, 4, 6, 10, 2, 8, 5, 14, 12, 11, 15, 1, 13, 6, 4, 9, 8, 15, 3, 0, 11, 1, 2, 12, 5, 10, 14, 7, 1, 10, 13, 0, 6, 9, 8, 7, 4, 15, 14, 3, 11, 5, 2, 12),
        intArrayOf(7, 13, 14, 3, 0, 6, 9, 10, 1, 2, 8, 5, 11, 12, 4, 15, 13, 8, 11, 5, 6, 15, 0, 3, 4, 7, 2, 12, 1, 10, 14, 9, 10, 6, 9, 0, 12, 11, 7, 13, 15, 1, 3, 14, 5, 2, 8, 4, 3, 15, 0, 6, 10, 10, 13, 8, 9, 4, 5, 11, 12, 7, 2, 14),
        intArrayOf(2, 12, 4, 1, 7, 10, 11, 6, 8, 5, 3, 15, 13, 0, 14, 9, 14, 11, 2, 12, 4, 7, 13, 1, 5, 0, 15, 10, 3, 9, 8, 6, 4, 2, 1, 11, 10, 13, 7, 8, 15, 9, 12, 5, 6, 3, 0, 14, 11, 8, 12, 7, 1, 14, 2, 13, 6, 15, 0, 9, 10, 4, 5, 3),
        intArrayOf(12, 1, 10, 15, 9, 2, 6, 8, 0, 13, 3, 4, 14, 7, 5, 11, 10, 15, 4, 2, 7, 12, 9, 5, 6, 1, 13, 14, 0, 11, 3, 8, 9, 14, 15, 5, 2, 8, 12, 3, 7, 0, 4, 10, 1, 13, 11, 6, 4, 3, 2, 12, 9, 5, 15, 10, 11, 14, 1, 7, 6, 0, 8, 13),
        intArrayOf(4, 11, 2, 14, 15, 0, 8, 13, 3, 12, 9, 7, 5, 10, 6, 1, 13, 0, 11, 7, 4, 9, 1, 10, 14, 3, 5, 12, 2, 15, 8, 6, 1, 4, 11, 13, 12, 3, 7, 14, 10, 15, 6, 8, 0, 5, 9, 2, 6, 11, 13, 8, 1, 4, 10, 7, 9, 5, 0, 15, 14, 2, 3, 12),
        intArrayOf(13, 2, 8, 4, 6, 15, 11, 1, 10, 9, 3, 14, 5, 0, 12, 7, 1, 15, 13, 8, 10, 3, 7, 4, 12, 5, 6, 11, 0, 14, 9, 2, 7, 11, 4, 1, 9, 12, 14, 2, 0, 6, 10, 13, 15, 3, 5, 8, 2, 1, 14, 7, 4, 10, 8, 13, 15, 12, 9, 0, 3, 5, 6, 11),
    )
    private val initialBits = intArrayOf(
        57, 49, 41, 33, 25, 17, 9, 1, 59, 51, 43, 35, 27, 19, 11, 3,
        61, 53, 45, 37, 29, 21, 13, 5, 63, 55, 47, 39, 31, 23, 15, 7,
        56, 48, 40, 32, 24, 16, 8, 0, 58, 50, 42, 34, 26, 18, 10, 2,
        60, 52, 44, 36, 28, 20, 12, 4, 62, 54, 46, 38, 30, 22, 14, 6
    )
    private val finalBits = intArrayOf(
        36, 4, 44, 12, 52, 20, 60, 28, 37, 5, 45, 13, 53, 21, 61, 29,
        38, 6, 46, 14, 54, 22, 62, 30, 39, 7, 47, 15, 55, 23, 63, 31,
        32, 0, 40, 8, 48, 16, 56, 24, 33, 1, 41, 9, 49, 17, 57, 25,
        34, 2, 42, 10, 50, 18, 58, 26, 35, 3, 43, 11, 51, 19, 59, 27
    )
    private val roundBits = intArrayOf(
        15, 6, 19, 20, 28, 11, 27, 16, 0, 14, 22, 25, 4, 17, 30, 9,
        1, 7, 23, 13, 31, 26, 2, 8, 18, 12, 29, 5, 21, 10, 3, 24
    )
    private val keyLeftBits = intArrayOf(
        56, 48, 40, 32, 24, 16, 8, 0, 57, 49, 41, 33, 25, 17, 9, 1,
        58, 50, 42, 34, 26, 18, 10, 2, 59, 51, 43, 35
    )
    private val keyRightBits = intArrayOf(
        62, 54, 46, 38, 30, 22, 14, 6, 61, 53, 45, 37, 29, 21, 13, 5,
        60, 52, 44, 36, 28, 20, 12, 4, 27, 19, 11, 3
    )
    private val keyBits = intArrayOf(
        13, 16, 10, 23, 0, 4, 2, 27, 14, 5, 20, 9, 22, 18, 11, 3,
        25, 7, 15, 6, 26, 19, 12, 1, 40, 51, 30, 36, 46, 54, 29, 39,
        50, 44, 32, 47, 43, 48, 38, 55, 33, 52, 45, 41, 49, 35, 28, 31
    )
    private val keyShifts = intArrayOf(
        1, 1, 2, 2, 2, 2, 2, 2, 1, 2, 2, 2, 2, 2, 2, 1
    )

    private val rounds by lazy {
        arrayOf(schedule(16).reversedArray(), schedule(8), schedule(0).reversedArray())
    }

    fun decode(value: String): String {
        val text = value.trim()
        if (text.isEmpty() || text.startsWith('[') || text.startsWith('<')) return text
        val bytes = text.hexToByteArray()
        require(bytes.size % 8 == 0) { "Invalid QRC block size" }
        for (offset in bytes.indices step 8) {
            for (roundKeys in rounds) decryptBlock(bytes, offset, roundKeys)
        }
        return InflaterInputStream(ByteArrayInputStream(bytes)).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }

    private fun readBit(bytes: ByteArray, offset: Int, bit: Int): Int {
        val byte = offset + bit / 32 * 4 + 3 - bit % 32 / 8
        return (bytes[byte].toInt() ushr (7 - bit % 8)) and 1
    }

    private fun schedule(offset: Int): LongArray {
        var left = keyLeftBits.fold(0) { value, bit -> (value shl 1) or readBit(key, offset, bit) }
        var right = keyRightBits.fold(0) { value, bit -> (value shl 1) or readBit(key, offset, bit) }
        return LongArray(keyShifts.size) { index ->
            val shift = keyShifts[index]
            left = ((left shl shift) or (left ushr (28 - shift))) and 0x0fffffff
            right = ((right shl shift) or (right ushr (28 - shift))) and 0x0fffffff
            keyBits.foldIndexed(0L) { i, value, bit ->
                val next = if (i < 24) (left ushr (27 - bit)) and 1 else (right ushr (54 - bit)) and 1
                (value shl 1) or next.toLong()
            }
        }
    }

    private fun decryptBlock(bytes: ByteArray, offset: Int, roundKeys: LongArray) {
        var left = 0
        var right = 0
        for (i in 0 until 32) {
            left = (left shl 1) or readBit(bytes, offset, initialBits[i])
            right = (right shl 1) or readBit(bytes, offset, initialBits[i + 32])
        }
        for (roundKey in roundKeys) {
            val next = left xor round(right, roundKey)
            left = right
            right = next
        }
        for (byte in 0 until 8) {
            var value = 0
            for (i in byte * 8 until byte * 8 + 8) {
                val bit = finalBits[i]
                val chosen = if (bit < 32) right else left
                value = (value shl 1) or ((chosen ushr (31 - bit % 32)) and 1)
            }
            bytes[offset + byte] = value.toByte()
        }
    }

    private fun round(state: Int, roundKey: Long): Int {
        var substituted = 0
        for (box in substitutions.indices) {
            var expanded = 0
            for (position in 0 until 6) {
                val shift = (32 - (box * 4 + position)) % 32
                expanded = (expanded shl 1) or ((state ushr shift) and 1)
            }
            val input = expanded xor ((roundKey ushr ((7 - box) * 6)).toInt() and 63)
            val rowColumn = (input and 32) or ((input and 31) ushr 1) or ((input and 1) shl 4)
            substituted = (substituted shl 4) or substitutions[box][rowColumn]
        }
        return roundBits.fold(0) { value, bit -> (value shl 1) or ((substituted ushr (31 - bit)) and 1) }
    }
}
