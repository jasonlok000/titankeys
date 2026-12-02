package com.titankeys.keyboard

import com.titankeys.keyboard.TouchpadHold.Back

fun main() {
    holdsOnlyWithTheSettingAndNoField()
    needsTheOverlayAndTheBackService()
    aHideLeavesTheStatusOnWhileItIsWanted()
    aHideEndsTheStatusWhenItIsNotWanted()
    reportsAtOnce()
    waitsOnlyForABackOnItsWay()
    backTakesTwoPushes()
    heldFollowsShownAndHidden()
    aRealBackKeyGoesToTheApp()
    aSystemBackGoesToTheApp()
    theHandlerMarkItsOwnEvents()
    aBackFromTheHandlerHidesAndPasses()
    oneRealPushIsOneSystemBack()
    onlyAClearedStatusIsSentAgain()
    theHomeScreenKeepsItsShortcuts()
    aWaitingBoxWaitsForYou()
    aStatusLostAfterBackComesBack()
    aRefusedShowIsTriedAgain()
    println("Touchpad hold checks passed")
}

private fun same(actual: Any?, expected: Any?, message: String) {
    if (actual != expected) throw AssertionError("$message\n  expected: $expected\n  actual:   $actual")
}

private fun holdsOnlyWithTheSettingAndNoField() {
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = true), true,
        "With the setting on and no field, the status must stay on")
    same(TouchpadHold.wanted(settingOn = false, editing = false, overlayUp = true, backServiceOn = true), false,
        "With the setting off, nothing must change")
    same(TouchpadHold.wanted(settingOn = true, editing = true, overlayUp = true, backServiceOn = true), false,
        "In a field the strip shows the keyboard, so there is nothing to hold")
}

private fun needsTheOverlayAndTheBackService() {
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = false, backServiceOn = true), false,
        "Without the overlay nothing stops the touchpad events")
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = false), false,
        "Without the Back service, Back would be lost in newer apps")
}

/** The hides that a real log showed at each close: the strip's own, and the ones that Android sends after it. */
private fun aHideLeavesTheStatusOnWhileItIsWanted() {
    same(TouchpadHold.keepsStatus(wanted = true, windowUp = true), true,
        "A hide with no field must not turn the status off, or the touchpad scrolls the app")
}

private fun aHideEndsTheStatusWhenItIsNotWanted() {
    same(TouchpadHold.keepsStatus(wanted = false, windowUp = true), false, "A hide with a field must go through the normal way")
    same(TouchpadHold.keepsStatus(wanted = true, windowUp = false), false, "With no window up there is no status to keep")
}

private fun reportsAtOnce() {
    val hold = TouchpadHold()
    same(hold.delay(1_000_000), 0L, "A status that is off must come back at once")
    hold.shown()
    hold.hidden()
    same(hold.delay(1_000_050), 0L, "A hide straight after a report must not make the next report wait")
}

private fun waitsOnlyForABackOnItsWay() {
    val hold = TouchpadHold()
    hold.letGo("app")
    hold.backWentThrough(1_000)
    same(hold.delay(1_000), TouchpadHold.BACK_MILLIS, "The status must wait for the second Back to reach the app")
    same(hold.delay(1_060), TouchpadHold.BACK_MILLIS - 60, "Only the rest of the wait stays")
    same(hold.delay(1_000 + TouchpadHold.BACK_MILLIS), 0L, "After the wait the status comes back at once")
    same(hold.delay(9_999), 0L, "A long time later nothing waits")
    val idle = TouchpadHold()
    idle.backWentThrough(1_000)
    same(idle.delay(1_000), 0L, "A Back with nothing let go must not hold the status back")
}

/** Back takes two pushes while the status is held: the first lets go of the touchpad, and the second goes to the app. */
private fun backTakesTwoPushes() {
    val hold = TouchpadHold()
    hold.letGo("app")
    same(hold.lettingGo, true, "The first push must let go")
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = true, lettingGo = true), false,
        "While it waits for the second push, the status must stay off, so that the push reaches the app")
    hold.started("app", editing = false)
    same(hold.lettingGo, true, "A restart in the same app with no field must still wait for the second push")
    hold.backWentThrough(1_000)
    same(hold.lettingGo, false, "The second push going through must bring the hold back")
    hold.letGo("app")
    hold.started("other", editing = false)
    same(hold.lettingGo, false, "Another app must bring the hold back")
    hold.letGo("app")
    hold.started("app", editing = true)
    same(hold.lettingGo, false, "A text field must end the wait")
    hold.letGo("app")
    hold.screenOn()
    same(hold.lettingGo, false, "The screen coming on must start afresh")
}

