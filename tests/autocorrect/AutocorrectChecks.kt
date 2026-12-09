package com.titankeys.autocorrect

import android.text.InputType
import android.view.inputmethod.EditorInfo
import com.titankeys.engine.EnglishSpelling
import com.titankeys.engine.NextWordModel
import com.titankeys.engine.PhoneWords
import com.titankeys.engine.Swipe
import com.titankeys.engine.SwipeTyping
import com.titankeys.engine.TypingSettings
import com.titankeys.keyboard.CantoneseSyllables
import com.titankeys.keyboard.Composer
import com.titankeys.keyboard.Editor
import com.titankeys.keyboard.EnterKey
import com.titankeys.keyboard.Expansions
import com.titankeys.keyboard.Favourites
import com.titankeys.keyboard.Field
import com.titankeys.keyboard.Haptic
import com.titankeys.keyboard.MarkSpacing
import com.titankeys.keyboard.Words
import java.io.File
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

private val failures = ArrayList<String>()

private fun must(condition: Boolean, message: String) {
    if (!condition) failures += message
}

private fun same(actual: Any?, expected: Any?, message: String) {
    if (actual != expected) failures += "$message\n  expected: $expected\n  actual:   $actual"
}

private const val START = PairCounts.SENTENCE_START
private const val END = PairCounts.SENTENCE_END
private const val SEED = 7
private const val SLIP_RATE = 0.12
private const val MISSED_SPACE = "missed space"
private const val BOUNDARY_PUNCTUATION = ".,!?;:"

private val near: (Char, Char) -> Boolean = { a, b -> KeyNeighbours.near(a, b) }

/** The word list and the user's own words, as AutocorrectLoader gives them. British spelling is the setting's default. */
private class Lists(val words: PhoneWords, val habits: PhoneWords.Habits = PhoneWords.Habits(),
                    val spelling: (String) -> String = { PhoneWords.spelled(it, false) },
                    /** Names on this phone, by their lowercase form, as SwipeTyping holds them. */
                    val phoneNames: Map<String, String> = emptyMap(),
                    /** Settings > Spell out shorthand. */
                    val expand: Boolean = false,
                    /** Listed shorthand that the user switched off there. */
                    val shorthandOff: Set<String> = emptySet(),
                    /** The user's own shorthand there, by its shorthand in lowercase. */
                    val ownShorthand: Map<String, String> = emptyMap(),
                    /** The kinds of fix switched off in Settings > What gets fixed. */
                    val off: Set<FixKind> = emptySet(),
                    /** Settings > What gets fixed > Only fix when sure. */
                    val sure: Boolean = false) : Lexicon {
    override fun known(word: String) = words.contains(word) || habits.active(word) || word.lowercase() in phoneNames
    override fun frequency(word: String) = words.frequency(word)
    override fun personal(word: String) = habits.active(word) || word.lowercase() in phoneNames
    // As SwipeTyping.savedSpelling: a word the user saved in lowercase keeps it over a name's capitals (#91).
    override fun name(word: String): String? = words.name(word) ?: habits.capitals(word)
        ?: phoneNames[word.lowercase()]?.takeIf { it != word.lowercase() && !habits.active(word) }
    override fun preferredSpelling(word: String) = spelling(word)
    override fun acronym(word: String) = words.acronym(word)
    override fun expandShorthand() = expand
    override fun shorthandOff(shorthand: String) = shorthand in shorthandOff
    override fun ownShorthand(shorthand: String) = ownShorthand[shorthand]
    override fun fixes(kind: FixKind) = kind !in off
    override fun onlyWhenSure() = sure
    override fun forEachWord(action: (String, Int) -> Unit) = words.forEachWord { word, frequency -> action(word, frequency) }
}

private class Realistic {
    val words = PhoneWords(Path.of("android/assets/swipe/hungry_jellyfish/vocab.txt"), Path.of("android/assets/swipe/english.combined"))
    val lists = Lists(words)
    val heapBefore = used()
    val loadStart = System.nanoTime()
    val data = CorrectionData.read(lists, { File("android/assets/autocorrect/$it").inputStream() }) {
        File("android/assets/autocorrect/$it").reader(Charsets.UTF_8)
    }
    val loadMillis = (System.nanoTime() - loadStart) / 1_000_000
    val heapAfter = used()
    val learned = ArrayList<String>()
    fun autocorrect(lexicon: Lexicon = lists, scorer: ContinuationScorer? = null): Autocorrect =
        wired(Autocorrect(KeptOnceStore.inMemory(), { learned += it }), lexicon, scorer)
    fun wired(autocorrect: Autocorrect, lexicon: Lexicon = lists, scorer: ContinuationScorer? = null): Autocorrect = autocorrect.also {
        it.corrector = TypedCorrector(lexicon, data, it.rejected, it.recent, continuation = scorer)
    }

    companion object {
        fun used(): Long {
            repeat(3) { System.gc(); Thread.sleep(50) }
            return Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()
        }
    }
}

private fun corrector(world: Realistic, autocorrect: Autocorrect = world.autocorrect()) = autocorrect.corrector!!

private class FakeEditor : Editor {
    private val owner = Any()
    var text = ""
    var enters = Editor.Enter.Newline
    var enterPresses = 0
    /** Cursor positions that the app has yet to report. On a phone they arrive after the key's handler returns. */
    val reports = ArrayDeque<Int>()
    private var reported = 0
    var fieldId = 1
    /** Where the user put the cursor or selection. Null means that the cursor follows the end of the text. */
    var cursor: Pair<Int, Int>? = null
    /** The app doesn't say what is in its field. */
    var unreadable = false
    /** The app refuses each edit. */
    var refuses = false
    /**
     * A Compose box, as the Claude app's and ChatGPT's: edits reach its text only later ([flush], at each settle), so what the
     * keyboard reads right after an edit is the text before it, and its state answers once the edits are in.
     */
    var lag = false
    /** The app shows each edit at once, but answers the keyboard's state question only later ([flush]), as one that reports by cursor updates. */
    var slowState = false
    /** The next this many state questions get no answer, as ConnectionEditor's while a cursor report is still due (#213, Gmail). */
    var busyStates = 0
    private val queued = ArrayDeque<() -> Unit>()
    private val waitingStates = ArrayDeque<() -> Unit>()

    /** The app takes the edits sent so far, and answers the state questions that waited for them. */
    fun flush() {
        while (queued.isNotEmpty()) queued.removeFirst()()
        while (waitingStates.isNotEmpty()) waitingStates.removeFirst()()
    }
    private val start get() = cursor?.first ?: text.length
    private val end get() = cursor?.second ?: text.length

    /** The app sends no cursor reports at all. */
    var silent = false
    /** The app gives no text after the cursor. */
    var noAfter = false

    private fun report() {
        if (silent) return
        if (start != reported) reports += start
        reported = start
    }

    override fun identity() = Editor.Identity(owner, "test", fieldId)
    override fun state(result: (Editor.State?) -> Unit) {
        if (busyStates > 0) {
            busyStates--
            result(null)
            return
        }
        val answer = { result(if (unreadable || after() == null) null else Editor.State(before()!!, after()!!, start, end)) }
        if (slowState) {
            waitingStates += answer
            return
        }
        if (lag && queued.isNotEmpty()) waitingStates += answer else answer()
    }
    override fun before() = if (unreadable) null else text.take(start).takeLast(Editor.CONTEXT_LENGTH)
    override fun after() = if (unreadable || noAfter) null else text.drop(end).take(32)
    override fun enter(press: EnterKey.Press): Editor.Enter {
        enterPresses++
        return enters
    }

    override fun replace(count: Int, text: String, after: Int): Boolean {
        if (refuses) return false
        if (lag) {
            queued += { apply(count, text, after) }
            return true
        }
        apply(count, text, after)
        return true
    }

    private fun apply(count: Int, text: String, after: Int) {
        val kept = start - count
        this.text = this.text.take(kept) + text + this.text.drop(end + after)
        cursor = cursor?.let { (kept + text.length).let { at -> at to at } }
        report()
    }

    override fun delete(word: Boolean, selectionStart: Int, selectionEnd: Int): Int {
        if (lag) {
            queued += { deleteNow(word) }
            return if (word) 0 else minOf(1, text.length)
        }
        return deleteNow(word)
    }

    private fun deleteNow(word: Boolean): Int {
        val removed = if (word) {
            val trimmed = text.trimEnd()
            text.length - trimmed.dropLastWhile { !it.isWhitespace() }.length
        } else minOf(1, text.length)
        text = text.dropLast(removed)
        report()
        return removed
    }
}

private class FakeWords(private val lists: Lists) : Words {
    val typed = ArrayList<String>()
    val untyped = ArrayList<String>()
    val corrected = ArrayList<String>()
    /** Each pair the next-word predictor was told to learn. "^" stands for the start of a sentence. */
    val pairs = ArrayList<String>()
    /** An empty word means that the swipe found nothing. */
    var swiped = ""
    var lookAlike: String? = null
    var starts = listOf("I", "the", "hello", "you")
    /** What completion answers. Null means that the models are still loading, so the answer waits in [unanswered]. */
    var completions: List<String>? = emptyList()
    val unanswered = ArrayDeque<(List<String>) -> Unit>()
    /** Swipes wait in [unrecognised] until the test lets them finish. */
    var holdSwipes = false
    val unrecognised = ArrayDeque<() -> Unit>()
    val blocked = HashSet<String>()
    /** Fixes refused by holding them on the strip, as "typed>fix" in lower case. */
    val refusedFixes = HashSet<String>()

    /** The next swipe readings, each a word and how clearly it was read. When this is empty, a swipe reads as [swiped]. */
    val readings = ArrayDeque<Pair<String, Float?>>()

    override fun recognise(swipe: Swipe, context: String, personalise: Boolean, result: (Words.Recognition) -> Unit) {
        val reading = readings.removeFirstOrNull()
        val word = reading?.first ?: swiped
        val finish = { result(Words.Recognition(listOfNotNull(word.takeIf { it.isNotEmpty() }), null, null, reading?.second)) }
        if (holdSwipes) unrecognised += finish else finish()
    }
    override fun sentenceStarts() = starts
    /** Completions worked out from the text before the cursor, in place of [completions], when set. */
    var completer: ((String) -> List<String>)? = null
    override fun complete(before: String, cancelled: AtomicBoolean, sentenceCapitalisation: Boolean, result: (List<String>) -> Unit) {
        val words = completer?.invoke(before) ?: completions
        if (words == null) unanswered += result else result(words)
    }
    override fun prepare(text: String, cancelled: AtomicBoolean) = Unit
    override fun lookAlike(context: String, word: String, next: String, result: (String?) -> Unit) = result(lookAlike)
    override fun allowed(word: String) = word.lowercase() !in blocked
    override fun fixAllowed(typed: String, fix: String) = "${typed.lowercase()}>${fix.lowercase()}" !in refusedFixes
    override fun known(word: String) = lists.known(word) || lists.habits.seen(word)
    override fun typed(word: String, rememberCase: Boolean) {
        typed += word
        // As SwipeTyping.typed: a contraction without its apostrophe is never learned (#105).
        if (!lists.words.contains(word) && !NoisyChannel.isBareContraction(word)) lists.habits.typed(word)
    }
    override fun untyped(word: String) { untyped += word }
    override fun keptPair(previous: String?, next: String) { pairs += "${previous ?: "^"} $next" }
    override fun chosen(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) = Unit
    override fun corrected(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) { corrected += word }
    /** Swiped words reported as kept, which the keyboard learns from, and as kept at the end, which only sharing hears. */
    val kept = ArrayList<String>()
    val keptAtEnd = ArrayList<String>()
    override fun kept(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) { kept += word }
    override fun keptAtEnd(swipe: Swipe, context: String, recognition: Words.Recognition, word: String) { keptAtEnd += word }
    /** With this on, the model's answers wait in [heldAnswers] until the test lets them through, as they come later on the phone. */
    var holdAnswers = false
    val heldAnswers = ArrayDeque<() -> Unit>()
    /** Told each time the model is asked, before it answers. */
    var onAsk: () -> Unit = {}
    /** With [holdAnswers], the model works each answer out as it's asked, and only the answer waits, as one already running. */
    var workAtOnce = false
    override fun background(work: () -> String?, result: (String?) -> Unit) {
        onAsk()
        if (holdAnswers && workAtOnce) work().let { heldAnswers += { result(it) } }
        else if (holdAnswers) heldAnswers += { result(work()) } else result(work())
    }
}

/** Types into a real Composer, the way the keyboard does for each key. */
private class Typist(world: Realistic, val autocorrect: Autocorrect? = world.autocorrect(), val field: Field = FIELD,
                     lists: Lists = Lists(world.words), autoCapitalise: Boolean = false, val words: FakeWords = FakeWords(lists),
                     shorthandOnly: Autocorrect? = null, composerWords: Words = words) {
    val editor = FakeEditor()
    /** The words on the suggestion bar. */
    var bar = emptyList<String>()
    private val posted = ArrayDeque<() -> Unit>()
    private var time = 0L
    /** How many app reports the keyboard took for a change that it did not make. Each one drops its undo and queued keys. */
    var externalChanges = 0
    /** How many times the keyboard was told to vibrate because a word changed by itself. */
    var vibrations = 0
    /** Every row the bar showed, in order. */
    val bars = ArrayList<List<String>>()
    val composer = Composer(editor, composerWords, { _, action -> posted += action }, {}, { autoCapitalise }, { bar = it; bars += it })

    init {
        composer.autocorrect = autocorrect
        composer.shorthandOnly = shorthandOnly
        composer.fixOn = { lists.fixes(it) }
        composer.onAutocorrect = { vibrations++ }
        composer.start(field, 0, 0)
        settle()
    }

    /** While this is on, the app's cursor reports wait, as Chrome's come late: the next settle with it off hands them over. */
    var lateReports = false

    fun settle() {
        var budget = 1000
        while (budget-- > 0) {
            editor.flush()
            val report = if (lateReports) null else editor.reports.removeFirstOrNull()
            if (report != null) {
                if (composer.selectionChanged(report, report)) externalChanges++
                continue
            }
            (posted.removeFirstOrNull() ?: return)()
        }
    }

    /** A second Space, soon enough after the last key to make a full stop. */
    fun quickSpace(): Typist {
        composer.space(false, time - 800)
        settle()
        return this
    }

    /** A tap on a letter key, which types that letter as a word. */
    fun tap(letter: String): Typist {
        composer.type(letter, true)
        time += 1000
        settle()
        return this
    }

    fun type(text: String): Typist {
        for (character in text) {
            when (character) {
                ' ' -> composer.space(false, time)
                '\n' -> composer.enter(EnterKey.Press.NewLine)
                else -> composer.type(character.toString())
            }
            time += 1000
            settle()
        }
        return this
    }

    fun backspace(): Typist {
        composer.backspace(false)
        settle()
        return this
    }

    /** A swipe that reads as [word], with Shift, Alt or Caps Lock as [meta] says, as the keyboard passes them. */
    fun swipe(word: String, meta: Int = 0): Typist {
        words.swiped = word
        val stroke = Swipe(floatArrayOf(.1f, .4f, .8f), floatArrayOf(.2f, .3f, .4f), floatArrayOf(0f, 100f, 200f))
        composer.swipe(stroke, time, time + 200, meta)
        time += 1000
        settle()
        return this
    }

    /** A swipe that starts [gap] ms after the last one ended. */
    fun swipeAfter(gap: Long): Typist {
        val stroke = Swipe(floatArrayOf(.1f, .4f, .8f), floatArrayOf(.2f, .3f, .4f), floatArrayOf(0f, 100f, 200f))
        val start = time - 800 + gap
        composer.swipe(stroke, start, start + 200, 0)
        time = start + 1000
        settle()
        return this
    }

    /** A touch on a word of the suggestion bar. */
    fun choose(index: Int): Typist {
        composer.choose(index)
        settle()
        return this
    }

    /** The user puts the cursor at [start], or selects up to [end]. */
    fun select(start: Int, end: Int = start): Typist {
        editor.cursor = start to end
        composer.selectionChanged(start, end)
        settle()
        return this
    }

    val text get() = editor.text

    companion object {
        val FIELD = Field.of(InputType.TYPE_CLASS_TEXT, 0)
    }
}

private val typos = linkedMapOf(
    "missed key" to listOf(
        "wrld" to "world", "thnks" to "thanks", "becase" to "because", "peple" to "people",
        "somthing" to "something", "probaly" to "probably", "diferent" to "different",
        "realy" to "really", "finaly" to "finally", "intresting" to "interesting",
        "enviroment" to "environment", "recomend" to "recommend", "mondy" to "monday",
        "frday" to "friday", "yesterdy" to "yesterday", "mesage" to "message",
        "adress" to "address", "goverment" to "government", "beautful" to "beautiful",
        "evrything" to "everything", "anythng" to "anything", "togther" to "together",
        "remmber" to "remember", "tomrrow" to "tomorrow", "importnt" to "important",
        "mothe" to "mother", "ubject" to "subject", "th" to "the", "nd" to "and",
    ),
    "missed double letter" to listOf(
        "helo" to "hello", "sory" to "sorry", "beter" to "better", "leter" to "letter",
        "coffe" to "coffee", "ocur" to "occur", "sucess" to "success", "acount" to "account",
        "aparently" to "apparently", "tomorow" to "tomorrow", "imediately" to "immediately",
        "necesary" to "necessary", "comunity" to "community", "diference" to "difference",
        "sugest" to "suggest", "realy" to "really", "dinner" to "dinner", "runing" to "running",
        "geting" to "getting", "stoped" to "stopped",
    ),
    "swapped letters" to listOf(
        "teh" to "the", "adn" to "and", "hte" to "the", "thier" to "their",
        "recieve" to "receive", "wierd" to "weird", "freind" to "friend",
        "becuase" to "because", "jsut" to "just", "waht" to "what", "taht" to "that",
        "whcih" to "which", "wiht" to "with", "siad" to "said", "agian" to "again",
        "thnig" to "thing", "liek" to "like", "knwo" to "know", "beleive" to "believe",
        "peopel" to "people",
    ),
    "neighbor key" to listOf(
        "thw" to "the", "wirk" to "work", "si" to "is", "ot" to "to", "hapoy" to "happy", "goid" to "good",
        "helli" to "hello", "lpve" to "love", "nicw" to "nice", "grwat" to "great",
        "meetinf" to "meeting", "workinh" to "working", "thinj" to "think", "juat" to "just",
        "wirld" to "world", "amd" to "and", "tge" to "the", "thr" to "the",
        "yhe" to "the", "rhe" to "the", "qnd" to "and", "sometjing" to "something",
    ),
    "extra letter" to listOf(
        "thhe" to "the", "helpp" to "help", "tthe" to "the", "untill" to "until",
        "andd" to "and", "frriend" to "friend", "whatt" to "what", "becausee" to "because",
        "juust" to "just", "thiss" to "this", "worldd" to "world", "aand" to "and",
        "pleasse" to "please", "thannks" to "thanks", "goodd" to "good",
        "willk" to "will", "ticketsx" to "tickets",
    ),
    "shift held too long" to listOf(
        "THe" to "The", "HEllo" to "Hello", "WHat" to "What", "THis" to "This",
        "OKay" to "Okay", "THanks" to "Thanks", "WEll" to "Well", "SOrry" to "Sorry",
    ),
    "badly mangled" to listOf(
        "instalaltion" to "installation", "accomodatoin" to "accommodation", "intresitng" to "interesting",
        "defintiely" to "definitely", "convesration" to "conversation", "appointmnet" to "appointment",
        "imporatnt" to "important", "diffrenet" to "different",
    ),
    "two mistakes" to listOf(
        "tommorow" to "tomorrow", "definately" to "definitely", "seperate" to "separate",
        "occured" to "occurred", "accomodate" to "accommodate", "embarass" to "embarrass",
        "existance" to "existence", "independant" to "independent", "neccessary" to "necessary",
        "recieved" to "received",
    ),
)

/** Real words and acronyms: must never be changed. */
private val knownWords = listOf(
    "form", "from", "there", "their", "than", "then", "were", "where", "quite", "quiet",
    "lose", "loose", "affect", "effect", "bat", "hat", "two", "advice", "advise", "its",
    "IDs", "TVs", "USA", "NASA", "VMware", "OK", "WiFi",
    // Real words beyond the word list, contractions and possessives.
    "bothers", "nosy", "congrats", "drooped", "curt", "who're", "waiter's", "Where's",
)

/** Names and slang the dictionary may not know: ideally left alone. */
private val unknownButValid = listOf(
    "Obtainium", "OpenBubbles", "Ximena", "Unihertz", "Plektra", "SwiftKey", "gonna", "wanna",
    "tbh", "imo", "btw", "yall", "lol", "omw", "Niagara", "Sami", "Mennad", "bf", "xo", "ur",
)

private fun typoBenchmark(world: Realistic) {
    fun correct(word: String) = corrector(world).check(word, "", null)?.word ?: word
    val report = StringBuilder("\nTYPO BENCHMARK\n")
    var total = 0
    var fixed = 0
    typos.forEach { (group, cases) ->
        var groupFixed = 0
        val misses = ArrayList<String>()
        cases.forEach { (typo, expected) ->
            val result = correct(typo)
            if (if (group == "shift held too long") result == expected else result.equals(expected, ignoreCase = true)) groupFixed++
            else misses += "$typo→$result (want $expected)"
        }
        total += cases.size
        fixed += groupFixed
        report.append("  %-22s %2d/%2d  %s\n".format(group, groupFixed, cases.size, misses.joinToString(", ")))
    }
    val changedKnown = knownWords.mapNotNull { word -> correct(word).takeIf { it != word }?.let { "$word→$it" } }
    val changedUnknown = unknownButValid.mapNotNull { word -> correct(word).takeIf { it != word }?.let { "$word→$it" } }
    report.append("  TOTAL typos fixed       $fixed/$total\n")
    report.append("  known words changed     ${changedKnown.size}/${knownWords.size} $changedKnown\n")
    report.append("  names/slang changed     ${changedUnknown.size}/${unknownButValid.size} $changedUnknown\n")
    println(report)
    same(changedKnown, emptyList<String>(), "Known words must never be changed")
    same(changedUnknown, emptyList<String>(), "Names and slang must be left alone")
    must(fixed >= MIN_FIXED, "Benchmark regressed: $fixed/$total")
}

private fun sentenceAware(world: Realistic) {
    val corrector = corrector(world)
    fun review(before: String, word: String, after: String): String? {
        if (after == END) {
            val text = (if (before == START) "" else "$before ") + word + "."
            return corrector.review(text, false, null, word, true)?.fix
        }
        val text = (if (before == START) "" else "$before ") + "$word $after "
        return corrector.review(text, false, EndedWord(word, null), after, true)?.fix
    }
    val fixes = listOf(
        Triple("get", "dome", "food") to "some", Triple("bring", "dome", "water") to "some",
        Triple("have", "dome", "coffee") to "some", Triple("need", "dome", "help") to "some",
        Triple("letter", "form", "the") to "from", Triple("away", "form", "home") to "from",
        Triple("came", "form", "the") to "from", Triple("email", "form", "my") to "from",
        Triple("i", "lime", "it") to "like", Triple("i", "lime", "this") to "like",
        Triple("very", "food", "idea") to "good", Triple("so", "food", "morning") to "good",
        Triple("a", "food", "job") to "good", Triple("at", "hone", "now") to "home",
        Triple("go", "hone", "and") to "home", Triple("the", "sane", "time") to "same",
        Triple("a", "food", "time") to "good", Triple("from", "hone", "and") to "home",
        Triple(START, "Dome", "food") to "Some", Triple("get", "dome", END) to "some",
        Triple("go", "hone", END) to "home", Triple("be", "herr", END) to "here",
        Triple("at", "wor", END) to "work", Triple("some", "foo", END) to "food",
    )
    // Correct sentences full of near-miss words: must never be touched.
    val untouched = listOf(
        Triple("the", "dome", "is"), Triple("to", "tie", "the"), Triple("i", "bet", "some"),
        Triple("the", "form", "today"), Triple("take", "off", "the"), Triple("a", "bit", "of"),
        Triple("good", "food", "court"), Triple("i", "live", "here"), Triple("and", "then", "the"),
        Triple("the", "war", "is"), Triple("fast", "food", "is"), Triple("to", "come", "home"),
        Triple("i", "like", "it"), Triple("get", "some", "food"), Triple("from", "the", "store"),
        Triple("at", "home", "now"), Triple("the", "same", "time"), Triple("what", "time", "is"),
        Triple("a", "good", "job"), Triple("fill", "the", "form"), Triple("a", "dome", "shaped"),
        Triple("key", "lime", "pie"), Triple("the", "lime", "is"), Triple("lime", "and", "salt"),
        Triple("hone", "your", "skills"), Triple("the", "hood", "of"), Triple("his", "fork", "and"),
        Triple("the", "word", "is"), Triple("a", "fine", "time"), Triple("the", "sane", "choice"),
        Triple("tone", "of", "voice"), Triple("the", "wood", "is"), Triple("lose", "the", "game"),
        Triple("a", "tame", "cat"), Triple("we", "dine", "at"), Triple("the", "mood", "is"),
        Triple("their", "home", "is"), Triple("my", "food", "is"), Triple("good", "for", "you"),
        Triple(START, "Some", "food"),
        Triple(START, "They", "end"), Triple(START, "They", "first"), Triple("i", "gave", "some"),
        Triple("we", "gave", "the"), Triple("how", "they", "end"), Triple("for", "them", "last"),
        Triple(START, "Call", "the"), Triple(START, "Won", "the"), Triple(START, "Win", "the"),
        Triple(START, "Hey", "want"), Triple(START, "Yet", "some"), Triple(START, "Hand", "the"),
        Triple(START, "Then", "next"), Triple("to", "tie", END), Triple("the", "dome", END),
        Triple("we", "won", END), Triple("i", "gave", END), Triple("they", "came", END),
        // Technical and literary text where a rarer word is meant.
        Triple("current", "directory", "to"), Triple(START, "Directory", "on"), Triple("screen", "width", "to"),
        Triple("option", "off", "causes"), Triple("and", "hooks", "are"), Triple("the", "locale", "to"),
        Triple(START, "Ids", "when"), Triple("the", "debug", "and"), Triple("for", "parity", "with"),
        Triple("be", "handy", "if"), Triple("had", "dined", "that"), Triple("yet", "borne", "a"),
        Triple("village", "inn", "over"), Triple("business", "nor", "anything"),
        // Its / it's used correctly. An apostrophe is never taken out, and "its" is the next-word model's to change, not this one's.
        Triple("of", "its", "own"), Triple(START, "It's", "a"), Triple("think", "it's", "time"),
        Triple("and", "its", "products"), Triple("wagged", "it's", "tail"), Triple("lost", "it's", "way"),
        Triple(START, "Its", "raining"), Triple("ok", "ill", "call"), Triple(START, "Id", "like"),
        // Slang is meant as typed.
        Triple("good", "tho", END), Triple("was", "meh", END), Triple("nice", "tho", "lol"),
    )
    val wrong = fixes.mapNotNull { (case, expected) ->
        val got = review(case.first, case.second, case.third)
        if (got == expected) null else "${case.first} ${case.second} ${case.third} -> $got (want $expected)"
    }
    val changed = untouched.mapNotNull { case -> review(case.first, case.second, case.third)?.let { "${case.first} ${case.second} ${case.third} -> $it" } }
    println("\nSENTENCE-AWARE: fixed ${fixes.size - wrong.size}/${fixes.size} $wrong; correct sentences changed ${changed.size}/${untouched.size} $changed")
    // Numen's test had no noisy channel. With it, as in Numen's real pipeline, a word with no pairs to show it fits can lose.
    must(changed.size <= MAX_SENTENCE_CHANGES, "Correct sentences must not change: $changed")
    must(fixes.size - wrong.size >= MIN_SENTENCE_FIXES, "Sentence-aware fixes regressed: $wrong")
}

private fun fieldReports(world: Realistic) {
    fun typed(text: String): String {
        val typist = Typist(world)
        return typist.type("$text ").text.trimEnd()
    }
    val cases = listOf(
        "meet at 3pm ok" to "meet at 3pm ok",
        "see you at 6pm, bye" to "see you at 6pm, bye",
        "only 5km left" to "only 5km left",
        "#nofilter today" to "#nofilter today",
        "#tbt again" to "#tbt again",
        "mail jonh.smith@gmail.com now" to "mail jonh.smith@gmail.com now",
        "open teh.txt please" to "open teh.txt please",
        "rename my_varible later" to "rename my_varible later",
        // A "." that ends the sentence still gets its fix.
        "I went hme. Then" to "I went home. Then",
        // Field reports: a slip on the first letter, and a slip into a day of the week.
        "Vool plan" to "Cool plan",
        "see you on fridat then" to "see you on Friday then",
        // The word before picks between equally likely slips.
        "can you pick up some kilk on the way" to "can you pick up some milk on the way",
        "I will be able fo come" to "I will be able to come",
        // A name written twice in the conversation: a slip on it is fixed.
        "Ximena is here. I told Ximena. Ximwna said hi and I told Ximwna thanks" to
            "Ximena is here. I told Ximena. Ximena said hi and I told Ximena thanks",
        // A capitalized slip on a day, an extra letter on a sentence's first word, short words.
        "See you next Sudnay then" to "See you next Sunday then",
        "Thefy made it" to "They made it",
        "I don't know wat happened" to "I don't know what happened",
        "Why do people ike it" to "Why do people like it",
        // Well-known misspellings have one fix.
        "I did not recieve it" to "I did not receive it",
        "Your arguement is fine" to "Your argument is fine",
        // A first name stays, even one slip from a common word.
        "Ali drank tea" to "Ali drank tea",
        // A missed space next to a name; brand names and code stay.
        "andMary went home" to "and Mary went home",
        "Tomis here" to "Tom is here",
        "my iPhone works" to "my iPhone works",
        "myVariable is set" to "myVariable is set",
        // Field report: texting shorthand, and a far-key swap is no slip.
        "my pref would be tacos" to "my pref would be tacos",
        // Slang and words held for emphasis stay; one extra key is still a slip.
        "ngl im tryna lowkey yeet it rn" to "ngl I'm tryna lowkey yeet it rn",
        "lmk if u wanna hmu tmrw" to "lmk if u wanna hmu tmrw",
        "that was sooo good pleaseee come" to "that was sooo good pleaseee come",
        "we alll went" to "we all went",
        // Spelling mistakes: one vowel for another.
        "we need a sepereate permit" to "we need a separate permit",
        "that is definatly true" to "that is definitely true",
        // Words run together, from the common misspellings list.
        "alot of people like it aswell now" to "a lot of people like it as well now",
        // Doubled letters left out of a long word; a split only where the two words go together.
        "the acomodation was nice" to "the accommodation was nice",
        // A short non-word that both neighbours explain; unclear ones and real words stay.
        "the cat hs fur" to "the cat has fur",
        "I hs a car" to "I hs a car",
        "return the ewe to her" to "return the ewe to her",
        // Contractions. "its", "ill" and "id" are real words, which the next-word model decides: see apostrophes().
        "dont worry" to "don't worry",
        "I ll quit now" to "I'll quit now",
        "I don t know" to "I don't know",
        "she fell ill and stayed home" to "she fell ill and stayed home",
        "show your id card please" to "show your id card please",
        // An apostrophe is never taken out (apostrophe study, 2026-11-11).
        "it was it's own thing" to "it was it's own thing",
        "the dog wagged its tail" to "the dog wagged its tail",
        "He was very ill" to "He was very ill",
        "Have you got your ID" to "Have you got your ID",
        "an old storage shed" to "an old storage shed",
        // From the issue.
        "a letter form my mom" to "a letter from my mom",
        "get dome food" to "get some food",
        "she is he best" to "she is the best",
        "the dog wagged it's tail" to "the dog wagged it's tail",
        "hellohow are you" to "hello how are you",
    )
    val wrong = cases.mapNotNull { (typed, expected) -> typed(typed).takeIf { it != expected }?.let { "$typed -> $it (want $expected)" } }
    println("\nFIELD REPORTS: ${cases.size - wrong.size}/${cases.size} passed")
    wrong.forEach { println("  $it") }
    must(wrong.size <= MAX_FIELD_REPORT_MISSES, "Too many field reports failed: ${wrong.size}")
}

