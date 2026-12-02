/**
 * Settings that show in more than one place, by the one name each has everywhere: Settings, the keyboard's quick settings
 * (android/kotlin/com/titankeys/keyboard/QuickSetting.kt), the fun guide (GuideSteps.kt) and the boring guide.
 * tools/checks/setting-names.test.ts keeps them the same.
 */

/** Turns the whole bar on or off: words, the Shift, Alt and Ctrl chips and the clip offer. */
export const barLabel = "Show the bar";

/**
 * The phone's Scroll assistant for apps: with it on, the keys scroll apps when no text field is active. Inside a text field
 * TitanKeys's own touchpad features take over either way. It has no note under it (owner, 2026-11-12), and until it's
 * changed it follows the phone's own Scroll assistant (TypingSettings.touchpadOnlyInFields).
 */
export const scrollLabel = "Scroll assistant";

/**
 * Typing by touching the keys lightly, without pressing them (#173: people asked for "typing by tapping", and couldn't find "Type
 * with a light touch"). Settings > Swiping and touchpad, and its own page's title.
 */
export const tapKeysTitle = "Type by tapping the keys";

/** Exact typing (#173): it says what it's for, terminals and remote desktops. Settings > Keys. */
export const exactTypingTitle = "Exact typing for terminals (experimental)";

/**
 * Settings > Look and feel > Haptics, and the keyboard's quick setting. Never "vibration" in what people read (owner, 2026-12-02,
 * #182: "don't call it vibration, call it haptics, everywhere").
 */
export const hapticsTitle = "Haptics";

/** Settings > Symbols and emoji. */
export const shortcodesLabel = "Type :name: for an emoji";

/**
 * A sub-setting of Scroll assistant, only while it's off: the home screen keeps the phone's shortcuts (#148). On to start. Its
 * note says it's the fix for shortcuts that don't work, and that Scroll assistant stays on there (owner, 2026-12-02). F: draft.
 */
export const homeShortcutsLabel = "Keep the home screen's shortcuts";
export const homeShortcutsNote = "Turn this on if the home screen's letter shortcuts or Space to home aren't working. Scroll assistant stays on for the home screen. Or use TitanTools.";

/** A new text box waits for you, as after Back (#134). Off to start. */
export const waitLabel = "Wait for me to start typing";
export const waitNote = "A new text box keeps TitanKeys away until you press a key or tap the box.";

/** Space taps: a double tap moves the cursor, a triple tap selects words. The quick setting turns both (#120). */
export const cursorLabel = "Space taps move and select";

/** Settings > Gestures: each gesture has its own switch (#120). The swipe trail is in Settings > Swiping and touchpad. */
export const doubleSpaceLabel = "Double Space moves the cursor";
export const tripleSpaceLabel = "Triple Space selects";
export const deleteFlickLabel = "Flick from Backspace deletes a word";
/**
 * Flick up to pick one of the bar's three words (#118): on to start, and only while swipe typing is off, where it's reliable
 * (owner, 2026-12-02, #118 final). With swipe typing on the switch shows off and can't be turned on, and its line says why.
 */
export const flickPickLabel = "Flick up to pick a word";
export const flickPickNote = (swipeTyping: boolean) => swipeTyping
  ? "Off while swipe typing is on, so it never gets in a swipe's way."
  : "Flick up on the keys, under the word you want.";
export const swipeTrailLabel = "Swipe trail on the bar";

/** The Sym panel stays open after a pick, until Sym or Back (#110). */
export const symbolsStayLabel = "Keep symbols open after a pick";
export const emojiStaysLabel = "Keep emoji open after a pick";
export const panelStaysNote = "Close it with Sym or Back.";
export const largerEmojiLabel = "Larger emoji";

/** Alt + Backspace as Delete on a PC (owner, 2026-11-13: "alt+backspace = forward delete too"). On to start. */
export const altBackspaceLabel = "Alt + Backspace deletes forward";
export const altBackspaceNote = "Like Delete on a PC. Off, Android deletes the whole line instead.";

/** The two held shortcuts, each a switch, on to start (owner, 2026-11-13: "why is delete a word shift backspace and next keyboard alt sym not toggleable?"). */
export const shiftBackspaceLabel = "Hold Shift + Backspace to delete a word";
export const shiftBackspaceNote = "Off, it deletes one letter, as Backspace does.";
export const altSymLabel = "Hold Alt + Sym for the next keyboard";
export const altSymNote = "Off, Android's own keyboard switcher still works.";

/**
 * Settings > Accent colour (#111). It changes every accent TitanKeys draws: the keyboard, the bar, the guide, the front page,
 * the support page and these pages (owner, 2026-11-13: "literally everything globally"). The ids are Accent.kt's, which holds
 * the colours, each checked to stay readable (tools/checks/accent.test.ts). Off, it roasts you (the Orchestrator's line, the
 * owner may change it).
 */
export const accentTitle = "Accent colour";
export const accentChoices = [
  { value: "off", label: "Off" },
  { value: "orange", label: "Orange" },
  { value: "blue", label: "Blue" },
  { value: "teal", label: "Teal" },
  { value: "green", label: "Green" },
  { value: "purple", label: "Purple" },
  { value: "pink", label: "Pink" },
  { value: "gold", label: "Gold" },
  { value: "red", label: "Red" },
  { value: "yellow", label: "Yellow" },
  { value: "lime", label: "Lime" },
  { value: "cyan", label: "Cyan" },
  { value: "indigo", label: "Indigo" },
  { value: "magenta", label: "Magenta" },
  { value: "phone", label: "Phone colour" },
] as const;
/** Custom's hue, as "hue:210" (Accent.kt's HUE), 0 to 359, or null for any other choice. */
export const hueOf = (id: string) => {
  const match = /^hue:(-?\d+)$/.exec(id);
  return match ? ((Number(match[1]) % 360) + 360) % 360 : null;
};
export const customTitle = "Custom";
export const accentLabel = (id: string) => {
  const hue = hueOf(id);
  if (hue !== null) return `${customTitle}, ${hue}°`;
  return accentChoices.find(choice => choice.value === id)?.label ?? "Orange";
};
export const accentsNote = (id: string) => id === "off"
  ? "No accents anywhere. Boring, just like you."
  : id === "phone"
    ? "Your phone's own colour, nudged lighter or darker so it shows up on black."
    : hueOf(id) !== null
      ? "Your own hue, made lighter or darker so it shows up on black."
      : "Used for the small marks on the keys, the bar, the guide and these pages.";
