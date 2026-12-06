package net.kikin.nubecita.core.profile

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Bench only: who the offline bench build is signed in as. Picked at launch
 * with `--es scenario <wire>` (see [BenchScenarioProvider]); a launch without
 * the extra keeps [Default].
 */
public enum class BenchAccountScenario(
    public val wire: String,
) {
    /** An established account that follows people: no new-account onboarding. */
    Default("default"),

    /** A brand-new account that follows nobody: new-account onboarding opens. */
    NewAccount("new_account"),
    ;

    public companion object {
        /** The launch extra that selects a scenario. */
        public const val EXTRA: String = "scenario"

        /** The scenario named [wire], or `null` for a name this module doesn't know. */
        public fun of(wire: String): BenchAccountScenario? = entries.firstOrNull { it.wire == wire }
    }
}

/**
 * Bench only: the signed-in account and the accounts it follows, shared by the
 * follow, current-account and profile fakes so a follow made anywhere shows up
 * everywhere. Every change recomputes [account] synchronously, so the first
 * value a collector sees already reflects the launch scenario.
 */
public object BenchAccountGraph {
    private val scenario = MutableStateFlow(BenchAccountScenario.Default)
    private val follows = MutableStateFlow<Set<String>>(emptySet())
    private val _account = MutableStateFlow(accountFor(BenchAccountScenario.Default, emptySet()))

    /** The signed-in account, its `followsCount` tracking follows in [NewAccount][BenchAccountScenario.NewAccount]. */
    public val account: StateFlow<CurrentAccount> = _account.asStateFlow()

    public fun setScenario(value: BenchAccountScenario) {
        scenario.value = value
        follows.value = emptySet()
        recompute()
    }

    /** Records a follow of [did] and returns its synthetic follow-record uri. */
    public fun follow(did: String): String {
        follows.update { it + did }
        recompute()
        return followUri(did)
    }

    /** Removes the follow whose record uri is [followUri]; an unknown uri is a no-op. */
    public fun unfollow(followUri: String) {
        follows.update { set -> set.filterNot { followUri(it) == followUri }.toSet() }
        recompute()
    }

    /** The follow-record uri for [did], or `null` when the account doesn't follow it. */
    public fun followUriOrNull(did: String): String? = did.takeIf { it in follows.value }?.let(::followUri)

    private fun followUri(did: String): String = "at://bench/app.bsky.graph.follow/${did.hashCode()}"

    private fun recompute() {
        _account.value = accountFor(scenario.value, follows.value)
    }

    private fun accountFor(
        scenario: BenchAccountScenario,
        follows: Set<String>,
    ): CurrentAccount =
        CurrentAccount(
            did = BENCH_DID,
            handle = "bench.nubecita.app",
            displayName = "Nubecita Bench",
            avatarUrl = null,
            followsCount =
                when (scenario) {
                    // Follows people, so default bench runs never get new-account onboarding.
                    BenchAccountScenario.Default -> DEFAULT_FOLLOWS_COUNT
                    BenchAccountScenario.NewAccount -> follows.size.toLong()
                },
        )

    /** Matches the bench session (`FakeSessionStateProvider`). */
    internal const val BENCH_DID: String = "did:plc:benchnubecita0000000000000"
    private const val DEFAULT_FOLLOWS_COUNT = 42L
}
