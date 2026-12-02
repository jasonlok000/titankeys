#!/usr/bin/env bash
# Checks the notice system's rules (#174) and New badges (#146): the bubble's choice, words and timing. It doesn't need the phone.
set -euo pipefail
cd "$(dirname "$0")/../.."
sdk=${ANDROID_HOME:?Set ANDROID_HOME to your Android SDK}
kotlin=${KOTLIN_HOME:?Set KOTLIN_HOME to your Kotlin compiler directory}
stdlib=${KOTLIN_STDLIB:-$kotlin/lib/kotlin-stdlib.jar}
android="$sdk/platforms/android-36/android.jar"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
connected=android/kotlin/com/titankeys/connected
keyboard=android/kotlin/com/titankeys/keyboard
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$stdlib:$android" -d "$work" \
  "$connected/Json.kt" "$connected/Ed25519.kt" "$connected/Feed.kt" \
  "$keyboard/NoticeBoard.kt" "$keyboard/NoticeBubble.kt" tests/notices/NoticeChecks.kt
java -cp "$work:$stdlib" com.titankeys.keyboard.NoticeChecksKt
