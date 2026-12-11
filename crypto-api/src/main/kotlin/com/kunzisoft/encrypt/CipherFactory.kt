package com.kunzisoft.encrypt

import java.security.InvalidAlgorithmParameterException
import java.security.InvalidKeyException
import java.security.NoSuchAlgorithmException
import javax.crypto.Cipher
import javax.crypto.NoSuchPaddingException

object CipherFactory {

    @Throws(
        NoSuchAlgorithmException::class,
        NoSuchPaddingException::class,
        InvalidKeyException::class,
        InvalidAlgorithmParameterException::class
    )
    fun getAES(opmode: Int, key: ByteArray, iv: ByteArray): Cipher =
        CryptoRegistry.provider.getAES(opmode, key, iv)

    @Throws(
        NoSuchAlgorithmException::class,
        NoSuchPaddingException::class,
        InvalidKeyException::class,
        InvalidAlgorithmParameterException::class
    )
    fun getTwofish(
        opmode: Int,
        key: ByteArray,
        iv: ByteArray,
        forceCompatibility: Boolean = false
    ): Cipher = CryptoRegistry.provider.getTwofish(opmode, key, iv, forceCompatibility)

    @Throws(
        NoSuchAlgorithmException::class,
        NoSuchPaddingException::class,
        InvalidKeyException::class,
        InvalidAlgorithmParameterException::class
    )
    fun getChacha20(opmode: Int, key: ByteArray, iv: ByteArray): Cipher =
        CryptoRegistry.provider.getChacha20(opmode, key, iv)
}
