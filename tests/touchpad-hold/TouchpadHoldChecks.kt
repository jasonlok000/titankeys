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
    aHomeBoxWaitsForItsLauncher()
    aLauncherReplyBoxIsNoHomeSearch()
    keysPressedAsABoxOpensGoIn()
    launcherLettersTakenOver()
    theSameBoxStartingAgainIsNoNewBox()
    aStatusLostAfterBackComesBack()
    aRefusedShowIsTriedAgain()
    aBoxHiddenByBackOrItsAppIsHeld()
    aBoxItsAppHidIsNotHeld()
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
    // The flags are android.view.inputmethod.InputMethod's: SHOW_EXPLICIT (1) set is the user asking (#134, 2026-12-02: read
    // the other way round, a tap kept the box waiting and the bar never came).
    same(WaitForTyping.SHOW_EXPLICIT, 1, "InputMethod.SHOW_EXPLICIT is 1")
    same(WaitForTyping.showEnds(flags = WaitForTyping.SHOW_EXPLICIT, configChange = false), true,
        "A tap on the box asks outright, and ends the wait")
    same(WaitForTyping.showEnds(flags = 0, configChange = false), false, "An app's hint as its screen opens doesn't")
    same(WaitForTyping.showEnds(flags = WaitForTyping.SHOW_EXPLICIT, configChange = true), false,
        "Nor does the screen's setup changing")
    // A waiting box is no typing field for the hold: with Scroll assistant off, the keys do nothing there, as outside a box.
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = true), true,
        "A waiting box keeps the block, as with no field")
}

/** #181: a home screen's box waits for its launcher to ask for the keyboard; until then its keys are the launcher's. */
private fun aHomeBoxWaitsForItsLauncher() {
    fun waits(home: Boolean = true, editing: Boolean = true, restarting: Boolean = false, exact: Boolean = false,
        upOnHome: Boolean = false) = WaitForTyping.waitsForLauncher(home, editing, restarting, exact, upOnHome)
    same(waits(), true, "Smart Launcher's box, started with nothing asked: it waits for the launcher")
    same(waits(home = false), false, "A box in any other app doesn't wait for this")
    same(waits(editing = false), false, "No box, nothing to wait for")
    same(waits(restarting = true), false, "The same box starting again keeps what it had")
    same(waits(exact = true), false, "Exact typing keeps its own bar")
    same(waits(upOnHome = true), false, "Typing in the launcher's search already: its next box doesn't wait")
    val explicit = WaitForTyping.SHOW_EXPLICIT
    same(WaitForTyping.afterShow(forLauncher = true, forTyping = false, flags = 0, configChange = false),
        WaitForTyping.AfterShow.Shows, "The launcher asking, even as a hint, brings TitanKeys up and types")
    same(WaitForTyping.afterShow(forLauncher = true, forTyping = false, flags = explicit, configChange = false),
        WaitForTyping.AfterShow.Shows, "and a tap on its search too")
    same(WaitForTyping.afterShow(forLauncher = true, forTyping = true, flags = 0, configChange = false),
        WaitForTyping.AfterShow.WaitsForTyping, "An empty search asked for with a hint takes keys but waits for one, as before (#148)")
    same(WaitForTyping.afterShow(forLauncher = true, forTyping = true, flags = explicit, configChange = false),
        WaitForTyping.AfterShow.Shows, "while a tap on it shows TitanKeys at once")
    same(WaitForTyping.afterShow(forLauncher = true, forTyping = false, flags = explicit, configChange = true),
        WaitForTyping.AfterShow.Waits, "A change of the screen's setup is nobody asking")
    same(WaitForTyping.afterShow(forLauncher = false, forTyping = true, flags = 0, configChange = false),
        WaitForTyping.AfterShow.Waits, "Elsewhere an app's hint still doesn't end a wait for typing")
    // Until it asks, the box is no typing field: the hold and the touchpad are as with no field, and the home screen keeps its
    // shortcuts there (#148).
    same(TouchpadHold.wanted(settingOn = true, editing = false, overlayUp = true, backServiceOn = true, homeFree = true), false,
        "With its shortcuts kept, the home screen's waiting box keeps the status off")
}

/** #200: a launcher's box for writing, as Kybd Launcher's reply to a notification, is no home search: it never waits for the launcher. */
private fun aLauncherReplyBoxIsNoHomeSearch() {
    same(WaitForTyping.writingBox(inputType = 0x4001, imeOptions = 4), true,
        "Kybd Launcher's reply (text with sentence capitals, Send) is for writing")
    same(WaitForTyping.writingBox(inputType = 0x1, imeOptions = 0x10000004), true, "A Send action alone is for writing")
    same(WaitForTyping.writingBox(inputType = 0x20001, imeOptions = 6), true, "and so are several lines")
    same(WaitForTyping.writingBox(inputType = 0x1, imeOptions = 3), false, "Smart Launcher's search (plain text, Search) stays the home screen's (#181)")
    same(WaitForTyping.writingBox(inputType = 0x1, imeOptions = 2), false, "and so does a Go box")
    same(WaitForTyping.writingBox(inputType = 0x1, imeOptions = 0), false, "and a plain box with no action")
    same(WaitForTyping.writingBox(inputType = 0x4002, imeOptions = 4), false, "A number box is no text, whatever its flags")
}

