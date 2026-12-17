package net.kikin.nubecita.feature.postdetail.impl

import android.content.ActivityNotFoundException
import android.content.res.Configuration
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation3.runtime.NavKey
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentSet
import net.kikin.nubecita.core.common.haptic.rememberPostHaptics
import net.kikin.nubecita.core.common.navigation.LocalSignInLauncher
import net.kikin.nubecita.core.common.navigation.ReportSignInPrompt
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.common.time.LocalClock
import net.kikin.nubecita.core.postinteractions.ui.InteractionStrings
import net.kikin.nubecita.core.postinteractions.ui.rememberPostInteractions
import net.kikin.nubecita.core.posttranslation.ui.AutoTranslateOffer
import net.kikin.nubecita.core.posttranslation.ui.PostTranslationsHandle
import net.kikin.nubecita.core.posttranslation.ui.rememberPostTranslations
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FacetTarget
import net.kikin.nubecita.data.models.OutgoingPostUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.QuotedEmbedUi
import net.kikin.nubecita.data.models.ThreadItem
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.data.models.quotedRecord
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.adaptive.FloatingButtonBottomClearance
import net.kikin.nubecita.designsystem.component.BlockedPostCard
import net.kikin.nubecita.designsystem.component.FocusFollowState
import net.kikin.nubecita.designsystem.component.FocusPostCard
import net.kikin.nubecita.designsystem.component.MediaCover
import net.kikin.nubecita.designsystem.component.NotFoundPostCard
import net.kikin.nubecita.designsystem.component.NubecitaPullToRefreshBox
import net.kikin.nubecita.designsystem.component.NubecitaWavyProgressIndicator
import net.kikin.nubecita.designsystem.component.OutgoingPostCard
import net.kikin.nubecita.designsystem.component.PostCallbacks
import net.kikin.nubecita.designsystem.component.PostCard
import net.kikin.nubecita.designsystem.component.SignInPrompt
import net.kikin.nubecita.designsystem.component.SignInPromptVariant
import net.kikin.nubecita.designsystem.component.ThreadReadMore
import net.kikin.nubecita.designsystem.component.VideoPosterEmbed
import net.kikin.nubecita.designsystem.icon.NubecitaIcon
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.designsystem.icon.mirror
import net.kikin.nubecita.feature.postdetail.impl.ui.PostDetailTopBar
import kotlin.time.Clock
import kotlin.time.Instant
import android.net.Uri as AndroidUri
import net.kikin.nubecita.designsystem.R as DesignSystemR

/**
 * Hilt-aware post-detail screen.
 *
 * Owns the screen's lifecycle wiring: state collection, the single
 * `effects` collector that surfaces snackbars + nav callbacks, the
 * `remember`-d `PostCallbacks` that dispatch to the VM, and the
 * one-shot `LaunchedEffect(Unit)` that fires `PostDetailEvent.Load` on
 * first composition. Delegates the actual rendering to
 * [PostDetailScreenContent] which previews and tests can call directly
 * with fixture inputs (no ViewModel, no Hilt graph).
 *
 * # m28.5.1 visual scope
 *
 * Plain `LazyColumn` rendering each [ThreadItem] as the existing
 * `:designsystem` PostCard, wrapped in the shared
 * [net.kikin.nubecita.designsystem.component.NubecitaPullToRefreshBox]
 * (M3 Expressive morphing-polygon LoadingIndicator) so swipe-down dispatches
 * [PostDetailEvent.Refresh] — snackbar copy already says "Pull to
 * retry". Standard M3 `TopAppBar` with back arrow. No expressive
 * container hierarchy, no carousel, no floating composer — those land
 * in m28.5.2. Reviewers should be able to tell at a glance "this PR
 * isn't trying to look pretty yet."
 *
 * Suppresses VM-forwarding lints — see ComposerScreen / ProfileScreen
 * for the full rationale (slack compose-lints 1.5.0+ tightened
 * ComposeViewModelForwarding's data-flow analysis; conflicts with
 * ComposeViewModelInjection on stateful screens that hoist state).
 */
