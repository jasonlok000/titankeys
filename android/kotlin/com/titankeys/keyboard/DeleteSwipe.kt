package com.titankeys.keyboard

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToLong

private const val RIGHT_EDGE = .875f
private const val EDGE_START_TOP = .1f
private const val EDGE_START_BOTTOM = .62f
private const val EDGE_END_TOP = .175f
private const val EDGE_END_BOTTOM = .625f
private const val EDGE_WANDER = 1.1f

/**
 * The inner box, in from the right edge, with stricter rules (level, little tilt) that keep words out. It covers K fully (owner,
 * 2026-12-01, #136: x from .70), and reaches as high and as low as the right edge does, so the real zone is the guide's rectangle:
 * the lower part of I and O above the middle row, and the strip on M and Sym below it. A flick from the strip above still has to
 * end on the middle row or lower ([MIDDLE_ROW_TOP]): level along the top row, it's a word such as "pit". Replayed on the owner's
 * raw logs (6,291 swipes): 7 more flicks, 3 more kept words that would delete (2 from K, 1 from O), out of 3,418.
 */
private const val INNER_EDGE = .7f
private const val INNER_START_TOP = EDGE_END_TOP
private const val MIDDLE_ROW_TOP = .25f
private const val INNER_START_BOTTOM = EDGE_START_BOTTOM
private const val INNER_END_BOTTOM = EDGE_END_BOTTOM
/** The middle row's middle, where the guide's ghost flick starts. */
private const val GUIDE_FLICK_Y = .405f
private const val INNER_TILT = .1f
private const val INNER_WANDER = 1.1f

private const val MIN_TRAVEL = .1f
private const val TURN_BACK = .05f
/**
 * A flick is short and quick. A longer stroke, or a slower one, is a word: a swipe that starts on P or Backspace and runs left
 * along the keys, such as "press", is straight enough to pass for a flick, but it goes much further and takes longer. In the
 * owner's logs, half the real flicks are about 2 keys and 80 ms, and nearly all are under 5.5 keys and 600 ms; the test swipes
 * that deleted by mistake were 6 to 8.5 keys, or took 600 ms to 1.4 s.
 */
private const val MAX_PATH_KEYS = 5.5f
private const val MAX_FLICK_MILLIS = 600L
/** The flick has arrived once it is this close to where it ends, in key widths; a finger resting there after that is a hold. */
private const val ARRIVED_KEYS = .25f

/**
 * The delete zone as one rectangle, as wide and as tall as the L shape of the right edge and the middle row together, so that it
 * also takes in the edges of I, O, M and Sym. Off, a flick starts only in the L shape. A flick from anywhere in the rectangle is
 * read by the right edge's rules.
 * Off: a replay of the owner's real swipes found that the rectangle deletes about one kept word in sixty that today's zone keeps,
 * while it finds few flicks that today's zone misses. The guide still draws the rectangle: see [guideDeleteBox].
 */
internal const val DELETE_RECTANGLE = false

/**
 * Where a level delete flick can start, as boxes of left, top, right and bottom in touchpad space, read from the numbers above so
 * that the guide's shaded zone cannot drift from the gesture: the right edge with Backspace, and further in on the middle row from
 * K. A level flick ends at the height it starts, so the limits for its end apply too.
 */
internal val deleteStartBoxes: List<FloatArray> get() = if (DELETE_RECTANGLE) listOf(guideDeleteBox) else listOf(
    floatArrayOf(RIGHT_EDGE, max(EDGE_START_TOP, EDGE_END_TOP), 1f, minOf(EDGE_START_BOTTOM, EDGE_END_BOTTOM)),
    floatArrayOf(INNER_EDGE, INNER_START_TOP, RIGHT_EDGE, minOf(INNER_START_BOTTOM, INNER_END_BOTTOM)),
)

/**
 * The patch that the guide shades for the delete flick, whatever [DELETE_RECTANGLE] is: one rectangle over the right edge, from
 * I and O down to M and Sym. It is simple to show and to aim for, and the flicks that it teaches start inside the real zone.
 */
