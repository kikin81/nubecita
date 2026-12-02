## ADDED Requirements

### Requirement: An agent can remove a bookmark

`unbookmarkPost` SHALL remove the named post from the signed-in user's bookmarks and return the post's canonical, DID-based AT URI. It SHALL NOT load the post itself. A post named by handle SHALL be resolved to its canonical URI first; a post named by DID SHALL need no read.

#### Scenario: Remove a bookmark by AT URI

- **WHEN** an agent calls `unbookmarkPost` with a DID-based AT URI
- **THEN** the bookmark is removed with no post read, and the URI is returned

#### Scenario: Remove a bookmark by bsky.app link

- **WHEN** an agent calls `unbookmarkPost` with a `bsky.app` link that names the author by handle
- **THEN** the link is resolved to the canonical URI, the bookmark is removed, and the canonical URI is returned

#### Scenario: Not a post

- **WHEN** the argument is neither a `bsky.app` post link nor a post's AT URI
- **THEN** the call fails as an invalid argument

### Requirement: An agent can save a post as a new draft

`saveDraft` SHALL save the text, and optionally a quoted post, as a new draft on the signed-in account, and SHALL return the draft's id. It SHALL NOT publish anything and SHALL NOT modify an existing draft.

#### Scenario: Save a draft

- **WHEN** an agent calls `saveDraft` with text
- **THEN** a new draft with that text exists on the account and its id is returned

#### Scenario: Save a quote draft

- **WHEN** the call also names a post to quote
- **THEN** the draft quotes that post; if Bluesky has no such post the call fails as element-not-found and nothing is saved

#### Scenario: Blank or oversized text

- **WHEN** the text is blank, or longer than 1,000 graphemes
- **THEN** the call fails as an invalid argument and nothing is saved

#### Scenario: Draft limit

- **WHEN** the account already has as many drafts as Bluesky allows
- **THEN** the call fails with a message saying so

### Requirement: An agent can list the account's drafts

`listDrafts` SHALL return one page of the signed-in account's drafts, each with its id, its first post's text, when it was last updated and how many posts it holds, and a cursor for the next page. Drafts Nubecita's composer can't open SHALL be listed too.

#### Scenario: List drafts

- **WHEN** an agent calls `listDrafts`
- **THEN** it receives a page of drafts and a cursor, or no cursor on the last page