@Suppress("ktlint:compose:vm-forwarding-check", "ComposeViewModelForwarding")
@Composable
internal fun PostDetailScreen(
    viewModel: PostDetailViewModel,
    onNavigateTo: (NavKey) -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = {},
    onNavigateToPost: (String) -> Unit = {},
    onNavigateToAuthor: (String) -> Unit = {},
    onNavigateToMediaViewer: (postUri: String, imageIndex: Int) -> Unit = { _, _ -> },
    onNavigateToVideoPlayer: (postUri: String) -> Unit = {},
    onReplyClick: (String) -> Unit = {},
    onQuoteClick: (String) -> Unit = {},
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    // Reply tap on a per-post action row does NOT pass through
    // PostDetailViewModel (same shape as FeedScreen). The host wires
    // `onReplyClick` to the width-conditional composer launcher; keep
    // the lambda identity stable across recompositions via
    // rememberUpdatedState so the remembered PostCallbacks below
    // captures the live reference instead of a stale snapshot.
    val currentOnReplyClick by rememberUpdatedState(onReplyClick)
    val currentOnQuoteClick by rememberUpdatedState(onQuoteClick)

    val haptics = rememberPostHaptics()

    // Per-action strings for the shared rememberPostInteractions helper.
    // Each field is resolved from this module's existing R.string values so
    // snackbar text stays byte-identical. Several fields are placeholder values
    // only — the corresponding InteractionEffect variants are never emitted by
    // the post-detail handler: the VM intercepts mute/unmute actions and updates
    // state directly, while report/block delegate to the handler which navigates
    // for real (NavigateToReport / NavigateToBlock). The coming-soon strings for
    // unblock/mute-thread/unmute-thread/copy-text ARE shown by the shared
    // rememberPostInteractions helper for those delegated actions.
    val interactionStrings =
        InteractionStrings(
            errorNetwork = stringResource(R.string.postdetail_snackbar_error_network),
            errorUnauthenticated = stringResource(R.string.postdetail_snackbar_error_unauthenticated),
            errorUnknown = stringResource(R.string.postdetail_snackbar_error_unknown),
            linkCopied = stringResource(R.string.postdetail_snackbar_link_copied),
            clipLabel = stringResource(R.string.postdetail_clipboard_label_post_link),
            // ReportPost → NavigateToReport via handler; this string is never shown.
            reportComingSoon =
                stringResource(R.string.postdetail_snackbar_overflow_report_coming_soon),
            // MuteAuthor/UnmuteAuthor are intercepted by the VM override; never shown.
            muteComingSoon =
                stringResource(R.string.postdetail_snackbar_overflow_mute_coming_soon),
            unmuteComingSoon =
                stringResource(R.string.postdetail_snackbar_overflow_unmute_coming_soon),
            // BlockAuthor → NavigateToBlock via handler (block→real in PR4);
            // this string is never shown. Pointing to the unblock string because
            // the dedicated block coming-soon string was removed when block→real.
            blockComingSoon =
                stringResource(R.string.postdetail_snackbar_overflow_unblock_coming_soon),
            unblockComingSoon =
                stringResource(R.string.postdetail_snackbar_overflow_unblock_coming_soon),
            muteThreadComingSoon =
                stringResource(R.string.postdetail_snackbar_overflow_mute_thread_coming_soon),
            unmuteThreadComingSoon =
                stringResource(R.string.postdetail_snackbar_overflow_unmute_thread_coming_soon),
            textCopied =
                stringResource(R.string.postdetail_snackbar_text_copied),
            // Shared from :designsystem so the copy and its es-419 / pt-BR
            // translations live in one place rather than in each feature.
            deleteTitle = stringResource(DesignSystemR.string.postcard_delete_dialog_title),
            deleteBody = stringResource(DesignSystemR.string.postcard_delete_dialog_body),
            deleteConfirm = stringResource(DesignSystemR.string.postcard_delete_dialog_confirm),
            deleteCancel = stringResource(DesignSystemR.string.postcard_delete_dialog_cancel),
            deleteSuccess = stringResource(DesignSystemR.string.postcard_delete_success),
            translationUnavailable = stringResource(DesignSystemR.string.postcard_translation_unavailable),
        )

    // Wire the shared post-interaction helper. Handles share sheet, clipboard,
    // coming-soon snackbars, and navigation to Composer / Report / Block via
    // handler.interactionEffects. Returns base PostCallbacks + tapMarkers.
    val interactions =
        rememberPostInteractions(
            handler = viewModel,
            snackbarHostState = snackbarHostState,
            strings = interactionStrings,
            onInteractionError = { haptics.rejected() },
        )

    // Screen-specific overrides layered on top of the shared base callbacks.
    // Like/repost add haptics and call viewModel.on*() directly (delegation
    // to the injected PostInteractionHandler via `by handler`).
    // Reply / quote bypass the handler entirely — the host wires those to the
    // width-conditional composer launcher so the screen stays host-agnostic.
    val callbacks =
        remember(viewModel, haptics, context, interactions.callbacks) {
            // Shared by the external-embed tap and the inline-link facet tap.
            // Opening a URL is a stateless platform action, done inline (no VM
            // round-trip) exactly like FeedScreen. Narrowed catch: silent no-op
            // only for the "no CCT-capable browser installed" case; other launch
            // failures propagate so genuine bugs surface in logcat.
            val openInCustomTab: (String) -> Unit = { uri ->
                try {
                    CustomTabsIntent
                        .Builder()
                        .setShowTitle(true)
                        .build()
                        .launchUrl(context, AndroidUri.parse(uri))
                } catch (_: ActivityNotFoundException) {
                    // No browser available — silent no-op.
                }
            }
            interactions.callbacks.copy(
                onTap = { viewModel.handleEvent(PostDetailEvent.OnPostTapped(it.id)) },
                onAuthorTap = { viewModel.handleEvent(PostDetailEvent.OnAuthorTapped(it.did)) },
                onLike = { post ->
                    if (post.viewer.isLikedByViewer) haptics.likeOff() else haptics.likeOn()
                    viewModel.onLike(post)
                },
                onRepost = { post ->
                    if (post.viewer.isRepostedByViewer) haptics.repostOff() else haptics.repostOn()
                    viewModel.onRepost(post)
                },
                // Reply/quote bypass the handler — host wires these to the
                // width-conditional composer launcher (same shape as FeedScreen).
                onReply = { post ->
                    haptics.lightTap()
                    currentOnReplyClick(post.id)
                },
                onQuote = { post ->
                    haptics.lightTap()
                    currentOnQuoteClick(post.id)
                },
                onShare = { post ->
                    haptics.lightTap()
                    viewModel.onShare(post)
                },
                // Long-press already fires the system long-press haptic via
                // combinedClickable — don't double-tap the motor.
                onShareLongPress = { viewModel.onShareLongPress(it) },
                onExternalEmbedTap = { uri -> openInCustomTab(uri) },
                onFacetTap = { target ->
                    viewModel.recordFacetTap(target)
                    when (target) {
                        // A @mention → the mentioned account's profile (Profile
                        // resolves a DID directly), same nav as tapping the author.
                        is FacetTarget.Mention ->
                            viewModel.handleEvent(PostDetailEvent.OnAuthorTapped(target.did))
                        // An inline link → in-app browser (http(s)-only is already
                        // enforced upstream in the tappable-facet builder).
                        is FacetTarget.Link -> openInCustomTab(target.uri)
                        // A #tag → the Hashtag screen, via the VM's NavigateTo effect.
                        is FacetTarget.Tag ->
                            viewModel.handleEvent(PostDetailEvent.TagTapped(target.tag, target.authorHandle))
                    }
                },
                onQuotedPostTap = { quoted ->
                    viewModel.handleEvent(PostDetailEvent.OnQuotedPostTapped(quoted.uri))
                },
                onOverflowAction = { post, action ->
                    viewModel.recordOverflowAction(action)
                    viewModel.handleEvent(PostDetailEvent.OnOverflowAction(post, action))
                },
                onOpenContentFilters = {
                    viewModel.handleEvent(PostDetailEvent.OnContentFiltersTapped)
                },
            )
        }

    val onRetry = remember(viewModel) { { viewModel.handleEvent(PostDetailEvent.Retry) } }
    val onRefresh = remember(viewModel) { { viewModel.handleEvent(PostDetailEvent.Refresh) } }
    val onFocusFollowToggle = remember(viewModel) { { viewModel.handleEvent(PostDetailEvent.FocusFollowTapped) } }
    val onReply =
        remember(viewModel, haptics) {
            {
                haptics.lightTap()
                viewModel.handleEvent(PostDetailEvent.OnReplyClicked)
            }
        }
    val onPostImageClick =
        remember(viewModel) {
            { postUri: String, index: Int ->
                viewModel.handleEvent(PostDetailEvent.OnPostImageClicked(postUri = postUri, imageIndex = index))
            }
        }
    val onQuotedImageClick =
        remember(viewModel) {
            { quotedPostUri: String, index: Int ->
                viewModel.handleEvent(
                    PostDetailEvent.OnQuotedImageClicked(quotedPostUri = quotedPostUri, imageIndex = index),
                )
            }
        }
    val currentOnBack by rememberUpdatedState(onBack)
    val currentOnNavigateToPost by rememberUpdatedState(onNavigateToPost)
    val currentOnNavigateToAuthor by rememberUpdatedState(onNavigateToAuthor)
    val currentOnNavigateToMediaViewer by rememberUpdatedState(onNavigateToMediaViewer)
    val currentOnNavigateToVideoPlayer by rememberUpdatedState(onNavigateToVideoPlayer)
    val currentOnNavigateTo by rememberUpdatedState(onNavigateTo)

    // Pre-resolve snackbar copy for the VM's own effects (ShowError on load /
    // refresh / mute failure). The interaction-level strings (share, clipboard,
    // coming-soon, error on like/repost) are passed inside interactionStrings
    // above and consumed by rememberPostInteractions.
    val networkErrorMessage = stringResource(R.string.postdetail_snackbar_error_network)
    val unauthErrorMessage = stringResource(R.string.postdetail_snackbar_error_unauthenticated)
    val notFoundErrorMessage = stringResource(R.string.postdetail_snackbar_error_notfound)
    val unknownErrorMessage = stringResource(R.string.postdetail_snackbar_error_unknown)
    // Wrap snackbar copy for the same reason as the nav callbacks above: the
    // Unit-keyed effect never restarts, so a locale/config change mid-pending-
    // snackbar would show stale text without rememberUpdatedState.
    val currentNetworkErrorMessage by rememberUpdatedState(networkErrorMessage)
    val currentUnauthErrorMessage by rememberUpdatedState(unauthErrorMessage)
    val currentNotFoundErrorMessage by rememberUpdatedState(notFoundErrorMessage)
    val currentUnknownErrorMessage by rememberUpdatedState(unknownErrorMessage)

    LaunchedEffect(Unit) { viewModel.handleEvent(PostDetailEvent.Load) }
    val signIn by rememberUpdatedState(LocalSignInLauncher.current)

    LaunchedEffect(Unit) {
        viewModel.effects.collect { effect ->
            when (effect) {
                // The focus post is gone, so this route has nothing to render.
                // Reuses the same exit the top-bar back arrow uses, so the
                // caller keeps owning how this screen is dismissed.
                PostDetailEffect.CloseAfterDelete -> currentOnBack()

                is PostDetailEffect.ShowError -> {
                    val message =
                        when (effect.error) {
                            PostDetailError.Network -> currentNetworkErrorMessage
                            PostDetailError.Unauthenticated -> currentUnauthErrorMessage
                            PostDetailError.NotFound -> currentNotFoundErrorMessage
                            is PostDetailError.Unknown -> currentUnknownErrorMessage
                        }
                    // Reject haptic — primarily a toggle-rejected cue (like /
                    // repost failed). Over-fires on the refresh-failure path
                    // too; acceptable since a buzz on any failed user-visible
                    // action isn't misleading.
                    haptics.rejected()
                    // Replace, don't stack — successive errors during a flapping
                    // network spell would otherwise queue snackbars indefinitely.
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(message = message)
                }
                is PostDetailEffect.NavigateToPost -> currentOnNavigateToPost(effect.postUri)
                is PostDetailEffect.NavigateToAuthor -> currentOnNavigateToAuthor(effect.authorDid)
                is PostDetailEffect.NavigateToComposer ->
                    currentOnReplyClick(effect.parentPostUri)
                is PostDetailEffect.NavigateToMediaViewer ->
                    currentOnNavigateToMediaViewer(effect.postUri, effect.imageIndex)
                is PostDetailEffect.NavigateToVideoPlayer ->
                    currentOnNavigateToVideoPlayer(effect.postUri)
                is PostDetailEffect.NavigateTo -> currentOnNavigateTo(effect.key)
                is PostDetailEffect.RequireSignIn -> signIn.request(effect.action, effect.trigger)
            }
        }
    }

    val onVideoTap =
        remember(viewModel) {
            { uri: String -> viewModel.handleEvent(PostDetailEvent.OnVideoTapped(uri)) }
        }
    val onRetryOutgoing =
        remember(viewModel) {
            { localId: String -> viewModel.handleEvent(PostDetailEvent.RetryOutgoing(localId)) }
        }
    val onDiscardOutgoing =
        remember(viewModel) {
            { localId: String -> viewModel.handleEvent(PostDetailEvent.DiscardOutgoing(localId)) }
        }

    // Every ancestor, the focus and every reply translate under the feed's
    // rules, through the same app-wide store: a post the feed translated opens
    // translated, and one translated here is translated back in the feed.
    val listState = rememberLazyListState()
    val translations =
        rememberPostTranslations(
            listState = listState,
            visiblePosts = {
                visibleThreadPosts(
                    visibleKeys = listState.layoutInfo.visibleItemsInfo.map { it.key },
                    items = state.items,
                )
            },
            translations = viewModel.translations,
        )
    AutoTranslateOffer(translations)

    val onMoreReplies =
        remember(viewModel) {
            { postUri: String -> viewModel.handleEvent(PostDetailEvent.OnMoreRepliesTapped(postUri)) }
        }
    val onMoreParents =
        remember(viewModel) {
            { postUri: String -> viewModel.handleEvent(PostDetailEvent.OnMoreParentsTapped(postUri)) }
        }
    val onOtherReplies = remember(viewModel) { { viewModel.handleEvent(PostDetailEvent.OnOtherRepliesTapped) } }

    PostDetailScreenContent(
        state = state,
        snackbarHostState = snackbarHostState,
        callbacks = callbacks,
        onBack = currentOnBack,
        onRetry = onRetry,
        onRefresh = onRefresh,
        onReply = onReply,
        onPostImageClick = onPostImageClick,
        onQuotedImageClick = onQuotedImageClick,
        onVideoTap = onVideoTap,
        onRetryOutgoing = onRetryOutgoing,
        onDiscardOutgoing = onDiscardOutgoing,
        modifier = modifier,
        listState = listState,
        translations = translations,
        onFocusFollowToggle = onFocusFollowToggle,
        onMoreReplies = onMoreReplies,
        onMoreParents = onMoreParents,
        onOtherReplies = onOtherReplies,
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PostDetailScreenContent(
    state: PostDetailState,
    snackbarHostState: SnackbarHostState,
    callbacks: PostCallbacks,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    onReply: () -> Unit = {},
    onPostImageClick: (postUri: String, imageIndex: Int) -> Unit = { _, _ -> },
    onQuotedImageClick: (quotedPostUri: String, imageIndex: Int) -> Unit = { _, _ -> },
    onVideoTap: (postUri: String) -> Unit = {},
    onRetryOutgoing: (localId: String) -> Unit = {},
    onDiscardOutgoing: (localId: String) -> Unit = {},
    // Shared by the top bar and the thread's LazyColumn: the bar reads it to
    // decide whether to show the focus author. Hoisted to the stateful screen,
    // which also drives translation from it.
    listState: LazyListState = rememberLazyListState(),
    translations: PostTranslationsHandle? = null,
    onFocusFollowToggle: () -> Unit = {},
    onMoreReplies: (postUri: String) -> Unit = {},
    onMoreParents: (postUri: String) -> Unit = {},
    onOtherReplies: () -> Unit = {},
    // Previews and screenshot fixtures capture one frame; without this they
    // would never show the posts above the focus. See [rememberPinnedThread].
    showAncestorsImmediately: Boolean = false,
) {
    // The opened post is pinned to the top: the rows above it join the list
    // only once it has been laid out. `thread.rows` is what the list renders.
    val thread = rememberPinnedThread(state.items, listState, showAncestorsImmediately)
    // The LazyColumn renders the rows 1:1 up to the focus (outgoing replies
    // only follow the focus or a reply), so this index IS the lazy-list index.
    val focusIndex = remember(thread.rows) { thread.rows.indexOfFirst { it is ThreadItem.Focus } }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            PostDetailTopBar(
                author = state.focusPost?.author,
                listState = listState,
                focusIndex = focusIndex,
                onBack = onBack,
            )
        },
        floatingActionButton = {
            // Design Decision 3 says "always visible, no hide-on-scroll",
            // which refers to scroll behavior. `showReplyFab` keeps the FAB
            // hidden through the default-Idle pre-load frame (a fresh
            // `PostDetailState()` is `Idle` with empty items, no focus) AND on
            // reply-gated threads where the focus post's threadgate disallows
            // this viewer (`canViewerReply == false`) — showing a reply
            // affordance the user can't act on would just dump them into a
            // composer that rejects the reply. Once an allowed Focus is in
            // items, the FAB stays visible across Idle ↔ Refreshing (refresh in
            // progress doesn't hide it).
            //
            // Standard FloatingActionButton (M3 baseline elevation, circle
            // shape, primaryContainer tint); the catalog's material3
            // 1.5.0-alpha18 ships M3 Expressive size variants but the design
            // intent is "Threads-style without the Threads-shape" — the
            // standard FAB nails the vocabulary without reaching for an
            // Expressive size we'd then have to tune for bottom-padding
            // clearance.
            if (state.showReplyFab) {
                FloatingActionButton(onClick = onReply) {
                    NubecitaIcon(
                        name = NubecitaIconName.Reply,
                        contentDescription = stringResource(R.string.postdetail_reply_fab_content_description),
                        filled = false,
                        modifier = Modifier.mirror(),
                    )
                }
            }
        },
    ) { padding ->
        when (val status = state.loadStatus) {
            PostDetailLoadStatus.InitialLoading ->
                LoadingState(contentPadding = padding)
            is PostDetailLoadStatus.InitialError ->
                ErrorState(
                    error = status.error,
                    onRetry = onRetry,
                    contentPadding = padding,
                )
            PostDetailLoadStatus.Idle,
            PostDetailLoadStatus.Refreshing,
            ->
                LoadedThread(
                    items = thread.rows,
                    trailingSpacePx = if (thread.hasTrailingSpacer) thread.trailingSpacePx else null,
                    isLoadingOtherReplies = state.isLoadingOtherReplies,
                    onMoreReplies = onMoreReplies,
                    onMoreParents = onMoreParents,
                    onOtherReplies = onOtherReplies,
                    outgoingReplies = state.outgoingReplies,
                    onRetryOutgoing = onRetryOutgoing,
                    onDiscardOutgoing = onDiscardOutgoing,
                    listState = listState,
                    isRefreshing = status is PostDetailLoadStatus.Refreshing,
                    onRefresh = onRefresh,
                    callbacks = callbacks,
                    onPostImageClick = onPostImageClick,
                    onQuotedImageClick = onQuotedImageClick,
                    onVideoTap = onVideoTap,
                    contentPadding = padding,
                    lastLikeTapPostUri = state.lastLikeTapPostUri,
                    lastRepostTapPostUri = state.lastRepostTapPostUri,
                    translations = translations,
                    focusFollowState = state.focusFollow.state,
                    onFocusFollowToggle = onFocusFollowToggle,
                )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun LoadedThread(
    items: ImmutableList<ThreadItem>,
    outgoingReplies: ImmutableList<OutgoingPostUi>,
    onRetryOutgoing: (localId: String) -> Unit,
    onDiscardOutgoing: (localId: String) -> Unit,
    listState: LazyListState,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
    callbacks: PostCallbacks,
    onPostImageClick: (postUri: String, imageIndex: Int) -> Unit,
    onQuotedImageClick: (quotedPostUri: String, imageIndex: Int) -> Unit,
    onVideoTap: (postUri: String) -> Unit,
    contentPadding: PaddingValues,
    lastLikeTapPostUri: String? = null,
    lastRepostTapPostUri: String? = null,
    translations: PostTranslationsHandle? = null,
    focusFollowState: FocusFollowState = FocusFollowState.Hidden,
    onFocusFollowToggle: () -> Unit = {},
    // Null when the list needs no trailing spacer row at all.
    trailingSpacePx: Int? = null,
    isLoadingOtherReplies: Boolean = false,
    onMoreReplies: (postUri: String) -> Unit = {},
    onMoreParents: (postUri: String) -> Unit = {},
    onOtherReplies: () -> Unit = {},
) {
    // Per-thread reveal state for covered (NSFW-labelled) media. Post-detail
    // covers (never drops) warned media, so every ancestor / focus / reply
    // PostCard can be revealed independently. Same @Stable PersistentSet +
    // listSaver shape as the feed.
    var revealedMedia by rememberSaveable(
        stateSaver = listSaver(save = { it.toList() }, restore = { it.toPersistentSet() }),
    ) { mutableStateOf(persistentSetOf<String>()) }
    // Bottom contentPadding clearance for the FAB so the bottom-most reply
    // can scroll fully above the floating composer affordance at end-of-
    // thread scroll position. Per design.md Decision 3 occlusion safeguard
    // (~80–100dp combined): 56dp standard FAB + 16dp Material edge spacing
    // + 16dp safety margin = 88dp.
    //
    // Preserves Scaffold's start/end insets (landscape system bars,
    // adaptive split-pane horizontal safe-area padding) instead of
    // hardcoding them to 0.dp — without this the thread content would
    // render under those insets on layouts that supply non-zero
    // horizontal padding. Resolution requires the LayoutDirection so RTL
    // locales pick up the right side of the inset pair.
    val layoutDirection = LocalLayoutDirection.current
    val mergedContentPadding =
        remember(contentPadding, layoutDirection) {
            PaddingValues(
                top = contentPadding.calculateTopPadding(),
                bottom = contentPadding.calculateBottomPadding() + FAB_BOTTOM_CLEARANCE,
                start = contentPadding.calculateStartPadding(layoutDirection),
                end = contentPadding.calculateEndPadding(layoutDirection),
            )
        }
    // Each outgoing reply renders directly under its parent row.
    val outgoingByParent = remember(outgoingReplies) { outgoingReplies.groupBy { it.replyToUri } }
    // Where the thread line runs between rows. Computed from the rows as
    // rendered, so a row is only ever joined to a neighbour that is on screen.
    val connectors = remember(items) { items.connectorFlags() }
    val density = LocalDensity.current
    NubecitaPullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = onRefresh,
        modifier = Modifier.fillMaxSize(),
        // Offset the indicator below the thread's TopAppBar. (nubecita-tfbc)
        indicatorPadding = contentPadding,
    ) {
        LazyColumn(
            // Stable tag (surfaced as a bare resource-id via testTagsAsResourceId)
            // so the marketing screenshot journey can await the loaded thread.
            modifier = Modifier.fillMaxSize().testTag(POST_DETAIL_LIST_TEST_TAG),
            state = listState,
            contentPadding = mergedContentPadding,
        ) {
            for ((rowIndex, threadItem) in items.withIndex()) {
                val line = connectors[rowIndex]
                item(key = threadItem.key, contentType = threadItem.rowContentType()) {
                    when (val item = threadItem) {
                        is ThreadItem.Ancestor -> {
                            val (videoSlot, quotedVideoSlot) =
                                rememberThreadPostVideoSlots(item.post, onVideoTap)
                            PostCard(
                                post = item.post,
                                connectAbove = line.above,
                                connectBelow = line.below,
                                callbacks = callbacks,
                                onImageClick = { index -> onPostImageClick(item.post.id, index) },
                                onQuotedImageClick = onQuotedImageClick,
                                videoEmbedSlot = videoSlot,
                                quotedVideoEmbedSlot = quotedVideoSlot,
                                animateLikeTap = item.post.id == lastLikeTapPostUri,
                                animateRepostTap = item.post.id == lastRepostTapPostUri,
                                isMediaRevealed = item.post.id in revealedMedia,
                                onRevealMedia = { revealedMedia = revealedMedia.adding(item.post.id) },
                                translation = translations?.stateOf(item.post),
                                onTranslate = { translations?.translate(item.post) },
                                onToggleTranslation = { translations?.toggleOriginal(item.post.id) },
                            )
                        }
                        is ThreadItem.Focus -> {
                            val (videoSlot, quotedVideoSlot) =
                                rememberThreadPostVideoSlots(item.post, onVideoTap)
                            // No container: the focus sits on the canvas with
                            // one gutter; emphasis comes from FocusPostCard's
                            // header, type and counts row. Every thread post
                            // (ancestor / focus / reply) wires onImageClick +
                            // onQuotedImageClick so a tap on any post's image
                            // opens the viewer for THAT post (nubecita-5g71).
                            Column {
                                FocusPostCard(
                                    post = item.post,
                                    connectAbove = line.above,
                                    followState = focusFollowState,
                                    onFollowToggle = onFocusFollowToggle,
                                    callbacks = callbacks,
                                    onImageClick = { index -> onPostImageClick(item.post.id, index) },
                                    onQuotedImageClick = onQuotedImageClick,
                                    videoEmbedSlot = videoSlot,
                                    quotedVideoEmbedSlot = quotedVideoSlot,
                                    animateLikeTap = item.post.id == lastLikeTapPostUri,
                                    animateRepostTap = item.post.id == lastRepostTapPostUri,
                                    isMediaRevealed = item.post.id in revealedMedia,
                                    onRevealMedia = { revealedMedia = revealedMedia.adding(item.post.id) },
                                    translation = translations?.stateOf(item.post),
                                    onTranslate = { translations?.translate(item.post) },
                                    onToggleTranslation = { translations?.toggleOriginal(item.post.id) },
                                )
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            }
                        }
                        is ThreadItem.Reply -> {
                            val (videoSlot, quotedVideoSlot) =
                                rememberThreadPostVideoSlots(item.post, onVideoTap)
                            PostCard(
                                post = item.post,
                                connectAbove = line.above,
                                connectBelow = line.below,
                                callbacks = callbacks,
                                onImageClick = { index -> onPostImageClick(item.post.id, index) },
                                onQuotedImageClick = onQuotedImageClick,
                                videoEmbedSlot = videoSlot,
                                quotedVideoEmbedSlot = quotedVideoSlot,
                                animateLikeTap = item.post.id == lastLikeTapPostUri,
                                animateRepostTap = item.post.id == lastRepostTapPostUri,
                                isMediaRevealed = item.post.id in revealedMedia,
                                onRevealMedia = { revealedMedia = revealedMedia.adding(item.post.id) },
                                translation = translations?.stateOf(item.post),
                                onTranslate = { translations?.translate(item.post) },
                                onToggleTranslation = { translations?.toggleOriginal(item.post.id) },
                            )
                        }
                        is ThreadItem.Blocked ->
                            // m31.6 (oftc.6) — proper tombstone visual replaces the
                            // earlier inline "Post unavailable" Text. The Unblock
                            // CTA is intentionally null here until oftc.4 lands the
                            // real unblock RPC + optimistic state — wiring an empty
                            // onClick lambda would mislead users about what tapping
                            // does (silently nothing). NotFound has no recovery
                            // path, so [NotFoundPostCard] never carries a CTA.
                            BlockedPostCard(onUnblock = null)
                        is ThreadItem.NotFound -> NotFoundPostCard()
                        // A guest opened a thread whose author asks for
                        // signed-in viewers. The mapper returns this as the
                        // whole thread, so the prompt fills the list.
                        is ThreadItem.SignedInOnly -> {
                            val signIn = LocalSignInLauncher.current
                            ReportSignInPrompt(SignInTrigger.AuthorSignedInOnly)
                            SignInPrompt(
                                variant = SignInPromptVariant.SignedInOnlyAuthor,
                                onSignIn = { signIn.signIn(SignInTrigger.AuthorSignedInOnly) },
                                onCreateAccount = { signIn.createAccount(SignInTrigger.AuthorSignedInOnly) },
                                modifier = Modifier.fillParentMaxSize(),
                            )
                        }
                        // The three rows that continue a thread the server
                        // returned only in part. The first two open the post
                        // they name; the last loads its replies in place.
                        is ThreadItem.MoreParents ->
                            ThreadReadMore(
                                label = stringResource(R.string.postdetail_read_earlier_posts),
                                onClick = { onMoreParents(item.postUri) },
                                connectBelow = line.below,
                            )
                        is ThreadItem.MoreReplies ->
                            ThreadReadMore(
                                label = stringResource(R.string.postdetail_read_more_replies),
                                onClick = { onMoreReplies(item.postUri) },
                                connectAbove = line.above,
                            )
                        ThreadItem.OtherReplies ->
                            ThreadReadMore(
                                label = stringResource(R.string.postdetail_show_more_replies),
                                onClick = onOtherReplies,
                                isLoading = isLoadingOtherReplies,
                            )
                    }
                }
                outgoingByParent[threadItem.parentPostId()]?.forEach { reply ->
                    item(key = "outgoing:${reply.localId}", contentType = "outgoing") {
                        OutgoingPostCard(
                            item = reply,
                            onRetry = { onRetryOutgoing(reply.localId) },
                            onDiscard = { onDiscardOutgoing(reply.localId) },
                            callbacks = callbacks,
                            onImageClick = { index -> onPostImageClick(reply.post.id, index) },
                        )
                    }
                }
            }
            if (trailingSpacePx != null) {
                // Room under a short thread, so the opened post can sit at the
                // top of the viewport with the earlier posts above the fold.
                // Always the last row: the pinning arithmetic counts on it.
                item(key = THREAD_TRAILING_SPACE_KEY, contentType = "trailing-space") {
                    Spacer(Modifier.height(with(density) { trailingSpacePx.toDp() }))
                }
            }
        }
    }
}

private const val THREAD_TRAILING_SPACE_KEY = "thread-trailing-space"

/**
 * Which rows may reuse each other's composition as the list scrolls: post
 * cards with post cards, and so on. The thread mixes five kinds of row, and
 * without this a recycled slot would be rebuilt from scratch on every change
 * of kind.
 */
private fun ThreadItem.rowContentType(): String =
    when (this) {
        is ThreadItem.Ancestor, is ThreadItem.Reply -> "post"
        is ThreadItem.Focus -> "focus"
        is ThreadItem.MoreParents, is ThreadItem.MoreReplies, ThreadItem.OtherReplies -> "read-more"
        is ThreadItem.Blocked -> "blocked"
        is ThreadItem.NotFound -> "not-found"
        is ThreadItem.SignedInOnly -> "signed-in-only"
    }

/**
 * Builds the parent + quoted `VideoPosterEmbed` slot lambdas for one
 * thread PostCard, hoisting them inside a `remember` keyed on the
 * post URI + tap callback so the per-item closures stay stable across
 * recompositions (PostCallbacks-style stability — without it the slot
 * lambdas would re-allocate every recomposition and defeat PostCard's
 * skip optimizations). Quoted slot is `null` when the post's embed
 * doesn't carry a quoted record, so `EmbedSlot` falls through to the
 * outer-card tap as the KDoc contract requires.
 */
@Composable
private fun rememberThreadPostVideoSlots(
    post: PostUi,
    onVideoTap: (postUri: String) -> Unit,
): Pair<@Composable (EmbedUi.Video, MediaCover?) -> Unit, (@Composable (QuotedEmbedUi.Video) -> Unit)?> {
    val parentUri = post.id
    val videoSlot: @Composable (EmbedUi.Video, MediaCover?) -> Unit =
        remember(parentUri, onVideoTap) {
            val tap = { onVideoTap(parentUri) }
            val slot: @Composable (EmbedUi.Video, MediaCover?) -> Unit = { video, cover ->
                VideoPosterEmbed(
                    posterUrl = video.posterUrl,
                    aspectRatio = video.aspectRatio,
                    altText = video.altText,
                    onTap = tap,
                    cover = cover,
                )
            }
            slot
        }
    val quotedUri = post.embed.quotedRecord?.uri
    val quotedSlot: (@Composable (QuotedEmbedUi.Video) -> Unit)? =
        remember(quotedUri, onVideoTap) {
            if (quotedUri == null) {
                null
            } else {
                val tap = { onVideoTap(quotedUri) }
                val slot: @Composable (QuotedEmbedUi.Video) -> Unit = { qVideo ->
                    VideoPosterEmbed(
                        posterUrl = qVideo.posterUrl,
                        aspectRatio = qVideo.aspectRatio,
                        altText = qVideo.altText,
                        onTap = tap,
                    )
                }
                slot
            }
        }
    return videoSlot to quotedSlot
}

@Composable
private fun LoadingState(contentPadding: PaddingValues) {
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(contentPadding),
        contentAlignment = Alignment.Center,
    ) {
        NubecitaWavyProgressIndicator()
    }
}

@Composable
private fun ErrorState(
    error: PostDetailError,
    onRetry: () -> Unit,
    contentPadding: PaddingValues,
) {
    val titleRes =
        when (error) {
            PostDetailError.Network -> R.string.postdetail_error_network_title
            PostDetailError.Unauthenticated -> R.string.postdetail_error_unauthenticated_title
            PostDetailError.NotFound -> R.string.postdetail_error_notfound_title
            is PostDetailError.Unknown -> R.string.postdetail_error_unknown_title
        }
    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .padding(contentPadding)
                .padding(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleMedium,
            )
            // NotFound is terminal — retry can't recover (the post is
            // gone). Suppress the action button for that variant; show
            // it for every recoverable error.
            if (error !is PostDetailError.NotFound) {
                TextButton(onClick = onRetry) {
                    Text(stringResource(R.string.postdetail_error_action))
                }
            }
        }
    }
}

