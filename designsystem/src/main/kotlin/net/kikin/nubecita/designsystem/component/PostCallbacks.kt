package net.kikin.nubecita.designsystem.component

import androidx.compose.runtime.Stable
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.data.models.LinkCardTarget
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.QuotedPostUi

/**
 * Interaction callbacks consumed by [PostCard].
 *
 * Single-data-class callback bag (vs flat lambda parameters on the
 * composable signature) keeps PostCard's parameter list short and lets
 * preview / test call sites construct `PostCallbacks()` with no arguments.
 * Each callback defaults to a no-op so previews stay one-line.
 *
 * Hosts construct ONE `remember`-d instance per screen and pass it to
 * every PostCard in the list, per Compose's stability rules.
 *
 * `@Stable`: data classes with function-typed fields are otherwise
 * marked unstable by the Compose compiler (it can't prove lambda
 * equality), which would defeat skip optimizations on every PostCard
 * inside a `LazyColumn`. Promised contract: `equals` reflects observable
 * behavior — call sites that hold a `PostCallbacks` across recompositions
 * MUST keep the same instance (use `remember { PostCallbacks(...) }`).
 */
@Stable
data class PostCallbacks(
    val onTap: (PostUi) -> Unit = {},
    val onAuthorTap: (AuthorUi) -> Unit = {},
    val onLike: (PostUi) -> Unit = {},
    val onBookmark: (PostUi) -> Unit = {},
    val onRepost: (PostUi) -> Unit = {},
    /**
     * "Quote post" was selected from the repost cell's sheet. `null` (the default)
     * means the host has NOT wired quote-compose — the repost cell then keeps its
     * plain tap-to-toggle behavior and shows no sheet (same suppression pattern as
     * [onShareLongPress] / [onQuotedPostTap] / [onOverflowAction], so previews and
     * non-feed call sites don't advertise a no-op action). When wired AND the post
     * permits quoting (`viewer.canViewerQuote`), a single tap on the repost cell
     * opens a Repost/Quote sheet and a long-press performs the repost toggle.
     */
    val onQuote: ((PostUi) -> Unit)? = null,
    val onReply: (PostUi) -> Unit = {},
    val onShare: (PostUi) -> Unit = {},
    /**
     * Long-press on the share button. Hosts wire this to a "copy
     * permalink" path (Threads-style). `null` (the default) disables
     * the long-press gesture entirely so PostStat doesn't advertise a
     * long-press action that no-ops — important for previews and
     * non-feed PostCard call sites that pass `PostCallbacks.None`,
     * where TalkBack would otherwise announce a long-press action that
     * does nothing.
     */
    val onShareLongPress: ((PostUi) -> Unit)? = null,
    /** The post's own link card was tapped: open `uri` in a browser. `target` says what kind of link it is. */
    val onExternalEmbedTap: (uri: String, target: LinkCardTarget) -> Unit = { _, _ -> },
    /**
     * A tappable rich-text facet in the post body was tapped — a `@mention`
     * ([FacetTarget.Mention], the mentioned account's DID → open their profile)
     * or an inline link ([FacetTarget.Link] → in-app browser). The default no-op
     * leaves facets styled-but-inert (preview / `PostCallbacks.None` call sites).
     * Modeling the target (not "a handle") keeps this generic: a new facet kind
     * is a new [FacetTarget] variant + one host branch, not new plumbing.
     */
    val onFacetTap: (FacetTarget) -> Unit = {},
    /**
     * Tap on the inner quoted-post region of a record / record-with-media
     * embed. `null` (the default) means the host has NOT wired tap-to-open
     * for the quoted card — PostCard.EmbedSlot omits the inner clickable
     * entirely so the gesture falls through to the outer parent `onTap`
     * instead of being consumed by a no-op. Hosts that want the inner
     * tap (Feed, Profile, PostDetail) supply a real lambda.
     */
    val onQuotedPostTap: ((QuotedPostUi) -> Unit)? = null,
    /**
     * One of the overflow-menu entries (Report / Mute / Unmute /
     * Block / Unblock / MuteThread / UnmuteThread / CopyPostText) was
     * selected on [post]'s overflow menu. `null` (the default) suppresses
     * the overflow icon entirely — PostCard does NOT render the 5th
     * action-row affordance when this is unwired. Same suppression
     * pattern as [onShareLongPress] and [onQuotedPostTap] — gives
     * previews and non-feed call sites (e.g. `PostCallbacks.None`) a
     * clean "no extras" rendering without TalkBack advertising a
     * no-op affordance.
     *
     * Hosts that wire this (Feed / Profile / PostDetail / Search)
     * route the action through an MVI event whose effect surfaces a
     * coming-soon snackbar in oftc.2; oftc.3 / .4 / .5 swap each
     * variant's snackbar for the matching RPC call.
     */
    val onOverflowAction: ((post: PostUi, action: PostOverflowAction) -> Unit)? = null,
    /**
     * The "Content filter settings" link on a sensitive-media cover was tapped.
     * Hosts route it to the Content filters settings page — never toggle a
     * preference in place; the viewer's atproto prefs stay the source of truth.
     * `null` (the default) hides the link, same suppression pattern as
     * [onQuotedPostTap] / [onOverflowAction].
     */
    val onOpenContentFilters: (() -> Unit)? = null,
    /**
     * The avatar of an author who is live right now was tapped. Hosts open the
     * live card. `null` (the default) keeps every avatar tap on [onAuthorTap],
     * so a surface that has not wired the card still opens the profile; the
     * live mark itself is drawn either way. An author whose status ended while
     * the post sat in a list also goes to [onAuthorTap]: the check is repeated
     * at tap time (see `avatarTapOpensLiveCard`).
     */
    val onLiveAvatarTap: ((AuthorUi) -> Unit)? = null,
    /**
     * The card of an embedded feed, list, starter pack or labeler was tapped.
     * `null` (the default) leaves the card without a tap target, so the gesture
     * falls through to [onTap], same as [onQuotedPostTap].
     */
    val onRecordCardTap: ((EmbedUi.RecordCard) -> Unit)? = null,
    /**
     * Subscribe or Subscribed was tapped on the card of a standard.site article or
     * publication the post links to. `null` (the default) leaves the button out.
     */
    val onSubscribe: ((PostUi) -> Unit)? = null,
) {
    public companion object {
        /**
         * Stable no-op singleton. Use as the default value where a PostCard
         * call site is preview / placeholder / non-interactive — re-using
         * this instance is the difference between PostCard skipping
         * recomposition and rebuilding on every parent change.
         *
         * `data class` defaults like `PostCallbacks()` create a new instance
         * (with new lambda identities) per call, so `default == default` is
         * `false`. The singleton fixes that — `None == None` is true, and
         * Compose's stability inference can skip the row.
         */
        public val None: PostCallbacks = PostCallbacks()
    }
}
