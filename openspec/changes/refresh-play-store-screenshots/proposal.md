# Proposal

## Why

The Play listing's screenshots look generic: bench-build posts about the build
itself, a hardware device frame, one theme, and screens picked before the app
had translation, a vertical video feed or two-pane layouts. They also came from
three separate compose paths (frameit for phones, a shell script for tablets, a
third for foldables), so every set drifted from the others. Tracked as epic
`nubecita-621j`; decisions taken 2026-12-10.

## What Changes

- The bench build gains a second fixture set, the **marketing scenario**
  (`--es scenario marketing`): one signed-in account, people with photos, a
  group chat, videos, trends and feeds. The benchmark fixture set stays
  byte-identical.
- Post translation in the marketing scenario comes from a table generated with
  the fixtures, so the translated screen is the same offline, on every
  emulator and in every capture language.
- The capture journey shoots a new eight-screen storyboard (timeline,
  translation, vertical video, thread, two-pane thread, group chat, explore,
  profile) with a fixed light/dark mix on the brand palette.
- One compositor draws every set: a rounded screen with a thin outline and a
  soft shadow, no device bezel. Phones get a caption inside Play's 20% limit;
  large-screen sets are 16:9 with no added text; Wear stays the raw 1:1
  capture. frameit and the tablet compose script are removed.
- Tablet, foldable, desktop, XR and Wear sets are re-captured on the new
  fixtures through the same journey.
- Screenshots reach Play only by a manual dispatch that goes with a promote.
  Merging images to `main` no longer uploads anything.

## Non-goals

- No change to app behaviour in the production flavor. Everything here is
  bench fixtures, an instrumented journey, fastlane lanes, a compositor script
  and docs.
- No new listing text, icon or feature graphic.
- No localized post content: fixture posts, names and trends stay English in
  every locale; only the app's own UI follows the capture language.
- No automation of the foldable, desktop and XR uploads. Play's API has no
  image type for them, so they stay a manual Play Console step.
- No release. Every PR in the stack is `chore` or `test`.

## Capabilities

### New Capabilities

- `store-listing-screenshots`: how the Play listing's screenshot sets are
  produced (fixture content, storyboard, composition per form factor) and when
  they may be published.

### Modified Capabilities

None. `play-track-promotion` keeps its requirement that a promotion does not
touch listing images: the screenshot upload is a separate dispatch.

## Impact

- Bench source sets: `:core:auth` (marketing wire fixtures and the fixture-set
  switch), `:core:profile` (scenario selection), `:core:translation` (canned
  translator; the module becomes flavored), `:core:posts`, `:core:video-feed`,
  `:feature:chats:impl`, `:feature:search:impl`, `:wear:app`.
- `app/src/androidTest` and `wear/app/src/androidTest`: the two marketing
  journeys.
- `fastlane/Fastfile`, `fastlane/screenshot_assets/`, the committed images
  under `fastlane/metadata/android/<locale>/images/`.
- `.github/workflows/screenshots-upload.yaml` and the `prepare-release` and
  `promote-to-production` skills.
- `scripts/benchmark/` fixture generators and their pre-commit check.
- Docs: `docs/screenshots.md`, `docs/adaptive-testing.md`,
  `docs/wear-testing.md`.
- No deviation from the MVI / Compose / Hilt / Room / Coil baseline: no
  production screen, ViewModel or DI binding changes.
