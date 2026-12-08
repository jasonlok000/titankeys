import type { Notice, NoticeKind } from "./titankeys";
import type { Need } from "./system-needs";
import { versionWithDate } from "./release-notes";

/**
 * The notice rows (#174): the same notices as the keyboard's bubble (Notices.kt), as rows at the top of the front page and on
 * Settings > Notices. Each row says what's wrong in a few words, with a button to fix it and "Dismiss" where that makes sense
 * (owner, 2026-12-01). Since the owner's design change (2026-12-02, #174) Settings has no rows on top: warnings live in Settings >
 * Notices only, each with a dismiss button, and every line is short enough to read whole.
 * - Rows of the same kind are merged ("Swiping doesn't work in WhatsApp and LINE"), and related ones too ("Updated to 3.0.4:
 *   what's new, 3 new settings"). Settings > Notices shows each on its own, so each app can be left alone by itself.
 * - Sorted by importance: 1 things that break typing, 2 an update (critical first), 3 things that limit a feature, 4 good news,
 *   5 requests. The numbers are NoticeBoard.Kind's (tools/checks/notices.test.ts keeps them the same).
 * - At most three at the top, then "Show all (N)", which opens Settings > Notices.
 * The phone settings that stop typing (lib/system-needs.tsx: the keyboard off, the touchpad not reaching TitanKeys) come first,
 * with their own buttons and no "Leave it": nothing works until they're on.
 */
