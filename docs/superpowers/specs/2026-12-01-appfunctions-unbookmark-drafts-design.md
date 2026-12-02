# AppFunctions: unbookmarkPost, saveDraft, listDrafts

Date: 2026-12-01. Status: approved. Follows `openspec/changes/add-app-functions` (bd `nubecita-r2l6`) and the server drafts epic (`nubecita-4ok`). Folds in `nubecita-vpad`.

## Intent

Nubecita exposes three Android AppFunctions to on-device agents (`prepareBlueskyPost`, `bookmarkPost`, `listBookmarkedPosts`). The `add-app-functions` design names `unbookmarkPost` as the obvious next function, and the drafts epic made it possible to save a post to the account without opening the composer. This change adds both, plus `listDrafts` so an agent can read back what it saved.

Both stay inside the rule the first set was built on: nothing an agent can do is public, irreversible or invisible to the user.

## Goals

- `unbookmarkPost` undoes `bookmarkPost`.
- `saveDraft` saves a post as a new draft on the signed-in account.
- `listDrafts` reads the account's drafts, paginated.

## Non-goals

- Opening a draft in the composer from an agent. `ComposerRoute` has no draft field; that is composer work, a later change.
- Updating or deleting drafts. Updating would let an agent overwrite a draft the user wrote.
- Images, video or link cards in an agent-saved draft.
- Reply drafts. `DraftContent` has no reply target, because the drafts lexicon has none.
- Anything that publishes, deletes a post, follows, mutes or blocks.

## Anti-goals

- An agent overwriting or losing something the user wrote.
- `unbookmarkPost` failing for a post that was deleted after it was bookmarked.

## Constraints

- Every function lives in `BaseNubecitaAppFunctionService` (one entry point per app); its id is `<class>#<function>` and is pinned by `AppFunctionIdsTest`.
- `AppFunctionAvailabilityGate.FUNCTION_IDS` must list every function.
- Only summary, `@param` and `@return` KDoc reach the agent; return-type properties need inline KDoc.
- A change to `app_metadata.xml` is validated only by a real Play upload. `AppMetadataXmlTest` guards the three required attributes (`instructions`, `description`, `displayDescription`).

## Approaches

1. **Extend the existing `:app` AppFunctions package.** (Chosen.) Behaviour in `NubecitaAppFunctions`, agent-facing KDoc in the service, return types in `AppFunctionModels`. `:core:bookmarks` and `:core:drafts` are already `:app` dependencies, so nothing moves between modules.
2. **Move AppFunctions to a `:feature:appfunctions:impl` module first.** Rejected for the reasons in the `add-app-functions` design (explicit intent to `MainActivity`, KSP/manifest merging from a library), and six functions don't change that.

## Design

### `unbookmarkPost(postUri: String): String`

- Parse with `PostReference` (link or AT URI), as the other functions do; invalid → `InvalidArgument`.
- Settle the canonical DID-based URI with the existing `canonicalPostUri` (no request for a DID URI; one thread read for a handle-based link).
- Call `BookmarkRepository.unbookmark(StrongRef(uri, cid))`. The repository sends only the URI, so the cid is a placeholder; the post itself is never loaded. A bookmark whose post was deleted can therefore still be removed — when the URI already names a DID.
- Returns the canonical post URI. Repository failure → `Failed("Couldn't remove the bookmark from Bluesky.")`.

### `saveDraft(text: String, quotePostUri: String? = null): SavedBlueskyDraft`

- Signed-in check; text non-blank. The 1,000-grapheme limit (`DraftRepository.MAX_GRAPHEMES`) is already checked by the repository before anything is sent (`DraftError.TooLong`), so it isn't duplicated here.
- A quote target is resolved to a `StrongRef` through the existing `resolvePost` (needs the cid); not found → `PostNotFound`.
- `DraftRepository.save(DraftContent(text, langs = null, audience = PostAudience.DEFAULT, quote, linkUri = null), draftId = null)`: always a new draft.
- `DraftError.LimitReached` → `Failed` with a message saying the account has as many drafts as Bluesky allows; `TooLong` → `InvalidArgument`; anything else → `Failed`.
- Returns a `SavedBlueskyDraft` carrying the new draft's id.

### `listDrafts(cursor: String? = null): BlueskyDraftsPage`

- `DraftRepository.getDrafts(cursor)` mapped to a `BlueskyDraftsPage` of `BlueskyDraft(draftId, text, updatedAt, postCount)` and `nextCursor`. `text` is the first post's text (`previewText`). Drafts the composer can't open (threads, other apps' shapes) are listed too: they're the user's drafts either way.

### Shared

- New ids in `AppFunctionAvailabilityGate.FUNCTION_IDS` and `AppFunctionIdsTest`.
- `app_metadata.xml`: `instructions` and `description` (kept identical) gain "removes bookmarks, saves drafts to the account and lists them". `displayDescription` string updated likewise, with es/pt translations.

## Delivery

One bd epic, two children, one `gh stack`:

1. `unbookmarkPost`.
2. `saveDraft` + `listDrafts` (+ metadata description).

## Verification

- JVM unit tests in `NubecitaAppFunctionsTest` for each branch above.
- adb pass on the bench build (`cmd app_function execute-app-function …`). The bench drafts fake seeds drafts (including a thread the composer can't open) and keeps new ones, so the pass lists the seeded drafts, saves one with `saveDraft` and reads it back from `listDrafts`. The bench bookmark fake lists nothing, so a real unbookmark — and drafts against the real server — need a production build with a real account: added to `add-app-functions` task 4.3, which is still open.
- The release run after merge is the only check of the metadata file against Play.

## Left to the builder

Names of the new serializable types and exact agent-facing wording, within the shapes above.
