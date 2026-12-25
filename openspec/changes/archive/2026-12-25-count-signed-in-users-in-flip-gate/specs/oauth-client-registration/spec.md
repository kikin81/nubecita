## MODIFIED Requirements

### Requirement: The production change is gated and treated as irreversible

The production metadata SHALL change from public to confidential only when every adoption, readiness and safety gate below holds, and the pull request that makes the change SHALL state the evidence for each. Once changed, it SHALL NOT be reverted to public.

#### Scenario: Adoption gates

- **WHEN** the production change is proposed
- **THEN** at least 95% of 7-day signed-in users, excluding test devices and known bot traffic, SHALL be on a version that uses the backend, and at least 14 days SHALL have passed since that version reached full rollout
- **AND** a signed-in user SHALL be one whose app refreshed a session, or loaded a feed while not browsing as a guest, within those 7 days

#### Scenario: Readiness gates

- **WHEN** the production change is proposed
- **THEN** the rehearsal SHALL be recorded, the rehearsal session SHALL still be valid more than 14 days after its sign-in, replay-safe refresh SHALL be live, and a release with the highest in-app-update priority SHALL be live

#### Scenario: Reviewed measurements

- **WHEN** the production change is proposed
- **THEN** the measured App Check pass rate for sign-ins and the share of sessions on authorization servers other than `bsky.social` SHALL have been reviewed

#### Scenario: Safety measures during the change

- **WHEN** the production change is merged
- **THEN** the backend's minimum refresh interval SHALL be switched on for the hour around it, and the default signing key SHALL NOT be changed within 24 hours of it

#### Scenario: Reverting is refused

- **WHEN** a change proposes returning the production client to `token_endpoint_auth_method` `none` after it has been confidential
- **THEN** the change SHALL be rejected, because it would delete every session that refreshed while the client was confidential
