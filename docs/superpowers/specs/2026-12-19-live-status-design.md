# Live status: design

Date: 2026-12-19 · Status: go-ahead given by Francisco 2026-12-19 ("write it up and start the 5-PR stack")
Epic: `nubecita-zwoc` (children `.1` to `.5`, one PR each) · OpenSpec change: `openspec/changes/add-live-status/` · Plan: `docs/superpowers/plans/2026-12-19-live-status.md`

## Intent

Show when someone is live. An account that has set a Bluesky live status
(`app.bsky.actor.status`) gets a live treatment on its avatar; tapping the
avatar opens a card with the stream preview and a "Watch now" button.

Why: the official app and other clients already show this, so a live streamer
is invisible in Nubecita today. Francisco asked for the mark to be Material 3
Expressive and subtle at once, and set one hard limit: 120hz scrolling comes
first, so V1 has no motion.

## Goals

- A live author's avatar carries a static, filled 8-lobe "burst" in the live
  red, on every post card and on the profile's big avatar.
- Tapping a live avatar opens the live card: a bottom sheet below 840dp, a
  centered dialog from 840dp. The name and handle still open the profile.
- "Watch now" opens the stream in its own app when one is installed, otherwise
  in a Custom Tab.
- The profile's big avatar also shows a localized LIVE pill (English, es-419,
  pt-BR).
- Only a status that passes the trust rule below is ever shown as live.
- The bench build has a live account and the cases that must not show as live,
  so all of this is testable offline.
- The sheet-or-dialog presentation is a reusable scene strategy, not something
  built for this one card.

## Non-goals

- Going live or editing your own status.
- Motion of any kind on the mark (a later version may add it on the profile).
- Rechecking expiry on a timer while a row sits on screen.
- The server-driven parts of Bluesky's rule (extra hosts and per-account
  exceptions from its app config). The allowed-site list is built in.
- The mark on any other avatar: chats, notifications, people lists and actor
  rows, quoted posts, avatar groups, the video feed's chrome, the media viewer,
  the composer, widgets, the watch.
- A "LIVE" overlay on link-card embeds inside posts.
- Evaluating labels on the status record itself.
- Moving the existing Report and Block sheets onto the new scene strategy.

## Anti-goals

- Any per-frame work, animation or layout shift in a list row because someone
  is live.
- A live mark that leads to a link the trust rule did not pass.
- Launching anything that is not `https://`.
- The word LIVE at 40dp. It fails on text size, accessibility and translation
  ("EN VIVO" and "AO VIVO" are seven characters).

## Constraints

- 120hz scroll is a hard requirement. The burst is drawn from a path cached per
  size (a value-compared modifier node), allocates nothing per frame, and does
  not change the avatar's measured size.
- No new network call. `status` already arrives on every `ProfileViewBasic`,
  `ProfileView` and `ProfileViewDetailed` in atproto-kotlin 10.10.0
  (`io.github.kikin81.atproto.app.bsky.actor.StatusView`).
- The feed cache stores the wire post, author included, so a cached status can
  outlive the stream. Expiry is therefore checked at display time, never baked
  in at mapping time.
- New strings ship with es-419 and pt-BR translations in the same commit.
- minSdk is 28; `FLAG_ACTIVITY_REQUIRE_NON_BROWSER` needs API 30.
- The epic lands as one `gh stack` of five PRs (see "Delivery").

## Approaches

**How the card is presented**

1. *A new reusable "sheet or dialog" scene strategy* — **picked**. A route
   tagged `adaptiveSheet()` is a bottom sheet below 840dp and a centered card
   from 840dp, alongside the existing `adaptiveDialog()`. One extra piece in
   the shell, with its tests and journeys; the Report and Block sheets could
   move onto it later.
2. *A route that draws its own `ModalBottomSheet`*, as Report does today. No
   shell work and about one PR smaller, but a tablet gets a wide sheet instead
   of a dialog, and it adds a third copy of a pattern worth migrating.
3. *Reuse `adaptiveDialog()`*. Rejected: it is full-screen on phones.
4. *A per-screen overlay host* (launcher + overlay state + `CompositionLocal`).
   Rejected: `CLAUDE.md` names this an anti-pattern.

Francisco picked 1.

