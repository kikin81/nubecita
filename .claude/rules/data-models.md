---
paths:
  - "data/models/**"
---

# `:data:models`

- No service abstractions: no `atproto:runtime`, `atproto:oauth` or `atproto:compose`. `atproto:models` primitives such as `Facet` are fine as field types.
- Every type is `@Stable` or `@Immutable`; collections are `ImmutableList`.
- The only Compose dependency is `compose-runtime`, for those annotations. Never `compose-ui` or `material3`.
- Ship fixture factories next to the model, as `PostUiFixtures.kt` does.
