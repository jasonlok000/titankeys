import { Field, Section, navigate, useAction } from "ink";
import { Toggle } from "./app-haptics";
import { textFor } from "./language-copy";
import { languagePage, languageValues, unavailableNotes } from "./language-page";
import { Note } from "./note";
import { type Language, type LanguageSetting, type LanguageValues, type State, update } from "./titankeys";
import { typingRows, typingUpdate } from "./typing-settings";
import pageText from "../tools/im/page-text.json";
import { fixesLabel } from "../app/settings/fixes";
import { holdLabel } from "../app/settings/hold";
import { sentenceSpacesLabel } from "../app/settings/sentence-spaces";

/**
 * A language's fixes and punctuation, on its own page (#173, option A): what the Typing page held behind its language picker.
 * One place per language: its input methods and options above, these below. Swiping moved to Settings > Swiping and touchpad,
 * Spell out shorthand lives in What gets fixed, and Learn my words in Your words and privacy.
 */
export function FixesAndPunctuation({ settings, language }: { settings: State; language: Language }) {
  const save = useAction(update);
  const local = textFor(language.id);
  const wording = local.settings;
  const own = languageValues(settings, language.id);
  const write = (values: Partial<LanguageValues>) => void save.run(typingUpdate(settings, language.id, values));
  const open = (path: "/settings/hold" | "/settings/sentence-spaces") => navigate({ path, params: { language: language.id } });
  const rows = typingRows(language.id);
  const has = (id: LanguageSetting) => rows.includes(id);
  const doubleSpace = language.stop === "." ? wording.doubleSpace : local.page.languageFullStop.replace("{stop}", language.stop);
  const notes = unavailableNotes(languagePage(language.id)?.settings ?? [], language.name, local);
  const any = (["fixes", "capitals", "sentenceSpaces", "commaSpace", "doubleSpace", "hold"] as const).some(has);
  return <>
    {any && <Section title={fixesTitle}>
      {has("fixes") && <Toggle label={language.id === "en" ? pageText.typing.fixes : wording.fixes} value={own.autocorrect}
        onChange={autocorrect => write({ autocorrect })} />}
      {language.id === "en" && own.autocorrect && <Field label={local.page.fixes} href="/settings/fixes">{fixesLabel(settings)}</Field>}
      {has("capitals") && <Toggle label={wording.capitals} value={own.autoCapitalise}
        onChange={autoCapitalise => write({ autoCapitalise })} />}
      {has("sentenceSpaces") && <Field label={wording.sentenceSpaces} onPress={() => open("/settings/sentence-spaces")}>
        {sentenceSpacesLabel(settings, language.id)}</Field>}
      {has("commaSpace") && <Toggle label={wording.commaSpace} value={own.commaSpace} onChange={commaSpace => write({ commaSpace })} />}
      {has("doubleSpace") && <Toggle label={doubleSpace} value={own.autoPunctuation}
        onChange={autoPunctuation => write({ autoPunctuation })} />}
      {has("hold") && <Field label={wording.hold} onPress={() => open("/settings/hold")}>{holdLabel(settings, language.id)}</Field>}
    </Section>}
    {notes.length > 0 && <Section title={local.page.unavailable}>
      {notes.map(line => <Note key={line} accessible>{line}</Note>)}
    </Section>}
  </>;
}

/** The section's title on every language's page. F: draft. */
export const fixesTitle = "Fixes and punctuation";
