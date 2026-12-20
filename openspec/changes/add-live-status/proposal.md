# Proposal

## Why

Someone who is live on Bluesky (an `app.bsky.actor.status` record pointing at a stream) looks like everyone else in Nubecita: there is no sign on their avatar and no way to reach the stream. The official app and other clients show it, so Nubecita readers miss streams their own follows are running.

## What Changes

- A post author with a trusted live status gets a static live mark on their avatar on post cards, on the focus post in a thread, and on their profile, each with a localized LIVE label (a compact one on the 40dp list avatars).
- Tapping a live avatar opens a live card with the stream's preview, title and site, a "Watch now" action, the author with "Open profile", and "Report".
- "Watch now" opens the stream's own app when it is installed, otherwise an in-app browser tab. Only `https` links on a built-in list of streaming sites are ever shown or opened.
- The card is a bottom sheet on narrow windows and a centered dialog on wide ones, through a new reusable presentation for `MainShell` routes.
- A live status can be reported.
- The offline bench build gains a live account and the cases that must not show as live.

Design and plan: `docs/superpowers/specs/2026-12-19-live-status-design.md`, `docs/superpowers/plans/2026-12-19-live-status.md`. Epic: `nubecita-zwoc`.

## Non-goals

- Going live or editing one's own status.
- Any motion on the mark. 120hz scrolling comes first; V1 is static.
- Rechecking expiry on a timer while a row is on screen.
- The server-configured parts of Bluesky's rule (extra hosts, per-account exceptions).
- The mark on avatars outside post authors and the profile: chats, notifications, people lists, quoted posts, the video feed, the media viewer, the composer, widgets, the watch.
- Moving the existing Report and Block sheets onto the new presentation.

## Capabilities

### New Capabilities
- `live-status`: which statuses are trusted as live, where and how the live mark is shown, what tapping it does, the live card and how a stream is opened.

### Modified Capabilities
- `app-navigation-shell`: adds a sheet-or-dialog presentation for sub-routes, with its dismissal guarantees.
- `feature-moderation`: adds a live status as a reportable subject.

## Impact

- New modules `:feature:livenow:api` and `:feature:livenow:impl`.
- `:data:models` (`AuthorUi` gains an optional live status), `:core:feed-mapping`, `:designsystem` (avatar, post cards, a live colour token), `:feature:profile:impl`, `:core:post-interactions-ui`, `:core:common` (navigation metadata), `:app` (a second overlay scene strategy in `MainShell`), `:feature:moderation`, `:core:analytics` (one event reusing a registered parameter), bench fixtures and their generator.
- No new network call and no new dependency: the status already arrives on every profile view in atproto-kotlin 10.10.0, and `androidx.browser` is already used.
- No deviation from the MVI / Compose / Hilt / Room / Coil baseline.
