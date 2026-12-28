package net.kikin.nubecita.feature.notifications.impl

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.navigation3.runtime.NavKey
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import net.kikin.nubecita.core.common.mvi.UiEffect
import net.kikin.nubecita.core.common.mvi.UiEvent
import net.kikin.nubecita.core.common.mvi.UiState
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.NotificationFilter
import net.kikin.nubecita.data.models.NotificationItemUi

/**
 * One frame's worth of UI state for the Notifications screen.
 *
 * `items`, `activeFilter`, `cursor`, and `hasMore` are flat fields per the
 * MVI convention's "independent flags stay flat" rule. `loadStatus` is a
 * sealed sum (per the amended convention's "mutually-exclusive view modes"
 * carve-out) so the type system makes invalid combinations like
 * `Refreshing && Appending` unrepresentable. Initial value is
 * [NotificationsLoadStatus.InitialLoading] because the VM fires its first
 * fetch from `init` — the screen sees a loading frame on the very first
 * recomposition without an intermediate Idle blink.
 */
@Immutable
internal data class NotificationsState(
    val items: ImmutableList<NotificationItemUi> = persistentListOf(),
    val activeFilter: NotificationFilter = NotificationFilter.All,
    val loadStatus: NotificationsLoadStatus = NotificationsLoadStatus.InitialLoading,
    val cursor: String? = null,
    val hasMore: Boolean = true,
    /**
     * Actor list backing the avatar-stack disclosure sheet. Non-null when
     * the sheet is open; null when closed. Owned by the VM (not local
     * Compose state) so the sheet survives configuration changes via the
     * same state-restoration plumbing the rest of the screen uses, and so
     * the unit-tested reducer is the single source of truth for sheet
     * visibility transitions.
     */
    val actorListSheet: ImmutableList<AuthorUi>? = null,
    /** Something arrived that is not in [items]. Only after [NotificationsEvent.FollowNewArrivals]. */
    val hasNewArrivals: Boolean = false,
) : UiState

/**
 * Mutually-exclusive load lifecycle for the notifications surface. At any
 * instant the VM is in exactly one of these states; the type system
 * prevents `Refreshing && Appending` combinations that boolean flags
 * would otherwise allow.
 */
internal sealed interface NotificationsLoadStatus {
    /** No load is in flight. */
    @Immutable
    data object Idle : NotificationsLoadStatus

    /** First load (the screen has no rows yet). */
    @Immutable
    data object InitialLoading : NotificationsLoadStatus

    /** Pull-to-refresh in progress; existing rows are still rendered. */
    @Immutable
    data object Refreshing : NotificationsLoadStatus

    /** Append-on-scroll in progress; existing rows are still rendered. */
    @Immutable
    data object Appending : NotificationsLoadStatus

    /**
     * Initial load failed. Sticky — the screen renders a full-screen
     * retry layout against this state. Refresh / append failures preserve
     * the existing rows and emit [NotificationsEffect.ShowError] instead
     * of flipping the load status.
     */
    @Immutable
    data class InitialError(
        val error: NotificationsError,
    ) : NotificationsLoadStatus
}

/**
 * UI-resolvable error categories surfaced by the notifications VM. The
 * screen maps each variant to a `stringResource` call when rendering — the
 * VM stays Android-resource-free. Same shape as `:feature:feed:impl`'s
 * `FeedError`: the VM hands the screen a typed error value, not pre-
 * rendered text.
 */
internal enum class NotificationsError {
    /** Underlying network or transport failure (IOException, timeouts). */
    Network,

    /**
     * No authenticated session — typically because the access token
     * couldn't be refreshed or the user signed out from another device.
     */
    Unauthenticated,

    /** Anything else (server 5xx, decode failure, unexpected throwable). */
    Unknown,
}

/**
 * Resolve the Snackbar copy resource for this error variant. Lives next
 * to the enum (not the screen) so adding a new variant forces a single
 * exhaustive `when` to grow at the data location — the screen's effects
 * collector just calls `context.getString(error.snackbarMessageRes())`
 * per emission and stays Android-resource-free of the mapping itself.
 */
@StringRes
internal fun NotificationsError.snackbarMessageRes(): Int =
    when (this) {
        NotificationsError.Network -> R.string.notifications_snackbar_error_network
        NotificationsError.Unauthenticated -> R.string.notifications_snackbar_error_unauthenticated
        NotificationsError.Unknown -> R.string.notifications_snackbar_error_unknown
    }

internal sealed interface NotificationsEvent : UiEvent {
    /** Pull-to-refresh; resets the cursor and re-fetches the head of the list. */
    data object Refresh : NotificationsEvent

    /** Append-on-scroll; fetches the next page using the current cursor. */
    data object LoadMore : NotificationsEvent

    /**
     * User selected a filter chip. Identity-of-filter no-op'd in the
     * reducer; switching filters resets cursor + items and re-fetches.
     */
    data class FilterSelected(
        val filter: NotificationFilter,
    ) : NotificationsEvent

    /**
     * User tapped a notification row. The VM resolves the deep-link
     * target by reason and emits [NotificationsEffect.NavigateTo].
     */
    data class RowTapped(
        val item: NotificationItemUi,
    ) : NotificationsEvent

    /**
     * User tapped the avatar stack (chevron disclosure) on an aggregated
     * row. The reducer sets [NotificationsState.actorListSheet] to the
     * aggregated row's actors so the screen renders the bottom-sheet
     * actor list.
     */
    data class AvatarStackTapped(
        val item: NotificationItemUi.Aggregated,
    ) : NotificationsEvent

    /**
     * User dismissed the actor-list sheet (swipe-down, scrim tap, or back
     * press). The reducer clears [NotificationsState.actorListSheet].
     */
    data object SheetDismissed : NotificationsEvent

    /**
     * The user navigated away from the Notifications tab (top-level key
     * transitioned away from `NotificationsTab`) or the screen left
     * composition. Fire-and-forget `updateSeen(now)` — failures are
     * swallowed because the next 60s `getUnreadCount` poll corrects the
     * count.
     */
    data object TabExited : NotificationsEvent

    /**
     * The screen stays up without being navigated to (the third panel of the Android XR workspace),
     * so it can't rely on being opened to be current. From now on [NotificationsState.hasNewArrivals]
     * says when there is something to load.
     */
    data object FollowNewArrivals : NotificationsEvent
}

internal sealed interface NotificationsEffect : UiEffect {
    /**
     * Surface-able, non-sticky error (snackbar). Carries a typed
     * [NotificationsError] — the screen maps each variant to the correct
     * `stringResource` at render time. Mirrors
     * `:feature:feed:impl`'s `FeedEffect.ShowError(error: FeedError)`
     * shape; the VM stays Android-resource-free.
     */
    @Immutable
    data class ShowError(
        val error: NotificationsError,
    ) : NotificationsEffect

    /**
     * Push a sub-route NavKey onto `MainShell`'s inner back stack via
     * `LocalMainShellNavState`. The screen collector resolves the
     * `CompositionLocal` (which the ViewModel can't see) and calls
     * `add(key)`. Matches the cross-tab navigation pattern established
     * by `:feature:feed:impl`'s `FeedEffect.NavigateTo`.
     */
    @Immutable
    data class NavigateTo(
        val target: NavKey,
    ) : NotificationsEffect
}
