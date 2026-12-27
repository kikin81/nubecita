package net.kikin.nubecita.core.common.navigation

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class PendingActionTest {
    @Test
    fun `every variant survives a save and restore`() {
        val actions =
            listOf(
                PendingAction.None,
                PendingAction.Open(PendingRoute(uri = "at://did:plc:a/app.bsky.feed.post/1"), TargetStack.Shell),
                PendingAction.Open(PendingRouteObject, TargetStack.Outer),
                PendingAction.Like(uri = "at://did:plc:a/app.bsky.feed.post/1", cid = "bafy1"),
                PendingAction.Repost(uri = "at://did:plc:a/app.bsky.feed.post/2", cid = "bafy2"),
                PendingAction.Bookmark(uri = "at://did:plc:a/app.bsky.feed.post/3", cid = "bafy3"),
                PendingAction.Follow(did = "did:plc:b"),
                PendingAction.Subscribe(uri = "at://did:plc:a/app.bsky.feed.post/4"),
            )

        actions.forEach { action ->
            val saved = Json.encodeToString(PendingAction.serializer(), action)
            assertEquals(action, Json.decodeFromString(PendingAction.serializer(), saved))
        }
    }

    @Test
    fun `every trigger has its own analytics value`() {
        val values = SignInTrigger.entries.map { it.value }

        assertEquals(values.size, values.toSet().size)
    }
}

@Serializable
internal data class PendingRoute(
    val uri: String,
) : NavKey

@Serializable
internal data object PendingRouteObject : NavKey
