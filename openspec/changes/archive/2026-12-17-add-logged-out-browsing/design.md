# Design

## Context

See `proposal.md` for motivation. The full design, with the evidence behind each decision, is `docs/superpowers/specs/2026-12-16-logged-out-browsing-design.md`; this file records the decisions an implementer must not re-open and why.

What the code does today, and what constrains the approach:

- `MainActivity` routes on `SessionStateProvider.state`: `SignedOut` → `replaceTo(Login | Onboarding)`, `SignedIn` → `replaceTo(Main)`. `replaceTo` clears the outer stack.
- Every read repository calls `XrpcClientProvider.authenticated()`, which throws `NoSessionException` unless the state is `SignedIn` (including while it is `Loading`).
- An anonymous client on `https://public.api.bsky.app` exists (`@AnonymousXrpcClient`, in `:core:actors`); only the login typeahead uses it.
- The feed cache is partitioned by account (`FeedKey(accountDid, feedType, feedUri)`), and `FeedViewModel` never emits a key without a DID. Discover refreshes from the top whenever its pager is built and stores no scroll anchor.
- The outer `NavDisplay` has no scene strategy. When an outer entry is pushed over `Main`, `MainShell` leaves composition and its ViewModel decorator clears every store. Saved state (tab stacks, scroll indices) survives; ViewModels are rebuilt. Signed-in screens rebuild from Room caches; a guest has none for threads or profiles.
- `LoginViewModel` is the only consumer of `OAuthRedirectBroker`; a redirect is completed only while a `Login` entry exists. The outer back stack is not saved across process death.
- `PostView.toPostUiCore` is the one mapper every post passes through. `applyModeration` is called from six list mappers only, and reads post labels; `!no-unauthenticated` arrives on `author.labels`.
- The public AppView (probed 2026-12-16) serves feeds from generators that do not need a viewer, threads (v1 and v2), profiles, author feeds, followers / follows, likes / quotes, people search and typeahead, trends, suggested users / feeds / starter packs, starter-pack search. It refuses `getTimeline` (401), `searchPosts` (403), `searchPostsV2` (501), the `thevids` feed (401), hashtag lookup (it is `searchPosts`), `getActorLikes`, `getSuggestedOnboardingUsers` (422). Responses are cached 30 s and carry no `viewer`.

Decided with Francisco: the intro screen stays and gains "Browse first"; after sign-in the app finishes the tapped action. Everything else here is the author's call and is listed in the superpowers doc under "Calls I made".

## Goals / Non-Goals

**Goals:**

- One seam decides which client a read uses; no repository branches on session state itself.
- A signed-in reader's requests never reach the public client, including during `Loading`.
- The shell and the screen beneath sign-in keep their ViewModels across a sign-in started from an action.
- Private screens are unreachable for a guest by default, without per-screen code.
- No event bus; ViewModels still never see navigation state.

**Non-Goals:**

- Keeping loaded content across process death (stacks and the pending action survive; lists reload).
- Moving feed rows between cache partitions.
- A general "pending intent" framework. One pending action, six shapes.

## Decisions

### D1. Guest mode lives inside the real shell

