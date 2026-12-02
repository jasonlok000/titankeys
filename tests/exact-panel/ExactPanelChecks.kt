package com.titankeys.keyboard

import android.view.KeyEvent
import android.view.MotionEvent
import com.titankeys.engine.EmojiPages

private fun check(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

private fun <T> same(actual: T, expected: T, message: String) = check(actual == expected, "$message: expected <$expected>, got <$actual>")

fun main() {
    specialKeys()
    symCycles()
    phoneKeysNeverPick()
    sidewaysGoesThroughGroupsAndKeys()
    groupsAreTheSymPanels()
    screenSwipes()
    touchpadDecisions()
    touchpadContacts()
    header()
    heldKeys()
    println("Exact panel checks passed")
}

/** The owner's final spec: the special keys on one screen in a PC's layout. */
private fun specialKeys() {
    val special = ExactKeys.SPECIAL
    val byLabel = special.cells.associateBy { it.label }
    for (n in 1..12) same(byLabel["F$n"]?.let { it.row to it.code }, 0 to KeyEvent.KEYCODE_F1 + n - 1, "F$n on the top row")
    for ((label, code) in listOf("Ins" to KeyEvent.KEYCODE_INSERT, "Del" to KeyEvent.KEYCODE_FORWARD_DEL, "Home" to KeyEvent.KEYCODE_MOVE_HOME,
            "End" to KeyEvent.KEYCODE_MOVE_END, "PgUp" to KeyEvent.KEYCODE_PAGE_UP, "PgDn" to KeyEvent.KEYCODE_PAGE_DOWN,
            "←" to KeyEvent.KEYCODE_DPAD_LEFT, "↑" to KeyEvent.KEYCODE_DPAD_UP, "↓" to KeyEvent.KEYCODE_DPAD_DOWN, "→" to KeyEvent.KEYCODE_DPAD_RIGHT))
        same(byLabel[label]?.code, code, "$label is on the special keys")
    for ((over, under) in listOf("Ins" to "Del", "Home" to "End", "PgUp" to "PgDn", "↑" to "↓")) {
        val top = byLabel.getValue(over)
        val bottom = byLabel.getValue(under)
        check(top.row + 1 == bottom.row && top.column == bottom.column && top.span == bottom.span, "$over over $under, as on a PC")
    }
    val down = byLabel.getValue("↓")
    check(byLabel.getValue("←").let { it.row == down.row && it.column + it.span == down.column } &&
        byLabel.getValue("→").let { it.row == down.row && down.column + down.span == it.column }, "the arrows are an inverted T")
    val taken = HashSet<Pair<Int, Int>>()
    for (cell in special.cells) for (column in cell.column until cell.column + cell.span) {
        check(cell.row in 0 until ExactKeys.ROWS && column in 0 until special.columns, "${cell.label} is inside the page")
        check(taken.add(cell.row to column), "${cell.label} overlaps no other key")
    }
    same(ExactKeys.cellAt(special, 0f, 1200f, 0)?.label, "F1", "the left edge of the top row")
    same(ExactKeys.cellAt(special, 1199f, 1200f, 0)?.label, "F12", "its right edge")
    same(ExactKeys.cellAt(special, 850f, 1200f, 1)?.label, "↑", "↑ over ↓")
    same(ExactKeys.cellAt(special, 650f, 1200f, 1), null, "the gap beside ↑")
    same(ExactKeys.cellAt(special, 1200f, 1200f, 0), null, "past the edge")
}

/** Sym goes through the panel as through the Sym panel: the symbols, then the special keys, then closed (owner, 2026-12-02). */
private fun symCycles() {
    same(ExactKeys.sym(null), ExactKeys.Shown.Symbols, "Sym once opens the symbols")
    same(ExactKeys.sym(ExactKeys.Shown.Symbols), ExactKeys.Shown.Keys, "Sym again shows the special keys")
    same(ExactKeys.sym(ExactKeys.Shown.Keys), null, "Sym a third time closes it")
    same(ExactKeys.sym(ExactKeys.sym(ExactKeys.sym(ExactKeys.sym(null)))), ExactKeys.Shown.Symbols, "and a fourth opens it again")
}

/** The panel never picks from a key press: only Sym and Back reach it, and every other key goes to the app. */
private fun phoneKeysNeverPick() {
    // Every key code Android has (KeyEvent.getMaxKeyCode() needs Android itself), and some to spare.
    for (code in 0..400) {
        val open = ExactKeys.panelKey(code, altOn = false, open = true)
        val expected = when (code) {
            KeyEvent.KEYCODE_SYM -> ExactKeys.PanelKey.Sym
            KeyEvent.KEYCODE_BACK -> ExactKeys.PanelKey.Close
            else -> null
        }
        same(open, expected, "key $code with the panel open")
    }
    for (code in listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_P, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_SHIFT_LEFT))
        same(ExactKeys.panelKey(code, altOn = false, open = true), null, "key $code goes to the app, not to the panel")
    same(ExactKeys.panelKey(KeyEvent.KEYCODE_SYM, altOn = true, open = true), null, "Alt + Sym keeps its own job, the next keyboard")
    same(ExactKeys.panelKey(KeyEvent.KEYCODE_SYM, altOn = false, open = false), ExactKeys.PanelKey.Sym, "Sym opens the closed panel")
    same(ExactKeys.panelKey(KeyEvent.KEYCODE_BACK, altOn = false, open = false), null, "Back with the panel closed is the keyboard's own")
}

