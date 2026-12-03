// Exact typing's panel works like the Sym panel (#176, owner 2026-12-02). Its rules are checked on the JVM (tests/exact-panel);
// these read the source for the wiring no Kotlin check can reach: the symbols are a Sym panel of its own, the touchpad reaches
// it through the Sym panel's own code, and the bar has no "More".
import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";

const root = join(import.meta.dir, "../..");
const read = (name: string) => readFileSync(join(root, "android/kotlin/com/titankeys/keyboard", name), "utf8");

test("the panel's band of groups is a Sym panel's own, so its groups sit where the Sym panel's do", () => {
  const panel = read("ExactPanel.kt");
  expect(panel).toContain("SymPanel(context,");
  expect(panel).toContain("exact = true,");
  expect(panel).toContain("panel?.mode = Modifiers.Panel.Symbols");
  // No band of its own: the symbols' grid follows the Sym panel's open group.
  expect(panel).not.toMatch(/drawBand|BAND_SLOTS/);
  expect(panel).toContain("it.rendered = { followGroup() }");
  // In exact typing the Sym panel's cells hide, and a resting finger marks nothing.
  const sym = read("SymPanel.kt");
  expect(sym).toContain("if (exact) grid.visibility = INVISIBLE");
  expect(sym).toContain("if (field == value || exact) return");
});

test("the touchpad reaches the panel through the Sym panel's own resting finger and bottom row", () => {
  const ime = read("TitanKeysIme.kt");
  expect(ime).toContain("if (field.exact && !panelOpen) return exactTouchpad(event)");
  expect(ime).toContain("private val touchPanel: SymPanel? get() = if (exactPanelOpen) exactPanel?.touchPanel else panel");
  // hover, which picks a group from the bottom row and marks a key under a resting finger, works on touchPanel throughout.
  const start = ime.indexOf("private fun hover(event: MotionEvent, samples: List<Sample>): Boolean {");
  const hover = ime.slice(start, ime.indexOf("\n    }\n", start));
  expect(hover).toContain("touchPanel?.hasCategories == true");
  expect(hover).toContain("touchPanel?.pickCategory(last.x)");
  expect(hover).not.toMatch(/\bpanel\?\./);
  expect(ime).toContain("if (exactPanel?.touchPanel != null && hover(event, samples)) return exactTouch.cancel()");
  // The touchpad hears the phone's keys, so a touch during a key press is no swipe.
  expect(ime).toContain("if (field.exact) exactTouch.key(keyCode, true, event.eventTime, event.downTime)");
  expect(ime).toContain("if (field.exact) exactTouch.key(keyCode, false, event.eventTime)");
});

test("only Sym and Back reach the panel from the phone's keys", () => {
  const ime = read("TitanKeysIme.kt");
  expect(ime).toContain("val taken = ExactKeys.panelKey(code, modifiers.alt != Modifiers.Level.Off, exactPanelOpen && backShown) ?: return false");
  expect(ime).toContain("when (ExactKeys.sym(exactPanel?.shown?.takeIf { exactPanelOpen }))");
});

test("exact typing's bar has no More", () => {
  expect(read("ExactBar.kt")).not.toContain("exact_bar_more");
  expect(readFileSync(join(root, "android/src/main/res/values/strings.xml"), "utf8")).not.toContain("exact_bar_more");
});
