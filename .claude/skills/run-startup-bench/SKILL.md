---
name: run-startup-bench
description: Use when running the :benchmark macrobench in this repo to capture or compare startup TTID numbers — phrases like "run the startup bench", "measure profile impact", "compare bench results", "is cold start faster", "regenerate the baseline profile". Project-specific to nubecita's bench workflow on a real device.
---

Project-local skill for running `:benchmark`'s `StartupBenchmark` and reading the comparison cleanly. Companion to `benchmark/README.md` (the long-form workflow doc).

**Announce at start:** "I'm using the run-startup-bench skill to run the macrobench and compare cells."

## When to use

Trigger on any of:

- "Run the startup bench" / "run macrobench" / "kick off the startup tests"
- "Measure the profile's impact" / "is the baseline profile working"
- "Compare bench results" / "is COLD startup faster than before"
- "Regenerate the baseline profile" (the gen task — different command but same device hygiene)

If the user wants `FeedScrollBenchmark` instead, do NOT use this skill — that bench needs the asset-backed fake (`nubecita-crmi.5` epic) which isn't shipped yet.

## Pre-flight (always)

The most expensive failure modes of `:benchmark` runs eat ~5–15 min each, and on the production lane a sign-in too. Run all of these before any bench command:

1. **Device connected, single instance.**
   ```bash
   adb devices -l
   ```
   If a Pixel Tablet or other secondary device shows up over TCP (Wi-Fi ADB auto-pair), `adb disconnect <ip:port>` it — multi-device confuses gradle's picker and the next test fails with "No connected devices!". A phone on both USB and wireless debugging shows twice; disconnect the `_adb-tls-connect` transport. Emulators cannot be disconnected (and may belong to another session), so prefix every Gradle command with `ANDROID_SERIAL=<serial>`: the connected test tasks then install and run only on that device (the run log's `Running tests on devices:` line names it). `targetDeviceSerial` (item 3) alone does not stop Gradle installing on the rest.

2. **Stay-awake on USB** (prevents mid-run sleep that drops ADB). Note the old value and put it back when you finish:
   ```bash
   adb -s <serial> shell settings get global stay_on_while_plugged_in   # note this
   adb -s <serial> shell settings put global stay_on_while_plugged_in 7
   ```

3. **Pin the serial in the gradle invocation:**
   ```
   -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.targetDeviceSerial=<serial>
   ```

4. **Nothing else holds UiAutomation.** The generator and the benchmarks need the device's UiAutomation connection, and the `android` CLI's on-device helper keeps it after any `android layout` or `android screen` call. The run then fails in its first step (`SessionPriming.primeSession`) with "UiAutomationService … already registered", 18 seconds in, and without the flag in item 6 it still uninstalls the app, so the sign-in is lost. Check and stop it:
   ```bash
   adb -s <serial> shell ps -A | grep cli.interact          # anything here holds UiAutomation
   adb -s <serial> shell am force-stop com.android.cli.interact.instrumentation
   ```
   Until the run ends, read the screen with `adb shell uiautomator dump`, which lets go after each read, not with the `android` CLI.

5. **In a worktree, link `local.properties` first.** It is gitignored, so a worktree has none, and it carries the RevenueCat key (`REVENUECAT_API_KEY`). Without the key the build skips `Purchases.configure`, billing never starts, and a production profile silently loses about 770 RevenueCat and Play Billing classes (2026-12-18). Link the main checkout's and check it has a key, before anything is built. Then, after building the APK, confirm the build itself has one, since `-PrevenueCatApiKey` and the `REVENUECAT_API_KEY` environment variable take precedence over `local.properties`. Neither check prints the key:
   ```bash
   ln -s <main checkout>/local.properties local.properties
   grep REVENUECAT_API_KEY local.properties | sed -E 's/=(.{4}).*/=\1…/'   # must not be empty
   # after :app:assembleProductionNonMinifiedRelease:
   javap -constants -cp app/build/intermediates/javac/productionNonMinifiedRelease/compileProductionNonMinifiedReleaseJavaWithJavac/classes net.kikin.nubecita.BuildConfig \
     | grep REVENUECAT | sed -E 's/"(.{4})[^"]*"/"\1…"/'   # must not read ""
   ```