internal val guideDeleteBox: FloatArray get() =
    floatArrayOf(INNER_EDGE, max(EDGE_START_TOP, EDGE_END_TOP), 1f, minOf(EDGE_START_BOTTOM, EDGE_END_BOTTOM))

/** Whether a level delete flick can start at this point, as [isDeleteWordSwipe] decides. */
internal fun startsDeleteFlick(x: Float, y: Float) = deleteStartBoxes.any { (left, top, right, bottom) -> x >= left && x < right && y >= top && y < bottom }

/** Where the guide's ghost starts its delete flick: on Backspace, in the middle of the zone, on the middle row. */
internal val GUIDE_FLICK_START = floatArrayOf((RIGHT_EDGE + .95f) / 2, GUIDE_FLICK_Y)
/** Where it ends: about four keys to the left, like a real flick. */
internal const val GUIDE_FLICK_END_X = .62f

/**
 * A finger that stays this long after a delete flick starts deleting more words. The owner tried 100 ms and went back to 400
 * (2026-11-12).
 */
private const val HOLD_MILLIS = 400L

/**
 * How long the finger stays still after a delete flick before the hold takes its first word. The hold and the haptics lab's
 * simulated hold both read it here, so a change to the pause moves both.
 */
internal fun deleteHoldPauseMillis() = HOLD_MILLIS
/** The finger counts as staying while it is this close to where it stopped, in key widths. */
private const val HOLD_KEYS = .25f
/** The wait between words after a short flick, close to how quickly a person flicks again by hand. */
internal const val REPEAT_SLOW_MILLIS = 350L
/** The wait between words after a long flick. */
private const val REPEAT_FAST_MILLIS = 80L
/** A flick of this many key widths or fewer is short. Between short and long, the wait follows a straight line. */
private const val REPEAT_SHORT_KEYS = 2f
/**
 * A flick of this many key widths or more is long: the longest that still counts as a flick, [MAX_PATH_KEYS]. It is the top-speed
 * line of a held delete: past it the words go no faster, and the bar's glow and dots stop growing with it. Started on Backspace it
 * lies about between F and G.
 */
internal const val REPEAT_LONG_KEYS = 5.5f

/** Up to this reach from the right edge, about Backspace's own half of the zone, a delete flick shows no glow. */
internal const val FLICK_GLOW_NONE = .05f

/**
 * The reach of the held delete's top-speed line, where a delete flick's glow is full: Backspace's middle is .05 in from the right
 * edge, as the guide's drawing has it, and the line is [REPEAT_LONG_KEYS] key widths left of it, a key a tenth of the touchpad.
 */
internal const val FLICK_GLOW_FULL = .05f + REPEAT_LONG_KEYS / 10f

/**
 * How strong a delete flick's glow is, 0 to 1, with its finger [reach] from the right edge, 0 to 1 across the touchpad (owner,
 * 2026-11-13): none at the right edge, where Backspace is, so a flick still there shows nothing; growing smoothly as the finger
 * moves left; full at the top-speed line, [FLICK_GLOW_FULL], and no stronger past it.
 */
internal fun flickGlowStrength(reach: Float): Float {
    val u = ((reach - FLICK_GLOW_NONE) / (FLICK_GLOW_FULL - FLICK_GLOW_NONE)).coerceIn(0f, 1f)
    return u * u * (3 - 2 * u)
}
/**
 * While a hold deletes, a finger back within this many key widths of where the flick started pauses it: no words go until it
 * slides out again, by [PAUSE_LEAVE_KEYS] more, so a finger resting on the edge does not stutter. A flick travels a whole key at
 * least ([MIN_TRAVEL]), so it never ends inside, and the pause only counts once the hold has started.
 * Only the way across counts, so the zone is a column the touchpad's full height, at any row, as the guide draws it (owner,
 * 2026-11-13: "the pause zone should be full height"). Right of where the flick started is inside it too.
 */
internal const val PAUSE_KEYS = .8f
private const val PAUSE_LEAVE_KEYS = .1f
/** The top-speed line counts as left again only this far back inside it, so a finger resting on the line ticks once. */
private const val TOP_LEAVE_KEYS = .2f
/** While the finger rests in the pause zone, the timer looks again this often. */
private const val PAUSE_LOOK_MILLIS = 100L
/** While an earlier edit is still going through, the next word looks again after this time. */
private const val BUSY_MILLIS = 20L