/** Sideways: through the symbols' groups, then the special keys, round and round, either way. */
private fun sidewaysGoesThroughGroupsAndKeys() {
    val symbols = ExactKeys.Shown.Symbols
    val keys = ExactKeys.Shown.Keys
    same(ExactKeys.sideways(symbols, 0, 7, next = true), ExactKeys.Place(symbols, 1), "left goes to the next group")
    same(ExactKeys.sideways(symbols, 6, 7, next = true), ExactKeys.Place(keys, 0), "past the last group, the special keys")
    same(ExactKeys.sideways(keys, 0, 7, next = true), ExactKeys.Place(symbols, 0), "then the first group again")
    same(ExactKeys.sideways(symbols, 3, 7, next = false), ExactKeys.Place(symbols, 2), "right goes to the group before")
    same(ExactKeys.sideways(symbols, 0, 7, next = false), ExactKeys.Place(keys, 0), "before the first group, the special keys")
    same(ExactKeys.sideways(keys, 0, 7, next = false), ExactKeys.Place(symbols, 6), "and from them the last group")
    same(ExactKeys.sideways(symbols, 0, 0, next = true), ExactKeys.Place(keys, 0), "no symbols: only the special keys")
    // Seven moves left from the first group, and one more, comes back round: every group once, and the special keys once.
    var place = ExactKeys.Place(symbols, 0)
    val seen = ArrayList<ExactKeys.Place>()
    repeat(8) {
        place = ExactKeys.sideways(place.shown, place.group, 7, next = true)
        seen += place
    }
    same(seen, (1..6).map { ExactKeys.Place(symbols, it) } + ExactKeys.Place(keys, 0) + ExactKeys.Place(symbols, 0), "the whole round")
}

/**
 * The symbols' band is the Sym panel's: exact typing's panel shows them on a SymPanel of its own, built from the same groups with no
 * recent items, so its band has a tab per group in the same places, and the touchpad's bottom row picks a group by the same rule.
 */
private fun groupsAreTheSymPanels() {
    val groups = listOf("Currency" to "€£¥", "Arrows" to "→←↑", "Maths" to "±×÷", "Marks" to "§¶†", "Punctuation" to "…¿¡")
        .map { (name, items) -> EmojiPages.Group(name, items.map { it.toString() }) }
    // As SymPanel makes its symbols: EmojiPages(Keys.symbolGroups(), emptyList()).
    val pages = EmojiPages(groups, emptyList())
    same(pages.samples().size, groups.size, "a tab for each group, and no Recent")
    // The band's tabs share its width equally, and the touchpad's bottom row maps to them the same way: each place along the row
    // picks the group whose tab is over it.
    for (index in groups.indices) {
        val middle = (index + .5f) / groups.size
        same(pages.groupAt(middle), index, "the middle of tab $index picks it")
        same(pages.groupAt(index.toFloat() / groups.size + .001f), index, "its left edge too")
    }
    // Walking sideways from the first group meets each group in the band's order, so a swipe and a finger on the row agree.
    var group = 0
    for (expected in 1 until groups.size) {
        val next = ExactKeys.sideways(ExactKeys.Shown.Symbols, group, pages.samples().size, next = true)
        same(next, ExactKeys.Place(ExactKeys.Shown.Symbols, expected), "the next group is the band's next tab")
        check(pages.open(next.group), "it opens")
        same(pages.groupIndex(), expected, "and the band washes it")
        group = next.group
    }
}