6. **Only the `production` generator needs sign-in.** The gen task targets `:app`'s `bench` flavor by **default** (fake `SignedIn`, fixture-backed HTTP engine under the production feed/thread/profile repositories, fakes elsewhere) — no sign-in, never routes to Login, but it produces a profile with no OkHttp/TLS, token-refresh or billing rules and none for the features bench still fakes, so **don't ship it**. For the representative, shippable profile pass `-PbaselineProfileEnvironment=production`: that drives the real signed-in cold start, so first install `productionNonMinifiedRelease` and sign in (it fails fast if Splash routes to Login). On the bench lane nothing needs a sign-in: the bench build fakes its session. On the production lane both the generator and `StartupBenchmark` keep the app's data while they run, but **uninstall the app when they end, even when they fail**, and the sign-in goes with it. Always pass `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true`: the app and its data then stay (checked 2026-12-25: they survived two `StartupBenchmark` runs in a row with the flag, and were gone after one without it).

7. **Nothing mirrors the screen.** The benchmarks refuse to run with `ERRORS (not suppressed): DEVICE-MIRRORING` while Android Studio's Running Devices window shows the phone. Ask the user to close its tab there. Don't suppress the error: mirroring skews the timings.

## Decide what to run

```dot
digraph what_to_run {
    "What's the question?" [shape=diamond];
    "Profile impact only" [shape=box];
    "Regression vs history" [shape=box];
    "Full coverage" [shape=box];
    "COLD only (~3 min)" [shape=box];
    "Same cell vs last epic comment" [shape=box];
    "All 6 cells (~10 min, USB-drop risk)" [shape=box];

    "What's the question?" -> "Profile impact only" [label="\"does the profile help?\""];
    "What's the question?" -> "Regression vs history" [label="\"did anything regress?\""];
    "What's the question?" -> "Full coverage" [label="\"give me everything\""];
    "Profile impact only" -> "COLD only (~3 min)";
    "Regression vs history" -> "Same cell vs last epic comment";
    "Full coverage" -> "All 6 cells (~10 min, USB-drop risk)";
}
```

Default to **COLD only** when iterating — under the USB-drop threshold and answers the most-asked question.

## Commands

**Which lane?** The bench flavor answers "did startup regress" (deterministic,
offline, runs nightly). The production flavor answers "does the shipped profile
help" (real signed-in cold start, manual only — OAuth cannot be automated). Run
the production lane before shipping a profile regen.

**Generate the BENCH profile.** A bench profile is committed
(`app/src/benchRelease/generated/`, refreshed weekly by
`.github/workflows/baseline-profile.yaml`), so a fresh checkout can run the
bench lane as it is. Regenerate it when the branch changes a journey, the wire
fixtures or the launch path, and `git checkout -- app/src/benchRelease/generated`
afterwards unless that change is the reason to commit the new one:

```bash
./gradlew :app:generateBenchReleaseBaselineProfile
```

**Generate the SHIPPABLE baseline profile** — `production` flavor, *needs a signed-in `productionNonMinifiedRelease` device* (real network, non-deterministic, ~weekly cadence):

```bash
./gradlew :app:generateProductionReleaseBaselineProfile -PbaselineProfileEnvironment=production \
  -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.BaselineProfileGenerator \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
```

**Traps from the 2026-10-30 regen:**

- **Always pass the `class=…BaselineProfileGenerator` filter.** Without it the task runs *every* test in `:benchmark` — `StartupBenchmark`, `FeedScrollBenchmark`, the video benchmarks — and those reinstall the app and wipe its data, so the OAuth session is gone before (or while) the generator needs it. It is also ~4× faster.
- **Sign in once, before the generator.** Install `productionNonMinifiedRelease`, sign in, then run the task: the install the task does itself keeps the data (same signing key), and `leaveApksInstalledAfterRun` stops the uninstall at the end.
- **The startup cells run on another build.** `StartupBenchmark` on the production lane cold-starts a signed-in `benchmarkRelease` build. It has the same signing key as `productionNonMinifiedRelease`, so install it over that one with `adb install -r` and the sign-in carries over: `app/build/outputs/apk/production/benchmarkRelease/app-production-benchmarkRelease.apk` (`:app:assembleProductionBenchmarkRelease -PbaselineProfileEnvironment=production`). Check that it opens on the feed before running the cells.
- **The first commit of a new profile fails.** The generator writes no final newline and the `end-of-file-fixer` hook adds one, so `git commit` fails with the files modified. `git add` them again and commit; check `git log --oneline -1` before pushing.
- **Check journey coverage before committing.** `grep "baseline journey coverage" "benchmark/build/outputs/androidTest-results/connected/nonMinifiedRelease/<device>/logcat-…generateJourneyProfile.txt"` — a `SKIPPED` journey leaves its screens out of the profile (the first 2026-10-30 attempt covered only `feed_scroll`).