**Where the status lives**

On the author: `AuthorUi` gains an optional `liveStatus`. A separate store
keyed by account was rejected: it would shadow what the server already sends
on every author.

**When a stream ends**

Checked when a row comes on screen and again on tap; an expired tap opens the
profile. Bluesky also rechecks every minute; Francisco agreed to leave that
out of V1.

## The design

### 1. Data and the trust rule

`:data:models` gains `LiveStatusUi` (`@Immutable`), carried as
`AuthorUi.liveStatus: LiveStatusUi? = null` and on the profile's
`ProfileHeaderUi`:

| Field | From |
|---|---|
| `uri`, `cid` | the status record's AT URI and CID (the report subject); `cid` may be null |
| `expiresAt` | `StatusView.expiresAt` |
| `link` | the external embed's `uri` |
| `domain` | the link's host without a leading `www.`, for display |
| `title` | the embed's title, or the link when the title is blank |
| `thumbUrl` | the embed's thumb, or null |

It also has `fun isLiveAt(now: Instant): Boolean = now < expiresAt`.

One pure function in `:core:feed-mapping` turns a wire `StatusView` into a
`LiveStatusUi?`. It returns a value only when **all** of these hold (this
mirrors the official client's rule as read from its source on 2026-12-19):

- `status == "app.bsky.actor.status#live"`
- `isDisabled` is not true, and `isActive` is not false
- the record `uri` is present
- `expiresAt` is present and parses
- the embed is an `app.bsky.embed.external#view`
- its link parses, its scheme is exactly `https`, and its host is on the
  allowed list or a subdomain of an entry: `twitch.tv`, `stream.place`,
  `bluecast.app`, `youtube.com`, `substack.com`, `beehiiv.com`

The mapper does not look at the clock. Every author mapper calls it
(`ProfileViewBasic.toAuthorUi()`, `ProfileView.toAuthorUi()`, the profile
header mapper), and each also returns no live status when the viewer blocks,
is blocked by, or has muted the author.

The allowed list is one constant, with a comment naming its source and date.

### 2. The live mark

The look was chosen from mockups. The picked option ("2b") is committed beside
this document as `2026-12-19-live-status-mark.png`, and the profile options as
`2026-12-19-live-status-profile.png`.

- **Shape:** an 8-lobe soft burst, filled, behind the circular picture. In dp,
  at every avatar size: a 1.5dp gap around the picture, then the shape with a
  mean radius 4.6dp beyond the picture's edge and lobes of ±2.1dp (so valleys
  sit about 2.5dp out and peaks about 6.7dp out). `RoundedPolygon.star` with
  eight points, or Material's `MaterialShapes.Sunny`, are both acceptable if
  the result matches the mockup.
- **Colour:** a dedicated design-system colour, not the `error` role (which is
  salmon in dark): `Error50` (#DC362E) in dark, `Error40` (#BA1A1A) in light.
- **Gap colour:** a parameter. The caller passes the colour of the surface the
  avatar sits on so the gap never shows a mismatched ring. Every post list in
  the app paints its cards on `surface` (the feed included), as the profile
  does, so that is the default; a host that paints a card another colour
  passes it.
- **No layout change:** the burst is drawn outside the avatar's bounds. The
  avatar's measured size and position are the same live or not, so a live
  row's text column lines up with every other row. `PostCard` has 20dp
  horizontal and 14dp vertical padding, which the 6.7dp overflow fits inside.
- **Thread connectors:** `PostCard` stops its connector line 6dp short of the
  avatar, and the burst's top and bottom lobes would touch it. On a live row
  the connector stops further away, leaving at least 3dp between line and
  burst. The burst's shape and rotation do not change.
- **Touch target:** the live avatar's tap target is at least 48dp, without
  changing layout and without taking taps that land on the name or handle.
- **Where:** `PostCard`, `FocusPostCard` (post detail), and the profile hero.
- **Profile hero.** The hero's avatar is not a `NubecitaAvatar`: it is an
  image inside a 104dp `surface` disc that is clipped to a circle and sits
  half over the banner (`ProfileHero.kt`, with a second copy in the loading
  skeleton). That disc is today's 4dp ring. When live, the ring takes the
  burst's own shape, 3dp larger all round (option "H3" in the profile
  mockup), so the red always sits on the page colour whatever the banner
  shows, and the clip no longer cuts the burst. **Pending Francisco's pick
  among H1–H4; H3 is the default.**
