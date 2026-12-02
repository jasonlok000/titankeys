import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { flickPickNote } from "../../lib/setting-names";

// The gestures in every language (owner, 2026-11-16): double space, three Space taps and the delete flick. The JVM checks run the
// rules (tests/delete-hold, tests/cursor, tests/autocorrect, tests/languages); these keep the keyboard wired to them.
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");
const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");

test("a flick with a code pending clears the code and leaves the field alone", () => {
  const start = ime.indexOf("if (outcome.deletesWord) {");
  const flick = ime.slice(start, ime.indexOf("val before = currentInputConnection?.getTextBeforeCursor(FLICK_REACH, 0)", start));
  expect(flick).toContain("val choices = openPicker() as? LanguagePicker.Choices");
  expect(flick).toContain("val state = engine?.flickComposition(choices.state)");
  expect(flick).toMatch(/if \(state != null\) engineState\(state\) else \{\s*engine\?\.reset\(\)\s*closePicker\(\)\s*\}\s*if \(choices\.state\.composing\) \{[\s\S]*?return\s*\}/);
});

test("double space types the language's own full stop, and the words come from the language's breaks", () => {
  expect(ime).toContain("composer.fullStopMark = { languages.current.rules.fullStop }");
  // The words come from one place, [wordBreaker]: ICU's, and in Chinese and Japanese the units as picked first (PickedWords).
  expect(ime).toContain("editor.wordBreaker = ::wordBreaker");
  expect(ime).toContain("ChineseKeys.isChinese(languages.current)) return PickedWords.CHARACTERS");
  expect(ime).toContain("val icu = IcuWords.of(languages.current.javaLocale)");
  const composer = read("android/kotlin/com/titankeys/keyboard/Composer.kt");
  // The full stop is the only place double Space's mark comes from: no "." of its own.
  expect(composer).not.toContain('".$spaces"');
  expect(composer).toContain("if (mark.endsWith(\" \")) mark.trimEnd() + spaces else mark");
  // Three Space taps pick a word with the same breaks.
  expect(ime).toContain("WordSelection.atOrBefore(text, start, end, breaks)");
  expect(ime).toContain("val breaks = wordBreaker()");
  // A slide starts from the same word and steps by the same words.
  expect(ime).toContain("WordSelection.at(text, start, end, breaks)");
  expect(ime).toContain("direction, breaks)");
});

test("a held delete takes the same composition steps as flicks before editing the field", () => {
  const start = ime.indexOf("val word = heldWords.next()");
  const step = ime.slice(start, ime.indexOf("val selected = selectionToDelete()", start));
  expect(step).toContain("val state = languages.engine?.flickComposition(choices?.state)");
  expect(step).toContain("engineState(state)");
  expect(step).toContain("strip?.gesture?.wordDeleted(SystemClock.uptimeMillis(), 1)");
  expect(step).toContain("return@enqueue");
});

test("language and field changes select the touch gestures the keyboard can use", () => {
  expect(ime).toContain("val words = field.words && english && TypingSettings.swipeTyping(this)");
  expect(ime).toContain("val deletes = field.words && TypingSettings.deleteFlick(this)");
  expect(ime).toContain("words && deletes -> Contact.Swipes.WordsAndDeletes");
  expect(ime).toContain("words -> Contact.Swipes.WordsOnly");
  expect(ime).toContain("deletes -> Contact.Swipes.DeletesOnly");
  expect(ime).toContain("!panelOpen && open == Overlays.Open.Choices -> Contact.Paging.Choices");
  expect(ime).toContain("Overlays.paging(open, panelOpen) -> Contact.Paging.PagesOnly");
  expect(ime).toContain("if (!altOrPanel && !outcome.deletesWord && pageChoices(outcome.points)) return");
  expect(ime).toContain("val allowed = if (outcome.deletesWord) contact.deleteFlicks else contact.wordSwipes");
});

