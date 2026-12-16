# Spec Delta

## MODIFIED Requirements

### Requirement: Logout clears MainShell state with no residue

When a session ends (explicit logout or session expiry), the shell's state SHALL be discarded even though the destination is `Main` again: every screen of the ended session SHALL leave composition, its ViewModels SHALL be cleared, and the `MainShellNavState` in use afterwards SHALL have default initial state (active tab = Feed, all per-tab stacks empty except for their start routes).

#### Scenario: Logout discards per-tab state

- **WHEN** the user has navigated into sub-routes on multiple tabs, then logs out, and reaches `MainShell` again as a guest
- **THEN** the new `MainShellNavState` SHALL have `topLevelKey == Feed` and SHALL NOT carry any sub-route entries from the previous session

#### Scenario: Private screens do not survive a session ending

- **WHEN** a chat thread is on the Chats tab's stack and the session expires
- **THEN** the chat thread's ViewModel SHALL be cleared and no back navigation SHALL reach it

## ADDED Requirements

### Requirement: Signing in keeps the guest's shell state

When a guest signs in, the same `MainShellNavState` SHALL remain in use: the active tab and every per-tab stack SHALL be unchanged.

#### Scenario: Sign-in keeps the guest's stacks

- **WHEN** a guest has pushed sub-routes onto the Search tab and then signs in
- **THEN** `topLevelKey` and every per-tab stack SHALL be the same as before sign-in

### Requirement: The shell is shown to guests with the same destinations

`MainShell` SHALL be rendered when no session exists, with the same five top-level destinations in the same order. Session-dependent shell behaviour (unread badges, the new-account welcome check, pending deep links to private destinations) SHALL NOT run or issue requests for a guest.

#### Scenario: Guest sees five destinations

- **WHEN** `MainShell` is composed with no session
- **THEN** the navigation bar or rail SHALL show Feed, Search, Notifications, Chats and You, with no unread badges

#### Scenario: A deep link to a private destination as a guest

- **WHEN** a pending deep link targets a private destination and no session exists
- **THEN** the destination SHALL NOT be pushed and sign-in SHALL be started instead
