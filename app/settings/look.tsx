import { Field, Screen, useSnapshot } from "ink";
import { state } from "../../lib/titankeys";
import { accentLabel, accentTitle, vibrationTitle } from "../../lib/setting-names";
import { useOpened } from "../../lib/notice-rows";
import { NEW } from "../../lib/new-settings";
import { hapticsLabel } from "./haptics";

export const lookTitle = "Look and feel";
export const lookNote = "Vibration, accent colour";

/** Settings > Look and feel (#173): Vibration (the haptics) and Accent colour. The swipe trail moved to Swiping and touchpad. */
export default function Look() {
  const result = useSnapshot(state);
  useOpened(result.status === "ready" ? result.data : null, "/settings/look");
  if (result.status !== "ready") return <Screen title={lookTitle} />;
  const settings = result.data;
  const accent = accentLabel(settings.accentColour);
  return <Screen title={lookTitle}>
    <Field label={vibrationTitle} href="/settings/haptics">{hapticsLabel(settings)}</Field>
    {/* The Haptics lab is only in TitanKeys Debug. Other builds get null for it, so the row never shows there. */}
    {settings.hapticsLab && <Field label="Haptics lab" href="/settings/haptics-lab" />}
    <Field label={accentTitle} href="/settings/accent">
      {settings.newSettings.includes("accentColour") ? `${NEW} · ${accent}` : accent}</Field>
  </Screen>;
}
