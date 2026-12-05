## REMOVED Requirements

### Requirement: Login screen exposes a "Create one on Bluesky" sign-up affordance

**Reason**: The CTA opened the static `https://bsky.app/` page, so a user who signed up there came back to the sign-in screen with nothing in the app aware an account now existed.

**Migration**: Superseded by "Login screen's sign-up affordance starts an OAuth `prompt=create` flow". The CTA, its strings and `LoginEvent.OpenSignup` are unchanged; `BLUESKY_SIGNUP_URL` is removed and the URL now comes from `AuthRepository.beginSignup()`.

## ADDED Requirements

### Requirement: Login screen's sign-up affordance starts an OAuth `prompt=create` flow

`LoginScreen` SHALL render an always-visible sign-up CTA below the sign-in button. `LoginEvent.OpenSignup` SHALL open the URL from `AuthRepository.beginSignup()` in a Custom Tab, and the user SHALL return signed in through the existing `OAuthRedirectBroker` → `completeLogin` chain. No static sign-up URL SHALL exist in production code.

#### Scenario: CTA is rendered on the login screen

- **WHEN** `LoginScreen` is composed with any state
- **THEN** the composable tree SHALL contain a button whose text equals `stringResource(R.string.login_signup_cta_label)` and supporting copy whose text equals `stringResource(R.string.login_signup_cta_supporting)`

#### Scenario: CTA is disabled while signup PAR is in flight

- **WHEN** `LoginScreen` is composed with `state.isLoading = true`
- **THEN** the sign-up button SHALL be disabled and non-tappable

#### Scenario: Tapping the CTA dispatches OpenSignup

- **WHEN** the user taps the sign-up CTA
- **THEN** the screen's `onEvent` callback SHALL be invoked with `LoginEvent.OpenSignup`

#### Scenario: OpenSignup delegates to AuthRepository and emits the returned authorization URL

- **WHEN** `LoginViewModel.handleEvent(LoginEvent.OpenSignup)` is called and a fake `AuthRepository.beginSignup()` returns `Result.success("https://bsky.social/oauth/authorize?client_id=test&request_uri=urn:test")`
- **THEN** the VM SHALL set `isLoading = true` and clear `errorMessage` while the call is in flight, then emit `LoginEffect.LaunchCustomTab` with that URL exactly once, leaving `isLoading = false`, `errorMessage = null` and the typed `handle` unchanged

#### Scenario: OpenSignup logs login_redirect_launched

- **WHEN** `OpenSignup` succeeds
- **THEN** the VM SHALL log `LoginRedirectLaunched`, as sign-in does, because the redirect returns through the same path that logs `LoginRedirectReturned`

#### Scenario: A second OpenSignup while one is in flight is ignored

- **WHEN** `OpenSignup` is dispatched twice before the first `beginSignup()` call completes
- **THEN** `AuthRepository.beginSignup()` SHALL be called exactly once

#### Scenario: OpenSignup failure routes through the typed LoginError sum

- **WHEN** `LoginViewModel.handleEvent(LoginEvent.OpenSignup)` is called and a fake `AuthRepository.beginSignup()` returns `Result.failure(IOException("offline"))`
- **THEN** the resulting state SHALL have `errorMessage = LoginError.Network` and `isLoading = false`, the failure SHALL be logged at stage `Begin` like a sign-in failure, and no `LaunchCustomTab` effect SHALL be emitted

#### Scenario: OAuthSignupNotSupportedException maps to Generic

- **WHEN** `LoginViewModel.handleEvent(LoginEvent.OpenSignup)` is called and a fake `AuthRepository.beginSignup()` returns `Result.failure(OAuthSignupNotSupportedException(authServerUrl = "https://example.com", advertisedPromptValues = listOf("login")))`
- **THEN** the resulting state SHALL have `errorMessage = LoginError.Generic` and `isLoading = false`, and no library text SHALL leak into any `LoginError` field

#### Scenario: Instrumented CTA tap launches a Chrome Custom Tab for the PAR'd URL

- **WHEN** an instrumented test taps the sign-up CTA on `LoginScreen` with a `FakeAuthRepository` whose `beginSignup` returns a fixed test URL
- **THEN** a `CustomTabsIntent` SHALL be launched whose target URI equals the fake's returned URL

### Requirement: `AuthRepository` exposes a `beginSignup` entry point

The `AuthRepository` interface in `:core:auth` SHALL expose `suspend fun beginSignup(): Result<String>`, delegating to `AtOAuth.beginSignup(authServer = "bsky.social", requirePromptCreateSupport = true)`. It SHALL take no handle, DID or auth-server parameter. Coroutine cancellation SHALL propagate rather than be wrapped as a failure.

#### Scenario: Successful PAR returns the authorization URL

- **WHEN** the underlying `AtOAuth.beginSignup()` returns `"https://bsky.social/oauth/authorize?…"`
- **THEN** `AuthRepository.beginSignup()` SHALL return `Result.success(that-url)` unchanged

#### Scenario: Network failure during PAR wraps as Result.failure

- **WHEN** `AtOAuth.beginSignup()` throws an `IOException`
- **THEN** `AuthRepository.beginSignup()` SHALL return `Result.failure(IOException(...))`

#### Scenario: OAuthSignupNotSupportedException propagates unchanged

- **WHEN** `AtOAuth.beginSignup()` throws `OAuthSignupNotSupportedException` (the auth server's metadata does not advertise `"create"`)
- **THEN** `AuthRepository.beginSignup()` SHALL return `Result.failure(OAuthSignupNotSupportedException(...))` with the thrown exception preserved
