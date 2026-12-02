package com.titankeys.keyboard

import android.view.KeyEvent
import kotlin.math.abs

private const val KEY = KeyEvent.KEYCODE_A
private const val SPACE = KeyEvent.KEYCODE_SPACE
/** The middle of Space, in key widths and rows from the top left of the keyboard. */
private const val COLUMN = 5.3f
private const val ROW = 3.4f
private const val FIRST_MILLIS = 60L
private const val SECOND_MILLIS = 90L
private const val GAP_MILLIS = 80L

fun main() {
    twoQuickTapsSelect()
    missedSpaceTapsSayWhy()
    threeTapsTakeOneWordWithoutSpaces()
    chineseWordsAreThePickedUnits()
    chineseGesturesGoByCharacter()
    eachFieldStartsWithItsOwnSelection()
    aDoubleSpaceCollapsesASelection()
    theBarShowsWhatIsSelected()
    tapsWithNoWordPickNothing()
    steeringNeedsSomeText()
    worksAcrossSpacesWidth()
    selectingNeedsTheConfirmWait()
    dragStartsFromWhereTheSecondTouchLanded()
    spaceIsADeadZone()
    directionComesFromTheEndsOfSpace()
    speedIsTheSameOnBothSides()
    speedIsSlowNextToSpace()
    holdingAtTheEdgeBuildsUp()
    slipCarriesOnFromWhereItLands()
    slipCarriesOnAnywhereInTime()
    runningOffTheEndCarriesOn()
    runningOffTheEndMustComeBackNearby()
    runningOffTheEndMustComeBackInTime()
    awayFromTheEndsOnlyASlipCounts()
    dropoutsFromTheLogResume()
    wordDragRunsOffTheEndToo()
    runningOffTheBottomCarriesOn()
    runningOffTheBottomOnSpaceIsOnlyASlip()
    runningOffTheBottomMustComeBackNearby()
    runningOffTheBottomMustComeBackInTime()
    higherLiftsOnlySlip()
    bottomCornerCarriesOn()
    nextGestureAfterABottomLiftStaysNew()
    dragCanStartLate()
    singleTapDoesNothing()
    slowFirstTouchDoesNothing()
    firstTouchThatMovesDoesNothing()
    tooLongAGapDoesNothing()
    tooShortAGapDoesNothing()
    tooFarApartDoesNothing()
    heldSecondTouchDoesNothing()
    slowSecondTapDoesNothing()
    swipeUpStartsTheCursor()
    diagonalDragDoesNothing()
    driftUpThenSidewaysStarts()
    secondFingerJumpDoesNothing()
    keyDuringTheSecondTouchCallsItOff()
    otherRowsDoNothing()
    secondTouchOnAnotherRowDoesNothing()
    typingDoesNothing()
    touchSoonAfterAKeyDoesNothing()
    keyBetweenTheTapsCallsItOff()
    keyAfterTheTapsCallsItOff()
    pushingSpaceTwiceDoesNothing()
    thirdTouchCallsOffTheDoubleTap()
    restingFingerSeriesDoesNothing()
    doubleTapCountsOnce()
    tapKeyWaitsOutTheWindow()
    tapKeyWaitsForTheSecondTouch()
    tapKeyIsFreedByAWordSwipe()
    repeatedDragsKeepWorking()
    wordSelectionTakesATrailingSpace()
    wordSelectionFindsTheWord()
    wordSelectionDoesNothingBetweenWords()
    extendGrowsWordByWord()
    extendGivesBackBeforeGrowingTheOtherWay()
    extendSkipsPunctuation()
    extendKeepsATrailingSpaceAnchor()
    extendStartsFromACursorBetweenWords()
    thirdTouchDragSelectsWords()
    thirdTouchDragStartsFromWhereItLanded()
    secondTouchDragIsNotAWordDrag()
    wordDragUsesTheSameZones()
    wordSpeedStaysCountable()
    tripleTapWithoutADragDoesNothing()
    thirdTouchThatIsHeldDoesNothing()
    thirdTouchTimingMustMatch()
    thirdTouchMustBeClose()
    slowSecondTapHasNoThirdTouch()
    thirdTouchSwipeUpSelectsWords()
    thirdTouchJumpDoesNothing()
    thirdTouchThatIsTooDiagonalDoesNothing()
    keyDuringTheThirdTouchCallsItOff()
    restingFingerSeriesNeverDrags()
    typingNeverStartsAWordDrag()
    tapKeyWaitsForTheThirdTouch()
    tapsJustAboveSpaceSteerWithASidewaysDrag()
    tapsJustAboveSpaceSelectWithASidewaysDrag()
    aboveSpaceADragUpIsAWord()
    aboveSpaceTwoTapsNeverSelectAWord()
    aboveSpaceOnlyAsWideAsSpace()
    aboveSpaceTheWholeBottomLetterRow()
    aWordFromVWithoutTapsStaysAWord()
    aHeldTouchRegistersBeforeAnySlide()
    overlaysKeepSpaceGesturesInTheCompactRow()
    theThirdTouchIsKnownAsItLands()
    threeQuickTapsPickAWord()
    manyTapsNeverLockTheGesturesOut()
    aTripleLeavesNothingWaiting()
    aFirstTapComes150AfterTheLastTouch()
    onlyTapsOnSpacesWidthCount()
    println("Cursor checks passed")
}

/**
 * #179: a double or triple tap on Space that was tried and didn't count says why, once; one that worked, a slide, a lone tap or a
 * resting finger's touches say nothing.
 */
private fun missedSpaceTapsSayWhy() {
    fun CursorGesture.tapAt(column: Float, time: Long, lasts: Long, row: Float = ROW): Boolean {
        down(at(column, time, row), counts = true)
        return up(emptyList(), time + lasts)
    }
    // A double tap that works is no miss, nor is a lone tap.
    val good = CursorGesture()
    good.tapAt(COLUMN, 1_000, FIRST_MILLIS)
    same(good.takeMiss(), null, "A lone tap is no miss")
    same(good.tapAt(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS, SECOND_MILLIS), true, "Two quick taps on Space pick")
    good.tapAt(COLUMN, 5_000, FIRST_MILLIS)
    same(good.takeMiss(), null, "A double tap that worked is no miss, also once the next touch comes")

    // Too long a gap: the double's miss waits for the next touch, then says so.
    val slow = CursorGesture()
    slow.tapAt(COLUMN, 1_000, FIRST_MILLIS)
    slow.tapAt(COLUMN, 1_000 + FIRST_MILLIS + 250, SECOND_MILLIS)
    same(slow.takeMiss(), null, "A double's miss waits, as a third tap could make it a triple's try")
    slow.tapAt(COLUMN, 3_000, FIRST_MILLIS)
    val missed = slow.takeMiss()
    same(missed?.gesture, GestureMiss.DOUBLE_SPACE, "Two taps 250 ms apart are a missed double tap")
    same(missed?.reason, GestureMiss.TOO_SLOW, "too slow")
    same(missed?.startedAt, 1_000L, "from when the first tap landed")
    same(slow.takeMiss(), null, "It's said once")

    // A key press after the taps lets the miss go at once.
    val key = CursorGesture()
    key.tapAt(COLUMN, 1_000, 200)
    key.tapAt(COLUMN, 1_000 + 200 + GAP_MILLIS, SECOND_MILLIS)
    key.cancel(2_000)
    same(key.takeMiss()?.reason, GestureMiss.TOO_SLOW, "A first tap held 200 ms is too slow")

    // Above Space, two taps pick nothing: outside the zone.
    val above = CursorGesture()
    above.tapAt(COLUMN, 1_000, FIRST_MILLIS, row = 2.6f)
    above.tapAt(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS, SECOND_MILLIS, row = 2.6f)
    above.cancel(2_000)
    same(above.takeMiss()?.reason, GestureMiss.OUTSIDE_ZONE, "Two taps above Space are outside the double tap's zone")

    // Right after a key press: the taps couldn't count.
    val afterKey = CursorGesture()
    afterKey.cancel(900)
    afterKey.tapAt(COLUMN, 1_000, FIRST_MILLIS)
    afterKey.tapAt(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS, SECOND_MILLIS)
    afterKey.cancel(2_000)
    same(afterKey.takeMiss()?.reason, GestureMiss.AFTER_KEY, "Taps just after a key press missed for that")

    // Three taps with too long a gap before the third: a missed triple, not a double.
    val triple = CursorGesture()
    triple.tapAt(COLUMN, 1_000, FIRST_MILLIS)
    triple.tapAt(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS, SECOND_MILLIS)
    val third = 1_000 + FIRST_MILLIS + GAP_MILLIS + SECOND_MILLIS + 180
    triple.tapAt(COLUMN, third, FIRST_MILLIS)
    val tripleMiss = triple.takeMiss()
    same(tripleMiss?.gesture, GestureMiss.TRIPLE_SPACE, "A third tap 180 ms after a double is a missed triple")
    same(tripleMiss?.reason, GestureMiss.TOO_SLOW, "too slow")

    // A resting finger's short touches, and a touch that slides, are no tries.
    val rest = CursorGesture()
    for (i in 0 until 6) rest.tapAt(COLUMN, 1_000L + i * 60, 30)
    rest.cancel(2_000)
    same(rest.takeMiss(), null, "A resting finger's 30 ms touches are no tries")
    val slide = CursorGesture()
    slide.tapAt(COLUMN, 1_000, FIRST_MILLIS)
    slide.down(at(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS), counts = true)
    slide.move(listOf(at(COLUMN + 1.5f, 1_000 + FIRST_MILLIS + GAP_MILLIS + 60)))
    slide.up(emptyList(), 1_000 + FIRST_MILLIS + GAP_MILLIS + 120)
    slide.cancel(2_000)
    same(slide.takeMiss(), null, "A tap then a slide is a steer, no missed tap")
}

private fun same(actual: Any?, expected: Any?, message: String) {
    if (actual != expected) throw AssertionError("$message\n  expected: $expected\n  actual:   $actual")
}

/** For speeds, where the same lean from another landing spot differs only by float rounding. */
private fun close(actual: Float, expected: Float, message: String) {
    if (abs(actual - expected) > .001f) throw AssertionError("$message\n  expected: $expected\n  actual:   $actual")
}

private fun at(column: Float, time: Long, row: Float = ROW) = Sample(column / 10, row / 4, time)

