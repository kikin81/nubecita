# Spec Delta

## ADDED Requirements

### Requirement: List-detail pane count follows window width

The inner list-detail layout SHALL show one pane below 600dp, at most two panes from 600dp to under 1200dp, and up to three panes from 1200dp.

#### Scenario: Unfolded foldable shows two panes

- **WHEN** the window is 880dp wide and the active stack holds a list, a thread and a reply composer
- **THEN** only the thread and the composer are shown

#### Scenario: Large tablet shows three panes

- **WHEN** the window is 1280dp wide and the active stack holds a list, a thread and a reply composer
- **THEN** the list, the thread and the composer are all shown

### Requirement: Replying from a list closes an open thread

When the user replies to or quotes a post from a list while a thread is open beside it, the thread and anything above the list SHALL be removed from the active tab's stack before the composer opens, so the list holding that post stays visible. When no composer is open this applies at every width.

#### Scenario: Reply from the Feed with a thread open

- **WHEN** a thread is open in the detail pane and the user taps Reply on a post in the Feed list pane
- **THEN** the thread closes and the composer opens beside the Feed
