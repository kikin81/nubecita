package net.kikin.nubecita.core.profile

import javax.inject.Inject

/**
 * Bench-flavor [ActorProfileRepository]: answers for the Nubecita account and
 * the signed-in account from [BenchAccountGraph], so the viewer's follow of
 * @nubecita.app (the feed's Discover fallback, About's follow row) tracks the
 * bench follow fake. Any other actor fails, as every fetch did offline before.
 */
internal class BenchActorProfileRepository
    @Inject
    constructor() : ActorProfileRepository {
        override suspend fun fetchProfile(actor: String): Result<ActorProfile> {
            val account = BenchAccountGraph.account.value
            return when (actor) {
                NubecitaAccount.DID, NubecitaAccount.HANDLE ->
                    Result.success(
                        ActorProfile(
                            did = NubecitaAccount.DID,
                            handle = NubecitaAccount.HANDLE,
                            displayName = "Nubecita",
                            avatarUrl = null,
                            viewerFollowingUri = BenchAccountGraph.followUriOrNull(NubecitaAccount.DID),
                        ),
                    )
                account.did, account.handle ->
                    Result.success(
                        ActorProfile(
                            did = account.did,
                            handle = account.handle,
                            displayName = account.displayName,
                            avatarUrl = account.avatarUrl,
                            followsCount = account.followsCount,
                        ),
                    )
                else -> Result.failure(IllegalStateException("bench: no profile fixture for this actor"))
            }
        }
    }
