import { Canvas, CanvasText, Rectangle, Stack } from "ink";
import { CREAM, DIVIDER, INK, MUTED, useAccent } from "./brand";
import { DISMISS, type NoticeIcon } from "./notices";
import { wrapWords } from "./release-notes-format";
import { RoundedFill, RoundedOutline } from "./rounded";

/**
 * A notice as a notification card on Settings > Notices (owner, 2026-12-02, #174 addition: "rn it looks so weird, idk what I'm
 * looking at"), in the Support page's card style: the dark surface, round corners and a thin accent outline. An icon, a short
 * title and a short line.
 *
 * Like a phone's notifications (owner, 2026-12-02, round 2): the card itself is the button, and a tap does its main action,
 * which the filled pill names; Dismiss is a small secondary control, and a dismissed notice is gone. Every press plays the app's
 * Press haptic, like every other press in Settings: the card is a pressable Stack, and Dismiss one canvas press area.
 */
export type CardAction = { label: string; onPress: () => void };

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
const SURFACE = "#110E0C";
const ICON_SURFACE = "#1C1714";
/** A canvas line doesn't wrap: lines break by words, at a width that leaves room for wide letters. */
const chars = (size: number, width: number) => Math.floor(width / (.56 * size));

const GLYPHS: Record<NoticeIcon, string> = { warning: "!", update: "↑", news: "i", good: "★" };


/** A pill's width: its label and some room, at least a thumb's width. */
const pillWidth = (label: string, size: number) => Math.max(110, Math.round(label.length * .56 * size + 44));

export function NoticeCard({ icon, title, text, action, onDismiss }: {
  icon: NoticeIcon; title: string; text: string;
  /** What a tap on the card does, named on its filled pill. */
  action?: CardAction;
  /** Dismiss, where the notice can be dismissed. */
  onDismiss?: () => void;
}) {
  const accent = useAccent();
  const titleLines = wrapWords(title, chars(TITLE_SIZE, TEXT_WIDTH));
  const textLines = text ? wrapWords(text, chars(TEXT_SIZE, TEXT_WIDTH)) : [];
  const textTop = PAD + titleLines.length * TITLE_LINE + 2;
  const hasRow = Boolean(action || onDismiss);
  const buttonsTop = textTop + textLines.length * TEXT_LINE + (hasRow ? 16 : 0);
  const height = Math.max(PAD * 2 + ICON, buttonsTop + (hasRow ? BUTTON_HEIGHT : 0) + PAD);
  const warning = icon === "warning";
  // Dismiss sits at the end of the row, smaller and quieter than the action, so it reads as the secondary choice.
  const dismissSize = 19;
  const dismissWidth = pillWidth(DISMISS, dismissSize) - 14;
  const dismissX = WIDTH - PAD - dismissWidth;
  const actionWidth = action ? Math.min(pillWidth(action.label, TEXT_SIZE), dismissX - LEFT - 12) : 0;
  const canvas = <Canvas width={WIDTH} height={height}>
    <RoundedFill x={1} y={1} width={WIDTH - 2} height={height - 2} radius={28} fill={SURFACE} smooth />
    <RoundedOutline x={1} y={1} width={WIDTH - 2} height={height - 2} radius={28} stroke={accent} strokeWidth={1.5} />
    <RoundedFill keyPrefix="icon" x={PAD} y={PAD} width={ICON} height={ICON} radius={ICON / 2} fill={warning ? accent : ICON_SURFACE} smooth />
    <CanvasText x={PAD} y={PAD} width={ICON} height={ICON} size={28} align="center" colour={warning ? INK : accent}>{GLYPHS[icon]}</CanvasText>
    {titleLines.map((line, index) => <CanvasText key={`title-${index}`} x={LEFT} y={PAD - 2 + index * TITLE_LINE} width={TEXT_WIDTH}
      height={TITLE_LINE} size={TITLE_SIZE} colour={CREAM} align="start">{line}</CanvasText>)}
    {textLines.map((line, index) => <CanvasText key={`text-${index}`} x={LEFT} y={textTop + index * TEXT_LINE} width={TEXT_WIDTH}
      height={TEXT_LINE} size={TEXT_SIZE} colour={MUTED} align="start">{line}</CanvasText>)}
    {action && <RoundedFill keyPrefix="action" x={LEFT} y={buttonsTop} width={actionWidth} height={BUTTON_HEIGHT} radius={BUTTON_HEIGHT / 2}
      fill={accent} smooth />}
    {action && <CanvasText x={LEFT} y={buttonsTop} width={actionWidth} height={BUTTON_HEIGHT} size={TEXT_SIZE} align="center"
      colour={INK}>{action.label}</CanvasText>}
    {onDismiss && <RoundedOutline x={dismissX} y={buttonsTop + 4} width={dismissWidth} height={BUTTON_HEIGHT - 8}
      radius={(BUTTON_HEIGHT - 8) / 2} stroke={DIVIDER} strokeWidth={1.5} />}
    {onDismiss && <CanvasText x={dismissX} y={buttonsTop} width={dismissWidth} height={BUTTON_HEIGHT} size={dismissSize} align="center"
      colour={MUTED}>{DISMISS}</CanvasText>}
    {/* Dismiss's press area: a little bigger than what's drawn, all the way to the card's edge, so a thumb finds it. Drawn
        last, so it wins over the card's own press. */}
    {onDismiss && <Rectangle x={dismissX - 12} y={buttonsTop - 8} width={WIDTH - dismissX + 11} height={BUTTON_HEIGHT + 16}
      onPress={onDismiss} />}
  </Canvas>;
  const label = [title, text].filter(Boolean).join(". ");
  return action
    ? <Stack accessibilityLabel={label} accessibilityValue={action.label} onPress={action.onPress}>{canvas}</Stack>
    : <Stack accessibilityLabel={label}>{canvas}</Stack>;
}
