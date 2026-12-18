package net.kikin.nubecita.feature.postdetail.impl

import android.content.res.Configuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.time.LocalClock
import net.kikin.nubecita.core.posttranslation.ui.PostTranslationsHandle
import net.kikin.nubecita.core.posttranslation.ui.previewPostTranslations
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostTranslationUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ThreadItem
import net.kikin.nubecita.data.models.ThreadPositionUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.component.PostCallbacks
import net.kikin.nubecita.designsystem.preview.NubecitaCanvasPreviewTheme
import kotlin.time.Clock
import kotlin.time.Instant

/**
 * Screenshot baselines for `PostDetailScreen`'s render-state matrix:
 * initial-loading, three initial-error variants (Network, NotFound,
 * Unauthenticated), loaded, and loaded+refreshing — each in light + dark.
 * Driven through `PostDetailScreenContent` directly with fixture
 * `PostDetailState` inputs so the captures are deterministic across
 * machines (no Hilt graph, no live network, no animation).
 */

@PreviewTest
@Preview(name = "initial-loading-light", showBackground = true)
@Preview(name = "initial-loading-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenInitialLoadingScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state = PostDetailState(loadStatus = PostDetailLoadStatus.InitialLoading),
        )
    }
}

@PreviewTest
@Preview(name = "initial-error-network-light", showBackground = true)
@Preview(name = "initial-error-network-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenInitialErrorNetworkScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    loadStatus = PostDetailLoadStatus.InitialError(PostDetailError.Network),
                ),
        )
    }
}

@PreviewTest
@Preview(name = "initial-error-notfound-light", showBackground = true)
@Preview(name = "initial-error-notfound-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenInitialErrorNotFoundScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    loadStatus = PostDetailLoadStatus.InitialError(PostDetailError.NotFound),
                ),
        )
    }
}

@PreviewTest
@Preview(name = "initial-error-unauth-light", showBackground = true)
@Preview(name = "initial-error-unauth-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenInitialErrorUnauthScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    loadStatus = PostDetailLoadStatus.InitialError(PostDetailError.Unauthenticated),
                ),
        )
    }
}

@PreviewTest
@Preview(name = "loaded-light", showBackground = true)
@Preview(name = "loaded-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenLoadedScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state = PostDetailState(items = fixtureThread(), loadStatus = PostDetailLoadStatus.Idle),
        )
    }
}

@PreviewTest
@Preview(name = "loaded-refreshing-light", showBackground = true)
@Preview(name = "loaded-refreshing-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenLoadedRefreshingScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state = PostDetailState(items = fixtureThread(), loadStatus = PostDetailLoadStatus.Refreshing),
        )
    }
}

/**
 * The visual contract m28.5.2 ships: Focus Post on `surfaceContainerHigh`
 * with 24dp rounded corners, sat between Ancestor(s) and Reply rows on
 * the default `surface` background. Pure ancestor → focus → replies
 * shape (no Blocked / NotFound inline siblings) so the fixture's only
 * purpose is locking the container-color + shape contrast.
 *
 * Per `add-postdetail-m3-expressive-treatment` design Decision 6, the
 * contrast pair MUST be captured in BOTH light and dark themes — light-
 * only or dark-only would let an asymmetry (crisp in one mode, washed
 * out in the other) ship without explicit human review.
 */
@PreviewTest
@Preview(name = "container-hierarchy-light", showBackground = true)
@Preview(name = "container-hierarchy-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenContainerHierarchyScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state = PostDetailState(items = containerHierarchyThread(), loadStatus = PostDetailLoadStatus.Idle),
        )
    }
}

/**
 * Translation in a thread: the focus shows the translation the feed made
 * (attribution and "Show original" in place of the chip), one reply in a
 * language not on the auto list shows the Translate chip, and one the reader
 * reverted shows its original with "Show translation". Three distinct footers,
 * so a regression that drops any of them changes the capture.
 */
