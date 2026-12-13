import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { IMPORTANCE, TOP_ROWS, allRows, behindLine, names, noticeRows } from "../../lib/notices";
import { NEW, NEW_SETTINGS, badge, groupBadge, newOn } from "../../lib/new-settings";
import { newsText, noticesText } from "../../lib/connected-text";
import { noteLine, parseReleaseHistory, parseReleaseNotes, wrapWords } from "../../lib/release-notes-format";
import { TITANTOOLS_PAGE, titanToolsText } from "../../lib/titantools";
import { latestBlock, releaseUrl } from "../announcements/release";
import { problems } from "../announcements/feed";
import type { Notice } from "../../lib/titankeys";

// One notice system (#174), the update notice (#137), swiping off in an app (#142) and New badges (#146).
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");
const board = read("android/kotlin/com/titankeys/keyboard/NoticeBoard.kt");
const notice = (id: string, kind: Notice["kind"], subject = "", extra: Partial<Notice> = {}): Notice =>
  ({ id, kind, subject, critical: false, count: 0, ...extra });

test("the rows sort by the same importance as the bubble (NoticeBoard.Kind)", () => {
  for (const [kind, importance] of Object.entries(IMPORTANCE)) {
    const name = kind[0].toUpperCase() + kind.slice(1);
    expect(board).toMatch(new RegExp(`\\b${name}\\(${importance}, \\d\\)`));
  }
  // Every kind the app knows is one Kotlin sends.
  expect([...board.matchAll(/^\s+(\w+)\(\d, \d\),$/gm)].length).toBe(Object.keys(IMPORTANCE).length);
});

test("rows of a kind merge at the top and stay apart on Settings > Notices", () => {
  const list = [notice("update:3.0.5", "update", "3.0.5"), notice("swiping:com.whatsapp", "swipingOff", "WhatsApp"),
    notice("swiping:jp.naver.line.android", "swipingOff", "LINE"), notice("updated:3.0.4", "updated", "3.0.4"),
    notice("new-settings:3.0.4", "newSettings", "", { count: 3 })];
  const top = noticeRows(list, "https://example.com/release");
  expect(top.map(row => row.line)).toEqual([
    "No swiping in WhatsApp and LINE. Set it to Sliding Mode 1.",
    "TitanKeys 3.0.5 is out.",
    "Updated to 3.0.4 (4 Dec 2026): what's new, 3 new settings.",
  ]);
  expect(top[0].buttons.map(button => button.label)).toEqual(["Open Scroll assistant", "Dismiss"]);
  expect(top[0].buttons[1].action).toEqual({ kind: "leave", ids: ["swiping:com.whatsapp", "swiping:jp.naver.line.android"] });
  expect(top[1].buttons[0]).toEqual({ label: "Update", action: { kind: "url", url: "https://example.com/release" } });
  expect(top[2].buttons[0]).toEqual({ label: "What's new", action: { kind: "page", path: "/settings/whats-new" } });
  // On Settings > Notices each app has its own Dismiss, which hides it for that app for good (#142); Updated and its new
  // settings still belong together.
  const apart = noticeRows(list, "", false);
  expect(apart.map(row => row.ids)).toEqual([["swiping:com.whatsapp"], ["swiping:jp.naver.line.android"], ["update:3.0.5"],
    ["updated:3.0.4", "new-settings:3.0.4"]]);
});

