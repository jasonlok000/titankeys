import text from "../release-notes.txt";
import history from "../release-history.txt";
import { compareVersions, datedVersion, dateText, parseReleaseHistory, parseReleaseNotes, type ReleaseNotes } from "./release-notes-format";

export const releaseNotes = parseReleaseNotes(text);

/** Every version's notes that ship in the app, newest first: the current one, then release-history.txt. */
export const allReleaseNotes: ReleaseNotes[] = [releaseNotes, ...parseReleaseHistory(history)];

/** The versions newer than `from`, up to the current one, newest first, with notes to show (#121). */
export const notesSince = (from: string | null | undefined): ReleaseNotes[] => allReleaseNotes
  .filter((notes, index) => index === 0 || (from != null && compareVersions(notes.version, from) > 0))
  .filter(notes => !notes.skip && notes.sections.length > 0);

/**
 * The release date of [version], YYYY-MM-DD, from the notes the app carries (their "# 3.0.4 (2026-12-04)" headings), or "" when
 * it's unknown, such as a newer version from the feed. Every version the app shows comes with it (owner, 2026-12-02).
 */
export const releaseDate = (version: string) => allReleaseNotes.find(notes => notes.version === version)?.date ?? "";

/** [version] as the app shows it: "3.0.4 (4 Dec 2026)", or just "3.0.4" when its date isn't known. */
export const versionWithDate = (version: string) => datedVersion(version, releaseDate(version));

/** [version]'s release date in words, "4 Dec 2026", or "". */
export const releaseDateText = (version: string) => dateText(releaseDate(version));

export const releaseNotesURL = (version: string) => `https://github.com/jasonlok000/titankeys/releases/tag/v${version}`;

/** Whether there is anything to show for the installed version. */
export const hasReleaseNotes = (version: string) => releaseNotes.version === version && !releaseNotes.skip
  && releaseNotes.sections.length > 0;
