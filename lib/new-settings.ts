/**
 * "New" badges (#146): each setting a recent version added, with the page that holds it. NewSettings.kt has the same ids and
 * versions and decides which are new for this update (tools/checks/notices.test.ts keeps the two the same). A badge, a small
 * "NEW" pill in the accent colour after the name (owner, 2026-12-02: a real tag, not a word in the grey line), shows on the
 * setting's own row and on its group's row on the top of Settings, until its page is left, and only for that update.
 *
 * Adding a setting? Add it here and in NewSettings.kt, in the release that adds it, with the page it's on. A setting that only
 * shows in some setups says so in NewSettings.shown, so its badge only counts where you can see it.
 */
import type { Destination } from "ink";
import { noticesText } from "./connected-text";
import { accentTitle, deleteFlickLabel, doubleSpaceLabel, emojiStaysLabel, flickPickLabel, homeShortcutsLabel, largerEmojiLabel,
  swipeTrailLabel, symbolsStayLabel, tripleSpaceLabel, waitLabel } from "./setting-names";

export type SettingPage = "/settings" | "/settings/touchpad" | "/settings/gestures" | "/settings/keys" | "/settings/symbols"
  | "/settings/bar" | "/settings/look" | "/settings/data" | "/settings/help" | "/settings/languages";

/** French's region (#154), on French's own page. */
const french: Destination = { path: "/settings/languages/language", params: { language: "fr" } };

/** Each new setting: the version that added it, the page it's on, its row's name, and the page What's new opens for it. */
export const NEW_SETTINGS: Record<string, { version: string; page: SettingPage; label: string; open: Destination }> = {
  symbolsStay: { version: "3.0.3", page: "/settings/symbols", label: symbolsStayLabel, open: "/settings/symbols" },
  emojiStays: { version: "3.0.3", page: "/settings/symbols", label: emojiStaysLabel, open: "/settings/symbols" },
  largerEmoji: { version: "3.0.3", page: "/settings/symbols", label: largerEmojiLabel, open: "/settings/symbols" },
  accentColour: { version: "3.0.3", page: "/settings/look", label: accentTitle, open: "/settings/look" },
  swipeTrail: { version: "3.0.3", page: "/settings/touchpad", label: swipeTrailLabel, open: "/settings/touchpad" },
  doubleSpaceCursor: { version: "3.0.3", page: "/settings/gestures", label: doubleSpaceLabel, open: "/settings/gestures" },
  tripleSpaceSelect: { version: "3.0.3", page: "/settings/gestures", label: tripleSpaceLabel, open: "/settings/gestures" },
  deleteFlick: { version: "3.0.3", page: "/settings/gestures", label: deleteFlickLabel, open: "/settings/gestures" },
  notices: { version: "3.0.4", page: "/settings", label: noticesText.title, open: "/settings/notices" },
  waitForTyping: { version: "3.0.4", page: "/settings/touchpad", label: waitLabel, open: "/settings/touchpad" },
  homeShortcuts: { version: "3.0.4", page: "/settings/touchpad", label: homeShortcutsLabel, open: "/settings/touchpad" },
  flickPick: { version: "3.0.4", page: "/settings/gestures", label: flickPickLabel, open: "/settings/gestures" },
  frenchRegion: { version: "3.0.4", page: "/settings/languages", label: "French's region", open: french },
};

/** The word in the badge. */
export const NEW = "NEW";

/** The new settings among [fresh] that sit on [page]. */
export const newOn = (fresh: readonly string[], page: SettingPage) => fresh.filter(id => NEW_SETTINGS[id]?.page === page);

/** A setting row's badge: "NEW" while [id] is new, or none. */
export const badge = (state: { newSettings: readonly string[] }, id: string) => state.newSettings.includes(id) ? NEW : undefined;

/** A group row's badge on the top of Settings: "NEW" while anything on [page] is new, or none. */
export const groupBadge = (state: { newSettings: readonly string[] }, page: SettingPage) =>
  newOn(state.newSettings, page).length > 0 ? NEW : undefined;
