package net.kikin.nubecita.core.postinteractions.ui

import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.EmbedUi.RecordCard.Kind
import net.kikin.nubecita.feature.feed.api.FeedView
import net.kikin.nubecita.feature.starterpack.api.StarterPack
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

internal class RecordCardDestinationTest {
    @Test
    fun `a feed opens its screen, titled before it loads`() {
        val uri = "at://did:plc:creator/app.bsky.feed.generator/cats"

        assertEquals(
            RecordCardDestination.Screen(FeedView(feedUri = uri, displayName = "A name")),
            card(Kind.Feed, uri).destination(),
        )
    }

    @Test
    fun `a starter pack opens its screen`() {
        val uri = "at://did:plc:creator/app.bsky.graph.starterpack/xyz"

        assertEquals(RecordCardDestination.Screen(StarterPack(uri = uri)), card(Kind.StarterPack, uri).destination())
    }

    @Test
    fun `both kinds of list open their page on bsky-app`() {
        val uri = "at://did:plc:creator/app.bsky.graph.list/abc"

        listOf(Kind.List, Kind.ModerationList).forEach { kind ->
            assertEquals(
                RecordCardDestination.Web("https://bsky.app/profile/did:plc:creator/lists/abc"),
                card(kind, uri).destination(),
            )
        }
    }

    @Test
    fun `a labeler opens its account's page on bsky-app`() {
        assertEquals(
            RecordCardDestination.Web("https://bsky.app/profile/did:plc:creator"),
            card(Kind.Labeler, "at://did:plc:creator/app.bsky.labeler.service/self").destination(),
        )
    }

    private fun card(
        kind: Kind,
        uri: String,
    ) = EmbedUi.RecordCard(uri = uri, kind = kind, title = "A name", creatorHandle = "creator.example")
}
