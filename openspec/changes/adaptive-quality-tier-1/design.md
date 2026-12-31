# Design: Earn Play's large-screen badge at Tier 1

Requirements pulled on 2026-12-21 from the Android CLI knowledge base (`android docs fetch`, mirroring developer.android.com). The Tier 2 page was last revised after 2026-04-07 (that version is archived), and its 12 guideline IDs are the ones the `nubecita-3aa1` audit used. Re-run `scripts/fetch-adaptive-quality-guidelines.sh` and diff the ID columns below before each badge request: Google revises these pages.

Summaries in the tables are ours. The wording that counts is Google's, at the linked page.

## How the tiers stack

- **Tier 3, Adaptive ready**: the app fills any window, survives configuration changes and supports basic keyboard, mouse and stylus.
- **Tier 2, Adaptive optimized**: layouts for every size plus enhanced keyboard, mouse and focus support. Qualifies for the large-screen badge.
- **Tier 1, Adaptive differentiated**: Tier 2 and 3, plus the guidelines of the *experiences* the app chooses. Each experience's guidelines apply "where applicable"; an app with no camera does not owe a camera preview.

Nubecita targets **Desktop** and **Foldables**. Both match how people use the app (reading and writing in a window, video and threads on a foldable) and both build on work already shipped (keyboard and mouse support, tabletop video, list-detail panes).

### How many experiences does the badge need?

One. The Tier 1 page only says to choose "the experiences that are right for your application", but the badge form asks for every Tier 3 and Tier 2 test plus at least one Tier 1 differentiated feature (form read 2026-12-30). Desktop and Foldables stay planned in full, because the features are worth having; record anything judged not applicable with a reason (`nubecita-96l4.3.10`).

## Requirements index

Status: **pass** (verified, with where), **gap** (work owed), **n/a** (does not apply, with why), **check** (believed to pass, not yet verified against this ID).

### Tier 3, Adaptive ready ([page](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-3))

| Test | Summary | Status | Owner |
|---|---|---|---|
| T-Config_Orientation | Fills the window in every orientation, no letterbox or compatibility mode | pass (3aa1) | — |
| T-Config_State | State survives rotation, fold, unfold and resize | pass after #1442 and #1446 (re-run 2026-12-22) | — |
| T-Config_Combinations | State survives combinations (resize then rotate, fold then resize) | pass after #1442 and #1446 (`config_combinations`, re-run 2026-12-22) | — |
| T-Multi-Window_Functionality | Fully usable in split screen | pass | — |
| T-Multi-Window_Focus | Keeps working (video) when the other window has focus | pass | — |
| T-Multi-Window_Resources | Releases camera / mic in multi-window | n/a: no camera or mic | — |
| T-Camera_Preview | Camera preview in every orientation and fold state | n/a: no camera | — |
| T-Media_Projection | Media projection in every orientation | n/a: not used | — |
| T-Keyboard_Input | Hardware keyboard text, switching keyboards without relaunch | pass (3aa1.16) | — |
| T-Mouse_Trackpad_Basic | Click, select, scroll with mouse and trackpad | pass | — |
| T-Stylus_Basic | Stylus taps, selection, scrolling | pass | — |
| T-Stylus_Text_Input | Handwriting into text fields (API 34+) | pass | — |

### Tier 2, Adaptive optimized ([page](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/tier-2))

| Guideline | Test | Summary | Status | Owner |
|---|---|---|---|---|
| Responsive_adaptive_layouts | T-Layout_Flow | Responsive, adaptive layouts at every size | pass (3aa1.7) | — |
| UI_Secondary_Elements | T-Layout_Flow | Modals, sheets and menus sized for the screen; context menus by the item | pass (re-run 2026-12-22) | — |
| Touch_Targets | T-Touch_Targets | Targets at least 48dp | pass after #1443 (Tablet, 1.401.6) | — |
| Drawable_Focus | T-Drawable_Focus | Custom interactive drawables show focus | pass (re-run 2026-12-22) | — |
| Keyboard_Navigation | T-Keyboard_Navigation | Main flows work with Tab and arrows | pass (re-run 2026-12-22) | — |
| Keyboard_Shortcuts | T-Keyboard_Shortcuts | Select, cut, copy, paste, undo, redo | pass | — |
| Keyboard_Media_Playback | T-Keyboard_Media_Playback | Space and media keys control playback | pass (fullscreen player, video feed) | — |
| Keyboard_Send | T-Keyboard_Send | Enter sends in messaging | pass (DMs) | — |
| Keyboard_Exit | T-Keyboard_Exit | Esc closes or backs out | pass, rechecked on new surfaces 2026-12-21 | — |
| Context_Menus | T-Context_Menus | Right-click opens context menus | pass after #1436 | `nubecita-1eap` |
| Content_Zoom | T-Content_Zoom | Ctrl + wheel and pinch zoom content | pass (media viewer) | — |
| Hover_States | T-Hover_States | Hover states on actionable elements | pass | — |

