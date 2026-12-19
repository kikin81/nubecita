# Proposal

## Why

Posting a thread today means posting, finding the post, opening it and replying by hand, once per extra post. The composer should let someone write the whole thread and publish it in one step, the way the official Bluesky app does. Tracked as bd epic `nubecita-951m`.

## What Changes

- The composer holds a list of posts. Each post has its own text, counter, images and alt text, video, GIF or link card, and quoted post. Languages, audience, the reply target and the saved draft belong to the whole thread.
- "Add another post" is a button in the floating toolbar; a ⋮ menu on the active post moves it up or down or deletes it. A thread is capped at 25 posts.
- A thread is published atomically: one `com.atproto.repo.applyWrites` batch with record keys picked on the device and reply references carrying CIDs computed on the device. Either every post lands or none does.
- **BREAKING (internal contract):** single posts move to the same batch path, so the audience gates are written with the post instead of best-effort after it. The "gate write failure does not fail the post" behaviour goes away, and `nubecita-33bw.8` closes.
- A failed thread is one retryable unit in feed, profile and thread view. A retry first checks whether the thread already landed, so it can never post twice.
- Post text is limited to 3,000 UTF-8 bytes as well as 300 graphemes (the lexicon's limit; a fix that also applies to single posts).
- Drafts hold a thread. Thread drafts of up to 25 posts open, including ones saved by the official app. A save keeps fields Nubecita does not own on the post they belong to, even after reordering.
- `create_post` gains a `thread_posts` size bucket.

## Non-goals

- Content warnings (self-labels) in the composer; a draft carrying one stays not openable.
- Turning quotes off on a reply (`nubecita-4v50`).
- Video in a saved draft, and saving a reply as a draft (existing limits).
- Drag-to-reorder.
- Restoring an unsaved thread after process death.

## Deviations from the baseline

The sanctioned editor exception (one Compose `TextFieldState` held by the ViewModel) widens to one `TextFieldState` per post. Only text and selection live outside `UiState`, as before. No other deviation from MVI, Compose, Hilt, Room or Coil.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `feature-composer`: the composer writes a thread; text ownership is per post; the text limit gains a byte ceiling; thread drafts open and save.
- `core-posting`: posts and threads are published in one atomic batch; an outgoing thread is one retryable unit.
- `core-drafts`: a draft holds a list of posts; the "more than one post" blocker becomes "more than 25 posts"; saves match posts by origin.
- `post-audience`: gates are written in the same batch as the post; a thread carries one threadgate and a postgate per post.

## Impact

- **atproto-kotlin** (separate repo and release): DAG-CBOR encoding, record CID computation and TID generation in `runtime`.
- `:core:posting`, `:core:posts`, `:core:drafts`, `:core:analytics`, `:feature:composer:impl`, `:feature:postdetail:impl`, `:designsystem` (one icon), `:app` (failure snackbar, AppFunctions compile fix, a temporary debug-only probe).
- Docs: `CLAUDE.md` (editor exception wording, journeys), `docs/analytics.md`.
- Release: threads ship at normal in-app-update priority; the priority-5 build required by `nubecita-fcpo` is a later fixes-only patch.
