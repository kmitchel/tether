package com.kmitchel.tether.terminal

/**
 * Represents a terminal foreground or background color.
 */
sealed interface TerminalColor {
    data object Default : TerminalColor
    data class Indexed(val index: Int) : TerminalColor
    data class Rgb(val r: Int, val g: Int, val b: Int) : TerminalColor
}

/**
 * Color palette and UI chrome colors for a terminal color scheme.
 */
data class TerminalTheme(
    val id: String,
    val displayName: String,
    val background: Int,
    val foreground: Int,
    val cursor: Int,
    val selection: Int,
    val ansi16: IntArray,
) {
    fun resolve(color: TerminalColor, isForeground: Boolean, isBoldBright: Boolean = false): Int {
        return when (color) {
            is TerminalColor.Default -> if (isForeground) foreground else background
            is TerminalColor.Indexed -> {
                val idx = if (isForeground && isBoldBright && color.index in 0..7) {
                    color.index + 8
                } else {
                    color.index
                }
                resolve256(idx)
            }
            is TerminalColor.Rgb -> (0xFF shl 24) or ((color.r and 0xFF) shl 16) or ((color.g and 0xFF) shl 8) or (color.b and 0xFF)
        }
    }

    private fun resolve256(index: Int): Int {
        val i = index.coerceIn(0, 255)
        if (i < 16) return ansi16[i]
        if (i < 232) {
            val c = i - 16
            val r = cubeComponent(c / 36)
            val g = cubeComponent((c / 6) % 6)
            val b = cubeComponent(c % 6)
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        val gray = 8 + (i - 232) * 10
        return (0xFF shl 24) or (gray shl 16) or (gray shl 8) or gray
    }

    private fun cubeComponent(v: Int): Int = if (v == 0) 0 else 55 + v * 40

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is TerminalTheme) return false
        return id == other.id
    }

    override fun hashCode(): Int = id.hashCode()
}

object TerminalThemes {
    val TetherDark = TerminalTheme(
        id = "tether_dark",
        displayName = "Tether Dark",
        background = 0xFF0D1117.toInt(),
        foreground = 0xFFE6EDF3.toInt(),
        cursor = 0xFF58A6FF.toInt(),
        selection = 0x5558A6FF,
        ansi16 = intArrayOf(
            0xFF484F58.toInt(), 0xFFFF7B72.toInt(), 0xFF3FB950.toInt(), 0xFFD29922.toInt(),
            0xFF58A6FF.toInt(), 0xFFBC8CFF.toInt(), 0xFF39C5CF.toInt(), 0xFFB1BAC4.toInt(),
            0xFF6E7681.toInt(), 0xFFFFA198.toInt(), 0xFF56D364.toInt(), 0xFFE3B341.toInt(),
            0xFF79C0FF.toInt(), 0xFFD2A8FF.toInt(), 0xFF56D4DD.toInt(), 0xFFF0F6FC.toInt(),
        ),
    )

    val OledPure = TerminalTheme(
        id = "oled_pure",
        displayName = "OLED Pure",
        background = 0xFF000000.toInt(),
        foreground = 0xFFE5E7EB.toInt(),
        cursor = 0xFF38BDF8.toInt(),
        selection = 0x5538BDF8,
        ansi16 = TetherDark.ansi16,
    )

    val CatppuccinMocha = TerminalTheme(
        id = "catppuccin_mocha",
        displayName = "Catppuccin Mocha",
        background = 0xFF1E1E2E.toInt(),
        foreground = 0xFFCDD6F4.toInt(),
        cursor = 0xFFF5E0DC.toInt(),
        selection = 0x5589B4FA,
        ansi16 = intArrayOf(
            0xFF45475A.toInt(), 0xFFF38BA8.toInt(), 0xFFA6E3A1.toInt(), 0xFFF9E2AF.toInt(),
            0xFF89B4FA.toInt(), 0xFFF5C2E7.toInt(), 0xFF94E2D5.toInt(), 0xFFBAC2DE.toInt(),
            0xFF585B70.toInt(), 0xFFF38BA8.toInt(), 0xFFA6E3A1.toInt(), 0xFFF9E2AF.toInt(),
            0xFF89B4FA.toInt(), 0xFFF5C2E7.toInt(), 0xFF94E2D5.toInt(), 0xFFA6ADC8.toInt(),
        ),
    )

    val Dracula = TerminalTheme(
        id = "dracula",
        displayName = "Dracula",
        background = 0xFF282A36.toInt(),
        foreground = 0xFFF8F8F2.toInt(),
        cursor = 0xFFF8F8F2.toInt(),
        selection = 0x5544475A,
        ansi16 = intArrayOf(
            0xFF21222C.toInt(), 0xFFFF5555.toInt(), 0xFF50FA7B.toInt(), 0xFFF1FA8C.toInt(),
            0xFFBD93F9.toInt(), 0xFFFF79C6.toInt(), 0xFF8BE9FD.toInt(), 0xFFF8F8F2.toInt(),
            0xFF6272A4.toInt(), 0xFFFF6E6E.toInt(), 0xFF69FF94.toInt(), 0xFFFFFFA5.toInt(),
            0xFFD6ACFF.toInt(), 0xFFFF92DF.toInt(), 0xFFA4FFFF.toInt(), 0xFFFFFFFF.toInt(),
        ),
    )

    val Nord = TerminalTheme(
        id = "nord",
        displayName = "Nord",
        background = 0xFF2E3440.toInt(),
        foreground = 0xFFD8DEE9.toInt(),
        cursor = 0xFF88C0D0.toInt(),
        selection = 0x554C566A,
        ansi16 = intArrayOf(
            0xFF3B4252.toInt(), 0xFFBF616A.toInt(), 0xFFA3BE8C.toInt(), 0xFFEBCB8B.toInt(),
            0xFF81A1C1.toInt(), 0xFFB48EAD.toInt(), 0xFF88C0D0.toInt(), 0xFFE5E9F0.toInt(),
            0xFF4C566A.toInt(), 0xFFBF616A.toInt(), 0xFFA3BE8C.toInt(), 0xFFEBCB8B.toInt(),
            0xFF81A1C1.toInt(), 0xFFB48EAD.toInt(), 0xFF8FBCBB.toInt(), 0xFFECEFF4.toInt(),
        ),
    )

    val SolarizedDark = TerminalTheme(
        id = "solarized_dark",
        displayName = "Solarized Dark",
        background = 0xFF002B36.toInt(),
        foreground = 0xFF839496.toInt(),
        cursor = 0xFF93A1A1.toInt(),
        selection = 0x55073642,
        ansi16 = intArrayOf(
            0xFF073642.toInt(), 0xFFDC322F.toInt(), 0xFF859900.toInt(), 0xFFB58900.toInt(),
            0xFF268BD2.toInt(), 0xFFD33682.toInt(), 0xFF2AA198.toInt(), 0xFFEEE8D5.toInt(),
            0xFF002B36.toInt(), 0xFFCB4B16.toInt(), 0xFF586E75.toInt(), 0xFF657B83.toInt(),
            0xFF839496.toInt(), 0xFF6C71C4.toInt(), 0xFF93A1A1.toInt(), 0xFFFDF6E3.toInt(),
        ),
    )

    val all: List<TerminalTheme> = listOf(
        TetherDark,
        OledPure,
        CatppuccinMocha,
        Dracula,
        Nord,
        SolarizedDark,
    )

    fun byId(id: String): TerminalTheme = all.firstOrNull { it.id == id } ?: TetherDark
}
