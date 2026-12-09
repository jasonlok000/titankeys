package com.titankeys.keyboard

import android.view.KeyEvent

private const val KEY = KeyEvent.KEYCODE_A
private const val CTRL = KeyEvent.KEYCODE_CTRL_LEFT
/** One key width and one key row on the touchpad, which runs from 0 to 1 on each axis. */
private const val KEY_WIDTH = .1f
private const val ROW_HEIGHT = .25f

fun main() {
    flickUpPicksAWord()
    aRealFlickFromSpaceWinsOverAWordSwipe()
    aFlickUpGlowsAsItGoes()
    missedFlicksSayWhy()
    typingBlocksATouch()
    cancellingAFeedKeyKeepsTheNewerPress()
    panelTakesATouchDuringAKey()
    panelTakesATouchAfterAKey()
    panelSwipe()
    pagingAllowsHeldDeleteFlick()
    pagingRejectsHeldPageSwipe()
    panelShortSwipe()
    panelSlowPath()
    keyPressCancelsPanelSwipe()
    touchWhileCtrlIsHeldDoesNotType()
    restTypesNothing()
    restThatRollsTypesNothing()
    restThatMovesFarCounts()
    slowSwipeThatStartsAtOnceCounts()
    pauseInASwipeStaysASwipe()
    quickTapStillTaps()
    tapAtTheSameSpotAfterARestStillTaps()
    returningFingerIsARest()
    repeatedTouchesOfAReturningFingerStayARest()
    returningFingerAfterAKeyIsARest()
    aKeyDuringAStillRestRemembersIt()
    swipeStartsJustAfterARestLifts()
    swipeStartsJustAfterAnotherSwipe()
    oneSwitchIsNotABurst()
    aSwapDropsTheCutShortTap()
    aRepeatOneFrameLaterDoesNotTapAgain()
    twoFingersHeldDownTypeNothing()
    longContactsInARowAreNotTwoFingersHeldDown()
    panelHoverKeepsARestingFinger()
    swipesOffTypeNothing()
    otherLanguagesDeleteWithoutTypingSwipes()
    swipesOffKeepTapsAndThePanel()
    aBrushUnderASwipeNeverTicks()
    aSwipeStillTicks()
    aSlowSwipeTicksAtOnce()
    println("Contact checks passed")
}

private fun same(actual: Any?, expected: Any?, message: String) {
    if (actual != expected) throw AssertionError("$message\n  expected: $expected\n  actual:   $actual")
}

private fun at(x: Float, y: Float, time: Long) = Sample(x, y, time)

/** Lands at the first point, moves through the rest, lifts, and returns the settled result. */
private fun Contact.touch(vararg points: Sample): Contact.Outcome? {
    down(points.first())
    move(points.drop(1))
    val lifted = points.last().time
    val settlement = up(emptyList(), lifted) ?: return null
    return settle(settlement, settlement.deadline)
}

/** Lands at the first point, moves through the rest and lifts: the settlement, with its outcome and any missed gesture. */
private fun Contact.lift(points: List<Sample>): Contact.Settlement? {
    down(points.first())
    move(points.drop(1))
    return up(emptyList(), points.last().time)
}

private fun Contact.Settlement.outcome(contact: Contact) = contact.settle(this, deadline)

/**
 * A flick as the touchpad reports it: a point about every 8 ms, from [x0], [y0] to [x1], [y1] in [millis], slow to start and to
 * stop, with the small sideways wobble of a real thumb. The touchpad reads only the top half of Space, so a flick from Space
 * starts at about .84.
 */
private fun flick(x0: Float, y0: Float, x1: Float, y1: Float, millis: Long, start: Long): List<Sample> {
    val steps = (millis / 8).toInt()
    return (0..steps).map { i ->
        val t = i.toFloat() / steps
        val eased = t * t * (3 - 2 * t)
        val wobble = .004f * kotlin.math.sin(t * 7f)
        at(x0 + (x1 - x0) * eased + wobble, y0 + (y1 - y0) * eased, start + millis * i / steps)
    }
}

/**
 * #118, owner's phone check (2026-12-02): with swiping on, a flick up from Space was typed as a word. A real flick from Space toward
 * the bar goes up to the middle or the top row: about 2 to 3 keys of path, past the 2 keys a flick from the letters may have. It
 * went on as a word swipe through the letters it crossed. From the bottom row it now picks, with swiping on, as it does with
 * swiping off, and nothing else in the path decides "word" first.
 */
