# Analytics events and GA4 dimensions

What the app sends to Google Analytics, why, and who reads it. Read this before
adding an event, adding a param, or registering a GA4 custom dimension.

| Where | What |
|---|---|
| `core/analytics/.../AnalyticsEvent.kt` | Every event: its wire name, its params and a KDoc saying why it exists. The source of truth for what is sent. |
| `core/analytics/.../UserProperty.kt` | User properties. |
| `.claude/skills/app-health/references/metrics.md` | The weekly checkup: which events and dimensions it queries and how it reads them. |
| `docs/oauth-confidential-client.md` | The sign-in and refresh signals of the token-mediating backend. |
| This file | The registry: every GA4 custom dimension, the question it answers and who reads it. |

The script that registers dimensions with the GA4 Admin API is **kept out of
this repo** because it names the GA4 property. It lives on the maintainer's
machine at `~/.config/nubecita/analytics/register_ga4_dimensions.py` and keeps
three lists: `DIMENSIONS`, `USER_DIMENSIONS` and `ARCHIVED`. It is idempotent:
a dry run by default, `--apply` to create, `--rename` to sync display names,
`--archive --apply` to archive. The read-only analytics MCP cannot register
anything.

## Rules for a new event or param

- **Names:** snake_case, at most 40 characters for events and params, 24 for
  user properties, and no `firebase_`, `google_` or `ga_` prefix.
  `AnalyticsValidator` enforces this in debug builds and tests.
- **No personal data:** no handles, DIDs, URIs, post text or messages. Send
  bucketed enums. An error is sent as a code, never its message.
- **Send strings, not numbers, for anything you will split by.** GA4 custom
  dimensions are text-only, and a numeric param reads `(not set)` on every
  event. Bucket counts into capped strings (`"7+"`).
- **Reuse a registered param name when the meaning fits** (`reason`,
  `outcome`, `stage`, `trigger`, `error_code`, `source_surface`,
  `action_type`). A shared param is one dimension, and its display name must
  then be generic ("Stage", not "Login Error Stage"). Always filter by
  `eventName` when splitting a shared dimension.
- **Register only what a question needs.** A standard GA4 property allows
  **50 event-scoped and 25 user-scoped** custom dimensions. Archiving frees a
  slot but is permanent: re-registering starts again with no history. Before
  registering, add the dimension to the registry below with the question it
  answers and the report that reads it. An event's own count needs no
  dimension at all.
- **Register before the release that first sends it.** Registration only
  collects from that day on; earlier events read `(not set)` forever.
- **Display names** allow letters, digits, underscore and space only. A hyphen
  makes the Admin API reject the call with 400, and the script's dry run does
  not catch it.

**Slots in use (2026-12-19):** 40 of 50 event-scoped, 5 of 25 user-scoped.

## Registered dimensions

GA4 api name is `customEvent:<param>` (event) or `customUser:<param>` (user).
"Catalog §N" is a section of the app-health catalog.

### Sign-in, sessions and tokens

