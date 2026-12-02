import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";

// Settings > Setup checks the phone's own settings for the Sym key, the fn key and each app's Sliding Mode. TitanKeys only
// reads them: changing system settings is never its job.
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");
const checks = read("android/kotlin/com/titankeys/keyboard/PhoneChecks.kt");

test("the phone checks only read", () => {
  expect(checks).not.toMatch(/Settings\.(System|Global|Secure)\.put/);
  expect(checks).not.toMatch(/getMethod\("set"/);
  expect(checks).toContain('persist.sys.agui_smart_${key.id}_key');
  expect(checks).toContain('"persist.sys.touchpad_forcescroll"');
});

test("a key is judged by its function too, and the bar warns at most once a day (#116)", () => {
  const keyCheck = read("android/kotlin/com/titankeys/keyboard/KeyCheck.kt");
  // The owner's fn key on Programmable key > Sym key passed when only the mode was read (2026-11-24).
  expect(checks).toContain('"${key.id}_programmable_key_function"');
  expect(checks).toContain("KeyCheck.of(key == Key.Sym, programmable, function)");
  for (const row of ["| 0     | None", "| 1     | Ctrl key |", "| 2     | Sym key  |", "| 5     | Tab key  |", "| 7     | Shift key |", "| 8     | Alt key  |"])
    expect(keyCheck).toContain(row);
  expect(keyCheck).toContain("val right = if (sym) function == SYM else function == CTRL || function == NONE");
  expect(keyCheck).toContain('"$key isn\'t a Programmable key"');
  expect(keyCheck).toContain('"$key types another key" else "$key types $name"');
  expect(keyCheck).toContain('SYM_PATH = "Sym key > Programmable key > Sym key"');
  expect(keyCheck).toContain('FN_PATH = "fn key > Programmable key > Ctrl key"');
  expect(keyCheck).toContain("now - last >= DAY_MILLIS");
  expect(checks).toContain("KeyCheck.warningDue(");
  // fn is always Ctrl: the warning no longer waits on a setting.
  const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");
  expect(ime).not.toContain("fnAsCtrl");
  expect(ime).toContain("for (key in listOf(PhoneChecks.Key.Fn, PhoneChecks.Key.Sym))");
  expect(ime).toContain("PhoneChecks.shortcutKeysPage(this)");
  // Setup names what's wrong.
  const setup = read("app/settings/setup.tsx");
  expect(setup).toContain('settings.fnKeyProblem || "To do"');
  expect(setup).toContain('settings.symKeyProblem || "To do"');
});

test("Setup shows each phone setting as a step that opens its page", () => {
  const setup = read("app/settings/setup.tsx");
  for (const step of ["Sym works as Sym", "fn works as Ctrl", "fn key > Programmable key > Ctrl key", "Sym key > Programmable key > Sym key"]) expect(setup).toContain(step);
  expect(setup).toContain('openSetupStep("shortcutKeys")');
  expect(setup).toContain('openSetupStep("scrollAssistant")');
  // Scroll assistant and each app's Sliding Mode 1 are one step (owner, 2026-11-14: the second row was "redundant").
  expect(setup).not.toContain("Sliding Mode 1 in your apps");
  expect(setup).toContain("status(settings.scrollAssistant && outside.length === 0)");
  // The Shortcut keys page is the app's entry, as the phone's Settings opens it: its first MAIN activity crashed without a key.
  expect(checks).toContain('private const val SHORTCUT_KEYS_ENTRY = "$SHORTCUT_KEYS.ui.EntryAppActivity"');
  expect(checks).not.toContain("Intent(Intent.ACTION_MAIN).setPackage(SHORTCUT_KEYS)");
  const adapter = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  for (const field of ['"symKey"', '"fnKey"', '"outsideSlidingMode"', '"shortcutKeys"']) expect(adapter).toContain(field);
});

test("the keyboard notes each app's Sliding Mode, and the app can see the Shortcut keys page", () => {
  const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");
  // Two readings per field, early and late, and a Sliding Mode 1 touch from the touchpad (tests/sliding-mode has the rules).
  expect(ime).toContain("main.postDelayed({ readSlidingMode(sample, late = false) }, SLIDING_CHECK_MILLIS)");
  expect(ime).toContain("main.postDelayed({ readSlidingMode(sample, late = true) }, SLIDING_CONFIRM_MILLIS)");
  expect(ime).toContain("private const val SLIDING_CONFIRM_MILLIS = 3000L");
  expect(ime).toContain("field.negative(sample, reading, sameField)");
  expect(ime).toContain("it.resume(app, info.fieldId, currentInputConnection, restarting)");
  expect(ime).toContain("noteSlidingInteraction()");
  expect(ime).toMatch(/private fun motion\(event: MotionEvent\) \{\s+noteSlidingTouch\(event\)/);
  expect(read("android/kotlin/com/titankeys/keyboard/Touchpad.kt")).toContain("fun sentAsScreenTouch(event: MotionEvent)");
  expect(read("android/src/main/AndroidManifest.xml")).toContain('<package android:name="com.agui.shortcutsettings" />');
});

test("the first list, which misread Chrome and Settings, is never read again", () => {
  expect(checks).toContain('private const val OLD_OUTSIDE_SLIDING = "outside_sliding_mode_1"');
  expect(checks).toContain('private const val OUTSIDE_SLIDING = "outside_sliding_mode"');
  expect(checks).not.toContain("getStringSet(OLD_OUTSIDE_SLIDING");
  expect(checks).toContain("SlidingModeList.restored(outside, suspects, version)");
  expect(checks).toContain(".putInt(SLIDING_EVIDENCE, SlidingModeList.EVIDENCE_VERSION)");
  expect(checks).toContain(".remove(OLD_OUTSIDE_SLIDING)");
});

test("Display over other apps and Accessibility try TitanKeys' own page first, then the list", () => {
  const setup = read("android/kotlin/com/titankeys/keyboard/PhoneSetup.kt");
  expect(setup).toContain('private const val MANAGE_APP_OVERLAY_PERMISSION = "android.settings.MANAGE_APP_OVERLAY_PERMISSION"');
  expect(setup).toMatch(/Intent\(MANAGE_APP_OVERLAY_PERMISSION, [^\n]+\),\s+Intent\(Settings\.ACTION_MANAGE_OVERLAY_PERMISSION/);
  expect(setup).toContain('private const val ACCESSIBILITY_DETAILS_SETTINGS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"');
  expect(setup).toContain("listOf(Intent(ACCESSIBILITY_DETAILS_SETTINGS).putExtra(Intent.EXTRA_COMPONENT_NAME, service), list)");
  expect(setup).toContain("Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU");
  expect(setup).toContain("catch (error: ActivityNotFoundException)");
  expect(setup).toContain("catch (error: SecurityException)");
  // Every way in goes through open(), so each falls back alike.
  expect(read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt")).toContain("PhoneSetup.open(activity, part, fromSetup, activity::startActivity)");
  expect(read("android/kotlin/com/titankeys/keyboard/BackDisclosureActivity.kt"))
    .toContain("PhoneSetup.open(this, SetupPart.Back, intent.getBooleanExtra(FROM_SETUP, false), ::startActivity)");
  expect(read("android/kotlin/com/titankeys/keyboard/GuideActivity.kt")).toContain("PhoneSetup.open(this, part) { page -> startActivityForResult(page, SETUP_REQUEST) }");
  for (const path of ["android/kotlin/com/vandam/ink/AppNativeAdapters.kt", "android/kotlin/com/titankeys/keyboard/BackDisclosureActivity.kt", "android/kotlin/com/titankeys/keyboard/GuideActivity.kt"])
    expect({ path, page: read(path).includes("PhoneSetup.page(") }).toEqual({ path, page: false });
});

test("Setup names Sliding Mode 1, and says what to find when Android shows its whole list", () => {
  const page = read("app/settings/setup.tsx");
  expect(page).toContain('!settings.scrollAssistant ? "Turn on Scroll assistant, Sliding Mode 1"');
  expect(page).toContain('outside.length ? `Put ${names(outside)} on Sliding Mode 1` : "Scroll assistant, Sliding Mode 1"');
  expect(page).toContain('<Field label={scrollAssistantStep} onPress={() => void openSetupStep("scrollAssistant")}>');
  expect(page).toContain("{!settings.overlay && settings.overlayOnList && <Note>{overlayListNote}</Note>}");
  expect(page).toContain("{!settings.backService && settings.backOnList && <Note>{backListNote}</Note>}");
  expect(page).toMatch(/overlayListNote = "[^"]*Find TitanKeys Keyboard in it/);
  expect(page).toMatch(/backListNote = "[^"]*Find TitanKeys Keyboard in it/);
  const adapter = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  expect(adapter).toContain('.put("overlayOnList", PhoneSetup.onList(activity, SetupPart.Overlay))');
  expect(adapter).toContain('.put("backOnList", PhoneSetup.onList(activity, SetupPart.Back))');
  expect(read("app/settings/guide-boring.tsx")).toContain("Tap Open Scroll assistant, then find the app and pick Sliding Mode 1.");
});
