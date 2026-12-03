package com.titankeys.keyboard

import android.text.InputType
import android.view.KeyEvent
import android.view.inputmethod.EditorInfo
import java.io.File

private fun check(condition: Boolean, message: String) {
    if (!condition) throw AssertionError(message)
}

private fun <T> same(actual: T, expected: T, message: String) = check(actual == expected, "$message: expected <$expected>, got <$actual>")

private val emoji = Expansions.readShortcodes(File("android/assets/shortcodes.txt").readLines().asSequence())
private val snippets = mapOf("addr" to "1 Main Street\nSpringfield", "sig" to "Best wishes,\nJason", "Sign" to "Signed")

fun main() {
    shortcodeList()
    snippetsExpandOnSpace()
    shortcodesExpandOnColon()
    codesNeedASpaceBefore()
    stripChoices()
    otherStarts()
    labels()
    savingOntoYourOwn()
    exactApps()
    exactSymbols()
    exactWrappers()
    recentApps()
    stickyBarKeys()
    fieldKinds()
    println("Expansion checks passed")
}

/**
 * Fields with no suggestions (issue 45): the bar, the panel, the keys and the cursor stay, but nothing types words, fixes,
 * adds, expands or learns. Only these kinds change, so a normal text field keeps everything.
 */
private fun fieldKinds() {
    val text = InputType.TYPE_CLASS_TEXT
    val quiet = listOf(
        "password" to Field.of(text or InputType.TYPE_TEXT_VARIATION_PASSWORD, 0),
        "visible password" to Field.of(text or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD, 0),
        "web password" to Field.of(text or InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD, 0),
        "email" to Field.of(text or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, 0),
        "web email" to Field.of(text or InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS, 0),
        "number" to Field.of(InputType.TYPE_CLASS_NUMBER, 0),
        "phone" to Field.of(InputType.TYPE_CLASS_PHONE, 0),
        "date" to Field.of(InputType.TYPE_CLASS_DATETIME, 0),
        "exact typing" to Field.Exact,
    )
    for ((name, field) in quiet) {
        check(!field.suggestions, "$name: no suggestions")
        check(!field.words, "$name: no swipes, taps, delete flick, snippets or shortcodes")
        check(!field.autocorrect && !field.sentenceCapitalisation && !field.fullStops && !field.starters,
            "$name: no fixes, capitals or full stops")
        check(!field.learning, "$name: nothing learned")
    }
    check(Field.Exact.exact && quiet.dropLast(1).none { it.second.exact }, "only exact typing sends every key as a key event")
    val normal = Field.of(text or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES, 0)
    check(normal.words && normal.suggestions && normal.autocorrect && normal.learning && normal.fullStops && normal.sentenceCapitalisation,
        "a normal text field keeps everything")
    val address = Field.of(text or InputType.TYPE_TEXT_VARIATION_URI, 0)
    check(address.words && address.suggestions && !address.autocorrect, "an address bar keeps its suggestions")
    val private = Field.of(text, EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING)
    check(private.words && private.suggestions && !private.learning, "a private field keeps its words but learns nothing")
}

private fun shortcodeList() {
    same(emoji["smile"], "😄", "smile")
    same(emoji["+1"], "👍", "+1")
    same(emoji["thumbsup"], "👍", "thumbsup")
    check(emoji.size > 1500, "the list has most names")
    check(emoji.keys.all { Expansions.validName(it) }, "every name can be typed")
    same(Expansions.readShortcodes(sequenceOf("# note", "", "😀 grinning Grin", "😃 grinning")), mapOf("grinning" to "😀", "grin" to "😀"),
        "the first emoji keeps a name, and names match in any case")
}

private fun snippetsExpandOnSpace() {
    val expansions = Expansions(snippets, ';', emoji)
    same(expansions.snippet("my address is ;addr"), Expansions.Expansion(";addr", "1 Main Street\nSpringfield ", ";addr "),
        "a shortcut becomes its text with the space, and Backspace gives back the shortcut and the space")
    same(expansions.snippet(";addr")?.text, "1 Main Street\nSpringfield ", "at the start of the text")
    same(expansions.snippet("x\n;sig")?.code, ";sig", "after a new line")
    same(expansions.snippet("hi ;ADDR")?.code, ";ADDR", "in any case")
    same(expansions.snippet("hi ;sign")?.text, "Signed ", "a saved shortcut with capitals")
    same(expansions.snippet("hi ;add"), null, "only a whole shortcut")
    same(expansions.snippet("hi ;addrs"), null, "not a longer one")
    same(expansions.snippet("hi ;"), null, "not the start character alone")
    same(expansions.snippet("hi addr"), null, "not without the start character")
    same(Expansions(emptyMap(), ';', emoji).snippet("hi ;addr"), null, "no snippets")
}

