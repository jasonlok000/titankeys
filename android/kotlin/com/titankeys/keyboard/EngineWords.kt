package com.titankeys.keyboard

import com.titankeys.connected.Contributions
import com.titankeys.engine.Swipe
import com.titankeys.engine.SwipeTyping
import com.titankeys.engine.TypedPredictions
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [Words] backed by the FUTO swipe engine and its learned habits. A [favourite] word comes first among the swipe's candidates and a
 * typed word's completions, as far as [Favourites.REACH]: see [Favourites]. A favourite in its own spelling ([exact]) beats its
 * case-only twin (#136).
 */
class EngineWords(private val typing: SwipeTyping, private val favourite: (String) -> Boolean = { false },
                  private val exact: (String) -> Boolean = { false }) : Words {
    override fun allowed(word: String) = typing.wordAllowed(word)
    override fun fixAllowed(typed: String, fix: String) = typing.fixAllowed(typed, fix)
    override fun known(word: String) = typing.knownWord(word)
    override fun sentenceStarts(): List<String> = typing.sentenceStarts()

    /** What the engine needs to learn from a recognised swipe later. */
    private class Learning(val prediction: SwipeTyping.Prediction, val generation: Long)

    override fun recognise(swipe: Swipe, context: String, personalise: Boolean, result: (Words.Recognition) -> Unit) {
        val generation = typing.learningGeneration()
        typing.recognise(swipe, context, personalise, object : SwipeTyping.Callback {
            override fun result(words: Array<String>, elapsed: Long, error: String?) =
                result(Words.Recognition(Favourites.first(words.toList(), favourite, exact), null))

            override fun result(words: Array<String>, elapsed: Long, error: String?, prediction: SwipeTyping.Prediction) =
                result(Words.Recognition(Favourites.first(words.toList(), favourite, exact),
                    if (personalise) Learning(prediction, generation) else null, prediction))
        })
    }

    override fun complete(before: String, cancelled: AtomicBoolean, sentenceCapitalisation: Boolean, result: (List<String>) -> Unit) {
        // Only the completions of a word being typed are similar words. The next words after a space are not.
        val inWord = TypedPredictions.prefix(before).isNotEmpty()
        typing.complete(before, cancelled, sentenceCapitalisation) { words, _, _ ->
            if (!cancelled.get()) result(if (inWord) Favourites.first(words.toList(), favourite, exact) else words.toList())
        }
    }

    override fun prepare(text: String, cancelled: AtomicBoolean) = typing.prepare(text, cancelled)

    override fun lookAlike(context: String, word: String, next: String, result: (String?) -> Unit) =
        typing.lookAlike(context, word, next) { result(it) }

    override fun background(work: () -> String?, result: (String?) -> Unit) = typing.background({ work() }) { result(it) }

    override fun typed(word: String, rememberCase: Boolean) = typing.typed(word, typing.learningGeneration(), rememberCase)
    override fun untyped(word: String) = typing.untyped(word, typing.learningGeneration())

    override fun keptPair(previous: String?, next: String) = typing.keptPair(previous, next)

    override fun chosen(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) {
        val learning = recognition.token as? Learning ?: return
        typing.confirm(swipe, context, word, learning.generation, learning.prediction, true)
        Contributions.record(typing, swipe, word, "chosen", learning.prediction)
    }

    override fun corrected(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) {
        val learning = recognition.token as? Learning ?: return
        typing.confirm(swipe, context, word, learning.generation, learning.prediction, false)
        Contributions.record(typing, swipe, word, "corrected", learning.prediction)
    }

    override fun kept(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) {
        val learning = recognition.token as? Learning ?: return
        typing.retained(swipe, context, word, learning.generation, learning.prediction)
        Contributions.record(typing, swipe, word, "kept", learning.prediction)
    }

    /** The last word in a field: shared if the user agreed, but not learned, as the keyboard never learned it before. */
    override fun keptAtEnd(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) {
        val learning = recognition.token as? Learning ?: return
        Contributions.record(typing, swipe, word, "kept", learning.prediction)
    }
}
