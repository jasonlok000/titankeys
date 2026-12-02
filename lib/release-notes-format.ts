/**
 * release-notes.txt holds the notes for the current version. The app shows them after an update and
 * the release workflow publishes them on GitHub. The format:
 *
 *   # 1.0.2
 *
 *   ## New
 *   - Move the cursor with space: Rest your finger lightly on the space bar, then move it left or right.
 *
 *   ## Fixed
 *   - Launcher search: The suggestion bar stays hidden on launchers like Niagara.
 *
 * Writing `skip` instead of sections releases the version without notes.
 *
 * The heading carries the version's release date once it's released: `# 1.0.2 (2026-11-25)`. Every version the app shows comes
 * with its date (owner, 2026-12-02, round 2). The notes are written without one; the release build stamps the day it's built
 * (`bun run notes --stamp`, which tools/release.sh runs), and that line is committed with the release.
 *
 * A line starting `> ` directly under the version heading is the one-line summary: the keyboard's bar shows it after the
 * update (#121), and the release step puts it in the News feed (tools/announcements/release.ts).
 *
 * release-history.txt keeps the notes of earlier versions in the same format, newest first, so What's new can show every
 * version since the one someone had.
 */

export type ReleaseNote = { title: string; detail?: string };
export type ReleaseSection = { title: string; notes: ReleaseNote[] };
export type ReleaseNotes = {
  /** [date] is the release date, YYYY-MM-DD, from the heading, or "" before the version is released. */
  version: string; date: string; summary: string; skip: boolean; draft: boolean; sections: ReleaseSection[];
  /** Lines that are neither a heading nor a note, which would otherwise vanish from the release. */
  unknown: string[];
};

/** Left in a new draft so a release cannot ship before the notes are written. */
export const DRAFT_MARKER = "<!-- draft:";

