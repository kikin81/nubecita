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
image. The audit section records the exact script once the `T-Context_Menus`
row has been run.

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

Filled in by `nubecita-3aa1.2`. One row per Play test ID.

| Test ID | Tier | AVD | Result (pass/fail/n/a) | Evidence | bd fix child |
|---|---|---|---|---|---|
