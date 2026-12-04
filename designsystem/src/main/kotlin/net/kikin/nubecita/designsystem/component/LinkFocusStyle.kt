package net.kikin.nubecita.designsystem.component

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration

/**
 * How a link, mention or hashtag inside text looks while it holds keyboard focus: the span
 * sits on a solid [highlight] in [onHighlight] text, underlined.
 *
 * A link in text is a Tab stop like any button, but it has no box of its own to draw a ring
 * around, and with no `focusedStyle` Compose shows nothing at all — a post full of hashtags
 * is a row of invisible stops. The fill finds the span from across the screen; the underline
 * keeps it reading as a link, and is what remains for someone who cannot tell the two
 * colours apart. Merged over the span's resting style, so only focus changes anything.
 *
 * Pure, so it is unit-testable; composables use [rememberLinkFocusedStyle].
 */
fun linkFocusedStyle(
    highlight: Color,
    onHighlight: Color,
): SpanStyle = SpanStyle(color = onHighlight, background = highlight, textDecoration = TextDecoration.Underline)

/**
 * [linkFocusedStyle] in the theme's `secondary` / `onSecondary` pair — the colour of the post
 * card's own focus ring, so focus looks like one thing everywhere in a post. The pair is a
 * Material 3 accent/on-accent role, so the focused text keeps at least 4.5:1 against the
 * fill in every brand scheme, and the fill stands out against the canvas and the card
 * (`LinkFocusStyleTest`). A host on a coloured container builds its own from
 * [linkFocusedStyle] (a message bubble swaps its own two colours).
 *
 * Remembered on the two colours: one object per theme, shared by every span that uses it.
 */
@Composable
fun rememberLinkFocusedStyle(): SpanStyle {
    val highlight = MaterialTheme.colorScheme.secondary
    val onHighlight = MaterialTheme.colorScheme.onSecondary
    return remember(highlight, onHighlight) { linkFocusedStyle(highlight, onHighlight) }
}

/**
 * The two [TextLinkStyles] a post body uses: [mention] for @mentions and #tags (colour only,
 * no underline at rest) and [link] for web links (underlined in [linkColor] at rest, exactly
 * what Material's `Text` gives a link that carries no styles of its own). Both carry
 * [focused].
 *
 * Built once per body string — inside the `remember` that builds the string — and shared by
 * every span in it.
 */
internal class PostTextLinkStyles(
    linkColor: Color,
    focused: SpanStyle?,
) {
    val mention: TextLinkStyles = TextLinkStyles(style = SpanStyle(textDecoration = TextDecoration.None), focusedStyle = focused)

    /**
     * Null when there is no focus style, so the link keeps taking Material's default styles
     * exactly as before (and the builder's unit tests, which pass none, see no change).
     */
    val link: TextLinkStyles? =
        focused?.let {
            TextLinkStyles(style = SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), focusedStyle = it)
        }
}

/** Fixture-only: [this] with its focused look applied at rest when [kind] is the one shown. */
internal fun TextLinkStyles.shownFocused(
    kind: String,
    shownFocusTag: String?,
): TextLinkStyles {
    val focused = focusedStyle
    return if (kind != shownFocusTag || focused == null) this else TextLinkStyles(style = (style ?: SpanStyle()).merge(focused), focusedStyle = focused)
}

/** The `LinkAnnotation` tag of the span kind a [FixtureFocus] names, or null for a ring. */
internal val FixtureFocus.linkTag: String?
    get() =
        when (this) {
            FixtureFocus.Mention -> "mention"
            FixtureFocus.Link -> "link"
            FixtureFocus.Tag -> "tag"
            else -> null
        }
