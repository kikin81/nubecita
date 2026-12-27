# Spec Delta

## ADDED Requirements

### Requirement: `PostCardExternalEmbed` shows an article's date, reading time and publication

For an `Article`, `PostCardExternalEmbed` MUST add to the link card a line with the date and reading time, then a divider and a publication row with a 32dp icon, the name, the address and the subscriber count. Missing details MUST be left out without a placeholder, except a missing icon, which shows the first letter of the name on `surfaceContainerHighest`. The year MUST be shown only when it isn't the current one. Without `standardSite` the card MUST be unchanged.

#### Scenario: A full article

- **WHEN** the article has a date in the current year, 5 minutes and a publication with 630 subscribers
- **THEN** the card shows "Dec 21 · 5 min read", the publication's name and "fieldnotes.example · 630 subscribers"

#### Scenario: The article is on another host than its publication

- **WHEN** the link's host differs from the publication's
- **THEN** the card also shows the link's own host

#### Scenario: No publication

- **WHEN** the article has no publication
- **THEN** the card is a plain link card plus the date line, with no divider

### Requirement: A shared publication shows as a publication

For a `Publication`, `PostCardExternalEmbed` MUST show a 40dp icon, the name, the address with the subscriber count, and at most two lines of description, without a cover picture.

#### Scenario: A publication with a description

- **WHEN** a post shares the publication "Field Notes"
- **THEN** the card shows its icon, name, address, count and description, and no cover

### Requirement: The subscriber count is shown whole or not at all

The address and the count MUST share one line. When both don't fit, the count and its separator MUST be left out entirely. Only the address may end in an ellipsis.

#### Scenario: Not enough room for the count

- **WHEN** the line fits "fieldnotes.example" but not " · 630 subscribers"
- **THEN** it shows "fieldnotes.example" with no separator and no ellipsis

### Requirement: The article and its publication are separate links

In a post, the article part MUST open the article and the publication row MUST open the publication, both through `onExternalEmbedTap`, each as its own screen reader and keyboard stop with a focus ring. The row MUST be at least 48dp tall. A publication whose address isn't `http` or `https` MUST NOT be a link. In a quoted post neither part MUST have a tap of its own.

#### Scenario: Tapping the publication row

- **WHEN** the reader taps the publication row
- **THEN** the publication's address opens, not the article and not the post

#### Scenario: In a quoted post

- **WHEN** the reader taps either part of an article card inside a quoted post
- **THEN** the quoted post opens