A signed-out reader gets the same `MainShell`, tabs and screens. Alternatives: a separate small guest shell (cheap, isolated, but sign-in swaps shells and loses the reader's place), and a synthetic "guest account" modelled as `SignedIn` with a fake DID (every write path, push registration and widget keys off `SignedIn` and would have to learn the account is fake). Only the first satisfies "return to the exact screen".

### D2. `XrpcClientProvider.reader()`

```kotlin
suspend fun reader(): XrpcClient
// SignedIn -> authenticated(); SignedOut -> public client; Loading -> suspend until resolved
```

The anonymous client and its qualifier move to `:core:auth` so the provider holds it. It gets the same `XrpcFailureReporter` listener as the authenticated client. Repositories migrate family by family (feed, posts / profiles, search); writes and personal reads keep `authenticated()`. Suspending on `Loading` is what keeps a signed-in cold start off the public host. Alternative considered: a second provider interface injected per repository; rejected because each repository would then choose between two injected clients, which is the branching this seam exists to remove.

### D3. Default-deny route classification

```kotlin
interface GuestAccessible { val guestAccessible: Boolean get() = true }
```

Implemented by the public route keys; `Profile` returns `handle != null`. A key that does not implement it is private. Read in two places:

- **In place:** where `MainShellNavState` builds entries (the spot that scopes sub-route content keys; tab roots too), a private entry's content is wrapped so that while `SignedOut` it renders `SignInPrompt` and the real content is never composed. A nav-entry decorator cannot do this: `NavEntry.key` is private in navigation3 1.2.2.
- **On push:** `MainShellNavState.add` and the outer `Navigator.goTo` consult a guard installed by the sign-in gate (D5).

Alternative: an allow-list of private routes. Rejected: a new private screen that nobody classifies would be shown to guests broken.

### D4. Tabs never change

All five tabs stay. Changing `topLevelRoutes` recreates `MainShellNavState`, which would reset navigation at sign-in.

### D5. The sign-in gate and `PendingAction`

A saveable state holder hosted in `MainNavigation`, above both `NavDisplay`s (the media viewer and video player are outer screens and start sign-in too), provided as `LocalSignInGate`:

```kotlin
@Serializable sealed interface PendingAction {
    data object None : PendingAction
    data class Open(val route: NavKey, val outer: Boolean) : PendingAction
    data class Like(val uri: String, val cid: String) : PendingAction
    data class Repost(val uri: String, val cid: String) : PendingAction
    data class Bookmark(val uri: String, val cid: String) : PendingAction
    data class Follow(val did: String) : PendingAction
}
```

`request(action, trigger)` stores it with a timestamp and adds `Login` to the outer stack. Sources:

- `DefaultPostInteractionHandler` (now given the session state) emits `InteractionEffect.RequireSignIn(action)` when signed out; `rememberPostInteractions`, already the single collector for eight surfaces, forwards it.
- The push guards turn a private push into `request(Open(key))`.
- ViewModels that write outside the handler (follow, pin, mute, block) emit a per-screen `RequireSignIn` `UiEffect`, forwarded by their screen like a navigation effect.

Alternative: an app-wide "auth required" event stream. Rejected: it is an event bus, and effects already reach the composable layer where the gate lives.

### D6. Sign-in is an overlay on the outer `NavDisplay`

`Login` reached through the gate is rendered by an `OverlayScene` strategy on the outer `NavDisplay`, the mechanism `AdaptiveDialogSceneStrategy` already uses on the inner one, so the entry beneath stays composed with its ViewModels. On compact windows the overlay fills the screen; on medium and expanded windows it is a centred dialog with the adaptive dialog's scrim and card (decided by Francisco; note the inner strategy switches at 840dp and this one at 600dp). Media viewer, video player and paywall keep today's non-overlay behaviour. Alternatives: a plain push (rebuilds every guest screen from empty, so a thread loses its content and scroll target), and hoisting the shell's ViewModel store out of `MainShell` (changes retention for every outer screen and for sign-out).

### D7. Router

`SignedOut` + intro seen → `Main`; + not seen → `Onboarding`. `SignedIn` with `Main` on the stack → remove `Login` / `Onboarding` entries above it, touch nothing else; without `Main` → `replaceTo(Main)`. `SignedIn → SignedOut` → a fresh `Main`: because the key is the same, the shell's state must be reset explicitly (a session epoch in the entry's content key or around the shell's saved state; builder's choice), never by wrapping the inner `NavDisplay` or its decorators in a `key(...)` on window size. The router logic should move out of `MainActivity` into a class that can be unit-tested with a table.

### D8. Finishing the action sets, never toggles

