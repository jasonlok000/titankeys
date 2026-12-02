import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { dateText, datedVersion, parseReleaseHistory, parseReleaseNotes, releaseNotesMarkdown, releaseNotesProblem, stampDate }
  from "../../lib/release-notes-format";
import { allReleaseNotes, hasReleaseNotes, releaseDate, releaseNotes, versionWithDate } from "../../lib/release-notes";

const cases: [name: string, text: string, problem: string | null][] = [
  ["ready notes", "# 1.0.2\n\n> Search works.\n\n## Fixed\n- Search: It works.", null],
  ["notes with a v prefix and no section", "# v1.0.2\n> Search.\n- Search", null],
  ["no summary", "# 1.0.2\n\n## Fixed\n- Search", "has no summary"],
  ["a summary below the notes", "# 1.0.2\n> Search.\n## Fixed\n- Search\n> Again.", '"> Again."'],
  ["a summary too long", `# 1.0.2\n> ${"x".repeat(161)}\n## Fixed\n- Search`, "Keep it to 160"],
  ["skip", "# 1.0.2\n\nSKIP", null],
  ["another version", "# 1.0.1\n\n## Fixed\n- Search", "is for 1.0.1, but the app is 1.0.2"],
  ["no version heading", "## Fixed\n- Search", "is for no version"],
  ["a draft", "# 1.0.2\n<!-- draft: rewrite these -->\n## New\n- Search", "still a draft"],
  ["a heading without notes", "# 1.0.2\n> New.\n\n## New\n", "has no notes"],
  ["a note without a dash", "# 1.0.2\n\n## Fixed\n- Search\nForgot the dash", '"Forgot the dash"'],
  ["a heading without a space", "# 1.0.2\n\n##Fixed\n- Search", '"##Fixed"'],
];

for (const [name, text, problem] of cases) {
  test(`release notes: ${name}`, () => {
    const result = releaseNotesProblem(parseReleaseNotes(text), "1.0.2");
    if (problem === null) expect(result).toBeNull();
    else expect(result).toContain(problem);
  });
}

test("release notes markdown keeps sections, titles and details", () => {
  const notes = parseReleaseNotes("# 1.0.2\n## New\n- Cursor: Hold space.\n## Fixed\n- Search");
  expect(releaseNotesMarkdown(notes)).toBe("## New\n\n- **Cursor**: Hold space.\n\n## Fixed\n\n- Search");
});

test("the app shows What's new for its current version unless the notes say skip", async () => {
  const { version } = Bun.TOML.parse(await Bun.file(new URL("../../ink.toml", import.meta.url)).text()) as { version: string };
  expect(hasReleaseNotes(version)).toBe(!releaseNotes.skip);
});

const read = (path: string) => readFileSync(new URL(`../../${path}`, import.meta.url), "utf8");

// Every version the app shows comes with its release date (owner, 2026-12-02, round 2). The heading carries it,
// "# 3.0.3 (2026-11-25)", and the release build stamps the day it's built on the unreleased version's heading.
test("a version heading carries its release date, which the app shows as 25 Nov 2026", () => {
  const dated = parseReleaseNotes("# 3.0.3 (2026-11-25)\n> Sym stays.\n## New\n- Sym");
  expect([dated.version, dated.date]).toEqual(["3.0.3", "2026-11-25"]);
  expect(releaseNotesProblem(dated, "3.0.3")).toBeNull();
  expect(parseReleaseNotes("# v1.0.2\n> S.\n- Search").date).toBe("");
  expect(dateText("2026-11-25")).toBe("25 Nov 2026");
  expect(dateText("2026-01-02")).toBe("2 Jan 2026");
  expect(dateText("")).toBe("");
  expect(datedVersion("3.0.3", "2026-11-25")).toBe("3.0.3 (25 Nov 2026)");
  expect(datedVersion("3.0.4", "")).toBe("3.0.4");
  const history = parseReleaseHistory("# 3.0.3 (2026-11-25)\n> A.\n- A\n\n# 3.0.2 (2026-11-24)\n- B\n\n# 3.0.1\n- C");
  expect(history.map(notes => [notes.version, notes.date])).toEqual([["3.0.3", "2026-11-25"], ["3.0.2", "2026-11-24"], ["3.0.1", ""]]);
});

test("the release build stamps the unreleased version's date once, and a debug build doesn't keep it", () => {
  expect(stampDate("# 3.0.4\n\n> Summary.\n", "2026-12-04")).toBe("# 3.0.4 (2026-12-04)\n\n> Summary.\n");
  expect(stampDate("# 3.0.4 (2026-12-04)\n> S.\n", "2026-12-09")).toBe("# 3.0.4 (2026-12-04)\n> S.\n");
  expect(stampDate("<!-- a comment -->\n# 3.0.4\n", "2026-12-04")).toBe("<!-- a comment -->\n# 3.0.4 (2026-12-04)\n");
  expect(read("tools/release.sh")).toContain("bun run notes --stamp\nexec bun run build");
  expect(read("tools/checks/release-notes.ts")).toContain('Bun.argv.includes("--stamp") && !notes.date');
  expect(read("tools/debug.sh")).toMatch(/files=\(ink\.toml android\/src\/main\/AndroidManifest\.xml release-notes\.txt/);
  // Every released version in the app has its date; the current one gets its own at release.
  for (const notes of allReleaseNotes.slice(1)) expect(`${notes.version} ${/^\d{4}-\d{2}-\d{2}$/.test(notes.date)}`).toBe(`${notes.version} true`);
  expect(releaseDate("3.0.3")).toBe("2026-11-25");
  expect(versionWithDate("3.0.3")).toBe("3.0.3 (25 Nov 2026)");
  expect(versionWithDate("9.9.9")).toBe("9.9.9");
});

test("every place the app shows a version shows its date", () => {
  expect(read("app/settings/about.tsx")).toContain("`Version ${versionWithDate(result.data.version)}`");
  const whatsNew = read("lib/whats-new.tsx");
  expect(whatsNew).toContain("`You're on TitanKeys ${versionWithDate(version)}.`");
  expect(whatsNew).toContain("`Version ${versionWithDate(version)}`");
  expect(whatsNew).toContain("`${version} in short · ${dateText(date)}`");
  expect(whatsNew).toContain("`${datedVersion(notes.version, notes.date)}: ${section.title}`");
  expect(read("lib/notices.ts")).toContain("const to = updated ? versionWithDate(updated.subject) : \"\";");
  const report = read("app/settings/report.tsx");
  expect(report).toContain("behindLine(versionWithDate(version), latest)");
  expect(report).toContain("`TitanKeys ${versionWithDate(version)}, ${phone}, Android ${android}`");
});
