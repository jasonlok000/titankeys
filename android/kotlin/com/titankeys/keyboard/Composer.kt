package com.titankeys.keyboard

import com.titankeys.autocorrect.ApostropheContext
import com.titankeys.autocorrect.Autocorrect
import com.titankeys.autocorrect.EndedWord
import com.titankeys.autocorrect.FixKind
import com.titankeys.autocorrect.TypedCorrector
import com.titankeys.engine.KeptWords
import com.titankeys.engine.Swipe
import com.titankeys.engine.SwipeTyping
import com.titankeys.engine.TypedPredictions
import com.titankeys.engine.TypedWords
import com.titankeys.engine.WordCase
import java.util.concurrent.atomic.AtomicBoolean

/** The text around the cursor, and the edits the keyboard makes there. */
interface Editor {
    /**
     * Which field the text is in: the app's connection to it, its app and its field id. The connection is held weakly (#85):
     * the keyboard runs in the same process as TitanKeys' own screens, where a connection holds its text box and so the whole
     * screen, and the last field's identity stays here until the next field starts. A connection that's gone is no field.
     */
    class Identity(connection: Any, val packageName: String?, val fieldId: Int) {
        private val held = java.lang.ref.WeakReference(connection)

        /** The connection, or null once nothing else holds it. */
        val connection: Any? get() = held.get()

        /** The same field, still open: the same live connection, app and field id. */
        fun same(other: Identity): Boolean {
            val mine = connection ?: return false
            return mine === other.connection && packageName == other.packageName && fieldId == other.fieldId
        }
    }
    data class State(val before: String, val after: String, val selectionStart: Int, val selectionEnd: Int)
    enum class Enter { Newline, Next, Previous, Action, Rejected }

    fun identity(): Identity?
    /** A bounded query acknowledged by fresh selection metadata from the app. Null means unverified. */
    fun state(result: (State?) -> Unit)
    /** Null means that the editor cannot supply this text, rather than an empty field. */
    fun before(): String?
    fun after(): String?
    /** Deletes around the cursor, then types over any selection. False may include a partial edit. */
    fun replace(count: Int, text: String, after: Int = 0): Boolean
    /** Characters deleted before the selection; null means that the resulting edit is unverified. */
    fun delete(word: Boolean, selectionStart: Int, selectionEnd: Int): Int?
    fun enter(press: EnterKey.Press): Enter

    companion object {
        const val CONTEXT_LENGTH = 2048
    }
}

/** The word engine: swipe recognition, completions and learning. */
interface Words {
    /** [margin] is how far the best word leads the next one. A larger margin means the swipe was read more clearly. */
    class Recognition(val words: List<String>, val token: Any?, val prediction: SwipeTyping.Prediction? = null,
                      val margin: Float? = prediction?.margin())

    fun recognise(swipe: Swipe, context: String, personalise: Boolean, result: (Recognition) -> Unit)
    fun complete(before: String, cancelled: AtomicBoolean, sentenceCapitalisation: Boolean, result: (List<String>) -> Unit)
    /** The start of the word being typed at the end of [before], which a picked suggestion replaces. */
    fun prefix(before: String): String = TypedPredictions.prefix(before)
    fun prepare(text: String, cancelled: AtomicBoolean)
    fun lookAlike(context: String, word: String, next: String, result: (String?) -> Unit)
    fun allowed(word: String): Boolean
    /** Whether autocorrect may change the letters [typed] to [fix]. Holding a fix on the strip refuses it. */
    fun fixAllowed(typed: String, fix: String): Boolean = true
    fun known(word: String): Boolean
    /** The commonest ways to start a sentence, best first. It answers at once, and is empty until the word lists have loaded. */
    fun sentenceStarts(): List<String> = emptyList()
    fun typed(word: String, rememberCase: Boolean = true)
    /** Takes back the last [typed] use, because the user deleted that word. */
    fun untyped(word: String)
    /** The user kept [next] after [previous]. [previous] is null if [next] starts a sentence. */
    fun keptPair(previous: String?, next: String)
    fun chosen(swipe: Swipe, context: String, recognition: Recognition, word: String)
    fun corrected(swipe: Swipe, context: String, recognition: Recognition, word: String)
    fun kept(swipe: Swipe, context: String, recognition: Recognition, word: String)
    /**
     * The user left the field with this swiped word still there as it was typed, the last word, which [kept] never hears
     * about. Only data sharing listens: the keyboard learns nothing from it, as before.
     */
    fun keptAtEnd(swipe: Swipe, context: String, recognition: Recognition, word: String) = Unit
    /** Runs [work], which may take a while, away from the keyboard's thread when it can, and hands its answer back on that thread. */
    fun background(work: () -> String?, result: (String?) -> Unit) = result(work())
}

/** Told what the keyboard does to the text, only while the raw input log records the field. */
interface EditLog {
    fun recognised(recognition: Words.Recognition, resumed: Boolean)
    /** [deleted] is -1 if the editor can't say how much it deleted. */
    fun edited(cause: EditCause, deleted: Int, inserted: String, deletedAfter: Int, accepted: Boolean)
    fun picked(index: Int, word: String, offered: List<String>)
}