private fun shortcodesExpandOnColon() {
    val expansions = Expansions(emptyMap(), ';', emoji)
    same(expansions.shortcode("nice :smile"), Expansions.Expansion(":smile", "😄", ":smile:"),
        "the closing colon puts in the emoji, and Backspace gives back the whole code")
    same(expansions.shortcode(":+1")?.text, "👍", "a name with a plus")
    same(expansions.shortcode("ok :Smile")?.text, "😄", "in any case")
    same(expansions.shortcode("ok :smil"), null, "not a part of a name")
    same(expansions.shortcode("ok :notanemoji"), null, "not an unknown name")
    same(expansions.shortcode("ok :"), null, "not a colon alone")
    same(Expansions(emptyMap(), ';', emptyMap()).shortcode("ok :smile"), null, "shortcodes off")
}

/** Bug hunt #15: adding "addr", or renaming "sig" to "addr", replaced the "addr" you had without a word. */
private fun savingOntoYourOwn() {
    val own = listOf("addr", "sig")
    same(Expansions.taken("addr", null, own), true, "Adding one you already have is refused")
    same(Expansions.taken("ADDR", null, own), true, "In any case")
    same(Expansions.taken("addr", "sig", own), true, "Renaming onto another one you have is refused")
    same(Expansions.taken("addr", "addr", own), false, "Saving the one you're changing, under its own name, goes")
    same(Expansions.taken("Addr", "addr", own), false, "Changing only its case goes")
    same(Expansions.taken("home", "addr", own), false, "Renaming to a free name goes")
    same(Expansions.taken("home", null, own), false, "Adding a new one goes")
}

private fun codesNeedASpaceBefore() {
    val expansions = Expansions(snippets, ';', emoji)
    same(expansions.shortcode("at 12:30"), null, "a time")
    same(expansions.shortcode("see http:smile"), null, "a colon inside a word")
    same(expansions.snippet("a;addr"), null, "a start character inside a word")
    same(expansions.shortcode("(:smile")?.text, "😄", "after an opening bracket")
    same(expansions.snippet("\";addr")?.code, ";addr", "after an opening quote")
    same(expansions.shortcode("ok:smile", freeMark = 2), Expansions.Expansion(":smile", " 😄", " :smile:"),
        "a colon that took the place of a space starts a code, and the space comes back")
    same(expansions.snippet("at;addr", freeMark = 2)?.text, " 1 Main Street\nSpringfield ", "the same for a snippet")
    same(expansions.shortcode("ok:smile", freeMark = 1), null, "only at that place")
    // Bug hunt #14: with "?" or "!" as the start, a sentence's mark that took a space's place was taken as the start, and
    // "coming?" then "omw" lost its "?".
    for (start in listOf('?', '!')) {
        val marked = Expansions(snippets + ("omw" to "on my way") + ("ty" to "thank you"), start, emoji)
        same(marked.snippet("coming${start}omw", freeMark = 6), null, "A sentence's $start then a word is no snippet")
        same(marked.choices("Thanks${start}ty", 3, freeMark = 6), emptyList<Expansions.Choice>(), "Nor is it offered on the bar")
        same(marked.snippet("coming ${start}omw")?.text, "on my way ", "After a space, $start still starts a snippet")
    }
}

private fun stripChoices() {
    val expansions = Expansions(snippets, ';', emoji)
    same(expansions.choices("hi ;", 3).map { it.expansion.code }, listOf(";", ";", ";"), "the start character offers the snippets")
    same(expansions.choices("hi ;si", 3).map { it.label }, listOf("Best wishes, Jason", "Signed"), "snippets that start with the letters")
    same(expansions.choices("hi ;sig", 3).first().label, "Best wishes, Jason", "an exact shortcut first")
    val chosen = expansions.choices("hi ;si", 3).first().expansion
    same(chosen, Expansions.Expansion(";si", "Best wishes,\nJason ", ";si"), "a chosen snippet replaces what was typed, and Backspace gives it back")
    same(expansions.choices("hi ;zz", 3), emptyList<Expansions.Choice>(), "no snippet")
    val faces = expansions.choices("so :smil", 3)
    check(faces.isNotEmpty() && faces.all { it.label == it.expansion.text && it.expansion.code == ":smil" }, "emoji for a part of a name")
    same(expansions.choices("so :smile", 3).first().label, "😄", "an exact name first")
    same(faces.map { it.label }.distinct().size, faces.size, "each emoji once")
    same(expansions.choices("so :s", 3), emptyList<Expansions.Choice>(), "one letter is too few")
    same(expansions.choices("so :)", 3), emptyList<Expansions.Choice>(), "a face of its own")
    same(expansions.choices("at 12:30", 3), emptyList<Expansions.Choice>(), "a time")
    same(Expansions(snippets, ';', emptyMap()).choices("so :smil", 3), emptyList<Expansions.Choice>(), "shortcodes off")
}

