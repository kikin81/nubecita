package net.kikin.nubecita.feature.search.impl.ui

import android.content.res.Configuration
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.tooling.preview.Preview
import com.android.tools.screenshot.PreviewTest
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.time.LocalClock
import net.kikin.nubecita.core.posttranslation.ui.previewPostTranslations
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.FeedItemUi
import net.kikin.nubecita.data.models.PostStatsUi
import net.kikin.nubecita.data.models.PostTranslationUi
import net.kikin.nubecita.data.models.PostUi
import net.kikin.nubecita.data.models.ViewerStateUi
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.PostCallbacks
import net.kikin.nubecita.feature.search.impl.SearchPostsError
import net.kikin.nubecita.feature.search.impl.SearchPostsLoadStatus
import net.kikin.nubecita.feature.search.impl.SearchPostsState
import kotlin.time.Clock
import kotlin.time.Instant

@PreviewTest
@Preview(name = "posts-tab-initial-loading-light", showBackground = true)
@Preview(name = "posts-tab-initial-loading-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentInitialLoadingScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        loadStatus = SearchPostsLoadStatus.InitialLoading,
                        currentQuery = "kotlin",
                    ),
                onEvent = {},
            )
        }
    }
}

@PreviewTest
@Preview(name = "posts-tab-empty-light", showBackground = true)
@Preview(name = "posts-tab-empty-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentEmptyScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        loadStatus = SearchPostsLoadStatus.Empty,
                        currentQuery = "xyzqq",
                    ),
                onEvent = {},
            )
        }
    }
}

/**
 * A guest's Posts tab: post search needs a session, so there is no filter header
 * and no body yet. nubecita-pxvc.7 puts the sign-in prompt here.
 */
@PreviewTest
@Preview(name = "posts-tab-sign-in-required-light", showBackground = true)
@Preview(name = "posts-tab-sign-in-required-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentSignInRequiredScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        loadStatus = SearchPostsLoadStatus.SignInRequired,
                        currentQuery = "kotlin",
                    ),
                onEvent = {},
            )
        }
    }
}

@PreviewTest
@Preview(name = "posts-tab-loaded-highlight-light", showBackground = true)
@Preview(name = "posts-tab-loaded-highlight-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentLoadedScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        currentQuery = "kotlin",
                        loadStatus =
                            SearchPostsLoadStatus.Loaded(
                                items =
                                    persistentListOf(
                                        screenshotHit("at://p1", "Kotlin coroutines are great"),
                                        screenshotHit("at://p2", "I love writing Kotlin every day"),
                                    ),
                                nextCursor = "c2",
                                endReached = false,
                            ),
                    ),
                callbacks =
                    PostCallbacks(
                        onTap = {},
                        onAuthorTap = {},
                        onLike = {},
                        onRepost = {},
                        onQuote = {},
                        onReply = {},
                        onShare = {},
                        onShareLongPress = {},
                        onExternalEmbedTap = { _, _ -> },
                        onQuotedPostTap = {},
                        onOverflowAction = { _, _ -> },
                    ),
                onEvent = {},
            )
        }
    }
}

/**
 * Search results under translation: a Spanish hit shows its translation, with
 * the search term highlighted in the translated text the reader searched in,
 * and a German hit offers the chip.
 */
@PreviewTest
@Preview(name = "posts-tab-translated-light", showBackground = true)
@Preview(name = "posts-tab-translated-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentTranslatedScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        currentQuery = "coffee",
                        loadStatus =
                            SearchPostsLoadStatus.Loaded(
                                items =
                                    persistentListOf(
                                        screenshotHit("at://es", "El mejor café de la ciudad está en esta esquina"),
                                        screenshotHit("at://de", "Kaffee am Morgen, sonst geht gar nichts"),
                                    ),
                                nextCursor = null,
                                endReached = true,
                            ),
                    ),
                onEvent = {},
                translations =
                    previewPostTranslations(
                        mapOf(
                            "at://es" to
                                PostTranslationUi.Shown(
                                    sourceLanguage = "es",
                                    text = "The best coffee in the city is on this corner",
                                    facets = persistentListOf(),
                                ),
                            "at://de" to PostTranslationUi.Offered("de"),
                        ),
                    ),
            )
        }
    }
}

@PreviewTest
@Preview(name = "posts-tab-loaded-appending-light", showBackground = true)
@Preview(name = "posts-tab-loaded-appending-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentLoadedAppendingScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        currentQuery = "kotlin",
                        loadStatus =
                            SearchPostsLoadStatus.Loaded(
                                items =
                                    persistentListOf(
                                        screenshotHit("at://p1", "Kotlin coroutines are great"),
                                    ),
                                nextCursor = "c2",
                                endReached = false,
                                isAppending = true,
                            ),
                    ),
                callbacks =
                    PostCallbacks(
                        onTap = {},
                        onAuthorTap = {},
                        onLike = {},
                        onRepost = {},
                        onQuote = {},
                        onReply = {},
                        onShare = {},
                        onShareLongPress = {},
                        onExternalEmbedTap = { _, _ -> },
                        onQuotedPostTap = {},
                        onOverflowAction = { _, _ -> },
                    ),
                onEvent = {},
            )
        }
    }
}

@PreviewTest
@Preview(name = "posts-tab-initial-error-network-light", showBackground = true)
@Preview(name = "posts-tab-initial-error-network-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentInitialErrorNetworkScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        loadStatus =
                            SearchPostsLoadStatus.InitialError(error = SearchPostsError.Network),
                        currentQuery = "kotlin",
                    ),
                onEvent = {},
            )
        }
    }
}

@PreviewTest
@Preview(name = "posts-tab-initial-error-rate-limited-light", showBackground = true)
@Preview(name = "posts-tab-initial-error-rate-limited-dark", showBackground = true, uiMode = Configuration.UI_MODE_NIGHT_YES)
@Composable
private fun PostsTabContentInitialErrorRateLimitedScreenshot() {
    FixtureTheme {
        Surface {
            PostsTabContent(
                state =
                    SearchPostsState(
                        loadStatus =
                            SearchPostsLoadStatus.InitialError(error = SearchPostsError.RateLimited),
                        currentQuery = "kotlin",
                    ),
                onEvent = {},
            )
        }
    }
}

private fun screenshotHit(
    uri: String,
    text: String,
): FeedItemUi.Single =
    FeedItemUi.Single(
        post =
            PostUi(
                id = uri,
                cid = "bafyreifakecid000000000000000000000000000000000",
                author =
                    AuthorUi(
                        did = "did:plc:fake",
                        handle = "fake.bsky.social",
                        displayName = "Fake User",
                        avatarUrl = null,
                    ),
                createdAt = Instant.parse("2026-04-25T12:00:00Z"),
                text = text,
                facets = persistentListOf(),
                embed = EmbedUi.Empty,
                stats = PostStatsUi(),
                viewer = ViewerStateUi(),
                repostedBy = null,
            ),
    )

/** A fixed "now" in the fixtures' own year, so their dates never gain a year as time passes. */
private val FIXED_CLOCK: Clock =
    object : Clock {
        override fun now(): Instant = Instant.parse("2026-12-15T12:00:00Z")
    }

@Composable
private fun FixtureTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalClock provides FIXED_CLOCK) {
        NubecitaTheme(dynamicColor = false, content = content)
    }
}
