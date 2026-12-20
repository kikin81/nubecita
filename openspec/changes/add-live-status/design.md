# Design

## Context

See `proposal.md` for why. The full design, with the mockups it was chosen from, is `docs/superpowers/specs/2026-12-19-live-status-design.md`; this file records only the technical decisions.

- `status` already arrives on `ProfileViewBasic`, `ProfileView` and `ProfileViewDetailed` (atproto-kotlin 10.10.0).
- The feed cache stores the wire post, author included, so a cached status can outlive its stream.
- `MainShell` already has one overlay scene strategy, `AdaptiveDialogSceneStrategy` (full-screen below 840dp, dialog from 840dp).
- The Report and Block routes each draw their own `ModalBottomSheet`.

## Goals / Non-Goals

**Goals:** no per-frame work in a list row; one place that decides whether a status is trusted; a card presentation other routes can reuse.

**Non-Goals:** a timer that rechecks expiry; server-configured hosts; migrating Report and Block.

## Decisions

1. **The status lives on the author** (`AuthorUi.liveStatus`, `ProfileHeaderUi.liveStatus`), mapped by one pure function. *Alternative:* a store keyed by account. Rejected: it would shadow what the server sends with every author.
2. **The mapper applies the trust rule but never reads the clock.** Expiry is checked in the composable when it enters composition and again on tap. *Alternative:* drop expired statuses at mapping time. Rejected: the cache replays old mappings.
3. **The allowed-site list is a constant** copied from the official client (`DEFAULT_ALLOWED_DOMAINS`, read 2026-12-19). *Alternative:* fetch Bluesky's app config. Rejected for V1: a new network dependency for a list that rarely changes.
4. **The mark is a draw modifier with a cached path**, drawn outside the avatar's bounds. The gap colour is a parameter because the avatar sits on different surfaces. *Alternative:* a larger avatar composable. Rejected: it shifts the text column on live rows.
5. **A new `adaptiveSheet()` scene strategy** beside `adaptiveDialog()`. One entry per scene, keyed on the entry's content key at every width, so a resize changes the presentation without changing the scene. All dismissals go through one latch per entry. *Alternatives:* the route draws its own sheet (a tablet gets a wide sheet; third copy of the pattern); reuse `adaptiveDialog()` (full-screen on phones); a per-screen overlay host (named an anti-pattern in `CLAUDE.md`).
6. **The route carries everything the card shows**, so it opens with no fetch. The link is checked again at launch because a restored route is input.
7. **Leaving the card pops it first.** "Open profile" and "Report" remove the card and then push, so the strategy only ever draws a top entry, and a guest's sign-in screen is not opened under a sheet.
8. **Launch order:** on API 30+ a view intent with `FLAG_ACTIVITY_REQUIRE_NON_BROWSER` (resolves only to an app that verified the domain), then a Custom Tab. The decision sits behind a small interface and is unit-tested.
9. **The live tap is wired once** in `rememberPostInteractions`, straight to navigation. *Alternative:* an event per screen ViewModel. Rejected: seven screens, identical behaviour.
10. **Analytics:** one event, `live_card_action`, reusing the registered `action_type` parameter.

## Risks / Trade-offs

- [A stream that ends while its row stays on screen keeps its mark until the row is recomposed] → the tap rechecks and opens the profile; a timer is a later change.
- [The allowed list goes stale] → one constant with its source and date; a status on a new site simply shows no mark.
- [A second overlay strategy in `MainShell` could disturb entry state retention] → `tab_state_retention` and `pane_boundary_state_retention` journeys in the strategy's PR.
- [White text on the dark live colour is 4.56:1, close to the AA floor] → a unit test pins it.
- [Bench timeline changes shift `FeedScrollBenchmark` inputs slightly] → accepted; the live author's rows now exercise the mark's draw.

## Open Questions

- How the mark meets the banner on the profile (four mocked options; the plan builds option H3 and names the one-step change for each other option). Affects one composable in one PR.
