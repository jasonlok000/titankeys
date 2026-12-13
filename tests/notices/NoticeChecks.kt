package com.titankeys.keyboard

import com.titankeys.keyboard.NoticeBoard.Kind
import com.titankeys.keyboard.NoticeBoard.Notice

/**
 * The notice system's rules (#174), without the phone: which notice the bubble names, its words, once a day, three days, "Leave
 * it", and the bubble's timing in a box (up to 10 s, seen after 3 s, gone at the first key). Also the New badges' rule (#146).
 */
fun main() {
    words()
    eachNoticeOnceADay()
    onceWhenNothingIsNeeded()
    bubbleTiming()
    onceInTheBox()
    newSettings()
    println("Notice checks passed")
}

private fun same(actual: Any?, expected: Any?, what: String) {
    if (actual != expected) throw AssertionError("$what: expected <$expected>, got <$actual>")
}

private val whatsapp = Notice("swiping:com.whatsapp", Kind.SwipingOff, "WhatsApp")
private val line = Notice("swiping:jp.naver.line.android", Kind.SwipingOff, "LINE")
private val update = Notice("update:3.0.5", Kind.Update, "3.0.5")
private val critical = Notice("update:3.0.6", Kind.Update, "3.0.6", critical = true)
private val updated = Notice("updated:3.0.4", Kind.Updated, "3.0.4")
private val fresh = Notice("new-settings:3.0.4", Kind.NewSettings, count = 3)
private val english = Notice("english-only", Kind.EnglishOnly)

private fun words() {
    same(NoticeBoard.text(whatsapp), "Swiping is off in WhatsApp. Open TitanKeys.", "One notice, its own words")
    same(NoticeBoard.text(update), "TitanKeys 3.0.5 is out. Open TitanKeys.", "An update")
    same(NoticeBoard.text(updated), "Updated to 3.0.4. Open TitanKeys.", "#121's line, as a bubble")
    // The update and its new settings are one notice (owner, 2026-12-02), with What's new's count.
    same(NoticeBoard.text(updated.copy(count = 4)), "Updated to 3.0.4 with 4 new settings. Open TitanKeys.", "Updated, with its settings")
    same(NoticeBoard.text(updated.copy(count = 1)), "Updated to 3.0.4 with 1 new setting. Open TitanKeys.", "One new setting")
    // Its summary says what the update is for (owner, 2026-12-08).
    same(NoticeBoard.text(updated.copy(subject = "3.0.5", summary = "Works on Android 17 now.")),
        "Updated to 3.0.5. Works on Android 17 now. Open TitanKeys.", "Updated, with its summary")
    same(NoticeBoard.text(updated.copy(summary = "Works on Android 17 now")), "Updated to 3.0.4. Works on Android 17 now. Open TitanKeys.",
        "A summary without its full stop gets one")
    same(NoticeBoard.count(3), "3 TitanKeys notifications. Open TitanKeys.", "More than one: just how many")
    same(NoticeBoard.text(english), "Swiping is English only for now. Open TitanKeys.", "Swiping in another language")
    same(NoticeBoard.text(Notice("enter:com.reddit.frontpage", Kind.EnterBlocked, "Reddit")),
        "Enter can't send in Reddit. Open TitanKeys.", "#145's notice")
    // Most important first: typing broken, an update (critical first), a limited feature, good news, requests.
    same(NoticeBoard.sorted(listOf(fresh, english, update, critical, whatsapp)).map { it.id },
        listOf(whatsapp.id, critical.id, update.id, english.id, fresh.id), "Importance")
}

