# Design

The approved design is `docs/superpowers/specs/2026-12-26-standard-site-subscribe-design.md`. This file records the decisions that bind the requirements.

## Context

The server resolves a publication into `viewArticlePublication`: its record is in `associatedRefs`, and the account's own subscription in `viewer.subscription`. Public reads have no `viewer`.

## Goals / Non-Goals

**Goals:** subscribe and unsubscribe from the card, with the same answer on every screen.

**Non-Goals:** see `proposal.md`.

## Decisions

- **The state lives in `PostInteractionsCache`.** Every screen that shows posts already merges it. A separate cache would need a second merge in each of them, and state inside the button would disagree between two posts of one publication.
- **One change covers every cached post of the publication**, as thread mute covers a thread. It is held until the server agrees, and a post loaded meanwhile takes it over.
- **No answer means no button.** Without knowing that the account is not subscribed, a write could create a second subscription, and deleting one would leave the other.
- **The cache sets, it never toggles.** The caller passes the wanted state, so finishing a guest's tap can't undo a subscription the account already had.
- **The button moves below the name when space is short**, by a minimum width for the name that grows with the text size.

## Risks / Trade-offs

- The app's sign-in permission (`transition:generic`) should cover the new collection but hasn't been tried → one subscribe and unsubscribe on a real account before merging.
- The server may be behind after a write → the local change holds until it catches up.
