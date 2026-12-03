import { useEffect } from "react";
import { Field, Row, Screen, Section, replace, setRouteParents, useSnapshot } from "ink";
import { chevronRight, close } from "ink/icons";
import { backToFrontPage, checkFeed, state } from "../../lib/titankeys";
import { noticesText } from "../../lib/connected-text";
import { connectedState } from "../../lib/connected";
import { parentOf } from "../../lib/settings-tree";
import { RESET_NOTE, resetDone } from "./reset-most";
import { Note } from "../../lib/note";
import { SupportCard } from "../../lib/support-art";
import { openSupport } from "../../lib/support";
import { useRecheck } from "../../lib/system-needs";
import { noticeCount } from "../../lib/notice-rows";
import { type SettingPage, groupBadge } from "../../lib/new-settings";
import { TitanToolsCard } from "../../lib/titantools-card";
import { languagesLabel } from "./languages";
import { snippetsLabel } from "./snippets/index";
import { touchpadNote, touchpadTitle } from "./touchpad";
import { gesturesNote, gesturesTitle } from "./gestures";
import { keysNote, keysTitle } from "./keys";
import { symbolsNote, symbolsTitle } from "./symbols";
import { barNote, barTitle } from "./bar";
import { lookNote, lookTitle } from "./look";
import { dataNote, dataTitle } from "./data/index";
import { helpNote, helpTitle } from "./help";

// Links into Settings land with their parent pages under them, so ← and Back go up and never to the front page.
setRouteParents(parentOf);

/** Each group on the top of Settings (#173, option A): its page, and a line naming what's inside. F: draft lines. */
const GROUPS: { title: string; note: string; page: SettingPage | "/settings/snippets" }[] = [
  { title: touchpadTitle, note: touchpadNote, page: "/settings/touchpad" },
  { title: gesturesTitle, note: gesturesNote, page: "/settings/gestures" },
  { title: keysTitle, note: keysNote, page: "/settings/keys" },
  { title: symbolsTitle, note: symbolsNote, page: "/settings/symbols" },
  { title: "Snippets", note: "", page: "/settings/snippets" },
  { title: barTitle, note: barNote, page: "/settings/bar" },
  { title: lookTitle, note: lookNote, page: "/settings/look" },
  { title: dataTitle, note: dataNote, page: "/settings/data" },
  { title: helpTitle, note: helpNote, page: "/settings/help" },
];

/**
 * The top of Settings (#173, option A): Notices, then a short list of groups, each with a line naming
 * what's inside, so every setting is one tap in and someone who reads little still sees where it is. × goes to the front page,
 * and there is no ←.
 */
export default function Settings() {
  const result = useSnapshot(state);
  // The News feed's cards count too, as TitanKeys notifications shows them (lib/notice-rows.tsx).
  const connected = useSnapshot(connectedState);
  const closeAction = { icon: close, onPress: () => replace("/") };
  // Back with nothing under the top of Settings goes where × goes, the front page and its playground, not out of the app.
  useEffect(() => backToFrontPage(() => replace("/")), []);
  // The note after a reset stays until you leave Settings.
  useEffect(() => () => { resetDone.shown = false; }, []);
  // A newer version shows the day it's out (#137): the feed is asked for as Settings opens, at most every 10 minutes.
  useEffect(checkFeed, []);
  // A setting turned on in Android's own screens shows at once when Settings comes back (lib/system-needs.tsx).
  useRecheck(state);
  if (result.status !== "ready") return <Screen title="Settings" rightAction={closeAction} />;
  const settings = result.data;
  const count = noticeCount(settings, connected);
  return <Screen title="Settings" rightAction={closeAction}>
    {/* No warning rows up here (owner, 2026-12-02, #174): they live in Settings > Notices. Its row is accented with their
        count while there are any, and its line counts them (#182). */}
    <Row title={noticesText.title} badge={count > 0 ? String(count) : groupBadge(settings, "/settings")}
      subtitle={noticesText.rowNote(count)} endIcon={chevronRight} href="/settings/notices" />
    {/* First in Settings (owner, 2026-11-16: "Languages shd be first in settings"). Each language's page has its input methods,
        its fixes and its punctuation (#173). */}
    <Row title="Languages" badge={groupBadge(settings, "/settings/languages")}
      subtitle={`${languagesLabel(settings)}. Methods, fixes`}
      endIcon={chevronRight} href="/settings/languages" />
    {GROUPS.map(group => {
      const snippets = group.page === "/settings/snippets";
      return <Row key={group.page} title={group.title} badge={snippets ? undefined : groupBadge(settings, group.page as SettingPage)}
        subtitle={snippets ? snippetsLabel(settings) : group.note} endIcon={chevronRight} href={group.page} />;
    })}
    {/* So many settings, it's easy to mess them up (owner, 2026-11-13: "Two resets. Reset most things and reset literally
        everything"). Plain rows: each asks first, on its own page. */}
    <Section title="Start over">
      <Field label="Reset most things" href="/settings/reset-most" />
      <Field label="Reset literally everything" href="/settings/reset-everything" />
      {resetDone.shown && <Note>{RESET_NOTE}</Note>}
    </Section>
    {/* TitanKeys' sidekick app, pushed like a little ad, with its logo (owner, 2026-12-02, #182), at the bottom with Support,
        just above it (owner, 2026-12-02, round 2). */}
    {/* The card on its own, no section header (owner, 2026-12-02). */}
    <TitanToolsCard installed={settings.titanTools} />
    {/* At the very bottom of Settings (owner, 2026-11-19), opening the support page, the bundled HTML page. F's words. */}
    <SupportCard title="Support TitanKeys" lines={["Buy me a sip of coffee?"]}
      onPress={() => void openSupport("page")} />
  </Screen>;
}
