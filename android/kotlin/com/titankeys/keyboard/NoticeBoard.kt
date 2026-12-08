package com.titankeys.keyboard

import com.titankeys.connected.Feed

/**
 * One notice system (#174): every TitanKeys notice shows two ways. In any app, a brief read-only bubble just above the bar, where
 * the Chinese composing bubble sits, in a few words ending "Open TitanKeys." ([NoticeBubble]); in the app, a row at the top of
 * the front page and Settings, with a fix and "Leave it" (lib/notices.ts). The bar itself is only for words.
 *
 * This part decides which notice the bubble names, and needs no Android, so tests/notices runs it as it is. The rules (owner,
 * 2026-12-01):
 * - Only ever one bubble, never stacked: with one notice due, its own short words; with more, just how many ("3 TitanKeys
 *   notifications"), and they all count as seen (owner, 2026-12-02). At most one bubble a day in total; the rest wait in TitanKeys
 *   notifications or for the next day, except what stops typing ([Kind.stopsTyping]), which may bubble whenever it arises.
 * - An update and its new settings are one notice, "Updated to 3.0.4 with 4 new settings" (owner, 2026-12-02).
 * - It counts as seen only after about 3 seconds up; one cut short comes back the next time a box opens.
 * - A notice drops out of the bubble after being seen on 3 days (some on 1); its row stays until it's fixed or left.
 * - A notice left with "Leave it" never shows in the bubble again.
 * - Importance: 1 things that break typing, 2 an update (critical first), 3 things that limit a feature, 4 good news, 5 requests.
 *   lib/notices.ts sorts the rows by the same numbers (tools/checks/notices.test.ts keeps them the same).
 */
internal object NoticeBoard {
    enum class Kind(val importance: Int, val bubbleDays: Int) {
        /** Swiping is off in an app: it isn't on Sliding Mode 1 (#142). [Notice.subject] is the app's name. */
        SwipingOff(1, 3),
        /**
         * Android 17 on the Titan: "Use on-screen keyboard" is off, so apps sit under the bar ([PhoneSetup.onScreenKeyboard]). It
         * stops typing, so it skips the one-a-day limit, and it comes back each hour until it's fixed (Notices.bubble; owner, 2026-12-08).
         */
        OnScreenKeyboardOff(1, 9),
        /** A newer TitanKeys is out (#137). [Notice.subject] is its version. */
        Update(2, 3),
        /** Enter can't send in an app that blocks keyboards (#145). [Notice.subject] is the app's name. */
        EnterBlocked(3, 3),
        /** Swiping types English only for now, and a language without it is on (#142). Said once. */
        EnglishOnly(3, 1),
        /** TitanKeys was just updated (#121). [Notice.subject] is the new version. */
        Updated(4, 3),
        /** Settings added since the version someone came from (#146). [Notice.count] is how many. */
        NewSettings(4, 3),
        /** Something we'd like you to do, such as becoming a tester. [Notice.subject] is the bubble's words. */
        Request(5, 3),
        ;

        /** Typing doesn't work until it's fixed (importance 1): it may bubble on a day that already had a bubble. */
        val stopsTyping get() = importance == 1
    }

    /** A notice that's current now: [id] is stable across days, such as "swiping:com.whatsapp" or "update:3.0.5". */
    data class Notice(val id: String, val kind: Kind, val subject: String = "", val critical: Boolean = false, val count: Int = 0,
        /** An update's one-line summary from its notes, said after "Updated to" (owner, 2026-12-08: say it works now). */
        val summary: String = "")

    /** What the bubble says, and the notices it stands for, which all count as seen once it was up long enough. */
    data class Bubble(val text: String, val named: List<String>)

    const val OPEN = "Open TitanKeys."

    /** Most important first; a critical update before any other update; then in the order given. */
    fun sorted(notices: List<Notice>): List<Notice> =
        notices.withIndex().sortedWith(compareBy({ it.value.kind.importance }, { if (it.value.critical) 0 else 1 }, { it.index }))
            .map { it.value }

