# Spec Delta

## ADDED Requirements

### Requirement: Replies and quotes open beside their origin on wide windows

From 600dp window width, a reply or quote opened from a thread SHALL open as a pane beside that thread, leaving it visible and interactive. One opened from a list SHALL open as a pane beside that list if the pinned adaptive library can show a list and the composer with no thread between them, as recorded by the extra-pane spike in `docs/adaptive-layouts.md`; if it cannot, it SHALL follow the new-post behaviour. Below 600dp both SHALL open full-screen.

#### Scenario: Reply from a thread on an unfolded foldable

- **WHEN** the window is 880dp wide, a thread is open, and the user taps Reply on a post in it
- **THEN** the thread and the composer are shown side by side

#### Scenario: Reply on a large tablet

- **WHEN** the window is 1280dp wide, the Feed and a thread are open, and the user taps Reply in the thread
- **THEN** the Feed, the thread and the composer are shown side by side

#### Scenario: Reply on a phone

- **WHEN** the window is narrower than 600dp and the user taps Reply
- **THEN** the composer opens full-screen

#### Scenario: Reply from a list when a list and composer cannot be shown together

- **WHEN** the spike recorded that the library cannot show a list beside the composer, the window is 880dp wide, and the user taps Reply on a post in the Feed list
- **THEN** the composer opens as a centered dialog, as a new post does

### Requirement: Composers outside the list-detail layout keep their presentation

A composer with no reply or quote target SHALL keep the new-post behaviour (full-screen below 840dp, centered dialog from 840dp), and so SHALL a reply from the vertical video feed. A reply from the media viewer or the fullscreen video player, which sit outside the main shell, SHALL stay full-screen at every width, unchanged by this change.

#### Scenario: Reply from the video feed on a tablet

- **WHEN** the window is 880dp wide and the user replies from the vertical video feed
- **THEN** the composer opens as a centered dialog

#### Scenario: Reply from the media viewer on a tablet

- **WHEN** the window is 880dp wide and the user replies from the media viewer's comments
- **THEN** the composer opens full-screen

### Requirement: The draft survives fold, unfold and resize

A composer open in a pane SHALL keep its text, cursor and attachments when the window folds to full-screen, unfolds back to a pane, rotates, or resizes.

#### Scenario: Fold with a reply in progress

- **WHEN** the user has typed a reply in the pane and folds the device
- **THEN** the composer is shown full-screen with the same text and cursor, and unfolding shows it in the pane again unchanged

### Requirement: Navigating in the adjacent pane keeps the draft

Tapping a post, author or link in the pane beside an open composer SHALL navigate normally. The composer SHALL stay on the back stack with its draft, and Back SHALL return to it.

#### Scenario: Look at an author, then come back

- **WHEN** a reply is being written in the pane and the user taps an author in the adjacent thread, then presses Back
- **THEN** the composer is shown again with its text and cursor intact

### Requirement: An open reply composer can be retargeted

When the reply composer is the open screen and the user taps Reply or Quote on another post, an empty composer SHALL switch to the new post without asking. A composer holding text, images, a GIF or a video SHALL ask whether to discard the draft and reply to the new post, or keep writing. Tapping Reply on the post already being replied to SHALL do nothing.

#### Scenario: Empty composer retargets silently

- **WHEN** the reply composer is empty and the user taps Reply on a different post
- **THEN** the composer now replies to that post and no prompt is shown

#### Scenario: Composer with a draft asks first

- **WHEN** the reply composer has text and the user taps Reply on a different post
- **THEN** a prompt offers to discard and reply to the new post, or keep writing; keeping leaves the text unchanged

#### Scenario: A GIF or video alone counts as a draft

- **WHEN** the reply composer has no text but holds a GIF or a video, and the user taps Reply on a different post
- **THEN** the same prompt is shown and nothing is replaced until the user chooses

### Requirement: The reply pane stays clear of the keyboard and takes focus

When the reply pane opens, its text field SHALL take focus and show the keyboard. The composer's bottom toolbar SHALL sit directly above the keyboard without a gap or double offset, and the adjacent pane SHALL not move. Sending or cancelling SHALL close only the composer, restoring the adjacent screen with its scroll position; predictive back on the composer SHALL close only the composer.

#### Scenario: Keyboard opens in the pane

- **WHEN** the reply pane opens on an unfolded foldable
- **THEN** the text field has focus, the keyboard is shown, and the send toolbar rests on top of the keyboard

#### Scenario: Send closes only the pane

- **WHEN** the user sends a reply from the pane
- **THEN** the pane closes and the thread beside it keeps its scroll position

### Requirement: The post being replied to is highlighted

While the reply composer is the open screen, the post it replies to SHALL be visually highlighted wherever it is visible in an adjacent pane.

#### Scenario: Highlight in the thread

- **WHEN** the user replies to a post in a thread on an unfolded foldable
- **THEN** that post is highlighted in the thread pane until the composer closes
