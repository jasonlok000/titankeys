import { useEffect, useRef } from "react";
import { navigate, openURL } from "ink";
import { type State, leaveNotices, openScrollAssistant, settingsOpened } from "./titankeys";
import { needs } from "./system-needs";
import { type NoticeAction, TOP_ROWS, allRows } from "./notices";
import { type SettingPage, newOn } from "./new-settings";

/** The phone settings that stop typing, which come before every notice (lib/system-needs.tsx). */
const stopping = (state: State) => [...needs.keyboard(state), ...needs.touchpad(state)];

/** Everything that needs you now, merged as the top of the app shows it, or each on its own for Settings > Notices. */
export const rowsFor = (state: State, merge = true) => allRows(stopping(state), state.notices, state.latest?.url ?? "", merge);

/** "2 notices" on the top of Settings' Notices row: every current row on Settings > Notices. */
export const noticeCount = (state: State) => rowsFor(state, false).length;

/** The lines the front page's playground shows on top (#174): the notices, merged by kind, words only. */
export function frontLines(state: State): string[] {
  const rows = rowsFor(state);
  const lines = rows.slice(0, TOP_ROWS).map(row => row.line);
  return rows.length > TOP_ROWS ? [...lines, `Show all (${rows.length})`] : lines;
}

/** What a notice's button does. */
export function runNotice(action: NoticeAction) {
  switch (action.kind) {
    case "leave": return void leaveNotices(action.ids);
    case "page": return navigate(action.path);
    case "url": return void openURL(action.url);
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
