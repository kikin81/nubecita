package net.kikin.nubecita.core.suggestions

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import javax.inject.Inject

/**
 * Bench-flavor [SuggestionsRepository]: fixed accounts and feeds, so the
 * new-account welcome's Follow and Pin feeds steps render offline. [onboardingAccounts]
 * ignores the topics (the live endpoint ranks by them), and avatars are absent
 * so rows render their initial fallback.
 */
internal class BenchSuggestionsRepository
    @Inject
    constructor() : SuggestionsRepository {
        override suspend fun onboardingAccounts(
            topics: List<String>,
            limit: Int,
        ): Result<ImmutableList<SuggestedAccount>> = Result.success(ACCOUNTS.take(limit).toImmutableList())

        override suspend fun suggestedFeeds(limit: Int): Result<ImmutableList<SuggestedFeed>> = Result.success(FEEDS.take(limit).toImmutableList())

        private companion object {
            val ACCOUNTS =
                listOf(
                    account("ana", "Ana Ríos", "Painter and printmaker. Mostly ink."),
                    account("bao", "Bao Tran", "Backend engineer, weekend baker."),
                    account("carmen", "Carmen Vega", "Science writer. Space, oceans, and everything between."),
                    account("dev", "Dev Patel", null),
                    account("eli", "Eli Okafor", "Indie games and pixel art."),
                    account("fatima", "Fátima Silva", "Photographer. Street and landscapes."),
                    account("gus", "gus.bench.example", null),
                    account("hana", "Hana Kim", "Reading three books at once, as one does."),
                )

            val FEEDS =
                listOf(
                    feed("cat-pics", "Cat Pics", "Just cats."),
                    feed("science", "Science", "Papers, explainers and the people who write them."),
                    feed("art-new", "Art: New", "Fresh art from across the network."),
                    feed("gaming", "Gaming", null),
                    feed("books", "Book Club", "What everyone is reading."),
                    feed("photography", "Photography", "Photos only, no text posts."),
                )

            fun account(
                name: String,
                displayName: String,
                description: String?,
            ) = SuggestedAccount(
                did = "did:plc:benchsuggested$name",
                handle = "$name.bench.example",
                displayName = displayName,
                avatarUrl = null,
                description = description,
            )

            fun feed(
                rkey: String,
                displayName: String,
                description: String?,
            ) = SuggestedFeed(
                uri = "at://did:plc:benchfeeds/app.bsky.feed.generator/$rkey",
                displayName = displayName,
                description = description,
                avatarUrl = null,
                creatorHandle = "feeds.bench.example",
            )
        }
    }

/** Bench-flavor [InterestsRepository]: nothing to save offline, so every save succeeds. */
internal class BenchInterestsRepository
    @Inject
    constructor() : InterestsRepository {
        override suspend fun saveInterests(tags: List<String>): Result<Unit> = Result.success(Unit)
    }
