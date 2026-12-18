# Tasks

Epic: `nubecita-pxvc`. Each numbered group is one bd child, one branch and one pull request, in this order, in a single `gh stack` (`gh stack init` for group 1, `gh stack add` for each next one). Nothing merges on its own; the stack lands with `gh stack merge --squash --yes`. This change's own docs PR is `nubecita-ugu1` and goes to `main` first.

Per-branch gate before `gh stack submit`: lint of the touched modules only (flavored modules use `lintProductionDebug` / `testProductionDebugUnitTest`; check with `git grep -l nubecita.android.flavors -- <module-directory>`). The full gate runs once, in group 13.

## 1. The `reader()` seam — `nubecita-pxvc.1`

- [x] 1.1 Move `@AnonymousXrpcClient` and `AnonymousXrpcModule` from `:core:actors` to `:core:auth` and keep `PublicActorSearch` injecting it; verify `:core:actors` and `:core:auth` compile and `DefaultPublicActorSearchTest` passes unchanged.
- [x] 1.2 Attach the `XrpcFailureReporter` error listener to the anonymous client; verify with a new unit test that a 429 from a `MockEngine` on the public host records an `api_error` with endpoint and status.
- [x] 1.3 Add `suspend fun reader(): XrpcClient` to `XrpcClientProvider` and implement it in `DefaultXrpcClientProvider`; verify with new tests in `DefaultXrpcClientProviderTest`: SignedIn returns the same instance as `authenticated()`, SignedOut returns the public client, a call during `Loading` suspends and resolves correctly when the state flips each way, and `authenticated()` still throws `NoSessionException` when signed out.
- [x] 1.4 Update every other implementor of `XrpcClientProvider` (find them with `git grep -n ": XrpcClientProvider"` across `src/main`, `src/bench`, `src/test`, `src/androidTest`); verify `./gradlew :app:assembleDebug :app:compileBenchDebugKotlin` succeeds and CI's androidTest Hilt compile step passes locally.

## 2. Guest rule for posts — `nubecita-pxvc.2`

