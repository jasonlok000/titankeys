# TitanKeys 3.0: to-do list

3.0 is the launch version, and everything in it is done before launch. 2.1.0 has been the full release since 2026-11-16, and
the 2.1 milestone is closed. The 2.1 list is [todo-2.1.md](todo-2.1.md), kept as history. Decisions and their reasons are in
[owner-decisions-2.1.md](owner-decisions-2.1.md), under "3.0". The orchestrating session keeps this list up to date, checked
against main and the workers' branches. Last checked: 2026-11-16, 01:20.

## 3.0.5, the Android 17 fix (2026-12-08)
- **Play published 2026-12-08 ~13:50 ET:** approved about 30 min after review began; I pressed Publish on the owner's "push it". Alpha = 3.0.5 (88) completed; News says play 3.0.5 (77a918ac). GitHub latest link, both APKs (sha256 53336e2b…) and the phone all checked at 3.0.5. Internal track still holds 3.0.3 (Owner list, 2 addresses).
- **Play account warning (owner, "later"):** merchant payment method not verified; profile and apps removed 2027-01-05 unless verified. The owner requested verification on 12-08. Remind him before then.
- **Language testers group:** 5 testers plus the owner (joined 12-03 to 12-08). The Candidate track is still empty. Overdue: u/remmin_dk (Danish, #117) was promised a test build around 12-04. Others who offered: u/PanDirink (Czech, #150), u/Patatoyde (French).
- **3.1 language update, owner's list (2026-12-08):** Christmas and New Year idle animations as an Easter egg (#216; preview shown: tree, snowfall, sleigh, New Year countdown). Idle animations easier to see (#215: a 3-minute wait is longer than his 2-minute timeout, so they never play). Number paste in the same spot as normal paste (#194). Retrain the swipe model on shared swipes (#217, 573 batches). Auto switch language (#151). Better language guide (#123). Speech to text for all languages (#48). Missing languages, Czech first (#150). Plus the backlog. The owner contacts the people who asked to test (CM or DM).
- **Owner's 3.1 calls (2026-12-08, evening):** Christmas animation built first. #215: 30 s wait, 1 in 10. Seasonal concepts shown (tree, snowfall, sleigh, snowman, gift box, fairy lights; countdown fireworks, ball drop, champagne); waiting for his pick. Speech to text: free options only, quality first, network and size fine, try an LLM pass, pilot. Auto language switching: research other keyboards, a reliable design with a toggle. Network is fine for translate, grammar and downloads (the strict rule was Atlas's). Every Google Translate language with variants, broad and deep. Testers get 3.1 once stable with basics working, no 3-day wait. Scroll assistant on/off debug log on his phone. #146 closed. Fix every reported bug. Work profile and Accessibility objections from Reddit: not logged (owner).
- **Idle and seasonal (owner, 2026-12-08, later):** Christmas = Tree and Fairy lights, both, in season with a higher chance. Rare: at most one idle game a day, or rarer. Seasonal games get priority and keep trying until seen; "seen" = screen on and the user touches or interrupts during or right after. New Year: first three concepts rejected; six more shown (midnight clock, sparkler writing, sky lanterns, party poppers, hourglass, year roll). N got the go for Phase 2 (all languages, downloads on demand for new ones). Q started: TitanTools with banking and work apps (#16).
- **Overnight 2026-12-08/09 (owner asleep from ~00:30 ET):** #214 settled as option C (paste hides while typing a word, returns when the bar is free; the touchpad never ends it). #218 logged (Vietnamese bubble and digit order; a Reddit user, username still needed), given to N. TitanTools bank pause built by Q (1.3.1, 54). Owner OK: live test at 02:00 ET with restore over adb if needed. Shizuku asking again after each restart is with Q. #104 downloads: go (M builds, N's data). #159 translate: parked, since Android has it built in. Still waiting on the owner: grammar (#208), building auto language switching (#151), the New Year concept, the #218 reporter's username.
- **3.1's main goal (owner, 2026-12-09):** bring each language up to English's level wherever it applies: swipe, autocorrect, next word and the other advanced features. Depth before breadth. N handles autocorrect and the other features per language; the engine session handles swipe for every language. #151 auto language switching: build it behind a toggle (L). #208 grammar: the next patch after 3.1. WSL rule: heavy jobs one at a time under `flock /home/dev/.build.lock`.
- **Saving tokens (owner, 2026-12-09):** TitanKeys work runs only when the owner has spare tokens; until then only cheap steps, and every decision gets logged so work resumes without new questions. Workers paused with handovers on their branches: N `claude/n2-languages-054e57` (docs/studies/3.1-all-languages.md, steps 1, 4, 5a and the #218 digit fix written, none compiled), R `claude/r2-swipe-2abc37` (docs/studies/r-swipe-languages.md; `warmmulti` still running on the 3090), L `claude/l2-autolang-9a4de4` (four commits, check passes, fails only the 95 % word target, not built), M `claude/m2-downloads-1ac458` (docs/language-packs.md; test APKs built, phone test not run), O `claude/o2-bugs-*` (batch 1), K `claude/k2-voice-f5f61e` (docs/studies/48-speech-to-text.md), P `claude/p2-idle-fd496e` (docs/notes/idle-clips-recording.md; recordings wait for an unlocked phone), Q TitanTools `claude/q-bank-work-apps-1bfba5` (live test waits for an unlocked phone; plan and saved Accessibility list in Q2-bank-live-test.md).
- **Vietnamese and words being built (owner, 2026-12-09):** Telex stays Vietnamese's method (holding for accents doesn't fit: up to 18 forms per vowel, stacked marks). A setting per language that builds words, "Show the word you're typing: in the text box / on the bar": in the text box by default for Vietnamese and Korean (Telex letters go straight in and the word is rewritten in place, N's recommendation, so English's bar, autocorrect and learning apply), on the bar by default for Chinese, Cantonese and Japanese (a Japanese user asked for in-box before), with the text box as the choice. In every mode a digit, mark or symbol writes the word first, then itself (#218); N checks Korean and Hindi too. Built in 3.1 by N.
- **Testers (owner, 2026-12-09):** the whole of 3.1 is built before testers get it; no per-language early builds.
- **Language plan order (owner, 2026-12-09):** (1) English's fixes per language plus the #218 digit fix, aware of the other languages turned on (L's detector: never "fix" a word valid in another of the user's languages); (2) typing without accents (prilis → příliš); (3) chat-style word lists (subtitles) blended into every language that has one; (4) Vietnamese in the text box; (5) apostrophes fr it ca nl af; (6) missed spaces with the compound guard; (7) Portuguese next word; (8) new languages.
- **Autocorrect in other languages (owner, 2026-12-09):** logic first: per language and kind, look at the wrong changes, find why, fix the cause with the language's own rules (German noun capitals, compounds, elisions, Czech/Polish endings). The number is only a safety net, set loose: a kind still wrongly changing more than 1 word in 1,000 stays off for that language, with the reason noted. Testers have the last word.
- **Swipe (owner, 2026-12-09): best accuracy for everyone, benchmax allowed.** Route E: a full retrain on the 3090 with FUTO's ~1M phone swipes, all ~11,100 real Titan swipes (owner ~2,700, ~27 contributors ~8,400) and made strokes for every language, the made strokes' damage learned from the real Titan swipes (short near P, leftward bias); a wide unattended sweep (size, steps, mixes), per-language decoder/dictionary tuning, a bigger model if the phone still feels instant. Criterion: average first / top 3 over people no run trained on (the owner is one of them, no veto); tune on validation people, judge once on the 4 held-out people. A language turns on after a native tester signs off; real swipes in other languages collected from testers (F). Meanwhile `warmmulti` (D) may ship if it beats today's ck-titan for unseen people.
- **3090 time for the swipe retrain (owner, 2026-12-09):** start route E automatically whenever the 3090 is idle. Wed 12-09 and Thu 12-10 (Eastern time) a job may only start outside 8:30–17:30, when the owner works on it; running jobs may carry on. Friday 12-11 is free all day, and from then the owner is out of office for a couple of weeks: all the GPU time needed. The 3090 still gets only code, public data and stroke+word pairs.
- **Every language, always (owner, 2026-12-09):** every language improvement (autocorrect kinds, accents, word lists, apostrophes, missed spaces, next word, swipe, the benchmark) applies to all languages, the new ones added later included; nothing is built for a few languages only unless the logic truly doesn't apply to the others.
- **The 3.1 scoreboard (owner, 2026-12-09):** an open-ended "intended word" benchmark per language, English included, built first in N's plan: replay real typing (contributions, on this PC) and chat-style public text with typos copying the Titan's real patterns, and score next word (top 1 / top 3 before a letter), completion (letters until the word shows), autocorrect (typos fixed vs right words broken, broken weighted heavier), swipe with the sentence so far (first / top 3), and overall intended-word rate and effort per word. Fixed held-out test sets nothing is tuned on. Every version gets a score per language; nothing ships if it lowers it. It also decides, language by language, whether a small learned model beats the word-pair tables.
- **Auto language switching #151 (owner, 2026-12-09):** ships in 3.1 behind its toggle as is (word right 96.5–99.7 % for Czech, French, Spanish and Russian each with English; sentences 99.6–100 %). Keep improving it with a broader open-ended test: every pair of the 33 Latin languages that share keys plus English, chat-style text, three languages at once, short words; part of the scoreboard.
- **Spaces around ' and " (owner, 2026-12-09, smart):** only spaces the keyboard added itself (after a swipe, a picked word or autocorrect) are ever removed; spaces typed by hand stay. ' straight after a word joins it (something 's → something's) and adds no space after; " or ' that opens a quote keeps the space before and adds none after, so the next word or swipe sits against it ('something'); a closing one removes the added space before it and allows one after. Opening or closing is worked out from the quotes already open in the sentence. Per-language quote marks and spacing (French « » with spaces inside, German „ “) come from the language's rules. Check today's behaviour first.
- **Speech to text #48 (owner, 2026-12-09): in 3.1,** K's plan (docs/studies/48-speech-to-text.md, branch claude/k2-voice-f5f61e): on the phone through sherpa-onnx, Parakeet TDT 0.6B v3 for 25 European languages, Qwen3-ASR 0.6B for Mandarin and Cantonese, Whisper large-v3 turbo for the rest, Whisper turbo also offered as most accurate where it wins (English, Czech); models download per language group; audio never leaves the phone; no LLM clean-up pass. About 10–12 days.
- **Tester group help line (owner, 2026-12-09): no.** People who can't open the Google Group are handled one by one in replies.
- **New Year idle game (owner, 2026-12-09): Confetti.** The bar's own letters pop out of the words and tumble down like confetti, and as they land they become "happy new year" (letters change as they tumble; spare ones fade, missing ones drop in from above). It holds a moment, then pops again and the letters land back in the bar's words. Fireworks burst quietly behind the letters the whole time (thin rays in the bar's style, dimmer than the letters, distinct from the Firework way home). No numbers, no countdown. In the bar's style like the Christmas games; plays 31 December to 6 January with the Christmas rules (1 in 5 until seen, seen = touched during or right after, at most one seen game a day). P builds it with the next idle work.
- **Seasonal games until seen (owner, 2026-12-09):** replaces the 1-in-5 roll for seasonal games. In season, the next idle (30 s, screen on) always plays a seasonal game not yet seen (Tree, Fairy lights, then Confetti in its dates), and keeps doing so at every idle until the user sees it (touches during or right after). If the screen goes off or the phone is put away mid-game, it doesn't count, and it plays again next idle. Once seen, that game goes back to the rare roll; still at most one seen seasonal game a day, so Fairy lights comes the day after Tree.
- **All of it in 3.1 (owner, 2026-12-09: "just do it all"):** nothing moves to a later release: every language at English's level, the scoreboard, swipe route E, speech to text, auto language, downloads, the bug fixes and the seasonal games. No cut-off date.
- **The slim app is 3.1 too (owner, 2026-12-09):** 3.1 drops the language data from the APK (~124 MB instead of 291). People updating: on 3.1's first start the languages they have on download at once, with a note on the bar while they do and retries until they arrive; English stays built in, and Chinese and Japanese keep typing from their own copies in files/engines, so what's briefly missing is other languages' word lists and next-word tables. M changes its two-step plan (docs/language-packs.md) to this; the privacy policy line about downloads goes to F before release.
- **#218 reporter:** u/yenngh on Reddit (owner, 2026-12-09), credited on the issue.
- **#220 background notification (u/John_WTFson, 2026-12-09):** cause found from the video: Android System's "TitanKeys Keyboard displaying over other apps", posted for the keyboard's 1×1 touchpad app overlay (TitanKeysIme.kt TouchpadOverlay, TYPE_APPLICATION_OVERLAY); the user's off switch doesn't stick. Fix: while the Back Accessibility service is on, host that window as an accessibility overlay. Owner 2026-12-09: start it when work resumes (3.1); not part of the production launch prep. Touchpad code: the owner hand-tests it, adb can't drive it.
- **Night of 12-09:** WSL ran out of memory with every worker building at once, so heavy jobs now take the build lock one at a time. The PC was also loaded by two HipHipHired Next.js dev servers, one using 7.8 GB. The old engine session got stuck on a permission prompt; R (local_c56f7431) took over swipe (#217 and every language). The hub opened all 573 swipe batches with the owner's key (164 before). The phone locked itself (2-minute timeout, no PIN entry allowed), so the Christmas recordings and possibly the bank test wait for the owner. Weekly usage was 87% at 02:15 ET (resets 16:00 ET); P stops after its recordings.
- **Workers started 2026-12-08:** K speech to text pilot (local_1534db37), L auto language switching (local_ae4616f0), M online features pilot (local_72d46f29), N all languages, inventory first (local_4584f364), O Scroll assistant log then bug sweep (local_5a716eb9), P idle 30 s / 1 in 10 and Christmas (local_025a0c59). Engine session: swipe retraining #217.
- **Everything folds into 3.1 (owner, 2026-12-08):** no 3.0.6; 60 open issues relabelled 3.1 (92 open in 3.1; later/postponed/help wanted and #36 left out). #138 in-app tester sign-up closed as not planned. Swipe retraining (#217) handed to the engine session the same day: data count and plan first, held-out users for judging, users' data stays on this PC.
- **#213 corrected:** physical double Space misses its full stop after a freshly typed or autocorrected word (4 of 7 in the recording); flick to pick much more generous with swiping off (owner); reporter u/Patatoyde is on an Elite (MODEL reads "Titan 2" on both; tell them apart by screen size).
- **Released 2026-12-08 ~13:20 ET (owner: "push it when ready. release directly"; emergency fix, no daily drive):** main at b02795b2, GitHub v3.0.5 (latest, not pre-release; titankeys-3.0.5.apk and titankeys.apk, sha256 53336e2b…, NightKeys key) made by hand because the Release workflow stops at its Ink pin check again. Play: bundle 88 on the closed track (alpha) and sent for review via play305a.sh; it waits for the owner's Publish. News: release-3-0-5 cards for 3.0.4 and older, signed and live; latest.play is still 3.0.4: rerun `bun tools/announcements/release.ts 3.0.5 --play`, sign and push once Play has it live.
- **Causes found on the phone:** Unihertz's Android 17 IMS drops the keyboard's insets unless "Use on-screen keyboard" (show_ime_with_hard_keyboard) is on, so 3.0.5 asks for it (setup step, Settings > Setup row, a notice that skips the daily limit and comes back hourly). Its InputDispatcher now skips NOT_TOUCHABLE windows in the "InputMethod" touchpad search, so the catch windows are touchable on 17 (one pixel), unchanged before 17.
- **Also in 3.0.5:** someone who had the guide gets only the setup steps left as a repair; the bar after updating says the update's summary ("Works on Android 17 now"); #194 paste in number boxes, #206 Play links open the Play Store, #203 fn hint.
- **Tested:** bun check 494, notices/guide/connected units, phone show-and-hide 12/12 + Back, app screens (feedback.py fixed for Record a bug's row; phone.py reads the short keyboard name), full verify all pass but connected (its tamper test looked for a gone "Test news" card; fixed b02795b2, passes), Debug 3.0.4 → 3.0.5 update, Android 16 emulator (a16 AVD: install and update work, catch windows stay untouchable; the app's screens can't run there, ARM translation aborts 3.0.4 the same). Owner by hand: scroll fix, bubble, Hold Sym, keylight, TitanTools settings, Telegram holds, Kybd Launcher.
- **Owner:** applied for Play production access 2026-12-08 (form filled with them). Post in .dev/private/post-305.txt with the "it works now" graphic (presskit/v2/11-android17.png).

## Launch prep (owner, 2026-12-03: "mark it as all verified ... then prep for launch")
- **Verified (owner, 2026-12-03):** TitanKeys 3.0.4 and TitanTools 1.2.0 as on the phone, the hands-only checks included (real keys on step 2, Back and Square, volume, side button, the backlight switch no longer stuck on Starting…).
- TitanKeys 3.0.4: rc-304 adds 65e579b1 (Swiping is English only stays on TitanKeys notifications after its one bubble). The signed normal build is back on the phone; the earlier full build (81) predates 65e579b1, so final304.sh runs again before play304i.sh. The Play internal upload waits for the owner's go; signing and publishing stay with the owner. The site's manifest removal (6a9e765a) is live only once rc-304 reaches main.
- TitanTools 1.2.0 (versionCode 49): tt-round2 through 093436c, fast-forwarded into local main (not pushed). Hold a key redesigned (Home switch, its own settings page, one step 1 list, step 2 per mockup D with F's words, Confirm, pick from a list, Trigger it with other apps, "Set it up natively instead"), helpers renamed (TT - Close app, TT - Widget button N, 1.0.1), the backlight's lost refresh and stop race fixed. GitHub release per docs/releasing.md is the owner's.
- **Launch day (owner, 2026-12-03):** publish tomorrow (2026-12-04). The pre-release drive is 1 day for this release (owner: "Lets say 1 day. I think ive driven it for a whole day"). Before the Play upload: Managed publishing on in Play Console (owner), because play-api.sh sends releases as `completed` and Play otherwise puts them live to all closed testers the moment review passes. Still to write: the 3.0.4 News entries in site/feed.json (in-app News for users still on 3.0.3, Play and GitHub), from F's one-line summary.
- **Play, 2026-12-03 night:** Managed publishing turned on (owner's yes). Upload of 3.0.4 to alpha (`.dev/phone-tools/play304a.sh`, bundle uploads as 82) refused at validate: "You must let us know whether your app uses any Foreground Service permissions" (mediaProjection, Record a bug's screen video). The API can't save it without sending it for review, and App content > Foreground service permissions lists nothing until a release holds the bundle. Tracks unchanged (alpha and internal: 3.0.3, 78).
- **Update walkthrough (owner, 2026-12-03 night):** origin/main got 6e5c2eed, only site/feed.json: a debug-only card "preview-3-0-4-play" (maxVersion 3.0.3, until 2026-12-07) in place of the old debug test card; Website deploy started by hand (the push started none). Local main must take 6e5c2eed before its own push. TitanKeys Debug 3.0.3 (77, from v3.0.3, .dev/phone-tools/dbg303.sh) installed; the card arrived as a phone notification. Battery saver blocks background apps from the network, so a phone on battery saver gets News only when TitanKeys runs in front. Next: Debug 3.0.4 over it for the "Updated" note.
- **3.0.4 rebuild (owner, 2026-12-03 night: "do what u suggest"):** version code 83 (Play 84). What's new ends with F's "Say what's next on Reddit" and "Say what's next on Facebook", opening everyones-niche.com/titankeys/go/?to=wn-reddit|wn-facebook&v=<version>; site/go/links.json maps each code (or code@version) to its target: Reddit = the 1y4e6cg launch post until the new post, Facebook = the website until the owner gives the group link. The feed reader skips an entry or latest build it can't read (tests/connected updated). Not published: the push of site/go to origin/main was refused by auto mode; owner's push. The full merge of notifications and news is first in 3.1.
- **Remark, not fixed (owner, 2026-12-03, "won't fix it now but remark it"):** in the owner's own message "Lets say 1 day" kept "Lets" and "ive driven" kept "ive". "ive" is in NoisyChannel's always-fixed contractions, so it should never stay: check which keyboard and field it was typed in (the Claude app's box may turn suggestions off), then the debug log's apostrophe reason (#105). "Lets" at a sentence's start goes through ApostropheContext (needs 2 other words; may have been fixed late or judged unsure). Goes to the gathering list for the next batch.
- **TitanTools remark (owner, 2026-12-03):** an action's toast and vibration come when it's done, not when it's asked for (Feedback.say "only things that happened"). For a widget button that's after the widget draws, the press, and WidgetButtonActivity's 600 ms wait, so the buzz feels late. Owner's decision (2026-12-03): haptics must be responsive and consistent: buzz at once when an action is asked for; if it then fails, a separate failure buzz. Not for 1.2.0; next TitanTools batch.
- **Logged for the next fix batch (owner, 2026-12-03):** [#194](https://github.com/jasonlok000/titankeys/issues/194) number fields: the bar should still offer paste next to the Num chip.
- **Launch state (2026-12-03 night):** release 83 on the owner's phone (What's new shows both "Tell me what's next" rows; Reddit opens go/?to=wn-reddit&v=3.0.4). Play: Alpha 84 (100%) and the Candidate testers (titankeys-candidates@googlegroups.com) sent for review 2026-12-03 ~22:20; foreground service declared (media projection, "projection, streaming") with a 58 s phone video on the owner's Drive (link-viewable, copy in .dev/private/fgs). Managed publishing holds it for the owner's Publish. adb fixed on port 5555 again. Tester page: "Native speakers only", "We'll let you know from the app", reports "give me more info" (owner's words). Open question: a sign-up/after-test form.
- **3.1 tester check-in (owner, 2026-12-03, build later):** after 3 days on a test build, the app sends the tester a form through TitanKeys notifications, answered in the app and sent to our server so it is quick; testers are asked to fill it in even when all went well; the answers decide which languages leave Beta. Add it to Send feedback too. No sign-up form before the test. Tester page being rewritten by F with the owner's notes (why testers: advanced features for every language the owner can't check himself; Record a bug for bugs, Suggest an idea for language features; privacy and sharing; staying on after 3.1 = earlier, buggier builds and more forms).
- **3.1 language tester sign-ups (owner, 2026-12-03: "start getting people signing up for 3.1 beta"):** start now, ahead of #138's in-app sign-up (3.1). Play has no Candidate track yet (tracks: production, beta, alpha, internal). Proposed, waiting for the owner's go: the Candidate track (#130) with its own Google group, a "Test your language" link on the website, the launch post and a News card.
- **Full launch, 2026-12-04 9:00 ET (owner: "when we release tomorrow at 9 a.m., we publish everything and treat this as a full launch"; only on the owner's word):** (1) owner presses Publish on 3.0.4 in Play Console; (2) push this commit (3.0.4 News cards, signed: Play "TitanTools, lots of fixes, and some optimizations." with Open Play, no auto-updates line; GitHub the same plus "Get it from Google Play and updates come by themselves." with How to get it; both for 3.0.3 and older, from 14:00 UTC for 30 days; latest = 3.0.4 for both; the Debug preview and old test cards removed) and publish the site; (3) `gh release edit v3.0.4 --prerelease=false --latest` on jasonlok000/titankeys; (4) owner posts on Reddit and Facebook (.dev/private/post-304.txt); (5) point go/ codes wn-reddit, gh-reddit, test-reddit, wn-facebook, gh-facebook at the new posts once the owner sends the links. TitanTools 1.2.1 is already the full release (2026-12-04 early).
- **Daily active count (owner, 2026-12-04, "a real number, without spying"; for the 3.1 batch, not now):** the News file is on GitHub Pages, which counts nothing, so it needs an app change: the keyboard notes the day a box opens with TitanKeys, and the next News check (Show news on) posts `b`, `v` and that day to the support server's /v1/checkin, which keeps only a count per day, build and version. Built and tested (server tests 21 pass), then put away as `.dev/daily-active-checkin.patch`; not deployed. Needs F's privacy policy line and a Data safety check before it ships. Moving the domain to Cloudflare to count feed requests instead was ruled out (DNS and Zoho mail risk).
- **TitanTools 1.2.1 (owner, 2026-12-04, released: full release v1.2.1, eae492e):** without Shizuku and with no text field, a key with a hold action is held back, so a hold no longer types into the home screen's search (the owner's recording, .dev/private/ttbug); a quick tap of that key is lost until Shizuku runs, with a one-time long toast "Start Shizuku first. Until then, a quick tap of this key does nothing." Owner tested holds and taps (log matches); the toast's readability not yet confirmed. Owner's idea to ignore the text box and use only TitanKeys' window was dropped (the link lags up to 2 s after a box opens).
- **Engagement (owner, 2026-12-03):** wants the launch post to draw traffic. Plan to discuss: after the post is up, a separate News card linking to it (not on the update card), a line at the end of the GitHub release notes (TitanKeys and TitanTools), a link on the website; Play's What's new can't hold links.

## 3.0.4 candidate (overnight 2026-12-02, branch `rc-304`, not pushed)
- All 3.0.4 issues built by six workers (W1 typing, W2 keys/fields, W3 bar/pickers, W4 notices/settings, W5 reports/site/French, W6 lag/Sharing/Back), merged into `rc-304`, verify PASS (Debug build + 59 suites). Version 3.0.4 (79, Play 80), notes written (drafts for F).
- Signed release APK built (NightKeys key) and hand-installed on the owner's phone (3.0.4, 79). Play bundle 80 built; **upload to internal refused: Play needs the foreground-service declaration** (screen recording, #139) in Play Console: owner's step, then rerun `.dev/phone-tools/play304i.sh`.
- Phone checks NOT done: the phone is PIN-locked, so no app UI or typing over adb. Morning list in `.dev/overnight-1202/MORNING.md`.
- Not deployed: the contributions Worker's 48-part limit (#139), the website (#161, privacy page), the feed's latest block (#137). Nothing pushed.
- TitanTools 1.2.0 (branch `overnight-1202` in X:\TitanTools, 3 commits) built, signed and installed on the phone; #3 tested: 10/10 screen cycles lit, 0 misses.
- The phone locked overnight because my screen-off test for TitanTools #3 (01:32 ET) ended with the screen off; screen-off tests go last from now on.
- 2026-12-02 morning, logged (gathering mode, not in the candidate): #176 exact typing in AnyDesk (live key test on phone and PC: no keys lost in software, the missing letters never left the keyboard; Alt + letter reaches the PC as the symbol; holding Sym whitens AnyDesk; short hold; bottom pixel and crowded menu to confirm with the owner), #177 a key press clears the swipe trail at once, #178 notice rows (layout, words, big Leave it button, Back in the menus). Second key test: the owner's three missed letters never left the keyboard, with the firmware in typing mode, no rollover and no touch; autocorrect hides misses outside exact typing. Recordings deleted after the analysis.

- 2026-12-02 day: rc-304 got the Enter fix (sends fix nothing), the plain-bullet notes (What's new shows only this update), support wording and the "You'd be" roll fix; full verify PASS, signed 3.0.4 (79) installed, Play bundle 80 ready (upload waits on the owner's foreground-service declaration).
- Round 2 (owner: "I want all of them on my phone"; fast builds for phone tests, the long verify only before uploads): four workers from rc-304, brief `.dev/overnight-1202/BRIEF2.md`. W-UI #146 #178 #148 #180 #182(3-5); W-KB #134 #181 #177 #148 #182(1-2); W-EX #176 (Alt, Sym insets, short hold); W-GE #118 (glow, haptics, swipe-on) #179. Fast build: `.dev/phone-tools/fastrel.sh`. Waiting on the owner: learned words graduating (5 uses on 3 days), #118 coexist vs off, #176 bottom pixel and crowded menu.

- Round 3 (2026-12-02 afternoon), all merged in rc-304 (7d6c6a07): W-UI3 (notifications as cards, smooth cards, TitanTools at the bottom, release dates, flick to pick only with swiping off, Wait for me in The bar), W-KB3 (mark spacing at Space, undo scope, marks decide waiting words, its-bug, #177, Sym where hidden, Try it Chinese, #187, #189 Maps, #191 Back), W-EX2 (#176 panel: Sym cycle, tabs, touchpad, exact hold setting, long-press locks, AnyDesk insets), W-WD (Save keeps meant spelling, option C), Swiss French as France, short top-level subtitles (F). Fast build of 7d6c6a07 built (md5 bd60b6be…), held for install until the owner has seen the no-TitanTools preview (wt-nott, temporary). Not run since: bun check and the full verify (due before the upload). Open: #190 magic key, parked (owner, 2026-12-03: asked the reporter for an in-app bug report, to see whether their Scroll assistant is off; likely fix: let the status go while the magic key is held outside boxes), #186 hover lag, TitanTools restructure (waiting on the owner's go), F's strings batch, the Play declaration.
- **rc-304 is the 3.0.4 candidate (owner, 2026-12-03).** Swipe lag ("ill" to "I'll" after a swipe) marked mostly solved: still a little felt, not enough to be an issue. Notes updated with today's fixes (faster apostrophe fixes, undo by count, box restarts, late capital i, any key clears the trail). Left before Play internal: the owner's look at What's new and the no-TitanTools view, the full verify (final304.sh, 81 / Play 82), phone regression tests, then play304i.sh.

- 2026-12-02 night, owner's phone checks: pass: update flow (notifications page first, What's new, dot), Shift held over auto-cap (#192), Save keeps NAASA (#136), home screen first letter (option C), Back with Scroll assistant off (#191), long-press Sym where hidden, Try it Chinese, ChatGPT "its". Fail / open:
  - "Its not doing well." not fixed in the Claude app only, and fixes come late after the Space: W-KB3, with release-safe TitanKeysFix stage logs.
  - #189 Maps: TitanKeys still re-shows ~0.6 s after Maps' own hide (trail 22:05, after a firmware status clear): W-KB3, suspect the status watch / hold path, with a TitanKeysShow caller log.
  - Exact typing (W-EX2): revert the AnyDesk throttle (bar sometimes missing; wash-out = known AnyDesk bug, accepted), swipe-down haptic, physical long-press locks must lock while held and really apply, released only by the same key, Ctrl chip wrongly filled.
  - Bubble: 5 characters, never in exact apps (merged c8f157ad).
  - Waiting on the owner: Play foreground-service declaration; TitanTools settings restructure go (#13); deploys (Worker 48 parts, website, feed latest block); F's strings batch after the code settles.
  - The phone runs the no-TitanTools preview build (wt-nott, temporary): put the normal build back with the next fast build.

- **Stopped for the owner's PC restart (2026-12-02 ~23:00).** To resume:
  - Merged into rc-304: W-EX2 816e1965 (throttle reverted, swipe-down haptic, real long-press locks, Ctrl chip). Not yet built or installed: the phone still runs the no-TitanTools preview (wt-nott). Next: fast build of rc-304 and install (also ends the preview).
  - W-KB3 (agent-acd528354bcca78be) was stopped mid-edit on: the Claude app "Its" bug with release-safe TitanKeysFix stage logs, and #189 Maps (status watch / hold re-show ~0.6 s after the app's hide, TitanKeysShow caller log). Check its worktree for uncommitted work, then resume.
  - W-TT (TitanTools, X:\TitanTools\.wt	t-round2) was stopped mid-edit on the #13 settings restructure (owner: go). Check the worktree, then resume.
  - Owner said go on the deploys: the contributions Worker (.dev/phone-tools/contrib-deploy.sh), the board server's 300-an-hour preview limit (board-deploy.sh), the website (site/ changes only: index, landing.css, privacy; push site-only to main, never the ink.toml change, which would trigger the Release workflow), and the feed's latest block (announcements: release.ts then sign.ts with the build machine's key, never printed). Not started.

## Gathering mode (owner, 2026-11-26)
- **Log now, fix later in one batch.** 3.0 is stable and new issues are mostly small fixes, so the owner gathers everything first and fixes it all at once when free, to keep it from eating their schedule. Until the owner says go: file and log issues, no fixing, no workers.
- **3.0.4 = fixes**, announced next week as planned. **3.1 = new languages and features**, for the launch.
- Gathered since 3.0.3: #133, #134, #135, #136 (favourites with capitals, bigger delete-flick zone), #137 (stronger out-of-date warning; where "latest" comes from and how strong, owner decides later). Owner 11-27: as aggressive as TitanTools' update check; details to discuss. #140 (owner 11-28): tapping the default accent in the accent row does nothing; it should type it. A fix, so 3.0.4.
- **Feedback sweep (owner, 2026-11-29):** every Reddit post comment, Reddit DM, Facebook group comment, email and in-app report so far filed as issues #141–#164, plus comments on #48 #90 #95 #106 #107 #109 #115 #117 #118 #122 #133 #134. Every issue names the person (Reddit u/, Facebook name, email first name; owner 11-29), never an email address; in-app reports cite the report id. Later: #165 (number-only fields, u/teenagelightning99, plus report 4b715841), #167 (save/favourite menu dead outside English, u/PanDirink); both promised for 3.0.4.
- **Decision round (owner, 2026-12-01: "investigate each in depth, propose options, I'll comment on the issues"):** labels `3.0.4`, `3.1`, `later`, `needs-owner` made and applied (#167 closed as a duplicate of #166). 3.0.4 set: #133 #134 #135 #136 #137 #138 #140 #141 #142 #143 #144 #145 #147 #148 #153 #155 #161 #162 #163 #164 #165 #166, plus TitanTools #8 #10. Five read-only investigators draft an Options comment per issue; I check each before posting. Then the 3.1 round. **Done 2026-12-01:** Options comments posted on all 22 TitanKeys and both TitanTools issues (checked against code first; fixed one wrong claim in #143: the Elite reports MODEL "Titan 2"). Recordings turned up two new 3.0.4 bugs, filed. Notable findings: #145 the Enter setting was pulled from Settings on 11-09 and the keyboard locked to 'app decides'; #163 2,323 commits carry the personal Gmail (the 11-16 history rewrite was never done); #134/#147 share one fix; #144 lag is ~10 text reads per key. Waiting for the owner's comments. **Bookkeeping 2026-12-01:** closed #101 (done), #102 (dup of #106), #56 (superseded by #124), #100 (owner kept Korean's mark); status comments on 12 partly-done TitanKeys issues and TitanTools #1-#4 #6 #7 #9 #11; #170 split out of #107. TitanTools #7 is shipped but needs its phone test before closing; TitanTools 476ec10 (1.1.3) still local only. Still to sort into 3.0.4 or 3.1. #163: reply from a TitanKeys address, not the personal Gmail.
- **For 3.0.4: #138, a language tester sign-up inside the app** (owner, 2026-11-26, ahead of the language test). How it works is decided later: links to the Candidate track (#130, no emails) or a form to our server.
- **TitanTools #8: its long press overrides TitanKeys' exact typing** (owner, 2026-11-26). A hold in exact typing fires the TitanTools action; holds should go to TitanKeys whenever it's active. Logged only.
- **TitanTools #9: more keys for hold actions** (owner, 2026-11-26): Space, Enter and the like, not the function keys (Shift, Alt, Sym, fn, Ctrl, programmable). Extends #1. Logged only.
- **TitanTools #10: keyboard light flickers when the room's brightness is in between** (owner, 2026-11-26). Ideas: two thresholds, a hold before switching, smoothing, a fade. Logged only.
- **Smarter with the model, 3.1 or later (owner, 2026-12-03: "all three points are useful, but not now"):** (1) the next-word model's chance always ready at Space, so typo autocorrect always gets its say (today only when the bar already worked it out; add a log count of hits first); (2) a second look for typo fixes and swipe picks using the words after (form/from, there/their), as the apostrophe fix does; (3) re-rank close swipe guesses with DistilGPT-2. Each needs a judged study like the apostrophe one (277 cases, 0 wrong) and measured speed and battery before it ships. Also later: live swipe guesses while the finger is down (engine 2.0), which would hide swipe and apostrophe lag at the lift.
- **#139: a screen recording in bug reports** (owner, 2026-11-27). Start with attaching a video from the phone's own recorder; size limit ~5.6 MB per report and a privacy preview before sending. 3.0.4 or 3.1 to be sorted. Logged only.
- **TitanTools #11: shortcut and key action settings are hard to use** (owner, 2026-11-27): adding a widget should land on its settings; more generic toggles. Logged only.
- **#196: emoji page, make it clear that keys type the emoji** (u/dildamaamla, Reddit DM 2026-12-04, with Pastiera screenshots). Owner: make it clearer that a key press types its emoji; maybe small, subtle letters on the emoji (not Pastiera's busy look), behind a setting. 3.1. Plus a tap-vs-key emoji counter riding the 3.1 daily check-in (owner: "mark 3"; they ask in a launch-post comment themselves). Logged only.
- **#197 and TitanTools #15: Android 17 compatibility** (owner, 2026-12-04). Researched 2026-12-07 (comment on #197): target 36, so only the all-apps changes apply; none break TitanKeys, watch the memory limits; the real risk is Unihertz's 17 firmware (run the firmware watch). Earlier leads: Leads: keyboard visibility after rotation, touchpad pointer events, Advanced Protection blocking non-tool AccessibilityServices (TitanTools), target-37 changes (native libs, CT/ECH). Also ask when Unihertz ships 17 for the Elite. Logged only.
- **#198: Play Protect blocks the APK** (a user, 2026-12-04): the Accessibility service (BackService) trips fraud protection on sideloads; the website note is live; 3.1: move or split out the service. **#199: AZERTY and QWERTZ Titan 2 Elite** (Unihertz Instagram, 2026-12-04): new hardware layouts; key codes, swipe positions, Sym panel, holds, guide pictures; needs dumps from a unit or a tester. Later. Logged only.
- **3.0.4 shadow fix (build 85 GitHub / 86 Play, name stays 3.0.4):** #200 Kybd Launcher's reply box (writingBox: Send action, sentence capitals or several lines is no home screen) and #201 Telegram holds (a key's reads cut after its edit lost the cursor; the cursor is now worked out from the edit, and holds swap at every point Telegram stops answering; the old code failed at 0–5 answers, as in the report). Tests, phone show-and-hide and the owner's Telegram recording pass (9 of 9 holds). **#202 swipe not loading on every new install of 3.0.4:** the English dictionary was rebuilt (8bac12af, 2026-11-25) without its manifest line, so the first start's check refused it; updated phones kept their old copy. Fixed with the manifest line and a check (tools/checks/model-manifests.test.ts); a true first install (TitanKeys Debug, fresh) loaded swiping in 6.7 s. Second report from Don Boczini (Facebook). **Shipped 2026-12-04 ~14:10 ET (owner: "let's do a quick push", quick build):** main at 776f9003 (the Release workflow stopped at its Ink check, no release made); v3.0.4's titankeys-3.0.4.apk and titankeys.apk replaced with build 85 (sha256 8cde2f41…); Play 86 on the closed track (alpha), same name and notes, waiting for the owner's Publish. **#203** guide's Copy and paste slide didn't see fn + V and **#204** the Symbols and emoji slide is unclear (both Don Boczini, Facebook, 2026-12-04). Logged only; bug report asked for.
- **#207 Malay input method** (3.1; Sofea Ilya Najmuddin, Facebook comment, 2026-12-04). None today; Indonesian is the closest and shares most everyday words. Build it like the other data-only input methods from wordfreq's Malay list (CC BY-SA 4.0). Logged only.
- **#208 Grammar checking across the whole sentence** (3.1; Nhat Pham, Facebook comment, 2026-12-04). Today only the word before Space is corrected. Same comment: autocorrect and swipe-up fill work but could be better; gestures intuitive. Logged only.
- **#209 Vietnamese problems** (3.1; Nhat Pham, Facebook comment, 2026-12-04). Many problems, details not yet sent; invited to the Beta group. Run through the language protocol (#124) once they arrive. Logged only.
- **#210 Exact typing: numbers sometimes don't send in PIN fields** (owner, 2026-12-05). Check against #165's number-only path and #176's missing keys; needs the app and time for a repro. Logged only.
- **#211 Stuck Ctrl** (owner, 2026-12-06; report 59c8093b). The keyboard's Left Ctrl went down without a key-up for about 20 minutes: Sym opened the keyboard switcher and letters went out as Ctrl shortcuts. Pressing Ctrl fixed it. Below TitanKeys; possible defence: spot a held Ctrl with no press and say so in the bar. Logged only.
- **#212 GIF search closes before a GIF can be picked** (report e1e54ab3, 2026-12-06). App not named; needs a repro. Logged only.
- **#213 Double space gives no period, then flick to pick stops** (report d593f3b5, French in Gmail, with video). Recording: one double space outside the zone; fast upward flicks mostly read as swipes, the rest refused as notStraight or tooSlow. Possible link to the calibration's bend of vertical strokes. Logged only.
- **#199 QWERTZ** comment added: report 9ba69c0b, a German user asks for Y and Z swapped on a QWERTY phone.
- **#107 Alt in accented languages** (owner, 2026-12-07; replaces the 12-01 "Alt: symbol only, no row"). Alt + key types the symbol and shows the hold row reversed: symbol first, then the accents; a touch swaps. Holds unchanged. Logged only.
- **#214 Paste on the bar goes away too easily** (owner, 2026-12-07). Today: 60 s, and any key or touchpad touch ends it for good. Options A-D on the issue. Logged only.
- **Keyboard shows up in Google Maps** (owner, 2026-11-27): not checked yet, the phone's Tailscale was off. Next time it happens: run `.dev/phone-tools/maps-kb.sh <port>` while the keyboard is showing (focus, IME state, show/hide history).

## 3.0.3 released (2026-11-25, ~12:35 UTC, owner: "Publish 3.0.3 too", ahead of the 8:45 slot)

- Play: code 78 on the testers' closed track (alpha) with the 3.0.3 notes; internal also 78.
- GitHub: [v3.0.3](https://github.com/jasonlok000/titankeys/releases/tag/v3.0.3), tag at dc9189ba, APK code 77 as `titankeys-3.0.3.apk` and `titankeys.apk`, md5 720ff0c1e727367edd7111a5e454689a; the latest/download link serves it.
- News: release-3-0-3-play and release-3-0-3-github (versions up to 3.0.2, until 2026-12-25), b42a6831.
- Closed #110 #111 #112 #114 #116 #120 #121 #125. `next-304` merged into main for 3.0.4.
- Website: the TitanTools card fits the Titan's square screen (dc9189ba); the Shizuku line is being reworded by F.

## Sharing check (2026-11-25, early)

- Contributions Worker deployed with the daily-totals route (`/v1/counts`, Counts object, v3 migration), version 73c9cc97. `counts.ts download` now answers (0 days yet). Phones hold up to 7 days, so launch-day totals still arrive.
- Swipe batches so far: 147 from 7 contributors, mostly the owner; 1–2 real users. Low numbers are opt-in plus the 12-hour Wi-Fi upload.
- The first real user report (Play 3.0.2): filed as #133 (Glass OS home typing) and #134 (scrolling types). The owner's reply sent: being investigated, asked which apps and touchpad or keys.
- **3.0.4 so far, held on local branch `next-304` (8bac12af) until the 3.0.3 release is out, then merged into main:** no filter on rude words (all languages; full verify PASS) and the short update line "Updated: tap to see what's new". Next post idea: TitanTools first, 3.0.3/3.0.4 fixes second, around Nov 30–Dec 2; needs a 3.0.4 candidate on the owner's phone by about Nov 27 (3-day rule). F rework and any visual wait for the owner's go. #135: Chinese should show the bar on the first key.
- Reach plan (owner, 2026-11-25): no new r/unihertz post for 3.0.3; a soft "week one" update post around Nov 30–Dec 2 (F drafting); Play + 3.1 big-news post at the public listing; megathread a week after. Other subreddits ruled out (Clicks sub didn't work). Facebook: official groups Titan 2 Elite 15.8K and Titan 2 12.2K members; no Unihertz Discord found.

## Launch state (2026-11-21, night)

- **Candidate:** e3bcc20d, 3.0.0 (59), md5 c867b13a00d7b0f5b69393576a22c94b, on the owner's phone since 2026-11-23 15:09 (a pick closes the accent row, the touchpad status kept on firmware V02.00.06, the Titan Tools link, & and = as typed). Copy in .dev/prerelease. Launch planned 2026-11-24.
- **Pushed with `[skip ci]`, release held** (owner: "do the github bookkeeping but hold the release"). The release starts from Actions > App release > Run workflow, with Publish ticked.
- **Paused 2026-11-24 ~23:00 (owner playing; build stopped, WSL shut down). Resume here:** (1) run `.dev/phone-tools/final301.sh` in WSL: verify + signed APK of HEAD (3.0.1, code 63), silent install, Play bundle (code 64) to Downloads	itankeys-play-upload. (2) On the phone: no ANR in `anr3.sh` after typing in a Support page box (Custom amount) and in a busy app; `scrollcheck.sh` still 1. (3) `play-api.sh upload` with the bundle renamed or the script pointed at the new file, to replace 3.0.1 (62), which is in review and still has the Support page freeze. (4) Then the GitHub release (owner's call: now or at launch) and the Reddit post. Not built yet: 5d356661 (Support page stand-in connection) and 1aef737b (slow-app guard, the ANR in the Claude app).
- **3.0.2 (owner, 2026-11-24): the board, after the purchase.** (1) Join later: "Skip the board" keeps the credit but leaves the supporter off the board (owner, 2026-11-20), and today there's no way back on; give the page a way to add a name, and a message if the rank allows, any time later. (2) Edit: someone on the board can change their name or message without another coffee (today only "Remove me", and "Write more" only when a coffee moves them up a tier). (3) Opening the Support page without buying showed the pour ("orange juice") again, likely the earlier test purchase's receipt never marked seen; it must play once, right after a purchase. (4) The join-the-board step asked to go on the board with no way to just not join from there; it needs a clear way out. Needs a server endpoint besides the page (server/support/src/worker.js only takes a name with purchases). Also noted for 3.0.2 if wanted: the Custom amounts show plain US dollars ($5, $10) whatever the country, and the tier prices show the phone's own currency without a code (CAD as "$0.69").
- **3.0.1 (2026-11-24, the launch version):** commits 740983ab, 123e533c, e89f95bb, 69dde995, local on main, not pushed (pushing ink.toml publishes a GitHub release). Scroll assistant on V02.00.06: the firmware writes the touchpad status 1 only for a keyboard reporting IME_VISIBLE, and the no-field hold reported only active (vis 1), so outside fields the status sat at 0 (measured on 3.0.0: 0 for 86 s across Reddit, lock, home, Settings). The framework builds the status from isInputViewShown() (showWindow) and onEvaluateInputViewShown() (resetStateForNewConfiguration); both now say yes while the hold is on with no field, and the keyboard's own checks use a private inputViewShown. Measured on 3.0.1: 1 for the whole 76 s, vis 3, Reddit's layout unchanged. The Support page logs Play's answer ("Support: Play answered") and asks again when no coffees came back. Final APK f28c69dd, md5 8516af79a5dd86d504df9c5cd80738e3 (3.0.1, 61), on the phone since 21:55 (also: the Support page's name box no longer freezes, an ANR where auto-capitalisation asked the page for its text on the shared main thread; the keyboard now uses the field's initial text there). Play bundle versionCode 62, md5 5e4784a536487870b83500b92df65cff, uploaded to the closed track (alpha) through the Play API on 2026-11-24 (owner's go): the board's service account keeps "Release apps to testing tracks" for good (owner, 2026-11-24), besides its four read permissions; production is not included. In review since then. Script: .dev/phone-tools/play-api.sh (tracks | upload). The browser pane's file picker doesn't open while the owner is away. The owner chose to launch with 3.0.1 (2026-11-24). Trailer's automatic YouTube captions deleted (owner).
- **Play (2026-11-23, live):** closed test "Alpha", release 3.0.0 (60) from titankeys-3.0.0-play.aab (md5 d57563dbd51f51cb42fa29e09ffe20dc, NightKeys key), approved the same evening: "Available to selected testers", released 23 Nov 18:22, 178 countries. To join: the Google Group https://groups.google.com/g/titankeys-testers ("Who can see the group" set to anyone on the web on 2026-11-23, since non-members got "Content unavailable"; conversations and members stay hidden), then https://play.google.com/apps/testing/com.titankeys (Android or web), then install from https://play.google.com/store/apps/details?id=com.titankeys. The listing's promo video (the new trailer) went for review afterwards as its own change. Store listing: the six orange marketing shots (owner-patched, 9:16 side crop, bars whole) and the og.png feature graphic; upload files in Downloads\titankeys-play-upload. Accessibility declaration video: unlisted https://youtu.be/t7Pli7PaGx4. Calls made under the owner's "full permission, approve later" (2026-11-23), waiting for approval: category Tools; contact titankeys@everyones-niche.com (owner's pick) and https://everyones-niche.com; Accessibility use "App functionality", no personal data collected; YouTube title "TitanKeys - Accessibility permission disclosure", not made for kids; the portrait-screen availability warning ignored ("only works on the portrait-only Titan 2 Elite"). Production needs 12 opted-in testers for 14 days. The r/unihertz post and launch plan are in .dev/private.
- **Coffees on Play (2026-11-24, done on the owner's "full permission"):** merchant account made from the existing individual payments profile (public profile: business name Everyone's Niche, legal address shown as the owner chose, https://everyones-niche.com, category "Internet, Network and Digital Media", support titankeys@everyones-niche.com, card statement "TitanKeys"). All seven products are active in 174-178 countries with the exact IDs from docs/play/products.md: one-time support_tip_sip $0.50, support_tip_small $1.00, support_tip_full $2.50, support_tip_unit $1.00 with multi-quantity on (purchase option "buy"); monthly support_monthly_sip $0.50, support_monthly_small $1.00, support_monthly_full $2.50 (base plan "monthly", auto-renewing, 7-day grace, no offers; benefits "Your place on the board rises each month" and "Cancel any time in Google Play"). Play charm-rounds the US prices to $0.49, $0.99 and $2.49; the app and the Worker count fixed tier values, so set the Worker's TIP_SIP_CENTS and MONTHLY_SIP_CENTS to 50. License testers: the list "Owner" with the Play account and the phone's Play account (2 users). **Board live (2026-11-24):** the Worker titankeys-support.everyones-niche.workers.dev answers `X-TitanKeys-Posting: ready`. Google Cloud project titankeys-support (Play Android Developer API on), service account titankeys-support-board@titankeys-support.iam.gserviceaccount.com with one key (fd27d186; the file is in WSL ~/secrets, mode 600, two earlier keys the browser pane couldn't download were deleted), invited in Play Console with account-level view app information, view financial data and manage orders. Worker secrets: PLAY_SERVICE_ACCOUNT, ADMIN_TOKEN and RATE_SALT (random, in WSL ~/secrets/titankeys-support.env), TIP_SIP_CENTS and MONTHLY_SIP_CENTS = 50. Scripts: .dev/phone-tools/support-secrets.sh, support-key.sh. The browser pane can't download files at all; downloads go through the owner's Chrome (saves to F:\Downloads). **15% service fee (2026-11-24):** enrolled; account group "Everyone's Niche" with only this developer account (no other accounts owned, none with similar branding, per the owner). **Still the owner's:** a payout bank account (Payments profile > How you get paid), only once real money comes in (owner); copy the key file and the env file into the password manager. The monthly products carry the review risk in products.md (recurring value, a cancel link on the page).
- **Trailer music (2026-11-23, done):** the old YouTube trailer (Sqxws8baNAQ) was blocked by a music claim and is now private. The owner picked Open Circuit and asked to extend the video, not cut the music: the last frame is held to the track's end, 75 s (a4f660b0). It's on the site (site/assets/trailer.mp4, live), in .dev/private/trailer-github.mp4 (old one kept as trailer-github-old-music.mp4), on YouTube as a public video https://www.youtube.com/watch?v=3lLzW0JsKiw ("No claims were found"), in the README's links, and as the Play listing's promo video. Calls for the owner's later approval: the YouTube description text; the old trailer set to private, not deleted; the AI-asset label on the listing left as it was set ("label assets as AI").
- **Website on its own domain (2026-11-21):** everyones-niche.com is the Everyone's Niche landing page (repo jasonlok000.github.io); TitanKeys is at everyones-niche.com/titankeys/, privacy at /titankeys/privacy/ (GitHub Pages, HTTPS enforced, domain verified on GitHub; GoDaddy DNS: four A records, www CNAME, the challenge TXT; Zoho mail untouched). jasonlok000.github.io/titankeys/* redirects there, so 3.0's built-in feed and privacy links keep working. Play's privacy URL is the new one; 3.1 moves `Connected.SITE` and `PRIVACY_URL` in the app.
- **Into 3.0 (2026-11-22, "fix it with the 3.1 fixes but keep it 3.0"):** the guide's Space-gesture boxes stay lit and the thumb slides while held; the switcher in the owner's 2/3/4 layout (#101); the app's links on everyones-niche.com/titankeys. A new candidate, so the 3-day daily drive starts again.
- **Titan 2 (not Elite) support: parked until the T2E niche is nailed down (owner, 2026-11-26).** A Titan 2 owner says the touchpad works but the key mapping is all wrong. Plan when it's time: calibrate from a few minutes of normal typing (the touch position at each physical key press gives a labelled point), map Titan 2 touches into the Elite's key space, ship as "Titan 2 (experimental)"; later add opted-in Titan 2 Sharing swipes to one shared engine model, kept only if it beats mapping alone and doesn't hurt the Elite. Note: the Elite also reports Build.MODEL "Titan 2", so detect by screen size or Build.DEVICE.
- **Known for later:** #107 (3.1: accents, a hold types the accent, the row stays for a screen touch, the key's symbol joins it), #106 (3.1: why Back sometimes still goes back in the app as the keyboard hides), #105 (3.1: "im" sometimes not fixed to "I'm", owner 2026-11-22), #104 (debloat: languages and big models on demand), #103 (3.1: the bar's words flash something else before the real suggestions, owner 2026-11-22), #102 (Back in YouTube search and ChatGPT, shipped as is), #100 (Korean ready, drop its experimental mark). Keyboard light (cosmetic, deferred, owner 2026-11-22): the light isn't reliable and with NightKeys on it doesn't seem to turn off properly. Check NightKeys and TitanKeys both: since firmware V02.00.06 the firmware lights the keys from debug.sf.agui_input_status, which TitanKeys now holds at 1 outside fields when Scroll assistant is off. Exact typing in AnyDesk sometimes drops keys (owner 2026-11-22; not yet shown to be the keyboard: pull logcat with the time when it happens). Alt + key versus hold for a symbol is sometimes inconsistent (owner 2026-11-22; needs a repro and its time). A swiped first word sometimes isn't capitalised (owner 2026-11-22; needs the app, the field and the time to pull logcat). Titan Tools link: moved into 3.0 (owner 2026-11-22, "since we building anyways"): TitanToolsLink.kt, a signature permission both apps declare, "typing" on keys and swipes in a field, "not typing" when the keyboard hides. Firmware watch: on each firmware update, pull services.jar, framework.jar, libinputflinger.so and libinputreader.so and diff the touchpad/IME paths against .dev/analysis/firmware-touchpad-status.md before releasing.

- **Open (owner, 2026-11-24, after 522d2bda): the board's Name box still offers "jason lok".** A small dropdown under the box, not the keyboard's bar. Turning off Android autofill on the page's WebView (`importantForAutofill = NO_EXCLUDE_DESCENDANTS`) and `autocomplete="off"` didn't stop it, so it's likely the WebView's own saved form history for a field named `name`. Next try: rename the field's id away from `name` (and `msg`), `autocomplete="new-password"`-style off values that Chromium honours, and `clearFormData()` once on the WebView. Owner: fix it only if we rebuild anyway; otherwise after launch.

- **3.0.3 candidate, code 76 on Internal (2026-11-25).** Full verify PASS (1373 s). Adds since 74: the Titan Tools link sends kind field / typing / home (home = the launcher's empty search), and Hide the bar on an empty home search is on by default. Not on alpha, GitHub or News.
- **Release step from 3.0.3 on (owner, 2026-11-25: "keep it github … download link directly downloads from git"):** every GitHub release also attaches the APK as plain `titankeys.apk`; the website's APK button and the Chinese Coolapk post link https://github.com/jasonlok000/titankeys/releases/latest/download/titankeys.apk (one tap, always the newest). China stays GitHub-only (no Coolapk listing: Chinese real-name and 软著 rules; no mirror).
- **3.0.3 candidate, code 74 on Internal (2026-11-24 ~20:00).** Full verify PASS (1127 s; back-rule, menu-controls, word-menu included). Adds since 72: Back taken only while the keyboard's window is on screen, echo rule narrowed to 50 ms after a release, TitanKeysBack log (#125); the panel's mark stays after a pick, sideways screen swipe changes the group; Larger emoji on by default; Swipe trail under Look and feel. Not on alpha, GitHub or News.
- **3.0.3 candidate, code 72 on Internal (2026-11-24 ~18:10).** Full verify PASS (1285 s, key-check included). Adds since code 70: the fn/Sym check reads each key's Programmable-key function (fn: Ctrl key 1 or None 0; Sym: Sym key 2; Tab 5, Shift 7, Alt 8), Use fn as Ctrl removed (fn always Ctrl), full paths everywhere, warning at most once a day; 13 accent presets with swatches plus Custom (hue bar); separate keep-open switches for symbols and emoji; "Sym works as Sym". Internal testers: the Owner list (everyonesniche00, jasonlok000). The owner's fn set to Programmable key > Ctrl key (was None). Not on alpha, not on GitHub, no News.
- **3.0.3 on Play's Internal testing track only (2026-11-24 16:3x, owner: "internal for me, candidates for testers"; "not deploying 3.0.3 yet").** Full verify PASS (1247 s). Includes #110 #111 #112 #114 #116 #120 #121, F's wording, Danish Tested. APK 3.0.3 (67) md5 0b60cfcf0f5885fb137e56fff85ef9fa; Play bundle code 68 (md5 9f88562b0adf88f3b6c39e57baab217e) committed to `internal` via play303i.sh (play-api.sh now takes NOTES). Not on alpha, not pushed to GitHub, no News entries. Owner adds himself as an internal tester and daily-drives at least a day. Next: phone checks of the new parts after Play installs it (the update line should show, 66 → 68).
- **Launch feedback filed (2026-11-24, owner: "write these all up as issues and we decide if we put it in 3.0.3"):** #110 Sym panel stays open (promised), #111 accent colour (low), #112 swipe trail off (promised), #113 emoji page cramped (waiting on tester), #114 install help for Play's "URL not found" (site and README, no build), #115 Titan 2 and Clicks Communicator, #116 fn hint, #117 Danish with a tester, #118 three predictions by flick (unclear), #119 backlight tool (separate). Voice demand on #48, Italian tester on #109.
- **Sorted (owner, 2026-11-24):** labels `3.0.3` and `3.1` on GitHub. **3.0.3:** #110, #111 (accent colour; must keep contrast, never black on black), #112, #114, #116 (the fn/Sym warning "doesn't really warn" and only says "Programmable key": detect when possible, warn anyway when not, plain path). **3.1:** #48 voice (postponed label dropped), #109, #117 Danish, #118 (meant: flick replaces swipe to pick one of three predictions, like stock Kika). **Closed:** #113 (fine on the keys). **#115:** help wanted, owner won't do it. **#119:** goes to Titan Tools. Owner daily-drives 3.0.3 before release, then a new Reddit post.
- **Titan Tools repo (owner, 2026-11-24):** wants a GitHub repo for X:\TitanTools (local git, no remote yet, Ink-built) with releases working, not launched yet (still buggy). Next for it: key remapping like Key Mapper but without Shizuku, because Key Mapper is buggy with TitanKeys and the stock remap doesn't trigger with the owner's launcher.
- **Swipe typing for Italian, Russian and Ukrainian: #109 (2026-11-24, owner: "wait. just write the issue").** Plan in .dev/swipe-baseline/plan-it-ru-uk.md: own dictionaries by key form, Italian first, each behind a beta switch until a native speaker signs off. Not started.
- **3.0.3 built, not released (2026-11-24 09:21, owner: "full build but don't deploy yet").** Commit 43ee36ed, local only (not pushed: a push to main runs the Release workflow). Full verify PASS (1323 s). APK 3.0.3 (67) md5 104c34c733d73844b392c6d5941f81f1, NightKeys signer; Play bundle at Downloads	itankeys-play-upload	itankeys-3.0.3-play.aab, md5 d4a3ec2af6fbdb27a6a37407245e3d01. Not installed on the phone (a hand-installed build stops Play billing there). Covers the five Later items below plus the silent join failure and Custom sideways (checked in a browser preview only). The caps fix turns auto-capitals off in the two board boxes; why every letter came out capital is still unknown (the field asks for sentence caps, 0x40a1). Release: play-api.sh upload with VER=3.0.3 and new notes, push, gh release. Start the GitHub release notes with the same Play-first note as v3.0.2 (owner, 2026-11-24: Play is the primary download, the GitHub APK the backup).
- **Later (owner, 2026-11-24, "not urgent. can be postponed"):** the board's Name and Message boxes type in ALL CAPS. The page has no uppercase style on them (android/assets/support/index.html, #bn and #bm), so it's likely what the field tells the keyboard: 3.0.2 gave them made-up autocomplete tokens (tk-board-label, tk-board-note) to stop autofill. Check the field's input type on the phone and TitanKeys' caps handling. Owner: every letter comes out capital until you press Shift, which points at the field asking the keyboard for all caps (TYPE_TEXT_FLAG_CAP_CHARACTERS). Text typed over adb comes out as typed. Not fixed.
- **Later (owner, 2026-11-24, "we shd change it later"):** on the board, someone already on it still sees "Put me on the board"; it opens the edit form. Give it a label that says edit.
- **Later (owner, 2026-11-24, "join the board > next to the good people should be everyone"):** the link beside THE GOOD PEOPLE on the Support page says "Join the board ›" (joinLink) even for someone already on it; it should say "Everyone ›" and open the full board. Check whether it should say Everyone for everyone, or only once you're on it.
- **Later (owner, 2026-11-24, "minor bug… let's not deal with it now log it first"):** the pay button's "You'd be #N" line flickers in size. Likely the rank line appearing and disappearing while the rank preview loads (rankMemo debounce, payDraws), so the button changes height. Not fixed.
- **3.0.2 released (2026-11-24 ~07:33, owner: "Ok do it now").** Play closed test: code 66, sent for review. GitHub v3.0.2: titankeys-3.0.2.apk (versionCode 65, md5 367ef8f9d904bfbdd9d3c8ade7d6cedc, same signer as 3.0.1), latest. The Release workflow failed again (Ink not on npm); the release is by hand. Board server deployed at 07:31 (backup support-production.backup-20261124-0731, migration 0002 applied, nightly cron). On the phone: the rank preview works ("Top 3", #1); a refunded purchase is refused when joining (right) but the page goes back to the board without saying why (later: say it). Join, edit and remove with a live purchase not tested yet. At 07:39 Play refused to sell to the phone's 3.0.2 (code 65, installed by hand): "This version of the application is not configured for billing". Play only has code 64 live and 66 in review. Test once 66 is approved and installed from Play. The page also still shows the refunded big sip monthly as "Cancelled" and offers to join the board with it: Play still lists it, and the server refuses it.
- **3.0.2 ready, not released (2026-11-24 ~02:50).** Commit 9226299c, local on main (4 ahead of GitHub). Full run PASS (1141 s); APK 3.0.2 (65) on the phone; Play bundle code 66 at Downloads	itankeys-play-upload	itankeys-3.0.2-play.aab (md5 0198972d6086f6425f7910857a161ea1). Checked on the phone: the board's name box is empty with no suggestion; a supporter sees "Join the board ›" on an empty board and reaches the form; an unknown rank shows no badge; Not now goes back to the board. Release it with `play-api.sh upload` (after pointing it at the 3.0.2 bundle and notes), a push, and a hand-made GitHub release like v3.0.1.
- **Overnight 2026-11-24, real money (3.0.1, Play code 64, installed from Play's closed test).** Play approved 64 and it went live on the closed test around 01:20. With jasonlok000 off the license testers: one-time sip CAD 0.79 (0.70 + tax), Custom 1 unit CAD 1.70 ("A dollar toward a coffee", quantity 1), monthly sip CAD 0.79/month, then Switch to a big sip: Play replaced it (CAD 0.00 today, CAD 1.50/month from Dec 8), no second subscription. Manage opened Play's page for "A big sip every month". Each thank-you played once with the right words. Estimated revenue on the sip: CAD 0.60 (the 15% fee). All refunded in Order management (CAD 3.28) with the entitlement removed, and the big sip cancelled. Play's "Turn on backup payment methods?" was declined each time (Back). jasonlok000 stays off the license testers (owner can put it back).
- **Found overnight, for 3.0.2:** (1) the board's Name box autofilled the phone owner's real name, not just offered it: it must never pre-fill. (2) Joining the board after a real purchase failed, and the rank showed "Beyond 100": the live server is the old one (no `/v1/rank`, 404). (3) The page still lists the old one-time prices (CA$0.69, 1.39, 3.59) from Play's cache while Play charges the new ones; monthly prices refreshed. (4) Custom: typing shows the typed number ("15") while the button shows the nearest whole coffees (CA$15.29) until you leave the box. (5) Back from Custom, the coffee list's button keeps the Custom price with no coffee highlighted. (6) With the phone sideways-wide (1200 x 1076), Custom's slider and quick buttons are off-screen. (7) A rank the page couldn't get shows as "Beyond 100"; it should say nothing.
- **Overnight 2026-11-24 (owner asleep, phone handed over): the live board server is out of date.** The Worker deployed from `~/build/codex-safe/support-production` (WSL) is the 2026-11-18 copy: old cents (half a coffee counts 200, not 250), no `0002_ranks_reports` tables, no rank lookup or message limits by rank, no invisible-character cleanup, no renewal counting, no nightly cron. The app expects the repo's `server/support`. `.dev/phone-tools/board-deploy.sh` runs the server tests, backs the folder up, copies the repo's src and migrations, applies the migration (it only adds two tables) and deploys. Auto mode refused to run it as a production change, so it waits for the owner: run it (`wsl -d atlas-build -u dev -- bash /mnt/x/Atlas/.dev/phone-tools/board-deploy.sh`) or allow it. Until then the board test, and counting test purchases for it, can't be done.
- **Overnight checks done on the phone (build 64's code, sideloaded as 63, test card):** one-time sip bought, the pour played once, "You bought me a sip", Not now went back to the coffees, reopening didn't replay the pour, the expired 5-minute test monthly's card was gone. The Play sheet charged the new $0.70 while the page still listed the old one-time prices (CA$0.69): the phone's Play cache, not ours.

## The 3.0 candidate (2026-11-20)

- Done and on the phone for the owner's 1–2 days: switcher over Q to O, the key audit's five fixes, the Hindi full stop,
  the support page's text, top band, fades, drawing mode and flat pay button, anonymous supporters off the board.
- Waiting: the frame-by-frame pass over every support screen on the shipping build (needs the phone); a focused scripted
  pass over what changed since the night run; the overnight Back log (on the phone in /data/local/tmp/tk-night) read in the
  morning; the unsigned release rebuilt from the final commit. Then the owner signs, pre-releases and daily-drives it.
- Tell F: the support text changes above (docs/support-text.md).

### The night log read (2026-11-20, 16:49–23:18; deleted after reading)

- **Back:** all 100 physical presses reached the system, each with Key Mapper's replay. Reddit takes the first press for its
  own back step and leaves on the second: Reddit's, not TitanKeys' or Key Mapper's. With the keyboard shown, one press hides
  it and the app's back follows about 0.3 s later (by design). One Maps case: the app hid the keyboard itself, Back went to
  Maps, which restarted its field, and the bar showed again. Left as it is for 3.0, noted here.
- **Home:** all 91 arrived. No input device has a Home key: Key Mapper makes it. Tonight's log (tk-night2) records the
  non-letter keys of event5 and event7, so a missed Home shows.
- **Double letter:** not caught (the C test on the home screen delivered each C once). Debug's key audit now says when a key
  goes to an app with no field, when a field starts soon after, and when the keyboard types that same key again.
- **Mistaps:** haptics weren't logged. Debug now logs each played haptic's id (TitanKeysHaptic), never text.
- **Crash:** the support page crashed opening once (11:21, DecorView null under the insets controller): fixed (1eef3538).
- **Support page blank:** reproduced 6 opens in 15. The page's first request reached the main thread before onPageStarted
  and was dropped, so no screen ever showed. Early messages now wait for the page, and no screen waits for an answer for
  good (40595ac2, ef0753c7). The "tile memory limits exceeded" lines at each open are a side effect, not the cause.
- **Candidate:** ef0753c7 on the phone 00:01. Overnight (01:05–01:20, owner asleep, Stay awake on): support page blank 0 of
  15 opens (was 6 of 15); swipe recognition, swipe preview, keyboard show and hide, app screens PASS; the touch simulator
  stopped at its start (it needs the release TitanKeys as the keyboard, a secure setting left alone), not run. Fix earlier
  words at Small, in the practice field: its going → It's going, get dome food → get some food, their going stays.
  Not done: the frame-by-frame pass over every support screen.

### The second 3.0.0 candidate (2026-11-21, evening)

- Built from 4be9d058, every verify suite passing, signed with the NightKeys key: `com.titankeys` 3.0.0 (59), sha256
  e94cf5ab…a5fa, md5 11fcd3ca70e62cbf384c989653ac95f5. Copy in .dev/prerelease. Installed 17:24 over the first candidate; the
  release is the owner's keyboard. The 3-day clock starts again with it.
- New since the first: the guide's cursor slides (the demo slides, every tap box lit while held, "slide" as the hold registers,
  Next not clipped); Alt, Shift and Ctrl over Chinese's row; the support page's pot line; Keep swiping after a short lift removed;
  Back at the top of Settings goes to the playground (Ink patch hook appBackAtRoot).
- The dev setup came off the phone (owner's go): TitanKeys Debug, the test launcher and the reference app uninstalled, the night
  log and its loggers stopped and deleted, the test files and recordings removed. The scripts and how to bring Debug back are in
  .dev/phone-tools; Debug APKs stay in WSL's ~/tk-out.
- WSL's cap is 6 GB now (.wslconfig): at 8 GB builds ran Windows out of commit space. A PC that has run long can hold ~30 GB of
  commit outside any program; a restart clears it.

### The 3.0.0 pre-release (2026-11-21)

- Built from cbd694cc (tests caught up in 0672f945, same keyboard code); every suite of verify.sh passes. Signed with the
  NightKeys key (owner's go), `com.titankeys` 3.0.0 (59), 277.6 MB, sha256 aeb6e19d…bda7, md5 1ca5db51ec5427ecf8ea2498060c4684.
  Copy in X:\Atlas\.dev\prerelease. Installed 15:23 as a new app (no release TitanKeys was on the phone); the owner turns it on
  (keyboard and Accessibility) and daily-drives it 3 days. Not published.
- Today's fixes in it: Back hides only with the keyboard up and always reaches the app otherwise; Key Mapper's replay of a
  handled Back is kept; a Chinese code clears with Back as with Sym; Chinese never shows the three-word bar; Smart Launcher's
  Back hides the keyboard; the support page's blank opens and its crash; the boring guide's Fix earlier words.
- Firmware baseline before the Unihertz update: X:\Atlas\.devirmwareefore-2026-11-21 (V02.00.04, Android 16). After the
  update: the same snapshot, a diff, and the phone suites again.
- Play: account, signing key, declaration video and the 14-day test are the owner's; an internal-testing track for the owner
  alone can start once the account exists (the only way the support page's purchases run).

## Where the issues stand

- **Ready to build:** #65, #66, #67, #68, #69, #70 with #71, #72, #73, #74, #75, #77, #79, #81, #82, #84, #85, #86, #87, #89,
  #90, #91, #93. Each issue's questions comment and the owner's reply say what to build. The decisions log has the readings
  that needed interpreting.
- **#56, languages:** every default, with three changes from the owner.
  - 3.0 ships generic: as many languages as possible, working first, without waiting for native speakers.
  - Chinese has variants, as English has spellings. It's one engine, and you pick a variant (Simplified for mainland China,
    Traditional in Hong Kong or Taiwan style...), each with its own tailoring and dictionary.
  - The variant is one setting for every Chinese input method.
- **Studies first:** #83 (joined swipes), #73's were/we're, #56's sources and Rime.
- **Waiting for the languages work:** #76 (the label), #80 (American first).
- **Monitoring:** #92, #94, #95.
- **Closed 2026-11-16:**
  - Shipped in 2.1.0: #26, #52, #54, #59, #60.
  - Done: #55, #57.
  - Left as it is: #78.
- **Moved to 3.0:** #34, #36. Parked with no milestone: #33, #48, #51.

## Tonight's run (M1, started 01:25 on the owner's go)

- **Workers,** all Opus 5.5 at medium effort, each in its own worktree branched from main at 817b878:
  - tk-typing: #91, #77, #73, #85.
  - tk-gestures: #89, #93, #84.
  - tk-screens: #71 with #70, #86, #87's row, #75.
  - tk-data: #65, #74.
  - tk-guide: #68, #69, #67, #66 with "steer" out, #72, #87's step, #79.
  - tk-tools: #82.
  - tk-languages: the #56 study.
  - tk-joins: the #83 study.
  - F writes `docs/words-m1.md`.
- **Phone:** reached at 100.98.104.89:5555 again (the owner sent Wireless debugging's port at 01:20, after a restart). At 01:25 it was at 2% and not charging.
- **07:30:** a background timer resets the battery stats, with release TitanKeys as the keyboard, then logs to the scratchpad.
- **Analytics** is #96, with questions for the owner.
- **Merged into main at 2d54b0d, 02:40:**
  - screens: #70, #71, #75, #86, #87's row;
  - data: #65, #74, #97;
  - tools: #82;
  - the #83 study.

  `bun run check` passes (222 tests) and the Debug build passes. #97's report route is deployed to the contributions Worker,
  and the routes answer correctly. Phone checks run through tk-screens, now the phone tester, on
  `~/build/m1-apks/main-2d54b0d-debug.apk`.
- **M1 gate report (03:35):**
  - **Merged into main:** every M1 code branch.
    - typing: #91, #77, #73, #85;
    - gestures: #89, #93, #84;
    - screens: #70, #71, #75, #86, #87's row;
    - data: #65, #74, #97;
    - guide: #66, #67, #68, #69, #72, #79, #87's step, and the owner's 01:52 notes;
    - tools: #82.

    Each branch's verify build passed. The full suite on merged main is running.
  - **Studies merged:**
    - #83, joins;
    - #73, were/we're: yes at a 2.0 nats margin, 0 wrong changes and 13 of 15 fixed, on a small sample;
    - #56, languages: 43 languages from data alone, about 160 MB with Chinese, all inside the app; Yale is rime-jyutping's,
      LGPL, so it ships; Rime and OpenCC built for arm64; the variants convert correctly.
  - **Deployed:** #97's report route on the contributions Worker.
  - **Not done:**
    - every phone check: the phone is locked;
    - #81's code rename, now done first thing in M2;
    - the Play bundle, because the private Ink in WSL lacks the TitanKeys patch, and fixing it would wipe its own
      bundle patch. Fixed 2026-11-21: play-bundle.sh gets its own Ink with both patches (ink.sh), and a `--local`
      3.0.0 bundle (code 60) builds and passes the 16 KB checks (docs/play/build-tasks.md). The upload key is the owner's.
  - **Waiting for the owner's hands:** #89, #93 and #84 by touch; #66's distance; #68's hunts; #72's Sym check; the panel
    page lines while paging.
- **main at 58ce707 (03:50) has all of M1 and #83's rule.** It passes `bun run check` (222), all 41 test suites, the join
  checks and the Debug build. The phone checklist for the evening, or whenever the phone is free, is in the Orchestrator's
  scratchpad, `m1-phone-checks.md`.
- **M2 merged into main at b6d042d (04:35):**
  - F's words pass: every M1 draft replaced, and the overflowing guide lines shortened.
  - #90:
    - a flat thumb with steps 1, 2, HOLD replaces the ghost finger;
    - misses say "That's X, not Y";
    - one action per key step;
    - a far swipe is shown against its word's path at 1.2 keys;
    - slides and misses go in the raw log.
  - were/we're: "were" becomes "we're" above 2.0 nats (3.0 with Only fix when sure). It makes no wrong change on any test
    set, including Tatoeba's counts, and Backspace puts it back.
  - The conflict between F's blocked-line wording and #90's "That's X, not Y" lines went to #90's, since the pattern is
    the owner's. F polishes #90's new lines after the rename.
  - Tests pass: check, guide, guide-decor, gesture-line, gesture-render, word-menu, back, key-alignment, autocorrect,
    words, and the build.
- **#81's code rename is on main at 161e0bc (05:15).**
  - It covers `com.titankeys.*`, `TitanKeysIme`, `lib/titankeys.ts` and the native channel, plus a one-time quiet
    notification after the update if the keyboard or Back is off.
  - `bun run check` (228) and all 41 suites pass, and the Debug build is
    `~/build/m1-apks/main-rename-debug.apk`.
  - Not yet run: the phone update test.
- **main at 4f3278f (06:05) has the language framework,** with 36 input methods:
  - Latin script: es fr de pt it nl pl tr sv da nb nn fi cs sk ro hu id hr sl lv lt ca gl et is af eo az ga eu;
  - national layouts: ru uk be bg el.

  It brings Settings > Languages with American spelling first (#80), one keyboard-list entry per input method (#76), the
  held-Sym overlay, accents on hold shown on the bar, and the engine interface and choice picker for Rime. Also the
  review's follow-up fixes and the setup-loop fix.
  - `bun run check` (242) and all 41 suites pass. The Debug build is 135 MB.
  - The build needed a clean Ink folder: Gradle's incremental build kept stale classes across the rename. The shared
    verify copy (`~/build/tk-overnight/.ink`) may need the same once it's free.
  - Skipped languages: Serbian Cyrillic (layout mapping), Serbian Latin, Macedonian and Georgian (licence unclear), Bosnian
    (list didn't parse), Kazakh (no Android layout).
- **#85's baseline day started at 07:30:13:** battery stats reset, release TitanKeys the keyboard, the phone at 100% and
  unplugged. The phone is left alone until the owner says the day is done, or 21:00.
- **Merged into main at 07:28: Rime, and the join-risk fix.** `bun run check` (248), all 42 suites, the join checks and a
  clean Debug build pass. The Debug APK is 156 MB (135 MB before Rime): `~/build/m1-apks/main-m2-rime-debug.apk`.
  - **Rime** (`claude/m2-rime`, tk-gestures): Cantonese Yale and Jyutping, Mandarin Pinyin, the three variants, on the
    renamed packages (`com.titankeys.rime`), with a reproducible 3.1 MB library. Rime's learned words are in the backup
    (#65), and the bar says "Getting 粵語耶魯 ready…" if a Chinese input method takes over half a second to start. 39
    input methods in all.
  - **#83's review, risk 2** (`claude/m1-joins-risks`, tk-joins): a quick touch landing moving mid-pad no longer joins by
    its shape. 5 of the 9 pairs it would join were kept by the owner as two words, mostly two short words. Those touches go
    back to the 150 ms check of both readings, as before #83. Missed joins found by shape: 0 of 18 (was 4); kept-apart
    pairs joined: 0 of 1,120.
  - **Risk 1, the 150 ms check:** unchanged. The 9 November phone replay shows it glued none of the 11 separate-word pairs,
    and every stricter version tried loses 2 of its 8 fixes.
- **More of the Orchestrator's calls, to confirm (07:28):**
  - A restored Rime snapshot waits until its input method is next used, then merges.
  - "Getting … ready" shows after 500 ms, every time it's slow.
  - Rime's learned words merge Rime's way on restore, adding counts from both sides; the other lists take the file's.
  - A backup syncs Rime first, which drops any half-typed Chinese code at that moment.
  - The 4 missed joins are left to the 150 ms check, not joined outright, and the check gets no extra lead, so no right join
    is lost.
- **M3: the six skipped languages on main** (`claude/m3-languages`, tk-languages): Serbian Cyrillic (СР) and Latin (SR),
  Macedonian, Georgian, Bosnian and Kazakh, each from a source with a clear licence. 45 input methods. `bun run check`
  (248), all 42 suites, the join checks and the build pass; the Debug APK is 159 MB. tk-languages' calls, to confirm:
  - Serbian Cyrillic's label is СР and Serbian Latin's is SR.
  - Serbian puts ж on Z instead of ѕ (not a Serbian letter); Macedonian holds ж on P.
  - Kazakh uses Russian's keys, with its nine extra letters held on the nearest Russian letter (і on ы).
  - Georgian's Shift gives a key's own second letter, and Georgian has no sentence capitals.
  - Bosnian's and Macedonian's word lists come from film subtitles, so they lean towards everyday speech.
- **Phone re-tests before the owner's pause (tk-screens, Debug from 4658247):**
  - #74: YES, the crash offer shows on top of the playground within 3 s. Closed.
  - Reset literally everything: YES, it leads to Quick setup and Setup, as a fresh install does.
  - Language restore: NO. After a restore with Russian current, the bar still showed English words. Back with
    tk-languages, with a Debug log line to prove the choice next time.
  - `home-focus.py`: NO, an app finding: text typed in the playground is gone after Home and back (6 of 6). With tk-guide,
    to check against the owner's decisions first.
  - `check:phone`: about.sh and feedback.sh pass (feedback.sh now finds the #97 form by its label; merged at 35ca070).
  - Idle check and `tests/preview`: UNSURE. The idle runs were cut short, and the phone was charging, so batterystats
    didn't count; the preview printed one PASS before adb dropped.
  - Left on Debug: English and Russian, maybe Russian current. Two test backups sit in the phone's Download folder.
- **Fixes from the phone checks on main (4658247), all suites and a clean build pass (258), APK
  `~/build/m1-apks/main-m3-fixes-debug.apk`; phone re-tests next:**
  - #74: the crash offer shows on top, wherever the app opens (tk-data).
  - Reset literally everything starts as a fresh install, the guide, Back's disclosure and release notes included, with a
    check listing everything a fresh install doesn't have (tk-data).
  - #56: a restored or Settings-chosen input method is the one that types; Android's keyboard-list choice wins only when it
    changed since the keyboard last set it (tk-languages). Calls: a switch in Android's list made while TitanKeys wasn't
    running still wins; the new `keyboard_list` store stays out of backups.
  - #85: a static in the guide held the last app screen after it closed; it's cleared now. A Debug-only leak check
    (`am broadcast -n com.titankeys.debug/com.titankeys.keyboard.LeakCheck`) lists any guide or playground still in memory
    after a forced collection (tk-typing). Call: its weak list of guides is in every build, costing almost nothing.
  - Still coming: #97's overlap is an Ink bug (a focused field's text isn't clipped under a pinned header, on every Ink
    screen); tk-data is patching Ink. #66's title and #87's App info (tk-guide). Chinese prisms, ranking and 正體
    (tk-gestures).
- **Phone checks, section 1 (tk-screens, Debug from 95f2778), judged by the Orchestrator:**
  - **Closed, proven by an objective test:** #70, #71, #75, #77, #86, #91, #76, #80, #65. #67 was closed, then reopened:
    its triple Space slide wasn't checked.
  - **Open with a status comment:** #73 (swiped words), #97 (Record a bug's Stop; a text overlap), #87 (App info opens
    after a second denial), #74 (the crash offer hides behind the playground), #79, #69, #72, #90 and #66 (the owner's
    judgement or hands; #66's title also loses its last word), #81 (the notice: Debug's notifications are off; the folder).
  - **Fixes assigned:** tk-guide (`claude/m3-guide-fixes`): #66's cut title at the owner's largest font, #87's App info.
    tk-data (`claude/m3-data-fixes`): #74's hidden offer, #97's overlap, and Reset literally everything leaving setup state
    behind (it lands on the playground, not Setup).
  - **Noted:** the guide's paste slide writes the real clipboard, which the owner's clipboard-sync app picked up. Debug's
    contacts permission is now denied, from the #87 test.
- **#85's baseline ended at 08:42 on the owner's word** ("my phone is ready now"): 1 h 12 min on battery from the 07:30
  reset, 100% to 89%, 431 mAh drained with the screen on 62 min. Release TitanKeys (2.1, uid 10335): 2.83 mAh, the vibrator
  891 times (19 s), its foreground service the whole screen-on time. The screen-off phone runs (07:55–08:09) fall inside it.
  Saved: the Orchestrator's scratchpad, `baseline/batterystats-baseline-end.*`. Short, but it's what the day gave; the "after"
  comes with the 3.0 pre-release.
- **The Rime test program on the phone (08:45, Wi-Fi):** the three variants convert right (軟件/軟體, 打印機/印表機,
  Simplified throughout), 24 lookups in 3 s. Findings, with tk-gestures (`claude/m3-chinese-2`): Rime compiled its own prisms
  instead of using the shipped ones; Yale ranks 月餘 before 粵語 and 我地 before 我哋; 対 shows as a sixth choice.
- **#73: the apostrophe fixes apply to swiped words too** (`claude/m3-apostrophe-swipes`, tk-typing, on the owner's word).
  On the saved log: 18 swiped words the fix looks at, 13 scorable, 1 right change and 0 wrong at every margin from 0 to 3;
  the highest score for a word that should stay was −8.4. A small sample, and no swiped "were" in it. All suites and a clean
  build pass. tk-typing's calls, to confirm:
  - Swipes use the same margins as typed words (1.0; 2.0 with Only fix when sure; "were" +1.0).
  - The bar's other-form offer stays in typing only.
  - A swipe that goes on into a longer word is read again, and the old word stops waiting.
  - For F: `docs/paper.md` §6.4 still says the fix never turns "were" into "we're".
- **M3: Korean and Vietnamese on main** (`claude/m3-korean-vietnamese`, tk-languages): Korean as a Hangul engine on the
  2-set layout, Vietnamese as a Telex engine with its 11k word list. 47 input methods. All suites and a clean build pass:
  `~/build/m1-apks/main-m3-kv-debug.apk`. Also fixed: a capital typed mid-code dropped Rime's code. Thai waits: about 27%
  of its typing would be holds without a third layer of keys. tk-languages' calls, to confirm:
  - Korean's label is 한, and Korean has no word list (none with a clear licence), so no suggestions.
  - In Korean, Enter writes the syllable and then does Enter.
  - Telex puts the tone in the older style (hòa, thúy).
  - Telex's choices are picked with the finger; Space writes the word as typed.
- **M3: the Chinese page opens on the first switch** (`claude/m3-chinese`, tk-gestures): the first switch to a Chinese input
  method with no variant picked opens Settings > Chinese characters, once. All suites pass; the build needed a clean Ink
  folder again (stale classes), then passed: `~/build/m1-apks/main-m3-chinese-debug.apk`. tk-gestures' calls, to confirm:
  - Once ever, not once per Chinese input method. After that, the bar's choice is the only reminder.
  - It opens once the input method has loaded, so on the very first switch "Warming up …" comes first.
  - Reset most things clears the variant and the once, so the page opens again on the next switch.
  - Open question: should turning Chinese on in Settings > Languages also open the page? Today it doesn't.
- **Screen-off phone runs at the owner's word (about 07:55 to 08:09, on mobile data, battery 95% to 94%):** these fall in
  #85's baseline day, so allow for them when the stats are read.
  - **#83's phone replay** (main with the join-risk fix; `~/build/joins83/replay-report.json`): of 645 pairs, the first word
    comes out right in 314 now, against 308 before #83 (+6), and 311 with a stricter lead of 2. 515 join now, 525 before.
  - **The 150 ms check,** on pairs only it decides: it joins 6 missed joins, 5 right joins, 1 wrong join, 5 unclear and 20
    others, and glues 2 of the pairs the owner kept apart. That's the same before #83, now and with a lead of 2: a stricter
    lead loses 2 missed joins and stops neither glue.
  - **The swipe suite's phone part** (saved words, and context): passes.
  - **Fixed:** `phone-replay.sh` pointed at the old `.dev` replay tools, which don't follow the rename; it uses the repo's
    copy now.
- **New pilot study, #83 (owner, 2026-11-16 morning):** "do a pilot investigation to see whether the context engine could
  predict whether the words should be joined or not, when they end on the top row and resume on the top row". With tk-joins,
  branch `claude/m3-joins-context`: the context model's margin for the joined word against the two words, on the saved
  top-row pairs, by label, alone and with the geometry. Counts only, no app code, no phone.
- **F's words pass 3 on main at c508c31:** every "F: draft" in the language framework, Chinese, the licences and the report
  form is replaced (`docs/words-m1.md` has each line before and after). F's calls, to confirm:
  - The Yale input method is named 耶魯拼音, with "Cantonese, Yale" under it.
  - The licences and the README credit 幸延 for the Yale rules, as `native/rime/SOURCES.md` does.
  - Not yet seen on the phone: whether "Simplified or Traditional? Settings." fits the bar.
- **Review of M1 and M2 (05:50), merged at 3084dd0 with the Worker redeployed.** Seven bugs fixed, each with a test:
  - a flick took two words in web fields, whose spaces are non-breaking;
  - reports over 20 parts couldn't upload;
  - one abandoned report blocked deleting the rest;
  - a resent part kept its old bytes in the server's count;
  - a damaged snippets list broke a restore;
  - the Contacts switch could be lost on restore;
  - a contact in capitals beat the dictionary's acronym.

  Findings now being fixed:
  - a front-page loop for 2.1.0 users with contacts unanswered (tk-guide);
  - two quick-swipe join risks, checked against the logs first (tk-joins);
  - restore stopping after the words;
  - saving a backup over an older file;
  - the flick's read and delete not in one batch edit;
  - the recording switch being opt-out (tk-data).
- **More of the Orchestrator's calls, to confirm:**
  - The contacts question and the Sym/fn part show only in the guide's own setup, never in the playground or from the
    front page. Settings > Setup has them.
  - In the report form, the recording is on only when the form comes straight from Record a bug's Stop; otherwise it's
    off. The crash file is always attached: class names and lines only.
- **In flight at 05:15:**
  - tk-languages merges the renamed main into the language framework and finishes Spanish, French, German and more.
  - tk-gestures then merges Rime on top (`claude/m2-rime`: librime and OpenCC, 3.1 MB, reproducible; Yale, Jyutping,
    Pinyin; the variants), rebuilds its library for the new names, and adds Rime's learned words to the backup and a
    "getting ready" state.
  - F polishes #90's lines and writes #81's notice and notes.
  - tk-tools reviews M1 and M2 on main for correctness bugs: deleting too much, data loss, privacy, typing, joins, the
    front page.
- **Next (done):** the #81 rename, brought up to date with main by tk-data. Then the language framework (tk-languages) and Rime
  (tk-gestures) merge the renamed main into their branches.
- **M2, started 03:50, on code that doesn't need the phone:**
  - tk-data: #81's code rename first, then each worker merges main in.
  - tk-languages: the language framework, generic Latin languages, Settings > Languages with English spelling inside
    (#80), and one keyboard-list entry per input method (#76).
  - tk-gestures: Rime in the app (librime and OpenCC, Yale, Jyutping, Pinyin, the variants).
  - tk-guide: #90.
  - tk-typing: were/we're on more data, then the auto-change if it still makes no wrong change.
  - F: the words pass on main (every `F:` draft, the three overflowing guide lines, "steer" outside the guide, and
    CONTRIBUTING's Languages section).
  - tk-joins: #83's rule, in progress.
- **The phone locked at about 02:03** (power button). It's behind a PIN, so the phone checks wait for the owner to unlock
  it. They're queued with tk-screens, the phone tester. It charged to 77% by 02:57.
- **gestures merged at 03:00:** #89, #93, #84. The owner's #84 recording showed nothing that tells resting from lifting
  (12 of 17 presses seen, lift 123–136 ms after key-up at the same size in both halves), so rule (a) stands.
- **Started on M2 work that doesn't need the phone:**
  - tk-joins builds #83's two safe rules: join more (+4 missed), and join less by touch size (−7 wrong episodes, no
    word changed).
  - F writes the lines for #65, #97, the privacy policy and #75 and #86, then does the words pass once M1 is merged.
- **#83's study says:**
  - 502 joins: 380 right, 64 wrong (46 episodes), 58 unclear; and 18 missed joins.
  - No rule cuts wrong joins without losing a right one.
  - Recommended: join less when the second touch comes over 150 ms later after a clear word or a full-size touch (−12
    wrong episodes, −4 right joins); join more for a touch that lands still moving, within 150 ms and 2 keys (+4 missed
    joins, nothing kept apart broken).
  - Next: a phone replay of every pair, both ways.
- **Owner's answers at 01:40:**
  - Yale input comes first for Chinese, from the owner's Weasel schema; the files are in WSL `~/build/lang/owner-rime/`.
  - No default Chinese variant: the user chooses.
  - #84's rest-and-lift recording was pulled for tk-gestures.
  - #97: a bug and feedback form sent to the server, with email as the backup. tk-data builds it, deploy approved.
  - Port 5555 is fixed until the next restart.

## Evening phone run, 2026-11-16 (A, main-tomorrow-debug 99fb0dcd, 21:38–22:34)

- **Languages:** 44 of 49 type right, read back. Hindi, Yale and Pinyin are right by the shots; Jyutping's shot isn't judged
  yet. lt, nn and ja: "field didn't start", a harness doubt, re-checked in the next slot.
- **Out of memory:** Debug crashed after about 18 input-method switches in one process. The fix is in main-mem (7a75c4bb).
- **Guide:** 66, 67, 69 pass, read back. The other slides were judged from the shots.
- **Gestures:** #89 (end, long word, 14 s hold stopped at 194 of 1984 characters), #93 and the swiped "its" pass. #83's
  pairs still join (goon, into, issue), as expected before the 1% veto.
- **Re-tests:** about, feedback and rawlog pass. home-focus and ime-window fail twice each, maybe from Debug being held:
  one plain run each next. #85's LeakCheck: two destroyed playgrounds still held after 15 guides (status comment, open).
- **Chinese (Yale):** the row, Space, Enter, the comma, tap, flick, the menu and the Sym panel all match.
- **For the owner's hands:** Georgian Shift+W types ჭ.
- **Next slot:** main-mem-debug went on at 22:36 and stays on Debug for the owner; its slot was stopped at once and runs overnight: all 49 languages, the out-of-memory count, LeakCheck,
  chinese-ui with the suggestion checks, #83's pairs.

## Found 2026-11-16: the gestures assume spaces and "." (owner's go 2026-11-17: D builds it; C does the bar never empty)

Read in the code, not seen on the phone yet; every gesture check so far runs in English only.
- A delete flick takes everything back to the last space (`wordDeleteLength`), so in Chinese, Japanese and Thai it can take a
  whole message. A flick while a Chinese code is pending deletes from the field and leaves the code.
- Double space types ". " in every language (Composer's full stop). Chinese and Japanese want "。" with no space, Hindi
  "।", and Thai no full stop.
- Three Space taps pick a run of letters (`WordSelection`), which in Chinese is a whole sentence.
- Proposed: ICU's word breaks for languages without spaces, each language's own full stop, a flick clears a pending code
  first, and A's gesture batch in every language.

## Paused for the usage limit (owner, 2026-11-17, about 00:00)

Every worker was told to commit its work in progress to its own branch and stop until "resume". On resume:
- D: gestures in every language (waiting on its test suites); then send CODE_FLICK to A.
- C: the two-languages merge, then the four-and-four cap with centring, tile and global tap haptics; then the bar-words job,
  which now includes a Korean word list (owner: Korean's bar is empty; find one with a clear licence, Leipzig's CC BY data
  first) and completions that match a syllable still being built.
- H: held letters without accents type once; accents within W–O.
- B: the Cantonese dictionary study (baseline 71.6% of characters, 10.6% of long phrases exact), then Cangjie, Quick and Zhuyin.
- E: the guide fixes (swipe slide ignores keys, the "e" stays); G: #96 analytics.
- A: read the 01:00 main-mem slot's reports (it runs in WSL during the pause).
- New on resume (owner, 2026-11-17):
  - D, after gestures: conservative corrections for every language with a word list, at least on the bar, reusing English's
    key-neighbour engine; Space applies one only at English's strict confidence. Tests with made-up typos per language.
  - J (free): word-pair tables for every language from Leipzig's CC BY corpora (licence checked per language), for next
    words; size no concern for now. C's bar-words reads them.
  - C: a language with one input method shows the language's mark at Q.

## App size and Google Play (found 2026-11-17)

The Debug APK is about 212 MB after the Chinese work and the Cantonese grammar (179 MB before), which looked over Google Play's 200 MB
limit; B read Google's current page on 2026-11-17: the base module may be 500 MB, each asset pack 1.5 GB, 4 GB in all. The owner: "Don't worry about size yet. That's kinda easily solvable." For the Play build: B's prototype (docs/play/asset-packs.md, tools/dev/build/play-packs.sh) moves the big data into four
install-time packs; the base download is then 41.4 MB, 201.8 MB in all on a Titan, with no app change. Not yet installed on
a phone. The GitHub APK can stay whole.

## For the owner's hands (collected 2026-11-17)

- Export TitanKeys Debug's typing log (Settings > Typing log > Export log), for J's #83 rerun with text since 11-11.
- The phone read 51 C on the charger at 04:19, not charging, with MediaTek's battery warning up since 02:49; it blocked the second
  half of the night's runs. Let it cool before the next slot.
- Shift opening and closing the Chinese menu (the twin's Shift can't be used); Georgian Shift+W types its letter; blocking a
  Spanish word from its menu; the saved-words list.

## Paused again for the usage limit (owner, 2026-11-17 morning)

On resume:
- E: the dominoes (every streak, never blocks a delete, ~2.5x longer) and a held delete with no 10 s cap (only the animation capped).
- D: #98 broken: "di" shows "do" in the middle but Space types "di".
- C: the bar stuck on the old language after a switch (priority), then Portugal/Brazil for Portuguese.
- B: Yale's loading line still shows with the engine warm.
- G: Debug's logs on by default with no time limit, a Debug-only LogPull receiver and a MARK gesture.
- J: Turkish and Azerbaijani lower-casing in next_words.py, and their tables rebuilt.
- A: the interactions batch (offline); slot5 waits for the owner to be at the office. Phone: 100.98.104.89:42033.
- Then: the full phone run on a fresh build, F's wording pass, the owner's hands list, the pre-release.

## Milestones (internal; the owner gave the go at 01:20)

Each milestone has a gate: a list of what must be true before the next one starts. At each gate the Orchestrator writes a
report here: what passed, what's waiting for the owner's hands, and every call the Orchestrator made. Workers run as separate
sessions, each in its own worktree on its own files. The Orchestrator reviews and merges, builds, and does every phone check
itself, one at a time.

### M1: fixes and groundwork (tonight)

Started by the go, starting with the folder move. Workers all start at once:

| Worker | Work |
| --- | --- |
| F | Every line M1 needs: #66's new line without "steer", #67, #72's step, warning and slide line, #75, #79, #86's sample line, #87's step, #74's mail texts |
| Typing | #91, #77, #73's its/it's, #85's battery and leak fixes, and the were/we're study |
| Gestures and hover | #89, #93, #84's rule (a) |
| Screens | #71 with #70, #86, #87's row in Settings > Setup |
| Data | #65 backup, #74 feedback by email and the crash offer |
| Guide | #68, #69, #67, #66, #72, #75, #79, #87's step, with F's words |
| Tools | #82, the dev tools into the repo |
| Engine study | #83 |
| Language study | #56: sources, licences and size per language; Rime and OpenCC built for Android, with the Chinese variants |

The #81 code rename comes last, once the branches above are merged.

**M1's gate:**
- Every item above is merged on main.
- `bun run check`, the JVM tests and each area's test script pass, and `verify.sh build` passes.
- A Debug build from main is on the phone, and each issue's own adb check is done, with screenshots where it asks for them.
- The three study reports are on #83, #73 and #56.
- The folder is X:\TitanKeys, and a build passes from there. The WSL distro is `titankeys-build`, and a build passes in it.
- The code rename is on main and its checks pass. Its update test on the phone waits for the evening.
- What only the owner's hands can check is listed, not waited for: #89, #93, #84, #66, #68, #72.

### M2: the guide and languages

- #90, the guide for first-timers.
- The language framework:
  - the switch overlay on a held Sym;
  - the picker on the bar, with the word menu's hover;
  - Settings > Languages, with the Chinese variant page;
  - one keyboard-list entry per input method, which brings #76.
- Generic languages: the first set from the study's data, each passing one shared check of its files.
- Rime in the app:
  - Cantonese: Yale if rime-cantonese has it, and Jyutping.
  - Mandarin: Pinyin.
  - The Chinese variants.
- What the studies turn into code: #83's join rule, and were/we're if the study says yes.

**M2's gate:** merged and checked as for M1. Typed codes give the right characters in each variant on the phone over adb, and
each generic language types its letters and accents over adb.

### M3: breadth, polish and the pre-release

- More languages: Cyrillic and Greek, and whichever need code (Korean, Vietnamese...), as the study ranks them.
- Chinese polish.
- Fixes from the owner's hands checks.
- #80 with the new language menu.
- The website (#58), brought up to 3.0.
- Analytics, after the owner's answers.
- The 3.0 pre-release build. Signing and publishing stay with the owner.

**M3's gate:** everything in 3.0 merged and checked, the owner's hands checks passed, and a pre-release candidate built.

### Tonight's limits

- The phone is free until 07:30. Then a timer resets the battery stats for #85's baseline day. Release TitanKeys is the
  keyboard, and the phone is left alone until the owner says the day is done, or until 21:00 if no word comes. Work that
  doesn't need the phone carries on.
- What waits for the evening: the rename's update test, and any phone check that didn't fit before 07:30.

## The studies' scope

- **#83, joined swipes:**
  - Every join in the saved logs (.dev/swipe-baseline) is labelled right, wrong or missed, from what was kept or deleted after
    it.
  - What separates them: the gap, where one ends and the next starts, direction, speed, the shape, the word scores.
  - New join rules are tried, including joins missed today, and each is replayed on every saved log.
  - The report gives right joins kept, wrong joins cut, missed joins found, and the headline numbers, which must not drop.
  - No app code. Engine 2.0 stays off the phone.
- **#73, were/we're:**
  - Every were/we're in the saved logs' text and in an English sample is run through the context model TitanKeys already
    uses.
  - The model's choice and its certainty are measured, and a threshold is sought with no wrong change.
  - The report gives how many it would fix, and a yes or no.
- **#56, generic languages:**
  - Per language: where its letters, accents and word lists come from (CLDR, Hunspell, open keyboard dictionaries, word
    frequency lists), each source's licence, and its size.
  - How its letters sit on the Titan's QWERTY keys.
  - Which languages work from data alone, and which need code.
  - What N languages add to the app, against Google Play's 200 MB.
- **#56, Chinese:**
  - librime and OpenCC built for Android arm64 the way Trime does it.
  - The schemas compiled: Yale if rime-cantonese has it, Jyutping, Pinyin.
  - The variants: each region's OpenCC conversion and word lists.
  - The sizes measured.
  - A small test program on the phone over adb that turns a typed code into characters in each variant, removed afterwards.
  - Every licence noted.
- **Output:** docs/languages.md updated with the findings and the framework's design. No app code in M1.

## The Orchestrator's calls, waiting for the owner's confirmation

1. The milestones live here, not on GitHub.
2. In M1 the code rename comes last, so the workers start at once and the phone checks fit before 07:30.
3. `atlas-build` stays until the owner has seen `titankeys-build` work.
4. **The Chinese variants for 3.0:**
   - Simplified (mainland China), Traditional (Hong Kong) and Traditional (Taiwan).
   - Each uses OpenCC's conversion for its region, and its own word list where Rime has one.
   - Macau uses Hong Kong. Singapore and Malaysia use Simplified.
   - No default: the user chooses (owner, 2026-11-16). Confirmed.
   - It's one page in Settings > Languages, like English spelling.
5. The baseline day runs from 07:30 until the owner says it's done, or 21:00, and the stats are read then.
6. The study reports go on their issues as comments.
7. #66's target is the word that takes "steer"'s place in F's new line, about one word left of the cursor.
8. Analytics gets an issue with questions. No analytics code until it's answered.
9. Issues are closed once merged and checked on the phone. Those waiting for the owner's hands stay open, with a comment saying
   so.

10. The folder move (#81) waits for the owner's next presence. It needs a message from the owner halfway, and workers
    inside X:\Atlas would break.
11. The #83 study goes to a new worker in auto mode, not the old Swiping engine session, so it can't stall on a permission
    prompt overnight.
12. The owner's go is taken as clearing the downloads and the phone test program listed under "Needs clearing".
13. The workers draft user-facing text with `F:` markers. F's lines in `docs/words-m1.md` replace the drafts, either in the
    workers' branches or after merging.

14. The #81 code rename runs at the start of M2, in parallel with the M2 workers. Each worker merges the renamed main into
    their branch before reporting, since they know their own changes best.
15. "Steer" also goes from Settings > Haptics, the Haptics lab and the README, for one word throughout. The published 2.1.0
    release notes stay as they are.
16. were/we're changes automatically only if a larger test set still gives no wrong change at the study's margin.
17. Every language from the study ships inside the app; none is downloaded (43 Latin, Cyrillic and Greek languages plus
    Chinese, about 160 MB in all).

18. **Language labels (2026-11-16 night):** one label per input method, shown at Q and in the switcher, at most two characters in the language's own script: Latin languages by their two-letter code (ES, DE, …; English shows no mark at Q), Cyrillic in Cyrillic (РУ, УК, БЕ, БГ, СР, МК, ҚА), Greek ΕΛ, Georgian ქა, Thai ไท, Hebrew עב, Hindi हि, and one character for 한, あ and Chinese's 耶, 粵, 拼.

19. **#98, the bar shows what Space types (2026-11-16 night):** H's check found 4 cases where Space kept the typed word while a completion sat in the middle (every language but English, with Fix typos off, after a fix taken back, a hidden fix). The fix keeps Space as it is and makes the bar honest: when Space will keep the typed word, that word sits in the middle, completions to the sides. Space doesn't start autocompleting in other languages.

20. **Zhuyin's layout (2026-11-16 night):** 注音 uses the 許氏 Hsu layout, all 37 symbols on the 26 letters, since the standard 大千 layout needs 15 keys the Titan only has behind Alt. Named 注音 · 許氏 in Settings. Cangjie 5 and Quick 5 use the letters directly (official rime repos, LGPL-3.0).

More calls get added here as the night goes.

## For the owner in the morning

- **were/we're's bigger test set needs your yes in its own session:**
  - The typing worker (tk-typing, branch `claude/m2-were`) can't download Tatoeba's English sentences without the owner's
    own yes in that session; a go from the Orchestrator doesn't count.
  - It's using what's on the machine instead: the triples at every position, Tatoeba's held-out file, and the owner's
    judged cases.
  - To widen it, say yes to the download in that session.

- **Your personal email address was public in the repo:** wrangler's cache file
  `server/contributions/.wrangler/cache/wrangler-account.json` held it in the Cloudflare account's name, from commit 54473ca
  (2026-11-10). It's removed from main (c842d50), and `.wrangler/` is ignored now, but it's still in the git history.
  Taking it out of history means rewriting main and force-pushing, which only you can decide.

## Needs clearing before the go

- **Downloads** into the WSL build machine:
  - librime and its libraries (Boost, LevelDB, marisa, yaml-cpp, glog), and OpenCC.
  - The Rime schemas: rime-cantonese, rime-luna-pinyin.
  - Trime's build files, as a reference.
  - CLDR data, Hunspell dictionaries, open word-frequency lists.
  - The Android NDK if it isn't installed.
  - All from their official repositories.
- **A test program on the phone:** run over adb from /data/local/tmp, then deleted.
- **After the rename:** Debug's keyboard is turned back on over adb (`ime enable`). Debug's Accessibility stays off until the
  owner turns it on; no secure settings are edited over adb.
- **Already allowed, for the record:**
  - Debug installs, and switching the keyboard to Debug and back.
  - adb typing only in TitanKeys' own fields, and cropped screenshots.
  - Pushing to main, issue comments, and closing done issues.
  - The WSL distro export and import.
  - The 07:30 battery reset.

## Found today: the touchpad overlay leak (2.1 and 3.0)

- Every time TitanKeys stops being the keyboard, Android's own shutdown calls `onFinishInput` after our `onDestroy`, which
  shows the touchpad overlay again with "touchpad only in fields" on. One overlay leaks per switch, and 2.1's Back service
  keeps a High window on top. On the owner's phone: 96 leaked 2.1 overlays and a High window that took the touchpad from
  TitanKeys Debug. Fixed for 3.0 on main (a `destroyed` flag; the overlay only for the current keyboard), with a check.
- 2.1 keeps leaking until its process ends (a reboot, or the 3.0 update). Possible 2.1.1 quick fix: the owner's call.

## Later, after the languages work on the phone (owner, 2026-11-16)

- **Proposal for Chinese choices (and any engine with choices), waiting for the owner:**
  - Today: choices sit over E to P; letters go on building the code; Space picks the one a resting finger marks, or the
    first; swiping up or down on the keys pages; , and . page too. Marking by resting a finger isn't discoverable, so in
    practice only the first choice gets picked.
  - Proposed, as function (now): hold a letter key to pick the choice above it (holding is free in Chinese, which has no
    accents; symbols stay on Alt and the Sym panel). Sym while choices show opens all of them in a Sym-panel grid (about 28
    a page, a press picks, swipes page), and Sym again closes it. Enter types the code as letters. Space keeps the marked or
    first choice. With no code typed, Chinese punctuation through Rime (，。？！：；、「」, Hong Kong style quotes).
  - Not proposed now: a flick up on a key to pick. Swipe up already pages, and its accuracy needs the touch feed first.
  - The look, later: the marked choice and the switcher both get the word menu's hover pill, with the full name.

- **Engines study, on main (`docs/studies/56-engines.md`), waiting for the owner:**
  - Japanese: Mozc (BSD-3, maintained, builds an Android library), about 2 weeks and 20–25 MB. Rime with jaroomaji
    (Apache-2.0) was tried on the PC: single words right, sentences break (no Japanese grammar), 26 MB.
  - Hindi: jquery.ime's rule tables (GPL-3.0) in a small rule runner, about a week; the runner then serves other Indic
    scripts. Thai: keyboard work only (Kedmanee keymap, word breaking). Right to left: keyboard and UI work only.
  - Proposed order: Thai, Hindi, Japanese, then right to left (Hebrew first).
  - Needs the owner's yes: running Bazel in WSL (it downloads bazelisk, Bazel and Mozc's pinned dependencies) to build
    Mozc and measure it.

- **Next after the basic phone tests: switching languages inside TitanKeys** with the held-Sym overlay, never Android's
  picker (owner, 2026-11-16). Today a held Sym opens the Sym panel instead; the Sym log now works on the phone (with
  `log.tag.TitanKeysSym`) to show why. Alt+Sym stays as it is: it opens Android's list for other keyboards (owner).

- **Refine the languages** once the owner has seen them working: a context model like English's next-word model to help
  autocorrect and suggestions in other languages (maybe in 3.0), and other optimizing.
- **Download on demand** stays a future option, only if the app's size ever passes Play's limit.

## Blocked, or not the Orchestrator's to finish

- **Waiting on others:**
  - #36: Google Play waits for the D-U-N-S number.
  - #42: the Play migration notice waits for #36.
- **Needs the owner:**
  - #34: the deletion and retention check, with a throwaway contributor and the server's export.
  - #58: the owner's final review.
  - #84's signal search: a Record a bug of rest-and-lift presses.
  - #83's fix: new swiping data. The full typing log is only in TitanKeys Debug.
  - Hands checks, and one run with someone who has never held a Titan.
- **Not yet possible:** #85's after numbers come only with the 3.0 pre-release.
- **Monitoring:** #92, #94, #95.
- **Decisions coming:**
  - Analytics.
  - The app's size once many languages are in.
  - Whether Japanese, right-to-left and Indic scripts are in 3.0.

## Owner's manual review, 2026-11-17 (office)

- **Before launch:** rework the language menu (Settings > Languages and the switcher's lists). Owner: "it's very cluttered and messy.  hard to read anything." Planned for the pre-launch polish pass, with F on wording and a design pass first; not started (token budget).
- **Now (C's queue, batched):** the small language mark on the keyboard sits off centre. Owner: "match the vertical positionoing center with the auto cap in english." Centre it vertically on the same line as English's auto-cap mark.

## 2026-11-17 evening: where things stand

- **On the phone:** Debug from main 426a478b (md5 6a477563, mapping 052e80fa kept), installed 17:19. Not phone-checked yet.
- **Tonight:** night.sh 00:30–07:30, every batch plus b-lines, heap around languages, zh-back (Sym panel and Back), leak-85; crash guard on. A sends one summary in the morning.
- **Fixed today, offline only:**
  - the memory leak (unbounded corrector builds per switch; C), and the uncapped cursorPath, which 2.1.0 has too (3.0 only, no 2.1.1);
  - Chinese per character for every gesture and the held delete, inside a composition too; a flick with a partial selection; Space touches never pick; Enter and Sym with a code; the bar after a pick; more candidates; radicals on a resting finger (B);
  - held Backspace, the bar after a switch, the language mark, the dominoes past 100, the playground switcher, the Settings labels.
- **Open:** whether the Sym panel stays open after Back (zh-back tonight); 速成 and Debug's Settings, probably the leak, to confirm on the new build.
- **Next, cheap:** A's RunStatus notification, the home-screen autostart and the run speed-ups.
- **Next week (budget):** the language menu rework, F's wording pass, the LOOK shots, the website, then the pre-release.
- **How we work now:** workers on Opus 5.5 low. Batches: one merge, one offline run, one build, one night run. The Master reviews each diff.

### Native review follow-ups (November 18)

The review covered 51 input methods. It checked the physical layout, Shift and hold layers, punctuation, starters, next words, guide text and word boundaries. Korean, Thai and Yale had already been reviewed.

| Reviewed input methods | Changes from this review |
| --- | --- |
| af, bg, mk | Add missing held letters. |
| el, he, id, ja, ka, sr, yue-jyutping, zh-cangjie, zh-quick, zh-zhuyin | Correct the key map or guide text. |
| az, be, bs, ca, cs, da, de, eo, es, et, eu, fi, fr, ga, gl, hi, hr, hu, is, it, kk, lt, lv, nb, nl, nn, pl, pt, ro, ru, sk, sl, sr-latn, sv, tr, uk, vi, zh-pinyin | Keep the current layout and text. Follow-ups are listed below. |

These observations came from source and dictionary reviews. Phone results are still due.

- Chinese: try selecting and deleting punctuation alone, a supplementary character (𠮩), and a character before a space. Compare selection, eligibility and flick deletion in WordSelection.kt, TitanKeysIme.kt and DeleteSwipe.kt. Try Space with only predictions in the expanded menu.
- Chinese predictions: pick 简体 starters 一个, 这个 or 唔该. The prediction tables use traditional keys. Compare results with 一個, 這個 and 唔該. Also try a fallback choice alongside live engine predictions and inspect the next row after Escape.
- Cangjie and Quick: check character coverage for 𠮩 and 𨋢. Quick's upstream tables and Cangjie's character-set setting have different coverage. Check short codes hi and or for membership of 我 and 倉. Preserve candidate order. For Zhuyin, compare the displayed preedit for mj, lj and mys with the selected syllable. Review Pinyin's apostrophe separator in xi'an against the keyboard's punctuation rule before changing it.
- Japanese: try n', t'i and d'i through MozcEngine.key; punctuation interception may commit before Mozc can consume the apostrophe. Hindi: test // through RulesComposer.key for ऽ. Decide the handling of standalone digits separately from slash rules.
- Turkish and Azerbaijani: compare physical Shift+I, automatic sentence capitals, and held dotless ı. The unmapped printed keys take the hardware uppercase path, while the dictionary already uses locale casing. Dutch: check suggestion casing for ijs and ijzer at sentence start (IJs and IJzer).
- Compare word selection, correction context and next-word lookup for Catalan col·legi, Hebrew צה״ל, Swedish EU:s, Danish EU’s, Finnish vaa’an and Irish d'ár. Check Swedish automatic spacing before a suffix. Preserve ordinary punctuation boundaries.
- Ukrainian and Belarusian: compare predictions after ім'я and сям'я with the same words using ’ and ʼ. The prediction generator normalizes the apostrophe. Macedonian: verify leading apostrophe handling with ’рбет and ’рѓа. Review Ukrainian basic-word omissions and Catalan geminated-L entries against the source corpus.
- Check hyphenated words using Russian по-русски, Bulgarian по-добре, Estonian e-posti, Hungarian tudja-e, Polish e-mail and Indonesian anak-anak. Some whole words have shipped prediction keys although lookup takes only their suffix. Establish the intended selection unit per language.
- Check sentence capitals after local abbreviations and dates (Polish np. książka, Lithuanian 9 val. ryto, Czech 5. května). Compare Polish suggestions for explicitly accented dziękuję with dziękuje. Review Latvian greeting coverage including labdien. Judge conversational starter quality separately from spelling correctness.
- Portuguese: both regional tables are present. Compare corrections in complete sentences before changing frequencies. Nynorsk: check whether lower-ranked Bokmål entries affect actual suggestions. Other quality observations include formal starters in Hindi, Hebrew, Georgian and Indonesian.

## Website visit counter (2026-11-25)

Owner asked for analytics. site/visit.js counts each page once per tab and taps on the five join/download buttons, by source (referrer name, ?ref= label, fbclid = facebook, or direct), into site_visits on titankeys-support (migration 0003, daily totals only). Live domain only. Privacy page has "This website" (F wording), dated 25 Nov. Read with: boardq.sh "SELECT source, event, SUM(count) FROM site_visits GROUP BY 1,2". Use ?ref=<label> on links in posts.
- **Deploys done (owner go, 2026-12-03 ~00:40):** contributions Worker 0ae459ba; support board server (300 previews an hour, nightly cron); website on main 50050d9e (site only: #161, privacy); signed feed with the latest block (3.0.3 Play + GitHub) on main f6b10bdd.
