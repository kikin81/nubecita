package net.kikin.nubecita.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.ui.NavDisplay
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.LocalNavHostWidth
import net.kikin.nubecita.shell.adaptive.NavHostWidthProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.atomic.AtomicReference

/**
 * Pins what [NavHostWidthProvider] hands a route when it wraps a `NavDisplay`
 * beside a navigation rail, as `MainShell` does from 600dp.
 *
 * The composer decides "full-screen or in a container" with
 * `composerInContainer(own, host) = host.isSpecified && own < host - 1.dp`. That
 * function is internal to `:feature:composer:impl`, so these tests apply the same
 * rule ([inContainer]) to the widths the shell really provides. What they guard
 * is the shell side: the host width is the area beside the rail, not the window,
 * so a full-screen route on a 704dp window is not mistaken for a container.
 */
@RunWith(AndroidJUnit4::class)
class NavHostWidthTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun fullScreenEntryBesideTheRail_isNotInAContainer() {
        val own = AtomicReference(Dp.Unspecified)
        val host = AtomicReference(Dp.Unspecified)
        composeTestRule.setContent {
            Harness(windowWidth = 704.dp, cardWidth = null, own = own, host = host)
        }
        composeTestRule.waitForIdle()

        assertTrue("host width is provided", host.get().isSpecified)
        assertTrue("the rail takes width from the host: ${host.get()}", host.get() < 704.dp)
        assertTrue("the route is narrower than the window: ${own.get()}", own.get() < 704.dp)
        assertFalse("${own.get()} in ${host.get()}", inContainer(own.get(), host.get()))
    }

    @Test
    fun entryInA640dpCard_isInAContainer() {
        val own = AtomicReference(Dp.Unspecified)
        val host = AtomicReference(Dp.Unspecified)
        composeTestRule.setContent {
            Harness(windowWidth = 900.dp, cardWidth = 640.dp, own = own, host = host)
        }
        composeTestRule.waitForIdle()

        assertEquals(640f, own.get().value, 0.5f)
        assertTrue("${own.get()} in ${host.get()}", inContainer(own.get(), host.get()))
    }

    /** The composer's `composerInContainer` rule. */
    private fun inContainer(
        own: Dp,
        host: Dp,
    ): Boolean = host.isSpecified && own < host - 1.dp

    @Serializable
    private data object Probe : NavKey

    @Composable
    private fun Harness(
        windowWidth: Dp,
        cardWidth: Dp?,
        own: AtomicReference<Dp>,
        host: AtomicReference<Dp>,
    ) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(windowWidth, 900.dp))) {
            NavigationSuiteScaffold(
                navigationSuiteType = NavigationSuiteType.NavigationRail,
                navigationItems = {
                    NavigationSuiteItem(
                        navigationSuiteType = NavigationSuiteType.NavigationRail,
                        selected = true,
                        onClick = {},
                        icon = { Box(Modifier.size(24.dp)) },
                        label = null,
                    )
                },
            ) {
                NavHostWidthProvider(modifier = Modifier.fillMaxSize()) {
                    NavDisplay(
                        backStack = listOf(Probe),
                        onBack = {},
                        entryProvider =
                            entryProvider {
                                entry<Probe> {
                                    if (cardWidth == null) {
                                        WidthProbe(own = own, host = host)
                                    } else {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Box(Modifier.width(cardWidth)) { WidthProbe(own = own, host = host) }
                                        }
                                    }
                                }
                            },
                    )
                }
            }
        }
    }

    // Reads its own width the way ComposerScreen does: BoxWithConstraints'
    // maxWidth beside LocalNavHostWidth.
    @Composable
    private fun WidthProbe(
        own: AtomicReference<Dp>,
        host: AtomicReference<Dp>,
    ) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val hostWidth = LocalNavHostWidth.current
            val ownWidth = maxWidth
            SideEffect {
                own.set(ownWidth)
                host.set(hostWidth)
            }
        }
    }
}
