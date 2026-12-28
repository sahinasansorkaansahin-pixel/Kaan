package com.apkmodder

/**
 * Pure Kotlin/Native ZIP archive manager tailored for APK inspection and repacking.
 * Supports STORE (method 0) everywhere and DEFLATE (method 8) via platform ZlibCodec.
 */
class ApkArchive {
    private val entries = linkedMapOf<String, ByteArray>()
    private val directories = mutableSetOf<String>()

    val filePaths: Set<String>
        get() = entries.keys.toSet()

    val totalEntries: Int
        get() = entries.size

    fun contains(path: String): Boolean = entries.containsKey(path)

    fun getBytes(path: String): ByteArray? = entries[path]

    fun getText(path: String): String? = entries[path]?.decodeToString()

    fun putBytes(path: String, data: ByteArray) {
        val safePath = sanitizeZipPath(path)
        entries[safePath] = data
    }

    fun putText(path: String, text: String) {
        putBytes(path, text.encodeToByteArray())
    }

    fun remove(path: String): Boolean = entries.remove(path) != null

    fun isBinaryEntry(path: String): Boolean {
        val lower = path.lowercase()
        if (lower == "androidmanifest.xml") {
            val bytes = entries[path] ?: return false
            return bytes.size >= 4 && BinaryUtils.readUInt32LE(bytes, 0) == 0x00080003L
        }
        return lower.endsWith(".dex") ||
            lower.endsWith(".apk") ||
            lower.endsWith(".arsc") ||
            lower.endsWith(".so") ||
            lower.endsWith(".png") ||
            lower.endsWith(".jpg") ||
            lower.endsWith(".jpeg") ||
            lower.endsWith(".webp") ||
            lower.endsWith(".ttf") ||
            lower.endsWith(".otf") ||
            lower.endsWith(".rsa") ||
            lower.endsWith(".dsa")
    }

    fun buildFileTree(): List<FileNode> {
        val root = mutableListOf<FileNode>()

        fun findOrCreateFolder(nodes: MutableList<FileNode>, name: String, pathSoFar: String): FileNode {
            val existing = nodes.find { it.name == name && it.type == FileType.FOLDER }
            if (existing != null) return existing
            val node = FileNode(
                id = pathSoFar,
                name = name,
                type = FileType.FOLDER,
                path = pathSoFar
            )
            nodes.add(node)
            nodes.sortWith(
                compareBy<FileNode> { if (it.type == FileType.FOLDER) 0 else 1 }
                    .thenBy { it.name.lowercase() }
            )
            return node
        }

        val allPaths = (entries.keys + directories).sorted()
        for (rawPath in allPaths) {
            val isDir = directories.contains(rawPath) && !entries.containsKey(rawPath)
            val parts = rawPath.split('/').filter { it.isNotEmpty() }
            var currentLevel = root
            val accumulated = StringBuilder()

            parts.forEachIndexed { index, part ->
                if (accumulated.isNotEmpty()) accumulated.append('/')
                accumulated.append(part)
                val isLast = index == parts.lastIndex

                if (isLast && !isDir) {
                    val type = when {
                        part.endsWith(".smali", ignoreCase = true) -> FileType.SMALI
                        part.endsWith(".xml", ignoreCase = true) -> FileType.XML
                        part.endsWith(".png", ignoreCase = true) ||
                            part.endsWith(".jpg", ignoreCase = true) ||
                            part.endsWith(".webp", ignoreCase = true) -> FileType.PNG
                        part.endsWith(".dex", ignoreCase = true) -> FileType.DEX
                        isBinaryEntry(rawPath) -> FileType.BINARY
                        else -> FileType.UNKNOWN
                    }
                    currentLevel.add(
                        FileNode(
                            id = rawPath,
                            name = part,
                            type = type,
                            path = rawPath
                        )
                    )
                    currentLevel.sortWith(
                        compareBy<FileNode> { if (it.type == FileType.FOLDER) 0 else 1 }
                            .thenBy { it.name.lowercase() }
                    )
                } else {
                    val folder = findOrCreateFolder(currentLevel, part, accumulated.toString())
                    currentLevel = folder.children
                }
            }
        }

        return root
    }

