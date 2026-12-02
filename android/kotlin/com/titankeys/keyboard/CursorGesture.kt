package com.titankeys.keyboard

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

/**
 * Tells the gestures that control the cursor from every other touch on the bottom row. All begin with a quick tap
 * anywhere on the row. If a second touch lands just after it and lifts quickly, that selects the word at the cursor.
 * If the second touch is held and dragged sideways or up, that moves the cursor. If a third touch lands just after two
 * quick taps and is dragged sideways or up, that selects words. Up takes the finger onto the letter rows, which the
 * touchpad reads better than the bottom row, and [CursorMode] follows it there.
 *
 * A held touch registers as soon as it has stayed down for [REGISTER_MILLIS], before any slide: see [held]. That is when the
 * keyboard shows the gesture on the strip and plays its feel. Three quick taps pick the word at the cursor with no slide, after the
 * same wait as two: see [tripled]. A resting finger's series of short touches looks like three taps, and its fourth calls them off.
 *
 * The touchpad reports one point only, and a resting finger is reported again as short touches at the same place,
 * which look like repeated taps. So the first tap must come alone, a double tap only counts once [CONFIRM_MILLIS]
 * have passed with no third touch, and a third touch that lifts without a drag does nothing. A wrong selection is
 * worse than a missed one, so anything in doubt does nothing. Distances are in key widths and rows, as in [Contact].
 * The numbers come from recordings of these gestures on a Titan 2 Elite.
 *
 * The touchpad stops at the middle of the Space row, so a tap low on Space is often not felt at all. The taps may also
 * land just above Space: anywhere on C, V, B and N. A touch that lands there is the start of a word as often as not, so there only a sideways drag counts,
 * never one up.
 */
class CursorGesture {
    /** A touch that began to drag sideways, from where it [landed]. After three touches it selects [words]. */
    data class Drag(val landed: Sample, val words: Boolean)

    private sealed interface State {
        data object Idle : State
        class FirstTouch(val landed: Sample) : State {
            var travel = 0f
        }
        /** [taps] quick taps are over, and another touch can still land. A third touch or a key press calls off two. */
        class Tapped(val taps: Int, val landed: Sample, val lifted: Long) : State
        /** The touch that came after [taps] quick taps. */
        class NextTouch(val taps: Int, val landed: Sample, val gap: Long, val tapLanded: Sample) : State {
            var registered = false
            var last = landed
            var across = 0f
            var up = 0f
            var travel = 0f
        }
    }

    private var state: State = State.Idle

    /** Double Space: two taps pick the word, and a tap then a held drag moves the cursor. Its own setting (#120). */
    var doubles = true
    /** Triple Space: three taps pick the word, and two taps then a held drag select words. Its own setting (#120). */
    var triples = true
    /** A touch that lands before this time can't be a first tap. */
    private var firstTapFrom = 0L
    /** When the touch that is down now landed, so its lift knows how long it lasted. */
    private var landedAt = 0L
    /** Where it landed, how far it has gone, whether it could count and came alone, for telling a missed tap (#179). */
    private var landed: Sample? = null
    private var travel = 0f
    private var landedCounting = false
    private var landedAlone = false
    /** The touch started a drag, so it is no missed tap. */
    private var dragged = false
    /** The last touch that may have been a tap near Space, for the next one to be judged with: see [judgeMiss]. */
    private var lastTap: TapTry? = null
    /** When a key last called the taps off. */
    private var keyAt = Long.MIN_VALUE / 2
    /** Two taps that missed, held until a third touch shows whether they were the start of a triple: see [takeMiss]. */
    private var heldMiss: GestureMiss? = null
    private var miss: GestureMiss? = null

    /** A touch that may have been a tap near Space: where it [landed], when it [lifted], how long it was [held] and so on. */
    private class TapTry(val landed: Sample, val lifted: Long, val held: Long, val travel: Float, val taps: Int,
                         val counting: Boolean, val alone: Boolean)

    /** True after an [up] that finished three quick taps on Space, for [confirmTriple] to check after [CONFIRM_MILLIS]. */
    var tripled = false
        private set

    /** True while a second or third touch is down that may still become a gesture, for the keyboard to check [held] after a while. */
    val touchPending get() = state is State.NextTouch

    /** The quick taps that the last [up] finished, 1 to 3, for the strip's Space glow, or 0 when it finished none. */
    val tapped get() = (state as? State.Tapped)?.taps ?: 0

