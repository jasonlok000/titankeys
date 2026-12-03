package com.titankeys.keyboard

import android.view.MotionEvent

/**
 * The touchpad in exact typing (#176). Exact typing sends nothing from the touchpad, so a resting finger never reaches a terminal
 * or a remote computer: only swipes for exact typing's panel count here, read the way the Sym panel's and the Chinese bar's bigger
 * menu's are, by a [Contact] of its own that only pages ([Contact.Paging.PagesOnly]): a quick swipe of [Contact.PAGE_KEYS] or more,
 * held [Contact.SETTLE_MILLIS] so that a key press in it calls it off.
 *
 * With the panel closed, a swipe up opens it on the special keys, as a swipe up opens the Chinese bar's bigger menu
 * ([ChineseKeys.swipe]), but not just after a key: fingers typing fast brush the keys upward too. With the panel open, a sideways
 * swipe changes the group or the page and up turns a group's pages, as on the Sym panel, and down closes it (owner, 2026-12-02). A finger on the bottom row that
 * chooses a group, and one resting on a key, are the keyboard's own, as on the Sym panel (TitanKeysIme.hover).
 */
internal class ExactTouchpad(
    /** Runs a settled contact at its deadline, in [android.os.SystemClock.uptimeMillis] time. */
    private val later: (Long, Runnable) -> Unit,
    private val open: () -> Boolean,
    private val act: (Action) -> Unit,
) {
    sealed interface Action {
        /** The panel opens on the special keys. */
        data object Open : Action
        data class Panel(val move: ExactKeys.Move) : Action
    }

    private val contact = Contact().apply {
        paging = Contact.Paging.PagesOnly
        swipes = Contact.Swipes.Off
    }
    private var lastKey = Long.MIN_VALUE / 2

    /** One touchpad event, as [Touchpad.samples] reads it. */
    fun motion(action: Int, samples: List<Sample>, now: Long) {
        when (action) {
            MotionEvent.ACTION_DOWN -> {
                contact.down(samples.firstOrNull() ?: Sample(Float.NaN, Float.NaN, now))
                contact.move(samples.drop(1))
            }
            MotionEvent.ACTION_MOVE -> contact.move(samples)
            MotionEvent.ACTION_UP -> contact.up(samples, now)?.let { pending ->
                later(pending.deadline, Runnable {
                    val swipe = contact.settle(pending, pending.deadline) as? Contact.Outcome.Swipe ?: return@Runnable
                    val points = swipe.points
                    decide(open(), (points.last().x - points.first().x) * 10, (points.last().y - points.first().y) * 4,
                        swipe.startedAt - lastKey)?.let(act)
                })
            }
            MotionEvent.ACTION_CANCEL -> contact.cancelActive()
        }
    }

    /** A phone key went down or up: a contact during a press is no swipe, as everywhere on the touchpad. */
    fun key(code: Int, down: Boolean, time: Long, downTime: Long = time) {
        contact.key(code, down, time, downTime)
        if (down) lastKey = time
    }

    /** The touch is the keyboard's for something else, or the field went: no swipe from it. */
    fun cancel() = contact.cancel()

    companion object {
        /** A swipe up that opens the panel starts at least this long after the last key went down: typing's own pause. */
        const val OPEN_AFTER_KEY_MILLIS = 500L

        /**
         * What a swipe [across] keys and [down] rows does, the panel [open] or not, starting [afterKey] ms after the last key
         * press. Null for nothing.
         */
        fun decide(open: Boolean, across: Float, down: Float, afterKey: Long): Action? {
            if (!open) return if (afterKey >= OPEN_AFTER_KEY_MILLIS &&
                ChineseKeys.swipe(across, down, menuOpen = false) == ChineseKeys.Swipe.OpenMenu) Action.Open else null
            // As the Sym panel's touchpad swipes: a page turn's length or more ([Contact.PAGE_KEYS]).
            if (maxOf(Math.abs(across), Math.abs(down)) < Contact.PAGE_KEYS) return null
            val move = if (Math.abs(down) > Math.abs(across)) {
                if (down < 0) ExactKeys.Move.PageNext else ExactKeys.Move.Close
            } else if (across < 0) ExactKeys.Move.Next else ExactKeys.Move.Previous
            return Action.Panel(move)
        }
    }
}
