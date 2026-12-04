package com.kunzisoft.keepass.utils

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class Uri private constructor(private val uri: URI) {
    val scheme: String?
        get() = uri.scheme
    val authority: String?
        get() = uri.authority
    val path: String?
        get() = uri.path

    fun getQueryParameter(name: String): String? {
        val query = uri.rawQuery ?: return null
        return query.split('&').firstNotNullOfOrNull { part ->
            val key = part.substringBefore('=')
            if (URLDecoder.decode(key, StandardCharsets.UTF_8.name()) == name) {
                URLDecoder.decode(part.substringAfter('=', ""), StandardCharsets.UTF_8.name())
            } else {
                null
            }
        }
    }

    override fun toString(): String = uri.toString()

    companion object {
        fun parse(value: String): Uri = Uri(URI(value))
        fun encode(value: String): String =
            URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")
    }
}