/**
 * A quick straight flick to the left from the right of the keyboard deletes the previous word with one thumb.
 * The numbers are fitted to real strokes. A thumb doesn't always land on Backspace, so a stroke can also start
 * as far in as K's left edge, but that one has to stay level and end on the middle row or below, where almost no real words run
 * in a line.
 * Ending below the top of the keyboard keeps out straight words along the top row, such as "pit".
 */
internal fun isDeleteWordSwipe(points: List<Sample>): Boolean {
    val first = points.firstOrNull() ?: return false
    val last = points.last()
    if (first.x - last.x < MIN_TRAVEL || points.any { it.x < last.x - TURN_BACK }) return false
    val path = pathKeys(points)
    if (path > MAX_PATH_KEYS || flickMillis(points) > MAX_FLICK_MILLIS) return false
    val wander = path / max(hypot((last.x - first.x) * 10, (last.y - first.y) * 4), 1e-6f)
    if (first.x >= RIGHT_EDGE || DELETE_RECTANGLE && first.x >= INNER_EDGE) {
        return first.y >= EDGE_START_TOP && first.y < EDGE_START_BOTTOM &&
            last.y >= EDGE_END_TOP && last.y < EDGE_END_BOTTOM && wander <= EDGE_WANDER
    }
    return first.x >= INNER_EDGE && first.y >= INNER_START_TOP && first.y < INNER_START_BOTTOM &&
        last.y >= MIDDLE_ROW_TOP && last.y < INNER_END_BOTTOM && abs(last.y - first.y) <= INNER_TILT && wander <= INNER_WANDER
}

/**
 * Why [points], a stroke that tried to be a delete flick and wasn't one, didn't count (#179), by the first rule of
 * [isDeleteWordSwipe] it broke, or null when it was no try at all. A try goes mostly left, at least half a key, from the delete
 * zone or less than a key left of it.
 */
internal fun deleteFlickMiss(points: List<Sample>): String? {
    val first = points.firstOrNull() ?: return null
    val last = points.last()
    val across = (first.x - last.x) * 10
    if (across < MISS_LEFT_KEYS || abs(last.y - first.y) * 4 > across || first.x < INNER_EDGE - .1f) return null
    if (isDeleteWordSwipe(points)) return null
    val path = pathKeys(points)
    val edge = first.x >= RIGHT_EDGE || DELETE_RECTANGLE && first.x >= INNER_EDGE
    return when {
        first.x - last.x < MIN_TRAVEL -> GestureMiss.TOO_SHORT
        path > MAX_PATH_KEYS -> GestureMiss.TOO_LONG
        flickMillis(points) > MAX_FLICK_MILLIS -> GestureMiss.TOO_SLOW
        points.any { it.x < last.x - TURN_BACK } -> GestureMiss.NOT_STRAIGHT
        edge && (first.y < EDGE_START_TOP || first.y >= EDGE_START_BOTTOM || last.y < EDGE_END_TOP || last.y >= EDGE_END_BOTTOM) ->
            GestureMiss.OUTSIDE_ZONE
        edge -> GestureMiss.NOT_STRAIGHT
        first.x < INNER_EDGE || first.y < INNER_START_TOP || first.y >= INNER_START_BOTTOM || last.y < MIDDLE_ROW_TOP
            || last.y >= INNER_END_BOTTOM -> GestureMiss.OUTSIDE_ZONE
        else -> GestureMiss.NOT_STRAIGHT
    }
}

/** A stroke this far left, in keys, may be a try at a delete flick. */
private const val MISS_LEFT_KEYS = .5f

/**
 * While a stroke is clearly a delete flick, the keys it crosses crunch instead of ticking. It becomes one once it has gone this
 * many key widths from where it started, inside the delete zone, no higher than the middle row, and got there within
 * [CRUNCH_MILLIS], while passing every flick rule so far. Fitted to the owner's raw logs (2026-11-12): of 1,226 real flicks
 * that went this far, 80% get there this fast, while of 165 word swipes from the delete zone, 20 do, all from the edge by L and
 * Backspace. A start on P, in the top row, never crunches. See tools in .dev/swipe-baseline.
 */
