# Spec Delta

## ADDED Requirements

### Requirement: A post or thread is published in one atomic batch

Every post the app creates, single or part of a thread, SHALL be written with one `com.atproto.repo.applyWrites` request with validation on. The request SHALL carry every post record of the thread and every audience gate record that applies.

#### Scenario: Thread lands together

- **WHEN** a five-post thread is published and the server accepts the batch
- **THEN** exactly one write request was sent and the five post URIs are returned in thread order

#### Scenario: Thread fails together

- **WHEN** the server rejects the batch for a five-post thread
- **THEN** no post of the thread exists and the failure is returned for the thread as a whole

#### Scenario: Single post

- **WHEN** a single post with quotes turned off is published
- **THEN** one request carries the post and its postgate

### Requirement: Record keys and timestamps are fixed on the device

Record keys SHALL be TIDs chosen on the device, strictly increasing from the first post to the last. `createdAt` SHALL be the send time for the first post and one millisecond later for each following post.

#### Scenario: Increasing keys

- **WHEN** a three-post thread is published
- **THEN** the second post's record key sorts after the first's and the third's after the second's

#### Scenario: Timestamps one millisecond apart

- **WHEN** a three-post thread is sent at 12:00:00.000
- **THEN** the posts carry `createdAt` of 12:00:00.000, 12:00:00.001 and 12:00:00.002

### Requirement: Uploads finish before the batch is sent

All media uploads of every post SHALL finish before the write request is built. An upload failure SHALL fail the whole thread, send no write, and identify the post and the attachment.

#### Scenario: Upload failure in a later post

- **WHEN** an image upload fails for the third post of a thread
- **THEN** no write request is sent and the error names the third post and the attachment

### Requirement: Thread posts chain by reply references computed on the device

In a thread, each post after the first SHALL reply to the previous post, with the first post as root, or the reply target's root when the thread itself replies to a post. The first post SHALL carry the thread's reply target, if any. Each reference SHALL be the post's `at://` URI plus the CID computed from the exact record JSON sent.

#### Scenario: Self-reply chain

- **WHEN** a three-post thread with no reply target is published
- **THEN** post 2's reply has root and parent equal to post 1, and post 3's has root post 1 and parent post 2

#### Scenario: Thread that is a reply

- **WHEN** a two-post thread replies to another account's post
- **THEN** post 1's reply is that target, and post 2's reply has the target's root as root and post 1 as parent

#### Scenario: Computed CID matches the sent record

- **WHEN** the batch for a thread is built
- **THEN** each reply reference's CID equals the CID computed from the referenced post's record as sent

### Requirement: Computed CIDs are checked against the server's

After a successful write the computed CIDs SHALL be compared with the ones the server returns. A difference SHALL be reported as a non-fatal error without post content and SHALL NOT fail the thread. When the response carries no results, the computed references SHALL be used.

#### Scenario: Server CID differs

- **WHEN** the server returns a CID for a post that differs from the computed one
- **THEN** the thread is reported as sent and a non-fatal error is recorded

#### Scenario: No results in the response

- **WHEN** the server accepts the batch and returns no results
- **THEN** the thread is reported as sent with the computed URIs

### Requirement: An outgoing thread is one unit

The app-scoped outgoing store SHALL keep one entry per post of a submitted thread, tied together, each after the first shown as a reply to the one before. All entries of a thread SHALL change status together. Retry or Discard on any entry SHALL act on the whole thread. A failed thread SHALL raise one failure notice, not one per post.

#### Scenario: Statuses move together

- **WHEN** a three-post thread fails to send
- **THEN** all three entries show as failed and one failure notice is shown

#### Scenario: Chain visible in the thread view

- **WHEN** the first post of an outgoing three-post thread is opened before any server copy has loaded
- **THEN** the second and third posts are shown under it in order

#### Scenario: Discard

- **WHEN** Discard is chosen on any entry of a failed thread
- **THEN** every entry of the thread is removed and its owned media copies are deleted

### Requirement: A retry never posts a thread twice

A thread's record keys SHALL be chosen once at submit and reused by every retry. Before resending, a retry SHALL look up the first post's record: if it exists, the thread SHALL be marked sent without another write; if the lookup fails, the thread SHALL stay failed and nothing SHALL be sent.

#### Scenario: Retry after a lost response

- **WHEN** a thread is retried and its first post already exists on the server
- **THEN** the thread is marked sent and no write request is sent

#### Scenario: Retry while offline

- **WHEN** a thread is retried and the lookup fails
- **THEN** the thread stays failed and no write request is sent

#### Scenario: Retry reuses record keys

- **WHEN** a failed thread is retried and resent
- **THEN** the second request uses the same record keys as the first

### Requirement: A sent thread is cleaned up once

When a thread is sent, its owned media copies and its source draft SHALL be deleted once for the thread. Trimming of old sent entries SHALL treat a thread as one item and never keep part of one.

#### Scenario: Cleanup once

- **WHEN** a three-post thread opened from a draft is sent
- **THEN** the draft is deleted once and each owned media copy is deleted once

#### Scenario: Trimming keeps threads whole

- **WHEN** more sent threads exist than the store keeps
- **THEN** the oldest threads are dropped whole and no kept thread is missing a post
