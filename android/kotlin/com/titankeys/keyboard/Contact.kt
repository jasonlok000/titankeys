package com.titankeys.keyboard

import android.view.KeyEvent
import com.titankeys.engine.Swipe
import kotlin.math.ceil
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Turns one finger contact on the touchpad into a tap, a swipe or nothing.
 *
 * Pressing a physical key makes the keyboard driver power the touchpad off and report a lift, so a
 * contact that overlaps a key press is never typing. The key event and that lift reach the keyboard
 * through different windows and can arrive in either order, so a finished contact is held for
 * [SETTLE_MILLIS] before it counts, and any key press from its start until [SETTLE_MILLIS] after its lift
 * cancels it.
 *
 * A new contact that starts shortly after a key event, or longer after one while the user types steadily,
 * only counts once it has moved far, so a finger that brushes the keys between presses does not type.
 * A second Space press in a row adds no pause.
 *
 * A finger that lands and stays still is resting on the keys, and only counts once it has moved far. The touchpad
 * reports one point, so a second finger shows up as a lift and a new contact one frame later, and a resting finger
 * is reported again when another finger lifts or a key is pressed. One swap is normal, as when a swipe starts next
 * to a resting finger, but a run of swaps between far-apart spots is two fingers held down, and none of those
 * contacts can type.
 */
class Contact {
    sealed interface Outcome {
        data class Tap(val key: String, val endedAt: Long) : Outcome
        /** [picks] is the bar place, 0 the left, that a flick up picks ([PickFlick], #118), or -1 for any other swipe. */
        data class Swipe(val points: List<Sample>, val startedAt: Long, val endedAt: Long,
                         val deletesWord: Boolean = false, val forPaging: Boolean = false, val picks: Int = -1) : Outcome
    }

    private sealed interface State {
        data object Idle : State
        /** A contact that cannot type: it began during a key press or was interrupted. */
        data object Ignored : State
        class Touching(val first: Sample, val afterKey: Boolean, val returning: Boolean, val canTap: Boolean) : State {
            val points = arrayListOf(first)
            val pickup = Pickup(first)
            var travel = 0f
            /** Decided once, [RESTING_MILLIS] after it lands. A finger that returns to a rest is resting from the start. */
            var resting = returning
            var judged = returning
            /** A held delete flick has taken over this contact, so it deletes words until it ends and its lift is nothing. */
            var deleting = false
            val counts get() = (!afterKey && !resting) || travel >= AFTER_KEY_SWIPE_KEYS
        }
    }

    class Settlement internal constructor(
        val deadline: Long,
        internal val outcome: Outcome?,
        internal val startedAt: Long,
        internal val endedAt: Long,
        internal val points: List<Sample>,
        internal val counts: Boolean,
        /** A flick to delete or to pick that was tried and didn't count, with why (#179), or null. */
        val miss: GestureMiss? = null,
    ) {
        internal var cancelled = false
    }

    private var state: State = State.Idle
    private val pending = ArrayDeque<Settlement>()
    private val heldKeys = HashMap<Int, Long>()
    private var blockedUntil = Long.MIN_VALUE
    private var lastKeyCode = 0
    private var doubleSpace = false
    private var lastKeyDown = Long.MIN_VALUE
    private var typing = false
    /** The last point the touchpad reported, from any contact. */
    private var seen: Sample? = null
    private var landed = Long.MIN_VALUE
    /** How many far swaps have happened in a row. */
    private var swaps = 0
    /** Where a finger last rested, and when that contact ended. */
    private var restedAt: Sample? = null
    /** Whether another touch or a key has come since the rest, so that finger may still be on the keys. */
    private var restCovered = false

    /** A paging swipe can be shorter and start on any key. Only the bar's choices also take delete flicks. */
    enum class Paging { None, Choices, PagesOnly }
    var paging = Paging.None
    /** Hears each paging contact's decision, for TitanKeys Debug's log; null when nothing listens. */
    var pageLog: ((String) -> Unit)? = null