private const val CRUNCH_KEYS = 1.5f
private const val CRUNCH_MILLIS = 60L
private const val CRUNCH_TOP = .2f

/**
 * Whether a stroke crunches, as its points come: [Waiting] until it has gone [CRUNCH_KEYS], then [Crunching] while it is clearly
 * a flick, or [Plain] if it never was one. A crunching stroke that stops being a flick [Broken]s once, and ticks plainly after.
 * It has no Android parts, so the checks can run it with real strokes.
 */
internal class FlickCrunch {
    enum class State { Waiting, Crunching, Plain, Broken }

    var state = State.Waiting
        private set
    val crunching get() = state == State.Crunching
    /**
     * True while the stroke may still turn out to be a delete flick: not yet clear either way, or clearly one. A word swipe's
     * trail waits until then, so a flick never shows as a swipe first (owner, 2026-11-12). A word from the delete zone shows
     * its trail, all of it, as soon as it is clearly no flick, about 1.5 keys in.
     */
    val mayBeFlick get() = allowed && (state == State.Waiting || state == State.Crunching)
    /** Whether a delete flick counts for this stroke, as [begin] was told: only then does it glow, even at its lift. */
    var allowed = false
        private set

    /** A new stroke. [allowed] is false where a delete flick would not count now, so it never crunches. */
    fun begin(allowed: Boolean = true) {
        this.allowed = allowed
        state = if (allowed) State.Waiting else State.Plain
    }

    /**
     * The stroke lifted, with [points] all of its valid ones: true when it was a delete flick that counts, so its glow shows,
     * even one too fast to have crunched or drawn its glow while it went.
     */
    fun lifted(points: List<Sample>): Boolean {
        val first = points.firstOrNull() ?: return false
        return allowed && state != State.Broken && startsDeleteFlick(first.x, first.y) && isDeleteWordSwipe(points)
    }

    /** The stroke so far, [points], all of its valid ones. True when it has just stopped being a flick: the break. */
    fun move(points: List<Sample>): Boolean {
        val first = points.firstOrNull() ?: return false
        val last = points.last()
        when (state) {
            State.Waiting -> {
                if (!startsDeleteFlick(first.x, first.y) || first.y < CRUNCH_TOP) {
                    state = State.Plain
                    return false
                }
                if (hypot((last.x - first.x) * 10, (last.y - first.y) * 4) < CRUNCH_KEYS) return false
                state = if (last.time - first.time <= CRUNCH_MILLIS && isDeleteWordSwipe(points)) State.Crunching else State.Plain
            }
            State.Crunching -> if (!isDeleteWordSwipe(points)) {
                state = State.Broken
                return true
            }
            State.Plain, State.Broken -> Unit
        }
        return false
    }
}

/**
 * How many characters a word delete takes from the end of [before], the text before the cursor, with [after] the text after it,
 * or null where the field doesn't say: the spaces before the cursor, then the word before them. When that would leave two
 * spaces, as deleting "two" from "one two| three" would, the space before the word goes too, so "one| three" is left
 * (owner, 2026-11-12). Only a plain space goes, and only between two words: never at the start of the text, nor at its end,
 * nor before punctuation, a line break or anything else that isn't a space. A flick and each word of a hold delete this way.
 *
 * In a script written without spaces (Chinese, Japanese, Thai: [WordBreaks]) the run before the cursor can be a whole message,
 * so there [breaker]'s last word goes, with the marks after it: one word a flick, as with spaces (owner, 2026-11-16).
 */
internal fun wordDeleteLength(before: String, after: String?, breaker: WordBreaker? = null): Int {
    var start = before.length
    while (start > 0 && isWordBreak(before.codePointBefore(start))) start -= Character.charCount(before.codePointBefore(start))
    val runEnd = start
    while (start > 0 && !isWordBreak(before.codePointBefore(start))) start -= Character.charCount(before.codePointBefore(start))
    val run = before.substring(start, runEnd)
    if (breaker != null && WordBreaks.anySpaceless(run)) start += WordBreaks.lastWordStart(run, breaker)
    val tookWord = start < before.length && !isWordBreak(before.codePointBefore(before.length))
    if (tookWord && start > 0 && before[start - 1] == ' ' && after?.startsWith(' ') == true) start--
    return before.length - start
}

