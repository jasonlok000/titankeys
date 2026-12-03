import { Field, Section, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { type State, state, update } from "../../lib/titankeys";
import { AppListPage, appsLabel } from "../../lib/app-list";
import { exactTypingTitle } from "../../lib/setting-names";
import { ms } from "../../lib/duration";
import { Note } from "../../lib/note";

export const exactAppsLabel = ({ exactApps }: State) => appsLabel(exactApps);

export default function ExactApps() {
  const result = useSnapshot(state);
  const save = useAction(update);
  return <AppListPage title={exactTypingTitle} list="exact" apps={({ exactApps }) => exactApps} addHref="/settings/exact-apps-add"
    subtitle="Experimental. For terminals, remote desktops and game streaming. Every key goes straight to the app, exactly as you press it. TitanKeys keeps its hands off your text here, and the touchpad types nothing.">
    {result.status === "ready" && <Section title="Keys">
      <Toggle label="Alt sends Alt, not symbols" subtitle="In these apps, Alt, Shift and Ctrl go to the app as real modifiers. Symbols come from Sym or from holding a key."
        value={result.data.exactRealAlt} onChange={exactRealAlt => save.run({ exactRealAlt })} />
      <Field label="Hold time" href="/settings/exact-hold">{ms(result.data.exactHoldMillis)}</Field>
      <Note>{"Press Sym for symbols, Sym again for special keys (F1–F12, arrows, Home, End…). A swipe up on the bar opens the special keys. Press and hold a key in the panel to keep it down, and tap it to let go."}</Note>
    </Section>}
  </AppListPage>;
}
