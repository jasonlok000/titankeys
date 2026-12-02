import { Field, Row, Section, Stack, navigate, openURL, useAction } from "ink";
import { arrowOutward, chevronRight } from "ink/icons";
import { Toggle } from "./app-haptics";
import { type ConnectedState, type NewsEntry, allowNotifications, dismissEntry, setAnnouncements } from "./connected";
import { newsText as text } from "./connected-text";
import { Note } from "./note";

/**
 * The News feed, as Settings > Notices' "From TitanKeys" (#174: the News page folds in there): the switch, the notification
 * permission, and each entry for this version and build, newest first.
 */
export function NewsFeed({ state }: { state: ConnectedState }) {
  const save = useAction(setAnnouncements);
  return <>
    <Section title={text.from}>
      <Toggle label={text.toggle} subtitle={text.toggleNote} value={state.announcements} onChange={on => save.run(on)} />
      {state.announcements && !state.notificationsAllowed && <Stack gap={8}>
        <Field label={text.allow} onPress={() => void allowNotifications()}>{""}</Field>
        <Note>{text.allowReason}</Note>
      </Stack>}
      {state.entries.length === 0 && <Note>{text.empty}</Note>}
    </Section>
    {state.entries.map(entry => <Entry key={entry.id} entry={entry} />)}
  </>;
}

function Entry({ entry }: { entry: NewsEntry }) {
  const action = entry.action;
  return <Section title={entry.title}>
    <Note>{entry.text}</Note>
    {action && (action.url
      ? <Row title={action.label} endIcon={arrowOutward} onPress={() => void openURL(action.url)} />
      : <Row title={action.label} endIcon={chevronRight} onPress={() => navigate(action.page as never)} />)}
    {entry.dismissed
      ? <Field label={text.hidden}>{""}</Field>
      : <Field label={text.hide} onPress={() => void dismissEntry(entry.id)}>{""}</Field>}
  </Section>;
}
