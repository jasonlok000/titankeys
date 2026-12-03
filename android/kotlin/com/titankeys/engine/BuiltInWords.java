package com.titankeys.engine;

import java.util.Map;

/**
 * Words that TitanKeys knows from the start, though the word lists do not have them, such as its own name and TitanTools.
 * Swipes and typing find them with learning on or off, and they keep their spelling. They also start as favourites: see
 * FavouriteWords.
 */
public final class BuiltInWords {
    /** Each word in lowercase, with its spelling. */
    public static final Map<String, String> SPELLINGS = Map.of(
            "titankeys", "TitanKeys",
            "titantools", "TitanTools");
    /** How common the words are, from 0 to 255: enough for a swipe to find them, not so much that they push out usual words. */
    public static final float FREQUENCY = 120f;

    /** The spelling of a built-in word in lowercase, or null for any other word. */
    public static String spelling(String word) { return SPELLINGS.get(word); }

    private BuiltInWords() {}
}
