package com.kunzisoft.encrypt.aes

import com.kunzisoft.encrypt.CryptoRegistry
import java.io.IOException

object AESTransformer {

    @Throws(IOException::class)
    fun transformKey(seed: ByteArray?, key: ByteArray?, rounds: ULong?): ByteArray {
        if (rounds == null || seed == null || key == null) {
            throw IOException("Invalid AES-KDF parameters")
        }
        return CryptoRegistry.provider.transformAesKey(seed, key, rounds)
    }

    @Throws(IOException::class)
    fun transformKeyInJVM(seed: ByteArray?, key: ByteArray?, rounds: ULong?): ByteArray =
        transformKey(seed, key, rounds)
}
