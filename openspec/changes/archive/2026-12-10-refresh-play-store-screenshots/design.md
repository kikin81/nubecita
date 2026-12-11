# Design

## Context

See `proposal.md` for motivation. Constraints that shape the approach:

- The bench build is the benchmark input. Scroll and startup numbers are only
  comparable across runs while the screens they exercise stay the same, so the
  existing fixtures cannot be edited for looks.
- Play takes at most eight screenshots per device type and language; phone
  images are 9:16 with a tagline under 20% of the image; large-screen images
  are 16:9 without added text; Wear images are raw 1:1 (framed or masked ones
  are rejected).
- A listing change sent while a Play review is pending restarts the review.
- Play's API has no image type for foldable, desktop or XR screenshots.

## Goals / Non-Goals

**Goals:**

- Every listing image regenerates from one command per device, offline, with
  the same result on any machine.
- One place decides how a screenshot is drawn.
- Benchmark inputs are provably untouched.

**Non-Goals:**

- A general theming or scenario framework for the bench build. The marketing
  set is one more fixture set, not an extension point.
- Pixel-identical output across machines. ImageMagick and emulator GPU
  differences are accepted; content and layout are what is held fixed.

## Decisions

**1. A second fixture set, chosen per launch, beside the benchmark one.**
`BenchFixtureSet` in `:core:auth`'s bench source set names the active set
(`Default` or `Marketing`). The mock HTTP engine reads it on every request to
pick an asset directory (`xrpc/` or `xrpc-marketing/`), and the bench fakes
that do not go through HTTP (chats, video feed, explore, single-post lookup)
read the same switch. The launch extra `scenario=marketing` sets it.
*Alternative:* edit the existing fixtures. Rejected: it moves benchmark inputs.
*Alternative:* a separate `marketing` flavor. Rejected: a third variant of
every flavored module for content that differs only in assets.

Both sets sign in as the same DID so that the session and account plumbing is
shared. A consequence is that hard-coded bench posts and marketing posts can
share a uri (the pinned post does); the single-post fake therefore answers
from a marketing table first while that set is active.

**2. Marketing fixtures are generated, not hand-written.**
`scripts/benchmark/bench_marketing_content.py` holds the people and posts and
writes the wire JSON through the existing generator; a pre-commit hook checks
the committed output is current. Generation fails when readable text mentions
the bench build, or when a foreign-language post lacks a capture language.
*Alternative:* hand-edited JSON. Rejected: about twenty endpoint files that
must agree on uris, cids and authors.

**3. A canned translator for the marketing set.**
`:core:translation` becomes a flavored module. Its bench engine looks the text
up in `_translations.json` (generated with the fixtures) and reports every
language pack as present; with the default set it delegates to the on-device
engine as before. A text missing from the table fails rather than falling
through to ML Kit, so a capture can never show a model's wording.
*Alternative:* pre-download ML Kit packs on the emulator. Rejected: needs
network, differs by model version, and the Spanish and Portuguese captures
would each need their own packs.

**4. The journey owns theme and language.**
Each capture sets night mode on the device and the app's own theme setting,
and the capture language is applied as a per-app locale. The brand palette is
forced in the marketing scenario so a wallpaper cannot tint a capture.

**5. One compositor script.**
`fastlane/screenshot_assets/compose_screenshots.sh` (ImageMagick 7) has two
modes: `carousel` (phone: caption, one panorama backdrop cut into a slice per
image) and `panel` (large screens: backdrop and screen, no text). It fails if
the caption block would pass 20% of the image height.
*Alternative:* keep frameit. Rejected: it draws hardware bezels, which Play's
preview guidance discourages, and it cannot do the 16:9 text-free panel.

**6. Deep-link captures finish their own activity.**
`MainActivity` is `singleTask`; a deep link arrives through `onNewIntent`,
which replaces the activity's intent, and `ActivityScenario` then no longer
recognises the activity. The helper finishes the app's activities itself
instead of calling `close()`, which would wait out a 45 s timeout and leave a
window behind (on the desktop emulator, the next launches then open at a
default size instead of maximized).

**7. Upload is a manual dispatch tied to the promote.**
`screenshots-upload.yaml` loses its push trigger. The `promote-to-production`
skill offers the dispatch as a step of a promote and runs it only on a yes.
*Alternative:* keep upload-on-merge and remember not to merge during a review.
Rejected: the failure is silent and costs a review cycle.

**8. Foldable, desktop and XR images live on an unmerged branch.**
Their folders are git-ignored on `main` (Play cannot take them through the
API, and they are large); the refreshed sets are pushed to a branch named in
`docs/adaptive-testing.md` for the manual Play Console upload.

## Risks / Trade-offs

- [The single-post fake's marketing record duplicates a generated fixture] →
  a bench unit test compares the two; CI does not run bench unit tests, so
  the check is local.
- [Fixture posts are English in the Spanish and Portuguese listings] →
  accepted: the app's UI and the captions are localized, and the translated
  screen shows the feature that bridges the gap.
- [XR captures can miss the app (environment only, or an all-black frame)] →
  the lane tests the panel's plain left margin, which holds in both themes,
  prints the measurement, and re-captures a screen that fails it. The limit
  was set from one run's numbers, so the XR set is still reviewed by eye
  before upload.
- [On XR, lifting the finger of the drag that positions the translated posts
  opens the post under it, four runs in five] → the journey waits for that
  thread and closes it with Back before it taps the translate chips. Whether
  a real XR pointer does the same is open (`nubecita-j2uf`). The first
  diagnosis blamed the tap on the chip; a run with no tap disproved it.
- [A bundled translation would be credited to Google] → the bench build
  replaces the label's string and names no provider. A resource cannot follow
  the scenario at run time, so this covers every bench scenario, the default
  one's ML Kit translations included; the bench build is never distributed.
  Production keeps the credit, so that one line of the store image differs
  from the shipped screen.
- [The desktop emulator boots to a sign-in screen where nothing can be
  maximized] → the lane stops with the command that starts the desktop
  session.
- [`:core:translation` is now flavored] → its lint and unit-test task names
  change to the `ProductionDebug` forms.

## Migration Plan

Lands as one `gh stack` (six PRs, all `chore`/`test`), so `main` never holds a
half-converted pipeline and no release is cut. Rollback is a revert of the
squashed commits; the listing itself only changes when someone dispatches the
upload.