private fun aRealFlickFromSpaceWinsOverAWordSwipe() {
    val contact = Contact()
    contact.pickFlicks = true
    same(contact.swipes, Contact.Swipes.WordsAndDeletes, "Swipe typing and the delete flick are on")
    val toTop = flick(.52f, .84f, .5f, .1f, 140, 5_000)
    val top = contact.lift(toTop)!!
    val picked = top.outcome(contact) as? Contact.Outcome.Swipe
    same(picked?.picks, 1, "A flick from Space to the top row, swiping on, picks the middle word")
    same(picked?.deletesWord, false, "and deletes nothing")
    same(top.miss, null, "and is no miss")
    val toMiddle = contact.lift(flick(.15f, .86f, .17f, .4f, 110, 8_000))!!
    same((toMiddle.outcome(contact) as? Contact.Outcome.Swipe)?.picks, 0, "From the left of the bottom row to the middle row, the left word")
    // The same stroke from the letters, with swiping on, is still a word: B up to T.
    val word = contact.lift(flick(.55f, .62f, .45f, .1f, 140, 11_000))!!
    same((word.outcome(contact) as? Contact.Outcome.Swipe)?.picks, -1, "A stroke up from the letters stays a word swipe")
    // Swiping off: the same flick from Space picks too.
    val off = Contact()
    off.pickFlicks = true
    off.swipes = Contact.Swipes.DeletesOnly
    same((off.lift(flick(.52f, .84f, .5f, .1f, 140, 5_000))!!.outcome(off) as? Contact.Outcome.Swipe)?.picks, 1,
        "With swiping off, the flick from Space picks as well")
    // #213 (owner, 2026-12-08: much more generous): a flick that leans or takes its time still picks, with swiping on and off.
    for (c in listOf(Contact().apply { pickFlicks = true }, off)) {
        val leaning = c.lift(flick(.45f, .84f, .58f, .3f, 140, 30_000))!!
        same((leaning.outcome(c) as? Contact.Outcome.Swipe)?.picks, 1, "A flick up that leans about 30 degrees picks")
        val relaxed = c.lift(flick(.5f, .84f, .5f, .35f, 300, 33_000))!!
        same((relaxed.outcome(c) as? Contact.Outcome.Swipe)?.picks, 1, "A flick up in 300 ms picks")
    }
}

/** #118: a flick up glows under the word it would pick, growing as it goes and full once it counts; a stroke that turns isn't one. */
private fun aFlickUpGlowsAsItGoes() {
    val feel = PickFlickFeel()
    feel.begin(allowed = true, anywhere = false)
    val points = flick(.85f, .84f, .85f, .1f, 140, 1_000)
    var last = 0f
    var counted = -1
    for (i in 1..points.lastIndex) {
        feel.move(points.subList(0, i + 1))
        if (!feel.showing) continue
        same(feel.place, 2, "It glows under the right word, above where it started")
        check(feel.strength >= last) { "The glow only grows as the flick goes up: ${feel.strength} after $last" }
        last = feel.strength
        if (feel.strength == 1f && counted < 0) counted = i
    }
    check(counted > 0) { "The glow is full once the flick counts" }
    check(PickFlick.place(points.subList(0, counted + 1), anywhere = false) != null) { "Full only when it counts" }
    // A stroke that goes sideways stops showing, and stays off for the rest of the stroke.
    feel.begin(allowed = true, anywhere = false)
    val turn = flick(.5f, .84f, .5f, .7f, 50, 2_000) + flick(.5f, .7f, .1f, .7f, 100, 2_060)
    for (i in 1..turn.lastIndex) feel.move(turn.subList(0, i + 1))
    same(feel.showing, false, "A stroke that turns aside is no flick up, and shows nothing")
    // Nothing where a pick can't count, and nothing from the letters with swiping on.
    feel.begin(allowed = false, anywhere = true)
    feel.move(points)
    same(feel.showing, false, "Off, nothing glows")
    feel.begin(allowed = true, anywhere = false)
    val letters = flick(.5f, .6f, .5f, .2f, 100, 3_000)
    for (i in 1..letters.lastIndex) feel.move(letters.subList(0, i + 1))
    same(feel.showing, false, "With swiping on, a stroke up from the letters doesn't glow")
}

