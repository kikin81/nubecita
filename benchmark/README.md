# `:benchmark` — AndroidX Macrobenchmark suite

Measures user-perceived performance of the Nubecita app: cold/warm/hot
startup latency and Feed scroll frame timing. Foundation for the
`nubecita-crmi` performance epic — baseline profile generation,
Compose Tracing hero benchmarks, and any future perf-regression
gating all build on this module.

## What's measured

| Benchmark | What | Metric |
|-----------|------|--------|
| `StartupBenchmark` | `MainActivity` cold / warm / hot launch, parameterized over `CompilationMode.None` + `Partial(BaselineProfileMode.Require)` | `StartupTimingMetric` (`timeToInitialDisplayMs`, `timeToFullDisplayMs`) |
| `FeedScrollBenchmark` | UIAutomator-driven fling on the loaded feed `LazyColumn` | `FrameTimingMetric` (`frameDurationCpuMs`, `frameOverrunMs` — p50/p95/p99) |
| `BaselineProfileGenerator` | Drives Splash → MainShell → first Feed frame for the `BaselineProfileRule` collector | Emits `startup-prof.txt` (R8 DEX layout) + `baseline-prof.txt` (ART AOT) into `app/src/<flavor>Release/generated/baselineProfiles/` |

`StartupBenchmark` reports two cells per startup mode so the bundled
baseline profile's effect is directly visible in one bench run:

- `None` (label: `None`) — runs `cmd package compile --reset` before
  each iteration, neutralizing whatever ART has cached. The "no profile"
  baseline.
- `CompilationMode.Partial(BaselineProfileMode.Require)` (label:
  `BaselineProfile`) — installs the APK-bundled profile via
  `profileinstaller` and warms ART with `cmd package compile -m
  speed-profile`. Fails the test if the APK doesn't ship a profile,
  doubling as an assertion that `:app`'s producer wiring is intact.

**Test-name label.** The parameterized name comes from
`CompilationMode.toString()`. `None.toString()` returns `None`;
`Partial(BaselineProfileMode.Require).toString()` returns
`BaselineProfile` (not `Partial` — the Require discriminator
resolves to the more descriptive label). So the emitted cells are
`startup[COLD-None]`, `startup[COLD-BaselineProfile]`, etc. Compare
the same `StartupMode` across the two labels for the profile's effect.

`FeedScrollBenchmark` is still single-`CompilationMode.None`; the
post-startup baseline profile lands in `nubecita-crmi.3` and that
ticket adds the matching axis here.

## Run locally

