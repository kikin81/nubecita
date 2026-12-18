# Spec Delta

## REMOVED Requirements

### Requirement: `MainActivity` reactively replaces the back stack when SessionState changes

**Reason**: A signed-out person is no longer sent to the login screen, and a sign-in that happens while browsing must not replace the stack. The single "replace on every change" rule is superseded by the three requirements added below.

**Migration**: Routing on `SessionState` follows "The session router sends a signed-out person to browsing", "Signing in while browsing removes only the sign-in screens" and "A session ending resets the outer stack to a fresh shell". Code that relied on `SignedOut` implying the login screen (for example, expecting `LoginViewModel` to exist whenever no session does) must use "An OAuth redirect is completed even when no login screen is on the stack".

## ADDED Requirements

### Requirement: The session router sends a signed-out person to browsing

`MainActivity` SHALL observe the session state together with the intro-seen flag for the activity's lifetime and SHALL take no routing action while the state is `Loading`. When the state resolves to `SignedOut`, the outer stack SHALL become `[Main]` if the intro has been seen and `[Onboarding]` if it has not. When it resolves to `SignedIn` and `Main` is not on the stack, the stack SHALL become `[Main]`. Routing SHALL be idempotent.

#### Scenario: SignedIn on cold start

- **WHEN** the bootstrap completes with a present session and emits `SignedIn`
- **THEN** `Navigator.backStack` SHALL contain exactly `[Main]`, the prior `[Splash]` having been cleared

#### Scenario: SignedOut on cold start with the intro seen

- **WHEN** the bootstrap completes with no session, emits `SignedOut`, and the intro has been seen
- **THEN** `Navigator.backStack` SHALL contain exactly `[Main]`

#### Scenario: SignedOut on first launch

- **WHEN** the bootstrap completes with no session, emits `SignedOut`, and the intro has not been seen
- **THEN** `Navigator.backStack` SHALL contain exactly `[Onboarding]`

#### Scenario: A guest sitting on the login screen

- **WHEN** the outer stack is `[Main, Login]`, no session exists, and `SignedOut` is emitted again
- **THEN** the stack SHALL be unchanged

### Requirement: Signing in while browsing removes only the sign-in screens

When the state becomes `SignedIn` and `Main` is already on the outer stack, the router SHALL remove `Login` and `Onboarding` entries above `Main` and SHALL leave every other entry, including `Main` itself, as it is. It SHALL NOT replace the stack.

#### Scenario: Sign-in from the login screen over the shell

- **WHEN** the outer stack is `[Main, Login]` and `SignedIn` is emitted
- **THEN** `Navigator.backStack` SHALL contain exactly `[Main]`, and the `Main` entry SHALL be the same entry as before, not a replacement

#### Scenario: Other screens above the shell

- **WHEN** the outer stack is `[Main, MediaViewer, Login]` and `SignedIn` is emitted
- **THEN** `Navigator.backStack` SHALL contain exactly `[Main, MediaViewer]`

#### Scenario: A repeated SignedIn emission

- **WHEN** the outer stack is `[Main, MediaViewer]` and `SignedIn` is emitted again
- **THEN** the stack SHALL be unchanged

### Requirement: A session ending resets the outer stack to a fresh shell

When the state changes from `SignedIn` to `SignedOut`, by sign-out or expiry, the outer stack SHALL become exactly `[Main]`, every outer entry that was above `Main` SHALL be removed, and the shell SHALL be the fresh one described in `app-navigation-shell`. No other code SHALL need to call navigation for this to happen.

#### Scenario: Sign-out mid-session

- **WHEN** the user is on `Main` and a `signOut()` triggers `SessionStateProvider.refresh()` emitting `SignedOut`
- **THEN** `Navigator.backStack` SHALL contain exactly `[Main]` and the visible destination SHALL be the guest Feed tab

#### Scenario: Expiry with a screen above the shell

- **WHEN** the outer stack is `[Main, MediaViewer]` and the session expires
- **THEN** `Navigator.backStack` SHALL contain exactly `[Main]`

### Requirement: An OAuth redirect is completed even when no login screen is on the stack

When an OAuth redirect is delivered while no session exists and the outer stack has no `Login` entry, a `Login` entry SHALL be added above `Main` before the redirect is published, and the router SHALL keep an existing `Login` entry when it establishes `Main` as the root of the stack.

#### Scenario: Redirect after process death

- **WHEN** the app's process was killed while the browser was open, and the redirect starts the app again with no session
- **THEN** the outer stack SHALL contain `Main` with `Login` above it when the redirect is published, and sign-in SHALL complete