/** #179: a flick to pick or to delete that was tried and didn't count says why, in the contact's settlement. */
private fun missedFlicksSayWhy() {
    val on = Contact()
    on.pickFlicks = true
    // Started on the letters just above the bottom row, swiping on: it goes on as a word, and the log says it was nearly a pick.
    val high = on.lift(flick(.5f, .72f, .5f, .3f, 100, 1_000))!!
    same(high.miss?.gesture, GestureMiss.FLICK_PICK, "A pick flick from just above the bottom row is a missed pick")
    same(high.miss?.reason, GestureMiss.OUTSIDE_ZONE, "outside the zone")
    same(high.miss?.asWord, true, "that went on as a word, so it's only in the log")
    // In the pause after a key press: the flick was a pick in every way but that.
    val typing = Contact()
    typing.pickFlicks = true
    typing.key(KEY, true, 4_700)
    typing.key(KEY, false, 4_760)
    typing.key(KEY, true, 4_800)
    typing.key(KEY, false, 4_850)
    val soon = typing.lift(flick(.5f, .84f, .5f, .5f, 100, 5_000))!!
    same(soon.outcome(typing), null, "A short flick just after typing doesn't count")
    same(soon.miss?.reason, GestureMiss.AFTER_KEY, "and the log says it came right after a key")
    // Swiping off: a slow flick, and one that's too short.
    val off = Contact()
    off.pickFlicks = true
    off.swipes = Contact.Swipes.DeletesOnly
    val slow = off.lift(flick(.5f, .84f, .5f, .4f, 700, 10_000))!!
    same(slow.miss?.reason, GestureMiss.TOO_SLOW, "A slow flick up is too slow")
    same(slow.miss?.asWord, false, "and with swiping off it's counted")
    val short = off.lift(flick(.5f, .5f, .5f, .33f, 80, 12_000))!!
    same(short.miss?.reason, GestureMiss.TOO_SHORT, "Under .7 rows up is too short")
    same(off.lift(flick(.2f, .4f, .6f, .4f, 120, 14_000))!!.miss, null, "A stroke across is no try at either flick")
    // Delete flicks: too short, too slow.
    val shortDelete = off.lift(flick(.95f, .4f, .88f, .4f, 80, 16_000))!!
    same(shortDelete.miss?.gesture, GestureMiss.FLICK_DELETE, "A flick left from Backspace that didn't delete is a missed delete")
    same(shortDelete.miss?.reason, GestureMiss.TOO_SHORT, "under a key is too short")
    same(off.lift(flick(.95f, .4f, .6f, .4f, 900, 18_000))!!.miss?.reason, GestureMiss.TOO_SLOW, "900 ms is too slow")
    same(off.lift(flick(.95f, .4f, .7f, .4f, 100, 20_000))!!.outcome(off).let { (it as? Contact.Outcome.Swipe)?.deletesWord }, true,
        "A real delete flick still deletes")
    same(off.lift(flick(.95f, .4f, .7f, .4f, 100, 22_000))!!.miss, null, "and is no miss")
    // The rules on their own.
    same(pickFlickMiss(flick(.5f, .84f, .5f, .3f, 100, 0), anywhere = false), null, "A real pick flick is no miss")
    same(deleteFlickMiss(flick(.95f, .4f, .7f, .4f, 100, 0)), null, "A real delete flick is no miss")
    same(deleteFlickMiss(flick(.95f, .4f, .85f, .9f, 100, 0)), null, "A stroke mostly down is no try at a delete flick")
    same(deleteFlickMiss(flick(.95f, .7f, .7f, .7f, 100, 0)), GestureMiss.OUTSIDE_ZONE, "A flick left along the bottom row is outside the zone")
}

private fun typingBlocksATouch() {
    val contact = Contact()
    contact.key(KEY, true, 1_000)
    contact.down(at(.25f, .4f, 1_010))
    same(contact.travel, null, "A touch must be ignored while a key is held for typing")
}

private fun cancellingAFeedKeyKeepsTheNewerPress() {
    val contact = Contact()
    contact.key(KEY, true, 1_000L)
    contact.key(KEY, true, 1_200L, downTime = 1_000L)
    contact.cancelFeedKey(KEY, 1_000L, 1_500L)
    contact.down(at(.25f, .4f, 2_000L))
    same(contact.travel, 0f, "Cancelling a held feed key also clears its repeats")

    contact.key(KEY, true, 2_100L)
    contact.key(KEY, true, 2_300L)
    contact.cancelFeedKey(KEY, 2_100L, 2_500L)
    contact.down(at(.25f, .4f, 3_000L))
    same(contact.travel, null, "Cancelling an older feed key must leave a newer press held")
}

private fun panelTakesATouchDuringAKey() {
    val contact = Contact()
    contact.paging = Contact.Paging.PagesOnly
    contact.key(KeyEvent.KEYCODE_SYM, true, 1_000)
    contact.down(at(.25f, .4f, 1_010))
    same(contact.travel, 0f, "The panel must take a resting finger while a key is held")
}

private fun panelTakesATouchAfterAKey() {
    val contact = Contact()
    contact.paging = Contact.Paging.PagesOnly
    contact.key(KeyEvent.KEYCODE_SYM, true, 1_000)
    contact.key(KeyEvent.KEYCODE_SYM, false, 1_050)
    val start = at(.25f, .4f, 1_060)
    val outcome = contact.touch(start, at(.25f + KEY_WIDTH, .4f, 1_160))
    same(outcome is Contact.Outcome.Swipe, true, "A swipe in the panel must count just after Sym")
}

