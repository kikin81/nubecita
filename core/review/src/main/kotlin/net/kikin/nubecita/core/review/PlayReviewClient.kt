package net.kikin.nubecita.core.review

import android.app.Activity
import com.google.android.play.core.review.ReviewException
import com.google.android.play.core.review.ReviewInfo
import com.google.android.play.core.review.model.ReviewErrorCode
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import com.google.android.play.core.review.ReviewManager as PlayReviewManager

/**
 * [ReviewClient] over the real Google Play review API. A thin adapter: it
 * awaits Play's `Task`s via `kotlinx-coroutines-play-services` and shuttles the
 * `ReviewInfo` through an opaque [ReviewHandle]. The injected [playManager] is
 * created once from the application `Context`; only [launchReview] needs the
 * foreground [Activity].
 */
internal class PlayReviewClient
    @Inject
    constructor(
        private val playManager: PlayReviewManager,
    ) : ReviewClient {
        override suspend fun requestReview(activity: Activity): ReviewHandle = withPlayErrorCode { ReviewHandle(playManager.requestReviewFlow().await()) }

        override suspend fun launchReview(
            activity: Activity,
            handle: ReviewHandle,
        ) {
            withPlayErrorCode { playManager.launchReviewFlow(activity, handle.raw as ReviewInfo).await() }
        }

        /** Labels Play's own failures with their error code; anything else passes through. */
        private inline fun <T> withPlayErrorCode(block: () -> T): T =
            try {
                block()
            } catch (e: ReviewException) {
                throw ReviewFlowException(playErrorLabel(e.errorCode), e)
            }

        private fun playErrorLabel(code: Int): String =
            when (code) {
                ReviewErrorCode.PLAY_STORE_NOT_FOUND -> "play_store_not_found"
                ReviewErrorCode.INVALID_REQUEST -> "invalid_request"
                ReviewErrorCode.INTERNAL_ERROR -> "internal_error"
                else -> "play_error_$code"
            }
    }
