import { useEffect, useRef } from "react";
import { Field, navigate, openURL } from "ink";
import { type Notice, type State, bringBackNotices, leaveNotices, openScrollAssistant, settingsOpened } from "./titankeys";
import { Note } from "./note";
import { needs } from "./system-needs";
import { type NoticeAction, type NoticeRow, TOP_ROWS, allRows, noticeRows } from "./notices";
import { type SettingPage, newOn } from "./new-settings";

/** The phone settings that stop typing, which come before every notice (lib/system-needs.tsx). */
const stopping = (state: State) => [...needs.keyboard(state), ...needs.touchpad(state)];

/** Everything that needs you now, merged as the top of the app shows it, or each on its own for Settings > Notices. */
export const rowsFor = (state: State, merge = true) => allRows(stopping(state), state.notices, state.latest?.url ?? "", merge);

/** "Notices (2)": every row on Settings > Notices' Needs you. */
export const noticeCount = (state: State) => rowsFor(state, false).length;

/** The lines the front page's playground shows on top (#174): the same rows as Settings' top, words only. */
export function frontLines(state: State): string[] {
  const rows = rowsFor(state);
  const lines = rows.slice(0, TOP_ROWS).map(row => row.line);
  return rows.length > TOP_ROWS ? [...lines, `Show all (${rows.length})`] : lines;
}

function run(action: NoticeAction) {
  switch (action.kind) {
    case "leave": return void leaveNotices(action.ids);
    case "page": return navigate(action.path);
    case "url": return void openURL(action.url);
    case "scrollAssistant": return void openScrollAssistant();
    case "need": return void action.need.open();
  }
}

/** One row: its line, then its buttons, as lib/system-needs.tsx draws a feature's needs. */
export function NoticeRowView({ row }: { row: NoticeRow }) {
  return <>
    <Note>{row.line}</Note>
    {row.buttons.map(button => <Field key={button.label} label={button.label} onPress={() => run(button.action)}>{""}</Field>)}
  </>;
}

/** The top of Settings (and the front page's rows, natively): at most three rows, then "Show all (N)". */
export function TopNotices({ state }: { state: State }) {
  const rows = rowsFor(state);
  if (rows.length === 0) return null;
  return <>
    {rows.slice(0, TOP_ROWS).map(row => <NoticeRowView key={row.key} row={row} />)}
    {rows.length > TOP_ROWS && <Field label={`Show all (${rows.length})`} href="/settings/notices">{""}</Field>}
  </>;
}

/** The notices left alone, on Settings > Notices: each one's line and "Bring back". */
export function LeftAlone({ notices, latestUrl }: { notices: Notice[]; latestUrl: string }) {
  return <>{noticeRows(notices, latestUrl, false).map(row => <LeftRow key={row.key} row={row} />)}</>;
}

function LeftRow({ row }: { row: NoticeRow }) {
  return <>
    <Note>{row.line}</Note>
    <Field label="Bring back" onPress={() => void bringBackNotices(row.ids)}>{""}</Field>
  </>;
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
