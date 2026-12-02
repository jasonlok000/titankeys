package com.titankeys.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.os.SystemClock
import android.text.TextPaint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * Exact typing's panel (#176), worked like the Sym panel ([ExactKeys] has the rules). From the top:
 * - A header over the rows: the tabs "Symbols" and "Keys", the open one washed, and the ✕ over the Sym key's column, the third
 *   from the right. A tap on a tab shows its page; the ✕ closes the panel.
 * - The symbols, on a Sym panel of its own ([SymPanel] with `exact`): the same cells over the same keys, the same band of groups
 *   in the same places, so a finger on the touchpad's bottom row picks a group just as on the Sym panel. Or the special keys.
 *
 * It is only ever touched: a tap sends a key or types a symbol and the panel stays open; a finger held on an arrow, Del or a page
 * key repeats it ([ExactKeys.Hold]). Swipes on the screen go as on the touchpad: sideways through the groups and the special
 * keys, up and down through a group's pages. It sits over exact typing's bar, whose Shift, Alt and Ctrl still go with a key here,
 * and covers the app rather than resize it ([ExactTyping.insetTop]).
 */
@SuppressLint("ViewConstructor")
internal class ExactPanel(
    context: Context,
    /** A special key goes out: [Int] its code, then its repeat (0 for the first press), then true while a hold goes on. */
    private val key: (Int, Int, Boolean) -> Unit,
    /** A held special key let go, after its repeats. */
    private val released: () -> Unit,
    private val text: (String) -> Unit,
    private val pageTurned: () -> Unit,
    private val groupChanged: () -> Unit,
    private val marked: () -> Unit,
    private val close: () -> Unit,
) : LinearLayout(context) {
    /** The page that shows. */
    var shown = ExactKeys.Shown.Symbols
        private set
    private val header = Header()
    private val keys = KeysGrid()
    private val body = FrameLayout(context)
    private var symbolPanel: SymPanel? = null

    /** The symbols' panel, made the first time it shows: it reads the phone's key map. */
    private fun symbols(): SymPanel = symbolPanel ?: SymPanel(context,
        pick = text,
        useQuickSetting = {},
        quickSettingOn = { false },
        pressAlt = {},
        // Sym's place shows the special keys, which Sym opens next.
        pressSym = { if (showKeys()) pageTurned() },
        pageChanged = pageTurned,
        groupChanged = groupChanged,
        marked = marked,
        exact = true,
    ).also {
        symbolPanel = it
        body.addView(it, 0, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT))
    }

    /** The symbols' panel while the symbols show, which the touchpad's resting finger and bottom row reach, as on the Sym panel. */
    val touchPanel: SymPanel? get() = symbolPanel?.takeIf { visibility == VISIBLE && shown == ExactKeys.Shown.Symbols }

    init {
        orientation = VERTICAL
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, dp(HEADER_HEIGHT)))
        body.addView(keys, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, dp(BODY_HEIGHT)))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
    }

    /** Opens on [page]: the symbols for Sym, the special keys for a swipe up. */
    fun open(page: ExactKeys.Shown) {
        keys.letGo()
        symbolPanel?.hover = ""
        show(page)
    }

    /** The panel went: a held key stops, and no key is marked when it opens again. */
    fun closed() {
        keys.letGo()
        symbolPanel?.hover = ""
    }

    private fun show(page: ExactKeys.Shown) {
        shown = page
        val panel = if (page == ExactKeys.Shown.Symbols) symbols() else symbolPanel
        // Closed and open again: the symbols start at their first group, as the Sym panel's do.
        panel?.mode = Modifiers.Panel.Closed
        if (page == ExactKeys.Shown.Symbols) panel?.mode = Modifiers.Panel.Symbols
        keys.visibility = if (page == ExactKeys.Shown.Keys) VISIBLE else INVISIBLE
        if (page != ExactKeys.Shown.Keys) keys.letGo()
        header.invalidate()
    }

    /** Sym on the symbols: the special keys show next, as the emoji do on the Sym panel. True if they weren't showing. */
    fun showKeys(): Boolean = turnTo(ExactKeys.Place(ExactKeys.Shown.Keys, 0), -1f)

    /** A swipe on the touchpad or the screen. True if another page or group shows. */
    fun move(move: ExactKeys.Move): Boolean = when (move) {
        ExactKeys.Move.Next, ExactKeys.Move.Previous -> {
            val next = move == ExactKeys.Move.Next
            val group = if (shown == ExactKeys.Shown.Symbols) symbols().groupIndex else 0
            turnTo(ExactKeys.sideways(shown, group, symbols().symbolGroupCount, next), if (next) -1f else 1f)
        }
        // Up for the next page, as on the Sym panel: SymPanel.swipe takes rows down.
        ExactKeys.Move.PageNext -> shown == ExactKeys.Shown.Symbols && symbols().swipe(0f, -1f)
        ExactKeys.Move.PagePrevious -> shown == ExactKeys.Shown.Symbols && symbols().swipe(0f, 1f)
    }

    /** Shows [place], sliding in the way the finger went ([across] is its sign). True if anything changed. */
    private fun turnTo(place: ExactKeys.Place, across: Float): Boolean {
        if (place.shown == shown && place.shown == ExactKeys.Shown.Keys) return false
        if (place.shown == shown) return symbols().openGroup(place.group)
        show(place.shown)
        if (place.shown == ExactKeys.Shown.Symbols) symbols().openGroup(place.group)
        slideIn(across)
        return true
    }

    /** The other page slides in the way the finger went, as the Sym panel's keys do. */
    private fun slideIn(across: Float) {
        body.animate().cancel()
        body.translationX = -Math.signum(across) * dp(SLIDE_DISTANCE)
        body.alpha = SLIDE_ALPHA
        body.animate().translationX(0f).alpha(1f).setDuration(SLIDE_MILLIS).start()
    }

    /** The bar under the panel keeps clear of the gesture handle; the panel isn't at the screen's edge, so it needs no room for it. */
    override fun dispatchApplyWindowInsets(insets: WindowInsets): WindowInsets {
        super.dispatchApplyWindowInsets(WindowInsets.Builder(insets)
            .setInsets(WindowInsets.Type.navigationBars(), android.graphics.Insets.NONE).build())
        return insets
    }

    override fun onDetachedFromWindow() {
        keys.letGo()
        super.onDetachedFromWindow()
    }

    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    /** A finger that slides takes the touch from the keys, so it types nothing, and moves the panel when it lifts. A tap stays a tap. */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiping = false
            }
            MotionEvent.ACTION_MOVE -> if (!swiping && Math.hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > touchSlop)
                swiping = true
        }
        return swiping
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiping = false
            }
            MotionEvent.ACTION_UP -> {
                if (swiping) ExactKeys.swipe(event.x - downX, event.y - downY, dp(SCREEN_SWIPE).toFloat())?.let { if (move(it)) pageTurned() }
                swiping = false
            }
            MotionEvent.ACTION_CANCEL -> swiping = false
        }
        return true
    }

    /** Where the phone's key columns are on this width, as the Sym panel's cells have them. */
    private fun geometry() = KeyGeometry(width.toFloat(), KeyCalibration.load(context))

    private fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)
    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    /** The tabs and the ✕, over the rows. */
    private inner class Header : View(context) {
        private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = resources.getFont(R.font.inter_regular) }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()
        private var pressed: ExactKeys.Header? = null
            set(value) {
                if (field == value) return
                field = value
                invalidate()
            }

        init {
            contentDescription = context.getString(R.string.exact_panel_header)
        }

        override fun onDraw(canvas: Canvas) {
            val look = Look.of(context)
            canvas.drawColor(look.paper)
            val columns = geometry()
            // The tabs keep in from the screen's sides and its rounded top corners.
            val side = dp(SIDE).toFloat()
            label.textSize = minOf(sp(TAB_SIZE), dp(TAB_LARGEST).toFloat())
            for ((tab, page) in listOf(ExactKeys.Header.Symbols to ExactKeys.Shown.Symbols, ExactKeys.Header.Keys to ExactKeys.Shown.Keys)) {
                val first = if (tab == ExactKeys.Header.Symbols) 0 else ExactKeys.TAB_COLUMNS
                val left = maxOf(side, columns.cell(first).first + dp(TAB_GAP))
                val right = columns.cell(first + ExactKeys.TAB_COLUMNS - 1).second - dp(TAB_GAP)
                if (page == shown || pressed == tab) {
                    box.set(left, dp(TAB_INSET).toFloat(), right, height - dp(TAB_INSET).toFloat())
                    paint.color = look.wash
                    canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, paint)
                }
                label.color = if (page == shown) look.ink else look.muted
                val name = context.getString(if (page == ExactKeys.Shown.Symbols) R.string.exact_panel_symbols else R.string.exact_panel_keys)
                val width = label.measureText(name)
                val scale = minOf(1f, (right - left - dp(TAB_GAP)) / maxOf(width, 1f))
                val baseline = height / 2f - (label.ascent() + label.descent()) / 2
                canvas.save()
                canvas.scale(scale, scale, (left + right) / 2, baseline)
                canvas.drawText(name, (left + right) / 2 - width / 2, baseline, label)
                canvas.restore()
            }
            // The ✕ over the Sym key, which closes the panel too.
            val drawable = context.getDrawable(R.drawable.panel_close)?.mutate() ?: return
            drawable.setTint(if (pressed == ExactKeys.Header.Close) look.accent else look.ink)
            val (left, right) = columns.cell(ExactKeys.SYM_COLUMN)
            val size = dp(ICON)
            val x = Math.round((left + right) / 2 - size / 2f)
            val y = Math.round(height / 2f - size / 2f)
            drawable.setBounds(x, y, x + size, y + size)
            drawable.draw(canvas)
        }

        private fun at(x: Float): ExactKeys.Header? {
            val columns = geometry()
            val column = Math.floor(((x - columns.left) / columns.pitch).toDouble()).toInt().coerceIn(0, KeyGeometry.COLUMNS - 1)
            return ExactKeys.headerAt(column)
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> pressed = at(event.x)
                MotionEvent.ACTION_UP -> {
                    val target = pressed
                    pressed = null
                    if (target != null && at(event.x) == target && event.y in 0f..height.toFloat()) when (target) {
                        ExactKeys.Header.Close -> close()
                        // A tab shows its page; the open one's tab does nothing.
                        ExactKeys.Header.Symbols -> if (shown != ExactKeys.Shown.Symbols &&
                            turnTo(ExactKeys.Place(ExactKeys.Shown.Symbols, 0), 1f)) pageTurned()
                        ExactKeys.Header.Keys -> if (showKeys()) pageTurned()
                    }
                }
                MotionEvent.ACTION_CANCEL -> pressed = null
            }
            return true
        }
    }

    /** The special keys, in a PC's layout: a tap sends one, a finger held on an arrow, Del or a page key repeats it. */
    private inner class KeysGrid : View(context) {
        private val label = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = resources.getFont(R.font.inter_regular) }
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val box = RectF()
        private var pressed: ExactKeys.Cell? = null
            set(value) {
                if (field == value) return
                field = value
                invalidate()
            }
        private var hold: ExactKeys.Hold? = null
        private var downAt = 0L

        init {
            contentDescription = context.getString(R.string.exact_panel_keys)
        }

        private val side get() = dp(SIDE).toFloat()
        private val inner get() = width - 2 * side
        private val rowHeight get() = height / ExactKeys.ROWS.toFloat()

        override fun onDraw(canvas: Canvas) {
            val look = Look.of(context)
            canvas.drawColor(look.paper)
            val page = ExactKeys.SPECIAL
            val column = inner / page.columns
            val gap = dp(GAP).toFloat()
            label.textSize = sp(KEY_SIZE)
            for (cell in page.cells) {
                val left = side + cell.column * column
                val top = cell.row * rowHeight
                box.set(left + gap, top + gap, left + cell.span * column - gap, top + rowHeight - gap)
                val down = pressed == cell
                paint.color = if (down) GuideMotion.faded(look.accent, PRESSED_ALPHA) else CAP
                canvas.drawRoundRect(box, dp(RADIUS).toFloat(), dp(RADIUS).toFloat(), paint)
                label.color = if (down) look.accent else look.ink
                val width = label.measureText(cell.label)
                val scale = minOf(1f, (box.width() - dp(4)) / maxOf(width, 1f))
                val baseline = box.centerY() - (label.ascent() + label.descent()) / 2
                canvas.save()
                canvas.scale(scale, scale, box.centerX(), baseline)
                canvas.drawText(cell.label, box.centerX() - width / 2, baseline, label)
                canvas.restore()
            }
        }

        private fun cellAt(x: Float, y: Float): ExactKeys.Cell? {
            if (y < 0 || y >= height) return null
            return ExactKeys.cellAt(ExactKeys.SPECIAL, x - side, inner, (y / rowHeight).toInt())
        }

        /** Sends the presses a held key has due, and comes back for the next. */
        private val tick = object : Runnable {
            override fun run() {
                val held = hold ?: return
                val now = SystemClock.uptimeMillis()
                val due = held.due(now - downAt)
                for (index in 0 until due) key(held.code, held.sent + index, true)
                held.sentAll(due)
                postDelayed(this, maxOf(1L, downAt + held.nextAt() - now))
            }
        }

        /** The finger is off the key, or the panel went: a held key stops, and lets go of what it held. */
        fun letGo() {
            removeCallbacks(tick)
            val held = hold
            hold = null
            pressed = null
            if (held != null && !held.liftSends()) released()
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    letGo()
                    val cell = cellAt(event.x, event.y) ?: return true
                    pressed = cell
                    downAt = SystemClock.uptimeMillis()
                    val held = ExactKeys.Hold(cell.code, ViewConfiguration.getKeyRepeatTimeout().toLong(),
                        ViewConfiguration.getKeyRepeatDelay().toLong())
                    hold = held
                    if (held.repeating) postDelayed(tick, held.nextAt())
                }
                MotionEvent.ACTION_MOVE -> if (pressed != null && cellAt(event.x, event.y) != pressed) letGo()
                MotionEvent.ACTION_UP -> {
                    val held = hold
                    val cell = pressed
                    if (held != null && cell != null && held.liftSends() && cellAt(event.x, event.y) == cell) {
                        removeCallbacks(tick)
                        hold = null
                        pressed = null
                        key(cell.code, 0, false)
                    } else letGo()
                }
                MotionEvent.ACTION_CANCEL -> letGo()
            }
            return true
        }
    }

    private companion object {
        /** The header over the rows, as tall as the Sym panel's band. */
        const val HEADER_HEIGHT = 32
        /** The Sym panel's height: three rows of 46 dp and its band of 32. The special keys take all of it. */
        const val BODY_HEIGHT = 3 * 46 + 32
        const val SIDE = 6
        const val GAP = 3
        const val RADIUS = 8
        const val KEY_SIZE = 17f
        /** The tabs' text: the Sym panel's band's size, no larger than its largest. */
        const val TAB_SIZE = 15f
        const val TAB_LARGEST = 18
        /** How far a tab's wash keeps from the header's top and bottom, and from the next tab. */
        const val TAB_INSET = 3
        const val TAB_GAP = 4
        const val ICON = 22
        const val PRESSED_ALPHA = .35f
        /** The Sym panel's: how far a finger swipes on the screen to move the panel, in dp, and how a new page slides in. */
        const val SCREEN_SWIPE = 40
        const val SLIDE_DISTANCE = 12
        const val SLIDE_ALPHA = .5f
        const val SLIDE_MILLIS = 120L
        /** A key's face: a dark grey on the panel's black, so each key reads as something to touch. */
        const val CAP = 0xFF262626.toInt()
    }
}
