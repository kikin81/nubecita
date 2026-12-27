package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.feed.GeneratorView
import io.github.kikin81.atproto.app.bsky.graph.ListView
import io.github.kikin81.atproto.app.bsky.graph.StarterPackViewBasic
import io.github.kikin81.atproto.app.bsky.labeler.LabelerView
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.EmbedUi.RecordCard.Kind

private const val MODERATION_LIST_PURPOSE = "app.bsky.graph.defs#modlist"

internal fun GeneratorView.toRecordCard(): EmbedUi.RecordCard =
    recordCard(
        uri = uri.raw,
        kind = Kind.Feed,
        name = displayName,
        creatorHandle = creator.handle.raw,
        description = description,
        avatarUrl = avatar?.raw,
    )

/** Every purpose but the moderation one is a plain list, including one added later. */
internal fun ListView.toRecordCard(): EmbedUi.RecordCard =
    recordCard(
        uri = uri.raw,
        kind = if (purpose == MODERATION_LIST_PURPOSE) Kind.ModerationList else Kind.List,
        name = name,
        creatorHandle = creator.handle.raw,
        description = description,
        avatarUrl = avatar?.raw,
    )

/** The basic form carries the pack's name and description only inside its record. */
internal fun StarterPackViewBasic.toRecordCard(): EmbedUi.RecordCard =
    recordCard(
        uri = uri.raw,
        kind = Kind.StarterPack,
        name = record.packName(),
        creatorHandle = creator.handle.raw,
        description = record.packDescription(),
        avatarUrl = null,
    )

/** A labeler has no name of its own: it is its account. */
internal fun LabelerView.toRecordCard(): EmbedUi.RecordCard =
    recordCard(
        uri = uri.raw,
        kind = Kind.Labeler,
        name = creator.displayName,
        creatorHandle = creator.handle.raw,
        description = creator.description,
        avatarUrl = creator.avatar?.raw,
    )

private fun recordCard(
    uri: String,
    kind: Kind,
    name: String?,
    creatorHandle: String,
    description: String?,
    avatarUrl: String?,
): EmbedUi.RecordCard =
    EmbedUi.RecordCard(
        uri = uri,
        kind = kind,
        title = name?.trim()?.takeIf { it.isNotEmpty() } ?: creatorHandle,
        creatorHandle = creatorHandle,
        description = description?.trim()?.takeIf { it.isNotEmpty() },
        avatarUrl = avatarUrl,
    )
