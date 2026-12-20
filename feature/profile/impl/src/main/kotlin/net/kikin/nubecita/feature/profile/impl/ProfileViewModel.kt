package net.kikin.nubecita.feature.profile.impl

import androidx.lifecycle.viewModelScope
import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import io.github.kikin81.atproto.runtime.XrpcError
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.PersistentMap
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.actors.MuteRepository
import net.kikin.nubecita.core.analytics.ActorAction
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.InteractActor
import net.kikin.nubecita.core.analytics.PostSurface
import net.kikin.nubecita.core.auth.NoSessionException
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.auth.signIns
import net.kikin.nubecita.core.auth.viewerIsGuest
import net.kikin.nubecita.core.billing.EntitlementRepository
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.posting.OutgoingPostStore
import net.kikin.nubecita.core.posting.toUi
import net.kikin.nubecita.core.postinteractions.PostInteractionHandler
import net.kikin.nubecita.core.postinteractions.PostInteractionState
import net.kikin.nubecita.core.postinteractions.PostInteractionsCache
import net.kikin.nubecita.core.postinteractions.mergeInteractionState
import net.kikin.nubecita.core.posts.PostRepository
import net.kikin.nubecita.core.profile.SignedInOnlyProfileException
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.OutgoingPostUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.designsystem.component.PostOverflowAction
import net.kikin.nubecita.feature.livenow.api.LiveNow
import net.kikin.nubecita.feature.moderation.api.Report
import net.kikin.nubecita.feature.profile.api.EditProfile
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.profile.api.ProfileConnections
import net.kikin.nubecita.feature.profile.api.ProfileConnectionsTab
import net.kikin.nubecita.feature.profile.impl.data.ConnectionFollowStore
import net.kikin.nubecita.feature.profile.impl.data.ProfileHeaderWithViewer
import net.kikin.nubecita.feature.profile.impl.data.ProfileRepository
import net.kikin.nubecita.feature.profile.impl.data.ProfileTabPage
import net.kikin.nubecita.feature.profile.impl.data.dedupeByKey
import net.kikin.nubecita.feature.profile.impl.data.isDefinitiveProfileGone
import net.kikin.nubecita.feature.search.api.Hashtag
import net.kikin.nubecita.feature.videos.api.VideoFeed
import java.io.IOException
import kotlin.time.Clock

/**
 * Presenter for the Profile screen — both own (`handle = null`) and
 * other-user (`handle = "..."`) variants share this one class.
 *
 * On construction, kicks off **four concurrent loads** on another
 * user's profile (header + Posts + Replies + Media), or **five** on the
 * own profile (the extra own-profile-only Likes tab, getActorLikes) —
 * per `openspec/.../design.md` Decision 3 (eager fetch beats
 * lazy-on-tab-select for the wireframes' visual model and for
 * tab-switch latency). Each load updates its own state field
 * independently; one tab failure does NOT mask sibling successes (per
 * the spec's `Per-tab independent failure` scenario).
 *
 * `Profile(handle = null)` resolves to the authenticated user's DID
 * via `:core:auth`'s [SessionStateProvider]. The repository takes a
 * non-null `actor: String` — the auth-aware resolution stays in the
 * VM so the repository remains pure (sets us up for future
 * multi-account support, see Bead C's brainstorming note).
 */
