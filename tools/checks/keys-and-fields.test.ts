import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { homeShortcutsLabel, homeShortcutsNote, scrollLabel, waitLabel } from "../../lib/setting-names";

// 3.0.4's keys and fields: number-only fields (#165), boxes that wait (#134, #147), the home screen's shortcuts (#148), exact
// typing in English (#108), the Android Auto crash (#141) and a swipe trail left on the bar (#168). The decisions themselves have
// JVM checks (tests/modifiers, tests/touchpad-hold, tests/window-callback); these keep the keyboard using them.
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");
const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");
const settings = read("app/settings/index.tsx");

/** The body of the IME's function [name], up to the next function at the same depth. */
function body(name: string): string {
  const start = ime.indexOf(name);
  expect(start).toBeGreaterThan(-1);
  const next = ime.slice(start + name.length).search(/\n    (private |override |internal )?(fun|val|var) /);
  return ime.slice(start, start + name.length + next);
}

test("#165: a number field's letter keys type their numbers before any language, engine or hold sees them", () => {
  const key = body("private fun key(event: KeyEvent): Boolean");
  const number = key.indexOf("if (numberKey(event)) return true");
  expect(number).toBeGreaterThan(key.indexOf("if (field.exact) return exactKey(event)"));
  expect(number).toBeLessThan(key.indexOf("languages.engine?.let"));
  expect(number).toBeLessThan(key.indexOf("inputMethodLetter(event)"));
  expect(body("private fun canHold(event: KeyEvent): Boolean")).toContain("if (numbers != null) return false");
  // Only a field whose class takes nothing but numbers, never exact typing; it ends with its field.
  expect(ime).toContain("numbers = if (editing && !exact) NumberField.of(info.inputType) else null");
  expect(body("override fun onFinishInput()")).toContain("numbers = null");
  // The Num chip, and a resting finger shows the number, not an input method's own letter.
  expect(body("private fun showModifierBar()")).toContain("ModifierBar.of(modifiers, restingKey, shiftShows, number)");
  expect(body("private fun keyPreviewUnderFinger()")).toContain("numbers != null");
});

test("#108: exact typing holds as in English, whatever language is on", () => {
  expect(body("private fun holdKind(event: KeyEvent)")).toContain("!field.exact &&");
  expect(body("private fun heldLetterOf(event: KeyEvent")).toContain("!field.exact &&");
  // Keys go to the app as key events before any input method's letters or engine codes.
  const key = body("private fun key(event: KeyEvent): Boolean");
  expect(key.indexOf("if (field.exact) return exactKey(event)")).toBeLessThan(key.indexOf("languages.engine?.let"));
  expect(key.indexOf("if (field.exact) return exactKey(event)")).toBeLessThan(key.indexOf("inputMethodLetter(event)"));
});

test("#141: a window Android took away doesn't crash the keyboard as it hides or changes size", () => {
  const hide = body("override fun hideWindow()");
  expect(hide).toMatch(/try \{\s+super\.hideWindow\(\)\s+\} catch \(error: IllegalArgumentException\)/);
  const callback = read("android/kotlin/com/titankeys/keyboard/TouchpadWindowCallback.kt");
  expect(callback).toMatch(/override fun onWindowAttributesChanged[\s\S]*catch \(error: IllegalArgumentException\)/);
});

test("#189: an app's own hide cancels every show on its way, the 300 ms fallback included, and keeps its box hidden", () => {
  expect(body("override fun hideWindow()")).toContain("hideAsked()");
  const asked = body("private fun hideAsked()");
  expect(asked).toContain("cancelShowStrip()");
  expect(asked).toContain("hiddenByBack = true");
  expect(body("private fun cancelShowStrip()")).toContain("main.removeCallbacks(forceStrip)");
});

test("#168: a field that closes, or a keyboard that hides, takes the swipe's trail with it", () => {
  expect(body("override fun onFinishInput()")).toContain("strip?.gesture?.swipeCancelled()");
  expect(body("override fun onWindowHidden()")).toContain("strip?.gesture?.swipeCancelled()");
});

