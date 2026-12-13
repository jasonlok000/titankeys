package com.titankeys.keyboard

/**
 * The notice bubble's life in the keyboard (#174; owner, 2026-12-02, replacing the 10-second timer):
 * - It's picked a moment after a box opens, and shows only once the bar is really up: with the keyboard or the bar hidden it
 *   waits for the bar to show ([barShown]), with no timer, and never counts as seen meanwhile. Nothing due, nothing waits.
 * - A waiting bubble whose notices aren't current any more (fixed, or dismissed) is dropped as the next box opens ([stillDue]),
 *   so it never shows old words.
 * - Once up it stays, across boxes, until [CHARACTERS] characters have been typed ([typed]: a key that types one, or a swiped
 *   word, which counts as all of them); then it goes (owner, 2026-12-02 night: 5 characters, not 5 words). A Chinese or Japanese composing bubble takes the spot while it's needed (the bar draws that first), and
 *   the note shows again after.
 * - It counts as seen after [SEEN_MILLIS] up; one taken down sooner, by the box closing, counts the next time it's up that long.
 * - A bubble that needs nothing from the user ([NoticeBoard.Bubble.once], #221) doesn't wait for the next box once it was up: gone from
 *   view, it's done, or comes back later the same day as [NoticeBoard.bubble] allows.
 * - Microsoft Teams' hide and show (TitanKeysIme.recycle) is the same box: the bubble stays, and so does its time to count as seen
 *   (#221). Each such hide took it down before it counted, so it came back on every box.
 * - It never shows in TitanKeys' own fields, where "Open TitanKeys." would make no sense, nor in exact typing apps (AnyDesk,
 *   terminals), where it covered the remote screen (owner, 2026-12-02 night): it waits for the next ordinary box.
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
    /** Whether every notice a bubble stands for is still current and not dismissed. */
    private val stillDue: (NoticeBoard.Bubble) -> Boolean = { true },
    /** The bubble naming this notice came up, whether or not it goes on to count as seen. */
    private val shown: (String) -> Unit = {},
) {
    /** The bubble picked and not yet done with: shown or waiting for the bar, until [CHARACTERS] characters. */
    private var pending: NoticeBoard.Bubble? = null
    private var counted = false
    private var characters = 0
    private var up = false
    private var boxOpen = false
    /** The keyboard hid itself and comes back to the same box at once; [countsOnReturn]: the time to count as seen passed meanwhile. */
    private var away = false
    private var countsOnReturn = false

    private val countSeen: Runnable = Runnable {
        val bubble = pending ?: return@Runnable
        if (counted) return@Runnable
        if (away) {
            countsOnReturn = true
            return@Runnable
        }
        counted = true
        bubble.named.forEach(seen)
    }
    private val open = Runnable { tryShow() }

    val showing get() = up

    private fun tryShow() {
        if (!boxOpen || up) return
        // What's due first, cheaply: with nothing due, nothing waits for the bar.
        val bubble = pending ?: pick()?.also { pending = it; counted = false; characters = 0 } ?: return
        if (!visible()) return
        up = true
        show(bubble.text)
        bubble.named.forEach(shown)
        if (!counted) post(countSeen, SEEN_MILLIS)
    }

    /**
     * A box opened: the bubble shows a moment later ([SETTLE_MILLIS]), once the keyboard's window is up. [quiet] is a box where it
     * never shows: TitanKeys' own, such as the playground, or an exact typing app's. [returning] is the same box after the
     * keyboard's own hide and show, so the bubble goes on as it was.
     */
    fun boxOpened(quiet: Boolean, returning: Boolean = false) {
        if (returning && boxOpen && !quiet) {
            back()
            if (!up) {
                cancel(open)
                post(open, SETTLE_MILLIS)
            }
            return
        }
        takeDown()
        if (pending?.let(stillDue) == false) pending = null
        boxOpen = !quiet
        if (boxOpen) post(open, SETTLE_MILLIS)
    }

    /** The keyboard's window or its bar just showed: a bubble waiting for it shows a moment later. */
    fun barShown() {
        back()
        if (!boxOpen || up || pending == null) return
        cancel(open)
        post(open, SETTLE_MILLIS)
    }

    /** [count] characters were typed: after [CHARACTERS] of them with the bubble up, it's done and goes. */
    fun typed(count: Int = 1) {
        if (!up) return
        characters += count
        if (characters < CHARACTERS) return
        takeDown()
        pending = null
    }

    /**
     * The box closed, or the keyboard went away: the bubble goes from view, and waits for the next box if it isn't done. [returning]:
     * the keyboard hid itself and comes straight back to this box, so nothing changes.
     */
    fun boxClosed(returning: Boolean = false) {
        if (returning && boxOpen) {
            away = true
            return
        }
        boxOpen = false
        takeDown()
    }

    /** The keyboard is back after its own hide. */
    private fun back() {
        away = false
        if (!countsOnReturn) return
        countsOnReturn = false
        countSeen.run()
    }

    private fun takeDown() {
        cancel(open)
        cancel(countSeen)
        away = false
        countsOnReturn = false
        if (!up) return
        up = false
        show(null)
        if (pending?.once == true) pending = null
    }

    companion object {
        const val SETTLE_MILLIS = 300L
        const val SEEN_MILLIS = 3_000L
        const val CHARACTERS = 5
    }
}
