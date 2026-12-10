package net.kikin.nubecita.core.review

import android.app.Activity
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import net.kikin.nubecita.core.analytics.AnalyticsClient
import net.kikin.nubecita.core.analytics.ReviewBlockReason
import net.kikin.nubecita.core.analytics.ReviewFlowError
import net.kikin.nubecita.core.analytics.ReviewFlowStage
import net.kikin.nubecita.core.analytics.ReviewPromptBlocked
import net.kikin.nubecita.core.analytics.ReviewRequested
import net.kikin.nubecita.core.analytics.ReviewTrigger
import net.kikin.nubecita.core.common.coroutines.IoDispatcher
import net.kikin.nubecita.core.common.coroutines.runCatchingCancellable
import timber.log.Timber
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import kotlin.time.Clock

/**
 * Orchestrates the post-publish in-app review request (design D5/D6):
 *
 * 1. Increment the successful-post counter (always).
 * 2. If [ReviewPolicy] says ineligible, log the blocking rule (once per rule
 *    per day) and stop.
 * 3. Request the review flow; on success **record the attempt** (the Play quota
 *    keys on the request and there is no submission signal, so a request — not a
 *    completed review — is the spent attempt), then launch the review UI.
 *
 * A failed *request* is not recorded (a later eligible publish retries — no
 * storm); a failed *launch* keeps the recorded attempt (Play already counted
 * it). Either failure is reported as `review_flow_error`. Everything runs on
 * [dispatcher] (off the main thread) and is fail-silent: any Play/storage error
 * is logged, never surfaced to the user.
 */
internal class DefaultReviewManager
    @Inject
    constructor(
        private val reviewClient: ReviewClient,
        private val preferences: ReviewPreferences,
        private val installTimeProvider: InstallTimeProvider,
        private val clock: Clock,
        @param:IoDispatcher private val dispatcher: CoroutineDispatcher,
        private val analytics: AnalyticsClient,
    ) : ReviewManager {
        // "<reason>@<epoch day>" keys already logged by this process. The
        // manager is a singleton, so this lives as long as the process.
        private val loggedBlocks: MutableSet<String> = ConcurrentHashMap.newKeySet()

        override suspend fun onPostPublished(activity: Activity) {
            withContext(dispatcher) {
                runCatchingCancellable { preferences.incrementPostCount() }
                    .onFailure { Timber.tag(TAG).w(it, "incrementPostCount failed") }
            }
            onPositiveMoment(activity, ReviewTrigger.Post)
        }

        override suspend fun onPositiveMoment(
            activity: Activity,
            trigger: ReviewTrigger,
        ) {
            withContext(dispatcher) {
                runCatchingCancellable {
                    val state = preferences.currentState()
                    val now = clock.now()
                    val blocked = ReviewPolicy.blockingReason(state, installTimeProvider.firstInstallTime(), now)
                    if (blocked != null) {
                        logBlockedOncePerDay(trigger, blocked, state)
                        return@runCatchingCancellable
                    }

                    // requestReview may throw (offline / no Play Store) → NOT
                    // recorded, so a later eligible moment retries.
                    val handle =
                        runCatchingCancellable { reviewClient.requestReview(activity) }
                            .getOrElse { error ->
                                Timber.tag(TAG).w(error, "requestReview failed")
                                if (logBlockedOncePerDay(trigger, ReviewBlockReason.RequestFlowFailed, state)) {
                                    analytics.log(ReviewFlowError(ReviewFlowStage.Request, trigger, errorLabel(error)))
                                }
                                return@runCatchingCancellable
                            }
                    preferences.recordReviewRequested(now)
                    analytics.log(ReviewRequested(trigger))

                    // The attempt is already spent; a launch failure is swallowed.
                    // At most one launch per request, so no deduplication.
                    runCatchingCancellable { reviewClient.launchReview(activity, handle) }
                        .onFailure {
                            Timber.tag(TAG).w(it, "launchReview failed")
                            analytics.log(ReviewFlowError(ReviewFlowStage.Launch, trigger, errorLabel(it)))
                        }
                }.onFailure {
                    Timber.tag(TAG).w(it, "onPositiveMoment failed")
                }
            }
        }

        /**
         * Logs [reason] unless it was already logged today in this process, and
         * says whether it did. Gallery closes alone would otherwise send one
         * event per close; once a day per reason still counts every blocked
         * reader, which is the question the event answers.
         */
        private fun logBlockedOncePerDay(
            trigger: ReviewTrigger,
            reason: ReviewBlockReason,
            state: ReviewState,
        ): Boolean {
            val today = today()
            // Only today's keys matter; dropping earlier days keeps the set at
            // most one entry per reason however long the process lives.
            loggedBlocks.removeIf { !it.endsWith("@$today") }
            if (!loggedBlocks.add("${reason.wire}@$today")) return false
            analytics.log(
                ReviewPromptBlocked(
                    trigger = trigger,
                    reason = reason,
                    activeDays = state.activeDayCount,
                    likes = state.likeCount,
                    posts = state.successfulPostCount,
                ),
            )
            return true
        }

        // The full class name: never empty (an anonymous class has no simple
        // name) and needs no Kotlin reflection. GA4 truncates values at 100.
        private fun errorLabel(error: Throwable): String = (error as? ReviewFlowException)?.code ?: error.javaClass.name.take(GA4_VALUE_MAX)

        /** The reader's local day, so a late-night session and the next morning are two days. */
        private fun today(): Long =
            clock
                .now()
                .toLocalDateTime(TimeZone.currentSystemDefault())
                .date
                .toEpochDays()
                .toLong()

        override suspend fun recordActiveDay() {
            withContext(dispatcher) {
                runCatchingCancellable { preferences.recordActiveDay(today()) }
                    .onFailure { Timber.tag(TAG).w(it, "recordActiveDay failed") }
            }
        }

        override suspend fun recordLike() {
            withContext(dispatcher) {
                runCatchingCancellable { preferences.recordLike() }
                    .onFailure { Timber.tag(TAG).w(it, "recordLike failed") }
            }
        }

        // Failures log at `w` (not `d`) so integration/storage issues are visible
        // in logcat, and not `e` so an expected offline failure does not reach
        // Crashlytics — matches `DefaultModerationRepository`.
        private companion object {
            const val TAG = "ReviewManager"
            const val GA4_VALUE_MAX = 100
        }
    }
