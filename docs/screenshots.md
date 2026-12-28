# Play Store marketing screenshots

Every listing image comes from the **`bench` flavor** (signed in, fake data,
no network) running its **`marketing` scenario**, captured by a UiAutomator
journey and composed by one script. Nothing is drawn by hand and nothing needs
a real account.

- Journey: `app/src/androidTest/.../screenshots/MarketingScreenshotJourney.kt`
  (Wear: `wear/app/src/androidTest/.../WearMarketingScreenshotJourney.kt`)
- Compositor: `fastlane/screenshot_assets/compose_screenshots.sh`
- Lanes: `fastlane/Fastfile`
- Captions: `fastlane/metadata/android/<locale>/images/phoneScreenshots/title.strings`
  and `subtitle.strings`
- Fixtures: `scripts/benchmark/bench_marketing_content.py`, which generates
  `core/auth/src/bench/assets/xrpc-marketing/`

## The sets

| Set | Lane | Device | Image | Locales | Reaches Play by |
|---|---|---|---|---|---|
| Phone | `screenshots`, `screenshots_big_screen` | `Nubecita_Bench_Api35`, `Nubecita_Bench_Fold_4x3` | 8 × 1080 × 1920 (9:16), caption | en-US, es-419, pt-BR | `upload_screenshots` |
| Tablet | `screenshots_tablet` | `Nubecita_Bench_Tablet` | 8 × 2560 × 1440 (16:9), no caption | en-US, es-419, pt-BR | `upload_screenshots` |
| Wear | `wear_screenshots` | `Wear_OS_Large_Round` | 6 × 454 × 454 (1:1), the raw capture | en-US | `upload_screenshots` |
| Foldable, desktop, XR | `screenshots_store_set` | see `docs/adaptive-testing.md`, "Store screenshots" | per set | en-US | by hand in Play Console |

Committed: the composed `NN_name_framed.jpg` of the phone and tablet sets, the
Wear PNGs, and the foldable, desktop and XR images that are uploaded by hand
(`foldableScreenshots/store/` and the JPGs at the top of `desktopScreenshots/`
and `xrScreenshots/`). The raw phone and tablet captures (`NN_name.png`) are
git-ignored, and so are the per-shape foldable sets and the raw desktop and XR
captures.

## The storyboard

| # | Capture | Screen | Theme |
|---|---|---|---|
| 1 | `01_feed` | Following timeline | Light |
| 2 | `02_translate` | Two posts translated in place | Dark |
| 3 | `03_video` | Vertical video feed | Dark |
| 4 | `04_thread` | Thread with a photo gallery | Light |
| 5 | `05_big_screen` | The same thread beside the timeline (two panes) | Dark |
| 6 | `06_chat` | Group chat with reactions | Light |
| 7 | `07_explore` | Explore: trends, suggested accounts, feeds | Dark |
| 8 | `08_profile` | Profile | Dark |

`05_big_screen` needs a window wide enough for two panes, so a phone skips it
and the phone set's fifth image is the 4:3 foldable's capture. A folded
foldable skips it too.

The XR set leaves out 4 and 5, shows 3 in its cinema layout, and has two
screens of its own: `09_photos` (a photo floating by itself, dark) and
`10_composer` (the composer beside the timeline, light).

Play takes at most 8 screenshots per device type and language. The set is
full: a ninth makes `upload_screenshots` fail, so replace a screen rather than
add one.

## Prerequisites

```bash
bundle install                        # fastlane, on the Ruby in .ruby-version
brew install imagemagick              # `magick`, version 7
python3 -m pip install fonttools      # cuts the caption fonts
```

The system Ruby is too old for fastlane: install the pinned one with your
version manager (`mise`, `rbenv`) and run the lanes through it, for example
`mise exec -- bundle exec fastlane <lane>`.

The capture lanes take `device:<adb serial>` and check it. Use the bench AVDs:
they hold no real session. Never point a capture lane at an emulator or device
that is signed in to a real account, because screengrab reinstalls the app and
that wipes its data.

```bash
adb -s <serial> emu avd name   # confirm before every run
```

## Regenerate