private fun eachNoticeOnceADay() {
    val all = listOf(updated, update, whatsapp, line)
    val day = 20_424L
    // More than one due (owner, 2026-12-02): just how many, no names, and all of them count as seen together.
    val bubble = NoticeBoard.bubble(all, emptySet(), emptyMap(), null, day)!!
    same(bubble.text, "4 TitanKeys notifications. Open TitanKeys.", "More than one: just how many")
    same(bubble.named, NoticeBoard.sorted(all).map { it.id }, "It stands for every notice due")
    // Each notice at most once a day: seen today, it's out; one due left, it gets its own words.
    val today = all.filter { it.id != line.id }.associate { it.id to listOf(day) }
    same(NoticeBoard.bubble(all, emptySet(), today, null, day)!!.text, "Swiping is off in LINE. Open TitanKeys.", "One due: its own words")
    same(NoticeBoard.bubble(all, emptySet(), today, null, day)!!.named, listOf(line.id), "And only it counts as seen")
    same(NoticeBoard.bubble(all, emptySet(), all.associate { it.id to listOf(day) }, null, day), null, "Each at most once a day")
    same(NoticeBoard.bubble(all, emptySet(), all.associate { it.id to listOf(day - 1) }, null, day)!!.named,
        listOf(whatsapp.id, line.id, update.id), "A new day, each is due again, but not one that needs nothing (#221)")
    // Seen on three days, it drops out of the bubble.
    val seen = mapOf(whatsapp.id to listOf(day - 3, day - 2, day - 1))
    same(NoticeBoard.bubble(all, emptySet(), seen, null, day)!!.text, "3 TitanKeys notifications. Open TitanKeys.",
        "Seen on 3 days, it leaves the count")
    // Two showings on one day count as one day.
    same(NoticeBoard.bubble(listOf(whatsapp), emptySet(), mapOf(whatsapp.id to listOf(day - 1, day - 1, day - 1)), null, day)!!.named,
        listOf(whatsapp.id), "One day seen three times is still one day")
    // Left alone, never in the bubble again.
    same(NoticeBoard.bubble(all, setOf(whatsapp.id, line.id, updated.id), emptyMap(), null, day)!!.named, listOf(update.id),
        "Leave it takes it out")
    same(NoticeBoard.bubble(listOf(whatsapp), setOf(whatsapp.id), emptyMap(), null, day), null, "Nothing left, no bubble")
    // Swiping being English only is said once.
    same(NoticeBoard.bubble(listOf(english), emptySet(), mapOf(english.id to listOf(day - 1)), null, day), null,
        "English only is said on one day")
    // At most one bubble a day in total (owner, 2026-12-02): after one today, only what stops typing may bubble.
    val updatedSeen = mapOf(updated.id to listOf(day - 1))
    same(NoticeBoard.bubble(listOf(updated, update), emptySet(), updatedSeen, day, day), null, "Today had its bubble")
    // An update starts the count again (owner, 2026-12-08): its first bubble shows on a day that already had one, but only once.
    same(NoticeBoard.bubble(listOf(updated, update), emptySet(), emptyMap(), day, day)!!.named, listOf(updated.id),
        "An update's first bubble skips the day's limit")
    same(NoticeBoard.bubble(listOf(updated), emptySet(), mapOf(updated.id to listOf(day)), day, day), null,
        "And once it's seen, the day's limit holds again")
    // Use on-screen keyboard off stops typing on Android 17: it bubbles again the same day, and on more days than the rest.
    val keyboardOff = Notice("on-screen-keyboard", Kind.OnScreenKeyboardOff)
    same(NoticeBoard.text(keyboardOff), "Use on-screen keyboard is off. Open TitanKeys.", "Its words")
    same(NoticeBoard.bubble(listOf(keyboardOff, update), emptySet(), emptyMap(), day, day)!!.named, listOf(keyboardOff.id),
        "Use on-screen keyboard off skips the day's limit")
    same(NoticeBoard.bubble(listOf(keyboardOff), emptySet(), mapOf(keyboardOff.id to listOf(day - 3, day - 2, day - 1)), day, day)!!.named,
        listOf(keyboardOff.id), "It comes back after three days, until it's fixed")
    same(Kind.OnScreenKeyboardOff.stopsTyping, true, "It counts as stopping typing")
    same(NoticeBoard.bubble(listOf(updated, update), emptySet(), emptyMap(), day - 1, day)!!.text, "2 TitanKeys notifications. Open TitanKeys.",
        "A new day, its one bubble")
    same(NoticeBoard.bubble(listOf(updated, whatsapp), emptySet(), updatedSeen, day, day)!!.named, listOf(whatsapp.id),
        "What stops typing may bubble again the same day")
    same(NoticeBoard.bubble(listOf(whatsapp), emptySet(), mapOf(whatsapp.id to listOf(day)), day, day), null,
        "But still once a day itself")
    same(Kind.SwipingOff.stopsTyping && !Kind.Updated.stopsTyping && !Kind.Update.stopsTyping, true, "Only importance 1 stops typing")
    // Days kept: the last three, today once.
    same(NoticeBoard.seen(listOf(1, 2, 3), 4), listOf(2L, 3L, 4L), "The last three days")
    same(NoticeBoard.seen(listOf(3, 4), 4), listOf(3L, 4L), "Today once")
    same(NoticeBoard.readDays(NoticeBoard.writeDays(listOf(5, 6))), listOf(5L, 6L), "Days round trip")
    same(NoticeBoard.readDays("x,7"), listOf(7L), "A bad day is skipped")
}

