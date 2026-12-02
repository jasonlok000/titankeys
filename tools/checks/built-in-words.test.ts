import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";

// TitanTools is built in and a favourite from the start, the same as TitanKeys (owner, #131): swiping "titantools" finds it,
// and typing it gets its capitals (tests/autocorrect checks the typing).
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");

test("TitanKeys and TitanTools are built-in words with their capitals (#131)", () => {
  const builtIn = read("android/kotlin/com/titankeys/engine/BuiltInWords.java");
  expect(builtIn).toContain('Map.of("titankeys", "TitanKeys", "titantools", "TitanTools")');
  // Both swipe engines take the built-in words: FUTO's always-on dictionary, and engine 2.0's ranker.
  expect(read("android/kotlin/com/titankeys/engine/SwipeRecognizer.java")).toContain("for (String word : BuiltInWords.SPELLINGS.keySet())");
  expect(read("android/kotlin/com/titankeys/engine/SwipeModels.java")).toContain("BuiltInWords.spelling(e.getKey()) != null");
  expect(read("tests/autocorrect/AutocorrectChecks.kt")).toContain('"titantools is great" to "TitanTools is great"');
});

test("both start as favourites, added once, so taking one off sticks (#131)", () => {
  const favourites = read("android/kotlin/com/titankeys/keyboard/FavouriteWords.kt");
  expect(favourites).toContain('val DEFAULTS = setOf("TitanKeys", "TitanTools")');
  expect(favourites).toMatch(/if \(!preferences\.getBoolean\(DEFAULTS_ADDED, false\)\) \{\s+val next = state\.words \+ DEFAULTS/);
  expect(favourites).toContain(".putBoolean(DEFAULTS_ADDED, true).commit()");
  // Reset everything clears the favourites file, flag included, so a reset starts with them again, as a new install does.
  expect(read("android/kotlin/com/titankeys/keyboard/FreshStart.kt")).toContain('"favourite_words"');
});
