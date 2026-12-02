package com.titankeys.keyboard

/**
 * The items on the quick settings page of the Sym panel, each on a letter of its name that is easy to remember. Q, A and P stay
 * empty, because the touchpad does not read the outer columns well. A [label] fits one line on its key at any system font size.
 * A [title] is the setting's name in Settings, which shows in the strip at the bottom of the panel.
 */
enum class QuickSetting(val key: String, val label: String, val title: String) {
    Autocorrect("F", "Fix", "Fix typos as I type"),
    SwipeTyping("S", "Swipe", "Swipe to type words"),
    /** The whole bar: words, the Shift, Alt and Ctrl chips and the clip offer. W is the key it has always had. */
    SuggestionBar("W", "Bar", "Show the bar"),
    AutoCapitalise("C", "Caps", "Capital letter to start a sentence"),
    AutoPunctuation("D", "Dot", "Double Space types a full stop"),
    /** Haptics, never "vibration" in what people read (owner, 2026-12-02, #182). V is the key it has always had. */
    Vibration("V", "Hap", "Haptics"),
    HoldSymbols("H", "Hold", "Hold a letter for its symbol"),
    CursorControl("M", "Move", "Space taps move and select"),
    DoublePressLocks("L", "Lock", "Press twice to lock Shift and Alt"),
    /** On is the phone's own Scroll assistant for apps, the other way round from the setting that it changes. */
    ScrollAssistant("R", "Scrl", "Scroll assistant"),
    OpenSettings("O", "Open", "Open TitanKeys settings"),
    /** X as in cut and copy. It opens the clipboard page, and is no setting. */
    Clipboard("X", "Clip", "Clipboard"),
    ChangeKeyboard("K", "Kbd", "Change keyboard");

    companion object {
        /** The item on a letter key, or null if the key is blank. */
        fun on(key: String) = entries.firstOrNull { it.key == key }

        /**
         * Each item that is a typing setting a language page may leave out, and that page's row: LanguageSettings' FIXES, SWIPE,
         * CAPITALS, DOUBLE_SPACE and HOLD, by name, as the checks that build this file alone don't have LanguageSettings
         * (tests/languages checks the two agree).
         */
        private val ROWS = mapOf(
            Autocorrect to "fixes",
            SwipeTyping to "swipe",
            AutoCapitalise to "capitals",
            AutoPunctuation to "doubleSpace",
            HoldSymbols to "hold",
        )

        /**
         * The items that can't work in a language whose Settings page shows [rows] (LanguageSettings.rows): the panel leaves
         * their keys blank while that language types, as its page leaves the rows out (Fix and Hold in Chinese, say).
         */
        fun hiddenIn(rows: List<String>): Set<QuickSetting> = ROWS.filterValues { it !in rows }.keys
    }
}
