package net.kikin.nubecita.data.models

import androidx.compose.runtime.Immutable
import kotlin.time.Instant

/**
 * An author's live status (`app.bsky.actor.status`), already checked against
 * the rule for trusting one: only a status that passed it becomes a
 * `LiveStatusUi` (see `toLiveStatusUi` in `:core:feed-mapping`).
 *
 * What is **not** checked when this is built is the clock. A post can sit in
 * the feed cache long after its author's stream ended, so whoever shows the
 * status asks [isLiveAt] at that moment.
 *
 * @property uri the status record's AT URI.
 * @property cid the status record's CID, or null when the view carries none.
 *   Reporting the status needs both, so a null [cid] means it can't be reported.
 * @property expiresAt when the status stops counting as live.
 * @property link the stream's `https` link, on a site in [LiveLinkPolicy.allowedDomains].
 * @property domain [link]'s host without a leading `www.`, for display.
 * @property title the stream's title, or [link] when it has none.
 * @property thumbUrl the stream's preview image, or null.
 */
@Immutable
public data class LiveStatusUi(
    val uri: String,
    val cid: String?,
    val expiresAt: Instant,
    val link: String,
    val domain: String,
    val title: String,
    val thumbUrl: String?,
) {
    /** True strictly before [expiresAt]. */
    public fun isLiveAt(now: Instant): Boolean = now < expiresAt
}
