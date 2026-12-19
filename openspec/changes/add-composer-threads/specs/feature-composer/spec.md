# Spec Delta

## ADDED Requirements

### Requirement: The composer writes a thread

The composer SHALL hold an ordered, never-empty list of posts. Each post SHALL have its own text, grapheme and byte counts, images with alt text, video, GIF or link card, and quoted post. Languages, the reply and quote audience, the reply target, the saved-draft link and the submit status SHALL apply to the whole thread.

#### Scenario: Per-post content

- **WHEN** an image is attached to the second post of a thread
- **THEN** the first and third posts have no image

#### Scenario: Thread-wide settings

- **WHEN** the language or the audience is changed while the third post is active
- **THEN** the summary line under the first post shows the change and the published thread carries it for every post

#### Scenario: Entry points seed the first post

- **WHEN** the composer is opened as a reply, a quote, a mention from a profile, or from shared text or a shared image
- **THEN** that content is on the first post

### Requirement: Actions act on the active post

Exactly one post SHALL be active: the one holding the cursor. Toolbar actions (photo, GIF, video), the top-bar counter and mention suggestions SHALL act on the active post. An action raised from a post's own content (remove an image, edit alt text, remove a quote or card, retry an upload) SHALL act on that post. Making another post active SHALL close the mention suggestions and cancel their pending query.

#### Scenario: Toolbar acts on the active post

- **WHEN** a thread has three posts, the second is active and an image is added from the toolbar
- **THEN** the image is attached to the second post only

#### Scenario: Counter follows the active post

- **WHEN** the active post changes from the first to the third
- **THEN** the top-bar counter shows the third post's count

#### Scenario: Switching posts closes suggestions

- **WHEN** mention suggestions are showing for one post and another post is tapped
- **THEN** the suggestions close

### Requirement: Single-post and edit modes are unchanged by threads

A composer with one post SHALL look and behave as it did before threads, apart from the add action. Edit mode SHALL stay a single post with no add action and no post menu.

#### Scenario: Single post is unchanged

- **WHEN** the composer is opened for a new post
- **THEN** it shows one post and no thread controls other than the add action

#### Scenario: Edit mode

- **WHEN** the composer is opened to edit a post
- **THEN** no add action and no post menu are shown

### Requirement: Posts are added from the floating toolbar

The floating toolbar SHALL end with an "Add another post" action, separated from the other actions, using the Material Symbols `post_add` glyph. It SHALL insert an empty post directly after the active post, make it active and move focus to it. It SHALL be disabled at 25 posts and while submitting, and hidden in edit mode.

#### Scenario: Insert after the active post

- **WHEN** a thread has posts A, B, C with A active and the add action is tapped
- **THEN** the thread is A, new, B, C and the new post has focus

#### Scenario: Cap

- **WHEN** the thread has 25 posts
- **THEN** the add action is disabled

### Requirement: The active post has a menu to move or delete it

When the thread has two or more posts, the active post SHALL show a ⋮ menu with Move up, Move down and Delete post. Move up SHALL be disabled on the first post and Move down on the last. A moved post SHALL keep everything it holds and stay active. The last remaining post cannot be deleted.

#### Scenario: Move

- **WHEN** Move up is chosen on the third post of a thread
- **THEN** it becomes the second post with its text, media and quote, and stays active

#### Scenario: Ends

- **WHEN** the menu is opened on the first post
- **THEN** Move up is disabled

### Requirement: Deleting a post asks first and releases what it held

Deleting a post that has content SHALL ask for confirmation through the composer's data-driven dialog; an empty post SHALL be removed at once. Deleting a post SHALL cancel its video upload, link and quote fetches and delete media copies it owns, and nothing that finishes later for that post SHALL change the composer.

#### Scenario: Delete with content

- **WHEN** Delete post is chosen on a post that has text
- **THEN** a confirmation is shown, and the post is removed only when it is accepted

#### Scenario: Delete an empty post

- **WHEN** Delete post is chosen on an empty post
- **THEN** it is removed without a confirmation

#### Scenario: Delete during an upload

- **WHEN** a post whose video is still uploading is deleted
- **THEN** the upload is cancelled and its later result changes nothing

### Requirement: Focus moves to a neighbour when the active post is deleted

When the active post is deleted, the previous post SHALL become active with the cursor at the end of its text, or the new first post when the first was deleted.

#### Scenario: Focus after delete

- **WHEN** the active second post of three is deleted
- **THEN** the first post is active with the cursor at the end of its text

#### Scenario: First post deleted

- **WHEN** the active first post of three is deleted
- **THEN** the post that is now first is active

