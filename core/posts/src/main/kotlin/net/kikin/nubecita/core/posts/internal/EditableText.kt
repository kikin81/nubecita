package net.kikin.nubecita.core.posts.internal

import io.github.kikin81.atproto.app.bsky.richtext.Facet
import io.github.kikin81.atproto.app.bsky.richtext.FacetLink

/**
 * The text to open the editor with: [text] with every shortened link label
 * expanded back to the full URL its link facet points at.
 *
 * Bluesky clients shorten a long URL's visible label (`example.com/a-very-lo...`)
 * and keep the full URL only in the facet. Saving an edit re-extracts facets
 * from the text alone, so a label left shortened would lose its link. A label
 * is treated as shortened only when it is a prefix of the URL (ignoring the
 * scheme and a trailing ellipsis); a link with other words as its label is
 * left as written, since replacing those words would change the post.
 *
 * Facet indices are UTF-8 byte offsets. A facet whose range does not fit the
 * text is skipped rather than trusted.
 */
internal fun editableText(
    text: String,
    facets: List<Facet>,
): String {
    val bytes = text.encodeToByteArray()
    val links =
        facets
            .mapNotNull { facet ->
                val link = facet.features.firstNotNullOfOrNull { it as? FacetLink } ?: return@mapNotNull null
                val start = facet.index.byteStart.toInt()
                val end = facet.index.byteEnd.toInt()
                if (start < 0 || end > bytes.size || start >= end) return@mapNotNull null
                Triple(start, end, link.uri.raw)
            }.sortedBy { it.first }
    if (links.isEmpty()) return text
    val out = StringBuilder()
    var cursor = 0
    for ((start, end, uri) in links) {
        // Overlapping facets are malformed; keep the first and skip the rest.
        if (start < cursor) continue
        out.append(bytes.decodeToString(cursor, start))
        val label = bytes.decodeToString(start, end)
        out.append(if (isShortenedLabel(label, uri)) uri else label)
        cursor = end
    }
    out.append(bytes.decodeToString(cursor, bytes.size))
    return out.toString()
}

private fun isShortenedLabel(
    label: String,
    uri: String,
): Boolean {
    if (label == uri) return false
    val bare = label.removeSuffix("...").removeSuffix("…")
    if (bare.isEmpty()) return false
    val withoutScheme = uri.substringAfter("://", uri)
    return uri.startsWith(bare) || withoutScheme.startsWith(bare) || withoutScheme.removePrefix("www.").startsWith(bare)
}
