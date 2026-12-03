package com.titankeys.keyboard

import android.content.Context
import android.view.KeyEvent

/**
 * Exact typing (issue 45), for terminals, remote desktops and code editors, where text must reach the app as it was typed.
 * In the apps on the list, TitanKeys fixes nothing, adds no capital letters or full stops, shows no suggestions and learns
 * nothing. Each key goes to the app as a key event, with Shift, Alt and Ctrl on it, also fn when it counts as Ctrl.
 *
 * Only a symbol that Alt types goes as text. The phone prints its symbols on the letters, and an app such as a terminal reads
 * Alt with a letter as a shortcut, so the symbol would not arrive any other way. Alt with a key that has no symbol, such as Tab,
 * stays a shortcut.
 *
 * Views that are no text field, such as Termux's terminal, report no class of text. AnyDesk's session view reports no type and
 * no options at all, the same as a window with no field, so in a listed app every start counts. Outside the list such views
 * keep what they had before: the keys go to the app untouched, with no words.
 *
 * The decisions are here, apart from Android, so tests can reach them. The keyboard sends the keys.
 */
object ExactTyping {
    /**
     * The apps on the list until the user changes it: terminals, remote desktops and game streaming, where every key must reach
     * the app or the computer behind it as it is. Each package name was checked on its Google Play listing, and RustDesk's,
     * which has none, in the project's own code and on F-Droid (2026-11-10). The user can remove any of them.
     */
    val DEFAULT_APPS: Set<String> = linkedSetOf(
        // Terminals and SSH: Termux, ConnectBot, Termius.
        "com.termux", "org.connectbot", "com.server.auditor.ssh.client",
        // Remote desktops: AnyDesk, TeamViewer, Windows App (Microsoft's Remote Desktop), Chrome Remote Desktop, RustDesk,
        // RealVNC Viewer, bVNC and aRDP in their free and Pro versions.
        "com.anydesk.anydeskandroid", "com.teamviewer.teamviewer.market.mobile", "com.microsoft.rdc.androidx",
        "com.google.chromeremotedesktop", "com.carriez.flutter_hbb", "com.realvnc.viewer.android",
        "com.iiordanov.freebVNC", "com.iiordanov.bVNC", "com.iiordanov.freeaRDP", "com.iiordanov.aRDP",
        // Game streaming: Moonlight, Parsec.
        "com.limelight", "tv.parsec.client",
    )

    /**
     * The remote desktops and game streaming apps on [DEFAULT_APPS]. They turn a key event into a character with its meta state
     * and the phone's own key map, so a letter sent with Alt in its meta state reached the computer as the symbol printed on it:
     * Alt + B in AnyDesk came out as Alt + Shift + 1, "!" (#176). They follow Alt's own key instead. A terminal reads Alt from
     * the meta state, so the other apps keep it there.
     */
    val REMOTE_APPS: Set<String> = setOf(
        "com.anydesk.anydeskandroid", "com.teamviewer.teamviewer.market.mobile", "com.microsoft.rdc.androidx",
        "com.google.chromeremotedesktop", "com.carriez.flutter_hbb", "com.realvnc.viewer.android",
        "com.iiordanov.freebVNC", "com.iiordanov.bVNC", "com.iiordanov.freeaRDP", "com.iiordanov.aRDP",
        "com.limelight", "tv.parsec.client",
    )

    /** Whether [packageName] is a remote desktop or game streaming app: see [REMOTE_APPS]. */
    fun remote(packageName: String?) = packageName != null && packageName in REMOTE_APPS

    /**
     * Exact typing's own hold time (owner, 2026-12-02): how long a letter is held for its symbol there, and how long Shift, Alt or
     * Ctrl is held alone to lock it ([LongLock]). Quick by default, as typing there is fast; Settings' presets and range, as for
     * Hold for symbols (HoldEngine.clamp).
     */
    const val DEFAULT_HOLD_MILLIS = 250
    const val MIN_HOLD_MILLIS = 200
    const val MAX_HOLD_MILLIS = 1000

    /** How long a letter is held for its symbol: Settings' Hold for symbols, or in exact typing its own ([exactHold]). */
    fun holdMillis(setting: Int, exactSetting: Int, exact: Boolean) = if (exact) exactSetting else setting

    private const val HOLD = "exact_hold_ms"

    fun exactHold(context: Context): Int =
        preferences(context).getInt(HOLD, DEFAULT_HOLD_MILLIS).coerceIn(MIN_HOLD_MILLIS, MAX_HOLD_MILLIS)