Then commit `app/src/productionRelease/generated/baselineProfiles/{startup,baseline}-prof.txt` if the diff is meaningful. (The bench profile from `:app:generateBenchReleaseBaselineProfile` is committed too, under `app/src/benchRelease/`, but **never copy a bench-generated profile into `productionRelease/`**: it omits OkHttp/TLS, token refresh, billing and every feature bench still fakes. Use the **variant-specific** task, NOT the generic `:app:generateReleaseBaselineProfile`: the generic task generates both flavors, so without the `-P` flag it silently overwrites the committed `productionRelease` profile with the bench one.)

**Run StartupBenchmark — COLD cells only** (recommended default):

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.StartupBenchmark \
  -Pandroid.testInstrumentationRunnerArguments.tests_regex='startup.COLD.*' \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.targetDeviceSerial=<serial>
```

**Run StartupBenchmark — all cells except the broken HOT** (when you need WARM too):

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.StartupBenchmark \
  -Pandroid.testInstrumentationRunnerArguments.tests_regex='startup.(COLD|WARM).*' \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.targetDeviceSerial=<serial>
```

**On the production lane add two flags** to either command: `-PbaselineProfileEnvironment=production`, and `-Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true` to keep the app and its sign-in (pre-flight item 6). A refused or noisy run can then simply be repeated. When finished, remove the test runner with `adb -s <serial> uninstall net.kikin.nubecita.benchmark`.

Filter HOT out — it's a known pre-existing failure (`nubecita-vuny`), not related to the profile.

## Read results

```bash
python3 -c "
import json, sys
data = json.load(open(sys.argv[1]))
for b in data['benchmarks']:
    if b['className'].endswith('StartupBenchmark'):
        m = b['metrics'].get('timeToInitialDisplayMs')
        if m:
            print(f\"{b['name']:32s} TTID median={m['median']:7.2f} ms  CoV={m['coefficientOfVariation']*100:.1f}%\")
" "benchmark/build/outputs/connected_android_test_additional_output/benchmarkRelease/connected/<device>/net.kikin.nubecita.benchmark-benchmarkData.json"
```

The device dir name is the literal `adb shell getprop ro.product.marketname` plus API level, e.g. `Pixel 10 Pro XL - 16`. `ls` the parent to find it.

## Interpret

- **Profile impact** = `COLD-None` median minus `COLD-BaselineProfile` median **from the same run**. Positive delta = profile is helping. Target band: 15–30 % reduction.
- **Regression check** = today's `COLD-BaselineProfile` median vs the last value posted to the `nubecita-crmi` epic comment thread. Same-cell comparison is the only kind that survives thermal / OS-version drift.
- **CoV** (coefficient of variation) ≥ 15 % means rerun on a cooler device — the median is too noisy to trust small deltas.

Never compare a `None` from one run to a `BaselineProfile` from another run — that conflates two independent sources of variance.

## Log to the epic

Append a single comment to the `nubecita-crmi` epic (`bd comments nubecita-crmi`):

```
<YYYY-MM-DD> Pixel 10 Pro XL — :app:benchmarkRelease

COLD-None             median XXX.XX ms  (CoV X.X%)
COLD-BaselineProfile  median XXX.XX ms  (CoV X.X%)
WARM-None             median XXX.XX ms  (CoV X.X%) — optional
WARM-BaselineProfile  median XXX.XX ms  (CoV X.X%) — optional

Context: <what changed — feature merges, dependency bumps, regen of the
startup profile, etc.>
```

This historical log is the only way to detect slow drift across releases.

## Common mistakes

| Mistake | Fix |
|--------|-----|
| Comparing today's `None` to yesterday's `BaselineProfile` | Same-cell, same-run only. Always. |
| Reading the regression as the profile's effect | If today's `BaselineProfile` is slower than yesterday's `BaselineProfile`, that's a regression — not a profile failure. Same-cell across runs. |
| Reporting a single number | Report the median AND the CoV. A 5 % delta at 20 % CoV is noise. |
| Filtering out HOT silently | Mention `nubecita-vuny` so the reader knows the omission is deliberate. |
| Running on an emulator | Macrobench numbers from emulators are 30–50 % noisier than physical. Always use a real device for tracked numbers. |

## Reference

Long-form workflow doc: `benchmark/README.md` — covers the bench setup, regen cadence, profile-bundling verification (`unzip -l` + `pm dump`), and keeping the app installed between runs.
