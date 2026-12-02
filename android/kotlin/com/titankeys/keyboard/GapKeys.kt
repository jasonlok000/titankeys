package com.titankeys.keyboard

/**
 * Keys typed in the gap as a box opens (#183). An app shows its search box and connects it to the keyboard a moment later. A
 * key pressed in between reaches TitanKeys with no box to type in, so it goes on to the app, and the app, with nothing selected,
 * mostly drops it: typing fast, the first letter was lost. On the home screen the same goes for the keys that open the
 * launcher's search ([WaitForTyping.waitsForLauncher], #181).
 *
 * So each such key is kept for a moment. When a box of the same app connects, or the launcher asks for the keyboard, and the box
 * is still empty, the kept keys are typed into it, oldest first. A box that already has text was given the keys by the app itself
 * (a launcher's type-to-search puts the first letter in), so they're never typed twice: they're dropped either way. One exception,
 * on the home screen (owner, 2026-12-02, option C): a launcher's box that holds exactly the letters the keys gave it is taken over,
 * its letters swapped for TitanKeys' own typing of the same keys ([Into.TakeOver]).
 *
 * [T] is the key as the keyboard keeps it (an Android KeyEvent), so this can be tested without Android.
 */
class GapKeys<T>(private val windowMillis: Long = WINDOW_MILLIS) {
    private class Kept<T>(val app: String, val at: Long, val key: T)

    private val kept = ArrayDeque<Kept<T>>()

    /** How many keys are kept now. */
    val size get() = kept.size

    /**
     * A typing key ([typing]) that went on to [app] at [at] with no box to type in. A key from another app, or long after the last,
     * starts a new run; a run keeps [MAX_KEYS] at most.
     */
    fun wentToApp(app: String?, at: Long, key: T) {
        if (app == null) return clear()
        val last = kept.lastOrNull()
        if (last != null && (last.app != app || at - last.at > windowMillis || at < last.at)) kept.clear()
        if (kept.size >= MAX_KEYS) kept.removeFirst()
        kept.addLast(Kept(app, at, key))
    }

    /** Forgets the kept keys: a key that wasn't typing, or a box that typed. */
    fun clear() = kept.clear()

    /**
     * A box of [app] is ready to type in at [now]: the kept keys to type into it, oldest first, if the last came at most
     * [windowMillis] before and the box is empty ([boxEmpty]). They're taken either way, so each key goes in once at most.
     */
    fun take(app: String?, now: Long, boxEmpty: Boolean): List<T> = take(app, now).takeIf { boxEmpty }.orEmpty()

    /**
     * The kept keys for a box of [app] ready at [now], oldest first, if the last came at most [windowMillis] before; what to do with
     * them depends on the box ([into]). They're taken either way, so each key goes in once at most.
     */
    fun take(app: String?, now: Long): List<T> {
        val last = kept.lastOrNull() ?: return emptyList()
        val keys = if (app != null && last.app == app && now >= last.at && now - last.at <= windowMillis) kept.map { it.key }
            else emptyList()
        kept.clear()
        return keys
    }

    /** What the kept keys do in the box that connected. See [into]. */
    enum class Into {
        /** The box is empty: they're typed into it. */
        Type,
        /**
         * The launcher's box holds exactly the letters they gave it (its type-to-search): TitanKeys takes them out and types the
         * same keys itself, so the first letter gets the box's automatic capital and starts the word on the bar (#181).
         */
        TakeOver,
        /** Anything else: the box is the app's, and the keys are dropped. */
        Leave,
    }

    companion object {
        /** How long after a key its box may still connect and get it. A box connects within a few hundred ms of showing. */
        const val WINDOW_MILLIS = 800L
        const val MAX_KEYS = 16
        /**
         * How long a taken-over box ([Into.TakeOver]) may take to tell the keyboard it's empty before TitanKeys types the keys
         * anyway, if it is: the box tells within a frame or two.
         */
        const val TAKE_OVER_MILLIS = 300L

        // From android.view.KeyEvent, so that this can be tested without Android.
        private const val KEYCODE_0 = 7
        private const val KEYCODE_9 = 16
        private const val KEYCODE_A = 29
        private const val KEYCODE_Z = 54
        private const val KEYCODE_SPACE = 62

        /**
         * Whether a key that went to the app is kept: a first press of a letter or a digit with no Ctrl, Alt, Meta or Sym ([plain]),
         * or Space between them. Anything else, such as Back or a shortcut, is the app's own, and ends the run.
         */
        fun typing(code: Int, plain: Boolean, repeat: Int, runStarted: Boolean): Boolean = plain && repeat == 0 &&
            (code in KEYCODE_A..KEYCODE_Z || code in KEYCODE_0..KEYCODE_9 || code == KEYCODE_SPACE && runStarted)

        /**
         * What kept keys do in a box with [before] and [after] the cursor and [selected] text (null: couldn't be read). An empty box
         * gets them typed. Only on the home screen, once the launcher asks for the keyboard ([launcher], #181), a box that holds
         * exactly [passed], the letters the keys gave the launcher, with the cursor after them, is taken over ([Into.TakeOver]):
         * the owner's option C (2026-12-02). Any other text is the app's own, and is left alone.
         */
        fun into(launcher: Boolean, before: CharSequence?, after: CharSequence?, selected: CharSequence?, passed: String?): Into = when {
            before == null || after == null || !selected.isNullOrEmpty() -> Into.Leave
            before.isEmpty() && after.isEmpty() -> Into.Type
            launcher && !passed.isNullOrEmpty() && after.isEmpty() && before.toString() == passed -> Into.TakeOver
            else -> Into.Leave
        }

        /**
         * The text keys typed as an app gets them, from each key's character (Android's KeyEvent.getUnicodeChar), or null if one gives
         * none or is an accent waiting for its letter (that bit makes it negative).
         */
        fun passed(chars: List<Int>): String? {
            if (chars.any { it <= 0 }) return null
            return buildString { for (c in chars) appendCodePoint(c) }
        }
    }
}
