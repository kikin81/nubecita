# Logged-out browsing: design

Date: 2026-12-16 · Status: approved by Francisco 2026-12-16 · Epic: `nubecita-pxvc`
OpenSpec change: `openspec/changes/archive/2026-12-17-add-logged-out-browsing/` (archived; requirements now in `openspec/specs/guest-browsing/` and `openspec/specs/sign-in-at-action/`) · Docs PR: `nubecita-ugu1`

## Intent

Someone who installs Nubecita without a Bluesky account, or whose session has
ended, sees a login wall and nothing else. The goal is that **anyone who opens
the app sees posts**, and is asked to sign in only at the moment they try to do
something that needs an account. Signing in must put them back exactly where
they were, with the thing they tapped done.

Why now (GA4, real devices, week of 2026-12-08):

- 94 weekly actives, down from 147 in early October; 24 installs against 27
  uninstalls.
- Only 32 of the 94 opened a feed.
- Sign-in itself is healthy (25 started, 21 finished, no completion failures),
  so the loss is before sign-in, not in it.
- Every one of the week's 9 session clears was the 14-day public-client expiry.
  That half of the problem is the OAuth flip (§13), planned alongside.

## Goals

- A person with no session lands on the public Discover feed and can read
  feeds, threads, profiles, people search, trends, suggested feeds and starter
  packs.
- Notifications, Chats and the "You" tab show a clean sign-in prompt in place;
  the tab bar never changes shape.
- Like, repost, bookmark, follow, reply, quote and compose start sign-in. After
  it the reader is on the same screen, at the same scroll position, and the
  action is done (reply / quote / compose open the composer).
- A session that expires drops the reader into browsing with a "sign in again"
  prompt, not onto a wall.
- A link to a public post or profile opens for someone with no account.
- No cost on the signed-in cold start, and no change in what a signed-in
  reader sees.

## Non-goals

- Post search, the trending video feed and a profile's Likes tab for guests:
  the public AppView refuses all three without a session (§2).
- A multi-feed pager for guests. Guests get Discover; other feeds open from
  Search, a profile's Feeds tab or a link.
- Settings for guests (theme follows the system until they sign in).
- Writing anything without an account.
- Changes to widgets, Wear or AppFunctions; each already has a signed-out
  state.
- Generating baseline profiles in CI from a guest session (the spike's tooling
  payoff). Follow-up ticket, after the epic.
- Registering as a handler for more `bsky.app` URLs (`nubecita-kf6k`). This
  epic makes that one worth doing; it stays separate.

## Anti-goals (a failure even if it works)

- Showing a guest the posts or profile of an account labelled
  `!no-unauthenticated`. Those people asked not to be shown to logged-out
  readers.
- A signed-in reader's requests going to the public client, for example during
  the moment the session is still loading at cold start. They would see
  un-personalised feeds and no like state.
- Losing the navigation stack, the open thread or the scroll position at
  sign-in.
- A private screen (a chat, notifications) still visible after sign-out or
  expiry.
- A resumed action that toggles instead of sets: un-liking a post the account
  had already liked, or creating a second like or follow record.
- Polling loops that fail every minute because nobody is signed in.

## Decisions made with Francisco

1. **Scope and priority:** logged-out browsing is the next epic, with the OAuth
   flip (`nubecita-xg9g`) landed alongside. New AT Protocol features wait.
2. **First launch:** the intro screen stays and gains a "Browse first" exit.
   (Going straight into Discover was offered and declined.)
3. **After sign-in the app finishes the action:** like, bookmark, follow and
   repost are applied; reply, quote and compose open the composer.
4. **The flip's adoption gate counts signed-in users**, not all active users
   (§13).
5. **Coverage asked for:** the public read surface through the anonymous
   client; sign-in that returns to the exact state; the flip plan; an SDK check
   for post-editing fields (§14).

6. **The sign-in overlay** is a centred dialog on medium and expanded windows
   (the adaptive dialog look: scrim and card) and full screen on compact
   phones.
