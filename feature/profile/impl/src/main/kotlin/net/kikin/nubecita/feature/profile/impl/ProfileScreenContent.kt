package net.kikin.nubecita.feature.profile.impl

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallExtendedFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.window.core.layout.WindowSizeClass
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.flow.distinctUntilChanged
import net.kikin.nubecita.data.models.VerifiedBadge
import net.kikin.nubecita.designsystem.adaptive.FloatingButtonBottomClearance
import net.kikin.nubecita.designsystem.adaptive.floatingButtonCovers
import net.kikin.nubecita.designsystem.adaptive.showsExtendedComposeButton
import net.kikin.nubecita.designsystem.component.NubecitaPullToRefreshBox
import net.kikin.nubecita.designsystem.component.OutgoingPostCard
import net.kikin.nubecita.designsystem.component.PostCallbacks
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.tabs.ProfilePillTabs
import net.kikin.nubecita.feature.profile.api.ProfileConnectionsTab
import net.kikin.nubecita.feature.profile.impl.ui.ProfileHero
import net.kikin.nubecita.feature.profile.impl.ui.ProfileLinksSheet
import net.kikin.nubecita.feature.profile.impl.ui.ProfileTopBar
import net.kikin.nubecita.feature.profile.impl.ui.ProfileVerbsRow
import net.kikin.nubecita.feature.profile.impl.ui.VerificationSheet
import net.kikin.nubecita.feature.profile.impl.ui.pinnedPostItem
import net.kikin.nubecita.feature.profile.impl.ui.profileFeedTabBody
import net.kikin.nubecita.feature.profile.impl.ui.profileMediaTabBody

private const val PREFETCH_DISTANCE = 5

