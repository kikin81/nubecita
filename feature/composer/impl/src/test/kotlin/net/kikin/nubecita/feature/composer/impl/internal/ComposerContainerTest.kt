package net.kikin.nubecita.feature.composer.impl.internal

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins [composerInContainer]: the composer is "in a container" only when it is
 * narrower than the route area the shell gives it. The host width is the window
 * minus the 80dp navigation rail, which stays visible on sub-routes from 600dp,
 * so a full-screen composer is never compared against the window.
 */
class ComposerContainerTest {
    @Test
    fun `full screen composer beside the rail on a 704dp window is not in a container`() = assertFalse(composerInContainer(containerWidth = 624.dp, hostWidth = 624.dp))

    @Test
    fun `full screen composer on a phone is not in a container`() = assertFalse(composerInContainer(containerWidth = 412.dp, hostWidth = 412.dp))

    @Test
    fun `composer in the 640dp card on a 900dp window is in a container`() = assertTrue(composerInContainer(containerWidth = 640.dp, hostWidth = 820.dp))

    @Test
    fun `composer in a 420dp pane on an 880dp window is in a container`() = assertTrue(composerInContainer(containerWidth = 420.dp, hostWidth = 800.dp))

    @Test
    fun `sub-dp rounding between container and host is still full screen`() = assertFalse(composerInContainer(containerWidth = 623.6.dp, hostWidth = 624.dp))

    @Test
    fun `no host width, as on the outer shell, is full screen`() = assertFalse(composerInContainer(containerWidth = 700.dp, hostWidth = Dp.Unspecified))

    @Test
    fun `unspecified container width is not in a container`() = assertFalse(composerInContainer(containerWidth = Dp.Unspecified, hostWidth = 600.dp))
}