private fun panelSwipe() {
    val contact = Contact()
    contact.paging = Contact.Paging.PagesOnly
    val down = contact.touch(at(.5f, .2f, 1_000), at(.5f, .2f + ROW_HEIGHT, 1_200))
    same(down is Contact.Outcome.Swipe, true, "A swipe down one row must count")
    val across = contact.touch(at(.5f, .4f, 2_000), at(.5f - KEY_WIDTH, .4f, 2_200))
    same(across is Contact.Outcome.Swipe, true, "A swipe across one key must count")
    val limit = contact.touch(at(.5f, .4f, 3_000), at(.5f - KEY_WIDTH, .4f, 3_000 + Contact.PAGE_MILLIS))
    same(limit is Contact.Outcome.Swipe, true, "A swipe that takes the full page time must count")
}

private fun pagingAllowsHeldDeleteFlick() {
    val contact = Contact()
    contact.paging = Contact.Paging.Choices
    contact.down(at(.95f, .4f, 1_000))
    contact.move(listOf(at(.75f, .4f, 1_100)))
    val held = contact.holdDelete(1_500)
    same(held?.deletesWord, true, "A delete flick can hold while choices remain on the bar")
    same(contact.deleting, true, "The contact stays in delete mode until lift")
    same(contact.holdDelete(1_600), null, "The same contact cannot begin a second hold")
    val lifted = contact.up(emptyList(), 1_700)
    same(lifted?.let { contact.settle(it, it.deadline) }, null, "Lifting after held deletion must not also page or type")
    same(contact.deleting, false, "Lifting ends held deletion")
}

private fun pagingRejectsHeldPageSwipe() {
    for ((x, y) in listOf(.5f to .5f, .3f to .2f)) {
        val contact = Contact()
        contact.paging = Contact.Paging.Choices
        contact.down(at(.5f, .2f, 1_000))
        contact.move(listOf(at(x, y, 1_100)))
        same(contact.holdDelete(1_500), null, "A page swipe must not become held deletion")
        same(contact.deleting, false, "Page navigation leaves delete mode off")
    }
}

private fun panelShortSwipe() {
    val contact = Contact()
    contact.paging = Contact.Paging.PagesOnly
    val outcome = contact.touch(at(.5f, .4f, 1_000), at(.5f + KEY_WIDTH * Contact.PAGE_KEYS * .9f, .4f, 1_100))
    same(outcome, null, "A small movement in the panel must do nothing")
    val rest = contact.touch(at(.5f, .4f, 2_000), at(.5f, .4f, 2_900))
    same(rest, null, "A resting finger in the panel must do nothing when it lifts")
}

private fun panelSlowPath() {
    val contact = Contact()
    contact.paging = Contact.Paging.PagesOnly
    val outcome = contact.touch(at(.2f, .4f, 1_000), at(.3f, .4f, 1_400), at(.6f, .4f, 1_000 + Contact.PAGE_MILLIS + 1))
    same(outcome, null, "A finger that moves slowly from key to key must not change the page")
}

private fun keyPressCancelsPanelSwipe() {
    val contact = Contact()
    contact.paging = Contact.Paging.PagesOnly
    contact.down(at(.2f, .4f, 1_000))
    contact.move(listOf(at(.4f, .4f, 1_100)))
    val settlement = contact.up(emptyList(), 1_100)!!
    contact.key(KEY, true, 1_110)
    same(contact.settle(settlement, settlement.deadline), null, "Pushing a key as the finger lifts must not also change the page")
}

private fun touchWhileCtrlIsHeldDoesNotType() {
    val contact = Contact()
    contact.key(CTRL, true, 1_000)
    contact.down(at(.25f, .4f, 1_100))
    same(contact.travel, null, "A touch while Ctrl is held must not type")
}

private fun restTypesNothing() {
    val contact = Contact()
    val outcome = contact.touch(at(.05f, .4f, 1_000), at(.05f, .4f, 1_400), at(.05f, .4f, 3_000))
    same(outcome, null, "A finger that rests on a key must type nothing when it lifts")
}

private fun restThatRollsTypesNothing() {
    val contact = Contact()
    // Still at the time limit, then a roll that would be a swipe from a finger that was already moving.
    val outcome = contact.touch(at(.5f, .4f, 1_000), at(.51f, .4f, 1_400), at(.51f, .4f, 1_600), at(.58f, .4f, 2_500), at(.58f, .4f, 2_600))
    same(outcome, null, "A resting finger that rolls less than the far limit must type nothing")
}

private fun restThatMovesFarCounts() {
    val contact = Contact()
    val outcome = contact.touch(at(.2f, .4f, 1_000), at(.2f, .4f, 1_700), at(.3f, .4f, 2_000), at(.4f, .4f, 2_300))
    same(outcome is Contact.Outcome.Swipe, true, "A resting finger that moves far must count")
}

private fun slowSwipeThatStartsAtOnceCounts() {
    val contact = Contact()
    // Moves past the rest limit before the time limit, then keeps going slowly.
    val outcome = contact.touch(at(.2f, .4f, 1_000), at(.25f, .4f, 1_300), at(.3f, .4f, 2_500), at(.35f, .4f, 4_000))
    same(outcome is Contact.Outcome.Swipe, true, "A slow swipe that starts to move at once must count")
}

