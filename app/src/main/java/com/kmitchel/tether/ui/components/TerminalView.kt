package com.kmitchel.tether.ui.components

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Typeface
import android.text.InputType
import android.util.TypedValue
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import com.kmitchel.tether.terminal.CursorStyle
import com.kmitchel.tether.terminal.KeyEncoder
import com.kmitchel.tether.terminal.TerminalBuffer
import com.kmitchel.tether.terminal.TerminalTheme
import com.kmitchel.tether.terminal.TerminalThemes
import com.kmitchel.tether.terminal.TextStyleFlags
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

class TetherTerminalSurfaceView(context: Context) : View(context) {

    var buffer: TerminalBuffer? = null
        set(value) {
            field = value
            lastRenderedVersion = -1L
            scrollOffset = 0
            invalidate()
        }

    var theme: TerminalTheme = TerminalThemes.TetherDark
        set(value) {
            field = value
            invalidate()
        }

    var cursorStyle: CursorStyle = CursorStyle.BLOCK
        set(value) {
            field = value
            invalidate()
        }

    var fontSizeSp: Float = 13f
        set(value) {
            val clamped = value.coerceIn(8f, 28f)
            if (field != clamped) {
                field = clamped
                updateMetrics()
                recomputeGridAndNotify()
                invalidate()
            }
        }

