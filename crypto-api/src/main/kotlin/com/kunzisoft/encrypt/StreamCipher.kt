package com.kunzisoft.encrypt

/**
 * Stateful stream cipher used for KDBX inner random stream (Salsa20 / ChaCha20).
 */
interface StreamCipher {
    fun processBytes(data: ByteArray): ByteArray
}
