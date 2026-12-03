# Spec Delta

## MODIFIED Requirements

### Requirement: Sub-routes opened from a detail pane stack within the detail region

On Medium and Expanded widths, the first `listPane()` entry in the active tab's segment anchors the list pane, and later list- or detail-tagged entries stack in the detail region (even with `listPane()` metadata). The list pane SHALL stay visible and keep its scroll state, unless a reply composer shown as the extra pane takes its place below 1200dp. On Compact width, pushes stack full-screen. Sub-routes without pane metadata render full-screen.

#### Scenario: Author tap from PostDetail keeps the list pane

- **GIVEN** a Medium/Expanded window with the active tab's back stack `[Feed, PostDetail(p)]` rendered as Feed (list) | PostDetail (detail)
- **WHEN** the user taps the post author, pushing `Profile(handle = "…")` so the stack becomes `[Feed, PostDetail(p), Profile(…)]`
- **THEN** the **left pane SHALL still render Feed** (the list anchor), and the right (detail) pane SHALL render `Profile(…)` stacked over `PostDetail(p)` — the list pane SHALL NOT be replaced by `Profile`

#### Scenario: Back pops within the detail region

- **GIVEN** the stack `[Feed, PostDetail(p), Profile(…)]` rendered as Feed | Profile on Medium/Expanded
- **WHEN** the user presses Back
- **THEN** `Profile(…)` SHALL be popped, the detail pane SHALL return to `PostDetail(p)`, and the left pane SHALL still render Feed (i.e. the view returns to Feed | PostDetail)

#### Scenario: Nested detail from a detail pane does not re-anchor the list

- **GIVEN** the stack `[Search, PostDetail(a)]` rendered as Search (list) | PostDetail(a) on Expanded
- **WHEN** a sub-route opened from the detail pane pushes another detail-region entry (e.g. a quoted `PostDetail(b)`)
- **THEN** the left pane SHALL still render Search, and the detail pane SHALL render the newly pushed entry stacked over `PostDetail(a)`

#### Scenario: Compact width still stacks full-screen

- **GIVEN** a Compact window with the active stack `[Feed, PostDetail(p)]` rendered single-pane (PostDetail full-screen)
- **WHEN** the user taps the post author, pushing `Profile(…)`
- **THEN** `Profile(…)` SHALL render full-screen as the top of the single-pane stack, and Back SHALL return to `PostDetail(p)` — behavior unchanged from today

#### Scenario: A reply composer takes the list's place below 1200dp

- **GIVEN** an 880dp window with the active stack `[Feed, PostDetail(p)]` rendered as Feed | PostDetail(p)
- **WHEN** the user replies in the thread, pushing the reply composer as the extra pane
- **THEN** PostDetail(p) | composer SHALL be shown and Feed SHALL NOT, and closing the composer SHALL show Feed | PostDetail(p) again with Feed's scroll position kept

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

When the user replies to or quotes a post from a list while a thread is open beside it, the thread and anything above the list SHALL be removed from the active tab's stack before the composer opens, so the list holding that post stays visible. If a composer is hidden in that part of the stack, nothing SHALL be removed and the new composer SHALL open on top, so its draft is kept. When no composer is open this applies at every width.

#### Scenario: Reply from the Feed with a thread open

- **WHEN** a thread is open in the detail pane and the user taps Reply on a post in the Feed list pane
- **THEN** the thread closes and the composer opens beside the Feed, or over the Feed in the new-post presentation where list-origin replies use it (see `feature-composer`)

#### Scenario: A hidden draft is kept

- **WHEN** a reply composer holding a draft is hidden behind a profile opened from the thread, and the user taps Reply on a post in the Feed list pane
- **THEN** nothing is removed from the stack, the new composer opens on top, and Back returns through the profile to the first composer with its draft