private fun pauseInASwipeStaysASwipe() {
    val contact = Contact()
    val points = arrayOf(at(.2f, .4f, 1_000), at(.3f, .4f, 1_150), at(.3f, .4f, 2_000), at(.4f, .4f, 2_200))
    val outcome = contact.touch(*points)
    same(outcome is Contact.Outcome.Swipe, true, "A swipe that pauses on a key must stay a swipe")
}

private fun quickTapStillTaps() {
    val contact = Contact()
    val quick = contact.touch(at(.05f, .4f, 1_000), at(.05f, .4f, 1_080))
    same(quick is Contact.Outcome.Tap, true, "A quick tap must tap")
    val slower = contact.touch(at(.05f, .4f, 3_000), at(.05f, .4f, 3_340))
    same(slower is Contact.Outcome.Tap, true, "The longest deliberate tap in the raw log must tap")
}

private fun tapAtTheSameSpotAfterARestStillTaps() {
    val contact = Contact()
    same(contact.touch(at(.5f, .85f, 1_000), at(.5f, .85f, 1_700)), null, "A long touch is a rest")
    val tap = contact.touch(at(.5f, .85f, 1_900), at(.5f, .85f, 1_980))
    same(tap is Contact.Outcome.Tap, true, "A second touch at the same spot, with nothing between, must tap")
    // A key or another touch came before this new rest, but nothing has come since it.
    contact.key(KEY, true, 2_500)
    contact.key(KEY, false, 2_550)
    same(contact.touch(at(.5f, .85f, 5_000), at(.5f, .85f, 5_700)), null, "A long touch is a rest")
    val after = contact.touch(at(.5f, .85f, 5_900), at(.5f, .85f, 5_980))
    same(after is Contact.Outcome.Tap, true, "A new rest must start with nothing between it and the next touch")
}

private fun returningFingerIsARest() {
    val contact = Contact()
    same(contact.touch(at(.07f, .85f, 1_000), at(.07f, .85f, 2_000)), null, "A long touch is a rest")
    val swipe = contact.touch(at(.6f, .3f, 2_050), at(.8f, .3f, 2_250))
    same(swipe is Contact.Outcome.Swipe, true, "Another finger must still swipe")
    contact.down(at(.07f, .84f, 2_300))
    same(contact.travel, null, "A finger that returns to a rest must be a rest from when it lands")
    contact.move(listOf(at(.1f, .84f, 2_350)))
    val settlement = contact.up(emptyList(), 2_350)
    same(settlement?.counts, false, "A finger that returns to a rest must not join a swipe")
    same(settlement?.let { contact.settle(it, it.deadline) }, null, "A finger that returns to a rest must type nothing")
    val tapElsewhere = contact.touch(at(.5f, .4f, 2_500), at(.5f, .4f, 2_580))
    same(tapElsewhere is Contact.Outcome.Tap, true, "A touch elsewhere must not count as the resting finger")
}

private fun repeatedTouchesOfAReturningFingerStayARest() {
    val contact = Contact()
    same(contact.touch(at(.07f, .85f, 1_000), at(.07f, .85f, 2_000)), null, "A long touch is a rest")
    same(contact.touch(at(.6f, .3f, 2_010), at(.8f, .3f, 2_210)) is Contact.Outcome.Swipe, true, "Another finger must still swipe")
    // A light grip is reported as short contacts at the same spot, with small gaps and nothing between them.
    for (start in listOf(2_260L, 2_420L, 2_660L)) {
        contact.down(at(.07f, .86f, start))
        same(contact.travel, null, "A finger that returns again and again must stay a rest")
        val settlement = contact.up(listOf(at(.07f, .86f, start + 30)), start + 30)
        same(settlement?.let { contact.settle(it, it.deadline) }, null, "A finger that returns again and again must type nothing")
    }
}

private fun returningFingerAfterAKeyIsARest() {
    val contact = Contact()
    contact.down(at(.07f, .85f, 1_000))
    contact.move(listOf(at(.07f, .85f, 1_700)))
    // The driver powers the touchpad off for the key, so the resting finger comes back as a new contact.
    contact.key(KEY, true, 1_800)
    same(contact.up(emptyList(), 1_801), null, "A key press must end the contact")
    contact.key(KEY, false, 1_850)
    contact.down(at(.07f, .85f, 2_400))
    same(contact.travel, null, "A rest reported again after a key must not type")
}

private fun aKeyDuringAStillRestRemembersIt() {
    val contact = Contact()
    contact.down(at(.07f, .85f, 1_000))
    // A finger that does not move sends nothing, so only the key press shows how long it has rested.
    contact.key(KEY, true, 1_800)
    same(contact.up(emptyList(), 1_801), null, "A key press must end the contact")
    contact.key(KEY, false, 1_850)
    contact.down(at(.07f, .85f, 2_400))
    same(contact.travel, null, "A rest that sent no moves must still be a rest after a key")
}

