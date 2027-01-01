package net.kikin.nubecita.designsystem.component

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.style.TextDecoration
import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.app.bsky.richtext.FacetByteSlice
import io.github.kikin81.atproto.app.bsky.richtext.FacetLink
import io.github.kikin81.atproto.app.bsky.richtext.FacetMention
import io.github.kikin81.atproto.app.bsky.richtext.FacetTag
import io.github.kikin81.atproto.runtime.Did
import io.github.kikin81.atproto.runtime.Uri
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.designsystem.ThemePalette
import net.kikin.nubecita.designsystem.nubecitaDarkColorScheme
import net.kikin.nubecita.designsystem.nubecitaDarkHighContrastColorScheme
import net.kikin.nubecita.designsystem.nubecitaDarkMediumContrastColorScheme
import net.kikin.nubecita.designsystem.nubecitaLightColorScheme
import net.kikin.nubecita.designsystem.nubecitaLightHighContrastColorScheme
import net.kikin.nubecita.designsystem.nubecitaLightMediumContrastColorScheme
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import kotlin.math.max
import kotlin.math.min

/**
 * Keyboard focus on a link, mention or tag in post text: every span carries a focused
 * style, the style is a visible highlight, its colours stay legible, and nothing changes
 * at rest.
 */
class LinkFocusStyleTest {
    private val linkColor = Color(0xFF1E5BB8)
    private val focused = linkFocusedStyle(highlight = Color(0xFF34506B), onHighlight = Color.White)

    @Test
    fun focusedStyleIsAHighlightWithUnderline() {
        val style = linkFocusedStyle(highlight = Color.Blue, onHighlight = Color.White)

        assertEquals(Color.Blue, style.background)
        assertEquals(Color.White, style.color)
        assertEquals(TextDecoration.Underline, style.textDecoration)
    }

    @Test
    fun everySpanInPostTextCarriesTheFocusedStyle() {
        val annotated =
            buildTappableBlueskyAnnotatedString(
                text = TEXT,
                facets = FACETS,
                linkStyle = SpanStyle(color = linkColor),
                focusedLinkStyle = focused,
            ) { }

        val links = annotated.getLinkAnnotations(0, annotated.length).map { it.item as LinkAnnotation.Clickable }
        assertEquals(listOf("mention", "link", "tag"), links.map { it.tag })
        links.forEach { assertEquals(focused, it.styles?.focusedStyle, "${it.tag} has no visible focus state") }
    }

