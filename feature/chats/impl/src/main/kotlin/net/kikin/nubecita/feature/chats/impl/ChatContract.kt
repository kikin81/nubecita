package net.kikin.nubecita.feature.chats.impl

import androidx.compose.runtime.Immutable
import io.github.kikin81.atproto.app.bsky.richtext.Facet
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.feature.chats.impl.data.DELETED_ACCOUNT_HANDLE
import kotlin.time.Instant

/**
 * Identity of the open conversation, branched by kind. Direct = the single other
 * member (today's behavior); Group = the group's name + members for the AvatarGroup
 * facepile. Consumed by the Chat thread TopAppBar (wired in a later task).
 */
@Immutable
sealed interface ChatHeader {
    @Immutable
    data class Direct(
        val did: String,
        val handle: String,
        val displayName: String?,
        val avatarUrl: String?,
    ) : ChatHeader {
        /** Whether the other user's account no longer exists. See [DELETED_ACCOUNT_HANDLE]. */
        val isDeletedAccount: Boolean get() = handle == DELETED_ACCOUNT_HANDLE
    }

    @Immutable
    data class Group(
        val name: String,
        val members: ImmutableList<AuthorUi>,
        // Accurate roster size from getConvoMembers; null until loaded → fall back to members.size.
        val memberCount: Int? = null,
    ) : ChatHeader
}

/**
 * MVI state for the Chat thread screen. Mirrors `ChatsScreenViewState` shape: one
 * sealed [ChatLoadStatus] sum carries the lifecycle; `isRefreshing` is the only
 * flag that may coexist with `Loaded` and lives inside that variant.
 *
 * The kind-aware [header] (Direct vs Group) is set after the convo loads — it is
 * `null` during the initial Loading composition — and drives the TopAppBar.
 * [canPost] gates the composer (a read-only convo disables send); it defaults to
 * `true` so the composer is enabled the moment a postable convo resolves.
 */
data class ChatScreenViewState(
    val header: ChatHeader? = null,
    val canPost: Boolean = true,
    /**
     * A pending message request: the bottom bar shows the accept surface instead
     * of the composer, so a reply cannot be sent before the request is accepted.
     * Read from the loaded convo's status, never from the caller that navigated
     * here, so a deep link or notification tap is correct too (nubecita-1ts5).
     */
    val isRequest: Boolean = false,
    /** An `acceptConvo` call is outstanding; the accept button shows its loading state. */
    val isAcceptInFlight: Boolean = false,
    val status: ChatLoadStatus = ChatLoadStatus.Loading,
    val isSendEnabled: Boolean = false,
    // The message the composer is currently replying to (from a long-press "Reply"),
    // or null when composing a fresh message. Drives the composer's reply banner.
    val replyingTo: RepliedMessageUi? = null,
) : UiState

sealed interface ChatLoadStatus {
    data object Loading : ChatLoadStatus

    data class Loaded(
        val items: ImmutableList<ThreadItem> = persistentListOf(),
        val isRefreshing: Boolean = false,
    ) : ChatLoadStatus

    data class InitialError(
        val error: ChatError,
    ) : ChatLoadStatus
}

sealed interface ChatError {
    data object Network : ChatError

    data object NotEnrolled : ChatError

    /** `resolveConvo` couldn't find or open a convo for the peer DID. */
    data object ConvoNotFound : ChatError

    /**
     * Peer cannot accept a DM from the signed-in viewer. Covers two
     * `getConvoForMembers` wire codes that produce the same UX outcome:
     *
     * - `MessagesDisabled` — recipient turned off incoming DMs entirely
     *   (`associated.chat.allowIncoming = "none"`).
     * - `NotFollowedBySender` — recipient accepts only follows-only DMs
     *   and the chat appview's view of the follow graph does not show
     *   them following the viewer at request time. The Profile screen's
     *   `canMessage` gate hides the button when `viewer.followedBy` is
     *   non-null, so this branch typically only fires on appview lag
     *   against the follow graph.
     *
     * Retry would never succeed for either; the error renders without
     * a Retry affordance.
     */
    data object MessagesDisabled : ChatError

    /** Group is at the 50-member cap (addMembers `MemberLimitReached`). */
    data object GroupFull : ChatError

    /** Can only add people who follow the actor (addMembers `NotFollowedBySender`). */
    data object FollowRequiredToAdd : ChatError

    /** Viewer lacks the role to manage members (`InsufficientRole`). */
    data object InsufficientPermission : ChatError

    /** The invite link's code is invalid, expired, or the owner disabled the link. */
    data object InvalidInviteLink : ChatError

    /** The group's join rule requires the owner to follow the joiner. */
    data object FollowRequiredToJoin : ChatError

    /** The joiner was removed from this group and cannot rejoin via a link. */
    data object CannotRejoin : ChatError

    data class Unknown(
        val cause: String?,
    ) : ChatError
}

