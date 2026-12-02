import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";
import { IMPORTANCE, TOP_ROWS, allRows, behindLine, names, noticeRows } from "../../lib/notices";
import { NEW_SETTINGS, groupNote, newOn, withNew } from "../../lib/new-settings";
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
    "Swiping doesn't work in WhatsApp and LINE. Put it on Sliding Mode 1 in the phone's Scroll assistant.",
    "TitanKeys 3.0.5 is out.",
    "Updated to 3.0.4: what's new, 3 new settings.",
  ]);
  expect(top[0].buttons.map(button => button.label)).toEqual(["Open Scroll assistant", "Leave it"]);
  expect(top[0].buttons[1].action).toEqual({ kind: "leave", ids: ["swiping:com.whatsapp", "swiping:jp.naver.line.android"] });
  expect(top[1].buttons[0]).toEqual({ label: "Update", action: { kind: "url", url: "https://example.com/release" } });
  expect(top[2].buttons[0]).toEqual({ label: "What's new", action: { kind: "page", path: "/settings/whats-new" } });
  // On Settings > Notices each app has its own Leave it, which hides it for that app for good (#142); Updated and its new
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
  expect(names(["A", "B", "C"])).toBe("A, B and C");
});

test("the phone settings that stop typing lead, with their own buttons and no Leave it", () => {
  const need = { id: "enabled", line: "TitanKeys Keyboard is off.", button: "Turn on TitanKeys Keyboard", open: () => {} };
  const rows = allRows([need], [notice("update:3.0.5", "update", "3.0.5")], "");
  expect(rows[0].line).toBe("TitanKeys Keyboard is off.");
  expect(rows[0].buttons.map(button => button.label)).toEqual(["Turn on TitanKeys Keyboard"]);
  expect(TOP_ROWS).toBe(3);
  const settings = read("lib/notice-rows.tsx");
  expect(settings).toContain("rows.slice(0, TOP_ROWS)");
  expect(settings).toContain("`Show all (${rows.length})`");
});

test("the top of Settings: the rows, then Notices (N), then Languages and the groups, each with its line (#173)", () => {
  const index = read("app/settings/index.tsx");
  const order = ["<TopNotices", "noticesText.row(count)", 'href="/settings/languages"', "GROUPS.map", '<Section title="Start over">', "<SupportCard"];
  for (let i = 1; i < order.length; i++) expect(index.indexOf(order[i - 1])).toBeLessThan(index.indexOf(order[i]));
  for (const page of ["touchpad", "gestures", "keys", "symbols", "snippets", "bar", "look", "data", "help"])
    expect(index).toContain(`page: "/settings/${page}"`);
  // About 11 rows: Notices, Languages and nine groups.
  expect([...index.matchAll(/, page: "\/settings\//g)].length).toBe(9);
  // Gone from the top: every switch.
  expect(index).not.toContain("<Toggle");
});

test("every setting that was on Settings is still one tap into a group, and old links still land (#173)", () => {
  const where: Record<string, string[]> = {
    "app/settings/touchpad.tsx": ["pageText.settings.swipe", "swipeTrailLabel", "tapKeysTitle", "scrollLabel", "Key calibration"],
    "app/settings/gestures.tsx": ["doubleSpaceLabel", "tripleSpaceLabel", "deleteFlickLabel"],
    "app/settings/keys.tsx": ["Press twice to lock Shift and Alt", "shiftBackspaceLabel", "altBackspaceLabel", "altSymLabel", "exactTypingTitle"],
    "app/settings/symbols.tsx": ["symbolsStayLabel", "emojiStaysLabel", "largerEmojiLabel", "shortcodesLabel"],
    "app/settings/bar.tsx": ["barLabel", "Hide the bar on an empty home search", "hiddenBarTitle", "barTextSizeTitle"],
    "app/settings/look.tsx": ["vibrationTitle", "Haptics lab", "accentTitle"],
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
  for (const [id, item] of Object.entries(NEW_SETTINGS)) {
    const file = item.page === "/settings" ? "app/settings/index.tsx" : `app/settings/${item.page.slice("/settings/".length)}${item.page === "/settings/data" ? "/index" : ""}.tsx`;
    expect(`${id}: ${read(file).length > 0}`).toBe(`${id}: true`);
  }
  expect(newOn(["symbolsStay", "accentColour", "emojiStays"], "/settings/symbols")).toEqual(["symbolsStay", "emojiStays"]);
  expect(withNew(true, "Close it with Sym or Back.")).toBe("New. Close it with Sym or Back.");
  expect(withNew(false, "Close it.")).toBe("Close it.");
  expect(withNew(true)).toBe("New");
  expect(groupNote(2, "Keep symbols open")).toBe("2 new. Keep symbols open");
  expect(groupNote(0, "Keep symbols open")).toBe("Keep symbols open");
  // What's new lists them first, each opening its page.
  expect(read("lib/whats-new.tsx")).toContain("onPress={() => navigate(NEW_SETTINGS[id].open as never)}");
  // Badges go as their page is left, not as it opens, so they still show while you look.
  expect(read("lib/notice-rows.tsx")).toContain("useEffect(() => () => void settingsOpened(latest.current), []);");
});

test("the update notice: the feed's latest block, the report form's line and the app-open check (#137)", () => {
  expect(behindLine("3.0.2", "3.0.4")).toBe("You're on 3.0.2, and 3.0.4 is out. Updating first may fix it.");
  expect(behindLine("3.0.4", "")).toBe("");
  expect(read("app/settings/report.tsx")).toContain('{latest !== "" && <Note>{behindLine(version, latest)}</Note>}');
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
  expect(ime).toContain("noticeBubble.boxOpened(info.packageName == packageName)");
  expect(ime).toContain("noticeBubble.typed()");
  expect(ime).toContain("noticeBubble.boxClosed()");
  // The bubble is drawn above the bar, outside the keyboard's touchable area, so touches go to the app.
  expect(ime).toContain("outInsets.touchableRegion.set(0, top, decor.width, decor.height)");
  expect(read("android/kotlin/com/titankeys/keyboard/Strip.kt")).toContain("val above = y - height - dp(CODE_GAP_DP)\n        codeBox.set(left, above, left + textWidth * scale + 2 * pad, above + height)\n        menuPaint.color = look.paper or (0xFF shl 24)\n        canvas.drawRoundRect(codeBox, radius, radius, menuPaint)\n        codeText.color = look.muted");
});
