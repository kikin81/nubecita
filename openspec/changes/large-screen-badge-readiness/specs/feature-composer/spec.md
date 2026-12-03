# Spec Delta

## MODIFIED Requirements

### Requirement: Discard confirmation follows the M3 full-screen-dialog discard pattern

The system SHALL show a confirmation when back is pressed on a non-empty composition, unless it is a draft unchanged since it was loaded or last saved, which closes without asking. The confirmation offers `Cancel` and `Discard`, plus `Save draft` when the composer is not a reply. Back-press MUST be ignored while `submitStatus` is `Submitting` or `SavingDraft`. The card uses `BasicAlertDialog` for a full-screen composer and `Popup` inside a card or pane, so there is one scrim layer.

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

- **WHEN** the composer is a full-screen route (any window narrower than 840dp, such as a 704dp unfolded foldable, where it sits beside the navigation rail)
- **THEN** the rendered confirmation uses `androidx.compose.material3.BasicAlertDialog` wrapping a custom-content card styled with `AlertDialogDefaults` (`shape`, `containerColor`, `tonalElevation`)

#### Scenario: Compose primitive at Medium/Expanded is `Popup`, not `Dialog`

- **WHEN** the composer is shown inside the adaptive dialog card or a pane narrower than the window
- **THEN** the rendered confirmation uses `androidx.compose.ui.window.Popup` wrapping an M3 `Surface`-based dialog card, and does NOT use `androidx.compose.material3.BasicAlertDialog`, `androidx.compose.material3.AlertDialog`, or `androidx.compose.ui.window.Dialog`

#### Scenario: Visible scrim density matches the M3 single-dim spec

- **WHEN** the discard confirmation is shown overlaid on the composer at any width class
- **THEN** the visible scrim covering the area outside the confirmation card is exactly one M3 scrim layer in luminance — equivalent to the composer's solo scrim inside a container, or the `BasicAlertDialog`'s solo scrim when the composer is a full-screen route — and does NOT visibly darken further when the confirmation appears inside a container (which would indicate two stacked Dialog scrims)

#### Scenario: Back-press ignored while submitting

- **WHEN** `state.submitStatus == ComposerSubmitStatus.Submitting` and the system back-press is received
- **THEN** no confirmation is shown and `LocalMainShellNavState` is not mutated

#### Scenario: Back-press ignored while saving a draft

- **WHEN** `state.submitStatus == ComposerSubmitStatus.SavingDraft` and the system back-press is received
- **THEN** no confirmation is shown and the composer stays open

### Requirement: Composer language chip exposes a per-post BCP-47 override

The system SHALL expose the per-post language override through the floating toolbar's Language action and show the current language tags (localized display name or `"+N"` overflow) on the composer's summary line. Tapping the Language action opens a multi-select picker (`ModalBottomSheet` when the composer is a full-screen route, `Popup` when it sits in a dialog card or pane) with up to 3 selections from `BLUESKY_LANGUAGE_TAGS`. Dismissing without confirmation preserves previous state.

#### Scenario: Chip label reflects device-locale fallback when no override is set

- **GIVEN** `ComposerState.selectedLangs == null` and `ComposerViewModel.deviceLocaleTag == "en-US"`
- **WHEN** `ComposerScreen` renders
- **THEN** the summary line's language label is `"English"`

#### Scenario: Chip label reflects single explicit override

- **GIVEN** `ComposerState.selectedLangs == listOf("ja-JP")`
- **WHEN** `ComposerScreen` renders
- **THEN** the summary line's language label is `"Japanese"`

#### Scenario: Chip label shows overflow count for multi-language selection

- **GIVEN** `ComposerState.selectedLangs == listOf("en-US", "ja-JP", "es-MX")`
- **WHEN** `ComposerScreen` renders
- **THEN** the summary line's language label is `"English +2"`

#### Scenario: Cap-of-3 enforced as disabled checkboxes

- **GIVEN** the language picker is open and the user has checked 3 languages
- **WHEN** the user inspects an unchecked language row
- **THEN** that row's checkbox is rendered with `enabled = false`

#### Scenario: Picker dismiss without confirm leaves state unchanged

- **GIVEN** the language picker is open with `state.selectedLangs == null`, the user toggles two checkboxes inside the picker, and then taps `Cancel` (or drags the sheet down)
- **WHEN** the dismiss completes
- **THEN** `ComposerState.selectedLangs` is still `null`

#### Scenario: Submit with non-null selection passes it verbatim to createPost

- **GIVEN** `ComposerState.selectedLangs == listOf("ja-JP", "en-US")` and `Submit` succeeds
- **WHEN** `PostingRepository.createPost` is invoked
- **THEN** the call's `langs` parameter is `listOf("ja-JP", "en-US")`

#### Scenario: Submit with null selection falls back to repo's device-locale default