// ---------- Previews -------------------------------------------------------

@Preview(name = "InitialLoading", showBackground = true)
@Preview(name = "InitialLoading — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenInitialLoadingPreview() {
    NubecitaTheme {
        PostDetailScreenPreviewHost(
            state = PostDetailState(loadStatus = PostDetailLoadStatus.InitialLoading),
        )
    }
}

@Preview(name = "InitialError — Network", showBackground = true)
@Preview(name = "InitialError — Network — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenInitialErrorNetworkPreview() {
    NubecitaTheme {
        PostDetailScreenPreviewHost(
            state =
                PostDetailState(
                    loadStatus = PostDetailLoadStatus.InitialError(PostDetailError.Network),
                ),
        )
    }
}

@Preview(name = "InitialError — NotFound", showBackground = true)
@Preview(name = "InitialError — NotFound — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenInitialErrorNotFoundPreview() {
    NubecitaTheme {
        PostDetailScreenPreviewHost(
            state =
                PostDetailState(
                    loadStatus = PostDetailLoadStatus.InitialError(PostDetailError.NotFound),
                ),
        )
    }
}

@Preview(name = "Loaded", showBackground = true)
@Preview(name = "Loaded — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenLoadedPreview() {
    NubecitaTheme {
        PostDetailScreenPreviewHost(
            state = PostDetailState(items = previewThread(), loadStatus = PostDetailLoadStatus.Idle),
        )
    }
}

