package net.kikin.nubecita.core.push

import android.os.Build
import kotlinx.coroutines.CancellationException
import timber.log.Timber

/**
 * Decides whether the POST_NOTIFICATIONS runtime prompt should be shown on
 * the next eligible UI surface (today: MainActivity, when a session starts or
 * is restored), and records that decision once made.
 *
 * Three-part gate:
 *  - SDK version: pre-API-33 (Android 12L and below) auto-grants
 *    POST_NOTIFICATIONS at install time, so triggering the runtime prompt
 *    is impossible. We must NOT flip the persisted "shown" flag in this
 *    case — if the user later upgrades to Android 13+, they should still
 *    get prompted on first post-upgrade login.
 *  - Persisted gate: once we've shown the prompt for this install, never
 *    show it again, regardless of whether the user granted or denied.
 *    Re-prompting on the same install would feel like an OS misfire.
 *  - The user's earlier answer: someone who declined is never asked, even
 *    when the persisted gate has no record of it (see
 *    [NotificationsPromptShownStore] for why it may not).
 *
 * Constructed at Hilt-provider time with the host's runtime
 * [Build.VERSION.SDK_INT]; unit tests construct it directly with an explicit
 * `sdkInt` so the gate's pre-API-33 branch is exercisable on the JVM.
 */
class NotificationsPromptDecider(
    private val store: NotificationsPromptShownStore,
    private val sdkInt: Int,
) {
    /**
     * True when the caller must show the prompt now. The gate is flipped
     * before returning, so a prompt that is declined or torn down is not
     * repeated on the next sign-in. A storage failure means no prompt this
     * time and leaves the gate unset: it must never cost the sign-in.
     *
     * @param alreadyDeclined what the system remembers, from
     * `Activity.shouldShowRequestPermissionRationale`.
     */
    suspend fun claimPrompt(alreadyDeclined: Boolean): Boolean =
        try {
            val shouldPrompt = sdkInt >= Build.VERSION_CODES.TIRAMISU && !store.read()
            if (shouldPrompt) store.markShown()
            shouldPrompt && !alreadyDeclined
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (failure: Exception) {
            Timber.tag(TAG).w(failure, "POST_NOTIFICATIONS prompt gate failed; no prompt this sign-in")
            false
        }

    private companion object {
        const val TAG = "NotifPromptDecider"
    }
}
