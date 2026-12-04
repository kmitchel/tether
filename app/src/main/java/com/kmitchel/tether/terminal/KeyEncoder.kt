package com.kmitchel.tether.terminal

import android.view.KeyEvent

/**
 * Encodes terminal special keys, text input, and sticky Ctrl/Alt modifiers into xterm byte sequences.
 */
object KeyEncoder {

    enum class SpecialKey {
        ESCAPE,
        TAB,
        ENTER,
        BACKSPACE,
        UP,
        DOWN,
        LEFT,
        RIGHT,
        HOME,
        END,
        PAGE_UP,
        PAGE_DOWN,
        INSERT,
        DELETE,
        F1, F2, F3, F4, F5, F6, F7, F8, F9, F10, F11, F12,
    }

    fun encodeText(text: String, ctrl: Boolean = false, alt: Boolean = false): ByteArray {
        if (text.isEmpty()) return ByteArray(0)
        if (!ctrl && !alt) return text.toByteArray(Charsets.UTF_8)

        val out = ArrayList<Byte>(text.length * 2)
        for (ch in text) {
            if (alt) out.add(0x1B)
            if (ctrl) {
                val mapped = mapCtrlChar(ch)
                if (mapped != null) {
                    out.add(mapped.toByte())
                } else {
                    for (b in ch.toString().toByteArray(Charsets.UTF_8)) out.add(b)
                }
            } else {
                for (b in ch.toString().toByteArray(Charsets.UTF_8)) out.add(b)
            }
        }
        return out.toByteArray()
    }

    fun encodeSpecialKey(
        key: SpecialKey,
        applicationCursorKeys: Boolean = false,
        ctrl: Boolean = false,
        alt: Boolean = false,
    ): ByteArray {
        val prefix = if (alt) "\u001B" else ""
        val seq = when (key) {
            SpecialKey.ESCAPE -> "\u001B"
            SpecialKey.TAB -> if (ctrl) "\u001B[Z" else "\t"
            SpecialKey.ENTER -> "\r"
            SpecialKey.BACKSPACE -> if (ctrl) "\u0008" else "\u007F"
            SpecialKey.UP -> if (applicationCursorKeys && !ctrl && !alt) "\u001BOA" else csiArrow('A', ctrl, alt)
            SpecialKey.DOWN -> if (applicationCursorKeys && !ctrl && !alt) "\u001BOB" else csiArrow('B', ctrl, alt)
            SpecialKey.RIGHT -> if (applicationCursorKeys && !ctrl && !alt) "\u001BOC" else csiArrow('C', ctrl, alt)
            SpecialKey.LEFT -> if (applicationCursorKeys && !ctrl && !alt) "\u001BOD" else csiArrow('D', ctrl, alt)
            SpecialKey.HOME -> if (applicationCursorKeys) "\u001BOH" else "\u001B[H"
            SpecialKey.END -> if (applicationCursorKeys) "\u001BOF" else "\u001B[F"
            SpecialKey.INSERT -> "\u001B[2~"
            SpecialKey.DELETE -> "\u001B[3~"
            SpecialKey.PAGE_UP -> "\u001B[5~"
            SpecialKey.PAGE_DOWN -> "\u001B[6~"
            SpecialKey.F1 -> "\u001BOP"
            SpecialKey.F2 -> "\u001BOQ"
            SpecialKey.F3 -> "\u001BOR"
            SpecialKey.F4 -> "\u001BOS"
            SpecialKey.F5 -> "\u001B[15~"
            SpecialKey.F6 -> "\u001B[17~"
            SpecialKey.F7 -> "\u001B[18~"
            SpecialKey.F8 -> "\u001B[19~"
            SpecialKey.F9 -> "\u001B[20~"
            SpecialKey.F10 -> "\u001B[21~"
            SpecialKey.F11 -> "\u001B[23~"
            SpecialKey.F12 -> "\u001B[24~"
        }
        val full = if (key in setOf(SpecialKey.UP, SpecialKey.DOWN, SpecialKey.LEFT, SpecialKey.RIGHT) && (ctrl || alt)) {
            seq
        } else {
            prefix + seq
        }
        return full.toByteArray(Charsets.US_ASCII)
    }

    fun encodeAndroidKeyEvent(
        keyCode: Int,
        unicodeChar: Int,
        applicationCursorKeys: Boolean,
        ctrl: Boolean,
        alt: Boolean,
    ): ByteArray {
        val special = when (keyCode) {
            KeyEvent.KEYCODE_ESCAPE -> SpecialKey.ESCAPE
            KeyEvent.KEYCODE_TAB -> SpecialKey.TAB
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> SpecialKey.ENTER
            KeyEvent.KEYCODE_DEL -> SpecialKey.BACKSPACE
            KeyEvent.KEYCODE_DPAD_UP -> SpecialKey.UP
            KeyEvent.KEYCODE_DPAD_DOWN -> SpecialKey.DOWN
            KeyEvent.KEYCODE_DPAD_LEFT -> SpecialKey.LEFT
            KeyEvent.KEYCODE_DPAD_RIGHT -> SpecialKey.RIGHT
            KeyEvent.KEYCODE_MOVE_HOME -> SpecialKey.HOME
            KeyEvent.KEYCODE_MOVE_END -> SpecialKey.END
            KeyEvent.KEYCODE_PAGE_UP -> SpecialKey.PAGE_UP
            KeyEvent.KEYCODE_PAGE_DOWN -> SpecialKey.PAGE_DOWN
            KeyEvent.KEYCODE_INSERT -> SpecialKey.INSERT
            KeyEvent.KEYCODE_FORWARD_DEL -> SpecialKey.DELETE
            KeyEvent.KEYCODE_F1 -> SpecialKey.F1
            KeyEvent.KEYCODE_F2 -> SpecialKey.F2
            KeyEvent.KEYCODE_F3 -> SpecialKey.F3
            KeyEvent.KEYCODE_F4 -> SpecialKey.F4
            KeyEvent.KEYCODE_F5 -> SpecialKey.F5
            KeyEvent.KEYCODE_F6 -> SpecialKey.F6
            KeyEvent.KEYCODE_F7 -> SpecialKey.F7
            KeyEvent.KEYCODE_F8 -> SpecialKey.F8
            KeyEvent.KEYCODE_F9 -> SpecialKey.F9
            KeyEvent.KEYCODE_F10 -> SpecialKey.F10
            KeyEvent.KEYCODE_F11 -> SpecialKey.F11
            KeyEvent.KEYCODE_F12 -> SpecialKey.F12
            else -> null
        }
        if (special != null) {
            return encodeSpecialKey(special, applicationCursorKeys, ctrl, alt)
        }
        if (unicodeChar > 0) {
            val ch = unicodeChar.toChar()
            return encodeText(ch.toString(), ctrl = ctrl, alt = alt)
        }
        return ByteArray(0)
    }

    private fun csiArrow(dir: Char, ctrl: Boolean, alt: Boolean): String {
        val mod = 1 + (if (alt) 2 else 0) + (if (ctrl) 4 else 0)
        return if (mod == 1) "\u001B[$dir" else "\u001B[1;${mod}$dir"
    }

    private fun mapCtrlChar(ch: Char): Int? = when (ch) {
        in 'a'..'z' -> ch.code - 'a'.code + 1
        in 'A'..'Z' -> ch.code - 'A'.code + 1
        '@' -> 0x00
        '[' -> 0x1B
        '\\' -> 0x1C
        ']' -> 0x1D
        '^' -> 0x1E
        '_' -> 0x1F
        '?' -> 0x7F
        ' ' -> 0x00
        else -> null
    }
}
