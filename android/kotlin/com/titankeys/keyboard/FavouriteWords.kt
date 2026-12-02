package com.titankeys.keyboard

import android.content.Context
import android.content.SharedPreferences

/**
 * The words made favourites in the word menu, each in its own spelling (owner, 2026-12-01, #136: "keep the favourites own
 * spelling"), as [com.titankeys.engine.WordCase.favourite] decides it. A favourite still counts in any case: "may" typed at a
 * sentence start finds "may". Favourites kept before 3.0.4 are all lowercase. One spelling per word: favouriting another case
 * of it replaces the one kept. They are kept beside Blocked words, and go in Back up everything, and come back from Export
 * words' old files: see BackupActivity. See [Favourites].
 *
 * TitanKeys and TitanTools start as favourites (owner, #131), added once, on a new install or the first start after an update;
 * a user who takes one off keeps it off.
 */
class FavouriteWords private constructor(private val preferences: SharedPreferences) {
    @Volatile
    private var state = State(preferences.getStringSet(KEY, emptySet()).orEmpty().toSet())

    /** The spellings, and the same in lowercase, for a match in any case. */
    private class State(val words: Set<String>) {
        val keys: Set<String> = words.mapTo(HashSet()) { it.lowercase() }
    }

    init {
        if (!preferences.getBoolean(DEFAULTS_ADDED, false)) {
            val next = state.words + DEFAULTS.filter { it.lowercase() !in state.keys }
            if (preferences.edit().putStringSet(KEY, next).putBoolean(DEFAULTS_ADDED, true).commit()) state = State(next)
        }
    }

    fun contains(word: String) = word.lowercase() in state.keys

    /** Whether [word] is a favourite in exactly this spelling: it beats a case-only twin ([Favourites.first]). */
    fun isSpelling(word: String) = word in state.words

    /** The spelling [word] is kept in as a favourite, or null when it isn't one. */
    fun spelling(word: String): String? = state.words.firstOrNull { it.lowercase() == word.lowercase() }

    fun all(): Set<String> = state.words

    /** Each of these returns false if the change could not be kept. */
    fun add(word: String) = change(state.words.filterNot { it.lowercase() == word.lowercase() }.toSet() + word)

    fun remove(word: String) = change(state.words.filterNot { it.lowercase() == word.lowercase() }.toSet())

    /** Favourites from an imported file join the ones here; a word that's here already keeps its spelling. */
    fun merge(more: Collection<String>) = change(state.words + more.map { it.trim() }.filter { it.isNotEmpty() }
        .filter { it.lowercase() !in state.keys }.distinctBy { it.lowercase() })

    @Synchronized
    private fun change(next: Set<String>): Boolean {
        if (next == state.words) return true
        if (!preferences.edit().putStringSet(KEY, next).commit()) return false
        state = State(next)
        return true
    }

    companion object {
        /** The name of the favourites in an exported words file. */
        const val EXPORT_KEY = "favourites"
        private const val PREFERENCES = "favourite_words"
        private const val KEY = "words"
        /** The favourites everyone starts with: TitanKeys' own name and its sidekick's (#131). Built-in words too (BuiltInWords). */
        val DEFAULTS = setOf("TitanKeys", "TitanTools")
        private const val DEFAULTS_ADDED = "defaults_added"

        @Volatile
        private var instance: FavouriteWords? = null

        fun get(context: Context): FavouriteWords = instance ?: synchronized(this) {
            instance ?: FavouriteWords(context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)).also { instance = it }
        }
    }
}