    /** Only English recognises words. Other languages still take a delete flick in a field that accepts words. Each has its own switch. */
    enum class Swipes { Off, DeletesOnly, WordsOnly, WordsAndDeletes }
    var swipes = Swipes.WordsAndDeletes
    val wordSwipes get() = (swipes == Swipes.WordsAndDeletes || swipes == Swipes.WordsOnly) && paging == Paging.None
    val deleteFlicks get() = (swipes == Swipes.WordsAndDeletes || swipes == Swipes.DeletesOnly) && paging != Paging.PagesOnly
    /** Flick up to pick a word (#118): its own setting, and never while swipe typing is on: see [PickFlick]. */
    var pickFlicks = false

    /** Whether the current contact could still type, with how far it has moved in key widths. */
    val travel: Float? get() = (state as? State.Touching)?.takeIf { it.counts }?.travel

    /** Whether the current contact can count toward a cursor gesture. */
    val cursorEligible get() = paging != Paging.PagesOnly && travel != null

    val points: List<Sample> get() = (state as? State.Touching)?.takeUnless { it.deleting }?.points ?: emptyList()

    /** Whether the current contact is deleting words. A lift, a key press or a cancel ends it. */
    val deleting: Boolean get() = (state as? State.Touching)?.deleting == true

    /** The finger stayed on a delete flick, so this contact now deletes words. Returns the flick as it stands, or null if it can no longer delete. */
    fun holdDelete(now: Long): Outcome.Swipe? {
        val touching = state as? State.Touching ?: return null
        // With choices on the bar (paging), a delete flick still holds: Chinese and Japanese keep a row up with nothing typed.
        if (touching.deleting || !touching.counts || !deleteFlicks || !isDeleteWordSwipe(touching.points)) return null
        touching.deleting = true
        return Outcome.Swipe(touching.points.toList(), touching.first.time, now, deletesWord = true)
    }

    fun down(sample: Sample) {
        if (!sample.valid) {
            state = State.Ignored
            return
        }
        val before = seen
        val swapped = before != null && sample.time - before.time in 0..SWAP_MILLIS
        val far = swapped && keysApart(before!!, sample) >= SWAP_KEYS
        // A long contact before a far swap is one finger after another, not two fingers held down.
        swaps = if (!swapped) 0 else if (far && sample.time - landed <= BURST_CONTACT_MILLIS) swaps + 1 else swaps
        seen = sample
        landed = sample.time
        val burst = swaps >= BURST_SWAPS
        // A tap that the touchpad cut short for another finger was not a tap, and in a burst nothing it cut short counts.
        for (contact in pending) if (burst || (far && contact.outcome is Outcome.Tap)) contact.cancelled = true
        state = when {
            // The panel needs a resting finger, so a key or its cooldown does not block a touch there.
            paging != Paging.None -> State.Touching(sample, false, false, true)
            heldKeys.isNotEmpty() || burst -> State.Ignored
            else -> State.Touching(sample, sample.time < blockedUntil, returning(sample, swapped), !swapped)
        }
    }

    /**
     * Whether this touch is a resting finger reported again, which happens when another finger lifts or a key is pressed.
     * Until another touch or a key has come since the rest, a touch at the same spot is a new touch, such as a second tap.
     */
    private fun returning(sample: Sample, swapped: Boolean): Boolean {
        val rest = restedAt ?: return false
        if (sample.time - rest.time !in 0..RETURN_MILLIS) {
            restedAt = null
            return false
        }
        if (keysApart(rest, sample) > RETURN_KEYS) {
            restCovered = true
            return false
        }
        return swapped || restCovered
    }

    private fun keysApart(from: Sample, to: Sample) = hypot((to.x - from.x) * 10, (to.y - from.y) * 4)

    fun move(samples: List<Sample>) {
        samples.lastOrNull { it.valid }?.let { seen = it }
        val touching = state as? State.Touching ?: return
        if (touching.deleting) return
        for (sample in samples) {
            val valid = sample.valid && sample.time >= touching.points.last().time
            if (valid) judge(touching, sample.time)
            if (!valid || sample.time - touching.first.time > Swipe.MAX_DURATION_MILLIS
                || touching.points.size >= Swipe.MAX_POINTS) {
                rememberRest(touching, touching.points.last().time)
                state = State.Ignored
                return
            }
            touching.points += sample
            touching.pickup.add(sample, touching.points.size - 1)
            touching.travel = max(touching.travel, keysApart(touching.first, sample))
        }
    }

