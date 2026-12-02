#!/usr/bin/env bash
# Checks the keyboard's haptic patterns and the gate (docs/haptics.md), which needs no phone.
set -euo pipefail
cd "$(dirname "$0")/../.."
sdk=${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}
kotlin=${KOTLIN_HOME:?Set KOTLIN_HOME to your Kotlin compiler directory}
stdlib=${KOTLIN_STDLIB:-$kotlin/lib/kotlin-stdlib.jar}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
keyboard=android/kotlin/com/titankeys/keyboard
engine=android/kotlin/com/titankeys/engine
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$stdlib:$sdk/platforms/android-36/android.jar" -d "$work" \
  "$engine/Swipe.java" "$engine/Calibration.java" "$engine/TouchAlignment.java" \
  "$keyboard/Contact.kt" "$keyboard/GestureMisses.kt" "$keyboard/DeleteSwipe.kt" "$keyboard/WordBreaks.kt" "$keyboard/Layout.kt" "$keyboard/Touchpad.kt" "$keyboard/Haptics.kt" "$keyboard/HapticTimeline.kt" "$keyboard/MenuKeys.kt" "$keyboard/KeyAlignment.kt" "$keyboard/KeyGeometry.kt" "$keyboard/CursorGesture.kt" "$keyboard/CursorMode.kt" "$keyboard/WordSelection.kt" "$keyboard/GestureDisplay.kt" "$keyboard/TrailThickness.kt" "$keyboard/WpmMeter.kt" "$keyboard/AppPress.kt" tests/haptics/HapticChecks.kt
java -cp "$work:$stdlib" com.titankeys.keyboard.HapticChecksKt
