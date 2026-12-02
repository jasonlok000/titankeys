import { expect, test } from "bun:test";
import { readFileSync } from "node:fs";
import { join } from "node:path";

// Feedback without GitHub: the report form sends to TitanKeys' server, sealed (#97), with email as the backup (#74). One
// address everywhere, and a crash offer that never sends by itself.
const root = join(import.meta.dir, "../..");
const read = (path: string) => readFileSync(join(root, path), "utf8");
const ADDRESS = "titankeys@everyones-niche.com";

test("one public address, in the app and every public text", () => {
  expect(read("android/kotlin/com/titankeys/keyboard/Mail.kt")).toContain(`const val ADDRESS = "${ADDRESS}"`);
  expect(read("lib/titankeys.ts")).toContain(`export const FEEDBACK_ADDRESS = "${ADDRESS}"`);
  for (const file of ["site/privacy/index.html", "docs/play/data-safety.md", "docs/play/listing.md", "docs/play/testers.md", "CONTRIBUTING.md"]) {
    const text = read(file);
    expect(`${file}: ${text.includes(ADDRESS)}`).toBe(`${file}: true`);
    expect(`${file}: ${text.includes("vignette@")}`).toBe(`${file}: false`);
  }
});

test("Send feedback and Record a bug open the form, with no GitHub row", () => {
  const feedback = read("app/settings/feedback.tsx");
  expect(feedback).not.toContain("github.com");
  expect(feedback).toContain('navigate("/settings/report")');
  expect(feedback).toContain('params: { kind: "idea" }');
  // After Stop, the form opens with the recording attached.
  expect(read("app/settings/bug.tsx")).toContain("stopBug().then(sendIt)");
  // Crash TitanKeys shows only in TitanKeys Debug, and the app refuses it in any other build.
  expect(feedback).toContain("result.data.build === \"debug\"");
  expect(read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt"))
    .toContain('check(HapticsLab.available(activity)) { "Crash TitanKeys is only in TitanKeys Debug" }');
  // The phone check follows: its rows open the form, not a mail app (tools/checks/feedback.py).
  expect(read("tools/checks/feedback.py")).not.toContain("mailto");
});

test("the form has the owner's kinds, sends only on Send, and offers email when it can't send", () => {
  const kinds = read("lib/report.ts");
  for (const label of ["Wrong word or fix", "Swiping", "Touchpad and Space taps", "Keyboard didn't show, or vanished",
    "Crash or freeze", "The guide", "Settings", "An idea", "Something else"]) expect(kinds).toContain(`label: "${label}"`);
  const ids = [...kinds.matchAll(/value: "([a-z]+)"/g)].map(match => match[1]);
  expect(read("android/kotlin/com/titankeys/connected/Reports.kt")).toContain(`val KINDS = listOf(${ids.map(id => `"${id}"`).join(", ")})`);
  const form = read("app/settings/report.tsx");
  // Every field is optional (owner, 2026-11-24): Send waits only for a mistyped email or a send already going.
  expect(form).toContain("<Button disabled={!emailOk || send.status === \"pending\"}");
  expect(form).toContain('kind: kind ?? "other"');
  expect(form).toContain('label="Email it instead"');
  const adapter = read("android/kotlin/com/vandam/ink/ConnectedAdapter.kt");
  expect(adapter).toContain("Reports.keep(activity.noBackupFilesDir, name, zip)");
});

test("each part is sealed with the contributions key before it leaves, to the Worker's report route", () => {
  const upload = read("android/kotlin/com/titankeys/connected/ReportUpload.kt");
  expect(upload).toContain("val sealed = Seal.seal(part, recipient)");
  expect(upload).toContain("recipient: ByteArray = Connected.key(Connected.CONTRIBUTION_KEY)");
  expect(upload).toContain('"${Connected.CONTRIBUTIONS_URL}/v1/report"');
  expect(upload).toContain("connection.outputStream.use { it.write(sealed) }");
  // Reports.kt, which the JVM tests run, never touches the network.
  expect(read("android/kotlin/com/titankeys/connected/Reports.kt")).not.toMatch(/Connected\.open|HttpsURLConnection/);
  // The app's part fits the Worker's.
  const worker = read("server/contributions/src/worker.js");
  const reports = read("android/kotlin/com/titankeys/connected/Reports.kt");
  expect(worker).toContain(`export const MAX_REPORT_PARTS = ${reports.match(/const val MAX_PARTS = (\d+)/)![1]};`);
});

test("the crash report holds no typed text, and is deleted once sent or dismissed", () => {
  const crash = read("android/kotlin/com/titankeys/keyboard/CrashReport.kt");
  // Only class names and stack frames: never getMessage, toString or printStackTrace, which carry the message.
  expect(crash).not.toMatch(/\.message\b|localizedMessage|printStackTrace|stackTraceToString|error\.toString\(\)/);
  const offer = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  const start = offer.indexOf("private fun showCrashOffer(");
  const body = offer.slice(start, offer.indexOf("private fun answeredCrashOffer(", start));
  expect(body).toContain("CrashReport.offered(activity)");
  // "No thanks" and Back both clear it (CrashOffer.kt calls `no` for each).
  expect(body).toMatch(/no = \{\s+answeredCrashOffer\(\)\s+CrashReport\.clear\(activity\)/);
  const card = read("android/kotlin/com/titankeys/keyboard/CrashOffer.kt");
  expect(card).toContain("dialog.setOnCancelListener { no() }");
  expect(card).toMatch(/onPress\(haptics\) \{\s+dialog\.dismiss\(\)\s+no\(\)/);
  // Sent: gone. Offered and not sent: gone at the next open.
  expect(read("android/kotlin/com/vandam/ink/ConnectedAdapter.kt")).toContain("if (crash != null) CrashReport.clear(activity)");
  expect(crash).toMatch(/if \(File\(context\.noBackupFilesDir, OFFERED\)\.isFile\) \{\s*clear\(context\)\s*return null/);
  for (const file of ["android/kotlin/com/titankeys/keyboard/CrashReport.kt", "android/kotlin/com/titankeys/keyboard/Mail.kt"])
    expect(read(file)).not.toMatch(/HttpsURLConnection|URL\(|Socket/);
});

test("the recording goes only when asked: on after Record a bug's Stop, otherwise off; the crash report always goes (review)", () => {
  const form = read("app/settings/report.tsx");
  expect(form).toContain("useState(hasRecording && fromRecording)");
  expect(form).toContain("fromRecording={params.kind === \"recording\"}");
  expect(read("app/settings/bug.tsx")).toContain('navigate({ path: "/settings/report", params: { kind: "recording" } })');
  expect(form).toContain("{hasRecording && !recording && <Note>");
  expect(form).toContain("It always goes along.");
  expect(form).toMatch(/sendReport\(\{[^}]*recording, video: hasVideo && video, crash: hasCrash \}\)/);
});

test("the crash offer shows on the screen in front, the playground included, and moving it isn't an answer (phone check)", () => {
  const offer = read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt");
  // The playground is its own activity over the app's window, so a dialog on MainActivity alone sat under it.
  expect(offer).toContain("fun shows(host: Activity) = host is MainActivity || host is com.titankeys.keyboard.GuideActivity");
  const resumed = offer.slice(offer.indexOf("override fun onActivityResumed("), offer.indexOf("override fun onActivityPaused("));
  expect(resumed.indexOf("if (crashOffer != null) showCrashOffer(target)")).toBeGreaterThan(-1);
  // Before the check for the app's own window, so every screen of the app counts.
  expect(resumed.indexOf("showCrashOffer(target)")).toBeLessThan(resumed.indexOf("if (target !== activity) return"));
  const show = offer.slice(offer.indexOf("private fun showCrashOffer("), offer.indexOf("private fun answeredCrashOffer("));
  expect(show).toContain("com.titankeys.keyboard.CrashOffer.dialog(host, CrashReport.froze(report),");
  expect(read("android/kotlin/com/titankeys/keyboard/CrashOffer.kt")).toContain("dialog.setOwnerActivity(host)");
  // dismiss() moves it without clearing the report: only a button or Back clears it.
  expect(show).toContain("crashDialog?.dismiss()");
  expect(show.match(/CrashReport\.clear\(activity\)/g)!.length).toBe(1);
});

test("the crash offer is TitanKeys' own card, big enough to read and tap (owner: \"too small. make it bigger.\")", () => {
  const card = read("android/kotlin/com/titankeys/keyboard/CrashOffer.kt");
  const size = (name: string) => Number(card.match(new RegExp(`const val ${name} = (\\d+)f?`))![1]);
  // Android's alert drew 20, 16 and 14 in TitanKeys' small dp. The body is at least a Settings row (29 dp, 45 px).
  expect(size("TITLE")).toBeGreaterThanOrEqual(32);
  expect(size("BODY")).toBeGreaterThanOrEqual(29);
  expect(size("BUTTON")).toBeGreaterThanOrEqual(29);
  // Full-width buttons, the pill at least Android's 48 dp touch size and then some.
  expect(size("SEND_HEIGHT")).toBeGreaterThanOrEqual(72);
  expect(size("NO_HEIGHT")).toBeGreaterThanOrEqual(56);
  // Most of the screen wide, whatever the font size: its hosts are wrapped in FixedScale.
  expect(card).toContain("setLayout(host.resources.displayMetrics.widthPixels - 2 * dp(Look.MARGIN), ViewGroup.LayoutParams.WRAP_CONTENT)");
  expect(size("MARGIN")).toBeLessThanOrEqual(24);
  expect(read("android/kotlin/com/titankeys/keyboard/GuideActivity.kt")).toContain("override fun attachBaseContext(base: Context) = super.attachBaseContext(FixedScale.wrap(base))");
  expect(read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt")).toContain("internal fun appBaseContext(base: Context): Context = FixedScale.wrap(base)");
  // No stock alert any more, and F's words stay as they were.
  expect(read("android/kotlin/com/vandam/ink/AppNativeAdapters.kt")).not.toContain("AlertDialog");
  expect(card).toContain('"TitanKeys crashed last time."');
  expect(card).toContain('"TitanKeys froze last time."');
  expect(card).toContain('"Sorry about that. Send us the report so we can fix it? It has the error and the versions, nothing you " +');
});

test("the screen video (#139) goes only when left on, after the form shows what it holds, and plays inside TitanKeys", () => {
  const form = read("app/settings/report.tsx");
  // Like the recording of keys: on only straight after Record a bug's Stop, and never on by itself after that.
  expect(form).toContain("useState(hasVideo && fromRecording)");
  expect(form).toContain("useEffect(() => { if (!hasVideo) setVideo(false); }, [hasVideo]);");
  expect(form).toContain('<Toggle label="The screen video" value={video} onChange={setVideo} />');
  expect(form).toContain("<Note>{bugText.screenWarning}</Note>");
  expect(form).toContain("onPress={() => void watchBug()}");
  expect(read("lib/bug-text.ts")).toContain("messages, names, notifications and what you typed, passwords included. All of it is sent.");
  const adapter = read("android/kotlin/com/vandam/ink/ConnectedAdapter.kt");
  expect(adapter).toContain('val video = if (data.optBoolean("video")) ScreenRecording.video(activity) else null');
  expect(adapter).toContain('video?.let { attachments += "screen.mp4" to it.readBytes() }');
  // TitanKeys' own player: the file is never handed to another app.
  const screen = ["ScreenRecording", "ScreenRecordActivity", "ScreenRecordingPlayerActivity"].map(name => read(`android/kotlin/com/titankeys/keyboard/${name}.kt`)).join("\n");
  expect(screen).not.toMatch(/ACTION_VIEW|ACTION_SEND|FileProvider/);
  const manifest = read("android/src/main/AndroidManifest.xml");
  expect(manifest).toMatch(/ScreenRecordingPlayerActivity"\s+android:exported="false"/);
  // Android asks every time: the capture intent, from TitanKeys' own screen, before any video starts.
  expect(screen).toContain("createScreenCaptureIntent()");
  expect(screen).toMatch(/resultCode == RESULT_OK && data != null\) \{\s+\/\/[^\n]*\n\s+BugRecording\.start\(this\)/);
});

test("a screen video always fits a report: made small on the phone, under the raised limit, the same on the server (#139)", () => {
  const reports = read("android/kotlin/com/titankeys/connected/Reports.kt");
  const partBytes = Number(reports.match(/const val PART_BYTES = (\d+) \* 1024/)![1]) * 1024;
  const parts = Number(reports.match(/const val MAX_PARTS = (\d+)/)![1]);
  const screen = read("android/kotlin/com/titankeys/keyboard/ScreenRecording.kt");
  const maxBytes = Number(screen.match(/const val MAX_BYTES = (\d+)L \* 1024 \* 1024/)![1]) * 1024 * 1024;
  const bitRate = Number(screen.match(/const val BIT_RATE = ([\d_]+)/)![1].replace(/_/g, ""));
  const maxMillis = 3 * 60_000;
  expect(read("android/kotlin/com/titankeys/keyboard/BugRecording.kt")).toContain("const val MAX_MILLIS = 3 * 60_000L");
  // The longest recording at the bit rate stays under Android's cap, and the cap leaves 1 MB or more for the rest of the ZIP.
  expect(bitRate / 8 * maxMillis / 1000).toBeLessThanOrEqual(maxBytes);
  expect(maxBytes + 1024 * 1024).toBeLessThanOrEqual(partBytes * parts);
  expect(screen).toContain("setMaxFileSize(MAX_BYTES)");
  expect(screen).toContain("setVideoEncodingBitRate(BIT_RATE)");
  // The server takes as many parts, and its X-Part header has room for them (two digits).
  expect(read("server/contributions/src/worker.js")).toContain(`export const MAX_REPORT_PARTS = ${parts};`);
  expect(parts).toBeLessThan(100);
});

test("after a report with a recording goes, Record a bug starts fresh; Share elsewhere is gone (owner, #139)", () => {
  expect(read("android/kotlin/com/vandam/ink/ConnectedAdapter.kt")).toContain("if (recording || video != null) BugRecording.delete(activity)");
  expect(read("lib/report.ts")).toContain("await Promise.all([reportState.refresh(), bugState.refresh()]);");
  for (const file of ["app/settings/bug.tsx", "lib/bug.ts", "lib/bug-text.ts", "android/kotlin/com/vandam/ink/ConnectedAdapter.kt",
    "android/kotlin/com/titankeys/keyboard/BugRecording.kt"])
    expect(`${file}: ${/Share elsewhere|bugShare|shareBug/.test(read(file))}`).toBe(`${file}: false`);
});

test("every form's Sent screen says every message is read, and that a reply can take a while (#164, owner: A)", () => {
  const form = read("app/settings/report.tsx");
  expect(form).toContain(`const SENT_NOTE = "Thanks. It's with us now, and only we can read it. We read every message, but a reply can take a while.";`);
  expect(form).toContain('<Screen title="Sent" subtitle={SENT_NOTE}>');
  // One form, one Sent screen, for bugs, ideas, recordings and the crash offer.
  expect(form.match(/title="Sent"/g)!.length).toBe(1);
});

test("the privacy policy and Data safety cover the screen video (#139)", () => {
  const policy = read("site/privacy/index.html").replace(/\s+/g, " ");
  expect(policy).toContain("A screen video, only if you made one with Record a bug and left it on in the form.");
  expect(policy).toContain("Android asks every time");
  expect(read("docs/play/data-safety.md")).toContain("| **Photos and videos** | **Videos** | **Collected, optional** |");
});

test("Play's wait after joining is said inside step 3, on the site, in the README and in the tester texts (#161)", () => {
  const wait = "Play needs up to 30 minutes to unlock it";
  const site = read("site/index.html");
  const get = site.slice(site.indexOf('<section id="get"'), site.indexOf("</section>", site.indexOf('<section id="get"')));
  const step3 = get.slice(get.indexOf("<li><span>Install it from Google Play."), get.indexOf("</ol>"));
  expect(step3).toContain('<p class="wait"><strong>"Requested URL was not found" or error 1010?</strong>');
  expect(step3).toContain(wait);
  expect(read("site/landing.css")).toContain(".get li .wait {");
  const readme = read("README.md");
  const install = readme.slice(readme.indexOf("3. Install it from Google Play"), readme.indexOf("Then open TitanKeys"));
  expect(install).toContain('"Requested URL was not found" or error 1010?');
  expect(install).toContain(wait);
  expect(read("docs/play/testers.md").split(wait).length - 1).toBe(2);
  // Said once, in the step: the old "a few minutes" is gone everywhere.
  for (const file of ["site/index.html", "README.md", "docs/play/testers.md"])
    expect(`${file}: ${read(file).includes("needs a few minutes")}`).toBe(`${file}: false`);
});
