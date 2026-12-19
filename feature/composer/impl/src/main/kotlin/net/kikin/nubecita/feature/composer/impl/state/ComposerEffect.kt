package net.kikin.nubecita.feature.composer.impl.state

import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.drafts.DraftError
import net.kikin.nubecita.core.posting.ComposerError

/**
 * One-shot effects emitted by the composer VM. Collected once in the
 * screen's outermost composable via a single `LaunchedEffect`. Per
 * the MVI convention, navigation flows through here (NOT through a
 * `Hilt`-injected navigator) because the screen-side
 * `LocalMainShellNavState` is reachable only via `CompositionLocal`,
 * which a ViewModel can't access.
 */
internal sealed interface ComposerEffect : UiEffect {
    /**
     * Pop the composer from its host. At Compact width, the screen
     * Composable invokes `LocalMainShellNavState.current.removeLast()`.
     * At Medium/Expanded width, the screen Composable transitions
     * the `MainShell`-scoped composer-launcher state holder to
     * `Closed`.
     */
    data object NavigateBack : ComposerEffect

    /**
     * Show a transient error message (typically a Snackbar). Carries
     * the typed [ComposerError] from `:core:posting`; the screen
     * Composable maps each variant to a string resource pre-resolved
     * at composition time, matching `FeedEffect.ShowError(error: FeedError)`
     * and `PostDetailEffect.ShowError(error: PostDetailError)`. That
     * pattern keeps locale + dark-mode changes participating in
     * recomposition (the `LocalContextGetResourceValueCall` lint
     * gate) without forcing the VM to know anything about Android
     * resources.
     *
     * Sticky error state, if a future screen needs it, would go into
     * the flat state explicitly (e.g. `errorBanner: String? = null`)
     * — the default is non-sticky snackbar via this effect.
     */
    data class ShowError(
        val error: ComposerError,
    ) : ComposerEffect

    /**
     * The post was handed to `OutgoingPostStore`, which sends it in the
     * application scope and shows it on the feed, the profile and its thread
     * while it sends. The host closes the composer; a send failure surfaces on
     * those surfaces, not here.
     */
    data object Submitted : ComposerEffect

    /**
     * Attaching a video cleared the photos, GIF or link card that were there.
     *
     * Not a [ShowError] — nothing went wrong. The composer just did something
     * the user did not explicitly ask for, and a user who picked six items and
     * sees one appear cannot otherwise tell a deliberate constraint from a bug.
     *
     * A typed variant rather than a string resource, matching how every
     * [ShowError] cause is resolved: the host pre-resolves the copy at
     * composition time so locale changes participate in recomposition.
     */
    data object VideoReplacedOtherMedia : ComposerEffect

    /**
     * Some or all of a paste ([ComposerEvent.PasteImages]) wasn't attached.
     * The host maps [reason] to a Snackbar string; without it a paste that
     * adds nothing is indistinguishable from a paste that never happened.
     */
    data class PasteNotAdded(
        val reason: PasteRejection,
    ) : ComposerEffect

    /**
     * Saving the post-audience as the account default failed. The local audience
     * selection still stands (the picker's choice is applied to this post); only
     * the synced "save for next time" didn't persist. The screen surfaces a
     * non-blocking Snackbar. No payload — a single generic string suffices.
     */

    data object ShowAudienceSaveError : ComposerEffect

    /**
     * Move the keyboard focus to the post [postId]'s text field and bring it
     * into view: a post was added, or the active post was removed and another
     * took its place. Focus belongs to the screen, so the ViewModel asks.
     */
    data class FocusPost(
        val postId: String,
    ) : ComposerEffect

    /**
     * Deleting the post [postId] would throw away what it holds: ask first.
     * The screen shows the confirmation and sends
     * [ComposerEvent.ConfirmRemovePost] on yes.
     */
    data class ShowRemovePostDialog(
        val postId: String,
    ) : ComposerEffect

    /** The draft is on the account; the screen closes the composer. */
    data object DraftSaved : ComposerEffect

    /** Saving the draft failed. The composer stays open with the post intact. */
    data class ShowDraftError(
        val error: DraftError,
    ) : ComposerEffect
}
