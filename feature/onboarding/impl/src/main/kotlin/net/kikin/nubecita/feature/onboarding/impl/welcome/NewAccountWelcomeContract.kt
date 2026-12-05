package net.kikin.nubecita.feature.onboarding.impl.welcome

import androidx.compose.runtime.Immutable
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState

/** The welcome's steps, in order. */
enum class WelcomeStep { Welcome, Interests, Follow, Feeds }

/** A suggested account row. */
@Immutable
data class WelcomeAccountUi(
    val did: String,
    val handle: String,
    val displayName: String?,
    val avatarUrl: String?,
    val description: String?,
)

/** A suggested feed row. */
@Immutable
data class WelcomeFeedUi(
    val uri: String,
    val displayName: String,
    val creatorHandle: String,
    val avatarUrl: String?,
    val description: String?,
)

data class NewAccountWelcomeState(
    val step: WelcomeStep = WelcomeStep.Welcome,
    val handle: String = "",
    /** `null` when the account has no display name of its own. */
    val displayName: String? = null,
    val nubecitaFollowed: Boolean = false,
    val nubecitaFollowInFlight: Boolean = false,
    val selectedTags: ImmutableSet<String> = persistentSetOf(),
    val accounts: ImmutableList<WelcomeAccountUi> = persistentListOf(),
    val selectedAccountDids: ImmutableSet<String> = persistentSetOf(),
    val accountsLoading: Boolean = false,
    val followInFlight: Boolean = false,
    val feeds: ImmutableList<WelcomeFeedUi> = persistentListOf(),
    val pinnedFeedUris: ImmutableSet<String> = persistentSetOf(),
    val feedsLoading: Boolean = false,
) : UiState

sealed interface NewAccountWelcomeEvent : UiEvent {
    data object ToggleNubecitaFollow : NewAccountWelcomeEvent

    data class ToggleTag(
        val tag: String,
    ) : NewAccountWelcomeEvent

    data class ToggleAccount(
        val did: String,
    ) : NewAccountWelcomeEvent

    data class ToggleFeed(
        val uri: String,
    ) : NewAccountWelcomeEvent

    /** Advances from Welcome or Interests. */
    data object Next : NewAccountWelcomeEvent

    /** Follows every selected account, then advances to Feeds. */
    data object FollowSelected : NewAccountWelcomeEvent

    /** Leaves the whole flow from the current step. */
    data object Skip : NewAccountWelcomeEvent

    /** Finishes the flow from Feeds. */
    data object Done : NewAccountWelcomeEvent
}

sealed interface NewAccountWelcomeEffect : UiEffect {
    data object Close : NewAccountWelcomeEffect

    data class ShowFollowPartialFailure(
        val failed: Int,
    ) : NewAccountWelcomeEffect

    data object ShowError : NewAccountWelcomeEffect
}
