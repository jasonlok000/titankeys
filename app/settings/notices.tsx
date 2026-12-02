import { useEffect } from "react";
import { Row, Screen, Section, useSnapshot } from "ink";
import { chevronRight } from "ink/icons";
import { checkFeed, settingsOpened, state } from "../../lib/titankeys";
import { connectedState } from "../../lib/connected";
import { noticesText as text } from "../../lib/connected-text";
import { Note } from "../../lib/note";
import { LeftAlone, NoticeRowView, rowsFor } from "../../lib/notice-rows";
import { NewsFeed } from "../../lib/news-feed";
import { useRecheck } from "../../lib/system-needs";

/**
 * Settings > Notices (#174), near the top of Settings, so a notice is always findable: users may be in a rush and tap "Leave it"
 * without reading. Needs you: every current notice, each on its own, with its buttons. From TitanKeys: the News feed, which was
 * its own page. Left alone: what "Leave it" put away, each with "Bring back". What's new is a tap away.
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
  return <Screen title={text.title} subtitle={text.subtitle}>
    <Section title={text.needs}>
      {rows.length === 0 ? <Note>{text.nothing}</Note> : rows.map(row => <NoticeRowView key={row.key} row={row} />)}
    </Section>
    {connected.status === "ready" && <NewsFeed state={connected.data} />}
    {settings.noticesLeft.length > 0 && <Section title={text.left}>
      <LeftAlone notices={settings.noticesLeft} latestUrl={settings.latest?.url ?? ""} />
    </Section>}
    <Row title={text.whatsNew} endIcon={chevronRight} href="/settings/whats-new" />
  </Screen>;
}
