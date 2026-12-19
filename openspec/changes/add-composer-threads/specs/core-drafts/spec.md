# Spec Delta

## ADDED Requirements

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

## MODIFIED Requirements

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
