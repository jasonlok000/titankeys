// The swipe models are copied out of the app on its first start and checked against their manifest (ModelAssets). A model rebuilt
// without its manifest line passes on a phone that already has the old copy, and fails on every new install: 3.0.4's English
// dictionary was rebuilt with the rude words back (2026-11-25) and kept its old line, so swiping and autocorrect never loaded on a
// new install (#202). Every manifest must match its files.
import { expect, test } from "bun:test";
import { createHash } from "node:crypto";
import { existsSync, readFileSync, statSync } from "node:fs";
import { join } from "node:path";

const assets = join(import.meta.dir, "../../android/assets");

for (const folder of ["swipe", "swipe2"]) {
  test(`#202: every file in ${folder}/manifest.sha256 has the size and hash it says`, () => {
    const lines = readFileSync(join(assets, folder, "manifest.sha256"), "utf8").split("\n").filter(Boolean);
    const entries = lines.filter((line) => /^[a-f0-9]{64} \d+ /.test(line));
    expect(entries.length).toBeGreaterThan(0);
    const wrong: string[] = [];
    for (const line of entries) {
      const [hash, size, path] = line.split(" ");
      const file = join(assets, folder, path);
      if (!existsSync(file)) { wrong.push(`${path}: missing`); continue; }
      const bytes = readFileSync(file);
      if (statSync(file).size !== Number(size) || createHash("sha256").update(bytes).digest("hex") !== hash) wrong.push(path);
    }
    expect(wrong).toEqual([]);
  });
}
