package com.titankeys.keyboard

import android.view.KeyEvent

/**
 * Exact typing's panel (#176), the owner's redesign of 2026-12-02: it works like the Sym panel. Sym once opens the symbols, the Sym
 * panel's own in its groups, on its own cells and band ([SymPanel]); Sym again shows the special keys, as the Sym panel goes from
 * the symbols to the emoji; Sym a third time closes it, and Back does too. A swipe up on exact typing's bar, on the screen or the
 * touchpad, opens it on the special keys. The special keys are the keys a PC has and the Titan doesn't, on one screen in a PC's
 * layout: F1 to F12 along the top, Ins, Home and PgUp over Del, End and PgDn, and the arrows as an inverted T.
 *
 * Sideways swipes go through the symbols' groups and then the special keys, round and round; up and down turn a group's pages.
 * The panel is only ever touched: the phone's own keys never pick from it, and go to the app as they always do in exact typing.
 *
 * The decisions are plain data and rules here, so the JVM checks reach them (tests/exact-panel). [ExactPanel] draws them.
 */
internal object ExactKeys {
    /** One key: [label] shows, and a tap sends the key [code]. */
    data class Cell(val row: Int, val column: Int, val span: Int, val label: String, val code: Int)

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

    /** A move on the panel, from a swipe on the screen or the touchpad. */
    enum class Move { Next, Previous, PageNext, PagePrevious }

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
        // Up for the next page.
        else -> if (down < 0) Move.PageNext else Move.PagePrevious
    }

    /** The header over the rows: the two pages' tabs, and the ✕. */
    enum class Header { Symbols, Keys, Close }

    /** The Sym key's column on the phone's keyboard, the third column from the right: the ✕ sits over it (owner, 2026-12-02). */
    val SYM_COLUMN = Layout.rows[2].indexOf(Layout.SYM)

    /** The tabs' columns: the symbols' over the first three keys, the special keys' over the next three. */
    const val TAB_COLUMNS = 3

    /**
     * What the header has over key column [column], counted as [KeyGeometry] does from 0 at the left: the symbols' tab over
     * Q to E, the special keys' over R to Y, the ✕ over Sym and Enter, so it is easy to hit at the edge, and nothing between.
     */
    fun headerAt(column: Int): Header? = when (column) {
        in 0 until TAB_COLUMNS -> Header.Symbols
        in TAB_COLUMNS until 2 * TAB_COLUMNS -> Header.Keys
        in SYM_COLUMN..SYM_COLUMN + 1 -> Header.Close
        else -> null
    }

    /** The keys that repeat while a finger holds them, as a held key does on a PC: the arrows, Del and the page keys. */
    fun repeats(code: Int) = code in REPEATING

    private val REPEATING = setOf(KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT,
        KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_FORWARD_DEL, KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_PAGE_UP,
        KeyEvent.KEYCODE_PAGE_DOWN)

    /**
     * A finger on a special key. A tap sends the key once when the finger lifts. A key that [repeats] goes out once [wait] ms
     * after the finger landed and then every [every] ms until it lifts, at Android's own key repeat wait and rate, as a held key
     * would; the lift then sends nothing more. Any other key sends once, at the lift, however long it was held.
     */
    class Hold(val code: Int, private val wait: Long, private val every: Long) {
        val repeating = repeats(code)
        /** How many presses have gone out. */
        var sent = 0
            private set

        /** How many presses are due when the finger has been down [held] ms: the caller sends them and then calls [sentAll]. */
        fun due(held: Long): Int {
            if (!repeating || held < wait) return 0
            return (1 + (held - wait) / every).toInt() - sent
        }

        fun sentAll(count: Int) {
            sent += count
        }

        /** When the next press is due, in ms after the finger landed. */
        fun nextAt(): Long = wait + sent * every

        /** The finger lifted on the key: true if the key goes out now, once (a tap, or a key that doesn't repeat). */
        fun liftSends() = sent == 0
    }
}