- **Profile hero only:** a pill over the avatar's bottom edge reading "LIVE" /
  "EN VIVO" / "AO VIVO", 20dp tall, 11sp bold, with a 2.5dp outline in the
  surface colour. The pill is white on the theme's live colour, as in the
  mockup. White on `Error50` is 4.56:1, which passes AA for text by a thin
  margin, so a test pins it.
- **Accessibility:** the live avatar's content description says the person is
  live ("Marisol Vega, live"), and its click label says what the tap does
  ("View live stream details"). All localized.
- **Liveness at display time:** the composable decides once when it enters
  composition, `remember(status) { status?.isLiveAt(now) == true }`. Fixtures
  and previews use a far-future expiry so screenshots are deterministic.

### 3. Tapping

- **Post cards.** `PostCallbacks` gains an optional `onLiveAvatarTap`. On an
  avatar tap `PostCard` rechecks expiry: still live and the callback is set →
  `onLiveAvatarTap(author)`; otherwise the existing `onAuthorTap(author)`. So
  an expired tap, or a screen that has not wired the callback, opens the
  profile exactly as today.
- **The focus post in post detail.** `FocusPostCard` has no avatar tap target
  today: the avatar and both name lines are one clickable row, and the avatar
  has no content description so the name is not read twice. When the author
  is live, the avatar becomes its own tap target with its own description and
  click label and follows the same rule as `PostCard`; the name lines still
  open the profile. When not live, nothing changes.
- **Wired once.** Every post screen already uses `rememberPostInteractions`
  (`:core:post-interactions-ui`); the live tap is supplied there and pushes
  the card's route. No per-screen ViewModel event.
- **Profile hero.** The big avatar is not tappable today. When live it becomes
  tappable and opens the card, through a `ProfileEvent` and a navigation
  effect like the rest of that screen.

### 4. The live card (`:feature:livenow:{api,impl}`)

`:api` holds one `NavKey`, `LiveNow`, carrying everything the card shows, so
it opens instantly with no fetch: the author's did, handle, display name,
avatar and verification tier, plus the `LiveStatusUi` fields.

`:impl` registers it on `@MainShell` with `adaptiveSheet()` metadata.

```
┌──────────────────────────────────┐
│ ┌──────────────────────────────┐ │
│ │ [LIVE]                       │ │   stream thumbnail, 16:9
│ │          thumbnail           │ │   (a plain strong-fill block when
│ └──────────────────────────────┘ │    there is no thumb)
│ Shape morphing in Compose, from  │   title
│ scratch                          │
│ ◍ stream.place                   │   site
│ ┌──────────────────────────────┐ │
│ │        Watch now  ↗          │ │   primary button
│ └──────────────────────────────┘ │
│ ──────────────────────────────── │
│ (av) Marisol Vega ✓  [Open profile]│  author row
│      @marisol.dev                │
│                          Report  │   text link
└──────────────────────────────────┘
```