    fun exactHold(context: Context, millis: Int) {
        preferences(context).edit().putInt(HOLD, millis.coerceIn(MIN_HOLD_MILLIS, MAX_HOLD_MILLIS)).apply()
    }

    /** Which of the bar's modifiers a phone key is: Shift, Alt, or Ctrl, fn too as it counts as Ctrl. Null for any other key. */
    fun barKeyOf(code: Int): BarKey? = when (code) {
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT -> BarKey.Shift
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT -> BarKey.Alt
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT, KeyEvent.KEYCODE_FUNCTION -> BarKey.Ctrl
        else -> null
    }

    /**
     * In exact typing, a long press of the phone's Shift, Alt or Ctrl (fn as Ctrl) on its own locks it (owner, 2026-12-02): the
     * moment exact typing's hold time ([exactHold]) passes with the key still down, with its haptic and the chip filled. The lock
     * is the bar's own ([Sticky.lock]), so it goes out with every key, and nothing but the next press of that same modifier lets
     * it go; that press does nothing else. A press with any other key pressed during it is a chord, as Shift held for a capital,
     * and locks nothing.
     */
    class LongLock {
        private class Press(val time: Long, var alone: Boolean, var fired: Boolean = false, var before: Level = Level.Off)
        private val presses = HashMap<Int, Press>()
        /** A lock that a chord took back: see [takeUndone]. */
        private var undone: Pair<BarKey, Level>? = null

        /** What a key going down does. */
        enum class Down {
            /** Nothing to do here. */
            Nothing,
            /** A modifier alone: ask [fire] when the hold time has passed. */
            Arm,
            /** The press of a locked modifier: it lets go, and does nothing else. */
            Unlock,
        }

        /** A key went down at [time]. [locked] says whether a modifier is locked now. A modifier's own repeats change nothing. */
        fun down(code: Int, time: Long, repeat: Int, locked: (BarKey) -> Boolean): Down {
            if (repeat > 0 && code in presses) return Down.Nothing
            presses.remove(code)
            // Any other key makes every modifier down now a chord, and a modifier pressed while another is down is one too. A
            // modifier that already locked in this press was held for a chord after all, as fn held a while before C: its lock goes
            // back, or later keys went as Ctrl + L and Ctrl + S (code review, 2026-12-02).
            val alone = presses.isEmpty()
            for ((held, press) in presses) {
                press.alone = false
                if (press.fired) {
                    press.fired = false
                    barKeyOf(held)?.let { undone = it to press.before }
                }
            }
            val key = barKeyOf(code) ?: return Down.Nothing
            if (locked(key)) {
                presses[code] = Press(time, alone = false)
                return Down.Unlock
            }
            presses[code] = Press(time, alone)
            return if (alone) Down.Arm else Down.Nothing
        }

        /**
         * The hold time has passed for [code] at [now]: the modifier to lock, if its key is still down, alone, for [holdMillis] or
         * more, and not locked by this press already. Null otherwise. [before] is the modifier's level now, for [takeUndone].
         */
        fun fire(code: Int, now: Long, holdMillis: Int, before: Level = Level.Off): BarKey? {
            val press = presses[code] ?: return null
            if (!press.alone || press.fired || now - press.time < holdMillis) return null
            press.fired = true
            press.before = before
            return barKeyOf(code)
        }

        /** A lock that a key during the same press took back, with the level it goes back to, once; null if none. */
        fun takeUndone(): Pair<BarKey, Level>? = undone.also { undone = null }

        /** A key let go: its press is over. A lock stays. */
        fun up(code: Int) {
            presses.remove(code)
        }

        /** The field went: the keys down now count for nothing. */
        fun clear() {
            presses.clear()
            undone = null
        }
    }

    /**
     * Where the app's content ends above the keyboard: [top], the keyboard's own top, except in exact typing, where the app
     * never sees the keyboard change: AnyDesk resized its remote screen as the keyboard grew or shrank and turned it white or
     * grey, its view left with no picture to show (#176). There the app's top is [barTop], the top of exact typing's bar, which
     * sits on the screen's bottom edge under any panel and so never moves while the field lasts; the caller keeps the last one it
     * measured for moments the bar isn't laid out. With no bar yet (a hidden bar), a panel open keeps [closedTop], the keyboard's
     * top with no panel, so the panel covers the app rather than resize it.
     *
     * Exact typing's own panel is the exception ([exactPanelOpen]): while it's open the keyboard is taller and the app makes room
     * for it, at [top] (owner, 2026-12-02). The keyboard logs each change of the app's top, so a wash-out can be traced.
     */
    fun insetTop(top: Int, exact: Boolean, panelOpen: Boolean, closedTop: Int?, barTop: Int? = null, exactPanelOpen: Boolean = false): Int = when {
        !exact -> top
        exactPanelOpen -> top
        barTop != null -> barTop
        panelOpen && closedTop != null -> maxOf(top, closedTop)
        else -> top
    }

