package com.titankeys.keyboard

fun main() {
    keyMappersReplayIsAnEcho()
    aQuickSecondPushIsNotAnEcho()
    aStaleShownFlagIsNotOnScreen()
    anAppsOwnHideStays()
    println("Back rule checks passed")
}

private fun same(actual: Any?, expected: Any?, message: String) {
    if (actual != expected) throw AssertionError("$message\n  expected: $expected\n  actual:   $actual")
}

private fun keyMappersReplayIsAnEcho() {
    same(BackRule.isEcho(downAt = 1015, releasedAt = 1000), true, "Key Mapper's replay 15 ms after the release must be kept")
    same(BackRule.isEcho(downAt = 1000, releasedAt = 1000), true, "A replay at the release itself must be kept")
}

private fun aQuickSecondPushIsNotAnEcho() {
    same(BackRule.isEcho(downAt = 1050, releasedAt = 1000), false, "A push 50 ms after the release is a new Back")
    same(BackRule.isEcho(downAt = 1200, releasedAt = 1000), false, "A quick second push must not be eaten")
    same(BackRule.isEcho(downAt = 990, releasedAt = 1000), false, "A push before the release is no replay of it")
    same(BackRule.isEcho(downAt = 0, releasedAt = Long.MIN_VALUE / 2), false, "No handled Back yet: nothing is an echo")
}

/** #189: Google Maps hid the keyboard, started its box again, and TitanKeys came back up: the app's hide now stays. */
private fun anAppsOwnHideStays() {
    same(AppHide.isAppsOwn(editing = true, exact = false, hiddenByUs = false, recycling = false, stale = false), true,
        "Maps hiding the keyboard in its box is the app's own hide")
    same(AppHide.isAppsOwn(editing = true, exact = false, hiddenByUs = true, recycling = false, stale = false), false, "Back's is ours")
    same(AppHide.isAppsOwn(editing = true, exact = false, hiddenByUs = false, recycling = true, stale = false), false, "Teams' recycle is ours")
    same(AppHide.isAppsOwn(editing = true, exact = false, hiddenByUs = false, recycling = false, stale = true), false,
        "A late hide from the previous app is shown over, as before")
    same(AppHide.isAppsOwn(editing = true, exact = true, hiddenByUs = false, recycling = false, stale = false), false,
        "Exact typing's apps keep their own way: a key brings the bar back")
    same(AppHide.isAppsOwn(editing = false, exact = false, hiddenByUs = false, recycling = false, stale = false), false, "No box, nothing")
    val hide = AppHide()
    hide.hid("com.google.android.apps.maps", 7, 1000)
    same(hide.keepsHidden("com.google.android.apps.maps", 7, restarting = true, now = 1330), true,
        "Maps starting its box again 0.33 s later keeps it hidden")
    same(hide.keepsHidden("com.google.android.apps.maps", 7, restarting = true, now = 60_000), true, "a restart any time later too")
    same(hide.keepsHidden("com.google.android.apps.maps", 7, restarting = false, now = 2000), true, "and a new start of that box soon after")
    same(hide.keepsHidden("com.google.android.apps.maps", 7, restarting = false, now = 10_000), false,
        "Coming back to the box later shows the bar as any box")
    same(hide.keepsHidden("com.google.android.apps.maps", 8, restarting = false, now = 1100), false, "Another box shows the bar")
    same(hide.keepsHidden("other.app", 7, restarting = true, now = 1100), false, "Another app too")
    hide.clear()
    same(hide.keepsHidden("com.google.android.apps.maps", 7, restarting = true, now = 1100), false, "After a tap it's a box as any other")
}

private fun aStaleShownFlagIsNotOnScreen() {
    same(BackRule.onScreen(inputViewShown = true, windowShown = false), false, "A stale shown flag must not take Back")
    same(BackRule.onScreen(inputViewShown = true, windowShown = true), true, "A shown keyboard takes Back")
    same(BackRule.onScreen(inputViewShown = false, windowShown = true), false, "No input view: Back is the app's")
}
