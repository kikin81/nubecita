package net.kikin.nubecita.navigation

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.navigation3.runtime.NavKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.serialization.json.Json
import net.kikin.nubecita.Main
import net.kikin.nubecita.analytics.VisibleScreen
import net.kikin.nubecita.core.analytics.SignInPromptShown
import net.kikin.nubecita.core.auth.SessionState
import net.kikin.nubecita.core.common.navigation.DeepLinkRouter
import net.kikin.nubecita.core.common.navigation.Navigator
import net.kikin.nubecita.core.common.navigation.PendingAction
import net.kikin.nubecita.core.common.navigation.PushGuard
import net.kikin.nubecita.core.common.navigation.SignInAttribution
import net.kikin.nubecita.core.common.navigation.SignInTrigger
import net.kikin.nubecita.core.common.navigation.TargetStack
import net.kikin.nubecita.core.testing.RecordingAnalyticsClient
import net.kikin.nubecita.feature.composer.api.ComposerRoute
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.login.api.Login
import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute
import net.kikin.nubecita.feature.notifications.api.NotificationsTab
import net.kikin.nubecita.feature.settings.api.Settings
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

internal class AppSignInGateTest {
    private val signedIn = SessionState.SignedIn(handle = "alice.test", did = "did:plc:alice")
    private val reply = ComposerRoute(replyToUri = "at://did:plc:x/app.bsky.feed.post/1")
    private val viewer = MediaViewerRoute(postUri = "at://did:plc:x/app.bsky.feed.post/1", imageIndex = 0)

    private var session: SessionState = SessionState.SignedOut
    private var clock = 1_000_000L
    private val navigator = FakeNavigator()
    private val router = RecordingDeepLinkRouter()
    private val pending = mutableStateOf<PendingSignIn?>(null)
    private val resumed = mutableListOf<PendingAction>()
    private val analytics = RecordingAnalyticsClient()
    private val attribution = SignInAttribution()
    private val visibleScreen = VisibleScreen().apply { onShellTop(Feed) }
    private val gate = newGate()

    private fun newGate(signInInMainWindow: ((PendingAction, SignInTrigger) -> Unit)? = null): AppSignInGate =
        AppSignInGate(
            navigator = navigator,
            deepLinkRouter = router,
            sessionState = { session },
            pending = pending,
            resume = resumed::add,
            analytics = analytics,
            attribution = attribution,
            visibleScreen = visibleScreen,
            signInInMainWindow = signInInMainWindow,
            now = { clock },
        ).also(navigator::setPushGuard)

    private fun prompts(): List<SignInPromptShown> = analytics.events.filterIsInstance<SignInPromptShown>()

    @Test
    fun `a tap that needs an account logs a prompt on the screen it was on`() {
        gate.request(PendingAction.Like(uri = "at://p", cid = "c"), SignInTrigger.Like)

        assertEquals(listOf(SignInPromptShown(trigger = "like", surface = "feed")), prompts())
        assertEquals(SignInTrigger.Like, attribution.trigger)
    }

    @Test
    fun `every tap is its own prompt`() {
        gate.request(PendingAction.Like(uri = "at://p", cid = "c"), SignInTrigger.Like)
        navigator.goBack()
        gate.request(PendingAction.Like(uri = "at://q", cid = "d"), SignInTrigger.Like)

        assertEquals(2, prompts().size)
    }

    @Test
    fun `a guest's push of the composer logs a compose prompt`() {
        navigator.goTo(ComposerRoute())

        assertEquals(listOf(SignInPromptShown(trigger = "compose", surface = "feed")), prompts())
    }

    @Test
    fun `an in-place prompt shown twice on one visit logs once`() {
        visibleScreen.onShellTop(NotificationsTab)

        gate.promptShown(SignInTrigger.TabNotifications)
        gate.promptShown(SignInTrigger.TabNotifications)

        assertEquals(listOf(SignInPromptShown(trigger = "tab_notifications", surface = "notifications")), prompts())
    }

