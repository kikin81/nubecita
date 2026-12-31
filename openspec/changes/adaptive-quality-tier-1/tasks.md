# Tasks: Earn Play's large-screen badge at Tier 1

Each section is a bd epic that lands as its own `gh stack`, one PR per task. Before starting a task, read the Android CLI skill named on it and re-check the guideline wording (`scripts/fetch-adaptive-quality-guidelines.sh`). Every task ends with its journey steps added or updated and its result recorded in `docs/adaptive-testing.md`.

## 1. Tier 2 sign-off (`nubecita-96l4.1`)

- [x] 1.1 Visible focus on the player seek bar, engagement pill and Live card buttons (`nubecita-96l4.1.1`; skill: `adaptive`)
- [x] 1.2 Refresh `desktop_keyboard_mouse` and re-run every Tier 2 and Tier 3 test (`nubecita-96l4.1.2`; skill: `android-cli` journeys; after #1435 / `nubecita-hjov` and #1436 / `nubecita-1eap` merge)
- [x] 1.4 Keep the selected feed when the app enters split screen (`nubecita-96l4.1.4`)
- [x] 1.5 Keep the Compose button off Edit profile and make Search-result buttons 48dp (`nubecita-96l4.1.5`)
- [ ] 1.3 Play listing screenshots and the Tier 2 badge request (`nubecita-96l4.1.3`)

## 2. Tier 1 Foldables experience (`nubecita-96l4.2`)

- [x] 2.1 Tabletop: Login form and dialogs off the hinge; shared posture helper and tabletop-aware dialog host (`nubecita-96l4.2.1`; skills: `adaptive`, `navigation-3` for dialog scenes)
- [x] 2.6 Tabletop: `adaptiveDialog()` and `adaptiveSheet()` cards off the hinge (`nubecita-96l4.2.6`)
- [x] 2.2 Book posture: hinge as the pane boundary, reading text off the fold, new journey (`nubecita-96l4.2.2`; skills: `adaptive`, `navigation-3` list-detail)
- [x] 2.3 Verify the full PiP matrix: folded, unfolded, portrait, landscape, multi-window, resize while in PiP, the controls in the PiP window (`nubecita-96l4.2.3`)
- [x] 2.4 Multi-instance windows: design the launch mode and intent routing, then "Open in new window" (`nubecita-96l4.2.4`; skills: `adaptive`, `navigation-3`)
- [x] 2.5 Links and attachments in an adjacent window (`nubecita-96l4.2.5`; after 2.4)

## 3. Tier 1 Desktop experience (`nubecita-96l4.3`)

- [ ] 3.1 Scrollbars on mouse and trackpad scroll (`nubecita-96l4.3.1`; skill: `adaptive`)
- [ ] 3.2 Tooltips on icon buttons, profile hover card (`nubecita-96l4.3.2`; skill: `adaptive` tooltips)
- [ ] 3.3 Context menus on images, links, avatars, notification and chat rows (`nubecita-96l4.3.3`; after #1436)
- [ ] 3.4 Pane divider by mouse on every list-detail route; list / grid where it fits (`nubecita-96l4.3.4`; skill: `navigation-3`)
- [ ] 3.5 `requestFullscreenMode` from the video player (`nubecita-96l4.3.5`)
- [ ] 3.6 Shortcut parity with bsky.app and the system shortcuts helper (`nubecita-96l4.3.6`; skill: `adaptive` keyboard shortcuts)
- [ ] 3.7 Selectable post text, triple-click selection (`nubecita-96l4.3.7`)
- [ ] 3.8 Pointer icons and pointer target sizes (`nubecita-96l4.3.8`; skill: `adaptive` cursors)
- [ ] 3.9 Drag and drop in and out, several images at once (`nubecita-96l4.3.9`)
- [ ] 3.10 Applicability review: printing, files, handoff, offline, web, input combinations (`nubecita-96l4.3.10`)

## 4. Tier 1 audit and badge request (`nubecita-96l4.4`)

- [ ] 4.1 Run every Desktop and Foldables test on the bench AVDs and the Pixel Fold, record the results, refresh screenshots, submit the Tier 1 request (`nubecita-96l4.4`; after sections 1–3)
