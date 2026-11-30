# Drafts saved to the Bluesky account

Epic: `nubecita-4ok`. Status: approved 2026-11-29. Plan: `docs/superpowers/plans/2026-11-29-server-drafts.md`.

## Intent

Let someone stop writing a post and come back to it later, on this device or in another Bluesky app. Today closing the composer discards the post.

## Context

What the code and the protocol give us:

- **The protocol.** `app.bsky.draft.createDraft`, `getDrafts` (pages of up to 100), `updateDraft` and `deleteDraft`. There is no "get one draft" call, and `updateDraft` with an id that no longer exists is silently ignored (the lexicon says so). Bluesky's servers implement them: an unauthenticated `getDrafts` answers "authentication required", where an unknown method answers "not implemented". SDK 10.5.0 already ships `DraftService` and the model types. Nothing in the repo uses them yet.
- **What a draft holds.** A list of posts (up to 100), languages (up to 3), reply and quote rules, a device id and a device name. Each post holds text (up to 1000 graphemes), up to 4 images or a gallery, a video, one quoted post and one link. A draft has **no reply target**, so a reply cannot be stored as a draft at all.
- **Images are device-bound.** A draft stores an image as a local file reference (`localRef.path`), not an upload. The lexicon says so: "Embeds are currently device-bound for drafts."
- **The composer writes one post.** Text lives in `ComposerViewModel.textFieldState`; the rest is on `ComposerState`. Nothing in it survives process death today.
- **Images in the composer don't outlive it.** A picked photo is a temporary `content://` grant. A shared or pasted image is a private copy in `filesDir/composer_shares` that `SharedMediaStore` deletes when the composer closes.
- **Posting happens after the composer closes.** `ComposerViewModel` hands a `PostDraft` to the app-scoped `OutgoingPostStore` and closes at once; the upload finishes in the background and a failure shows up in the feed as Retry / Discard.
- **Seams already there.** `ComposerDiscardDialog` renders a list of actions. The top bar has a slot reserved beside the character counter. The language, audience and GIF pickers are a bottom sheet on phones and a popup on wider windows.

## Goals

- Save a new post or quote as a draft from the close dialog.
- List drafts from the composer, open one, keep editing, save again or post.
- Keep images with a draft on the device that saved it.
- Work with drafts written by other Bluesky apps without damaging them.

## Non-goals

- Video in drafts. Saving tells the person the video won't be kept. (Follow-up.)
- Composing threads. (Own epic, if wanted.)
- Reply drafts. The protocol has no place for the reply target.
- Saving while offline. A failed save keeps the composer open; nothing is queued.
- A drafts entry point outside the composer, or a badge on the feed's compose button.
- Auto-save.

## Anti-goals

- **Losing someone's work.** A cleanup that deletes the images of a draft that still exists, or an update that strips content another app put in a draft.
- **Reading files we didn't write.** A draft comes from the server, so its file reference is untrusted input.
- **Background work.** No periodic job, no wake-ups.

## Approaches

1. **Text-first.** Keep text, languages, audience, quote and link; drop images and video. Three PRs, no local storage. Loses the photos, which is most of what people attach.
2. **With images (chosen).** Also keep images in an app-private folder. They reopen on this device only. Two more PRs: an image store with cleanup, and the screens that show where a draft's images are.
3. **Full parity.** Images, video and threads. Needs a thread composer the app doesn't have.

Picked 2: it keeps the content people actually lose, and it is laid out so video and threads add to it without rework (a draft is modelled as a list of posts from the start).

## Decisions

### 1. Saving is an explicit action in the close dialog

For a new post or quote with content, the close dialog offers **Cancel**, **Discard** and **Save draft**. In reply mode it stays Cancel / Discard.

Save draft is the last, emphasised action. Tapping it closes the dialog, shows the composer as busy, saves, then closes the composer. If the save fails the composer stays open with the post intact and a message:

- no connection or a server error: "Couldn't save the draft."
- `DraftLimitReached`: "You've reached Bluesky's limit for saved drafts. Delete one to save this."