A connected emulator or device (API 28+, Pixel 6 or equivalent
recommended — the project's `minSdk` is 28) is required. From the
repo root:

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest
```

Results are written to:

```
benchmark/build/outputs/connected_android_test_additional_output/<variant>/connected/<device>/net.kikin.nubecita.benchmark-benchmarkData.json
```

## Run in CI

Wired by `.github/workflows/macrobench.yaml` (crmi.6 Section C).
The workflow runs `:benchmark:connectedBenchmarkReleaseAndroidTest`
against the bench-flavor `:app` (no network: XRPC requests are answered
from bundled fixtures) on a hosted emulator, then pipes the per-cell JSON through
`benchmark-action/github-action-benchmark@v1` to build a historical
trend on the `gh-pages` branch.

That action has no `androidx` parser, so an inline `jq` step in the
workflow first maps the AndroidX `benchmarkData.json` into the action's
`customSmallerIsBetter` array — one point per benchmark×metric, keyed on
each metric's median (`jq` is preinstalled on the `ubuntu-latest`
runner). The conversion is metric-agnostic: on a swiftshader emulator
only `timeToInitialDisplayMs` (the COLD/WARM startup cells) and
`frameCount` capture, but frame-duration metrics flow through
automatically on a real-hardware runner.

**Triggers.** Nightly at 07:00 UTC (the canonical trend source),
`workflow_dispatch` (manual — used to seed the gh-pages baseline
immediately instead of waiting for the first cron), and PR opt-in via
the `run-bench` label (mirrors the `run-instrumented` gate of
`.github/workflows/instrumented.yaml`).

**Alert behaviour.** Scheduled/manual runs `auto-push` the new data
point to gh-pages and `fail-on-alert` at a `150%` threshold — a
"catastrophic-regression smoke detector", not a fine-grained gate,
because Macrobench's absolute numbers are 30–50 % noisy on
hosted GitHub runners. Only the timing metrics (`timeToInitialDisplayMs`
here) are gated. `frameCount` goes to its own "Frame counts" chart and
never raises an alert: it counts the frames drawn during a gesture, so
a higher number is not a slower app, and `SearchScrollBenchmark` lands
on about 50 or about 110 frames from one night to the next
(nubecita-lem5). The JIT and class-init metrics are likewise a trend
only. PR runs never mutate the trend (`auto-push: false`,
`save-data-file: false`) and never auto-fail; they post a
comment-on-alert so the author sees the delta without blocking merge.

**Emulator config.** API 35 / `google_apis` / `pixel_6` / x86_64 with
KVM, sharing the AVD cache key (`avd-cache-v1-api35-pixel6`) with the
`instrumented.yaml` workflow so the snapshot is reused. The HOT
`StartupBenchmark` cells are filtered out (`tests_regex` negative
lookahead on `HOT`) because they fail on emulators with "Unable to
read any metrics" — tracked as `nubecita-vuny`, unrelated to the
pipeline.

> **Platform anchoring.** Frame timing is genuinely platform-divergent
> (CI Linux x86_64 emulator vs. local arm64 hardware), so — unlike the
> screenshot baselines — the gh-pages history is deliberately
> CI-runner-anchored and **not** cross-platform-comparable. Only compare
> a CI cell to the prior CI cell; the on-device numbers posted to the
> `nubecita-crmi` epic thread live on a separate track.

> **Baseline profile in CI.** The workflow *generates* the bench-flavor
> profile on the emulator before measuring — see the "Generate bench
> baseline profile" step — so each night measures that night's code with
> that night's profile. It commits nothing; the committed bench profile is
> refreshed by the weekly workflow described under
> [Weekly bench profile refresh](#weekly-bench-profile-refresh).
>
> It does **not** generate the production profile: that requires the
> signed-in OAuth cold-start path, which cannot run unattended. Production
> regen stays the manual on-device task documented below.
>
> (Historical note: this section previously claimed CI generation was blocked by a
> physical-device gate. No such setting exists — not in Gradle, AGP, or
> `androidx.baselineprofile`. Bench-flavor generation runs fine unattended because
> the bench flavor fakes `SignedIn` at boot.)

### Two benchmark lanes

| Lane | Command | Answers |
|---|---|---|
| **Bench** (default) | `./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest` | Did startup regress? Deterministic, offline, CI-able. Runs nightly. |
| **Production** | same, plus `-PbaselineProfileEnvironment=production` | Does the *shipped* profile help? Real signed-in cold start. Manual, on-device, before shipping a profile regen. |

The production lane can never be automated — OAuth is not mockable. Use the
bench lane for trend tracking and the production lane to validate a regen
before it ships.

The bench profile is committed (`app/src/benchRelease/generated/`), so a fresh
checkout can run the bench lane without generating one first. It is as old as
its last refresh: after changing a journey, the wire fixtures or the launch
path, regenerate it before reading a `COLD-BaselineProfile` number. A local
regeneration rewrites both committed files; `git checkout --
app/src/benchRelease/generated` puts them back if you did not mean to update
them.

### Re-baselining the gh-pages trend

When an *intentional* perf change shifts the numbers (a Compose runtime
bump, a deliberate Feed-layout rework, a benchmark-cell rename), the old
history becomes a false-positive generator — every subsequent run alerts
against a baseline that no longer reflects reality. Clear the stale
points so the next scheduled run re-seeds from the new normal:

1. **Targeted edit** — for a single shifted metric, check out the
   `gh-pages` branch, open `dev/bench/data.js`, and delete the trailing
   entries for the affected benchmark from the `window.BENCHMARK_DATA`
   array. Commit and push. The next scheduled run appends fresh points
   that diff only against what remains.

   ```bash
   git fetch origin gh-pages
   git switch gh-pages
   # edit dev/bench/data.js — trim the stale entries
   git commit -am "chore(bench): re-baseline <metric> after intentional perf change"
   git push origin gh-pages
   git switch -
   ```

2. **Full wipe + re-seed** — for a broad shift (toolchain bump touching
   every cell), delete `dev/bench/data.js` entirely (or delete the
   `gh-pages` branch), then run the workflow via `workflow_dispatch`. The
   first run with no history re-seeds the baseline from scratch.

Always note the re-baseline (commit subject + reason) so a later
investigator doesn't mistake the discontinuity for a measurement bug.

Until a few nightly cycles accumulate, also run the bench locally on a
physical device and post numbers to the `nubecita-crmi` epic comment
thread — the on-device track is the higher-signal trend while the CI
history is still short.

> **Due once `nubecita-2eei` is on `main`: a full wipe + re-seed.** That
> change moved the bench feed, threads and profiles from in-process fakes to
> the production repositories over a fixture-backed HTTP engine, and made
> every launch decrypt a stored session. Every startup and scroll cell now
> does more work than the history it would be compared with, so the first
> nightly after the merge alerts on all of them. Do option 2 above, and note
> the discontinuity.

## Regenerating the startup baseline profile

`:benchmark` runs against one of `:app`'s two `environment` flavors,
selected by the `baselineProfileEnvironment` Gradle property (default
`bench`). **Which flavor you generate against matters a lot** — they
produce materially different profiles:

- **`production` — ship this.** The real signed-in cold-start path
  (decrypt the stored OAuth session → token refresh → first Feed fetch →
  Pro entitlement check). Covers the Ktor / atproto-SDK / Tink /
  `kotlinx.serialization` / billing classes a real user actually loads on
  launch — the JIT-expensive I/O layer baseline profiles help most.
  Non-deterministic (real network), so it's a **manual real-device run on
  a ~weekly cadence**, not CI:

  ```bash
  ANDROID_SERIAL=<serial> ./gradlew :app:generateProductionReleaseBaselineProfile \
    -PbaselineProfileEnvironment=production \
    -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.BaselineProfileGenerator \
    -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
  ```

  `ANDROID_SERIAL` pins the run to one device. Without it Gradle installs
  on **every** connected device, and since the app id is shared, that
  replaces whatever build is on each of them.

  `leaveApksInstalledAfterRun` keeps the app — and the OAuth session in it —
  on the device when the task finishes. Without it the task uninstalls the
  app at the end, so every run, including one that failed in its first
  minute, costs a fresh sign-in.

  Pre-requisite — **the device must be signed in** before the run, on any
  build signed with the same certificate as `productionNonMinifiedRelease`
  (a local debug build is). The generator waits for `feed_list` and fails
  fast if the cold-start path routes Splash → Login instead of
  Splash → MainShell (see `BaselineProfileGenerator`'s KDoc for the
  diagnostic message).

  Verified on a phone-shaped window and on an unfolded foldable (two panes,
  nav rail, comments as a side pane, composer as a dialog). Roughly eleven
  minutes on a Galaxy Z Fold: five journey iterations, then up to fifteen
  cold starts for the startup profile.

  A journey step that still fails after one retry **fails the run** and
  names the step, so a profile that is missing a journey is never written.
  The per-step timings and the `baseline journey coverage: …` summary are in
  logcat (in `build/outputs/androidTest-results/connected/nonMinifiedRelease/`).

- **`bench` — the default; validation only.** The deterministic offline
  path. No sign-in needed and it never routes to Login, so it's what CI
  Macrobench / `StartupBenchmark` measurement and profile *validation*
  use, where stable numbers matter.

  The feed, post threads and profiles run their **production**
  repositories: the production `HttpClient` and DPoP-signed XRPC client,
  the SDK's response decoding, the Room/Paging feed cache, and a session
  read from the Tink-encrypted DataStore. Only the HTTP engine differs — a
  Ktor `MockEngine` that answers from fixtures (see "Bench wire fixtures"
  below). Everything else in bench is still an in-process fake.

  It is still **not** the real launch path: no OkHttp or TLS, no token
  refresh, no billing, and fakes for search, notifications, chats and the
  rest. **Do not ship a bench-generated profile.**

  ```bash
  ANDROID_SERIAL=<serial> ./gradlew :app:generateBenchReleaseBaselineProfile \
    -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.BaselineProfileGenerator
  ```

  Writes only `app/src/benchRelease/generated/`. Those two files are
  committed, but nothing ships from them: commit a local regeneration only
  when the change you made is the reason they moved, and otherwise leave the
  refresh to the weekly workflow below.

**A regenerated profile holds one run's rules.** The plugin's collect task
keeps the previous run's files whenever a `class` filter is passed, and
`:app` merges every file it finds, so profiles used to grow with each
regeneration and never lose a rule. `:benchmark`'s convention plugin now
empties `benchmark/build/intermediates/baselineprofiles/<variant>/` before
each collection.

> **Never filter to one generator method when the result will be kept.**
> `class=…BaselineProfileGenerator#generateStartupProfile` (or
> `#generateJourneyProfile`) now writes a profile holding only that method's
> rules: the other file is not carried over from the previous run, it is
> gone. Filter to the *class*, as every command in this document does. A
> single-method run is fine for debugging a journey; `git checkout --` the
> profile afterwards.

