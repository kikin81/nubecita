# Spec Delta

## MODIFIED Requirements

### Requirement: A shared publication shows as a publication

For a `Publication`, `PostCardExternalEmbed` MUST show the picture at the link card's aspect ratio when there is one, a 48dp icon, the name, the address with the platform, and at most two lines of description. A content warning on the post MUST hide the picture and nothing else. Missing details MUST be left out without a placeholder. Colours MUST be the app's, not the publication's theme.

#### Scenario: A publication with a description

- **WHEN** a post shares the publication "Field Notes"
- **THEN** the card shows its icon, name, address and description

#### Scenario: A publication with a cover

- **WHEN** the shared link has a picture
- **THEN** the card shows it across the top, cropped as on a plain link card

#### Scenario: A sensitive cover

- **WHEN** the post has a content warning
- **THEN** the picture is covered, and the name, description and count stay visible

### Requirement: The subscriber count is shown whole or not at all

In an article's publication row the address and the count MUST share one line. When both don't fit, the count and its separator MUST be left out entirely. The same goes for the platform beside the address on a publication's own card. Only the address may end in an ellipsis.

#### Scenario: Not enough room for the count

- **WHEN** the line fits "fieldnotes.example" but not " · 630 subscribers"
- **THEN** it shows "fieldnotes.example" with no separator and no ellipsis

## ADDED Requirements

### Requirement: A publication's card shows who reads it

The card of a shared publication MUST show the subscriber count after up to three subscribers' pictures, which MUST be silent to a screen reader. The Subscribe button MUST share that line when both fit, and go below it when they don't.

#### Scenario: No room beside the count

- **WHEN** the count and the Subscribe button don't fit on one line
- **THEN** the button is below the count, and the count is not cut short
