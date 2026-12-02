import type { Notice, NoticeKind } from "./titankeys";
import type { Need } from "./system-needs";

/**
 * The notice rows (#174): the same notices as the keyboard's bubble (Notices.kt), as rows at the top of the front page and
 * Settings, and on Settings > Notices. Each row says what's wrong in a few words, with a button to fix it and "Leave it" where
 * that makes sense (owner, 2026-12-01):
 * - Rows of the same kind are merged ("Swiping doesn't work in WhatsApp and LINE"), and related ones too ("Updated to 3.0.4:
 *   what's new, 3 new settings"). Settings > Notices shows each on its own, so each app can be left alone by itself.
 * - Sorted by importance: 1 things that break typing, 2 an update (critical first), 3 things that limit a feature, 4 good news,
 *   5 requests. The numbers are NoticeBoard.Kind's (tools/checks/notices.test.ts keeps them the same).
 * - At most three at the top, then "Show all (N)", which opens Settings > Notices.
 * The phone settings that stop typing (lib/system-needs.tsx: the keyboard off, the touchpad not reaching TitanKeys) come first,
 * with their own buttons and no "Leave it": nothing works until they're on.
 */
export const IMPORTANCE: Record<NoticeKind, number> = {
  swipingOff: 1, update: 2, enterBlocked: 3, englishOnly: 3, updated: 4, newSettings: 4, request: 5,
};

/** How many rows the top of the front page and Settings shows before "Show all (N)". */
export const TOP_ROWS = 3;

export type NoticeAction =
  | { kind: "leave"; ids: string[] }
  | { kind: "page"; path: "/settings/whats-new" }
  | { kind: "url"; url: string }
  | { kind: "scrollAssistant" }
  | { kind: "need"; need: Need };

export type NoticeButton = { label: string; action: NoticeAction };

export type NoticeRow = { key: string; ids: string[]; importance: number; line: string; buttons: NoticeButton[] };

/** The report form's line when a newer version is out (#137): updating may already fix it, and it still lets you send. */
export const behindLine = (version: string, latest: string) =>
  latest ? `You're on ${version}, and ${latest} is out. Updating first may fix it.` : "";

/** "WhatsApp", "WhatsApp and LINE", "WhatsApp, LINE and Signal". */
export function names(list: string[]): string {
  if (list.length <= 1) return list.join("");
  return `${list.slice(0, -1).join(", ")} and ${list[list.length - 1]}`;
}

const leave = (ids: string[]): NoticeButton => ({ label: "Leave it", action: { kind: "leave", ids } });

/** One row for notices of one kind (or the related Updated and New settings). F: draft lines. */
function row(group: Notice[], latestUrl: string): NoticeRow {
  const first = group[0];
  const ids = group.map(notice => notice.id);
  const importance = Math.min(...group.map(notice => IMPORTANCE[notice.kind]));
  const make = (line: string, buttons: NoticeButton[]): NoticeRow => ({ key: ids.join(" "), ids, importance, line, buttons });
  switch (first.kind) {
    case "swipingOff":
      return make(`Swiping doesn't work in ${names(group.map(notice => notice.subject))}. Put it on Sliding Mode 1 in the phone's Scroll assistant.`,
        [{ label: "Open Scroll assistant", action: { kind: "scrollAssistant" } }, leave(ids)]);
    case "update":
      return make(first.critical ? `TitanKeys ${first.subject} is out, with an important fix.` : `TitanKeys ${first.subject} is out.`,
        [{ label: "Update", action: { kind: "url", url: latestUrl } }, leave(ids)]);
    case "enterBlocked":
      return make(`Enter can't send in ${names(group.map(notice => notice.subject))}.`, [leave(ids)]);
    case "englishOnly":
      return make("Swiping types English only for now. Your other languages get it later.", [leave(ids)]);
    case "updated":
    case "newSettings": {
      const updated = group.find(notice => notice.kind === "updated");
      const fresh = group.find(notice => notice.kind === "newSettings");
      const settings = fresh ? (fresh.count === 1 ? "1 new setting" : `${fresh.count} new settings`) : "";
      const line = updated ? `Updated to ${updated.subject}: what's new${settings ? `, ${settings}` : ""}.` : `${settings[0].toUpperCase()}${settings.slice(1)}.`;
      return make(line, [{ label: updated ? "What's new" : "See them", action: { kind: "page", path: "/settings/whats-new" } }, leave(ids)]);
    }
    case "request":
      return make(`${first.subject}.`, [leave(ids)]);
  }
}

/** The group a notice merges into: its kind, with Updated and New settings together. */
const groupOf = (notice: Notice) => notice.kind === "newSettings" ? "updated" : notice.kind;

/**
 * The rows for [notices], most important first. [merge] puts the same kind in one row, as the top of the app does; Settings >
 * Notices lists each on its own, except Updated and its new settings, which belong together.
 */
export function noticeRows(notices: readonly Notice[], latestUrl = "", merge = true): NoticeRow[] {
  const groups = new Map<string, Notice[]>();
  for (const notice of notices) {
    const key = merge || groupOf(notice) === "updated" ? groupOf(notice) : notice.id;
    groups.set(key, [...groups.get(key) ?? [], notice]);
  }
  const rows = [...groups.values()].map(group => row(group, latestUrl));
  // Stable: within one importance, the order Notices.kt gave (a critical update first).
  return rows.map((each, index) => ({ each, index })).sort((a, b) => a.each.importance - b.each.importance || a.index - b.index)
    .map(({ each }) => each);
}

/** A phone setting that stops typing, as a row on top of every notice, with its own button and no "Leave it". */
export const needRow = (need: Need): NoticeRow =>
  ({ key: need.id, ids: [], importance: 0, line: need.line, buttons: [{ label: need.button, action: { kind: "need", need } }] });

/** Everything that needs you now: [needs] first, then the notices' rows. */
export function allRows(needs: readonly Need[], notices: readonly Notice[], latestUrl: string, merge = true): NoticeRow[] {
  return [...needs.map(needRow), ...noticeRows(notices, latestUrl, merge)];
}
