import { Row, Screen, Section, navigate, openURL } from "ink";
import { arrowOutward, chevronRight, close } from "ink/icons";
import { NEW_SETTINGS } from "./new-settings";
import { notesSince, releaseNotesURL } from "./release-notes";
import { Note } from "./note";
import { Topic } from "./topic";

/**
 * The release notes of every version newer than `from`, the version someone had before this update, newest first, so a
 * skipped version's changes still show (#121); with no `from`, the current version's. With `onClose` it opens by itself
 * after an update; otherwise it has a back arrow.
 */
export function WhatsNew({ version, from, onClose, fresh = [] }: { version: string; from?: string | null; onClose?: () => void;
  /** The settings with a New badge (#146): listed first, each opening the page it's on. */
  fresh?: readonly string[] }) {
  const versions = notesSince(from);
  const several = versions.length > 1;
  const subtitle = several ? `New since ${from}. You're on TitanKeys ${version}.`
    : onClose ? `You're on TitanKeys ${version}.` : `Version ${version}`;
  const settings = fresh.filter(id => NEW_SETTINGS[id]);
  return <Screen title="What's new" subtitle={subtitle} rightAction={onClose && { icon: close, onPress: onClose }}>
    {settings.length > 0 && <Section title={settings.length === 1 ? "1 new setting" : `${settings.length} new settings`}>
      {settings.map(id => <Row key={id} title={NEW_SETTINGS[id].label} endIcon={chevronRight}
        onPress={() => navigate(NEW_SETTINGS[id].open as never)} />)}
    </Section>}
    {versions.flatMap(notes => notes.sections.map(section => {
      const title = several && !section.title.includes(notes.version) ? `${notes.version}: ${section.title}` : section.title;
      return <Section key={`${notes.version} ${section.title}`} title={title}>
        {section.notes.map(note => note.detail
          ? <Topic key={note.title} title={note.title}>{note.detail}</Topic>
          : <Note key={note.title}>{`• ${note.title}`}</Note>)}
      </Section>;
    }))}
    <Row title="Full release notes" endIcon={arrowOutward} onPress={() => void openURL(releaseNotesURL(version))} />
  </Screen>;
}
