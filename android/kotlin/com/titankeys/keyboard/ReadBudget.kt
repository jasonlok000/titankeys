package com.titankeys.keyboard

/**
 * The time one key may spend waiting on questions to the app (#144), and the count of every question, for each key's time in a
 * bug recording ([KeyTiming]).
 *
 * A key asks the app about ten questions (the text before and after the cursor, again after the edit). Each waits for the app's
 * main thread, so in a busy app at about 25 ms an answer, one key took about 250 ms and fast typing piled up behind it.
 * [GuardedConnection] only stops asking after one answer over 400 ms. Within a key, once its answers have taken [limit] ms, the
 * rest of that key's questions go unasked, as for an app that gives no answer: the key still types, and corrections may see
 * less around the word. Questions outside a key (a swipe, a selection report) aren't counted against it.
 */
internal class ReadBudget(private val limit: Long) {
    /** Questions asked so far, and the time they took in all. */
    var reads = 0
        private set
    var readMillis = 0L
        private set
    private var depth = 0
    private var keyMillis = 0L

    /** A key starts: its own budget, unless it comes inside another key's handling, which keeps the outer one's. */
    fun keyStarted() {
        if (depth++ == 0) keyMillis = 0
    }

    fun keyEnded() {
        if (depth > 0) depth--
    }

    /** The key being handled has used its time: its further questions aren't asked. */
    val spent: Boolean get() = depth > 0 && keyMillis >= limit

    /** A question took [millis] to answer. */
    fun asked(millis: Long) {
        reads++
        readMillis += millis
        if (depth > 0) keyMillis += millis
    }
}
