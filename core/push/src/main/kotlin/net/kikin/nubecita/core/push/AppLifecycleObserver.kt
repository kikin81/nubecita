package net.kikin.nubecita.core.push

import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import timber.log.Timber

/**
 * Wires [MutedActorRepository] to the app's foreground lifecycle. Hydrates
 * the in-memory snapshot from DataStore at [start] time, then refreshes the
 * snapshot whenever the process enters the foreground via
 * `Lifecycle.Event.ON_START` on the [ProcessLifecycleOwner].
 *
 * The 12-hour debounce inside [MutedActorRepository.refresh] guards against
 * a burst of `ON_START` deliveries during quick app-switch flicker — only
 * the first cross-window refresh actually hits the network.
 *
 * Mutes belong to an account, so nothing is fetched while the reader browses
 * signed out; a guest signing in forces a refresh for the new account.
 *
 * Lifecycle dependency is injectable for tests (default
 * `ProcessLifecycleOwner.get().lifecycle`); instrumented coverage in
 * `:core:push/src/androidTest/...` exercises the real ProcessLifecycleOwner.
 */
class AppLifecycleObserver(
    private val mutedActorRepository: MutedActorRepository,
    private val sessionStateProvider: SessionStateProvider,
    private val scope: CoroutineScope,
    // Null in production; resolved on the main thread inside [start]. Kept out of
    // the constructor so the observer can be CONSTRUCTED off the main thread during
    // deferred startup — `ProcessLifecycleOwner.get()` is main-thread-only and was
    // blocking Application.onCreate (nubecita-jicb). Tests inject a fake directly.
    private val lifecycle: Lifecycle? = null,
) : DefaultLifecycleObserver {
    /**
     * Tracks the [start]-launched disk-hydration job so [onStart] can `join`
     * it before refreshing — guards against the race documented on
     * [onStart].
     */
    private var hydrationJob: Job? = null

    /**
     * Registers the observer with the process lifecycle and triggers the
     * disk-cache hydration. Idempotent — re-registering an already-attached
     * observer is a no-op in [androidx.lifecycle.LifecycleRegistry].
     *
     * MUST be invoked on the main thread: both [ProcessLifecycleOwner.get] and
     * [Lifecycle.addObserver] are main-thread-only.
     */
    fun start() {
        val lifecycle = lifecycle ?: ProcessLifecycleOwner.get().lifecycle
        hydrationJob = scope.launch { mutedActorRepository.loadFromDisk() }
        scope.launch {
            // A guest signing in: the 12-hour debounce knows nothing of the new
            // account, so force its first fetch. A cold start that resolves
            // straight to SignedIn is left to onStart.
            var wasSignedOut = false
            sessionStateProvider.state.collect { state ->
                when (state) {
                    SessionState.SignedOut -> wasSignedOut = true
                    is SessionState.SignedIn ->
                        if (wasSignedOut) {
                            wasSignedOut = false
                            hydrationJob?.join()
                            refresh(force = true)
                        }
                    SessionState.Loading -> Unit
                }
            }
        }
        lifecycle.addObserver(this)
    }

    override fun onStart(owner: LifecycleOwner) {
        scope.launch {
            // Wait for the initial disk hydration to finish before kicking
            // off the foreground refresh. `LifecycleRegistry.addObserver`
            // synchronously dispatches catch-up events up to the current
            // state, so if the process is already STARTED when `start()`
            // runs, this `onStart` fires immediately and can race the
            // launched `loadFromDisk` — without the join, a fast refresh
            // could write the fresh network snapshot first and then
            // `loadFromDisk` could overwrite it with stale disk data.
            hydrationJob?.join()
            // A cold start reaches ON_START while the session is still Loading;
            // wait for it, then fetch only for a signed-in account.
            if (sessionStateProvider.state.first { it !is SessionState.Loading } is SessionState.SignedIn) {
                refresh(force = false)
            }
        }
    }

    private suspend fun refresh(force: Boolean) {
        mutedActorRepository
            .refresh(force = force)
            .onFailure {
                Timber.tag(TAG).w(
                    it,
                    "MutedActorRepository.refresh() failed — will retry on the next foreground event",
                )
            }
    }

    private companion object {
        const val TAG = "PushLifecycle"
    }
}
