package net.kikin.nubecita.feature.livenow.impl

import dagger.assisted.Assisted
import dagger.assisted.AssistedFactory
import dagger.assisted.AssistedInject
import dagger.hilt.android.lifecycle.HiltViewModel
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.LiveCardAction
import net.kikin.nubecita.core.analytics.LiveCardActionType
import net.kikin.nubecita.core.common.mvi.MviViewModel
import net.kikin.nubecita.feature.livenow.api.LiveNow
import net.kikin.nubecita.feature.moderation.api.Report
import net.kikin.nubecita.feature.profile.api.Profile

/**
 * Presenter for the live card. The card shows what its [route] carries, so
 * there is nothing to load: this counts what people do with it and says where
 * each action leads.
 */
@HiltViewModel(assistedFactory = LiveNowViewModel.Factory::class)
internal class LiveNowViewModel
    @AssistedInject
    constructor(
        @Assisted private val route: LiveNow,
        private val analytics: AnalyticsClient,
    ) : MviViewModel<LiveNowState, LiveNowEvent, LiveNowEffect>(route.toState()) {
        @AssistedFactory
        interface Factory {
            fun create(route: LiveNow): LiveNowViewModel
        }

        /**
         * Set by the first action that closes the card; a card closes once. It
         * stays on screen while it slides out, so the same button can be
         * activated again (a second Enter, a fast second tap). The screen pops
         * the back stack for every [LiveNowEffect.CloseThen], and a second one
         * would pop whatever the card was over.
         */
        private var closing = false

        init {
            analytics.log(LiveCardAction(LiveCardActionType.Open))
        }

        override fun handleEvent(event: LiveNowEvent) {
            when (event) {
                is LiveNowEvent.WatchFinished -> onWatchFinished(event.result)
                LiveNowEvent.OpenProfileTapped -> {
                    if (closing) return
                    closing = true
                    analytics.log(LiveCardAction(LiveCardActionType.Profile))
                    // Opened from the author's own profile, the profile is what
                    // the card is over: closing it is opening the profile.
                    // By DID, not handle: it is the account whose avatar was
                    // tapped even if the handle has changed or no longer resolves.
                    val profile = if (route.openedFromProfile) null else Profile(handle = route.did)
                    sendEffect(LiveNowEffect.CloseThen(profile))
                }
                LiveNowEvent.ReportTapped -> {
                    val cid = route.statusCid ?: return
                    if (closing) return
                    closing = true
                    analytics.log(LiveCardAction(LiveCardActionType.Report))
                    sendEffect(LiveNowEffect.CloseThen(Report.forLiveStatus(uri = route.statusUri, cid = cid)))
                }
            }
        }

        private fun onWatchFinished(result: WatchResult) {
            when (result) {
                WatchResult.OpenedApp, WatchResult.OpenedBrowser -> {
                    analytics.log(LiveCardAction(LiveCardActionType.Watch))
                    setState { copy(watchFailed = false) }
                }
                WatchResult.Refused, WatchResult.Failed -> setState { copy(watchFailed = true) }
            }
        }
    }

private fun LiveNow.toState(): LiveNowState =
    LiveNowState(
        displayName = displayName,
        handle = handle,
        did = did,
        avatarUrl = avatarUrl,
        verifiedBadge = verifiedBadge,
        title = title,
        domain = domain,
        link = link,
        thumbUrl = thumbUrl,
        canReport = statusCid != null,
    )
