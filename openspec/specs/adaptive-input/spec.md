# adaptive-input Specification

## Purpose

Defines how Nubecita responds to a hardware keyboard and a mouse on large screens and desktop windows, so the app meets Google Play's Tier 3 and Tier 2 adaptive input guidelines without changing touch behaviour.

## Requirements

### Requirement: Enter sends a direct message from a hardware keyboard

In a direct-message conversation, pressing Enter on a hardware keyboard SHALL send the message when sending is enabled. Shift+Enter SHALL insert a line break. Releasing a key SHALL never send. When sending is disabled, Enter SHALL insert a line break. A held Enter SHALL send once and its repeats SHALL type nothing. An Enter that confirms text the input method is still composing SHALL NOT send. Soft-keyboard behaviour SHALL be unchanged.

#### Scenario: Enter sends

- **WHEN** the message field has text and the user presses Enter on a hardware keyboard
- **THEN** the message is sent and the field is cleared

#### Scenario: Shift+Enter adds a line

- **WHEN** the user presses Shift+Enter in the message field
- **THEN** a line break is inserted and nothing is sent

#### Scenario: Enter confirming a composition does not send

- **WHEN** the input method is still composing text (for example Japanese or Pinyin candidates) and the user presses Enter to confirm it
- **THEN** the composition is confirmed in the field and nothing is sent

#### Scenario: A held Enter sends once

- **WHEN** the message field has text and the user holds Enter until it repeats
- **THEN** one message is sent and the emptied field holds no line breaks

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

### Requirement: Interactive controls show a hover state and meet target size

Every custom interactive control SHALL show a hover state under a mouse pointer. Its touch target SHALL be at least 48dp by 48dp, from its own size or Compose's minimum touch target, with one exception: a post's action cells share the card's width, so in a narrow card (a list pane about 250dp wide) each cell is narrower than 48dp and its count gives way to the icon.

#### Scenario: Hover on a custom control

- **WHEN** a mouse pointer rests on a custom interactive control
- **THEN** the control shows its hover state

#### Scenario: Action cells in a narrow card

- **WHEN** a post card is laid out about 250dp wide
- **THEN** all six action cells stay on screen, each showing at least its icon, and may be narrower than 48dp

### Requirement: A focused control shows a visible focus indicator

A control that holds keyboard focus SHALL draw a visible focus indicator, beyond the ripple's faint focus layer. This covers the focusable things inside a post (the card, avatar, author line, links, Translate chip, images and action cells), the conversation's send button, the media viewer's author row, caption and controls, and the video player's controls including its centre play / pause button. Touch SHALL never draw it.

#### Scenario: Focus ring on a post's avatar

- **WHEN** keyboard focus moves onto a post's avatar
- **THEN** a ring is drawn around the avatar

#### Scenario: Focus ring on the send button

- **WHEN** Tab moves focus from the message field to the send button
- **THEN** a ring is drawn around the send button

#### Scenario: No ring from touch

- **WHEN** the user taps a control with a finger
- **THEN** no focus ring is drawn

#### Scenario: A ring does not outlive its post

- **WHEN** a post whose avatar holds keyboard focus is removed from the list
- **THEN** no other post in the list draws a ring it was not given

### Requirement: Hardware keys control video playback

In the fullscreen video player and the vertical video feed, Space, K and Play/Pause SHALL toggle playback; Play SHALL play; Pause and Stop SHALL pause; Left, J and Rewind SHALL seek back and Right, L and Fast-forward seek forward by the skip step; M SHALL toggle mute. Holding a seek key SHALL keep seeking; holding any other key SHALL act once. Keyboard keys with Ctrl, Alt, Meta or Shift held SHALL be left alone.

#### Scenario: Space toggles playback

- **WHEN** a video plays in the fullscreen player and the user presses Space on a hardware keyboard
- **THEN** the video pauses, and a second Space plays it again

#### Scenario: Holding a seek key keeps seeking

- **WHEN** the user holds Right in the fullscreen player
- **THEN** each auto-repeat seeks forward again

#### Scenario: Holding Space acts once

- **WHEN** the user holds Space
- **THEN** playback toggles once, not on every repeat

### Requirement: Dedicated media keys stay in the app and need window focus

A screen that handles media keys SHALL consume every event of a dedicated media key (Play/Pause, Play, Pause, Stop, Rewind, Fast-forward): key-down, repeat and key-up, so none reaches the system's media-button routing. Media keys SHALL act only while the app's window has key focus; the app has no media session.

#### Scenario: A repeat of an act-once media key

- **WHEN** the user holds Play/Pause in the fullscreen player
- **THEN** playback toggles once and the key's repeats and key-up are consumed

#### Scenario: Window without key focus

- **WHEN** another window holds key focus and the user presses Play/Pause
- **THEN** the app's video does not react

### Requirement: Tab leaves a multi-line text field

In a conversation, Tab from a hardware keyboard SHALL move focus out of the message field to the send button, and Shift+Tab SHALL move it backward, typing no tab character. Holding Tab SHALL keep moving focus. A Tab sent by a soft keyboard SHALL be left to the field.

#### Scenario: Tab reaches the send button

- **WHEN** the message field holds focus and the user presses Tab on a hardware keyboard
- **THEN** focus moves to the send button and no tab character is typed

### Requirement: The media viewer is operable from the keyboard

In the media viewer, when the image holds focus and is at its minimum zoom, Left and Right SHALL turn to the previous and next image (mirrored in a right-to-left layout); a zoomed image SHALL keep the arrows for panning. Tab SHALL move focus from the image to the viewer's controls, showing them if they had faded.

#### Scenario: Right turns the page

- **WHEN** the first of several images holds focus at its minimum zoom and the user presses Right
- **THEN** the viewer shows the second image

#### Scenario: Tab reaches hidden controls

- **WHEN** the viewer's controls have faded and the user presses Tab
- **THEN** the controls are shown and keyboard focus moves onto one of them
