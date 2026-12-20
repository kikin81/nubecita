# Spec Delta

## Purpose

Shows when an account is live on a streaming site, using the status Bluesky already sends with every author, and lets a reader open the stream safely.

## ADDED Requirements

### Requirement: Only a trusted status is treated as live

An author SHALL be treated as live only when their status is the live status type, is not disabled or inactive, has a record URI and a parseable expiry, and embeds an external link whose scheme is exactly `https` and whose host is, or is a subdomain of, one of: `twitch.tv`, `stream.place`, `bluecast.app`, `youtube.com`, `substack.com`, `beehiiv.com`.

#### Scenario: A trusted status
- **WHEN** an author's status is live, active, unexpired and links to `https://stream.place/someone`
- **THEN** the author SHALL be treated as live

#### Scenario: A link that is not https
- **WHEN** the status links to `http://twitch.tv/someone`
- **THEN** the author SHALL NOT be treated as live

#### Scenario: A look-alike host
- **WHEN** the status links to `https://nottwitch.tv/x`, `https://twitch.tv.evil.example/x` or `https://twitch.tv@evil.example/x`
- **THEN** the author SHALL NOT be treated as live

#### Scenario: A disabled status
- **WHEN** the status is marked disabled
- **THEN** the author SHALL NOT be treated as live

#### Scenario: A status the app cannot fully read
- **WHEN** the status has an unknown type, no external link, or an expiry that is not a date
- **THEN** the author SHALL NOT be treated as live and nothing SHALL fail

### Requirement: Relationships hide a live status

An author the viewer blocks, is blocked by, or has muted SHALL NOT be treated as live.

#### Scenario: A muted author
- **WHEN** the viewer has muted an author whose status is otherwise trusted
- **THEN** no live mark SHALL be shown for that author

### Requirement: Expiry is checked when shown and when tapped

Whether a status has expired SHALL be decided when its avatar comes on screen and again when it is tapped, not when the data was fetched or cached.

#### Scenario: A cached post whose stream has ended
- **WHEN** a post is shown from cache after its author's status expiry has passed
- **THEN** no live mark SHALL be shown

#### Scenario: The stream ends while the row is on screen
- **WHEN** a live avatar is tapped after its status expiry has passed
- **THEN** the author's profile SHALL open instead of the live card

### Requirement: A live author's avatar carries a static live mark

A live author's avatar SHALL show a filled eight-lobe shape in the live colour behind the picture, separated from it by a thin gap in the colour of the surface underneath, on post cards, on the focus post of a thread and on the profile. The mark SHALL NOT animate and SHALL NOT change the avatar's size or position.

#### Scenario: A live row lines up with its neighbours
- **WHEN** a live author's post sits between two posts by authors who are not live
- **THEN** the avatar and text of all three rows SHALL be at the same horizontal position

#### Scenario: A live row in a thread
- **WHEN** a live author's post is joined to the posts above and below by a thread line
- **THEN** the line SHALL NOT touch the mark

#### Scenario: Surfaces outside this change
- **WHEN** a live author appears in a chat, a notification, a people list or a quoted post
- **THEN** no live mark SHALL be shown

### Requirement: A live avatar shows a localized LIVE label

Wherever the live mark is shown, the avatar SHALL also show a label over the mark's lower edge reading "LIVE" in English, "EN VIVO" in Latin American Spanish and "AO VIVO" in Brazilian Portuguese. On post cards and the focus post of a thread the label SHALL be the compact one (8sp), SHALL NOT change the avatar's size or position, and SHALL stop growing with the reader's font size at 1.3 times.

#### Scenario: Spanish
- **WHEN** the app language is Latin American Spanish and the profile's account is live
- **THEN** the label SHALL read "EN VIVO"

#### Scenario: A post card
- **WHEN** a live author's post is shown in a list
- **THEN** the avatar SHALL show the compact label, and the label SHALL NOT reach the post's text

#### Scenario: A very large font size
- **WHEN** the reader's font size is twice the default and a live author's post is shown in a list
- **THEN** the label SHALL be no larger than at 1.3 times the default

### Requirement: A live avatar is announced as live

A live avatar SHALL be described to accessibility services with the person's name and that they are live, and its action SHALL be described as opening the live stream, in the app's language.

#### Scenario: Screen reader
- **WHEN** a screen reader focuses a live avatar
- **THEN** it SHALL announce the name, that the person is live, and the action to open the live stream

### Requirement: Tapping a live avatar opens the live card

Tapping a live author's avatar SHALL open the live card. Tapping their name or handle SHALL open their profile as before. An avatar that is not live SHALL behave as before.

#### Scenario: Avatar
- **WHEN** the reader taps a live author's avatar on a post
- **THEN** the live card SHALL open

#### Scenario: Name
- **WHEN** the reader taps the same author's name
- **THEN** the profile SHALL open and the live card SHALL NOT

#### Scenario: Profile avatar
- **WHEN** the reader taps the big avatar on a live account's profile
- **THEN** the live card SHALL open

### Requirement: The live card shows the stream and its actions

The live card SHALL show the stream's preview image when there is one, its title, the site's domain, a "Watch now" action, the author with an "Open profile" action, and a "Report" action when the status can be reported. It SHALL open without a network request.

#### Scenario: Open profile
- **WHEN** the reader taps "Open profile"
- **THEN** the card SHALL close and the author's profile SHALL open, and going back SHALL NOT return to the card

#### Scenario: Open profile from that profile
- **WHEN** the card was opened from the author's own profile and the reader taps "Open profile"
- **THEN** the card SHALL close and nothing else SHALL open

#### Scenario: Report
- **WHEN** the reader taps "Report"
- **THEN** the card SHALL close and the report flow SHALL open for the status

#### Scenario: A button pressed again while the card closes
- **WHEN** the reader activates "Open profile" or "Report" a second time before the card has left the screen
- **THEN** the second activation SHALL do nothing, and the screen the card was opened from SHALL NOT be closed

#### Scenario: The author's handle has changed
- **WHEN** the reader taps "Open profile" on a card whose author has since changed handle
- **THEN** the profile of the account whose avatar was tapped SHALL open

### Requirement: Watch now opens only a trusted https link

"Watch now" SHALL check again that the link is `https` and on the allowed list, then open it in an installed app that handles that site, otherwise in an in-app browser tab. A link that fails the check SHALL NOT be opened. When nothing can open the link, the card SHALL say so.

#### Scenario: The site's app is installed
- **WHEN** the reader taps "Watch now" and an installed app handles the link's site
- **THEN** that app SHALL open

#### Scenario: No app
- **WHEN** no installed app handles the link's site
- **THEN** an in-app browser tab SHALL open at the link

#### Scenario: A tampered link
- **WHEN** the card is restored with a link that is not `https` or not on the allowed list
- **THEN** nothing SHALL open and the card SHALL say the stream could not be opened

### Requirement: Guests can watch

A reader who is not signed in SHALL be able to see the live mark, open the live card and use "Watch now". "Report" SHALL close the card and ask them to sign in.

#### Scenario: A guest reports
- **WHEN** a guest taps "Report" on the live card
- **THEN** the card SHALL close and the sign-in prompt SHALL be shown