/** #221 (owner): a notice that needs nothing bubbles once; cut short, at most 2 more times the same day, minutes apart. */
private fun onceWhenNothingIsNeeded() {
    val day = 20_424L
    val at = 1_000_000_000L
    val gap = NoticeBoard.RETRY_GAP_MILLIS
    fun due(notice: Notice, shown: NoticeBoard.Shown?, today: Long, now: Long, seen: List<Long> = emptyList()) =
        NoticeBoard.bubble(listOf(notice), emptySet(), mapOf(notice.id to seen), null, today,
            listOfNotNull(shown?.let { notice.id to it }).toMap(), now) != null
    val playUpdate = update.copy(installsItself = true)
    for (notice in listOf(updated, fresh, english, playUpdate)) {
        val what = notice.kind.name
        same(due(notice, null, day, at), true, "$what: its bubble")
        same(due(notice, null, day + 1, at, listOf(day)), false, "$what: seen once, never again")
        var shown = NoticeBoard.shownAgain(null, day, at)
        same(due(notice, shown, day, at + gap - 1), false, "$what: cut short, not on the next box")
        same(due(notice, shown, day, at + gap), true, "$what: back a few minutes later")
        same(due(notice, shown, day + 1, at + gap), false, "$what: never the next day")
        shown = NoticeBoard.shownAgain(shown, day, at + gap)
        same(due(notice, shown, day, at + 2 * gap), true, "$what: back a second time")
        shown = NoticeBoard.shownAgain(shown, day, at + 2 * gap)
        same(due(notice, shown, day, at + 9 * gap), false, "$what: not a third")
    }
    // What asks something of the user keeps its rules: the next box, and 3 days.
    for (notice in listOf(whatsapp, update, Notice("enter:a", Kind.EnterBlocked, "Reddit"))) {
        val shown = NoticeBoard.Shown(day, 5, at)
        same(due(notice, shown, day, at + 1), true, "${notice.kind}: still on the next box")
        same(due(notice, shown, day + 1, at, listOf(day - 1, day)), true, "${notice.kind}: still a third day")
    }
    same(NoticeBoard.bubble(listOf(updated, english), emptySet(), emptyMap(), null, day)!!.once, true, "Nothing needed: once")
    same(NoticeBoard.bubble(listOf(updated, whatsapp), emptySet(), emptyMap(), null, day)!!.once, false, "One needs a fix: as before")
    val shown = NoticeBoard.Shown(day, 2, 1_765_500_000_000L)
    same(NoticeBoard.readShown(NoticeBoard.writeShown(shown)), shown, "Shown round trip")
    same(listOf(null, "", "x,1,2", "1,2").map(NoticeBoard::readShown), listOf(null, null, null, null), "Unreadable: never shown")
}

/** A pretend clock: runnables run when [advance] passes their time. */
private class Clock {
    var now = 0L
    val due = mutableListOf<Pair<Long, Runnable>>()
    fun post(run: Runnable, delay: Long) { due += now + delay to run }
    fun cancel(run: Runnable) { due.removeAll { it.second === run } }
    fun advance(millis: Long) {
        val until = now + millis
        while (true) {
            val next = due.filter { it.first <= until }.minByOrNull { it.first } ?: break
            due.remove(next)
            now = next.first
            next.second.run()
        }
        now = until
    }
}

