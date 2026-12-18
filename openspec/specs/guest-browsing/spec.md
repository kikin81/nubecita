# guest-browsing Specification

## Purpose

Lets a person with no session read Bluesky's public content inside the normal app shell, and defines which screens ask for sign-in instead, which content is withheld from guests, and how first launch, sign-out and session expiry lead into browsing.

## Requirements

### Requirement: A guest lands on the public Discover feed

When no session exists, the Feed tab SHALL show Bluesky's public Discover feed and SHALL be the first screen of the shell. The guest's Feed tab SHALL offer Discover only: it SHALL NOT offer Following and SHALL NOT show feeds pinned by an account that previously used the device.

#### Scenario: Signed-out launch after the intro has been seen

- **WHEN** the app starts with no session and the intro has been seen before
- **THEN** the shell opens on the Feed tab showing posts from the public Discover feed, with no login screen in front of it

#### Scenario: Pins of a previous account are not shown

- **WHEN** an account with pinned feeds signs out and the app is then used as a guest
- **THEN** the Feed tab offers Discover only

#### Scenario: A feed that requires a viewer

- **WHEN** a guest opens a feed whose generator refuses requests without a signed-in viewer
- **THEN** the screen shows the sign-in prompt, not an error

### Requirement: Public content is readable without a session

A guest SHALL be able to open a post thread, another account's profile with its Posts, Replies, Media and Feeds tabs and its followers and following lists, a feed generator, a starter pack, the media viewer, people search with typeahead, feed search, starter-pack search, Trends and Explore. None of these SHALL show an authentication error to a guest.

#### Scenario: Opening a thread as a guest

- **WHEN** a guest taps a post in Discover
- **THEN** the thread opens with the post and its replies

#### Scenario: Opening a profile as a guest

- **WHEN** a guest taps an author
- **THEN** the profile opens with the author's posts, and no Likes tab is offered

#### Scenario: Searching for people as a guest

- **WHEN** a guest types a name in Search
- **THEN** matching accounts are listed

#### Scenario: A link to a public post with no session

- **WHEN** the app is opened from a link to a public post and no session exists
- **THEN** the post's thread opens

### Requirement: Screens that need an account show a sign-in prompt in place

For a guest, the Notifications, Chats and You tabs, the Posts tab of search results, hashtag pages and the trending video feed SHALL show a sign-in prompt in place of their content and SHALL NOT issue their network requests. The navigation bar or rail SHALL show the same destinations in the same order as for a signed-in person. The prompt SHALL offer "Sign in" and "Create account" and SHALL name what signing in gives on that screen.

#### Scenario: Notifications tab as a guest

- **WHEN** a guest selects the Notifications tab
- **THEN** the tab shows the sign-in prompt, the navigation bar is unchanged, and no notifications request is made

#### Scenario: Post search as a guest

- **WHEN** a guest submits a search and opens the Posts tab
- **THEN** the tab shows the sign-in prompt and no post-search request is made, while the People and Feeds tabs show results

#### Scenario: Tapping a hashtag as a guest

- **WHEN** a guest taps a hashtag in a post
- **THEN** the hashtag page opens showing the sign-in prompt, no post-search request is made, and no error is shown

#### Scenario: The prompt gives way after sign-in

- **WHEN** a guest signs in while a tab is showing the sign-in prompt
- **THEN** that tab shows its real content without the reader navigating

### Requirement: A screen is private unless it is declared guest-accessible

A destination SHALL be shown to a guest only if it has been declared guest-accessible. A destination with no declaration SHALL be treated as private: shown as the sign-in prompt when it is already on a stack, and handled as an account action when a guest tries to open it.

#### Scenario: An unclassified destination

- **WHEN** a destination that has not been declared guest-accessible is restored onto a tab's stack for a guest
- **THEN** the sign-in prompt is shown and the destination's own content is not composed

#### Scenario: The You tab versus another account's profile

- **WHEN** a guest selects the You tab, and separately opens another account's profile
- **THEN** the You tab shows the sign-in prompt and the other account's profile shows its content

### Requirement: Accounts that ask to be shown only to signed-in people are hidden from guests

For a guest, an account carrying the `!no-unauthenticated` label SHALL be omitted from every list of accounts, and its posts SHALL be omitted from every list of posts. Opening its profile, or a thread focused on one of its posts, SHALL show the sign-in prompt with copy saying the account asks to be shown only to signed-in people. One of its posts quoted inside another post SHALL render as an unavailable post. For a signed-in reader nothing SHALL change.

