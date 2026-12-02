import { Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { state, update } from "../../lib/titankeys";
import { deleteFlickLabel, doubleSpaceLabel, flickPickLabel, flickPickNote, tripleSpaceLabel } from "../../lib/setting-names";
import { useOpened } from "../../lib/notice-rows";
import { badge } from "../../lib/new-settings";

export const gesturesTitle = "Gestures";
export const gesturesNote = "Double Space, Triple Space, flick to delete";

/** Settings > Gestures (#173): double Space, triple Space and the flick, each with its own switch, for every language (#120). */
export default function Gestures() {
  const result = useSnapshot(state);
  const save = useAction(update);
  useOpened(result.status === "ready" ? result.data : null, "/settings/gestures");
  if (result.status !== "ready") return <Screen title={gesturesTitle} />;
  const settings = result.data;
  return <Screen title={gesturesTitle}>
    <Toggle label={doubleSpaceLabel} badge={badge(settings, "doubleSpaceCursor")} value={settings.doubleSpaceCursor}
      onChange={doubleSpaceCursor => save.run({ doubleSpaceCursor })} />
    <Toggle label={tripleSpaceLabel} badge={badge(settings, "tripleSpaceSelect")} value={settings.tripleSpaceSelect}
      onChange={tripleSpaceSelect => save.run({ tripleSpaceSelect })} />
    <Toggle label={deleteFlickLabel} badge={badge(settings, "deleteFlick")} value={settings.deleteFlick}
      onChange={deleteFlick => save.run({ deleteFlick })} />
    {/* Off to start (#118): a quick flick up picks a bar word; with swipe typing on it starts on the bottom row. */}
    <Toggle label={flickPickLabel} badge={badge(settings, "flickPick")} subtitle={flickPickNote(settings.swipeTyping)} value={settings.flickPick}
      onChange={flickPick => save.run({ flickPick })} />
  </Screen>;
}
