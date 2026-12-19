package net.kikin.nubecita.core.drafts

import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.posting.PostAudience
import kotlin.time.Instant

/**
 * A [SavedDraft] for tests and previews. With no [blocker] it carries openable
 * [DraftContent] of [postCount] posts, the first one built from [text] and
 * [linkUri], each with its own index as its origin; with one, [content] is
 * `null`, as the repository returns it.
 */
fun savedDraftFixture(
    id: String = "draft-1",
    text: String = "A post I started",
    updatedAt: Instant = Instant.parse("2026-11-29T12:00:00Z"),
    postCount: Int = 1,
    hasQuote: Boolean = false,
    linkUri: String? = null,
    media: DraftMedia = DraftMedia.None,
    blocker: DraftBlocker? = null,
    content: DraftContent? =
        if (blocker == null) {
            DraftContent(
                posts =
                    List(postCount) { index ->
                        if (index == 0) {
                            DraftPostContent(text = text, linkUri = linkUri, origin = 0)
                        } else {
                            DraftPostContent(text = "$text, part ${index + 1}", origin = index)
                        }
                    }.toImmutableList(),
                langs = null,
                audience = PostAudience.DEFAULT,
            )
        } else {
            null
        },
): SavedDraft {
    // The mapper blocks anything longer: an openable draft this size can't exist.
    require(blocker != null || postCount <= DraftRepository.MAX_POSTS) { "An openable draft holds at most ${DraftRepository.MAX_POSTS} posts" }
    return SavedDraft(
        id = id,
        updatedAt = updatedAt,
        previewText = text,
        postCount = postCount,
        hasQuote = hasQuote,
        linkUri = linkUri,
        media = media,
        blocker = blocker,
        content = content,
    )
}