    /** Where the last of those taps landed. */
    val tappedLanded get() = (state as? State.Tapped)?.landed

    /** The quick taps before the touch that is down now: 2 when it is the third touch, which picks the word as it lands. */
    val tapsBefore get() = (state as? State.NextTouch)?.taps ?: 0

    /**
     * Once the second or third touch has stayed down for [REGISTER_MILLIS] by [now], the count of touches so far: 2 for a tap then
     * a held touch (steering), 3 for two taps then a held touch (picking words). It answers once, and 0 otherwise. A resting
     * finger's touches last about 40 ms, so they never get this far.
     */
    fun held(now: Long): Int {
        val current = state as? State.NextTouch ?: return 0
        if (current.registered || now - current.landed.time < REGISTER_MILLIS) return 0
        if (!(if (current.taps == 2) triples else doubles)) return 0
        current.registered = true
        return current.taps + 1
    }

    /** A finger landed. [counts] is false for a touch that can't type, such as one in the pause after a key press. */
    fun down(sample: Sample, counts: Boolean) {
        val previous = state
        landedAt = sample.time
        landed = sample
        travel = 0f
        dragged = false
        landedCounting = counts
        landedAlone = sample.time >= firstTapFrom
        state = when {
            !counts || !sample.valid || !inZone(sample.x, sample.y) -> State.Idle
            // A fourth touch is a resting finger's series, which never makes a gesture. Only one that follows the third as a
            // series would: a touch long after a triple is a new first tap (owner, 2026-11-12: a triple left the next touch dead).
            previous is State.Tapped && previous.taps == 3 && follows(previous, sample) -> State.Idle
            // With Triple Space off, a touch after two taps calls them off and starts nothing.
            previous is State.Tapped && previous.taps == 2 && !triples && follows(previous, sample) -> State.Idle
            previous is State.Tapped && follows(previous, sample) -> State.NextTouch(previous.taps, sample, sample.time - previous.lifted, previous.landed)
            sample.time >= firstTapFrom -> State.FirstTouch(sample)
            else -> State.Idle
        }
        // Two taps that missed and a third that follows them are a triple's try, judged at its lift; otherwise they were a double's.
        val held = heldMiss
        heldMiss = null
        val follows = lastTap?.let { it.taps == 2 && sample.time - it.lifted in 0..MAX_DRAG_GAP_MILLIS } == true
        if (held != null && !follows) miss = held
    }

    /** Returns a [Drag] once this movement makes the second or third touch a sideways drag. */
    fun move(samples: List<Sample>): Drag? {
        for (sample in samples) {
            val current = state
            landed?.let { if (sample.valid) travel = max(travel, distance(it, sample)) }
            if (!sample.valid) {
                state = State.Idle
                return null
            }
            if (current is State.FirstTouch) current.travel = max(current.travel, distance(current.landed, sample))
            if (current !is State.NextTouch) continue
            // The touchpad reports one point, so a second finger shows up as a sudden jump and not as a drag.
            if (distance(current.last, sample) > JUMP_KEYS) {
                state = State.Idle
                continue
            }
            current.last = sample
            current.across = max(current.across, abs(sample.x - current.landed.x) * 10)
            current.up = max(current.up, (current.landed.y - sample.y) * 4)
            current.travel = max(current.travel, distance(current.landed, sample))
            // This looks at how far the path has gone, because a drag can go left and right and end near its start.
            // Above Space a drag up is a word, so there only a sideways one counts.
            val onSpace = current.landed.y >= BOTTOM_ROW_TOP
            val sideways = current.across >= DRAG_KEYS && current.across >= (if (onSpace) SIDEWAYS else ABOVE_SIDEWAYS) * current.up
            if (onSpace && current.up >= UP_ROWS || sideways) {
                state = State.Idle
                val words = current.taps == 2
                dragged = true
                return if (if (words) triples else doubles) Drag(current.landed, words) else null
            }
        }
        return null
    }

    /** The finger lifted at [time]. Returns true if this finished two quick taps, for [confirm] to check later. */
    fun up(samples: List<Sample>, time: Long): Boolean {
        val picks = lift(samples, time)
        judgeMiss(time, picks)
        return picks
    }

