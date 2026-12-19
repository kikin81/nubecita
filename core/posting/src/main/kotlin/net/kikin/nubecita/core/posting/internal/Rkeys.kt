package net.kikin.nubecita.core.posting.internal

import io.github.kikin81.atproto.runtime.Tid
import io.github.kikin81.atproto.runtime.Tids
import kotlin.time.Clock
import kotlin.time.ExperimentalTime

/**
 * [count] record keys (TIDs) in strictly increasing order. Each key is chained onto
 * the one before it, so keys made inside one clock tick (or by a clock that stands
 * still or steps back) still ascend; independent `Tids.next()` calls would tie on time
 * and order by their random clock ids.
 */
@OptIn(ExperimentalTime::class)
internal fun chainedRkeys(
    count: Int,
    nowMicros: () -> Long = ::systemMicros,
): List<String> {
    require(count >= 1) { "need at least one rkey, got $count" }
    val keys = ArrayList<Tid>(count)
    repeat(count) { keys += Tids.next(previous = keys.lastOrNull(), nowMicros = nowMicros()) }
    return keys.map { it.raw }
}

@OptIn(ExperimentalTime::class)
private fun systemMicros(): Long {
    val now = Clock.System.now()
    return now.epochSeconds * 1_000_000 + now.nanosecondsOfSecond / 1_000
}
