# Proposal

## Why

Someone who opens Nubecita without a session sees a login wall and nothing else, and the numbers say most people stop there: in the week of 2026-12-08, 94 real devices were active (147 in early October), 24 installed against 27 that uninstalled, and only 32 of the 94 opened a feed. Sign-in itself is healthy (25 started, 21 finished), so the loss happens before sign-in, not in it. Bluesky's public AppView serves most of what a reader wants without credentials, and the app already ships an unauthenticated client for it.

## What Changes

- A person with no session lands on the public Discover feed inside the normal app shell and can read feeds, threads, profiles, people search, trends, suggested feeds and starter packs.
- Notifications, Chats and the "You" tab stay in the navigation bar and show a sign-in prompt in place. So do post search and the trending video feed, which the public AppView refuses without a session.
- Like, repost, bookmark, follow, reply, quote, compose and every other account action start sign-in. Sign-in is drawn over the screen the reader is on; afterwards they are on that same screen with the action done (reply, quote and compose open the composer).
- The intro screen stays for first launch and gains a "Browse first" exit. After that, a signed-out launch opens straight into browsing.
- **BREAKING** (routing): a session that is signed out or expires no longer routes to the login screen. The reader lands in browsing on a fresh shell, with a one-time "sign in again" prompt after an expiry.
- Accounts labelled `!no-unauthenticated`, and their posts, are hidden from guests.
- Read repositories obtain their client from one session-aware seam instead of always requiring a session. Writes and personal reads are unchanged.
- Guest analytics: a session-state user property, a `sign_in_prompt` event, and the trigger carried through the sign-in funnel.
- A bench scenario and two journeys that cover the guest round trip offline.

Deviation from the baseline: none in MVI, Compose, Hilt, Room or Coil. Two things are new in kind. The outer navigation host gains a scene strategy (an overlay for sign-in), which only the inner host has today. And the feed cache gains a partition whose key is not an account.

## Non-goals

- Post search, the trending video feed and a profile's Likes tab for guests: the public AppView does not serve them without a session.
- A multi-feed pager, Settings, or any write for guests.
- Changes to widgets, Wear or AppFunctions; each already has a signed-out state.
- The OAuth confidential-client flip (`nubecita-xg9g`). It is planned alongside (see `docs/superpowers/specs/2026-12-16-logged-out-browsing-design.md` §13) and is not part of this change.
- Registering for more `bsky.app` links (`nubecita-kf6k`), CI-generated baseline profiles from a guest session (`nubecita-udg8`), and the "Edited" label (`nubecita-3uc2`).

## Capabilities

### New Capabilities

- `guest-browsing`: what a person with no session can read, which screens show a sign-in prompt instead, what content is withheld from guests, and how first launch, sign-out and expiry lead into browsing.
- `sign-in-at-action`: starting sign-in from an account action, keeping the screen beneath alive, returning to it, and finishing the action.

### Modified Capabilities

- `app-splash-routing`: the session router sends a signed-out person to browsing (or to the intro on first launch) instead of the login screen, and removes sign-in screens above the shell on sign-in instead of replacing the stack.
- `app-navigation-shell`: the shell's state is discarded when a session ends even though the destination is the shell again; it is kept when a guest signs in.
- `atproto-networking`: a session-aware client for reads the public AppView serves, alongside the existing anonymous and authenticated clients.

## Impact

- **Modules:** `:core:auth` (client seam; the anonymous client moves here from `:core:actors`), `:core:feed-mapping` and the account mappers (guest content rule), `:core:feed-cache`, `:core:feeds`, `:core:posts`, `:core:profile`, `:core:actors`, `:core:suggestions`, `:core:post-interactions`, `:core:post-interactions-ui`, `:core:common` (navigation marker, push guard), `:core:analytics`, `:designsystem` (`SignInPrompt`), `:feature:feed`, `:feature:search`, `:feature:profile`, `:feature:postdetail`, `:feature:starterpack`, `:feature:onboarding`, `:feature:login`, `:app` (router, shell, outer navigation host, bench scenario, journeys).
- **Network:** more traffic to `public.api.bsky.app`, which rate-limits per IP and caches responses for 30 seconds.
- **Data:** no schema change. A `"guest"` partition appears in the account-keyed feed tables.
- **Analytics:** one user property, one event, one param reused on two existing events; `docs/analytics.md` updated.
- **Delivery:** one `gh stack` of 13 PRs under epic `nubecita-pxvc`, one release. At least one child is titled `feat` so the release reaches Play.
- **Coordination:** the child that changes OAuth redirect delivery edits the same files as `nubecita-hhw9` (post-flip cleanup); the two must not run concurrently.
