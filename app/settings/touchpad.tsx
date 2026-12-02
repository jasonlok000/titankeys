import { Field, Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { showKeyCalibration, state, update } from "../../lib/titankeys";
import { homeShortcutsLabel, homeShortcutsNote, scrollLabel, swipeTrailLabel, tapKeysTitle, waitLabel, waitNote } from "../../lib/setting-names";
import pageText from "../../tools/im/page-text.json";
import { Needs, needs, useRecheck } from "../../lib/system-needs";
import { useOpened } from "../../lib/notice-rows";
import { badge } from "../../lib/new-settings";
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
  return <Screen title={touchpadTitle}>
    {/* What stops the touchpad reaching TitanKeys at all (lib/system-needs.tsx). */}
    <Needs list={needs.touchpad(settings)} />
    {/* Swipes type words in English only. */}
    <Toggle label={pageText.settings.swipe} value={settings.swipeTyping} onChange={swipeTyping => save.run({ swipeTyping })} />
    {settings.swipeTyping && <Toggle label={swipeTrailLabel} badge={badge(settings, "swipeTrail")} value={settings.swipeTrail}
      onChange={swipeTrail => save.run({ swipeTrail })} />}
    <Field label={tapKeysTitle} href="/settings/tap-keys">{tapKeysLabel(settings)}</Field>
    <Toggle label={scrollLabel} value={!settings.touchpadOnlyInFields}
      onChange={scroll => save.run({ touchpadOnlyInFields: !scroll })} />
    {/* A sub-setting of Scroll assistant, right under it and only while it's off, which is what stops the home screen's
        shortcuts; worded as the fix for that (owner, 2026-12-02, #148). On to start. */}
    {settings.touchpadOnlyInFields && <Toggle label={homeShortcutsLabel} badge={badge(settings, "homeShortcuts")}
      subtitle={homeShortcutsNote} value={settings.homeShortcuts} onChange={homeShortcuts => save.run({ homeShortcuts })} />}
    {/* Only Accessibility here: the overlay shows above, and the keyboard itself under Setup. */}
    <Needs list={needs.scrollBlock(settings).filter(need => need.id === "backService")} />
    {/* Off to start (#134, #147): a chat's message box is selected as it opens, and the keys should still scroll it. */}
    <Toggle label={waitLabel} badge={badge(settings, "waitForTyping")} subtitle={waitNote} value={settings.waitForTyping}
      onChange={waitForTyping => save.run({ waitForTyping })} />
    {/* Key calibration is only in TitanKeys Debug, as the Haptics lab is, so it shows with the Haptics lab. */}
    {settings.hapticsLab && <Field label="Key calibration" onPress={() => void showKeyCalibration()} />}
  </Screen>;
}
