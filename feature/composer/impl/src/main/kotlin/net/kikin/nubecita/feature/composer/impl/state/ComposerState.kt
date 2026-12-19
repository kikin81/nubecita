package net.kikin.nubecita.feature.composer.impl.state

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.core.drafts.DraftContent
import net.kikin.nubecita.core.drafts.DraftMedia
import net.kikin.nubecita.core.posting.PostAudience
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.data.models.AuthorUi

/**
 * Flat, UI-ready state for the unified composer screen.
 *
 * The composer holds a thread: [posts] is a non-empty list of per-post state
 * ([ComposerPostState]), and everything else here is thread-wide (languages,
 * audience, reply target, drafts, submit status, typeahead, edit mode). Edit
 * mode always holds exactly one post.
 *
 * Per the repo's MVI conventions:
 * - **Independent flags** live as flat fields. Composables read them
 *   directly without a `when` on a sum-type wrapper.
 * - **Mutually-exclusive lifecycles** ([submitStatus],
 *   [replyParentLoad], [typeahead]) are sealed status sums — the
 *   type system forbids invalid combinations like "Submitting AND
 *   Error".
 *
 * No `Async<T>` / `Result<T>` wrappers. No remote-data sum at the UI
 * boundary.
 *
 * **Text ownership exception.** Each post's text and selection live in
 * its editor's Compose `TextFieldState` (`ComposerViewModel.textFieldState(postId)`),
 * NOT on this state object. This is a deliberate, editor-only departure
 * from the MVI baseline — see `ComposerViewModel`'s Kdoc and
 * `openspec/changes/add-composer-mention-typeahead/design.md` for the
 * rationale (round-trip elimination → no IME cursor lag). Each post's
 * grapheme count and over-limit flag ARE projected onto [ComposerPostState]
 * so the UI gates keep reading them via the standard MVI shape.
 *
 * @property posts The thread's posts in order. Never empty.
 * @property activePostId The post toolbar events act on and the counter shows.
 * @property replyToUri Copied from `ComposerRoute.replyToUri` at VM
 *   init time. `null` in new-post mode; non-null in reply mode.
 *   Stored as `String` (matching the NavKey's String shape) — the
 *   eventual `ParentFetchSource` lifts to `AtUri` at the call site
 *   to the atproto runtime.
 * @property replyParentLoad Reply-mode parent-fetch lifecycle.
 *   `null` in new-post mode; non-null and starts in
 *   `ParentLoadStatus.Loading` in reply mode, transitioning to
 *   `Loaded` or `Failed`.
 * @property submitStatus Submit-flow lifecycle. Defaults to
 *   `ComposerSubmitStatus.Idle`.
 * @property typeahead `@`-mention typeahead lifecycle for the active post.
 *   Defaults to `TypeaheadStatus.Idle`. Independent of [submitStatus] and
 *   [replyParentLoad] — the user can be typing into the field while
 *   the parent post is still loading, etc. Driven by the active editor's
 *   `snapshotFlow` collector; transitions occur outside the
 *   `handleEvent` reducer path.
 */
internal data class ComposerState(
    val posts: ImmutableList<ComposerPostState> = persistentListOf(ComposerPostState(id = FIRST_POST_ID)),
    val activePostId: String = FIRST_POST_ID,
    val replyToUri: String? = null,
    val replyParentLoad: ParentLoadStatus? = null,
    /**
     * BCP-47 language tags, written on every post, chosen by the user via the
     * language chip + picker. `null` means "user has not touched the
     * picker; let `PostingRepository.createPost` derive the device-
     * locale default per `nubecita-wtq.12`'s contract." A non-null
     * list (including the empty list) is an explicit caller override
     * passed through verbatim.
     *
     * Typed as [ImmutableList] for the same reason the attachments are —
     * Compose stability + defense against post-set mutation by a
     * caller still holding a reference to the original list. The VM's
     * reducer for `LanguageSelectionConfirmed` normalizes incoming
     * `List<String>` events to `ImmutableList` at the state boundary.
     */
    val selectedLangs: ImmutableList<String>? = null,
    /**
     * Who may reply / quote this (top-level) post. Seeded at VM init from the
     * synced [net.kikin.nubecita.core.posting.PostAudience] default and updated
     * by `AudienceSelectionConfirmed`. Passed to `createPost`; the audience chip
     * reads it for its "Visible to all" / "Interaction limited" label and is
     * hidden entirely in reply mode ([replyToUri] non-null).
     */
    val audience: PostAudience = PostAudience.DEFAULT,
    val submitStatus: ComposerSubmitStatus = ComposerSubmitStatus.Idle,
    val typeahead: TypeaheadStatus = TypeaheadStatus.Idle,
    /**
     * The image or video whose alt text is being edited, or `null` when the
     * alt editor is closed. A non-null value swaps the composer body for the
     * alt editor layer (a paged editor opened at the target's index). The
     * editor and the composer body are mutually exclusive, so the attachment
     * row's mutations (add / remove / reorder) never race the editor.
     */
    val altEditTarget: AltEditTarget? = null,
    /**
     * The signed-in account the post goes out from, shown beside the text field.
     * Null only while signed out (the composer is never reachable then).
     */
    val author: AuthorUi? = null,
    /**
     * The saved draft this composer was loaded from or last saved to, or
     * `null` for a composer that has no draft yet. `Save draft` updates it and
     * `Post` hands it to the outgoing post so it is deleted once the post is sent.
     */
    val draftId: String? = null,
    /**
     * The content as it was loaded from [draftId] or last saved to it. Compared
     * with the current content to tell an untouched draft (closes without
     * asking) from an edited one.
     */
    val loadedDraft: DraftContent? = null,
    /**
     * How many posts [draftId] had when it was opened or last saved; `null`
     * with no draft. A save passes it on, so a draft another device changed
     * since is not overwritten.
     */
    val openedDraftPostCount: Int? = null,
    /** Where the loaded draft's images and video are. */
    val draftMedia: DraftMedia = DraftMedia.None,
    /**
     * The user chose to remove the media another device saved with this draft.
     * The next save drops it; until then the draft on the account still has it.
     */
    val dropOtherDeviceMedia: Boolean = false,
    /**
     * The viewer's own post being edited, or `null` outside edit mode. Edit
     * mode changes only the text and languages: media, drafts and the
     * audience are off.
     */
    val editPostUri: String? = null,
    /** Edit mode's load lifecycle; `null` outside edit mode. */
    val editLoad: EditLoadStatus? = null,
) : UiState {
    /**
     * The post toolbar events act on. Every reducer keeps [activePostId] naming
     * a post in the same write that changes [posts]; should a composable ever
     * see the two out of step anyway, this falls back to the first post rather
     * than throwing.
     */
    val activePost: ComposerPostState
        get() = posts.firstOrNull { it.id == activePostId } ?: posts.first()

    /**
     * Another post can be added: below the thread limit, not editing, nothing in
     * flight, and not already posted (the composer is closing).
     */
    val canAddPost: Boolean
        get() =
            posts.size < PostingRepository.MAX_THREAD_POSTS &&
                !isEditing &&
                !submitStatus.isBusy &&
                submitStatus !is ComposerSubmitStatus.Success

    /** More than one post: the composer is writing a thread. */
    val isThread: Boolean
        get() = posts.size > 1
}

/** The id of the composer's first post. */
internal const val FIRST_POST_ID = "p1"

/** True while editing an existing post rather than writing a new one. */
internal val ComposerState.isEditing: Boolean
    get() = editPostUri != null