/** Feeds a [Contact] and a [CursorGesture] in the order that the keyboard does. */
private class Pad {
    val contact = Contact()
    val gesture = CursorGesture()
    /** Where the finger landed, once a drag has started the cursor. */
    var started: Sample? = null
    /** Whether the drag that started selects words and doesn't move the cursor. */
    var words = false
    var tapped = false
    var clock = 1_000L

    fun down(sample: Sample) {
        contact.down(sample)
        gesture.down(sample, contact.cursorEligible)
        tapped = false
    }

    fun move(vararg samples: Sample) {
        val list = samples.toList()
        contact.move(list)
        gesture.move(list)?.let {
            started = it.landed
            words = it.words
            contact.cancelActive()
        }
    }

    /** The finger lifts at [time] and the wait for a key press that the lift hid has passed. */
    fun up(time: Long): Contact.Outcome? {
        tapped = gesture.up(emptyList(), time)
        val settlement = contact.up(emptyList(), time) ?: return null
        return contact.settle(settlement, settlement.deadline)
    }

    fun tap(column: Float, time: Long, lasts: Long, row: Float = ROW): Contact.Outcome? {
        down(at(column, time, row))
        return up(time + lasts)
    }

    /** A quick first tap, then a second touch landing at [column] after [GAP_MILLIS]. Returns when it landed. */
    fun tapThenLand(column: Float = COLUMN): Long {
        val start = clock
        tap(COLUMN, start, FIRST_MILLIS)
        val landed = start + FIRST_MILLIS + GAP_MILLIS
        down(at(column, landed))
        return landed
    }

    /** Two quick taps, then a third touch landing at [column] after [gap]. Returns when it landed. */
    fun twoTapsThenLand(column: Float = COLUMN, gap: Long = GAP_MILLIS): Long {
        val second = tapThenLand()
        up(second + SECOND_MILLIS)
        val landed = second + SECOND_MILLIS + gap
        down(at(column, landed))
        return landed
    }

    fun key(code: Int, time: Long, lasts: Long = 70) {
        contact.key(code, true, time)
        gesture.cancel(time)
        contact.key(code, false, time + lasts)
    }

    /** True if a double tap is waiting and still stands once the wait for a third touch has passed. */
    fun selects() = tapped && gesture.confirm()
}

private fun twoQuickTapsSelect() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.up(landed + 90)
    same(pad.selects(), true, "Two quick taps must select the word")
    same(pad.started, null, "Two quick taps must not start the cursor")
}

/** A double tap counts across the Space bar's width, and nowhere else on its row (owner, 2026-11-12). */
private fun worksAcrossSpacesWidth() {
    for ((column, counts) in listOf(3.7f to true, 5.3f to true, 6.3f to true, .4f to false, 2.5f to false, 8f to false, 9.6f to false)) {
        val pad = Pad()
        pad.tap(column, 1_000, FIRST_MILLIS)
        pad.tap(column, 1_140, 90)
        same(pad.selects(), counts, "A double tap at column $column ${if (counts) "must" else "must not"} count")
    }
}

private fun selectingNeedsTheConfirmWait() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.up(landed + 90)
    same(pad.tapped, true, "The second lift must finish the double tap")
    same(pad.gesture.deciding(landed + 90), true, "Until the wait is over, the double tap can still be called off")
}

private fun dragStartsFromWhereTheSecondTouchLanded() {
    val pad = Pad()
    val landed = pad.tapThenLand(6f)
    pad.move(at(6.3f, landed + 100))
    same(pad.started, null, "A short movement must not start the cursor")
    pad.move(at(6.6f, landed + 200))
    same(pad.started, at(6f, landed), "The cursor must start from where the second touch landed, not the first")
}

private fun cursorFrom(landing: Float, position: Float) = CursorMode().apply {
    start(at(landing, 0))
    move(listOf(at(position, 100)))
}

/** Space runs from column 3.6 to column 6.4, and the dead zone, a fifth narrower, from 3.88 to 6.12. */
private fun spaceIsADeadZone() {
    close(CursorMode.DEAD_LEFT, 3.88f, "The dead zone must start a tenth of Space inside its left end")
    close(CursorMode.DEAD_RIGHT, 6.12f, "The dead zone must end a tenth of Space inside its right end")
    for (landing in listOf(1f, 3.8f, 5f, 6.2f, 9f)) for (position in listOf(3.9f, 4.2f, 5f, 5.9f, 6.1f)) {
        val cursor = cursorFrom(landing, position)
        same(cursor.active, true, "The cursor must be active")
        same(cursor.direction(), 0, "At column $position in the dead zone the cursor must not move, landing at $landing")
        same(cursor.speed(100), 0f, "At column $position in the dead zone the speed must be zero, landing at $landing")
    }
}

private fun directionComesFromTheEndsOfSpace() {
    same(cursorFrom(5f, 3.5f).direction(), -1, "Left of Space must move the cursor left")
    same(cursorFrom(5f, 6.5f).direction(), 1, "Right of Space must move the cursor right")
    same(cursorFrom(5f, 3.75f).direction(), -1, "Near the left end of Space the cursor must already move left")
    same(cursorFrom(5f, 6.25f).direction(), 1, "Near the right end of Space the cursor must already move right")
    for (row in listOf(.5f, 1.5f, 2.5f)) {
        val cursor = CursorMode().apply {
            start(at(5f, 0))
            move(listOf(at(2f, 100, row)))
        }
        same(cursor.direction(), -1, "A finger on letter row $row must still steer the cursor")
        close(cursor.speed(100), cursorFrom(5f, 2f).speed(100), "A finger on letter row $row must get the same speed as on the bottom row")
    }
    // The finger moved towards Space from where it landed, and is still on the same side of Space.
    same(cursorFrom(1f, 3f).direction(), -1, "Left of Space must move left, also if the finger went right from where it landed")
    same(cursorFrom(9f, 7f).direction(), 1, "Right of Space must move right, also if the finger went left from where it landed")
    same(cursorFrom(2f, 8f).direction(), 1, "The side of Space decides, wherever the finger landed")
    same(cursorFrom(8f, 2f).direction(), -1, "The side of Space decides, wherever the finger landed")
}

private fun speedIsTheSameOnBothSides() {
    for (lean in listOf(.1f, .7f, 1.4f, 2.3f, 3.1f)) {
        val left = cursorFrom(5f, CursorMode.DEAD_LEFT - lean).speed(100)
        close(left, cursorFrom(5f, CursorMode.DEAD_RIGHT + lean).speed(100), "Leaning $lean past either end of the dead zone must give the same speed")
        close(left, cursorFrom(2f, CursorMode.DEAD_LEFT - lean).speed(100), "The same position must give the same speed wherever the finger landed")
    }
}

private fun speedIsSlowNextToSpace() {
    val leans = listOf(.05f, .4f, .8f, 1.2f, 1.6f, 2.3f, 2.8f)
    val speeds = leans.map { cursorFrom(5f, CursorMode.DEAD_LEFT - it).speed(100) }
    same(speeds[0] <= 1.6f, true, "Just past Space the cursor must creep, got ${speeds[0]}")
    same(speeds[2] <= 3.1f, true, "Most of the key beside Space must be slow, got ${speeds[2]}")
    for (i in 1 until speeds.size) same(speeds[i] > speeds[i - 1], true, "Each lean must be quicker than the one before: $speeds")
    same(speeds.last() > speeds[0] * 10, true, "Near the edge must be far quicker than next to Space: $speeds")
}

/** Real drags reached column 0.65 on the left and column 9.4 on the right, so full speed must be reachable there. */
private fun holdingAtTheEdgeBuildsUp() {
    for (edge in listOf(.65f, 9.4f)) same(cursorFrom(5f, edge).speed(1_000) >= 27.9f, true, "Column $edge must reach the top speed")
    val cursor = cursorFrom(5f, .65f)
    val start = cursor.speed(1_000)
    close(start, 28f, "Reaching the edge must start at the top of the curve")
    same(cursor.speed(1_500) > start, true, "Holding at the edge must build up")
    close(cursor.speed(2_000), 52f, "Holding at the edge must reach full speed")
    cursor.move(listOf(at(5f, 2_100)))
    same(cursor.speed(2_100), 0f, "Back on Space the speed must be zero")
    close(cursorFrom(5f, .65f).speed(5_000), 28f, "Coming back to the edge must start the build-up again")
}

private fun slipCarriesOnFromWhereItLands() {
    val cursor = cursorFrom(5f, 2f)
    same(cursor.direction(), -1, "The finger is left of Space")
    cursor.lift()
    same(cursor.direction(), 0, "A lifted finger must not move the cursor")
    same(cursor.resume(at(8f, 200)), true, "A finger that comes back must carry on")
    same(cursor.direction(), 1, "After a slip, the position where it lands must decide")
}

private const val SLIP = 90L
private const val END_ROW = 3.5f
/** On the bottom row, above the zone that counts as the bottom edge of the touchpad. */
private const val ABOVE_BOTTOM_ROW = 3.3f

/** A cursor whose finger leaned to [column] and lifted at [time], on [row]. */
private fun liftedAt(column: Float, time: Long, row: Float = END_ROW) = CursorMode().apply {
    start(at(5f, 0))
    move(listOf(at(column, time, row)))
    lift()
}

private fun slipCarriesOnAnywhereInTime() {
    val cursor = liftedAt(2f, 1_000, ABOVE_BOTTOM_ROW)
    same(cursor.holdMillis(SLIP), SLIP, "Away from the ends of the touchpad, the wait must be the slip recovery period")
    same(cursor.resume(at(7f, 1_080, END_ROW), SLIP), true, "A finger within the slip recovery period must carry on anywhere")
    same(cursor.direction(), 1, "The place where it lands must decide")
}

private fun runningOffTheEndCarriesOn() {
    for (edge in listOf(9.4f, .65f)) {
        val cursor = liftedAt(edge, 1_000)
        same(cursor.holdMillis(SLIP), 450L, "At column $edge the keyboard must wait for the finger to come back")
        val landed = edge + if (edge > 5) -.3f else .3f
        same(cursor.resume(at(landed, 1_350, END_ROW), SLIP), true, "A finger that runs off column $edge and comes back near it must carry on")
        same(cursor.active, true, "The cursor must keep following it")
        same(cursor.direction(), if (edge > 5) 1 else -1, "It must carry on in the same direction")
    }
}