    private fun lift(samples: List<Sample>, time: Long): Boolean {
        move(samples)
        val current = state
        // The next first tap must come alone: after a touch that may have been part of a gesture, or a resting finger's touch.
        // A tap that the rules already left out doesn't start the wait again, so quick taps on Space never shut the gestures out
        // for as long as they go on (owner, 2026-11-12: many taps in an empty field felt locked out).
        if (current !is State.Idle || time - landedAt <= RESTING_TOUCH_MILLIS) firstTapFrom = max(firstTapFrom, time + ALONE_MILLIS)
        state = State.Idle
        tripled = false
        twoAbove = false
        // A third quick tap, after two quick ones, picks the word at the cursor once no fourth touch follows. Unlike two taps, three
        // count anywhere in the zone, also above Space: the touchpad barely feels the lower half of Space, so taps land on the row
        // above, and three quick taps there with no press between them are no typing.
        if (current is State.NextTouch && current.taps == 2 && time - current.landed.time <= SECOND_TAP_MILLIS && current.travel < TAP_KEYS
            && current.gap <= MAX_GAP_MILLIS) {
            state = State.Tapped(3, current.landed, time)
            tripled = true
            return false
        }
        if (current is State.FirstTouch && time - current.landed.time <= FIRST_TAP_MILLIS && current.travel < TAP_KEYS) {
            state = State.Tapped(1, current.landed, time)
        }
        // A third touch that lifts here ends with nothing, as it would in a resting finger's series.
        if (current is State.NextTouch && current.taps == 1 && time - current.landed.time <= SECOND_TAP_MILLIS && current.travel < TAP_KEYS) {
            state = State.Tapped(2, current.landed, time)
            // A double tap by itself selects a word only on Space, after today's gap. Above Space, or after a longer gap,
            // two taps can only lead on to a drag that selects: two quick taps on V or B must never select a word.
            val picks = doubles && current.gap <= MAX_GAP_MILLIS && current.landed.y >= BOTTOM_ROW_TOP && current.tapLanded.y >= BOTTOM_ROW_TOP
            twoAbove = !picks
            return picks
        }
        return false
    }

    /** The last lift ended two quick taps that pick nothing, as above Space. Only the guide asks, to say so. */
    var twoAbove = false
        private set

    /** True if two taps that pick nothing still stand, with no third touch, [CONFIRM_MILLIS] after they lifted. Used once. */
    fun confirmTwoAbove(): Boolean {
        if (!twoAbove || (state as? State.Tapped)?.taps != 2) return false
        twoAbove = false
        return true
    }

    /** True if the double tap still stands [CONFIRM_MILLIS] after it lifted. It can only be used once. */
    fun confirm(): Boolean {
        if ((state as? State.Tapped)?.taps != 2 || !doubles) return false
        state = State.Idle
        return true
    }

    /** True if the triple tap still stands [CONFIRM_MILLIS] after it lifted, with no fourth touch. It can only be used once. */
    fun confirmTriple(): Boolean {
        if ((state as? State.Tapped)?.taps != 3) return false
        state = State.Idle
        return true
    }