/**
 * Stateless screen body. Takes the canonical
 * [ProfileScreenViewState] plus the small set of
 * callbacks the host wires to VM events.
 *
 * Material 3 Expressive layout:
 * - TopAppBar in Scaffold's topBar slot, transparent over the hero
 *   banner and fading to opaque as the hero scrolls off.
 * - LazyColumn extends edge-to-edge behind the topBar so the hero
 *   banner reaches the device's top corners. The hero applies a
 *   `topInset` internally to extend its banner up by the topBar's
 *   reserved height, and rounds the banner's top corners to echo
 *   the device's screen curvature.
 * - The verbs row and pill tabs are a normal LazyColumn item — they
 *   scroll away with the hero. Sticky behavior was considered, but
 *   it consumes a meaningful slice of the scrollable viewport once
 *   pinned and the design intent is to maximize feed real estate.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
internal fun ProfileScreenContent(
    state: ProfileScreenViewState,
    listState: LazyListState,
    snackbarHostState: SnackbarHostState,
    postCallbacks: PostCallbacks,
    onEvent: (ProfileEvent) -> Unit,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    pinnedRevealSignal: Int = 0,
    /**
     * Composer FAB tap. Carries the handle to pre-`@`-mention: `null` on the
     * signed-in user's own profile (a blank "What's on your mind?" composer)
     * or the viewed user's handle on someone else's profile (opens with
     * `@handle `). The host maps it to `ComposerRoute(mentionHandle = …)`.
     */
    onComposeClick: (mentionHandle: String?) -> Unit = {},
    /** Opens this profile in another window of the app. Null where windows aren't offered. */
    onOpenInNewWindow: (() -> Unit)? = null,
    // Whether the WINDOW is Compact (a phone), hoisted with a window-size
    // default so previews / screenshot tests can force the phone layout
    // without manipulating the global window environment. A Compact window
    // always gets the icon-only composer FAB; a wider one gets the labelled
    // Small Extended FAB unless this screen's own pane is narrower than a phone
    // (see showsExtendedComposeButton). The FAB is a global "new post" action
    // shown on every profile (own + other users) — mirrors FeedScreen's
    // composer entry point.
    isCompact: Boolean =
        !currentWindowAdaptiveInfoV2()
            .windowSizeClass
            .isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND),
) {
    val pillTabs = rememberProfilePillTabs(ownProfile = state.ownProfile)
    // Compose-FAB target: blank on your own profile, `@handle`-prefilled on
    // someone else's. Prefer the resolved header handle; if the header hasn't
    // loaded yet, fall back to the route handle the user navigated with — but
    // only when it's an actual handle, not a DID (a DID wouldn't render as a
    // readable @mention).
    val composeMentionHandle =
        if (state.ownProfile) {
            null
        } else {
            state.header?.handle ?: state.handle?.takeIf { !it.startsWith("did:") }
        }
    val activeTabIsRefreshing = state.activeTabIsRefreshing()
    val onVideoTap =
        remember(onEvent) {
            { uri: String -> onEvent(ProfileEvent.OnVideoTapped(uri)) }
        }
    // Per-screen reveal state for covered (NSFW-labelled) media — shared across
    // the Posts and Replies tabs (same @Stable PersistentSet, rememberSaveable
    // via an explicit listSaver). The Media grid drops covered media outright,
    // so it needs no reveal state.
    var revealedMedia by rememberSaveable(
        stateSaver = listSaver(save = { it.toList() }, restore = { it.toPersistentSet() }),
    ) { mutableStateOf(persistentSetOf<String>()) }
    val onRevealMedia = remember { { id: String -> revealedMedia = revealedMedia.adding(id) } }

    // This screen's own pane width, for the FAB variant. Written only on a
    // resize and read only in the FAB slot.
    val density = LocalDensity.current
    var paneWidth by remember { mutableStateOf(Dp.Unspecified) }

    // The Compose button hides while it would sit over the Edit profile / Follow and
    // tabs row, which a tablet shows right above it at rest (nubecita-96l4.1.5), and
    // comes back once that row scrolls clear. Read from the list's layout, so it
    // recomposes only when the answer flips. The list's bottom content padding is the
    // Scaffold's bottom padding plus the button clearance added below.
    val composeButtonCoversActions by remember(listState, density) {
        derivedStateOf {
            val info = listState.layoutInfo
            val row = info.visibleItemsInfo.firstOrNull { it.key == VERBS_AND_TABS_KEY } ?: return@derivedStateOf false
            with(density) {
                floatingButtonCovers(
                    rowTop = row.offset,
                    rowBottom = row.offset + row.size,
                    containerHeight = info.viewportSize.height,
                    bottomPadding = (info.afterContentPadding - FloatingButtonBottomClearance.roundToPx()).coerceAtLeast(0),
                    edgeSpacing = FloatingButtonEdgeSpacing.roundToPx(),
                    buttonHeight = FloatingButtonHeight.roundToPx(),
                )
            }
        }
    }

    Scaffold(
        modifier = modifier.onSizeChanged { paneWidth = with(density) { it.width.toDp() } },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            ProfileTopBar(
                header = state.header,
                listState = listState,
                ownProfile = state.ownProfile,
                onBack = onBack,
                onSettings = { onEvent(ProfileEvent.SettingsTapped) },
                onBookmarks = { onEvent(ProfileEvent.BookmarksTapped) },
                onReport = { onEvent(ProfileEvent.OnReportAccountRequested) },
            )
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = !composeButtonCoversActions,
                enter = fadeIn() + scaleIn(),
                exit = fadeOut() + scaleOut(),
            ) {
                if (!showsExtendedComposeButton(windowIsAtLeastMedium = !isCompact, paneWidth = paneWidth)) {
                    FloatingActionButton(onClick = { onComposeClick(composeMentionHandle) }) {
                        NubecitaIcon(
                            name = NubecitaIconName.Edit,
                            contentDescription = stringResource(R.string.profile_compose_new_post),
                            filled = true,
                        )
                    }
                } else {
                    // Small Extended FAB in a tablet-width pane — a "Compose" pill label
                    // for discoverability. The visible label is cleared from the
                    // semantics tree so TalkBack reads the icon's full
                    // "Compose new post" description once (matches FeedScreen).
                    SmallExtendedFloatingActionButton(
                        onClick = { onComposeClick(composeMentionHandle) },
                        text = {
                            Text(
                                text = stringResource(R.string.profile_compose_fab_label),
                                modifier = Modifier.clearAndSetSemantics {},
                            )
                        },
                        icon = {
                            NubecitaIcon(
                                name = NubecitaIconName.Edit,
                                contentDescription = stringResource(R.string.profile_compose_new_post),
                                filled = true,
                            )
                        },
                    )
                }
            }
        },
    ) { padding ->
        val topBarPadding = padding.calculateTopPadding()
        // Reveal a just-pinned post: scroll its slot (right under the verbs + tabs
        // row) to the top of the viewport, below the overlaying top bar, so the
        // pin's insert animation plays where the viewer can see it. Posts tab only
        // — the slot doesn't exist on the other tabs.
        val topBarPx = with(LocalDensity.current) { topBarPadding.roundToPx() }
        val currentSelectedTabForReveal by rememberUpdatedState(state.selectedTab)
        LaunchedEffect(pinnedRevealSignal) {
            if (pinnedRevealSignal > 0 && currentSelectedTabForReveal == ProfileTab.Posts) {
                listState.animateScrollToItem(PINNED_POST_ITEM_INDEX, scrollOffset = -topBarPx)
            }
        }

        NubecitaPullToRefreshBox(
            isRefreshing = activeTabIsRefreshing,
            onRefresh = { onEvent(ProfileEvent.Refresh) },
            modifier = Modifier.fillMaxSize(),
            // Offset the indicator below the profile top bar. (nubecita-tfbc)
            indicatorPadding = PaddingValues(top = topBarPadding),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().testTag("profile_list"),
                // The Compose button is shown on every profile and floats over the
                // list's end: leave room below the last item so its action row can
                // be scrolled clear of it. Content padding, so it only shows at the end.
                contentPadding = PaddingValues(bottom = padding.calculateBottomPadding() + FloatingButtonBottomClearance),
            ) {
                item(key = "hero", contentType = "hero") {
                    ProfileHero(
                        header = state.header,
                        headerError = state.headerError,
                        showSupporterBadge = state.showSupporterBadge,
                        onRetryHeader = { onEvent(ProfileEvent.Refresh) },
                        onVerificationBadgeClick = { onEvent(ProfileEvent.VerificationBadgeTapped) },
                        onLinksOverflowClick = { onEvent(ProfileEvent.LinksOverflowTapped) },
                        onFollowersClick = { onEvent(ProfileEvent.ConnectionsTapped(ProfileConnectionsTab.Followers)) },
                        onFollowsClick = { onEvent(ProfileEvent.ConnectionsTapped(ProfileConnectionsTab.Following)) },
                        onLiveAvatarClick = { onEvent(ProfileEvent.LiveAvatarTapped()) },
                        topInset = topBarPadding,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                item(key = VERBS_AND_TABS_KEY, contentType = "verbs_and_tabs") {
                    Column(modifier = Modifier.background(MaterialTheme.colorScheme.surface)) {
                        ProfileVerbsRow(
                            ownProfile = state.ownProfile,
                            viewerRelationship = state.viewerRelationship,
                            canMessage = state.header?.canMessage == true,
                            isMuted = state.header?.viewerModeration?.isMutedByViewer == true,
                            onEdit = { onEvent(ProfileEvent.EditTapped) },
                            onFollow = { onEvent(ProfileEvent.FollowTapped) },
                            onMessage = { onEvent(ProfileEvent.MessageTapped) },
                            onReport = { onEvent(ProfileEvent.OnReportAccountRequested) },
                            onMute = { onEvent(ProfileEvent.HeroMuteTapped) },
                            onOverflowAction = { action -> onEvent(ProfileEvent.StubActionTapped(action)) },
                            modifier = Modifier.fillMaxWidth(),
                            actionsEnabled = !state.isShowingCachedHeader,
                            onOpenInNewWindow = onOpenInNewWindow,
                        )
                        ProfilePillTabs(
                            tabs = pillTabs,
                            selectedValue = state.selectedTab,
                            onSelect = { tab -> onEvent(ProfileEvent.TabSelected(tab)) },
                        )
                    }
                }
                when (state.selectedTab) {
                    ProfileTab.Posts -> {
                        // Pinned post (if any) leads the Posts tab, above the timeline.
                        state.pinnedPost?.let { pinned ->
                            pinnedPostItem(
                                post = pinned,
                                callbacks = postCallbacks,
                                onImageTap = { post, idx -> onEvent(ProfileEvent.OnImageTapped(post, idx)) },
                                onQuotedImageTap = { uri, idx -> onEvent(ProfileEvent.OnQuotedImageTapped(uri, idx)) },
                                onVideoTap = onVideoTap,
                                isMediaRevealed = pinned.id in revealedMedia,
                                onRevealMedia = onRevealMedia,
                            )
                        }
                        items(
                            items = state.outgoingPosts,
                            key = { "outgoing:${it.localId}" },
                            contentType = { "outgoing" },
                        ) { item ->
                            OutgoingPostCard(
                                item = item,
                                onRetry = { onEvent(ProfileEvent.RetryOutgoing(item.localId)) },
                                onDiscard = { onEvent(ProfileEvent.DiscardOutgoing(item.localId)) },
                                callbacks = postCallbacks,
                                onImageClick = { idx -> onEvent(ProfileEvent.OnImageTapped(item.post, idx)) },
                            )
                        }
                        profileFeedTabBody(
                            tab = ProfileTab.Posts,
                            status = state.postsStatus,
                            showEmptyState = state.outgoingPosts.isEmpty(),
                            callbacks = postCallbacks,
                            onImageTap = { post, idx -> onEvent(ProfileEvent.OnImageTapped(post, idx)) },
                            onQuotedImageTap = { uri, idx -> onEvent(ProfileEvent.OnQuotedImageTapped(uri, idx)) },
                            onVideoTap = onVideoTap,
                            onRetry = { onEvent(ProfileEvent.RetryTab(ProfileTab.Posts)) },
                            lastLikeTapPostUri = state.lastLikeTapPostUri,
                            lastRepostTapPostUri = state.lastRepostTapPostUri,
                            revealedMedia = revealedMedia,
                            onRevealMedia = onRevealMedia,
                        )
                    }
                    ProfileTab.Replies -> {
                        items(
                            items = state.outgoingReplies,
                            key = { "outgoing:${it.localId}" },
                            contentType = { "outgoing" },
                        ) { item ->
                            OutgoingPostCard(
                                item = item,
                                onRetry = { onEvent(ProfileEvent.RetryOutgoing(item.localId)) },
                                onDiscard = { onEvent(ProfileEvent.DiscardOutgoing(item.localId)) },
                                callbacks = postCallbacks,
                                onImageClick = { idx -> onEvent(ProfileEvent.OnImageTapped(item.post, idx)) },
                            )
                        }
                        profileFeedTabBody(
                            tab = ProfileTab.Replies,
                            status = state.repliesStatus,
                            showEmptyState = state.outgoingReplies.isEmpty(),
                            callbacks = postCallbacks,
                            onImageTap = { post, idx -> onEvent(ProfileEvent.OnImageTapped(post, idx)) },
                            onQuotedImageTap = { uri, idx -> onEvent(ProfileEvent.OnQuotedImageTapped(uri, idx)) },
                            onVideoTap = onVideoTap,
                            onRetry = { onEvent(ProfileEvent.RetryTab(ProfileTab.Replies)) },
                            lastLikeTapPostUri = state.lastLikeTapPostUri,
                            lastRepostTapPostUri = state.lastRepostTapPostUri,
                            revealedMedia = revealedMedia,
                            onRevealMedia = onRevealMedia,
                        )
                    }
                    ProfileTab.Media ->
                        profileMediaTabBody(
                            status = state.mediaStatus,
                            onMediaTap = { cell ->
                                onEvent(
                                    ProfileEvent.OnMediaCellTapped(
                                        postUri = cell.postUri,
                                        isVideo = cell.isVideo,
                                    ),
                                )
                            },
                            onRetry = { onEvent(ProfileEvent.RetryTab(ProfileTab.Media)) },
                        )
                    ProfileTab.Likes ->
                        profileFeedTabBody(
                            tab = ProfileTab.Likes,
                            status = state.likesStatus,
                            callbacks = postCallbacks,
                            onImageTap = { post, idx -> onEvent(ProfileEvent.OnImageTapped(post, idx)) },
                            onQuotedImageTap = { uri, idx -> onEvent(ProfileEvent.OnQuotedImageTapped(uri, idx)) },
                            onVideoTap = onVideoTap,
                            onRetry = { onEvent(ProfileEvent.RetryTab(ProfileTab.Likes)) },
                            lastLikeTapPostUri = state.lastLikeTapPostUri,
                            lastRepostTapPostUri = state.lastRepostTapPostUri,
                            revealedMedia = revealedMedia,
                            onRevealMedia = onRevealMedia,
                        )
                }
            }
        }
    }

    // Bring a just-submitted post or reply into view: the composer closes back
    // onto a profile that may be scrolled down, and the outgoing card sits right
    // under the header. Once per outgoing post; saveable so the profile leaving
    // composition while the composer is on top doesn't make an old one look new.
    var shownOutgoing by rememberSaveable { mutableStateOf(listOf<String>()) }
    val newestOutgoing = (state.outgoingPosts.firstOrNull() ?: state.outgoingReplies.firstOrNull())?.localId
    LaunchedEffect(newestOutgoing) {
        if (newestOutgoing != null && newestOutgoing !in shownOutgoing) {
            shownOutgoing = (state.outgoingPosts + state.outgoingReplies).map { it.localId }
            listState.animateScrollToItem(0)
        }
    }

    val currentSelectedTab by rememberUpdatedState(state.selectedTab)
    val currentActiveTabStatus by rememberUpdatedState(state.activeTabStatus())
    val currentOnEvent by rememberUpdatedState(onEvent)
    LaunchedEffect(listState) {
        snapshotFlow {
            val lastVisible =
                listState.layoutInfo.visibleItemsInfo
                    .lastOrNull()
                    ?.index ?: 0
            val total = listState.layoutInfo.totalItemsCount
            lastVisible > total - PREFETCH_DISTANCE
        }.distinctUntilChanged()
            .collect { pastThreshold ->
                val status = currentActiveTabStatus
                if (
                    pastThreshold &&
                    status is TabLoadStatus.Loaded &&
                    status.hasMore &&
                    !status.isAppending
                ) {
                    currentOnEvent(ProfileEvent.LoadMore(currentSelectedTab))
                }
            }
    }

    val verifiedBadge = state.header?.verifiedBadge
    // Only host the sheet for an actually-verified header; guarding on != None
    // prevents a "Verified account" explanation from flashing if the header is
    // cleared/refreshed to null or unverified while the sheet is open.
    if (state.verificationSheetVisible && verifiedBadge != null && verifiedBadge != VerifiedBadge.None) {
        VerificationSheet(
            badge = verifiedBadge,
            verifiers = state.verifiers,
            isLoading = state.verifiersLoading,
            isError = state.verifiersError,
            onDismiss = { onEvent(ProfileEvent.VerificationSheetDismissed) },
        )
    }

    val links = state.header?.links
    // Same guard as the verification sheet: don't host an empty sheet if a
    // refresh clears the header or its links while the sheet is open.
    if (state.linksSheetVisible && !links.isNullOrEmpty()) {
        ProfileLinksSheet(
            links = links,
            onDismiss = { onEvent(ProfileEvent.LinksSheetDismissed) },
        )
    }
}

private fun ProfileScreenViewState.activeTabStatus(): TabLoadStatus =
    when (selectedTab) {
        ProfileTab.Posts -> postsStatus
        ProfileTab.Replies -> repliesStatus
        ProfileTab.Media -> mediaStatus
        ProfileTab.Likes -> likesStatus
    }

private fun ProfileScreenViewState.activeTabIsRefreshing(): Boolean {
    val status = activeTabStatus()
    return status is TabLoadStatus.Loaded && status.isRefreshing
}

/** The pinned slot's index on the Posts tab: after the hero and the verbs + tabs row. */
private const val PINNED_POST_ITEM_INDEX = 2

/** The list item holding Edit profile / Follow and the tabs; the Compose button hides while it would cover it. */
private const val VERBS_AND_TABS_KEY = "verbs_and_tabs"

/** Material's spacing between a Scaffold's FAB and the edge. */
private val FloatingButtonEdgeSpacing = 16.dp

/** The Compose button's height, the icon-only and the small extended one alike. */
private val FloatingButtonHeight = 56.dp
