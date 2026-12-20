# Tasks

Detailed steps, exact interfaces and test names: `docs/superpowers/plans/2026-12-19-live-status.md`. Group 1 is a standalone docs PR to `main`; groups 2–6 are the `gh stack` for epic `nubecita-zwoc`, one PR and one bd issue each.

## 1. Docs PR (`nubecita-bzr8`)

- [ ] 1.1 Design, plan and this change merged to `main`; `openspec validate add-live-status --strict` passes

## 2. Live status on the author (`nubecita-zwoc.1`, plan Tasks 1–2)

- [ ] 2.1 `LiveStatusUi`, the allowed-link policy and `AuthorUi.liveStatus`; `LiveLinkPolicyTest` and `LiveStatusUiTest` pass
- [ ] 2.2 Trust-rule mapper called by both author mappers and the profile header mapper; `LiveStatusMappingTest`, `AuthorUiMappingTest` and the profile mapper test pass

## 3. The live mark (`nubecita-zwoc.2`, plan Tasks 3–5)

- [ ] 3.1 Live colour token and the avatar burst; `LiveBurstTest` and the contrast cases in `ColorSchemeTest` pass; `LiveAvatarScreenshotTest` previews added
- [ ] 3.2 Post cards and the focus post: mark, thread-line clearance, tap rule, semantics and strings in three languages; `LiveAvatarTapTest` and `PostCardLiveAvatarTest` pass; live `PostCard` and `FocusPostCard` screenshot previews added
- [ ] 3.3 Profile avatar: mark, ring and LIVE label; profile hero screenshot previews in three languages added; baselines updated by the CI bot

## 4. Sheet-or-dialog presentation (`nubecita-zwoc.3`, plan Tasks 6–7)

- [ ] 4.1 `adaptiveSheet()` metadata and the strategy's decision; `AdaptiveSheetSceneStrategyTest` passes
- [ ] 4.2 Sheet and dialog presentation, exactly-once dismissal, `MainShell` wiring; `AdaptiveSheetSceneDismissTest` and `AdaptiveSheetSceneResizeTest` pass on a device; `tab_state_retention` and `pane_boundary_state_retention` journeys pass

## 5. The live card (`nubecita-zwoc.4`, plan Tasks 8–11)

- [ ] 5.1 A live status as a report subject, with strings in three languages; `ReportDialogViewModelTest` live-status cases pass
- [ ] 5.2 `:feature:livenow` modules, the `LiveNow` route, stream launcher, ViewModel and `live_card_action` event (documented in `docs/analytics.md`); `StreamLauncherTest`, `LiveNowViewModelTest`, `LiveNowTest` and `AnalyticsModelTest` pass
- [ ] 5.3 The card and its strings in three languages; `LiveNowContentScreenshotTest` previews added, including the long title at 200% font scale and the stacked author row at 130%
- [ ] 5.4 Live avatar taps open the card from post screens and the profile; `ProfileViewModelTest` live cases pass

## 6. Bench, journey and docs (`nubecita-zwoc.5`, plan Tasks 12–13)

- [ ] 6.1 Live, expired, disabled and off-list bench accounts through the fixture generator; `BenchLiveStatusFixturesTest` passes and the generator's `--check` is clean
- [ ] 6.2 `live_status` journey written and passing on a phone, at tablet width and as a guest; `adaptiveSheet()` documented in `CLAUDE.md` and `docs/adaptive-layouts.md`
- [ ] 6.3 Top-of-stack gate: `:app:assembleDebug`, lint for every touched module, `jacocoTestReportAggregated`, the compose-expert review of the cumulative diff, and the device pass, all recorded on the top PR

## Workflow follow-up

- Francisco lands the stack with `gh stack merge --squash --yes`; then `bd close` the five children and the epic.
- Archive this change after the stack merges.