private fun heldFollowsShownAndHidden() {
    val hold = TouchpadHold()
    same(hold.held, false, "A new keyboard holds nothing")
    hold.shown()
    same(hold.held, true, "A report starts the hold")
    hold.hidden()
    same(hold.held, false, "A hide ends the hold")
}

// The Titan 2 Elite's Back key, a system back from the Back service, and Android's handler for a shown keyboard, as a real log had them.
private const val KEY_DEVICE = 0
private const val NO_DEVICE = -1
private const val KEY_FLAGS = 0xc
private const val SYSTEM_BACK_FLAGS = 0x8
private const val CANCELED_SYSTEM_BACK_FLAGS = 0x28
private const val HANDLER_FLAGS = 0x48
private const val HANDLER_TRACKING_FLAGS = 0x248

private fun aRealBackKeyGoesToTheApp() {
    same(TouchpadHold.fromHandler(KEY_DEVICE, KEY_FLAGS), false, "The Back key is not the handler")
    same(TouchpadHold.backStep(fromHandler = false, down = true), Back.ToApp, "A push of the Back key must reach the app")
    same(TouchpadHold.backStep(fromHandler = false, down = false), Back.ToApp, "The release of the Back key must reach the app")
}

/** The keyboard's own system back comes past the keyboard on its way to the app. Hiding again for it would be a second Back. */
private fun aSystemBackGoesToTheApp() {
    same(TouchpadHold.fromHandler(NO_DEVICE, SYSTEM_BACK_FLAGS), false, "A system back has no device but is not the handler")
    same(TouchpadHold.fromHandler(NO_DEVICE, CANCELED_SYSTEM_BACK_FLAGS), false, "A system back that the app already used is not the handler")
    same(TouchpadHold.backStep(TouchpadHold.fromHandler(NO_DEVICE, SYSTEM_BACK_FLAGS), down = false), Back.ToApp,
        "A system back must not send another system back")
}

private fun theHandlerMarkItsOwnEvents() {
    same(TouchpadHold.fromHandler(NO_DEVICE, HANDLER_FLAGS), true, "The handler's events must count")
    same(TouchpadHold.fromHandler(NO_DEVICE, HANDLER_TRACKING_FLAGS), true, "The handler's release can also say that it is tracked")
}

private fun aBackFromTheHandlerHidesAndPasses() {
    same(TouchpadHold.backStep(fromHandler = true, down = true), Back.Keep, "The handler's first event waits for the release")
    same(TouchpadHold.backStep(fromHandler = true, down = false), Back.KeepAndLetGo,
        "The handler's release must end the status, so that the next push reaches the app")
}

/**
 * One push of Back while the status is held, in an app on the newer back handling, in the order that the phone reported it: the key
 * goes down, the handler's two events come, the key's release comes, then the keyboard's system back comes past on its way to the app.
 */
private fun oneRealPushIsOneSystemBack() {
    class Event(val deviceId: Int, val flags: Int, val down: Boolean)
    val push = listOf(
        Event(KEY_DEVICE, KEY_FLAGS, down = true),
        Event(NO_DEVICE, HANDLER_FLAGS, down = true),
        Event(NO_DEVICE, HANDLER_FLAGS, down = false),
        Event(KEY_DEVICE, KEY_FLAGS or 0x20, down = false),
        Event(NO_DEVICE, SYSTEM_BACK_FLAGS, down = true),
        Event(NO_DEVICE, CANCELED_SYSTEM_BACK_FLAGS, down = false),
    )
    val backs = push.count { TouchpadHold.backStep(TouchpadHold.fromHandler(it.deviceId, it.flags), it.down) == Back.KeepAndLetGo }
    same(backs, 1, "One push of Back must let go exactly once")
}

/**
 * #95: after Back in YouTube, the app's windows kept changing while the hold was shown again, the firmware cleared the status
 * each time, and after six tries only the bare resend ran, which a hide from Android leaves unshown: the keys scrolled the app
 * until the next field or app. Now the slow watch shows the held status again every ten seconds.
 */
private fun aStatusLostAfterBackComesBack() {
    var failures = 0
    var at = 0L
    var shownAt = -1L
    // The first six tries come while the app is still changing its windows, so none of them takes.
    while (failures < 6) {
        failures++
        at += TouchpadHold.watchDelay(failures)
    }
    while (shownAt < 0 && at < 60_000) {
        failures++
        if (TouchpadHold.reportAgain(failures)) shownAt = at
        at += TouchpadHold.watchDelay(failures)
    }
    if (shownAt < 0 || shownAt > 12_000) throw AssertionError("A lost status must be shown again within about 10 s, not at $shownAt ms")
    val shows = (7..36).count { TouchpadHold.reportAgain(it) }
    same(shows, 6, "In the slow watch, the held status is shown again once every five tries, not at each")
}

