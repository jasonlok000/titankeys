package com.titankeys.keyboard

import android.app.Activity
import android.text.StaticLayout
import android.text.style.UnderlineSpan
import android.animation.ValueAnimator
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Path
import android.graphics.Typeface
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.text.Editable
import android.text.InputType
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.TextWatcher
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.titankeys.support.SupportInviteView
import com.titankeys.support.SupportStats
import com.titankeys.connected.Connected
import com.titankeys.connected.Contributions
import com.titankeys.engine.TypingSettings
import com.vandam.ink.ContactsPermissionActivity
import org.json.JSONObject
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** The heavy diagonal of the logo's swipe line, in degrees. A line at this angle rises towards the right. */
private const val SWEEP_ANGLE = -40.5f

/** The full-bleed background. A new colour comes in behind the cream line, at the angle of the logo. */
internal class GuideBackdrop(context: Context) : View(context) {
    private val paint = Paint()
    private var current = Accent.colour
    private var next = Accent.colour
    private var start = -1L

    fun show(colour: Int) {
        current = colour
        next = colour
        start = -1
        invalidate()
    }

    fun wipeTo(colour: Int) {
        if (colour == next && start < 0) return
        current = next
        next = colour
        start = GuideMotion.now()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        canvas.drawColor(current)
        if (start < 0) return
        val t = GuideMotion.progress(start, SWEEP_MILLIS)
        if (t >= 1f) {
            canvas.drawColor(next)
            current = next
            start = -1
            return
        }
        val reach = hypot(width.toFloat(), height.toFloat())
        val cx = width / 2f
        val cy = height / 2f
        val front = -reach / 2 + reach * GuideMotion.easeOut(t)
        canvas.save()
        canvas.rotate(SWEEP_ANGLE, cx, cy)
        paint.color = next
        canvas.drawRect(-reach, -reach, reach * 2, cy + front, paint)
        canvas.restore()
        postInvalidateOnAnimation()
    }

    companion object {
        const val SWEEP_MILLIS = 620L
    }
}

/** What crosses in front of everything: the cream line, the mark and the flourish at the end. It takes no touches. */
internal class GuideOverlay(context: Context) : View(context) {
    private class Sweep(val start: Long, val thickness: Float)

    private val sweeps = ArrayList<Sweep>()
    private val cream = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = GuideColours.CREAM }
    private val markPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val mark = logoPath(MARK)
    private val line = logoPath(LINE)
    private var markStart = -1L
    private var markEnd = -1L
    private var markColour = GuideColours.INK

    init {
        isClickable = false
        isFocusable = false
    }

    /** Sends the cream line across the screen, after [delay] ms. */
    fun sweep(delay: Long = 0, thickness: Float = THICKNESS) {
        if (!GuideMotion.enabled) return
        sweeps += Sweep(GuideMotion.now() + delay, dp(thickness))
        invalidate()
    }

    /** The logo appears in the wake of a line. */
    fun showMark(colour: Int) {
        markColour = colour
        markStart = GuideMotion.now()
        markEnd = -1
        sweep(thickness = THICKNESS * 1.6f)
        invalidate()
    }

    fun hideMark() {
        if (markStart < 0) return
        markEnd = GuideMotion.now()
        invalidate()
    }

    private var wordmark: Wordmark? = null

    private var washStart = -1L
    private val washPaint = Paint()

    /** A short full-screen wash of [colour] as a slide passes (owner, v5): up fast, then away, about 0.4 s. */
    fun wash(colour: Int) {
        if (!GuideMotion.enabled) return
        washPaint.color = colour
        washStart = GuideMotion.now()
        invalidate()
    }

    /** True while the wash still shows. */
    private fun drawWash(canvas: Canvas): Boolean {
        if (washStart < 0) return false
        val t = GuideMotion.progress(washStart, WASH_MILLIS)
        if (t >= 1f) {
            washStart = -1
            return false
        }
        val strength = if (t < WASH_PEAK) t / WASH_PEAK else 1f - (t - WASH_PEAK) / (1f - WASH_PEAK)
        val colour = washPaint.color
        washPaint.color = GuideMotion.faded(colour, WASH_ALPHA * strength)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), washPaint)
        washPaint.color = colour
        return true
    }

    /** The two halves of a name, the [left] one in from the left side and the [right] one in from the right. */
    private class Wordmark(val left: String, val right: String, val paint: Paint, val x: Float, val baseline: Float,
                           val start: Long, val locked: () -> Unit)

    /**
     * [left] flies in from the left side and [right] from the right side, and they lock together at [x] and [baseline], where
     * the title shows the whole name with this [paint]. Then [locked] runs, and the title takes over from the drawing.
     */
    fun flyIn(left: String, right: String, paint: Paint, x: Float, baseline: Float, locked: () -> Unit) {
        if (!GuideMotion.enabled) {
            locked()
            return
        }
        wordmark = Wordmark(left, right, Paint(paint), x, baseline, GuideMotion.now(), locked)
        invalidate()
    }

    /** True while the halves are still on their way. */
    private fun drawWordmark(canvas: Canvas, mark: Wordmark): Boolean {
        val t = GuideMotion.progress(mark.start, WORDMARK_MILLIS)
        if (t >= 1f) {
            wordmark = null
            // Views change when the halves lock, so that waits until this drawing is done.
            post { mark.locked() }
            return false
        }
        // Fast at first and slow at the end, so that the halves land softly, then click together.
        val left = 1f - GuideMotion.easeOut(t)
        val travel = width * WORDMARK_TRAVEL
        val colour = mark.paint.color
        mark.paint.color = GuideMotion.faded(colour, min(1f, t * WORDMARK_FADE_IN))
        canvas.drawText(mark.left, mark.x - travel * left, mark.baseline, mark.paint)
        canvas.drawText(mark.right, mark.x + mark.paint.measureText(mark.left) + travel * left, mark.baseline, mark.paint)
        mark.paint.color = colour
        return true
    }

    override fun onDraw(canvas: Canvas) {
        val reach = hypot(width.toFloat(), height.toFloat())
        val cx = width / 2f
        val cy = height / 2f
        var moving = false
        if (drawWash(canvas)) moving = true
        if (markStart >= 0) moving = drawMark(canvas, reach, cx, cy)
        wordmark?.let { if (drawWordmark(canvas, it)) moving = true }
        val each = sweeps.iterator()
        while (each.hasNext()) {
            val sweep = each.next()
            val t = GuideMotion.progress(sweep.start, GuideBackdrop.SWEEP_MILLIS)
            if (t >= 1f) {
                each.remove()
                continue
            }
            moving = true
            if (GuideMotion.now() < sweep.start) continue
            val front = -reach / 2 + reach * GuideMotion.easeOut(t)
            canvas.save()
            canvas.rotate(SWEEP_ANGLE, cx, cy)
            canvas.drawRect(-reach, cy + front - sweep.thickness / 2, reach * 2, cy + front + sweep.thickness / 2, cream)
            canvas.restore()
        }
        if (moving) postInvalidateOnAnimation()
    }

    private fun drawMark(canvas: Canvas, reach: Float, cx: Float, cy: Float): Boolean {
        val t = GuideMotion.progress(markStart, GuideBackdrop.SWEEP_MILLIS)
        val out = if (markEnd < 0) 0f else GuideMotion.progress(markEnd, MARK_OUT_MILLIS)
        if (out >= 1f) {
            markStart = -1
            markEnd = -1
            return false
        }
        // The artwork fills its 1080 square with room around it. This makes the shape itself about half of the screen.
        val side = min(width, height) * MARK_SCALE * (1f + out * MARK_OUT_GROWTH)
        val scale = side / 1080f
        canvas.save()
        // The mark is uncovered by the line, so it clips to what the line has passed.
        canvas.rotate(SWEEP_ANGLE, cx, cy)
        canvas.clipRect(-reach, -reach, reach * 2, cy + (-reach / 2 + reach * GuideMotion.easeOut(t)))
        canvas.rotate(-SWEEP_ANGLE, cx, cy)
        canvas.translate(cx - side / 2, cy - side / 2)
        canvas.scale(scale, scale)
        markPaint.color = GuideMotion.faded(markColour, 1f - out)
        canvas.drawPath(mark, markPaint)
        markPaint.color = GuideMotion.faded(GuideColours.CREAM, 1f - out)
        canvas.drawPath(line, markPaint)
        canvas.restore()
        return t < 1f || markEnd >= 0
    }

    private fun dp(value: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics)

    private companion object {
        const val THICKNESS = 5f
        /** The pass's wash: how long, when it peaks, and how strong at its peak. */
        const val WASH_MILLIS = 400L
        const val WASH_PEAK = .3f
        const val WASH_ALPHA = .85f
        /** The size of the mark's whole artwork, against the shorter side of the screen. */
        const val MARK_SCALE = 1.15f
        const val MARK_OUT_MILLIS = 340L
        const val MARK_OUT_GROWTH = .18f
        /** How long the two halves of the name take to fly together. */
        const val WORDMARK_MILLIS = 900L
        /** How far the halves start out, against the width of the screen. */
        const val WORDMARK_TRAVEL = .9f
        /** The halves are fully there after this part of the flight, divided into one. */
        const val WORDMARK_FADE_IN = 3f
        // From android/src/main/res/drawable/titankeys_icon_foreground.xml.
        const val MARK = "M757.7,328.4 L760.8,328.4 L602.1,540 L760.8,751.6 L657.8,751.6 L523.4,572.2 L523.4,751.6 L438.8,751.6 L438.8,600.9 Z " +
            "M382.7,328.4 L632,328.4 L568.5,413 L523.4,413 L523.4,507.8 L657.8,328.4 L760.8,328.4 L607.4,532.9 L538.3,592 L523.4,572.2 L523.4,604.7 L438.8,677 L438.8,413 L319.2,413 Z"
        const val LINE = "M289.8,756.2 L303.6,767.2 L808.6,335.8 L794.8,324.7 Z"

        /** Reads the simple moves and lines of the logo's path data. */
        fun logoPath(data: String) = Path().apply {
            for (part in data.split(' ')) {
                if (part == "Z") {
                    close()
                    continue
                }
                val (x, y) = part.substring(1).split(',').map { it.toFloat() }
                if (part[0] == 'M') moveTo(x, y) else lineTo(x, y)
            }
        }
    }
}

/** A real text field that says when its selection changes. */
/**
 * One chapter in the bar at the top: a tick for each of its slides, side by side (owner, v5.2), so you see where you are inside the
 * chapter. A passed slide's tick is filled, the slide you're on is half lit, and the rest wait, faint.
 */
private class GuideSegment(context: Context) : View(context) {
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG)
    private var on = 0
    private var off = 0
    private var passed = BooleanArray(0)
    private var current = -1
    /** The tick that a pass fills now, and how far, from 0 to 1, with a small glow that comes and goes. */
    private var filling = -1
    private var fill = 1f
    private var glow = 0f
    private var stepping: ValueAnimator? = null
    private val line = context.resources.displayMetrics.density * LINE_DP
    private val reach = context.resources.displayMetrics.density * GLOW_DP
    private val gap = context.resources.displayMetrics.density * TICK_GAP_DP

    /** The chapter's [passed] slides, in order, with [current] the one on the screen, or -1 for another chapter's. */
    fun paint(on: Int, off: Int, passed: BooleanArray, current: Int) {
        this.on = on
        this.off = off
        this.passed = passed
        this.current = current
        invalidate()
    }

    /** Fills tick [tick], with a small glow that comes and goes: the slide just passed. */
    fun advance(tick: Int) {
        stepping?.cancel()
        if (!GuideMotion.enabled || tick !in passed.indices) {
            filling = -1
            invalidate()
            return
        }
        filling = tick
        stepping = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = STEP_MILLIS
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener {
                val t = it.animatedFraction
                fill = t
                // Up quickly, then away.
                glow = if (t < .3f) t / .3f else 1f - (t - .3f) / .7f
                invalidate()
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    filling = -1
                    fill = 1f
                    glow = 0f
                    invalidate()
                }
            })
            start()
        }
    }

    override fun onDraw(canvas: Canvas) {
        val count = passed.size
        if (count == 0) return
        val top = (height - line) / 2
        val radius = line / 2
        val each = (width - gap * (count - 1)) / count
        for (tick in 0 until count) {
            val left = tick * (each + gap)
            val right = left + each
            pen.color = if (tick == current && !passed[tick]) GuideMotion.faded(on, CURRENT_ALPHA) else off
            canvas.drawRoundRect(left, top, right, top + line, radius, radius, pen)
            if (!passed[tick]) continue
            val filled = if (tick == filling) left + maxOf(line, each * fill) else right
            if (tick == filling && glow > 0f) {
                pen.color = GuideMotion.faded(on, GLOW_ALPHA * glow)
                val spread = reach * glow
                canvas.drawRoundRect(left - spread, top - spread, filled + spread, top + line + spread, radius + spread, radius + spread, pen)
            }
            pen.color = on
            canvas.drawRoundRect(left, top, filled, top + line, radius, radius, pen)
        }
    }

    private companion object {
        const val LINE_DP = 4f
        const val GLOW_DP = 4f
        const val GLOW_ALPHA = .35f
        const val STEP_MILLIS = 600L
        /** The room between two ticks of a chapter. Chapters are further apart. */
        const val TICK_GAP_DP = 2f
        /** How lit the slide you're on is, before it's passed. */
        const val CURRENT_ALPHA = .55f
    }
}

/** The orange check after a success line: it draws itself in, stroke by stroke, as [progress] goes from 0 to 1. */
private class CheckSpan(private val colour: Int) : android.text.style.ReplacementSpan() {
    var progress = 1f
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = android.graphics.Path()
    private val part = android.graphics.Path()

    override fun getSize(paint: Paint, text: CharSequence?, start: Int, end: Int, fm: Paint.FontMetricsInt?): Int {
        if (fm != null) paint.getFontMetricsInt(fm)
        return Math.round(paint.textSize * WIDTH)
    }

    override fun draw(canvas: Canvas, text: CharSequence?, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        val size = paint.textSize * SIZE
        val left = x + paint.textSize * GAP
        val base = y.toFloat()
        path.reset()
        path.moveTo(left, base - size * .45f)
        path.lineTo(left + size * .36f, base - size * .08f)
        path.lineTo(left + size, base - size * .86f)
        part.reset()
        val measure = android.graphics.PathMeasure(path, false)
        measure.getSegment(0f, measure.length * progress.coerceIn(0f, 1f), part, true)
        pen.color = colour
        pen.strokeWidth = paint.textSize * STROKE
        canvas.drawPath(part, pen)
    }

    private companion object {
        const val WIDTH = .78f
        const val SIZE = .5f
        const val GAP = .18f
        const val STROKE = .1f
    }
}

/** Room before a letter, [extra] wide: the gap's box sits in it, so the letter and the rest of the line move over. */
private class GapRoom(private val extra: Float) : android.text.style.ReplacementSpan() {
    override fun getSize(paint: Paint, text: CharSequence, start: Int, end: Int, metrics: Paint.FontMetricsInt?): Int {
        metrics?.let { paint.getFontMetricsInt(it) }
        return kotlin.math.ceil(extra + paint.measureText(text, start, end)).toInt()
    }

    override fun draw(canvas: Canvas, text: CharSequence, start: Int, end: Int, x: Float, top: Int, y: Int, bottom: Int, paint: Paint) {
        canvas.drawText(text, start, end, x + extra, y.toFloat(), paint)
    }
}

private class GuideField(context: Context) : EditText(context) {
    /** Android calls [onSelectionChanged] while it builds the view, so this has to work before it is set. */
    var changed: (() -> Unit)? = null

    /**
     * Scrolls by whole lines only, so the field always shows whole lines and never a sliced one at its top or a peek of the next at
     * its bottom. Android scrolls by pixels to bring the cursor into view; this rounds that to the nearest line that still shows the
     * cursor's line.
     */
    override fun scrollTo(x: Int, y: Int) {
        val own = layout
        val shown = maxLines
        // With grey text to type along to, the field shows the cursor's line and the next, so the reference text is always two
        // full lines where it has them, never cut to one (owner: "shouldn't the reference text be two lines?").
        val ghostly = if (ghost.isNotEmpty() && own != null && shown in 1 until Int.MAX_VALUE) ghostLayout(own) else null
        if (ghostly != null && ghostly.lineCount > shown) {
            val cursor = ghostly.getLineForOffset(selectionEnd.coerceIn(0, text.length))
            val top = minOf(cursor, ghostly.lineCount - shown).coerceAtLeast(0)
            super.scrollTo(x, ghostly.getLineTop(top))
            return
        }
        if (own == null || shown < 1 || shown == Int.MAX_VALUE || own.lineCount <= shown) {
            super.scrollTo(x, y)
            return
        }
        val near = own.getLineForVertical(y)
        val rounded = if (y - own.getLineTop(near) > (own.getLineTop(near + 1) - own.getLineTop(near)) / 2) near + 1 else near
        val cursor = own.getLineForOffset(selectionEnd.coerceAtLeast(0))
        val top = rounded.coerceIn(cursor - shown + 1, cursor).coerceIn(0, own.lineCount - shown)
        super.scrollTo(x, own.getLineTop(top))
    }

    /**
     * Grey text that carries on right after what's typed, as one paragraph with it: the same font, size and lines, wrapping where
     * the typed text would. It isn't in the field's text, so the keyboard never sees it. See [GuideActivity.showGhost].
     */
    var ghost = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
            // The lines shown follow the grey text too.
            post { scrollTo(scrollX, scrollY) }
        }
    var ghostColour = 0
    private var ghostLayout: StaticLayout? = null
    private var ghostKey = ""

    /**
     * The playground's text box has personality (owner: "a dark text box with personality (an orange accent)"): a thin orange bar
     * down its left, inside its padding.
     */
    var accent = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val accentPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The text that the slide marks in orange to aim at, by its characters, or null. See [GuideMemory.target]. */
    var target: IntRange? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG)

    /** The target is only underlined, with no wash, as on the steer slide, where a wash would look like a selection (owner, v5). */
    var underlineOnly = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /**
     * Where a symbol slide's gap is, in the text, or -1: an orange box the width of [gapSymbol], where the symbol goes (v5). The text
     * after it moves over by the box's width, so the box never sits on the next letters (owner, v5.3: it covered "c" and "4").
     */
    var gap = -1
        set(value) {
            if (field == value) return
            field = value
            makeRoom()
            invalidate()
        }

    /** The symbol the gap waits for, which sets the box's width. */
    var gapSymbol = ""

    /** The room made after the gap, on the letter that follows it, if any. */
    private var room: GapRoom? = null

    private fun makeRoom() {
        val own = text ?: return
        room?.let(own::removeSpan)
        room = null
        val at = gap
        if (at < 0 || at >= own.length) return
        room = GapRoom(gapWidth()).also { own.setSpan(it, at, at + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE) }
    }

    /** The gap's box: its symbol's width and a little either side, never narrower than a letter. */
    private fun gapWidth() = max(paint.measureText(gapSymbol.ifEmpty { "M" }), paint.measureText("n")) + resources.displayMetrics.density * 6

    /** The gap's box, on the line where it is, right where the cursor waits. */
    private fun drawGap(canvas: Canvas, own: android.text.Layout) {
        val at = gap
        if (at < 0 || at > text.length) return
        val line = own.getLineForOffset(at)
        val x = own.getPrimaryHorizontal(at)
        val unit = resources.displayMetrics.density
        val wide = gapWidth() - unit * 6
        canvas.save()
        canvas.translate(compoundPaddingLeft.toFloat(), extendedPaddingTop.toFloat())
        targetPaint.color = GuideMotion.faded(Accent.colour, GuideActivity.TARGET_WASH)
        canvas.drawRoundRect(x + unit * 3, own.getLineTop(line) + unit * 2, x + unit * 3 + wide, own.getLineBottom(line) - unit * 2,
            unit * 3, unit * 3, targetPaint)
        targetPaint.color = Accent.colour
        canvas.drawRect(x + unit * 3, own.getLineBottom(line) - unit * 2, x + unit * 3 + wide, own.getLineBottom(line).toFloat(), targetPaint)
        canvas.restore()
    }

    /** An orange line under the target, on each of its lines (design v2: the word to act on is underlined in orange). */
    private fun drawTarget(canvas: Canvas, own: android.text.Layout) {
        val aim = target ?: return
        val length = text.length
        if (aim.isEmpty() || aim.first < 0 || aim.last >= length) return
        val left = compoundPaddingLeft.toFloat()
        val top = extendedPaddingTop.toFloat()
        canvas.save()
        canvas.clipRect(left + scrollX, top + scrollY, (width - compoundPaddingRight + scrollX).toFloat(),
            (height - extendedPaddingBottom + scrollY).toFloat())
        canvas.translate(left, top)
        val underline = resources.displayMetrics.density * 2
        for (line in own.getLineForOffset(aim.first)..own.getLineForOffset(aim.last)) {
            val from = max(aim.first, own.getLineStart(line))
            val to = min(aim.last + 1, own.getLineEnd(line))
            if (to <= from) continue
            val x1 = own.getPrimaryHorizontal(from)
            val x2 = if (to >= own.getLineEnd(line)) own.getLineRight(line) else own.getPrimaryHorizontal(to)
            val lineBottom = own.getLineBottom(line).toFloat()
            targetPaint.color = Accent.colour
            val thick = underline * 1.5f
            canvas.drawRect(x1, lineBottom - thick, x2, lineBottom, targetPaint)
        }
        canvas.restore()
    }

    override fun onDraw(canvas: Canvas) {
        val own = layout
        // Only whole lines show: the tops of the line below the last one that fits never peek out at the bottom (owner, v5).
        canvas.save()
        if (own != null && maxLines in 1 until Int.MAX_VALUE) {
            val first = own.getLineForVertical(scrollY)
            if (first + maxLines < own.lineCount) {
                canvas.clipRect(scrollX.toFloat(), scrollY.toFloat(), (scrollX + width).toFloat(),
                    (extendedPaddingTop + own.getLineTop(first + maxLines)).toFloat())
            }
        }
        super.onDraw(canvas)
        canvas.restore()
        if (accent) {
            val unit = resources.displayMetrics.density
            accentPaint.color = currentTextColor.let { if (it == GuideColours.INK) GuideColours.INK else Accent.colour }
            canvas.drawRoundRect(scrollX + unit * 6, scrollY + unit * 14, scrollX + unit * 9, scrollY + height - unit * 14, unit * 2, unit * 2,
                accentPaint)
        }
        if (own == null) return
        drawTarget(canvas, own)
        drawGap(canvas, own)
        if (ghost.isEmpty()) return
        val ghostly = ghostLayout(own)
        // The same place the field draws its own text: inside its padding, scrolled with it, and only within its lines.
        val left = compoundPaddingLeft.toFloat()
        val top = extendedPaddingTop.toFloat()
        canvas.save()
        val first = ghostly.getLineForVertical(scrollY)
        val lastTop = if (maxLines in 1 until Int.MAX_VALUE) top + ghostly.getLineTop(minOf(first + maxLines, ghostly.lineCount)) else Float.MAX_VALUE
        canvas.clipRect(left + scrollX, top + scrollY, (width - compoundPaddingRight + scrollX).toFloat(),
            minOf((height - extendedPaddingBottom + scrollY).toFloat(), lastTop))
        canvas.translate(left, top)
        ghostly.draw(canvas)
        canvas.restore()
    }

    /** What's typed, invisible, then the grey text, laid out as one paragraph with the field's own text, so they wrap alike. */
    private fun ghostLayout(own: android.text.Layout): StaticLayout {
        val typed = text.toString()
        val key = "$typed\u0000$ghost\u0000${own.width}\u0000$ghostColour"
        return ghostLayout?.takeIf { ghostKey == key } ?: run {
            // What's typed, invisible, then the ghost: so the ghost starts exactly where the typed text ends, on its line.
            val built = SpannableStringBuilder(typed)
            if (typed.isNotEmpty()) built.setSpan(ForegroundColorSpan(Color.TRANSPARENT), 0, typed.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val start = built.length
            built.append(ghost)
            built.setSpan(ForegroundColorSpan(ghostColour), start, built.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            StaticLayout.Builder.obtain(built, 0, built.length, paint, own.width)
                .setAlignment(own.alignment)
                .setLineSpacing(lineSpacingExtra, lineSpacingMultiplier)
                .setIncludePad(includeFontPadding)
                .setBreakStrategy(breakStrategy)
                .setHyphenationFrequency(hyphenationFrequency)
                .build()
                .also { ghostLayout = it; ghostKey = key }
        }
    }

    /** A finger lifted from the field: the guide's steering slides have words for that. */
    var touched: (() -> Unit)? = null

    /**
     * The field keeps its selection: a touch on it moves no cursor, selects nothing and opens no menu of the text's own, and only
     * tells [touched] and brings the keyboard up, as a tap does. The word menu slide's TitanKeys stays selected (owner, 2026-11-13).
     */
    var holdsSelection = false

    override fun onSelectionChanged(selStart: Int, selEnd: Int) {
        super.onSelectionChanged(selStart, selEnd)
        changed?.invoke()
    }

    /**
     * Android's text view crashes on a touch while it has no layout for its text, which it can lack for a moment while the guide
     * changes the text or the screen under the finger: it places the cursor at -1. A touch then does nothing, and the next one works.
     */
    @android.annotation.SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: android.view.MotionEvent): Boolean {
        if (layout == null) return true
        if (holdsSelection) {
            if (event.actionMasked == android.view.MotionEvent.ACTION_UP) {
                context.getSystemService(android.view.inputmethod.InputMethodManager::class.java)?.showSoftInput(this, 0)
                touched?.invoke()
            }
            return true
        }
        if (event.actionMasked == android.view.MotionEvent.ACTION_UP) touched?.invoke()
        return try {
            super.onTouchEvent(event)
        } catch (error: IndexOutOfBoundsException) {
            true
        }
    }

    /**
     * The same for a long press, which needs a selection handle that a text view without a layout has not made. A field that keeps
     * its selection takes none either.
     */
    override fun performLongClick(): Boolean {
        if (layout == null || holdsSelection) return true
        return try {
            super.performLongClick()
        } catch (error: NullPointerException) {
            true
        }
    }
}

/**
 * The interactive guide. It opens after setup and sells the keyboard by having you use it: each step waits for the real gesture
 * on the real keyboard, in a real text field. Everything that a step says and checks is in [GUIDE_STEPS].
 *
 * A step starts on ink. When you do it, the screen sweeps to orange, the phone gives a pulse and a short line lands. The step then
 * stays, so you can try the gesture more, until you push Next. Next also moves on from a step that you do not want to do.
 *
 * Practice text teaches the keyboard nothing: the field asks for no personalised learning, like the recorder's field.
 */
class GuideActivity : Activity() {
    /** The same sizes at any display size or font size (FixedScale). */
    override fun attachBaseContext(base: Context) = super.attachBaseContext(FixedScale.wrap(base))

