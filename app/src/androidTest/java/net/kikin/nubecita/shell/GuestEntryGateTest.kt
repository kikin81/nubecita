package net.kikin.nubecita.shell

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.test.ext.junit.runners.AndroidJUnit4
import net.kikin.nubecita.core.common.navigation.MainShellNavState
import net.kikin.nubecita.core.common.navigation.rememberMainShellNavState
import net.kikin.nubecita.designsystem.NubecitaTheme
import net.kikin.nubecita.designsystem.component.SignInPromptTestTags
import net.kikin.nubecita.feature.chats.api.Chats
import net.kikin.nubecita.feature.feed.api.Feed
import net.kikin.nubecita.feature.notifications.api.NotificationsTab
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * [GuestEntryGate] through `MainShell`'s inner `NavDisplay` wiring: a guest on
 * a private entry sees the sign-in prompt and the entry's ViewModel is never
 * created; when the session starts, the same entry composes its real content.
 */
@RunWith(AndroidJUnit4::class)
class GuestEntryGateTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun privateTab_forAGuest_showsThePrompt_andNeverCreatesItsViewModel() {
        val created = AtomicInteger()
        val stateRef = AtomicReference<MainShellNavState>()
        val guestRef = AtomicReference<MutableState<Boolean>>()
        composeTestRule.setContent { NubecitaTheme { GateHarness(stateRef, guestRef, created) } }

        composeTestRule.runOnIdle { stateRef.get().addTopLevel(NotificationsTab) }

        composeTestRule.onNodeWithTag(SignInPromptTestTags.ROOT).assertIsDisplayed()
        composeTestRule.onNodeWithTag(BODY_TAG).assertDoesNotExist()
        composeTestRule.runOnIdle { assertEquals(0, created.get()) }
    }

    @Test
    fun publicEntries_forAGuest_composeTheirContent() {
        val created = AtomicInteger()
        val stateRef = AtomicReference<MainShellNavState>()
        val guestRef = AtomicReference<MutableState<Boolean>>()
        composeTestRule.setContent { NubecitaTheme { GateHarness(stateRef, guestRef, created) } }

        composeTestRule.runOnIdle { stateRef.get().add(DETAIL) }

        composeTestRule.onNodeWithTag(BODY_TAG).assertIsDisplayed()
        composeTestRule.onNodeWithTag(SignInPromptTestTags.ROOT).assertDoesNotExist()
        composeTestRule.runOnIdle { assertEquals(1, created.get()) }
    }

    @Test
    fun signingIn_composesThePrivateEntryInPlace() {
        val created = AtomicInteger()
        val stateRef = AtomicReference<MainShellNavState>()
        val guestRef = AtomicReference<MutableState<Boolean>>()
        composeTestRule.setContent { NubecitaTheme { GateHarness(stateRef, guestRef, created) } }
        composeTestRule.runOnIdle { stateRef.get().addTopLevel(Chats) }
        composeTestRule.onNodeWithTag(SignInPromptTestTags.ROOT).assertIsDisplayed()

        composeTestRule.runOnIdle { guestRef.get().value = false }

        composeTestRule.onNodeWithTag(BODY_TAG).assertIsDisplayed()
        composeTestRule.onNodeWithTag(SignInPromptTestTags.ROOT).assertDoesNotExist()
        composeTestRule.runOnIdle {
            assertEquals(1, created.get())
            // Still the Chats tab: sign-in navigated nowhere.
            assertEquals(Chats, stateRef.get().backStack.last())
        }
    }
}

/** Counts its own creations, so the test can tell whether a gated entry ever built one. */
internal class CreationCountingViewModel(
    created: AtomicInteger,
) : ViewModel() {
    init {
        created.incrementAndGet()
    }
}

@Composable
private fun GateHarness(
    stateRef: AtomicReference<MainShellNavState>,
    guestRef: AtomicReference<MutableState<Boolean>>,
    created: AtomicInteger,
) {
    val state =
        rememberMainShellNavState(
            startRoute = Feed,
            topLevelRoutes = listOf(Feed, NotificationsTab, Chats),
        )
    val isGuest = remember { mutableStateOf(true) }
    val gate = remember(isGuest.value) { GuestEntryGate(isGuest.value) }
    SideEffect {
        stateRef.set(state)
        guestRef.set(isGuest)
    }

    val provider =
        entryProvider<NavKey> {
            entry<Feed> { Text("Feed") }
            entry<NotificationsTab> { CountingBody(created) }
            entry<Chats> { CountingBody(created) }
            entry<PostDetailRoute> { CountingBody(created) }
        }
    val entries =
        state.rememberDecoratedEntries(
            entryProvider = provider,
            entryDecorators = {
                listOf(
                    rememberSaveableStateHolderNavEntryDecorator(),
                    rememberViewModelStoreNavEntryDecorator(),
                )
            },
            contentGate = gate,
        )
    NavDisplay(entries = entries, onBack = { state.removeLast() })
}

@Composable
private fun CountingBody(created: AtomicInteger) {
    viewModel { CreationCountingViewModel(created) }
    Text(text = "body", modifier = Modifier.testTag(BODY_TAG))
}

private val DETAIL = PostDetailRoute(postUri = "at://did:plc:fake/app.bsky.feed.post/abc123")

private const val BODY_TAG = "gated_body"
