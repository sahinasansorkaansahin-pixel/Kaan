@file:OptIn(ExperimentalForeignApi::class)

package com.apkmodder

import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.UByteVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.sizeOf
import kotlinx.cinterop.usePinned
import platform.zlib.MAX_WBITS
import platform.zlib.ZLIB_VERSION
import platform.zlib.Z_DEFAULT_STRATEGY
import platform.zlib.Z_DEFLATED
import platform.zlib.Z_FINISH
import platform.zlib.Z_NO_FLUSH
import platform.zlib.Z_OK
import platform.zlib.Z_STREAM_END
import platform.zlib.deflate
import platform.zlib.deflateEnd
import platform.zlib.deflateInit2_
import platform.zlib.inflate
import platform.zlib.inflateEnd
import platform.zlib.inflateInit2_
import platform.zlib.z_stream

actual object ZlibCodec {
    actual val supportsDeflate: Boolean = true

    actual fun inflateRaw(compressed: ByteArray, maxOutputBytes: Int): ByteArray {
        if (compressed.isEmpty()) return ByteArray(0)
        return memScoped {
            val stream = alloc<z_stream>()
            val initStatus = inflateInit2_(
                stream.ptr,
                -MAX_WBITS,
                ZLIB_VERSION,
                sizeOf<z_stream>().toInt()
            )
            if (initStatus != Z_OK) {
                throw IllegalStateException("zlib inflateInit2 failed with code $initStatus")
            }

            try {
                val outChunks = mutableListOf<ByteArray>()
                var totalOut = 0
                val chunkSize = 16_384
                val tempOut = ByteArray(chunkSize)

                compressed.usePinned { inPinned ->
                    stream.next_in = inPinned.addressOf(0).reinterpret<UByteVar>()
                    stream.avail_in = compressed.size.toUInt()

                    while (true) {
                        var produced = 0
                        val status = tempOut.usePinned { outPinned ->
                            stream.next_out = outPinned.addressOf(0).reinterpret<UByteVar>()
                            stream.avail_out = chunkSize.toUInt()
                            val res = inflate(stream.ptr, Z_NO_FLUSH)
                            produced = chunkSize - stream.avail_out.toInt()
                            res
                        }

                        if (produced > 0) {
                            totalOut += produced
                            if (totalOut > maxOutputBytes) {
                                throw IllegalStateException("ZIP entry exceeds maximum allowed uncompressed size ($maxOutputBytes bytes)")
                            }
                            outChunks.add(tempOut.copyOf(produced))
                        }

                        when (status) {
                            Z_STREAM_END -> break
                            Z_OK -> {
                                if (produced == 0 && stream.avail_in == 0u) {
                                    throw IllegalStateException("Truncated DEFLATE stream")
                                }
                            }
                            else -> throw IllegalStateException("zlib inflate failed with code $status")
                        }
                    }
                }

                val result = ByteArray(totalOut)
                var pos = 0
                for (chunk in outChunks) {
                    chunk.copyInto(result, pos)
                    pos += chunk.size
                }
                result
            } finally {
                inflateEnd(stream.ptr)
            }
        }
    }

    actual fun deflateRaw(data: ByteArray, level: Int): ByteArray {
        if (data.isEmpty()) return ByteArray(0)
        return memScoped {
            val stream = alloc<z_stream>()
            val clampedLevel = level.coerceIn(0, 9)
            val initStatus = deflateInit2_(
                stream.ptr,
                clampedLevel,
                Z_DEFLATED,
                -MAX_WBITS,
                8,
                Z_DEFAULT_STRATEGY,
                ZLIB_VERSION,
                sizeOf<z_stream>().toInt()
            )
            if (initStatus != Z_OK) {
                throw IllegalStateException("zlib deflateInit2 failed with code $initStatus")
            }

            try {
                val outChunks = mutableListOf<ByteArray>()
                var totalOut = 0
                val chunkSize = 16_384
                val tempOut = ByteArray(chunkSize)

                data.usePinned { inPinned ->
                    stream.next_in = inPinned.addressOf(0).reinterpret<UByteVar>()
                    stream.avail_in = data.size.toUInt()

                    while (true) {
                        var produced = 0
                        val status = tempOut.usePinned { outPinned ->
                            stream.next_out = outPinned.addressOf(0).reinterpret<UByteVar>()
                            stream.avail_out = chunkSize.toUInt()
                            val res = deflate(stream.ptr, Z_FINISH)
                            produced = chunkSize - stream.avail_out.toInt()
                            res
                        }

                        if (produced > 0) {
                            totalOut += produced
                            outChunks.add(tempOut.copyOf(produced))
                        }

                        when (status) {
                            Z_STREAM_END -> break
                            Z_OK -> Unit
                            else -> throw IllegalStateException("zlib deflate failed with code $status")
                        }
                    }
                }

                val result = ByteArray(totalOut)
                var pos = 0
                for (chunk in outChunks) {
                    chunk.copyInto(result, pos)
                    pos += chunk.size
                }
                result
            } finally {
                deflateEnd(stream.ptr)
            }
        }
    }
}