private fun swipeStartsJustAfterARestLifts() {
    val contact = Contact()
    same(contact.touch(at(.07f, .85f, 1_000), at(.07f, .85f, 2_000)), null, "A long touch is a rest")
    val swipe = contact.touch(at(.6f, .3f, 2_010), at(.8f, .3f, 2_210))
    same(swipe is Contact.Outcome.Swipe, true, "A swipe that starts one frame after a rest lifts must count")
}

private fun swipeStartsJustAfterAnotherSwipe() {
    val contact = Contact()
    val first = contact.touch(at(.2f, .3f, 1_000), at(.4f, .3f, 1_200))
    val next = contact.touch(at(.8f, .3f, 1_210), at(.6f, .3f, 1_400))
    same(first is Contact.Outcome.Swipe && next is Contact.Outcome.Swipe, true, "One switch of finger must not stop a swipe")
}

private fun oneSwitchIsNotABurst() {
    val contact = Contact()
    contact.down(at(.25f, .5f, 1_000))
    val cutShort = contact.up(listOf(at(.25f, .5f, 1_030)), 1_030)!!
    contact.down(at(.75f, .4f, 1_040))
    contact.move(listOf(at(.65f, .4f, 1_140)))
    val swipe = contact.up(listOf(at(.55f, .4f, 1_240)), 1_240)!!
    same(contact.settle(cutShort, cutShort.deadline), null, "A short touch cut off by another finger must not tap")
    same(contact.settle(swipe, swipe.deadline) is Contact.Outcome.Swipe, true, "A swipe after one switch of finger must count")
}

private fun aSwapDropsTheCutShortTap() {
    val contact = Contact()
    contact.down(at(.05f, .4f, 1_000))
    val settlement = contact.up(listOf(at(.05f, .4f, 1_080)), 1_080)!!
    contact.down(at(.55f, .4f, 1_090))
    same(contact.settle(settlement, settlement.deadline), null, "A tap cut short by another finger must not type")
}

private fun aRepeatOneFrameLaterDoesNotTapAgain() {
    val contact = Contact()
    val first = contact.touch(at(.05f, .4f, 1_000), at(.05f, .4f, 1_080))
    same(first is Contact.Outcome.Tap, true, "The first touch taps")
    same(contact.touch(at(.05f, .4f, 1_090), at(.05f, .4f, 1_120)), null, "The touchpad reporting one finger again must not tap again")
}

private fun twoFingersHeldDownTypeNothing() {
    val contact = Contact()
    // The touchpad flips between two fingers: each contact is short and the next lands one frame later,
    // before the contact it cut short has settled.
    var time = 1_000L
    val waiting = ArrayDeque<Contact.Settlement>()
    val outcomes = ArrayList<Contact.Outcome?>()
    fun settleUntil(now: Long) {
        while (waiting.isNotEmpty() && waiting.first().deadline <= now) waiting.removeFirst().let { outcomes += contact.settle(it, it.deadline) }
    }
    val settlements = List(12) { index ->
        val x = if (index % 2 == 0) .25f else .75f
        // Inside a run, a contact can look like a swipe towards the other finger.
        val phantom = index == 1 || index == 7
        val end = at(if (phantom) x - .14f else x, .5f, time + if (phantom) 90 else 20)
        settleUntil(time)
        contact.down(at(x, .5f, time))
        contact.move(listOf(end))
        val settlement = contact.up(emptyList(), end.time)?.also { waiting.addLast(it) }
        time = end.time + 10
        settlement
    }
    settleUntil(Long.MAX_VALUE)
    same(outcomes.filterNotNull(), emptyList<Contact.Outcome>(), "Two fingers held down must not tap or swipe")
    same(settlements.drop(2).filterNotNull(), emptyList<Contact.Settlement>(), "A contact inside the burst must not be able to join a swipe")
}

private fun longContactsInARowAreNotTwoFingersHeldDown() {
    val contact = Contact()
    // Long contacts one frame apart, far from each other: one finger follows another, so all of them count.
    val first = contact.touch(at(.1f, .3f, 1_000), at(.5f, .3f, 1_400))
    val second = contact.touch(at(.9f, .3f, 1_410), at(.3f, .3f, 3_000))
    val third = contact.touch(at(.8f, .3f, 3_010), at(.7f, .3f, 3_400))
    same(listOf(first, second, third).all { it is Contact.Outcome.Swipe }, true, "Long contacts in a row must each still count")
}

