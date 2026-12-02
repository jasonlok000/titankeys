package com.titankeys.keyboard

import android.os.SystemClock
import android.view.KeyEvent

/**
 * Each key's handling (#144): its budget for questions to the app ([ReadBudget]), and, while a bug recording or the raw log runs,
 * a `took` line after its `key` line with how long the keyboard took over it and how much of that was waiting on the app. A
 * "laggy" report then shows where the time went: `at - t` is how long the key waited for the keyboard, `ms` how long it took.
 */
internal object KeyTiming {
    inline fun time(event: KeyEvent, log: RawLog.Session?, handle: () -> Boolean): Boolean {
        val budget = GuardedConnection.budget
        val at = SystemClock.uptimeMillis()
        val reads = budget.reads
        val readMillis = budget.readMillis
        budget.keyStarted()
        try {
            return handle()
        } finally {
            budget.keyEnded()
            log?.took(event, at, SystemClock.uptimeMillis() - at, budget.reads - reads, budget.readMillis - readMillis)
        }
    }
}
