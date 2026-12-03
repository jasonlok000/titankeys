import { useEffect } from "react";
import { type IconAsset, Screen, useSnapshot } from "ink";
import { checkFeed, settingsOpened, state } from "../../lib/titankeys";
import { connectedState } from "../../lib/connected";
import { noticesText as text } from "../../lib/connected-text";
import { Note } from "../../lib/note";
import { newsCards, rowsFor, runNotice } from "../../lib/notice-rows";
import { type NoticeRow, DISMISS } from "../../lib/notices";
import { NoticeCard } from "../../lib/notice-card";
import { NewsCard, NewsSettings } from "../../lib/news-feed";
import { useRecheck } from "../../lib/system-needs";

/**
 * Settings > Notices (#174), near the top of Settings, and since the owner's changes (2026-12-02) the only place in Settings
 * warnings show, working the way a phone's notifications do (owner, 2026-12-02, round 2):
 * - every current notice as a card: an icon, a short title and a short line. A tap on the card does its main action, which its
 *   pill names; Dismiss removes it, and it's gone (no list of dismissed ones, no way back). A notice whose cause comes back,
 *   such as another app with swiping off, shows again by itself as a new notice. What stops typing first, then by importance,
 *   then the News feed's entries, newest first;
 * - no What's new row: the Updated card is the way to the notes, and Help and feedback > About keeps What's new (owner, 2026-12-03);
 * - "Notify me", the News settings, apart, below everything.
 * The page's name is noticesText.title, used everywhere it's named, so a rename is one line.
 */
export default function Notices() {
  return <NoticesPage />;
}

/**
 * After an update the app opens on this page, before the playground (owner, 2026-12-02), with [landing]: its × and Back go to
 * the playground, and What's new (the Updated card) opens in its place, so Back from it comes back here.
 */
export function NoticesPage({ landing }: { landing?: { whatsNew: () => void; closeAction: { icon: IconAsset; onPress: () => void } } }) {
  const result = useSnapshot(state);
  const connected = useSnapshot(connectedState);
  useRecheck(state);
  useEffect(checkFeed, []);
  // The Notices page is itself new in 3.0.4 (#146): opening it is seeing it.
  useEffect(() => () => void settingsOpened(["notices"]), []);
  const rightAction = landing?.closeAction;
  if (result.status !== "ready") return <Screen title={text.title} subtitle={text.subtitle} rightAction={rightAction} />;
  const settings = result.data;
  const rows = rowsFor(settings, false);
  const current = newsCards(connected);
  return <Screen title={text.title} subtitle={text.subtitle} rightAction={rightAction}>
    {rows.length === 0 && current.length === 0 && <Note>{text.nothing}</Note>}
    {rows.map(row => <NoticeCard key={row.key} icon={row.icon} title={row.title} text={row.text} {...cardProps(row, landing?.whatsNew)} />)}
    {current.map(entry => <NewsCard key={entry.id} entry={entry} />)}
    {connected.status === "ready" && <NewsSettings state={connected.data} />}
  </Screen>;
}

/**
 * A notice's card: its first button is what a tap on the card does, and Dismiss is the small control, where it has one. With
 * [whatsNew] (the page the app opens on after an update), What's new opens in place instead of as a page of Settings.
 */
function cardProps(row: NoticeRow, whatsNew?: () => void) {
  const main = row.buttons.find(button => button.label !== DISMISS);
  const dismiss = row.buttons.find(button => button.label === DISMISS);
  const run = (action: NoticeRow["buttons"][number]["action"]) =>
    whatsNew && action.kind === "page" && action.path === "/settings/whats-new" ? whatsNew() : runNotice(action);
  return {
    action: main && { label: main.label, onPress: () => run(main.action) },
    onDismiss: dismiss && (() => runNotice(dismiss.action)),
  };
}