private fun runningOffTheEndMustComeBackNearby() {
    val cursor = liftedAt(9.4f, 1_000)
    // The touchpad reports one point, so a second finger shows up as a touch somewhere else while the first has lifted.
    same(cursor.resume(at(5.5f, 1_250, END_ROW), SLIP), false, "A touch far away must be another finger or the next gesture, not the same drag")
    same(cursor.active, false, "The drag must not carry on for a second finger")
    val second = liftedAt(9.4f, 1_000)
    same(second.resume(at(7.9f, 1_200, END_ROW), SLIP), false, "A touch more than a key away must be a new touch")
    val near = liftedAt(9.4f, 1_000)
    same(near.resume(at(8.5f, 1_200, END_ROW), SLIP), true, "A touch within a key must carry on")
    val row = liftedAt(9.4f, 1_000)
    same(row.resume(at(9.3f, 1_200, 2.3f), SLIP), false, "A touch on another row must be a new touch")
}

private fun runningOffTheEndMustComeBackInTime() {
    same(liftedAt(9.4f, 1_000).resume(at(9.3f, 1_450, END_ROW), SLIP), true, "A finger back within the wait must carry on")
    same(liftedAt(9.4f, 1_000).resume(at(9.3f, 1_451, END_ROW), SLIP), false, "A finger back after the wait must be a new touch")
}

private fun awayFromTheEndsOnlyASlipCounts() {
    val cursor = liftedAt(8f, 1_000, ABOVE_BOTTOM_ROW)
    same(cursor.holdMillis(SLIP), SLIP, "Away from the ends the wait must be only the slip recovery period")
    same(cursor.resume(at(8.1f, 1_200, END_ROW), SLIP), false, "After the slip recovery period, a touch away from the ends must be a new touch")
}

/** The gaps and return points of the three real drags that ran off the end of the touchpad and came back. */
private fun dropoutsFromTheLogResume() {
    for ((gap, landed, row) in listOf(Triple(314L, 9.21f, .77f * 4), Triple(323L, 9.27f, .82f * 4), Triple(390L, 9.35f, .81f * 4))) {
        val cursor = liftedAt(9.39f, 1_000)
        same(cursor.resume(at(landed, 1_000 + gap, row), SLIP), true, "A real drop of $gap ms must carry on")
    }
}

private fun wordDragRunsOffTheEndToo() {
    val cursor = CursorMode().apply {
        start(at(5f, 0), words = true)
        move(listOf(at(9.4f, 1_000, END_ROW)))
        lift()
    }
    same(cursor.resume(at(9.3f, 1_300, END_ROW), SLIP), true, "A word drag must carry on after it runs off the end")
    same(cursor.words, true, "It must stay a word drag")
}

private const val BOTTOM_ROW_EDGE = 3.54f

/** A cursor whose finger leaned to [column] and lifted at [row]. The touchpad reports its bottom edge as row 3.54. */
private fun liftedLow(column: Float, row: Float = BOTTOM_ROW_EDGE, time: Long = 1_000) = CursorMode().apply {
    start(at(5f, 0))
    move(listOf(at(column, time, row)))
    lift()
}

private fun runningOffTheBottomCarriesOn() {
    for (column in listOf(2f, 3.3f, 6.7f, 8f)) {
        val cursor = liftedLow(column)
        same(cursor.holdMillis(SLIP), 450L, "A lift at the bottom edge past Space, at column $column, must wait for the finger to come back")
        same(cursor.resume(at(column + .3f, 1_300, 3.5f), SLIP), true, "A finger that runs off the bottom at column $column and comes back near it must carry on")
        same(cursor.active, true, "The cursor must keep following it")
    }
}

/** A finger on Space moves nothing, and the next gesture lands there, so a lift on Space gets only the slip recovery period. */
private fun runningOffTheBottomOnSpaceIsOnlyASlip() {
    for (column in listOf(3.9f, 5.3f, 6.2f)) {
        val cursor = liftedLow(column)
        same(cursor.holdMillis(SLIP), SLIP, "A lift at the bottom edge on Space, at column $column, must wait only the slip recovery period")
        same(cursor.resume(at(column + .1f, 1_300, 3.5f), SLIP), false, "After the slip recovery period, a touch on Space must be a new touch")
    }
    same(liftedLow(5.3f).resume(at(5.4f, 1_060, 3.5f), SLIP), true, "A slip on Space must still carry on")
}

private fun runningOffTheBottomMustComeBackNearby() {
    val cursor = liftedLow(8f)
    same(cursor.resume(at(5.5f, 1_250, 3.5f), SLIP), false, "A touch far away must be another finger or the next gesture, not the same drag")
    same(cursor.active, false, "The drag must not carry on for a second finger")
    same(liftedLow(8f).resume(at(6.9f, 1_200, 3.5f), SLIP), false, "A touch more than a key away must be a new touch")
    same(liftedLow(8f).resume(at(7.2f, 1_200, 3.5f), SLIP), true, "A touch within a key must carry on")
    same(liftedLow(8f).resume(at(8f, 1_200, 3.54f - 1.1f), SLIP), false, "A touch on another row must be a new touch")
}

private fun runningOffTheBottomMustComeBackInTime() {
    same(liftedLow(8f).resume(at(7.9f, 1_450, 3.5f), SLIP), true, "A finger back within the wait must carry on")
    same(liftedLow(8f).resume(at(7.9f, 1_451, 3.5f), SLIP), false, "A finger back after the wait must be a new touch")
}

private fun higherLiftsOnlySlip() {
    same(liftedLow(8f, row = 3.4f).holdMillis(SLIP), SLIP, "A lift above the bottom edge must wait only the slip recovery period")
    same(liftedLow(8f, row = 3.45f).holdMillis(SLIP), 450L, "A lift at the zone's top must wait for the finger to come back")
}

/** The bottom corners count as running off an end already, so the same wait applies there. Real gaps were 314 and 390 ms. */
private fun bottomCornerCarriesOn() {
    for (edge in listOf(.68f, 9.39f)) {
        val cursor = liftedLow(edge)
        same(cursor.holdMillis(SLIP), 450L, "The corner at column $edge must wait for the finger to come back")
        val landed = edge + if (edge > 5) -.2f else .2f
        same(cursor.resume(at(landed, 1_390, 3.27f), SLIP), true, "A finger back at the corner at column $edge must carry on")
    }
}

/** New gestures land on Space, so the next double tap after a lift at the bottom past Space must stay a new gesture. */
private fun nextGestureAfterABottomLiftStaysNew() {
    val cursor = liftedLow(7.45f, row = 3.5f)
    same(cursor.resume(at(5.22f, 1_324, 3.54f), SLIP), false, "A real next touch at 2.23 keys away must not carry the drag on")
    same(cursor.lifted, true, "The drag has only lost that touch, and it ends when the wait does")
    val near = liftedLow(6.58f, row = 3.51f)
    same(near.resume(at(5.64f, 1_710, 3.54f), SLIP), false, "A real next touch after the wait must not carry the drag on")
}

private fun dragCanStartLate() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN + .1f, landed + 300))
    pad.move(at(COLUMN - .1f, landed + 900))
    same(pad.started, null, "Lingering must not start the cursor")
    pad.move(at(COLUMN + .6f, landed + 1_200))
    same(pad.started, at(COLUMN, landed), "A drag that begins after a pause must still start the cursor")
}

private fun singleTapDoesNothing() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, FIRST_MILLIS)
    same(pad.tapped, false, "One tap must not finish a double tap")
    same(pad.gesture.confirm(), false, "One tap must not select")
    same(pad.started, null, "One tap must not start the cursor")
}

private fun slowFirstTouchDoesNothing() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, 131)
    pad.down(at(COLUMN, 1_131 + GAP_MILLIS))
    pad.up(1_131 + GAP_MILLIS + 90)
    same(pad.selects(), false, "A slow first touch must not count")
}

private fun firstTouchThatMovesDoesNothing() {
    val pad = Pad()
    pad.down(at(COLUMN, 1_000))
    pad.move(at(COLUMN + .35f, 1_040))
    pad.up(1_060)
    pad.tap(COLUMN, 1_060 + GAP_MILLIS, 90)
    same(pad.selects(), false, "A first touch that moved is not a tap")
}

private fun tooLongAGapDoesNothing() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, FIRST_MILLIS)
    pad.tap(COLUMN, 1_000 + FIRST_MILLIS + 151, 90)
    same(pad.selects(), false, "A long gap must not count")
}

private fun tooShortAGapDoesNothing() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, FIRST_MILLIS)
    pad.tap(COLUMN, 1_000 + FIRST_MILLIS + 20, 90)
    same(pad.selects(), false, "A touch this soon is the finger flickering")
}

private fun tooFarApartDoesNothing() {
    val pad = Pad()
    val landed = pad.tapThenLand(COLUMN + 1.1f)
    pad.up(landed + 90)
    same(pad.selects(), false, "Taps more than a key apart must not count")
    val near = Pad()
    val close = near.tapThenLand(COLUMN + .9f)
    near.up(close + 90)
    same(near.selects(), true, "Taps within a key must count")
}

private fun heldSecondTouchDoesNothing() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN + .1f, landed + 800))
    pad.up(landed + 2_000)
    same(pad.selects(), false, "A second touch that is held must not select")
    same(pad.started, null, "A second touch that is held must not start the cursor")
}

private fun slowSecondTapDoesNothing() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.up(landed + 201)
    same(pad.selects(), false, "A slow second tap must not select")
}

private fun swipeUpStartsTheCursor() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN, landed + 20, ROW - .4f))
    same(pad.started, null, "A short movement up must not start the cursor yet")
    pad.move(at(COLUMN + .1f, landed + 40, ROW - .7f))
    same(pad.started, at(COLUMN, landed), "A second touch that goes up must start the cursor")
    same(pad.words, false, "A second touch that goes up must move the cursor and not select words")
    same(pad.selects(), false, "A second touch that goes up must not also select one word")
}

private fun diagonalDragDoesNothing() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN + .55f, landed + 100, ROW - .35f))
    same(pad.started, null, "A drag that isn't mostly sideways must not start the cursor")
}

private fun driftUpThenSidewaysStarts() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN, landed + 100, ROW - .45f))
    same(pad.started, null, "A small drift up must not start the cursor")
    pad.move(at(COLUMN + .5f, landed + 200, ROW - .35f), at(COLUMN + 1f, landed + 300, ROW - .25f))
    same(pad.started, at(COLUMN, landed), "A finger that drifted up a little and then went sideways must start the cursor")
}

