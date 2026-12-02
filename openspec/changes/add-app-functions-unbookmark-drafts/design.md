## Context

Full design: `docs/superpowers/specs/2026-12-01-appfunctions-unbookmark-drafts-design.md`. Plan: `docs/superpowers/plans/2026-12-01-appfunctions-unbookmark-drafts.md`. This builds on the decisions in `add-app-functions/design.md` (one entry-point class, logic in `NubecitaAppFunctions`, posts named by `bsky.app` link or AT URI).

## Decisions

### 1. `unbookmarkPost` never loads the post

`app.bsky.bookmark.deleteBookmark` takes only the URI, and `BookmarkRepository.unbookmark` sends only that. Loading the post (as `bookmarkPost` does for its cid) would make a bookmark to a since-deleted post impossible to remove. A handle-based link still costs one thread read to reach the canonical URI, and fails as not-found when the post is gone; a DID-based URI needs no request.

### 2. `saveDraft` only ever creates

`DraftRepository.save` updates a draft when given its id. Exposing that would let an agent overwrite a draft the user wrote, so the function takes no id. Drafts are saved with no language, the default audience and no media; the user adjusts them in the composer.

### 3. Errors

Blank text → invalid argument (checked here). Over 1,000 graphemes → the repository's `DraftError.TooLong` → invalid argument. `DraftError.LimitReached` → a failure whose message says the account is at Bluesky's draft limit. A quote target that doesn't exist → element-not-found.

### 4. `listDrafts` lists every draft

Including ones the composer can't open (threads, other apps' shapes): they're the user's drafts either way. Each carries id, first post's text, last update and post count.

## Risks

- Only `adb` and privileged callers reach the functions until the Connected Apps preview admits Nubecita.
- The bench drafts fake seeds drafts (including an unopenable thread) and keeps new ones, so the bench pass covers listing, saving and reading a draft back. The bench bookmark fake lists nothing, so a real unbookmark and server-side draft behaviour need a real-account pass (`add-app-functions` task 4.3).
