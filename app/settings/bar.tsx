import { Field, Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { state, update } from "../../lib/titankeys";
import { barLabel, waitLabel, waitNote } from "../../lib/setting-names";
import { useOpened } from "../../lib/notice-rows";
import { badge } from "../../lib/new-settings";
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
  useOpened(result.status === "ready" ? result.data : null, "/settings/bar");
  if (result.status !== "ready") return <Screen title={barTitle} />;
  const settings = result.data;
  return <Screen title={barTitle}>
    <Toggle label={barLabel} value={settings.suggestionBar} onChange={suggestionBar => save.run({ suggestionBar })} />
    {settings.suggestionBar && <Toggle label="Hide the bar on an empty home search" value={settings.launcherHidesBar}
      onChange={launcherHidesBar => save.run({ launcherHidesBar })} />}
    {settings.suggestionBar && <Field label={hiddenBarTitle} href="/settings/hidden-bar">{hiddenBarLabel(settings)}</Field>}
    {/* When TitanKeys and its bar show, so it sits with the bar's hiding (owner, 2026-12-02, round 2; it was in Swiping and
        touchpad). Off to start (#134, #147): a chat's message box is selected as it opens, and the keys should still scroll it.
        It works with the bar off too, so it always shows. */}
    <Toggle label={waitLabel} badge={badge(settings, "waitForTyping")} subtitle={waitNote} value={settings.waitForTyping}
      onChange={waitForTyping => save.run({ waitForTyping })} />
    {settings.suggestionBar && <Field label={barTextSizeTitle} href="/settings/bar-text-size">{barTextSizeLabel(settings)}</Field>}
  </Screen>;
}