private fun secondFingerJumpDoesNothing() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    // The touchpad reports one point, which flips to where a second finger lands.
    pad.move(at(COLUMN + 3f, landed + 10))
    same(pad.started, null, "A sudden jump is a second finger, so it must not start the cursor")
    pad.move(at(COLUMN + 3.3f, landed + 20))
    same(pad.started, null, "A touch that jumped must not start the cursor afterwards")
}

private fun keyDuringTheSecondTouchCallsItOff() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.key(SPACE, landed + 40)
    pad.move(at(COLUMN + 1f, landed + 100))
    same(pad.started, null, "A key press during the second touch must call off the drag")
    pad.up(landed + 120)
    same(pad.selects(), false, "A key press during the second touch must call off the double tap")
}

private fun otherRowsDoNothing() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, FIRST_MILLIS, row = 2.5f)
    pad.tap(COLUMN, 1_140, 90, row = 2.5f)
    same(pad.selects(), false, "Double taps on the letters must not count")
}

private fun secondTouchOnAnotherRowDoesNothing() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, FIRST_MILLIS)
    pad.tap(COLUMN, 1_140, 90, row = 2.5f)
    same(pad.selects(), false, "Both taps must be on the bottom row")
}

private fun typingDoesNothing() {
    val pad = Pad()
    // The finger lands on Space between key presses while typing steadily.
    pad.key(KEY, 1_000)
    pad.key(KEY, 1_250)
    pad.tap(COLUMN, 1_400, FIRST_MILLIS)
    pad.tap(COLUMN, 1_400 + FIRST_MILLIS + GAP_MILLIS, 90)
    same(pad.selects(), false, "Taps in the pause after typing must not count")
    pad.key(KEY, 2_000)
    pad.key(KEY, 2_250)
    pad.tap(COLUMN, 2_300, FIRST_MILLIS)
    pad.down(at(COLUMN, 2_300 + FIRST_MILLIS + GAP_MILLIS))
    pad.move(at(COLUMN + 1f, 2_600))
    same(pad.started, null, "A drag in the pause after typing must not start the cursor")
}

private fun touchSoonAfterAKeyDoesNothing() {
    val pad = Pad()
    // Past the keyboard's own pause after one key, but still within the gesture's.
    pad.key(KEY, 1_000)
    pad.tap(COLUMN, 1_400, FIRST_MILLIS)
    pad.tap(COLUMN, 1_400 + FIRST_MILLIS + GAP_MILLIS, 90)
    same(pad.selects(), false, "A double tap so soon after a key press must not count")
    val later = Pad()
    later.key(KEY, 1_000)
    later.tap(COLUMN, 1_510, FIRST_MILLIS)
    later.tap(COLUMN, 1_510 + FIRST_MILLIS + GAP_MILLIS, 90)
    same(later.selects(), true, "A double tap after the pause must count")
}

private fun keyBetweenTheTapsCallsItOff() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, FIRST_MILLIS)
    pad.gesture.cancel(1_100)
    pad.tap(COLUMN, 1_140, 90)
    same(pad.selects(), false, "A key press between the taps must call it off")
}

private fun keyAfterTheTapsCallsItOff() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.up(landed + 90)
    pad.gesture.cancel(landed + 150)
    same(pad.selects(), false, "A key press just after the taps must call it off")
}

private fun pushingSpaceTwiceDoesNothing() {
    val pad = Pad()
    // A push reports a lift, and the key press can arrive before or after that lift.
    pad.down(at(COLUMN, 1_000))
    pad.key(SPACE, 1_040)
    pad.up(1_045)
    pad.down(at(COLUMN, 1_160))
    pad.up(1_190)
    pad.key(SPACE, 1_195)
    same(pad.selects(), false, "Pushing Space two times must only type, for the full stop")
    same(pad.started, null, "Pushing Space two times must not start the cursor")
}

private fun thirdTouchCallsOffTheDoubleTap() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.up(landed + 90)
    pad.down(at(COLUMN, landed + 150))
    same(pad.gesture.confirm(), false, "A third touch straight after must not leave a double tap")
    pad.up(landed + 200)
    same(pad.gesture.confirm(), false, "A third touch must not start a new double tap")
}

private fun restingFingerSeriesDoesNothing() {
    val pad = Pad()
    var time = 1_000L
    // A resting finger reported again and again as short touches at the same place. Each lands before the wait ends.
    repeat(6) {
        pad.tap(COLUMN, time, 40)
        time += 40 + 60
    }
    same(pad.gesture.confirm(), false, "A series of short touches must not select")
    // Two touches right after another touch look like a double tap, but the first of them didn't come alone.
    val late = Pad()
    late.tap(COLUMN, 1_000, 40)
    late.tap(COLUMN, 1_040 + 400, 40)
    late.tap(COLUMN, 1_480 + 60, 40)
    late.tap(COLUMN, 1_580 + 60, 40)
    same(late.tapped, false, "Three touches in a row must not end in a double tap")
}

private fun doubleTapCountsOnce() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.up(landed + 90)
    same(pad.selects(), true, "The double tap must select")
    same(pad.gesture.confirm(), false, "One double tap must select only once")
    // A tap straight after the selection, under the 150 ms wait, is too soon to start another one.
    pad.tap(COLUMN, landed + 90 + 140, FIRST_MILLIS)
    pad.tap(COLUMN, landed + 90 + 140 + FIRST_MILLIS + GAP_MILLIS, 90)
    same(pad.selects(), false, "A tap straight after a double tap must not be the first tap of another")
}

private fun tapKeyWaitsOutTheWindow() {
    val pad = Pad()
    pad.tap(COLUMN, 1_000, FIRST_MILLIS)
    val lifted = 1_000 + FIRST_MILLIS
    same(pad.gesture.deciding(lifted + 30), true, "A tap must wait while a second touch can still land")
    same(pad.gesture.deciding(lifted + 150), false, "A tap must not wait after the gap has passed")
}

private fun tapKeyWaitsForTheSecondTouch() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    same(pad.gesture.deciding(landed + 5_000), true, "A tap must wait while the second touch is undecided")
    pad.up(landed + 5_000)
    same(pad.gesture.deciding(landed + 5_001), false, "A held second touch that did nothing must free the tap")
}

private fun tapKeyIsFreedByAWordSwipe() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN, landed + 50, ROW - 1f))
    same(pad.gesture.deciding(landed + 50), false, "A second touch that became a word swipe must free the tap")
}

/** Real attempts started about 200 ms after the last drag lifted, so a finished drag must leave no pause of its own. */
private fun repeatedDragsKeepWorking() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN + 1f, landed + 300))
    same(pad.started != null, true, "The first drag must start the cursor")
    val lifted = landed + 900
    pad.gesture.up(emptyList(), lifted)
    pad.started = null
    pad.clock = lifted + 210
    val again = pad.tapThenLand()
    pad.move(at(COLUMN + 1f, again + 300))
    same(pad.started != null, true, "A drag straight after another must start the cursor")
}

private fun range(text: String, start: Int, end: Int = start) = WordSelection.at(text, start, end)

/** The text between a selection's two ends, for messages that are easy to read. */
private fun picked(text: String, selection: Pair<Int, Int>?) = selection?.let { text.substring(it.first, it.second) }

private fun wordSelectionTakesATrailingSpace() {
    same(picked("testing ", range("testing ", 8)), "testing ", "A cursor after one space must take the word and the space")
    same(picked("one testing ", range("one testing ", 12)), "testing ", "Only the last word and its space must be taken")
    same(picked("testing  more", range("testing  more", 8)), "testing ", "Text after the cursor must not change this")
}

private fun wordSelectionFindsTheWord() {
    same(picked("testing", range("testing", 3)), "testing", "Inside a word must take the word")
    same(picked("testing", range("testing", 7)), "testing", "Just after a word must take the word")
    same(picked("testing", range("testing", 0)), "testing", "Just before a word must take the word")
    same(picked("one two", range("one two", 4)), "two", "A cursor that touches a word must take that word, not the one before the space")
    same(picked("don't stop", range("don't stop", 2)), "don't", "An apostrophe must stay inside the word")
    same(picked("one two", range("one two", 1, 2)), "one", "A selection must grow to the whole word")
}

private fun wordSelectionDoesNothingBetweenWords() {
    same(range("", 0), null, "Empty text has no word")
    same(range(" ", 1), null, "A space with no word before it has no word")
    same(range("testing  ", 9), null, "After two spaces there is no word at the cursor")
    same(range("testing, ", 9), null, "A space after punctuation has no word at the cursor")
    same(range("testing\n", 8), null, "The next line has no word at the cursor")
}

private fun extendGrowsWordByWord() {
    val text = "one two three four"
    var selection = 4 to 7
    fun step(direction: Int) { selection = WordSelection.extend(text, selection.first, selection.second, 4, 7, direction) }
    step(1); same(picked(text, selection), "two three", "Right must take the next word")
    step(1); same(picked(text, selection), "two three four", "Right again must take one more")
    step(1); same(picked(text, selection), "two three four", "Right at the end must not change it")
}

private fun extendGivesBackBeforeGrowingTheOtherWay() {
    val text = "one two three four"
    var selection = 4 to 18
    fun step(direction: Int) { selection = WordSelection.extend(text, selection.first, selection.second, 4, 7, direction) }
    step(-1); same(picked(text, selection), "two three", "Left must give back the last word first")
    step(-1); same(picked(text, selection), "two", "Left must give back down to the first word")
    step(-1); same(picked(text, selection), "one two", "Left must then grow to the left")
    step(-1); same(picked(text, selection), "one two", "Left at the start must not change it")
    step(1); same(picked(text, selection), "two", "Right must give back the word on the left first")
    step(1); same(picked(text, selection), "two three", "Right must then grow to the right")
}

private fun extendSkipsPunctuation() {
    val text = "Hello, world. Next"
    same(picked(text, WordSelection.extend(text, 0, 5, 0, 5, 1)), "Hello, world", "Punctuation between words must be crossed")
    same(picked(text, WordSelection.extend(text, 0, 12, 0, 5, 1)), "Hello, world. Next", "Each step must end at the end of a word")
    same(picked(text, WordSelection.extend(text, 7, 12, 7, 12, -1)), "Hello, world", "Going left must end at the start of a word")
    val last = "Hello."
    same(WordSelection.extend(last, 0, 5, 0, 5, 1), 0 to 5, "Punctuation with no word after it must not be taken")
}

