package com.titankeys.keyboard

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The bar above the keyboard: word suggestions, with small chips for the modifiers that are on. While a finger rests on a letter
 * with a modifier on, or Ctrl is held, the modifiers take the place of the words, at the same height: see [ModifierBar]. While a
 * special gesture runs, [gesture] draws over them at that height too, and the words wait underneath.
 */
class Strip(
    context: Context,
    private val choose: (Int) -> Unit,
    /** A word on the bar was held, to open its menu. Returns false if it has no menu. */
    private val hold: (Int) -> Boolean = { false },
    /** A button of the word menu or of a notice was touched. */
    private val act: (Action) -> Unit = {},
    /** The newest clip was touched, to paste it. */
    private val paste: () -> Unit = {},
    /** A touch on the idle game: you came back. The touch does nothing else. */
    private val woke: () -> Unit = {},
) : LinearLayout(context) {
    /** What the buttons in the place of the words do. */
    enum class Action { Save, Unsave, Favourite, Favourited, Unfavourite, Block, Unblock, Close, OpenSelected }

    /** A short line in the place of the words: a word's menu, or a moment of fun. */
    sealed interface Notice {
        val word: String
        /**
         * The menu of a held word, on its rung, [step]: see [MenuKeys]. Its I and O buttons are [first] and [second], and P is Back.
         * [pressed] is the button that just moved it there, whose effect plays; null as the menu opens, or when it is read again.
         */
        data class Menu(
            override val word: String,
            val step: MenuKeys.Step = MenuKeys.Step.New,
            val pressed: MenuKeys.Button? = null,
        ) : Notice {
            val first get() = MenuKeys.choices(step).i?.action
            val second get() = MenuKeys.choices(step).o?.action
        }
        /** A second of fun when the keyboard has had to hide and show itself for Microsoft Teams. It has no buttons. */
        object TeamsEgg : Notice {
            override val word = ""
        }
        /** A short line the keyboard has to say, such as that swipe typing didn't load (see [SwipeLoad]). It has no buttons. */
        data class Line(
            val text: String,
            /** A tap on the line, such as opening the phone's Shortcut keys (#116). Null: it has no action. */
            val onTap: (() -> Unit)? = null,
        ) : Notice {
            override val word get() = ""
        }
        /**
         * The picker over the keys (docs/languages.md): a held letter's accents, the input methods on a held Sym, or an
         * engine's choices. Each item sits over the key columns in [columns] at the same place, and the item at [current] is the
         * one in use, as the overlay's input method.
         */
        data class Picker(val items: List<String>, val columns: List<IntRange>, val current: Int = -1,
                          /**
                           * An engine's code being typed: it floats on a thin line just above the bar's left edge, over the app
                           * ([drawCodeLine]), so the app never resizes (docs/languages.md, "Chinese on the bar").
                           */
                          val lead: String = "",
                          /** Where the choices are, after the code: "2›" or "1/3". Unused by Chinese, whose row has no pages. */
                          val leadMark: String = "",
                          /** The input method's mark over Q (耶, 粵, 拼), in the accent, as Shift's arrow shows. */
                          val mark: String = "",
                          /** The engine has more choices than the row shows: P shows the cue ([ChineseRow.MORE_CUE]). */
                          val more: Boolean = false,
                          val back: Boolean = false) : Notice {
            override val word get() = ""
        }
    }

    /** Ink's font, as everywhere in TitanKeys (owner, 2026-11-12), and its medium weight for the word menu's pills. */
    private val typeface = resources.getFont(R.font.inter_regular)
    private val boldTypeface = resources.getFont(R.font.inter_medium)
    /** The best word's weight, in the middle: the same size as the others, and bold. */
    private val bestTypeface = resources.getFont(R.font.inter_bold)
    // Each place picks the word its order puts there at the time, so a right-to-left bar picks what it shows.
    private val wordViews = List(3) { slot -> item({ choose(order[slot]) }, { hold(order[slot]) }) }

    /**
     * A flick up on the keys picks the word in bar place [slot], 0 the left as drawn (#118, [PickFlick]), as a tap on it would.
     * False when that place shows no word to pick.
     */
    fun pickByFlick(slot: Int): Boolean {
        val view = wordViews.getOrNull(slot) ?: return false
        if (!isShown || view.visibility != VISIBLE || !view.isEnabled || view.text.isNullOrEmpty()) return false
        point(null)
        choose(order[slot])
        return true
    }
    /** The word that the field has selected, alone in the middle. A touch or a hold opens its menu. */
    private val selectedView = item({ act(Action.OpenSelected) }, { act(Action.OpenSelected); true })
    /** A tappable line's action, kept from the finger going down ([Notice.Line.onTap]). */
    private var tappedLine: (() -> Unit)? = null
    private val noticeLabel = TextView(context).apply {
        typeface = this@Strip.typeface
        textSize = NOTICE_SIZE
        gravity = Gravity.CENTER_VERTICAL or Gravity.START
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        isFocusable = false
        setPadding(dp(8), 0, dp(8), 0)
        // A touch beside the buttons is a way out of the menu.
        setOnClickListener {
            val shown = notice
            if (shown is Notice.Menu) act(Action.Close) else ((shown as? Notice.Line)?.onTap ?: tappedLine)?.invoke()
            tappedLine = null
        }
        // A touch may clear the line before the click lands, so a tappable line's action is kept as the finger goes down.
        setOnTouchListener { _, event ->
            if (event.actionMasked == android.view.MotionEvent.ACTION_DOWN) tappedLine = (notice as? Notice.Line)?.onTap
            false
        }
        accessibilityDelegate = object : View.AccessibilityDelegate() {
            override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
                super.onInitializeAccessibilityNodeInfo(host, info)
                if ((notice as? Notice.Picker)?.back == true) {
                    info.addAction(AccessibilityNodeInfo.AccessibilityAction(R.id.strip_picker_back,
                        host.context.getString(R.string.strip_back)))
                }
            }

            override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
                if (action == R.id.strip_picker_back && (notice as? Notice.Picker)?.back == true) {
                    pickerBackTap?.invoke()
                    return true
                }
                return super.performAccessibilityAction(host, action, args)
            }
        }
    }
    private val noticeButtons = List(MAX_BUTTONS) {
        TextView(context).apply {
            typeface = this@Strip.typeface
            textSize = NOTICE_SIZE
            gravity = Gravity.CENTER
            isSingleLine = true
            isFocusable = false
            setPadding(dp(14), 0, dp(14), 0)
        }
    }
    private val menuSpace = android.view.View(context)
    private val noticeRow = LinearLayout(context).apply {
        gravity = Gravity.CENTER_VERTICAL
        addView(noticeLabel, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
        for (button in noticeButtons) addView(button, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.MATCH_PARENT))
        // In a word's menu, the room over P's column, which picks nothing.
        addView(menuSpace, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
    }
    /**
     * The newest clip, right after a copy: a clipboard icon and the start of the clip, at the size and on the line of the words, so
     * that it reads as one of them. A touch pastes it.
     */
    private val clipText = TextView(context).apply {
        typeface = this@Strip.typeface
        textSize = WORD_SIZE
        gravity = Gravity.CENTER
        isSingleLine = true
        // StripFit shrinks and cuts the clip, as it does the words.
        ellipsize = null
        isFocusable = false
        compoundDrawablePadding = dp(8)
    }
    /** Said once, under the first clip that the strip offers: where the older clips are. */
    private val clipHintText = TextView(context).apply {
        typeface = this@Strip.typeface
        textSize = SMALLEST_TEXT
        gravity = Gravity.CENTER
        isSingleLine = true
        ellipsize = TextUtils.TruncateAt.END
        includeFontPadding = false
        isFocusable = false
        text = context.getString(R.string.strip_clip_hint)
    }
    private val clipView = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER
        // The clip and its icon move onto the bar's line, and a shrunk clip's icon is taller than its line: nothing of them is cut
        // at their own boxes, only at the bar's, where the floor keeps them clear (build #19 cut a lone clip's tails and icon).
        clipChildren = false
        isFocusable = false
        setPadding(dp(6), 0, dp(6), 0)
        addView(clipText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        addView(clipHintText, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT))
        setOnClickListener { paste() }
    }
    private val chips = ModifierBar.ALL.associateWith(::chip)
    /** What each key does while a modifier is held. It shrinks to fit, and is drawn on the bar's line at whatever size it takes. */
    private val hint = LineText(context).apply {
        typeface = this@Strip.typeface
        gravity = Gravity.CENTER
        // A single-line view scrolls where this one must shrink, so it only has a limit of one line.
        maxLines = 1
        includeFontPadding = false
        isFocusable = false
        val metrics = resources.displayMetrics
        setAutoSizeTextTypeUniformWithConfiguration(
            Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, HINT_SMALLEST, metrics)),
            Math.round(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, HINT_LARGEST, metrics)),
            1, TypedValue.COMPLEX_UNIT_PX)
    }
    private val modifierRow = LinearLayout(context).apply {
        // Each chip's top is set so that its text sits on the bar's line: see [chipBox]. Nothing else may move it: a row with its
        // children at the top lines up their baselines, which put the chips' text on the hint's and their boxes off the bottom of
        // the screen (build #13). tests/menu-render's BarLine lays this row out as Android does.
        gravity = Gravity.TOP
        isBaselineAligned = false
        for (chip in chips.values) addView(chip, LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT).apply { marginEnd = dp(CHIP_GAP) })
        addView(hint, LayoutParams(0, LayoutParams.MATCH_PARENT, 1f))
    }
    private var navigationInset = 0
    private var corners = Corners.None
    /** How far the content keeps from each side, so that the screen's rounded corners do not cut it. */
    private var side = 0
    private val drawing = GestureDrawing(resources.displayMetrics.density, Radii.px(resources, Radii.SMALL), FixedScale.fixedPx(context, 1f))
    private var look = Look.of(context)

    /** Shows what a special gesture is doing, in the place of the words. It shows only where the strip shows. */
    val gesture = GestureDisplay { postInvalidateOnAnimation() }

    var showSuggestions = true
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    /**
     * Right to left (Hebrew): the second best word goes on the right, where reading starts, and the third on the left. The
     * best stays in the middle, where the thumb knows it is (docs/languages.md, "Right to left").
     */
    var rightToLeft = false
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    /** Which word, by rank, each place shows, left to right: [BarOrder]. */
    private val order get() = BarOrder.of(rightToLeft)

    var words: List<String> = emptyList()
        set(value) {
            field = value
            logBar()
            // A word that the guide points at stops when it is no longer in its place.
            if (pointed != null && value.getOrNull(pointedIndex) != pointed) point(null)
            // While the guide changes slides, the words wait and show once, settled: see [holdWords].
            if (SystemClock.uptimeMillis() < wordsHeldUntil) return
            render()
        }

    /** Until when the words wait, and the redraw that shows them after. Both start unset, so the init may run before them. */
    private var wordsHeldUntil = 0L
    private var wordsRelease: Runnable? = null

    /**
     * The words don't change on the screen for [millis]; then the latest show, once. The guide's slide change sets the field a few
     * times over, and the bar showed each of them, five sets in a blink (owner, v5.3).
     */
    fun holdWords(millis: Long) {
        wordsHeldUntil = SystemClock.uptimeMillis() + millis
        wordsRelease?.let(::removeCallbacks)
        wordsRelease = Runnable { render() }.also { postDelayed(it, millis) }
    }

    // The guide points at a word: it bobs up from its line and back until it is picked or changes. See [GuideHooks.stripPoint].

    private var pointedIndex = -1
    private var pointed: String? = null
    private var pointer: android.animation.ValueAnimator? = null

    /** Points at [word], wherever it sits on the bar, or stops with null. */
    internal fun pointWord(word: String?) {
        val index = word?.let { wanted -> words.indexOfFirst { it.equals(wanted, ignoreCase = true) } } ?: -1
        point(index.takeIf { it >= 0 })
    }

    /**
     * The bar shows its side words, or only the middle one, for the guide's first slide. As they come back they slide up into
     * their places.
     */
    var sides = true
        set(value) {
            if (field == value) return
            field = value
            render()
            if (value && GuideMotion.enabled) for ((slot, view) in wordViews.withIndex()) {
                if (order[slot] == 0) continue
                view.translationY = barHeight.toFloat()
                view.alpha = 0f
                view.animate().translationY(0f).alpha(1f).setDuration(SIDES_MILLIS).start()
            }
        }

    /** Points at the word at [index], as the keyboard ranks them, or stops with null. */
    internal fun point(index: Int?) {
        pointer?.cancel()
        pointer = null
        for (view in wordViews) view.translationY = 0f
        pointed = null
        pointedIndex = -1
        if (index == null || index !in words.indices || !GuideMotion.enabled) return
        val view = wordViews[order.indexOf(index)]
        pointedIndex = index
        pointed = words[index]
        val reach = dp(POINT_DP).toFloat()
        pointer = android.animation.ValueAnimator.ofFloat(0f, 1f).apply {
            duration = POINT_MILLIS
            repeatCount = android.animation.ValueAnimator.INFINITE
            addUpdateListener {
                // Up from its line and back, never under it: on the bar's line a word's tails are already low by the screen's edge.
                view.translationY = -reach * (1f - kotlin.math.cos(it.animatedFraction * 2 * Math.PI).toFloat())
                // A lit word's line moves with it.
                if (litIndex >= 0) invalidate()
            }
            start()
        }
    }

    // The guide lights a word: an accent line under it, which follows the word into its menu and stays through every step.

    private var litIndex = -1
    /** The word that the light was last under on the bar, so that it follows that word into its menu. */
    private var litWord: String? = null
    private val litPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /**
     * Underlines the word at [index], as the keyboard ranks them (0 is the middle one), in the accent, as the guide underlines the
     * word to act on: [LIT_DP] dp thick, [LIT_GAP_DP] dp under the baseline, as wide as the word. While that word's menu is open
     * the line stays under the menu's word, in whatever colour the ladder gives it, through every step. Null clears it. Only the
     * guide uses it: its word menu slide keeps TitanKeys lit the whole time (owner, 2026-11-13: "keep it highlighted").
     */
    fun lit(index: Int?) {
        litIndex = index ?: -1
        litWord = index?.let { words.getOrNull(it) }
        invalidate()
    }

    /** The lit word's line on the bar, under the word as drawn, wherever it is. */
    private fun drawLit(canvas: Canvas) {
        if (litIndex < 0 || notice != null) return
        val view = wordViews.getOrNull(order.indexOf(litIndex)) ?: return
        val layout = view.layout ?: return
        if (view.visibility != VISIBLE || view.text.isEmpty()) return
        litWord = words.getOrNull(litIndex) ?: litWord
        val left = view.left + view.totalPaddingLeft + layout.getLineLeft(0) - view.scrollX + view.translationX
        underline(canvas, left, left + layout.getLineWidth(0), view.top + view.baseline + view.translationY)
    }

    /** The guide's light under a word from [left] to [right], on the [baseline], in px. */
    private fun underline(canvas: Canvas, left: Float, right: Float, baseline: Float) {
        val density = resources.displayMetrics.density
        litPaint.color = look.accent
        val top = baseline + LIT_GAP_DP * density
        canvas.drawRect(left, top, right, top + LIT_DP * density, litPaint)
    }

    /**
     * Cangjie's and Quick's next key, a rested key's radical ([RadicalPreview]): faded at the end of the code's tab, or the tab
     * alone with nothing typed. Empty for none.
     */
    private val nextKeyLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    var nextKey: String = ""
        set(value) {
            if (field == value) return
            field = value
            effects?.invalidate()
        }

    /** The picker item a touch went down on, which it picks if it lifts there too. */
    private var pickerTouched = -1

    /**
     * The notice bubble's words (#174), floating just above the bar where the code line shows, over the app: read-only, as it's
     * outside the keyboard's touchable area. Null hides it. A code or a key preview being typed always wins the spot.
     */
    var bubble: String? = null
        set(value) {
            if (field == value) return
            val now = SystemClock.uptimeMillis()
            if (value != null) {
                if (field == null && bubbleWords == null) bubbleSince = now
                bubbleWords = value
            } else bubbleGone = now
            field = value
            effects?.invalidate()
        }

    /** The bubble's words while it shows or fades out; null once it's gone. */
    private var bubbleWords: String? = null
    /** When it began to show, for its fade in and its glow's breathing, and when it went, for its fade out. */
    private var bubbleSince = 0L
    private var bubbleGone = 0L

    /** A word's menu or a notice about a word, in the place of everything else. */
    var notice: Notice? = null
        set(value) {
            pickerTouched = -1
            if (field == value) return
            field = value
            logBar()
            render()
            // The code's line floats over the app, in the effects layer: see [drawCodeLine].
            effects?.invalidate()
        }

    /**
     * TitanKeys Debug's log of what the bar shows, for the phone checks (tools/dev/touch/interactions_batch.py): null, so nothing
     * is logged, unless the keyboard sets it ([BarLog]). It gets "LEFT | MIDDLE | RIGHT" each time the words change, "-" for an
     * empty place, or a notice's line as "notice: TEXT". The middle is what Space types (#98): the words' first, or an engine's
     * first choice; left and right are the second and third. It may get the same line again: the keyboard logs a change only.
     */
    var log: ((String) -> Unit)? = null
    /** Debug-only trace of the wide row, including its predictions with no code and any ordinary fallback. */
    var choiceRowLog: ((String) -> Unit)? = null

    private fun logBar() {
        val log = log ?: return
        val line = when (val shown = notice) {
            is Notice.Line -> "notice: ${shown.text}"
            // An engine's choices (Chinese, Japanese) have its code; the accents and the input methods on a held Sym have none.
            is Notice.Picker -> if (shown.lead.isEmpty()) return else BarLog.places(shown.items)
            is Notice.Menu, Notice.TeamsEgg -> return
            null -> BarLog.places(words)
        }
        log(line)
    }

    /**
     * The word that the field has selected, shown alone so that it can be saved or forgotten, underlined in the accent until its
     * menu opens (owner, 2026-11-13: "if the word is highlighted, it should be underlined before going into the word menu. in the
     * word menu it follows existing rules"). See [drawSelected].
     */
    var selected: String? = null
        set(value) {
            if (field == value) return
            field = value
            render()
        }
    private val selectedPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /**
     * The selected word's line: the accent, [SELECTED_LINE_DP] dp thick, [SELECTED_LINE_GAP_DP] dp under the baseline, as wide as
     * the word as drawn. Only while the selected word itself shows: an open menu takes its place, and shows the word in its status
     * colour with no line, so it never meets Block's strike or the effects; closed again with the word still selected, it's back.
     */
    private fun drawSelected(canvas: Canvas) {
        val view = selectedView
        val layout = view.layout ?: return
        if (view.visibility != VISIBLE || view.text.isEmpty()) return
        val density = resources.displayMetrics.density
        val left = view.left + view.totalPaddingLeft + layout.getLineLeft(0) - view.scrollX
        val top = view.top + view.baseline + SELECTED_LINE_GAP_DP * density
        selectedPaint.color = look.accent
        canvas.drawRect(left, top, left + layout.getLineWidth(0), top + SELECTED_LINE_DP * density, selectedPaint)
    }

    /**
     * How far in the selected word keeps beyond the words' sides: far enough that its line, which can reach lower than the words'
     * tails, stays [edge] from the curve of the screen's rounded corners too (the bar's corner rule).
     */
    private fun selectedInset(): Int {
        val lineFoot = Math.round(StripFit.baseline(line, wordPixels(), floor)) + (SELECTED_LINE_GAP_DP + SELECTED_LINE_DP) * resources.displayMetrics.density
        return (sideFor(barHeight - maxOf(wordFoot(), lineFoot)) - side).coerceAtLeast(0)
    }

    /** The newest clip, shown in the place of the words right after a copy, until it is pasted or you type on. */
    var clip: String? = null
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    /** The first clip that the strip ever offers also says where the older clips are. */
    var clipHint = false
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    /** Which modifiers are on: chips beside the words, or the whole bar in their place. Null shows the words alone. */
    var modifiers: ModifierBar? = null
        set(value) {
            if (field == value) return
            field = value
            render()
        }

    // Everything that init can reach comes before it: Kotlin sets properties top to bottom, so one declared below init is still
    // null, or 0, while init's render runs, and the keyboard crashed opening (2026-11-12). tools/checks/init-order.test.ts checks it.
    private val measurePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /**
     * The mark of an automatic capital: a shift arrow in the accent colour, where Shift's chip shows for one push, at the left of the
     * bar and at the size the arrow has in that chip, without the chip's outline. It is drawn over the bar, so the words never move
     * for it. If the left word reaches under it, it goes small into the top left corner for that bar instead.
     */
    private val capitalPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeJoin = android.graphics.Paint.Join.ROUND
        strokeCap = android.graphics.Paint.Cap.ROUND
    }
    private val capitalArrow = android.graphics.Path()
    private val capitalBox = android.graphics.RectF()

    /** How far in the menu's buttons are, from 0 as it opens to 1. */
    private var menuShown = 1f

    // The word menu's state comes before init: init renders, and the menu's drawing reads these.
    private val pillLeft = Ease()
    private val pillRight = Ease()
    private val pillOpen = Ease()
    /** The column whose pill shows or is shrinking away, and the action it shows. */
    private var pillShown = -1
    private var pillAction: Action? = null
    /** The hovered button's action changed under the finger: the pill takes its new size at once. */
    private var pillSnap = false
    /** Where the word's centre is, set once as the menu opens: it never moves. NaN until then. */
    private var menuWordCentre = Float.NaN
    /**
     * The menu's word and its effects (ladder v4): see [MenuScene]. [sceneNotice] is the menu it last played, so a press plays once;
     * [previewButton] is the button whose grey preview shows; [frameAt] is when the scene last moved on.
     */
    private var scene: MenuScene? = null
    private var sceneNotice: Notice.Menu? = null
    private var previewButton: MenuKeys.Button? = null
    private var frameAt = 0L
    /** Inter Bold, the menu word's font, as the approved mockup has it. */
    private val menuCanvas = AndroidMenuCanvas(resources.getFont(R.font.inter_bold))
    /** The see-through layer over the window where the effects rise above the bar: see [drawEffects]. */
    var effects: android.view.View? = null
    /** Each effect's haptic, on its frame: the book's clap, the rip, the hearts' release, the crack, the strike landing or gone. */
    var menuBeat: (MenuKeys.Button) -> Unit = {}
    /** The light tick on a menu press, at once, before the effect's own haptic: see [MenuScene.PRESS]. */
    var menuPress: () -> Unit = {}
    /**
     * I's and O's icons, and the icons they are changing from, since when: no icon snaps to another, see [MenuMotion.icon]. Each
     * as the menu's buttons, not the strip's actions.
     */
    private val slotIcons = arrayOfNulls<MenuKeys.Button>(2)
    private val slotFrom = arrayOfNulls<MenuKeys.Button>(2)
    private val slotChanged = LongArray(2)
    /** The bar's height: the same at every Bar text size, while the words, chips, marks and menu in it grow (FixedScale). */
    private val barHeight = Math.round(FixedScale.fixedPx(context, BAR_DP))
    /**
     * The bar's line, in px under its top, at every Bar text size: the middle of the bar and the black border under the screen
     * ([StripFit.LINE_DP]). Every text in the bar has the middle of its small letters on it.
     */
    private val line = FixedScale.fixedPx(context, StripFit.LINE_DP)
    /**
     * How far what shows clearly keeps from the screen's outline, in px ([StripFit.EDGE_DP]), and so the lowest it may reach, in px
     * under the bar's top. Text only rises over it at a size the bar wasn't made for; a chip's box rises just enough.
     */
    private val edge = FixedScale.fixedPx(context, StripFit.EDGE_DP)
    private val floor = barHeight - edge
    /** How far a faint box, the menu's pill, and the menu's icons' boxes keep inside the bar at least: [StripFit.INSIDE_DP]. */
    private val inside = FixedScale.fixedPx(context, StripFit.INSIDE_DP)
    /** How far the Shift, Alt and Ctrl chips, and the automatic capital's arrow in their place, keep from each side: see [chipBox]. */
    private var chipSide = 0
    /** In a number box with a clip to paste, the Num chip's width at the start of the bar, kept clear at its end too: see render. */
    private var numberClipReserve = 0

    init {
        // Every place in the bar is the bar's height and puts its own text on the line, so none is moved to another's baseline.
        isBaselineAligned = false
        // The modifiers come first, so that their chips sit at the start of the words.
        addView(modifierRow, LayoutParams(0, barHeight, 1f))
        for (view in wordViews) addView(view, LayoutParams(0, barHeight, 1f))
        addView(noticeRow, LayoutParams(0, barHeight, 1f))
        addView(clipView, LayoutParams(0, barHeight, 1f))
        addView(selectedView, LayoutParams(0, barHeight, 1f))
        // Screen readers go left to right, so point them at the best word first.
        val ranked = wordViews.withIndex().sortedBy { order[it.index] }.map { it.value }
        for (view in ranked) view.id = generateViewId()
        ranked.zipWithNext { view, next -> view.accessibilityTraversalBefore = next.id }
        // Keep the words clear of the gesture handle, which draws over the bottom of the keyboard, and of the rounded corners.
        setOnApplyWindowInsetsListener { _, insets ->
            navigationInset = insets.getInsets(WindowInsets.Type.navigationBars()).bottom
            corners = Corners.of(insets, display)
            render()
            insets
        }
        render()
    }

    private fun item(press: (TextView) -> Unit, hold: () -> Boolean) = TextView(context).apply {
        // A touch on a word ends the guide's pointing, whichever word it was.
        typeface = this@Strip.typeface
        textSize = WORD_SIZE
        gravity = Gravity.CENTER
        isSingleLine = true
        // StripFit shrinks and cuts the words itself, where they differ. Android's own "…" would cut the part that matters.
        ellipsize = null
        isFocusable = false
        setPadding(dp(WORD_PADDING), 0, dp(WORD_PADDING), 0)
        setOnClickListener {
            point(null)
            press(this)
        }
        // Only a finger held on the screen opens a word's menu: never a touch that reaches the bar any other way, and never
        // a long click without a finger down at all.
        setOnTouchListener { _, event ->
            when (event.actionMasked) {
                android.view.MotionEvent.ACTION_DOWN -> heldOnScreen = event.isFromSource(android.view.InputDevice.SOURCE_TOUCHSCREEN)
                android.view.MotionEvent.ACTION_UP, android.view.MotionEvent.ACTION_CANCEL -> heldOnScreen = false
            }
            false
        }
        onHold {
            val opened = heldOnScreen && hold()
            android.util.Log.d(HOLD_TAG, "bar word held: finger on the screen $heldOnScreen, menu opened $opened")
            opened
        }
    }

    /** A small label for one modifier. It is the same size at any system font size. */
    private fun chip(name: String) = TextView(context).apply {
        typeface = this@Strip.typeface
        text = name
        isSingleLine = true
        includeFontPadding = false
        isFocusable = false
        setTextSize(TypedValue.COMPLEX_UNIT_DIP, CHIP_SIZE)
        setPadding(dp(8), dp(3), dp(8), dp(3))
    }

    /** The insets listener does not always run in the keyboard's window, so the corners are read here as well. */
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        corners = Corners.of(rootWindowInsets, display)
        render()
    }

    /** Hidden with the keyboard, a word stops pointing: its animator ran every frame whether anything showed it or not (#85). */
    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        if (!isVisible && pointer != null) point(null)
    }

    private fun render() {
        // A selected word, a clip offer or a notice that arrives mid-game takes the bar: the game ends at once, as if it never
        // started, rather than drawing over it and taking its first touch (bug hunt #19). A frame already asked for only draws the
        // bar once more. Nothing declared below this is touched, as init runs it.
        if (idle != null && (selected != null || clip != null || notice != null)) idle = null
        look = Look.of(context)
        gesture.allowed = showSuggestions
        // A strip that shows nothing has no height, and a bar there would move the app each time a modifier changes.
        // A demonstration from the guide shows its own words and menu, in place of the bar's own.
        val demo = this.demo
        // Shift, Alt or Ctrl taking the bar win over an engine's row with no code on it, as they win over the words in English: the
        // row was a notice, so the modifier bar never showed in Chinese (owner, 2026-11-21: "the alt modifier bar is not working now
        // with chinese language ... it should work"). A row with a code keeps the bar, so the code being typed never hides.
        val confirm = (if (demo != null) demoNotice else notice).takeIf { showSuggestions }
            ?.takeUnless { it is Notice.Picker && it.lead.isEmpty() && modifiers?.replacesWords == true }
        val modifierChips = modifiers.takeIf { showSuggestions && confirm == null }
        // Shift, Alt and Ctrl take the whole bar. The Shift that a sentence start turned on only gets a small mark: see [drawAutoCapital].
        val bar = modifierChips?.takeIf { it.replacesWords }
        autoCapital = modifierChips?.autoCapital == true && bar == null
        // In a number box the Num chip shares the bar with the clip, so a copied number, code or phone number is still one tap away
        // (#194). Shift, Alt and Ctrl still take the whole bar.
        val numberBar = bar != null && bar.chips == listOf(ModifierBar.NUM)
        val offer = clip.takeIf { showSuggestions && confirm == null && (bar == null || numberBar) && demo == null }
        val chosen = selected.takeIf { showSuggestions && confirm == null && bar == null && offer == null && demo == null }
        setBackgroundColor(if (!showSuggestions) Color.TRANSPARENT else look.paper)
        // Each side item keeps from the screen's rounded corners at its own lowest point, low in the bar where the corners curve in:
        // the words' tails on the line, and the chips' boxes, a little lower.
        side = sideFor(barHeight - wordFoot())
        val (chipTop, chipHeight) = chipBox()
        chipSide = maxOf(side, sideFor(barHeight - (chipTop + chipHeight)))
        setPadding(side, 0, side, if (showSuggestions) navigationInset else 0)
        // Keep a window for firmware touchpad routing when there is nothing to display.
        minimumHeight = if (showSuggestions) 0 else 1
        // The three places never move or shrink: the middle one is muscle memory. A long word shrinks in its own place, and as a last
        // resort loses the part that it shares with the others, so the part where they differ shows. The fit keeps a little slack,
        // so that the text always fits its view and Android never cuts it with an "…" of its own.
        val shown = order.map { (demoWords ?: words).getOrElse(it) { "" } }
        val room = (width - paddingLeft - paddingRight).toFloat()
        val fits = if (room > 0) StripFit.fit(shown, room, wordRoomPadding(), ::measureWord, lend = false) else null
        for ((slot, view) in wordViews.withIndex()) {
            val index = order[slot]
            // While the idle scene plays, it draws the letters itself, and the words keep their places underneath.
            view.visibility = if (showSuggestions && bar == null && confirm == null && offer == null && chosen == null)
                (if (idle != null || !sides && index != 0) INVISIBLE else VISIBLE) else GONE
            val fit = fits?.get(slot)
            view.text = fit?.text ?: shown[slot]
            // All three words are one size, and the best one in the middle is bold (owner, 2026-11-13: "I want it consistent but
            // bolded is a nice touch"). A long word only shrinks in its own place.
            view.typeface = if (index == 0) bestTypeface else typeface
            view.setTextSize(TypedValue.COMPLEX_UNIT_PX, wordPixels() * (fit?.scale ?: 1f))
            centreLetters(view, wordPixels())
            view.isEnabled = index < words.size && demo == null
            view.setTextColor(look.ink)
        }
        modifierRow.visibility = if (bar != null) VISIBLE else GONE
        // The chips start further in than the words, as their boxes reach lower, and each box has its text on the line.
        modifierRow.setPadding(chipSide - side, 0, 0, 0)
        // A number box's paste sits where it sits in any box, the middle of the bar (owner, 2026-12-08, #194): the Num chip keeps only
        // its own width at the start, and the clip, which takes the rest, keeps as far from the end, so its middle is the bar's.
        numberClipReserve = if (numberBar && offer != null) chips.getValue(ModifierBar.NUM).let {
            it.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED)
            it.measuredWidth + dp(CHIP_GAP) + (chipSide - side).coerceAtLeast(0)
        } else 0
        (modifierRow.layoutParams as LayoutParams).let { params ->
            val width = if (numberClipReserve > 0) numberClipReserve else 0
            val weight = if (numberClipReserve > 0) 0f else 1f
            if (params.width != width || params.weight != weight) {
                params.width = width
                params.weight = weight
                modifierRow.layoutParams = params
            }
        }
        hint.visibility = if (numberClipReserve > 0) GONE else VISIBLE
        for ((name, chip) in chips) {
            (chip.layoutParams as LayoutParams).let { params ->
                if (params.topMargin != chipTop.toInt()) {
                    params.topMargin = chipTop.toInt()
                    chip.layoutParams = params
                }
            }
            chip.visibility = if (bar != null && name in bar.chips) VISIBLE else GONE
            // A key that a finger holds down is filled. One that was pushed and let go is an outline.
            val held = bar != null && name in bar.held
            chip.setTextColor(if (held) look.onAccent else look.accent)
            chip.background = GradientDrawable().apply {
                cornerRadius = Radii.px(resources, Radii.SMALL)
                if (held) setColor(look.accent) else {
                    setColor(Color.TRANSPARENT)
                    setStroke(dp(1).coerceAtLeast(2), look.accent)
                }
            }
        }
        hint.text = bar?.hint.orEmpty()
        hint.setTextColor(look.ink)
        showNotice(confirm)
        clipView.visibility = if (offer != null) VISIBLE else GONE
        // The clip follows the words' rules: it shrinks to fit, and then shows its start and its last word, "word word … word".
        // While the automatic capital's arrow shows, the clip keeps out of the arrow's place at the left, which is in as far as the
        // chips are.
        val reserve = if (autoCapital && showSuggestions) Math.round(capitalWidth()) + dp(CAPITAL_CLEAR) + dp(4) + chipSide - side else 0
        clipView.setPadding(dp(6) + reserve, 0, dp(6) + numberClipReserve, 0)
        val preview = offer?.let { ClipboardHistory.preview(it, CLIP_PREVIEW_LENGTH) }.orEmpty()
        val icon = Math.round(wordPixels() * CLIP_ICON_SCALE)
        val clipRoom = (width - paddingLeft - paddingRight - numberClipReserve - clipView.paddingLeft - clipView.paddingRight - icon - clipText.compoundDrawablePadding).toFloat()
        val clipFit = if (clipRoom > 0 && preview.isNotEmpty()) StripFit.fit(listOf(preview), clipRoom, 0f, ::measureWord).single() else null
        val clipScale = clipFit?.scale ?: 1f
        clipText.text = if (clipFit == null) preview else ClipboardHistory.ends(preview, clipRoom) { measureWord(it) * clipScale }
        clipText.setTextColor(look.ink)
        clipHintText.visibility = if (offer != null && clipHint) VISIBLE else GONE
        clipHintText.setTextColor(look.muted)
        fitClipLines(wordPixels() * clipScale)
        // The icon is as tall as the clip's letters, so it sits on their line, and shrinks with them when they shrink.
        clipText.setCompoundDrawablesRelative(context.getDrawable(R.drawable.clipboard)?.mutate()?.apply {
            val size = clipIcon(clipText.textSize / clipScale)
            setBounds(0, 0, size, size)
            setTint(look.accent)
        }, null, null, null)
        selectedView.visibility = if (chosen != null) VISIBLE else GONE
        // The selected word follows the words' rules too: it shrinks to fit, then loses its end, with its line clear of the corners.
        val selectedIn = selectedInset()
        selectedView.setPadding(dp(WORD_PADDING) + selectedIn, selectedView.paddingTop, dp(WORD_PADDING) + selectedIn, selectedView.paddingBottom)
        val selectedRoom = room - 2 * selectedIn
        val selectedFit = if (selectedRoom > 0 && !chosen.isNullOrEmpty())
            StripFit.fit(listOf(chosen), selectedRoom, wordRoomPadding(), ::measureWord).single() else null
        selectedView.text = selectedFit?.text ?: chosen.orEmpty()
        selectedView.setTextSize(TypedValue.COMPLEX_UNIT_PX, wordPixels() * (selectedFit?.scale ?: 1f))
        centreLetters(selectedView, wordPixels())
        selectedView.setTextColor(look.ink)
    }

    /** The words' size in pixels, at full size. */
    private fun wordPixels() = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, WORD_SIZE, resources.displayMetrics)

    /**
     * Sets [view]'s one line on the bar's line of words: the baseline that puts the small letters of words [lineSize] px big on
     * the bar's [line]. The words give their full size, so a word shrunk to fit sits on the same line as its neighbours,
     * not centred on its own smaller letters (owner, 2026-11-13: one bar baseline). A notice gives its own. Keeps its padding at
     * the sides, and its gravity across.
     */
    private fun centreLetters(view: TextView, lineSize: Float = view.paint.textSize) {
        view.includeFontPadding = false
        view.gravity = (view.gravity and Gravity.RELATIVE_HORIZONTAL_GRAVITY_MASK) or Gravity.TOP
        val top = StripFit.top(line, lineSize, view.paint.fontMetricsInt.ascent, floor)
        if (view.paddingTop != top || view.paddingBottom != 0) view.setPadding(view.paddingLeft, top, view.paddingRight, 0)
    }

    /** The lowest point of the words on the line, their tails, in px under the bar's top. The selected word and a clip are as low. */
    private fun wordFoot() = Math.round(StripFit.baseline(line, wordPixels(), floor)) + wordPixels() * StripFit.DESCENT

    /**
     * How far in from each side something keeps whose lowest point is [above] px over the bar's bottom (the bar's corner rule): far
     * enough that it stays [edge] from the curve of the screen's rounded corner at that height, measured straight to the curve.
     */
    private fun sideFor(above: Float) = maxOf(dp(8), corners.clearInset(navigationInset + above, edge))

    /**
     * Where a Shift, Alt or Ctrl chip sits, its top and its height in px: its text on the bar's line, unless its box would then
     * reach under [floor], and then it rises just enough. Shift's arrow for an automatic capital sits in the same place.
     */
    private fun chipBox(): Pair<Float, Float> {
        val chip = chips.values.first()
        val metrics = chip.paint.fontMetricsInt
        val height = (2 * dp(3) + metrics.descent - metrics.ascent).toFloat()
        val middle = dp(3) - metrics.ascent - chip.textSize * StripFit.X_HEIGHT / 2
        return StripFit.boxTopPx(line, middle, height, floor).toFloat() to height
    }

    /**
     * The modifiers' hint draws its letters on the bar's line wherever it was laid out. The clip offer moves its own views there,
     * so nothing of it is cut: the clip's view is only as tall as its line, and its letters' tails and its icon went under the
     * view's bottom when only the drawing moved (build #19). Its icon then sits on the clip's capitals ([placeClipIcon]).
     */
    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        super.onLayout(changed, l, t, r, b)
        onLine(hint, modifierRow.top + hint.top)
        // A clip alone sits on the line. With its hint, the two lines move together as near the line as fits.
        if (clipHintText.visibility == VISIBLE) {
            val top = clipView.top + clipText.top
            val icon = clipText.compoundDrawablesRelative[0]?.bounds?.height() ?: 0
            val (high, low) = clipPair(clipText.textSize, icon, clipHintText.paint.fontMetricsInt, clipText.paint.fontMetricsInt)
            val clipBaseline = (top + clipText.baseline).toFloat()
            val hintBaseline = (clipView.top + clipHintText.top + clipHintText.baseline).toFloat()
            val shift = StripFit.pairShiftPx(clipBaseline - clipText.textSize * StripFit.X_HEIGHT, hintBaseline, top + high, top + low,
                line, inside, floor).toFloat()
            clipText.translationY = shift
            clipHintText.translationY = shift
        } else {
            val top = clipView.top + clipText.top
            clipText.translationY = Math.round(StripFit.baseline(line - top, clipText.textSize, floor - top) - clipText.baseline).toFloat()
            clipHintText.translationY = 0f
        }
        placeClipIcon()
    }

    /**
     * Puts the clip's icon with the middle of its drawing on the middle of the clip's capitals, at any size and when the clip shrinks
     * (owner, 2026-11-14: "those icons should follow the middle of uppercase like how the auto cap icon"). The text view centres
     * the icon in its box, which is the font's whole box, so the icon's bounds take it from there to the capitals' middle.
     */
    private fun placeClipIcon() {
        val icon = clipText.compoundDrawablesRelative[0] ?: return
        val size = icon.bounds.height()
        val centred = clipText.compoundPaddingTop + (clipText.height - clipText.compoundPaddingTop - clipText.compoundPaddingBottom - size) / 2
        val top = Math.round(clipIconTop(clipText.baseline.toFloat(), clipText.textSize, size) - centred)
        if (icon.bounds.top == top) return
        icon.setBounds(icon.bounds.left, top, icon.bounds.left + size, top + size)
        clipText.invalidate()
    }

    /** Where the clip's icon, [size] px, has its top so its drawing's middle is on the capitals' middle of letters [textSize] on [baseline]. */
    private fun clipIconTop(baseline: Float, textSize: Float, size: Int) = baseline - textSize * StripFit.CAPITALS / 2 - size * CLIP_ICON_MIDDLE

    /** [view] draws on the bar's line and over its floor, from its [top] in the bar. */
    private fun onLine(view: LineText, top: Int) {
        view.line = line - top
        view.floor = floor - top
    }

    /** How wide a word is at the words' full size. */
    private fun measureWord(text: String): Float {
        // In the middle word's weight, the widest of the three, so a fitted word never runs over.
        measurePaint.typeface = bestTypeface
        measurePaint.textSize = wordPixels()
        return measurePaint.measureText(text)
    }

    /** The words' places depend on the strip's width, so they are laid out again when it changes. */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w != oldw) post { render() }
    }

    /** The room that a word keeps on each side: its padding, and a little slack against rounding. */
    private fun wordRoomPadding() = (dp(WORD_PADDING) + dp(WORD_SLACK)).toFloat()

    /** Shift came on by itself at a sentence start, and the words show: the strip marks it with a small capital. */
    private var autoCapital = false
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    /** The height of Shift's chip: its text size and padding. The arrow's place is that tall. */
    /**
     * The clip and its hint stack in the bar, which keeps its height at every Bar text size. From the clip's tallest letters or its
     * icon down to the hint's tails, they must fit between [inside] under the bar's top and the edge's distance over the screen's
     * bottom ([floor]), with a pixel to spare for whole-pixel places; and the middle of their small letters should be on the line,
     * which needs them small enough that from there down to the hint's tails fits over the floor (owner, 2026-11-13: "the hint for
     * that should also follow the visible border thing"). Both shrink alike, a hundredth at a time, as far as that needs, but the
     * hint never under the smallest text the bar has ([SMALLEST_TEXT] at TitanKeys' own size) for the line's sake; [onLayout] then
     * puts them as near the line as fits ([StripFit.pairShiftPx]).
     */
    private fun fitClipLines(clipPixels: Float) {
        val hintPixels = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, SMALLEST_TEXT, resources.displayMetrics)
        clipText.setTextSize(TypedValue.COMPLEX_UNIT_PX, clipPixels)
        clipHintText.setTextSize(TypedValue.COMPLEX_UNIT_PX, hintPixels)
        if (clipHintText.visibility != VISIBLE) return
        val smallest = FixedScale.fixedPx(context, SMALLEST_TEXT)
        var fit = 1f
        while (fit > CLIP_SMALLEST) {
            val (high, low, middle) = clipPair(clipText.textSize, clipIcon(wordPixels() * fit), clipHintText.paint.fontMetricsInt,
                clipText.paint.fontMetricsInt)
            val tooTall = low - high > floor - inside - 1
            val offLine = low - middle > floor - line && hintPixels * (fit - .01f) >= smallest
            if (!tooTall && !offLine) break
            fit -= .01f
            clipText.setTextSize(TypedValue.COMPLEX_UNIT_PX, clipPixels * fit)
            clipHintText.setTextSize(TypedValue.COMPLEX_UNIT_PX, hintPixels * fit)
        }
    }

    /** The clip's icon, in px, for the clip's letters at [size] px: as tall as the words' letters at that size. */
    private fun clipIcon(size: Float) = Math.round(size * CLIP_ICON_SCALE)

    /**
     * The clip and its hint stacked, as their views lay them out: the highest and the lowest of what shows, and the middle of their
     * small letters, in px under the clip view's top. The clip's line keeps Android's font padding ([clip]'s top and bottom) and the
     * hint's doesn't; the icon is centred on the clip's line, [icon] px; the highest is the clip's tallest letters or the icon's top,
     * the lowest the hint's tails, and the middle halfway from the clip's x-height top to the hint's baseline.
     */
    private fun clipPair(clipSize: Float, icon: Int, hint: android.graphics.Paint.FontMetricsInt, clip: android.graphics.Paint.FontMetricsInt): Triple<Float, Float, Float> {
        val clipHeight = clip.bottom - clip.top
        val highest = minOf(-clip.top - clipSize * StripFit.TALL, clipIconTop(-clip.top.toFloat(), clipSize, icon))
        val lowest = clipHeight - hint.ascent + clipHintText.textSize * StripFit.DESCENT
        val middle = (-clip.top - clipSize * StripFit.X_HEIGHT + clipHeight - hint.ascent) / 2
        return Triple(highest, lowest, middle)
    }

    private fun capitalHeight() = arrowSize() + 2 * dp(CAPITAL_ARROW_IN)

    /**
     * The arrow's height, in px: [CAPITAL_TO_CAPS] of the words' capitals, at every Bar text size. Next to the words, it looks as it
     * did before TitanKeys fixed its own sizes (owner, 2026-11-13: "the auto cap icon should be smaller like how it was like in the
     * old one before the resize. And scales with the bar element size"): then a 13 dp chip's arrow, about 13.7 dp, beside words the
     * phone's font size made about 30 dp.
     */
    private fun arrowSize() = wordPixels() * StripFit.CAPITALS * CAPITAL_TO_CAPS

    /** The width of the arrow's place at the left of the bar. */
    private fun capitalWidth() = capitalHeight() - 2 * dp(CAPITAL_ARROW_IN) + 2 * dp(CAPITAL_SIDE_IN)

    /**
     * Puts the arrow's place in [capitalBox] and gives the arrow's size and line width in pixels. While an idle game plays with the
     * arrow, the game draws it.
     */
    /**
     * Where Shift's automatic arrow goes. [corner]: small in the corner whatever the words, as beside the language mark,
     * [after] px further right (past a mark that's small there too).
     */
    private fun placeCapital(corner: Boolean = false, after: Float = 0f): Pair<Float, Float> {
        val height = capitalHeight()
        val arrow = height - 2 * dp(CAPITAL_ARROW_IN)
        val width = capitalWidth()
        // In as far as the chips, its middle a little over the bar's line ([CAPITAL_LIFT]), rising only if the arrow itself would
        // reach under the floor.
        val left = chipSide.toFloat()
        val top = minOf(line - wordPixels() * CAPITAL_LIFT - height / 2, floor - height / 2 - arrow / 2 - dp(1))
        capitalBox.set(left, top, left + width, top + height)
        // The left word, as drawn: if its text would reach under the chip, the chip goes small into the corner.
        val word = wordViews.filter { it.visibility == VISIBLE && it.text.isNotEmpty() && it.layout != null }.minByOrNull { it.left }
        val textLeft = word?.let { it.left + it.totalPaddingLeft + it.layout.getLineLeft(0) - it.scrollX }
        val small = corner || textLeft != null && textLeft < capitalBox.right + dp(CAPITAL_CLEAR)
        if (small) {
            val scale = CAPITAL_SMALL
            val x = side.toFloat() / 2 + dp(2) + after
            capitalBox.set(x, dp(4).toFloat(), x + width * scale, dp(4) + height * scale)
        }
        val cornerScale = capitalBox.height() / height
        return arrow * cornerScale to TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, CAPITAL_LINE, resources.displayMetrics) * cornerScale
    }

    private fun drawAutoCapital(canvas: Canvas) {
        if (!autoCapital || !showSuggestions || idle?.glyphs?.any { it.arrow } == true) return
        // Beside the language mark, which is what types, the arrow is small and muted (owner, 2026-11-17): above the mark over
        // Q, like a superscript, or after it when it's small in the corner too.
        val withMark = markShows()
        val after = if (withMark && markIsSmall()) {
            pickerText.textSize = wordPixels()
            pickerText.measureText(inputMark) * INPUT_MARK_SMALL + dp(3)
        } else 0f
        val (size, line) = placeCapital(corner = withMark, after = after)
        capitalPaint.color = look.accent
        if (withMark) capitalPaint.alpha = CAPITAL_MUTED
        // The shift arrow, where Shift's chip would be, without the chip's outline: a head as wide as it is tall at the top, on a stem half as wide.
        val x = capitalBox.centerX() - size / 2
        val y = capitalBox.centerY() - size / 2
        capitalPaint.strokeWidth = line
        capitalArrow.reset()
        capitalArrow.moveTo(x + size / 2, y)
        capitalArrow.lineTo(x + size, y + size * .52f)
        capitalArrow.lineTo(x + size * .73f, y + size * .52f)
        capitalArrow.lineTo(x + size * .73f, y + size)
        capitalArrow.lineTo(x + size * .27f, y + size)
        capitalArrow.lineTo(x + size * .27f, y + size * .52f)
        capitalArrow.lineTo(x, y + size * .52f)
        capitalArrow.close()
        canvas.drawPath(capitalArrow, capitalPaint)
    }

    /** The word of the open menu, drawn small above its buttons. */
    private var menuWord: String? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }
    private val menuWordPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = android.graphics.Paint.Align.CENTER
    }

    private fun drawMenuWord(canvas: Canvas) {
        // The word now sits on the left, in the row, over the columns that pick nothing.
        if (!MENU_WORD_ABOVE) return
        val word = menuWord ?: return
        if (noticeRow.visibility != VISIBLE) return
        menuWordPaint.typeface = typeface
        menuWordPaint.color = look.muted
        menuWordPaint.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, MENU_WORD_SIZE, resources.displayMetrics)
        val text = context.getString(R.string.strip_menu_word, word)
        canvas.drawText(text, width / 2f, dp(MENU_WORD_TOP) - menuWordPaint.ascent(), menuWordPaint)
    }

    override fun dispatchDraw(canvas: Canvas) {
        super.dispatchDraw(canvas)
        drawLit(canvas)
        drawSelected(canvas)
        drawMenuWord(canvas)
        drawMenu(canvas)
        drawPicker(canvas)
        choiceRowLog?.let { log ->
            val shown = (notice as? Notice.Picker)?.takeIf { noticeRow.visibility == VISIBLE && it.mark.isNotEmpty() }
            val row = if (shown != null) BarLog.choiceRow(shown.lead.isNotEmpty(), shown.items, shown.columns)
            else "plain " + wordViews.joinToString(" | ") { view ->
                if (view.visibility == VISIBLE) view.text.ifEmpty { "-" } else "-"
            }
            log(row)
        }
        drawAutoCapital(canvas)
        drawInputMark(canvas)
        idle?.let { drawIdle(canvas, it) }
        drawDemoFinger(canvas)
        if (!gesture.busy) return
        val scale = if (GuideMotion.enabled) ValueAnimator.getDurationScale() else 0f
        val more = gesture.advance(SystemClock.uptimeMillis(), scale)
        if (gesture.busy) drawing.draw(canvas, gesture, side.toFloat(), (width - side).toFloat(), barHeight, look, line, wordFoot(), wordPixels())
        if (more) postInvalidateOnAnimation()
    }

    /**
     * The column of the word menu's button that a resting finger hovers, or -1: see [MenuKeys.hovered]. Its pill shows the action
     * that the button does now, so after a press it shows the next step's, in place.
     */
    var menuMark = -1
        set(value) {
            if (field == value) return
            field = value
            render()
            invalidate()
        }

    /** The key column a resting finger marks in the picker, or -1: its item shows in a pill, as the word menu's button does. */
    var pickerMark = -1
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val pickerText = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)

    /**
     * The picker (docs/languages.md, "Accents and the picker on the bar"): each item centred over its keys on the bar's line, in
     * the words' size and font. The marked one sits in an accent pill, as the word menu's hovered button does, and the one in use
     * is in the accent. Nothing comes near the screen's rounded corners: an item keeps to its keys, which do.
     */
    private fun drawPicker(canvas: Canvas) {
        val picker = notice as? Notice.Picker ?: return
        if (noticeRow.visibility != VISIBLE || width == 0) return
        pickerText.typeface = typeface
        pickerText.textSize = wordPixels()
        val baseline = StripFit.baseline(line, pickerText.textSize, floor)
        val pillHeight = minOf(dp(MENU_PILL_DP).toFloat(), StripFit.around(line, barHeight.toFloat(), inside))
        // The input method's mark over Q, in the accent, and P's cue when there are more choices: each kept to its key.
        if (picker.mark.isNotEmpty() && inputMark.isNotEmpty()) {
            // The choices can outlive a method change. Q uses the same current label as the idle bar.
            pickerText.color = look.accent
            drawOnKey(canvas, inputMark, ChineseRow.MARK, baseline + StripFit.markOffset(width))
        }
        if (picker.more) {
            // Orange while a code is typed: Shift opens the bigger menu.
            pickerText.color = if (picker.lead.isNotEmpty()) look.accent else look.muted
            drawOnKey(canvas, ChineseRow.MORE_CUE, ChineseRow.MORE, baseline)
        }
        if (picker.back) {
            val iconSize = dp(MENU_ICON_DP)
            val (left, right) = menuColumn(MenuKeys.BACK)
            val centre = (left + right) / 2
            val top = minOf(line - iconSize / 2f, height - inside - iconSize)
            drawIcon(canvas, icon(Action.Close), centre, backIconTop(centre, top, iconSize), iconSize, 1f, 0f, 255, look.ink, 1f)
        }
        // With four languages the switcher starts at Q (owner, 2026-11-22), where an item reaches the screen's left corner. Every
        // item's pill and room draw in by the same amount, so all the highlights stay the same evenly shaped pill, each centred
        // over its keys (owner, 2026-11-20: "the hover button effect of each has to be identical"; 2026-11-22: "trim all pills
        // equally", "just shape the pill around the curve as much as possible"). The amount is just enough that the outermost
        // pill's round end, not its square box, clears the corner's curve at every height it covers, and its text clears the
        // words' (the bar's corner rule). Measuring the box drew every pill in further than the curve needs.
        val spans = picker.items.indices.mapNotNull { index ->
            picker.columns.getOrNull(index)?.let { menuColumn(it.first).first to menuColumn(it.last).second }
        }
        val outerLeft = spans.minOfOrNull { it.first } ?: 0f
        val outerRight = spans.maxOfOrNull { it.second } ?: width.toFloat()
        val reach = roundEndReach(line - pillHeight / 2, pillHeight)
        val clear = maxOf(dp(2).toFloat(), reach - outerLeft, outerRight - (width - reach),
            side - outerLeft, outerRight - (width - side))
        // Never so far in that the narrowest item's pill can't hold the widest label at the words' size, with room either side
        // (owner, 2026-11-21: "bugged now with the language selection bar with the font sizes").
        val narrowest = spans.minOfOrNull { it.second - it.first } ?: width.toFloat()
        val widest = picker.items.maxOfOrNull { pickerText.measureText(it) } ?: 0f
        val inset = minOf(clear, maxOf(dp(2).toFloat(), (narrowest - widest - 2 * dp(PICKER_PAD_DP)) / 2))
        for ((index, item) in picker.items.withIndex()) {
            val columns = picker.columns.getOrNull(index) ?: continue
            val left = menuColumn(columns.first).first + inset
            val right = menuColumn(columns.last).second - inset
            val marked = pickerMark in columns
            if (marked) {
                menuBox.set(left, line - pillHeight / 2, right, line + pillHeight / 2)
                menuPaint.color = GuideMotion.faded(look.accent, MENU_PILL_ALPHA)
                canvas.drawRoundRect(menuBox, pillHeight / 2, pillHeight / 2, menuPaint)
            }
            pickerText.color = if (marked || index == picker.current) look.accent else look.ink
            // A long item shrinks to its pill.
            val room = right - left
            val width = pickerText.measureText(item)
            val scale = if (width > room && width > 0f) room / width else 1f
            canvas.save()
            canvas.scale(scale, scale, (left + right) / 2, baseline)
            canvas.drawText(item, (left + right) / 2 - width / 2, baseline, pickerText)
            canvas.restore()
        }
    }

    /**
     * The least a pill of [height] whose top is at [top] must keep from the screen's side, so its round end clears the rounded
     * corner ([sideFor]) at every height it covers: at each height, the corner's inset less how far the round end curves away
     * from the pill's flat end there.
     */
    private fun roundEndReach(top: Float, height: Float): Float {
        val radius = height / 2
        val middle = top + radius
        var reach = 0f
        val steps = 24
        for (step in 0..steps) {
            val y = top + height * step / steps
            val dy = y - middle
            val curve = radius - kotlin.math.sqrt(maxOf(0f, radius * radius - dy * dy))
            reach = maxOf(reach, sideFor(barHeight - y) - curve)
        }
        return reach
    }

    /** [text] centred over key [column] on the bar's line, shrunk to the key, in [pickerText]'s colour. */
    private fun drawOnKey(canvas: Canvas, text: String, column: Int, baseline: Float) {
        val left = maxOf(menuColumn(column).first, side.toFloat())
        val right = minOf(menuColumn(column).second, (width - side).toFloat())
        val room = right - left - dp(4)
        val textWidth = pickerText.measureText(text)
        val scale = if (textWidth > room && textWidth > 0f) room / textWidth else 1f
        canvas.save()
        canvas.scale(scale, scale, (left + right) / 2, baseline)
        canvas.drawText(text, (left + right) / 2 - textWidth / 2, baseline, pickerText)
        canvas.restore()
    }

    /** A touch on the screen that picks one of the picker's items: its place in the items. Set by the keyboard. */
    var pickerTap: ((Int) -> Unit)? = null
    /** A touch on the more cue at P: the keyboard opens the bigger menu of choices. */
    var moreTap: (() -> Unit)? = null

    /** A touch on the switcher's Back arrow at P. */
    var pickerBackTap: (() -> Unit)? = null

    /** The controls drawn over P, kept distinct so a changed row cannot turn a pending tap into another action. */
    private val moreTouched = -2
    private val backTouched = -3

    private fun pickerTargetAt(x: Float): Int {
        val picker = notice as? Notice.Picker ?: return -1
        if (picker.back && x >= menuColumn(MenuKeys.BACK).first) return backTouched
        if (picker.more && x >= menuColumn(ChineseRow.MORE).first) return moreTouched
        return pickerItemAt(x)
    }

    /**
     * The input method's mark over Q (耶, 粵, あ, ES) whenever one that isn't English types, the idle bar included (owner,
     * 2026-11-17). Empty for English. With choices on the bar their own notice draws it.
     */
    var inputMark = ""
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    /**
     * The mark on the idle bar, in the accent over Q, as the choices' row has it. A word whose text would reach under it pushes
     * it small into the corner, as Shift's arrow goes.
     */
    private fun drawInputMark(canvas: Canvas) {
        markRight = -1f
        markBottom = Float.POSITIVE_INFINITY
        if (!markShows()) return
        pickerText.typeface = typeface
        pickerText.textSize = wordPixels()
        pickerText.color = look.accent
        if (markIsSmall()) {
            canvas.save()
            val x = side.toFloat() / 2 + dp(2)
            val y = dp(4) + StripFit.markOffset(width)
            canvas.scale(INPUT_MARK_SMALL, INPUT_MARK_SMALL, x, y)
            canvas.drawText(inputMark, x, y - pickerText.ascent(), pickerText)
            canvas.restore()
            // The corner mark can still switch methods. Keep its target above the word's line.
            markRight = minOf(menuColumn(ChineseRow.MARK).second, x + pickerText.measureText(inputMark) * INPUT_MARK_SMALL + dp(5))
            markBottom = minOf(line, dp(9) + (pickerText.descent() - pickerText.ascent()) * INPUT_MARK_SMALL)
            return
        }
        val baseline = StripFit.baseline(line, pickerText.textSize, floor) + StripFit.markOffset(width)
        drawOnKey(canvas, inputMark, ChineseRow.MARK, baseline)
        markRight = menuColumn(ChineseRow.MARK).second
    }

    /**
     * Whether the idle bar shows the mark: not under a notice, the idle game or a modifier's bar. The Shift that a sentence
     * start turns on leaves it where it is, its arrow small above it (owner, 2026-11-17).
     */
    private fun markShows() = inputMark.isNotEmpty() && notice == null && idle == null && width > 0 &&
        (modifiers == null || autoCapital)

    /** A word whose text would reach under Q sends the mark small into the corner. */
    private fun markIsSmall(): Boolean {
        val word = wordViews.filter { it.visibility == VISIBLE && it.text.isNotEmpty() && it.layout != null }.minByOrNull { it.left }
        val textLeft = word?.let { it.left + it.totalPaddingLeft + it.layout.getLineLeft(0) - it.scrollX } ?: return false
        return textLeft < minOf(menuColumn(ChineseRow.MARK).second, (width - side).toFloat()) + dp(4)
    }

    /** A touch on the mark over Q: the keyboard switches input method within the language. */
    var markTap: (() -> Unit)? = null

    /** The right edge of the mark drawn over Q, while it is; -1 when it isn't. */
    private var markRight = -1f
    private var markBottom = Float.POSITIVE_INFINITY

    /** The mark over Q remains tappable when a long word pushes it into the corner. */
    private fun hitsMark(x: Float, y: Float, slop: Int = 0): Boolean {
        if (notice == null) return markShows() && markRight > 0 && x <= markRight + slop && y < markBottom
        val shown = notice as? Notice.Picker ?: return false
        return shown.mark.isNotEmpty() && inputMark.isNotEmpty() && x <= menuColumn(ChineseRow.MARK).second + slop
    }
    private var markTouched = false

    /** The picker's item under [x], or -1. */
    private fun pickerItemAt(x: Float): Int {
        val picker = notice as? Notice.Picker ?: return -1
        return Picker.itemAt(x, picker.columns, picker.items.size, ::menuColumn)
    }

    private val codeText = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val codeBox = android.graphics.RectF()

    /**
     * The code being typed, on a thin line just above the bar's left edge, over the app (docs/languages.md, "Chinese on the
     * bar"): muted, on the bar's black, as wide as the code. It's drawn in the see-through effects layer, so the app never
     * resizes; only while a code is typed. A long code shrinks to the bar's width.
     */
    private fun drawCodeLine(canvas: Canvas, layer: android.view.View) {
        val picker = notice as? Notice.Picker
        val lead = picker?.lead.orEmpty().takeIf { picker != null && noticeRow.visibility == VISIBLE }.orEmpty()
        val next = nextKey.takeIf { showSuggestions }.orEmpty()
        if (lead.isEmpty() && next.isEmpty()) {
            bubbleWords?.let { drawBubble(canvas, layer, it) }
            return
        }
        if (!isShown) return
        getLocationInWindow(stripAt)
        layer.getLocationInWindow(layerAt)
        val x = (stripAt[0] - layerAt[0]).toFloat()
        val y = (stripAt[1] - layerAt[1]).toFloat()
        codeText.typeface = typeface
        // The bar's own size, at full brightness, to read at a glance (owner, 2026-11-17).
        codeText.textSize = wordPixels()
        val height = dp(CODE_LINE_DP).toFloat()
        val pad = dp(CODE_PAD_DP).toFloat()
        val inset = maxOf(menuColumn(0).first, side.toFloat())
        val left = x + inset
        val most = width - 2 * inset - 2 * pad
        val leadWidth = codeText.measureText(lead)
        // The preview stands apart from what's typed (owner, 2026-11-17: "it needs to be visually different"): a small gap.
        val gap = if (lead.isNotEmpty() && next.isNotEmpty()) dp(NEXT_KEY_GAP_DP).toFloat() else 0f
        val nextWidth = codeText.measureText(next)
        val textWidth = leadWidth + gap + nextWidth
        val scale = if (textWidth > most && textWidth > 0f) most / textWidth else 1f
        val radius = dp(CODE_RADIUS_DP).toFloat()
        // On its own over the app: black, with a soft orange glow around it (owner, 2026-11-17: "I think the glow acc looks
        // nice so we can keep that in place of linked tab").
        val above = y - height - dp(CODE_GAP_DP)
        codeBox.set(left, above, left + textWidth * scale + 2 * pad, above + height)
        menuPaint.color = look.paper or (0xFF shl 24)
        // The glow says a code is typed: with only a preview, the frame stays and the glow is off.
        if (lead.isNotEmpty()) menuPaint.setShadowLayer(dp(CODE_GLOW_DP).toFloat(), 0f, 0f, GuideMotion.faded(look.accent, CODE_GLOW_ALPHA))
        canvas.drawRoundRect(codeBox, radius, radius, menuPaint)
        menuPaint.clearShadowLayer()
        val top = codeBox.top
        codeText.color = look.ink
        val baseline = top + height / 2 - (codeText.ascent() + codeText.descent()) / 2
        canvas.save()
        canvas.scale(scale, scale, left + pad, baseline)
        canvas.drawText(lead, left + pad, baseline, codeText)
        if (next.isNotEmpty()) {
            // Light grey, not the typed code's white, with a thin dotted underline: a preview, never a typed key. It reads clearly
            // on black (#153, owner 2026-12-01: option A; the old 45% grey was about 1.9 to 1, too dark to read).
            val at = left + pad + leadWidth + gap
            codeText.color = NEXT_KEY_COLOUR
            canvas.drawText(next, at, baseline, codeText)
            nextKeyLine.color = codeText.color
            nextKeyLine.strokeWidth = dp(1).toFloat().coerceAtLeast(1f)
            nextKeyLine.pathEffect = android.graphics.DashPathEffect(floatArrayOf(dp(2).toFloat(), dp(2).toFloat()), 0f)
            val under = baseline + codeText.descent() / 2
            canvas.drawLine(at, under, at + nextWidth, under, nextKeyLine)
        }
        canvas.restore()
    }

    /**
     * The notice bubble (#174), in the code line's place: the bar's black, the words in the bar's notice size and the accent
     * colour, centred in the bubble and the bubble centred over the bar (owner, 2026-12-02), so it reads as TitanKeys' own note and
     * not as typing. Long words shrink to the bar's width. Around it a soft accent glow that breathes slowly while it's up, and
     * the whole fades in as it comes and out as it goes (owner, same day). Cheap: a few antialiased rounded rectangles, redrawn
     * about [BUBBLE_FRAME_MS] apart only while it shows or fades.
     */
    private fun drawBubble(canvas: Canvas, layer: android.view.View, words: String) {
        if (!isShown) return
        val now = SystemClock.uptimeMillis()
        val fade = if (bubble != null) ((now - bubbleSince).toFloat() / BUBBLE_FADE_MS).coerceIn(0f, 1f)
            else 1f - ((now - bubbleGone).toFloat() / BUBBLE_FADE_MS).coerceIn(0f, 1f)
        if (bubble == null && fade <= 0f) {
            bubbleWords = null
            return
        }
        // About a breath every few seconds: the glow swings gently between [GLOW_LOW] and full, for [BUBBLE_BREATHS] breaths,
        // then holds still where a breath ends, with no more redraws, as the bubble may stay up for minutes. Fading in or out
        // redraws too, until it's done.
        val breathing = (now - bubbleSince).coerceAtMost((BUBBLE_BREATHS * BUBBLE_BREATH_MS).toLong())
        val breath = GLOW_LOW + (1f - GLOW_LOW) * (0.5f + 0.5f * kotlin.math.sin(2 * Math.PI * breathing / BUBBLE_BREATH_MS).toFloat())
        val moving = bubble == null || fade < 1f || now - bubbleSince < BUBBLE_BREATHS * BUBBLE_BREATH_MS
        if (moving) layer.postInvalidateDelayed(BUBBLE_FRAME_MS)
        getLocationInWindow(stripAt)
        layer.getLocationInWindow(layerAt)
        val x = (stripAt[0] - layerAt[0]).toFloat()
        val y = (stripAt[1] - layerAt[1]).toFloat()
        codeText.typeface = typeface
        codeText.textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, NOTICE_SIZE, resources.displayMetrics)
        val height = dp(CODE_LINE_DP).toFloat()
        val pad = dp(CODE_PAD_DP).toFloat()
        val inset = maxOf(menuColumn(0).first, side.toFloat())
        val most = width - 2 * inset - 2 * pad
        val textWidth = codeText.measureText(words)
        val scale = if (textWidth > most && textWidth > 0f) most / textWidth else 1f
        val left = x + (width - (textWidth * scale + 2 * pad)) / 2
        val radius = dp(CODE_RADIUS_DP).toFloat()
        val above = y - height - dp(CODE_GAP_DP)
        codeBox.set(left, above, left + textWidth * scale + 2 * pad, above + height)
        // The glow: rings growing outward, each fainter, all in the accent, under the bubble.
        val step = dp(2).toFloat()
        for (ring in GLOW_RINGS downTo 1) {
            val spread = ring * step
            val strength = GLOW_ALPHA * (1f - (ring - 1f) / GLOW_RINGS) * breath * fade
            glowPaint.color = (look.accent and 0xFFFFFF) or ((255 * strength).toInt().coerceIn(0, 255) shl 24)
            glowBox.set(codeBox.left - spread, codeBox.top - spread, codeBox.right + spread, codeBox.bottom + spread)
            canvas.drawRoundRect(glowBox, radius + spread, radius + spread, glowPaint)
        }
        menuPaint.color = (look.paper and 0xFFFFFF) or ((255 * fade).toInt() shl 24)
        canvas.drawRoundRect(codeBox, radius, radius, menuPaint)
        codeText.color = (look.accent and 0xFFFFFF) or ((255 * fade).toInt() shl 24)
        val baseline = codeBox.top + height / 2 - (codeText.ascent() + codeText.descent()) / 2
        val centre = codeBox.centerX()
        canvas.save()
        canvas.scale(scale, scale, centre, baseline)
        codeText.textAlign = Paint.Align.CENTER
        canvas.drawText(words, centre, baseline, codeText)
        codeText.textAlign = Paint.Align.LEFT
        canvas.restore()
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glowBox = android.graphics.RectF()

    /** The buttons that a notice shows, from the left. */
    fun noticeActions(shown: Notice?): List<Action> = when (shown) {
        is Notice.Menu -> listOfNotNull(shown.first, shown.second, Action.Close)
        Notice.TeamsEgg, is Notice.Line, is Notice.Picker, null -> emptyList()
    }

    private fun label(action: Action) = when (action) {
        Action.Save -> R.string.strip_save
        Action.Unsave -> R.string.strip_unsave
        Action.Favourite -> R.string.strip_favourite
        Action.Favourited -> R.string.strip_favourited
        Action.Unfavourite -> R.string.strip_unfavourite
        Action.Block -> R.string.strip_block
        Action.Unblock -> R.string.strip_unblock
        Action.Close -> R.string.strip_back
        Action.OpenSelected -> R.string.strip_back
    }

    /** The label and buttons of a notice: a word's menu, which is drawn on the bar, or the Teams egg. */
    private fun showNotice(shown: Notice?) {
        noticeRow.visibility = if (shown != null) VISIBLE else GONE
        val menu = shown as? Notice.Menu
        // A word's menu is drawn on the bar itself, over the key columns: see [drawMenu]. The row stays, empty, to keep the bar's
        // height and to take a touch beside the buttons. Elsewhere a notice is its line and its buttons, as before.
        noticeRow.setPadding(0, 0, 0, 0)
        menuSpace.visibility = GONE
        (noticeLabel.layoutParams as LayoutParams).let { params ->
            if (params.weight != 1f) {
                params.weight = 1f
                noticeLabel.layoutParams = params
            }
        }
        noticeLabel.gravity = Gravity.CENTER_VERTICAL or if (shown == Notice.TeamsEgg) Gravity.CENTER_HORIZONTAL else Gravity.START
        noticeLabel.text = when (shown) {
            is Notice.Menu -> ""
            Notice.TeamsEgg -> context.getString(R.string.strip_teams_egg)
            is Notice.Line -> shown.text
            // The picker draws itself over the key columns: see [drawPicker].
            is Notice.Picker -> ""
            null -> ""
        }
        noticeLabel.contentDescription = if (shown is Notice.Picker) shown.items.joinToString(", ") else if (menu == null) null else
            context.getString(R.string.strip_menu_word, menu.word) + ": " + menuSlots(menu).filterNotNull().joinToString(", ") { context.getString(label(it)) }
        noticeLabel.setTextColor(look.ink)
        centreLetters(noticeLabel)
        val actions = if (menu != null) emptyList() else noticeActions(shown)
        for ((index, button) in noticeButtons.withIndex()) {
            val action = actions.getOrNull(index)
            button.visibility = if (action != null) VISIBLE else GONE
            if (action == null) continue
            button.foreground = null
            button.background = null
            button.setCompoundDrawablesRelative(null, null, null, null)
            button.contentDescription = null
            button.setTextColor(if (action == Action.Close) look.muted else look.accent)
            button.text = context.getString(label(action))
            button.setPadding(dp(14), 0, dp(14), 0)
            centreLetters(button)
            button.setOnClickListener { act(action) }
        }
        // As the menu opens its buttons move in from the right, to their keys.
        // The word's case can change with its step (#136: it shows the case each step keeps it in): still the same word.
        if (menu != null && !menu.word.equals(shownMenu, ignoreCase = true)) {
            menuIn?.cancel()
            menuShown = if (GuideMotion.enabled) 0f else 1f
            if (GuideMotion.enabled) menuIn = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = MENU_SLIDE_MILLIS
                addUpdateListener {
                    menuShown = it.animatedValue as Float
                    invalidate()
                }
                start()
            }
        }
        if (menu == null) {
            pillShown = -1
            menuWordCentre = Float.NaN
            scene = null
            sceneNotice = null
            previewButton = null
            slotIcons.fill(null)
            effects?.invalidate()
        } else {
            // A new word gets a new place and a new scene, and its icons come as they are; a new step changes them gently, and its
            // effect plays in the scene: see [drawMenu].
            val opened = !menu.word.equals(shownMenu, ignoreCase = true)
            if (opened) {
                menuWordCentre = Float.NaN
                scene = null
                previewButton = null
            }
            val now = SystemClock.uptimeMillis()
            val buttons = MenuKeys.choices(menu.step).let { arrayOf(it.i, it.o) }
            for (index in 0..1) {
                if (!opened && slotIcons[index] != buttons[index]) {
                    slotFrom[index] = slotIcons[index]
                    slotChanged[index] = now
                } else if (opened) slotChanged[index] = 0L
                slotIcons[index] = buttons[index]
            }
        }
        shownMenu = menu?.word
        invalidate()
    }

    private var menuIn: ValueAnimator? = null

    /** The menu's buttons, over I's, O's and P's columns. Blocked's O has nothing. */
    private fun menuSlots(menu: Notice.Menu): List<Action?> = listOf(menu.first, menu.second, Action.Close)

    /** The left and right of a key column on this bar, in its own pixels: the Sym panel's columns. See [MenuKeys.slot]. */
    private fun menuColumn(column: Int) = MenuKeys.slot(width.toFloat(), column)

    private val menuPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val menuWordText = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val pillText = android.text.TextPaint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    private val menuBox = android.graphics.RectF()

    /** A value that glides to where it is going, for the pill's ends and the word's centre. NaN is nowhere: it jumps there. */
    private class Ease {
        private var from = Float.NaN
        private var to = Float.NaN
        private var start = 0L

        fun jump(value: Float) {
            from = value
            to = value
        }

        /** The value at [now], gliding over [millis] to [target] from wherever it was when the target changed. */
        fun at(target: Float, now: Long, millis: Long): Float {
            if (target != to) {
                from = if (to.isNaN() || millis == 0L) target else value(now, millis)
                to = target
                start = now
            }
            return value(now, millis)
        }

        private fun value(now: Long, millis: Long): Float {
            if (from.isNaN() || millis == 0L) return to
            val t = ((now - start).toFloat() / millis).coerceIn(0f, 1f)
            val eased = 1f - (1f - t) * (1f - t)
            return from + (to - from) * eased
        }

        fun moving(now: Long, millis: Long) = !from.isNaN() && from != to && now - start < millis
    }

    /**
     * The word's menu, drawn on the bar (the owner's design, 2026-11-12, and the approved ladder v4, 2026-11-13). The word sits
     * centred in the room left of the buttons, placed once as the menu opens: it never moves, though an effect may squash, pop or
     * dip it. An icon sits over each button's key. A finger hovering I's or O's button stretches its orange tile left into a pill
     * that holds the action's name; the pill covers the buttons to its left, and slides over the end of a long word, which fades
     * under its leading edge. Back has no pill. While the finger rests, the word shows in grey what the press will do; the press
     * makes it real with its effect, which [MenuScene] plays, drawing the word here and what rises above it in [effects].
     * Nothing comes near the screen's rounded corners.
     */
    private fun drawMenu(canvas: Canvas) {
        val menu = notice as? Notice.Menu ?: return
        if (noticeRow.visibility != VISIBLE || width == 0) return
        val now = SystemClock.uptimeMillis()
        val glide = if (GuideMotion.enabled) MENU_GLIDE_MILLIS else 0L
        val height = barHeight.toFloat()
        // The menu's dp grow with Bar text size, as the words do; the bar keeps its height.
        val density = resources.displayMetrics.density
        // The real keys' left edge, as calibrated: the word keeps over the keys, as the buttons do.
        val keySide = MenuKeys.slot(width.toFloat(), 0).first
        val icon = dp(MENU_ICON_DP)
        val slots = menuSlots(menu)
        var more = false
        // The pill shows the action that the hovered button does now. After a press under a finger that stays, it shows the
        // next step's action in place, at once: no shrinking and growing again.
        val hovered = menuMark.takeIf { MenuKeys.pills(it, menu.step) } ?: -1
        if (hovered >= 0) {
            val action = slots[hovered - MenuKeys.UP]
            if (hovered == pillShown && action != pillAction) pillSnap = true
            pillShown = hovered
            pillAction = action
        }
        val open = pillOpen.at(if (hovered >= 0) 1f else 0f, now, glide)
        if (open <= 0f) pillShown = -1
        // Ink's font, in its own medium weight, as Ink's headings use it: no faked bold.
        pillText.typeface = boldTypeface
        pillText.textSize = wordPixels() * MENU_PILL_TEXT
        // The pill's middle is on the bar's line, and it grows with Bar text size only as far as fits round the line inside the
        // bar, which doesn't grow: about 32 dp, where its icon and its name still fit at Bigger.
        val pillHeight = minOf(dp(MENU_PILL_DP).toFloat(), StripFit.around(line, height, inside))
        var pill: Pair<Float, Float>? = null
        val action = pillAction.takeIf { pillShown >= 0 }
        if (action != null) {
            val name = context.getString(label(action))
            val (left, right) = MenuKeys.pill(width.toFloat(), pillShown, pillText.measureText(name), icon.toFloat(),
                dp(MENU_PILL_LEFT).toFloat(), dp(MENU_PILL_GAP).toFloat(), dp(MENU_PILL_RIGHT).toFloat())
            if (pillSnap) {
                pillLeft.jump(left)
                pillRight.jump(right)
                pillSnap = false
            }
            // The pill grows out of its icon's own tile, and shrinks back into it.
            val shownRight = pillRight.at(right, now, glide)
            val tile = shownRight - icon - 2f * dp(MENU_PILL_RIGHT)
            pill = tile + (pillLeft.at(left, now, glide) - tile) * open to shownRight
        } else {
            pillLeft.jump(Float.NaN)
            pillRight.jump(Float.NaN)
        }
        // The word, placed once in the room left of the buttons, in Inter Bold at 20 dp, ending before the widest pill the menu can
        // show, on any rung under either button, so no pill ever covers it. A long word loses its middle to fit.
        menuWordText.typeface = bestTypeface
        menuWordText.textSize = MenuScene.FONT_DP * density
        // On the bar's line, as the words are. Its lowest point is its tails, or the guide's light under it when it has it.
        val baseline = StripFit.baseline(line, menuWordText.textSize, floor)
        val lit = litIndex >= 0 && menu.word.equals(litWord, ignoreCase = true)
        val wordFoot = navigationInset + height - (baseline + maxOf(menuWordText.descent(), if (lit) (LIT_GAP_DP + LIT_DP) * density else 0f))
        val wordLeft = maxOf(side.toFloat(), keySide, corners.clearInset(wordFoot, edge).toFloat())
        val wordRight = MenuKeys.wordRight(width.toFloat(), dp(MENU_WORD_GAP).toFloat())
        val wordEnd = MenuKeys.wordEnd(width.toFloat(), dp(MENU_WORD_GAP).toFloat(), { pillText.measureText(context.getString(label(it.action))) },
            icon.toFloat(), dp(MENU_PILL_LEFT).toFloat(), dp(MENU_PILL_GAP).toFloat(), dp(MENU_PILL_RIGHT).toFloat())
        val text = MenuKeys.shorten(menu.word) { menuCanvas.measure(it) * density <= (wordEnd - wordLeft).coerceAtLeast(0f) }
        val textWidth = menuCanvas.measure(text) * density
        if (menuWordCentre.isNaN()) menuWordCentre = MenuKeys.wordCentre(wordLeft, wordRight, wordEnd, textWidth)
        val textLeft = menuWordCentre - textWidth / 2
        val shown = scene?.takeIf { it.word == text } ?: MenuScene(text, MenuScene.WordLayout.of(text, menuCanvas.top(text)) { menuCanvas.measure(it) },
            menuWordCentre / density, baseline / density, menu.step).also {
            scene = it
            sceneNotice = menu
            frameAt = now
        }
        shown.cx = menuWordCentre / density
        // The bar in the scene's dp, which grow with Bar text size while the bar doesn't: falling pieces fade where it really ends.
        shown.bar = height / density
        shown.reducedMotion = !GuideMotion.enabled
        shown.palette = palette()
        shown.onHaptic = { button, label -> if (label == MenuScene.PRESS) menuPress() else menuBeat(button) }
        // The button under the resting finger, whose press the grey preview shows.
        val under = if (hovered < 0) null else MenuKeys.choices(menu.step).let { if (hovered == MenuKeys.UP) it.i else it.o }
        // A press plays its effect once; a menu read again only shows where the word stands. The press keeps the preview it took
        // over, and the next step's preview waits for the finger to move.
        if (sceneNotice !== menu) {
            val pressed = menu.pressed
            if (pressed != null && MenuScene.next(pressed) == menu.step && shown.rung != menu.step) {
                shown.press(pressed)
                previewButton = under
            } else if (shown.rung != menu.step) shown.setLook(menu.step)
            sceneNotice = menu
        }
        if (under != previewButton) {
            if (under != null) shown.hover(under) else shown.unhover()
            previewButton = under
        }
        val dt = ((now - frameAt) / 1000f).coerceIn(0f, MAX_FRAME_SECONDS)
        frameAt = now
        if (dt > 0f) shown.step(dt)
        canvas.save()
        canvas.scale(density, density)
        menuCanvas.canvas = canvas
        shown.paintWord(menuCanvas)
        canvas.restore()
        // The guide's light stays under its word through the word's menu, under the pill: see [lit].
        if (lit) underline(canvas, textLeft, textLeft + textWidth, baseline)
        effects?.invalidate()
        // The pill, under its icon, with the action's name. It covers the buttons it slides over, never the word: see [MenuKeys.wordEnd].
        val spent = action == Action.Favourited
        if (pill != null && action != null) {
            menuBox.set(pill.first, line - pillHeight / 2, pill.second, line + pillHeight / 2)
            menuPaint.color = GuideMotion.faded(look.accent, (if (spent) MENU_SPENT_PILL_ALPHA else MENU_PILL_ALPHA) * open)
            canvas.drawRoundRect(menuBox, pillHeight / 2, pillHeight / 2, menuPaint)
            canvas.save()
            canvas.clipRect(menuBox)
            pillText.color = GuideMotion.faded(look.accent, (if (spent) MENU_SPENT_ALPHA else 1f) * open)
            // The name keeps its place by the icon, and the growing pill uncovers it: it never slides into the icon.
            val name = context.getString(label(action))
            canvas.drawText(name, MenuKeys.pillLabel(pill.second, pillText.measureText(name), icon.toFloat(), dp(MENU_PILL_GAP).toFloat(),
                dp(MENU_PILL_RIGHT).toFloat()),
                StripFit.baseline(line, pillText.textSize, floor), pillText)
            canvas.restore()
        }
        val slide = (1f - menuShown) * dp(MENU_SLIDE_DP)
        val alpha = (menuShown * 255).toInt().coerceIn(0, 255)
        // The icons' middles are on the bar's line, with the pill's, and their boxes inside the bar.
        val iconTop = minOf(line - icon / 2f, height - inside - icon)
        for ((index, slotAction) in slots.withIndex()) {
            // A button that just went still fades out: nothing snaps away.
            if (slotAction == null && !(index < 2 && slotChanged[index] > 0L)) continue
            val column = MenuKeys.UP + index
            val (left, end) = menuColumn(column)
            // On its key's centre, a key apart (owner, 2026-11-12): Back sits on Backspace's centre and no longer dodges the
            // rounded corner sideways. On the bar's line its arrow would reach into the curve at Bigger, so it rises just enough
            // to keep clear of it. Back has no pill, and I's and O's pills end well clear of it.
            val centre = (left + end) / 2 + slide
            val top = if (column == MenuKeys.BACK) backIconTop((left + end) / 2, iconTop, icon) else iconTop
            val inPill = pill != null && column == pillShown
            // The pill covers the buttons to its left while it shows: hovering Unsave covers Favourite (owner, 2026-11-13).
            if (pill != null && !inPill && centre in pill.first..pill.second) continue
            // Orange means on or touched, as Settings' switches (owner, 2026-11-12): a hovered button inside its pill, and the
            // filled heart of a favourite. Every other icon is the text's colour, and grey beside a pill. No icon snaps to another:
            // it morphs, see [MenuMotion.icon].
            val layers = if (index < 2 && slotChanged[index] > 0L) {
                val elapsed = now - slotChanged[index]
                if (elapsed < MenuMotion.ICON_MILLIS) more = true else slotChanged[index] = 0L
                MenuMotion.icon(slotFrom[index], slotIcons[index], elapsed, GuideMotion.enabled)
            } else null
            if (layers == null) {
                val slotNow = slotAction ?: continue
                drawIcon(canvas, icon(slotNow), centre, top, icon, 1f, 0f, alpha,
                    if (inPill || slotNow == Action.Favourited) look.accent else if (pill != null) look.muted else look.ink, 1f)
            } else for (layer in layers) {
                val button = layer.button ?: continue
                val rest = if (pill != null && !inPill) look.muted else look.ink
                val tint = if (inPill) look.accent else blend(rest, look.accent, layer.orange)
                drawIcon(canvas, icon(button.action), centre, top + layer.drop * density, icon, layer.scale, 0f,
                    (alpha * layer.alpha).toInt(), tint, layer.fill)
            }
        }
        if (more || shown.busy || pillOpen.moving(now, glide) || pillLeft.moving(now, glide) || pillRight.moving(now, glide))
            postInvalidateOnAnimation()
    }

    private val stripAt = IntArray(2)
    private val layerAt = IntArray(2)

    /**
     * Draws the menu's effects, everything that rises over the bar, into [layer], the see-through layer over the keyboard's window:
     * the marks over the word, the book, the hearts and the torn page. See [MenuEffects].
     */
    fun drawEffects(canvas: Canvas, layer: android.view.View) {
        drawCodeLine(canvas, layer)
        val shown = scene ?: return
        if (notice !is Notice.Menu || noticeRow.visibility != VISIBLE || !isShown) return
        getLocationInWindow(stripAt)
        layer.getLocationInWindow(layerAt)
        val density = resources.displayMetrics.density
        canvas.save()
        canvas.translate((stripAt[0] - layerAt[0]).toFloat(), (stripAt[1] - layerAt[1]).toFloat())
        canvas.scale(density, density)
        menuCanvas.canvas = canvas
        shown.paintEffects(menuCanvas)
        canvas.restore()
    }

    /**
     * The menu's colours, the bar's dark look with its accent: the word's white, Not saved's and Blocked's greys, the bar's own
     * colour and the quiet marks' cream. With Orange accents off the accent is cream, as the bar's marks are.
     */
    private fun palette() = MenuScene.Palette.DARK.copy(accent = look.accent and 0xFFFFFF)

    /** One of a button's icons at [centre], scaled, [fill]ed from the bottom when less than 1, as [MenuMotion.icon] has it. */
    private fun backIconTop(centre: Float, top: Float, size: Int): Float =
        top - MenuKeys.rise(MenuKeys.BACK_ARROW, size.toFloat(), centre, top) { x, y ->
            corners.clear(x, navigationInset + height - y, width.toFloat(), edge)
        }

    private fun drawIcon(canvas: Canvas, id: Int, centre: Float, top: Float, size: Int, scale: Float, turn: Float, alpha: Int,
                         tint: Int, fill: Float) {
        val drawable = context.getDrawable(id)?.mutate() ?: return
        drawable.setTint(tint)
        drawable.alpha = alpha.coerceIn(0, 255)
        val x = Math.round(centre - size / 2f)
        val y = Math.round(top)
        drawable.setBounds(x, y, x + size, y + size)
        canvas.save()
        canvas.scale(scale, scale, centre, top + size / 2f)
        if (turn != 0f) canvas.rotate(turn, centre, top + size / 2f)
        if (fill < 1f) canvas.clipRect(x.toFloat(), y + size * (1f - fill), (x + size).toFloat(), (y + size).toFloat())
        drawable.draw(canvas)
        canvas.restore()
    }

    /** [from] turned towards [to] by [part], from 0 to 1, channel by channel. */
    private fun blend(from: Int, to: Int, part: Float): Int {
        val p = part.coerceIn(0f, 1f)
        fun mix(shift: Int) = (((from shr shift) and 0xFF) * (1 - p) + ((to shr shift) and 0xFF) * p).toInt() shl shift
        return mix(24) or mix(16) or mix(8) or mix(0)
    }

    /** The menu's button under a touch at [x], or null. */
    private fun menuActionAt(x: Float): Action? {
        val menu = notice as? Notice.Menu ?: return null
        for ((index, action) in menuSlots(menu).withIndex()) {
            val (left, right) = menuColumn(MenuKeys.UP + index)
            if (x in left..right) return action
        }
        return null
    }

    /** A touch that went down on one of the menu's buttons, which picks it if it lifts there too. */
    private var menuTouched: Action? = null

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (markTouched || event.actionMasked == MotionEvent.ACTION_DOWN && hitsMark(event.x, event.y)) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> markTouched = true
                MotionEvent.ACTION_UP -> {
                    markTouched = false
                    if (hitsMark(event.x, event.y, dp(8))) markTap?.invoke()
                }
                MotionEvent.ACTION_CANCEL -> markTouched = false
            }
            return true
        }
        if (notice is Notice.Picker && pickerTap != null) {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> pickerTouched = pickerTargetAt(event.x)
                MotionEvent.ACTION_UP -> {
                    val item = pickerTouched
                    pickerTouched = -1
                    if (pickerTargetAt(event.x) == item) when (item) {
                        moreTouched -> moreTap?.invoke()
                        backTouched -> pickerBackTap?.invoke()
                        else -> if (item >= 0) pickerTap?.invoke(item) else Unit
                    }
                }
                MotionEvent.ACTION_CANCEL -> pickerTouched = -1
            }
            return true
        }
        if (notice !is Notice.Menu) return super.onTouchEvent(event)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> menuTouched = menuActionAt(event.x)
            MotionEvent.ACTION_UP -> {
                val action = menuTouched
                menuTouched = null
                if (action != null && menuActionAt(event.x) == action) act(action)
            }
            MotionEvent.ACTION_CANCEL -> menuTouched = null
        }
        return true
    }

    /** The touch on a bar word came from the screen itself, so holding it may open its menu. */
    private var heldOnScreen = false

    /** The word whose menu shows now, so the buttons move in only as a menu opens. */
    private var shownMenu: String? = null

    private fun icon(action: Action) = when (action) {
        Action.Save -> R.drawable.menu_save
        Action.Unsave -> R.drawable.menu_unsave
        Action.Favourite -> R.drawable.menu_favourite
        Action.Favourited -> R.drawable.menu_favourited
        Action.Unfavourite -> R.drawable.menu_unfavourite
        Action.Block -> R.drawable.menu_block
        Action.Unblock -> R.drawable.menu_unblock
        else -> R.drawable.panel_back
    }

    /** The words are covered while a gesture shows, so a touch must not choose one that nobody can see. */
    override fun onInterceptTouchEvent(event: MotionEvent): Boolean {
        // A touch on a demonstration ends it, and the bar's real words come back under the finger, so the touch goes on to them:
        // the guide's first hold on a word must open its menu, not only stop the demo (owner, v5: the first hold was blocked).
        // The buttons that the demonstration drew are gone by then, so none of them is pressed.
        if (demo != null) stopDemo()
        // A touch on the idle game only sends the letters home: nothing is picked.
        if (idle != null) {
            woke()
            return true
        }
        // A touch on one of the menu's buttons is the bar's, which draws them. Beside them it closes the menu, as before.
        if (event.actionMasked == MotionEvent.ACTION_DOWN && menuActionAt(event.x) != null) return true
        // A touch on the language mark over Q is the bar's: it switches input method ([markTap]).
        if (event.actionMasked == MotionEvent.ACTION_DOWN && markTap != null && hitsMark(event.x, event.y)) return true
        // A touch on the picker's items is the bar's, which draws them over the keys.
        if (event.actionMasked == MotionEvent.ACTION_DOWN && pickerTap != null && pickerTargetAt(event.x) != -1) return true
        return gesture.showing || super.onInterceptTouchEvent(event)
    }

    // The idle games, an Easter egg: see [IdlePlayer]. They have no touch targets. Coming back sends the letters home, and typing or
    // swiping cuts straight back to the words.

    private val idleDrawing = IdleDrawing()
    private var idle: IdlePlayer? = null
    /** The words' typefaces, left to right, as the game's letters count them: see [IdleDrawing.draw]. */
    private var idleTypefaces: List<android.graphics.Typeface?> = emptyList()
    private var idleFrameAt = 0L
    private val idleFrame = Runnable { invalidate() }
    /** How many of the bar's pixels make one of the games' units: they are made for a bar 88 high. */
    private val idleScale get() = barHeight.toFloat() / Idle.H
    /** How far the game keeps from each side, in pixels, so that the screen's rounded corners cut nothing, down to its floor. */
    private var idleEdge = 0

    val idling get() = idle != null
    /** Called when an idle game ends by itself, not cut by input: the keyboard counts whether you saw it. */
    var onIdleEnded: (() -> Unit)? = null
    /** The idle games' floor: 1 dp high. See [IdleDrawing.floor]. */
    private val floorThick = FixedScale.fixedPx(context, 1f)

    /** Where the floor's line starts, in px: its share of the room between the corners, which it keeps clear of by the edge's distance. */
    private fun floorLeft() = Idle.floorLeft(width.toFloat(), corners.clearInset(height - Idle.FLOOR * idleScale, edge).toFloat())

    /**
     * Starts an idle game with the words on the bar, if plain words show: [kind], or one picked by rarity among the games the
     * letters fit and [schedule] allows, or most times [season]'s game. Returns false if there is nothing to play with, or the
     * letters do not fit [kind].
     */
    internal fun startIdle(random: kotlin.random.Random, kind: IdlePlayer.Kind? = null, schedule: IdleSchedule? = null,
        season: Season? = null): Boolean {
        if (idle != null || !isShown || !showSuggestions || modifiers?.replacesWords == true || notice != null || clip != null || selected != null
            || gesture.showing) return false
        val scale = idleScale
        // The floor of the game, the bottom of its letters, is this far over the bottom of the screen; the corners curve in there.
        idleEdge = corners.inset((height - Idle.H * scale).coerceAtLeast(0f)) + dp(2)
        val glyphs = ArrayList<Glyph>()
        // The words left to right, in the order of the bar, so that word 0, 1 and 2 are left, middle and right.
        val views = wordViews.filter { it.visibility == VISIBLE && it.text.isNotEmpty() && it.layout != null }.sortedBy { it.left }
        idleTypefaces = views.map { it.paint.typeface }
        for ((word, view) in views.withIndex()) {
            val layout = view.layout
            val paint = view.paint
            // An ellipsized word gives only the letters that show.
            val shown = if (layout.getEllipsisCount(0) > 0) layout.getEllipsisStart(0) else view.text.length
            val middle = view.top + view.totalPaddingTop + layout.getLineBaseline(0) + (paint.ascent() + paint.descent()) / 2
            for (i in 0 until shown) {
                val char = view.text[i]
                if (char.isWhitespace()) continue
                val left = view.left + view.totalPaddingLeft + layout.getPrimaryHorizontal(i) - view.scrollX
                val advance = paint.measureText(view.text, i, i + 1)
                glyphs += Glyph(char, word, (left + advance / 2 - idleEdge) / scale, middle / scale, advance / scale, paint.textSize / scale)
            }
        }
        if (glyphs.isEmpty()) return false
        // The automatic capital's arrow plays too, first in the left word, and comes home to its own place.
        if (autoCapital) {
            val (size, line) = placeCapital()
            idleDrawing.arrowLine = line / scale
            glyphs.add(0, Glyph(Idle.ARROW, 0, (capitalBox.centerX() - idleEdge) / scale, capitalBox.centerY() / scale, size / scale,
                wordViews.first().paint.textSize / scale, arrow = true))
        }
        val game = kind?.takeIf { IdlePlayer.fits(it, glyphs) }
            ?: (if (kind == null) IdlePlayer.choose(glyphs, random, season, { schedule?.unseen(it) == true }) { schedule?.allows(it) != false } else null) ?: return false
        schedule?.played(game)
        // The floor's line in the game's units, so the games stand, land and run on it.
        val floorLeft = (floorLeft() - idleEdge) / scale
        val gameWidth = (width - 2 * idleEdge) / scale
        idle = IdlePlayer(glyphs, gameWidth, random, game, floorLeft..gameWidth - floorLeft)
        idleFrameAt = SystemClock.uptimeMillis()
        render()
        invalidate()
        return true
    }

    /** You came back: the letters go home, by the game's own way. Typing or swiping still cuts to the words at once with [stopIdle]. */
    internal fun comeBackFromIdle(way: IdlePlayer.Way? = null): Boolean {
        val player = idle ?: return false
        player.comeBack(way)
        return true
    }

    /** Ends the idle game at once, and the bar is as it was. */
    fun stopIdle() {
        if (idle == null) return
        idle = null
        removeCallbacks(idleFrame)
        render()
        invalidate()
    }

    /** Moves the idle game on to now and draws it. Android's animation speed sets its pace; with animations off it ends. */
    private fun drawIdle(canvas: Canvas, player: IdlePlayer) {
        val now = SystemClock.uptimeMillis()
        val speed = ValueAnimator.getDurationScale()
        val dt = (now - idleFrameAt).coerceIn(0, IDLE_LONGEST_FRAME).toFloat()
        idleFrameAt = now
        if (speed <= 0f || !player.update(dt / speed)) {
            // A game that ends by itself starts no new idle period: only input does, so nothing more plays until then.
            post { if (idle === player) { stopIdle(); onIdleEnded?.invoke() } }
            return
        }
        // The floor, under the game: its bottom at the game's floor, its share of the room between the curved corners, centred.
        val floorBottom = Idle.FLOOR * idleScale
        val floorLeft = floorLeft()
        idleDrawing.floor(canvas, player.floor, floorLeft, width - floorLeft, floorBottom, floorThick, look)
        canvas.save()
        canvas.translate(idleEdge.toFloat(), 0f)
        idleDrawing.draw(canvas, player, idleScale, idleTypefaces, look)
        canvas.restore()
        postDelayed(idleFrame, IDLE_FRAME_MILLIS)
    }

    override fun onConfigurationChanged(configuration: Configuration) {
        super.onConfigurationChanged(configuration)
        render()
    }

    // The guide's demonstrations on the bar itself: see [GuideHooks.StripDemo]. They borrow the words' places for a few seconds,
    // type nothing and take no touch, and the bar is as it was when one ends.

    private var demo: GuideHooks.StripDemo? = null
    private var demoWords: List<String>? = null
    private var demoNotice: Notice? = null
    private var demoStart = 0L
    /** The ghost finger on the middle word, from 0 (gone) to 1, and how far its hold has run. */
    private var fingerAlpha = 0f
    private var fingerHold = 0f
    private val demoFrame = object : Runnable {
        override fun run() = stepDemo()
    }

    /** Plays [next] from its start, in place of whatever demonstration was playing. */
    internal fun playDemo(next: GuideHooks.StripDemo) {
        // Never over a selected word or an open menu: the demo would take their place (owner, v5).
        if (notice is Notice.Menu || selected != null) return
        if (!isShown || !showSuggestions || modifiers?.replacesWords == true || idle != null) return
        stopDemo()
        demo = next
        demoStart = SystemClock.uptimeMillis()
        stepDemo()
    }

    /** Ends the demonstration, if one plays, and the bar shows its own words again. */
    fun stopDemo() {
        if (demo == null) return
        demo = null
        demoWords = null
        demoNotice = null
        fingerAlpha = 0f
        removeCallbacks(demoFrame)
        middleWord().animate().cancel()
        middleWord().alpha = 1f
        middleWord().translationY = 0f
        render()
        invalidate()
    }

    /** The word in the middle of the bar, the best one, where both demonstrations act. */
    private fun middleWord() = wordViews[order.indexOf(0)]

    private fun stepDemo() {
        val playing = demo ?: return
        val time = ((SystemClock.uptimeMillis() - demoStart) / demoScale()).toLong()
        when (playing) {
            is GuideHooks.StripDemo.Fix -> {
                // The word with the slip, then Space: the fix rises into its place, as autocorrect does it.
                val fixed = time >= FIX_SWAP_MILLIS
                val words = listOf(if (fixed) playing.fix else playing.typo)
                if (words != demoWords) {
                    demoWords = words
                    render()
                    if (fixed && GuideMotion.enabled) {
                        middleWord().alpha = 0f
                        // It rises from below its place, but never from lower than its tails can go, the edge's distance over the
                        // screen's bottom: at Bigger it hardly rises, and fades in.
                        middleWord().translationY = minOf(dp(8).toFloat(), floor - wordFoot()).coerceAtLeast(0f)
                        middleWord().animate().alpha(1f).translationY(0f).setDuration(FIX_RISE_MILLIS).start()
                    }
                }
                if (time >= FIX_END_MILLIS) return stopDemo()
            }
            is GuideHooks.StripDemo.Menu -> {
                // The bar's own words, or the ones given: a finger comes down on the middle one and stays, the menu opens, then
                // the finger lifts. With no words on the bar there's nothing to hold, so nothing plays.
                val shown = playing.words.ifEmpty { words.take(MENU_WORDS) }
                if (shown.isEmpty()) return stopDemo()
                if (demoWords != shown) {
                    demoWords = shown
                    render()
                }
                fingerAlpha = when {
                    time < MENU_PRESS_MILLIS -> 0f
                    time < MENU_PRESS_MILLIS + FINGER_FADE_MILLIS -> (time - MENU_PRESS_MILLIS).toFloat() / FINGER_FADE_MILLIS
                    time < MENU_OPEN_MILLIS + FINGER_FADE_MILLIS -> 1f
                    time < MENU_OPEN_MILLIS + 2 * FINGER_FADE_MILLIS -> 1f - (time - MENU_OPEN_MILLIS - FINGER_FADE_MILLIS).toFloat() / FINGER_FADE_MILLIS
                    else -> 0f
                }
                fingerHold = ((time - MENU_PRESS_MILLIS).toFloat() / (MENU_OPEN_MILLIS - MENU_PRESS_MILLIS)).coerceIn(0f, 1f)
                // The guide's slide about the menu shows only the hold: the menu itself opens only for a real hold.
                val menu = if (time >= MENU_OPEN_MILLIS && playing.opens) Notice.Menu(shown.first(), MenuKeys.Step.New) else null
                if (menu != demoNotice) {
                    demoNotice = menu
                    render()
                }
                invalidate()
                if (time >= MENU_END_MILLIS) return stopDemo()
            }
        }
        postDelayed(demoFrame, DEMO_FRAME_MILLIS)
    }

    private fun demoScale() = if (GuideMotion.enabled) ValueAnimator.getDurationScale().coerceAtLeast(.01f) else 1f

    /**
     * A soft dot on the middle word with a ring that closes in while it holds, like the guide's ghost finger. It's on the word's
     * line, at its own size; while the ring is wider than fits there, the part that would come within the edge's distance of the
     * screen's bottom isn't drawn, as if it went under the screen's edge.
     */
    private fun drawDemoFinger(canvas: Canvas) {
        if (demo !is GuideHooks.StripDemo.Menu || fingerAlpha <= 0f) return
        val view = middleWord()
        // On the word's letters, on the bar's line, as the gestures are.
        drawing.finger(canvas, view.left + view.width / 2f, line, floor, fingerAlpha, fingerHold, look, FixedScale.fixedPx(context, 1f))
    }

    private fun dp(value: Int) = Math.round(value * resources.displayMetrics.density)

    companion object {
        /** How far, in dp, and how quickly a word that the guide points at wiggles. */
        private const val POINT_DP = 3
        /** The guide's light under a word: its thickness, and its gap under the baseline, in dp. */
        private const val LIT_DP = 2f
        private const val LIT_GAP_DP = 3f
        /** The selected word's line, the same look as the guide's light: its thickness, and its gap under the baseline, in dp. */
        private const val SELECTED_LINE_DP = 2f
        private const val SELECTED_LINE_GAP_DP = 3f
        private const val POINT_MILLIS = 650L
        /**
         * The words' size, in sp, which is dp at TitanKeys' fixed scale, the same for all three, so every one reads on a 9 cm
         * screen (owner, 2026-11-13: "a bit too small", then "I want it consistent"). The best word is told by its weight. The
         * room on each side of a word.
         */
        private const val WORD_SIZE = 20f
        private const val WORD_PADDING = 6
        /** A little room, in dp, that a fitted word keeps on each side, so that Android never has to cut it. */
        private const val WORD_SLACK = 2
        /** The mark for the automatic capital: its text, its size in sp, and where it sits, in dp. */
        /** How far the arrow keeps from the chip's top and bottom, and from its sides, and its line. */
        private const val CAPITAL_ARROW_IN = 4
        private const val CAPITAL_SIDE_IN = 5
        private const val CAPITAL_LINE = 1.3f
        /** How far the left word's text must stay from the chip, or the chip goes into the corner, at this size. */
        private const val CAPITAL_CLEAR = 2
        private const val CAPITAL_SMALL = .6f
        /**
         * How far the arrow's middle sits over the words' line, as a part of the words' size: 3 dp beside Normal's 24 dp words,
         * which the owner picked by eye on a 1:1 preview, as it looked too low by the corner (2026-11-14: "This is what I want for
         * cap"). 2.5 dp at Smaller, 3.5 at Bigger.
         */
        private const val CAPITAL_LIFT = 3f / 24f
        /** The clipboard icon's drawing runs from 2 to 23 of its 24 units across its height: its middle, as a part of the icon. */
        private const val CLIP_ICON_MIDDLE = 12.5f / 24f
        /** The arrow's height as a part of the words' capitals' height: see [arrowSize]. */
        private const val CAPITAL_TO_CAPS = .63f
        /** About 30 frames a second while the idle scene moves. */
        private const val IDLE_FRAME_MILLIS = 33L
        /** A frame that comes late, as after the screen was busy, moves the game on by no more than this. */
        private const val IDLE_LONGEST_FRAME = 50L
        // The guide's demonstrations on the bar, in ms from their start. Android's animator duration setting scales them.
        private const val DEMO_FRAME_MILLIS = 33L
        private const val FIX_SWAP_MILLIS = 600L
        private const val FIX_RISE_MILLIS = 220L
        private const val FIX_END_MILLIS = 2200L
        private const val MENU_PRESS_MILLIS = 500L
        private const val MENU_OPEN_MILLIS = 1300L
        private const val FINGER_FADE_MILLIS = 150L
        private const val MENU_END_MILLIS = 3600L
        private const val MENU_WORDS = 3
        /** In logcat, a hold on a bar word and whether its menu opened. */
        private const val HOLD_TAG = "TitanKeysBar"
        /** How long the side words take to slide back up. */
        private const val SIDES_MILLIS = 260L
        /** The menu's word, small above its buttons: its size in sp and its top in dp. */
        private const val MENU_WORD_SIZE = 13f
        private const val MENU_WORD_ABOVE = false
        /** The menu's icons, as a part of the words' size, and how far and how long its buttons move in. */
        private const val MENU_ICON_SCALE = 1.2f
        /** The size of a button's name under its icon, in sp, the gap between them, and the room between the word and Save. */
        /** The menu's icons, in dp. */
        private const val MENU_ICON_DP = 22
        /** The least room either side of the switcher's widest label inside its pill, in dp. */
        private const val PICKER_PAD_DP = 10
        /**
         * A hovered button's pill, as the owner's design D draws it: its height in dp, its name's size as a part of the word's,
         * the room at its left and right ends and between the name and the icon, in dp, and its strength. The spent heart's pill,
         * name and icon are dimmer. The pill grows and the word slides over [MENU_GLIDE_MILLIS].
         */
        private const val MENU_PILL_DP = 42
        private const val MENU_PILL_TEXT = .88f
        private const val MENU_PILL_LEFT = 18
        private const val MENU_PILL_RIGHT = 11
        private const val MENU_PILL_GAP = 12
        private const val MENU_PILL_ALPHA = .24f
        private const val MENU_SPENT_PILL_ALPHA = .12f
        private const val MENU_SPENT_ALPHA = .6f
        private const val MENU_GLIDE_MILLIS = 140L
        /** How far the pill's leading edge fades a long word that it slides over, in dp. */
        /** The broken heart's crack, in its icon's 24 by 24 units: each half of a broken heart or bookmark is cut along it. */
        private val CRACK = listOf(12.3f to 0f, 12.3f to 6.6f, 10.4f to 10.4f, 13.6f to 12.6f, 11.6f to 17.4f, 11.6f to 24f)
        private val CRACK_LEFT = listOf(0f to 0f) + CRACK + listOf(0f to 24f)
        private val CRACK_RIGHT = listOf(24f to 0f) + CRACK + listOf(24f to 24f)
        private const val MENU_LABEL_GAP = 2
        private const val MENU_WORD_GAP = 8
        private const val MENU_SLIDE_DP = 40
        private const val MENU_SLIDE_MILLIS = 220L
        private const val MENU_WORD_TOP = 2
        /** The idle bar's input method mark, small in the corner when a word reaches under Q. */
        private const val INPUT_MARK_SMALL = .6f
        /** Shift's automatic arrow beside the language mark: muted, out of 255. */
        private const val CAPITAL_MUTED = 150
        /** The code's line above the bar: its height, its gap over the bar, its sides' padding, in dp, and its text, in sp. */
        private const val CODE_LINE_DP = 34
        private const val CODE_GAP_DP = 6
        private const val CODE_PAD_DP = 12
        private const val CODE_RADIUS_DP = 10
        /** The notice bubble's fade in and out, its glow's breath, and how often it's redrawn while it shows. */
        private const val BUBBLE_FADE_MS = 250f
        private const val BUBBLE_BREATH_MS = 3_500.0
        private const val BUBBLE_FRAME_MS = 50L
        /** How many breaths the glow takes before it holds still. */
        private const val BUBBLE_BREATHS = 3
        /** The glow: its rings, the strongest ring's opacity, and the low point of its breath. */
        private const val GLOW_RINGS = 5
        private const val GLOW_ALPHA = 0.16f
        private const val GLOW_LOW = 0.6f
        /** The line's soft orange glow: its reach in dp and its strength. */
        private const val CODE_GLOW_DP = 8
        private const val CODE_GLOW_ALPHA = .6f
        /** The next key's preview in the code's tab: a light grey, about 9 to 1 on black, still apart from typed white. */
        const val NEXT_KEY_COLOUR = 0xFFB0B0B0.toInt()
        /** The gap before the preview, after a typed code. */
        const val NEXT_KEY_GAP_DP = 4
        /** Enough of the clip for one line. The line itself cuts it cleanly where it ends. */
        private const val CLIP_PREVIEW_LENGTH = 200
        /** The clipboard icon beside a clip, as a part of the text size. */
        private const val CLIP_ICON_SCALE = 1.1f
        /** The clip and its hint shrink no further than this to fit the bar together. */
        private const val CLIP_SMALLEST = .7f
        /** I's, O's and Back. */
        private const val MAX_BUTTONS = 3
        private const val CHIP_SIZE = 14f
        /** The gap after each modifier chip, in dp. */
        private const val CHIP_GAP = 6
        /** The bar's height in dp at Normal, which it keeps at every Bar text size: see [StripFit.BAR_DP]. */
        const val BAR_DP = StripFit.BAR_DP
        /** No text on the bar or the panels is smaller than this, in sp: real text at TitanKeys' fixed scale (owner, 2026-11-13). */
        const val SMALLEST_TEXT = 13f
        private const val HINT_SMALLEST = SMALLEST_TEXT
        private const val HINT_LARGEST = 18f
        /** The Teams egg's line, in sp: a step under the words. */
        private const val NOTICE_SIZE = 18f
        /** The longest step the menu's effects take in one frame, in seconds: a late frame never jumps a whole effect. */
        private const val MAX_FRAME_SECONDS = .05f
    }
}

/** The strip's action for a button of the word menu. */
internal val MenuKeys.Button.action: Strip.Action
    get() = when (this) {
        MenuKeys.Button.Save -> Strip.Action.Save
        MenuKeys.Button.Unsave -> Strip.Action.Unsave
        MenuKeys.Button.Favourite -> Strip.Action.Favourite
        MenuKeys.Button.Favourited -> Strip.Action.Favourited
        MenuKeys.Button.Unfavourite -> Strip.Action.Unfavourite
        MenuKeys.Button.Block -> Strip.Action.Block
        MenuKeys.Button.Unblock -> Strip.Action.Unblock
    }
