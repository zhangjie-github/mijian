package com.mijian.keepass.spike

import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher

data class KdbxCredential(
    val password: String,
    val keyFileData: ByteArray? = null
)

data class DecryptedKdbx(
    val header: KdbxHeader,
    val innerHeader: ByteArray,
    val xml: ByteArray
)

object KdbxSpikeCodec {
    private const val AES_KDF_UUID = "C9D9F39A628A4460BF740D08C18A4FEA"
    private const val ARGON2D_UUID = "EF636DDF8C29444B91F7A9A403E30A0C"
    private const val ARGON2ID_UUID = "9E298B1956DB4773B23DFC3EC6F0A1E6"
    private const val BLOCK_SIZE = 1024 * 1024

    fun decrypt(bytes: ByteArray, credential: KdbxCredential): DecryptedKdbx {
        val header = KdbxHeaderParser.parse(bytes)
        val keys = deriveKeys(header, credential)
        val payload = if (header.majorVersion >= 4) {
            var position = header.payloadOffset
            val storedHeaderHash = readBytes(bytes, position, 32)
            position += 32
            require(storedHeaderHash.contentEquals(JvmCrypto.sha256(header.rawHeader))) {
                "KDBX4 header hash mismatch"
            }
            val storedHeaderHmac = readBytes(bytes, position, 32)
            position += 32
            val headerHmacKey = JvmCrypto.sha512((-1L).uInt64LeBytes(), keys.hmacKey)
            val expectedHeaderHmac = JvmCrypto.hmacSha256(headerHmacKey, header.rawHeader)
            require(storedHeaderHmac.contentEquals(expectedHeaderHmac)) {
                "KDBX4 header HMAC mismatch"
            }
            // The cipher stream is continuous; the HMAC blocks only split the ciphertext.
            val cipherText = readHmacBlocks(bytes, position, keys)
            decryptBytes(header, keys.finalKey, cipherText)
        } else {
            val cipherText = bytes.copyOfRange(header.payloadOffset, bytes.size)
            val plainText = decryptBytes(header, keys.finalKey, cipherText, twofishNoPadding = true)
            require(plainText.size >= 32) { "KDBX3 payload is too short" }
            require(readBytes(plainText, 0, 32).contentEquals(header.streamStartBytes)) {
                "KDBX3 stream start bytes mismatch"
            }
            parseHashedBlocks(plainText, 32)
        }

        val uncompressed = when (header.compression) {
            0L -> payload
            1L -> GZIPInputStream(payload.inputStream()).use { it.readBytes() }
            else -> error("Unsupported compression flag ${header.compression}")
        }
        return if (header.majorVersion >= 4) {
            val (innerHeader, xml) = splitInnerHeader(uncompressed)
            DecryptedKdbx(header, innerHeader, xml)
        } else {
            DecryptedKdbx(header, ByteArray(0), uncompressed)
        }
    }

    fun encrypt(decrypted: DecryptedKdbx, credential: KdbxCredential): ByteArray {
        // Spike-only round trip: production saves must rotate the IV and master seed.
        val header = decrypted.header
        val keys = deriveKeys(header, credential)
        val payload = if (header.majorVersion >= 4) {
            decrypted.innerHeader + decrypted.xml
        } else {
            decrypted.xml
        }
        val compressed = when (header.compression) {
            0L -> payload
            1L -> ByteArrayOutputStream().also { output ->
                GZIPOutputStream(output).use { it.write(payload) }
            }.toByteArray()
            else -> error("Unsupported compression flag ${header.compression}")
        }
        val blockStream = if (header.majorVersion >= 4) {
            // KeePass/KeePassXC encrypt the payload continuously, then split the
            // ciphertext into 1 MiB HMAC blocks.
            val cipherText = JvmCrypto.cipher(
                header.cipher,
                Cipher.ENCRYPT_MODE,
                keys.finalKey,
                header.encryptionIv
            ).doFinal(compressed)
            buildHmacBlocks(cipherText, keys.hmacKey)
        } else {
            val plain = ByteArrayOutputStream().also { output ->
                output.write(header.streamStartBytes)
                output.write(buildHashedBlocks(compressed))
            }.toByteArray()
            JvmCrypto.cipher(
                header.cipher,
                Cipher.ENCRYPT_MODE,
                keys.finalKey,
                header.encryptionIv
            ).doFinal(plain)
        }
        return ByteArrayOutputStream().also { output ->
            output.write(header.rawHeader)
            if (header.majorVersion >= 4) {
                output.write(JvmCrypto.sha256(header.rawHeader))
                val headerHmacKey = JvmCrypto.sha512((-1L).uInt64LeBytes(), keys.hmacKey)
                output.write(JvmCrypto.hmacSha256(headerHmacKey, header.rawHeader))
            }
            output.write(blockStream)
        }.toByteArray()
    }

