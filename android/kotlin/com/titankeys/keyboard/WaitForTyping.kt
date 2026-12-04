package com.titankeys.keyboard

/**
 * A text box that waits for you (#134, #147, #148). Messaging apps select their message box as a chat opens, and a home screen
 * can keep its search box selected. With "Wait for me to start typing" on, or in an empty home search, such a box starts as if
 * Back had already been pressed: TitanKeys stays hidden and brushing the keys types nothing. The first key types and brings
 * TitanKeys up, and so does a tap on the box. Where TitanKeys' Scroll assistant is off, the keys still don't scroll in a waiting
 * box, as outside a box: the option never undoes that choice (owner, 2026-12-01).
 *
 * On the home screen a box waits for the launcher itself (#181): Smart Launcher keeps a started input on a search box it isn't
 * showing, so TitanKeys typed into a box nobody could see and the launcher's own type-to-search never had the keys. Until the
 * launcher asks for the keyboard, its box counts as no box: the keys go to the launcher as from a hardware keyboard, and the
 * touchpad and the status are as with no field. A launcher that asks for the keyboard (its search opening) gets TitanKeys as usual.
 *
 * The decisions are here, apart from Android, so tests can reach them. The keyboard does the rest, as after Back.
 */
object WaitForTyping {
    /**
     * From android.view.inputmethod.InputMethod, so that this can be tested without Android. A show request's flags are
     * InputMethod's, not InputMethodManager's: this bit set means the user asked outright, as with a tap on the box. Before
     * 3.0.4's fix this read InputMethodManager.SHOW_IMPLICIT, which is the same bit the other way round, so a tap kept the box
     * waiting and the bar never came (#134).
     */
    const val SHOW_EXPLICIT = 1

    /**
     * Whether a field that starts now waits. Only a new box ([restarting] is the same one again) with the keyboard not up already:
     * a box you move to while typing doesn't wait. Never in exact typing, which keeps its own bar, nor in TitanKeys' own boxes
     * ([ownApp]: the guide and Settings).
     */
    fun waits(settingOn: Boolean, emptyHomeSearch: Boolean, editing: Boolean, restarting: Boolean, exact: Boolean, ownApp: Boolean,
        keyboardUp: Boolean): Boolean = (settingOn || emptyHomeSearch) && editing && !restarting && !exact && !ownApp && !keyboardUp

    /**
     * Whether a field that starts now on the home screen waits for the launcher to ask for the keyboard (#181). [onHome]: the
     * home app started it. [upOnHome]: TitanKeys is up from typing on the home screen already, as when the launcher's search moves
     * to another box: that launcher has asked. A keyboard still up from another app doesn't count: the home screen hasn't asked.
     */
    fun waitsForLauncher(onHome: Boolean, editing: Boolean, restarting: Boolean, exact: Boolean, upOnHome: Boolean): Boolean =
        onHome && editing && !restarting && !exact && !upOnHome

    /**
     * Whether a launcher's box is for writing, not its home search (#200). Kybd Launcher answers notifications in a box of its
     * own, which never asks for the keyboard, so the wait for the launcher (#181) kept TitanKeys hidden there. A box with a Send
     * action, sentence capitals or several lines is for writing: it's no home screen, and TitanKeys shows as in any app. A search
     * box (Smart Launcher's: plain text, Search action) stays the home screen's. [inputType] and [imeOptions] are EditorInfo's.
     */
    fun writingBox(inputType: Int, imeOptions: Int): Boolean {
        if (inputType and TYPE_MASK_CLASS != TYPE_CLASS_TEXT) return false
        return imeOptions and IME_MASK_ACTION == IME_ACTION_SEND ||
            inputType and (TYPE_TEXT_FLAG_CAP_SENTENCES or TYPE_TEXT_FLAG_MULTI_LINE) != 0
    }

    // From android.text.InputType and android.view.inputmethod.EditorInfo, so that this can be tested without Android.
    private const val TYPE_MASK_CLASS = 0x0000000f
    private const val TYPE_CLASS_TEXT = 0x00000001
    private const val TYPE_TEXT_FLAG_CAP_SENTENCES = 0x00004000
    private const val TYPE_TEXT_FLAG_MULTI_LINE = 0x00020000
    private const val IME_MASK_ACTION = 0x000000ff
    private const val IME_ACTION_SEND = 4

    /** What a request to show the keyboard does to a box that waits. */
    enum class AfterShow {
        /** It keeps waiting: the request isn't you, or the launcher, asking. */
        Waits,
        /** The launcher asked, so its box is a box again, but one that still waits for a key or a tap as any other ([waits]). */
        WaitsForTyping,
        /** The wait is over: TitanKeys shows and types. */
        Shows,
    }

    /**
     * What a show request does to a box that waits. [forLauncher]: the box waits for the launcher ([waitsForLauncher]);
     * [forTyping]: it would wait for a key or a tap anyway ([waits]). A change of the screen's setup is no one asking. A tap on the
     * box asks outright ([SHOW_EXPLICIT]) and ends any wait. An app's hint as its screen opens ends no wait for typing, but it is
     * the launcher asking for the keyboard, so its box takes keys from then on.
     */
    fun afterShow(forLauncher: Boolean, forTyping: Boolean, flags: Int, configChange: Boolean): AfterShow = when {
        configChange -> AfterShow.Waits
        flags and SHOW_EXPLICIT != 0 -> AfterShow.Shows
        forLauncher -> if (forTyping) AfterShow.WaitsForTyping else AfterShow.Shows
        else -> AfterShow.Waits
    }

    /**
     * The box TitanKeys was last up in, and when it went (#185). Android can start the same box again with the keyboard away for a
     * moment, as it does when TitanKeys switches its own language (a held Sym with two languages on changes Android's keyboard
     * list): that start isn't a new box, and must not wait, or the bar you were typing with hid at a long press of Sym. A box
     * starting within [againMillis] of TitanKeys going from it counts as still up.
     */
    class LastUp(private val againMillis: Long = AGAIN_MILLIS) {
        private var app: String? = null
        private var field = 0
        private var at = Long.MIN_VALUE

        /** TitanKeys went from box [field] of [app] at [at]: its window hid, or the box finished with it up. */
        fun left(app: String?, field: Int, at: Long) {
            this.app = app
            this.field = field
            this.at = at
        }

        /** Whether box [field] of [app], starting at [now], is the one TitanKeys was up in a moment ago. */
        fun again(app: String?, field: Int, now: Long): Boolean =
            app != null && app == this.app && field == this.field && now >= at && now - at <= againMillis
    }

    /** How soon after TitanKeys went from a box that box starting again is the same visit ([LastUp]). */
    const val AGAIN_MILLIS = 1_500L

    /** Whether a request to show the keyboard ends a wait for typing: a tap on the box asks outright. See [afterShow]. */
    fun showEnds(flags: Int, configChange: Boolean): Boolean = afterShow(false, true, flags, configChange) == AfterShow.Shows
}