Outputs land in `app/src/productionRelease/generated/baselineProfiles/`:

| File | Consumer |
|------|----------|
| `startup-prof.txt` | R8 — lays out the listed classes contiguously in the DEX so the cold-start path stops faulting across pages |
| `baseline-prof.txt` | ART — pre-AOT-compiles the listed methods at install time so the cold-start path doesn't pay the JIT warm-up tax |

Both files are committed to the repo (`saveInSrc = true` is the
plugin's default in 1.5.x), so the next `:app:assembleRelease` /
`:app:bundleRelease` picks them up automatically — no extra wiring.

**Cadence.** Regenerate the `production` profile on a real signed-in
device roughly **weekly**, and on major Feed / Splash / Login / startup
or dependency (Ktor, atproto, billing) merges. Not in CI — cloud runners
can't carry the signed-in OAuth session the `production` generator
depends on (this is the deliberate determinism-vs-representativeness
split: CI measures the `bench` flavor; the shipped profile is generated
from `production`). CI auto-gen is deferred to `nubecita-crmi.6`.

After regeneration, re-run `StartupBenchmark` on the same device and
post the new cell medians to the `nubecita-crmi` epic comment thread
alongside the prior numbers so the historical trend is recoverable.

The pre-profile reference number on Pixel 10 Pro XL (`crmi.1`,
2026-05-22) is **COLD TTID 253.75 ms median, `CompilationMode.None`,
`:app:benchmarkRelease`, fresh-install / signed-out cold start
(Splash → Login first frame)**. The current bench bundles a profile,
so the comparable today cell is `COLD-BaselineProfile`, not
`COLD-None`. Compare only same-cell to same-cell — see the
"Comparing results" section below for the discipline.

### Weekly bench profile refresh

`.github/workflows/baseline-profile.yaml` regenerates the **bench** profile
every Monday (and on `workflow_dispatch`) on the same hosted emulator the
nightly bench uses, runs the 500-app-rule floor check
(`:app:verifyBenchBenchmarkReleaseBaselineProfileRules`), and opens a pull
request — `chore(bench): regenerate the bench baseline profile`, on the
branch `chore/bench-baseline-profile` — when either committed file changed.
An unmerged pull request is updated in place by the next run.

Reading that pull request:

- The body is written by `scripts/benchmark/profile_summary.py`: rule counts
  before and after, and the packages that gained or lost the most. Rules are
  compared without their `H`/`S`/`P` flags.
- Two runs over the same commit differ, so the files change almost every
  week: measured on 2026-12-09, 7 of 42,000 startup rules and 138 of 63,000
  baseline rules. Small counts on both sides of a package are noise. A package that only loses rules means a journey stopped reaching
  that screen, or a fixture went missing.
- The body lists any request the run made that had no wire fixture. Add it
  to the generator (next section); until then that screen's decoding is not
  in the profile.
- The run fails, and opens nothing, when a journey step was skipped or the
  floor check fails.

It never writes the production profile. A bench launch has no OkHttp or TLS,
no token refresh, no billing and no Play services; measured on 2026-12-09
the bench `startup-prof.txt` lacked about 16,000 of the committed production
file's 56,000 rules (RevenueCat, the atproto SDK's refresh path, WorkManager,
Play services, OkHttp). The compiled size is not the constraint either way:
`baseline.prof` in the release bundle is about 25 KB for bench and 33 KB for
production, against Android's 1.5 MB limit.

