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
    bubbleTiming()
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
    same(NoticeBoard.text(whatsapp, 2), "Swiping is off in WhatsApp, and 2 more. Open TitanKeys.", "The owner's example")
    same(NoticeBoard.text(update, 0), "TitanKeys 3.0.5 is out. Open TitanKeys.", "An update")
    same(NoticeBoard.text(updated, 0), "Updated to 3.0.4. Open TitanKeys.", "#121's line, as a bubble")
    same(NoticeBoard.text(fresh, 0), "3 new settings. Open TitanKeys.", "New settings")
    same(NoticeBoard.text(fresh.copy(count = 1), 0), "1 new setting. Open TitanKeys.", "One new setting")
    same(NoticeBoard.text(english, 0), "Swiping is English only for now. Open TitanKeys.", "Swiping in another language")
    same(NoticeBoard.text(Notice("enter:com.reddit.frontpage", Kind.EnterBlocked, "Reddit"), 0),
        "Enter can't send in Reddit. Open TitanKeys.", "#145's notice")
    // Most important first: typing broken, an update (critical first), a limited feature, good news, requests.
    same(NoticeBoard.sorted(listOf(fresh, english, update, critical, whatsapp)).map { it.id },
        listOf(whatsapp.id, critical.id, update.id, english.id, fresh.id), "Importance")
}

private fun eachNoticeOnceADay() {
    val all = listOf(updated, update, whatsapp, line)
    val day = 20_424L
    val bubble = NoticeBoard.bubble(all, emptySet(), emptyMap(), day)!!
    same(bubble.named, whatsapp.id, "The most important is named")
    same(bubble.text, "Swiping is off in WhatsApp, and 3 more. Open TitanKeys.", "With a count of the others")
    // Each notice at most once a day, and each its own showing (owner, 2026-12-02): once WhatsApp's counted as seen today, the
    // next box opening names the next notice, and so on, one at a time, never stacked; when all were seen today, none.
    val today = mapOf(whatsapp.id to listOf(day))
    same(NoticeBoard.bubble(all, emptySet(), today, day)!!.named, line.id, "Seen today, the next notice gets its own showing")
    same(NoticeBoard.bubble(all, emptySet(), today, day)!!.text, "Swiping is off in LINE, and 2 more. Open TitanKeys.",
        "The count is what's still due today")
    same(NoticeBoard.bubble(all, emptySet(), all.associate { it.id to listOf(day) }, day), null, "Each at most once a day")
    same(NoticeBoard.bubble(all, emptySet(), all.associate { it.id to listOf(day - 1) }, day)!!.named, whatsapp.id,
        "A new day, each is due again")
    // Seen on three days, it drops out of the bubble; the next one is named.
    val seen = mapOf(whatsapp.id to listOf(day - 3, day - 2, day - 1))
    same(NoticeBoard.bubble(all, emptySet(), seen, day)!!.named, line.id, "Seen on 3 days, it leaves the bubble")
    same(NoticeBoard.bubble(all, emptySet(), seen, day)!!.text, "Swiping is off in LINE, and 2 more. Open TitanKeys.",
        "The count leaves out what's done")
    // Two showings on one day count as one day.
    same(NoticeBoard.bubble(all, emptySet(), mapOf(whatsapp.id to listOf(day - 1, day - 1, day - 1)), day)!!.named, whatsapp.id,
        "One day seen three times is still one day")
    // Left alone, never in the bubble again.
    same(NoticeBoard.bubble(all, setOf(whatsapp.id, line.id), emptyMap(), day)!!.named, update.id, "Leave it takes it out")
    same(NoticeBoard.bubble(listOf(whatsapp), setOf(whatsapp.id), emptyMap(), day), null, "Nothing left, no bubble")
    // Swiping being English only is said once.
    same(NoticeBoard.bubble(listOf(english), emptySet(), mapOf(english.id to listOf(day - 1)), day), null,
        "English only is said on one day")
    // Days kept: the last three, today once.
    same(NoticeBoard.seen(listOf(1, 2, 3), 4), listOf(2L, 3L, 4L), "The last three days")
    same(NoticeBoard.seen(listOf(3, 4), 4), listOf(3L, 4L), "Today once")
    same(NoticeBoard.readDays(NoticeBoard.writeDays(listOf(5, 6))), listOf(5L, 6L), "Days round trip")
    same(NoticeBoard.readDays("x,7"), listOf(7L), "A bad day is skipped")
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
    var due: NoticeBoard.Bubble? = NoticeBoard.Bubble("Updated to 3.0.4. Open TitanKeys.", "updated:3.0.4")
    var barUp = true
    val bubble = NoticeBubble({ due }, { barUp }, { seen += it }, { shown = it }, clock::post, clock::cancel)
    fun open() {
        bubble.boxOpened(ownApp = false)
        clock.advance(NoticeBubble.SETTLE_MILLIS)
    }

    bubble.boxOpened(ownApp = false)
    same(shown, null, "Not before the keyboard's window is up")
    clock.advance(NoticeBubble.SETTLE_MILLIS)
    same(shown, "Updated to 3.0.4. Open TitanKeys.", "It shows as a box opens")
    clock.advance(2_000)
    bubble.typed()
    same(shown, null, "The first key hides it at once")
    same(seen, emptyList<String>(), "Cut short before 3 s, it isn't seen")
    clock.advance(20_000)
    same(seen, emptyList<String>(), "And nothing counts it later")

    open()
    same(shown, "Updated to 3.0.4. Open TitanKeys.", "Not seen, it comes back as the next box opens")
    clock.advance(3_000)
    same(seen, listOf("updated:3.0.4"), "Up 3 s, it counts as seen")
    same(shown, "Updated to 3.0.4. Open TitanKeys.", "And stays up")
    clock.advance(7_000)
    same(shown, null, "Gone after 10 s without typing")
    same(seen.size, 1, "Seen once")

    bubble.boxOpened(ownApp = true)
    clock.advance(1_000)
    same(shown, null, "Never in TitanKeys' own fields, where Open TitanKeys makes no sense")

    open()
    clock.advance(1_000)
    bubble.boxClosed()
    same(shown, null, "A box closing hides it")
    clock.advance(5_000)
    same(seen.size, 1, "Closed before 3 s, not seen")

    bubble.boxOpened(ownApp = false)
    bubble.typed()
    clock.advance(1_000)
    same(shown, null, "A key before it shows means it never comes")

    barUp = false
    open()
    same(shown, null, "With the bar off or hidden, no bubble, so nothing is counted as seen")
    clock.advance(5_000)
    same(seen.size, 1, "Still seen once")
    barUp = true

    due = null
    open()
    same(shown, null, "Nothing due, nothing shows")
    bubble.typed()
    same(shown, null, "A key with nothing up does nothing")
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
}