private fun bubbleTiming() {
    val clock = Clock()
    var shown: String? = null
    val seen = mutableListOf<String>()
    var picks = 0
    var due: NoticeBoard.Bubble? = NoticeBoard.Bubble("Updated to 3.0.4. Open TitanKeys.", listOf("updated:3.0.4"))
    var barUp = false
    var stale = setOf<String>()
    val bubble = NoticeBubble({ picks++; due }, { barUp }, { seen += it }, { shown = it }, clock::post, clock::cancel,
        stillDue = { waiting -> waiting.named.none { it in stale } })
    val words = "Updated to 3.0.4. Open TitanKeys."

    // It waits for the bar: never while the keyboard or the bar is hidden (owner, 2026-12-02).
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, null, "Bar hidden, no bubble")
    clock.advance(10_000)
    same(shown, null, "Still waiting")
    same(seen, emptyList<String>(), "Never seen while hidden")
    same(clock.due.isEmpty(), true, "No timer polls while it waits (code review, 2026-12-03)")
    barUp = true
    bubble.barShown()
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, words, "The bar shows, so does the bubble")
    clock.advance(NoticeBubble.SEEN_MILLIS)
    same(seen, listOf("updated:3.0.4"), "Up a few seconds, it counts as seen")
    // No timer: it stays until 5 characters typed (owner, 2026-12-02 night).
    clock.advance(60_000)
    same(shown, words, "No timer takes it down")
    repeat(NoticeBubble.CHARACTERS - 1) { bubble.typed() }
    same(shown, words, "Four characters, still up")
    bubble.typed()
    same(shown, null, "Five characters, it goes")
    same(seen.size, 1, "Seen once")

    // A box closing takes it from view; not done, it comes back in the next box, the same bubble, not picked again.
    due = NoticeBoard.Bubble("2 TitanKeys notifications. Open TitanKeys.", listOf("a", "b"))
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, "2 TitanKeys notifications. Open TitanKeys.", "A new box, the next due")
    clock.advance(1_000)
    bubble.typed(); bubble.typed()
    bubble.boxClosed()
    same(shown, null, "A box closing hides it")
    clock.advance(5_000)
    same(seen.size, 1, "Closed before it counted, not seen")
    val picked = picks
    due = null
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, "2 TitanKeys notifications. Open TitanKeys.", "Back in the next box")
    same(picks, picked, "The same bubble, not picked again")
    clock.advance(NoticeBubble.SEEN_MILLIS)
    same(seen, listOf("updated:3.0.4", "a", "b"), "Every notice in it counts as seen")
    repeat(3) { bubble.typed() }
    same(shown, null, "Its five characters counted across boxes")

    bubble.boxOpened(quiet = true)
    clock.advance(1_000)
    same(shown, null, "Never in TitanKeys' own fields or exact typing apps (AnyDesk, terminals)")

    // A waiting bubble whose notice was fixed or dismissed meanwhile is dropped, not shown with old words.
    due = NoticeBoard.Bubble("Swiping is off in WhatsApp. Open TitanKeys.", listOf("swiping:a"))
    barUp = false
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, null, "Picked, waiting for the bar")
    due = null
    stale = setOf("swiping:a")
    barUp = true
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, null, "Fixed meanwhile: dropped")
    stale = emptySet()
    // With nothing due, nothing waits for the bar.
    barUp = false
    val before = picks
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(picks, before + 1, "Asked once")
    same(clock.due.isEmpty(), true, "Nothing due, nothing scheduled")
    barUp = true

    // Waiting in an exact typing app, it shows in the next ordinary box; a swiped word counts as all its characters.
    due = NoticeBoard.Bubble("Updated to 3.0.4. Open TitanKeys.", listOf("updated:3.0.4"))
    bubble.boxOpened(quiet = true)
    clock.advance(2_000)
    same(shown, null, "Nothing in AnyDesk")
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, words, "The next ordinary box has it")
    bubble.typed(NoticeBubble.CHARACTERS)
    same(shown, null, "A swiped word types enough")
    due = null

    bubble.boxOpened(quiet = false)
    clock.advance(1_000)
    same(shown, null, "Nothing due, nothing shows")
    bubble.typed()
    same(shown, null, "Typing with nothing up does nothing")
}

