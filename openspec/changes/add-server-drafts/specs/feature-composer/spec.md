## ADDED Requirements

### Requirement: A new post or quote can be saved as a draft from the close dialog

When a composer that is not a reply is closed with content, the confirmation SHALL be titled "Save this post as a draft?" and offer `Cancel`, `Discard` and `Save draft`, with `Save draft` last and emphasised. `Save draft` SHALL show the composer as busy, save through `DraftRepository`, and close the composer only when the save succeeds. A failed save MUST leave the composer open with the post intact. Saving is never automatic.

#### Scenario: Save succeeds

- **WHEN** the user closes a new post with text and taps `Save draft`
- **THEN** `DraftRepository.save` is called once with the composer's content, and the composer closes after it succeeds

#### Scenario: Save fails

- **WHEN** the save returns `DraftError.LimitReached`
- **THEN** the composer stays open with its text and attachments, and the draft-limit message is shown

#### Scenario: Video attached

- **WHEN** the composer holds a video and the close dialog is shown
- **THEN** the dialog includes the line that the video won't be saved

#### Scenario: Second tap while saving

- **WHEN** `Save draft` is dispatched while a save is in flight
- **THEN** no second request is made

#### Scenario: Reply

- **WHEN** a reply with text is closed
- **THEN** the dialog offers only `Cancel` and `Discard`

#### Scenario: Post too long

- **WHEN** the text is over 1000 graphemes and `Save draft` is tapped
- **THEN** no request is made and "This post is too long to save as a draft." is shown

#### Scenario: Any other failure

- **WHEN** the save fails for a reason other than the draft limit or the length
- **THEN** "Couldn't save the draft." is shown and the composer stays open

### Requirement: The top bar holds the drafts button

`ComposerScreen`'s top app bar SHALL show a drafts icon button beside the character counter when the composer is not a reply, and MUST NOT show it in reply mode. The button SHALL open the drafts list as a bottom sheet below the medium width breakpoint and, at or above it, in place of the composer's content inside the same surface, and SHALL be disabled while the composer is submitting or saving.

#### Scenario: New post

- **WHEN** the composer is opened for a new post or a quote
- **THEN** the drafts button is shown next to the counter

#### Scenario: Reply

- **WHEN** the composer is opened with a `replyToUri`
- **THEN** no drafts button is shown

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

- **WHEN** the drafts button is tapped at or above the medium width breakpoint
- **THEN** the list replaces the composer's content with a top bar and a way back, no second card or dialog is shown, and going back shows the post as it was

#### Scenario: Thread draft

- **WHEN** a draft with four posts is listed
- **THEN** its row reads "Thread · 4 posts" with the hint line, tapping it does nothing, and its bin works

#### Scenario: No drafts

- **WHEN** the first page comes back empty
- **THEN** the list shows "No drafts yet. Close a post you've started to save it here."

#### Scenario: Load fails

- **WHEN** the first page fails to load
- **THEN** an error with a retry action is shown, and retrying requests the first page again

#### Scenario: More pages

- **WHEN** the end of the list is reached and the last response carried a cursor
- **THEN** the next page is requested and appended

### Requirement: Opening a draft loads it into the open composer

Picking an openable draft SHALL replace the composer's text, languages, audience, quoted post, link, and attachments with the draft's, and remember the draft's id. If the composer holds content that is not an unchanged draft, the composer SHALL first ask "Replace the post you've started?" with `Cancel`, `Discard and open` and `Save and open`; `Save and open` SHALL load the picked draft only after the current content was saved.

#### Scenario: Empty composer

- **WHEN** a draft is picked while the composer is empty
- **THEN** the draft's content is loaded with no dialog

#### Scenario: Composer has content

- **WHEN** a draft is picked while the composer holds unsaved text
- **THEN** the replace dialog is shown, and `Cancel` leaves the composer as it was

#### Scenario: Only a video to lose

- **WHEN** a draft is picked while the composer holds a video and nothing a draft can keep
- **THEN** the replace dialog offers `Cancel` and `Discard and open` only

#### Scenario: Save and open fails

- **WHEN** `Save and open` is chosen and the save fails
- **THEN** the picked draft is not loaded and the composer's content is unchanged

### Requirement: A composer opened from a draft updates and consumes that draft

In a composer that was loaded from a draft, `Save draft` SHALL update that draft, closing with no changes SHALL close without a dialog, and `Post` SHALL pass the draft's id on the outgoing post so the draft is deleted once the post is sent. Deleting the loaded draft from the list SHALL make the composer forget its id while keeping its content.

#### Scenario: Save again

- **WHEN** a loaded draft is edited and saved
- **THEN** `DraftRepository.save` is called with that draft's id

#### Scenario: Close unchanged

- **WHEN** a loaded draft is closed without any change
- **THEN** the composer closes and no dialog is shown

#### Scenario: Video attached to a loaded draft

- **WHEN** a video is attached to a loaded draft and the composer is closed
- **THEN** the close confirmation is shown, although a draft cannot hold the video

#### Scenario: Loaded draft deleted from the list

- **WHEN** the draft the composer was loaded from is deleted from the drafts list
- **THEN** the composer forgets the draft, drops the images that came from it, and keeps its text and anything added since

