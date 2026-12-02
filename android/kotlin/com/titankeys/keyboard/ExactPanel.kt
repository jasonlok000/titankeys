package com.titankeys.keyboard

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.TextPaint
import android.util.TypedValue
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration

/**
 * Exact typing's panel (#176): the special keys and the symbols ([ExactKeys]), over exact typing's bar and at the Chinese bar's
 * bigger menu's height ([ChoicesMenu]), which is the Sym panel's. The bar stays under it, so its Shift, Alt and Ctrl still go
 * with a key here. It is only ever touched: a tap sends a key or types a symbol, a sideways swipe switches between the special
 * keys and the symbols, up and down turn a group's pages, and the band along the bottom has the symbols' groups and the ✕.
 * Back and Sym close it too. It covers the app rather than resize it ([ExactTyping.insetTop]).
 */
@SuppressLint("ViewConstructor")
internal class ExactPanel(
    context: Context,
    /** The Sym panel's symbols, in their groups: read once, when the panel first opens. */
    groups: () -> List<List<String>>,
    private val key: (Int) -> Unit,
    private val text: (String) -> Unit,
    private val pageTurned: () -> Unit,
    private val close: () -> Unit,
) : View(context) {
    private val state by lazy { ExactKeys.State(groups()) }
    private var look = Look.of(context)
    private val typeface = resources.getFont(R.font.inter_regular)
    private val label = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val box = RectF()

    /** Opens on the symbols ([symbols] true, as Sym does) or the special keys (a swipe up on the bar). */
    fun open(symbols: Boolean) {
        state.open(symbols)
        pressed = null
        invalidate()
    }

    /** What a finger is on: a key, a group's mark in the band, or the ✕. */
    private sealed interface Target {
        data class Key(val cell: ExactKeys.Cell) : Target
        data class Group(val index: Int) : Target
        data object Close : Target
    }

    private var pressed: Target? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        setMeasuredDimension(MeasureSpec.getSize(widthMeasureSpec), dp(ExactKeys.ROWS * ROW_HEIGHT + BAND_HEIGHT))
    }

    private val side get() = dp(SIDE).toFloat()
    private val inner get() = width - 2 * side

    override fun onDraw(canvas: Canvas) {
        look = Look.of(context)
        canvas.drawColor(look.paper)
        label.typeface = typeface
        val page = state.page
        val rowHeight = dp(ROW_HEIGHT).toFloat()
        val column = inner / page.columns
        val gap = dp(GAP).toFloat()
        for (cell in page.cells) {
            val left = side + cell.column * column
            val right = left + cell.span * column
            val top = cell.row * rowHeight
            box.set(left + gap, top + gap, right - gap, top + rowHeight - gap)
            val down = pressed == Target.Key(cell)
            paint.color = if (down) GuideMotion.faded(look.accent, PRESSED_ALPHA) else CAP
            canvas.drawRoundRect(box, dp(RADIUS).toFloat(), dp(RADIUS).toFloat(), paint)
            label.color = if (down) look.accent else look.ink
            label.textSize = sp(if (cell.text != null) SYMBOL_SIZE else KEY_SIZE)
            drawCentred(canvas, cell.label, box.left, box.right, box.centerY())
        }
        drawBand(canvas, ExactKeys.ROWS * rowHeight)
    }

    /** The band: on the symbols, each group's first symbol, the open one washed, and its page; on the special keys, two dots. The ✕ last. */
    private fun drawBand(canvas: Canvas, top: Float) {
        val middle = top + dp(BAND_HEIGHT) / 2f
        val slot = inner / BAND_SLOTS
        label.textSize = sp(BAND_SIZE)
        if (state.symbols) {
            val marks = slot * (BAND_SLOTS - 2) / state.groups.size
            for ((index, symbols) in state.groups.withIndex()) {
                val left = side + index * marks
                if (index == state.group || pressed == Target.Group(index)) {
                    box.set(left + dp(2), top + dp(3), left + marks - dp(2), top + dp(BAND_HEIGHT) - dp(3))
                    paint.color = look.wash
                    canvas.drawRoundRect(box, box.height() / 2, box.height() / 2, paint)
                }
                label.color = if (index == state.group) look.ink else look.muted
                drawCentred(canvas, symbols.firstOrNull().orEmpty(), left, left + marks, middle)
            }
            if (state.subPages > 1) {
                label.color = look.muted
                val left = side + slot * (BAND_SLOTS - 2)
                drawCentred(canvas, "${state.sub + 1}/${state.subPages}", left, left + slot, middle)
            }
        } else {
            // Two dots, the special keys' lit: the symbols are a swipe away, as the Sym panel's emoji are.
            val radius = dp(3).toFloat()
            for (dot in 0..1) {
                paint.color = if (dot == 0) look.ink else look.muted
                canvas.drawCircle(width / 2f + (dot - .5f) * 4 * radius, middle, radius, paint)
            }
        }
        val drawable = context.getDrawable(R.drawable.panel_close)?.mutate() ?: return
        drawable.setTint(if (pressed == Target.Close) look.accent else look.ink)
        val size = dp(ICON)
        val left = side + slot * (BAND_SLOTS - 1)
        val x = Math.round(left + slot / 2 - size / 2f)
        val y = Math.round(middle - size / 2f)
        drawable.setBounds(x, y, x + size, y + size)
        drawable.draw(canvas)
    }

    /** [value] centred between [left] and [right] on [middle], shrunk to fit. */
    private fun drawCentred(canvas: Canvas, value: String, left: Float, right: Float, middle: Float) {
        if (value.isEmpty()) return
        val room = right - left - dp(4)
        val width = label.measureText(value)
        val scale = if (width > room && width > 0f) room / width else 1f
        val baseline = middle - (label.ascent() + label.descent()) / 2
        canvas.save()
        canvas.scale(scale, scale, (left + right) / 2, baseline)
        canvas.drawText(value, (left + right) / 2 - width / 2, baseline, label)
        canvas.restore()
    }

    private fun targetAt(x: Float, y: Float): Target? {
        if (y < 0 || y >= height) return null
        val row = (y / dp(ROW_HEIGHT)).toInt()
        if (row < ExactKeys.ROWS) return ExactKeys.cellAt(state.page, x - side, inner, row)?.let { Target.Key(it) }
        val slot = inner / BAND_SLOTS
        val at = x - side
        if (at >= slot * (BAND_SLOTS - 1)) return Target.Close
        if (!state.symbols || at < 0) return null
        val marks = slot * (BAND_SLOTS - 2) / state.groups.size
        return (at / marks).toInt().takeIf { it in state.groups.indices }?.let { Target.Group(it) }
    }

    private var downX = 0f
    private var downY = 0f
    private var swiping = false
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                swiping = false
                pressed = targetAt(event.x, event.y)
            }
            MotionEvent.ACTION_MOVE -> if (!swiping && Math.hypot((event.x - downX).toDouble(), (event.y - downY).toDouble()) > touchSlop) {
                swiping = true
                pressed = null
            }
            MotionEvent.ACTION_UP -> {
                val target = pressed
                pressed = null
                if (swiping) {
                    val swipe = ExactKeys.swipe(event.x - downX, event.y - downY, dp(SCREEN_SWIPE).toFloat())
                    if (state.swipe(swipe)) turned(swipe)
                } else if (target != null && targetAt(event.x, event.y) == target) when (target) {
                    is Target.Key -> target.cell.text?.let(text) ?: key(target.cell.code)
                    is Target.Group -> if (state.pickGroup(target.index)) turned(ExactKeys.Swipe.None)
                    Target.Close -> close()
                }
                swiping = false
            }
            MotionEvent.ACTION_CANCEL -> {
                pressed = null
                swiping = false
            }
        }
        return true
    }

    /** Another page shows: its keys slide in the way the finger went, as on the Sym panel. */
    private fun turned(swipe: ExactKeys.Swipe) {
        pageTurned()
        invalidate()
        val distance = dp(SLIDE_DISTANCE).toFloat()
        animate().cancel()
        translationX = when (swipe) { ExactKeys.Swipe.Left -> distance; ExactKeys.Swipe.Right -> -distance; else -> 0f }
        translationY = when (swipe) { ExactKeys.Swipe.Up -> distance; ExactKeys.Swipe.Down -> -distance; else -> 0f }
        alpha = SLIDE_ALPHA
        animate().translationX(0f).translationY(0f).alpha(1f).setDuration(SLIDE_MILLIS).start()
    }

    private fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)
    private fun sp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)

    private companion object {
        /** The Chinese bar's bigger menu's rows and band, and so the Sym panel's height. */
        const val ROW_HEIGHT = 46
        const val BAND_HEIGHT = 32
        const val SIDE = 6
        const val GAP = 3
        const val RADIUS = 8
        /** The band's places: the groups' marks over all but the last two, then a group's page and the ✕. */
        const val BAND_SLOTS = 10
        const val KEY_SIZE = 17f
        const val SYMBOL_SIZE = 20f
        const val BAND_SIZE = 15f
        const val ICON = 22
        const val PRESSED_ALPHA = .35f
        /** The Sym panel's: how far a finger swipes on the screen to turn a page, in dp, and how a new page slides in. */
        const val SCREEN_SWIPE = 40
        const val SLIDE_DISTANCE = 12
        const val SLIDE_ALPHA = .5f
        const val SLIDE_MILLIS = 120L
        /** A key's face: a dark grey on the panel's black, so each key reads as something to touch. */
        const val CAP = 0xFF262626.toInt()
    }
}
