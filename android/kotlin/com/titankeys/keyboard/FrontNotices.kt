package com.titankeys.keyboard

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.util.TypedValue
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView

/**
 * The notices' rows at the top of the front page, the playground (#174): the same lines as the top of Settings (lib/notices.ts,
 * at most three, then "Show all (N)"), passed in by the app's front page so the words live in one place. A card in the
 * field's look, with the accent bar the text box has; a touch anywhere on it opens Settings > Notices, where each row has its
 * buttons. Never shown with no notices.
 */
internal object FrontNotices {
    /**
     * The playground's Settings button with a small accent dot after its word while TitanKeys notifications are waiting (owner,
     * 2026-12-02): the same rule as the notifications row's count on the top of Settings, so it goes once there are none.
     * Spans don't survive the all-caps transform everywhere, so the word is set in capitals itself.
     */
    fun markSettings(button: TextView, waiting: Boolean) {
        if (!waiting) return
        val word = button.text.toString()
        val text = android.text.SpannableString("${word.uppercase()} \u25CF")
        text.setSpan(android.text.style.ForegroundColorSpan(Accent.colour), word.length + 1, text.length, 0)
        text.setSpan(android.text.style.RelativeSizeSpan(DOT_SIZE), word.length + 1, text.length, 0)
        button.isAllCaps = false
        button.text = text
        button.contentDescription = "$word, $WAITING"
    }

    /** The dot's size against the button's word, and what a screen reader says for it. F: draft. */
    private const val DOT_SIZE = 0.7f
    const val WAITING = "TitanKeys notifications waiting"

    /** The card for [lines], or null when there are none. [open] goes to Settings > Notices. */
    fun view(context: Context, lines: List<String>, open: () -> Unit): View? {
        if (lines.isEmpty()) return null
        val density = context.resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(12))
            background = GradientDrawable().apply {
                setColor(GuideColours.SURFACE)
                cornerRadius = dp(CORNER).toFloat()
                setStroke(dp(1), GuideMotion.faded(Accent.colour, STROKE_ALPHA))
            }
            isClickable = true
            isFocusable = true
            contentDescription = (lines + OPEN).joinToString(". ")
            setOnClickListener { open() }
            for ((index, line) in lines.withIndex()) addView(TextView(context).apply {
                text = line
                typeface = GuideFonts.loadedMedium
                setTextColor(if (index == 0) GuideColours.CREAM else GuideColours.MUTED)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP)
                maxLines = if (index == 0) 2 else 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { if (index > 0) topMargin = dp(6) })
            addView(TextView(context).apply {
                text = OPEN
                typeface = GuideFonts.loadedHeavy
                setTextColor(Accent.colour)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, TEXT_SP)
            }, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT)
                .apply { topMargin = dp(8) })
        }
    }

    /** The card's last line, the way to every button. F: draft. */
    const val OPEN = "See notices"
    private const val TEXT_SP = 15f
    private const val CORNER = 16
    private const val STROKE_ALPHA = 0.5f
}
