package net.kikin.nubecita.core.drafts

import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.posting.PostAudience
import kotlin.time.Instant

/**
 * A [SavedDraft] for tests and previews. With no [blocker] it carries openable
 * [DraftContent] built from [text]; with one, [content] is `null`, as the
 * repository returns it.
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
                text = text,
                langs = null,
                audience = PostAudience.DEFAULT,
                quote = null,
                linkUri = linkUri,
                attachments = persistentListOf(),
            )
        } else {
            null
        },
): SavedDraft =
    SavedDraft(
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