private fun otherStarts() {
    val expansions = Expansions(snippets, '/', emoji)
    same(expansions.snippet("go /addr")?.code, "/addr", "another start character")
    same(expansions.snippet("go ;addr"), null, "the old one no longer works")
    same(Expansions(snippets, '\\', emoji).snippet("\\sig")?.code, "\\sig", "a backslash")
    slashTypesAsBefore()
}

/** With / as the start, the default since 2.1, a / that is no shortcut stays plain text: only a saved shortcut after a space expands. */
private fun slashTypesAsBefore() {
    val slash = Expansions(snippets + ("or" to "OR") + ("2" to "two") + ("com" to "COM"), '/', emoji)
    same(slash.snippet("go /addr")?.text, "1 Main Street\nSpringfield ", "a saved shortcut")
    same(slash.snippet("/sig")?.code, "/sig", "at the start of the text")
    same(slash.snippet("this and/or"), null, "and/or, even with a snippet called or")
    same(slash.snippet("see http://x.com"), null, "a link")
    same(slash.snippet("see http:/"), null, "a link's first slash")
    same(slash.snippet("on 1/2"), null, "a date or a fraction, even with a snippet called 2")
    same(slash.snippet("at 12/25/2026"), null, "a full date")
    same(slash.snippet("in /usr"), null, "a path that is no shortcut")
    same(slash.snippet("in /"), null, "a / alone")
    same(slash.snippet("x.com/com"), null, "a path in a link")
    same(slash.snippet("r/android"), null, "a subreddit")
    same(slash.choices("this and/", 3), emptyList<Expansions.Choice>(), "no strip of snippets inside a word")
    same(slash.choices("see http://", 3), emptyList<Expansions.Choice>(), "nor in a link")
    same(slash.choices("in /zz", 3), emptyList<Expansions.Choice>(), "nor for a shortcut that is not saved")
    same(slash.choices("go /", 3).size, 3, "a / after a space offers the snippets")
}

private fun labels() {
    same(Expansions.label("  short  "), "short", "a short text")
    same(Expansions.label("a\nb\tc"), "a b c", "on one line")
    same(Expansions.label("a".repeat(40)).length, 24, "a long text is cut")
    check(Expansions.label("a".repeat(40)).endsWith("…"), "with a mark")
    check(Expansions.validName("addr") && Expansions.validName("e-mail_2+"), "valid shortcuts")
    check(!Expansions.validName("") && !Expansions.validName("my addr") && !Expansions.validName(";addr")
        && !Expansions.validName("a".repeat(41)), "shortcuts that are not valid")
}

private fun exactApps() {
    val apps = setOf("com.termux", "com.anydesk.anydeskandroid")
    check(ExactTyping.applies("com.termux", apps), "Termux")
    // AnyDesk's session view reports no type and no options, the same as a window with no field (phone read, issue 45).
    check(ExactTyping.applies("com.anydesk.anydeskandroid", apps), "every start in a listed app, also AnyDesk's session view")
    check(!ExactTyping.applies("com.android.chrome", apps), "an app that is not listed")
    val defaults = ExactTyping.DEFAULT_APPS
    for (app in listOf("com.termux", "org.connectbot", "com.server.auditor.ssh.client", "com.anydesk.anydeskandroid",
            "com.teamviewer.teamviewer.market.mobile", "com.microsoft.rdc.androidx", "com.google.chromeremotedesktop",
            "com.carriez.flutter_hbb", "com.realvnc.viewer.android", "com.iiordanov.freebVNC", "com.iiordanov.freeaRDP",
            "com.limelight", "tv.parsec.client"))
        check(app in defaults, "$app is on the list at first")
    check(defaults.all { Regex("[a-zA-Z][a-zA-Z0-9_]*(\\.[a-zA-Z][a-zA-Z0-9_]*)+").matches(it) }, "every default is a package name")
    check("com.sonelli.juicessh" !in defaults, "JuiceSSH has no Play listing to check its name, so it is left out")
    check(!ExactTyping.applies(null, apps), "no app")
}