| Param | Display name | Sent by | Question it answers | Read by |
|---|---|---|---|---|
| `reason` | Reason | login_error, session_cleared, session_clear_telemetry_lost, translate_error | Why a sign-in failed, why a session was cleared, why a translation failed | Catalog §1, §1a, §6 |
| `stage` | Stage | login_error, review_flow_error | Where in sign-in it failed; which Play review call failed | Catalog §1, §6 |
| `redirect_kind` | Login Redirect Kind | login_redirect_returned | Do App Link redirects return as often as the custom scheme? | Catalog §1 |
| `auth_flow` | Auth Flow | login, login_error, login_redirect_launched / _returned | Sign-in versus sign-up funnels | Catalog §1 |
| `method` | Method | login, share | Share sheet versus copy link (on login it is always OAuth) | Nothing yet. Candidate to archive if no question claims it. |
| `days_since_login` | Days Since Login | session_cleared | Ordinary 14-day expiry versus a healthy session lost early | Catalog §1a |
| `cause` | Session Read Error Cause | session_read_error, session_read_error_terminal | Which storage layer failed to read the session | Catalog §1 |
| `refresh_caller` | Token Refresh Caller | token_refresh | Which entry point refreshes tokens, and how often | Catalog §1b |
| `foreground` | Foreground | token_refresh | Foreground versus background refreshes | Catalog §1b |
| `outcome` | Outcome | token_refresh, paywall_restore, translation_model_download, video_feed_seek, dm_send, dm_group_join, watch_action | How the operation ended | Catalog §1b, §3, §6 |
| `token_path` | Token Path | token_refresh, session_cleared | Mediated versus direct refresh; fallbacks mean the backend was unreachable | `oauth-confidential-client.md`, catalog §1c |
| `client_auth` | Client Auth | login, token_refresh, session_cleared | Public versus confidential client | `oauth-confidential-client.md`, catalog §1c |
| `replayed` | Token Refresh Replayed | token_refresh | How often the backend's replay store saved a lost refresh response | `oauth-confidential-client.md`, catalog §1c |
| `issuer_kind` | Token Issuer Kind | token_refresh | bsky.social versus other authorization servers | `oauth-confidential-client.md`, catalog §1c |
| `error_detail` | Auth Error Detail | token_refresh, session_cleared | Why the server refused a refresh (`session_expired`, `refresh_token_replayed`, …) | `oauth-confidential-client.md`, catalog §1c |
| `trigger` | Trigger | sign_in_prompt, login_redirect_launched, login_redirect_returned, login; review_requested, review_prompt_blocked, review_flow_error | What asked a guest to sign in (`like`, `tab_notifications`, … the values of `SignInTrigger`), so prompt → launched → returned → login reads per trigger; which positive moment led to the review prompt | Guest section of the catalog, catalog §6 |

### Network

| Param | Display name | Sent by | Question it answers | Read by |
|---|---|---|---|---|
| `endpoint` | API Endpoint | api_error | Which XRPC method fails | Catalog §5, §6 |
| `error_code` | Error Code | api_error (string), video_playback_error (number), review_flow_error (string) | What the failure was | Catalog §5, §6 |
| `status` | HTTP Status | api_error | 4xx versus 5xx | Catalog §5 |

### Engagement

