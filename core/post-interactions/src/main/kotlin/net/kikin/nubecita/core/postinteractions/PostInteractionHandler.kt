package net.kikin.nubecita.core.postinteractions

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.postinteractions.sharing.PostShareIntent
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.data.models.LinkCardTarget
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.designsystem.component.PostOverflowAction

/**
 * Tracks the most-recently-tapped post URI for like and repost, so the
 * screen can animate the count's ±1 transition without re-running the
 * cache merge. Sticky until the next tap or screen relaunch.
 */
data class PostTapMarkers(
    val lastLikeTapPostUri: String? = null,
    val lastRepostTapPostUri: String? = null,
)

/**
 * Bucketed error category for post-interaction failures. Maps the raw
 * [Throwable] at the repository boundary to a UI-resolvable variant so
 * the consuming ViewModel stays Android-resource-free and the screen can
 * render localized copy.
 */
enum class InteractionError {
    /** Network / socket / transport failure. */
    Network,

    /**
     * No authenticated session — access token refresh failed or the user
     * signed out on another device.
     */
    Unauthenticated,

    /** Anything else (server 5xx, decode failure, unexpected throw). */
    Unknown,
}

/**
 * A one-line outcome the surface shows as a snackbar after a post-menu write
 * (thread mute, pin). Resolved to copy by `rememberPostInteractions` from
 * `:designsystem` strings, so the surfaces' `InteractionStrings` stay unchanged.
 */
enum class InteractionNotice {
    ThreadMuted,
    ThreadUnmuted,
    MuteThreadFailed,
    UnmuteThreadFailed,
    PostPinned,
    PostUnpinned,
    PinFailed,
    UnpinFailed,
}

/**
 * One-shot effects emitted by [PostInteractionHandler]. Consumed by the
 * host screen/ViewModel exactly once via a single collector.
 *
 * Navigation effects carry *data* only — no `:feature:*:api` NavKey
 * types. The consuming ViewModel constructs the appropriate NavKey from
 * the payload, keeping `:core:post-interactions` feature-module-free.
 */
sealed interface InteractionEffect {
    /**
     * A post-interaction network call failed. Surface as a non-sticky
     * snackbar; the optimistic flip in [PostInteractionsCache] has already
     * rolled back.
     */
    data class ShowError(
        val error: InteractionError,
    ) : InteractionEffect

    /**
     * Hand a pre-computed share payload to the screen so it can fire
     * `Intent.ACTION_SEND` via the system share sheet.
     */
    data class SharePost(
        val intent: PostShareIntent,
    ) : InteractionEffect

    /**
     * Copy a post permalink to the system clipboard. Fired on long-press of
     * the share button.
     */
    data class CopyPermalink(
        val permalink: String,
    ) : InteractionEffect

    /**
     * Copy a post's text to the system clipboard. Fired from the overflow
     * menu's "Copy post text" action. Writing to the clipboard needs no
     * permission (only reading is restricted), so this adds none.
     */
    data class CopyPostText(
        val text: String,
    ) : InteractionEffect

    /**
     * Open [url] in a Custom Tab to translate a post externally.
     *
     * Carries a finished URL rather than the raw text so the string-building
     * and escaping stay in one unit-tested place; see `googleTranslateUrl`.
     */
    data class OpenTranslation(
        val url: String,
    ) : InteractionEffect

    /** Open the post [postUri] in another window of the app (`LocalAppWindowOpener`). */
    data class OpenInNewWindow(
        val postUri: String,
    ) : InteractionEffect

    /**
     * Open the composer pre-filled for a reply (when [replyToUri] is
     * non-null), a quote-post (when [quoteUri] is non-null), or an edit of
     * the viewer's own post (when [editPostUri] is non-null). Exactly one
     * of the three is non-null per emission.
     */
    data class NavigateToComposer(
        val replyToUri: String?,
        val quoteUri: String?,
        /** AT URI of the viewer's own post to edit; set alone, never with the other two. */
        val editPostUri: String? = null,
    ) : InteractionEffect

    /**
     * A guest tapped something that needs an account. The surface hands
     * [action] and [trigger] to `LocalSignInLauncher`, which opens sign-in and
     * finishes [action] once the reader is signed in. Nothing was written and
     * the cache is untouched.
     */
    data class RequireSignIn(
        val action: PendingAction,
        val trigger: SignInTrigger,
    ) : InteractionEffect

    /**
     * Navigate to the Report sub-route for [post]. The consuming screen
     * constructs `Report.forPost(post)` (`:feature:moderation:api`) and
     * pushes it onto `MainShell`'s inner back stack.
     */
    data class NavigateToReport(
        val post: PostUi,
    ) : InteractionEffect

    /**
     * Navigate to the Report sub-route for an account identified by [did].
     * The consuming screen constructs `Report.forAccount(did)`
     * (`:feature:moderation:api`) and pushes it onto `MainShell`'s inner back stack.
     */
    data class NavigateToReportAccount(
        val did: String,
    ) : InteractionEffect

    /**
     * Navigate to the Block sub-route for the author identified by [did]
     * and [handle]. The consuming screen constructs
     * `Block.forAccount(did, handle)` and pushes it onto the inner stack.
     */
    data class NavigateToBlock(
        val did: String,
        val handle: String,
    ) : InteractionEffect

    /**
     * Surface a "coming soon" snackbar for an overflow-menu action that is
     * not yet implemented. Transient — lives on the effect surface, not
     * sticky state.
     */
    data class ShowComingSoon(
        val action: PostOverflowAction,
    ) : InteractionEffect

