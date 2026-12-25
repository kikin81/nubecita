## Why

Moving the production OAuth client to confidential gives people sessions that last up to two years instead of two weeks. The adoption gate that protects them asks for 95% of 7-day *active* users on a backend-capable version, but only a live session can be affected by the change. About 30% of active installs are old builds whose owners are already signed out, so the gate as written may never be met, while every signed-in user is already on a build that is safe.

## What Changes

- The adoption gate counts 7-day **signed-in** users instead of all active users.
- The requirement says what counts as signed in, so that people browsing without an account are not counted.
- The runbook (`docs/oauth-confidential-client.md`) carries the measurement recipe and the evidence recorded so far.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `oauth-client-registration`: the adoption gate of the production change counts signed-in users.

## Impact

Documentation only. No app, backend or manifest change. People on old builds who are signed out are covered by the separate gate that requires a release at the highest in-app-update priority.

## Non-goals

- Changing the production manifest, or any other gate.
- Lowering the 95% target.
