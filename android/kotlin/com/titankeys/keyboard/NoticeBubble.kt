package com.titankeys.keyboard

/**
 * The notice bubble's timing in a box (#174, owner, 2026-12-01). In chat apps the box sits right above the bar, so the bubble
 * mustn't cover the user's own words for long:
 * - It shows as a box opens, and stays up to [UP_MILLIS] while nothing is typed.
 * - The first key press hides it at once, and the composing bubble (Chinese, Japanese) takes the spot: typing is never delayed.
 * - It counts as seen only after [SEEN_MILLIS] up. One hidden sooner, by a key or by the box closing, isn't seen, and comes back
 *   the next time a box opens.
 * It's read-only: drawn above the keyboard's touchable area, so touches go straight to the app.
 *
 * Everything Android is passed in, so tests/notices runs this on the JVM with a pretend clock.
 */
internal class NoticeBubble(
    /** The bubble due now, or null. Called a moment after a box opens. */
    private val pick: () -> NoticeBoard.Bubble?,
    /**
     * The bar is up where the bubble would float, so it can really be seen: never counted as seen with the bar off or hidden in
     * this app. Asked a moment after the box opens, once the keyboard's window shows.
     */
    private val visible: () -> Boolean,
    /** The bubble naming this notice counted as seen. */
    private val seen: (String) -> Unit,
    /** Shows these words, or hides the bubble with null. */
    private val show: (String?) -> Unit,
    private val post: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
) {
    private var shown: NoticeBoard.Bubble? = null

    private val countSeen = Runnable { shown?.let { seen(it.named) } }
    private val end = Runnable { hide() }
    private val open = Runnable {
        if (!visible()) return@Runnable
        val bubble = pick() ?: return@Runnable
        shown = bubble
        show(bubble.text)
        post(countSeen, SEEN_MILLIS)
        post(end, UP_MILLIS)
    }

    val showing get() = shown != null

    /**
     * A box opened: the bubble shows a moment later ([SETTLE_MILLIS]), once the keyboard's window is up. [ownApp] is TitanKeys'
     * own, such as the playground, where "Open TitanKeys." would make no sense.
     */
    fun boxOpened(ownApp: Boolean) {
        hide()
        if (!ownApp) post(open, SETTLE_MILLIS)
    }

    /** A key was pressed: the bubble goes at once, or never comes, and counts only if it was already up long enough. */
    fun typed() = hide()

    /** The box closed, or the keyboard went away. */
    fun boxClosed() = hide()

    private fun hide() {
        cancel(open)
        cancel(countSeen)
        cancel(end)
        if (shown == null) return
        shown = null
        show(null)
    }

    companion object {
        const val SETTLE_MILLIS = 300L
        const val SEEN_MILLIS = 3_000L
        const val UP_MILLIS = 10_000L
    }
}
