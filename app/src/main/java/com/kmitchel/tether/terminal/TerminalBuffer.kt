package com.kmitchel.tether.terminal

import kotlin.math.max
import kotlin.math.min

/**
 * Snapshot of the visible terminal viewport (or scrolled-back window) for lock-free UI rendering.
 */
data class TerminalSnapshot(
    val cols: Int,
    val rows: Int,
    val lines: List<Array<TerminalCell>>,
    val cursorCol: Int,
    val cursorRow: Int,
    val cursorVisible: Boolean,
    val scrollbackSize: Int,
    val scrollOffset: Int,
    val isAlternateScreen: Boolean,
    val title: String,
    val applicationCursorKeys: Boolean,
    val bracketedPaste: Boolean,
)

/**
 * Mutable VT100/xterm terminal screen buffer with primary + alternate screen,
 * configurable scrollback history, and thread-safe snapshot generation.
 */
class TerminalBuffer(
    initialCols: Int = 80,
    initialRows: Int = 24,
    private val maxScrollback: Int = 5000,
) {
    var cols: Int = initialCols.coerceAtLeast(1)
        private set
    var rows: Int = initialRows.coerceAtLeast(1)
        private set

    var cursorCol: Int = 0
        private set
    var cursorRow: Int = 0
        private set
    var cursorVisible: Boolean = true
    var wrapPending: Boolean = false
        private set

    var currentFg: TerminalColor = TerminalColor.Default
    var currentBg: TerminalColor = TerminalColor.Default
    var currentStyle: Int = TextStyleFlags.NONE

    var applicationCursorKeys: Boolean = false
    var bracketedPaste: Boolean = false
    var autoWrapMode: Boolean = true
    var title: String = ""

    private var scrollTop: Int = 0
    private var scrollBottom: Int = rows - 1

    private var primaryScreen: MutableList<Array<TerminalCell>> = createBlankScreen(cols, rows)
    private var alternateScreen: MutableList<Array<TerminalCell>> = createBlankScreen(cols, rows)
    private var activeScreen: MutableList<Array<TerminalCell>> = primaryScreen
    private val scrollback: ArrayDeque<Array<TerminalCell>> = ArrayDeque()

    var isAlternateScreen: Boolean = false
        private set

    private var savedCursorCol = 0
    private var savedCursorRow = 0
    private var savedFg: TerminalColor = TerminalColor.Default
    private var savedBg: TerminalColor = TerminalColor.Default
    private var savedStyle: Int = TextStyleFlags.NONE

    private var altSavedCursorCol = 0
    private var altSavedCursorRow = 0

    private val lock = Any()

    @Volatile
    var version: Long = 0L
        private set

    private fun createBlankLine(width: Int): Array<TerminalCell> =
        Array(width) { TerminalCell.BLANK }

    private fun createBlankScreen(width: Int, height: Int): MutableList<Array<TerminalCell>> =
        MutableList(height) { createBlankLine(width) }

    fun snapshot(scrollOffset: Int = 0): TerminalSnapshot = synchronized(lock) {
        val clampedOffset = if (isAlternateScreen) 0 else scrollOffset.coerceIn(0, scrollback.size)
        val totalScrollback = if (isAlternateScreen) 0 else scrollback.size
        val resultLines = ArrayList<Array<TerminalCell>>(rows)
        for (r in 0 until rows) {
            val virtualIndex = totalScrollback - clampedOffset + r
            val line = when {
                virtualIndex < 0 -> createBlankLine(cols)
                virtualIndex < totalScrollback -> scrollback[virtualIndex]
                else -> {
                    val screenRow = virtualIndex - totalScrollback
                    if (screenRow in 0 until activeScreen.size) activeScreen[screenRow] else createBlankLine(cols)
                }
            }
            resultLines.add(line.copyOf())
        }
        val visibleCursorRow = cursorRow + clampedOffset
        TerminalSnapshot(
            cols = cols,
            rows = rows,
            lines = resultLines,
            cursorCol = cursorCol.coerceIn(0, cols - 1),
            cursorRow = visibleCursorRow,
            cursorVisible = cursorVisible && clampedOffset == 0,
            scrollbackSize = totalScrollback,
            scrollOffset = clampedOffset,
            isAlternateScreen = isAlternateScreen,
            title = title,
            applicationCursorKeys = applicationCursorKeys,
            bracketedPaste = bracketedPaste,
        )
    }

    fun writeCodePoint(cp: Int): Unit = synchronized(lock) {
        if (cp < 0x20 || cp == 0x7F) return
        val isWide = isWideCodePoint(cp)
        if (wrapPending) {
            if (autoWrapMode) {
                cursorCol = 0
                lineFeedInternal()
            }
            wrapPending = false
        }
        if (isWide && cursorCol >= cols - 1 && cols > 1) {
            if (autoWrapMode) {
                activeScreen[cursorRow][cursorCol] = TerminalCell.BLANK
                cursorCol = 0
                lineFeedInternal()
            } else {
                cursorCol = cols - 2
            }
        }
        val cell = TerminalCell(
            codePoint = cp,
            fg = currentFg,
            bg = currentBg,
            style = currentStyle,
        )
        activeScreen[cursorRow][cursorCol] = cell
        if (isWide && cursorCol + 1 < cols) {
            activeScreen[cursorRow][cursorCol + 1] = TerminalCell(
                codePoint = ' '.code,
                fg = currentFg,
                bg = currentBg,
                style = currentStyle or TextStyleFlags.WIDE_CONTINUATION,
            )
            if (cursorCol + 2 < cols) {
                cursorCol += 2
            } else {
                cursorCol = cols - 1
                wrapPending = true
            }
        } else {
            if (cursorCol + 1 < cols) {
                cursorCol++
            } else {
                wrapPending = true
            }
        }
        version++
    }

    fun carriageReturn() = synchronized(lock) {
        cursorCol = 0
        wrapPending = false
        version++
    }

    fun backspace() = synchronized(lock) {
        wrapPending = false
        if (cursorCol > 0) {
            cursorCol--
        }
        version++
    }

    fun tab() = synchronized(lock) {
        wrapPending = false
        val nextTab = ((cursorCol / 8) + 1) * 8
        cursorCol = min(nextTab, cols - 1)
        version++
    }

    fun lineFeed() = synchronized(lock) {
        wrapPending = false
        lineFeedInternal()
        version++
    }

    fun reverseIndex() = synchronized(lock) {
        wrapPending = false
        if (cursorRow == scrollTop) {
            scrollDownInternal(scrollTop, scrollBottom, 1)
        } else if (cursorRow > 0) {
            cursorRow--
        }
        version++
    }

    private fun lineFeedInternal() {
        if (cursorRow == scrollBottom) {
            scrollUpInternal(scrollTop, scrollBottom, 1)
        } else if (cursorRow < rows - 1) {
            cursorRow++
        }
    }

    fun scrollUp(lines: Int) = synchronized(lock) {
        scrollUpInternal(scrollTop, scrollBottom, lines.coerceAtLeast(1))
        version++
    }

    fun scrollDown(lines: Int) = synchronized(lock) {
        scrollDownInternal(scrollTop, scrollBottom, lines.coerceAtLeast(1))
        version++
    }

    private fun scrollUpInternal(top: Int, bottom: Int, count: Int) {
        val n = count.coerceIn(1, bottom - top + 1)
        for (i in 0 until n) {
            val removed = activeScreen.removeAt(top)
            if (!isAlternateScreen && top == 0 && maxScrollback > 0) {
                if (scrollback.size >= maxScrollback) {
                    scrollback.removeFirst()
                }
                scrollback.addLast(removed)
            }
            activeScreen.add(bottom, createBlankLine(cols))
        }
    }

    private fun scrollDownInternal(top: Int, bottom: Int, count: Int) {
        val n = count.coerceIn(1, bottom - top + 1)
        for (i in 0 until n) {
            activeScreen.removeAt(bottom)
            activeScreen.add(top, createBlankLine(cols))
        }
    }

    fun setCursor(row: Int, col: Int) = synchronized(lock) {
        wrapPending = false
        cursorRow = row.coerceIn(0, rows - 1)
        cursorCol = col.coerceIn(0, cols - 1)
        version++
    }

    fun moveCursor(dRow: Int, dCol: Int) = synchronized(lock) {
        wrapPending = false
        cursorRow = (cursorRow + dRow).coerceIn(0, rows - 1)
        cursorCol = (cursorCol + dCol).coerceIn(0, cols - 1)
        version++
    }

    fun setScrollRegion(top: Int, bottom: Int) = synchronized(lock) {
        val t = top.coerceIn(0, rows - 1)
        val b = bottom.coerceIn(0, rows - 1)
        if (t < b) {
            scrollTop = t
            scrollBottom = b
        } else {
            scrollTop = 0
            scrollBottom = rows - 1
        }
        cursorRow = 0
        cursorCol = 0
        wrapPending = false
        version++
    }

    fun eraseInDisplay(mode: Int) = synchronized(lock) {
        wrapPending = false
        val blank = blankWithCurrentBg()
        when (mode) {
            0 -> { // Cursor to end
                for (c in cursorCol until cols) activeScreen[cursorRow][c] = blank
                for (r in (cursorRow + 1) until rows) {
                    activeScreen[r].fill(blank)
                }
            }
            1 -> { // Start to cursor
                for (r in 0 until cursorRow) {
                    activeScreen[r].fill(blank)
                }
                for (c in 0..cursorCol) activeScreen[cursorRow][c] = blank
            }
            2, 3 -> { // Entire screen
                for (r in 0 until rows) {
                    activeScreen[r].fill(blank)
                }
                if (mode == 3 && !isAlternateScreen) {
                    scrollback.clear()
                }
            }
        }
        version++
    }

    fun eraseInLine(mode: Int) = synchronized(lock) {
        wrapPending = false
        val blank = blankWithCurrentBg()
        when (mode) {
            0 -> for (c in cursorCol until cols) activeScreen[cursorRow][c] = blank
            1 -> for (c in 0..cursorCol) activeScreen[cursorRow][c] = blank
            2 -> activeScreen[cursorRow].fill(blank)
        }
        version++
    }

    fun eraseCharacters(count: Int) = synchronized(lock) {
        val blank = blankWithCurrentBg()
        val end = min(cols, cursorCol + count.coerceAtLeast(1))
        for (c in cursorCol until end) {
            activeScreen[cursorRow][c] = blank
        }
        version++
    }

    fun insertLines(count: Int) = synchronized(lock) {
        if (cursorRow in scrollTop..scrollBottom) {
            scrollDownInternal(cursorRow, scrollBottom, count.coerceAtLeast(1))
            cursorCol = 0
            wrapPending = false
            version++
        }
    }

    fun deleteLines(count: Int) = synchronized(lock) {
        if (cursorRow in scrollTop..scrollBottom) {
            scrollUpInternal(cursorRow, scrollBottom, count.coerceAtLeast(1))
            cursorCol = 0
            wrapPending = false
            version++
        }
    }

    fun insertCharacters(count: Int) = synchronized(lock) {
        val n = count.coerceIn(1, cols - cursorCol)
        val line = activeScreen[cursorRow]
        for (c in (cols - 1) downTo (cursorCol + n)) {
            line[c] = line[c - n]
        }
        val blank = blankWithCurrentBg()
        for (c in cursorCol until min(cols, cursorCol + n)) {
            line[c] = blank
        }
        version++
    }

    fun deleteCharacters(count: Int) = synchronized(lock) {
        val n = count.coerceIn(1, cols - cursorCol)
        val line = activeScreen[cursorRow]
        for (c in cursorCol until (cols - n)) {
            line[c] = line[c + n]
        }
        val blank = blankWithCurrentBg()
        for (c in (cols - n) until cols) {
            line[c] = blank
        }
        version++
    }

    fun saveCursor() = synchronized(lock) {
        savedCursorCol = cursorCol
        savedCursorRow = cursorRow
        savedFg = currentFg
        savedBg = currentBg
        savedStyle = currentStyle
    }

    fun restoreCursor() = synchronized(lock) {
        cursorCol = savedCursorCol.coerceIn(0, cols - 1)
        cursorRow = savedCursorRow.coerceIn(0, rows - 1)
        currentFg = savedFg
        currentBg = savedBg
        currentStyle = savedStyle
        wrapPending = false
        version++
    }

    fun useAlternateScreen(enable: Boolean): Unit = synchronized(lock) {
        if (enable == isAlternateScreen) return
        if (enable) {
            altSavedCursorCol = cursorCol
            altSavedCursorRow = cursorRow
            alternateScreen = createBlankScreen(cols, rows)
            activeScreen = alternateScreen
            isAlternateScreen = true
            cursorCol = 0
            cursorRow = 0
        } else {
            activeScreen = primaryScreen
            isAlternateScreen = false
            cursorCol = altSavedCursorCol.coerceIn(0, cols - 1)
            cursorRow = altSavedCursorRow.coerceIn(0, rows - 1)
        }
        scrollTop = 0
        scrollBottom = rows - 1
        wrapPending = false
        version++
    }

    fun reset() = synchronized(lock) {
        currentFg = TerminalColor.Default
        currentBg = TerminalColor.Default
        currentStyle = TextStyleFlags.NONE
        applicationCursorKeys = false
        bracketedPaste = false
        autoWrapMode = true
        cursorVisible = true
        isAlternateScreen = false
        primaryScreen = createBlankScreen(cols, rows)
        alternateScreen = createBlankScreen(cols, rows)
        activeScreen = primaryScreen
        scrollTop = 0
        scrollBottom = rows - 1
        cursorCol = 0
        cursorRow = 0
        wrapPending = false
        version++
    }

    fun resize(newCols: Int, newRows: Int): Unit = synchronized(lock) {
        val targetCols = newCols.coerceAtLeast(1)
        val targetRows = newRows.coerceAtLeast(1)
        if (targetCols == cols && targetRows == rows) return

        primaryScreen = resizeScreen(primaryScreen, targetCols, targetRows)
        alternateScreen = resizeScreen(alternateScreen, targetCols, targetRows)
        activeScreen = if (isAlternateScreen) alternateScreen else primaryScreen
        cols = targetCols
        rows = targetRows
        scrollTop = 0
        scrollBottom = rows - 1
        cursorCol = cursorCol.coerceIn(0, cols - 1)
        cursorRow = cursorRow.coerceIn(0, rows - 1)
        wrapPending = false
        version++
    }

    private fun resizeScreen(
        oldScreen: MutableList<Array<TerminalCell>>,
        newCols: Int,
        newRows: Int,
    ): MutableList<Array<TerminalCell>> {
        val resized = MutableList(newRows) { createBlankLine(newCols) }
        val copyRows = min(oldScreen.size, newRows)
        val rowOffset = max(0, oldScreen.size - newRows)
        for (r in 0 until copyRows) {
            val src = oldScreen[r + rowOffset]
            val dst = resized[r]
            val copyCols = min(src.size, newCols)
            for (c in 0 until copyCols) {
                dst[c] = src[c]
            }
        }
        return resized
    }

    fun getText(startRow: Int, startCol: Int, endRow: Int, endCol: Int, scrollOffset: Int = 0): String = synchronized(lock) {
        val snap = snapshot(scrollOffset)
        val r0 = startRow.coerceIn(0, snap.rows - 1)
        val r1 = endRow.coerceIn(0, snap.rows - 1)
        val (sr, sc, er, ec) = if (r0 < r1 || (r0 == r1 && startCol <= endCol)) {
            listOf(r0, startCol.coerceIn(0, snap.cols - 1), r1, endCol.coerceIn(0, snap.cols - 1))
        } else {
            listOf(r1, endCol.coerceIn(0, snap.cols - 1), r0, startCol.coerceIn(0, snap.cols - 1))
        }
        val sb = StringBuilder()
        for (r in sr..er) {
            val line = snap.lines[r]
            val cStart = if (r == sr) sc else 0
            val cEnd = if (r == er) ec else snap.cols - 1
            val lineBuilder = StringBuilder()
            for (c in cStart..cEnd) {
                val cell = line[c]
                if ((cell.style and TextStyleFlags.WIDE_CONTINUATION) == 0) {
                    lineBuilder.appendCodePoint(cell.codePoint)
                }
            }
            sb.append(lineBuilder.toString().trimEnd())
            if (r < er) sb.append('\n')
        }
        sb.toString()
    }

    private fun blankWithCurrentBg(): TerminalCell =
        if (currentBg == TerminalColor.Default) TerminalCell.BLANK
        else TerminalCell(codePoint = ' '.code, fg = TerminalColor.Default, bg = currentBg)

    private fun isWideCodePoint(cp: Int): Boolean {
        return cp in 0x1100..0x115F ||
            cp in 0x2E80..0xA4CF ||
            cp in 0xAC00..0xD7A3 ||
            cp in 0xF900..0xFAFF ||
            cp in 0xFE10..0xFE19 ||
            cp in 0xFE30..0xFE6F ||
            cp in 0xFF00..0xFF60 ||
            cp in 0xFFE0..0xFFE6 ||
            cp in 0x1F300..0x1FAFF ||
            cp in 0x20000..0x2FFFD
    }
}
