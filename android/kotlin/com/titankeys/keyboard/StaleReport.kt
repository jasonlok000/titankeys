package com.titankeys.keyboard

/**
 * A cursor report that may still come for a request [ConnectionEditor] gave up on (#144).
 *
 * Reports carry no request ID, so a late one must be thrown away, not taken as the answer to the next request. Until 3.0.4 the
 * keyboard waited for that late report with no end: if it never came, every later request failed at once, in every app, until
 * TitanKeys restarted. Corrections stopped being confirmed and each key read the app's text over and over, which showed as lag
 * that built up and stayed. Now the wait ends after [LIMIT_MILLIS], and at every new text box.
 */
internal class StaleReport(private val now: () -> Long) {
    private var since = NONE

    /** A request was given up on: its report may still come. */
    fun expect() {
        since = now()
    }

    /** A new text box: a report for the old one can't be told apart, and is no reason to wait. */
    fun clear() {
        since = NONE
    }

    /** True while a given-up request's report may still come, so a new request must wait. */
    val waiting: Boolean
        get() {
            if (since != NONE && now() - since >= LIMIT_MILLIS) since = NONE
            return since != NONE
        }

    /** A report came: true when it's the late one, which it then uses up. */
    fun takeReport(): Boolean {
        val late = waiting
        since = NONE
        return late
    }

    companion object {
        /** How long a late report is waited for. A report normally follows its request within a frame or two. */
        const val LIMIT_MILLIS = 1_000L
        private const val NONE = Long.MIN_VALUE
    }
}