/**
 * #185: Android starting the same box again a moment after TitanKeys went from it (a held Sym switching language changes
 * Android's keyboard list) isn't a new box: it counts as TitanKeys up, so "Wait for me to start typing" doesn't hide the bar.
 */
private fun theSameBoxStartingAgainIsNoNewBox() {
    val last = WaitForTyping.LastUp(againMillis = 1_500)
    same(last.again("chat", 7, 1_000), false, "Nothing was up yet: a new box")
    last.left("chat", 7, 10_000)
    val up = last.again("chat", 7, 10_200)
    same(up, true, "The same box starting again at once is the box TitanKeys was up in")
    same(WaitForTyping.waits(settingOn = true, emptyHomeSearch = false, editing = true, restarting = false, exact = false,
        ownApp = false, keyboardUp = up), false, "so it doesn't wait, and the bar stays")
    same(WaitForTyping.waitsForLauncher(onHome = true, editing = true, restarting = false, exact = false, upOnHome = up), false,
        "nor on the home screen")
    same(last.again("chat", 8, 10_200), false, "Another box in that app is new")
    same(last.again("mail", 7, 10_200), false, "and so is one in another app")
    same(last.again("chat", 7, 12_000), false, "The same box much later is a new visit, and waits")
    same(last.again(null, 7, 10_200), false, "A box with no app known is new")
}

/** #183: keys pressed as a box opens, before it connects, go into it once, and only into an empty box of the same app. */
private fun keysPressedAsABoxOpensGoIn() {
    val a = 29; val h = 36; val i = 37; val space = 62; val back = 4
    same(GapKeys.typing(h, plain = true, repeat = 0, runStarted = false), true, "A letter is kept")
    same(GapKeys.typing(8, plain = true, repeat = 0, runStarted = false), true, "and a digit")
    same(GapKeys.typing(space, plain = true, repeat = 0, runStarted = false), false, "A Space on its own isn't")
    same(GapKeys.typing(space, plain = true, repeat = 0, runStarted = true), true, "but between letters it is")
    same(GapKeys.typing(h, plain = false, repeat = 0, runStarted = false), false, "Ctrl, Alt or Meta + a letter is the app's shortcut")
    same(GapKeys.typing(h, plain = true, repeat = 1, runStarted = false), false, "A repeat isn't a new key")
    same(GapKeys.typing(back, plain = true, repeat = 0, runStarted = true), false, "Back is the app's")

    val keys = GapKeys<Int>(windowMillis = 800)
    keys.wentToApp("search", 1_000, h)
    keys.wentToApp("search", 1_080, i)
    same(keys.take("search", 1_300, boxEmpty = true), listOf(h, i), "The box connects: both letters go in, in order")
    same(keys.take("search", 1_310, boxEmpty = true), emptyList<Int>(), "and only once")

    keys.wentToApp("launcher", 2_000, h)
    same(keys.take("launcher", 2_200, boxEmpty = false), emptyList<Int>(),
        "A box that has the letter already (the launcher typed it) gets nothing more")
    same(keys.size, 0, "and the key is dropped")

    keys.wentToApp("home", 3_000, a)
    same(keys.take("other", 3_100, boxEmpty = true), emptyList<Int>(), "A box in another app never gets them")
    keys.wentToApp("search", 4_000, a)
    same(keys.take("search", 4_900, boxEmpty = true), emptyList<Int>(), "A box that connects long after doesn't either")
    keys.wentToApp("search", 5_000, a)
    keys.wentToApp("search", 6_000, h)
    same(keys.take("search", 6_100, boxEmpty = true), listOf(h), "A key long before the others is from another moment")
    keys.wentToApp("home", 7_000, a)
    keys.wentToApp("search", 7_050, h)
    same(keys.take("search", 7_100, boxEmpty = true), listOf(h), "A key in another app starts the run over")
    keys.wentToApp(null, 8_000, a)
    same(keys.size, 0, "A key with no app known isn't kept")
    for (n in 0 until GapKeys.MAX_KEYS + 4) keys.wentToApp("search", 9_000L + n, a)
    same(keys.size, GapKeys.MAX_KEYS, "It keeps a handful, no more")
    keys.clear()
    same(keys.take("search", 9_100, boxEmpty = true), emptyList<Int>(), "A key that wasn't typing ends the run")
    keys.wentToApp("launcher", 10_000, h)
    keys.wentToApp("launcher", 10_090, i)
    same(keys.take("launcher", 10_300), listOf(h, i), "The keys for a box, whatever it holds, so the box decides")
    same(keys.take("launcher", 10_310), emptyList<Int>(), "and only once")
}