private fun extendKeepsATrailingSpaceAnchor() {
    val text = "one two three"
    var selection = 4 to 8
    fun step(direction: Int) { selection = WordSelection.extend(text, selection.first, selection.second, 4, 8, direction) }
    step(1); same(picked(text, selection), "two three", "Right must take the next word")
    step(-1); same(picked(text, selection), "two ", "Giving back must stop at the word and its space")
    step(-1); same(picked(text, selection), "one two ", "Left must grow to the left and keep the space")
}

private fun extendStartsFromACursorBetweenWords() {
    val text = "one  two"
    same(picked(text, WordSelection.extend(text, 4, 4, 4, 4, 1)), " two", "A word drag between words must take the next word")
    same(picked(text, WordSelection.extend(text, 4, 4, 4, 4, -1)), "one ", "A word drag between words must take the word before")
}

private fun thirdTouchDragSelectsWords() {
    for (way in listOf(-1f, 1f)) {
        val pad = Pad()
        val landed = pad.twoTapsThenLand()
        pad.move(at(COLUMN + .3f * way, landed + 100))
        same(pad.started, null, "A short movement must not start a word drag")
        pad.move(at(COLUMN + .6f * way, landed + 200))
        same(pad.started != null, true, "A third touch dragged sideways must start a word drag, way $way")
        same(pad.words, true, "A third touch dragged sideways must select words, way $way")
        same(pad.selects(), false, "A word drag must not also select one word by double tap")
    }
}

private fun thirdTouchDragStartsFromWhereItLanded() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand(6f)
    pad.move(at(6.6f, landed + 200))
    same(pad.started, at(6f, landed), "The drag must start from where the third touch landed")
}

private fun secondTouchDragIsNotAWordDrag() {
    val pad = Pad()
    val landed = pad.tapThenLand()
    pad.move(at(COLUMN + 1f, landed + 200))
    same(pad.started != null, true, "A second touch dragged sideways must start the cursor")
    same(pad.words, false, "A second touch dragged sideways must move the cursor, not select words")
}

private fun wordCursor(position: Float) = CursorMode().apply {
    start(at(5f, 0), words = true)
    move(listOf(at(position, 100)))
}

private fun wordDragUsesTheSameZones() {
    same(wordCursor(5.9f).words, true, "A word drag must say so")
    same(wordCursor(5.9f).direction(), 0, "On Space a word drag must not extend")
    same(wordCursor(5.9f).speed(100), 0f, "On Space a word drag must not extend")
    same(wordCursor(3f).direction(), -1, "Left of Space must extend to the left")
    same(wordCursor(7f).direction(), 1, "Right of Space must extend to the right")
    val cursor = wordCursor(2f)
    cursor.lift()
    same(cursor.resume(at(8f, 200)), true, "A word drag must survive a slip")
    same(cursor.words, true, "A word drag must stay a word drag after a slip")
    cursor.end()
    same(cursor.words, false, "Ending must clear the word drag")
}

private fun wordSpeedStaysCountable() {
    val near = wordCursor(3.55f).speed(100)
    same(near in 1f..1.5f, true, "Next to Space about one word a second must be selected, got $near")
    val far = wordCursor(.65f).speed(100)
    same(far in 4f..6f, true, "Near the edge a word drag must be quicker but countable, got $far")
    same(far < cursorFrom(5f, .65f).speed(100), true, "A word drag must take fewer steps than letters")
}

/** The owner changed this (2026-11-10): a triple tap with no drag now picks the word, after the wait for a fourth touch. */
private fun tripleTapWithoutADragDoesNothing() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    same(pad.gesture.confirm(), false, "A third touch must call off the waiting double tap")
    pad.up(landed + 60)
    same(pad.tapped, false, "A third tap must not finish a double tap")
    same(pad.gesture.confirm(), false, "A triple tap is not a double tap's selection")
    same(pad.started, null, "A triple tap with no drag must not start a drag")
    same(pad.gesture.deciding(landed + 61), true, "A triple tap holds the tap key while a fourth touch may still call it off")
    pad.tap(COLUMN, landed + 60 + 80, FIRST_MILLIS)
    same(pad.gesture.confirmTriple(), false, "A fourth touch calls the triple tap off")
    pad.tap(COLUMN, landed + 60 + 80 + FIRST_MILLIS + GAP_MILLIS, 90)
    same(pad.selects(), false, "A tap straight after a triple tap must not start another gesture")
}

private fun thirdTouchThatIsHeldDoesNothing() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    pad.move(at(COLUMN + .1f, landed + 800))
    pad.up(landed + 2_000)
    same(pad.started, null, "A third touch that is held must not start a drag")
    same(pad.selects(), false, "A third touch that is held must not select")
}

private fun thirdTouchTimingMustMatch() {
    val late = Pad()
    val lateLanded = late.twoTapsThenLand(gap = 201)
    late.move(at(COLUMN + 1f, lateLanded + 200))
    same(late.started, null, "A third touch after the longest gap must not start a word drag")
    // The owner's recording had real drags 153 and 173 ms after their taps, so a touch that drags may come later.
    val slower = Pad()
    val slowerLanded = slower.twoTapsThenLand(gap = 180)
    slower.move(at(COLUMN + 1f, slowerLanded + 200))
    same(slower.words, true, "A third touch that drags may come up to 200 ms after the taps")
    val soon = Pad()
    val soonLanded = soon.twoTapsThenLand(gap = 20)
    soon.move(at(COLUMN + 1f, soonLanded + 200))
    same(soon.started, null, "A third touch this soon is the finger flickering")
    val edge = Pad()
    val edgeLanded = edge.twoTapsThenLand(gap = 150)
    edge.move(at(COLUMN + 1f, edgeLanded + 200))
    same(edge.words, true, "A third touch at the longest gap must count")
}

private fun thirdTouchMustBeClose() {
    val far = Pad()
    val farLanded = far.twoTapsThenLand(COLUMN + 1.1f)
    far.move(at(COLUMN + 2f, farLanded + 200))
    same(far.started, null, "A third touch more than a key away must not count")
    val near = Pad()
    val nearLanded = near.twoTapsThenLand(COLUMN + .9f)
    near.move(at(COLUMN + 1.6f, nearLanded + 200))
    same(near.words, true, "A third touch within a key must count")
}

private fun slowSecondTapHasNoThirdTouch() {
    val pad = Pad()
    val second = pad.tapThenLand()
    pad.up(second + 201)
    val landed = second + 201 + GAP_MILLIS
    pad.down(at(COLUMN, landed))
    pad.move(at(COLUMN + 1f, landed + 200))
    same(pad.started, null, "After a slow second tap a third touch must not start a word drag")
}

private fun thirdTouchSwipeUpSelectsWords() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    pad.move(at(COLUMN, landed + 20, ROW - .3f))
    same(pad.started, null, "A short movement up must not start a word drag yet")
    pad.move(at(COLUMN - .1f, landed + 40, ROW - 1f))
    same(pad.started, at(COLUMN, landed), "A third touch that goes up must start a word drag")
    same(pad.words, true, "A third touch that goes up must select words")
}

private fun thirdTouchJumpDoesNothing() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    pad.move(at(COLUMN + 3f, landed + 10))
    pad.move(at(COLUMN + 3.3f, landed + 20))
    same(pad.started, null, "A sudden jump is a second finger, so it must not start a word drag")
}

private fun thirdTouchThatIsTooDiagonalDoesNothing() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    pad.move(at(COLUMN + .55f, landed + 100, ROW - .35f))
    same(pad.started, null, "A drag that isn't mostly sideways must not start a word drag")
}

private fun keyDuringTheThirdTouchCallsItOff() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    pad.key(SPACE, landed + 40)
    pad.move(at(COLUMN + 1f, landed + 100))
    same(pad.started, null, "A key press during the third touch must call off the word drag")
}

private fun restingFingerSeriesNeverDrags() {
    val pad = Pad()
    var time = 1_000L
    // Short touches at nearly the same place, each with a small wobble, for longer than any gesture lasts.
    repeat(8) { round ->
        pad.down(at(COLUMN, time))
        pad.move(at(COLUMN + (if (round % 2 == 0) .15f else -.15f), time + 20))
        pad.up(time + 40)
        time += 40 + 60
    }
    same(pad.started, null, "A resting finger's series must not start a drag")
    same(pad.gesture.confirm(), false, "A resting finger's series must not select")
}

private fun typingNeverStartsAWordDrag() {
    val pad = Pad()
    pad.key(KEY, 1_000)
    pad.key(KEY, 1_250)
    pad.clock = 1_400
    val landed = pad.twoTapsThenLand()
    pad.move(at(COLUMN + 1f, landed + 200))
    same(pad.started, null, "Three touches in the pause after typing must not start a word drag")
    val pushed = Pad()
    // A push reports a lift, and each press calls the gesture off.
    pushed.down(at(COLUMN, 1_000))
    pushed.key(SPACE, 1_040)
    pushed.up(1_045)
    pushed.down(at(COLUMN, 1_160))
    pushed.key(SPACE, 1_190)
    pushed.up(1_195)
    pushed.down(at(COLUMN, 1_280))
    pushed.move(at(COLUMN + 1f, 1_380))
    same(pushed.started, null, "Pushing Space three times must only type")
}

private fun tapKeyWaitsForTheThirdTouch() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    same(pad.gesture.deciding(landed + 5_000), true, "A tap must wait while the third touch is undecided")
    pad.up(landed + 5_000)
    same(pad.gesture.deciding(landed + 5_001), false, "A held third touch that did nothing must free the tap")
}

/** The touchpad stops halfway down Space, so the taps may land just above it, over V and B. */
private const val ABOVE_ROW = 2.8f

private fun tapsJustAboveSpaceSteerWithASidewaysDrag() {
    val pad = Pad()
    pad.tap(COLUMN - .3f, 1_000, FIRST_MILLIS, row = ABOVE_ROW)
    val landed = 1_000 + FIRST_MILLIS + GAP_MILLIS
    pad.down(at(COLUMN - .3f, landed, ABOVE_ROW))
    pad.move(*path(COLUMN - .3f, ABOVE_ROW, COLUMN - 1.5f, ABOVE_ROW - .3f, landed))
    same(pad.words, false, "A tap just above Space, then a sideways drag, steers")
    same(pad.started != null, true, "The drag above Space should start the cursor")
}

private fun aboveSpaceADragUpIsAWord() {
    val pad = Pad()
    pad.tap(COLUMN - .3f, 1_000, FIRST_MILLIS, row = ABOVE_ROW)
    val landed = 1_000 + FIRST_MILLIS + GAP_MILLIS
    pad.down(at(COLUMN - .3f, landed, ABOVE_ROW))
    pad.move(*path(COLUMN - .3f, ABOVE_ROW, COLUMN, ABOVE_ROW - 1.6f, landed))
    same(pad.started, null, "Above Space a drag up starts a word, not the cursor")
}

