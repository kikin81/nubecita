# Tasks

Interfaces and test names: `docs/superpowers/plans/2026-12-26-standard-site-subscribe.md`. Everything is one standalone PR for `nubecita-xm0r.3`.

## 1. Data and write (plan Tasks 1 and 2)

- [ ] 1.1 `SubscriptionUi`, mapped from `associatedRefs` and `viewer`; extends `StandardSiteMappingTest`
- [ ] 1.2 `SubscriptionRepository`; adds `DefaultSubscriptionRepositoryTest`
- [ ] 1.3 `setSubscribed` in the shared cache; adds `SubscriptionCacheTest`

## 2. Taps (plan Task 3)

- [ ] 2.1 `onSubscribe` with analytics and guest sign-in; extends `DefaultPostInteractionHandlerTest`
- [ ] 2.2 Finish a guest's subscription; extends `ResumedActionRunnerTest`

## 3. Button (plan Task 4)

- [ ] 3.1 The button, with strings in three languages; extends `PostCardStandardSiteTest`
- [ ] 3.2 Previews and baselines; extends `PostCardStandardSiteScreenshotTest`

## 4. Bench and verification (plan Task 5)

- [ ] 4.1 A subscription state in bench Discover; updates `BenchWireFixturesTest`
- [ ] 4.2 Full checks, the Compose review, and a device pass on a phone and an unfolded foldable
