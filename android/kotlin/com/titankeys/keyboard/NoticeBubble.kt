package com.titankeys.keyboard

/**
 * The notice bubble's life in the keyboard (#174; owner, 2026-12-02, replacing the 10-second timer):
 * - It's picked a moment after a box opens, and shows only once the bar is really up: with the keyboard or the bar hidden it
 *   waits, looking again every [RETRY_MILLIS] while the box is open, and never counts as seen meanwhile.
 * - Once up it stays, across boxes, until [WORDS] finished words have been typed (the bar's word ends, [wordTyped]); then it goes.
 *   Keys don't hide it. A Chinese or Japanese composing bubble takes the spot while it's needed (the bar draws that first), and
 *   the note shows again after.
 * - It counts as seen after [SEEN_MILLIS] up; one taken down sooner, by the box closing, counts the next time it's up that long.
 * - It never shows in TitanKeys' own fields, where "Open TitanKeys." would make no sense.
 * It's read-only: drawn above the keyboard's touchable area, so touches go straight to the app.
 *
 * Everything Android is passed in, so tests/notices runs this on the JVM with a pretend clock.
 */
internal class NoticeBubble(
    /** The bubble due now, or null. Called a moment after a box opens, when none is waiting for its words. */
    private val pick: () -> NoticeBoard.Bubble?,
    /** The bar is up where the bubble would float, so it can really be seen. */
    private val visible: () -> Boolean,
    /** The bubble naming this notice counted as seen. */
    private val seen: (String) -> Unit,
    /** Shows these words, or hides the bubble with null. */
    private val show: (String?) -> Unit,
    private val post: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
) {
    /** The bubble picked and not yet done with: shown or waiting for the bar, until [WORDS] words. */
    private var pending: NoticeBoard.Bubble? = null
    private var counted = false
    private var words = 0
    private var up = false
    private var boxOpen = false

    private val countSeen = Runnable {
        val bubble = pending ?: return@Runnable
        if (counted) return@Runnable
        counted = true
        bubble.named.forEach(seen)
    }
    private val open = Runnable { tryShow() }

    val showing get() = up

    private fun tryShow() {
        if (!boxOpen) return
        if (!visible()) {
            post(open, RETRY_MILLIS)
            return
        }
        val bubble = pending ?: pick()?.also { pending = it; counted = false; words = 0 } ?: return
        up = true
        show(bubble.text)
        if (!counted) post(countSeen, SEEN_MILLIS)
    }

    /**
     * A box opened: the bubble shows a moment later ([SETTLE_MILLIS]), once the keyboard's window is up. [ownApp] is TitanKeys'
     * own, such as the playground.
     */
    fun boxOpened(ownApp: Boolean) {
        takeDown()
        boxOpen = !ownApp
        if (boxOpen) post(open, SETTLE_MILLIS)
    }

    /** A word was finished: after [WORDS] of them with the bubble up, it's done and goes. */
    fun wordTyped() {
        if (!up) return
        if (++words < WORDS) return
        takeDown()
        pending = null
    }

    /** The box closed, or the keyboard went away: the bubble goes from view, and waits for the next box if it isn't done. */
    fun boxClosed() {
        boxOpen = false
        takeDown()
    }

    private fun takeDown() {
        cancel(open)
        cancel(countSeen)
        if (!up) return
        up = false
        show(null)
    }

    companion object {
        const val SETTLE_MILLIS = 300L
        const val RETRY_MILLIS = 1_000L
        const val SEEN_MILLIS = 3_000L
        const val WORDS = 5
    }
}
