# Tasks

Tracked in beads as epic `nubecita-621j`; each group is one PR of the stack.

## 1. Shared capture setup (nubecita-621j.1)

- [x] 1.1 Move the clean-status-bar, animation-scale and notification-snooze setup into one helper used by every capture lane, restoring device state on failure; verify by running a lane, killing it midway, and reading the settings back. No unit or screenshot test: fastlane only.

## 2. Marketing fixture scenario (nubecita-621j.2)

- [x] 2.1 Add `BenchFixtureSet` and serve `xrpc-marketing/` from the mock engine; `BenchXrpcMockHandlerTest` covers both sets.
- [x] 2.2 Select the set from the `scenario` launch extra; `BenchAccountGraphTest` covers switching to marketing and back.
- [x] 2.3 Generate the marketing wire fixtures from `bench_marketing_content.py`, failing on bench wording; the pre-commit fixture check covers staleness.
- [x] 2.4 Point the non-HTTP bench fakes (chats, video feed, explore) at marketing content; verify on a bench emulator that each screen shows it and that a default launch is unchanged.

## 3. Canned translator (nubecita-621j.3)

- [x] 3.1 Flavor `:core:translation` and add the bench engine reading `_translations.json`; `BenchTranslationEngineTest` covers the three languages, a missing text, and the default set delegating to the model.
- [x] 3.2 Fail fixture generation when a foreign-language post lacks a capture language; verify by removing one entry and running the generator.

## 4. Storyboard journey (nubecita-621j.4)

- [x] 4.1 Capture the eight screens with per-screen theme in `MarketingScreenshotJourney`; verify with a full run on `Nubecita_Bench_Api35` (seven captures) and `Nubecita_Bench_Fold_4x3` (eight).
- [x] 4.2 Hold feed-based captures to the Following tab and fail the translation capture when a translation is missing; verify by the journey's own assertions on a run.
- [x] 4.3 Finish deep-link captures' activities instead of closing the scenario; verify on `Nubecita_Bench_Desktop` that the two captures after the deep link stay maximized.

## 5. One compositor (nubecita-621j.5)

- [x] 5.1 Add `compose_screenshots.sh` with carousel and panel modes and remove frameit and the tablet script; verify by composing all three locales and checking sizes (1080x1920, 2560x1440) and the 20% caption guard.
- [x] 5.2 Add captions for the eight captures in en-US, es-419 and pt-BR; the compose step fails on a missing line.

## 6. Form-factor sets, docs, upload gate (nubecita-621j.6)

- [x] 6.1 Re-capture the tablet set in three locales and commit the composed images.
- [x] 6.2 Re-capture the three foldable sets and rebuild the eight-image store selection.
- [x] 6.3 Resolve the marketing profile's pinned post to the marketing account's post; `BenchFakePostRepositoryTest` (bench unit test) covers both sets. Re-capture the desktop set and check `08_profile`.
- [x] 6.4 Add the Wear `marketing` bench scenario and re-capture the six Wear images; verify on the Wear emulator that a `default` launch still shows the default feed.
- [x] 6.5 Re-capture the XR set: close the thread that the positioning drag opens there (`nubecita-j2uf`), keep that drag on the list, and test the panel's left margin instead of a dark centre, so light screens are kept; verify the lane captures all seven screens.
- [x] 6.6 Push the foldable, desktop and XR images to the unmerged branch `chore/nubecita-621j.6-store-set-images` and name it in `docs/adaptive-testing.md`.
- [x] 6.7 Make `screenshots-upload.yaml` manual-dispatch only and add the upload step to the `promote-to-production` skill; verify the workflow has no `push` trigger.
- [x] 6.8 Rewrite `docs/screenshots.md`; update `docs/adaptive-testing.md` and `docs/wear-testing.md`.
- [x] 6.9 Name no translation provider under a translated post in the bench build (`app/src/bench/res/`), then re-capture phone and tablet so the Spanish and Portuguese profiles show the localized joined line; check `02_translate` and `08_profile` in the three locales.

## Workflow follow-up

- Land the stack with `gh stack merge --squash --yes`, close the six children and the epic.
- Dispatch `screenshots-upload.yaml` with the next promote, once no Play review is pending; upload the foldable, desktop and XR sets by hand.
- Archive this change.
