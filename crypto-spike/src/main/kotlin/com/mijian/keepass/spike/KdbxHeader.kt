package com.mijian.keepass.spike

import java.nio.charset.StandardCharsets

data class VariantValue(val type: Byte, val bytes: ByteArray) {
    fun uint32(): Long = bytes.uInt32Le(0)
    fun uint64(): Long = bytes.uInt64Le(0)
}

data class KdbxHeader(
    val version: Long,
    val majorVersion: Int,
    val minorVersion: Int,
    val cipherId: ByteArray,
    val compression: Long,
    val masterSeed: ByteArray,
    val transformSeed: ByteArray?,
    val transformRounds: Long?,
    val encryptionIv: ByteArray,
    val streamStartBytes: ByteArray,
    val kdfUuid: ByteArray?,
    val kdfParameters: Map<String, VariantValue>,
    val rawHeader: ByteArray,
    val payloadOffset: Int
) {
    val cipher: SpikeCipher
        get() = when (cipherId.hex()) {
            "31C1F2E6BF714350BE5805216AFC5AFF" -> SpikeCipher.AES
            "AD68F29F576F4BB9A36AD47AF965346C" -> SpikeCipher.TWOFISH
            "D6038A2B8B6F4CB5A524339A31DBB59A" -> SpikeCipher.CHACHA20
            else -> error("Unsupported cipher UUID ${cipherId.hex()}")
        }
}

object KdbxHeaderParser {
    private const val END_OF_HEADER = 0
    private const val CIPHER_ID = 2
    private const val COMPRESSION_FLAGS = 3
    private const val MASTER_SEED = 4
    private const val TRANSFORM_SEED = 5
    private const val TRANSFORM_ROUNDS = 6
    private const val ENCRYPTION_IV = 7
    private const val STREAM_START_BYTES = 9
    private const val KDF_PARAMETERS = 11

    fun parse(bytes: ByteArray): KdbxHeader {
        val cursor = Cursor(bytes)
        require(cursor.readUInt32Le() == 0x9AA2D903L) { "Invalid KDBX signature 1" }
        require(cursor.readUInt32Le() == 0xB54BFB67L) { "Invalid KDBX signature 2" }
        val version = cursor.readUInt32Le()
        val major = ((version ushr 16) and 0xFFFF).toInt()
        val minor = (version and 0xFFFF).toInt()
        require(major == 3 || major == 4) { "Unsupported KDBX version $major.$minor" }

        var cipherId = ByteArray(0)
        var compression = 0L
        var masterSeed = ByteArray(0)
        var transformSeed: ByteArray? = null
        var transformRounds: Long? = null
        var encryptionIv = ByteArray(0)
        var streamStartBytes = ByteArray(0)
        var kdfParameters = emptyMap<String, VariantValue>()

        while (true) {
            val fieldId = cursor.readByte().toInt()
            val fieldSize = if (major < 4) cursor.readUInt16Le().toLong() else cursor.readUInt32Le()
            val fieldData = cursor.readBytes(fieldSize)
            if (fieldId == END_OF_HEADER) break
            when (fieldId) {
                CIPHER_ID -> cipherId = fieldData
                COMPRESSION_FLAGS -> compression = fieldData.uInt32Le(0)
                MASTER_SEED -> masterSeed = fieldData
                TRANSFORM_SEED -> transformSeed = fieldData
                TRANSFORM_ROUNDS -> transformRounds = fieldData.uInt64Le(0)
                ENCRYPTION_IV -> encryptionIv = fieldData
                STREAM_START_BYTES -> streamStartBytes = fieldData
                KDF_PARAMETERS -> kdfParameters = parseVariantDictionary(fieldData)
            }
        }

        require(cipherId.size == 16) { "Missing cipher UUID" }
        require(masterSeed.size == 32) { "Invalid master seed" }
        require(encryptionIv.isNotEmpty()) { "Missing encryption IV" }
        if (major < 4) {
            require(transformSeed?.size == 32) { "Missing transform seed" }
            require(transformRounds != null) { "Missing transform rounds" }
            require(streamStartBytes.size == 32) { "Missing stream start bytes" }
        } else {
            require(kdfParameters.containsKey("\$UUID")) { "Missing KDF UUID" }
        }

        return KdbxHeader(
            version = version,
            majorVersion = major,
            minorVersion = minor,
            cipherId = cipherId,
            compression = compression,
            masterSeed = masterSeed,
            transformSeed = transformSeed,
            transformRounds = transformRounds,
            encryptionIv = encryptionIv,
            streamStartBytes = streamStartBytes,
            kdfUuid = kdfParameters["\$UUID"]?.bytes,
            kdfParameters = kdfParameters,
            rawHeader = bytes.copyOfRange(0, cursor.position),
            payloadOffset = cursor.position
        )
    }
}