@HiltViewModel(assistedFactory = ProfileViewModel.Factory::class)
internal class ProfileViewModel
    @AssistedInject
    constructor(
        @Assisted private val route: Profile,
        private val repository: ProfileRepository,
        private val sessionStateProvider: SessionStateProvider,
        private val postInteractionsCache: PostInteractionsCache,
        private val entitlementRepository: EntitlementRepository,
        private val analytics: AnalyticsClient,
        private val muteRepository: MuteRepository,
        private val handler: PostInteractionHandler,
        // Resolves the profile's pinned-post strongRef into a full post for display.
        private val postRepository: PostRepository,
        private val outgoingPostStore: OutgoingPostStore,
        private val followStore: ConnectionFollowStore,
    ) : MviViewModel<ProfileScreenViewState, ProfileEvent, ProfileEffect>(
            ProfileScreenViewState(
                handle = route.handle,
                ownProfile = route.handle == null,
            ),
        ),
        PostInteractionHandler by handler {
        @AssistedFactory
        interface Factory {
            fun create(route: Profile): ProfileViewModel
        }

        /**
         * Per-tab pagination guard. Tracks the in-flight `LoadMore`
         * coroutine for each tab so repeated `LoadMore` events
         * (e.g. fast-scrolling near the end of a list) don't fan
         * out into multiple concurrent `fetchTab` calls with the
         * same cursor. Cleared in the success / failure branches.
         */
        private val activeLoadMoreJobs = mutableMapOf<ProfileTab, Job>()

        /**
         * Per-tab initial-load guard. Tracks the in-flight initial
         * `fetchTab` (from `init`, `RetryTab`, or a refresh routed
         * to the initial-load path). Rapid Retry taps would
         * otherwise fan out into concurrent fetches and the
         * later-completed-but-stale request could overwrite a
         * successful one — flipping the tab back into
         * `InitialError`. Cancelling the prior job on a new
         * initial-load call enforces single-flight semantics.
         */
        private val activeInitialLoadJobs = mutableMapOf<ProfileTab, Job>()

        /**
         * In-flight verifier resolution, if any. Cancelled before a new resolve
         * or when the ref set empties, so a stale resolve can never repopulate
         * [ProfileScreenViewState.verifiers] after the refs it targeted are gone.
         */
        private var verifierResolveJob: Job? = null
        private var pinnedPostResolveJob: Job? = null

        // The URI the in-flight pinned-post resolve is fetching, so a cache
        // emission (the resolve itself seeds the cache) can't re-trigger it.
        private var pinnedPostResolveTarget: String? = null

        // A pinned URI whose resolve failed (offline, deleted). Not retried on
        // cache emissions — only when the header reloads — so a failure can't
        // turn every like / page seed into another getPost (battery).
        private var pinnedPostFailedUri: String? = null

        /**
         * The [VerifierRef] set the in-flight [verifierResolveJob] is resolving,
         * or `null` when idle. Single-flight is keyed on this, not a blanket
         * loading flag: a tap whose refs match the in-flight set is a no-op, but a
         * tap after the header's refs changed cancels the stale resolve and starts
         * a fresh one so [ProfileScreenViewState.verifiers] tracks the latest refs.
         */
        private var resolvingVerifierRefs: ImmutableList<VerifierRef>? = null

        init {
            // Bind the handler to Profile surface and this VM's scope first.
            handler.bind(PostSurface.Profile, viewModelScope)

            // Own profile: what the user just submitted, until a loaded page
            // includes it — top-level posts on the Posts tab, replies on Replies.
            combine(
                outgoingPostStore.posts,
                uiState.map { OwnTabsSnapshot(it.ownProfile, it.loadedPostIds(), it.loadedReplyIds()) }.distinctUntilChanged(),
            ) { outgoing, tabs ->
                if (!tabs.own) {
                    persistentListOf<OutgoingPostUi>() to persistentListOf()
                } else {
                    val (replies, posts) = outgoing.partition { it.replyToUri != null }
                    posts.filter { it.post.id !in tabs.posts }.map { it.toUi() }.toImmutableList() to
                        replies.filter { it.post.id !in tabs.replies }.map { it.toUi() }.toImmutableList()
                }
            }.distinctUntilChanged()
                .onEach { (posts, replies) -> setState { copy(outgoingPosts = posts, outgoingReplies = replies) } }
                .launchIn(viewModelScope)

            // Mirror handler tap-markers into ProfileScreenViewState so
            // ProfileScreenContent can animate the ±1 count transition before the
            // network resolves. Keeps lastLikeTapPostUri / lastRepostTapPostUri
            // on ProfileScreenViewState byte-identical for screenshot baseline parity.
            viewModelScope.launch {
                handler.tapMarkers.collect { markers ->
                    setState {
                        copy(
                            lastLikeTapPostUri = markers.lastLikeTapPostUri,
                            lastRepostTapPostUri = markers.lastRepostTapPostUri,
                        )
                    }
                }
            }

            val actor = resolveActor()
            if (actor == null) {
                sendEffect(ProfileEffect.ShowError(ProfileError.Unknown(NOT_SIGNED_IN_REASON)))
            } else {
                launchInitialLoads(actor)
            }
            // Atomic merge: reads + applies INSIDE setState so a concurrent
            // tab-append or refresh cannot clobber the cache snapshot between
            // the read and the write. The feed currently reads
            // postInteractionsCache.state.value OUTSIDE setState; nubecita-w4o9
            // will bring it up to this same atomic-reducer pattern.
            viewModelScope.launch {
                postInteractionsCache.state.collect { snapshot ->
                    setState { applyInteractions(snapshot) }
                    reconcilePinnedSlot(snapshot)
                }
            }
            // Mirror the viewer's Pro entitlement into flat state. isPro is a
            // hot StateFlow (starts false, never throws), so no .catch — we
            // just project each emission. The hero gates the badge on this
            // flag AND ownProfile (see ProfileScreenViewState.showSupporterBadge).
            entitlementRepository.isPro
                .onEach { isPro -> setState { copy(isProSupporter = isPro) } }
                .launchIn(viewModelScope)
            // When the user saves an edit to their OWN profile, refetch the
            // header so the new name/bio/avatar/banner replace the stale ones
            // under the (now-popped) editor. Only the own-profile screen can
            // receive a write, so other-actor screens skip this collector.
            if (uiState.value.ownProfile) {
                repository.ownProfileUpdates
                    .onEach { resolveActor()?.let(::launchHeaderLoad) }
                    .launchIn(viewModelScope)
            }
            // A guest who signs in with this profile open re-reads it as the
            // account, so the follow button and the posts' likes show. Each
            // read keeps what is on screen until its result arrives.
            sessionStateProvider
                .signIns()
                .onEach { refreshAfterSignIn() }
                .launchIn(viewModelScope)
        }

        override fun handleEvent(event: ProfileEvent) {
            when (event) {
                is ProfileEvent.TabSelected -> onTabSelected(event.tab)
                is ProfileEvent.RetryOutgoing -> outgoingPostStore.retry(event.localId)
                is ProfileEvent.DiscardOutgoing -> outgoingPostStore.discard(event.localId)
                is ProfileEvent.PostTapped -> sendEffect(ProfileEffect.NavigateToPost(event.postUri))
                is ProfileEvent.OnImageTapped ->
                    sendEffect(ProfileEffect.NavigateToMediaViewer(event.post.id, event.imageIndex))
                is ProfileEvent.OnQuotedImageTapped ->
                    sendEffect(ProfileEffect.NavigateToMediaViewer(event.quotedPostUri, event.imageIndex))
                is ProfileEvent.OnQuotedPostTapped ->
                    sendEffect(ProfileEffect.NavigateToPost(event.quotedPostUri))
                is ProfileEvent.OnMediaCellTapped ->
                    if (event.isVideo) {
                        sendEffect(
                            ProfileEffect.NavigateTo(
                                VideoFeed(startPostUri = event.postUri, authorDid = resolveActor()),
                            ),
                        )
                    } else {
                        sendEffect(ProfileEffect.NavigateToMediaViewer(event.postUri, imageIndex = 0))
                    }
                is ProfileEvent.OnVideoTapped ->
                    sendEffect(ProfileEffect.NavigateToVideoPlayer(event.postUri))
                is ProfileEvent.HandleTapped -> onHandleTapped(event.handle)
                is ProfileEvent.ConnectionsTapped -> onConnectionsTapped(event.tab)
                is ProfileEvent.TagTapped -> sendEffect(ProfileEffect.NavigateTo(Hashtag(event.tag, event.author)))
                ProfileEvent.Refresh -> onRefresh()
                is ProfileEvent.LoadMore -> onLoadMore(event.tab)
                is ProfileEvent.RetryTab -> onRetryTab(event.tab)
                ProfileEvent.FollowTapped -> onFollowTapped()
                ProfileEvent.HeroMuteTapped -> onHeroMuteTapped()
                ProfileEvent.EditTapped -> {
                    // Never edit from a cached header: the form would save its
                    // stale fields back over newer ones.
                    if (uiState.value.isShowingCachedHeader) return
                    // Only open the editor once the header has loaded. Navigating
                    // with a null header would open an EMPTY form, and a Save
                    // would write those blanks back, clearing the real name/bio.
                    // A brand-new account has a non-null header with null fields,
                    // so it still opens (correctly empty).
                    uiState.value.header?.let { header ->
                        sendEffect(
                            ProfileEffect.NavigateTo(
                                EditProfile(
                                    displayName = header.displayName,
                                    description = header.bio,
                                    avatarUrl = header.avatarUrl,
                                    bannerUrl = header.bannerUrl,
                                    // Required, not cosmetic: the editor writes its
                                    // pronouns back on save, so omitting them here
                                    // would erase them on any unrelated edit.
                                    pronouns = header.pronouns,
                                ),
                            ),
                        )
                    }
                }
                ProfileEvent.MessageTapped -> onMessageTapped()
                is ProfileEvent.StubActionTapped ->
                    sendEffect(ProfileEffect.ShowComingSoon(event.action))
                ProfileEvent.OnReportAccountRequested -> onReportAccountRequested()
                is ProfileEvent.LiveAvatarTapped -> onLiveAvatarTapped(event.postAuthor)
                ProfileEvent.SettingsTapped -> sendEffect(ProfileEffect.NavigateToSettings)
                ProfileEvent.BookmarksTapped -> sendEffect(ProfileEffect.NavigateToBookmarks)
                is ProfileEvent.OnPostOverflowAction -> onOverflowAction(event.post, event.action)
                ProfileEvent.VerificationBadgeTapped -> onVerificationBadgeTapped()
                ProfileEvent.VerificationSheetDismissed -> setState { copy(verificationSheetVisible = false) }
                ProfileEvent.LinksOverflowTapped -> setState { copy(linksSheetVisible = true) }
                ProfileEvent.LinksSheetDismissed -> setState { copy(linksSheetVisible = false) }
            }
        }

        /**
         * Open the verification explanation sheet and lazily resolve the verifier
         * DIDs → names on FIRST open only. Re-tapping after a successful load just
         * re-opens the sheet (the resolved list is cached in state). A load in
         * flight, or no verifiers to resolve, also skips the fetch — so the
         * common case (viewing a profile, never opening the sheet) issues zero
         * extra `getProfiles` calls.
         */
        private fun onVerificationBadgeTapped() {
            val refs = uiState.value.header?.verifierRefs ?: persistentListOf()
            if (refs.isEmpty()) {
                // No verifiers to resolve (e.g. a header refresh removed verification):
                // cancel any in-flight resolve and clear cached verifiers/loading/error
                // so the sheet never shows stale issuers or a perpetual spinner.
                verifierResolveJob?.cancel()
                verifierResolveJob = null
                resolvingVerifierRefs = null
                setState {
                    copy(
                        verificationSheetVisible = true,
                        verifiers = persistentListOf(),
                        resolvedVerifierRefs = persistentListOf(),
                        verifiersLoading = false,
                        verifiersError = false,
                    )
                }
                return
            }
            if (uiState.value.resolvedVerifierRefs == refs || resolvingVerifierRefs == refs) {
                // Already resolved for these exact refs (even to an empty list), or a
                // resolve for this same set is in flight — just show, no re-fetch.
                setState { copy(verificationSheetVisible = true) }
                return
            }
            // New/changed ref set → cancel any stale in-flight resolve (it targets refs
            // that are no longer current) and drop the old verifiers before resolving,
            // so a mismatched list can never show or land.
            verifierResolveJob?.cancel()
            resolvingVerifierRefs = refs
            setState {
                copy(
                    verificationSheetVisible = true,
                    verifiers = persistentListOf(),
                    verifiersLoading = true,
                    verifiersError = false,
                )
            }
            verifierResolveJob =
                viewModelScope.launch {
                    repository
                        .resolveVerifiers(refs)
                        .onSuccess { resolved ->
                            setState { copy(verifiers = resolved, resolvedVerifierRefs = refs, verifiersLoading = false) }
                        }.onFailure {
                            setState { copy(verifiersLoading = false, verifiersError = true) }
                        }
                    resolvingVerifierRefs = null
                }
        }

        /**
         * Profile-specific override: [PostOverflowAction.MuteAuthor] /
         * [PostOverflowAction.UnmuteAuthor] carry optimistic flag-flip mutations
         * across all three tab statuses and rollback on failure — identical to the
         * hero-mute path in [onHeroMuteTapped] but operating on per-post author DIDs.
         * All other overflow actions — including [PostOverflowAction.BlockAuthor]
         * (block→real in PR4 `nubecita-tgqv`) — are forwarded to the injected [handler]
         * which emits the appropriate [net.kikin.nubecita.core.postinteractions.InteractionEffect]
         * onto the channel consumed by [net.kikin.nubecita.core.postinteractions.ui.rememberPostInteractions].
         */
        override fun onOverflowAction(
            post: PostUi,
            action: PostOverflowAction,
        ) {
            // A guest's mute goes to the handler, which asks for sign-in.
            if (sessionStateProvider.viewerIsGuest) return handler.onOverflowAction(post, action)
            when (action) {
                PostOverflowAction.MuteAuthor -> {
                    val authorDid = post.author.did
                    setState { updateMutedByAuthor(authorDid, muted = true) }
                    viewModelScope.launch {
                        muteRepository
                            .muteActor(authorDid)
                            .onFailure {
                                setState { updateMutedByAuthor(authorDid, muted = false) }
                                sendEffect(ProfileEffect.ShowError(it.toProfileError()))
                            }
                    }
                }
                PostOverflowAction.UnmuteAuthor -> {
                    val authorDid = post.author.did
                    setState { updateMutedByAuthor(authorDid, muted = false) }
                    viewModelScope.launch {
                        muteRepository
                            .unmuteActor(authorDid)
                            .onFailure {
                                setState { updateMutedByAuthor(authorDid, muted = true) }
                                sendEffect(ProfileEffect.ShowError(it.toProfileError()))
                            }
                    }
                }
                else -> handler.onOverflowAction(post, action)
            }
        }

        // -- Internals ---------------------------------------------------------

        /**
         * Returns the actor (DID or handle) to pass to repository
         * calls. `route.handle` wins when non-null; otherwise reads
         * the current [SessionStateProvider.state] (synchronous —
         * profile screens only mount post-login per the outer
         * Navigator's contract). Returns null only in the edge
         * case where the session vanished between MainShell mount
         * and ProfileViewModel construction.
         */
        private fun resolveActor(): String? = route.handle ?: (sessionStateProvider.state.value as? SessionState.SignedIn)?.did

        private fun launchInitialLoads(actor: String) {
            launchHeaderLoad(actor)
            // The Likes tab (getActorLikes) is own-profile only — never eager-load
            // it for another actor (the pill isn't shown there either).
            ProfileTab.entries
                .filter { it != ProfileTab.Likes || uiState.value.ownProfile }
                .forEach { tab -> launchInitialTabLoad(actor, tab) }
        }

        private fun launchHeaderLoad(actor: String) {
            viewModelScope.launch {
                setState { copy(headerError = null) }
                // Cache-first: a profile opened before renders immediately from
                // Room; the fetch below always follows and replaces it. Only on
                // a first load — a refresh already has a header up.
                if (uiState.value.header == null) {
                    repository.cachedHeader(actor)?.let { cached ->
                        applyHeader(cached)
                        setState { copy(isShowingCachedHeader = true) }
                    }
                }
                repository
                    .fetchHeader(actor)
                    .onSuccess { result ->
                        applyHeader(result)
                        setState { copy(isShowingCachedHeader = false) }
                    }.onFailure { throwable ->
                        val error = throwable.toProfileError()
                        when {
                            // The profile is gone, or not for this reader: never
                            // leave it up from cache or from an earlier load.
                            throwable.isDefinitiveProfileGone() || throwable is SignedInOnlyProfileException ->
                                setState { copy(header = null, headerError = error, isShowingCachedHeader = false) }
                            // Transient failure over a header already on screen
                            // (cached or a previous load): keep it, say so.
                            uiState.value.header != null -> Unit
                            else -> setState { copy(headerError = error) }
                        }
                        sendEffect(ProfileEffect.ShowError(error))
                    }
            }
        }

        private fun applyHeader(result: ProfileHeaderWithViewer) {
            val previousRef = uiState.value.header?.pinnedPost
            val replacingCached = uiState.value.isShowingCachedHeader
            setState {
                copy(
                    header = result.header,
                    viewerRelationship =
                        if (ownProfile) ViewerRelationship.Self else result.viewerRelationship,
                )
            }
            // The fresh header replacing a cached one usually points at the same
            // pinned post: don't cancel and refetch a resolve that's loaded or in
            // flight. A failed resolve (nothing loaded, nothing running) still
            // retries, and an ordinary refresh still refetches.
            val ref = result.header.pinnedPost
            val sameRefSettled =
                replacingCached &&
                    ref != null &&
                    ref == previousRef &&
                    !uiState.value.ownProfile &&
                    (uiState.value.pinnedPost?.id == ref.uri || pinnedPostResolveJob?.isActive == true)
            if (!sameRefSettled) resolvePinnedPost(ref)
        }

        /**
         * Keep the pinned slot in step with a pin or unpin made from any surface
         * (nubecita-iwjz.2). The interaction cache holds a `pinOverride` for each
         * local pin write until the server agrees, so:
         * - a post by this profile's DID with `pinOverride == true` that isn't the
         *   slot's post becomes the slot (resolved by URI);
         * - the slot's post with `pinOverride == false` was unpinned → clear.
         * No new event stream: this rides the cache collector the tabs already use.
         */
        private fun reconcilePinnedSlot(
            snapshot: PersistentMap<String, PostInteractionState>,
            allowReveal: Boolean = true,
        ) {
            // Own profile only. The appview sets viewer.pinned solely on the
            // viewer's own posts (unset → false elsewhere), and only the viewer
            // can pin, so on anyone else's profile the header ref is the truth.
            if (!uiState.value.ownProfile) return
            val header = uiState.value.header ?: return
            val profileDid = header.did
            val current = uiState.value.pinnedPost
            // The post the slot should show: a pin the cache knows about for this
            // profile (a local write first), else the header's ref unless the cache
            // says it's no longer pinned. Recomputed from scratch on every emission,
            // so a rolled-back pin or unpin restores the slot too.
            val ownPinned =
                snapshot.entries.filter { (uri, state) ->
                    state.isPinned && !state.isDeleted && uri.atUriAuthority() == profileDid
                }
            val fromCache = (ownPinned.firstOrNull { it.value.pinOverride == true } ?: ownPinned.firstOrNull())?.key
            val fromHeader =
                header.pinnedPost?.uri?.takeIf { uri ->
                    snapshot[uri].let { state -> state == null || (state.isPinned && !state.isDeleted) }
                }
            val expected = fromCache ?: fromHeader
            when {
                // Nothing should be pinned: cancel any in-flight resolve too, even
                // with an empty slot — a pin rolled back mid-fetch must not land.
                expected == null -> {
                    pinnedPostResolveJob?.cancel()
                    pinnedPostResolveTarget = null
                    if (current != null) setState { copy(pinnedPost = null) }
                }
                expected != null &&
                    expected != current?.id &&
                    expected != pinnedPostResolveTarget &&
                    expected != pinnedPostFailedUri ->
                    // Reveal only a pin the viewer just made (a local override),
                    // not the header's pin or a rollback restoring it.
                    resolvePinnedPostUri(expected, reveal = allowReveal && snapshot[expected]?.pinOverride == true)
            }
        }

        /**
         * Resolve the profile's pinned-post strongRef into a full post for the top
         * of the Posts tab. A null ref (nothing pinned, or a header refresh that
         * cleared the pin) clears the slot; a resolve failure (deleted/dangling
         * post) leaves it null — the slot is omitted, never a blank or crashing
         * card. The resolved post is seeded into the interaction cache and merged
         * so its like/repost state stays consistent with the rest of the feed.
         */
        private fun resolvePinnedPost(ref: PinnedPostRef?) {
            // A header (re)load is the one place a previously failed resolve is retried.
            pinnedPostFailedUri = null
            if (uiState.value.ownProfile) {
                // Same cache-aware selection as cache updates, so a header fetched
                // before the appview indexed a local pin can't undo it. The header
                // is already in state here.
                // A reload is never a reveal.
                reconcilePinnedSlot(postInteractionsCache.state.value, allowReveal = false)
            } else {
                resolvePinnedPostUri(ref?.uri)
            }
        }

        private fun resolvePinnedPostUri(
            uri: String?,
            reveal: Boolean = false,
        ) {
            // Single-flight: cancel any in-flight resolution so a slower stale fetch
            // (from a rapid refresh / repeated ownProfileUpdates) can't land last and
            // overwrite a newer one.
            pinnedPostResolveJob?.cancel()
            if (uri == null) {
                pinnedPostResolveTarget = null
                setState { copy(pinnedPost = null) }
                return
            }
            pinnedPostResolveTarget = uri
            // Drop a now-stale slot immediately when the pinned target changed, so the
            // old post doesn't linger on screen while the new one resolves.
            if (uiState.value.pinnedPost?.id != uri) {
                setState { copy(pinnedPost = null) }
            }
            pinnedPostResolveJob =
                viewModelScope.launch {
                    postRepository
                        .getPost(uri)
                        .onSuccess { post ->
                            postInteractionsCache.seed(listOf(post))
                            val merged =
                                postInteractionsCache.state.value[post.id]?.let { post.mergeInteractionState(it) } ?: post
                            pinnedPostResolveTarget = null
                            setState { copy(pinnedPost = merged) }
                            if (reveal) sendEffect(ProfileEffect.RevealPinnedPost)
                        }.onFailure {
                            pinnedPostResolveTarget = null
                            pinnedPostFailedUri = uri
                            // Deleted/dangling or a fetch error → omit the slot, clearing any
                            // previously-shown pinned post so stale data can't persist.
                            setState { copy(pinnedPost = null) }
                        }
                }
        }

        private fun launchInitialTabLoad(
            actor: String,
            tab: ProfileTab,
        ) {
            // Single-flight per tab: cancel any prior initial-load
            // job before starting a new one. Without this, rapid
            // Retry taps fan out into concurrent fetches and the
            // last-completed-but-stale request can flip the tab
            // back into InitialError after a more recent success.
            activeInitialLoadJobs.remove(tab)?.cancel()
            setTabStatus(tab) { TabLoadStatus.InitialLoading }
            val job =
                viewModelScope.launch {
                    repository
                        .fetchTab(actor, tab)
                        .onSuccess { page ->
                            postInteractionsCache.seed(page.items.filterIsInstance<TabItemUi.Post>().map { it.post })
                            val merged =
                                page.items
                                    .dedupeByKey()
                                    .map { it.applyInteraction(postInteractionsCache.state.value) }
                                    .toImmutableList()
                            setTabStatus(tab) { page.toLoaded(items = merged) }
                        }.onFailure { throwable ->
                            setTabStatus(tab) { TabLoadStatus.InitialError(throwable.toProfileError()) }
                        }
                    activeInitialLoadJobs.remove(tab)
                }
            activeInitialLoadJobs[tab] = job
        }

        private fun onTabSelected(tab: ProfileTab) {
            // Switch the active tab. We do NOT re-fetch — if the
            // target tab is Idle / InitialLoading / InitialError,
            // the screen renders the corresponding state inline.
            // Initial loads already kicked off in `init`; if one
            // ended in `InitialError`, the user's Retry affordance
            // re-issues the load via the existing `LoadMore`-style
            // path on demand.
            setState { copy(selectedTab = tab) }
        }

        private fun onHandleTapped(actor: String) {
            // Self-tap guard: tapping the author @handle OR an in-body @mention of
            // the profile currently on screen MUST NOT push another copy of the same
            // profile onto the back stack. Silent no-op (per the `Self-handle tap is
            // a no-op` scenario). The author line passes a handle; a mention passes a
            // DID — so guard against BOTH the current profile's handle and its DID
            // ([actor] can be either, and Profile resolves either).
            val header = uiState.value.header
            val currentHandle = header?.handle ?: route.handle
            if (actor == currentHandle || actor == header?.did) return
            sendEffect(ProfileEffect.NavigateToProfile(actor))
        }

        /**
         * Resolve the loaded profile's DID and emit a navigation effect
         * targeting the report-account sub-route. Silent no-op when the
         * header hasn't loaded yet — the overflow menu is only visible
         * on a loaded other-user header (see `ProfileHero` /
         * `OtherUserActionsRow`), so under normal UI flow `header` is
         * non-null. Guards defensively against synthetic events (tests,
         * SavedStateHandle replays) — same shape as [onMessageTapped].
         */
        private fun onReportAccountRequested() {
            val did = uiState.value.header?.did ?: return
            sendEffect(ProfileEffect.NavigateTo(Report.forAccount(did)))
        }

        /**
         * Opens the live card for the profile's own avatar ([postAuthor] null)
         * or for a post author's.
         *
         * The header's status is checked against the clock again here: the
         * header may have been loaded long before the tap. An ended status opens
         * nothing, because the profile the tap would fall back to is this
         * screen. A post author's status was checked by the card at the tap.
         *
         * The card is told when it sits over this account's own profile, so its
         * "Open profile" closes it instead of pushing the same profile again.
         */
        private fun onLiveAvatarTapped(postAuthor: AuthorUi?) {
            val header = uiState.value.header
            val route =
                if (postAuthor != null) {
                    val status = postAuthor.liveStatus ?: return
                    LiveNow.from(postAuthor, status, openedFromProfile = postAuthor.did == header?.did)
                } else {
                    if (header == null) return
                    val status = header.liveStatus?.takeIf { it.isLiveAt(Clock.System.now()) } ?: return
                    LiveNow(
                        did = header.did,
                        handle = header.handle,
                        displayName = header.displayName.orEmpty(),
                        avatarUrl = header.avatarUrl,
                        verifiedBadge = header.verifiedBadge,
                        statusUri = status.uri,
                        statusCid = status.cid,
                        link = status.link,
                        domain = status.domain,
                        title = status.title,
                        thumbUrl = status.thumbUrl,
                        openedFromProfile = true,
                    )
                }
            sendEffect(ProfileEffect.NavigateTo(route))
        }

        private fun onMessageTapped() {
            // The Message button is rendered only on a loaded
            // other-user header (see `ProfileHero` / `OtherUserActionsRow`),
            // so under normal UI flow `state.header` is non-null and
            // `ownProfile` is false. Guard defensively against
            // synthetic events (tests, SavedStateHandle replays):
            // a missing header or own-profile tap is a silent no-op.
            val state = uiState.value
            if (state.ownProfile) return
            val did = state.header?.did ?: return
            sendEffect(ProfileEffect.NavigateToMessage(otherUserDid = did))
        }

        /**
         * Handle a Mute / Unmute tap on the other-user hero overflow menu.
         *
         * Reads [ProfileHeaderUi.viewerModeration.isMutedByViewer] to
         * determine the current mute state. Optimistically flips the flag
         * in [ProfileHeaderUi.viewerModeration] before issuing the network
         * call so the UI reflects the action immediately. On failure, rolls
         * back the header to its pre-tap state and surfaces a
         * [ProfileEffect.ShowError] snackbar.
         *
         * Silent no-op when the header hasn't loaded yet — the overflow
         * menu is only visible on a loaded other-user header, so under
         * normal UI flow this guard is defensive.
         */
        private fun onHeroMuteTapped() {
            val header = uiState.value.header ?: return
            // Muting needs an account; the reader taps again once signed in.
            if (sessionStateProvider.viewerIsGuest) {
                sendEffect(ProfileEffect.RequireSignIn(PendingAction.None, SignInTrigger.Other))
                return
            }
            val isMuted = header.viewerModeration.isMutedByViewer
            setState {
                copy(
                    header =
                        header.copy(
                            viewerModeration = header.viewerModeration.copy(isMutedByViewer = !isMuted),
                        ),
                )
            }
            viewModelScope.launch {
                if (isMuted) {
                    muteRepository
                        .unmuteActor(header.did)
                        .onFailure {
                            setState {
                                copy(
                                    header =
                                        this.header?.copy(
                                            viewerModeration = this.header.viewerModeration.copy(isMutedByViewer = isMuted),
                                        ),
                                )
                            }
                            sendEffect(ProfileEffect.ShowError(it.toProfileError()))
                        }
                } else {
                    muteRepository
                        .muteActor(header.did)
                        .onFailure {
                            setState {
                                copy(
                                    header =
                                        this.header?.copy(
                                            viewerModeration = this.header.viewerModeration.copy(isMutedByViewer = isMuted),
                                        ),
                                )
                            }
                            sendEffect(ProfileEffect.ShowError(it.toProfileError()))
                        }
                }
            }
        }

        /** The header and every tab already loaded; a tab not loaded yet loads as the account anyway. */
        private fun refreshAfterSignIn() {
            val actor = resolveActor() ?: return
            launchHeaderLoad(actor)
            ProfileTab.entries
                .filter { tabStatus(it) is TabLoadStatus.Loaded }
                .forEach { tab -> launchTabRefresh(actor, tab) }
        }

        private fun onRefresh() {
            val actor = resolveActor() ?: return
            val activeTab = uiState.value.selectedTab
            launchHeaderLoad(actor)
            launchTabRefresh(actor, activeTab)
        }

        private fun launchTabRefresh(
            actor: String,
            tab: ProfileTab,
        ) {
            // Refresh wins over any in-flight append: cancelling here
            // prevents a stale append result from clobbering the
            // refreshed page. The cursor-identity guard in `onLoadMore`
            // is the belt-and-suspenders backup for the case where the
            // append already finished its repository call before the
            // cancel arrives.
            activeLoadMoreJobs.remove(tab)?.cancel()

            val currentStatus = tabStatus(tab)
            // Mark the existing Loaded as refreshing; non-Loaded
            // statuses (Idle / InitialLoading / InitialError) just
            // re-route into the initial-load path so the user
            // never sees a "refresh" indicator over a never-loaded
            // tab.
            if (currentStatus is TabLoadStatus.Loaded) {
                setTabStatus(tab) { currentStatus.copy(isRefreshing = true) }
                viewModelScope.launch {
                    repository
                        .fetchTab(actor, tab)
                        .onSuccess { page ->
                            postInteractionsCache.seed(page.items.filterIsInstance<TabItemUi.Post>().map { it.post })
                            val merged =
                                page.items
                                    .dedupeByKey()
                                    .map { it.applyInteraction(postInteractionsCache.state.value) }
                                    .toImmutableList()
                            setTabStatus(tab) { page.toLoaded(items = merged) }
                        }.onFailure {
                            // On refresh failure, restore the prior Loaded items
                            // and drop the refresh flag — the existing items
                            // stay visible. No effect emitted; partial-tab
                            // refresh failures are silent.
                            setTabStatus(tab) { currentStatus.copy(isRefreshing = false) }
                        }
                }
            } else {
                launchInitialTabLoad(actor, tab)
            }
        }

        private fun onLoadMore(tab: ProfileTab) {
            val actor = resolveActor() ?: return
            val current = tabStatus(tab) as? TabLoadStatus.Loaded ?: return
            if (!current.hasMore) return
            if (current.isAppending) return
            // Single-flight guard: don't double-launch even if the
            // screen fires two LoadMore events from adjacent scroll
            // frames before our setState happens.
            if (activeLoadMoreJobs[tab]?.isActive == true) return

            setTabStatus(tab) { current.copy(isAppending = true) }
            val job =
                viewModelScope.launch {
                    repository
                        .fetchTab(actor, tab, cursor = current.cursor)
                        .onSuccess { page ->
                            postInteractionsCache.seed(page.items.filterIsInstance<TabItemUi.Post>().map { it.post })
                            val mergedNewItems =
                                page.items
                                    .map { it.applyInteraction(postInteractionsCache.state.value) }
                                    .toImmutableList()
                            setTabStatus(tab) { latest ->
                                // Refresh-vs-append race guard: only apply
                                // the append if the snapshot we captured at
                                // append-start is still the current state
                                // (same cursor). If a refresh ran while we
                                // were in-flight, the refresh's items win and
                                // this append is dropped.
                                if (latest is TabLoadStatus.Loaded &&
                                    latest.cursor == current.cursor
                                ) {
                                    val deduped = (latest.items + mergedNewItems).dedupeByKey().toImmutableList()
                                    latest.copy(
                                        items = deduped,
                                        isAppending = false,
                                        hasMore = page.nextCursor != null,
                                        cursor = page.nextCursor,
                                    )
                                } else {
                                    latest
                                }
                            }
                        }.onFailure {
                            // Append failure: drop the spinner but
                            // preserve the cursor so a later scroll
                            // retries with the same cursor (no
                            // surfaced effect; per-tab partial
                            // failures are silent). Apply against the
                            // latest state so a concurrent refresh
                            // success isn't overwritten.
                            setTabStatus(tab) { latest ->
                                if (latest is TabLoadStatus.Loaded &&
                                    latest.cursor == current.cursor
                                ) {
                                    latest.copy(isAppending = false)
                                } else {
                                    latest
                                }
                            }
                        }
                    activeLoadMoreJobs.remove(tab)
                }
            activeLoadMoreJobs[tab] = job
        }

        /**
         * Tab-level retry from the inline error state. Re-launches the
         * initial-load path for the named tab via the same code path
         * `launchInitialLoads` uses on first composition. No header
         * refresh — header has its own retry affordance.
         */
        private fun onRetryTab(tab: ProfileTab) {
            val actor = resolveActor() ?: return
            launchInitialTabLoad(actor, tab)
        }

        private fun onConnectionsTapped(tab: ProfileConnectionsTab) {
            val header = uiState.value.header ?: return
            sendEffect(
                ProfileEffect.NavigateTo(
                    ProfileConnections(
                        actor = header.did,
                        initialTab = tab,
                        title = header.displayName?.takeIf { it.isNotBlank() } ?: header.handle,
                        followersCount = header.followersCount,
                        followsCount = header.followsCount,
                    ),
                ),
            )
        }

        /**
         * Handle a Follow / Unfollow tap. Branches on the current
         * [ViewerRelationship]:
         *
         * - [ViewerRelationship.NotFollowing] → optimistically flip to
         *   `Following(followUri = null, isPending = true)`, then issue
         *   `app.bsky.graph.follow` create. Success commits the wire
         *   AT-URI; failure rolls back to the prior state and surfaces
         *   a [ProfileEffect.ShowError] snackbar.
         * - [ViewerRelationship.Following] → optimistically flip to
         *   `NotFollowing(isPending = true)`, then issue
         *   `app.bsky.graph.follow` delete against the URI carried on
         *   the prior `Following` (the [Following.followUri] invariant
         *   guarantees it is non-null when `isPending == false`).
         * - [ViewerRelationship.Self] / [ViewerRelationship.None] /
         *   any `isPending` variant → silent no-op. `isPending` is
         *   the single-flight guard; the disabled-while-pending button
         *   is its visible counterpart, and the early-return here
         *   covers the wing-of-recomposition gap before the disable
         *   propagates to the next frame.
         */
        private fun onFollowTapped() {
            // A cached relationship may be stale: following could duplicate a
            // record, unfollowing could delete the wrong one.
            if (uiState.value.isShowingCachedHeader) return
            // A guest's relationship is None, which has nothing to toggle: ask
            // for sign-in, and the follow is made once the reader is signed in.
            if (sessionStateProvider.viewerIsGuest) {
                val did = uiState.value.header?.did ?: return
                sendEffect(ProfileEffect.RequireSignIn(PendingAction.Follow(did), SignInTrigger.Follow))
                return
            }
            val current = uiState.value.viewerRelationship
            if (current.isPending) return
            when (current) {
                is ViewerRelationship.NotFollowing -> {
                    analytics.log(InteractActor(ActorAction.Follow, PostSurface.Profile))
                    launchFollow(previous = current)
                }
                is ViewerRelationship.Following -> {
                    // Following with isPending=false implies followUri != null,
                    // enforced by Following.init { require(...) }. The require here
                    // surfaces an invariant violation rather than silently no-op'ing.
                    val followUri =
                        requireNotNull(current.followUri) {
                            "committed Following MUST have a non-null followUri"
                        }
                    analytics.log(InteractActor(ActorAction.Unfollow, PostSurface.Profile))
                    launchUnfollow(previous = current, followUri = followUri)
                }
                ViewerRelationship.Self, ViewerRelationship.None -> Unit
            }
        }

        private fun launchFollow(previous: ViewerRelationship.NotFollowing) {
            val targetDid = uiState.value.header?.did ?: return
            setState {
                copy(viewerRelationship = ViewerRelationship.Following(followUri = null, isPending = true))
            }
            viewModelScope.launch {
                repository
                    .follow(targetDid)
                    .onSuccess { uri ->
                        setState {
                            copy(viewerRelationship = ViewerRelationship.Following(followUri = uri, isPending = false))
                        }
                        followStore.record(targetDid, uri)
                        sendEffect(ProfileEffect.FollowCommitted)
                    }.onFailure { throwable ->
                        setState { copy(viewerRelationship = previous) }
                        sendEffect(ProfileEffect.ShowError(throwable.toProfileError()))
                    }
            }
        }

        private fun launchUnfollow(
            previous: ViewerRelationship.Following,
            followUri: String,
        ) {
            val targetDid = uiState.value.header?.did ?: return
            setState { copy(viewerRelationship = ViewerRelationship.NotFollowing(isPending = true)) }
            viewModelScope.launch {
                repository
                    .unfollow(followUri)
                    .onSuccess {
                        setState { copy(viewerRelationship = ViewerRelationship.NotFollowing(isPending = false)) }
                        followStore.record(targetDid, null)
                    }.onFailure { throwable ->
                        setState { copy(viewerRelationship = previous) }
                        sendEffect(ProfileEffect.ShowError(throwable.toProfileError()))
                    }
            }
        }

        // -- State / status helpers --------------------------------------------

        private fun tabStatus(tab: ProfileTab): TabLoadStatus =
            when (tab) {
                ProfileTab.Posts -> uiState.value.postsStatus
                ProfileTab.Replies -> uiState.value.repliesStatus
                ProfileTab.Media -> uiState.value.mediaStatus
                ProfileTab.Likes -> uiState.value.likesStatus
            }

        private fun setTabStatus(
            tab: ProfileTab,
            transform: (TabLoadStatus) -> TabLoadStatus,
        ) {
            setState {
                when (tab) {
                    ProfileTab.Posts -> copy(postsStatus = transform(postsStatus))
                    ProfileTab.Replies -> copy(repliesStatus = transform(repliesStatus))
                    ProfileTab.Media -> copy(mediaStatus = transform(mediaStatus))
                    ProfileTab.Likes -> copy(likesStatus = transform(likesStatus))
                }
            }
        }

        private fun ProfileTabPage.toLoaded(
            items: ImmutableList<TabItemUi> = this.items,
        ): TabLoadStatus.Loaded =
            TabLoadStatus.Loaded(
                items = items,
                isAppending = false,
                isRefreshing = false,
                hasMore = nextCursor != null,
                cursor = nextCursor,
            )

        private companion object {
            const val NOT_SIGNED_IN_REASON = "session-vanished-mid-mount"
        }
    }

