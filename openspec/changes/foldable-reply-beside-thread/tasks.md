# Tasks

Each group is one child branch in the `gh stack` for epic `nubecita-s3am`. Step-level detail: `docs/superpowers/plans/2026-12-02-foldable-differentiator.md`. Requires `large-screen-badge-readiness` merged.

## 1. Spike (`nubecita-s3am.1`, throwaway branch)

- [ ] 1.1 Tag every `ComposerRoute` as `extraPane()` on a throwaway branch and record what each row of the design's behaviour table renders on `Nubecita_Bench_Fold_4x3` and `Nubecita_Bench_Tablet`, including Feed and Search list-origin replies; verify the results table and the `REPLY_PANE_FROM_LIST` decision are written in `docs/adaptive-layouts.md`.

## 2. Pane cap (`nubecita-s3am.2`)

- [ ] 2.1 Cap `maxHorizontalPartitions` at 2 below 1200dp and allow 3 from 1200dp; verify with `MainSceneStrategyTest` (880, 1199, 1200dp), a 1280dp list | detail screenshot fixture, and the three state-retention journeys.

## 3. Composer as the extra pane (`nubecita-s3am.3`)

- [ ] 3.1 Add `ListDetailRole` detection and `replyPane()` metadata in `:core:common`; verify with `ListDetailRolesTest`.
- [ ] 3.2 Give the `@MainShell` composer entry `composerMetadata(route)`; verify with `ComposerMetadataTest` (reply, quote, reply+quote, new post, mention, shared text).
- [ ] 3.3 Let `AdaptiveDialogSceneStrategy` claim reply composers above non-list-detail entries from 840dp (and above lists when `REPLY_PANE_FROM_LIST` is false); verify with new `AdaptiveDialogSceneStrategyTest` cases and the existing ones unchanged, plus a device check of thread | composer, the video-feed dialog, and a media-viewer reply staying full-screen.

## 4. Reply from a list (`nubecita-s3am.4`)

- [ ] 4.1 Add `MainShellNavState.addAbove`, `openReplyComposer`, `COMPOSER_RETARGET_RESULT` and route encode/decode; verify with `MainShellNavStateTest`, `OpenReplyComposerTest` (including a hidden composer above the anchor, which must not be trimmed) and `ComposerRouteTest` round-trips.
- [ ] 4.2 Route list and thread reply/quote callbacks through `openReplyComposer`; verify on device that replying from the Feed with a thread open closes the thread, and phone behaviour is unchanged.

## 5. Retarget (`nubecita-s3am.5`)

- [ ] 5.1 Add retarget events, state and effect to the composer, the entry's result observer, and the prompt with en / es-419 / pt-BR strings; verify with `ComposerViewModelTest` (empty, with text, confirm, dismiss, same route, image only, GIF only, video only) and a prompt screenshot fixture in a 420dp pane.

## 6. Pane polish (`nubecita-s3am.6`)

- [ ] 6.1 Composer insets (`bottomBar` owns the IME), focus on open, and close behaviour in the pane; verify with 420dp pane screenshot fixtures (IME shown/hidden) and 880dp / 1280dp shell fixtures, plus device checks on foldable and tablet.
- [ ] 6.2 Add the `composer_beside_thread` journey; verify it passes on `Nubecita_Bench_Fold_4x3` and once on `Nubecita_Bench_Tablet`, with `tab_state_retention`, `pane_boundary_state_retention`, `search_second_pane` and `composer` also passing.

## 7. Reply highlight (`nubecita-s3am.7`)

- [ ] 7.1 Highlight the reply target in the adjacent pane; verify with a `replyTargetUri` unit test, a postdetail screenshot fixture, and no `FeedScrollBenchmark` regression.

## 8. Tabletop video (`nubecita-zgtt`, `nubecita-275s`)

- [ ] 8.1 Tabletop grid for the vertical video feed and comments on the flat half in the fullscreen player; verify with grid-config unit tests, tabletop screenshot fixtures, and the extended `video_player_tabletop` journey plus phone video journeys and `xr_spatial_shell`.
- [ ] 8.2 Size the tabletop split from the fold bounds; verify with `TabletopRowsTest` (centred, off-centre, gap hinge, hinge overlapping an edge, hinge outside the grid, rows never exceed the grid) and `video_player_tabletop` on the 4:3 foldable and a freeform window.

## 9. Land

- [ ] 9.1 Full gate on the top branch (`:app:assembleDebug`, touched modules' lint, `compose-expert` review of `git diff origin/main...HEAD`, bench smoke, `FeedScrollBenchmark`), one physical-foldable pass when available, then `gh stack merge --squash --yes`; verify one Release run.

## Workflow follow-up

- Close every child and `nubecita-s3am` after the stack merges, then archive this change.
- Then submit the Large Screen Badge form (both changes in production).
