# sign-in-at-action Specification

## Purpose

Asks a guest to sign in at the moment they try something that needs an account, keeps the screen they were on alive while they do, and afterwards returns them to it with the action finished.

## Requirements

### Requirement: Account actions start sign-in for a guest

When a guest taps like, repost, bookmark, follow, reply, quote or compose, or any other action that needs an account (pin or save a feed, mute, block, report, open bookmarks, drafts, settings or profile editing), the app SHALL start sign-in. It SHALL NOT show an authentication error, and SHALL NOT silently do nothing.

#### Scenario: Like as a guest

- **WHEN** a guest taps like on a post
- **THEN** the login screen is shown and the post's like state is unchanged

#### Scenario: Compose as a guest

- **WHEN** a guest taps the compose button or presses the compose keyboard shortcut
- **THEN** the login screen is shown and the composer is not opened

#### Scenario: Follow from a profile as a guest

- **WHEN** a guest taps Follow on a profile
- **THEN** the login screen is shown

#### Scenario: An action from the media viewer

- **WHEN** a guest taps reply in the full-screen media viewer
- **THEN** the login screen is shown

### Requirement: Opening a private destination is treated as an account action

When a guest's action would open a destination that is not guest-accessible, the destination SHALL NOT be opened and sign-in SHALL start instead, wherever in the app the request comes from. Switching between top-level tabs SHALL never be blocked.

#### Scenario: Share to the app as a guest

- **WHEN** content is shared to the app from another app and no session exists
- **THEN** the login screen is shown and the composer is not opened

#### Scenario: Tab switch as a guest

- **WHEN** a guest selects the Chats tab
- **THEN** the tab is selected and shows its in-place sign-in prompt, and the login screen is not opened

### Requirement: The screen beneath sign-in stays alive

While sign-in started from an action is in progress, the screen the reader was on SHALL keep its loaded content, scroll position and navigation stack. When sign-in completes or is dismissed, that screen SHALL be shown again without being rebuilt from empty.

#### Scenario: Returning to a thread

- **WHEN** a guest scrolls partway through a long thread, taps like on a reply, and completes sign-in
- **THEN** the same thread is shown at the same scroll position, without a loading state replacing its content

#### Scenario: Returning to the feed

- **WHEN** a guest scrolls Discover, starts sign-in from a post, and completes it
- **THEN** the same list is shown at the same position, and stays until the reader refreshes

#### Scenario: Dismissing sign-in

- **WHEN** a guest starts sign-in from an action and goes back without signing in
- **THEN** the screen they were on is shown unchanged and nothing is pending

### Requirement: Sign-in over browsing adapts to the window

Sign-in started from within browsing SHALL fill the screen on compact-width windows and SHALL be a centred dialog over a scrim on medium and expanded windows, with the screen beneath visible behind the scrim.

#### Scenario: Phone

- **WHEN** a guest starts sign-in from an action on a compact-width window
- **THEN** the login screen fills the window

#### Scenario: Tablet or unfolded foldable

- **WHEN** a guest starts sign-in from an action on a medium or expanded window
- **THEN** the login screen is a centred dialog and the screen beneath is visible behind a scrim

### Requirement: Navigation is preserved across sign-in

Completing sign-in from within browsing SHALL NOT reset the active tab, any tab's stack, or screens open above the shell.

#### Scenario: Deep in a tab's stack

- **WHEN** a guest is three screens deep on the Search tab and signs in from the third
- **THEN** the Search tab is still active with the same three screens on its stack

### Requirement: The tapped action is finished after sign-in

After a sign-in that an action started, the app SHALL finish that action once: a like, repost, bookmark or follow SHALL be applied, and a reply, quote, compose or other private destination SHALL be opened. Finishing SHALL set the intended state and SHALL never reverse a state the account already had or create a duplicate record.

#### Scenario: Like is applied

- **WHEN** a guest taps like on a post and completes sign-in with an account that had not liked it
- **THEN** the post shows as liked and the account has exactly one like for it

#### Scenario: The account had already liked the post

- **WHEN** a guest taps like on a post and completes sign-in with an account that had already liked it
- **THEN** the post still shows as liked and no second like is created

#### Scenario: Reply opens the composer

- **WHEN** a guest taps reply on a post and completes sign-in
- **THEN** the composer opens as a reply to that post, over the screen the reader was on

#### Scenario: Finishing fails

- **WHEN** the action cannot be completed after sign-in
- **THEN** the usual error message for that action is shown and the reader stays on the screen

### Requirement: A pending action is dropped when it should no longer run

The pending action SHALL be discarded, and not run, when sign-in is dismissed without completing, or when more than 30 minutes have passed since it was tapped. At most one action SHALL be pending at a time.

#### Scenario: Sign-in dismissed, later sign-in from elsewhere

- **WHEN** a guest taps like, dismisses the login screen, and later signs in from the feed's "Sign in" action
- **THEN** the earlier like is not applied

#### Scenario: A stale action

- **WHEN** a guest taps like, leaves the browser open for more than 30 minutes, and then completes sign-in
- **THEN** the reader is signed in on the same screen and the like is not applied

### Requirement: Sign-in completes after the app was killed in the browser

If the app's process is killed while the browser is open for sign-in, returning from the browser SHALL still complete sign-in. The reader SHALL be signed in, on the tab and stack they left, and the pending action SHALL be finished if it is still valid. Screens MAY reload their content in this case.

#### Scenario: Process death during account creation

- **WHEN** a guest taps reply, the app is killed while they create an account in the browser, and the browser returns to the app
- **THEN** the reader is signed in, the thread they were on is on the stack, and the composer opens as a reply to that post

### Requirement: Screens that were open show account state after sign-in

A screen that was loaded as a guest and is still open when sign-in completes SHALL update to show the account's own state (liked, reposted, bookmarked, following) without blanking its content.

#### Scenario: Thread open across sign-in

- **WHEN** a guest signs in from a thread whose focused post the account had already reposted
- **THEN** the thread shows the repost as active without the content disappearing first

### Requirement: A resumed action takes precedence over the new-account welcome

When sign-in finishes a pending action for an account that would otherwise be shown the new-account welcome, the welcome SHALL NOT be shown over the screen in that session and SHALL be considered again at the next app start.

#### Scenario: New account created from a like

- **WHEN** a guest taps like, creates a new account, and returns
- **THEN** the thread they were on is shown with the like applied, and the welcome appears on the next launch if the account still follows nobody

### Requirement: The post-sign-in notification prompt is unchanged

The notification-permission prompt that follows a successful sign-in SHALL be shown exactly once per sign-in, whichever path completed it.

#### Scenario: Sign-in from an action

- **WHEN** a guest completes sign-in that was started from an action
- **THEN** the notification-permission prompt is offered once, as it is after a sign-in from the login screen
