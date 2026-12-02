import { Field, Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { state, update } from "../../lib/titankeys";
import { altBackspaceLabel, altBackspaceNote, altSymLabel, altSymNote, exactTypingTitle, shiftBackspaceLabel,
  shiftBackspaceNote } from "../../lib/setting-names";
import { Needs, needs, useRecheck } from "../../lib/system-needs";
import { exactAppsLabel } from "./exact-apps";

export const keysTitle = "Keys";
export const keysNote = "Shift and Alt locks, Backspace shortcuts, Alt + Sym, exact typing";

/**
 * Settings > Keys (#173): what the keys themselves do. The held shortcuts are built in, each with its switch (owner,
 * 2026-11-13), and count only while the first key is held. Exact typing is an app mode for terminals, so it sits here and not
 * under shortcuts.
 */
export default function Keys() {
  const result = useSnapshot(state);
  const save = useAction(update);
  useRecheck(state);
  if (result.status !== "ready") return <Screen title={keysTitle} />;
  const settings = result.data;
  return <Screen title={keysTitle}>
    <Toggle label="Press twice to lock Shift and Alt" value={settings.doublePressLocks}
      onChange={doublePressLocks => save.run({ doublePressLocks })} />
    {/* #145's spot: the Enter key's row (Enter does: Send / New line) comes back here, with Message apps under it. */}
    <Toggle label={shiftBackspaceLabel} subtitle={shiftBackspaceNote} value={settings.shiftBackspaceWord}
      onChange={shiftBackspaceWord => save.run({ shiftBackspaceWord })} />
    <Toggle label={altBackspaceLabel} subtitle={altBackspaceNote} value={settings.altBackspaceForward}
      onChange={altBackspaceForward => save.run({ altBackspaceForward })} />
    <Toggle label={altSymLabel} subtitle={altSymNote} value={settings.altSymNextKeyboard}
      onChange={altSymNextKeyboard => save.run({ altSymNextKeyboard })} />
    <Needs list={needs.altSym(settings)} />
    <Field label={exactTypingTitle} href="/settings/exact-apps">{exactAppsLabel(settings)}</Field>
  </Screen>;
}
