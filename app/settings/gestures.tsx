import { Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { state, update } from "../../lib/titankeys";
import { deleteFlickLabel, doubleSpaceLabel, tripleSpaceLabel } from "../../lib/setting-names";
import { useOpened } from "../../lib/notice-rows";
import { withNew } from "../../lib/new-settings";

export const gesturesTitle = "Gestures";
export const gesturesNote = "Double Space, Triple Space, flick to delete";

/** Settings > Gestures (#173): double Space, triple Space and the flick, each with its own switch, for every language (#120). */
export default function Gestures() {
  const result = useSnapshot(state);
  const save = useAction(update);
  useOpened(result.status === "ready" ? result.data : null, "/settings/gestures");
  if (result.status !== "ready") return <Screen title={gesturesTitle} />;
  const settings = result.data;
  const fresh = (id: string) => withNew(settings.newSettings.includes(id));
  return <Screen title={gesturesTitle}>
    <Toggle label={doubleSpaceLabel} subtitle={fresh("doubleSpaceCursor")} value={settings.doubleSpaceCursor}
      onChange={doubleSpaceCursor => save.run({ doubleSpaceCursor })} />
    <Toggle label={tripleSpaceLabel} subtitle={fresh("tripleSpaceSelect")} value={settings.tripleSpaceSelect}
      onChange={tripleSpaceSelect => save.run({ tripleSpaceSelect })} />
    <Toggle label={deleteFlickLabel} subtitle={fresh("deleteFlick")} value={settings.deleteFlick}
      onChange={deleteFlick => save.run({ deleteFlick })} />
  </Screen>;
}
