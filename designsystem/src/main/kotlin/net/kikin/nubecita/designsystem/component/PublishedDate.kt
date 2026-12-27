package net.kikin.nubecita.designsystem.component

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalLocale
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import kotlin.time.Clock
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/** [publishedAt] as a short date in the reader's language and time zone, with the year unless it is this one. */
@Composable
internal fun rememberPublishedDate(publishedAt: Instant): String {
    val locale = LocalLocale.current.platformLocale
    return remember(publishedAt, locale) {
        formatPublishedDate(publishedAt, Clock.System.now(), ZoneId.systemDefault(), locale) { skeleton ->
            DateFormat.getBestDateTimePattern(locale, skeleton)
        }
    }
}

/**
 * Pure half of [rememberPublishedDate]. [patternFor] turns an ICU skeleton into the
 * locale's own pattern, which gives the order a fixed pattern can't ("Dec 21",
 * "21 dic"). A pattern `java.time` can't read falls back to the locale's medium date.
 */
internal fun formatPublishedDate(
    publishedAt: Instant,
    now: Instant,
    zone: ZoneId,
    locale: Locale,
    patternFor: (skeleton: String) -> String,
): String {
    val date = publishedAt.toJavaInstant().atZone(zone)
    val sameYear = date.year == now.toJavaInstant().atZone(zone).year
    val pattern = patternFor(if (sameYear) "MMMd" else "yMMMd")
    return runCatching { DateTimeFormatter.ofPattern(pattern, locale).format(date) }
        .getOrElse { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(date) }
}