    @Test
    fun `coming back to a screen is a new visit and logs its prompt again`() {
        visibleScreen.onShellTop(NotificationsTab)
        gate.promptShown(SignInTrigger.TabNotifications)
        visibleScreen.onShellTop(Feed)
        visibleScreen.onShellTop(NotificationsTab)

        gate.promptShown(SignInTrigger.TabNotifications)

        assertEquals(2, prompts().size)
    }

    @Test
    fun `two different prompts on one visit each log`() {
        gate.promptShown(SignInTrigger.SearchPosts)
        gate.promptShown(SignInTrigger.SessionEnded)

        assertEquals(listOf("search_posts", "session_ended"), prompts().map { it.trigger })
    }

    @Test
    fun `the button on an in-place prompt opens login and logs nothing more`() {
        gate.promptShown(SignInTrigger.Hashtag)

        gate.signIn(SignInTrigger.Hashtag)

        assertEquals(1, prompts().size)
        assertEquals(PendingSignIn(PendingAction.None, SignInTrigger.Hashtag, clock), pending.value)
        assertEquals(listOf<NavKey>(Main(), Login), navigator.backStack.toList())
        assertEquals(SignInTrigger.Hashtag, attribution.trigger)
    }

    @Test
    fun `a prompt over the login screen names the login screen`() {
        visibleScreen.onOuterTop(Login)

        gate.promptShown(SignInTrigger.Other)

        assertEquals("login", prompts().single().surface)
    }

    @Test
    fun `a pending sign-in restored after a kill still attributes the login`() {
        pending.value = PendingSignIn(PendingAction.Follow("did:plc:b"), SignInTrigger.Follow, clock)
        val restoredAttribution = SignInAttribution()

        AppSignInGate(
            navigator = navigator,
            deepLinkRouter = router,
            sessionState = { session },
            pending = pending,
            resume = resumed::add,
            analytics = analytics,
            attribution = restoredAttribution,
            visibleScreen = visibleScreen,
        )

        assertEquals(SignInTrigger.Follow, restoredAttribution.trigger)
    }

    @Test
    fun `request stores the action and opens login above the stack`() {
        gate.request(PendingAction.Follow(did = "did:plc:b"), SignInTrigger.Follow)

        assertEquals(PendingSignIn(PendingAction.Follow("did:plc:b"), SignInTrigger.Follow, clock), pending.value)
        assertEquals(listOf<NavKey>(Main(), Login), navigator.backStack.toList())
    }

    @Test
    fun `a second request replaces the first and opens no second login`() {
        gate.request(PendingAction.Follow(did = "did:plc:b"), SignInTrigger.Follow)

        gate.request(PendingAction.None, SignInTrigger.Other)

        assertEquals(PendingAction.None, pending.value?.action)
        assertEquals(listOf<NavKey>(Main(), Login), navigator.backStack.toList())
    }

    @Test
    fun `a guest's outer push of a private route starts sign-in instead`() {
        navigator.goTo(reply)

        assertEquals(listOf<NavKey>(Main(), Login), navigator.backStack.toList())
        assertEquals(PendingAction.Open(reply, TargetStack.Outer), pending.value?.action)
        assertEquals(SignInTrigger.Reply, pending.value?.trigger)
    }

    @Test
    fun `a guest's shell push of a private route starts sign-in with the shell as its stack`() {
        assertFalse(gate.mayPush(Settings, TargetStack.Shell))

        assertEquals(PendingAction.Open(Settings, TargetStack.Shell), pending.value?.action)
        assertEquals(listOf<NavKey>(Main(), Login), navigator.backStack.toList())
    }

    @Test
    fun `a guest's push of a guest-accessible route goes through`() {
        navigator.goTo(viewer)

        assertEquals(listOf<NavKey>(Main(), viewer), navigator.backStack.toList())
        assertNull(pending.value)
    }