private fun aboveSpaceTwoTapsNeverSelectAWord() {
    val pad = Pad()
    pad.tap(COLUMN - .3f, 1_000, FIRST_MILLIS, row = ABOVE_ROW)
    pad.tap(COLUMN - .3f, 1_000 + FIRST_MILLIS + GAP_MILLIS, 90, row = ABOVE_ROW)
    same(pad.selects(), false, "Two quick taps on V or B must never select a word")
}

/** A tap at [column] and [row], then a touch there that slides a key and a bit sideways. */
private fun steersFrom(column: Float, row: Float): Boolean {
    val pad = Pad()
    pad.tap(column, 1_000, FIRST_MILLIS, row = row)
    val landed = 1_000 + FIRST_MILLIS + GAP_MILLIS
    pad.down(at(column, landed, row))
    val to = if (column > 5f) column - 1.2f else column + 1.2f
    pad.move(*path(column, row, to, row, landed))
    return pad.started != null
}

private fun aboveSpaceOnlyAsWideAsSpace() {
    same(steersFrom(3.7f, ABOVE_ROW), true, "The zone is as wide as Space, so it takes the edge of C next to V")
    same(steersFrom(6.3f, ABOVE_ROW), true, "The zone is as wide as Space, so it takes the edge of N next to B")
    // Only as wide as Space now (owner, 2026-11-12): the outer parts of C and N type, as Shift and ▦ do below them.
    same(steersFrom(3.1f, ABOVE_ROW), false, "The outer part of C, past Space's edge, keeps typing")
    same(steersFrom(6.9f, ABOVE_ROW), false, "and so does N's")
    same(steersFrom(2.9f, ABOVE_ROW), false, "X, just left of C, keeps typing")
    same(steersFrom(7.1f, ABOVE_ROW), false, "M, just right of N, keeps typing")
    same(steersFrom(2.5f, ABOVE_ROW), false, "X keeps typing")
    same(steersFrom(7.5f, ABOVE_ROW), false, "M keeps typing")
}

/** The owner moved the top of the zone to the top of the C V B N row (2026-11-11). */
private fun aboveSpaceTheWholeBottomLetterRow() {
    same(steersFrom(5f, ABOVE_ROW), true, "The lower half of B takes a tap")
    same(steersFrom(5f, 2.4f), true, "The upper half of V and B takes a tap too")
    same(steersFrom(5f, 2.05f), true, "up to the top of the row")
    same(steersFrom(5f, 1.95f), false, "The row above never takes the taps")
    same(steersFrom(5f, 1.5f), false, "nor anywhere on it")
}

private fun aWordFromVWithoutTapsStaysAWord() {
    val pad = Pad()
    pad.down(at(COLUMN - .3f, 1_000, ABOVE_ROW))
    pad.move(*path(COLUMN - .3f, ABOVE_ROW, COLUMN - 1.5f, ABOVE_ROW, 1_000), *path(COLUMN - 1.5f, ABOVE_ROW, COLUMN - 2f, 1.5f, 1_100))
    same(pad.started, null, "A swipe from V or B with no taps before it types a word")
}

/** A finger's path from one place to another in steps of a fifth of a key, 10 ms apart, after [from] ms. */
private fun path(column: Float, row: Float, toColumn: Float, toRow: Float, from: Long): Array<Sample> {
    val steps = 8
    return Array(steps) { i ->
        val t = (i + 1f) / steps
        at(column + (toColumn - column) * t, from + 10L * (i + 1), row + (toRow - row) * t)
    }
}

/** Selecting starts from the zone above Space too: two taps there, then a third touch that slides sideways. */
private fun tapsJustAboveSpaceSelectWithASidewaysDrag() {
    val pad = Pad()
    var time = 1_000L
    pad.tap(COLUMN - .3f, time, FIRST_MILLIS, row = ABOVE_ROW)
    time += FIRST_MILLIS + GAP_MILLIS
    pad.tap(COLUMN - .3f, time, SECOND_MILLIS, row = ABOVE_ROW)
    time += SECOND_MILLIS + GAP_MILLIS
    pad.down(at(COLUMN - .3f, time, ABOVE_ROW))
    pad.move(*path(COLUMN - .3f, ABOVE_ROW, COLUMN - 1.5f, ABOVE_ROW - .3f, time))
    same(pad.started != null, true, "Two taps just above Space, then a sideways slide, should start selecting")
    same(pad.words, true, "It selects words, which starts with the word before the cursor and its space")
    // What it selects first is WordSelection.at, as on Space: "text |" takes "text ", inside a word the word, else nothing.
    same(picked("text ", range("text ", 5)), "text ", "The word before the cursor and its space")
}

/** A tap then a held touch, or two taps then a held touch, register once the touch has stayed down, before any slide. */
private fun aHeldTouchRegistersBeforeAnySlide() {
    val steer = Pad()
    val landed = steer.tapThenLand()
    same(steer.gesture.held(landed + 40), 0, "A touch as short as a resting finger's does not register")
    same(steer.gesture.held(landed + CursorGesture.REGISTER_MILLIS), 2, "A tap then a held touch registers as steering")
    same(steer.gesture.held(landed + 200), 0, "It registers once")
    steer.move(at(COLUMN + 1f, landed + 250))
    same(steer.words, false, "The slide after it steers")
    same(steer.started, at(COLUMN, landed), "from where the touch landed")

    val pick = Pad()
    val third = pick.twoTapsThenLand()
    same(pick.gesture.held(third + CursorGesture.REGISTER_MILLIS), 3, "Two taps then a held touch register as picking words")

    val single = Pad()
    single.down(at(COLUMN, 1_000))
    same(single.gesture.held(1_000 + 500), 0, "A first touch alone never registers")
}

/** The expanded menu and language switcher share page-only touch routing. Compact choices can still steer and select. */
private fun overlaysKeepSpaceGesturesInTheCompactRow() {
    val strokes = listOf(1 to 2f, 2 to -2f, 3 to 2f)

    fun gestures(paging: Contact.Paging) = strokes.map { (touches, keys) ->
        val pad = Pad()
        pad.contact.paging = paging
        var now = 1_000L
        repeat(touches - 1) {
            pad.tap(COLUMN, now, 70)
            now += 160
        }
        pad.down(at(COLUMN, now))
        val picksOnLand = pad.gesture.tapsBefore == 2
        val registered = pad.gesture.held(now + 250)
        repeat(12) { step ->
            pad.move(at(COLUMN + keys * (step + 1) / 12, now + 250 + 50L * (step + 1)))
        }
        pad.up(now + 970)
        Triple(picksOnLand, registered, pad.started?.let { pad.words })
    }

    val nothing = Triple(false, 0, null)
    same(gestures(Contact.Paging.PagesOnly), List(3) { nothing },
        "Expanded choices and the switcher neither steer nor select on Space touches")
    same(gestures(Contact.Paging.Choices), listOf(nothing, Triple(false, 2, false), Triple(true, 3, true)),
        "The compact choices row keeps steering and selection")

    val paging = Pad()
    paging.contact.paging = Contact.Paging.PagesOnly
    paging.down(at(7f, 1_000, 3f))
    paging.move(*path(7f, 3f, 7f, 1f, 1_000))
    same((paging.up(1_080) as? Contact.Outcome.Swipe)?.forPaging, true, "The expanded menu still receives a quick page swipe")

    val armed = Pad()
    armed.contact.paging = Contact.Paging.Choices
    val landed = armed.tapThenLand()
    same(armed.gesture.touchPending, true, "The compact row can be waiting for a steer when the menu opens")
    armed.contact.paging = Contact.Paging.PagesOnly
    armed.gesture.cancel(landed + 10)
    same(armed.gesture.held(landed + 250), 0, "The menu interrupts the waiting steer")
    armed.move(*path(COLUMN, ROW, COLUMN - 2, ROW, landed + 250))
    same(armed.started, null, "The same contact cannot start steering from the menu")

    val waiting = Pad()
    waiting.contact.paging = Contact.Paging.Choices
    val second = waiting.tapThenLand()
    waiting.up(second + 70)
    same(waiting.tapped, true, "The compact row can be waiting to confirm two taps")
    waiting.contact.paging = Contact.Paging.PagesOnly
    waiting.gesture.cancel(second + 80)
    same(waiting.gesture.confirm(), false, "Even after the finger lifted, the menu cancels the pending selection")
}

/** Three quick taps on Space pick the word at the cursor, once no fourth touch has followed. */
private fun threeQuickTapsPickAWord() {
    val pad = Pad()
    val third = pad.twoTapsThenLand()
    pad.up(third + 90)
    same(pad.gesture.tripled, true, "Three quick taps are a triple tap")
    same(pad.tapped, false, "A triple tap is not a double tap")
    same(pad.gesture.deciding(third + 100), true, "A tap key waits while the triple tap may still be called off")
    same(pad.gesture.confirmTriple(), true, "With no fourth touch, the triple tap picks the word")
    same(pad.gesture.confirmTriple(), false, "It picks only once")
    same(pad.started, null, "A triple tap starts no drag")

    val series = Pad()
    val landed = series.twoTapsThenLand()
    series.up(landed + 90)
    series.down(at(COLUMN, landed + 150))
    same(series.gesture.confirmTriple(), false, "A fourth touch calls the triple tap off: it was a resting finger")
    series.move(at(COLUMN + 1.5f, landed + 300))
    same(series.started, null, "A fourth touch never starts a drag")

    val resting = Pad()
    var time = 1_000L
    repeat(6) {
        resting.tap(COLUMN, time, 40)
        time += 40 + 60
    }
    same(resting.gesture.confirmTriple(), false, "A resting finger's series never picks a word")

    val above = Pad()
    above.tap(COLUMN, 1_000, FIRST_MILLIS, row = 2.7f)
    above.tap(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS, SECOND_MILLIS, row = 2.7f)
    above.tap(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS + SECOND_MILLIS + GAP_MILLIS, SECOND_MILLIS, row = 2.7f)
    same(above.gesture.tripled, true, "Above Space, in the zone, three taps pick a word too (owner, 2026-11-11)")

    val outside = Pad()
    outside.tap(COLUMN, 1_000, FIRST_MILLIS, row = 1.5f)
    outside.tap(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS, SECOND_MILLIS, row = 1.5f)
    outside.tap(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS + SECOND_MILLIS + GAP_MILLIS, SECOND_MILLIS, row = 1.5f)
    same(outside.gesture.tripled, false, "Outside the zone, three taps never pick a word")

    same(WordSelection.atOrBefore("hello", 5, 5), 0 to 5, "Right after a word, that word")
    same(WordSelection.atOrBefore("say hello. ", 11, 11), 4 to 9, "Past a full stop and a space, the word in front")
    same(WordSelection.atOrBefore("say hello,", 10, 10), 4 to 9, "Past a comma, the word in front")
    same(WordSelection.atOrBefore("say he|llo", 6, 6), 4 to 6, "Inside a word, that word as far as the marks around it")
    same(WordSelection.atOrBefore("hello\n  ", 8, 8), null, "Not across a line end")
    same(WordSelection.atOrBefore("  ", 2, 2), null, "No word before the cursor")
}