```bash
# Phone: seven screens in three locales, about five minutes.
bundle exec fastlane screenshots device:<Nubecita_Bench_Api35 serial>
# The phone set's fifth image, on the unfolded 4:3 foldable.
bundle exec fastlane screenshots_big_screen device:<Nubecita_Bench_Fold_4x3 serial>
# Tablet, three locales.
bundle exec fastlane screenshots_tablet device:<Nubecita_Bench_Tablet serial>
# Wear.
bundle exec fastlane wear_screenshots device:<Wear_OS_Large_Round serial>
```

The two phone lanes can run in either order. Each replaces only its own raw
captures and composes the set once every screen of every locale is there;
until then it says which captures are missing. To compose again without a
device, after a caption change for example:

```bash
bundle exec fastlane compose_marketing_screenshots
```

That needs the raw captures, which a fresh checkout does not have.

### What a capture lane does to the device

For the length of the run, and restored afterwards even when the run fails:

- SystemUI demo mode: 9:30, full battery and Wi-Fi, no notification icons.
- Notifications snoozed. Demo mode no longer hides their icons on API 37, and
  installing the app posts a Play Protect notification between two locales'
  runs, so a watcher snoozes whatever appears.
- Animation scales at 0.
- Night mode, which the journey switches per screen.

The journey sets the theme on the device and in the app's own setting before
each screen, so the palette is the brand's and never the wallpaper's. The
capture's language is applied as a per-app language: the device stays in
English.

### The feed guard

Screens that start from the feed wait until the Following chip is the selected
one, and tap it when it is not. The feed pager has been seen to move to
Discover by itself just after a launch (`nubecita-sssr`), and a capture taken
there still passed. The translated-posts screen also fails unless both posts
were translated.

## The marketing scenario

`adb shell am start -n net.kikin.nubecita/.MainActivity --es scenario marketing`
opens the bench build on the listing's content: a signed-in account, a
timeline of people with photos, a group chat, videos, trends and feeds. It is a
second fixture set beside the benchmark one, which stays byte-identical so
benchmark inputs do not move.

- Edit `scripts/benchmark/bench_marketing_content.py` and run the bench
  fixture generator; the `bench wire fixtures are up to date` pre-commit hook
  checks the result. Generation fails if any readable text mentions the bench
  build.
- Translations come from a table generated with the fixtures
  (`_translations.json`), not from ML Kit, so the translated screen is the
  same on every emulator and in every capture language. A foreign-language
  post without all three languages fails generation.
- The line under a translated post names no provider in the bench build
  ("Translated from Japanese", not "… · Google"): `app/src/bench/res/` replaces
  `:designsystem`'s `post_translated_from`, because the table's text is not
  Google's. A resource cannot follow the scenario, so this holds for every
  bench scenario. Production keeps the credit, so this one line of the store
  image differs from the shipped screen.
- Post text, names and trends are English in every locale; the app's own UI
  is in the capture's language.
- The Wear bench has its own `marketing` scenario with the same people and
  photos (`docs/wear-testing.md`, "Bench scenarios").

## Captions

Each phone image carries a headline and a subtitle, read from the locale's
`title.strings` and `subtitle.strings`:

```
"01_feed" = "Scroll in style";
```

Both files need a line for every capture, in every locale, or the phone
compose fails. Play asks that a tagline take no more than 20% of the image:
the caption block ends at 300 px of 1920 (15.6%), and the script fails if a
change would push it past that. A line too wide for the image is drawn smaller, down
to 60% of its size, so keep headlines to about 25 characters.

The compositor draws the capture as a rounded screen with a thin outline and a
soft shadow, with no device bezel, on a sky backdrop. The phone set's backdrop
is one panorama cut into a slice per image, so the clouds run on from one
image to the next in the store's carousel. Fonts are cut from the design
system's variable Fraunces and Roboto Flex at run time.

Tablet images use the same backdrop and screen with no caption: Play's
large-screen guidance asks for 16:9 and no added text.

## Change a screen

1. Edit or add the `@Test` in `MarketingScreenshotJourney`, named
   `aNN<Screen>` (JUnit runs them by name; `NN` orders the listing). Navigate,
   wait on a stable Compose `testTag` with `awaitTag`, and capture with
   `capture("NN_name", dark = …)`.