private fun composerFlow(world: Realistic) {
    fun typed(text: String, field: Field = Typist.FIELD) = Typist(world, field = field).type(text)

    // First check.
    same(typed("teh ").text, "the ", "A slip is fixed at Space")
    same(typed("teh,").text, "the,", "A slip is fixed at punctuation")
    same(typed("teh\n").text, "the\n", "A slip is fixed before a new line")
    same(typed("Teh ").text, "The ", "The fix keeps the capital")
    same(typed("THe ").text, "The ", "Shift held too long is fixed")
    run {
        val refusing = FakeWords(Lists(world.words)).also { it.refusedFixes += "teh>the" }
        same(Typist(world, words = refusing).type("teh ").text, "teh ", "A fix held on the strip to forget it is not made again")
        same(Typist(world, words = refusing).type("adn ").text, "and ", "Refusing one fix leaves the other fixes")
        same(Typist(world, words = refusing).type("Teh ").text, "Teh ", "A refused fix stays refused in capitals")
    }
    // The owner's lab field (2026-11-12): "i am i'm i'll so i go " typed as keys gave "i am I'm I'll so i go ". Blocked words keys
    // "I" as "i", so with "i" blocked a lone "i" lost its capital while "i'm" kept it. A capital adds no new word: it always goes in.
    run {
        val blocking = FakeWords(Lists(world.words)).also { it.blocked += "i" }
        same(Typist(world, words = blocking).type("i am i'm i'll so i go ").text, "I am I'm I'll so I go ",
            "A lone i gets its capital, even with i blocked")
        same(Typist(world, words = blocking).type("so i\n").text, "so I\n", "and before Enter too")
        same(typed("i am i'm i'll so i go ").text, "I am I'm I'll so I go ", "A lone i gets its capital in a fresh field")
        val blockingWord = FakeWords(Lists(world.words)).also { it.blocked += "the" }
        same(Typist(world, words = blockingWord).type("teh ").text, "teh ", "A blocked word is still never put in by a fix")
    }
    same(typed("doesnt ").text, "doesn't ", "A missing apostrophe is fixed")

    // Auto-punctuation.
    // A space typed before a mark is fixed as a word is, at the next Space, and Backspace undoes it (owner, 2026-12-02): nothing
    // changes while the mark is typed; "like : " becomes "like: ", and "like :this " becomes "like: this ".
    same(typed("hello ,").text, "hello ,", "A comma typed after a space goes in as typed")
    same(typed("hello , ").text, "hello, ", "Space after it moves the typed space in front of the comma")
    same(typed("like :").text, "like :", "A colon typed after a space goes in as typed, never refused")
    same(typed("like : ").text, "like: ", "Space after the colon fixes it")
    same(typed("like : ").backspace().text, "like :", "Backspace straight after the fix puts back what was typed")
    same(typed("like : ").backspace().type(" this : ").text, "like : this : ",
        "After that undo, a space typed before a mark stays in this message")
    same(typed("like :this").text, "like :this", "The word typed against the mark changes nothing while it's typed")
    same(typed("like :this ").text, "like: this ", "Its Space reaches back: the space moves behind the mark")
    same(typed("like :this ").backspace().text, "like :this", "and Backspace straight after puts back what was typed")
    same(typed("like :this ").backspace().type(" and so ,on ").text, "like :this and so ,on ", "and a later one stays as typed")
    same(typed("like :thsi ").text, "like: this ", "The word's own fix and the mark's go in on the same Space")
    same(typed("like :thsi ").backspace().text, "like :thsi", "One Backspace puts back both, as typed")
    same(typed("hi .how are you").text, "hi. how are you", "A full stop too")
    same(typed("wait ! ok ?yes ").text, "wait! ok? yes ", "! and ? too")
    same(typed("one ;two ").text, "one; two ", "and ;")
    same(typed("like : ").type("x").backspace().text, "like: ", "A later Backspace is a normal one")
    same(typed("so ? ").backspace().type(" ok").text, "so ? ok", "Typing goes on after the undo")
    same(typed("like :) ").text, "like :) ", "A smiley after a space stays as typed")
    same(typed("like :D ").text, "like :D ", "and a letter smiley")
    same(typed("costs .50 ").text, "costs .50 ", "A number after the mark stays as typed")
    same(typed("wait ... ").text, "wait ... ", "Marks after the mark stay as typed")
    same(typed("hello  , ").text, "hello  , ", "Only the space straight after the word moves")
    same(Typist(world).swipe("hello").type(",").text, "hello,", "A swiped word's own space still moves at once")
    fun noPunctuation() = Typist(world).also { it.composer.autoPunctuation = { false } }
    same(noPunctuation().type("hello ,").text, "hello ,", "With the setting off, a typed space stays")
    same(noPunctuation().type("hello , ").text, "hello , ", "and Space doesn't move it")
    same(noPunctuation().type("like :this ").text, "like :this ", "nor the word's Space")
    same(typed("hello ").quickSpace().text, "hello. ", "Two quick spaces type a full stop")
    same(noPunctuation().type("hello ").quickSpace().text, "hello  ", "With the setting off, two quick spaces stay spaces")

    // Capitals. A full stop ends a sentence only with a space after it, and a word that adds its own space counts that space.
    run {
        val sentences = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
        fun capitals() = Typist(world, autocorrect = null, field = sentences, autoCapitalise = true)
        same(capitals().type("hi. there").text, "Hi. There", "A letter after a full stop and a space is a capital")
        same(capitals().type("see atlas.com ").text, "See atlas.com ", "A letter straight after a full stop stays in lowercase")
        same(capitals().type("see file.txt ").text, "See file.txt ", "A file name stays in lowercase")
        same(capitals().type("use e.g").text, "Use e.g", "The letter after the first full stop of e.g stays in lowercase")
        same(capitals().type("use e.g. this").text, "Use e.g. this", "A word after e.g. stays in lowercase")
        same(capitals().type("use i.e. this").text, "Use i.e. this", "A word after i.e. stays in lowercase")
        same(capitals().type("Hi.").swipe("there").text, "Hi. There ", "A swiped word that adds its space after a full stop is a capital")
        same(capitals().type("use e.g.").swipe("this").text, "Use e.g. this ", "A swiped word that adds its space after e.g. stays in lowercase")
        same(capitals().type("Hi.").tap("a").text, "Hi. A ", "A tap that adds its space after a full stop is a capital")
        same(capitals().type("use e.g.").tap("a").text, "Use e.g. a ", "A tap that adds its space after e.g. stays in lowercase")
        // The capital follows the field's own flags: a field that asks for none, such as Settings' shorthand, gets none.
        val plain = Typist(world, autocorrect = null, field = Field.of(InputType.TYPE_CLASS_TEXT, 0), autoCapitalise = true)
        same(plain.type("hw. ok").text, "hw. ok", "A field that asks for no capitals gets none")
        must(!Field.of(InputType.TYPE_CLASS_TEXT, 0).sentenceCapitalisation, "A plain text field asks for no capitals")
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_PASSWORD))
            must(!Field.of(InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0).sentenceCapitalisation,
                "An address or a password never gets a capital, whatever it asks: $variation")
        for (flag in listOf(InputType.TYPE_TEXT_FLAG_CAP_WORDS, InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS))
            must(!Field.of(InputType.TYPE_CLASS_TEXT or flag, 0).sentenceCapitalisation, "Only the sentence flag starts sentences: $flag")
    }
    same(SwipeTyping.capitalise("there", SwipeTyping.beforeSuggestion("Hi.", ""), 0, false, true), "There",
        "A pick straight after a full stop gets a space, so it is a capital")
    same(SwipeTyping.capitalise("this", SwipeTyping.beforeSuggestion("use e.g.", ""), 0, false, true), "this",
        "A pick straight after e.g. gets a space and stays in lowercase")
    same(SwipeTyping.capitalise("there", SwipeTyping.beforeSuggestion("Hi. ", ""), 0, false, true), "There",
        "A pick after a typed space is a capital")
    same(SwipeTyping.capitalise("com", SwipeTyping.beforeSuggestion("atlas.", "co"), 0, false, true), "com",
        "A pick that finishes letters after a full stop adds no space and stays in lowercase")

    // A word deleted straight after it was typed is not learned.
    typed("blorptastic ").also {
        it.backspace()
        same(it.words.typed.contains("blorptastic"), false, "Deleting only the space keeps the word waiting")
        it.type(" next ")
        must(it.words.typed.contains("blorptastic"), "A word that is still whole after its space came back is learned")
    }
    typed("blorptastic ").also {
        it.backspace().backspace().type(" next ")
        must(!it.words.typed.contains("blorptastic"), "A held word whose letters were deleted must not be learned")
    }
    Typist(world, autocorrect = null).type("blorptastic ").also {
        must(it.words.typed.contains("blorptastic"), "Without autocorrect the word is learned at its space")
        it.backspace()
        same(it.words.untyped.isEmpty(), true, "Deleting only the space takes nothing back")
        it.backspace()
        same(it.words.untyped, listOf("blorptastic"), "Deleting into the word takes back its use")
    }

    // Backspace undo.
    same(typed("teh ").backspace().text, "teh", "Backspace straight after a fix restores what was typed")
    same(typed("teh, ").also { it.backspace() }.text, "the,", "Backspace after more keys is a normal Backspace")
    same(typed("teh,").backspace().text, "teh,", "Undo keeps the punctuation")
    same(typed("teh ").backspace().type(" ").text, "teh ", "The restored word stays when it ends again")
    // An undo protects the occurrences already in the text; a new one typed after it is judged fresh (owner, 2026-12-02).
    same(typed("recieve ").backspace().type(" and recieve ").text, "recieve and receive ", "An undone word stays, and a new one is fixed")
    same(typed("recieve ").backspace().type(" it now ").text, "recieve it now ", "The undone one stays as the words after it come")
    same(typed("get dome food ").backspace().text, "get dome food ", "Undo of the second check restores all that was typed")
    typed("get dome food ").also {
        same(it.externalChanges, 0, "The app's report of a second-check fix is not taken for an outside change")
        same(it.quickSpace().text, "get some food. ", "A quick second Space after a second-check fix makes a full stop")
    }
    // A read-back after the first Space that gets no answer keeps the full stop: in Gmail, double Space after a fixed or freshly
    // typed word typed two spaces (#213).
    Typist(world).also {
        it.type("bizzare")
        it.editor.busyStates = 1
        same(it.type(" ").quickSpace().text, "bizarre. ", "A quick second Space after a fix whose read-back went unanswered makes a full stop")
    }
    Typist(world).also {
        it.type("hello")
        it.editor.busyStates = 1
        same(it.type(" ").quickSpace().text, "hello. ", "A quick second Space after a word whose read-back went unanswered makes a full stop")
    }
    typed("she is he best ").also {
        same(it.text, "she is the best ", "A second-check fix can change the length of the text")
        same(it.externalChanges, 0, "A report for a second-check fix that moved the cursor is not an outside change")
        same(it.backspace().text, "she is he best ", "Backspace restores a second-check fix that moved the cursor")
    }
    run {
        val typist = Typist(world).type("recieve ").backspace().swipe("it").type("then recieve ")
        same(typist.text, "recieve it then receive ", "A restored word stays as the next word is swiped, and a new one is fixed")
        val tapped = Typist(world).type("recieve ").backspace().tap("a").type("then recieve ")
        same(tapped.text, "recieve a then receive ", "A restored word stays as the next word is tapped, and a new one is fixed")
        same(Typist(world).type("recieve ").backspace().backspace().swipe("it").type("then recieve ").text,
            "reciev it then receive ", "A restored word that the user changed gets no protection")
    }
    run {
        val first = Typist(world)
        first.type("teh ").backspace().type(" ")
        same(world.learned.isEmpty(), true, "A word kept once is not learned yet")
        val autocorrect = first.autocorrect!!
        autocorrect.newField()
        val second = Typist(world, autocorrect)
        second.type("teh ").backspace().type(" ")
        same(world.learned.toList(), listOf("teh"), "A word kept on two occasions is learned")
        world.learned.clear()
    }
    run {
        val typist = typed("teh ")
        typist.backspace().backspace().type("n ")
        same(typist.text, "ten ", "After undo, the word can be edited")
        same(world.learned.toList(), emptyList<String>(), "An undo and then an edit keeps nothing")
        same(typist.type("teh ").text, "ten the ", "An edited word gets no protection")
    }

    // Learning.
    same(typed("teh recieve ").words.typed.toList(), listOf("the", "receive"), "The fixed word is learned, not the typo")
    same(typed("get dome food ").words.typed.toList().contains("dome"), true, "A real word is learned as before")
    typed("ths is the zorblax now ").also {
        same(it.text, "this is the zorblax now ", "The next word can fix a made-up word")
        same(it.words.typed.contains("this"), true, "The fixed word is learned when the second check changes it")
        same(it.words.typed.contains("ths"), false, "A typo that the next word fixes is not learned")
        same(it.words.typed.contains("zorblax"), true, "A made-up word that stays is learned once the next word ends")
    }
    Typist(world).type("ths").swipe("is").also {
        same(it.text, "this is ", "A swiped word can fix the typed word before it")
        same(it.words.typed.contains("ths"), false, "A typo that a swiped word fixes is not learned")
        same(it.words.typed.contains("this"), true, "The fixed word is learned when a swiped word changes it")
    }
    Typist(world).type("zorblax").swipe("is").type("now ").also {
        same(it.text, "zorblax is now ", "A made-up word before a swipe stays")
        same(it.words.typed.contains("zorblax"), true, "A made-up word before a swipe is learned once the next word ends")
    }
    run {
        val lists = Lists(world.words)
        Typist(world, null, lists = lists).type("ths ")
        val typist = Typist(world, world.autocorrect(lists), lists = lists).type("ths is the zorblax now ")
        same(typist.text, "this is the zorblax now ", "A word seen once can still be fixed by the next word")
        same(typist.words.typed.contains("ths"), false, "A word seen once waits for the next word before it is learned")
    }

    // A swipe that lands right after another one may be its other half.
    fun firstSwipe(word: String, margin: Float?) = Typist(world, null).also {
        it.composer.liftOffMillis = 90
        it.words.readings += word to margin
        it.swipe(word)
    }
    firstSwipe("so", 5f).also {
        it.words.readings += "soup" to 20f
        it.swipeAfter(100)
        same(it.text, "soup ", "A close second stroke joins the first when that reads more clearly")
    }
    firstSwipe("the", 30f).also {
        it.words.readings += "theatre" to 2f
        it.words.readings += "and" to 9f
        it.swipeAfter(100)
        same(it.text, "the and ", "A close second stroke stays a new word when joining reads less clearly")
        same(it.words.readings.size, 0, "Both readings of a close second stroke are made")
    }
    firstSwipe("the", 30f).also {
        it.words.readings += "theatre" to 30f
        it.words.readings += "and" to 9f
        it.swipeAfter(100)
        same(it.text, "the and ", "Joining must read more clearly, not just as clearly")
    }
    firstSwipe("the", 5f).also {
        it.words.readings += "" to 40f
        it.words.readings += "and" to 9f
        it.swipeAfter(100)
        same(it.text, "the and ", "A joined reading that finds no word does not replace the first word")
    }
    firstSwipe("the", 5f).also {
        it.words.readings += "and" to 9f
        it.swipeAfter(151)
        same(it.text, "the and ", "A second stroke after the check window stays a new word")
        same(it.words.readings.size, 0, "A stroke after the check window is read only once")
    }
    firstSwipe("the", null).also {
        it.words.readings += "and" to 9f
        it.swipeAfter(100)
        same(it.text, "the and ", "A first word with no clarity score cannot be joined")
        same(it.words.readings.size, 0, "A stroke that cannot be joined is read only once")
    }
    firstSwipe("the", 5f).also {
        it.composer.liftOffMillis = 0
        it.words.readings += "and" to 9f
        it.swipeAfter(100)
        same(it.text, "the and ", "With slip recovery off, strokes never join")
        same(it.words.readings.size, 0, "With slip recovery off, a close stroke is read only once")
    }

    // What the next-word predictor learns.
    fun pairs(typist: Typist) = typist.words.pairs.toList()
    same(pairs(typed("one two three four ")), listOf("^ one", "one two"), "A pair counts once two more words have ended")
    same(pairs(typed("good morning good morning good morning good ")).count { it == "good morning" }, 2, "Repeats count each time")
    same(pairs(typed("see teh cat sat down now ")), listOf("^ see", "see the", "the cat", "cat sat"), "A fix is learned, not the typo")
    same(pairs(typed("get dome food and more ")), listOf("^ get", "get some", "some food"), "A second-check fix is learned, not the typo")
    same(pairs(typed("see teh ").backspace().type(" cat sat down ")), listOf("^ see", "see teh", "teh cat"), "A word the user put back is the word they kept")
    same(pairs(typed("one two zzz").backspace().backspace().backspace().type("three four five ")),
        listOf("^ one", "one two", "two three"), "A word the user deleted is not learned")
    same(pairs(Typist(world).swipe("one").swipe("two").swipe("three").swipe("four")), listOf("^ one", "one two"), "Swiped words are learned")
    same(pairs(Typist(world).type("one ").swipe("two").type("three four ")), listOf("^ one", "one two"), "Typed and swiped words go together")
    same(pairs(Typist(world).also { it.words.lookAlike = "we're" }.swipe("were").swipe("going").also { it.words.lookAlike = null }.swipe("to").swipe("go")),
        listOf("^ we're", "we're going"), "A look-alike that changed is learned as it stands")
    run {
        // No word follows in these, so only the edit itself can tell the learner about the new text.
        fun lookAlike() = Typist(world).also { it.words.lookAlike = "we're" }.swipe("were").swipe("going")
        val left = lookAlike()
        same(left.text, "we're going ", "The look-alike changed behind the swiped word")
        left.composer.stop()
        same(pairs(left), listOf("^ we're", "we're going"), "Leaving the field learns the look-alike behind a swiped word as it stands")

        val sent = lookAlike()
        sent.editor.text = ""
        sent.composer.selectionChanged(0, 0)
        sent.settle()
        same(pairs(sent), listOf("^ we're", "we're going"), "An app that sends the text learns the look-alike behind a swiped word as it stands")

        val reviewed = Typist(world).type("get dome ").swipe("food")
        same(reviewed.text, "get some food ", "The second check changed the word behind the swiped word")
        reviewed.composer.stop()
        same(pairs(reviewed), listOf("^ get", "get some", "some food"), "A second-check fix behind a swiped word is learned, not the typo")

        val undone = Typist(world).type("get dome ").swipe("food").backspace()
        same(undone.text, "get dome food ", "Backspace put the typed word back")
        undone.composer.stop()
        same(pairs(undone), listOf("^ get", "get dome", "dome food"), "A word put back behind a swiped word is the word the user kept")
    }
    run {
        // The last swiped word in a field, kept as it was, is reported to sharing when the field closes, and only then.
        val last = Typist(world).swipe("good").swipe("morning")
        same(last.words.kept, listOf("good"), "A swiped word is kept when the next one comes")
        last.composer.stop(terminal = true)
        same(last.words.keptAtEnd, listOf("morning"), "Leaving the field reports the last swiped word that stayed")
        same(last.words.kept, listOf("good"), "The last word is still not learned from")
        last.composer.stop(terminal = true)
        same(last.words.keptAtEnd, listOf("morning"), "The last word is reported once")

        val deleted = Typist(world).swipe("good").swipe("morning").backspace()
        deleted.composer.stop(terminal = true)
        same(deleted.words.keptAtEnd, emptyList<String>(), "A last word that was deleted is not reported")

        val changed = Typist(world).swipe("good").swipe("morning").select(0)
        changed.composer.stop(terminal = true)
        same(changed.words.keptAtEnd, emptyList<String>(), "A last word after the cursor moved away is not reported")

        val paused = Typist(world).swipe("morning")
        paused.composer.stop()
        same(paused.words.keptAtEnd, emptyList<String>(), "Only the field closing reports the last word")

        val privateField = Field.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        val hidden = Typist(world, field = privateField).swipe("morning")
        hidden.composer.stop(terminal = true)
        same(hidden.words.keptAtEnd, emptyList<String>(), "Nothing is reported from a private field")

        // An app's own send button empties the field: the last swiped word went with the message.
        fun sendByApp(typist: Typist): Typist {
            typist.editor.text = ""
            typist.editor.cursor = 0 to 0
            typist.composer.selectionChanged(0, 0)
            typist.settle()
            return typist
        }
        val sent = sendByApp(Typist(world).swipe("good").swipe("morning"))
        same(sent.words.keptAtEnd, listOf("morning"), "A message sent by the app reports its last swiped word")
        same(sent.words.kept, listOf("good"), "The sent last word is still not learned from")
        sent.composer.stop(terminal = true)
        same(sent.words.keptAtEnd, listOf("morning"), "A sent last word is reported once, not again when the field closes")

        // The user selects everything, then deletes or cuts it: the selection comes first and ends the swiped word.
        val cleared = Typist(world).swipe("good").swipe("morning")
        cleared.select(0, cleared.text.length)
        sendByApp(cleared)
        same(cleared.words.keptAtEnd, emptyList<String>(), "A field the user cleared through a selection reports nothing")

        val deletedBefore = sendByApp(Typist(world).swipe("good").swipe("morning").backspace())
        same(deletedBefore.words.keptAtEnd, emptyList<String>(), "A last word deleted before sending is not reported")

        val sentPrivately = sendByApp(Typist(world, field = privateField).swipe("morning"))
        same(sentPrivately.words.keptAtEnd, emptyList<String>(), "Nothing sent from a private field is reported")

        val picked = Typist(world).also { it.words.readings += "morning" to 1f }.swipe("morning")
        same(picked.words.keptAtEnd, emptyList<String>(), "Nothing is reported before the field is sent")
    }
    run {
        val privateField = Field.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
        val typist = typed("one two three four five ", privateField)
        typist.composer.stop()
        same(pairs(typist), emptyList<String>(), "Nothing is learned from a private field")
        val swiping = Typist(world, field = privateField).swipe("one").swipe("two").swipe("three").swipe("four")
        swiping.editor.enters = Editor.Enter.Action
        swiping.composer.enter(EnterKey.Press.Send)
        swiping.settle()
        same(pairs(swiping), emptyList<String>(), "Nothing swiped or sent from a private field is learned")
        val password = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
        same(pairs(typed("one two three four five ", password)), emptyList<String>(), "Nothing is learned from a password field")
    }
    run {
        val send = Typist(world)
        send.editor.enters = Editor.Enter.Action
        send.type("good morning")
        send.composer.enter(EnterKey.Press.Send)
        send.settle()
        same(pairs(send), listOf("^ good", "good morning"), "Enter that sends counts every word, the last one too")

        val left = Typist(world).type("good morning ")
        same(pairs(left), emptyList<String>(), "The last two words wait")
        left.composer.stop()
        same(pairs(left), listOf("^ good", "good morning"), "Leaving the field counts the words that waited")

        val emptied = Typist(world).type("good morning ")
        emptied.editor.text = ""
        emptied.composer.selectionChanged(0, 0)
        emptied.settle()
        same(pairs(emptied), listOf("^ good", "good morning"), "An app that empties its field has sent the words")

        val moved = Typist(world).type("good mornin ")
        // The fake editor has no text after the cursor, so a cursor moved back shows as shorter text.
        moved.editor.text = "good"
        moved.composer.selectionChanged(4, 4)
        moved.settle()
        same(pairs(moved), emptyList<String>(), "Moving the cursor back may be to change a word, so the waiting words do not count")
        moved.composer.stop()
        same(pairs(moved), emptyList<String>(), "Words dropped by a cursor move do not come back")

        val pasted = Typist(world)
        pasted.composer.command(true, true) {
            pasted.editor.text = "words from somewhere else entirely "
            true
        }
        pasted.settle()
        pasted.type("and then more words ")
        same(pairs(pasted), listOf("and then"), "Text that the user did not type does not count")
    }

    // Words that count as the user's own.
    run {
        val lists = Lists(world.words)
        fun corrected(text: String) = Typist(world, world.autocorrect(lists), lists = lists).type(text).text
        Typist(world, null, lists = lists).type("teh ")
        same(corrected("teh "), "the ", "A word typed once where no fix runs is not learned, so it is still fixed")
        repeat(2) { Typist(world, null, lists = lists).type("teh ") }
        same(corrected("teh "), "teh ", "A word used three times is the user's own")
        same(lists.habits.active("TEH"), true, "The user's own words count in any case")
        same(corrected("get dome food "), "get some food ", "Only a learned word is protected from the second check")
        lists.habits.add("dome")
        same(corrected("get dome food "), "get dome food ", "A word that the user added stays in the second check")
    }

    // A word whose spelling has fixed capitals gets them, however it was typed.
    run {
        fun typed(text: String, lists: Lists = Lists(world.words)) =
            Typist(world, world.autocorrect(lists), lists = lists).type("$text ").text.trimEnd()
        val capitals = listOf(
            "titankeys is great" to "TitanKeys is great",
            "Titankeys is great" to "TitanKeys is great",
            "we love titankeys" to "we love TitanKeys",
            // TitanTools, built in the same way (#131).
            "titantools is great" to "TitanTools is great",
            "get Titantools too" to "get TitanTools too",
            // "I" and its contractions, mid-sentence and at the start.
            "So i made one for every phone" to "So I made one for every phone",
            "i think so" to "I think so",
            "and i'm here" to "and I'm here",
            "since i've seen it" to "since I've seen it",
            "then i'll go" to "then I'll go",
            "said i'd come" to "said I'd come",
            "and i’m sure" to "and I’m sure",
            "the I key" to "the I key",
            // Titles are always capitalised; acronyms stay as typed.
            "and mrs Jones" to "and Mrs Jones",
            // Typo correction first, then capitals: "mr" is "me" where the slip is clear, and "Mr" where it isn't.
            "ask mr smith" to "ask Mr smith",
            "dear mr brown" to "dear Mr brown",
            "call mr lee" to "call Mr lee",
            "that works for mr." to "that works for me.",
            "you and mr and her" to "you and me and her",
            "see dr lee" to "see Dr lee",
            "the jr team won" to "the Jr team won",
            "she has a phd now" to "she has a PhD now",
            "that is ok with me" to "that is ok with me",
            // A word that the list writes only in capitals, typed in lowercase, is meant: never another word, case kept.
            "my pc is slow" to "my pc is slow",
            "burn a cd for me" to "burn a cd for me",
            "back in the uk now" to "back in the uk now",
            "watch the bbc news" to "watch the bbc news",
            "My PC is slow" to "My PC is slow",
            "be curt with them" to "be curt with them",
            "my iphone works" to "my iPhone works",
            "Iphone works" to "iPhone works",
            "see you on friday" to "see you on Friday",
            "jason is here" to "Jason is here",
            "watch it on youtube" to "watch it on YouTube",
            // A rare name may be a slip for another word.
            "a quick cali" to "a quick cali",
            // Typed on purpose: all capitals, or capitals of its own.
            "TITANKEYS is great" to "TITANKEYS is great",
            "the TitanKEYS app" to "the TitanKEYS app",
            // Ordinary words that are also names keep their case.
            "bill me later" to "bill me later",
            "mark my words" to "mark my words",
            "will you come" to "will you come",
        )
        for ((text, expected) in capitals) same(typed(text), expected, "Fixed capitals for \"$text\"")
        val saved = Lists(world.words)
        saved.habits.add("Lok")
        same(typed("jason lok is here", saved), "Jason Lok is here", "A saved word with capitals gets them when typed")
        same(typed("jason lok is here"), "Jason lok is here", "An unsaved word keeps its case")
        val apps = Lists(world.words, phoneNames = mapOf("whatsapp" to "WhatsApp", "spotify" to "Spotify"))
        same(typed("open whatsapp now", apps), "open WhatsApp now", "An app's name on this phone gets its capitals when typed")
        same(typed("play spotify", apps), "play Spotify", "A rare brand from an app's name gets its capitals")
        // The owner's rule, with the app labels that this phone has, against the real base list: an ordinary word never takes
        // a name's capitals ("toggle" became "Toggle" from an app named Toggle), and a brand's capitals wait for the whole word.
        val plain = File("android/assets/swipe/english.combined").useLines { lines ->
            lines.mapNotNull { com.titankeys.engine.TypedPredictions.lowercaseOn(it) }.toHashSet() }
        val labels = com.titankeys.engine.PhoneNames.words(listOf("Toggle", "Spotify", "WhatsApp", "Netflix", "Instagram", "Chrome", "Clock"),
            { world.words.frequency(it).toDouble() }, { it in plain })
        val phone = Lists(world.words, phoneNames = labels)
        must(listOf("toggle", "chrome", "clock").none { it in labels }, "Ordinary words from app names give no capitals: $labels")
        same(typed("toggle the light", phone), "toggle the light", "\"toggle\" stays lowercase beside an app named Toggle")
        same(typed("open spotify", phone), "open Spotify", "\"spotify\" gets the capital the base list gives it")
        same(typed("send it on whatsapp", phone), "send it on WhatsApp", "\"whatsapp\" gets the capitals inside its name")
        same(typed("watch netflix later", phone), "watch Netflix later", "\"netflix\" gets its capital")
        same(typed("my instagram", phone), "my Instagram", "\"instagram\" gets its capital")
        // #91: the dictionary's spelling wins over a phone name's, and a word saved in lowercase wins over both.
        val shouting = com.titankeys.engine.PhoneNames.words(listOf("AUTO", "IKEA", "WhatsApp"),
            { world.words.frequency(it).toDouble() }, { it in plain })
        must("auto" !in shouting, "An app \"AUTO\" gives \"auto\" no capitals: $shouting")
        same(typed("the auto setting", Lists(world.words, phoneNames = shouting)), "the auto setting",
            "\"auto\" stays lowercase beside an app named AUTO")
        same(typed("open whatsapp", Lists(world.words, phoneNames = shouting)), "open WhatsApp", "\"WhatsApp\" still gets its capitals")
        val contactNames = com.titankeys.engine.PhoneNames.words(listOf("JOHN", "AUTO"),
            { world.words.frequency(it).toDouble() }, { it in plain }, true)
        must(contactNames["john"] != "JOHN" && "auto" !in contactNames, "A contact in capitals keeps the dictionary's spelling: $contactNames")
        val lowSaved = Lists(world.words, phoneNames = mapOf("auto" to "AUTO"))
        lowSaved.habits.add("auto")
        same(typed("the auto setting", lowSaved), "the auto setting", "\"auto\" saved in lowercase beats an app's \"AUTO\"")
        // The bar keeps a name's capitals off while the word is in progress, and a tapped word gets them as it goes in.
        val tapping = Typist(world, world.autocorrect(phone), lists = phone,
            words = FakeWords(phone).also { it.completions = listOf("whatsapp", "toggle", "spotify") })
        tapping.type("hi ")
        tapping.type("w")
        same(tapping.bar.contains("WhatsApp"), false, "The bar shows no name capitals while the word is in progress: ${tapping.bar}")
        tapping.choose(tapping.bar.indexOf("whatsapp"))
        same(tapping.text, "hi WhatsApp ", "A tapped \"whatsapp\" goes in as \"WhatsApp\"")
        tapping.type("t")
        tapping.choose(tapping.bar.indexOf("toggle"))
        same(tapping.text, "hi WhatsApp toggle ", "A tapped \"toggle\" stays lowercase")
        same(typed("rose and bill came", Lists(world.words, phoneNames = com.titankeys.engine.PhoneNames.words(listOf("Rose Bill"),
            { world.words.frequency(it).toDouble() }, { it in plain }))), "rose and bill came",
            "A contact's name made of ordinary words gives them no capitals")
        val undone = Typist(world, world.autocorrect(saved), lists = saved).type("titankeys ").backspace().type(" ")
        same(undone.text, "titankeys ", "An undone capital fix stays undone")
    }

    // The Learn my words setting.
    run {
        val store = KeptOnceStore.inMemory()
        val saved = ArrayList<String>()
        val autocorrect = world.wired(Autocorrect(store, { saved += it }, learning = { false }))
        val first = Typist(world, autocorrect).type("teh ").backspace().type(" ")
        same(store.contains("teh"), false, "With learning off, a kept word is not noted")
        same(first.type("and teh ").text, "teh and the ", "With learning off, an undone word stays and a new one is fixed")
        autocorrect.newField()
        Typist(world, autocorrect).type("teh ").backspace().type(" ")
        same(saved.toList(), emptyList<String>(), "With learning off, a word kept on two occasions is not saved")
    }

    // The English spelling setting.
    run {
        val american = world.autocorrect(Lists(world.words, spelling = { PhoneWords.spelled(it, true) }))
        fun inAmerican(text: String) = Typist(world, american).type(text)
        same(typed("recogize ").text, "recognise ", "A fix follows the British setting")
        same(typed("Recogize ").text, "Recognise ", "A respelled fix keeps the capital")
        same(typed("travling ").text, "travelling ", "A scored fix follows the British setting")
        same(typed("orginize ").text, "organise ", "A known misspelling stays British on the British setting")
        same(inAmerican("orginize ").text, "organize ", "A fix follows the American setting")
        same(inAmerican("recogize ").text, "recognize ", "A known misspelling stays American on the American setting")
        same(inAmerican("travling ").text, "traveling ", "A scored fix follows the American setting")
        val canadian = world.autocorrect(Lists(world.words, spelling = { PhoneWords.spelled(it, EnglishSpelling.Variant.CANADIAN) }))
        fun inCanadian(text: String) = Typist(world, canadian).type(text)
        same(inCanadian("orginize ").text, "organize ", "A known misspelling gets American -ize on the Canadian setting")
        same(inCanadian("recogize ").text, "recognize ", "A fix gets American -ize on the Canadian setting")
        same(inCanadian("Recogize ").text, "Recognize ", "A Canadian fix keeps the capital")
        same(inCanadian("travling ").text, "travelling ", "A scored fix keeps the British double l on the Canadian setting")
        same(typed("recogize ").words.typed.toList(), listOf("recognise"), "The word learned is the one written")
        // Spelling a fix the user's way can give back what was typed. That is no fix.
        val circular = world.autocorrect(Lists(world.words, spelling = { if (it == "the") "teh" else if (it == "some") "dome" else it }))
        same(Typist(world, circular).type("teh ").text, "teh ", "A first check that gives back the word is no fix")
        same(Typist(world, circular).type("get dome food ").backspace().text, "get dome food", "A second check that gives back the word offers no undo")
    }
    same(typed("teh ", Field.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)).text, "the ", "A private field is corrected")
    same(typed("teh recieve ", Field.of(InputType.TYPE_CLASS_TEXT, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)).words.typed.toList(), emptyList<String>(), "Nothing is learned from a private field")

    // Where not to correct.
    for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_POSTAL_ADDRESS, InputType.TYPE_TEXT_VARIATION_PERSON_NAME)) {
        same(typed("teh ", Field.of(InputType.TYPE_CLASS_TEXT or variation, 0)).text, "teh ", "Variation $variation must not be corrected")
    }
    same(typed("mail alex@domian ").text, "mail alex@domian ", "An email address in normal text stays")
    same(typed("see https://exmple.com/wrld ").text, "see https://exmple.com/wrld ", "A link in normal text stays")

    // Enter.
    run {
        val send = Typist(world)
        send.editor.enters = Editor.Enter.Action
        send.type("teh")
        send.composer.enter(EnterKey.Press.Send)
        send.settle()
        same(send.text, "teh", "Nothing is changed before an app acts on Enter")
        same(send.editor.enterPresses, 1, "Enter reaches the app")
    }
    same(typed("get dome\nfood ").text, "get dome\nfood ", "The second check does not reach over a new line")

    // Off, and not loaded.
    same(Typist(world, null).type("teh ").text, "teh ", "With the setting off, nothing changes")
    val waiting = world.autocorrect().also { it.corrector = null }
    same(Typist(world, waiting).type("teh ").text, "teh ", "Before the data loads, nothing changes")

    // Swiped words.
    same(Typist(world).swipe("teh").type(" ").text, "teh ", "A swiped word is never changed")
    same(Typist(world).swipe("dome").type(" food ").text, "dome food ", "A swiped word is not a word to review")
    same(Typist(world).type("get ").swipe("dome").type("food ").text, "get dome food ", "A swiped word between typed words stays")
    same(Typist(world).type("get dome ").swipe("food").text, "get some food ", "A swiped word is context for the typed word before it")
    run {
        val typist = Typist(world).type("get dome ").swipe("food")
        typist.backspace()
        same(typist.text, "get dome food ", "Backspace after that fix restores the typed word and keeps the swiped word")
    }
    run {
        val typist = Typist(world).swipe("hello")
        typist.composer.backspace(false)
        typist.settle()
        typist.backspace()
        typist.type("p ")
        same(typist.words.corrected.toList(), listOf("hellp"), "Fixing a swiped word by hand still teaches the swipe engine")
        same(typist.text, "hellp ", "A word being fixed by hand is not corrected")
    }

    // Vibration.
    same(typed("teh ").vibrations, 1, "A fix at Space vibrates")
    same(typed("teh,").vibrations, 1, "A fix at punctuation vibrates")
    same(typed("teh\n").vibrations, 1, "A fix before a new line vibrates")
    same(typed("teh").also { it.composer.symbol("."); it.settle() }.vibrations, 1, "A fix at a symbol vibrates")
    same(typed("get dome food ").vibrations, 1, "A second-check fix vibrates")
    same(typed("hello there ").vibrations, 0, "A word that stays does not vibrate")
    same(typed("teh ").backspace().vibrations, 1, "Backspace that restores a word does not vibrate")
    same(Typist(world, null).type("teh ").vibrations, 0, "With the setting off, nothing vibrates")
    same(Typist(world).type("ths").swipe("is").also { same(it.text, "this is ", "A swiped word fixes the word before it") }.vibrations, 0,
        "A fix that lands as a swipe ends does not vibrate")
    same(Typist(world).type("get dome ").swipe("food").also { same(it.text, "get some food ", "A swiped word is context") }.vibrations, 0,
        "A second-check fix that lands as a swipe ends does not vibrate")
    run {
        fun swipedLookAlike() = Typist(world).also { it.words.lookAlike = "we're" }.swipe("were")
        swipedLookAlike().type("going ").also {
            same(it.text, "we're going ", "A typed word can change the swiped look-alike before it")
            same(it.vibrations, 1, "A look-alike that a typed word changes vibrates")
        }
        swipedLookAlike().swipe("going").also {
            same(it.text, "we're going ", "A swiped word can change the swiped look-alike before it")
            same(it.vibrations, 0, "A look-alike that changes as a swipe ends does not vibrate")
        }
    }
}