/** #221: a bubble that needs nothing doesn't wait for the next box, and Teams' hide and show is the same box. */
private fun onceInTheBox() {
    val clock = Clock()
    var words: String? = null
    val seen = mutableListOf<String>()
    var shows = 0
    var due: NoticeBoard.Bubble? = NoticeBoard.Bubble("Updated to 3.1.", listOf("updated:3.1"), once = true)
    val bubble = NoticeBubble({ due }, { true }, { seen += it }, { words = it }, clock::post, clock::cancel, shown = { shows++ })
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(words to shows, "Updated to 3.1." to 1, "It comes up, and that's kept")
    clock.advance(1_000)
    bubble.boxClosed()
    due = null
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(words, null, "Cut short, the next box doesn't have it")
    bubble.boxClosed()

    for (once in listOf(true, false)) {
        seen.clear()
        shows = 0
        due = NoticeBoard.Bubble("Teams", listOf("teams"), once)
        bubble.boxOpened(quiet = false)
        clock.advance(NoticeBubble.SETTLE_MILLIS + 2_500)
        // Teams' hide and show, with the 3 seconds passing while the keyboard is away.
        bubble.boxClosed(returning = true)
        clock.advance(1_000)
        same(seen, emptyList<String>(), "Not counted while it's away")
        bubble.barShown()
        bubble.boxOpened(quiet = false, returning = true)
        clock.advance(NoticeBubble.SETTLE_MILLIS)
        same(words, "Teams", "Still up after the hide and show")
        same(seen to shows, listOf("teams") to 1, "Its seen time went on, as one show")
        bubble.typed(NoticeBubble.CHARACTERS)
        same(words, null, "Typing takes it down as ever")
        due = null
    }
    // The show never came: the next box is a new one, and nothing counted.
    seen.clear()
    due = NoticeBoard.Bubble("Teams", listOf("teams"), once = true)
    bubble.boxOpened(quiet = false)
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    bubble.boxClosed(returning = true)
    clock.advance(10_000)
    due = null
    bubble.boxOpened(quiet = false)
    clock.advance(10_000)
    same(words to seen, null to emptyList<String>(), "Never back: cut short")
}

private fun newSettings() {
    val added = mapOf("emojiStays" to "3.0.3", "notices" to "3.0.4")
    same(NoticeBoard.newSince(added, "3.0.2", "3.0.4", emptySet()), listOf("emojiStays", "notices"), "From 3.0.2, 3.0.3's are new too")
    same(NoticeBoard.newSince(added, "3.0.3", "3.0.4", emptySet()), listOf("notices"), "From 3.0.3, only 3.0.4's")
    same(NoticeBoard.newSince(added, "3.0.4", "3.0.5", emptySet()), emptyList<String>(), "For one update only")
    same(NoticeBoard.newSince(added, "3.0.2", "3.0.4", setOf("notices")), listOf("emojiStays"), "Opened, it's not new any more")
    same(NoticeBoard.newSince(added, null, "3.0.4", emptySet()), emptyList<String>(), "A fresh install has nothing new")
    same(NoticeBoard.newSince(mapOf("later" to "3.1.0"), "3.0.2", "3.0.4", emptySet()), emptyList<String>(), "Not from a later version")
    // A badge only counts where its setting shows (#146): the home screen's shortcuts with Scroll assistant off, French's region
    // with French on.
    val all = listOf("flickPick", "homeShortcuts", "frenchRegion")
    same(NoticeBoard.shown(all, scrollAssistantOff = true, inputMethods = listOf("en", "fr")), all, "Everything shows")
    same(NoticeBoard.shown(all, scrollAssistantOff = false, inputMethods = listOf("en")), listOf("flickPick"),
        "Scroll assistant on and no French: only what shows")
    same(NoticeBoard.shown(all, scrollAssistantOff = false, inputMethods = listOf("fr")), listOf("flickPick", "frenchRegion"),
        "French on")
    // French's region is new only with French on (owner asked, 2026-12-02): "fr" is French's input method id.
    same(NoticeBoard.shown(listOf("frenchRegion"), scrollAssistantOff = true, inputMethods = listOf("en", "zh-hk")), emptyList<String>(),
        "No French, no French's region")
}
