package com.titankeys.keyboard

/**
 * The spaces some languages put around marks (#154): French (France) puts a no-break space before ? ! : ; and », and after «,
 * where English puts none. Each input method, or each of its variants, says which marks take one ([InputMethod.Rules.spaceBefore]
 * and [InputMethod.Rules.spaceAfter]): French in France all of them, in Canada only : and the guillemets, in Switzerland as in France (Swiss French style guides).
 *
 * A no-break space keeps the mark on the same line as its word. A space the user typed before such a mark is never taken out,
 * as English's marks do: it becomes the no-break space instead. Addresses, times (10:30) and marks after marks (?!, ...) are
 * left as typed.
 *
 * Nothing here needs Android, so tests/languages checks it on the JVM. The keyboard's Composer asks it as each key types.
 */
object MarkSpacing {
    /** The no-break space, as French word processors and the Imprimerie nationale's rules use it before these marks. */
    const val NO_BREAK = ' '
    /** The narrow no-break space, which some apps already put in: it counts as the space too. */
    private const val NARROW_NO_BREAK = ' '

    /** The marks that take a no-break space [before] them, and [after] them: a language's rules, or its variant's. */
    data class Marks(val before: String, val after: String) {
        companion object {
            val NONE = Marks("", "")
        }
    }

    /** Replace the last [delete] characters before the cursor with [insert], before the key's own text goes in. */
    data class Change(val delete: Int, val insert: String)

    /** What goes in before [mark] is typed after [before], by [marks] (a language's [InputMethod.Rules.spaceBefore]), or null. */
    fun beforeMark(before: String, mark: String, marks: String): Change? {
        if (marks.isEmpty() || mark.length != 1 || mark[0] !in marks) return null
        val last = before.lastOrNull() ?: return null
        return when {
            last == NO_BREAK || last == NARROW_NO_BREAK -> null
            // A space typed there, or one a swipe put in, stays, as the no-break one.
            last == ' ' -> if (before.length >= 2 && before[before.length - 2].isWhitespace()) null else Change(1, NO_BREAK.toString())
            // A mark straight after another, as in ?! or ...?, takes no second space.
            Character.getType(last) == Character.OTHER_PUNCTUATION.toInt() -> null
            // A time or a ratio: 10:30, 3:2.
            last.isDigit() && mark[0] == ':' -> null
            last.isLetterOrDigit() || last in CLOSERS -> if (address(before, mark[0])) null else Change(0, NO_BREAK.toString())
            else -> null
        }
    }

    /** What goes in before a letter typed after [before], by [marks] (a language's [InputMethod.Rules.spaceAfter]), or null. */
    fun afterOpening(before: String, marks: String): Change? {
        if (marks.isEmpty()) return null
        val last = before.lastOrNull() ?: return null
        return when {
            last in marks -> Change(0, NO_BREAK.toString())
            // « then a typed space: the space stays, as the no-break one.
            last == ' ' && before.length >= 2 && before[before.length - 2] in marks -> Change(1, NO_BREAK.toString())
            else -> null
        }
    }

    /** Whether the word before the mark is part of an address, a path or a link's start, where no space belongs. */
    private fun address(before: String, mark: Char): Boolean {
        val token = before.takeLastWhile { !it.isWhitespace() }.lowercase()
        return token.any { it in "@/\\." } || token.startsWith("www") || mark == ':' && token in URL_SCHEMES
    }

    private const val CLOSERS = ")]}\"'’”»"
    /** What comes before a colon in a link, as in http: or mailto:, as Composer's own list. */
    private val URL_SCHEMES = setOf("http", "https", "ftp", "sftp", "file", "mailto", "tel", "sms", "geo", "ssh")
}