    /** The notice's own words, before the count and "Open TitanKeys.". */
    fun words(notice: Notice): String = when (notice.kind) {
        Kind.SwipingOff -> "Swiping is off in ${notice.subject}"
        Kind.OnScreenKeyboardOff -> "Use on-screen keyboard is off"
        Kind.Update -> "TitanKeys ${notice.subject} is out"
        Kind.EnterBlocked -> "Enter can't send in ${notice.subject}"
        Kind.EnglishOnly -> "Swiping is English only for now"
        Kind.Updated -> "Updated to ${notice.subject}" + when (notice.count) {
            0 -> ""
            1 -> " with 1 new setting"
            else -> " with ${notice.count} new settings"
        }
        Kind.NewSettings -> if (notice.count == 1) "1 new setting" else "${notice.count} new settings"
        Kind.Request -> notice.subject
    }

    /** One notice's bubble: "Swiping is off in WhatsApp. Open TitanKeys." */
    fun text(notice: Notice): String =
        words(notice) + ". " + (if (notice.kind == Kind.Updated && notice.summary.isNotBlank()) sentence(notice.summary) + " " else "") + OPEN

    /** A summary as one sentence: its own full stop, or one added. */
    private fun sentence(text: String) = text.trim().let { if (it.last() in ".!?") it else "$it." }

    /** More than one due: just how many, no names (owner, 2026-12-02): "3 TitanKeys notifications. Open TitanKeys." */
    fun count(due: Int): String = "$due TitanKeys notifications. " + OPEN

    /**
     * The bubble for a box opening on [today] (days since 1970), or null. [seenDays] holds, by id, the days each notice counted
     * as seen in the bubble. A notice is due unless it was left, was seen today, or was seen on its kind's [Kind.bubbleDays].
     */
    fun bubble(current: List<Notice>, left: Set<String>, seenDays: Map<String, List<Long>>, lastDay: Long?, today: Long): Bubble? {
        val due = sorted(current).filter { notice ->
            val days = seenDays[notice.id].orEmpty()
            notice.id !in left && today !in days && days.distinct().size < notice.kind.bubbleDays &&
                // At most one bubble a day in total ([lastDay] is the day one last counted as seen); only what stops typing may
                // bubble again the same day (owner, 2026-12-02).
                // An update starts the count again: its first bubble shows even on a day that had one (owner, 2026-12-08).
                (lastDay != today || notice.kind.stopsTyping || notice.kind == Kind.Updated && days.isEmpty())
        }
        val first = due.firstOrNull() ?: return null
        return if (due.size == 1) Bubble(text(first), listOf(first.id)) else Bubble(count(due.size), due.map { it.id })
    }

    /** [days] with [today] added, keeping the last three distinct days: all the bubble needs. */
    fun seen(days: List<Long>, today: Long): List<Long> = (days.filter { it != today } + today).takeLast(3)

    /**
     * New badges (#146): the ids in [added] (id to the version that added it) new since [from], the version someone updated
     * from, up to [current], and not [opened]. A fresh install ([from] null) has nothing new; the next update starts from a
     * version that had them, so a badge lasts one update.
     */
    fun newSince(added: Map<String, String>, from: String?, current: String, opened: Set<String>): List<String> {
        if (from == null) return emptyList()
        return added.filter { (id, version) ->
            id !in opened && Feed.compareVersions(version, from) > 0 && Feed.compareVersions(version, current) <= 0
        }.keys.toList()
    }

    /**
     * The new settings among [fresh] that show in this setup, so a badge, and the notice's count, never points at a setting you
     * can't see: Keep the home screen's shortcuts shows only with TitanKeys' Scroll assistant off ([scrollAssistantOff], #148),
     * and French's region only with French on ([inputMethods], #154).
     */
    fun shown(fresh: List<String>, scrollAssistantOff: Boolean, inputMethods: Collection<String>): List<String> = fresh.filter { id ->
        when (id) {
            "homeShortcuts" -> scrollAssistantOff
            "frenchRegion" -> "fr" in inputMethods
            else -> true
        }
    }

    /** Seen days as kept in preferences, "20423,20424", and back. Anything unreadable counts as never seen. */
    fun readDays(text: String?): List<Long> = text.orEmpty().split(',').mapNotNull { it.trim().toLongOrNull() }
    fun writeDays(days: List<Long>): String = days.joinToString(",")
}
