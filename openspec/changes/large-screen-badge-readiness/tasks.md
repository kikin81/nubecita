# Tasks

Each group is one child branch in the `gh stack` for epic `nubecita-3aa1`. Step-level detail: `docs/superpowers/plans/2026-12-02-badge-readiness.md`.

## 1. Test bed (`nubecita-3aa1.1`)

- [x] 1.1 Install Android Studio Canary and create `Nubecita_Bench_Desktop`, `Nubecita_Bench_Fold_1x1`, `Nubecita_Bench_Fold_4x3`, `Nubecita_Bench_Tablet`; verify with `emulator -list-avds` and a bench build launching to the Feed on each (installed by serial).
- [x] 1.2 Write `docs/adaptive-testing.md` (AVDs, keyboard/mouse passthrough, desktop resizing, install-by-serial); verify the doc names every AVD and system image.

## 2. Dialog cutoff to 840dp (`nubecita-2awr`)

- [x] 2.1 Raise `AdaptiveDialogSceneStrategy`'s gate to 840dp; verify with new `AdaptiveDialogSceneStrategyTest` cases (704dp declines, 840dp is a dialog) plus the existing cases unchanged.
- [x] 2.2 Publish the inner `NavDisplay`'s width as `LocalNavHostWidth`, add `composerInContainer(containerWidth, hostWidth)` and move the discard dialog, drafts, audience, language and Klipy checks to it; verify with `ComposerContainerTest` (including the 624dp-beside-the-rail case), the instrumented `NavHostWidthTest` with the rail visible, and a 704dp full-screen composer screenshot fixture.
- [ ] 2.3 Update `docs/adaptive-layouts.md` and the CLAUDE.md adaptive section; verify on `Nubecita_Bench_Fold` (full-screen) and `Nubecita_Bench_Tablet` landscape (dialog), and re-run `tab_state_retention` and `pane_boundary_state_retention`.

## 3. Audit (`nubecita-3aa1.2`)

- [x] 3.1 Run every Tier 3 and Tier 2 test ID on the bench AVDs and record pass / fail / n/a with evidence in `docs/adaptive-testing.md`; verify every row has a result.
- [x] 3.2 File one bd fix child per failed row under `nubecita-3aa1`, blocked by `nubecita-3aa1.2`, and note the rows that passed; verify with `bd children nubecita-3aa1`.

## 4. Fixes (only for failed audit rows; each its own child)

- [ ] 4.1 Keyboard_Send: Enter sends a DM, Shift+Enter adds a line, and an Enter that confirms an IME composition does not send; verify with `ChatComposerKeysTest` and a desktop AVD check with a Latin and a CJK input method.
- [x] 4.2 Keyboard_Exit: Esc clears search, closes the media viewer, exits fullscreen video, one level per press; verify with `ExitKeyTest` and a desktop AVD check.
- [x] 4.3 Context_Menus: right-click on a post opens the overflow menu; verify with `PostCardContextMenuTest` (instrumented) and unchanged `:designsystem` screenshots.
- [x] 4.4 Content_Zoom: Ctrl+wheel zooms the media viewer; verify with `ScrollZoomTest` and a desktop AVD check.
- [x] 4.5 Keyboard_Navigation (`nubecita-5j0u`): focus moves into a newly shown detail pane in keyboard mode only; verify with `PaneFocusTest`, a desktop check, and no IME on fold/unfold on Search.
- [ ] 4.6 Hover_States / Drawable_Focus / Touch_Targets: indication and 48dp targets on the flagged `:designsystem` components; verify with focused-state screenshot fixtures and `FeedScrollBenchmark` showing no regression.

## 5. Journeys (`nubecita-3aa1.3`)

- [ ] 5.1 Add `desktop_keyboard_mouse` and `config_combinations` journeys; verify both pass on the desktop and 1:1 / 4:3 foldable AVDs, and `tab_state_retention`, `pane_boundary_state_retention`, `search_second_pane` pass on the new foldables.
  - Run 2026-12-03: results and open reports in `docs/adaptive-testing.md` § Journeys.

## 6. Store screenshots (`nubecita-3aa1.4`)

- [ ] 6.1 Confirm whether `supply` / the Play API accepts a foldable image type and record it; capture, frame and localize 1:1, 4:3 and folded 10:16 screenshots on bench; verify the images exist on an unmerged branch and none is committed to `main`.

## 7. Land

- [ ] 7.1 Full gate on the top branch (`:app:assembleDebug`, touched modules' lint, `compose-expert` review of `git diff origin/main...HEAD`, bench smoke on phone and fold), then `gh stack merge --squash --yes`; verify one Release run.

## Workflow follow-up

- Close every child and `nubecita-3aa1` after the stack merges, then archive this change.
- Submit the Large Screen Badge form after both this change and `foldable-reply-beside-thread` are in production.
