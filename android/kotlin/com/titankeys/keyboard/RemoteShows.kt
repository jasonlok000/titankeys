package com.titankeys.keyboard

/**
 * When the keyboard shows itself again in a remote desktop app (ExactTyping.REMOTE_APPS, #176). AnyDesk asks to hide the keyboard
 * many times a second in bursts, and TitanKeys showed itself again after each: right after each round of that tug-of-war, AnyDesk's
 * remote screen failed to get pictures and washed out (owner's recording, 2026-12-02). So in these apps:
 * - The app's own hide is never answered with a show: only the user's key press or panel action brings the bar back ([user]).
 * - That show waits until the app's hides have been quiet for [quietMillis], and goes once for the burst.
 *
 * Terminals keep showing as before. Debug's log counts the shows and hides in each second ([count]) to compare recordings.
 */
class RemoteShows(private val quietMillis: Long = QUIET_MILLIS) {
    private var lastHide = Long.MIN_VALUE / 2
    /** The app hid the keyboard, and no show has come since. */
    private var appHid = false
    /** The user pressed a key or worked the panel since that hide: one show is owed. */
    private var userWants = false

    /** The keyboard's window hid at [now]. Returns a second's counts for Debug's log when one ended ([count]). */
    fun hidden(now: Long): String? {
        lastHide = now
        appHid = true
        return count(now, show = false)
    }

    /** The keyboard's window showed at [now]: whatever was owed is paid. Returns a second's counts as [hidden] does. */
    fun shown(now: Long): String? {
        appHid = false
        userWants = false
        return count(now, show = true)
    }

    /** The user pressed a key or worked the panel: the bar may come back for it. */
    fun user() {
        userWants = true
    }

    /**
     * A show the keyboard would make at [now]: [DROP] if nobody but the app's own hide asked for it, 0 to show now, or how many ms
     * to wait until the app's hides have been quiet long enough (ask again then: a hide in between pushes it back).
     */
    fun ask(now: Long): Long {
        if (appHid && !userWants) return DROP
        return maxOf(0L, lastHide + quietMillis - now)
    }

    private var second = Long.MIN_VALUE
    private var shows = 0
    private var hides = 0
    /** The last full second's counts, as Debug logs them, until the next one ends. */
    var lastSecond: String? = null
        private set

    /** Counts a show or a hide in its second. Returns the second before's line when [now] starts a new one, else null. */
    fun count(now: Long, show: Boolean): String? {
        val at = now / 1000
        var ended: String? = null
        if (at != second) {
            if (second != Long.MIN_VALUE && shows + hides > 0) ended = "remote app: $shows shows, $hides hides in a second".also { lastSecond = it }
            second = at
            shows = 0
            hides = 0
        }
        if (show) shows++ else hides++
        return ended
    }

    companion object {
        const val QUIET_MILLIS = 300L
        const val DROP = -1L
    }
}
