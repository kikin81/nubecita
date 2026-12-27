# Proposal

## Why

Blogs and newsletters published with standard.site appear on Bluesky with their publication, date and reading time. Nubecita receives the same data and drops it, so the post shows a plain link card and the reader can't tell an article from any other link.

## What Changes

- A shared article keeps today's link card and adds its date, its reading time and a row for its publication.
- A shared publication shows as a publication: icon, name, address, subscriber count and description.
- The article and its publication are separate links. In a quoted post neither is a link of its own.
- When the address and the subscriber count don't both fit, the count is left out whole.
- Every other link card stays as it is.

## Non-goals

- The Subscribe button (`nubecita-xm0r.3`), likes and "people you follow subscribe".
- Making these cards from our composer (`nubecita-kpqb`).
- Cards for gallery and livestream links, and for links sent in a chat message.
- Applying labels a publication puts on its own article.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `data-models`: the two `External` embeds carry an optional article or publication.
- `feature-feed`: the shared mapper reads the hydrated data of a link embed.
- `design-system`: the link card draws an article or a publication.

## Impact

`:data:models`, `:core:feed-mapping`, `:designsystem`, bench fixtures. No SDK change (the types are in atproto-kotlin 11.0.0), no database migration (the feed cache stores the post as sent), no new analytics event. No deviation from the MVI / Compose / Hilt / Room / Coil baseline.
