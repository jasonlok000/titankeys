import { useEffect, useRef } from "react";
import { navigate } from "ink";
import { type ConnectedState, openLink } from "./connected";
import { type State, leaveNotices, openScrollAssistant, settingsOpened } from "./titankeys";
import { needs } from "./system-needs";
import { type NoticeAction, TOP_ROWS, allRows } from "./notices";
import { type SettingPage, newOn } from "./new-settings";

/** The phone settings that stop typing, which come before every notice (lib/system-needs.tsx). */
const stopping = (state: State) => [...needs.keyboard(state), ...needs.touchpad(state)];

/** Everything that needs you now, merged as the top of the app shows it, or each on its own for Settings > Notices. */
export const rowsFor = (state: State, merge = true) => allRows(stopping(state), state.notices, state.latest?.url ?? "", merge);

/** The News feed's entries that show as cards on TitanKeys notifications: with News on, not dismissed. */
export const newsCards = (connected: Connected) =>
  connected.status === "ready" && connected.data?.announcements ? connected.data.entries.filter(entry => !entry.dismissed) : [];

/** The News feed's state as a page has it (useSnapshot(connectedState)). */
type Connected = { status: string; data?: ConnectedState };

/**
 * How many cards TitanKeys notifications shows: every notice on its own, and the News feed's entries. The one count everywhere
 * (code review, 2026-12-03): the Settings row, the front page's "Show all (N)" and the playground's mark.
 */
export const noticeCount = (state: State, connected: Connected) =>
  rowsFor(state, false).length + newsCards(connected).length;

/**
 * The lines the front page's playground shows on top (#174): the notices, merged by kind, words only, at most [TOP_ROWS]; then
 * "Show all (N)" with the page's own count whenever the page has more cards than the lines say (one per app, and news).
 */
export function frontLines(state: State, connected: Connected): string[] {
  const rows = rowsFor(state);
  const lines = rows.slice(0, TOP_ROWS).map(row => row.line);
  const count = noticeCount(state, connected);
  return count > lines.length ? [...lines, `Show all (${count})`] : lines;
}

/** What a notice's button does. */
export function runNotice(action: NoticeAction) {
  switch (action.kind) {
    case "leave": return void leaveNotices(action.ids);
    case "page": return navigate(action.path);
    case "url": return void openLink(action.url);
    case "scrollAssistant": return void openScrollAssistant();
    case "need": return void action.need.open();
  }
}

/**
 * The badges on [page] go once you leave it, so they still show while you look (#146). Reads the latest list as the page goes,
 * so a setting that turned new while it was open counts too.
 */
export function useOpened(state: State | null, page: SettingPage) {
  const latest = useRef<string[]>([]);
  latest.current = state ? newOn(state.newSettings, page) : [];
  useEffect(() => () => void settingsOpened(latest.current), []);
}