@PreviewTest
@Preview(name = "translated-thread-light", showBackground = true)
@Preview(name = "translated-thread-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenTranslatedThreadScreenshot() {
    val focus = fixturePost("ja-focus", text = "今日の東京はとても暑いです。駅までの道のりで汗だくになりました。")
    val offered = fixturePost("de-reply", text = "In Berlin regnet es seit drei Tagen. Ich würde gerne tauschen!")
    val reverted = fixturePost("ja-reply", text = "麦茶を冷やしておくのがおすすめです。")
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    items =
                        persistentListOf<ThreadItem>(
                            ThreadItem.Focus(post = focus),
                            ThreadItem.Reply(post = offered, depth = 1),
                            ThreadItem.Reply(post = reverted, depth = 1),
                        ),
                    loadStatus = PostDetailLoadStatus.Idle,
                ),
            translations =
                previewPostTranslations(
                    mapOf(
                        focus.id to
                            PostTranslationUi.Shown(
                                sourceLanguage = "ja",
                                text = "It is very hot in Tokyo today. I got sweaty on the way to the station.",
                                facets = persistentListOf(),
                            ),
                        offered.id to PostTranslationUi.Offered("de"),
                        reverted.id to PostTranslationUi.OriginalShown("ja"),
                    ),
                ),
        )
    }
}

/**
 * Single Focus post with no ancestors and no replies — locks the
 * standalone-post rendering shape (the surfaceContainerHigh container
 * sits in isolation, top of the screen below the TopAppBar; the FAB
 * still anchors at the bottom).
 */
@PreviewTest
@Preview(name = "single-post-light", showBackground = true)
@Composable
private fun PostDetailScreenSinglePostScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    items =
                        persistentListOf(
                            ThreadItem.Focus(post = fixturePost("solo", text = "Standalone post — no thread context.")),
                        ),
                    loadStatus = PostDetailLoadStatus.Idle,
                ),
        )
    }
}

/**
 * Reply-gated focus — the focus post's threadgate disallows this viewer
 * (`viewer.canViewerReply == false`), so `showReplyFab` is false and the
 * Scaffold's `floatingActionButton` slot renders nothing. This baseline
 * locks the FAB-absent rendering (nubecita-d4zo): same standalone-focus
 * shape as `single-post`, minus the bottom-anchored reply affordance.
 */
@PreviewTest
@Preview(name = "reply-gated-no-fab-light", showBackground = true)
@Composable
private fun PostDetailScreenReplyGatedScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    items =
                        persistentListOf<ThreadItem>(
                            ThreadItem.Focus(
                                post =
                                    fixturePost("gated", text = "Reply-gated post — only people the author follows can reply.")
                                        .copy(viewer = ViewerStateUi(canViewerReply = false)),
                            ),
                        ),
                    loadStatus = PostDetailLoadStatus.Idle,
                ),
        )
    }
}

/**
 * Top-level `ThreadItem.Blocked` — the lexicon's `#blockedPost` at
 * focus position renders as an inline-row placeholder (NOT a top-level
 * `PostDetailLoadStatus.BlockedRoot` — that variant doesn't exist;
 * blocked roots come through the mapper as a single `ThreadItem.Blocked`
 * entry per the m28.5.1 contract).
 */
@PreviewTest
@Preview(name = "blocked-root-light", showBackground = true)
@Composable
private fun PostDetailScreenBlockedRootScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    items =
                        persistentListOf<ThreadItem>(
                            ThreadItem.Blocked(uri = "at://did:plc:blocked/app.bsky.feed.post/blocked", authorDid = "did:plc:blocked"),
                        ),
                    loadStatus = PostDetailLoadStatus.Idle,
                ),
        )
    }
}

/**
 * A guest opened a thread whose author shows posts to signed-in readers
 * only: the mapper returns a single `ThreadItem.SignedInOnly`, and the
 * sign-in prompt fills the list.
 */
@PreviewTest
@Preview(name = "signed-in-only-light", showBackground = true)
@Preview(name = "signed-in-only-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenSignedInOnlyScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    items = persistentListOf<ThreadItem>(ThreadItem.SignedInOnly(uri = "at://did:plc:quiet/app.bsky.feed.post/p")),
                    loadStatus = PostDetailLoadStatus.Idle,
                ),
        )
    }
}

/**
 * Focus post carrying a 3-image embed — confirms the m28.5.2 mapping
 * extraction (Phase 0) projects images correctly through to the focus
 * surface, AND that the design system's HorizontalMultiBrowseCarousel
 * branch (Phase 1) renders inside the surfaceContainerHigh container.
 *
 * Pre-m28.5.2 the focus would have collapsed to `EmbedUi.Empty`
 * regardless of the lexicon-side embed (m28.5.1 placeholder); this
 * fixture is the regression baseline that locks the full embed
 * dispatch path on the post-detail screen.
 */
