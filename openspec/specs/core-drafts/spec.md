# core-drafts Specification

## Purpose

Post drafts kept on the user's Bluesky account through `app.bsky.draft.*`: the `DraftRepository` that lists, saves and deletes them, the mapping between a draft on the wire and what the composer can hold, the reasons a draft can't be opened here, and the device-local store for a draft's images, which the protocol keeps on the device that saved them.

## Requirements

### Requirement: Drafts are stored on the Bluesky account

`:core:drafts` SHALL expose `DraftRepository` with `getDrafts(cursor)`, `save(content, draftId, dropOtherDeviceMedia)` and `delete(draftId)`, backed by `app.bsky.draft.getDrafts`, `createDraft`, `updateDraft` and `deleteDraft`. Drafts MUST NOT be stored in Room or any other local database. No type from `io.github.kikin81.atproto.app.bsky.draft` SHALL appear in the module's public API or in any other module. Every `getDrafts` request SHALL ask for 100 drafts.

#### Scenario: First save

- **WHEN** `save(content, draftId = null)` is called
- **THEN** exactly one `createDraft` call is made and the returned id is the result

#### Scenario: Listing

- **WHEN** `getDrafts(cursor)` is called
- **THEN** one `getDrafts` request is sent with `limit = 100` and that cursor, and the response's cursor is returned with the mapped drafts

#### Scenario: Feature modules see no SDK draft type

- **WHEN** the sources of `:feature:composer:impl` are inspected
- **THEN** no import from `io.github.kikin81.atproto.app.bsky.draft` is present

### Requirement: Saving an existing draft never loses the post

Because the server reports success for an update to a draft that no longer exists, `save` with a `draftId` SHALL, after `updateDraft` returns, read the drafts list until it finds that id or reaches the end. If the id is not found, it SHALL create a new draft with the same content and return the new id. An id the repository has not seen in a listing SHALL be looked up before updating, and created if absent.

#### Scenario: Draft still exists

- **WHEN** a listed draft is saved again
- **THEN** `updateDraft` is called, the list is re-read, and the same id is returned

#### Scenario: Draft was deleted elsewhere

- **WHEN** a draft is saved again after another app deleted or posted it
- **THEN** a new draft is created with the content and the new id is returned

#### Scenario: Confirmation fails

- **WHEN** `updateDraft` succeeds and the confirming list request fails
- **THEN** `save` returns a failure and image files written for this save are not deleted

### Requirement: An update preserves what Nubecita does not own

An update SHALL start from the draft as the server last returned it and replace only the text, languages, reply rule, quote rule, quoted post, link and this device's images. Any other content, including video captions, self-labels and another device's media references with its `deviceId` and `deviceName`, MUST be sent back unchanged, unless the caller asks to drop the other device's media.

#### Scenario: Another device's media is kept

- **WHEN** a draft holding images from another device is saved with `dropOtherDeviceMedia = false`
- **THEN** the update carries the same image references, `deviceId` and `deviceName` as the server's copy

#### Scenario: Another device's media is dropped on request

- **WHEN** the same draft is saved with `dropOtherDeviceMedia = true`
- **THEN** the update carries no image, gallery or video references

### Requirement: A draft Nubecita cannot post faithfully is not openable

A listed draft SHALL be marked as not openable, with a reason, when it has more than 25 posts (`TooManyPosts`), self-labels on any post (`ContentWarning`), a reply rule limited to a list (`ListReplyRule`), or any shape on any post the mapper cannot read (`Unreadable`). Such a draft SHALL still be listed and deletable. A mapping failure MUST NOT fail the listing or crash.

#### Scenario: Long thread draft

- **WHEN** a draft with 26 posts is listed
- **THEN** it is returned with the `TooManyPosts` reason, a post count of 26 and no openable content

#### Scenario: Thread draft

- **WHEN** a draft with four posts is listed
- **THEN** it is returned openable with a post count of 4

#### Scenario: Thread draft at the cap