    @Test
    fun restingStylesAreUnchanged() {
        val annotated =
            buildTappableBlueskyAnnotatedString(
                text = TEXT,
                facets = FACETS,
                linkStyle = SpanStyle(color = linkColor),
                focusedLinkStyle = focused,
            ) { }
        val links = annotated.getLinkAnnotations(0, annotated.length).associate { (it.item as LinkAnnotation.Clickable).tag to it.item.styles }

        // Mentions and tags stay colour-only.
        assertEquals(SpanStyle(textDecoration = TextDecoration.None), links.getValue("mention")?.style)
        assertEquals(SpanStyle(textDecoration = TextDecoration.None), links.getValue("tag")?.style)
        // A web link rests as Material's Text draws a link with no styles of its own: the
        // link colour, underlined.
        assertEquals(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), links.getValue("link")?.style)
        // Hover and press keep today's behaviour: no style of their own.
        links.values.forEach {
            assertNull(it?.hoveredStyle)
            assertNull(it?.pressedStyle)
        }
    }

    @Test
    fun spansShareOneStylesObject() {
        val annotated =
            buildTappableBlueskyAnnotatedString(
                text = "#one #two",
                facets =
                    persistentListOf(
                        Facet(features = listOf(FacetTag(tag = "one")), index = FacetByteSlice(byteStart = 0, byteEnd = 4)),
                        Facet(features = listOf(FacetTag(tag = "two")), index = FacetByteSlice(byteStart = 5, byteEnd = 9)),
                    ),
                linkStyle = SpanStyle(color = linkColor),
                focusedLinkStyle = focused,
            ) { }

        val (first, second) = annotated.getLinkAnnotations(0, annotated.length).map { it.item.styles }
        assertSame(first, second, "built once per string, not once per span")
    }

    // The fixture hook draws only the named kind focused, and only through the same style.
    @Test
    fun fixtureShowsOnlyTheNamedKindFocused() {
        val annotated =
            buildTappableBlueskyAnnotatedString(
                text = TEXT,
                facets = FACETS,
                linkStyle = SpanStyle(color = linkColor),
                focusedLinkStyle = focused,
                shownFocusTag = "tag",
            ) { }
        val links = annotated.getLinkAnnotations(0, annotated.length).associate { (it.item as LinkAnnotation.Clickable).tag to it.item.styles }

        assertEquals(SpanStyle(textDecoration = TextDecoration.None).merge(focused), links.getValue("tag")?.style)
        assertEquals(SpanStyle(textDecoration = TextDecoration.None), links.getValue("mention")?.style)
        assertEquals(SpanStyle(color = linkColor, textDecoration = TextDecoration.Underline), links.getValue("link")?.style)
    }

    @Test
    fun hostLinkStylesWinForWebLinks() {
        val host = TextLinkStyles(style = SpanStyle(color = Color.Red), focusedStyle = SpanStyle(background = Color.Green))
        val annotated =
            buildTappableBlueskyAnnotatedString(
                text = TEXT,
                facets = FACETS,
                linkStyle = SpanStyle(color = linkColor),
                linkStyles = host,
                focusedLinkStyle = focused,
            ) { }

        val link = annotated.getLinkAnnotations(0, annotated.length).single { (it.item as LinkAnnotation.Clickable).tag == "link" }
        assertSame(host, link.item.styles)
    }

    /**
     * Post text focuses as `onSecondary` text on a `secondary` fill. The text must clear AA
     * on the fill, and the fill must clear the 3:1 non-text floor against the canvas and the
     * card it sits on, in every brand scheme.
     */
    @Test
    fun themeHighlightIsLegibleAndVisibleInEveryScheme() {
        val violations =
            SCHEMES.flatMap { (name, s) ->
                listOfNotNull(
                    check(name, "onSecondary on secondary", s.onSecondary, s.secondary, 4.5),
                    check(name, "secondary fill on surface", s.secondary, s.surface, 3.0),
                    check(name, "secondary fill on surfaceContainer", s.secondary, s.surfaceContainer, 3.0),
                )
            }
        assertTrue(violations.isEmpty()) { violations.joinToString("\n") }
    }

    private fun check(
        scheme: String,
        label: String,
        a: Color,
        b: Color,
        minimum: Double,
    ): String? {
        val la = a.luminance().toDouble()
        val lb = b.luminance().toDouble()
        val ratio = (max(la, lb) + 0.05) / (min(la, lb) + 0.05)
        return if (ratio < minimum) "%s %s %.2f:1 (needs %.1f:1)".format(scheme, label, ratio, minimum) else null
    }

    private companion object {
        // "@alice.bsky.social https://nubecita.app #tag"
        //  0                18 19                 39 40  44
        const val TEXT = "@alice.bsky.social https://nubecita.app #tag"
        val FACETS =
            persistentListOf(
                Facet(features = listOf(FacetMention(did = Did("did:plc:alice000000000000000"))), index = FacetByteSlice(byteStart = 0, byteEnd = 18)),
                Facet(features = listOf(FacetLink(uri = Uri("https://nubecita.app"))), index = FacetByteSlice(byteStart = 19, byteEnd = 39)),
                Facet(features = listOf(FacetTag(tag = "tag")), index = FacetByteSlice(byteStart = 40, byteEnd = 44)),
            )
        val SCHEMES =
            ThemePalette.all.flatMap { (theme, palette) ->
                listOf(
                    "$theme light" to nubecitaLightColorScheme(palette),
                    "$theme light-medium-contrast" to nubecitaLightMediumContrastColorScheme(palette),
                    "$theme light-high-contrast" to nubecitaLightHighContrastColorScheme(palette),
                    "$theme dark" to nubecitaDarkColorScheme(palette),
                    "$theme dark-medium-contrast" to nubecitaDarkMediumContrastColorScheme(palette),
                    "$theme dark-high-contrast" to nubecitaDarkHighContrastColorScheme(palette),
                )
            }
    }
}