#### Scenario: Post

- **WHEN** a loaded draft is posted
- **THEN** the `PostDraft` handed to `OutgoingPostStore` carries the draft's id

### Requirement: A restored link is kept exactly as saved

The composer SHALL hold a draft's link URL apart from its preview. A preview fetch that fails, returns nothing or returns a different URL MUST NOT change the held URL, and text scanning MUST NOT replace it. Saving again SHALL send the URL back unchanged unless the user removed the card. A URL recognised as a GIF SHALL be shown as a GIF without a preview fetch.

#### Scenario: Preview unavailable

- **WHEN** a draft with a link is opened while offline and saved again
- **THEN** the saved draft carries the same link URL

#### Scenario: GIF

- **WHEN** a draft whose link is a GIF URL is opened
- **THEN** the GIF is shown and no link-preview request is made

#### Scenario: Card removed

- **WHEN** the user removes the restored card and saves
- **THEN** the saved draft has no link

#### Scenario: Posting without a preview

- **WHEN** a restored link that has no preview is posted
- **THEN** a GIF URL is posted the way a picked GIF is, and any other link is posted as a card titled with its URL

#### Scenario: Preview rewrites the URL

- **WHEN** the preview fetch returns a different URL than the draft's
- **THEN** saving again still sends the draft's original URL

### Requirement: The composer shows where a draft's images are

When a loaded draft has media on another device, the composer SHALL show a notice naming the count and the device with a `Remove them` action, MUST disable adding media and `Post`, and SHALL save the draft with that media untouched until `Remove them` is used. When images saved on this device are missing, the composer SHALL say how many and drop them from the draft on the next save.

#### Scenario: Images on another device

- **WHEN** a draft with two images saved on "Google Pixel 8" is opened
- **THEN** the notice is shown, `Post` and the attach actions are disabled, and saving sends the two image references back unchanged

#### Scenario: Remove them

- **WHEN** `Remove them` is tapped and the draft is saved
- **THEN** the saved draft has no media, and `Post` and the attach actions work

#### Scenario: Images gone

- **WHEN** a draft saved on this device with three images is opened after one file was removed
- **THEN** two images are restored with their alt text and the notice says one image is no longer on this device

### Requirement: Composer confirmation dialogs render a data-driven action list

Composer confirmation dialogs SHALL render their actions from a list parameter (`ImmutableList<ComposerDialogAction>`) rather than hard-coded button slots, and take a title and an optional message. The close confirmation MUST supply `Cancel` and `Discard` in reply mode and `Cancel`, `Discard`, `Save draft` otherwise, identically at Compact and Medium/Expanded. An action MAY be destructive or emphasised.

#### Scenario: Action set is data-driven

- **WHEN** the source of the discard confirmation dialog is inspected
- **THEN** its actions are rendered from an iterable / list parameter (e.g. `actions: ImmutableList<ComposerDialogAction>`) rather than hard-coded `confirmButton` / `dismissButton` slots

#### Scenario: Reply mode has two actions

- **WHEN** the close confirmation is rendered for a reply
- **THEN** the rendered action list contains exactly two items: `Cancel` and `Discard`

#### Scenario: A new post has three actions

- **WHEN** the close confirmation is rendered for a new post or a quote
- **THEN** the rendered action list is `Cancel`, `Discard`, `Save draft`, in that order, with `Save draft` emphasised

#### Scenario: Same action list drives both renderings

- **WHEN** the same `ImmutableList<ComposerDialogAction>` is passed into the discard confirmation at Compact and at Medium/Expanded
- **THEN** the rendered actions, their labels, their order, and their `onClick` lambdas are identical across both width classes — only the wrapping Compose primitive differs (`BasicAlertDialog` vs. `Popup`)

## MODIFIED Requirements

### Requirement: Submission lifecycle is modeled as a sealed status sum

The system SHALL declare `sealed interface ComposerSubmitStatus` with variants `Idle`, `Submitting`, `SavingDraft`, `Success`, and `Error(val cause: ComposerError)`. Reducer MUST NOT set multiple states simultaneously or introduce flat boolean mirrors. Submission transitions `Idle -> Submitting`, then `Success` or `Error(cause)`. Saving a draft transitions `Idle -> SavingDraft -> Idle`; `Submit` and `SaveDraft` MUST be ignored while the status is `SavingDraft` or `Submitting`.

#### Scenario: Submit transitions to Submitting

- **WHEN** `state.submitStatus == Idle`, `textFieldState.text == "hello"`, `state.isOverLimit == false`, and a `Submit` event is dispatched
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Submitting`

#### Scenario: Successful submission transitions to Success

- **WHEN** `state.submitStatus == Submitting` and the underlying `PostingRepository.createPost` returns `Result.success`
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Success`

#### Scenario: Failed submission transitions to Error with cause

- **WHEN** `state.submitStatus == Submitting` and `PostingRepository.createPost` returns `Result.failure(IOException(...))`
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Error(cause)` where `cause` is a typed `ComposerError` mapped from the exception

#### Scenario: Retry from Error replaces the error

- **WHEN** `state.submitStatus == ComposerSubmitStatus.Error(...)` and a `Submit` event is dispatched
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.Submitting` and the prior error is no longer observable in state

