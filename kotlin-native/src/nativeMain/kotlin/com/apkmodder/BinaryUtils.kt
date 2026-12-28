@file:OptIn(ExperimentalForeignApi::class, kotlin.io.encoding.ExperimentalEncodingApi::class)

package com.apkmodder

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.posix.SEEK_END
import platform.posix.SEEK_SET
import platform.posix.fclose
import platform.posix.fopen
import platform.posix.fread
import platform.posix.fseek
import platform.posix.ftell
import platform.posix.fwrite
import kotlin.io.encoding.Base64

object BinaryUtils {

    fun readUInt16LE(data: ByteArray, offset: Int): Int {
        require(offset >= 0 && offset + 2 <= data.size) {
            "Out of bounds readUInt16LE at offset $offset (size=${data.size})"
        }
        return (data[offset].toInt() and 0xFF) or
            ((data[offset + 1].toInt() and 0xFF) shl 8)
    }

    fun readUInt32LE(data: ByteArray, offset: Int): Long {
        require(offset >= 0 && offset + 4 <= data.size) {
            "Out of bounds readUInt32LE at offset $offset (size=${data.size})"
        }
        return (data[offset].toLong() and 0xFFL) or
            ((data[offset + 1].toLong() and 0xFFL) shl 8) or
            ((data[offset + 2].toLong() and 0xFFL) shl 16) or
            ((data[offset + 3].toLong() and 0xFFL) shl 24)
    }

    fun writeUInt16LE(out: MutableList<Byte>, value: Int) {
        out.add((value and 0xFF).toByte())
        out.add(((value ushr 8) and 0xFF).toByte())
    }

    fun writeUInt32LE(out: MutableList<Byte>, value: Long) {
        out.add((value and 0xFFL).toByte())
        out.add(((value ushr 8) and 0xFFL).toByte())
        out.add(((value ushr 16) and 0xFFL).toByte())
        out.add(((value ushr 24) and 0xFFL).toByte())
    }

    fun readAllBytes(filePath: String): ByteArray {
        val file = fopen(filePath, "rb") ?: throw IllegalArgumentException("Cannot open file: $filePath")
        try {
            fseek(file, 0, SEEK_END)
            val fileSize = ftell(file)
            if (fileSize < 0) throw IllegalStateException("Cannot determine file size: $filePath")
            fseek(file, 0, SEEK_SET)
            if (fileSize == 0L) return ByteArray(0)

            val sizeInt = fileSize.toInt()
            val buffer = ByteArray(sizeInt)
            buffer.usePinned { pinned ->
                val bytesRead = fread(pinned.addressOf(0), 1u, fileSize.toULong(), file)
                if (bytesRead != fileSize.toULong()) {
                    throw IllegalStateException("Incomplete read from file: $filePath ($bytesRead / $fileSize)")
                }
            }
            return buffer
        } finally {
            fclose(file)
        }
    }

    fun writeAllBytes(filePath: String, data: ByteArray) {
        val file = fopen(filePath, "wb") ?: throw IllegalArgumentException("Cannot write file: $filePath")
        try {
            if (data.isNotEmpty()) {
                data.usePinned { pinned ->
                    val written = fwrite(pinned.addressOf(0), 1u, data.size.toULong(), file)
                    if (written != data.size.toULong()) {
                        throw IllegalStateException("Incomplete write to file: $filePath ($written / ${data.size})")
                    }
                }
            }
        } finally {
            fclose(file)
        }
    }

    fun toBase64(data: ByteArray): String = Base64.Default.encode(data)
}

/**
 * Pure Kotlin IEEE 802.3 CRC-32 implementation for ZIP entries.
 */
object Crc32 {
    private val table = IntArray(256).apply {
        for (i in 0 until 256) {
            var crc = i
            repeat(8) {
                crc = if ((crc and 1) != 0) {
                    (crc ushr 1) xor 0xEDB88320.toInt()
                } else {
                    crc ushr 1
                }
            }
            this[i] = crc
        }
    }

    fun compute(data: ByteArray): Long {
        var crc = 0xFFFFFFFF.toInt()
        for (byte in data) {
            val idx = (crc xor (byte.toInt() and 0xFF)) and 0xFF
            crc = (crc ushr 8) xor table[idx]
        }
        return (crc xor 0xFFFFFFFF.toInt()).toLong() and 0xFFFFFFFFL
    }
}

/**
 * Pure Kotlin RFC 3174 SHA-1 implementation for APK V1 MANIFEST.MF and CERT.SF digests.
 */
object Sha1 {
    fun digest(input: ByteArray): ByteArray {
        val bitLen = input.size.toLong() * 8L
        val padLen = ((56 - ((input.size + 1) % 64)) + 64) % 64
        val totalLen = input.size + 1 + padLen + 8
        val padded = ByteArray(totalLen)
        input.copyInto(padded)
        padded[input.size] = 0x80.toByte()

        for (i in 0 until 8) {
            padded[totalLen - 1 - i] = ((bitLen ushr (i * 8)) and 0xFFL).toByte()
        }

        var h0 = 0x67452301
        var h1 = 0xEFCDAB89.toInt()
        var h2 = 0x98BADCFE.toInt()
        var h3 = 0x10325476
        var h4 = 0xC3D2E1F0.toInt()

        val w = IntArray(80)
        var offset = 0
        while (offset < totalLen) {
            for (i in 0 until 16) {
                val base = offset + i * 4
                w[i] = ((padded[base].toInt() and 0xFF) shl 24) or
                    ((padded[base + 1].toInt() and 0xFF) shl 16) or
                    ((padded[base + 2].toInt() and 0xFF) shl 8) or
                    (padded[base + 3].toInt() and 0xFF)
            }
            for (i in 16 until 80) {
                val n = w[i - 3] xor w[i - 8] xor w[i - 14] xor w[i - 16]
                w[i] = (n shl 1) or (n ushr 31)
            }

            var a = h0
            var b = h1
            var c = h2
            var d = h3
            var e = h4

            for (i in 0 until 80) {
                val f: Int
                val k: Int
                when (i) {
                    in 0..19 -> {
                        f = (b and c) or (b.inv() and d)
                        k = 0x5A827999
                    }
                    in 20..39 -> {
                        f = b xor c xor d
                        k = 0x6ED9EBA1
                    }
                    in 40..59 -> {
                        f = (b and c) or (b and d) or (c and d)
                        k = 0x8F1BBCDC.toInt()
                    }
                    else -> {
                        f = b xor c xor d
                        k = 0xCA62C1D6.toInt()
                    }
                }
                val temp = ((a shl 5) or (a ushr 27)) + f + e + k + w[i]
                e = d
                d = c
                c = (b shl 30) or (b ushr 2)
                b = a
                a = temp
            }

            h0 += a
            h1 += b
            h2 += c
            h3 += d
            h4 += e
            offset += 64
        }

        val out = ByteArray(20)
        val words = intArrayOf(h0, h1, h2, h3, h4)
        for (i in words.indices) {
            val word = words[i]
            out[i * 4] = ((word ushr 24) and 0xFF).toByte()
            out[i * 4 + 1] = ((word ushr 16) and 0xFF).toByte()
            out[i * 4 + 2] = ((word ushr 8) and 0xFF).toByte()
            out[i * 4 + 3] = (word and 0xFF).toByte()
        }
        return out
    }

    fun digestBase64(input: ByteArray): String = BinaryUtils.toBase64(digest(input))
}
