import { Field, Screen, useSnapshot } from "ink";
import { state } from "../../lib/titankeys";
import { accentLabel, accentTitle, hapticsTitle } from "../../lib/setting-names";
import { useOpened } from "../../lib/notice-rows";
import { badge } from "../../lib/new-settings";
import { hapticsLabel } from "./haptics";

export const lookTitle = "Look and feel";
export const lookNote = "Haptics, accent colour";

/** Settings > Look and feel (#173): Haptics and Accent colour. The swipe trail moved to Swiping and touchpad. */
export default function Look() {
  const result = useSnapshot(state);
  useOpened(result.status === "ready" ? result.data : null, "/settings/look");
  if (result.status !== "ready") return <Screen title={lookTitle} />;
  const settings = result.data;
  return <Screen title={lookTitle}>
    <Field label={hapticsTitle} href="/settings/haptics">{hapticsLabel(settings)}</Field>
    {/* The Haptics lab is only in TitanKeys Debug. Other builds get null for it, so the row never shows there. */}
    {settings.hapticsLab && <Field label="Haptics lab" href="/settings/haptics-lab" />}
    <Field label={accentTitle} badge={badge(settings, "accentColour")} href="/settings/accent">
      {accentLabel(settings.accentColour)}</Field>
  </Screen>;
}
