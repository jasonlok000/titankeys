package com.titankeys.keyboard

/**
 * While an engine's code is being built (Chinese, Japanese, Korean, Telex, Hindi), its row on the bar always shows (owner,
 * 2026-12-01, #135, option B): on an empty home search, in apps where the user hid the bar, and with the suggestion bar off. The
 * code never goes into the field, so without the row you'd type blind and Space would commit a choice you never saw. Only the
 * row shows: the code takes the whole bar, so no words and no next-word starters come with it, and once the code is picked or
 * cleared the bar hides again where it was hidden.
 */
object CodeRow {
    /**
     * Whether the bar shows: where it's [allowed] (the setting, the empty home search, the app's own choice), while a code is
     * being built ([code]), or while a held Sym's [switcher] is open (owner, 2026-12-02, [SymWhereHidden]); never in exact typing
     * ([exact]), which has its own bar.
     */
    fun barShown(allowed: Boolean, code: Boolean, exact: Boolean, switcher: Boolean = false) = (allowed || code || switcher) && !exact
}
