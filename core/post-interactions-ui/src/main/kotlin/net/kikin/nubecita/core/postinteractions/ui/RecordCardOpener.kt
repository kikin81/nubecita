package net.kikin.nubecita.core.postinteractions.ui

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import androidx.navigation3.runtime.NavKey
import net.kikin.nubecita.data.models.EmbedUi
import net.kikin.nubecita.data.models.EmbedUi.RecordCard.Kind
import net.kikin.nubecita.feature.feed.api.FeedView
import net.kikin.nubecita.feature.starterpack.api.StarterPack
import timber.log.Timber

/** Where a tap on an [EmbedUi.RecordCard] leads. */
internal sealed interface RecordCardDestination {
    data class Screen(
        val key: NavKey,
    ) : RecordCardDestination

    data class Web(
        val url: String,
    ) : RecordCardDestination
}

/**
 * Feeds and starter packs have a screen here. Lists and labelers do not, so they
 * open their page on bsky.app.
 */
internal fun EmbedUi.RecordCard.destination(): RecordCardDestination {
    val creatorDid = uri.removePrefix(AT_SCHEME).substringBefore('/')
    return when (kind) {
        Kind.Feed -> RecordCardDestination.Screen(FeedView(feedUri = uri, displayName = title))
        Kind.StarterPack -> RecordCardDestination.Screen(StarterPack(uri = uri))
        Kind.List,
        Kind.ModerationList,
        -> RecordCardDestination.Web("$PROFILE_URL$creatorDid/lists/${uri.substringAfterLast('/')}")
        Kind.Labeler -> RecordCardDestination.Web("$PROFILE_URL$creatorDid")
    }
}

/** Opens a link card's [uri] in a browser tab. Does nothing when the device has no browser. */
internal fun Context.openLinkCard(uri: String) {
    try {
        CustomTabsIntent
            .Builder()
            .setShowTitle(true)
            .build()
            .launchUrl(this, uri.toUri())
    } catch (_: ActivityNotFoundException) {
        // No browser available — silent no-op.
    }
}

/** Opens what [card] stands for: a screen through [onNavigate], or a browser tab. */
public fun Context.openRecordCard(
    card: EmbedUi.RecordCard,
    onNavigate: (NavKey) -> Unit,
) {
    when (val destination = card.destination()) {
        is RecordCardDestination.Screen -> onNavigate(destination.key)
        is RecordCardDestination.Web -> openInBrowserTab(destination.url)
    }
}

/**
 * Opens [url] in the default browser even though this app also accepts
 * `bsky.app/profile/` links. Someone who lets Nubecita open them would otherwise
 * be sent from the card straight back here, to no screen at all. The selector
 * resolves the intent as a web address with no host, which only a browser takes.
 */
private fun Context.openInBrowserTab(url: String) {
    val tab = CustomTabsIntent.Builder().setShowTitle(true).build()
    tab.intent.selector =
        Intent(Intent.ACTION_VIEW, Uri.fromParts("https", "", null)).addCategory(Intent.CATEGORY_BROWSABLE)
    try {
        tab.launchUrl(this, url.toUri())
    } catch (notFound: ActivityNotFoundException) {
        Timber.tag(TAG).w(notFound, "no browser for a record card")
    } catch (denied: SecurityException) {
        // A managed or hardened device can refuse the VIEW intent outright.
        Timber.tag(TAG).w(denied, "browser refused for a record card")
    }
}

private const val AT_SCHEME = "at://"
private const val PROFILE_URL = "https://bsky.app/profile/"
private const val TAG = "RecordCardOpener"