/** Where suggestions are allowed the bar always has words, and popular sentence starts fill it when nothing else can. */
/** In the interactive guide, a word that comes out different has the guide's word on the strip, one touch away. */
/** Snippets and emoji shortcodes (issues 47 and 50) go through the composer like an autocorrect, with the same Backspace undo. */
private fun expansions(world: Realistic) {
    val snippets = mapOf("addr" to "1 Main Street", "hi" to "Hello there")
    val emoji = mapOf("smile" to "😄", "smiley" to "😃", "+1" to "👍")
    fun typist(field: Field = Typist.FIELD) =
        Typist(world, field = field).also { it.composer.expansions = Expansions(snippets, ';', emoji) }
    // Without Space after , ; : a mark straight after a word keeps the next letter against it.
    fun unspaced() = typist().also { it.composer.commaSpace = { false } }

    same(typist().type("at ;addr ").text, "at 1 Main Street ", "Space after a shortcut puts in the snippet")
    same(typist().type("at ;addr ").backspace().text, "at ;addr ", "Backspace straight after puts the shortcut back")
    same(typist().type("at ;addr ").backspace().type("x").text, "at ;addr x", "Typing goes on after the shortcut")
    same(typist().type("at ;addr ").type("now").backspace().text, "at 1 Main Street no", "A later Backspace is a normal one")
    same(typist().type(";hi ").text, "Hello there ", "At the start of the text")
    same(unspaced().type("a;addr ").text, "a;addr ", "Not inside a word")
    same(typist().type("a;addr ").text, "a; addr ", "Not inside a word, where the mark gets its space")
    same(unspaced().type("at ;adr ").text, "at;adr ", "Not for a shortcut that is not saved: the space moves behind the mark as before")
    same(typist().type("at ;adr ").text, "at; adr ", "A shortcut that is not saved gets the space after its mark")
    same(typist().type("at ;addr ").backspace().text, "at ;addr ", "Backspace puts back the shortcut that went in through a space")
    typist().type("at ;addr and more ").also {
        must(it.words.typed.none { word -> word in setOf("Main", "Street", "1") }, "No word of a snippet is learned")
        must(it.words.pairs.none { pair -> "Main" in pair || "Street" in pair }, "No pair of a snippet is learned")
    }
    val password = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
    same(typist(field = password).type(";addr ").text, ";addr ", "Never in a password field")
    same(typist(field = Field.Exact).type(";addr ").text, ";addr ", "Never with exact typing")

    same(typist().type("ok :smile:").text, "ok 😄", "A closing colon puts in the emoji")
    same(typist().type("ok :smile:").backspace().text, "ok :smile:", "Backspace puts the shortcode back")
    same(typist().type("ok :+1: ").text, "ok 👍 ", "A name with a plus")
    same(typist().type("at 12:30:").text, "at 12:30:", "A time is not a shortcode")
    same(unspaced().type("ok :nothing:").text, "ok :nothing:", "An unknown name stays as typed")
    same(unspaced().type("ok :nothing: ").text, "ok:nothing: ", "and its Space moves the space behind the colon")
    same(typist().type("ok :nothing: ").text, "ok: nothing: ", "with the space after its colon")
    same(typist().type("Note :smile:").text, "Note 😄", "A shortcode still works after a colon that got its space")
    typist().type("at ;a").also {
        same(it.bar, listOf("1 Main Street"), "The strip offers a snippet after a mark that got its space")
        same(it.choose(0).text, "at 1 Main Street ", "A touch there puts in the snippet")
    }
    same(typist(field = password).type(":smile:").text, ":smile:", "No shortcode in a password field")

    typist().type("ok :smi").also {
        same(it.bar, listOf("😄", "😃"), "The strip offers emoji for a part of a name")
        same(it.choose(1).text, "ok 😃", "A touch puts in that emoji")
        same(it.backspace().text, "ok :smi", "Backspace puts back what was typed")
    }
    typist().type("at ;a").also {
        same(it.bar, listOf("1 Main Street"), "The strip offers a snippet for a part of its shortcut")
        same(it.choose(0).text, "at 1 Main Street ", "A touch puts in the snippet with a space")
    }
    same(Typist(world).also { it.composer.commaSpace = { false } }.type("at ;addr ").text, "at;addr ",
        "Nothing expands when there are no snippets")

    // With / as the start, the default since 2.1: a saved shortcut expands, and every other / types exactly as with no snippets.
    fun slash() = Typist(world).also { it.composer.expansions = Expansions(snippets + ("or" to "OR") + ("2" to "two"), '/', emoji) }
    same(slash().type("at /addr ").text, "at 1 Main Street ", "Space after a / shortcut puts in the snippet")
    same(slash().type("at /addr ").backspace().text, "at /addr ", "Backspace straight after puts the / shortcut back")
    // Bug hunt #30: a snippet longer than the editor's window of text, up to the 4,000 characters Settings takes.
    val long = "x".repeat(3000)
    val longSnippet = Typist(world).also { it.composer.expansions = Expansions(mapOf("long" to long), '/', emoji) }
    same(longSnippet.type("at /long ").text, "at $long ", "A long snippet goes in")
    same(longSnippet.backspace().text, "at /long ", "Backspace straight after puts the shortcut of a long snippet back")
    same(slash().type("/hi ").text, "Hello there ", "A / shortcut at the start of the text")
    same(slash().type("at /adr ").text, "at /adr ", "A / with no saved shortcut stays, with its space where it was typed")
    for (typed in listOf("this and/or that ", "see http://example.com/addr ", "on 1/2 and 12/25/2026 ", "in /usr/bin ", "r/android ",
        "a/addr ", "50/50 ", "/ ", "w/o ", "he/she ")) {
        same(slash().type(typed).text, Typist(world).type(typed).text, "\"$typed\" types as with no snippets")
    }

    // The start once 2.1 is installed: / for a new install and for whoever had ; and never made a snippet. Anyone else keeps theirs.
    same(TypingSettings.snippetStartAfterUpdate(null, false), "/", "A new install gets /")
    same(TypingSettings.snippetStartAfterUpdate(null, true), ";", "The old default stays for someone with snippets")
    same(TypingSettings.snippetStartAfterUpdate(";", false), "/", "A ; with no snippet ever made becomes /")
    same(TypingSettings.snippetStartAfterUpdate(";", true), ";", "A ; with snippets stays")
    same(TypingSettings.snippetStartAfterUpdate(",", false), ",", "Another old start stays, snippets or not")
    same(TypingSettings.snippetStartAfterUpdate("\\", true), "\\", "A backslash stays")
    same(TypingSettings.snippetStartAfterUpdate("/", true), "/", "A / stays")
    same(TypingSettings.snippetStartAfterUpdate("x", false), "/", "Something broken counts as the old default")
    same(TypingSettings.snippetStartAfterUpdate("x", true), ";", "and stays ; for someone with snippets")
    must(TypingSettings.SNIPPET_STARTS.none { Expansions.nameChar(it) || it == ':' || it.isWhitespace() },
        "No offered start can be part of a shortcut or start an emoji name")

    // Fields with no suggestions (issue 45): keys type as they are, and the touchpad types no words.
    val email = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0)
    same(Typist(world, field = email).swipe("hello").text, "", "A swipe types no word in an email field")
    same(Typist(world, field = password).swipe("hello").text, "", "A swipe types no word in a password field")
    same(Typist(world, field = password).tap("a").text, "", "A light touch types nothing in a password field")
    fun panelSymbol(field: Field, symbol: String) = Typist(world, field = field).type("a").also {
        it.composer.symbol(symbol)
        it.settle()
    }.text
    same(panelSymbol(password, "&"), "a&", "A symbol from the panel goes in alone in a password")
    same(panelSymbol(email, ";"), "a;", "A symbol from the panel goes in alone in an email field")
    same(panelSymbol(Typist.FIELD, "&"), "a&", "Prose gets \"&\" as typed too (owner, 2026-11-22)")
    same(panelSymbol(Typist.FIELD, ";"), "a; ", "Prose still gets a space after \";\"")
    same(Typist(world, field = password).type("Ab1 x").text, "Ab1 x", "A password is typed as it is")
}

/**
 * Spaces after typed marks: Space after a sentence (one, two or none), Space after , ; : and Double Space types a full stop.
 * The spaces go in when the next letter comes, never twice, and never inside numbers, addresses or abbreviations.
 */
/**
 * French's no-break spaces (#154), as the keyboard types them: before ? ! : ; and », after «, in France; a space typed there, or a
 * swipe's, stays as the no-break one instead of going; Canada only before : and round the guillemets; elsewhere, none.
 */
private fun frenchSpaces(world: Realistic) {
    val nb = " "
    val france = MarkSpacing.Marks("?!:;»", "«")
    fun typist(marks: MarkSpacing.Marks = france, field: Field = Typist.FIELD) =
        Typist(world, autocorrect = null, field = field).also { it.composer.noBreakMarks = { marks } }
    same(typist().type("ca va?").text, "ca va$nb?", "French: a no-break space goes in before ?")
    same(typist().type("oui!non;bon:fin").text, "oui$nb! non$nb; bon$nb: fin", "And before ! ; and :, with the space after as usual")
    same(typist().type("ca va ?").text, "ca va$nb?", "A space typed before the mark stays, as the no-break one")
    same(typist().swipe("bonjour").type("!").text, "bonjour$nb!", "A swipe's space stays too, as the no-break one")
    same(typist().type("quoi?!").text, "quoi$nb?!", "?! takes one space, before the first")
    same(typist().type("vers 10:30").text, "vers 10:30", "A time stays together")
    same(typist().type("https://").text, "https://", "A link's colon stays against it")
    same(typist().type("«oui»").text, "«${nb}oui$nb»", "Inside the guillemets")
    same(typist().type("ca va?").backspace().text, "ca va$nb", "Backspace takes the mark, and leaves the space")
    same(typist(MarkSpacing.Marks(":»", "«")).type("ca va?").text, "ca va?", "Canada: nothing before ?")
    same(typist(MarkSpacing.Marks(":»", "«")).type("note:oui").text, "note$nb: oui", "Canada: before :")
    same(typist(MarkSpacing.Marks.NONE).type("ca va ?").text, "ca va ?", "With no spaced marks, as English: a space typed before ? stays as typed")
    same(typist(MarkSpacing.Marks.NONE).type("ca va ? ").text, "ca va? ", "and the next Space moves it behind the mark")
    same(typist(MarkSpacing.Marks.NONE).type("ca va ? ").backspace().text, "ca va ?", "which Backspace undoes")
    same(typist(MarkSpacing.Marks(":»", "«")).type("ca va ? ").text, "ca va? ", "Canada: the same before ?")
    same(typist().type("oui , non").text, "oui, non", "France: a space typed before a comma moves on Space, as in English")
    same(typist().type("oui ,non ").text, "oui, non ", "and on the next word's Space")
    same(typist().type("oui , ").backspace().text, "oui ,", "and Backspace puts back what was typed")
    same(typist().type("oui , ").backspace().type(" ca va ? ").text, "oui , ca va$nb? ",
        "An undone comma leaves French's own space before ? as it was")
    same(typist().type("ca va ?oui ").text, "ca va$nb? oui ", "French's own space before ? stays where it is")
    same(typist().type("ca va ? ").backspace().text, "ca va$nb?", "A no-break space isn't moved by Space: Backspace takes the space after")
    same(typist(field = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 0)).type("site?").text, "site?",
        "Not in an address field")
}

private fun markSpacing(world: Realistic) {
    val sentences = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
    fun typist(sentence: Int = 1, comma: Boolean = true, fullStop: Boolean = true, field: Field = sentences,
               capitals: Boolean = true, autocorrect: Boolean = false) =
        Typist(world, autocorrect = if (autocorrect) world.autocorrect() else null, field = field, autoCapitalise = capitals).also {
            it.composer.sentenceSpaces = { sentence }
            it.composer.commaSpace = { comma }
            it.composer.autoPunctuation = { fullStop }
        }

    // Space after a sentence, each choice.
    same(typist().type("hi.there").text, "Hi. There", "One space goes in after a full stop, and the next word gets its capital")
    same(typist().type("really?yes!great").text, "Really? Yes! Great", "One space after ? and !")
    same(typist(sentence = 2).type("hi.there").text, "Hi.  There", "Two spaces after a full stop")
    same(typist(sentence = 2).type("really?yes").text, "Really?  Yes", "Two spaces after ?")
    same(typist(sentence = 0).type("hi.there").text, "Hi.there", "Don't add spaces leaves the letter against the mark")
    same(typist().type("hi.").text, "Hi.", "Nothing goes in until a letter comes")
    same(typist().type("hi. there").text, "Hi. There", "A space typed by hand is the only one")
    same(typist(sentence = 2).type("hi. there").text, "Hi. There", "A space typed by hand adds no second one")
    same(typist(capitals = false, field = Typist.FIELD).type("hi.there").text, "hi. there", "Without capitals the space still goes in")
    // On the phone the automatic Shift is off straight after a mark, so the letter that brings the spaces gets its capital itself.
    typist(capitals = false).also { it.composer.sentenceCapitals = { true } }.type("hi.there,you").also {
        same(it.text, "hi. There, you", "A letter after a full stop gets its capital from the setting")
    }
    same(typist(capitals = false).type("hi.there").text, "hi. there", "With Capital letter to start a sentence off, it stays small")
    same(typist().type("hi,there").text, "Hi, there", "A comma brings no capital")
    same(typist().type("item 3.next").text, "Item 3. Next", "A number before a full stop ends a sentence")
    same(typist(capitals = false, field = Typist.FIELD).type("hi,com now").text, "hi, com now", "A comma is never part of an address")

    // Space after , ; : on and off.
    same(typist().type("one,two;three:four").text, "One, two; three: four", "One space after , ; and :")
    same(typist(sentence = 2).type("one,two").text, "One, two", "Two spaces after a sentence give a comma only one")
    same(typist(comma = false).type("one,two;three:four").text, "One,two;three:four", "Off, the marks stay against the letter")
    same(typist(sentence = 0).type("one,two.three").text, "One, two.three", "The comma setting works with Don't add spaces")
    same(typist(comma = false).type("one,two.three").text, "One,two. Three", "Space after a sentence works with the comma setting off")
    same(typist().type("hello ,world ").text, "Hello, world ", "A space typed before a comma moves after it at the next Space")
    same(typist(comma = false).type("hello ,world ").text, "Hello,world ", "With Space after , ; : off, the space goes")
    same(typist(sentence = 2).type("hi .there ").text, "Hi.  there ", "Two spaces after a sentence")

    // Double Space types a full stop, on and off.
    fun quick(typist: Typist) = typist.type("hi ").quickSpace()
    same(quick(typist()).text, "Hi. ", "Double Space types a full stop")
    same(quick(typist()).type("there").text, "Hi. There", "The next word after the double Space full stop gets no more spaces")
    same(quick(typist(sentence = 2)).type("there").text, "Hi.  There", "With two spaces, the double Space full stop gives two")
    same(quick(typist(sentence = 0)).type("there").text, "Hi. There", "Don't add spaces keeps the full stop's own space")
    same(quick(typist(fullStop = false)).type("there").text, "Hi  there", "Off, two spaces stay spaces")
    same(typist().type("hi. ").quickSpace().type("there").text, "Hi.  There", "Two spaces typed by hand after a full stop stay two")
    // Each language's own full stop (InputMethod.Rules.fullStop): Chinese and Japanese, Hindi, Thai, and English unchanged.
    fun inLanguage(mark: String, sentence: Int = 1) = typist(sentence = sentence, capitals = false, field = Typist.FIELD)
        .also { it.composer.fullStopMark = { mark } }
    same(quick(inLanguage("。")).text, "hi。", "Chinese and Japanese: a double Space types 。 with no space after it")
    same(quick(inLanguage("。", sentence = 2)).text, "hi。", "and Two spaces after a sentence gives 。 none either")
    same(quick(inLanguage("। ")).text, "hi। ", "Hindi: a double Space types । and its space")
    same(quick(inLanguage("। ", sentence = 2)).text, "hi।  ", "and two spaces with Two spaces after a sentence")
    // Night run, 2026-11-20: नमस्ते ends in the vowel sign े, a mark, not a letter, and gave three spaces.
    same(inLanguage("। ").type("नमस्ते ").quickSpace().text, "नमस्ते। ", "Hindi: a word ending in a vowel sign gets । too")
    same(quick(inLanguage("")).text, "hi  ", "Thai has no full stop: two Spaces stay two spaces")
    same(quick(inLanguage(". ")).text, "hi. ", "The default is English's")

    // Every combination: the same keys never give a double space or a misfire.
    for (sentence in 0..2) for (comma in listOf(true, false)) for (fullStop in listOf(true, false)) {
        val name = "sentence $sentence, comma $comma, full stop $fullStop"
        val after = when (sentence) { 0 -> ""; 1 -> " "; else -> "  " }
        val commaAfter = if (comma) " " else ""
        val typed = typist(sentence, comma, fullStop).type("so,yes.ok?no")
        same(typed.text, "So,${commaAfter}yes.${after}${if (sentence > 0) "Ok" else "ok"}?${after}${if (sentence > 0) "No" else "no"}",
            "Marks get their spaces ($name)")
        val shortcut = quick(typist(sentence, comma, fullStop)).type("there")
        val expected = if (!fullStop) "Hi  there" else if (sentence == 2) "Hi.  There" else "Hi. There"
        same(shortcut.text, expected, "Space, Space and a word ($name)")
        val handTyped = typist(sentence, comma, fullStop).type("hi. there, you")
        same(handTyped.text, "Hi. There, you", "Spaces typed by hand stay as they are ($name)")
        must("   " !in typist(sentence, comma, fullStop).type("a.b,c").text, "No run of three spaces ($name)")
    }

    // Never in numbers, addresses, after an ellipsis or a known abbreviation, or before a closing quote or bracket.
    for (text in listOf("pi is 3.14", "about 1,000 now", "at 12:30 then", "go to www.example.com now", "see http://example.com now",
        "mail me at name@x.com now", "wait...what", "ask Mr.Smith", "ask Dr.Who", "use e.g.this", "the U.S.A. too")) {
        same(typist(capitals = false, field = Typist.FIELD).type(text).text, text, "No space in \"$text\"")
    }
    same(typist(capitals = false, field = Typist.FIELD).type("see example.com now").text, "see example.com now",
        "A web address goes back together when its last part ends")
    same(typist().type("see example.com now").text, "See example.com now", "with its letters as typed")
    same(typist(capitals = false, field = Typist.FIELD).type("open notes.txt now").text, "open notes.txt now", "A file name too")
    same(typist(capitals = false, field = Typist.FIELD).type("mail john.smith@x.com now").text, "mail john.smith@x.com now",
        "A name before @ goes back together")
    same(typist(capitals = false, field = Typist.FIELD).type("see atlas.co.uk now").text, "see atlas.co.uk now", "An address in parts")
    same(typist().type("he said \"hi.\"then").text, "He said \"hi.\"then", "Nothing after a closing quote")
    same(typist().type("(see this.)then").text, "(see this.)then", "Nothing after a closing bracket")
    same(typist().type("(see this).then").text, "(see this). Then", "A mark after a closing bracket still ends the sentence")
    same(typist().type("hi.\nthere").text, "Hi.\nThere", "A new line needs no space")
    same(typist().type("hi.1").text, "Hi.1", "A digit gets no space")
    same(typist().type("hi.com").text, "Hi. Com", "Until the word ends, the letters may still be a word")
    same(typist().type("hi.come here").text, "Hi. Come here", "A word that only starts like an address keeps its space")

    // Exact typing, passwords, addresses and email fields stay as they are.
    val password = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
    val url = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 0)
    val email = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0)
    for ((name, field) in listOf("exact typing" to Field.Exact, "a password" to password, "an address bar" to url, "an email field" to email)) {
        same(typist(field = field, capitals = false).type("ab.cd,ef").text, "ab.cd,ef", "No spaces with $name")
        same(typist(field = field, capitals = false, sentence = 2).type("ab ").quickSpace().text, "ab  ", "No full stop with $name")
    }

    // Backspace straight after takes out the spaces and only those.
    same(typist().type("hi.t").backspace().text, "Hi.t", "Backspace takes out the space and leaves the mark and the letter")
    same(typist(sentence = 2).type("hi.t").backspace().text, "Hi.t", "One Backspace takes out both spaces")
    same(typist().type("one,t").backspace().text, "One,t", "Backspace takes out the space after a comma")
    same(typist().type("hi.t").backspace().type("xt").text, "Hi.txt", "Typing goes on after it")
    same(typist().type("hi.th").backspace().text, "Hi. T", "A later Backspace is a normal one")
    same(typist().type("hi.t").backspace().backspace().text, "Hi.", "A second Backspace deletes the letter")

    // Holding the key for its symbol puts the symbol straight after the mark.
    typist().type("hi.q").also {
        it.composer.replaceLetter("?")
        it.settle()
        same(it.text, "Hi.?", "A held letter's symbol replaces the letter and its space")
    }

    // A swipe or a light touch after a sentence follows Two spaces too.
    same(typist(sentence = 2).type("Hi.").swipe("there").text, "Hi.  There ", "A swiped word after a sentence gets two spaces")
    same(typist(sentence = 2).type("Hi.").tap("a").text, "Hi.  A ", "A light touch after a sentence gets two spaces")
    same(typist(sentence = 2).type("Hi,").swipe("there").text, "Hi, there ", "A swiped word after a comma gets one")
    same(typist(sentence = 0).type("Hi.").swipe("there").text, "Hi. There ", "A swiped word still brings its own space")

    // With autocorrect: a fix before the mark stays when the sentence goes on, and an address takes it back.
    same(typist(autocorrect = true).type("I went hme.then").text, "I went home. Then", "A fix before a full stop stays")
    same(typist(autocorrect = true, capitals = false, field = Typist.FIELD).type("open teh.txt now").text, "open teh.txt now",
        "An address takes back the fix before its full stop")
}

private fun theGuideOffersItsWord(world: Realistic) {
    fun guide(miss: Boolean = false) = Typist(world, null).also {
        it.composer.intended = { "to" }
        it.composer.nearMiss = { right -> if (miss) right.reversed() else null }
    }
    val swiped = guide().swipe("tp")
    same(swiped.bar.take(2), listOf("tp", "to"), "A swipe that came out different has the guide's word second")
    same(swiped.choose(1).text, "to ", "One touch puts the guide's word in")
    same(guide().swipe("to").bar, listOf("to"), "A swipe that came out right has nothing added")
    same(guide(miss = true).swipe("to").bar, listOf("ot", "to"), "A near miss always puts a wrong word in, with the right one second")
    same(guide(miss = true).swipe("to").text, "ot ", "The wrong word is what the near miss types")
    same(guide(miss = true).swipe("tp").bar.take(2), listOf("tp", "to"), "A swipe that read another word puts that in first")
    same(guide().type("tp").bar.firstOrNull(), "to", "Typed letters that are not the guide's word have it on the strip")
    same(guide().type("tp").choose(0).text, "to ", "One touch puts it in place of the letters")
    same(guide().type("to").bar.drop(1).contains("to"), false, "Letters that are the guide's word need nothing more")
    same(Typist(world, null).swipe("tp").bar, listOf("tp"), "Outside the guide nothing is added")
}

