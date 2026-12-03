# Spec Delta

## MODIFIED Requirements

### Requirement: The Appearance screen is adaptive

The `Appearance` NavKey MUST be registered on `@MainShell` and tagged with `adaptiveDialog()`, so it presents full-screen below 840dp window width and as a centered dialog from 840dp window width — identical to the other Settings sub-routes. The push site MUST be a plain `navState.add(Appearance)` with no width check.

#### Scenario: Phone presents full-screen

- **WHEN** the Appearance row is tapped on a window narrower than 840dp
- **THEN** the screen occupies the full window and the bottom navigation bar is hidden.

#### Scenario: Tablet presents as a dialog

- **WHEN** the Appearance row is tapped on a window 840dp wide or wider
- **THEN** the screen renders inside the adaptive dialog scene and the Settings screen behind it stays composed.
