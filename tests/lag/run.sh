#!/usr/bin/env bash
# Checks #144's fixes for lag that builds up, which don't need Android: a cursor report that never comes can't stall the
# keyboard, and one key's questions to the app stop at their budget.
set -euo pipefail
cd "$(dirname "$0")/../.."
kotlin=${KOTLIN_HOME:?Set KOTLIN_HOME to your Kotlin compiler directory}
stdlib=${KOTLIN_STDLIB:-$kotlin/lib/kotlin-stdlib.jar}
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
keyboard=android/kotlin/com/titankeys/keyboard
"$kotlin/bin/kotlinc" -nowarn -no-stdlib -no-reflect -classpath "$stdlib" -d "$work" "$keyboard/StaleReport.kt" \
  "$keyboard/ReadBudget.kt" tests/lag/LagChecks.kt
java -cp "$work:$stdlib" com.titankeys.keyboard.LagChecksKt