    private fun deriveKeys(header: KdbxHeader, credential: KdbxCredential): DerivedKeys {
        val masterKey = compositeMasterKey(credential)
        val transformed = if (header.majorVersion < 4) {
            JvmCrypto.aesKdf(header.transformSeed!!, masterKey, header.transformRounds!!)
        } else {
            val kdfUuid = header.kdfUuid ?: error("Missing KDF UUID")
            when (kdfUuid.hex()) {
                AES_KDF_UUID -> {
                    val seed = header.kdfParameters.getValue("S").bytes
                    val rounds = header.kdfParameters.getValue("R").uint64()
                    JvmCrypto.aesKdf(seed, masterKey, rounds)
                }
                ARGON2D_UUID, ARGON2ID_UUID -> {
                    val parameters = header.kdfParameters
                    val salt = parameters.getValue("S").bytes
                    val parallelism = parameters.getValue("P").uint32().toInt()
                    val memoryKiB = (parameters.getValue("M").uint64() / 1024L).toInt()
                    val iterations = parameters.getValue("I").uint64().toInt()
                    val version = parameters.getValue("V").uint32().toInt()
                    val type = if (kdfUuid.hex() == ARGON2D_UUID) Argon2Type.D else Argon2Type.ID
                    JvmCrypto.argon2(type, masterKey, salt, parallelism, memoryKiB, iterations, version)
                }
                else -> error("Unsupported KDF UUID ${header.kdfUuid?.hex()}")
            }
        }
        val composite = header.masterSeed + transformed
        transformed.fill(0)
        masterKey.fill(0)
        return DerivedKeys(
            finalKey = JvmCrypto.sha256(composite),
            hmacKey = JvmCrypto.sha512(composite, byteArrayOf(1))
        ).also { composite.fill(0) }
    }

    private fun compositeMasterKey(credential: KdbxCredential): ByteArray {
        val passwordKey = JvmCrypto.sha256(credential.password.toByteArray(StandardCharsets.UTF_8))
        val keyFileKey = credential.keyFileData?.let { data ->
            when {
                data.size == 32 -> data.copyOf()
                data.size == 64 -> runCatching { String(data, StandardCharsets.UTF_8).hexBytes() }
                    .getOrNull()?.takeIf { it.size == 32 } ?: JvmCrypto.sha256(data)
                else -> JvmCrypto.sha256(data)
            }
        }
        return JvmCrypto.sha256(passwordKey, keyFileKey).also {
            passwordKey.fill(0)
            keyFileKey?.fill(0)
        }
    }

    private fun decryptBytes(
        header: KdbxHeader,
        key: ByteArray,
        cipherText: ByteArray,
        twofishNoPadding: Boolean = false
    ): ByteArray = JvmCrypto.cipher(
        header.cipher,
        Cipher.DECRYPT_MODE,
        key,
        header.encryptionIv,
        twofishNoPadding
    ).doFinal(cipherText)

    private fun parseHashedBlocks(data: ByteArray, start: Int): ByteArray {
        val output = ByteArrayOutputStream()
        var position = start
        var expectedIndex = 0L
        while (true) {
            require(position + 40 <= data.size) { "Truncated KDBX3 block header" }
            val index = data.uInt32Le(position)
            position += 4
            require(index == expectedIndex) { "Unexpected KDBX3 block index $index" }
            val hash = readBytes(data, position, 32)
            position += 32
            val size = data.uInt32Le(position)
            position += 4
            val block = readBytes(data, position, size)
            position += size.toInt()
            if (size == 0L) {
                require(hash.all { it == 0.toByte() }) { "Invalid KDBX3 end block hash" }
                break
            }
            require(hash.contentEquals(JvmCrypto.sha256(block))) { "KDBX3 block hash mismatch" }
            output.write(block)
            expectedIndex++
        }
        return output.toByteArray()
    }

