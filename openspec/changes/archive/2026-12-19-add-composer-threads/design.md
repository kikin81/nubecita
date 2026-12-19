# Design

The full design, with the decisions made with Francisco, the approaches considered and the calls left to check, is `docs/superpowers/specs/2026-12-18-composer-threads-design.md`. The step-by-step plan with exact interfaces and tests is `docs/superpowers/plans/2026-12-18-composer-threads.md`. This file is the summary OpenSpec needs.

## Context

The composer is one flat post with one `TextFieldState`. `OutgoingPostStore` sends a post through `PostingRepository.createPost`, which calls `createRecord` and then writes gates best-effort. `core/drafts` reads only a draft's first post and blocks drafts with more. The SDK has the `applyWrites` models but no DAG-CBOR, CID or TID code.

## Goals / Non-Goals

**Goals:** atomic thread publishing; one write path for every post; idempotent retry; a composer whose single-post behaviour is unchanged; thread drafts that never move another client's fields between posts.

**Non-Goals:** see proposal.md.

## Decisions

1. **One atomic batch over post-by-post `createRecord`.** Post-by-post needs no SDK work but leaves a half-published thread when post 3 of 5 fails and needs a partial-progress UI. The batch needs CIDs on the device; a throwaway encoder reproduced the server's CID for 200 of 200 real posts.
2. **The encoder lives in atproto-kotlin, tested against golden records** (the protocol's CC0 interop fixtures and the project's own posts), not in the app.
3. **Single posts move to the batch first, in their own PR** (`nubecita-wq6b`), so every ordinary post checks the computed CID against the server's before thread code depends on it.
4. **The store picks record keys once per submit.** A retry reuses them and first looks up post 1; found means the earlier attempt landed.
5. **One store entry per post, tied by a thread id,** so feed, profile and thread view keep their existing rules; statuses change together.
6. **Per-post editor objects** own each post's text field, scanners, fetches, upload and media copies; removing a post closes its editor.
7. **Draft saves match posts by origin** (the index in the draft as opened), not by position, and fail with a typed error when the server's copy has a different post count.
8. **Release order:** threads at normal priority, then a fixes-only priority-5 patch (`nubecita-fcpo`).

## Risks / Trade-offs

- [The composer restructure touches the most-used write surface] → a no-visible-change refactor child guarded by existing tests and unchanged baselines; kept out of the forced update.
- [A wrong CID in a reply reference is believed not to be rejected by the server] → golden tests, a comparison with the batch response on every publish, and three real-network checks, the first two before any composer work.
- [Every post changes wire path] → lands alone and is verified against the real server first.
- [App killed after the batch lands but before the response] → the thread is posted but its source draft is not deleted; the same exposure exists for a single post today.

## Migration Plan

SDK release → docs PR (`nubecita-mwb8`) → single-post PR (`nubecita-wq6b`) → one `gh stack` for `nubecita-951m.1`–`.9`, merged atomically. Rollback is a revert of the stack; the single-post PR can be reverted on its own.
