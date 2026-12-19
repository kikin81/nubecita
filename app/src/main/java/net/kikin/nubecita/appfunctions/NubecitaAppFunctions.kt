package net.kikin.nubecita.appfunctions

import io.github.kikin81.atproto.com.atproto.repo.StrongRef
import io.github.kikin81.atproto.runtime.AtUri
import io.github.kikin81.atproto.runtime.Cid
import io.github.kikin81.atproto.runtime.XrpcError
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.bookmarks.BookmarkRepository
import net.kikin.nubecita.core.bookmarks.BookmarksPage
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.drafts.DraftPostContent
import net.kikin.nubecita.core.drafts.DraftRepository
import net.kikin.nubecita.core.drafts.DraftsPage
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posts.PostNotFoundException
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.posts.PostThreadRepository
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ThreadItem
import javax.inject.Inject

/** A post an agent asked to prepare, checked and ready to hand to the composer. */
internal data class PreparedPostRequest(
    val text: String,
    val replyToPostUri: String?,
    val quotePostUri: String?,
)

/**
 * Why a function couldn't do what was asked. [message] is written for the agent
 * and the user it speaks for, so it never carries internal detail.
 */
internal sealed class AppFunctionFailure(
    override val message: String,
) : Exception(message) {
    class InvalidArgument(
        message: String,
    ) : AppFunctionFailure(message)

    class PostNotFound(
        message: String,
    ) : AppFunctionFailure(message)

    class SignedOut : AppFunctionFailure("No Bluesky account is signed in to Nubecita.")

    class Failed(
        message: String,
    ) : AppFunctionFailure(message)
}

/**
 * What Nubecita's functions for on-device agents do, kept apart from the
 * Android service that exposes them so it can be tested on the JVM.
 *
 * Every function throws an [AppFunctionFailure] when it can't complete, and
 * requires a signed-in account.
 */