private fun suggestionBar(world: Realistic) {
    val sentences = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
    val capital = listOf("I", "The", "Hello", "You")
    val inside = listOf("I", "the", "hello", "you")
    fun fakeWords() = FakeWords(Lists(world.words))
    fun typist(words: FakeWords = fakeWords(), field: Field = sentences, capitals: Boolean = true) =
        Typist(world, null, field, autoCapitalise = capitals, words = words)

    // The models are still loading, so completions wait.
    run {
        val words = fakeWords().also { it.completions = null }
        val loading = typist(words)
        same(loading.bar, capital, "While the models load, an empty field shows starts at once")
        loading.type("he")
        same(loading.bar, inside, "While the models load, typing keeps starts on the bar")
        loading.choose(1)
        same(loading.text, "He the ", "A start can be chosen while the models load")
        words.completions = listOf("real")
        loading.type("x")
        // #98: Space keeps "x", so it is the middle word, with the real words beside it.
        same(loading.bar, listOf("x", "real"), "Real words take over once the models answer")
        val answered = typist(fakeWords().also { it.completions = null })
        answered.words.unanswered.removeLast()(listOf("real", "words"))
        same(answered.bar, listOf("real", "words"), "A completion that was waiting replaces the starts")
    }
    same(typist(fakeWords().also { it.starts = emptyList() }).bar, listOf("I", "The", "Hello"), "Before the word lists load, the few starts show")

    // No word fits the text.
    run {
        val typist = typist().type("Xqzv")
        same(typist.bar, inside, "A typed word with no suggestions shows starts")
        typist.choose(1)
        same(typist.text, "Xqzv the ", "A start goes after the typed word and keeps it")
        same(typist.bar, inside, "The bar goes on with starts after the choice")
    }

    // Selected text.
    run {
        val typist = typist().type("Hello world. ").select(6, 11)
        same(typist.bar, inside, "Selected text shows starts, in the case the text before it asks for")
        typist.choose(1)
        same(typist.text, "Hello the. ", "A start replaces the selected word and adds no space before a full stop")
        same(typist().type("Hello there").select(0, 11).also { same(it.bar, capital, "A selection at the start is a sentence start") }.choose(1).text, "The ",
            "A start replaces all the selected text")
    }

    // The cursor is against a word.
    run {
        val words = fakeWords().also { it.completions = listOf("wrong") }
        val typist = typist(words).type("Good morning")
        same(typist.select(5).bar, inside, "A cursor just before a word shows starts")
        typist.choose(1)
        same(typist.text, "Good the morning", "A start goes in with a space on each side of it where needed")
        val inWord = typist(words).type("Good").select(2)
        same(inWord.bar, inside, "A cursor inside a word shows starts")
        same(inWord.choose(0).text, "Go I od", "A start splits the word instead of joining it")
    }

    // The app doesn't say what is in its field.
    run {
        val typist = typist()
        typist.editor.unreadable = true
        typist.composer.start(typist.field, -1, -1)
        typist.settle()
        same(typist.bar, capital, "A field that hides its text still shows starts")
        same(typist.choose(1).text, "The ", "A start goes into a field that hides its text")
        same(typist.bar, capital, "The bar stays full after that")
    }

    // A swipe that found nothing.
    run {
        val words = fakeWords().also { it.completions = listOf("real") }
        val typist = typist(words).type("Hello ")
        words.completions = emptyList()
        same(typist.swipe("").bar, inside, "A swipe that finds nothing leaves starts on the bar")
    }

    // Words stay up while a swipe is read and after the keyboard has finished a key.
    run {
        val words = fakeWords().also { it.completions = listOf("real") }
        val typist = typist(words).type("Hello ")
        words.holdSwipes = true
        same(typist.swipe("there").bar, listOf("real"), "The bar keeps its words while a swipe is read")
        words.unrecognised.removeFirst()()
        typist.settle()
        same(typist.bar, listOf("there"), "A swiped word then takes over")
    }

    // Enter sent the message, but nothing else happened.
    run {
        val words = fakeWords().also { it.completions = listOf("real") }
        val typist = typist(words).type("Hello")
        typist.editor.enters = Editor.Enter.Action
        typist.composer.enter(EnterKey.Press.Send)
        words.completions = emptyList()
        typist.settle()
        same(typist.bar, inside, "When Enter changes nothing, the bar is not left empty")
    }

    // A reset that nothing follows.
    run {
        val words = fakeWords()
        val typist = typist(words).type("Hello ")
        words.holdSwipes = true
        typist.swipe("there")
        typist.editor.text += "x"
        words.unrecognised.removeFirst()()
        typist.settle()
        same(typist.bar, inside, "A swipe that the text outran leaves words on the bar")
        val refused = typist(fakeWords()).type("Hello ")
        refused.editor.refuses = true
        refused.composer.type("a")
        refused.settle()
        same(refused.bar, inside, "An edit that the app refused leaves words on the bar")
    }

    // A word held on the strip to forget it.
    run {
        val typist = typist(fakeWords())
        val shown = typist.bar
        same(typist.composer.shownWord(1), shown[1] to "", "The held place names the word under the finger")
        typist.composer.hide(shown[0])
        same(typist.bar, shown.drop(1), "A held word leaves the bar while its Undo shows")
        typist.composer.unhide(shown[0])
        same(typist.bar, shown, "Undo puts the word back in its place")
        typist.composer.hide(shown[0])
        same(typist.choose(0).text, shown[1] + " ", "A touch after a held word picks the word now in that place")
    }
    run {
        val words = fakeWords().also { it.completions = listOf("the", "then") }
        val typist = typist(words).type("teh")
        // #98: with no corrector, Space keeps "Teh", so it is the middle word and "the" is beside it.
        same(typist.composer.shownWord(1), "the" to "Teh", "A held fix names the letters it would replace")
    }

    // Every start was blocked, or the search words were.
    same(typist(fakeWords().also { it.blocked += "the" }).bar, listOf("I", "Hello", "You"), "A blocked word is not offered")
    run {
        val search = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 0)
        same(typist(field = search).bar, listOf("What", "How", "Where"), "An empty search bar keeps its own starters")
        same(typist(field = search, words = fakeWords().also { it.blocked += listOf("what", "how", "where") }).bar, listOf("I", "the", "hello", "you"),
            "With the search starters blocked, the bar still has words")
    }

    // A new field does not show what the last one offered.
    run {
        val words = fakeWords().also { it.completions = listOf("old") }
        val typist = typist(words)
        same(typist.bar, listOf("old"), "The first field shows its own words")
        words.completions = null
        typist.composer.start(sentences, 0, 0)
        same(typist.bar, listOf("old"), "A restart of the same field keeps its words until new ones arrive")
        typist.editor.fieldId = 2
        typist.composer.start(sentences, 0, 0)
        same(typist.bar, capital, "A new field shows starts, not the last field's words")
    }

    // Capitals.
    same(typist().bar, capital, "An empty field starts a sentence")
    same(typist().type("Hi. ").bar, capital, "A full stop starts a sentence")
    same(typist().type("Hi\n").bar, capital, "A new line starts a sentence")
    same(typist().type("well ").bar, inside, "Mid-sentence, only I keeps its capital")
    same(typist(fakeWords().also { it.starts = listOf("I'm", "I've", "the") }).type("well ").bar, listOf("I'm", "I've", "the"), "Mid-sentence, I'm keeps its capital")
    same(typist(field = Field.of(InputType.TYPE_CLASS_TEXT, 0)).bar, inside, "A field without sentence capitals gets none")
    same(typist(capitals = false).bar, inside, "With the setting off, nothing gets a capital")

    // Fields where suggestions are off.
    val noBar = listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
        InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
        InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)
    for (variation in noBar) {
        val field = Field.of(InputType.TYPE_CLASS_TEXT or variation, 0)
        val words = fakeWords().also { it.completions = null }
        val typist = typist(words, field = field)
        same(typist.bar, emptyList<String>(), "Variation $variation shows nothing in an empty field")
        typist.type("abc").select(1, 2)
        same(typist.bar, emptyList<String>(), "Variation $variation shows nothing for a selection")
        same(typist.select(1).bar, emptyList<String>(), "Variation $variation shows nothing inside a word")
        same(typist.choose(0).text, "abc", "Variation $variation has no words to touch")
    }
    val addressBar = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0)
    same(addressBar.suggestions, true, "An address bar that asks for no suggestions must still get the bar")
    same(typist(field = addressBar).bar, inside, "An empty address bar shows words")
    same(typist(field = Field.None).bar, emptyList<String>(), "A field with no text words shows nothing")
    same(typist(field = Field.of(InputType.TYPE_CLASS_NUMBER, 0)).bar, emptyList<String>(), "A number field shows nothing")

    // Touching a start.
    run {
        val words = fakeWords()
        val typist = typist(words).choose(1)
        same(typist.text, "The ", "A start goes in with the space after it")
        same(words.typed.toList(), emptyList<String>(), "A start teaches no saved word")
        same(typist.type("cat ").text, "The cat ", "Typing carries on after a start")
    }
    run {
        val words = fakeWords()
        val typist = typist(words)
        typist.composer.choose(1)
        typist.type(",")
        same(typist.text, "The,", "Punctuation takes the place of a start's space, as it does for any word")
    }
    run {
        val words = fakeWords()
        val typist = typist(words).swipe("hello")
        typist.backspace()
        typist.backspace()
        // #98: Space keeps "Hell" as it stands, so it is the middle word; the start follows it.
        same(typist.choose(typist.bar.indexOf("the")).text, "Hell the ", "A start can follow a swiped word that is being fixed")
        same(words.corrected.toList(), emptyList<String>(), "A start says nothing about the swipe before it")
        same(words.typed.toList(), emptyList<String>(), "A start does not save what was being fixed")
    }
    run {
        val typist = typist().type("Xqzv")
        same(typist.choose(1).words.typed.toList(), emptyList<String>(), "A start does not save the word typed before it")
    }
    run {
        val typist = typist()
        typist.editor.text = "changed"
        same(typist.choose(1).text, "changed", "A start offered for other text does nothing")
    }
    run {
        val typist = typist()
        val before = typist.bar
        must(before.isNotEmpty(), "Starts are on the bar")
        same(typist.type("H").text, "H", "A key types as it does with any other words on the bar")
    }
}

/**
 * Fix earlier words (owner, 2026-11-20): Small fixes keeps to apostrophes, slips on rare words and short non-words; Off changes
 * nothing behind the cursor; Bold allows the rest. With a Cantonese input method on, its syllables are left as typed.
 */
private fun earlierWords() {
    val common = mapOf("are" to 250, "were" to 240, "the" to 255, "they" to 240, "food" to 200, "good" to 230, "their" to 230,
        "dome" to 90, "some" to 240, "has" to 240, "is" to 255, "this" to 250)
    val known = { word: String -> word.lowercase() in common }
    val frequency = { word: String -> common[word.lowercase()] ?: 0 }
    fun small(word: String, fixed: String, fixedBefore: Boolean = false) =
        EarlierWords.allows(EarlierWords.SMALL, word, fixed, fixedBefore, known, frequency)
    same(small("its", "it's"), true, "Small: an apostrophe")
    same(small("were", "we're"), true, "Small: were to we're is an apostrophe only")
    same(small("dome", "some"), true, "Small: a slip on a rare word")
    same(small("hs", "has"), true, "Small: a short non-word")
    same(small("ja", "is"), true, "Small: ja to is, unless Cantonese is on")
    same(small("are", "were"), false, "Small: never a common word for another")
    same(small("food", "good"), false, "Small: food to good is a guess at the meaning")
    same(small("their", "they're"), false, "Small: their to they're changes letters")
    same(small("the", "this", fixedBefore = true), false, "Small: never changes its mind about a fix")
    same(small("wierd", "weird"), true, "Small: two letters swapped are one slip")
    same(small("tehn", "than"), false, "Small: two keys away")
    same(EarlierWords.allows(EarlierWords.OFF, "its", "it's", false, known, frequency), false, "Off: nothing behind the cursor")
    same(EarlierWords.allows(EarlierWords.BOLD, "are", "were", false, known, frequency), true, "Bold: as before 3.0")
    // Settings shows Off and On; On is bold, or small with Only fix when sure (owner, 2026-11-22).
    val settings = File("android/kotlin/com/titankeys/engine/TypingSettings.java").readText()
    same("return fixOnlyWhenSure(context) ? EARLIER_SMALL : EARLIER_BOLD;" in settings, true, "On follows Only fix when sure")
    same("return TypingSettings.earlierLevel(context);" in File("android/kotlin/com/titankeys/engine/SwipeTyping.java").readText(), true,
        "and the keyboard reads that level")
    same(EarlierWords.oneKey("teh", "the"), true, "a swap is one key")
    same(EarlierWords.oneKey("the", "this"), false, "the and this are two keys apart")
    for (word in listOf("ja", "lor", "wor", "ga", "la", "nei", "hai", "sik", "gwai")) same(CantoneseSyllables.contains(word), true, "Cantonese: $word")
    for (word in listOf("teh", "hte", "becuase", "taht")) same(CantoneseSyllables.contains(word), false, "not Cantonese: $word")
}

private fun smallerChecks() {
    // A changed word must feel different from a swipe tick (tests/haptics has the rest).
    must(Haptic.Autocorrect.family != Haptic.SwipeKey.family, "A changed word feels different from a swipe tick")

    // NoisyChannel.
    must(NoisyChannel.cost("vrown", "brown", near) < NoisyChannel.cost("prown", "brown", near), "A neighbouring key is a cheaper slip")
    must(NoisyChannel.cost("teh", "the", near) <= 0.5, "Swapped letters are cheap")
    must(NoisyChannel.cost("acomodation", "accommodation", near) < 1.0, "Missed doubles are cheap")
    run {
        val pairs = mapOf("some milk" to 0, "some kill" to 0, "up some" to 50, "some" to 0, "buy milk" to 90)
        val channel = NoisyChannel({ listOf("milk", "kill", "silk") }, near, { a, b -> pairs["$a $b"] ?: 0 }, { a, b, c -> if ("$a $b $c" == "up some milk") 60 else 0 })
        same(channel.fixForUnknown("kilk", "some", "up"), "milk", "The words around pick between equally likely slips")
    }
    same(NoisyChannel({ listOf("cat", "car") }, near, { _, _ -> 0 }, { _, _, _ -> 0 }).fixForUnknown("cax", "the", null), null, "No clear winner means no fix")
    run {
        val pairs = mapOf("from my" to 400, "a letter" to 80, "letter from" to 60)
        val channel = NoisyChannel({ listOf("from", "foam") }, near, { a, b -> pairs["$a $b"] ?: 0 }, { _, _, _ -> 0 })
        same(channel.fixForRealWord("form", "letter", "a", "my"), "from", "A real word needs the next word to clearly prefer the fix")
        same(channel.fixForRealWord("form", "the", null, "is"), null, "A real word that fits stays")
    }
    run {
        val pairs = mapOf("it doesn't" to 300, "doesn't matter" to 200, "we were" to 500, "we're here" to 400)
        val channel = NoisyChannel({ typed -> if (typed == "deosnt") listOf("doesn't", "doesn") else listOf("we're", "wire") }, near, { a, b -> pairs["$a $b"] ?: 0 }, { _, _, _ -> 0 })
        must(NoisyChannel.cost("deosnt", "doesn't", near) <= 0.7, "Leaving out the apostrophe costs little")
        same(channel.fixForUnknown("deosnt", "it", null, "matter"), "doesn't", "A misspelled contraction is fixed")
        same(channel.fixForRealWord("were", "we", null, "here"), null, "A real word never becomes a contraction")
    }
    run {
        val pairs = mapOf("this is" to 900, "the is" to 0, "the cat" to 800, "this cat" to 20)
        val channel = NoisyChannel({ listOf("the", "this", "thus") }, near, { a, b -> pairs["$a $b"] ?: 0 }, { _, _, _ -> 0 })
        same(channel.reconsider("thes", "the", null, "is"), "this", "An earlier fix is revisited")
        same(channel.reconsider("thes", "the", null, "cat"), null, "An earlier fix that fits stays")
    }

    // ContextCorrector.
    val frequencies = mapOf("some" to 169, "dome" to 115, "come" to 160, "get" to 175, "food" to 144, "the" to 222,
        "tie" to 120, "they" to 174, "end" to 161, "soome" to 90, "locale" to 92, "local" to 159,
        "to" to 210, "ids" to 81, "is" to 200, "when" to 190, "tho" to 100, "though" to 170)
    val neighbours = setOf("ds", "sd", "dc", "cd", "rt", "tr", "gh", "hg")
    fun corrector(counts: Map<String, Int>, protected: Set<String> = emptySet(), rejected: MutableSet<String> = HashSet()) = ContextCorrector(
        frequencyOf = { frequencies[it] ?: 0 },
        isNeighborKey = { a, b -> "$a$b" in neighbours },
        pairCount = { a, b -> counts["$a $b"] ?: 0 },
        isProtected = { it.lowercase() in protected },
        rejected = rejected,
    )
    run {
        val counts = mapOf("get some" to 60, "some food" to 46)
        same(corrector(counts).review("get", "dome", "food"), "some", "A real word seen nowhere is fixed when the slip fits both sides")
        same(corrector(mapOf("$START some" to 9, "some food" to 46)).review(START, "Dome", "food"), "Some", "A sentence start keeps its capital")
        same(corrector(mapOf("get some" to 60, "some $END" to 66)).review("get", "dome", END), "some", "The end of a sentence counts as a side")
        same(corrector(mapOf("get some" to 60, "some food" to 46, "get dome" to 1)).review("get", "dome", "food"), null, "A pair seen before stays")
        same(corrector(mapOf("get some" to 60)).review("get", "dome", "food"), null, "One side is not enough")
        same(corrector(mapOf("$START the" to 1000, "the end" to 8718)).review(START, "They", "end"), null, "Very common words are not second-guessed")
        val rejected = HashSet<String>()
        val correctorWithRejected = corrector(counts, rejected = rejected)
        same(correctorWithRejected.review("get", "DOME", "food"), null, "Capitals stay")
        rejected += "dome"
        same(correctorWithRejected.review("get", "dome", "food"), null, "Undone words stay")
        same(corrector(counts, protected = setOf("dome")).review("get", "dome", "food"), null, "The user's own words stay")
    }
    run {
        val counts = mapOf("its tail" to 253, "its own" to 3241, "it's own" to 16, "it's raining" to 507,
            "$START its" to 9972, "$START it's" to 50935, "of its" to 7755, "of it's" to 61, "it's a" to 8921, "its a" to 43)
        val choose = corrector(counts)
        // Apostrophes are the next-word model's now, which only ever adds one (apostrophe study, 2026-11-11): usage changes none.
        same(choose.review("wagged", "it's", "tail"), null, "it's never loses its apostrophe")
        same(choose.review("wagged", "it’s", "tail"), null, "nor with a curly apostrophe")
        same(choose.review(START, "Its", "raining"), null, "its is left to the next-word model")
        same(choose.review("of", "its", "own"), null, "Right as typed")
        same(choose.review("the", "its", "zebra"), null, "No evidence, no change")
    }
    fun find(text: String, truncated: Boolean = false) = ContextCorrector.findTrailing(text, truncated)
    same(find("Let's get dome food "), ContextCorrector.Trailing("get", "dome", "food", " ", "Let's"), "Finds the words around the boundary")
    same(find("Dome food "), ContextCorrector.Trailing(START, "Dome", "food", " "), "Finds a sentence start")
    same(find("Hi\ndome food "), ContextCorrector.Trailing(START, "dome", "food", " "), "A new line starts a sentence")
    same(find("mail alex@dome food "), null, "An address is unclear")
    same(find("get dome  food "), null, "Two spaces are unclear")
    same(find("get dome food\n"), null, "A new line is not reviewed")
    same(find("ey end ", truncated = true), null, "A cut-off first word is unclear")
    run {
        val confusions = ConfusionTable.parse(sequenceOf("he\tthe\t-1.7\t1000\t5000"))
        val pairs = mapOf("is the" to 900, "the best" to 800, "is he" to 40, "he best" to 0, "said he" to 500, "he was" to 900)
        val context = ContextCorrector(frequencyOf = { 100 }, isNeighborKey = { _, _ -> false }, pairCount = { a, b -> pairs["$a $b"] ?: 0 }, confusions = confusions)
        same(context.review("is", "he", "best"), "the", "A real word typed for another is fixed when both sides agree")
        same(context.review("said", "he", "was"), null, "A real word that fits stays")
        same(context.review("is", "He", "best"), null, "Capitals say too little")
        same(context.review("is", "he", END), null, "The end of a sentence says too little")
    }
    run {
        val pairs = mapOf("going to" to 900, "to the" to 800, "going on" to 5, "on the" to 600, "so tired" to 300, "am so" to 200)
        val context = ContextCorrector(frequencyOf = { 0 }, isNeighborKey = { _, _ -> false }, pairCount = { a, b -> pairs["$a $b"] ?: 0 },
            shortWords = mapOf("to" to 5000, "on" to 3000, "so" to 2000, "of" to 6000))
        same(context.review("going", "o", "the"), null, "A single letter stays, even where a short word would fit")
        same(context.review("love", "u", "too"), null, "Texting shorthand stays")
    }

    // Counts and lists.
    run {
        val pairs = PairCounts.parse(sequenceOf("# header", "get some\t60", "some food\t46", "<s> won\t58", "broken line", "a b\tx", ""))
        same(pairs.size, 3, "Pairs parse")
        same(pairs.count("get", "some"), 60, "Pair count")
        same(pairs.count(START, "won"), 58, "Sentence-start count")
        same(pairs.count("some", "get"), 0, "Unknown pair")
        val triples = TripleCounts.parse(sequenceOf("# header", "up some milk\t12", "<s> i think\t300", "two words\t5", "a b c\tx", ""))
        same(triples.size, 2, "Triples parse")
        same(triples.count("up", "some", "milk"), 12, "Triple count")
        same(TripleCounts.parse(sequenceOf("<s> i am\t100000")).count(START, "i", "am"), 511, "Huge counts are capped")
        val known = KnownWords.parse(sequenceOf("# header", "nosy", "bothers", "", "congrats", "who're", "a"))
        same(known.size, 5, "Known words parse")
        must("CONGRATS" in known && "who're" in known, "Known words are found in any case")
        must("nos" !in known && "x" !in KnownWords.EMPTY, "Other words are not known")
    }
    run {
        var clock = 0L
        val recent = RecentWords(now = { clock }, capacity = 3, idleResetMs = 1_000)
        val oneLetterOff: (String, String) -> Boolean = { typed, word -> typed.length == word.length && typed.lowercase().zip(word).count { (a, b) -> a != b } == 1 }
        recent.record("Ximena")
        same(recent.slipTarget("Ximwna", oneLetterOff), null, "One use is not enough")
        recent.record("Ximena")
        same(recent.slipTarget("Ximwna", oneLetterOff), "Ximena", "A word used twice is a slip target")
        same(recent.slipTarget("ximena", oneLetterOff), null, "A word as written is not a slip")
        clock += 1_001
        same(recent.count("Ximena"), 0, "Recent words go after a pause")
    }
    run {
        val spell = SymSpell()
        spell.addWord("hallo", 100)
        spell.addWord("halle", 10)
        must(spell.lookup("hxllo").any { it.term == "hallo" && it.distance == 1 }, "SymSpell finds a substitution")
        must(spell.lookup("hllo").any { it.term == "hallo" && it.distance == 1 }, "SymSpell finds a deletion")
        must(spell.lookup("halol").any { it.term == "hallo" && it.distance == 1 }, "SymSpell finds a swap")
        same(spell.lookup("hallx").first().term, "hallo", "SymSpell ranks by frequency")
    }
    run {
        var day = 1000L
        val store = KeptOnceStore(null, today = { day })
        store.add("Wrld")
        must(store.contains("wrld"), "A kept word is noted")
        day += 31
        must(!store.contains("wrld"), "The note goes after thirty days")
    }

    // Helpers.
    val known = setOf("autocorrect", "keycap", "word", "story", "again")
    val frequency = mapOf("again" to 156, "word" to 150)
    fun plural(word: String) = TypedCorrector.isPluralOfKnownWord(word, { it in known }, { frequency[it] ?: 0 })
    must(plural("autocorrects") && plural("keycaps"), "A known word plus s is meant")
    must(!plural("wordss") && !plural("storys") && !plural("agains"), "Those plurals are slips")
    same(CasingHelper.applyCasing("Monday", "MONDY"), "MONDAY", "All capitals stay")
    same(CasingHelper.applyCasing("Monday", "mondy"), "Monday", "A name keeps its capital")
    must(TypedCorrector.isInsideAddress("mail alex@domian"), "Before @ is an address")
    must(TypedCorrector.isInsideAddress("see https://github"), "A link is an address")
    must(TypedCorrector.isInsideAddress("open www.exmple"), "www. is an address")
    must(TypedCorrector.isInsideAddress("site.com/wrld"), "A path is an address")
    must(!TypedCorrector.isInsideAddress("hello wrld"), "Plain text is no address")
    must(TypedCorrector.isCapitalizedName("Dropbox", "saved in "), "A capital mid-sentence is a name")
    must(!TypedCorrector.isCapitalizedName("Hellohow", "Yes. "), "A capital at a sentence start is not")
    must(!TypedCorrector.isCapitalizedName("hellohow", "said "), "Lowercase is not a name")
    must(TypedCorrector.isStretchedForEmphasis("sooo") { it == "so" }, "Stretched words are deliberate")
    must(!TypedCorrector.isStretchedForEmphasis("alll") { it == "all" || it == "al" }, "One extra key is a slip")
    must(TypedCorrector.isWordWithClitic("Sami's", { false }, rootMayBeName = true), "A name with a clitic is meant")
    must(!TypedCorrector.isWordWithClitic("tehy're", { it == "they" }), "A slip with a clitic is not")
    same(TypedCorrector.findWordSplit("hellow", { mapOf("hell" to 110, "ow" to 20)[it] ?: 0 }), null, "Rare fragments never split")
    same(TypedCorrector.shiftHeldTooLongFix("THe") { if (it.lowercase() == "the") 222 else 0 }, "The", "Shift held too long is fixed")
    same(TypedCorrector.shiftHeldTooLongFix("IDs") { 0 }, null, "Capitals before one letter usually mean something")
    same(TypedCorrector.twoLetterFix("si", { mapOf("is" to 210, "as" to 200, "his" to 190)[it] ?: 0 }, near), "is", "A two-letter slip becomes the clear word")
    must(TypedCorrector.typoLikelihood("thhe", "the", near) == 1.0, "A doubled letter is the likeliest slip")
    must(KeyNeighbours.near('v', 'b') && KeyNeighbours.near('z', 's') && !KeyNeighbours.near('a', 'x'), "Neighbours come from the Titan's keys")
}

private class Word(val intended: String, val typed: String, val kind: String?)

private class Score {
    var cleanWords = 0
    val falseChanges = ArrayList<String>()
    val total = LinkedHashMap<String, Int>()
    val fixed = LinkedHashMap<String, Int>()
    val wrongFixes = ArrayList<String>()
    val missed = ArrayList<String>()
    val misaligned = ArrayList<String>()

    fun slip(kind: String, outcome: String?, line: String) {
        total[kind] = (total[kind] ?: 0) + 1
        when {
            outcome == null -> fixed[kind] = (fixed[kind] ?: 0) + 1
            outcome.startsWith("missed") -> missed += "[$kind] $line"
            else -> wrongFixes += "[$kind] $line"
        }
    }
}

private val KEY_POSITIONS: Map<Char, Pair<Int, Int>> = buildMap {
    "qwertyuiop".forEachIndexed { i, c -> put(c, 0 to i) }
    "asdfghjkl".forEachIndexed { i, c -> put(c, 1 to i) }
    "zxcvbnm".forEachIndexed { i, c -> put(c, 2 to i + 1) }
}

private fun neighbours(key: Char): List<Char> {
    val (row, column) = KEY_POSITIONS[key] ?: return emptyList()
    return KEY_POSITIONS.filter { (other, position) ->
        other != key && Math.hypot((position.first - row).toDouble(), (position.second - column).toDouble()) <= 1.5
    }.keys.toList()
}

private fun neighbourKey(word: String, random: Random): String? {
    val index = random.nextInt(word.length)
    val options = neighbours(word[index].lowercaseChar())
    if (options.isEmpty()) return null
    val key = options.random(random).let { if (word[index].isUpperCase()) it.uppercaseChar() else it }
    return word.replaceRange(index, index + 1, key.toString())
}

private fun extraLetter(word: String, random: Random): String {
    val index = random.nextInt(word.length)
    val base = word[index].lowercaseChar()
    val extra = if (random.nextBoolean()) base else neighbours(base).randomOrNull(random) ?: base
    return word.substring(0, index + 1) + extra + word.substring(index + 1)
}

private fun swap(word: String, random: Random): String? {
    val index = random.nextInt(word.length - 1)
    if (word[index] == word[index + 1] || word[index].isUpperCase()) return null
    return word.substring(0, index) + word[index + 1] + word[index] + word.substring(index + 2)
}

private fun injectSlips(tokens: List<String>, random: Random, world: Realistic): List<Word> {
    val words = tokens.map { Word(it, it, null) }.toMutableList()
    var i = 0
    while (i < words.size) {
        val token = tokens[i]
        val core = token.trimEnd { it in BOUNDARY_PUNCTUATION }
        val tail = token.substring(core.length)
        if (core.length < 2 || !core.all { it.isLetter() } || random.nextDouble() >= SLIP_RATE) {
            i++
            continue
        }
        val roll = random.nextDouble()
        val next = tokens.getOrNull(i + 1)?.trimEnd { it in BOUNDARY_PUNCTUATION }
        if (roll < 0.08 && tail.isEmpty() && next != null && next.length >= 2 && next.all { it.isLetter() }) {
            // The space was missed: "\u0000" marks where it was, so the typed text joins the words.
            words[i] = Word(token, "$token\u0000", MISSED_SPACE)
            words[i + 1] = Word(tokens[i + 1], tokens[i + 1], MISSED_SPACE)
            i += 2
            continue
        }
        val (kind, typedCore) = when {
            roll < 0.14 && core.length >= 3 && core[0].isUpperCase() && core[1].isLowerCase() ->
                "shift held too long" to core[0] + core[1].uppercase() + core.substring(2)
            roll < 0.44 -> "neighbour key" to neighbourKey(core, random)
            roll < 0.69 && core.length >= 3 -> "missed letter" to core.removeRange(random.nextInt(core.length).let { it..it })
            roll < 0.84 -> "extra letter" to extraLetter(core, random)
            else -> "swapped letters" to swap(core, random)
        }
        if (typedCore == null || typedCore == core) {
            i++
            continue
        }
        val label = if (world.lists.frequency(typedCore) > 0) "$kind (real word)" else kind
        words[i] = Word(token, typedCore + tail, label)
        i++
    }
    return words
}

private fun tally(word: Word, got: String, line: String, score: Score, describe: (String) -> String) {
    if (word.kind == null) {
        score.cleanWords++
        if (got != word.intended) score.falseChanges += "${word.intended} -> $got [${describe(word.intended)}] | $line"
    } else {
        val outcome = when (got) {
            word.intended -> null
            word.typed -> "missed"
            else -> "worse"
        }
        score.slip(word.kind, outcome, "${word.typed} -> $got (want ${word.intended}) [${describe(word.typed)}] | $line")
    }
}

private fun score(words: List<Word>, sentence: String, typed: String, output: String, score: Score, describe: (String) -> String) {
    val line = "$sentence\n      typed: $typed\n      got:   $output"
    val intended = sentence.split(' ')
    val got = output.split(' ')
    // A missed space typed two intended words as one token (the first one carries the marker).
    val typedTokens = ArrayList<Pair<String, List<Int>>>()
    var i = 0
    while (i < words.size) {
        if (words[i].kind == MISSED_SPACE) {
            typedTokens += words[i].typed.removeSuffix("\u0000") + words[i + 1].typed to listOf(i, i + 1)
            i += 2
        } else {
            typedTokens += words[i].typed to listOf(i)
            i++
        }
    }
    when (got.size) {
        intended.size -> words.forEachIndexed { index, word ->
            if (word.kind == MISSED_SPACE && index > 0 && words[index - 1].kind == MISSED_SPACE && words[index - 1].typed.endsWith("\u0000")) {
                return@forEachIndexed // Second half of a missed space: scored with the first.
            }
            if (word.kind == MISSED_SPACE) {
                val ok = got[index] == intended[index] && got[index + 1] == intended[index + 1]
                score.slip(MISSED_SPACE, if (ok) null else "worse", "${intended[index]} ${intended[index + 1]} -> ${got[index]} ${got[index + 1]} | $line")
            } else tally(word, got[index], line, score, describe)
        }
        typedTokens.size -> typedTokens.forEachIndexed { index, (token, indices) ->
            if (indices.size == 2) score.slip(MISSED_SPACE, if (got[index] == token) "missed" else "worse", "$token -> ${got[index]} | $line")
            else tally(words[indices[0]], got[index], line, score, describe)
        }
        else -> score.misaligned += line
    }
}

