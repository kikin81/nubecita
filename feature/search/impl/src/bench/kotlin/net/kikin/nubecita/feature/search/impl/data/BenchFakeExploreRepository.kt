package net.kikin.nubecita.feature.search.impl.data

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import net.kikin.nubecita.core.auth.mock.BenchFixtureSet
import net.kikin.nubecita.data.models.StarterPackUi
import net.kikin.nubecita.data.models.StarterPackUiFixtures
import net.kikin.nubecita.feature.search.impl.DiscoverFeedUi
import net.kikin.nubecita.feature.search.impl.DiscoverSectionStatus
import net.kikin.nubecita.feature.search.impl.FeedPreviewStatus
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bench-flavor stand-in for [ExploreRepository]. Serves deterministic,
 * marketing-quality fixture data with zero network calls, so the bench screenshot
 * journey can drive the Explore content to a populated, stable state.
 *
 * Behavior:
 * - [load] fills every section from the fixtures below in one shot; [force] re-fills
 *   them (keeping loaded previews and honouring dismissals).
 * - [loadFeedPreview] fills the preview strip with [previewPosts] for any suggested feed.
 * - [resolveDid] resolves the handles the fixtures use ([handleDids]) and fails any other.
 * - Never fails otherwise — the bench journey targets the populated Loaded state,
 *   not the error/retry path.
 *
 * The six [trends] cover every link shape [parseTrendLink] reads (a feed by DID, a
 * feed by handle, a starter pack, a search, an unknown shape, and a second feed by
 * DID). The feed links point at the same feed URIs as the suggested [feeds], which
 * the bench feed fake can open.
 *
 * Avatars are left null: accounts and feeds without a custom avatar fall back to
 * `NubecitaAsyncImage`'s standard flat placeholder tile.
 */
