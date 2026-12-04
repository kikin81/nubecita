# Spec Delta

## MODIFIED Requirements

### Requirement: Adaptive chrome swaps `NavigationBar` ↔ `NavigationRail` based on `WindowSizeClass`

`NavigationSuiteScaffold` SHALL render a bottom `NavigationBar` at compact width and a `NavigationRail` at medium and expanded widths, whatever the window's height. In tabletop posture it SHALL render the bottom bar instead. At compact width or in tabletop posture, a sub-route filling the content area alone SHALL show no navigation, and one shown beside its list pane SHALL keep the bar. Drawer mode SHALL NOT be used for the five-destination shell.

#### Scenario: Compact width renders NavigationBar

- **WHEN** the device window's `windowWidthSizeClass` is `Compact`
- **THEN** `NavigationSuiteScaffold` SHALL render a `NavigationBar` at the bottom of the screen

#### Scenario: Medium and expanded widths render NavigationRail

- **WHEN** the device window's `windowWidthSizeClass` is `Medium` or `Expanded`
- **THEN** `NavigationSuiteScaffold` SHALL render a `NavigationRail` at the start of the screen

#### Scenario: A short, wide window renders the rail

- **WHEN** the window is at least 600dp wide and under 480dp tall (a phone in landscape, a short desktop window), on a tab root or with a thread open beside the feed
- **THEN** the `NavigationRail` is shown with all five destinations whole and no bottom bar, down to a 360dp-tall window

#### Scenario: Tabletop posture keeps the bottom bar

- **WHEN** a foldable at least 600dp wide is half-open in tabletop posture, on a tab root or with a thread open beside its list
- **THEN** the bottom `NavigationBar` is shown, and a sub-route alone on screen shows no navigation

#### Scenario: A sub-route alone at compact width hides navigation

- **WHEN** the window is compact width and a sub-route fills the content area
- **THEN** no navigation bar or rail is shown