- **WHEN** a draft with 25 posts is listed
- **THEN** it is returned openable

#### Scenario: Content warning on a later post

- **WHEN** a three-post draft has self-labels on its third post
- **THEN** it is returned with the `ContentWarning` reason and no openable content

#### Scenario: Unknown shape

- **WHEN** a draft contains a union member the SDK reports as unknown
- **THEN** it is returned with the `Unreadable` reason and the other drafts on the page are returned normally

### Requirement: A draft's images stay on the device that saved it

Images SHALL be written at save time to `noBackupFilesDir/draft_media/<hash of the account DID>/`, each read with the size cap used for shared images, typed from its own header, and compressed to at most 1,000,000 bytes. The draft's `localRef.path` SHALL hold only the file name, a random UUID plus extension. One to four images SHALL be saved in `embedImages` and five to ten in `embedGallery`, each with its alt text. The files MUST NOT be exposed through a content provider.

#### Scenario: Save with images

- **WHEN** a draft with three images is saved
- **THEN** three files exist in the account's folder before the server call is made, and the draft's three references are their file names

#### Scenario: Image cannot be read

- **WHEN** one of the images cannot be opened, exceeds the cap or is not an image
- **THEN** the save fails, no server call is made and no file written by this save remains

#### Scenario: Server rejects the save

- **WHEN** the create or update request is answered with an error, or never leaves the device
- **THEN** the files written by this save are deleted

#### Scenario: Save may or may not have landed

- **WHEN** the create or update request times out, loses its connection or is cancelled
- **THEN** the files written by this save are kept, and the orphan sweep removes them later if no draft references them

#### Scenario: HEIC photo

- **WHEN** a draft is saved with a HEIC, HEIF or AVIF photo from the gallery
- **THEN** the image is stored and restored like any other

### Requirement: A file reference from the server is untrusted

A `localRef.path` SHALL be resolved to a file only when the draft's `deviceId` equals this install's id, the value matches the file-name pattern the app writes, and the file sits directly inside the signed-in account's folder. Anything else SHALL be treated as a missing image and MUST NOT cause any file to be opened.

#### Scenario: Path traversal

- **WHEN** a draft with this device's id references `../x.jpg` or an absolute path
- **THEN** the image is reported missing and no file outside the account's folder is read

#### Scenario: Another device's reference

- **WHEN** a draft with a different `deviceId` references a name that happens to exist locally
- **THEN** the file is not resolved and the draft's media is reported as being on another device

### Requirement: Device identity is per install and never backed up

The `deviceId` sent with a draft SHALL be a random UUIDv4 created on first use and stored under `noBackupFilesDir`. The `deviceName` SHALL be the manufacturer and model, at most 100 characters, and MUST NOT be read from the system's device-name setting.

#### Scenario: Stable id

- **WHEN** two drafts are saved in different app sessions on the same install
- **THEN** both carry the same `deviceId`

#### Scenario: Id file unreadable

- **WHEN** the id file exists but cannot be read
- **THEN** the call fails and the stored id is not replaced

#### Scenario: Restore on a new device

- **WHEN** the app's data is restored from backup onto another device
- **THEN** the new install generates its own `deviceId` and has no draft image files

### Requirement: Draft images are cleaned up without background work

A draft's image files SHALL be deleted when the draft is deleted, when a successful update no longer references them, and on explicit sign-out for that account's folder. Unreferenced files SHALL be removed by a sweep that runs only after a listing was read from start to end under one account, and only for files older than 24 hours. The module MUST NOT schedule any periodic or deferred job.

#### Scenario: Complete listing

- **WHEN** the drafts list is read to a page with no cursor
- **THEN** unreferenced files older than 24 hours in the account's folder are deleted, and referenced or younger files are kept

#### Scenario: Partial listing

- **WHEN** only the first of several pages has been read
- **THEN** no file is deleted

#### Scenario: Sign-out

- **WHEN** the user signs out
- **THEN** that account's draft image folder is removed and other accounts' folders are untouched

