package com.kmitchel.tether.terminal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AnsiParserTest {

    @Test
    fun `parses basic text, newline, and carriage return`() {
        val buf = TerminalBuffer(20, 5)
        val parser = AnsiParser(buf)
        parser.feed("hello\r\nworld")

        val snap = buf.snapshot()
        assertEquals("hello", buf.getText(0, 0, 0, 19))
        assertEquals("world", buf.getText(1, 0, 1, 19))
        assertEquals(1, snap.cursorRow)
        assertEquals(5, snap.cursorCol)
    }

    @Test
    fun `parses SGR 16, 256, and 24-bit RGB colors and styles`() {
        val buf = TerminalBuffer(40, 5)
        val parser = AnsiParser(buf)
        parser.feed("\u001B[1;31mR\u001B[38;5;208mO\u001B[38;2;10;20;30;48;2;40;50;60mT\u001B[0mN")

        val line = buf.snapshot().lines[0]
        assertEquals('R'.code, line[0].codePoint)
        assertEquals(TerminalColor.Indexed(1), line[0].fg)
        assertTrue((line[0].style and TextStyleFlags.BOLD) != 0)

        assertEquals('O'.code, line[1].codePoint)
        assertEquals(TerminalColor.Indexed(208), line[1].fg)

        assertEquals('T'.code, line[2].codePoint)
        assertEquals(TerminalColor.Rgb(10, 20, 30), line[2].fg)
        assertEquals(TerminalColor.Rgb(40, 50, 60), line[2].bg)

        assertEquals('N'.code, line[3].codePoint)
        assertEquals(TerminalColor.Default, line[3].fg)
        assertEquals(TerminalColor.Default, line[3].bg)
        assertEquals(TextStyleFlags.NONE, line[3].style)
    }

    @Test
    fun `switches to alternate screen and restores primary screen`() {
        val buf = TerminalBuffer(20, 5)
        val parser = AnsiParser(buf)
        parser.feed("primary")
        parser.feed("\u001B[?1049h")
        assertTrue(buf.isAlternateScreen)
        assertEquals("", buf.getText(0, 0, 0, 19))

        parser.feed("alt")
        assertEquals("alt", buf.getText(0, 0, 0, 19))

        parser.feed("\u001B[?1049l")
        assertFalse(buf.isAlternateScreen)
        assertEquals("primary", buf.getText(0, 0, 0, 19))
    }

    @Test
    fun `handles scroll region and scrollback`() {
        val buf = TerminalBuffer(10, 4, maxScrollback = 50)
        val parser = AnsiParser(buf)
        parser.feed("L1\r\nL2\r\nL3\r\nL4\r\nL5")

        val snap = buf.snapshot()
        assertEquals(1, snap.scrollbackSize)
        assertEquals("L2", buf.getText(0, 0, 0, 9))
        assertEquals("L5", buf.getText(3, 0, 3, 9))

        val scrolled = buf.snapshot(scrollOffset = 1)
        assertEquals('L'.code, scrolled.lines[0][0].codePoint)
        assertEquals('1'.code, scrolled.lines[0][1].codePoint)
    }

    @Test
    fun `handles streaming multibyte UTF-8 across chunk boundaries`() {
        val buf = TerminalBuffer(10, 2)
        val parser = AnsiParser(buf)
        val bytes = "é🚀".toByteArray(Charsets.UTF_8)
        for (b in bytes) {
            parser.feed(byteArrayOf(b))
        }
        assertEquals("é🚀", buf.getText(0, 0, 0, 9))
    }

    @Test
    fun `handles cursor positioning, DSR 6n, and OSC title`() {
        val buf = TerminalBuffer(20, 10)
        val responses = mutableListOf<String>()
        var latestTitle = ""
        val parser = AnsiParser(
            buffer = buf,
            onTitleChanged = { latestTitle = it },
            onResponse = { responses.add(String(it, Charsets.US_ASCII)) },
        )
        parser.feed("\u001B[3;5H\u001B[6n\u001B]0;root@falcon\u0007")
        assertEquals(2, buf.cursorRow)
        assertEquals(4, buf.cursorCol)
        assertEquals(listOf("\u001B[3;5R"), responses)
        assertEquals("root@falcon", latestTitle)
    }
}
