# Spec Delta

## MODIFIED Requirements

### Requirement: Discard confirmation follows the M3 full-screen-dialog discard pattern

The system SHALL show a confirmation when back is pressed on a non-empty composition, unless it is a draft unchanged since it was loaded or last saved, which closes without asking. The confirmation offers `Cancel` and `Discard`, plus `Save draft` when the composer is not a reply. Back-press MUST be ignored while `submitStatus` is `Submitting` or `SavingDraft`. The card uses `BasicAlertDialog` when the composer fills the window and `Popup` inside a container, so there is one scrim layer.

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

- **WHEN** the composer fills the window (any window narrower than 840dp, such as a 704dp unfolded foldable)
- **THEN** the rendered confirmation uses `androidx.compose.material3.BasicAlertDialog` wrapping a custom-content card styled with `AlertDialogDefaults` (`shape`, `containerColor`, `tonalElevation`)

#### Scenario: Compose primitive at Medium/Expanded is `Popup`, not `Dialog`

- **WHEN** the composer is shown inside the adaptive dialog card or a pane narrower than the window
- **THEN** the rendered confirmation uses `androidx.compose.ui.window.Popup` wrapping an M3 `Surface`-based dialog card, and does NOT use `androidx.compose.material3.BasicAlertDialog`, `androidx.compose.material3.AlertDialog`, or `androidx.compose.ui.window.Dialog`

#### Scenario: Visible scrim density matches the M3 single-dim spec

- **WHEN** the discard confirmation is shown overlaid on the composer at any width class
- **THEN** the visible scrim covering the area outside the confirmation card is exactly one M3 scrim layer in luminance — equivalent to the composer's solo scrim inside a container, or the `BasicAlertDialog`'s solo scrim when the composer fills the window — and does NOT visibly darken further when the confirmation appears inside a container (which would indicate two stacked Dialog scrims)

#### Scenario: Back-press ignored while submitting

- **WHEN** `state.submitStatus == ComposerSubmitStatus.Submitting` and the system back-press is received
- **THEN** no confirmation is shown and `LocalMainShellNavState` is not mutated

#### Scenario: Back-press ignored while saving a draft

- **WHEN** `state.submitStatus == ComposerSubmitStatus.SavingDraft` and the system back-press is received
- **THEN** no confirmation is shown and the composer stays open

## ADDED Requirements

### Requirement: Adaptive container — full-screen route below 840dp, centered Dialog from 840dp

The system SHALL register `ComposerRoute` for a new post with the adaptive-dialog navigation metadata, and every push site SHALL use a plain navigation push with no width check. Below 840dp window width the composer SHALL render full-screen as a normal route; from 840dp it SHALL render as a centered dialog card capped at 640dp wide over a scrim, with the screen beneath it kept composed.

#### Scenario: A 704dp window opens the composer full-screen

- **WHEN** the window is 704dp wide and the Feed FAB is tapped
- **THEN** the composer fills the window as a full-screen route

#### Scenario: An 840dp window opens the composer as a dialog

- **WHEN** the window is 840dp wide or wider and the Feed FAB is tapped
- **THEN** the composer renders inside a centered card no wider than 640dp over a scrim, and the Feed beneath it stays composed

#### Scenario: Compact launches via NavDisplay push

- **WHEN** the window is narrower than 600dp and the Feed FAB is tapped
- **THEN** a `ComposerRoute` is pushed and the composer fills the window

### Requirement: Composer surfaces follow the composer's container

The composer's discard confirmation, drafts list, and audience, language and GIF pickers SHALL choose their presentation by whether the composer fills the window, never by window size class.

#### Scenario: Pickers follow the composer's container

- **WHEN** the composer fills a 704dp window and the user opens the drafts list
- **THEN** the drafts list opens as a sheet over the composer, as it does on a phone

#### Scenario: Pickers inside the dialog card stay in the card

- **WHEN** the composer is in the dialog card on a 900dp window and the user opens the drafts list
- **THEN** the drafts list replaces the composer's content inside the same card and adds no extra layer

## REMOVED Requirements

### Requirement: Adaptive container — full-screen route on Compact, centered Dialog on Medium/Expanded

**Reason**: Described a launcher-and-overlay design the composer no longer uses (it moved to the shared adaptive-dialog scene strategy in `nubecita-11st`), and its 600dp Medium-width dialog is replaced by the 840dp cutoff.

**Migration**: Superseded by "Adaptive container — full-screen route below 840dp, centered Dialog from 840dp". Push sites already use a plain `navState.add(ComposerRoute(...))`.
