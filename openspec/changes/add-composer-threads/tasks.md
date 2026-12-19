# Tasks

Detailed steps, exact interfaces and test names: `docs/superpowers/plans/2026-12-18-composer-threads.md`. Each group is one PR and one bd issue. Group 1 is a separate repository; groups 2 and 3 are standalone PRs to `main`; groups 4–12 are the `gh stack` for epic `nubecita-951m`.

## 1. SDK: record CIDs and TIDs (atproto-kotlin, plan Task S)

- [ ] 1.1 DAG-CBOR encoder for record JSON; `DagCborTest` asserts key order, integer widths, float rejection, `$link` and `$bytes`
- [ ] 1.2 SHA-256, base32 and `computeRecordCid`; `Sha256Test` and `RecordCidTest` assert known vectors
- [ ] 1.3 TID generation; `TidsTest` asserts format and strict ordering
- [ ] 1.4 Golden records from the CC0 interop fixtures and the project's own posts; `RecordCidGoldenTest` passes; release published

## 2. Docs PR (`nubecita-mwb8`)

- [ ] 2.1 Design, plan and this change merged to `main`; `openspec validate add-composer-threads --strict` passes

## 3. Single posts through one batch (`nubecita-wq6b`, plan Task P)

- [ ] 3.1 Pure batch builder for one post with gates; `ThreadBatchTest` single-post cases pass
- [ ] 3.2 `createPost` sends one `applyWrites`, compares CIDs, reports a mismatch as non-fatal; `DefaultPostingRepositoryTest` updated and passing
- [ ] 3.3 Real-network check 1: one post from a local build; computed CID equals the returned one and both gates exist; outcome recorded in the PR

## 4. Publish a thread (`nubecita-951m.1`, plan Task 1)

- [ ] 4.1 Batch builder chains N posts; `ThreadBatchTest` chain, timestamp and gate-placement cases pass
- [ ] 4.2 `newRkeys`, `publishThread`, `confirmPublished`; `DefaultPostingRepositoryTest` thread cases pass, including upload failure in a later post
- [ ] 4.3 Bench fake implements the new functions; `:app:compileBenchDebugKotlin` passes
- [ ] 4.4 Debug-only two-post probe and real-network check 2; outcome and the server's answer to a repeated rkey recorded in the PR; missing golden embed types sent to the SDK as a follow-up

## 5. Outgoing threads in the store (`nubecita-951m.2`, plan Task 2)

- [ ] 5.1 `submitThread`, shared status, idempotent retry, discard, trimming; `DefaultOutgoingPostStoreTest` thread cases pass
- [ ] 5.2 One failure snackbar per thread; `OutgoingPostTest` covers `failedThreadIds`
- [ ] 5.3 Post detail shows the whole outgoing chain; post-detail ViewModel test `outgoing chain shows under the focus at once` passes

## 6. Composer state as a list of posts (`nubecita-951m.3`, plan Task 3)

- [ ] 6.1 `ComposerPostState` and `ComposerPostEditor`; `ComposerPostEditorTest` passes
- [ ] 6.2 ViewModel and screen read the single post through the list; every existing composer unit test passes and CI's screenshot job shows no baseline change

## 7. Byte limit (`nubecita-951m.4`, plan Task 4)

- [ ] 7.1 Per-post byte count and combined over-limit rule; `ComposerPostEditorTest` emoji case and `ComposerViewModelTest` gate case pass

## 8. Write and post a thread (`nubecita-951m.5`, plan Task 5)

- [ ] 8.1 Add, remove, move, focus and submit in the ViewModel; `ComposerViewModelThreadTest` passes
- [ ] 8.2 `post_add` icon and toolbar button; toolbar screenshot fixtures (280dp, es-419, disabled) added
- [ ] 8.3 Thread layout, ⋮ menu, blocking-post count, accessibility labels; screenshot fixtures for a three-post thread (light, dark), menu open, blocking inactive post, tablet dialog and es-419 added; compose-expert review done

## 9. Drafts hold a thread (`nubecita-951m.6`, plan Task 6)

- [ ] 9.1 Read and write thread drafts by origin; `DraftWireMapperTest` thread cases pass
- [ ] 9.2 `ChangedElsewhere`, per-post `TooLong`, image cleanup across posts; `DefaultDraftRepositoryTest` cases pass; AppFunctions and bench compile

## 10. Thread drafts in the composer (`nubecita-951m.7`, plan Task 7)

- [ ] 10.1 Save, open, origin reset, detach after `ChangedElsewhere`, drafts-list rows; `ComposerViewModelDraftTest` thread cases pass

## 11. Analytics (`nubecita-951m.8`, plan Task 8)

- [ ] 11.1 `thread_posts` bucket on `create_post`; bucket unit test passes; `docs/analytics.md` registry updated

## 12. Journey and device pass (`nubecita-951m.9`, plan Task 9)

- [ ] 12.1 Bench thread-draft fixtures and the `composer_thread` journey, run on a phone and at tablet width
- [ ] 12.2 Real-network check 3 through the UI; outcome recorded in the PR
- [ ] 12.3 `CLAUDE.md` editor-exception wording; debug probe removed; full gate and compose-expert on the cumulative diff pass

## Workflow follow-up

- After `gh stack merge`: close `nubecita-951m` and its children, archive this change, close `nubecita-33bw.8`.
- Release order is on `nubecita-fcpo`: threads at normal priority, then a fixes-only patch at priority 5.