private fun exactSymbols() {
    val q = 'q'.code
    val hash = '#'.code
    same(ExactTyping.symbol(KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON, hash, q), "#", "Alt and a letter type its symbol")
    same(ExactTyping.symbol(0, q, q), null, "a letter goes as a key")
    same(ExactTyping.symbol(KeyEvent.META_SHIFT_ON, 'Q'.code, 'Q'.code), null, "Shift and a letter go as a key")
    same(ExactTyping.symbol(KeyEvent.META_ALT_ON or KeyEvent.META_CTRL_ON, hash, q), null, "Ctrl and Alt make a shortcut")
    same(ExactTyping.symbol(KeyEvent.META_ALT_ON, '\t'.code, '\t'.code), null, "Alt and Tab stay a shortcut")
    same(ExactTyping.symbol(KeyEvent.META_ALT_ON, 0, 0), null, "Alt and a key with no character")
    same(ExactTyping.symbol(KeyEvent.META_ALT_ON, q, q), null, "a key with no symbol stays a key")
}

private fun exactWrappers() {
    same(ExactTyping.wrappers(0), emptyList<Int>(), "a plain key")
    same(ExactTyping.wrappers(KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON), listOf(KeyEvent.KEYCODE_SHIFT_LEFT),
        "Shift goes as its own key too, for a remote desktop")
    same(ExactTyping.wrappers(KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON), listOf(KeyEvent.KEYCODE_CTRL_LEFT), "Ctrl")
    same(ExactTyping.wrappers(KeyEvent.META_SHIFT_ON or KeyEvent.META_CTRL_ON or KeyEvent.META_ALT_ON),
        listOf(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_ALT_LEFT), "Shift, Ctrl and Alt, in that order")
}

private fun recentApps() {
    same(ExactTyping.recentApps(listOf("a", "b"), "b"), listOf("b", "a"), "an app moves to the front")
    same(ExactTyping.recentApps((1..12).map { "$it" }, "new").size, ExactTyping.MAX_RECENT_APPS, "the list stays short")
}

/** Exact typing's bar: a tap is for the next key, a long press locks, a tap lets go, and a key uses up what was on once. */
private fun stickyBarKeys() {
    val sticky = ExactTyping.Sticky()
    same(sticky.any, false, "Nothing on at first")
    sticky.tap(ExactTyping.BarKey.Ctrl)
    same(sticky.level(ExactTyping.BarKey.Ctrl), ExactTyping.Level.Once, "A tap turns Ctrl on for the next key")
    check(sticky.meta and KeyEvent.META_CTRL_ON != 0, "Its meta goes on the key")
    sticky.used()
    same(sticky.any, false, "The key uses it up")
    same(sticky.lock(ExactTyping.BarKey.Alt), true, "A long press locks Alt")
    same(sticky.lock(ExactTyping.BarKey.Alt), false, "Locking it again is no new lock")
    sticky.tap(ExactTyping.BarKey.Shift)
    sticky.used()
    same(sticky.level(ExactTyping.BarKey.Alt), ExactTyping.Level.Locked, "A lock stays after a key")
    same(sticky.level(ExactTyping.BarKey.Shift), ExactTyping.Level.Off, "while Shift on once is used up")
    sticky.tap(ExactTyping.BarKey.Alt)
    same(sticky.level(ExactTyping.BarKey.Alt), ExactTyping.Level.Off, "A tap lets a lock go")
    exactMetaStates()
    // UAT, 2026-11-11: the bar showed above the strip in the guide's normal field.
    for (allowed in listOf(true, false)) for (panel in listOf(true, false))
        same(ExactTyping.barShown(editing = true, exact = false, barAllowed = allowed, panelOpen = panel), false,
            "A field without exact typing never shows the exact bar")
    same(ExactTyping.barShown(editing = true, exact = true, barAllowed = true, panelOpen = false), true, "An exact field shows it")
    same(ExactTyping.barShown(editing = true, exact = true, barAllowed = false, panelOpen = false), false, "The hide-bar setting hides it")
    same(ExactTyping.barShown(editing = true, exact = true, barAllowed = true, panelOpen = true), false, "The Sym panel takes its place")
    same(ExactTyping.barShown(editing = false, exact = true, barAllowed = true, panelOpen = false), false, "No field, no bar")
    // #176: the strip's one see-through px under the bar let the app show along the bottom edge.
    same(ExactTyping.underBar(true, 0xFF000000.toInt()), 0xFF000000.toInt(), "Under exact typing's bar, the keyboard is the bar's black")
    same(ExactTyping.underBar(false, 0xFF000000.toInt()), 0, "Without it, the keyboard stays see-through")
}