    private const val APPS = "exact_apps"

    private fun preferences(context: Context) = context.getSharedPreferences("typing_settings", Context.MODE_PRIVATE)

    /** The apps with exact typing. */
    fun apps(context: Context): Set<String> = preferences(context).getStringSet(APPS, null)?.toSet() ?: DEFAULT_APPS

    fun apps(context: Context, apps: Set<String>) {
        preferences(context).edit().putStringSet(APPS, HashSet(apps)).apply()
    }

    /** Whether a field start gets exact typing: any start in an app on the list. */
    fun applies(packageName: String?, apps: Set<String>): Boolean = packageName != null && packageName in apps

    /**
     * The text that a key sends in place of itself: the symbol that Alt types, or null to send the key. [typed] is the key's
     * character with its whole meta state, and [plain] the same without Alt. With Ctrl or Meta, the key is always a shortcut.
     */
    fun symbol(meta: Int, typed: Int, plain: Int): String? {
        if (meta and KeyEvent.META_ALT_MASK == 0 || meta and (KeyEvent.META_CTRL_MASK or KeyEvent.META_META_MASK) != 0) return null
        if (typed <= 0 || typed == plain || !Character.isValidCodePoint(typed) || Character.isISOControl(typed)) return null
        return String(Character.toChars(typed))
    }

    /**
     * The modifier keys that go down before a key and up after it, so that an app that follows the modifier keys themselves,
     * as a remote desktop does, sees the capital or the shortcut too. A text field lets go of a Shift that a key used, so it
     * latches nothing. The phone's own Shift and Alt keys never reach the app: the keyboard keeps them for one key or a lock.
     */
    fun wrappers(meta: Int): List<Int> {
        val keys = ArrayList<Int>(3)
        if (meta and KeyEvent.META_SHIFT_MASK != 0) keys += KeyEvent.KEYCODE_SHIFT_LEFT
        if (meta and KeyEvent.META_CTRL_MASK != 0) keys += KeyEvent.KEYCODE_CTRL_LEFT
        if (meta and KeyEvent.META_ALT_MASK != 0) keys += KeyEvent.KEYCODE_ALT_LEFT
        return keys
    }

    /** One key event to send: a press or a release of [code] with [meta]. */
    data class Event(val down: Boolean, val code: Int, val meta: Int, val repeat: Int = 0)

    /**
     * What one key does: [text] to put in, or else [events] to send. Either way the key uses up a Shift or Alt that was pushed
     * one time, also a shortcut such as Alt and Tab, so that a one-time Alt never stays on for the key after.
     */
    data class Plan(val text: String?, val events: List<Event>)

    /**
     * What a key does in exact typing. [meta] holds the key's own meta state and the Shift and Alt that the keyboard keeps, and
     * [charFor] gives the key's character with a meta state. Shift, Alt and Sym themselves never come here: the keyboard keeps
     * them, so the app sees none of their own presses.
     *
     * With [altOnKey] false, as for [REMOTE_APPS], a key that Alt gives another character goes without Alt in its own meta
     * state, between Alt's own press and release, so the app sees Alt held and the plain letter (#176).
     */
    fun plan(code: Int, repeat: Int, meta: Int, altSymbols: Boolean = true, altOnKey: Boolean = true, charFor: (Int) -> Int): Plan {
        val withoutAlt = meta and KeyEvent.META_ALT_MASK.inv()
        val typed = charFor(meta)
        val plain = charFor(withoutAlt)
        if (altSymbols) symbol(meta, typed, plain)?.let { return Plan(it, emptyList()) }
        val altChanges = meta and KeyEvent.META_ALT_MASK != 0 && typed > 0 && typed != plain
        val keyMeta = if (!altOnKey && altChanges) withoutAlt else meta
        val wrappers = wrappers(meta)
        val events = wrappers.map { Event(true, it, meta) } + Event(true, code, keyMeta, repeat) + Event(false, code, keyMeta) +
            wrappers.asReversed().map { Event(false, it, meta) }
        return Plan(null, events)
    }

    /**
     * A key that a long press on exact typing's panel locks (#176): the presses go now, the releases when a tap lets it go, in the
     * order they come, so a Shift that a symbol needs goes down before its key and up after it.
     */
    fun holdSplit(events: List<Event>): Pair<List<Event>, List<Event>> = events.partition { it.down }

