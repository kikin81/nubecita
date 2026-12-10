package net.kikin.nubecita.core.auth.mock

/**
 * Bench only: which bundled content the offline build shows.
 *
 * [Default] is what every benchmark, journey and smoke test runs against, and
 * it must not change when marketing content does: benchmark numbers are only
 * comparable across runs while the screens they scroll stay the same.
 * [Marketing] is a second, separate set written for the Play Store captures
 * (people, photos and conversations, nothing about the build itself).
 *
 * The set is picked per launch with `--es scenario marketing` (see
 * `BenchScenarioProvider` in `:core:profile`) and read on every request, so it
 * applies from the first frame of that launch. Bench fakes outside this module
 * read [current] the same way to pick their own content.
 */
public enum class BenchFixtureSet(
    internal val xrpcAssetDir: String,
) {
    Default("xrpc"),
    Marketing("xrpc-marketing"),
    ;

    public companion object {
        @Volatile
        public var current: BenchFixtureSet = Default
    }
}