7. **Hashtag pages:** if the public AppView refuses hashtag lookup, guests see
   the sign-in prompt in place, never an error. It does refuse (§2).
8. **The redirect test after process death** (`am kill` while the browser is
   open) runs on the Pixel 11 Pro; Francisco is told when child 8 is ready for
   it. Child 8 and `nubecita-hhw9` never run at the same time.

Everything else below is my call unless it says otherwise; the list at the end
collects those calls. Francisco approved all fourteen on 2026-12-16.

## Approaches

**A. Guest mode inside the real shell (chosen).** A signed-out reader gets the
same `MainShell`, tabs and screens. Read repositories ask one seam for a
client and get the signed-in one or the public one. Sign-in is drawn over the
shell while the shell stays composed, and removed on success, so every screen
underneath is still there with its data.
Costs: touches each read repository, the feed cache key, the router and the
outer navigation host.

**B. A separate guest shell.** One small Discover screen plus thread and
profile, with its own repositories, replaced by the real shell at sign-in.
Cheapest to build and isolated from the signed-in path, but sign-in swaps
shells, so the reader loses their place. That contradicts decision 5 and
duplicates three screens.

**C. A synthetic "guest account".** Treat signed-out as `SignedIn` with a fake
DID so nothing downstream changes. Rejected: every write path, the push
registration, DM polling and the widgets key off `SignedIn` and would have to
learn that this one is fake. The failure mode is a guest reaching an
authenticated call.

A is the only one that satisfies "return to the exact state", so it was not put
to a vote.

## How it works today

- `MainActivity` routes on `SessionStateProvider.state`: `SignedOut` →
  `navigator.replaceTo(Login or Onboarding)`, `SignedIn` →
  `navigator.replaceTo(Main)`. `replaceTo` clears the outer stack, so `Main`
  and everything in it is destroyed at sign-out and rebuilt at sign-in
  (`MainActivity.kt:302-337`, `DefaultNavigator.kt:41-53`).
- Every read repository calls `XrpcClientProvider.authenticated()`, which
  throws `NoSessionException` unless the state is `SignedIn`
  (`DefaultXrpcClientProvider.kt:59-74`).
- A public client already exists: `@AnonymousXrpcClient`, an `XrpcClient` on
  `https://public.api.bsky.app` sharing the app's `HttpClient`
  (`core/actors/.../internal/AnonymousXrpcModule.kt`). Its only user is the
  login screen's handle typeahead.
- The feed cache is partitioned by account: `FeedKey(accountDid, feedType,
  feedUri)`, and `FeedViewModel` builds its key from the signed-in DID, so with
  no DID the feed never loads (`FeedViewModel.kt:157-161`).
- The OAuth redirect is finished by `LoginViewModel`, which collects
  `OAuthRedirectBroker.redirects`; a redirect is only consumed while a `Login`
  entry is on the outer stack (`LoginViewModel.kt:97-130`).
- Deep links are buffered in `DeepLinkRouter` until `MainShell` is composed,
  which today means until sign-in.
- Moderation preferences reset to `ModerationPrefs.DEFAULT` on `SignedOut`
  (adult content off, porn hidden, sexual and graphic media behind a warning).
  That is already the right default for a guest.
- Screens outside the shell (media viewer, video player, paywall) are pushed
  over `Main` on the outer stack. The outer `NavDisplay` has no scene strategy,
  so the shell leaves composition while one is on top, and its ViewModel
  decorator clears every store when it does (`MainShell.kt:517-526`,
  `docs/adaptive-layouts.md` § "Entry state retention"). Saved state survives
  (tab stacks, scroll indices); ViewModels are rebuilt. A signed-in reader does
  not notice because every screen rebuilds from a Room cache. A guest has no
  such cache for threads or profiles.
- `PostView.toPostUiCore(viewerDid)` in `:core:feed-mapping` is the one mapper
  every post passes through. `applyModeration` is called from six of the list
  mappers but not from bookmarks, single-post lookup, trending video,
  notifications or Explore, and it looks at the post's labels, not the
  author's.