private fun ProfileScreenViewState.applyInteractions(
    map: PersistentMap<String, PostInteractionState>,
): ProfileScreenViewState =
    copy(
        postsStatus = postsStatus.applyInteractions(map),
        repliesStatus = repliesStatus.applyInteractions(map),
        mediaStatus = mediaStatus.applyInteractions(map),
        likesStatus = likesStatus.applyInteractions(map),
        // A deleted pinned post is cleared outright: the profile record still
        // points at it until the next fetch, but the post no longer exists.
        pinnedPost =
            pinnedPost?.let { p ->
                val state = map[p.id] ?: return@let p
                if (state.isDeleted) null else p.mergeInteractionState(state)
            },
    )

private fun TabLoadStatus.applyInteractions(
    map: PersistentMap<String, PostInteractionState>,
): TabLoadStatus =
    if (this is TabLoadStatus.Loaded) {
        // One pass. Deleted posts leave the tab entirely; MediaCell keys off
        // the same postUri so a deleted video/image post goes too.
        copy(
            items =
                items
                    .mapNotNull { item ->
                        if (map[item.postUri]?.isDeleted == true) null else item.applyInteraction(map)
                    }.toImmutableList(),
        )
    } else {
        this
    }

private fun TabItemUi.applyInteraction(
    map: PersistentMap<String, PostInteractionState>,
): TabItemUi =
    when (this) {
        is TabItemUi.Post -> {
            val state = map[post.id] ?: return this
            copy(post = post.mergeInteractionState(state))
        }
        is TabItemUi.MediaCell -> this // media cells don't show interaction UI
    }

