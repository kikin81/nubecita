package net.kikin.nubecita.core.suggestions

import kotlinx.collections.immutable.ImmutableList

/** An account suggested to follow. */
data class SuggestedAccount(
    val did: String,
    val handle: String,
    val displayName: String?,
    val avatarUrl: String?,
    val description: String?,
)

/** A feed generator suggested to pin. Blank descriptions are `null`. */
data class SuggestedFeed(
    val uri: String,
    val displayName: String,
    val description: String?,
    val avatarUrl: String?,
    val creatorHandle: String,
)

/**
 * Bluesky's suggestion endpoints (`app.bsky.unspecced.*`), shared by Explore and
 * new-account onboarding.
 */
interface SuggestionsRepository {
    /**
     * Accounts for a new user to follow, from `getSuggestedOnboardingUsers`.
     * [topics] (interest tags) go in the `x-atproto-bsky-topics` header, because
     * during onboarding they may not be saved yet; empty means uncategorised.
     * The viewer, the Nubecita account, accounts the viewer follows, mutes or
     * blocks, and accounts whose labels would warn or hide are left out.
     */
    suspend fun onboardingAccounts(
        topics: List<String>,
        limit: Int,
    ): Result<ImmutableList<SuggestedAccount>>

    /** Suggested feeds, from `getSuggestedFeeds`. */
    suspend fun suggestedFeeds(limit: Int): Result<ImmutableList<SuggestedFeed>>
}