fun parseVariantDictionary(data: ByteArray): Map<String, VariantValue> {
    require(data.size >= 2) { "Variant dictionary is too short" }
    val result = LinkedHashMap<String, VariantValue>()
    var position = 2
    while (true) {
        require(position < data.size) { "Truncated variant dictionary" }
        val type = data[position++]
        if (type == 0.toByte()) break
        val nameLength = data.uInt32Le(position)
        position += 4
        require(nameLength in 0L..Int.MAX_VALUE.toLong()) { "Invalid variant name length" }
        val name = String(data, position, nameLength.toInt(), StandardCharsets.UTF_8)
        position += nameLength.toInt()
        val valueLength = data.uInt32Le(position)
        position += 4
        require(valueLength in 0L..Int.MAX_VALUE.toLong()) { "Invalid variant value length" }
        val value = data.copyOfRange(position, position + valueLength.toInt())
        position += valueLength.toInt()
        result[name] = VariantValue(type, value)
    }
    return result
}

internal fun ByteArray.uInt16Le(offset: Int = 0): Int =
    (this[offset].toInt() and 0xFF) or ((this[offset + 1].toInt() and 0xFF) shl 8)

internal fun ByteArray.uInt32Le(offset: Int = 0): Long =
    (this[offset].toLong() and 0xFF) or
        ((this[offset + 1].toLong() and 0xFF) shl 8) or
        ((this[offset + 2].toLong() and 0xFF) shl 16) or
        ((this[offset + 3].toLong() and 0xFF) shl 24)

internal fun ByteArray.uInt64Le(offset: Int = 0): Long =
    uInt32Le(offset) or (uInt32Le(offset + 4) shl 32)

internal fun Long.uInt32LeBytes(): ByteArray = byteArrayOf(
    (this and 0xFF).toByte(),
    ((this ushr 8) and 0xFF).toByte(),
    ((this ushr 16) and 0xFF).toByte(),
    ((this ushr 24) and 0xFF).toByte()
)

internal fun Long.uInt64LeBytes(): ByteArray = byteArrayOf(
    (this and 0xFF).toByte(),
    ((this ushr 8) and 0xFF).toByte(),
    ((this ushr 16) and 0xFF).toByte(),
    ((this ushr 24) and 0xFF).toByte(),
    ((this ushr 32) and 0xFF).toByte(),
    ((this ushr 40) and 0xFF).toByte(),
    ((this ushr 48) and 0xFF).toByte(),
    ((this ushr 56) and 0xFF).toByte()
)

private class Cursor(private val bytes: ByteArray) {
    var position: Int = 0
        private set

    fun readByte(): Byte {
        require(position < bytes.size) { "Unexpected end of KDBX header" }
        return bytes[position++]
    }

    fun readUInt16Le(): Int {
        val value = bytes.uInt16Le(position)
        position += 2
        return value
    }

    fun readUInt32Le(): Long {
        val value = bytes.uInt32Le(position)
        position += 4
        return value
    }

    fun readUInt64Le(): Long {
        val value = bytes.uInt64Le(position)
        position += 8
        return value
    }

    fun readBytes(length: Long): ByteArray {
        require(length in 0..Int.MAX_VALUE) { "Invalid KDBX field length $length" }
        require(position + length <= bytes.size) { "Unexpected end of KDBX header" }
        return bytes.copyOfRange(position, position + length.toInt()).also {
            position += length.toInt()
        }
    }
}
