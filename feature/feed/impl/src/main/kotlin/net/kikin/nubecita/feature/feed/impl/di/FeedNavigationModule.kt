package net.kikin.nubecita.feature.feed.impl.di

import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import dagger.multibindings.IntoSet
import net.kikin.nubecita.core.common.navigation.EntryProviderInstaller
import net.kikin.nubecita.core.common.navigation.LocalAppNavigator
import net.kikin.nubecita.core.common.navigation.LocalMainShellNavState
import net.kikin.nubecita.core.common.navigation.LocalSharedImageSurface
import net.kikin.nubecita.core.common.navigation.MainShell
import net.kikin.nubecita.core.common.navigation.SharedImageSurfaces
import net.kikin.nubecita.data.models.FeedKind
import net.kikin.nubecita.designsystem.R
import net.kikin.nubecita.designsystem.adaptive.nubecitaListPane
import net.kikin.nubecita.designsystem.component.DetailPaneEmptyState
import net.kikin.nubecita.designsystem.icon.NubecitaIconName
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.feed.api.CompanionFeed
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.feed.api.FeedView
import net.kikin.nubecita.feature.feed.impl.FeedHost
import net.kikin.nubecita.feature.feed.impl.FeedPinViewModel
import net.kikin.nubecita.feature.feed.impl.FeedViewModel
import net.kikin.nubecita.feature.feed.impl.FeedViewScreen
import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import net.kikin.nubecita.feature.videoplayer.api.VideoPlayerRoute

@Module
@InstallIn(SingletonComponent::class)
internal object FeedNavigationModule {
    @OptIn(ExperimentalMaterial3AdaptiveApi::class)
    @Provides
    @IntoSet
    @MainShell
    fun provideFeedEntries(): EntryProviderInstaller =
        {
            entry<Feed>(
                // Marks the Feed entry as the list pane in `MainShell`'s inner
                // NavDisplay's ListDetailSceneStrategy. On compact widths the
                // strategy collapses to single-pane and the placeholder is not
                // composed; on medium/expanded widths the placeholder fills the
                // detail pane until a `detailPane()`-tagged entry is pushed.
                metadata =
                    nubecitaListPane(
                        detailPlaceholder = {
                            DetailPaneEmptyState(
                                icon = NubecitaIconName.Article,
                                message = stringResource(R.string.nubecita_detail_pane_select_post),
                            )
                        },
                    ),
            ) {
                val navState = LocalMainShellNavState.current
                val isTopRoute = navState.backStack.lastOrNull() == Feed
                val appNavigator = LocalAppNavigator.current
                CompositionLocalProvider(
                    LocalSharedImageSurface provides SharedImageSurfaces.FEED,
                ) {
                    FeedHost(
                        isTopRoute = isTopRoute,
                        onNavigateToPost = { uri -> navState.add(PostDetailRoute(postUri = uri)) },
                        onNavigateToAuthor = { handle -> navState.add(Profile(handle = handle)) },
                        // Image-in-PostCard tap skips PostDetail — open the
                        // MediaViewer directly with the carousel's start index.
                        onNavigateToMediaViewer = { uri, idx ->
                            appNavigator.goTo(
                                MediaViewerRoute(
                                    postUri = uri,
                                    imageIndex = idx,
                                    contextKey = SharedImageSurfaces.FEED,
                                ),
                            )
                        },
                        // Video-in-PostCard tap skips PostDetail. The
                        // fullscreen player route is registered on the OUTER
                        // NavDisplay (@OuterShell, same as MediaViewer), so
                        // push via appNavigator — pushing onto MainShell's
                        // inner back stack would leave the bottom-nav chrome
                        // visible behind the supposedly fullscreen canvas.
                        // SharedVideoPlayer is process-scoped, so the
                        // feed → fullscreen instance-transfer holds across
                        // the shell boundary too.
                        onNavigateToVideoPlayer = { uri ->
                            appNavigator.goTo(VideoPlayerRoute(postUri = uri))
                        },
                        // Generic tab-internal sub-route push — pushed onto
                        // MainShell's inner back stack so the @MainShell
                        // entry provider for the key resolves it (e.g. the
                        // Report dialog provider from :feature:moderation:impl).
                        // Keeping the host-side callback shape ((NavKey) -> Unit)
                        // means the screen doesn't directly read
                        // LocalMainShellNavState — mirrors the canonical
                        // Nav3 modular-hilt recipe and matches the other
                        // nav callbacks above.
                        onNavigateTo = { key -> navState.add(key) },
                        // Just push ComposerRoute — its entry is tagged
                        // `adaptiveDialog()`, so AdaptiveDialogSceneStrategy renders
                        // it full-screen at Compact and as a centered Dialog at
                        // Medium/Expanded. No width branching here.
                        onComposeClick = { navState.add(ComposerRoute()) },
                        // Per-post reply tap target on every PostCard. Does NOT pass
                        // through FeedViewModel — the screen-level handler pushes
                        // ComposerRoute(replyToUri) directly; same adaptive dialog
                        // presentation as onComposeClick.
                        onReplyClick = { uri -> navState.add(ComposerRoute(replyToUri = uri)) },
                        // "Quote post" from a PostCard's repost menu — pushes the
                        // composer with the quoted post attached (quote mode).
                        onQuoteClick = { uri -> navState.add(ComposerRoute(quotePostUri = uri)) },
                    )
                }
            }
        }

