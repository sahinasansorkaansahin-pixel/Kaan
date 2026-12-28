package com.apkmodder

actual object ZlibCodec {
    actual val supportsDeflate: Boolean = false

    actual fun inflateRaw(compressed: ByteArray, maxOutputBytes: Int): ByteArray {
        throw UnsupportedOperationException(
            "Native DEFLATE decompression is not linked on Windows mingwX64. " +
                "Use `apktool d <apk>` via ExternalToolchain or build on Linux/macOS with zlib."
        )
    }

    actual fun deflateRaw(data: ByteArray, level: Int): ByteArray = data
}