test("page-only overlays take over from Space gestures already underway", () => {
  expect(ime).toContain("val gestureCounts = cursorControl && !altOrPanel && contact.cursorEligible");
  const start = ime.indexOf("private fun setPaging()");
  const paging = ime.slice(start, ime.indexOf("private fun closePicker()", start));
  expect(paging).toContain("val previous = contact.paging");
  expect(paging).toContain("if (previous != Contact.Paging.PagesOnly && contact.paging == Contact.Paging.PagesOnly) endCursor(typeHeldTaps = false)");
  const end = ime.indexOf("private fun endCursor(");
  const cancel = ime.slice(end, ime.indexOf("private fun stopCursor()", end));
  expect(cancel).toContain("stopCursor()");
  expect(cancel).toContain("cursorGesture.cancel(SystemClock.uptimeMillis())");
  expect(cancel).toContain("finishHeldTaps(type = typeHeldTaps)");
});

test("flick up to pick a word is its own setting, on by default, never with swiping on, and picks only the bar's three words (#118)", () => {
  // #118 final (owner, 2026-12-02): unreliable with swiping on, so with swiping on there's no pick flick at all; a stored "on"
  // with swiping on behaves as off.
  expect(ime).toContain("contact.pickFlicks = field.words && TypingSettings.flickPickOn(this)");
  const typing = read("android/kotlin/com/titankeys/engine/TypingSettings.java");
  expect(typing).toMatch(/public static boolean flickPickOn\(Context context\) \{\s*return flickPick\(context\) && !swipeTyping\(context\);\s*\}/);
  // A pick that took a word plays the delete flick's feel (owner, 2026-12-02) and counts for Sharing.
  expect(ime).toMatch(/if \(outcome\.picks >= 0\) \{\s*if \(!altOrPanel && openPicker\(\) == null && showSuggestions\(\) && strip\?\.pickByFlick\(outcome\.picks\) == true\) \{\s*haptics\.play\(Haptic\.PickFlick\)\s*tally\("gesture\.flickPick"\)\s*\}\s*return\s*\}/);
  // While a stroke may be a flick up, it glows under its word, crunches, and shows no word swipe's trail.
  expect(ime).toContain("pickFeel.begin(!altOrPanel && contact.pickFlicks, anywhere = !contact.wordSwipes)");
  expect(ime).toContain("gesture.pickFlickGlow(pickFeel.place, pickFeel.strength, now)");
  expect(ime).toContain("haptics.move(samples, flickCrunch.crunching, pickFeel.showing)");
  expect(ime).toContain("|| pickFeel.showing) {");
  // Before the engine's paging, so a pick never turns a page.
  expect(ime.indexOf("if (outcome.picks >= 0) {")).toBeLessThan(ime.indexOf("pageChoices(outcome.points)) return"));
  expect(typing).toContain('return preferences(context).getBoolean("flick_pick", true);');
  expect(read("android/kotlin/com/titankeys/keyboard/SettingsReset.kt")).toContain('"flick_pick"');
  expect(read("android/kotlin/com/titankeys/keyboard/RawLog.kt")).toContain('"flickPick" to TypingSettings.flickPick(context),');
  const adapters = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  expect(adapters).toContain('.put("flickPick", TypingSettings.flickPick(activity))');
  expect(adapters).toContain('"flickPick" -> TypingSettings.flickPick(activity, value as Boolean)');
  // The switch shows off and can't be turned on while swipe typing is on, with a line saying why.
  const gestures = read("app/settings/gestures.tsx");
  expect(gestures).toContain("<Toggle label={flickPickLabel} badge={badge(settings, \"flickPick\")} subtitle={flickPickNote(settings.swipeTyping)}");
  expect(gestures).toContain("value={settings.flickPick && !settings.swipeTyping} disabled={settings.swipeTyping}");
  expect(flickPickNote(true)).toContain("swipe typing is on");
  expect(flickPickNote(false)).not.toContain("swipe");
  // A pick is never part of a word.
  expect(read("android/kotlin/com/titankeys/keyboard/SwipePieces.kt")).toMatch(/if \(outcome\.picks >= 0\) \{\s*last = null\s*return outcome\s*\}/);
});
