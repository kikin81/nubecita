package net.kikin.nubecita.feature.livenow.impl

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class StreamLauncherTest {
    private class RecordingOpener(
        private val app: Boolean = false,
        private val tab: Boolean = false,
    ) : StreamOpener {
        val calls = mutableListOf<String>()

        override fun openInApp(link: String): Boolean {
            calls += "app:$link"
            return app
        }

        override fun openInCustomTab(link: String): Boolean {
            calls += "tab:$link"
            return tab
        }
    }

    private val link = "https://www.twitch.tv/marisol"

    @Test
    fun `http is refused without touching the opener`() {
        val opener = RecordingOpener(app = true, tab = true)
        assertEquals(WatchResult.Refused, launchStream("http://twitch.tv/marisol", sdkInt = 36, opener))
        assertEquals(emptyList<String>(), opener.calls)
    }

    @Test
    fun `an https link on a site that is not allowed is refused`() {
        val opener = RecordingOpener(app = true, tab = true)
        listOf(
            "https://example.com/live",
            "https://twitch.tv.example.com/marisol",
            "https://nottwitch.tv/marisol",
        ).forEach { assertEquals(WatchResult.Refused, launchStream(it, sdkInt = 36, opener), it) }
        assertEquals(emptyList<String>(), opener.calls)
    }

    @Test
    fun `other schemes and things that are not links are refused`() {
        val opener = RecordingOpener(app = true, tab = true)
        listOf(
            "intent://twitch.tv/marisol#Intent;scheme=https;end",
            "twitch://stream/marisol",
            "javascript:alert(1)",
            "file:///sdcard/x",
            "content://twitch.tv/x",
            "https://",
            "twitch.tv/marisol",
            "",
            " ",
        ).forEach { assertEquals(WatchResult.Refused, launchStream(it, sdkInt = 36, opener), "[$it]") }
        assertEquals(emptyList<String>(), opener.calls)
    }

    @Test
    fun `from api 30 the site's app opens it when there is one`() {
        val opener = RecordingOpener(app = true, tab = true)
        assertEquals(WatchResult.OpenedApp, launchStream(link, sdkInt = 30, opener))
        assertEquals(listOf("app:$link"), opener.calls)
    }

    @Test
    fun `from api 30 it falls back to a custom tab when no app takes it`() {
        val opener = RecordingOpener(app = false, tab = true)
        assertEquals(WatchResult.OpenedBrowser, launchStream(link, sdkInt = 30, opener))
        assertEquals(listOf("app:$link", "tab:$link"), opener.calls)
    }

    @Test
    fun `before api 30 it never asks for an app`() {
        val opener = RecordingOpener(app = true, tab = true)
        assertEquals(WatchResult.OpenedBrowser, launchStream(link, sdkInt = 29, opener))
        assertEquals(listOf("tab:$link"), opener.calls)
    }

    @Test
    fun `nothing on the device can open it`() {
        val opener = RecordingOpener(app = false, tab = false)
        assertEquals(WatchResult.Failed, launchStream(link, sdkInt = 36, opener))
        assertEquals(listOf("app:$link", "tab:$link"), opener.calls)
    }
}
