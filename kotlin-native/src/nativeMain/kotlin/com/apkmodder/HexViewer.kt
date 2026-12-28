package com.apkmodder

object HexViewer {
    private const val DEFAULT_LIMIT = 16_384
    private const val ROW_SIZE = 16

    fun format(data: ByteArray, maxBytes: Int = DEFAULT_LIMIT): String {
        val sb = StringBuilder()
        val limit = data.size.coerceAtMost(maxBytes.coerceAtLeast(ROW_SIZE))
        val isTruncated = data.size > limit

        sb.appendLine("\u001B[38;5;208mBINARY / HEX VIEW\u001B[0m  (${data.size} bytes${if (isTruncated) ", showing first $limit" else ""})")
        sb.appendLine("-".repeat(78))

        var offset = 0
        while (offset < limit) {
            val offsetHex = offset.toString(16).padStart(8, '0')
            val hexPart = StringBuilder()
            val asciiPart = StringBuilder()

            for (col in 0 until ROW_SIZE) {
                val idx = offset + col
                if (idx < limit) {
                    val b = data[idx].toInt() and 0xFF
                    hexPart.append(b.toString(16).padStart(2, '0')).append(' ')
                    asciiPart.append(if (b in 32..126) b.toChar() else '.')
                } else {
                    hexPart.append("   ")
                    asciiPart.append(' ')
                }
            }

            sb.append("\u001B[34m")
            sb.append(offsetHex)
            sb.append("\u001B[0m  ")
            sb.append(hexPart)
            sb.append(" \u001B[32m|")
            sb.append(asciiPart)
            sb.appendLine("|\u001B[0m")

            offset += ROW_SIZE
        }

        if (isTruncated) {
            sb.appendLine("--- Large file truncated for display (pass larger limit to inspect more) ---")
        }
        return sb.toString()
    }
}
