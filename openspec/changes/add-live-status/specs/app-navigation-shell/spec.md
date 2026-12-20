# Spec Delta

## ADDED Requirements

### Requirement: Sub-routes can be presented as a sheet or a dialog

A `MainShell` sub-route that opts in SHALL be presented over the screen underneath as a modal bottom sheet in windows narrower than 840dp and as a centered card with a scrim, at most 560dp wide, from 840dp. The width at which it switches SHALL be the width at which the full-screen-or-dialog presentation switches. The screen underneath SHALL stay composed.

#### Scenario: Phone
- **WHEN** an opted-in sub-route is pushed in a 400dp-wide window
- **THEN** it SHALL be shown as a bottom sheet sized to its content, with no half-open state

#### Scenario: Tablet
- **WHEN** the same sub-route is pushed in a 1000dp-wide window
- **THEN** it SHALL be shown as a centered card no wider than 560dp

#### Scenario: Unfolding with the sheet open
- **WHEN** the window grows past 840dp while the sheet is open
- **THEN** the route SHALL stay open as a dialog and keep its saved state

### Requirement: Dismissing a sheet-or-dialog route pops it exactly once

Back, predictive back, a tap on the scrim, a swipe down on the sheet, and Esc SHALL each remove the route from the back stack exactly once and leave no other entry removed. Two dismissals at the same time SHALL remove it once. A route removed by navigation SHALL leave no sheet or dialog on screen.

#### Scenario: Swipe down
- **WHEN** the reader swipes the sheet down
- **THEN** the route SHALL be removed and the screen underneath SHALL be on top

#### Scenario: Back during a swipe
- **WHEN** back is pressed while the sheet is being swiped down
- **THEN** only that route SHALL be removed

#### Scenario: Removed by navigation
- **WHEN** the route's own content removes it and pushes another route
- **THEN** no sheet or dialog SHALL remain, and going back from the new route SHALL return to the screen that was underneath
