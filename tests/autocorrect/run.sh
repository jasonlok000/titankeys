#!/usr/bin/env bash
# Checks autocorrect with its real word data, including Numen's typo tests. It doesn't need the phone.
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
root=android/kotlin
engine=$root/com/titankeys/engine
keyboard=$root/com/titankeys/keyboard
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$stdlib:$android:$ort" -d "$work" \
  "$root/com/titankeys/autocorrect" "$keyboard/Composer.kt" "$keyboard/MarkSpacing.kt" "$keyboard/Expansions.kt" "$keyboard/Layout.kt" "$keyboard/Field.kt" "$keyboard/EnterKey.kt" \
  "$keyboard/RawLogLine.kt" "$keyboard/Recording.kt" "$keyboard/KeyboardEvents.kt" "$keyboard/Modifiers.kt" "$keyboard/QuickSetting.kt" "$keyboard/Contact.kt" "$keyboard/GestureMisses.kt" "$keyboard/DeleteSwipe.kt" "$keyboard/WordBreaks.kt" "$keyboard/Touchpad.kt" \
  "$keyboard/Haptics.kt" "$keyboard/Favourites.kt" "$keyboard/InputMethod.kt" "$keyboard/InputMethods.kt" "$keyboard/WordList.kt" \
  "$keyboard/LanguageCorrections.kt" "$keyboard/LanguageLearning.kt" "$keyboard/LanguageWords.kt" "$keyboard/WordNoise.kt" "$keyboard/EngineSlips.kt" \
  "$keyboard/InputEngine.kt" "$keyboard/CantoneseSyllables.kt" "$keyboard/Telex.kt" "$keyboard/Rules.kt" "$root/com/titankeys/connected/Json.kt" \
  tests/autocorrect/AutocorrectChecks.kt tests/autocorrect/PhoneWords.java $(find "$engine" "$root/org" -name '*.java')
javac --release 17 -nowarn -cp "$work:$stdlib:$android:$ort" -d "$work" tests/autocorrect/PhoneWords.java \
  $(find "$engine" "$root/org" -name '*.java')
# The apostrophe checks run the real next-word model when ORT_DESKTOP_JAR names a desktop ONNX Runtime jar (onnxruntime-*.jar from
# Maven, with native code for this computer). It goes first, so its classes stand in for Android's. Without it they use the study's
# measured margins.
java -cp "${ORT_DESKTOP_JAR:+$ORT_DESKTOP_JAR:}$work:$stdlib:$android:$ort" com.titankeys.autocorrect.AutocorrectChecksKt
