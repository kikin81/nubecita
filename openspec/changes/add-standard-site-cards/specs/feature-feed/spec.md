# Spec Delta

## ADDED Requirements

### Requirement: The mapper reads the article or publication behind a link embed

The shared `External` mapping in `:core:feed-mapping` SHALL set `standardSite` from `ExternalView.data`: `viewArticle` to `Article`, `viewArticlePublication` to `Publication`, and anything else, absent or unknown included, to null. It SHALL do so for posts, quoted posts and media beside a quote. The link, title, description and picture SHALL come from the post's own `external`; the article's picture SHALL be used only when the post has none. A link that maps to a GIF SHALL stay a GIF.

#### Scenario: An article with its publication

- **WHEN** `data` is an article created on 2026-12-21 with a reading time of 5 and a publisher "Field Notes" with 630 subscribers
- **THEN** the embed is an `External` whose `standardSite` is an `Article` with that date, 5 minutes and that publication

#### Scenario: Details the server leaves out

- **WHEN** an article has no date, or a malformed one, and a reading time of 0
- **THEN** both are null and the post still maps

#### Scenario: A kind of data without a card

- **WHEN** `data` is a gallery, a livestream or an unknown type
- **THEN** `standardSite` is null and the post shows the plain link card

#### Scenario: A cached article

- **WHEN** an article post is written to the feed cache and read back
- **THEN** it maps to the same `standardSite`