## Design

### 1. One seam for reads

```kotlin
interface XrpcClientProvider {
    /** Unchanged. Throws NoSessionException unless SignedIn. */
    suspend fun authenticated(): XrpcClient

    /**
     * For reads that the public AppView serves without a session.
     * SignedIn  -> the same client as authenticated().
     * SignedOut -> the public AppView client.
     * Loading   -> suspends until the state is one of the two above.
     */
    suspend fun reader(): XrpcClient
}
```

- The public client and its qualifier move from `:core:actors` into
  `:core:auth` so the provider can hold it. `PublicActorSearch` keeps using it.
- The public client gets the same `XrpcFailureReporter` error listener as the
  authenticated one, so `api_error` covers guests.
- Suspending on `Loading` is what prevents the "signed-in reader on the public
  client" anti-goal. It must be covered by a test that calls `reader()` while
  the state is `Loading` and then flips it each way.
- Writes, and reads that are personal, keep `authenticated()`. A guest
  reaching one of those is a bug in the gate (§6, §7), not something to handle
  per call.

### 2. What the public AppView serves

Probed against `public.api.bsky.app` on 2026-12-16 with no credentials.

| Works without a session | Refused |
|---|---|
| `getFeed` (Discover, and generators that do not need a viewer), `getFeedGenerator(s)`, `getActorFeeds`, `getSuggestedFeeds`, `getPopularFeedGenerators` | `getTimeline` (401) |
| `getPostThread`, `getPostThreadV2`, `getPostThreadOtherV2`, `getPosts`, `getLikes`, `getQuotes` | `searchPosts` (403), `searchPostsV2` (501) |
| `getProfile(s)`, `getAuthorFeed`, `getFollowers`, `getFollows` | `getFeed` for the trending video feed `thevids` (401 `AuthRequired`) |
| `searchActors`, `searchActorsTypeahead`, `resolveHandle` | `getActorLikes` |
| `getTrends`, `getTrendingTopics`, `getSuggestedUsersForExplore` | `getSuggestedOnboardingUsers` (422) |
| `getSuggestedStarterPacks`, `searchStarterPacks`, `searchStarterPacksV2` | `getPreferences`, notifications, chat, every write |

`getStarterPack` and `getList` answered "not found" rather than "auth
required" for a made-up URI; confirm with a real one while building.
`api.bsky.app`, the AppView's non-CDN host, answered unauthenticated
`searchPosts` with 200 on 2026-12-16. It is not the documented public host and
this design does not use it.
Responses are cached for 30 seconds (`cache-control: public, max-age=30`), so
a guest's pull-to-refresh inside that window can return the same page. Guest
responses carry no `viewer` object.

A generator can refuse an unsigned viewer (`thevids` does). That maps to the
existing `FeedError.Unauthenticated`, which for a guest renders as the sign-in
prompt (§5), trigger `feed_auth_required`.

### 3. Screens

