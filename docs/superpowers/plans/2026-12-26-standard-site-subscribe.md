# Subscribe Implementation Plan

> **For agentic workers:** executed inline (superpowers:executing-plans), one commit per task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** A Subscribe button on standard.site cards that writes the reader's subscription.

**Architecture:** The mapper puts the subscription on `PublicationUi`. `PostInteractionsCache` holds it per post and changes every cached post of a publication together, as for thread mute. `PostCard` shows the button when the host wires `PostCallbacks.onSubscribe`, which `rememberPostInteractions` does for every surface.

**Spec:** `docs/superpowers/specs/2026-12-26-standard-site-subscribe-design.md`

## Global Constraints

- `atproto` must be a published version before pushing; local builds use `-PuseMavenLocal=true`.
- Strings in English, `b+es+419` and `pt-rBR`.
- No DID or record address in logs.
- New cache methods are defaulted, so other modules' test doubles need no change.

## Review Focus

- A post of the same publication loaded after the tap, with an old answer: shows Subscribed (Task 2).
- Sign-out while the write is running: nothing comes back into the cache (Task 2).
- Two posts of one publication tapped in quick succession: one write (Task 2).
- A guest whose account already subscribes: nothing is written (Task 3).
- Text at 200%: the name is still readable (Task 4).

### Task 1: Data and mapping

**Files:** `StandardSiteUi.kt`, `StandardSiteMapping.kt`, `FeedMapping.kt`, `StandardSiteMappingTest.kt`

**Produces:** `SubscriptionUi`; `PublicationUi.subscription: SubscriptionUi? = null`; `StandardSiteUi.publication: PublicationUi?`; `EmbedUi.publication: PublicationUi?`; `EmbedUi.withPublication(PublicationUi): EmbedUi`

- [ ] Tests: subscribed, not subscribed, absent `viewer`, guest, no publication record, another kind of record
- [ ] Map `associatedRefs` and `viewer`; pass `viewerIsGuest` down to link embeds

### Task 2: Repository and cache

**Files:** `SubscriptionRepository.kt`, `DefaultSubscriptionRepository.kt`, both `PostInteractionsWriteModule.kt`, `BenchFakeSubscriptionRepository.kt`, `PostInteractionState.kt`, `MergeInteractionState.kt`, `PostInteractionsCache.kt`, `DefaultPostInteractionsCache.kt`

**Produces:** `SubscriptionRepository.subscribe(publicationUri: String): Result<String>`, `unsubscribe(subscriptionUri: String): Result<Unit>`; `PostInteractionState.publication: PublicationInteractionState?`; `PostInteractionsCache.setSubscribed(postUri: String, subscribed: Boolean): Result<Unit>`

- [ ] `DefaultSubscriptionRepositoryTest`: collection, repo and record of the create; collection and rkey of the delete; no session
- [ ] `SubscriptionCacheTest`: the cases under "Cache" in the spec and the first three above
- [ ] Implement, bind in both flavors

### Task 3: Taps

**Files:** `AnalyticsEvent.kt`, `PendingAction.kt`, `PostInteractionHandler.kt` and its default and fakes, `ResumedActionRunner.kt`

**Produces:** `PostInteractionHandler.onSubscribe(post: PostUi)`; `PendingAction.Subscribe(uri: String)`; `SignInTrigger.Subscribe`; `PostAction.Subscribe`, `PostAction.Unsubscribe`

- [ ] Handler tests: subscribe, unsubscribe, failure, guest, a post without a subscription
- [ ] Runner tests: not yet subscribed, already subscribed

### Task 4: The button

**Files:** `PostCallbacks.kt`, `PostCard.kt`, `FocusPostCard.kt`, `PostCardExternalEmbed.kt`, `PostCardStandardSite.kt`, `PostCardRecordWithMediaEmbed.kt`, `PostInteractions.kt`, strings

**Produces:** `PostCallbacks.onSubscribe: ((PostUi) -> Unit)? = null`

- [ ] `PostCardStandardSiteTest`: a tap reaches the host and opens nothing; no button without a subscription, without a host callback, or in a quoted post; the button moves below a narrow name
- [ ] Screenshots: both states, both cards, narrow, 200% text, Spanish
- [ ] Implement

### Task 5: Bench and verification

- [ ] `associatedRefs` and `viewer` in the bench posts; `BenchWireFixturesTest`
- [ ] Full checks, Compose review, phone and unfolded foldable