/**
 * A space between words. Fields in web pages often keep a typed space as a non-breaking one (U+00A0), which isn't whitespace to
 * Java, so a word delete would run on through it and take the word before too.
 */
private fun isWordBreak(c: Int) = Character.isWhitespace(c) || Character.isSpaceChar(c)

/**
 * The text a word delete takes from the end of the text before the cursor, as [wordDeleteLength] says: the whole last word,
 * however long it is (#89). [read] gives up to that many characters before the cursor, or null where the field gives no text,
 * and then this is null too. A read that may have cut the word off, because all of it is the word and its spaces, is read again
 * twice as far, until the word's start shows, the text's start is reached, or the field gives no more.
 */
internal fun wordToDelete(read: (Int) -> String?, after: String?, breaker: WordBreaker? = null): String? {
    var reach = WORD_READ_FIRST
    var before = read(reach) ?: return null
    while (true) {
        val length = wordDeleteLength(before, after, breaker)
        if (length < before.length || before.length < reach || reach >= WORD_READ_MOST) return before.substring(before.length - length)
        val further = read(reach * 2)
        // A field that gives no more, or fails on a big read, keeps what it gave.
        if (further == null || further.length <= before.length) return before.substring(before.length - length)
        reach *= 2
        before = further
    }
}

/** A word delete reads this far first, as it always did, and twice as far each time the word goes on past the read. */
private const val WORD_READ_FIRST = 256
/**
 * It stops growing here, about a quarter of a million characters: a read that size is half a megabyte, near what Android can pass
 * between apps at once. No real word comes close.
 */
private const val WORD_READ_MOST = 1 shl 18

/** The numbers above, for the raw input log. */
internal val deleteSwipeTuning: Map<String, Any> get() = mapOf(
    "rightEdge" to RIGHT_EDGE, "edgeStartTop" to EDGE_START_TOP, "edgeStartBottom" to EDGE_START_BOTTOM,
    "edgeEndTop" to EDGE_END_TOP, "edgeEndBottom" to EDGE_END_BOTTOM, "edgeWander" to EDGE_WANDER,
    "innerEdge" to INNER_EDGE, "innerStartTop" to INNER_START_TOP, "middleRowTop" to MIDDLE_ROW_TOP, "innerStartBottom" to INNER_START_BOTTOM,
    "innerEndBottom" to INNER_END_BOTTOM, "innerTilt" to INNER_TILT, "innerWander" to INNER_WANDER,
    "minTravel" to MIN_TRAVEL, "turnBack" to TURN_BACK, "deleteRectangle" to DELETE_RECTANGLE,
    "deleteHoldMillis" to deleteHoldPauseMillis(), "deleteHoldKeys" to HOLD_KEYS, "deleteRepeatSlowMillis" to REPEAT_SLOW_MILLIS,
    "deleteRepeatFastMillis" to REPEAT_FAST_MILLIS, "deleteRepeatShortKeys" to REPEAT_SHORT_KEYS,
    "deleteRepeatLongKeys" to REPEAT_LONG_KEYS, "crunchKeys" to CRUNCH_KEYS, "crunchMillis" to CRUNCH_MILLIS, "crunchTop" to CRUNCH_TOP, "deletePauseKeys" to PAUSE_KEYS, "deleteMaxPathKeys" to MAX_PATH_KEYS, "deleteMaxMillis" to MAX_FLICK_MILLIS,
)

/** How long the stroke took to arrive where it ends: a finger that then rests there, for a hold, does not make it slower. */
internal fun flickMillis(points: List<Sample>): Long {
    val first = points.firstOrNull() ?: return 0
    val last = points.last()
    val arrived = points.first { hypot((last.x - it.x) * 10, (last.y - it.y) * 4) <= ARRIVED_KEYS }
    return arrived.time - first.time
}

private fun pathKeys(points: List<Sample>) = points.zipWithNext { a, b -> hypot((b.x - a.x) * 10, (b.y - a.y) * 4) }.sum()

