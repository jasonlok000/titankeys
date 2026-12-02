import { Canvas, CanvasText, Stack } from "ink";
import { CREAM, DIVIDER, INK, MUTED, useAccent } from "./brand";
import type { NoticeIcon } from "./notices";
import { wrapWords } from "./release-notes-format";
import { RoundedFill, RoundedOutline } from "./rounded";

/**
 * A notice as a notification card on Settings > Notices (owner, 2026-12-02, #174 addition: "rn it looks so weird, idk what I'm
 * looking at"): an icon, a short title, a short line, and its buttons, the action filled in the accent and Dismiss outlined. In
 * the Support page's card style: the dark surface, round corners and a thin accent outline. An earlier one (dismissed or read)
 * is drawn faded, with a plain outline.
 */
export type CardButton = { label: string; onPress: () => void; primary?: boolean };

const WIDTH = 594;
const PAD = 24;
const ICON = 52;
const LEFT = PAD + ICON + 20;
const TEXT_WIDTH = WIDTH - LEFT - PAD;
const TITLE_SIZE = 26;
const TITLE_LINE = 34;
const TEXT_SIZE = 21;
const TEXT_LINE = 28;
const BUTTON_HEIGHT = 46;
const BUTTON_GAP = 12;
const SURFACE = "#110E0C";
const FADED_SURFACE = "#0A0807";
const FADED_TEXT = "#6E6862";
const ICON_SURFACE = "#1C1714";
/** A canvas line doesn't wrap: lines break by words, at a width that leaves room for wide letters. */
const chars = (size: number, width: number) => Math.floor(width / (.56 * size));

const GLYPHS: Record<NoticeIcon, string> = { warning: "!", update: "↑", news: "i", good: "★" };

/** A button's width: its label and some room, at least a thumb's width. */
const buttonWidth = (label: string) => Math.max(120, Math.round(label.length * .56 * TEXT_SIZE + 44));

/** The buttons in rows that fit the card, each as [x, row]. */
function placeButtons(buttons: readonly CardButton[]) {
  const placed: { button: CardButton; x: number; row: number; width: number }[] = [];
  let x = LEFT, row = 0;
  for (const button of buttons) {
    const width = Math.min(buttonWidth(button.label), TEXT_WIDTH);
    if (x > LEFT && x + width > LEFT + TEXT_WIDTH) { x = LEFT; row++; }
    placed.push({ button, x, row, width });
    x += width + BUTTON_GAP;
  }
  return placed;
}

export function NoticeCard({ icon, title, text, buttons, earlier = false }: {
  icon: NoticeIcon; title: string; text: string; buttons: readonly CardButton[]; earlier?: boolean;
}) {
  const accent = useAccent();
  const titleLines = wrapWords(title, chars(TITLE_SIZE, TEXT_WIDTH));
  const textLines = text ? wrapWords(text, chars(TEXT_SIZE, TEXT_WIDTH)) : [];
  const placed = placeButtons(buttons);
  const rows = placed.length ? (placed.at(-1)?.row ?? 0) + 1 : 0;
  const textTop = PAD + titleLines.length * TITLE_LINE + 2;
  const buttonsTop = textTop + textLines.length * TEXT_LINE + (rows ? 16 : 0);
  const height = Math.max(PAD * 2 + ICON, buttonsTop + rows * BUTTON_HEIGHT + Math.max(0, rows - 1) * BUTTON_GAP + PAD);
  const surface = earlier ? FADED_SURFACE : SURFACE;
  const warning = icon === "warning" && !earlier;
  return <Stack accessibilityLabel={[title, text].filter(Boolean).join(". ")}>
    <Canvas width={WIDTH} height={height}>
      <RoundedFill x={1} y={1} width={WIDTH - 2} height={height - 2} radius={28} fill={surface} />
      <RoundedOutline x={1} y={1} width={WIDTH - 2} height={height - 2} radius={28} stroke={earlier ? DIVIDER : accent} strokeWidth={1.5} />
      <RoundedFill keyPrefix="icon" x={PAD} y={PAD} width={ICON} height={ICON} radius={ICON / 2}
        fill={warning ? accent : earlier ? DIVIDER : ICON_SURFACE} />
      <CanvasText x={PAD} y={PAD} width={ICON} height={ICON} size={28} align="center"
        colour={warning ? INK : earlier ? MUTED : accent}>{GLYPHS[icon]}</CanvasText>
      {titleLines.map((line, index) => <CanvasText key={`title-${index}`} x={LEFT} y={PAD - 2 + index * TITLE_LINE} width={TEXT_WIDTH}
        height={TITLE_LINE} size={TITLE_SIZE} colour={earlier ? MUTED : CREAM} align="start">{line}</CanvasText>)}
      {textLines.map((line, index) => <CanvasText key={`text-${index}`} x={LEFT} y={textTop + index * TEXT_LINE} width={TEXT_WIDTH}
        height={TEXT_LINE} size={TEXT_SIZE} colour={earlier ? FADED_TEXT : MUTED} align="start">{line}</CanvasText>)}
      {placed.flatMap(({ button, x, row, width }, index) => {
        const y = buttonsTop + row * (BUTTON_HEIGHT + BUTTON_GAP);
        const filled = button.primary && !earlier;
        return [
          ...RoundedFill({ keyPrefix: `button-${index}`, x, y, width, height: BUTTON_HEIGHT, radius: BUTTON_HEIGHT / 2,
            fill: filled ? accent : surface, onPress: button.onPress }),
          filled ? null : <RoundedOutline key={`outline-${index}`} x={x} y={y} width={width} height={BUTTON_HEIGHT}
            radius={BUTTON_HEIGHT / 2} stroke={MUTED} strokeWidth={1.5} />,
          <CanvasText key={`label-${index}`} x={x} y={y} width={width} height={BUTTON_HEIGHT} size={TEXT_SIZE} align="center"
            colour={filled ? INK : CREAM}>{button.label}</CanvasText>,
        ];
      })}
    </Canvas>
  </Stack>;
}
