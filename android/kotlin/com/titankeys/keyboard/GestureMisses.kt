package com.titankeys.keyboard

import kotlin.math.abs
import kotlin.math.hypot

/**
 * A gesture that was tried and didn't count, and why (#179, owner, 2026-12-02): double space, triple space, the flicks to delete
 * and to pick, and swipes that recognised no word. Each goes in the bug report's typing log as a line, with no text, and into
 * Sharing's daily totals as a count per gesture and reason, next to the gestures that worked (docs/analytics.md §3).
 *
 * [startedAt] is when the try began, so the log can be read next to its touch. [asWord] is true for a stroke that went on to the
 * swipe engine as a word: it may have been a word all along, so it's only in the log, and a count comes only if no word came of
 * it, as a swipe with no word.
 */
data class GestureMiss(val gesture: String, val reason: String, val startedAt: Long, val asWord: Boolean = false) {
    /** Its key in Sharing's daily totals: fixed strings only, so no word can become one. */
    val key get() = "gesture.$gesture.missed.$reason"

    companion object {
        const val DOUBLE_SPACE = "doubleSpace"
        const val TRIPLE_SPACE = "tripleSpace"
        const val FLICK_DELETE = "flickDelete"
        const val FLICK_PICK = "flickPick"
        const val SWIPE = "swipe"
        val GESTURES = listOf(DOUBLE_SPACE, TRIPLE_SPACE, FLICK_DELETE, FLICK_PICK, SWIPE)

        /** Not far enough. */
        const val TOO_SHORT = "tooShort"
        /** Too far, or too long a path, for a flick. */
        const val TOO_LONG = "tooLong"
        /** Too slow: a flick that took too long, a tap held too long, or too long a gap between taps. */
        const val TOO_SLOW = "tooSlow"
        /** Taps too close together, or a first tap too soon after the touch before it. */
        const val TOO_SOON = "tooSoon"
        /** A tap that moved, or taps too far apart. */
        const val TOO_FAR = "tooFar"
        /** Started or ended outside where the gesture counts. */
        const val OUTSIDE_ZONE = "outsideZone"
        /** Not straight enough, or the wrong way. */
        const val NOT_STRAIGHT = "notStraight"
        /** Started in the pause after a key press, when a touch has to go further to count. */
        const val AFTER_KEY = "afterKey"
        /** A finger resting on the keys, which has to go further to count. */
        const val RESTING = "resting"
        /** A swipe the engine recognised no word in. */
        const val NO_WORD = "noWord"
        val REASONS = listOf(TOO_SHORT, TOO_LONG, TOO_SLOW, TOO_SOON, TOO_FAR, OUTSIDE_ZONE, NOT_STRAIGHT, AFTER_KEY, RESTING, NO_WORD)
    }
}

/**
 * Why [points], a stroke that tried to be a flick up to pick a word and wasn't one ([PickFlick.place] says null), didn't count, or
 * null when it was no try at all. A try goes mostly up, at least half a row. One from outside the zone (above the bottom row
 * while swipe typing is on) is a try only if it was a pick flick in every other way, so the log shows flicks that started just
 * too high (#118: with swiping on, flicks seemed not to register).
 */
internal fun pickFlickMiss(points: List<Sample>, anywhere: Boolean): String? {
    val first = points.firstOrNull() ?: return null
    val last = points.last()
    val up = (first.y - last.y) * 4
    val across = (last.x - first.x) * 10
    if (up < PICK_MISS_ROWS || abs(across) > up) return null
    if (PickFlick.place(points, anywhere) != null) return null
    if (PickFlick.place(points, anywhere = true) != null) return GestureMiss.OUTSIDE_ZONE
    if (!anywhere && first.y < PickFlick.BOTTOM_ROW_TOP) return null
    val path = points.zipWithNext { a, b -> hypot((b.x - a.x) * 10, (b.y - a.y) * 4) }.sum()
    return when {
        up < PickFlick.MIN_ROWS -> GestureMiss.TOO_SHORT
        path > PickFlick.maxPath(first) -> GestureMiss.TOO_LONG
        flickMillis(points) > PickFlick.MAX_MILLIS -> GestureMiss.TOO_SLOW
        else -> GestureMiss.NOT_STRAIGHT
    }
}

/** A stroke this far up, in rows, may be a try at a flick to pick. */
private const val PICK_MISS_ROWS = .4f

/**
 * How a flick up to pick a word feels as it goes (#118, owner, 2026-12-02): a glow under the bar word it would pick, growing as
 * the flick grows and full once it counts, as the Space gestures' glow does; and the delete flick's crunch for each key it crosses
 * while it may still be a pick. Only where a pick could count: see [begin].
 */
internal class PickFlickFeel {
    /** The bar place, 0 the left, the stroke would pick, while it may still be a pick flick; -1 otherwise. */
    var place = -1
        private set
    /** How strong its glow is, 0 to 1: 1 only once it counts. */
    var strength = 0f
        private set
    private var allowed = false
    private var anywhere = false
    /** It stopped being a pick flick, so it stays off until the next stroke. */
    private var broken = false

    /** A new stroke. [allowed] is false where a pick can't count, so nothing shows; [anywhere] as for [PickFlick.place]. */
    fun begin(allowed: Boolean, anywhere: Boolean) {
        this.allowed = allowed
        this.anywhere = anywhere
        broken = false
        place = -1
        strength = 0f
    }

    /** True while the stroke may be a pick flick and has shown it: its keys crunch, and a word swipe's trail waits. */
    val showing get() = place >= 0

    /** The stroke so far, [points], all of its valid ones. Returns whether [place] or [strength] changed. */
    fun move(points: List<Sample>): Boolean {
        if (!allowed || broken) return false
        val first = points.firstOrNull() ?: return false
        val last = points.last()
        val up = (first.y - last.y) * 4
        val before = place to strength
        if (up < SHOW_ROWS) return false
        val counts = PickFlick.place(points, anywhere)
        if (counts != null) {
            place = counts
            strength = 1f
        } else if (may(points, up)) {
            place = (first.x * 3).toInt().coerceIn(0, 2)
            strength = GROWING * (up / PickFlick.MIN_ROWS).coerceAtMost(1f)
        } else {
            broken = true
            place = -1
            strength = 0f
        }
        return (place to strength) != before
    }

    /** Whether the stroke so far could still become a pick flick if it went on up. */
    private fun may(points: List<Sample>, up: Float): Boolean {
        val first = points.first()
        val last = points.last()
        if (!anywhere && first.y < PickFlick.BOTTOM_ROW_TOP || up >= PickFlick.MIN_ROWS) return false
        val across = (last.x - first.x) * 10
        val path = points.zipWithNext { a, b -> hypot((b.x - a.x) * 10, (b.y - a.y) * 4) }.sum()
        return abs(across) <= PickFlick.SLOPE * up && path <= PickFlick.maxPath(first) && path <= PickFlick.WANDER * hypot(across, up)
            && flickMillis(points) <= PickFlick.MAX_MILLIS
    }

    /** The stroke lifted or was cancelled. */
    fun end() {
        place = -1
        strength = 0f
        broken = true
    }

    private companion object {
        /** It shows once it has gone this far up, in rows, so a touch that only lands shows nothing. */
        const val SHOW_ROWS = .25f
        /** As strong as it gets before it counts: full is kept for a flick that counts. */
        const val GROWING = .7f
    }
}
