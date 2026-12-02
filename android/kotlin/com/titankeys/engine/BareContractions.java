package com.titankeys.engine;

import java.util.Locale;
import java.util.Set;

/**
 * Contractions typed without their apostrophe that autocorrect always fixes ("im" to "I'm", "dont" to "don't"): typing never learns
 * them, so one can't become the user's own word and stop its fix (#105). The same list as autocorrect's always-fixed contractions
 * (NoisyChannel's), here for the engine, which builds without autocorrect; the autocorrect checks keep the two the same.
 */
public final class BareContractions {
    public static final Set<String> ALL = Set.of(
        "dont", "doesnt", "didnt", "isnt", "arent", "wasnt", "werent", "havent", "hasnt",
        "hadnt", "couldnt", "wouldnt", "shouldnt", "mustnt", "neednt", "youre", "theyre",
        "youve", "weve", "theyve", "youll", "theyll", "itll", "thatll", "youd", "theyd",
        "thats", "whats", "theres", "heres", "whos", "wheres", "im", "ive",
        "cant", "wont", "hes", "shes", "hed", "whod", "wholl");

    /** Whether [word], in any case, is one of them. */
    public static boolean contains(String word) { return word != null && ALL.contains(word.toLowerCase(Locale.ROOT)); }

    private BareContractions() {}
}
