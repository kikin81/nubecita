package net.kikin.nubecita.appfunctions

import android.app.PendingIntent
import androidx.appfunctions.AppFunctionSerializable
import java.time.Instant

// What Nubecita's AppFunctions return to an agent. KSP reads the description of
// each property from the inline KDoc on that property, so class-level @property
// tags don't reach the agent.

/** A post prepared in the Nubecita composer and waiting for the user to send it. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class PreparedPost(
    /** Opens the Nubecita composer with the prepared post, where the user reviews and sends it. */
    val openComposer: PendingIntent,
)

/** A Bluesky post. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class BlueskyPost(
    /** The AT URI that identifies the post, such as `at://did:plc:abc/app.bsky.feed.post/3kxyz`. Accepted wherever a function takes a post. */
    val postUri: String,
    /** The handle of the post's author, such as `alice.bsky.social`. */
    val authorHandle: String,
    /** The display name of the post's author. */
    val authorDisplayName: String,
    /** The text of the post. */
    val text: String,
    /** When the post was created. */
    val createdAt: Instant,
)

/** One page of the signed-in user's bookmarked posts, newest first. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class BookmarkedPostsPage(
    /** The bookmarked posts on this page. */
    val posts: List<BlueskyPost>,
    /** Pass this as `cursor` to get the next page. Null when there are no more pages. */
    val nextCursor: String?,
)

/** A draft saved on the signed-in user's Bluesky account. It is not posted. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class SavedBlueskyDraft(
    /** The id of the saved draft, as listed by `listDrafts`. */
    val draftId: String,
)

/** A draft saved on the signed-in user's Bluesky account. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class BlueskyDraft(
    /** The id of the draft. */
    val draftId: String,
    /** The text of the draft's first post. */
    val text: String,
    /** When the draft was last saved. */
    val updatedAt: Instant,
    /** How many posts the draft holds; more than one is a thread. */
    val postCount: Int,
)

/** One page of the drafts saved on the signed-in user's Bluesky account. */
@AppFunctionSerializable(isDescribedByKDoc = true)
data class BlueskyDraftsPage(
    /** The drafts on this page. */
    val drafts: List<BlueskyDraft>,
    /** Pass this as `cursor` to get the next page. Null when there are no more pages. */
    val nextCursor: String?,
)