@Preview(name = "Loaded + Refreshing", showBackground = true)
@Preview(name = "Loaded + Refreshing — dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenLoadedRefreshingPreview() {
    NubecitaTheme {
        PostDetailScreenPreviewHost(
            state = PostDetailState(items = previewThread(), loadStatus = PostDetailLoadStatus.Refreshing),
        )
    }
}

/**
 * Stateless preview/test host — wraps [PostDetailScreenContent] with a
 * fresh `SnackbarHostState` and a fixed clock so the call site only
 * supplies the `state` to vary across previews.
 */
@Composable
private fun PostDetailScreenPreviewHost(state: PostDetailState) {
    val snackbarHostState = remember { SnackbarHostState() }
    // Provide a fixed clock so PostCard's relative-time label stays
    // deterministic across IDE re-renders — pairs with PREVIEW_CREATED_AT
    // below so the rendered relative-time label is "2h" forever.
    CompositionLocalProvider(LocalClock provides PreviewClock) {
        PostDetailScreenContent(
            state = state,
            snackbarHostState = snackbarHostState,
            callbacks = PostCallbacks.None,
            onBack = {},
            onRetry = {},
            onRefresh = {},
            showAncestorsImmediately = true,
        )
    }
}

/**
 * Stable `testTag` on the loaded thread's `LazyColumn`. Surfaced as a bare
 * resource-id via `testTagsAsResourceId` so UiAutomator (the marketing
 * screenshot journey) can await a fully-loaded post-detail before capturing.
 */