    /**
     * Judged only from landing, so a swipe that pauses later stays a swipe.
     * A finger that does not move sends nothing, so a key press can be the first thing to reach this.
     */
    private fun judge(touching: State.Touching, time: Long) {
        if (touching.judged || paging != Paging.None || time - touching.first.time < RESTING_MILLIS) return
        touching.judged = true
        touching.resting = touching.travel < RESTING_KEYS
    }

    private fun rememberRest(touching: State.Touching, time: Long) {
        if (!touching.resting) return
        restedAt = touching.points.last().takeIf { touching.travel < AFTER_KEY_SWIPE_KEYS }?.copy(time = time)
        if (!touching.returning) restCovered = false
    }

    /** Each ended contact owns its deadline, independently of the next contact. */
    fun up(samples: List<Sample>, now: Long): Settlement? {
        move(samples)
        val touching = state as? State.Touching
        state = State.Idle
        // Its words have already gone, so the lift must not delete another one.
        if (touching == null || touching.deleting) return null
        val last = touching.points.last()
        rememberRest(touching, last.time)
        val outcome = classify(touching)
        val settlement = Settlement(now + SETTLE_MILLIS, outcome, touching.first.time, last.time, touching.points.toList(), touching.counts,
            miss(touching, outcome))
        if (pending.size == MAX_PENDING_CONTACTS) pending.removeFirst()
        pending.addLast(settlement)
        return settlement
    }

    fun cancel() {
        cancelActive()
        pending.clear()
    }

    fun cancelActive() {
        state = State.Idle
    }

    fun settle(contact: Settlement, now: Long): Outcome? {
        if (now < contact.deadline || !pending.remove(contact)) return null
        return contact.outcome.takeUnless { contact.cancelled }
    }

    fun key(code: Int, down: Boolean, time: Long, downTime: Long = time) {
        if (down) {
            heldKeys[code] = downTime
            for (contact in pending) if (time in contact.startedAt..contact.endedAt + SETTLE_MILLIS) contact.cancelled = true
            (state as? State.Touching)?.let {
                judge(it, time)
                rememberRest(it, time)
                state = State.Ignored
            }
            seen = null
            restCovered = true
            doubleSpace = code == KeyEvent.KEYCODE_SPACE && lastKeyCode == code
            lastKeyCode = code
            typing = time - lastKeyDown in 0..TYPING_GAP_MILLIS
            lastKeyDown = time
        } else heldKeys.remove(code)
        // A second Space press in a row adds no pause.
        if (doubleSpace && code == KeyEvent.KEYCODE_SPACE) return
        blockedUntil = max(blockedUntil, time + if (typing) TYPING_COOLDOWN_MILLIS else KEY_COOLDOWN_MILLIS)
    }

    internal fun cancelFeedKey(code: Int, downTime: Long, now: Long) {
        if (heldKeys[code] == downTime) key(code, false, now)
    }

    fun releaseKeys() {
        heldKeys.clear()
        cancel()
    }

