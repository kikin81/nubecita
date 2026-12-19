package net.kikin.nubecita.feature.composer.impl.internal

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import net.kikin.nubecita.core.drafts.DraftBlocker
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.drafts.SavedDraft
import net.kikin.nubecita.core.feedmapping.isGifExternalUri

/** One thing a drafts-list row says the draft carries, before it is turned into text. */
internal data class DraftRowLabel(
    val kind: Kind,
    val count: Int = 0,
    val device: String? = null,
) {
    enum class Kind {
        Images,
        ImagesElsewhere,
        VideoElsewhere,
        Quote,
        Link,
        Gif,
        Thread,
        ContentWarning,
        ListReplyRule,
        Unreadable,
    }
}

/**
 * Whether the composer opens this draft: it is readable and holds one post.
 *
 * TODO(nubecita-951m.7): the composer opens threads; delete this and test
 * `blocker == null` alone.
 */
internal val SavedDraft.canBeOpenedHere: Boolean
    get() = blocker == null && postCount <= 1

/**
 * What the row for this draft lists after the date. A draft that can't be
 * opened shows only the reason: what else it carries doesn't matter until it
 * is opened in the app that saved it.
 */
internal fun SavedDraft.rowLabels(): ImmutableList<DraftRowLabel> {
    // TODO(nubecita-951m.7): drop with canBeOpenedHere.
    if (blocker == null && postCount > 1) return persistentListOf(DraftRowLabel(DraftRowLabel.Kind.Thread, count = postCount))
    return when (blocker) {
        DraftBlocker.TooManyPosts -> persistentListOf(DraftRowLabel(DraftRowLabel.Kind.Thread, count = postCount))
        DraftBlocker.ContentWarning -> persistentListOf(DraftRowLabel(DraftRowLabel.Kind.ContentWarning))
        DraftBlocker.ListReplyRule -> persistentListOf(DraftRowLabel(DraftRowLabel.Kind.ListReplyRule))
        DraftBlocker.Unreadable -> persistentListOf(DraftRowLabel(DraftRowLabel.Kind.Unreadable))
        null ->
            buildList {
                when (val media = media) {
                    DraftMedia.None -> Unit
                    is DraftMedia.OnThisDevice ->
                        if (media.imageCount > 0) add(DraftRowLabel(DraftRowLabel.Kind.Images, count = media.imageCount))
                    is DraftMedia.OnOtherDevice -> {
                        if (media.imageCount > 0) {
                            add(DraftRowLabel(DraftRowLabel.Kind.ImagesElsewhere, count = media.imageCount, device = media.deviceName))
                        }
                        if (media.videoCount > 0) add(DraftRowLabel(DraftRowLabel.Kind.VideoElsewhere, device = media.deviceName))
                    }
                }
                if (hasQuote) add(DraftRowLabel(DraftRowLabel.Kind.Quote))
                linkUri?.let { add(DraftRowLabel(if (isGifExternalUri(it)) DraftRowLabel.Kind.Gif else DraftRowLabel.Kind.Link)) }
            }.toImmutableList()
    }
}