    /**
     * A touch near Space lifted at [time]; [picks] is what [up] answers. Two quick taps near Space that made no double tap, or a
     * third after two that made no triple, missed (#179): the reason is the first rule they broke. A double's miss waits for the
     * next touch, as a third that follows makes it a triple's try instead. Anything that may be a resting finger, or that slid, is
     * no try.
     */
    private fun judgeMiss(time: Long, picks: Boolean) {
        val at = landed ?: return
        landed = null
        val held = time - landedAt
        val taps = (state as? State.Tapped)?.taps ?: 0
        val tapLike = !dragged && at.valid && held in RESTING_TOUCH_MILLIS + 1..MISS_TAP_MILLIS && travel < MISS_TAP_KEYS &&
            at.y >= ZONE_TOP - MISS_MARGIN && at.x >= ZONE_LEFT - MISS_MARGIN && at.x < ZONE_RIGHT + MISS_MARGIN
        val before = lastTap
        lastTap = if (tapLike) TapTry(at, time, held, travel, taps, landedCounting, landedAlone) else null
        if (!tapLike || before == null) return
        val gap = at.time - before.lifted
        if (gap !in 0..MISS_GAP_MILLIS || abs(at.x - before.landed.x) * 10 > MISS_APART_KEYS) return
        val triple = before.taps == 2
        // After two taps, a third only tries a triple while one could still come: later, the two have already done their job.
        if (triple && gap > MAX_DRAG_GAP_MILLIS) return
        if (if (triple) taps == 3 || !triples else picks || !doubles) return
        val reason = when {
            !before.counting || !landedCounting || keyAt >= before.landed.time - AFTER_KEY_MILLIS -> GestureMiss.AFTER_KEY
            !inZone(before.landed.x, before.landed.y) || !inZone(at.x, at.y) -> GestureMiss.OUTSIDE_ZONE
            // Two taps pick the word only on Space itself; above it they can only lead on to a drag.
            !triple && (before.landed.y < BOTTOM_ROW_TOP || at.y < BOTTOM_ROW_TOP) -> GestureMiss.OUTSIDE_ZONE
            gap < MIN_GAP_MILLIS || before.taps == 0 && !before.alone -> GestureMiss.TOO_SOON
            gap > MAX_GAP_MILLIS || before.taps == 0 && before.held > FIRST_TAP_MILLIS || held > SECOND_TAP_MILLIS -> GestureMiss.TOO_SLOW
            before.travel >= TAP_KEYS || travel >= TAP_KEYS || abs(at.x - before.landed.x) * 10 > MAX_APART_KEYS -> GestureMiss.TOO_FAR
            else -> return
        }
        // A missed triple starts over; after a missed double, the next tap may try again with this one.
        if (triple) lastTap = null
        val missed = GestureMiss(if (triple) GestureMiss.TRIPLE_SPACE else GestureMiss.DOUBLE_SPACE, reason, before.landed.time)
        if (triple) miss = missed else heldMiss = missed
    }

    /**
     * The double or triple tap on Space that was tried and missed, since the last call, or null (#179). A double's waits for the
     * next touch or key, so ask after each landing and lift.
     */
    fun takeMiss(): GestureMiss? = miss.also { miss = null }

    /** A key press or something else interrupted the touchpad at [time]. */
    fun cancel(time: Long) {
        keyAt = time
        lastTap = null
        heldMiss?.let { miss = it }
        heldMiss = null
        state = State.Idle
        firstTapFrom = max(firstTapFrom, time + AFTER_KEY_MILLIS)
    }

    /**
     * Whether the taps so far may still become a gesture at [now], so a tap key must not type them yet. Taps wait only while
     * another touch could still follow them: two or three taps never leave a tap key waiting for good.
     */
    fun deciding(now: Long) = when (val current = state) {
        is State.Tapped -> now < current.lifted + if (current.taps >= 2) MAX_DRAG_GAP_MILLIS else MAX_GAP_MILLIS
        is State.NextTouch -> true
        else -> false
    }

    private fun follows(tap: State.Tapped, next: Sample) =
        next.time - tap.lifted in MIN_GAP_MILLIS..MAX_DRAG_GAP_MILLIS && abs(next.x - tap.landed.x) * 10 <= MAX_APART_KEYS

    private fun distance(a: Sample, b: Sample) = hypot((b.x - a.x) * 10, (b.y - a.y) * 4)

