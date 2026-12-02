import { DurationPage } from "../../lib/duration";

/**
 * Exact typing's own hold time (owner, 2026-12-02): Quick by default (ExactTyping.DEFAULT_HOLD_MILLIS), with Hold for symbols'
 * presets and range (ExactTyping.MIN_HOLD_MILLIS to MAX_HOLD_MILLIS). There is no Off: a long press of Shift, Alt or Ctrl uses it.
 */
export default function ExactHold() {
  return <DurationPage title="Hold time"
    subtitle="In these apps, hold a letter this long for its symbol, or hold Shift, Alt or Ctrl alone this long to lock it. Press it again to unlock."
    min={200} max={1000} step={50} canTurnOff={false}
    presets={[{ label: "Quick", millis: 250 }, { label: "Medium", millis: 400 }, { label: "Slow", millis: 600 }]}
    read={settings => settings.exactHoldMillis}
    write={millis => millis === null ? {} : { exactHoldMillis: millis }} />;
}
