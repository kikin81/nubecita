package net.kikin.nubecita.core.postinteractions.internal

import net.kikin.nubecita.core.postinteractions.FollowRepository
import net.kikin.nubecita.core.profile.BenchAccountGraph
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Bench-flavor [FollowRepository]: the offline bench build issues no network,
 * so follow/unfollow always succeed and are recorded in [BenchAccountGraph],
 * where the current account's `followsCount` and the viewer's follow of
 * @nubecita.app read them. The returned at-uri for [follow] is a synthetic
 * non-blank string so any caller that stores the follow-record uri gets a
 * valid sentinel (rather than an empty string that might be treated as "not
 * following").
 */
@Singleton
internal class BenchFakeFollowRepository
    @Inject
    constructor() : FollowRepository {
        override suspend fun follow(subjectDid: String): Result<String> = Result.success(BenchAccountGraph.follow(subjectDid))

        override suspend fun unfollow(followUri: String): Result<Unit> = Result.success(BenchAccountGraph.unfollow(followUri))
    }
