## Why

Closing the composer today throws the post away: the only choices are Cancel and Discard. People who start a post and get interrupted lose it. Bluesky now stores drafts on the account (`app.bsky.draft.*`), so a draft saved in Nubecita can also be picked up in the official app and the other way round.

## What Changes

- The composer's close dialog gains a **Save draft** action for new posts and quotes. Replies keep today's Cancel / Discard.
- A drafts button in the composer's top bar opens the list of saved drafts. Tapping one loads it into the composer; posting it deletes it.
- A draft keeps the text, languages, audience, quoted post, link card and images. Images stay on the device that saved the draft, because the protocol stores them as local file references, not uploads.
- Drafts written by other apps are listed. One that Nubecita can post faithfully opens here. A thread, a draft with a content warning, one whose replies are limited to a list, or one it can't read is listed and deletable but not opened.
- New flavored module `:core:drafts` (repository over the four draft endpoints, device-local image store, in-memory bench fake).
- Epic `nubecita-4ok` is re-scoped: its Room storage, per-target keying, debounced auto-save and FAB badge are dropped.

Not in this change: video in drafts, composing threads, reply drafts, offline saving, a drafts entry point outside the composer.

## Capabilities

### New Capabilities

- `core-drafts`: saving, listing, updating and deleting drafts on the Bluesky account, and keeping a draft's images on the device.

### Modified Capabilities

- `feature-composer`: the close dialog offers Save draft; the top bar holds the drafts button; the composer can be loaded from a draft; the requirements that only reserved room for drafts (constructor seam, FAB badge) are retired.
- `core-posting`: a submitted post can name the draft it came from, so the draft is deleted once the post is sent.

## Impact

- New module `:core:drafts` (flavored). `:feature:composer:impl` and `:core:posts` depend on it.
- `:core:posting`: `PostDraft` gains an optional draft id.
- The draft image folder and the device id live under `noBackupFilesDir`, so they are never backed up or transferred. No backup-rule change.
- New strings in English, es-419 and pt-BR; new screenshot baselines for the dialog, the top bar and the drafts list.
- No Room schema change. No background work.
