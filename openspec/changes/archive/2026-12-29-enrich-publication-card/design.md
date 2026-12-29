# Design

## Context

The first version (`2026-12-26-add-standard-site-cards`) left the cover out. Of 8 publication shares sampled from the public API on 2026-12-29, 7 had a picture, all had subscribers to show, and 7 named a platform.

## Goals / Non-Goals

**Goals:** a publication card that says more, without a taller footer than it needs.

**Non-Goals:** see `proposal.md`.

## Decisions

- **The cover keeps the link card's 1.91:1, not a 3:1 banner.** Bluesky's mockup crops to about 3:1. Tried on the 7 sampled pictures, that cut headings and text off most of them, because platforms generate them at 1.91:1 with text in them. A 3:1 strip is also too short for the content warning and its two buttons.
- **Subscribe shares the subscribers' line.** The mockup gives the button and the platform a row of their own. Sharing saves that row in the feed.
- **The app's colours, not the publication's.** Unchanged from the first version: a theme is picked by a stranger and can be unreadable in dark mode.
- **Muted and blocked people are left out of the pictures.** The server's `subscribers` are picked by account id and take no account of the reader.

## Risks / Trade-offs

- The card is taller by its picture → the same height as any link card with one.
- The platform is the server's guess, "not verified provenance" → it is shown as plain text and nothing depends on it.
