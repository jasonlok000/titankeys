import { Field, Screen, useSnapshot } from "ink";
import { state } from "../../lib/titankeys";
import { Needs, needs, useRecheck } from "../../lib/system-needs";
import { setupLabel } from "./setup";

export const helpTitle = "Help and feedback";
export const helpNote = "Setup, the guides, send feedback or record a bug, about";

/**
 * Settings > Help and feedback (#173). Record a bug sits in Send feedback now, next to Report a bug, as both end in the same
 * form; News moved to Settings > Notices (#174).
 */
export default function Help() {
  const result = useSnapshot(state);
  useRecheck(state);
  if (result.status !== "ready") return <Screen title={helpTitle} />;
  const settings = result.data;
  return <Screen title={helpTitle}>
    <Field label="Setup" href="/settings/setup">{setupLabel(settings)}</Field>
    <Needs list={needs.keyboard(settings)} />
    <Field label="Guide" href="/settings/guide" />
    <Field label="Send feedback" href="/settings/feedback" />
    <Field label="About" href="/settings/about" />
  </Screen>;
}