#### Scenario: Saving a draft is its own status

- **WHEN** `state.submitStatus == Idle` and a `SaveDraft` event is dispatched for a new post with content
- **THEN** the next state has `submitStatus == ComposerSubmitStatus.SavingDraft`, and a `Submit` event dispatched before the save finishes is ignored

### Requirement: Discard confirmation follows the M3 full-screen-dialog discard pattern

The system SHALL show a confirmation when back is pressed on a non-empty composition, unless it is a draft unchanged since it was loaded or last saved, which closes without asking. The confirmation offers `Cancel` and `Discard`, plus `Save draft` when the composer is not a reply. Back-press MUST be ignored while `submitStatus` is `Submitting` or `SavingDraft`. The card uses `BasicAlertDialog` on Compact width and `Popup` on Medium/Expanded width, so there is exactly one scrim layer.

#### Scenario: Confirmation appears for non-empty draft

- **WHEN** `textFieldState.text == "draft text"` and the system back-press is received
- **THEN** a `ComposerDiscardDialog` is shown overlaid on the composer with `Cancel` and `Discard` actions, plus `Save draft` when the composer is not a reply

#### Scenario: Cancel action dismisses the confirmation, keeps the composer

- **WHEN** the discard confirmation is shown and the user taps `Cancel`
- **THEN** the confirmation is dismissed, the composer remains visible, and `LocalMainShellNavState` is NOT mutated

#### Scenario: Discard action dismisses the composer

- **WHEN** the discard confirmation is shown and the user taps `Discard`
- **THEN** the composer is dismissed and nothing is saved

#### Scenario: Unchanged draft closes without asking

- **WHEN** a composer loaded from a draft is closed with no change to its content
- **THEN** no confirmation is shown and the composer is dismissed

#### Scenario: Compose primitive at Compact is `BasicAlertDialog`

- **WHEN** the source of `ComposerDiscardDialog` is inspected and the active `WindowWidthSizeClass` is `COMPACT`
- **THEN** the rendered confirmation uses `androidx.compose.material3.BasicAlertDialog` wrapping a custom-content card styled with `AlertDialogDefaults` (`shape`, `containerColor`, `tonalElevation`)

#### Scenario: Compose primitive at Medium/Expanded is `Popup`, not `Dialog`

- **WHEN** the source of `ComposerDiscardDialog` is inspected and the active `WindowWidthSizeClass` is `MEDIUM` or `EXPANDED`
- **THEN** the rendered confirmation uses `androidx.compose.ui.window.Popup` wrapping an M3 `Surface`-based dialog card, and does NOT use `androidx.compose.material3.BasicAlertDialog`, `androidx.compose.material3.AlertDialog`, or `androidx.compose.ui.window.Dialog`

#### Scenario: Visible scrim density matches the M3 single-dim spec

- **WHEN** the discard confirmation is shown overlaid on the composer at any width class
- **THEN** the visible scrim covering the area outside the confirmation card is exactly one M3 scrim layer in luminance — equivalent to the composer's solo scrim at Medium/Expanded, or the `BasicAlertDialog`'s solo scrim at Compact — and does NOT visibly darken further when the confirmation appears at Medium/Expanded (which would indicate two stacked Dialog scrims)

#### Scenario: Back-press ignored while submitting

- **WHEN** `state.submitStatus == ComposerSubmitStatus.Submitting` and the system back-press is received
- **THEN** no confirmation is shown and `LocalMainShellNavState` is not mutated

#### Scenario: Back-press ignored while saving a draft

- **WHEN** `state.submitStatus == ComposerSubmitStatus.SavingDraft` and the system back-press is received
- **THEN** no confirmation is shown and the composer stays open

## REMOVED Requirements

### Requirement: Top-bar action row reserves space for a future drafts entry point

**Reason**: The drafts button now exists; the reservation and its marker comment are replaced by "The top bar holds the drafts button".

**Migration**: Remove the `// reserved for drafts entry point` comment when adding the button.

### Requirement: `ComposerViewModel` constructor leaves room for a future `DraftRepository`

**Reason**: The constructor it pinned (`postingRepository`, `parentFetchSource`) no longer exists, and `DraftRepository` is now injected. Parameter order is not behaviour worth a requirement.

**Migration**: None. `DraftRepository` is added as a constructor parameter.

### Requirement: FAB component on launching surfaces is badge-wrappable

**Reason**: The rule existed only to allow a "drafts available" badge on the compose button. Drafts live on the server and there is no count without a network request on every feed open, so no badge will be added.

**Migration**: None. Launching surfaces keep their current button; the constraint on its type is lifted.

### Requirement: Discard confirmation dialog uses an extensible action set

**Reason**: It pinned exactly two actions. The close confirmation now has three for a new post or quote, and the same dialog serves the replace-post confirmation. Replaced by "Composer confirmation dialogs render a data-driven action list".

**Migration**: None. `ComposerDiscardDialog` keeps its `actions` list parameter and gains a title and an optional message.