    @Test
    fun `a signed-in push is never guarded`() {
        session = signedIn

        assertTrue(gate.mayPush(Settings, TargetStack.Shell))
        navigator.goTo(reply)

        assertEquals(listOf<NavKey>(Main(), reply), navigator.backStack.toList())
        assertNull(pending.value)
    }

    @Test
    fun `a push before the session is known is not guarded`() {
        session = SessionState.Loading

        assertTrue(gate.mayPush(Settings, TargetStack.Shell))
        assertNull(pending.value)
    }

    @Test
    fun `signing in opens a pending outer route on the outer stack`() {
        navigator.goTo(reply)
        session = signedIn

        gate.onSessionState(signedIn)

        assertEquals(listOf<NavKey>(Main(), Login, reply), navigator.backStack.toList())
        assertNull(pending.value)
    }

    @Test
    fun `signing in opens a pending shell route on the shell's stack`() {
        gate.mayPush(reply, TargetStack.Shell)
        session = signedIn

        gate.onSessionState(signedIn)

        assertEquals(listOf<NavKey>(reply), router.published)
        assertEquals(listOf<NavKey>(Main(), Login), navigator.backStack.toList())
    }

    @Test
    fun `a pending action runs once`() {
        gate.mayPush(reply, TargetStack.Shell)
        session = signedIn

        gate.onSessionState(signedIn)
        gate.onSessionState(signedIn)

        assertEquals(listOf<NavKey>(reply), router.published)
    }

    @Test
    fun `signing in hands a pending like to the runner, once`() {
        val like = PendingAction.Like(uri = "at://did:plc:x/app.bsky.feed.post/1", cid = "bafy1")
        gate.request(like, SignInTrigger.Like)
        session = signedIn

        gate.onSessionState(signedIn)
        gate.onSessionState(signedIn)

        assertEquals(listOf<PendingAction>(like), resumed)
        assertEquals(emptyList<NavKey>(), router.published)
    }

    @Test
    fun `an opened route is resumed too, so the welcome stays away`() {
        gate.mayPush(reply, TargetStack.Shell)
        session = signedIn

        gate.onSessionState(signedIn)

        assertEquals(listOf<PendingAction>(PendingAction.Open(reply, TargetStack.Shell)), resumed)
    }

    @Test
    fun `a menu action that only asked for an account resumes nothing`() {
        gate.request(PendingAction.None, SignInTrigger.Other)
        session = signedIn

        gate.onSessionState(signedIn)

        assertEquals(emptyList<PendingAction>(), resumed)
        assertNull(pending.value)
    }

    @Test
    fun `an expired like is not handed to the runner`() {
        gate.request(PendingAction.Like(uri = "at://did:plc:x/app.bsky.feed.post/1", cid = "bafy1"), SignInTrigger.Like)
        clock += AppSignInGate.MaxAge.inWholeMilliseconds + 1
        session = signedIn

        gate.onSessionState(signedIn)

        assertEquals(emptyList<PendingAction>(), resumed)
    }

    @Test
    fun `an action older than thirty minutes is dropped, not run`() {
        gate.mayPush(reply, TargetStack.Shell)
        clock += AppSignInGate.MaxAge.inWholeMilliseconds + 1
        session = signedIn

        gate.onSessionState(signedIn)

        assertEquals(emptyList<NavKey>(), router.published)
        assertNull(pending.value)
    }

    @Test
    fun `an action exactly thirty minutes old still runs`() {
        gate.mayPush(reply, TargetStack.Shell)
        clock += AppSignInGate.MaxAge.inWholeMilliseconds
        session = signedIn

        gate.onSessionState(signedIn)

        assertEquals(listOf<NavKey>(reply), router.published)
    }