- **GIVEN** `ComposerState.selectedLangs == null` and `Submit` succeeds
- **WHEN** `PostingRepository.createPost` is invoked
- **THEN** the call's `langs` parameter is `null` (the repository's `LocaleProvider` then derives the device-locale default per `nubecita-wtq.12`'s contract)

#### Scenario: Picker on a medium-width window is a sheet

- **WHEN** the composer is a full-screen route on a 704dp window and the user taps the Language action
- **THEN** the picker opens as a `ModalBottomSheet`, as it does on a phone

### Requirement: Composer registers as an `@MainShell` Nav3 entry for Compact-width hosting

The system SHALL contribute the `ComposerRoute` entry via `@Provides @IntoSet @MainShell EntryProviderInstaller` in `:feature:composer:impl` without `@OuterShell`. It resolves `ComposerScreen` by passing `route` to `ComposerViewModel.Factory.create(route)` via assisted injection. This one entry hosts the composer inside `MainShell` at every width: full-screen below 840dp and, through its adaptive-dialog metadata, a dialog card from 840dp. There is no separate overlay.

#### Scenario: MainShell qualifier on the entry installer

- **WHEN** `:feature:composer:impl` Hilt modules are inspected
- **THEN** exactly one `EntryProviderInstaller` provider exists, qualified with `@MainShell` and not with `@OuterShell`

#### Scenario: Tab-internal push lands the composer at Compact

- **WHEN** the active `WindowWidthSizeClass` is `COMPACT` and code inside `MainShell` invokes `LocalMainShellNavState.current.add(ComposerRoute())`
- **THEN** the inner `NavDisplay` resolves the entry and renders `ComposerScreen` filling the pane

#### Scenario: The same entry is the dialog from 840dp

- **WHEN** the window is 840dp wide or wider and code inside `MainShell` invokes `LocalMainShellNavState.current.add(ComposerRoute())`
- **THEN** the same entry renders `ComposerScreen` inside the adaptive dialog card

### Requirement: The top bar holds the drafts button

`ComposerScreen`'s top app bar SHALL show a drafts icon button beside the character counter when the composer is not a reply, and MUST NOT show it in reply mode. The button SHALL open the drafts list as a bottom sheet when the composer is a full-screen route and, when it sits in a dialog card or pane, in place of the composer's content inside the same surface, and SHALL be disabled while the composer is submitting or saving.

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

- **WHEN** the drafts button is tapped while the composer sits in a dialog card or pane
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

## ADDED Requirements

### Requirement: Adaptive container — full-screen route below 840dp, centered Dialog from 840dp

The system SHALL register `ComposerRoute` for a new post with the adaptive-dialog navigation metadata, and every push site SHALL use a plain navigation push with no width check. Below 840dp window width the composer SHALL render full-screen as a normal route; from 840dp it SHALL render as a centered dialog card capped at 640dp wide over a scrim, with the screen beneath it kept composed.

#### Scenario: A 704dp window opens the composer full-screen

- **WHEN** the window is 704dp wide and the Feed FAB is tapped
- **THEN** the composer opens as a full-screen route beside the navigation rail, with no card and no scrim

#### Scenario: An 840dp window opens the composer as a dialog

- **WHEN** the window is 840dp wide or wider and the Feed FAB is tapped
- **THEN** the composer renders inside a centered card no wider than 640dp over a scrim, and the Feed beneath it stays composed

#### Scenario: Compact launches via NavDisplay push

- **WHEN** the window is narrower than 600dp and the Feed FAB is tapped
- **THEN** a `ComposerRoute` is pushed and the composer fills the window

### Requirement: Composer surfaces follow the composer's container

The composer's discard confirmation, drafts list, and audience, language and GIF pickers SHALL choose their presentation by whether the composer is a full-screen route or sits in a dialog card or pane, never by window size class. A full-screen route beside the navigation rail is narrower than the window and SHALL still count as full-screen.

#### Scenario: Pickers follow the composer's container

- **WHEN** the composer is a full-screen route beside the navigation rail on a 704dp window and the user opens the drafts list
- **THEN** the drafts list opens as a sheet over the composer, as it does on a phone

#### Scenario: Pickers inside the dialog card stay in the card

- **WHEN** the composer is in the dialog card on a 900dp window and the user opens the drafts list
- **THEN** the drafts list replaces the composer's content inside the same card and adds no extra layer

## REMOVED Requirements

### Requirement: Adaptive container — full-screen route on Compact, centered Dialog on Medium/Expanded

**Reason**: Described a launcher-and-overlay design the composer no longer uses (it moved to the shared adaptive-dialog scene strategy in `nubecita-11st`), and its 600dp Medium-width dialog is replaced by the 840dp cutoff.

**Migration**: Superseded by "Adaptive container — full-screen route below 840dp, centered Dialog from 840dp". Push sites already use a plain `navState.add(ComposerRoute(...))`.
