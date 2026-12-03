# Spec Delta

## Purpose

Defines how Nubecita responds to a hardware keyboard and a mouse on large screens and desktop windows, so the app meets Google Play's Tier 3 and Tier 2 adaptive input guidelines without changing touch behaviour.

## ADDED Requirements

### Requirement: Enter sends a direct message from a hardware keyboard

In a direct-message conversation, pressing Enter on a hardware keyboard SHALL send the message when sending is enabled. Shift+Enter SHALL insert a line break. Releasing a key SHALL never send. When sending is disabled, Enter SHALL insert a line break. An Enter that confirms text the input method is still composing SHALL NOT send. Soft-keyboard behaviour SHALL be unchanged.

#### Scenario: Enter sends

- **WHEN** the message field has text and the user presses Enter on a hardware keyboard
- **THEN** the message is sent and the field is cleared

#### Scenario: Shift+Enter adds a line

- **WHEN** the user presses Shift+Enter in the message field
- **THEN** a line break is inserted and nothing is sent

#### Scenario: Enter confirming a composition does not send

- **WHEN** the input method is still composing text (for example Japanese or Pinyin candidates) and the user presses Enter to confirm it
- **THEN** the composition is confirmed in the field and nothing is sent

#### Scenario: Enter with an empty field does not send

- **WHEN** the message field is empty and the user presses Enter
- **THEN** nothing is sent

### Requirement: Esc exits the current surface one level at a time

Pressing Esc on a hardware keyboard SHALL act as Back for the current surface. In search, the first Esc SHALL clear and collapse the query; after that, Esc SHALL do what Back does there. When a text field holds focus, a press MAY only release that focus, and the next press SHALL go back. Esc SHALL close the media viewer and exit fullscreen video. A single Esc press SHALL never go back more than one level.

#### Scenario: Esc clears search first

- **WHEN** the search field has a query and the user presses Esc
- **THEN** the query is cleared and the search field collapses, and the screen is not popped

#### Scenario: Esc closes the media viewer

- **WHEN** the media viewer is open and the user presses Esc
- **THEN** the media viewer closes and the screen beneath it is shown

### Requirement: Right-click opens a post's overflow menu

A secondary-button click on a post card SHALL open the same overflow menu as the card's overflow button. When the host provides no overflow actions, a right-click SHALL do nothing.

#### Scenario: Right-click on a post

- **WHEN** the user right-clicks a post card that has overflow actions
- **THEN** the post's overflow menu opens

#### Scenario: Right-click on a post without overflow actions

- **WHEN** the user right-clicks a post card whose host provides no overflow actions
- **THEN** no menu opens and nothing else happens

### Requirement: Ctrl and the mouse wheel zoom images

In the media viewer, scrolling the mouse wheel while Ctrl is held SHALL zoom the image around the pointer: away from the user zooms in, toward the user zooms out. Scrolling without Ctrl SHALL keep its current behaviour.

#### Scenario: Ctrl+wheel zooms in

- **WHEN** an image is open in the media viewer and the user scrolls up with Ctrl held
- **THEN** the image zooms in around the pointer

### Requirement: Keyboard focus moves into a newly shown pane

When a detail pane is shown beside a list in response to keyboard input, keyboard focus SHALL move into the new pane. In touch mode focus SHALL NOT move, so folding, unfolding or rotating never expands a search field or opens the keyboard on its own.

#### Scenario: Opening a thread with the keyboard

- **WHEN** a keyboard user selects a post in the list pane on a two-pane window
- **THEN** the thread opens in the detail pane and keyboard focus is inside it

#### Scenario: Touch users are unaffected

- **WHEN** a touch user unfolds the device on the Search tab
- **THEN** no field gains focus and the soft keyboard does not open

### Requirement: Interactive controls show hover and focus states and meet target size

Every custom interactive control SHALL show a hover state under a mouse pointer and a visible focus indicator under keyboard focus, and SHALL have a touch target of at least 48dp by 48dp.

#### Scenario: Focus ring on a custom control

- **WHEN** a custom interactive control receives keyboard focus
- **THEN** a visible focus indicator is drawn on it
