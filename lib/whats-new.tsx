import { Canvas, CanvasText, Row, Screen, Section, Stack, navigate, openURL, useSnapshot } from "ink";
import { state } from "./titankeys";
import { titanToolsText } from "./titantools";
import { arrowOutward, chevronRight, close } from "ink/icons";
import { NEW_SETTINGS } from "./new-settings";
import { notesSince, releaseNotesURL, versionWithDate } from "./release-notes";
import { GO, goURL } from "./go";
import { dateText, datedVersion, noteLine, wrapWords } from "./release-notes-format";
import { CREAM, useAccent } from "./brand";
import { Note } from "./note";
import { RoundedFill, RoundedOutline } from "./rounded";
import { openOrGetTitanTools, titanToolsLogo } from "./titantools-card";

/** The small TitanTools logo's size on the highlight card, as titanToolsLogo draws it small. */
const LOGO = 96;

/** The width of the highlight card: a screen's content width, as the support card's. */
const CARD_WIDTH = 594;
const CARD_PAD = 28;
const SUMMARY_SIZE = 30;
const LINE_HEIGHT = 40;
const LABEL_SIZE = 20;
const SURFACE = "#110E0C";
/** A canvas line doesn't wrap: the summary is broken by words, at a width that leaves room for wide letters. */
const CHAR_WIDTH = .56 * SUMMARY_SIZE;

/**
 * The release's one-line summary (the "> " line in release-notes.txt) as a card on top of What's new (#180), so the main
 * differences are the first thing you read. F: draft label.
 *
 * A release whose summary names TitanTools (3.0.4 leads with it) shows TitanTools' logo at the card's end, and a tap on the card
 * opens TitanTools, or gets it, as Settings' TitanTools card does (owner, 2026-12-02). Other releases show none.
 */
function Highlight({ version, date, summary }: { version: string; date: string; summary: string }) {
  const result = useSnapshot(state);
  const accent = useAccent();
  const logo = /\bTitanTools\b/.test(summary);
  const textWidth = CARD_WIDTH - 2 * CARD_PAD - (logo ? LOGO + 20 : 0);
  const lines = wrapWords(summary, Math.floor(textWidth / CHAR_WIDTH));
  const top = CARD_PAD + LABEL_SIZE + 14;
  const height = Math.max(top + lines.length * LINE_HEIGHT + CARD_PAD - 6, logo ? 2 * CARD_PAD + LOGO : 0);
  const logoX = CARD_WIDTH - CARD_PAD - LOGO;
  // The version with its release date (owner, 2026-12-02): "3.0.4 IN SHORT · 4 DEC 2026".
  const label = date ? `${version} in short · ${dateText(date)}` : `${version} in short`;
  // The whole card opens TitanTools, or gets it, as Settings' TitanTools card does (owner, 2026-12-02): a pressable Stack, with
  // the app's Press haptic like every press, and the card's button words for TalkBack.
  const installed = result.status === "ready" && result.data.titanTools;
  const card = logo
    ? { onPress: () => void openOrGetTitanTools(), accessibilityValue: installed ? titanToolsText.open : titanToolsText.get }
    : {};
  return <Stack accessibilityLabel={`${label}. ${summary}`} {...card}>
    <Canvas width={CARD_WIDTH} height={height}>
      <RoundedFill x={1} y={1} width={CARD_WIDTH - 2} height={height - 2} radius={28} fill={SURFACE} smooth />
      <RoundedOutline x={1} y={1} width={CARD_WIDTH - 2} height={height - 2} radius={28} stroke={accent} strokeWidth={1.5} />
      <CanvasText x={CARD_PAD} y={CARD_PAD - 4} width={CARD_WIDTH - 2 * CARD_PAD} height={LABEL_SIZE + 8} size={LABEL_SIZE}
        colour={accent} align="start">{label.toUpperCase()}</CanvasText>
      {lines.map((line, index) => <CanvasText key={index} x={CARD_PAD} y={top + index * LINE_HEIGHT} width={textWidth}
        height={LINE_HEIGHT} size={SUMMARY_SIZE} colour={CREAM} align="start">{line}</CanvasText>)}
      {logo && titanToolsLogo(logoX, CARD_PAD, true)}
    </Canvas>
  </Stack>;
}

/**
 * The release notes of every version newer than `from`, the version someone had before this update, newest first, so a
 * skipped version's changes still show (#121); with no `from`, the current version's. With `onClose` it opens by itself
 * after an update; otherwise it has a back arrow.
 *
 * #180 (owner, 2026-12-02): the summary as a highlight card on top, then the release's sections, every note a plain bullet.
 */
export function WhatsNew({ version, from, onClose, fresh = [] }: { version: string; from?: string | null; onClose?: () => void;
  /** The settings with a New badge (#146): listed after the notes, each opening the page it's on. */
  fresh?: readonly string[] }) {
  const versions = notesSince(from);
  const several = versions.length > 1;
  // Every version shown comes with its release date (owner, 2026-12-02, round 2).
  const subtitle = several ? `New since ${versionWithDate(from ?? "")}. You're on TitanKeys ${versionWithDate(version)}.`
    : onClose ? `You're on TitanKeys ${versionWithDate(version)}.` : `Version ${versionWithDate(version)}`;
  const settings = fresh.filter(id => NEW_SETTINGS[id]);
  const newest = versions[0];
  return <Screen title="What's new" subtitle={subtitle} rightAction={onClose && { icon: close, onPress: onClose }}>
    {newest?.summary ? <Highlight version={newest.version} date={newest.date} summary={newest.summary} /> : null}
    {versions.flatMap(notes => notes.sections.map(section => {
      const title = several && !section.title.includes(notes.version) ? `${datedVersion(notes.version, notes.date)}: ${section.title}`
        : section.title;
      return <Section key={`${notes.version} ${section.title}`} title={title}>
        {section.notes.map(note => <Note key={note.title}>{`• ${noteLine(note)}`}</Note>)}
      </Section>;
    }))}
    {settings.length > 0 && <Section title={settings.length === 1 ? "1 new setting" : `${settings.length} new settings`}>
      {settings.map(id => <Row key={id} title={NEW_SETTINGS[id].label} endIcon={chevronRight}
        onPress={() => navigate(NEW_SETTINGS[id].open as never)} />)}
    </Section>}
    <Row title="Full release notes" endIcon={arrowOutward} onPress={() => void openURL(releaseNotesURL(version))} />
    {GO.whatsNew.map(link => <Row key={link.id} title={link.label} endIcon={arrowOutward} onPress={() => void openURL(goURL(link.id, version))} />)}
  </Screen>;
}