/** Swipes on the screen: the Sym panel's directions. */
private fun screenSwipes() {
    same(ExactKeys.swipe(-100f, 10f, 50f), ExactKeys.Move.Next, "left goes to the next")
    same(ExactKeys.swipe(100f, 10f, 50f), ExactKeys.Move.Previous, "right to the one before")
    same(ExactKeys.swipe(10f, -100f, 50f), ExactKeys.Move.PageNext, "up turns to the next page")
    same(ExactKeys.swipe(10f, 100f, 50f), ExactKeys.Move.PagePrevious, "down back")
    same(ExactKeys.swipe(30f, -30f, 50f), null, "too short")
}

/** The touchpad: swipe up opens the closed panel, as on the Chinese bar; in the open panel, the Sym panel's swipes. */
private fun touchpadDecisions() {
    val open = ExactTouchpad.Action.Open
    val calm = ExactTouchpad.OPEN_AFTER_KEY_MILLIS
    same(ExactTouchpad.decide(false, .1f, -1f, calm), open, "a swipe up opens the panel")
    same(ExactTouchpad.decide(false, .1f, -1f, calm - 1), null, "not just after a key: fast typing brushes the keys")
    same(ExactTouchpad.decide(false, .1f, 1f, calm), null, "a swipe down opens nothing")
    same(ExactTouchpad.decide(false, -1f, -.1f, calm), null, "nor does a sideways one")
    same(ExactTouchpad.decide(false, 0f, -.1f, calm), null, "nor a slip")
    fun move(across: Float, down: Float) = (ExactTouchpad.decide(true, across, down, 0) as? ExactTouchpad.Action.Panel)?.move
    same(move(-1f, .1f), ExactKeys.Move.Next, "open: left goes to the next group")
    same(move(1f, .1f), ExactKeys.Move.Previous, "right to the one before")
    same(move(.1f, -1f), ExactKeys.Move.PageNext, "up turns to the next page")
    same(move(.1f, 1f), ExactKeys.Move.PagePrevious, "down back")
    same(move(Contact.PAGE_KEYS * .9f, 0f), null, "shorter than a page turn does nothing, as on the Sym panel")
    same(ExactTouchpad.decide(true, .1f, -1f, 0) == open, false, "an open panel doesn't open again")
}

/** Whole touches through the touchpad's own contact: a quick swipe counts, a key press during it calls it off. */
private fun touchpadContacts() {
    val due = ArrayList<Pair<Long, Runnable>>()
    val actions = ArrayList<ExactTouchpad.Action>()
    var panelOpen = false
    val pad = ExactTouchpad({ at, run -> due += at to run }, { panelOpen }) { actions += it }
    fun touch(from: Sample, to: Sample) {
        pad.motion(MotionEvent.ACTION_DOWN, listOf(from), from.time)
        pad.motion(MotionEvent.ACTION_MOVE, listOf(to), to.time)
        pad.motion(MotionEvent.ACTION_UP, emptyList(), to.time)
    }
    fun settle() {
        for ((_, run) in due) run.run()
        due.clear()
    }
    // A swipe up a row, quickly, well after the last key: the panel opens.
    touch(Sample(.5f, .6f, 10_000), Sample(.5f, .35f, 10_150))
    settle()
    same(actions, listOf<ExactTouchpad.Action>(ExactTouchpad.Action.Open), "a swipe up on the touchpad opens the panel")
    actions.clear()
    // Just after a key: nothing.
    pad.key(KeyEvent.KEYCODE_A, true, 20_000)
    pad.key(KeyEvent.KEYCODE_A, false, 20_050)
    touch(Sample(.5f, .6f, 20_200), Sample(.5f, .35f, 20_350))
    settle()
    same(actions, emptyList<ExactTouchpad.Action>(), "a swipe up just after typing opens nothing")
    // A key pressed while the finger was on the touchpad: that was typing, not a swipe.
    panelOpen = true
    pad.motion(MotionEvent.ACTION_DOWN, listOf(Sample(.6f, .4f, 30_000)), 30_000)
    pad.motion(MotionEvent.ACTION_MOVE, listOf(Sample(.4f, .4f, 30_100)), 30_100)
    pad.key(KeyEvent.KEYCODE_B, true, 30_120)
    pad.motion(MotionEvent.ACTION_UP, emptyList(), 30_150)
    settle()
    same(actions, emptyList<ExactTouchpad.Action>(), "a key during the touch calls it off")
    // With the panel open, a sideways swipe of two keys changes the group.
    pad.key(KeyEvent.KEYCODE_B, false, 30_200)
    touch(Sample(.6f, .4f, 40_000), Sample(.4f, .4f, 40_150))
    settle()
    same(actions, listOf<ExactTouchpad.Action>(ExactTouchpad.Action.Panel(ExactKeys.Move.Next)), "left on the touchpad: the next group")
    actions.clear()
    // A finger that takes its time is looking at the keys, as on the Sym panel: no page turns.
    touch(Sample(.6f, .4f, 50_000), Sample(.4f, .4f, 50_000 + Contact.PAGE_MILLIS + 100))
    settle()
    same(actions, emptyList<ExactTouchpad.Action>(), "a slow slide turns nothing")
}