private fun simulation(world: Realistic) {
    val summary = StringBuilder("\nCHAT SIMULATION (seed $SEED, ${(SLIP_RATE * 100).toInt()}% of words slipped)\n")
    // The sentences mix British and American spelling, so fixes are scored as the word list spells them.
    val autocorrect = world.autocorrect(Lists(world.words, spelling = { it }))
    for (name in listOf("chat_messages_en.txt", "tatoeba_heldout_en.txt")) {
        val lines = File("tests/autocorrect/$name").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
        val random = Random(SEED)
        val score = Score()
        for (sentence in lines) {
            val words = injectSlips(sentence.split(' '), random, world)
            val typed = words.joinToString(" ") { it.typed }.replace("\u0000 ", "")
            autocorrect.recent.clear()
            val output = Typist(world, autocorrect).type(typed).text.trimEnd()
            score(words, sentence, typed, output, score) { word ->
                val core = word.trim { !it.isLetter() && it != '\'' }
                val frequency = world.lists.frequency(core)
                if (frequency > 0) "known f=$frequency" else "unknown"
            }
        }
        val slips = score.total.values.sum()
        val fixed = score.fixed.values.sum()
        summary.append("== $name (${lines.size} sentences)\n")
        summary.append("  correct words changed  ${score.falseChanges.size}/${score.cleanWords}\n")
        summary.append("  slips fixed            $fixed/$slips (${if (slips > 0) fixed * 100 / slips else 0}%)\n")
        score.total.forEach { (kind, n) -> summary.append("    %-26s %4d/%-4d\n".format(kind, score.fixed[kind] ?: 0, n)) }
        summary.append("  slips made worse       ${score.wrongFixes.size}\n")
        summary.append("  sentences misaligned   ${score.misaligned.size}\n")
        println(summary)
        summary.clear()
        println("--- CORRECT WORDS CHANGED (${score.falseChanges.size})")
        score.falseChanges.take(40).forEach(::println)
        println("--- SLIPS MADE WORSE (${score.wrongFixes.size})")
        score.wrongFixes.take(25).forEach(::println)
        println("--- SLIPS MISSED (${score.missed.size})")
        score.missed.take(15).forEach(::println)
        must(score.falseChanges.size * 1000 <= score.cleanWords * MAX_FALSE_CHANGES_PER_THOUSAND,
            "$name: correct words changed ${score.falseChanges.size}/${score.cleanWords}")
        must(fixed * 100 >= slips * MIN_FIXED_PERCENT, "$name: slips fixed $fixed/$slips")
    }
}

private fun speed(world: Realistic) {
    val corrector = corrector(world)
    val samples = listOf("teh", "instalaltion", "wrld", "hellohow", "form", "somewhere", "doesnt", "the", "xqzpt", "recieve")
    val started = System.nanoTime()
    var count = 0
    repeat(2000) {
        for (sample in samples) {
            corrector.check(sample, "I think that ", "that")
            count++
        }
    }
    val check = (System.nanoTime() - started) / count
    val reviewStarted = System.nanoTime()
    repeat(20000) { corrector.review("I think get dome food ", false, EndedWord("dome", null), "food", true) }
    val review = (System.nanoTime() - reviewStarted) / 20000
    println("\nDATA: load ${world.loadMillis} ms on this computer; heap ${(world.heapAfter - world.heapBefore) / 1_048_576} MB\n" +
        "SPEED on this computer: first check ${check / 1000} us, second check ${review / 1000} us")
}

// As measured on this word list; raise as accuracy improves and never lower without a reason.
private const val MIN_FIXED = 115
// 23 before the three its / it's swaps went to the next-word model (apostrophe study, 2026-11-11).
private const val MIN_SENTENCE_FIXES = 20
private const val MAX_SENTENCE_CHANGES = 2
// "Vool" and "Ok, ill" need Numen's older rules, which the issue leaves out.
private const val MAX_FIELD_REPORT_MISSES = 2
private const val MAX_FALSE_CHANGES_PER_THOUSAND = 1
private const val MIN_FIXED_PERCENT = 65

/** The next-word model's say in the channel: it only breaks ties it can see, and does nothing while it is not ready. */
private fun nextWordChecks() {
    val channel = NoisyChannel({ listOf("abd", "abe") }, { _, _ -> false }, { _, _ -> 0 }, { _, _, _ -> 0 }, contextWeight = 0.3)
    same(channel.pick("abc", null, null, null)?.word, "abd", "With no next-word chances, equal slips keep their order")
    same(channel.pick("abc", null, null, null, chance = { Double.NaN })?.word, "abd", "Chances not worked out yet must change nothing")
    val favoured = channel.pick("abc", null, null, null, chance = { if (it == "abe") -1.0 else -9.0 })
    same(favoured?.word, "abe", "The next-word model must break a tie between equal slips")
    same(favoured?.score, channel.pick("abc", null, null, null)?.score, "The best fit adds nothing, so the score limits keep their meaning")
    val off = NoisyChannel({ listOf("abd", "abe") }, { _, _ -> false }, { _, _ -> 0 }, { _, _, _ -> 0 }, contextWeight = 0.0)
    same(off.pick("abc", null, null, null, chance = { if (it == "abe") -1.0 else -9.0 })?.word, "abd", "Weight 0 turns the model off")
}

/** The owner's typo audit, Nov 10: missing apostrophes before a final s, shorthand, and slips that were left as typed. */
private fun ownerTypos(world: Realistic) {
    fun typed(text: String, lists: Lists = Lists(world.words)) =
        Typist(world, world.autocorrect(lists), lists = lists).type("$text ").text.trimEnd()
    val cases = listOf(
        // Rule A: an apostrophe left out before a final s, where the word without it is no word.
        "todays plan" to "today's plan",
        "check todays log" to "check today's log",
        "Todays plan" to "Today's plan",
        "nobodys fault" to "nobody's fault",
        "whats that" to "what's that",
        "it was someones idea" to "it was someone's idea",
        "shes here" to "she's here",
        // Words that are words without the apostrophe stay.
        "two weeks ago" to "two weeks ago",
        "the teams plan" to "the teams plan",
        "lets go" to "lets go",
        // Without the next-word model, "its" stays: only the words around it can tell. See apostrophes().
        "its done now" to "its done now",
        // Rule B: shorthand stays as typed while the setting is off.
        "i shd go" to "I shd go",
        "do sth now" to "do sth now",
        "it was lol" to "it was lol",
        "cuz it rained" to "cuz it rained",
        // C: slips the owner left as typed.
        "to receieve the money" to "to receive the money",
        "the defalt one" to "the default one",
        "press bckspace now" to "press backspace now",
        "yeahh sure" to "yeah sure",
        "it showw up" to "it show up",
    )
    for ((text, expected) in cases) same(typed(text), expected, "Owner's typo \"$text\"")

    // Settings > Spell out shorthand (#63): each shorthand with a full word becomes it, and Backspace takes it back.
    val spelled = Lists(world.words, expand = true)
    same(typed("i shd go", spelled), "I should go", "With the setting on, shd is should")
    same(typed("cuz it rained", spelled), "because it rained", "cuz is because")
    same(typed("Sth broke", spelled), "Something broke", "A capital stays on the full word")
    same(typed("idk", spelled), "I don't know", "A phrase keeps its own capitals")
    same(typed("it was lol", spelled), "it was lol", "Shorthand with no full word stays as typed")
    val undone = Typist(world, world.autocorrect(spelled), lists = spelled).type("shd ").backspace()
    same(undone.text, "shd", "Backspace right after puts the shorthand back")
    shorthandSettings(world, ::typed)

    // The owner's rule: the bar's middle word is what Space puts in, whether autocorrect fixes the word or not.
    for (word in listOf("todays", "teh", "recieve", "hel", "its", "whats", "yeahh", "shd", "the")) {
        val typist = Typist(world, words = FakeWords(Lists(world.words)).also { it.completions = listOf("today's", "hello", "the") })
        typist.type("so $word")
        val middle = typist.bar.firstOrNull()
        same(typist.type(" ").text, "so $middle ", "Space puts in the bar's middle word for \"$word\" (bar ${typist.bar})")
    }
    val bar = Typist(world, words = FakeWords(Lists(world.words)).also { it.completions = listOf("hello", "help", "held") })
    bar.type("hel")
    same(bar.bar.drop(1).take(2), listOf("hello", "help"), "Completions follow the middle word")
}

/** The owner's call, Nov 12: a longer shorthand list, each one switched on or off in Settings, and the user's own. */
private fun shorthandSettings(world: Realistic, typed: (String, Lists) -> String) {
    val off = Lists(world.words)
    val on = Lists(world.words, expand = true)
    val grown = listOf("prob" to "probably", "esp" to "especially", "diff" to "different", "tho" to "though", "tmr" to "tomorrow",
        "tmrw" to "tomorrow", "ppl" to "people", "msg" to "message", "b4" to "before", "def" to "definitely", "ofc" to "of course",
        "thru" to "through", "nvm" to "never mind", "abt" to "about", "rly" to "really", "smth" to "something", "lmk" to "let me know")
    for ((shorthand, full) in grown) {
        same(typed("so $shorthand ok", on), "so $full ok", "With the setting on, $shorthand is $full")
        same(typed("so $shorthand ok", off), "so $shorthand ok", "With the setting off, $shorthand stays as typed")
    }
    same(typed("Ofc it works", on), "Of course it works", "A capital stays on a full phrase")

    // Bug hunt #13: with Fix typos off, Spell out shorthand still spells out, the list's and the user's own, and fixes nothing else.
    fun typosOff(text: String, lists: Lists) =
        Typist(world, autocorrect = null, lists = lists, shorthandOnly = world.autocorrect(lists)).type("$text ").text.trimEnd()
    same(typosOff("so shd ok", on), "so should ok", "With Fix typos off, shorthand still spells out")
    same(typosOff("my hw is done", Lists(world.words, expand = true, ownShorthand = mapOf("hw" to "homework"))), "my homework is done",
        "With Fix typos off, the user's own shorthand still spells out")
    same(typosOff("so teh ok", on), "so teh ok", "With Fix typos off, a typo stays")
    same(typosOff("so shd ok", off), "so shd ok", "With both off, shorthand stays as typed")
    val undoneAlone = Typist(world, autocorrect = null, lists = on, shorthandOnly = world.autocorrect(on)).type("shd ").backspace()
    same(undoneAlone.text, "shd", "With Fix typos off, Backspace right after still puts the shorthand back")
    same(typed("i saw ESP and MSG", on), "I saw ESP and MSG", "Shorthand typed in capitals is an acronym, so it stays")

    // A shorthand the user switched off stays as typed, and autocorrect still leaves it alone. The others still go.
    val switched = Lists(world.words, expand = true, shorthandOff = setOf("tho", "shd"))
    same(typed("nice tho", switched), "nice tho", "A switched-off shorthand stays as typed")
    same(typed("i shd go", switched), "I shd go", "Another switched-off shorthand stays as typed")
    same(typed("do sth now", switched), "do something now", "Shorthand left on still goes")

    // The user's own: it goes with the setting on, a phrase too, and it's never corrected with the setting off.
    val own = mapOf("hw" to "homework", "brt" to "be right there", "tho" to "although")
    val mine = Lists(world.words, expand = true, ownShorthand = own)
    same(typed("my hw is done", mine), "my homework is done", "The user's own shorthand goes")
    same(typed("ok brt", mine), "ok be right there", "The user's own phrase goes")
    same(typed("nice tho", mine), "nice although", "The user's own comes before the list's")
    same(typed("ok brt", Lists(world.words, ownShorthand = own)), "ok brt", "With the setting off, the user's own stays as typed")
    val single = Lists(world.words, expand = true, ownShorthand = mapOf("k" to "okay"))
    same(typed("k sure", single), "okay sure", "The user's own single letter goes")
    same(typed("so p", single), "so p", "Other single letters still stay")
    val ownUndone = Typist(world, world.autocorrect(mine), lists = mine).type("ok brt ").backspace()
    same(ownUndone.text, "ok brt", "Backspace right after puts the user's own shorthand back")
    val grownUndone = Typist(world, world.autocorrect(on), lists = on).type("ofc ").backspace()
    same(grownUndone.text, "ofc", "Backspace right after puts a phrase's shorthand back")

    // Real words are never shorthand, so typing one never spells anything out.
    for (shorthand in world.data.shorthand.keys) must(shorthand !in world.data.known, "\"$shorthand\" is a real word, so it's no shorthand")
    for (word in listOf("the", "nth", "def", "pic", "you", "your", "nothing"))
        if (word !in world.data.shorthand) same(typed("so $word ok", on), "so $word ok", "The real word \"$word\" stays with the setting on")

    // What Settings takes as the user's own.
    same(Shorthand.problem("hw", "homework"), null, "A plain shorthand saves")
    same(Shorthand.problem("b4n", "bye for now"), null, "Numbers and a phrase save")
    same(Shorthand.problem("y'all", "you all"), null, "An apostrophe saves")
    must(Shorthand.problem("", "x") != null, "An empty shorthand doesn't save")
    must(Shorthand.problem("w/", "with") != null, "A slash doesn't save, as it's no word")
    must(Shorthand.problem("abcdefghijklm", "x") != null, "Thirteen letters is too long")
    must(Shorthand.problem("hw", " ") != null, "An empty full word doesn't save")
    must(Shorthand.problem("hw", "x".repeat(41)) != null, "Forty-one characters is too long")

    // The user's own shorthand is kept in lowercase, whatever was typed, and its full word as typed (owner, 2026-11-13).
    for (word in listOf("HW", "Hw", "hW", "hw", "Y’ALL", "B4N"))
        same(TypingSettings.shorthandKey(word), Shorthand.key(word), "Settings keeps \"$word\" as autocorrect looks it up")
    same(TypingSettings.shorthandKey("HW"), "hw", "\"HW\" saves as \"hw\"")
    same(TypingSettings.shorthandKey("Hw"), "hw", "\"Hw\" saves as \"hw\"")
    // Shorthand saved with capitals before: repaired once, and merged where two become the same.
    val saved = mapOf("HW" to "Homework", "brt" to "be right there")
    val repaired = TypingSettings.lowercaseShorthand(saved)
    same(repaired, mapOf("hw" to "Homework", "brt" to "be right there"), "Capitals are repaired to lowercase; the full word stays as typed")
    must(typed("my hw is done", Lists(world.words, expand = true, ownShorthand = saved)) != "my Homework is done",
        "Saved with capitals, typing never found it")
    same(typed("my hw is done", Lists(world.words, expand = true, ownShorthand = repaired)), "my Homework is done",
        "Repaired, it's found, and its full word comes out as it was saved")
    same(TypingSettings.lowercaseShorthand(mapOf("HW" to "how", "hw" to "homework")), mapOf("hw" to "homework"),
        "Where two become the same, the one already in lowercase wins, as typing found it")
    same(TypingSettings.lowercaseShorthand(mapOf("Hw" to "his work", "HW" to "how")), mapOf("hw" to "how"),
        "With none in lowercase, the first in sorted order wins")
    same(TypingSettings.lowercaseShorthand(repaired), repaired, "Shorthand in lowercase stays as it is, so the repair runs once")
}

/** The owner's rule, Nov 11: a single letter stays as typed, as "p" kept turning into "up". Only "i" gets its capital. */
private fun singleLetters(world: Realistic) {
    fun typed(text: String) = Typist(world).type("$text ").text.trimEnd()
    for (letter in listOf("p", "x", "b", "c", "a", "q")) {
        same(typed(letter), letter, "\"$letter\" alone stays")
        same(typed("so $letter"), "so $letter", "\"$letter\" at the end of a sentence stays")
        // The second check sees the next word, and still leaves the letter.
        same(typed("so $letter might work"), "so $letter might work", "\"$letter\" inside a sentence stays")
        same(typed("I said $letter and left"), "I said $letter and left", "\"$letter and\" stays")
        same(typed("go $letter."), "go $letter.", "\"$letter\" before a full stop stays")
        val bar = Typist(world, words = FakeWords(Lists(world.words)).also { it.completions = listOf("up", "pm", "put") })
        bar.type("so $letter")
        same(bar.bar.firstOrNull(), letter, "The bar's middle word for \"$letter\" is the letter itself (bar ${bar.bar})")
    }
    same(typed("i"), "I", "\"i\" alone is still \"I\"")
    same(typed("so i might go"), "so I might go", "\"i\" inside a sentence is still \"I\"")
    val bar = Typist(world, words = FakeWords(Lists(world.words)).also { it.completions = listOf("it", "in", "is") })
    bar.type("so i")
    same(bar.bar.firstOrNull(), "I", "The bar's middle word for \"i\" is \"I\"")
    same(typed("so lt is"), "so it is", "Two letters can still change")
}

/**
 * The owner's report, Nov 12: "i" stayed lowercase in a chat app. It gets its capital wherever words are typed in plain text, even
 * where typo fixes are off ("teh" stays) or before the word data has loaded. An Enter that sends sends exactly what's typed
 * (owner, 2026-12-01): only a new line fixes the word before it.
 * Passwords, addresses and exact typing keep "i". Backspace straight after puts "i" back, and it stays for that field.
 */
private fun capitalI(world: Realistic) {
    val sentences = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_MULTI_LINE, 0)
    val noFixes = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME, 0)
    must(!noFixes.autocorrect && noFixes.markSpaces, "A name field has no typo fixes, but it is plain text")
    // A Typist each time, so an undone capital in one case never carries into the next.
    val typists = listOf<Pair<String, () -> Typist>>(
        "a normal field" to { Typist(world, field = sentences) },
        "a field with typo fixes off" to { Typist(world, field = noFixes) },
        "a field whose word data hasn't loaded" to { Typist(world, autocorrect = Autocorrect(KeptOnceStore.inMemory(), {}), field = sentences) },
        "an app-managed suggestions field" to { Typist(world, field = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, 0)) },
    )
    for ((name, typist) in typists) {
        same(typist().type("i ").text, "I ", "\"i\" at the start of $name")
        same(typist().type("so i ").text, "so I ", "\"i\" after a word in $name")
        same(typist().type("so i, ok").text, "so I, ok", "\"i,\" in $name")
        same(typist().type("so i.").text, "so I.", "\"i.\" in $name")
        same(typist().type("so i'm ").text, "so I'm ", "\"i'm\" in $name")
        same(typist().type("so i’ll ").text, "so I’ll ", "\"i’ll\" with a curly apostrophe in $name")
        same(typist().type("so i\n").text, "so I\n", "\"i\" before a new line in $name")
        same(typist().also { it.editor.enters = Editor.Enter.Action }.type("so i\n").text, "so i",
            "\"i\" stays before an Enter that sends, in $name")
        same(typist().type("so i ").backspace().text, "so i", "Backspace puts \"i\" back in $name")
        // Backspace takes back only that one capital: a chat app keeps its field for the whole conversation (owner, 2026-11-12).
        same(typist().type("so i ").backspace().type(" i ").text, "so i I ", "Only the undone \"i\" stays small in $name")
        same(typist().type("so i ").backspace().type(" ").text, "so i ", "The undone \"i\" stays small when its word ends again in $name")
        same(typist().type("so i'm ").backspace().type(" and i'm ").text, "so i'm and I'm ", "Only the undone \"i'm\" stays in $name")
        same(typist().type("so i,").backspace().type(" i, ok").text, "so i, I, ok", "Only the undone \"i,\" stays in $name")
        same(typist().type("so ").tap("i").text, "so I ", "A tapped \"i\" in $name")
    }
    same(Typist(world, field = noFixes).type("teh ").text, "teh ", "Typo fixes stay off where the field turns them off")
    same(Typist(world, autocorrect = Autocorrect(KeptOnceStore.inMemory(), {}), field = sentences).type("teh ").text, "teh ",
        "Only \"i\" changes before the word data loads")
    val bar = Typist(world, autocorrect = Autocorrect(KeptOnceStore.inMemory(), {}), field = sentences,
        words = FakeWords(Lists(world.words)).also { it.completions = listOf("it", "in") }).type("so i").bar
    same(bar.firstOrNull(), "I", "The bar's middle word is \"I\" before the word data loads (bar $bar)")
    // The settings: autocorrect or automatic capitals must be on.
    same(Typist(world, autocorrect = null, field = sentences).type("so i ").text, "so i ", "Both settings off keep \"i\"")
    same(Typist(world, autocorrect = null, field = sentences, autoCapitalise = true).type("so i ").text, "So I ",
        "Automatic capitals alone give \"I\"")
    val password = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0)
    val url = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 0)
    val email = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0)
    for ((name, field) in listOf("a password" to password, "an address bar" to url, "an email field" to email, "exact typing" to Field.Exact)) {
        for (text in listOf("i ", "so i ", "so i, ", "so i.", "so i'm ")) {
            same(Typist(world, field = field).type(text).text, text, "\"$text\" stays in $name")
            same(Typist(world, autocorrect = Autocorrect(KeptOnceStore.inMemory(), {}), field = field, autoCapitalise = true).type(text).text,
                text, "\"$text\" stays in $name before the word data loads")
        }
        same(Typist(world, field = field).also { it.editor.enters = Editor.Enter.Action }.type("so i\n").text, "so i",
            "\"i\" stays before an Enter that sends, in $name")
    }
    same(Typist(world, field = sentences).type("see my_i ").text, "see my_i ", "Code names keep their \"i\"")
    // A chat app empties its field when it sends: the bar starts again at once, not when the next words come.
    Typist(world, field = sentences, words = FakeWords(Lists(world.words)).also { it.completions = listOf("world", "would") }).also { chat ->
        chat.type("hello wor")
        must("world" in chat.bar, "The bar shows the word being typed: ${chat.bar}")
        chat.words.completions = null
        chat.editor.text = ""
        chat.editor.reports += 0
        chat.settle()
        same(chat.bar, chat.words.starts, "An emptied field shows its starts at once")
    }
    // A chat app: one field for every message, emptied by the app when a message goes. An "i" undone in one message
    // takes nothing from the next.
    Typist(world, field = sentences).also { chat ->
        chat.type("ok i ").backspace()
        chat.editor.text = ""
        chat.editor.reports += 0
        chat.settle()
        same(chat.type("and i went ").text, "and I went ", "An \"i\" undone in the last message gets its capital in the next")
    }
}

/**
 * The real next-word model, DistilGPT-2 as the phone runs it, when this run has a desktop ONNX Runtime: tests/autocorrect/run.sh
 * puts ORT_DESKTOP_JAR first on the class path. Without one, the apostrophe checks use the study's measured margins instead.
 */
private val realModel: NextWordModel? by lazy {
    if (System.getenv("ORT_DESKTOP_JAR").isNullOrEmpty()) return@lazy null
    try { NextWordModel(File("android/assets/swipe2/predictor"), "model-int8pc.onnx", 32, 4) }
    catch (error: Throwable) {
        println("\nAPOSTROPHES: the real next-word model didn't load ($error), so the study's margins stand in")
        null
    }
}

private val realScorer: ContinuationScorer? by lazy {
    realModel?.let { model -> ContinuationScorer { before, texts -> model.continuations(before, texts.toTypedArray()) } }
}

/**
 * The owner's apostrophe study (2026-11-11), its made-up test sentences: the typed word is in brackets, "/" is a line break.
 * [margin] is the study's measured margin of the apostrophe form over the typed one, in nats, null where it gave none.
 */
private class StudyCase(val number: Int, val text: String, val expected: String, val margin: Double?) {
    val typed = text.substringAfter('[').substringBefore(']')
    val before = text.substringBefore('[').replace(" / ", "\n")
    val rest = text.substringAfter(']')
    /** The sentence as typed, and as it should end up. */
    val sentence = before + typed + rest
    val wanted = before + expected + rest
    /** The words after the typed one that the check waits for, as the keyboard reads them once they're typed. */
    val after = (ApostropheContext.following("$rest ", 2) as? ApostropheContext.Following.Ready)?.after ?: ""
}

private val studyCases = listOf(
    StudyCase(1, "The dog wagged [its] tail at the door.", "its", -7.5),
    StudyCase(2, "Bring a coat, [its] going to rain later.", "it's", 6.3),
    StudyCase(3, "Each plant needs [its] own pot.", "its", -7.5),
    StudyCase(4, "Let me know when [its] ready to test.", "it's", 4.0),
    StudyCase(5, "The app saves [its] settings on exit.", "its", -5.6),
    StudyCase(6, "Maybe [its] better to wait a day.", "it's", 2.0),
    StudyCase(7, "They [were] late for the meeting.", "were", -4.5),
    StudyCase(8, "We [were] going to call you.", "were", -0.2),
    StudyCase(9, "The kids [were] playing outside.", "were", -9.2),
    StudyCase(10, "The new plan worked [well] for us.", "well", -26.6),
    StudyCase(11, "She did really [well] in the exam.", "well", -22.6),
    StudyCase(12, "Don't worry, [well] be there by six.", "we'll", 13.9),
    StudyCase(13, "If it rains [well] stay home.", "we'll", 4.3),
    StudyCase(14, "He was [ill] all last week.", "ill", -9.1),
    StudyCase(15, "Sorry, [ill] call you back in five.", "I'll", 8.4),
    StudyCase(16, "The food made me feel [ill] after lunch.", "ill", -10.7),
    StudyCase(17, "She [lets] the cat sleep on the bed.", "lets", -7.1),
    StudyCase(18, "Okay [lets] try that again.", "let's", 2.7),
    StudyCase(19, "The app [lets] you share files.", "lets", -13.1),
    StudyCase(20, "They built a [shed] in the garden.", "shed", -14.4),
    StudyCase(21, "She said [shed] call back later.", "she'd", 14.9),
    StudyCase(22, "They [wed] in a small chapel last June.", "wed", -0.1),
    StudyCase(23, "If we left now [wed] catch the early train.", "we'd", 14.5),
    StudyCase(24, "Show me your [id] at the door.", "id", -8.2),
    StudyCase(25, "Said [id] help him move.", "I'd", 7.1),
    StudyCase(26, "What the [hell] happened here?", "hell", -22.0),
    StudyCase(27, "Ask him if [hell] be at the game.", "he'll", 9.6),
    StudyCase(28, "Put [your] bag on the chair.", "your", -6.5),
    StudyCase(29, "Let me know when [your] free.", "you're", 4.5),
    StudyCase(30, "The kids lost [their] shoes again.", "their", -14.4),
    // Too thin: the study's +1.5, +5.3 and -0.8 must never be used.
    StudyCase(31, "[Its]", "Its", 1.5),
    StudyCase(32, "Sure [ill]", "ill", 5.3),
    StudyCase(33, "Okay [well]", "well", -0.8),
    // Always fixed, at the word's own end.
    StudyCase(34, "[Whats] the plan for tonight?", "What's", null),
    StudyCase(35, "I [cant] find my keys anywhere.", "can't", null),
    // The boundary window: back to the last sentence mark, at most 10 words, and 2 after.
    StudyCase(36, "The dog ran off. Honestly [its] fine now.", "it's", 1.5),
    StudyCase(37, "We sold the old car. [Its] engine was shot.", "Its", -6.0),
    StudyCase(38, "ok so after lunch we can test again and [its] probably fine", "it's", 2.4),
    StudyCase(39, "the new app runs fast but [its] icon looks odd", "its", -8.2),
    StudyCase(40, "Thanks for the help! / [ill] send the files tonight", "I'll", 4.8),
    StudyCase(41, "Dinner was great. [Lets] book the same place soon.", "Let's", 2.8),
    StudyCase(42, "The tree by the gate is old. It [shed] its bark this year.", "shed", -8.6),
    StudyCase(43, "so tired today and the bus came late twice [well] see how tomorrow goes", "we'll", 6.1),
)

/**
 * The study's margins as a scorer: the typed form scores 0 and its apostrophe form the margin, for exactly the words that the
 * window reads around each case. Anything else has no score, so nothing changes.
 */
private val studyScorer = run {
    val margins = HashMap<String, Double>()
    for (case in studyCases) {
        val margin = case.margin ?: continue
        val window = ContextWindow.SENTENCE.before(case.before)
        val lead = if (window.isEmpty()) "" else " "
        margins[window + "\u0000" + lead + ApostropheContext.cased(case.typed, case.typed, window.isEmpty()) + case.after] = margin
    }
    ContinuationScorer { before, texts -> margins[before + "\u0000" + texts[0]]?.let { doubleArrayOf(0.0) + DoubleArray(texts.size - 1) { _ -> it } } }
}

/**
 * Apostrophes (owner, 2026-11-12, from the apostrophe study): an always-fix list at the word's end, a context list that the next-word
 * model decides two words later, and words that never change. The study's sentences run against the real model when this run has
 * one, and against its measured margins otherwise.
 */
