import { Canvas, CanvasIcon, CanvasText, Stack, openURL } from "ink";
import { CREAM, INK, LOGO_ORANGE, MUTED, useAccent } from "./brand";
import { RoundedFill, RoundedOutline } from "./rounded";
import { openTitanTools } from "./titankeys";
import { TITANTOOLS_PAGE, titanToolsText } from "./titantools";
import logoBack from "../assets/titantools/logo-back.svg";
import logoGrid from "../assets/titantools/logo-grid.svg";
import logoT from "../assets/titantools/logo-t.svg";
import logoSwipe from "../assets/titantools/logo-swipe.svg";

/**
 * Settings' TitanTools card (owner, 2026-12-02, #182 item 5): TitanKeys' sidekick app, pushed like a little ad, with its logo.
 * The whole card opens TitanTools when it's installed, or its download page on the website when it isn't (lib/titantools.ts).
 *
 * Drawn smooth (owner, 2026-12-02, round 2: "its edges are jagged"): the logo is vector, its four layers SVG icons that Ink
 * renders antialiased, and the card and its button have smooth edges (lib/rounded.tsx).
 */

const WIDTH = 594;
const HEIGHT = 250;
const PAD = 26;
/** The logo's size, written as the number 124 where it's drawn: Ink renders an SVG icon at the size its CanvasIcon names. */
const LOGO = 124;
const SURFACE = "#110E0C";

/**
 * The TitanTools logo (X:\TitanTools design/logo/titantools-icon.svg, the owner's logo direction C, 2026-11-24) at [x], [y]: 124
 * units, or 96 when [small] (What's new's highlight card): a cream rounded square with a faint grid, a dark T in TitanKeys'
 * cut-letter style, and TitanKeys' orange swipe line through it. Each colour is its own one-colour SVG in assets/titantools, on
 * the logo's 1080 grid, drawn in order. Sizes are written as numbers: Ink renders each SVG at the largest size it's drawn at.
 */
export function titanToolsLogo(x: number, y: number, small = false) {
  return small ? [
    <CanvasIcon key="logo-back" x={x} y={y} size={96} name={logoBack} colour="#FFF1E6" />,
    <CanvasIcon key="logo-grid" x={x} y={y} size={96} name={logoGrid} colour="#E8D9CB" />,
    <CanvasIcon key="logo-t" x={x} y={y} size={96} name={logoT} colour="#160A04" />,
    <CanvasIcon key="logo-swipe" x={x} y={y} size={96} name={logoSwipe} colour={LOGO_ORANGE} />,
  ] : [
    <CanvasIcon key="logo-back" x={x} y={y} size={124} name={logoBack} colour="#FFF1E6" />,
    <CanvasIcon key="logo-grid" x={x} y={y} size={124} name={logoGrid} colour="#E8D9CB" />,
    <CanvasIcon key="logo-t" x={x} y={y} size={124} name={logoT} colour="#160A04" />,
    <CanvasIcon key="logo-swipe" x={x} y={y} size={124} name={logoSwipe} colour={LOGO_ORANGE} />,
  ];
}

/** Opens TitanTools, or its download page when it isn't installed: the card's tap, and the logo's in What's new. */
export async function openOrGetTitanTools() {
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
    onPress={() => void openOrGetTitanTools()}>
    <Canvas width={WIDTH} height={HEIGHT}>
      <RoundedFill x={1} y={1} width={WIDTH - 2} height={HEIGHT - 2} radius={28} fill={SURFACE} smooth />
      <RoundedOutline x={1} y={1} width={WIDTH - 2} height={HEIGHT - 2} radius={28} stroke={accent} strokeWidth={1.5} />
      {titanToolsLogo(PAD, PAD)}
      <CanvasText x={left} y={PAD - 2} width={width} height={46} size={36} colour={CREAM} align="start">{text.title}</CanvasText>
      <CanvasText x={left} y={72} width={width} height={30} size={22} colour={accent} align="start">{text.tagline}</CanvasText>
      {text.features.map((line, row) =>
        <CanvasText key={row} x={left} y={110 + row * 28} width={width} height={28} size={20} colour={MUTED} align="start">{line}</CanvasText>)}
      <RoundedFill keyPrefix="button" x={left} y={HEIGHT - PAD - 46} width={buttonWidth} height={46} radius={23} fill={accent} smooth />
      <CanvasText x={left} y={HEIGHT - PAD - 46} width={buttonWidth} height={46} size={22} colour={INK} align="center">{`${button} ›`}</CanvasText>
    </Canvas>
  </Stack>;
}