/** #95: a show of the held status that Android refused is tried again for a while, then left to the next field or app. */
private fun aRefusedShowIsTriedAgain() {
    same(TouchpadHold.showRetry(1), TouchpadHold.SHOW_RETRY_MILLIS, "A refused show is tried again soon")
    same(TouchpadHold.showRetry(TouchpadHold.SHOW_TRIES), TouchpadHold.SHOW_RETRY_MILLIS, "up to its last try")
    same(TouchpadHold.showRetry(TouchpadHold.SHOW_TRIES + 1), null, "and then no more, so a phone that always refuses isn't asked for ever")
    same(TouchpadHold.showRetry(0), null, "Nothing to retry before a try")
}

/** Firmware V02.00.06 writes 0 when an app's window gains focus. Older firmware keeps 1, and other phones have no property. */
private fun onlyAClearedStatusIsSentAgain() {
    same(TouchpadHold.statusLost("0"), true, "a status the firmware cleared is sent again")
    same(TouchpadHold.statusLost("1"), false, "a status still on is left alone")
    same(TouchpadHold.statusLost(""), false, "a phone without the property has nothing to lose")
    same(TouchpadHold.statusLost(null), false, "a property that can't be read has nothing to lose")
    same(TouchpadHold.reportAgain(1), false, "the first try only sends the status again")
    same(TouchpadHold.reportAgain(2), true, "when that didn't take, the held status is shown again")
    same(TouchpadHold.reportAgain(7), false, "a firmware where it never comes back isn't shown again at every try")
    same(TouchpadHold.watchDelay(0), 200L, "the property is read five times a second")
    same(TouchpadHold.watchDelay(6), 200L, "and while it's being brought back")
    same(TouchpadHold.watchDelay(7), 2_000L, "then every two seconds, never stopping")
    same(TouchpadHold.reportsVisible(held = true, editing = false), true, "the hold with no field reports the keyboard visible, which V02.00.06 needs")
    same(TouchpadHold.reportsVisible(held = true, editing = true), false, "in a field, Android's own shown state decides")
    same(TouchpadHold.reportsVisible(held = false, editing = false), false, "with no hold, nothing is reported visible")
    same(TouchpadHold.otherDisposition(1), 0, "the hold's back disposition changes to the default and back")
    same(TouchpadHold.otherDisposition(0), 1, "a field's default changes to another and back")
}

/** #148: with Scroll assistant off, the home screen with no field lets go, so its shortcuts work; every other app keeps the block. */
private fun theHomeScreenKeepsItsShortcuts() {
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = true, homeFree = true), false,
        "On the home screen that keeps its shortcuts, the status must stay off")
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = true, homeFree = false), true,
        "In any other app, the block must stay")
    same(TouchpadHold.overlayWithoutField(settingOn = true, homeFree = true), false, "On that home screen the overlay lets go too")
    same(TouchpadHold.overlayWithoutField(settingOn = true, homeFree = false), true, "Elsewhere it stays up with the setting on")
    same(TouchpadHold.overlayWithoutField(settingOn = false, homeFree = false), false, "With Scroll assistant on, nothing changes")
}

/** #134, #147, #148: which new boxes wait for a key or a tap, and which show requests end the wait. */
private fun aWaitingBoxWaitsForYou() {
    fun waits(setting: Boolean = true, home: Boolean = false, editing: Boolean = true, restarting: Boolean = false,
        exact: Boolean = false, own: Boolean = false, up: Boolean = false) =
        WaitForTyping.waits(setting, home, editing, restarting, exact, own, up)
    same(waits(), true, "With the option on, a new box waits")
    same(waits(setting = false), false, "With it off (the default), a box shows TitanKeys as before")
    same(waits(setting = false, home = true), true, "An empty home search always waits")
    same(waits(editing = false), false, "No field, nothing to wait for")
    same(waits(restarting = true), false, "The same box starting again keeps what it had")
    same(waits(exact = true), false, "Exact typing keeps its own bar")
    same(waits(own = true), false, "TitanKeys' own boxes never wait")
    same(waits(up = true), false, "A box you move to while TitanKeys is up doesn't wait")
    same(WaitForTyping.showEnds(flags = 0, configChange = false), true, "A tap on the box asks outright, and ends the wait")
    same(WaitForTyping.showEnds(flags = 1, configChange = false), false, "An app's hint as its screen opens doesn't")
    same(WaitForTyping.showEnds(flags = 0, configChange = true), false, "Nor does the screen's setup changing")
    // A waiting box is no typing field for the hold: with Scroll assistant off, the keys do nothing there, as outside a box.
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = true), true,
        "A waiting box keeps the block, as with no field")
}