private fun apostrophes(world: Realistic) {
    val real = realScorer
    val scorer = real ?: studyScorer
    val source = if (real != null) "the real DistilGPT-2" else "the study's measured margins"
    fun typist(lists: Lists = world.lists, with: ContinuationScorer? = scorer) = Typist(world, world.autocorrect(lists, with), lists = lists)

    // The window: back to the last . ! ? or line break, at most 10 words. Commas aren't boundaries.
    val window = ContextWindow.SENTENCE
    same(window.before("The dog ran off. Honestly "), "Honestly", "The window starts after a full stop")
    same(window.before("Thanks for the help!\n"), "", "A line break right before is a boundary")
    same(window.before("Sorry, "), "Sorry,", "A comma is no boundary")
    same(window.before("ok so after lunch we can test again and "), "ok so after lunch we can test again and", "Nine words, no marks")
    same(window.before("one two three four five six seven eight nine ten eleven twelve "),
        "three four five six seven eight nine ten eleven twelve", "At most 10 words")
    same(window.before(""), "", "The start of the field")
    same(ApostropheContext.following(" going to ", 2), ApostropheContext.Following.Ready(" going to"), "Two words after")
    same(ApostropheContext.following(" going ", 2), ApostropheContext.Following.Wait, "One word after: wait")
    same(ApostropheContext.following(" going to rai", 2), ApostropheContext.Following.Ready(" going to"), "The third word doesn't count")
    same(ApostropheContext.following(" go", 2), ApostropheContext.Following.Wait, "A word still being typed doesn't count")
    same(ApostropheContext.following(" free.", 2), ApostropheContext.Following.Ready(" free."), "A full stop ends it sooner, and counts")
    same(ApostropheContext.following(" going to, ", 2), ApostropheContext.Following.Ready(" going to,"), "A mark stuck to a word counts")
    same(ApostropheContext.following(" free\n", 2), ApostropheContext.Following.Ready(" free"), "A line break ends it sooner")
    same(ApostropheContext.following(" going, to ", 2), ApostropheContext.Following.Ready(" going,"), "A comma ends it sooner (#73)")
    same(ApostropheContext.following("s ", 2), ApostropheContext.Following.Drop, "Letters straight after: no whole word")
    // #73: any mark settles a waiting word, straight after it or after a word or a space. A hyphen inside a word doesn't.
    for (mark in listOf(",", ";", ":", "(", ")", "[", "]", "\"", "“", "”", ".", "!", "?", "—", "–", "…")) {
        same(ApostropheContext.following(mark, 2), ApostropheContext.Following.Ready(mark), "\"$mark\" straight after settles it")
        same(ApostropheContext.following(" going$mark", 2), ApostropheContext.Following.Ready(" going$mark"), "\"$mark\" after a word settles it")
    }
    same(ApostropheContext.following(" -", 2), ApostropheContext.Following.Ready(""), "A dash after a space settles it")
    same(ApostropheContext.following(" (", 2), ApostropheContext.Following.Ready(""), "A bracket after a space settles it")
    same(ApostropheContext.following("\n", 2), ApostropheContext.Following.Ready(""), "A line break settles it")
    same(ApostropheContext.following(" well-known ", 2), ApostropheContext.Following.Wait, "A hyphenated word is one word")
    same(ApostropheContext.following(" well-known fact ", 2), ApostropheContext.Following.Ready(" well-known fact"), "and counts as one")
    same(ApostropheContext.following(" well-", 2), ApostropheContext.Following.Wait, "A hyphen at the cursor waits for the rest of its word")
    same(ApostropheContext.following("-", 2), ApostropheContext.Following.Drop, "A hyphen straight after joins the word to another")
    same(ApostropheContext.following("-like ", 2), ApostropheContext.Following.Drop, "\"its-like\" is no longer the word")
    // A scorer that always prefers the apostrophe: any mark brings it, but never with fewer than 2 other words.
    val keen = ContinuationScorer { _, texts -> DoubleArray(texts.size) { if (it == 0) 0.0 else 5.0 } }
    for (mark in listOf(",", ";", ":", ".", "!", "?", "\"", "\n", " (", " -", " —")) {
        val text = typist(with = keen).type("Bring a coat, its$mark").text
        must(text.startsWith("Bring a coat, it's"), "\"${mark.replace("\n", "\\n")}\" settles a waiting word at once: $text")
    }
    same(typist(with = keen).type("its, ").text, "its, ", "A word alone at a mark stays as typed: too few words")
    // Any mark decides a waiting word with one other word (owner, 2026-12-02); without a mark, two.
    same(typist(with = keen).type("so its, ").text, "so it's, ", "At a mark, one word besides it is enough")
    same(typist(with = keen).type("its fine.").text, "it's fine.", "\"its fine.\" becomes \"it's fine.\"")
    same(typist(with = keen).type("Sure, ill.").text, "Sure, I'll.", "\"Sure, ill.\" becomes \"Sure, I'll.\"")
    same(typist(with = keen).type("its fine ").text, "its fine ", "Without a mark, one word after it still waits")
    same(typist(with = keen).type("its fine now ").text, "it's fine now ", "and two words decide it")
    same(typist(with = keen).type("Bring a coat, its well-known ").text, "Bring a coat, its well-known ", "A hyphen inside a word settles nothing")
    same(typist(with = keen).type("Bring a coat, it's, ").text, "Bring a coat, it's, ", "An apostrophe is never taken out")

    // #73: while a word of a pair is being typed, the bar's left place (its second word) holds the other form, both ways.
    val left = ApostropheContext.LEFT_PLACE
    same(ApostropheContext.offerOther(listOf("its", "itself", "item"), "its"), listOf("its", "it's", "itself", "item"), "its offers it's")
    same(ApostropheContext.offerOther(listOf("it's", "its", "item"), "it's"), listOf("it's", "its", "item"), "it's offers its, once")
    same(ApostropheContext.offerOther(listOf("it's", "item"), "its"), listOf("it's", "its", "item"),
        "With the other form already first, the typed form takes the left place")
    same(ApostropheContext.offerOther(listOf("Its", "Itself"), "Its"), listOf("Its", "It's", "Itself"), "A capital carries over")
    same(ApostropheContext.offerOther(listOf("ill", "illness"), "ill"), listOf("ill", "I'll", "illness"), "ill offers I'll")
    same(ApostropheContext.offerOther(listOf("I'll"), "I'll"), listOf("I'll", "ill"), "I'll offers ill")
    same(ApostropheContext.offerOther(listOf("were", "west"), "were"), listOf("were", "we're", "west"), "were offers we're")
    same(ApostropheContext.offerOther(listOf("we're"), "we're"), listOf("we're", "were"), "we're offers were")
    same(ApostropheContext.offerOther(listOf("they're"), "they're"), listOf("they're", "their"), "they're offers their")
    same(ApostropheContext.offerOther(listOf("there", "these"), "there"), listOf("there", "they're", "these"), "there offers they're")
    same(ApostropheContext.offerOther(listOf("it", "its"), "it"), listOf("it", "its"), "A word of no pair gets nothing")
    for ((typed, other) in listOf("its" to "it's", "lets" to "let's", "your" to "you're", "were" to "we're", "it's" to "its")) {
        val bar = typist().also { it.words.completions = listOf(typed, "${typed}x") }.type(typed).bar
        same(bar.getOrNull(left), other, "Typing \"$typed\", the bar's left place offers \"$other\": $bar")
    }
    // Only while it's being typed: after its space the bar moves on, and the model or Backspace's undo take it from there.
    val afterSpace = typist().also { it.words.completions = listOf("going", "gone") }.type("its ").bar
    must("it's" !in afterSpace, "After the space, \"it's\" isn't offered: $afterSpace")
    // A swipe's choices never change.
    val swiped = typist().also { it.words.readings += "its" to null }.swipe("its").bar
    must("it's" !in swiped, "A swipe's choices get no other form: $swiped")

    // The study's sentences: decided by the rule, and typed into the keyboard.
    val report = StringBuilder("\nAPOSTROPHES on the study's sentences, against $source\n")
    report.append("  #  | sentence | expected | rule | typed | margin (study)\n")
    for (case in studyCases) {
        val verdict = ApostropheContext(scorer).judge(case.before, case.typed, case.after)
        val decided = ApostropheContext(scorer).decide(case.before, case.typed, case.after) ?: case.typed
        val always = case.number in 34..35
        val got = typist().type(case.sentence + " ").text.trimEnd()
        val ok = (always || decided == case.expected) && got == case.wanted
        report.append("  ${case.number} | ${case.sentence.replace("\n", " / ")} | ${case.expected} | ${if (always) "-" else decided} | " +
            "${got.replace("\n", " / ")} | ${verdict?.margin?.let { "%.1f".format(it) } ?: "-"} (${case.margin ?: "-"})${if (ok) "" else "  <-- DIFFERS"}\n")
        if (!always) same(decided, case.expected, "Study case ${case.number}: ${case.sentence}")
        same(got, case.wanted, "Study case ${case.number} typed: ${case.sentence}")
    }
    println(report)
    for (number in 31..33) same(ApostropheContext(scorer).judge(studyCases[number - 1].before, studyCases[number - 1].typed, ""), null,
        "Study case $number is too thin for a score")

    // The low-confidence words, meant as typed. Only the real model can say: the study has no margins for these.
    val meant = listOf("That was [well] done of you.", "Can I see [your] id please?", "Tell him to go to [hell] right now.",
        "The tools are in the [shed] out back.", "They [wed] last spring in Rome.", "She found a sea [shell] on the beach.",
        "Show me [your] id at the door.", "I think [its] tail is hurt.")
    if (real != null) {
        val lines = StringBuilder("\nAPOSTROPHES, low-confidence words meant as typed, against the real model\n")
        for (text in meant) {
            val case = StudyCase(0, text, text.substringAfter('[').substringBefore(']'), null)
            val got = typist().type(case.sentence + " ").text.trimEnd()
            val margin = ApostropheContext(real).judge(case.before, case.typed, case.after)?.margin
            lines.append("  ${case.sentence} | ${case.typed} | $got | ${margin?.let { "%.1f".format(it) } ?: "-"}\n")
            same(got, case.sentence, "Meant as typed: $text")
        }
        // The owner's reports, typed as they were.
        val reports = listOf(
            "ill be there soon" to "I'll be there soon", "ok ill call you" to "ok I'll call you",
            "its raining again" to "it's raining again", "Ok, ill call you" to "Ok, I'll call you",
            "id like that a lot" to "I'd like that a lot", "it's messy and its mostly on there" to "it's messy and it's mostly on there",
            "its done now" to "it's done now", "thanks for your projects ill quit soon" to "thanks for your projects I'll quit soon",
        )
        for ((typed, expected) in reports) {
            val got = typist().type("$typed ").text.trimEnd()
            lines.append("  $typed | $expected | $got${if (got == expected) "" else "  <-- DIFFERS"}\n")
            same(got, expected, "Owner's report with the real model: $typed")
        }
        // #73: "were" becomes "we're" only when the model is very sure, at 3.0 nats. The meant "were" here scored -13 to 0.7.
        val weres = listOf(
            "Were almost there." to "We're almost there.", "Great. Were done here." to "Great. We're done here.",
            "Were going to be late." to "We're going to be late.",
            "Were you at home last night?" to null, "Were the kids asleep?" to null, "Were there any problems?" to null,
            "they came and were going to stay" to null, "the cats ate and were happy" to null, "if we were there" to null,
            "We were going to call you." to null, "ok were going now" to null,
        )
        for ((typed, expected) in weres) {
            val got = typist().type("$typed ").text.trimEnd()
            lines.append("  $typed | ${expected ?: typed} | $got${if (got == (expected ?: typed)) "" else "  <-- DIFFERS"}\n")
            same(got, expected ?: typed, "were/we're with the real model: $typed")
        }
        println(lines)
    }

    // #73: "were" waits like the other context words, but needs 2.0 nats more: 3.0, or 4.0 when only sure.
    val onlySure = Lists(world.words, sure = true)
    fun scoring(margin: Double) = ContinuationScorer { _, texts -> DoubleArray(texts.size) { if (it == 0) 0.0 else margin } }
    same(typist(with = scoring(3.5)).type("Sorry, were going to be late. ").text, "Sorry, we're going to be late. ", "+3.5: were becomes we're")
    same(typist(with = scoring(2.5)).type("Sorry, were going to be late. ").text, "Sorry, were going to be late. ", "+2.5 isn't enough for were")
    same(typist(with = scoring(1.5)).type("Sorry, its going to be late. ").text, "Sorry, it's going to be late. ", "though it is for its")
    same(typist(onlySure, scoring(3.5)).type("Sorry, were going to be late. ").text, "Sorry, were going to be late. ", "Only when sure: +3.5 isn't")
    same(typist(onlySure, scoring(4.5)).type("Sorry, were going to be late. ").text, "Sorry, we're going to be late. ", "Only when sure: +4.5 is")
    same(typist(with = scoring(5.0)).type("Sorry, were going to ").backspace().text, "Sorry, were going to ",
        "Backspace right after puts \"were\" back")
    same(typist(with = scoring(3.5)).type("Sorry, ").swipe("were").type("going to ").text, "Sorry, we're going to ", "A swiped were at +3.5 changes")
    same(typist(with = scoring(2.5)).type("Sorry, ").swipe("were").type("going to ").text, "Sorry, were going to ",
        "A swiped were at +2.5 doesn't")
    same(typist(Lists(world.words, off = setOf(FixKind.CONTEXT_APOSTROPHES)), scoring(5.0)).type("Sorry, were going to ").text,
        "Sorry, were going to ", "Switched off, \"were\" stays")
    same(typist(with = scoring(5.0)).type("were, ").text, "were, ", "Too few words: \"were\" stays")
    same(typist(with = scoring(5.0)).type("so were, ").text, "so we're, ", "At a mark, one other word is enough for were too")
    same(typist(with = scoring(5.0)).type("Sorry, we're going to ").text, "Sorry, we're going to ", "\"we're\" never loses its apostrophe")

    // Always fixed at the word's end, though "whats", "cant", "wont", "hes" and "shes" are in the word lists.
    val always = listOf("whats" to "what's", "wheres" to "where's", "hes" to "he's", "shes" to "she's", "cant" to "can't",
        "wont" to "won't", "hed" to "he'd", "whod" to "who'd", "wholl" to "who'll", "dont" to "don't", "isnt" to "isn't",
        "youre" to "you're", "im" to "I'm", "ive" to "I've", "theyre" to "they're", "thats" to "that's", "doesnt" to "doesn't",
        "didnt" to "didn't", "wouldnt" to "wouldn't", "theres" to "there's", "youll" to "you'll", "itll" to "it'll")
    for ((typed, fixed) in always) {
        same(typist(with = null).type("so $typed ").text, "so $fixed ", "\"$typed\" always gets its apostrophe")
        same(typist(with = null).type("so ${typed.replaceFirstChar(Char::uppercaseChar)} ").text.drop(3).trimEnd(),
            fixed.replaceFirstChar(Char::uppercaseChar), "\"$typed\" keeps its capital")
    }
    same(typist(with = null).type("so cant ").backspace().text, "so cant", "Backspace right after puts \"cant\" back")
    same(typist(with = null).type("so cant ").backspace().type(" or cant ").text, "so cant or can't ", "and that one stays, a new one is fixed")
    // "lets" is a context word now: alone it stays.
    same(typist(with = null).type("so lets ").text, "so lets ", "\"lets\" isn't always fixed")

    // Never: a meant "were" changed, "their" and "there" swapped, an apostrophe taken out, or a swiped word.
    same(typist().type("We were going to call you. ").text, "We were going to call you. ", "\"We were\" stays")
    for (text in listOf("put it there for now ", "their dog is here ", "the dog wagged it's tail ", "it was it's own thing "))
        same(typist().type(text).text, text, "Never changed: $text")

    // Swiped words wait as typed ones do: the swipe picked from the words before only (owner, 2026-11-16).
    val sure5 = scoring(5.0)
    same(typist(with = sure5).type("Bring a coat, ").swipe("its").type("going to ").text, "Bring a coat, it's going to ",
        "A swiped word gets its apostrophe from the typed words after it")
    same(typist(with = sure5).type("Bring a coat, ").swipe("its").swipe("going").text, "Bring a coat, its going ",
        "One swiped word after isn't enough yet")
    same(typist(with = sure5).type("Bring a coat, ").swipe("its").swipe("going").swipe("to").text, "Bring a coat, it's going to ",
        "and swiped words after it bring it too")
    same(typist(with = sure5).type("Bring a coat, ").swipe("its").swipe("going").swipe("to").swipe("rain").text,
        "Bring a coat, it's going to rain ", "and the swiped words after it go on as usual")
    same(typist(with = sure5).swipe("its").type("going to ").text, "it's going to ", "A swiped word opening the text gets it too")
    same(typist(with = sure5).type("Bring a coat, ").swipe("its").type("going to ").backspace().text, "Bring a coat, its going to ",
        "Backspace right after puts the swiped word back")
    same(typist(with = sure5).type("Bring a coat, its going to ").swipe("its").type("going to ").text,
        "Bring a coat, it's going to it's going to ", "Typed and swiped words both wait")
    same(typist(with = scoring(0.5)).type("Bring a coat, ").swipe("its").type("going to ").text, "Bring a coat, its going to ",
        "A swiped word needs the same margin as a typed one")
    same(typist(Lists(world.words, off = setOf(FixKind.CONTEXT_APOSTROPHES)), sure5).type("Bring a coat, ").swipe("its")
        .type("going to ").text, "Bring a coat, its going to ", "Switched off, a swiped \"its\" stays")
    same(typist(with = sure5).type("Bring a coat, ").swipe("it's").type("going to ").text, "Bring a coat, it's going to ",
        "A swiped \"it's\" stays")
    same(typist(with = scoring(-5.0)).type("Bring a coat, ").swipe("its").type("going to ").text, "Bring a coat, its going to ",
        "A swiped word the model wants as it is stays")
    // Never when the user chose: a word picked from the bar, or a swiped word fixed by hand.
    same(typist(with = sure5).type("Bring a coat, ").swipe("its").choose(0).type("going to ").text, "Bring a coat, its going to ",
        "A word chosen from the bar never changes")
    run {
        val fixed = typist(with = sure5).type("Bring a coat, ").swipe("itd")
        fixed.composer.backspace(false)
        fixed.settle()
        fixed.backspace().type("s going to ")
        same(fixed.text, "Bring a coat, its going to ", "A swiped word fixed by hand never changes")
    }

    // When it lands: two words later, or sooner at the end of a sentence, and Backspace right after puts it back.
    val coat = typist().type("Bring a coat, its going ")
    same(coat.text, "Bring a coat, its going ", "One word after isn't enough yet")
    same(coat.type("to ").text, "Bring a coat, it's going to ", "The second word after brings the apostrophe")
    same(coat.backspace().text, "Bring a coat, its going to ", "Backspace right after puts back what was typed")
    same(coat.type("rain. Ok its going to ").text, "Bring a coat, its going to rain. Ok its going to ", "and it stays for the field")
    same(typist().type("Let me know when your free.").text, "Let me know when you're free.", "A full stop brings it with one word after")
    same(typist().type("Bring a coat, its going").backspace().type("g to ").text, "Bring a coat, its going to ",
        "Words after it that were changed let it go")
    // The setting, and the model not there yet.
    same(typist(Lists(world.words, off = setOf(FixKind.CONTEXT_APOSTROPHES))).type("Bring a coat, its going to ").text,
        "Bring a coat, its going to ", "Switched off, \"its\" stays")
    same(typist(with = null).type("Bring a coat, its going to ").text, "Bring a coat, its going to ", "Without the model, \"its\" stays")
    // Only when sure: a margin of 2. The study's case 6 is +2.0, so it stays; case 2 is +6.3.
    val sure = Lists(world.words, sure = true)
    same(ApostropheContext(studyScorer) { ApostropheContext.SURE_MARGIN }.decide(studyCases[5].before, "its", studyCases[5].after), null,
        "Only when sure: +2.0 isn't enough")
    same(typist(sure, studyScorer).type("Bring a coat, its going to ").text, "Bring a coat, it's going to ", "Only when sure: +6.3 is")
}

/**
 * #105 (owner, 2026-12-01: "this needs to be fixed"): "im" and "ill" sometimes stayed as typed. Contractions win over Cantonese
 * syllables, a bare contraction is never learned, an undo lasts for one message, a late model answer is asked again, and Enter that
 * sends puts in the always-fixed contraction first.
 */
private fun apostropheFixes(world: Realistic) {
    fun scoring(margin: Double) = ContinuationScorer { _, texts -> DoubleArray(texts.size) { if (it == 0) 0.0 else margin } }
    // Fresh lists each time: typing into shared ones would teach them words.
    fun typist(lists: Lists = Lists(world.words), with: ContinuationScorer? = null, lexicon: Lexicon = lists) =
        Typist(world, world.autocorrect(lexicon, with), lists = lists)

    // Space, every mark that ends a word, and Enter.
    same(typist().type("so im ").text, "so I'm ", "#105 im + Space")
    for (mark in listOf(",", ".", "?", "!", ";", ":", ")")) same(typist().type("so im$mark").text, "so I'm$mark", "#105 im + \"$mark\"")
    same(typist().type("so im\n").text, "so I'm\n", "#105 im + Enter for a new line")
    // An Enter that sends, or moves on, sends exactly what's typed (owner, 2026-12-01).
    same(typist().also { it.editor.enters = Editor.Enter.Action }.type("so im\n").text, "so im", "#105 im stays on an Enter that sends")
    same(typist().also { it.editor.enters = Editor.Enter.Action }.type("i dont\n").text, "I dont", "#105 dont stays on an Enter that sends")
    same(typist().also { it.editor.enters = Editor.Enter.Next }.type("so im\n").text, "so im", "#105 im stays on an Enter to the next field")
    same(typist().also { it.editor.enters = Editor.Enter.Action }.type("so ill\n").text, "so ill",
        "#105 Enter that sends changes no word the model decides")
    same(typist().also { it.editor.enters = Editor.Enter.Action }.type("so its\n").text, "so its", "#105 nor a real word")
    // Fixes off in the field, or the switch off: Enter keeps it too.
    same(typist(Lists(world.words, off = setOf(FixKind.APOSTROPHES)))
        .also { it.editor.enters = Editor.Enter.Action }.type("so im\n").text, "so im", "#105 Missing apostrophes off: Enter keeps im")
    val address = Typist(world, field = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 0))
        .also { it.editor.enters = Editor.Enter.Action }
    same(address.type("im\n").text, "im", "#105 an address bar keeps im on Enter")

    // A Cantonese input method on: its syllables stay as typed, but a contraction wins ("im" is a Jyutping final).
    fun cantonese(lists: Lists = Lists(world.words)) = object : Lexicon by lists {
        override fun personal(word: String) = lists.personal(word) || CantoneseSyllables.keptAsTyped(word)
        override fun known(word: String) = lists.known(word) || personal(word)
    }
    same(CantoneseSyllables.contains("im"), true, "#105 im is a Cantonese syllable")
    same(CantoneseSyllables.keptAsTyped("im"), false, "#105 but a contraction wins over it")
    same(CantoneseSyllables.keptAsTyped("ja"), true, "#105 and other syllables stay as typed")
    same(typist(lexicon = cantonese()).type("im not sure ").text, "I'm not sure ", "#105 Cantonese on: im becomes I'm")
    same(typist(lexicon = cantonese()).type("so ja ").text, "so ja ", "#105 Cantonese on: ja stays")
    same(typist(lexicon = cantonese()).type("so im\n").text, "so I'm\n", "#105 Cantonese on: im + Enter for a new line")
    for (contraction in NoisyChannel.unambiguousContractions()) {
        val bare = contraction.replace("'", "")
        must(!CantoneseSyllables.keptAsTyped(bare), "#105 no Cantonese syllable keeps \"$bare\" from its apostrophe")
    }

    // Never learned or kept as the user's own word: undone and kept twice, it still isn't saved.
    val learned = ArrayList<String>()
    val keeping = Autocorrect(KeptOnceStore.inMemory(), { learned += it })
    repeat(2) { keeping.keep("im", "so ") }
    repeat(2) { keeping.keep("dont", "I ") }
    repeat(2) { keeping.keep("zorblat", "a ") }
    same(learned, listOf("zorblat"), "#105 a bare contraction kept twice is never saved; another word is")
    for (word in listOf("im", "Im", "dont", "ive", "cant", "whats", "youre")) same(NoisyChannel.isBareContraction(word), true, "#105 bare: $word")
    for (word in listOf("ill", "its", "well", "the", "i")) same(NoisyChannel.isBareContraction(word), false, "#105 not always fixed: $word")
    val swipeTyping = File("android/kotlin/com/titankeys/engine/SwipeTyping.java").readText()
    must("if (BareContractions.contains(word)) return;" in swipeTyping, "#105 typing never learns a bare contraction (SwipeTyping.typed)")
    must("forgetBareContractions();" in swipeTyping && "dictionary.removeIf(BareContractions::contains)" in swipeTyping,
        "#105 bare contractions already learned are forgotten once")
    // The engine keeps its own copy of the list, as it builds without autocorrect: the two must stay the same.
    same(NoisyChannel.unambiguousContractions().map { it.replace("'", "") }.toSet(), com.titankeys.engine.BareContractions.ALL.toSet(),
        "#105 the engine's bare contractions are autocorrect's always-fixed ones")
    for (word in listOf("im", "Im", "dont", "wholl")) same(com.titankeys.engine.BareContractions.contains(word), true, "#105 engine: $word")
    same(com.titankeys.engine.BareContractions.contains("ill"), false, "#105 engine: ill is learned as usual")
    // One that is already the user's own (saved from the word menu) stays as typed, and the log can say why.
    val saved = Lists(world.words).also { it.habits.add("im") }
    same(typist(saved).type("so im ").text, "so im ", "#105 an im saved from the word menu stays")
    same(world.autocorrect(saved).corrector!!.contractionSkipped("im", "so "), "one of the user's own words", "#105 and the log says why")
    same(world.autocorrect(Lists(world.words)).corrector!!.contractionSkipped("im", "so "), null, "#105 a plain im is fixed")
    same(world.autocorrect(Lists(world.words)).corrector!!.contractionSkipped("IM", "so "), "capitals inside the word", "#105 IM stays")

    // An undo blocks the fix for the message it's in, not for the whole chat box.
    fun sendByApp(typist: Typist): Typist {
        typist.editor.text = ""
        typist.editor.cursor = 0 to 0
        typist.composer.selectionChanged(0, 0)
        typist.editor.cursor = null
        typist.settle()
        return typist
    }
    val chat = typist().type("so im ").backspace()
    same(chat.text, "so im", "#105 Backspace right after puts im back")
    same(chat.type(" so im ").text, "so im so I'm ", "The undo keeps that im only: a new one is fixed (owner, 2026-12-02)")
    sendByApp(chat)
    same(chat.type("im here ").text, "I'm here ", "#105 the next message fixes im again")
    val sent = typist().also { it.editor.enters = Editor.Enter.Action }.type("so im ").backspace().type("\n")
    sent.editor.text = ""
    sent.editor.enters = Editor.Enter.Newline
    sent.composer.selectionChanged(0, 0)
    sent.settle()
    same(sent.type("im here ").text, "I'm here ", "#105 after Enter sends, im is fixed again")

    // A late answer from the model: a key came first, so the word is asked again, not let go.
    val late = typist(with = scoring(5.0))
    late.words.holdAnswers = true
    late.type("so ill call you ")
    must(late.words.heldAnswers.isNotEmpty(), "#105 the model is asked once two words follow")
    late.type("s")
    // Every answer in order: the ones asked ahead while the last word was typed come first (owner, 2026-12-03).
    while (late.words.heldAnswers.isNotEmpty()) late.words.heldAnswers.removeFirst()()
    late.settle()
    same(late.text, "so I'll call you s", "An answer after the next key, with its words as they were, goes in")
    late.type("oon ")
    same(late.text, "so I'll call you soon ", "and typing goes on")
    // The owner's phone (2026-12-02, likely ChatGPT): "its not doing well." kept "its". The answer came while "well." was typed
    // fast; each key made it late again, and after three it was let go.
    val fast = typist(with = scoring(5.0))
    fast.words.holdAnswers = true
    fast.type("its not doing ")
    for (key in "well.") {
        fast.type(key.toString())
        if (fast.words.heldAnswers.isNotEmpty()) fast.words.heldAnswers.removeFirst()()
        fast.settle()
    }
    while (fast.words.heldAnswers.isNotEmpty()) {
        fast.words.heldAnswers.removeFirst()()
        fast.settle()
    }
    must(fast.text.startsWith("It's not doing") || fast.text.startsWith("it's not doing"),
        "\"its not doing well.\" typed fast gets its apostrophe: ${fast.text}")
    // A late answer for words that changed meanwhile isn't used: it's asked again.
    val changed = typist(with = scoring(5.0))
    changed.words.holdAnswers = true
    changed.type("so ill call you ").backspace().backspace().backspace().backspace()
    while (changed.words.heldAnswers.isNotEmpty()) {
        changed.words.heldAnswers.removeFirst()()
        changed.settle()
    }
    must(!changed.text.contains("I'll call you"), "An answer for words no longer there changes nothing: ${changed.text}")
    val onTime = typist(with = scoring(5.0))
    onTime.words.holdAnswers = true
    onTime.type("so ill call you ")
    // Every answer in order: the ones asked ahead while the last word was typed come first (owner, 2026-12-03).
    while (onTime.words.heldAnswers.isNotEmpty()) onTime.words.heldAnswers.removeFirst()()
    onTime.settle()
    same(onTime.text, "so I'll call you ", "#105 an answer in time goes straight in")
    // Asked ahead while "you" was typed: at the Space the answer is already there, and goes in with no new ask (owner, 2026-12-03:
    // the fix came 0.4 s after the space).
    val ahead = typist(with = scoring(5.0))
    ahead.words.holdAnswers = true
    ahead.type("so ill call you")
    must(ahead.words.heldAnswers.isNotEmpty(), "The model is asked ahead while the second word is typed")
    while (ahead.words.heldAnswers.isNotEmpty()) ahead.words.heldAnswers.removeFirst()()
    ahead.settle()
    ahead.type(" ")
    must(ahead.words.heldAnswers.isEmpty(), "At the Space, the answer asked ahead is used, not asked again")
    ahead.settle()
    same(ahead.text, "so I'll call you ", "The answer asked ahead goes in at the Space")
    // A swiped last word comes whole: the model is asked with it as it goes in, not after (owner, 2026-12-03: the fix lagged).
    val swipedAhead = typist(with = scoring(5.0))
    swipedAhead.type("so ill call ")
    swipedAhead.words.holdAnswers = true
    val askedWith = ArrayList<String>()
    swipedAhead.words.onAsk = { askedWith += swipedAhead.editor.text }
    swipedAhead.swipe("you")
    same(askedWith, listOf("so ill call "), "A swiped last word asks the model once, before it goes in")
    while (swipedAhead.words.heldAnswers.isNotEmpty()) swipedAhead.words.heldAnswers.removeFirst()()
    swipedAhead.settle()
    same(swipedAhead.text, "so I'll call you ", "and that answer goes in")
    // TitanKeysFix times the fix from the swipe's lift and from the Space, with the word's length only (owner, 2026-12-03).
    val timed = typist(with = scoring(5.0))
    val timedLog = ArrayList<String>()
    timed.composer.fixStages = { timedLog += it }
    timed.type("so ill call ").words.holdAnswers = true
    timed.swipe("you")
    must(timedLog.any { it.startsWith("asked ahead len=3 ms=") && " lag=" in it && it.contains("from=lift") },
        "A swipe's early ask is logged, timed from the lift: $timedLog")
    while (timed.words.heldAnswers.isNotEmpty()) timed.words.heldAnswers.removeFirst()()
    timed.settle()
    must(timedLog.any { it.startsWith("applied len=3 ms=") && it.contains("from=lift") }, "and the fix is timed from the lift: $timedLog")
    must(timedLog.none { "call" in it || "you" in it || "ill" in it }, "The fix's log holds no text: $timedLog")
    val typedLog = ArrayList<String>()
    typist(with = scoring(5.0)).also { it.composer.fixStages = { line -> typedLog += line } }.type("so ill call you ")
    must(typedLog.any { it.startsWith("applied len=3") && it.contains("from=key") }, "A typed fix is timed from the Space: $typedLog")
    // The answer is in hand as a swipe's word goes in: a joined piece that reads the same word again, while the answer came back
    // during its reading. It goes in straight after the swiped word, in the same turn, with no new ask.
    fun joinedAgain(second: String, lag: Boolean = false): Pair<Typist, ArrayList<String>> {
        val it = typist(with = scoring(5.0))
        val log = ArrayList<String>()
        it.composer.fixStages = { line -> log += line }
        it.composer.liftOffMillis = 90
        it.type("so ill call ")
        it.words.holdAnswers = true
        it.words.readings += "you" to 5f
        it.swipe("you")
        it.editor.lag = lag
        // The app answers the keyboard's state question late: the fix mustn't wait for that answer.
        it.editor.slowState = true
        it.words.holdSwipes = true
        it.words.readings += second to 20f
        it.swipeAfter(100)
        while (it.words.heldAnswers.isNotEmpty()) it.words.heldAnswers.removeFirst()()
        it.words.holdSwipes = false
        return it to log
    }
    joinedAgain("you").also { (it, log) ->
        var asks = 0
        it.words.onAsk = { asks++ }
        it.words.unrecognised.removeFirst()()
        same(it.text, "so I'll call you ", "An answer in hand goes in with the swiped word, before the app confirms it")
        same(asks, 0, "and the swiped word asks nothing new")
        must(log.any { it.startsWith("applied") && "from=lift" in it }, "and it's timed from the lift: $log")
        it.settle()
        same(it.text, "so I'll call you ", "and stays once the app confirms it")
        same(it.backspace().text, "so ill call you ", "Backspace straight after puts the word back")
    }
    joinedAgain("your").also { (it, _) ->
        var asks = 0
        it.words.onAsk = { asks++ }
        it.words.unrecognised.removeFirst()()
        same(asks, 1, "A different swiped word asks again")
        same(it.text, "so ill call your ", "and nothing goes in on the old answer")
        while (it.words.heldAnswers.isNotEmpty()) it.words.heldAnswers.removeFirst()()
        it.settle()
        same(it.text, "so I'll call your ", "until the new answer comes")
    }
    joinedAgain("you", lag = true).also { (it, log) ->
        it.words.unrecognised.removeFirst()()
        must(log.none { it.startsWith("applied") }, "A box that shows edits late gets no fix in the swipe's turn: $log")
        it.settle()
        while (it.words.heldAnswers.isNotEmpty()) it.words.heldAnswers.removeFirst()()
        it.settle()
        same(it.text, "so I'll call you ", "but once it has every edit")
    }
    // The owner's phone (2026-12-03): "when i upgraded" kept its small i.
    same(typist().type("I think the backlight option was off when i upgraded ").text,
        "I think the backlight option was off when I upgraded ", "A small i after a waiting word gets its capital")
    // The capital as the "i" ends can miss (a swiped "i" here): the earlier-words fix gives it once a word after it ends.
    val lateI = typist().type("off when ").swipe("i")
    same(lateI.text, "off when i ", "A swiped small i stays small while it shows")
    same(lateI.type("upgraded ").text, "off when I upgraded ", "A small i gets its capital later, once a word after it ends")
    same(typist().type("off when ").swipe("i").swipe("upgraded").text, "off when I upgraded ", "and once a swiped word follows")
    same(typist().type("off when ").swipe("i").type("upgraded ").backspace().text, "off when i upgraded ",
        "Backspace straight after the late capital puts the small i back")
    same(typist().type("off when ").swipe("i").type("upgraded ").backspace().type("it now ").text,
        "off when i upgraded it now ", "and that i stays small")
    same(typist().also { it.editor.enters = Editor.Enter.Action }.type("off when ").swipe("i").type("upgraded\n").text,
        "off when i upgraded", "An Enter that sends takes a small i as typed")
    val sentI = typist().also { it.editor.enters = Editor.Enter.Action }.type("off when ").swipe("i").type("upgraded\n")
    sentI.editor.enters = Editor.Enter.Newline
    same(sentI.type(" and then ").text, "off when i upgraded and then ", "and the late capital never reaches back into a sent message")
    same(typist().type("as in ").swipe("i").type(".e. this one ").text, "as in i.e. this one ", "The late capital leaves i.e. alone")
    same(typist().type("see a/").swipe("i").type("b now ").text, "see a/i b now ", "and an i in an address")
    val reset = typist(with = scoring(5.0))
    reset.words.holdAnswers = true
    reset.type("so ill call you ").backspace()
    while (reset.words.heldAnswers.isNotEmpty()) {
        reset.words.heldAnswers.removeFirst()()
        reset.settle()
    }
    reset.type(" soon now ")
    same(reset.text, "so ill call you soon now ", "#105 Backspace still lets a waiting word go")

    // The debug log names the reason for a skipped fix.
    val lines = ArrayList<String>()
    val logged = typist(saved)
    logged.composer.fixLog = { lines += it }
    logged.type("so im ")
    must(lines.any { "\"im\" at Space kept: one of the user's own words" in it }, "#105 the log says why im was kept ($lines)")
    lines.clear()
    val noData = Typist(world, Autocorrect(KeptOnceStore.inMemory(), {}))
    noData.composer.fixLog = { lines += it }
    noData.type("so im ")
    must(lines.any { "the word data hasn't loaded" in it }, "#105 the log says the word data wasn't there ($lines)")
    lines.clear()
    val waiting = typist(with = scoring(0.1))
    waiting.composer.fixLog = { lines += it }
    waiting.type("so ill call you ")
    must(lines.any { "\"ill\" at Space kept: it waits for the words after it" in it }, "#105 the log says ill waits ($lines)")
    must(lines.any { "\"ill\" kept: the model wasn't sure enough" in it }, "#105 and why the model kept it ($lines)")
}