### Requirement: A thread is posted only when every post is ready

The Post action SHALL be enabled only when every post has content, is within both text limits, has alt text on every photo of a gallery, has any quote loaded and quotable, and has any video fully uploaded, and the thread-level rules hold (reply target loaded and replyable, nothing in flight, no draft media held on another device).

#### Scenario: One empty post blocks the thread

- **WHEN** the second of three posts is empty
- **THEN** the Post action is disabled

#### Scenario: Unfinished upload on any post

- **WHEN** the third post's video is still uploading
- **THEN** the Post action is disabled

### Requirement: A post that blocks posting can be found

A post that is not active and is over a text limit SHALL show its own count in the error colour.

#### Scenario: Blocking post is findable

- **WHEN** the first post is over the limit and the third post is active
- **THEN** the first post shows its count in the error colour

### Requirement: Posting hands the thread over as one unit

Posting SHALL hand the whole thread to the outgoing store as one unit, in order, with the thread's languages, audience and reply target, and close the composer. A thread with a reply target SHALL send no audience.

#### Scenario: Submit

- **WHEN** Post is tapped on a valid three-post thread
- **THEN** the outgoing store receives one thread of three posts in order and the composer closes

#### Scenario: Reply thread

- **WHEN** Post is tapped on a thread that replies to a post
- **THEN** the thread is handed over with its reply target and no audience

### Requirement: A thread's layout shows what is shared and what is active

In a thread, a line SHALL join the posts' avatars, the author name SHALL show on the first post only, and the language and audience summary SHALL show once under the first post. Posts that are not active SHALL be de-emphasised by text colour, not by reduced opacity.

#### Scenario: Summary shown once

- **WHEN** a three-post thread is shown
- **THEN** the language and audience summary appears under the first post only

### Requirement: A thread is announced to assistive technology

Each post's field SHALL be announced as "Post i of N" when the thread has more than one post, and the Post action SHALL be announced as posting a thread of N.

#### Scenario: Field announcement

- **WHEN** the second of three posts takes focus with a screen reader on
- **THEN** it is announced as post 2 of 3

### Requirement: A thread scrolls inside the composer's container

Below 840dp the thread SHALL scroll in the full-screen composer with the toolbar riding the keyboard. From 840dp it SHALL scroll inside the dialog card with the toolbar at the card's bottom edge.

#### Scenario: Tablet

- **WHEN** a thread taller than the dialog card is shown at 840dp or wider
- **THEN** the thread scrolls inside the card and the toolbar stays at the card's bottom edge

### Requirement: The composer saves and opens thread drafts

Saving SHALL send every post of the thread with the thread's languages and audience. Opening a thread draft SHALL replace the composer's posts with one per draft post, cancelling whatever the previous posts had in flight. A post's video SHALL be left out of a saved draft without a prompt, and a thread that replies to a post cannot be saved, as for a single post.

#### Scenario: Save and reopen

- **WHEN** a three-post thread is saved as a draft and opened again
- **THEN** the composer shows the three posts in order with their text, images, quotes and links

#### Scenario: Reply thread

- **WHEN** a thread that replies to a post is closed
- **THEN** saving as a draft is not offered

### Requirement: The composer tracks where each draft post came from

Each post SHALL remember which draft post it was opened from, and after a successful save that link SHALL be reset to the saved order. When a save fails because the draft changed elsewhere, the composer SHALL tell the user, keep everything typed, and let go of the draft so the next save creates a new one.

#### Scenario: Reordered then saved twice

- **WHEN** an opened thread draft is reordered, saved, and saved again unchanged
- **THEN** the second save writes the posts in the same order as the first

#### Scenario: Changed elsewhere

- **WHEN** a save fails with the "changed elsewhere" error and the user saves again
- **THEN** a new draft is created and the other draft is left as it is

## MODIFIED Requirements

### Requirement: Character limit is enforced at 300 Unicode extended grapheme clusters

The system SHALL count each post's characters as Unicode extended grapheme clusters (`MAX_GRAPHEMES = 300`) using `java.text.BreakIterator.getCharacterInstance()`, and SHALL also count the text's UTF-8 bytes (`MAX_TEXT_BYTES = 3000`). A post is over the limit when it exceeds either. The Post button MUST be disabled when any post is over the limit or has no content. Submission MUST NOT silently truncate text.

#### Scenario: Counter matches grapheme count for emoji input

- **WHEN** the user enters a string containing a ZWJ-joined emoji sequence whose `String.length` is 11 UTF-16 units but whose grapheme count is 1
- **THEN** that post's grapheme count SHALL equal 1, not 11

#### Scenario: Post button disabled when over limit