/**
 * A delete flick whose finger stays on the keys deletes more and more words until the finger lifts. The further the finger is
 * from where the flick started, the faster: slide further left and it speeds up, back towards Backspace and it slows, smoothly,
 * between [REPEAT_SLOW_MILLIS] and [REPEAT_FAST_MILLIS] a word. This class only keeps the times. [contact] knows if the finger is still there, so a lift,
 * a key press or a new field ends the hold without a call to this class, and a test can run it with no clock.
 */
internal class DeleteHold(private val contact: Contact) {
    // No cap on how long it deletes: it goes on, word by word at the pace it ramps to, for as long as the finger stays. Only the
    // picture has caps, a bar's width of dots and at most 5 s of them (#89, owner, 2026-11-17: "the visual shd be cap but the actual
    // deleting shdnt b capped"; it had stopped after 10 s).

    private var still: Sample? = null
    private var started = false
    private var nextAt = 0L
    /** Where the flick started, which the finger's distance is measured from while it holds. */
    private var origin: Sample? = null
    /** When the last word went. */
    private var lastAt = 0L
    /** True while the hold's finger is back in the pause zone near where the flick started: see [PAUSE_KEYS]. */
    var paused = false
        private set
    /**
     * How fast the hold goes, from 0 at the slowest to 1 at the top-speed line, and the fastest it has gone: the dots at the lift
     * speed up as far as the words did.
     */
    var pace = 0f
        private set
    var topPace = 0f
        private set
    /** True while the finger is at or past the top-speed line, so reaching it ticks once per crossing. */
    private var atTop = false
    /**
     * The zone the finger just went into, once, for its tick: [Zone.Pause] or [Zone.TopSpeed]. [follow] sets it and [crossed]
     * hands it over, so a finger that stays in a zone ticks no more.
     */
    private var entered: Zone? = null

    /** The zones of a held delete that tick as the finger goes into them. */
    enum class Zone { Pause, TopSpeed }

    /** The zone the finger went into on the last [follow], once, or null. */
    fun crossed(): Zone? = entered.also { entered = null }
    /** The wait between words. It is set while the flick is read, because a contact that deletes keeps no points. */
    var repeatMillis = REPEAT_SLOW_MILLIS
        private set

    /**
     * Follows the finger after it moves, and reads the flick as a lift would. Returns when the next word is due,
     * or null if the finger is not on a flick that can repeat. [allowed] is false where a delete flick would not count now.
     */
    fun moved(allowed: Boolean): Long? {
        if (contact.deleting) return nextAt
        val points = contact.points
        if (!allowed || !contact.deleteFlicks || contact.travel == null || !isDeleteWordSwipe(points)) {
            still = null
            return null
        }
        val last = points.last()
        val held = still?.takeIf { hypot((last.x - it.x) * 10, (last.y - it.y) * 4) <= HOLD_KEYS } ?: last
        still = held
        origin = points.first()
        setPace(keysFrom(points.first(), held))
        // A flick that already ends past the top-speed line starts there, with no tick: only reaching the line ticks.
        atTop = keysFrom(points.first(), held) >= REPEAT_LONG_KEYS
        return held.time + deleteHoldPauseMillis()
    }

    /**
     * The finger moved while the hold deletes: the wait between words follows how far it now is from where the flick started.
     * Returns when the next word is due, sooner or later than before, or null if nothing is deleting.
     */
    fun follow(finger: Sample): Long? {
        if (!contact.deleting || !started || !finger.valid) return null
        val from = origin ?: return null
        val keys = keysFrom(from, finger)
        val back = keysBack(from, finger)
        if (paused) {
            if (back <= PAUSE_KEYS + PAUSE_LEAVE_KEYS) return null
            // Out again: the next word waits its whole step from here, at the speed for this distance.
            paused = false
            setPace(keys)
            reachTop(keys)
            lastAt = finger.time
            nextAt = lastAt + repeatMillis
            return nextAt
        }
        if (back < PAUSE_KEYS) {
            paused = true
            atTop = false
            entered = Zone.Pause
            return null
        }
        setPace(keys)
        reachTop(keys)
        nextAt = lastAt + repeatMillis
        return nextAt
    }

