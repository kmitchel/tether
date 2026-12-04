package com.kmitchel.tether.terminal

/**
 * Streaming UTF-8 + VT100/ANSI/xterm-256color escape sequence parser.
 */
class AnsiParser(
    private val buffer: TerminalBuffer,
    private val onBell: () -> Unit = {},
    private val onTitleChanged: (String) -> Unit = {},
    private val onResponse: (ByteArray) -> Unit = {},
) {
    private enum class State {
        GROUND,
        ESCAPE,
        ESCAPE_INTERMEDIATE,
        CSI_ENTRY,
        OSC_STRING,
        OSC_ESCAPE,
    }

    private var state: State = State.GROUND
    private val csiBuffer = StringBuilder()
    private val oscBuffer = StringBuilder()

    // Streaming UTF-8 decoder state
    private var utf8Expected = 0
    private var utf8CodePoint = 0

    fun feed(bytes: ByteArray, length: Int = bytes.size) {
        for (i in 0 until length) {
            processByte(bytes[i].toInt() and 0xFF)
        }
    }

    fun feed(text: String) {
        feed(text.toByteArray(Charsets.UTF_8))
    }

    private fun processByte(b: Int) {
        if (state == State.GROUND) {
            if (utf8Expected > 0) {
                if ((b and 0xC0) == 0x80) {
                    utf8CodePoint = (utf8CodePoint shl 6) or (b and 0x3F)
                    utf8Expected--
                    if (utf8Expected == 0) {
                        buffer.writeCodePoint(utf8CodePoint)
                    }
                    return
                } else {
                    // Invalid UTF-8 continuation; reset and process current byte normally
                    utf8Expected = 0
                }
            }
            when {
                b < 0x20 -> handleC0(b)
                b == 0x7F -> { /* DEL ignored */ }
                b < 0x80 -> buffer.writeCodePoint(b)
                (b and 0xE0) == 0xC0 -> {
                    utf8CodePoint = b and 0x1F
                    utf8Expected = 1
                }
                (b and 0xF0) == 0xE0 -> {
                    utf8CodePoint = b and 0x0F
                    utf8Expected = 2
                }
                (b and 0xF8) == 0xF0 -> {
                    utf8CodePoint = b and 0x07
                    utf8Expected = 3
                }
                else -> { /* Invalid leading byte */ }
            }
            return
        }

        // Inside escape / CSI / OSC state
        when (state) {
            State.ESCAPE -> handleEscape(b)
            State.ESCAPE_INTERMEDIATE -> {
                // Consume one intermediate/final byte (e.g. ESC ( B)
                if (b in 0x30..0x7E) {
                    state = State.GROUND
                }
            }
            State.CSI_ENTRY -> handleCsiByte(b)
            State.OSC_STRING -> {
                when (b) {
                    0x07 -> {
                        finishOsc()
                        state = State.GROUND
                    }
                    0x1B -> state = State.OSC_ESCAPE
                    else -> if (oscBuffer.length < 2048) oscBuffer.append(b.toChar())
                }
            }
            State.OSC_ESCAPE -> {
                if (b == '\\'.code) {
                    finishOsc()
                    state = State.GROUND
                } else {
                    state = State.ESCAPE
                    handleEscape(b)
                }
            }
            State.GROUND -> Unit
        }
    }

    private fun handleC0(b: Int) {
        when (b) {
            0x07 -> onBell()
            0x08 -> buffer.backspace()
            0x09 -> buffer.tab()
            0x0A, 0x0B, 0x0C -> buffer.lineFeed()
            0x0D -> buffer.carriageReturn()
            0x1B -> state = State.ESCAPE
        }
    }

    private fun handleEscape(b: Int) {
        when (b) {
            '['.code -> {
                csiBuffer.clear()
                state = State.CSI_ENTRY
            }
            ']'.code -> {
                oscBuffer.clear()
                state = State.OSC_STRING
            }
            '7'.code -> {
                buffer.saveCursor()
                state = State.GROUND
            }
            '8'.code -> {
                buffer.restoreCursor()
                state = State.GROUND
            }
            'D'.code -> {
                buffer.lineFeed()
                state = State.GROUND
            }
            'E'.code -> {
                buffer.carriageReturn()
                buffer.lineFeed()
                state = State.GROUND
            }
            'M'.code -> {
                buffer.reverseIndex()
                state = State.GROUND
            }
            'c'.code -> {
                buffer.reset()
                state = State.GROUND
            }
            '('.code, ')'.code, '*'.code, '+'.code, '#'.code -> {
                state = State.ESCAPE_INTERMEDIATE
            }
            '='.code, '>'.code -> {
                state = State.GROUND
            }
            0x1B -> state = State.ESCAPE
            else -> state = State.GROUND
        }
    }

    private fun handleCsiByte(b: Int) {
        if (b == 0x1B) {
            state = State.ESCAPE
            return
        }
        if (b < 0x20) {
            handleC0(b)
            return
        }
        if (b in 0x40..0x7E) {
            executeCsi(csiBuffer.toString(), b.toChar())
            state = State.GROUND
        } else {
            if (csiBuffer.length < 256) {
                csiBuffer.append(b.toChar())
            }
        }
    }

    private fun executeCsi(rawParams: String, finalChar: Char) {
        val isPrivate = rawParams.startsWith("?")
        val cleanParams = if (isPrivate) rawParams.substring(1) else rawParams
        val params = if (cleanParams.isEmpty()) {
            emptyList()
        } else {
            cleanParams.split(';').map { it.toIntOrNull() ?: 0 }
        }

        fun p(index: Int, default: Int): Int {
            val v = params.getOrNull(index) ?: return default
            return if (v == 0) default else v
        }

        if (isPrivate) {
            when (finalChar) {
                'h', 'l' -> {
                    val enable = finalChar == 'h'
                    for (mode in params) {
                        when (mode) {
                            1 -> buffer.applicationCursorKeys = enable
                            7 -> buffer.autoWrapMode = enable
                            25 -> buffer.cursorVisible = enable
                            47, 1047, 1049 -> buffer.useAlternateScreen(enable)
                            2004 -> buffer.bracketedPaste = enable
                        }
                    }
                }
            }
            return
        }

        when (finalChar) {
            'A' -> buffer.moveCursor(-p(0, 1), 0)
            'B' -> buffer.moveCursor(p(0, 1), 0)
            'C' -> buffer.moveCursor(0, p(0, 1))
            'D' -> buffer.moveCursor(0, -p(0, 1))
            'E' -> {
                buffer.moveCursor(p(0, 1), 0)
                buffer.carriageReturn()
            }
            'F' -> {
                buffer.moveCursor(-p(0, 1), 0)
                buffer.carriageReturn()
            }
            'G' -> buffer.setCursor(buffer.cursorRow, p(0, 1) - 1)
            'H', 'f' -> buffer.setCursor(p(0, 1) - 1, p(1, 1) - 1)
            'J' -> buffer.eraseInDisplay(params.firstOrNull() ?: 0)
            'K' -> buffer.eraseInLine(params.firstOrNull() ?: 0)
            'L' -> buffer.insertLines(p(0, 1))
            'M' -> buffer.deleteLines(p(0, 1))
            'P' -> buffer.deleteCharacters(p(0, 1))
            'S' -> buffer.scrollUp(p(0, 1))
            'T' -> buffer.scrollDown(p(0, 1))
            'X' -> buffer.eraseCharacters(p(0, 1))
            '@' -> buffer.insertCharacters(p(0, 1))
            'd' -> buffer.setCursor(p(0, 1) - 1, buffer.cursorCol)
            'm' -> applySgr(if (params.isEmpty()) listOf(0) else params)
            'n' -> {
                when (params.firstOrNull() ?: 0) {
                    5 -> onResponse("\u001B[0n".toByteArray(Charsets.US_ASCII))
                    6 -> {
                        val row = buffer.cursorRow + 1
                        val col = buffer.cursorCol + 1
                        onResponse("\u001B[${row};${col}R".toByteArray(Charsets.US_ASCII))
                    }
                }
            }
            'r' -> {
                val top = p(0, 1) - 1
                val bottom = if (params.size >= 2) p(1, buffer.rows) - 1 else buffer.rows - 1
                buffer.setScrollRegion(top, bottom)
            }
            's' -> buffer.saveCursor()
            'u' -> buffer.restoreCursor()
        }
    }

    private fun applySgr(params: List<Int>) {
        var i = 0
        while (i < params.size) {
            when (val code = params[i]) {
                0 -> {
                    buffer.currentFg = TerminalColor.Default
                    buffer.currentBg = TerminalColor.Default
                    buffer.currentStyle = TextStyleFlags.NONE
                }
                1 -> buffer.currentStyle = buffer.currentStyle or TextStyleFlags.BOLD
                2 -> buffer.currentStyle = buffer.currentStyle or TextStyleFlags.DIM
                3 -> buffer.currentStyle = buffer.currentStyle or TextStyleFlags.ITALIC
                4 -> buffer.currentStyle = buffer.currentStyle or TextStyleFlags.UNDERLINE
                5, 6 -> buffer.currentStyle = buffer.currentStyle or TextStyleFlags.BLINK
                7 -> buffer.currentStyle = buffer.currentStyle or TextStyleFlags.INVERSE
                9 -> buffer.currentStyle = buffer.currentStyle or TextStyleFlags.STRIKETHROUGH
                21, 22 -> buffer.currentStyle = buffer.currentStyle and (TextStyleFlags.BOLD or TextStyleFlags.DIM).inv()
                23 -> buffer.currentStyle = buffer.currentStyle and TextStyleFlags.ITALIC.inv()
                24 -> buffer.currentStyle = buffer.currentStyle and TextStyleFlags.UNDERLINE.inv()
                25 -> buffer.currentStyle = buffer.currentStyle and TextStyleFlags.BLINK.inv()
                27 -> buffer.currentStyle = buffer.currentStyle and TextStyleFlags.INVERSE.inv()
                29 -> buffer.currentStyle = buffer.currentStyle and TextStyleFlags.STRIKETHROUGH.inv()
                in 30..37 -> buffer.currentFg = TerminalColor.Indexed(code - 30)
                38 -> {
                    val (color, consumed) = parseExtendedColor(params, i + 1)
                    if (color != null) buffer.currentFg = color
                    i += consumed
                }
                39 -> buffer.currentFg = TerminalColor.Default
                in 40..47 -> buffer.currentBg = TerminalColor.Indexed(code - 40)
                48 -> {
                    val (color, consumed) = parseExtendedColor(params, i + 1)
                    if (color != null) buffer.currentBg = color
                    i += consumed
                }
                49 -> buffer.currentBg = TerminalColor.Default
                in 90..97 -> buffer.currentFg = TerminalColor.Indexed(code - 90 + 8)
                in 100..107 -> buffer.currentBg = TerminalColor.Indexed(code - 100 + 8)
            }
            i++
        }
    }

    private fun parseExtendedColor(params: List<Int>, startIndex: Int): Pair<TerminalColor?, Int> {
        val mode = params.getOrNull(startIndex) ?: return null to 0
        return when (mode) {
            5 -> {
                val idx = params.getOrNull(startIndex + 1) ?: return null to 1
                TerminalColor.Indexed(idx.coerceIn(0, 255)) to 2
            }
            2 -> {
                val r = params.getOrNull(startIndex + 1) ?: return null to 1
                val g = params.getOrNull(startIndex + 2) ?: return null to 2
                val b = params.getOrNull(startIndex + 3) ?: return null to 3
                TerminalColor.Rgb(r.coerceIn(0, 255), g.coerceIn(0, 255), b.coerceIn(0, 255)) to 4
            }
            else -> null to 0
        }
    }

    private fun finishOsc() {
        val raw = oscBuffer.toString()
        val sep = raw.indexOf(';')
        if (sep > 0) {
            val code = raw.substring(0, sep).toIntOrNull()
            if (code == 0 || code == 2) {
                val newTitle = raw.substring(sep + 1)
                buffer.title = newTitle
                onTitleChanged(newTitle)
            }
        }
    }
}
