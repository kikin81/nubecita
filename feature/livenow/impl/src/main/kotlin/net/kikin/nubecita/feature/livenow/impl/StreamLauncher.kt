package net.kikin.nubecita.feature.livenow.impl

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.browser.customtabs.CustomTabsIntent
import androidx.core.net.toUri
import net.kikin.nubecita.core.common.navigation.openBesideApp
import net.kikin.nubecita.data.models.LiveLinkPolicy

/** The two places a stream can open. Each returns whether something opened. */
internal interface StreamOpener {
    /**
     * Opens [link] in an app that is not a browser, when one takes it (the
     * site's own app, with the link verified or chosen by the user). False when
     * there is none.
     */
    fun openInApp(link: String): Boolean

    /** Opens [link] in a Custom Tab, or the browser when there is no Custom Tabs provider. */
    fun openInCustomTab(link: String): Boolean
}

internal enum class WatchResult {
    OpenedApp,
    OpenedBrowser,

    /** The link is not `https` on an allowed site. Nothing was launched. */
    Refused,

    /** The link is fine and nothing on the device could open it. */
    Failed,
}

/**
 * Opens a stream: the site's app when one is installed, a Custom Tab otherwise.
 *
 * The link was checked against [LiveLinkPolicy] when the status was mapped, and
 * is checked again here because a [net.kikin.nubecita.feature.livenow.api.LiveNow]
 * route can also arrive from saved state: nothing is handed to another app
 * unless it is `https` on an allowed site.
 *
 * "An app that is not a browser" can only be asked for from API 30
 * (`FLAG_ACTIVITY_REQUIRE_NON_BROWSER`); before that every stream opens in a
 * Custom Tab, which is what a plain VIEW intent would mostly have done anyway.
 */
internal fun launchStream(
    link: String,
    sdkInt: Int,
    opener: StreamOpener,
): WatchResult {
    if (LiveLinkPolicy.displayDomainOf(link) == null) return WatchResult.Refused
    if (sdkInt >= Build.VERSION_CODES.R && opener.openInApp(link)) return WatchResult.OpenedApp
    return if (opener.openInCustomTab(link)) WatchResult.OpenedBrowser else WatchResult.Failed
}

/** [StreamOpener] over a [Context]; pass the one the card is composed in. */
internal class ContextStreamOpener(
    private val context: Context,
) : StreamOpener {
    // The flag is inlined as a number and ignored before API 30; launchStream
    // does not call this there.
    @SuppressLint("InlinedApi")
    override fun openInApp(link: String): Boolean =
        opened {
            context.startActivity(
                Intent(Intent.ACTION_VIEW, link.toUri())
                    .addCategory(Intent.CATEGORY_BROWSABLE)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REQUIRE_NON_BROWSER)
                    .openBesideApp(context),
            )
        }

    override fun openInCustomTab(link: String): Boolean =
        opened {
            CustomTabsIntent
                .Builder()
                .setShowTitle(true)
                .build()
                .apply { intent.openBesideApp(context) }
                .launchUrl(context, link.toUri())
        }

    private inline fun opened(launch: () -> Unit): Boolean =
        try {
            launch()
            true
        } catch (_: ActivityNotFoundException) {
            // No app for the link, or no browser at all.
            false
        } catch (_: SecurityException) {
            // A managed or hardened device can refuse the VIEW intent outright.
            false
        }
}
