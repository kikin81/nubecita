# Spec Delta

## Purpose

Defines how Nubecita's video surfaces adapt to a half-folded device in tabletop posture, so video stays on the upright half and controls and comments move to the flat half.

## ADDED Requirements

### Requirement: The vertical video feed supports tabletop posture

In tabletop posture, the vertical video feed SHALL show the video on the upright half and its controls on the flat half. Changing posture SHALL not restart or reload the playing video.

#### Scenario: Half-fold while watching the feed

- **WHEN** a video is playing in the vertical feed and the device is half-folded into tabletop posture
- **THEN** the video continues without restarting on the upright half and the controls move to the flat half

### Requirement: Comments open on the flat half in tabletop

In tabletop posture, opening comments from the fullscreen player or the vertical feed SHALL show them on the flat half while the video keeps playing on the upright half.

#### Scenario: Open comments in tabletop

- **WHEN** the device is in tabletop posture and the user opens comments on a video
- **THEN** the comments fill the flat half and the video keeps playing on the upright half

### Requirement: The tabletop split follows the fold

The boundary between the upright and flat halves SHALL be placed at the fold reported by the device, accounting for the window's position and any physical hinge gap. The upright half, the gap and the flat half together SHALL never exceed the video surface. When no fold position is reported, or the fold does not cross the inside of the video surface, the split SHALL fall at the surface's horizontal midline.

#### Scenario: Freeform window crossing the fold off-centre

- **WHEN** a freeform window that the fold crosses below its midline is in tabletop posture
- **THEN** the video ends at the fold and does not straddle it

#### Scenario: Fold at the edge of the video surface

- **WHEN** the fold lies outside the video surface or only overlaps its top or bottom edge
- **THEN** the split falls at the surface's midline with no gap, and both halves stay inside the surface

#### Scenario: Hinge with a physical gap

- **WHEN** the device reports a hinge with a physical gap
- **THEN** no content is drawn inside the gap