private fun panelHoverKeepsARestingFinger() {
    val contact = Contact()
    contact.paging = Contact.Paging.PagesOnly
    contact.down(at(.25f, .4f, 1_000))
    contact.move(listOf(at(.25f, .4f, 2_000)))
    same(contact.travel, 0f, "The panel must keep a finger that rests past the time limit")
    same(contact.up(emptyList(), 2_001)?.let { contact.settle(it, it.deadline) }, null, "A finger that hovered must do nothing when it lifts")
    contact.down(at(.25f, .4f, 2_100))
    same(contact.travel, 0f, "A rest must not carry over to the next touch in the panel")
}

private fun swipesOffTypeNothing() {
    val on = Contact()
    val word = at(.15f, .4f, 1_000) to at(.45f, .4f, 1_200)
    val flick = at(.95f, .35f, 2_000) to at(.7f, .35f, 2_120)
    same(on.touch(word.first, word.second) is Contact.Outcome.Swipe, true, "A swipe must count while swipe typing is on")
    val deletes = on.touch(flick.first, flick.second) as? Contact.Outcome.Swipe
    same(deletes?.deletesWord, true, "A flick left from Backspace must delete while swipe typing is on")
    val off = Contact()
    off.swipes = Contact.Swipes.Off
    same(off.touch(word.first, word.second), null, "A swipe must type nothing while swipe typing is off")
    same(off.touch(flick.first, flick.second), null, "A flick left from Backspace must delete nothing while swipe typing is off")
}

private fun otherLanguagesDeleteWithoutTypingSwipes() {
    val contact = Contact()
    contact.swipes = Contact.Swipes.DeletesOnly
    fun flick(time: Long) = contact.touch(at(.95f, .35f, time), at(.7f, .35f, time + 120)) as? Contact.Outcome.Swipe
    fun word(time: Long) = contact.touch(at(.15f, .4f, time), at(.45f, .4f, time + 120))

    same(flick(1_000)?.deletesWord, true, "A non-English field takes the delete flick")
    same(word(2_000), null, "A non-English field never sends a stroke to the word recogniser")
    contact.paging = Contact.Paging.Choices
    same(flick(3_000)?.deletesWord, true, "The choices row still takes a delete flick")
    val page = contact.touch(at(.45f, .6f, 4_000), at(.45f, .35f, 4_120)) as? Contact.Outcome.Swipe
    same(page?.forPaging, true, "A swipe up on choices remains a page gesture even after its overlay closes")
    same(contact.wordSwipes, false, "A choice page gesture cannot become a word")
    contact.paging = Contact.Paging.PagesOnly
    same(flick(5_000)?.deletesWord, false, "The Sym panel and the larger overlays take only page gestures")
    contact.paging = Contact.Paging.Choices
    contact.swipes = Contact.Swipes.Off
    same(flick(6_000)?.deletesWord, false, "Swipe typing off blocks deletion even on the choices row")
    contact.paging = Contact.Paging.None
    contact.swipes = Contact.Swipes.WordsAndDeletes
    same(word(7_000) is Contact.Outcome.Swipe, true, "English word swipes resume after a language switch")
}

private fun swipesOffKeepTapsAndThePanel() {
    val contact = Contact()
    contact.swipes = Contact.Swipes.Off
    val tap = contact.touch(at(.05f, .4f, 1_000), at(.05f, .4f, 1_080))
    same(tap is Contact.Outcome.Tap, true, "A tap must still tap while swipe typing is off")
    contact.paging = Contact.Paging.PagesOnly
    val page = contact.touch(at(.5f, .2f, 3_000), at(.5f, .2f + ROW_HEIGHT, 3_200))
    same(page is Contact.Outcome.Swipe, true, "A swipe must still turn the panel's page while swipe typing is off")
    contact.down(at(.25f, .4f, 4_000))
    same(contact.travel, 0f, "A finger must still rest on the panel while swipe typing is off")
}

/** #30: a finger that brushes the keys, short of a swipe, never makes the touchpad tick. */
private fun aBrushUnderASwipeNeverTicks() {
    val ticks = SwipeTicks()
    ticks.begin(at(.45f, .4f, 0))
    // Up to just short of a swipe, step by step, and back.
    val brush = (1..12).map { at(.45f + it * .0049f, .4f, it * 8L) } + (1..12).map { at(.5f - it * .004f, .4f, 100 + it * 8L) }
    for (point in brush) check(ticks.move(listOf(point)) == null) { "A brush of under ${Contact.SWIPE_KEYS} keys ticked at $point" }
}

/** A slow swipe ticks at a swipe's distance too: waiting longer made the first ticks feel missing (Nov 11). */
private fun aSlowSwipeTicksAtOnce() {
    val ticks = SwipeTicks()
    ticks.begin(at(.15f, .4f, 0))
    val slow = (1..40).map { at(.15f + it * .01f, .4f, it * 40L) }
    val first = slow.first { ticks.move(listOf(it)) != null }
    check((first.x - .15f) * 10 < Contact.SWIPE_KEYS + .15f) { "A slow swipe's first tick came late, at $first" }
}

