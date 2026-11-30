## ADDED Requirements

### Requirement: A sent post deletes the draft it came from

`PostDraft` SHALL carry an optional `draftId`. Once a post with a `draftId` has been created on the server, `OutgoingPostStore` SHALL delete that draft through `DraftRepository`, never earlier. A failed or discarded post MUST leave the draft in place, and a draft deletion that fails MUST NOT change the post's `Sent` status.

#### Scenario: Post sent

- **WHEN** a post submitted with `draftId = "d1"` is created successfully
- **THEN** `DraftRepository.delete("d1")` is called once, after `createPost` returned

#### Scenario: Post fails

- **WHEN** a post submitted with `draftId = "d1"` fails to send
- **THEN** the draft is not deleted, and it is still not deleted when the failed post is discarded from the feed

#### Scenario: Draft deletion fails

- **WHEN** the post is created and `DraftRepository.delete` returns a failure
- **THEN** the outgoing post's status is `Sent` and no error is shown

#### Scenario: Post that did not come from a draft

- **WHEN** a post is submitted with `draftId == null`
- **THEN** `DraftRepository` is not called
