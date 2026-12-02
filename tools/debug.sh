#!/usr/bin/env bash
# Builds "TitanKeys Debug": a separate app with its own package, pale icon and short name, so it installs next to the
# real TitanKeys Keyboard without replacing it or touching its saved words. Pass --install to install it over adb.
# This build also adds the sample recorder from android/debug/recorder, which normal TitanKeys never compiles.
set -euo pipefail
cd "$(dirname "$0")/.."

recorder=android/debug/recorder
keyboard=android/kotlin/com/titankeys/keyboard
backup=$(mktemp -d)
# release-notes.txt too: release.sh dates the unreleased version's notes, which a debug build shows as if released that day
# (what the release would show), but only a release keeps the date.
files=(ink.toml android/src/main/AndroidManifest.xml release-notes.txt
  android/src/main/res/mipmap-anydpi-v26/ic_launcher.xml android/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml)
for file in "${files[@]}"; do mkdir -p "$backup/$(dirname "$file")"; cp "$file" "$backup/$file"; done
restore() {
  for file in "${files[@]}"; do cp "$backup/$file" "$file"; done
  rm -f android/src/main/res/values/titankeys_debug.xml
  rmdir android/src/main/res/values 2>/dev/null || true
  for file in "$recorder"/*.kt; do rm -f "$keyboard/$(basename "$file")"; done
  rm -rf "$backup"
}
trap restore EXIT

# macOS and Linux sed disagree on -i, so write through a temporary file.
edit() { local file=$1; shift; sed "$@" "$file" > "$file.tmp"; mv "$file.tmp" "$file"; }

edit ink.toml -e 's/^name = .*/name = "TitanKeys Debug"/' -e 's/^package = .*/package = "com.titankeys.debug"/'
edit android/src/main/AndroidManifest.xml 's/android:label="TitanKeys Keyboard"/android:label="TitanKeys Debug"/'
# The guide's still frames open from adb, so only this build exports them.
edit android/src/main/AndroidManifest.xml '/android:name="com.titankeys.keyboard.GuideFrameActivity"/{n;s/android:exported="false"/android:exported="true"/;}'
cp "$recorder"/*.kt "$keyboard/"
awk 'FNR == NR { entry = entry $0 ORS; next } /<\/application>/ { printf "%s", entry } { print }' \
  "$recorder/manifest.xml" android/src/main/AndroidManifest.xml > android/src/main/AndroidManifest.xml.tmp
mv android/src/main/AndroidManifest.xml.tmp android/src/main/AndroidManifest.xml
awk 'FNR == NR { entry = entry $0 ORS; next } /<\/manifest>/ { printf "%s", entry } { print }' \
  "$recorder/instrumentation.xml" android/src/main/AndroidManifest.xml > android/src/main/AndroidManifest.xml.tmp
mv android/src/main/AndroidManifest.xml.tmp android/src/main/AndroidManifest.xml
cp android/debug/ic_launcher.xml android/src/main/res/mipmap-anydpi-v26/ic_launcher.xml
cp android/debug/ic_launcher.xml android/src/main/res/mipmap-anydpi-v26/ic_launcher_round.xml
mkdir -p android/src/main/res/values
cp android/debug/colors.xml android/src/main/res/values/titankeys_debug.xml

bash tools/release.sh
apk=$(ls -t dist/*.apk | head -1)
echo "Built $apk"
# R8's mapping beside the APK, named by its map id, so a crash's frames (r8-map-id-…) can be retraced later: without it, 2026-11-17's
# OutOfMemoryError needed a rebuild of the same commit to read.
mapping=.ink/build/android/outputs/mapping/release/mapping.txt
if [ -f "$mapping" ]; then
  id=$(grep -m1 -oE 'pg_map_id: [0-9a-f]+' "$mapping" | cut -d' ' -f2)
  cp "$mapping" "${apk%.apk}.mapping-${id:0:8}.txt" && echo "Mapping ${apk%.apk}.mapping-${id:0:8}.txt (map id $id)"
fi
if [[ "${1:-}" == "--install" ]]; then . "$(dirname "$0")/phone-lock.sh"; adb install -r "$apk"; fi
