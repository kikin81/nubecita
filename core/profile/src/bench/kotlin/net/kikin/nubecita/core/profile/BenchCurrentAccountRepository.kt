package net.kikin.nubecita.core.profile

import kotlinx.coroutines.flow.StateFlow
import javax.inject.Inject

/**
 * Bench-flavor [CurrentAccountRepository]: the account in [BenchAccountGraph],
 * matching the bench session (`FakeSessionStateProvider`), with a display name
 * so bench builds and screenshots render a realistic identity. No network; the
 * avatar is absent, so avatars render their initial fallback. The graph keeps
 * `followsCount` live, so [refresh] has nothing to fetch.
 */
internal class BenchCurrentAccountRepository
    @Inject
    constructor() : CurrentAccountRepository {
        override val account: StateFlow<CurrentAccount?> = BenchAccountGraph.account

        override suspend fun refresh() = Unit
    }
