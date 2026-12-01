package net.kikin.nubecita.appfunctions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class PostReferenceTest {
    @Test
    fun bskyAppLinkWithHandleBecomesHandleBasedAtUri() {
        assertEquals(
            "at://alice.bsky.social/app.bsky.feed.post/3kxyz",
            PostReference.toAtUriOrNull("https://bsky.app/profile/alice.bsky.social/post/3kxyz"),
        )
    }

    @Test
    fun bskyAppLinkWithDidBecomesDidBasedAtUri() {
        assertEquals(
            "at://did:plc:abc123/app.bsky.feed.post/3kxyz",
            PostReference.toAtUriOrNull("https://bsky.app/profile/did:plc:abc123/post/3kxyz"),
        )
    }

    @Test
    fun linkDecorationsAnAgentMightKeepAreIgnored() {
        val expected = "at://alice.bsky.social/app.bsky.feed.post/3kxyz"
        listOf(
            "https://www.bsky.app/profile/alice.bsky.social/post/3kxyz",
            "http://bsky.app/profile/alice.bsky.social/post/3kxyz",
            "https://bsky.app/profile/alice.bsky.social/post/3kxyz/",
            "https://bsky.app/profile/alice.bsky.social/post/3kxyz?ref=share",
            "https://bsky.app/profile/alice.bsky.social/post/3kxyz#top",
            "  https://bsky.app/profile/alice.bsky.social/post/3kxyz\n",
        ).forEach { link -> assertEquals(expected, PostReference.toAtUriOrNull(link), link) }
    }

    @Test
    fun atUriIsReturnedUnchanged() {
        val did = "at://did:plc:abc123/app.bsky.feed.post/3kxyz"
        val handle = "at://alice.bsky.social/app.bsky.feed.post/3kxyz"
        assertEquals(did, PostReference.toAtUriOrNull(did))
        assertEquals(handle, PostReference.toAtUriOrNull(handle))
    }

    @Test
    fun anythingThatIsNotAPostIsRejected() {
        listOf(
            "",
            "3kxyz",
            "https://bsky.app/profile/alice.bsky.social",
            "https://bsky.app/profile/alice.bsky.social/feed/3kxyz",
            "https://example.com/profile/alice.bsky.social/post/3kxyz",
            "https://bsky.app.evil.example/profile/alice.bsky.social/post/3kxyz",
            "https://evil.example/?next=https://bsky.app/profile/alice.bsky.social/post/3kxyz",
            "https://bsky.app/profile/alice.bsky.social/post/3kxyz and some more text",
            "https://bsky.app/profile/alice/../post/3kxyz/post/3kxyz",
            "at://did:plc:abc123/app.bsky.feed.like/3kxyz",
            "at://did:plc:abc123/app.bsky.feed.post/3kxyz/extra",
            "at://did:plc:abc123/app.bsky.feed.post/",
            "content://net.kikin.nubecita/app.bsky.feed.post/3kxyz",
        ).forEach { value -> assertNull(PostReference.toAtUriOrNull(value), value) }
    }

    @Test
    fun oversizedInputIsRejectedBeforeMatching() {
        val huge = "https://bsky.app/profile/alice.bsky.social/post/" + "a".repeat(3_000)
        assertNull(PostReference.toAtUriOrNull(huge))
        assertFalse(PostReference.isCanonicalPostAtUri("at://did:plc:abc/app.bsky.feed.post/" + "a".repeat(3_000)))
    }

    @Test
    fun isCanonicalPostAtUriAcceptsOnlyDidBasedAtUris() {
        assertTrue(PostReference.isCanonicalPostAtUri("at://did:plc:abc123/app.bsky.feed.post/3kxyz"))
        assertFalse(PostReference.isCanonicalPostAtUri("at://alice.bsky.social/app.bsky.feed.post/3kxyz"))
        assertFalse(PostReference.isCanonicalPostAtUri("https://bsky.app/profile/did:plc:abc123/post/3kxyz"))
        assertFalse(PostReference.isCanonicalPostAtUri("at://did:plc:abc123/app.bsky.feed.post/3kxyz?x=1"))
        assertFalse(PostReference.isCanonicalPostAtUri("at://did:plc:abc123/app.bsky.feed.like/3kxyz"))
    }

    @Test
    fun hasDidAuthorityTellsDidFromHandle() {
        assertTrue(PostReference.hasDidAuthority("at://did:plc:abc123/app.bsky.feed.post/3kxyz"))
        assertTrue(PostReference.hasDidAuthority("at://did:web:example.com/app.bsky.feed.post/3kxyz"))
        assertFalse(PostReference.hasDidAuthority("at://alice.bsky.social/app.bsky.feed.post/3kxyz"))
    }
}
