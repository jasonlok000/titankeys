#!/usr/bin/env bash
# Checks the connected features' parts that don't need Android: JSON, the feed's signature and rules, sealing,
# the contribution queue and the example format. Then the owner's tool must open a batch that the app sealed.
set -euo pipefail
cd "$(dirname "$0")/../.."
sdk=${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}
kotlin=${KOTLIN_HOME:?Set KOTLIN_HOME to your Kotlin compiler directory}
stdlib=${KOTLIN_STDLIB:-$kotlin/lib/kotlin-stdlib.jar}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
connected=android/kotlin/com/titankeys/connected
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$stdlib:$sdk/platforms/android-36/android.jar" -d "$work" \
  "$connected/Json.kt" "$connected/Ed25519.kt" "$connected/Feed.kt" "$connected/Seal.kt" "$connected/ContributionQueue.kt" \
  "$connected/Example.kt" "$connected/DailyCounts.kt" tests/connected/ConnectedChecks.kt
java -cp "$work:$stdlib" com.titankeys.connected.ConnectedChecksKt "$work/sealed"
if command -v bun >/dev/null; then
  batch=$(cat "$work/sealed")
  bun tools/contributions/open.ts "$batch/key.pem" "$batch/batch.tkc" > "$work/opened.json"
  bun -e 'const [a, b] = process.argv.slice(1).map(f => JSON.stringify(JSON.parse(require("fs").readFileSync(f, "utf8")))); if (a !== b) { console.error("The owner tool opened something else"); process.exit(1); }' \
    "$work/opened.json" "$batch/expected.json"
  echo "The owner's tool opens a batch sealed by the app"
  # Sharing's daily totals (#96): a day the app closed and sealed opens in the owner's counts tool, and adds up.
  bun tools/contributions/counts.ts open "$batch/key.pem" "$batch/counts" > /dev/null
  bun -e 'const fs = require("fs"); const [days, expected, totals] = process.argv.slice(1).map(f => fs.readFileSync(f, "utf8"));
    const opened = days.trim().split("\n").map(line => JSON.parse(line));
    if (opened.length !== 1 || JSON.stringify(opened[0]) !== JSON.stringify(JSON.parse(expected))) { console.error("The counts tool opened something else"); process.exit(1); }
    const day = JSON.parse(totals)["2026-11-30"];
    if (!day || day.phones !== 1 || day.counts["autocorrect.made"] !== 3 || day.counts["swipe.kept.5-7"] !== 1) { console.error("The totals are wrong: " + totals); process.exit(1); }' \
    "$batch/counts/days.jsonl" "$batch/expected-day.json" "$batch/counts/totals.json"
  echo "The owner's counts tool opens and adds up a day of totals sealed by the app"
else
  echo "SKIP the owner's tool: bun is not installed"
fi
