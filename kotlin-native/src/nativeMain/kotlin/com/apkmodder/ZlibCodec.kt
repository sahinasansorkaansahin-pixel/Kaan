package com.apkmodder

/**
 * Raw DEFLATE (RFC 1951) codec used by ZIP method 8 entries inside APK files.
 */
expect object ZlibCodec {
    val supportsDeflate: Boolean
    fun inflateRaw(compressed: ByteArray, maxOutputBytes: Int): ByteArray
    fun deflateRaw(data: ByteArray, level: Int = 6): ByteArray
}
