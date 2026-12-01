package net.kikin.nubecita.appfunctions

import net.kikin.nubecita.feature.composer.api.ComposerRoute
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * [PreparePostIntents.routeFor] is the re-check on values any app can put on
 * the intent, so these are the cases a hostile or broken sender would produce.
 */
class PreparePostIntentsTest {
    private val post = "at://did:plc:abc123/app.bsky.feed.post/3kxyz"
    private val other = "at://did:plc:def456/app.bsky.feed.post/3kabc"

    @Test
    fun textAloneOpensANewPost() {
        assertEquals(
            ComposerRoute(sharedText = "hello"),
            PreparePostIntents.routeFor(text = "hello", replyToPostUri = null, quotePostUri = null),
        )
    }

    @Test
    fun replyAndQuoteTargetsAreCarriedThrough() {
        assertEquals(
            ComposerRoute(sharedText = "hello", replyToUri = post, quotePostUri = other),
            PreparePostIntents.routeFor(text = "hello", replyToPostUri = post, quotePostUri = other),
        )
    }

    @Test
    fun missingOrBlankTextOpensNothing() {
        assertNull(PreparePostIntents.routeFor(text = null, replyToPostUri = post, quotePostUri = null))
        assertNull(PreparePostIntents.routeFor(text = "", replyToPostUri = post, quotePostUri = null))
        assertNull(PreparePostIntents.routeFor(text = "  \n", replyToPostUri = post, quotePostUri = null))
    }

    @Test
    fun oversizedTextOpensNothing() {
        val atLimit = "a".repeat(PreparePostIntents.MAX_TEXT_LENGTH)
        assertEquals(
            ComposerRoute(sharedText = atLimit),
            PreparePostIntents.routeFor(text = atLimit, replyToPostUri = null, quotePostUri = null),
        )
        assertNull(PreparePostIntents.routeFor(text = atLimit + "a", replyToPostUri = null, quotePostUri = null))
    }

    @Test
    fun handleBasedTargetsAreDropped() {
        // The app knows a post by its DID-based id; reply bookkeeping would
        // silently miss a handle-based one, so the service never writes it.
        assertEquals(
            ComposerRoute(sharedText = "hello"),
            PreparePostIntents.routeFor(
                text = "hello",
                replyToPostUri = "at://alice.bsky.social/app.bsky.feed.post/3kxyz",
                quotePostUri = "at://alice.bsky.social/app.bsky.feed.post/3kxyz",
            ),
        )
    }

    @Test
    fun targetsThatAreNotPostAtUrisAreDroppedButTheTextIsKept() {
        // The service always writes canonical AT URIs, so anything else didn't come from it.
        assertEquals(
            ComposerRoute(sharedText = "hello"),
            PreparePostIntents.routeFor(
                text = "hello",
                replyToPostUri = "https://bsky.app/profile/alice.bsky.social/post/3kxyz",
                quotePostUri = "javascript:alert(1)",
            ),
        )
    }
}