| Surface | Guest | Notes |
|---|---|---|
| Feed tab | Discover only | No Following, no pinned feeds. The pager does not read `saved_feeds` while signed out: that table is not keyed by account and can still hold the last account's pins. |
| Other feed generators | Readable | Opened from Search, a profile or a link. Pin / save starts sign-in. |
| Thread | Readable | Ordered thread and "other replies" both work. |
| Profile (someone's) | Posts, Replies, Media, Feeds, followers / following | Likes tab is the account's own only. |
| Search | People, Feeds, Starter packs, Trends, Explore, typeahead | **Posts tab shows the sign-in prompt** (trigger `search_posts`). Recent searches stay device-local as today. |
| Media viewer, starter pack | Readable | |
| Hashtag | Sign-in prompt in place | Hashtag pages are post search (`searchPosts` with the tag), which the public AppView refuses (403). Tapping a hashtag opens the page with the prompt (trigger `hashtag`), never an error. |
| Videos (trending) | Sign-in prompt | The feed requires a viewer. |
| Notifications, Chats, You | Sign-in prompt in place | §5 |
| Composer, bookmarks, drafts, settings, edit profile, manage feeds, report, block, mute | Start sign-in | §6, §7 |

### 4. Content rules for guests

- **`!no-unauthenticated`.** 7 of the 50 posts on public Discover had this
  label when probed. It arrives on `author.labels`, never on the post's own
  labels, so the existing moderation projection does not see it. For a guest:
  - **Posts.** A post by such an author is dropped from every list of posts
    (feeds, author feeds, thread replies, quotes lists, Explore previews).
    When it is the focused post of a thread the screen shows the sign-in
    prompt with copy saying the account asks to be shown only to signed-in
    people (trigger `author_signed_in_only`). Quoted inside another post it
    renders as the existing unavailable-post placeholder.
  - **Accounts.** Such an account is dropped from every list of accounts:
    people search and typeahead, followers and following, likes lists,
    suggested accounts, starter-pack members. Opening its profile shows the
    same prompt. This matches what Bluesky's own moderation rules do with the
    label (it hides the account in profile lists as well as content).
  - The post rule goes in `toPostUiCore`, the one mapper every post passes
    through; the account rule goes in each account mapper (about ten).
  - Both take an explicit "viewer is a guest" flag derived from
    `SessionState.SignedOut`. Never infer it from a null viewer DID or a
    missing `viewer` object: both are also true while the session is loading.
- **Moderation.** `ModerationPrefs.DEFAULT` already applies when signed out.
  No new setting.
- **Reporting.** `createReport` needs a session, so Report starts sign-in like
  any other action.

### 5. Gated screens: which routes a guest may open

Default-deny. A route key is guest-accessible only if it says so:

```kotlin
// :core:common:navigation
interface GuestAccessible {
    val guestAccessible: Boolean get() = true
}
```

Implemented by `Feed`, `Search`, `PostDetailRoute`, the feed-generator route,
profile connections, hashtag, starter pack, media viewer, the Search
sub-routes, and `Profile` with `guestAccessible = handle != null` (the "You"
tab is `Profile(handle = null)`). A route nobody classified is treated as
private, so a forgotten new screen shows a guest the prompt instead of a broken
page.

Two places read it:

1. **In place.** Where the shell builds its entries (`MainShellNavState`, the
   same spot that re-keys sub-routes), a private entry's content is wrapped:
   while the state is `SignedOut` it renders a shared `SignInPrompt` and the
   real content, and so its ViewModel, is never composed. This covers the
   three private tab roots and any private entry restored from saved state.
   When the state becomes `SignedIn` the same entry composes its real content,
   with no navigation. (It cannot be a nav-entry decorator: `NavEntry.key` is
   private in navigation3 1.2.2, so a decorator cannot see the route.)
2. **On push.** §6.

`SignInPrompt` is a `:designsystem` component: icon, title, one line of body,
"Sign in" and "Create account". Copy per place (notifications, chats, you,
post search, videos, signed-in-only author). New strings ship with es-419 and
pt-BR in the same commit. It gets screenshot tests.

Guests also need a standing way in: the Feed top bar shows a "Sign in" action
where the account avatar would be.

### 6. Starting sign-in from an action

One pending action, held by a small saveable state holder hosted in
`MainNavigation`, above both `NavDisplay`s, because the media viewer and video
player are outer screens and start sign-in too:

```kotlin
@Serializable
sealed interface PendingAction {
    data object None : PendingAction                       // a plain "Sign in" tap
    data class Open(val route: NavKey) : PendingAction     // composer, report, bookmarks…
    data class Like(val uri: String, val cid: String) : PendingAction
    data class Repost(val uri: String, val cid: String) : PendingAction
    data class Bookmark(val uri: String, val cid: String) : PendingAction
    data class Follow(val did: String) : PendingAction
}
```

`LocalSignInGate.current.request(action, trigger)` stores it and adds `Login`
to the **outer** stack, where it is drawn as an overlay (§7). Callers:

- **Post actions (8 surfaces at once).** `DefaultPostInteractionHandler` gains
  the session state. When signed out, like / repost / bookmark and the
  account-only overflow actions emit a new `InteractionEffect.RequireSignIn(
  action)` instead of touching the cache. `rememberPostInteractions` already
  collects that channel for all eight surfaces and forwards it to the gate. It
  sits beside `NavigateToComposer`.
- **Pushes.** `MainShellNavState.add` and the outer `Navigator.goTo` both
  consult a guard that the gate installs. A push of a non-guest-accessible key
  while signed out becomes `request(Open(key))` and nothing is pushed. This
  catches all fifteen-odd `ComposerRoute(...)` call sites (inner and outer),
  Ctrl+N, share-to-compose and any deep link to a private route, with no
  per-site change. Switching tabs is never blocked. `Open` remembers which
  stack the route was headed for.
- **Follow and the remaining writes.** These live in ViewModels (`FollowToggle`
  users, `ProfileViewModel`, `PostDetailViewModel`, profile connections, feed
  pin, mute / block). Each emits a `RequireSignIn` `UiEffect` that its screen
  forwards to the gate, the same way navigation effects already work. No event
  bus, and ViewModels still never see navigation state.

### 7. Coming back

- **The shell stays alive under sign-in.** `Login` is drawn by an overlay scene
  on the outer `NavDisplay` (the same `OverlayScene` mechanism the adaptive
  dialog uses on the inner one): the entry beneath stays composed, so its
  ViewModels, loaded lists and scroll positions are untouched. Full screen on
  compact windows; a centred dialog (scrim and card, as the adaptive dialog
  looks) on medium and expanded ones. Note the inner adaptive dialog switches
  at 840dp; this one switches at 600dp, as decided. Only `Login` reached
  through the gate is an overlay; the media viewer, video player and paywall
  keep today's behaviour.
- **Router.** `SignedIn` while `Main` is already in the outer stack removes the
  `Login` (or `Onboarding`) entry above it and leaves everything else
  untouched. Only when `Main` is absent does it `replaceTo(Main)`. This also
  removes today's side effect where any re-emission collapses `[Main, X]` to
  `[Main]`.
- **Screens refresh in place.** A thread, profile or search list that is open
  when the state becomes `SignedIn` re-fetches as the signed-in account and
  swaps the result in without blanking, so like and follow state appear.
- **Finishing the action.** When the state becomes `SignedIn` with a pending
  action, the gate runs it once and clears it:
  - `Open(route)` → added to the stack it was headed for.
  - `Like` / `Repost` / `Bookmark` / `Follow` → **set, never toggle.** The
    runner first reads the post's or profile's viewer state as the signed-in
    account and does nothing if it is already set. The cache's
    `toggleLike(uri, cid)` family already works from URI and CID; it gains a
    target value the way `togglePin` and `toggleThreadMute` have one. Failures
    surface through the existing interaction snackbar.
  The action is dropped, not run, if `Login` is dismissed while still signed
  out, or if it is more than 30 minutes old.
- **The feed keeps its place.** A guest reads Discover from a `"guest"` cache
  partition (`FeedKey.accountDid = "guest"`, a value that can never be a DID).
  A feed page that is already open when the reader signs in **keeps that
  binding** until they pull to refresh or the screen is rebuilt; then it
  re-binds to the account's own partition and loads the personalised feed.
  The Feed tab stays on Discover for that session while Following and the
  pinned feeds appear beside it. The like they just made shows on the row
  through the interaction cache. Nothing is re-keyed in Room: Discover
  refreshes from the top whenever its pager is rebuilt and stores no scroll
  anchor, so moving rows between partitions would be undone at once. The guest
  partition is cleared on re-bind, on sign-out and at cold start.
- **A new account signing up from a guest action.** The new-account welcome is
  pushed when the profile loads with no follows, which would land on top of
  the screen the reader was promised. The tapped action wins: when sign-in
  resumes an action, the welcome is not pushed in that session and is
  evaluated again at the next cold start. A resumed follow that leaves the
  account following someone marks the welcome done, as any follow does today.
- **Process death in the browser.** Creating an account can take minutes, and
  the app may be killed meanwhile. On relaunch the app is a guest on `Main`
  and no `LoginViewModel` exists to finish the redirect. So `MainActivity`
  adds `Login` before publishing an OAuth redirect when none is on the stack,
  and the router keeps a `Login` entry that is already present when it
  establishes `Main` as the root. The pending action and the tab stacks come
  back from saved state; ViewModels are rebuilt, so screens re-fetch and the
  feed opens at the top. That is the accepted worst case. `onNewIntent`
  already handles a redirect unconditionally; only the `onCreate` path is
  skipped when there is saved state, and that path needs the device test in
  §12.
- **The notification-permission prompt** that follows a successful sign-in
  still fires exactly once, whichever path completed it.

### 8. First launch, sign-out and expiry

- **First launch** (`SignedOut`, intro not seen): the intro screen, unchanged
  except for its exits. "Browse first" and "Skip" mark it seen and go to
  `Main`. "Sign in" marks it seen and lands on `[Main, Login]`, so Back from
  the login screen is browsing, not leaving the app.
- **Later launches while signed out:** straight to `Main`.
- **Sign-out and expiry:** the reader lands on a **fresh** `Main` as a guest.
  The previous shell state must really be discarded; replacing `Main` with
  `Main` keeps the same entry key and would keep the old chat screen alive.
  After an expiry (not a deliberate sign-out) a one-time "Your session ended.
  Sign in again" prompt offers the login screen.
- Guest → signed-in keeps the shell; signed-in → guest resets it. The two are
  deliberately asymmetric.

### 9. Things that assumed a session

- `NotificationsPollingObserver` polls every 60 seconds with no session check,
  and `AppLifecycleObserver` refreshes muted actors on every foreground. Both
  fail quietly today because a signed-out person is rarely in the app. Both
  get a `SignedIn` gate.
- `ThreadSnapshotStore` and `RoomProfileCache` already skip when there is no
  DID. They stay that way for guests; only the feed needs a guest partition.
- `FeedHostViewModel` and `FeedViewModel` default to Following. For a guest
  the only binding is Discover.

### 10. Analytics

Read `docs/analytics.md` first; the catalogue has 39 of 50 event-scoped slots
in use, so reuse names.

- A user property for session state so every existing event splits by it.
- `sign_in_prompt` with the existing `trigger` and `source_surface` params.
  Triggers: `like`, `repost`, `bookmark`, `follow`, `reply`, `quote`,
  `compose`, `tab_notifications`, `tab_chats`, `tab_profile`, `search_posts`,
  `videos`, `hashtag`, `feed_auth_required`, `author_signed_in_only`,
  `session_ended`,
  `top_bar`, `other`.
- `login_redirect_launched` and `login` carry the same `trigger`, so the
  prompt → launched → returned → login funnel reads per trigger.
- The weekly health report gains a guest section.

Success, read four weeks after release on real devices: the share of weekly
actives who open a feed (34% now); installs that open a feed the same day; and
guest → sign-in conversion by trigger.

### 11. Bench build

`--es scenario guest` starts the bench build signed out, and the fake auth
repository's sign-in flips it to signed in, so the whole round trip runs
offline. The bench mock engine matches on path, so it already answers the
public host from the same fixtures.

### 12. Verification

- Unit: `reader()` in all three states; the router table; the push guard; the
  default-deny rule; set-not-toggle for each resumed action; the
  `!no-unauthenticated` rule for every post and account mapper, including
  that it does not fire while the session is loading; the feed binding staying
  put across sign-in and re-binding on refresh.
- Screenshots: `SignInPrompt` variants, the three gated tabs, the guest Feed
  top bar, the intro screen's final page.
- Journeys (new): `guest_browse` and `guest_sign_in_return`. Re-run
  `tab_state_retention`, `pane_boundary_state_retention` and
  `search_second_pane`, since the shell and its entry decorators change.
- Device, production build, real account: sign in from a like on a thread and
  from the feed, and confirm the screen beneath never reloads from empty; sign
  in from the media viewer; create a new account from a like and confirm the
  welcome does not cover the thread; kill the app (`am kill`) while the browser is open, then
  finish sign-in; sign out and confirm no private screen survives; open a
  `bsky.app` post link with no session.
- Sign-in is also run once against the confidential test client, because §7
  changes how the redirect is delivered (§13).

### 13. The OAuth flip (`nubecita-xg9g`)

Status of each gate on 2026-12-16:

| Gate | Status |
|---|---|
| 95% of 7-day **signed-in** users on a backend build (1.388+) | About 91–94% (30 of 32–33) for Dec 9–15. Counting all actives it is about 67%, because roughly 30 people on older builds are signed out. Decision 4 changes the wording in the spec and runbook; do that first. |
| 14 days since that build reached full rollout | 1.391.1 went to 100% on 2026-12-03 UTC, so from 2026-12-17. |
| A priority-5 release is live | **Not yet.** The last three promotions used 3, 2 and 2. |
| Rehearsal session still valid after day 15 (due 2026-12-11) | Not recorded in the runbook. Needs the Pixel 11 Pro rehearsal build. |
| Rehearsal outcome 5 on a second client; outcome 6 on a disposable session | Open. |
| Replay-safe refresh live | Working: 5 refreshes were answered from the replay store this week. Confirm the switch and the alert. |
| App Check sign-in pass rate reviewed | Open. |
| Share of `issuer_kind = other` reviewed | One user, 11% of path-reporting refreshes. |

Order:

1. Reword the adoption gate (spec + runbook).
2. Promote a build that carries the refresh hold-back (SDK 10.7.0, in 1.396.6
   and later) to production at priority 5. Not while a Play review is pending.
   This must not be the release that introduces guest mode: a forced update
   should carry as little new behaviour as possible.
3. Close the rehearsal items and the two reviews while that release spreads.
4. Seven days after it reaches 100%, re-measure. Flip when signed-in adoption
   is at or above 95% and every line is true, on a day with an hour to watch
   and nothing else shipping for 24 hours. With a promotion this week the
   earliest realistic date is the week of 2026-12-28.

How it meets this epic:

- The read-side children do not touch auth and can be built at any time.
- Child 8, which changes redirect delivery (§7), and `nubecita-hhw9` (post-flip
  cleanup of the custom scheme) both edit `MainActivity`'s redirect handling
  and `OAuthRedirectIntent`. Do `hhw9` right after the flip and before that
  child, or right after the stack lands; never at the same time.
- If the stack is ready before the flip, it can ship first. Debug builds use
  the permanently confidential test client, so sign-in can be checked against
  a confidential client either way.
- After the flip, guest mode also softens what an out-of-date build
  experiences on its next update: a person who cannot refresh lands in
  browsing, not on a wall.

### 14. Post-editing fields in the SDK (checked, not part of the epic)

Bluesky's edit beta adds `editedAt` to `app.bsky.feed.defs#postView` and to
the embedded record view, plus `app.bsky.feed.getPostVersions`.
`atproto-kotlin` 10.7.0 (the pinned version) and 10.8.0 (released today) both
ship the `getPostVersions` request and response types, but **neither has
`editedAt`** on `PostView`: their copy of `app.bsky.feed.defs` predates the
field. Two follow-up tickets: refresh those two lexicons in the SDK, then
render an "Edited" label and the version history.

## The stack

One `gh stack`, one release. Each row is a bd child and a PR; lower rows build
on the ones above.

| # | Child | What it changes |
|---|---|---|
| 1 (`pxvc.1`) | `refactor(auth)`: the `reader()` seam | §1. No behaviour change for signed-in readers. |
| 2 (`pxvc.2`) | `feat(moderation)`: hide signed-in-only authors' posts from guests | §4, posts. |
| 3 (`pxvc.3`) | `feat(actors)`: hide signed-in-only accounts from guests | §4, accounts. |
| 4 (`pxvc.4`) | `feat(feed)`: guest Discover | Guest partition, Discover-only pager, feed reads through `reader()`. |
| 5 (`pxvc.5`) | `feat(posts)`: threads, profiles, post lookups, starter packs through `reader()` | §3. |
| 6 (`pxvc.6`) | `feat(search)`: Search and Explore for guests | Posts-tab and Videos prompts. |
| 7 (`pxvc.7`) | `feat(shell)`: guests land in the shell | `GuestAccessible`, the in-place prompt, `SignInPrompt`, router and intro exits, sign-out reset, observer gates. From here the feature is visible. |
| 8 (`pxvc.8`) | `feat(auth)`: sign in over the shell and come back | The gate, `PendingAction`, the `Login` overlay scene, both push guards, router pop, process-death path. |
| 9 (`pxvc.9`) | `feat(post-interactions)`: finish the tapped action | Handler effect, set-not-toggle runner, the welcome rule. |
| 10 (`pxvc.10`) | `feat(actors)`: follow and the remaining writes start sign-in | §6, third bullet. |
| 11 (`pxvc.11`) | `feat(feed)`: open screens refresh in place and the feed keeps its place | §7, "refresh in place" and "the feed keeps its place". |
| 12 (`pxvc.12`) | `feat(analytics)`: guest funnel | §10. |
| 13 (`pxvc.13`) | `test(journeys)`: bench scenario, journeys, device pass | §11, §12. Full gate runs here. |

## Left to the builder

- Whether the router logic moves out of `MainActivity` into a testable class.
- The exact name and home of the sign-in gate and the pending-action runner.
- How the shell is reset on sign-out (a session counter in the entry key, or a
  `key(...)` around the shell's state), as long as the old state is gone.
- Copy for the prompts, subject to the translation rule.

## Calls I made (check these while reading)

1. Guests get Discover only on the Feed tab.
2. Private tabs stay in the bar and show a prompt; the bar never changes.
3. Routes are private unless they declare themselves guest-accessible.
4. `!no-unauthenticated` authors are hidden from guests everywhere.
5. No Settings for guests in this epic.
6. "Skip" on the intro behaves like "Browse first".
7. Sign-out and expiry reset the shell; sign-in does not.
8. A resumed action is dropped after 30 minutes or if login is dismissed.
9. The login screen stays the thing that finishes a redirect; `MainActivity`
   pushes it when needed. (A process-wide completer was the alternative; it
   moves more code for the same result.)
10. The priority-5 release for the flip is not the guest-mode release.
11. Sign-in is an overlay that keeps the screen beneath alive, rather than a
    pushed screen that rebuilds it.
12. The open Discover list stays as it is across sign-in until the reader
    refreshes; nothing is moved between cache partitions.
13. The `!no-unauthenticated` rule covers account rows as well as posts. This
    roughly doubles that piece of work.
14. When sign-in resumes an action, the new-account welcome waits for the next
    launch.

## Risks

- **An overlay scene on the outer `NavDisplay` is new.** The inner one has had
  one since the adaptive dialog work; the outer host has no scene strategy
  today. Predictive back, the Custom Tab hand-off and the splash exit all pass
  through it. If it cannot be made solid, the fallback is a pushed `Login`
  with rebuilt screens, which keeps navigation but not loaded lists.
- **A redirect delivered after process death** may not reach the app the way
  §7 assumes. It is the first thing to test on a device in child 8. Four of 17
  devices on 1.391.1 opened the sign-in page and never came back; this path is
  one candidate explanation and has not been ruled in or out.
- **Public AppView limits** are per IP and not published. Guests behind one
  carrier NAT share a budget. `api_error` on the public client (§1) is how we
  would see it.
- **Play's user-generated-content policy** expects reporting to be reachable.
  For guests it is one sign-in away. If review objects, the fallback is a
  report link that opens the web form.
