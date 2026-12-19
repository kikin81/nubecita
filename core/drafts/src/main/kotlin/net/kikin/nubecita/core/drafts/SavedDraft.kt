package net.kikin.nubecita.core.drafts

import androidx.compose.runtime.Immutable
import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.posting.ComposerAttachment
import net.kikin.nubecita.core.posting.PostAudience
import kotlin.time.Instant

/**
 * One post of a draft.
 *
 * @property linkUri The link card's or GIF's URL, exactly as saved.
 * @property attachments Images on this device, in order. A reopened draft's
 *   attachments point at files the draft owns, not at the composer's own copies.
 * @property origin The index of this post in the draft as it was opened, so a
 *   save can build it from the server's copy of that post. `null` for a post
 *   added since.
 */
@Immutable
data class DraftPostContent(
    val text: String,
    val quote: StrongRef? = null,
    val linkUri: String? = null,
    val attachments: ImmutableList<ComposerAttachment> = persistentListOf(),
    val origin: Int? = null,
)

/**
 * What the composer saves into a draft and gets back from one: the thread's
 * posts, in order, and the settings that apply to the thread as a whole.
 *
 * @property langs `null` when no language was chosen.
 */
@Immutable
data class DraftContent(
    val posts: ImmutableList<DraftPostContent>,
    val langs: ImmutableList<String>?,
    val audience: PostAudience,
)

/** Why a draft can be listed and deleted but not opened in Nubecita's composer. */
enum class DraftBlocker {
    /** More posts than a thread can hold ([DraftRepository.MAX_POSTS]). */
    TooManyPosts,

    /** Self-labels the composer can't carry; the post would go out unlabelled. */
    ContentWarning,

    /** Replies limited to a list; the post would go out with a wider audience. */
    ListReplyRule,

    /** A shape the mapper doesn't understand. */
    Unreadable,
}

/** Where a draft's images and video are. Always [None] for a draft that can't be opened. */
@Immutable
sealed interface DraftMedia {
    data object None : DraftMedia

    /**
     * Saved by this install. [imageCount] files are here; [missingCount] are
     * referenced by the draft but no longer on the device.
     */
    data class OnThisDevice(
        val imageCount: Int,
        val missingCount: Int,
    ) : DraftMedia

    /** Saved by another device or app; the files can't be read here. */
    data class OnOtherDevice(
        val imageCount: Int,
        val videoCount: Int,
        val deviceName: String?,
    ) : DraftMedia
}

/**
 * One draft from the account's list.
 *
 * @property postCount How many posts the draft holds.
 * @property previewText The first post's text; empty for [DraftBlocker.Unreadable].
 * @property blocker `null` when the draft can be opened here.
 * @property content Non-null exactly when [blocker] is `null`.
 */
@Immutable
data class SavedDraft(
    val id: String,
    val updatedAt: Instant,
    val previewText: String,
    val postCount: Int,
    val hasQuote: Boolean,
    val linkUri: String?,
    val media: DraftMedia,
    val blocker: DraftBlocker?,
    val content: DraftContent?,
)
