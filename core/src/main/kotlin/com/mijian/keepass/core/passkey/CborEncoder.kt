package com.mijian.keepass.core.passkey

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets

/**
 * 极简 RFC 8949 规范 CBOR 编码器（无外部依赖），用于生成 WebAuthn COSE_Key 与 attestationObject。
 */
internal class CborEncoder {

    private val out = ByteArrayOutputStream()

    fun writeUnsignedInt(value: Long): CborEncoder {
        require(value >= 0) { "Unsigned int must be >= 0, got $value" }
        writeTypeAndLength(majorType = 0, value = value)
        return this
    }

    fun writeInt(value: Long): CborEncoder {
        if (value >= 0) {
            writeTypeAndLength(majorType = 0, value = value)
        } else {
            writeTypeAndLength(majorType = 1, value = -1L - value)
        }
        return this
    }

    fun writeBytes(bytes: ByteArray): CborEncoder {
        writeTypeAndLength(majorType = 2, value = bytes.size.toLong())
        out.write(bytes)
        return this
    }

    fun writeText(text: String): CborEncoder {
        val utf8 = text.toByteArray(StandardCharsets.UTF_8)
        writeTypeAndLength(majorType = 3, value = utf8.size.toLong())
        out.write(utf8)
        return this
    }

    fun writeMapHeader(entryCount: Int): CborEncoder {
        require(entryCount >= 0) { "Map size must be >= 0" }
        writeTypeAndLength(majorType = 5, value = entryCount.toLong())
        return this
    }

    fun toByteArray(): ByteArray = out.toByteArray()

    private fun writeTypeAndLength(majorType: Int, value: Long) {
        val prefix = majorType shl 5
        when {
            value < 24L -> out.write(prefix or value.toInt())
            value <= 0xFFL -> {
                out.write(prefix or 24)
                out.write(value.toInt())
            }
            value <= 0xFFFFL -> {
                out.write(prefix or 25)
                out.write(((value ushr 8) and 0xFF).toInt())
                out.write((value and 0xFF).toInt())
            }
            value <= 0xFFFF_FFFFL -> {
                out.write(prefix or 26)
                out.write(((value ushr 24) and 0xFF).toInt())
                out.write(((value ushr 16) and 0xFF).toInt())
                out.write(((value ushr 8) and 0xFF).toInt())
                out.write((value and 0xFF).toInt())
            }
            else -> {
                out.write(prefix or 27)
                for (shift in 56 downTo 0 step 8) {
                    out.write(((value ushr shift) and 0xFF).toInt())
                }
            }
        }
    }
}