    private val main = Handler(Looper.getMainLooper())
    /**
     * The app's front page: the same screen with no steps, a free place to type and swipe. The line above the field still
     * suggests words, and the drawing of the keys still follows your finger. See [playground].
     */
    private val playground by lazy { intent.getBooleanExtra(PLAYGROUND, false) }
    /**
     * TitanKeys Debug only: the slide the touch simulator's checks open at, so a check of one slide needn't pass all the ones
     * before it. TitanKeys always starts at the first slide (owner, 2026-11-13), and never reads the extra.
     */
    private fun debugStartStep(): String? =
        if (!packageName.endsWith(".debug")) null
        else intent.getStringExtra(DEBUG_START_STEP)?.takeIf { id -> GUIDE_STEPS.any { it.id == id } }
    /** Opened straight at the end screen, as it was left: Back from a page the end opened came back here. See [openFromEnd]. */
    private val opensAtEnd by lazy { !playground && intent.getBooleanExtra(AT_END, false) }
    /** The playground that the end's Go type something opened: its Back goes back to the end, not out of the app. */
    private val playgroundFromEnd by lazy { playground && intent.getBooleanExtra(FROM_END, false) }
    /** The end shows as it was left, with the finale already played: see [opensAtEnd]. */
    private var endSettled = false
    private val preferences by lazy { getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE) }
    private val flow by lazy { GuideFlow(::readSettings) }
    private val haptics by lazy { Haptics(this) }
    private val input by lazy { getSystemService(InputMethodManager::class.java) }
    // Android's clipboard callback can outlive this activity and retain the manager's context.
    private val clipboard by lazy { applicationContext.getSystemService(ClipboardManager::class.java) }
    /** A copy, from the keyboard's fn and C or from anything else, as the copy slides wait for. */
    private val clipChanged = ClipboardManager.OnPrimaryClipChangedListener {
        val text = runCatching { clipboard.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() }.getOrNull().orEmpty()
        handle(KeyboardEvent.Copied(text))
    }

    private lateinit var root: FrameLayout
    private lateinit var backdrop: GuideBackdrop
    private lateinit var overlay: GuideOverlay
    /** The playground's show around its speed, behind the words. See [WpmEffectsView]. */
    private lateinit var effects: WpmEffectsView
    private lateinit var column: LinearLayout
    private lateinit var segments: LinearLayout
    private lateinit var next: TextView
    /** Once a slide passes: Next, big, full width, orange, above the keys, with a gentle pulse (owner, v5). */
    private lateinit var nextBig: TextView
    private var nextPulse: ValueAnimator? = null
    private lateinit var previous: TextView
    private lateinit var again: TextView
    /** The playground's ways out, to the written guide and to Settings. */
    private lateinit var guideAction: TextView
    private lateinit var settingsAction: TextView
    private var supportInvite: SupportInviteView? = null
    private var supportTotals: LongArray? = null
    private var checkSupportOnOpen = true
    private lateinit var close: ImageView
    private lateinit var title: TextView
    private lateinit var body: TextView
    private lateinit var hint: TextView
    private lateinit var offer: TextView
    private lateinit var field: GuideField
    private lateinit var keys: GuideKeyboardView
    private lateinit var chapter: TextView
    /** The playground's words a minute, small, in the header's middle. */
    private lateinit var wpmView: TextView
    /** The top bar, or the playground's header: a fixed height, always. */
    private lateinit var topBar: FrameLayout
    /** The content block, centred between the top bar and the keys. */
    private lateinit var block: LinearLayout
    /** The end's quiet way to the boring guide. */
    private lateinit var boringLink: TextView
    /** The slide's decoration, behind the content (design v2 §7). Never on the playground. */
    private lateinit var decor: GuideDecorView
    /** The decoration that waits for the slide to settle, and the one hidden under the leaving pop-up. */
    private var decorWaiting: String? = null
    private var decorUnderPopup: String? = null
    private val decorSettled = Runnable { if (leavePopup == null) decor.slide = decorWaiting else decorUnderPopup = decorWaiting }
    /** The line above the field that suggests what to type. */
    private lateinit var script: TextView
    /** Over the field: what a demonstration would do, in grey, without typing it. */
    private lateinit var phantom: TextView
    /** The instruction's line, with the chip that slides over it for a real mistake, and the room that is left above the keys. */
    private lateinit var instruction: FrameLayout
    /** The clown hunt's bar under the instruction, draining for [HUNT_DRAIN_SECONDS]. */
    private lateinit var huntBar: View
    /** When the clown hunt began, or -1 with no hunt on. */
    private var huntStart = -1L
    /** What the clown hunt has said: 1 its chip, 2 its hint too. */
    private var huntSaid = 0
    /** Each second of the clown hunt: the count-up, and its chip and hint when their time comes. */
    private val huntTick = object : Runnable {
        override fun run() {
            val hunt = flow.step.hunt
            // Away from the guide its clock stands still: see [onPause].
            if (huntStart < 0 || passed || hunt == null || !visible) return
            val seconds = huntSeconds()
            if (seconds >= HUNT_DRAIN_SECONDS) {
                huntBar.visibility = View.GONE
                // The count goes on the page's own line, when one shows (owner, M1).
                if (flow.stage == 1) body.text = huntLine(flow.liveLine() ?: flow.instruction, seconds)
            }
            // Each once, even if a tick comes late: the mockery, a subtle hint, then the hint and leave to skip (owner, v5).
            if (seconds >= HUNT_DRAIN_SECONDS && huntSaid < 1) {
                huntSaid = 1
                hinted(hunt.mock)
            }
            if (seconds >= HUNT_HINT_SECONDS && huntSaid < 2) {
                huntSaid = 2
                hinted(hunt.hint)
            }
            if (seconds >= HUNT_SKIP_SECONDS && huntSaid < 3) {
                huntSaid = 3
                hinted(hunt.skip)
            }
            main.postDelayed(this, 1000L - (SystemClock.uptimeMillis() - huntStart) % 1000L)
        }
    }
    private lateinit var chip: TextView
    private lateinit var spacer: View
    private lateinit var lowerSpacer: View
    /** The most room at the bottom that the keyboard took while the slides show, so the keys never jump. See the insets listener. */
    private var steadyBottom = 0
    /** The keyboard's own bottom inset, without a panel, and the bottom inset with a panel open, or 0 with none. */
    private var keyboardBottom = 0
    private var panelBottom = 0
    /** The end's two big buttons, in the middle, each with its line under it. */
    private lateinit var endButtons: LinearLayout
    /** The end's big button: go type something, in the playground (owner, v5: bigger, and first). */
    private lateinit var boringButton: TextView
    /** The finale: the summary, the acrostic and the logo. See [GuideFinale]. */
    private lateinit var finaleView: GuideFinaleView
    /** At the end, under the share switch: the guide from the start. */
    private lateinit var againLink: TextView
    private lateinit var shareButton: TextView
    private lateinit var shareLine: TextView
    /** A chapter's roast, over the whole screen, between chapters. */
    private lateinit var roastView: TextView

    private val keyboardChanges = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) = checkKeyboard()
    }
    private var stopEvents: (() -> Unit)? = null
    private var stopTrace: (() -> Unit)? = null
    /** Between a finished step and the next, events have no step to go to. */
    private var busy = true
    private var ready = false
    private var keyboardChecked = false
    private var started = false
    private var seeding = false
    private var panelOpen = false
    /** The keyboard's window has a panel's room, which can come before it says a panel is open. */
    private var panelRoom = false
    private var lastKey: String? = null
    private var travel = 0f
    private var lastPoint: FloatArray? = null
    /** A finger is on the touchpad now, as the trace last said: no demo plays meanwhile. */
    private var fingerDown = false
    private var tone = GuideTone.Ink
    /** The step is done, so the screen is orange and Next is filled. */
    private var passed = false
    /** Between two steps, Next does nothing. */
    private var changing = false
    /** A scenario's words show in place of the slide's title and instruction, until the user is back on track. */
    private var scenarioShown = false
    /** The scenario that shows is the idle one, which any action takes away. */
    private var idleShown = false
    /** Words that the next slide shows in place of its own, as it opens: going back, or coming back. */
    private var arrivalTitle: String? = null
    private var arrivalBody: String? = null
    /** The next slide opens done, as another slide did it already. */
    private var arriveDone = false
    /** A slide was on the screen before this one, so a panel open now was left from it. */
    private var enteredBefore = false
    /** The chapter of the slide on the screen, so that a slide in the same chapter carries the field on. */
    private var enteredChapter: GuideChapter? = null
    /** How many times the delete chapter's field was emptied, and the steering line's length as it was put in. */
    private var deleteResets = 0
    /** The word that the steering slides mark, in the field's text: see [pickSteerAim]. It moves with the cursor's copy of the line. */
    private var steerAim: IntRange? = null
    /** The cursor is in the steer slide's word, as last heard, so entering it is felt once. */
    private var inSteerAim = false
    /** Words that went on the mass deletion slide, counted on after it passed, until the finger lifts and the count stops. */
    private var regrets = 0
    private var regretsFrozen = false
    private var steerLength = 0
    /** The guide is typing a symbol's sentence, letter by letter. */
    private var autoTyping = false
    /** The next hint is a line of its own, as the box to tick is, and not a chip. */
    private var keepHint = false
    /** Alt is on, as the keyboard last said. */
    private var altOn = false
    private val idleOnce = Runnable { idle(IDLE_TITLE, -1) }
    /** The idle chip has shown on this slide, and the lock's chip too: each shows once a slide. */
    private var idleChipShown = false
    /** The lock's chips shown on this slide, so each shows once. */
    private val lockChips = HashSet<String>()
    /** The chip on the screen, since when, and the one that waits for it to end. */
    private var chipAt = 0L
    private var pendingChip: String? = null
    private val chipOver = Runnable { hideChip() }
    /** Which look the screen has: the guide's slides, one line each, or the playground's and setup's, which wrap. */
    private var guideLooks: Boolean? = null
    private val idleTwice = Runnable { idle(IDLE_AGAIN_TITLE, -1) }
    /** The line under the title once the slide is done: its own, or a scenario's that counted. */
    private var settledPraise = ""
    /** After the line that lands, the step's words come back, so you can read them while you try more. */
    private val settleReaction = Runnable {
        if (!passed) return@Runnable
        swapIn(title, flow.step.title, 0)
        // The line under the title reacts to what you just did, and never gives the next instruction.
        if (settledPraise.isNotEmpty()) body.text = settledPraise
        body.animate().alpha(1f).setDuration(FADE_MILLIS).start()
    }

    // Slide zero: setup. While a part is missing, it comes before the story. The guide opens the page for a part, watches for its
    // switch, closes the page and comes back by itself, then opens the next part after a short beat. See [SetupPart].

    /** The part of setup on the screen, or null when the guide is not setting up. */
    private var setupPart: SetupPart? = null
    /** The part whose Settings page is open now, which the guide watches. */
    private var openedPart: SetupPart? = null
    /** A part that opens by itself after a short beat, because the part before it was just done. */
    private var autoPart: SetupPart? = null
    /** Between a part that is done and the next one, nothing else moves setup on. */
    private var setupChanging = false
    private var visible = false
    private val settingUp get() = setupPart != null
    private val repairing get() = intent.hasExtra(REPAIR)
    private val repairFixture get() = AppBuild.kind(this) == "debug" && intent.getBooleanExtra(REPAIR_FIXTURE, false)
    private var repairs = 0

    private fun repairMissing() = SetupPart.entries.filterNot(::setupDone)
    private fun setupDone(part: SetupPart) =
        when {
            repairFixture -> PhoneSetup.mask(part) and repairs == 0
            repairing -> !PhoneSetup.needsRepair(this, part, repairs)
            else -> PhoneSetup.done(this, part)
        }

    private fun dismissRepair(part: SetupPart) {
        repairs = repairs and PhoneSetup.mask(part).inv()
    }

    /** When the guide started watching the part whose page is open: see [SETUP_WATCH_MILLIS]. */
    private var watchSince = 0L

    private val watchSetup = object : Runnable {
        override fun run() {
            val part = openedPart ?: return
            if (!setupDone(part)) {
                // A page left open for good doesn't keep the keyboard's process busy (#144): coming back here checks it anyway.
                if (SystemClock.uptimeMillis() - watchSince < SETUP_WATCH_MILLIS) main.postDelayed(this, SETUP_POLL_MILLIS)
                return
            }
            openedPart = null
            // The page was opened from here, so closing it brings the guide back. A page in a task of its own needs the guide sent for.
            finishActivity(SETUP_REQUEST)
            main.postDelayed({ if (!visible) bringBack() }, SETUP_RETURN_MILLIS)
            checkKeyboard()
        }
    }

    private val openAuto = Runnable {
        val part = autoPart ?: return@Runnable
        autoPart = null
        if (visible && setupPart == part && openedPart == null) openPart(part)
    }

    private var helpShown = false
    private val showHelp = Runnable { helpDue() }

    /** Keys down now, as the keyboard reported them: help waits while one is held. */
    private val heldKeys = HashSet<Int>()

    /**
     * Restarts the help's wait, on any input: help comes after a pause, never in the middle of trying (owner, v5.3). It comes
     * [HELP_AFTER_MILLIS] after the last input, then again every [HELP_REPEAT_MILLIS] while the slide still waits for that step
     * (owner, 2026-11-13: "the tap hint still needs to be sooner and more frequent").
     */
    private fun waitForHelp() {
        if (passed || flow.step.help == null) return
        main.removeCallbacks(showHelp)
        main.postDelayed(showHelp, helpWait())
    }

    private fun helpWait() = when {
        flow.step.helpTitle != null -> HELP_TITLE_AFTER_MILLIS
        helpShown -> HELP_REPEAT_MILLIS
        else -> HELP_AFTER_MILLIS
    }

    private fun helpDue() {
        // Never away from the guide: the help buzzed every 6 s in other apps (bug hunt 2.1, #1). [onResume] asks again.
        if (!visible) return
        // Never while a finger is down, a key is held or the word menu is open: "Hold, don't tap" showed with the menu open, and
        // the steer help mid-steer. It waits, and asks again.
        if (fingerDown || heldKeys.isNotEmpty() || GuideHooks.menuOpen?.invoke() == true) {
            main.postDelayed(showHelp, HELP_RECHECK_MILLIS)
            return
        }
        val step = flow.step
        val help = step.help
        // Each slide's help is about its first step: how to start the gesture. Past it, it would be wrong.
        if (help == null || passed || flow.stage != 0) return
        val again = helpShown
        helpShown = true
        if (step.helpTitle != null) showScenario(step.helpTitle, help) else {
            haptics.play(Haptic.GuideHint)
            // Each time it plays again, so it's seen again: the chip comes back in, and the slide's demonstration plays.
            if (again && ::chip.isInitialized && chip.visibility == View.VISIBLE && chip.text.toString() == help) hideChip(now = true)
            showHint(help)
            if (again && demoStart < 0) {
                main.removeCallbacks(startDemo)
                main.post(startDemo)
            }
            main.postDelayed(showHelp, HELP_REPEAT_MILLIS)
        }
        if (!again) offerFor(step)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repairs = savedInstanceState?.getInt(REPAIR) ?: intent.getIntExtra(REPAIR, 0)
        supportTotals = savedInstanceState?.getLongArray(SUPPORT_TOTALS)
        checkSupportOnOpen = savedInstanceState == null
        opened(this)
        GuideFonts.load(this)
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        window.setBackgroundDrawable(ColorDrawable(GuideColours.BLACK))
        window.setDecorFitsSystemWindows(false)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Color.TRANSPARENT
        setContentView(build())
        if (playground) {
            playgrounds += java.lang.ref.WeakReference(this)
            playgroundStarting = -PLAYGROUND_QUIET_MILLIS
        } else guidesOpen++
        // During setup another keyboard may still be the phone's keyboard, and it would cover the slide.
        if (!repairing && PhoneSetup.missing(this, guide = !playground).isEmpty()) field.requestFocus() else keyboardShown(false)
        field.changed = ::fieldChanged
        field.touched = ::fieldTouched
        field.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = fieldChanged()
        })
        // The guide always starts from its first slide, never where it was left (owner, 2026-11-13: "everytime I click on the guide,
        // i shd start from the beginning. no saved slide."). A place kept by an older build is cleared.
        preferences.edit().remove(RESUME).apply()
        flow.start(debugStartStep())
        applyTone(GuideTone.Ink)
        backdrop.show(backgroundOf(tone))
        for (view in listOf(title, body, hint, offer, next, previous, chapter, again, close, segments, script, field, keys)) view.alpha = 0f
    }

    override fun onResume() {
        super.onResume()
        visible = true
        // The same playground in sight again still has its text: what it kept is for a new one only.
        if (playgroundKept?.from?.get() === this) playgroundKept = null
        // Back from a Settings page with its part still not done: say what to do there, and wait for the button.
        openedPart?.let { part ->
            openedPart = null
            main.removeCallbacks(watchSetup)
            if (!setupDone(part)) {
                // A part that can be passed over keeps its Not now in the hint line, so its help takes the body's place.
                if (part.skip != null) {
                    part.help?.let { swapIn(body, it, 0) }
                    showSetupSkip(part)
                } else part.help?.let(::showHint)
            }
        }
        if (autoPart != null) {
            main.removeCallbacks(openAuto)
            main.postDelayed(openAuto, SETUP_AUTO_MILLIS)
        }
        if (stopEvents == null) stopEvents = KeyboardEvents.listen { event -> runOnUiThread { handle(event) } }
        if (stopTrace == null) stopTrace = Trace.listen { message -> trace(message) }
        // A word that comes out different gets the script's word on the strip, so the line above is always one touch away.
        // The playground is free typing, so there the strip keeps to your own words.
        // Only where there's text to type along to: elsewhere the bar keeps to your own words.
        if (!playground) GuideHooks.script = { before ->
            // Past the end of the slide's line there's nothing more to type along to: room to play, with no word forced.
            val next = passage.track(typedSince(before)).next
            if (!hasText() || next >= flow.step.text.split(' ').count { it.isNotEmpty() }) "" else GuideScript.letters(passage.wordAt(next))
        }
        contentResolver.registerContentObserver(Settings.Secure.getUriFor(Settings.Secure.DEFAULT_INPUT_METHOD), false, keyboardChanges)
        clipboard.addPrimaryClipChangedListener(clipChanged)
        // Back from the disclosure: the end screen shows the answer, or keeps asking.
        if (ready && flow.finished && !playground) showEndChoices()
        // Back on a slide: its lock and its bar again.
        if (ready && started && !playground && !settingUp && !flow.finished && guideLooks == true) {
            GuideHooks.lessons = flow.step.lessons
            GuideHooks.barSides(flow.step.sides)
        }
        val entering = enterWhenBack
        entering?.let(::enter)
        // Back on the paste slide: its words go on the clipboard again (entering it does this itself).
        if (entering == null && ready && started && !passed && !changing && !flow.finished) flow.step.clip?.let(::putGuideClip)
        resumeTimers()
    }

    /** The slide to enter once the guide is in sight again, when its change landed while it wasn't. See [enter]. */
    private var enterWhenBack: GuideStep? = null

    /** When the guide last went out of sight, for the clown hunt's clock to stand still meanwhile, or -1. */
    private var pausedAt = -1L

    /**
     * Every timer of the slide stops as the guide goes out of sight, Home, another app or the screen off (bug hunt 2.1, #1: the
     * help buzzed every 6 s in other apps, the demo drew on, and the clown hunt's tick vibrated at 20, 35 and 50 s). Away from the
     * guide nothing of it plays, and the keyboard is as it always is.
     */
    private fun stopTimers() {
        endDemo()
        for (timer in listOf(showHelp, startDemo, demoTick, huntTick, idleOnce, idleTwice, menuHint)) main.removeCallbacks(timer)
        pausedAt = SystemClock.uptimeMillis()
    }

    /**
     * Back in sight: the slide's timers start again, as after any input. The help waits its time, the demo its quiet moment, and the
     * clown hunt goes on from where it stood.
     */
    private fun resumeTimers() {
        val since = if (pausedAt < 0) 0L else SystemClock.uptimeMillis() - pausedAt
        pausedAt = -1L
        if (!ready || !started || playground || settingUp || flow.finished || changing) return
        acted()
        waitForHelp()
        if (huntStart >= 0 && !passed) {
            huntStart += since
            main.postDelayed(huntTick, 1000L - (SystemClock.uptimeMillis() - huntStart) % 1000L)
        }
    }

    /** The keyboard as it always is: nothing locked, and the bar with all its words. */
    private fun unlockKeyboard() {
        GuideHooks.lessons = null
        GuideHooks.barSides(true)
    }

    override fun onPause() {
        super.onPause()
        visible = false
        // The lock and the bar's look are the guide's own: anywhere else the keyboard is as it always is.
        unlockKeyboard()
        stopEvents?.invoke()
        stopEvents = null
        stopTrace?.invoke()
        stopTrace = null
        GuideHooks.script = null
        contentResolver.unregisterContentObserver(keyboardChanges)
        clipboard.removePrimaryClipChangedListener(clipChanged)
        stopTimers()
        // Away from the guide, your clipboard is your own again; the paste slide puts its words back as you return.
        giveClipBack()
        // A hidden playground keeps no clock going; its speed starts over when you type again.
        main.removeCallbacks(wpmTick)
        if (playground) calmWpm()
        // Out of sight, the playground keeps what you typed for the one that shows next: opening TitanKeys from the launcher brings
        // the app's own screen to the front, which closes the playground over it (singleTask), and the front page opens a new one
        // (Master, phone checks: "hello" was gone after Home every time). Back leaves the app, and leaves nothing to come back to.
        if (playground && started && !settingUp && !leftByBack)
            playgroundKept = PlaygroundKept(field.text.toString(), field.selectionEnd, passage, passageFrom, passageText, passageSource,
                java.lang.ref.WeakReference(this))
    }

    /** Back on the front page left the app: the next playground starts empty. */
    private var leftByBack = false

    override fun onDestroy() {
        if (playground) playgrounds.removeAll { it.get().let { open -> open == null || open === this || open.isDestroyed } }
        if (playground) Log.d(TAG, "playground closed: finishing $isFinishing, told ${playgroundExit != null}")
        // Closed by something else, such as a link that opens the app's own screen over it: the front page opens it again.
        if (playground && isFinishing) {
            playgroundExit?.invoke(PLAYGROUND_CLOSED)
            playgroundExit = null
        }
        // The front page asked for the playground while this guide was open, so it opens now that the guide has closed.
        if (!playground) {
            guidesOpen--
            if (guidesOpen == 0 && isFinishing) waitingPlayground?.let { open ->
                waitingPlayground = null
                // Not [main], whose messages this guide drops as it closes.
                Handler(Looper.getMainLooper()).post { runCatching(open) }
            }
        }
        GuideHooks.nearMiss = false
        giveClipBack()
        // A guide that closes waits for Accessibility no more. One that Android only took down while you were in Settings still does.
        if (isFinishing) awaitingAccessibility = false
        unlockKeyboard()
        GuideHooks.stripDemo(null)
        GuideHooks.stripPoint(null)
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        if (!repairFixture) PhoneSetup.observe(this)
        // Really back in the guide, it waits for Accessibility no more: an abandoned step must never bring a guide back later, when
        // TitanKeys is turned on from Settings (bug hunt 2.1, #20). Not onResume, which also runs for a moment as the disclosure's
        // answer opens the Accessibility page; the window only gets focus once you're here.
        awaitingAccessibility = false
        // The keyboard list can close without a change, so this checks each time the guide comes back.
        checkKeyboard()
        if (playground && started) showSupportInvite()
        // During setup there is nothing to type yet, and another keyboard would cover the slide.
        if (settingUp || supportInvite != null) return
        // The finale and the end have no field: the keyboard stays down, also back from the share screen, so its bar never shows
        // there and nothing jumps when it goes (Master, 2026-11-13: the bar showed, and the buttons dropped 88 px as it hid).
        keyboardShown(keyboardHere())
        // The playground back in front has its field focused, as when it first opened: once laid out, if the focus didn't take
        // (phone check, 2026-11-16: reopened over TitanKeys' own screen, typing reached the field, but it wasn't focused).
        if (playground) focusPlaygroundField()
    }

    /** The playground's field takes the focus once it's laid out, if it hasn't got it: a field not laid out yet can't take it. */
    private fun focusPlaygroundField() {
        field.post {
            if (isFinishing || isDestroyed || settingUp || supportInvite != null || field.isFocused) return@post
            field.isFocusable = true
            field.isFocusableInTouchMode = true
            field.requestFocus()
        }
    }

    @Deprecated("Back reaches an activity here, because the app does not opt in to predictive back")
    override fun onBackPressed() {
        if (supportInvite != null) {
            closeSupportInvite(openSupport = false)
            return
        }
        // Back goes to the step before, like the Back button. From the first step or the ending it leaves the guide.
        // With the leaving pop-up open, Back closes it: you stay.
        if (leavePopup != null) {
            closeLeavePopup()
            return
        }
        if (changing) return
        // The playground that the end opened goes back to the end: the app's page under it opens the guide there again.
        if (playgroundFromEnd && !settingUp) leavePlayground(PLAYGROUND_BACK)
        // The playground is the front page, so Back leaves the app, as it does from any app's front page.
        else if (playground && !settingUp) {
            playgroundExit = null
            leftByBack = true
            playgroundKept = null
            finishAffinity()
        } else if (settingUp) leave()
        else {
            if (ready && !flow.finished) preferences.edit().putBoolean(LEFT_EARLY, true).apply()
            leave()
        }
    }

    // The screen.

    private fun build(): View {
        root = FrameLayout(this)
        backdrop = GuideBackdrop(this)
        overlay = GuideOverlay(this)
        effects = WpmEffectsView(this).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            // Each flash of the playground's lightning hits as it shows.
            flashed = { if (playground) moments.flash(showing)?.let(::playMoment) }
        }
        keys = GuideKeyboardView(this)
        title = TextView(this).apply {
            typeface = HEAVY
            gravity = Gravity.BOTTOM or Gravity.START
            includeFontPadding = false
            letterSpacing = DISPLAY_SPACING
            // The owner's titles and scenarios run long: three lines, smaller if they need it, rather than cut words.
            maxLines = 3
            setAutoSizeTextTypeUniformWithConfiguration(TITLE_SMALLEST, TITLE_LARGEST, 2, TypedValue.COMPLEX_UNIT_DIP)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        body = TextView(this).apply {
            typeface = MEDIUM
            gravity = Gravity.TOP or Gravity.START
            includeFontPadding = false
            maxLines = 5
            setAutoSizeTextTypeUniformWithConfiguration(BODY_SMALLEST, BODY_LARGEST, 1, TypedValue.COMPLEX_UNIT_DIP)
        }
        hint = TextView(this).apply {
            typeface = MEDIUM
            includeFontPadding = false
            maxLines = 3
            visibility = View.GONE
            setPadding(dp(12), dp(8), dp(12), dp(8))
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
        }
        offer = TextView(this).apply {
            typeface = HEAVY
            gravity = Gravity.CENTER
            maxLines = 2
            visibility = View.GONE
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
            onPress(haptics) { offerPressed() }
        }
        // Under the field, on the right (design v2): a quiet "Skip" in the Label style, which shows once the slide has had 10 s or a
        // hint, and once the slide is passed, an orange "Next" pill in the same place. Never in the top bar.
        next = TextView(this).apply {
            text = SKIP_LABEL
            typeface = HEAVY
            gravity = Gravity.CENTER
            includeFontPadding = false
            maxLines = 1
            isAllCaps = true
            letterSpacing = LABEL_SPACING
            minHeight = dp(TOUCH)
            setPadding(dp(16), 0, dp(16), 0)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(LABEL_TYPE))
            onPress(haptics) { nextPressed() }
        }
        chip = TextView(this).apply {
            typeface = MEDIUM
            maxLines = 1
            isSingleLine = true
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER_VERTICAL
            includeFontPadding = false
            visibility = View.GONE
            setPadding(dp(CHIP_SIDE), dp(CHIP_TOP), dp(CHIP_SIDE), dp(CHIP_TOP))
            setTextColor(GuideColours.CREAM)
            background = chipBackground()
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
        }
        previous = TextView(this).apply {
            text = "Back"
            typeface = HEAVY
            gravity = Gravity.CENTER
            maxLines = 1
            setPadding(dp(16), dp(12), dp(16), dp(12))
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
            onPress(haptics) { backPressed() }
        }
        field = GuideField(this).apply {
            typeface = MEDIUM
            setTextColor(GuideColours.INK)
            setHintTextColor(GuideMotion.faded(GuideColours.INK, .45f))
            // A selection is cream, so it never reads as the orange words a slide marks to aim at (owner, v5.3).
            highlightColor = GuideMotion.faded(GuideColours.CREAM, SELECTION_ALPHA)
            // No Cut, Copy or Paste toolbar: it covered the instructions, stayed into the next slide, and its Cut and Paste went
            // round the slides' locks (owner, v5.3). Copy and paste are fn and C or V, as the guide teaches.
            val noToolbar = object : android.view.ActionMode.Callback {
                override fun onCreateActionMode(mode: android.view.ActionMode, menu: android.view.Menu) = false
                override fun onPrepareActionMode(mode: android.view.ActionMode, menu: android.view.Menu) = false
                override fun onActionItemClicked(mode: android.view.ActionMode, item: android.view.MenuItem) = false
                override fun onDestroyActionMode(mode: android.view.ActionMode) = Unit
            }
            customSelectionActionModeCallback = noToolbar
            customInsertionActionModeCallback = noToolbar
            setTextCursorDrawable(GradientDrawable().apply {
                setColor(Accent.colour)
                setSize(dp(2), dp(24))
            })
            background = GradientDrawable().apply {
                setColor(GuideColours.CREAM)
                cornerRadius = dp(FIELD_CORNER).toFloat()
            }
            setPadding(dp(FIELD_PAD), dp(FIELD_PAD), dp(FIELD_PAD), dp(FIELD_PAD))
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(FIELD_TYPE))
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_ENTER_ACTION
            minLines = 1
            maxLines = 2
            hint = FIELD_HINT
            // Lets the keyboard know this field. The playground is a real field, with the real word menu, so it has its own mark
            // and only shares the drawing of the keys with the guide. See [GuideHooks].
            privateImeOptions = if (playground) GuideHooks.PLAYGROUND else GuideHooks.FIELD
            isVerticalScrollBarEnabled = false
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
        }
        // The same text settings as the field, so that the grey words line up with the real ones.
        phantom = TextView(this).apply {
            breakStrategy = field.breakStrategy
            hyphenationFrequency = field.hyphenationFrequency
            typeface = field.typeface
            setTextSize(TypedValue.COMPLEX_UNIT_PX, field.textSize)
            setPadding(field.paddingLeft, field.paddingTop, field.paddingRight, field.paddingBottom)
            gravity = field.gravity
            includeFontPadding = field.includeFontPadding
            setLineSpacing(field.lineSpacingExtra, field.lineSpacingMultiplier)
            letterSpacing = field.letterSpacing
            isClickable = false
            isFocusable = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        // The line to type along to (design v2): Body, exactly two lines, with no box of its own. The passage moves a whole line at a
        // time. See [showScript].
        script = TextView(this).apply {
            typeface = MEDIUM
            includeFontPadding = false
            setLines(PROMPT_LINES)
            isVerticalScrollBarEnabled = false
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
            contentDescription = "Text to type"
        }
        // The top bar's left: the chapter and its place, in the Label style (`DELETE · 2/4`). On the playground, the wordmark.
        chapter = TextView(this).apply {
            typeface = HEAVY
            includeFontPadding = false
            letterSpacing = LABEL_SPACING
            maxLines = 1
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(LABEL_TYPE))
        }
        // The playground's words a minute: a small Label counter in the header's empty middle (design v2).
        wpmView = TextView(this).apply {
            typeface = HEAVY
            includeFontPadding = false
            gravity = Gravity.CENTER
            letterSpacing = LABEL_SPACING
            maxLines = 1
            visibility = View.INVISIBLE
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(LABEL_TYPE))
        }
        // No slide ticks any more (design v2): the place in the chapter is in the label. The bar is kept, unseen, for its bookkeeping.
        segments = LinearLayout(this).apply { visibility = View.GONE }
        for (chapter in flow.barChapters) segments.addView(GuideSegment(this),
            LinearLayout.LayoutParams(0, dp(SEGMENT_HEIGHT + 2 * SEGMENT_GLOW), flow.idsOf(chapter).size.coerceAtLeast(1).toFloat()))
        // Start again lives in the ✕ pop-up now (design v2): this one is never shown.
        again = topAction("Start again") { startAgain() }.apply { visibility = View.GONE }
        guideAction = topAction("Guide") {
            if (playground) leavePlayground(PLAYGROUND_GUIDE) else {
                startActivity(Connected.pageIntent(this, BORING_GUIDE))
                finish()
            }
        }.apply { visibility = View.GONE }
        settingsAction = topAction("Settings") { leavePlayground(PLAYGROUND_SETTINGS) }.apply { visibility = View.GONE }
        // ✕ on the right: a 24 dp icon in a 48 dp target.
        close = ImageView(this).apply {
            setImageResource(R.drawable.panel_close)
            contentDescription = "Close"
            setPadding(dp((CLOSE_SIZE - CLOSE_ICON) / 2), dp((CLOSE_SIZE - CLOSE_ICON) / 2), dp((CLOSE_SIZE - CLOSE_ICON) / 2), dp((CLOSE_SIZE - CLOSE_ICON) / 2))
            onPress(haptics) { confirmLeave() }
        }
        boringButton = bigButton(END_NEXT) {
            preferences.edit().remove(RESUME).apply()
            openFromEnd(END_PLAY)
        }
        // A real button, outlined, not fine print (owner, v5.2).
        againLink = bigButton(AGAIN_LINK) { startAgain() }.apply {
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
            setPadding(dp(16), dp(12), dp(16), dp(12))
        }
        // The way to the boring guide, at the end: a quiet text button under the others (design v2: nothing but ✕ in the top bar).
        boringLink = TextView(this).apply {
            text = BORING_GUIDE_LABEL
            typeface = HEAVY
            gravity = Gravity.CENTER
            includeFontPadding = false
            isAllCaps = true
            letterSpacing = LABEL_SPACING
            maxLines = 1
            minHeight = dp(TOUCH)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(LABEL_TYPE))
            onPress(haptics) { nextPressed() }
        }
        finaleView = GuideFinaleView(this).apply {
            visibility = View.GONE
            beat = { haptics.celebrate() }
            over = { showEndChoices() }
        }
        // A switch: on opens the share policy, to agree there; off is at once.
        shareButton = bigButton(SHARE_OFFER, haptic = null) {
            if (Contributions.enabled(this)) {
                Contributions.enabled(this, false)
                // A switch turned off lets go; on is agreed on the share policy page, which plays its own.
                haptics.play(Haptic.AppSwitchOff)
                showEndChoices()
            } else {
                // Opening the policy is a plain press.
                haptics.play(Haptic.AppPress)
                openShare()
            }
        }
        shareLine = underLine()
        endButtons = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            visibility = View.GONE
            addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
                if (bottom - top != oldBottom - oldTop && atEnd()) post { placeEnd() }
            }
            addView(boringButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(shareButton, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
            addView(shareLine, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(4) })
            addView(againLink, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
            })
            addView(boringLink, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(4)
            })
        }
        roastView = TextView(this).apply {
            typeface = HEAVY
            gravity = Gravity.CENTER
            includeFontPadding = false
            letterSpacing = DISPLAY_SPACING
            visibility = View.GONE
            setPadding(dp(GUTTER * 2), 0, dp(GUTTER * 2), 0)
            setAutoSizeTextTypeUniformWithConfiguration(TITLE_SMALLEST, ROAST_LARGEST, 2, TypedValue.COMPLEX_UNIT_DIP)
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            onPress(haptics) { endRoast() }
        }
        // The top bar (design v2): 48 dp, the chapter on the left and ✕ on the right, and nothing else. On the playground it is the
        // 56 dp header: the wordmark on the left, the words a minute in the middle, and Guide and Settings on the right. Its height
        // is fixed, so nothing in it ever changes its size.
        val actionsRow = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(chapter, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(guideAction, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(settingsAction, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(8)
            })
            addView(close, LinearLayout.LayoutParams(dp(CLOSE_SIZE), dp(CLOSE_SIZE)).apply { marginEnd = -dp((CLOSE_SIZE - CLOSE_ICON) / 2) })
        }
        topBar = FrameLayout(this).apply {
            addView(actionsRow, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(wpmView, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER))
        }
        // Kept for the code that still names it; Next is [next] now, in one place.
        nextBig = bigButton("Next") { nextPressed() }.apply { visibility = View.GONE }
        // Under the field: an offer to turn on a setting, if a step needs one, on the left, and Skip or Next on the right.
        val actions = LinearLayout(this).apply {
            // The playground has neither an offer nor Skip or Next, so the row and its 16 dp go, for the keys' room (owner,
            // 2026-11-13: the front page's keys lost their bottom row to the bar).
            if (playground) visibility = View.GONE
            gravity = Gravity.CENTER_VERTICAL or Gravity.END
            // Next rises 8 dp into place and pulses to 112% as it shows: both go past this row's edges, which cut it off
            // (owner, 2026-11-21: "The next button gets cropped when it shows up").
            clipChildren = false
            clipToPadding = false
            addView(offer, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(next, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                marginStart = dp(12)
            })
        }
        instruction = FrameLayout(this).apply {
            addView(body, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            addView(chip, FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.START or Gravity.CENTER_VERTICAL))
            huntBar = View(context).apply {
                // A progress bar is never orange (design v2): it's the muted grey.
                background = rounded(GuideColours.MUTED, Radii.SMALL)
                pivotX = 0f
                visibility = View.GONE
            }
            addView(huntBar, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3), Gravity.BOTTOM))
        }
        spacer = View(this)
        lowerSpacer = View(this)
        // The content block: title, instruction, the line to type along to, the field and Skip or Next, centred in the free room
        // between the top bar and the keys, with at least 24 dp above and below (design v2). It fades and rises as a slide changes;
        // the keys stay put.
        block = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Next is its last row, so its rise and pulse go past the block's bottom too: nothing here may cut them off.
            clipChildren = false
            clipToPadding = false
            addView(title, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(instruction, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
            addView(hint, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            addView(script, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
            addView(FrameLayout(context).apply {
                addView(field, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                addView(phantom, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(24) })
            addView(actions, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(16) })
        }
        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // The keys reach past the column's sides to the screen's edges: nothing may clip them there (owner: Q, A, alt, P and
            // Backspace were cut by the margin).
            clipToPadding = false
            clipChildren = false
            addView(topBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(if (playground) HEADER else TOP_BAR)))
            // What needs you, at the top of the front page (#174): a touch opens Settings > Notices.
            if (playground) FrontNotices.markSettings(settingsAction, intent.getStringArrayListExtra(NOTICES).orEmpty().isNotEmpty())
            if (playground) FrontNotices.view(this@GuideActivity, intent.getStringArrayListExtra(NOTICES).orEmpty()) {
                leavePlayground(PLAYGROUND_NOTICES)
            }?.let { addView(it, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)) }
            addView(spacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { topMargin = dp(BLOCK_ROOM) })
            addView(block, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(lowerSpacer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f).apply { bottomMargin = dp(BLOCK_ROOM) })
            addView(keys, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0))
            addView(endButtons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(12)
                bottomMargin = dp(BLOCK_ROOM)
            })
        }
        root.clipChildren = false
        root.addView(backdrop, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // The slide's decoration (design v2 §7): above the background, behind everything else, clear of everything we draw. It reads
        // their places on every frame, so it follows the layout, a chip in the instruction's place and Next as it appears. None on
        // the playground.
        decor = GuideDecorView(this).apply {
            visibility = if (playground) View.GONE else View.VISIBLE
            keepOutOf(listOf(topBar, title, body, chip, hint, script, field, next, offer, keys, endButtons), floor = keys)
        }
        root.addView(decor, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(effects, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(finaleView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(roastView, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(column, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.addView(overlay, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        root.setOnApplyWindowInsetsListener { _, insets ->
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime())
            // The top bar starts right under the status bar: it is 48 dp tall, and its words sit in its middle.
            val top = bars.top
            // On the slides the keys stay where they are: the keyboard's bar hides for a moment as a slide changes, and the room it
            // gives back would drop the keys by its height (owner, 2026-11-11). They keep the most room the keyboard took.
            // Only the keyboard's own height counts: an open panel is much taller, and keeping its room after it closed squashed the
            // keys and left a gap for the rest of the guide (owner, v5: slide 12). The panel's room counts only while it's open.
            val room = GuideRoom.room(bars.bottom, panelOpen, steadyBottom, dp(PANEL_EXTRA), keep = guideLooks == true || playground,
                follow = playground)
            // A panel's room arrives before the keyboard says the panel is open: the drawing hides at once, so its rows never peek
            // above the panel or get cut by it (owner, v5.3).
            panelRoom = room.sized
            if (room.sized && ::keys.isInitialized) keys.visibility = keysVisibility(keys.layoutParams.height)
            steadyBottom = room.steady
            // The keys sit right on the keyboard's bar, edge to edge, as the real keys sit right under the screen.
            keyboardBottom = room.keyboard
            panelBottom = room.panel
            // On a slide and on the playground a panel moves nothing (Master, 2026-11-13: on build #10 a slide's title, instruction
            // and field dropped 33 dp as Sym opened; on build #12 the playground's did too, and flashed lower still for a frame at
            // every opening and closing): the padding stays the keyboard's own, and the drawing of the keys keeps its room under the
            // panel, whether the panel's room or the keyboard's word comes first. See GuideRoom.
            val bottom = GuideRoom.padding(still(), panelOpen, keyboardBottom, panelBottom)
            val corners = Corners.of(insets, display)
            val corner = corners.topInset(top.toFloat())
            // 24 dp side margins (design v2), or more where the screen's rounded corners need it.
            column.setPadding(maxOf(dp(BLOCK_SIDE) + bars.left, corner), top, maxOf(dp(BLOCK_SIDE) + bars.right, corner), bottom)
            fitKeys()
            insets
        }
        root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitKeys() }
        // The end's buttons hang from the column's bottom padding, which the keyboard's bar can change after the end was laid out:
        // left alone, they rose by that much over BUILT FOR TITAN 2 ELITE (pre-release, build #8). Any new layout places them again.
        column.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> if (atEnd()) column.post { placeEnd() } }
        // What falls passes behind the words and the field, so they always sit on top, and stays in the content between the top
        // bar and the keys (Master, 2026-11-13: the 🌱 and the cheat rain on the field and the header; the paste lesson's burst
        // over the title, the status bar and the keys). The plant grows between the field and the keys.
        effects.behind = listOf(title, body, chip, hint, script, field, next, offer)
        effects.below = topBar
        effects.above = keys
        effects.sproutOver = field
        effects.sproutUnder = keys
        effects.shaking = { tip, dx, dy ->
            wpmView.rotation = tip
            column.translationX = dx
            column.translationY = dy
        }
        return root
    }

    /**
     * The guide's slides (design v2) have fixed heights and nothing reflows: the title in Display, upper case, one line, shrinking
     * to 80% rather than wrapping (further only as a last resort, [TITLE_FLOOR], never cut); the instruction in Body, one line; the field exactly two lines (owner). Setup wraps its words
     * over two lines of title and four of instruction, in the same type. The playground has its own look, [playgroundLook].
     */
    private fun guideLook(guide: Boolean) {
        if (guideLooks == guide) return
        guideLooks = guide
        val titlePx = px(DISPLAY)
        val bodyPx = px(BODY_TYPE)
        val titleLines = if (guide) TITLE_LINES else SETUP_TITLE_LINES
        val bodyLines = if (guide) BODY_LINES else SETUP_BODY_LINES
        title.visibility = View.VISIBLE
        title.letterSpacing = DISPLAY_SPACING
        title.isSingleLine = false
        // After setSingleLine, which replaces the transformation and so wiped the capitals: titles were in sentence case on the
        // phone while every render showed them upper case (owner's own call: "all upper case").
        title.isAllCaps = true
        title.maxLines = titleLines
        title.ellipsize = null
        title.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        shrinkToFit(title, (titlePx * TITLE_FLOOR).toInt(), titlePx.toInt())
        title.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, titleLines * lineHeight(HEAVY, titlePx))
        body.isSingleLine = false
        body.maxLines = bodyLines
        body.ellipsize = null
        body.gravity = (if (guide) Gravity.CENTER_VERTICAL else Gravity.TOP) or Gravity.START
        shrinkToFit(body, (bodyPx * SHRINK).toInt(), bodyPx.toInt())
        // The hint chip takes the instruction's place, at the same size (design v2).
        chip.setTextSize(TypedValue.COMPLEX_UNIT_PX, bodyPx)
        instruction.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
            maxOf(bodyLines * lineHeight(MEDIUM, bodyPx), lineHeight(MEDIUM, bodyPx) + 2 * dp(CHIP_TOP))).apply { topMargin = dp(12) }
        field.hint = if (guide) null else FIELD_HINT
        if (!guide) field.ghost = ""
        fieldLook(FIELD_LINES)
    }

    /**
     * The playground (design v2 §3), in the guide's own format (owner, 2026-11-13: "a title and a description"): the title in
     * Display, upper case, one line, shrinking to fit, and never changing; 12 dp under it the description in Body, which the
     * comments on your speed replace; 24 dp on, the line to type along to, two lines; and the text box, three lines.
     */
    private fun playgroundLook() {
        val bodyPx = px(BODY_TYPE)
        val titlePx = px(DISPLAY)
        title.visibility = View.VISIBLE
        title.letterSpacing = DISPLAY_SPACING
        title.isSingleLine = true
        // After setSingleLine, which replaces the transformation and would wipe the capitals.
        title.isAllCaps = true
        title.maxLines = 1
        title.ellipsize = null
        title.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        shrinkToFit(title, (titlePx * TITLE_FLOOR).toInt(), titlePx.toInt())
        title.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, lineHeight(HEAVY, titlePx))
        title.text = FRONT_TITLE
        body.isSingleLine = true
        body.maxLines = 1
        body.ellipsize = TextUtils.TruncateAt.END
        body.gravity = Gravity.CENTER_VERTICAL or Gravity.START
        shrinkToFit(body, (bodyPx * SHRINK).toInt(), bodyPx.toInt())
        instruction.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, lineHeight(MEDIUM, bodyPx))
            .apply { topMargin = dp(12) }
        (script.layoutParams as LinearLayout.LayoutParams).topMargin = dp(PLAYGROUND_SCRIPT_GAP)
        fieldLook(PLAYGROUND_FIELD_LINES)
    }

    /** The field: the surface, 16 dp corners and padding, and exactly [lines] lines, in the tone's colours. */
    private fun fieldLook(lines: Int) {
        for (view in listOf<TextView>(field, phantom)) {
            view.minLines = lines
            view.maxLines = lines
            view.gravity = Gravity.TOP or Gravity.START
        }
        paintField()
    }

    /** Typed text in cream on the surface; on the pass's orange, ink on a faint ink wash, as every text there is ink. */
    private fun paintField() {
        val onOrange = tone == GuideTone.Orange
        field.setTextColor(if (onOrange) GuideColours.INK else GuideColours.CREAM)
        field.setHintTextColor(if (onOrange) GuideMotion.faded(GuideColours.INK, FIELD_GHOST_ON_ORANGE) else GuideColours.MUTED)
        field.background = GradientDrawable().apply {
            setColor(if (onOrange) GuideMotion.faded(GuideColours.INK, FIELD_ON_ORANGE) else GuideColours.SURFACE)
            cornerRadius = dp(FIELD_CORNER).toFloat()
        }
        field.ghostColour = ghostGrey()
    }

    /** When the word menu was last seen open, or -1 while it's closed. See [menuSettled]. */
    private var menuOpenSince = -1L
    private val menuHint = Runnable { if (!passed && !playground) showScript() }

    /** The word menu has been open for [MENU_SETTLE_MILLIS], so its buttons are in place under the hint. */
    private fun menuSettled(): Boolean {
        if (GuideHooks.menuOpen?.invoke() != true) {
            menuOpenSince = -1L
            return false
        }
        val now = GuideMotion.now()
        if (menuOpenSince < 0) menuOpenSince = now
        return now - menuOpenSince >= MENU_SETTLE_MILLIS
    }

    /** The end of the guide is on the screen: no drawn keys there, only the finale and its buttons (owner, v5). */
    private fun atEnd() = !playground && ::finaleView.isInitialized && finaleView.visibility == View.VISIBLE

    /** The field's own colour, for a word in a demo to fade into: the surface, or on orange, orange with a faint ink wash. */
    private fun fieldFill() = if (tone == GuideTone.Orange) GuideMotion.blend(Accent.colour, GuideColours.INK, FIELD_ON_ORANGE) else GuideColours.SURFACE

    /** The rest of the line, not typed yet: muted (design v2), or on orange, faded ink. */
    private fun ghostGrey() = if (tone == GuideTone.Orange) GuideMotion.faded(GuideColours.INK, FIELD_GHOST_ON_ORANGE) else GuideColours.MUTED

    /** [value] dp of the design scale in pixels: every size comes from the type and spacing scales, never the font size. */
    private fun px(value: Float) = value * resources.displayMetrics.density

    /**
     * Lets [view]'s text shrink from [most] down to [least] pixels to fit. With the phone's font size turned right up, the
     * smallest size can reach the largest, and Android refuses a range with nothing in it, so the text then stays at [most].
     */
    private fun shrinkToFit(view: TextView, least: Int, most: Int) {
        if (least < most) view.setAutoSizeTextTypeUniformWithConfiguration(least, most, 1, TypedValue.COMPLEX_UNIT_PX)
        else {
            view.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, most.toFloat())
        }
    }

    /** The height of one line of [face] at [px], from its font's top to its bottom, so nothing is cut. */
    private fun lineHeight(face: Typeface, px: Float): Int {
        val metrics = Paint().apply { typeface = face; textSize = px }.fontMetrics
        return kotlin.math.ceil(metrics.bottom - metrics.top).toInt() + dp(2)
    }

    /** One of the end's big buttons: Title type, a full-width pill. It plays [haptic] as it's pressed: see [onPress]. */
    private fun bigButton(text: String, haptic: Haptic? = Haptic.AppPress, press: () -> Unit) = TextView(this).apply {
        this.text = text
        typeface = HEAVY
        gravity = Gravity.CENTER
        maxLines = 1
        setPadding(dp(16), dp(16), dp(16), dp(16))
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(TITLE_TYPE))
        onPress(haptics, haptic) { press() }
    }

    /** The line under one of the end's big buttons. */
    private fun underLine() = TextView(this).apply {
        typeface = MEDIUM
        gravity = Gravity.CENTER
        maxLines = 4
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
    }

    /** A button in the header: an outline pill in the Label style (design v2), finger-sized (owner, v5.3). */
    private fun topAction(text: String, press: () -> Unit) = TextView(this).apply {
        this.text = text
        typeface = HEAVY
        gravity = Gravity.CENTER
        includeFontPadding = false
        isAllCaps = true
        letterSpacing = LABEL_SPACING
        maxLines = 1
        minHeight = dp(TOUCH)
        setPadding(dp(16), 0, dp(16), 0)
        setTextSize(TypedValue.COMPLEX_UNIT_PX, px(LABEL_TYPE))
        // Its name for accessibility, as a button: screen readers, and the phone checks that find it by name (A's batches
        // stopped at Settings, which had no name in the tree).
        contentDescription = text
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                info.className = android.widget.Button::class.java.name
            }
        }
        onPress(haptics) { press() }
    }

    /** The guide's one chip, for every chip and hint: a pill of the divider colour with cream words. */
    private fun chipBackground() = rounded(GuideColours.DIVIDER, Radii.LARGE)

    /**
     * The drawing of the keys is the real keyboard's width, edge to edge past the column's sides, at 60% of its height (owner,
     * 2026-11-12). The rest of the room goes to the words, the content block centred in it. The field keeps its lines always (owner:
     * exactly two): with the screen too short, the keys drop their bottom row, and shorter still, they go away. Under an open
     * panel they hide, keeping their room, as the panel shows the same keys, right above your finger.
     */
    private fun fitKeys() {
        val free = root.height - column.paddingTop - column.paddingBottom
        if (root.width == 0 || free <= 0) return
        val compact = free < dp(COMPACT_HEIGHT)
        // Everything but the keys, with the spacers' least room, has to fit above them, or the keys are cut at the bottom.
        val above = (0 until column.childCount).map(column::getChildAt).filter { it !== keys && it.visibility != View.GONE }
            .sumOf { child ->
                val margins = (child.layoutParams as? LinearLayout.LayoutParams)?.let { it.topMargin + it.bottomMargin } ?: 0
                (if (child === spacer || child === lowerSpacer) 0 else child.height) + margins
            }
        keys.lettersOnly = false
        if (above > 0 && above + keys.heightFor(root.width) > free) keys.lettersOnly = true
        val target = if (compact) 0 else keys.heightFor(root.width)
        val params = keys.layoutParams as LinearLayout.LayoutParams
        // Shown or not follows every change of room, a panel's coming or going too, even when the size stays.
        keys.visibility = keysVisibility(target)
        holdBlock()
        if (params.height == target && params.leftMargin == -column.paddingLeft && params.rightMargin == -column.paddingRight) return
        params.height = target
        params.leftMargin = -column.paddingLeft
        params.rightMargin = -column.paddingRight
        root.post { keys.requestLayout() }
    }

    /**
     * A panel opening moves nothing here: a slide of the guide or the playground shows, not setup or the end. See [GuideRoom].
     */
    private fun still() = !atEnd() && !settingUp && (playground || guideLooks == true)

    /**
     * The drawing of the keys, [height] tall: shown, or hidden while a panel is open, as the panel shows the same keys itself
     * (owner, v5.2). On a slide and on the playground it keeps its room under the panel, so nothing above it moves and the
     * decoration keeps its floor. See [GuideRoom.keys].
     */
    private fun keysVisibility(height: Int) = when (GuideRoom.keys(height, still(), panelOpen || panelRoom, atEnd())) {
        GuideRoom.Keys.Shown -> View.VISIBLE
        GuideRoom.Keys.Hidden -> View.INVISIBLE
        GuideRoom.Keys.Gone -> View.GONE
    }

    /**
     * The block stays where it is with a panel open: the rooms over and under it share what's free as with the panel closed.
     * Only a panel whose top would come within 24 dp of the block makes the room over it smaller, by as much as the block must
     * rise to stay clear, which no panel on the Titan 2 Elite does, on a slide or on the playground. See [GuideRoom].
     */
    private fun holdBlock() {
        val upper = spacer.layoutParams as? LinearLayout.LayoutParams ?: return
        val lower = lowerSpacer.layoutParams as? LinearLayout.LayoutParams ?: return
        var over = -1
        if (still() && panelBottom > keyboardBottom && block.height > 0) {
            val children = (0 until column.childCount).map(column::getChildAt)
            fun size(view: View): Int {
                val margins = (view.layoutParams as? LinearLayout.LayoutParams)?.let { it.topMargin + it.bottomMargin } ?: 0
                return if (view.visibility == View.GONE) 0 else margins + if (view === spacer || view === lowerSpacer) 0 else view.height
            }
            val room = GuideRoom.Column(root.height, column.paddingTop, children.takeWhile { it !== block }.sumOf(::size), block.height,
                children.dropWhile { it !== lowerSpacer }.filter { it !== keys }.sumOf(::size),
                if (keys.visibility == View.GONE) 0 else keys.layoutParams.height, keyboardBottom, panelBottom, dp(BLOCK_ROOM))
            if (GuideRoom.over(room) < GuideRoom.centred(room)) over = GuideRoom.over(room)
        }
        // Weighted, the rooms share what's free; a panel too near holds the room over the block at its height.
        val upperWeight = if (over < 0) 1f else 0f
        val upperHeight = if (over < 0) 0 else over
        if (upper.weight == upperWeight && upper.height == upperHeight && lower.weight == 1f) return
        upper.weight = upperWeight
        upper.height = upperHeight
        lower.weight = 1f
        spacer.layoutParams = upper
    }

    private fun backgroundOf(tone: GuideTone) = if (tone == GuideTone.Orange) Accent.colour else GuideColours.BLACK

    /**
     * The words take the colours of the background (design v2): on black, titles cream and the rest muted, with orange only for
     * what to do now; on orange, every text is ink.
     */
    private fun applyTone(next: GuideTone) {
        tone = next
        val onInk = next == GuideTone.Ink
        val strong = if (onInk) GuideColours.CREAM else GuideColours.INK
        val quiet = if (onInk) quietColour() else GuideColours.INK
        title.setTextColor(strong)
        body.setTextColor(quiet)
        // A hint says what happened, calmly: it is not a mistake that counts. The guide's one chip style (owner, v5.3).
        hint.setTextColor(GuideColours.CREAM)
        hint.background = chipBackground()
        offer.setTextColor(GuideColours.INK)
        offer.background = rounded(if (onInk) Accent.colour else Accent.raised, OFFER_RADIUS)
        again.setTextColor(strong)
        paintEndButtons()
        roastView.setTextColor(strong)
        // The playground's Guide and Settings: outline pills, muted outlines (design v2).
        for (action in listOf(guideAction, settingsAction)) {
            action.setTextColor(strong)
            action.background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(1).coerceAtLeast(2), if (onInk) GuideColours.MUTED else GuideMotion.faded(GuideColours.INK, OUTLINE_ON_ORANGE))
                cornerRadius = Radii.px(resources, Radii.LARGE)
            }
        }
        close.imageTintList = ColorStateList.valueOf(strong)
        huntBar.background = rounded(quiet, Radii.SMALL)
        paintChapter()
        paintWpm()
        keys.tone = next
        // On the orange screens the decoration turns ink and keeps moving; it never marks the pass.
        if (::decor.isInitialized) decor.onOrange = next == GuideTone.Orange
        if (::field.isInitialized) paintField()
        paintNext()
        paintSegments(flow.stepIndex)
        val appearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        window.insetsController?.setSystemBarsAppearance(if (onInk) 0 else appearance, appearance)
        if (::field.isInitialized && ::script.isInitialized) showScript()
    }

    /**
     * Secondary text on black: muted. On the playground as it warms, the muted grey moves towards cream just enough to keep 4.5:1
     * (owner: always readable), until every text turns ink. See [WpmMeter.quietOn].
     */
    private fun quietColour() = if (playground) WpmMeter.quietOn(warmth) else GuideColours.MUTED

    /** The playground's background now, as it warms with speed. */
    private var warmth = GuideColours.BLACK

    /** What the top bar's left says: [chapterName] and [chapterPlace], or on the playground, the wordmark. */
    private var chapterName = ""
    private var chapterPlace = ""

    /** Sets the top bar's left to [name], cream, and [place] after it, muted: `DELETE · 2/4` (design v2). */
    private fun showChapter(name: String, place: String = "") {
        chapterName = name
        chapterPlace = place
        paintChapter()
    }

    private fun paintChapter() {
        val onInk = tone == GuideTone.Ink
        val strong = if (onInk) GuideColours.CREAM else GuideColours.INK
        if (playground && !settingUp) {
            // The wordmark, in the Title style: "Titan" cream and "Keys" orange; on orange, all ink (design v2).
            chapter.typeface = HEAVY
            chapter.letterSpacing = 0f
            chapter.isAllCaps = false
            chapter.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(TITLE_TYPE))
            chapter.text = SpannableStringBuilder(PLAYGROUND_TITLE).apply {
                val split = PLAYGROUND_TITLE.indexOf(NAME_SECOND_HALF)
                setSpan(ForegroundColorSpan(strong), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (split > 0) setSpan(ForegroundColorSpan(if (onInk) Accent.colour else GuideColours.INK), split, length,
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            return
        }
        chapter.typeface = HEAVY
        chapter.letterSpacing = LABEL_SPACING
        chapter.isAllCaps = false
        chapter.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(LABEL_TYPE))
        chapter.text = SpannableStringBuilder(chapterName.uppercase()).apply {
            setSpan(ForegroundColorSpan(strong), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            if (chapterPlace.isNotEmpty()) {
                val start = length
                append(" · ").append(chapterPlace)
                setSpan(ForegroundColorSpan(if (onInk) GuideColours.MUTED else GuideMotion.faded(GuideColours.INK, PLACE_ON_ORANGE)),
                    start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
        }
    }

    /**
     * Skip, quiet, in the Label style and muted, with no box; once the slide is passed, Next, an orange pill with an ink label, in
     * the same place (design v2). On the pass's orange the pill is cream, so it still stands out, and its label is ink.
     */
    private fun paintNext() {
        val onInk = tone == GuideTone.Ink
        val strong = if (onInk) GuideColours.CREAM else GuideColours.INK
        previous.setTextColor(GuideMotion.faded(strong, NEXT_WAITING))
        previous.background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(dp(1).coerceAtLeast(2), GuideMotion.faded(strong, BACK_OUTLINE))
            cornerRadius = Radii.px(resources, OFFER_RADIUS)
        }
        if (passed) {
            next.text = NEXT_LABEL
            next.setTextColor(GuideColours.INK)
            next.background = rounded(if (onInk) Accent.colour else Accent.raised, OFFER_RADIUS)
            next.setPadding(dp(NEXT_PAD_SIDE), 0, dp(NEXT_PAD_SIDE), 0)
        } else {
            next.text = SKIP_LABEL
            next.setTextColor(if (onInk) GuideColours.MUTED else GuideColours.INK)
            next.background = null
            next.setPadding(dp(16), 0, dp(16), 0)
        }
    }

    /** Skip comes once the slide has had [SKIP_AFTER_MILLIS], or a hint: before then, there's nothing to skip from (design v2). */
    private val revealSkip = Runnable { showSkip() }

    private fun showSkip() {
        if (playground || guideLooks != true || flow.step.chapter == GuideChapter.End || next.visibility == View.VISIBLE) return
        appear(next)
    }

    /** The guide's one move (design v2): [view] fades in and rises 8 dp, in 220 ms, easing out. */
    private fun appear(view: View, delay: Long = 0) {
        view.animate().cancel()
        view.visibility = View.VISIBLE
        if (!GuideMotion.enabled) {
            view.alpha = 1f
            view.translationY = 0f
            return
        }
        view.alpha = 0f
        view.translationY = dp(MOVE_RISE).toFloat()
        view.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(MOVE_MILLIS).setInterpolator(EASE_OUT).start()
    }

    /** A fill with one of the shared [Radii]. */
    private fun rounded(colour: Int, radius: Int) = GradientDrawable().apply {
        setColor(colour)
        cornerRadius = Radii.px(resources, radius)
    }

    /**
     * The bar at the top shows the chapters: those behind you are full, the one you're in fills up slide by slide, and the
     * rest wait. [done] is not used: the flow knows where it is.
     */
    @Suppress("UNUSED_PARAMETER")
    private fun paintSegments(done: Int, advancing: Boolean = false) {
        val strong = if (tone == GuideTone.Ink) Accent.colour else GuideColours.INK
        val passed = passedIds()
        // Each chapter is as wide as its slides, so every tick in the bar is the same size (owner, v5.2).
        for ((index, chapter) in flow.barChapters.withIndex()) {
            val segment = segments.getChildAt(index) as? GuideSegment ?: continue
            val ids = flow.idsOf(chapter)
            val params = segment.layoutParams as LinearLayout.LayoutParams
            val weight = ids.size.coerceAtLeast(1).toFloat()
            if (params.weight != weight) {
                params.weight = weight
                segment.layoutParams = params
            }
            val here = ids.indexOf(flow.step.id)
            // A chapter before this one counts as done, as Next can skip a slide.
            val before = flow.barChapters.indexOf(flow.step.chapter).let { it < 0 || index < it }
            val ticks = BooleanArray(ids.size) { before || ids[it] in passed }
            segment.paint(on = strong, off = GuideMotion.faded(strong, SEGMENT_OFF), passed = ticks, current = here)
            if (advancing && here >= 0) segment.advance(here)
        }
    }

    // The story.

    private fun begin() {
        if (started) return
        started = true
        if (playground) {
            showPlayground()
            return
        }
        if (opensAtEnd) {
            showEndAgain()
            return
        }
        val resumed = preferences.getString(RESUME, null) != null && flow.step.id != GUIDE_STEPS.first().id
        again.visibility = if (resumed) View.VISIBLE else View.GONE
        // Coming back says one thing, once: that you're back, or that chapters can be picked. On the very first slide, neither.
        val leftEarly = preferences.getBoolean(LEFT_EARLY, false)
        preferences.edit().remove(LEFT_EARLY).apply()
        val first = flow.step.id == GUIDE_STEPS.first().id
        if (leftEarly && !first) {
            arrivalTitle = COME_BACK_TITLE
            arrivalBody = COME_BACK_BODY
        }
        if (resumed || !GuideMotion.enabled) {
            reveal(flow.step)
            return
        }
        // The first thing you see: the line crosses the screen and leaves the mark behind.
        overlay.showMark(Accent.colour)
        main.postDelayed({
            overlay.hideMark()
            reveal(flow.step)
        }, INTRO_MILLIS)
    }

    private fun reveal(step: GuideStep) {
        if (playground) {
            showPlayground()
            return
        }
        keys.appear()
        for (view in listOf(field, keys, next, previous, chapter, again, close, segments, script)) view.animate().alpha(1f).setDuration(FADE_MILLIS).start()
        enter(step)
    }

    private fun enter(step: GuideStep) {
        // A slide change that lands after you left waits for you to come back (bug hunt 2.1, #31): set up away from the guide,
        // the paste slide's clip went into your own clipboard history, as the keyboard no longer served the guide's field.
        if (!visible) {
            enterWhenBack = step
            return
        }
        enterWhenBack = null
        heldKeys.clear()
        // A finger the touchpad last saw down, on the slide before, never holds back this slide's help: the next trace says again.
        fingerDown = false
        // The field is set a few times as the slide opens: the bar shows only where it settles.
        GuideHooks.holdBar(BAR_SETTLE_MILLIS)
        guideLook(true)
        showBigNext(false)
        hideChip(now = true)
        idleChipShown = false
        lockChips.clear()
        lastPoint = null
        travel = 0f
        helpShown = false
        passed = false
        scenarioShown = false
        idleShown = false
        autoTyping = false
        endButtons.visibility = View.GONE
        hint.setOnClickListener(null)
        // A chapter with one text box carries its field on from slide to slide; any other slide starts a clean one.
        val carry = enteredChapter == step.chapter && step.carriesField
        regrets = 0
        regretsFrozen = false
        stopHunt()
        if (enteredChapter != step.chapter) {
            deleteResets = 0
            if (step.chapter == GuideChapter.End) markAllFinished()
        }
        enteredChapter = step.chapter
        // A slide with nothing to try is done as it opens.
        passed = step.info
        // Skip keeps its room, unseen, until the slide has had a while or a hint (design v2); a slide that's done shows Next at once.
        main.removeCallbacks(revealSkip)
        next.animate().cancel()
        next.alpha = 1f
        next.translationY = 0f
        next.visibility = if (step.chapter != GuideChapter.End && passed) View.VISIBLE else View.INVISIBLE
        if (step.chapter != GuideChapter.End && !passed) main.postDelayed(revealSkip, SKIP_AFTER_MILLIS)
        // Back is the phone's Back.
        previous.visibility = View.GONE
        // The chapter and the slide's place in it: `DELETE · 2/4` (design v2).
        val ids = flow.idsOf(step.chapter)
        val place = ids.indexOf(step.id)
        showChapter(step.chapter.label, if (place >= 0 && ids.size > 1 && step.chapter != GuideChapter.End) "${place + 1}/${ids.size}" else "")
        // The letters' corner symbols show only on the slides about them (design v2).
        keys.corners = step.id in CORNER_SLIDES
        GuideHooks.nearMiss = step.nearMiss
        // Until the slide is passed, Next says Skip.
        paintNext()
        offerFor(step)
        // A slide starts with a clean field, with its own text to work on or nothing, unless its chapter carries the field on.
        // The delete chapter's field shows its end; the steering line has the cursor in its middle.
        if (!carry) {
            seeding = true
            when (step.chapter) {
                GuideChapter.Steering -> seedSteering(step.seed)
                else -> {
                    field.setText(if (step.seed.isEmpty()) "" else step.seed + " ")
                    val selected = step.selected?.let { menuTarget(field.text.toString()) }
                    // The menu slide starts with TitanKeys selected, before the keyboard reads the field, so it shows on the bar.
                    if (selected != null) field.setSelection(selected.first, selected.last + 1)
                    else field.setSelection(step.cursorAt?.invoke(field.text.toString())?.coerceIn(0, field.length()) ?: field.length())
                }
            }
            seeding = false
            // The keyboard reads the new field afresh, so a first word gets its capital.
            input.restartInput(field)
        }
        // Each slide unlocks what it teaches, and only in this field; the bar shows its side words or only the middle one.
        GuideHooks.lessons = flow.lessons
        GuideHooks.forceFix = step.forceFix
        field.underlineOnly = step.id == "steer"
        // The menu slide's box keeps TitanKeys selected: a touch on it changes nothing, and says so. See [fieldTouched].
        field.holdsSelection = step.selected != null
        GuideHooks.barSides(step.sides)
        setUpLesson(step)
        flow.seed(field.text.toString(), field.selectionStart)
        aim()
        // The chapter's text box shows on the slides that have one, and stays as it is from slide to slide.
        val typing = step.text.isNotEmpty()
        // No box above the field (v5): each slide's line is in the field, in grey ahead of the cursor on the typing slides.
        script.visibility = View.GONE
        if (typing && step.chapter != GuideChapter.End) startPassage(step.text)
        // A setting that the slide needs is off: the slide says so, over its own words.
        val missing = flow.missing
        // The title is always the slide's own. A line about arriving, or about a setting that's off, is a chip.
        val (said, shownBody) = when {
            missing == GuideNeed.HoldSymbols -> HOLD_OFF_TITLE to HOLD_OFF_BODY
            missing != null -> FEATURE_OFF_TITLE to FEATURE_OFF_BODY
            else -> arrivalTitle to flow.instruction
        }
        arrivalTitle = null
        arrivalBody = null
        // Slide to slide, the content block fades and rises as one; the keys stay put (design v2).
        if (block.alpha < 1f) {
            for (view in listOf(title, body)) {
                view.animate().cancel()
                view.alpha = 1f
                view.translationX = 0f
                view.translationY = 0f
            }
            title.text = step.title
            // Only the instruction that is needed now. The slide moves on, or back, as the keyboard changes. See [showStage].
            body.text = shownBody
            appear(block)
        } else {
            swapIn(title, step.title, 0)
            swapIn(body, shownBody, ENTER_STAGGER_MILLIS)
        }
        if (said != null) main.postDelayed({ if (!passed && flow.step === step) showChip(said) }, ENTER_MILLIS)
        hideHint()
        // The Space-tap slides count their taps from nothing; the raw log notes the slide (#90).
        tapMeter = (step.cue as? GuideCue.Taps)?.let { TapMeter(it.count) }
        keys.taps(null)
        logMark(GuideLog.SLIDE, step.id)
        liveShown = null
        panelHintShown = null
        // Sym or fn isn't Programmable key, as setup's part for them was skipped: the slide can't work, so one line says to skip
        // it, and Skip shows at once. No button (owner, #72).
        keyOff(step)?.let { key ->
            keepHint = true
            showHint(keyOffLine(key))
            keepHint = false
            main.removeCallbacks(revealSkip)
            main.postDelayed(revealSkip, ENTER_MILLIS)
        }

        if (step.offersShare) Contributions.guideEnded(this)
        // Sharing's daily totals (#96): the furthest slide reached, and whether the guide reached its end.
        com.titankeys.connected.Counts.guide(this, flow.stepIndex, step.id, step.chapter == GuideChapter.End)
        // The keyboard starts the step in the menu that it needs: the Sym panel for Alt and the emoji, closed for typing.
        val panelLeft = panelOpen && step.setup == Modifiers.Panel.Closed && enteredBefore
        val altLeft = altOn && !panelOpen && !step.usesPanel && enteredBefore
        enteredBefore = true
        if (panelLeft) {
            showScenario(TOO_LATE_TITLE, TOO_LATE_PANEL)
            main.postDelayed({ if (!passed && !changing && !panelOpen) backOnTrack() }, TOO_LATE_MILLIS)
        } else if (altLeft) {
            showScenario(TOO_LATE_TITLE, TOO_LATE_ALT)
            // It goes once Alt is off. See [modifiersWentOff].
            shownModifierHint = GuideVerdict.Hint(TOO_LATE_ALT, TOO_LATE_TITLE)
        }
        step.setup?.let(GuideHooks::openPanel)
        showScript()
        paintSegments(flow.stepIndex)
        main.removeCallbacks(showHelp)
        if (step.help != null) main.postDelayed(showHelp, if (step.helpTitle != null) HELP_TITLE_AFTER_MILLIS else HELP_AFTER_MILLIS)
        // The end of the guide offers to share swipes until the user answers: here, and in the app if they leave. No slide is kept
        // for next time: the guide starts from the beginning every time.
        if (step.chapter == GuideChapter.End) Contributions.guideEnded(this)
        busy = false
        // A new slide shows its gesture at once, as soon as its words are in.
        acted(DEMO_ENTER_MILLIS)
        // Another slide did this one already: it shows done.
        if (arriveDone) {
            arriveDone = false
            stepDone()
        }
        // The stop between the parts is a win already: it shows as done, with the offer to start typing.
        if (step.pause) {
            busy = true
            passed = true
            backdrop.wipeTo(Accent.colour)
            overlay.sweep()
            main.postDelayed({ if (passed) applyTone(GuideTone.Orange) }, WIPE_MILLIS)
        }
        if (step.chapter == GuideChapter.End) showEnd(step) else decorate(step.id)
    }

    /**
     * The end, however it's reached: the name, the line under it and the slogan, then the two big buttons. It wraps its words, as
     * setup does, and locks nothing. The text box goes, so the name and the buttons have the room: its words wait in the field.
     */
    private fun showEnd(end: GuideStep) {
        guideLook(false)
        unlockKeyboard()
        keyboardShown(false)
        // Nothing of the slides stays: the finale has the screen, and the buttons wait at the bottom until it's done.
        for (view in listOf<View>(script, title, instruction, hint, field, phantom, keys, segments, again, offer)) view.visibility = View.GONE
        // The chapter's name keeps its room, empty, so ✕ stays in the top right corner (owner, v5.2: it moved to the left).
        chapter.visibility = View.INVISIBLE
        main.removeCallbacks(revealSkip)
        next.visibility = View.GONE
        block.visibility = View.GONE
        // The buttons keep their size, unseen, while the finale plays, so the end's block can be laid out before they show.
        fillEndChoices()
        endButtons.visibility = View.INVISIBLE
        spacer.layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        title.text = end.title
        finaleView.lines = SUMMARY_LINES
        finaleView.visibility = View.VISIBLE
        val settled = endSettled
        root.post {
            // The finale has the screen from under the top bar down to the grass, which has the bottom edge (owner, 2026-11-13).
            val top = (column.paddingTop + dp(TOP_BAR + 16)).toFloat()
            val bottom = root.height - dp(GuideFinale.GRASS_DP.toInt()).toFloat()
            finaleView.box = top to maxOf(top + dp(160), bottom)
            placeEnd()
            // The finale's words are the decoration's to keep clear of: the grass grows under them, from the bottom edge.
            decor.keepOutArea(RectF(0f, top, root.width.toFloat(), finaleView.box.second))
            if (settled) finaleView.settle() else finaleView.play()
        }
    }

    /**
     * The line above the field: the script from the next word on, with that word in the accent. The ghost finger on the drawing
     * of the keys follows the same word on the steps that swipe.
     */
    private fun showScript() {
        showPassage()
        // Once a slide is passed nothing glows any more, as Space did on the first slide.
        // The word menu's key hints wait until the menu is open and its buttons are in: never a blink before (owner, v5.2).
        val menuWaits = flow.step.bar == GuideBar.Menu && flow.stage > 0 && !menuSettled()
        val shown = ghostCue(if (playground || passed || menuWaits) GuideCue.Free else flow.cue)
        if (shown != keys.cue) keys.show(shown)
        // Passed, the slide's patch stays where its touches counted (owner, 2026-11-16).
        keys.zoneCue = if (passed && !playground) flow.step.cue else null
        keys.face = if (playground || passed || menuWaits) null else flow.labels
        if (menuWaits && menuOpenSince >= 0) {
            main.removeCallbacks(menuHint)
            main.postDelayed(menuHint, MENU_SETTLE_MILLIS)
        }
        showGhost()
    }

    /**
     * The Typing chapter's text, in grey in the field itself, ahead of what's typed: the rest of the word you're on, letter by
     * letter, then the words after it. A demo draws over it while it plays.
     */
    private fun showGhost() {
        if (!::field.isInitialized) return
        // The field draws it itself, from the slide's first frame, demo or not. See [GuideField.ghost].
        field.ghost = when {
            playground || !started || settingUp || guideLooks != true -> ""
            flow.step.chapter == GuideChapter.Typing && flow.step.text.isNotEmpty() -> ghostText()
            else -> ""
        }
    }

    /** What the ghost says after the field's text: see [showGhost]. A slide with a [GuideStep.ghost] shows its words instead. */
    private fun ghostText(): String {
        val step = flow.step
        val text = field.text.toString()
        val track = passage.track(typedSince(text))
        val own = step.ghost.split(' ').filter { it.isNotEmpty() }
        fun shown(at: Int) = own.getOrNull(at) ?: passage.wordAt(at)
        val out = StringBuilder()
        if (track.typed.isNotEmpty()) ghostRest(shown(track.next), track.typed)?.let(out::append)
        else {
            if (text.isNotEmpty() && !text.last().isWhitespace()) out.append(' ')
            out.append(shown(track.next))
        }
        val left = step.text.split(' ').count { it.isNotEmpty() } - 1 - track.next
        if (left < 0) return ""
        for (more in 1..minOf(GHOST_WORDS, left)) out.append(' ').append(shown(track.next + more))
        return out.toString()
    }

    /** What's left of [word] after the letters [typed], or null if they aren't its start. */
    private fun ghostRest(word: String, typed: String): String? {
        var matched = 0
        var at = 0
        while (at < word.length && matched < typed.length) {
            if (word[at].isLetter()) {
                if (!word[at].equals(typed[matched], ignoreCase = true)) return null
                matched++
            }
            at++
        }
        return if (matched == typed.length) word.substring(at) else null
    }

    // The passage above the field, as a typing race shows it: always exactly two lines of the script, cut where its lines end, with
    // the word you're on underlined wherever it is on the line, the words behind you dimmed, and anything typed wrong boxed in red
    // until it's fixed. When you finish a line, the lines slide up by one.

    /** The script laid out at the passage's width, and that width. */
    private var passageLayout: StaticLayout? = null
    private var passageWidth = -1
    /** The line that the passage shows on top, and its slide up, if one runs. */
    private var passageLine = -1
    private var passageSlide: ValueAnimator? = null

    /** The text to type along to now, and where in the field it began: what's typed since then is matched against it. */
    private var passage = Passage(GuideScript.TEXT)
    private var passageFrom = 0
    private var passageText = ""
    /** The text that the passage started from, before any symbol took the place of its ⬚. */
    private var passageSource = ""

    /** Starts [text] as the text to type along to, from the end of the field. */
    private fun startPassage(text: String) {
        if (text.isEmpty()) return
        passage = Passage(text)
        passageFrom = field.length()
        passageLayout = null
        passageLine = -1
        passageText = text
        passageSource = text
    }

    /**
     * The slide is done: [text] follows on from the end of the line you're on, and then again and again. What's typed and the lines
     * on show stay as they are, so the box never jumps and nothing you typed counts for less.
     */
    private fun continuePassage(text: String) {
        if (text.isEmpty()) return
        val next = passage.track(typedSince(field.text.toString())).next
        // The last word of the line with the word you're on: the new text starts on the line after it.
        val layout = passageLayout
        val lastOnLine = if (layout == null) next else {
            val end = layout.getLineEnd(layout.getLineForOffset(passage.ranges[next.mod(passage.words.size)].first))
            (passage.ranges.indexOfLast { it.first < end }).coerceAtLeast(next)
        }
        val lead = (0..lastOnLine).joinToString(" ") { passage.wordAt(it) }
        passage = Passage(lead, text)
        passageLayout = null
        passageText = text
    }

    /** What's been typed since the passage began, out of [text]: if text before it was deleted, from wherever it ends now. */
    private fun typedSince(text: String): String {
        if (text.length < passageFrom) passageFrom = text.length
        return text.substring(passageFrom)
    }

    private fun showPassage() {
        val width = script.width - script.totalPaddingLeft - script.totalPaddingRight
        if (width <= 0) {
            // Before the first layout there's no width to cut lines at, so it waits for one.
            script.post { if (script.width > 0) showPassage() }
            return
        }
        val text = passage.text
        val layout = passageLayout?.takeIf { passageWidth == width }
            ?: StaticLayout.Builder.obtain(text, 0, text.length, script.paint, width).setIncludePad(false).build()
                .also { passageLayout = it; passageWidth = width; passageLine = -1 }
        val track = passage.track(typedSince(field.text.toString()))
        val count = passage.words.size
        val next = track.next.mod(count)
        val cycle = track.next - next
        val line = layout.getLineForOffset(passage.ranges[next].first)
        val styled = passageSpans(track, next, cycle)
        // The front page's text is one paragraph, as the guide's is (owner, 2026-11-13: "one giant paragraph not multiple"): the
        // line with the word you're on and the line after it, scrolling up a line as you reach the next, and on round the loop.
        // The line after the last is the first again, as the script starts over.
        fun lineText(at: Int): CharSequence {
            val wrapped = at.mod(layout.lineCount)
            val start = layout.getLineStart(wrapped)
            var end = layout.getLineEnd(wrapped)
            while (end > start && text[end - 1].isWhitespace()) end--
            return if (at >= layout.lineCount) plain(text.substring(start, end)) else styled.subSequence(start, end)
        }
        fun lines(from: Int, many: Int) = SpannableStringBuilder().apply {
            for (at in from until from + many) {
                if (at > from) append("\n")
                append(lineText(at))
            }
        }
        val forward = passageLine >= 0 && line == passageLine + 1
        passageLine = line
        if (passageSlide?.isRunning == true) passageSlide?.cancel()
        if (!forward || !GuideMotion.enabled) {
            script.scrollTo(0, 0)
            script.text = lines(line, 2)
            return
        }
        // Only the lines move: the line you finished goes up and out, and the next comes up into its place.
        script.text = lines(line - 1, 3)
        val lineHeight = script.lineHeight
        passageSlide = ValueAnimator.ofInt(0, lineHeight).apply {
            duration = PASSAGE_SLIDE_MILLIS
            interpolator = android.view.animation.DecelerateInterpolator()
            addUpdateListener { script.scrollTo(0, it.animatedValue as Int) }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    script.scrollTo(0, 0)
                    script.text = lines(line, 2)
                }
            })
            start()
        }
    }

    /** The whole passage, coloured for where typing is: right words grey, skipped ones boxed, the word you're on underlined. */
    private fun passageSpans(track: Passage.Track, next: Int, cycle: Int): SpannableStringBuilder {
        val strong = if (tone == GuideTone.Ink) GuideColours.CREAM else GuideColours.INK
        val quiet = if (tone == GuideTone.Ink) quietColour() else GuideMotion.faded(GuideColours.INK, PASSAGE_AHEAD_ON_ORANGE)
        // The word you're on: orange on black; once the playground warms, orange text wouldn't read, so it's the strong colour,
        // still underlined.
        val accent = if (tone != GuideTone.Ink) GuideColours.INK else if (quiet == GuideColours.MUTED) Accent.colour else strong
        val wrong = GuideMotion.faded(PASSAGE_WRONG, PASSAGE_WRONG_ALPHA)
        val built = SpannableStringBuilder(passage.text)
        fun span(what: Any, range: IntRange) = built.setSpan(what, range.first, range.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        built.setSpan(ForegroundColorSpan(quiet), 0, built.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        for ((index, range) in passage.ranges.withIndex()) {
            when {
                index < next -> {
                    span(ForegroundColorSpan(strong), range)
                    // A word skipped over keeps a faint box, so you can see what you missed.
                    if (cycle + index !in track.done) span(BackgroundColorSpan(GuideMotion.faded(PASSAGE_WRONG, PASSAGE_SKIPPED_ALPHA)), range)
                }
                index == next -> {
                    span(ForegroundColorSpan(accent), range)
                    span(UnderlineSpan(), range)
                    // The letters typed so far: each one that doesn't match is boxed, and so is anything past the word's end.
                    val expected = passage.text.substring(range.first, range.last + 1)
                    var letter = 0
                    for ((offset, char) in expected.withIndex()) {
                        if (!char.isLetter()) continue
                        if (letter >= track.typed.length) break
                        val at = (range.first + offset)..(range.first + offset)
                        // Each letter typed right turns grey as it's typed, like the words behind you; a wrong one is boxed.
                        if (!track.typed[letter].equals(char, ignoreCase = true)) span(BackgroundColorSpan(wrong), at)
                        else span(ForegroundColorSpan(strong), at)
                        letter++
                    }
                    if (track.typed.length > GuideScript.letters(expected).length) span(BackgroundColorSpan(wrong), range)
                }
            }
        }
        return built
    }

    /** A line of the script as it is, before typing reaches it. */
    private fun plain(text: String) = SpannableStringBuilder(text).apply {
        val quiet = if (tone == GuideTone.Ink) quietColour() else GuideMotion.faded(GuideColours.INK, PASSAGE_AHEAD_ON_ORANGE)
        setSpan(ForegroundColorSpan(quiet), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
    }

    /** What the drawing of the keys can draw for [cue]: the next word of the script is turned into that word's letters. */
    private fun ghostCue(cue: GuideCue): GuideCue {
        if (cue == GuideCue.Spell) {
            // Only what's left of the word: typed t and stopped, it goes on from i (owner, v5).
            val text = field.text.toString()
            val track = passage.track(typedSince(text))
            if (track.next >= passage.words.size) return GuideCue.Free
            val word = flow.step.ghost.split(' ').filter { it.isNotEmpty() }.getOrNull(track.next) ?: passage.wordAt(track.next)
            val rest = if (track.typed.isEmpty()) word else ghostRest(word, track.typed) ?: ""
            return GuideCue.Spot(rest.filter(Char::isLetter).map { it.uppercaseChar().toString() } + Layout.SPACE, rounds = 1)
        }
        if (cue != GuideCue.NextWord) return cue
        val word = passage.wordAt(passage.track(typedSince(field.text.toString())).next)
        return GuideCue.Word(GuideScript.letters(word).ifEmpty { "titan" })
    }

    // Demonstrations. A slide shows its gesture by itself, in grey over the field, again and again until you take over. It types
    // nothing. Anything that you do stops it at once, and it starts again after a quiet while.

    private var demoStart = -1L
    private var demoLength = 0L
    private var demoKeys = 0
    private var demoTurned = false
    private var demo: GuideDemo? = null
    /** The bar's own demonstration has started in this showing. */
    private var demoBarPlayed = false
    /** The pushes of the word that this demonstration types or swipes, worked out on its first frame. */
    private var demoPushes: List<DemoPush>? = null
    /** Which letter key types each mark with Alt, read from the phone's own keyboard. */
    private val altKeys by lazy {
        val found = HashMap<Char, String>()
        for (key in Layout.letterKeys) Keys.letter(key, KeyEvent.META_ALT_ON)?.singleOrNull()?.let { found.putIfAbsent(it, key) }
        found
    }
    private val startDemo = Runnable { beginDemo() }
    private val demoTick = Runnable { stepDemo() }

    /** Something the user did: a demonstration stops, and the next one waits for a quiet moment, or [wait] on a new slide. */
    private fun acted(wait: Long = DEMO_IDLE_MILLIS) {
        endDemo()
        main.removeCallbacks(startDemo)
        if (!passed && ready && !changing) main.postDelayed(startDemo, wait)
        // One idle chip, once a slide, after a long while with no touch at all.
        main.removeCallbacks(idleOnce)
        if (!idleChipShown && !passed && ready && !changing && !playground && !settingUp && !flow.finished) main.postDelayed(idleOnce, IDLE_MILLIS)
    }

    /** Nobody acted for a while: the slide asks, with its own instruction, and asks again after [again] if it's not -1. */
    @Suppress("UNUSED_PARAMETER")
    private fun idle(title: String, again: Long) {
        // The clown hunt keeps its own time and says its own things.
        if (passed || busy || changing || playground || settingUp || idleChipShown || huntStart >= 0) return
        idleChipShown = true
        showChip(title)
    }

    /** A scenario: its words show in a chip over the instruction. The title and instruction stay the slide's own. */
    @Suppress("UNUSED_PARAMETER")
    private fun showScenario(heading: String, text: String) = showChip(heading)

    /** Back on track: nothing to undo, as a chip goes by itself. */
    private fun backOnTrack() = Unit

    /** A hint or a scenario's chip, with its haptic (owner, v5). */
    private fun hinted(text: String) {
        if (text.isBlank() || passed || !visible) return
        haptics.play(Haptic.GuideHint)
        showChip(text)
    }

    /**
     * A chip slides over the instruction for a real mistake, for at most [CHIP_MILLIS], and then the instruction comes back. One at a
     * time and no flicker: a chip shows for at least [CHIP_MIN_MILLIS], and a new one waits until it ends. A passed slide shows
     * none, unless [force], for the line that comes with passing.
     */
    private fun showChip(text: String, force: Boolean = false) {
        if (!::chip.isInitialized || guideLooks != true || (passed && !force) || text.isBlank()) return
        if (chip.visibility == View.VISIBLE) {
            if (chip.text.toString() == text) return
            pendingChip = text
            main.removeCallbacks(chipOver)
            main.postDelayed(chipOver, max(0L, chipAt + CHIP_MIN_MILLIS - SystemClock.uptimeMillis()))
            return
        }
        chip.animate().cancel()
        chip.text = text
        chip.visibility = View.VISIBLE
        chipAt = SystemClock.uptimeMillis()
        // The chip's own move, at its own timing (owner: one set of timings would make it generic).
        chip.alpha = 0f
        chip.translationY = 0f
        chip.translationX = dp(CHIP_SLIDE).toFloat()
        chip.animate().alpha(1f).translationX(0f).setDuration(CHIP_IN_MILLIS).start()
        body.animate().alpha(0f).setDuration(CHIP_IN_MILLIS).start()
        // After a hint, Skip may show at once (design v2).
        if (!passed) showSkip()
        main.removeCallbacks(chipOver)
        main.postDelayed(chipOver, CHIP_MILLIS)
    }

    /** The chip goes, and the one waiting shows, or the instruction comes back. [now] clears it all at once, as a slide changes. */
    private fun hideChip(now: Boolean = false) {
        if (!::chip.isInitialized) return
        main.removeCallbacks(chipOver)
        val waiting = pendingChip
        pendingChip = null
        chip.animate().cancel()
        if (now || chip.visibility != View.VISIBLE) {
            chip.visibility = View.GONE
            body.animate().cancel()
            body.alpha = 1f
            return
        }
        chip.animate().alpha(0f).translationX(-dp(CHIP_SLIDE / 4).toFloat()).setDuration(CHIP_OUT_MILLIS).withEndAction {
            chip.visibility = View.GONE
            if (waiting != null && !passed && !changing) showChip(waiting)
            else body.animate().alpha(1f).setDuration(CHIP_OUT_MILLIS).start()
        }.start()
    }

    /**
     * A demo may play now: not over selected text, an open word menu, or a finger on the pad (owner, v5: it replaced a selection
     * and an open menu). One that plays stops as soon as any of them is there.
     */
    private fun demoAllowed(): Boolean {
        if (field.selectionStart != field.selectionEnd) return false
        if (GuideHooks.menuOpen?.invoke() == true) return false
        return !fingerDown
    }

    private fun beginDemo() {
        val step = flow.step
        if (!visible || busy || passed || changing || step.pause || step.chapter == GuideChapter.End) return
        if (!demoAllowed()) {
            main.postDelayed(startDemo, DEMO_GAP_MILLIS)
            return
        }
        val stageCue = flow.cue
        val hasGhost = stageCue != GuideCue.Free && stageCue !is GuideCue.Spot
        if (step.demo == null && step.bar == null && !hasGhost) return
        demo = step.demo
        val cue = ghostCue(stageCue)
        if (cue != keys.cue) keys.show(cue)
        demoStart = GuideMotion.now()
        // The Space-tap slides' demo lasts one showing of the thumb on the keys, so the field's caret moves as the thumb slides.
        demoLength = when {
            cue is GuideCue.Taps -> GuideTapDrawing.demoMillis(cue.count, cue.drag)
            hasGhost -> maxOf(keys.ghostMillis(), DEMO_MILLIS)
            else -> DEMO_MILLIS
        }
        demoKeys = 0
        demoTurned = false
        demoPushes = null
        demoBarPlayed = false
        // The word menu slide has no ghost hold on the bar: its TitanKeys is selected, and no demo plays over a selection.
        keys.demo(true)
        // The grey words would sit on top of the empty field's hint.
        field.hint = null
        main.post(demoTick)
    }

    private fun stepDemo() {
        if (demoStart < 0) return
        if (!demoAllowed()) {
            endDemo()
            main.postDelayed(startDemo, DEMO_IDLE_MILLIS)
            return
        }
        val t = (GuideMotion.now() - demoStart).toFloat() / demoLength
        if (t >= 1f) {
            endDemo()
            main.postDelayed(startDemo, DEMO_GAP_MILLIS)
            return
        }
        demo?.let { showPhantom(it, t) }
        // Once the menu is really open, the demo presses I/K, both keys lit as one: the save, then the favourite (owner, #67).
        if (flow.step.bar == GuideBar.Menu && flow.stage >= 1 && demoKeys == 0 && t > MENU_O_OPEN_AT) {
            demoKeys = 1
            for (key in MENU_UP_KEYS) keys.light(key)
        }
        main.postDelayed(demoTick, DEMO_FRAME_MILLIS)
    }

    /**
     * How far the demo's move has gone at [t], from 0 to 1. On a Space-tap slide it's the thumb's slide on the keys, so the caret
     * moves while the thumb slides, after the hold (owner, 2026-11-21: "the finger should slide after 2. hold in the demo"); it
     * used to start at [TAPS_SHARE] of a longer demo, after the thumb had stopped.
     */
    private fun tapSlid(t: Float): Float {
        val taps = keys.cue as? GuideCue.Taps ?: return (t - TAPS_SHARE).coerceAtLeast(0f) / (1f - TAPS_SHARE)
        return GuideTapDrawing.demoSlid((t * demoLength).toLong(), taps.count, taps.drag)
    }

    private fun endDemo() {
        main.removeCallbacks(demoTick)
        if (demoBarPlayed) {
            demoBarPlayed = false
            GuideHooks.stripDemo(null)
        }
        if (demoStart < 0 && phantom.text.isEmpty()) return
        demoStart = -1
        keys.demo(false)
        phantom.text = ""
        field.hint = if (guideLooks == true) null else FIELD_HINT
        showGhost()
    }

    /**
     * Draws [demo] at [t], from 0 to 1, over the field. The field's own text is there too, but clear, so that what is added
     * lines up with it. Added text is grey; a word that goes is covered in the field's colour; a selection is washed in orange.
     */
    private fun showPhantom(demo: GuideDemo, t: Float) {
        val text = field.text.toString()
        val grey = ghostGrey()
        val built = SpannableStringBuilder(text)
        // Android logs an error for a span with no length, and this runs for every frame.
        if (text.isNotEmpty()) built.setSpan(ForegroundColorSpan(Color.TRANSPARENT), 0, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val gap = if (text.isEmpty() || text.endsWith(' ')) "" else " "
        val next = passage.wordAt(passage.track(typedSince(text)).next)
        // On a symbol slide what the demo types goes in the gap, where the cursor waits, never after the line (owner, v5.3: a
        // grey "p" sat after the line).
        val inGap = field.gap.takeIf { it in 0..text.length }
        fun add(added: String) {
            if (added.isEmpty()) return
            if (inGap != null) {
                val shown = added.trim()
                built.insert(inGap, shown)
                built.setSpan(ForegroundColorSpan(grey), inGap, inGap + shown.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                return
            }
            val start = built.length
            built.append(added)
            built.setSpan(ForegroundColorSpan(grey), start, built.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        val lastStart = text.trimEnd().lastIndexOf(' ') + 1
        val lastEnd = text.trimEnd().length
        val typing = demo == GuideDemo.TypeNext || demo == GuideDemo.SwipeNext || demo == GuideDemo.FixNext || demo == GuideDemo.TypeSlip
        if (typing && GuideScript.isMarks(next)) {
            // Marks go right after their word: the keys light one push at a time, and then the marks show in place.
            val pushes = markPushes(next)
            val shown = ((t / TYPE_SHARE) * pushes.size).toInt().coerceIn(0, pushes.size)
            while (demoKeys < shown) pushes[demoKeys++].forEach(keys::light)
            if (t > TYPE_SHARE) {
                built.delete(text.trimEnd().length, built.length)
                add(next + " ")
            }
        } else when (demo) {
            GuideDemo.TypeNext -> {
                val pushes = pushesFor(next, swiped = false)
                val shown = ((t / TYPE_SHARE) * pushes.size).toInt().coerceIn(0, pushes.size)
                lightPushes(pushes, shown)
                if (shown > 0) add(gap + pushes[shown - 1].text)
            }
            // The word lands at the end of the ghost's path, and its marks follow one push at a time.
            GuideDemo.SwipeNext -> if (t > SWIPE_LANDS) {
                val pushes = pushesFor(next, swiped = true)
                val marks = ((t - SWIPE_LANDS) / (MARKS_DONE - SWIPE_LANDS) * pushes.size).toInt()
                val shown = (1 + marks).coerceIn(1, pushes.size)
                lightPushes(pushes, shown)
                add(gap + pushes[shown - 1].text)
            }
            GuideDemo.FixNext -> when {
                t > FIX_LANDS -> add(gap + next)
                t > SWIPE_LANDS / 2 -> add(gap + GuideScript.slip(next))
            }
            // One flick, one word, gone at once. The held flick's slide has no demo in the field.
            // What goes, as the real flick takes it: the last word. The Backspace slide's extra e stays in the field until you press
            // Backspace yourself; its showing is on the keys alone (owner, 2026-11-16: "the e vanished before anything is pressed as
            // a demo. I dont want it vanished").
            GuideDemo.DeleteLetter -> Unit
            GuideDemo.DeleteLast -> demoRange(demo, text, null)?.takeIf { t > FLICK_GONE }?.let { gone ->
                built.setSpan(BackgroundColorSpan(fieldFill()), gone.first, gone.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            GuideDemo.MoveCursor -> if (lastEnd > 0) {
                val back = (tapSlid(t) * (lastEnd - lastStart + 1)).toInt()
                val at = (lastEnd - back).coerceIn(1, lastEnd)
                built.setSpan(BackgroundColorSpan(GuideMotion.faded(Accent.colour, CARET_ALPHA)), at - 1, at, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            }
            // What the taps select: the last word, or the words the slide marks, as a real select takes them.
            GuideDemo.SelectLast, GuideDemo.SelectTarget -> {
                val taps = keys.cue as? GuideCue.Taps
                val range = demoRange(demo, text, field.target)
                if (range != null && taps != null) {
                    // On the thumb's clock: the word in front as the third tap lands, then the rest as the thumb slides.
                    if (GuideTapDrawing.demoLanded((t * demoLength).toLong(), taps.count, taps.drag)) {
                        val word = text.indexOf(' ', range.first).let { if (it < 0 || it > range.last) range.last else it - 1 }
                        val end = maxOf(word, range.first + ((range.last - range.first) * tapSlid(t)).roundToInt())
                        built.setSpan(BackgroundColorSpan(GuideMotion.faded(Accent.colour, SELECT_ALPHA)), range.first, end + 1,
                            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                    }
                } else range?.takeIf { t > TAPS_SHARE }?.let { picked ->
                    val wash = ((t - TAPS_SHARE) / .2f).coerceIn(0f, 1f) * SELECT_ALPHA
                    built.setSpan(BackgroundColorSpan(GuideMotion.faded(Accent.colour, wash)), picked.first, picked.last + 1, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                }
            }
            is GuideDemo.HoldLetter -> {
                val key = keyFor(demo.key)
                val symbol = Keys.letter(key, KeyEvent.META_ALT_ON) ?: demo.key
                if (t < HOLD_TURNS) {
                    keys.light(key)
                    add(gap + key.lowercase())
                } else {
                    if (!demoTurned) {
                        demoTurned = true
                        keys.flip(key, symbol)
                    }
                    add(gap + symbol)
                }
            }
            // A slip typed key by key; then Space lights, the bar shows the fix swapping in, and the right word takes its place.
            GuideDemo.TypeSlip -> {
                val slip = GuideScript.slip(next)
                val pushes = pushesFor(slip, swiped = false)
                val shown = ((t / SLIP_TYPED) * pushes.size).toInt().coerceIn(0, pushes.size)
                lightPushes(pushes, shown)
                if (t >= SLIP_TYPED && !demoBarPlayed) {
                    demoBarPlayed = true
                    GuideHooks.stripDemo(GuideHooks.StripDemo.Fix(slip, next))
                }
                if (t < SLIP_FIXED) {
                    if (shown > 0) add(gap + pushes[shown - 1].text)
                } else {
                    if (!demoTurned) {
                        demoTurned = true
                        keys.light(Layout.SPACE)
                    }
                    add(gap + next + " ")
                }
            }
            is GuideDemo.AltLetter -> {
                val key = keyFor(demo.key)
                val symbol = Keys.letter(key, KeyEvent.META_ALT_ON) ?: demo.key
                val pushed = listOf(Layout.ALT, key)
                val due = (t / ALT_KEYS_SHARE * pushed.size).toInt().coerceAtMost(pushed.size)
                while (demoKeys < due) keys.light(pushed[demoKeys++])
                if (t > ALT_KEYS_SHARE) add(gap + symbol)
            }
            GuideDemo.CopyLast -> if (lastEnd > lastStart && t > TAPS_SHARE) {
                val wash = ((t - TAPS_SHARE) / .2f).coerceIn(0f, 1f) * SELECT_ALPHA
                built.setSpan(BackgroundColorSpan(GuideMotion.faded(Accent.colour, wash)), lastStart, lastEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                if (t > COPY_KEYS && demoKeys == 0) {
                    demoKeys = 1
                    keys.light(Layout.FN)
                    keys.light("C")
                }
            }
            is GuideDemo.Insert -> {
                val pushed = (t / INSERT_SHARE * demo.keys.size).toInt().coerceAtMost(demo.keys.size)
                if (pushed > demoKeys) {
                    keys.light(demo.keys[pushed - 1])
                    demoKeys = pushed
                }
                if (t > INSERT_SHARE) add(gap + demo.text)
            }
        }
        phantom.text = if (guideLooks == true && flow.step.chapter == GuideChapter.Typing) "" else built
        phantom.scrollTo(0, field.scrollY)
    }

    /**
     * What a lesson needs before it starts: something on the clipboard to paste, a word already selected so that the paste goes in
     * its place, and the guide's own clips in the keyboard's clipboard, in place of the user's, so that it has something to show.
     */
    private fun setUpLesson(step: GuideStep) {
        step.clip?.let { text ->
            putGuideClip(text)
            main.postDelayed({ GuideHooks.dismissClip() }, CLIP_HIDE_MILLIS)
        }
        // A selection is cream (owner, v5.3), except where it is the target: the paste slide says "Paste over the orange words", so
        // its selection is washed in orange, light enough that the cream words still read on it (Master, 2026-11-13).
        field.highlightColor = GuideMotion.faded(if (step.preselect) Accent.colour else GuideColours.CREAM,
            if (step.preselect) PASTE_SELECTION_ALPHA else SELECTION_ALPHA)
        if (step.preselect && field.selectionStart == field.selectionEnd) {
            // The words that the text's first sentence points at: "Paste over this word."
            val start = field.text.toString().indexOf(PASTE_OVER)
            if (start >= 0) field.setSelection(start, start + PASTE_OVER.length)
        }
        // The clipboard shows the slide's own clips, or the user's again once a slide has none.
        GuideHooks.seedClips(step.sandboxClips)
    }

    /** What was on the clipboard before the guide put its own clip there, or null for nothing. See [putGuideClip]. */
    private var userClip: android.content.ClipData? = null
    private var holdsUserClip = false

    /**
     * Puts [text] on the clipboard for the paste slide, keeping what you had there first, which [giveClipBack] puts back (bug hunt
     * 2.1, #32: the paste slide replaced your clipboard for good).
     */
    private fun putGuideClip(text: String) {
        if (!holdsUserClip) {
            userClip = runCatching { clipboard.primaryClip }.getOrNull()?.takeUnless { it.description?.label == GuideHooks.CLIP_LABEL }
            holdsUserClip = true
        }
        runCatching { clipboard.setPrimaryClip(android.content.ClipData.newPlainText(GuideHooks.CLIP_LABEL, text)) }
    }

    /**
     * Your own clip again, as the paste slide is left, or the guide goes out of sight or closes: only if the guide's is still
     * there, so anything you copied since stays. With nothing there before, the clipboard is emptied.
     */
    private fun giveClipBack() {
        if (!holdsUserClip) return
        holdsUserClip = false
        val own = userClip
        userClip = null
        if (runCatching { clipboard.primaryClipDescription?.label }.getOrNull() != GuideHooks.CLIP_LABEL) return
        runCatching { if (own != null) clipboard.setPrimaryClip(own) else clipboard.clearPrimaryClip() }
    }

    /** The letter key for [key]: itself, or for a symbol, the key that types it with Alt on this phone. */
    private fun keyFor(key: String) = if (key.length == 1 && key[0].isLetter()) key.uppercase() else altKeys[key.firstOrNull() ?: ' '] ?: key

    private fun markPushes(marks: String) = GuideScript.markKeys(marks, TypingSettings.autoPunctuationIn(this, InputMethod.ENGLISH_ID)) { altKeys[it] }

    private fun pushesFor(word: String, swiped: Boolean) = demoPushes
        ?: GuideScript.pushes(word, swiped, TypingSettings.autoPunctuationIn(this, InputMethod.ENGLISH_ID)) { altKeys[it] }.also { demoPushes = it }

    /** Lights the keys of every push up to [shown] that has not lit yet. */
    private fun lightPushes(pushes: List<DemoPush>, shown: Int) {
        while (demoKeys < shown) pushes[demoKeys++].keys.forEach(keys::light)
    }

    /** Adds words to the end of the text, as if typed, without a step taking them as done. */
    private fun addText(words: String) {
        seeding = true
        val text = field.text.toString()
        val joined = if (text.isEmpty() || text.endsWith(' ')) words else " $words"
        field.text.append(joined)
        field.setSelection(field.text.length)
        seeding = false
    }

    private fun swapIn(view: TextView, text: String, delay: Long) {
        view.animate().cancel()
        view.text = text
        view.translationX = 0f
        if (!GuideMotion.enabled) {
            view.alpha = 1f
            view.translationY = 0f
            return
        }
        // The guide's one move (design v2): a fade and a rise of 8 dp, 220 ms, easing out.
        view.alpha = 0f
        view.translationY = dp(MOVE_RISE).toFloat()
        view.animate().alpha(1f).translationY(0f).setStartDelay(delay).setDuration(MOVE_MILLIS).setInterpolator(EASE_OUT).start()
    }

    private fun showHint(text: String) {
        if (guideLooks == true && !keepHint) {
            showChip(text)
            return
        }
        hint.text = text
        if (hint.visibility != View.VISIBLE) {
            hint.visibility = View.VISIBLE
            hint.alpha = 0f
            hint.translationY = dp(8).toFloat()
        }
        hint.animate().alpha(1f).translationY(0f).setDuration(MOVE_MILLIS).setInterpolator(EASE_OUT).start()
    }

    private fun hideHint() {
        hint.animate().cancel()
        hint.visibility = View.GONE
    }

    private fun offerFor(step: GuideStep) {
        val missing = flow.missing
        when {
            step.offersShare && Contributions.unanswered(this) -> showOffer(SHARE_OFFER)
            step.chapter == GuideChapter.End -> offer.visibility = View.GONE
            step.pause -> showOffer("Go type something")
            !ready -> showOffer("Pick TitanKeys")
            missing != null && (!missing.optional || helpShown) -> showOffer(missing.offer)
            else -> offer.visibility = View.GONE
        }
    }

    private fun showOffer(text: String) {
        offer.text = text
        offer.visibility = View.VISIBLE
        offer.alpha = 1f
    }

    private fun offerPressed() {
        setupPart?.let {
            if (keysWarning) {
                // Set them up: back to the part as it was.
                keysWarning = false
                setUp(it, auto = false)
            } else if (!setupChanging) openPart(it)
            return
        }
        val step = flow.step
        when {
            // The app shows the full disclosure, with "I agree" and "No thanks". Nothing is shared before that.
            step.offersShare && Contributions.unanswered(this) -> openShare()
            step.pause -> leave()
            !ready -> input.showInputMethodPicker()
            else -> flow.missing?.let { need ->
                writeNeed(need)
                // The keyboard reads its settings when the field starts.
                input.restartInput(field)
                offerFor(step)
                backOnTrack()
            }
        }
    }

    private fun writeNeed(need: GuideNeed) = when (need) {
        // The guide types English, so English's own hold is the one it turns on (TypingSettings.PER_LANGUAGE).
        GuideNeed.HoldSymbols -> TypingSettings.holdSymbolsIn(this, InputMethod.ENGLISH_ID, true)
        GuideNeed.CursorControl -> TypingSettings.cursorControl(this, true)
        GuideNeed.SwipeTyping -> TypingSettings.swipeTyping(this, true)
    }

    private fun readSettings() = GuideSettings(
        holdSymbols = TypingSettings.holdSymbolsIn(this, InputMethod.ENGLISH_ID),
        cursorControl = TypingSettings.cursorControl(this),
        swipeTyping = TypingSettings.swipeTyping(this),
        panelOpen = panelOpen,
        shareUnanswered = Contributions.unanswered(this),
    )

    /**
     * Decides between setup and the story. Setup shows before the story while any part is missing, and again during the story if
     * the keyboard stops being TitanKeys, as the story needs it. A part that is done moves setup on.
     */
    private fun checkKeyboard() {
        if (setupChanging) return
        // The playground asks only what the front page does, so ✕ or Back from it never loops back to it (review, M2).
        val missing = if (repairing) repairMissing() else PhoneSetup.missing(this, guide = !playground)
        val shown = setupPart
        if (shown != null && shown !in missing) {
            // The part on the screen is done, by the guide's page or by hand.
            partDone(missing.firstOrNull())
            return
        }
        if (missing.isNotEmpty() && (!started || shown != null || SetupPart.Enable in missing || SetupPart.Choose in missing)) {
            if (missing.first() != shown) setUp(missing.first(), auto = false)
            return
        }
        if (repairing) {
            finish()
            return
        }
        if (keyboardChecked && ready) return
        keyboardChecked = true
        ready = true
        if (!started) begin() else reveal(flow.step)
    }

    /** Shows a part of setup, with the button that opens its page. [auto] opens the page by itself after a short beat. */
    private fun setUp(part: SetupPart, auto: Boolean) {
        if (setupPart == null) {
            ready = false
            keyboardChecked = false
            busy = true
            main.removeCallbacks(startDemo)
            endDemo()
            main.removeCallbacks(showHelp)
            keyboardShown(false)
            for (view in listOf(field, keys, script, next, previous, again, segments)) {
                view.animate().cancel()
                view.alpha = 0f
                view.visibility = View.INVISIBLE
            }
            for (view in listOf(chapter, close)) view.animate().alpha(1f).setStartDelay(0).setDuration(FADE_MILLIS).start()
        }
        setupPart = part
        keysWarning = false
        decorate(GuideDecor.SETUP)
        guideLook(false)
        unlockKeyboard()
        showChapter(SetupPart.LABEL)
        hideHint()
        swapIn(title, part.title, 0)
        swapIn(body, part.body, ENTER_STAGGER_MILLIS)
        showOffer(part.action)
        showSetupSkip(part)
        main.removeCallbacks(openAuto)
        autoPart = part.takeIf { auto }
        if (auto && visible) main.postDelayed(openAuto, SETUP_AUTO_MILLIS)
    }

    private fun openPart(part: SetupPart, disclosed: Boolean = false) {
        main.removeCallbacks(openAuto)
        autoPart = null
        hideHint()
        if (repairFixture) {
            dismissRepair(part)
            checkKeyboard()
            return
        }
        // Google Play asks for its own disclosure before Accessibility opens. "Not now" lets setup go on without it.
        if (part == SetupPart.Back && (!BackDisclosureActivity.agreed(this) || repairing && !disclosed)) {
            @Suppress("DEPRECATION")
            startActivityForResult(BackDisclosureActivity.forGuide(this), DISCLOSURE_REQUEST)
            return
        }
        // Android asks for the contacts itself, from an app screen, which turns Names from my contacts on only if it's allowed.
        // The part has said what it's for first (owner, #87).
        if (part == SetupPart.Contacts) {
            @Suppress("DEPRECATION")
            startActivityForResult(Intent(this, ContactsPermissionActivity::class.java), CONTACTS_REQUEST)
            return
        }
        if (PhoneSetup.pages(this, part).isEmpty()) {
            PhoneSetup.chooseKeyboard(this)
            return
        }
        try {
            PhoneSetup.open(this, part) { page -> startActivityForResult(page, SETUP_REQUEST) }
        } catch (error: RuntimeException) {
            showHint(SETUP_NO_PAGE)
            return
        }
        openedPart = part
        awaitingAccessibility = part == SetupPart.Back
        main.removeCallbacks(watchSetup)
        watchSince = SystemClock.uptimeMillis()
        main.postDelayed(watchSetup, SETUP_POLL_MILLIS)
    }

    /**
     * A part that can be passed over has its line under the button: Skip with what won't work for Sym and fn (owner, #72:
     * "skippable with a warning"), Not now for contact names (owner, #87). A press passes it over, and the guide doesn't ask again.
     */
    private fun showSetupSkip(part: SetupPart) {
        hint.setOnClickListener(null)
        val skip = (if (keysWarning) SetupPart.KEYS_WARN_SKIP else part.skip) ?: return
        showHint(skip)
        hint.onPress(haptics) {
            if (setupPart != part || setupChanging) return@onPress
            // The keys' Not now warns first, with what won't work: Skip anyway passes it, Set them up goes back (owner, #72).
            if (part == SetupPart.Keys && !keysWarning) {
                keysWarning = true
                swapIn(title, SetupPart.KEYS_WARN_TITLE, 0)
                swapIn(body, SetupPart.KEYS_WARN_BODY, ENTER_STAGGER_MILLIS)
                showOffer(SetupPart.KEYS_WARN_BACK)
                showSetupSkip(part)
                return@onPress
            }
            keysWarning = false
            hint.setOnClickListener(null)
            main.removeCallbacks(watchSetup)
            openedPart = null
            PhoneSetup.skip(this, part)
            dismissRepair(part)
            checkKeyboard()
        }
    }

    /** The keys' part shows its warning, after Not now: its button goes back to the part. */
    private var keysWarning = false

    /** The key [step] needs that isn't Programmable key, after setup's Keys part was skipped, or null. See [programmableKeys]. */
    private fun keyOff(step: GuideStep): String? = keyOff(step, PhoneSetup.skipped(this, SetupPart.Keys)) { name ->
        PhoneChecks.programmable(this, if (name == SYM_KEY) PhoneChecks.Key.Sym else PhoneChecks.Key.Fn)
    }

    /** A part of setup is done: a pulse and a line, then the [next] part, which opens by itself. After the last, the story starts. */
    private fun partDone(next: SetupPart?) {
        setupChanging = true
        main.removeCallbacks(openAuto)
        autoPart = null
        hideHint()
        offer.visibility = View.GONE
        haptics.celebrate()
        overlay.sweep()
        showReaction(if (next == null) SetupPart.ALL_DONE else SetupPart.DONE)
        main.postDelayed({
            setupChanging = false
            if (next != null) setUp(next, auto = true) else setupFinished()
        }, if (next == null) SETUP_FINISH_MILLIS else SETUP_BEAT_MILLIS)
    }

    @Deprecated("Android activity result callback")
    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        // Back from Share swipes' policy, however it was left: the end screen shows the answer, or still offers it.
        if (requestCode == SHARE_REQUEST) {
            showEndChoices()
            return
        }
        // Android has answered about the contacts, yes or no: the guide doesn't ask again, and setup moves on (owner, #87).
        if (requestCode == CONTACTS_REQUEST) {
            PhoneSetup.skip(this, SetupPart.Contacts)
            dismissRepair(SetupPart.Contacts)
            if (TypingSettings.contactNames(this)) checkKeyboard() else {
                // Android said no: the part says so, and where to turn it on later, then setup moves on.
                hideHint()
                hint.setOnClickListener(null)
                offer.visibility = View.GONE
                SetupPart.Contacts.help?.let { swapIn(body, it, 0) }
                main.postDelayed({ checkKeyboard() }, CONTACTS_NO_MILLIS)
            }
            return
        }
        if (requestCode != DISCLOSURE_REQUEST) return
        // After "Agree" Accessibility opens as before. After "Not now" the part is no longer missing, and setup moves on.
        if (resultCode == RESULT_OK && setupPart == SetupPart.Back) openPart(SetupPart.Back, disclosed = true) else {
            if (setupPart == SetupPart.Back) dismissRepair(SetupPart.Back)
            checkKeyboard()
        }
    }

    private fun setupFinished() {
        setupPart = null
        if (repairing) {
            finish()
            return
        }
        title.animate().cancel()
        title.scaleX = 1f
        title.scaleY = 1f
        for (view in listOf(field, keys, script, segments)) view.visibility = View.VISIBLE
        again.visibility = View.GONE
        keyboardChecked = true
        ready = true
        keyboardShown(true)
        if (!started) begin() else reveal(flow.step)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(REPAIR, repairs)
        supportTotals?.let { outState.putLongArray(SUPPORT_TOTALS, it) }
    }

    /** The keyboard stays up for the story and the playground, and stays down during setup. */
    private fun keyboardShown(want: Boolean) {
        val shown = want && keyboardHere() && supportInvite == null
        val state = if (shown) WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE else WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        window.setSoftInputMode(state or WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        // Down, the field can't take focus. Cleared, focus otherwise goes straight back to the field, the first thing that takes it,
        // and the keyboard starts on it again, and since nothing was typed there yet, it takes the hide for a stale one and shows
        // its bar anyway (build #9: the bar on the end after skipping the clipboard slide).
        field.isFocusable = shown
        field.isFocusableInTouchMode = shown
        if (shown) {
            field.requestFocus()
            input.showSoftInput(field, InputMethodManager.SHOW_IMPLICIT)
        } else {
            field.clearFocus()
            input.hideSoftInputFromWindow(field.windowToken, 0)
        }
    }

    /** The finale and the end have no field and no keyboard ([GuideStep.keyboard]); the playground always has them. */
    private fun keyboardHere() = playground || (!atEnd() && flow.step.keyboard)

    /** The playground: the name, a line to follow if you like, the field and the keys. Nothing is checked, and nothing waits. */
    private fun showPlayground() {
        guideLook(false)
        playgroundLook()
        unlockKeyboard()
        busy = true
        passed = false
        keys.appear()
        keys.corners = false
        for (view in listOf(next, previous, again, close, offer)) view.visibility = View.GONE
        hideHint()
        guideAction.visibility = View.VISIBLE
        settingsAction.visibility = View.VISIBLE
        // The header (design v2): the wordmark on the left, the words a minute in the middle once you type, Guide and Settings on
        // the right, and a fixed height, so it never jumps (owner: the name grew when a panel opened).
        paintChapter()
        paintWpm()
        // The owner's front page: the text box's orange accent, and the touch zone's corner brackets on the keys.
        field.accent = true
        keys.zoneMarks = true
        // What you typed comes back with its line to type along to, if you left the playground with Home or its buttons; otherwise
        // the playground's own text, made for speed, in a new order each time.
        val kept = playgroundKept
        playgroundKept = null
        if (kept != null) keepPlayground(kept) else startPassage(PlaygroundText.make(kotlin.random.Random(SystemClock.uptimeMillis())))
        // After Reset literally everything, the front page says so once (FreshStart).
        swapIn(body, FreshStart.take(this) ?: PLAYGROUND_BODY, 0)
        for (view in listOf(title, field, keys, chapter, script, guideAction, settingsAction))
            view.animate().alpha(1f).setStartDelay(0).setDuration(FADE_MILLIS).start()
        showScript()
        root.post(::showSupportInvite)
        field.requestFocus()
        focusPlaygroundField()
    }

    private fun showSupportInvite() {
        if (playgroundFromEnd || !visible || !hasWindowFocus() || settingUp || supportInvite != null || isFinishing || isDestroyed) return
        val restored = supportTotals
        val totals = restored ?: if (checkSupportOnOpen) {
            checkSupportOnOpen = false
            SupportStats.claimInvite(this, intent.getBooleanExtra(SUPPORT_OPEN, false))
        } else null
        if (totals == null) return
        // The once-only invite is the support page itself, in popup mode, over the front page (owner, 2026-11-19).
        if (restored == null) {
            startActivity(com.titankeys.support.SupportWebActivity.intent(this, "popup"))
            return
        }
        val invite = SupportInviteView(this, totals, haptics, animate = false, close = ::closeSupportInvite)
        supportTotals = totals
        supportInvite = invite
        column.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        column.descendantFocusability = ViewGroup.FOCUS_BLOCK_DESCENDANTS
        keyboardShown(false)
        root.addView(invite, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        invite.requestApplyInsets()
        invite.requestFocus()
    }

    private fun closeSupportInvite(openSupport: Boolean) {
        val invite = supportInvite ?: return
        supportInvite = null
        supportTotals = null
        root.removeView(invite)
        column.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
        column.descendantFocusability = ViewGroup.FOCUS_BEFORE_DESCENDANTS
        if (openSupport) {
            // An invite restored after process death has no callback to the underlying page.
            if (playgroundExit == null) startActivity(Connected.pageIntent(this, "/support"))
            leavePlayground(PLAYGROUND_SUPPORT)
        } else {
            keyboardShown(ready && !settingUp)
            focusPlaygroundField()
        }
    }

    /** Puts back what [kept] holds: the typed text, the cursor, and the line to type along to, where it was. */
    private fun keepPlayground(kept: PlaygroundKept) {
        seeding = true
        field.setText(kept.text)
        field.setSelection(kept.selection.coerceIn(0, field.length()))
        seeding = false
        passage = kept.passage
        passageFrom = kept.passageFrom
        passageText = kept.passageText
        passageSource = kept.passageSource
        passageLayout = null
        passageLine = -1
    }

    /** The playground's Guide and Settings buttons: the app opens that page, and the playground opens again when you come back. */
    private fun leavePlayground(action: String) {
        // With no app screen to tell (it went, or a restore lost the callback), its button opens its page itself, so one press
        // is always enough (owner, 2026-12-03: Settings took two presses; the first only closed the playground, which the app
        // then opened again).
        if (playgroundExit == null && !playgroundFromEnd) PLAYGROUND_PAGES[action]?.let { startActivity(Connected.pageIntent(this, it)) }
        playgroundExit?.invoke(action)
        playgroundExit = null
        finish()
    }

    /** Sends for the guide when a Settings page opened in a task of its own, which closing it from here cannot reach. */
    private fun bringBack() {
        try {
            startActivity(Intent(this, GuideActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
        } catch (error: RuntimeException) {
            // Android can refuse this from the background. Then the guide waits until you come back to it.
        }
    }

    private fun fieldChanged() {
        if (!::field.isInitialized || !::script.isInitialized) return
        showScript()
        if (seeding) return
        if (!playground && ready && !changing && resetField()) return
        val start = min(field.selectionStart, field.selectionEnd).coerceAtLeast(0)
        val end = max(field.selectionStart, field.selectionEnd).coerceAtLeast(0)
        if (!playground) aim()
        // The cursor coming into the steer slide's word is felt, once each time.
        val entered = steerAim?.let { start == end && start in it.first..it.last + 1 } == true
        if (entered && !inSteerAim && flow.step.id == "steer" && !passed) haptics.play(Haptic.SelectionWord)
        inSteerAim = entered
        handle(KeyboardEvent.FieldChanged(field.text.toString(), start, end))
    }

    /**
     * Marks in orange what the slide aims at, in the field, and tells the slide (design v4): the stray letter on the Backspace slide,
     * the last word on the flick slide, a word left of the cursor on the steer slide. The menu slide's TitanKeys is selected instead.
     * Nothing on other slides, or once the guide's look is off.
     */
    private fun aim() {
        if (!::field.isInitialized) return
        val text = field.text.toString()
        val step = flow.step
        val range = if (playground || guideLooks != true) null else when (step.id) {
            "backspace" -> if (text.trimEnd() == BACKSPACE_SEED) text.trimEnd().length - 1..text.trimEnd().length - 1 else null
            "flick" -> if (passed) null else flickTarget(text)
            "hold" -> if (passed) null else holdTarget(text, field.selectionStart)
            // The menu slide's TitanKeys is selected, never underlined (owner, 2026-11-13).
            "steer", "selectmore" -> steerAim
            else -> null
        }
        // A symbol slide's gap, while it's empty: where the cursor waits for the symbol.
        field.gapSymbol = step.symbol.orEmpty()
        field.gap = if (playground || guideLooks != true || passed || step.symbol == null || step.line.isEmpty() ||
            text.trimEnd() != gapSeed(step.line, step.symbol).trimEnd()) -1 else gapCursor(step.line, step.symbol)
        field.target = range
        flow.aim(range)
    }

    /**
     * The delete chapter's field, emptied, comes back with more to delete, and words to match. The steering line, deleted, comes
     * back as the reset line. The steering line also keeps the cursor far from its ends, so it never reaches one. True if it reset.
     */
    private fun resetField(): Boolean {
        val step = flow.step
        val text = field.text.toString()
        when (step.chapter) {
            GuideChapter.Delete -> if (text.isBlank()) {
                val heading = DELETE_RESETS[deleteResets.coerceAtMost(DELETE_RESETS.lastIndex)]
                deleteResets++
                seeding = true
                field.setText(step.seed + " ")
                field.setSelection(step.cursorAt?.invoke(field.text.toString())?.coerceIn(0, field.length()) ?: field.length())
                seeding = false
                flow.seed(field.text.toString(), field.selectionStart)
                if (!passed) showScenario(heading, flow.instruction)
                return true
            }
            GuideChapter.Steering -> {
                if (steerLength > 0 && text.length < steerLength - STEER_DELETE_LEEWAY) {
                    seeding = true
                    seedSteering(step.seed)
                    seeding = false
                    flow.seed(field.text.toString())
                    if (!passed) showScenario(STEER_RESET, flow.instruction)
                    return true
                }
                recentre()
            }
            else -> Unit
        }
        return false
    }

    /** Puts [line] in the field, with a space after it. */
    private fun seedSteering(line: String) {
        // Only the slide's own line, as on every slide (owner, #66 and M1: "this should also be one line only").
        val text = "$line "
        field.setText(text)
        steerLength = text.length
        // The cursor starts at the end of the slide's line; the word to move to is on its line, to the left (owner, #66).
        field.setSelection(text.length - 1)
        steerAim = null
        inSteerAim = false
        if (flow.step.id == "steer") field.post { pickSteerAim() }
        // Grab a bunch: its words are marked, and the cursor waits right before them, their line at the top of the field.
        if (flow.step.id == "selectmore") grabTarget(text, 0)?.let { words ->
            steerAim = words
            field.setSelection(words.first)
            field.post {
                val own = field.layout ?: return@post
                field.scrollTo(0, own.getLineTop(own.getLineForOffset(words.first)))
                aim()
            }
        }
    }

    /**
     * The steer slide's word, once the field has its line: on the cursor's own line as the field wraps it, left of the cursor,
     * picked from the line's words by [steerTarget], so it follows the line if its words change (owner, #66).
     */
    private fun pickSteerAim() {
        if (flow.step.id != "steer" || playground) return
        val own = field.layout ?: return
        val cursor = field.selectionStart.coerceAtLeast(0)
        val cursorLine = own.getLineForOffset(cursor)
        val text = field.text.toString()
        steerAim = steerTarget(text, own.getLineStart(cursorLine) until own.getLineEnd(cursorLine), cursor)
        field.scrollTo(0, own.getLineTop(cursorLine))
        inSteerAim = false
        aim()
    }

    /** The cursor near either end of the steering line moves by a whole line, to the same place in a copy nearer the middle. */
    private fun recentre() {
        // The steering text no longer loops (v5), so there's no copy to move to.
        if (!flow.step.seed.isEmpty()) return
        val start = field.selectionStart
        val end = field.selectionEnd
        if (start < 0 || end < 0) return
        val text = field.text.toString()
        // The copies are joined by a space, so one time round is the line and its space.
        val period = steerPeriod(text) + 1
        val length = text.length
        if (period * 2 >= length) return
        val shift = when {
            start < period -> period * (STEER_LOOPS / 2)
            end > length - period -> -period * (STEER_LOOPS / 2)
            else -> return
        }
        if (start + shift < 0 || end + shift > length) return
        // The marked word moves with the cursor, to the same word in its copy of the line.
        steerAim = steerAim?.let { (it.first + shift)..(it.last + shift) }
        field.setSelection(start + shift, end + shift)
    }

    /** The length of one time round the steering line in [text]. */
    private fun steerPeriod(text: String): Int {
        return flow.step.seed.length
    }

    /** A touch on the field, on a slide about doing that from the keys. */
    private fun fieldTouched() {
        if (playground || passed || busy) return
        val step = flow.step
        if (step.chapter == GuideChapter.Steering) return showScenario(SCREEN_TOUCHED, flow.instruction)
        // The menu slide's box keeps TitanKeys selected, and took the touch: the slide says where to tap instead, with a no.
        if (step.selected != null) {
            haptics.play(Haptic.GuideBlocked)
            showChip(MENU_NOT_BOX, force = true)
            return
        }
        // A slide whose cursor has to be in one place, a gap or the word to delete: a touch on the screen that moved it puts it
        // back, and says the keys do this (owner, 2026-11-13: every way to fail recovers).
        val place = step.cursorAt ?: return
        main.post {
            if (passed || flow.step !== step) return@post
            val want = place(field.text.toString()).coerceIn(0, field.length())
            if (field.selectionStart == want && field.selectionEnd == want) return@post
            field.setSelection(want)
            haptics.play(Haptic.GuideBlocked)
            showChip(SCREEN_PUT_BACK, force = true)
        }
    }

    private fun trace(message: JSONObject) {
        // A finger on the touchpad is someone there: no idle chip, and the demo waits.
        if (!playground && ::phantom.isInitialized) acted()
        val path = message.getJSONArray("points")
        val points = (0 until path.length()).map { index ->
            val point = path.getJSONArray(index)
            floatArrayOf(point.getDouble(0).toFloat(), point.getDouble(1).toFloat(), point.optDouble(2, 1.0).toFloat())
        }
        val reset = message.getBoolean("reset")
        val lifted = message.getString("event") == "lift"
        fingerDown = !lifted
        if (reset) {
            travel = 0f
            lastPoint = null
        }
        for (point in points) {
            lastPoint?.let { travel += hypot((point[0] - it[0]) * 10, (point[1] - it[1]) * 4) }
            lastPoint = point
        }
        keys.trace(points, reset, lifted)
        if (!playground) followContact(points, reset, lifted)
        waitForHelp()
        if (lifted) freezeRegrets()
        acted()
        if (!busy && ready) judge(KeyboardEvent.Moved(travel, lifted))
    }

    // The guide for people new to the phone (#90): the Space taps light the drawing as they land, a tap beside the patch or a
    // lone tap says so, a swipe far from its word shows the word's path, and the raw log notes each slide and miss.

    /** The Space-tap slides' taps, as the touchpad's traces show them: see [TapMeter]. Null on other slides. */
    private var tapMeter: TapMeter? = null
    /** When the finger in the trace came down, where, and the trail it made, in the touchpad's space. */
    private var contactAt = -1L
    private var contactFirst: FloatArray? = null
    private val contactTrail = ArrayList<FloatArray>()
    /** The grey word when the swipe began, which a far swipe is measured against. */
    private var contactWord = ""
    /** When the last tap lifted, and when Space was last pressed down, to tell a lone tap from a press. */
    private var tapLiftedAt = -1L
    private var spacePushedAt = -1L

    /** A finger came down or lifted, from [trace]: the tap meter, and a tap beside the patch. */
    private fun followContact(points: List<FloatArray>, reset: Boolean, lifted: Boolean) {
        val now = SystemClock.uptimeMillis()
        if (reset) {
            contactAt = now
            contactFirst = points.firstOrNull()
            contactTrail.clear()
            contactWord = expectedWord()
            // A tap meant as the next one, but too late for the keyboard: the slide says so (owner, 2026-11-16).
            if (tapMeter?.down(now) == true && flow.stage == 0 && !passed && !settingUp)
                tapMeter?.let { missed(GuideMiss.Slow, tapMissLine(GuideMiss.Slow, it.taps)) }
        }
        contactTrail += points
        val meter = tapMeter
        if (lifted && meter != null) {
            val first = contactFirst
            val tap = contactAt >= 0 && now - contactAt < TapMeter.TAP_MILLIS && travel < TapMeter.TAP_TRAVEL
            meter.up(now, tap)
            if (tap) tapLiftedAt = now
            // A tap that landed beside the patch, where the touchpad doesn't count it (#90).
            if (tap && first != null && !CursorGesture.inZone(first[0], first[1]) && flow.stage == 0 && !passed && !settingUp)
                missed(GuideMiss.Beside, tapMissLine(GuideMiss.Beside, meter.taps))
        }
        if (meter != null && (reset || lifted)) keys.taps(meter)
    }

    /** Says what a miss was, as a chip, and notes it in the raw log. */
    private fun missed(miss: GuideMiss, line: String, detail: String? = null) {
        haptics.play(Haptic.GuideBlocked)
        showChip(line, force = true)
        logMark(GuideLog.MISS, GuideLog.missLabel(flow.step.id, miss, detail))
    }

    /**
     * A swipe recognised on the swipe slide: if it went far from the grey word's path ([SWIPE_FAR_KEYS]), the drawing shows the
     * word's path next to the finger's, and a line on how to swipe, even when the slide passes (#90).
     */
    private fun coachSwipe() {
        if (flow.step.id != "swipe" || contactTrail.size < 2 || contactWord.isEmpty()) return
        val distance = swipeDistance(contactTrail, contactWord)
        if (!swipeFar(distance)) return
        keys.compare(wordPath(contactWord), contactTrail.toList())
        missed(GuideMiss.FarSwipe, SWIPE_COACH, "%.1f".format(java.util.Locale.ROOT, distance))
    }

    /**
     * A line for the raw log, on the phone only, as the log keeps everything today: the keyboard takes it as a mark, in TitanKeys
     * Debug's full log only ([RawLog.MARK_ACTION]).
     */
    private fun logMark(kind: String, label: String) {
        if (playground) return
        try {
            input.sendAppPrivateCommand(field, RawLog.MARK_ACTION, Bundle().apply {
                putString("kind", kind)
                putString("label", label)
            })
        } catch (error: RuntimeException) {
            // The log is a debugging aid: a refused mark changes nothing in the guide.
        }
    }

    // The playground's speed: while you type, the name turns into words a minute, the screen warms towards orange, and from 40
    // words a minute the playground comments on it and puts on a show: see [WpmComments] and [WpmEffects]. Five seconds with
    // nothing, and the number counts back down to nothing, and the show winds down with it.

    private val wpm = WpmMeter()
    /** When the playground last heard real typing, a letter, a swipe or a bar word, or -1 after a key that typed nothing of yours. */
    private var typedAt = -1L
    /** The field's length as the speed last saw it, to tell text that grows from text that goes. */
    private var wpmLength = 0
    /** fn or Ctrl is held, as the keyboard last said. */
    private var ctrlOn = false
    /** The show's five big moments, which play a haptic each: see [PlaygroundMoments]. */
    private val moments = PlaygroundMoments()
    /** The show as it is now, for a lightning flash to check. */
    private var showing = WpmEffects.NONE
    /** The speed that shows: it counts up and down towards the real one, so that nothing ever jumps or cuts off. */
    private var shownWpm = 0f
    private var showingWpm = false
    /** The comment's step that shows, from [WpmComments.STEPS], or -1 for none. */
    private var commentStep = -1
    /** When that comment came, for [WpmMeter.COMMENT_MIN_MILLIS]. */
    private var commentAt = 0L
    private val comments by lazy { resources.getStringArray(R.array.playground_comments) }
    private val wpmTick = object : Runnable {
        override fun run() = showWpm()
    }

    /**
     * The speed starts only once a real word is being typed, from a letter key or a swipe (owner): a touch, Space, Backspace or a
     * modifier never starts it. Once it runs, anything that types keeps it going; a touch types nothing, so it never counts.
     */
    private fun countWpm(event: KeyboardEvent) {
        val now = SystemClock.uptimeMillis()
        when (event) {
            // A key with fn or Ctrl, or one that the word menu or a panel takes, types nothing of yours: fn and V, fn and C, I in
            // the menu (bug hunt 2.1, #21). It neither starts the speed nor keeps it going, and what it brings in doesn't count.
            is KeyboardEvent.Pushed -> when {
                ctrlOn || panelOpen || GuideHooks.menuOpen?.invoke() == true -> {
                    typedAt = -1L
                    return
                }
                WpmMeter.startsWord(event.code) -> wpm.input(now, field.length()).also { typedAt = now }
                // Shift, Alt, Sym, fn and Ctrl type nothing, so they don't count at all.
                WpmMeter.counts(event.code) -> wpm.keep(now, field.length()).also { typedAt = now }
                else -> return
            }
            is KeyboardEvent.Recognised -> wpm.input(now, field.length()).also { typedAt = now }
            is KeyboardEvent.DeletedWord, is KeyboardEvent.Chosen -> wpm.keep(now, field.length()).also { typedAt = now }
            // Text that grows with no letter, swipe or bar word just before it, as a paste, isn't typing.
            is KeyboardEvent.FieldChanged -> if (event.text.length > wpmLength && (typedAt < 0 || now - typedAt > TYPED_WINDOW_MILLIS))
                wpm.skip(event.text.length) else wpm.text(event.text.length)
            else -> return
        }
        if (event is KeyboardEvent.FieldChanged) wpmLength = event.text.length
        if (wpm.active(now) && !showingWpm) showWpm()
    }

    private fun showWpm() {
        main.removeCallbacks(wpmTick)
        val now = SystemClock.uptimeMillis()
        val speed = wpm.wpm(now)
        val target = (speed ?: 0).toFloat()
        shownWpm = when {
            !GuideMotion.enabled -> target
            target > shownWpm -> shownWpm + (target - shownWpm) * WPM_RISE
            // Down, it counts at a steady pace at least, so that it reaches nothing in a few seconds, not in a long tail.
            else -> max(target, shownWpm - max((shownWpm - target) * WPM_FALL, WPM_FALL_LEAST))
        }
        val shown = Math.round(shownWpm)
        val heat = WpmMeter.heat(shown)
        val wasShowing = showingWpm
        showingWpm = speed != null || shown > 0
        shownNumber = shown
        if (showingWpm != wasShowing || showingWpm) paintWpm()
        showComment(WpmComments.step(shown))
        val warmth = GuideMotion.blend(GuideColours.BLACK, Accent.colour, heat * WPM_MOST_ORANGE)
        backdrop.show(warmth)
        keys.shade = warmth
        warmTo(warmth)
        val show = WpmEffects.at(shown)
        showing = show
        moments.reach(show)?.let(::playMoment)
        wpmView.post { effects.update(show, commentStep, numberBounds("$shown")) }
        // It stops ticking once the burst is over and the number is back to nothing.
        if (speed != null || shown > 0) main.postDelayed(wpmTick, WPM_TICK_MILLIS)
        else {
            // The number is back to nothing, so the playground's own line returns, however long the last comment has shown.
            showComment(-1, force = true)
            // Five quiet seconds, and the number is back to nothing: the playground has calmed down, so every moment can play again.
            moments.calm()
            shownWpm = 0f
            backdrop.show(GuideColours.BLACK)
            keys.shade = null
            warmTo(GuideColours.BLACK)
        }
    }

    /**
     * The comment for [step], in the place of the playground's line, from its step until the next one. Going up, it slides in and
     * the number gives a small pulse; counting down, it steps back quietly, and below the first step the playground's line returns.
     */
    private fun showComment(step: Int, force: Boolean = false) {
        if (step == commentStep) return
        // Each comment stays long enough to read, whichever way the speed goes next.
        val now = SystemClock.uptimeMillis()
        if (!force && commentStep >= 0 && now - commentAt < WpmMeter.COMMENT_MIN_MILLIS) return
        commentAt = now
        val rose = step > commentStep
        commentStep = step
        val line = comments.getOrNull(step) ?: PLAYGROUND_BODY
        if (rose && GuideMotion.enabled) {
            swapIn(body, line, 0)
            wpmView.animate().cancel()
            wpmView.scaleX = WPM_PULSE
            wpmView.scaleY = WPM_PULSE
            wpmView.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(WPM_PULSE_MILLIS).setInterpolator(EASE_OUT).start()
        } else body.text = line
    }

    /** The number the counter shows now. */
    private var shownNumber = 0

    /** The counter: the number, then "WPM", in the Label style, in the header's middle; nothing until a real word is typed. */
    private fun paintWpm() {
        if (!::wpmView.isInitialized) return
        if (!playground || !showingWpm) {
            wpmView.visibility = View.INVISIBLE
            return
        }
        val onInk = tone == GuideTone.Ink
        wpmView.visibility = View.VISIBLE
        wpmView.text = SpannableStringBuilder("$shownNumber").apply {
            setSpan(ForegroundColorSpan(if (onInk) GuideColours.CREAM else GuideColours.INK), 0, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            val start = length
            append(" ").append(WPM_UNIT)
            setSpan(ForegroundColorSpan(if (onInk) quietColour() else GuideColours.INK), start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /**
     * Every text stays readable as the playground warms (owner: "when fully orange on playground words are not readable"): once
     * cream on [background] drops below 4.5:1, every text turns ink, and back to cream once cream reads again, with a little
     * room either way so it never flickers at the edge. See [WpmMeter.inkOn].
     */
    private fun warmTo(background: Int) {
        val quietBefore = quietColour()
        warmth = background
        val ink = WpmMeter.inkOn(background, inkNow = tone == GuideTone.Orange)
        val wanted = if (ink) GuideTone.Orange else GuideTone.Ink
        if (wanted != tone) applyTone(wanted)
        else if (tone == GuideTone.Ink && quietColour() != quietBefore) {
            // Still cream: only the secondary text moves, towards cream, to stay readable.
            body.setTextColor(quietColour())
            paintWpm()
            showScript()
        }
    }

    /** Where the number is, in the show's own pixels, and the point that it pulses and wobbles around. */
    private fun numberBounds(number: String): RectF? {
        val layout = wpmView.layout ?: return null
        if (wpmView.visibility != View.VISIBLE) return null
        val at = IntArray(2)
        val origin = IntArray(2)
        wpmView.getLocationInWindow(at)
        effects.getLocationInWindow(origin)
        val inside = wpmView.totalPaddingLeft + layout.getLineLeft(0)
        val baseline = wpmView.totalPaddingTop + layout.getLineBaseline(0).toFloat()
        val wide = wpmView.paint.measureText(number)
        wpmView.pivotX = wpmView.width / 2f
        wpmView.pivotY = baseline
        val left = at[0] - origin[0] + inside
        val top = at[1] - origin[1] + baseline
        return RectF(left, top + wpmView.paint.ascent() * .8f, left + wide, top + wpmView.paint.descent() * .2f)
    }

    /**
     * One of the show's big moments: its haptic, through its switch and the gate. The shake's is a short run of ticks as it starts,
     * never a continuous rumble.
     */
    private fun playMoment(moment: PlaygroundMoment) {
        val haptic = Haptic.of(moment.haptic) ?: return
        if (moment != PlaygroundMoment.Shake) {
            haptics.play(haptic)
            return
        }
        rumbleLeft = PlaygroundMoments.RUMBLE_TICKS
        main.removeCallbacks(rumbleTick)
        rumbleTick.run()
    }

    private var rumbleLeft = 0
    private val rumbleTick = object : Runnable {
        override fun run() {
            if (rumbleLeft <= 0) return
            rumbleLeft--
            haptics.play(Haptic.PlaygroundShake)
            if (rumbleLeft > 0) main.postDelayed(this, PlaygroundMoments.RUMBLE_GAP_MILLIS)
        }
    }

    /** The playground went away: the speed starts over, and the show stops at once, with everything back in place. */
    private fun calmWpm() {
        moments.calm()
        showing = WpmEffects.NONE
        main.removeCallbacks(rumbleTick)
        shownWpm = 0f
        showingWpm = false
        paintWpm()
        backdrop.show(GuideColours.BLACK)
        keys.shade = null
        warmth = GuideColours.BLACK
        if (tone != GuideTone.Ink) applyTone(GuideTone.Ink)
        if (commentStep >= 0) body.text = PLAYGROUND_BODY
        commentStep = -1
        effects.update(WpmEffects.NONE, -1, null)
        wpmView.rotation = 0f
        column.translationX = 0f
        column.translationY = 0f
    }

    private fun handle(event: KeyboardEvent) {
        if (playground) countWpm(event)
        // The keyboard reports its modifiers whenever it redraws them, as when a slide opens a panel. That is not you acting.
        if (::phantom.isInitialized && event !is KeyboardEvent.ModifierState) {
            acted()
            // The field changing is the keyboard settling it, or follows an input of its own: only real input puts help off.
            if (event !is KeyboardEvent.FieldChanged) waitForHelp()
        }
        when (event) {
            is KeyboardEvent.Pushed -> keyName(event.code)?.let {
                if (event.code == KeyEvent.KEYCODE_SPACE) spacePushedAt = SystemClock.uptimeMillis()
                lastKey = it
                // The right Shift is the second ⇧ of the drawing; every other key has one.
                keys.press(it, if (event.code == KeyEvent.KEYCODE_SHIFT_RIGHT) 1 else 0)
                heldKeys += event.code
            }
            is KeyboardEvent.Released -> heldKeys -= event.code
            is KeyboardEvent.Resting -> if (event.key.isNotEmpty()) {
                keys.light(event.key)
                keys.touched()
            }
            is KeyboardEvent.HeldSymbol -> lastKey?.let { keys.flip(it, event.symbol) }
            is KeyboardEvent.ModifierState -> {
                panelOpen = event.panel != Modifiers.Panel.Closed
                ctrlOn = event.ctrlOverlay
                // The drawing of the keys never covers the real keyboard or its panels (owner, v5.2): it hides while a panel
                // (Sym, emoji or clipboard) is open, and comes back as it closes. The panel shows the same keys itself.
                keys.visibility = keysVisibility(keys.layoutParams.height)
                // The panel's room is the keyboard's only while it's open: closed, the slide gets it back (owner, v5: slide 12).
                root.requestApplyInsets()
                altOn = event.alt != Modifiers.Level.Off
                modifiersOff = !panelOpen && event.alt == Modifiers.Level.Off
                if (modifiersOff) modifiersWentOff()
            }
            // The drawing of the keys doesn't copy the panel: the real panel is on the screen. See ModifierState above.
            is KeyboardEvent.PanelFace -> Unit
            // Show the slide cue only when the lesson's own mode has started.
            is KeyboardEvent.CursorStarted -> tapMeter?.let {
                if (event.words == (it.taps >= 3)) {
                    it.hold(SystemClock.uptimeMillis())
                    keys.taps(it, flow.tapSlideLeft)
                }
            }
            is KeyboardEvent.Recognised -> if (!playground && event.words.isNotEmpty()) coachSwipe()
            // On the slide about the bar, every swipe comes out wrong, so that there is always something to fix with one tap.
            else -> Unit
        }
        if (!playground && ready && !changing && !settingUp) watch(event)
        // Mass deletion, passed: the count goes on with every word, under the success line, until the finger lifts. Before the
        // check, so the word that passes it isn't counted twice.
        if (event is KeyboardEvent.DeletedWord && passed && !playground && flow.step.id == "hold" && !regretsFrozen && regrets > 0) {
            regrets++
            settledPraise = regretsLine(regrets)
            body.text = settledPraise
        }
        if (!busy && ready) judge(event)
    }

    /** The finger lifted on mass deletion, passed: the count stops on its last number. */
    private fun freezeRegrets() {
        if (!passed || playground || flow.step.id != "hold" || regretsFrozen || regrets < REGRETS_TO_PASS) return
        regretsFrozen = true
        settledPraise = regretsFinal(regrets)
        body.text = settledPraise
    }

    /** Seconds since the clown hunt began. */
    private fun huntSeconds() = ((SystemClock.uptimeMillis() - huntStart) / 1000L).toInt()

    /** The clown hunt begins once the emoji are open: the bar drains, silent, and the time is kept. It never fails. */
    private fun startHunt() {
        if (huntStart >= 0 || passed || playground || flow.step.hunt == null || flow.stage != 1) return
        huntStart = SystemClock.uptimeMillis()
        huntSaid = 0
        huntBar.animate().cancel()
        huntBar.scaleX = 1f
        huntBar.visibility = View.VISIBLE
        huntBar.animate().scaleX(0f).setDuration(HUNT_DRAIN_SECONDS * 1000L).setInterpolator(android.view.animation.LinearInterpolator()).start()
        main.postDelayed(huntTick, 1000L)
    }

    private fun stopHunt() {
        huntStart = -1L
        main.removeCallbacks(huntTick)
        if (!::huntBar.isInitialized) return
        huntBar.animate().cancel()
        huntBar.visibility = View.GONE
    }

    /** A line the slide shows in place of its instruction while it's tried, such as a count. See [GuideStep.live]. */
    private fun showLive() {
        if (passed || playground) return
        val live = flow.liveLine()
        // A line that's gone, such as the page's with the panel closed, gives the slide's own instruction back.
        if (live == null && liveShown != null && body.text.toString().startsWith(liveShown!!)) body.text = flow.instruction
        liveShown = live
        showPanelHint()
        val line = live ?: return
        // A hunt that's counting keeps its seconds on the line.
        val counting = huntStart >= 0 && flow.stage == 1 && huntSeconds() >= HUNT_DRAIN_SECONDS
        val shown = if (counting) huntLine(line, huntSeconds()) else line
        if (body.text.toString() != shown) body.text = shown
    }

    /** The live line on the screen now, to take back when it goes. */
    private var liveShown: String? = null
    /** The panel's line under the instruction now: how to leave it. See [GuideFlow.panelHint]. */
    private var panelHintShown: String? = null

    /** The line under the instruction while the slide's panel is open (owner, M1), kept as other hints come and go. */
    private fun showPanelHint() {
        val line = flow.panelHint()?.takeIf { !passed && keyOff(flow.step) == null }
        if (line == null) {
            if (panelHintShown != null && hint.text.toString() == panelHintShown) hideHint()
            panelHintShown = null
            return
        }
        if (line == panelHintShown && hint.visibility == View.VISIBLE && hint.text.toString() == line) return
        keepHint = true
        showHint(line)
        keepHint = false
        panelHintShown = line
    }

    /**
     * What the screen itself watches for, beyond a slide's check: a fix undone after the typing slide passed, fn and V that changed
     * nothing, and the word menu slide's selection moving off TitanKeys.
     */
    private fun watch(event: KeyboardEvent) {
        val step = flow.step
        // Something the slide doesn't teach yet did nothing at all: the chip says so once a slide, or for the bar on the first slide.
        if (event is KeyboardEvent.Blocked) {
            // Nothing is blocked silently: each try says so, and the phone says no. A chip that shows already isn't said twice.
            haptics.play(Haptic.GuideBlocked)
            val now = SystemClock.uptimeMillis()
            val taps = (step.cue as? GuideCue.Taps)?.count
            // On the Space-tap slides a lone tap types a space too: it says one tap, not a press (#90).
            val lone = taps != null && event.lesson == GuideLesson.Space.name && now - spacePushedAt > PRESS_OR_TAP_MILLIS &&
                tapLiftedAt >= 0 && now - tapLiftedAt < PRESS_OR_TAP_MILLIS
            showChip(if (lone) tapMissLine(GuideMiss.Single, taps!!) else blockedChip(step, event.lesson, flow.lessons), force = true)
            val miss = when {
                lone -> GuideMiss.Single
                taps != null && event.lesson == GuideLesson.Space.name -> GuideMiss.Press
                taps != null && event.lesson == GuideLesson.Typing.name -> GuideMiss.Typing
                taps != null && event.lesson == GuideLesson.Swipe.name -> GuideMiss.Swipe
                else -> GuideMiss.Blocked
            }
            logMark(GuideLog.MISS, GuideLog.missLabel(step.id, miss, event.lesson.lowercase()))
        }
        // A copy on the paste slide put something else on the clipboard: the slide's clip goes back on it, so fn and V still
        // pastes the slide's words. The slide's own chip says it was a copy.
        val clip = step.clip
        if (event is KeyboardEvent.Copied && clip != null && !passed && event.text != clip) main.post {
            if (passed || flow.step !== step) return@post
            putGuideClip(clip)
            main.postDelayed({ GuideHooks.dismissClip() }, CLIP_HIDE_MILLIS)
        }
        // A rude clip pasted on the clipboard slide is taken back out at once, and the slide says so: only the nice one counts.
        if (event is KeyboardEvent.FieldChanged && step.id == "clipboard" && !passed && flow.stage == 2 &&
            event.text.trimEnd() != step.seed && PRANK_PASTE !in event.text && event.text.length > step.seed.length + 2) {
            seeding = true
            field.setText(step.seed + " ")
            field.setSelection(field.length())
            seeding = false
            flow.seed(field.text.toString(), field.selectionStart)
            haptics.play(Haptic.GuideBlocked)
            showChip(RUDE_CLIP, force = true)
        }
        // The held delete only ever takes the regrets (owner, v5.3: it went on 1.1 s past the lift and ate the line's first word).
        // Once they're gone, deleting is locked for the slide, and a word of the line that goes anyway comes straight back.
        // The menu slide's selection holds, through every stage and after the pass: any other selection or cursor goes back to
        // TitanKeys selected, and the slide says to tap it on the bar instead (owner, 2026-11-13).
        if (event is KeyboardEvent.FieldChanged && step.selected != null && !menuSelected(event.text, event.start, event.end)) {
            main.post {
                if (flow.step !== step) return@post
                val keep = menuTarget(field.text.toString()) ?: return@post
                if (field.selectionStart != keep.first || field.selectionEnd != keep.last + 1) field.setSelection(keep.first, keep.last + 1)
            }
        }
        if (event is KeyboardEvent.FieldChanged && step.id == "hold") {
            if (holdTarget(event.text, event.start) == null) GuideHooks.lessons = emptySet()
            if (!event.text.startsWith(HOLD_LEAD)) {
                val tail = event.text.substring(event.start.coerceIn(0, event.text.length)).trimStart()
                val mended = HOLD_LEAD + tail.removePrefix(HOLD_LEAD)
                main.post {
                    if (flow.step !== step || field.text.toString() == mended) return@post
                    seeding = true
                    field.setText(mended)
                    field.setSelection(HOLD_LEAD.length.coerceAtMost(field.length()))
                    seeding = false
                    flow.seed(field.text.toString(), field.selectionStart)
                }
            }
        }
        // A wrong symbol in a symbol slide's gap is taken back out at once, so the right one passes on its own (owner, v5.2). The
        // slide's check says so with its chip.
        val symbol = step.symbol
        if (event is KeyboardEvent.FieldChanged && symbol != null && !passed && step.line.isNotEmpty() &&
            onlyWrongInGap(event.text, step.line, symbol)) {
            main.post {
                if (passed || flow.step !== step || !onlyWrongInGap(field.text.toString(), step.line, symbol)) return@post
                seeding = true
                field.setText(gapSeed(step.line, symbol))
                field.setSelection(gapCursor(step.line, symbol).coerceAtMost(field.length()))
                seeding = false
                flow.seed(field.text.toString(), field.selectionStart)
                haptics.play(Haptic.GuideBlocked)
            }
        }
    }

    /** The slide is not done after all, as the user undid it: it goes back to ink, and says why. */
    private fun unpass(heading: String, text: String) {
        passed = false
        showBigNext(false)
        busy = false
        main.removeCallbacks(settleReaction)
        paintNext()
        backdrop.wipeTo(GuideColours.BLACK)
        main.postDelayed({ if (!passed) applyTone(GuideTone.Ink) }, WIPE_MILLIS)
        title.animate().cancel()
        title.scaleX = 1f
        title.scaleY = 1f
        showScenario(heading, text)
        acted()
    }

    /** The slide has a text to type along to: in its box, or as the ghost in the field. */
    private fun hasText() = !settingUp && started && flow.step.chapter == GuideChapter.Typing && flow.step.text.isNotEmpty() && guideLooks == true

    /** The letters of the word that the text box has next, or nothing on a slide without one. */
    private fun expectedWord() = if (!hasText() || playground) ""
        else GuideScript.letters(passage.wordAt(passage.track(typedSince(field.text.toString())).next))

    private fun judge(event: KeyboardEvent) {
        val verdict = flow.event(event, expectedWord())
        // Each miss the slide has words for goes in the raw log, with its kind (#90).
        if (verdict is GuideVerdict.Hint && !verdict.passes)
            logMark(GuideLog.MISS, GuideLog.missLabel(flow.step.id, verdict.miss ?: GuideMiss.Other))
        // The slide made the next one unneeded: the bar at the top counts one slide fewer.
        if (verdict != GuideVerdict.Wait) paintSegments(flow.stepIndex)
        when (verdict) {
            GuideVerdict.Done, GuideVerdict.Finished -> done()
            is GuideVerdict.Stage -> showStage()
            // A scenario about Alt or the panel waits a moment, to be sure that they are really still on: the keyboard reports its
            // modifiers on every redraw, and a passing state must not leave words about something that is no longer true.
            is GuideVerdict.Hint -> when {
                // A chip that comes with passing: the slide's own success line, and the chip.
                verdict.passes && verdict.title == null -> {
                    done()
                    showChip(verdict.text, force = true)
                }
                verdict.passes -> done(verdict.title, verdict.text)
                event is KeyboardEvent.ModifierState && verdict.stage == null -> {
                    main.removeCallbacks(modifierHint)
                    pendingModifierHint = verdict
                    main.postDelayed(modifierHint, MODIFIER_HINT_MILLIS)
                }
                else -> scenario(verdict)
            }
            GuideVerdict.Wait -> Unit
        }
        showLive()
        // A miss on the swipe slide: the right word, on the bar, wiggles to show where to tap.
        if (verdict is GuideVerdict.Hint && flow.step.id == "swipe" && event is KeyboardEvent.Recognised) pointAtRightWord()
    }

    /** Shows what a scenario says: in the slide's place with a title, or as a hint without one. A stage it moves to shows too. */
    private fun scenario(verdict: GuideVerdict.Hint) {
        if (verdict.stage != null) {
            body.text = flow.instruction
            GuideHooks.lessons = flow.lessons
            startHunt()
            showScript()
            if (flow.step.nearMiss && flow.stage == 1) pointAtRightWord() else GuideHooks.stripPointWord(null)
        }
        hinted(verdict.title ?: verdict.text)
    }

    /**
     * The right word dances on the bar, wherever the keyboard put it: by the word itself, once the bar has it. It's the right word
     * that moves, never a wrong one.
     */
    private fun pointAtRightWord() {
        main.postDelayed({ if (!changing) GuideHooks.stripPointWord(GuideHooks.rightWord) }, POINT_AFTER_MILLIS)
    }


    /** A scenario about Alt or the panel, waiting to be sure, and the one that shows, which goes as soon as it is no longer true. */
    private var pendingModifierHint: GuideVerdict.Hint? = null
    private var shownModifierHint: GuideVerdict.Hint? = null
    private var modifiersOff = true
    private val modifierHint = Runnable {
        val shown = pendingModifierHint ?: return@Runnable
        pendingModifierHint = null
        if (modifiersOff || busy) return@Runnable
        scenario(shown)
        shownModifierHint = shown
    }

    /** Alt and the panel are off now: a scenario about them, waiting or shown, is no longer true. */
    private fun modifiersWentOff() {
        main.removeCallbacks(modifierHint)
        pendingModifierHint = null
        val shown = shownModifierHint ?: return
        shownModifierHint = null
        if (::chip.isInitialized && chip.text.toString() == (shown.title ?: shown.text)) hideChip()
    }

    /**
     * The slide is done: on the symbols chapter the guide first types the rest of the symbol's sentence, letter by letter, and the
     * slide is done once it's in. [reaction] and [praise] replace the slide's own lines, for a scenario that counts.
     */
    private fun done(reaction: String? = null, praise: String? = null) = stepDone(reaction, praise)

    /** The slide moved on, or back, to another instruction: only that one shows, and the ghost follows it. */
    private fun showStage() {
        // The taps that started the mode are still held as the slide moves on: their boxes stay lit and the thumb slides.
        val meter = tapMeter
        if (meter?.stageChanged() == true) keys.taps(meter, flow.tapSlideLeft) else keys.taps(null)
        startHunt()
        hideHint()
        hideChip(now = true)
        scenarioShown = false
        idleShown = false
        // The instruction changes only here, when the slide moves to its next step.
        swapIn(body, flow.instruction, 0)
        startHunt()
        showScript()
        // The word came out wrong on purpose: the right word, wherever it is on the bar, dances to show where to tap.
        if (flow.step.nearMiss && flow.stage == 1) pointAtRightWord() else GuideHooks.stripPointWord(null)
        // A stage can lock more than its slide does, as the bar slide's tap does.
        GuideHooks.lessons = flow.lessons
        main.removeCallbacks(showHelp)
        if (flow.step.help != null) main.postDelayed(showHelp, if (flow.step.helpTitle != null) HELP_TITLE_AFTER_MILLIS else HELP_AFTER_MILLIS)
    }

    /**
     * The real gesture happened. The screen sweeps to orange, the phone gives a pulse, and a line lands. The step stays, so you can
     * try it more: the keys still answer, and only the checks stop. Next is filled now.
     */
    private fun stepDone(reaction: String? = null, praise: String? = null) {
        GuideHooks.stripPoint(null)
        GuideHooks.stripPointWord(null)
        hideChip(now = true)
        busy = true
        passed = true
        scenarioShown = false
        idleShown = false
        main.removeCallbacks(startDemo)
        main.removeCallbacks(idleOnce)
        main.removeCallbacks(idleTwice)
        endDemo()
        main.removeCallbacks(showHelp)
        hideHint()
        hint.setOnClickListener(null)
        // The patch where the slide's touches counted stays (owner, 2026-11-16: "Keep the touch zone after its finished").
        keys.zoneCue = flow.step.cue
        // The pass beat, all at once: the title becomes the success line with a pop and a check that draws in, the chapter steps
        // forward with a glow, Skip turns into a filled Next with one pulse, and the phone celebrates. Nothing else moves.
        haptics.celebrate()
        overlay.wash(Accent.colour)
        morphNext()
        showBigNext(true)
        val step = flow.step
        markPassed(step)
        showSuccess(reaction ?: step.done)
        // A find before the hunt's clock started, straight from the first step, counts as quick: it always gets its line.
        val hunted = if (step.hunt == null) -1 else if (huntStart >= 0) huntSeconds() else 0
        stopHunt()
        // A hunt's roast goes by how long it took (owner, v5.2): a quick find gets a chip, a slow one its line under the success,
        // where it has room.
        val hunt = step.hunt
        val quick = hunt != null && hunted >= 0 && huntFast(hunted)
        val said = praise ?: when {
            hunt != null && hunted >= 0 && !quick -> hunt.slow(hunted)
            step.id == "symgroups" -> groupsPraise(flow.counted)
            // The count carries on under the success line, until the finger lifts.
            step.id == "hold" -> {
                regrets = flow.tally
                regretsLine(regrets)
            }
            else -> step.praise
        }
        if (said.isNotEmpty()) body.text = said
        if (quick) showChip(hunt!!.fast, force = true)
        // A symbol slide passed with a wrong one still in its gap reads as its line, clean (owner, v5.2).
        val symbol = step.symbol
        if (symbol != null && step.line.isNotEmpty() && field.text.toString().trim() != step.line &&
            symbolInGap(field.text.toString(), step.line, symbol)) {
            seeding = true
            field.setText(step.line + " ")
            field.setSelection(field.length())
            seeding = false
        }
        paintSegments(flow.stepIndex, advancing = true)
        settledPraise = said
        step.rain?.let { effects.burst(it, RAIN_PIECES) }
        // Done in a way that does the next slide too: it opens, done.
        if (flow.jumps) main.postDelayed({
            if (!passed || changing || flow.step !== step) return@postDelayed
            arriveDone = true
            moveOn()
        }, JUMP_MILLIS)
        if (flow.step.text.isNotEmpty()) continuePassage(flow.step.after)
        // What the paste lesson put on the clipboard has done its job: the bar stops offering it.
        if (flow.step.clip != null) GuideHooks.dismissClip()
        showScript()
        main.removeCallbacks(settleReaction)
    }

    /**
     * The success line, in the title's place until Next: the old title fades, the new one comes in a little big and settles, and
     * then its orange check draws itself in.
     */
    private fun showSuccess(text: String) {
        val check = CheckSpan(Accent.colour).apply { progress = if (GuideMotion.enabled) 0f else 1f }
        val line = SpannableStringBuilder(text).apply {
            append(" ")
            val start = length
            append("✓")
            setSpan(check, start, length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        title.animate().cancel()
        title.translationX = 0f
        if (!GuideMotion.enabled) {
            title.text = line
            title.alpha = 1f
            title.scaleX = 1f
            title.scaleY = 1f
            return
        }
        title.animate().alpha(0f).setStartDelay(0).setDuration(SUCCESS_OUT_MILLIS).withEndAction {
            title.text = line
            title.pivotX = 0f
            title.pivotY = title.height / 2f
            // The pass beat's own pop, at its own timing (owner: keep the current timings).
            title.scaleX = SUCCESS_POP
            title.scaleY = SUCCESS_POP
            title.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(SUCCESS_IN_MILLIS)
                .setInterpolator(android.view.animation.DecelerateInterpolator()).withEndAction {
                    ValueAnimator.ofFloat(0f, 1f).apply {
                        duration = CHECK_MILLIS
                        addUpdateListener {
                            check.progress = it.animatedFraction
                            title.invalidate()
                        }
                        start()
                    }
                }.start()
        }.start()
    }

    /** The calm done state: Skip, in its place under the field, becomes the orange Next. It shows now if it hadn't yet. */
    private fun showBigNext(show: Boolean) {
        nextPulse?.cancel()
        nextPulse = null
        nextBig.visibility = View.GONE
        if (!show || !showsNextWhenPassed(flow.step)) return
        main.removeCallbacks(revealSkip)
        offer.visibility = View.GONE
        if (next.visibility != View.VISIBLE) appear(next, WASH_SETTLE_MILLIS)
        // Whatever happens to its animation, a passed slide ends with Next in full view.
        main.postDelayed(nextInView, WASH_SETTLE_MILLIS + MOVE_MILLIS + NEXT_CHECK_MILLIS)
    }

    private val nextInView = Runnable {
        if (!passed || changing || !showsNextWhenPassed(flow.step) || flow.step.pause) return@Runnable
        next.visibility = View.VISIBLE
        if (next.alpha < 1f || next.translationY != 0f) {
            next.animate().cancel()
            next.alpha = 1f
            next.translationY = 0f
        }
    }

    /** Skip turns into the filled Next: the pill fills in, the word turns ink, and the pill gives one pulse. */
    private fun morphNext() {
        if (!GuideMotion.enabled || tone != GuideTone.Ink) {
            paintNext()
            return
        }
        next.text = NEXT_LABEL
        next.setPadding(dp(NEXT_PAD_SIDE), 0, dp(NEXT_PAD_SIDE), 0)
        val pill = GradientDrawable().apply { cornerRadius = Radii.px(resources, OFFER_RADIUS) }
        next.background = pill
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = MORPH_MILLIS
            addUpdateListener {
                val t = it.animatedFraction
                pill.setColor(GuideMotion.faded(Accent.colour, t))
                next.setTextColor(GuideMotion.blend(GuideColours.MUTED, GuideColours.INK, t))
            }
            addListener(object : android.animation.AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: android.animation.Animator) {
                    paintNext()
                    // The pulse runs on its own animator. Cancelling the view's own animation here stopped Next's fade-in, which
                    // waits [WASH_SETTLE_MILLIS] on a slide passed before Skip showed, so a quick pass left Next unseen (owner,
                    // 2026-11-13: "some next are missing after completion").
                    ValueAnimator.ofFloat(0f, 1f, 0f).apply {
                        duration = PULSE_MILLIS
                        addUpdateListener {
                            val scale = 1f + (NEXT_PULSE - 1f) * (it.animatedValue as Float)
                            next.scaleX = scale
                            next.scaleY = scale
                        }
                        start()
                    }
                }
            })
            start()
        }
    }

    private fun nextPressed() {
        if (changing || !ready) return
        // At the end, the small pill at the top is the boring guide; the big button below goes to type.
        if (flow.finished) {
            preferences.edit().remove(RESUME).apply()
            openFromEnd(END_BORING_GUIDE)
            return
        }
        if (!passed) {
            // Sharing's daily totals (#96): a slide skipped before it was done, a hunt among them.
            com.titankeys.connected.Counts.guideSkipped(this, flow.step.id)
            // Skipping: the roast shows for a moment as the slide changes.
            changing = true
            busy = true
            autoTyping = false
            main.removeCallbacks(startDemo)
            main.removeCallbacks(idleOnce)
            main.removeCallbacks(idleTwice)
            endDemo()
            hideHint()
            hideChip(now = true)
            showChip(SKIP_ROAST, force = true)
            main.postDelayed({
                changing = false
                moveOn()
            }, SKIP_MILLIS)
            return
        }
        moveOn()
    }

    private fun backPressed() {
        if (changing || !ready || !flow.canGoBack) return
        arrivalTitle = if (flow.step.chapter == GuideChapter.End) BACK_FROM_END else GOING_BACK
        arrivalBody = null
        moveOn(forward = false)
    }

    /**
     * The line that lands takes the title's place for a moment, with a small pop from its bottom left corner. It is in the title's
     * own box, so it fits there at any font size and covers nothing.
     */
    private fun showReaction(text: String) {
        title.animate().cancel()
        title.text = text
        title.translationX = 0f
        title.pivotX = 0f
        title.pivotY = title.height.toFloat()
        title.alpha = 0f
        title.scaleX = REACTION_FROM
        title.scaleY = REACTION_FROM
        title.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(REACTION_IN_MILLIS)
            .setInterpolator(OvershootInterpolator(REACTION_OVERSHOOT)).start()
        body.animate().alpha(REACTION_DIM).setDuration(FADE_MILLIS).start()
    }

    /** The story goes on, or back a step: to ink for a step behind the cream line, or orange for the ending. */
    private fun moveOn(forward: Boolean = true) {
        showBigNext(false)
        GuideHooks.closeMenu()
        GuideHooks.stripDemo(null)
        if (field.selectionStart != field.selectionEnd) {
            seeding = true
            field.setSelection(field.selectionEnd)
            seeding = false
        }
        if (flow.step.clip != null) {
            GuideHooks.dismissClip()
            giveClipBack()
        }
        GuideHooks.stripPoint(null)
        changing = true
        busy = true
        passed = false
        main.removeCallbacks(startDemo)
        endDemo()
        again.visibility = View.GONE
        main.removeCallbacks(showHelp)
        main.removeCallbacks(settleReaction)
        main.removeCallbacks(idleOnce)
        main.removeCallbacks(idleTwice)
        autoTyping = false
        hideHint()
        hideChip(now = true)
        val leaving = flow.step
        if (forward) flow.advance() else flow.back()
        val coming = flow.step
        val target = if (coming.chapter == GuideChapter.End) GuideTone.Orange else GuideTone.Ink
        block.animate().cancel()
        block.animate().alpha(0f).translationY(0f).setStartDelay(0).setDuration(FADE_MILLIS).start()
        val newChapter = coming.chapter != leaving.chapter
        val arrive: () -> Unit = {
            if (target != tone) backdrop.wipeTo(backgroundOf(target))
            // The stroke crosses the screen only on a change of chapter. Between slides the screen just fades.
            if (newChapter) overlay.sweep(thickness = LINE)
            main.postDelayed({
                changing = false
                applyTone(target)
                if (coming.chapter == GuideChapter.End) finale(coming) else enter(coming)
            }, WIPE_MILLIS)
        }
        // No full-screen roasts: a chapter's last slide says it in its success line.
        arrive()
    }

    /** What happens after a chapter's roast, once it's over or touched away. */
    private var afterRoast: (() -> Unit)? = null
    private val roastOver = Runnable { endRoast() }

    /**
     * A chapter's roast, over the whole screen: the words big in the middle, with the playground's show behind them, bigger each
     * chapter. A touch ends it early. Then [then] goes on to the next chapter.
     */
    private fun showRoast(text: String, chapter: GuideChapter, then: () -> Unit) {
        afterRoast = then
        val level = GuideChapter.entries.indexOf(chapter).coerceIn(0, ROAST_SPEEDS.lastIndex)
        keyboardShown(false)
        column.animate().cancel()
        column.animate().alpha(0f).setDuration(FADE_MILLIS).start()
        backdrop.wipeTo(Accent.colour)
        overlay.sweep(thickness = LINE)
        roastView.setTextColor(GuideColours.INK)
        roastView.text = text
        roastView.visibility = View.VISIBLE
        roastView.alpha = 0f
        roastView.scaleX = REACTION_FROM
        roastView.scaleY = REACTION_FROM
        roastView.animate().alpha(1f).scaleX(1f).scaleY(1f).setStartDelay(WIPE_MILLIS).setDuration(REACTION_IN_MILLIS)
            .setInterpolator(OvershootInterpolator(REACTION_OVERSHOOT)).start()
        haptics.celebrate()
        val speed = ROAST_SPEEDS[level]
        effects.update(WpmEffects.at(speed), WpmComments.step(speed), RectF(0f, root.height * .4f, root.width.toFloat(), root.height * .6f))
        repeat(level + 1) { main.postDelayed({ effects.confetti() }, it * ROAST_CONFETTI_GAP_MILLIS) }
        main.removeCallbacks(roastOver)
        main.postDelayed(roastOver, ROAST_MILLIS + level * ROAST_MORE_MILLIS)
    }

    private fun endRoast() {
        val then = afterRoast ?: return
        afterRoast = null
        main.removeCallbacks(roastOver)
        effects.update(WpmEffects.NONE, -1, null)
        roastView.animate().cancel()
        roastView.animate().alpha(0f).setStartDelay(0).setDuration(FADE_MILLIS).withEndAction { roastView.visibility = View.GONE }.start()
        column.animate().alpha(1f).setDuration(FADE_MILLIS).start()
        keyboardShown(true)
        then()
    }

    // Progress, kept across restarts: each slide passed, and once every chapter is finished, chapters to jump to.

    private fun passedIds(): Set<String> = preferences.getStringSet(PASSED, emptySet()).orEmpty()

    private fun markPassed(step: GuideStep) {
        if (step.chapter == GuideChapter.End) return
        preferences.edit().putStringSet(PASSED, passedIds() + step.id).apply()
    }

    private fun markAllFinished() = preferences.edit().putBoolean(ALL_FINISHED, true).apply()

    /** Every chapter is finished, so the bar at the top jumps to any of them. */
    private val canJump get() = preferences.getBoolean(ALL_FINISHED, false)

    private fun chapterTouched(index: Int) {
        // Forward only (owner, v5): a chapter can't be picked. Start again starts from the top.
        if (index >= 0 || !canJump || changing || !ready || playground || settingUp) return
        val chapter = flow.barChapters.getOrNull(index) ?: return
        val first = flow.idsOf(chapter).firstOrNull() ?: return
        changing = true
        busy = true
        passed = false
        main.removeCallbacks(startDemo)
        endDemo()
        hideHint()
        flow.start(first)
        enteredChapter = null
        keyboardShown(true)
        for (view in listOf(field, phantom, keys, script)) {
            view.visibility = View.VISIBLE
            view.animate().alpha(1f).setDuration(FADE_MILLIS).start()
        }
        for (view in listOf(title, body)) view.animate().alpha(0f).setDuration(FADE_MILLIS).start()
        backdrop.wipeTo(backgroundOf(GuideTone.Ink))
        overlay.sweep(thickness = LINE)
        main.postDelayed({
            changing = false
            applyTone(GuideTone.Ink)
            enter(flow.step)
        }, WIPE_MILLIS)
    }

    /**
     * Share swipes' short policy, over the guide, so that agreeing, "Not now" and Back all land back on the end screen (owner: "the
     * share swipe should go back to the end screen with a clear indication on where to click accept"). See [ShareDisclosureActivity].
     */
    @Suppress("DEPRECATION")
    private fun openShare() = startActivityForResult(ShareDisclosureActivity.intent(this), SHARE_REQUEST)

    /** Leaving before the end asks first. Coming back after that gets a line. */
    private fun confirmLeave() {
        if (playground || settingUp || flow.finished || !ready) {
            leave()
            return
        }
        showLeavePopup()
    }

    /** The leaving pop-up while it's open. */
    private var leavePopup: View? = null

    /**
     * "Leaving already?" (design v2): a card of the surface over the dimmed slide, its title in the Title style, and three choices:
     * Keep going, the orange one, then Start again and Leave, outlined. A touch outside it, or Back, keeps going.
     */
    private fun showLeavePopup() {
        // ✕ played Press as it opened this: nothing more.
        if (leavePopup != null) return
        fun quiet(text: String, press: () -> Unit) = bigButton(text, press = press).apply {
            setTextColor(GuideColours.CREAM)
            setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(1).coerceAtLeast(2), GuideColours.DIVIDER)
                cornerRadius = Radii.px(resources, OFFER_RADIUS)
            }
        }
        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                setColor(GuideColours.SURFACE)
                setStroke(dp(1).coerceAtLeast(2), GuideColours.DIVIDER)
                cornerRadius = dp(FIELD_CORNER).toFloat()
            }
            setPadding(dp(24), dp(24), dp(24), dp(24))
            isClickable = true
            addView(TextView(context).apply {
                text = LEAVE_TITLE
                typeface = HEAVY
                includeFontPadding = false
                setTextColor(GuideColours.CREAM)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, px(TITLE_TYPE))
            })
            addView(TextView(context).apply {
                text = LEAVE_BODY
                typeface = MEDIUM
                setTextColor(GuideColours.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(12) })
            addView(bigButton(LEAVE_NO) { closeLeavePopup() }.apply {
                setTextColor(GuideColours.INK)
                setTextSize(TypedValue.COMPLEX_UNIT_PX, px(BODY_TYPE))
                setPadding(dp(16), dp(12), dp(16), dp(12))
                background = rounded(Accent.colour, OFFER_RADIUS)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(24) })
            addView(quiet(LEAVE_AGAIN) {
                closeLeavePopup()
                startAgain()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
            addView(quiet(LEAVE_YES) {
                preferences.edit().putBoolean(LEFT_EARLY, true).apply()
                closeLeavePopup()
                leave()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(8) })
        }
        val scrim = FrameLayout(this).apply {
            setBackgroundColor(GuideMotion.faded(GuideColours.BLACK, LEAVE_SCRIM))
            isClickable = true
            // A touch outside the card keeps going.
            onPress(haptics) { closeLeavePopup() }
            addView(card, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER).apply {
                leftMargin = dp(BLOCK_SIDE)
                rightMargin = dp(BLOCK_SIDE)
            })
        }
        leavePopup = scrim
        // No decoration under the pop-up: it fades away, and comes back as it closes.
        decorUnderPopup = decor.slide
        decor.slide = null
        root.addView(scrim, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        // Its own pop, at its own timing, as before (owner: keep the current timings).
        scrim.alpha = 0f
        scrim.animate().alpha(1f).setDuration(FADE_MILLIS * 2).start()
        card.scaleX = LEAVE_POP
        card.scaleY = LEAVE_POP
        card.animate().scaleX(1f).scaleY(1f).setDuration(ENTER_MILLIS).setInterpolator(android.view.animation.OvershootInterpolator()).start()
    }

    private fun closeLeavePopup() {
        val popup = leavePopup ?: return
        leavePopup = null
        popup.animate().cancel()
        root.removeView(popup)
        decor.slide = decorUnderPopup
        decorUnderPopup = null
    }

    /**
     * Shows [slide]'s decoration once the slide has settled: after the content's own move ([DECOR_SETTLE_MILLIS]), so the two never
     * move at once. The decoration then fades in over 600 ms, or crossfades from the last over 400 ms ([GuideDecorView]).
     */
    private fun decorate(slide: String?, after: Long = DECOR_SETTLE_MILLIS) {
        if (playground) return
        main.removeCallbacks(decorSettled)
        decorWaiting = slide
        if (after <= 0L) decorSettled.run() else main.postDelayed(decorSettled, after)
    }

    /**
     * The high note: lines cross the screen one after the other, then "Titan" flies in from the left and "Keys" from the right.
     * They lock together into the name with a click, the keys answer, and the slogan follows.
     */
    private fun finale(end: GuideStep) {
        haptics.celebrate()
        // The grass grows as the finale plays (owner: "go touch grass now is good").
        decorate(GuideDecor.FINALE, 0)
        for (sweep in 0 until FINALE_SWEEPS) overlay.sweep(delay = sweep * FINALE_STAGGER_MILLIS, thickness = BEAT_LINE + sweep * 2f)
        enter(end)
    }

    /**
     * The last screen's one boring thing: the offer to share swipes, in plain words, until it has an answer. Then Next goes to the
     * playground.
     */
    private fun showEndChoices() {
        if (!flow.finished) return
        // The way to the boring guide is a quiet line under the buttons, and the top bar keeps only ✕ (design v2).
        offer.visibility = View.GONE
        hideHint()
        if (endButtons.visibility != View.VISIBLE) {
            endButtons.visibility = View.VISIBLE
            endButtons.alpha = 0f
            endButtons.translationY = dp(16).toFloat()
            endButtons.animate().alpha(1f).translationY(0f).setDuration(ENTER_MILLIS).start()
        }
        fillEndChoices()
    }

    /**
     * Lays the end out as one block (owner, 2026-11-13: it sat too low): the name, BUILT FOR TITAN 2 ELITE and the buttons, centred
     * in the finale's room above the grass by [GuideFinale.endBlock]. The finale draws the name there, and the buttons' bottom
     * margin puts them under it. Again whenever the buttons change size, as the share line does once it's answered.
     */
    private fun placeEnd() {
        if (!::finaleView.isInitialized || endButtons.height == 0 || root.height == 0) return
        val density = resources.displayMetrics.density
        val (top, bottom) = finaleView.box
        val name = GuideFinale.nameSize(root.width.toFloat(), finaleView.measure, density)
        val (base, buttonsTop) = GuideFinale.endBlock(top, bottom, endButtons.height.toFloat(), name, density)
        finaleView.nameBase = base
        finaleView.invalidate()
        val margin = (column.height - column.paddingBottom - buttonsTop - endButtons.height).roundToInt().coerceAtLeast(dp(BLOCK_ROOM))
        val params = endButtons.layoutParams as LinearLayout.LayoutParams
        if (params.bottomMargin != margin) {
            params.bottomMargin = margin
            endButtons.layoutParams = params
        }
    }

    /** The end's words: the share switch, and under it the explanation until it's answered, then the owner's line alone. */
    private fun fillEndChoices() {
        val asking = Contributions.unanswered(this)
        // A switch, off until the user agrees on the share policy page; never shown on before that.
        shareButton.text = if (Contributions.enabled(this)) SHARE_ON else SHARE_OFF
        shareLine.text = if (asking) SHARE_PLAIN else SHARE_ANSWERED
        shareLine.visibility = if (shareLine.text.isEmpty()) View.GONE else View.VISIBLE
        paintEndButtons()
    }

    /** The boring guide is a filled button; sharing is a switch, filled only while it's on. */
    private fun paintEndButtons() {
        val onInk = tone == GuideTone.Ink
        val strong = if (onInk) GuideColours.CREAM else GuideColours.INK
        // On the end's orange every text is ink (design v2): the filled buttons are cream there, with ink words.
        boringButton.setTextColor(GuideColours.INK)
        boringButton.background = rounded(if (onInk) Accent.colour else Accent.raised, OFFER_RADIUS)
        againLink.setTextColor(strong)
        shareLine.setTextColor(if (onInk) GuideColours.MUTED else GuideColours.INK)
        boringLink.setTextColor(if (onInk) GuideColours.MUTED else GuideColours.INK)
        againLink.background = GradientDrawable().apply {
            setColor(Color.TRANSPARENT)
            setStroke(dp(1).coerceAtLeast(2), GuideMotion.faded(strong, NEXT_WAITING))
            cornerRadius = Radii.px(resources, OFFER_RADIUS)
        }
        if (Contributions.enabled(this)) {
            shareButton.setTextColor(GuideColours.INK)
            shareButton.background = rounded(if (onInk) Accent.colour else Accent.raised, OFFER_RADIUS)
        } else {
            shareButton.setTextColor(strong)
            shareButton.background = GradientDrawable().apply {
                setColor(Color.TRANSPARENT)
                setStroke(dp(1).coerceAtLeast(2), GuideMotion.faded(strong, NEXT_WAITING))
                cornerRadius = Radii.px(resources, OFFER_RADIUS)
            }
        }
    }

    /** Flies the two halves of the name to where the title shows it, then shows the title in their place. */
    private fun landName(name: String) {
        val layout = title.layout
        val split = name.indexOf(NAME_SECOND_HALF)
        if (layout == null || split <= 0 || overlay.width == 0) {
            nameLanded()
            return
        }
        val at = IntArray(2)
        val origin = IntArray(2)
        title.getLocationInWindow(at)
        overlay.getLocationInWindow(origin)
        val baseline = title.getLineBounds(0, null).toFloat()
        val x = at[0] - origin[0] + title.compoundPaddingLeft + layout.getLineLeft(0)
        val paint = Paint(title.paint).apply { color = title.currentTextColor }
        overlay.flyIn(name.substring(0, split), name.substring(split), paint, x, at[1] - origin[1] + baseline, ::nameLanded)
    }

    private fun nameLanded() {
        haptics.celebrate()
        overlay.sweep(thickness = LINE)
        keys.celebrate()
        title.alpha = 1f
        // The name clicks into place: a small push out from its corner, then back.
        title.pivotX = 0f
        title.pivotY = title.height.toFloat()
        title.scaleX = NAME_CLICK
        title.scaleY = NAME_CLICK
        title.animate().scaleX(1f).scaleY(1f).setStartDelay(0).setDuration(NAME_CLICK_MILLIS)
            .setInterpolator(OvershootInterpolator(REACTION_OVERSHOOT)).start()
        body.animate().alpha(1f).setStartDelay(SLOGAN_DELAY_MILLIS).setDuration(ENTER_MILLIS).start()
        chapter.animate().alpha(1f).setStartDelay(SLOGAN_DELAY_MILLIS * 2).setDuration(ENTER_MILLIS).start()
    }

    private fun startAgain() {
        main.removeCallbacksAndMessages(null)
        decor.keepOutArea(null)
        finaleView.stop()
        finaleView.visibility = View.GONE
        for (view in listOf<View>(title, instruction, chapter, block)) view.visibility = View.VISIBLE
        block.alpha = 0f
        busy = true
        passed = false
        changing = true
        flow.start()
        enteredChapter = null
        endButtons.visibility = View.GONE
        preferences.edit().remove(RESUME).apply()
        again.visibility = View.GONE
        again.text = "Start again"
        for (view in listOf(title, body)) view.animate().alpha(0f).setDuration(FADE_MILLIS).start()
        // The ending hides the line above the title until its name lands, so it comes back here.
        chapter.animate().alpha(1f).setStartDelay(0).setDuration(FADE_MILLIS).start()
        backdrop.wipeTo(backgroundOf(GuideTone.Ink))
        overlay.sweep()
        main.postDelayed({
            changing = false
            applyTone(GuideTone.Ink)
            seeding = true
            field.setText("")
            seeding = false
            for (view in listOf(field, phantom, keys, script)) {
                view.visibility = View.VISIBLE
                view.animate().alpha(1f).setDuration(FADE_MILLIS).start()
            }
            keyboardShown(true)
            enter(flow.step)
        }, WIPE_MILLIS)
    }

    /**
     * Opens [page] of the app from the end screen (owner, 2026-11-13: "When going back from the boring guide triggered from the end
     * screen it should go back to the end screen. Applies to everything else for end screen."). The app's own screen can't open
     * over the guide, as Android keeps it at the bottom of the app's screens, so the guide closes as it always did. The page comes
     * with the app's /end page under it (lib/settings-tree.ts), which opens the guide again at its end, as it was left, when Back
     * uncovers it. See [opensAtEnd].
     */
    private fun openFromEnd(page: String) {
        startActivity(Connected.pageIntent(this, page))
        finish()
    }

    /**
     * The end again, with no slides before it and the finale already played: the name, BUILT FOR TITAN 2 ELITE, the grass and the
     * buttons, as they were left; the share answer is kept by itself. See [opensAtEnd].
     */
    private fun showEndAgain() {
        flow.start(GUIDE_STEPS.last().id)
        applyTone(GuideTone.Orange)
        backdrop.show(backgroundOf(GuideTone.Orange))
        for (view in listOf(chapter, close)) view.alpha = 1f
        endSettled = true
        decorate(GuideDecor.FINALE, 0)
        enter(flow.step)
    }

    /** Leaves at any time. The guide remembers where you stopped, and opens there from the guide page. */
    private fun leave() {
        // Android's setup panels can remain under this activity after Accessibility brings the guide forward. Just finishing
        // would uncover that system page. Return to our singleTask front page explicitly; it chooses the playground once
        // setup is done, or the setup start otherwise. End-screen links use openFromEnd and keep their own Back destination.
        if (!playground || settingUp) startActivity(Connected.pageIntent(this, "/"))
        // The playground's setup slide closes to the app's setup page, which waits for a touch to start again.
        if (playground && settingUp) leavePlayground(PLAYGROUND_SETUP) else finish()
    }

    private fun keyName(code: Int): String? = when (code) {
        in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z -> ('A' + (code - KeyEvent.KEYCODE_A)).toString()
        KeyEvent.KEYCODE_DEL -> Layout.BACKSPACE
        KeyEvent.KEYCODE_ENTER -> Layout.ENTER
        KeyEvent.KEYCODE_SPACE -> Layout.SPACE
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> Layout.ALT
        KeyEvent.KEYCODE_SYM -> Layout.SYM
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> "⇧"
        // On this phone fn can also arrive as Ctrl.
        KeyEvent.KEYCODE_FUNCTION, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT -> Layout.FN
        else -> null
    }

    private fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)

    companion object {
        private const val PREFERENCES = "app"
        private const val SHOWN = "guide_shown"
        private const val RESUME = "guide_resume"
        /** TitanKeys Debug only: the slide to open at, for the touch simulator's checks (android/debug/recorder/GuideStart.kt). */
        const val DEBUG_START_STEP = "com.titankeys.debug.GUIDE_STEP"
        /** The slides passed, kept across restarts; every chapter finished; and the guide left before its end. */
        private const val PASSED = "guide_passed"
        private const val ALL_FINISHED = "guide_all_finished"
        private const val LEFT_EARLY = "guide_left_early"

        // The owner's words for what happens around the slides (v3.1).
        private const val IDLE_TITLE = "Still there?"
        private const val IDLE_AGAIN_TITLE = "The keys won't press themselves. We checked."
        private const val SKIP_ROAST = "Skipping? Fine. You'll be back."
        private const val GOING_BACK = "Missed something? Go on then."
        private const val BACK_FROM_END = "Miss us already? That's a bit sad."
        private const val FEATURE_OFF_TITLE = "You turned this off. Bold."
        private const val FEATURE_OFF_BODY = "Press the button below to turn it back on, then try again."
        private const val HOLD_OFF_TITLE = "You turned this off. We'll pretend you didn't."
        private const val HOLD_OFF_BODY = "Press the button below to turn it on."
        private const val SCREEN_TOUCHED = "The screen? Really? Why'd you buy this phone?"
        /** A touch on the screen moved the cursor from where the slide needs it, and the guide put it back. */
        private const val SCREEN_PUT_BACK = "Put it back. The keys do this, not the screen."
        private const val LEAVE_TITLE = "Leaving already?"
        private const val LEAVE_BODY = "You haven't finished the guide. Leave anyway?"
        private const val LEAVE_YES = "I already know everything"
        private const val LEAVE_NO = "Keep going"
        /**
         * The leaving pop-up's dimming, and how small its card starts before it pops in. The slide all but goes behind it, so the
         * card's edge never reads as slicing the title (Master, 2026-11-13).
         */
        private const val LEAVE_SCRIM = .88f
        private const val LEAVE_POP = .92f
        private const val COME_BACK_TITLE = "Oh, look who's back. Didn't know everything after all?"
        private const val COME_BACK_BODY = "Pick up where you left off."
        private const val FIX_UNDONE_TITLE = "You wanted the typo back? Rebel."
        private const val FIX_UNDONE_BODY = "Let it fix one and leave it. Type a typo, then Space."
        private const val TOO_LATE_TITLE = "Still open? The last slide's over. Let it go."
        private const val TOO_LATE_PANEL = "Press Sym to close it."
        private const val TOO_LATE_ALT = "Press Alt to turn it off."
        /** How long the too-late line shows while the panel closes by itself. */
        private const val TOO_LATE_MILLIS = 1600L
        /** When the word menu's demo presses O: late in the hold demo, early once the menu is really open. */
        private const val MENU_O_AT = .75f
        private const val MENU_O_OPEN_AT = .3f
        /** The flick demo's word goes as the flick snaps. */
        private const val FLICK_GONE = .25f
        /** The chapter one chips that the screen itself shows. */
        /** A rude clip, pasted on the clipboard slide, taken back out. */
        private const val RUDE_CLIP = "That one's rude. Took it back. Find the nice one."
        // Design v2's type scale (docs/design-v2.md §1), in dp of the design scale, never the phone's font size. Inter: Display is
        // the slides' titles, upper case (Bold: the app carries no ExtraBold); Title the wordmark and dialogs; Body the instructions
        // and chips; Field what you type; Label the chapter and small buttons, upper case. A line too long shrinks to [SHRINK].
        // Readable on the phone's 9 cm screen, where a dp is about 0.13 mm (owner: "isn't the title too small?", "text size should
        // convey hierarchy"): the Orchestrator's scale, 2026-11-13.
        private const val DISPLAY = 36f
        private const val TITLE_TYPE = 24f
        private const val BODY_TYPE = 19f
        private const val FIELD_TYPE = 24f
        private const val LABEL_TYPE = 14f
        private const val SHRINK = .8f
        /**
         * How far a title may shrink on the phone: past [SHRINK] only as a last resort, so a title that runs over is smaller but
         * whole (#66: at 80% "Put the cursor in the underlined word." wrapped into a second line the slide doesn't have, and lost
         * its last word). The guide's checks keep every title inside 80% with room to spare, so this never shows on a slide today.
         */
        private const val TITLE_FLOOR = .5f
        private const val DISPLAY_SPACING = -.01f
        private const val LABEL_SPACING = .08f
        /** The slides: one line of title and one of instruction. Setup wraps over two and four. */
        private const val TITLE_LINES = 1
        private const val BODY_LINES = 1
        private const val SETUP_TITLE_LINES = 2
        private const val SETUP_BODY_LINES = 4
        /** The top bar, the playground's header, the side margins and the least room above and below the content block (dp). */
        private const val TOP_BAR = 48
        private const val HEADER = 56
        private const val BLOCK_SIDE = 24
        private const val BLOCK_ROOM = 24
        /** The field: its corners and its padding. */
        private const val FIELD_CORNER = 16
        private const val FIELD_PAD = 16
        /** On the pass's orange: the field's ink wash, and how strong its words still to type are; the other ink's strengths. */
        private const val FIELD_ON_ORANGE = .1f
        private const val FIELD_GHOST_ON_ORANGE = .55f
        private const val PLACE_ON_ORANGE = .6f
        private const val OUTLINE_ON_ORANGE = .5f
        private const val PASSAGE_AHEAD_ON_ORANGE = .6f
        /** ✕'s icon, in its target. */
        /** ✕'s icon: bigger, the owner's call for the end screen (v5.2), kept everywhere the guide shows ✕. */
        private const val CLOSE_ICON = 30
        /** Skip shows once a slide has had this long (design v2), or a hint. */
        private const val SKIP_AFTER_MILLIS = 10_000L
        private const val SKIP_LABEL = "Skip"
        private const val NEXT_LABEL = "Next"
        /** The slides whose keys show the letters' corner symbols (design v2): the ones about them. */
        private val CORNER_SLIDES = setOf("alt", "holdsym")
        /** The playground's text box, and the words a minute's unit. */
        private const val PLAYGROUND_FIELD_LINES = 3
        private const val WPM_UNIT = "WPM"
        /** The guide's one move (design v2): a fade and a rise of 8 dp in 220 ms, easing out. */
        private const val MOVE_MILLIS = 220L
        private const val MOVE_RISE = 8
        /** The decoration waits for the content's move, and the instruction's stagger after it, to end. */
        private const val DECOR_SETTLE_MILLIS = MOVE_MILLIS + 60L + 40L
        private val EASE_OUT = android.view.animation.DecelerateInterpolator(1.5f)
        private const val LEAVE_AGAIN = "Start again"
        private const val CHIP_MILLIS = 3000L
        private const val CHIP_MIN_MILLIS = 1200L
        private const val CHIP_SLIDE = 40
        private const val CHIP_IN_MILLIS = 220L
        private const val CHIP_OUT_MILLIS = 180L
        private const val CHECK_SIZE = .7f
        private const val SUCCESS_IN_MILLIS = 250L
        private const val SUCCESS_POP = 1.08f
        /** The pass beat: the old title's fade, the success line's pop from this size, its check, and the pill's morph and pulse. */
        private const val SUCCESS_OUT_MILLIS = 90L
        private const val CHECK_MILLIS = 220L
        private const val MORPH_MILLIS = 220L
        private const val PULSE_MILLIS = 240L
        private const val NEXT_PULSE = 1.12f
        /** The big Next's gentle breath, and the beat it waits for the wash to settle. */
        private const val NEXT_BREATH = .035f
        private const val NEXT_BREATH_MILLIS = 1100L
        private const val WASH_SETTLE_MILLIS = 250L
        /** After Next's fade-in should be over, this much more, then it's put in full view if anything stopped it. */
        private const val NEXT_CHECK_MILLIS = 120L
        /** The field's fill on ink, and how grey the ghost is, as in the approved frame. */
        private const val FIELD_FILL = .08f
        /** How strong the orange wash is behind what a slide aims at, in the field. */
        const val TARGET_WASH = .35f
        /** How soon after real typing the text it brings in lands: later growth is a paste or the like, not typing. */
        private const val TYPED_WINDOW_MILLIS = 1500L
        private const val GHOST_ALPHA = .38f
        /** How many words the ghost shows after the one you're on: more than two lines hold. */
        private const val GHOST_WORDS = 24
        /** The bar has the right word a moment after the swipe that missed. */
        private const val POINT_AFTER_MILLIS = 160L
        /** No input this long shows the idle words, and this much more shows them again. */
        private const val IDLE_MILLIS = 20_000L
        private const val IDLE_AGAIN_MILLIS = 20_000L
        /** How long the Skip roast shows as the slide changes. */
        private const val SKIP_MILLIS = 1100L
        /** A help with a title of its own shows after this long. */
        private const val HELP_TITLE_AFTER_MILLIS = 20_000L
        /** The beat before a slide done by the slide before it opens, done. */
        private const val JUMP_MILLIS = 900L
        /** Each letter that the guide types after a symbol. */
        private const val AUTO_TYPE_MILLIS = 28L
        /** The paste slide's clip stops being offered on the bar this soon, so the paste is a surprise. */
        private const val CLIP_HIDE_MILLIS = 400L
        /** The steering line, this much shorter than it was put in, counts as deleted. */
        private const val STEER_DELETE_LEEWAY = 12
        /** A chapter's roast: how long it shows, and how much longer each chapter, and the speed whose show plays behind it. */
        private const val ROAST_MILLIS = 2600L
        private const val ROAST_MORE_MILLIS = 400L
        private const val ROAST_CONFETTI_GAP_MILLIS = 350L
        private val ROAST_SPEEDS = listOf(45, 70, 90, 130, 170)
        private const val ROAST_LARGEST = 64
        private const val BORING_GUIDE_LINE = "Every feature in words. For nerds, and for people who skipped half of this. So, you."
        private const val SHARE_ON = "Sharing: on"
        private const val SHARE_OFF = "Sharing: off"
        /**
         * Once answered, the end says nothing more under the switch: "Trust me bro." moved to the share step itself, right before
         * its accept (owner, 2026-11-13: "remove trust me bro at the end guide. put it in place of before you share").
         */
        private const val SHARE_ANSWERED = ""
        private const val AGAIN_LINK = "Start the guide again"

        // Setup, in ms. These are safe to change.
        private const val SETUP_REQUEST = 7
        private const val DISCLOSURE_REQUEST = 8
        private const val SHARE_REQUEST = 9
        private const val CONTACTS_REQUEST = 10
        /** A blocked space this soon after a tap lifted, with no press of Space, was the tap: a lone tap, not a press (#90). */
        private const val PRESS_OR_TAP_MILLIS = 600L
        /** How long "Android said no" stays before setup moves on. */
        private const val CONTACTS_NO_MILLIS = 2500L
        /** How often the guide looks at the part whose page is open. Reading these settings is cheap. */
        private const val SETUP_POLL_MILLIS = 400L
        /** How long the guide keeps looking while that page is open; back in the guide, [onResume] looks once more. */
        private const val SETUP_WATCH_MILLIS = 10 * 60_000L
        /** How long the guide waits to be in front again after it closes a page, before it sends for itself. */
        private const val SETUP_RETURN_MILLIS = 350L
        /** The beat after a part is done, before the next part shows, and the wait before its page opens by itself. */
        private const val SETUP_BEAT_MILLIS = 900L
        private const val SETUP_AUTO_MILLIS = 1300L
        /** How long "All set." stays before the story starts. */
        private const val SETUP_FINISH_MILLIS = 1400L
        private const val SETUP_NO_PAGE = "This phone doesn't have that page. Find it in Settings, then come back."

        private const val FIELD_HINT = "Type here. Or swipe."
        private const val TAG = "TitanKeysGuide"
        private const val PLAYGROUND = "playground"
        private const val SUPPORT_OPEN = "support_open"
        private const val SUPPORT_OPEN_CONSUMED = "support_open_consumed"
        private const val SUPPORT_TOTALS = "support_totals"
        private const val PLAYGROUND_LABEL = "Playground"
        /** The share slide's offer (#34), while it is unanswered. It opens the full disclosure. */
        private const val SHARE_OFFER = "Share to improve TitanKeys"
        /** The end's instruction. */
        /** The one boring thing at the end, in plain words: it is about consent, so no jokes here. */
        private const val SHARE_PLAIN = "Off until you agree. Then we get examples of your swipes and daily totals of how TitanKeys " +
            "works, to make it better. Change it any time in Settings > Your words and privacy > Sharing."
        private const val END_NEXT = "Go type something"
        /** How many things the paste lesson rains down. */
        private const val RAIN_PIECES = 26
        private const val PLAYGROUND_TITLE = "TitanKeys"
        /** The playground's speed updates this often while you type, and its colour eases this much of the way each time. */
        private const val WPM_TICK_MILLIS = 120L
        /** How much of the way to the real speed the number goes each tick, up and down, and the least it counts down by. */
        private const val WPM_RISE = .35f
        private const val WPM_FALL = .12f
        private const val WPM_FALL_LEAST = 1.5f
        /** The number's pulse at each new step of the comments. */
        private const val WPM_PULSE = 1.14f
        private const val WPM_PULSE_MILLIS = 320L
        private const val WPM_LABEL_SIZE = .35f
        /** At full speed the screen is this much of the way to orange, so that the words stay easy to read. */
        private const val WPM_MOST_ORANGE = .85f
        private const val PLAYGROUND_BODY = "Type or swipe whatever you like. Follow the line below, or ignore it."
        /** The front page's title (the Orchestrator's pick; the owner may change it). It never changes as you type. */
        private const val FRONT_TITLE = "PRACTICE. YOU NEED IT."
        /** From the description to the line to type along to, on the front page, as the guide's gap before its field. */
        private const val PLAYGROUND_SCRIPT_GAP = 24

        // The look, in dp. These are safe to change. Words fit their box at any system font size, because the boxes set their size.
        // Ink's font (v5.3): GuideFonts is loaded first thing in onCreate, before anything is built.
        private val HEAVY: Typeface get() = GuideFonts.loadedHeavy
        private val MEDIUM: Typeface get() = GuideFonts.loadedMedium
        /** The same as the key columns' side, so that the drawn keys line up with the Sym panel's labels. */
        private const val GUTTER = Layout.KEY_SIDE_DP
        private const val TITLE_SMALLEST = 18
        private const val TITLE_LARGEST = 76
        private const val BODY_SMALLEST = 11
        private const val BODY_LARGEST = 20
        private const val CHAPTER_ALPHA = .55f
        private const val TITLE_SHARE = 2.2f
        private const val BODY_SHARE = 1.4f
        private const val FIELD_RADIUS = Radii.MEDIUM
        private const val HINT_RADIUS = Radii.MEDIUM
        private const val OFFER_RADIUS = Radii.LARGE
        private const val BODY_ALPHA = .86f
        private const val HINT_FILL = .14f
        /** How strong Next is while the step waits, and how strong Back's outline is. */
        private const val NEXT_WAITING = .6f
        private const val BACK_OUTLINE = .35f
        private const val LINE = 5f
        private const val SEGMENT_HEIGHT = 4
        private const val SEGMENT_OFF = .25f
        private const val SEGMENT_GLOW = 4
        /** The room between two chapters in the bar: wider than between two slides' ticks. */
        private const val CHAPTER_GAP = 6
        /** ✕, in the top right corner. */
        private const val CLOSE_SIZE = 48
        /** The least height of anything to touch. */
        private const val TOUCH = 44
        /** The chip's padding. */
        private const val CHIP_SIDE = 14
        private const val CHIP_TOP = 7
        /** Next's pill, once a slide is passed. */
        private const val NEXT_PAD_SIDE = 20
        /** Below this much height the screen is too short for the drawing of the keys. */
        private const val COMPACT_HEIGHT = 240
        /** How long the word menu is open before its key hints show: its buttons have moved in by then. */
        private const val MENU_SETTLE_MILLIS = 450L
        /** The field on the slides: exactly two lines, always (owner). */
        private const val FIELD_LINES = 2
        /** How many of the lines finished so far the steering slides put above their own. */
        /** A bottom inset this much over the keyboard's own is an open panel's, in dp. */
        private const val PANEL_EXTRA = 80

        // The motion, in ms. Android's animator duration setting also scales the parts that draw themselves.
        private const val INTRO_MILLIS = 1250L
        private const val FADE_MILLIS = 140L
        private const val ENTER_MILLIS = 340L
        private const val ENTER_STAGGER_MILLIS = 60L
        private const val REACTION_IN_MILLIS = 300L
        private const val REACTION_OVERSHOOT = 2.2f
        private const val REACTION_DIM = .3f
        /** The size that the line that lands grows from. */
        private const val REACTION_FROM = .86f
        /** How long a finished step's line stays before the step's words come back. */
        private const val REACTION_MILLIS = 1400L
        /** When the new background has reached the middle of the screen. */
        private const val WIPE_MILLIS = 300L
        private const val BEAT_LINE = 3f
        private const val FINALE_SWEEPS = 6
        private const val FINALE_STAGGER_MILLIS = 110L
        /** The ending's name is "Titan" and "Keys", which fly in from the two sides and lock together. */
        private const val NAME_SECOND_HALF = "Keys"
        /** How far the name pushes out when it locks, and how long it takes to settle. */
        private const val NAME_CLICK = 1.08f
        private const val NAME_CLICK_MILLIS = 420L
        /** The slogan comes after the name has clicked into place, and the line above it after that. */
        private const val SLOGAN_DELAY_MILLIS = 260L
        /** A slide's help shows this soon (v5: sooner, so the hint is there before anyone gives up). */
        private const val HELP_AFTER_MILLIS = 3000L
        /** Then the help comes again this often while the slide still waits for its first step. */
        private const val HELP_REPEAT_MILLIS = 6000L
        /** How soon help that had to wait for a finger, a key or the menu looks again. */
        private const val HELP_RECHECK_MILLIS = 700L
        /** The line to type along to: two lines (design v2). */
        private const val PROMPT_LINES = 2
        /** How long the bar's words wait as a slide opens, so it shows the slide's words once. */
        private const val BAR_SETTLE_MILLIS = 450L
        /** How strong a selection's cream is in the field. */
        private const val SELECTION_ALPHA = .32f
        /** The paste slide's orange selection: cream words on it read at about 6:1 over the field. */
        private const val PASTE_SELECTION_ALPHA = .5f
        /** How long Alt or the panel must stay on before the guide says so. */
        private const val MODIFIER_HINT_MILLIS = 350L
        /** How strong the words after the next one are in that line. */
        private const val SCRIPT_REST = .55f
        /** The passage: how dim the words behind you are, the box round a mistake, and how long a line takes to slide up. */
        private const val PASSAGE_DONE = .4f
        private const val PASSAGE_WRONG = 0xFFFF4D4D.toInt()
        private const val PASSAGE_WRONG_ALPHA = .55f
        private const val PASSAGE_SLIDE_MILLIS = 260L
        private const val PASSAGE_SKIPPED_ALPHA = .22f
        private const val PASSAGE_BOX = .08f
        /** What the guide says when Save or Forget is pressed, as they're only for show here. */
        private const val MENU_HINT_MILLIS = 120L
        private const val BORING_GUIDE = "/settings/guide-boring"
        private const val BORING_GUIDE_LABEL = "The boring guide"

        // Demonstrations: back to back until you act. These are safe to change.
        /** How long nobody acts before a slide shows its gesture again after you act. */
        private const val DEMO_IDLE_MILLIS = 5000L
        /** When a new slide shows its gesture: as soon as the slide's words have slid in. */
        private const val DEMO_ENTER_MILLIS = ENTER_STAGGER_MILLIS + ENTER_MILLIS
        /** The pause between one showing and the next. */
        private const val DEMO_GAP_MILLIS = 1000L
        /** How long a demonstration with no ghost finger takes. One with a ghost takes as long as the ghost. */
        private const val DEMO_MILLIS = 4200L
        private const val DEMO_FRAME_MILLIS = 33L
        /** How strong the grey words are. */
        private const val PHANTOM_ALPHA = .38f
        /** The part of the demonstration that typing a word takes, and when a swiped word lands, at the end of the ghost's path. */
        private const val TYPE_SHARE = .8f
        private const val SWIPE_LANDS = .72f
        /** When the last mark after a swiped word is in. */
        private const val MARKS_DONE = .94f
        /** When the strip puts the right word in place of the slip. */
        private const val FIX_LANDS = .62f
        /** The part that the ghost's taps take, before the cursor moves or the selection shows. */
        private const val TAPS_SHARE = .45f
        private const val CARET_ALPHA = .7f
        private const val SELECT_ALPHA = .4f
        /** When a held letter turns into its symbol. */
        private const val HOLD_TURNS = .55f
        /** The part that pushing the keys takes, before the text from the panel appears. */
        private const val INSERT_SHARE = .6f
        /** When a slip is typed and the bar starts to fix it, and when Space puts the right word in, after the bar's swap. */
        private const val SLIP_TYPED = .5f
        private const val SLIP_FIXED = .64f
        /** The part that Alt and the letter take, before the symbol appears. */
        private const val ALT_KEYS_SHARE = .5f
        /** When fn and C light, once the word is selected. */
        private const val COPY_KEYS = .72f
        /** How many words the bar's demonstrations show. */
        private const val BAR_WORDS = 3

        /** True until the guide has opened once, so it opens by itself after setup. */
        fun due(context: Context) = !context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(SHOWN, false)

        fun start(activity: Activity) {
            val preferences = activity.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
            val again = preferences.getBoolean(SHOWN, false)
            preferences.edit().putBoolean(SHOWN, true).apply()
            // Someone who has had the guide gets only the setup steps still to do, as a repair, not the whole guide again: an
            // update can add a step, as 3.0.5 did with Android 17's Use on-screen keyboard (owner, 2026-12-08).
            val parts = if (again) PhoneSetup.missing(activity).fold(0) { bits, part -> bits or PhoneSetup.mask(part) } else 0
            val intent = Intent(activity, GuideActivity::class.java)
            activity.startActivity(if (parts != 0) intent.putExtra(REPAIR, parts) else intent)
        }

        /** Opens the guide at its end screen, as it was left: the app's /end page, as Back uncovers it. See [openFromEnd]. */
        fun startAtEnd(activity: Activity) {
            activity.startActivity(Intent(activity, GuideActivity::class.java).putExtra(AT_END, true))
        }

        /** The guide opened Accessibility for setup and waits for TitanKeys to be turned on there. */
        @Volatile private var awaitingAccessibility = false

        /**
         * TitanKeys was turned on in Accessibility. If the guide asked for it, the guide comes to the front again: Accessibility
         * opens its page for TitanKeys over its list, which the guide cannot close, and Android lets the service bring it back.
         */
        fun accessibilityOn(context: Context) {
            if (!awaitingAccessibility) return
            awaitingAccessibility = false
            try {
                context.startActivity(Intent(context, GuideActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT))
            } catch (error: RuntimeException) {
                // Then the guide waits until you come back to it.
            }
        }

        const val PLAYGROUND_GUIDE = "guide"
        const val PLAYGROUND_SETTINGS = "settings"
        const val PLAYGROUND_SUPPORT = "support"
        /** The notices' card on the playground was touched: the app opens Settings > Notices (#174). */
        const val PLAYGROUND_NOTICES = "notices"
        /** The pages the playground's buttons open, for when no app screen is there to open them. */
        private val PLAYGROUND_PAGES = mapOf(PLAYGROUND_SETTINGS to "/settings", PLAYGROUND_GUIDE to "/settings/guide",
            PLAYGROUND_NOTICES to "/settings/notices")
        /** The playground's notice lines, from the app's front page. */
        private const val NOTICES = "notices"
        const val PLAYGROUND_CLOSED = "closed"
        const val PLAYGROUND_SETUP = "setup"
        /** The end's playground went back: the app's page under it opens the end again. */
        const val PLAYGROUND_BACK = "back"
        /** The guide opens at its end screen, as it was left, and the end opened this playground. */
        private const val AT_END = "atEnd"
        private const val FROM_END = "fromEnd"
        private const val REPAIR = "repairSetup"
        private const val REPAIR_FIXTURE = "repairFixture"
        /**
         * The app's pages that the end opens, each with the app's /end page under it, which brings the end back: the boring guide,
         * and the front page, the playground, for Go type something. See [openFromEnd] and lib/settings-tree.ts.
         */
        internal const val END_BORING_GUIDE = "/end/guide-boring"
        internal const val END_PLAY = "/end/play"

        /** A loss opens the same setup slides once, returning to the app when the repairs are done. */
        fun startRepair(activity: Activity, fixture: Boolean = false): Boolean {
            val repairs = if (fixture) SetupHistory(confirmed = SetupSetting.Accessibility.bit)
                .observed(SetupSetting.Accessibility, on = false, edited = false).due else PhoneSetup.repairDue(activity)
            if (repairs == 0 || guidesOpen > 0 || !fixture && due(activity)) return false
            activity.startActivity(Intent(activity, GuideActivity::class.java).putExtra(REPAIR, repairs).putExtra(REPAIR_FIXTURE, fixture))
            if (!fixture) PhoneSetup.repairShown(activity, repairs)
            return true
        }
        /** Told where to go when the playground closes. Only one playground is open at a time. */
        private var playgroundExit: ((String) -> Unit)? = null

        /** Interactive guides that are open now. Only the main thread changes this. */
        private var guidesOpen = 0
        /** The playground asked for while a guide was open, which opens once the guide closes. */
        private var waitingPlayground: (() -> Unit)? = null

        /**
         * Opens the playground, the app's front page. [exit] gets [PLAYGROUND_GUIDE] or [PLAYGROUND_SETTINGS] from its buttons,
         * [PLAYGROUND_SETUP] when it closes from its setup slide, or [PLAYGROUND_CLOSED] when something else closed it.
         * The front page can ask for it while the guide is open, as when setup ends in the guide, so then it waits for the guide.
         */
        fun playground(activity: Activity, fromEnd: Boolean = false, notices: List<String> = emptyList(), exit: (String) -> Unit) {
            playgroundExit = exit
            playgroundAsker = activity
            // The front page asks each time its window is in front, so one that is open, or that a button just closed, is enough.
            // A playground that Android is closing counts as closed: it can close after the app's window is in front. And with
            // the app's window in front, no playground is: the app's window is at the bottom of the app's screens.
            val showing = openPlaygrounds().any { !it.isFinishing } && !activity.hasWindowFocus()
            val now = SystemClock.uptimeMillis()
            val quiet = now - playgroundStarting < PLAYGROUND_QUIET_MILLIS
            Log.d(TAG, "playground asked: open ${openPlaygrounds().size}, showing $showing, quiet $quiet, guides $guidesOpen")
            if (showing || quiet) return
            val open = {
                // One that is starting does not count as open yet, so a second ask in the meantime is left out.
                playgroundStarting = SystemClock.uptimeMillis()
                // The front page can reopen its playground as Settings closes. A launcher intent counts only once.
                val launch = activity.intent
                val launcherOpen = !fromEnd && launch.action == Intent.ACTION_MAIN && launch.hasCategory(Intent.CATEGORY_LAUNCHER) &&
                    !launch.getBooleanExtra(SUPPORT_OPEN_CONSUMED, false)
                if (launcherOpen) launch.putExtra(SUPPORT_OPEN_CONSUMED, true)
                activity.startActivity(Intent(activity, GuideActivity::class.java).putExtra(PLAYGROUND, true)
                    .putExtra(FROM_END, fromEnd).putExtra(SUPPORT_OPEN, launcherOpen).putStringArrayListExtra(NOTICES, ArrayList(notices)))
            }
            if (guidesOpen > 0) waitingPlayground = open else open()
        }

        /** The front page went away, so a playground that waits for a guide to close is no longer wanted. */
        fun cancelPlayground() {
            waitingPlayground = null
        }

        /**
         * The app's screen [activity] is gone. What it left here for the playground goes too: both hold it, with all its views, and
         * it was kept until the next ask (#85). A newer screen's ask stays.
         */
        fun appScreenClosed(activity: Activity) {
            if (playgroundAsker !== activity) return
            playgroundAsker = null
            playgroundExit = null
            waitingPlayground = null
        }

        /** The app screen that [playgroundExit] and [waitingPlayground] answer to. Main thread only. */
        private var playgroundAsker: Activity? = null

        /** Every guide and playground made in this process, as weak references, for TitanKeys Debug's leak check (#85). */
        private val made = ArrayList<java.lang.ref.WeakReference<GuideActivity>>()

        private fun opened(guide: GuideActivity) {
            made.removeAll { it.get() == null }
            made += java.lang.ref.WeakReference(guide)
        }

        /**
         * The guides and playgrounds still in memory, one line each: a playground or a guide, and whether Android has destroyed it.
         * After a full collection, a destroyed one here is held by something: a leak. Each line also names the guide's own statics
         * that hold it, the only holders it can see from here; the heap dump (tools/leak-paths.py) finds any other. Main thread only.
         */
        fun inMemory(): List<String> {
            made.removeAll { it.get() == null }
            return made.mapNotNull { it.get() }.map { guide ->
                val holders = listOfNotNull(
                    "the text kept for the next playground".takeIf { playgroundKept?.from?.get() === guide },
                    "the open playgrounds' list".takeIf { playgrounds.any { it.get() === guide } },
                    "the playground's asker".takeIf { playgroundAsker === guide })
                "${if (guide.playground) "playground" else "guide"} ${Integer.toHexString(System.identityHashCode(guide))}: " +
                    (if (guide.isDestroyed) "destroyed, still held" else if (guide.isFinishing) "finishing" else "open") +
                    when {
                        holders.isNotEmpty() -> ", held by ${holders.joinToString(" and ")}"
                        // Nothing of the guide's own: Android's or another part's. Only the heap dump can name it.
                        guide.isDestroyed -> ", held from outside the guide's statics: run the check with --ez dump true and " +
                            "tools/leak-paths.py on the dump to name the holder"
                        else -> ""
                    }
            }
        }

        /** Playgrounds that are open now. Main thread only. */
        private val playgrounds = ArrayList<java.lang.ref.WeakReference<GuideActivity>>()

        /**
         * The playgrounds open now. Held weakly, and a closed one is dropped as it's read, so the list can never keep one: leak-85
         * found a closed playground still in it on the phone (#85, 2026-11-17), though onDestroy takes each out.
         */
        private fun openPlaygrounds(): List<GuideActivity> {
            playgrounds.removeAll { it.get()?.isDestroyed != false }
            return playgrounds.mapNotNull { it.get() }
        }

        /**
         * What the last playground had when it went out of sight, for the next one that shows. In memory only: a new process, after
         * Android closed TitanKeys or after a wipe, starts empty. [from] is the playground that kept it, held weakly: it's only there
         * to tell whether the playground coming back is that same one, and it must not keep a closed playground (#85).
         */
        private var playgroundKept: PlaygroundKept? = null
        /** When a playground was asked to start, until it has started. */
        private var playgroundStarting = -PLAYGROUND_QUIET_MILLIS
        /** A playground takes a moment to start. A second ask in this time is left out. */
        private const val PLAYGROUND_QUIET_MILLIS = 1500L
    }
}

/** The playground's text, cursor and line to type along to, as one playground left them for the next (see GuideActivity.onPause). */
private class PlaygroundKept(val text: String, val selection: Int, val passage: Passage, val passageFrom: Int, val passageText: String,
    val passageSource: String, val from: java.lang.ref.WeakReference<GuideActivity>)
