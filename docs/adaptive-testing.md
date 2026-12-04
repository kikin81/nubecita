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

### Never the real-session AVDs

`Pixel_10_Pro` and `Pixel_10_Pro_Fold` hold real signed-in sessions. Never
install a bench build on them and never clear their data.

## Install and launch

**Build once, install by serial.** A Gradle `install…` or `connected…` task
installs on every attached device, including Wear emulators and the
real-session AVDs. Build the APK, then install it on one named device, after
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

### What the audit needed that the sections above do not cover

- **Use an AVD that reports a hardware keyboard for keyboard rows.**
  `Nubecita_Bench_Tablet` was created with `hw.keyboard=no`. Key events from
  `adb` still arrive, but the app's keyboard-focus handling is off, so focus
  behaves differently from a device with a keyboard attached. Use the Desktop
  AVD or the two Canary foldables.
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
- **System prompts.** A notification-permission prompt and LeakCanary
  notifications appear during long runs and take focus.
