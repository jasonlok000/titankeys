package com.titankeys.keyboard

/**
 * Favourite words (owner, 2026-11-12). A word made a favourite in its menu comes first among similar words, so it wins ties in
 * suggestions, swipe candidates and autocorrect. This is the part that needs no phone: the store is [FavouriteWords].
 */
object Favourites {
    /** How far down a list of similar words a favourite still counts as tied with the first: the bar shows three. */
    const val REACH = 3

    /**
     * [words] with the first favourite among the top [REACH] moved to the front, unless the first is a favourite already. A
     * favourite counts in any case ([favourite]); its own spelling ([exact]) beats a case-only twin (#136: "May" favourited
     * puts "May" before "may", and a first "may" doesn't block it).
     */
    fun first(words: List<String>, favourite: (String) -> Boolean, exact: (String) -> Boolean = { false }): List<String> {
        if (words.size < 2 || exact(words[0])) return words
        val reach = 1 until minOf(REACH, words.size)
        val index = if (favourite(words[0])) {
            reach.firstOrNull { exact(words[it]) && words[it].lowercase() == words[0].lowercase() } ?: return words
        } else {
            reach.firstOrNull { exact(words[it]) } ?: reach.firstOrNull { favourite(words[it]) } ?: return words
        }
        return listOf(words[index]) + words.filterIndexed { other, _ -> other != index }
    }
}
