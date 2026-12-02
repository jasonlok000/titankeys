import { Field, Section, Stack, navigate, openURL, useAction } from "ink";
import { Toggle } from "./app-haptics";
import { type ConnectedState, type NewsEntry, allowNotifications, dismissEntry, setAnnouncements } from "./connected";
import { newsText as text } from "./connected-text";
import { Note } from "./note";
import { type CardButton, NoticeCard } from "./notice-card";
import { DISMISS } from "./notices";

/**
 * The News feed on Settings > Notices (#174: the News page folds in there). Since the owner's revamp (2026-12-02) each entry is a
 * notification card like the notices', and the feed's settings sit apart, below every card.
 */

/** An entry as a card: its action filled in the accent, and Dismiss while it's current. A dismissed one is faded, under Earlier. */
export function NewsCard({ entry }: { entry: NewsEntry }) {
  const action = entry.action;
  const buttons: CardButton[] = [];
  if (action) buttons.push({ label: action.label, primary: true,
    onPress: () => { if (action.url) void openURL(action.url); else navigate(action.page as never); } });
  if (!entry.dismissed) buttons.push({ label: DISMISS, onPress: () => void dismissEntry(entry.id) });
  return <NoticeCard icon="news" title={entry.title} text={entry.text} buttons={buttons} earlier={entry.dismissed} />;
}

/** The feed's own settings: Show news, and Android's notification permission while it's missing. */
export function NewsSettings({ state }: { state: ConnectedState }) {
  const save = useAction(setAnnouncements);
  return <Section title={text.settings}>
    <Toggle label={text.toggle} subtitle={text.toggleNote} value={state.announcements} onChange={on => save.run(on)} />
    {state.announcements && !state.notificationsAllowed && <Stack gap={8}>
      <Field label={text.allow} onPress={() => void allowNotifications()}>{""}</Field>
      <Note>{text.allowReason}</Note>
    </Stack>}
  </Section>;
}
