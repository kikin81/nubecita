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

1. the critical flows still work on a real device, the update from the production version keeps the user signed in, and the device journeys pass
2. the Play release notes describe what's shipping
3. every store screenshot set still looks like the app
4. the shipped baseline profile matches the code that's shipping

Then a fifth that never stops the run: the release gallery for @nubecita.app's Bluesky post (step 5).

**Announce at start:** "Using the prepare-release skill — flows and journeys first, then notes, screenshots and baselines."

**What this does NOT do.** It never promotes and it never publishes screenshots. Both belong to `promote-to-production`, where the build and its listing are reviewed together. The reason is in step 3 and it matters.

## Why the order

The hand-checked flows run first because they are the only thing that can call the release off in minutes, and because steps 3 and 4 cost roughly an hour of device time. Finding a dead Notifications tab after a 40-minute profile regen wastes the hour.

Only the phone work has to wait for the phone. The device journeys (step 1) and the store captures (step 3) run on emulators, so start them while the user gets the phone ready. Step 4 measures on the phone, so emulators may still be running then, as long as `ANDROID_SERIAL` names the phone.

**Two different things are called journeys here.** The *device journeys* are the plain-language scripts in `app/src/journeysTest/` and `wear/app/src/journeysTest/`, run in step 1. The *profile journeys* are the seven inside `BaselineProfileGenerator`, run in step 4. Neither replaces the other.

The seven profile journeys are the exception to the order: they are a by-product of the generator in step 4, so their verdict necessarily arrives at the end. That is the cost of not running the generator twice, and it is why step 4 refuses to accept a profile with a journey that ran in no round.

## Scope — decide what this release is

Before any device work, list what production doesn't have yet. Everything below is chosen from this list:

```bash
gh run list --workflow=promote.yaml --status success --limit 10
# A promote can go to testing tracks only, or to one app only. Open the summaries, newest first, and take
# the last one that sent THIS app to production; the phone and the watch can be on different versions.
prod="v<production version>"
git log --format='%h %s' $prod..origin/main | grep -v 'ci(release)'
git diff --name-only $prod..origin/main | grep -E 'src/(main|production)/' | sed -E 's#/src/(main|production)/.*##' | sort | uniq -c | sort -rn
git diff --stat $prod..origin/main -- '*schemas*'    # a Room change makes the update check below matter most
```

- **Feature release or forced update?** A build promoted at in-app-update priority 4 or 5 blocks the app until it is installed, so it carries as little new behaviour as possible: fixes only, on top of a feature release that has already been in production. The promote lane only supports the latest internal build, so nothing else may merge between that patch and its promotion.
- **Is a device holding a session under test?** Search `bd` for a held device (`bd list --status open`, then the OAuth issues) before using any phone. Steps 1 and 4 install, uninstall and sign out, which destroys a session whose age is the thing being measured.
- **Open P1 bugs**: `bd list --status open` for type bug at priority 0 or 1. Say which ones ship again in this release.

## Preflight

```bash
adb devices -l                     # exactly one phone, or pin a serial everywhere
git rev-parse --abbrev-ref HEAD    # main, up to date
bd dolt pull                       # bd writes come later; pull first, always
gh run list --workflow=instrumented-nightly.yaml --limit 3   # red? read the failed jobs first
```

**A red nightly comes before the journeys.** It gates nothing, so it can stay red unnoticed: two Search tests failed every night from 2026-12-19 to 2026-12-25. Find each failure's cause (`gh run view <id> --log-failed`) and decide whether it is an app bug, a stale test or a flake such as a Maven Central 429. An app bug stops the release.

**Expect the version to change.** Merging step 4's profile PR (`perf:`) cuts a new patch version, and that is the one to promote: 1.403.0 became 1.403.1 this way. Tell the user that up front, so the version they test and the version they promote are no surprise.

Traps worth knowing before you start:

