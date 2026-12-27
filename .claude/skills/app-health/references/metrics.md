# app-health query catalog

The exact events, MCP calls, funnels, and thresholds the checkup runs. SKILL.md
is the procedure; this is *what* to query. Grounded in the app's real event
taxonomy (`core/analytics/AnalyticsEvent.kt`) — if that file gains events, add
them here.

## Contents
- [Conventions](#conventions)
- [1. Auth & login](#1-auth--login)
- [1a. Spurious logouts](#1a-spurious-logouts--read-this-before-judging-the-number)
- [1b. Refresh-POST rate](#1b-refresh-post-rate--the-exposure-metric)
- [1c. Token path and refusal reasons](#1c-token-path-and-refusal-reasons)
- [2. Engagement](#2-engagement)
- [2a. Guests](#2a-guests)
- [3. Paywall & Pro](#3-paywall--pro)
- [4. Stability](#4-stability)
- [4a. Enriching an issue with the `android` CLI](#4a-enriching-an-issue-with-the-android-cli)
- [5. Network errors](#5-network-errors)
- [6. Decision breakdowns](#6-decision-breakdowns)
- [Week-over-week method](#week-over-week-method)
- [Flag thresholds](#flag-thresholds)

## Conventions

**GA4 (analytics-mcp).** All product signals are **custom events** (see the wire
names below). Query with `mcp__analytics-mcp__run_report`:
- `date_ranges`: two ranges — current + prior (equal length). The tool returns
  both side by side, which gives the WoW delta in one call.
- `dimensions`: usually `eventName` (and `customEvent:<param>` for a breakdown —
  see the param note).
- `metrics`: `eventCount`, `activeUsers`, `totalUsers`, `eventCountPerUser`.
  ⚠️ The per-user metric is **`eventCountPerUser`**. `eventCountPerActiveUser` does not
  exist and GA4 rejects the whole request with a 400 (*"Did you mean eventCountPerUser?"*).
- `dimension_filter`: restrict to the event(s) for the section.
- ⚠️ **`mcp__analytics-mcp__run_funnel_report` could not be made to work** (2026-11-02).
  `steps` is rejected (wants `funnel_steps`); `funnel_steps` with `event_name` is rejected
  (*"must contain either 'filter_expression' or 'event' key"*); wrapping it as
  `{"event": {"event_name": …}}` then fails with *"Failed to initialize FunnelEventFilter"*.
  **Build funnels from per-step `activeUsers` instead** — one `run_report` with an `inList`
  filter over the step events, then read the user counts in order. That gives the same
  user-level drop-off, just without GA's own funnel attribution. Note it under Data gaps.

**Every registered dimension, the question it answers and who reads it is in
`docs/analytics.md`** — the registry. Use it to find the right dimension, and
when a run finds a registered dimension that nothing reads, list it under Data
gaps as a candidate to archive (47 of 50 slots were in use before the
2026-12-09 cleanup).

**Param-level breakdowns need registered custom dimensions, and the dimension
name is NOT always the param name.** GA4 only splits by an event param if it's
registered as a custom dimension. **Always run
`mcp__analytics-mcp__get_custom_dimensions_and_metrics` first** and use the exact
`api_name` it returns — several dims are renamed vs the Kotlin param key. As of
last run the registered event-scoped dims include (confirm each run, they can
change):

| use it for | dimension `api_name` |
|---|---|
| login_error reason · session_cleared reason | `customEvent:reason` |
| login_error stage | `customEvent:stage` (shown as "Stage"; shared with review_flow_error) |
| session_read_error cause | `customEvent:cause` |
| login_redirect kind | `customEvent:redirect_kind` |
| login / login_error / login_redirect_* flow (sign_in/sign_up/unknown) | `customEvent:auth_flow` (registered 2026-12-06; forward-only, so earlier events read `(not set)`) |
| view_feed feed_type | `customEvent:feed_type` |
| **interact_post action** | `customEvent:action_type` (not `action`) |
| **interact_post / video / paywall surface, paywall source** | `customEvent:source_surface` (not `surface`) |
| **interact_feed action** | `customEvent:feed_action` |
| **search_perform scope** | `customEvent:search_scope` |
| **session_cleared age bucket** | `customEvent:days_since_login` (§1a — text buckets, usable from 1.333.0) |
| paywall plan | `customEvent:plan` |
| paywall_restore outcome | `customEvent:outcome` |
| pip outcome | `customEvent:pip_outcome` |
| api_error endpoint (XRPC NSID) | `customEvent:endpoint` |
| api_error code · video_playback_error code | `customEvent:error_code` (string for api_error, number for video) |
| api_error HTTP status | `customEvent:status` (`(not set)` on builds before nubecita-4uw6, which sent it as a number — split by `appVersion` and infer 5xx from `error_code` for those) |
| feed_catch_up_exhausted entries written | `customEvent:posts_fetched` (shown as "Catch Up Posts Fetched"; registered 2026-11-10, no backfill; `(not set)` on builds before nubecita-4uw6 for the same reason) |
| translate_* source · target language | `customEvent:source_language` · `customEvent:target_language` |
| translate_post on-device model state | `customEvent:model_state` |
| translation_model_download result | `customEvent:outcome` |
| translate_error reason | `customEvent:reason` (shared with login_error / session_cleared — always filter by `eventName`) |
| notification_tap type · source | `customEvent:notification_type` · `customEvent:notification_source` |
| token_refresh / session_cleared route · client · refusal | `customEvent:token_path` · `customEvent:client_auth` · `customEvent:error_detail` (§1c) |
| token_refresh replay · issuer | `customEvent:replayed` (0/1) · `customEvent:issuer_kind` (§1c) |
| review_requested / review_prompt_blocked / review_flow_error trigger | `customEvent:trigger` (registered 2026-11-07; display name "Trigger" since 2026-12-17, shared with the sign-in funnel) |
| review_prompt_blocked rule · reader counts | `customEvent:blocking_reason` · `customEvent:active_days` · `customEvent:likes` · `customEvent:posts` (registered 2026-12-09; nubecita-jnyp) |
| review_flow_error stage · error | `customEvent:stage` · `customEvent:error_code` (both shared — login_error, api_error, video_playback_error; always filter by `eventName`) |

There's also a **`customUser:is_pro`** user-scoped dim — useful to segment any
metric by Pro vs free. If a param isn't registered, report the event total and
note "breakdown unavailable (dimension not registered)" rather than failing.

**Rates over counts.** Traffic grows; counts grow with it. Prefer
`eventCountPerUser` or an explicit ratio (errors ÷ attempts) so a healthy
rate isn't mistaken for a regression. **Always pull total active users first**
(one `run_report`, no event filter, metric `activeUsers`) — it's the denominator
*and* the sanity check: a broad count drop that matches the active-user drop is a
traffic story, not a product regression.

**`prior = 0` usually means new instrumentation, not a surge.** If an event has
0 in the prior window and a healthy count now, the event was almost certainly
just deployed (e.g. `video_play` went 0→231 the week it shipped). Flag it as
"new this week — no baseline," not "+∞%". Cross-check first-seen against recent
releases if unsure.

**Prefer batching.** One `run_report` with an `inList` filter over several event
names is cheaper than one call per event.

---

## 1. Auth & login

Answers: are people getting logged in, and are we logging anyone out we
shouldn't?

**Events** (`eventName`):
| event | params | meaning |
|---|---|---|
| `login` | `method` (oauth), `auth_flow` | successful sign-in, or a completed sign-up |
| `sign_up` | `method` (oauth) | a new account finished sign-up (fires right after its `login`) |
| `login_error` | `reason`, `stage`, `auth_flow` | failed attempt |
| `login_redirect_launched` | `auth_flow` | OAuth redirect opened (sign-in or sign-up) |
| `login_redirect_returned` | `redirect_kind` (applink/custom_scheme), `auth_flow` | came back from redirect |
| `session_identity_missing` | `did_present`, `handle_present`, `pds_present` | a stored session stayed without DID/handle for 30 s — app stuck on Loading (also a Crashlytics non-fatal) |
| `session_cleared` | `reason` (invalid_grant/user_sign_out/unknown), `days_since_login` | logout (spurious if invalid_grant) |
| `session_read_error` | `cause` (io/security/serialization) | encrypted session couldn't be read |
| `session_read_error_terminal` | `cause` | read failed after retries → sign-out |
| `auth_keyset_regenerated` | — | Tink keyset rebuilt (destructive) |

**`login_error` reasons** (for the breakdown): `handle_not_found`, `network`,
`oauth_config`, `unexpected`. **stages**: `begin`, `complete`.

**Queries:**
- **Don't report raw `login_error` count as a failure rate — split by `reason`
  and `stage` first.** The count is dominated by **`handle_not_found` at the
  `begin` stage**, which is just users mistyping their handle before login starts
  — benign, and it inflates the naive `login_error ÷ (login+login_error)` rate
  into something scary and meaningless (a user typos 3× then succeeds once). Seen
  live: 155 of 156 errors were `handle_not_found`/begin, with **zero**
  completion-stage failures — i.e. auth was healthy despite the big number.
- The **real** auth-failure signal is errors at the **`complete`** stage and any
  reason that isn't `handle_not_found` (`oauth_config`, `network`, `unexpected`).
  Report *that* rate. `oauth_config` is a server/config problem (act on it);
  `network` is usually user-side. Ignore `reason=(not set)` rows — those are older
  builds before the dimension was populated.
- **Check impacted *users*, not just event count.** One user in a retry loop can
  dominate the total: 138 `login_error` events landed on 1.330.2 on 2026-08-02
  from a very small number of users. A big count from one user is a support
  question; a small count spread across many is a product problem. They need
  opposite responses, and the raw number cannot tell them apart.
- Login success per active user is a fine coarse "are people getting in" check.
- **Auth redirect funnel** (per-step `activeUsers`, ordered — see the funnel note above):
  `login_redirect_launched` → `login_redirect_returned` → `login`. Big drop
  `launched→returned` = users not completing the browser redirect (e.g. the
  debug-build App Link break, or a broker misconfig). Split by `auth_flow`:
  a sign-up spends minutes on Bluesky's page, so
  its return rate is lower by nature and should not be blended with sign-in's.
  Sign-up completions = `sign_up` count. Events from builds before this change carry no
  `auth_flow`.
- **Spurious logouts** — the headline auth-health metric (epic nubecita-09xt):
  `session_cleared` where `reason=invalid_grant`, per active user, WoW. Any
  sustained rise is 🔴 — it means real users are being kicked out. Pair with
  `session_read_error_terminal` and `auth_keyset_regenerated` (both should be
  near-zero; a rise signals the encrypted-session path is failing).

### 1b. Refresh-POST rate — the exposure metric

Shipped in **1.351.1** (`TokenRefreshTelemetry`, nubecita-z2gt). Earlier builds
send nothing, so always split by `appVersion` and read only instrumented ones.

```
event: token_refresh
dimensions: customEvent:outcome, customEvent:refresh_caller, customEvent:foreground, appVersion
metric: eventCount, activeUsers
```

`outcome`: `ok` (rotated), `nonce_challenge` (routine — see below),
`invalid_grant`, `rejected`, `server_error`, `not_sent` (failed before reaching
the server — the token is provably intact), `lost_response` (**failed after
sending — the server may have consumed the token; this is the precursor of a
spurious logout**). `refresh_caller`: `dm_poll`, `widget`, `push_registration`,
`untagged`.

**Count `outcome=ok` ONLY, or every number doubles.** The event fires once per
POST and a rotation takes two: the auth server rejects the first with
`use_dpop_nonce` (`outcome=nonce_challenge`), the SDK retries with the nonce,
and the second succeeds. The challenge is a 400 returned *before* the grant is
processed, so it consumes no refresh token and carries no logout risk. The
pairing is visible in the data as near-identical per-caller counts — untagged
foreground 296 `ok` / 295 `nonce_challenge`, widget 228/229, dm_poll 188/188.

**`untagged` is mostly NOT untagged background work — split it by
`customEvent:foreground`.** The flag is sampled from process importance when
the attempt *finishes*, so `untagged` + `foreground=true` is ordinary app use
(someone opened the app on an expired access token), which is unavoidable and
not a target. Only `untagged` + `foreground=false` is an unattributed
background caller, and it is small.

Two numbers to report:

1. **`lost_response` per active user.** Any non-zero value is worth naming,
   because each one is a session that may already be dead. Pair it with the
   `session_cleared` invalid_grant count — a `lost_response` followed by a
   clear on the same build is the mechanism caught in the act.
2. **Rotations per user per day** = `ok` eventCount ÷ activeUsers ÷ days. Every
   rotation is one chance to lose the response, so this is the exposure, and
   the caller split says what is driving it.

Measured 2026-10-27 → 11-01, `ok` only, decomposed:

| caller | rotations | share | reading |
|---|---|---|---|
| `untagged` + `foreground=true` | 296 | 39% | ordinary app use — not a target |
| `widget` | 228 | 30% | background |
| `dm_poll` | 188 | 25% | background |
| `untagged` + `foreground=false` | 38 | 5% | unattributed background |

**750 `ok` across 10 users = ~10.7 rotations per user per day; 61% of it is
background.** That answers spike nubecita-bhqv, whose own threshold was
"~2/day, don't bother; ~40/day, that's the whole ballgame".

Two conclusions worth not re-deriving:

- **Consolidating the background workers onto a shared token buys nothing.**
  atproto-kotlin's `DpopAuthProvider.refreshTokensSingleFlight` already does
  in-flight dedup (tokens changed while this caller waited on the mutex) and
  cross-instance dedup (`adoptStoredSessionIfRotated` reads the shared store),
  and both workers run in the app process sharing one `XrpcClient`. The rate is
  access-token-*expiry* driven — the cost of keeping the session warm around
  the clock — so the lever is **fewer warm hours**: don't run background work
  nobody consumes (nubecita-kvh0).
- **The 5% untagged background has no identified caller and does not need
  one.** `NubecitaFcmService.onMessageReceived` does no network, and
  `WearSyncRequestHandler` delegates its only network to the already-tagged
  widget worker. At ~1/user/day it is consistent with a refresh that starts in
  the foreground and completes after the app backgrounds.

`lost_response` was 0 again that week (`not_sent` 1), so the mechanism itself
is still not directly observed — the denominator is only 10 instrumented
users.

### 1c. Token path and refusal reasons

Registered 2026-11-26 (epic nubecita-dcvt, nubecita-75wm); earlier events read
`(not set)`. `docs/oauth-confidential-client.md` explains the backend and has
the investigation checklist; this is the weekly read.

1. `token_refresh` by `customEvent:token_path`. `direct_fallback` in volume
   means the token-mediating backend was unreachable or bypassed: 🟡 above a
   few percent of refreshes, 🔴 if most refreshes fall back.
2. `token_refresh` by `customEvent:replayed`. Each `1` is a lost refresh
   response the backend's replay store saved: a logout that did not happen.
   Report the count; it should be small and nonzero.
3. `session_cleared` by `customEvent:error_detail` × `customEvent:client_auth`,
   paired with `days_since_login` (§1a). `session_expired` is the lifetime cap
   (expected); `refresh_token_replayed` is a session lost to a spent token. A
   `confidential` clear with a low `days_since_login` is a loss that should not
   happen: investigate each one.
4. `token_refresh` by `customEvent:error_detail`. `dpop_proof_replayed` means
   one request reached the server twice (nubecita-75wm).
5. `token_refresh` by `customEvent:issuer_kind`. The `other` share is the
   population on non-bsky.social servers; report it, no verdict.

### 1a. Spurious logouts — read this before judging the number

**A reported logout is not necessarily a logged event. Check `first_open` and
`app_remove` on that device FIRST.** A reinstall, a downgrade (Play forces an
uninstall for those) or a second profile wipes the encrypted DataStore, and a
fresh install has no session to clear — so NONE of the four auth signals
(`session_cleared`, `session_read_error`, `session_read_error_terminal`,
`auth_keyset_regenerated`) fire. The user still sees a login screen and
reports it as a logout. GA4's automatic lifecycle events are the control:

```
dimensions: dateHour, eventName, appVersion      <-- dateHour, for ordering
events: first_open, app_remove, login, sign_up, login_error, login_redirect_launched,
        session_identity_missing, session_cleared, session_read_error, session_read_error_terminal,
        auth_keyset_regenerated
filter: deviceModel = <their device>
range:  a month, not a week
```

On a property this small `deviceModel` usually isolates one tester on its own
(confirm with an `activeUsers`-by-`deviceModel` query first) and is not a user
identifier, so it is the right way to pin a specific report. **No `first_open`
on the build in question ⇒ the install was continuous and the session really
was lost.** Worked example, 2026-11-03: an internal tester's "logged out two
days ago" resolved to a 1.351.0 instance that `first_open`'d at Oct 30 21:00,
was signed into at Oct 31 00:00 and `app_remove`'d the same hour, while that
device's 1.361.1 sessions ran on either side of it. The internal-track install
itself had emitted no clear in 15 days across 12 builds, and had no
`first_open` of its own. Nothing was wrong with the app.

**ALWAYS split `session_cleared` by `appVersion`. The aggregate is
meaningless.** Old builds stay in the wild for weeks and carry mechanisms that
are already fixed, and they dominate the totals. Reading the aggregate makes a
healthy release look broken. Measured 2026-08-02: 1.317.0 alone produced 8–14
invalid_grant clears in a day while the current build produced **one**. The
version split is not a refinement — it is the control group.

Query shape:

```
event: session_cleared
dimensions: date, appVersion, customEvent:reason, customEvent:days_since_login
metric: eventCount
```

**`days_since_login` is the discriminator**, and it only became usable in
**1.333.0** — earlier builds report `(not set)` or empty, because the value was
sent numerically and GA4 custom dimensions are text-only (fixed in nubecita
#834). It arrives bucketed: `0`, `1`, `2_6`, `7_13`, `14_plus`.

| bucket | reading |
|---|---|
| `14_plus` | legitimate — public-client refresh tokens expire around two weeks |
| `2_6` / `7_13` | suspicious, worth watching |
| `0` / `1` | **a healthy session was rejected.** Not expiry. Token reuse. |

**Known mechanisms and the versions that fixed them** — so residue from old
builds is not mistaken for a regression:

| mechanism | fixed in |
|---|---|
| Zombie session: app kept serving a session the SDK had cleared | nubecita 1.330.3 |
| Terminal `invalid_grant` replayed by coalesced waiters (~4 clears per logout) | atproto 9.9.2 |
| Rotation orphaned by caller cancellation (see below) | atproto 9.10.1 / nubecita 1.334.1 |

**Amplification check.** One logout should produce **one** clear. Crashlytics
groups the clear non-fatal with events / impacted users / sessions counts — if
events ≈ sessions, the coalescing fix is holding; if the event count is several
times the session count, something is duplicate-clearing again. This was ~4:1 before 9.9.2 and
is the fastest way to spot a regression of it.

**The cancellation signature.** The root cause found on 2026-08-02: a refresh
runs inside whatever coroutine needed a token, and `DmPollWorker` (a
`CoroutineWorker` polling `chat.bsky.convo.getLog` every 15 min) is stopped by
WorkManager on Doze / constraint loss / execution limit. A stop landing after
the token endpoint consumed the refresh token but before the replacement was
persisted leaves the store holding a **consumed** token; the next refresh is
rejected as reuse. In the breadcrumbs it looks like this:

```
[ChatRepository] getLog failed: Job was cancelled     <-- minutes earlier
session_start                                          <-- app reopened
session cleared - invalid_grant, days_since_login=1
```

A `Job was cancelled` from a background poller shortly before a clear is the
tell. **If short-age (`0`/`1`) invalid_grant clears keep appearing on builds
≥ 1.334.1, this is NOT that bug** — the remaining suspect is process death
between rotation and persist, which needs durability work rather than another
cancellation fix. Escalate rather than re-fixing cancellation.

**The token-endpoint timeout signature (observed 2026-11-01 on 1.351.0).** The other
short-age cause, and the one seen most recently — distinguishable from cancellation only by
reading the breadcrumbs:

```
[13:09:32] [ModerationPrefs] moderation prefs refresh failed: Refresh request failed (nonce retry)
           Caused by: java.net.SocketTimeoutException: Socket timeout has expired
           [url=https://bsky.social/oauth/token, socket_timeout=30000]
[13:09:33] [PushRegistration] (un)register failed: No authenticated session
```

with the stack running `DpopAuthProvider.refreshTokensWithNonce` →
`DpopAuthProvider.failRefresh` → `EncryptedOAuthSessionStore.clear`.

A 30s socket timeout against the token endpoint is **a lost token-endpoint response**: the
server may well have processed the refresh and consumed the token while the reply never
arrived, so the next attempt is rejected as reuse. That is the known upstream
"server deletes the session on replay" behaviour — **not client-fixable, and not a
regression of the cancellation bug**. Do not re-open cancellation work on the strength of a
short-age clear until you have checked the breadcrumbs for which of the two signatures it is.

Worth noting separately: `failRefresh` treats a *socket timeout* as terminal and clears the
session, though a timeout is not evidence of `invalid_grant`. If these keep appearing, the
tractable change is upstream in `DpopAuthProvider` (retry/soft-fail on timeout) rather than
anything in nubecita.

**Two dead ends — do not re-walk them.** (1) nubecita *does* wire the SDK's
persist-failure callback; it is `onSessionPersistFailure` on `AtOAuth`, not the
SDK's inner `onPersistFailure` name. (2) A cancelled persist can never be
observed app-side: `DpopAuthProvider` rethrows `CancellationException` without
invoking the callback, so `SessionPersistFailedException` non-fatals only ever
represent *non-cancellation* durability failures. Zero of them does not mean
zero lost rotations.

**Crashlytics beats GA4 here.** For any clear worth investigating, pull the
sample event: `customKeys.session_clear_reason` carries the reason GA4 may show
as `(not set)`, and the breadcrumb trail carries the preceding minutes. Filter
`topIssues` on NON_FATAL and look for `EncryptedOAuthSessionStore.clear`.

---

## 2. Engagement

Answers: are people using the app, and how deeply?

**Events:**
| event | breakdown dim | meaning |
|---|---|---|
| `view_feed` | `customEvent:feed_type` (following/discover/list/…) | opened a feed |
| `interact_post` | `customEvent:action_type` (like/repost/reply/quote/…), `customEvent:source_surface` | acted on a post |
| `link_card_tap` | `customEvent:action_type` (open_article/open_publication/open_link), `customEvent:source_surface` | opened a link card; the first two are standard.site |
| `interact_actor` | `customEvent:action_type` (follow/unfollow), `customEvent:source_surface` | followed/unfollowed someone |
| `interact_feed` | `customEvent:feed_action` | pinned/saved/reordered a feed |
| `create_post` | — | composed a post |
| `search_perform` | `customEvent:search_scope` (posts/people/feeds) | ran a search |
| `video_play` | `customEvent:source_surface` | played a video |
| `share` | `customEvent:source_surface` (also `customEvent:content_type`, `method`) | shared a post |
| `pip_attempt` | `customEvent:pip_outcome` | tried Picture-in-Picture (a Pro-gated capability) |

**Queries:**
- **Active users** (`activeUsers`, and DAU/WAU if useful) — the denominator for
  everything else; report first.
- Each event: `eventCount` + `eventCountPerUser`, WoW. The per-user view is
  what tells you whether engagement *depth* moved vs just traffic.
- `view_feed` split by `feed_type` (if registered) — following vs discover mix.
- `interact_post` split by `action_type` — likes/reposts/replies balance.
- `create_post` and `search_perform` per active user are good "are power users
  active" signals. `pip_attempt` doubles as Pro-feature-usage.

A broad, correlated drop across these (not just one) usually means a
traffic/acquisition issue, not a feature bug — call that out.

---

## 2a. Guests

Answers: do readers who have not signed in read, and what brings them to sign
in? Logged-out browsing (epic `nubecita-pxvc`) ships in the first release after
1.396.8; before it there is no guest data — "not shipped yet", not 0.

**Dimensions:** `customUser:session_state` (`guest` / `signed_in`, user-scoped,
unset until the session resolves) and `customEvent:trigger` (shared with the
review prompt, so always filter by `eventName`). `customEvent:source_surface` on
`sign_in_prompt` is the screen's `screen_name`.

**Events:**
| event | breakdown dim | meaning |
|---|---|---|
| `sign_in_prompt` | `customEvent:trigger`, `customEvent:source_surface` | a guest was asked to sign in: an in-place prompt came into view (once per screen visit), or a tap on something that needs an account opened the login screen |
| `login_redirect_launched` | `customEvent:trigger` | the browser opened for sign-in |
| `login_redirect_returned` | `customEvent:trigger` | the redirect came back |
| `login` | `customEvent:trigger` | the sign-in finished |

Triggers: `like`, `repost`, `bookmark`, `follow`, `reply`, `quote`, `compose`,
`tab_notifications`, `tab_chats`, `tab_profile`, `search_posts`, `videos`,
`hashtag`, `author_signed_in_only`, `session_ended`, `top_bar`, `other`.
`feed_auth_required` is defined but nothing sends it yet. A login with no
trigger came from no guest prompt (one started before this release).

**Headline — who signs in, who creates an account, who browses as a guest.**
Four user counts for the week, both date ranges, metric `activeUsers`; they
are the first line of the report's Guests section and four `weekly.json`
columns:

| column | query | meaning |
|---|---|---|
| `login_users` | `login` users, no other dimension | finished a sign-in, new accounts included |
| `sign_up_users` | `sign_up` users | created a Bluesky account in the app |
| `guest_users` | `activeUsers` with `customUser:session_state` = `guest` | opened the app signed out |
| `guest_feed_users` | the same, filtered to `view_feed` | guests who read a feed |

Read `login_users` with no `auth_flow` dimension: older builds send none, so
the `sign_in` row alone undercounts, and adding user rows across a dimension's
values counts a user once per value. `session_state` was
registered on 2026-12-18 and is forward-only: before it, and before the guest
release, `guest_users` and `guest_feed_users` are absent keys, not 0. A user who
browses as a guest and then signs in that week counts in both `guest` and
`signed_in`, so the two rows add up to more than the week's actives; the overlap
is the conversion, which query 2 explains by trigger.

**Queries** (both date ranges, metrics `activeUsers` and `eventCount`):
1. **Guests who viewed a feed.** `activeUsers` with `customUser:session_state`
   as the dimension, unfiltered, then again filtered to `view_feed`. The
   headline is guest `view_feed` users ÷ guest active users; add
   `customEvent:feed_type` to see what they read (expect `discover`).
2. **The funnel by trigger.** One `run_report`, dimensions `eventName` ×
   `customEvent:trigger`, `inList` filter on the four events above. Read the
   user counts in order per trigger: prompt → launched → returned → login. The
   conversion per trigger is `login` users ÷ `sign_in_prompt` users. A trigger
   whose prompt → launched step is far below the rest is the prompt to look at;
   a launched → returned drop is the browser round trip (§1), not the prompt.
3. **Where the asks happen.** `sign_in_prompt` by `customEvent:source_surface`.

Reading it: report counts below ~20 users, not rates. Verdict 🟢/🟡 only. 🟡
when guests show up (rows for `session_state = guest`) but none views a feed, or
when prompts are seen but no `login` follows for a whole window.

Success is read **four weeks after the release** on real devices (filter the
test devices first, see Conventions): the share of weekly actives who open a
feed (34% on 2026-12-08); installs that open a feed the same day (`first_open`
users against `view_feed` users on the same date, by `date`); and guest →
sign-in conversion by trigger from query 2. Write the result into
`nubecita-pxvc`.

---

## 3. Paywall & Pro

Answers: how many see the upgrade prompt, and how many actually pay? GA gives
*intent*; RevenueCat gives *money*. Report them together — a healthy
`paywall_viewed` with flat RevenueCat conversions is a conversion problem, not a
visibility one.

**GA paywall funnel** (per-step `activeUsers`, ordered — see the funnel note above):
`paywall_viewed` → `paywall_plan_selected` → `paywall_checkout_started` →
(`paywall_purchase_cancelled` | `paywall_purchase_error`).
| event | breakdown dim |
|---|---|
| `paywall_viewed` | `customEvent:source_surface` (settings/pip/supporter/…) |
| `paywall_plan_selected` | `customEvent:plan` |
| `paywall_checkout_started` | `customEvent:plan` |
| `paywall_purchase_cancelled` | — |
| `paywall_purchase_error` | — |
| `paywall_restore` | `customEvent:outcome` |

- Report drop-off at each step and `paywall_viewed` by `source_surface` (which
  surface drives the opens). GA has **no purchase-success event** — success lives
  in RevenueCat (below). A high `paywall_purchase_error` rate is 🔴 (Play Billing
  / RevenueCat wiring).
- **Read exposure vs conversion separately.** Live, `paywall_viewed` was ~1/week
  against thousands of new installs — so the bottleneck was people never *reaching*
  the paywall, not failing checkout. When views are tiny, say "exposure problem"
  and don't over-analyze the (near-empty) checkout funnel. Also cross-check
  against the Play Billing crash in Stability — a billing crash silently caps
  conversion.

**RevenueCat actuals** (revenuecat MCP). Use
`mcp__revenuecat__get-overview-metrics` for the headline set, and
`mcp__revenuecat__get-chart-data` (see `mcp__revenuecat__get-chart-options-schema`
for valid `chart_name`s + resolutions) for the WoW series:
- ⚠️ **`get-overview-metrics` is a fixed 28-day window**, not the 7d WoW window —
  MRR / active subs / new customers / revenue from it are 28-day figures; label
  them as such. For a true weekly comparison use `get-chart-data` with explicit
  `start_date`/`end_date` for the current and prior weeks. Its `active_users` =
  distinct Play `appUserID`s (≈ installs), not GA active users.
- **New conversions / new customers** (actual upgrades) — pair with
  `paywall_viewed` for a true view→pay rate.
- **Trial → paid conversion**, if trials are used.
- **MRR** and **active subscriptions** (`mcp__revenuecat__list-subscriptions` for
  the current count) — the "how many are Pro" number.
- **Churn / cancellations** — `get-chart-data` churn series.
- **Restore success** — cross-check GA `paywall_restore` outcome vs RevenueCat.
- Identity is anonymous Play `appUserID` (design D3) — there's no Bluesky DID to
  report, and you shouldn't try to correlate individuals.

---

## 4. Stability

Answers: is the app crashing, and what should we fix first?

**Firebase Crashlytics (firebase MCP).** Needs the Android `appId` from preflight.
First read the guide once — call `mcp__plugin_firebase_firebase__firebase_read_resources`
with `uris: ["firebase://guides/crashlytics/reports"]` (the report tool asks for it).

- ✅ **Crash-free % is returned directly — do NOT derive it.** (Corrected 2026-11-02; this
  section previously said no such report existed and gave a GA-based estimate recipe. That
  was wrong and produced a fuzzier number than the real one.) Run
  `mcp__plugin_firebase_firebase__crashlytics_get_report` with `report: "topIssues"` and
  `filter.issueErrorTypes: ["FATAL"]`, and every group's `metrics` entry carries
  `crashFreeUsersPercentage`, `crashFreeSessionsPercentage`, `totalUsersCount` and
  `totalSessionsCount` for the filtered interval. Report those as-is.
  **A response of "This report response contains no results" means zero crashes in the
  window — i.e. 100% crash-free, a measured zero, not a data gap.** Say so plainly.
  Crashlytics `totalUsersCount` and GA4 `activeUsers` are different populations and will not
  match; don't reconcile them. The old derivation, kept only for the case where the direct
  fields are ever absent:
  - `impactedUsers = min(Σ impactedUsersCount, activeUsers)` — **clamp the sum**:
    a user can appear in several issues, so the raw sum is an upper bound and can
    exceed `activeUsers`; clamping keeps `crash-free ≥ 0`.
  - `crash-free users ≈ (activeUsers − impactedUsers) ÷ activeUsers`.
  - Optionally the same for sessions:
    `crash-free sessions ≈ (gaSessions − min(Σ sessionsCount, gaSessions)) ÷ gaSessions`
    using GA `sessions`.
  Say it's an **estimate** — Crashlytics and GA are different populations. Do the
  same for the **prior** window (set both `intervalStartTime`/`intervalEndTime`,
  ISO-8601, within 90 days) to get the WoW move — that delta is the real signal
  even if the absolute % is fuzzy.
- Run it a second time with `issueErrorTypes: ["ANR"]` — ANRs are first-class
  here (the app's startup init + battery/Doze posture make them a real risk; live
  we found a `RevenueCatInitializer` main-thread ANR). Optionally `["NON_FATAL"]`.
- The `topIssues` groups already carry everything the report needs per issue:
  `title`, `subtitle`, `impactedUsersCount`, `eventsCount`, `firstSeenVersion`,
  `signals` (e.g. `SIGNAL_FRESH` = new, `SIGNAL_EARLY` = crashes in first second,
  `SIGNAL_REGRESSED`), and a console `uri`. Rank **new/fresh or regressed issues
  hitting the most users** to the top of the fix list. Use
  `mcp__plugin_firebase_firebase__crashlytics_batch_get_events` /
  `mcp__plugin_firebase_firebase__crashlytics_list_events` only if you need a
  stack trace for one issue.

The "top crashes/ANRs to fix" list is often the single most actionable part of
the report — make each row a clear candidate: what it is, how many it hits,
whether it's growing, and where to look.

### 4a. Enriching an issue with the `android` CLI

The `android signals` command group (Android CLI, already authenticated against this
project) is **a complement to the MCP, not a replacement**. Use it for *investigation*, keep
the MCP for the *windowed WoW numbers*.

| | `android signals` | firebase MCP |
|---|---|---|
| Custom time window | ❌ fixed `--timeframe` only: `24h/7d/30d/60d/90d`, rolling from now | ✅ `intervalStartTime` / `intervalEndTime` |
| Crash-free % | ❌ not reported | ✅ direct |
| Stack + custom keys + **breadcrumb logs** | ✅ one command | ✖ needs `crashlytics_batch_get_events` |
| Version / device / API facets | ✅ one command | ✖ several reports |

Because its `7d` is rolling from *now* and the report's window is calendar-aligned, its
counts will differ slightly from the MCP's. **Never mix the two in one table** — quote MCP
numbers in the metric tables, and use the CLI only for the per-issue detail underneath.

```bash
APP=1:231886524292:android:39f7396cfb287cb01297d1   # from `android signals context`

# the issue list. Its issueId values already carry the `firebase/` prefix
# (e.g. firebase/f4234f9e1aed6f5667d0710a0b35ff88) — pass one through verbatim.
android signals crashes list --firebase-app=$APP --timeframe=7d --format=json

# the useful one: stack + KEYS (e.g. session_clear_reason) + LOGS (breadcrumbs)
android signals crashes describe <issueId> --firebase-app=$APP --timeframe=7d

# which versions an issue type is landing on
android signals crashes facets app-version --firebase-app=$APP --timeframe=7d --type=non-fatal
```

`describe` is what makes §1a's signature check cheap: it prints the breadcrumb trail for the
sample event, which is where the `Job was cancelled` vs `SocketTimeoutException` distinction
actually shows up. Run it on any session-clear issue before judging the cause.

---

## 5. Network errors

Answers: are requests to Bluesky failing, which ones, and is it us or them?

Every XRPC failure reaches a feature as a caught exception and, at most, a
snackbar ("Couldn't load your feeds"). Nothing crashes, so Crashlytics never
sees it. The atproto 9.15.0 DPoP nonce race failed requests on most cold
starts for a release and was only found by noticing it on a device. This
section is how the next one gets found from the data.

**Primary signal: `api_error`** (nubecita-bvay). Fired once per XRPC call that
*finally* fails, after the SDK's single DPoP retry — so a nonce rotation the
SDK absorbed is not counted. Params: `endpoint` (the NSID, e.g.
`app.bsky.actor.getPreferences`), `error_code` (the XRPC error name, e.g.
`use_dpop_nonce`, `InvalidToken`, `UpstreamFailure`), `status` (the HTTP
status). Only the **signed-in** client reports it; the signed-out (anonymous)
and video-upload clients do not.

⚠️ **It sees HTTP error responses only.** A request that never gets an answer
(timeout, DNS failure, offline, connection reset) throws a transport exception,
not an `XrpcError`, and is not counted. A quiet `api_error` week does not mean
the network was fine — check `token_refresh lost_response` below for the
transport side.

⚠️ **New instrumentation.** Before the first release carrying it, the event
returns nothing — report "not shipped yet", not 0. In its first week the prior
window is empty: "new this week — no baseline" (Conventions).

Queries — all `run_report` with both date ranges, filtered to
`eventName == api_error`:

1. **Rate.** Metrics `eventCount`, `activeUsers` (no extra dimension). Report
   `api_error` per active user, and **users affected %** =
   `api_error activeUsers ÷ total activeUsers`. Users affected is the headline:
   one user stuck in a retry loop inflates the count, not the reach.
2. **Group by endpoint × error code.** Dimensions `customEvent:endpoint`,
   `customEvent:error_code`; metrics `eventCount`, `activeUsers`; order by
   `eventCount` desc, `limit` 15. This is the table the report shows.
3. **Status class.** Dimension `customEvent:status`; fold into `401`, other
   `4xx`, `5xx` for the report.
4. **By app version.** Dimensions `appVersion`, `customEvent:error_code`;
   metrics `eventCount`, `activeUsers`. Divide by each version's own active
   users (one `run_report`, dimension `appVersion`, no event filter). As with
   logouts (§1a), never judge the aggregate: an old build with a fixed bug can
   dominate it.

**Reading the groups** — what each one usually means and where to look:

| Group | Likely cause | Next step |
|---|---|---|
| `use_dpop_nonce` (401), any endpoint | The SDK's nonce retry regressed — the exact 9.15.0 signature | Compare by `appVersion`; check the atproto version that build pins |
| `InvalidToken` / `ExpiredToken` / `invalid_token` (401) | Token refresh failing, or a session the server deleted | Cross-check `token_refresh` and `session_cleared` (§1, §1a) |
| `UpstreamFailure`, `InternalServerError`, any 5xx | Bluesky's side — PDS or AppView outage | Check status.bsky.app for the window before calling it ours |
| `RateLimitExceeded` (429) | A request loop or an over-eager refresh in the app | Find the endpoint; it should almost never fire |
| `InvalidRequest` (400) on one endpoint | App or lexicon bug — malformed params | Treat as a regression in whichever version introduced it |
| `RecordNotFound`, `NotFound`, `BlockedActor` on read endpoints | Normal product traffic (deleted posts, blocks) | Watch the rate only; not a fix by itself |

**Supporting signals** (already instrumented — include them here, not in their
home sections, so the network story reads in one place):

- **Refresh lost to the network** — `token_refresh` with
  `customEvent:outcome == lost_response`, ÷ all `token_refresh`. A rising share
  means flaky connectivity at the worst moment (§1b explains why it can cost a
  session).
- **Crashlytics XrpcError non-fatals** — `topIssues` on NON_FATAL, issues
  titled `io.github.kikin81.atproto.runtime.XrpcError…`. Only
  `PushRegistration` records these, so they cover one call path, not the app —
  but until `api_error` reaches most users they are the only per-request
  network signal, and the subtitle carries the error name and status
  (`use_dpop_nonce … (HTTP 401)`, `InternalServerError … (HTTP 500)`). The
  sample event's breadcrumbs show which other repositories failed in the same
  minute (`[ActorProfileRepo] fetchProfile failed: … use_dpop_nonce`), which is
  how a cross-endpoint failure shows up here. Seen 2026-11-09: one
  `use_dpop_nonce` on 1.373.4 (the 9.15.0 race, fixed in 1.374.1) and a
  repeating push-register 500 on 1.351.0.
- **Video network errors** — `video_playback_error` with `customEvent:error_code`
  in **2000–2999** (Media3's IO range: 2001 network failed, 2002 timeout, 2004
  bad HTTP status). Codes 4000+ are decoder problems, not network.

---

## 6. Decision breakdowns

Answers: what do the custom dimensions say about the decisions we actually
have to make? Sections 1–5 judge health; this one splits a handful of events by
the dimensions nothing else reads, one **question** at a time, so each panel on
the dashboard answers something a person would act on. A dimension that feeds
no question here is a candidate to archive — say so under Data gaps rather than
querying it for its own sake.

Every query: `run_report` with both date ranges, `dimension_filter` on
`eventName` (several dimensions are shared across events — `reason`, `outcome`
— so never split one without the event filter), metrics `eventCount` and
`activeUsers`, ordered by `eventCount` desc. Use the total `activeUsers` from
Conventions as the denominator. Low volume is the norm here: show counts, not
percentages, below ~20 events (Week-over-week method).

Two traps seen on the first live run (2026-11-10):

- **`(not set)` is usually a registration date, not a bug.** Dimensions apply
  only from the day they were registered, with no backfill, so an event that
  predates its dimension reports `(not set)` for those days — 21 of 36
  `translate_post` events did, the week `target_language` was registered. Show
  the `(not set)` row as such, never fold it into a real value, and expect it
  to fade within a window.
- **Count events *and* users, and say when one user is the story.** That same
  week `translate_error` was 32 events against 36 `translate_post` — an 89%
  event rate — but all 32 came from one user. When an event's
  `eventCount ÷ activeUsers` is far above the rest, report the user-level rate
  as the headline and name the concentration ("1 user, 32 errors"); a single
  stuck device is a bug report, not a failing feature.

**A ratio with a zero denominator is not measured.** No translations, no plan
picked, no active users of an event — the rate is absent, never `0%` and
never a division error: leave its `weekly.json` key out, give its question the
note ("no translations this week"), and keep the counts that do exist.

| id | question | the decision it feeds |
|---|---|---|
| `catch_up_cap` | How often do readers hit the catch-up cap, and on which feed? | Whether to build the on-demand "load missing posts" fill (nubecita-2xk0) |
| `translation` | Is translation working, for which languages, and where does it fail? | Which language pairs to prioritise; whether the on-device model is the bottleneck |
| `notifications` | Which notifications bring people back into the app? | Which notification types earn their interruption |
| `paywall_plan` | Which plan do people pick, and do they carry it to checkout? | Plan pricing and ordering on the paywall |
| `review_prompt` | Which rule keeps readers from the review prompt, and does Play's flow fail? | Which `ReviewPolicy` threshold to loosen (nubecita-jnyp) |
| `api_errors` | Which endpoints fail, and with what? | Reuses §5 — no new queries |

### `catch_up_cap` — `feed_catch_up_exhausted`

Fired once each time a feed catch-up reaches its entry budget before reaching
the reader's cached posts and completes leaving a gap (the passive marker,
"Older posts not loaded"). Shipped in **1.376.0**; before that build there is
no data — "not shipped yet", not 0.

1. Dimension `customEvent:feed_type`. Report events and users per feed type.
   Only feeds whose XRPC method takes `since` catch up — `following` and
   `list` (`FeedType.supportsSince`); generator feeds refresh instead. A
   `discover` or `custom` value means that changed.
2. **Reach:** `feed_catch_up_exhausted activeUsers ÷ total activeUsers` —
   the share of readers who saw a gap this week. This is the headline.
3. **Repeat rate:** `eventCount ÷ activeUsers` for the event — gaps per affected
   reader. Near 1 means occasional heavy days; well above 1 means a reader who
   overflows on most opens.
4. `customEvent:posts_fetched` is near-constant (the budget less the reserved
   slot, 249) by construction. Report it only if it is not — a smaller value
   means windows are filling early, which is worth a look.

Reading it: reach under ~5% with repeat ≈1 says the gap is rare and
jump-to-newest is enough. Reach above ~15%, or repeat well above 1 for a stable
set of users, says the gap is a routine experience — the case for building the
gap fill. Either way it is a product signal, not a health one: verdict 🟢/🟡
only, never 🔴.

### `translation` — `translate_post`, `translate_error`, `translation_model_download`, `translate_batch`

1. `translate_post` by `customEvent:target_language` — which languages readers
   translate *into* (their own). Top 5 by events.
2. `translate_post` by `customEvent:source_language` — which languages they
   translate *from*. Top 5.
3. `translate_post` by `customEvent:model_state` — `ready` versus
   `needs_download`: how often the on-device model was already there when the
   reader asked.
4. `translate_error` by `customEvent:reason`. **Error rate** by users —
   `translate_error activeUsers ÷ translate_post activeUsers` — is the
   headline; report the event rate beside it, and the concentration when they
   disagree (see the traps above). No `translate_post` users means no rate
   (zero-denominator rule above).
5. `translation_model_download` by `customEvent:outcome` — download success
   versus failure.
6. `translate_batch` — `eventCount` and `activeUsers` only (automatic
   translation on scroll). Its `translated_count` dimension was archived on
   2026-12-09, so only the totals are available.

Reading it: a user-level error rate above ~10%, or a model-download failure
share above ~20%, is 🟡; a single `reason` dominating errors names the fix, and
a single *user* dominating them is a device to reproduce on, not a rate. A large
`needs_download` share means first use is slow — worth a prefetch.

### `notifications` — `notification_tap`

1. Dimensions `customEvent:notification_type`, `customEvent:notification_source`.
   Sources: `push` (from the push gateway), `dm_poll` (a local notification
   from the background DM poll), and `in_app` (a row tapped in the
   Notifications tab).
2. **Re-engagement taps per active user** —
   `(push eventCount + dm_poll eventCount) ÷ total activeUsers`, the total
   being the Conventions denominator, not the event's own users — is the
   headline. `in_app` taps come from people already in the app, so they
   measure the Notifications tab, not what brings anyone back; report them as
   a separate line, never summed into the headline.
3. The type mix (`reply`, `like`, `follow`, `message`, …) within the
   re-engagement sources.

Reading it: this counts taps, not deliveries (the app does not log a
delivery), so it shows which types people act on, not a click-through rate.
A type that vanishes week over week while others hold usually means the server
or the push path stopped sending it — cross-check push registration (§5,
Crashlytics `PushRegistration` non-fatals).

### `paywall_plan` — `paywall_plan_selected`, `paywall_checkout_started`

1. Both events by `customEvent:plan`, `activeUsers`.
2. **Carry-through per plan** = `checkout_started users ÷ plan_selected users`,
   per plan; a plan nobody picked has no carry-through (zero-denominator rule).
3. Pair with RevenueCat new subscriptions by product for the same window (§3) —
   GA has no purchase-success event, so payment lives only there.

Reading it: volumes are tiny (§3's exposure note), so report counts and the
pairing, never a percentage on single digits. A plan that is picked but rarely
checked out points at its price or its checkout path.

### `review_prompt` — `review_requested`, `review_prompt_blocked`, `review_flow_error`

`review_prompt_blocked` and `review_flow_error` ship in the build after
1.396.0 (nubecita-jnyp); before it there is no data — "not shipped yet", not 0.
`review_prompt_blocked` is sent at most **once per `blocking_reason` per local
day per process**, so its `activeUsers` counts blocked readers; its
`eventCount` is not a count of blocked moments.

1. `review_requested` `eventCount` and `activeUsers` by `customEvent:trigger`
   — the requests Play counted. Pair with the Play Console ratings count for
   the same window; nothing in GA says whether a card appeared.
2. `review_prompt_blocked` by `customEvent:blocking_reason`, `activeUsers`.
   One reason per check, first match in this order: `max_requests_reached`,
   `cooldown_90d`, `min_days_since_install`, `insufficient_engagement`. So
   `insufficient_engagement` counts only readers who pass every other rule —
   exactly the readers a threshold change would reach. **This is the
   headline:** the reason with the most users is the rule to look at.
   `request_flow_failed` means the reader was eligible but Play's request
   failed.
3. For `blocking_reason = insufficient_engagement`, split by
   `customEvent:active_days` × `customEvent:likes` (strings, capped at `7+` /
   `5+`; `posts` capped at `3+`). Readers at 3–4 active days are the ones
   lowering `MIN_ACTIVE_DAYS` to 3 would admit; readers with 5+ days and under
   3 likes are the ones decoupling the likes gate would admit. Report both
   counts — that is the decision.
4. `review_flow_error` by `customEvent:stage` × `customEvent:error_code`. `request`
   errors spend nothing and retry; `launch` errors come after Play counted the
   attempt. `error_code` is Play's code name (`play_store_not_found`,
   `invalid_request`, `internal_error`) or the exception class.

Reading it: verdict 🟢/🟡 only. Requests near zero while
`insufficient_engagement` users are many means the gate is too strict for the
audience. Any `launch` errors are 🟡 and a bug to reproduce; `request` errors
concentrated on `play_store_not_found` are devices without Play (expected).

### `api_errors` — reuse §5

Take §5's endpoint × error code table and status-class split as they are; this
question only reshapes them into the dashboard dataset below. Do not re-query.
In `breakdowns.json` its entry has `"dimension": "endpoint × error_code"` and
one row per §5 group, `"key": "<endpoint> · <error_code>"` (e.g.
`"app.bsky.actor.getPreferences · use_dpop_nonce"`), top 8 by events. Both
dimensions are already in the Conventions table.

### Dashboard output

Write `breakdowns.json` beside `weekly.json` and `findings.json`, **replaced
each run** (like `findings.json` — it describes this week against last):

```json
{
  "week": "<current range start>..<end>",
  "prior": "<prior range start>..<end>",
  "questions": [
    {
      "id": "catch_up_cap",
      "question": "How often do readers hit the catch-up cap, and on which feed?",
      "headline": "2.1% of readers saw a gap (prior: 1.4%), 1.2 per affected reader",
      "verdict": "🟢",
      "dimension": "feed_type",
      "rows": [
        {"key": "following", "events": 41, "users": 34, "prior_events": 27, "prior_users": 23}
      ],
      "note": "optional — e.g. 'not shipped yet', 'low volume'"
    }
  ]
}
```

One entry per question, in the table's order; a question whose events are not
shipped yet still gets an entry with empty `rows` and the note, so the panel
says so instead of disappearing. Cap `rows` at 8 (top by events). Never put a
row the dimension did not return.

Add these headline columns to the week's `weekly.json` row, so the trend is
charted with the rest (absent key when not measured, never 0):

| column | value |
|---|---|
| `catch_up_cap_users_pct` | `catch_up_cap` reach |
| `translate_error_rate_pct` | `translation` error rate |
| `notification_taps_pu` | re-engagement (`push` + `dm_poll`) taps per active user |



- Two equal windows: current = last N full days (exclude today), prior = the N
  days before that.
- For each metric report **current, prior, Δ absolute, Δ %**. GA4 `run_report`
  with two `date_ranges` returns both — subtract.
- Guard small numbers: a 0→3 move is "+∞%" noise, not a trend. For low-volume
  metrics (Pro conversions, rare errors) show absolute counts and say "low
  volume — interpret with care" rather than a dramatic percentage.
- A metric moving *with* active users (same per-user rate) is 🟢 even if the raw
  count changed. Always sanity-check against the active-user delta.

## Flag thresholds

Guidelines, not gospel — use judgment and the per-user-rate lens. When unsure,
🟡 and explain, rather than forcing 🟢/🔴.

| Signal | 🟡 watch | 🔴 act |
|---|---|---|
| Login success rate | drops 2–5 pts WoW | drops >5 pts, or <90% |
| `login_error` rate (per attempt) | up ~25% WoW | up >50%, or one reason dominates (esp. `oauth_config`) |
| Spurious logouts (`session_cleared` invalid_grant / user) | any sustained rise | sharp rise, or `session_read_error_terminal`/`auth_keyset_regenerated` climbing |
| Redirect funnel `launched→returned` | drop-off up ~10% | drop-off up >20% |
| Engagement per active user (broad) | one key event down ~15% | correlated drop across many, or a core event down >30% |
| Paywall view→convert (GA×RevenueCat) | down ~20% WoW | halves, or `paywall_purchase_error` a large share of checkouts |
| MRR / active subs | flat while views grow | declining WoW |
| Churn | ticks up | rising trend |
| Crash-free users % | 99.0–99.5%, or −0.2pt WoW | <99.0%, or a sharp drop |
| ANR rate | rising | a new/climbing ANR hitting many users |
| Any Crashlytics issue | steady, moderate reach | new issue spiking, or one hitting a large user share |
| `api_error` users affected % | up ~25% WoW, or >5% of active users | >10% of active users, or doubles WoW |
| One `api_error` group (endpoint × code) | a new group in the top 3 | `use_dpop_nonce`, `InvalidRequest` or `RateLimitExceeded` in the top 3, or one group concentrated on the newest `appVersion` |
| `token_refresh` lost_response share | up WoW | >5% of refreshes |
