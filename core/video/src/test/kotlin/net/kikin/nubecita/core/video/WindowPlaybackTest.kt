package net.kikin.nubecita.core.video

import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class WindowPlaybackTest {
    private val windows = VideoWindows()
    private val first = WindowPlayback(windows)
    private val second = WindowPlayback(windows)
    private val player = FakeVideo()
    private val otherPlayer = FakeVideo()
    private val verticalFeed = FakeVideo()

    @Test
    fun `a host that never reports itself may play previews`() =
        runTest {
            assertTrue(first.mayPreview.first())
        }

    @Test
    fun `previews play in the window used last`() =
        runTest {
            first.onStart()
            first.onActive()
            second.onStart()
            second.onActive()

            assertFalse(first.mayPreview.first())
            assertTrue(second.mayPreview.first())

            first.onActive()
            assertTrue(first.mayPreview.first())
            assertFalse(second.mayPreview.first())
        }

    @Test
    fun `when the window used last is hidden the other one plays previews`() =
        runTest {
            first.onStart()
            second.onStart()
            second.onActive()

            second.onStop()

            assertTrue(first.mayPreview.first())
        }

    @Test
    fun `no other window plays previews while one watches a video`() =
        runTest {
            first.onStart()
            second.onStart()
            first.take(player)
            second.onActive()

            assertFalse(second.mayPreview.first())

            first.release(player)
            assertTrue(second.mayPreview.first())
        }

    @Test
    fun `the window that watches may preview, as its feed does while the player closes`() =
        runTest {
            first.onStart()
            first.onActive()
            first.take(player)

            assertTrue(first.mayPreview.first())
        }

    @Test
    fun `a hidden window's video does not hold back previews, and loses the player to them`() =
        runTest {
            first.onStart()
            second.onStart()
            first.take(player)
            second.onActive()
            first.onStop()

            assertTrue(second.mayPreview.first())
            assertTrue(first.hasPlayer.first(), "nothing has played since")

            second.startPreview("feed")
            assertFalse(first.hasPlayer.first())
        }

    @Test
    fun `the last video opened has the player`() =
        runTest {
            first.take(player)
            second.take(otherPlayer)

            assertFalse(first.hasPlayer.first())
            assertTrue(second.hasPlayer.first())
        }

    @Test
    fun `closing a player that has lost the video leaves the other one playing`() =
        runTest {
            first.take(player)
            second.take(otherPlayer)

            first.release(player)

            assertTrue(second.hasPlayer.first())
        }

    @Test
    fun `one player replacing another in a window keeps the video`() =
        runTest {
            first.take(verticalFeed)
            first.take(player)

            first.release(verticalFeed)

            assertTrue(first.hasPlayer.first())
        }

    @Test
    fun `only the preview that plays may stop the player`() {
        first.startPreview("feed")
        second.startPreview("other feed")

        assertFalse(first.stopPreview("feed"))
        assertTrue(second.stopPreview("other feed"))
    }

    @Test
    fun `resume asks the screen on top`() {
        first.take(verticalFeed)
        first.take(player)

        first.resume()

        assertEquals(listOf("resume"), player.calls)
        assertEquals(emptyList<String>(), verticalFeed.calls)
    }

    @Test
    fun `hiding a window pauses the video opened in it`() {
        first.onStart()
        first.take(player)

        first.onStop()

        assertEquals(listOf("pause"), player.calls)
    }

    @Test
    fun `hiding a window that lost the player leaves the other window's video alone`() {
        first.onStart()
        first.take(player)
        second.take(otherPlayer)

        first.onStop()

        assertEquals(emptyList<String>(), player.calls + otherPlayer.calls)
    }

    private class FakeVideo : OpenedVideo {
        val calls = mutableListOf<String>()

        override fun pause() {
            calls += "pause"
        }

        override fun resume() {
            calls += "resume"
        }
    }
}
