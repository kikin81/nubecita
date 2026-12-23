package net.kikin.nubecita.designsystem.spatial

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class FullSpaceToggleTest {
    private class FakeSpace : XrSpaceControls {
        val calls = mutableListOf<String>()

        override fun requestFullSpace() {
            calls += "full"
        }

        override fun requestHomeSpace() {
            calls += "home"
        }

        override fun setPassthroughOpacity(opacity: Float?) {
            calls += "passthrough=$opacity"
        }
    }

    private val space = FakeSpace()

    @Test
    fun fromHomeSpace_entersFullSpace_withoutDimmingTheRoom() {
        space.switchSpace(isFullSpace = false)
        assertEquals(listOf("full"), space.calls)
    }

    @Test
    fun fromFullSpace_returnsHome() {
        space.switchSpace(isFullSpace = true)
        assertEquals(listOf("home"), space.calls)
    }

    @Test
    fun theaterMode_startedAfterTheToggle_leavesTheAppInFullSpace() {
        val theater = TheaterMode(space)
        theater.onSpaceChanged(isFullSpace = false)
        space.switchSpace(isFullSpace = false)
        theater.onSpaceChanged(isFullSpace = true)
        theater.toggle()
        theater.exit()
        assertEquals(listOf("full", "passthrough=0.0", "passthrough=null"), space.calls)
    }
}