/** A real swipe still ticks, once it has gone as far as a swipe, and again as it goes on. */
private fun aSwipeStillTicks() {
    val ticks = SwipeTicks()
    ticks.begin(at(.15f, .4f, 0))
    val swipe = (1..60).map { at(.15f + it * .01f, .4f, it * 8L) }
    val played = swipe.map { it to ticks.move(listOf(it)) }.filter { it.second != null }
    val ticked = played.map { it.first }
    check(ticked.isNotEmpty()) { "A swipe should tick" }
    check(played.first().second == Haptic.SwipeStart) { "The first tick is the swipe being recognised" }
    check(played.drop(1).all { it.second == Haptic.SwipeKey }) { "The later ticks are keys crossed" }
    check((ticked.first().x - .15f) * 10 >= Contact.SWIPE_KEYS - 1e-4f) { "The first tick should wait for a swipe's distance, came at ${ticked.first()}" }
    check(ticked.size >= 3) { "A long swipe should tick as it goes, ticked ${ticked.size} times" }
}

/**
 * #118: a quick straight flick up picks the bar word above where it started. With swipe typing on it starts on the bottom row;
 * with it off, anywhere on the keys. Off unless turned on.
 */
private fun flickUpPicksAWord() {
    // From Space, about 1.5 rows up in 100 ms: the middle word.
    fun up(x: Float, from: Float, rows: Float, millis: Long, start: Long = 1_000) =
        (0..10).map { at(x, from - rows * ROW_HEIGHT * it / 10, start + millis * it / 10) }
    val space = up(.5f, .8f, 1.5f, 100)
    same(PickFlick.place(space, anywhere = false), 1, "A flick up from Space picks the middle word")
    same(PickFlick.place(up(.2f, .8f, 1.5f, 100), anywhere = false), 0, "From the left of the bottom row, the left word")
    same(PickFlick.place(up(.8f, .8f, 1.5f, 100), anywhere = false), 2, "From the right of the bottom row, the right word")
    same(PickFlick.place(up(.5f, .6f, 1.5f, 100), anywhere = false), null, "With swipe typing on, a flick from the letters is a word")
    same(PickFlick.place(up(.5f, .6f, 1.5f, 100), anywhere = true), 1, "With swipe typing off, a flick from the letters picks")
    same(PickFlick.place(up(.5f, .8f, .5f, 60), anywhere = true), null, "Half a row up is too short")
    same(PickFlick.place(up(.5f, .8f, 1.5f, 400), anywhere = true), null, "A slow stroke is no flick")
    same(PickFlick.place(up(.5f, .7f, 2.5f, 150), anywhere = true), null, "From the letters, two and a half rows up is too long for a flick")
    same(PickFlick.place(up(.5f, .95f, 3f, 150), anywhere = true), 1, "From the bottom row, a flick may go up to the top row")
    same(PickFlick.place(up(.5f, .95f, 3.8f, 150), anywhere = true), null, "Past the top row is too long, even from the bottom row")
    val slanted = (0..10).map { at(.5f - .1f * it / 10, .8f - .3f * it / 10, 1_000L + 10 * it) }
    same(PickFlick.place(slanted, anywhere = true), null, "Mostly across is no flick up")
    val down = (0..10).map { at(.5f, .4f + .3f * it / 10, 1_000L + 10 * it) }
    same(PickFlick.place(down, anywhere = true), null, "A flick down picks nothing")

    // Through Contact: off by default, then a pick that never types a word or deletes.
    val off = Contact()
    val word = off.touch(*space.toTypedArray()) as? Contact.Outcome.Swipe
    same(word?.picks ?: -1, -1, "Off by default: the stroke is no pick")
    val on = Contact()
    on.pickFlicks = true
    val pick = on.touch(*up(.5f, .8f, 1.5f, 100, 5_000).toTypedArray()) as? Contact.Outcome.Swipe
    same(pick?.picks, 1, "On: a flick up from Space picks the middle word")
    same(pick?.deletesWord, false, "A pick deletes nothing")
    val letters = on.touch(*up(.5f, .6f, 1.5f, 100, 9_000).toTypedArray()) as? Contact.Outcome.Swipe
    same(letters?.picks ?: -1, -1, "With swipe typing on, a flick up from the letters stays a word")
    val flick = on.touch(at(.95f, .35f, 12_000), at(.7f, .35f, 12_120)) as? Contact.Outcome.Swipe
    same(flick?.deletesWord, true, "A flick left from Backspace still deletes")
    val noWords = Contact()
    noWords.pickFlicks = true
    noWords.swipes = Contact.Swipes.DeletesOnly
    same((noWords.touch(*up(.5f, .6f, 1.5f, 100, 15_000).toTypedArray()) as? Contact.Outcome.Swipe)?.picks, 1,
        "Without swipe typing, a flick up from the letters picks")
}
