import { useEffect, useState } from "react";
import { Button, Field, Screen, Section, SettingsChoices, Stack, TextInput, back, useAction, useRouteParams, useSnapshot } from "ink";
import { Toggle, playHaptic } from "../../lib/app-haptics";
import { FEEDBACK_ADDRESS, copyText } from "../../lib/titankeys";
import { Note } from "../../lib/note";
import { type ReportKind, emailReport, reportKinds, reportState, sendReport } from "../../lib/report";
import { behindLine } from "../../lib/notices";
import { versionWithDate } from "../../lib/release-notes";
import { watchBug } from "../../lib/bug";
import { bugText } from "../../lib/bug-text";

/** After Send, on every form (#164, owner: option A, "take a while", no number). */
const SENT_NOTE = "Thanks. It's with us now, and only we can read it. We read every message, but a reply can take a while.";

/**
 * The report form (#97), for Report a bug, Suggest an idea, Record a bug and the crash offer: what kind, what happened,
 * what you expected, an email for a reply if you want one, and what goes with it. Nothing goes until Send. It's sealed on
 * the phone so only we can read it (Reports.kt). If it can't go, it waits on the phone and the form offers email (#74).
 *
 * The route's `kind` picks the kind to start on: "idea", or "recording" from Record a bug. A waiting crash report starts
 * on Crash or freeze.
 */
export default function Report() {
  const params = useRouteParams();
  const result = useSnapshot(reportState);
  if (result.status !== "ready") return <Screen title="Report a bug" />;
  return <ReportForm start={params.kind === "idea" ? "idea" : result.data.crash ? "crash" : null} {...result.data}
    fromRecording={params.kind === "recording"} />;
}

function ReportForm({ start, recording: hasRecording, video: hasVideo, crash: hasCrash, froze, version, phone, android, latest, fromRecording }: {
  start: ReportKind | null;
  recording: boolean;
  video: boolean;
  crash: boolean;
  froze: boolean;
  version: string;
  phone: string;
  android: string;
  latest: string;
  fromRecording: boolean;
}) {
  const [kind, setKind] = useState<ReportKind | null>(start);
  const [what, setWhat] = useState("");
  const [expected, setExpected] = useState("");
  const [email, setEmail] = useState("");
  // The recording can show what was typed, so it starts on only when the form came straight from Record a bug's Stop, where
  // the user just recorded it to send. Otherwise sending it is opt-in (review of #97; the Orchestrator's call, for the owner).
  const [recording, setRecording] = useState(hasRecording && fromRecording);
  // The screen video (#139) goes the same way: on after Stop, where the form shows it with what it holds, and the user can
  // watch it and leave it out before Send.
  const [video, setVideo] = useState(hasVideo && fromRecording);
  const [outcome, setOutcome] = useState<"sent" | "kept" | "large" | null>(null);
  const [noMail, setNoMail] = useState(false);
  const [copied, setCopied] = useState(false);
  // Never on by itself: only a recording gone from the phone turns it off.
  useEffect(() => { if (!hasRecording) setRecording(false); }, [hasRecording]);
  // Never on by itself: only a video gone from the phone turns it off.
  useEffect(() => { if (!hasVideo) setVideo(false); }, [hasVideo]);
  const idea = kind === "idea";
  const emailOk = email.trim() === "" || /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(email.trim());
  const send = useAction(async () => {
    // Every field is optional (owner, 2026-11-24): nobody should have to write much to tell us something broke. A report with
    // no kind picked goes as "Something else"; the versions, and any crash report or recording, still go along.
    const sent = await sendReport({ kind: kind ?? "other", what, expected: idea ? "" : expected, email: email.trim(), recording, video: hasVideo && video, crash: hasCrash });
    setOutcome(sent);
    if (sent === "sent") playHaptic("app_picked");
  });
  const mail = useAction(async () => {
    const opened = await emailReport(kind ?? "other");
    setNoMail(!opened);
  });

  if (outcome === "sent") return <Screen title="Sent" subtitle={SENT_NOTE}>
    <Field label="Done" onPress={back}>{""}</Field>
  </Screen>;

  if (outcome) return <Screen title="Couldn't send it"
    subtitle={outcome === "large" ? "It's too big to send from here. It's kept on your phone, so you can email it instead."
      : "No connection, or our server's busy. It's kept on your phone. Try again later, or email it instead."}>
    <Field label="Email it instead" onPress={() => void mail.run()}>{""}</Field>
    {noMail && <>
      <Note>{`No mail app here. Send it to ${FEEDBACK_ADDRESS} from wherever you do email.`}</Note>
      <Field label={copied ? "Copied." : "Copy address"}
        onPress={() => void copyText("TitanKeys feedback address", FEEDBACK_ADDRESS).then(() => setCopied(true))}>{""}</Field>
    </>}
    {outcome === "kept" && <Field label="Try again" onPress={() => { setOutcome(null); void send.run(); }}>{""}</Field>}
  </Screen>;

  return <Screen title={idea ? "Suggest an idea" : "Report a bug"}
    subtitle="It comes straight to us, sealed so only we can read it. Nothing goes until you press Send.">
    {latest !== "" && <Note>{behindLine(versionWithDate(version), latest)}</Note>}
    <Section title="What's it about?">
      <SettingsChoices value={kind ?? ""} options={[...reportKinds]} onChange={value => {
        playHaptic("app_picked");
        setKind(value as ReportKind);
      }} />
    </Section>
    <Stack gap={24}>
      <TextInput label={idea ? "Your idea" : "What happened?"} value={what} onChange={setWhat}
        placeholder={idea ? "Optional: what should TitanKeys do?" : "Optional: what you did, and what went wrong"} minLines={3} maxLines={10} action="return" />
      {!idea && <TextInput label="What did you expect?" value={expected} onChange={setExpected} placeholder="Optional" minLines={2} maxLines={6} action="return" />}
      <TextInput label="Your email, if you want a reply" value={email} onChange={setEmail} placeholder="Optional"
        autoCapitalise={false} action="done" />
      {!emailOk && <Note>That email doesn't look right.</Note>}
    </Stack>
    <Section title="Sent with it">
      <Note>{`TitanKeys ${versionWithDate(version)}, ${phone}, Android ${android}`}</Note>
      {hasRecording && <Toggle label="The recording" value={recording} onChange={setRecording} />}
      {hasRecording && recording && <Note>{fromRecording
        ? "From Record a bug. It has your touches and keys, so it can show what you typed while it ran."
        : "Your last Record a bug. It has your touches and keys, so it can show what you typed while it ran."}</Note>}
      {hasRecording && !recording && <Note>Left out. Your last Record a bug stays on your phone.</Note>}
      {hasVideo && <Toggle label="The screen video" value={video} onChange={setVideo} />}
      {hasVideo && video && <>
        <Note>{bugText.screenWarning}</Note>
        <Field label={bugText.watch} onPress={() => void watchBug()}>{""}</Field>
      </>}
      {hasVideo && !video && <Note>Left out. The video stays on your phone.</Note>}
      {hasCrash && <Note>{froze ? "The freeze report: where it froze, and the versions. Nothing you typed. It always goes along."
        : "The crash report: where it crashed, and the versions. Nothing you typed. It always goes along."}</Note>}
    </Section>
    {send.status === "error" && <Note>{send.error.message}</Note>}
    <Button disabled={!emailOk || send.status === "pending"} onPress={() => void send.run()}>
      {send.status === "pending" ? "Sending…" : "Send"}
    </Button>
  </Screen>;
}
