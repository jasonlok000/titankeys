package com.titankeys.keyboard

import android.view.KeyEvent

/**
 * Exact typing's panel (#176), the owner's redesign of 2026-12-02: it works like the Sym panel. Sym once opens the symbols, the Sym
 * panel's own in its groups, on its own cells and band ([SymPanel]); Sym again shows the special keys, as the Sym panel goes from
 * the symbols to the emoji; Sym a third time closes it, and Back does too. A swipe up on exact typing's bar, on the screen or the
 * touchpad, opens it on the special keys. The special keys are the keys a PC has and the Titan doesn't, on one screen in a PC's
 * layout: F1 to F12 along the top, Ins, Home and PgUp over Del, End and PgDn, and the arrows as an inverted T.
 *
 * Sideways swipes go through the symbols' groups and then the special keys, round and round; up turns a group's pages, and down
 * closes the panel (owner, 2026-12-02). The symbols fill the whole grid, thirty to a page, at the Sym panel's key size; the band of
 * groups under them is the Sym panel's own. The panel is only ever touched: the phone's own keys never pick from it, and go to the
 * app as they always do in exact typing. A long press on a key of the panel locks it down until a tap lets it go.
 *
 * The decisions are plain data and rules here, so the JVM checks reach them (tests/exact-panel). [ExactPanel] draws them.
 */
internal object ExactKeys {
    /** One key: [label] shows, and a tap sends the key [code], or types [text] when it has one. */
    data class Cell(val row: Int, val column: Int, val span: Int, val label: String, val code: Int = 0, val text: String? = null)

    /** One page: its keys over [columns] columns. */
    data class Page(val columns: Int, val cells: List<Cell>)

    const val ROWS = 3

    /** The special keys: twelve columns, one for each F key. */
    val SPECIAL = Page(12,
        (1..12).map { Cell(0, it - 1, 1, "F$it", KeyEvent.KEYCODE_F1 + it - 1) } + listOf(
            Cell(1, 0, 2, "Ins", KeyEvent.KEYCODE_INSERT), Cell(1, 2, 2, "Home", KeyEvent.KEYCODE_MOVE_HOME),
            Cell(1, 4, 2, "PgUp", KeyEvent.KEYCODE_PAGE_UP), Cell(1, 8, 2, "↑", KeyEvent.KEYCODE_DPAD_UP),
            Cell(2, 0, 2, "Del", KeyEvent.KEYCODE_FORWARD_DEL), Cell(2, 2, 2, "End", KeyEvent.KEYCODE_MOVE_END),
            Cell(2, 4, 2, "PgDn", KeyEvent.KEYCODE_PAGE_DOWN), Cell(2, 6, 2, "←", KeyEvent.KEYCODE_DPAD_LEFT),
            Cell(2, 8, 2, "↓", KeyEvent.KEYCODE_DPAD_DOWN), Cell(2, 10, 2, "→", KeyEvent.KEYCODE_DPAD_RIGHT),
        ))

    /** The key at [x] of [width] across, in [row], or null for a gap. */
    fun cellAt(page: Page, x: Float, width: Float, row: Int): Cell? {
        if (width <= 0f || x < 0f || x >= width) return null
        val column = (x / width * page.columns).toInt()
        return page.cells.firstOrNull { it.row == row && column >= it.column && column < it.column + it.span }
    }

    /** Symbols go ten to a row, one over each key, in all three rows: thirty to a page (owner, 2026-12-02: the full width). */
    const val SYMBOL_COLUMNS = 10
    const val PER_SYMBOL_PAGE = SYMBOL_COLUMNS * ROWS

    /** Page [sub] of a group's [symbols]. */
    fun symbolPage(symbols: List<String>, sub: Int) = Page(SYMBOL_COLUMNS,
        symbols.drop(sub * PER_SYMBOL_PAGE).take(PER_SYMBOL_PAGE).mapIndexed { index, symbol ->
            Cell(index / SYMBOL_COLUMNS, index % SYMBOL_COLUMNS, 1, symbol, text = symbol)
        })

    /** How many pages a group of [count] symbols takes. */
    fun symbolPages(count: Int) = maxOf(1, (count + PER_SYMBOL_PAGE - 1) / PER_SYMBOL_PAGE)

    /** The page after [sub] of [pages], round to the first after the last, as the Sym panel turns them. */
    fun nextPage(sub: Int, pages: Int) = if (pages <= 0) 0 else (sub + 1) % pages

    /** The panel's two pages, in the order Sym goes through them: the symbols, then the special keys. */
    enum class Shown { Symbols, Keys }

