#!/usr/bin/env bash
# Checks that the keyboard's window callback survives a window Android took away (#141), which doesn't need the phone.
set -euo pipefail
cd "$(dirname "$0")/../.."
sdk=${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}
kotlin=${KOTLIN_HOME:?Set KOTLIN_HOME to your Kotlin compiler directory}
stdlib=${KOTLIN_STDLIB:-$kotlin/lib/kotlin-stdlib.jar}
android=$sdk/platforms/android-36/android.jar
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$stdlib:$android" -d "$work" \
  android/kotlin/com/titankeys/keyboard/TouchpadWindowCallback.kt tests/window-callback/WindowCallbackChecks.kt
java -cp "$work:$stdlib:$android" com.titankeys.keyboard.WindowCallbackChecksKt