/** Physical modifiers, a held Ctrl and the bar's chips add up, and with Alt sending Alt, a letter with Alt is no symbol. */
private fun exactMetaStates() {
    val shift = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    val alt = KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON
    val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
    same(ExactTyping.meta(shift, false, 0), shift, "A physical Shift alone")
    same(ExactTyping.meta(shift, false, alt), shift or alt, "A physical Shift and the bar's Alt")
    same(ExactTyping.meta(0, true, 0), ctrl, "A held Ctrl, such as fn")
    same(ExactTyping.meta(shift or alt, false, ctrl), shift or alt or ctrl, "Shift and Alt on the keys, Ctrl on the bar")
    val esc = ExactTyping.plan(KeyEvent.KEYCODE_ESCAPE, 0, shift or alt) { 0 }
    same(esc.events.map { it.down to it.code }, listOf(true to KeyEvent.KEYCODE_SHIFT_LEFT, true to KeyEvent.KEYCODE_ALT_LEFT,
        true to KeyEvent.KEYCODE_ESCAPE, false to KeyEvent.KEYCODE_ESCAPE, false to KeyEvent.KEYCODE_ALT_LEFT, false to KeyEvent.KEYCODE_SHIFT_LEFT),
        "Shift and Alt, then the bar's Esc: Shift + Alt + Esc")
    check(esc.events.all { it.meta == shift or alt }, "with Shift and Alt in each event's meta state")
    val symbol = { meta: Int -> if (meta and KeyEvent.META_ALT_MASK != 0) '#'.code else 'q'.code }
    same(ExactTyping.plan(KeyEvent.KEYCODE_Q, 0, alt, charFor = symbol).text, "#", "With the setting off, Alt and a letter type its symbol")
    val realAlt = ExactTyping.plan(KeyEvent.KEYCODE_Q, 0, alt, altSymbols = false, charFor = symbol)
    same(realAlt.text, null, "With Alt sending Alt, Alt and a letter are no symbol")
    same(realAlt.events.map { it.code }, listOf(KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_Q, KeyEvent.KEYCODE_ALT_LEFT),
        "but Alt + Q, with Alt's own key around it")
    check(realAlt.events.all { it.meta == alt }, "In a terminal, Alt stays in the letter's meta state: Termux reads it there")
    exactRemote(alt, shift, ctrl, symbol)
}

