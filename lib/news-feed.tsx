import { Field, Section, Stack, navigate, useAction } from "ink";
import { Toggle } from "./app-haptics";
import { type ConnectedState, type NewsEntry, allowNotifications, dismissEntry, openLink, setAnnouncements } from "./connected";
import { newsText as text } from "./connected-text";
import { Note } from "./note";
import { NoticeCard } from "./notice-card";

/**
 * The News feed on Settings > Notices (#174: the News page folds in there). Since the owner's revamp (2026-12-02) each entry is a
 * notification card like the notices', and the feed's settings sit apart, below every card, under "Notify me".
 */

/** A current entry as a card: a tap does its action, if it has one, and Dismiss removes it for good (owner, 2026-12-02). */
export function NewsCard({ entry }: { entry: NewsEntry }) {
  const action = entry.action;
  return <NoticeCard icon="news" title={entry.title} text={entry.text} onDismiss={() => void dismissEntry(entry.id)}
    action={action ? { label: action.label, onPress: () => { if (action.url) void openLink(action.url); else navigate(action.page as never); } } : undefined} />;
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
