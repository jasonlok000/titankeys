package com.titankeys.keyboard

import android.content.Context
import com.titankeys.engine.TypingSettings

/**
 * "New" badges (#146): people missed settings a version added, so they asked for what was already there. A setting added since
 * the version someone updated from carries a New badge in Settings until its page is opened, and only for that one update: the
 * next update starts from a version that already had it. A fresh install has nothing new. Settings' rows read the badges from
 * lib/new-settings.ts, which lists the same ids, with each one's row and page (tools/checks/new-settings.test.ts keeps the two
 * lists the same); this side counts them for the notice "N new settings" (#174).
 */
internal object NewSettings {
    /**
     * Each setting's id and the version that added it. Add a setting here and in lib/new-settings.ts in the release that adds it.
     * 3.0.3's are here too: most people came to 3.0.4 from 3.0.2 and never saw them.
     */
    val ADDED: Map<String, String> = linkedMapOf(
        "symbolsStay" to "3.0.3",
        "emojiStays" to "3.0.3",
        "largerEmoji" to "3.0.3",
        "accentColour" to "3.0.3",
        "swipeTrail" to "3.0.3",
        "doubleSpaceCursor" to "3.0.3",
        "tripleSpaceSelect" to "3.0.3",
        "deleteFlick" to "3.0.3",
        "notices" to "3.0.4",
        "waitForTyping" to "3.0.4",
        "homeShortcuts" to "3.0.4",
        "flickPick" to "3.0.4",
        "frenchRegion" to "3.0.4",
    )

    private const val PREFERENCES = "app"
    private const val OPENED = "settings_opened"

    /** The settings that carry a New badge now: new since the update, not opened, and showing in this setup ([NoticeBoard.shown]). */
    fun fresh(context: Context): List<String> {
        val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: return emptyList()
        val fresh = NoticeBoard.newSince(ADDED, UpdateNote.notesFrom(context), current, opened(context))
        if (fresh.isEmpty()) return fresh
        return NoticeBoard.shown(fresh, TypingSettings.touchpadOnlyInFields(context),
            TypingSettings.inputMethods(context).split(',').map(String::trim))
    }

    /**
     * The settings this update added that show in this setup, opened or not: What's new's list and the update notice's count
     * (owner, 2026-12-02: one count, from one source, everywhere). Opening one takes its badge away ([fresh]), not its place here.
     */
    fun added(context: Context): List<String> {
        val current = context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: return emptyList()
        val added = NoticeBoard.newSince(ADDED, UpdateNote.notesFrom(context), current, emptySet())
        if (added.isEmpty()) return added
        return NoticeBoard.shown(added, TypingSettings.touchpadOnlyInFields(context),
            TypingSettings.inputMethods(context).split(',').map(String::trim))
    }

    fun opened(context: Context): Set<String> = preferences(context).getStringSet(OPENED, emptySet()).orEmpty().toSet()

    /** The page holding [ids] was opened: their badges go. */
    fun open(context: Context, ids: Collection<String>) {
        val before = opened(context)
        if (before.containsAll(ids)) return
        preferences(context).edit().putStringSet(OPENED, before + ids).apply()
    }

    private fun preferences(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
}