/** #176: a remote desktop turns the letter's meta state into a character, so there the letter goes without Alt, and Alt's key around it. */
private fun exactRemote(alt: Int, shift: Int, ctrl: Int, symbol: (Int) -> Int) {
    check(ExactTyping.remote("com.anydesk.anydeskandroid") && ExactTyping.remote("tv.parsec.client"), "AnyDesk and Parsec are remote")
    check(!ExactTyping.remote("com.termux") && !ExactTyping.remote("org.connectbot") && !ExactTyping.remote("com.server.auditor.ssh.client"),
        "terminals are not")
    check(!ExactTyping.remote(null) && !ExactTyping.remote("com.example.editor"), "nor an app the user added")
    check(ExactTyping.REMOTE_APPS.all { it in ExactTyping.DEFAULT_APPS }, "every remote app is on the default list")
    val remote = ExactTyping.plan(KeyEvent.KEYCODE_B, 0, alt, altSymbols = false, altOnKey = false, charFor = symbol)
    same(remote.text, null, "Alt + B in AnyDesk is no symbol")
    same(remote.events.map { it.down to it.code }, listOf(true to KeyEvent.KEYCODE_ALT_LEFT, true to KeyEvent.KEYCODE_B,
        false to KeyEvent.KEYCODE_B, false to KeyEvent.KEYCODE_ALT_LEFT), "Alt's key goes down around B")
    same(remote.events.map { it.meta }, listOf(alt, 0, 0, alt), "and B itself carries no Alt, so AnyDesk sees b, not !")
    val shifted = ExactTyping.plan(KeyEvent.KEYCODE_B, 0, alt or shift, altSymbols = false, altOnKey = false, charFor = symbol)
    same(shifted.events.filter { it.code == KeyEvent.KEYCODE_B }.map { it.meta }, listOf(shift, shift), "Shift stays on the letter: it types B as a PC does")
    val ctrlAlt = ExactTyping.plan(KeyEvent.KEYCODE_B, 0, alt or ctrl, altSymbols = false, altOnKey = false, charFor = symbol)
    same(ctrlAlt.events.filter { it.code == KeyEvent.KEYCODE_B }.map { it.meta }, listOf(ctrl, ctrl), "Ctrl + Alt + B: B carries Ctrl only")
    val tab = ExactTyping.plan(KeyEvent.KEYCODE_TAB, 0, alt, altSymbols = false, altOnKey = false) { 0 }
    check(tab.events.all { it.meta == alt }, "a key that Alt gives no character keeps Alt, as Alt + Tab did")
    val plain = ExactTyping.plan(KeyEvent.KEYCODE_B, 0, 0, altSymbols = false, altOnKey = false, charFor = symbol)
    same(plain.events.map { it.code to it.meta }, listOf(KeyEvent.KEYCODE_B to 0, KeyEvent.KEYCODE_B to 0), "B alone is unchanged")
    // Exact typing has its own hold time (owner, 2026-12-02), Quick by default, in place of the cap at Quick (#176).
    same(ExactTyping.DEFAULT_HOLD_MILLIS, 250, "Quick by default")
    same(ExactTyping.holdMillis(400, 250, exact = true), 250, "exact typing takes its own")
    same(ExactTyping.holdMillis(400, 600, exact = true), 600, "also when it is longer than Hold for symbols")
    same(ExactTyping.holdMillis(600, 250, exact = false), 600, "other fields keep Hold for symbols")
    longPressLocks()
    // A panel key locked down: its presses go now and its releases at the tap, Shift around the key (#176).
    val bang = listOf(ExactTyping.Event(true, KeyEvent.KEYCODE_SHIFT_LEFT, 0), ExactTyping.Event(true, KeyEvent.KEYCODE_1, 1),
        ExactTyping.Event(false, KeyEvent.KEYCODE_1, 1), ExactTyping.Event(false, KeyEvent.KEYCODE_SHIFT_LEFT, 0))
    val (downs, ups) = ExactTyping.holdSplit(bang)
    same(downs.map { it.code }, listOf(KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_1), "Shift, then the key, go down")
    same(ups.map { it.code }, listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_SHIFT_LEFT), "and come up the other way round")
    // The Sym panel covers an exact typing app rather than resize it (#176).
    same(ExactTyping.insetTop(1500, exact = true, panelOpen = true, closedTop = 2200), 2200, "a panel in exact typing: the app keeps its size")
    same(ExactTyping.insetTop(1500, exact = false, panelOpen = true, closedTop = 2200), 1500, "other apps make room for the panel")
    same(ExactTyping.insetTop(2200, exact = true, panelOpen = false, closedTop = 2200), 2200, "no panel: the keyboard's own top")
    same(ExactTyping.insetTop(1500, exact = true, panelOpen = true, closedTop = null), 1500, "no top known yet: the keyboard's own")
    same(ExactTyping.insetTop(1500, exact = true, panelOpen = true, closedTop = 1000), 1500, "never above the keyboard itself")
    // With exact typing's bar laid out, the app's top is the bar's, whatever the keyboard does over it (owner, 2026-12-02: AnyDesk
    // still washed out as the panel opened and closed).
    for (open in listOf(false, true)) for (top in listOf(1500, 1900, 2200, 2400))
        same(ExactTyping.insetTop(top, exact = true, panelOpen = open, closedTop = 2400, barTop = 2200), 2200,
            "keyboard's top $top, panel ${if (open) "open" else "closed"}: the app's top stays at the bar's")
    same(ExactTyping.insetTop(1500, exact = false, panelOpen = false, closedTop = 2200, barTop = 2200), 1500, "other apps follow the keyboard")
    // Exact typing's own panel makes the keyboard taller, and the app makes room for it (owner, 2026-12-02).
    same(ExactTyping.insetTop(1700, exact = true, panelOpen = true, closedTop = 2200, barTop = 2200, exactPanelOpen = true), 1700,
        "exact typing's panel open: the app's top is the keyboard's")
    same(ExactTyping.insetTop(2200, exact = true, panelOpen = false, closedTop = 2200, barTop = 2200, exactPanelOpen = false), 2200,
        "closed again: the bar's")
}

