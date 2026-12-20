package net.kikin.nubecita.core.feedmapping

import io.github.kikin81.atproto.app.bsky.actor.StatusView
import io.github.kikin81.atproto.app.bsky.embed.ExternalView
import net.kikin.nubecita.data.models.LiveLinkPolicy
import net.kikin.nubecita.data.models.LiveStatusUi
import kotlin.time.Instant
import io.github.kikin81.atproto.app.bsky.actor.ViewerState as ActorViewerState

/** The one `app.bsky.actor.status` value that means "live". */
private const val LIVE_STATUS = "app.bsky.actor.status#live"

/**
 * The rule for trusting a live status: a [LiveStatusUi] comes back only when
 * every check below passes, and null for everything else, a null status
 * included. It mirrors the official client's rule (social-app,
 * `src/features/liveNow`, read 2026-12-19), minus the hosts and exceptions
 * that client takes from its server config.
 *
 * The clock is deliberately not consulted. The feed cache stores the wire
 * post, so this runs again on old data; whoever shows the status asks
 * [LiveStatusUi.isLiveAt] at that moment.
 *
 * [viewer] is the viewer's relationship with the account the status belongs
 * to. Someone the viewer blocks, is blocked by or has muted is not shown as
 * live: their content is already hidden or covered everywhere else.
 */
fun StatusView?.toLiveStatusUi(viewer: ActorViewerState? = null): LiveStatusUi? {
    if (this == null) return null
    if (status != LIVE_STATUS) return null
    if (isDisabled == true || isActive == false) return null
    if (viewer != null && viewer.hidesLiveStatus()) return null
    val recordUri = uri?.raw ?: return null
    val expiry = expiresAt?.raw?.let { runCatching { Instant.parse(it) }.getOrNull() } ?: return null
    val external = (embed as? ExternalView)?.external ?: return null
    val link = external.uri.raw
    val domain = LiveLinkPolicy.displayDomainOf(link) ?: return null
    return LiveStatusUi(
        uri = recordUri,
        cid = cid?.raw,
        expiresAt = expiry,
        link = link,
        domain = domain,
        title = external.title.takeIf { it.isNotBlank() } ?: link,
        thumbUrl = external.thumb?.raw,
    )
}

private fun ActorViewerState.hidesLiveStatus(): Boolean = blocking != null || blockedBy == true || muted == true || blockingByList != null || mutedByList != null
