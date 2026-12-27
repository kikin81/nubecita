# Tasks

Exact interfaces, values and test names: `docs/superpowers/plans/2026-12-26-standard-site-cards.md`. Everything is one standalone PR for `nubecita-xm0r.1`.

## 1. Data and mapping (`nubecita-xm0r.1`, plan Task 1)

- [ ] 1.1 `StandardSiteUi`, `PublicationUi` and `standardSite` on both `External` embeds, mapped from `ExternalView.data`; adds `StandardSiteMappingTest`
- [ ] 1.2 An article post survives the feed cache; adds a case to `WirePostSerializationSpikeTest`

## 2. Cards (`nubecita-xm0r.1`, plan Tasks 2 and 3)

- [ ] 2.1 The date text in the reader's time zone; adds `PublishedDateTest`
- [ ] 2.2 Article footer, publication row and publication card, with strings in three languages; adds `PostCardStandardSiteTest`
- [ ] 2.3 Previews and baselines, light and dark; adds `PostCardStandardSiteScreenshotTest`

## 3. Bench and verification (`nubecita-xm0r.1`, plan Tasks 4 and 5)

- [ ] 3.1 An article and a publication in bench Discover; updates `BenchWireFixturesTest`
- [ ] 3.2 Full checks, the Compose review, and a device pass on a phone and an unfolded foldable