/** The third touch picks the word as it lands (owner, 2026-11-11), so the gesture must know it then, before any lift or slide. */
private fun theThirdTouchIsKnownAsItLands() {
    val pad = Pad()
    pad.twoTapsThenLand()
    same(pad.gesture.tapsBefore, 2, "The third touch is known as it lands")
    val second = Pad()
    second.tapThenLand()
    same(second.gesture.tapsBefore, 1, "A second touch is not a third")
    val alone = Pad()
    alone.down(at(COLUMN, 1_000))
    same(alone.gesture.tapsBefore, 0, "A first touch has no taps before it")
    val late = Pad()
    late.twoTapsThenLand(gap = 400)
    same(late.gesture.tapsBefore, 0, "A touch long after two taps is no third touch")
}

/** A double or triple tap with no word to pick does nothing: an empty field, between spaces with nothing to take, only marks. */
private fun tapsWithNoWordPickNothing() {
    for (inFront in listOf(false, true)) {
        same(WordSelection.anyToPick("", 0, 0, inFront), false, "An empty field has no word, inFront=$inFront")
        same(WordSelection.anyToPick("...", 3, 3, inFront), false, "Only marks have no word, inFront=$inFront")
        same(WordSelection.anyToPick("?! ,", 2, 2, inFront), false, "Marks and spaces have no word, inFront=$inFront")
        same(WordSelection.anyToPick("   ", 1, 1, inFront), false, "Between spaces there is nothing to take, inFront=$inFront")
        same(WordSelection.anyToPick("hello", 2, 2, inFront), true, "Inside a word there is one, inFront=$inFront")
        same(WordSelection.anyToPick("hello ", 6, 6, inFront), true, "Just after a word and a space there is one, inFront=$inFront")
    }
    same(WordSelection.anyToPick("hello.  ", 8, 8, inFront = false), false, "A double tap past a mark and spaces finds none")
    same(WordSelection.anyToPick("hello.  ", 8, 8, inFront = true), true, "but a triple tap takes the word in front")
    same(WordSelection.anyToPick("hello\n  ", 8, 8, inFront = true), false, "A triple tap never reaches back to another line")
}

/** Steering with no text at all does nothing. Any text before or after the cursor is enough. */
private fun steeringNeedsSomeText() {
    same(WordSelection.anyToSteer("", ""), false, "An empty field has nothing to steer through")
    same(WordSelection.anyToSteer(" ", ""), true, "A space is text to steer through")
    same(WordSelection.anyToSteer("", "."), true, "and so is a mark after the cursor")
}

/**
 * A double space with text selected puts the cursor back where it was before the select, when that is known and inside the
 * selection, or else at the selection's end; then steering goes on from there.
 */
private fun aDoubleSpaceCollapsesASelection() {
    same(WordSelection.collapseTo(4, 15, 9), 9, "Back where the cursor was before the select")
    same(WordSelection.collapseTo(4, 15, 4), 4, "Its start counts as inside")
    same(WordSelection.collapseTo(4, 15, 15), 15, "and its end")
    same(WordSelection.collapseTo(4, 15, null), 15, "Not known: the selection's end")
    same(WordSelection.collapseTo(4, 15, 30), 15, "Outside the selection, as after another select: its end")
}

/**
 * One rule for the bar while text is selected (owner, 2026-11-12): it shows the selection alone, as one word or several, and
 * with nothing selected it shows the suggestions. Only a single word opens its menu.
 */
private fun theBarShowsWhatIsSelected() {
    same(WordSelection.shown("quick", 5), "quick", "One word shows")
    same(WordSelection.shown("quick ", 6), "quick", "with the space a select took next to it")
    same(WordSelection.shown(" quick,", 7), "quick", "or a comma")
    same(WordSelection.shown("quick  brown\nfox", 16), "quick brown fox", "Several words show too, with their spaces as one")
    same(WordSelection.shown("", 0), null, "Nothing selected: the suggestions")
    same(WordSelection.shown("quick", 0), null, "A collapsed selection never keeps the old word")
    same(WordSelection.shown(null, 5), null, "A field that doesn't give the text: the suggestions")
    same(WordSelection.shown(" , ", 3), null, "Only spaces and marks: the suggestions")
    same(WordSelection.isWord("quick"), true, "One word opens its menu")
    same(WordSelection.isWord("don't"), true, "with an apostrophe too")
    same(WordSelection.isWord("quick brown"), false, "Several words don't")
    same(WordSelection.isWord("42"), false, "nor a number")
    same((WordSelection.shown("a".repeat(500), 500)?.length ?: 0) <= 200, true, "A long selection is cut, then fits the bar")
}

/**
 * Many quick taps on Space, as in an empty field, never shut the gestures out while they go on (owner, 2026-11-12: it felt
 * locked out). A fourth touch still calls a triple off, but a tap the rules left out doesn't start the alone wait again, so the
 * next taps count. A resting finger's short touches still do, so its series never makes a gesture.
 */
private fun manyTapsNeverLockTheGesturesOut() {
    val pad = Pad()
    var time = 1_000L
    val counted = ArrayList<Int>()
    repeat(12) {
        pad.tap(COLUMN, time, 60)
        counted += pad.gesture.tapped
        time += 60 + 80
    }
    same(counted.take(4), listOf(1, 2, 3, 0), "Three taps count, and the fourth calls the triple off")
    if (counted.drop(4).none { it > 0 }) throw AssertionError("Taps after the fourth count again, not shut out for as long as they go on: $counted")
    // After them, a tap alone still counts at once.
    pad.tap(COLUMN, time + 400, 60)
    same(pad.gesture.tapped, 1, "A tap after the run counts as a first tap")
    // A resting finger's series of short touches still never counts.
    val resting = Pad()
    var at = 1_000L
    val rest = ArrayList<Int>()
    repeat(20) {
        resting.tap(COLUMN, at, 20)
        rest += resting.gesture.tapped
        at += 20 + 40
    }
    // Like any three taps, its first three count (and its fourth calls them off), but after that its touches start the alone
    // wait again each time, so nothing counts for as long as it rests.
    same(rest.drop(3).all { it == 0 }, true, "A resting finger's series counts nothing after its fourth touch: $rest")
}

/**
 * A triple's taps are over once no fourth touch follows: the next touch, however much later, is a first tap, and a tap key
 * never waits for good (owner, 2026-11-12).
 */
private fun aTripleLeavesNothingWaiting() {
    val pad = Pad()
    val landed = pad.twoTapsThenLand()
    pad.up(landed + 60)
    val lifted = landed + 60
    same(pad.gesture.tripled, true, "Three quick taps")
    same(pad.gesture.deciding(lifted + 100), true, "A tap key waits while a fourth touch may still follow")
    same(pad.gesture.deciding(lifted + 1_000), false, "but not for good, even with no confirm")
    same(pad.gesture.confirmTriple(), true, "Once no fourth touch came, the triple is over")
    same(pad.gesture.deciding(lifted + 151), false, "and nothing waits")
    // Without a confirm, a touch a second later is still a first tap, not a fourth touch.
    val late = Pad()
    val third = late.twoTapsThenLand()
    late.up(third + 60)
    late.tap(COLUMN, third + 1_060, 60)
    same(late.gesture.tapped, 1, "A tap a second after a triple is a first tap")
    // Two taps that pick nothing, above Space, never hold a tap key for good either.
    val two = Pad()
    two.tap(COLUMN, 1_000, FIRST_MILLIS, row = 2.6f)
    two.tap(COLUMN, 1_000 + FIRST_MILLIS + GAP_MILLIS, 60, row = 2.6f)
    val twoLifted = 1_000 + FIRST_MILLIS + GAP_MILLIS + 60
    same(two.gesture.tapped, 2, "Two taps above Space")
    same(two.gesture.deciding(twoLifted + 1_000), false, "leave nothing waiting a second later")
}

/**
 * A first tap must come alone: 150 ms after the touch before it (owner, 2026-11-12, from 200). A tap 160 ms after a lift starts
 * a gesture, as the owner's quick repeat steers do; one 140 ms after doesn't. The hold wait before a slide stays at 200 ms.
 */
private fun aFirstTapComes150AfterTheLastTouch() {
    same(CursorGesture.ALONE_MILLIS, 150L, "The wait is 150 ms")
    val soon = Pad()
    soon.tap(COLUMN, 1_000, FIRST_MILLIS)
    soon.tap(COLUMN, 1_000 + FIRST_MILLIS + 400, 200)
    val lifted = 1_000 + FIRST_MILLIS + 400 + 200
    soon.tap(COLUMN, lifted + 160, FIRST_MILLIS)
    same(soon.gesture.tapped, 1, "A tap 160 ms after the last lift counts as a first tap")
    val sooner = Pad()
    sooner.tap(COLUMN, 1_000, FIRST_MILLIS)
    sooner.tap(COLUMN, 1_000 + FIRST_MILLIS + 400, 200)
    sooner.tap(COLUMN, lifted + 140, FIRST_MILLIS)
    same(sooner.gesture.tapped, 0, "One 140 ms after doesn't")
    // A steer then still needs its tap and its held touch within 200 ms of each other.
    val steer = Pad()
    steer.tap(COLUMN, 1_000, FIRST_MILLIS)
    steer.down(at(COLUMN, 1_000 + FIRST_MILLIS + 210))
    same(steer.gesture.touchPending, false, "A held touch 210 ms after the tap is no steer: the hold wait stays 200 ms")
}