internal const val POST_DETAIL_LIST_TEST_TAG: String = "post_detail_list"

/**
 * Bottom contentPadding added to the LazyColumn so the bottom-most reply
 * scrolls fully above the floating composer FAB at end-of-thread (per
 * design.md Decision 3 occlusion safeguard, target 80–100dp combined). The
 * same 88dp the Home feed and the You tab leave under their Compose button.
 * Captured by the screenshot fixture at end-of-thread scroll position.
 */
private val FAB_BOTTOM_CLEARANCE = FloatingButtonBottomClearance

private val PREVIEW_NOW = Instant.parse("2026-04-26T12:00:00Z")
private val PREVIEW_CREATED_AT = Instant.parse("2026-04-26T10:00:00Z")

private object PreviewClock : Clock {
    override fun now(): Instant = PREVIEW_NOW
}

private fun previewPost(
    id: String,
    text: String = "Preview post $id — sample post-detail content.",
): PostUi =
    PostUi(
        id = "post-$id",
        cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
        author =
            AuthorUi(
                did = "did:plc:preview-$id",
                handle = "preview$id.bsky.social",
                displayName = "Preview $id",
                avatarUrl = null,
            ),
        createdAt = PREVIEW_CREATED_AT,
        text = text,
        facets = persistentListOf(),
        embed = EmbedUi.Empty,
        stats = PostStatsUi(replyCount = 1, repostCount = 2, likeCount = 12),
        viewer = ViewerStateUi(),
        repostedBy = null,
    )

/**
 * Mixed thread fixture for the loaded previews: one ancestor, the
 * focus, an inline blocked sibling, and two top-level replies. Hits
 * every rendered ThreadItem variant in m28.5.1's mapper output (Fold
 * is reserved for m28.5.2 so it's omitted).
 */
private fun previewThread(): ImmutableList<ThreadItem> =
    persistentListOf<ThreadItem>(
        ThreadItem.Ancestor(post = previewPost("ancestor", text = "Ancestor — what kicked off the thread.")),
        ThreadItem.Focus(post = previewPost("focus", text = "Focused post — the one tapped from the feed.")),
        ThreadItem.Blocked(uri = "at://did:plc:blocked/app.bsky.feed.post/blocked", authorDid = "did:plc:blocked"),
        ThreadItem.Reply(post = previewPost("reply-1", text = "Top-level reply — direct child of the focus."), depth = 1),
        ThreadItem.Reply(post = previewPost("reply-2", text = "Another top-level reply — sibling of reply-1."), depth = 1),
    )

/** The post a reply in this thread would hang under: the focus or a reply. */
private fun ThreadItem.parentPostId(): String? =
    when (this) {
        is ThreadItem.Focus -> post.id
        is ThreadItem.Reply -> post.id
        else -> null
    }
