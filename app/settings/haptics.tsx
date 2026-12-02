import { useEffect } from "react";
import { Screen, Section, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { type State, previewTouchpad, state, update } from "../../lib/titankeys";
import { hapticGroups } from "../../lib/haptics";
import { hapticsTitle } from "../../lib/setting-names";

export const hapticsLabel = ({ haptics }: State) => haptics ? "On" : "Off";

export default function Haptics() {
  useEffect(previewTouchpad, []);
  const result = useSnapshot(state);
  const save = useAction(update);
  // Haptics, never "vibration" (owner, 2026-12-02, #182). F: draft.
  const subtitle = "Only for what your thumb can't feel or see. Key presses never buzz. Swipe across the letters to feel it.";
  if (result.status !== "ready") return <Screen title={hapticsTitle} subtitle={subtitle} />;
  const { haptics, hapticToggles } = result.data;
  return <Screen title={hapticsTitle} subtitle={subtitle}>
    <Toggle label="All haptics" value={haptics} onChange={on => save.run({ haptics: on })} />
    {hapticGroups.map(group => <Section key={group.title} title={group.title}>
      {group.haptics.map(({ id, label }) => <Toggle key={id} label={label} value={hapticToggles[id] ?? true} disabled={!haptics}
        onChange={on => save.run({ hapticToggles: { [id]: on } })} />)}
    </Section>)}
  </Screen>;
}
