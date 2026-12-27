# Spec Delta

## ADDED Requirements

### Requirement: `External` embeds carry an optional article or publication

`EmbedUi.External` and `QuotedEmbedUi.External` MUST expose `standardSite: StandardSiteUi?`, defaulting to null. `StandardSiteUi` MUST be a sealed interface with `Article(publishedAt, readingMinutes, publication)`, every field nullable, and `Publication(publication)`. `PublicationUi` MUST carry the site's address, its display host, its name, an optional icon and an optional subscriber count, and MUST say whether the address is an `http` or `https` link.

#### Scenario: A plain link has neither

- **WHEN** code constructs `EmbedUi.External` without `standardSite`
- **THEN** it compiles and `standardSite` is null

#### Scenario: An address that is not on the web

- **WHEN** a `PublicationUi` has the address `at://did:plc:example/site.standard.publication/1`
- **THEN** it reports that it is not a web link
