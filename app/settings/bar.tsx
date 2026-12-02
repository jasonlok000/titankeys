import { Field, Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { state, update } from "../../lib/titankeys";
import { barLabel } from "../../lib/setting-names";
import { barTextSizeLabel, barTextSizeTitle } from "./bar-text-size";
import { hiddenBarLabel, hiddenBarTitle } from "./hidden-bar";

export const barTitle = "The bar";
export const barNote = "Show the bar, hide it on home or in apps, its text size";

/**
 * Settings > The bar (#173). The bar is words, the Shift, Alt and Ctrl chips and the clip offer. Each setting here hides all of
 * it, so each says "the bar", and the bar is turned off in this one place only.
 */
export default function Bar() {
  const result = useSnapshot(state);
  const save = useAction(update);
  if (result.status !== "ready") return <Screen title={barTitle} />;
  const settings = result.data;
  return <Screen title={barTitle}>
    <Toggle label={barLabel} value={settings.suggestionBar} onChange={suggestionBar => save.run({ suggestionBar })} />
    {settings.suggestionBar && <Toggle label="Hide the bar on an empty home search" value={settings.launcherHidesBar}
      onChange={launcherHidesBar => save.run({ launcherHidesBar })} />}
    {settings.suggestionBar && <Field label={hiddenBarTitle} href="/settings/hidden-bar">{hiddenBarLabel(settings)}</Field>}
    {settings.suggestionBar && <Field label={barTextSizeTitle} href="/settings/bar-text-size">{barTextSizeLabel(settings)}</Field>}
  </Screen>;
}
