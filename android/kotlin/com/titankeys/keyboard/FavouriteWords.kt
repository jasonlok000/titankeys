package com.titankeys.keyboard

import android.content.Context
import android.content.SharedPreferences
import com.titankeys.engine.BuiltInWords

/**
 * The words made favourites in the word menu, kept in lowercase, so a favourite counts in any case. They are kept beside Blocked
 * words, and go in Back up everything, and come back from Export words' old files: see BackupActivity. Built-in product words
 * (TitanKeys, TitanTools) start as favourites (owner, #131). See [Favourites].
 */
class FavouriteWords private constructor(private val preferences: SharedPreferences) {
    @Volatile
    private var words: Set<String> = preferences.getStringSet(KEY, emptySet()).orEmpty().toSet()

    init {
        offerBuiltIns()
    }

    fun contains(word: String) = word.lowercase() in words

    fun all(): Set<String> = words

    /** Each of these returns false if the change could not be kept. */
    fun add(word: String) = change(words + word.lowercase())

    fun remove(word: String) = change(words - word.lowercase())

    /** Favourites from an imported file join the ones here. */
    fun merge(more: Collection<String>) = change(words + more.map { it.trim().lowercase() }.filter { it.isNotEmpty() })

    /**
     * Puts each built-in product word on Favourites the first time TitanKeys offers it. A later unfavourite sticks: [OFFERED]
     * remembers which built-ins were already offered, so an update that adds TitanTools does not put TitanKeys back.
     */
    @Synchronized
    private fun offerBuiltIns() {
        val offered = preferences.getStringSet(OFFERED, emptySet()).orEmpty().toSet()
        val fresh = Favourites.freshBuiltIns(offered, BuiltInWords.SPELLINGS.keys)
        if (fresh.isEmpty()) return
        val nextWords = words + fresh
        val nextOffered = offered + fresh
        val edit = preferences.edit().putStringSet(OFFERED, nextOffered)
        if (nextWords != words) edit.putStringSet(KEY, nextWords)
        if (!edit.commit()) return
        words = nextWords
    }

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
        /** Which built-in product words were already offered as favourites: see [offerBuiltIns]. */
        private const val OFFERED = "offered_builtins"

        @Volatile
        private var instance: FavouriteWords? = null

        fun get(context: Context): FavouriteWords = instance ?: synchronized(this) {
            instance ?: FavouriteWords(context.applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)).also { instance = it }
        }
    }
}
