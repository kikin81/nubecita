---
name: prepare-release
description: Prepare a weekly nubecita release before promoting it — verify the critical flows still work on a real device, refresh the Play release notes, work out whether the store listing needs new phone or Wear screenshots, and regenerate the shippable baseline profile with fresh startup numbers. Use this whenever the user talks about cutting, preparing, or getting ready for a release, doing the weekly release, "what do I need before I promote", refreshing release notes or Play screenshots, or updating baselines before shipping — even if they don't name this skill. Stops short of promoting: `promote-to-production` does that.
license: MIT
compatibility: Requires a signed-in phone on USB (plus a Wear device/emulator for the watch check), the authenticated `gh` CLI, `bd`, and fastlane with Play credentials.
metadata:
  author: nubecita
  version: "1.0"
---

Get a release ready to promote. Four things, in this order, each stopping the run if it fails:

1. the critical flows still work on a real device
2. the Play release notes describe what's shipping
3. the store listing has screenshots for anything new a user will see
4. the shipped baseline profile matches the code that's shipping

Then a fifth that never stops the run: the release gallery for @nubecita.app's Bluesky post (step 5).

**Announce at start:** "Using the prepare-release skill — journeys first, then notes, screenshots and baselines."

**What this does NOT do.** It never promotes and it never publishes screenshots. Both belong to `promote-to-production`, where the build and its listing are reviewed together. The reason is in step 3 and it matters.

## Why the order

The hand-checked flows run first because they are the only thing that can call the release off in minutes, and because steps 3 and 4 cost roughly an hour of device time. Finding a dead Notifications tab after a 40-minute profile regen wastes the hour.

The seven automated journeys are the exception: they are a by-product of the generator in step 4, so their verdict necessarily arrives at the end. That is the cost of not running the generator twice, and it is why step 4 refuses to accept a profile whose coverage line shows a `SKIPPED` journey.

## Preflight

```bash
adb devices -l                     # exactly one phone, or pin a serial everywhere
git rev-parse --abbrev-ref HEAD    # main, up to date
bd dolt pull                       # bd writes come later; pull first, always
gh run list --workflow=instrumented-nightly.yaml --limit 3   # red? read the failed jobs first
```

**A red nightly comes before the journeys.** It gates nothing, so it can stay red unnoticed: two Search tests failed every night from 2026-12-19 to 2026-12-25. Find each failure's cause (`gh run view <id> --log-failed`) and decide whether it is an app bug, a stale test or a flake such as a Maven Central 429. An app bug stops the release.

**Expect the version to change.** Merging step 4's profile PR (`perf:`) cuts a new patch version, and that is the one to promote: 1.403.0 became 1.403.1 this way. Tell the user that up front, so the version they test and the version they promote are no surprise.

Two traps worth knowing before you start:

- **Gradle installs to every attached device.** `:app:install…` fans out, so a second device (a Wear emulator, a watch, the user's own phone on wifi) fails the whole task on a signature mismatch. Build once, then `adb -s <serial> install -r <apk>` to the device you mean.
- **A foldable needs an explicit display for screenshots.** `adb exec-out screencap -p` writes a `[Warning] Multiple displays...` line into the PNG and corrupts it. Get the physical id from `dumpsys SurfaceFlinger --display-id` and pass `-d <id>`.

## Step 1 — critical flows

Most of these are already automated. `:benchmark`'s `BaselineProfileGenerator` drives seven journeys and logs a coverage line:

```
baseline journey coverage: feed_scroll=ok, post_detail=ok, trending_videos=SKIPPED, profile=ok, search=ok, chats=ok, composer=ok
```

That line is the verdict for those seven, and it is read in **step 4**, where the generator actually runs — there is no reason to spend forty minutes running it twice.

So this step is the cheap gate: the flows the generator does **not** cover, checked by hand on the device now, before any of the expensive work. A failure here ends the run in minutes instead of an hour.

| Flow | Why it's a show-stopper |
|---|---|
| Signed-in cold start | A release that silently signs people out is the worst outcome on this list, and a flow that signs in fresh every time cannot see it |
| Feed switching (chip row) | Bugs have hidden here that only appear on a non-default feed |
| Notifications tab | A whole tab; crashes are fatal |
| Like a post | The most-used write in the app |
| Tap an image | Media viewer is a separate route from video |
| Settings | Reachable from Profile; a crash strands the user |
| Paywall view | Opening it only — never attempt a real purchase |
| Wear app launches | Ships in the same release, and the shrinker has stripped its capabilities before |

### Cold-start network check

Run this on the same signed-in device, after the hand-checked flows. It catches failures that only show up when a fresh process sends many authenticated requests at once, which no single hand-checked flow does. The atproto 9.15.0 DPoP nonce race (fixed in 9.15.1) failed feeds, profiles and chats on cold start for weeks without a crash.

```bash
S=<serial>; P=net.kikin.nubecita
for c in $(seq 1 10); do
  adb -s $S logcat -c
  adb -s $S shell am force-stop $P; sleep 2
  adb -s $S shell am start -n $P/.MainActivity >/dev/null
  sleep 8
  adb -s $S shell uiautomator dump /data/local/tmp/u.xml >/dev/null
  snack=$(adb -s $S exec-out cat /data/local/tmp/u.xml | grep -c "load your feeds")
  errors=$(adb -s $S logcat -d | grep -cE "use_dpop_nonce|XrpcError")
  echo "cycle $c snackbar=$snack errors=$errors"
done
```

Pass: no snackbar and no errors in all 10, still signed in at the end. The snackbar check works on any build. The logcat check needs a debug build, because release builds strip the app's logging.

Read the screen with `uiautomator dump` only if nothing else holds UiAutomation: after any `android layout` or `android screen` call, the `android` CLI's on-device helper keeps it, and `uiautomator dump` then crashes with "UiAutomationService … already registered" and writes nothing, so every count reads 0 and the check measures nothing. Either read the screen with `android layout` throughout, or stop the helper first (`adb -s $S shell am force-stop com.android.cli.interact.instrumentation`). Count crashes by the app's own process (`grep -A2 'FATAL EXCEPTION' | grep 'Process: net.kikin.nubecita'`): a bare `FATAL` count includes that dump crash.

Use `am start -n …/.MainActivity`, not `monkey`: debug builds also ship LeakCanary's launcher activity, which `monkey` can pick. Keep it to about 10 cycles: each force-stop that lands mid-refresh is a small logout risk on the signed-in account.

### When one fails

- **A crash never retries.** If logcat shows `FATAL` for `net.kikin.nubecita`, stop. No judgement call.
- **Everything else gets exactly one retry.** A retry-pass continues, but report it as **flaky**, not green. An intermittent pass is a finding; treating it as success is how a real bug ships.
- **Separate "broken" from "couldn't run."** Not signed in, no network, device asleep, wrong build installed — those are preconditions, and they read differently from "tapped Search and it died."
- **Capture evidence at the moment of failure**, into the scratch directory: a screenshot, `uiautomator dump`, and a logcat tail. Re-running to investigate loses the state that explains it.
- Offer to file a bd issue. Don't file one unasked.

## Step 2 — release notes

There is exactly **one** notes file per locale, reused for every release:

```
fastlane/metadata/android/{en-US,es-419,pt-BR}/changelogs/default.txt
```

The `promote` lane reads these at promote time and **fails if any locale is missing or empty**, so all three move together. Whatever is in them ships for every later promotion until someone changes them again — they are not per-version, and that is deliberate.

Draft from the commits since the last promotion, in the user's voice, not the commit subjects. Commit as `docs:`.

**`docs:` does not cut a release, and does not need to.** The notes are not baked into the AAB; promote reads them from the repo. This is the answer to "but a docs commit won't reach Play" — it doesn't have to.

If the repo has a `translate-strings` skill and the English copy changed meaningfully, the other two locales are a translation job, not a copy-paste.

## Step 3 — store screenshots

**Committing an image to `main` does not publish it.** `.github/workflows/screenshots-upload.yaml` runs on manual dispatch only, and `promote-to-production` dispatches it with the promote. The Play listing is **global** — the Play API keys store images by language and image type, with no track — so an upload is visible to everyone on the store page at once, and a listing change sent while a Play review is pending restarts the review.

So this step prepares the images and leaves the upload to the promote:

1. List every `feat:` merged since the last **production** promotion — not since the last release, because the listing is behind by however long promotion lags.
2. Ask the user which of those change what a new user sees on the phone or Wear listing. Don't try to infer it; nothing in the repo links a feature to the listing, and guessing both misses things and cries wolf.
3. For the ones they name, capture with the existing lanes — `screenshots` (phone, every marketing locale), `screenshots_big_screen` (the phone set's two-pane slot, on the 4:3 foldable), `screenshots_tablet` and `wear_screenshots`. The capture lanes compose the listing images themselves; `compose_marketing_screenshots` redoes the phone set from the raw captures after a caption change.
4. Commit the images through a normal PR (`chore:`), and tell `promote-to-production` they are waiting: it dispatches the upload with the promote, so they go live with the feature.

## Step 4 — baseline profile and startup

Regenerate every release. The generator's own KDoc says "not on every release", but a weekly cadence makes that advice moot, and a stale profile silently under-serves the startup path.

**The emulator workflow does not do this step.** `.github/workflows/baseline-profile.yaml` (Mondays, and on manual dispatch) regenerates only the **bench** profile, `app/src/benchRelease/generated/baselineProfiles/`, which feeds the nightly startup-regression benchmark and never ships. Its pull requests are titled `chore(bench): regenerate the bench baseline profile`, and merging them leaves the shipped profile untouched. The AAB packages `app/src/productionRelease/generated/baselineProfiles/`, and that one is still regenerated by hand on a signed-in device, because OAuth cannot run unattended on a CI emulator. Before starting, check how old it is: `git log -1 --format='%h %ad %s' --date=short origin/main -- app/src/productionRelease/generated/baselineProfiles`. On 2026-12-18 it had gone four weeks without a refresh while the bench PRs kept merging.

Use the `run-startup-bench` skill for the mechanics; it already carries the device hygiene and the correct flavored task names. The parts that matter here:

```bash
./gradlew :app:generateProductionReleaseBaselineProfile -PbaselineProfileEnvironment=production \
  -Pandroid.testInstrumentationRunnerArguments.class=net.kikin.nubecita.benchmark.BaselineProfileGenerator \
  -Pandroid.injected.androidTest.leaveApksInstalledAfterRun=true
```

- `-PbaselineProfileEnvironment=production` is what makes it shippable. The default targets the `bench` flavor, which answers requests from fixtures and fakes most features, and produces a profile missing the real network (OkHttp/TLS), token-refresh and billing rules.
- The `class=` filter is load-bearing. Without it the task runs every test in `:benchmark`, and those reinstall the app and wipe its data — destroying the sign-in the generator depends on, mid-run.
- It needs a signed-in `productionNonMinifiedRelease` on the device. Keep `leaveApksInstalledAfterRun` on this and on the startup command, or each run uninstalls the app and its sign-in when it ends. Budget for two sign-ins: one before the generator, and one after reinstalling from Play. The Play build is signed with Play's key, so it has to be uninstalled before the first install, and it signs the user out.
- Record in the same posture as the last regen; the previous PR's body names it. A folded run of the 2026-11-23 unfolded profile dropped Search's second pane and the list-detail layouts (about 430 classes).
- Read `run-startup-bench`'s pre-flight first. Two of its traps each cost a discarded run and a sign-in on 2026-12-18: the `android` CLI holding UiAutomation, and a worktree with no `local.properties`, which leaves billing out of the profile.

**Then check the profile before trusting it**, because the generator's summary lies by omission:

- **Read the coverage line.** This is where the seven automated journeys from step 1 get their verdict. **A `SKIPPED` journey is a failure, not a gap** — the trending-videos leg reported `SKIPPED` on every iteration for weeks and read as silence, while the screens it covers were simply missing from the shipped profile. Anything that did not run did not pass, and the profile is not shippable until it does.
- The summary reports "0 Removed rules" against its own previous output, **not** against the committed file. Diff them properly as a set:

```bash
comm -23 <(sort -u <committed>) <(sort -u <new>) | wc -l   # rules dropped
comm -13 <(sort -u <committed>) <(sort -u <new>) | wc -l   # rules gained
```

A regen on 2026-11-04 reported "0 Removed" while actually dropping 577 rules from the journey profile, 238 of them media3/ExoPlayer, because one journey was skipped. Surface dropped rules by area so the user can judge whether the trade is acceptable.

After several weeks, the rule diff stops being readable: on 2026-12-18, 47k of 76k rules "dropped" and 50k were "gained", nearly all of them renamed methods and renumbered compiler-generated lambdas (`ComposableSingletons$…$lambda-N`, `FooKt$Bar$1`). Compare by **class** instead (strip each rule to the part before `;` or `->`), then by **outer class** (strip from the first `$`). Keep only the lost classes that still exist in the build (list the APK's classes with `dexdump -l plain`). What is left is the real loss. Explain it by area; paths no journey drives (translation, watch sync, widget workers) are expected to come and go.

Open the PR as **`perf:`** — unlike `docs:`, that does cut a release, which is what a new profile needs since it ships inside the AAB.

Finally, post the `StartupBenchmark` numbers to the `nubecita-crmi` epic thread (`bd comments nubecita-crmi`). Same-cell comparison against the last entry is the only way slow drift across releases ever gets noticed.

## Step 5 — release gallery

The release announcement is a Bluesky post from @nubecita.app: up to ten slides (four or fewer post as the classic image embed), a caption, and a second post in the same thread with the text version. `scripts/release-slides/README.md` has the spec format and the look; keep it Nubecita's own (the listing images' sky, Fraunces, Roboto Flex), never another client's.

1. **Write the spec** from the step 2 notes, in the same voice: a `cover` with up to four features, then a `feature` slide for each of the two or three that a user would notice most. Put it in the scratch directory, not the repo. Ask the user which features get a slide; don't pick for them.
2. **Screens** come from the bench build or the committed listing images (`screen_crop` cuts a screen out of a framed one). Never from a real account.
3. **Render** and look at every slide before staging:
   ```bash
   python3 scripts/release-slides/render.py <spec.json> <out-dir>
   ```
   Read `alt-text.txt` too: it is what screen-reader users get.
4. **Stage it** only after the promote has reached production, so the post never announces a build people can't install yet:
   ```bash
   adb -s <serial> emu avd name     # must print Nubecita_Social
   python3 scripts/release-slides/stage_post.py <out-dir> --serial <serial>
   ```
   It refuses any other AVD and never taps Post. It stages both posts of the thread: the gallery, then the text version. The user reads them on the emulator and taps "Post thread of 2". Posting is the user's: a public thread under the app's name. Afterwards confirm both on the public AppView (`app.bsky.feed.getPostThread` on the gallery's URI: one reply, from @nubecita.app), then remove the slide copies:
   ```bash
   python3 scripts/release-slides/stage_post.py <out-dir> --clean --serial <serial>
   ```
   If the script says it staged the gallery alone (the installed release has no thread composer yet), the user posts it and the text version follows with `--reply`, which the user sends the same way.

`Nubecita_Social` holds a real session. Never install bench on it or clear its data; boot it with `-no-snapshot-load` and stop it with `adb emu kill`. Its session is a public client's until the confidential flip (`nubecita-xg9g`), so it ends 14 days after sign-in: if the app opens signed out, the user signs in again by hand.

## Report

Finish with a short written summary the user can act on:

```
Release prep — <date>

Journeys     <n> ok, <n> flaky, <n> failed      <names of anything not clean>
Notes        updated / unchanged                 <commit sha>
Screenshots  <n> captured, uncommitted           <features they cover>
Baselines    +<n> / -<n> rules                   <PR link>  <TTID median, CoV>
Gallery      <n> slides rendered / staged         <out-dir>

Ready to promote: yes / no — <what's blocking>
```

Say plainly what was not verified. A step that was skipped, a journey that passed only on retry, a profile whose dropped rules were not explained — each of those is something the user would want to know before promoting, and none of them is visible in a green summary.