test("#134: a waiting box shows nothing and types nothing until a key or a tap", () => {
  const start = body("override fun onStartInput(info: EditorInfo, restarting: Boolean)");
  expect(start).toContain("val forTyping = WaitForTyping.waits(TypingSettings.waitForTyping(this),");
  expect(start).toContain("waitingToType = forTyping || waitingForLauncher || restarting && waitingToType && editing");
  expect(start).toContain("if (waitingToType) hiddenByBack = true");
  // The touchpad types only in a field that doesn't wait, and the hold treats a waiting box as no field.
  expect(ime).toContain("private val typingField get() = editing && !waitingToType");
  expect(ime).toContain("(editing && touchpad.accepts(event)).also { if (it && typingField && !hiddenByApp) motion(event) }");
  expect(body("private val overlayEvent")).toContain("if (it && typingField && !hiddenByApp) {");
  // The hold also treats a box hidden by Back or by its app as no field (#191, #189).
  expect(body("private fun holdWanted()")).toContain("typingShown");
  expect(ime).toContain("private val typingShown get() = TouchpadHold.typingShown(editing, waitingToType, hiddenByBack, hiddenByApp)");
  // A key ends the wait as it ends Back's, and a tap does; an app's hint doesn't.
  expect(body("private fun showStripAfterBack()")).toContain("stopWaiting()");
  const show = body("override fun onShowInputRequested(");
  expect(show).toContain("if (waitingToType) when (WaitForTyping.afterShow(waitingForLauncher, thenWaitsForTyping, flags, configChange))");
  expect(show).toContain("stopWaiting()");
  expect(body("override fun onFinishInput()")).toContain("waitingToType = false");
});

test("#134: a show the waiting box turns down is followed by a hide, so the next show isn't lost", () => {
  const show = body("override fun onShowInputRequested(");
  expect(show.match(/main\.post\(keepWaitHidden\)\s+return false/g)?.length).toBe(2);
  const keep = body("private val keepWaitHidden");
  expect(keep).toContain("if (!waitingToType || !editing || hold.held || waitHiddenFor == fieldStartedAt) return@Runnable");
  expect(keep).toContain("requestHideSelf(0)");
});

test("#181: a home screen's box is no box until the launcher asks for the keyboard", () => {
  const start = body("override fun onStartInput(info: EditorInfo, restarting: Boolean)");
  expect(start).toContain("waitingForLauncher = WaitForTyping.waitsForLauncher(onHome, editing, restarting, exact, upOnHome)");
  // Only TitanKeys up on the home screen already counts as the launcher having asked, read before onHome changes.
  expect(start.indexOf("val upOnHome = onHome && keyboardUp")).toBeLessThan(start.indexOf("onHome = info.packageName"));
  // Its keys go on to the launcher, down and up, and Smart Launcher's keys aren't taken for the keyboard meanwhile.
  expect(ime).toContain("if (!editing || waitingForLauncher || keyCode == KeyEvent.KEYCODE_BACK) {\n            if (keyCode == KeyEvent.KEYCODE_SYM)");
  expect(ime).toContain("if (!editing || waitingForLauncher || keyCode == KeyEvent.KEYCODE_BACK) {\n            val heldRelease");
  expect(body("private fun updateKeyWatch()")).toContain("editing && !waitingForLauncher && currentInputEditorInfo?.packageName == SMART_LAUNCHER");
  // The launcher asking ends it, and the wait ends with its box.
  expect(body("private fun launcherAsked()")).toContain("updateKeyWatch()");
  expect(body("private fun stopWaiting()")).toContain("launcherAsked()");
  expect(body("override fun onFinishInput()")).toContain("waitingForLauncher = false");
  expect(body("override fun onUnbindInput()")).toContain("waitingForLauncher = false");
});

test("#183: keys pressed as a box opens are kept and typed into it once", () => {
  expect(body("private fun noteKeyToApp(event: KeyEvent)")).toContain("gapKeys.wentToApp(currentInputEditorInfo?.packageName");
  const type = body("private fun typeGapKeys(launcher: Boolean = false)");
  // Only into an empty box, so a letter the app put there itself never goes in twice (GapKeys.into decides, with JVM checks);
  // posted so they come before later keys.
  expect(type).toContain("val into = GapKeys.into(launcher, connection?.getTextBeforeCursor(");
  expect(type).toContain("connection?.getTextAfterCursor(1, 0), connection?.getSelectedText(0), passed)");
  expect(type).toContain("GapKeys.Into.Type -> typeKeys(keys)");
  expect(type).toContain("main.post {");
  const start = body("override fun onStartInput(info: EditorInfo, restarting: Boolean)");
  // Only on the home screen: elsewhere a key with no box is the app's shortcut (code review, 2026-12-03).
  expect(start).toContain("if (editing && !restarting && !waitingForLauncher && onHome) typeGapKeys()");
  expect(body("private fun noteKeyToApp(event: KeyEvent)")).toContain("if (onHome && GapKeys.typing(");
});