/** In exact typing, a long press of Shift, Alt or Ctrl alone locks it; a chord, a short press or the unlocking press doesn't. */
private fun longPressLocks() {
    val hold = ExactTyping.DEFAULT_HOLD_MILLIS
    val shift = KeyEvent.KEYCODE_SHIFT_LEFT
    val Arm = ExactTyping.LongLock.Down.Arm
    val Unlock = ExactTyping.LongLock.Down.Unlock
    val Nothing = ExactTyping.LongLock.Down.Nothing
    val sticky = ExactTyping.Sticky()
    val lock = ExactTyping.LongLock()
    val locked = { key: ExactTyping.BarKey -> sticky.level(key) == ExactTyping.Level.Locked }
    // It locks the moment the hold time passes, with the key still down: not at the lift (owner, 2026-12-02).
    same(lock.down(shift, 1_000, 0, locked), Arm, "Shift alone: its hold time starts")
    same(lock.fire(shift, 1_000L + hold - 1, hold), null, "not before the hold time")
    same(lock.fire(shift, 1_000L + hold, hold), ExactTyping.BarKey.Shift, "Shift still down at the hold time: it locks now")
    sticky.lock(ExactTyping.BarKey.Shift)
    same(lock.fire(shift, 1_000L + hold + 50, hold), null, "once per press")
    lock.up(shift)
    same(sticky.level(ExactTyping.BarKey.Shift), ExactTyping.Level.Locked, "the lift leaves it locked")
    // End to end: the locked Shift really goes out with every key after it, Shift held around each, no Caps Lock.
    val shiftOn = KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON
    for (code in listOf(KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_B, KeyEvent.KEYCODE_TAB)) {
        same(lock.down(code, 2_000, 0, locked), Nothing, "key $code is no modifier")
        val meta = ExactTyping.meta(0, false, sticky.meta)
        val plan = ExactTyping.plan(code, 0, meta) { 0 }
        same(plan.events.map { it.code }, listOf(KeyEvent.KEYCODE_SHIFT_LEFT, code, code, KeyEvent.KEYCODE_SHIFT_LEFT),
            "key $code goes with Shift down around it")
        check(plan.events.all { it.meta and shiftOn == shiftOn }, "and Shift in every event's meta")
        lock.up(code)
        sticky.used()
        same(sticky.level(ExactTyping.BarKey.Shift), ExactTyping.Level.Locked, "another key doesn't let it go")
    }
    same(ExactTyping.meta(KeyEvent.META_SHIFT_ON or KeyEvent.META_CAPS_LOCK_ON, false, 0) and KeyEvent.META_CAPS_LOCK_ON, 0,
        "no Caps Lock in exact typing: with Shift it turned letters lowercase")
    // Another modifier's press doesn't let it go either: only Shift's own.
    same(lock.down(KeyEvent.KEYCODE_ALT_LEFT, 3_000, 0, locked), Arm, "Alt alone arms its own lock")
    lock.up(KeyEvent.KEYCODE_ALT_LEFT)
    same(sticky.level(ExactTyping.BarKey.Shift), ExactTyping.Level.Locked, "Shift stays locked through Alt")
    same(lock.down(shift, 4_000, 0, locked), Unlock, "the next press of Shift lets it go")
    sticky.tap(ExactTyping.BarKey.Shift)
    same(sticky.level(ExactTyping.BarKey.Shift), ExactTyping.Level.Off, "and it's off")
    same(lock.fire(shift, 4_000L + 2 * hold, hold), null, "that press doesn't lock it again, however long")
    lock.up(shift)
    // A chord never locks.
    same(lock.down(shift, 5_000, 0, locked), Arm, "Shift down")
    lock.down(KeyEvent.KEYCODE_A, 5_100, 0, locked)
    same(lock.fire(shift, 5_000L + hold, hold), null, "Shift held for a capital is a chord")
    lock.up(KeyEvent.KEYCODE_A)
    lock.up(shift)
    same(lock.down(shift, 6_000, 0, locked), Arm, "Shift down")
    same(lock.down(shift, 6_100, 1, locked), Nothing, "its own repeats")
    same(lock.fire(shift, 6_000L + hold, hold), ExactTyping.BarKey.Shift, "don't make it a chord")
    lock.up(shift)
    same(lock.fire(shift, 9_000, hold), null, "after the lift, nothing fires")
    lock.down(KeyEvent.KEYCODE_CTRL_LEFT, 7_000, 0, locked)
    same(lock.down(KeyEvent.KEYCODE_SHIFT_RIGHT, 7_100, 0, locked), Nothing, "a modifier pressed during another is a chord")
    same(lock.fire(KeyEvent.KEYCODE_CTRL_LEFT, 8_000, hold), null, "and so is the first")
    lock.up(KeyEvent.KEYCODE_SHIFT_RIGHT)
    lock.up(KeyEvent.KEYCODE_CTRL_LEFT)
    for ((code, key) in listOf(KeyEvent.KEYCODE_ALT_LEFT to ExactTyping.BarKey.Alt, KeyEvent.KEYCODE_CTRL_LEFT to ExactTyping.BarKey.Ctrl,
            KeyEvent.KEYCODE_FUNCTION to ExactTyping.BarKey.Ctrl, KeyEvent.KEYCODE_SHIFT_RIGHT to ExactTyping.BarKey.Shift)) {
        lock.down(code, 10_000, 0) { false }
        same(lock.fire(code, 10_000L + 600, 600), key, "key $code held alone locks $key, at exact typing's own hold time")
        lock.up(code)
    }
    // A lock that fired, then a key during the same press: it was a chord after all, so the lock goes back (code review,
    // 2026-12-02: fn held 250 ms before C locked Ctrl, and later typing sent Ctrl + L).
    val fn = KeyEvent.KEYCODE_FUNCTION
    val chords = ExactTyping.Sticky()
    val chordLock = ExactTyping.LongLock()
    chordLock.down(fn, 20_000, 0) { false }
    same(chordLock.fire(fn, 20_000L + hold, hold, chords.level(ExactTyping.BarKey.Ctrl)), ExactTyping.BarKey.Ctrl, "fn alone past the hold time locks")
    chords.lock(ExactTyping.BarKey.Ctrl)
    same(chordLock.takeUndone(), null, "nothing to take back yet")
    chordLock.down(KeyEvent.KEYCODE_C, 20_400, 0) { chords.level(it) == ExactTyping.Level.Locked }
    val undone = chordLock.takeUndone()
    same(undone, ExactTyping.BarKey.Ctrl to ExactTyping.Level.Off, "C during the same press takes the lock back, to Off")
    undone?.let { (key, level) -> chords.set(key, level) }
    same(chords.level(ExactTyping.BarKey.Ctrl), ExactTyping.Level.Off, "Ctrl isn't locked")
    same(chordLock.takeUndone(), null, "only once")
    chordLock.up(KeyEvent.KEYCODE_C)
    chordLock.up(fn)
    check(ExactTyping.meta(0, false, chords.meta) and KeyEvent.META_CTRL_ON == 0, "a later L goes without Ctrl")
    // A chip on once before the press goes back to once.
    val once = ExactTyping.Sticky()
    once.tap(ExactTyping.BarKey.Shift)
    chordLock.down(KeyEvent.KEYCODE_SHIFT_LEFT, 30_000, 0) { false }
    chordLock.fire(KeyEvent.KEYCODE_SHIFT_LEFT, 30_000L + hold, hold, once.level(ExactTyping.BarKey.Shift))
    chordLock.down(KeyEvent.KEYCODE_A, 30_500, 0) { false }
    same(chordLock.takeUndone(), ExactTyping.BarKey.Shift to ExactTyping.Level.Once, "back to the level it had")
    // A key after the lift leaves the lock alone.
    chordLock.clear()
    chordLock.down(fn, 40_000, 0) { false }
    chordLock.fire(fn, 40_000L + hold, hold)
    chordLock.up(fn)
    chordLock.down(KeyEvent.KEYCODE_C, 40_600, 0) { false }
    same(chordLock.takeUndone(), null, "a key after the lift keeps the lock")
    // A locked Ctrl goes with keys too, as fn + C sends Ctrl + C.
    val ctrls = ExactTyping.Sticky()
    ctrls.lock(ExactTyping.BarKey.Ctrl)
    val c = ExactTyping.plan(KeyEvent.KEYCODE_C, 0, ExactTyping.meta(0, false, ctrls.meta)) { 0 }
    check(c.events.filter { it.code == KeyEvent.KEYCODE_C }.all { it.meta and KeyEvent.META_CTRL_ON != 0 }, "a locked Ctrl goes with C")
}