    private fun classify(touching: State.Touching): Outcome? {
        if (!touching.counts) return null
        val points = touching.points
        val first = points.first()
        val last = points.last()
        // Read the original path before either paging or letter pickup can change its meaning.
        val swipe = touching.travel >= SWIPE_KEYS
        val deletes = swipe && deleteFlicks && isDeleteWordSwipe(points)
        if (deletes && !wordSwipes) {
            return Outcome.Swipe(points.toList(), first.time, last.time, deletesWord = true)
        }
        // With the flick from Backspace turned off, a stroke shaped like one does nothing, rather than type a word.
        if (swipe && wordSwipes && swipes == Swipes.WordsOnly && isDeleteWordSwipe(points)) return null
        // A finger that takes its time is looking at the keys in the panel, so its path turns no page.
        if (paging != Paging.None) {
            val swiped = touching.travel >= PAGE_KEYS && last.time - first.time <= PAGE_MILLIS
            pageLog?.invoke("touch on the keys: %.2f keys in %d ms: %s".format(touching.travel, last.time - first.time,
                if (swiped) "a swipe" else if (touching.travel < PAGE_KEYS) "too short (under %.2f keys)".format(PAGE_KEYS) else "too slow"))
            return if (swiped) Outcome.Swipe(points.toList(), first.time, last.time, forPaging = true) else null
        }
        // A quick straight flick up picks a word on the bar (#118): from the bottom row while swipe typing is on, from anywhere
        // on the keys while it's off.
        if (swipe && pickFlicks && !deletes) PickFlick.place(points, anywhere = !wordSwipes)?.let {
            return Outcome.Swipe(points.toList(), first.time, last.time, picks = it)
        }
        if (swipe) {
            if (!wordSwipes) return null
            touching.pickup.finish()
            val entry = touching.pickup.entry
            if (entry != null) return Outcome.Swipe(listOf(entry) + points.subList(touching.pickup.entryIndex, points.size), first.time, last.time, deletes)
            if (deletes || Layout.isLetter(Layout.keyAt(first.x, first.y))) return Outcome.Swipe(points.toList(), first.time, last.time, deletes)
            return null
        }
        val key = Layout.keyAt(first.x, first.y)
        return if (touching.canTap && key.isNotEmpty() && key == Layout.keyAt(last.x, last.y)) Outcome.Tap(key, last.time) else null
    }

    /**
     * A flick to pick or to delete that this contact tried, and why it didn't count (#179). A stroke that would have been one but
     * for a key press just before or a resting finger says so; one that went on as a word is marked [GestureMiss.asWord].
     */
    private fun miss(touching: State.Touching, outcome: Outcome?): GestureMiss? {
        if (paging != Paging.None || touching.travel < SWIPE_KEYS) return null
        if (outcome is Outcome.Swipe && (outcome.deletesWord || outcome.picks >= 0)) return null
        val points = touching.points
        val word = outcome is Outcome.Swipe
        // Only the pause after a key or a resting finger stops a contact that has gone this far.
        val stopped = if (touching.counts) null else if (touching.afterKey) GestureMiss.AFTER_KEY else GestureMiss.RESTING
        if (pickFlicks) {
            val reason = if (stopped == null) pickFlickMiss(points, anywhere = !wordSwipes)
                else stopped.takeIf { PickFlick.place(points, anywhere = !wordSwipes) != null }
            if (reason != null) return GestureMiss(GestureMiss.FLICK_PICK, reason, touching.first.time, word)
        }
        if (deleteFlicks) {
            val reason = if (stopped == null) deleteFlickMiss(points) else stopped.takeIf { isDeleteWordSwipe(points) }
            if (reason != null) return GestureMiss(GestureMiss.FLICK_DELETE, reason, touching.first.time, word)
        }
        return null
    }

    /**
     * A swipe that starts on a key other than a letter begins at the first letter the path clearly
     * travels through, ignoring shallow grazes of a corner on the way.
     */
    private class Pickup(first: Sample) {
        var entry: Sample? = null
        var entryIndex = -1
        private val enabled = Layout.keyAt(first.x, first.y).let { it.isNotEmpty() && !Layout.isLetter(it) }
        private var previous = first
        private var pending = 0.toChar()
        private var evidence = 0f
        private var closest = 0f
        private var entryDx = 0f
        private var entryDy = 0f
        private var turning = 0f
        private var pendingIndex = 0
        private var pendingEntry: Sample? = null