test("#181 option C: the launcher's own copy of the passed letters is taken over, only once the launcher asks", () => {
  // Only the launcher path takes over; any other box only gets keys when it's empty.
  expect(body("private fun launcherAsked()")).toContain("typeGapKeys(launcher = true)");
  const type = body("private fun typeGapKeys(launcher: Boolean = false)");
  expect(type).toContain("val passed = GapKeys.passed(keys.map { it.getUnicodeChar(it.metaState) })");
  expect(type).toContain("GapKeys.Into.TakeOver -> if (connection?.deleteSurroundingText(passed!!.length, 0) == true) {");
  expect(type).toContain("takenOverFor = fieldStartedAt");
  // The keys go in once the box says it's empty, or after a short wait if it's empty then, and only in that same box.
  expect(body("override fun onUpdateSelection(")).toContain(
    "if (takenOver != null && newStart == 0 && newEnd == 0) main.post { typeTakenOver(emptied = true) }");
  const again = body("private fun typeTakenOver(emptied: Boolean)");
  expect(again).toContain("if (!editing || takenOverFor != fieldStartedAt) return");
  // Letters that can't be typed again go back as they were (code review, 2026-12-03).
  expect(again).toContain("if (waitingForLauncher) return putBack(text)");
  expect(again).toContain("if (read == null) return putBack(text)");
  expect(again).toContain("typeKeys(keys)");
  // A key pressed meanwhile comes after them.
  const key = body("private fun keyDown(keyCode: Int, event: KeyEvent): Boolean");
  expect(key.indexOf("if (takenOver != null) typeTakenOver(emptied = false)")).toBeGreaterThan(
    key.indexOf("if (!editing || waitingForLauncher) noteKeyToApp(event)"));
  expect(key.indexOf("if (takenOver != null) typeTakenOver(emptied = false)")).toBeLessThan(key.indexOf("typedInField = true"));
});

test("#185: the same box started again a moment after TitanKeys was up in it doesn't wait", () => {
  const start = body("override fun onStartInput(info: EditorInfo, restarting: Boolean)");
  expect(start).toContain("lastUp.again(info.packageName, info.fieldId, SystemClock.uptimeMillis())");
  // Both ways TitanKeys goes from a box note it, before the window counts as gone.
  for (const name of ["override fun onWindowHidden()", "override fun onFinishInputView(finishingInput: Boolean)"]) {
    const going = body(name);
    expect(going.indexOf("noteLeftBox()")).toBeGreaterThan(-1);
    expect(going.indexOf("noteLeftBox()")).toBeLessThan(going.indexOf("windowShown = false"));
  }
  expect(body("private fun noteLeftBox()")).toContain("if (windowShown && typingField) lastUp.left(");
});

test("#177: a key press takes a lifted swipe's trail off the bar at once", () => {
  const down = body("private fun keyDown(keyCode: Int, event: KeyEvent): Boolean");
  const pressed = down.indexOf("if (!touchpad.isGestureKey(event) && strip?.gesture?.keyPressed() == true) {");
  expect(pressed).toBeGreaterThan(-1);
  // Every key clears it: the call comes before the first path that takes a key and returns.
  expect(pressed).toBeLessThan(down.indexOf("return"));
  // The touch that carried the trail on and pressed the key draws no more of it, until the next touch lands.
  expect(down.slice(pressed)).toMatch(/^[^}]*swipeCarried = false\s+touchPressedKey = true/);
  expect(body("private fun showSwipe()")).toContain("if (touchPressedKey || inPractice ||");
  const motion = body("private fun motion(event: MotionEvent)");
  expect(motion.indexOf("touchPressedKey = false")).toBeGreaterThan(motion.indexOf("MotionEvent.ACTION_DOWN -> {"));
  expect(motion.indexOf("touchPressedKey = false")).toBeLessThan(motion.indexOf("cursor.resume(first"));
  // Every key reaches keyDown: the Back service's watch hands the keys it takes to onKeyDown, which always goes through keyDown.
  expect(body("private fun timedKeyDown(keyCode: Int, event: KeyEvent): Boolean")).toContain("return keyDown(keyCode, event)");
  const display = read("android/kotlin/com/titankeys/keyboard/GestureDisplay.kt");
  // A carried touch is a press by how far it went from its landing, not by how many points it added.
  expect(display).toContain("val press = !leaving && carried && carryReach < PRESS_REACH");
  expect(display).not.toContain("drawnSinceCarry");
});

