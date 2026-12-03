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
    same(NoticeBoard.text(whatsapp), "Swiping is off in WhatsApp. Open TitanKeys.", "One notice, its own words")
    same(NoticeBoard.text(update), "TitanKeys 3.0.5 is out. Open TitanKeys.", "An update")
    same(NoticeBoard.text(updated), "Updated to 3.0.4. Open TitanKeys.", "#121's line, as a bubble")
    // The update and its new settings are one notice (owner, 2026-12-02), with What's new's count.
    same(NoticeBoard.text(updated.copy(count = 4)), "Updated to 3.0.4 with 4 new settings. Open TitanKeys.", "Updated, with its settings")
    same(NoticeBoard.text(updated.copy(count = 1)), "Updated to 3.0.4 with 1 new setting. Open TitanKeys.", "One new setting")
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
    val bubble = NoticeBoard.bubble(all, emptySet(), emptyMap(), day)!!
    same(bubble.text, "4 TitanKeys notifications. Open TitanKeys.", "More than one: just how many")
    same(bubble.named, NoticeBoard.sorted(all).map { it.id }, "It stands for every notice due")
    // Each notice at most once a day: seen today, it's out; one due left, it gets its own words.
    val today = all.filter { it.id != line.id }.associate { it.id to listOf(day) }
    same(NoticeBoard.bubble(all, emptySet(), today, day)!!.text, "Swiping is off in LINE. Open TitanKeys.", "One due: its own words")
    same(NoticeBoard.bubble(all, emptySet(), today, day)!!.named, listOf(line.id), "And only it counts as seen")
    same(NoticeBoard.bubble(all, emptySet(), all.associate { it.id to listOf(day) }, day), null, "Each at most once a day")
    same(NoticeBoard.bubble(all, emptySet(), all.associate { it.id to listOf(day - 1) }, day)!!.named.size, 4,
        "A new day, each is due again")
    // Seen on three days, it drops out of the bubble.
    val seen = mapOf(whatsapp.id to listOf(day - 3, day - 2, day - 1))
    same(NoticeBoard.bubble(all, emptySet(), seen, day)!!.text, "3 TitanKeys notifications. Open TitanKeys.",
        "Seen on 3 days, it leaves the count")
    // Two showings on one day count as one day.
    same(NoticeBoard.bubble(listOf(whatsapp), emptySet(), mapOf(whatsapp.id to listOf(day - 1, day - 1, day - 1)), day)!!.named,
        listOf(whatsapp.id), "One day seen three times is still one day")
    // Left alone, never in the bubble again.
    same(NoticeBoard.bubble(all, setOf(whatsapp.id, line.id, updated.id), emptyMap(), day)!!.named, listOf(update.id),
        "Leave it takes it out")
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
    var due: NoticeBoard.Bubble? = NoticeBoard.Bubble("Updated to 3.0.4. Open TitanKeys.", listOf("updated:3.0.4"))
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
    // French's region is new only with French on (owner asked, 2026-12-02): "fr" is French's input method id.
    same(NoticeBoard.shown(listOf("frenchRegion"), scrollAssistantOff = true, inputMethods = listOf("en", "zh-hk")), emptyList<String>(),
        "No French, no French's region")
}
