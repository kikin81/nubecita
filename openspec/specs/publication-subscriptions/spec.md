# publication-subscriptions Specification

## Purpose

Lets a reader subscribe to a standard.site publication, such as a blog or newsletter, from the card that shows it in a post, and keeps that state the same on every loaded post of the publication. It covers when the button is offered, what a tap changes, and how a guest's tap is finished after sign-in.

## Requirements

### Requirement: A publication carries whether the reader subscribes to it

`PublicationUi` SHALL expose `subscription: SubscriptionUi?` with the publication record's address, whether the reader is subscribed, and the address of the reader's subscription record. It SHALL be null when the publication's record is unknown, or when the reader is signed in and the server sent no `viewer`. For a guest it SHALL be present and not subscribed.

#### Scenario: Subscribed

- **WHEN** the server sends a `viewer` with a `subscription` address
- **THEN** the publication is subscribed and carries that address

#### Scenario: The server says nothing about a signed-in account

- **WHEN** the reader is signed in and `viewer` is absent
- **THEN** `subscription` is null

#### Scenario: Signed in and not subscribed

- **WHEN** the server sends a `viewer` without a `subscription` address
- **THEN** `subscription` is present and not subscribed

#### Scenario: Guest

- **WHEN** the reader is a guest and the publication's record is known
- **THEN** `subscription` is present and not subscribed

### Requirement: The publication row offers Subscribe or Subscribed

In a post, the publication row of an article card and of a publication card SHALL show a "Subscribe" or "Subscribed" button when `subscription` is not null. It SHALL be its own screen reader and keyboard stop, name the publication to a screen reader, and open nothing. Cards in a quoted post and in the composer SHALL NOT show it. When the space left beside it is too narrow for the publication's name, the button SHALL move to its own line.

#### Scenario: Tapping Subscribe

- **WHEN** the reader taps Subscribe on an article card
- **THEN** neither the article, the publication nor the post opens

#### Scenario: Nothing known about the subscription

- **WHEN** `subscription` is null
- **THEN** the row has no button

#### Scenario: Large text

- **WHEN** the text size leaves no room for the name beside the button
- **THEN** the button is on its own line below the name

### Requirement: Subscribing is immediate and the same everywhere

A tap SHALL create a `site.standard.graph.subscription` record for the publication, or delete the reader's. Every loaded post of that publication SHALL show the new state, and a subscriber count one higher or lower, before the write returns. A failed write SHALL restore them and show an error. A tap while a write for the same publication is running SHALL do nothing. Unsubscribing SHALL NOT ask for confirmation.

#### Scenario: Two posts of one publication

- **WHEN** the reader subscribes from one of them
- **THEN** both show Subscribed

#### Scenario: The write fails

- **WHEN** the server refuses the write
- **THEN** the button and the count return to what they were and an error shows

### Requirement: A local change holds until the server agrees

After a write, a post seeded with the older state SHALL keep the local one, whether or not that post was loaded when the reader tapped. Once the server reports the same state, its answers SHALL apply again.

#### Scenario: An older page loads after subscribing

- **WHEN** the reader subscribes and another post of that publication loads with "not subscribed"
- **THEN** that post shows Subscribed

### Requirement: A guest signs in and the subscription is finished

A guest's tap SHALL start sign-in with the trigger `subscribe` and write nothing. After sign-in the app SHALL subscribe, unless the account already is subscribed.

#### Scenario: The feed from before sign-in is still on screen

- **WHEN** sign-in finishes and the posts on screen were loaded as a guest
- **THEN** the post whose Subscribe was tapped shows Subscribed
- **AND** other posts of that publication show no button until they are loaded again

#### Scenario: The account already subscribes

- **WHEN** the account that signs in is already subscribed
- **THEN** nothing is written and the subscription stays

### Requirement: Subscribing is counted

A signed-in tap SHALL log `interact_post` with the action `subscribe` or `unsubscribe`.

#### Scenario: Subscribe

- **WHEN** the reader taps Subscribe
- **THEN** `interact_post` is logged with `subscribe`

#### Scenario: Unsubscribe

- **WHEN** the reader taps Subscribed
- **THEN** `interact_post` is logged with `unsubscribe`