        fun add(sample: Sample, index: Int) {
            if (!enabled || entry != null) {
                previous = sample
                return
            }
            val dx = (sample.x - previous.x) * 10
            val dy = (sample.y - previous.y) * 4
            val distance = hypot(dx, dy)
            // Integrating along the path keeps the decision independent of the sensor's event rate.
            val steps = max(1, ceil(distance / SAMPLE_DISTANCE).toInt())
            for (step in 1..steps) {
                if (entry != null) break
                val t = (step - .5f) / steps
                val x = previous.x + (sample.x - previous.x) * t
                val y = previous.y + (sample.y - previous.y) * t
                val key = Layout.keyAt(x, y)
                val letter = if (Layout.isLetter(key)) key[0].lowercaseChar() else 0.toChar()
                if (letter != pending) {
                    pending = letter
                    evidence = 0f
                    closest = Float.POSITIVE_INFINITY
                    turning = 0f
                    entryDx = if (distance == 0f) 0f else dx / distance
                    entryDy = if (distance == 0f) 0f else dy / distance
                    pendingIndex = index
                    pendingEntry = Sample(x, y, previous.time + ((sample.time - previous.time) * t).toLong())
                }
                if (letter == 0.toChar()) continue
                val (centreX, centreY) = Layout.centre(letter)
                val cx = (x - centreX) * 10
                val cy = (y - centreY) * 4
                // Travel near an edge still counts, so the whole sensor stays usable.
                val weight = .25f + .75f * max(0f, 1 - 4 * (cx * cx + cy * cy))
                evidence += distance / steps * weight
                closest = min(closest, hypot(cx, cy))
                turning = if (distance > 0 && (dx * entryDx + dy * entryDy) / distance < STRAIGHT) turning + distance / steps else 0f
                if (evidence >= REQUIRED_EVIDENCE && (closest <= .3f || turning >= .15f)) commit()
            }
            previous = sample
        }

        /** Stopping inside a letter also shows intent, including at an outer edge. */
        fun finish() {
            if (entry == null && pending != 0.toChar() && evidence >= REQUIRED_EVIDENCE) commit()
        }

        private fun commit() {
            entry = pendingEntry
            entryIndex = pendingIndex
        }
    }

    companion object {
        const val SETTLE_MILLIS = 30L
        /** Movement in key widths before a contact becomes a swipe. */
        const val SWIPE_KEYS = .6f
        /** How far a swipe must go, in keys across or rows down, to change the page or the group in the Sym panel. */
        const val PAGE_KEYS = .45f
        /** A contact in the Sym panel that lasts longer than this is a resting finger, not a swipe. */
        const val PAGE_MILLIS = 500L
        /** Movement in key widths before a contact that starts during a key cooldown counts. */
        private const val AFTER_KEY_SWIPE_KEYS = 1.5f
        private const val KEY_COOLDOWN_MILLIS = 200L
        /** Key presses this close together count as steady typing. */
        private const val TYPING_GAP_MILLIS = 500L
        private const val TYPING_COOLDOWN_MILLIS = 500L
        /** A contact that has moved less than [RESTING_KEYS] this long after it landed is a resting finger. */
        private const val RESTING_MILLIS = 500L
        private const val RESTING_KEYS = .35f
        /** A contact this close to a rest, this soon after it, is that finger reported again if something came between them. */
        private const val RETURN_MILLIS = 1600L
        private const val RETURN_KEYS = .35f
        /** A contact this soon after the last one means the touchpad changed fingers, if it is this far away. */
        private const val SWAP_MILLIS = 12L
        private const val SWAP_KEYS = 1.2f
        /** This many far swaps in a row, each after a contact shorter than [BURST_CONTACT_MILLIS], are two fingers held down. */
        private const val BURST_SWAPS = 2
        private const val BURST_CONTACT_MILLIS = 150L
        private const val SAMPLE_DISTANCE = .025f
        private const val REQUIRED_EVIDENCE = .12f
        private const val STRAIGHT = .819152f
        const val MAX_PENDING_CONTACTS = 16

        /** The numbers that decide what a contact counts as, for the raw input log. */
        val tuning: Map<String, Any> get() = mapOf(
            "settleMillis" to SETTLE_MILLIS, "swipeKeys" to SWIPE_KEYS, "pageKeys" to PAGE_KEYS, "pageMillis" to PAGE_MILLIS,
            "afterKeySwipeKeys" to AFTER_KEY_SWIPE_KEYS, "keyCooldownMillis" to KEY_COOLDOWN_MILLIS,
            "typingGapMillis" to TYPING_GAP_MILLIS, "typingCooldownMillis" to TYPING_COOLDOWN_MILLIS,
            "sampleDistance" to SAMPLE_DISTANCE, "requiredEvidence" to REQUIRED_EVIDENCE, "straight" to STRAIGHT,
            "restingMillis" to RESTING_MILLIS, "restingKeys" to RESTING_KEYS, "returnMillis" to RETURN_MILLIS, "returnKeys" to RETURN_KEYS,
            "swapMillis" to SWAP_MILLIS, "swapKeys" to SWAP_KEYS, "burstSwaps" to BURST_SWAPS, "burstContactMillis" to BURST_CONTACT_MILLIS,
        )
    }
}

