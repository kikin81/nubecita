package net.kikin.nubecita.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteItem
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteScaffold
import androidx.compose.material3.adaptive.navigationsuite.NavigationSuiteType
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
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
import net.kikin.nubecita.core.common.navigation.isNarrowerThanNavHost
import net.kikin.nubecita.shell.adaptive.NavHostWidthProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.util.Collections

/**
 * Pins what [NavHostWidthProvider] hands a route when it wraps a `NavDisplay`
 * beside a navigation rail, as `MainShell` does from 600dp, and the rule a
 * screen applies to it ([isNarrowerThanNavHost], behind the composer's
 * `composerInContainer`).
 *
 * The probe measures its own width the way `ComposerScreen` does:
 * `onSizeChanged` in pixels, converted with `LocalDensity` during composition.
 */
@RunWith(AndroidJUnit4::class)
class NavHostWidthTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun fullScreenEntryBesideTheRail_isNotInAContainer() {
        val readings = Collections.synchronizedList(mutableListOf<Reading>())
        composeTestRule.setContent {
            Harness(windowWidth = 704.dp, containerWidth = 704.dp, cardWidth = null, onReading = { readings += it })
        }
        composeTestRule.waitForIdle()

        val last = readings.last()
        assertTrue("host width is provided", last.host.isSpecified)
        assertTrue("the rail takes width from the host: ${last.host}", last.host < 704.dp)
        assertTrue("the route is narrower than the window: ${last.own}", last.own < 704.dp)
        assertFalse("${last.own} in ${last.host}", last.contained)
    }

    @Test
    fun entryInA640dpCard_isInAContainer() {
        val readings = Collections.synchronizedList(mutableListOf<Reading>())
        composeTestRule.setContent {
            Harness(windowWidth = 900.dp, containerWidth = 900.dp, cardWidth = 640.dp, onReading = { readings += it })
        }
        composeTestRule.waitForIdle()

        val last = readings.last()
        assertEquals(640f, last.own.value, 0.5f)
        assertTrue("${last.own} in ${last.host}", last.contained)
    }

    /**
     * Regression for a resize bug: the host width came from `onSizeChanged`
     * (published a frame after layout) while the route read its own width from
     * `BoxWithConstraints` (seen during that layout). On every shrinking frame
     * the route compared its new, smaller width with the host's old, larger one
     * and read as "in a container", so the composer's open picker flipped from
     * sheet to popup and back for as long as the resize lasted.
     *
     * The probe records the rule on every composition. Both widths now come
     * from `onSizeChanged` in the same layout pass, so no composition ever sees
     * one new and the other old. If they are ever measured with different
     * latency again, a composition during one of these steps sees a new own
     * width against an old host width and records `true`.
     */
    @Test
    fun shrinkingHost_neverReadsAFullScreenEntryAsContained() {
        val readings = Collections.synchronizedList(mutableListOf<Reading>())
        var containerWidth by mutableStateOf(704.dp)
        composeTestRule.setContent {
            Harness(windowWidth = 704.dp, containerWidth = containerWidth, cardWidth = null, onReading = { readings += it })
        }
        composeTestRule.waitForIdle()

        val steps = listOf(668.dp, 632.dp, 596.dp, 560.dp, 530.dp, 500.dp)
        for (step in steps) {
            composeTestRule.runOnIdle { containerWidth = step }
            composeTestRule.waitForIdle()

            // The host really shrank: the route is the step minus the rail, and
            // as a full-screen route it is exactly as wide as its host.
            val latest = synchronized(readings) { readings.last() }
            assertTrue("own width measured at $step: ${latest.own}", latest.own.isSpecified)
            assertTrue("own width below the $step step: ${latest.own}", latest.own < step)
            assertEquals("host equals own at $step", latest.own.value, latest.host.value, 1f)
        }

        val snapshot = synchronized(readings) { readings.toList() }
        assertFalse(
            "a full-screen entry read as contained: ${snapshot.filter { it.contained }}",
            snapshot.any { it.contained },
        )
        // One width for the start plus one per step: a harness that stops
        // resizing records fewer and fails here.
        val distinctOwnWidths = snapshot.map { it.own }.filter { it.isSpecified }.distinct()
        assertTrue(
            "the route took a new width at every step: $distinctOwnWidths",
            distinctOwnWidths.size >= steps.size + 1,
        )
        val last = snapshot.last()
        assertTrue("own width measured: ${last.own}", last.own.isSpecified)
        assertTrue("host width measured: ${last.host}", last.host.isSpecified)
        assertTrue("own width followed the shrink: ${last.own}", last.own < 500.dp)
        assertTrue("host width followed the shrink: ${last.host}", last.host < 500.dp)
    }

    private data class Reading(
        val own: Dp,
        val host: Dp,
        val contained: Boolean,
    )

    @Serializable
    private data object Probe : NavKey

    /**
     * A rail-forced `NavigationSuiteScaffold` [containerWidth] wide, inside a
     * forced [windowWidth] × 900dp window, whose content is
     * `NavHostWidthProvider { NavDisplay(…) }` — the shape `MainShell` has.
     *
     * `ForcedSize` measures its content with fixed constraints (min = max =
     * the forced size), so a width modifier directly under it is coerced back
     * to the window width. The full-size `Box` takes those fixed constraints
     * and, like any `Box`, does not pass the minimum on, so the inner one is
     * laid out at the start edge, really [containerWidth] wide.
     */
    @Composable
    private fun Harness(
        windowWidth: Dp,
        containerWidth: Dp,
        cardWidth: Dp?,
        onReading: (Reading) -> Unit,
    ) {
        DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(DpSize(windowWidth, 900.dp))) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
                Box(Modifier.width(containerWidth).fillMaxHeight()) {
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
                                                WidthProbe(onReading = onReading)
                                            } else {
                                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                    Box(Modifier.width(cardWidth)) { WidthProbe(onReading = onReading) }
                                                }
                                            }
                                        }
                                    },
                            )
                        }
                    }
                }
            }
        }
    }

    // Measures its own width the way ComposerScreen does and records the rule
    // on every composition.
    @Composable
    private fun WidthProbe(onReading: (Reading) -> Unit) {
        var ownPx by remember { mutableIntStateOf(-1) }
        val own = if (ownPx < 0) Dp.Unspecified else with(LocalDensity.current) { ownPx.toDp() }
        val host = LocalNavHostWidth.current
        SideEffect { onReading(Reading(own = own, host = host, contained = isNarrowerThanNavHost(own, host))) }
        Box(Modifier.fillMaxSize().onSizeChanged { ownPx = it.width })
    }
}
