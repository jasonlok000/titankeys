import { expect, test } from "bun:test";
import { readdirSync, readFileSync } from "node:fs";
import { join } from "node:path";

// Every window TitanKeys draws keeps the same sizes at any display size or font size (owner, 2026-11-12), through FixedScale.
// tests/fixed-scale checks the sizes themselves; these check that each window uses it.
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");

function kotlinFiles(folder: string): string[] {
  return readdirSync(join(root, folder), { withFileTypes: true }).flatMap(entry =>
    entry.isDirectory() ? kotlinFiles(join(folder, entry.name)) : entry.name.endsWith(".kt") ? [join(folder, entry.name)] : []);
}

const activities = kotlinFiles("android/kotlin").map(path => ({ path, source: read(path) }))
  .filter(({ source }) => /class \w+ : Activity\(\)/.test(source));

test("every activity wraps its base context in FixedScale, at Normal", () => {
  expect(activities.length).toBeGreaterThanOrEqual(8);
  const wrap = "override fun attachBaseContext(base: Context) = super.attachBaseContext(FixedScale.wrap(base))";
  for (const { path, source } of activities) expect({ path, wrapped: source.includes(wrap) }).toEqual({ path, wrapped: true });
  // No window can be sized: Bar text size grows only the keyboard's bar (owner, 2026-11-13).
  expect(read("android/kotlin/com/titankeys/keyboard/FixedScale.kt")).toContain("    fun wrap(base: Context): Context {");
});

test("Bar text size grows only the keyboard's bar, at once while it's up (#86)", () => {
  // Settings, the boring guide and every other Ink screen stay unscaled: the patch's user scale stays 1.
  const adapter = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  expect(adapter).toContain('internal fun appUserScale(@Suppress("UNUSED_PARAMETER") context: Context): Float = FixedScale.UNSCALED');
  expect(adapter).not.toContain("activity.applyUserScale()");
  expect(adapter).toContain('"barTextSize" -> FixedScale.size(activity, FixedScale.Size.of(value as String))');
  const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");
  // The next field start catches up, and a keyboard that's up hears the pick and makes the bar again at once.
  expect(ime.match(/if \(FixedScale\.size\(this\) != viewSize\) setInputView\(onCreateInputView\(\)\)/g)?.length).toBe(2);
  expect(ime).toContain("barSize = FixedScale.listen(this) { main.post(::followBarSize) }");
  expect(ime).toContain("barSize?.let { FixedScale.stopListening(this, it) }");
  const follow = ime.slice(ime.indexOf("private fun followBarSize()"), ime.indexOf("override fun onStartInputView"));
  expect(follow).toContain("if (!inputViewShown || field.exact) return");
  const scale = read("android/kotlin/com/titankeys/keyboard/FixedScale.kt");
  expect(scale).toContain("if (key == SIZE || key == null) changed()");
  // The page tries it: a field at the top with a sample line, opening the keyboard by itself, and no "catches up" note.
  const tryPage = read("app/settings/bar-text-size.tsx");
  expect(tryPage.indexOf("<TextInput")).toBeGreaterThan(-1);
  expect(tryPage.indexOf("<TextInput")).toBeLessThan(tryPage.indexOf("<SettingsChoices"));
  expect(tryPage).toMatch(/<TextInput value=\{text\}[^>]*autoFocus/);
  expect(tryPage).toContain("useState(barTextSizeSample)");
  // #182: a pick gives the field its focus back, so the keyboard and its bar show at the new size without a tap.
  expect(tryPage).toMatch(/<TextInput value=\{text\} key=\{focus\}[^>]*autoFocus/);
  expect(tryPage).toMatch(/void save\.run\(\{ barTextSize \}\);\s+setFocus\(times => times \+ 1\);/);
  expect(tryPage).not.toContain("catches up the next time it shows");
  // The page lists the sizes FixedScale knows, smallest first, by the same fresh ids.
  const kotlin = read("android/kotlin/com/titankeys/keyboard/FixedScale.kt");
  const sizes = [...kotlin.matchAll(/^\s+(\w+)\("(\w+)", (SMALLER|NORMAL|BIGGER)\)/gm)].map(match => [match[1], match[2], match[3]]);
  expect(sizes).toEqual([["Smaller", "small", "SMALLER"], ["Normal", "medium", "NORMAL"], ["Bigger", "large", "BIGGER"]]);
  expect(kotlin).toContain("const val SMALLER = 1f");
  expect(kotlin).toContain("const val NORMAL = 1.2f");
  expect(kotlin).toContain("const val BIGGER = 1.4f");
  expect(kotlin).toContain("const val UNSCALED = 1f");
  const page = read("app/settings/bar-text-size.tsx");
  expect(page).toContain('(["small", "medium", "large"] as const)');
  expect(page).toContain('{ small: "Smaller", medium: "Normal", large: "Bigger" }');
  expect(read("lib/titankeys.ts")).toContain('export type BarTextSize = "small" | "medium" | "large";');
});

