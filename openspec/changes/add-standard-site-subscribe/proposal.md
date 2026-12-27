# Proposal

## Why

The article and publication cards name a blog or newsletter, but a reader who likes it has no way to follow it from Nubecita. Bluesky's own app has a Subscribe button there.

## What Changes

- The publication row of both cards gets a Subscribe / Subscribed button.
- A tap creates or deletes the account's `site.standard.graph.subscription` record, and shows the result at once on every loaded post of that publication.
- A guest who taps it signs in first; the app then finishes the subscription.
- There is no button when the server doesn't say whether the account is subscribed.

## Non-goals

- A list of the publications an account subscribes to, or a feed of their articles.
- "People you follow subscribe", and liking an article.
- A button in quoted posts or in the composer's preview.

## Capabilities

### New Capabilities

- `publication-subscriptions`: subscribing to a standard.site publication from its card.

### Modified Capabilities

None.

## Impact

`:data:models`, `:core:feed-mapping`, `:core:post-interactions`, `:core:post-interactions-ui`, `:core:common` (pending sign-in action), `:core:analytics` (two values, no new event or param), `:designsystem`, `:app` (finishing the action after sign-in), bench fixtures. Needs an atproto-kotlin release with the `site.standard` lexicons (`nubecita-xm0r.2`). No database migration. No deviation from the MVI / Compose / Hilt / Room / Coil baseline.
