package net.kikin.nubecita.feature.profile.impl.ui

import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Instant
import kotlin.time.toJavaInstant

/**
 * ICU skeleton for "full month + year". Resolved per locale with
 * `DateFormat.getBestDateTimePattern`, which supplies the order and the
 * connecting words a fixed pattern can't: `MMMM y` in English, `MMMM 'de' y`
 * in Spanish and Portuguese.
 */
internal const val JOINED_SKELETON = "MMMMy"

private const val FALLBACK_PATTERN = "LLLL yyyy"

/**
 * The month and year of [joinedAt] in [locale], laid out by [pattern] (the
 * locale's pattern for [JOINED_SKELETON]). The result goes inside the
 * `profile_meta_joined` sentence, so the month keeps the locale's own
 * mid-sentence casing ("junio", "junho", "June").
 *
 * Read in UTC, so the month doesn't depend on the device's time zone.
 * A pattern `java.time` can't read falls back to month and year alone.
 */
internal fun formatJoinedMonthYear(
    joinedAt: Instant,
    locale: Locale,
    pattern: String,
): String {
    val date = joinedAt.toJavaInstant().atZone(ZoneOffset.UTC)
    return runCatching { DateTimeFormatter.ofPattern(pattern, locale).format(date) }
        .getOrElse { DateTimeFormatter.ofPattern(FALLBACK_PATTERN, locale).format(date) }
}