/**
 * Flat sealed list of items rendered by the thread `LazyColumn`. The mapper
 * emits this newest-first; `LazyColumn(reverseLayout = true)` then renders
 * bottom-to-top so the freshest message lands at the screen bottom.
 *
 * `runIndex` is OLDEST-first within the run: the oldest message of a run gets
 * `runIndex = 0` (top of run on screen with reverseLayout); the newest gets
 * `runCount - 1` (bottom of run on screen).
 *
 * `sender` carries the resolved sender profile for GROUP incoming rows — the
 * wire `MessageView` only carries the sender DID, so the profile is JOINED from
 * the group's loaded members and threaded through `toThreadItems`. It is `null`
 * in 1:1 (direct) threads and for the viewer's own (outgoing) messages, both of
 * which render bare (no avatar / name).
 */
@Immutable
sealed interface ThreadItem {
    val key: String

    data class Message(
        val message: MessageUi,
        val runIndex: Int,
        val runCount: Int,
        val showAvatar: Boolean,
        val sender: AuthorUi? = null,
    ) : ThreadItem {
        override val key: String get() = "msg-${message.id}"
    }

    data class DaySeparator(
        val epochDay: Long,
        val label: String,
    ) : ThreadItem {
        override val key: String get() = "sep-$epochDay"
    }
}

/**
 * One message in a chat thread.
 *
 * [embed] carries the rendered record-embed payload when the wire
 * `MessageView.embed` resolved to `app.bsky.embed.record#view`. The
 * chat lexicon (`chat.bsky.convo.defs#messageView.embed`) only admits
 * the record-embed variant — external links, images, and video are
 * not part of the chat wire format and are not transmittable at all.
 * That constraint is why `embed` is typed as
 * [EmbedUi.RecordOrUnavailable] (Record, RecordCard, RecordUnavailable) rather
 * than the broader [EmbedUi].
 *
 * It also means a DM can never carry a rich link preview: there is no
 * external-embed member to put one in. An external URL travels as
 * [text] plus a link [facets] entry, and renders as a tappable link
 * rather than a card. That is a protocol limit, not a missing feature —
 * fetching link metadata client-side would hit every URL anyone sends
 * you and still show nothing to other clients (nubecita-io24).
 */
@Immutable
data class MessageUi(
    val id: String,
    val senderDid: String,
    val isOutgoing: Boolean,
    val text: String,
    /**
     * Richtext annotations over [text] — `@handle` mentions and URLs — carried
     * verbatim from the wire `MessageView.facets`. DMs facet exactly like posts
     * do; the field was simply being dropped by the mapper, which is why links
     * rendered as inert text (nubecita-io24.1).
     *
     * Byte offsets are **UTF-8**, not UTF-16 char indices — see
     * [net.kikin.nubecita.core.posting.FacetExtractor] for the conversion
     * contract. Renderers must not index [text] with them directly.
     *
     * Empty for messages sent before nubecita attached facets, and for other
     * clients that omit them. Renderers should treat an empty list as "the
     * server told us nothing", not as "there is nothing here" — the bubble
     * grew a regex fallback for exactly that case in a later change.
     */
    val facets: ImmutableList<Facet> = persistentListOf(),
    val isDeleted: Boolean,
    val sentAt: Instant,
    val embed: EmbedUi.RecordOrUnavailable? = null,
    val reactions: ImmutableList<ReactionUi> = persistentListOf(),
    val sendStatus: MessageSendStatus = MessageSendStatus.Sent,
    val replyTo: RepliedMessageUi? = null,
)

/**
 * Compact snapshot of the message a [MessageUi] replies to, for the in-thread
 * reply-preview card and the composer's "replying to" banner. Mapped from the wire
 * `MessageView.replyTo` (a `MessageViewReplyToUnion`): the `MessageView` /
 * `DeletedMessageView` members carry content; the `MessageBeforeUserJoinedGroupView`
 * marker (and unknown forward-compat members) map to `null` — nothing to preview.
 *
 * [isFromViewer] lets the UI label the quote ("You" vs the sender) without a second
 * DID→profile lookup. [senderName] is the quoted author's resolved display name,
 * filled once by the ViewModel when the reply target is captured (from the loaded
 * header / member roster) so the UI never re-derives it per recomposition; it is
 * `null` when unresolvable (e.g. an in-list preview mapped from the wire, whose
 * nested `MessageView.sender` carries only a DID) or when [isFromViewer] makes it
 * unnecessary. [text] is empty for a [isDeleted] target (rendered as the deleted
 * placeholder).
 */
@Immutable
data class RepliedMessageUi(
    val id: String,
    val senderDid: String,
    val text: String,
    val isDeleted: Boolean = false,
    val isFromViewer: Boolean = false,
    val senderName: String? = null,
)

/** A message reaction aggregated by emoji: how many reacted, and whether the viewer did. */
@Immutable
data class ReactionUi(
    val emoji: String,
    val count: Int,
    val reactedByViewer: Boolean,
)

