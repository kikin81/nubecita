# Adaptive testing

How to check Nubecita against Google Play's
[adaptive app quality guidelines](https://developer.android.com/develop/adaptive-apps/quality-guidelines/adaptive-app-quality)
(Tier 3 "Adaptive ready" and Tier 2 "Adaptive optimized") on emulators: which
AVDs to use, how to install on exactly one of them, how to drive a keyboard, a
mouse and a desktop window from the command line, and the recorded audit.

Layout rules live in [`adaptive-layouts.md`](adaptive-layouts.md). This page is
about testing them.

## AVDs

All adaptive checks run on **bench-only** AVDs, named `Nubecita_Bench_*`. The
bench build is offline and signed in to a fake account, so nothing here needs
a real session.

| AVD | Device profile | System image | Screen | Use it for |
|---|---|---|---|---|
| `Nubecita_Bench_Desktop` | Desktop (Preview) (`desktop_api37`) | `android-37.1` `android-desktop` arm64 (Android 17) | 2880 × 1800 px, 240 dpi, 1920 × 1200 dp | Keyboard, mouse, freeform window resize, minimize and maximize |
| `Nubecita_Bench_Fold_1x1` | Foldable (1:1 inner display) (`foldable_1_1`) | `android-37.2` `google_apis_playstore_ps16k` arm64 | inner 2106 × 2106 px, 390 dpi, 864 × 864 dp | Fold, unfold, posture, config combinations |
| `Nubecita_Bench_Fold_4x3` | Foldable (4:3 inner display) (`foldable_4_3`) | same | inner 2688 × 2016 px, 420 dpi, 1024 × 768 dp | Fold, unfold, posture, config combinations |
| `Nubecita_Bench_Tablet` | Medium Tablet (`medium_tablet`) | `android-37.0` `google_apis_playstore` arm64 | 2560 × 1600 px, 320 dpi, 1280 × 800 dp | Multi-window, dialogs from 840dp, three-pane widths |
| `Nubecita_Bench_Fold` | Pixel 10 Pro Fold | `android-37.0` `google_apis_playstore` arm64 | inner 2076 × 2152 px, 390 dpi, 852 × 883 dp | The existing bench foldable; state-retention journeys |
| `Nubecita_Bench_Phone` | Pixel 10 Pro | same | 1280 × 2856 px, 480 dpi | The existing bench phone; touch regression checks |

Where they came from:

- The Desktop (Preview) profile and both `Foldable (… inner display)` profiles
  ship only with Android Studio **Canary**. They were created in the Device
  Manager of Android Studio Stingray 1 | 2026.3.1 Canary 4
  (`AI-263.7307.200.2631.17046397`). The SDK command-line `avdmanager` (23.0)
  does not list the two foldable profiles.
- `Nubecita_Bench_Tablet` was created from the command line:
  `avdmanager create avd -n Nubecita_Bench_Tablet -k "system-images;android-37.0;google_apis_playstore;arm64-v8a" -d medium_tablet`.
- Play's Tier 3 test `T-Config_Orientation` names the 1:1 and 4:3 foldable
  emulators explicitly, which is why both exist.

No bench AVD is 704dp wide, the width of the foldable in `nubecita-2awr`. To
test a Medium-width window, put a temporary density override on
`Nubecita_Bench_Fold` while it is unfolded (the figure below is for its inner
display) and remove it afterwards:

```bash
adb -s <serial> shell wm density 472    # 2076 px / (472 / 160) = 704 dp
adb -s <serial> shell wm density reset
```

### Never the real-session AVD

`Nubecita_Social` holds a real signed-in session: the Play release, used to
check and post a release. Never install a bench build on it and never clear
its data.

## Install and launch

**Build once, install by serial.** A Gradle `install…` or `connected…` task
installs on every attached device, including Wear emulators and the
real-session AVD. Build the APK, then install it on one named device, after
checking which AVD that serial is:

```bash
./gradlew :app:assembleBenchDebug

serial=emulator-5562
case "$(adb -s "$serial" emu avd name | head -1 | tr -d '\r')" in
  Nubecita_Bench_*) ;;                    # a bench AVD: carry on
  *) echo "not a bench AVD, stopping"; exit 1 ;;
esac
adb -s "$serial" install -r app/build/outputs/apk/bench/debug/app-bench-debug.apk
adb -s "$serial" shell am start -a android.intent.action.MAIN \
  -c android.intent.category.LAUNCHER -n net.kikin.nubecita/.MainActivity
```

Serials are handed out in boot order, so the same serial is a different AVD
from one session to the next. Check the name before every install.

Instrumented tests follow the same rule. Build the test APK, install both APKs
by serial, and run the class with `am instrument`:

```bash
./gradlew :app:assembleBenchDebugAndroidTest
adb -s "$serial" install -r app/build/outputs/apk/androidTest/bench/debug/app-bench-debug-androidTest.apk
adb -s "$serial" shell am instrument -w -e class net.kikin.nubecita.shell.NavHostWidthTest \
  net.kikin.nubecita.test/net.kikin.nubecita.core.testing.android.HiltTestRunner
```

Things that look like failures and are not:

- **`lastUpdateTime` older than the APK.** An AVD that boots from a snapshot
  starts with the snapshot's clock. To confirm an install landed, compare the
  hash instead: `adb -s "$serial" shell md5sum "$(adb -s "$serial" shell pm path net.kikin.nubecita | sed 's/package://')"`
  against `md5 -q` of the local APK.
- **A black or missing screenshot on a foldable.** Foldables have two
  displays, and `screencap` needs to be told which:
  `adb -s "$serial" shell dumpsys SurfaceFlinger --display-id`, then
  `adb -s "$serial" exec-out screencap -d <id> -p > shot.png`. After a fold the
  outer display may show the lock screen: send `input keyevent KEYCODE_WAKEUP`
  and `wm dismiss-keyguard`.
- **A tooltip over the top of the app** on the Android 17 foldables ("Tap
  handle to access menu and display options"). It is the system's, shown once.

The AVDs run headless for scripted checks:
`emulator -avd <name> -no-window -no-audio -no-boot-anim`. The Desktop AVD
boots in about 11 seconds.

## Keyboard and mouse

Everything below was driven through `adb`, which is what the audit and the
journeys use. The three Canary-created AVDs have `hw.keyboard=yes` in their
`config.ini`, so a host keyboard typed into the emulator window (or Android
Studio's Running Devices pane) reaches the app as a hardware keyboard;
`Nubecita_Bench_Tablet` was created with `hw.keyboard=no`. Typing through the
emulator window was not checked for this page.

**Keyboard.** `input` sends key events with the keyboard source, which is what
switches Compose into keyboard input mode:

```bash
adb -s "$serial" shell input keyboard keyevent KEYCODE_TAB
adb -s "$serial" shell input keyboard keyevent KEYCODE_ENTER
adb -s "$serial" shell input keyboard keyevent KEYCODE_ESCAPE
adb -s "$serial" shell input keyboard keycombination KEYCODE_SHIFT_LEFT KEYCODE_ENTER
adb -s "$serial" shell input keyboard text "hello"
```

**Where focus is.** The accessibility tree marks the focused node. Dump it and
print the nodes with `focused="true"`; the app's node carries
`package="net.kikin.nubecita"` and its `bounds`:

```bash
adb -s "$serial" shell uiautomator dump /sdcard/u.xml
adb -s "$serial" shell cat /sdcard/u.xml | grep -o '<node[^>]*focused="true"[^>]*>'
```

**Mouse.** A primary click and the scroll wheel go through `input` with the
mouse source:

```bash
adb -s "$serial" shell input mouse tap 600 400
adb -s "$serial" shell input mouse scroll 600 400 --axis VSCROLL,-1
```

`input` has no secondary-button command. A right-click needs a virtual mouse
registered through `/system/bin/uinput`, which is present on the Desktop
image. The notes at the end of the audit section say how.

**Soft keyboard state.** `adb -s "$serial" shell dumpsys input_method | grep mInputShown`.

## Desktop windowing

After a cold boot `Nubecita_Bench_Desktop` waits at its profile picker, and
`am start` then runs the app full screen as the system user, with split screen
in place of windows. Check `adb shell am get-current-user`: at `0`, unlock the
screen and click "User", which has no password. From then on `am` and `pm`
need `--user 10`.

On `Nubecita_Bench_Desktop` the app opens in a freeform window with a caption
bar (app menu, minimize, maximize, close) above a taskbar. Its windowing mode
and bounds come from the task list:

```bash
adb -s "$serial" shell am stack list | grep nubecita
# taskId=1000010: net.kikin.nubecita/…MainActivity bounds=[403,180][2476,1476] …
```

Resize the window by task id (`1000010` here is an example; read yours from
the task list). The bounds are left, top, right, bottom in pixels (divide by
1.5 for dp at 240 dpi):

```bash
adb -s "$serial" shell am task resize 1000010 100 100 1300 1500   # 800 × 933 dp
adb -s "$serial" shell am task resize 1000010 100 100  700 1500   # 400 dp wide: Compact
```

Minimize, maximize and restore use the caption-bar buttons with
`input mouse tap`; read their positions from a screenshot, because they move
with the window.

On the foldables:

```bash
adb -s "$serial" emu fold
adb -s "$serial" emu unfold
```

Wait a few seconds after each and re-read the display ids before taking a
screenshot.

## Audit

Run on 2026-12-03 for `nubecita-3aa1.2`, on a bench build of the stack at
commit `50b3b01c9`: the 840dp dialog cutoff and the first version of the
focus-into-pane fix. Rows rechecked on a later build say so. One row per Play test ID: 12 for Tier 3, 11 for
Tier 2, from the Tier 3 and Tier 2 pages of the guidelines linked at the top of
this page, as they read on 2026-12-02. AVD names drop the `Nubecita_Bench_` prefix.

**Result: 9 pass, 3 n/a, 11 fail.** Each failing row has a bd child under
`nubecita-3aa1`. Play's tests say "each app screen"; these runs covered the
main surfaces (Home, a thread, Search, Notifications, Chats and a chat thread,
You, Settings, the composer, the media viewer, the video player), and each row
says what was not verified.

| Test ID | Tier | AVD | Result (pass/fail/n/a) | Evidence | bd fix child |
|---|---|---|---|---|---|
| `T-Config_Orientation` | 3 | Fold_1x1, Fold_4x3, Desktop | pass | Fills its window with no letterbox or compat mode: folded and unfolded in both rotations, split-screen from 280dp to 853dp, desktop freeform from 300dp to 1380dp, maximize, restore, minimize and restore from the taskbar. [fold 4x3 unfolded portrait](adaptive-testing/T-Config_Orientation-fold-4x3-unfolded-portrait.jpg), [fold 1x1 split 427dp](adaptive-testing/T-Config_Orientation-fold-1x1-split-427dp.jpg), [desktop maximized](adaptive-testing/T-Config_Orientation-desktop-maximized.jpg) | — |
| `T-Config_State` | 3 | Fold_1x1, Fold_4x3, Desktop | **fail** | Kept: feed, profile and search scroll, composer text (across dialog ↔ full-screen), unsubmitted search query, chat draft, playing video. Lost: (1) crash on unfold with Settings › Moderation › Content filters open, `NullPointerException at LookaheadDelegate.getAlignmentLinesOwner ← material3.InteractiveListItemMeasurePolicy.measure`; reproduced on `Nubecita_Bench_Fold` as well, and with a bench build of `main` (`06f434ada`), so it predates this stack; (2) Notifications scroll on rotation and on maximize → restore; (3) Settings scroll on fold, unfold, rotate and resize; (4) thread-pane scroll after 1380 → 560 → 1380dp. Not verified: exact video position (the clips loop), caret position. [composer text after unfold](adaptive-testing/T-Config_State-composer-text-after-unfold.jpg), [notifications before rotate](adaptive-testing/T-Config_State-notifications-before-rotate.jpg), [notifications after rotate](adaptive-testing/T-Config_State-notifications-after-rotate.jpg), [settings scroll lost 560dp](adaptive-testing/T-Config_State-settings-scroll-lost-560dp.jpg) | `nubecita-3aa1.5` (crash), `nubecita-3aa1.6` (scroll) |
| `T-Config_Combinations` | 3 | Fold_1x1, Fold_4x3 | **fail** | Composer text, profile scroll and a thread beside a list survive rotate → fold → unfold → rotate, fold → rotate → unfold, and split-screen combined with both. Fails only through the Content filters crash above. [profile and thread](adaptive-testing/T-Config_Combinations-profile-and-thread.jpg) | `nubecita-3aa1.5` |
| `T-Multi-Window_Functionality` | 3 | Fold_1x1, Fold_4x3 | pass | Tabs, opening a post, typing in the composer, the media viewer and scrolling all work in split-screen at 280, 417, 427, 575, 636 and 853dp. Layout problems at some of those widths are under T-Layout_Flow. [composer 427dp](adaptive-testing/T-Multi-Window_Functionality-composer-427dp.jpg) | — |
| `T-Multi-Window_Focus` | 3 | Fold_1x1, Fold_4x3 | pass | A video keeps playing after the other split-screen app takes focus (frame comparison). [video unfocused](adaptive-testing/T-Multi-Window_Focus-video-unfocused.jpg) | — |
| `T-Multi-Window_Resources` | 3 | — | n/a | The app never opens the camera or the microphone: the manifest requests neither `CAMERA` nor `RECORD_AUDIO`, and no camera or recorder API is used. Images and video come from the system photo picker. | — |
| `T-Camera_Preview` | 3 | — | n/a | No in-app camera (same check). | — |
| `T-Media_Projection` | 3 | — | n/a | No media projection API is used. | — |
| `T-Keyboard_Input` | 3 | Desktop | pass | Hardware-keyboard text lands in the composer, the Search field and the DM field, and each still accepts text afterwards. Not verified: disconnecting the keyboard (not possible on the emulator). [composer](adaptive-testing/T-Keyboard_Input-composer.jpg) | — |
| `T-Mouse_Trackpad_Basic` | 3 | Tablet | pass | Clicks on tabs, buttons, like, an overflow item, a checkbox, a radio and a drop-down; vertical and horizontal wheel; double-click selects a word and a button-held drag selects text. [drag select](adaptive-testing/T-Mouse_Trackpad_Basic-drag-select.jpg) | — |
| `T-Stylus_Basic` | 3 | Tablet | pass | Stylus taps and swipes switch tabs, open and like a post, scroll, open and close the composer. [thread liked](adaptive-testing/T-Stylus_Basic-thread-liked.jpg) | — |
| `T-Stylus_Text_Input` | 3 | Tablet | pass | With the AVD's stylus-handwriting setting on (`settings put secure stylus_handwriting_enabled 1`; it is off by default), stylus strokes in the composer are recognised as text and Gboard shows its handwriting toolbar, not the keyboard. Not verified: the Search field; WebView handwriting on ChromeOS (the app has no WebView text entry). [composer handwriting](adaptive-testing/T-Stylus_Text_Input-composer-handwriting.jpg) | — |
| `T-Layout_Flow` | 2 | Fold_1x1, Fold_4x3, Desktop, Tablet | **fail** | Adapts correctly at most widths: bottom bar and one pane below 600dp, rail and two panes above, dialogs from 840dp, full-screen routes below. Problems: two panes at 700–860dp leave a 250–290dp list pane (post action row loses its overflow button, Compose button covers text); composer toolbar wider than a 310dp window; Search tabs wrap mid-word at 280dp; a 1200 × 450dp window with a thread open shows no navigation at all. [desktop 700dp](adaptive-testing/T-Layout_Flow-desktop-700dp.jpg), [composer 310dp](adaptive-testing/T-Layout_Flow-composer-310dp.jpg), [desktop 1200x450 no nav](adaptive-testing/T-Layout_Flow-desktop-1200x450-no-nav.jpg) | `nubecita-3aa1.7` |
| `T-Touch_Targets` | 2 | Tablet | **fail** | No clickable node under 48dp in Search, Chats, a chat thread, Settings or the composer. Under: the feed card author line (38–40dp tall) and the thread reply author row (47.5dp). Covered at rest: about 45% of Edit profile, by the Compose button, on the You tab; on Home the same button sits over the bookmark, share and overflow controls of the bottom post until the list scrolls. [compose over edit profile](adaptive-testing/T-Touch_Targets-compose-over-edit-profile.jpg) | `nubecita-3aa1.8` |
| `T-Drawable_Focus` | 2 | Desktop | **fail** | Visible focus on the post card, its six action buttons, feed chips and rail items. None on hashtags and links inside post text, which are still Tab stops. Weak on the post header and the Translate chip. Not verified: avatar, Compose button, an image in a post. [hashtag no indication](adaptive-testing/T-Drawable_Focus-hashtag-no-indication.jpg), [card controls](adaptive-testing/T-Drawable_Focus-card-controls.jpg) | `nubecita-3aa1.8` |
| `T-Keyboard_Navigation` | 2 | Desktop (recheck: Fold_4x3, Tablet) | **fail** | Tab order is sensible on Home, Search, Chats and You, and Tab crosses rail, list and detail pane; arrow keys were only spot-checked. On the audited build, Enter on a post left focus on the feed list; that is fixed in `nubecita-5j0u` and rechecked on its build, 3/3 on Fold_4x3 and 3/3 on Tablet. Traps: Tab types a tab character in the DM field and cannot leave it; Tab sticks on the last page of the media viewer and never reaches close. Not verified: Notifications order, reaching the Compose button. [chat field tab](adaptive-testing/T-Keyboard_Navigation-chat-field-tab.jpg), [viewer tab trap](adaptive-testing/T-Keyboard_Navigation-viewer-tab-trap.jpg) | `nubecita-3aa1.9` |
| `T-Keyboard_Shortcuts` | 2 | Desktop | pass | Ctrl+A, C, X, V, Z and redo (Ctrl+Shift+Z and Ctrl+Y) work in the composer and the DM field. No capture kept; the tester checked each by the resulting field text. | — |
| `T-Keyboard_Media_Playback` | 2 | Desktop | **fail** | In the fullscreen player and on inline video, Space, play/pause, play, pause, K, Left, Right, rewind and fast-forward change nothing (baseline: playing frames differ, paused frames are identical). [play pause no effect](adaptive-testing/T-Keyboard_Media_Playback-play-pause-no-effect.jpg) | `nubecita-3aa1.10` |
| `T-Keyboard_Send` | 2 | Desktop | **fail** | Search submits on Enter. In a DM, Enter, Shift+Enter and Ctrl+Enter all insert a line break and nothing sends. [chat enter newline](adaptive-testing/T-Keyboard_Send-chat-enter-newline.jpg) | `nubecita-3aa1.11` |
| `T-Keyboard_Exit` | 2 | Desktop | **fail** | One level per press in the Settings dialog and its sub-screens, the language picker and an empty composer. Esc does nothing in Search with a query, the media viewer, the post overflow sheet and fullscreen video; in the composer with text it discards without the prompt that Back shows. [search esc](adaptive-testing/T-Keyboard_Exit-search-esc.jpg), [composer discards](adaptive-testing/T-Keyboard_Exit-composer-discards.jpg) | `nubecita-3aa1.12` |
| `T-Context_Menus` | 2 | Tablet | **fail** | Only the composer text field opens a menu on right-click. A post card, an image, a hashtag, an avatar and a chat row do their primary action; a DM bubble does nothing although it has a long-press menu. [post card](adaptive-testing/T-Context_Menus-post-card.jpg), [dm bubble](adaptive-testing/T-Context_Menus-dm-bubble.jpg) | `nubecita-3aa1.13` |
| `T-Content_Zoom` | 2 | Tablet | **fail** | Two-finger pinch zooms the media viewer in and out. The wheel with Ctrl held does nothing. [ctrl wheel](adaptive-testing/T-Content_Zoom-ctrl-wheel.jpg) | `nubecita-3aa1.14` |
| `T-Hover_States` | 2 | Tablet | pass | Rail items, feed chips, the Compose button, post cards and their six action buttons, avatars, author lines, the Translate chip, Search rows, chat rows and Settings rows all show a hover state; hashtags and the search field change the pointer icon. [home controls](adaptive-testing/T-Hover_States-home-controls.jpg) | — |

Found in passing, not a Play test: a video that has played to the end cannot be
reopened until the app restarts, and the player's close button did not respond
on the Desktop AVD (`nubecita-p9yj`).

### After the fixes

The audit table above is the record of what the audit found. This table is what
was rechecked on a device afterwards, against the fixed build; a row is "pass"
only for what the last column says was rechecked.

| Test ID | Fixed in | Result after the fixes | Rechecked by |
|---|---|---|---|
| `T-Config_State` | `nubecita-3aa1.5` (crash on unfold in Content filters), `nubecita-3aa1.6` (Settings scroll) | pass, with a note | Crash: instrumented `AdaptiveDialogSceneMoveTest` and a device pass on `Nubecita_Bench_Fold_4x3`. Settings: `config_combinations` on both new foldables and `desktop_keyboard_mouse` (the page stays scrolled to its end across fold, unfold, rotation, split screen and a resize across 840dp). Note: Notifications and the thread pane were found to lose no state; what the audit saw there is a lazy list re-fitting after the viewport grows at the end of a list, or after its top row gets shorter. No change was made for those two. A feed video frozen on returning to the foreground is `nubecita-m9eu` (predates this work). |
| `T-Config_Combinations` | `nubecita-3aa1.5` | pass, two reports open | `config_combinations` on both new foldables: composer text, feed position, open thread and Settings scroll survive split screen, rotation, fold and unfold; no crash. Open: `nubecita-m9eu`, `nubecita-kxgl`, and one unreproduced report of the selected feed changing in split screen (see "Journeys"). |
| `T-Layout_Flow` | `nubecita-3aa1.7` | pass | `desktop_keyboard_mouse` (composer and Settings across 600 ↔ 933dp with the top bar clear of the caption bar; six action buttons and an icon-only Compose button at 280dp) and device passes at 248–378dp list panes and a 300dp window. Limit: a 600–720dp window still shows two panes narrower than a phone (the two-pane threshold was not changed). Short wide windows rechecked after `nubecita-3aa1.16` switched them to the navigation rail: on `Nubecita_Bench_Desktop` at 1200 × 450 and 900 × 360dp with a thread open, the rail shows all five destinations (48dp each, the last one 40dp clear of the bottom at 360dp) and each one switches tabs; at 500 × 800dp the bottom bar is on a tab root and gone in a thread. `Nubecita_Bench_Phone` in landscape and `Nubecita_Bench_Fold` folded in landscape show the rail; the Fold in tabletop posture keeps the bottom bar, beside a thread too. |
| `T-Touch_Targets` | `nubecita-3aa1.8` | pass | `Nubecita_Bench_Tablet`: feed author line 50dp, thread reply row 48.5dp (accessibility bounds); the last post on Home and You scrolls 19–20dp clear of the Compose button. The Compose button still floats over list content while scrolling. |
| `T-Drawable_Focus` | `nubecita-3aa1.8` | pass | `desktop_keyboard_mouse`: card, avatar, author line, hashtag, Translate chip and the six action buttons all show focus. The conversation's send button, the media viewer's author row and caption and the video player's centre play / pause button, which the journey found without a ring, got one in a later commit (`fix(designsystem): show keyboard focus on the send button, viewer rows and the play button`), checked on `Nubecita_Bench_Desktop` by that change's own device pass, by screenshot fixtures and by module instrumented tests, not by re-running the journey. |
| `T-Keyboard_Input` | `nubecita-3aa1.16` | pass | The part the audit left unverified: connecting and disconnecting a hardware keyboard, on `Nubecita_Bench_Tablet` (API 37) with a virtual keyboard through `uinput`. The configuration went from no keys to QWERTY and back; the app's process and activity were not restarted (same pid and activity record), the feed stayed on the same post and a composer draft typed beforehand was still there. Older API levels were not available to test; the manifest now declares `keyboard\|navigation` in `configChanges`. |
| `T-Keyboard_Navigation` | `nubecita-5j0u`, `nubecita-3aa1.9` | pass | `desktop_keyboard_mouse`: Enter on a post moves focus into the detail pane; Tab leaves the message field for the send button; Tab reaches the media viewer's controls. |
| `T-Keyboard_Media_Playback` | `nubecita-3aa1.10` | pass | `desktop_keyboard_mouse`: Space and K toggle, Left / J and Right / L seek 10 s, M mutes, in the fullscreen player. Media keys work only while the app window has keyboard focus (no media session). Inline feed video is not covered. |
| `T-Keyboard_Send` | `nubecita-3aa1.11` | pass | `desktop_keyboard_mouse`: Enter sends, Shift+Enter adds a line. A held Enter sends once and its repeats type nothing (`nubecita-3aa1.16`; `input keyboard keyevent --longpress` on `Nubecita_Bench_Desktop`). Not checked: an Enter that confirms a CJK composition. |
| `T-Keyboard_Exit` | `nubecita-3aa1.12` | pass | `desktop_keyboard_mouse`: Esc clears and collapses search, closes the media viewer, the video player, a sheet, a dialog, and a thread, one level per press. |
| `T-Context_Menus` | `nubecita-3aa1.13` | pass | `desktop_keyboard_mouse`: a right-click on a post opens its overflow sheet without opening the thread; on a message bubble it opens the message menu. |
| `T-Content_Zoom` | `nubecita-3aa1.14` | pass | `desktop_keyboard_mouse`: Ctrl + wheel zooms in around the pointer and back out to the fitted size; a plain wheel does nothing. |

**Scroll performance.** The focus, hover, right-click and touch-target work added modifiers to every post card, so `FeedScrollBenchmark` was run before the stack landed, on a physical Samsung foldable (SM-F971U1, folded, cover display), with the bench `benchmarkRelease` build of the stack top and of `main` before the stack, alternating builds on 2026-12-03 (`CompilationMode.None`, 5 iterations, about 176 frames each):

| Build | `frameDurationCpuMs` P50 | P90 | P95 | P99 | `frameOverrunMs` P99 |
|---|---|---|---|---|---|
| Stack top, run 1 | 3.17 | 4.00 | 4.25 | 5.15 | -0.39 |
| `main`, run 1 | 3.24 | 3.99 | 4.23 | 5.29 | -0.14 |
| `main`, run 2 | 3.25 | 4.06 | 4.50 | 5.83 | -0.12 |
| Stack top, run 2 | 3.20 | 4.00 | 4.25 | 5.63 | 0.38 |

The two builds are within run-to-run noise of each other; the battery warmed from 22.8 to 24.6 °C over the four runs. With several devices attached, do not use the Gradle `connected…` task for this (it installs on every device): build `:app:assembleBenchBenchmarkRelease` and `:benchmark:assembleBenchmarkRelease` with `-PdebugSignedRelease=true`, install both APKs with `adb -s <serial> install -r`, and run `adb -s <serial> shell am instrument -w -e class net.kikin.nubecita.benchmark.FeedScrollBenchmark net.kikin.nubecita.benchmark/androidx.test.runner.AndroidJUnitRunner`.

### Re-run for the Tier 2 request

Run on 2026-12-22 for `nubecita-96l4.1.2`, on a bench debug build of `main`
at `5e807c955` (1.401.5), installed by serial: every Tier 3 and Tier 2 test
again, after the right-click menu at the pointer (#1436), the sign-in focus
(#1435) and the focus rings on the player, the Live card (#1438) and in
`onSurface` (#1439). `desktop_keyboard_mouse` was refreshed for those
surfaces first (106 actions; the Live card's Report ring and Tab staying inside the card were checked in the run and added as steps after review). AVD names drop the `Nubecita_Bench_` prefix.

**Result: 17 pass, 3 n/a, 3 fail**, from two bugs that both block the Tier 2 request
(`nubecita-96l4.1.3`).

| Test ID | Tier | AVD | Result | Evidence |
|---|---|---|---|---|
| `T-Config_Orientation` | 3 | Fold_1x1, Fold_4x3, Desktop | pass | No letterbox or compat mode (`areBoundsLetterboxed=false`, task bounds equal activity bounds): both foldables folded and unfolded in both rotations and in split at 280–681dp; the Desktop window at 280dp, 600dp, 940dp and maximized. |
| `T-Config_State` | 3 | Fold_1x1, Fold_4x3, Desktop | **fail** | **The selected feed is lost on entering split screen**: Discover switches to Following on both foldables, and leaving split lands on Following too (`nubecita-96l4.1.4`; this is the report the 2026-12-03 run could not reproduce). Kept: composer text, an open thread and its list position, Settings scrolled to its end, Notifications scroll across fold, unfold and rotation, the feed position and an open thread across Desktop resizes. |
| `T-Config_Combinations` | 3 | Fold_1x1, Fold_4x3 | **fail** | `config_combinations` stops at action 22 on both foldables (21 of 57), for the same feed switch. The remaining actions, run for information on Fold_1x1, all held. `nubecita-kxgl` was not seen. |
| `T-Multi-Window_Functionality` | 3 | Fold_1x1, Fold_4x3 | pass | In split at 574dp and 507dp: all five tabs, opening a post, typing in the composer, the media viewer, scrolling. |
| `T-Multi-Window_Focus` | 3 | Fold_1x1, Fold_4x3 | pass | A video keeps playing while Settings holds focus in the other half (frames 1.5 s apart differ; `mCurrentFocus` is the other app). |
| `T-Multi-Window_Resources` | 3 | — | n/a | Unchanged: no camera or microphone. |
| `T-Camera_Preview` | 3 | — | n/a | Unchanged: no in-app camera. |
| `T-Media_Projection` | 3 | — | n/a | Unchanged: not used. |
| `T-Keyboard_Input` | 3 | Desktop | pass | Hardware-keyboard text lands in the composer, the thread composer's second post, Search, the DM field and the sign-in handle field. |
| `T-Mouse_Trackpad_Basic` | 3 | Tablet | pass | Clicks on tabs, like, an overflow item, a radio, a switch, a checkbox and the Lists drop-down; vertical and horizontal wheel; double-click and drag select text. |
| `T-Stylus_Basic` | 3 | Tablet | pass | Stylus taps and swipes switch tabs, scroll, open and like a post, open and close the composer. |
| `T-Stylus_Text_Input` | 3 | Tablet | pass | Handwriting becomes text in the composer and in Search, with Gboard's stylus toolbar. The first stroke on the collapsed search bar only expands it. |
| `T-Layout_Flow` | 2 | Desktop, Fold_1x1, Fold_4x3 | pass | `desktop_keyboard_mouse` at 280, 600, 900 × 450 and 940dp; the right-click menu opens at the pointer and flips to stay inside the window near its edges. |
| `T-Touch_Targets` | 2 | Tablet | **fail** | On the You tab at rest, the Compose button covers the right third of Edit profile and part of the Media tab; `nubecita-3aa1.8` only made the end of the list scroll clear of it. Also on Search results the bookmark and share buttons are 47 × 48dp (`nubecita-96l4.1.5`). Home, a thread, Chats, a chat thread, Settings and the composer have no target under 48dp. |
| `T-Drawable_Focus` | 2 | Desktop | pass | `desktop_keyboard_mouse`: a ring at every stop on a post card, a filled highlight on a hashtag, rings on the send button, every media-viewer control including the author row and caption, every player control including the centre button, the seek bar and the action pill, the Live card's Watch now, Open profile and Report, and the sign-in button. |
| `T-Keyboard_Navigation` | 2 | Desktop | pass | Enter on a post moves focus into the detail pane; Tab leaves the message field and the thread composer's fields without typing a tab; Tab stays inside the Live card; the sign-in screen opens with the handle field focused. |
| `T-Keyboard_Shortcuts` | 2 | Desktop | pass | Ctrl+A, C, X, V, Z, Ctrl+Shift+Z and Ctrl+Y in the composer; Ctrl+A, X, V, Z and Y in the DM field (checked by the field text after each). |
| `T-Keyboard_Media_Playback` | 2 | Desktop | pass | Space and K toggle, Left / J and Right / L seek 10 s, M mutes in the fullscreen player (read from the control labels and the elapsed time). |
| `T-Keyboard_Send` | 2 | Desktop | pass | Enter sends, Shift+Enter adds a line. |
| `T-Keyboard_Exit` | 2 | Desktop | pass | Esc closes the thread, a hashtag, the message menu, the conversation, Search's query, the right-click menu, the overflow sheet, the media viewer, the player, the Live card, the save-draft dialog, the Drafts list, the composer (with the save-draft prompt when it has text), Settings and the sign-in screen, one level per press. |
| `T-Context_Menus` | 2 | Desktop, Tablet | pass | A right-click on a post opens its actions at the pointer without opening the thread, with the same items as the "…" button's sheet; on a message bubble it opens the message menu. |
| `T-Content_Zoom` | 2 | Desktop | pass | Ctrl + wheel zooms around the pointer and back to the fitted size and no further; a plain wheel changes nothing (identical frames). |
| `T-Hover_States` | 2 | Desktop, Tablet | pass | Post card, its action buttons, avatar, author line, rail items, chips, Compose, Translate chip, Search, chat and Settings rows. |

Found in passing, not failures of a Play test:

- After Ctrl+2 the search field does not take focus, so typing does nothing
  until the field is clicked. Tier 1's Keyboard_Navigation asks for the first
  field of a typing screen to hold focus; the composer, the DM thread and
  sign-in already do.
- On a 600dp window the Settings footer wraps to two lines and its second
  line sits just below the edge: the list keeps its offset instead of staying
  at its end. Settings rows are unaffected.
- On the Tablet the right-click menu opens upward from the pointer even with
  room below, and near the bottom edge sits 50–80dp above it; the filter-chip
  hover draws a grey fill with a lighter rectangle behind the label; the
  avatar's hover tint is square; Settings › Feed preferences radios and
  switches did not change state by mouse or touch on the bench build.
- LeakCanary once reported a `PostDetailViewModel` retained for half a second
  through Compose's accessibility `URLSpanCache` (a hashtag's click listener
  in a weak map not yet purged), not through app code.
- Space in the fullscreen player clicks the focused control when a control
  has keyboard focus (after Tab), as a button should; on the video alone it
  toggles playback.

### Re-run after the fixes

Run on 2026-12-22 for `nubecita-96l4.1.3`, after the three failures above and
the feed video freeze were fixed: the selected feed on entering split (#1442),
the Compose button and 47dp buttons (#1443), the video after a return to the
foreground (#1444), and the video through split screen and unfold (#1446).
Bench debug builds of `main` installed by serial; the foldable rows on `main`
at 1.401.7 with #1446 on top.

| Test ID | Tier | AVD | Result | Evidence |
|---|---|---|---|---|
| `T-Config_State` | 3 | Fold_1x1, Fold_4x3 | pass | Discover stays selected through split, rotation, fold, unfold and leaving split. Kept: composer text, an open thread and its position, the Following feed's position, Settings scrolled to its end. The feed video keeps playing through each change while it is on screen. |
| `T-Config_Combinations` | 3 | Fold_1x1, Fold_4x3 | pass | `config_combinations`: Fold_1x1 56 of 57, Fold_4x3 55 of 57, no crash, letterbox or state loss. The video plays after entering split, rotating in split, unfolding and leaving split (frames compared with no threshold). Not counted: action 27 on both, where the fold leaves the video fully off screen, and action 25 on the 4:3, where rotating in split leaves a quarter of it on screen and the feed rightly shows its poster (it plays a video only above 60% visible); #1446 rewords those checks. |
| `T-Touch_Targets` | 2 | Tablet | pass | On 1.401.6, no clickable under 48dp on Home, You at rest (the Compose button hides while it would cover Edit profile or the tabs), Chats, a chat thread, a thread, Search results, Settings and the composer. Only nodes clipped by a screen edge measure less. |

The feed video freeze (`nubecita-m9eu`) had three causes, each found by this
journey. Going to the background paused the shared player and the bound card
was never played again (#1444). Each feed page has its own video coordinator
over the one shared player, and a resize composes the inactive page, whose
unbind paused the visible page's video (#1446). And the feed picked its video
only when a scroll ended, so a card the unfold brought back stayed on its
poster (#1446). A plain return to the foreground, the most common case, was
covered by a device test and a control run on 1.401.6 before the journey found
the other two; the journey with a logging build (tag `M9EU`) is what showed
them.

The profile listing images (`foldableScreenshots/store/08_10x16_profile.jpg`
and `tenInchScreenshots/08_profile_framed.jpg` in three languages) showed the
Compose button over Edit profile and were taken again on 1.401.7.

### The Tier 2 badge request

The request is a Google Form, linked from the
[adaptive app quality overview](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality).
Google tests the version live on the production track, and its review takes
four to six weeks; status updates go to the Play Console account's email.
Before submitting: a version with #1446 (the first release after 1.401.8) is in
production, and Play Console › App content › App access lists working
sign-in details for the reviewers.

Answers, as drafted on 2026-12-22:

| Question | Answer |
|---|---|
| Published on Google Play | Yes |
| App access | Login required: test credentials in Play Console under App access. (Logged-out browsing of Discover also works without them.) |
| Self-certified tier | Tier 2, Adaptive optimized |
| Package | `net.kikin.nubecita` |
| Primary UI framework | Jetpack Compose |
| Target form factors | Foldables, Tablets, Googlebooks |
| Testing devices and emulators | Pixel Fold (physical, tabletop posture); emulators `Nubecita_Bench_Fold_1x1` (1:1 inner display), `Nubecita_Bench_Fold_4x3` (4:3 inner, 10:16 outer), `Nubecita_Bench_Fold` (Pixel 10 Pro Fold), `Nubecita_Bench_Tablet` (Medium Tablet, 1280 × 800dp), `Nubecita_Bench_Desktop` (desktop windowing, hardware keyboard and mouse); API 37 |
| Core user journeys | Read the Following and Discover feeds; open a thread in the detail pane; like, repost, reply and quote; write and post a post or a thread; search posts and people; read and send direct messages; notifications; profiles; the media viewer and the video player |

Tier 3 grid:

| Item | Answer | Evidence (Test IDs above) |
|---|---|---|
| Display compatibility | Implemented | `T-Config_Orientation` |
| State and layout continuity | Implemented | `T-Config_State`, `T-Config_Combinations`, `T-Multi-Window_*` |
| Camera and screenshare continuity | Not applicable | No camera, microphone or media projection |
| Hardware keyboard connection | Implemented | `T-Keyboard_Input` |
| Basic mouse and trackpad input | Implemented | `T-Mouse_Trackpad_Basic` |
| Basic stylus input | Implemented | `T-Stylus_Basic`, `T-Stylus_Text_Input` |

Tier 2 grid:

| Item | Answer | Evidence |
|---|---|---|
| Window size class adaptation | Implemented | `T-Layout_Flow`, `T-Touch_Targets` |
| Canonical multi-pane | Implemented | List-detail on the feed, profile, notifications, chats and search (with a second pane); dialogs from 840dp |
| Keyboard focus and traversal | Implemented | `T-Drawable_Focus`, `T-Keyboard_Navigation` |
| Action shortcuts and key navigation | Implemented | `T-Keyboard_Shortcuts`, `T-Keyboard_Send`, `T-Keyboard_Exit`, `T-Keyboard_Media_Playback` |
| Mouse and trackpad precision | Implemented | `T-Hover_States`, `T-Context_Menus`, `T-Content_Zoom` |

Listing images: the foldable set in `foldableScreenshots/store/` (1:1 and 4:3
unfolded, 10:16 folded outer) and the tablet set in `tenInchScreenshots/`.

### Picture-in-picture matrix

`nubecita-96l4.2.3`, 2026-12-23, bench build. Covers `T-Foldables_PiP`, `T-Foldables_Multitasking_Scenarios` (PiP) and `T-Multitasking_PiP`. PiP is free for every account (since #949) and is entered from the fullscreen player's "Play in a floating window" button; the video is the Lena Hofer post in Discover (a 15-second clip, which plays once). "Plays" means the PiP window's pixels change over 2 seconds with its controls hidden; the PiP action is read from the system log (`WindowManagerShell: PIP remote actions=[Pause]`), which is more reliable than a screenshot of the controls.

| Case | Device | Result |
|---|---|---|
| Folded, portrait: enter, play, pause, expand back to the player | `Nubecita_Bench_Fold` | pass |
| Folded, landscape: enter | `Nubecita_Bench_Fold` | **failed, fixed**: the mute and pop-out buttons sat under the seek bar, so tapping pop-out seeked the video. Now pass |
| Unfolded, both orientations: enter, play, pause | `Nubecita_Bench_Fold` | pass |
| Fold and unfold while in PiP, playing | `Nubecita_Bench_Fold` | pass: PiP moves screens and keeps playing |
| Enter from split screen (beside Settings) | `Nubecita_Bench_Fold`, unfolded | pass: Settings takes the screen, the video plays in PiP |
| Resize: double-tap between the small and large PiP sizes, playing | `Nubecita_Bench_Fold` | pass at both sizes |
| Play pressed on a finished clip, in PiP or in the player | all | **failed, fixed**: the icon switched to Pause and the frame stayed frozen. Now restarts from the beginning |
| Enter from a desktop window, play, pause, expand back | `Nubecita_Bench_Desktop` | pass: returns to the same freeform window and bounds |
| Short desktop windows (533, 400 and 300dp tall) | `Nubecita_Bench_Desktop` | pass: mute and pop-out stay clear of the seek bar; at 300dp they move beside the transport |
| Tabletop, after the layout fix | `Nubecita_Bench_Fold` | unchanged: the controls stay in a column below the hinge |

The fixes: `SharedVideoPlayer.play()` seeks to the start in `STATE_ENDED`; the player chrome stacks its bands below 520dp of height (`OVERLAY_MIN_HEIGHT` in `VideoPlayerGrid.kt`), and its transport cluster puts mute and pop-out beside the transport when the column does not fit (`TransportCluster` in `VideoPlayerChrome.kt`). Both choices are made while measuring, so a rotation or resize never recreates the player. The `ready-popout-short-landscape` screenshot fixture (880 × 330dp) pins the single row; with the old layout it shows mute and pop-out on the seek bar.

The end of a clip (`nubecita-96l4.2.7`): once a fullscreen clip has ended, ExoPlayer draws nothing onto a new surface, so a fold round trip in PiP, a PiP resize or expanding back showed black. A finished clip now shows its cover over the surface, the play / pause button becomes Replay (Material Symbols `replay`, U+E042, not the skip-back `replay_10` beside it), the controls stay up, and the PiP window's action becomes Replay (`ic_pip_replay`, traced from the same glyph). Rechecked on `Nubecita_Bench_Fold`: the cover and Replay show in the player, in PiP, after unfolding in PiP, after resizing PiP and after expanding back; Replay plays from the start in the player and in PiP; skipping back from the end leaves the ended state.

### What the audit needed that the sections above do not cover

- **Use an AVD that reports a hardware keyboard for keyboard rows.**
  `Nubecita_Bench_Tablet` was created with `hw.keyboard=no`. Key events from
  `adb` still arrive, but the app's keyboard-focus handling is off, so focus
  behaves differently from a device with a keyboard attached. Use the Desktop
  AVD or the two Canary foldables.
- **Check Back on API 35 or older too.** From API 36 the system hands Back to
  the back dispatcher; before that it is a key event, and Compose consumes its
  key-down as a focus exit whenever something inside a keyboard focus anchor
  holds focus. `EscapeKeyGoesBack` delivers the press from the key-up instead.
  Every bench AVD here is newer, so this path needs its own emulator: an
  API 35 image with `hw.keyboard=yes` in `config.ini`. Without the keyboard
  the app takes no keyboard focus and Back works either way, which is how the
  dead Back on the vertical video feed reached the nightly emulator and no
  local one (`nubecita-7jgw`).
- **`input keyboard text` stops at the first space.** Send
  `KEYCODE_SPACE` between words.
- **Split-screen.** Launch a second app (Settings works), then
  `adb -s "$serial" shell wm shell splitscreen moveToSideStage <taskId> 1`.
  Drag the divider with `input swipe`; leave with
  `wm shell splitscreen exitSplitScreen <taskId>`. `wm shell help` lists the
  commands.
- **Rotation.** `settings put system accelerometer_rotation 0`, then
  `settings put system user_rotation <0-3>`. On a square inner display
  rotation changes nothing, so use the 4:3 foldable for rotation rows.
- **Real pointer: hover, right-click, Ctrl + wheel, pinch.** `input mouse`
  has no secondary button and no hover. Register a virtual USB mouse through
  `/system/bin/uinput` (a JSON `register` command with `EV_KEY`
  `BTN_LEFT`/`BTN_RIGHT` and `EV_REL` `REL_X`/`REL_Y`/`REL_WHEEL`, then
  `inject` commands). Drive the pointer into a corner and step to the target,
  and read its real position back from the `hoveringPointers` line in
  `dumpsys input` to correct drift; an open-loop script lands 40–100 px off
  when the host is busy. One pixel is about 0.65 mouse counts at 240 dpi (the
  Desktop AVD) and 0.49 at 320 dpi (the Tablet): calibrate by moving 400 counts
  from the corner and reading where the pointer is. For Ctrl + wheel, register a second uinput device that holds `KEY_LEFTCTRL`
  around the wheel events. The device, and any hover state, lasts only while
  the `uinput` process runs. A minimal right-click, one JSON command per line
  on the tool's standard input:

  ```bash
  adb -s "$serial" shell uinput - <<'EOF'
  {"id":1,"command":"register","name":"Audit Mouse","vid":6353,"pid":20193,"bus":"usb","configuration":[{"type":"UI_SET_EVBIT","data":["EV_KEY","EV_REL"]},{"type":"UI_SET_KEYBIT","data":["BTN_LEFT","BTN_RIGHT"]},{"type":"UI_SET_RELBIT","data":["REL_X","REL_Y","REL_WHEEL"]}]}
  {"id":1,"command":"delay","duration":1500}
  {"id":1,"command":"inject","events":["EV_REL","REL_X",-4000,"EV_REL","REL_Y",-4000,"EV_SYN","SYN_REPORT",0]}
  {"id":1,"command":"delay","duration":200}
  {"id":1,"command":"inject","events":["EV_REL","REL_X",4,"EV_REL","REL_Y",4,"EV_SYN","SYN_REPORT",0]}
  {"id":1,"command":"delay","duration":12}
  {"id":1,"command":"inject","events":["EV_KEY","BTN_RIGHT",1,"EV_SYN","SYN_REPORT",0]}
  {"id":1,"command":"delay","duration":60}
  {"id":1,"command":"inject","events":["EV_KEY","BTN_RIGHT",0,"EV_SYN","SYN_REPORT",0]}
  {"id":1,"command":"delay","duration":2500}
  EOF
  ```

  Repeat the small `REL_X` / `REL_Y` step (4 counts every 12 ms) until the
  pointer is on the target: small steps avoid pointer acceleration.
- **Desktop caption buttons** move with the window; read them from a
  screenshot. The task id changes after every relaunch, and
  `am task resize` with a stale id fails silently.
- **Video.** Player controls hide after about 3 seconds and the bench clips
  are 15 seconds long. Judge playback by comparing two screenshots taken
  1.5 seconds apart, with the key press and both captures in one script.
- **System prompts.** The notification-permission prompt covers the first
  signed-in start after an install or a `pm clear` on Android 13+. Avoid it with
  `adb -s "$serial" shell pm grant net.kikin.nubecita android.permission.POST_NOTIFICATIONS`.
  LeakCanary notifications appear during long runs and take focus.

### Several windows

`nubecita-96l4.2.4`, 2026-12-30, bench build. Covers `T-Foldables_Multi-Instance` and, on the Desktop AVD, `T-Multi-Instance`. "Open in new window" is in the overflow menu of posts and profiles. A video "plays" when two screenshots a second apart differ.

| Case | Device | Result |
|---|---|---|
| Menu row: there unfolded and in XR Home Space, not on a phone, not in Full Space | `Nubecita_Bench_Fold`, `_Phone`, `_XR` | pass |
| A post and a profile open in a second window beside the first, which keeps its place | `Nubecita_Bench_Fold` | pass |
| Back in the second window: its own Home feed, then it closes | `Nubecita_Bench_Fold` | pass |
| Fold, half-open and unfold with two windows: one above the other on the outer display, side by side again, both on the same screens | `Nubecita_Bench_Fold` | pass |
| In Home Space the second window is a freeform task of its own. The emulator puts it at the same place as the first, so it covers it until moved | `Nubecita_Bench_XR` | opens; where it lands on glasses not seen |
| Process death and an app update (`install -r`): both windows come back on their screens | `Nubecita_Bench_Fold` (Android 37.0) | pass; on 37.2 an update closes both, see "Android 37.2" |
| Feed videos play only in the window used last; a full-screen or floating video in one window holds the other's feed videos back; Play takes the player over at the same position | `Nubecita_Bench_Fold` | pass |
| Picture-in-picture from the second window: the main window fills the screen, the video goes on | `Nubecita_Bench_Fold` (Android 37.0) | pass; on 37.2 the home screen shows instead, see "Android 37.2" |
| Sign-in from the second window happens in the main one, and both are signed in; signing out empties both | `Nubecita_Bench_Fold` | pass |
| A share, a notification's link and a bsky.app link go to the main window; an open composer in the second stays | `Nubecita_Bench_Fold` | pass |
| A post, a profile and a photo each open in a freeform window of their own, three windows at once; they keep their screens when resized (353 to 1920dp wide) and maximized, and the X closes only its own | `Nubecita_Bench_Desktop` | pass |
| Back at a window's Home feed | `Nubecita_Bench_Desktop` | nothing happens, in the main window too and in Google Photos: the desktop leaves closing to the X |
| Feed video, two full-screen players and picture-in-picture across two windows: one plays at a time | `Nubecita_Bench_Desktop` | pass |
| A bsky.app link with the main window minimized or closed: it comes back with the profile, and the other windows stay | `Nubecita_Bench_Desktop` | pass |
| Sign out in the second window, then Like there with the main one minimized: sign-in opens in the main window, and both are signed in | `Nubecita_Bench_Desktop` | pass |

#### Android 37.2

The 4:3 foldable (`Nubecita_Bench_Fold_4x3`) runs Android 37.2, where the system does more with an app's windows than on 37.0. The cases for `Nubecita_Bench_Fold` above and below, without the share and the notification, were run there again on 2026-12-31 on 1.409.0, half-open too, and passed except for these:

- **Two windows in Recents came back as one** (`nubecita-96l4.5`). The system restores a pair of one app only if its left activity declares `PROPERTY_SUPPORTS_MULTI_INSTANCE_SYSTEM_UI`. Declared for the application since; the pair comes back with the main window on the left, on the right, and with two extra windows.
- **Picture-in-picture from split screen** shows the home screen, not the other window. The same with Settings beside the app, so it is the system's.
- **An app update** closes the app's windows ("killDueToPackageUpdate"), and it starts on Home.

The declaration also gives windows on `Nubecita_Bench_Desktop` a "New Window" row in the menu at their title. It starts `MainActivity` again, which opens an extra window on Home:

| "New Window" pressed | Result |
|---|---|
| In the main window, also maximized, and in an extra one | pass: a third window opens in front and the others stay where they were. The system moves the main window to start it; `MainActivity` puts it back |
| In an extra window with the main one minimized | the new window opens in front, but the main one comes back too, behind it, at the extra window's place |
| In an extra window with the main one closed | pass: the main window opens |

Not checked: the menu of the app's icon in the taskbar, and XR.

LeakCanary reported one closed profile's ViewModel still in memory in the main window. What holds it is Compose's accessibility delegate (`currentSemanticsNodes`), not the app. Five profiles opened and closed on the phone left none, so it doesn't happen every time; what sets it off is not known. On the Desktop AVD the same delegate held a closed photo viewer's ViewModel, and one of a signed-out feed through its cache of link spans. It keeps these only while an accessibility service, or a script, reads the screen.

### Links and attachments in a window

`nubecita-96l4.2.5`, 2026-12-30, bench build. Covers `T-Foldables_Attachments` and, on the Desktop AVD, `T-Multitasking_Attachments`. `T-Multitasking_Split-Screen` still has to run there with two windows snapped side by side. The conversation with Alice Chen in the bench build has a message with a link and a shared post with photos.

| Case | Device | Result |
|---|---|---|
| Link with the app on the whole screen: a browser tab over the app, Back returns | `Nubecita_Bench_Fold` folded and unfolded, `_Phone` | pass |
| Link in split screen: the page opens on the other side and the conversation stays; Back brings back what was there | `Nubecita_Bench_Fold` unfolded in portrait; folded in portrait and landscape | pass |
| Shared post from the message menu, in a window beside the conversation | `Nubecita_Bench_Fold` folded and unfolded | pass |
| Photo from the viewer to a window of its own: opens on the same photo, and the first window goes back to the post | `Nubecita_Bench_Fold`, `_XR` in Home Space | pass |
| The photo window after rotating the device and after an app update (`install -r`) | `Nubecita_Bench_Fold` | pass, still on the second photo |
| Back in the photo window: its own Home feed, then it closes | `Nubecita_Bench_Fold` | pass |
| Neither the menu row nor the viewer's button on a phone | `Nubecita_Bench_Phone` | pass |
| Link in Home Space: a window of its own, which the emulator puts at the same place as the app | `Nubecita_Bench_XR` | opens; where it lands on glasses not seen |
| Link in Full Space: stays in the app's space, Back returns to the panels | `Nubecita_Bench_XR` | pass, after a fix: a window of its own had taken the wearer out of Full Space |
| Link in a message: the browser opens in a window of its own and the conversation stays | `Nubecita_Bench_Desktop` | pass; the page itself not seen, Chrome stops at its first-run screen |
| Shared post from the message menu, then its photo, each in a window of its own | `Nubecita_Bench_Desktop` | pass |

## Journeys

The journeys are plain-language test scripts in `app/src/journeysTest/`, one
`.journey.xml` file each. They were run by hand on the bench AVDs on
2026-12-03 for `nubecita-3aa1.3`, on a bench build of the stack top, installed by
serial. AVD names drop the `Nubecita_Bench_` prefix.

| Journey | AVD | Result | Notes |
|---|---|---|---|
| `tab_state_retention` | Fold_1x1, unfolded | pass, 30 of 30 actions | |
| `tab_state_retention` | Fold_4x3, unfolded | pass, 31 of 31 | |
| `pane_boundary_state_retention` | Fold_1x1 | pass, except the last check | The last check ("the Home feed keeps loading older posts") cannot be answered on the bench build: the bench timeline is a single page. A control run without a fold ends on the same post. |
| `pane_boundary_state_retention` | Fold_4x3 | pass, same exception | About 25 further swipes showed new posts after the fold and unfold, then the fixture's own end. |
| `search_second_pane` | Fold_1x1 | pass, 33 of 33 | |
| `search_second_pane` | Fold_4x3 | pass, 35 of 35 | |
| `video_player_tabletop` | Fold | pass, 19 of 19 | Tabletop with `adb emu posture 2` (half-open), flat again with `emu posture 3`. |
| folded phone-shaped video check (no journey file) | Fold, folded | pass, 9 of 9 | Play / pause, skips, rotation, close button, Back, the vertical video feed. |
| `desktop_keyboard_mouse` | Desktop | pass, every check | Observations below. |
| `desktop_keyboard_mouse` (refreshed, 106 actions), 2026-12-22 | Desktop | pass, every check | On `5e807c955`; see "Re-run for the Tier 2 request". |
| `config_combinations`, 2026-12-22 | Fold_1x1, Fold_4x3 | **fail** at action 22 on both (21 of 57) | The selected feed switches to Following on entering split (`nubecita-96l4.1.4`). |
| `config_combinations` | Fold_1x1 | pass, except one check | A playing feed video froze when the app entered split screen and stayed frozen until the first touch (`nubecita-m9eu`; the same happens on `main` when the app returns from the background, so it predates this work). |
| `config_combinations` | Fold_4x3 | pass for the composer text, the thread, and Settings; two reports open | See below. |
| `foldable_postures`, 2026-12-30 | Fold_4x3 (book), Fold (tabletop) | pass, checked step by step while building it (`nubecita-96l4.2.6`, `nubecita-96l4.2.2`) | Panes split at the fold; dialogs, sheets, pickers, menus and the sign-in card stay on one side. A sheet with a text field may cross the fold in tabletop, because the keyboard covers the flat half. Not seen: onboarding and the paywall. |
| `multi_window`, 2026-12-30 | Fold, Phone, XR, Desktop | pass, checked step by step while building it (`nubecita-96l4.2.4`, `nubecita-96l4.2.5`) | See "Several windows" and "Links and attachments in a window". |

Open reports from `config_combinations` on Fold_4x3:

- With the keyboard open in the composer, then split screen, rotation and a fold
  (an app window of about 379 × 480 dp), the composer's toolbar was drawn over
  the text field with no keyboard on screen; unfolding restored it. A composer
  opened fresh in that same window lays out correctly. Filed as `nubecita-kxgl`.
- The tester saw the selected Discover feed switch back to Following when the app
  entered split screen, and again on rotation and fold while in split screen.
  Four attempts to reproduce it afterwards all kept Discover selected; it was
  reproduced on 2026-12-22 on both foldables and is `nubecita-96l4.1.4` (see
  "Re-run for the Tier 2 request").

Observations from `desktop_keyboard_mouse` (not failures of the journey):

- The filled send button in a conversation shows no visible ring when it holds
  keyboard focus.
- In the media viewer, the Tab stops on the author row and on the caption show
  no focus indicator.
- In the fullscreen video player, the large centre play / pause button shows no
  ring when focused; the other controls do.
- (The three above were fixed later in the stack; see `T-Drawable_Focus` under
  "After the fixes" for how that was checked.)
- After the journey's sequence of resizes the Home list pane is wider than at
  the start (the divider settles on the narrower band's position when a window
  passes through 600–1200dp).

A phone in landscape was checked on `Nubecita_Bench_Phone` (952 × 427 dp) after
`nubecita-3aa1.16`: the navigation rail is on the leading side with its five
destinations and no bottom bar, on the Home feed and with a thread open beside
the feed; with the soft keyboard up in a conversation the message field sits
directly on the keyboard; rotating portrait → landscape → portrait keeps the
feed on the same post and the open thread, and portrait shows the bottom bar on
a tab root.

Existing issues met during the runs, not caused by this work: `nubecita-khe8`
(the fullscreen player torn down about 30 s after opening; seen four times by
one tester on the folded Fold, not reproduced in three scripted runs on the same
build) and `nubecita-p9yj` (a clip at its very end shows a play icon that does
nothing until a seek back; the player's close button ignored taps twice).

### Device facts for future testers

- Fold_1x1: folded is 1053 × 1872 px (9:16). The inner display is square, so
  rotating while unfolded changes nothing visible.
- Fold_4x3: unfolded at rotation 0 is landscape, 1024 × 768 dp. Folded is
  1260 × 2016 px = 480 × 768 dp (10:16); folded and rotated to landscape it is
  768 × 480 dp and shows two panes.
- Split screen: launch Settings (`am start -a android.settings.SETTINGS`), then
  `wm shell splitscreen moveToSideStage <taskId> 1` with the app's task id from
  `am stack list`; leave with `wm shell splitscreen exitSplitScreen <taskId>`.
- Rotation also works as `cmd window user-rotation lock <0|1>` and
  `cmd window user-rotation free`.
- The composer and the message field capitalise the first letter, so
  `input keyboard text "two words"` typed as "two" and "words" shows "Two words".
- Keyboard focus on a hashtag or link inside post text does not show up as a
  focused node in `uiautomator dump`; judge it from a full-resolution crop.
- A feed video shows only its total length ("0:15"), not elapsed time; judge
  playing by two frames about a second apart.

## Store screenshots

Play store screenshots for the form factors the Play Developer API has no image
type for (foldables, Chromebook / desktop, Android XR), taken from the bench
build: three foldable sets for `nubecita-3aa1.4`, the Desktop and XR sets for
`nubecita-3aa1.15`.

**What Play asks for.** From Play Console Help,
[Add preview assets to showcase your app](https://support.google.com/googleplay/android-developer/answer/9866151),
read on 2026-12-03:

- Foldables: "Upload between 3 and 8 foldable screenshots (PNG or JPEG, up to
  8 MB each, with each side between 960 px and 3,840 px)" "to show that your
  app uses the inner and outer screens without stretching or black bars".
  "Include at least one screenshot for the 1:1 unfolded square inner screen
  aspect ratio" and, for apps, "at least one landscape screenshot for the 4:3
  unfolded wide inner screen aspect ratio and at least one portrait screenshot
  for the 10:16 folded outer screen aspect ratio"; optionally "up to 5
  additional foldable screenshots using 4:3, 3:4, 16:10, 10:16, 1:1, 16:9, or
  9:16 aspect ratios". The folded outer screen of a 1:1 foldable has the phone
  ratio, and Play uses the phone screenshots there.
- Large screens (Chromebook and tablets): "you can add a minimum of 4
  screenshots", "between 1,080 and 7,680px". "Use a 16:9 aspect ratio for
  landscape and a 9:16 aspect ratio for portrait". "Exclude additional text
  that is not part of your core app experience, as this can get cut off".
- Android XR: "you must upload between 4 and 8 screenshots", "PNG or JPEG, up
  to 8 MB each, 8:5 aspect ratio", "Recommended image resolution: 3840x2400
  (minimum 1920x1200)". **Play Console does not accept that.** Its upload
  form says "Upload 4-8 screenshots. Screenshots must be PNG or JPEG, up to
  15 MB each, 16:9 or 9:16 aspect ratio, with each side between 720 px and
  7,680 px", and it refused the 8:5 set on 2026-12-11. The XR set follows the
  form: 16:9.
- Phones: "Upload between 2 and 8 phone screenshots (PNG or JPEG, up to 8 MB
  each, with each side between 320 px and 3,840 px)". "For standard phone and
  tablet screenshots, the maximum dimension can't be more than 2.3 times as
  long as the minimum dimension".

At most 8 screenshots per device type. The committed tablet set
(`tenInchScreenshots`, 2560 × 1440, no caption) follows the large-screen
guidance, and the committed phone set (1080 × 1920, 9:16) meets the phone
limits; both are described in `docs/screenshots.md`.

**No upload lane.** The Play Developer API's `AppImageType` has no foldable
type (nor Chromebook or Android XR): `phoneScreenshots`,
`sevenInchScreenshots`, `tenInchScreenshots`, `tvScreenshots`,
`wearScreenshots`, `icon`, `featureGraphic`, `tvBanner`
([AppImageType](https://developers.google.com/android-publisher/api-ref/rest/v3/AppImageType),
read on 2026-12-03). fastlane `supply` 2.242.0, the version `Gemfile.lock`
pins, has the same five screenshot types in `SCREENSHOT_TYPES`. These images
are uploaded by hand.

### The store sets

All three are captured in en-US only and carry no caption; Play shows the
default language's images for es-419 and pt-BR. They come from the bench
build's `marketing` scenario. The foldable and desktop sets show the same
eight screens as the phone set (`docs/screenshots.md`, "The storyboard"). The
XR set shows the Full Space workspace: it has no thread or two-pane screen,
since every screen there has two panels, and adds a photo floating by itself
and the composer.

| Section | Folder (under `fastlane/metadata/android/en-US/images/`) | Images |
|---|---|---|
| Foldables | `foldableScreenshots/store/` | 8 raw captures: `01_1x1_feed`, `02_1x1_chat`, `03_1x1_video` (2106 × 2106, 1:1), `04_4x3_feed`, `05_4x3_explore`, `06_4x3_thread` (2688 × 2016, 4:3), `07_10x16_feed`, `08_10x16_profile` (1260 × 2016, 10:16) |
| Large screens | `desktopScreenshots/` | 8 screens, 2848 × 1602 (16:9), unframed |
| Android XR | `xrScreenshots/` | 8 screens, 2400 × 1350 (16:9), unframed: `01_feed`, `02_translate`, `03_video`, `06_chat`, `07_explore`, `08_profile`, `09_photos`, `10_composer` |

Every store image (these three folders' top level) is a JPEG, no alpha, at
the highest quality from 100 down to 70 that fits under 500 KB, the
repository's pre-commit limit; the lane fails if one cannot fit, or if a crop
does not come out at the set's store size (ImageMagick clamps a crop that runs
off the capture without a word). The raw captures stay PNG under `raw/` (and
in the foldable per-shape folders).

**Foldables.** The framed foldable images (backdrop and caption,
2400 × 2780, 2560 × 2390 and 1560 × 2660) do not have the foldable ratios, so
they are marketing images, not the store set. The raw captures do have them,
and Play takes one list of 3 to 8 for all shapes, so the store set is a
selection of them (`FOLDABLE_STORE_SELECTION` in the Fastfile), copied to
`foldableScreenshots/store/` without a device:

```bash
bundle exec fastlane android foldable_store_selection
```

**Desktop (Large screens).** `Nubecita_Bench_Desktop`, the app's window
maximized. After a cold boot the image waits at its sign-in screen as user 0,
where an app opens full screen with no window to maximize; the lane stops
there and says so. Start the desktop session first, then wait for its taskbar:

```bash
adb -s <serial> shell am switch-user 10   # the other user in `pm list users`
```

The lane launches the app, reads its window from `am stack list`,
toggles maximize with Meta+= when the window is not already
2880 × 1680 at (0, 36) (the system keeps the maximized state for the
package's next launches, the journey's included, and across screengrab's
reinstall), hides the emulator's mouse pointer with a touch from the emulator
console (`emu event mouse … 0 1`; an `input tap` does not hide it), and
afterwards restores the window it found (`am task resize`). Captures are the
whole display, 2880 × 1800, which is the same size whatever the window does,
so the lane also passes `expectWindowBounds=0,36,2880,1716` to the journey:
before each capture the resumed activity's window must have exactly those
bounds, else that screen fails ("the app's window is …, not …; not capturing
it") and the lane names it as missing. Checked on 2026-12-03: with the window
at its default size the feed test failed with that message; maximized, the
feed and post-detail tests passed. The store crop, `2848x1602+16+111`, is the
largest 16:9 box inside the app's content: it drops the status bar, the
window's 72 px caption bar and the taskbar, 16 px at each side and 3 px at the
top and bottom of the app.

The desktop image runs apps as user 10, and screengrab pulls only from user
0's paths, so the capture lane copies the journey's captures out of user 10's
app data with `run-as --user`.

**XR.** `Nubecita_Bench_XR`, Full Space: with the `xrFullSpace` instrumentation
argument, `MarketingScreenshotJourney` requests Full Space for each launch
through a Jetpack XR `Session`. It presses and scrolls through accessibility
actions: the list, the navigation, the video's side panes and the controls are
windows of their own, and injected touches reach only the main panel. Captures
are 2558 × 2558 (the environment with the panels in it); the store crop,
`2400x1350+90+832`, is one 16:9 box around the row of panels and what floats
below it, for every screen.

From where the app opens, the row is too close to fit in that box, so the
journey steps back before each capture and returns after it (`XrEmulatorHead`:
0.35 m, 1.15 m for the photo). A launch puts the panels in front of the head
wherever it is, so stepping back before the launch changes nothing. Only the
emulator's gRPC control port can move the head. Start the emulator with it,
or the lane stops and says so:

```bash
emulator -avd Nubecita_Bench_XR -grpc 8554 -grpc-use-token
```

With the token the port listens on this Mac only. With `-grpc` alone it is
open to the network without a password, so don't leave the second flag out.
The lane reads the token from the file that `adb emu avd discoverypath` names,
and screengrab prints it with the rest of its command. It is a new one after
each start, but keep it out of logs you share.

A capture that does not show the app's panels, or that is one flat colour, is
dropped and its screen is captured again, twice at most; a screen still
without the app is left out with a warning. The XR emulator returns an
all-black `screencap` now and then, mostly just after a video opens. The
display itself is fine: a `screenrecord` of the same seconds has no black
frame. The test for the panels is a strip that is one plain colour, light or
dark, while the environment is rock and sky (`panel_margin` in the set's spec;
the video and the photo have strips of their own). The lane prints the
measurement for each capture; on 2026-12-28 the eight screens gave 0 to 0.01
against a limit of 0.02, and the bare environment in the same places 0.024 to
0.053. Measure again when the crop or a step back changes.

| Set | AVD and state | Capture | Store image |
|---|---|---|---|
| `1x1-unfolded` | `Nubecita_Bench_Fold_1x1`, unfolded | 2106 × 2106 px | in `store/` (marketing: 2400 × 2780 px framed) |
| `4x3-unfolded` | `Nubecita_Bench_Fold_4x3`, unfolded, landscape (rotation 0) | 2688 × 2016 px | in `store/` (marketing: 2560 × 2390 px framed) |
| `10x16-folded` | `Nubecita_Bench_Fold_4x3`, folded, portrait | 1260 × 2016 px | in `store/` (marketing: 1560 × 2660 px framed) |
| `desktop` | `Nubecita_Bench_Desktop`, app window maximized | 2880 × 1800 px | 2848 × 1602 px |
| `xr` | `Nubecita_Bench_XR`, Full Space | 2558 × 2558 px (`wm size` 2560 × 2558) | 2400 × 1350 px |

The folded Fold_1x1 is 1053 × 1872 px (9:16); the folded Fold_4x3 is the 10:16
one.

**Recapture.** One set per run, on the set's AVD. The lane refuses a serial
whose `emu avd name` is not that AVD, folds or unfolds the device (foldables),
maximizes the app's window (desktop), checks `wm size`, turns on SystemUI demo
mode (9:30, full battery and Wi-Fi), snoozes notifications (demo mode no
longer hides their icons on API 37), sets the animation scales to 0, deletes
timestamped captures an earlier failed run left in
`en-US/images/phoneScreenshots`, builds `:app:assembleBenchDebug` and
`:app:assembleBenchDebugAndroidTest`, and runs `MarketingScreenshotJourney`
through screengrab on that serial only (screengrab reinstalls the app there).
Afterwards it restores the animation scales, demo mode, the snoozed
notifications, night mode and the desktop window,
and unfolds the device after the folded set (an unfolded set leaves it
unfolded). A capture of the wrong size fails the run; a screen the journey
missed only produces a warning naming it. Then it makes the store images:
the foldable sets are framed in all three locales; the desktop and XR raw
captures go to `<folder>/raw/` and their store images to `<folder>/`. The
set's en-US capture directory is cleared first, so a failed run leaves it
empty (or holding only the wrong-size captures): rerun before reframing.

```bash
adb -s <serial> emu avd name     # must be the set's AVD
bundle exec fastlane android screenshots_store_set device:<serial> set:1x1-unfolded
bundle exec fastlane android screenshots_store_set device:<serial> set:4x3-unfolded
bundle exec fastlane android screenshots_store_set device:<serial> set:10x16-folded
bundle exec fastlane android screenshots_store_set device:<serial> set:desktop
bundle exec fastlane android screenshots_store_set device:<serial> set:xr   # start the emulator with the flags above
bundle exec fastlane android foldable_store_selection   # after a foldable recapture
```

`screenshots_foldable` and `frame_foldable_screenshots` are the earlier names
of `screenshots_store_set` and `frame_store_set` and still work. To remake the
store images without a device (after a caption change in a locale's
`phoneScreenshots/title.strings` or `subtitle.strings`, or a crop change):

```bash
bundle exec fastlane android frame_store_set set:<set>
```

`fastlane/screenshot_assets/compose_screenshots.sh` composes the foldable
sets, as it does the phone and tablet ones (`docs/screenshots.md`): sky
backdrop, rounded screen, no bezel, and the locale's two-line caption; the
lane passes it each foldable set's canvas and screenshot width. A caption line
too wide for a narrow canvas is drawn smaller.

Things seen while taking the sets on 2026-12-03 (on the earlier storyboard,
whose `04_video`, Notifications and You screens are named below):

- The bench timeline's first video post is about ten screens down. The
  journey's feed search scrolls in half-list steps with a budget of 30; with
  the earlier 80% steps the folded display flung past the video and the
  `04_video` capture failed.
- Fold_1x1 shows a Safety Center shield icon in its status bar (a system
  notification icon that demo mode does not hide). Fold_4x3 has none.
- On the You tab the Compose button sits over part of Edit profile, as it does
  in the app.
- On 2026-12-03 the `4x3-unfolded` set was captured again with the changed
  journey (package-scoped selectors, the `dumpsys` keyboard check): seven of
  the eight raw captures were byte-identical to the earlier ones and the video
  frame differed in 162 pixels; no keyboard, no screen missing. The 4:3 images
  in `store/` come from that run.
- On the XR emulator SystemUI's notification shade is an accessibility node
  described "Notifications" that covers the display, and the IME window is
  listed while the keyboard is hidden. The journey therefore matches
  navigation items within the app's package only, and asks
  `dumpsys input_method` (`mInputShown`) whether the keyboard is up before its
  back press; before that, the Notifications and You captures showed only the
  environment and the chat capture lost its open thread.

Run fastlane through mise's Ruby: if `bundle exec fastlane` says fastlane is
not provided by the active Ruby, run `mise exec -- bundle install` once and
call it as `mise exec -- bundle exec fastlane …`. With a non-UTF-8 locale,
set `LC_ALL=en_US.UTF-8` (fastlane warns about it, and reading a
`title.strings` with non-ASCII characters fails without it).

**Where the images live.** The lanes write to
`fastlane/metadata/android/<locale>/images/foldableScreenshots/`,
`desktopScreenshots/` and `xrScreenshots/`. The 24 images that are uploaded
are committed on `main`, en-US only: the eight in `foldableScreenshots/store/`,
the eight JPGs at the top of `desktopScreenshots/` and the eight at the top of
`xrScreenshots/`. Committing them publishes nothing: the listing upload runs
on manual dispatch only and never stages these folders
(`docs/screenshots.md`, "Upload"). After a recapture, commit the changed JPGs
with the change that needed them.

`.gitignore` ignores the rest: the per-shape foldable sets (`1x1-unfolded/`,
`4x3-unfolded/`, `10x16-folded/`, raw and framed, in every language) and the
`raw/` captures of the desktop and XR sets. The framed foldable images of the
current storyboard are kept on an unmerged branch,
`chore/nubecita-621j.6-store-set-images`; nothing is uploaded from it.

**Upload.** In Play Console, open the app's store listing and upload, under
each section the store listing's screenshot area names at upload time, the
files of its store set in file order: `foldableScreenshots/store/` for
Foldables, `desktopScreenshots/` (not `raw/`) for Large screens (Chromebook),
`xrScreenshots/` (not `raw/`) for Android XR, for the default language
(en-US).

### Preview page

`bundle exec fastlane screenshots_preview` writes
`fastlane/metadata/android/screenshots.html`, a local page (git-ignored) that
shows every store set from the images on disk, opened from the file system.
It is rewritten right after every screengrab run (screengrab writes its own
page there, which links captures the lanes then rename or move) and, through
the Fastfile's `after_all` / `error` hooks, after every lane that changes
images, also when the lane fails part-way. It lists six form factors, Phone,
Foldable, Tablet, Wear, Desktop and XR, one row per locale, and says "no
captures yet" for a missing set, or "uses the en-US images" where Play falls
back to the default language (Foldable store set, Wear, Desktop, XR). Each
section states Play's requirement and whether the set on disk meets it, from
the files' count, pixel sizes and ratio; for Tablet a ratio other than 16:9 or
9:16 is shown as guidance not followed, not as a failure. The Foldable section
shows the `store/` set first and the framed per-shape marketing images below
it.
