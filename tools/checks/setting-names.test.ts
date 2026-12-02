import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import * as names from "../../lib/setting-names";
import { altBackspaceLabel, barLabel, cursorLabel, doubleSpaceLabel, scrollLabel, tripleSpaceLabel } from "../../lib/setting-names";
import pageText from "../im/page-text.json";

// A setting has one name everywhere: Settings, the keyboard's quick settings and the fun guide's "Turn on" steps.
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");
/** Settings' pages since #173: the top, its groups, and each language's fixes and punctuation. */
const pages = ["app/settings/index.tsx", "app/settings/touchpad.tsx", "app/settings/gestures.tsx", "app/settings/keys.tsx",
  "app/settings/symbols.tsx", "app/settings/bar.tsx", "app/settings/look.tsx", "app/settings/data/index.tsx",
  "app/settings/help.tsx", "app/settings/haptics.tsx"];
const settings = pages.map(read).join("\n");
const fixes = read("lib/fixes-punctuation.tsx");
const constants = names as unknown as Record<string, unknown>;
const labels = new Set([...settings.matchAll(/label="([^"]+)"/g)].map(match => match[1]));
for (const [, name] of settings.matchAll(/label=\{(\w+)\}/g)) if (typeof constants[name] === "string") labels.add(constants[name] as string);
labels.add(barLabel).add(cursorLabel).add(scrollLabel);
for (const [id, label] of Object.entries(pageText.settings)) {
  if (new RegExp(`\\bwording\\.${id}\\b`).test(fixes)) labels.add(label);
  if (new RegExp(`pageText\\.settings\\.${id}\\b`).test(settings)) labels.add(label);
}
if (fixes.includes("typing.fixes")) labels.add(pageText.typing.fixes);

test("each quick setting has its name in Settings", () => {
  const quick = [...read("android/kotlin/com/titankeys/keyboard/QuickSetting.kt").matchAll(/^\s+(\w+)\("\w", "[^"]+", "([^"]+)"\)/gm)];
  expect(quick.length).toBeGreaterThan(8);
  const notSettings = new Set(["OpenSettings", "Clipboard", "ChangeKeyboard"]);
  for (const [, name, title] of quick) if (!notSettings.has(name)) expect(`${name}: ${labels.has(title)}`).toBe(`${name}: true`);
});

test("the fun guide's steps name settings as Settings does", () => {
  const steps = [...read("android/kotlin/com/titankeys/keyboard/GuideSteps.kt").matchAll(/\("Turn on ([^"]+)"\)/g)].map(match => match[1]);
  expect(steps.length).toBeGreaterThan(0);
  for (const step of steps) expect(`${step}: ${labels.has(step)}`).toBe(`${step}: true`);
});

test("the bar is turned off in one place, and the cursor setting uses its one name", () => {
  expect(read("app/settings/bar.tsx")).toContain("label={barLabel}");
  expect(settings.match(/label=\{barLabel\}/g)?.length).toBe(1);
  // The quick setting turns both Space gestures; Settings has a switch for each (#120).
  expect(read("app/settings/gestures.tsx")).toContain("label={doubleSpaceLabel}");
  expect(read("app/settings/gestures.tsx")).toContain("label={tripleSpaceLabel}");
  expect(read("app/settings/hidden-bar.tsx")).not.toContain("<Toggle");
  const guide = read("app/settings/guide-boring.tsx");
  expect(guide).toContain(`Turn off ${doubleSpaceLabel} in Settings`);
  expect(guide).toContain(`${tripleSpaceLabel} in Settings`);
  expect(guide).toContain(`turn off ${barLabel}`);
  expect(read("app/settings/touchpad.tsx")).toContain("label={scrollLabel}");
  // Alt + Backspace: the boring guide and the release notes name the switch as Settings shows it.
  expect(read("app/settings/keys.tsx")).toContain("label={altBackspaceLabel}");
  expect(guide).toContain(`Turn off ${altBackspaceLabel} in Settings`);
  expect(read("docs/release-notes-2.1.md")).toContain(`Turn off ${altBackspaceLabel} in Settings`);
  expect(guide).toContain(`Turn it off with ${scrollLabel} in Settings`);
});

test("Record a bug has one way in: Settings > Help and feedback > Send feedback (#173)", () => {
  expect(read("app/settings/feedback.tsx")).toContain('navigate("/settings/bug")');
  expect(settings).not.toContain('"/settings/bug"');
});

test("the renames (#173) are the one name of each, in Settings, on its page and in the boring guide", () => {
  const guide = read("app/settings/guide-boring.tsx");
  expect(names.tapKeysTitle).toBe("Type by tapping the keys");
  expect(read("app/settings/tap-keys.tsx")).toContain("title={tapKeysTitle}");
  expect(guide).toContain(`<Topic title="${names.tapKeysTitle}">`);
  expect(guide).not.toMatch(/light touch/i);
  expect(names.exactTypingTitle).toBe("Exact typing for terminals (experimental)");
  expect(read("app/settings/exact-apps.tsx")).toContain("title={exactTypingTitle}");
  expect(guide).toContain(`Settings > Keys > ${names.exactTypingTitle}`);
  // Haptics, never "vibration", in anything people read (owner, 2026-12-02, #182).
  expect(names.hapticsTitle).toBe("Haptics");
  expect(read("app/settings/haptics.tsx")).toContain("title={hapticsTitle}");
  expect(guide).toContain("Settings > Look and feel > Haptics");
  const shown = [...pages, "app/settings/guide-boring.tsx", "lib/setting-names.ts", "lib/haptics.ts", "lib/whats-new.tsx"]
    .map(read).join("\n").replace(/\/\/.*|\/\*[\s\S]*?\*\//g, "");
  expect(shown).not.toMatch(/vibrat/i);
  expect(read("android/kotlin/com/titankeys/keyboard/QuickSetting.kt")).toContain('Vibration("V", "Hap", "Haptics")');
  expect(pageText.typing.fixes).toBe("Fix typos as I type");
  expect(guide).toContain("Turn off Fix typos as I type");
  // Gone: the Typing page as a place, Editing, and a second Swipe to type words on a language's page.
  expect(fixes).not.toContain("typing.editing");
  expect(fixes).not.toContain("swipeTyping");
});
