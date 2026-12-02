import { useEffect, useState } from "react";
import { Field, Screen, Section, navigate, useSnapshot } from "ink";
import { MUTED, useAccent } from "../../lib/brand";
import { bugState, deleteBug, startBug, stopBug, watchBug } from "../../lib/bug";
import { bugText as text, duration } from "../../lib/bug-text";
import { allowNotifications } from "../../lib/connected";
import { StatusLine } from "../../lib/contribute";
import { Note, Notes } from "../../lib/note";
import { playHaptic } from "../../lib/app-haptics";

/** The report form, with the recording attached by itself (#97). */
const sendIt = () => navigate({ path: "/settings/report", params: { kind: "recording" } });

/**
 * Record a bug (#64): record, stop, and the report form opens with the recording attached (#97). Back here, see what's in
 * it and send it. With the screen (#139), a video of the screen is made beside it, which Android asks about every time.
 */
export default function RecordBug() {
  const accent = useAccent();
  const result = useSnapshot(bugState);
  // While it records, the time left counts down here too, as the notification may be off.
  const [now, setNow] = useState(0);
  const recording = result.status === "ready" && result.data.recording;
  useEffect(() => {
    if (!recording) return;
    const started = Date.now();
    const tick = setInterval(() => {
      setNow(Date.now() - started);
      if (result.status === "ready" && result.data.elapsed + Date.now() - started > result.data.maxMillis) void bugState.refresh();
    }, 1000);
    return () => clearInterval(tick);
  }, [recording]);
  if (result.status !== "ready") return <Screen title={text.title} subtitle={text.subtitle} />;
  const state = result.data;

  if (state.recording) {
    const left = Math.max(0, Math.round((state.maxMillis - state.elapsed - now) / 1000));
    return <Screen title={text.title} subtitle={text.subtitle}>
      <Section title={text.recordingTitle}>
        <StatusLine label={text.recordingTitle} value={text.left(left)} colour={accent} />
        <Field label={text.stop} onPress={() => void stopBug().then(sendIt)}>{""}</Field>
      </Section>
    </Screen>;
  }

  const summary = state.summary;
  if (summary) return <Screen title={text.title}>
    <Section title={text.doneTitle}>
      <StatusLine label={text.length} value={duration(summary.millis)} colour={MUTED} />
      <StatusLine label={text.touches} value={String(summary.touches)} colour={MUTED} />
      <StatusLine label={text.swipes} value={String(summary.swipes)} colour={MUTED} />
      <StatusLine label={text.keys} value={String(summary.keys)} colour={MUTED} />
      {state.video && <StatusLine label={text.screen} value={duration(state.video.millis)} colour={MUTED} />}
    </Section>
    {state.video && <Field label={text.watch} onPress={() => void watchBug()}>{""}</Field>}
    <Section title={text.typedTitle}>
      <Note>{summary.words.length ? summary.words.join(" ") : text.nothingTyped}</Note>
    </Section>
    <Section title={text.warningTitle}>
      <Notes lines={text.warning} />
      {state.video && <Note>{text.screenWarning}</Note>}
    </Section>
    <Field label={text.send} onPress={sendIt}>{""}</Field>
    <Field label={text.again} onPress={() => void startBug(!!state.video)}>{""}</Field>
    <Field label={text.delete} onPress={() => void deleteBug().then(() => playHaptic("app_deleted"))}>{""}</Field>
  </Screen>;

  return <Screen title={text.title} subtitle={text.subtitle}>
    <Section title={text.howTitle}>
      <Notes lines={text.how} />
      {/* What a recording can show, before you start one, as the privacy policy says. */}
      <Note>{text.beforeRecord}</Note>
      <Note>{text.beforeScreen}</Note>
    </Section>
    <Field label={text.record} onPress={() => void startBug()}>{""}</Field>
    <Field label={text.recordScreen} onPress={() => void startBug(true)}>{""}</Field>
    {!state.notificationsAllowed && <>
      <Field label={text.allow} onPress={() => void allowNotifications()}>{""}</Field>
      <Note>{text.notifications}</Note>
    </>}
  </Screen>;
}