internal class NubecitaAppFunctions
    @Inject
    constructor(
        private val bookmarkRepository: BookmarkRepository,
        private val draftRepository: DraftRepository,
        private val postRepository: PostRepository,
        private val postThreadRepository: PostThreadRepository,
        private val sessionStateProvider: SessionStateProvider,
    ) {
        /**
         * Checks a post to prepare and settles its reply and quote targets on
         * their canonical, DID-based URIs: the composer's reply bookkeeping
         * matches posts by that id. A target already named by DID costs no
         * network call; one named by handle (a `bsky.app` link) costs one read.
         */
        suspend fun preparePost(
            text: String,
            replyToPost: String?,
            quotePost: String?,
        ): PreparedPostRequest {
            requireSignedIn()
            if (text.isBlank()) throw AppFunctionFailure.InvalidArgument("The post needs some text.")
            if (text.length > PreparePostIntents.MAX_TEXT_LENGTH) {
                throw AppFunctionFailure.InvalidArgument("The post text is too long.")
            }
            return PreparedPostRequest(
                text = text,
                replyToPostUri = replyToPost?.let { canonicalPostUri(requirePostUri(it, "replyToPostUri")) },
                quotePostUri = quotePost?.let { canonicalPostUri(requirePostUri(it, "quotePostUri")) },
            )
        }

        suspend fun bookmarkPost(post: String): PostUi {
            requireSignedIn()
            val resolved = resolvePost(requirePostUri(post, "postUri"))
            bookmarkRepository
                .bookmark(StrongRef(uri = AtUri(resolved.id), cid = Cid(resolved.cid)))
                .getOrElse { throw AppFunctionFailure.Failed("Couldn't save the bookmark to Bluesky.") }
            return resolved
        }

        /**
         * Removes [post] from the bookmarks and returns its canonical URI.
         *
         * `deleteBookmark` needs only the URI, so a post named by DID is never
         * loaded and its bookmark stays removable after the post is deleted. A
         * `bsky.app` link names the author by handle and is resolved through
         * the post's thread, so removing a deleted post's bookmark that way
         * fails as not found.
         */
        suspend fun unbookmarkPost(post: String): String {
            requireSignedIn()
            val uri = canonicalPostUri(requirePostUri(post, "postUri"))
            bookmarkRepository
                .unbookmark(StrongRef(uri = AtUri(uri), cid = Cid(UNUSED_CID)))
                .getOrElse { throw AppFunctionFailure.Failed("Couldn't remove the bookmark from Bluesky.") }
            return uri
        }

        suspend fun listBookmarkedPosts(cursor: String?): BookmarksPage {
            requireSignedIn()
            return bookmarkRepository
                .getBookmarks(cursor = cursor)
                .getOrElse { throw AppFunctionFailure.Failed("Couldn't load bookmarks from Bluesky.") }
        }

        /**
         * Saves [text], optionally quoting [quotePost], as a new draft on the
         * account and returns its id. It never takes a draft id: an agent must
         * not be able to overwrite a draft the user wrote. The 1,000-grapheme
         * limit is checked by the repository before anything is sent.
         */
        suspend fun saveDraft(
            text: String,
            quotePost: String?,
        ): String {
            requireSignedIn()
            if (text.isBlank()) throw AppFunctionFailure.InvalidArgument("The draft needs some text.")
            val quote =
                quotePost?.let { reference ->
                    val resolved = resolvePost(requirePostUri(reference, "quotePostUri"))
                    StrongRef(uri = AtUri(resolved.id), cid = Cid(resolved.cid))
                }
            val content =
                DraftContent(
                    posts = persistentListOf(DraftPostContent(text = text, quote = quote)),
                    langs = null,
                    audience = PostAudience.DEFAULT,
                )
            return draftRepository.save(content, draftId = null).getOrElse { cause ->
                throw when (cause) {
                    DraftError.TooLong -> AppFunctionFailure.InvalidArgument("The draft text is too long: Bluesky drafts hold up to 1,000 characters.")
                    DraftError.LimitReached ->
                        AppFunctionFailure.Failed(
                            "The Bluesky account already has as many drafts as Bluesky allows. Delete one to save another.",
                        )
                    else -> AppFunctionFailure.Failed("Couldn't save the draft to Bluesky.")
                }
            }
        }

        suspend fun listDrafts(cursor: String?): DraftsPage {
            requireSignedIn()
            return draftRepository
                .getDrafts(cursor = cursor)
                .getOrElse { throw AppFunctionFailure.Failed("Couldn't load drafts from Bluesky.") }
        }

        private suspend fun requireSignedIn() {
            // Nothing has asked for the session yet when the service starts the
            // process on its own: MainActivity normally triggers the first read.
            if (sessionStateProvider.state.value is SessionState.Loading) sessionStateProvider.refresh()
            if (sessionStateProvider.state.value !is SessionState.SignedIn) throw AppFunctionFailure.SignedOut()
        }

        private fun requirePostUri(
            reference: String,
            parameterName: String,
        ): String =
            PostReference.toAtUriOrNull(reference)
                ?: throw AppFunctionFailure.InvalidArgument(
                    "$parameterName must be a link to a Bluesky post, such as " +
                        "https://bsky.app/profile/alice.bsky.social/post/3kxyz, or the post's AT URI.",
                )

        private suspend fun canonicalPostUri(atUri: String): String = if (PostReference.hasDidAuthority(atUri)) atUri else resolvePost(atUri).id

        /**
         * The post [atUri] names, with its canonical DID-based id.
         *
         * `getPosts` only resolves DID-based URIs, while a `bsky.app` link names
         * the author by handle. The thread read accepts both and the appview
         * resolves the handle itself, so a handle-based URI goes through it
         * instead of a separate resolve-handle round trip.
         */
        private suspend fun resolvePost(atUri: String): PostUi {
            val result =
                if (PostReference.hasDidAuthority(atUri)) {
                    postRepository.getPost(atUri)
                } else {
                    postThreadRepository.getPostThread(atUri).mapCatching { thread ->
                        thread.firstNotNullOfOrNull { (it as? ThreadItem.Focus)?.post }
                            ?: throw PostNotFoundException(atUri)
                    }
                }
            return result.getOrElse { cause ->
                if (cause.meansNoSuchPost()) {
                    throw AppFunctionFailure.PostNotFound("No Bluesky post was found for that link.")
                }
                throw AppFunctionFailure.Failed("Couldn't load the post from Bluesky.")
            }
        }

        /**
         * `getPosts` answers a missing post with an empty list
         * ([PostNotFoundException]); the thread read answers it, and a handle
         * nobody owns, with a 4xx. Anything else is a failure to reach Bluesky.
         */
        private fun Throwable.meansNoSuchPost(): Boolean =
            this is PostNotFoundException ||
                (this is XrpcError && (status == HTTP_BAD_REQUEST || status == HTTP_NOT_FOUND))

        private companion object {
            const val HTTP_BAD_REQUEST = 400
            const val HTTP_NOT_FOUND = 404

            // BookmarkRepository.unbookmark takes a StrongRef but sends only its URI.
            const val UNUSED_CID = "unused"
        }
    }
