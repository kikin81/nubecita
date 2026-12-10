package net.kikin.nubecita.core.review

import net.kikin.nubecita.core.analytics.ReviewBlockReason
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Pure, side-effect-free eligibility predicate for the in-app review prompt.
 *
 * Conservative gate (design D4): only retained, engaged users are asked, and
 * never too often. All elapsed-time comparisons use exact [kotlin.time.Duration]
 * arithmetic — not calendar days — to stay timezone/region/reinstall-safe.
 */
internal object ReviewPolicy {
    /** Minimum lifetime successful posts before the first request. */
    const val MIN_POSTS = 3

    /** Minimum distinct days with the app open, for a reader who doesn't post. */
    const val MIN_ACTIVE_DAYS = 5

    /** Minimum lifetime likes, for a reader who doesn't post. */
    const val MIN_LIKES = 3

    /** Minimum age since first install before the first request. */
    val MIN_AGE = 3.days

    /** Hard lifetime cap on the number of review requests we will make. */
    const val MAX_LIFETIME_REQUESTS = 3

    /** Minimum time between two requests. */
    val COOLDOWN = 90.days

    fun isEligible(
        state: ReviewState,
        firstInstallTime: Instant,
        now: Instant,
    ): Boolean = blockingReason(state, firstInstallTime, now) == null

    /**
     * The rule that keeps [state] from a request, or `null` when it is eligible.
     *
     * One reason per check, in this order: the spent-request rules first, as
     * no engagement can lift them; then the install age, which a new reader
     * nearly always fails alongside engagement; engagement last, so it counts
     * only readers who pass everything else, the ones a threshold change would
     * reach.
     */
    fun blockingReason(
        state: ReviewState,
        firstInstallTime: Instant,
        now: Instant,
    ): ReviewBlockReason? =
        when {
            state.requestCount >= MAX_LIFETIME_REQUESTS -> ReviewBlockReason.MaxRequestsReached
            state.lastRequestedAt != null && (now - state.lastRequestedAt) < COOLDOWN -> ReviewBlockReason.Cooldown
            (now - firstInstallTime) < MIN_AGE -> ReviewBlockReason.MinDaysSinceInstall
            // Two ways in: writing posts, or reading on enough days to have a
            // view. Most people only read, so the post path alone never asked them.
            !(state.successfulPostCount >= MIN_POSTS || isEngagedReader(state)) -> ReviewBlockReason.InsufficientEngagement
            else -> null
        }

    private fun isEngagedReader(state: ReviewState): Boolean = state.activeDayCount >= MIN_ACTIVE_DAYS && state.likeCount >= MIN_LIKES
}