@Singleton
internal class BenchFakeExploreRepository
    @Inject
    constructor() : ExploreRepository {
        private val state = MutableStateFlow(ExploreContent())
        private val dismissed = mutableSetOf<String>()

        override val content: StateFlow<ExploreContent> = state.asStateFlow()

        override suspend fun load(force: Boolean) {
            val marketing = BenchFixtureSet.current == BenchFixtureSet.Marketing
            val feeds = if (marketing) marketingFeeds else this.feeds
            val accounts = if (marketing) marketingAccounts else this.accounts
            val trends = if (marketing) marketingTrends else this.trends
            val starterPacks = if (marketing) marketingStarterPacks else this.starterPacks
            state.update { current ->
                val priorByUri = current.feeds.associateBy { it.feed.uri }
                current.copy(
                    trends = trends.usableTrends().toImmutableList(),
                    trendsStatus = DiscoverSectionStatus.Loaded,
                    feeds =
                        feeds
                            .map { feed ->
                                priorByUri[feed.uri] ?: DiscoverFeedUi(feed = feed)
                            }.toImmutableList(),
                    feedsStatus = DiscoverSectionStatus.Loaded,
                    accounts = accounts.filter { it.did !in dismissed }.toImmutableList(),
                    accountsStatus = DiscoverSectionStatus.Loaded,
                    starterPacks = starterPacks.toImmutableList(),
                    starterPacksStatus = DiscoverSectionStatus.Loaded,
                )
            }
        }

        override suspend fun loadFeedPreview(feedUri: String) {
            val known = state.value.feeds.any { it.feed.uri == feedUri }
            if (!known) return
            state.update { current ->
                current.copy(
                    feeds =
                        current.feeds
                            .map {
                                if (it.feed.uri == feedUri && it.previewStatus == FeedPreviewStatus.Idle) {
                                    val posts = if (BenchFixtureSet.current == BenchFixtureSet.Marketing) marketingPreviewPosts else previewPosts
                                    it.copy(preview = posts.toImmutableList(), previewStatus = FeedPreviewStatus.Loaded)
                                } else {
                                    it
                                }
                            }.toImmutableList(),
                )
            }
        }

        override fun dismissAccount(did: String) {
            dismissed += did
            state.update { it.copy(accounts = it.accounts.filter { account -> account.did != did }.toImmutableList()) }
        }

        override suspend fun resolveDid(actor: String): Result<String> =
            if (actor.startsWith("did:")) {
                Result.success(actor)
            } else {
                handleDids[actor]?.let { Result.success(it) }
                    ?: Result.failure(IllegalArgumentException("bench fake cannot resolve $actor"))
            }

        private val handleDids: Map<String, String> =
            mapOf(
                "labnotes.bsky.social" to "did:plc:bench1",
                "studio.bsky.social" to "did:plc:bench2",
                "shipit.bsky.social" to "did:plc:bench3",
            )

        private val trends: List<TrendUi> =
            listOf(
                TrendUi(
                    topic = "bench-science",
                    displayName = "Webb telescope results",
                    link = "/profile/did:plc:bench1/feed/science",
                    category = "science",
                    postCount = 12_400L,
                    isHot = true,
                ),
                TrendUi(
                    topic = "bench-art",
                    displayName = "Typeface releases",
                    link = "/profile/studio.bsky.social/feed/art",
                    category = "art",
                    postCount = 3_100L,
                    isHot = false,
                ),
                TrendUi(
                    topic = "bench-starter-pack",
                    displayName = "Science starter pack",
                    link = "/starter-pack/labnotes.bsky.social/3kbench",
                    category = null,
                    postCount = 870L,
                    isHot = false,
                ),
                TrendUi(
                    topic = "bench-eclipse",
                    displayName = "Lunar eclipse",
                    link = "/search?q=lunar%20eclipse",
                    category = "news",
                    postCount = 25_000L,
                    isHot = true,
                ),
                TrendUi(
                    topic = "bench-unknown",
                    displayName = "Shipping in public",
                    link = "/hashtag/shipping",
                    category = "tech",
                    postCount = 640L,
                    isHot = false,
                ),
                TrendUi(
                    topic = "bench-dev",
                    displayName = "Indie dev launches",
                    link = "/profile/did:plc:bench3/feed/dev",
                    category = "tech",
                    postCount = 1_950L,
                    isHot = false,
                ),
            )

        private val starterPacks: List<StarterPackUi> =
            listOf(
                StarterPackUiFixtures
                    .packWithAvatars(count = 4, slug = "bench-science", name = "Science writers", memberCount = 48)
                    .copy(creatorHandle = "labnotes.bsky.social"),
                StarterPackUiFixtures
                    .pack(slug = "bench-design", name = "Type and illustration", memberCount = 31)
                    .copy(creatorHandle = "studio.bsky.social"),
                StarterPackUiFixtures
                    .packWithAvatars(count = 3, slug = "bench-indie", name = "Indie developers", memberCount = null)
                    .copy(creatorHandle = "shipit.bsky.social"),
                StarterPackUiFixtures
                    .packWithAvatars(count = 4, slug = "bench-coffee", name = "Coffee people", memberCount = 22)
                    .copy(creatorHandle = "thirdwave.bsky.social"),
                StarterPackUiFixtures
                    .pack(slug = "bench-trail", name = "Trail runners", memberCount = 64)
                    .copy(creatorHandle = "switchback.bsky.social"),
                StarterPackUiFixtures
                    .packWithAvatars(count = 2, slug = "bench-photo", name = "Photographers", memberCount = 90)
                    .copy(creatorHandle = "goldenhour.bsky.social"),
            )

        private val accounts: List<SuggestedAccountUi> =
            listOf(
                SuggestedAccountUi(
                    did = "did:plc:bench1",
                    handle = "science.bsky.social",
                    displayName = "Science Digest",
                    avatarUrl = null,
                    isFollowing = false,
                    followUri = null,
                    mutualsCount = 42,
                    mutualAvatarUrls = persistentListOf(),
                ),
                SuggestedAccountUi(
                    did = "did:plc:bench2",
                    handle = "designfeed.bsky.social",
                    displayName = "Design Feed",
                    avatarUrl = null,
                    isFollowing = false,
                    followUri = null,
                    mutualsCount = 17,
                    mutualAvatarUrls = persistentListOf(),
                ),
                SuggestedAccountUi(
                    did = "did:plc:bench3",
                    handle = "techweekly.bsky.social",
                    displayName = "Tech Weekly",
                    avatarUrl = null,
                    isFollowing = true,
                    followUri = "at://did:plc:me/app.bsky.graph.follow/bench3",
                    mutualsCount = 8,
                    mutualAvatarUrls = persistentListOf(),
                ),
            )

        private val feeds: List<SuggestedFeedUi> =
            listOf(
                SuggestedFeedUi(
                    uri = "at://did:plc:bench1/app.bsky.feed.generator/science",
                    displayName = "Science",
                    creatorHandle = "labnotes.bsky.social",
                    avatarUrl = null,
                    description = "Peer-reviewed papers, preprints, and the people behind them.",
                ),
                SuggestedFeedUi(
                    uri = "at://did:plc:bench2/app.bsky.feed.generator/art",
                    displayName = "Art & Design",
                    creatorHandle = "studio.bsky.social",
                    avatarUrl = null,
                    description = "Illustration, type, and visual experiments from working artists.",
                ),
                SuggestedFeedUi(
                    uri = "at://did:plc:bench3/app.bsky.feed.generator/dev",
                    displayName = "Indie Dev",
                    creatorHandle = "shipit.bsky.social",
                    avatarUrl = null,
                    description = "Solo founders and small teams shipping in public.",
                ),
            )

        // The marketing scenario (the Play Store captures) shows the same
        // feeds, accounts and previews with every avatar filled in: a flat
        // placeholder tile reads as a broken image in a store screenshot.
        private val marketingFeedAvatars: Map<String, String> =
            mapOf(
                "science" to "$BENCH_IMG/feeds/science.jpg",
                "art" to "$BENCH_IMG/feeds/art.jpg",
                "dev" to "$BENCH_IMG/feeds/dev.jpg",
            )
        private val marketingFeeds: List<SuggestedFeedUi> =
            feeds.map { it.copy(avatarUrl = marketingFeedAvatars[it.uri.substringAfterLast('/')]) }
        private val marketingAccountAvatars: List<String> =
            listOf("$BENCH_IMG/feeds/photo.jpg", "$BENCH_IMG/feeds/trails.jpg", "$BENCH_IMG/feeds/sound.jpg")
        private val marketingMutuals: List<String> =
            listOf("$BENCH_IMG/avatars/elena.jpg", "$BENCH_IMG/avatars/bob.jpg", "$BENCH_IMG/avatars/hugo.jpg")

        // Named for the photos they get, so a card's name and picture agree.
        private val marketingAccountNames: List<Pair<String, String>> =
            listOf("Alpine Journal" to "alpine.journal", "Forest Notes" to "forest.notes", "Field Recordings" to "field.recordings")
        private val marketingAccounts: List<SuggestedAccountUi> =
            accounts.mapIndexed { index, account ->
                val (name, handle) = marketingAccountNames[index % marketingAccountNames.size]
                account.copy(
                    displayName = name,
                    handle = handle,
                    avatarUrl = marketingAccountAvatars[index % marketingAccountAvatars.size],
                    mutualAvatarUrls = marketingMutuals.toImmutableList(),
                )
            }

        // Names only: each trend keeps its link, so every link shape still opens.
        // The last two had the category "tech", which fits neither new name.
        private val marketingTrendNames: List<String> =
            listOf("Wildflower season", "Film photography", "Trail running starter pack", "Night trains", "Sourdough", "Slow mornings")
        private val marketingTrends: List<TrendUi> =
            trends.mapIndexed { index, trend ->
                trend.copy(
                    displayName = marketingTrendNames[index % marketingTrendNames.size],
                    category = trend.category.takeUnless { it == "tech" },
                )
            }
        private val marketingPortraits: List<String> =
            listOf("alice", "bob", "carmen", "diego", "elena", "fede", "gabe", "hugo").map { "$BENCH_IMG/avatars/$it.jpg" }
        private val marketingStarterPacks: List<StarterPackUi> =
            starterPacks.mapIndexed { index, pack ->
                // Four faces per pack, a different run of people for each.
                pack.copy(avatarUrls = List(4) { marketingPortraits[(index * 3 + it) % marketingPortraits.size] }.toImmutableList())
            }
        private val marketingPreviewAvatars: List<String> =
            listOf("$BENCH_IMG/avatars/hugo.jpg", "$BENCH_IMG/avatars/alice.jpg", "$BENCH_IMG/avatars/fede.jpg")

        private val previewPosts: List<FeedPreviewPostUi> =
            listOf(
                FeedPreviewPostUi(
                    authorHandle = "scientist.bsky.social",
                    authorAvatarUrl = null,
                    text = "Fascinating new results from the Webb telescope — thread 🧵",
                    thumbnailUrl = null,
                ),
                FeedPreviewPostUi(
                    authorHandle = "designer.bsky.social",
                    authorAvatarUrl = null,
                    text = "Just shipped a new typeface. Sneak peek below 👀",
                    thumbnailUrl = null,
                ),
                FeedPreviewPostUi(
                    authorHandle = "devlog.bsky.social",
                    authorAvatarUrl = null,
                    text = "Day 30 of building in public. Reached 100 users today!",
                    thumbnailUrl = null,
                ),
            )
        private val marketingPreviewTexts: List<String> =
            listOf(
                "First clear night in weeks. The whole sky was out.",
                "Finished the last page of the sketchbook this morning.",
                "Forty kilometres of coast path, done. Legs gone, heart full.",
            )
        private val marketingPreviewPosts: List<FeedPreviewPostUi> =
            previewPosts.mapIndexed { index, post ->
                post.copy(
                    authorAvatarUrl = marketingPreviewAvatars[index % marketingPreviewAvatars.size],
                    text = marketingPreviewTexts[index % marketingPreviewTexts.size],
                )
            }

        private companion object {
            const val BENCH_IMG = "file:///android_asset/img"
        }
    }
