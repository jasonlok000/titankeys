import { Field, Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { showKeyCalibration, state, update } from "../../lib/titankeys";
import { homeShortcutsLabel, homeShortcutsNote, scrollLabel, swipeTrailLabel, tapKeysTitle, waitLabel, waitNote } from "../../lib/setting-names";
import pageText from "../../tools/im/page-text.json";
import { Needs, needs, useRecheck } from "../../lib/system-needs";
import { useOpened } from "../../lib/notice-rows";
import { withNew } from "../../lib/new-settings";
import { tapKeysLabel } from "./tap-keys";

export const touchpadTitle = "Swiping and touchpad";
/** The group's line on the top of Settings, naming what's inside (#173). F: draft. */
export const touchpadNote = "Swipe to type, swipe trail, type by tapping the keys, Scroll assistant";

/**
 * Settings > Swiping and touchpad (#173, option A): everything the touchpad does that isn't a gesture. Swiping left Gestures, as
 * "gestures" means double Space, triple Space and the flick everywhere else, and its trail joined it from Look and feel.
 */
export default function Touchpad() {
  const result = useSnapshot(state);
  const save = useAction(update);
  useRecheck(state);
  useOpened(result.status === "ready" ? result.data : null, "/settings/touchpad");
  if (result.status !== "ready") return <Screen title={touchpadTitle} />;
  const settings = result.data;
  const fresh = (id: string) => settings.newSettings.includes(id);
  return <Screen title={touchpadTitle}>
    {/* What stops the touchpad reaching TitanKeys at all (lib/system-needs.tsx). */}
    <Needs list={needs.touchpad(settings)} />
    {/* Swipes type words in English only. */}
    <Toggle label={pageText.settings.swipe} value={settings.swipeTyping} onChange={swipeTyping => save.run({ swipeTyping })} />
    {settings.swipeTyping && <Toggle label={swipeTrailLabel} subtitle={withNew(fresh("swipeTrail"))} value={settings.swipeTrail}
      onChange={swipeTrail => save.run({ swipeTrail })} />}
    <Field label={tapKeysTitle} href="/settings/tap-keys">{tapKeysLabel(settings)}</Field>
    <Toggle label={scrollLabel} value={!settings.touchpadOnlyInFields}
      onChange={scroll => save.run({ touchpadOnlyInFields: !scroll })} />
    {/* Only Accessibility here: the overlay shows above, and the keyboard itself under Setup. */}
    <Needs list={needs.scrollBlock(settings).filter(need => need.id === "backService")} />
    {/* Only with Scroll assistant off, which is what stops the home screen's shortcuts; on to start (#148). */}
    {settings.touchpadOnlyInFields && <Toggle label={homeShortcutsLabel} subtitle={homeShortcutsNote} value={settings.homeShortcuts}
      onChange={homeShortcuts => save.run({ homeShortcuts })} />}
    {/* Off to start (#134, #147): a chat's message box is selected as it opens, and the keys should still scroll it. */}
    <Toggle label={waitLabel} subtitle={waitNote} value={settings.waitForTyping}
      onChange={waitForTyping => save.run({ waitForTyping })} />
    {/* Key calibration is only in TitanKeys Debug, as the Haptics lab is, so it shows with the Haptics lab. */}
    {settings.hapticsLab && <Field label="Key calibration" onPress={() => void showKeyCalibration()} />}
  </Screen>;
}