#### Scenario: A labelled author in Discover

- **WHEN** the public Discover feed returns a post whose author carries the label
- **THEN** a guest's feed does not contain that post

#### Scenario: A labelled account in people search

- **WHEN** a guest's people search matches an account carrying the label
- **THEN** the account is not listed

#### Scenario: A direct link to a labelled author's post

- **WHEN** a guest opens a thread focused on a post by an account carrying the label
- **THEN** the sign-in prompt is shown and the post's text and media are not

#### Scenario: A signed-in reader

- **WHEN** a signed-in reader loads the same feed
- **THEN** the labelled author's post is shown as it is today

### Requirement: The guest rule is never applied while the session is still loading

Whether a reader is a guest SHALL be decided from a resolved session state only. While the session state is still loading, no request SHALL be sent to the public endpoint on the reader's behalf and no content SHALL be withheld as if the reader were a guest.

#### Scenario: Cold start of a signed-in reader

- **WHEN** a signed-in reader starts the app and a screen requests data before the session has finished loading
- **THEN** the request waits and is then sent with the reader's session, and the response shows the reader's own like and follow state

#### Scenario: Labelled author during loading

- **WHEN** posts are mapped for display while the session state is loading
- **THEN** no post is hidden under the `!no-unauthenticated` rule

### Requirement: Guests get the default content filters

A guest SHALL see content under the default moderation settings: adult content disabled, with the default visibility for each label.

#### Scenario: Adult-labelled media as a guest

- **WHEN** a guest's feed contains a post labelled as adult content
- **THEN** it is treated as it is for a signed-in reader who has never changed the defaults

### Requirement: First launch offers browsing from the intro screen

On the first launch with no session the intro screen SHALL be shown. It SHALL offer "Browse first" in addition to its sign-in and create-account actions. "Browse first" and "Skip" SHALL open browsing; choosing to sign in SHALL open the login screen over browsing, so that going back from login is browsing and not leaving the app. Each of these SHALL mark the intro as seen.

#### Scenario: Browse first

- **WHEN** a new install shows the intro and the person taps "Browse first"
- **THEN** the Discover feed is shown, and the intro is not shown on the next launch

#### Scenario: Back from login reached through the intro

- **WHEN** a person taps "Sign in" on the intro and then goes back from the login screen
- **THEN** they are browsing as a guest

### Requirement: A session that ends leads into browsing

When a session ends, by sign-out or by expiry, the reader SHALL land in browsing as a guest and no private screen from the ended session SHALL remain reachable. After an expiry, and not after a deliberate sign-out, a prompt saying the session ended and offering to sign in again SHALL be shown once.

#### Scenario: Session expires while reading

- **WHEN** a signed-in reader's session is cleared because it expired
- **THEN** the Discover feed is shown as a guest with a one-time prompt offering to sign in again

#### Scenario: Sign-out from a chat

- **WHEN** a reader signs out while a chat thread is on a tab's stack
- **THEN** browsing is shown and going back never reaches the chat thread

### Requirement: Background work that needs a session does not run for a guest

Periodic and foreground-triggered requests that need a session, including notification polling and the muted-accounts refresh, SHALL NOT be issued while no session exists.

#### Scenario: Guest leaves the app open

- **WHEN** a guest keeps the app in the foreground for several minutes
- **THEN** no notification or muted-accounts request is made

### Requirement: Guest usage is measurable

Analytics SHALL distinguish guests from signed-in readers on every event, and SHALL record each time a sign-in prompt or sign-in is triggered together with what triggered it and on which surface. The trigger SHALL be carried through to the sign-in launch and completion events.

#### Scenario: A guest opens a feed

- **WHEN** a guest views the Discover feed
- **THEN** the feed-view event is recorded and is attributable to a guest

#### Scenario: A guest taps like

- **WHEN** a guest taps like and sign-in starts
- **THEN** a sign-in prompt event is recorded with the trigger `like` and the surface it came from, and a completed sign-in that follows carries the same trigger

### Requirement: The guest round trip can be exercised offline

The bench build SHALL offer a launch scenario that starts with no session, serves the public read surface from fixtures, and completes sign-in without a network, so the guest flows can be run as journeys.

#### Scenario: Guest scenario on the bench build

- **WHEN** the bench build is launched with the guest scenario
- **THEN** the Discover feed is shown from fixtures with no session, and signing in completes offline