    @Test
    fun `closing login while signed out drops the action`() {
        gate.mayPush(reply, TargetStack.Shell)
        navigator.goBack()

        gate.onLoginClosed()
        session = signedIn
        gate.onSessionState(signedIn)

        assertNull(pending.value)
        assertEquals(emptyList<NavKey>(), router.published)
    }

    @Test
    fun `login leaving because sign-in finished keeps the action`() {
        gate.mayPush(reply, TargetStack.Shell)
        session = signedIn

        gate.onLoginClosed()
        gate.onSessionState(signedIn)

        assertEquals(listOf<NavKey>(reply), router.published)
    }

    @Test
    fun `states other than signed in leave the action pending`() {
        gate.mayPush(reply, TargetStack.Shell)

        gate.onSessionState(SessionState.Loading)
        gate.onSessionState(SessionState.SignedOut)

        assertEquals(PendingAction.Open(reply, TargetStack.Shell), pending.value?.action)
    }

    @Test
    fun `the pending sign-in survives a save and restore`() {
        gate.mayPush(reply, TargetStack.Shell)
        val saved = Json.encodeToString(PendingSignIn.serializer(), checkNotNull(pending.value))

        assertEquals(pending.value, Json.decodeFromString(PendingSignIn.serializer(), saved))
    }

    @Test
    fun `composer routes report reply, quote or compose`() {
        assertEquals(SignInTrigger.Reply, reply.signInTrigger())
        assertEquals(SignInTrigger.Quote, ComposerRoute(quotePostUri = "at://q").signInTrigger())
        assertEquals(SignInTrigger.Compose, ComposerRoute().signInTrigger())
        assertEquals(SignInTrigger.Other, Settings.signInTrigger())
    }

    /** The outer stack, honouring the installed guard the way `DefaultNavigator` does. */
    private class FakeNavigator : Navigator {
        private var guard: PushGuard? = null
        override val backStack: SnapshotStateList<NavKey> = mutableStateListOf(Main())

        override fun goTo(key: NavKey) {
            if (guard?.mayPush(key, TargetStack.Outer) == false) return
            backStack.add(key)
        }

        override fun setPushGuard(guard: PushGuard?) {
            this.guard = guard
        }

        override fun goBack() {
            if (backStack.size > 1) backStack.removeAt(backStack.lastIndex)
        }

        override fun closeAndOpenInMainShell(key: NavKey) = goBack()

        override fun replaceTo(key: NavKey) {
            backStack.clear()
            backStack.add(key)
        }
    }

    private class RecordingDeepLinkRouter : DeepLinkRouter {
        val published = mutableListOf<NavKey>()
        override val pendingDeepLinks: Flow<NavKey> = emptyFlow()

        override suspend fun publish(target: NavKey) {
            published += target
        }

        override fun tryPublish(target: NavKey) {
            published += target
        }
    }

    @Test
    fun `an extra window hands sign-in to the main one and stays where it is`() {
        val handedOver = mutableListOf<Pair<PendingAction, SignInTrigger>>()
        val extra = newGate(signInInMainWindow = { action, trigger -> handedOver += action to trigger })

        navigator.goTo(reply)

        assertEquals(
            listOf(PendingAction.Open(route = reply, stack = TargetStack.Outer) to SignInTrigger.Reply),
            handedOver,
        )
        assertFalse(Login in navigator.backStack)
        extra.onSessionState(signedIn)
        assertFalse(reply in navigator.backStack, "the main window opens it")
        assertEquals(1, prompts().size)
    }

    @Test
    fun `the main window finishes what an extra window asked for, without a second prompt`() {
        gate.signInFor(PendingAction.Like(uri = "at://p", cid = "c"), SignInTrigger.Like)

        assertEquals(Login, navigator.backStack.last())
        assertTrue(prompts().isEmpty(), "the extra window logged it")

        gate.onSessionState(signedIn)
        assertEquals(listOf<PendingAction>(PendingAction.Like(uri = "at://p", cid = "c")), resumed)
    }
}
