import { Screen, useAction, useSnapshot } from "ink";
import { Toggle } from "../../lib/app-haptics";
import { state, update } from "../../lib/titankeys";
import { emojiStaysLabel, largerEmojiLabel, panelStaysNote, shortcodesLabel, symbolsStayLabel } from "../../lib/setting-names";
import { useOpened } from "../../lib/notice-rows";
import { withNew } from "../../lib/new-settings";

export const symbolsTitle = "Symbols and emoji";
export const symbolsNote = "Keep symbols or emoji open, larger emoji, :name:";

/**
 * Settings > Symbols and emoji (#173): the Sym panel's settings in one place. Emoji was in three sections before: :name: under
 * Shortcuts, Keep open and Larger under Keys. Pick from the panel with the physical keys, or tap it.
 */
export default function Symbols() {
  const result = useSnapshot(state);
  const save = useAction(update);
  useOpened(result.status === "ready" ? result.data : null, "/settings/symbols");
  if (result.status !== "ready") return <Screen title={symbolsTitle} />;
  const settings = result.data;
  const fresh = (id: string) => settings.newSettings.includes(id);
  return <Screen title={symbolsTitle}>
    <Toggle label={symbolsStayLabel} subtitle={withNew(fresh("symbolsStay"), panelStaysNote)} value={settings.symbolsStay}
      onChange={symbolsStay => save.run({ symbolsStay })} />
    <Toggle label={emojiStaysLabel} subtitle={withNew(fresh("emojiStays"), panelStaysNote)} value={settings.emojiStays}
      onChange={emojiStays => save.run({ emojiStays })} />
    <Toggle label={largerEmojiLabel} subtitle={withNew(fresh("largerEmoji"))} value={settings.largerEmoji}
      onChange={largerEmoji => save.run({ largerEmoji })} />
    <Toggle label={shortcodesLabel} value={settings.shortcodes} onChange={shortcodes => save.run({ shortcodes })} />
  </Screen>;
}