    var stickyCtrl: Boolean = false
    var stickyAlt: Boolean = false
    var onModifiersConsumed: () -> Unit = {}
    var onSendBytes: (ByteArray) -> Unit = {}
    var onGridSizeChanged: (cols: Int, rows: Int) -> Unit = { _, _ -> }
    var onFontSizeChanged: (Float) -> Unit = {}

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        typeface = Typeface.MONOSPACE
    }
    private val bgPaint = Paint()
    private val cursorPaint = Paint()

    private var charWidth = 16f
    private var lineHeight = 32f
    private var baselineOffset = 24f

    private var scrollOffset = 0
    private var scrollAccumulator = 0f
    private var lastRenderedVersion = -1L

    private var selStartRow = -1
    private var selStartCol = -1
    private var selEndRow = -1
    private var selEndCol = -1

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val next = (fontSizeSp * detector.scaleFactor).coerceIn(8f, 28f)
            fontSizeSp = next
            onFontSizeChanged(next)
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onSingleTapUp(e: MotionEvent): Boolean {
            clearSelection()
            requestFocusAndShowIme()
            return true
        }

        override fun onLongPress(e: MotionEvent) {
            val buf = buffer ?: return
            val row = (e.y / lineHeight).toInt().coerceIn(0, buf.rows - 1)
            val text = buf.getText(row, 0, row, buf.cols - 1, scrollOffset)
            if (text.isNotBlank()) {
                selStartRow = row
                selStartCol = 0
                selEndRow = row
                selEndCol = buf.cols - 1
                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("Terminal Line", text))
                Toast.makeText(context, "Copied line", Toast.LENGTH_SHORT).show()
                invalidate()
            }
        }

        override fun onScroll(
            e1: MotionEvent?,
            e2: MotionEvent,
            distanceX: Float,
            distanceY: Float,
        ): Boolean {
            val buf = buffer ?: return false
            if (buf.isAlternateScreen) return false
            scrollAccumulator += distanceY
            val linesDelta = (scrollAccumulator / lineHeight).toInt()
            if (linesDelta != 0) {
                scrollAccumulator -= linesDelta * lineHeight
                val maxScroll = buf.snapshot(0).scrollbackSize
                scrollOffset = (scrollOffset - linesDelta).coerceIn(0, maxScroll)
                invalidate()
            }
            return true
        }
    })

    private val refreshRunnable = object : Runnable {
        override fun run() {
            val buf = buffer
            if (buf != null && buf.version != lastRenderedVersion) {
                lastRenderedVersion = buf.version
                invalidate()
            }
            postDelayed(this, 33L)
        }
    }

    init {
        isFocusable = true
        isFocusableInTouchMode = true
        updateMetrics()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        post(refreshRunnable)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(refreshRunnable)
        super.onDetachedFromWindow()
    }

    private fun clearSelection() {
        if (selStartRow != -1) {
            selStartRow = -1
            selStartCol = -1
            selEndRow = -1
            selEndCol = -1
            invalidate()
        }
    }

    fun requestFocusAndShowIme() {
        requestFocus()
        val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
        imm?.showSoftInput(this, InputMethodManager.SHOW_IMPLICIT)
    }

    private fun updateMetrics() {
        val px = TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            fontSizeSp,
            resources.displayMetrics,
        )
        textPaint.textSize = px
        charWidth = max(6f, textPaint.measureText("M"))
        val fm = textPaint.fontMetrics
        lineHeight = max(12f, fm.descent - fm.ascent + fm.leading)
        baselineOffset = -fm.ascent
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        recomputeGridAndNotify()
    }

    private fun recomputeGridAndNotify() {
        if (width <= 0 || height <= 0) return
        val cols = max(10, floor((width - paddingLeft - paddingRight) / charWidth).toInt())
        val rows = max(4, floor((height - paddingTop - paddingBottom) / lineHeight).toInt())
        onGridSizeChanged(cols, rows)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        var handled = scaleDetector.onTouchEvent(event)
        if (!scaleDetector.isInProgress) {
            handled = gestureDetector.onTouchEvent(event) || handled
        }
        return handled || super.onTouchEvent(event)
    }

    override fun onCheckIsTextEditor(): Boolean = true

    override fun onCreateInputConnection(outAttrs: EditorInfo): InputConnection {
        outAttrs.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        outAttrs.imeOptions = EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_NONE
        return object : BaseInputConnection(this, false) {
            override fun commitText(text: CharSequence?, newCursorPosition: Int): Boolean {
                val str = text?.toString().orEmpty()
                if (str.isNotEmpty()) {
                    sendEncodedText(str)
                }
                return true
            }

            override fun deleteSurroundingText(beforeLength: Int, afterLength: Int): Boolean {
                if (beforeLength > 0) {
                    repeat(beforeLength) {
                        sendSpecial(KeyEncoder.SpecialKey.BACKSPACE)
                    }
                }
                return true
            }

            override fun sendKeyEvent(event: KeyEvent): Boolean {
                if (event.action == KeyEvent.ACTION_DOWN) {
                    return handleAndroidKeyDown(event)
                }
                return super.sendKeyEvent(event)
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        if (handleAndroidKeyDown(event)) return true
        return super.onKeyDown(keyCode, event)
    }

    private fun handleAndroidKeyDown(event: KeyEvent): Boolean {
        val buf = buffer
        val appCursor = buf?.applicationCursorKeys ?: false
        val ctrl = stickyCtrl || event.isCtrlPressed
        val alt = stickyAlt || event.isAltPressed
        val bytes = KeyEncoder.encodeAndroidKeyEvent(
            keyCode = event.keyCode,
            unicodeChar = event.unicodeChar,
            applicationCursorKeys = appCursor,
            ctrl = ctrl,
            alt = alt,
        )
        if (bytes.isNotEmpty()) {
            scrollOffset = 0
            onSendBytes(bytes)
            if (stickyCtrl || stickyAlt) onModifiersConsumed()
            return true
        }
        return false
    }

    private fun sendEncodedText(str: String) {
        val bytes = KeyEncoder.encodeText(str, ctrl = stickyCtrl, alt = stickyAlt)
        if (bytes.isNotEmpty()) {
            scrollOffset = 0
            onSendBytes(bytes)
            if (stickyCtrl || stickyAlt) onModifiersConsumed()
        }
    }

    private fun sendSpecial(key: KeyEncoder.SpecialKey) {
        val appCursor = buffer?.applicationCursorKeys ?: false
        val bytes = KeyEncoder.encodeSpecialKey(key, appCursor, stickyCtrl, stickyAlt)
        scrollOffset = 0
        onSendBytes(bytes)
        if (stickyCtrl || stickyAlt) onModifiersConsumed()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(theme.background)
        val buf = buffer ?: return
        val snap = buf.snapshot(scrollOffset)

        val charBuf = CharArray(2)
        for (r in 0 until snap.rows) {
            val line = snap.lines[r]
            val topY = paddingTop + r * lineHeight
            val baseY = topY + baselineOffset

            for (c in 0 until snap.cols) {
                val cell = line[c]
                if ((cell.style and TextStyleFlags.WIDE_CONTINUATION) != 0) continue

                val leftX = paddingLeft + c * charWidth
                val inverse = (cell.style and TextStyleFlags.INVERSE) != 0
                val isBold = (cell.style and TextStyleFlags.BOLD) != 0
                val rawFg = theme.resolve(cell.fg, isForeground = true, isBoldBright = isBold)
                val rawBg = theme.resolve(cell.bg, isForeground = false)
                val fgColor = if (inverse) rawBg else rawFg
                val bgColor = if (inverse) rawFg else rawBg

                val selected = isCellSelected(r, c)
                if (selected) {
                    bgPaint.color = theme.selection
                    canvas.drawRect(leftX, topY, leftX + charWidth, topY + lineHeight, bgPaint)
                } else if (bgColor != theme.background) {
                    bgPaint.color = bgColor
                    canvas.drawRect(leftX, topY, leftX + charWidth, topY + lineHeight, bgPaint)
                }

                if (cell.codePoint != ' '.code) {
                    textPaint.color = fgColor
                    textPaint.isFakeBoldText = isBold
                    textPaint.textSkewX = if ((cell.style and TextStyleFlags.ITALIC) != 0) -0.25f else 0f
                    textPaint.isUnderlineText = (cell.style and TextStyleFlags.UNDERLINE) != 0
                    textPaint.isStrikeThruText = (cell.style and TextStyleFlags.STRIKETHROUGH) != 0

                    val count = Character.toChars(cell.codePoint, charBuf, 0)
                    canvas.drawText(charBuf, 0, count, leftX, baseY, textPaint)
                }
            }
        }

        if (snap.cursorVisible && snap.cursorRow in 0 until snap.rows && snap.cursorCol in 0 until snap.cols) {
            val cx = paddingLeft + snap.cursorCol * charWidth
            val cy = paddingTop + snap.cursorRow * lineHeight
            cursorPaint.color = theme.cursor
            when (cursorStyle) {
                CursorStyle.BLOCK -> {
                    cursorPaint.alpha = 180
                    canvas.drawRect(cx, cy, cx + charWidth, cy + lineHeight, cursorPaint)
                }
                CursorStyle.BAR -> {
                    cursorPaint.alpha = 255
                    canvas.drawRect(cx, cy, cx + max(2f, charWidth * 0.14f), cy + lineHeight, cursorPaint)
                }
                CursorStyle.UNDERLINE -> {
                    cursorPaint.alpha = 255
                    canvas.drawRect(cx, cy + lineHeight - max(2f, lineHeight * 0.12f), cx + charWidth, cy + lineHeight, cursorPaint)
                }
            }
        }
    }

    private fun isCellSelected(r: Int, c: Int): Boolean {
        if (selStartRow < 0 || selEndRow < 0) return false
        return r in min(selStartRow, selEndRow)..max(selStartRow, selEndRow) &&
            c in min(selStartCol, selEndCol)..max(selStartCol, selEndCol)
    }
}

@Composable
fun TerminalView(
    buffer: TerminalBuffer,
    theme: TerminalTheme,
    cursorStyle: CursorStyle,
    fontSizeSp: Float,
    stickyCtrl: Boolean,
    stickyAlt: Boolean,
    onModifiersConsumed: () -> Unit,
    onSendBytes: (ByteArray) -> Unit,
    onGridSizeChanged: (cols: Int, rows: Int) -> Unit,
    onFontSizeChanged: (Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            TetherTerminalSurfaceView(ctx).apply {
                this.buffer = buffer
                this.theme = theme
                this.cursorStyle = cursorStyle
                this.fontSizeSp = fontSizeSp
                this.stickyCtrl = stickyCtrl
                this.stickyAlt = stickyAlt
                this.onModifiersConsumed = onModifiersConsumed
                this.onSendBytes = onSendBytes
                this.onGridSizeChanged = onGridSizeChanged
                this.onFontSizeChanged = onFontSizeChanged
            }
        },
        update = { view ->
            if (view.buffer !== buffer) view.buffer = buffer
            view.theme = theme
            view.cursorStyle = cursorStyle
            view.fontSizeSp = fontSizeSp
            view.stickyCtrl = stickyCtrl
            view.stickyAlt = stickyAlt
            view.onModifiersConsumed = onModifiersConsumed
            view.onSendBytes = onSendBytes
            view.onGridSizeChanged = onGridSizeChanged
            view.onFontSizeChanged = onFontSizeChanged
        },
    )
}
