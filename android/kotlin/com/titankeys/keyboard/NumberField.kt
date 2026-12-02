package com.titankeys.keyboard

import android.text.InputType
import android.view.KeyEvent

/**
 * A field that only takes numbers (#165): a number, phone, or date and time field. There a letter key types what Alt + key types,
 * its number, as on Pastiera: the letter would only flash and vanish, and a hold had nothing left to swap. Alt + key still types
 * the number, so muscle memory never breaks. A key whose Alt character the field can't take types nothing. The bar shows a Num
 * chip, and a finger resting on a key shows what it types there ([ModifierBar]).
 *
 * Only the field's class decides, never a guess. A text field stays a text field, also one where an app or a page only wants
 * digits (a spreadsheet's cell, a code box): it can take other characters, so its keys type letters (owner, 2026-12-01: "Only
 * change to num mode if numbers are the only possible input").
 *
 * The decisions are here, apart from Android, so tests can reach them. The keyboard types the text.
 */
class NumberField private constructor(private val inputType: Int) {
    private val kind get() = inputType and InputType.TYPE_MASK_CLASS

    /** Whether the field can take [character]: digits always, and the marks that the field's own kind of number uses. */
    fun takes(character: Int): Boolean {
        if (character in '0'.code..'9'.code) return true
        return when (kind) {
            InputType.TYPE_CLASS_NUMBER -> when (character) {
                '.'.code -> inputType and InputType.TYPE_NUMBER_FLAG_DECIMAL != 0
                '-'.code -> inputType and InputType.TYPE_NUMBER_FLAG_SIGNED != 0
                else -> false
            }
            InputType.TYPE_CLASS_PHONE -> character.toChar() in PHONE_MARKS
            InputType.TYPE_CLASS_DATETIME -> character.toChar() in DATE_MARKS
            else -> false
        }
    }

    /** What a letter key types here, given [alt], the character it types with Alt: that character if the field takes it, or null. */
    fun typed(alt: Int): String? = if (alt > 0 && Character.isValidCodePoint(alt) && takes(alt)) String(Character.toChars(alt)) else null

    companion object {
        /** What phone fields take besides digits, as Android's own phone fields do. */
        private const val PHONE_MARKS = "+*#()-,./; "
        /** What date and time fields take besides digits. */
        private const val DATE_MARKS = "/-.: "

        /** The number field for a field of [inputType], or null for any field that can take other characters. */
        fun of(inputType: Int): NumberField? = when (inputType and InputType.TYPE_MASK_CLASS) {
            InputType.TYPE_CLASS_NUMBER, InputType.TYPE_CLASS_PHONE, InputType.TYPE_CLASS_DATETIME -> NumberField(inputType)
            else -> null
        }

        /**
         * Whether a key with [meta] is one a number field types its number for: a letter key with no Alt, Ctrl or Meta on it.
         * With Alt it goes the usual way, which types the same number. Shift changes nothing here.
         */
        fun types(keyCode: Int, meta: Int): Boolean = keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z &&
            meta and (KeyEvent.META_ALT_MASK or KeyEvent.META_CTRL_MASK or KeyEvent.META_META_MASK) == 0
    }
}