### Requirement: Draft errors are typed

Every failure from `DraftRepository` SHALL be a `DraftError`: `LimitReached` when the server answers `DraftLimitReached`, `TooLong` when any post's text exceeds 1000 graphemes (checked before any request), `ChangedElsewhere` when the draft's post count no longer matches the count it was opened with, and `Failed` otherwise. Cancellation MUST be rethrown, not wrapped.

#### Scenario: Draft limit

- **WHEN** `createDraft` answers with error name `DraftLimitReached`
- **THEN** `save` returns `DraftError.LimitReached`

#### Scenario: Text too long

- **WHEN** `save` is called with 1001 graphemes of text in any post
- **THEN** it returns `DraftError.TooLong` and sends no request

#### Scenario: Changed elsewhere

- **WHEN** `save` is called with an opened post count that differs from the base copy's
- **THEN** it returns `DraftError.ChangedElsewhere` and sends no request

### Requirement: The bench build runs drafts offline

The `bench` flavor SHALL replace only the wire layer with an in-memory stand-in seeded with drafts covering a link, a quote, a thread and images on another device. The repository logic, the image store and the device identity SHALL be the same code in both flavors.

#### Scenario: Bench listing

- **WHEN** the drafts list is opened in a bench build with no network
- **THEN** the seeded drafts are listed and can be opened, saved and deleted

### Requirement: A draft holds a thread

A readable draft SHALL be returned as an ordered list of posts with the draft's languages and reply and quote rules applying to all of them. Each post SHALL carry its text, quoted post, link and this device's images. A save SHALL write every post, with languages and rules once on the draft. The text limit SHALL be checked on every post before any request. Media counts SHALL be summed across posts, and media saved by another device on any post SHALL mark the whole draft as held on that device.

#### Scenario: Thread draft is read

- **WHEN** a draft with three readable posts is listed
- **THEN** it is returned openable with three posts in order and a post count of 3

#### Scenario: Thread draft from another client

- **WHEN** a three-post draft saved by the official app is listed
- **THEN** it is returned openable with its three posts

#### Scenario: Thread draft is saved

- **WHEN** a three-post thread is saved as a new draft
- **THEN** one draft is created with three posts and the languages and rules set once on the draft

#### Scenario: One post too long

- **WHEN** a thread is saved whose second post has 1001 graphemes
- **THEN** the save returns `TooLong` and sends no request

### Requirement: A save matches posts by where they came from

When an existing draft is saved, each post SHALL be written starting from the server copy's post it was opened from, so content Nubecita does not own stays with that post even when posts were reordered. A post added since opening SHALL start empty of such content. A post of the server copy that no saved post came from SHALL be dropped.

#### Scenario: Reordered posts keep their own fields

- **WHEN** a draft whose first post holds another device's video is opened, its posts are swapped, and it is saved
- **THEN** the video reference is written on the post that is now second

#### Scenario: Added post

- **WHEN** a post is added to an opened draft and the draft is saved
- **THEN** the new post is written with only the content the composer gave it

#### Scenario: Removed post

- **WHEN** a post is removed from an opened draft and the draft is saved
- **THEN** that post, with everything it held, is absent from the update

#### Scenario: Empty post in the middle

- **WHEN** a draft with an empty second post is opened and saved unchanged
- **THEN** the update carries the same number of posts in the same order

### Requirement: A save refuses a draft that changed elsewhere

A save of an existing draft SHALL be told how many posts the draft had when opened. If the copy the save builds on has a different number, the save SHALL fail with a typed "changed elsewhere" error and send no request. A save SHALL NOT add a read beyond the ones it already makes.

#### Scenario: Changed on another device

- **WHEN** a draft opened with three posts is saved and the copy the save builds on has four
- **THEN** the save returns the "changed elsewhere" error and sends no request

#### Scenario: Unchanged count

- **WHEN** a draft opened with three posts is saved and the copy the save builds on has three
- **THEN** the draft is updated