- **WHEN** any post is over the limit
- **THEN** the rendered Post button has `enabled == false` and dispatching `Submit` is a no-op

#### Scenario: Post button disabled when empty

- **WHEN** a post's text is blank and it has no attachment, GIF, video or loaded quote, and the submit status is idle
- **THEN** the Post button has `enabled == false`

#### Scenario: Within graphemes but over bytes

- **WHEN** a post holds 300 ZWJ family-emoji sequences (300 graphemes, 7,500 UTF-8 bytes)
- **THEN** the post is over the limit and the Post button has `enabled == false`

#### Scenario: Submission preserves full text

- **WHEN** a post's text is exactly 300 graphemes (boundary, not over) within 3,000 bytes and `Submit` succeeds
- **THEN** the published record has `text` equal to the field's text byte-for-byte with no truncation

### Requirement: Composer text input is owned by Compose `TextFieldState`

`ComposerViewModel` SHALL hold one `TextFieldState` per post and expose it by post id; that state is the canonical text of the post. `ComposerScreen` MUST use the state-based text field overload for every post (`BasicTextField(state = …)` in the borderless `ComposerTextField`). Legacy `value`/`onValueChange` overloads SHALL NOT be used. `ComposerState` and its per-post state MUST NOT contain a `text` field, and `ComposerEvent` MUST NOT contain a `TextChanged` variant.

#### Scenario: Screen wires TextFieldState directly

- **WHEN** `ComposerScreenContent` renders a post's text field
- **THEN** the call SHALL pass that post's `TextFieldState` as `state` and SHALL NOT pass `value` / `onValueChange` parameters

#### Scenario: One text state per post

- **WHEN** a thread has three posts
- **THEN** the ViewModel holds three distinct `TextFieldState` instances, and removing a post releases its instance

#### Scenario: TextChanged event is removed from the contract

- **WHEN** `ComposerEvent` is searched for variants matching the substring "TextChanged"
- **THEN** there SHALL be zero matches

#### Scenario: Composer state does not mirror the text

- **WHEN** `ComposerState` and the per-post state are inspected for fields named `text` of type `String` or `CharSequence`
- **THEN** there SHALL be zero matches

### Requirement: The drafts list shows, pages and deletes drafts

The drafts list SHALL be driven by a `DraftsViewModel` extending `MviViewModel` with a sealed `DraftsLoadStatus`. It SHALL reload each time it is opened, show drafts newest first with up to two lines of text, the last-saved time and what each carries, load further pages at the end of the list, and ask in the row before deleting. A draft that is not openable SHALL show its reason, MUST NOT load when tapped and SHALL stay deletable. The list MUST NOT be a navigation route or use an event bus.

#### Scenario: First open

- **WHEN** the drafts list is opened
- **THEN** the first page is requested and its drafts are shown newest first

#### Scenario: Delete

- **WHEN** the bin on a row is tapped and the confirmation is accepted
- **THEN** the draft is deleted through `DraftRepository` and the row is removed

#### Scenario: Delete cancelled

- **WHEN** the confirmation is dismissed
- **THEN** no request is made and the row stays

#### Scenario: The question is asked in the row

- **WHEN** the bin on a row is tapped
- **THEN** that row shows the question with `Cancel` and `Delete` in place of the draft, and no dialog is opened over the list

#### Scenario: One row asks at a time

- **WHEN** a row is asking and the bin on another row is tapped
- **THEN** the first row shows its draft again and the second row asks

#### Scenario: A question left open

- **WHEN** the list is closed while a row is asking and then opened again
- **THEN** no row is asking

#### Scenario: Wide window

- **WHEN** the drafts button is tapped while the composer sits in a dialog card or pane
- **THEN** the list replaces the composer's content with a top bar and a way back, no second card or dialog is shown, and going back shows the post as it was

#### Scenario: Thread draft

- **WHEN** a draft with four posts is listed
- **THEN** its row shows the first post's text and "Thread · 4 posts", and tapping it opens the thread in the composer

#### Scenario: Thread draft over the cap

- **WHEN** a draft with 26 posts is listed
- **THEN** its row reads "Thread · 26 posts" with the hint line, tapping it does nothing, and its bin works

#### Scenario: No drafts

- **WHEN** the first page comes back empty
- **THEN** the list shows "No drafts yet. Close a post you've started to save it here."

#### Scenario: Load fails

- **WHEN** the first page fails to load
- **THEN** an error with a retry action is shown, and retrying requests the first page again

#### Scenario: More pages

- **WHEN** the end of the list is reached and the last response carried a cursor
- **THEN** the next page is requested and appended