@PreviewTest
@Preview(name = "multi-image-carousel-at-focus-light", showBackground = true)
@Composable
private fun PostDetailScreenMultiImageCarouselAtFocusScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    items =
                        persistentListOf<ThreadItem>(
                            ThreadItem.Focus(
                                post =
                                    fixturePost("focus-with-3-images")
                                        .copy(
                                            embed =
                                                EmbedUi.Images(
                                                    items =
                                                        persistentListOf(
                                                            net.kikin.nubecita.data.models.ImageUi(
                                                                fullsizeUrl = "https://example.com/preview-0.jpg",
                                                                thumbUrl = "https://example.com/preview-0.jpg",
                                                                altText = "Image 0",
                                                                aspectRatio = 1.5f,
                                                            ),
                                                            net.kikin.nubecita.data.models.ImageUi(
                                                                fullsizeUrl = "https://example.com/preview-1.jpg",
                                                                thumbUrl = "https://example.com/preview-1.jpg",
                                                                altText = "Image 1",
                                                                aspectRatio = 1.5f,
                                                            ),
                                                            net.kikin.nubecita.data.models.ImageUi(
                                                                fullsizeUrl = "https://example.com/preview-2.jpg",
                                                                thumbUrl = "https://example.com/preview-2.jpg",
                                                                altText = "Image 2",
                                                                aspectRatio = 1.5f,
                                                            ),
                                                        ),
                                                ),
                                        ),
                            ),
                        ),
                    loadStatus = PostDetailLoadStatus.Idle,
                ),
        )
    }
}

// ---------- an author thread, in order ----------

/**
 * Opened at post 3 of 5: posts 1 and 2 above, joined down into the opened
 * post; 4 and 5 below, joined to each other; then someone else's reply. No line
 * leaves the opened post, and every thread post carries its position.
 */
@PreviewTest
@Preview(name = "author-thread-opened-mid-light", showBackground = true, heightDp = 1400)
@Preview(name = "author-thread-opened-mid-dark", showBackground = true, heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenAuthorThreadScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state =
                PostDetailState(
                    items =
                        persistentListOf(
                            ThreadItem.Ancestor(post = threadPost(1)),
                            ThreadItem.Ancestor(post = threadPost(2)),
                            ThreadItem.Focus(post = threadPost(3)),
                            ThreadItem.Reply(post = threadPost(4), depth = 1),
                            ThreadItem.Reply(post = threadPost(5), depth = 2),
                            ThreadItem.Reply(post = fixturePost("reply-1", text = "Someone else's reply to the opened post."), depth = 1),
                        ),
                    loadStatus = PostDetailLoadStatus.Idle,
                ),
        )
    }
}

/**
 * A thread the server returned in part: earlier posts cut above, the author's
 * thread cut below, and replies left out. One row for each way on.
 */
@PreviewTest
@Preview(name = "partial-thread-rows-light", showBackground = true, heightDp = 1400)
@Preview(name = "partial-thread-rows-dark", showBackground = true, heightDp = 1400, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostDetailScreenPartialThreadScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(state = PostDetailState(items = partialThread(), loadStatus = PostDetailLoadStatus.Idle))
    }
}

@PreviewTest
@Preview(name = "partial-thread-loading-other-replies-light", showBackground = true, heightDp = 1400)
@Composable
private fun PostDetailScreenLoadingOtherRepliesScreenshot() {
    NubecitaCanvasPreviewTheme {
        PostDetailScreenScreenshotHost(
            state = PostDetailState(items = partialThread(), loadStatus = PostDetailLoadStatus.Idle, isLoadingOtherReplies = true),
        )
    }
}

private fun threadPost(index: Int): PostUi =
    fixturePost("thread-$index", text = "Post $index of the author's thread.").let { post ->
        post.copy(
            author = post.author.copy(did = "did:plc:fixture-thread", handle = "threadauthor.bsky.social", displayName = "Thread Author"),
            threadPosition = ThreadPositionUi(index = index, count = 5),
        )
    }

