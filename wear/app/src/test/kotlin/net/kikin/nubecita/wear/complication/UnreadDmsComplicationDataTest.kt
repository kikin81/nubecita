package net.kikin.nubecita.wear.complication

import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.database.sqlite.SQLiteException
import androidx.test.core.app.ApplicationProvider
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.MonochromaticImageComplicationData
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.data.SmallImageComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
import kotlinx.coroutines.runBlocking
import net.kikin.nubecita.wear.launch.WearLaunchTarget
import net.kikin.nubecita.wear.launch.launchIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.time.Instant

/**
 * What the unread-DMs complication hands the watch face. Play rejected 1.388.1
 * because the complication "doesn't do what is intended": on a watch whose DMs
 * had never synced it answered no data, an empty slot that ignored taps. Every
 * declared type must render and open Messages, synced or not.
 */
@RunWith(RobolectricTestRunner::class)
// A plain Application: the Hilt app would bootstrap the whole graph for a data check.
@Config(sdk = [35], application = Application::class)
class UnreadDmsComplicationDataTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val tap = launchIntent(context, WearLaunchTarget.Messages)

    // Read from the manifest, so a type the system can't parse fails here rather than on a watch.
    private val declaredTypes: List<ComplicationType> =
        context.packageManager
            .getServiceInfo(ComponentName(context, UnreadDmsComplicationService::class.java), PackageManager.GET_META_DATA)
            .metaData
            .getString(ComplicationDataSourceService.METADATA_KEY_SUPPORTED_TYPES)
            .orEmpty()
            .split(',')
            .map { name -> checkNotNull(WIRE_NAMES[name.trim()]) { "SUPPORTED_TYPES has \"$name\", which the system ignores" } }

    private fun data(
        type: ComplicationType,
        unread: Int?,
    ): ComplicationData = checkNotNull(unreadDmsData(context, type, unread, tap)) { "$type must render" }

    // contentDescription is declared per subtype, not on ComplicationData.
    private fun ComplicationData.description(): String? =
        when (this) {
            is ShortTextComplicationData -> contentDescription
            is MonochromaticImageComplicationData -> contentDescription
            is SmallImageComplicationData -> contentDescription
            else -> error("Undeclared type $type")
        }?.getTextAt(context.resources, Instant.EPOCH)?.toString()

    @Test
    fun the_manifest_declares_the_count_and_both_icon_types() {
        assertEquals(
            setOf(ComplicationType.SHORT_TEXT, ComplicationType.MONOCHROMATIC_IMAGE, ComplicationType.SMALL_IMAGE),
            declaredTypes.toSet(),
        )
    }

    @Test
    fun every_declared_type_renders_and_opens_messages_before_dms_sync() {
        declaredTypes.forEach { type ->
            val data = data(type, unread = null)
            assertEquals("$type renders as itself, not as no data", type, data.type)
            assertSame("$type keeps its tap action", tap, data.tapAction)
        }
    }

    @Test
    fun every_declared_type_renders_and_opens_messages_once_dms_sync() {
        listOf(0, 3, 150).forEach { unread ->
            declaredTypes.forEach { type ->
                val data = data(type, unread)
                assertEquals(type, data.type)
                assertSame(tap, data.tapAction)
            }
        }
    }

    @Test
    fun short_text_shows_a_placeholder_until_dms_sync_then_the_count() {
        fun text(unread: Int?) =
            (data(ComplicationType.SHORT_TEXT, unread) as ShortTextComplicationData)
                .text
                .getTextAt(context.resources, Instant.EPOCH)
                .toString()

        assertEquals(NOT_SYNCED_LABEL, text(null))
        assertEquals("0", text(0))
        assertEquals("3", text(3))
        assertEquals("99+", text(150))
    }

    @Test
    fun the_description_says_how_to_get_messages_until_dms_sync() {
        fun description(unread: Int?) = data(ComplicationType.SHORT_TEXT, unread).description()

        assertEquals("Open Nubecita to see your messages", description(null))
        assertEquals("No unread messages", description(0))
        assertEquals("3 unread messages", description(3))
    }

    @Test
    fun every_declared_type_has_a_content_description_in_every_state() {
        listOf(null, 0, 3).forEach { unread ->
            declaredTypes.forEach { type ->
                val description = data(type, unread).description()
                assertTrue("$type with unread=$unread needs a content description", !description.isNullOrBlank())
            }
        }
    }

    @Test
    fun the_picker_preview_renders_every_declared_type() {
        // getPreviewData passes no tap action: the watch face picker doesn't tap previews.
        declaredTypes.forEach { type ->
            val preview = checkNotNull(unreadDmsData(context, type, unread = 3, tapAction = null)) { "$type needs a preview" }
            assertEquals(type, preview.type)
        }
        val shortText = unreadDmsData(context, ComplicationType.SHORT_TEXT, unread = 3, tapAction = null) as ShortTextComplicationData
        assertEquals("3", shortText.text.getTextAt(context.resources, Instant.EPOCH).toString())
    }

    @Test
    fun image_types_carry_the_icon() {
        assertNotNull((data(ComplicationType.MONOCHROMATIC_IMAGE, null) as MonochromaticImageComplicationData).monochromaticImage.image)
        assertNotNull((data(ComplicationType.SMALL_IMAGE, null) as SmallImageComplicationData).smallImage.image)
    }

    @Test
    fun a_failed_read_renders_as_not_synced_and_stays_tappable() {
        val data =
            runBlocking {
                unreadDmsComplication(context, ComplicationType.SHORT_TEXT, tap) { throw SQLiteException("database disk image is malformed") }
            }
        assertEquals(ComplicationType.SHORT_TEXT, data.type)
        assertSame(tap, data.tapAction)
        assertEquals(NOT_SYNCED_LABEL, (data as ShortTextComplicationData).text.getTextAt(context.resources, Instant.EPOCH).toString())
    }

    @Test
    fun a_request_renders_the_count_it_reads() {
        val data = runBlocking { unreadDmsComplication(context, ComplicationType.SHORT_TEXT, tap) { 4 } }
        assertEquals("4", (data as ShortTextComplicationData).text.getTextAt(context.resources, Instant.EPOCH).toString())
    }

    @Test
    fun a_request_for_an_undeclared_type_gets_no_data_instead_of_crashing() {
        val data = runBlocking { unreadDmsComplication(context, ComplicationType.LONG_TEXT, tap) { 4 } }
        assertEquals(ComplicationType.NO_DATA, data.type)
    }

    @Test
    fun an_undeclared_type_gets_nothing() {
        assertNull(unreadDmsData(context, ComplicationType.LONG_TEXT, 3, tap))
    }

    private companion object {
        // The names SUPPORTED_TYPES takes (ComplicationDataSourceService's KDoc), not ComplicationType's.
        val WIRE_NAMES =
            mapOf(
                "SHORT_TEXT" to ComplicationType.SHORT_TEXT,
                "LONG_TEXT" to ComplicationType.LONG_TEXT,
                "RANGED_VALUE" to ComplicationType.RANGED_VALUE,
                "ICON" to ComplicationType.MONOCHROMATIC_IMAGE,
                "SMALL_IMAGE" to ComplicationType.SMALL_IMAGE,
                "LARGE_IMAGE" to ComplicationType.PHOTO_IMAGE,
            )
    }
}
