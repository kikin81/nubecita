package net.kikin.nubecita.appfunctions

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * A function's id is `<declaring class>#<function name>`. Agents and the
 * system's enabled-state store hold on to it, so a rename of the service class
 * or of a function is a breaking change that should fail here first.
 */
class AppFunctionIdsTest {
    @Test
    fun functionIdsAreStable() {
        val service = "net.kikin.nubecita.appfunctions.BaseNubecitaAppFunctionService"
        assertEquals("$service#prepareBlueskyPost", NubecitaAppFunctionService.FUNCTION_ID_PREPARE_BLUESKY_POST)
        assertEquals("$service#bookmarkPost", NubecitaAppFunctionService.FUNCTION_ID_BOOKMARK_POST)
        assertEquals("$service#unbookmarkPost", NubecitaAppFunctionService.FUNCTION_ID_UNBOOKMARK_POST)
        assertEquals("$service#listBookmarkedPosts", NubecitaAppFunctionService.FUNCTION_ID_LIST_BOOKMARKED_POSTS)
        assertEquals("$service#saveDraft", NubecitaAppFunctionService.FUNCTION_ID_SAVE_DRAFT)
        assertEquals("$service#listDrafts", NubecitaAppFunctionService.FUNCTION_ID_LIST_DRAFTS)
    }

    @Test
    fun theSignInGateCoversEveryFunction() {
        assertEquals(
            setOf(
                NubecitaAppFunctionService.FUNCTION_ID_PREPARE_BLUESKY_POST,
                NubecitaAppFunctionService.FUNCTION_ID_BOOKMARK_POST,
                NubecitaAppFunctionService.FUNCTION_ID_UNBOOKMARK_POST,
                NubecitaAppFunctionService.FUNCTION_ID_LIST_BOOKMARKED_POSTS,
                NubecitaAppFunctionService.FUNCTION_ID_SAVE_DRAFT,
                NubecitaAppFunctionService.FUNCTION_ID_LIST_DRAFTS,
            ),
            AppFunctionAvailabilityGate.FUNCTION_IDS.toSet(),
        )
    }
}