- **Watch now** is described for a screen reader with where it goes ("Watch
  now on stream.place, opens another app"). Localized.
- **Open profile** closes the card and opens the profile. If the card was
  opened from that same profile, it only closes.
- **Report** closes the card, then opens the existing report sheet with the
  status record as the subject. Nobody returns to the card afterwards. It
  needs a new report subject for a live status (a strong ref, like a post,
  with its own title wording). Hidden when the status has no `cid`.
- **Guests** can open the card and watch. Report closes the card and then
  goes through the existing sign-in gate, like every other private action
  (the gate's login screen would otherwise open underneath the card).
- **The card never outlives its own route.** Every action that leaves the
  card pops it first, so the scene strategy only ever has to draw a card that
  is the top entry.
- **An ended stream does not close an open card.** The card shows what it was
  opened with; only the avatar and the tap check expiry.
- No "beta" footnote.
- Analytics: one event, `live_card_action`, with the already-registered
  `action_type` param (`open`, `watch`, `profile`, `report`). No new GA4
  dimension. Added to `docs/analytics.md`.

**Launching the stream.** In order:

1. Refuse unless the link's scheme is `https` and its host still passes the
   allowed list (checked again here, because a restored route is input).
2. On API 30+, try a plain view intent with
   `FLAG_ACTIVITY_REQUIRE_NON_BROWSER`. Android only resolves that to an app
   that has verified the link's domain, so it opens Twitch, YouTube or
   Streamplace when installed and nothing else.
3. Otherwise, or below API 30, open a Custom Tab.
4. If nothing can open it, say so **inside the card**. The shell's snackbar
   host sits underneath a sheet or dialog. (As built: a note under the button,
   announced as a polite live region; see "As built" below.)

The decision logic sits behind a small interface so it is unit-tested without
an `Activity`.

### 5. The sheet-or-dialog scene strategy

- `adaptiveSheet()` metadata in `:core:common:navigation`, beside
  `adaptiveDialog()`.
- `AdaptiveSheetSceneStrategy` in `:app` under `shell/adaptive/`, an
  `OverlayScene` wired into `MainShell`'s `sceneStrategies` before the
  list-detail strategy. It uses **the same width gate** as
  `AdaptiveDialogSceneStrategy`, so the two always flip together.
- Below the gate: a modal bottom sheet (the app's `NubecitaModalBottomSheet`)
  sized to its content, with no half-open state.
- At or above it: a centered card sized to its content, at most 560dp wide,
  with a scrim.
- The screen underneath stays composed (`overlaidEntries`), as with the dialog
  strategy.
- **Dismissal.** Predictive back, system back, a scrim tap, a swipe down on
  the sheet and Esc in a desktop window each pop the route **exactly once**,
  after the sheet's exit animation, and leave nothing behind in the back
  stack. Two triggers racing (a swipe during a programmatic close) must not
  pop twice. A route removed from underneath (Open profile) must not strand a
  sheet.
- A fold, unfold or resize while the card is open moves it between sheet and
  dialog and keeps its state.
- Documented in `docs/adaptive-layouts.md` and `CLAUDE.md` next to
  `adaptiveDialog()`.

### 6. Bench and tests

Bench serves wire JSON from `core/auth/src/bench/assets/xrpc/` through the
real mappers, so the fixtures carry real `status` objects:

| Account | Status | Must show as live |
|---|---|---|
| one timeline author with several posts | `stream.place` link, expiry in 2099 | yes |
| a second author | same, expiry in 2020 | no (expired) |
| a third author | allowed site, future expiry, `isDisabled: true` | no (disabled) |
| a fourth author | `example.com` link, future expiry | no (off-list) |

The live author's `getProfile` fixture carries the same status. The guest
fixture set gets one live author too. The marketing fixture set
(`xrpc-marketing`) is left alone so Play screenshots do not change.

- **Unit tests:** the trust rule, one case per bullet in section 1 plus
  `http://`, a subdomain, a look-alike host (`nottwitch.tv`,
  `twitch.tv.evil.example`) and a missing expiry; `isLiveAt`; the launch
  decision; the scene strategy's gate and scene identity; the card's
  ViewModel.
- **Screenshot tests:** the avatar burst (light, dark, a red avatar), a live
  `PostCard`, the profile hero in three languages, the card at sheet and
  dialog width. Baselines come from the CI bot.
- **Instrumented:** the strategy's dismissal paths and the sheet↔dialog move.
- **Journey:** a new `live_status` journey (phone, then tablet width; then
  `--es scenario guest`), and a rerun of `tab_state_retention` and
  `pane_boundary_state_retention`, which `CLAUDE.md` requires after touching
  `MainShell` or a scene strategy.

## Delivery

One epic, one `gh stack`, five PRs, bottom to top:

1. Live status on the author: model, trust rule, mappers, tests.
2. The live mark: burst on the avatar, post cards, profile hero pill,
   semantics, screenshots.
3. The `adaptiveSheet()` scene strategy and its tests.
4. The live card module: card, launcher, tap wiring, report subject, guest
   gate, analytics.
5. Bench fixtures, the journey, and the docs.

At least one PR is titled `feat:` so the epic cuts a release. The OpenSpec
change and this document go to `main` in their own docs PR first.

## Left to the builder

- The exact API shape for the burst on `NubecitaAvatar` (a parameter, a
  wrapper, or a modifier) and for the gap-colour parameter.
- How the 48dp tap target is achieved without a layout change.
- Whether the live tap goes through the interaction handler's effect channel
  or straight to navigation inside `rememberPostInteractions`.
- The wording of the new strings, in all three languages, within what this
  document says they must convey.
- Which bench authors carry which status, within the table above.
- The reason list offered when reporting a live status (reusing the post list
  is fine).
- Spacing, type styles and surface tokens inside the card, following
  `docs/design-system/surface-roles.md`.

## Calls made while writing this up

These were not discussed; each is a proposal Francisco can overturn.

- The module is named `:feature:livenow`, the route `LiveNow`, the metadata
  `adaptiveSheet()`.
- On the profile, the ring takes the burst's shape (H3), pending Francisco's
  pick.
- Report and guest sign-in close the card first; nobody returns to it.
- On the focus post, a live avatar becomes its own tap target.
- A live row's thread connector stops further from the avatar; the burst is
  not rotated.
- An open card does not close when the stream's expiry passes.
- A status is also ignored when the server says `isActive: false`, and when
  the viewer has blocked, been blocked by, or muted the author.
- The dialog card is at most 560dp wide.
- One analytics event, reusing `action_type`.
- The marketing fixtures are not touched.
- "Open profile" from a card opened on that same profile only closes the card.

## As built

Where the stack (#1419, #1420, #1422, #1423, #1424) ended up different from
the sections above. Each was found while looking at a render or driving the
bench build.

- **A failed "Watch now" is a note under the button**, not a snackbar. The card
  is a sheet over another screen with no snackbar host of its own; the note is
  a polite live region and goes away once the stream opens.
- **"Watch now" has a leading play icon**, not a trailing open-in-new arrow.
  That it leaves the app is in the button's spoken description.
- **At text scale 1.3 and up "Open profile" sits under the author**, full
  width. Beside the name at 2x it left room for one letter of it.
- **A site name too long for its line loses its start** ("…sub.stream.place"):
  the end is what says where the button goes.
- **The dialog card adds 24dp above the content.** The sheet's drag handle
  gives that room; an entry is written once, starting flush with the top.
- **"Open profile" opens the profile by DID**, not handle: the account whose
  avatar was tapped, even if the handle has changed. The bench fixtures have
  two accounts under one handle, and by handle the card opened the other one.
- **The card closes once.** It stays on screen while the sheet slides out and
  its buttons still work; a second press of Open profile or Report in that time
  is ignored. Before the fix, Enter twice on Open profile (card opened from a
  profile) popped the profile too.
- **One LIVE pill** (`LiveBadge` in `:designsystem`, string `live_badge`) for
  the profile and the card; the profile passes an outline colour.
- **List avatars got the pill too (2026-12-20).** The burst alone did not say
  what it meant, so `NubecitaAvatar(live = true)` now adds a compact pill
  (`LiveBadgeSize.Compact`): 8sp bold in a 12dp pill with a 1.5dp outline, its
  bottom edge on the tip of the burst's bottom lobe. 8sp is the smallest size
  at which the capitals stay open and the largest at which "EN VIVO" stays
  inside the burst; it covers about a tenth of a 40dp picture, the share the
  profile's pill covers of its own. It follows the font size only up to 1.3
  times, because the picture it sits on does not grow. This replaces "Profile
  hero only" in section 2. The thread line below a live row starts at y=66.
- **Post rows ask the clock only for an author who has a status.**
- **The live avatar's action label is "View live stream details"**, not "Open
  live stream": the tap opens the card, and the stream is behind Watch now.
- **Bench:** a fifth account, Nova Reyes (`nova.astro`, live on twitch.tv), is
  the live author in Discover and what a guest sees. The handles `carmen.codes`
  and `bob.dev` each belong to two bench accounts (the timeline's and the
  gallery's), so `BenchLiveStatusFixturesTest` compares per DID. It lives in
  `:core:feed-cache` (`src/test`), which has the SDK and the production mapper
  on its test classpath and which CI runs; `:core:auth` has neither.
- **The `live_status` journey** has 49 actions, including the double Enter.