    /**
     * Serializes the archive back to a valid ZIP/APK byte array with IEEE CRC-32 checksums.
     * Uncompressed entries like resources.arsc are stored (method 0) as required by Android.
     */
    fun repackToBytes(compressionLevel: Int = 6): ByteArray {
        val output = mutableListOf<Byte>()
        data class CentralRecord(
            val nameBytes: ByteArray,
            val method: Int,
            val crc: Long,
            val compSize: Long,
            val uncompSize: Long,
            val localOffset: Long
        )

        val records = mutableListOf<CentralRecord>()

        for ((entryPath, rawData) in entries) {
            val safePath = sanitizeZipPath(entryPath)
            val nameBytes = safePath.encodeToByteArray()
            val crc = Crc32.compute(rawData)
            val shouldStore = safePath.endsWith(".arsc", ignoreCase = true) ||
                safePath.endsWith(".png", ignoreCase = true) ||
                safePath.endsWith(".jpg", ignoreCase = true) ||
                safePath.endsWith(".webp", ignoreCase = true) ||
                safePath.endsWith(".so", ignoreCase = true) ||
                !ZlibCodec.supportsDeflate ||
                rawData.size < 64

            val compressedData: ByteArray
            val method: Int
            if (shouldStore) {
                compressedData = rawData
                method = 0
            } else {
                val deflated = ZlibCodec.deflateRaw(rawData, compressionLevel)
                if (deflated.size < rawData.size) {
                    compressedData = deflated
                    method = 8
                } else {
                    compressedData = rawData
                    method = 0
                }
            }

            val localOffset = output.size.toLong()
            // Local file header (0x04034b50)
            BinaryUtils.writeUInt32LE(output, 0x04034B50L)
            BinaryUtils.writeUInt16LE(output, 20) // version needed
            BinaryUtils.writeUInt16LE(output, 0x0800) // UTF-8 flag
            BinaryUtils.writeUInt16LE(output, method)
            BinaryUtils.writeUInt16LE(output, 0) // mod time
            BinaryUtils.writeUInt16LE(output, 0x5421) // mod date
            BinaryUtils.writeUInt32LE(output, crc)
            BinaryUtils.writeUInt32LE(output, compressedData.size.toLong())
            BinaryUtils.writeUInt32LE(output, rawData.size.toLong())
            BinaryUtils.writeUInt16LE(output, nameBytes.size)
            BinaryUtils.writeUInt16LE(output, 0) // extra length
            output.addAll(nameBytes.toList())
            output.addAll(compressedData.toList())

            records.add(
                CentralRecord(
                    nameBytes = nameBytes,
                    method = method,
                    crc = crc,
                    compSize = compressedData.size.toLong(),
                    uncompSize = rawData.size.toLong(),
                    localOffset = localOffset
                )
            )
        }

        val centralDirOffset = output.size.toLong()
        for (record in records) {
            // Central directory file header (0x02014b50)
            BinaryUtils.writeUInt32LE(output, 0x02014B50L)
            BinaryUtils.writeUInt16LE(output, 20) // version made by
            BinaryUtils.writeUInt16LE(output, 20) // version needed
            BinaryUtils.writeUInt16LE(output, 0x0800) // UTF-8 flag
            BinaryUtils.writeUInt16LE(output, record.method)
            BinaryUtils.writeUInt16LE(output, 0) // mod time
            BinaryUtils.writeUInt16LE(output, 0x5421) // mod date
            BinaryUtils.writeUInt32LE(output, record.crc)
            BinaryUtils.writeUInt32LE(output, record.compSize)
            BinaryUtils.writeUInt32LE(output, record.uncompSize)
            BinaryUtils.writeUInt16LE(output, record.nameBytes.size)
            BinaryUtils.writeUInt16LE(output, 0) // extra length
            BinaryUtils.writeUInt16LE(output, 0) // comment length
            BinaryUtils.writeUInt16LE(output, 0) // disk number
            BinaryUtils.writeUInt16LE(output, 0) // internal attrs
            BinaryUtils.writeUInt32LE(output, 0) // external attrs
            BinaryUtils.writeUInt32LE(output, record.localOffset)
            output.addAll(record.nameBytes.toList())
        }
        val centralDirSize = output.size.toLong() - centralDirOffset

        // End of Central Directory (0x06054b50)
        BinaryUtils.writeUInt32LE(output, 0x06054B50L)
        BinaryUtils.writeUInt16LE(output, 0) // disk number
        BinaryUtils.writeUInt16LE(output, 0) // disk with CD
        BinaryUtils.writeUInt16LE(output, records.size)
        BinaryUtils.writeUInt16LE(output, records.size)
        BinaryUtils.writeUInt32LE(output, centralDirSize)
        BinaryUtils.writeUInt32LE(output, centralDirOffset)
        BinaryUtils.writeUInt16LE(output, 0) // comment length

        return output.toByteArray()
    }

    fun saveToFile(outputPath: String, compressionLevel: Int = 6) {
        BinaryUtils.writeAllBytes(outputPath, repackToBytes(compressionLevel))
    }

