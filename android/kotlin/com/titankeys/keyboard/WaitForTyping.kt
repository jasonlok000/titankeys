package com.titankeys.keyboard

/**
 * A text box that waits for you (#134, #147, #148). Messaging apps select their message box as a chat opens, and a home screen
 * can keep its search box selected. With "Wait for me to start typing" on, or in an empty home search, such a box starts as if
 * Back had already been pressed: TitanKeys stays hidden and brushing the keys types nothing. The first key types and brings
 * TitanKeys up, and so does a tap on the box. Where TitanKeys' Scroll assistant is off, the keys still don't scroll in a waiting
 * box, as outside a box: the option never undoes that choice (owner, 2026-12-01).
 *
 * The decisions are here, apart from Android, so tests can reach them. The keyboard does the rest, as after Back.
 */
object WaitForTyping {
    /** From android.view.inputmethod.InputMethodManager, so that this can be tested without Android. */
    private const val SHOW_IMPLICIT = 1

    /**
     * Whether a field that starts now waits. Only a new box ([restarting] is the same one again) with the keyboard not up already:
     * a box you move to while typing doesn't wait. Never in exact typing, which keeps its own bar, nor in TitanKeys' own boxes
     * ([ownApp]: the guide and Settings).
     */
    fun waits(settingOn: Boolean, emptyHomeSearch: Boolean, editing: Boolean, restarting: Boolean, exact: Boolean, ownApp: Boolean,
        keyboardUp: Boolean): Boolean = (settingOn || emptyHomeSearch) && editing && !restarting && !exact && !ownApp && !keyboardUp

    /**
     * Whether a request to show the keyboard ends the wait. A tap on the box asks outright. An app that only hints, as some do as a
     * screen opens, or a change of the screen's setup, isn't you asking.
     */
    fun showEnds(flags: Int, configChange: Boolean): Boolean = !configChange && flags and SHOW_IMPLICIT == 0
}