    /** What Sym does: opens the panel on the symbols, then shows the special keys, then closes it (null), as on the Sym panel. */
    fun sym(shown: Shown?): Shown? = when (shown) {
        null -> Shown.Symbols
        Shown.Symbols -> Shown.Keys
        Shown.Keys -> null
    }

    /** What a phone key does to the panel: Sym goes on to its next page, Back closes it. */
    enum class PanelKey { Sym, Close }

    /**
     * Which phone keys the panel takes in exact typing: Sym (not with Alt, which keeps its own job, the next keyboard), and Back
     * while it's open. Every other key goes to the app as it always does in exact typing: the panel never picks from a key
     * press, where the Sym panel does (owner, 2026-12-02).
     */
    fun panelKey(code: Int, altOn: Boolean, open: Boolean): PanelKey? = when {
        code == KeyEvent.KEYCODE_SYM && !altOn -> PanelKey.Sym
        code == KeyEvent.KEYCODE_BACK && open -> PanelKey.Close
        else -> null
    }

    /** A move on the panel, from a swipe on the screen or the touchpad: sideways, up for a group's next page, down to close. */
    enum class Move { Next, Previous, PageNext, Close }

    /** Where the panel shows: a page, and on the symbols which group. */
    data class Place(val shown: Shown, val group: Int)

    /**
     * Where a sideways move goes from [shown] with group [group] of [groups] open: the next or the group before, as on the Sym
     * panel, and past the last group the special keys, then the first group again. Before the first group, the special keys too.
     */
    fun sideways(shown: Shown, group: Int, groups: Int, next: Boolean): Place {
        if (groups <= 0) return Place(Shown.Keys, 0)
        if (shown == Shown.Keys) return Place(Shown.Symbols, if (next) 0 else groups - 1)
        val to = group + if (next) 1 else -1
        return if (to < 0 || to >= groups) Place(Shown.Keys, 0) else Place(Shown.Symbols, to)
    }

    /** A swipe on the screen, [across] and [down] in px, [least] the shortest that counts: the Sym panel's directions. */
    fun swipe(across: Float, down: Float, least: Float): Move? = when {
        maxOf(Math.abs(across), Math.abs(down)) < least -> null
        // Left for the next, right for the one before, as on the Sym panel ([com.titankeys.engine.EmojiPages.swipe]).
        Math.abs(across) > Math.abs(down) -> if (across < 0) Move.Next else Move.Previous
        // Up for the next page; down closes the panel (owner, 2026-12-02).
        else -> if (down < 0) Move.PageNext else Move.Close
    }

    /** The header over the rows: the two pages' tabs, and the ✕. */
    enum class Header { Symbols, Keys, Close }

    /** The Sym key's column on the phone's keyboard, the third column from the right: the ✕ sits over it (owner, 2026-12-02). */
    val SYM_COLUMN = Layout.rows[2].indexOf(Layout.SYM)

    /** The tabs' columns: the symbols' over the first three keys, the special keys' over the next three. */
    const val TAB_COLUMNS = 3

    /**
     * What the header has over key column [column], counted as [KeyGeometry] does from 0 at the left: the symbols' tab over
     * Q to E, the special keys' over R to Y, and on the special keys the ✕ over Sym and Enter, so it is easy to hit at the edge.
     * The symbols have no ✕ (owner, 2026-12-02): Sym, Back or a swipe down closes them.
     */
    fun headerAt(column: Int, shown: Shown): Header? = when (column) {
        in 0 until TAB_COLUMNS -> Header.Symbols
        in TAB_COLUMNS until 2 * TAB_COLUMNS -> Header.Keys
        in SYM_COLUMN..SYM_COLUMN + 1 -> Header.Close.takeIf { shown == Shown.Keys }
        else -> null
    }

    /**
     * A long press on a key of the panel locks it, as a long press locks a chip (owner, 2026-12-02): the key goes down and stays
     * down, with no release, until a tap on it lets it go. A tap on any other key sends it once. A symbol that only goes in as text,
     * with no key on a PC's keyboard, can't be held down: its long press is a tap.
     */
    fun locksOnLongPress(locked: Boolean, holdable: Boolean) = !locked && holdable

    /** What a finger lifting off a key does. */
    enum class Lift { Send, Unlock, Nothing }

    /**
     * The lift of a finger on a key: [locked] whether the key was locked before this touch, [lockedNow] whether this touch's long
     * press locked it. A touch that locked it leaves it down; one on a locked key lets it go; any other sends the key once.
     */
    fun lift(locked: Boolean, lockedNow: Boolean): Lift = when {
        lockedNow -> Lift.Nothing
        locked -> Lift.Unlock
        else -> Lift.Send
    }

    /** One name for a key of the panel, whichever page it's on: its symbol, or its key code. */
    fun lockId(cell: Cell) = cell.text ?: "key ${cell.code}"
}
