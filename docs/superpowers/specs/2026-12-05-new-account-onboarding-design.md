# New-account onboarding: design

Date: 2026-12-05 · Status: draft for approval

## Intent

A brand-new Bluesky account that signs in to Nubecita lands on an empty
Following timeline: 0 follows, nothing pinned, no welcome. In-app sign-up
(`nubecita-lq9t.3.5`, PR #1331) makes this the first thing a new user sees.
The goal is that **nobody who follows no one lands on an empty Following
timeline**: they get a short welcome that fills Following and the feed list in
a tap or two, and anyone who skips it still lands on live content.

It must also work for accounts created elsewhere (web, official app) that
never followed anyone, which is also how the test accounts get exercised.

## Goals

- A short, skippable, full-screen welcome for any signed-in account whose
  `followsCount == 0`, shown at most once per account.
- An Interests step whose choices make step 3's suggestions relevant and are
  saved to the account (`app.bsky.actor.defs#interestsPref`), so Bluesky's
  own app shows the same interests.
- Step 3 fills Following with **one tap** ("Follow selected", accounts
  pre-selected).
- Following the Nubecita account (`@nubecita.app`) is offered, never forced.
- An account that follows no one opens the Feed tab on Discover, so skipping
  the welcome never means an empty timeline.
- No startup cost: sign-in → Main routing, the splash and the session-restore
  path are untouched.

## Non-goals

- Searching people by the translated interest name for non-English users
  (Bluesky's app does this; we rely on the curated endpoint plus
  `Accept-Language`).
- Sending the interests header to Bluesky-owned feeds to personalise Discover
  (a natural follow-up; see §6).
- Starter packs in the flow.
- Profile setup (avatar, display name, bio).
- Re-showing or resuming the welcome. Once shown, it is done for that account.
- Multi-account handling beyond keying state by DID.

## Anti-goals (would make it a failure even if it works)

- A welcome that loops, or shows twice, for the same account (slow network,
  process death, recomposition, profile refresh).
- Triggering on a `followsCount` of 0 that is really "not loaded" or "failed".
- Blocking or delaying the main screen on a network call.
- Pre-checking a follow of our own account.
- Suggesting labelled, muted or blocked accounts on the very first screen a new
  user sees.

## Decisions (made with the user)

1. **Trigger:** any signed-in account with `followsCount == 0`, evaluated only
   after the post-sign-in `getProfile` succeeds. A missing/failed/default 0
   never triggers it.
2. **Gate state:** a DataStore set of DIDs ("onboarding done"). Accounts with
   `followsCount > 0` are added as soon as their profile loads.
3. **Shape:** a short full-screen flow (Welcome → Interests → Follow people →
   Feeds), skippable at every step, plus opening on Discover while
   `followsCount == 0`.
4. **Placement (Option 1):** a route pushed over the main shell, not a step
   before Main and not inside the Feed tab.
5. **Duplicate guard:** the gate fires once per session per DID and never
   pushes when the route is already on the back stack.
6. **Follow step:** suggested accounts pre-selected, one primary "Follow selected".
7. **Nubecita account:** `@nubecita.app`,
   `did:plc:mjtpxzk2orgb7zq6oikec5hi`. A separate "Follow @nubecita.app"
   button in step 1, not pre-checked.
8. **Interests in v1:** a light `FlowRow` of `FilterChip`s with Skip. Saving
   merges `InterestsPref` into the preferences read from `getPreferences`
   before `putPreferences`, so no other preference is overwritten. Skip (or no
   selection) falls back to uncategorised suggestions.
9. **Mark done when the gate pushes** (guardrail: "on first launch of the
   route"): one write covers Skip, Finish, Back and process death.
10. **Following only `@nubecita.app` doesn't count.** Discover stays the
    default landing feed until the user follows at least one account besides
    `did:plc:mjtpxzk2orgb7zq6oikec5hi`. The fallback is active while
    `followsCount == 0`, or `followsCount == 1` and that follow is Nubecita
    (checked with one `getProfile(nubecita DID)` reading `viewer.following`,
    only when the count is exactly 1). If that check fails, the fallback is
    off: the user is treated as following someone other than Nubecita, so a
    failed call never forces Discover on someone who followed a real account.
    Someone who follows Nubecita in step 1 and skips still lands on Discover.
11. **Locked from the builder check:** seed Following + Discover into saved
    feeds on flow entry (§4a); bounded `getProfile` retry after sign-up, a
    missing `followsCount` counting as not loaded (§1); ignore the device-wide
    last-selected feed while the fallback is active (§5).

## Approaches considered

| Option | What | Trade-off |
|---|---|---|
| **1. Route over the main shell (chosen)** | A gate pushes `NewAccountWelcome` onto `MainShell`'s Nav3 back stack; `adaptiveDialog()` makes it full-screen below 840dp and a dialog above. | No startup latency; startup routing untouched; feed already loaded behind it on Discover. Welcome appears a beat after the main screen. |
| 2. Outer-shell step between Login and Main | `MainActivity` routing waits for `getProfile`, then routes Welcome or Main. | Most "first thing you see", but a network call in front of Main and changes to the routing the spurious-logout/splash fixes rely on. |
| 3. Inside the Feed tab | `FeedHost` swaps its content for the flow. | Simple, but couples onboarding to `:feature:feed`; tabs stay visible so it isn't full-screen. |

## Design

### 1. Data: `followsCount` on the current account (`:core:profile`)

- `ActorProfile` gains `followsCount: Long?` (from `ProfileViewDetailed.followsCount`).
- `CurrentAccount` gains `followsCount: Long?`. It is `null` in the seed
  emitted at sign-in and stays `null` if the `getProfile` enrichment fails;
  it is set only from a successful fetch. This is the single source of the
  "profile loaded" signal the gate needs.
- **Bounded retry (builder-check answer, Claude's call).** Right after in-app
  sign-up the AppView may not have indexed the new account yet, so the first
  `getProfile` can fail; with "fetch once" the very users this is for would
  miss the welcome until the next launch. The enrichment retries with backoff
  (proposal: 3 attempts over ~10 s) before keeping the seed. A successful
  response whose `followsCount` is absent is treated as **not loaded**
  (`null`), never as 0, per decision 1; it gets the same retries.
- `CurrentAccountRepository` otherwise keeps its "fetch once per session" behaviour.
  It also needs a way to re-read the count after the user follows people in
  the flow (see §5) — a `refresh()` or an optimistic local update. Builder's
  choice; the Discover fallback must flip back to Following once the count is
  above zero.

### 2. Gate state (`:core:preferences`)

`OnboardingStore` (name is the builder's call): a DataStore-backed
`Set<String>` of DIDs whose new-account onboarding is done.

- `isDone(did): Flow<Boolean>` / `markDone(did)`.
- Not cleared on sign-out (it is per DID, so it stays correct across accounts).
- Cleared with app data (reinstall) — acceptable: a reinstalled account that
  still follows no one would see the welcome again, which is fine.

### 3. The gate

An app-scoped component (a `@Singleton` in `:feature:onboarding:impl`, started
by `MainShell` or observed by a small `MainShell`-level effect):

```
CurrentAccount(did, followsCount)  ──►  followsCount == null   → wait
                                          followsCount > 0     → markDone(did); no push
                                          followsCount == 0 &&
                                            !isDone(did) &&
                                            not fired for did this session
                                                               → markDone(did); push NewAccountWelcome
```

- **Mark done at push time** (user's guardrail 1, "on first launch of the
  route"). One write covers Skip, Finish, system Back and process death; the
  welcome can never loop. Cost: someone killed mid-flow won't see it again —
  the Discover fallback covers them.
- **Duplicate guard** (guardrail 2): an in-memory "fired for DID" marker for the
  session, and the push is skipped when `NewAccountWelcome` is already on the
  back stack. Profile refreshes and recompositions can't push twice.
- ViewModels never hold the nav state (CLAUDE.md MVI rule): the gate exposes a
  signal; the `MainShell` composable collects it and calls
  `LocalMainShellNavState.current.add(NewAccountWelcome)`.
- Only on the logged-in shell; never during Splash/Login/Onboarding (pre-login).

### 4. The flow (`:feature:onboarding`)

- `NewAccountWelcome : NavKey` in `:feature:onboarding:api`.
- `:feature:onboarding:impl` registers it with a `@MainShell`
  `EntryProviderInstaller`, `entry<NewAccountWelcome>(metadata = adaptiveDialog())`.
  The module already has the pre-login `@OuterShell` intro; both live there.
- One screen, one ViewModel (`MviViewModel`), a `HorizontalPager` or a
  step state — builder's call — with four steps and Skip on each.

**Step 1 — Welcome.** "Welcome to Bluesky, @handle" (display name if set).
A "Follow @nubecita.app" button (not pre-checked; toggles to "Following").
Primary: Next. Skip.

**Step 2 — Interests.** "What are you into?" A `FlowRow` of `FilterChip`s,
one per tag in §6's list, labelled with localized names, none pre-selected.
Primary: Next (enabled with or without a selection). Skip.
On Next with a selection: save `InterestsPref(tags = selected, updatedAt = now)`
— read the current preferences (`getPreferences`), replace or add the
`interestsPref` entry, keep every other entry, `putPreferences` the merged
list. Reuse the read-modify-write pattern `:core:feeds` already uses for its
preference writes. A failed save is non-fatal: suggestions still use the
in-memory selection, and the flow advances.

**Step 3 — Follow people.** Up to N suggested accounts (proposal: 8) from
`getSuggestedOnboardingUsers` (§6) for the selected interests,
all pre-selected, each row toggleable. Primary: "Follow N" / "Follow
selected" — follows every selected account in one tap, then advances.
Secondary: Skip. Partial failures: follow what succeeds, show a non-blocking
snackbar, still advance (never strand the user on step 3).

**Step 4 — Pick feeds.** Suggested feeds (proposal: up to 6), none
pre-selected (proposal, see open items), each toggle pins via
`PinnedFeedsRepository.pinFeed(uri)`, which writes the account's Bluesky
preferences so the chips appear in the feed host and other Bluesky clients.
Primary: Done (closes the route, lands on the feed). Skip.

**Closing:** Finish and Skip both pop the route. Following an account or
pinning a feed during the flow is a real write — nothing is rolled back on Skip.

### 4a. Default feeds are seeded (builder-check answer, Claude's call)

A brand-new account has no `savedFeedsPrefV2`; the feed host only shows a
local stand-in `[Following, Discover]` (`fallbackFeeds()`) while nothing is
pinned. `pinFeed(uri)` appends to the server's saved list, so pinning one
feed on an empty account writes `[thatFeed]`: Following and Discover vanish
from the chip row, and §5 could never select Discover. Bluesky's own app
writes the default saved feeds during onboarding.

So when the gate pushes the flow and the account's saved-feeds list is empty,
the flow first writes the defaults: Following (timeline) and Discover, both
pinned, merged into the preferences read from `getPreferences` (same
read-modify-write as §4's interests save). This happens whether or not the
user reaches or skips step 4. New write logic in `:core:feeds` (e.g.
`seedDefaultFeedsIfEmpty()`), with tests: empty → seeded; non-empty → no-op;
other preferences untouched.

### 5. Discover fallback (`:feature:feed`)

While the current account's `followsCount == 0`, the feed host selects
Discover on open, **ignoring** the persisted selection
(`UserPreferencesRepository.lastSelectedFeedUri`). That key is device-wide, not
per DID, and survives sign-out, so a new account could otherwise inherit an
earlier account's choice and land on an empty Following (builder-check answer,
Claude's call; re-keying that preference per DID is out of scope). Taps during
the session still work normally. As soon as `followsCount` reaches the
threshold in decision 10 (after step 3, via §1's refresh), the normal
persisted/default selection applies again. Discover is always pinned for these
accounts thanks to §4a; if an account's saved feeds lack Discover anyway (made
elsewhere), the fallback selects the first pinned feed instead of Following.

### 6. Suggestions and interests

**Endpoints** (all `app.bsky.unspecced`, from `bluesky-social/bsky`; no
generated service in the SDK, so called through `XrpcClient.query` with the
literal NSID and hand-written envelopes, as `DefaultExploreRepository` does):

- `getSuggestedOnboardingUsers` — params `category?`, `limit`. Purpose-built for
  onboarding; used for the Follow step.
- `getSuggestedFeeds` — param `limit` only; used for the Feeds step.

**How interests reach the server** (mirrors Bluesky's app,
`social-app/src/state/queries/trending/useGetSuggestedOnboardingUsersQuery.ts`):
the call carries the selected tags in a header,
`x-atproto-bsky-topics: <comma-joined tags>`, because during onboarding they may
not be saved to preferences yet, plus `Accept-Language: <content languages>`
(from `ReaderLanguages`). `category` is left unset for the mixed list. With no
selection (Skip) the header is omitted: uncategorised suggestions.
**Check first:** whether the SDK's `XrpcClient` can set a per-request header.
If not, that is a small atproto-kotlin change ahead of this work.

**Interest tags** — copied from Bluesky's app (`social-app/src/lib/interests.ts`)
so `category`, the header and the saved preference match what Bluesky's
servers and app expect. Values (display name in parentheses where it differs):
`animals`, `art`, `books`, `comedy`, `comics`, `culture`, `dev` (Software Dev),
`education`, `finance`, `food`, `gaming` (Video Games), `journalism`, `movies`,
`music`, `nature`, `news`, `pets`, `photography`, `politics`, `science`,
`sports`, `tech`, `tv` (TV), `writers`. 24 display names × 3 locales.
The list is not part of the protocol: if Bluesky changes it, ours drifts until
updated.

**Shared module.** `getSuggestedUsersForExplore` and `getSuggestedFeeds` live
today only inside `:feature:search:impl`'s `internal` `ExploreRepository`.
Move the feeds call (and add the onboarding-users call) into a shared core
module (proposal: `:core:suggestions`) used by both Explore and onboarding.
Explore's behaviour must not change.

### 7. Moderation (dependency)

`nubecita-upbu` (open): suggested accounts and starter packs ignore labels,
mutes and blocks. The first screen a new user sees must not suggest labelled
accounts. Either fix `upbu` first, or apply profile moderation to the
onboarding suggestions as part of this work (filter out accounts with
moderation labels that would hide or warn). A new account has no mutes or
blocks yet, so labels are the part that matters here.

### 8. Analytics

Proposal: `onboarding_welcome_shown`, `onboarding_welcome_completed`
(`interests_count`, `followed_count`, `pinned_count`, `followed_nubecita`),
`onboarding_welcome_skipped` (`step`). Same `AnalyticsClient` as elsewhere.

### 9. Strings

All new strings in `values/`, `values-b+es+419/` and `values-pt-rBR/` in the
same commit (the `MissingTranslation` lint guard).

## Constraints

- MVI conventions (CLAUDE.md): flat UI state, `ImmutableList`, effects for
  navigation and errors, no nav state in ViewModels.
- `@MainShell` qualifier on the installer; `adaptiveDialog()` for the tablet
  presentation; push via `navState.add(...)` at every width.
- Surface tokens: the route is a screen canvas (`surface`), rows on
  `surfaceContainer`.
- `followsCount` read only from a successful `getProfile`.
- Bench flavor: the bench fakes must be able to produce a `followsCount == 0`
  account so the flow can be exercised offline (check the bench fixture shape).
- Every UI-touching task ships `@Preview`s and screenshot tests; logic in unit
  tests.

## Testing

- Unit: preference merge (interestsPref replaced/added, every other entry
  kept, verbatim); topics header present only with a selection;
  gate (null → wait, 0 → mark+push once, >0 → mark, no repeat after
  refresh, no push when already on stack, separate DIDs independent); store;
  ViewModel (step transitions, follow-selected partial failure, Skip, Finish);
  feed host Discover fallback and its flip back to Following.
- Screenshot: each step, light/dark, phone and tablet (dialog).
- Device: a new account via in-app sign-up (`prompt=create`) and an existing
  0-follow account; process death mid-flow (must not reappear); tablet dialog.
- A journey file under `app/src/journeysTest/` for the new-account path.

## Left to the builder

- Step UI details within the M3 Expressive design system.
- Pager vs step-state implementation.
- Exact counts of suggested accounts/feeds within the proposals.
- How `CurrentAccountRepository` refreshes `followsCount` after step 3.
- Where the gate is started (app-scoped singleton vs `MainShell` effect).

## Open items (need the user)

None blocking; the proposals marked above are the builder's defaults.
