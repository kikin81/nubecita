package net.kikin.nubecita.wear.complication

import android.app.PendingIntent
import android.content.Context
import android.database.sqlite.SQLiteException
import android.graphics.drawable.Icon
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImage
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImage
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.data.SmallImageType
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import dagger.hilt.android.AndroidEntryPoint
import net.kikin.nubecita.wear.R
import net.kikin.nubecita.wear.data.WatchDmRepository
import net.kikin.nubecita.wear.launch.WearLaunchTarget
import net.kikin.nubecita.wear.launch.launchIntent
import timber.log.Timber
import javax.inject.Inject

/**
 * The unread-DMs complication (W5): the unread total from the last DM snapshot
 * the phone synced, as SHORT_TEXT (count + icon), or as an icon alone
 * (MONOCHROMATIC_IMAGE / SMALL_IMAGE) that gains a dot while anything is
 * unread — an image slot can't carry a number.
 *
 * Push-only (`UPDATE_PERIOD_SECONDS = 0` in the manifest): the system never
 * polls it; [UnreadDmsComplicationUpdater] asks for an update when synced DMs
 * change. Tapping always opens the conversation list.
 *
 * It never answers no data. Before DMs sync (a standalone watch, signed out,
 * no phone app, or message checking off on the phone) it still shows the
 * Messages icon with "--" and opens the app, where the gate or the Messages
 * screen says what is missing. An empty slot that ignores taps is what Play's
 * Wear review rejected as "Complication doesn't do what is intended"
 * (version 1.388.1, Galaxy Watch 8).
 */
@AndroidEntryPoint
class UnreadDmsComplicationService : SuspendingComplicationDataSourceService() {
    @Inject
    lateinit var repository: WatchDmRepository

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData =
        unreadDmsComplication(this, request.complicationType, launchIntent(this, WearLaunchTarget.Messages)) {
            repository.latestUnreadCount()
        }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = unreadDmsData(this, type, PREVIEW_UNREAD, tapAction = null)

    private companion object {
        const val PREVIEW_UNREAD = 3
    }
}

/**
 * The answer to a complication request: [readUnread] (null before DMs sync)
 * rendered for [type]. A failed read renders as not synced rather than
 * crashing, which would leave the slot empty and untappable.
 */
internal suspend fun unreadDmsComplication(
    context: Context,
    type: ComplicationType,
    tapAction: PendingIntent,
    readUnread: suspend () -> Int?,
): ComplicationData {
    val unread =
        try {
            readUnread()
        } catch (error: SQLiteException) {
            // A corrupt or locked database: show the not-synced state instead.
            Timber.w(error, "Unread-DMs complication read failed; rendering as not synced")
            null
        }
    // Only a type the manifest doesn't declare gets no data; the system never asks for one.
    return unreadDmsData(context, type, unread, tapAction) ?: NoDataComplicationData()
}

/** The count shown in a SHORT_TEXT slot; [unread] null (DMs never synced) reads as [NOT_SYNCED_LABEL]. */
internal fun unreadDmsLabel(unread: Int?): String =
    when {
        unread == null -> NOT_SYNCED_LABEL
        unread > MAX_SHOWN -> "$MAX_SHOWN+"
        else -> unread.coerceAtLeast(0).toString()
    }

internal fun unreadDmsIcon(unread: Int?): Int = if (unread != null && unread > 0) R.drawable.ic_messages_unread else R.drawable.ic_messages

private const val MAX_SHOWN = 99

/** Shown instead of a count before DMs sync, so the slot is never empty. */
internal const val NOT_SYNCED_LABEL = "--"

/**
 * The complication for [type], or `null` for a type the manifest doesn't
 * declare (the system never asks for one). [unread] null means DMs never
 * synced: the slot still shows the icon and keeps [tapAction].
 */
internal fun unreadDmsData(
    context: Context,
    type: ComplicationType,
    unread: Int?,
    tapAction: PendingIntent?,
): ComplicationData? {
    val description =
        PlainComplicationText
            .Builder(
                when {
                    unread == null -> context.getString(R.string.wear_complication_dms_not_synced)
                    unread > 0 -> context.resources.getQuantityString(R.plurals.wear_complication_unread_dms, unread, unread)
                    else -> context.getString(R.string.wear_complication_no_unread_dms)
                },
            ).build()
    val icon = Icon.createWithResource(context, unreadDmsIcon(unread))
    return when (type) {
        ComplicationType.SHORT_TEXT ->
            ShortTextComplicationData
                .Builder(PlainComplicationText.Builder(unreadDmsLabel(unread)).build(), description)
                .setMonochromaticImage(MonochromaticImage.Builder(icon).build())
                .setTapAction(tapAction)
                .build()
        ComplicationType.MONOCHROMATIC_IMAGE ->
            MonochromaticImageComplicationData
                .Builder(MonochromaticImage.Builder(icon).build(), description)
                .setTapAction(tapAction)
                .build()
        ComplicationType.SMALL_IMAGE ->
            SmallImageComplicationData
                .Builder(SmallImage.Builder(icon, SmallImageType.ICON).build(), description)
                .setTapAction(tapAction)
                .build()
        else -> null
    }
}
