package com.titankeys.keyboard

import android.content.Context
import com.titankeys.connected.Announcements
import com.titankeys.engine.TypingSettings
import java.time.LocalDate

/**
 * The notices that are current now (#174), from what TitanKeys already knows, and what the user did with them: left with "Leave it",
 * and the days each was seen in the bubble. The keyboard's bubble ([NoticeBubble]), the app's rows (lib/notices.ts) and the front
 * page's rows (GuideActivity) all read [current], so a fixed notice goes from every place at once. [NoticeBoard] has the rules.
 *
 * A notice for an app that blocks Enter from sending (#145) joins [current] here, as an [NoticeBoard.Kind.EnterBlocked].
 */
internal object Notices {
    private const val PREFERENCES = "notices"
    private const val LEFT = "left"
    private const val SEEN = "seen_"
    /** The times a notice's bubble came up today, seen or cut short ([NoticeBoard.Shown]), by id (#221). */
    private const val SHOWN = "shown_"
    /** The day a bubble last counted as seen: one a day in total, except what stops typing. */
    private const val LAST_DAY = "bubble_day"
    /** A box opened in a language without swiping, with swiping on (#142): the notice that swiping is English only, once. */
    private const val ENGLISH_ONLY = "english_only"

    fun today(): Long = LocalDate.now().toEpochDay()

    /** Every notice that's current, left or not, most important first. Reads only preferences and the package list. */
    fun current(context: Context): List<NoticeBoard.Notice> {
        val notices = mutableListOf<NoticeBoard.Notice>()
        if (!PhoneSetup.onScreenKeyboard(context)) notices += NoticeBoard.Notice(ON_SCREEN_KEYBOARD_ID, NoticeBoard.Kind.OnScreenKeyboardOff)
        if (TypingSettings.swipeTyping(context)) {
            for ((app, name) in PhoneChecks.outsideSlidingApps(context))
                notices += NoticeBoard.Notice("swiping:$app", NoticeBoard.Kind.SwipingOff, name)
            // Bubbled once ([NoticeBoard.Kind.EnglishOnly]'s one bubble day), but the card stays on TitanKeys notifications until
            // dismissed (owner, 2026-12-03; was: the row went with the bubble).
            val preferences = preferences(context)
            if (preferences.getBoolean(ENGLISH_ONLY, false) && otherLanguageOn(context))
                notices += NoticeBoard.Notice(ENGLISH_ONLY_ID, NoticeBoard.Kind.EnglishOnly)
        }
        Announcements.latest(context)?.let { latest ->
            notices += NoticeBoard.Notice("update:${latest.version}", NoticeBoard.Kind.Update, latest.version, latest.critical,
                installsItself = AppBuild.play(context))
        }
        // The update and its new settings are one notice (owner, 2026-12-02), counting what What's new lists: the settings this
        // update added that show in this setup ([NewSettings.added]), one count from one source everywhere.
        UpdateNote.due(context)?.let { update ->
            // The bubble says only "Updated to 3.0.6. Open TitanKeys."; the summary waits in What's new (owner, 2026-12-16: the bar's too
            // short for it).
            notices += NoticeBoard.Notice("updated:${update.to}", NoticeBoard.Kind.Updated, update.to, count = NewSettings.added(context).size)
        }
        prune(context, notices.mapTo(mutableSetOf()) { it.id })
        return NoticeBoard.sorted(notices)
    }

    /** The bubble for a box that just opened, or null: a notice is due that hasn't bubbled today ([NoticeBoard.bubble]). */
    fun bubble(context: Context): NoticeBoard.Bubble? {
        val preferences = preferences(context)
        // The cheap check first: most boxes open just after one that had nothing due.
        val now = android.os.SystemClock.uptimeMillis()
        // Use on-screen keyboard off is read before the quiet time, so it's warned of at the first box after it's turned off.
        val keyboardOffDue = now - keyboardOffShown >= KEYBOARD_OFF_MILLIS && !PhoneSetup.onScreenKeyboard(context)
        if (now < quietUntil && !keyboardOffDue) return null
        val current = current(context)
        val seen = current.associate { notice ->
            val days = NoticeBoard.readDays(preferences.getString(SEEN + notice.id, null))
            // Seen more than an hour ago, it counts as not seen today, so it bubbles again (owner, 2026-12-08).
            notice.id to if (notice.id == ON_SCREEN_KEYBOARD_ID && keyboardOffDue) days.filter { it != today() } else days
        }
        val lastDay = preferences.getLong(LAST_DAY, -1L).takeIf { it >= 0 }
        val shown = current.mapNotNull { notice ->
            NoticeBoard.readShown(preferences.getString(SHOWN + notice.id, null))?.let { notice.id to it }
        }.toMap()
        return NoticeBoard.bubble(current, left(context), seen, lastDay, today(), shown, System.currentTimeMillis()).also { if (it == null) quietUntil = now + QUIET_MILLIS }
    }