- **Gradle installs to every attached device.** `:app:install…` fans out, so a second device (a Wear emulator, a watch, the user's own phone on wifi) fails the whole task on a signature mismatch. Build once, then `adb -s <serial> install -r <apk>` to the device you mean.
- **A foldable needs an explicit display for screenshots.** `adb exec-out screencap -p` writes a `[Warning] Multiple displays...` line into the PNG and corrupts it. Get the physical id from `dumpsys SurfaceFlinger --display-id` and pass `-d <id>`.
- **The phone may not need an uninstall.** Look at the installed build first: `adb -s <serial> shell dumpsys package net.kikin.nubecita | grep -E 'versionName|installerPackageName|signatures'`. A build signed on this machine updates with `adb install -r` and stays signed in, which saves both sign-ins. Only a build from Play has to be uninstalled. Such a phone doesn't test the Play update, though: say so in the report.
- **USB shows the phone but `adb devices` doesn't:** ask the user to unplug it and plug it back in. Don't restart the adb server; other sessions use it.
- **A Gradle failure saying "Number of loaded files in snapshots differs"** is stale KSP state: delete this checkout's `build/kspCaches` folders and build again.

## Step 1 — critical flows and device journeys

Four checks: the flows by hand and the cold-start check on the phone, the update from production, and the device journeys on emulators.

Seven flows are already automated. `:benchmark`'s `BaselineProfileGenerator` drives seven journeys and logs a coverage line:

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
  adb -s $S logcat -d > cold-$c.log
  echo "cycle $c snackbar=$snack nonce=$(grep -c use_dpop_nonce cold-$c.log) errors=$(grep -c XrpcError cold-$c.log)"
done
```

Pass: no snackbar and no `XrpcError` in all 10, still signed in at the end. A `use_dpop_nonce` line alone is not a failure: the server changes its nonce every few minutes, answers 401 once, and the SDK repeats the request. Read the saved log and check that the same endpoint then answers 200; the race fixed in 9.15.1 is the case where it doesn't. The snackbar check works on any build. The logcat check needs a debug build, because release builds strip the app's logging.

Read the screen with `uiautomator dump` only if nothing else holds UiAutomation: after any `android layout` or `android screen` call, the `android` CLI's on-device helper keeps it, and `uiautomator dump` then crashes with "UiAutomationService … already registered" and writes nothing, so every count reads 0 and the check measures nothing. Either read the screen with `android layout` throughout, or stop the helper first (`adb -s $S shell am force-stop com.android.cli.interact.instrumentation`). Count crashes by the app's own process (`grep -A2 'FATAL EXCEPTION' | grep 'Process: net.kikin.nubecita'`): a bare `FATAL` count includes that dump crash.

Use `am start -n …/.MainActivity`, not `monkey`: debug builds also ship LeakCanary's launcher activity, which `monkey` can pick. Keep it to about 10 cycles: each force-stop that lands mid-refresh is a small logout risk on the signed-in account.

### Update from the production version

Every user of this release arrives by an update, and a fresh install can't show what an update breaks: the session, the Room migration, a DataStore key that changed meaning, a permission prompt that should or shouldn't come back.

- **On an emulator, always, with two builds.** Build the production tag in a throwaway worktree, install it, use it, then `adb install -r` the new build over it. Logcat has no `FATAL`, `SQLiteException` or `CorruptionException` either time.
  - *Bench*: read down the feed, update, reopen: the same posts are on screen. This covers the Room cache only. **Bench keeps the session, preferences and drafts in memory**, so a theme that goes back to Dynamic there means nothing.
  - *Production debug, as a guest*: skip the welcome screens, update, reopen: they don't come back. This covers the real DataStore files.
- **On the phone, when it runs the Play production build.** Let Play update it to the internal build (the phone's Play account must be an internal tester) and open it: still signed in, and the feed loads. This is the only check of the real signed, shrunk build over the real one, so do it before step 4 uninstalls the Play build.

### Device journeys

Run on the `Nubecita_Bench_*` emulators, with the bench build of the commit being released. AVDs, installing and tooling: `docs/adaptive-testing.md`, and `docs/wear-testing.md` for the watch.

Pick them in two parts, and write down both the ones run and the ones left out:

1. **Every release**, on `Nubecita_Bench_Phone`: `feed`, `feed_back_from_post`, `chats`, `composer`, `search`, `profile`, `media_viewer`, `guest_browse`, `guest_sign_in_return`. On `Nubecita_Bench_Fold`: `tab_state_retention`, `pane_boundary_state_retention`. On a watch, when the Wear build is promoted too: `wear_launch_landing`, `wear_feed_browse`.
2. **What changed**: match the Scope list against the table in `.claude/rules/journeys.md` and add every journey it names, on the device it names.

A user-visible change with no journey step is a gap: check it by hand here, and offer an issue to add the step.

**A step that can't be carried out is not a pass.** Record it as "not run" with the reason. For a check on what a screen shows, look at a screenshot; a node in the accessibility tree can be there and drawn underneath something else.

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

**Capture every set, every release, then look.** Asking which features changed the listing misses the changes nobody thought of: a new colour, a moved button, a card that now has a cover. The sets, their lanes and their devices are in `docs/screenshots.md` ("The sets"):

| Lane | Set |
|---|---|
| `screenshots`, `screenshots_big_screen` | Phone, three locales |
| `screenshots_tablet` | Tablet, three locales |
| `wear_screenshots` | Wear |
| `screenshots_store_set set:<name>` | `1x1-unfolded`, `4x3-unfolded`, `10x16-folded`, `desktop`, `xr` |
| `foldable_store_selection`, after all three foldable shapes | The eight foldable images Play gets (`foldableScreenshots/store/`) |

1. Run the lanes **one at a time**: they share the en-US phone folder while capturing, so two at once steal each other's screens, even on different devices. They compose the listing images themselves, over the committed ones. Build once by hand first (`:app` and `:wear:app` bench debug, each with its `AndroidTest`), so a build problem doesn't look like a capture problem, and check each lane's own exit status: a wrapper that ends in `echo` or `tail` reports success for a lane that failed.
2. Check that each set is complete before judging it. A lane can succeed with screens missing: `screenshots_store_set` only warns (`is missing …`), and the first of the two phone lanes says `Not composing yet` and leaves the committed images as they were, which then look unchanged. Every expected image has to be from this run, in every locale of the set. Capture what is missing again.
3. Compare each image with the committed one side by side. A re-encoded JPEG always differs in git, so a changed file is not a changed screen: judge by looking. Watch captures often differ by a few pixels of scroll. Restore the ones that show the same thing (`git checkout -- <file>`), and commit only real changes, through a normal PR (`chore:`).
4. Ask the user whether a new feature deserves a slot. Play takes at most eight images per set and the sets are full, so a new screen replaces one. That is their choice; nothing in the repo says which features sell the app.
5. List what is waiting to be published, in two parts, and hand it to `promote-to-production`:
   - **By the workflow** (phone, tablet, Wear): images on `main` that differ from the last successful `screenshots-upload.yaml` run.
   - **By hand in Play Console** (foldable, desktop, XR, feature graphic): no workflow records these, so `git log` the folder and compare with the last hand upload noted in `bd`. They are easy to forget: a foldable image retaken on 2026-12-22 was still waiting on 2026-12-31. Note each hand upload in `bd` when the user makes it.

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
- Leave the app on the **Following** feed before you start, and note the user's own choice so you can put it back. The app reopens on the feed used last; on Discover, the first journey scrolls past the trending carousel, tapping the selected chip doesn't bring it back, and `trending_videos` fails (2026-12-31).
- One round without `trending_videos` is fine. If it ran in no round, the run fails: look at the request before recording again. Install the production debug build over it, open Discover, and read the `AtProtoHttp` lines for `thevids`: a 200 with `content-length: 11` is an empty feed from Bluesky (`nubecita-qyg5`), and it can stay empty for a while, so wait until the carousel is back. An answer with posts in it and still no carousel is a bug in the app.
- Record in the same posture as the last regen; the previous PR's body names it. A folded run of the 2026-11-23 unfolded profile dropped Search's second pane and the list-detail layouts (about 430 classes).
- Read `run-startup-bench`'s pre-flight first. Two of its traps each cost a discarded run and a sign-in on 2026-12-18: the `android` CLI holding UiAutomation, and a worktree with no `local.properties`, which leaves billing out of the profile.

**Then check the profile before trusting it**, because the generator's summary lies by omission:

- **Read the coverage lines, one per round.** This is where the seven automated journeys from step 1 get their verdict. **A journey that is `SKIPPED` in every round is a failure, not a gap**: the trending-videos leg did that for weeks and read as silence, while the screens it covers were missing from the shipped profile. The profile adds up over the rounds, so a journey that ran in at least one of them is covered; say in the PR which rounds missed it, and check that its classes are still there. For the videos, with `F=app/src/productionRelease/generated/baselineProfiles/baseline-prof.txt`, compare `git show HEAD:$F | grep -c videofeed` with `grep -c videofeed $F`.
- The summary reports "0 Removed rules" against its own previous output, **not** against the committed file. Diff them properly as a set:

```bash
comm -23 <(sort -u <committed>) <(sort -u <new>) | wc -l   # rules dropped
comm -13 <(sort -u <committed>) <(sort -u <new>) | wc -l   # rules gained
```

A regen on 2026-11-04 reported "0 Removed" while actually dropping 577 rules from the journey profile, 238 of them media3/ExoPlayer, because one journey was skipped. Surface dropped rules by area so the user can judge whether the trade is acceptable.

The startup profile's size says little: it has about 4,600 media3 rules when a video plays at launch and about 22 when none does, and both kinds have shipped.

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

Release      <version>, feature / forced update  <commits since production>
Flows        <n> ok, <n> flaky, <n> failed      <names of anything not clean>
Update       from <production version>: ok / not run
Journeys     <n> ok, <n> flaky, <n> failed, <n> not run   <names, devices>
Notes        updated / unchanged                 <commit sha>
Screenshots  <n> sets captured, <n> images changed <PR link>
             waiting for a hand upload           <sets>
Baselines    +<n> / -<n> rules                   <PR link>  <TTID median, CoV>
Gallery      <n> slides rendered / staged         <out-dir>

Ready to promote: yes / no — <what's blocking>
```

Say plainly what was not verified. A step that was skipped, a journey that passed only on retry, a profile whose dropped rules were not explained — each of those is something the user would want to know before promoting, and none of them is visible in a green summary.