2. Give `NN_name` a line in `title.strings` and `subtitle.strings` of all
   three locales.
3. Update `FOLDABLE_STORE_SELECTION` and any `skip:` in the Fastfile's
   `STORE_SCREENSHOT_SETS` that names the screen.
4. Regenerate, and commit the composed images of every locale.

### Deep-link captures

To open a screen that is not reachable by tapping, use
`captureDeepLink(name, uri, dark) { awaitTag(...) }`. `MainActivity` is
`singleTask`, which sets two traps:

- `ActivityScenario.launch(MainActivity::class, viewIntent)` hangs at
  `PRE_ON_CREATE`. So `captureDeepLink` starts the app the usual way, waits
  for the feed, then delivers the link as a `NEW_TASK` `ACTION_VIEW` intent,
  which `singleTask` routes to `onNewIntent`.
- `onNewIntent` calls `setIntent()`, and `ActivityScenario` follows its
  activity by the launch intent, so it loses track of this one: `close()`
  would wait out its 45 s timeout and leave the activity running, and on the
  desktop emulator the next launches then open in a default-size window. The
  helper finishes the activity itself and never calls `close()`.

A post URL must satisfy the deep-link matchers:
`https://bsky.app/profile/<handle>/post/<rkey>`, with a 13-character TID as
`<rkey>` (see `ActorValidation`).

## Localization

`MARKETING_LOCALES` in the Fastfile lists the capture languages: en-US, es-419
and pt-BR. The journey runs once per language, so each bucket holds the app's
UI in that language under a caption in the same one.

To add a language: add its Play locale code to `MARKETING_LOCALIZED`, give it
`title.strings` and `subtitle.strings`, add it to the translation table's
languages in `bench_marketing_content.py`, and regenerate.

## Feature graphic

`fastlane/metadata/android/en-US/images/featureGraphic.png` (1024 × 500,
24-bit PNG, no alpha) is the banner at the top of the listing. Its source is a
web page, `fastlane/screenshot_assets/feature_graphic.html`, rendered by
headless Chrome:

```bash
fastlane/screenshot_assets/render_feature_graphic.sh
```

Nothing on it is generated or drawn by hand. The words are type set in the
app's fonts (`designsystem/src/main/res/font`), and the two screens are raw
en-US captures: `phoneScreenshots/06_chat.png` (lane `screenshots`) and
`foldableScreenshots/4x3-unfolded/05_big_screen.png` (lane
`screenshots_store_set`). Both are git-ignored, so capture them first on a
fresh clone. To change the wording, the layout or a screen, edit the page and
run the script again.

The script stops without writing the image when a font or a capture does not
load, and checks the result: 1024 × 500, no alpha channel, and background to
every edge (Play rounds the corners itself, so a frame drawn on the canvas
shows as a second border). Look at the image before committing it all the
same; the checks do not judge the layout.

Play's guidance for this image
([preview assets](https://support.google.com/googleplay/android-developer/answer/9866151),
read on 2026-12-11): keep the logo, the name and the slogan away from the
edges, which some surfaces cut off, and avoid device imagery. Hence the lockup
set in from the left and the screens shown as cards without a bezel.

There is one graphic, in English; Play shows it for every language that has
none of its own. No lane uploads it (every `supply` call sets
`skip_upload_images`): it is uploaded by hand in Play Console, with a promote,
for the reason given under "Upload".

## Upload

Merging images to `main` does not publish them.
`.github/workflows/screenshots-upload.yaml` runs the `upload_screenshots` lane
on manual dispatch only, and it is dispatched together with a promote
(`promote-to-production` skill):

```bash
gh workflow run screenshots-upload.yaml --ref main
```

The listing is global, with no track, and a listing change sent while a Play
review is pending restarts that review, which is why the upload waits for the
promote. The lane anchors a listing edit to the live internal-track version
code and replaces the phone, tablet and Wear images; text, icon and feature
graphic are left alone.

The foldable, desktop and XR sets have no image type in the Play API and are
uploaded by hand: `docs/adaptive-testing.md`, "Store screenshots".
