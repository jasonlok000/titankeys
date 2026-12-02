/**
 * "New" badges (#146): each setting a recent version added, with the page that holds it. NewSettings.kt has the same ids and
 * versions and decides which are new for this update (tools/checks/new-settings.test.ts keeps the two the same). A badge
 * shows on the setting's own row and on its group's row on the top of Settings, until its page is opened, and only for that
 * update.
 *
 * Adding a setting? Add it here and in NewSettings.kt, in the release that adds it, with the page it's on. Settings > Swiping and
 * touchpad's coming "Wait for me to start typing" and "Keep the home screen's shortcuts" (#134, #148) and the Enter key's
 * settings (#145) go here as 3.0.4 when they land.
 */
import { accentTitle, deleteFlickLabel, doubleSpaceLabel, emojiStaysLabel, largerEmojiLabel, swipeTrailLabel, symbolsStayLabel,
  tripleSpaceLabel } from "./setting-names";

export type SettingPage = "/settings" | "/settings/touchpad" | "/settings/gestures" | "/settings/keys" | "/settings/symbols"
  | "/settings/bar" | "/settings/look" | "/settings/data" | "/settings/help";

/** Each new setting: the version that added it, the page it's on, its row's name, and the page What's new opens for it. */
export const NEW_SETTINGS: Record<string, { version: string; page: SettingPage; label: string; open: string }> = {
  symbolsStay: { version: "3.0.3", page: "/settings/symbols", label: symbolsStayLabel, open: "/settings/symbols" },
  emojiStays: { version: "3.0.3", page: "/settings/symbols", label: emojiStaysLabel, open: "/settings/symbols" },
  largerEmoji: { version: "3.0.3", page: "/settings/symbols", label: largerEmojiLabel, open: "/settings/symbols" },
  accentColour: { version: "3.0.3", page: "/settings/look", label: accentTitle, open: "/settings/look" },
  swipeTrail: { version: "3.0.3", page: "/settings/touchpad", label: swipeTrailLabel, open: "/settings/touchpad" },
  doubleSpaceCursor: { version: "3.0.3", page: "/settings/gestures", label: doubleSpaceLabel, open: "/settings/gestures" },
  tripleSpaceSelect: { version: "3.0.3", page: "/settings/gestures", label: tripleSpaceLabel, open: "/settings/gestures" },
  deleteFlick: { version: "3.0.3", page: "/settings/gestures", label: deleteFlickLabel, open: "/settings/gestures" },
  notices: { version: "3.0.4", page: "/settings", label: "Notices", open: "/settings/notices" },
};

/** The word on a new setting's row. */
export const NEW = "New";

/** The new settings among [fresh] that sit on [page]. */
export const newOn = (fresh: readonly string[], page: SettingPage) => fresh.filter(id => NEW_SETTINGS[id]?.page === page);

/** A switch's subtitle with the badge in front: "New. Close it with Sym or Back." */
export const withNew = (on: boolean, subtitle?: string) => on ? (subtitle ? `${NEW}. ${subtitle}` : NEW) : subtitle;

/** A group row's note with its count in front: "2 new. Keep emoji open, larger emoji, :name:". */
export const groupNote = (count: number, note: string) => count > 0 ? `${count} new. ${note}` : note;
