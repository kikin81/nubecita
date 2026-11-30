# Tasks

Each group is one bd issue, one branch and one PR in the `nubecita-4ok` stack, in this order. Step-level detail, signatures and exact test names are in `docs/superpowers/plans/2026-11-29-server-drafts.md` under the same task number.

## 1. Drafts repository, models and bench stand-in (bd: nubecita-4ok.1)

- [x] 1.1 Scaffold the flavored `:core:drafts` module, wire it into `settings.gradle.kts` and `:app`, and update the module map and flavored-module counts in `CLAUDE.md`. Verify `:core:drafts:compileProductionDebugKotlin` and `:app:compileBenchDebugKotlin` pass.
- [x] 1.2 Models and the wire mapper, both directions. Adds `DraftWireMapperTest` (one test per mapping row: audience rules, quote, link, the four reasons a draft can't be opened, this device's and another device's media, fields that survive an update).
- [x] 1.3 Device identity under `noBackupFilesDir`. Adds `DraftDeviceIdentityTest` (stable UUID, corrupt file replaced, manufacturer-and-model name capped at 100 characters).
- [x] 1.4 `DefaultDraftRepository` over `DraftRemote`: create, update from the server's copy, confirm then create, delete, typed errors. Adds `DefaultDraftRepositoryTest`.
- [x] 1.5 `XrpcDraftRemote` (production) and `BenchFakeDraftRemote` (bench, four seeded drafts). Adds `XrpcDraftRemoteTest` (request shape for the four endpoints, `DraftLimitReached`).
- [ ] 1.6 Real-account round trip: create, list, update, delete; record the list order, the limit error and the update-to-a-deleted-id answer in the PR. Needs the owner's go-ahead for a signed-in build. **Not done before landing; tracked as `nubecita-3ugt`.**

## 2. Composer saves, loads, updates and posts a draft (bd: nubecita-4ok.2)

- [x] 2.1 `PostDraft.draftId`; `OutgoingPostStore` deletes the draft after the post is sent. Updates `DefaultOutgoingPostStoreTest` (sent, failed, discarded, delete fails).
- [x] 2.2 `ComposerState.toDraftContent` and the unchanged-draft check. Adds `ComposerDraftContentTest`; updates `ComposerCloseAttemptTest` to the new truth table.
- [x] 2.3 `SaveDraft` and `DraftPicked` in `ComposerViewModel`, the `SavingDraft` status, and the restored link held as saved. Adds `ComposerViewModelDraftTest`.
- [x] 2.4 Close dialog with Save draft, the video note, the busy state and the error messages, with es-419 and pt-BR strings. Adds two fixtures to `ComposerDiscardDialogScreenshotTest`; verify in the bench build that a reply still shows only Cancel and Discard.

## 3. Drafts list and top-bar button (bd: nubecita-4ok.3)

- [x] 3.1 Row labels. Adds `DraftRowLabelsTest`.
- [x] 3.2 `DraftsViewModel`: load, reload on open, page, delete with confirmation. Adds `DraftsViewModelTest`.
- [x] 3.3 `DraftDeleted` and `SaveDraftThenOpen` in `ComposerViewModel`. Extends `ComposerViewModelDraftTest`.
- [x] 3.4 `DraftsPicker` (a sheet on a phone, a page in the composer's card on wider windows), the top-bar button, the replace dialog and the in-row delete confirmation, with es-419 and pt-BR strings. Adds `DraftsPickerContentScreenshotTest`; updates the non-reply `ComposerScreenScreenshotTest` baselines; verify on the fold that the four seeded drafts list, the thread row can't be opened, and an edited draft saves back to one row.

## 4. Draft image store (bd: nubecita-4ok.4)

- [x] 4.1 `DraftImageFiles`: bounded copy, type check, compression, name pattern, per-account folder, resolve, orphan selection. Adds `DraftImageFilesTest`.
- [x] 4.2 Repository integration: write before the server call, clean up on failure, keep files when only the confirmation failed, delete on draft delete, sweep after a complete listing under one account. Extends `DefaultDraftRepositoryTest`.
- [x] 4.3 Sign-out removes the account's folder. Adds `DraftMediaSessionClearableTest`.
- [ ] 4.4 Device check: save with three images, reopen, remove one, re-save, post; confirm the folder's contents with `run-as` at each step, and that sign-out empties it. **Done on the bench emulator except the sign-out step: the bench sign-out does not run the sign-out hooks, so that part needs a production build; tracked as `nubecita-3ugt`.**

## 5. Image notices in the composer (bd: nubecita-4ok.5)

- [x] 5.1 `RemoveDraftMedia`, media gating and the dropped-on-save rules in `ComposerViewModel`. Extends `ComposerViewModelDraftTest`.
- [x] 5.2 `DraftMediaNotice` with plural strings in en, es-419 and pt-BR. Adds `DraftMediaNoticeScreenshotTest` (other device, video, no device name, gone; three locales for the three-image case).
- [x] 5.3 Full gate on the top branch: `:app:assembleDebug`, lint for every touched module, `jacocoTestReportAggregated`, compose-expert review of `git diff origin/main...HEAD`, and one pass on a minified bench build.

## 6. After the stack merges

- [x] 6.1 Confirm one `Release` run; close the five children and `nubecita-4ok`; archive this change.
- [x] 6.2 File follow-ups: video in drafts, an AppFunction that saves a draft, a thread composer. Filed as `nubecita-gu1h`, `nubecita-vpad` and `nubecita-s2lt`.
