# Spec Delta

## MODIFIED Requirements

### Requirement: Adaptive presentation of the Settings/About surfaces
The Settings, About, and About-licenses routes SHALL present full-screen below 840dp of width and, from 840dp, as a single shared, content-swapping centered dialog, like the other routes tagged `adaptiveDialog` (the contributor opting in only via that tag, with no per-feature navigation logic).

#### Scenario: Phone pushes full-screen pages
- **WHEN** the window is narrower than 840dp (a phone, an unfolded foldable, a tablet in portrait) and the user navigates Settings → About → Open source licenses
- **THEN** each destination is presented as a full-screen page pushed onto the back stack

#### Scenario: Tablet swaps content within one dialog
- **WHEN** the window is at least 840dp wide (a tablet in landscape, a desktop window) and the user navigates Settings → About → Open source licenses
- **THEN** the content is swapped within a single centered dialog (one scrim and card), not stacked as multiple dialogs
- **AND** a back affordance returns to the previous content within the same dialog
- **AND** dismissing the first dialog level closes the dialog and returns to the underlying screen