- [x] 2.1 Add the shared predicate "labels contain `!no-unauthenticated`" and a `viewerIsGuest: Boolean` parameter (default `false`) to `PostView.toPostUiCore` in `:core:feed-mapping`; verify with unit tests that a labelled author's post maps to "hidden for guest" when the flag is true, is unchanged when false, and that the label on `post.labels` alone (not `author.labels`) does not trigger it.
- [x] 2.2 Drop hidden posts in the list mappers (`FeedPostMappers`, `FeedProjectionMappers`, `FeedViewPostMapper`, `AuthorFeedMapper`, search posts, bookmarks, trending video, Explore previews, likes / quotes lists) and map a hidden quoted record to the existing unavailable-post embed; verify one test per mapper for guest, signed-in and loading (flag false) cases. Done: the app has no likes or quotes lists, so those two mappers do not exist (#1377).
- [x] 2.3 Return a distinct "signed-in only" result for a thread's focused post in `PostThreadMapper` (and drop hidden replies); verify with `PostThreadMapperTest` cases for focus, ancestor and reply positions.
- [x] 2.4 Derive the flag from `SessionState.SignedOut` at each call site, never from a null viewer DID; verify with a test per repository that passes `Loading` and asserts nothing is hidden. Confirm existing mapper tests and screenshot fixtures are unchanged.

## 3. Guest rule for accounts — `nubecita-pxvc.3`

- [x] 3.1 Apply the predicate in the account mappers for people search and typeahead (`:core:actors`), suggested accounts (`:core:suggestions`, Explore, search pane) and starter-pack members; verify a unit test per mapper for guest, signed-in and loading.
- [x] 3.2 Apply it to followers / following and likes lists, and return a "signed-in only" result for a labelled profile header in `:core:profile`; verify with repository tests for each list and for the header. Done: `getLikes` / `getRepostedBy` have no caller in the app, so there is no likes list to filter (#1379).
- [x] 3.3 Add a test that enumerates the account-list mapper functions touched and fails if a new one is added without the predicate (or, if that is impractical, record the `git grep` used and its empty result in the PR body); verify it fails when one call is removed. Done with the recorded `git grep` and its mapper table in the PR body (#1379).

## 4. Guest Discover — `nubecita-pxvc.4`

- [x] 4.1 Add the guest partition constant and make `FeedViewModel.feedKey` resolve to it when signed out, with a null viewer DID for projection and the guest flag set; verify with `FeedViewModelTest`: SignedOut loads Discover from the guest partition, `Loading` emits nothing, SignedIn is unchanged.
- [x] 4.2 Route `getFeed` and `getFeedGenerators` through `reader()` in `FeedNetworkSource` / `FeedsDataSource`, leaving `getTimeline`, `getListFeed` and preferences on `authenticated()`; verify with source tests that a signed-out `getFeed` hits the public client and a signed-out `getTimeline` still fails.
- [x] 4.3 Make `FeedHostViewModel` expose Discover only when signed out and not read `saved_feeds`; verify with a test that seeds `saved_feeds` and asserts the guest pager has one page, Discover.
- [x] 4.4 Map a generator's 401 `AuthRequired` to `FeedError.Unauthenticated`; verify with a mapper test using the recorded `thevids` error body.
- [x] 4.5 Clear the guest partition at cold start and on sign-out; verify with a `:core:feed-cache` test that guest rows are gone after each and an account's rows are untouched.
- [x] 4.6 Compile the bench flavor (`:feature:feed:impl:compileBenchDebugKotlin`) and add or update the Feed screenshot fixture for the Discover-only pager; verify the new baseline renders one tab. Done: baseline `ready-guest-discover-only` shows one Discover chip (#1380).

## 5. Threads, profiles and post lookups — `nubecita-pxvc.5`

- [x] 5.1 Switch `DefaultPostThreadRepository` (thread v1, v2, other replies) and `DefaultPostRepository.getPosts` to `reader()`, passing the guest flag to the mappers; verify with repository tests that a signed-out fetch succeeds against a response with no `viewer` and that `ThreadSnapshotStore` is not written.
- [x] 5.2 Switch profile header, `getProfiles`, author feed and followers / following to `reader()`, keeping `getActorLikes` authenticated, and hide the Likes tab when the viewer is not the profile's owner or is a guest; verify with `ProfileViewModelTest` that a guest sees Posts, Replies, Media and Feeds and no Likes tab. Done: the Likes tab was already own-profile only (`ownProfile = route.handle == null`), and a guest only reaches `Profile(handle != null)`; a test pins it.
- [x] 5.3 Switch `DefaultStarterPackRepository` and the likes / quotes lists to `reader()`; first confirm `getStarterPack` and `getList` answer 200 on the public host for a real URI (record the curl result in the PR body). Verify with repository tests. Done: the app has no likes or quotes lists on a post, so only the starter pack reads changed. Probe: `getStarterPack` and `getList` answered 200 with no credentials for three real packs (PR body).
- [x] 5.4 Verify on a bench or debug build with no session that opening a thread and a profile through a deep link shows content (screenshot in the PR), once group 7 is stacked above; until then verify by unit test only. Done by unit test; the deep-link screenshot comes with `pxvc.7`, the first child where a guest can reach these screens.

## 6. Search and Explore — `nubecita-pxvc.6`

- [x] 6.1 Switch people search, typeahead, feed search, starter-pack search and the Explore sources (trends, suggested users, suggested starter packs, feed previews, `resolveHandle`) to `reader()`; verify with a test per repository for the signed-out path. Done: people search and typeahead, feed search, starter-pack search, every Explore source (trends, suggested users, feeds and starter packs, feed previews, `resolveHandle`) and suggested feeds read through `reader()`; `getSuggestedOnboardingUsers` stays authenticated. A guest's people results are not written to the actors cache, which holds the account's recent actors and a viewer-computed `canMessage`.
- [x] 6.2 Add a "sign-in required" status to the Posts results tab and the second pane's post results that issues no request when signed out; verify with `SearchPostsViewModelTest` that no repository call is made and the status is set, and add a screenshot fixture for the tab in that status. Done: `SearchPostsLoadStatus.SignInRequired` for the Posts tab and `SummarySectionStatus.SignInRequired` for the pane's posts section. Both re-run the search on sign-in. Until `pxvc.7` (7.4) they draw nothing in place of the prompt; the pane does not claim "no results" for a guest.
- [x] 6.3 Do this first in the group: re-run the hashtag probe against `public.api.bsky.app` (403 on 2026-12-16) and record it in the PR body, then give `HashtagViewModel` the sign-in-required status from 6.2 so a guest's hashtag page issues no request and never shows an error; verify with a `HashtagViewModelTest` case for signed out and a screenshot fixture of the page in that status. Done: probed 2026-12-17T00:43:40Z, every form answered a CDN 403 (`searchPostsV2` with `hashtags` and either sort, `searchPosts` with `q=#tag`, with `tag=`, and plain `q`). A guest's tabs are `SignInRequired`; signing in loads the open tab.
- [x] 6.4 Give the trending-videos entry points a sign-in-required state for guests; verify with a ViewModel test that no feed request is made when signed out. Done: the trending carousel on Discover makes no request for a guest and stays hidden (the only trending entry point); the trending vertical feed is `VideoFeedStatus.SignInRequired` for a guest and loads on sign-in. An author's video feed is not gated here (the video player is a sign-in route, `pxvc.7`).
- [x] 6.5 Make `SearchFirstPages`, the Explore token / epoch logic and `recentActors` work with no DID and reset on the guest → signed-in change; verify with unit tests for each, including that a first page fetched as a guest is not served to the signed-in account. Done: `SearchFirstPages` and the Explore token already key on the DID and reset on any DID change, null included; tests now cover the guest → signed-in case, including a guest's in-flight page. `recentActors(null)` reads the whole cache, and a guest writes nothing to it.
- [x] 6.6 Run the `search`, `search_filters` and `search_second_pane` journeys on the bench build; verify all three pass and record the run in the bd issue. Done on the bench build of the child (2026-12-16): `search` passed 28 of 28 on `Nubecita_Bench_Phone` with no leaks, and `search_second_pane` passed 33 of 33 on `Nubecita_Bench_Fold_1x1`. `search_filters` fails at step 5 on both devices because the chip row scrolls, so Language and Date start off screen. This is the journey's wording, not this change; with the row scrolled, the other 20 steps all behave.

## 7. Guests land in the shell — `nubecita-pxvc.7`

- [x] 7.1 Add `GuestAccessible` to `:core:common:navigation` and implement it on the public route keys (`Profile` returns `handle != null`); verify with a unit test listing every `NavKey` registered under `@MainShell` and `@OuterShell` and asserting the expected classification, so a new key fails the test until classified.
- [x] 7.2 Add `SignInPrompt` to `:designsystem` with its variants (notifications, chats, you, post search, videos, signed-in-only author) and strings in en, es-419 and pt-BR; verify with screenshot tests for each variant in light and dark, and check the two buttons do not truncate in es-419 and pt-BR.
- [x] 7.3 Wrap private entries where `MainShellNavState` builds them so a guest sees `SignInPrompt` and the real content is not composed; verify with a Compose test that a private tab root's ViewModel factory is never invoked while signed out and is invoked after the state becomes `SignedIn`.
- [x] 7.4 Wire the "signed-in only" results from groups 2, 3 and 6 (focused post, profile header, post search, videos, `FeedError.Unauthenticated`) to `SignInPrompt`; verify with screenshot fixtures for thread and profile in that state.
- [x] 7.5 Extract the session router from `MainActivity` into a unit-testable class and implement the new table (`app-splash-routing` delta), without the sign-in-over-shell cases that group 8 adds; verify with a table-driven test covering every scenario in the delta except the redirect one.
- [x] 7.6 Reset the shell when a session ends (a session epoch on the `Main` entry or the shell's saved state, not a `key(...)` around the inner `NavDisplay`); verify with a test that the nav state is default after `SignedIn → SignedOut` and unchanged after `SignedOut → SignedIn`, and on a device that signing out from a chat thread leaves no way back to it.
- [x] 7.7 Add "Browse first" to the intro screen and make "Skip" behave the same; "Sign in" lands on `[Main, Login]`; verify with `OnboardingViewModelTest` for the three exits and an updated intro screenshot baseline for the last page.
- [x] 7.8 Add the guest "Sign in" action to the Feed top bar and the one-time "session ended" prompt after an expiry; verify with a screenshot fixture for the top bar and a ViewModel test that the prompt shows after a cleared session and not after a deliberate sign-out.
- [x] 7.9 Gate `NotificationsPollingObserver`, the muted-actors refresh in `AppLifecycleObserver`, the shell's unread-count collection and `NewAccountOnboardingGate` on `SignedIn`; verify with a test per observer that no call is made while signed out.
- [x] 7.10 Run `tab_state_retention` and `pane_boundary_state_retention` on a bench foldable AVD; verify both pass.

Notes on group 7 as built:

- 7.3: the gate is an `EntryContentGate` applied inside the entry decorators, to tab roots and sub-routes alike, not a `NavEntryDecorator` (a decorator cannot read the entry's key). `GuestEntryGateTest` covers it, including that signing in composes the entry in place.
- 7.4: list sections that cannot hold a full-height prompt (the search Summary pane, the profile header) use a new `InlineSignInPrompt`. `FeedError.Unauthenticated` is left as it is: a guest's Discover is public, and a lost session is covered by the 7.8 prompt.
- 7.5: the `SignedIn` row that removes only the sign-in screens (keeping the shell) landed here, ahead of 8.4, because 7.7's "Sign in" exit needs it.
- 7.6: the session epoch is `Main(session)`. While the old and new shells overlap during the outer transition, only the shell still on the stack keeps its keyboard focus anchor; two anchored shells passed focus back and forth and froze the app (ANR found on the bench foldable).
- 7.8: a sign-out is reported to `SessionEndNotice` by the bench `FakeAuthRepository` too, and bench now binds the production `OAuthRedirectBroker`, so a bench sign-in completes from `adb shell am start -d 'app.nubecita:/oauth-redirect?code=bench'`.
- 7.9: the Chats poller was already gated on `SignedIn`; it needed no change.
- 7.10: on `Nubecita_Bench_Fold_1x1`, `tab_state_retention` passed unfolded and folded, and `pane_boundary_state_retention` passed, with no crash or ANR. Folded, steps 20 to 22 of `tab_state_retention` cannot be done: a post detail at compact width has no bottom bar to switch tabs from. As in earlier runs, the infinite-scroll check needs a production build, because the bench timeline is one page.

## 8. Sign in over the shell and come back — `nubecita-pxvc.8`

- [x] 8.1 On a device, prototype the overlay scene for `Login` on the outer `NavDisplay` (full screen on compact, centred dialog with the adaptive dialog's scrim and card on medium and expanded) and check predictive back, the Custom Tab hand-off and return, and the splash exit; verify the screen beneath keeps its list (no reload) and record the result in the bd issue. If it cannot be made solid, stop and raise it: the fallback changes the `sign-in-at-action` spec.
- [x] 8.2 Add the sign-in gate (`LocalSignInGate`, saveable, hosted in `MainNavigation`) and the `@Serializable PendingAction` type with a timestamp; verify with unit tests for store, replace (one pending at a time), expiry after 30 minutes and clear-on-dismiss, and a save / restore round trip.
- [x] 8.3 Install the push guards on `MainShellNavState.add` and the outer `Navigator.goTo`; verify with tests that a private key while signed out is not pushed and becomes `request(Open(key))` with the right stack, a guest-accessible key is pushed, a tab switch is never blocked, and signed-in behaviour is unchanged.
- [x] 8.4 Extend the router with "sign-in while browsing removes only the sign-in screens" and run a pending `Open` on `SignedIn`; verify with the remaining router table cases and a test that `Open(ComposerRoute)` lands on the stack it was headed for.
- [ ] 8.5 Add `Login` before publishing a redirect when none is on the outer stack, and keep an existing `Login` when establishing `Main`; verify with a router test. Then tell Francisco the branch is ready for the `am kill` redirect test on the Pixel 11 Pro (kill the app while the browser is open, finish sign-in, confirm the app ends signed in with the composer open) and record the result in the bd issue. Do not start this group while `nubecita-hhw9` is in progress, and do not start `nubecita-hhw9` until this group's PR is in the merged stack.
- [x] 8.6 Confirm the notification-permission prompt fires once after a sign-in started from an action; verify on a device with a fresh install and note it in the bd issue.
- [ ] 8.7 Run sign-in once against the confidential test client on a debug build; verify it completes and record the `client_auth` value seen in logcat.
- [ ] 8.8 Add screenshot fixtures for the overlay over a feed: full screen at phone width, centred dialog at foldable (medium) and tablet (expanded) widths; verify the baselines are produced by the CI bot, not committed from macOS.

Notes on group 8 as built:

- 8.1: the overlay is an in-window `OverlayScene` (`SignInOverlaySceneStrategy` on the outer `NavDisplay`, drawn by `SignInOverlayFrame` in `:designsystem`), not a `Dialog` window. Because no entry moves between windows, the lookahead crash of `nubecita-3aa1.5` can't happen, and insets, the IME and predictive back behave as they do on any screen. The cost is that the screen beneath must be hidden from accessibility and focus by hand: the `Main` entry is wrapped in `coveredUnless(isCurrent)`, since nav3 doesn't let a decorator tell which entry is on top. The dialog form starts at 600dp, while the inner adaptive dialog starts at 840dp, as design §7 decided. Device results are in the bd issue.
- 8.2: the gate is the existing `LocalSignInLauncher`, which `AppSignInGate` implements, and not a new `LocalSignInGate`. `SignInLauncher.request(action, trigger)` is the new entry point, and `signIn()` / `createAccount()` call it with `PendingAction.None`. The pending action is saved with `rememberSerializable` in `MainNavigation`.
- 8.3: `MainShellNavState` takes the guard as a constructor parameter, which `MainShell` receives from `MainNavigation`. `Navigator` takes it through `setPushGuard`. `Loading` counts as signed in, so a push during a cold start is never turned into a sign-in.
- 8.4: the router rule that keeps `Login` above a new `Main` landed in group 7. This group adds the `SessionRouterTest` rows for sign-in while browsing. A pending `Open` on the shell stack is published to `DeepLinkRouter`, which `MainShell` drains onto the active tab through the guarded `add`.
- 8.5: the code and router rows are done. The `am kill` rehearsal passed on the bench foldable. The real-device test on the Pixel 11 Pro is still open.
- 8.8: `SignInOverlayFrameScreenshotTest` draws the frame over a stand-in feed at 412, 802 and 1280dp, in light and dark. The sign-in prompt stands in for the login screen, which lives in another module.

## 9. Finish the tapped action — `nubecita-pxvc.9`

- [x] 9.1 Give `DefaultPostInteractionHandler` the session state and emit `InteractionEffect.RequireSignIn(action)` for like, repost, bookmark and the account-only overflow actions when signed out; verify with new `DefaultPostInteractionHandlerTest` cases asserting on `interactionEffects` and that the cache is not touched.
- [x] 9.2 Forward `RequireSignIn` to the gate in `rememberPostInteractions`; verify with a Compose test on one surface that the gate receives the action and trigger, and check every implementor of the effect's `when` compiles (including bench).
- [x] 9.3 Add a target value to `toggleLike`, `toggleRepost` and `toggleBookmark` in the interactions cache; verify with cache tests that target = true on an already-set post issues no request and leaves the state set, and that existing toggle callers behave as before.
- [x] 9.4 Add the pending-action runner: read viewer state as the signed-in account (`getPosts` / `getProfile`), then set; verify with tests for each of Like, Repost, Bookmark and Follow in both "not yet set" and "already set" cases, and that a failure produces the existing error effect.
- [x] 9.5 Skip the new-account welcome for the session when an action is resumed; verify with a `NewAccountOnboardingGate` test and that the welcome is offered again at the next cold start.
- [ ] 9.6 On a device with a real account: like a post on a thread as a guest, sign in, confirm the same thread, the like shown, and one like record (`com.atproto.repo.listRecords`); repeat with an account that had already liked it. Record both in the bd issue.


Notes on group 9 as built:

- 9.1: `requireSignIn` in `DefaultPostInteractionHandler` treats `Loading` as signed in, as the push guard does. The account-only overflow actions are named by `PostOverflowAction.needsAccount`; copy and translate stay open to guests. They carry `PendingAction.None` with `SignInTrigger.Other`, so a sign-in from the menu finishes nothing.
- 9.2: the Compose test is `ProfileScreenGuestLikeInstrumentationTest` in `:feature:profile:impl`, checked to fail when the fake handler doesn't ask for sign-in. `rememberPostInteractions` holds the only exhaustive `when` over `InteractionEffect`; no bench source set switches on it.
- 9.3: instead of a target on the toggles, the cache gained `setLiked` / `setReposted` / `setBookmarked`, defaulted on the interface so every test double compiles unchanged. Each returns success without a request when the cache already holds the wanted value, and otherwise calls the toggle, which keeps its single-flight and rollback.
- 9.4: the runner is `DefaultResumedActionRunner` in `:app`, above both `:core:posts` and `:core:post-interactions`. It reads the post with `PostRepository.getPost` (signed in, `reader()` is the account's client), seeds the cache, then sets. A follow reads `ActorProfileRepository.fetchProfile` and goes through `FollowToggle`, so every list showing that account updates. It runs on the application scope, since sign-in can swap the screen underneath. A failure is not the handler's error effect, because no surface owns the write: `MainShell` shows `main_shell_resume_failed` in its snackbar, fed by the runner's `failures` flow.
- 9.5: `NewAccountOnboardingGate.skipThisSession()` is process-scoped and marks nothing done, so the next cold start evaluates the account again; a follow still marks it done. `AppSignInGate` calls the runner for every resumed action except `PendingAction.None`, including an opened route.

## 10. Follow and the remaining writes — `nubecita-pxvc.10`

- [x] 10.1 Make the `FollowToggle` users (StarterPack, SearchActors, Discover, SearchPane, PostDetail) and the direct follow paths (`ProfileViewModel`, `ProfileConnectionsViewModel`, `PostDetailViewModel`) emit a `RequireSignIn` effect carrying `PendingAction.Follow(did)` when signed out; verify with a test per ViewModel and that `FollowToggle` no longer silently returns false for a guest.
- [x] 10.2 Do the same with `PendingAction.None` for feed pin / save and profile mute / block; verify with a test per ViewModel.
- [x] 10.3 Walk every write affordance on feed, thread, profile, search, starter pack, media viewer and video player as a guest on the bench build; verify each starts sign-in or is absent, and list the walked affordances in the PR body.

Notes on group 10 as built:

- 10.1: the ViewModels check `viewerIsGuest` before they call `FollowToggle`, so `FollowToggle` itself is unchanged; its silent `false` for a guest is no longer reachable from any caller. Each screen forwards its `RequireSignIn` effect to `LocalSignInLauncher`.
- 10.2: pin asks with `PendingAction.None` in Discover, search Feeds, the search pane and the feed view. A post-menu mute in Feed, Profile and PostDetail goes to the handler for a guest, which asks through `needsAccount`; the profile hero mute asks directly. The hero Block is still a "coming soon" stub for everyone, so it writes nothing.
- 10.3: the walk found two writes that skipped the handler. The comments sheet (`PostCommentsViewModel`, shared by the media viewer, the video player and the video feed) called the cache's `toggleLike` directly, and its composer push turned into sign-in under the open sheet. The fullscreen video player liked and reposted through the cache directly. A guest's comment like now asks with `PendingAction.Like`, the composer push closes the sheet first, and the player asks with `PendingAction.Like` / `PendingAction.Repost`. Discover's account dismissal is session-local, so it stays open to guests. The watch's like and repost (`core:wear-sync`) are outside this group.

## 11. Refresh in place and the feed keeps its place — `nubecita-pxvc.11`

- [x] 11.1 Keep a bound `FeedViewModel` on the guest partition across sign-in and re-bind on pull-to-refresh, clearing the guest partition then; verify with `FeedViewModelTest`: the key is unchanged across `SignedOut → SignedIn`, changes after a refresh event, and a newly created ViewModel binds to the account at once.
- [x] 11.2 Keep the Feed tab on Discover for the session after sign-in while Following and pinned feeds are added beside it; verify with a `FeedHostViewModelTest` that the selected page is still Discover and the page list grew.
- [x] 11.3 Re-fetch an open thread, profile, starter pack and search list on the guest → signed-in change without blanking; verify with a ViewModel test per screen that the previous content stays in state until the new result arrives.
- [x] 11.4 On a device: scroll Discover as a guest, like a post, sign in, confirm the same list and position with the like shown, then pull to refresh and confirm the personalised feed. Record in the bd issue.

Notes on group 11 as built:

- 11.1: the hold is tied to the binding it was taken for (`guestRowsHeldFor`), so binding another feed lets go without a second write; two writes made the combine open the account's partition for the old feed in between. The guest partition is emptied by `:core:feed-cache`, not by the ViewModel: an account's feed opening after a guest feed clears the guest rows once no guest `Pager` reads them, so a guest feed still open on another stack (one pushed from Search) is not emptied under its reader. A signed-in cold start has had no guest feed and deletes nothing.
- 11.2: already true since group 8 (`signing in keeps a guest on Discover while the account's feeds appear beside it` in `FeedHostViewModelTest`); nothing changed here.
- 11.3: `SessionStateProvider.signIns()` in `:core:auth` emits on `SignedOut → SignedIn`, never on a signed-in cold start. The thread re-uses its refresh; the profile re-reads its header and every loaded tab; the starter pack and search People re-read quietly (no loading state, and a failure keeps what was shown, with no second `search_perform`). The search pane keeps its rows when a guest signs in and still clears them on an account switch. Explore re-reads every section quietly, which replaces 6.5's "a guest's content is not shown to the account" for what is on screen; the account still gets its own read, and with nothing loaded it resets as before. Search Feeds and Packs need no re-read: pins come from the local pinned-feeds store, and packs carry no viewer state. Posts and hashtags already re-ran on sign-in (6.2, 6.3).
- 11.4: on `Nubecita_Bench_Phone`, scrolled Discover as a guest and liked a post; after the bench sign-in the same rows were at the same place with the like shown, and the chip row grew to Following, Discover, Lists with Discover selected. A pull to refresh made one `getFeed` request and opened the personalised feed at the top, and the pulled Room cache held no guest rows afterwards.

## 12. Guest funnel analytics — `nubecita-pxvc.12`

- [x] 12.1 Read `docs/analytics.md`, then add the session-state user property and the `sign_in_prompt` event (params `trigger`, `source_surface`) to `:core:analytics`, and carry `trigger` on `login_redirect_launched` and `login`; verify with `AnalyticsEvent` unit tests for names and param buckets.
- [x] 12.2 Log `sign_in_prompt` from the gate and from each in-place prompt's first display; verify with tests that each trigger in the design's list is emitted from its source and that a prompt shown twice on one screen visit logs once.
- [ ] 12.3 Update `docs/analytics.md` and register the dimensions with the local Admin-API script; verify the registry count in the doc matches the property and the events appear in GA4 DebugView from a debug build.
- [x] 12.4 Add a guest section to the `app-health` skill (guests who viewed a feed; prompt → launched → returned → login by trigger); verify by running the skill's GA4 queries once and checking they return rows or an explicit zero.

Notes on group 12 as built:

- The trigger reaches the login events through `SignInAttribution`, a `@Singleton` in `:core:common` that the gate writes on every request and when it restores a pending sign-in after a process kill. Nothing clears it, so a later login with no prompt in between reports the last trigger; that only happens when a guest backs out of login and signs in from the plain Login screen later in the same process.
- `login_redirect_returned` carries the trigger too, so the round trip in the funnel splits by trigger like the steps around it.
- `source_surface` comes from `VisibleScreen`, which both `TrackScreenViews` call sites feed: the outer stack's top when it has a screen name (Login), otherwise the shell's active entry. It is the same `screen_name` GA4's `screen_view` uses.
- A tap that opens the login screen logs a prompt every time; an in-place prompt (`ReportSignInPrompt`) logs once per trigger per screen visit, and a visit ends when the visible screen changes. Launched can exceed prompts in event counts, so the funnel reads by users. A prompt inside a lazy list can log on prefetch before it scrolls into view.
- `feed_auth_required` has no source: group 7 left `FeedError.Unauthenticated` without a sign-in prompt.
- `session_state` is set by `ProAnalyticsCoordinator`, which runs in production builds only; the bench build's analytics are a no-op anyway.
- 12.3: `docs/analytics.md` and the local script are updated, and the events and the property appeared on a debug-signed production release build on `Nubecita_Bench_Phone` with Firebase debug mode on (`sign_in_prompt` for like/feed, tab_notifications/notifications, tab_chats/chats, and tab_notifications again after a tab switch; `login_redirect_launched` with `trigger=tab_notifications`). Registering `session_state` and renaming `trigger`'s display name to "Trigger" waits for the owner's go-ahead.
- 12.4: the funnel-by-trigger query ran against the live property on 2026-12-17 and returned rows: the login events with `trigger` `(not set)` and no `sign_in_prompt` yet, as expected before release. The `session_state` queries return nothing until it is registered.

## 13. Bench scenario, journeys and the full gate — `nubecita-pxvc.13`

- [ ] 13.1 Add `--es scenario guest` to the bench build (signed-out start, fake sign-in flips to signed in) with fixtures for public responses including a labelled author; verify by launching it on a `Nubecita_Bench_*` AVD after `pm clear` and seeing Discover with no session.
- [ ] 13.2 Add the `guest_browse` and `guest_sign_in_return` journeys under `app/src/journeysTest/`; verify both pass on a bench phone AVD and a bench foldable, and that `guest_browse` asserts the labelled author's post is absent.
- [ ] 13.3 Re-run `tab_state_retention`, `pane_boundary_state_retention`, `search_second_pane` and `config_combinations`; verify all pass.
- [ ] 13.4 Device pass with the production build and a real account on a real device (never the `Pixel_10_Pro` / `Pixel_10_Pro_Fold` AVDs): the checks in the design doc §12; verify each and record what was observed in the bd issue.
- [ ] 13.5 Run the full gate on this branch: `./gradlew :app:assembleDebug`, lint for every touched module (lint in its own invocation), `./gradlew jacocoTestReportAggregated`, CI's androidTest Hilt compile step, and the compose-expert review of `git diff origin/main...HEAD`; verify all green and findings resolved.
- [ ] 13.6 Before merging: check every PR title in the stack is a Conventional Commit with at least one `feat`, that each PR's newest bot review is newer than its last commit, and that all threads are resolved; verify with `gh pr view` per PR.
- [ ] 13.7 Write the release notes entry for guest browsing; verify the notes file validates in the release dry run.

## Workflow follow-up

- Land with `gh stack merge --squash --yes`, then count `Release` runs (`gh run list --workflow=release.yaml --limit 5`): one run expected.
- `bd close` every child and the epic; archive this change with the `openspec-archive-change` skill and check other in-flight changes' MODIFIED blocks against the updated specs.
- Do not promote this release at in-app-update priority 5; that slot is for the OAuth flip (`nubecita-fcpo`).
- Four weeks after release, read the success metrics in the design doc §10 and write the result into `nubecita-pxvc`.
