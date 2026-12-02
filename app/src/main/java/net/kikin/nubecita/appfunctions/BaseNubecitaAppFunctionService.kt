package net.kikin.nubecita.appfunctions

import androidx.annotation.RequiresApi
import androidx.appfunctions.AppFunctionAppUnknownException
import androidx.appfunctions.AppFunctionDeclaration
import androidx.appfunctions.AppFunctionElementNotFoundException
import androidx.appfunctions.AppFunctionException
import androidx.appfunctions.AppFunctionInvalidArgumentException
import androidx.appfunctions.AppFunctionService
import androidx.appfunctions.AppFunctionServiceEntryPoint
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import net.kikin.nubecita.data.models.PostUi
import timber.log.Timber
import java.time.Instant
import javax.inject.Inject

/**
 * Nubecita's functions for on-device agents (Android AppFunctions).
 *
 * Every function is declared in this one class: KSP generates the concrete
 * `NubecitaAppFunctionService` from it, and before Android's next release only
 * one service per app may handle the AppFunction action. The class is a thin
 * shell — the KDoc here is what agents read as each function's description,
 * and the behaviour lives in [NubecitaAppFunctions].
 *
 * Renaming this class or a function changes the function's id
 * (`<this class>#<function>`), which callers and [AppFunctionAvailabilityGate]
 * hold on to.
 */
@RequiresApi(36)
@AndroidEntryPoint
@AppFunctionServiceEntryPoint(
    serviceName = "NubecitaAppFunctionService",
    appFunctionXmlFileName = "nubecita_app_functions",
)
abstract class BaseNubecitaAppFunctionService : AppFunctionService() {
    @Inject internal lateinit var functions: NubecitaAppFunctions

    /**
     * Opens the Nubecita composer with a Bluesky post filled in. Nothing is
     * posted until the user reviews the post and sends it in Nubecita.
     *
     * @param text The text of the post. Bluesky posts hold up to 300
     *   characters; longer text opens in the composer but can't be sent until
     *   the user shortens it.
     * @param replyToPostUri The post to reply to: its bsky.app link, such as
     *   `https://bsky.app/profile/alice.bsky.social/post/3kxyz`, or its AT
     *   URI. If omitted, the post starts a new thread.
     * @param quotePostUri A post to quote: its bsky.app link or its AT URI.
     *   If omitted, the post quotes nothing.
     * @return The prepared post, with the intent that opens it in Nubecita.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun prepareBlueskyPost(
        text: String,
        replyToPostUri: String? = null,
        quotePostUri: String? = null,
    ): PreparedPost =
        reported {
            val request = functions.preparePost(text = text, replyToPost = replyToPostUri, quotePost = quotePostUri)
            PreparedPost(openComposer = PreparePostIntents.pendingIntent(applicationContext, request))
        }

    /**
     * Saves a Bluesky post to the signed-in user's bookmarks.
     *
     * @param postUri The post to bookmark: its bsky.app link, such as
     *   `https://bsky.app/profile/alice.bsky.social/post/3kxyz`, or its AT
     *   URI.
     * @return The post that was bookmarked.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun bookmarkPost(postUri: String): BlueskyPost = reported { functions.bookmarkPost(postUri).toBlueskyPost() }

    /**
     * Removes a Bluesky post from the signed-in user's bookmarks.
     *
     * @param postUri The post to remove: its bsky.app link, such as
     *   `https://bsky.app/profile/alice.bsky.social/post/3kxyz`, or its AT
     *   URI.
     * @return The AT URI of the post that was removed from the bookmarks.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun unbookmarkPost(postUri: String): String = reported { functions.unbookmarkPost(postUri) }

    /**
     * Lists the posts the signed-in user has bookmarked on Bluesky, newest first.
     *
     * @param cursor The `nextCursor` of the previous page. If omitted, returns
     *   the first page.
     * @return One page of bookmarked posts.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listBookmarkedPosts(cursor: String? = null): BookmarkedPostsPage =
        reported {
            val page = functions.listBookmarkedPosts(cursor)
            BookmarkedPostsPage(
                posts = page.posts.map { it.toBlueskyPost() },
                nextCursor = page.cursor,
            )
        }

    /**
     * Saves a Bluesky post as a new draft on the signed-in user's account.
     * Nothing is posted: the user can open the draft later in Nubecita or
     * another Bluesky app.
     *
     * @param text The text of the post. Bluesky drafts hold up to 1,000
     *   characters.
     * @param quotePostUri A post to quote: its bsky.app link, such as
     *   `https://bsky.app/profile/alice.bsky.social/post/3kxyz`, or its AT
     *   URI. If omitted, the draft quotes nothing.
     * @return The saved draft.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun saveDraft(
        text: String,
        quotePostUri: String? = null,
    ): SavedBlueskyDraft = reported { SavedBlueskyDraft(draftId = functions.saveDraft(text = text, quotePost = quotePostUri)) }

    /**
     * Lists the drafts saved on the signed-in user's Bluesky account.
     *
     * @param cursor The `nextCursor` of the previous page. If omitted, returns
     *   the first page.
     * @return One page of drafts.
     */
    @AppFunctionDeclaration(isDescribedByKDoc = true)
    suspend fun listDrafts(cursor: String? = null): BlueskyDraftsPage =
        reported {
            val page = functions.listDrafts(cursor)
            BlueskyDraftsPage(
                drafts =
                    page.drafts.map {
                        BlueskyDraft(
                            draftId = it.id,
                            text = it.previewText,
                            updatedAt = Instant.ofEpochSecond(it.updatedAt.epochSeconds, it.updatedAt.nanosecondsOfSecond.toLong()),
                            postCount = it.postCount,
                        )
                    },
                nextCursor = page.cursor,
            )
        }

    /**
     * Runs [block] and reports its failure to the agent as the matching
     * [AppFunctionException], which carries the type and message the agent
     * sees. Anything unexpected is logged and reported without its detail.
     */
    private suspend fun <T> reported(block: suspend () -> T): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: AppFunctionFailure) {
            throw e.toAppFunctionException()
        } catch (
            @Suppress("TooGenericExceptionCaught") e: Exception,
        ) {
            Timber.tag(TAG).w(e, "AppFunction failed: %s", e.javaClass.name)
            throw AppFunctionAppUnknownException("Nubecita couldn't complete the request.")
        }

    private fun AppFunctionFailure.toAppFunctionException(): AppFunctionException =
        when (this) {
            is AppFunctionFailure.InvalidArgument -> AppFunctionInvalidArgumentException(message)
            is AppFunctionFailure.PostNotFound -> AppFunctionElementNotFoundException(message)
            is AppFunctionFailure.SignedOut,
            is AppFunctionFailure.Failed,
            -> AppFunctionAppUnknownException(message)
        }

    private fun PostUi.toBlueskyPost(): BlueskyPost =
        BlueskyPost(
            postUri = id,
            authorHandle = author.handle,
            authorDisplayName = author.displayName,
            text = text,
            createdAt = Instant.ofEpochSecond(createdAt.epochSeconds, createdAt.nanosecondsOfSecond.toLong()),
        )

    private companion object {
        const val TAG = "AppFunctions"
    }
}
