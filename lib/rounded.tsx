import { CanvasPath, Rectangle } from "ink";

/**
 * Rounded boxes for an Ink canvas, which only has square rectangles. Use the radii in lib/radii.ts.
 *
 * A path draws above the canvas's text and icons, so a fill is made of rectangles, which draw in order like any other: a slice
 * for each row of pixels in the corners, and one rectangle for the middle. An outline is one path along the edge, so it never
 * covers what is inside.
 *
 * Ink snaps a canvas rectangle to whole pixels with no antialiasing, so a fill's corners are stairs, and on a bright fill (a
 * button, a logo) they look jagged (owner, 2026-12-02: "its edges are jagged"). Paths are antialiased, so a [smooth] fill is
 * drawn a little smaller and a band of its own colour is drawn along its true edge as a path: the band covers the stairs and its
 * outer edge is smooth. Being a path, the band draws above text, so use [smooth] only where nothing comes within a few units of
 * the edge (cards, buttons, round icons), and never under another fill that must show above it, such as a slider's track.
 */
type Box = { x: number; y: number; width: number; height: number; radius: number };

/** The smooth edge band's width, in canvas units: wider than a pixel's rounding, so no stair shows past it. */
export const SMOOTH_EDGE = 2;

/** How far in the curve starts on a row [down] pixels from the top or bottom of a corner of [radius]. */
function indent(radius: number, down: number) {
  const fromCentre = radius - down;
  return radius - Math.sqrt(Math.max(0, radius * radius - fromCentre * fromCentre));
}

const clamp = ({ width, height, radius }: Box) => Math.max(0, Math.min(radius, width / 2, height / 2));

/** [box] made smaller by [by] on every side, its corners following. */
const inset = (box: Box, by: number): Box => ({ x: box.x + by, y: box.y + by, width: Math.max(0, box.width - 2 * by),
  height: Math.max(0, box.height - 2 * by), radius: Math.max(0, clamp(box) - by) });

/** The rectangles of a filled box with round corners: a slice per row in the corners, and the middle. */
function slices(box: Box, fill: string, keyPrefix: string) {
  const { x, y, width, height } = box;
  const radius = clamp(box);
  const rows = Math.ceil(radius);
  const parts = [];
  for (let row = 0; row < rows; row++) {
    const inset = indent(radius, row + .5);
    const sliceHeight = Math.min(1, radius - row);
    parts.push(<Rectangle key={`${keyPrefix}-top-${row}`} x={x + inset} y={y + row} width={width - 2 * inset} height={sliceHeight} fill={fill} />);
    parts.push(<Rectangle key={`${keyPrefix}-bottom-${row}`} x={x + inset} y={y + height - row - sliceHeight} width={width - 2 * inset}
      height={sliceHeight} fill={fill} />);
  }
  parts.push(<Rectangle key={`${keyPrefix}-middle`} x={x} y={y + radius} width={width} height={height - 2 * radius} fill={fill} />);
  return parts;
}

/**
 * A filled box with round corners. With [onPress] the whole box is one press area: an invisible rectangle over it (a canvas
 * rectangle with no fill draws nothing but still takes presses), so a press that moves a pixel still counts, and it plays the
 * app's Press haptic like every other press in Settings. [smooth] gives it antialiased edges (see above).
 */
export function RoundedFill(props: Box & { fill: string; onPress?: () => void; keyPrefix?: string; smooth?: boolean }) {
  const { fill, onPress, keyPrefix = "rounded", smooth = false } = props;
  const box: Box = { x: props.x, y: props.y, width: props.width, height: props.height, radius: props.radius };
  const parts = smooth ? [
    ...slices(inset(box, SMOOTH_EDGE / 2), fill, keyPrefix),
    <CanvasPath key={`${keyPrefix}-edge`} points={roundedOutline(inset(box, SMOOTH_EDGE / 2))} stroke={fill} strokeWidth={SMOOTH_EDGE} />,
  ] : slices(box, fill, keyPrefix);
  if (onPress) parts.push(<Rectangle key={`${keyPrefix}-press`} x={box.x} y={box.y} width={box.width} height={box.height} onPress={onPress} />);
  return parts;
}

/**
 * The points along the edge of a box with round corners, as a closed line. Each corner gets a point every few units, so a large
 * corner stays round rather than a few straight cuts.
 */
export function roundedOutline(box: Box, steps = Math.max(6, Math.ceil(clamp(box) / 3))): (readonly [number, number])[] {
  const { x, y, width, height } = box;
  const radius = clamp(box);
  const corners: [cx: number, cy: number, start: number][] = [
    [x + width - radius, y + radius, -Math.PI / 2],
    [x + width - radius, y + height - radius, 0],
    [x + radius, y + height - radius, Math.PI / 2],
    [x + radius, y + radius, Math.PI],
  ];
  const points: (readonly [number, number])[] = [];
  for (const [cx, cy, start] of corners)
    for (let step = 0; step <= steps; step++) {
      const angle = start + step / steps * Math.PI / 2;
      points.push([cx + radius * Math.cos(angle), cy + radius * Math.sin(angle)] as const);
    }
  points.push(points[0]);
  return points;
}

/** An outlined box with round corners. */
export function RoundedOutline(props: Box & { stroke: string; strokeWidth: number }) {
  const { stroke, strokeWidth, ...box } = props;
  return <CanvasPath points={roundedOutline(box)} stroke={stroke} strokeWidth={strokeWidth} />;
}
