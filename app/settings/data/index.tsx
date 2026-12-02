import { Field, Screen, Section, navigate, useAction, useSnapshot } from "ink";
import { Toggle } from "../../../lib/app-haptics";
import { state, update } from "../../../lib/titankeys";
import { connectedState } from "../../../lib/connected";
import { contributeText } from "../../../lib/connected-text";
import pageText from "../../../tools/im/page-text.json";
import { transfer } from "../../../lib/transfer";
import { Needs, needs, useRecheck } from "../../../lib/system-needs";
import { contributeLabel } from "../contribute";
import { rawLogLabel } from "../rawlog";

export const dataTitle = "Your words and privacy";
export const dataNote = "Learn my words, names, saved and blocked words, backup, sharing";

/**
 * Settings > Your words and privacy (#173): what TitanKeys learns and keeps, and what it shares. Learn my words moved here from
 * Typing, so it has one place, and Sharing from the top of Settings.
 */
export default function YourWords() {
  const result = useSnapshot(state);
  const connected = useSnapshot(connectedState);
  const save = useAction(update);
  useRecheck(state);
  const subtitle = "Your words and the names TitanKeys knows stay on your phone. We never send them anywhere.";
  if (result.status !== "ready") return <Screen title={dataTitle} subtitle={subtitle} />;
  const { contactNames } = result.data;
  return <Screen title={dataTitle} subtitle={subtitle}>
    <Section title="Learning">
      <Toggle label={pageText.settings.learn} value={result.data.learning} onChange={learning => void save.run({ learning })} />
    </Section>
    <Section title="Names on this phone">
      {/* On while the setting is, even with Android's permission taken away (the line below says so), so it can be turned off and
          the line goes: shown off, it could only ask for the permission again. */}
      <Toggle label="Names from my contacts" value={contactNames || result.data.contactNamesBlocked}
        onChange={contactNames => save.run({ contactNames })} />
      <Needs list={needs.contactNames(result.data)} />
    </Section>
    <Section title="My words">
      <Field label="Saved words" href="/settings/data/saved-words" />
      <Field label="Blocked words" href="/settings/data/blocked-words" />
    </Section>
    <Section title="Backup">
      {/* "Back up everything" and "Restore" are the owner's names (#65). */}
      <Field label="Back up everything" onPress={() => void transfer("backup", "data")} />
      <Field label="Restore" onPress={() => navigate("/settings/data/restore")} />
      <Field label="Remove learned words" href="/settings/data/reset" />
    </Section>
    <Section title="Privacy">
      <Field label={contributeText.settingsLabel} href="/settings/contribute">
        {connected.status === "ready" ? contributeLabel(connected.data.contribute) : ""}</Field>
      {/* The full typing log is only in TitanKeys Debug; public releases have Record a bug instead. */}
      {result.data.rawLogAvailable && <Field label="Typing log" href="/settings/rawlog">{rawLogLabel(result.data)}</Field>}
    </Section>
  </Screen>;
}
