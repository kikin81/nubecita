package net.kikin.nubecita.core.posts.internal

import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.app.bsky.richtext.FacetByteSlice
import io.github.kikin81.atproto.app.bsky.richtext.FacetLink
import io.github.kikin81.atproto.runtime.Uri
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EditableTextTest {
    private fun linkFacet(
        text: String,
        label: String,
        uri: String,
    ): Facet {
        val prefixBytes = text.substringBefore(label).encodeToByteArray().size
        return Facet(
            features = listOf(FacetLink(uri = Uri(uri))),
            index = FacetByteSlice(byteStart = prefixBytes.toLong(), byteEnd = (prefixBytes + label.encodeToByteArray().size).toLong()),
        )
    }

    @Test
    fun shortenedLabel_isExpandedToTheFullUrl() {
        val text = "read example.com/a-very-lon... now"
        val facets = listOf(linkFacet(text, "example.com/a-very-lon...", "https://example.com/a-very-long-path"))

        assertEquals("read https://example.com/a-very-long-path now", editableText(text, facets))
    }

    @Test
    fun customLabel_isLeftAsWritten() {
        val text = "see my blog today"
        val facets = listOf(linkFacet(text, "my blog", "https://example.com/blog"))

        assertEquals(text, editableText(text, facets))
    }

    @Test
    fun multiByteTextBeforeTheLink_keepsOffsetsRight() {
        val text = "café 🌧 example.com/lo… ok"
        val facets = listOf(linkFacet(text, "example.com/lo…", "https://www.example.com/long"))

        assertEquals("café 🌧 https://www.example.com/long ok", editableText(text, facets))
    }

    @Test
    fun facetOutsideTheText_isIgnored() {
        val text = "short"
        val facets =
            listOf(
                Facet(
                    features = listOf(FacetLink(uri = Uri("https://example.com"))),
                    index = FacetByteSlice(byteStart = 2, byteEnd = 400),
                ),
            )

        assertEquals(text, editableText(text, facets))
    }
}