    /** A held letter went to the app as a key, so a Backspace key takes it back before its symbol goes in. */
    val takeBack = listOf(Event(true, KeyEvent.KEYCODE_DEL, 0), Event(false, KeyEvent.KEYCODE_DEL, 0))

    /**
     * The meta state of a key in exact typing: the physical keys' own ([physical]: the key's meta and Shift or Alt kept for one
     * key), a Ctrl that is held, such as fn as Ctrl, and the bar's chips. So a physical Shift and the bar's Esc send Shift + Esc,
     * and the bar's Ctrl with a physical C sends Ctrl + C. Never Caps Lock: a locked Shift goes as Shift held, as Caps Lock with
     * Shift turned a letter back to lowercase, and the lock looked on but typed nothing different (owner, 2026-12-02).
     */
    fun meta(physical: Int, ctrlHeld: Boolean, sticky: Int): Int =
        (physical or sticky or if (ctrlHeld) BarKey.Ctrl.meta else 0) and KeyEvent.META_CAPS_LOCK_ON.inv()

    private const val PREFERENCES = "typing_settings"
    private const val REAL_ALT = "exact_real_alt"

    /**
     * In exact typing apps, the physical Alt sends Alt to the app, not the symbol printed on a key (experimental, on by default).
     * Symbols then come from Sym or from holding a key.
     */
    fun realAlt(context: Context) = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(REAL_ALT, true)

    fun realAlt(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit().putBoolean(REAL_ALT, on).apply()
    }

    /** A modifier on the exact typing bar. [meta] is what it adds to a key. */
    enum class BarKey(val meta: Int) {
        Shift(KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON),
        Alt(KeyEvent.META_ALT_ON or KeyEvent.META_ALT_LEFT_ON),
        Ctrl(KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON),
    }

    enum class Level { Off, Once, Locked }

    /**
     * The exact typing bar's own Shift, Alt, Ctrl and fn: a tap turns one on for the next key, a long press locks it, and a tap
     * on one that is on turns it off. A key uses up the ones that are on once.
     */
    class Sticky {
        private val levels = BarKey.entries.associateWith { Level.Off }.toMutableMap()

        fun level(key: BarKey) = levels.getValue(key)

        /** A tap on [key]'s chip. */
        fun tap(key: BarKey) {
            levels[key] = if (levels.getValue(key) == Level.Off) Level.Once else Level.Off
        }

        /** A long press on [key]'s chip. True if that locked it. */
        fun lock(key: BarKey): Boolean {
            val was = levels.getValue(key)
            levels[key] = Level.Locked
            return was != Level.Locked
        }

        val meta get() = levels.entries.fold(0) { meta, (key, level) -> if (level != Level.Off) meta or key.meta else meta }

        val any get() = levels.values.any { it != Level.Off }

        /** Puts [key] back at [level], as a lock a chord took back was. */
        fun set(key: BarKey, level: Level) {
            levels[key] = level
        }

        /** A key went out with these on: the ones that were on once are off now. */
        fun used() {
            for ((key, level) in levels) if (level == Level.Once) levels[key] = Level.Off
        }

        fun clear() {
            for (key in levels.keys) levels[key] = Level.Off
        }
    }

    /**
     * Whether exact typing's bar shows: only in an exact typing field that the keyboard serves, where the bar may show, with no
     * panel open. Everywhere else it is gone, and the strip shows as usual. In an exact field the strip is a line under it.
     */
    fun barShown(editing: Boolean, exact: Boolean, barAllowed: Boolean, panelOpen: Boolean) =
        editing && exact && barAllowed && !panelOpen

    /**
     * The keyboard's own colour behind the bar: [paper] while exact typing's bar shows, else none. The strip under the bar is
     * one see-through px there (the firmware's touchpad routing keeps it), so the app showed through along the screen's bottom
     * edge and the bar's bottom row of pixels looked missing (owner, #176). Elsewhere the keyboard stays see-through.
     */
    fun underBar(barShown: Boolean, paper: Int) = if (barShown) paper else android.graphics.Color.TRANSPARENT

    /** Puts [packageName] first in the apps where a field started recently, newest first and at most [MAX_RECENT_APPS]. */
    fun recentApps(recent: List<String>, packageName: String): List<String> =
        (listOf(packageName) + recent.filter { it != packageName }).take(MAX_RECENT_APPS)

    /** Apps that Settings offers to add to the list. */
    const val MAX_RECENT_APPS = 12
}