    /**
     * When the bubble naming Use on-screen keyboard off last counted as seen ([android.os.SystemClock.uptimeMillis]). While the
     * setting stays off it bubbles again after [KEYBOARD_OFF_MILLIS], not once a day: apps sit under the bar until it's fixed.
     */
    private var keyboardOffShown = Long.MIN_VALUE / 2
    private const val KEYBOARD_OFF_MILLIS = 60 * 60 * 1000L

    /** Nothing was due: boxes opening before this ([android.os.SystemClock.uptimeMillis]) don't look again. */
    private var quietUntil = 0L
    private const val QUIET_MILLIS = 5 * 60 * 1000L

    /** The bubble naming [id] came up: one that needs nothing comes back only a few times, and only today (#221). */
    fun shown(context: Context, id: String) {
        val preferences = preferences(context)
        val before = NoticeBoard.readShown(preferences.getString(SHOWN + id, null))
        preferences.edit()
            .putString(SHOWN + id, NoticeBoard.writeShown(NoticeBoard.shownAgain(before, today(), System.currentTimeMillis()))).apply()
    }

    /** The bubble naming [id] stayed up long enough to count: seen today, and today has had its bubble. */
    fun seen(context: Context, id: String) {
        if (id == ON_SCREEN_KEYBOARD_ID) keyboardOffShown = android.os.SystemClock.uptimeMillis()
        val preferences = preferences(context)
        val today = today()
        val days = NoticeBoard.seen(NoticeBoard.readDays(preferences.getString(SEEN + id, null)), today)
        preferences.edit().putString(SEEN + id, NoticeBoard.writeDays(days)).putLong(LAST_DAY, today).apply()
    }

    /** Whether each of [ids] is still current and not dismissed: a waiting bubble with any that isn't is dropped. */
    fun stillDue(context: Context, ids: List<String>): Boolean {
        val current = current(context).map { it.id }.toSet()
        val left = left(context)
        return ids.all { it in current && it !in left }
    }

    /**
     * Forgets what was dismissed or seen for notices that aren't current any more, so a cause that comes back, such as an app
     * going off Sliding Mode 1 again, shows again as new. English only is said once ever, so its days stay.
     */
    private fun prune(context: Context, current: Set<String>) {
        val preferences = preferences(context)
        val left = left(context)
        val keep = left.filterTo(mutableSetOf()) { it in current }
        val stale = preferences.all.keys.filter { key ->
            listOf(SEEN, SHOWN).any { key.startsWith(it) && key.removePrefix(it) !in current && key != it + ENGLISH_ONLY_ID }
        }
        if (keep.size == left.size && stale.isEmpty()) return
        preferences.edit().apply {
            if (keep.size != left.size) putStringSet(LEFT, keep)
            stale.forEach { remove(it) }
        }.apply()
    }

    fun left(context: Context): Set<String> = preferences(context).getStringSet(LEFT, emptySet()).orEmpty().toSet()

    /**
     * "Leave it" on [ids]: their rows move to Settings > Notices > Left alone, and the bubble never names them again. An update
     * left is that version only; "Updated" left also counts as seen, as What's new is a tap away.
     */
    fun leave(context: Context, ids: Collection<String>) {
        preferences(context).edit().putStringSet(LEFT, left(context) + ids).apply()
        if (ids.any { it.startsWith("updated:") }) UpdateNote.markSeen(context)
    }

    /** "Bring back" in Left alone: the row is back at the top, and the bubble may name it again. */
    fun bringBack(context: Context, ids: Collection<String>) {
        preferences(context).edit().putStringSet(LEFT, left(context) - ids.toSet()).apply()
        quietUntil = 0L
    }

    /** A box opened while typing in [english] or not, with swiping on: in another language, swiping being English only is due. */
    fun languageInUse(context: Context, english: Boolean) {
        if (english || !TypingSettings.swipeTyping(context)) return
        val preferences = preferences(context)
        if (preferences.getBoolean(ENGLISH_ONLY, false)) return
        preferences.edit().putBoolean(ENGLISH_ONLY, true).apply()
        quietUntil = 0L
    }

    private fun otherLanguageOn(context: Context): Boolean =
        TypingSettings.inputMethods(context).split(',').map { it.trim() }.any { it.isNotEmpty() && it != InputMethod.ENGLISH_ID }

    const val ENGLISH_ONLY_ID = "english-only"
    const val ON_SCREEN_KEYBOARD_ID = "on-screen-keyboard"

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