test("Bar text size lives in Settings > The bar, and no Size is left in Look and feel", () => {
  // Each is its own page since #173.
  const index = read("app/settings/index.tsx");
  expect(read("app/settings/bar.tsx"))
    .toContain('<Field label={barTextSizeTitle} href="/settings/bar-text-size">{barTextSizeLabel(settings)}</Field>');
  expect(read("app/settings/look.tsx").replace(/^import .*$/gm, "")).not.toMatch(/[Ss]ize/);
  expect(index).not.toContain("/settings/size");
  const page = read("app/settings/bar-text-size.tsx");
  expect(page).toContain('export const barTextSizeTitle = "Bar text size";');
  expect(page).toContain('export const barTextSizeNote = "Words, menu and chips. The bar keeps its height.";');
  // Everyone starts at Normal, so nothing says the phone's text size any more.
  expect(page).toContain("subtitle={barTextSizeNote}");
  expect(page).not.toMatch(/phone|Picked/);
  const guide = read("app/settings/guide-boring.tsx");
  expect(guide).toContain("Settings > The bar > Bar text size has Smaller, Normal and Bigger.");
  expect(guide).toContain("Everyone starts at Normal.");
  const notes = read("docs/release-notes-2.1.md");
  expect(notes).toContain("Settings > Bar text size");
  expect(notes).not.toContain("Settings > Size");
  expect(notes).toContain("Settings > Bar text size has Smaller, Normal and Bigger.");
  expect(notes).not.toMatch(/Biggest|follows your phone's text size/);
});

test("only the bar and the menu's effects are made at Bar text size; the panels and exact typing's bar stay unscaled", () => {
  const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");
  const start = ime.indexOf("override fun onCreateInputView(): View {");
  const body = ime.slice(start, ime.indexOf("\n    }\n", start));
  expect(body).toContain("val ui = FixedScale.themed(this, android.R.style.Theme_DeviceDefault_InputMethod)");
  expect(body).toContain("val barUi = FixedScale.themed(this, android.R.style.Theme_DeviceDefault_InputMethod, viewSize.factor)");
  for (const view of ["Strip(barUi,", "MenuEffects(barUi,", "SymPanel(ui,", "ExactBar(ui,", "LinearLayout(ui)", "TapHaptics(ui)"]) {
    expect(body).toContain(view);
  }
  expect(body.match(/barUi/g)?.length).toBe(3);
});

test("the bar keeps its height at every size, and the menu's pill stays inside it", () => {
  const strip = read("android/kotlin/com/titankeys/keyboard/Strip.kt");
  expect(strip).toContain("private val barHeight = Math.round(FixedScale.fixedPx(context, BAR_DP))");
  expect(strip).not.toContain("dp(56)");
  // The pill grows with Bar text size only as far as fits round the bar's line, inside the bar, which doesn't grow.
  expect(strip).toContain("val pillHeight = minOf(dp(MENU_PILL_DP).toFloat(), StripFit.around(line, height, inside))");
  expect(strip).toContain("fitClipLines(wordPixels() * clipScale)");
  // fixedPx works from the screen, not the window's own density, so it's right from a window at any size.
  expect(read("android/kotlin/com/titankeys/keyboard/FixedScale.kt"))
    .toContain("return dp * densityDpi(metrics.widthPixels, metrics.heightPixels) / DisplayMetrics.DENSITY_DEFAULT");
  expect(read("android/kotlin/com/titankeys/keyboard/ExactBar.kt")).toContain("minimumHeight = dp(HEIGHT).toInt() + navigationInset");
});

test("everyone starts at Normal, whatever the phone's text size, and both resets go back to it", () => {
  const kotlin = read("android/kotlin/com/titankeys/keyboard/FixedScale.kt");
  expect(kotlin).toContain("fun size(context: Context): Size = Size.of(preferences(context).getString(SIZE, null))");
  expect(kotlin).toContain("fun of(id: String?): Size = entries.firstOrNull { it.id == id } ?: Normal");
  expect(kotlin).not.toMatch(/forFontScale|phoneFontScale|Resources\.getSystem|fun picked/);
  expect(kotlin).toContain("preferences(context).edit().remove(SIZE).remove(OLD_SIZE).apply()");
  expect(read("android/kotlin/com/titankeys/keyboard/SettingsReset.kt")).toContain("FixedScale.resetSize(context)");
  // Reset literally everything wipes FixedScale's whole file, the pick with it.
  expect(read("android/kotlin/com/titankeys/keyboard/FreshStart.kt")).toContain('"fixed_scale"');
  for (const path of ["android/kotlin/com/vandam/ink/AppNativeAdapters.kt", "android/kotlin/com/titankeys/keyboard/RawLog.kt", "lib/titankeys.ts"]) {
    expect({ path, picked: read(path).includes("barTextSizePicked") }).toEqual({ path, picked: false });
  }
});

test("every activity in the manifest is one that's checked, or Ink's own", () => {
  const manifest = read("android/src/main/AndroidManifest.xml");
  const names = [...manifest.matchAll(/<activity\s+android:name="[\w.]+\.(\w+)"/g)].map(match => match[1]);
  const checked = new Set(activities.map(({ path }) => path.split(/[\\/]/).at(-1)!.replace(".kt", "")));
  for (const name of names) expect({ name, checked: checked.has(name) }).toEqual({ name, checked: true });
});

test("the keyboard's bar, panels and exact typing's bar are made from a fixed-scale context", () => {
  const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");
  const start = ime.indexOf("override fun onCreateInputView(): View {");
  const body = ime.slice(start, ime.indexOf("\n    }\n", start));
  expect(body).not.toMatch(/(Strip|SymPanel|ExactBar|LinearLayout|MenuEffects)\(this/);
});

test("Ink's activity takes TitanKeys' fixed-scale context through the patch's hook", () => {
  expect(read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt"))
    .toContain("internal fun appBaseContext(base: Context): Context = FixedScale.wrap(base)");
  const patch = read("tools/ink/titankeys.patch");
  expect(patch).toContain("+        super.attachBaseContext(appBaseContext(base))");
  // Ink's own builds, without TitanKeys, keep their context as it is.
  expect(patch).toContain("+internal fun appBaseContext(base: Context): Context = base");
});

test("nothing TitanKeys draws reads the system font scale directly", () => {
  for (const path of kotlinFiles("android/kotlin")) {
    const source = read(path).replace(/^\s*(\/\/|\*).*$/gm, "");
    expect({ path, fontScale: /configuration\.fontScale|\.scaledDensity/.test(source) }).toEqual({ path, fontScale: false });
  }
});
