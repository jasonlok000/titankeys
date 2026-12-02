package com.titankeys.autocorrect

// Copied from Numen (GPL-3.0, https://github.com/jlo-aug/numen, commit 7b1391c), which is a modified version of Pastiera.

import kotlin.math.ln

/**
 * Picks the word most likely meant, from how likely the typed letters are as a slip of it on the
 * Titan 2 Elite's keys and how well it fits the words around it (the "noisy channel" model:
 * context x error model). Weights were fitted on real typing: physical-keyboard keystrokes (Aalto
 * 136M keystrokes) and phone typing (Aalto ITE typing dataset), held-out data checked separately.
 */
class NoisyChannel(
    /** Lowercase dictionary words within two edits of the typed word. */
    private val candidatesOf: (String) -> List<String>,
    private val isNeighborKey: (Char, Char) -> Boolean,
    private val pairCount: (first: String, second: String) -> Int,
    private val tripleCount: (first: String, second: String, third: String) -> Int,
    /** How much the next-word model's log chance counts, against the word counts above. */
    private val contextWeight: Double = CONTEXT_WEIGHT,
    /** Whether the user made a word a favourite. A favourite wins a tie: see [favouriteFirst]. */
    private val favourite: (String) -> Boolean = { false },
    /** Whether the user wants a fix only when it's clearly right: then a fix must beat the rest by more. */
    private val sure: () -> Boolean = { false },
    /**
     * The keys behind the letters, for input methods other than English ([Keys]): which key types a letter, so a neighbour is
     * found through any layout, and a letter's accented forms on its own key cost almost nothing. English's are its own.
     */
    private val keys: Keys = Keys.ENGLISH,
) {
    private fun margin() = if (sure()) SURE_MIN_MARGIN else MIN_MARGIN

    data class Pick(val word: String, val score: Double, val runnerUp: Double, val typedScore: Double)

    /** Candidates for [typed]; a real word is never swapped for a contraction ("were" -> "we're"): only the context model may, see [ApostropheContext]. */
    private fun candidates(typed: String, allowContractions: Boolean): List<String> =
        candidatesOf(typed).filter { allowContractions || '\'' !in it }

    /**
     * The best candidate for [typed] (lowercase) between [previous] / [beforePrevious] and [next]
     * (null when unknown), or null when no candidate is a likely slip.
     */
    fun pick(
        typed: String,
        previous: String?,
        beforePrevious: String?,
        next: String?,
        allowContractions: Boolean = true,
        /** The next-word model's log chance of a word after the text before it, or NaN when it is not known. */
        chance: ((String) -> Double)? = null,
    ): Pick? {
        // Texting shorthand has no vowels ("lmk", "smh") and is never a slip. English's rule: other languages have their own.
        if (keys.shorthand && typed.none { it in "aeiouy" }) return null
        val slips = candidates(typed, allowContractions)
            .asSequence()
            .filter { it != typed }
            .mapNotNull { word ->
                val cost = cost(typed, word, isNeighborKey, keys)
                if (cost > MAX_COST) null else word to cost
            }
            .toList()
        val fit = contextFit(chance, slips.map { it.first } + typed)
        val ranked = slips
            .map { (word, cost) -> word to score(word, cost, previous, beforePrevious, next) + fit(word) }
            .sortedByDescending { it.second }
        val scored = favouriteFirst(ranked).take(2)
        val (best, bestScore) = scored.firstOrNull() ?: return null
        return Pick(
            word = best,
            score = bestScore,
            runnerUp = scored.getOrNull(1)?.second ?: Double.NEGATIVE_INFINITY,
            typedScore = score(typed, 0.0, previous, beforePrevious, next) + fit(typed)
        )
    }

    /**
     * A favourite that ties with the best, within [MIN_MARGIN] of it, goes first with the best's score, and the words it tied with
     * no longer count as its runner-up: it wins the tie, so a tie that would have fixed nothing fixes it. Words further off still
     * count, so it is never fixed to where the typed letters clearly meant something else.
     */
    private fun favouriteFirst(ranked: List<Pair<String, Double>>): List<Pair<String, Double>> {
        val best = ranked.firstOrNull() ?: return ranked
        if (favourite(best.first)) return ranked
        val tied = ranked.takeWhile { best.second - it.second < MIN_MARGIN }
        val chosen = tied.firstOrNull { favourite(it.first) } ?: return ranked
        return listOf(chosen.first to best.second) + ranked.drop(tied.size)
    }

    /**
     * The next-word model's say for each of [words]: its log chance against the likeliest of them, so the best fit adds
     * nothing and the score limits keep their meaning. Nothing at all when the chances are not known yet.
     */
    private fun contextFit(chance: ((String) -> Double)?, words: List<String>): (String) -> Double {
        if (chance == null || contextWeight == 0.0) return { 0.0 }
        val chances = words.associateWith { chance(it) }
        if (chances.values.any { it.isNaN() }) return { 0.0 }
        val best = chances.values.maxOrNull() ?: return { 0.0 }
        return { word -> contextWeight * maxOf(CONTEXT_FLOOR, (chances[word] ?: best) - best) }
    }

    /**
     * A made-up word: the pick if it is a likely enough slip and clearly beats every other
     * candidate. [next] is known when the word is looked at again after the next one.
     */
    fun fixForUnknown(typed: String, previous: String?, beforePrevious: String?, next: String? = null): String? =
        pick(typed, previous, beforePrevious, next)?.let(::confidentFix)

    /** The pick's word when it's at least a likely slip, though maybe not clearly the one: for the bar, never for Space. */
    fun likelyFix(pick: Pick): String? = pick.word.takeIf { pick.score > UNKNOWN_WORD_SCORE }

    /** The pick's word when it is a confident fix for a made-up word, else null. */
    fun confidentFix(pick: Pick): String? =
        pick.word.takeIf { pick.score > UNKNOWN_WORD_SCORE && pick.score - pick.runnerUp >= margin() }

    /** A real word that may be a slip: the pick if it fits clearly better than the typed word. */
    fun fixForRealWord(
        typed: String,
        previous: String?,
        beforePrevious: String?,
        next: String,
        bias: Double = REAL_WORD_BIAS
    ): String? =
        pick(typed, previous, beforePrevious, next, allowContractions = false)?.takeIf {
            it.score - (it.typedScore + bias + if (sure()) SURE_EXTRA_BIAS else 0.0) > 0 && it.score - it.runnerUp >= margin()
        }?.word

    /**
     * An earlier fix of [typed] to [current], seen again now that [next] is known: the word to
     * switch to, if one clearly beats [current] ("ths" -> "the", then "ths is" -> "this").
     */
    fun reconsider(typed: String, current: String, previous: String?, next: String): String? {
        val pick = pick(typed, previous, null, next) ?: return null
        if (pick.word == current || pick.score <= UNKNOWN_WORD_SCORE || pick.score - pick.runnerUp < margin()) return null
        val currentScore = score(current, cost(typed, current, isNeighborKey, keys), previous, null, next)
        return pick.word.takeIf { pick.score - currentScore >= RECONSIDER_MARGIN }
    }

    private fun score(word: String, cost: Double, previous: String?, beforePrevious: String?, next: String?): Double {
        var s = -CHANNEL_WEIGHT * cost
        if (previous != null) s += PAIR_WEIGHT * ln(1.0 + pairCount(previous, word))
        if (previous != null && beforePrevious != null) s += TRIPLE_WEIGHT * ln(1.0 + tripleCount(beforePrevious, previous, word))
        if (next != null) s += NEXT_WEIGHT * ln(1.0 + pairCount(word, next))
        return s
    }

    /**
     * Which key types each letter, for the error costs: [key] gives the printed key (a to z) behind a letter, or the letter
     * itself where it has none, and [base] the letter without its accents, for the vowel rules. A letter typed for another on
     * the same key, as e for é, costs [ACCENT]. English's keys are the letters themselves, so its costs never change.
     */
    class Keys(val key: (Char) -> Char, val base: (Char) -> Char, val shorthand: Boolean) {
        companion object {
            val ENGLISH = Keys({ it }, { it }, shorthand = true)
        }
    }

    companion object {
        // Fitted on real typing; see the class comment.
        private const val CHANNEL_WEIGHT = 7.578
        private const val PAIR_WEIGHT = 0.568
        private const val TRIPLE_WEIGHT = 0.533
        private const val NEXT_WEIGHT = 0.777
        // Tuned on 816 Titan-style slips in the owner's own sentences, each also typed right: at 0.3 everyday slips fixed
        // rose from 65.6% to 69.5% and prompted from 71.4% to 78.4%, with no more wrong fixes. 0.5 and up added wrong fixes.
        const val CONTEXT_WEIGHT = 0.3
        // A word the model finds far less likely than the best is not pushed down further than this.
        private const val CONTEXT_FLOOR = -12.0
        private const val MAX_COST = 1.4
        private const val MIN_MARGIN = 2.0
        // Fix only when sure: the best must lead the next by half as much again, and a real word must lose by more to change.
        private const val SURE_MIN_MARGIN = 3.0
        private const val SURE_EXTRA_BIAS = 1.0
        private const val REAL_WORD_BIAS = 3.0
        // How much better a word must fit to replace an earlier fix.
        private const val RECONSIDER_MARGIN = 3.5
        // How likely a made-up word is meant as typed (a name or new word) rather than a slip.
        private const val UNKNOWN_WORD_SCORE = -8.0

        // Error costs (lower = likelier slip).
        private const val NEAR_KEY = 0.5
        private const val FAR_KEY = 1.2
        private const val VOWEL = 0.6
        private const val MISSED = 0.7
        private const val MISSED_DOUBLE = 0.4
        // A left-out vowel ("defalt") is likelier than a left-out consonant. From the owner's logs and the benchmark.
        private const val MISSED_VOWEL = 0.55
        // The apostrophe needs Alt on the Titan, so it is often left out.
        private const val MISSED_APOSTROPHE = 0.2
        private const val EXTRA = 0.9
        private const val EXTRA_FAT_FINGER = 0.5
        private const val EXTRA_ECHO = 0.6
        private const val SWAPPED = 0.5
        /** An accented letter typed without its accent, as e for é: the same key, so almost no slip (owner, 2026-11-17). */
        private const val ACCENT = 0.1
        private const val VOWELS = "aeiou"

        /**
         * Contractions whose form without the apostrophe nobody means ("doesnt"), so it's always fixed. "cant", "wont", "whats", "hes"
         * and "shes" are in the word lists, but in the owner's typing they were always meant with it (apostrophe study, 2026-11-11).
         * "lets", "its", "well" and the like are real words: only the words around them can tell, see [ApostropheContext].
         */
        private val UNAMBIGUOUS_CONTRACTIONS = setOf(
            "don't", "doesn't", "didn't", "isn't", "aren't", "wasn't", "weren't", "haven't", "hasn't",
            "hadn't", "couldn't", "wouldn't", "shouldn't", "mustn't", "needn't", "you're", "they're",
            "you've", "we've", "they've", "you'll", "they'll", "it'll", "that'll", "you'd", "they'd",
            "that's", "what's", "there's", "here's", "who's", "where's", "i'm", "i've",
            "can't", "won't", "he's", "she's", "he'd", "who'd", "who'll"
        )

        fun isUnambiguousContraction(word: String): Boolean = word in UNAMBIGUOUS_CONTRACTIONS

        fun unambiguousContractions(): Set<String> = UNAMBIGUOUS_CONTRACTIONS

        private val BARE_CONTRACTIONS = UNAMBIGUOUS_CONTRACTIONS.map { it.replace("'", "") }.toSet()

        /**
         * [word], in any case, is one of the contractions above typed without its apostrophe ("im", "dont"): always fixed, so it's
         * never learned or kept as the user's own word, and a Cantonese syllable spelled the same doesn't keep it as typed (#105).
         */
        @JvmStatic
        fun isBareContraction(word: String): Boolean = word.lowercase() in BARE_CONTRACTIONS

        /** Weighted edit cost of [typed] against [word]: how unlikely a slip it is. */
        internal fun cost(typed: String, word: String, isNeighborKey: (Char, Char) -> Boolean, keys: Keys = Keys.ENGLISH): Double {
            val key = keys.key
            val base = keys.base
            val t = typed
            val w = word
            var twoBack = DoubleArray(w.length + 1)
            var previous = DoubleArray(w.length + 1)
            for (j in 1..w.length) previous[j] = previous[j - 1] + if (w[j - 1] == '\'') MISSED_APOSTROPHE else MISSED
            var current = DoubleArray(w.length + 1)
            for (i in 1..t.length) {
                val letter = t[i - 1]
                val before = t.getOrNull(i - 2)
                val after = t.getOrNull(i)
                val fatFinger = (before != null && (before == letter || isNeighborKey(key(letter), key(before)))) ||
                    (after != null && (after == letter || isNeighborKey(key(letter), key(after))))
                // A vowel typed again just after itself in the word ("receieve") is a common slip too.
                val echo = base(letter) in VOWELS && (t.getOrNull(i - 3) == letter || t.getOrNull(i + 1) == letter)
                val extra = if (fatFinger) EXTRA_FAT_FINGER else if (echo) EXTRA_ECHO else EXTRA
                current[0] = previous[0] + EXTRA
                for (j in 1..w.length) {
                    val target = w[j - 1]
                    val substitution = when {
                        letter == target -> 0.0
                        key(letter) == key(target) -> ACCENT
                        isNeighborKey(key(letter), key(target)) -> NEAR_KEY
                        base(letter) in VOWELS && base(target) in VOWELS -> VOWEL
                        else -> FAR_KEY
                    }
                    val missed = when {
                        w[j - 1] == '\'' -> MISSED_APOSTROPHE
                        j > 1 && w[j - 1] == w[j - 2] -> MISSED_DOUBLE
                        base(target) in VOWELS -> MISSED_VOWEL
                        else -> MISSED
                    }
                    var c = minOf(previous[j] + extra, current[j - 1] + missed, previous[j - 1] + substitution)
                    if (i > 1 && j > 1 && letter == w[j - 2] && before == target && letter != target) {
                        c = minOf(c, twoBack[j - 2] + SWAPPED)
                    }
                    current[j] = c
                }
                val recycled = twoBack
                twoBack = previous
                previous = current
                current = recycled
            }
            return previous[w.length]
        }
    }
}
