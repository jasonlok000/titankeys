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
    lockedKeys()
    remoteShows()
    symbolPages()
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
    same(ExactKeys.swipe(10f, 100f, 50f), ExactKeys.Move.Close, "down closes the panel")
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
    same(move(.1f, 1f), ExactKeys.Move.Close, "down closes the panel")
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
    val tabs = listOf(ExactKeys.Header.Symbols, ExactKeys.Header.Symbols, ExactKeys.Header.Symbols,
        ExactKeys.Header.Keys, ExactKeys.Header.Keys, ExactKeys.Header.Keys, null, null)
    same((0..9).map { ExactKeys.headerAt(it, ExactKeys.Shown.Keys) }, tabs + listOf(ExactKeys.Header.Close, ExactKeys.Header.Close),
        "on the special keys: Symbols over Q to E, Keys over R to Y, nothing over U and I, the ✕ over Sym and Enter's column")
    same((0..9).map { ExactKeys.headerAt(it, ExactKeys.Shown.Symbols) }, tabs + listOf(null, null),
        "on the symbols the same tabs, and no ✕ (owner, 2026-12-02)")
}

/** A long press on a key of the panel locks it down; a tap lets it go (owner, 2026-12-02). No key repeats any more. */
private fun lockedKeys() {
    check(ExactKeys.locksOnLongPress(locked = false, holdable = true), "a long press on a key locks it")
    check(!ExactKeys.locksOnLongPress(locked = false, holdable = false), "a symbol that only goes in as text can't be held down")
    check(!ExactKeys.locksOnLongPress(locked = true, holdable = true), "a long press on a locked key doesn't lock it again")
    same(ExactKeys.lift(locked = false, lockedNow = false), ExactKeys.Lift.Send, "a tap sends the key once")
    same(ExactKeys.lift(locked = false, lockedNow = true), ExactKeys.Lift.Nothing, "the lift after the lock leaves it down")
    same(ExactKeys.lift(locked = true, lockedNow = false), ExactKeys.Lift.Unlock, "a tap on a locked key lets it go")
    // A text-only symbol's long press locks nothing, so its lift is a tap.
    val lockedNow = ExactKeys.locksOnLongPress(locked = false, holdable = false)
    same(ExactKeys.lift(locked = false, lockedNow = lockedNow), ExactKeys.Lift.Send, "a text-only symbol held: typed once")
    same(ExactKeys.lockId(ExactKeys.Cell(0, 0, 1, "€", text = "€")), "€", "a symbol is named by itself")
    same(ExactKeys.lockId(ExactKeys.SPECIAL.cells.first()), "key ${KeyEvent.KEYCODE_F1}", "a special key by its code")
}

/** In a remote desktop, the app's own hides aren't answered, and a user's show waits for them to go quiet. */
private fun remoteShows() {
    val shows = RemoteShows(quietMillis = 300)
    same(shows.ask(1_000), 0L, "before any hide, the bar shows at once")
    shows.hidden(2_000)
    same(shows.ask(2_010), RemoteShows.DROP, "the app's own hide: no show answers it")
    shows.hidden(2_050)
    same(shows.ask(2_100), RemoteShows.DROP, "nor in its burst")
    shows.user()
    same(shows.ask(2_100), 250L, "a key press shows the bar once the hides have been quiet for 300 ms")
    shows.hidden(2_200)
    same(shows.ask(2_300), 200L, "another hide pushes it back")
    same(shows.ask(2_500), 0L, "then it shows")
    shows.shown(2_500)
    same(shows.ask(2_600), 0L, "after the show, with the hides quiet, a show goes at once")
    shows.hidden(3_000)
    same(shows.ask(3_400), RemoteShows.DROP, "the next hide needs a key again: once per burst")
    // Debug's counts, a second at a time.
    val counts = RemoteShows()
    same(counts.hidden(10_000), null, "the first second is still counting")
    counts.shown(10_100)
    counts.hidden(10_200)
    same(counts.hidden(11_000), "remote app: 1 shows, 2 hides in a second", "the next second logs the one before")
}

/** The symbols fill the grid, ten over the keys in each of the three rows, and up turns a group's pages round. */
private fun symbolPages() {
    val symbols = (1..65).map { "s$it" }
    same(ExactKeys.PER_SYMBOL_PAGE, 30, "thirty to a page, where the Sym panel has 23")
    same(ExactKeys.symbolPages(65), 3, "65 symbols take three pages")
    same(ExactKeys.symbolPages(0), 1, "an empty group still shows one page")
    same(ExactKeys.symbolPage(symbols, 0).cells.size, 30, "a full page")
    same(ExactKeys.symbolPage(symbols, 2).cells.map { it.text }, symbols.drop(60), "the rest on the last")
    same(ExactKeys.symbolPage(symbols, 0).cells[12].let { Triple(it.row, it.column, it.text) }, Triple(1, 2, "s13"), "in rows of ten")
    val corners = ExactKeys.symbolPage(symbols, 0).cells
    same(corners.first().column to corners.last().column, 0 to 9, "from the first key column to the last: the full width")
    same(ExactKeys.nextPage(0, 3), 1, "up: the next page")
    same(ExactKeys.nextPage(2, 3), 0, "round to the first after the last")
    same(ExactKeys.nextPage(0, 1), 0, "a group of one page stays")
}