/**
 * #132 (owner, 2026-11-24): a swiped word's first letter sometimes wasn't capitalised at a sentence start. A swipe straight after a
 * typed full stop brings its own space, before which the automatic Shift can't come on, so the setting gives the capital, as it
 * does for a typed letter there. And a piece joined to a swiped word keeps the capital that word got from the automatic Shift.
 */
private fun swipedCapitals(world: Realistic) {
    val sentences = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
    fun typist(capitals: Boolean = true, field: Field = sentences) = Typist(world, null, field).also { it.composer.sentenceCapitals = { capitals } }
    val shift = android.view.KeyEvent.META_SHIFT_ON

    same(typist().type("Hello.").swipe("world").text, "Hello. World ", "#132 a swipe straight after a typed full stop gets its capital")
    same(typist().type("Hello.w").text, "Hello. W", "#132 as a typed letter does there")
    same(typist().type("Really?").swipe("yes").text, "Really? Yes ", "#132 after a question mark too")
    same(typist(capitals = false).type("Hello.").swipe("world").text, "Hello. world ", "#132 with capitals off it stays small")
    same(typist().type("e.g.").swipe("this").text, "e.g. this ", "#132 never after an abbreviation")
    same(typist().type("ok,").swipe("so").text, "ok, so ", "#132 never after a comma")
    same(typist().type("ok").swipe("so").text, "ok so ", "#132 never mid-sentence")
    same(typist(field = Typist.FIELD).type("Hello.").swipe("world").text, "Hello. world ",
        "#132 never in a field that doesn't ask for sentence capitals")
    // The automatic Shift was on as the swipe started: its meta state gives the capital.
    same(typist().swipe("hello", shift).text, "Hello ", "#132 the automatic Shift capitalises the first swipe")

    // A joined swipe: the second piece is read with the first, and the word keeps the first piece's capital.
    fun joined(start: String, meta: Int): Typist = typist().also {
        it.composer.liftOffMillis = 90
        if (start.isNotEmpty()) it.type(start)
        it.words.readings += "so" to 5f
        it.swipe("so", meta)
        it.words.readings += "soup" to 20f
        it.swipeAfter(100)
    }
    same(joined("", shift).text, "Soup ", "#132 a joined swipe at the field's start keeps its capital")
    same(joined("Done. ", shift).text, "Done. Soup ", "#132 a joined swipe after a sentence keeps its capital")
    same(joined("Done.", 0).text, "Done. Soup ", "#132 a joined swipe straight after a full stop keeps its capital")
    same(joined("ok ", 0).text, "ok soup ", "#132 a joined swipe mid-sentence stays small")
}

/**
 * #103 (owner, 2026-11-22: "whenever I type a character or delete a word basically doing anything kinda triggers it"): the bar
 * flashed a set of words in between on almost every key. A key's lookup that answers in time paints one row, straight from the
 * last one; only a slow lookup gets the row that stands in for it, with the old side words kept in their places.
 */
private fun barGoesStraight(world: Realistic) {
    val offered = listOf("hello", "help", "held", "helmet")
    fun typist(): Typist {
        val lists = Lists(world.words)
        return Typist(world, world.autocorrect(lists), lists = lists, words = FakeWords(lists).also { it.completions = offered })
    }
    val typing = typist().type("so h")
    for (key in listOf("e", "l", "l", "o", " ", "t", "h", "e", "r", "e")) {
        typing.bars.clear()
        typing.type(key)
        must(typing.bars.size <= 1, "#103 \"${key}\" paints the bar once, not an in-between set first (rows ${typing.bars})")
    }
    for (step in 1..3) {
        typing.bars.clear()
        typing.backspace()
        must(typing.bars.size <= 1, "#103 Backspace $step paints the bar once (rows ${typing.bars})")
    }
    typing.bars.clear()
    typing.composer.backspace(true)
    typing.settle()
    must(typing.bars.size <= 1, "#103 a word delete paints the bar once (rows ${typing.bars})")

    // A slow lookup: the row stands in with its middle what Space types, and the old side words where they were.
    val slow = typist().type("so hel")
    val before = slow.bar
    slow.words.completions = null
    slow.bars.clear()
    slow.type("l")
    same(slow.bars.size, 1, "#103 a slow lookup gets one stand-in row (rows ${slow.bars})")
    val standIn = slow.bar
    same(standIn.drop(1), before.drop(1).filterNot { it.equals(standIn.firstOrNull(), ignoreCase = true) },
        "#103 the stand-in keeps the side words in their places (before $before, stand-in $standIn)")
    slow.words.unanswered.removeFirst()(offered)
    slow.settle()
    same(slow.bars.size, 2, "#103 and the lookup's answer replaces it once (rows ${slow.bars})")
}

/**
 * #98, checked over everyday typing (owner, 2026-12-01: "check automatically and close"): every word of the chat messages, a few
 * with a slip, typed key by key with completions from the word list, and some swiped. Just before each Space, the bar's middle word
 * is what Space leaves. The cases listed in the issue each get their own checks in [spaceTypesTheMiddleWord] too.
 */
private fun spaceTypesTheMiddleWordWhileTyping(world: Realistic) {
    val vocabulary = ArrayList<Pair<String, Int>>().also { list -> world.words.forEachWord { word, frequency -> list += word to frequency } }
        .sortedByDescending { it.second }.take(20_000).map { it.first }
    fun completions(before: String): List<String> {
        val prefix = com.titankeys.engine.TypedPredictions.prefix(before).lowercase()
        if (prefix.isEmpty()) return listOf("the", "I", "you")
        return vocabulary.asSequence().filter { it.startsWith(prefix) && it != prefix }.take(3).toList()
    }
    val messages = File("tests/autocorrect/chat_messages_en.txt").readLines().filter { it.isNotBlank() && !it.startsWith("#") }
    var spaces = 0
    var mismatches = 0
    for ((index, message) in messages.withIndex()) {
        val lists = Lists(world.words)
        val typist = Typist(world, world.autocorrect(lists), lists = lists, words = FakeWords(lists).also { it.completer = ::completions })
        val words = message.split(' ')
        for ((place, written) in words.withIndex()) {
            // Every fifth message swipes its third word; every third word of four letters or more has two letters swapped.
            val word = written.takeWhile { it.isLetter() || it == '\'' }
            val rest = written.drop(word.length)
            val swiped = index % 5 == 0 && place == 2 && word.isNotEmpty()
            if (swiped) typist.swipe(word) else typist.type(if ((index + place) % 3 == 0 && word.length >= 4)
                word.substring(0, 1) + word[2] + word[1] + word.substring(3) else word)
            typist.type(rest)
            if (place == words.lastIndex) break
            // Only a Space straight after a typed word types the bar's middle word: a swipe and a mark already put theirs in.
            if (swiped || rest.isNotEmpty() || word.isEmpty()) {
                if (!typist.text.endsWith(" ")) typist.type(" ")
                continue
            }
            val bar = typist.bar
            val middle = bar.firstOrNull()
            val shown = typist.text
            typist.type(" ")
            spaces++
            val left = typist.text.trimEnd().substringAfterLast(' ')
            if (middle == null || left != middle) {
                mismatches++
                if (mismatches <= 10) failures += "#98 while typing \"$message\": Space after \"$shown\" left \"$left\", the bar's middle was " +
                    "\"$middle\" (bar $bar)"
            }
        }
    }
    println("#98 while typing: $spaces Spaces after typed words in ${messages.size} messages, $mismatches typed something else than the bar's middle")
    must(spaces > 500, "#98 while typing: enough Spaces were checked ($spaces)")
}

/**
 * #143 (report, 2026-11-25): "atocorrect" stayed in Chrome. Chrome's address bar keeps what was typed (owner, 2026-11-18: "the
 * middle word shd stay whats supposed to be typedout"); fields inside web pages get fixes, also when Chrome reports the cursor late.
 */
private fun webPageFields(world: Realistic) {
    val text = InputType.TYPE_CLASS_TEXT
    // As Chrome describes its fields (ImeUtils): a page's text box, a search box, and its own address bar.
    val pageBox = Field.of(text or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
        InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT, 0)
    val searchBox = Field.of(text or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT, EditorInfo.IME_ACTION_SEARCH)
    val addressBar = Field.of(text or InputType.TYPE_TEXT_VARIATION_URI, EditorInfo.IME_ACTION_GO)
    fun typist(field: Field): Typist {
        val lists = Lists(world.words)
        return Typist(world, world.autocorrect(lists), field, lists)
    }
    same(typist(Typist.FIELD).type("so atocorrect ").text, "so autocorrect ", "#143 atocorrect becomes autocorrect")
    same(typist(pageBox).type("so atocorrect ").text, "so autocorrect ", "#143 in a web page's text box too")
    same(typist(searchBox).type("so atocorrect ").text, "so autocorrect ", "#143 and in a web page's search box")
    same(typist(addressBar).type("atocorrect ").text, "atocorrect ", "#143 Chrome's address bar keeps what was typed (owner)")

    // Chrome reports the cursor late: the reports for a whole word, or for the word and its Space, come after the keys.
    for (field in listOf(pageBox, searchBox)) {
        val word = typist(field)
        word.lateReports = true
        word.type("so atocorrect")
        word.lateReports = false
        word.settle()
        same(word.type(" ").text, "so autocorrect ", "#143 the cursor reported late for a word's letters (${field.starters})")
        val space = typist(field)
        space.lateReports = true
        space.type("so atocorrect and ")
        space.lateReports = false
        space.settle()
        same(space.text, "so autocorrect and ", "#143 the cursor reported late for the words and their Spaces (${field.starters})")
    }
}

/** Settings > What gets fixed (owner, 2026-11-12): each kind of fix has its own switch, all on by default. Off, it leaves the word. */
private fun fixSwitches(world: Realistic) {
    fun typed(text: String, off: Set<FixKind> = emptySet(), scorer: ContinuationScorer? = studyScorer): String {
        val lists = Lists(world.words, off = off)
        return Typist(world, world.autocorrect(lists, scorer), lists = lists).type(text).text
    }
    val cases = listOf(
        Triple(FixKind.TYPOS, "teh ", "the "),
        Triple(FixKind.APOSTROPHES, "so dont ", "so don't "),
        Triple(FixKind.APOSTROPHES, "check todays log ", "check today's log "),
        Triple(FixKind.CONTEXT_APOSTROPHES, "Bring a coat, its going to ", "Bring a coat, it's going to "),
        Triple(FixKind.SPACED_APOSTROPHES, "I don t know ", "I don't know "),
        Triple(FixKind.CAPITAL_I, "so i went ", "so I went "),
        Triple(FixKind.NAME_CAPITALS, "see you on monday ", "see you on Monday "),
        Triple(FixKind.NAME_CAPITALS, "ask mr smith ", "ask Mr smith "),
        Triple(FixKind.SHIFT_HELD, "THe ", "The "),
        Triple(FixKind.DOUBLE_LETTERS, "yeahh sure ", "yeah sure "),
        Triple(FixKind.MISSING_SPACES, "hellohow are you ", "hello how are you "),
        Triple(FixKind.MISSING_SPACES, "alot of people ", "a lot of people "),
        Triple(FixKind.NAME_SLIPS, "See you next Sudnay then ", "See you next Sunday then "),
        Triple(FixKind.RECENT_WORDS, "Ximena is here. I told Ximena. Ximwna said hi ", "Ximena is here. I told Ximena. Ximena said hi "),
        Triple(FixKind.SECOND_LOOK, "get dome food ", "get some food "),
    )
    for ((kind, text, fixed) in cases) {
        same(typed(text), fixed, "${kind.id} on fixes \"$text\"")
        same(typed(text, setOf(kind)), text, "${kind.id} off leaves \"$text\"")
    }
    // Capital I off holds before the word data loads too, and the other switches leave it alone.
    val noI = Lists(world.words, off = setOf(FixKind.CAPITAL_I))
    same(Typist(world, Autocorrect(KeptOnceStore.inMemory(), {}), lists = noI).type("so i ").text, "so i ", "Capital I off, before the data loads")
    same(typed("so i went ", FixKind.entries.toSet() - FixKind.CAPITAL_I), "so I went ", "Capital I alone still works")
    // Switching one off leaves the others: "teh" still goes with apostrophes off.
    same(typed("teh dont ", setOf(FixKind.APOSTROPHES)), "the dont ", "Apostrophes off leaves typos on")
    same(typed("teh dont ", setOf(FixKind.TYPOS)), "teh don't ", "Typos off leaves apostrophes on")

    // Only fix when sure: fewer fixes on the typo list, and no fix that the usual bar wouldn't make.
    val usual = corrector(world)
    val sureLists = Lists(world.words, sure = true)
    val sure = corrector(world, world.autocorrect(sureLists))
    var usualFixes = 0
    var sureFixes = 0
    for ((_, pairs) in typos) for ((typo, _) in pairs) {
        val plain = usual.check(typo, "", null)?.word
        val careful = sure.check(typo, "", null)?.word
        if (plain != null) usualFixes++
        if (careful != null) sureFixes++
        if (careful != null) same(careful, plain, "Only when sure fixes \"$typo\" as the usual bar does")
    }
    println("\nONLY WHEN SURE: $sureFixes of the typo list fixed, against $usualFixes usually")
    must(sureFixes < usualFixes, "Only when sure must fix fewer words ($sureFixes, usually $usualFixes)")
    must(sureFixes >= usualFixes * 3 / 4, "Only when sure must still fix most of them ($sureFixes, usually $usualFixes)")
}

/**
 * A favourite comes first among similar words (owner, 2026-11-12): among the bar's three for a swipe or a typed word's completions,
 * and in a close call between autocorrect's fixes. It never beats a word that clearly fits better.
 */
private fun favourites() {
    val favourite = { word: String -> word.lowercase() in setOf("help", "cay") }
    same(Favourites.first(listOf("hello", "help", "held"), favourite), listOf("help", "hello", "held"), "A favourite second goes first")
    same(Favourites.first(listOf("hello", "held", "Help"), favourite), listOf("Help", "hello", "held"), "A favourite third goes first, in any case")
    same(Favourites.first(listOf("hello", "held", "hell", "help"), favourite), listOf("hello", "held", "hell", "help"),
        "A favourite past the bar's three stays where it is")
    same(Favourites.first(listOf("help", "hello"), favourite), listOf("help", "hello"), "A favourite first stays first")
    same(Favourites.first(listOf("hello"), favourite), listOf("hello"), "One word stays")
    // A favourite's own spelling beats its case-only twin (#136): "May" favourited, so "may" counts, but "May" goes first.
    val may = { word: String -> word.lowercase() == "may" }
    val mayExact = { word: String -> word == "May" }
    same(Favourites.first(listOf("may", "May", "man"), may, mayExact), listOf("May", "may", "man"), "#136: the favourite's spelling beats its twin")
    same(Favourites.first(listOf("May", "may"), may, mayExact), listOf("May", "may"), "#136: the favourite's spelling first stays first")
    same(Favourites.first(listOf("man", "may", "May"), may, mayExact), listOf("May", "man", "may"), "#136: the spelling over a twin further up")
    same(Favourites.first(listOf("may", "man", "mat"), may, mayExact), listOf("may", "man", "mat"), "#136: a twin with no spelling near stays first")
    same(Favourites.first(listOf("help", "May"), favourite, mayExact), listOf("help", "May"), "#136: a spelling never beats another favourite")
    // Autocorrect: "cat" is one near key from both "car" and "cay", a tie that fixes nothing, unless one is a favourite.
    fun channel(isFavourite: (String) -> Boolean) = NoisyChannel({ listOf("car", "cay") }, KeyNeighbours::near, { _, _ -> 0 }, { _, _, _ -> 0 },
        favourite = isFavourite)
    val tie = channel { false }.pick("cat", null, null, null)!!
    same(tie.score, tie.runnerUp, "Both fixes score the same")
    same(channel { false }.confidentFix(tie), null, "A tie fixes nothing")
    val won = channel(favourite).pick("cat", null, null, null)!!
    same(won.word, "cay", "The favourite wins the tie")
    same(channel(favourite).confidentFix(won), "cay", "and is the fix")
    // A favourite that fits clearly worse does not win: "cab" is far from "t".
    val far = NoisyChannel({ listOf("car", "cab") }, KeyNeighbours::near, { _, _ -> 0 }, { _, _, _ -> 0 }, favourite = { it == "cab" })
        .pick("cat", null, null, null)!!
    same(far.word, "car", "A favourite that fits clearly worse stays behind")
}

/** The typing findings of docs/bug-hunt-2.1.md, each as it was found: they failed before their fixes. */
private fun bugHunt(world: Realistic) {
    val url = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, 0)

    // #5: in an address bar, Space after a swiped or picked word gave two spaces. The word puts its space, and Space keeps it.
    same(Typist(world, field = url).swipe("weather").type(" ").text, "weather ", "#5: Space after a swiped word in an address bar adds none")
    same(Typist(world).swipe("weather").type(" ").text, "weather ", "#5: as in any other field")
    Typist(world, field = url).also { it.words.completions = listOf("weather") }.type("wea").also { typist ->
        val at = typist.bar.indexOf("weather")
        must(at >= 0, "#5: the bar offers \"weather\" for \"wea\" in an address bar, not ${typist.bar}")
        same(typist.choose(at).type(" ").text, "weather ", "#5: Space after a picked word in an address bar adds none")
    }
    same(Typist(world, field = url).type("ab  ").text, "ab  ", "#5: two typed spaces stay two in an address bar, with no full stop")

    // #8: with Typos or Missing apostrophes off, the second look made those fixes anyway.
    fun typed(text: String, off: Set<FixKind> = emptySet()): String {
        val lists = Lists(world.words, off = off)
        return Typist(world, world.autocorrect(lists, studyScorer), lists = lists).type(text).text
    }
    same(typed("teh cat "), "the cat ", "#8: Typos on fixes \"teh\"")
    same(typed("teh cat ", setOf(FixKind.TYPOS)), "teh cat ", "#8: Typos off, the second look leaves \"teh\"")
    same(typed("see you tomorow then ", setOf(FixKind.TYPOS)), "see you tomorow then ", "#8: Typos off leaves \"tomorow\"")
    same(typed("I saw teh.", setOf(FixKind.TYPOS)), "I saw teh.", "#8: Typos off leaves \"teh\" at a sentence's end")
    same(typed("i dont know ", setOf(FixKind.APOSTROPHES)), "I dont know ", "#8: Missing apostrophes off leaves \"dont\"")
    same(typed("i dont know "), "I don't know ", "#8: Missing apostrophes on fixes it")
    same(typed("get dome food ", setOf(FixKind.TYPOS, FixKind.APOSTROPHES)), "get some food ", "#8: a real-word confusion stays the second look's")

    // #9: with Missing spaces off, "andMary" was split anyway.
    same(typed("andMary "), "and Mary ", "#9: Missing spaces on splits \"andMary\"")
    same(typed("andMary ", setOf(FixKind.MISSING_SPACES)), "andMary ", "#9: Missing spaces off leaves it")
    same(typed("andMary ", FixKind.entries.toSet()), "andMary ", "#9: and so does every switch off")

    // #29: Sym's "&" and "=" got spaces around them in an address bar.
    fun symbols(field: Field) = Typist(world, field = field, autoCapitalise = false).type("a").also { it.composer.symbol("="); it.settle() }
        .type("1").also { it.composer.symbol("&"); it.settle() }.type("b").text
    same(symbols(url), "a=1&b", "#29: an address bar gets \"=\" and \"&\" alone")
    same(symbols(Typist.FIELD), "a=1&b", "prose gets them as typed too: \"c&c\" stays (owner, 2026-11-22)")

    // #39: one failed load turned autocorrect off for good. It tries again, after longer each time, and a load that works starts over.
    val retry = LoadRetry()
    must(retry.mayLoad(0), "#39: the first load may start")
    retry.failed(1_000)
    must(!retry.mayLoad(1_000 + LoadRetry.FIRST_MILLIS - 1) && retry.mayLoad(1_000 + LoadRetry.FIRST_MILLIS), "#39: a failure waits, then tries again")
    retry.failed(100_000)
    must(!retry.mayLoad(100_000 + 2 * LoadRetry.FIRST_MILLIS - 1) && retry.mayLoad(100_000 + 2 * LoadRetry.FIRST_MILLIS), "#39: a second waits twice as long")
    repeat(10) { retry.failed(1_000_000) }
    must(retry.mayLoad(1_000_000 + LoadRetry.LONGEST_MILLIS), "#39: never longer than the longest wait")
    retry.loaded()
    retry.failed(5_000_000)
    must(retry.mayLoad(5_000_000 + LoadRetry.FIRST_MILLIS), "#39: a load that worked starts the waits over")
    val loader = java.io.File("android/kotlin/com/titankeys/keyboard/AutocorrectLoader.kt").readText()
    must("failed = true" !in loader && loader.contains("retry.failed(SystemClock.uptimeMillis())") &&
        loader.split("!retry.mayLoad(SystemClock.uptimeMillis())").size == 3, "#39: the loader waits on the retry, and never gives up")
}

/**
 * #98, the owner: "when pressing space, the middle suggestion in the bar is indeed what's being typed out." For every way a word
 * gets to Space, the word Space leaves is the bar's middle word (the bar's first word: InputMethods.BarOrder puts rank 0 in the
 * middle). Each case is set up to just before Space, and must show a bar to compare with.
 */
private fun spaceTypesTheMiddleWord(world: Realistic) {
    val completions = listOf("hello", "help", "the", "Jasper", "Zorblat")
    // The cases where the typed word may lose the middle place get completions that start as the word does, as the real lists' do.
    fun typist(lists: Lists = Lists(world.words), autocorrect: Autocorrect? = world.autocorrect(lists), field: Field = Typist.FIELD,
               autoCapitalise: Boolean = false, offered: List<String> = completions) =
        Typist(world, autocorrect, field, lists, autoCapitalise, FakeWords(lists).also { it.completions = offered })

    fun check(case: String, typist: Typist) {
        val bar = typist.bar
        val middle = bar.firstOrNull()
        if (middle == null) {
            failures += "#98 $case: the bar showed nothing, so there is no middle word to compare with"
            return
        }
        val before = typist.text
        val after = typist.type(" ").text
        val left = after.trimEnd().substringAfterLast(' ')
        same(left, middle, "#98 $case: Space types the bar's middle word (bar $bar, \"$before\" -> \"$after\")")
    }

    // Typing a word: kept, completed, fixed.
    for (word in listOf("hello", "hel", "teh", "recieve", "wrld", "the", "yeahh", "becase")) check("typing \"$word\"", typist().type("so $word"))
    // After a swipe, Space keeps the swiped word, which is the bar's middle word.
    check("after a swiped \"hello\"", typist().type("so ").swipe("hello"))
    check("after a swiped word made longer", typist().type("so ").swipe("hello").type("s"))
    check("after a swiped word cut short and retyped", typist().type("so ").swipe("hello").backspace().backspace().type("p"))
    // A swiped word being fixed by hand, where autocorrect would fix the letters as they stand ("hell" as "he'll").
    check("after a swiped word cut short", typist().type("so ").swipe("hello").backspace())
    // After a correction: the next word, and a fix taken back with Backspace.
    check("the word after a fix", typist().type("so teh recieve"))
    check("a fix taken back with Backspace", typist(offered = listOf("tehran")).type("so teh ").backspace())
    // The apostrophe offers, the other form in the left place.
    for (word in listOf("its", "dont", "im", "whats", "were", "lets")) check("the apostrophe word \"$word\"", typist().type("so $word"))
    // A contact's name and a saved word.
    val names = Lists(world.words, phoneNames = mapOf("jasper" to "Jasper"))
    check("a contact's name", typist(names).type("so jasper"))
    check("a contact's name half typed", typist(names).type("so jasp"))
    val saved = Lists(world.words).also { it.habits.add("Zorblat") }
    check("a saved word", typist(saved).type("so zorblat"))
    check("a saved word half typed", typist(saved).type("so zorbl"))
    // Caps and Shift, and automatic capitals at a sentence's start.
    check("Shift on the first letter", typist().type("so Teh"))
    check("Caps on the whole word", typist().type("so TEH"))
    val sentences = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
    check("automatic capitals at the start", typist(field = sentences, autoCapitalise = true).type("teh"))
    // Another language: there is no typo corrector, only completions (LanguageWords). Also a field that turns fixes off.
    check("a language with no corrector", typist(autocorrect = null, offered = listOf("hello", "help", "held")).type("so hel"))
    check("a field with typo fixes off",
        typist(field = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PERSON_NAME, 0),
            offered = listOf("hello", "help", "held")).type("so hel"))
    // Words the bar leaves off: a blocked word typed, and a fix hidden while it waits to be forgotten.
    val blocked = typist(offered = listOf("tehran")).also { it.words.blocked += "teh" }
    check("a blocked word typed", blocked.type("so teh"))
    val hidden = typist(offered = listOf("tehran")).type("so teh")
    hidden.composer.hide("the")
    check("its fix hidden from the bar", hidden)
    // Short prefixes, where a slip's fix ("di" as "do") is offered but Space won't put it in: the word as typed stays in the middle.
    val short = listOf("do", "did", "different", "the", "they", "what", "you", "going")
    for (word in listOf("di", "th", "wh", "yo", "go", "teh", "dk", "ot")) check("the short prefix \"$word\"", typist(offered = short).type("so $word"))
    val gesturesField = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
        EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING or EditorInfo.IME_FLAG_NO_EXTRACT_UI)
    val diOffers = listOf("do", "did", "different")
    val waiting = typist(field = gesturesField, offered = diOffers).type("d")
    waiting.words.completions = null
    waiting.type("i")
    same(waiting.bar.firstOrNull(), "di", "#98 fresh di: the middle updates before the model replies")
    must(waiting.bar.size > 1, "#98 fresh di: the row stays while the model replies, not one word (bar ${waiting.bar})")
    same(waiting.type(" ").text, "di ", "#98 fresh di: Space agrees while the reply is pending")

    val editing = typist(field = gesturesField, offered = diOffers).type("do")
    editing.words.completions = null
    editing.backspace()
    val older = editing.words.unanswered.removeLast()
    editing.type("i")
    same(editing.bar.firstOrNull(), "di", "#98 edited di: the old row's middle can't stay")
    val held = editing.bar
    older(listOf("do", "day", "down"))
    same(editing.bar, held, "#98 edited di: an older lookup can't replace the row")
    editing.words.unanswered.removeLast()(diOffers)
    same(editing.bar, listOf("di") + diOffers, "#98 edited di: only the current lookup adds side choices")
    same(editing.type(" ").text, "di ", "#98 edited di: Space keeps the literal after the reply")

    val restarted = typist(field = gesturesField, offered = diOffers).type("d")
    // The editor can restart the same field without changing its existing text or cursor.
    restarted.composer.start(gesturesField, 1, 1)
    restarted.type("i")
    same(restarted.text, "di", "#98 Debug field: the prefix survives the editor restart")
    same(restarted.bar, listOf("di") + diOffers, "#98 Debug field: the literal takes the middle when the correction tracker lost the prefix")
    same(restarted.type(" ").text, "di ", "#98 Debug field: Space preserves the untracked prefix")
    same(restarted.words.typed, emptyList<String>(), "#98 Debug field: its private text is never learned")
    val literal = typist(field = gesturesField, autocorrect = null, offered = diOffers).type("d")
    literal.words.completions = null
    literal.type("i")
    same(literal.bar.firstOrNull(), "di", "#98 Debug field without fixes: the middle updates while the reply is pending")
    literal.words.unanswered.removeLast()(diOffers)
    same(literal.bar, listOf("di") + diOffers, "#98 Debug field without fixes: a settled completion cannot displace the literal")
    same(literal.type(" ").text, "di ", "#98 Debug field without fixes: Space agrees with the middle")
    val fixes = typist(field = gesturesField, offered = listOf("the", "this", "that")).type("t")
    fixes.words.completions = null
    fixes.type("h")
    same(fixes.bar.firstOrNull(), "the", "#98 Debug field: the correction takes the middle while the reply is pending")
    // No one-word row in between: typing on, with each lookup pending, keeps the row and moves its middle (code review of 30cba1d6).
    val flicker = typist(field = gesturesField, offered = listOf("hello", "help", "held")).type("he")
    flicker.words.completions = null
    flicker.bars.clear()
    flicker.type("l")
    must(flicker.bars.none { it.size == 1 }, "No one-word bar while a word is typed with its lookup pending (bars ${flicker.bars})")
    val pendingMiddle = flicker.bar.firstOrNull()
    same(flicker.type(" ").text.trimEnd().substringAfterLast(' '), pendingMiddle, "Space types the pending row's middle")
    same(fixes.type(" ").text, "the ", "#98 Debug field: Space still applies the tracked correction")

    // On the phone, completing the prefix warms the model's context, then preparing the next word evicts that score.
    var contextReady = true
    val contextual = world.autocorrect()
    contextual.corrector = TypedCorrector(world.lists, world.data, contextual.rejected, contextual.recent,
        nextWordChance = { _, candidate -> if (!contextReady) Double.NaN else if (candidate == "do") 0.0 else -50.0 })
    fun scoredDi() = typist(field = gesturesField, autocorrect = contextual, offered = listOf("did", "different")).type("di")
    val settled = scoredDi()
    same(settled.bar, listOf("do", "did", "different"), "#98 a ready context can put do in the centre of the completed row")
    contextReady = false
    same(settled.type(" ").text, "do ", "#98 preparing the next word cannot take back the shown correction")
    val unscored = scoredDi()
    same(unscored.bar.firstOrNull(), "di", "#98 without context scores the literal is shown")
    contextReady = true
    same(unscored.type(" ").text, "di ", "#98 context arriving after the row cannot replace the shown literal")
    val refused = scoredDi()
    refused.words.refusedFixes += "di>do"
    same(refused.type(" ").text, "di ", "#98 a refused correction cannot be applied from the earlier row")
    val fixesOff = scoredDi()
    fixesOff.composer.autocorrect = null
    fixesOff.composer.refreshTypedSuggestions()
    same(fixesOff.bar.firstOrNull(), "di", "#98 switching fixes off refreshes the centre for the same editor")
    same(fixesOff.type(" ").text, "di ", "#98 switching fixes off drops the cached correction")
    // The word data still loading: Space keeps the word as typed, so it's the middle word, not the first completion.
    check("\"di\" before the word data loads", typist(autocorrect = Autocorrect(KeptOnceStore.inMemory(), {}), offered = short).type("so di"))
    // The typed word blocked: Space still types it, so it still shows in the middle.
    check("a blocked word typed, with completions", typist(offered = short).also { it.words.blocked += "di" }.type("so di"))
    spaceTypesTheMiddleWordInOtherLanguages(world)
}

