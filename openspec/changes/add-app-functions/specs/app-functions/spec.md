## ADDED Requirements

### Requirement: Nubecita exposes a fixed set of safe functions to on-device agents

On Android 16 and later, Nubecita SHALL declare exactly one AppFunction service exposing `prepareBlueskyPost`, `bookmarkPost` and `listBookmarkedPosts`. The service SHALL be bindable only by holders of `android.permission.BIND_APP_FUNCTION_SERVICE`. No exposed function SHALL publish, delete, follow, mute, block, or read direct messages or notifications.

#### Scenario: The system lists the functions

- **WHEN** the app is installed on Android 16 or later
- **THEN** the system lists the three functions for the package, each with its description, parameter descriptions and return description

#### Scenario: Older Android versions

- **WHEN** the app runs on a version below Android 16
- **THEN** the service is never bound and the app behaves as it did before this capability

### Requirement: A prepared post is never sent without the user

`prepareBlueskyPost` SHALL return an explicit, immutable `PendingIntent` that opens the composer with the given text, and SHALL NOT create a post. The post SHALL only be published by the user sending it from the composer. A reply or quote target SHALL reach the composer as the post's canonical, DID-based AT URI; a target given by handle SHALL be resolved first, and a target already given by DID SHALL need no network call.

#### Scenario: New post

- **WHEN** an agent calls `prepareBlueskyPost` with text only, and the returned intent is started
- **THEN** the composer opens with that text in the field and nothing is posted

#### Scenario: Reply or quote

- **WHEN** the call also names a post to reply to or to quote
- **THEN** the composer opens in reply mode under that post, or with that post attached as a quote

#### Scenario: Reply target that doesn't exist

- **WHEN** the call names a reply or quote target by handle and Bluesky has no such post
- **THEN** the call fails as element-not-found and no intent is returned

#### Scenario: Blank or oversized text

- **WHEN** the text is blank, or longer than 10,000 characters
- **THEN** the call fails as an invalid argument and no intent is returned

### Requirement: Posts are identified by bsky.app link or AT URI

Every parameter that names a post SHALL accept the post's `https://bsky.app/profile/{handle-or-did}/post/{rkey}` link or its `at://{handle-or-did}/app.bsky.feed.post/{rkey}` URI. Any other value SHALL fail as an invalid argument naming the parameter. Posts returned by a function SHALL carry their DID-based AT URI, which every post parameter accepts.

#### Scenario: Bookmarking from a web link

- **WHEN** an agent calls `bookmarkPost` with a `bsky.app` link whose author is named by handle
- **THEN** the post is resolved, saved to the signed-in user's bookmarks, and returned with its DID-based AT URI, author and text

#### Scenario: A post that doesn't exist

- **WHEN** `bookmarkPost` names a well-formed post that Bluesky doesn't have
- **THEN** the call fails as element-not-found and nothing is bookmarked

#### Scenario: Not a post

- **WHEN** a post parameter holds a link to another site, a profile link, or free text
- **THEN** the call fails as an invalid argument and no request is made

### Requirement: Bookmarks can be listed a page at a time

`listBookmarkedPosts` SHALL return one page of the signed-in user's bookmarked posts, newest first, with a `nextCursor` that is null on the last page and that, passed back as `cursor`, returns the following page.

#### Scenario: First page

- **WHEN** an agent calls `listBookmarkedPosts` without a cursor
- **THEN** it receives the newest bookmarked posts and a cursor for the next page, or a null cursor if there are no more

### Requirement: Functions require a signed-in account

Every function SHALL fail with a message saying no account is signed in when Nubecita has no session, including when the service started the app's process itself. While no account is signed in and the app process has run, the functions SHALL be disabled for agents; signing in SHALL enable them again.

#### Scenario: Called while signed out

- **WHEN** a function is executed and no account is signed in
- **THEN** it fails without reading or writing any Bluesky data

#### Scenario: Cold process

- **WHEN** the system binds the service while the app is not running and an account is signed in
- **THEN** the function reads the stored session and completes normally

#### Scenario: Signing out

- **WHEN** the user signs out
- **THEN** the three functions are reported as disabled to agents until an account signs in again

### Requirement: The composer hand-off treats its input as untrusted

The `PREPARE_POST` intent on `MainActivity` SHALL be validated on every delivery (cold start and warm), because any app can send it. Blank or oversized text SHALL open nothing. A reply or quote target that is not a post's canonical, DID-based AT URI SHALL be dropped while the text is kept. The intent's payload SHALL be cleared after it is read so a configuration change cannot open the composer a second time.

#### Scenario: Malformed target from another app

- **WHEN** another app sends the action with valid text and a reply target that is not a post's canonical AT URI
- **THEN** the composer opens with the text as a new post

#### Scenario: Rotation after hand-off

- **WHEN** the device rotates after the composer was opened from the intent
- **THEN** no second composer is opened

### Requirement: Function ids are stable

The id of each function (`<declaring class>#<function name>`) SHALL NOT change without a deliberate, tested change, because agents and the system's enabled-state store reference it.

#### Scenario: Renaming the service class or a function

- **WHEN** the entry-point class or a function is renamed
- **THEN** a unit test fails until the pinned ids are updated on purpose
