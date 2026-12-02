package com.titankeys.keyboard

/**
 * When Back is the keyboard's, apart from Android: no Android types here, so its checks run on a plain JVM
 * (tests/back-rule).
 */
object BackRule {
    /**
     * Key Mapper replays every Back about 15 ms after its release. A Back pushed within this long of the release of one the
     * keyboard handled is that replay. A person's own second push comes later than this, and is a new Back (#125: the old
     * 250 ms from the push ate a quick second Back).
     */
    const val ECHO_MILLIS = 50L

    /** Whether a Back pushed at [downAt] is the replay of the handled Back released at [releasedAt] (both uptime). */
    fun isEcho(downAt: Long, releasedAt: Long): Boolean = downAt >= releasedAt && downAt - releasedAt < ECHO_MILLIS

    /**
     * Whether the keyboard is really on screen for Back: Android's flag that the input view is shown, and its window shown and
     * not hidden since. The flag alone stayed true after Android had hidden the keyboard, and a Back taken to hide a keyboard
     * already gone did nothing (#125).
     */
    fun onScreen(inputViewShown: Boolean, windowShown: Boolean): Boolean = inputViewShown && windowShown
}

/**
 * An app hid the keyboard itself, as Google Maps does (#189): TitanKeys then brought itself back a moment later, when the app
 * started its box again, and the app's hide was undone. Now a box the app hid stays hidden as after Back, until a key, a tap or
 * the app's own show; the touchpad hold may keep the status on, with no bar. The same box starting again soon after counts too.
 */
class AppHide {
    private var app: String? = null
    private var field = 0
    private var at = 0L

    /** The app hid the keyboard in its box [field] at [now]. */
    fun hid(app: String?, field: Int, now: Long) {
        this.app = app
        this.field = field
        at = now
    }

    /** A tap or the app's own show: the box is no longer one the app hid. */
    fun clear() {
        app = null
    }

    /** Whether a box starting now, [restarting] or anew, is the one the app hid: it stays hidden. */
    fun keepsHidden(app: String?, field: Int, restarting: Boolean, now: Long): Boolean {
        val same = this.app != null && app == this.app && field == this.field
        if (!same) return false
        return restarting || now - at in 0 until KEEP_MILLIS
    }

    companion object {
        /** How long after the app's hide a new start of the same box is still that box, not the user coming back to it. */
        const val KEEP_MILLIS = 3000L

        /**
         * Whether a hide of the keyboard's window is the app's own: in a box that isn't exact typing (AnyDesk's own keyboard
         * button hides and a key brings the bar back, by design), not one TitanKeys asked for (Back, a waiting box, the switcher's
         * return: [hiddenByUs]), not Teams' hide and show ([recycling]), and not the previous app's late hide ([stale]).
         */
        fun isAppsOwn(editing: Boolean, exact: Boolean, hiddenByUs: Boolean, recycling: Boolean, stale: Boolean) =
            editing && !exact && !hiddenByUs && !recycling && !stale
    }
}
