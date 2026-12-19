package net.kikin.nubecita.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.posting.PostingRepository
import net.kikin.nubecita.core.posting.ThreadPostContent
import net.kikin.nubecita.core.posting.ThreadSubmission
import timber.log.Timber
import javax.inject.Inject

/**
 * Debug-only adb trigger that publishes a two-post thread through
 * [PostingRepository.publishThread], to check the batch against the real server
 * (nubecita-951m.1). It lives in the debug source set so a release build cannot
 * contain it.
 *
 * ```
 * adb shell am broadcast -n net.kikin.nubecita/.debug.ThreadProbeReceiver \
 *   --es first "<text>" --es second "<text>"
 * ```
 *
 * Add `--ez again true` to send the same [ThreadSubmission] (same rkeys) a second
 * time and log what the server answers to the repeated keys.
 *
 * It logs under tag `ThreadProbe` and only ever the returned URIs or an error's
 * class names and message; never post text. Delete this file and its manifest
 * entry when the thread composer ships.
 */
@AndroidEntryPoint
class ThreadProbeReceiver : BroadcastReceiver() {
    @Inject
    lateinit var postingRepository: PostingRepository

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val first = intent.getStringExtra(EXTRA_FIRST)
        val second = intent.getStringExtra(EXTRA_SECOND)
        if (first == null || second == null) {
            Timber.tag(TAG).e("need both --es first <text> and --es second <text>")
            return
        }
        val again = intent.getBooleanExtra(EXTRA_AGAIN, false)
        // goAsync keeps the process and the receiver alive until the network calls finish.
        val pending = goAsync()
        CoroutineScope(Dispatchers.Default).launch {
            try {
                val submission =
                    ThreadSubmission(
                        posts = listOf(ThreadPostContent(text = first), ThreadPostContent(text = second)),
                        rkeys = postingRepository.newRkeys(2),
                    )
                log(prefix = "", result = postingRepository.publishThread(submission))
                if (again) {
                    log(prefix = "again: ", result = postingRepository.publishThread(submission))
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                Timber.tag(TAG).e("probe threw %s: %s", error.javaClass.name, error.message)
            } finally {
                pending.finish()
            }
        }
    }

    private fun log(
        prefix: String,
        result: Result<List<*>>,
    ) {
        result
            .onSuccess { uris -> Timber.tag(TAG).i("%suris=%s", prefix, uris.joinToString { it.toString() }) }
            .onFailure { error ->
                val cause = error.cause
                Timber.tag(TAG).e(
                    "%sfailed %s: %s%s",
                    prefix,
                    error.javaClass.name,
                    error.message,
                    if (cause == null) "" else " <- ${cause.javaClass.name}: ${cause.message}",
                )
            }
    }

    private companion object {
        const val TAG = "ThreadProbe"
        const val EXTRA_FIRST = "first"
        const val EXTRA_SECOND = "second"
        const val EXTRA_AGAIN = "again"
    }
}
