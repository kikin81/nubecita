---
paths:
  - "core/billing/**"
  - "feature/paywall/**"
---

# Billing: Nubecita Pro

- No RevenueCat type leaves `:core:billing`. The rest of the app sees `:data:models` types and two interfaces: `EntitlementRepository` for state (`isPro`, `activeSubscription`) and `BillingRepository` for transactions (`loadPlans`, `purchase`, `restorePurchases`). Mapping lives in `RevenueCatMappers.kt`.
- Gate Pro surfaces by collecting `isPro`. Never read it once and branch: it is still false during a cold start. Moderation, safety and picture-in-picture are never gated.
- The customer is RevenueCat's anonymous `appUserID`. Never send the provider a DID; Pro moves between devices through Restore.
- Without an API key, and always in the bench flavor, RevenueCat is never configured and `isPro` stays false.
- The paywall is our own Compose UI, not RevenueCat's `purchases-ui`; prices come from `Offerings`. Play's purchase flow needs an `Activity`, passed from the composable and never injected into a ViewModel.
- Tests inside `:core:billing` use its `Fake*Repository` classes. Other modules can't see them and mock the interfaces with MockK.