/**
 * Flips [net.kikin.nubecita.data.models.ViewerStateUi.isAuthorMutedByViewer]
 * on every [TabItemUi.Post] whose `post.author.did` matches [did] across all
 * three tab statuses. [TabItemUi.MediaCell] items are left unchanged because
 * they carry no viewer state. Non-Loaded tab statuses are also left unchanged.
 *
 * Mirrors the `updateMutedByAuthor` helper from
 * `:feature:postdetail:impl/PostDetailViewModel` — same pessimistic-copy
 * pattern, different data shape.
 */
private fun ProfileScreenViewState.updateMutedByAuthor(
    did: String,
    muted: Boolean,
): ProfileScreenViewState =
    copy(
        postsStatus = postsStatus.updateMutedByAuthor(did, muted),
        repliesStatus = repliesStatus.updateMutedByAuthor(did, muted),
        mediaStatus = mediaStatus.updateMutedByAuthor(did, muted),
        likesStatus = likesStatus.updateMutedByAuthor(did, muted),
    )

private fun TabLoadStatus.updateMutedByAuthor(
    did: String,
    muted: Boolean,
): TabLoadStatus =
    if (this is TabLoadStatus.Loaded) {
        copy(
            items =
                items
                    .map { item ->
                        if (item is TabItemUi.Post && item.post.author.did == did) {
                            item.copy(post = item.post.copy(viewer = item.post.viewer.copy(isAuthorMutedByViewer = muted)))
                        } else {
                            item
                        }
                    }.toImmutableList(),
        )
    } else {
        this
    }

