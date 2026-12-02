import { Canvas, CanvasPath, CanvasText, Rectangle, Stack, openURL } from "ink";
import { CREAM, INK, LOGO_ORANGE, MUTED, useAccent } from "./brand";
import { RoundedFill, RoundedOutline } from "./rounded";
import { openTitanTools } from "./titankeys";
import { TITANTOOLS_PAGE, titanToolsText } from "./titantools";

/**
 * Settings' TitanTools card (owner, 2026-12-02, #182 item 5): TitanKeys' sidekick app, pushed like a little ad, with its logo.
 * The whole card opens TitanTools when it's installed, or its download page on the website when it isn't (lib/titantools.ts).
 */

const WIDTH = 594;
const HEIGHT = 250;
const PAD = 26;
const LOGO = 124;
const SURFACE = "#110E0C";

/**
 * The TitanTools logo (X:\TitanTools design/logo/titantools-icon.svg, the owner's logo direction C, 2026-11-24), drawn on a
 * canvas from its 1080-unit shapes: a cream rounded square with a faint grid, a dark T in TitanKeys' cut-letter style, and
 * TitanKeys' orange swipe line through it. Parts for a canvas at [x], [y], [size].
 */
export function titanToolsLogo(x: number, y: number, size: number) {
  const k = size / 1080;
  const at = (units: number) => units * k;
  const radius = at(230);
  const parts = [<RoundedFill key="logo-back" keyPrefix="logo-back" x={x} y={y} width={size} height={size} radius={radius} fill="#FFF1E6" />];
  // The grid, kept inside the round corners.
  for (const line of [180, 360, 540, 720, 900]) {
    const fromEdge = Math.min(line, 1080 - line);
    const inset = fromEdge >= 230 ? 0 : 230 - Math.sqrt(230 * 230 - (230 - fromEdge) ** 2);
    const width = Math.max(1, at(6));
    parts.push(<Rectangle key={`grid-v-${line}`} x={x + at(line) - width / 2} y={y + at(inset)} width={width} height={size - 2 * at(inset)} fill="#E8D9CB" />);
    parts.push(<Rectangle key={`grid-h-${line}`} x={x + at(inset)} y={y + at(line) - width / 2} width={size - 2 * at(inset)} height={width} fill="#E8D9CB" />);
  }
  // The T: its bar, cut at a slant on the right, and its stem.
  parts.push(<Rectangle key="t-bar" x={x + at(310)} y={y + at(340)} width={at(420)} height={at(85)} fill="#160A04" />);
  const rows = Math.max(1, Math.ceil(at(85)));
  for (let row = 0; row < rows; row++) {
    const top = 340 + row * 85 / rows;
    const right = 790 - (top + 85 / rows / 2 - 340) * 60 / 85;
    parts.push(<Rectangle key={`t-cut-${row}`} x={x + at(730)} y={y + at(top)} width={Math.max(0, at(right - 730))} height={at(85 / rows) + .5} fill="#160A04" />);
  }
  parts.push(<Rectangle key="t-stem" x={x + at(505)} y={y + at(425)} width={at(90)} height={at(325)} fill="#160A04" />);
  // The swipe line, drawn last: paths draw above everything on a canvas.
  parts.push(<CanvasPath key="swipe" points={[[x + at(322.5), y + at(752)], [x + at(777.5), y + at(356)]]} stroke={LOGO_ORANGE} strokeWidth={at(19)} />);
  return parts;
}

/** Opens TitanTools, or its download page when it isn't installed. */
async function open() {
  if (!(await openTitanTools().catch(() => false))) await openURL(TITANTOOLS_PAGE);
}

export function TitanToolsCard({ installed }: { installed: boolean }) {
  const accent = useAccent();
  const text = titanToolsText;
  const left = PAD + LOGO + 24;
  const width = WIDTH - left - PAD;
  const button = installed ? text.open : text.get;
  const buttonWidth = 236;
  return <Stack accessibilityLabel={`${text.title}. ${text.tagline}. ${text.features.join(" ")}`} accessibilityValue={button}
    onPress={() => void open()}>
    <Canvas width={WIDTH} height={HEIGHT}>
      <RoundedFill x={1} y={1} width={WIDTH - 2} height={HEIGHT - 2} radius={28} fill={SURFACE} />
      <RoundedOutline x={1} y={1} width={WIDTH - 2} height={HEIGHT - 2} radius={28} stroke={accent} strokeWidth={1.5} />
      {titanToolsLogo(PAD, PAD, LOGO)}
      <CanvasText x={left} y={PAD - 2} width={width} height={46} size={36} colour={CREAM} align="start">{text.title}</CanvasText>
      <CanvasText x={left} y={72} width={width} height={30} size={22} colour={accent} align="start">{text.tagline}</CanvasText>
      {text.features.map((line, row) =>
        <CanvasText key={row} x={left} y={110 + row * 28} width={width} height={28} size={20} colour={MUTED} align="start">{line}</CanvasText>)}
      <RoundedFill keyPrefix="button" x={left} y={HEIGHT - PAD - 46} width={buttonWidth} height={46} radius={23} fill={accent} />
      <CanvasText x={left} y={HEIGHT - PAD - 46} width={buttonWidth} height={46} size={22} colour={INK} align="center">{`${button} ›`}</CanvasText>
    </Canvas>
  </Stack>;
}