/**
 * #98 in other input methods, the owner on Debug from 5f4d7224: "When I type di, I see do in the middle, but space still types di
 * anyways." Their bar ([LanguageWords]) only offers the list's words, so a slip like "di" that the list lacks was left off it and
 * the corrector's likeliest word ("do"), which Space only puts in when sure, slid into the middle. Each language's real list and
 * corrector, as LanguageCorrection makes them: the middle word is what Space types, and the slip's word sits beside it.
 */
private fun spaceTypesTheMiddleWordInOtherLanguages(world: Realistic) {
    val folder = File("android/assets/im")
    if (!folder.isDirectory) return
    val barOnly = com.titankeys.keyboard.LanguageCorrections.barOnly(File(folder, com.titankeys.keyboard.LanguageCorrections.BAR_ONLY_FILE)
        .takeIf { it.isFile }?.readLines()?.asSequence().orEmpty())
    // French and Norwegian Bokmål have "do" and not "di"; Spanish has both, so there "di" is a word.
    for (id in listOf("fr", "nb", "es")) {
        val dir = File(folder, id)
        val method = com.titankeys.keyboard.InputMethod.parse(File(dir, "im.json").readText())
        val list = File(dir, method.words!!).useLines { com.titankeys.keyboard.WordList.read(it, method.javaLocale) }
        val autocorrect = Autocorrect(KeptOnceStore.inMemory(), {})
        val corrector = com.titankeys.keyboard.LanguageCorrections.corrector(method, list, { false }, autocorrect.rejected,
            autocorrect.recent, spaceFixes = id !in barOnly)
        autocorrect.corrector = corrector
        val words = com.titankeys.keyboard.LanguageWords(FakeWords(Lists(world.words)), { list }).also {
            it.other = true
            it.suggest = { word, before -> corrector.suggestion(word, before) }
        }
        for (prefix in listOf("di", "pu", "ka", "bo", "ln", "mi", "tu", "qe")) {
            val typist = Typist(world, autocorrect, composerWords = words).type("et $prefix")
            val bar = typist.bar
            val middle = bar.firstOrNull()
            if (middle == null) {
                failures += "#98 $id \"$prefix\": the bar showed nothing"
                continue
            }
            val after = typist.type(" ").text
            same(after.trimEnd().substringAfterLast(' '), middle, "#98 $id \"$prefix\": Space types the bar's middle word (bar $bar)")
            // A fix Space won't put in goes beside the middle word, never in its place.
            val slip = corrector.suggestion(prefix, "et ")
            if (slip != null && !slip.equals(middle, ignoreCase = true))
                must(slip in bar.drop(1), "#98 $id \"$prefix\": the slip's word \"$slip\" sits beside the middle (bar $bar)")
        }
    }
}

private fun ordinaryTextFields(world: Realistic) {
    val maps = "com.google.android.apps.maps"
    // The live Maps editor has NO_EXTRACT_UI and NO_FULLSCREEN. Neither asks for no personalised learning.
    val mapsType = 0x80001
    val mapsOptions = 0x12000003
    val noSuggestions = InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
    val noLearning = EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
    same(mapsType, InputType.TYPE_CLASS_TEXT or noSuggestions, "$maps reports ordinary text with NO_SUGGESTIONS")
    same(mapsOptions, EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN or EditorInfo.IME_ACTION_SEARCH,
        "$maps asks for Search without asking to block learning")
    same(Field.of(0, 0), Field.None, "$maps briefly reports a window without an editor")

    val mapsSearch = Field.of(mapsType, mapsOptions)
    val otherText = listOf(InputType.TYPE_CLASS_TEXT, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT)
    for ((label, type, options) in listOf(Triple(maps, mapsType, mapsOptions)) + otherText.flatMap { type ->
        listOf(Triple("ordinary text with Done", type or noSuggestions, EditorInfo.IME_ACTION_DONE),
            Triple("an app that completes its own words", type or noSuggestions or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE, 0))
    }) {
        val field = Field.of(type, options)
        same(field, Field.of(type and noSuggestions.inv(), options), "$label: an app's own suggestions don't change typing policy")
        val editor = Typist(world, field = field)
        must(editor.bar.isNotEmpty(), "$label: the empty editor has starting words")
        editor.words.completions = listOf("hello", "help")
        must("hello" in editor.type("hel").bar, "$label: typing offers a word on the bar")
        val typed = Typist(world, field = field).type("teh zorblax now ").swipe("park")
        same(typed.text, "the zorblax now park ", "$label: the editor receives a correction and a swiped word")
        must("zorblax" in typed.words.typed, "$label: an ordinary editor can teach a typed word after the next word ends")
        must(!Field.logged(type, options, null), "$label: typing with NO_SUGGESTIONS still stays out of recordings")
    }
    same(Typist(world, autocorrect = null, field = mapsSearch).type("teh ").text, "teh ", "$maps: Fix typos off leaves the word as typed")
    same(Typist(world, field = mapsSearch).type("park ").quickSpace().text, "park. ", "$maps: Double Space types a full stop")
    same(Typist(world, field = mapsSearch).also { it.composer.autoPunctuation = { false } }.type("park ").quickSpace().text,
        "park  ", "$maps: Double Space off types two spaces")
    same(Typist(world, field = mapsSearch).type("park,museum").text, "park, museum", "$maps: the comma gets a space")
    same(Typist(world, field = mapsSearch).also { it.composer.commaSpace = { false } }.type("park,museum").text,
        "park,museum", "$maps: the comma keeps its own spacing with the setting off")
    val sentenceField = Field.of(mapsType or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, mapsOptions)
    same(Typist(world, field = sentenceField, autoCapitalise = true).swipe("park").text, "Park ",
        "An editor requesting sentence capitals gets them with the setting on")
    same(Typist(world, field = sentenceField, autoCapitalise = false).swipe("park").text, "park ",
        "The same editor gets lowercase with the setting off")

    val private = Field.of(mapsType, mapsOptions or noLearning)
    same(private, mapsSearch.copy(learning = false), "$maps: the explicit privacy flag only turns learning off")
    val privateText = Typist(world, field = private).type("teh zorblax now ").swipe("park")
    same(privateText.text, "the zorblax now park ", "$maps: a private editor can still correct and swipe")
    must(privateText.words.typed.isEmpty() && privateText.words.pairs.isEmpty() && privateText.words.kept.isEmpty(),
        "$maps: private typing and swipes teach the keyboard nothing")
    must(!Field.logged(mapsType, mapsOptions or noLearning, null), "$maps: the private editor is not recorded")

    for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS)) {
        val field = Field.of(mapsType or variation or InputType.TYPE_TEXT_FLAG_AUTO_COMPLETE, mapsOptions)
        val typed = Typist(world, field = field).type("teh ").swipe("park")
        same(typed.text, "teh ", "A password or email keeps exact text even with search hints: $variation")
        must(typed.bar.isEmpty() && typed.words.typed.isEmpty(), "A password or email has no text suggestions or learning: $variation")
    }
    for (field in listOf(Field.of(InputType.TYPE_CLASS_NUMBER, mapsOptions), Field.Exact)) {
        val typed = Typist(world, field = field).type("teh ").swipe("park")
        same(typed.text, "teh ", "Number and exact-typing contexts keep their restrictions")
        must(typed.bar.isEmpty() && typed.words.typed.isEmpty(), "Number and exact-typing contexts offer and learn no words")
    }
}

fun main() {
    val world = Realistic()
    favourites()
    smallerChecks()
    earlierWords()
    nextWordChecks()
    composerFlow(world)
    markSpacing(world)
    frenchSpaces(world)
    eachLanguageEndsItsSentences(world)
    aSwitchRefreshesTheBar(world)
    inputIdleReadsEarlierEdits(world)
    suggestionBar(world)
    theGuideOffersItsWord(world)
    expansions(world)
    typoBenchmark(world)
    sentenceAware(world)
    fieldReports(world)
    ownerTypos(world)
    singleLetters(world)
    spaceTypesTheMiddleWord(world)
    spaceTypesTheMiddleWordWhileTyping(world)
    spaceNeverTypesAPrediction(world)
    startsUseTheActiveRowWidth(world)
    heldBackspaceRepeats(world)
    capitalI(world)
    apostrophes(world)
    composeBoxes(world)
    askOnceAndRestarts(world)
    apostropheFixes(world)
    swipedCapitals(world)
    barGoesStraight(world)
    webPageFields(world)
    fixSwitches(world)
    ordinaryTextFields(world)
    bugHunt(world)
    simulation(world)
    speed(world)
    if (failures.isNotEmpty()) {
        System.err.println("\nFAILED ${failures.size} check(s):")
        failures.forEach { System.err.println("- $it") }
        throw AssertionError("Autocorrect checks failed")
    }
    println("Autocorrect checks passed")
}

/**
 * Each input method's own sentence ends and opening marks (its im.json's sentenceEnd and openingMarks): Greek's ; is its question
 * mark and Hindi's । its full stop, so a sentence starts after them, for capitals and Space after a sentence; Spanish's ¿ opens a
 * sentence, so the capital goes after it. English's ; ends nothing.
 */
private fun eachLanguageEndsItsSentences(world: Realistic) {
    fun starts(text: String) = com.titankeys.engine.SentenceCase.capitalise("x", text) == "X"
    try {
        com.titankeys.engine.SentenceCase.ends(".?!;", "")
        same(starts("Τι κάνεις; "), true, "Greek: a sentence starts after its question mark ;")
        same(starts("Γεια σου. "), true, "and after a full stop")
        same(com.titankeys.engine.SentenceCase.isSpacedEnd(';'.code), true, "Greek's ; takes a sentence's space")
        val sentences = Field.of(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
        val greek = Typist(world, field = sentences, autoCapitalise = false).also {
            it.composer.sentenceSpaces = { 2 }
            it.composer.sentenceCapitals = { true }
        }
        same(greek.type("ti;kaneis").text, "ti;  Kaneis", "Greek: after ; the next word gets Two spaces and its capital")
        com.titankeys.engine.SentenceCase.ends(".?!।", "")
        same(starts("मैं ठीक हूँ। "), true, "Hindi: a sentence starts after its full stop ।")
        same(starts("मैं ठीक हूँ, "), false, "but not after a comma")
        com.titankeys.engine.SentenceCase.ends(".?!", "¿¡")
        same(starts("Hola. ¿"), true, "Spanish: the capital goes after the ¿ that opens a sentence")
        same(starts("Hola, ¿"), false, "but a ¿ mid-sentence starts none")
        // Quotes open a sentence too, in every language with capitals (make.py's QUOTES).
        com.titankeys.engine.SentenceCase.ends(".?!", "\"“”„«»")
        same(starts("«"), true, "Russian: a message that starts with « gets its capital after it")
        same(starts("Он ушёл. «"), true, "and so does a sentence after a full stop")
        same(starts("Он сказал «"), false, "but a quote mid-sentence starts none")
        same(starts("Er sagte: „Ja.“ "), true, "German: after a quote's closing mark and its full stop, a capital")
        same(starts("ein „"), false, "and „ mid-sentence starts none")
        com.titankeys.engine.SentenceCase.ends(".?!", "")
        same(starts("one; "), false, "English: ; ends no sentence")
        same(starts("Hola. ¿"), false, "and ¿ opens nothing")
        same(starts("你好。"), true, "A full-width mark ends a sentence in every language")
    } finally {
        com.titankeys.engine.SentenceCase.ends(".?!", "")
    }
}

/**
 * The owner (2026-11-17): "right after switching keyboard the suggestion doesn't change and it stuck on like Chinese". An input
 * method switch changes the words the composer asks (LanguageWords, in place), and the keyboard then calls wordsChanged: the
 * bar loses the old input method's words at once and shows the new one's, and an answer still on its way for the old one
 * never lands. Without the call, the old words stayed until the next key or touch.
 */
private fun aSwitchRefreshesTheBar(world: Realistic) {
    val bars = mapOf("zh" to listOf("我", "係", "你"), "en" to listOf("I", "the", "hello"), "ja" to listOf("私", "今日", "はい"),
        "ko" to listOf("이", "그는", "또"))
    for ((from, to) in listOf("zh" to "en", "en" to "zh", "ja" to "en", "ko" to "en")) {
        val words = FakeWords(Lists(world.words)).also { it.completions = bars.getValue(from) }
        val typist = Typist(world, words = words)
        same(typist.bar, bars.getValue(from), "$from: its own words on an empty field")
        // The switch: the words change under the composer, as LanguageWords does.
        words.completions = bars.getValue(to)
        typist.settle()
        same(typist.bar, bars.getValue(from), "$from to $to: without being told, the bar keeps $from's words (the bug)")
        typist.composer.wordsChanged()
        typist.settle()
        same(typist.bar, bars.getValue(to), "$from to $to: told of the switch, the bar shows $to's words")
    }
    // An answer for the old input method still on its way when the switch comes never lands.
    val words = FakeWords(Lists(world.words)).also { it.completions = bars.getValue("en") }
    val typist = Typist(world, words = words)
    words.completions = null
    typist.type("he")
    val late = words.unanswered.removeLastOrNull()
    same(late != null, true, "a completion waits for its answer")
    words.completions = bars.getValue("zh")
    typist.composer.wordsChanged()
    typist.settle()
    late?.invoke(listOf("hello", "help", "here"))
    typist.settle()
    same(typist.bar.none { it in listOf("hello", "help", "here") }, true, "the old input method's late answer doesn't land: ${typist.bar}")
}

private fun inputIdleReadsEarlierEdits(world: Realistic) {
    val typist = Typist(world, autocorrect = null)
    typist.words.holdSwipes = true
    typist.swipe("hello")
    typist.composer.type("q")
    val seen = mutableListOf<String>()
    typist.composer.whenInputIdle { seen += typist.text }
    same(seen, emptyList<String>(), "A language transition waits for already accepted input")
    typist.words.unrecognised.removeFirst().invoke()
    typist.settle()
    same(seen, listOf("hello q"), "The transition reads the caret after both earlier edits")

    typist.swipe("there")
    typist.composer.whenInputIdle { seen += typist.text }
    typist.select(0)
    same(seen, listOf("hello q", "hello q"), "A reset with an abandoned swipe also releases the idle callback once")
    typist.words.unrecognised.removeFirst().invoke()
    typist.settle()
    same(seen.size, 2, "The late swipe cannot run the callback again")
}

/**
 * Holding Backspace deletes on and on, as on a PC (owner, 2026-11-17: "long pressing backspace doesn't delete word repeately like
 * on a pc only one character"). Android sends the hold's repeats about every 50 ms, faster than the app reports each delete, so
 * each repeat must still delete: 20 repeats on a 40-letter line, the app's reports arriving only after them, take 20 letters.
 */
private fun heldBackspaceRepeats(world: Realistic) {
    val line = "the quick brown fox jumps over the lazy"
    for (settled in listOf(true, false)) {
        val typist = Typist(world).type(line)
        for (repeat in 0 until 20) {
            typist.composer.backspace(false)
            if (settled) typist.settle()
        }
        typist.settle()
        same(typist.text, line.dropLast(20), "Held Backspace: 20 repeats delete 20 letters (${if (settled) "each reported" else "reports after"})")
    }
}

/**
 * The owner's rule for every language (2026-11-17): Space picks a bar word only while a word is being typed. With only next words
 * or starters on the bar, Space types a space and picks nothing. In English, and in another language through its own words.
 */
private fun spaceNeverTypesAPrediction(world: Realistic) {
    val next = listOf("world", "there", "everyone")
    val english = Typist(world, words = FakeWords(Lists(world.words)).also { it.completions = next }).type("so hello ")
    must(english.bar.isNotEmpty(), "English: the next words are on the bar (bar ${english.bar})")
    same(english.type(" ").text, "so hello  ", "English: Space after a word types a space, never a next word (bar ${english.bar})")
    val starts = Typist(world, words = FakeWords(Lists(world.words)).also { it.completions = next })
    same(starts.type(" ").text, " ", "English: Space in an empty field types a space, never a starter")
    val folder = File("android/assets/im/es")
    if (!folder.isDirectory) return
    val method = com.titankeys.keyboard.InputMethod.parse(File(folder, "im.json").readText())
    val list = File(folder, method.words!!).useLines { com.titankeys.keyboard.WordList.read(it, method.javaLocale) }
    val spanish = com.titankeys.keyboard.LanguageWords(FakeWords(Lists(world.words)), { list }).also {
        it.other = true
        it.starters = listOf("Hola", "Gracias")
    }
    val typist = Typist(world, autocorrect = null, composerWords = spanish).type("pero hola ")
    same(typist.type(" ").text, "pero hola  ", "Spanish: Space after a word types a space, never a next word (bar ${typist.bar})")
}

private fun startsUseTheActiveRowWidth(world: Realistic) {
    val methods = listOf("zh-pinyin", "yue-yale", "ja", "es")
    for (id in methods) {
        val method = com.titankeys.keyboard.InputMethod.parse(File("android/assets/im/$id/im.json").readText())
        val width = if (id == "es") 3 else 8
        val words = com.titankeys.keyboard.LanguageWords(FakeWords(Lists(world.words))) { null }.also {
            it.other = true
            it.starters = method.starters
            it.shown = { width }
        }
        same(words.sentenceStarts(), method.starters.take(width), "$id fallback starters fill the active row")
        val typist = Typist(world, autocorrect = null, composerWords = words)
        typist.editor.unreadable = true
        typist.composer.start(typist.field, -1, -1)
        typist.settle()
        same(typist.bar, method.starters.take(width), "$id uses the active row in a field that hides its text")
    }
}

/**
 * The owner's phone (2026-12-02): "its not doing well." got no apostrophe in the Claude app, and in ChatGPT it came only at the next
 * key and "ate my w". Both are Compose boxes, whose text shows each edit only a moment later ([FakeEditor.lag]).
 */
private fun composeBoxes(world: Realistic) {
    // Sure of "it's" and "I'll" only: "well" stays "well".
    val keen = ContinuationScorer { _, texts ->
        DoubleArray(texts.size) { if (it > 0 && listOf("it's", "It's", "I'll").any { form -> texts[it].trimStart().startsWith(form) }) 5.0 else 0.0 }
    }
    fun typist(lag: Boolean) = Typist(world, world.autocorrect(world.lists, keen), lists = world.lists).also { it.editor.lag = lag }

    // The Claude app: every read straight after an edit is the text before it.
    for (lag in listOf(false, true)) {
        val name = if (lag) "in a Compose box" else "in a plain box"
        same(typist(lag).type("its not doing well.").text, "it's not doing well.", "\"its not doing well.\" $name")
        same(typist(lag).type("so its fine. ").text, "so it's fine. ", "\"so its fine.\" $name")
        same(typist(lag).type("so ill call you soon ").text, "so I'll call you soon ", "\"so ill call you\" $name")
    }

    // Decided at the Space that makes it decidable: an answer that comes after it goes in then, not at the next key.
    for (lag in listOf(false, true)) {
        val name = if (lag) "in a Compose box" else "in a plain box"
        val spaced = typist(lag)
        spaced.words.holdAnswers = true
        spaced.type("its not doing ")
        must(spaced.words.heldAnswers.isNotEmpty(), "The model is asked at the Space after the second word $name")
        while (spaced.words.heldAnswers.isNotEmpty()) spaced.words.heldAnswers.removeFirst()()
        spaced.settle()
        same(spaced.text, "it's not doing ", "and its answer goes in as it comes, with no key after it, $name")
    }

    // ChatGPT: the answer comes after the next letter was sent but before the box shows it. That letter must stay.
    for (lag in listOf(false, true)) {
        val name = if (lag) "in a Compose box" else "in a plain box"
        val fast = typist(lag)
        fast.words.holdAnswers = true
        fast.type("its not doing ")
        fast.composer.type("w")
        while (fast.words.heldAnswers.isNotEmpty()) fast.words.heldAnswers.removeFirst()()
        fast.settle()
        same(fast.text, "it's not doing w", "A letter typed while the model worked is kept $name")
        same(fast.type("ell.").text, "it's not doing well.", "and typing goes on $name")
    }
    // The Claude app (owner's phone, 2026-12-02): "Its not doing well." at a message's start, with its automatic capital, in a box
    // that may start its input again at each change, send no cursor reports, or give no text after the cursor.
    fun claude(restarts: Boolean, silent: Boolean, noAfter: Boolean, lag: Boolean): Typist {
        val box = typist(lag).also { it.editor.silent = silent; it.editor.noAfter = noAfter }
        for (key in "Its not doing well.") {
            when (key) {
                ' ' -> box.composer.space(false, 0)
                else -> box.composer.type(key.toString())
            }
            box.settle()
            if (restarts) {
                box.composer.start(Typist.FIELD, box.editor.text.length, box.editor.text.length)
                box.settle()
            }
        }
        return box
    }
    for (restarts in listOf(false, true)) for (silent in listOf(false, true)) for (noAfter in listOf(false, true)) for (lag in listOf(false, true)) {
        val text = claude(restarts, silent, noAfter, lag).text
        same(text, "It's not doing well.", "\"Its not doing well.\" keeps its capital as It's (restarts $restarts, no reports $silent, " +
            "no text after $noAfter, late text $lag)")
    }
    val many = typist(true)
    many.words.holdAnswers = true
    many.type("its not doing ")
    // Each answer comes after the next key went out and before the box shows it, key after key.
    for (key in "well and") {
        if (key == ' ') many.composer.space(false, 0) else many.composer.type(key.toString())
        if (many.words.heldAnswers.isNotEmpty()) many.words.heldAnswers.removeFirst()()
        many.settle()
    }
    while (many.words.heldAnswers.isNotEmpty()) {
        many.words.heldAnswers.removeFirst()()
        many.settle()
    }
    must(many.text.startsWith("it's not doing well") && many.text.endsWith(" and"), "Fast typing loses no letter: ${many.text}")
}

/**
 * The owner's phone log (2026-12-03): five asks for one waiting word as its last needed word was typed, the real answer queued behind
 * them; a word lost when the box restarted; one undo stopping a word's fix for the whole message where the cursor isn't known.
 */
private fun askOnceAndRestarts(world: Realistic) {
    var scored = 0
    val keen = ContinuationScorer { _, texts ->
        scored++
        DoubleArray(texts.size) { if (it > 0 && listOf("it's", "It's", "I'll").any { form -> texts[it].trimStart().startsWith(form) }) 5.0 else 0.0 }
    }
    fun typist(lag: Boolean = false, scorer: ContinuationScorer = keen) =
        Typist(world, world.autocorrect(world.lists, scorer), lists = world.lists).also { it.editor.lag = lag }

    // Ask once: the asks ahead for "y" and "yo" are dropped before they run; only the one for "you" runs the model.
    typist().also { box ->
        val log = ArrayList<String>()
        box.composer.fixStages = { log += it }
        box.words.holdAnswers = true
        box.type("so ill call you")
        same(log.count { it.startsWith("asked ahead") }, 3, "Each letter of the last word asks ahead: $log")
        scored = 0
        while (box.words.heldAnswers.isNotEmpty()) box.words.heldAnswers.removeFirst()()
        box.settle()
        same(scored, 1, "Only the newest ask runs the model")
        same(log.count { it.startsWith("dropped") && "before it ran" in it }, 2, "and the two before it are dropped unrun: $log")
        box.type(" ")
        must(box.words.heldAnswers.isEmpty(), "At the Space the newest ask's answer is used, not asked again")
        box.settle()
        same(box.text, "so I'll call you ", "and it goes in")
        must(log.none { "call" in it || "you" in it || "ill" in it }, "The log holds no text: $log")
    }
    // An answer to a replaced ask never goes in, even when the model already ran it: here the "yo" answer comes after "you" was
    // asked, and the words are then "yo" again, which the old answer was for.
    typist().also { box ->
        val log = ArrayList<String>()
        box.composer.fixStages = { log += it }
        box.words.holdAnswers = true
        box.words.workAtOnce = true
        box.type("so ill call yo")
        val ranEarly = box.words.heldAnswers.removeLast()
        box.type("u ")
        // The answer for "yo", worked out before "you" replaced it, comes now: it's dropped, not kept as an answer.
        ranEarly()
        box.settle()
        must(log.any { it.startsWith("dropped len=3") && it.endsWith("reason=a newer ask replaced it") }, "A replaced answer is dropped: $log")
        same(box.text, "so ill call you ", "and nothing goes in on it")
        while (box.words.heldAnswers.isNotEmpty()) box.words.heldAnswers.removeFirst()()
        box.settle()
        same(box.text, "so I'll call you ", "the newest ask decides it: $log")
    }
    // The model's runs, kept runs reused, are on the answered line: counts only.
    val counted = object : ContinuationScorer {
        override fun scores(before: String, texts: List<String>) = keen.scores(before, texts)
        override fun takeRunCounts() = intArrayOf(2, 5)
    }
    typist(scorer = counted).also { box ->
        val log = ArrayList<String>()
        box.composer.fixStages = { log += it }
        box.type("so ill call you ")
        must(log.any { it.startsWith("ahead answered len=3") && it.endsWith(" runs=2 cached=5") }, "The answer's line counts the runs: $log")
    }
    typist().also { box ->
        val log = ArrayList<String>()
        box.composer.fixStages = { log += it }
        box.type("so ill call you ")
        must(log.any { it.startsWith("ahead answered len=3") } && log.none { "runs=" in it }, "No counts where they aren't known: $log")
    }

    // A box that restarts its input between the waiting word and the words after it (Reddit's, Claude's), and reads its text
    // with a character it keeps to itself at the start once restarted: the word is found again by itself and the word before it.
    for (lag in listOf(false, true)) for (at in listOf("", "ca", "call ", "call yo")) {
        val box = typist(lag)
        val log = ArrayList<String>()
        box.composer.fixStages = { log += it }
        box.type("so ill $at")
        box.editor.text = "​" + box.editor.text
        box.composer.start(Typist.FIELD, box.editor.text.length, box.editor.text.length)
        box.settle()
        box.type("call you soon ".removePrefix(at))
        same(box.text, "​so I'll call you soon ", "A restart after \"so ill $at\" keeps the waiting word (late text $lag): $log")
        must(log.none { "word gone" in it }, "and it isn't lost (late text $lag): $log")
    }
    // Only a restart re-finds a word that way: a word whose text before it changed in a box that didn't restart is let go.
    typist().also { box ->
        box.type("so ill ")
        box.editor.text = "​" + box.editor.text
        box.type("call you soon ")
        same(box.text, "​so ill call you soon ", "Without a restart, a word whose text before it changed is let go")
    }

    // The skip reason says which it was.
    Typist(world, world.autocorrect(world.lists, null), lists = world.lists).also { box ->
        val log = ArrayList<String>()
        box.composer.fixStages = { log += it }
        box.type("so ill call ")
        must(log.any { it == "skipped reason=switch off" }, "Without the model it says the switch is off: $log")
    }
    run {
        val corrector = world.autocorrect(world.lists, keen).corrector!!
        same(corrector.apostropheSkipped("ill", "so "), null, "A waiting word waits")
        same(corrector.apostropheSkipped("hello", "so "), "not a waiting word", "Another word isn't a waiting word")
        same(corrector.apostropheSkipped("ill", "mail me@"), "inside an address", "One in an address says so")
        val undone = world.autocorrect(world.lists, keen).also { it.undone("ill") }
        same(undone.corrector!!.apostropheSkipped("ill", "so "), "undone in this message", "An undone one says so")
    }

    // An undo with the cursor known protects that occurrence and those before it, by place.
    world.autocorrect().also { autocorrect ->
        autocorrect.undone("recieve", "I recieve".length, "I recieve")
        autocorrect.protectAt(2)
        must("recieve" in autocorrect.rejected, "Known cursor: the undone occurrence stays")
        autocorrect.protectAt("I recieve and ".length)
        must("recieve" !in autocorrect.rejected, "Known cursor: a new one after it is judged fresh")
    }
    // With the cursor not known, by count: only as many occurrences as were before the cursor at the undo.
    world.autocorrect().also { autocorrect ->
        autocorrect.undone("recieve", Int.MAX_VALUE, "I recieve, you recieve")
        autocorrect.protectAt(-1, "I recieve, you ")
        must("recieve" in autocorrect.rejected, "Unknown cursor: an occurrence that was there at the undo stays")
        autocorrect.protectAt(-1, "I recieve, you recieve and ")
        must("recieve" !in autocorrect.rejected, "Unknown cursor: a new one typed after the undo is judged fresh")
        autocorrect.protectAt(-1, "I Recieve, you recieve and they ")
        must("recieve" !in autocorrect.rejected, "Unknown cursor: occurrences count in any case")
        autocorrect.protectAt(-1)
        must("recieve" in autocorrect.rejected, "Knowing neither the place nor the text protects it, as before")
    }
    // The same through the keyboard, in a box that sends no cursor at all.
    // Through the keyboard: the fix undone where the cursor was known, then a box that gives no text after the cursor (the Claude
    // app's), where the cursor isn't known for the words after (owner, 2026-12-03: one undo stopped the fix for the whole message).
    for (silent in listOf(false, true)) {
        fun undone() = typist().type("so ill call you ").backspace().also { it.editor.noAfter = true; it.editor.silent = silent }
        same(undone().type("and ill call you ").text, "so ill call you and I'll call you ",
            "With the cursor not known, a new occurrence after an undo is fixed (no reports $silent)")
        same(undone().type("now and then ").text, "so ill call you now and then ",
            "With the cursor not known, the undone occurrence stays (no reports $silent)")
    }

    // The model's runs are kept across asks: asking again with one more token runs only for it.
    run {
        var runs = 0
        val runner = NextWordModel.Runner { ids -> runs++; FloatArray(8) { (ids.sum() * 7 + it) % 5 * -1f } }
        val cache = NextWordModel.RunCache(NextWordModel.RUN_CACHE)
        val counts = IntArray(2)
        val first = NextWordModel.continuations(intArrayOf(1, 2), arrayOf(intArrayOf(3, 4), intArrayOf(5, 4)), 32, runner, cache, counts)
        same(runs, 3, "Two texts that share their first window take three runs")
        same(counts.toList(), listOf(3, 1), "and count one window found")
        val again = IntArray(2)
        NextWordModel.continuations(intArrayOf(1, 2), arrayOf(intArrayOf(3, 4, 6), intArrayOf(5, 4, 6)), 32, runner, cache, again)
        same(again.toList(), listOf(2, 4), "Asked again with one more word, only the new windows run")
        val fresh = NextWordModel.continuations(intArrayOf(1, 2), arrayOf(intArrayOf(3, 4), intArrayOf(5, 4)), 32, runner,
            NextWordModel.RunCache(4), IntArray(2))
        same(first.toList(), fresh.toList(), "Kept runs give the same sums")
        val small = NextWordModel.RunCache(2)
        NextWordModel.continuations(intArrayOf(1), arrayOf(intArrayOf(2, 3, 4, 5)), 32, runner, small, IntArray(2))
        same(small.size(), 2, "The kept runs are bounded")
        val capped = IntArray(2)
        NextWordModel.continuations(intArrayOf(1, 2), arrayOf(intArrayOf(3), intArrayOf(3)), 1, runner, NextWordModel.RunCache(8), capped)
        same(capped.toList(), listOf(1, 1), "A window is the last tokens only, as the model reads them")
    }
}
