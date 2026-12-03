package net.kikin.nubecita.feature.videoplayer.impl.ui

import net.kikin.nubecita.feature.videoplayer.impl.VideoPlayerLoadStatus

/**
 * Whether a hardware Tab on the player should be held back (consumed and replayed
 * once the controls have composed) because it is revealing hidden controls. Only a
 * ready video has controls to reveal: in the loading and error states, and in
 * picture-in-picture where the controls never show, Tab goes through untouched, so
 * it can reach the error screen's Retry button.
 */
internal fun holdsTabToRevealControls(
    loadStatus: VideoPlayerLoadStatus,
    areControlsVisible: Boolean,
    isInPip: Boolean,
): Boolean = loadStatus == VideoPlayerLoadStatus.Ready && !areControlsVisible && !isInPip