## Bench wire fixtures

The bench HTTP engine (`BenchXrpcMockHandler` in `:core:auth`'s bench
source set) answers `/xrpc/<nsid>` from
`core/auth/src/bench/assets/xrpc/<nsid>[/<key>].json`, where `<key>` comes
from the request: a thread's anchor rkey, a generator's rkey, an
author-feed filter, a record key, an actor's DID or handle. An endpoint
with no fixture gets a `501 MethodNotImplemented` XRPC error and a
`BenchXrpcMock` warning in logcat.

The fixtures are **generated** — do not edit them:

```bash
python3 scripts/benchmark/bench_fixtures_to_wire.py           # regenerate
python3 scripts/benchmark/bench_fixtures_to_wire.py --check   # fail on drift
```

The workflow for a fixture change:

1. Edit the generator, or one of its three inputs (`timeline.json` and
   `discover.json` in `:core:feed-cache`'s bench assets, `profile.json` in
   `:feature:profile:impl`'s). The gallery thread is also defined in
   `:core:posts`' `BenchPosts.kt`, for the fakes that still read it; change
   both.
2. Regenerate, and commit the generator and its output together.
3. The `bench-wire-fixtures` pre-commit hook runs `--check` whenever the
   generator, an input or an output is staged, locally and in CI's `lint`
   job. It regenerates into a temporary directory and fails, naming the
   files, if the committed output is missing one, has a stale extra, or
   differs. A hand-edited fixture fails the same way.
4. Run the three test tasks below.

The generator converts the bench UI fixtures (`timeline.json`,
`discover.json`, `profile.json`) to lexicon shapes, derives facets for the
`#tags`, `@mentions` and links in post text, and defines the threads: the
gallery thread the marketing capture deep-links to, the numbered author
thread, the foreign-language thread, and a generated conversation under
every other post. Their shapes are pinned by `BenchWireFixturesTest`
(`:core:feed-cache`) and `BenchThreadFixturesTest` (`:core:posts`), which
decode them with the SDK and run the production mappers, and the routing by
`BenchXrpcMockHandlerTest` (`:core:auth`, bench variant only):

```bash
./gradlew :core:feed-cache:testProductionDebugUnitTest :core:posts:testProductionDebugUnitTest :core:auth:testBenchDebugUnitTest
```

To see what a run asked for, enable the handler's per-request log before
launching: `adb shell setprop log.tag.BenchXrpcMock DEBUG`.

**The session.** Bench never signs in. On the first launch after an
install it creates a session and saves it through the production
encrypted store, so later launches decrypt it as a signed-in user's do.
The profile generator and the cold `StartupBenchmark` cells make that
first launch themselves, before anything is profiled or measured
(`primeSession`). The other benchmarks prime too, because that launch also shows
the notification-permission prompt on Android 13+.

## Running benches and comparing results

`StartupBenchmark`'s `(StartupMode, CompilationMode)` cross-product
is built to answer two distinct questions in one bench run:

| Question | What to compare |
|----------|-----------------|
| "Does the bundled startup profile actually help?" | Same `StartupMode`, `None` cell vs `BaselineProfile` cell, *within the same run*. The delta is the profile's effect. |
| "Did anything regress since the last regen?" | Same `StartupMode-CompilationMode` cell, today's number vs the last number posted to the `nubecita-crmi` epic comment thread. Apples-to-apples across runs. |

Never compare `None` from run A to `BaselineProfile` from run B —
device thermal state, ART cache warmth, and OS background work all
drift across runs, so cross-run comparisons need the same cell.

### Pre-flight

Run these checks once before any bench session — they prevent the
two failure modes that ate hours during `nubecita-crmi.2`:

1. **Stay-awake on USB.** `:benchmark`'s install + iterate cycle can
   run 5–10 min; the device sleeping mid-run drops ADB and burns the
   whole run.
   ```bash
   adb -s <serial> shell settings put global stay_on_while_plugged_in 7
   ```
2. **Exactly one device connected.** A second device showing up
   mid-run (e.g. a Pixel Tablet auto-connecting over Wi-Fi ADB) makes
   gradle's device picker bail with "No connected devices!" on the
   *next* test. List with `adb devices -l`; disconnect TCP devices
   via `adb disconnect <ip:port>` if needed.
3. **USB cable, not hub.** The Pixel 10 Pro XL drops more often
   through unpowered hubs than direct host ports.
4. **Use serial filter to be specific.**
   ```
   -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.targetDeviceSerial=<serial>
   ```

### Run

Full cross-product (6 cells, ~10 min wall-clock — risk of USB drop):

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.StartupBenchmark
```

Single mode only (e.g. COLD, both compilation modes — ~3 min, almost
never drops):

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.StartupBenchmark \
  -Pandroid.testInstrumentationRunnerArguments.tests_regex='startup.COLD.*'
```

The single-mode form is the recommended default when iterating —
under the USB-drop threshold and exercises the two cells you most
care about.

### Read the output

Per-run JSON lands at:

```
benchmark/build/outputs/connected_android_test_additional_output/
  benchmarkRelease/connected/<device-name>/
  net.kikin.nubecita.benchmark-benchmarkData.json
```

Extract the cells with a one-line `python3` reader (no extra deps):

```bash
python3 -c "
import json, sys
data = json.load(open(sys.argv[1]))
for b in data['benchmarks']:
    if b['className'].endswith('StartupBenchmark'):
        m = b['metrics'].get('timeToInitialDisplayMs')
        if m:
            print(f\"{b['name']:32s} TTID median={m['median']:7.2f} ms  CoV={m['coefficientOfVariation']*100:.1f}%\")
" "benchmark/build/outputs/connected_android_test_additional_output/benchmarkRelease/connected/Pixel 10 Pro XL - 16/net.kikin.nubecita.benchmark-benchmarkData.json"
```

The reported `median` is the per-cell metric of record. `CoV` (coefficient
of variation) gauges confidence — anything ≥ 15 % means the median is
noisy enough that small deltas can't be trusted; rerun on a cooler device
before drawing conclusions.

### Post to the epic thread

Append a single comment to the `nubecita-crmi` epic with:

```
<YYYY-MM-DD> Pixel 10 Pro XL — :app:benchmarkRelease

COLD-None             median XXX.XX ms  (CoV X.X%)
COLD-BaselineProfile  median XXX.XX ms  (CoV X.X%)
WARM-None             median XXX.XX ms  (CoV X.X%)
WARM-BaselineProfile  median XXX.XX ms  (CoV X.X%)

Context: <what changed since the last entry — feature merges, dependency
bumps, regen of the startup profile, etc.>
```

This is the historical-trend log; it's the only way to detect slow
drift across releases.

### Known failure modes

- **HOT cell fails with "Unable to read any metrics"** — preexisting
  issue tracked as `nubecita-vuny`, unrelated to the profile workflow.
  Filter HOT out with a `tests_regex` of `startup.(COLD|WARM).*`.
- **The app is gone after a run** — the task uninstalls the target APK
  when it ends, along with any in-app state (OAuth session, preferences).
  Pass `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` to
  keep both.
- **"No connected devices!"** mid-run — see pre-flight item 2.

## Verifying the bundled profile

After regenerating, build and install the release variant and ask
PackageManager what profiles it sees:

```bash
./gradlew :app:installRelease
adb shell pm dump net.kikin.nubecita | grep -iE 'profile|baseline'
```

The output should mention an installed reference profile under
`/data/misc/profiles/ref/net.kikin.nubecita/` once Android has
copied the bundled `assets/dexopt/baseline.prof` into place.

## Target variant

The benchmark targets `:app:benchmarkRelease` — an R8-minified,
profileable variant the `androidx.baselineprofile` plugin auto-generates
off `:app:release`. There's also a `:app:nonMinifiedRelease` twin used
for *generating* baseline profiles (a follow-up ticket). Production
`release` is untouched (non-profileable, non-debuggable).

## Selectors

The Feed scroll benchmark uses the **single-argument**
`By.res("feed_list")` to locate the loaded feed's `LazyColumn`.
Compose's `testTagsAsResourceId = true` (enabled at the root of
`MainActivity`'s composition) surfaces Compose tags as bare
`resource-id` values with no package qualifier — so the two-arg
`By.res(packageName, id)` form (which builds
`packageName:id/<id>`) silently never matches and is **not** used.
The string `"feed_list"` is the contract between `:benchmark` and
`:feature:feed:impl` — intentionally hardcoded (the macrobench
module doesn't depend on the production module).
`:feature:feed:impl/FeedTestTagsTest` pins the matching constant
and surfaces silent renames in unit-test runs.
