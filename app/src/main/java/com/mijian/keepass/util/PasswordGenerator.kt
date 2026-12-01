package com.mijian.keepass.util

import java.security.SecureRandom
import kotlin.math.ln

data class PasswordOptions(
    val length: Int = 20,
    val uppercase: Boolean = true,
    val lowercase: Boolean = true,
    val digits: Boolean = true,
    val symbols: Boolean = true,
    val avoidAmbiguous: Boolean = true
)

object PasswordGenerator {

    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#$%^&*()-_=+[]{};:,.<>?/~"
    private const val AMBIGUOUS = "0O1lI|`'\""

    private val random = SecureRandom()

    fun generate(options: PasswordOptions): String {
        val sets = mutableListOf<String>()
        if (options.lowercase) sets += LOWER
        if (options.uppercase) sets += UPPER
        if (options.digits) sets += DIGITS
        if (options.symbols) sets += SYMBOLS
        if (sets.isEmpty()) sets += LOWER

        val cleanedSets = sets.map { set ->
            if (options.avoidAmbiguous) set.filterNot { it in AMBIGUOUS } else set
        }.filter { it.isNotEmpty() }

        val pool = cleanedSets.joinToString("")
        val length = options.length.coerceAtLeast(cleanedSets.size)
        val chars = CharArray(length)

        cleanedSets.forEachIndexed { index, set ->
            chars[index] = set[random.nextInt(set.length)]
        }
        for (i in cleanedSets.size until length) {
            chars[i] = pool[random.nextInt(pool.length)]
        }

        for (i in chars.indices.reversed()) {
            val j = random.nextInt(i + 1)
            val tmp = chars[i]
            chars[i] = chars[j]
            chars[j] = tmp
        }
        return String(chars)
    }

    fun poolSize(options: PasswordOptions): Int {
        var size = 0
        if (options.lowercase) size += LOWER.length
        if (options.uppercase) size += UPPER.length
        if (options.digits) size += DIGITS.length
        if (options.symbols) size += SYMBOLS.length
        if (options.avoidAmbiguous) size -= 10
        return size.coerceAtLeast(1)
    }

    fun entropyBits(options: PasswordOptions): Double {
        return options.length * (ln(poolSize(options).toDouble()) / ln(2.0))
    }

    fun strengthLabel(options: PasswordOptions): String {
        val bits = entropyBits(options)
        return when {
            bits >= 120 -> "极强"
            bits >= 80 -> "强"
            bits >= 55 -> "中等"
            else -> "较弱"
        }
    }

    fun strengthProgress(options: PasswordOptions): Float {
        return (entropyBits(options) / 128.0).coerceIn(0.05, 1.0).toFloat()
    }
}
