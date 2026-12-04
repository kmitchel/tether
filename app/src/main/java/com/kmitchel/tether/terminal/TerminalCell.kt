package com.kmitchel.tether.terminal

/**
 * Attribute flags packed into an Int bitmask per [TerminalCell].
 */
object TextStyleFlags {
    const val NONE = 0
    const val BOLD = 1 shl 0
    const val DIM = 1 shl 1
    const val ITALIC = 1 shl 2
    const val UNDERLINE = 1 shl 3
    const val BLINK = 1 shl 4
    const val INVERSE = 1 shl 5
    const val STRIKETHROUGH = 1 shl 6
    const val WIDE_CONTINUATION = 1 shl 7
}

/**
 * Immutable cell in the terminal grid.
 */
data class TerminalCell(
    val codePoint: Int = ' '.code,
    val fg: TerminalColor = TerminalColor.Default,
    val bg: TerminalColor = TerminalColor.Default,
    val style: Int = TextStyleFlags.NONE,
) {
    fun isEmpty(): Boolean = codePoint == ' '.code && fg == TerminalColor.Default && bg == TerminalColor.Default && style == TextStyleFlags.NONE

    companion object {
        val BLANK = TerminalCell()
    }
}

enum class CursorStyle {
    BLOCK,
    BAR,
    UNDERLINE,
}
