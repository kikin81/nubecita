## ADDED Requirements

### Requirement: Every interactive control shows keyboard focus

Every control a keyboard can reach SHALL draw a focus indication that is distinct from its resting, hovered and pressed states and meets accessibility contrast, including custom-drawn controls such as the video seek bar, the post engagement pill and the Live card buttons. (Play: Drawable_Focus, Keyboard_Navigation.)

#### Scenario: Tabbing onto the seek bar
- **WHEN** a hardware-keyboard user moves focus onto the video player's seek bar
- **THEN** the seek bar SHALL show the app's focus indication

#### Scenario: Screens open with the first text field focused
- **WHEN** a screen whose main task is typing (sign-in, composer, search, DM thread) opens with a hardware keyboard attached
- **THEN** its first text field SHALL hold focus so typing starts at once

### Requirement: No content or control is placed across a folding hinge

On a foldable in tabletop or book posture, the app SHALL keep text, text fields, buttons and dialogs off the hinge's bounds, and SHALL place playback controls and input on the flat half in tabletop posture. (Play: Foldables_Postures, UI_Secondary_Elements.)

#### Scenario: Login in tabletop posture
- **WHEN** the sign-in screen is shown with the device half-opened and the hinge horizontal
- **THEN** the handle field, its error text and the Sign in button SHALL lie entirely above or below the hinge

#### Scenario: A dialog in tabletop posture
- **WHEN** an alert dialog or confirmation popup opens in tabletop posture
- **THEN** no part of the dialog SHALL overlap the hinge

#### Scenario: Book posture splits panes at the hinge
- **WHEN** a list-detail route is shown with the device half-opened and the hinge vertical
- **THEN** the pane boundary SHALL sit on the hinge and no text SHALL cross it

### Requirement: Picture-in-picture works in every posture and window

Video SHALL enter and leave picture-in-picture folded and unfolded, in portrait and landscape and in multi-window, with working play and pause controls, for every account (PiP is not a paid feature). (Play: Multitasking_PiP, Foldables_PiP.)

#### Scenario: Entering PiP on an unfolded foldable in split screen
- **WHEN** a signed-in user without Pro taps the pop-out button in the fullscreen player while the app shares the screen
- **THEN** the video SHALL continue in a PiP window whose play and pause control works, and the window SHALL be resizable

### Requirement: The app can run in more than one window

The user SHALL be able to open a post, profile or thread in a new window of the app, and incoming intents (sign-in redirect, notification tap, share) SHALL reach a defined window. (Play: Multi-Instance, Foldables_Multi-Instance.)

#### Scenario: The system's New window button
- **WHEN** the user clicks "New window" in the menu of a desktop window of the app
- **THEN** another window opens on the Home feed and the other windows keep their place

#### Scenario: Two windows come back from Recents
- **WHEN** two windows of the app share the screen and the user opens that pair from Recents
- **THEN** both windows come back side by side

#### Scenario: Open a thread in a new window
- **WHEN** the user chooses "Open in new window" on a post in a desktop window
- **THEN** a second window of Nubecita SHALL open on that thread and the first SHALL keep its own state

### Requirement: Pointer users get desktop affordances

With a mouse or trackpad the app SHALL show a scrollbar while scrolling, tooltips on icon-only buttons, a context menu at the pointer on right-click, pointer icons that match the target (hand, I-beam, resize), and a draggable divider between panes. (Play: Scrollbar_Display, Hover_Parity, Desktop_Menus, UI_Config, Custom_Cursors, Cursor_Target_Size.)

#### Scenario: Scrolling the feed with a wheel
- **WHEN** the user scrolls the feed with a mouse wheel
- **THEN** a scrollbar SHALL appear while the list moves

#### Scenario: Right-click on a post
- **WHEN** the user right-clicks a post
- **THEN** a menu of the post's actions SHALL open at the pointer without opening the post

### Requirement: Content moves by drag and drop and by selection

The user SHALL be able to drag images and text out of posts to other apps, drop one or several images and text into the composer and the DM field, and select post text with double and triple click. (Play: Drag_Drop_Support, Stylus_Drag_Drop, Triple_Click.)

#### Scenario: Dropping images into the composer
- **WHEN** the user drops three images from another app onto the open composer
- **THEN** the composer SHALL attach all three, within its attachment limit

### Requirement: Every Play guideline in scope has a recorded result

Before a badge request, every guideline and test ID listed in design.md's requirements index SHALL have a recorded pass or a reasoned n/a in `docs/adaptive-testing.md`, from a run no older than the request's release.

#### Scenario: Preparing the Tier 1 request
- **WHEN** the Tier 1 badge request is prepared
- **THEN** each Desktop and Foldables test ID SHALL show pass or n/a with the device and date it was checked