    companion object {
        const val BOTTOM_ROW_TOP = .75f
        /** How long each tap may last. Real first taps took up to 105 ms and real second taps up to 191 ms. */
        private const val FIRST_TAP_MILLIS = 130L
        private const val SECOND_TAP_MILLIS = 200L
        /** A touch that moves this far is not a tap. */
        private const val TAP_KEYS = .3f
        /** Real gaps between the taps took 37 to 124 ms. Shorter than the settle time, a key press can still cancel the first. */
        private const val MIN_GAP_MILLIS = Contact.SETTLE_MILLIS
        private const val MAX_GAP_MILLIS = 150L
        /**
         * A touch that goes on to drag may come this long after the tap before it. In the owner's recording two real
         * gestures came 153 and 173 ms after their taps; in the raw logs the longer gap took no typed words.
         */
        private const val MAX_DRAG_GAP_MILLIS = 200L
        /** Real taps of a pair landed up to 0.61 keys apart. */
        private const val MAX_APART_KEYS = 1f
        /**
         * The first tap must come this long after the touch before it, which also leaves out a resting finger's series. It was
         * 200 ms; in the owner's logs 7 failed steers came 155 to 191 ms after a lift, and 150 ms adds about 0.09 false triggers
         * per 1,000 words (owner, 2026-11-12). Below about 140 ms, double taps on the Shift and ▦ spots would pick words.
         */
        internal const val ALONE_MILLIS = 150L
        /** A resting finger's touches last about this long; a tap that the rules left out and lasted longer is no rest. */
        private const val RESTING_TOUCH_MILLIS = 40L
        /** The first tap must come this long after a key press. */
        private const val AFTER_KEY_MILLIS = 500L
        /** A second or third touch that stays down this long registers, before any slide. Resting touches last about 40 ms. */
        const val REGISTER_MILLIS = 70L
        /** How long a double tap waits for a third touch, which would make it part of a series or a word drag. */
        const val CONFIRM_MILLIS = MAX_GAP_MILLIS
        /** How far sideways the second or third touch must go to start a drag. */
        private const val DRAG_KEYS = .5f
        /** A sideways drag has to be at least this many times wider than it is tall. */
        private const val SIDEWAYS = 2f
        /**
         * Above Space, how many times wider than tall a drag must be. The owner's drags go about twice as far across as up,
         * and lean up most at their start, so 2 missed some. 1.5 caught 35 of 41 recorded gestures against 33.
         */
        private const val ABOVE_SIDEWAYS = 1.5f
        /**
         * Above Space, taps count on the whole height of the bottom letter row, as wide as the Space bar. The owner first chose
         * the lower half from a recording (35 of 41 gestures against 29), then asked for the whole row (2026-11-11). Over the
         * owner's raw log 17 (12,979 touches, 31,104 key presses) the whole row adds 2 gestures, takes no more swiped words,
         * and fires none within 600 ms before a key press. A key press always calls a gesture off, so no press is lost.
         */
        const val ZONE_TOP = .5f
        /**
         * As wide as the Space bar itself, on the Space row and the row above it (owner, 2026-11-12). It was C's left edge to N's
         * right edge, and anywhere on the Space row, so a double tap on the Shift or ▦ spots beside Space picked a word: in the
         * owner's logs, 3 to 7 such picks, against no real gesture that landed outside Space's width. A steer or a select that
         * starts here can still slide anywhere.
         */
        const val ZONE_LEFT = .36f
        const val ZONE_RIGHT = .64f

        /** Whether a touch that lands at [x], [y] may be part of a gesture: on the Space bar, or above it as wide as it. */
        fun inZone(x: Float, y: Float) = y >= ZONE_TOP && x >= ZONE_LEFT && x < ZONE_RIGHT
        /** How far up the second or third touch must go to start a drag. Real sideways drags went at most 0.2 rows up before they started. */
        private const val UP_ROWS = .6f
        /** Real drags moved at most 0.43 keys between two points. One finger can't go this far so fast. */
        private const val JUMP_KEYS = 1f

        /** A touch near Space this short and this still may be a tap that missed (#179). */
        private const val MISS_TAP_MILLIS = 300L
        private const val MISS_TAP_KEYS = .6f
        /** Two such touches this close in time and place may be a double or triple tap that missed. */
        private const val MISS_GAP_MILLIS = 400L
        private const val MISS_APART_KEYS = 2f
        /** How far outside the zone a tap may land and still be a try, in touchpad space: half a key across, a fifth of a row up. */
        private const val MISS_MARGIN = .05f

        /** The numbers that decide what counts as a gesture, for the raw input log. */
        val tuning: Map<String, Any> get() = mapOf(
            "firstTapMillis" to FIRST_TAP_MILLIS, "secondTapMillis" to SECOND_TAP_MILLIS, "tapKeys" to TAP_KEYS,
            "minGapMillis" to MIN_GAP_MILLIS, "maxGapMillis" to MAX_GAP_MILLIS, "maxApartKeys" to MAX_APART_KEYS,
            "aloneMillis" to ALONE_MILLIS, "afterKeyMillis" to AFTER_KEY_MILLIS, "confirmMillis" to CONFIRM_MILLIS,
            "dragKeys" to DRAG_KEYS, "sideways" to SIDEWAYS, "upRows" to UP_ROWS, "jumpKeys" to JUMP_KEYS,
            "maxDragGapMillis" to MAX_DRAG_GAP_MILLIS, "aboveSideways" to ABOVE_SIDEWAYS, "registerMillis" to REGISTER_MILLIS,
        )
    }
}
