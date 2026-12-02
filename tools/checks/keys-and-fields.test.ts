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

test("#168: a field that closes, or a keyboard that hides, takes the swipe's trail with it", () => {
  expect(body("override fun onFinishInput()")).toContain("strip?.gesture?.swipeCancelled()");
  expect(body("override fun onWindowHidden()")).toContain("strip?.gesture?.swipeCancelled()");
});

test("#134: a waiting box shows nothing and types nothing until a key or a tap", () => {
  const start = body("override fun onStartInput(info: EditorInfo, restarting: Boolean)");
  expect(start).toContain("waitingToType = WaitForTyping.waits(TypingSettings.waitForTyping(this),");
  expect(start).toContain("if (waitingToType) hiddenByBack = true");
  // The touchpad types only in a field that doesn't wait, and the hold treats a waiting box as no field.
  expect(ime).toContain("private val typingField get() = editing && !waitingToType");
  expect(ime).toContain("(editing && touchpad.accepts(event)).also { if (it && typingField) motion(event) }");
  expect(body("private val overlayEvent")).toContain("if (it && typingField) {");
  expect(body("private fun holdWanted()")).toContain("typingField");
  // A key ends the wait as it ends Back's, and a tap does; an app's hint doesn't.
  expect(body("private fun showStripAfterBack()")).toContain("stopWaiting()");
  const show = body("override fun onShowInputRequested(");
  expect(show).toContain("if (waitingToType && !WaitForTyping.showEnds(flags, configChange)) return false");
  expect(show).toContain("stopWaiting()");
  expect(body("override fun onFinishInput()")).toContain("waitingToType = false");
});

test("#134 and #148: the settings, their defaults and where they show", () => {
  const typing = read("android/kotlin/com/titankeys/engine/TypingSettings.java");
  expect(typing).toContain('return preferences(context).getBoolean("wait_for_typing", false);');
  expect(typing).toContain("return preferences(context).getBoolean(HOME_SHORTCUTS, true);");
  // Settings > Swiping and touchpad (#173): right under Scroll assistant, and only while it's off; then the wait.
  const touchpad = read("app/settings/touchpad.tsx");
  expect(touchpad).toContain("label={waitLabel}");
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