On `SignedIn` with a pending action younger than 30 minutes, the gate runs it once: `Open` adds the route to the stack it was headed for; `Like` / `Repost` / `Bookmark` / `Follow` first read the post's or profile's viewer state as the signed-in account and do nothing if already set. `toggleLike` / `toggleRepost` / `toggleBookmark` gain a target value, as `togglePin` and `toggleThreadMute` already have. When an action is resumed, `NewAccountOnboardingGate` does not push the welcome in that session.

### D9. The feed keeps its binding; nothing is re-keyed

Guests read Discover from `FeedKey.accountDid = "guest"`. A `FeedViewModel` already bound to that partition keeps the binding across sign-in until pull-to-refresh or until it is rebuilt, then binds to the account's partition. The guest partition is cleared on re-bind, on sign-out and at cold start. Alternative: re-key the guest rows to the DID in one transaction. Rejected: Discover returns `LAUNCH_INITIAL_REFRESH` whenever its pager is built, so the re-keyed rows would be replaced at once; and `cached_post` is keyed `(account_did, uri)` across all of an account's partitions, so adoption would overwrite rows Following also reads.

### D10. The guest content rule is explicit and lives at the mappers

A `viewerIsGuest` flag derived from `SessionState.SignedOut` is threaded to `toPostUiCore` and to each account mapper. It is never inferred from a null viewer DID or a missing `viewer` object, both of which are also true during `Loading`. The label is read from `author.labels` (posts) and the account's own labels (account rows).

### D11. Redirect completion stays in `LoginViewModel`

`MainActivity` adds `Login` to the outer stack before publishing a redirect when none is present, and the router keeps an existing `Login` while establishing `Main` as root. Alternative: an app-scoped completer independent of the login screen. Rejected for this change: it moves error display, analytics and the pending-flow state for the same outcome.

## Risks / Trade-offs

- [An overlay scene on the outer host is new; predictive back, the Custom Tab hand-off and the splash exit pass through it] → First task of child 8 is a device check of those three. Fallback: a pushed `Login` with rebuilt screens, which keeps navigation but not loaded content; the specs' "stays alive" requirement would then need amending before the stack lands.
- [A redirect after process death may not be delivered as D11 assumes; `onCreate` skips intent handling when there is saved state] → Device test with `am kill` during sign-in is an acceptance item of child 8.
- [Public AppView limits are per IP and unpublished] → `api_error` on the public client (D2); no client-side retry storm (existing backoff applies).
- [A missed account mapper shows a labelled account to guests] → child 3 ends with a grep-based check that no account-list mapper lacks the predicate, plus a bench fixture with a labelled author exercised by the `guest_browse` journey.
- [Play's user-generated-content policy expects reporting to be reachable] → For a guest it is one sign-in away. Fallback if review objects: a report link that opens the web form.
- [Touches the same redirect files as `nubecita-hhw9`] → Never concurrent; `hhw9` goes right after the flip and before child 8, or after the stack lands.
- [Thirteen PRs in one stack means a restack re-fires CI on everything above] → Batch review fixes; children 2–6 are behaviour-neutral for signed-in readers and can be reviewed first.

## Migration Plan

- One `gh stack`, merged atomically; nothing reaches `main` half-built. Children 1–6 change no visible behaviour; child 7 turns the feature on.
- No data migration. The `"guest"` partition is created on first use and is disposable.
- Rollback: revert the stack's merge commits. A guest partition left behind is ignored by the old code (no account has that DID) and is removed by the existing per-account eviction on the next sign-out, or stays harmlessly small.
- Release: not the priority-5 release used for the OAuth flip (`nubecita-fcpo`). Normal staged rollout; watch `api_error` for the public host and the guest funnel for two days before 100%.

## Resolved after review

- Hashtag pages show the sign-in prompt for a guest: the public AppView refuses `searchPosts` for a tag (403, probed 2026-12-16).
- The `Login` overlay is a centred dialog on medium and expanded windows and full screen on compact ones.
