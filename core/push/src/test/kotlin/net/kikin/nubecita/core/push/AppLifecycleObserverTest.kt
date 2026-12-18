package net.kikin.nubecita.core.push

import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.auth.SessionStateProvider
import net.kikin.nubecita.core.testing.MainDispatcherExtension
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class AppLifecycleObserverTest {
    @JvmField
    @RegisterExtension
    val mainDispatcherExtension = MainDispatcherExtension(UnconfinedTestDispatcher())

    @Test
    fun `a guest browsing signed out never fetches mutes`() =
        runObserverTest(MutableStateFlow(SessionState.SignedOut)) { fixture ->
            fixture.observer.start()
            fixture.registry.currentState = Lifecycle.State.STARTED
            runCurrent()

            coVerify(exactly = 0) { fixture.repository.refresh(any()) }
        }

    @Test
    fun `a cold start waits for the session, then fetches for a signed-in account`() =
        runObserverTest(MutableStateFlow(SessionState.Loading)) { fixture ->
            fixture.observer.start()
            fixture.registry.currentState = Lifecycle.State.STARTED
            runCurrent()
            coVerify(exactly = 0) { fixture.repository.refresh(any()) }

            fixture.session.value = SIGNED_IN
            runCurrent()

            coVerify(exactly = 1) { fixture.repository.refresh(false) }
            coVerify(exactly = 0) { fixture.repository.refresh(true) }
        }

    @Test
    fun `a guest signing in forces a fetch for the new account`() =
        runObserverTest(MutableStateFlow(SessionState.SignedOut)) { fixture ->
            fixture.observer.start()
            fixture.registry.currentState = Lifecycle.State.STARTED
            runCurrent()

            fixture.session.value = SIGNED_IN
            runCurrent()

            coVerify(exactly = 1) { fixture.repository.refresh(true) }
        }

    private fun runObserverTest(
        session: MutableStateFlow<SessionState>,
        block: suspend TestScope.(Fixture) -> Unit,
    ) = runTest(mainDispatcherExtension.dispatcher) {
        val repository = mockk<MutedActorRepository>(relaxed = true)
        coEvery { repository.refresh(any()) } returns Result.success(Unit)
        val owner = FakeLifecycleOwner()
        // createUnsafe skips the main-thread check, so the test drives the lifecycle synchronously.
        val registry = LifecycleRegistry.createUnsafe(owner).also { owner.registry = it }
        val scope = CoroutineScope(mainDispatcherExtension.dispatcher + Job())
        val provider =
            object : SessionStateProvider {
                override val state = session

                override suspend fun refresh() = Unit
            }
        val fixture = Fixture(AppLifecycleObserver(repository, provider, scope, registry), repository, session, registry, owner)
        try {
            block(fixture)
        } finally {
            // The session collector never ends on its own.
            scope.cancel()
        }
    }

    private class Fixture(
        val observer: AppLifecycleObserver,
        val repository: MutedActorRepository,
        val session: MutableStateFlow<SessionState>,
        val registry: LifecycleRegistry,
        // LifecycleRegistry holds its owner weakly; keep a strong reference for the test.
        val owner: LifecycleOwner,
    )

    private class FakeLifecycleOwner : LifecycleOwner {
        lateinit var registry: LifecycleRegistry
        override val lifecycle: Lifecycle get() = registry
    }

    private companion object {
        val SIGNED_IN = SessionState.SignedIn(handle = "alice.bsky.social", did = "did:plc:alice")
    }
}