export const IMPORTANCE: Record<NoticeKind, number> = {
  swipingOff: 1, onScreenKeyboardOff: 1, update: 2, enterBlocked: 3, englishOnly: 3, updated: 4, newSettings: 4, request: 5,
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

/** What a notice card shows as its icon (#174 addition): something to fix, an update, news, or good news. */
export type NoticeIcon = "warning" | "update" | "news" | "good";

/**
 * One notice: [line] is the one sentence the front page shows; a card in Settings > Notices shows [icon], [title] and [text]
 * (owner, 2026-12-02: "each notice should look like a notification"), then its buttons.
 */
export type NoticeRow = {
  key: string; ids: string[]; importance: number; line: string; buttons: NoticeButton[];
  icon: NoticeIcon; title: string; text: string;
};

/** The report form's line when a newer version is out (#137): updating may already fix it, and it still lets you send. */
export const behindLine = (version: string, latest: string) =>
  latest ? `You're on ${version}, and ${latest} is out. Updating first may fix it.` : "";

/** "WhatsApp", "WhatsApp and LINE", "WhatsApp, LINE and Signal". */
export function names(list: string[]): string {
  if (list.length <= 1) return list.join("");
  return `${list.slice(0, -1).join(", ")} and ${list[list.length - 1]}`;
}

/** The dismiss button, which was "Leave it" (owner, 2026-12-02, #174). F: draft. */
export const DISMISS = "Dismiss";

const leave = (ids: string[]): NoticeButton => ({ label: DISMISS, action: { kind: "leave", ids } });

/** One row for notices of one kind (or the related Updated and New settings): short words, read whole. F: draft words. */
function row(group: Notice[], latestUrl: string): NoticeRow {
  const first = group[0];
  const ids = group.map(notice => notice.id);
  const importance = Math.min(...group.map(notice => IMPORTANCE[notice.kind]));
  const make = (icon: NoticeIcon, title: string, text: string, line: string, buttons: NoticeButton[]): NoticeRow =>
    ({ key: ids.join(" "), ids, importance, line, buttons, icon, title, text });
  const apps = names(group.map(notice => notice.subject));
  switch (first.kind) {
    case "swipingOff":
      return make("warning", `No swiping in ${apps}`, "Set it to Sliding Mode 1 in Scroll assistant.",
        `No swiping in ${apps}. Set it to Sliding Mode 1.`,
        [{ label: "Open Scroll assistant", action: { kind: "scrollAssistant" } }, leave(ids)]);
    // Shown in the app as Setup's need row instead (needRow): this case is for completeness; noticeRows leaves it out.
    case "onScreenKeyboardOff":
      return make("warning", "Use on-screen keyboard is off", "Turn on Use on-screen keyboard, or apps slide under the bar.",
        "Use on-screen keyboard is off, so apps slide under the bar.", [leave(ids)]);
    case "update":
      return make("update", `TitanKeys ${first.subject} is out`, first.critical ? "It has an important fix." : "Get the latest fixes.",
        first.critical ? `TitanKeys ${first.subject} is out, with an important fix.` : `TitanKeys ${first.subject} is out.`,
        [{ label: "Update", action: { kind: "url", url: latestUrl } }, leave(ids)]);
    case "enterBlocked":
      return make("warning", `Enter can't send in ${apps}`, "Enter makes a new line there instead.",
        `Enter can't send in ${apps}.`, [leave(ids)]);
    case "englishOnly":
      return make("news", "Swiping is English only", "Your other languages get it later.", "Swiping is English only for now.",
        [leave(ids)]);
    case "updated":
    case "newSettings": {
      const updated = group.find(notice => notice.kind === "updated");
      const fresh = group.find(notice => notice.kind === "newSettings");
      // One count, the update's own (owner, 2026-12-02); a separate New settings notice is only an older keyboard's.
      const count = updated?.count || fresh?.count || 0;
      const settings = count ? (count === 1 ? "1 new setting" : `${count} new settings`) : "";
      // The version with its release date, as everywhere a version shows (owner, 2026-12-02).
      const to = updated ? versionWithDate(updated.subject) : "";
      const line = updated ? `Updated to ${to}: what's new${settings ? `, ${settings}` : ""}.` : `${settings[0].toUpperCase()}${settings.slice(1)}.`;
      const title = updated ? `Updated to ${to}` : `${settings[0].toUpperCase()}${settings.slice(1)}`;
      const text = updated ? (settings ? `See what's new, and ${settings}.` : "See what's new.") : "See what they are.";
      return make("good", title, text, line,
        [{ label: updated ? "What's new" : "See them", action: { kind: "page", path: "/settings/whats-new" } }, leave(ids)]);
    }
    case "request":
      return make("news", first.subject, "", `${first.subject}.`, [leave(ids)]);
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
  // Use on-screen keyboard has Setup's need row in the app; the notice is for the bar's bubble.
  for (const notice of notices.filter(each => each.kind !== "onScreenKeyboardOff")) {
    const key = merge || groupOf(notice) === "updated" ? groupOf(notice) : notice.id;
    groups.set(key, [...groups.get(key) ?? [], notice]);
  }
  const rows = [...groups.values()].map(group => row(group, latestUrl));
  // Stable: within one importance, the order Notices.kt gave (a critical update first).
  return rows.map((each, index) => ({ each, index })).sort((a, b) => a.each.importance - b.each.importance || a.index - b.index)
    .map(({ each }) => each);
}

/** A phone setting that stops typing, as a row on top of every notice, with its own button and no dismiss. */
export const needRow = (need: Need): NoticeRow => ({ key: need.id, ids: [], importance: 0, line: need.line,
  buttons: [{ label: need.button, action: { kind: "need", need } }], icon: "warning", title: NEED_TITLES[need.id] ?? "Typing needs a setting",
  text: need.line });

/** Each phone setting that stops typing, as a card's title. F: draft. */
const NEED_TITLES: Record<string, string> = {
  enabled: "TitanKeys is off",
  selected: "TitanKeys isn't your keyboard",
  onScreenKeyboard: "Use on-screen keyboard is off",
  overlay: "Display over other apps is off",
  scrollAssistant: "Scroll assistant is off",
  backService: "Accessibility is off",
};

/** Everything that needs you now: [needs] first, then the notices' rows. */
export function allRows(needs: readonly Need[], notices: readonly Notice[], latestUrl: string, merge = true): NoticeRow[] {
  return [...needs.map(needRow), ...noticeRows(notices, latestUrl, merge)];
}