/** The header over the rows: the tabs on the left, the ✕ over the Sym key, the third column from the right. */
private fun header() {
    same(ExactKeys.SYM_COLUMN, 8, "Sym is the ninth key of the bottom letter row")
    same(Layout.rows[2][ExactKeys.SYM_COLUMN], Layout.SYM, "which the ✕ sits over")
    same((0..9).map { ExactKeys.headerAt(it) }, listOf(ExactKeys.Header.Symbols, ExactKeys.Header.Symbols, ExactKeys.Header.Symbols,
        ExactKeys.Header.Keys, ExactKeys.Header.Keys, ExactKeys.Header.Keys, null, null, ExactKeys.Header.Close, ExactKeys.Header.Close),
        "Symbols over Q to E, Keys over R to Y, nothing over U and I, the ✕ over Sym and Enter's column")
}

/** A finger held on a special key: arrows, Del and the page keys repeat as a held key does; others go once. */
private fun heldKeys() {
    for (code in listOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT,
            KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_PAGE_UP, KeyEvent.KEYCODE_PAGE_DOWN))
        check(ExactKeys.repeats(code), "key $code repeats when held")
    for (cell in ExactKeys.SPECIAL.cells.filter { it.label.startsWith("F") || it.label in setOf("Ins", "Home", "End") })
        check(!ExactKeys.repeats(cell.code), "${cell.label} goes once")
    // Android's own wait and rate: 400 ms, then every 50.
    val arrow = ExactKeys.Hold(KeyEvent.KEYCODE_DPAD_DOWN, 400, 50)
    same(arrow.nextAt(), 400L, "the first press is due after the wait")
    same(arrow.due(399), 0, "nothing before it")
    same(arrow.due(400), 1, "one press at the wait")
    arrow.sentAll(1)
    same(arrow.nextAt(), 450L, "the next after the rate")
    same(arrow.due(449), 0, "not before")
    same(arrow.due(450), 1, "then one")
    arrow.sentAll(1)
    same(arrow.due(600), 3, "a late tick catches up: presses at 500, 550 and 600")
    arrow.sentAll(3)
    same(arrow.sent, 5, "five presses in 600 ms")
    same(arrow.liftSends(), false, "after its repeats, the lift sends nothing more")
    val tapped = ExactKeys.Hold(KeyEvent.KEYCODE_DPAD_DOWN, 400, 50)
    same(tapped.due(120), 0, "a quick tap sends nothing while down")
    same(tapped.liftSends(), true, "and the key once at the lift")
    val f5 = ExactKeys.Hold(KeyEvent.KEYCODE_F5, 400, 50)
    same(f5.repeating, false, "F5 doesn't repeat")
    same(f5.due(5_000), 0, "however long it's held")
    same(f5.liftSends(), true, "it goes once, at the lift")
}
