package net.kikin.nubecita.core.auth.mock

/**
 * Bench only: which bundled content the offline build shows.
 *
 * [Default] is what every benchmark, journey and smoke test runs against, and
 * it must not change when marketing content does: benchmark numbers are only
 * comparable across runs while the screens they scroll stay the same.
 * [Marketing] is a second, separate set written for the Play Store captures
 * (people, photos and conversations, nothing about the build itself).
 * [Guest] is what a reader who has not signed in is shown: only the responses
 * that differ for them (no viewer state, an author who asked not to be shown
 * to signed-out readers), over [Default] for everything else. It is set by the
 * `guest` scenario and goes back to [Default] at sign-in.
 *
 * The set is picked per launch with `--es scenario marketing` (see
 * `BenchScenarioProvider` in `:core:profile`) and read on every request, so it
 * applies from the first frame of that launch. Bench fakes outside this module
 * read [current] the same way to pick their own content.
 */
public enum class BenchFixtureSet(
    internal val xrpcAssetDir: String,
    /**
     * The asset holding this set's canned post translations, or null when the
     * set has none and posts are translated on the device as in production.
     * Read by the bench translator in `:core:translation`. The file is
     * generated with the set (`scripts/benchmark/bench_fixtures_to_wire.py`).
     */
    public val translationsAsset: String?,
    /** The set a request falls back to when this one has no fixture for it. */
    internal val fallback: BenchFixtureSet? = null,
) {
    Default("xrpc", translationsAsset = null),
    Marketing("xrpc-marketing", translationsAsset = "xrpc-marketing/_translations.json"),
    Guest("xrpc-guest", translationsAsset = null, fallback = Default),
    ;

    public companion object {
        @Volatile
        public var current: BenchFixtureSet = Default
    }
}