test("a critical update comes first among updates, and new settings alone say how many", () => {
  expect(noticeRows([notice("update:3.0.6", "update", "3.0.6", { critical: true })])[0].line)
    .toBe("TitanKeys 3.0.6 is out, with an important fix.");
  const fresh = noticeRows([notice("new-settings:3.0.4", "newSettings", "", { count: 1 })])[0];
  expect(fresh.line).toBe("1 new setting.");
  expect(fresh.buttons[0].label).toBe("See them");
  // The update carries its new settings' count itself, the same list What's new shows (owner, 2026-12-02): one notice, one count.
  const updated = noticeRows([notice("updated:9.9.9", "updated", "9.9.9", { count: 4 })]);
  expect(updated.length).toBe(1);
  expect(updated[0].line).toBe("Updated to 9.9.9: what's new, 4 new settings.");
  expect(read("app/settings/whats-new.tsx")).toContain("fresh={result.data.addedSettings}");
  expect(read("app/index.tsx")).toContain("fresh={result.data.addedSettings}");
  // After an update the app opens on TitanKeys notifications, once, not on What's new (owner, 2026-12-02): the Updated card
  // opens What's new in place, Back from it comes back to the notifications, and from them to the playground.
  const home = read("app/index.tsx");
  expect(home).toContain("if (landing || landingDue) return <UpdateLanding done={() => setLanding(false)} />;");
  expect(home).not.toContain("if (whatsNew && hasReleaseNotes(version)) return <WhatsNew");
  expect(home).toContain("useEffect(() => backToFrontPage(notes ? closeNotes : done), [notes]);");
  expect(home).toContain("return <NoticesPage landing={{ whatsNew: () => setNotes(true), closeAction: { icon: close, onPress: done } }} />;");
  expect(read("app/settings/notices.tsx")).toContain('whatsNew && action.kind === "page" && action.path === "/settings/whats-new" ? whatsNew() : runNotice(action)');
  const adapters = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  expect(adapters).toContain('.put("updateLanding", whatsNew() && appPreferences().getString(UPDATE_LANDED, null) != installedVersion())');
  expect(adapters).toContain('appPreferences().edit().putString(UPDATE_LANDED, installedVersion()).apply()');
  // A dot on the playground's Settings button while notifications wait: the same lines as its notices card.
  expect(read("android/kotlin/com/titankeys/keyboard/GuideActivity.kt"))
    .toContain("if (playground) FrontNotices.markSettings(settingsAction, intent.getStringArrayListExtra(NOTICES).orEmpty().isNotEmpty())");
  expect(read("android/kotlin/com/titankeys/keyboard/FrontNotices.kt")).toContain("android.text.style.ForegroundColorSpan(Accent.colour)");
  const kotlin = read("android/kotlin/com/titankeys/keyboard/Notices.kt");
  expect(kotlin).toContain("count = NewSettings.added(context).size");
  expect(kotlin).not.toContain("Kind.NewSettings");
  expect(read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt")).toContain('.put("addedSettings", JSONArray(NewSettings.added(activity)))');
  // The bubble: in the accent colour, centred over the bar (owner, 2026-12-02).
  const strip = read("android/kotlin/com/titankeys/keyboard/Strip.kt");
  expect(strip).toContain("val left = x + (width - (textWidth * scale + 2 * pad)) / 2");
  expect(strip).toContain("codeText.color = (look.accent and 0xFFFFFF) or ((255 * fade).toInt() shl 24)\n        val baseline");
  // The words centred in the bubble, and a soft accent glow that breathes and fades with it (owner, 2026-12-02).
  expect(strip).toContain("codeText.textAlign = Paint.Align.CENTER\n        canvas.drawText(words, centre, baseline, codeText)\n        codeText.textAlign = Paint.Align.LEFT");
  expect(strip).toContain("for (ring in GLOW_RINGS downTo 1) {");
  expect(strip).toContain("layer.postInvalidateDelayed(BUBBLE_FRAME_MS)");
  // It breathes a few times, then holds still with no redraws (code review, 2026-12-03).
  expect(strip).toContain("if (moving) layer.postInvalidateDelayed(BUBBLE_FRAME_MS)");
  expect(strip).toContain("bubbleWords?.let { drawBubble(canvas, layer, it) }");
  expect(names(["A", "B", "C"])).toBe("A, B and C");
});

test("the phone settings that stop typing lead, with their own buttons and no Dismiss", () => {
  const need = { id: "enabled", line: "TitanKeys Keyboard is off.", button: "Turn on TitanKeys Keyboard", open: () => {} };
  const rows = allRows([need], [notice("update:3.0.5", "update", "3.0.5")], "");
  expect(rows[0].line).toBe("TitanKeys Keyboard is off.");
  expect(rows[0].buttons.map(button => button.label)).toEqual(["Turn on TitanKeys Keyboard"]);
  expect(TOP_ROWS).toBe(3);
  const settings = read("lib/notice-rows.tsx");
  expect(settings).toContain("rows.slice(0, TOP_ROWS)");
  // One count everywhere, from the cards the page shows: every notice on its own and the news (code review, 2026-12-03).
  expect(settings).toContain("return count > lines.length ? [...lines, `Show all (${count})`] : lines;");
  expect(settings).toContain("rowsFor(state, false).length + newsCards(connected).length;");
  expect(read("app/settings/notices.tsx")).toContain("const current = newsCards(connected);");
});

test("the top of Settings: the rows, then Notices, then Languages and the groups, each with its line (#173)", () => {
  const index = read("app/settings/index.tsx");
  // TitanTools sits at the bottom with Support, just above it (owner, 2026-12-02, round 2).
  const order = ["noticesText.rowNote(count)", 'href="/settings/languages"', "GROUPS.map", '<Section title="Start over">',
    "<TitanToolsCard", "<SupportCard"];
  for (let i = 1; i < order.length; i++) expect(index.indexOf(order[i - 1])).toBeLessThan(index.indexOf(order[i]));
  for (const page of ["touchpad", "gestures", "keys", "symbols", "snippets", "bar", "look", "data", "help"])
    expect(index).toContain(`page: "/settings/${page}"`);
  // About 11 rows: Notices, Languages and nine groups.
  expect([...index.matchAll(/, page: "\/settings\//g)].length).toBe(9);
  // Gone from the top: every switch.
  expect(index).not.toContain("<Toggle");
  // Each row's line is one line at most (owner, 2026-12-02, round 2: lines were cut off), and a line too long for it ends
  // after its last whole word with "…", never inside a word (the Ink patch's whole_words).
  expect(index).not.toContain("wrapSubtitle");
  const patch = read("tools/ink/titankeys.patch");
  expect(patch).toContain("+    fn whole_words(&self, text: &str, width: f32) -> String {");
  expect(patch).toContain("+                let line = if *wrap { text.clone() } else { self.whole_words(text, available.width).into() };");
  expect(patch).toContain("+                let line = if *wrap { text.clone() } else { self.whole_words(text, rect.width).into() };");
});

test("a row's title is the size of a switch's or a field's label, with a line under it or not (owner, 2026-12-02)", () => {
  // Ink drew Row titles at 26 units, the size of a line under them, and Toggle and Field labels at its default, 30.
  const patch = read("tools/ink/titankeys.patch");
  expect(patch).toContain("+            Node { identity: NodeIdentity(0), kind: NodeKind::RowTitle { text: title.into(), size: crate::DEFAULT_TEXT_SIZE, max_lines,");
  expect(patch).toContain("+        } else { Node::text(title.into(), None, TextAlign::Start, max_lines, false) }];");
  expect(patch).not.toMatch(/^\+.*RowTitle \{ text: title\.into\(\), size: 26\.0/m);
});

test("every setting that was on Settings is still one tap into a group, and old links still land (#173)", () => {
  const where: Record<string, string[]> = {
    "app/settings/touchpad.tsx": ["pageText.settings.swipe", "swipeTrailLabel", "tapKeysTitle", "scrollLabel", "Key calibration"],
    "app/settings/gestures.tsx": ["doubleSpaceLabel", "tripleSpaceLabel", "deleteFlickLabel"],
    "app/settings/keys.tsx": ["Press twice to lock Shift and Alt", "shiftBackspaceLabel", "altBackspaceLabel", "altSymLabel", "exactTypingTitle"],
    "app/settings/symbols.tsx": ["symbolsStayLabel", "emojiStaysLabel", "largerEmojiLabel", "shortcodesLabel"],
    "app/settings/bar.tsx": ["barLabel", "Hide the bar on an empty home search", "hiddenBarTitle", "barTextSizeTitle"],
    "app/settings/look.tsx": ["hapticsTitle", "Haptics lab", "accentTitle"],
    "app/settings/data/index.tsx": ["pageText.settings.learn", "Names from my contacts", "Saved words", "Blocked words",
      "Back up everything", "Restore", "Remove learned words", "contributeText.settingsLabel", "Typing log"],
    "app/settings/help.tsx": ['"Setup"', '"Guide"', '"Send feedback"', '"About"'],
    "app/settings/feedback.tsx": ["Report a bug", "bugText.settingsLabel", "Suggest an idea"],
  };
  for (const [file, rows] of Object.entries(where)) {
    const page = read(file);
    for (const row of rows) expect(`${file}: ${row} ${page.includes(row)}`).toBe(`${file}: ${row} true`);
  }
  // The old pages still exist, so links from notifications, the guide and the feed land.
  for (const old of ["typing", "news", "tap-keys", "fixes", "hold", "sentence-spaces", "contribute", "rawlog", "setup", "bug", "about",
    "whats-new", "haptics", "accent", "hidden-bar", "bar-text-size", "exact-apps"])
    expect(() => read(`app/settings/${old}.tsx`)).not.toThrow();
  expect(read("app/settings/news.tsx")).toContain('replace("/settings/notices")');
  expect(read("android/kotlin/com/titankeys/connected/Announcements.kt")).toContain('const val NEWS_PAGE = "/settings/notices"');
});

test("New badges: the same ids and versions as NewSettings.kt, each on a real page (#146)", () => {
  const kotlin = read("android/kotlin/com/titankeys/keyboard/NewSettings.kt");
  const added = [...kotlin.matchAll(/^\s+"(\w+)" to "([\d.]+)",$/gm)].map(([, id, version]) => [id, version]);
  expect(added.length).toBeGreaterThan(0);
  expect(Object.fromEntries(added)).toEqual(Object.fromEntries(Object.entries(NEW_SETTINGS).map(([id, item]) => [id, item.version])));
  const folders = new Set(["/settings/data", "/settings/languages"]);
  for (const [id, item] of Object.entries(NEW_SETTINGS)) {
    const file = item.page === "/settings" ? "app/settings/index.tsx" : `app/settings/${item.page.slice("/settings/".length)}${folders.has(item.page) ? "/index" : ""}.tsx`;
    expect(`${id}: ${read(file).length > 0}`).toBe(`${id}: true`);
  }
  expect(newOn(["symbolsStay", "accentColour", "emojiStays"], "/settings/symbols")).toEqual(["symbolsStay", "emojiStays"]);
  // A real tag, not the word "New." in the grey line (owner, 2026-12-02): a NEW pill after the name, from the Ink patch.
  expect(NEW).toBe("NEW");
  expect(badge({ newSettings: ["flickPick"] }, "flickPick")).toBe("NEW");
  expect(badge({ newSettings: [] }, "flickPick")).toBeUndefined();
  expect(groupBadge({ newSettings: ["waitForTyping"] }, "/settings/bar")).toBe("NEW");
  expect(groupBadge({ newSettings: ["waitForTyping"] }, "/settings/touchpad")).toBeUndefined();
  expect(groupBadge({ newSettings: ["waitForTyping"] }, "/settings/gestures")).toBeUndefined();
  // 3.0.4's own settings are on the list (#146: they were missing), each on the page it's on.
  for (const [id, file] of [["waitForTyping", "app/settings/bar.tsx"], ["homeShortcuts", "app/settings/touchpad.tsx"],
    ["flickPick", "app/settings/gestures.tsx"], ["notices", "app/settings/index.tsx"]]) {
    expect(NEW_SETTINGS[id]?.version).toBe("3.0.4");
    if (id !== "notices") expect(read(file)).toContain(`badge={badge(settings, "${id}")}`);
  }
  expect(NEW_SETTINGS.frenchRegion?.version).toBe("3.0.4");
  expect(read("lib/method-card.tsx")).toContain('badge={im.id === "fr" ? badge(settings, "frenchRegion") : undefined}');
  expect(read("app/settings/languages/language.tsx")).toContain('void settingsOpened(["frenchRegion"])');
  // No setting page puts the badge in its grey line any more.
  for (const page of ["touchpad", "gestures", "symbols", "look"]) expect(read(`app/settings/${page}.tsx`)).not.toMatch(/withNew|`\$\{NEW\}/);
  // The Ink patch draws it: on Toggle, Field and Row, after the name, in the accent colour, read by TalkBack.
  const patch = read("tools/ink/titankeys.patch");
  for (const line of ["+  badge?: string;", "+    image, title, titleMaxLines, titleIcon, titleBadge: badge,",
    "+    fn layout_badge(&mut self, badge: &str, end: f32, line_y: f32, line_height: f32) {",
    "+        let fill = self.scene.accent(Colour::WHITE);", '+    badge.map_or_else(|| label.to_owned(), |badge| format!("{label}, {badge}"))'])
    expect(patch).toContain(line);
  // What's new lists them, each opening its page.
  expect(read("lib/whats-new.tsx")).toContain("onPress={() => navigate(NEW_SETTINGS[id].open as never)}");
  // Badges go as their page is left, not as it opens, so they still show while you look.
  expect(read("lib/notice-rows.tsx")).toContain("useEffect(() => () => void settingsOpened(latest.current), []);");
});

test("Settings > Notices: Back returns to where a page was opened from, no What's new row, no Needs you (#178)", () => {
  // Ink's navigation: inside one tree a page opens over the page it came from (What's new from Notices goes back to Notices,
  // not to About), and a page already in the stack is gone back to. Links from outside still get their parents.
  const patch = read("tools/ink/titankeys.patch");
  for (const line of ["+        if (parents && action.type === \"push\" && top && !top.page && rootOf(top.path) === rootOf(next.path)) {",
    "+          return open >= 0 ? current.slice(0, open + 1) : [...current, next];",
    "+        if (parents && (action.type === \"open\" || current.at(-1)?.path !== parents.at(-1)?.path)) return [...parents, next];"])
    expect(patch).toContain(line);
  const notices = read("app/settings/notices.tsx");
  // No What's new row beside the Updated card, which already opens it (owner, 2026-12-03); About keeps it.
  expect(notices).not.toContain("<Row title={text.whatsNew}");
  expect(read("app/settings/about.tsx")).toContain(`<Row title="What's new" endIcon={chevronRight} href="/settings/whats-new" />`);
  expect(read("app/settings/whats-new.tsx")).toContain("useEffect(() => () => { if (unread) void markNotesSeen(); }, [unread]);");
  expect(JSON.stringify(noticesText)).not.toContain("Needs you");
});

test("a basic notice system: no warning rows on top of Settings, Dismiss, short lines (#174 design change)", () => {
  const index = read("app/settings/index.tsx");
  expect(index).not.toContain("TopNotices");
  expect(index).not.toContain("NoticeRowView");
  // The Notices row is accented with the count while there are notices.
  expect(index).toContain('badge={count > 0 ? String(count) : groupBadge(settings, "/settings")}');
  expect(read("lib/notice-rows.tsx")).not.toContain("export function TopNotices");
  // No list of dismissed notices and no way back (owner, 2026-12-02, round 2): Dismiss and it's gone.
  expect(JSON.stringify(noticesText)).not.toMatch(/Earlier|Bring back|Dismissed/);
  expect(read("lib/titankeys.ts")).not.toContain("bringBackNotices");
  const everyKind = [notice("swiping:a", "swipingOff", "WhatsApp"), notice("update:9.9.9", "update", "9.9.9", { critical: true }),
    notice("enter:b", "enterBlocked", "Reddit"), notice("english", "englishOnly"), notice("updated:9.9.9", "updated", "9.9.9"),
    notice("new-settings:9.9.9", "newSettings", "", { count: 12 }), notice("request:c", "request", "Become a tester")];
  for (const row of noticeRows(everyKind, "", false)) {
    // One short line each, so nothing is cut off; every one but the phone's own needs can be dismissed.
    expect(`${row.line} ${row.line.length <= 60}`).toBe(`${row.line} true`);
    expect(row.buttons.at(-1)?.label).toBe("Dismiss");
  }
  expect(JSON.stringify(noticeRows(everyKind))).not.toContain("Leave it");
});

test("Settings > Notices works like phone notifications: cards, then Notify me (#174 addition, round 2)", () => {
  const page = read("app/settings/notices.tsx");
  const order = ["rows.map(row => <NoticeCard", "current.map(entry => <NewsCard", "<NewsSettings state={connected.data} />"];
  for (let i = 1; i < order.length; i++) expect(page.indexOf(order[i - 1])).toBeLessThan(page.indexOf(order[i]));
  expect(page).not.toMatch(/Needs you|From TitanKeys|text\.needs|NoticeRowView|LeftAlone|earlier|bringBack|Earlier/);
  // Each card: an icon, a short title and a short line. A tap on the card does its first button; Dismiss is the small control.
  expect(page).toContain("const main = row.buttons.find(button => button.label !== DISMISS);");
  expect(page).toContain("onDismiss: dismiss && (() => runNotice(dismiss.action)),");
  const list = [notice("swiping:a", "swipingOff", "WhatsApp"), notice("update:9.9.9", "update", "9.9.9"),
    notice("updated:9.9.9", "updated", "9.9.9"), notice("new-settings:9.9.9", "newSettings", "", { count: 3 }),
    notice("enter:b", "enterBlocked", "Reddit"), notice("english", "englishOnly")];
  const cards = noticeRows(list, "https://example.com", false);
  expect(cards.map(card => [card.icon, card.title, card.text])).toEqual([
    ["warning", "No swiping in WhatsApp", "Set it to Sliding Mode 1 in Scroll assistant."],
    ["update", "TitanKeys 9.9.9 is out", "Get the latest fixes."],
    ["warning", "Enter can't send in Reddit", "Enter makes a new line there instead."],
    ["news", "Swiping is English only", "Your other languages get it later."],
    ["good", "Updated to 9.9.9", "See what's new, and 3 new settings."],
  ]);
  for (const card of cards) {
    expect(card.title.length).toBeLessThanOrEqual(40);
    expect(card.text.length).toBeLessThanOrEqual(50);
  }
  const need = { id: "enabled", line: "TitanKeys Keyboard is off in Android, so none of this works yet.", button: "Turn on", open: () => {} };
  expect(allRows([need], [], "")[0]).toMatchObject({ icon: "warning", title: "TitanKeys is off" });
  const card = read("lib/notice-card.tsx");
  // The card itself is the button (a pressable Stack plays the app's Press haptic like every press in Settings), and Dismiss
  // is one press area drawn last, so it wins over the card's press.
  expect(card).toContain("<Stack accessibilityLabel={label} accessibilityValue={action.label} onPress={action.onPress}>{canvas}</Stack>");
  expect(card).toMatch(/onDismiss && <Rectangle [^>]*onPress=\{onDismiss\} \/>\}\s*<\/Canvas>/);
  expect(card).not.toMatch(/haptic=\{false\}/);
  expect(card).toContain('const GLYPHS: Record<NoticeIcon, string> = { warning: "!", update: "↑", news: "i", good: "★" };');
  // News entries are cards too, dismissed ones are gone, and their switch and permission sit apart under Notify me.
  const feed = read("lib/news-feed.tsx");
  expect(feed).toContain('<NoticeCard icon="news" title={entry.title} text={entry.text} onDismiss={() => void dismissEntry(entry.id)}');
  expect(page).toContain("const current = newsCards(connected);");
  expect(feed).toContain("<Section title={text.settings}>");
  expect(newsText.settings).toBe("Notify me");
  // The page's name lives in one constant, so a rename is one line.
  expect(read("lib/new-settings.ts")).toContain("label: noticesText.title,");
  expect(read("app/settings/guide-boring.tsx")).not.toMatch(/"[^"\n]*Settings > Notices|title="Notices/);
  // The name (owner, 2026-12-02): TitanKeys notifications, and Android's own permission row is Phone notifications.
  expect(noticesText.title).toBe("TitanKeys notifications");
  expect(newsText.allow).toBe("Phone notifications");
  expect(read("release-notes.txt")).not.toMatch(/\bNotices\b/);
});

test("the Notices row on the top of Settings counts what's there (#182)", () => {
  expect(noticesText.rowNote(0)).toBe("All clear");
  expect(noticesText.rowNote(1)).toBe("1 notice");
  expect(noticesText.rowNote(2)).toBe("2 notices");
  expect(read("app/settings/index.tsx")).toContain("subtitle={noticesText.rowNote(count)}");
});

test("Settings' TitanTools card opens TitanTools, or its download page (#182)", () => {
  expect(read("app/settings/index.tsx")).not.toContain("titanToolsText.section"); // the card on its own, no header (owner)
  expect(TITANTOOLS_PAGE).toBe("https://everyones-niche.com/titankeys/?ref=titankeys-app#tools");
  expect(JSON.stringify(titanToolsText)).not.toMatch(/Titan Tools|best/);
  const card = read("lib/titantools-card.tsx");
  expect(card).toContain("if (!(await openTitanTools().catch(() => false))) await openURL(TITANTOOLS_PAGE);");
  expect(card).toContain("const button = installed ? text.open : text.get;");
  const adapters = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  expect(adapters).toContain('"openTitanTools" -> {');
  expect(adapters).toContain('.put("titanTools", activity.packageManager.getLaunchIntentForPackage(TitanToolsLink.PACKAGE) != null)');
  // Android only lets TitanKeys see TitanTools because the manifest asks for it.
  expect(read("android/src/main/AndroidManifest.xml")).toContain('<package android:name="com.everyonesniche.titantools" />');
});

test("What's new: the summary as a highlight card on top, then the sections, every note a plain bullet (#180)", () => {
  const whatsNew = read("lib/whats-new.tsx");
  expect(whatsNew).toContain("{newest?.summary ? <Highlight version={newest.version} date={newest.date} summary={newest.summary} /> : null}");
  expect(whatsNew.indexOf("<Highlight version")).toBeLessThan(whatsNew.indexOf("notes.sections.map"));
  expect(whatsNew).not.toContain("<Topic");
  // A release that names TitanTools in its summary shows its logo on the card, a tap opening or getting it (owner, 2026-12-02).
  expect(whatsNew).toContain("const logo = /\\bTitanTools\\b/.test(summary);");
  expect(whatsNew).toContain("{logo && titanToolsLogo(logoX, CARD_PAD, true)}");
  // The whole card is the press area (owner, 2026-12-02), with the TitanTools card's words for TalkBack.
  expect(whatsNew).toContain("{ onPress: () => void openOrGetTitanTools(), accessibilityValue: installed ? titanToolsText.open : titanToolsText.get }");
  expect(whatsNew).toContain("return <Stack accessibilityLabel={`${label}. ${summary}`} {...card}>");
  expect(/\bTitanTools\b/.test(parseReleaseHistory(read("release-history.txt")).find(item => item.version === "3.0.4")!.summary)).toBe(true);
  expect(whatsNew).toContain("<Note key={note.title}>{`• ${noteLine(note)}`}</Note>");
  const notes = parseReleaseNotes("# 1.0.2\n> Quicker, calmer.\n## New\n- Search: Finds things.\n- Plain");
  expect(notes.summary).toBe("Quicker, calmer.");
  expect(notes.sections[0].notes.map(noteLine)).toEqual(["Search: Finds things.", "Plain"]);
  expect(wrapWords("Restructured settings, notices for what needs you, and lots of fixes.", 30))
    .toEqual(["Restructured settings, notices", "for what needs you, and lots", "of fixes."]);
  expect(wrapWords("", 10)).toEqual([]);
});

test("the update notice: the feed's latest block, the report form's line and the app-open check (#137)", () => {
  expect(behindLine("3.0.2", "3.0.4")).toBe("You're on 3.0.2, and 3.0.4 is out. Updating first may fix it.");
  expect(behindLine("3.0.4", "")).toBe("");
  expect(read("app/settings/report.tsx")).toContain('{latest !== "" && <Note>{behindLine(versionWithDate(version), latest)}</Note>}');
  // GitHub at once; Play only once it's live there.
  expect(latestBlock("3.0.5")).toEqual({ github: { version: "3.0.5", url: releaseUrl("3.0.5") } });
  expect(latestBlock("3.0.5", { play: true, critical: true })).toEqual({
    github: { version: "3.0.5", url: "https://github.com/jasonlok000/titankeys/releases/tag/v3.0.5", critical: true },
    play: { version: "3.0.5", critical: true },
  });
  const feed = { version: 1 as const, issued: "2026-12-02T00:00:00Z", entries: [] };
  expect(problems({ ...feed, latest: latestBlock("3.0.5", { play: true }) })).toEqual([]);
  expect(problems({ ...feed, latest: { github: { version: "three" } } })).toEqual(["latest.github: version must be like 3.0.4"]);
  expect(problems({ ...feed, latest: { github: { version: "3.0.5", url: "http://x" } } })).toEqual(["latest.github: url must be an https link"]);
  // Opening the app or Settings asks for the feed, at most every 10 minutes, under the same Show news switch.
  const announcements = read("android/kotlin/com/titankeys/connected/Announcements.kt");
  expect(announcements).toContain("const val OPEN_GAP_MILLIS = 10 * 60 * 1000L");
  expect(announcements).toMatch(/fun checkOnOpen\(context: Context\): Boolean \{\s+if \(!enabled\(context\)\) return false/);
  expect(read("app/index.tsx")).toContain("useEffect(checkFeed, []);");
  expect(read("app/settings/index.tsx")).toContain("useEffect(checkFeed, []);");
});

test("no notice uses the bar any more: the update line went into the bubble (#121, #174)", () => {
  const ime = read("android/kotlin/com/titankeys/keyboard/TitanKeysIme.kt");
  expect(ime).not.toContain("showUpdateNote");
  expect(ime).not.toContain("UpdateNote.text");
  // Never in exact typing apps, where it covered AnyDesk's screen (owner, 2026-12-02 night).
  expect(ime).toContain("noticeBubble.boxOpened(info.packageName == packageName || field.exact, returning)");
  // It goes after 5 characters typed: each key that types one, and a swiped word counts as all of them.
  expect(ime).toContain("if (event.repeatCount == 0 && event.isPrintingKey) noticeBubble.typed()");
  expect(ime).toContain("composer.onSwipeTyped = { localUse(SupportStats.Count.Swipes); noticeBubble.typed(NoticeBubble.CHARACTERS) }");
  expect(ime).toContain("noticeBubble.boxClosed(returning = recycling && !finishingInput)");
  // The bubble is drawn above the bar, outside the keyboard's touchable area, so touches go to the app.
  expect(ime).toContain("outInsets.touchableRegion.set(0, top, decor.width, decor.height)");
  expect(read("android/kotlin/com/titankeys/keyboard/Strip.kt")).toContain("val above = y - height - dp(CODE_GAP_DP)\n        codeBox.set(left, above, left + textWidth * scale + 2 * pad, above + height)");
});
