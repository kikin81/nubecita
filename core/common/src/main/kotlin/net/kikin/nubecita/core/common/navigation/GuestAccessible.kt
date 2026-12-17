package net.kikin.nubecita.core.common.navigation

import androidx.navigation3.runtime.NavKey

/**
 * Marks a route a guest (someone browsing without an account) may open.
 *
 * Routes are private unless they say otherwise: a [NavKey] that does not
 * implement this interface is treated as needing an account, so a new screen
 * nobody classified shows a guest the sign-in prompt instead of a broken page.
 * A key that is public only for some values overrides [guestAccessible]; the
 * profile route does, because `Profile(handle = null)` is the account's own
 * "You" tab.
 *
 * Read it through [isGuestAccessible], never with an `is` check, so the
 * per-instance answer is respected.
 */
interface GuestAccessible {
    val guestAccessible: Boolean get() = true
}

/** Whether a guest may open this route. Private unless the key says otherwise. */
val NavKey.isGuestAccessible: Boolean
    get() = (this as? GuestAccessible)?.guestAccessible == true
