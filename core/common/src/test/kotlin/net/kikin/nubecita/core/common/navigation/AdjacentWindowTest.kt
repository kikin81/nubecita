package net.kikin.nubecita.core.common.navigation

import android.content.Intent
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class AdjacentWindowTest {
    @Test
    fun `a link opens in a window of its own beside an app that shares the screen`() {
        assertEquals(
            Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT,
            besideAppFlags(isInMultiWindowMode = true, isInPictureInPictureMode = false, isFullSpace = false),
        )
    }

    @Test
    fun `an app with the screen to itself keeps the link in its own window`() {
        assertEquals(0, besideAppFlags(isInMultiWindowMode = false, isInPictureInPictureMode = false, isFullSpace = false))
    }

    @Test
    fun `nothing opens beside a floating video`() {
        assertEquals(0, besideAppFlags(isInMultiWindowMode = true, isInPictureInPictureMode = true, isFullSpace = false))
    }

    /** A task of its own there would close every panel of the app. */
    @Test
    fun `a link stays with the app in XR Full Space`() {
        assertEquals(0, besideAppFlags(isInMultiWindowMode = true, isInPictureInPictureMode = false, isFullSpace = true))
    }
}
