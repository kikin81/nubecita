# Spec Delta

## ADDED Requirements

### Requirement: A session-aware client is available for public reads

The app SHALL offer one way to obtain a client for reads that the public AppView serves without a session. It SHALL return the authenticated client when a session exists and the anonymous public-AppView client when none exists, and SHALL wait, without returning either, while the session state is still loading. Obtaining the authenticated client directly SHALL behave as before and SHALL fail when no session exists.

#### Scenario: Signed in

- **WHEN** a read is requested through the session-aware seam and a session exists
- **THEN** the request is sent with the session's credentials to the account's own service

#### Scenario: Signed out

- **WHEN** a read is requested through the session-aware seam and no session exists
- **THEN** the request is sent without credentials to `https://public.api.bsky.app`

#### Scenario: Session still loading

- **WHEN** a read is requested through the session-aware seam before the session state has resolved
- **THEN** no request is sent until the state resolves, and it is then sent as the resolved state requires

#### Scenario: A write with no session

- **WHEN** a write obtains the authenticated client and no session exists
- **THEN** it fails with the no-session error, as it does today

### Requirement: Failures on the public client are reported like authenticated ones

Request failures on the anonymous public-AppView client SHALL be reported through the same failure telemetry as failures on the authenticated client, so that rate limiting or outages affecting guests are visible.

#### Scenario: The public AppView rate-limits a guest

- **WHEN** a guest's request to the public AppView fails with a rate-limit response
- **THEN** an API error is recorded with the endpoint and status, as it would be for a signed-in request