/**
 * Closes throwables produced by the atproto pipeline into the
 * UI's [ProfileError] sealed sum. Mirrors
 * `:feature:postdetail:impl/PostDetailViewModel#toPostDetailError`.
 */
internal fun Throwable.toProfileError(): ProfileError =
    when (this) {
        is IOException -> ProfileError.Network
        is SignedInOnlyProfileException -> ProfileError.SignedInOnly
        is NoSessionException -> ProfileError.Unknown("not-signed-in")
        is XrpcError -> ProfileError.Unknown(javaClass.simpleName)
        else -> ProfileError.Unknown(javaClass.simpleName)
    }

private data class OwnTabsSnapshot(
    val own: Boolean,
    val posts: Set<String>,
    val replies: Set<String>,
)

/** Post URIs already on the Replies tab. */
private fun ProfileScreenViewState.loadedReplyIds(): Set<String> =
    (repliesStatus as? TabLoadStatus.Loaded)
        ?.items
        ?.mapNotNullTo(HashSet()) { (it as? TabItemUi.Post)?.post?.id }
        .orEmpty()

/** Post URIs already on the Posts tab (loaded pages and the pinned post). */
private fun ProfileScreenViewState.loadedPostIds(): Set<String> =
    buildSet {
        pinnedPost?.let { add(it.id) }
        (postsStatus as? TabLoadStatus.Loaded)?.items?.forEach { item ->
            if (item is TabItemUi.Post) add(item.post.id)
        }
    }

/** The DID authority of an `at://<did>/<collection>/<rkey>` URI. */
private fun String.atUriAuthority(): String = removePrefix("at://").substringBefore('/')