A post with a video can still be saved; the dialog adds one line: "The video won't be saved with the draft."

```
┌───────────────────────────────────┐
│ Save this post as a draft?        │
│                                   │
│ The video won't be saved with     │   ← only when a video is attached
│ the draft.                        │
│                                   │
│      Cancel   Discard  Save draft │
└───────────────────────────────────┘
```

"Has content" today ignores the quote, link, languages and audience. That stays: a composer holding only a quote and no text closes without asking.

### 2. What a draft keeps

| Composer | Draft field | On reopen |
|---|---|---|
| Text | `posts[0].text` | Restored. Over 1000 graphemes can't be saved: "This post is too long to save as a draft." |
| Languages | `langs` | Restored. |
| Who can reply | `threadgateAllow` | Restored. Absent means everyone; an empty list means nobody. |
| Quotes allowed | `postgateEmbeddingRules` | Restored. |
| Quoted post | `posts[0].embedRecords[0]` | Fetched again by URI, as a quote is today. |
| Link card | `posts[0].embedExternals[0].uri` | The link is kept as saved; its preview is fetched again. |
| GIF | same field as the link card | Shown as a GIF straight from its URL (the host check the feed already uses, `isGifExternalUri`), with no preview fetch. |
| Images, 1–4 | `posts[0].embedImages` with alt text | Restored on this device. |
| Images, 5–10 | `posts[0].embedGallery` with alt text | Restored on this device. |
| Video | not saved | — |

**A restored link is held as saved.** The composer keeps the draft's link URL itself, apart from the preview. The preview fetch can fail (offline), return nothing (a page with no title, a bare GIF URL) or rewrite the URL to a redirect target; none of that changes the stored URL. Saving again sends the URL back unchanged unless the person removed the card. Posting uses the preview when there is one; without one a GIF goes out the way a picked GIF does today, and a plain link goes out as a card titled with its URL. This is new composer state for PR 2.

Two small losses are accepted:

- A quote that hasn't finished loading when the draft is saved is left out, because the draft needs the quoted post's `cid`.
- A link card the person dismissed comes back on reopen when the link is still in the text.

### 3. Images live in an app-private folder, per account