export function parseReleaseNotes(text: string): ReleaseNotes {
  const draft = text.includes(DRAFT_MARKER);
  const lines = text.replace(/<!--[\s\S]*?-->/g, "").split("\n").map(line => line.trim()).filter(Boolean);
  const heading = lines[0]?.match(HEADING);
  const version = heading?.[1] ?? "";
  const date = heading?.[2] ?? "";
  const summary = lines[1]?.match(/^>\s+(.+)$/)?.[1] ?? "";
  const body = lines.slice(summary ? 2 : 1);
  const skip = body.length === 1 && body[0].toLowerCase() === "skip";
  const sections: ReleaseSection[] = [];
  const unknown: string[] = [];
  for (const line of skip ? [] : body) {
    const heading = line.match(/^##\s+(.+)$/);
    if (heading) {
      sections.push({ title: heading[1], notes: [] });
      continue;
    }
    const item = line.match(/^[-*]\s+(.+)$/);
    if (!item) {
      unknown.push(line);
      continue;
    }
    if (sections.length === 0) sections.push({ title: "Changes", notes: [] });
    const separator = item[1].indexOf(": ");
    sections[sections.length - 1].notes.push(separator > 0
      ? { title: item[1].slice(0, separator).trim(), detail: item[1].slice(separator + 2).trim() }
      : { title: item[1] });
  }
  return { version, date, summary, skip, draft, sections: sections.filter(section => section.notes.length > 0), unknown };
}

/** A version heading: "# 3.0.4", or "# 3.0.4 (2026-12-04)" once released. */
const HEADING = /^#\s+v?(\d[^\s(]*)(?:\s+\((\d{4}-\d{2}-\d{2})\))?\s*$/;

const MONTHS = ["Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"];

/** A release date as the app shows it: "2026-11-25" is "25 Nov 2026". "" stays "". */
export function dateText(date: string): string {
  const parts = date.match(/^(\d{4})-(\d{2})-(\d{2})$/);
  return parts ? `${Number(parts[3])} ${MONTHS[Number(parts[2]) - 1]} ${parts[1]}` : "";
}

/** A version with its release date, as the app shows every version: "3.0.4 (25 Nov 2026)", or just "3.0.4" with no date. */
export const datedVersion = (version: string, date: string) => date ? `${version} (${dateText(date)})` : version;

/** [text], release-notes.txt, with [date] (YYYY-MM-DD) on its version heading, unless it has a date already. */
export function stampDate(text: string, date: string): string {
  return text.replace(/^(#\s+v?\d[^\s(]*)[ \t]*$/m, `$1 (${date})`);
}

/** A note as What's new shows it (#180: every note a plain bullet, none expandable): its title and detail on one line. */
export const noteLine = (note: ReleaseNote) => note.detail ? `${note.title}: ${note.detail}` : note.title;

/** [text] in lines of at most [chars] characters, broken at spaces, for a canvas, whose text doesn't wrap. */
export function wrapWords(text: string, chars: number): string[] {
  const lines: string[] = [];
  for (const word of text.split(/\s+/).filter(Boolean)) {
    const last = lines.at(-1);
    if (last !== undefined && last.length + 1 + word.length <= chars) lines[lines.length - 1] = `${last} ${word}`;
    else lines.push(word);
  }
  return lines;
}

/** The longest summary: it fits the News text with the longest line added (600), and reads as one bar line. */
export const SUMMARY_MAX = 160;

/** Splits a file of several versions' notes (release-history.txt) at each "# <version>" heading. */
export function parseReleaseHistory(text: string): ReleaseNotes[] {
  return text.replace(/<!--[\s\S]*?-->/g, "").split(/^(?=#\s+v?\d[^\s(]*(?:\s+\(\d{4}-\d{2}-\d{2}\))?\s*$)/m)
    .filter(block => /^#\s/.test(block.trim())).map(block => parseReleaseNotes(block));
}

/** Compares versions such as "3.0.2" number by number, as the app's Feed.compareVersions does. */
export function compareVersions(a: string, b: string): number {
  const parts = (version: string) => (version.match(/^[\d.]*/)?.[0] ?? "").split(".").map(part => Number(part) || 0);
  const x = parts(a), y = parts(b);
  for (let i = 0; i < Math.max(x.length, y.length); i++) {
    const difference = (x[i] ?? 0) - (y[i] ?? 0);
    if (difference !== 0) return Math.sign(difference);
  }
  return 0;
}

/** The keyboard's list of versions and summaries (android/assets/release-summaries.txt): "version<TAB>summary", newest first. */
export function releaseSummaries(versions: ReleaseNotes[]): string {
  return versions.map(notes => `${notes.version}\t${notes.summary}\n`).join("");
}

/** Why these notes cannot ship with `version`, or null when they are ready. */
export function releaseNotesProblem(notes: ReleaseNotes, version: string): string | null {
  if (notes.version !== version)
    return `release-notes.txt is for ${notes.version || "no version"}, but the app is ${version}. Write the notes for ${version}, starting with "# ${version}".`;
  if (notes.draft) return "release-notes.txt is still a draft. Rewrite the notes, then delete the draft line.";
  if (notes.unknown.length)
    return `release-notes.txt has lines that are not a "## " heading or a "- " note: ${notes.unknown.map(line => JSON.stringify(line)).join(", ")}.`;
  if (!notes.skip && !notes.summary)
    return `release-notes.txt has no summary. Write one line starting "> " directly under "# ${version}": the bar shows it after the update.`;
  if (notes.summary.length > SUMMARY_MAX)
    return `release-notes.txt's summary is ${notes.summary.length} characters. Keep it to ${SUMMARY_MAX}.`;
  if (!notes.skip && notes.sections.length === 0)
    return `release-notes.txt has no notes. Add some, or write "skip" under "# ${version}" to release without them.`;
  return null;
}

/** The notes as GitHub release markdown, without the version heading. */
export function releaseNotesMarkdown(notes: ReleaseNotes): string {
  return notes.sections.map(section => `## ${section.title}\n\n` + section.notes
    .map(note => note.detail ? `- **${note.title}**: ${note.detail}` : `- ${note.title}`).join("\n")).join("\n\n");
}