**Is Tier 2 ready?** Yes, once #1446 is in production: every Tier 3 and Tier 2 row passes on the 2026-12-22 re-runs (`docs/adaptive-testing.md`, "Re-run after the fixes"). The request and its drafted answers are in the same file, "The Tier 2 badge request".

### Tier 1: Foldables experience ([page](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/experiences/foldables))

| Guideline | Test | Summary | Status | Owner |
|---|---|---|---|---|
| Foldables_Postures | T-Foldables_Postures | Use tabletop (video, calls) and book (long reading) postures; controls move to the right half | covered: video player in tabletop; forms, dialogs, sheets and pickers off the hinge in both postures; panes split at the fold in book posture | `96l4.2.1`, `96l4.2.6`, `96l4.2.2` |
| Foldables_Camera | T-Foldables_Camera | Camera preview folded, unfolded, both screens | n/a: no camera | — |
| Foldables_Multitasking_Scenarios | T-Foldables_PiP, T-Foldables_Attachments | PiP and attachments folded and unfolded | PiP pass (`96l4.2.3`: folded and unfolded, both orientations, fold while in PiP, split screen, resize); attachments pass 2026-12-30: photos and shared posts open in a window, see "Links and attachments in a window" | `96l4.2.3`, `96l4.2.5` |
| Foldables_PiP | T-Foldables_PiP | Interactive PiP with working custom controls | pass (`96l4.2.3`: play and pause work in every posture; the pop-out button in folded landscape and Play on a finished clip were fixed) | `96l4.2.3` |
| Foldables_Multi-Instance | T-Foldables_Multi-Instance | Several windows of the app, folded and unfolded | pass 2026-12-30: "Open in new window", see "Several windows" | `96l4.2.4` |

### Tier 1: Desktop experience ([page](https://developer.android.com/docs/quality-guidelines/adaptive-app-quality/experiences/desktop))

| Guideline | Test | Summary | Status | Owner |
|---|---|---|---|---|
| Scrollbar_Display | T-Scrollbar_Display | Scrollbar visible while scrolling by mouse or trackpad | **gap**: none outside Wear | `96l4.3.1` |
| Hover_Parity | T-Hover_Parity | Hover reveals previews, menus, tooltips, as the web client does | **gap**: two tooltips; no profile hover card | `96l4.3.2` |
| Desktop_Menus | T-Desktop_Menus | Desktop-style and context menus instead of full-screen detours | partial after #1436 | `96l4.3.3` |
| UI_Config | T-UI_Config | Resizable panels by mouse; list / grid choice where it applies | check: list-detail has a drag handle | `96l4.3.4` |
| Request_Fullscreen_Mode | T-Request_Fullscreen_Mode | A control that goes immersive from a window (`requestFullscreenMode`) | **gap** | `96l4.3.5` |
| Keyboard_Navigation | T-Keyboard_Navigation | Distinct focus everywhere; first text field focused on open | pass after #1435 and `96l4.1.1`; check every screen with a field | `96l4.1.2` |
| Keyboard_Parity | T-Keyboard_Parity | Conventional shortcuts and parity with the web client | partial: j / k / r / l | `96l4.3.6` |
| Input_Combinations | T-Input_Combinations | Ctrl / Shift + click multi-select | check applicability | `96l4.3.10` |
| Triple_Click | T-Triple_Click | Triple click selects a line or paragraph | **gap**: post text is not selectable | `96l4.3.7` |
| Multitasking_Scenarios | T-Multitasking_PiP, _Split-Screen, _Attachments | PiP, open another app beside, attachments in a window | PiP pass (`96l4.2.3`, including from split screen and a desktop window); links open beside the app and attachments in a window: foldables pass, to run on the Desktop AVD with the audit | `96l4.2.3`, `96l4.2.5` |
| Multitasking_PiP | T-Multitasking_PiP | Interactive PiP | pass (`96l4.2.3`) | `96l4.2.3` |
| Multi-Instance | T-Multi-Instance | Several windows of the app | foldables pass; to run on the Desktop AVD with the audit | `96l4.2.4` |
| Drag_Drop_Support | T-Drag_Drop_Support, T-Drag_Drop_Batch | Drag and drop within and between apps, several items at once | **gap**: none | `96l4.3.9` |
| Printing_Support | T-Printing_Support | Print or export to PDF | check applicability | `96l4.3.10` |
| File_Management_Basics | T-File_Management_Basics | Visible names and save locations | check applicability | `96l4.3.10` |
| File_Picker | T-File_Picker | System file picker for import and export | check: composer uses the photo picker | `96l4.3.10` |
| File_Handlers | T-File_Handlers | Listed in Files for relevant types | check: shares `image/*` into the composer already | `96l4.3.10` |
| Custom_Cursors | T-Custom_Cursors | Hand, I-beam, resize cursors where they fit | **gap**: no pointer icons set | `96l4.3.8` |
| Cursor_Target_Size | T-Cursor_Target_Size | Pointer target matches what is drawn | check | `96l4.3.8` |
| Cross_Device_Handoff | T-Cross_Device_Handoff | Continue a task on another device | check: Bluesky drafts sync | `96l4.3.10` |
| Offline_Support | T-Offline_Support | Useful offline, or says what needs a connection | check: Room feed cache | `96l4.3.10` |
| Web_Transition | T-Web_Transition | Smooth app ↔ web hand-off | check: verified app links, Custom Tabs | `96l4.3.10` |