| Param | Display name | Sent by | Question it answers | Read by |
|---|---|---|---|---|
| `feed_type` | Feed Type | view_feed, feed_catch_up_exhausted | Following versus discover versus custom feeds; where catch-up gaps occur | Catalog §2, §6 |
| `action_type` | Action Type | interact_post, interact_actor, post_menu_select, dm_reaction, watch_action, live_card_action, link_card_tap | Which interactions people use; on link_card_tap, what the card opened (`open_article` and `open_publication` for standard.site, `open_link` for the rest); on live_card_action, how many live cards opened lead to a watch (`open` versus `watch`) | Catalog §2 |
| `source_surface` | Source Surface | interact_post, interact_actor, share, interact_feed, paywall_viewed, video_*, post_menu_select, post_text_tap, link_card_tap, sign_in_prompt | Where in the app it happened (on sign_in_prompt, the screen's `screen_name`) | Catalog §2, §3, guest section |
| `feed_action` | Feed Action | interact_feed | Pin versus unpin | Catalog §2 |
| `content_type` | Content Type | share | What gets shared (only `post` so far) | Catalog §2. Hard-coded to `post`, so it never varies; archive when a slot is needed. |
| `search_scope` | Search Scope | search_perform | Which search tab people use | Catalog §2 |
| `is_reply` | Post Is Reply | create_post, dm_send | Share of posts that are replies | Nothing yet. Kept for a posting-mix question. |
| `thread_posts` | Thread Posts | create_post | Do people write threads, and how long (`1`, `2-3`, `4-9`, `10+`)? | Nothing yet. Registered 2026-12-19, before 1.399.0 (the first release to send it) was promoted; kept for a threads-adoption question. |
| `autoplay` | Video Autoplay | video_play | Autoplayed versus tapped plays | Nothing yet. Kept for an autoplay-value question. |
| `notification_source` | Notification Source | notification_tap | Push, DM poll or in-app tab | Catalog §6 |
| `notification_type` | Notification Type | notification_tap | Which notification types bring people back | Catalog §6 |

### Product decisions

| Param | Display name | Sent by | Question it answers | Read by |
|---|---|---|---|---|
| `posts_fetched` | Catch Up Posts Fetched | feed_catch_up_exhausted | Do catch-ups end early? (Equal to the budget by design.) | Catalog §6 |
| `source_language` | Source Language | translate_post, translate_error, translate_batch, translate_auto_opt_in, translation_model_download | Which languages people translate from | Catalog §6 |
| `target_language` | Target Language | translate_post, translate_error, translation_model_download | Which languages people translate into | Catalog §6 |
| `model_state` | Translation Model State | translate_post | Was the on-device model ready when asked? | Catalog §6 |
| `plan` | Paywall Plan | paywall_plan_selected, paywall_checkout_started | Which plan is picked and carried to checkout | Catalog §3, §6 |
| `pip_outcome` | PiP Outcome | pip_attempt | Picture-in-picture entered, paywalled or unsupported | Catalog §3 |
| `blocking_reason` | Review Block Reason | review_prompt_blocked | Which eligibility rule keeps readers from the review prompt | Catalog §6 |
| `active_days` | Review Active Days | review_prompt_blocked | How far a blocked reader is from the active-day threshold | Catalog §6 |
| `likes` | Review Likes | review_prompt_blocked | How far a blocked reader is from the likes threshold | Catalog §6 |
| `posts` | Review Posts | review_prompt_blocked | How far a blocked reader is from the posts threshold | Catalog §6 |

### User-scoped

| Property | Display name | Question it answers | Read by |
|---|---|---|---|
| `is_pro` | Is Pro | Split any metric by Pro versus free | Catalog conventions |
| `theme_preference` | Theme Preference | Which theme people choose (`system`, `light`, `dark`, `nubecita_blue`, `storm`, `sunbeam`, `dusk`) | Nothing yet |
| `is_self_hosted` | Is Self Hosted | Users on their own PDS | Nothing yet |
| `notifications_enabled` | Notifications Enabled | Users with notifications on | Nothing yet |
| `session_state` | Session State | Split any metric by guest versus signed in (`guest`, `signed_in`; unset until the session has resolved) | Guest section of the catalog |

## Archived (2026-12-09)

No report read these, and slots were short (47 of 50). The app still sends the
params; GA4 no longer reports them. Re-registering any of them starts again
with no history.

| Param | Sent by |
|---|---|
| `has_media`, `is_quote`, `has_external` | create_post |
| `from_recent` | search_perform |
| `text_target` | post_text_tap |
| `translated_count` | translate_batch |
| `convo_kind`, `is_retry` | dm_send |

## Sent but deliberately not registered

The event's own count still works; only a split by these is unavailable.

| Param | Sent by | Why not registered |
|---|---|---|
| `ttff_ms`, `play_ms`, `rebuffer_ms`, `rebuffer_count` | video_playback_stats | Numeric timings: these would be custom metrics, not dimensions |
| `pages_walked` | video_feed_seek | Numeric, no question yet |
| `did_present`, `handle_present`, `pds_present` | session_identity_missing | Crashlytics custom keys carry the same data |
| `followed_count`, `followed_nubecita`, `interests_count`, `pinned_count` | onboarding_welcome_completed | No question yet; register if onboarding needs a funnel split |
| `step` | onboarding_welcome_skipped | Same |
| `has_watch` (user property) | — | No question yet |

## Events without params

Counted by event name only: `auth_keyset_regenerated`, `paywall_purchase_cancelled`,
`paywall_purchase_error`, `dm_group_create`, `watch_app_open`,
`onboarding_welcome_shown`.