/**
 * A double or triple tap counts only on the Space bar's width, on its row or the row above (owner, 2026-11-12), so a double tap
 * on the Shift or ▦ spots beside Space never picks a word. A steer that starts on Space still slides anywhere.
 */
private fun onlyTapsOnSpacesWidthCount() {
    // Columns are in tenths across the touchpad: Space runs from 3.6 to 6.4.
    for ((column, row, counts) in listOf(Triple(5f, 3.4f, true), Triple(3.7f, 3.4f, true), Triple(6.3f, 3.4f, true),
            Triple(5f, 2.6f, true), Triple(3.3f, 3.4f, false), Triple(6.7f, 3.4f, false), Triple(2f, 3.4f, false),
            Triple(8f, 3.4f, false), Triple(3.3f, 2.6f, false), Triple(6.7f, 2.6f, false), Triple(5f, 1.6f, false))) {
        same(CursorGesture.inZone(column / 10, row / 4), counts, "A touch at column $column, row $row ${if (counts) "counts" else "doesn't"}")
    }
    // Two quick taps on the ▦ spot, just right of Space, pick nothing.
    val grid = Pad()
    grid.tap(6.8f, 1_000, FIRST_MILLIS)
    grid.tap(6.8f, 1_000 + FIRST_MILLIS + GAP_MILLIS, 60)
    same(grid.gesture.tapped, 0, "Two taps on the ▦ spot are no double tap")
    same(grid.tapped, false, "and pick no word")
    // On Space they do.
    val space = Pad()
    space.tap(5f, 1_000, FIRST_MILLIS)
    space.tap(5f, 1_000 + FIRST_MILLIS + GAP_MILLIS, 60)
    same(space.tapped, true, "Two taps on Space pick a word")
    // A steer that starts on Space slides anywhere, off its width too.
    val steer = Pad()
    val landed = steer.tapThenLand(5f)
    steer.move(*path(5f, ROW, 9f, ROW, landed))
    same(steer.started != null, true, "A steer from Space slides past its edge")
}

/**
 * The last field's selection never carries into the next (bug hunt 2.1, #17): in Gmail, a word triple-spaced in Subject at 8 to 13,
 * then Enter to the body, then a double space jumped the body's cursor to 8. A new field starts with what it says it has.
 */
private fun eachFieldStartsWithItsOwnSelection() {
    val selection = FieldSelection()
    // Subject: the cursor at 13, then a word picked, 8 to 13.
    selection.started(13, 13)
    selection.cursorBefore = 13
    selection.start = 8
    selection.end = 13
    same(selection.selected, true, "Subject has its word selected")
    // The body starts empty, its cursor at 0.
    selection.started(0, 0)
    same(selection.start to selection.end, 0 to 0, "The body's selection is its own, not Subject's")
    same(selection.selected, false, "and nothing is selected there")
    same(selection.cursorBefore, null, "and a double space has no old cursor to go back to")
    same(WordSelection.collapseTo(selection.start, selection.end, selection.cursorBefore), 0, "so it stays where the body's cursor is")
    // Chrome's address bar opens with its URL selected: that selection counts from the start.
    selection.started(0, 22)
    same(selection.selected, true, "A field that opens with text selected has it selected")
}

/** A stand-in for ICU's word breaks: the longest of [words] at each place, anything else one character a piece. */
private fun dictionary(vararg words: String) = WordBreaker { text ->
    val pieces = ArrayList<WordPiece>()
    var at = 0
    while (at < text.length) {
        val known = words.filter { text.startsWith(it, at) }.maxByOrNull { it.length }
        val end = at + (known?.length ?: 1)
        pieces += WordPiece(at, end, known != null || text[at].isLetterOrDigit())
        at = end
    }
    pieces
}

/**
 * Three Space taps pick the word in front of the cursor. In a script written without spaces a run of letters can be a sentence,
 * so there they pick one word as the breaks find it (owner, 2026-11-16). Where words have spaces, nothing changes.
 */
private fun threeTapsTakeOneWordWithoutSpaces() {
    val zh = dictionary("我", "今天", "很", "高興")
    same(WordSelection.atOrBefore("我今天很高興", 6, 6, zh), 4 to 6, "Chinese: the word before the cursor, not the sentence")
    same(WordSelection.atOrBefore("我今天很高興。", 7, 7, zh), 4 to 6, "Past a full stop, the word in front")
    same(WordSelection.atOrBefore("我今天很高興", 2, 2, zh), 1 to 3, "Inside a word, that word")
    same(WordSelection.at("我今天很高興", 1, 3, zh), 1 to 3, "A selection grows to whole words")
    same(WordSelection.atOrBefore("我今天很高興", 6, 6), 0 to 6, "Without breaks, the run, as before")
    val th = dictionary("ฉัน", "ชอบ", "กิน", "ข้าว")
    same(WordSelection.atOrBefore("ฉันชอบกินข้าว", 13, 13, th), 9 to 13, "Thai: the word, its tone mark included")
    // Thai tone marks and Hindi vowel signs are part of their words, with or without breaks.
    same(WordSelection.atOrBefore("मैं ठीक हूँ", 11, 11, th), 8 to 11, "Hindi: the word with its vowel signs, back to the space")
    same(WordSelection.atOrBefore("say hello. ", 11, 11, zh), 4 to 9, "English: unchanged")
}

/**
 * Chinese's words for every gesture (owner, 2026-11-17: "the triple tap doesn't work well chracter by character in chinese"; "also
 * like sliding selects word per word. the bar shd also match"): the units as picked, then ICU's. ICU's Mandarin dictionary breaks
 * Cantonese into characters (我 | 哋, 唔 | 該 | 晒, as the stand-in below does, measured on ICU4J 76.1), and the slide took the
 * whole run. Three Yale picks (你好, 我哋, 唔該晒), then a pasted sentence that has 我哋 again: three taps, a slide of one and two
 * either way, the flick and the bar's word all land on the same units.
 */
private fun chineseWordsAreThePickedUnits() {
    val icu = dictionary("你好", "今日", "天氣", "好好", "飲茶")
    val picked = PickedWords()
    for (pick in listOf("你好", "我哋", "唔該晒")) picked.picked(pick)
    picked.picked("，")
    same(picked.units().toList(), listOf("你好", "我哋", "唔該晒"), "Only words are kept as units, not a mark")
    val words = picked.breaker(icu)
    val text = "你好我哋唔該晒今日天氣好好，我哋去飲茶。"
    fun shown(range: Pair<Int, Int>?) = range?.let { text.substring(it.first, it.second) }
    // Three taps, after each pick and in the pasted sentence.
    same(shown(WordSelection.atOrBefore(text, 4, 4, words)), "我哋", "Three taps after 我哋 take it whole, not 哋")
    same(shown(WordSelection.atOrBefore(text, 7, 7, words)), "唔該晒", "Three taps after 唔該晒 take it whole, not 晒")
    same(shown(WordSelection.atOrBefore(text, 3, 3, words)), "我哋", "Inside a unit, the unit")
    same(shown(WordSelection.atOrBefore(text, 16, 16, words)), "我哋", "Pasted text: the unit picked earlier, whole")
    same(shown(WordSelection.atOrBefore(text, 20, 20, words)), "飲茶", "Past a full stop: ICU's word in front")
    // A slide starts from the word three taps take, and steps one unit at a time, either way.
    val start = WordSelection.at(text, 4, 4, words)!!
    same(shown(start), "我哋", "A slide starts from the unit at the cursor, not the run")
    val one = WordSelection.extend(text, start.first, start.second, start.first, start.second, 1, words)
    same(shown(one), "我哋唔該晒", "+1 takes the next unit")
    val two = WordSelection.extend(text, one.first, one.second, start.first, start.second, 1, words)
    same(shown(two), "我哋唔該晒今日", "+2 the one after")
    same(shown(WordSelection.extend(text, two.first, two.second, start.first, start.second, -1, words)), "我哋唔該晒",
        "Back one gives a unit back")
    val back = WordSelection.extend(text, start.first, start.second, start.first, start.second, -1, words)
    same(shown(back), "你好我哋", "-1 takes the unit before")
    same(shown(WordSelection.extend(text, back.first, back.second, start.first, start.second, -1, words)), "你好我哋",
        "Nothing before the first unit: it stays")
    // The flick deletes the unit in front, and the bar's word is that unit.
    same("你好我哋唔該晒".substring(WordBreaks.lastWordStart("你好我哋唔該晒", words)), "唔該晒", "The flick deletes 唔該晒 whole")
    same(text.substring(0, 17).substring(WordBreaks.lastWordStart(text.substring(0, 17), words)), "我哋去".takeLast(1),
        "Past the picks, ICU's word: 去")
    same(picked.lastWord("你好我哋", icu), "我哋", "The bar's word is the unit before the cursor")
    same(picked.lastWord("今日天氣好好，", icu), null, "After a mark, no word")
    // Without picks, ICU's words, as before; a new field keeps none.
    picked.clear()
    same(shown(WordSelection.atOrBefore(text, 4, 4, picked.breaker(icu))), "哋", "A new field: ICU's words")
    // English keeps its own steps: no breaker, whole runs.
    same(WordSelection.extend("hello big world", 0, 5, 0, 5, 1), 0 to 9, "English steps as before")
}

/**
 * Chinese's gestures go by one character (owner, 2026-11-17: "in chinese one character is basically same as one word"; the flick
 * deletes 晒, then 該, then 唔): three taps take the last character, a slide steps one character each way, a mark is one too.
 */
private fun chineseGesturesGoByCharacter() {
    val chars = PickedWords.CHARACTERS
    var text = "你好我哋唔該晒"
    for (expected in listOf("晒", "該", "唔")) {
        val start = WordBreaks.lastWordStart(text, chars)
        same(text.substring(start), expected, "The flick deletes $expected alone")
        text = text.substring(0, start)
    }
    val line = "唔該晒，我哋去飲茶。"
    same(WordSelection.atOrBefore(line, 3, 3, chars)?.let { line.substring(it.first, it.second) }, "晒", "Three taps take the last character")
    same(line.substring(WordBreaks.lastWordStart(line, chars)), "。", "A mark is one too")
    val start = WordSelection.at(line, 1, 2, chars)!!
    val one = WordSelection.extend(line, start.first, start.second, start.first, start.second, 1, chars)
    same(line.substring(one.first, one.second), "該晒", "A slide steps one character on")
    val back = WordSelection.extend(line, start.first, start.second, start.first, start.second, -1, chars)
    same(line.substring(back.first, back.second), "唔該", "And one back")
}
