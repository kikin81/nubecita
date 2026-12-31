# Proposal

## Why

A publication shared on its own shows as a small text row, although the post nearly always has a cover picture and the server also sends some subscribers and the platform. Bluesky's upcoming card shows all of it, and ours looks bare beside it.

## What Changes

- The publication card shows the post's picture across the top, or the publication's own when the post has none.
- Its icon and name are larger, and the platform ("Leaflet") follows the address.
- The subscriber count moves to a line of its own, after up to three subscribers' pictures, with the Subscribe button at the end of it.
- A content warning on the post now covers this picture too.
- An article's card stays as it is.

## Non-goals

- The publication's own theme colours.
- Saying which people the reader follows subscribe. They only come first among the pictures.
- A menu on the card, and taps on the subscribers' pictures.

## Capabilities

### New Capabilities

None.

### Modified Capabilities

- `data-models`: a publication carries a few subscribers and its platform.
- `feature-feed`: the mapper picks them, and falls back to the publication's picture.
- `design-system`: the publication card's new layout.

## Impact

`:data:models`, `:core:feed-mapping`, `:designsystem`, bench fixtures. No SDK change (atproto-kotlin 11.1.0 has the fields), no database migration, no new string, no new analytics event. No deviation from the MVI / Compose / Hilt / Room / Coil baseline.
