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
    // The symbol hold is short in exact typing (owner, #176): Settings' Quick, or the setting if it is quicker.
    same(ExactTyping.holdMillis(400, exact = true), ExactTyping.SHORT_HOLD_MILLIS, "Medium becomes Quick in exact typing")
    same(ExactTyping.holdMillis(1000, exact = true), 250, "Slow too")
    same(ExactTyping.holdMillis(200, exact = true), 200, "a quicker setting stays")
    same(ExactTyping.holdMillis(600, exact = false), 600, "other fields keep the setting")
    // The Sym panel covers an exact typing app rather than resize it (#176).
    same(ExactTyping.insetTop(1500, exact = true, panelOpen = true, closedTop = 2200), 2200, "a panel in exact typing: the app keeps its size")
    same(ExactTyping.insetTop(1500, exact = false, panelOpen = true, closedTop = 2200), 1500, "other apps make room for the panel")
    same(ExactTyping.insetTop(2200, exact = true, panelOpen = false, closedTop = 2200), 2200, "no panel: the keyboard's own top")
    same(ExactTyping.insetTop(1500, exact = true, panelOpen = true, closedTop = null), 1500, "no top known yet: the keyboard's own")
    same(ExactTyping.insetTop(1500, exact = true, panelOpen = true, closedTop = 1000), 1500, "never above the keyboard itself")
    exactPanel()
}

/** #176, the owner's final spec: the special keys in a PC's layout, then the symbols; Sym opens on the symbols, a swipe up on the keys. */
private fun exactPanel() {
    val special = ExactKeys.SPECIAL
    val byLabel = special.cells.associateBy { it.label }
    for (n in 1..12) same(byLabel["F$n"]?.let { it.row to it.code }, 0 to KeyEvent.KEYCODE_F1 + n - 1, "F$n on the top row")
    for ((label, code) in listOf("Ins" to KeyEvent.KEYCODE_INSERT, "Del" to KeyEvent.KEYCODE_FORWARD_DEL, "Home" to KeyEvent.KEYCODE_MOVE_HOME,
            "End" to KeyEvent.KEYCODE_MOVE_END, "PgUp" to KeyEvent.KEYCODE_PAGE_UP, "PgDn" to KeyEvent.KEYCODE_PAGE_DOWN,
            "←" to KeyEvent.KEYCODE_DPAD_LEFT, "↑" to KeyEvent.KEYCODE_DPAD_UP, "↓" to KeyEvent.KEYCODE_DPAD_DOWN, "→" to KeyEvent.KEYCODE_DPAD_RIGHT))
        same(byLabel[label]?.code, code, "$label is on the special keys")
    for ((over, under) in listOf("Ins" to "Del", "Home" to "End", "PgUp" to "PgDn", "↑" to "↓")) {
        val top = byLabel.getValue(over)
        val bottom = byLabel.getValue(under)
        check(top.row + 1 == bottom.row && top.column == bottom.column && top.span == bottom.span, "$over over $under, as on a PC")
    }
    val down = byLabel.getValue("↓")
    check(byLabel.getValue("←").let { it.row == down.row && it.column + it.span == down.column } &&
        byLabel.getValue("→").let { it.row == down.row && down.column + down.span == it.column }, "the arrows are an inverted T")
    val taken = HashSet<Pair<Int, Int>>()
    for (cell in special.cells) for (column in cell.column until cell.column + cell.span) {
        check(cell.row in 0 until ExactKeys.ROWS && column in 0 until special.columns, "${cell.label} is inside the page")
        check(taken.add(cell.row to column), "${cell.label} overlaps no other key")
    }
    // A tap finds the key under it, across its whole width, and nothing in a gap.
    same(ExactKeys.cellAt(special, 0f, 1200f, 0)?.label, "F1", "the left edge of the top row")
    same(ExactKeys.cellAt(special, 1199f, 1200f, 0)?.label, "F12", "its right edge")
    same(ExactKeys.cellAt(special, 850f, 1200f, 1)?.label, "↑", "↑ over ↓")
    same(ExactKeys.cellAt(special, 650f, 1200f, 1), null, "the gap beside ↑")
    same(ExactKeys.cellAt(special, 1200f, 1200f, 0), null, "past the edge")
    // The symbols: ten to a row, three rows to a page, a group on as many pages as it needs.
    val symbols = (1..45).map { "s$it" }
    same(ExactKeys.symbolPages(45), 2, "45 symbols take two pages")
    same(ExactKeys.symbolPages(0), 1, "an empty group still shows one page")
    same(ExactKeys.symbolPage(symbols, 0).cells.size, 30, "a full page")
    same(ExactKeys.symbolPage(symbols, 1).cells.map { it.text }, symbols.drop(30), "the rest on the next")
    same(ExactKeys.symbolPage(symbols, 0).cells[12].let { Triple(it.row, it.column, it.text) }, Triple(1, 2, "s13"), "in rows of ten")
    // Swipes on the screen.
    same(ExactKeys.swipe(-100f, 10f, 50f), ExactKeys.Swipe.Left, "left")
    same(ExactKeys.swipe(10f, -100f, 50f), ExactKeys.Swipe.Up, "up")
    same(ExactKeys.swipe(10f, 100f, 50f), ExactKeys.Swipe.Down, "down")
    same(ExactKeys.swipe(30f, -30f, 50f), ExactKeys.Swipe.None, "too short")
    // Sym opens on the symbols, a swipe up on the special keys; sideways switches, up and down turn a group's pages.
    val state = ExactKeys.State(listOf(symbols, listOf("€", "£")))
    state.open(symbols = true)
    check(state.symbols && state.group == 0 && state.sub == 0, "Sym opens on the symbols' first page")
    same(state.swipe(ExactKeys.Swipe.Up), true, "up turns to the group's next page")
    same(state.swipe(ExactKeys.Swipe.Up), false, "not past its last")
    same(state.swipe(ExactKeys.Swipe.Down), true, "down turns back")
    same(state.swipe(ExactKeys.Swipe.Left), false, "left on the symbols, the last page, does nothing")
    same(state.pickGroup(1), true, "a group's mark opens it")
    same(state.page.cells.map { it.label }, listOf("€", "£"), "with its symbols")
    same(state.swipe(ExactKeys.Swipe.Right), true, "right goes to the special keys")
    same(state.page, ExactKeys.SPECIAL, "which show")
    same(state.swipe(ExactKeys.Swipe.Up), false, "up on the special keys does nothing")
    same(state.swipe(ExactKeys.Swipe.Left), true, "left goes back to the symbols")
    same(state.group to state.sub, 0 to 0, "at their first page")
    state.open(symbols = false)
    same(state.page, ExactKeys.SPECIAL, "a swipe up on the bar opens on the special keys")
    val none = ExactKeys.State(emptyList())
    none.open(symbols = true)
    same(none.page, ExactKeys.SPECIAL, "with no symbols the special keys show")
    same(none.swipe(ExactKeys.Swipe.Left), false, "and there's nothing to swipe to")
}
