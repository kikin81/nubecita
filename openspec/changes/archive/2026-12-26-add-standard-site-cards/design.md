# Design

The approved design is `docs/superpowers/specs/2026-12-26-standard-site-cards-design.md`. This file records the decisions that bind the requirements.

## Context

`ExternalView.data` holds an article or a publication that the server resolved from the records the post refers to. `EmbedUi.External` is read by the feed, quoted posts, widgets, the watch and Explore thumbnails.

## Goals / Non-Goals

**Goals:** show the article's details without changing a plain link card, and leave room for a Subscribe button.

**Non-Goals:** see `proposal.md`.

## Decisions

- **An optional field, not new embed variants.** It is still a link card, so every other reader of `External` keeps working. New variants would change every `when` for the same result.
- **The link, title, summary and picture come from the post.** Someone can share a link to a passage of an article. The article's picture fills in only when the post has none.
- **The card always shows where a link goes.** The publication row replaces the address row only when both are on the same host.
- **The count is its own text in a one-line flow.** One string with an ellipsis would cut the count mid-word.
- **Dates follow the reader's time zone**, as post timestamps do.

## Risks / Trade-offs

- An article card is about 60dp taller than a link card → these posts are rare, about 1 in 70 link cards in the busier sample.
- Two links in one card are easier to mis-tap → the row is at least 48dp tall and separated by a divider.
