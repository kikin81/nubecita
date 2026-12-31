package net.kikin.nubecita.window

import net.kikin.nubecita.feature.mediaviewer.api.MediaViewerRoute
import net.kikin.nubecita.feature.postdetail.api.PostDetailRoute
import net.kikin.nubecita.feature.profile.api.Profile
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class WindowRouteTest {
    @Test
    fun `a post, a profile and a photo come back as they went in`() {
        listOf(PostDetailRoute("at://did:plc:a/app.bsky.feed.post/b"), Profile("did:plc:a"), MediaViewerRoute("at://did:plc:a/app.bsky.feed.post/b", 2))
            .forEach { assertEquals(it, WindowRoute.decode(WindowRoute.encode(it))) }
    }

    /** The app may have been updated in between: changing this text loses the windows that are open. */
    @Test
    fun `the text of an earlier version can be read`() {
        assertEquals(PostDetailRoute("at://x"), WindowRoute.decode("""{"screen":"post","postUri":"at://x"}"""))
        assertEquals(Profile("did:plc:a"), WindowRoute.decode("""{"screen":"profile","handle":"did:plc:a"}"""))
        assertEquals(MediaViewerRoute("at://x", 2), WindowRoute.decode("""{"screen":"photo","postUri":"at://x","imageIndex":2}"""))
    }

    @Test
    fun `text that can't be read opens nothing`() {
        listOf("", "{}", """{"screen":"gone","id":"1"}""", """{"screen":"post"}""").forEach { assertNull(WindowRoute.decode(it), it) }
    }
}
