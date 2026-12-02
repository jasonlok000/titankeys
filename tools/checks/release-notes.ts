// Stops a build or release whose release-notes.txt isn't written for the current version, and writes the keyboard's list of
// versions and summaries (android/assets/release-summaries.txt) from release-notes.txt and release-history.txt (#121).
// With --stamp (tools/release.sh), a version heading with no date gets the day's date, its release date (owner, 2026-12-02:
// every version shown comes with its release date). TK_RELEASE_DATE=YYYY-MM-DD picks another day.
import { parseReleaseHistory, parseReleaseNotes, releaseNotesProblem, releaseSummaries, stampDate } from "../../lib/release-notes-format";

const root = new URL("../../", import.meta.url);
const { version } = Bun.TOML.parse(await Bun.file(new URL("ink.toml", root)).text()) as { version: string };
const file = Bun.file(new URL("release-notes.txt", root));
let notes = await file.exists() ? parseReleaseNotes(await file.text()) : null;
const problem = notes
  ? releaseNotesProblem(notes, version)
  : `release-notes.txt is missing. Write the notes for ${version}, starting with "# ${version}".`;
if (problem || !notes) {
  console.error(`Release notes: ${problem}`);
  process.exit(1);
}
if (Bun.argv.includes("--stamp") && !notes.date) {
  const now = new Date();
  const today = `${now.getFullYear()}-${String(now.getMonth() + 1).padStart(2, "0")}-${String(now.getDate()).padStart(2, "0")}`;
  const date = process.env.TK_RELEASE_DATE || today;
  if (!/^\d{4}-\d{2}-\d{2}$/.test(date)) {
    console.error(`Release notes: TK_RELEASE_DATE must be YYYY-MM-DD, not ${JSON.stringify(date)}.`);
    process.exit(1);
  }
  const stamped = stampDate(await file.text(), date);
  notes = parseReleaseNotes(stamped);
  if (notes.date !== date) {
    console.error(`Release notes: couldn't put the date on release-notes.txt's "# ${version}" line.`);
    process.exit(1);
  }
  await Bun.write(file, stamped);
  console.log(`Release notes: ${version} is dated ${date}, its release date, in release-notes.txt. Commit it with the release.`);
}
const history = parseReleaseHistory(await Bun.file(new URL("release-history.txt", root)).text());
const summaries = Bun.file(new URL("android/assets/release-summaries.txt", root));
const text = releaseSummaries([notes, ...history]);
if (!(await summaries.exists()) || await summaries.text() !== text) {
  await Bun.write(summaries, text);
  console.log("Release notes: wrote android/assets/release-summaries.txt. Commit it.");
}
