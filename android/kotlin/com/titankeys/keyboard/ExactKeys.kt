package com.titankeys.keyboard

import android.view.KeyEvent

/**
 * Exact typing's panel (#176, owner's final spec, 2026-12-02): two pages, as the Sym panel has symbols then emoji. The special
 * keys, the keys a PC has and the Titan doesn't, on one screen in a PC's layout: F1 to F12 along the top, Ins, Home and PgUp over
 * Del, End and PgDn, and the arrows as an inverted T. Then the symbols, the Sym panel's own, in its groups. Sym opens the panel on
 * the symbols, as Sym does everywhere; a swipe up on exact typing's bar opens it on the special keys; a sideways swipe switches.
 * On the symbols, up and down turn a group's pages, as on the Sym panel, and the band's marks open a group.
 *
 * The layout is plain data, so a change of grouping is a change here only. A page is a grid of [ROWS] rows and its own number of
 * columns; a key takes [Cell.span] columns. The panel ([ExactPanel]) opens over the bar, like the Chinese bar's bigger menu, and
 * is only ever touched.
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

    /** Symbols go ten to a row, as the Sym panel's do over the letter keys. */
    const val SYMBOL_COLUMNS = 10
    const val PER_SYMBOL_PAGE = SYMBOL_COLUMNS * ROWS

    /** Page [sub] of a group's [symbols]. */
    fun symbolPage(symbols: List<String>, sub: Int) = Page(SYMBOL_COLUMNS,
        symbols.drop(sub * PER_SYMBOL_PAGE).take(PER_SYMBOL_PAGE).mapIndexed { index, symbol ->
            Cell(index / SYMBOL_COLUMNS, index % SYMBOL_COLUMNS, 1, symbol, text = symbol)
        })

    /** How many pages a group of [count] symbols takes. */
    fun symbolPages(count: Int) = maxOf(1, (count + PER_SYMBOL_PAGE - 1) / PER_SYMBOL_PAGE)

    /** The key at [x] of [width] across, in [row], or null for a gap. */
    fun cellAt(page: Page, x: Float, width: Float, row: Int): Cell? {
        if (width <= 0f || x < 0f || x >= width) return null
        val column = (x / width * page.columns).toInt()
        return page.cells.firstOrNull { it.row == row && column >= it.column && column < it.column + it.span }
    }

    /** A swipe on the screen, [across] and [down] in px, [least] the shortest that counts. */
    enum class Swipe { None, Up, Down, Left, Right }

    fun swipe(across: Float, down: Float, least: Float): Swipe = when {
        maxOf(Math.abs(across), Math.abs(down)) < least -> Swipe.None
        Math.abs(across) > Math.abs(down) -> if (across < 0) Swipe.Left else Swipe.Right
        else -> if (down < 0) Swipe.Up else Swipe.Down
    }

    /** Which page is open, and on the symbols which group and which of its pages. [groups] are the Sym panel's symbols. */
    class State(val groups: List<List<String>>) {
        var symbols = false
            private set
        var group = 0
            private set
        var sub = 0
            private set

        /** Opens on the symbols ([symbols] true: Sym) or the special keys (a swipe up), at the first group's first page. */
        fun open(symbols: Boolean) {
            this.symbols = symbols && groups.isNotEmpty()
            group = 0
            sub = 0
        }

        val page: Page get() = if (symbols) symbolPage(groups[group], sub) else SPECIAL

        /** How many pages the open group has, or 1 on the special keys. */
        val subPages get() = if (symbols) symbolPages(groups[group].size) else 1

        /**
         * Follows a swipe on the panel. Left goes to the symbols and right back to the special keys, as the next and the page
         * before; up and down turn a group's pages, up for the next, as on the Sym panel. True if another page shows.
         */
        fun swipe(swipe: Swipe): Boolean = when (swipe) {
            Swipe.Left -> !symbols && groups.isNotEmpty() && run { open(true); true }
            Swipe.Right -> symbols && run { open(false); true }
            Swipe.Up -> symbols && sub + 1 < subPages && run { sub++; true }
            Swipe.Down -> symbols && sub > 0 && run { sub--; true }
            Swipe.None -> false
        }

        /** A tap on a group's mark in the band. True if another group shows. */
        fun pickGroup(index: Int): Boolean {
            if (!symbols || index !in groups.indices || index == group) return false
            group = index
            sub = 0
            return true
        }
    }
}
