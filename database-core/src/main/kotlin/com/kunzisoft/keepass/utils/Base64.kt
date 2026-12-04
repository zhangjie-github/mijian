package com.kunzisoft.keepass.utils

import java.util.Base64 as JvmBase64

object Base64 {
    const val DEFAULT = 0
    const val NO_WRAP = 2
    const val NO_PADDING = 1
    const val URL_SAFE = 8

    fun encode(data: ByteArray, flags: Int = NO_WRAP): ByteArray {
        val encoder = if (flags and URL_SAFE != 0) JvmBase64.getUrlEncoder() else JvmBase64.getEncoder()
        val configured = if (flags and NO_PADDING != 0) encoder.withoutPadding() else encoder
        return configured.encode(data)
    }

    fun decode(data: ByteArray, flags: Int = NO_WRAP): ByteArray {
        val decoder = if (flags and URL_SAFE != 0) JvmBase64.getUrlDecoder() else JvmBase64.getDecoder()
        return decoder.decode(data)
    }

    fun decode(data: String, flags: Int = NO_WRAP): ByteArray = decode(data.toByteArray(Charsets.US_ASCII), flags)
}