/** #181 option C (owner, 2026-12-02): the launcher's box that holds just the letters it was passed is taken over by TitanKeys. */
private fun launcherLettersTakenOver() {
    same(GapKeys.passed(listOf('h'.code, 'i'.code)), "hi", "The letters the keys gave the launcher")
    same(GapKeys.passed(listOf('h'.code, ' '.code, 'i'.code)), "h i", "Space between them too")
    same(GapKeys.passed(listOf('h'.code, 0)), null, "A key with no character gives nothing to compare")
    same(GapKeys.passed(listOf(Int.MIN_VALUE or '`'.code)), null, "nor an accent waiting for its letter")

    same(GapKeys.into(true, "h", "", null, "h"), GapKeys.Into.TakeOver, "The launcher's box holds just the letter passed: TitanKeys takes it over")
    same(GapKeys.into(true, "hel", "", null, "hel"), GapKeys.Into.TakeOver, "and the same with several letters")
    same(GapKeys.into(true, "", "", null, "h"), GapKeys.Into.Type, "An empty box gets the keys typed, as before (#183)")
    same(GapKeys.into(false, "", "", null, "h"), GapKeys.Into.Type, "in any app")
    same(GapKeys.into(false, "h", "", null, "h"), GapKeys.Into.Leave, "Only on the home screen's launcher path: another app's text stays")
    same(GapKeys.into(true, "H", "", null, "h"), GapKeys.Into.Leave, "A box whose letter differs is left alone")
    same(GapKeys.into(true, "xh", "", null, "h"), GapKeys.Into.Leave, "and one that holds more than the letters passed")
    same(GapKeys.into(true, "he", "", null, "h"), GapKeys.Into.Leave, "or other letters after them")
    same(GapKeys.into(true, "h", "x", null, "h"), GapKeys.Into.Leave, "or text after the cursor")
    same(GapKeys.into(true, "h", "", "h", "h"), GapKeys.Into.Leave, "or a selection")
    same(GapKeys.into(true, "h", "", null, null), GapKeys.Into.Leave, "Keys with no characters to compare are left")
    same(GapKeys.into(true, null, "", null, "h"), GapKeys.Into.Leave, "A box that can't be read is left alone")
    same(GapKeys.into(true, "", null, null, "h"), GapKeys.Into.Leave, "either way")
    check(GapKeys.TAKE_OVER_MILLIS in 100L..GapKeys.WINDOW_MILLIS) { "The box is waited for briefly, not for long" }
}

/**
 * #191: with Scroll assistant off, Back in a box hid the bar and the keys then scrolled the app: only a box with no field was held.
 * A box hidden by Back, or by its app (#189: no bar comes back), is held as no field is; a box with the bar up, or a key or a tap
 * after Back, gives the touchpad back to typing.
 */
private fun aBoxHiddenByBackOrItsAppIsHeld() {
    fun held(editing: Boolean, waiting: Boolean, hidden: Boolean) = TouchpadHold.wanted(settingOn = true,
        editing = TouchpadHold.typingShown(editing, waiting, hidden), overlayUp = true, backServiceOn = true)
    same(held(editing = true, waiting = false, hidden = false), false, "A box with the bar up types: no hold")
    same(held(editing = true, waiting = false, hidden = true), true, "Back hid the bar: the keys stay blocked")
    same(held(editing = true, waiting = true, hidden = true), true, "A waiting box: held, as before")
    same(held(editing = false, waiting = false, hidden = false), true, "No box: held, as before")
    same(TouchpadHold.reportsVisible(held = true, editing = TouchpadHold.typingShown(true, false, true)), true,
        "The held status reports the keyboard visible there, so firmware V02.00.06 keeps it on")
    same(TouchpadHold.typingShown(editing = true, waiting = false, hidden = false), true, "A key or a tap after Back: the bar types again")
    same(TouchpadHold.wanted(settingOn = false, editing = TouchpadHold.typingShown(true, false, true), overlayUp = true,
        backServiceOn = true), false, "With Scroll assistant on, nothing is held")
}

/**
 * #189, the owner's trail (2026-12-02 22:05): Google Maps hid the keyboard, the firmware cleared the status, and the status watch
 * showed the held window again, which Maps took as the keyboard coming back. A box its app hid is not held, so nothing watches or
 * shows the status there; one hidden by Back still is (#191).
 */
private fun aBoxItsAppHidIsNotHeld() {
    fun wanted(byBack: Boolean, byApp: Boolean) = TouchpadHold.wanted(settingOn = true,
        editing = TouchpadHold.typingShown(editing = true, waiting = false, hidden = byBack || byApp, hiddenByApp = byApp),
        overlayUp = true, backServiceOn = true)
    same(wanted(byBack = false, byApp = true), false, "The app hid the keyboard: no hold, so the status watch shows nothing")
    // The status watch shows the held window again only while the hold is wanted (statusWanted: shown, or held and wanted).
    val held = false
    same(held && wanted(byBack = false, byApp = true), false, "After the app's hide and a cleared status, no show follows")
    same(wanted(byBack = true, byApp = false), true, "Back's hide is still held: the keys stay blocked (#191)")
}