/**
 * Per-message send lifecycle for outgoing (composed) messages. Server-fetched
 * messages from `getMessages` are always [Sent] (the default), so the read path
 * and all existing fixtures are unaffected. The composer's optimistic echo
 * starts [Sending]; a confirmed server echo reconciles to [Sent]; a failed send
 * flips to [Failed] (inline retry UX is a follow-up — child D).
 */
enum class MessageSendStatus {
    Sending,
    Sent,
    Failed,
}

sealed interface ChatEvent : UiEvent {
    data object Refresh : ChatEvent

    /**
     * The thread is on screen with the app foregrounded (lifecycle STARTED). Starts the live
     * `getLog` poll that pulls in incoming messages; [ScreenStopped] stops it.
     */
    data object ScreenStarted : ChatEvent

    data object ScreenStopped : ChatEvent

    data object RetryClicked : ChatEvent

    data object BackPressed : ChatEvent

    /** User tapped send (or pressed the IME Send action) with non-blank composer text. */
    data object Send : ChatEvent

    /**
     * User tapped the inline retry affordance on a `Failed` outgoing row.
     * [tempId] is the optimistic row's client temp id (`local:<n>`); the VM
     * flips that row back to `Sending` and re-issues `sendMessage` with its
     * text. A no-op if the row no longer exists or isn't `Failed`.
     */
    data class RetrySend(
        val tempId: String,
    ) : ChatEvent

    /**
     * User tapped the quoted-post embed under a message bubble. The VM
     * translates this to [ChatEffect.NavigateToPost] so the screen can
     * push `PostDetailRoute(postUri = quotedPostUri)` onto the active
     * tab's back stack.
     */
    data class QuotedPostTapped(
        val quotedPostUri: String,
    ) : ChatEvent

    /** User tapped the card of a feed, list, starter pack or labeler under a message bubble. */
    data class RecordCardTapped(
        val card: EmbedUi.RecordCard,
    ) : ChatEvent

    /**
     * User tapped an `@mention` inside a message body. Carries the mentioned
     * account's DID (from the facet, not a handle lookup), which the VM turns
     * into [ChatEffect.NavigateToProfile].
     */
    data class MentionTapped(
        val did: String,
    ) : ChatEvent

    /** User tapped a `#tag` / `$cashtag` inside a message body. */
    data class TagTapped(
        val tag: String,
    ) : ChatEvent

    /** User tapped "Group details" in the thread overflow menu (group convos only). */
    data object GroupDetailsTapped : ChatEvent

    /** Accept the pending message request this thread is showing. */
    data object AcceptRequest : ChatEvent

    /** Toggle the viewer's [emoji] reaction on the message with [messageId] (chip tap or picker pick). */
    data class ToggleReaction(
        val messageId: String,
        val emoji: String,
    ) : ChatEvent

    /**
     * User picked "Reply" from a message's long-press menu. The VM captures the
     * target as [ChatScreenViewState.replyingTo] so the composer shows the reply
     * banner and the next [Send] carries the reply reference.
     */
    data class ReplyTo(
        val messageId: String,
    ) : ChatEvent

    /** User dismissed the composer reply banner (the ✕); clears [ChatScreenViewState.replyingTo]. */
    data object CancelReply : ChatEvent
}

sealed interface ChatEffect : UiEffect {
    /** Push the post-detail screen for the tapped quoted-post URI. */
    data class NavigateToPost(
        val postUri: String,
    ) : ChatEffect

    /** Open what a tapped record card stands for: one of the app's screens, or a browser tab. */
    data class OpenRecordCard(
        val card: EmbedUi.RecordCard,
    ) : ChatEffect

    /** Push the profile screen for a tapped `@mention`. */
    data class NavigateToProfile(
        val did: String,
    ) : ChatEffect

    /** Push the Hashtag screen for a tapped `#tag`. */
    data class NavigateToHashtag(
        val tag: String,
    ) : ChatEffect

    /** Push the group-details screen for the open group convo. */
    data class NavigateToGroupDetails(
        val convoId: String,
    ) : ChatEffect

    /**
     * A send (or retry) failed. Surfaced once as a transient snackbar by the
     * screen's effect collector; the sticky failure also lives on the row's
     * `Failed` [MessageSendStatus] with an inline retry affordance. The
     * [error] reuses the thread-load [ChatError] taxonomy via `toChatError`.
     */
    data class ShowSendError(
        val error: ChatError,
    ) : ChatEffect

    /**
     * Accepting the pending request failed. Transient snackbar only — the accept
     * surface stays exactly as it was, so re-tapping accept IS the retry and no
     * sticky error state is needed.
     */
    data object ShowAcceptError : ChatEffect

    /** An add/remove-reaction call failed; the optimistic change was rolled back. Surface a transient snackbar. */
    data object ShowReactionError : ChatEffect
}
