package com.mijian.keepass.core.security

import java.security.SecureRandom
import kotlin.math.ln

/**
 * Generates random passwords with [SecureRandom].
 *
 * Every enabled character class is guaranteed to appear at least once, so the
 * result satisfies typical "must contain upper/lower/digit" site rules.
 */
object PasswordGenerator {

    data class Options(
        val length: Int = 20,
        val useUpper: Boolean = true,
        val useLower: Boolean = true,
        val useDigits: Boolean = true,
        val useSymbols: Boolean = true,
        val avoidAmbiguous: Boolean = true
    )

    private const val UPPER = "ABCDEFGHIJKLMNOPQRSTUVWXYZ"
    private const val LOWER = "abcdefghijklmnopqrstuvwxyz"
    private const val DIGITS = "0123456789"
    private const val SYMBOLS = "!@#\$%^&*()-_=+[]{};:,.?"
    private const val AMBIGUOUS = "Il1O0o"

    private val random = SecureRandom()

    fun generate(options: Options = Options()): String {
        val sets = buildList {
            if (options.useUpper) add(strip(UPPER, options.avoidAmbiguous))
            if (options.useLower) add(strip(LOWER, options.avoidAmbiguous))
            if (options.useDigits) add(strip(DIGITS, options.avoidAmbiguous))
            if (options.useSymbols) add(SYMBOLS)
        }.filter { it.isNotEmpty() }

        require(sets.isNotEmpty()) { "至少需要选择一种字符类型" }

        val length = options.length.coerceAtLeast(sets.size)
        val chars = ArrayList<Char>(length)
        sets.forEach { set -> chars += set[random.nextInt(set.length)] }

        val pool = sets.joinToString("")
        while (chars.size < length) {
            chars += pool[random.nextInt(pool.length)]
        }

        shuffle(chars)
        return String(chars.toCharArray())
    }

    private fun strip(source: String, avoidAmbiguous: Boolean): String =
        if (avoidAmbiguous) source.filterNot { it in AMBIGUOUS } else source

    /** Number of distinct characters a generated password can draw from. */
    fun poolSize(options: Options): Int {
        var size = 0
        if (options.useUpper) size += strip(UPPER, options.avoidAmbiguous).length
        if (options.useLower) size += strip(LOWER, options.avoidAmbiguous).length
        if (options.useDigits) size += strip(DIGITS, options.avoidAmbiguous).length
        if (options.useSymbols) size += strip(SYMBOLS, options.avoidAmbiguous).length
        return size.coerceAtLeast(1)
    }

    fun entropyBits(options: Options): Double =
        options.length * (ln(poolSize(options).toDouble()) / ln(2.0))

    fun strengthLabel(options: Options): String = when {
        entropyBits(options) >= 120 -> "极强"
        entropyBits(options) >= 80 -> "强"
        entropyBits(options) >= 55 -> "中等"
        else -> "较弱"
    }

    /** 0f..1f, ready for a progress bar. */
    fun strengthProgress(options: Options): Float =
        (entropyBits(options) / 128.0).coerceIn(0.05, 1.0).toFloat()

    private fun shuffle(chars: MutableList<Char>) {
        for (index in chars.indices.reversed()) {
            val swapWith = random.nextInt(index + 1)
            val current = chars[index]
            chars[index] = chars[swapWith]
            chars[swapWith] = current
        }
    }
}
