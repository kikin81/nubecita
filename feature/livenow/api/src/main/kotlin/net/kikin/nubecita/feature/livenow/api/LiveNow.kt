package net.kikin.nubecita.feature.livenow.api

import androidx.navigation3.runtime.NavKey
import kotlinx.serialization.Serializable
import net.kikin.nubecita.core.common.navigation.GuestAccessible
import net.kikin.nubecita.data.models.AuthorUi
import net.kikin.nubecita.data.models.LiveStatusUi
import net.kikin.nubecita.data.models.VerifiedBadge

/**
 * The card shown when someone taps the avatar of an account that is live: the
 * stream's preview, title and site, "Watch now", and the way to the author's
 * profile.
 *
 * It carries everything the card shows, copied from the post or profile it was
 * opened from, so the card draws at once and fetches nothing. That also means it
 * survives process death as it was, even if the stream has since ended; the
 * check for "still live" is made by whoever pushes the route, at the tap.
 *
 * A guest may open it and watch: the status and the stream are public.
 *
 * @property statusCid the status record's CID, or null when its view carried
 *   none. Reporting needs it, so the card has no "Report" without it.
 * @property link the stream's link. Already checked against the allowed sites
 *   when the status was mapped, and checked again before it is opened.
 * @property openedFromProfile true when the card was opened from the author's
 *   own profile, so "Open profile" only closes the card instead of pushing the
 *   profile over itself.
 */
@Serializable
data class LiveNow(
    val did: String,
    val handle: String,
    val displayName: String,
    val avatarUrl: String?,
    val verifiedBadge: VerifiedBadge = VerifiedBadge.None,
    val statusUri: String,
    val statusCid: String?,
    val link: String,
    val domain: String,
    val title: String,
    val thumbUrl: String?,
    val openedFromProfile: Boolean = false,
) : NavKey,
    GuestAccessible {
    companion object {
        /** The route for [author]'s [status], as a post's avatar opens it. */
        fun from(
            author: AuthorUi,
            status: LiveStatusUi,
            openedFromProfile: Boolean = false,
        ): LiveNow =
            LiveNow(
                did = author.did,
                handle = author.handle,
                displayName = author.displayName,
                avatarUrl = author.avatarUrl,
                verifiedBadge = author.verifiedBadge,
                statusUri = status.uri,
                statusCid = status.cid,
                link = status.link,
                domain = status.domain,
                title = status.title,
                thumbUrl = status.thumbUrl,
                openedFromProfile = openedFromProfile,
            )
    }
}