/**
 * Flick up to pick a word (#118, asked for by many, like the phone's stock keyboard): a quick straight flick up on the keys
 * picks one of the bar's three words, the one above where it started: the left third of the keys picks the left word, the
 * middle the middle, the right the right.
 *
 * With swipe typing it coexists only from the bottom row (Shift, Space, fn...), where word swipes almost never start. Replayed
 * on the owner's raw logs (6,291 swipes, 3,418 kept words), these rules would have taken 2 kept words as picks from the bottom
 * row, against 22 (1 in 155) from anywhere on the keys, which is too many. So with swipe typing on, the flick starts on the
 * bottom row; with it off (and in languages with no swipe typing), it can start anywhere on the keys.
 */
object PickFlick {
    /** The top of the bottom row, in touchpad space. */
    const val BOTTOM_ROW_TOP = .75f
    /** At least this far up, in rows. */
    const val MIN_ROWS = .7f
    /**
     * At most this far across for each row up, in keys: up, give or take about 35 degrees. Generous (owner, 2026-12-08, #213): fast
     * series of flicks failed as not straight, and the touchpad calibration bends upward strokes sideways at the sides.
     */
    const val SLOPE = .7f
    /** At most this long a path, in keys and rows: a flick, not a word. */
    const val MAX_PATH_KEYS = 2f
    /**
     * From the bottom row, at most this long: up to the top row (#118, owner's phone check, 2026-12-02: with swiping on, flicks
     * from Space typed words). The bottom row sits a row lower, and the touchpad reads only the top of Space, so a flick from
     * Space that reached the middle row was about 2 keys already, and one toward the bar, to the top row, about 3: it failed
     * [MAX_PATH_KEYS] and went on as a word swipe. The bottom row keeps words out; the shape's other rules are unchanged.
     */
    const val MAX_PATH_FROM_BOTTOM_KEYS = 3.5f
    /** It gets where it ends within this time (#213: 200 ms refused relaxed flicks as too slow). */
    const val MAX_MILLIS = 350L
    /** How much longer than a straight line its path may be (#213: was 1.15). */
    const val WANDER = 1.5f

    /** The longest path a flick that starts at [first] may have. */
    fun maxPath(first: Sample) = if (first.y >= BOTTOM_ROW_TOP) MAX_PATH_FROM_BOTTOM_KEYS else MAX_PATH_KEYS

    /** The bar place (0 the left, 1 the middle, 2 the right, as drawn) that [points] pick, or null when they're no pick flick. */
    fun place(points: List<Sample>, anywhere: Boolean): Int? {
        val first = points.firstOrNull() ?: return null
        val last = points.last()
        if (!anywhere && first.y < BOTTOM_ROW_TOP) return null
        val up = (first.y - last.y) * 4
        val across = (last.x - first.x) * 10
        if (up < MIN_ROWS || kotlin.math.abs(across) > SLOPE * up) return null
        val path = points.zipWithNext { a, b -> hypot((b.x - a.x) * 10, (b.y - a.y) * 4) }.sum()
        if (path > maxPath(first) || path > WANDER * hypot(across, up) || flickMillis(points) > MAX_MILLIS) return null
        return (first.x * 3).toInt().coerceIn(0, 2)
    }
}