    /**
     * [FeedView] — a custom / generator feed screen.
     *
     * Full-screen on Compact, NOT wrapped in `adaptiveDialog()`: mirrors
     * PostDetail / Profile where the content is a paginated list. On
     * Medium/Expanded it takes the DETAIL pane role (like `Hashtag` and
     * `Profile(handle = …)`): it is a sub-route pushed from Search, so
     * without a pane role it would replace the list and stretch across the
     * whole window. Its post taps stack above it in the same pane.
     *
     * Nav-callback wiring follows the same pattern as [provideFeedEntries]:
     * `LocalMainShellNavState` for inner back-stack pushes, `LocalAppNavigator`
     * for outer-shell routes (MediaViewer / VideoPlayer) that must escape the
     * NavigationSuiteScaffold chrome.
     */
    @OptIn(ExperimentalMaterial3AdaptiveApi::class)
    @Provides
    @IntoSet
    @MainShell
    fun provideFeedViewEntries(): EntryProviderInstaller =
        {
            entry<FeedView>(metadata = ListDetailSceneStrategy.detailPane()) { route ->
                FeedViewEntry(feedUri = route.feedUri, displayName = route.displayName)
            }
            entry<CompanionFeed> { route ->
                FeedViewEntry(
                    feedUri = route.feedUri,
                    displayName = route.displayName,
                    kind = if (route.isList) FeedKind.List else FeedKind.Generator,
                    isCompanion = true,
                )
            }
        }
}

@Composable
private fun FeedViewEntry(
    feedUri: String,
    displayName: String?,
    kind: FeedKind = FeedKind.Generator,
    isCompanion: Boolean = false,
) {
    val navState = LocalMainShellNavState.current
    val appNavigator = LocalAppNavigator.current
    CompositionLocalProvider(
        LocalSharedImageSurface provides SharedImageSurfaces.FEED_VIEW,
    ) {
        FeedViewScreen(
            feedUri = feedUri,
            displayName = displayName,
            kind = kind,
            isCompanion = isCompanion,
            onBack = { navState.removeLast() },
            onNavigateToPost = { uri -> navState.add(PostDetailRoute(postUri = uri)) },
            onNavigateToAuthor = { handle -> navState.add(Profile(handle = handle)) },
            onNavigateToMediaViewer = { uri, idx ->
                appNavigator.goTo(
                    MediaViewerRoute(
                        postUri = uri,
                        imageIndex = idx,
                        contextKey = SharedImageSurfaces.FEED_VIEW,
                    ),
                )
            },
            onNavigateToVideoPlayer = { uri ->
                appNavigator.goTo(VideoPlayerRoute(postUri = uri))
            },
            onNavigateTo = { key -> navState.add(key) },
            onReplyClick = { uri -> navState.add(ComposerRoute(replyToUri = uri)) },
            onQuoteClick = { uri -> navState.add(ComposerRoute(quotePostUri = uri)) },
            // Per-NavEntry VMs: hiltViewModel() scopes each to the
            // FeedView back-stack entry via rememberViewModelStoreNavEntryDecorator.
            // FeedPinViewModel uses the assisted factory so the feedUri
            // flows into its constructor without a SavedStateHandle decode.
            viewModel = hiltViewModel<FeedViewModel>(),
            pinViewModel =
                hiltViewModel<FeedPinViewModel, FeedPinViewModel.Factory>(
                    creationCallback = { factory -> factory.create(feedUri) },
                ),
        )
    }
}