/** Turns taps, swipes and keys into edits and suggestions for one text field. */
class Composer(
    private val editor: Editor,
    private val words: Words,
    private val later: (Long, () -> Unit) -> Unit,
    private val externalChange: () -> Unit,
    private val autoCapitalise: () -> Boolean,
    private val showWords: (List<String>) -> Unit,
) {
    private data class Selection(val start: Int, val end: Int)
    private data class Snapshot(val before: String?, val after: String?, val selection: Selection, val selected: Boolean) {
        val available get() = before != null && after != null
        val knownSelection get() = selection.start >= 0 && selection.end >= 0
    }

    /** The centre word and, for a tracked word, the correction decision shown for this editor snapshot. */
    private data class SpaceChoice(val text: String, val typed: String? = null, val fix: TypedCorrector.Fix? = null)

    private sealed interface Composition {
        val alternatives: List<String>

        data object None : Composition {
            override val alternatives = emptyList<String>()
        }

        data class Swiped(
            val word: String,
            val leadingSpace: String,
            val trailingSpace: Boolean,
            val swipe: Swipe,
            val context: String,
            val recognition: Words.Recognition,
            val endedAt: Long,
            /** The contact size as the swipe ended, from [endContact]: NaN when it isn't known. */
            val endContact: Float,
            val continuable: Boolean,
            val snapshot: Snapshot,
            val chosen: Boolean,
            override val alternatives: List<String>,
            /** Shift, Caps or a sentence start gave the word its first capital, so a piece joined to it keeps it (#132). */
            val capitalised: Boolean = false,
        ) : Composition {
            val tail get() = word + if (trailingSpace) " " else ""
            val inserted get() = leadingSpace + tail
            var finalised = false
        }

        class Typed(val prefix: String, val trailingSpace: Boolean, val snapshot: Snapshot,
                    override val alternatives: List<String>, val space: SpaceChoice? = null) : Composition

        /** Popular sentence starts, which stand in when there is nothing better to show. */
        class Starts(val snapshot: Snapshot, override val alternatives: List<String>) : Composition

        /** Snippets or emoji for the code that ends the text in [snapshot]. See [Expansions]. */
        class Expanding(val snapshot: Snapshot, val choices: List<Expansions.Choice>) : Composition {
            override val alternatives = choices.map { it.label }
        }

        /** The cursor is in an earlier swiped word, [before] and [after] letters from its ends. */
        data class Recalled(val word: Remembered, val before: Int, val after: Int, val snapshot: Snapshot) : Composition {
            override val alternatives get() = word.alternatives
        }
    }

    /** A swiped word still in the field, with the suggestions it offered. [start] follows the keyboard's own edits. */
    private data class Remembered(val start: Int, val word: String, val alternatives: List<String>, val swipe: Swipe,
                                  val context: String, val recognition: Words.Recognition) {
        val end get() = start + word.length
    }

    private sealed interface PendingInput
    private data class PendingSwipe(val swipe: Swipe, val startedAt: Long, val endedAt: Long, val metaState: Int,
                                    val endContact: Float) : PendingInput
    private class PendingText(var text: String, val letterTap: Boolean, val autoCapital: Boolean) : PendingInput
    private class PendingEdit(val action: () -> Unit, val transferable: Boolean = false, val leaves: Boolean = false) : PendingInput
    private class FullStop(val time: Long, val snapshot: Snapshot) {
        /**
         * The second Space comes where the first left the cursor: the same text before it, ending in the first Space, with nothing
         * selected. The text decides, not the whole snapshot: an app's read-back after the first Space (to learn or check the word)
         * can go unanswered or come back with a cursor report still on its way, and that once cost the full stop in Gmail, after
         * every freshly typed or fixed word (#213).
         */
        fun matches(anchor: Snapshot) = anchor == snapshot ||
            !anchor.selected && anchor.before != null && anchor.before == snapshot.before && anchor.before.endsWith(" ")
    }
    /**
     * One Backspace puts [restored] back in place of [replaced], which ends the text in [snapshot]. [spacing] marks the spaces
     * that went in after a mark, which Backspace takes out again. [unspaced] marks a typed space that Space moved from before a
     * mark to after it, which Backspace puts back as typed ([MovableMark]).
     */
    private class Undo(val replaced: String, val restored: String, val word: String, val keptAsTyped: Boolean, val snapshot: Snapshot,
                       val expansion: Boolean = false, val spacing: Boolean = false, val unspaced: Boolean = false)
    /**
     * [spaces] went in after [mark] when the letter after it was typed. [at] is where the mark ends. The letter was typed as
     * [typed] and went in as [put], with any capital. [corrected] is the fix of the word before the mark, if it had one.
     */
    private class Spaced(val at: Int, val mark: Char, val spaces: String, val typed: String, val put: String, val corrected: Undo?)
    /** The last letter a key typed, in [text], and what typing it changed. Holding the key can still replace it. */
    private class TypedKey(val text: String, val after: Snapshot, val automaticSpace: Snapshot?, val fullStop: FullStop?, val undo: Undo?)
    /** Whether autocorrect changed the text when a typed word ended, and which word to learn now. */
    private class Ended(val changed: Boolean, val learn: String?)
    private class Barrier(val identity: Editor.Identity, val navigation: Boolean = false, val command: Boolean = false,
                          val leaves: Boolean = false) {
        var reportedSelection: Selection? = null
    }

    private var field = Field.None
    private var composition: Composition = Composition.None
    private var epoch = 0
    private var selection = Selection(-1, -1)
    private var selectionConfirmed = false
    private val expectedSelections = ArrayDeque<Selection>()
    private val pendingInput = ArrayDeque<PendingInput>()
    private var recognising = false
    private var executingQueued = false
    private var draining = false
    private var drainScheduled = false
    private var drainTicket = 0
    private var barrier: Barrier? = null
    private var identity: Editor.Identity? = null
    private var recognitionSnapshot: Snapshot? = null
    private var completion: AtomicBoolean? = null
    private var completionSnapshot: Snapshot? = null
    private var editSnapshot: Snapshot? = null
    private var automaticSpace: Snapshot? = null
    private var fullStop: FullStop? = null
    /** The text just after a typed mark, whose next letter may bring a space. */
    private var typedMark: Snapshot? = null
    /** The spaces that went in after the last mark, while the word after them is typed. */
    private var spaced: Spaced? = null
    private val manualWord = TypedWords()
    private val keptWords = KeptWords { previous, next -> words.keptPair(previous, next) }
    private var correcting: Composition.Swiped? = null
    private var awaitingNextWord: Composition.Swiped? = null
    private var lookAlikeChangedAt = -1
    private val remembered = ArrayList<Remembered>()
    private var rememberedField: Pair<String?, Int>? = null
    private var undo: Undo? = null
    /** The text up to a mark that took the place of the space before it, so that a snippet or a shortcode can still start there. */
    private var markAfterSpace: String? = null
    /**
     * A mark typed straight after a typed space, as in "like :", with [before] the text up to the mark and [end] where the mark
     * ends. Nothing changes as the mark is typed: the next Space, straight after it or after the word typed against it, moves the
     * space behind the mark ("like : " to "like: ", "like :this " to "like: this "), as autocorrect fixes a word on Space, and
     * Backspace straight after undoes it (owner, 2026-12-02).
     */
    private class MovableMark(val before: String, val end: Int)
    private var movableMark: MovableMark? = null
    /**
     * Backspace put a space before a mark back as typed: a space typed before a mark then stays, in this box until its message is
     * sent (owner, 2026-12-02: fixed like an autocorrection that can be undone).
     */
    private var spaceBeforeMarkKept = false
    private var typedKey: TypedKey? = null
    /** The last typed word to end, until the word after it has ended too. */
    private var endedWord: EndedWord? = null
    /** A typed word waiting for a swipe that may still continue, because the swiped word decides whether to change it. */
    private var endedBeforeSwipe: EndedWord? = null
    /** A word that Backspace put back, until the next word shows whether the user kept it. */
    private var restoredWord: String? = null
    /** A typed or swiped word that only the words after it can give its apostrophe ("its" for "it's"), from [start] in the field. */
    private class ApostropheTarget(val word: String, var start: Int, var context: String, var whole: Boolean) {
        /** The model is working on this word now. */
        var asking = false
        /** How many times the words after it changed before its answer could go in (#105). */
        var late = 0
        /** The model's answer, kept until the text allows it to go in ([checkApostrophes]). */
        var answer: ApostropheAnswer? = null
        /** An answer asked for while the last word after it was still being typed, as if a space ended it there ([askAhead]). */
        var ahead: ApostropheAnswer? = null
        /** The words after it that [ahead]'s answer is on its way for, or null. */
        var aheadFor: String? = null
        /**
         * The latest ask's number. Each ask takes the next one, and an ask a newer one replaced before the engine got to it doesn't
         * run the model, nor does its answer count: the latest ask wins (owner's phone, 2026-12-03: five asks for one word).
         */
        @Volatile var asks = 0
        /** Its box restarted its input while it waited: it may be found again by its word alone ([relocate]). */
        var restarted = false
        /** When it began to wait, for [fixStage]'s timings (milliseconds). */
        val since = System.nanoTime() / 1_000_000
    }
    /** The model's [fixed] form for a waiting word, or null to keep it, asked with the words [after] it. */
    private class ApostropheAnswer(val after: String, val fixed: String?)
    /** Waiting words decided or let go, by the text before them and the word, so [catchUpApostrophes] doesn't ask again. */
    private val decidedTargets = ArrayDeque<String>()
    /** An edit went to an app whose text hadn't changed yet when it was read back (Compose): looked at again once it has. */
    private var appBehind = false
    /** Typed and swiped words waiting for the words after them, oldest first. */
    private val apostropheTargets = ArrayList<ApostropheTarget>()
    /** An unknown typed word. The next word can still change it, so it is learned after that. */
    private var heldWord: String? = null
    /** The typed word that was just learned or held, which ends at [end]. Deleting into it takes that back. */
    private class Learned(val word: String, val end: Int, val snapshot: Snapshot, val held: Boolean)
    private var lastLearned: Learned? = null
    /** The bar holds nothing, or words that came from no text, so new starts can go up without waiting for the models. */
    private var barIdle = true
    /** The words on the bar were for text in the field. Once the field is empty they are out of date. */
    private var barForText = false
    /** Words held on the strip to forget, in lower case. The bar leaves them out while their Undo shows. */
    private val hidden = mutableSetOf<String>()
    /** Which of the composition's alternatives each place on the bar shows, since hidden and blocked words leave gaps. */
    private var shownAlternatives = emptyList<Int>()

    var liftOffMillis = 0
    /** Two quick spaces type a full stop, and punctuation typed after a space moves in front of that space. */
    var autoPunctuation: () -> Boolean = { true }
    /** How many spaces go in after a typed . ? or ! once a letter follows it: 0, 1 or 2. */
    var sentenceSpaces: () -> Int = { 1 }
    /** What a quick second Space types in place of the first: the input method's full stop ([InputMethod.Rules.fullStop]). */
    var fullStopMark: () -> String = { ". " }
    /** A space goes in after a typed , ; or : once a letter follows it. */
    var commaSpace: () -> Boolean = { true }
    /** The marks that take a no-break space before or after them in the language typing now (French, [MarkSpacing], #154). */
    var noBreakMarks: () -> MarkSpacing.Marks = { MarkSpacing.Marks.NONE }
    /**
     * Capital letter to start a sentence is on. A letter that brings its spaces after a full stop gets its capital here,
     * since the automatic Shift can't turn on before those spaces are in.
     */
    var sentenceCapitals: () -> Boolean = { false }
    /** Told the whole path behind each recognised word, including any pieces joined to it. */
    var onStroke: ((Swipe) -> Unit)? = null
    /** Told when a word changes by itself, unless that lands as a swipe ends, where a vibration would run into the swipe's own. */
    var onAutocorrect: (() -> Unit)? = null
    /** Counts for the on-device support card, independent of Sharing. */
    var onWordTyped: () -> Unit = {}
    var onSwipeTyped: () -> Unit = {}
    var onAutomaticCapital: () -> Unit = {}
    /**
     * Told how a typed word ended, from [typed] to [word], for the guide, which waits for a real fix: the same word twice when
     * nothing was fixed.
     */
    var onFixed: ((typed: String, word: String) -> Unit)? = null
    /** Told when an automatic change is undone and the typed word is back. */
    var onRestored: (() -> Unit)? = null
    /** Told when a :name: becomes its emoji, or a snippet's shortcut its text. */
    var onExpanded: (() -> Unit)? = null
    /**
     * Sharing's daily totals (#96, docs/analytics.md): told the key of a count, as "autocorrect.made" or "swipe.kept.5-7". Only
     * in fields that allow learning, so never in password, email, web address or private fields. Never a word.
     */
    var count: (String) -> Unit = {}
    /** How long a swipe took from the finger lifting to its word going in, for Sharing's speed bands. Same fields as [count]. */
    var swipeRead: (millis: Long) -> Unit = {}
    /** A swipe that started at [startedAt] recognised no word (#179), in any field: the keyboard decides what to log and count. */
    var unrecognised: (startedAt: Long) -> Unit = {}
    /** The clock of the swipes' times (SystemClock.uptimeMillis), or null where there is none. */
    var uptime: (() -> Long)? = null
    /** The recognitions of the last swipe that was joined to the one before, and of the last one kept apart at a quick touch. */
    private var joinedReading: Words.Recognition? = null
    private var keptApartReading: Words.Recognition? = null
    /**
     * A wrong word for the right one, when the next swipe should come out wrong on purpose, which only the interactive guide asks
     * for, or null. See [GuideHooks].
     */
    var nearMiss: (String) -> String? = { null }
    /** In the guide's first slide, any typed word becomes the guide's word, however far off it is. */
    var forceFix: () -> Boolean = { false }
    /**
     * The interactive guide's word for a word that starts after this text, or null outside the guide. A word that comes out
     * different gets the guide's word on the strip, so that one touch puts it right. See [GuideHooks].
     */
    var intended: (String) -> String? = { null }
    /** Told where the guide's word went among a swipe's choices, as they rank, so that the guide can point at it. */
    var guidePlaced: (place: Int, word: String) -> Unit = { _, _ -> }
    /** Whether a kind of fix is on, in Settings > What gets fixed. "i" uses it even before autocorrect's word data loads. */
    var fixOn: (FixKind) -> Boolean = { true }
    /** Only the keyboard sets this, so replaying a recording never adds to the raw input log. */
    var log: EditLog? = null
    /**
     * TitanKeys Debug only: told why a typed word that wants an apostrophe ("im", "ill") kept it missing, or why a word wasn't
     * followed so nothing could fix it, so the next "sometimes" report names its cause (#105, #143). Lines hold the word.
     */
    var fixLog: ((String) -> Unit)? = null
    /**
     * Release-safe diagnostics for waiting apostrophe words (owner, 2026-12-02: logcat tag TitanKeysFix in every build): one line
     * per stage, with the word's length only, never text.
     */
    var fixStages: ((String) -> Unit)? = null

    private fun fixStage(stage: String, target: ApostropheTarget?, reason: String? = null, lag: Boolean = false, extra: String = "") {
        val log = fixStages ?: return
        val now = System.nanoTime() / 1_000_000
        val since = target?.let { " ms=${now - it.since}" }.orEmpty()
        // How long after the last word ended, by the swipe's lift or the key that ended it: the lag the user sees.
        val after = if (lag && wordEndedAt != null) " lag=${now - wordEndedAt!!} from=$wordEndedBy" else ""
        log("$stage${target?.let { " len=${it.word.length}" }.orEmpty()}$since$after${reason?.let { " reason=$it" }.orEmpty()}$extra")
    }

    /** When the last word ended ([fixStage]'s clock), and by what: "lift" for a swipe's lift, "key" for a Space or a mark. */
    private var wordEndedAt: Long? = null
    private var wordEndedBy = ""

    private fun wordEnded(at: Long, by: String) {
        wordEndedAt = at
        wordEndedBy = by
    }
    /** Only the keyboard sets this, and only while the setting is on, so replaying a recording never changes a word. */
    var autocorrect: Autocorrect? = null
    /**
     * Set only while Fix typos is off and Spell out shorthand is on: its word data spells out shorthand and does nothing else, as
     * Spell out shorthand is its own setting (bug hunt #13).
     */
    var shorthandOnly: Autocorrect? = null
    /** Snippets and emoji shortcodes, or null when there are none. */
    var expansions: Expansions? = null
    /**
     * The text up to and including an "i" whose capital Backspace took back. That one "i" stays as typed, but the next one gets
     * its capital again: a chat app keeps one field for a whole conversation, so taking the capital back for good would take it
     * from every later "i" there (owner, 2026-11-12).
     */
    private var lowercaseI: String? = null

    /** A browser may remove a picked word's separator and select an inline suffix. That occurrence is already settled. */
    private data class PickedAddress(val owner: Editor.Identity, val before: String, val after: String,
                                     val start: Int, val end: Int)
    private var pickedAddress: PickedAddress? = null
    private val addressField get() = this.field.words && this.field.suggestions && !this.field.fullStops

    private fun settledAddress(anchor: Snapshot): Boolean {
        val picked = pickedAddress ?: return false
        val before = anchor.before
        val start = minOf(anchor.selection.start, anchor.selection.end)
        val end = maxOf(anchor.selection.start, anchor.selection.end)
        if (sameIdentity(picked.owner, editor.identity()) && anchor.after == picked.after && before != null) {
            // The separator is still present: normal next-word prediction may proceed.
            if (!anchor.selected && start == picked.end + 1 && before == (picked.before + " ").takeLast(Editor.CONTEXT_LENGTH)) return false
            // A late selection report may still count the separator Chrome just removed.
            if (!anchor.selected && start in picked.end..picked.end + 1 && before == picked.before) return true
            // Keep the settled occurrence while Chromium highlights its suffix or its appended inline completion.
            if (anchor.selected && start > picked.start && start <= picked.end && end >= picked.end &&
                before.endsWith(picked.before.dropLast(picked.end - start))) return true
        }
        pickedAddress = null
        return false
    }

    val hasPendingInput get() = recognising || barrier != null || drainScheduled || pendingInput.isNotEmpty()
    private var afterInput: (() -> Unit)? = null

    /** Let the IME read the resulting editor state before interpreting the next input it has queued. */
    internal fun whenInputIdle(action: () -> Unit) {
        if (hasPendingInput) afterInput = action else action()
    }

    private fun notifyInputIdle() {
        if (hasPendingInput) return
        val action = afterInput ?: return
        afterInput = null
        later(0, action)
    }
    /** Whether a touch arriving now could still join the last swipe. A recognition in progress may yet allow it. */
    val canContinueSwipe get() = liftOffMillis > 0 && (hasPendingInput || (composition as? Composition.Swiped)?.continuable == true)
    val awaitingDestination get() = barrier?.navigation == true
    /** Focus may be moving to another field that Android has not reported yet, so input now may belong to that field. */
    val mayLeaveField get() = barrier?.leaves == true || pendingInput.any { it is PendingEdit && it.leaves }

    fun start(field: Field, selectionStart: Int, selectionEnd: Int) {
        keptWords.settle()
        val next = editor.identity()
        if (!sameIdentity(pickedAddress?.owner, next) || !field.words || !field.suggestions || field.fullStops) pickedAddress = null
        val transition = barrier
        val carries = transition?.navigation == true && next != null
            && !next.packageName.isNullOrEmpty() && next.packageName == transition.identity.packageName
            && (next.connection !== transition.identity.connection || next.fieldId != transition.identity.fieldId)
        val carried = if (carries) pendingInput.takeWhile {
            it is PendingText || it is PendingEdit && it.transferable
        } else emptyList()
        this.field = field
        // A word forgotten in the field before is gone from the engine by now, or Settings has given it back.
        hidden.clear()
        selection = Selection(selectionStart, selectionEnd)
        selectionConfirmed = selectionStart >= 0 && selectionEnd >= 0
        reset(predicts = false)
        lookAlikeChangedAt = -1
        movableMark = null
        // A restart of the same box keeps its waiting words, as some boxes (the Claude app's) start their input again as they
        // change: each word is found again by its text. Another box starts with none.
        val sameBox = next?.let { it.packageName to it.fieldId } == rememberedField
        if (!sameBox) {
            if (apostropheTargets.isNotEmpty()) fixStage("skipped", null, "another box")
            apostropheTargets.clear()
            decidedTargets.clear()
            smallIKept.clear()
            sentText = null
        } else {
            restartedInBox = true
            for (target in apostropheTargets) target.restarted = true
            if (apostropheTargets.isNotEmpty()) fixStage("kept", null, "the box restarted")
        }
        appBehind = false
        identity = next
        // Another field, or a password, starts with nothing remembered.
        val owner = next?.let { it.packageName to it.fieldId }
        if (owner != rememberedField) {
            (autocorrect ?: shorthandOnly)?.newField()
            lowercaseI = null
            spaceBeforeMarkKept = false
            // Words from the last field mean nothing here. A restart of this field keeps its words until new ones arrive.
            show(emptyList())
        }
        if (!field.learning || owner != rememberedField) remembered.clear()
        rememberedField = owner
        pendingInput.addAll(carried)
        recogniseNext()
        predict()
    }

    fun stop(terminal: Boolean = false) {
        pickedAddress = null
        keptWords.settle()
        if (terminal && sameIdentity(identity, editor.identity())) {
            val swiped = composition as? Composition.Swiped
            if (swiped?.chosen == true) leave()
            else if (swiped != null) leaveKept(swiped)
        }
        field = Field.None
        if (barrier?.navigation == true) {
            composition = Composition.None
            automaticSpace = null
            fullStop = null
            typedMark = null
            spaced = null
            editSnapshot = null
            manualWord.clear()
            correcting = null
            awaitingNextWord = null
            expectedSelections.clear()
            settleTypedWords()
            show(emptyList())
            return
        }
        reset(predicts = false)
        show(emptyList())
    }

    private fun invalidate(discardInput: Boolean = true) {
        epoch++
        undo = null
        completion?.set(true)
        completion = null
        completionSnapshot = null
        if (discardInput) {
            barrier = null
            drainTicket++
            drainScheduled = false
            pendingInput.clear()
            recognising = false
            recognitionSnapshot = null
        }
    }

    /**
     * The input method changed, and with it the words this composer asks (LanguageWords): what the bar shows is the old one's
     * (owner, 2026-11-17: "right after switching keyboard the suggestion doesn't change and it stuck on like Chinese"). An
     * answer still on its way is dropped, the word being shown goes, the bar empties, and the new input method's words come,
     * its starters or next words. Keys typed before the switch keep their place: this waits behind them.
     */
    fun wordsChanged() {
        if (defer { wordsChanged() }) return
        invalidate(discardInput = false)
        composition = Composition.None
        correcting = null
        awaitingNextWord = null
        show(emptyList())
        predict()
    }

    /** Starts over. The words on the bar stay until [predict] replaces them, so that the bar does not flash empty. */
    private fun reset(predicts: Boolean = true) {
        invalidate()
        typedKey = null
        composition = Composition.None
        automaticSpace = null
        fullStop = null
        typedMark = null
        spaced = null
        editSnapshot = null
        manualWord.clear()
        keptWords.clear()
        correcting = null
        awaitingNextWord = null
        expectedSelections.clear()
        settleTypedWords()
        // Waiting words stay: each is found again by its text ([locate]), and let go only when a text up to date no longer has it.
        if (predicts) predict()
        notifyInputIdle()
    }

    private fun closesWord(next: Char?) = next != null && (next.isWhitespace() || next in WORD_CLOSERS)

    private fun snapshot() = Snapshot(editor.before(), editor.after(), selection,
        selection.start >= 0 && selection.end >= 0 && selection.start != selection.end)

    private fun sameIdentity(first: Editor.Identity?, second: Editor.Identity?) = first != null && second != null && first.same(second)

    /** Own selection notifications may be coalesced, or arrive after a later successful edit. */
    fun selectionChanged(start: Int, end: Int): Boolean {
        val waiting = barrier
        // Outgoing-field callbacks cannot resolve a navigation action; start() or its timeout does.
        if (waiting?.navigation == true) return false
        if (waiting?.command == true && sameIdentity(editor.identity(), waiting.identity)) {
            // The ordered state query acknowledges all effects of this app-handled command together.
            waiting.reportedSelection = Selection(start, end)
            return false
        }
        val updated = Selection(start, end)
        val anchor = recognitionSnapshot ?: when (val current = composition) {
            is Composition.Swiped -> current.snapshot
            is Composition.Typed -> current.snapshot
            is Composition.Recalled -> current.snapshot
            is Composition.Starts -> current.snapshot
            is Composition.Expanding -> current.snapshot
            Composition.None -> completionSnapshot ?: automaticSpace ?: fullStop?.snapshot ?: editSnapshot
        }
        if (updated != selection && anchor != null && snapshot() == anchor) {
            confirmState(anchor, notifyExternal = true)
            return false
        }
        val ours = expectedSelections.indexOf(updated)
        // An edit whose text went unread (#201) is confirmed by its cursor alone.
        if (ours >= 0 && updated == selection && anchor != null && (snapshot() == anchor || !anchor.available)) {
            repeat(ours + 1) { expectedSelections.removeFirst() }
            selectionConfirmed = true
            // The app has every edit now: a waiting word can be decided, or its answer go in, at once (owner, 2026-12-02).
            if (expectedSelections.isEmpty() && apostropheTargets.isNotEmpty()) later(0) { checkApostrophes() }
            return false
        }
        if (updated == selection && expectedSelections.isEmpty() && (anchor == null || snapshot() == anchor)) return false
        // An app empties its whole field when it sends a message: a last swiped word, still as swiped, went with it. The
        // cursor must be at the start with nothing selected, as selecting everything also leaves no text around it.
        if (start == 0 && end == 0 && editor.before()?.isEmpty() == true && editor.after()?.isEmpty() == true) {
            sentWithField()
            // An undo lasted for that message only (#105).
            (autocorrect ?: shorthandOnly)?.messageSent()
            spaceBeforeMarkKept = false
        }
        selection = updated
        selectionConfirmed = start >= 0 && end >= 0
        // An app empties its field when it sends a message. Any other move may be the user going back to change a word.
        if (editor.before()?.isEmpty() == true) keptWords.settle()
        reset()
        return true
    }

    /** [endContact] is the contact size as the swipe ended (see [endContact]), which helps tell a slip from a finished word. */
    fun swipe(swipe: Swipe, startedAt: Long, endedAt: Long, metaState: Int, endContact: Float = Float.NaN) {
        if (!field.words) return
        if (!hasPendingInput) {
            invalidate()
            fullStop = null
        }
        if (enqueue(PendingSwipe(swipe, startedAt, endedAt, metaState, endContact))) recogniseNext()
    }

    private fun defer(transferable: Boolean = false, leaves: Boolean = false, action: () -> Unit): Boolean {
        if (executingQueued || !hasPendingInput) return false
        enqueue(PendingEdit(action, transferable, leaves))
        return true
    }

    private fun enqueue(input: PendingInput): Boolean {
        if (pendingInput.size >= MAX_PENDING_INPUT) {
            // Preserve accepted ordinary keys. Under overload, shed only a surplus unstarted swipe.
            val surplus = pendingInput.lastOrNull { it is PendingSwipe && it !== pendingInput.firstOrNull() }
            if (input is PendingSwipe || surplus == null) return false
            pendingInput.remove(surplus)
        }
        pendingInput += input
        return true
    }

    private fun enqueueText(text: String, letterTap: Boolean, autoCapital: Boolean) {
        val units = pendingInput.sumOf { if (it is PendingText) it.text.length else 0 }
        if (units + text.length > MAX_PENDING_TEXT) return
        val last = pendingInput.lastOrNull() as? PendingText
        if (!letterTap && !autoCapital && last != null && !last.letterTap && last.text.length + text.length <= MAX_TEXT_CHUNK) {
            last.text += text
        } else enqueue(PendingText(text, letterTap, autoCapital))
    }

    private fun scheduleDrain() {
        if (drainScheduled) return
        drainScheduled = true
        val ticket = ++drainTicket
        later(0) {
            if (ticket != drainTicket) return@later
            drainScheduled = false
            recogniseNext()
        }
    }

    /** Resolve real swipes in order, using the context produced by the preceding accepted edit. */
    private fun recogniseNext() {
        if (recognising || barrier != null || draining || drainScheduled) return
        draining = true
        val started = System.nanoTime()
        try {
            var edits = 0
            while (pendingInput.isNotEmpty() && pendingInput.first() !is PendingSwipe) {
                if (edits++ == DRAIN_BUDGET || System.nanoTime() - started >= DRAIN_NANOS) {
                    scheduleDrain()
                    return
                }
                val pending = pendingInput.removeFirst()
                executingQueued = true
                try {
                    when (pending) {
                        is PendingEdit -> pending.action()
                        is PendingText -> type(pending.text, pending.letterTap, pending.autoCapital)
                        is PendingSwipe -> Unit
                    }
                } finally {
                    executingQueued = false
                }
                if (barrier != null || recognising) return
            }
        } finally {
            draining = false
            notifyInputIdle()
        }
        val pending = pendingInput.firstOrNull() as? PendingSwipe ?: return
        if (!selectionConfirmed) {
            confirmState(editSnapshot.takeIf { correcting != null })
            return
        }
        fullStop = null
        val anchor = snapshot()
        val before = anchor.before
        if (!anchor.available || !anchor.knownSelection || before == null) {
            reset()
            return
        }
        val correction = correcting
        settleRestoredWord(anchor)
        val typedBefore = if (correction == null) typedWordAt(anchor) else null
        val completed = if (correction != null || startsNewWord(before)) completeManualWord(anchor) else null
        correcting = null
        manualWord.clear()
        if (typedBefore != null) endedWord = EndedWord(typedBefore, null)
        val previous = composition as? Composition.Swiped
        val gap = if (previous != null) pending.startedAt - previous.endedAt else -1L
        val joinable = previous != null && previous.continuable && liftOffMillis > 0
            && anchor == previous.snapshot && before.endsWith(previous.inserted) && !anchor.selected
        val sameStroke = joinable && previous!!.swipe.sameStroke(pending.swipe, gap, liftOffMillis.toLong(), previous.endContact)
        val joined = if (joinable && (sameStroke || gap in 0..JOIN_CHECK_MILLIS)) appended(previous!!.swipe, pending.swipe, gap) else null

        /** Reads [path], or uses the reading already made of it, and types the result. */
        fun read(resumes: Boolean, path: Swipe, known: Words.Recognition? = null, keptApart: Boolean = false) {
            if (!resumes) {
                leave()
                awaitingNextWord = null
                holdForNextWord(previous, anchor)
                endedBeforeSwipe = null
            }
            composition = Composition.None
            val resumed = previous.takeIf { resumes }
            val context = resumed?.context ?: before
            val replaced = resumed?.inserted?.length ?: 0
            // The word the swipe goes on from is read again, so it no longer waits as it was.
            if (resumed != null) apostropheTargets.removeAll { it.start >= anchor.selection.end - replaced }
            val leadingSpace = resumed?.leadingSpace ?: if (anchor.selected) "" else wordSpace(context)
            // Mid-sentence the next character may already be a space or punctuation, so another space would double up.
            val trailingSpace = resumed?.trailingSpace ?: (!anchor.selected && !closesWord(anchor.after?.firstOrNull()))
            val current = epoch
            recognising = true
            recognitionSnapshot = anchor
            val finish: (Words.Recognition) -> Unit = finish@{ recognition ->
                if (current != epoch || pendingInput.firstOrNull() !== pending) return@finish
                if (snapshot() != anchor) {
                    reset()
                    return@finish
                }
                recognising = false
                recognitionSnapshot = null
                pendingInput.removeFirst()
                Recording.sink?.recognised(recognition.words, resumes)
                KeyboardEvents.publish { KeyboardEvent.Recognised(recognition.words) }
                log?.recognised(recognition, resumes)
                onStroke?.invoke(path)
                if (recognition.words.isNotEmpty()) {
                    // The word ended as the finger lifted, before the reading: the fix's lag is timed from there.
                    val clock = System.nanoTime() / 1_000_000
                    wordEnded(clock - (uptime?.invoke()?.let { it - pending.endedAt }?.coerceAtLeast(0) ?: 0), "lift")
                    // The automatic Shift can't come on before a space the swipe itself brings ("word." then a swipe), so then the
                    // setting gives the sentence its capital, as for a typed letter. A piece joined to a word keeps the capital
                    // that word got: the automatic Shift went with the first piece (#132).
                    val sentenceCase = field.sentenceCapitalisation && (autoCapitalise() || leadingSpace.isNotEmpty() && sentenceCapitals())
                    val joinedCapital = resumed?.capitalised == true
                    val guessed = recognition.words.map {
                        SwipeTyping.capitalise(it, context + leadingSpace, pending.metaState, joinedCapital, sentenceCase)
                    }
                    val wanted = intended(context + leadingSpace)
                        ?.let { SwipeTyping.capitalise(it, context + leadingSpace, pending.metaState, joinedCapital, sentenceCase) }
                    val capitalised = joinedCapital || pending.metaState and SHIFTED != 0 ||
                        sentenceCase && SwipeTyping.startsSentence(context + leadingSpace)
                    val choices = guideChoices(guessed, wanted)
                    val word = choices.first()
                    val inserted = leadingSpace + word + if (trailingSpace) " " else ""
                    // A swiped word comes whole, with no letters to ask ahead on: the model is asked now, with the text it makes, so
                    // a waiting word's answer is on its way as the word goes in (owner, 2026-12-03: the fix lagged after a swipe).
                    if (apostropheTargets.isNotEmpty()) askAhead(context + inserted)
                    if (!edit(EditCause.Swipe, replaced, inserted)) return@finish
                    onSwipeTyped()
                    if (!resumes) {
                        onWordTyped()
                        if (sentenceCase && word.firstOrNull()?.isUpperCase() == true &&
                            recognition.words.first().firstOrNull()?.isLowerCase() == true && SwipeTyping.startsSentence(context + leadingSpace))
                            onAutomaticCapital()
                    }
                    var accepted = snapshot()
                    automaticSpace = accepted.takeIf { trailingSpace }
                    var swiped = Composition.Swiped(word, leadingSpace, trailingSpace, path, context, recognition, pending.endedAt,
                        pending.endContact, true, accepted, false, choices, capitalised)
                    composition = swiped
                    remember(swiped)
                    if (field.learning) {
                        if (resumes) {
                            count("join.total")
                            joinedReading = recognition
                        }
                        if (keptApart) {
                            count("join.keptApart")
                            keptApartReading = recognition
                        }
                        uptime?.invoke()?.let { now -> if (now >= pending.endedAt) swipeRead(now - pending.endedAt) }
                    }
                    // A waiting word whose answer is already in hand for the words this swipe completes gets it now, straight
                    // after the swiped word and before the app confirms either, so the two land together (owner, 2026-12-03: the
                    // fix lagged after a swipe). Only where the text is certain; elsewhere it waits for the confirm, as before.
                    if (applyAnswerInHand()) {
                        accepted = snapshot()
                        swiped = (composition as? Composition.Swiped)?.takeIf { it.recognition === recognition } ?: swiped
                    }
                    confirmState(accepted) { confirmed ->
                        if (confirmed) {
                            // The swiped word can still change the typed word before it.
                            val reviewer = corrector().takeIf { typedBefore != null }
                            if (reviewer == null || !hold(completed, reviewer)) learnWord(completed, correction)
                            show(choices)
                            // A swiped word shows its own choices, so no next-word prediction comes along to read the text.
                            // The look-alike check comes after this because it can change the text, and that must be the last read.
                            readKeptWords(accepted)
                            checkLookAlike()
                            words.prepare(context + inserted, AtomicBoolean(false))
                            reviewBeforeSwipe(swiped)
                            // The swiped word may wait for its apostrophe, and may be the word that an earlier one waited for.
                            (composition as? Composition.Swiped)?.takeIf { it.recognition === recognition }
                                ?.let { awaitSwipedApostrophe(it, snapshot()) }
                            lateCapitalI()
                            checkApostrophes()
                        }
                    }
                    return@finish
                }
                unrecognised(pending.startedAt)
                learnWord(completed, correction)
                recogniseNext()
                predict()
            }
            if (known != null) finish(known) else words.recognise(path, context, field.learning, finish)
        }

        val firstMargin = previous?.recognition?.margin
        when {
            joined != null && sameStroke -> read(true, joined)
            joined != null && firstMargin != null -> {
                // A touch this soon can be a lost finger coming back or the next word. Only a clearer reading as one word can tell.
                val current = epoch
                recognising = true
                recognitionSnapshot = anchor
                words.recognise(joined, previous!!.context, field.learning) { reading ->
                    if (current != epoch || pendingInput.firstOrNull() !== pending) return@recognise
                    if (snapshot() != anchor) {
                        reset()
                        return@recognise
                    }
                    val margin = reading.margin
                    if (reading.words.isNotEmpty() && margin != null && margin > firstMargin) read(true, joined, reading)
                    else read(false, pending.swipe, keptApart = true)
                }
            }
            else -> read(false, pending.swipe, keptApart = joined != null)
        }
    }

    private fun appended(first: Swipe, next: Swipe, gapMillis: Long) = try {
        first.append(next, gapMillis)
    } catch (_: IllegalArgumentException) {
        null
    }

    /** Keys wait for pending swipes, retaining the order in which the user entered them. */
    fun type(text: String, letterTap: Boolean = false, autoCapital: Boolean = false) {
        // A light touch types a word, as a swipe does, so it types nothing where words are off.
        if (text.isEmpty() || letterTap && !field.words) return
        // A mark ends a word as it's pressed, also when it waits behind a swipe.
        if (!executingQueued && text.none { it.isLetterOrDigit() }) wordEnded(System.nanoTime() / 1_000_000, "key")
        if (!executingQueued && hasPendingInput) {
            enqueueText(text, letterTap, autoCapital)
            return
        }
        val corrected = undo
        val spaceBefore = automaticSpace
        val fullStopBefore = fullStop
        leave()
        invalidate(false)
        val typedSpace = fullStop?.snapshot
        fullStop = null
        var anchor = snapshot()
        if (!letterTap && text == ":" && expandShortcode(anchor)) return
        // Thai's vowels and tones, and Devanagari's signs, are marks, typed as keys of their own: they're part of the word too.
        val letter = !letterTap && text.codePointCount(0, text.length) == 1 && text.codePointAt(0).let { code ->
            Character.isLetterOrDigit(code) || Character.getType(code).let { it == Character.NON_SPACING_MARK.toInt() ||
                it == Character.COMBINING_SPACING_MARK.toInt() } }
        if (!letter) {
            if (!unspaceAddress(text)) return
            anchor = snapshot()
        }
        val spaces = if (letter) spacesAfterMark(text, anchor) else ""
        holdForNextWord(composition as? Composition.Swiped, anchor)
        val correction = correcting
        if (correction != null && anchor != editSnapshot) {
            correcting = null
            manualWord.clear()
        }
        // A full stop inside an address or file name ended no sentence, so the word before it goes back as typed.
        if (spaces.isEmpty() && corrected != null && anchor == corrected.snapshot && !letterTap
            && continuesAddress(corrected.replaced, text)) {
            if (!edit(EditCause.AutocorrectUndo, corrected.replaced.length, corrected.restored)) return
            anchor = snapshot()
            manualWord.clear()
            endedWord = null
        }
        if (letterTap) settleRestoredWord(anchor)
        val ending = if (!letterTap && text.first() in TYPED_WORD_ENDS) endingWord(anchor, correction) else null
        val completesCorrection = correcting != null && !letterTap && text.first() in ".,!?;:)]}…"
        val finishesWord = letterTap && (correction != null || startsNewWord(anchor.before.orEmpty()))
        val completed = if (completesCorrection || finishesWord) completeManualWord(anchor) else null
        if (completesCorrection || letterTap) correcting = null
        val fix = ending?.let { findFix(it, anchor) }
        if (!letterTap && text.first() in TYPED_WORD_ENDS && correction == null) noteEnded(ending, fix, anchor, "\"$text\"")
        if (fix != null) {
            if (!edit(EditCause.Autocorrect, fix.typed.length, fix.word)) return
            anchor = snapshot()
            manualWord.clear()
        }
        // A no-break space before ? ! : ; or », and after «, where the language's rules want one (French, #154). It keeps a space
        // already there, typed or a swipe's, rather than taking it out.
        val spacing = markSpacing(anchor, text, letter && spaces.isEmpty(), letterTap)
        // A swiped word's space moves behind the punctuation at once. A space typed after a word stays as typed: the next Space
        // moves it behind the mark, a fix that Backspace undoes (owner, 2026-12-02, [MovableMark]).
        val afterSpace = spacing == null && anchor.before?.endsWith(" ") == true && text[0] in WORD_CLOSERS
        val dropsSpace = afterSpace && automaticSpace == anchor
        val movesLater = afterSpace && !dropsSpace && !letterTap && text.length == 1 && typedSpace == anchor && autoPunctuation()
            && !spaceBeforeMarkKept
        val before = anchor.before
        val prefix = if (letterTap && !anchor.selected) wordSpace(before.orEmpty()) else spaces
        val capitals = autoCapitalise() || spaces.isNotEmpty() && sentenceCapitals()
        val sentenceCased = if (before != null && field.sentenceCapitalisation && capitals) {
            SwipeTyping.capitalise(text, before + prefix)
        } else text
        // A tapped "i" is a word, so it gets its capital as a typed one does.
        val cased = if (letterTap) capitalI(sentenceCased, before.orEmpty() + prefix)?.word ?: sentenceCased else sentenceCased
        val typed = if (letterTap) "$prefix$cased " else cased
        val cause = if (dropsSpace) EditCause.DropSpace else if (letterTap) EditCause.Tap else EditCause.Key
        if (spaces.isNotEmpty() && !edit(EditCause.MarkSpace, 0, spaces)) return
        if (!edit(cause, if (dropsSpace) 1 else spacing?.delete ?: 0, (spacing?.insert ?: "") + typed)) return
        if (letterTap && text.any(Char::isLetter)) onWordTyped()
        if ((autoCapital || cased != text) && cased.firstOrNull()?.isUpperCase() == true) onAutomaticCapital()
        if (dropsSpace) markAfterSpace = editor.before()
        if (movesLater) snapshot().let { after ->
            movableMark = after.before?.takeIf { after.knownSelection }?.let { MovableMark(it, after.selection.end) }
        }
        automaticSpace = if (letterTap) snapshot() else null
        // Holding the key takes the spaces out with the letter, so its symbol lands straight after the mark.
        // A no-break space that went in with it goes too, but never one that was the user's own space.
        val added = spacing?.takeIf { it.delete == 0 }?.insert.orEmpty()
        typedKey = if (letterTap) null else TypedKey(spaces + added + typed.substring(typed.offsetByCodePoints(typed.length, -1)), snapshot(),
            spaceBefore, fullStopBefore, corrected)
        typedMark = if (!letterTap && text.length == 1 && spacedMark(text[0])) snapshot() else null
        if (spaces.isNotEmpty()) {
            val accepted = snapshot()
            spaced = Spaced(accepted.selection.end - typed.length - spaces.length, before.orEmpty().last(), spaces, text, typed,
                corrected)
            undo = Undo(spaces + typed, text, "", false, accepted, spacing = true)
        }
        composition = Composition.None
        if (letterTap) manualWord.clear()
        else if (!completesCorrection) observe(text)
        val ended = if (ending != null) wordEnded(ending, fix, typed, null) ?: return else null
        // Any mark settles a word that waits for its apostrophe, one typed after a space too: "its (" (#73).
        if (ending == null && !letterTap && !letter) checkApostrophes()
        // A letter of the last word a waiting word needs: the model is asked now, so its answer is ready at the space.
        if (letter && apostropheTargets.isNotEmpty()) askAhead()
        if (!completed.isNullOrEmpty() || ended?.changed == true) {
            confirmState(snapshot()) { confirmed -> if (confirmed) learnWord(completed, correction) }
            return
        }
        predictLater()
    }

    /**
     * The key that typed the last letter stayed down, so [symbol] takes the letter's place, as if the symbol had been
     * typed instead. If the letter is no longer the last thing in the text, it stays as it is. With [keep], [symbol] can be
     * replaced in its turn, as a held letter's row swaps its choices (#107). [done] hears whether the swap happened, once it
     * has run (#140: the row never marks a choice that isn't in the field).
     */
    fun replaceLetter(symbol: String, keep: Boolean = false, done: (Boolean) -> Unit = {}) {
        if (defer { replaceLetter(symbol, keep, done) }) return
        val letter = typedKey ?: return done(false)
        typedKey = null
        val anchor = snapshot()
        if (!stillAfter(letter, anchor) || !anchor.available || anchor.before?.endsWith(letter.text) != true) return done(false)
        manualWord.edit("\b", null, false)
        if (!edit(EditCause.Backspace, letter.text.length, "")) return done(false)
        automaticSpace = letter.automaticSpace
        fullStop = letter.fullStop
        undo = letter.undo
        type(symbol)
        if (!keep) typedKey = null
        done(true)
    }

    /**
     * A held letter's row picked [symbol], which should be in the field already (#140): if the text before the cursor doesn't
     * end with it, it's typed now, in place of [plain] (the letter the key typed) when that's what the text ends with.
     */
    fun ensureLetter(symbol: String, plain: String?) {
        if (defer { ensureLetter(symbol, plain) }) return
        val before = editor.before() ?: return
        if (before.endsWith(symbol)) return
        if (!plain.isNullOrEmpty() && before.endsWith(plain)) {
            manualWord.edit("\b", null, false)
            if (!edit(EditCause.Backspace, plain.length, "")) return
        }
        type(symbol)
    }

    /**
     * Whether the last key's text is still the last thing typed, with the cursor after it, so [replaceLetter] can swap it. True
     * while edits wait for the app, which can't tell yet.
     */
    fun typedKeyIsLast(): Boolean {
        if (hasPendingInput) return true
        val letter = typedKey ?: return false
        return stillAfter(letter, snapshot())
    }

    /**
     * Whether the field is still as [letter]'s key left it, so a hold can swap the letter. In a slow app, as Telegram, the key's
     * questions can run out of time ([ReadBudget]) before the text after its edit is read, and the hold then did nothing but
     * vibrate (#201). What went unread doesn't count against the hold: the cursor must be where the key left it, with nothing
     * selected, what was read must match, and the text before the cursor must end with the key's letter.
     */
    private fun stillAfter(letter: TypedKey, now: Snapshot): Boolean {
        val then = letter.after
        if (then.available) return now == then
        return now.available && !now.selected && !then.selected && now.selection == then.selection &&
            (then.before == null || then.before == now.before) && (then.after == null || then.after == now.after) &&
            now.before?.endsWith(letter.text) == true
    }

    fun symbol(symbol: String) {
        if (defer { symbol(symbol) }) return
        leave()
        invalidate(false)
        fullStop = null
        if (symbol == ":" && expandShortcode(snapshot())) return
        if (!unspaceAddress(symbol)) return
        val anchor = snapshot()
        val ends = symbol.firstOrNull()?.let { it in TYPED_WORD_ENDS } == true
        val ending = if (ends) endingWord(anchor, correcting) else null
        val fix = ending?.let { findFix(it, anchor) }
        if (ends && correcting == null) noteEnded(ending, fix, anchor, "\"$symbol\"")
        composition = Composition.None
        manualWord.clear()
        correcting = null
        awaitingNextWord = null
        if (fix != null && !edit(EditCause.Autocorrect, fix.typed.length, fix.word)) return
        val before = editor.before().orEmpty()
        val after = editor.after().orEmpty()
        // "&" and "=" go in as typed, with no spaces round them: "c&c" and "R&D" are words too (owner, 2026-11-22). A space after a
        // symbol is for prose only, never in a password or an address, so it goes by the marks' spacing (bug hunt #29).
        val trailing = field.words && field.markSpaces && (symbol == ";" || symbol == "…" || symbol == "•" && (before.isEmpty() || before.endsWith("\n")))
        val reuseSpace = trailing && after.startsWith(" ")
        val space = reuseSpace || trailing && (after.isEmpty() || !after[0].isWhitespace())
        val text = symbol + if (space) " " else ""
        // The language's no-break space before the mark, as a typed one gets (#154).
        val spacing = if (field.words) markSpacing(snapshot(), symbol, opening = false, letterTap = false) else null
        if (!edit(EditCause.Symbol, spacing?.delete ?: 0, (spacing?.insert ?: "") + text, if (reuseSpace) 1 else 0)) return
        automaticSpace = null
        typedMark = if (text.length == 1 && spacedMark(text[0])) snapshot() else null
        val ended = wordEnded(ending, fix, text, null) ?: return
        if (ended.changed) {
            confirmState(snapshot())
            return
        }
        predictLater()
    }

    /** Puts in [text] just as it is, as a paste does: no fix of the word before, and no space added. */
    fun paste(text: String, engineWord: Boolean = false) {
        if (defer { paste(text, engineWord) }) return
        leave()
        invalidate(false)
        fullStop = null
        composition = Composition.None
        manualWord.clear()
        correcting = null
        awaitingNextWord = null
        if (!edit(EditCause.Paste, 0, text)) return
        if (engineWord && text.any(Char::isLetter)) onWordTyped()
        automaticSpace = null
        spaced = null
        predictLater()
    }

    fun space(repeated: Boolean, time: Long) {
        if (!executingQueued) wordEnded(System.nanoTime() / 1_000_000, "key")
        if (defer(transferable = true) { space(repeated, time) }) return
        leave()
        invalidate(false)
        if (!repeated && expandSnippet(snapshot())) return
        if (!unspaceAddress(" ")) return
        val moved = if (repeated) null else moveMark() ?: return
        val anchor = snapshot()
        holdForNextWord(composition as? Composition.Swiped, anchor)
        val shown = (composition as? Composition.Typed)?.takeIf { it.snapshot == anchor && restoredWord == null }?.space
        composition = Composition.None
        val before = anchor.before.orEmpty()
        val correction = correcting
        val ending = endingWord(anchor, correction)
        val completed = completeManualWord(anchor)
        correcting = null
        val fix = ending?.let { word ->
            // Preparing the next word can replace the model's cached scores after this suggestion was drawn.
            // If this is still the same word, use the decision the user saw, including a decision to keep it.
            if (shown?.typed == word && (shown.fix == null || mayUseFix(shown.fix, anchor))) shown.fix
            else findFix(word, anchor)
        }
        if (correction == null) noteEnded(ending, fix, anchor, "Space")
        if (fix != null && !edit(EditCause.Autocorrect, fix.typed.length, fix.word)) return
        val pending = fullStop
        fullStop = null
        when {
            // A swiped or picked word already put its space: Space keeps it, in every field. Only the full stop that a quick second
            // Space makes depends on the field (bug hunt #5: an address bar got two spaces).
            automaticSpace == anchor && before.endsWith(" ") && !anchor.selected -> {
                if (field.fullStops && !repeated && endsWord(before.dropLast(1))) fullStop = FullStop(time, anchor)
            }
            !field.fullStops || anchor.selected -> if (!edit(EditCause.Space, 0, " ")) return
            !repeated && pending != null && time - pending.time in 0..FULL_STOP_MILLIS && autoPunctuation()
                && anchor.available && pending.matches(anchor) && fullStopMark().isNotEmpty() -> {
                // The language's own full stop ("。" with no space, "। "), and none in Thai, where two Spaces stay spaces.
                // Two spaces after a sentence give a full stop with a space two spaces as well.
                val mark = fullStopMark()
                val spaces = if (field.markSpaces && sentenceSpaces() == 2) "  " else " "
                if (!edit(EditCause.FullStop, 1, if (mark.endsWith(" ")) mark.trimEnd() + spaces else mark)) return
            }
            else -> {
                if (!edit(EditCause.Space, 0, " ")) return
                // Read the bounded editor window after insertion; appending would exceed its limit.
                if (!repeated && endsWord(before)) fullStop = FullStop(time, snapshot())
            }
        }
        automaticSpace = null
        val ended = wordEnded(ending, fix, " ", completed) ?: return
        val learned = ended.learn
        if (moved != null && moved.moved) offerMarkUndo(moved)
        if (moved?.moved == true || ended.changed || field.learning && !learned.isNullOrEmpty()) {
            confirmState(snapshot()) { confirmed -> if (confirmed) learnWord(learned, correction) }
            return
        }
        predictLater()
    }

    /**
     * What Space did to a [MovableMark]: [moved] the typed space from before the mark to after it, where [from] in the text before
     * the cursor the change starts, with [typed] what was typed there before the Space.
     */
    private class MarkMove(val moved: Boolean, val from: Int = 0, val typed: String = "", val tail: String = "")

    /**
     * Space ends a [MovableMark]'s mark, or the word typed against it: before the Space goes in, the space before the mark moves
     * behind it, "like :" to "like:" and "like :this" to "like: this", so the Space then ends the word as usual, fixing it too
     * (owner, 2026-12-02). Not for a smiley, a number or more marks after the mark (":)", ":D", ".5", "..."). Null if an edit
     * failed.
     */
    private fun moveMark(): MarkMove? {
        val none = MarkMove(false)
        val record = movableMark ?: return none
        movableMark = null
        if (spaceBeforeMarkKept || !autoPunctuation() || !field.fullStops) return none
        val now = snapshot()
        val text = now.before ?: return none
        if (!now.available || now.selected || !now.knownSelection || !text.startsWith(record.before)) return none
        if (now.after?.firstOrNull()?.isLetterOrDigit() == true) return none
        val tail = text.substring(record.before.length)
        if (now.selection.end - tail.length != record.end || tail.any(Char::isWhitespace)) return none
        if (tail.isNotEmpty() && (tail.length < 2 || !tail[0].isLetter() || !tail[1].isLetter())) return none
        if (record.before.length < 2 || record.before[record.before.length - 2] != ' ') return none
        val mark = record.before.last()
        val spaces = when {
            tail.isEmpty() -> 0
            !field.markSpaces -> 1
            sentenceMark(mark) -> sentenceSpaces()
            mark in ",;:" -> if (commaSpace()) 1 else 0
            else -> 1
        }
        val typed = record.before.length - 2
        if (!edit(EditCause.DropSpace, tail.length + 2, "$mark${" ".repeat(spaces)}$tail")) return null
        markAfterSpace = record.before.dropLast(2) + mark
        // The word after the mark is a word of its own now, which this Space ends and may fix.
        if (manualWord.current() == "$mark$tail") {
            manualWord.clear()
            if (tail.isNotEmpty() && spaces > 0) manualWord.edit(tail, null, false)
        }
        return MarkMove(true, typed, " $mark$tail", tail)
    }

    /**
     * Backspace straight after a Space that moved a mark ([moveMark]) puts back what was typed: the space before the mark, and the
     * word after it as typed if the Space fixed it too.
     */
    private fun offerMarkUndo(move: MarkMove) {
        val now = snapshot()
        val text = now.before ?: return
        if (!now.available || text.length < move.from) return
        val replaced = text.substring(move.from)
        val wordFix = undo?.takeIf { move.tail.isNotEmpty() && it.snapshot == now && !it.spacing && !it.expansion && !it.unspaced
            && replaced.endsWith(it.replaced) }
        undo = Undo(replaced, move.typed, wordFix?.word ?: "", false, now, unspaced = true)
    }

    fun backspace(word: Boolean) {
        pickedAddress = null
        if (defer { backspace(word) }) return
        if (!sameIdentity(identity, editor.identity())) {
            reset()
            return
        }
        if (!word && undoCorrection()) return
        // The words after a waiting word are being changed, so it isn't looked at again.
        apostropheTargets.clear()
        val typed = lastLearned?.takeIf { snapshot() == it.snapshot }
        lastLearned = null
        // Deleting or cancelling a swipe is not evidence that the word was kept.
        val source = if (word || !field.learning) null else correcting ?: composition as? Composition.Swiped
        val expected = if (correcting != null) editSnapshot else source?.snapshot
        val anchor = source?.let { snapshot().takeIf { it == expected && !it.selected } }
        invalidate(false)
        composition = Composition.None
        automaticSpace = null
        fullStop = null
        awaitingNextWord = null
        if (word || correcting != null || source != null) manualWord.clear()
        else manualWord.edit("\b", null, false)
        correcting = null
        val previous = selection
        val removed = editor.delete(word, previous.start, previous.end)
        log?.edited(if (word) EditCause.BackspaceWord else EditCause.Backspace, removed ?: -1, "", 0, removed != null)
        if (removed != null) {
            if (previous.start >= 0 && previous.end >= 0) {
                val start = minOf(previous.start, previous.end)
                val end = maxOf(previous.start, previous.end)
                shiftRemembered(start - removed, end, -(end - start + removed))
            } else remembered.clear()
            expectSelection(previous, removed, 0)
            editSnapshot = snapshot()
            if (source != null && anchor != null && removed > 0) trackCorrection(source, anchor, removed)
            typed?.let(::forgetIfDeleted)
        } else {
            // The app may have delegated or partly applied deletion. Do not replay dependent input.
            reset()
            return
        }
        // Keep the old words until the new ones arrive, so the bar does not flash empty for each deleted letter.
        predictLater()
    }

    private fun trackCorrection(source: Composition.Swiped, beforeDelete: Snapshot, removed: Int) {
        val afterDelete = editSnapshot ?: return
        val before = beforeDelete.before ?: return
        val actual = afterDelete.before ?: return
        val start = source.snapshot.selection.end - source.tail.length
        val remaining = afterDelete.selection.end - start
        if (remaining !in 1..actual.length || removed > before.length || beforeDelete.after != afterDelete.after) return
        val expected = before.dropLast(removed)
        if (if (before.length < Editor.CONTEXT_LENGTH) actual != expected else !actual.endsWith(expected)) return
        val prefix = actual.takeLast(remaining)
        if (prefix.length != TypedPredictions.prefix(prefix).length) return
        manualWord.edit(prefix, null, false)
        correcting = source
    }

    fun enter(press: EnterKey.Press) {
        if (defer(leaves = true) { enter(press) }) return
        leave()
        invalidate(false)
        composition = Composition.None
        fullStop = null
        awaitingNextWord = null
        if (!unspaceAddress("\n")) return
        val anchor = snapshot()
        val correction = correcting
        val ending = endingWord(anchor, correction)
        val completed = completeManualWord(anchor)
        correcting = null
        // An Enter that sends, or moves to another field, sends exactly what's typed: no fix, not even "i" -> "I" (owner,
        // 2026-12-01: "if it's sending it should not auto correct"). Only a new line, which stays in this field, fixes the last
        // word, below.
        val capital = ending?.let { word -> anchor.before?.let { before -> capitalI(word, before.dropLast(word.length)) } }
            ?.takeIf { anchor.before?.endsWith(it.typed) == true && allowedFix(it) && it.word.lowercase() !in hidden }
        if (automaticSpace == anchor && anchor.before?.endsWith(" ") == true && !edit(EditCause.DropSpace, 1, "")) return
        automaticSpace = null
        val owner = editor.identity()
        if (!sameIdentity(identity, owner)) {
            reset()
            return
        }
        val current = epoch
        val result = editor.enter(press)
        if (current != epoch || !sameIdentity(owner, editor.identity())) return
        when (result) {
            Editor.Enter.Newline -> {
                // Only a new line stays in this field. An app may act on any other Enter before a fix could land.
                val fix = capital ?: ending?.let { findFix(it, anchor) }
                if (correction == null) noteEnded(ending, fix, anchor, "Enter")
                if (fix != null && !edit(EditCause.Autocorrect, fix.typed.length, fix.word)) return
                if (!edit(EditCause.Newline, 0, "\n")) return
                val ended = wordEnded(ending, fix, "\n", completed) ?: return
                val learned = ended.learn
                if (ended.changed || !learned.isNullOrEmpty()) {
                    confirmState(snapshot()) { confirmed -> if (confirmed) learnWord(learned, correction) }
                    return
                }
            }
            Editor.Enter.Next, Editor.Enter.Previous -> {
                sentText = anchor.before
                learnWord(completed, correction)
                if (mayLearnFrom(anchor)) keptWords.sent(anchor.before, anchor.selection.end)
                waitForDestination(owner, navigation = true)
            }
            Editor.Enter.Action -> {
                // A sent message takes its undos with it (#105).
                (autocorrect ?: shorthandOnly)?.messageSent()
                sentText = anchor.before
                smallIKept.clear()
                learnWord(completed, correction)
                if (mayLearnFrom(anchor)) keptWords.sent(anchor.before, anchor.selection.end)
                waitForDestination(owner, navigation = false)
            }
            Editor.Enter.Rejected -> reset()
        }
        predictLater()
    }

    private fun waitForDestination(owner: Editor.Identity?, navigation: Boolean) {
        if (owner == null || !sameIdentity(identity, owner)) {
            reset()
            return
        }
        val waiting = Barrier(owner, navigation, leaves = true)
        barrier = waiting
        if (!navigation) pendingInput.clear()
        later(DESTINATION_TIMEOUT_MILLIS) {
            if (barrier === waiting) reset()
        }
    }

    /** App-handled keys share the edit queue and fence dependent input with an ordered app query. */
    fun command(destructive: Boolean, fieldLocal: Boolean, action: () -> Boolean) {
        if (defer(leaves = !fieldLocal) { command(destructive, fieldLocal, action) }) return
        if (!destructive) leave()
        invalidate(false)
        composition = Composition.None
        automaticSpace = null
        fullStop = null
        manualWord.clear()
        // A paste or a cut is the app's change, so what the text says afterwards is not what the user typed.
        keptWords.clear()
        correcting = null
        awaitingNextWord = null
        expectedSelections.clear()
        val owner = editor.identity()
        if (owner == null || !sameIdentity(identity, owner)) {
            reset()
            return
        }
        val waiting = Barrier(owner, command = true, leaves = !fieldLocal)
        barrier = waiting
        // The app makes this change itself, so all the log can say is what caused the selection lines that follow.
        if (destructive) log?.edited(EditCause.Command, 0, "", 0, true)
        if (!action()) {
            reset()
            return
        }
        if (barrier !== waiting) return
        if (!fieldLocal) {
            pendingInput.clear()
            later(DESTINATION_TIMEOUT_MILLIS) { if (barrier === waiting) reset() }
            return
        }
        barrier = null
        confirmState()
    }

    /** [predictNow] skips the wait that batches fast typing, for an edit such as a tapped word that ends a burst. */
    private fun confirmState(expected: Snapshot? = null, notifyExternal: Boolean = false, predictNow: Boolean = false,
                             afterPick: Boolean = false, result: (Boolean) -> Unit = {}) {
        val owner = editor.identity()
        if (owner == null || !sameIdentity(identity, owner)) {
            reset()
            result(false)
            return
        }
        val waiting = Barrier(owner, command = true)
        val current = epoch
        // A transient read after a pick may look like an empty field or a selection. Wait for the app's next cursor report.
        val waitAfterPick = afterPick && expected?.available == true && expected.knownSelection
        barrier = waiting
        editor.state { state ->
            if (barrier !== waiting || current != epoch) return@state
            barrier = null
            val sameField = sameIdentity(owner, editor.identity())
            val read = state?.let {
                Snapshot(it.before, it.after, Selection(it.selectionStart, it.selectionEnd), it.selectionStart != it.selectionEnd)
            }
            // The cursor update may have arrived while the separate state query was pending.
            val reportedPick = expected?.takeIf {
                waitAfterPick && sameField && read != it && waiting.reportedSelection == it.selection &&
                    editor.before() == it.before && editor.after() == it.after
            }
            val actual = reportedPick ?: read
            if (actual == null || !sameField) {
                selection = Selection(-1, -1)
                selectionConfirmed = false
                val pending = fullStop.takeIf { sameField }
                reset(predicts = !waitAfterPick)
                fullStop = pending
                if (notifyExternal) externalChange()
                // A box that gives no full state (no text after the cursor) still shows its text before it, which has caught up
                // by now: its waiting words go on from that.
                if (sameField && appBehind) {
                    appBehind = false
                    catchUpApostrophes(snapshot())
                    checkApostrophes()
                }
                result(false)
                return@state
            }
            selection = actual.selection
            selectionConfirmed = true
            if (expected != null && actual != expected) {
                if (waitAfterPick) {
                    selection = Selection(-1, -1)
                    selectionConfirmed = false
                }
                val pending = fullStop?.takeIf { it.matches(actual) }
                reset(predicts = !waitAfterPick)
                fullStop = pending
                if (notifyExternal) externalChange()
                result(false)
                return@state
            }
            editSnapshot = actual
            expectedSelections.clear()
            if (appBehind) {
                appBehind = false
                catchUpApostrophes(actual)
            }
            checkApostrophes()
            result(true)
            recogniseNext()
            if (predictNow) predict() else predictLater()
        }
    }

    /** Puts in the word at place [shown] on the bar. */
    fun choose(shown: Int) {
        val index = shownAlternatives.getOrNull(shown) ?: return
        if (field.learning && composition !is Composition.Expanding) count("bar.place.${shown + 1}")
        chooseAlternative(index)
    }

    /** The word at place [shown] on the bar, and the typed letters it would replace, which are empty when there are none. */
    fun shownWord(shown: Int): Pair<String, String>? {
        val word = composition.alternatives.getOrNull(shownAlternatives.getOrNull(shown) ?: return null) ?: return null
        val typed = (composition as? Composition.Typed)?.prefix.orEmpty()
        return word to typed
    }

    /** Leaves [word] off the bar until [unhide], while it waits to be forgotten. */
    fun hide(word: String) {
        if (hidden.add(word.lowercase())) showAgain()
    }

    fun unhide(word: String) {
        if (hidden.remove(word.lowercase())) showAgain()
    }

    /** A quick setting can change the Space result without restarting the editor. */
    fun refreshTypedSuggestions() {
        val typed = composition as? Composition.Typed ?: return
        if (typed.snapshot == snapshot()) showAgain()
    }

    /** While a word is typed, its middle word is worked out again: it may be the hidden fix, which Space then skips (#98). */
    private fun showAgain() {
        val typed = composition as? Composition.Typed
        if (typed == null || typed.trailingSpace && !addressField) return show(composition.alternatives)
        val space = spaceWord(typed.alternatives, typed.snapshot, typed.prefix, false)
        val again = ApostropheContext.offerOther(space?.let { spaceFirst(typed.alternatives, it.text) } ?: typed.alternatives, typed.prefix)
        composition = Composition.Typed(typed.prefix, typed.trailingSpace, typed.snapshot, again, space)
        show(again, keepFirst = space != null)
    }

    private fun chooseAlternative(index: Int) {
        val chosen = composition.alternatives.getOrNull(index) ?: return
        (composition as? Composition.Expanding)?.let { offered ->
            if (defer { if (composition === offered) choose(index) }) return
            val anchor = snapshot()
            val expansion = offered.choices[index].expansion
            if (anchor != offered.snapshot || anchor.selected || anchor.before?.endsWith(expansion.code) != true) return
            log?.picked(index, chosen, offered.alternatives)
            invalidate(false)
            expand(expansion, predictNow = true)
            return
        }
        if (!words.allowed(chosen) || chosen.lowercase() in hidden) return
        val offered = composition
        if (defer {
            val current = composition
            if (current === offered || current is Composition.Swiped && offered is Composition.Swiped
                && current.recognition === offered.recognition) chooseAlternative(index)
        }) return
        log?.picked(index, chosen, offered.alternatives)
        KeyboardEvents.publish { KeyboardEvent.Chosen(chosen) }
        val anchor = snapshot()
        if (offered is Composition.Starts) {
            chooseStart(offered, chosen, anchor)
            return
        }
        if (!anchor.available || !anchor.knownSelection) return
        val before = anchor.before ?: return
        when (val current = composition) {
            is Composition.Swiped -> {
                if (anchor != current.snapshot || !before.endsWith(current.inserted) || anchor.selected) return
                invalidate(false)
                // A word chosen from the bar is the user's, so it no longer waits for its apostrophe.
                apostropheTargets.removeAll { it.start >= anchor.selection.end - current.tail.length }
                val tail = chosen + if (current.trailingSpace) " " else ""
                if (!edit(EditCause.Choose, current.tail.length, tail)) return
                val accepted = snapshot()
                val swiped = current.copy(word = chosen, continuable = false, snapshot = accepted, chosen = true)
                composition = swiped
                remember(swiped)
                automaticSpace = accepted.takeIf { current.trailingSpace }
                // A chosen word is settled, so the strip moves straight on to what comes next.
                confirmState(accepted, predictNow = true, afterPick = true) { confirmed ->
                    if (!confirmed || composition !== swiped) return@confirmState
                    leave()
                    composition = Composition.None
                }
            }
            is Composition.Typed -> {
                val tail = current.prefix + if (current.trailingSpace) " " else ""
                // A starter replaces a selection. An address completion can also replace the browser's selected suffix.
                if (anchor != current.snapshot || !before.endsWith(tail) || anchor.selected && tail.isNotEmpty() && !addressField) return
                invalidate(false)
                val space = if (current.prefix.isEmpty()) wordSpace(before) else ""
                // A tapped word is whole, so it gets the capitals step that a typed word gets at its end ("WhatsApp").
                val word = corrector()?.capitals(chosen, before.dropLast(tail.length) + space) ?: chosen
                if (!edit(EditCause.Choose, tail.length, "$space$word ")) return
                if (word.any(Char::isLetter)) onWordTyped()
                composition = Composition.None
                automaticSpace = snapshot()
                val correction = correcting?.takeIf { anchor == editSnapshot }
                manualWord.clear()
                correcting = null
                // Keep the old words until the next words arrive, so the bar does not flash empty.
                confirmState(snapshot(), predictNow = true, afterPick = true) { confirmed ->
                    if (confirmed) learnWord(chosen, correction, rememberCase = false)
                }
            }
            is Composition.Recalled -> {
                if (anchor != current.snapshot || anchor.selected) return
                invalidate(false)
                val start = current.word.start
                if (!edit(EditCause.Choose, current.before, chosen, current.after)) return
                val word = current.word.copy(start = start, word = chosen)
                add(word)
                manualWord.clear()
                correcting = null
                val accepted = snapshot()
                composition = current.copy(word = word, before = chosen.length, after = 0, snapshot = accepted)
                // Moving the cursor away is how most people leave this word, so learn the choice now.
                confirmState(accepted, afterPick = true) { confirmed ->
                    if (confirmed && field.learning && chosen != current.word.word)
                        words.chosen(word.swipe, word.context, word.recognition, chosen)
                }
            }
            is Composition.Starts, is Composition.Expanding, Composition.None -> Unit
        }
    }

    /**
     * A start goes in as a swiped word does: after whatever is there, or in place of a selection. It has no tie to the
     * letters before the cursor, so it replaces none of them, and the tap teaches nothing about those letters or any swipe.
     */
    private fun chooseStart(offered: Composition.Starts, chosen: String, anchor: Snapshot) {
        if (anchor != offered.snapshot) return
        invalidate(false)
        val space = if (anchor.selected) "" else wordSpace(anchor.before.orEmpty())
        val trailingSpace = !closesWord(anchor.after?.firstOrNull())
        if (!edit(EditCause.Choose, 0, space + chosen + if (trailingSpace) " " else "")) return
        if (chosen.any(Char::isLetter)) onWordTyped()
        composition = Composition.None
        automaticSpace = snapshot().takeIf { trailingSpace }
        manualWord.clear()
        correcting = null
        confirmState(snapshot(), predictNow = true, afterPick = true)
    }

    private fun remember(swiped: Composition.Swiped) {
        val end = swiped.snapshot.selection.end
        if (!field.learning || end < 0 || swiped.snapshot.selected) return
        add(Remembered(end - swiped.tail.length, swiped.word, swiped.alternatives, swiped.swipe, swiped.context, swiped.recognition))
    }

    private fun add(word: Remembered) {
        remembered.removeAll { it.start < word.end && word.start < it.end }
        remembered += word
        if (remembered.size > MAX_REMEMBERED) remembered.removeAt(0)
    }

    /** Moves remembered words after an edit that replaced [start, end), and forgets the words it touched. */
    private fun shiftRemembered(start: Int, end: Int, change: Int) {
        if (remembered.isEmpty() || change == 0 && start == end) return
        val iterator = remembered.listIterator()
        while (iterator.hasNext()) {
            val word = iterator.next()
            when {
                word.end <= start -> Unit
                word.start >= end -> iterator.set(word.copy(start = word.start + change))
                else -> iterator.remove()
            }
        }
    }

    /** Shows the suggestions again when the cursor returns to a swiped word that is unchanged. */
    private fun recall(anchor: Snapshot): Boolean {
        val before = anchor.before ?: return false
        val after = anchor.after ?: return false
        if (before.isEmpty() && after.isEmpty()) {
            remembered.clear()
            return false
        }
        if (remembered.isEmpty()) return false
        val prefix = TypedPredictions.prefix(before)
        val suffix = after.takeWhile { it.isLetter() || it == '\'' || it == '’' }
        if (prefix.isEmpty() && suffix.isEmpty()) return false
        val start = anchor.selection.start - prefix.length
        val word = remembered.lastOrNull { it.start == start && it.word == prefix + suffix } ?: return false
        composition = Composition.Recalled(word, prefix.length, suffix.length, anchor)
        show(word.alternatives)
        return true
    }

    /** Only a swiped word the user has not chosen themselves can change once the next word arrives. */
    private fun holdForNextWord(swiped: Composition.Swiped?, anchor: Snapshot) {
        if (swiped == null) return
        val held = !swiped.chosen && swiped.trailingSpace && anchor == swiped.snapshot && !anchor.selected
            && anchor.knownSelection && anchor.before?.endsWith(swiped.inserted) == true
        awaitingNextWord = swiped.takeIf { held }
    }

    /** Once the next word is finished, its fit decides between look-alikes such as "we're" and "were". */
    private fun checkLookAlike() {
        val earlier = awaitingNextWord ?: return
        // A word behind the cursor: Fix earlier words decides, off with it (owner, 2026-11-20). On, small or bold, allows it,
        // as it only ever changes the apostrophe.
        if (!fixOn(FixKind.SECOND_LOOK)) {
            awaitingNextWord = null
            return
        }
        val anchor = snapshot()
        val before = anchor.before
        val followed = anchor.selection.end - earlier.snapshot.selection.end
        if (followed == 0 && !anchor.selected) return
        if (before == null || anchor.selected || followed !in 1..before.length) {
            awaitingNextWord = null
            return
        }
        val following = before.takeLast(followed)
        val next = following.trimEnd(' ', '.', ',', '!', '?', ';', ':')
        if (next == following) {
            if (TypedPredictions.prefix(next) != next) awaitingNextWord = null
            return
        }
        awaitingNextWord = null
        val start = earlier.snapshot.selection.end - earlier.tail.length
        if (next.isEmpty() || TypedPredictions.prefix(next) != next || start == lookAlikeChangedAt
            || !before.dropLast(followed).endsWith(earlier.inserted)) return
        val current = epoch
        words.lookAlike(earlier.context, earlier.word, next) { replacement ->
            if (replacement != null && current == epoch && !hasPendingInput && snapshot() == anchor) {
                replaceLookAlike(earlier, cased(replacement, earlier), following, start, anchor)
            }
        }
    }

    private fun cased(replacement: String, original: Composition.Swiped): String {
        val word = original.word
        if (word.length > 2 && word == word.uppercase() && word != word.lowercase()) return replacement.uppercase()
        val shifted = word.first().isUpperCase() && !word.lowercase().startsWith("i'")
        val sentenceCase = field.sentenceCapitalisation && autoCapitalise()
        return SwipeTyping.capitalise(replacement, original.context, 0, shifted, sentenceCase)
    }

    private fun replaceLookAlike(earlier: Composition.Swiped, replacement: String, following: String, start: Int, anchor: Snapshot) {
        val showing = composition
        invalidate(false)
        val previous = remembered.lastOrNull { it.start == start && it.word == earlier.word }
        if (!edit(EditCause.LookAlike, earlier.tail.length + following.length, "$replacement $following")) return
        // The changed word no longer waits as it was, and the words after it move.
        apostropheTargets.removeAll { it.start == start }
        for (later in apostropheTargets) if (later.start > start) later.start += replacement.length - earlier.word.length
        previous?.let { add(it.copy(word = replacement)) }
        lookAlikeChangedAt = start
        val accepted = snapshot()
        readKeptWords(accepted)
        if (automaticSpace == anchor) automaticSpace = accepted
        if (typedMark == anchor) typedMark = accepted
        fullStop = fullStop?.let { if (it.snapshot == anchor) FullStop(it.time, accepted) else it }
        if (showing is Composition.Swiped) {
            val context = accepted.before?.removeSuffix(showing.inserted) ?: showing.context
            val swiped = showing.copy(context = context, snapshot = accepted)
            composition = swiped
            remember(swiped)
        } else {
            // A swiped word shows only while its swipe has just ended, so this change came from typing.
            onAutocorrect?.invoke()
            composition = Composition.None
        }
        confirmState(accepted)
    }

    private fun edit(cause: EditCause, count: Int, text: String, after: Int = 0): Boolean {
        if (!sameIdentity(identity, editor.identity())) {
            reset()
            return false
        }
        val previous = selection
        val anchor = snapshot()
        val current = epoch
        val owner = identity
        // Address-like fields do not learn or add sentence punctuation. Remember only an explicit bar pick here,
        // before commitText: an editor filter can synchronously report its normalized text from that call.
        pickedAddress = if (cause == EditCause.Choose && addressField &&
            owner != null && anchor.available && anchor.knownSelection && text.endsWith(" ")) {
            val start = minOf(anchor.selection.start, anchor.selection.end) - count
            PickedAddress(owner, (anchor.before!!.dropLast(count) + text.dropLast(1)).takeLast(Editor.CONTEXT_LENGTH),
                anchor.after!!.drop(after), start, start + text.length - 1)
        } else null
        val accepted = editor.replace(count, text, after)
        if (accepted && pickedAddress != null) show(emptyList())
        if (!accepted) pickedAddress = null
        log?.edited(cause, count, text, after, accepted)
        if (current != epoch || !sameIdentity(owner, editor.identity())) return false
        if (!accepted) {
            // A deletion may have succeeded before commitText failed. Never replay the transaction.
            remembered.clear()
            reset()
            return false
        }
        val actualBefore = editor.before()
        val actualAfter = editor.after()
        if (current != epoch || !sameIdentity(owner, editor.identity())) return false
        val requestedBefore = anchor.before?.let { (it.dropLast(count) + text).takeLast(Editor.CONTEXT_LENGTH) }
        val requestedAfter = anchor.after?.drop(after)
        val beforeMatches = requestedBefore == null || actualBefore == null ||
            if ((anchor.before?.length ?: 0) < Editor.CONTEXT_LENGTH || requestedBefore.length == Editor.CONTEXT_LENGTH)
                actualBefore == requestedBefore else actualBefore.endsWith(requestedBefore)
        val afterMatches = requestedAfter == null || actualAfter == null ||
            if ((anchor.after?.length ?: 0) < AFTER_CONTEXT_LENGTH) actualAfter == requestedAfter
            else actualAfter.startsWith(requestedAfter)
        if (!beforeMatches || !afterMatches) {
            // The text read back is the one before the edit: an app that shows edits later (Compose). Once its state is read,
            // the words that may want an apostrophe are looked at again ([catchUpApostrophes]).
            if (actualBefore == anchor.before && actualAfter == anchor.after) appBehind = true
            // Filters may have accepted only part of the requested text. Retain the actual edit,
            // discard its evidence and dependent input, and recover the app's real cursor.
            remembered.clear()
            reset(predicts = false)
            selection = Selection(-1, -1)
            selectionConfirmed = false
            confirmState()
            return false
        }
        if (anchor.available && (actualBefore == null || actualAfter == null) && previous.start >= 0 && previous.end >= 0) {
            // A slow app's answers ran out of the key's time after the edit, but were read before it (#201): the cursor is where
            // the edit leaves it, and the app's report of it is the keyboard's own, not a move of the user's.
            remembered.clear()
            expectSelection(previous, count, text.length)
            editSnapshot = snapshot()
            return true
        }
        if (!anchor.available || actualBefore == null || actualAfter == null) {
            // Explicit typing still works in editors without readable context; do not invent a cursor.
            remembered.clear()
            selection = Selection(-1, -1)
            selectionConfirmed = false
            expectedSelections.clear()
            editSnapshot = snapshot()
            return true
        }
        if (previous.start >= 0 && previous.end >= 0) {
            val start = minOf(previous.start, previous.end)
            val end = maxOf(previous.start, previous.end)
            shiftRemembered(start - count, end + after, text.length - (end - start + count + after))
        } else remembered.clear()
        expectSelection(previous, count, text.length)
        editSnapshot = snapshot()
        return true
    }

    private fun expectSelection(previous: Selection, count: Int, inserted: Int) {
        if (previous.start >= 0 && previous.end >= 0) {
            val cursor = minOf(previous.start, previous.end) - count + inserted
            selection = Selection(cursor, cursor)
            selectionConfirmed = false
            if (expectedSelections.size == MAX_PENDING_INPUT) expectedSelections.removeFirst()
            expectedSelections += selection
        }
    }

    /** Submit one final choice for this occurrence, including the latest tentative alternative. */
    private fun leave() {
        val swiped = composition as? Composition.Swiped ?: return
        if (swiped.finalised) return
        swiped.finalised = true
        if (!stillAsSwiped(swiped)) return
        if (swiped.chosen) words.chosen(swiped.swipe, swiped.context, swiped.recognition, swiped.word)
        else words.kept(swiped.swipe, swiped.context, swiped.recognition, swiped.word)
        settled(swiped, if (swiped.chosen) "picked" else "kept", swiped.word)
    }

    /** Sharing's count of how a swiped word settled, by its length, and whether a join or a quick pair kept apart was redone. */
    private fun settled(swiped: Composition.Swiped, how: String, word: String) {
        if (!field.learning) return
        count("swipe.$how.${lengthBand(word)}")
        if (how == "kept") return
        if (swiped.recognition === joinedReading) count("join.undone")
        if (swiped.recognition === keptApartReading) count("join.keptApart.redone")
    }

    /** The field is closing with a swiped word that was not chosen from the strip: only data sharing hears of it. */
    private fun leaveKept(swiped: Composition.Swiped) {
        if (swiped.finalised) return
        swiped.finalised = true
        if (stillAsSwiped(swiped)) {
            words.keptAtEnd(swiped.swipe, swiped.context, swiped.recognition, swiped.word)
            settled(swiped, "kept", swiped.word)
        }
    }

    /**
     * The app emptied the field, as it does when it sends. Every other change from outside, such as the user selecting
     * text to delete or cut it, has already ended the swiped word, so a swiped word still here was the last thing in the
     * field, just as it was swiped, when the field was sent. Only data sharing hears of it, as in [leaveKept].
     */
    private fun sentWithField() {
        val swiped = composition as? Composition.Swiped ?: return
        if (swiped.finalised || swiped.chosen) return
        swiped.finalised = true
        val asSwiped = field.learning && selectionConfirmed && selection == swiped.snapshot.selection && swiped.snapshot.available
            && !swiped.snapshot.selected && swiped.snapshot.before?.endsWith(swiped.inserted) == true
        if (asSwiped) {
            words.keptAtEnd(swiped.swipe, swiped.context, swiped.recognition, swiped.word)
            settled(swiped, "kept", swiped.word)
        }
    }

    /** The field allows learning, and the text is just as the swipe left it: the word was kept. */
    private fun stillAsSwiped(swiped: Composition.Swiped) = field.learning && selectionConfirmed && snapshot() == swiped.snapshot
        && swiped.snapshot.available && !swiped.snapshot.selected && swiped.snapshot.before?.endsWith(swiped.inserted) == true

    private fun observe(text: String) {
        val corrects = field.autocorrect && autocorrect != null
        val shorthand = field.autocorrect && shorthandOnly != null
        if (corrects) autocorrect?.using?.invoke() else if (shorthand) shorthandOnly?.using?.invoke()
        if (!field.learning && !corrects && !shorthand && !capitalsOn() || selection.start < 0 || selection.end < 0) {
            manualWord.clear()
            return
        }
        manualWord.edit(text, null, false)
    }

    /** Swipes and tap keys join the text with no space after some characters, so the word before them is not finished. */
    private fun startsNewWord(before: String) = SwipeTyping.prefix(before).isNotEmpty()

    private fun completeManualWord(anchor: Snapshot): String? {
        val continuesWord = anchor.after?.firstOrNull()?.let { it.isLetter() || it == '\'' || it == '’' } == true
        if (!field.learning || !anchor.knownSelection || anchor.selected
            || correcting != null && (anchor != editSnapshot || continuesWord)) {
            manualWord.clear()
            return null
        }
        val before = anchor.before
        return manualWord.edit(" ", before, before != null && before.length < Editor.CONTEXT_LENGTH)
    }

    /** A deleted space only waits. Once a letter of the word goes, the word was a mistake. */
    private fun forgetIfDeleted(typed: Learned) {
        val after = editSnapshot ?: return
        if (!after.knownSelection || after.selected) return
        if (after.selection.end >= typed.end) lastLearned = Learned(typed.word, typed.end, after, typed.held)
        else if (!typed.held) words.untyped(typed.word)
        else if (heldWord == typed.word) heldWord = null
    }

    /** Notes where [word] ends in the text, so that deleting it straight away can take it back. */
    private fun rememberLearned(word: String, held: Boolean) {
        lastLearned = null
        val anchor = snapshot()
        val before = anchor.before ?: return
        if (!anchor.knownSelection || anchor.selected) return
        val index = before.lastIndexOf(word)
        if (index < 0) return
        val tail = before.substring(index + word.length)
        if (tail.length > 2 || tail.any { it.isLetterOrDigit() || it == '\'' || it == '’' }) return
        lastLearned = Learned(word, anchor.selection.end - tail.length, anchor, held)
    }

    private fun typeWord(word: String, rememberCase: Boolean) {
        // A word is learned in its own case, never the one a sentence start or Caps Lock gave it: see [WordCase]. The text before
        // it says whether it stood at a sentence start.
        val before = snapshot().before
        val index = before?.lastIndexOf(word) ?: -1
        words.typed(WordCase.kept(word, if (index < 0) null else before!!.substring(0, index), false), rememberCase)
        rememberLearned(word, held = false)
    }

    private fun learnWord(word: String?, correction: Composition.Swiped?, rememberCase: Boolean = true) {
        if (!field.learning || word.isNullOrEmpty()) return
        if (correction == null) typeWord(word, rememberCase)
        else if (!word.equals(correction.word, ignoreCase = true)) {
            words.corrected(correction.swipe, correction.context, correction.recognition, word)
            settled(correction, "retyped", word)
            // The engine only counts a correction that resembles the swipe; the word was still typed.
            typeWord(word, rememberCase)
        } else if (correction.chosen) {
            words.chosen(correction.swipe, correction.context, correction.recognition, word)
        }
    }

    private fun corrector(): TypedCorrector? = autocorrect?.takeIf { field.autocorrect }?.corrector

    /** The word data for the shorthand step alone, while Fix typos is off. See [shorthandOnly]. */
    private fun shorthandCorrector(): TypedCorrector? = shorthandOnly?.takeIf { field.autocorrect }?.corrector

    /**
     * Whether "i" and its contractions get their capital here. That's any field of plain text, even where typo fixes are off
     * or before their word data has loaded, but never in a password, an address or exact typing: the fields that get a
     * typed mark's space ([Field.markSpaces]). Autocorrect or automatic capitals must be on.
     */
    private fun capitalsOn() = field.markSpaces && !field.exact && (autocorrect != null || autoCapitalise())

    /** "i" as "I", or "i'm" as "I'm", after [before], unless Backspace took this one's capital back. */
    private fun capitalI(word: String, before: String): TypedCorrector.Fix? {
        if (!capitalsOn() || !fixOn(FixKind.CAPITAL_I) || TypedCorrector.isInsideAddress(before + word) || keptLowercase(word, before)) return null
        return TypedCorrector.capitalI(word)?.let { TypedCorrector.Fix(word, it) }
    }

    /**
     * For the debug log (#105): why the typed [word] after [before], which can only be right with an apostrophe ("im") or may
     * want one ("ill"), ended at [end] with none. Other words log nothing.
     */
    private fun skipped(word: String, before: String, end: String) {
        val log = fixLog ?: return
        val waits = ApostropheContext.isTarget(word)
        if (!waits && !com.titankeys.autocorrect.NoisyChannel.isBareContraction(word)) return
        val corrector = corrector()
        val reason = when {
            autocorrect == null -> "Fix typos is off"
            !field.autocorrect -> "this field turns fixes off"
            corrector == null -> "the word data hasn't loaded"
            waits -> if (corrector.awaitsApostrophe(word, before)) "it waits for the words after it" else "it may not wait here"
            else -> corrector.contractionSkipped(word, before) ?: "it's blocked, refused or hidden from the bar"
        }
        log("\"$word\" at $end kept: $reason")
    }

    /** For the debug log (#105): a Space or mark [end] ended the typed word [ending] at [anchor] with no [fix]. Says why. */
    private fun noteEnded(ending: String?, fix: TypedCorrector.Fix?, anchor: Snapshot, end: String) {
        if (fixLog == null || fix != null) return
        if (ending != null) skipped(ending, anchor.before.orEmpty().dropLast(ending.length), end)
        else if (corrector() != null) lostTrack(anchor, end)
    }

    /** For the debug log: why the word that a Space or mark ended at [anchor] wasn't followed as typed, so nothing could fix it. */
    private fun lostTrack(anchor: Snapshot, end: String) {
        val log = fixLog ?: return
        val before = anchor.before
        val word = before?.let(words::prefix).orEmpty()
        if (word.isEmpty() || correcting != null) return
        val raw = manualWord.current()
        val reason = when {
            !anchor.available -> "the app gave no text"
            !anchor.knownSelection -> "the cursor isn't known"
            anchor.selected -> "text is selected"
            raw.isEmpty() -> "its letters weren't followed"
            !before!!.endsWith(raw, ignoreCase = true) -> "the text differs from the letters typed (\"$raw\")"
            else -> "it isn't a whole typed word"
        }
        log("\"$word\" at $end not followed: $reason")
    }

    /** Whether [word] after [before] is the "i" whose capital Backspace took back, see [lowercaseI]. */
    private fun keptLowercase(word: String, before: String) =
        TypedCorrector.capitalI(word) != null && lowercaseI == (before + word).takeLast(Editor.CONTEXT_LENGTH)

    /**
     * The typed word that ends at the cursor, as it stands in the text. Null if the text there is anything else, or, unless
     * [anyway], if nothing may change it.
     */
    private fun typedWordAt(anchor: Snapshot, anyway: Boolean = false): String? {
        val before = anchor.before
        if (!anyway && corrector() == null && shorthandCorrector() == null && !capitalsOn() || before == null || !anchor.available || !anchor.knownSelection || anchor.selected) return null
        if (anchor.after?.firstOrNull()?.let { it.isLetter() || it == '\'' || it == '’' } == true) return null
        val raw = manualWord.current()
        val start = before.length - raw.length
        if (raw.isEmpty() || start < 0 || !before.regionMatches(start, raw, 0, raw.length, ignoreCase = true)) return null
        if (if (start == 0) before.length >= Editor.CONTEXT_LENGTH else !before[start - 1].isWhitespace()) return null
        val word = before.substring(start).trimStart(*WORD_OPENERS)
        return word.takeIf { it.isNotEmpty() && it.all { letter -> letter.isLetterOrDigit() || letter == '\'' || letter == '’' } }
    }

    /** The typed word that this space or mark ends, if autocorrect may look at it. */
    private fun endingWord(anchor: Snapshot, correction: Composition.Swiped?): String? {
        settleRestoredWord(anchor)
        return if (correction == null) typedWordAt(anchor) else null
    }

    /** A word that Backspace put back counts as kept if it stays as it was when the next word starts or ends. */
    private fun settleRestoredWord(anchor: Snapshot) {
        val word = restoredWord ?: return
        restoredWord = null
        val before = anchor.before.orEmpty()
        val start = before.length - word.length
        if (start >= 0 && before.endsWith(word) && (start == 0 || !before[start - 1].isLetterOrDigit())) {
            if (field.learning) autocorrect?.keep(word, before.take(start))
        } else autocorrect?.notKept(word)
    }

    private fun findFix(word: String, anchor: Snapshot): TypedCorrector.Fix? {
        val before = anchor.before ?: return null
        protectAt(anchor, word.length)
        guideFix(word, before)?.let { return it }
        val corrector = corrector()
        if (keptLowercase(word, before.dropLast(word.length))) return null
        // Without the word data, only "i" changes. With Fix typos off, shorthand still spells out.
        val fix = (if (corrector != null) corrector.check(word, before.dropLast(word.length), endedWord?.word)
            else shorthandCorrector()?.shorthandFix(word, before.dropLast(word.length)) ?: capitalI(word, before.dropLast(word.length)))
            ?: return null
        // A word hidden from the bar while it waits to be forgotten isn't put in by Space either (#98).
        return fix.takeIf { mayUseFix(it, anchor) }
    }

    /**
     * Tells autocorrect that the word it looks at next starts [fromEnd] characters before [anchor]'s cursor, so an undo protects only
     * the occurrences of its word that were in the text at the undo, not new ones (owner, 2026-12-02, [Autocorrect.protectAt]).
     */
    private fun protectAt(anchor: Snapshot, fromEnd: Int) {
        val position = if (anchor.knownSelection) anchor.selection.end - fromEnd else -1
        // Where the cursor isn't known, the text before the word counts the occurrences before it instead.
        val before = anchor.before?.takeIf { fromEnd in 0..it.length }?.dropLast(fromEnd)
        autocorrect?.protectAt(position, before)
        shorthandOnly?.protectAt(position, before)
    }

    /** Where in [text] the word before its last word starts: the word that a second look ([TypedCorrector.review]) may change. */
    private fun previousWordStart(text: String): Int {
        fun wordLetter(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
        var at = text.length
        while (at > 0 && !wordLetter(text[at - 1])) at--
        while (at > 0 && wordLetter(text[at - 1])) at--
        while (at > 0 && !wordLetter(text[at - 1])) at--
        while (at > 0 && wordLetter(text[at - 1])) at--
        return at
    }

    private fun mayUseFix(fix: TypedCorrector.Fix, anchor: Snapshot) =
        anchor.before?.endsWith(fix.typed) == true && allowedFix(fix) && fix.word.lowercase() !in hidden

    /**
     * Whether [fix] may go in: its words must not be blocked, and the fix not refused. A fix that only changes the capitals puts in
     * no new word, so a blocked word can't stop it: Blocked words keys "I" as "i", and with "i" blocked, a lone "i" stayed small
     * while "i'm" became "I'm" (owner, 2026-11-12). Blocking a word keeps it off the bar; it never stops what you type being fixed.
     */
    private fun allowedFix(fix: TypedCorrector.Fix) =
        (fix.word.equals(fix.typed, ignoreCase = true) || fix.word.split(' ').all(words::allowed)) && words.fixAllowed(fix.typed, fix.word)

    /**
     * In the guide's typing text, a typo close to the word that the text has next always becomes that word: its first lesson is that
     * Space fixes typos, so it never misses one (owner, 2026-11-11). Close is up to half the word's letters wrong. Only in the
     * guide's field, where [intended] knows the word.
     */
    private fun guideFix(word: String, before: String): TypedCorrector.Fix? {
        if (word.isEmpty() || !before.endsWith(word) || !word.all(Char::isLetter)) return null
        val wanted = intended(before.dropLast(word.length)) ?: return null
        if (word.equals(wanted, ignoreCase = true)) {
            // The slide about the bar: a word typed right comes out wrong, on purpose, and the right one waits on the bar, where
            // the guide points at it (owner, v5). The typed word is unknown, so the bar offers words for it: see [predict].
            val slip = nearMiss(word) ?: return null
            guidePlaced(GUIDE_PLACE, wanted)
            return TypedCorrector.Fix(word, slip)
        }
        // The first slide: whatever was typed becomes the word, however far off (owner, v5).
        if (!forceFix() && TypedCorrector.editDistance(word, wanted) > maxOf(1, wanted.length / 2)) return null
        val fixed = if (word.first().isUpperCase()) wanted.replaceFirstChar(Char::uppercaseChar) else wanted
        return TypedCorrector.Fix(word, fixed)
    }

    /**
     * Runs once the space or mark [mark] that ended the typed word [word] is in the text. It offers [fix] for undo or,
     * if the first check found none, checks again with the word on each side known. Then a word that waits for the words after
     * it to get its apostrophe may be ready. Returns null if an edit failed.
     */
    private fun wordEnded(word: String?, fix: TypedCorrector.Fix?, mark: String, completed: String?): Ended? {
        val ended = endWord(word, fix, mark, completed) ?: return null
        if (word != null || completed != null) onWordTyped()
        if (word != null && fix == null) awaitApostrophe(word, mark)
        // A box that started its input again mid-word, or gives no text after the cursor (the Claude app's, 2026-12-02), loses
        // track of the letters typed, so no word ends here: the word the text now ends with may still wait for its apostrophe.
        else if (word == null && (restartedInBox || appBehind || !snapshot().available)) catchUpApostrophes(snapshot(), 1)
        restartedInBox = false
        // A small "i" a few words back gets its capital, before the waiting words are looked at, which find themselves by
        // the text before them.
        lateCapitalI()
        checkApostrophes()
        return ended
    }

    /** The box started its input again since the last word ended: the letters of the word being typed weren't all seen. */
    private var restartedInBox = false

    private fun endWord(word: String?, fix: TypedCorrector.Fix?, mark: String, completed: String?): Ended? {
        val autocorrect = autocorrect
        val corrector = corrector()
        // A fix is offered for undo even without the word data, as "i" gets its capital then too.
        if (fix != null && word != null) {
            onAutocorrect?.invoke()
            onFixed?.invoke(fix.typed, fix.word)
            val typedMark = mark.trimEnd()
            offerUndo(fix.word + mark, fix.typed + typedMark, fix.typed, typedMark.isNotEmpty())
            val last = fix.word.substringAfterLast(' ')
            endedWord = EndedWord(last, fix.typed.takeIf { ' ' !in fix.word && ' ' !in it })
            learnHeldWord()
            if (field.learning) {
                autocorrect?.recent?.record(last)
                words.typed(fix.word, false)
            }
            return Ended(true, null)
        }
        if (autocorrect == null || corrector == null || word == null) {
            endedWord = null
            learnHeldWord()
            return Ended(false, completed)
        }
        val anchor = snapshot()
        val text = anchor.before.orEmpty()
        protectAt(anchor, text.length - previousWordStart(text))
        val review = corrector.review(text.takeLast(REVIEW_LENGTH), text.length >= REVIEW_LENGTH, endedWord, word, true)
            ?.takeIf { anchor.available && !anchor.selected && text.endsWith(it.original) && words.allowed(it.fix)
                && words.fixAllowed(it.word, it.fix) }
        if (review != null) {
            if (!replaceBehind(Composition.None, anchor, EditCause.Autocorrect, review.original.length, review.replaced)) return null
            onAutocorrect?.invoke()
            onFixed?.invoke(review.original, review.replaced)
            offerUndo(review.replaced, review.original, review.word, true)
            if (review.word.equals(heldWord, ignoreCase = true)) heldWord = null
            if (field.learning) words.typed(review.fix, false)
        } else onFixed?.invoke(word, word)
        learnHeldWord()
        val latest = if (review?.reviewedLast == true) review.fix else word
        endedWord = EndedWord(latest, null)
        if (field.learning) autocorrect.recent.record(latest)
        if (review?.reviewedLast == true) return Ended(true, null)
        return Ended(review != null, completed.takeUnless { hold(it, corrector) })
    }

    /**
     * The typed [word] that [mark] just ended may wait for the words after it: "its" is "it's" in "its going", which only the
     * next-word model can tell once those words are in (owner's apostrophe study, 2026-11-11).
     */
    private fun awaitApostrophe(word: String, mark: String) {
        val anchor = snapshot()
        val before = anchor.before
        if (before == null) {
            if (ApostropheContext.isTarget(word)) fixStage("skipped", null, "no text read")
            return
        }
        if (before.endsWith(mark)) awaitApostropheAt(word, before.length - mark.length - word.length, anchor)
        // An app that hasn't shown the mark yet (Compose): the word ends the text read.
        else if (before.endsWith(word)) awaitApostropheAt(word, before.length - word.length, anchor)
        else if (ApostropheContext.isTarget(word)) fixStage("skipped", null, "text read doesn't end with the word")
    }

    /**
     * A swiped word waits too, as a typed one does: the swipe picked it from the words before it only, and the words after often
     * tell ("its going"). Only the swipe's own pick: a word chosen from the bar is the user's (owner, 2026-11-16).
     */
    private fun awaitSwipedApostrophe(swiped: Composition.Swiped, anchor: Snapshot) {
        val before = anchor.before ?: return
        if (swiped.chosen || !swiped.trailingSpace || anchor != swiped.snapshot || !before.endsWith(swiped.tail)) return
        awaitApostropheAt(swiped.word, before.length - swiped.tail.length, anchor)
    }

    /**
     * The first waiting word whose last needed word is being typed: the model is asked as if a space ended that word here, so
     * the answer is ready when the space comes, and [checkApostrophes] puts it in at once if the words are the same. Another
     * letter makes it ask again, once the answer before is back. With [coming], the text before the cursor as a swipe is about to
     * leave it, the model is asked with that text, so a swiped last word's answer is on its way as the word goes in.
     */
    private fun askAhead(coming: String? = null) {
        val corrector = corrector() ?: return
        val before = coming ?: snapshot().let { anchor -> if (anchor.selected) return else anchor.before ?: return }
        for (target in apostropheTargets) {
            if (target.asking || target.answer != null) continue
            val offset = locate(target, before) ?: continue
            val rest = before.takeLast(offset).substring(target.word.length)
            val now = corrector.apostropheFollowing(rest)
            // A swipe's whole word, with its space, may complete the words at once: asked as it goes in, not after.
            val guess = (if (coming != null && now is ApostropheContext.Following.Ready) now
                else if (now != ApostropheContext.Following.Wait) continue
                else corrector.apostropheFollowing("$rest ")) as? ApostropheContext.Following.Ready ?: continue
            if (guess.marked || target.ahead?.after == guess.after || target.aheadFor == guess.after) return
            // The latest letters win: an ask with the letters before, still waiting for the engine, is dropped before it runs.
            target.aheadFor = guess.after
            // A swipe's ask is timed from its lift; a typed word's goes out letter by letter, before any word ends.
            fixStage("asked ahead", target, lag = coming != null)
            val textBefore = before.dropLast(offset)
            askModel(corrector, target, textBefore, guess.after, false) { fixed, counts ->
                target.aheadFor = null
                fixStage("ahead answered", target, if (fixed == null || fixed == target.word) "keep" else "change", extra = counts)
                if (target !in apostropheTargets) return@askModel
                target.ahead = ApostropheAnswer(guess.after, fixed)
                // The space may have come meanwhile, or more letters: either the answer goes in, or it's asked again.
                if (!hasPendingInput) checkApostrophes()
                if (target in apostropheTargets && target.answer == null) askAhead()
            }
            return
        }
    }

    /**
     * Asks the model whether [target]'s word wants its apostrophe, with [textBefore] before it and the words [after] it, on the
     * engine's thread, as [target]'s newest ask. An ask that a newer one replaced before the engine got to it doesn't run the model,
     * and an answer to a replaced ask is dropped, so it never goes in over newer text: [answered] gets only the newest ask's answer,
     * with the model's runs and kept runs for the log (" runs=N cached=M", or nothing where they aren't known).
     */
    private fun askModel(corrector: TypedCorrector, target: ApostropheTarget, textBefore: String, after: String, marked: Boolean,
                         answered: (fixed: String?, counts: String) -> Unit) {
        val ask = ++target.asks
        var ran = false
        var counts = ""
        words.background({
            if (target.asks != ask) null
            else {
                ran = true
                corrector.apostropheRunCounts()
                corrector.contextApostrophe(textBefore, target.word, after, marked).also {
                    counts = corrector.apostropheRunCounts()?.let { (runs, cached) -> " runs=$runs cached=$cached" }.orEmpty()
                }
            }
        }) { fixed ->
            if (target.asks != ask) fixStage("dropped", target, if (ran) "a newer ask replaced it" else "a newer ask came before it ran")
            else answered(fixed, counts)
        }
    }

    /** Sets [word], at [start] in [anchor]'s text before the cursor, to wait for the words after it, if it's one that may. */
    private fun awaitApostropheAt(word: String, start: Int, anchor: Snapshot) {
        val corrector = corrector() ?: return
        val before = anchor.before ?: return
        val target = ApostropheContext.isTarget(word)
        // Only the text before the cursor is needed: some boxes give none after it.
        if (anchor.selected) {
            if (target) fixStage("skipped", null, "text selected")
            return
        }
        if (start < 0 || !before.regionMatches(start, word, 0, word.length) || start > 0 && !before[start - 1].isWhitespace()) {
            if (target) fixStage("skipped", null, "word not in the text read")
            return
        }
        val textBefore = before.substring(0, start)
        protectAt(anchor, before.length - start)
        val skipped = if (intended(textBefore) != null) "guide" else corrector.apostropheSkipped(word, textBefore)
        if (skipped != null) {
            if (target) fixStage("skipped", null, skipped)
            return
        }
        val (context, whole) = contextOf(textBefore)
        if (apostropheTargets.any { it.word == word && it.context == context }) return
        // Its place, where the cursor is known: only to tell which waiting words an edit before them changes.
        val at = if (anchor.knownSelection) anchor.selection.end - (before.length - start) else -1
        val queued = ApostropheTarget(word, at, context, whole)
        apostropheTargets += queued
        fixStage("queued", queued)
        if (apostropheTargets.size > MAX_APOSTROPHE_TARGETS) apostropheTargets.removeAt(0).let { fixStage("skipped", it, "too many waiting") }
    }

    /**
     * Asks the model about the first waiting word whose words after it are in: two words, or fewer where a . ! ? or line break ends
     * the sentence. The answer comes back from the engine's thread, and goes in only if nothing changed meanwhile. A word whose
     * text moved or changed is let go.
     */
    private fun checkApostrophes() {
        if (apostropheTargets.isEmpty()) return
        val corrector = corrector() ?: return
        val anchor = snapshot()
        val before = anchor.before
        // A read that failed is no reason to let the words go: they're looked at again with the next text (Compose boxes, as
        // Claude's and ChatGPT's, answer late and sometimes not at all).
        if (before == null || anchor.selected) return
        // Every edit the keyboard made is in the app's text: what it reads now is what the field holds. A box that sends no cursor
        // reports (the Claude app's) never empties the expected ones, so a text read back as the last edit left it counts too.
        val settled = !hasPendingInput && (expectedSelections.isEmpty() || editSnapshot?.before == before)
        for (target in apostropheTargets.toList()) {
            val offset = locate(target, before)
            if (offset == null) {
                // Not found in a text that is up to date: the word changed or went. In one still catching up, wait.
                if (settled) {
                    forget(target)
                    fixStage("skipped", target, "word gone from the text")
                }
                continue
            }
            val tail = before.takeLast(offset)
            val following = corrector.apostropheFollowing(tail.substring(target.word.length))
            if (following == ApostropheContext.Following.Wait) continue
            if (following !is ApostropheContext.Following.Ready) {
                if (settled) {
                    forget(target)
                    fixStage("skipped", target, "joined to the next word")
                }
                continue
            }
            val answer = target.answer
            if (answer != null && answer.after != following.after) {
                // The words it was asked with changed: ask again, a few times at most (#105).
                target.answer = null
                fixStage("asked again", target, "the words after it changed")
                if (++target.late > MAX_LATE_ANSWERS) {
                    forget(target)
                    fixStage("skipped", target, "the words after it kept changing")
                    fixLog?.invoke("\"${target.word}\" kept: the words after it kept changing")
                    continue
                }
            } else if (answer != null) {
                // The answer goes in only once the app has every edit the keyboard sent, so the text read is the field's own: a
                // letter typed while the model worked was lost when an answer went in over a text that didn't have it yet
                // (owner's phone, ChatGPT, 2026-12-02: "it ate my w"). Until then it waits, and goes in at the app's next report.
                if (!settled) {
                    fixStage("waiting", target, "the app hasn't shown every edit yet")
                    return
                }
                applyAnswer(target, answer, tail, anchor)
                checkApostrophes()
                return
            }
            // Asked ahead with these very words, while the last of them was being typed: that answer is this one (owner, 2026-12-03:
            // the fix came 0.4 s after the space).
            val ahead = target.ahead
            if (answer == null && ahead != null && ahead.after == following.after) {
                target.ahead = null
                target.answer = ahead
                fixStage("answered ahead", target, if (ahead.fixed == null || ahead.fixed == target.word) "keep" else "change")
                checkApostrophes()
                return
            }
            // Its answer is on its way, asked ahead or now.
            if (target.asking || answer == null && target.aheadFor == following.after) return
            target.asking = true
            // An ask ahead for other words is replaced: it no longer runs if the engine hasn't got to it yet.
            target.aheadFor = null
            val textBefore = before.dropLast(offset)
            fixStage("asked", target, if (following.marked) "at a mark" else null)
            askModel(corrector, target, textBefore, following.after, following.marked) { fixed, counts ->
                target.asking = false
                fixStage("answered", target, if (fixed == null || fixed == target.word) "keep" else "change", extra = counts)
                if (target !in apostropheTargets) return@askModel
                // Kept with the words it was asked with, and put in as soon as the text allows: at once if nothing was typed
                // meanwhile, else as the app reports the keys typed since. Never left for the next key (owner, 2026-12-02).
                target.answer = ApostropheAnswer(following.after, fixed)
                if (!hasPendingInput) checkApostrophes()
            }
            return
        }
    }

    /**
     * [target] is decided by [answer]: its fix goes in, at the start of [tail], the text up to the cursor in [anchor], or it's kept.
     * With [confirm] false, the caller confirms the text with the app. True if the text changed.
     */
    private fun applyAnswer(target: ApostropheTarget, answer: ApostropheAnswer, tail: String, anchor: Snapshot,
                            confirm: Boolean = true): Boolean {
        forget(target)
        val fixed = answer.fixed
        if (fixed != null && fixed != target.word && words.allowed(fixed) && words.fixAllowed(target.word, fixed)) {
            val applied = addApostrophe(target, fixed, tail, anchor, confirm)
            if (applied) fixStage("applied", target, lag = true) else fixStage("skipped", target, "the edit failed")
            return applied
        }
        fixStage("skipped", target, if (fixed == null || fixed == target.word) "model kept it" else "fix refused")
        fixLog?.invoke("\"${target.word}\" kept: the model wasn't sure enough, had too few words, or the fix is refused")
        return false
    }

    /**
     * Straight after a swipe's edit: the first waiting word whose words after it are in, if its answer for those very words is
     * already in hand (asked ahead, or asked before a joined piece changed nothing), is decided now, in the same turn as the swiped
     * word, so the fix doesn't wait for the app to confirm the swipe. Only where the text the keyboard edits is certain: the swipe's
     * edit read back as sent, nothing queued behind it and no app behind (Compose boxes). Elsewhere, and when the answer is still on
     * its way, [checkApostrophes] decides it as before, once the app has every edit. The caller confirms the text. True if the
     * text changed.
     */
    private fun applyAnswerInHand(): Boolean {
        if (apostropheTargets.isEmpty() || appBehind || hasPendingInput) return false
        val corrector = corrector() ?: return false
        val anchor = snapshot()
        val before = anchor.before ?: return false
        if (!anchor.available || anchor.selected || !anchor.knownSelection || editSnapshot?.before != before) return false
        for (target in apostropheTargets) {
            val offset = locate(target, before) ?: continue
            val tail = before.takeLast(offset)
            val following = corrector.apostropheFollowing(tail.substring(target.word.length))
            if (following == ApostropheContext.Following.Wait) continue
            if (following !is ApostropheContext.Following.Ready || target.asking) return false
            val answer = target.answer?.takeIf { it.after == following.after } ?: target.ahead?.takeIf { it.after == following.after }
                ?: return false
            if (answer === target.ahead) {
                target.ahead = null
                target.answer = answer
                fixStage("answered ahead", target, if (answer.fixed == null || answer.fixed == target.word) "keep" else "change")
            }
            return applyAnswer(target, answer, tail, anchor, confirm = false)
        }
        return false
    }

    /**
     * Where [target]'s word is in [before], the text up to the cursor, as how far from its end: found by the word and the text
     * just before it, not by a cursor position, as Compose boxes report their cursor late. Null when it isn't there.
     */
    private fun locate(target: ApostropheTarget, before: String): Int? {
        val word = target.word
        var from = before.length - word.length - 1
        while (from >= 0) {
            val at = before.lastIndexOf(word, from)
            if (at < 0) break
            val next = before[at + word.length]
            val ends = !next.isLetterOrDigit() && next != '\'' && next != '’'
            val starts = at == 0 || before[at - 1].isWhitespace()
            val context = before.substring(0, at)
            if (ends && starts && if (target.whole) context == target.context else context.endsWith(target.context))
                return before.length - at
            from = at - 1
        }
        // A word that began the text when it was typed ("Its not doing well."), in a box whose text before it reads differently now
        // (a leading line or character the box keeps to itself): the last such word that the text still has.
        // Only where it still starts the text, past any spaces: an edited first word never sends its fix to a later copy (code
        // review, 2026-12-03).
        if (target.whole && target.context.isEmpty()) {
            val at = before.indexOfFirst { !it.isWhitespace() }
            if (at >= 0 && before.length > at + word.length && before.startsWith(word, at) &&
                before[at + word.length].let { !it.isLetterOrDigit() && it != '\'' && it != '’' })
                return before.length - at
        }
        return if (target.restarted) relocate(target, before) else null
    }

    /**
     * [target]'s word found again after its box restarted (Reddit's, Claude's), when the text before it no longer reads as it did
     * (owner's phone, 2026-12-03: "kept: the box restarted", then "word gone from the text"): a box may read its text back with a
     * line or character it keeps to itself, or with less of it. Found by the word itself and the word before it (or none, at the
     * start), among the last few words only, latest first. Its text before it is then taken as it reads now, so it's found as
     * usual from here on.
     */
    private fun relocate(target: ApostropheTarget, before: String): Int? {
        fun wordLetter(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
        fun lastWord(text: String) = text.trimEnd { !wordLetter(it) }.takeLastWhile(::wordLetter)
        val lead = lastWord(target.context)
        var end = before.length
        repeat(RELOCATE_WORDS) {
            while (end > 0 && !wordLetter(before[end - 1])) end--
            var start = end
            while (start > 0 && wordLetter(before[start - 1])) start--
            if (start == end) return null
            // Only a word that has ended, as the word itself, with a space or the text's start before it.
            if (end < before.length && before.substring(start, end) == target.word && (start == 0 || before[start - 1].let { c ->
                    c.isWhitespace() || Character.getType(c) == Character.FORMAT.toInt() }) &&
                lastWord(before.substring(0, start)).equals(lead, ignoreCase = true)) {
                contextOf(before.substring(0, start)).let { (context, whole) -> target.context = context; target.whole = whole }
                return before.length - start
            }
            end = start
        }
        return null
    }

    /** [target] is decided or let go: it no longer waits, and the same word isn't picked up again later ([catchUpApostrophes]). */
    private fun forget(target: ApostropheTarget) {
        apostropheTargets.remove(target)
        decidedTargets.addLast(target.context + "\u0000" + target.word)
        if (decidedTargets.size > MAX_DECIDED) decidedTargets.removeFirst()
    }

    /**
     * The app's text has caught up after edits it hadn't shown when the keyboard read it ([appBehind]): a Space or a mark that
     * ended a waiting word ("its") then found the word missing, and the word never waited (owner's phone, the Claude app,
     * 2026-12-02: no fix at all). The last few words are looked at again now, and a word that may want its apostrophe waits.
     */
    private fun catchUpApostrophes(anchor: Snapshot, words: Int = CATCH_UP_WORDS) {
        val before = anchor.before ?: return
        if (corrector() == null || anchor.selected) return
        var end = before.length
        repeat(words) {
            while (end > 0 && !before[end - 1].isLetterOrDigit()) end--
            var start = end
            while (start > 0 && (before[start - 1].isLetterOrDigit() || before[start - 1] == '\'' || before[start - 1] == '’')) start--
            if (start == end) return
            // Only a word that has ended: something follows it.
            if (end < before.length) {
                val word = before.substring(start, end)
                val context = before.substring(0, start)
                val key = contextOf(context).first + "\u0000" + word
                // Not one that already waits, by its text before it or found again after a restart ([relocate]).
                if (ApostropheContext.isTarget(word) && key !in decidedTargets && apostropheTargets.none {
                        it.word == word && (it.context == contextOf(context).first || locate(it, before) == before.length - start) })
                    awaitApostropheAt(word, start, anchor)
            }
            end = start
        }
    }

    /** The text before a waiting word that finds it again ([locate]): its last few characters, or all of it when short. */
    private fun contextOf(textBefore: String) = textBefore.takeLast(CONTEXT_CHARS) to (textBefore.length <= CONTEXT_CHARS)

    /** Puts [fixed] in place of [target]'s word at the start of [tail], the text up to the cursor. Backspace straight after puts it back. */
    private fun addApostrophe(target: ApostropheTarget, fixed: String, tail: String, anchor: Snapshot, confirm: Boolean = true): Boolean {
        if (!replaceEarlierWord(target.word, fixed, tail, anchor)) return false
        if (field.learning) words.typed(fixed, false)
        val change = fixed.length - target.word.length
        for (later in apostropheTargets) if (later.start > target.start) later.start += change
        if (confirm) confirmState(snapshot())
        return true
    }

    /**
     * Puts [fixed] in place of [word] at the start of [tail], the text up to the cursor, with Backspace straight after putting it
     * back. Waiting words after it are found by the text before them, which this changed: that text is read again, at the same
     * distance from the cursor, which the change before it didn't move. False if the edit failed.
     */
    private fun replaceEarlierWord(word: String, fixed: String, tail: String, anchor: Snapshot): Boolean {
        val replaced = fixed + tail.substring(word.length)
        val laterOffsets = anchor.before?.let { old -> apostropheTargets.map { it to locate(it, old) } }.orEmpty()
        invalidate(false)
        if (!replaceBehind(composition, anchor, EditCause.Autocorrect, tail.length, replaced)) return false
        onAutocorrect?.invoke()
        offerUndo(replaced, tail, word, true)
        snapshot().before?.let { now ->
            for ((later, offset) in laterOffsets) if (offset != null && offset < tail.length && offset <= now.length)
                contextOf(now.dropLast(offset)).let { (context, whole) -> later.context = context; later.whole = whole }
        }
        return true
    }

    /**
     * The text before the cursor when Enter last sent or left this box. A small "i" in it is the sent message's, as typed, so
     * [lateCapitalI] never reaches back into it (owner, 2026-12-01: a sent message gets no fix).
     */
    private var sentText: String? = null

    /**
     * A small "i" (or "i'm", "i'll" ...) in the last few words that kept its small letter as it was typed gets its capital now,
     * once a word after it has ended, as the earlier-words fix does for a missing apostrophe (owner's phone, 2026-12-03: "when i
     * upgraded" stayed small). The capital as the "i" ends can miss: a swiped "i", or one whose letters the keyboard lost track of
     * in a box that restarts its input or shows its edits late. Only where the "i" itself would have got its capital
     * ([capitalI]): never one Backspace took it back from, nor one in an address, a URL, an email, "i.e." or code. Backspace
     * straight after puts it back. Only once the app has every edit, so the text read is the field's own.
     */
    private fun lateCapitalI() {
        if (!capitalsOn() || !fixOn(FixKind.CAPITAL_I)) return
        val started = System.nanoTime() / 1_000_000
        val anchor = snapshot()
        val before = anchor.before ?: return
        if (!anchor.available || anchor.selected || !anchor.knownSelection || hasPendingInput) return
        if (expectedSelections.isNotEmpty() && editSnapshot?.before != before) return
        // Never into a sent message, nor into a swiped word still showing: its own choices may still replace it.
        val floor = sentText?.takeIf { before.startsWith(it) }?.length ?: 0
        val showing = (composition as? Composition.Swiped)?.let { before.length - it.inserted.length } ?: before.length
        fun wordLetter(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’'
        var end = before.length
        for (look in 1..LATE_CAPITAL_WORDS) {
            while (end > 0 && !wordLetter(before[end - 1])) end--
            var start = end
            while (start > 0 && wordLetter(before[start - 1])) start--
            if (start == end || start < floor) return
            val word = before.substring(start, end)
            val fixed = TypedCorrector.capitalI(word)
            val textBefore = before.substring(0, start)
            val fix = fixed?.let { TypedCorrector.Fix(word, it) }
            if (fix != null && start < showing && lateCapitalAllowed(before, start, end) && !keptSmall(before.substring(0, end)) &&
                !keptLowercase(word, textBefore) && intended(textBefore) == null && allowedFix(fix) && fix.word.lowercase() !in hidden) {
                if (!replaceEarlierWord(word, fix.word, before.substring(start), anchor)) return
                fixStages?.invoke("capital applied len=${word.length} ms=${System.nanoTime() / 1_000_000 - started}")
                confirmState(snapshot())
                return
            }
            end = start
        }
    }

    /**
     * The text up to and including each "i" whose capital Backspace took back in this box, latest last: [lateCapitalI] leaves
     * every one of them small, not only the last ([lowercaseI]).
     */
    private val smallIKept = ArrayDeque<String>()

    /** Whether the "i" that [upTo] ends with is one Backspace took the capital from, by the text just before it ([smallIKept]). */
    private fun keptSmall(upTo: String) = smallIKept.any { it.takeLast(KEPT_I_MATCH) == upTo.takeLast(KEPT_I_MATCH) }

    /**
     * Whether the word from [start] to [end] in [before] stands alone as a word that has ended: a space after it, with at most
     * closing marks between ("i, " or "i) "), and nothing but openers before it back to a space. Not "i.e.", "a/i", "i@x" or
     * "i_x": those are abbreviations, addresses or code.
     */
    private fun lateCapitalAllowed(before: String, start: Int, end: Int): Boolean {
        var after = end
        while (after < before.length && before[after] in LATE_CAPITAL_CLOSERS) after++
        if (after >= before.length || !before[after].isWhitespace()) return false
        // "i." with a letter straight after is an abbreviation ("i.e."), whatever follows.
        if (before.getOrNull(end) == '.' && before.getOrNull(end + 1)?.isLetter() == true) return false
        var lead = start
        while (lead > 0 && before[lead - 1] in WORD_OPENERS) lead--
        if (lead > 0 && !before[lead - 1].isWhitespace()) return false
        return !TypedCorrector.isInsideAddress(before.substring(0, end))
    }

    /** The next word can still change a word that the list does not hold, so it is held to learn after that. True if held. */
    private fun hold(word: String?, corrector: TypedCorrector): Boolean {
        if (word.isNullOrEmpty() || corrector.listed(word)) return false
        learnHeldWord()
        heldWord = word
        rememberLearned(word, held = true)
        return true
    }

    private fun offerUndo(replaced: String, restored: String, word: String, keptAsTyped: Boolean) {
        undo = Undo(replaced, restored, word, keptAsTyped, snapshot())
        if (field.learning) count("${fixKind(replaced, restored)}.made")
    }

    private fun learnHeldWord() {
        heldWord?.let { words.typed(it) }
        heldWord = null
    }

    /** Nothing more can happen to the typed words so far. */
    private fun settleTypedWords() {
        endedWord = null
        endedBeforeSwipe = null
        restoredWord = null
        lastLearned = null
        learnHeldWord()
    }

    /** Backspace straight after a fix puts back what the user typed. That word then stays as it is for this session. */
    /**
     * Whether [before], the editor's window of text before the cursor, ends with [text]. A snippet can be longer than the window
     * ([Editor.CONTEXT_LENGTH]), and then the whole window is its end: one over 2,048 characters couldn't be undone (bug hunt #30).
     */
    private fun endsWithWhole(before: String?, text: String) = before != null &&
        (before.endsWith(text) || before.length >= Editor.CONTEXT_LENGTH && text.endsWith(before))

    private fun undoCorrection(): Boolean {
        val pending = undo ?: return false
        undo = null
        val anchor = snapshot()
        if (anchor != pending.snapshot || anchor.selected || !endsWithWhole(anchor.before, pending.replaced)) return false
        val showing = composition
        invalidate(false)
        if (showing !is Composition.Swiped) {
            automaticSpace = null
            fullStop = null
        }
        manualWord.clear()
        correcting = null
        awaitingNextWord = null
        heldWord = null
        endedWord = null
        endedBeforeSwipe = null
        val cause = when {
            pending.unspaced -> EditCause.DropSpaceUndo
            pending.spacing -> EditCause.MarkSpaceUndo
            pending.expansion -> EditCause.ExpandUndo
            else -> EditCause.AutocorrectUndo
        }
        if (!replaceBehind(showing, anchor, cause, pending.replaced.length, pending.restored)) return true
        if (!pending.spacing && !pending.expansion && !pending.unspaced && field.learning)
            count("${fixKind(pending.replaced, pending.restored)}.undone")
        if (pending.unspaced) {
            // The space is back before the mark, as typed, and it stays: so do the next ones typed before a mark in this message.
            spaceBeforeMarkKept = true
            markAfterSpace = null
            // The word after the mark went back as typed too, if this Space had fixed it.
            if (pending.word.isNotEmpty()) {
                onRestored?.invoke()
                snapshot().let { (autocorrect ?: shorthandOnly)?.undone(pending.word, undoneEnd(it), it.before) }
            }
            confirmState(snapshot())
            return true
        }
        if (pending.spacing) {
            // The user wants the letter straight after the mark, so it stays there.
            typedMark = null
            spaced = null
            confirmState(snapshot())
            return true
        }
        onRestored?.invoke()
        if (pending.expansion) {
            confirmState(snapshot())
            return true
        }
        val autocorrect = autocorrect
        val accepted = snapshot()
        // Only this "i" keeps its small letter. Any other word that Backspace put back stays as typed for the field.
        if (TypedCorrector.capitalI(pending.word)?.let(pending.replaced::startsWith) == true && pending.restored.startsWith(pending.word)) {
            val before = accepted.before.orEmpty()
            lowercaseI = before.dropLast(pending.restored.length - pending.word.length).takeLast(Editor.CONTEXT_LENGTH)
            smallIKept.addLast(lowercaseI!!)
            if (smallIKept.size > MAX_KEPT_I) smallIKept.removeFirst()
            confirmState(accepted)
            return true
        }
        (autocorrect ?: shorthandOnly)?.undone(pending.word, undoneEnd(accepted), accepted.before)
        if (pending.keptAsTyped) {
            val before = accepted.before.orEmpty().dropLast(pending.restored.length)
            if (field.learning) autocorrect?.keep(pending.word, before)
        } else restoredWord = pending.word
        confirmState(accepted)
        return true
    }

    /** Where an undo left the cursor: the occurrences of its word before it are protected ([Autocorrect.undone]). */
    private fun undoneEnd(accepted: Snapshot) = if (accepted.knownSelection) accepted.selection.end else Int.MAX_VALUE

    /** Edits text behind the cursor, and keeps a swiped word that is showing as it was. False if the edit failed. */
    private fun replaceBehind(showing: Composition, anchor: Snapshot, cause: EditCause, count: Int, text: String): Boolean {
        if (!edit(cause, count, text)) return false
        val accepted = snapshot()
        readKeptWords(accepted)
        if (automaticSpace == anchor) automaticSpace = accepted
        if (typedMark == anchor) typedMark = accepted
        fullStop = fullStop?.let { if (it.snapshot == anchor) FullStop(it.time, accepted) else it }
        if (showing is Composition.Swiped) {
            val context = accepted.before?.removeSuffix(showing.inserted) ?: showing.context
            val swiped = showing.copy(context = context, snapshot = accepted)
            composition = swiped
            remember(swiped)
        } else composition = Composition.None
        return true
    }

    /** The swiped word shows what fits around the typed word before it. That is checked once no touch can add to the swipe. */
    private fun reviewBeforeSwipe(swiped: Composition.Swiped) {
        val autocorrect = autocorrect ?: return
        if (field.learning && field.autocorrect) autocorrect.recent.record(swiped.word)
        val earlier = endedWord ?: endedBeforeSwipe
        endedWord = null
        endedBeforeSwipe = earlier
        if (earlier == null || corrector() == null || !swiped.trailingSpace) return
        val current = epoch
        later(liftOffMillis.toLong()) {
            if (current != epoch || composition !== swiped || hasPendingInput || endedBeforeSwipe !== earlier) return@later
            endedBeforeSwipe = null
            val anchor = snapshot()
            val before = anchor.before ?: return@later
            if (anchor != swiped.snapshot || anchor.selected) return@later
            val review = corrector()?.review(before.takeLast(REVIEW_LENGTH), before.length >= REVIEW_LENGTH, earlier, swiped.word, false)
                ?.takeIf { before.endsWith(it.original) && words.allowed(it.fix) && words.fixAllowed(it.word, it.fix) } ?: return@later
            invalidate(false)
            if (!replaceBehind(swiped, anchor, EditCause.Autocorrect, review.original.length, review.replaced)) return@later
            offerUndo(review.replaced, review.original, review.word, true)
            if (review.word.equals(heldWord, ignoreCase = true)) heldWord = null
            if (field.learning) words.typed(review.fix, false)
            confirmState(snapshot())
        }
    }

    private fun continuesAddress(replaced: String, text: String) = replaced.endsWith(".") && text.length == 1
        && (text[0].isLetterOrDigit() || text[0] in "@_-")

    private fun predictLater() {
        // Space keeps the address as it stands. Update its middle word as each edit changes it.
        if (addressField) {
            predict()
            return
        }
        val current = epoch
        later(PREDICTION_DELAY_MILLIS) { if (current == epoch) predict() }
    }

    /**
     * A swipe's choices in the interactive guide. When the swipe typed another word than [wanted], the guide's word goes second,
     * where one touch on the strip puts it in. For a near miss on purpose a wrong word always goes in first, whatever was swiped:
     * the swipe's next guess, or the right word with a slip in it when there is no other guess.
     */
    private fun guideChoices(guessed: List<String>, wanted: String?): List<String> {
        if (wanted == null) return guessed
        val at = guessed.indexOfFirst { sameLetters(it, wanted) }
        val right = guessed.getOrNull(at) ?: wanted
        val others = guessed.filterIndexed { index, _ -> index != at }
        // A slide where nothing can go wrong: whatever was swiped, however badly, becomes the word the line has next (owner, v5.2).
        if (forceFix()) return listOf(right) + others
        nearMiss(right)?.let { slip ->
            // The right word takes a random place after the wrong one, so it has to be looked for. The guide points at it.
            val rest = others.drop(1)
            val place = 1 + kotlin.random.Random.nextInt(minOf(rest.size, GUIDE_RIGHT_PLACES - 1) + 1)
            guidePlaced(place, right)
            return (listOf(others.firstOrNull() ?: slip) + rest).toMutableList().apply { add(place, right) }
        }
        if (others.isEmpty() || at == 0) return guessed
        guidePlaced(1, right)
        return listOf(others[0], right) + others.drop(1)
    }

    /** Typed suggestions in the interactive guide: while a word is not the guide's word yet, the guide's word has a place. */
    private fun guideSuggestions(found: List<String>, prefix: String, wanted: String?): List<String> {
        if (wanted == null || prefix.isEmpty() || sameLetters(prefix, wanted)) return found
        val at = found.indexOfFirst { sameLetters(it, wanted) }
        if (at in 0..GUIDE_PLACE) return found
        val others = found.filterIndexed { index, _ -> index != at }
        return others.take(GUIDE_PLACE) + (found.getOrNull(at) ?: wanted) + others.drop(GUIDE_PLACE)
    }

    /**
     * The owner's rule (#98): the bar's middle word is what Space will put in. That is autocorrect's fix for the typed word, or the
     * word as typed when Space keeps it: with nothing to fix, with no corrector (every language but English, Fix typos off, a field
     * that turns fixes off, before the word data loads), or once Backspace took a fix back. It goes first, and the other words
     * follow without it. Null leaves [found] as it is.
     *
     * The bar never leaves it out ([show]'s keepFirst): another input method's list doesn't hold a slip like "di", and Blocked
     * words may hold the word typed, but Space still types it, so it stays in the middle. A fix Space won't put in, such as
     * another language's likeliest word for a slip ("do"), only goes beside it (owner, #98: "When I type di, I see do in the
     * middle, but space still types di anyways").
     */
    private fun spaceWord(found: List<String>, anchor: Snapshot, prefix: String, guided: Boolean, keepPrefix: Boolean = false): SpaceChoice? {
        if (addressField) return prefix.takeIf { it.isNotEmpty() }?.let { SpaceChoice(it) }
        val word = typedWordAt(anchor)
        // A swiped word being fixed by hand isn't autocorrected: Space keeps it as it stands (endingWord).
        val tracked = word?.takeIf { correcting == null }
        val fix = tracked?.let { findFix(it, anchor) }
        val text = fix?.word ?: when {
            // A word nothing completes keeps the starts that follow it.
            corrector() == null && found.isEmpty() && !keepPrefix -> null
            word != null -> word
            // The guide places its own word.
            guided -> null
            // A word Backspace put back: Space keeps it as it stands.
            restoredWord?.let { prefix.equals(it, ignoreCase = true) } == true -> prefix
            // Space keeps the text at the cursor even when we did not track the whole word.
            else -> typedWordAt(anchor, anyway = true) ?: prefix.takeIf { it.isNotEmpty() }
        }
        return text?.let { SpaceChoice(it, tracked, fix) }
    }

    /** [found] with [space], what Space types, first: see [spaceWord]. */
    private fun spaceFirst(found: List<String>, space: String) =
        listOf(space) + found.filterNot { it.equals(space, ignoreCase = !addressField) }

    private fun sameLetters(a: String, b: String) = a.filter(Char::isLetter).equals(b.filter(Char::isLetter), ignoreCase = true)

    /** Shows [suggestions], less hidden and blocked words; with [keepFirst], the first is what Space types and always shows (#98). */
    /** The words the bar shows now, which a word's row keeps while its lookup runs ([predict]). */
    private var shownRow = emptyList<String>()

    private fun show(suggestions: List<String>, keepFirst: Boolean = false) {
        barIdle = suggestions.isEmpty()
        // The cursor says it without asking the app: anywhere but the start, or not known, there may be text.
        barForText = selection.start != 0 || selection.end != 0
        shownAlternatives = suggestions.indices.filter {
            keepFirst && it == 0 || suggestions[it].lowercase() !in hidden && words.allowed(suggestions[it])
        }
        shownRow = shownAlternatives.map(suggestions::get)
        showWords(shownRow)
    }

    private fun predict() {
        if (composition !is Composition.None && composition !is Composition.Starts || hasPendingInput) return
        val anchor = snapshot()
        // Predictions must belong to the last verified owned edit.
        if (editSnapshot != null && anchor != editSnapshot) return
        if (!anchor.available || !anchor.knownSelection) {
            if (pickedAddress != null) show(emptyList()) else offerStarts(anchor)
            return
        }
        if (settledAddress(anchor)) {
            composition = Composition.None
            show(emptyList())
            return
        }
        val before = anchor.before ?: return
        val after = anchor.after ?: return
        // Browsers select the whole address when you tap it, and typing replaces it, so offer starters then too.
        val starters = if (field.starters && before.isEmpty() && after.isEmpty()) STARTERS.filter(words::allowed) else emptyList()
        if (starters.isNotEmpty()) {
            composition = Composition.Typed("", false, anchor, starters)
            show(starters)
            barIdle = true
            return
        }
        // A browser can select its own inline completion after the word being typed. A light tap already puts a space after it.
        val addressBefore = if (addressField && pickedAddress == null && automaticSpace == anchor) before.removeSuffix(" ") else before
        val addressPrefix = if (addressField) addressBefore.takeLastWhile { it.isLetterOrDigit() || it == '\'' || it == '’' } else ""
        if (anchor.selected && addressPrefix.isEmpty()) {
            offerStarts(anchor)
            return
        }
        checkLookAlike()
        if (!field.suggestions) {
            show(emptyList())
            return
        }
        readKeptWords(anchor)
        if (recall(anchor)) return
        if (addressPrefix.isEmpty() && after.firstOrNull()?.let { it.isLetter() || it == '\'' || it == '’' } == true) {
            offerStarts(anchor)
            return
        }
        if (offerExpansions(anchor, before)) return
        val lastWord = if (addressField || !before.endsWith(" ")) "" else words.prefix(before.dropLast(1))
        val trailingSpace = if (addressField) addressPrefix.isNotEmpty() && addressBefore != before
            else lastWord.isNotEmpty() && !words.known(lastWord)
        val completeUnknownWord = trailingSpace && !addressField
        val context = if (trailingSpace) before.dropLast(1) else before
        val prefix = if (addressField) addressPrefix else words.prefix(context)
        val afterAddressPick = pickedAddress != null
        val replacingOldWords = !addressField && !barIdle && !completeUnknownWord && prefix.isNotEmpty()
        val current = epoch
        // Whether the lookup below has answered, so the row that stands in for it isn't needed (#103).
        var answered = false
        // Replace an earlier word's row with the current Space result while the model finds new side choices.
        // An emptied field shows its starters straight away, so the last message's words don't stay on the bar.
        if (addressPrefix.isNotEmpty() || replacingOldWords || barIdle && automaticSpace != anchor && !afterAddressPick) {
            val pending = if (completeUnknownWord) null else
                spaceWord(emptyList(), anchor, prefix, guided = false, keepPrefix = replacingOldWords)
            if (pending == null) offerStarts(anchor)
            else {
                // The row on the bar stays while the lookup runs, its middle now what Space types: a one-word row and then the
                // full one flickered on every key (code review of 30cba1d6). Its side words keep their places until the lookup's
                // own come. And only a slow lookup gets this row at all: a quick one goes straight from the last row to its own,
                // as painting both flashed a set in between on almost every key (#103, owner 2026-11-22).
                val held = if (replacingOldWords) shownRow.drop(1) else emptyList()
                val standIn = Composition.Typed(prefix, trailingSpace, anchor, spaceFirst(held, pending.text), pending)
                val idle = !replacingOldWords
                val paint = {
                    composition = standIn
                    show(standIn.alternatives, keepFirst = true)
                    barIdle = idle
                }
                // An address bar's middle word follows each edit at once.
                if (addressPrefix.isNotEmpty()) paint()
                else later(STAND_IN_MILLIS) {
                    if (!answered && current == epoch && !hasPendingInput && snapshot() == anchor &&
                        (composition is Composition.None || composition is Composition.Starts)) paint()
                }
            }
        } else if (barForText && before.isEmpty() && after.isEmpty()) offerStarts(anchor)
        completion?.set(true)
        val cancelled = AtomicBoolean(false)
        completion = cancelled
        completionSnapshot = anchor
        words.complete(context, cancelled, field.sentenceCapitalisation && autoCapitalise()) { found ->
            if (cancelled.get() || current != epoch || snapshot() != anchor) return@complete
            answered = true
            val guided = guideSuggestions(found, prefix, intended(context.dropLast(prefix.length)))
            // While a word of a pair is being typed, its other form waits in the bar's left place (#73): a choice, never a fix. Not
            // in the guide, where that place may hold the guide's word.
            val space = if (completeUnknownWord) null else spaceWord(guided, anchor, prefix, guided !== found)
            val suggestions = if (completeUnknownWord) guided
                else (space?.let { spaceFirst(guided, it.text) } ?: guided).let { if (guided === found) ApostropheContext.offerOther(it, prefix) else it }
            if (suggestions.isEmpty()) {
                if (!afterAddressPick) offerStarts(anchor)
                return@complete
            }
            composition = Composition.Typed(prefix, trailingSpace, anchor, suggestions, space)
            show(suggestions, keepFirst = space != null)
            // The first word is the one most likely to be picked, so have what follows it ready.
            suggestions.firstOrNull()?.let {
                words.prepare(context.dropLast(TypedPredictions.prefix(context).length) + " " + it + " ", cancelled)
            }
        }
    }

    /** Space after a snippet's shortcut puts in its text. Not in a password or a field with no words, nor over a selection. */
    private fun expandSnippet(anchor: Snapshot): Boolean {
        val before = anchor.before
        if (!field.words || before == null || anchor.selected) return false
        val (text, spaces) = codeText(anchor)
        val expansion = expansions?.snippet(text, freeMark(text)) ?: return false
        expand(withSpaces(expansion, spaces))
        return true
    }

    /** A colon that closes a shortcode such as :smile: puts in its emoji in place of the code, with no colon. */
    private fun expandShortcode(anchor: Snapshot): Boolean {
        val before = anchor.before
        if (!field.words || before == null || anchor.selected) return false
        val (text, spaces) = codeText(anchor)
        val expansion = expansions?.shortcode(text, freeMark(text)) ?: return false
        expand(withSpaces(expansion, spaces))
        return true
    }

    /**
     * Puts [expansion] in place of its code, and lets Backspace put the code back. What it puts in is the user's own text, not
     * typing, so none of it is learned: the word being typed, the words kept so far and a word on hold all end here.
     */
    private fun expand(expansion: Expansions.Expansion, predictNow: Boolean = false) {
        composition = Composition.None
        manualWord.clear()
        keptWords.clear()
        correcting = null
        awaitingNextWord = null
        automaticSpace = null
        fullStop = null
        typedKey = null
        spaced = null
        settleTypedWords()
        if (!edit(EditCause.Expand, expansion.code.length, expansion.text)) return
        onExpanded?.invoke()
        val accepted = snapshot()
        undo = Undo(expansion.text, expansion.restored, "", false, accepted, expansion = true)
        confirmState(accepted, predictNow = predictNow)
    }

    /** Where in [before] the last mark that took the place of a space is, or -1. See [Expansions]. */
    private fun freeMark(before: String): Int {
        val mark = markAfterSpace ?: return -1
        return if (before.length > mark.length && before.startsWith(mark)) mark.length - 1 else -1
    }

    /** While a snippet's shortcut or a shortcode is typed, the strip offers what it can become. */
    private fun offerExpansions(anchor: Snapshot, before: String): Boolean {
        if (!field.words) return false
        val (text, spaces) = codeText(anchor)
        val choices = expansions?.choices(text, EXPANSION_CHOICES, freeMark(text)).orEmpty()
            .map { it.copy(expansion = withSpaces(it.expansion, spaces)) }
        if (choices.isEmpty()) return false
        val offered = Composition.Expanding(anchor, choices)
        composition = offered
        show(offered.alternatives)
        return true
    }

    /** Puts popular sentence starts on the bar, so that it is not blank. Where suggestions are off, the bar stays empty and hidden. */
    private fun offerStarts(anchor: Snapshot) {
        val sentenceCase = field.sentenceCapitalisation && autoCapitalise()
        val starts = if (!field.suggestions) emptyList() else words.sentenceStarts().ifEmpty { FEW_STARTS }.filter(words::allowed)
            .map { SwipeTyping.capitalise(it, anchor.before.orEmpty(), 0, false, sentenceCase) }
        composition = if (starts.isEmpty()) Composition.None else Composition.Starts(anchor, starts)
        show(starts)
        barIdle = true
    }

    private fun mayLearnFrom(anchor: Snapshot) = field.learning && anchor.available && anchor.knownSelection && !anchor.selected

    /** [predict] does not read the text while a swiped word shows, so an edit that can happen then must call this itself. */
    private fun readKeptWords(anchor: Snapshot) {
        if (mayLearnFrom(anchor)) keptWords.saw(anchor.before, anchor.selection.end)
    }

    /**
     * The spaces that go in before [letter], typed straight after a mark. None after a mark that is not the last thing typed,
     * or one inside a number, an address, an ellipsis or an abbreviation such as Mr. or e.g.
     */
    private fun spacesAfterMark(letter: String, anchor: Snapshot): String {
        if (!field.markSpaces || anchor != typedMark || !anchor.available || anchor.selected) return ""
        if (!Character.isLetter(letter.codePointAt(0))) return ""
        val before = anchor.before ?: return ""
        val mark = before.lastOrNull() ?: return ""
        val count = when {
            sentenceMark(mark) -> sentenceSpaces()
            spacedMark(mark) -> if (commaSpace()) 1 else 0
            else -> 0
        }
        // French's no-break space before the mark (#154) belongs to the mark: the word ends before it.
        val word = before.dropLast(1).removeSuffix(MarkSpacing.NO_BREAK.toString())
        // A mark after a space or another mark, as in "..." or "?!", ends no word.
        if (count <= 0 || !endsWord(word)) return ""
        val token = word.takeLastWhile { !it.isWhitespace() }.trimStart(*WORD_OPENERS).lowercase()
        if (address(token, mark)) return ""
        if (mark == '.' && (token.length == 1 && token[0].isLetter() || token in NO_SPACE_ABBREVIATIONS)) return ""
        return " ".repeat(count)
    }

    /** Whether [token], which [mark] follows, is part of an address, a path or a dotted abbreviation such as e.g. */
    private fun address(token: String, mark: Char) = token.any { it in "@/\\." } || token.startsWith("www")
        || mark == ':' && token in URL_SCHEMES

    /**
     * The word typed so far after [record]'s spaces, as it stands at the end of [anchor]. Null if the text there is
     * anything else.
     */
    private fun spacedWord(record: Spaced, anchor: Snapshot): String? {
        val before = anchor.before ?: return null
        if (!anchor.available || !anchor.knownSelection || anchor.selected) return null
        val word = before.takeLastWhile { it.isLetterOrDigit() }
        val start = before.length - word.length - record.spaces.length - 1
        if (start < 0 || !word.startsWith(record.put) || anchor.selection.end - word.length - record.spaces.length != record.at)
            return null
        return word.takeIf { before[start] == record.mark && before.regionMatches(start + 1, record.spaces, 0, record.spaces.length) }
    }

    /**
     * The word after spaces that went in after a full stop ends with [next]. An address or a file name, such as atlas.com, or a
     * name before @, gets its mark back with no spaces, and the letters as they were typed. A fix of the word before the
     * mark is taken back too, as an address ends no sentence. False if an edit failed.
     */
    private fun unspaceAddress(next: String): Boolean {
        val record = spaced?.takeIf { it.mark == '.' }
        spaced = null
        if (record == null) return true
        val anchor = snapshot()
        val word = spacedWord(record, anchor) ?: return true
        val ends = next.firstOrNull() ?: return true
        val address = ends == '@' || (ends.isWhitespace() || ends in ADDRESS_FOLLOWERS) && word.lowercase() in ADDRESS_ENDINGS
        if (!address) return true
        val typed = record.typed + word.substring(record.put.length)
        val spacedText = record.spaces + word
        val fix = record.corrected?.takeIf { anchor.before?.endsWith(it.replaced + spacedText) == true }
        val count = (fix?.replaced?.length ?: 1) + spacedText.length
        if (!edit(EditCause.MarkSpaceUndo, count, (fix?.restored ?: record.mark.toString()) + typed)) return false
        manualWord.clear()
        if (fix != null) endedWord = null
        return true
    }

    /**
     * The text that a snippet's shortcut or a shortcode is looked for in. A mark that took the place of a space can start one,
     * so spaces that went in after it are left out, as in "Note:" then smile: for an emoji. Also says how many it left out.
     */
    private fun codeText(anchor: Snapshot): Pair<String, Int> {
        val before = anchor.before.orEmpty()
        val record = spaced ?: return before to 0
        val word = spacedWord(record, anchor) ?: return before to 0
        val joined = before.dropLast(word.length + record.spaces.length) + word
        return if (freeMark(joined) == joined.length - word.length - 1) joined to record.spaces.length else before to 0
    }

    /** [expansion] with its code widened by the [spaces] that [codeText] left out after its mark. */
    private fun withSpaces(expansion: Expansions.Expansion, spaces: Int) = if (spaces == 0) expansion
        else expansion.copy(code = expansion.code.take(1) + " ".repeat(spaces) + expansion.code.drop(1))

    /**
     * The language's no-break space for [text] typed at [anchor] ([MarkSpacing], #154): before a mark, or before a letter that
     * [opening] lets follow an opening mark. Null in addresses, passwords and the like, and where the language has none.
     */
    private fun markSpacing(anchor: Snapshot, text: String, opening: Boolean, letterTap: Boolean): MarkSpacing.Change? {
        if (letterTap || anchor.selected || !anchor.available || !field.markSpaces || addressField) return null
        val marks = noBreakMarks()
        val before = anchor.before ?: return null
        return if (opening) MarkSpacing.afterOpening(before, marks.after) else MarkSpacing.beforeMark(before, text, marks.before)
    }

    /** The space before a word that a swipe, a tap or a pick puts in. After a sentence, Two spaces gives two. */
    private fun wordSpace(before: String): String {
        // After « in French, a no-break space (#154).
        if (field.markSpaces && !addressField && MarkSpacing.afterOpening(before, noBreakMarks().after)?.delete == 0)
            return MarkSpacing.NO_BREAK.toString()
        val space = SwipeTyping.prefix(before)
        val sentence = space.isNotEmpty() && field.markSpaces && sentenceSpaces() == 2 && sentenceMark(before.last())
            && SwipeTyping.startsSentence(before + space)
        return if (sentence) "  " else space
    }

    private fun endsWord(text: String): Boolean {
        if (text.isEmpty()) return false
        val last = text.codePointBefore(text.length)
        // A word can end in a vowel sign, a mark rather than a letter: most Hindi words do (नमस्ते ends in े), and double Space
        // gave three spaces instead of "। " (night run, 2026-11-20).
        val mark = when (Character.getType(last)) {
            Character.NON_SPACING_MARK.toInt(), Character.COMBINING_SPACING_MARK.toInt(), Character.ENCLOSING_MARK.toInt() -> true
            else -> false
        }
        return Character.isLetterOrDigit(last) || mark || ")]}\"'’”".indexOf(last.toChar()) >= 0
    }

    companion object {
        private const val MAX_PENDING_INPUT = 128
        private const val MAX_PENDING_TEXT = 8192
        private const val MAX_TEXT_CHUNK = 256
        private const val DRAIN_BUDGET = 8
        private const val DRAIN_NANOS = 4_000_000L
        private const val DESTINATION_TIMEOUT_MILLIS = 500L
        private const val AFTER_CONTEXT_LENGTH = 32
        /** Where the interactive guide's word goes among typed suggestions: second, after the best of the rest. */
        private const val GUIDE_PLACE = 1
        /** How many places after the wrong word the right one may take, on the guide's slide about the bar. */
        private const val GUIDE_RIGHT_PLACES = 2
        private const val FULL_STOP_MILLIS = 400L
        private const val PREDICTION_DELAY_MILLIS = 60L
        /** How long a word's lookup may take before the row stands in for it, its middle what Space types (#103, #98). */
        private const val STAND_IN_MILLIS = 120L
        /** A swipe this soon after the last one may be its other half, so it is also read joined to it. */
        private const val JOIN_CHECK_MILLIS = 150L
        private val STARTERS = listOf("What", "How", "Where")
        /** For the time before the word lists load, and if they can't. Written as inside a sentence. */
        private val FEW_STARTS = listOf("I", "the", "hello")
        private const val MAX_REMEMBERED = 1000
        /** As many as the strip shows. */
        private const val EXPANSION_CHOICES = 3
        /** Characters that end a word, so a swiped word right before one needs no space after it. */
        private const val WORD_CLOSERS = ".,!?;:)]}…"
        /** Shift or Caps Lock in a swipe's meta state: either gives its word a first capital (SwipeTyping.capitalise). */
        private const val SHIFTED = 193 or 1048576
        /** How many times a waiting word's answer may come after the next key before the word is let go (#105). */
        private const val MAX_LATE_ANSWERS = 3
        /** Marks that end a typed word, which autocorrect then checks. */
        private const val TYPED_WORD_ENDS = "$WORD_CLOSERS\"”"
        private val WORD_OPENERS = charArrayOf('"', '\'', '(', '[', '{', '“', '‘')
        /**
         * A mark that ends a sentence in the input method typing now, which Space after a sentence follows: . ? ! and the input
         * method's own, as Greek's ; and Hindi's । ([com.titankeys.engine.SentenceCase]). Full-width marks take no space.
         */
        private fun sentenceMark(mark: Char) = com.titankeys.engine.SentenceCase.isSpacedEnd(mark.code)
        /** Marks whose next letter may bring a space: the sentence marks, and those that Space after , ; : follows. */
        private fun spacedMark(mark: Char) = sentenceMark(mark) || mark in ",;:"
        /** Abbreviations that a full stop doesn't end, such as Mr. Single letters, as in e.g. and J. Smith, count as well. */
        private val NO_SPACE_ABBREVIATIONS = setOf("mr", "mrs", "ms", "mx", "dr", "prof", "st", "jr", "sr", "vs", "cf", "viz",
            "eg", "ie", "approx", "fig")
        /** What comes before a colon in a link, as in http: or mailto: */
        private val URL_SCHEMES = setOf("http", "https", "ftp", "sftp", "file", "mailto", "tel", "sms", "geo", "ssh")
        /**
         * Last parts of web addresses and file names that are no common word. A spaced word that turns out to be one of them
         * goes back against its full stop, as in atlas.com and notes.txt.
         */
        private val ADDRESS_ENDINGS = setOf("com", "org", "net", "edu", "gov", "mil", "io", "co", "eu", "de",
            "fr", "nl", "ca", "au", "nz", "jp", "cn", "ru", "ch", "se", "dk", "pl", "info", "biz", "xyz",
            "txt", "pdf", "jpg", "jpeg", "png", "gif", "webp", "heic", "svg", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "csv", "zip", "md", "html", "htm", "js", "ts", "kt", "kts", "java", "py", "json", "xml", "yml", "yaml", "apk", "mp3",
            "mp4", "mov", "wav", "exe")
        /** What can come right after an address: the end of a sentence, a path, a port or a closing bracket. */
        private const val ADDRESS_FOLLOWERS = ".,!?;:/)]"
        /** How much text the second check reads. Numen tuned it on this much. */
        private const val REVIEW_LENGTH = 96
        /** Typed words that wait for their apostrophe at once: "if its your turn" has two. */
        private const val MAX_APOSTROPHE_TARGETS = 3
        /** Waiting words remembered as decided ([decidedTargets]). */
        private const val MAX_DECIDED = 16
        /** How many words back [catchUpApostrophes] looks. */
        private const val CATCH_UP_WORDS = 3
        /** How many words back from the cursor [lateCapitalI] looks for a small "i". */
        private const val LATE_CAPITAL_WORDS = 4
        /** Marks that may close a lone "i" before its space ("i, ", "i) ", "i.\" "). */
        private const val LATE_CAPITAL_CLOSERS = "$WORD_CLOSERS\"”’'"
        /** How much of the text up to a kept small "i" tells it apart ([keptSmall]). */
        private const val KEPT_I_MATCH = 48
        /** How many kept small "i"s a box remembers. */
        private const val MAX_KEPT_I = 8
        /** How much of the text before a waiting word finds it again ([locate]). */
        private const val CONTEXT_CHARS = 24
        /** How many words back a waiting word is looked for after its box restarted ([relocate]). */
        private const val RELOCATE_WORDS = 6
    }
}

/**
 * Which kind of automatic fix put [replaced] where [restored] was typed, for Sharing's counts (#96): "capital" when only capitals
 * changed ("i" to "I"), "apostrophe" when only apostrophes did ("were" to "we're"), otherwise "autocorrect".
 */
internal fun fixKind(replaced: String, restored: String): String {
    val fixed = replaced.trim()
    val typed = restored.trim()
    if (fixed.equals(typed, ignoreCase = true)) return "capital"
    fun letters(text: String) = text.filter { it != '\'' && it != '\u2019' }
    return if (letters(fixed).equals(letters(typed), ignoreCase = true)) "apostrophe" else "autocorrect"
}

/** A word's length in the bands of Sharing's swipe counts. */
internal fun lengthBand(word: String): String = when (word.codePointCount(0, word.length)) {
    in 0..2 -> "1-2"
    in 3..4 -> "3-4"
    in 5..7 -> "5-7"
    else -> "8+"
}
