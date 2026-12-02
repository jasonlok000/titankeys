#!/usr/bin/env bash
# Checks holding a letter for its symbol, which doesn't need Android or the phone.
set -euo pipefail
cd "$(dirname "$0")/../.."
sdk=${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}
kotlin=${KOTLIN_HOME:?Set KOTLIN_HOME to your Kotlin compiler directory}
stdlib=${KOTLIN_STDLIB:-$kotlin/lib/kotlin-stdlib.jar}
android=$sdk/platforms/android-36/android.jar
# ONNX Runtime classes, which the engine needs to compile.
ort=android/libs/onnxruntime-android-1.23.2.jar
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
javac --release 17 -d "$work" android/kotlin/com/titankeys/engine/HoldEngine.java tests/hold/HoldEngineChecks.java
java -cp "$work" com.titankeys.engine.HoldEngineChecks

root=android/kotlin
engine=$root/com/titankeys/engine
keyboard=$root/com/titankeys/keyboard
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$stdlib:$android:$ort" -d "$work" \
  "$root/com/titankeys/autocorrect" "$keyboard/Composer.kt" "$keyboard/MarkSpacing.kt" "$keyboard/Expansions.kt" "$keyboard/ExactTyping.kt" "$keyboard/Layout.kt" "$keyboard/Field.kt" "$keyboard/EnterKey.kt" \
  "$keyboard/RawLogLine.kt" "$keyboard/Recording.kt" "$keyboard/KeyboardEvents.kt" "$keyboard/Modifiers.kt" "$keyboard/QuickSetting.kt" "$keyboard/Contact.kt" "$keyboard/GestureMisses.kt" "$keyboard/DeleteSwipe.kt" "$keyboard/WordBreaks.kt" "$keyboard/Touchpad.kt" \
  "$keyboard/Haptics.kt" tests/hold/HoldLetterChecks.kt $(find "$engine" "$root/org" -name '*.java')
javac --release 17 -nowarn -cp "$work:$stdlib:$android:$ort" -d "$work" $(find "$engine" "$root/org" -name '*.java')
java -cp "$work:$stdlib:$android:$ort" com.titankeys.keyboard.HoldLetterChecksKt