private fun partialThread(): ImmutableList<ThreadItem> =
    persistentListOf(
        ThreadItem.MoreParents(postUri = "post-thread-2"),
        ThreadItem.Ancestor(post = threadPost(2)),
        ThreadItem.Focus(post = threadPost(3)),
        ThreadItem.Reply(post = threadPost(4), depth = 1),
        ThreadItem.MoreReplies(postUri = "post-thread-4", count = 1, depth = 1),
        ThreadItem.Reply(post = fixturePost("reply-1", text = "Someone else's reply to the opened post."), depth = 1),
        ThreadItem.OtherReplies,
    )

@Composable
private fun PostDetailScreenScreenshotHost(
    state: PostDetailState,
    translations: PostTranslationsHandle? = null,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    // Provide a fixed clock so PostCard's relative-time label is
    // deterministic — pairs with FIXTURE_CREATED_AT below to render "2h"
    // forever. No Clock.System.now() reads happen anywhere in this file.
    CompositionLocalProvider(LocalClock provides FixtureClock) {
        PostDetailScreenContent(
            state = state,
            snackbarHostState = snackbarHostState,
            callbacks = PostCallbacks.None,
            onBack = {},
            onRetry = {},
            onRefresh = {},
            translations = translations,
            // One frame is all a screenshot gets, so the posts above the focus
            // are shown at once instead of after the focus has been placed.
            showAncestorsImmediately = true,
        )
    }
}

private val FIXTURE_NOW = Instant.parse("2026-04-26T12:00:00Z")
private val FIXTURE_CREATED_AT = Instant.parse("2026-04-26T10:00:00Z")

private object FixtureClock : Clock {
    override fun now(): Instant = FIXTURE_NOW
}

private fun fixturePost(
    id: String,
    text: String = "Fixture post $id — sample content for the post-detail screenshot matrix.",
): PostUi =
    PostUi(
        id = "post-$id",
        cid = "bafyreifakefakefakefakefakefakefakefakefakefake",
        author =
            AuthorUi(
                did = "did:plc:fixture-$id",
                handle = "fixture$id.bsky.social",
                displayName = "Fixture $id",
                avatarUrl = null,
            ),
        createdAt = FIXTURE_CREATED_AT,
        text = text,
        facets = persistentListOf(),
        embed = EmbedUi.Empty,
        stats = PostStatsUi(replyCount = 1, repostCount = 2, likeCount = 12),
        viewer = ViewerStateUi(),
        repostedBy = null,
    )

/**
 * Mixed thread fixture covering every rendered ThreadItem variant in
 * m28.5.1's mapper output: Ancestor → Focus → inline Blocked sibling →
 * two Reply rows. Fold is reserved for m28.5.2 and is omitted here.
 */
private fun fixtureThread(): ImmutableList<ThreadItem> =
    persistentListOf<ThreadItem>(
        ThreadItem.Ancestor(post = fixturePost("ancestor", text = "Ancestor — what kicked off the thread.")),
        ThreadItem.Focus(post = fixturePost("focus", text = "Focused post — the one tapped from the feed.")),
        ThreadItem.Blocked(uri = "at://did:plc:blocked/app.bsky.feed.post/blocked", authorDid = "did:plc:blocked"),
        ThreadItem.Reply(post = fixturePost("reply-1", text = "Top-level reply — direct child of the focus."), depth = 1),
        ThreadItem.Reply(post = fixturePost("reply-2", text = "Another top-level reply — sibling of reply-1."), depth = 1),
    )

/**
 * Clean ancestor → focus → replies thread for the container-hierarchy
 * contrast fixture. No Blocked / NotFound siblings so the rendered
 * surface is dominated by the surfaceContainerHigh ↔ surface contrast
 * the m28.5.2 visual treatment is locking.
 */
private fun containerHierarchyThread(): ImmutableList<ThreadItem> =
    persistentListOf<ThreadItem>(
        ThreadItem.Ancestor(post = fixturePost("ancestor", text = "Ancestor — what kicked off the thread.")),
        ThreadItem.Focus(post = fixturePost("focus", text = "Focused post — sits on surfaceContainerHigh with 24dp rounded corners.")),
        ThreadItem.Reply(post = fixturePost("reply-1", text = "Top-level reply — direct child of the focus."), depth = 1),
        ThreadItem.Reply(post = fixturePost("reply-2", text = "Another top-level reply — sibling of reply-1."), depth = 1),
    )
