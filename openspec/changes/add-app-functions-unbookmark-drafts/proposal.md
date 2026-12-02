Tracking: bd epic `nubecita-ixc5` (children `nubecita-ixc5.1`, `nubecita-vpad`).

## Why

`add-app-functions` shipped three AppFunctions and named `unbookmarkPost` as the obvious next one. The drafts epic (`nubecita-4ok`) since made it possible to save a post to the account's drafts without opening the composer, so an agent can now "save this as a draft" and read the drafts back.

## What Changes

- `unbookmarkPost(postUri)` removes a post from the signed-in user's bookmarks and returns the post's canonical AT URI. It never loads the post.
- `saveDraft(text, quotePostUri?)` saves a post as a **new** draft on the account and returns the draft's id. Nothing is posted.
- `listDrafts(cursor?)` returns one page of the account's drafts.
- The sign-in gate, the pinned function ids and the app-level description cover the new functions.

## Non-goals

- Opening a draft in the composer from an agent (`ComposerRoute` has no draft field).
- Updating or deleting drafts; images, video or link cards in a draft; reply drafts (the drafts lexicon has no reply target).
- Anything that publishes, deletes a post, follows, mutes or blocks.

## Capabilities

### Modified Capabilities

- `app-functions`: three more functions.

## Impact

`app/src/main/java/net/kikin/nubecita/appfunctions/*`, `app/src/main/res/xml/app_metadata.xml`, the `app_functions_display_description` string (en, es-419, pt-BR). No module moves; `:core:bookmarks` and `:core:drafts` are already `:app` dependencies. The metadata change is only validated by the next Play upload.