### Other experiences

- **Widgets** ([checklist](https://developer.android.com/docs/quality-guidelines/widget-quality)): the Glance feed widgets ship today; the widget checklist has its own three tiers. A cheap second experience once Desktop and Foldables pass.
- **XR** ([guidelines](https://developer.android.com/docs/quality-guidelines/android-xr/index)): `openspec/changes/android-xr-readiness` covers spatial panels and input; its tasks would map onto the XR guidelines.
- **Stylus, Camera and Audio, Cars, TV, Games**: not applicable (proposal, Non-Goals).

## Decisions to make

**Multi-instance vs `singleTask`** (`96l4.2.4`): settled 2026-12-30, see "Several windows" below.
2. **Experiences to claim** (open question above).

## Several windows (`96l4.2.4`)

**Decision (2026-12-30):** one main window plus extra windows. `MainActivity` stays `singleTask` and keeps every incoming intent: the sign-in redirect, notification taps, shares, app links, the widgets. "Open in new window" starts `WindowActivity`, which isn't exported, has a task affinity of its own and can be started any number of times.

Considered and not taken:
- **Equal windows** (`singleInstancePerTask`): brings the system's "New window" button, but changes how the OAuth redirect comes back, and Android 11 and older don't have the mode. The work below is the same for both, so it stays possible. The button came on 2026-12-31 without it (`nubecita-96l4.5`), next point.
- **An extra window with only the post**, without tabs: a second shell to keep in step with the first.

How it behaves:
- **The system's "New window" button** (desktop) opens an extra window on Home. It comes with the declaration that Recents on Android 37.2 needs to restore two windows of one app. The system can only start `MainActivity` for it, which opens the `WindowActivity`.
- **Offered** in the menu of posts and of profiles, on foldables, tablets, desktop windows and in XR Home Space. Not on a phone that isn't in split screen, and not in XR Full Space, which shows one app.
- **Opens** the whole app on that post or profile, beside the current window when the system can. Back from the start closes the window. The first window doesn't change.
- **Each window has its own** outer stack, tabs, link router, visible screen and picture-in-picture bridge. They are `ActivityRetainedScoped`, reached through `WindowEntryPoint`. Data, session and caches stay shared.
- **Signing in** from an extra window happens in the main one, which also finishes what the guest tapped: the redirect goes there. Signing out empties every window.
- **Only the main window** asks for notifications, updates the app and welcomes a new account.
- **Video:** one plays at a time. Feed previews play in the window used last, and in none while another visible window has a full-screen or picture-in-picture video. A full-screen player that loses the shared player to another window pauses, and Play takes it back at the same position. A window that is no longer visible pauses its video.

## How the work is done

Each phase epic lands as its own `gh stack` (CLAUDE.md, "Epics: stacked PRs"), so Tier 2 can reach users and the badge form without waiting for Tier 1.

Tooling, so nobody re-derives it:
- **Android CLI skills.** `adaptive` (MediaQuery, postures, keyboard / mouse, desktop shortcuts, tooltips, cursors, multi-pane), `navigation-3` (scene strategies, list-detail, multiple windows), `android-cli` (`android layout`, `android screen capture`, journeys), `edge-to-edge`. Read the matching skill before each child; these docs move faster than memory.
- **Devices.** The bench AVDs (`Nubecita_Bench_Desktop`, `_Tablet`, `_Fold_1x1`, `_Fold_4x3`) and the Pixel Fold for posture work. Keyboard, uinput mouse and window tooling: `docs/adaptive-testing.md`. Note: an instrumented test launched as user 0 on the Desktop AVD opens where the test cannot see it; run instrumented tests on the foldable or tablet AVD.
- **Journeys.** `desktop_keyboard_mouse` and `config_combinations` grow steps for each new behaviour; tabletop video has `scripts/tabletop-video-journey.sh`. New: a book-posture journey and a multi-window journey.
- **Record.** Every result goes in `docs/adaptive-testing.md`, keyed by test ID, as the audit did.