    /** The finger reached the top-speed line: it ticks once, and again only after it has come back inside it. */
    private fun reachTop(keys: Float) {
        if (!atTop && keys >= REPEAT_LONG_KEYS) {
            atTop = true
            entered = Zone.TopSpeed
        } else if (atTop && keys < REPEAT_LONG_KEYS - TOP_LEAVE_KEYS) atTop = false
    }

    private fun setPace(keys: Float) {
        pace = ((keys - REPEAT_SHORT_KEYS) / (REPEAT_LONG_KEYS - REPEAT_SHORT_KEYS)).coerceIn(0f, 1f)
        topPace = max(topPace, pace)
        repeatMillis = (REPEAT_SLOW_MILLIS + (REPEAT_FAST_MILLIS - REPEAT_SLOW_MILLIS) * pace).roundToLong()
    }

    private fun keysFrom(from: Sample, to: Sample) = hypot((to.x - from.x) * 10, (to.y - from.y) * 4)

    /** How many key widths left of [from] the finger is, whatever its height: negative to the right. The pause zone goes by it. */
    private fun keysBack(from: Sample, to: Sample) = (from.x - to.x) * 10

    /**
     * The timer ran. Deletes a word if one is due, through [delete]: the flick itself for the first word, then null for each
     * word after it. Returns when to run again, or null when the hold is over. [free] is false while an earlier
     * edit is still going through, so that a lift never leaves words waiting to be deleted.
     */
    fun step(now: Long, free: Boolean, delete: (Contact.Outcome.Swipe?) -> Unit): Long? {
        if (!contact.deleteFlicks) return null
        if (!contact.deleting) {
            if (started) return null
            val at = (still ?: return null).time + deleteHoldPauseMillis()
            if (now < at) return at
            if (!free) return now + BUSY_MILLIS
            delete(contact.holdDelete(now) ?: return null)
        } else {
            // In the pause zone nothing goes; the timer only looks again, and the finger sliding out sets the next word.
            if (paused) return now + PAUSE_LOOK_MILLIS
            if (now < nextAt) return nextAt
            if (!free) return now + BUSY_MILLIS
            delete(null)
        }
        lastAt = now
        nextAt = now + repeatMillis
        started = true
        return nextAt
    }

    fun reset() {
        still = null
        started = false
        nextAt = 0
        lastAt = 0
        origin = null
        paused = false
        pace = 0f
        topPace = 0f
        atTop = false
        entered = null
    }
}

/**
 * The finger's path through a held delete, for the guide's drawing of the keys. Once a contact deletes it keeps no points, so the
 * drawing was sent an empty path from the moment the hold started, and the trail vanished for the whole hold and its lift (owner,
 * build #10: "long flick delete it shd show my swipe. it did not show"). This keeps the flick's own points from its last moment as a
 * stroke, then adds each sample the finger makes as it slides on, back, and rests in the pause, as a swipe's trail does.
 */
internal class HoldTrail {
    private val path = ArrayList<Sample>()
    private var stroke: List<Sample> = emptyList()

    /** True once the touch has become a held delete, and [points] is its path. */
    val held get() = path.isNotEmpty()

    /** The held delete's path so far: the flick's points, then every sample since. */
    val points: List<Sample> get() = path

    /**
     * The touch's path after [samples]: the stroke's own points while it is one, and the flick's points and every valid sample
     * since while it deletes. At most [Swipe.MAX_POINTS], the newest kept, so a long hold never stops the trail.
     */
    fun follow(contact: Contact, samples: List<Sample>): List<Sample> {
        if (!contact.deleting) {
            stroke = contact.points
            path.clear()
            return contact.points
        }
        if (path.isEmpty()) path.addAll(stroke)
        path.addAll(samples.filter { it.valid })
        if (path.size > com.titankeys.engine.Swipe.MAX_POINTS) path.subList(0, path.size - com.titankeys.engine.Swipe.MAX_POINTS).clear()
        return path
    }

    /** A new touch: nothing held yet. */
    fun clear() {
        path.clear()
        stroke = emptyList()
    }
}