    private fun readHmacBlocks(
        data: ByteArray,
        start: Int,
        keys: DerivedKeys
    ): ByteArray {
        val output = ByteArrayOutputStream()
        var position = start
        var index = 0L
        while (true) {
            require(position + 36 <= data.size) { "Truncated KDBX4 block header" }
            val storedHmac = readBytes(data, position, 32)
            position += 32
            val size = data.uInt32Le(position)
            position += 4
            val encryptedBlock = readBytes(data, position, size)
            position += size.toInt()
            val indexBytes = index.uInt64LeBytes()
            val sizeBytes = size.uInt32LeBytes()
            val blockKey = JvmCrypto.sha512(indexBytes, keys.hmacKey)
            val expectedHmac = JvmCrypto.hmacSha256(blockKey, indexBytes, sizeBytes, encryptedBlock)
            require(storedHmac.contentEquals(expectedHmac)) { "KDBX4 block HMAC mismatch at $index" }
            if (size == 0L) break
            output.write(encryptedBlock)
            index++
        }
        return output.toByteArray()
    }

    private fun buildHashedBlocks(data: ByteArray): ByteArray {
        val output = ByteArrayOutputStream()
        var index = 0L
        var position = 0
        while (position < data.size) {
            val size = minOf(BLOCK_SIZE, data.size - position)
            val block = data.copyOfRange(position, position + size)
            output.write(index.uInt32LeBytes())
            output.write(JvmCrypto.sha256(block))
            output.write(size.toLong().uInt32LeBytes())
            output.write(block)
            position += size
            index++
        }
        output.write(index.uInt32LeBytes())
        output.write(ByteArray(32))
        output.write(0L.uInt32LeBytes())
        return output.toByteArray()
    }

    private fun buildHmacBlocks(
        data: ByteArray,
        hmacKey: ByteArray
    ): ByteArray {
        val output = ByteArrayOutputStream()
        var index = 0L
        var position = 0
        while (position < data.size) {
            val size = minOf(BLOCK_SIZE, data.size - position)
            val block = data.copyOfRange(position, position + size)
            writeHmacBlock(output, index, size.toLong(), block, hmacKey)
            position += size
            index++
        }
        writeHmacBlock(output, index, 0L, ByteArray(0), hmacKey)
        return output.toByteArray()
    }

    private fun writeHmacBlock(
        output: ByteArrayOutputStream,
        index: Long,
        size: Long,
        block: ByteArray,
        hmacKey: ByteArray
    ) {
        val indexBytes = index.uInt64LeBytes()
        val sizeBytes = size.uInt32LeBytes()
        val blockKey = JvmCrypto.sha512(indexBytes, hmacKey)
        output.write(JvmCrypto.hmacSha256(blockKey, indexBytes, sizeBytes, block))
        output.write(sizeBytes)
        output.write(block)
    }

    private fun splitInnerHeader(data: ByteArray): Pair<ByteArray, ByteArray> {
        var position = 0
        while (true) {
            require(position + 5 <= data.size) { "Truncated KDBX4 inner header" }
            val fieldId = data[position++].toInt()
            val size = data.uInt32Le(position)
            position += 4
            require(position + size <= data.size) { "Truncated KDBX4 inner header field" }
            position += size.toInt()
            if (fieldId == 0) {
                return data.copyOfRange(0, position) to data.copyOfRange(position, data.size)
            }
        }
    }

    private fun readBytes(data: ByteArray, offset: Int, length: Long): ByteArray {
        require(length in 0L..Int.MAX_VALUE.toLong()) { "Invalid length $length" }
        require(offset >= 0 && offset + length <= data.size) { "Unexpected end of data" }
        return data.copyOfRange(offset, offset + length.toInt())
    }

    private data class DerivedKeys(
        val finalKey: ByteArray,
        val hmacKey: ByteArray
    )
}
