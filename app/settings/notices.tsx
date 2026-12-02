import { useEffect } from "react";
import { Row, Screen, Section, useSnapshot } from "ink";
import { chevronRight } from "ink/icons";
import { type State, bringBackNotices, checkFeed, settingsOpened, state } from "../../lib/titankeys";
import { connectedState } from "../../lib/connected";
import { noticesText as text } from "../../lib/connected-text";
import { Note } from "../../lib/note";
import { rowsFor, runNotice } from "../../lib/notice-rows";
import { type NoticeRow, DISMISS, noticeRows } from "../../lib/notices";
import { type CardButton, NoticeCard } from "../../lib/notice-card";
import { NewsCard, NewsSettings } from "../../lib/news-feed";
import { useRecheck } from "../../lib/system-needs";

/**
 * Settings > Notices (#174), near the top of Settings, and since the owner's changes (2026-12-02) the only place in Settings
 * warnings show, laid out like notifications ("rn it looks so weird, idk what I'm looking at"):
 * - every current notice as a card: an icon, a short title, a short line, its action and Dismiss (which was "Leave it"); what
 *   stops typing first, then by importance, then the News feed's entries, newest first;
 * - What's new, until this release's notes are read (#178);
 * - Earlier: what was dismissed, faded, each notice with "Bring back";
 * - the News settings, apart, below everything.
 */
export default function Notices() {
  const result = useSnapshot(state);
  const connected = useSnapshot(connectedState);
  useRecheck(state);
  useEffect(checkFeed, []);
  // The Notices page is itself new in 3.0.4 (#146): opening it is seeing it.
  useEffect(() => () => void settingsOpened(["notices"]), []);
  if (result.status !== "ready") return <Screen title={text.title} subtitle={text.subtitle} />;
  const settings = result.data;
  const rows = rowsFor(settings, false);
  const news = connected.status === "ready" && connected.data.announcements ? connected.data.entries : [];
  const current = news.filter(entry => !entry.dismissed);
  const dismissed = news.filter(entry => entry.dismissed);
  const left = earlierRows(settings);
  return <Screen title={text.title} subtitle={text.subtitle}>
    {rows.length === 0 && current.length === 0 && <Note>{text.nothing}</Note>}
    {rows.map(row => <NoticeCard key={row.key} icon={row.icon} title={row.title} text={row.text} buttons={cardButtons(row)} />)}
    {current.map(entry => <NewsCard key={entry.id} entry={entry} />)}
    {settings.whatsNew && <Row title={text.whatsNew} endIcon={chevronRight} href="/settings/whats-new" />}
    {left.length + dismissed.length > 0 && <Section title={text.earlier}>
      {left.map(row => <NoticeCard key={row.key} icon={row.icon} title={row.title} text={row.text} earlier
        buttons={[{ label: text.bringBack, onPress: () => void bringBackNotices(row.ids) }]} />)}
      {dismissed.map(entry => <NewsCard key={entry.id} entry={entry} />)}
    </Section>}
    {connected.status === "ready" && <NewsSettings state={connected.data} />}
  </Screen>;
}

/** A notice's buttons on its card: its action filled, Dismiss outlined. */
const cardButtons = (row: NoticeRow): CardButton[] => row.buttons.map(button =>
  ({ label: button.label, primary: button.label !== DISMISS, onPress: () => runNotice(button.action) }));

/** The notices dismissed, each on its own. */
const earlierRows = (settings: State) => noticeRows(settings.noticesLeft, settings.latest?.url ?? "", false);
