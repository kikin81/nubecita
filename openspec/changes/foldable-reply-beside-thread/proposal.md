# Proposal

## Why

On an unfolded foldable or a tablet, replying to a post covers the thread you are answering with a dialog, so you write without seeing what you reply to. And video ignores the hinge outside the fullscreen player: the vertical feed has no tabletop layout and comments still open over the split. Google Play's Tier 1 "Adaptive differentiated" asks for exactly this kind of per-posture experience. Design: `docs/superpowers/specs/2026-12-02-large-screen-badge-and-foldable-differentiator-design.md` (Epic 2).

## What Changes

- A reply or quote opens as a pane beside where it came from: thread | composer, or list | composer, on windows from 600dp; feed | thread | composer from 1200dp. Below 600dp it stays full-screen. If the spike shows 1.3.0 cannot show list | composer, list-origin replies keep the new-post rule.
- The list-detail layout shows at most two panes below 1200dp and up to three from 1200dp.
- Replying from a list while a thread is open closes the thread first.
- Tapping Reply on another post while the reply composer is open retargets it when empty, or asks before discarding a draft.
- The post being replied to is highlighted in the adjacent pane.
- Replies from the vertical video feed follow the new-post rule (full-screen below 840dp, dialog from 840dp). Replies from the media viewer and the fullscreen video player are unchanged: outer shell, full-screen at every width.
- Tabletop posture for the vertical video feed, comments on the flat half in the fullscreen player, and the split sized from the real fold bounds.

## Non-goals

- Bumping `material3-adaptive-navigation3` past 1.3.0 (a bump touches every list-detail tab; file it separately if needed).
- Drag and drop between panes.
- Changes to the outer-shell composer used by the fullscreen video player and the media viewer.
- Keyboard and mouse work (change `large-screen-badge-readiness`).

## Capabilities

### New Capabilities
- `foldable-posture`: how video surfaces lay out in tabletop posture and where the split falls relative to the fold.

### Modified Capabilities
- `feature-composer`: replies and quotes open beside their origin on wide windows, and an open reply composer can be retargeted.
- `app-navigation-shell`: list-detail pane count follows window width, and replying from a list closes an open thread.

## Impact

- `:app` (`MainShell` directive, `AdaptiveDialogSceneStrategy`), `:core:common` (`MainShellNavState.addAbove`, list-detail role helper, reply-pane metadata), `:core:post-interactions-ui` (`openReplyComposer`, reply-target lookup), `:feature:composer:api` / `:impl`, `:feature:feed:impl`, `:feature:postdetail:impl`, `:feature:profile:impl`, `:feature:search:impl`, `:feature:notifications:impl`, `:feature:videos:impl`, `:feature:videoplayer:impl`.
- New strings for the retarget prompt (en, es-419, pt-BR).
- No new dependencies; MVI baseline kept (retarget uses the nav state's existing snapshot-backed results, not an event bus).
- Depends on `large-screen-badge-readiness` (840dp cutoff, container-based composer surfaces, keyboard focus rule). bd epic `nubecita-s3am`.