test("#134 and #148: the settings, their defaults and where they show", () => {
  const typing = read("android/kotlin/com/titankeys/engine/TypingSettings.java");
  expect(typing).toContain('return preferences(context).getBoolean("wait_for_typing", false);');
  // Off by default (owner, 2026-12-02, round 2 review: "Keep the home screen's shortcuts is off by default").
  expect(typing).toContain("return preferences(context).getBoolean(HOME_SHORTCUTS, false);");
  // Settings > Swiping and touchpad (#173): right under Scroll assistant, and only while it's off. The wait is about when the
  // bar shows, so it's in The bar, after its hiding (owner, 2026-12-02, round 2), with its NEW pill.
  const touchpad = read("app/settings/touchpad.tsx");
  expect(touchpad).not.toContain("label={waitLabel}");
  const bar = read("app/settings/bar.tsx");
  expect(bar.indexOf("<Toggle label={waitLabel} badge={badge(settings, \"waitForTyping\")}")).toBeGreaterThan(bar.indexOf("href=\"/settings/hidden-bar\""));
  expect(bar).toContain('useOpened(result.status === "ready" ? result.data : null, "/settings/bar");');
  const scroll = touchpad.indexOf("<Toggle label={scrollLabel}");
  const home = touchpad.indexOf("{settings.touchpadOnlyInFields && <Toggle label={homeShortcutsLabel}");
  expect(scroll).toBeGreaterThan(-1);
  expect(home).toBeGreaterThan(scroll);
  expect(touchpad.slice(scroll, home).match(/<Toggle/g)?.length).toBe(1);
  expect(homeShortcutsLabel).toBe("Keep the home screen's shortcuts");
  // A sub-setting of Scroll assistant, worded as the fix to turn on, saying Scroll assistant stays on for the home screen
  // (owner, 2026-12-02); nothing between it and Scroll assistant.
  expect(homeShortcutsNote).toMatch(/^Turn this on if .*aren't working\./);
  expect(homeShortcutsNote).toContain("Scroll assistant stays on for the home screen");
  // TitanTools is the other way (owner, 2026-12-02).
  expect(homeShortcutsNote).toMatch(/TitanTools\.$/);
  expect(touchpad.slice(scroll, home)).not.toContain("<Needs");
  expect(waitLabel).toBe("Wait for me to start typing");
  expect(read("app/settings/guide-boring.tsx")).toContain(homeShortcutsLabel);
  expect(scrollLabel).toBe("Scroll assistant");
});

test("#148: the home screen lets go with no field, and the hold is back with the next app", () => {
  const start = body("override fun onStartInput(info: EditorInfo, restarting: Boolean)");
  expect(start).toContain("onHome = info.packageName != null && info.packageName == launcherPackage()");
  // Each start puts the overlay and the hold where the app in front needs them.
  expect(start.indexOf("onHome =")).toBeLessThan(start.indexOf("updateOverlay(raise = editing)"));
  expect(start.indexOf("onHome =")).toBeLessThan(start.lastIndexOf("updateHold()"));
  expect(ime).toContain("private fun homeFree() = onHome && TypingSettings.homeShortcuts(this)");
  expect(body("private fun holdWanted()")).toContain("homeFree()");
  // An empty home search waits for a key, with the setting that keeps the bar off it.
  expect(start).toContain("onHome && TypingSettings.launcherHidesBar(this) && info.initialSelStart <= 0");
  expect(body("private val overlaySetting")).toContain("TypingSettings.HOME_SHORTCUTS");
});
