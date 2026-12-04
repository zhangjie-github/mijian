package com.kunzisoft.keepass.utils

object Color {
    const val BLACK: Int = 0xFF000000.toInt()

    fun rgb(red: Int, green: Int, blue: Int): Int =
        (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

    fun red(color: Int): Int = (color ushr 16) and 0xFF
    fun green(color: Int): Int = (color ushr 8) and 0xFF
    fun blue(color: Int): Int = color and 0xFF

    /**
     * Parse a color string in the Android "#RRGGBB" or "#AARRGGBB" format.
     */
    fun parseColor(colorString: String): Int {
        if (colorString.isEmpty() || colorString[0] != '#')
            throw IllegalArgumentException("Unknown color")
        val color = colorString.substring(1).toLong(16)
        return when (colorString.length) {
            7 -> (color or 0x00000000FF000000L).toInt()
            9 -> color.toInt()
            else -> throw IllegalArgumentException("Unknown color")
        }
    }
}
