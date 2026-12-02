package com.titankeys.keyboard

import android.content.Context
import android.content.SharedPreferences

/**
 * The words made favourites in the word menu, kept in lowercase, so a favourite counts in any case. They are kept beside Blocked
 * words, and go in Back up everything, and come back from Export words' old files: see BackupActivity. See [Favourites].
 *
 * TitanKeys and TitanTools start as favourites (owner, #131), added once, on a new install or the first start after an update;
 * a user who takes one off keeps it off.
 */
class FavouriteWords private constructor(private val preferences: SharedPreferences) {
    @Volatile
    private var words: Set<String> = preferences.getStringSet(KEY, emptySet()).orEmpty().toSet()

    init {
        if (!preferences.getBoolean(DEFAULTS_ADDED, false)) {
            val next = words + DEFAULTS
            if (preferences.edit().putStringSet(KEY, next).putBoolean(DEFAULTS_ADDED, true).commit()) words = next
        }
    }

    fun contains(word: String) = word.lowercase() in words

    fun all(): Set<String> = words

    /** Each of these returns false if the change could not be kept. */
    fun add(word: String) = change(words + word.lowercase())

    fun remove(word: String) = change(words - word.lowercase())

    /** Favourites from an imported file join the ones here. */
    fun merge(more: Collection<String>) = change(words + more.map { it.trim().lowercase() }.filter { it.isNotEmpty() })

    @Synchronized
    private fun change(next: Set<String>): Boolean {
        if (next == words) return true
        if (!preferences.edit().putStringSet(KEY, next).commit()) return false
        words = next
        return true
    }

    companion object {
        /** The name of the favourites in an exported words file. */
        const val EXPORT_KEY = "favourites"
        private const val PREFERENCES = "favourite_words"
        private const val KEY = "words"
        /** The favourites everyone starts with: TitanKeys' own name and its sidekick's (#131). Built-in words too (BuiltInWords). */
        val DEFAULTS = setOf("titankeys", "titantools")
        private const val DEFAULTS_ADDED = "defaults_added"

        @Volatile
        private var instance: FavouriteWords? = null

        fun get(context: Context): FavouriteWords = instance ?: synchronized(this) {
            instance ?: FavouriteWords(context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)).also { instance = it }
        }
    }
}
