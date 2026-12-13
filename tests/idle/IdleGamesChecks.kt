package com.titankeys.keyboard

import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

fun main() {
    // The game's width on the Titan 2 Elite: its 1076 px, less a corner's inset and 2 dp at each side, as Strip.startIdle gives it.
    val width = 870f
    // The word size at each Bar text size, in the bar's units: 20 dp at 1.5625 px a dp, times Smaller's 1, Normal's 1.2, Bigger's 1.4.
    val sizes = listOf(31.25f, 37.5f, 43.75f)
    var size = 37.5f
    // Where a letter's middle is on the bar, as Strip.startIdle measures it: the middle of Inter's ascent and descent, with the small
    // letters' middle on the line, unless the descenders would reach the floor (StripFit.baseline).
    fun baseline(size: Float) = min(Idle.LINE + size * 1118 / 2048 / 2, Idle.FLOOR - size * 494 / 2048)
    fun middle(size: Float, letters: Float = size) = baseline(size) - letters * (1984 - 494) / 2048 / 2
    // Words in their thirds, as the bar lays them out, at the bar's own letter size, on its line; a long word shrinks to fit its third,
    // on the same baseline, as StripFit shrinks it.
    fun bar(vararg words: String): List<Glyph> = words.flatMapIndexed { w, word ->
        val letters = size * min(1f, (width / 3 - 8) / (word.length * size * .55f))
        val advance = letters * .55f
        val start = width / 3 * w + width / 6 - word.length * advance / 2
        word.mapIndexed { i, c -> Glyph(c, w, start + i * advance + advance / 2, middle(size, letters), advance, letters) }
    }
    fun fits(kind: IdlePlayer.Kind, vararg words: String) = IdlePlayer.fits(kind, bar(*words))
    // The automatic capital's arrow, at the left of the bar, first in the left word, on the line with the chips.
    fun withArrow(glyphs: List<Glyph>) = listOf(Glyph(Idle.ARROW, 0, 18f, middle(size), size * .5f, size, arrow = true)) + glyphs
    val bars = listOf(listOf("going", "the", "and"), listOf("good", "one", "gonna"), listOf("recommendations", "red", "recommended"))
    for (words in bars) for (kind in IdlePlayer.Kind.entries) check(fits(kind, *words.toTypedArray()), "$words fit $kind")

    // The letter rules: a game the letters do not fit is skipped.
    check(!fits(IdlePlayer.Kind.Bowling, "hi", "my", "sky"), "Bowling needs a round letter for the ball")
    check(!fits(IdlePlayer.Kind.Bowling, "ok"), "Bowling needs at least three pins besides the ball")
    check(fits(IdlePlayer.Kind.Bowling, "dish"), "One round letter and three others are enough for Bowling")
    check(IdlePlayer.ballOf(bar("hi", "my", "big"))?.char == 'g', "The ball is a round letter, the roundest first")
    check(!fits(IdlePlayer.Kind.Race, "good", "is") && !fits(IdlePlayer.Kind.JumpRope, "good", "is"), "Race and Jump rope need three words")
    check(!fits(IdlePlayer.Kind.Pong, "good", "is"), "Pong needs two side words and a ball")
    check(!fits(IdlePlayer.Kind.Juggle, "a", "them", "b") && !fits(IdlePlayer.Kind.Juggle, "a", "is", "b"), "Juggling needs a middle word of exactly three")
    check(fits(IdlePlayer.Kind.Drift, "x") && fits(IdlePlayer.Kind.Firework, "x"), "Drift and Firework play with any letters")
    repeat(500) { seed ->
        val kind = IdlePlayer.choose(bar("hi", "is", "sky"), Random(seed))
        check(kind != null && kind != IdlePlayer.Kind.Bowling && kind != IdlePlayer.Kind.Juggle, "Seed $seed: only a game that fits is picked, not $kind")
    }
    check(IdlePlayer.choose(emptyList(), Random(1)) == null, "With no letters nothing plays")

    // The chance (owner, 2026-12-08: "I want it to be rare like once per day at most or even rarer"): 1 in 50 rolls.
    val random = Random(11)
    val plays = (1..50_000).count { IdlePlayer.shouldPlay(random) }
    check(plays in 880..1_120, "About one idle time in 50 starts a game, not $plays in 50000")
    check(IdlePlayer.PLAY_CHANCE == 1f / 50, "1 in 50")

    // The rarity: common, uncommon and rare, as the weights in one table say. Out of season no seasonal game plays.
    val everyday = IdlePlayer.Kind.entries.filter { it.season == null }
    val counts = IdlePlayer.Kind.entries.associateWith { 0 }.toMutableMap()
    val picker = Random(3)
    val all = bar("going", "the", "and")
    repeat(60_000) { val kind = IdlePlayer.choose(all, picker)!!; counts[kind] = counts[kind]!! + 1 }
    check(IdlePlayer.Kind.entries.filter { it.season != null }.all { counts[it] == 0 }, "Out of season, no seasonal game plays: $counts")
    val total = everyday.sumOf { it.weight }
    for (kind in everyday) {
        val expected = 60_000f * kind.weight / total
        check(abs(counts[kind]!! - expected) < expected * .12f, "$kind is picked about as often as its weight says: ${counts[kind]} for $expected")
    }
    val common = everyday.filter { !it.loops }
    val rare = everyday.filter { it.loops }
    check(common.toSet() == setOf(IdlePlayer.Kind.Bowling, IdlePlayer.Kind.Race, IdlePlayer.Kind.Firework), "Bowling, Race and Firework play once")
    check(common.minOf { counts[it]!! } > rare.maxOf { counts[it]!! },
        "Bowling, Race and Firework are common, the loops Drift, Pong, Jump rope and Juggling rare: $counts")
    check(IdlePlayer.LOOP_MILLIS == 30_000f, "A loop plays 30 seconds at most")

    // The idle periods (owner, 2026-11-13: "it triggers only on the 3 min mark of idle. Not resetting. The chance of triggering is
    // 1/4... no two same animations in a row. Also no two triggers in a row"; 2026-12-08, #215: 30 seconds and 1 in 10, as his
    // screen goes off after two minutes).
    val clock = IdleClock()
    check(IdleClock.MILLIS == 30_000L, "The roll is at exactly 30 seconds")
    check(!clock.roll(1_000_000), "No roll before any input")
    clock.input(10_000)
    check(!clock.roll(10_000 + IdleClock.MILLIS - 1), "Not a moment before 0:30")
    check(clock.roll(10_000 + IdleClock.MILLIS), "One roll at 0:30")
    var later = 0
    for (t in 10_000 + IdleClock.MILLIS + 1..10_000 + 4 * 3_600_000L step 1_000) if (clock.roll(t)) later++
    check(later == 0, "However long the idle lasts, nothing more rolls in that period, not $later times")
    // Input resets the clock: a key at 0:29 starts a new period, which rolls 0:30 after it, not at the old mark.
    clock.input(500_000)
    clock.input(500_000 + IdleClock.MILLIS - 1_000)
    check(!clock.roll(500_000 + IdleClock.MILLIS), "Input before 0:30 moves the roll")
    check(clock.roll(500_000 + 2 * IdleClock.MILLIS - 1_000), "to 0:30 after the last input")
    clock.input(2_000_000)
    check(clock.roll(2_000_000 + IdleClock.MILLIS), "A new period after a roll rolls again")
    clock.input(3_000_000)
    clock.stop()
    check(!clock.roll(3_000_000 + IdleClock.MILLIS), "Hidden or with the screen off, no period runs")
    val ime = java.io.File("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt").readText()
    check(ime.contains("main.postDelayed(idleBar, IDLE_BAR_MILLIS)") && ime.contains("IDLE_BAR_MILLIS = IdleClock.MILLIS"),
        "The keyboard posts its roll for exactly 0:30, with no random extra")
    check(!ime.contains("idleEnded"), "A game that ends by itself starts no new wait")

    // The periods in a row, out of season and never watched: one in 50 play, never two running, never the same game twice running.
    val day = java.time.LocalDate.of(2027, 3, 1)
    val schedule = IdleSchedule()
    val rolls = Random(5)
    val played = ArrayList<IdlePlayer.Kind?>()
    repeat(200_000) { n ->
        val kind = if (schedule.trigger(rolls, day.plusDays(n % 28L))) IdlePlayer.choose(all, rolls) { schedule.allows(it) } else null
        kind?.let { schedule.played(it) }
        played += kind
    }
    for (i in 1 until played.size) check(played[i] == null || played[i - 1] == null, "Period $i: no game in the period after a game")
    val kinds = played.filterNotNull()
    for (i in 1 until kinds.size) check(kinds[i] != kinds[i - 1], "Game $i: never the same game twice running, not ${kinds[i]} again")
    // A fiftieth of the periods that may play: p / (1 + p) = 1.96%.
    check(kinds.size in 3_600..4_250, "About one period in 51 plays: ${kinds.size} games in 200000")
    check(everyday.all { kind -> kinds.any { it == kind } }, "Every everyday game still turns up")

    // Seen (owner, 2026-12-08: "like if he interrupts or touches his phone"): a game you came back to, during it or within 10 s
    // after it ended, with the screen on. Then nothing more plays that day; the next day may.
    val sure = object : Random() { override fun nextBits(bitCount: Int) = 0 }
    val memory = IdleSchedule.Memory()
    val daily = IdleSchedule(memory)
    check(daily.trigger(sure, day), "A winning roll plays")
    daily.played(IdlePlayer.Kind.Race, 0)
    daily.activity(5_000)
    check(memory.seenDay == day.toEpochDay(), "Coming back while it played: seen")
    check(!daily.trigger(sure, day) && !daily.trigger(sure, day) && !daily.trigger(sure, day), "Seen once, nothing more plays that day")
    check(daily.trigger(sure, day.plusDays(1)), "The next day it may again")
    // Unseen: ran out with no touch for 10 s, or the screen went off. It doesn't use up the day.
    val unwatched = IdleSchedule(IdleSchedule.Memory())
    check(unwatched.trigger(sure, day)); unwatched.played(IdlePlayer.Kind.Race, 70_000)
    unwatched.ended(100_000); unwatched.activity(100_000 + IdleSchedule.SEEN_AFTER_MILLIS + 1)
    unwatched.trigger(sure, day)
    check(unwatched.trigger(sure, day), "A game that ran out unwatched doesn't use up the day")
    unwatched.played(IdlePlayer.Kind.Bowling, 170_000)
    unwatched.ended(200_000); unwatched.activity(200_000 + IdleSchedule.SEEN_AFTER_MILLIS)
    unwatched.trigger(sure, day)
    check(!unwatched.trigger(sure, day), "Coming back within 10 s after it ended: seen")
    val dark = IdleSchedule(IdleSchedule.Memory())
    check(dark.trigger(sure, day)); dark.played(IdlePlayer.Kind.Race, 0); dark.screenOff(); dark.activity(5_000)
    dark.trigger(sure, day)
    check(dark.trigger(sure, day), "A game with the screen going off wasn't seen, even if a key comes after")
    // Cut as it starts, by a key or by turning Android's animations off, it showed nothing yet: not seen either.
    val cut = IdleSchedule(IdleSchedule.Memory())
    check(cut.trigger(sure, day)); cut.played(IdlePlayer.Kind.Race, 10_000); cut.activity(10_000 + IdleSchedule.SEEN_PLAYED_MILLIS - 1)
    cut.trigger(sure, day)
    check(cut.trigger(sure, day), "A game cut as it starts wasn't seen")
    cut.played(IdlePlayer.Kind.Bowling, 50_000); cut.ended(50_010); cut.activity(55_000)
    cut.trigger(sure, day)
    check(cut.trigger(sure, day), "A game that ended as it started wasn't seen")
    // The keyboard tells the schedule: a key or touch, the screen off, a game over by itself, the window hidden with the screen on.
    val imeText = java.io.File("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt").readText()
    for (line in listOf("idleSchedule.activity(SystemClock.uptimeMillis())", "idleSchedule.screenOff()",
        "words.onIdleEnded = { idleSchedule.ended(SystemClock.uptimeMillis()) }", "if (idleSchedule.trigger(random, today))"))
        check(line in imeText, "The keyboard counts what was seen: $line")
    check(imeText.substringAfter("    private fun wakeIdleBar(cut: Boolean = true) {").substringBefore("    }").contains("idleSchedule.activity("),
        "Every input that wakes the bar counts as coming back")

    // The seasons (owner, 2026-12-08, #216), by the phone's date: Christmas 1 to 26 December, New Year 31 December to 6 January.
    check(Season.on(11, 30) == null && Season.on(12, 1) == Season.Christmas && Season.on(12, 26) == Season.Christmas, "Christmas starts 1 December")
    check((27..30).all { Season.on(12, it) == null }, "Nothing between Boxing Day and New Year's Eve")
    check(Season.on(12, 31) == Season.NewYear && (1..6).all { Season.on(1, it) == Season.NewYear } && Season.on(1, 7) == null,
        "New Year runs from 31 December to 6 January, over the new year")
    check((1..12).sumOf { m -> (1..31).count { d -> Season.on(m, d) != null } } == 26 + 7, "No season outside those dates")
    val christmasKinds = IdlePlayer.Kind.entries.filter { it.season == Season.Christmas }
    check(christmasKinds.toSet() == setOf(IdlePlayer.Kind.Tree, IdlePlayer.Kind.Lights) && christmasKinds.all { it.loops },
        "Christmas has the tree and the fairy lights, which loop")
    check(Season.NewYear.key(IdlePlayer.Kind.Tree, java.time.LocalDate.of(2027, 1, 3)) == "Tree-2026" &&
        Season.Christmas.key(IdlePlayer.Kind.Tree, java.time.LocalDate.of(2026, 12, 3)) == "Tree-2026", "A season is kept by the year it started")
    // In season the seasonal games come first (owner: "seasonal is prioritized over the normal games"), never twice running.
    repeat(2_000) { seed ->
        check(IdlePlayer.choose(all, Random(seed), Season.Christmas) in christmasKinds, "Seed $seed: in season a seasonal game plays")
        check(IdlePlayer.choose(all, Random(seed), Season.NewYear) !in christmasKinds, "Seed $seed: no Christmas game at New Year")
        check(IdlePlayer.choose(all, Random(seed), Season.Christmas) { it != IdlePlayer.Kind.Tree } == IdlePlayer.Kind.Lights,
            "Seed $seed: with the tree out, the lights")
        check(IdlePlayer.choose(all, Random(seed), Season.Christmas, { it == IdlePlayer.Kind.Lights }) == IdlePlayer.Kind.Lights,
            "Seed $seed: the one not seen yet goes first")
    }
    check(!fits(IdlePlayer.Kind.Tree, "hi", "ok", "a") && fits(IdlePlayer.Kind.Tree, "hi", "ok", "as"), "The tree needs six letters")
    check(!fits(IdlePlayer.Kind.Lights, "hi", "a") && fits(IdlePlayer.Kind.Lights, "hi", "ok"), "The lights need four letters")
    // A December: an unseen Christmas game plays at every idle, until each is seen once; then the rare rate. Seen at most
    // once a day. Every play here is watched.
    val december = IdleSchedule(IdleSchedule.Memory())
    val decemberRolls = Random(21)
    val firstSeen = HashMap<IdlePlayer.Kind, Int>()
    val perDay = IntArray(26)
    val decemberGames = ArrayList<IdlePlayer.Kind>()
    for (d in 1..26) repeat(40) { n ->
        val date = java.time.LocalDate.of(2026, 12, d)
        val now = (d * 100L + n) * 60_000
        if (!december.trigger(decemberRolls, date)) return@repeat
        val kind = IdlePlayer.choose(all, decemberRolls, Season.Christmas, { december.unseen(it) }) { december.allows(it) }!!
        december.played(kind, now); december.activity(now + 5_000)
        decemberGames += kind; perDay[d - 1]++
        firstSeen.putIfAbsent(kind, d)
    }
    check(perDay.all { it <= 1 }, "At most one seen game a day: ${perDay.toList()}")
    check(firstSeen[IdlePlayer.Kind.Tree] == 1 && firstSeen[IdlePlayer.Kind.Lights] == 2, "The tree on the first day, the lights the day after: $firstSeen")
    check(decemberGames.all { it in christmasKinds }, "In December every game is a Christmas one")
    for (i in 1 until decemberGames.size) check(decemberGames[i] != decemberGames[i - 1], "December game $i: never the same game twice running")
    check(decemberGames.size in 4..20, "After both are seen, the rare rate: ${decemberGames.size} games in December's 26 days")
    // New Year (owner, 2026-12-09): Confetti plays at every idle until it's seen once, then it's as rare as the rest, and the next
    // year it's new again. Picked isn't seen: it must have played with the screen on, and you come back.
    val never = object : Random() { override fun nextBits(bitCount: Int) = -1 ushr (32 - bitCount) }
    check(!IdlePlayer.shouldPlay(never), "A losing roll")
    val newYearMemory = IdleSchedule.Memory()
    var newYear = IdleSchedule(newYearMemory)
    fun idle(date: java.time.LocalDate, roll: Random, letters: List<Glyph> = all): IdlePlayer.Kind? =
        if (!newYear.trigger(roll, date)) null
        else IdlePlayer.choose(letters, roll, Season.on(date.monthValue, date.dayOfMonth), { newYear.unseen(it) }) { newYear.allows(it) }
    val eve = java.time.LocalDate.of(2026, 12, 31)
    check(idle(eve.minusDays(1), never) == null, "Nothing is sure to play the day before")
    val unseenWays = listOf<(Long) -> Unit>({ newYear.ended(it + 9_000); newYear.activity(it + 60_000) }, { newYear.screenOff(); newYear.activity(it + 5_000) },
        { newYear.activity(it + 200) }, { newYear.ended(it + 9_000); newYear.screenOff(); newYear.activity(it + 12_000) })
    for (unseen in unseenWays) for (n in 1..3) {
        check(idle(eve, never) == IdlePlayer.Kind.Confetti, "Until it's seen, Confetti plays at every idle")
        newYear.played(IdlePlayer.Kind.Confetti, n * 100_000L)
        unseen(n * 100_000L)
        check(newYearMemory.seenSeasonal.isEmpty(), "Run out, cut as it starts or with the screen off: not seen")
    }
    // Still unseen after midnight and after a restart; then you touch the phone while it plays.
    newYear = IdleSchedule(newYearMemory)
    check(idle(eve.plusDays(1), never) == IdlePlayer.Kind.Confetti, "New Year's Day, after a restart: still")
    newYear.played(IdlePlayer.Kind.Confetti, 900_000); newYear.activity(904_000)
    check(newYearMemory.seenSeasonal == setOf("Confetti-2026"), "Seen: ${newYearMemory.seenSeasonal}")
    check(idle(eve.plusDays(1), sure) == null, "Seen, nothing more plays that day")
    newYear = IdleSchedule(newYearMemory)
    for (d in 2L..6L) check(idle(eve.plusDays(d), never) == null, "Seen, it's no longer sure to play")
    check(idle(eve.plusDays(3), sure) == IdlePlayer.Kind.Confetti, "Seen, a winning roll still plays it")
    check(idle(eve.plusDays(7), sure).let { it != null && it.season == null }, "7 January: no Confetti")
    check(idle(java.time.LocalDate.of(2027, 12, 31), never) == IdlePlayer.Kind.Confetti, "The next New Year it's new again")
    // While a seasonal game waits but the bar's letters don't fit it, the other games stay as rare as ever.
    newYear = IdleSchedule(IdleSchedule.Memory())
    val third = java.time.LocalDate.of(2026, 12, 3)
    check(idle(third, never, bar("I", "a")) == null && idle(third, sure, bar("I", "a")) != null, "Two letters: no Christmas game, and the others by the usual roll")
    // It needs only a letter, plays once, and shows the greeting in full, in order, over fireworks dimmer than it.
    for (s in sizes) for (seed in 1..10) for (words in listOf(listOf("I"), listOf("hi", "a"), listOf("going", "the", "jumpy"), listOf("wonderful", "something", "different"))) {
        size = s
        val what = "Confetti, seed $seed, $words at $s"
        val letters = bar(*words.toTypedArray())
        val player = IdlePlayer(letters, width, Random(seed), IdlePlayer.Kind.Confetti)
        val game = player.game as Confetti
        var still = 0f
        var lit = 0
        var time = 0f
        while (player.update(16f)) {
            time += 16f
            check(time <= Confetti.END, "$what: ends")
            if (game.bursts.any { b -> game.shine(b) > .05f }) lit++
            check(game.bursts.all { b -> game.shine(b) <= Confetti.SHINE }, "$what: the fireworks are dimmer than the letters")
            for (g in game.greeting) if (g.alpha > .16f) check(g.y + g.below() <= Idle.FLOOR + .01f && g.y - g.above() >= Idle.TOP - .01f,
                "$what: the greeting's ${g.char} stays inside the bar")
            if (game.greeting.all { it.alpha == 1f && it.x == it.homeX && it.y == it.homeY && it.rot == 0f && it.scale == 1f }) {
                still += 16f
                check(time > Confetti.BACK || letters.all { it.alpha == 0f }, "$what: only the greeting shows while it holds")
            }
        }
        check(game.greeting.joinToString("") { it.char.toString() } == "happynewyear" && game.greeting.zipWithNext().all { (l, r) -> l.homeX < r.homeX },
            "$what: happy new year, in order")
        check(still >= Confetti.HOLD - 50, "$what: it holds, not for $still ms")
        check(lit * 16 > time * .8f, "$what: fireworks nearly all the while")
    }
    size = 37.5f
    // The period after a game is held back whatever the roll: it never even rolls.
    val held = IdleSchedule(IdleSchedule.Memory())
    held.played(IdlePlayer.Kind.Race)
    check(!held.trigger(sure, day), "The period after a game doesn't play, even on a winning roll")
    check(held.trigger(sure, day), "and the one after that may")
    check(!held.allows(IdlePlayer.Kind.Race) && held.allows(IdlePlayer.Kind.Firework), "The last game can't play next, any other can")
    check(IdlePlayer.choose(bar("x"), Random(1)) { held.allows(it) } != null, "With Race out, a bar that fits others plays one")

    val ways = HashSet<String>()
    fun home(glyphs: List<Glyph>, what: String) {
        for (g in glyphs) check(g.x == g.homeX && g.y == g.homeY && g.scale == 1f && g.alpha == 1f && g.rot == 0f && !g.accent && g.tint == 0,
            "$what: ${g.char} is back in its word exactly")
    }

    for (s in sizes) for (seed in 1..12) for (words in bars) for (kind in IdlePlayer.Kind.entries) {
        size = s
        val glyphs = bar(*words.toTypedArray())
        val player = IdlePlayer(glyphs, width, Random(seed), kind)
        val what = "Seed $seed, $kind with $words at $s"
        check(!player.returning, "$what: starts as a game, not a way home")

        // Nothing pops in: after the first frame every letter is still close to its place in the words.
        player.update(16f)
        for (g in glyphs) check(abs(g.x - g.homeX) < 12 && abs(g.y - g.homeY) < 12, "$what: moves ${g.char} out of its word gently")

        if (!kind.loops) {
            // Bowling, Race and Firework play once and give the bar back by themselves.
            var time = 16f
            while (player.update(33f)) {
                time += 33
                check(time < 30_000, "$what: plays once and ends")
                for (g in glyphs) check(g.x in -10f..width + 10 && g.y in -10f..Idle.H + 10, "$what: keeps ${g.char} inside the bar")
            }
            home(glyphs, what)
            check(!player.update(33f), "$what: does not start again")
            continue
        }

        // A loop plays until you come back, but never more than a minute.
        val sides = glyphs.filter { it.word != 1 }
        var time = 16f
        if (seed % 2 == 0) {
            while (time < IdlePlayer.LOOP_MILLIS - 100) {
                check(player.update(33f), "$what: loops until you come back")
                check(!player.returning, "$what: does not go home by itself before a minute")
                for (g in glyphs) check(g.x in -10f..width + 10 && g.y in -10f..Idle.H + 10, "$what: keeps ${g.char} inside the bar, not at ${g.x}, ${g.y}")
                if (kind == IdlePlayer.Kind.Juggle) for (g in sides) check(g.x == g.homeX && g.y == g.homeY && g.alpha == 1f, "$what: the side words stay put")
                time += 33
            }
            val juggling = player.game is Juggle
            val tree = player.game is OwnWayHome
            while (!player.returning) { check(player.update(33f), "$what: goes home by its normal way"); time += 33 }
            check(time < IdlePlayer.LOOP_MILLIS + 200, "$what: after a minute it goes home by itself")
            check(if (juggling) player.game is Drop else if (tree) player.game is OwnWayHome else player.game is Exit,
                "$what: by its normal exit, not ${player.game::class.simpleName}")
            while (player.update(33f)) { time += 33; check(time < IdlePlayer.LOOP_MILLIS + 12_000, "$what: the way home ends") }
            home(glyphs, what)
            continue
        }

        // You come back: the letters go home, and the bar is exactly as it was.
        repeat(100) { player.update(33f) }
        val juggling = player.game is Juggle
        val withFigure = player.game.figure != null
        player.comeBack()
        check(player.returning, "$what: coming back starts the way home")
        val way = player.game
        ways += way::class.simpleName!!
        if (juggling) check(way is Drop, "$what: the juggler drops the letters")
        else if (kind.season != null) check(way is OwnWayHome, "$what: a seasonal game's letters go home by its own way")
        else if (withFigure) check(way is Exit, "$what: a game with the figure goes home quickly, and the figure with it")
        player.comeBack()
        check(player.game === way, "$what: coming back again changes nothing")
        var back = 0f
        while (player.update(33f)) { back += 33; check(back < 12_000, "$what: the way home ends") }
        home(glyphs, what)
    }
    check("Shell" in ways && "Firework" in ways && "Exit" in ways && "Drop" in ways, "Every way home turns up, not only $ways")
    size = 37.5f

    // The arrow plays along while it shows, and always comes home to its own place, never left behind or out of the bar.
    val arrowBars = bars.map { withArrow(bar(*it.toTypedArray())) } + listOf(withArrow(bar("good", "", "gonna")))
    val moved = HashSet<IdlePlayer.Kind>()
    for (seed in 1..20) for (glyphs in arrowBars) for (kind in IdlePlayer.Kind.entries) {
        if (!IdlePlayer.fits(kind, glyphs)) continue
        val arrow = glyphs.first()
        val player = IdlePlayer(glyphs, width, Random(seed), kind)
        val what = "Seed $seed, $kind with the arrow"
        var time = 0f
        var away = 0f
        var back = false
        while (player.update(33f)) {
            time += 33
            check(time < IdlePlayer.LOOP_MILLIS + 30_000, "$what: ends")
            check(arrow.x in -10f..width + 10 && arrow.y in -10f..Idle.H + 10, "$what: keeps the arrow inside the bar, not at ${arrow.x}, ${arrow.y}")
            away = maxOf(away, abs(arrow.x - arrow.homeX) + abs(arrow.y - arrow.homeY))
            if (kind == IdlePlayer.Kind.Juggle && !player.returning) check(arrow.x == arrow.homeX && arrow.y == arrow.homeY, "$what: the arrow stays put")
            if (!back && seed % 2 == 1 && time > 4_000) { player.comeBack(); back = true }
        }
        check(arrow.x == arrow.homeX && arrow.y == arrow.homeY && arrow.scale == 1f && arrow.alpha == 1f && arrow.rot == 0f && !arrow.accent,
            "$what: the arrow is back in its place exactly")
        if (away > 20) moved += kind
    }
    for (kind in listOf(IdlePlayer.Kind.Drift, IdlePlayer.Kind.Pong, IdlePlayer.Kind.Bowling, IdlePlayer.Kind.Race, IdlePlayer.Kind.Firework))
        check(kind in moved, "$kind plays with the arrow, not only $moved")
    check(fits(IdlePlayer.Kind.Pong, "good", "", "gonna").not() && IdlePlayer.fits(IdlePlayer.Kind.Pong, withArrow(bar("good", "", "gonna"))),
        "With no middle letter, the arrow is Pong's ball")

    // The bar's line (owner, 2026-11-13: "make sure that its perfect with the new updated visual border rule"). The words sit on the
    // line, the middle of the bar and the 22 dp black border under the screen, so every game starts there and ends there. Every
    // letter's ink, the figure, the rope, the sparks and the finish line keep inside the bar: under its top, and over its floor, 2.56
    // dp over the screen's edge. This is by each letter's box; tests/idle-render checks the letters' real outlines and the screen's
    // corners too, every frame at 60 fps.
    val stripFit = java.io.File("android/kotlin/com/titankeys/keyboard/StripFit.kt").readText()
    for (line in listOf("const val BAR_DP = 56f", "const val BORDER_DP = 22f", "const val LINE_DP = (BAR_DP + BORDER_DP) / 2", "const val EDGE_DP = 2.56f"))
        check(line in stripFit, "Idle.LINE and Idle.FLOOR are StripFit's: $line")
    check(abs(Idle.LINE - 88f * 39 / 56) < .001f && abs(Idle.FLOOR - 88f * (56 - 2.56f) / 56) < .001f,
        "The line is 39 of the bar's 56 dp, and the floor 2.56 dp over its edge")
    fun inside(player: IdlePlayer, what: String) {
        for (g in player.glyphs) if (g.alpha > .16f) {
            check(g.y + g.below() <= Idle.FLOOR + .01f, "$what: ${g.char}'s ink reaches under the floor, to ${g.y + g.below()}")
            check(g.y - g.above() >= Idle.TOP - .01f, "$what: ${g.char}'s ink reaches over the bar's top, to ${g.y - g.above()}")
        }
        player.game.figure?.takeIf { it.alpha > .16f }?.let { f ->
            check(f.feet + abs(sin(f.lean)) * 10 + Figure.LINE / 2 <= Idle.FLOOR + .01f, "$what: the figure's feet reach under the floor")
            check(f.feet - Figure.NECK - 2 * Figure.HEAD - Figure.LINE / 2 >= Idle.TOP - .01f, "$what: the figure's head reaches over the bar's top")
        }
        (player.game as? JumpRope)?.let { r ->
            if (r.ropeAmount > 0) check(r.ropeMid in Idle.TOP + 1.5f..Idle.FLOOR - 1.5f, "$what: the rope swings inside the bar, not at ${r.ropeMid}")
        }
        (player.game as? Race)?.let { r -> check(r.lineTop - 1.5f >= Idle.TOP && r.lineBottom + 1.5f <= Idle.FLOOR, "$what: the finish line stays inside") }
        (player.game as? Firework)?.let { f -> for (spark in f.sparks) check(spark.y + 2 <= Idle.FLOOR, "$what: a spark goes out at the floor") }
        (player.game as? Lights)?.let { lights ->
            if (lights.wireAlpha > 0) for (x in listOf(lights.wireLeft, (lights.wireLeft + lights.wireRight) / 2, lights.wireRight))
                check(lights.wireY(x) - Lights.LINE / 2 >= Idle.TOP && lights.wireY(x) + Lights.LINE / 2 <= Idle.FLOOR, "$what: the wire hangs inside the bar")
            check(lights.wireLeft >= 0 && lights.wireRight <= width, "$what: the wire's ends are inside the bar")
        }
        (player.game as? Tree)?.let { tree ->
            for (f in tree.flakes) if (f.alpha * tree.snow > .01f)
                check(f.y + f.r <= Idle.FLOOR + .01f && f.y - f.r >= Idle.TOP - .01f, "$what: a snowflake falls inside the bar, not at ${f.y}")
            if (tree.trunk > 0) check(tree.trunkTop < Idle.FLOOR, "$what: the trunk stands on the floor")
            if (tree.rays > 0) {
                val ray = FloatArray(4)
                for (k in 0 until Tree.RAYS) {
                    tree.ray(k, ray)
                    for (y in listOf(ray[1], ray[3])) check(y - Tree.RAY_LINE / 2 >= Idle.TOP - .01f && y + Tree.RAY_LINE / 2 <= Idle.FLOOR,
                        "$what: the star's rays stay inside the bar, not at $y")
                }
            }
        }
    }
    val lineBars = listOf(listOf("going", "the", "jumpy"), listOf("Hello", "and", "World"), listOf("my", "pig", "jog"))
    for (s in sizes) for (seed in 1..6) for (words in lineBars) for (kind in IdlePlayer.Kind.entries) for (way in listOf(null) + IdlePlayer.Way.entries) {
        size = s
        val glyphs = bar(*words.toTypedArray())
        if (!IdlePlayer.fits(kind, glyphs) || way == IdlePlayer.Way.Drop && kind != IdlePlayer.Kind.Juggle) continue
        val what = "$kind at $s, seed $seed, $words, ${way ?: "alone"}"
        for (g in glyphs) check(g.y == middle(s, g.size) && g.y == g.homeY, "$what: ${g.char} starts on the line")
        val player = IdlePlayer(glyphs, width, Random(seed), kind)
        var time = 0f
        while (player.update(16f)) {
            time += 16
            inside(player, "$what, at $time ms")
            if (way != null && time == 4000f) player.comeBack(way)
            check(time < IdlePlayer.LOOP_MILLIS + 15_000, "$what: ends")
        }
        home(glyphs, what)
        for (g in glyphs) check(g.y == middle(s, g.size), "$what: ${g.char} ends on the line")
    }
    // The floor (owner, 2026-11-13, of the phone preview: "let's do 3"): a line at Idle.FLOOR, shown only while a game that uses the
    // floor plays (the figure's, Race, the Firework, Juggling's Drop), fading in and out with it, and never at rest. It spans 80% of
    // the room between the corners ("I like 80%… have the animations all be animated for that"): whatever touches the floor while
    // it shows touches it over the line. On the Titan 2 Elite that's 85 to 785 of the game's 870.
    val floorKinds = setOf(IdlePlayer.Kind.Bowling, IdlePlayer.Kind.Juggle, IdlePlayer.Kind.Race, IdlePlayer.Kind.Firework, IdlePlayer.Kind.Tree)
    val span = 85f..785f
    fun overLine(player: IdlePlayer, what: String) {
        if (player.floor <= 0f) return
        for (g in player.glyphs) if (g.alpha > .16f && !(g.x == g.homeX && g.y == g.homeY) && g.onFloor())
            check(g.x - g.side() >= span.start - .5f && g.x + g.side() <= span.endInclusive + .5f, "$what: ${g.char} touches the floor past the line, at ${g.x}")
        player.game.figure?.takeIf { it.alpha > .16f && it.feet + Figure.LINE / 2 >= Idle.FLOOR - .5f }?.let { f ->
            check(f.x - f.stride >= span.start - .5f && f.x + f.stride <= span.endInclusive + .5f, "$what: the figure stands past the line, at ${f.x}")
        }
        (player.game as? Tree)?.let { tree ->
            for (f in tree.flakes) if (f.alpha * tree.snow > .01f)
                check(f.x - f.r >= span.start && f.x + f.r <= span.endInclusive, "$what: snow falls and melts over the line, not at ${f.x}")
            check(tree.trunkX - Tree.TRUNK_HALF >= span.start && tree.trunkX + Tree.TRUNK_HALF <= span.endInclusive, "$what: the trunk stands on the line")
        }
    }
    for (s in sizes) for (seed in 1..4) for (kind in IdlePlayer.Kind.entries) for (way in listOf(null) + IdlePlayer.Way.entries) {
        size = s
        val glyphs = bar("going", "the", "jumpy")
        if (way == IdlePlayer.Way.Drop && kind != IdlePlayer.Kind.Juggle) continue
        val what = "$kind at $s, seed $seed, ${way ?: "alone"}"
        val player = IdlePlayer(glyphs, width, Random(seed), kind, span)
        check(player.floor == 0f, "$what: no floor at rest")
        val floors = ArrayList<Float>()
        var time = 0f
        while (player.update(16f)) {
            time += 16
            floors += player.floor
            overLine(player, "$what, at $time ms")
            if (way != null && time == 4000f) player.comeBack(way)
        }
        floors += player.floor
        val uses = kind in floorKinds || way == IdlePlayer.Way.Drop || way == IdlePlayer.Way.Firework
        check(floors.last() == 0f, "$what: no floor once the letters are home")
        if (uses) check(floors.max() == 1f, "$what: the floor shows while it's used")
        else check(floors.all { it == 0f }, "$what: no floor in a game that doesn't use it")
        for (f in 1 until floors.size) check(abs(floors[f] - floors[f - 1]) <= .3f, "$what: the floor fades, it doesn't pop")
    }
    // Strip draws it under the game, its bottom at the game's floor, 80% of the room between the corners, which it keeps clear of by
    // the edge's distance, centred; 1 dp high, solid to its hard ends; in the text's cream at 55% on the dark bar and the ink at 55%
    // on the light one, never orange. The games get the same span.
    val strip = java.io.File("android/kotlin/com/titankeys/keyboard/Strip.kt").readText()
    for (line in listOf("val floorBottom = Idle.FLOOR * idleScale", "val floorLeft = floorLeft()",
        "idleDrawing.floor(canvas, player.floor, floorLeft, width - floorLeft, floorBottom, floorThick, look)",
        "private val floorThick = FixedScale.fixedPx(context, 1f)",
        "private fun floorLeft() = Idle.floorLeft(width.toFloat(), corners.clearInset(height - Idle.FLOOR * idleScale, edge).toFloat())",
        "idle = IdlePlayer(glyphs, gameWidth, random, game, floorLeft..gameWidth - floorLeft)"))
        check(line in strip, "Strip draws the floor as decided: $line")
    check(strip.indexOf("idleDrawing.floor(") < strip.indexOf("idleDrawing.draw(canvas, player"), "The floor is drawn under the game")
    // Its width is one share of the room between the corners, centred: the owner's 80%.
    check(Idle.FLOOR_SHARE == .8f, "The floor spans 80% of the room between the corners")
    check(Idle.floorLeft(1076f, 100f) == 100f + 876f * (1 - Idle.FLOOR_SHARE) / 2, "and is centred")
    val look = java.io.File("android/kotlin/com/titankeys/keyboard/Look.kt").readText()
    // The keyboard is always dark (owner, 2026-11-14), so the floor is always the text's cream.
    check("val floorLine = (Accent.TEXT_CREAM and 0xFFFFFF) or (FLOOR_ALPHA shl 24)" in look &&
        "private const val FLOOR_ALPHA = 140" in look, "The floor is the text's cream at 55%")
    val drawing = java.io.File("android/kotlin/com/titankeys/keyboard/IdleDrawing.kt").readText()
    check("canvas.drawRect(left, bottom - thick, right, bottom, floorPaint)" in drawing, "The line's bottom is the floor, so things stand on it")
    // Bug hunt #19: a selected word, a clip offer or a notice that arrives mid-game ends it, as each keeps a game from starting.
    val stripSource = java.io.File("android/kotlin/com/titankeys/keyboard/Strip.kt").readText()
    val render = stripSource.substringAfter("    private fun render() {").substringBefore("        look = Look.of(context)")
    check("if (idle != null && (selected != null || clip != null || notice != null)) idle = null" in render,
        "#19: the bar ends a game when a selected word, a clip offer or a notice arrives")
    check("|| notice != null || clip != null || selected != null" in stripSource, "#19: and none of them lets a game start")

    // Bug hunt #33: a period that started with the Sym panel open never got its roll, as the roll was posted only if the bar could
    // play right then. It's always posted, and asks as it comes.
    val imeSource = java.io.File("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt").readText()
    val wait = imeSource.substringAfter("    private fun waitIdleBar() {").substringBefore("    }")
    check("main.postDelayed(idleBar, IDLE_BAR_MILLIS)" in wait && "idleBarAllowed()" !in wait, "#33: every period posts its roll")
    val roll = imeSource.substringAfter("    private val idleBar = Runnable {").substringBefore("    private val idleClock")
    check(roll.indexOf("if (!idleBarAllowed()) return@Runnable") in 0 until roll.indexOf("idleSchedule.trigger(random, today)"),
        "#33: the roll asks whether the bar may play before it counts")
    check("startIdleBar(random = random, schedule = idleSchedule, season = Season.on(today.monthValue, today.dayOfMonth))" in roll, "#216: the roll knows today's season")

    // Bug hunt #34: a restart of the same field restarted the period and cut a game. It's no input: it keeps both, unless no period
    // runs, as after the keyboard was hidden.
    val restartClock = IdleClock()
    check(!restartClock.running, "#34: no period runs before any input")
    restartClock.input(1_000)
    check(restartClock.running, "#34: input starts one")
    restartClock.roll(1_000 + IdleClock.MILLIS)
    check(restartClock.running, "#34: and it runs on after its roll")
    restartClock.stop()
    check(!restartClock.running, "#34: hiding the keyboard stops it")
    val startView = java.io.File("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt").readText()
        .substringAfter("override fun onStartInputView(info: EditorInfo, restarting: Boolean) {").substringBefore("offerClip()")
    check("if (!restarting || !idleClock.running) main.post { wakeIdleBar() }" in startView, "#34: a restart wakes the bar only when no period runs")

    // The jump rope's holders and jumper stay on the line: the holders step apart along it, and the jumper only jumps up from it.
    for (s in sizes) {
        size = s
        val glyphs = bar("going", "the", "jumpy")
        val player = IdlePlayer(glyphs, width, Random(4), IdlePlayer.Kind.JumpRope)
        repeat(90) { player.update(16f) }
        var lowest = Float.MIN_VALUE
        repeat(200) {
            player.update(16f)
            for (g in glyphs.filter { it.word == 1 }) check(g.y <= g.homeY + .001f, "At $s, the jumper never sinks under the line")
            lowest = maxOf(lowest, glyphs.first { it.word == 1 }.y)
            val holders = listOf(glyphs.first(), glyphs.last())
            for (h in holders) check(h.y <= h.homeY + .001f && h.y >= h.homeY - 4, "At $s, ${h.char} holds the rope on the line, not at ${h.y}")
        }
        check(abs(lowest - glyphs.first { it.word == 1 }.homeY) < .01f, "At $s, the jumper lands back on the line")
    }
    size = 37.5f

    // The shell game is a way home only with three words.
    repeat(200) { seed ->
        val glyphs = bar("good", "is")
        val player = IdlePlayer(glyphs, width, Random(seed), IdlePlayer.Kind.Drift)
        player.update(33f)
        player.comeBack()
        check(player.game !is Shell, "Seed $seed: no shell game with two words")
    }

    // The same seed plays the same game.
    val a = bar("hello", "help", "held")
    val b = bar("hello", "help", "held")
    val first = IdlePlayer(a, width, Random(7), IdlePlayer.Kind.Pong)
    val second = IdlePlayer(b, width, Random(7), IdlePlayer.Kind.Pong)
    repeat(200) { first.update(33f); second.update(33f) }
    check(a.zip(b).all { (x, y) -> x.x == y.x && x.y == y.y }, "The same seed plays the same game")
    println("Idle games checks passed")
}

private fun check(ok: Boolean, message: String) {
    if (!ok) throw AssertionError(message)
}