- **Where.** `noBackupFilesDir/draft_media/<account>/`, where `<account>` is a hash of the DID. Never exposed through a provider.
- **When.** At save time, while the picker's grant is still valid. Each image is read with the same size cap `SharedMediaStore` uses for shared images, and its type is decided from the file's own header: the four types a shared image may be, plus HEIC, HEIF and AVIF, which the gallery hands over and the post path already uploads. It is then compressed with `ImageEncoder.encodeForUpload` (at most 1 MB) and written to the folder. Posting later reads that file; the encoder passes an already-small image through, so it is not compressed twice.
- **The reference.** `localRef.path` holds only the file name (a random UUID plus extension), never an absolute path.
- **Reading a reference back.** Only when the draft's `deviceId` is this device's. The name must match the pattern we write and resolve to a file directly inside this account's folder; anything else is treated as a missing image.
- **Order of a save.** Write the new image files, then call the server. If the call fails in a way that proves nothing was saved (the server answered with an error, the request never left the device, or an image couldn't be read), delete the files just written. After a timeout, a dropped connection or a cancellation the request may have landed, so the files are left for the orphan sweep: deleting them could leave a draft on the account naming images that are gone. After a successful update, delete files the draft no longer references.
- **A reopened image** is an ordinary composer attachment pointing at the stored file. It is not one of the composer's "owned copies", so closing the composer doesn't delete it.

### 4. Device identity

- `deviceId`: a random UUIDv4 created on first use and kept in a one-line file, `noBackupFilesDir/draft_device_id`. It belongs to the install, not the account. A file that is missing or doesn't hold an id is replaced; one that exists but can't be read is an error, because a new id would turn every image this install saved into another device's.
- `deviceName`: manufacturer and model (for example "Google Pixel 9 Pro Fold"). Not the device name from system settings, which often contains a person's name.

Both the device id and the image folder sit under `noBackupFilesDir`, which Android always leaves out of cloud backup and device-to-device transfer. A restore therefore can't produce a device that claims images it doesn't have. The id is not a `:core:preferences` key because that DataStore file is backed up as a whole, and backup rules exclude files, not keys.

### 5. Three places a draft's images can be

| State | When | What the person sees |
|---|---|---|
| Here | Our `deviceId`, files present | Images restored with alt text. |
| On another device | Different `deviceId`, draft has images or video | Notice in the composer: "3 images are on Google Pixel 8." with **Remove them**. |
| Gone | Our `deviceId`, files missing | Notice: "3 images are no longer on this device." They are dropped from the draft on the next save. |

While a draft holds another device's media:

- adding images or video is off;
- saving sends the draft's `deviceId`, `deviceName` and media references back unchanged;
- **Post is off.** Posting deletes the draft, which would orphan the media on the device that has it.

**Remove them** drops those references; from then on the draft is this device's, media can be added and it can be posted.

### 6. Never destroy what Nubecita can't show

An update starts from the draft as the server returned it and replaces only the fields in the table above. Anything else on it that the SDK models (video captions, self-labels, another device's media) is sent back as it came. A field the SDK doesn't know yet is not preserved.

Some drafts from other apps hold content that Nubecita's composer can't send. Opening one and posting it would publish something different from what was written, so these are listed, can be deleted, and **can't be opened here**:

| Draft has | Why | Row says |
|---|---|---|
| More than one post | A one-post composer would drop the rest. | "Thread · N posts" |
| A content warning (self-labels) | The composer has no labels; the post would go out unlabelled. | "Has a content warning" |
| A reply rule limited to a list | `PostAudience` can't hold it; the post would go out with a wider audience. | "Replies limited to a list" |
| Anything the mapper can't read | Unknown shape. | "Can't be opened here" |

Each such row carries the second line "Open it in the app that saved it."

### 7. Cleanup

Draft images are deleted:

- when the draft is deleted here. If that draft is open in the composer, the composer drops the images that came from it and keeps the text and anything added since;
- when its post is sent (see decision 9);
- when an update drops them;
- on explicit sign-out (`SessionClearable`): that account's folder is removed. A session lost without signing out doesn't run this, so the images are still there after signing back in;
- by the **orphan sweep**, for drafts deleted from another app.

The sweep runs only when the drafts list has just been fetched to its end (the last page had no cursor), and removes files in this account's folder that no fetched draft references **and** that are more than 24 hours old. It also takes the files a save left behind when its request may or may not have landed. The age rule protects a save in progress. With fewer than 100 drafts the first page is the whole list, so opening the drafts list is normally enough. No scheduled job.

### 8. The drafts list opens from the composer

A drafts button sits in the composer's top bar beside the character counter. It is hidden in reply mode. On a phone it opens the list as a bottom sheet. On a wider window the composer is already a floating card, so the list takes that card over (a top bar with a way back, then the list) instead of opening a second card on it.

```
┌─────────────────────────────────────┐
│ Drafts                              │
├─────────────────────────────────────┤
│ Thinking about the fold transition  │
│ animation, and whether the hinge…   │
│ 2 h ago · 3 images              🗑  │
├─────────────────────────────────────┤
│ Great write-up on scene strategies  │
│ Yesterday · Quote               🗑  │
├─────────────────────────────────────┤
│ Notes from the conference, part 1   │
│ Mon · Thread · 4 posts          🗑  │   ← can't be opened here
├─────────────────────────────────────┤
│ Trip photos                         │
│ 12 Nov · 2 images on Google Pixel 8 │
│                                 🗑  │
└─────────────────────────────────────┘
```

- Newest first. Each row: up to two lines of text, when it was last saved, and what it carries (images, quote, link, thread, images elsewhere).
- Loading, empty ("No drafts yet. Close a post you've started to save it here.") and error-with-retry states. More pages load on scroll.
- The bin asks first, in the row: the row turns into "Delete this draft? This can't be undone." with **Cancel** and **Delete**. One row asks at a time and no dialog opens, so every flow is the composer plus at most one confirmation.
- Tapping a draft loads it into the open composer. If the composer already has content, it asks first: **Cancel**, **Discard and open**, **Save and open**.
- The list has its own `DraftsViewModel` (MVI, a sealed load status). It hands the picked draft to `ComposerViewModel` as an event. No new route, no event bus.

### 9. A composer session that came from a draft

- It remembers the draft. **Save draft** updates it, then confirms the update landed, because the server silently ignores an update to a draft that was deleted or posted from another app. The check re-reads the drafts list for that id (one extra request with fewer than 100 drafts). If the draft is not there, a new one is created. Only a re-save pays for this; a first save is a single create.
- Closing without changes closes silently, with no dialog.
- **Post** hands the draft id to the outgoing post (`PostDraft.draftId`). `OutgoingPostStore` deletes the draft and its images **after the post is sent**, not when the composer closes. If the post fails and is discarded from the feed, the draft is still there. A failed draft delete after a successful post is logged and left; the draft is then a stale copy the person can delete.

### 10. Module shape

- `:core:drafts`, flavored. Only the thin wire layer differs by flavor. `production`: the four calls on `DraftService`. `bench`: an in-memory stand-in seeded with four drafts (plain text with a link, a quote, a thread, images on another device), so the device pass runs offline. The repository logic, the image store and the device id are the same code in both flavors.
- The models (`SavedDraft`, `DraftContent`) live in `:core:drafts`, not `:data:models`: they carry `PostAudience` and `ComposerAttachment` from `:core:posting`, which `:data:models` can't depend on. `:feature:composer:impl` sees no SDK draft type.
- Dependencies: `:core:drafts` → `:core:posting` (audience and attachment types, the bounded-copy helper), `:core:image`, `:core:auth`. `:core:posts` → `:core:drafts` for the delete-after-post. `:feature:composer:impl` → `:core:drafts`.
- The existing type `PostDraft` (a post on its way out) keeps its name. The saved kind is named differently, for example `SavedDraft`.

### 11. The epic's earlier decisions

`nubecita-4ok` was written for a Room store with per-target keys, debounced auto-save and a feed FAB badge. All four are dropped: storage is the server, drafts aren't keyed by reply target (replies aren't saved), saving is explicit, and there is no count endpoint to drive a badge without a network call on every feed open. The two spec requirements that only reserved room for those (constructor order, badge-wrappable FAB) are retired.

## Delivery

One `gh stack` under `nubecita-4ok`, one PR per child:

1. `:core:drafts`: repository, models, bench fake, device id.
2. Composer: Save draft in the close dialog; load, update and post a draft (text, languages, audience, quote, link).
3. Drafts list and the top-bar button.
4. Draft image store: save, reference checks, cleanup, sign-out.
5. Images in the UI: restore with alt text, the "on another device" and "gone" notices.

At least one PR is titled `feat` so the stack reaches Play.

## Risks

- **The orphan sweep deletes live images.** Mitigated by running only on a complete list and by the 24-hour age rule; covered by unit tests on the pure sweep logic.
- **Behaviour of the real endpoints is unverified.** The draft limit, the order `getDrafts` returns drafts in, and the exact error shapes are not documented. PR 1 includes a real-account round trip (create, list, update, delete), which needs a signed-in build.
- **A draft from the official app may use shapes we haven't seen.** Decision 6 keeps unknown content intact; the mapper treats anything unreadable as "can't be opened here", never as a crash.
- **A lost update.** `updateDraft` reports success for a draft that no longer exists. Decision 9's confirm-then-create covers it; a unit test pins the path.
- **Storage.** At most 1 MB per image and 10 images per draft, bounded by Bluesky's draft limit.

## Left to the builder

- Exact model and method names, and where the bounded-copy helper is shared from.
- How the busy state during a save is shown.
- Screenshot fixtures and which baselines change.

The plan settles these. It also decides that this epic adds no analytics events: the composer logs none today, and drafts shouldn't be the first place post activity is recorded.

## Follow-ups

- Video in drafts.
- An AppFunction that saves a draft, now that the repository exists.
- A thread composer, as its own epic.
