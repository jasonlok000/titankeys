package com.titankeys.keyboard

/**
 * #144: a cursor report that never comes must not stall the keyboard until a restart.
 *
 * [Asker] follows [ConnectionEditor.state]'s rules for the report path: one request at a time, none while a late report may
 * still come, a give-up after 500 ms, and a report that answers the request or is used up as the late one.
 */
private class Asker(private val clock: () -> Long) {
    val stale = StaleReport(clock)
    var pending: Long? = null
    var requests = 0
    var answers = 0

    /** Asks for the cursor: true when a request went to the app. */
    fun ask(): Boolean {
        if (pending != null || stale.waiting) return false
        requests++
        pending = clock()
        return true
    }

    /** The 500 ms timeout, as ConnectionEditor posts it, then cancelState. */
    fun tick() {
        val asked = pending ?: return
        if (clock() - asked >= 500) {
            pending = null
            stale.expect()
        }
    }

    /** ConnectionEditor.cursorAnchor. */
    fun report() {
        if (stale.takeReport()) return
        if (pending != null) {
            pending = null
            answers++
        }
    }

    /** ConnectionEditor.fieldStarted: cancelState, then the wait ends. */
    fun fieldStarted() {
        if (pending != null) {
            pending = null
            stale.expect()
        }
        stale.clear()
    }
}

private fun check(passed: Boolean, message: String) {
    if (!passed) throw AssertionError(message)
}

fun main() {
    staleReport()
    readBudget()
    println("PASS: lag checks")
}

private fun staleReport() {
    var now = 0L
    val asker = Asker { now }

    // The app answers as it should.
    check(asker.ask(), "The first request goes to the app")
    now += 20
    asker.report()
    check(asker.answers == 1, "A report in time answers the request")

    // One report is dropped: the request times out and its report never comes.
    check(asker.ask(), "The next request goes to the app")
    now += 500
    asker.tick()
    check(asker.stale.waiting, "After a give-up, a late report may still come")
    now += 100
    check(!asker.ask(), "A request straight after a give-up waits for the late report")
    now += StaleReport.LIMIT_MILLIS
    check(!asker.stale.waiting, "The wait for a late report ends after its limit")
    check(asker.ask(), "A dropped report no longer stops the next request (it stalled until a restart before 3.0.4)")
    now += 20
    asker.report()
    check(asker.answers == 2, "and that request is answered")
    val before = asker.requests
    repeat(50) {
        now += 300
        asker.ask()
        now += 20
        asker.report()
    }
    check(asker.requests == before + 50 && asker.answers == 52, "Typing goes on as normal: ${asker.requests - before} of 50")

    // A late report that does come in time is used up, not taken as the next answer.
    check(asker.ask(), "A request goes to the app")
    now += 500
    asker.tick()
    now += 200
    asker.report()
    check(!asker.stale.waiting, "The late report is used up")
    check(asker.answers == 52, "The late report answers nothing")
    check(asker.ask(), "The next request goes to the app at once")
    now += 20
    asker.report()
    check(asker.answers == 53, "and is answered by its own report")

    // A new text box ends the wait at once.
    now += 1000
    check(asker.ask(), "A request goes to the app")
    asker.fieldStarted()
    check(!asker.stale.waiting, "A new text box doesn't wait for the old one's report")
    check(asker.ask(), "and its first request goes to the app at once")
    now += 500
    asker.tick()
    asker.fieldStarted()
    check(asker.ask(), "A give-up in the box before doesn't hold up the next box")

    // StaleReport on its own.
    val alone = StaleReport { now }
    check(!alone.waiting && !alone.takeReport(), "Nothing waits at the start")
    alone.expect()
    now += StaleReport.LIMIT_MILLIS - 1
    check(alone.waiting, "It waits up to its limit")
    now += 1
    check(!alone.waiting && !alone.takeReport(), "and no longer")
}

/** One key in a busy app: ten questions at 25 ms each took 250 ms a key, and fast typing piled up behind them. */
private fun readBudget() {
    val budget = ReadBudget(80)
    fun key(answers: Long, questions: Int): Int {
        var asked = 0
        budget.keyStarted()
        repeat(questions) {
            if (!budget.spent) {
                budget.asked(answers)
                asked++
            }
        }
        budget.keyEnded()
        return asked
    }
    check(key(3, 10) == 10, "In an app that answers quickly, every question is asked")
    check(key(25, 10) == 4, "In a busy app, a key stops asking once its answers took 80 ms")
    check(key(25, 10) == 4, "and the next key has a budget of its own")
    check(budget.reads == 18 && budget.readMillis == 30L + 100 + 100, "Every question asked is counted: ${budget.reads}")
    // Outside a key (a swipe, a selection report), questions aren't held to a key's budget.
    repeat(10) { check(!budget.spent, "No key, no budget"); budget.asked(25) }
    // A key handled inside another's keeps the outer key's budget.
    budget.keyStarted()
    budget.asked(50)
    budget.keyStarted()
    budget.asked(40)
    budget.keyEnded()
    check(budget.spent, "A key inside another shares its budget")
    budget.keyEnded()
    check(!budget.spent, "After the key, nothing is held back")
    budget.keyEnded()
    check(!budget.spent && key(3, 2) == 2, "An extra end does no harm")
}
