#!/usr/bin/env bash
# Checks exact typing's panel (#176), which doesn't need Android: Sym's pages, the keys it takes, swipes on the screen and the
# touchpad, the header over the rows, a locked key, the symbols' pages and groups, and when a remote desktop's bar shows again.
set -euo pipefail
cd "$(dirname "$0")/../.."
sdk=${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}
kotlin=${KOTLIN_HOME:?Set KOTLIN_HOME to your Kotlin compiler directory}
stdlib=${KOTLIN_STDLIB:-$kotlin/lib/kotlin-stdlib.jar}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
keyboard=android/kotlin/com/titankeys/keyboard
engine=android/kotlin/com/titankeys/engine
# The Sym panel's groups and pages are Java, so they are compiled first.
javac --release 17 -nowarn -d "$work" "$engine/EmojiPages.java"
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$work:$stdlib:$sdk/platforms/android-36/android.jar" -d "$work" \
  "$engine/Swipe.java" "$engine/Calibration.java" "$engine/TouchAlignment.java" \
  "$keyboard/ExactKeys.kt" "$keyboard/ExactTouchpad.kt" "$keyboard/RemoteShows.kt" "$keyboard/Contact.kt" "$keyboard/GestureMisses.kt" "$keyboard/DeleteSwipe.kt" \
  "$keyboard/WordBreaks.kt" "$keyboard/Layout.kt" "$keyboard/Touchpad.kt" "$keyboard/Haptics.kt" "$keyboard/Chinese.kt" \
  "$keyboard/CodeRow.kt" "$keyboard/SteadyKey.kt" "$keyboard/InputMethods.kt" "$keyboard/InputMethod.kt" \
  android/kotlin/com/titankeys/connected/Json.kt tests/exact-panel/ExactPanelChecks.kt
java -cp "$work:$stdlib" com.titankeys.keyboard.ExactPanelChecksKt