    /** Show [notice] as a snackbar — the outcome of a thread-mute or pin write. */
    data class ShowNotice(
        val notice: InteractionNotice,
    ) : InteractionEffect

    /**
     * Ask the surface to confirm deleting [post] before anything is sent.
     *
     * The handler does not delete on [PostOverflowAction.DeletePost] alone —
     * `deleteRecord` cannot be undone, so the confirmation is part of the
     * contract rather than a courtesy the UI may skip. The surface answers by
     * calling [PostInteractionHandler.onConfirmDeletePost].
     */
    data class ConfirmDeletePost(
        val post: PostUi,
    ) : InteractionEffect

    /**
     * [post] has been deleted on the server and should now leave the UI.
     *
     * Emitted only after the PDS accepts the deletion, so a surface acting on
     * this can remove the item outright — there is nothing to roll back. A
     * failure arrives as [ShowError] instead and the post stays put.
     */
    data class PostDeleted(
        val post: PostUi,
    ) : InteractionEffect
}

/**
 * Delegate that handles all post-interaction logic shared across multiple
 * feed-like surfaces (Following feed, Profile timeline, Search results,
 * PostDetail thread, etc.).
 *
 * **Lifecycle:** inject one instance per ViewModel (unscoped in Hilt),
 * then call [bind] once from the VM's `init` block. The handler uses the
 * supplied [CoroutineScope] to launch network calls; the VM's
 * `viewModelScope` is the natural choice.
 *
 * **Per-URI double-tap guard:** a second [onLike] / [onRepost] for the
 * same post URI while one is already in flight is silently ignored — no
 * duplicate analytics, no redundant network call.
 *
 * **Effect delivery:** [interactionEffects] is a hot, buffered stream.
 * The consuming VM MUST collect it from exactly one place, forwarding or
 * mapping each [InteractionEffect] into its own `UiEffect` channel.
 *
 * **Analytics:** fired optimistically at the call site (before the
 * network resolves) for like / repost / share, matching the existing
 * `FeedViewModel` pattern. The per-URI guard ensures analytics fire at
 * most once per user tap.
 */
interface PostInteractionHandler {
    /**
     * Bind this handler to a surface and coroutine scope. MUST be called
     * once from the owning VM's `init` block before any interaction
     * method is invoked. Calling [bind] more than once overwrites the
     * previous binding.
     */
    fun bind(
        surface: PostSurface,
        scope: CoroutineScope,
    )

    /**
     * The most-recently-tapped post URIs for like / repost, updated
     * synchronously on every tap (before the network call resolves).
     */
    val tapMarkers: StateFlow<PostTapMarkers>

    /**
     * One-shot effects stream. Each element is delivered exactly once to
     * the first active collector. The consuming VM should forward these
     * into its own `UiEffect` channel.
     */
    val interactionEffects: Flow<InteractionEffect>

    /** Toggle like on [post]. Ignored if a like/unlike for this URI is in flight. */
    fun onLike(post: PostUi)

    /** Toggle bookmark on [post]. Ignored if a bookmark/unbookmark for this URI is in flight. */
    fun onBookmark(post: PostUi)

    /** Toggle repost on [post]. Ignored if a repost/unrepost for this URI is in flight. */
    fun onRepost(post: PostUi)

    /**
     * Subscribe to the publication [post] links to, or unsubscribe. Ignored while a
     * write for this post is in flight, and when the post has nothing to subscribe to.
     */
    fun onSubscribe(post: PostUi)

    /** Open the composer pre-filled as a reply to [post]. */
    fun onReply(post: PostUi)

    /** Open the composer pre-filled as a quote of [post]. */
    fun onQuote(post: PostUi)

    /** Share [post] via the system share sheet. */
    fun onShare(post: PostUi)

    /** Copy [post]'s permalink to the clipboard (long-press on share). */
    fun onShareLongPress(post: PostUi)

    /**
     * Perform the deletion the user confirmed in response to
     * [InteractionEffect.ConfirmDeletePost].
     *
     * Separate from [onOverflowAction] so that the destructive call cannot be
     * reached by emitting the menu action alone.
     */
    fun onConfirmDeletePost(post: PostUi)

    /**
     * Handle a PostCard overflow-menu selection. Routes each
     * [PostOverflowAction] variant to the appropriate network call or
     * navigation effect.
     */
    fun onOverflowAction(
        post: PostUi,
        action: PostOverflowAction,
    )

    /**
     * Record an overflow-menu selection for analytics (nubecita-ccvy.4). Kept
     * apart from [onOverflowAction] because screens override that for actions
     * they handle locally (e.g. mute), so the UI calls this first at every
     * wiring site. No-op by default so test fakes need not implement it.
     */
    fun recordOverflowAction(action: PostOverflowAction) = Unit

    /**
     * Record a tap on a hashtag, mention or link inside post text for
     * analytics (nubecita-ccvy.4). Navigation stays with the screen; this only
     * measures. No-op by default so test fakes need not implement it.
     */
    fun recordFacetTap(target: FacetTarget) = Unit

    /**
     * Record that a post's link card was opened, for analytics (nubecita-6l2a).
     * Opening it stays with the UI; this only measures. No-op by default so test
     * fakes need not implement it.
     */
    fun recordLinkCardTap(target: LinkCardTarget) = Unit
}