    companion object {
        private const val EOCD_SIGNATURE = 0x06054B50L
        private const val CD_SIGNATURE = 0x02014B50L
        private const val LOCAL_SIGNATURE = 0x04034B50L
        private const val MAX_ENTRY_UNCOMPRESSED_BYTES = 64 * 1024 * 1024 // 64 MB per entry cap
        private const val MAX_TOTAL_UNCOMPRESSED_BYTES = 256L * 1024L * 1024L // 256 MB total cap

        fun sanitizeZipPath(rawPath: String): String {
            val normalized = rawPath.replace('\\', '/').trimStart('/')
            require(normalized.isNotEmpty()) { "ZIP entry path must not be empty" }
            val segments = normalized.split('/')
            require(segments.none { it == ".." }) { "Unsafe ZIP entry path rejected: $rawPath" }
            return segments.filter { it.isNotEmpty() && it != "." }.joinToString("/")
        }

        fun loadFromFile(filePath: String): ApkArchive {
            val bytes = BinaryUtils.readAllBytes(filePath)
            return loadFromBytes(bytes)
        }

        fun loadFromBytes(zipBytes: ByteArray): ApkArchive {
            require(zipBytes.size >= 22) { "Invalid APK/ZIP file: too small (${zipBytes.size} bytes)" }

            // Locate End of Central Directory (search up to 65557 bytes from end)
            val minOffset = (zipBytes.size - 65_557).coerceAtLeast(0)
            var eocdOffset = -1
            for (i in (zipBytes.size - 22) downTo minOffset) {
                if (BinaryUtils.readUInt32LE(zipBytes, i) == EOCD_SIGNATURE) {
                    eocdOffset = i
                    break
                }
            }
            require(eocdOffset >= 0) { "Invalid APK/ZIP file: End of Central Directory not found" }

            val entryCount = BinaryUtils.readUInt16LE(zipBytes, eocdOffset + 10)
            val cdOffset = BinaryUtils.readUInt32LE(zipBytes, eocdOffset + 16).toInt()
            require(cdOffset in 0 until zipBytes.size) { "Corrupt ZIP: Central Directory offset out of range" }

            val archive = ApkArchive()
            var cursor = cdOffset
            var totalUncompressed = 0L

            for (idx in 0 until entryCount) {
                if (cursor + 46 > zipBytes.size) break
                val sig = BinaryUtils.readUInt32LE(zipBytes, cursor)
                if (sig != CD_SIGNATURE) break

                val method = BinaryUtils.readUInt16LE(zipBytes, cursor + 10)
                val compSize = BinaryUtils.readUInt32LE(zipBytes, cursor + 20)
                val uncompSize = BinaryUtils.readUInt32LE(zipBytes, cursor + 24)
                val nameLen = BinaryUtils.readUInt16LE(zipBytes, cursor + 28)
                val extraLen = BinaryUtils.readUInt16LE(zipBytes, cursor + 30)
                val commentLen = BinaryUtils.readUInt16LE(zipBytes, cursor + 32)
                val localHeaderOffset = BinaryUtils.readUInt32LE(zipBytes, cursor + 42).toInt()

                val nameStart = cursor + 46
                val nameEnd = nameStart + nameLen
                if (nameEnd > zipBytes.size) break

                val entryName = zipBytes.copyOfRange(nameStart, nameEnd).decodeToString()
                cursor = nameEnd + extraLen + commentLen

                val safeName = try {
                    sanitizeZipPath(entryName)
                } catch (_: IllegalArgumentException) {
                    continue
                }

                if (entryName.endsWith("/")) {
                    archive.directories.add(safeName)
                    continue
                }

                if (uncompSize > MAX_ENTRY_UNCOMPRESSED_BYTES) {
                    throw IllegalStateException("Entry $safeName exceeds max size cap ($uncompSize bytes)")
                }
                if (localHeaderOffset < 0 || localHeaderOffset + 30 > zipBytes.size) continue
                if (BinaryUtils.readUInt32LE(zipBytes, localHeaderOffset) != LOCAL_SIGNATURE) continue

                val localNameLen = BinaryUtils.readUInt16LE(zipBytes, localHeaderOffset + 26)
                val localExtraLen = BinaryUtils.readUInt16LE(zipBytes, localHeaderOffset + 28)
                val dataStart = localHeaderOffset + 30 + localNameLen + localExtraLen
                val dataEnd = dataStart + compSize.toInt()
                if (dataStart < 0 || dataEnd > zipBytes.size || dataEnd < dataStart) continue

                val rawPayload = zipBytes.copyOfRange(dataStart, dataEnd)
                val decoded = when (method) {
                    0 -> rawPayload
                    8 -> ZlibCodec.inflateRaw(rawPayload, MAX_ENTRY_UNCOMPRESSED_BYTES)
                    else -> continue
                }

                totalUncompressed += decoded.size.toLong()
                if (totalUncompressed > MAX_TOTAL_UNCOMPRESSED_BYTES) {
                    throw IllegalStateException("APK exceeds total uncompressed memory limit ($MAX_TOTAL_UNCOMPRESSED_BYTES bytes)")
                }

                archive.entries[safeName] = decoded
            }

            return archive
        }
    }
}
