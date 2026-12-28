package com.apkmodder

/**
 * Parses both Binary Android XML (AXML) and plaintext AndroidManifest.xml files.
 */
object ManifestParser {
    private const val AXML_MAGIC = 0x00080003L
    private const val RES_STRING_POOL_TYPE = 0x001C

    fun isBinaryAxml(data: ByteArray): Boolean {
        return data.size >= 4 && BinaryUtils.readUInt32LE(data, 0) == AXML_MAGIC
    }

    private fun parseStringsFromBinary(buffer: ByteArray): List<String> {
        if (!isBinaryAxml(buffer) || buffer.size < 8) return emptyList()
        var cursor = 8

        while (cursor + 8 <= buffer.size) {
            val chunkType = BinaryUtils.readUInt16LE(buffer, cursor)
            val chunkSize = BinaryUtils.readUInt32LE(buffer, cursor + 4).toInt()
            if (chunkSize <= 0 || cursor + chunkSize > buffer.size) break

            if (chunkType == RES_STRING_POOL_TYPE && cursor + 28 <= buffer.size) {
                val stringCount = BinaryUtils.readUInt32LE(buffer, cursor + 8).toInt()
                val flags = BinaryUtils.readUInt32LE(buffer, cursor + 16).toInt()
                val stringsOffset = BinaryUtils.readUInt32LE(buffer, cursor + 20).toInt()

                val offsetsStart = cursor + 28
                val stringsStart = cursor + stringsOffset
                val isUtf8 = (flags and 0x0100) != 0
                val strings = mutableListOf<String>()

                for (i in 0 until stringCount) {
                    val entryOffsetPos = offsetsStart + i * 4
                    if (entryOffsetPos + 4 > buffer.size) break
                    val strRelOffset = BinaryUtils.readUInt32LE(buffer, entryOffsetPos).toInt()
                    val strAbsStart = stringsStart + strRelOffset
                    if (strAbsStart < 0 || strAbsStart >= buffer.size) break

                    val decoded = if (isUtf8) {
                        decodeAxmlUtf8(buffer, strAbsStart)
                    } else {
                        decodeAxmlUtf16(buffer, strAbsStart)
                    }
                    strings.add(decoded)
                }
                return strings
            }

            cursor += chunkSize
        }

        return emptyList()
    }

    private fun decodeAxmlUtf8(buffer: ByteArray, start: Int): String {
        var pos = start
        // Skip UTF-16 char length (1 or 2 bytes)
        if (pos >= buffer.size) return ""
        val u16LenFirst = buffer[pos].toInt() and 0xFF
        pos += if ((u16LenFirst and 0x80) != 0) 2 else 1

        // Read UTF-8 byte length (1 or 2 bytes)
        if (pos >= buffer.size) return ""
        val u8LenFirst = buffer[pos].toInt() and 0xFF
        val byteLen = if ((u8LenFirst and 0x80) != 0) {
            if (pos + 1 >= buffer.size) return ""
            val combined = ((u8LenFirst and 0x7F) shl 8) or (buffer[pos + 1].toInt() and 0xFF)
            pos += 2
            combined
        } else {
            pos += 1
            u8LenFirst
        }

        val end = (pos + byteLen).coerceAtMost(buffer.size)
        if (end <= pos) return ""
        return buffer.copyOfRange(pos, end).decodeToString()
    }

    private fun decodeAxmlUtf16(buffer: ByteArray, start: Int): String {
        var pos = start
        if (pos + 2 > buffer.size) return ""
        var charLen = BinaryUtils.readUInt16LE(buffer, pos)
        pos += 2
        if ((charLen and 0x8000) != 0) {
            if (pos + 2 > buffer.size) return ""
            charLen = ((charLen and 0x7FFF) shl 16) or BinaryUtils.readUInt16LE(buffer, pos)
            pos += 2
        }

        val maxChars = charLen.coerceAtMost(4096)
        val sb = StringBuilder(maxChars.coerceAtLeast(0))
        var k = 0
        while (k < maxChars && pos + k * 2 + 1 < buffer.size) {
            val codeUnit = BinaryUtils.readUInt16LE(buffer, pos + k * 2)
            if (codeUnit == 0) break
            sb.append(codeUnit.toChar())
            k++
        }
        return sb.toString()
    }

    fun parse(content: ByteArray, totalFiles: Int): AppAnalysis {
        if (isBinaryAxml(content)) {
            val strings = parseStringsFromBinary(content)
            val packageRegex = Regex("^[a-z][a-z0-9_]*(\\.[a-z][a-z0-9_]*)+$")
            val packageName = strings.firstOrNull {
                packageRegex.matches(it) &&
                    !it.startsWith("android.") &&
                    !it.startsWith("androidx.") &&
                    !it.startsWith("com.google.") &&
                    !it.startsWith("res/")
            } ?: "com.unknown.binary"

            val permissions = strings
                .filter { it.startsWith("android.permission.") || (it.contains(".permission.") && it.contains('.')) }
                .distinct()
            val activities = strings
                .filter { it.endsWith("Activity") && (it.startsWith('.') || it.contains('.')) }
                .distinct()

            return AppAnalysis(
                packageName = packageName,
                versionCode = "Detected (AXML)",
                versionName = "Detected (AXML)",
                permissions = permissions,
                activities = activities,
                isBinary = true,
                totalFiles = totalFiles
            )
        }

        val text = content.decodeToString()
        val packageName = Regex("""package="([^"]+)"""").find(text)?.groupValues?.get(1) ?: "unknown.package"
        val versionCode = Regex("""android:versionCode="([^"]+)"""").find(text)?.groupValues?.get(1) ?: "1"
        val versionName = Regex("""android:versionName="([^"]+)"""").find(text)?.groupValues?.get(1) ?: "1.0"

        val permissions = Regex("""<uses-permission[^>]*android:name="([^"]+)"""")
            .findAll(text)
            .map { it.groupValues[1] }
            .distinct()
            .toList()
        val activities = Regex("""<activity[^>]*android:name="([^"]+)"""")
            .findAll(text)
            .map { it.groupValues[1] }
            .distinct()
            .toList()

        return AppAnalysis(
            packageName = packageName,
            versionCode = versionCode,
            versionName = versionName,
            permissions = if (permissions.isNotEmpty()) permissions else listOf("No permissions found"),
            activities = activities,
            isBinary = false,
            totalFiles = totalFiles
        )
    }
}
